package com.magiii.televipnext.features.chats;

import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.messages.ForwardAsCopyHelper;
import com.magiii.televipnext.hooks.NotificationsPipeline;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runtime hooks for Auto-Forwarding Rules: watches newly received messages in
 * {@code NotificationsController#processNewMessages} and dispatches forwards cleanly with
 * dedup loop-prevention and 20/min sliding-window rate limiting.
 */
public final class AutoForwardHooks {

    private static final int MAX_DEDUP_ENTRIES = 512;
    private static final int MAX_COPY_FINGERPRINTS = 128;
    private static final long COPY_FINGERPRINT_TTL_MS = 60_000L;
    private static volatile boolean initialized = false;
    private static final AutoForwardConfig.RateLimiter RATE_LIMITER =
            new AutoForwardConfig.RateLimiter(AutoForwardConfig.MAX_FORWARDS_PER_MINUTE);
    private static final Set<String> PROCESSED_KEYS = Collections.synchronizedSet(new LinkedHashSet<>());
    private static final Map<String, Long> RECENT_COPY_FINGERPRINTS = new LinkedHashMap<>(64, 0.75f, true);

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private AutoForwardHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            NotificationsPipeline.registerObserver(
                    "auto_forward",
                    NotificationsPipeline.PRIORITY_AUTO_FORWARD,
                    ctx -> {
                        AutoForwardConfig.State cfg = AutoForwardConfig.load();
                        if (!cfg.enabled || cfg.rules.isEmpty()) return;
                        List<Object> list = ctx.getObserverMessages();
                        if (list.isEmpty()) return;
                        try {
                            int account = ctx.account;
                            long selfId = UserConfig.getInstance(account).getClientUserId();
                            long nowMs = System.currentTimeMillis();

                            for (Object rawMsgObj : list) {
                                if (rawMsgObj == null) continue;
                                Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
                                if (owner == null) continue;

                                // Skip backlog older than 120s on reconnect
                                int msgDateSec = MappedReflect.getInt(owner, "TLRPC$Message", "date", 0);
                                if (msgDateSec > 0 && Math.abs((nowMs / 1000L) - msgDateSec) > 120L) continue;

                                boolean isOut = MappedReflect.getBoolean(owner, "TLRPC$Message", "out", false);
                                if (isServiceMessage(owner)) continue;
                                long sourceDid = resolveDialogId(rawMsgObj, owner);
                                int msgId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
                                if (sourceDid == 0L || msgId <= 0) continue;
                                if (com.magiii.televipnext.core.privacy.PrivacyContext.isHiddenDialog(account, sourceDid)
                                        || com.magiii.televipnext.core.privacy.PrivacyContext.isEncryptedDialog(sourceDid)) {
                                    continue;
                                }

                                boolean fwdFromSelf = isForwardedFromSelf(owner, selfId);
                                boolean hasMedia = hasNonEmptyMedia(owner);
                                String text = MappedReflect.getString(owner, "TLRPC$Message", "message");
                                if (isRecentCopyFingerprint(account, sourceDid, text, nowMs)) continue;

                                List<AutoForwardConfig.Rule> rules = AutoForwardConfig.matchRules(
                                        cfg, selfId, sourceDid, isOut, fwdFromSelf, hasMedia, text);
                                if (rules.isEmpty()) continue;

                                for (AutoForwardConfig.Rule rule : rules) {
                                    if (com.magiii.televipnext.core.privacy.PrivacyContext.isHiddenDialog(account, rule.targetDialogId)
                                            || com.magiii.televipnext.core.privacy.PrivacyContext.isEncryptedDialog(rule.targetDialogId)) {
                                        continue;
                                    }
                                    String dedupKey = account + ":" + sourceDid + ":" + msgId + "->" + rule.targetDialogId;
                                    if (!markProcessedOnce(dedupKey)) continue;
                                    if (!RATE_LIMITER.tryAcquire(nowMs)) break;

                                    if (rule.hideSenderName) {
                                        recordCopyFingerprint(account, rule.targetDialogId, text, nowMs);
                                    }
                                    final Object fMsg = rawMsgObj;
                                    final int fAcc = account;
                                    final long fTarget = rule.targetDialogId;
                                    final boolean fHideSender = rule.hideSenderName;
                                    final boolean fHideCaption = rule.hideCaption;
                                    MainHandlerHolder.INSTANCE.postDelayed(() ->
                                            dispatchForward(fAcc, fMsg, fTarget, fHideSender, fHideCaption), 600L);
                                }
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

    static boolean markProcessedOnce(String key) {
        synchronized (PROCESSED_KEYS) {
            if (PROCESSED_KEYS.contains(key)) return false;
            if (PROCESSED_KEYS.size() >= MAX_DEDUP_ENTRIES) {
                Iterator<String> it = PROCESSED_KEYS.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            PROCESSED_KEYS.add(key);
            return true;
        }
    }

    static void clearProcessedKeysForTest() {
        PROCESSED_KEYS.clear();
        synchronized (RECENT_COPY_FINGERPRINTS) {
            RECENT_COPY_FINGERPRINTS.clear();
        }
    }

    private static boolean isServiceMessage(Object owner) {
        if (owner == null) return true;
        if (MappedReflect.getObject(owner, "TLRPC$Message", "action") != null) return true;
        return owner.getClass().getSimpleName().contains("MessageService");
    }

    private static String buildCopyFingerprintKey(int account, long dialogId, String text) {
        if (text == null) return null;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return null;
        return account + ":" + dialogId + ":" + trimmed.hashCode();
    }

    private static void recordCopyFingerprint(int account, long targetDialogId, String text, long nowMs) {
        String fp = buildCopyFingerprintKey(account, targetDialogId, text);
        if (fp == null) return;
        synchronized (RECENT_COPY_FINGERPRINTS) {
            if (RECENT_COPY_FINGERPRINTS.size() >= MAX_COPY_FINGERPRINTS) {
                Iterator<Map.Entry<String, Long>> it = RECENT_COPY_FINGERPRINTS.entrySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            RECENT_COPY_FINGERPRINTS.put(fp, nowMs);
        }
    }

    private static boolean isRecentCopyFingerprint(int account, long sourceDialogId, String text, long nowMs) {
        String fp = buildCopyFingerprintKey(account, sourceDialogId, text);
        if (fp == null) return false;
        synchronized (RECENT_COPY_FINGERPRINTS) {
            Long ts = RECENT_COPY_FINGERPRINTS.get(fp);
            if (ts == null) return false;
            if (nowMs - ts > COPY_FINGERPRINT_TTL_MS) {
                RECENT_COPY_FINGERPRINTS.remove(fp);
                return false;
            }
            return true;
        }
    }

    private static void dispatchForward(
            int account, Object rawMsgObj, long targetDialogId, boolean hideSender, boolean hideCaption) {
        try {
            if (hideSender) {
                ForwardAsCopyHelper.copyMessageToPeer(account, rawMsgObj, targetDialogId, hideCaption);
                return;
            }
            // Match exact SendMessagesHelper forward overload returning int (never invoke arbitrary methods with nulls)
            Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhCls != null) {
                String getInst = Obfuscate.getMethodName("SendMessagesHelper", "getInstance");
                Object smh = ReflectHelper.callStaticMethod(smhCls, getInst, account);
                if (smh != null) {
                    Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                    Method fwdMethod = findExactForwardMethod(smhCls, msgObjCls);
                    if (fwdMethod != null) {
                        ArrayList<Object> msgs = new ArrayList<>(1);
                        msgs.add(rawMsgObj);
                        Object[] args = buildForwardArgs(fwdMethod.getParameterTypes(), msgs, targetDialogId, hideCaption);
                        if (args != null) {
                            fwdMethod.setAccessible(true);
                            fwdMethod.invoke(smh, args);
                            return;
                        }
                    }
                }
            }
            // Safe fallback
            ForwardAsCopyHelper.copyMessageToPeer(account, rawMsgObj, targetDialogId, hideCaption);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static Method findExactForwardMethod(Class<?> smhCls, Class<?> msgObjCls) {
        if (smhCls == null) return null;
        String mapped = Obfuscate.getMethodName("SendMessagesHelper", "sendMessage");
        Method best7 = null;
        Method best6 = null;
        Method best9 = null;
        for (Method m : smhCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != int.class) continue;
            if (mapped != null && !mapped.isEmpty() && !"sendMessage".equals(mapped)
                    && !mapped.equals(m.getName()) && !"sendMessage".equals(m.getName())) {
                // Still allow matching if Obfuscate wasn't mapped for this overload, but prefer exact signature below
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 6 || pt[0] != ArrayList.class || pt[1] != long.class
                    || pt[2] != boolean.class || pt[3] != boolean.class
                    || pt[4] != boolean.class || pt[5] != int.class) {
                continue;
            }
            boolean nameMatch = "sendMessage".equals(m.getName()) || (mapped != null && mapped.equals(m.getName()));
            if (pt.length == 7 && pt[6] == long.class) {
                if (best7 == null || nameMatch) best7 = m;
            } else if (pt.length == 6) {
                if (best6 == null || nameMatch) best6 = m;
            } else if (pt.length == 9 && msgObjCls != null && pt[6] == msgObjCls
                    && pt[7] == int.class && pt[8] == long.class) {
                if (best9 == null || nameMatch) best9 = m;
            }
        }
        if (best7 != null) return best7;
        if (best6 != null) return best6;
        return best9;
    }

    static Object[] buildForwardArgs(Class<?>[] pt, ArrayList<Object> msgs, long targetDialogId, boolean hideCaption) {
        if (pt == null || pt.length < 6) return null;
        if (pt.length == 7) {
            return new Object[]{msgs, targetDialogId, Boolean.FALSE, hideCaption, Boolean.TRUE, 0, 0L};
        }
        if (pt.length == 6) {
            return new Object[]{msgs, targetDialogId, Boolean.FALSE, hideCaption, Boolean.TRUE, 0};
        }
        if (pt.length == 9) {
            return new Object[]{msgs, targetDialogId, Boolean.FALSE, hideCaption, Boolean.TRUE, 0, null, 0, 0L};
        }
        return null;
    }

    private static boolean isForwardedFromSelf(Object owner, long selfId) {
        if (owner == null || selfId <= 0L) return false;
        Object fwd = MappedReflect.getObject(owner, "TLRPC$Message", "fwd_from");
        if (fwd == null) return false;
        Object fromId = MappedReflect.getObject(fwd, "TLRPC$MessageFwdHeader", "from_id");
        if (fromId != null) {
            long uid = MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id", 0L);
            if (uid == selfId) return true;
        }
        return false;
    }

    private static boolean hasNonEmptyMedia(Object owner) {
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        return !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty")
                && !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_WEBPAGE, "TL_messageMediaWebPage");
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
}
