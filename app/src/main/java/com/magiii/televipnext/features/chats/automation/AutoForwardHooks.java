package com.magiii.televipnext.features.chats.automation;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.chats.ChatComposerHooks;
import com.magiii.televipnext.features.chats.ForumTopicsHelper;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.messages.forward.ForwardPeerActions;
import com.magiii.televipnext.xposed.pipelines.NotificationsPipeline;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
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

import com.magiii.televipnext.core.utils.MainThread;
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
                                long sourceDid = MessageObject.resolveDialogId(rawMsgObj, owner);
                                int msgId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
                                if (sourceDid == 0L || msgId <= 0) continue;
                                if (com.magiii.televipnext.core.privacy.PrivacyContext.isHiddenDialog(account, sourceDid)
                                        || com.magiii.televipnext.core.privacy.PrivacyContext.isEncryptedDialog(sourceDid)) {
                                    continue;
                                }

                                long fwdOriginDid = extractForwardedFromDialogId(owner);
                                boolean fwdFromSelf = isForwardedFromSelf(fwdOriginDid, selfId, sourceDid);
                                boolean hasMedia = hasNonEmptyMedia(owner);
                                String text = MappedReflect.getString(owner, "TLRPC$Message", "message");
                                String mediaFp = extractMediaFingerprint(owner);
                                if (isRecentCopyFingerprint(account, sourceDid, text, mediaFp, nowMs)) continue;

                                List<AutoForwardConfig.Rule> rules = AutoForwardConfig.matchRules(
                                        cfg, selfId, sourceDid, isOut, fwdFromSelf, hasMedia, text);
                                if (rules.isEmpty()) continue;

                                for (AutoForwardConfig.Rule rule : rules) {
                                    if (fwdOriginDid != 0L && fwdOriginDid == rule.targetDialogId) {
                                        continue;
                                    }
                                    if (com.magiii.televipnext.core.privacy.PrivacyContext.isHiddenDialog(account, rule.targetDialogId)
                                            || com.magiii.televipnext.core.privacy.PrivacyContext.isEncryptedDialog(rule.targetDialogId)) {
                                        continue;
                                    }
                                    String dedupKey = account + ":" + sourceDid + ":" + msgId + "->" + rule.targetDialogId
                                            + (rule.targetTopicId > 0L ? ("#" + rule.targetTopicId) : "");
                                    if (isProcessed(dedupKey)) continue;
                                    if (!RATE_LIMITER.tryAcquire(nowMs)) break;
                                    if (!markProcessedOnce(dedupKey)) continue;

                                    if (rule.hideSenderName) {
                                        recordCopyFingerprint(
                                                account, rule.targetDialogId,
                                                rule.hideCaption ? "" : text, mediaFp, nowMs);
                                    }
                                    final Object fMsg = rawMsgObj;
                                    final int fAcc = account;
                                    final long fTarget = rule.targetDialogId;
                                    final long fTargetTopicId = rule.targetTopicId;
                                    final boolean fHideSender = rule.hideSenderName;
                                    final boolean fHideCaption = rule.hideCaption;
                                    final String fCopyText = rule.hideCaption ? "" : text;
                                    final String fMediaFp = mediaFp;
                                    MainThread.postDelayed(() ->
                                            dispatchForward(fAcc, fMsg, fTarget, fTargetTopicId, fHideSender, fHideCaption, fCopyText, fMediaFp, dedupKey), 600L);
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

    static boolean isProcessed(String key) {
        synchronized (PROCESSED_KEYS) {
            return PROCESSED_KEYS.contains(key);
        }
    }

    static void unmarkProcessed(String key) {
        synchronized (PROCESSED_KEYS) {
            PROCESSED_KEYS.remove(key);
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

    static String buildCopyFingerprintKey(int account, long dialogId, String text, String mediaFingerprint) {
        String trimmed = text != null ? text.trim() : "";
        String mediaPart = mediaFingerprint != null ? mediaFingerprint.trim() : "";
        if (trimmed.isEmpty() && mediaPart.isEmpty()) return null;
        if (!trimmed.isEmpty() && mediaPart.isEmpty()) {
            return account + ":" + dialogId + ":t:" + trimmed.hashCode();
        }
        return account + ":" + dialogId + ":m:" + trimmed.hashCode() + ":" + mediaPart;
    }

    private static String extractMediaFingerprint(Object owner) {
        if (!hasNonEmptyMedia(owner)) return null;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return null;
        Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
        if (photo != null) {
            long pid = MappedReflect.getLong(photo, "TLRPC$Photo", "id", 0L);
            return pid != 0L ? ("photo:" + pid) : "photo";
        }
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc != null) {
            long did = MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L);
            if (did != 0L) return "doc:" + did;
            long size = MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L);
            String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
            return "doc:" + size + ":" + (mime != null ? mime : "");
        }
        return "media:" + media.getClass().getName();
    }

    private static void recordCopyFingerprint(
            int account, long targetDialogId, String text, String mediaFingerprint, long nowMs) {
        String fp = buildCopyFingerprintKey(account, targetDialogId, text, mediaFingerprint);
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

    private static boolean isRecentCopyFingerprint(
            int account, long sourceDialogId, String text, String mediaFingerprint, long nowMs) {
        String fp = buildCopyFingerprintKey(account, sourceDialogId, text, mediaFingerprint);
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
            int account,
            Object rawMsgObj,
            long targetDialogId,
            long targetTopicId,
            boolean hideSender,
            boolean hideCaption,
            String copyText,
            String mediaFp,
            String dedupKey) {
        try {
            if (hideSender) {
                if (!ForwardPeerActions.copyMessageToPeer(account, rawMsgObj, targetDialogId, targetTopicId, hideCaption)) {
                    unmarkProcessed(dedupKey);
                }
                return;
            }
            Object replyToTopMsg = targetTopicId > 0L
                    ? ForumTopicsHelper.buildSyntheticTopicReplyMessage(account, rawMsgObj, targetDialogId, targetTopicId)
                    : null;
            // Match exact SendMessagesHelper forward overload returning int (never invoke arbitrary methods with nulls)
            Class<?> smhCls = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhCls != null) {
                String getInst = Obfuscate.getMethodName("SendMessagesHelper", "getInstance");
                Object smh = ReflectHelper.callStaticMethod(smhCls, getInst, account);
                if (smh != null) {
                    Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                    Method fwdMethod = findExactForwardMethod(smhCls, msgObjCls, replyToTopMsg != null);
                    if (fwdMethod != null) {
                        ArrayList<Object> msgs = new ArrayList<>(1);
                        msgs.add(rawMsgObj);
                        Object[] args = buildForwardArgs(
                                fwdMethod.getParameterTypes(), msgs, targetDialogId, hideCaption, replyToTopMsg);
                        if (args != null) {
                            fwdMethod.setAccessible(true);
                            final Method targetMethod = fwdMethod;
                            final Object targetSmh = smh;
                            final Throwable[] invokeErr = new Throwable[1];
                            ForwardAsCopyHelper.markPreserveSenderForward(account, targetDialogId);
                            ForwardAsCopyHelper.runWithBypassIntercept(() -> {
                                try {
                                    targetMethod.invoke(targetSmh, args);
                                } catch (Throwable t) {
                                    invokeErr[0] = t;
                                }
                            });
                            if (invokeErr[0] == null) {
                                return;
                            }
                            Logger.e(invokeErr[0]);
                        }
                    }
                }
            }
            // Safe fallback: record copy fingerprint before copyMessageToPeer since hideSender fell back to copy
            recordCopyFingerprint(account, targetDialogId, copyText, mediaFp, System.currentTimeMillis());
            if (!ForwardPeerActions.copyMessageToPeer(account, rawMsgObj, targetDialogId, targetTopicId, hideCaption)) {
                unmarkProcessed(dedupKey);
            }
        } catch (Throwable t) {
            unmarkProcessed(dedupKey);
            Logger.e(t);
        }
    }

    static Method findExactForwardMethod(Class<?> smhCls, Class<?> msgObjCls) {
        return findExactForwardMethod(smhCls, msgObjCls, false);
    }

    static Method findExactForwardMethod(Class<?> smhCls, Class<?> msgObjCls, boolean needTopic) {
        if (smhCls == null) return null;
        String mapped = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageForward");
        if (mapped != null && "sendMessageForward".equals(mapped)) {
            mapped = "sendMessage";
        }
        Method best7 = null;
        Method best6 = null;
        Method best9 = null;
        Method best10 = null;
        Method best11 = null;
        Method best12 = null;
        Method best15 = null;
        for (Method m : smhCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != int.class) continue;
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
            } else if (msgObjCls != null && pt.length == 9 && pt[6] == msgObjCls
                    && pt[7] == int.class && pt[8] == long.class) {
                if (best9 == null || nameMatch) best9 = m;
            } else if (msgObjCls != null && pt.length == 10 && pt[6] == msgObjCls
                    && pt[7] == int.class && pt[9] == boolean.class) {
                if (best10 == null || nameMatch) best10 = m;
            } else if (msgObjCls != null && pt.length == 11 && pt[6] == msgObjCls
                    && pt[7] == int.class && pt[8] == long.class && pt[9] == long.class) {
                if (best11 == null || nameMatch) best11 = m;
            } else if (msgObjCls != null && pt.length == 12 && pt[6] == int.class && pt[7] == msgObjCls
                    && pt[8] == int.class && pt[9] == long.class && pt[10] == long.class) {
                if (best12 == null || nameMatch) best12 = m;
            } else if (msgObjCls != null && pt.length == 15 && pt[6] == int.class && pt[7] == msgObjCls
                    && pt[8] == int.class && pt[9] == long.class && pt[10] == long.class) {
                if (best15 == null || nameMatch) best15 = m;
            }
        }
        if (needTopic) {
            if (best12 != null) return best12;
            if (best11 != null) return best11;
            if (best9 != null) return best9;
            if (best10 != null) return best10;
            return best15;
        }
        if (best7 != null) return best7;
        if (best6 != null) return best6;
        if (best9 != null) return best9;
        if (best11 != null) return best11;
        if (best12 != null) return best12;
        if (best10 != null) return best10;
        return best15;
    }

    static int resolveTopicParamIndex(Class<?>[] pt) {
        if (pt == null) return -1;
        if ((pt.length == 12 || pt.length == 15) && pt[6] == int.class && !pt[7].isPrimitive()) {
            return 7;
        }
        if ((pt.length == 9 || pt.length == 10 || pt.length == 11) && !pt[6].isPrimitive()) {
            return 6;
        }
        return -1;
    }

    static Object[] buildForwardArgs(Class<?>[] pt, ArrayList<Object> msgs, long targetDialogId, boolean hideCaption) {
        return buildForwardArgs(pt, msgs, targetDialogId, hideCaption, null);
    }

    static Object[] buildForwardArgs(
            Class<?>[] pt,
            ArrayList<Object> msgs,
            long targetDialogId,
            boolean hideCaption,
            Object replyToTopMsg) {
        if (pt == null || pt.length < 6) return null;
        if (pt.length != 6 && pt.length != 7 && pt.length != 9
                && pt.length != 10 && pt.length != 11 && pt.length != 12 && pt.length != 15) {
            return null;
        }
        int topicIdx = resolveTopicParamIndex(pt);
        if (replyToTopMsg != null && topicIdx < 0) {
            return null;
        }
        Object[] args = new Object[pt.length];
        args[0] = msgs;
        args[1] = targetDialogId;
        args[2] = Boolean.FALSE;
        args[3] = hideCaption;
        args[4] = Boolean.TRUE;
        args[5] = 0;
        for (int i = 6; i < pt.length; i++) {
            if (i == topicIdx) {
                args[i] = replyToTopMsg;
            } else if (pt[i] == int.class) {
                args[i] = 0;
            } else if (pt[i] == long.class) {
                args[i] = 0L;
            } else if (pt[i] == boolean.class) {
                args[i] = Boolean.FALSE;
            } else {
                args[i] = null;
            }
        }
        return args;
    }

    private static long extractForwardedFromDialogId(Object owner) {
        if (owner == null) return 0L;
        Object fwd = MappedReflect.getObject(owner, "TLRPC$Message", "fwd_from");
        if (fwd == null) return 0L;
        Object fromId = MappedReflect.getObject(fwd, "TLRPC$MessageFwdHeader", "from_id");
        if (fromId == null) return 0L;
        long uid = MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id", 0L);
        if (uid > 0L) return uid;
        long cid = MappedReflect.getLong(fromId, "TLRPC$Peer", "channel_id", 0L);
        if (cid > 0L) return -cid;
        long gid = MappedReflect.getLong(fromId, "TLRPC$Peer", "chat_id", 0L);
        return gid > 0L ? -gid : 0L;
    }

    static boolean isForwardedFromSelf(long fwdOriginDid, long selfId, long sourceDid) {
        if (fwdOriginDid == 0L) return false;
        if (selfId > 0L && fwdOriginDid == selfId) return true;
        return sourceDid != 0L && fwdOriginDid == sourceDid;
    }

    private static boolean hasNonEmptyMedia(Object owner) {
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        return !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty")
                && !ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_WEBPAGE, "TL_messageMediaWebPage");
    }
}
