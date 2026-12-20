package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.ghost.GhostRpcClassifier;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reconciles and clears Telegram's stuck {@code @} unread mention badge (FR-129 / BUG-084)
 * when all messages in a chat are already read (e.g. after reading on Telegram Desktop),
 * while strictly honoring Ghost Mode so read receipts are never leaked in ghosted chats.
 */
public final class FixStuckMentions {

    static final long CLEAR_COOLDOWN_MS = 30_000L;
    private static final int MAX_CLEAR_CACHE = 256;

    private static volatile boolean loaded = false;
    private static final Map<String, Long> LAST_CLEAR_MS =
            Collections.synchronizedMap(new LinkedHashMap<String, Long>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_CLEAR_CACHE;
                }
            });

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
        return shouldAutoClearStaleCounter(
                featureEnabled, isGhostBlockingReads, unreadCount, unreadMentionsCount, lastClearedMs, nowMs);
    }

    /**
     * Pure-Java decision logic for clearing stale unread reaction badges.
     */
    public static boolean shouldAutoClearStaleReactions(
            boolean featureEnabled,
            boolean isGhostBlockingReads,
            int unreadCount,
            int unreadReactionsCount,
            long lastClearedMs,
            long nowMs) {
        return shouldAutoClearStaleCounter(
                featureEnabled, isGhostBlockingReads, unreadCount, unreadReactionsCount, lastClearedMs, nowMs);
    }

    private static boolean shouldAutoClearStaleCounter(
            boolean featureEnabled,
            boolean isGhostBlockingReads,
            int unreadCount,
            int staleBadgeCount,
            long lastClearedMs,
            long nowMs) {
        if (!featureEnabled || isGhostBlockingReads) return false;
        if (unreadCount != 0 || staleBadgeCount <= 0) return false;
        return lastClearedMs <= 0L || (nowMs - lastClearedMs) >= CLEAR_COOLDOWN_MS;
    }

    private static void reconcileChatMentions(Object chatActivityObj) {
        try {
            ChatActivity ca = new ChatActivity(chatActivityObj);
            long dialogId = ca.getDialogId();
            if (dialogId == 0L) return;

            int account = ca.getCurrentAccount();
            boolean ghostBlocking = GhostPolicy.shouldHideRead(account, dialogId);
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null || mc.getMessagesController() == null) return;

            Object dialogObj = resolveDialog(mc.getMessagesController(), dialogId);
            if (dialogObj == null) return;

            int unreadCount = MappedReflect.getInt(dialogObj, "TLRPC$Dialog", "unread_count");
            int unreadMentions = MappedReflect.getInt(dialogObj, "TLRPC$Dialog", "unread_mentions_count");
            int unreadReactions = MappedReflect.getInt(dialogObj, "TLRPC$Dialog", "unread_reactions_count");
            long now = System.currentTimeMillis();
            boolean enabled = isEnabled();

            String mentionsKey = account + ":" + dialogId + ":m";
            Long lastMentions = LAST_CLEAR_MS.get(mentionsKey);
            boolean clearMentions = shouldAutoClearStaleMentions(
                    enabled, ghostBlocking, unreadCount, unreadMentions,
                    lastMentions != null ? lastMentions : 0L, now);

            String reactionsKey = account + ":" + dialogId + ":r";
            Long lastReactions = LAST_CLEAR_MS.get(reactionsKey);
            boolean clearReactions = shouldAutoClearStaleReactions(
                    enabled, ghostBlocking, unreadCount, unreadReactions,
                    lastReactions != null ? lastReactions : 0L, now);

            if (!clearMentions && !clearReactions) {
                return;
            }

            Object inputPeer = mc.getInputPeer(dialogId);
            if (inputPeer == null) return;

            boolean anyDispatched = false;
            if (clearMentions && dispatchReadRequest(
                    account, inputPeer, ClassNames.TL_MESSAGES_READ_MENTIONS, "TLRPC$TL_messages_readMentions")) {
                LAST_CLEAR_MS.put(mentionsKey, now);
                MappedReflect.setInt(dialogObj, "TLRPC$Dialog", "unread_mentions_count", 0);
                anyDispatched = true;
            }
            if (clearReactions && dispatchReadRequest(
                    account, inputPeer, ClassNames.TL_MESSAGES_READ_REACTIONS, "TLRPC$TL_messages_readReactions")) {
                LAST_CLEAR_MS.put(reactionsKey, now);
                MappedReflect.setInt(dialogObj, "TLRPC$Dialog", "unread_reactions_count", 0);
                anyDispatched = true;
            }
            if (anyDispatched) {
                NotificationCenter.postDialogsNeedReload(account);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean dispatchReadRequest(int account, Object inputPeer, String tlClassName, String tlClassKey) {
        if (inputPeer == null) return false;
        Object req = ClassLoad.newTlInstance(tlClassName);
        if (req == null) return false;
        if (!assignInputPeer(req, tlClassKey, inputPeer)) return false;
        if (GhostPolicy.isHideReadPotentiallyActive()) {
            GhostRpcClassifier.allowRequest(req);
        }
        ConnectionsManager cm = ConnectionsManager.getInstance(account);
        if (cm == null) return false;
        cm.sendRequest(req, RequestDelegate.run((res, err) -> {
            // Best-effort reconciliation; no toast needed.
        }));
        return true;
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

    private static boolean assignInputPeer(Object req, String tlClassKey, Object inputPeer) {
        try {
            String peerField = Obfuscate.getFieldName(tlClassKey, "peer");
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
