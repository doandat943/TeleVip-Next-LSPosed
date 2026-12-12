package com.magiii.televipnext.features.chats;

import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.hooks.NotificationsPipeline;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hooks {@code NotificationsController#processNewMessages} to send an automatic Out-of-Office
 * reply on newly received private messages with strict per-peer cooldown and loop prevention.
 */
public final class AutoReplyHooks {

    private static final int MAX_COOLDOWN_CACHE = 512;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }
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
                                long dialogId = resolveDialogId(rawMsgObj, owner);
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

                                boolean isBot = dialogId > 0L && isBotUser(account, dialogId);
                                String key = account + ":" + dialogId;
                                long lastTs;
                                synchronized (LAST_REPLY_MS) {
                                    Long val = LAST_REPLY_MS.get(key);
                                    lastTs = val != null ? val : 0L;
                                }
                                if (!AutoReplyConfig.shouldAutoReply(cfg, dialogId, selfId, isOut, isBot, lastTs, now)) {
                                    continue;
                                }
                                synchronized (LAST_REPLY_MS) {
                                    LAST_REPLY_MS.put(key, now);
                                }
                                final String reply = cfg.replyText.trim();
                                final int fAcc = account;
                                final long fDid = dialogId;
                                MainHandlerHolder.INSTANCE.postDelayed(() -> sendPlainText(fAcc, fDid, reply), 900L);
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

    private static long resolveDialogId(Object rawMsgObj, Object owner) {
        try {
            String mName = Obfuscate.getMethodName("MessageObject", "getDialogId");
            for (String candidate : new String[]{mName, "getDialogId"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                Method m0 = ReflectHelper.findMethodExactIfExists(rawMsgObj.getClass(), candidate);
                if (m0 != null && !Modifier.isStatic(m0.getModifiers()) && m0.getReturnType() == long.class) {
                    Object r = m0.invoke(rawMsgObj);
                    if (r instanceof Long && (Long) r != 0L) return (Long) r;
                }
                if (owner != null) {
                    for (Method m1 : rawMsgObj.getClass().getDeclaredMethods()) {
                        if (Modifier.isStatic(m1.getModifiers()) && candidate.equals(m1.getName())
                                && m1.getParameterCount() == 1 && m1.getReturnType() == long.class
                                && m1.getParameterTypes()[0].isInstance(owner)) {
                            m1.setAccessible(true);
                            Object r = m1.invoke(null, owner);
                            if (r instanceof Long && (Long) r != 0L) return (Long) r;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        long directDialogId = MappedReflect.getLong(owner, "TLRPC$Message", "dialog_id", 0L);
        if (directDialogId != 0L) return directDialogId;
        Object peerId = MappedReflect.getObject(owner, "TLRPC$Message", "peer_id");
        if (peerId != null) {
            long uid = MappedReflect.getLong(peerId, "TLRPC$Peer", "user_id", 0L);
            if (uid > 0L) return uid;
            long cid = MappedReflect.getLong(peerId, "TLRPC$Peer", "chat_id", 0L);
            if (cid > 0L) return -cid;
            long chid = MappedReflect.getLong(peerId, "TLRPC$Peer", "channel_id", 0L);
            if (chid > 0L) return -chid;
        }
        return 0L;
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

    private static void sendPlainText(int account, long peerId, String text) {
        try {
            Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            if (smhCls == null || paramsCls == null) return;
            String getInst = Obfuscate.getMethodName("SendMessagesHelper", "getInstance");
            Object smh = ReflectHelper.callStaticMethod(smhCls, getInst, account);
            if (smh == null) return;

            String ofText = Obfuscate.getMethodName("SendMessageParams", "ofText");
            Object params = null;
            for (Method m : paramsCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                if (!ofText.equals(m.getName()) && !"of".equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 2 && pt[0] == String.class && pt[1] == long.class) {
                    Object[] args = new Object[pt.length];
                    args[0] = text;
                    args[1] = peerId;
                    for (int i = 2; i < pt.length; i++) {
                        if (pt[i] == boolean.class) args[i] = false;
                        else if (pt[i] == int.class) args[i] = 0;
                        else if (pt[i] == long.class) args[i] = 0L;
                    }
                    m.setAccessible(true);
                    params = m.invoke(null, args);
                    if (params != null) break;
                }
            }
            if (params == null) return;
            String sendM = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
            Method sendMethod = ReflectHelper.findMethodExactIfExists(smhCls, sendM, paramsCls);
            if (sendMethod == null && !"sendMessage".equals(sendM)) {
                sendMethod = ReflectHelper.findMethodExactIfExists(smhCls, "sendMessage", paramsCls);
            }
            if (sendMethod != null) {
                sendMethod.setAccessible(true);
                sendMethod.invoke(smh, params);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
