package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.ghost.HideSeen;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.MappingKeys;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reconciles and clears Telegram's stuck {@code @} unread mention badge (FR-129 / BUG-084)
 * when all messages in a chat are already read (e.g. after reading on Telegram Desktop),
 * while strictly honoring Ghost Mode so read receipts are never leaked in ghosted chats.
 */
public final class FixStuckMentions {

    static final long CLEAR_COOLDOWN_MS = 30_000L;

    private static volatile boolean loaded = false;
    private static final Map<String, Long> LAST_CLEAR_MS = new ConcurrentHashMap<>();

    private FixStuckMentions() {}

    public static boolean isEnabled() {
        return ConfigManager.fixStuckMentions != null && ConfigManager.fixStuckMentions.isEnable();
    }

    public static void init() {
        if (loaded) return;
        loaded = true;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) {
                loaded = false;
                return;
            }

            String onResumeName = Obfuscate.getMethodName(MappingKeys.OWNER_BASE_FRAGMENT, MappingKeys.METHOD_ON_RESUME);
            Method onResume = ReflectHelper.findMethodInHierarchy(chatCls, onResumeName);
            if (onResume == null && !"onResume".equals(onResumeName)) {
                onResume = ReflectHelper.findMethodInHierarchy(chatCls, "onResume");
            }
            if (onResume != null) {
                HMethod.hookMethod(onResume, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!isEnabled() || param.thisObject == null) return;
                        reconcileChatMentions(param.thisObject);
                    }
                });
            }
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    /**
     * Pure-Java decision logic for clearing stale unread mentions.
     * Clears only when all messages are already read ({@code unreadCount == 0}) yet
     * {@code unreadMentionsCount > 0}, outside the per-dialog cooldown, and not in Ghost Mode.
     */
    public static boolean shouldAutoClearStaleMentions(
            boolean featureEnabled,
            boolean isGhostBlockingReads,
            int unreadCount,
            int unreadMentionsCount,
            long lastClearedMs,
            long nowMs) {
        if (!featureEnabled || isGhostBlockingReads) return false;
        if (unreadCount != 0 || unreadMentionsCount <= 0) return false;
        return lastClearedMs <= 0L || (nowMs - lastClearedMs) >= CLEAR_COOLDOWN_MS;
    }

    private static void reconcileChatMentions(Object chatActivityObj) {
        try {
            ChatActivity ca = new ChatActivity(chatActivityObj);
            long dialogId = ca.getDialogId();
            if (dialogId == 0L) return;

            int account = UserConfig.getSelectedAccount();
            boolean ghostBlocking = GhostPolicy.shouldHideRead(account, dialogId);
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null || mc.getMessagesController() == null) return;

            Object dialogObj = resolveDialog(mc.getMessagesController(), dialogId);
            if (dialogObj == null) return;

            int unreadCount = MappedReflect.getInt(dialogObj, "TLRPC$Dialog", "unread_count");
            int unreadMentions = MappedReflect.getInt(dialogObj, "TLRPC$Dialog", "unread_mentions_count");
            String key = account + ":" + dialogId;
            long now = System.currentTimeMillis();
            Long last = LAST_CLEAR_MS.get(key);
            if (!shouldAutoClearStaleMentions(
                    isEnabled(), ghostBlocking, unreadCount, unreadMentions,
                    last != null ? last : 0L, now)) {
                return;
            }

            LAST_CLEAR_MS.put(key, now);
            // 1. Zero local stale mention counter immediately
            MappedReflect.setInt(dialogObj, "TLRPC$Dialog", "unread_mentions_count", 0);

            // 2. Dispatch TL_messages_readMentions so server clears the stale badge across devices
            Object inputPeer = mc.getInputPeer(dialogId);
            if (inputPeer == null) return;
            Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_READ_MENTIONS);
            if (req == null) return;

            if (!assignInputPeer(req, inputPeer)) return;
            if (HideSeen.isHideSeenEnabled()) {
                HideSeen.markAllowedReadRequest(req);
            }
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            if (cm != null) {
                cm.sendRequest(req, RequestDelegate.run((res, err) -> {
                    // Best-effort reconciliation; no toast needed.
                }));
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object resolveDialog(Object mcObj, long dialogId) {
        if (mcObj == null) return null;
        try {
            String getDialogName = Obfuscate.getMethodName("MessagesController", "getDialog");
            Method m = ReflectHelper.findMethodExactIfExists(mcObj.getClass(), getDialogName, long.class);
            if (m == null && !"getDialog".equals(getDialogName)) {
                m = ReflectHelper.findMethodExactIfExists(mcObj.getClass(), "getDialog", long.class);
            }
            if (m != null) {
                m.setAccessible(true);
                return m.invoke(mcObj, dialogId);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean assignInputPeer(Object req, Object inputPeer) {
        try {
            String peerField = Obfuscate.getFieldName("TLRPC$TL_messages_readMentions", "peer");
            Field f = ReflectHelper.findFieldIfExists(req.getClass(), peerField);
            if (f == null && !"peer".equals(peerField)) {
                f = ReflectHelper.findFieldIfExists(req.getClass(), "peer");
            }
            if (f == null) {
                for (Field cand : req.getClass().getDeclaredFields()) {
                    if (!Modifier.isStatic(cand.getModifiers())
                            && cand.getType().isAssignableFrom(inputPeer.getClass())) {
                        f = cand;
                        break;
                    }
                }
            }
            if (f == null) return false;
            f.setAccessible(true);
            f.set(req, inputPeer);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
