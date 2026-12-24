package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.core.logging.Logger;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Unified Ghost Mode RPC interceptor registered on {@link OutgoingRpcPipeline}.
 * Routes every outbound request through {@link GhostRpcClassifier} and {@link GhostPolicy}
 * so global toggles, granular scopes, and per-chat overrides behave consistently without restart.
 */
public class GhostMode {

    public static boolean isEnable = false;

    private static final long ALLOWED_TYPING_CANCEL_WINDOW_MS = 15_000L;
    private static final long OFFLINE_AFTER_SEND_DELAY_MS = 1_500L;

    private static final Map<String, Long> RECENT_ALLOWED_TYPING_MS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, Long> OFFLINE_PING_GEN = new ConcurrentHashMap<>();
    public static void ensureInitializedIfNeeded() {
        if (isEnable) return;
        if (GhostPolicy.isAnyGhostConfigured()) {
            init();
        }
    }

    public static void init() {
        try {
            if (isEnable) return;
            isEnable = true;
            LocalReadWatermark.init();
            GhostChatMenu.init();
            GhostQuickToggle.init();

            OutgoingRpcPipeline.register("ghost_mode", OutgoingRpcPipeline.PRIORITY_GHOST_MODE, ctx -> {
                try {
                    Object object = ctx.request;
                    if (!GhostPolicy.isAnyGhostActiveFast()) {
                        GhostRpcClassifier.consumeAllowedRequest(object);
                        return;
                    }
                    boolean allowlisted = GhostRpcClassifier.consumeAllowedRequest(object);

                    int account = ctx.account;
                    GhostRpcClassifier.RpcInfo info = GhostRpcClassifier.classify(object, account);
                    if (info.kind == GhostRpcClassifier.Kind.NONE) {
                        return;
                    }

                    if (allowlisted) {
                        if (shouldScheduleOfflineAfterPassThrough(GhostPolicy.shouldHideOnlineAfterAction(), false, info)) {
                            sendOfflineDebounced(account);
                        }
                        return;
                    }

                    boolean blocked = handleInterceptedRpc(ctx, account, info);
                    if (shouldScheduleOfflineAfterPassThrough(GhostPolicy.shouldHideOnlineAfterAction(), blocked, info)) {
                        sendOfflineDebounced(account);
                    }
                } catch (Throwable e) {
                    Logger.e(e);
                }
            });
        } catch (Throwable t) {
            isEnable = false;
            Logger.e(t);
        }
    }

    static boolean shouldScheduleOfflineAfterPassThrough(
            boolean hideOnlineEnabled,
            boolean blocked,
            GhostRpcClassifier.RpcInfo info) {
        return hideOnlineEnabled && !blocked && info != null && info.triggersServerOnline;
    }

    private static boolean handleInterceptedRpc(
            OutgoingRpcPipeline.RpcContext ctx,
            int account,
            GhostRpcClassifier.RpcInfo info) {
        switch (info.kind) {
            case ONLINE_STATUS:
                if (GhostPolicy.shouldHideOnlineStatus()) {
                    // Drop un-allowlisted online & background offline pings so lurking
                    // never bumps Last Seen; real online-triggering RPCs bounce offline below.
                    ctx.cancelVoid();
                    return true;
                }
                return false;

            case READ_HISTORY:
            case READ_ENCRYPTED_HISTORY:
            case READ_CONTENTS:
                if (info.dialogId != 0L && GhostRpcClassifier.isDialogReadAllowedBriefly(account, info.dialogId)) {
                    if (!info.encrypted) {
                        LocalReadWatermark.removeWatermark(account, info.dialogId);
                    }
                    return false;
                }
                if (info.kind == GhostRpcClassifier.Kind.READ_CONTENTS
                        && GhostRpcClassifier.isContentReadAllowedOnCurrentThread()) {
                    return false;
                }
                if (GhostPolicy.shouldHideWithScope(
                        account, info.dialogId, info.scopeHint, GhostPolicy.Capability.READ_RECEIPT)) {
                    if (!info.encrypted) {
                        LocalReadWatermark.recordBlockedRead(account, info);
                        if (info.topMsgId > 0 && info.dialogId != 0L) {
                            GhostRpcClassifier.recordBlockedDiscussionTopic(account, info.dialogId, info.topMsgId);
                        }
                    }
                    HideSeen.sendFakeReadResponse(ctx.request, ctx.getDelegate());
                    ctx.cancelVoid();
                    return true;
                }
                return false;

            case READ_SUBCOUNTER:
                if (info.dialogId != 0L && GhostRpcClassifier.isDialogReadAllowedBriefly(account, info.dialogId)) {
                    LocalReadWatermark.removeWatermark(account, info.dialogId);
                    return false;
                }
                if (GhostPolicy.shouldHideOnlineReadBadges()) {
                    LocalReadWatermark.recordBlockedRead(account, info);
                    HideSeen.sendFakeReadResponse(ctx.request, ctx.getDelegate());
                    ctx.cancelVoid();
                    return true;
                }
                return false;

            case READ_SAVED_HISTORY:
                if (info.dialogId != 0L && GhostRpcClassifier.isDialogReadAllowedBriefly(account, info.dialogId)) {
                    LocalReadWatermark.removeWatermark(account, info.dialogId);
                    return false;
                }
                if (GhostPolicy.shouldHideOnlineSavedMessages()) {
                    LocalReadWatermark.recordBlockedRead(account, info);
                    HideSeen.sendFakeReadResponse(ctx.request, ctx.getDelegate());
                    ctx.cancelVoid();
                    return true;
                }
                return false;

            case TYPING_TEXT:
                return handleTypingRpc(ctx, account, info, GhostPolicy.Capability.TYPING_TEXT);

            case TYPING_RECORDING:
                return handleTypingRpc(ctx, account, info, GhostPolicy.Capability.TYPING_RECORDING);

            case TYPING_MEDIA:
                return handleTypingRpc(ctx, account, info, GhostPolicy.Capability.TYPING_MEDIA);

            case TYPING_CANCEL:
                if (shouldBlockTypingCancel(account, info)) {
                    ctx.cancelVoid();
                    return true;
                }
                return false;

            case STORY_VIEW:
                if (GhostPolicy.shouldHideWithScope(
                        account, info.dialogId, info.scopeHint, GhostPolicy.Capability.STORY_VIEW)) {
                    ctx.cancelVoid();
                    return true;
                }
                return false;

            case OUTGOING_MESSAGE:
                if (info.dialogId != 0L && GhostPolicy.shouldHideWithScope(
                        account, info.dialogId, info.scopeHint, GhostPolicy.Capability.MARK_READ_AFTER_SEND)) {
                    int topicId = info.topMsgId > 0
                            ? info.topMsgId
                            : GhostRpcClassifier.getBlockedDiscussionTopic(account, info.dialogId);
                    GhostActions.markDialogReadNow(account, info.dialogId, info.peer, topicId, null, null);
                }
                return false;

            case OUTGOING_REACTION:
                if (info.dialogId != 0L && GhostPolicy.shouldHideWithScope(
                        account, info.dialogId, info.scopeHint, GhostPolicy.Capability.MARK_READ_ON_REACTION)) {
                    int topicId = GhostRpcClassifier.getBlockedDiscussionTopic(account, info.dialogId);
                    GhostActions.markDialogReadNow(account, info.dialogId, info.peer, topicId, null, null);
                }
                return false;

            case DIALOG_CLEANUP:
                if (info.dialogId != 0L) {
                    LocalReadWatermark.removeWatermark(account, info.dialogId);
                    GhostRpcClassifier.clearBlockedDiscussionTopic(account, info.dialogId);
                }
                return false;

            case DIALOG_SYNC:
                LocalReadWatermark.wrapDialogSyncIfNeeded(account, ctx.args);
                return false;

            case ONLINE_ACTIVITY:
            default:
                return false;
        }
    }

    private static boolean handleTypingRpc(
            OutgoingRpcPipeline.RpcContext ctx,
            int account,
            GhostRpcClassifier.RpcInfo info,
            GhostPolicy.Capability capability) {
        if (GhostPolicy.shouldHideWithScope(account, info.dialogId, info.scopeHint, capability)) {
            ctx.cancelVoid();
            return true;
        }
        markAllowedTyping(account, info.dialogId);
        return false;
    }

    private static void markAllowedTyping(int account, long dialogId) {
        if (dialogId == 0L) return;
        if (RECENT_ALLOWED_TYPING_MS.size() > 64) {
            RECENT_ALLOWED_TYPING_MS.clear();
        }
        RECENT_ALLOWED_TYPING_MS.put(account + ":" + dialogId, System.currentTimeMillis());
    }

    private static boolean shouldBlockTypingCancel(int account, GhostRpcClassifier.RpcInfo info) {
        boolean hideText = GhostPolicy.shouldHideWithScope(
                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.TYPING_TEXT);
        boolean hideRecording = GhostPolicy.shouldHideWithScope(
                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.TYPING_RECORDING);
        boolean hideMedia = GhostPolicy.shouldHideWithScope(
                account, info.dialogId, info.scopeHint, GhostPolicy.Capability.TYPING_MEDIA);
        Long lastAllowed = info.dialogId != 0L ? RECENT_ALLOWED_TYPING_MS.get(account + ":" + info.dialogId) : null;
        return shouldBlockTypingCancel(hideText, hideRecording, hideMedia, lastAllowed, System.currentTimeMillis());
    }

    static boolean shouldBlockTypingCancel(
            boolean hideText,
            boolean hideRecording,
            boolean hideMedia,
            Long lastAllowedMs,
            long nowMs) {
        if (!hideText && !hideRecording && !hideMedia) return false;
        if (hideText && hideRecording && hideMedia) return true;
        if (lastAllowedMs != null && (nowMs - lastAllowedMs) < ALLOWED_TYPING_CANCEL_WINDOW_MS) {
            return false;
        }
        return true;
    }

    private static void sendOfflineDebounced(int account) {
        final long gen = OFFLINE_PING_GEN.merge(account, 1L, Long::sum);
        // Trailing-edge debounce so the offline ping always lands AFTER the latest outgoing send/reaction.
        MainThread.postDelayed(() -> {
            Long cur = OFFLINE_PING_GEN.get(account);
            if (cur != null && cur == gen && GhostPolicy.shouldHideOnlineAfterAction()) {
                GhostActions.sendOfflineNow(account);
            }
        }, OFFLINE_AFTER_SEND_DELAY_MS);
    }
}
