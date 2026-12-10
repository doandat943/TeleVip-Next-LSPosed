package com.magiii.televipnext.features.ghost;

import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified Ghost Mode RPC interceptor installed once on {@code ConnectionsManager#sendRequestInternal}.
 * Routes every outbound request through {@link GhostRpcClassifier} and {@link GhostPolicy}
 * so global toggles, granular scopes, and per-chat overrides behave consistently without restart.
 */
public class GhostMode {

    public static boolean isEnable = false;

    private static final long ALLOWED_TYPING_CANCEL_WINDOW_MS = 15_000L;
    private static final long OFFLINE_AFTER_SEND_DELAY_MS = 1_500L;

    private static final Map<Long, Long> RECENT_ALLOWED_TYPING_MS = new ConcurrentHashMap<>();
    private static final Map<Integer, Long> LAST_OFFLINE_PING_MS = new ConcurrentHashMap<>();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static void init() {
        try {
            if (isEnable) return;
            Class<?> cmClass = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER);
            if (cmClass == null) return;

            isEnable = true;
            LocalReadWatermark.init();
            GhostChatMenu.init();
            GhostQuickToggle.init();

            HMethod.hookMethod(
                    cmClass,
                    Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal"),
                    ArgsResolver.merge("sendRequestInternal", new Class[]{
                            ClassLoad.getClass(ClassNames.TL_OBJECT),
                            ClassLoad.getClass(ClassNames.REQUEST_DELEGATE),
                            ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP),
                            ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE),
                            ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE),
                            int.class, int.class, int.class, boolean.class, int.class
                    }, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            try {
                                if (param.args == null || param.args.length == 0) return;
                                Object object = param.args[0];
                                if (object == null || GhostRpcClassifier.consumeAllowedRequest(object)) {
                                    return;
                                }
                                if (!GhostPolicy.isAnyGhostActive()) {
                                    return;
                                }

                                int resolvedAcc = MessagesStorage.resolveAccountFromController(param.thisObject);
                                int account = resolvedAcc >= 0 ? resolvedAcc : UserConfig.getSelectedAccount();
                                GhostRpcClassifier.RpcInfo info = GhostRpcClassifier.classify(object, account);
                                if (info.kind == GhostRpcClassifier.Kind.NONE) {
                                    return;
                                }

                                switch (info.kind) {
                                    case ONLINE_STATUS:
                                        if (GhostPolicy.shouldHideOnline()) {
                                            // Drop un-allowlisted online & background offline pings so lurking
                                            // never bumps Last Seen; real sends trigger an allowed offline ping.
                                            param.setResult(null);
                                            return;
                                        }
                                        break;

                                    case READ_HISTORY:
                                    case READ_ENCRYPTED_HISTORY:
                                    case READ_CONTENTS:
                                    case READ_SUBCOUNTER:
                                        if (info.dialogId != 0L && GhostRpcClassifier.isDialogReadAllowedBriefly(info.dialogId)) {
                                            if (!info.encrypted) {
                                                LocalReadWatermark.removeWatermark(account, info.dialogId);
                                            }
                                            break;
                                        }
                                        if (GhostPolicy.shouldHideWithScope(
                                                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.READ_RECEIPT)) {
                                            if (!info.encrypted) {
                                                LocalReadWatermark.recordBlockedRead(account, info);
                                            }
                                            HideSeen.sendFakeReadResponse(object, param.args.length > 1 ? param.args[1] : null);
                                            param.setResult(null);
                                            return;
                                        }
                                        break;

                                    case TYPING_TEXT:
                                        if (GhostPolicy.shouldHideWithScope(
                                                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.TYPING_TEXT)) {
                                            param.setResult(null);
                                            return;
                                        }
                                        markAllowedTyping(info.dialogId);
                                        break;

                                    case TYPING_MEDIA:
                                        if (GhostPolicy.shouldHideWithScope(
                                                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.TYPING_MEDIA)) {
                                            param.setResult(null);
                                            return;
                                        }
                                        markAllowedTyping(info.dialogId);
                                        break;

                                    case TYPING_CANCEL:
                                        if (shouldBlockTypingCancel(account, info)) {
                                            param.setResult(null);
                                            return;
                                        }
                                        break;

                                    case STORY_VIEW:
                                        if (GhostPolicy.shouldHideWithScope(
                                                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.STORY_VIEW)) {
                                            param.setResult(null);
                                            return;
                                        }
                                        break;

                                    case OUTGOING_MESSAGE:
                                        if (info.dialogId != 0L && GhostPolicy.shouldHideWithScope(
                                                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.MARK_READ_AFTER_SEND)) {
                                            GhostActions.markDialogReadNow(account, info.dialogId, info.peer, null, null);
                                        }
                                        if (GhostPolicy.shouldHideOnline()) {
                                            sendOfflineDebounced(account);
                                        }
                                        break;

                                    case OUTGOING_REACTION:
                                        if (info.dialogId != 0L && GhostPolicy.shouldHideWithScope(
                                                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.MARK_READ_ON_REACTION)) {
                                            GhostActions.markDialogReadNow(account, info.dialogId, info.peer, null, null);
                                        }
                                        if (GhostPolicy.shouldHideOnline()) {
                                            sendOfflineDebounced(account);
                                        }
                                        break;

                                    case DIALOG_CLEANUP:
                                        if (info.dialogId != 0L) {
                                            LocalReadWatermark.removeWatermark(account, info.dialogId);
                                        }
                                        break;

                                    case DIALOG_SYNC:
                                        LocalReadWatermark.wrapDialogSyncIfNeeded(account, param.args);
                                        break;

                                    default:
                                        break;
                                }
                            } catch (Throwable e) {
                                Logger.e(e);
                            }
                        }
                    }));
        } catch (Throwable t) {
            isEnable = false;
            Logger.e(t);
        }
    }

    private static void markAllowedTyping(long dialogId) {
        if (dialogId == 0L) return;
        if (RECENT_ALLOWED_TYPING_MS.size() > 64) {
            RECENT_ALLOWED_TYPING_MS.clear();
        }
        RECENT_ALLOWED_TYPING_MS.put(dialogId, System.currentTimeMillis());
    }

    private static boolean shouldBlockTypingCancel(int account, GhostRpcClassifier.RpcInfo info) {
        boolean hideText = GhostPolicy.shouldHideWithScope(
                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.TYPING_TEXT);
        boolean hideMedia = GhostPolicy.shouldHideWithScope(
                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.TYPING_MEDIA);
        if (!hideText && !hideMedia) return false;
        if (hideText && hideMedia) return true;
        if (info.dialogId != 0L) {
            Long lastAllowed = RECENT_ALLOWED_TYPING_MS.get(info.dialogId);
            if (lastAllowed != null && (System.currentTimeMillis() - lastAllowed) < ALLOWED_TYPING_CANCEL_WINDOW_MS) {
                return false;
            }
        }
        return true;
    }

    private static void sendOfflineDebounced(int account) {
        long now = System.currentTimeMillis();
        Long prev = LAST_OFFLINE_PING_MS.get(account);
        if (prev != null && (now - prev) < OFFLINE_AFTER_SEND_DELAY_MS) {
            return;
        }
        LAST_OFFLINE_PING_MS.put(account, now);
        // Delay slightly so the offline ping lands AFTER the outgoing message/reaction on Telegram's server.
        MAIN_HANDLER.postDelayed(() -> {
            if (GhostPolicy.shouldHideOnline()) {
                GhostActions.sendOfflineNow(account);
            }
        }, OFFLINE_AFTER_SEND_DELAY_MS);
    }

    public static boolean isOnlineRequest(Object object) {
        return ClassLoad.isTlInstance(object, ClassNames.TL_ACCOUNT_UPDATE_STATUS, "TL_account$updateStatus");
    }
}
