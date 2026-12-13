package com.magiii.televipnext.features.chats.automation;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.xposed.pipelines.NotificationsPipeline;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Hooks {@code NotificationsController#processNewMessages} to send an automatic Out-of-Office
 * reply on newly received private messages with strict per-peer cooldown and loop prevention.
 */
public final class AutoReplyHooks {

    private static final int MAX_COOLDOWN_CACHE = 512;

    private static final Map<String, Long> LAST_REPLY_MS = new LinkedHashMap<String, Long>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > MAX_COOLDOWN_CACHE;
        }
    };
    private static volatile boolean initialized = false;

    private AutoReplyHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            NotificationsPipeline.registerObserver(
                    "auto_reply",
                    NotificationsPipeline.PRIORITY_AUTO_REPLY,
                    ctx -> {
                        AutoReplyConfig.State cfg = AutoReplyConfig.peek();
                        if (!cfg.enabled || cfg.replyText == null || cfg.replyText.trim().isEmpty()) return;
                        List<Object> list = ctx.getObserverMessages();
                        if (list.isEmpty()) return;
                        try {
                            int account = ctx.account;
                            long selfId = UserConfig.getInstance(account).getClientUserId();
                            long now = System.currentTimeMillis();

                            for (Object rawMsgObj : list) {
                                if (rawMsgObj == null) continue;
                                Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
                                if (owner == null) continue;
                                boolean isOut = MappedReflect.getBoolean(owner, "TLRPC$Message", "out", false);
                                long dialogId = MessageObject.resolveDialogId(rawMsgObj, owner);
                                if (dialogId == 0L) continue;
                                if (com.magiii.televipnext.core.privacy.PrivacyContext.isHiddenDialog(account, dialogId)
                                        || com.magiii.televipnext.core.privacy.PrivacyContext.isEncryptedDialog(dialogId)) {
                                    continue;
                                }

                                // Ignore messages older than 90s (sync backlog on reconnect)
                                int msgDateSec = MappedReflect.getInt(owner, "TLRPC$Message", "date", 0);
                                if (msgDateSec > 0 && Math.abs((now / 1000L) - msgDateSec) > 90L) continue;

                                boolean isService = MappedReflect.getObject(owner, "TLRPC$Message", "action") != null
                                        || owner.getClass().getSimpleName().contains("MessageService");
                                String incomingText = MappedReflect.getString(owner, "TLRPC$Message", "message");
                                if (!AutoReplyConfig.matchesIncomingMessage(cfg, incomingText, isService)) {
                                    continue;
                                }

                                if (dialogId < 0L && isBroadcastChannel(account, -dialogId)) {
                                    continue;
                                }

                                long senderUid = dialogId > 0L ? dialogId : extractSenderUserId(owner);
                                boolean isBot = senderUid > 0L && isBotUser(account, senderUid);
                                String key = account + ":" + dialogId;
                                synchronized (LAST_REPLY_MS) {
                                    Long val = LAST_REPLY_MS.get(key);
                                    long lastTs = val != null ? val : 0L;
                                    if (!AutoReplyConfig.shouldAutoReply(cfg, dialogId, selfId, isOut, isBot, lastTs, now)) {
                                        continue;
                                    }
                                    LAST_REPLY_MS.put(key, now);
                                }
                                final String reply = cfg.replyText.trim();
                                final int fAcc = account;
                                final long fDid = dialogId;
                                MainThread.postDelayed(
                                        () -> ForwardAsCopyHelper.sendPlainTextToPeer(fAcc, fDid, reply, true),
                                        900L);
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    });
        } catch (Throwable t) {
            initialized = false;
            Logger.e(t);
        }
    }

    private static long extractSenderUserId(Object owner) {
        if (owner == null) return 0L;
        Object fromId = MappedReflect.getObject(owner, "TLRPC$Message", "from_id");
        if (fromId == null) return 0L;
        return MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id", 0L);
    }

    private static boolean isBroadcastChannel(int account, long chatId) {
        if (chatId <= 0L) return false;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null) return false;
            Object chat = mc.getChat(chatId);
            if (chat == null) return false;
            return MappedReflect.getBoolean(chat, "TLRPC$Chat", "broadcast", false)
                    && !MappedReflect.getBoolean(chat, "TLRPC$Chat", "megagroup", false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isBotUser(int account, long userId) {
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null) return false;
            Object user = mc.getUser(userId);
            return user != null && MappedReflect.getBoolean(user, "TLRPC$User", "bot", false);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
