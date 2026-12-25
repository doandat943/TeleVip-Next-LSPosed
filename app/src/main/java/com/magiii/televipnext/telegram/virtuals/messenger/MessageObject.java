package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public class MessageObject {

    private final Object messageObject;

    public MessageObject(Object obj){
        messageObject = obj;
    }

    public TLRPC.Message getMessageOwner() {
        Object raw = MappedReflect.getObject(messageObject, "MessageObject", "messageOwner");
        return raw != null ? new TLRPC.Message(raw) : null;
    }

    public long getDialogId() {
        if (messageObject != null) {
            try {
                String method = Obfuscate.getMethodName("MessageObject", "getDialogId");
                for (String candidate : new String[]{method, "getDialogId"}) {
                    if (candidate == null || candidate.isEmpty()) continue;
                    Method m = ReflectHelper.findMethodExactIfExists(messageObject.getClass(), candidate);
                    if (m != null && !Modifier.isStatic(m.getModifiers())
                            && m.getReturnType() == long.class) {
                        m.setAccessible(true);
                        Object r = m.invoke(messageObject);
                        if (r instanceof Number) {
                            return ((Number) r).longValue();
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        TLRPC.Message owner = getMessageOwner();
        if (owner != null && owner.get_Message() != null) {
            long d = getDialogId(owner);
            if (d != 0L) return d;
            return MappedReflect.getLong(owner.get_Message(), "TLRPC$Message", "dialog_id", 0L);
        }
        return 0L;
    }

    public boolean isVoice() {
        if (messageObject == null) return false;
        try {
            String mapped = Obfuscate.getMethodName("MessageObject", "isVoice");
            for (String candidate : new String[]{mapped, "isVoice"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                Method m = ReflectHelper.findMethodInHierarchy(messageObject.getClass(), candidate);
                if (m != null && !Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == boolean.class) {
                    m.setAccessible(true);
                    Object r = m.invoke(messageObject);
                    return r instanceof Boolean && (Boolean) r;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static long getDialogId(TLRPC.Message message) {
        if (message == null || message.get_Message() == null) return 0L;
        Object rawMsg = message.get_Message();
        Class<?> cls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
        if (cls != null) {
            String mStatic = Obfuscate.getMethodName("MessageObject", "getDialogIdStatic");
            for (String candidate : new String[]{mStatic, "getDialogId"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Method m : c.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers()) && candidate.equals(m.getName())
                                && m.getParameterCount() == 1 && m.getReturnType() == long.class
                                && m.getParameterTypes()[0].isInstance(rawMsg)) {
                            try {
                                m.setAccessible(true);
                                Object r = m.invoke(null, rawMsg);
                                return r instanceof Number ? ((Number) r).longValue() : 0L;
                            } catch (Throwable ignored) {
                                break;
                            }
                        }
                    }
                }
            }
        }
        return resolveDialogId(null, rawMsg);
    }

    /**
     * Resolves the Telegram dialog ID from a {@code MessageObject} and/or its backing
     * {@code TLRPC$Message} owner across obfuscated and unobfuscated client builds.
     */
    public static long resolveDialogId(Object rawMsgObj, Object owner) {
        if (rawMsgObj != null) {
            try {
                String mName = Obfuscate.getMethodName("MessageObject", "getDialogId");
                String mStatic = Obfuscate.getMethodName("MessageObject", "getDialogIdStatic");
                for (String candidate : new String[]{mName, "getDialogId"}) {
                    if (candidate == null || candidate.isEmpty()) continue;
                    Method m0 = ReflectHelper.findMethodExactIfExists(rawMsgObj.getClass(), candidate);
                    if (m0 != null && !Modifier.isStatic(m0.getModifiers()) && m0.getReturnType() == long.class) {
                        Object r = m0.invoke(rawMsgObj);
                        if (r instanceof Long && (Long) r != 0L) return (Long) r;
                    }
                }
                if (owner != null) {
                    for (String candidate : new String[]{mStatic, mName, "getDialogId"}) {
                        if (candidate == null || candidate.isEmpty()) continue;
                        for (Class<?> c = rawMsgObj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                            for (Method m1 : c.getDeclaredMethods()) {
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
                }
            } catch (Throwable ignored) {}
        }
        if (owner == null) return 0L;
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

    public Object getMessageObject(){
        return messageObject;
    }

    /**
     * Returns {@code true} when {@code tlMsg} has an expanded, finalized, non-empty voice transcript.
     */
    public static boolean isVoiceTranscriptionReady(Object tlMsg) {
        if (tlMsg == null) return false;
        if (!MappedReflect.getBoolean(tlMsg, "TLRPC$Message", "voiceTranscriptionOpen", false)) {
            return false;
        }
        if (!MappedReflect.getBoolean(tlMsg, "TLRPC$Message", "voiceTranscriptionFinal", false)) {
            return false;
        }
        String transcript = MappedReflect.getString(tlMsg, "TLRPC$Message", "voiceTranscription");
        return transcript != null && !transcript.trim().isEmpty();
    }

    /**
     * Returns the trimmed voice transcript when expanded and finalized, or {@code ""} otherwise.
     */
    public static String extractVoiceTranscriptionText(Object tlMsg) {
        if (!isVoiceTranscriptionReady(tlMsg)) return "";
        String transcript = MappedReflect.getString(tlMsg, "TLRPC$Message", "voiceTranscription");
        return transcript != null ? transcript.trim() : "";
    }

    /**
     * Extracts trimmed user-authored text, caption, or finalized open voice transcript from a {@code MessageObject}.
     *
     * <p>Checks an expanded, finalized {@code voiceTranscription} first, then {@code messageOwner.message},
     * then {@code caption}. Only falls back to {@code messageText} when {@code messageOwner} (or its
     * {@code message} field) is unavailable, because Telegram populates {@code messageText} with localized
     * media placeholders such as {@code "Photo"} or {@code "Video"} on captionless media messages.</p>
     */
    public static String extractText(Object rawMsgObj) {
        if (rawMsgObj == null) return "";
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        boolean hasResolvableOwnerMessage = false;
        if (owner != null) {
            String voiceText = extractVoiceTranscriptionText(owner);
            if (!voiceText.isEmpty()) return voiceText;
            hasResolvableOwnerMessage = MappedReflect.probeField(owner.getClass(), "TLRPC$Message", "message") != null;
            String msg = MappedReflect.getString(owner, "TLRPC$Message", "message");
            if (msg != null && !msg.trim().isEmpty()) return msg.trim();
        }
        Object cap = MappedReflect.getObject(rawMsgObj, "MessageObject", "caption");
        if (cap instanceof CharSequence) {
            String s = cap.toString().trim();
            if (!s.isEmpty()) return s;
        }
        if (hasResolvableOwnerMessage) {
            return "";
        }
        Object txt = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageText");
        if (txt instanceof CharSequence) {
            String s = txt.toString().trim();
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    public static boolean isVoiceDocument(Object document) {
        return hasDocumentAttributeFlag(
                document, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "AttributeAudio", MappingKeys.FIELD_VOICE);
    }

    public static boolean isRoundVideoDocument(Object document) {
        return hasDocumentAttributeFlag(
                document, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo", MappingKeys.FIELD_ROUND_MESSAGE);
    }

    public static boolean isVoiceOrRoundVideo(Object rawMsgObj) {
        if (rawMsgObj == null) return false;
        MessageObject mo = new MessageObject(rawMsgObj);
        if (mo.isVoice()) return true;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        Object media = owner != null ? MappedReflect.getObject(owner, "TLRPC$Message", "media") : null;
        Object doc = media != null ? MappedReflect.getObject(media, "TLRPC$MessageMedia", "document") : null;
        return doc != null && (isVoiceDocument(doc) || isRoundVideoDocument(doc));
    }

    private static boolean hasDocumentAttributeFlag(
            Object document, String tlClassName, String fallbackToken, String flagField) {
        if (document == null) return false;
        Object attrs = MappedReflect.getObject(document, "TLRPC$Document", "attributes");
        if (!(attrs instanceof List<?>)) return false;
        for (Object attr : (List<?>) attrs) {
            if (ClassLoad.isTlInstance(attr, tlClassName, fallbackToken)
                    && MappedReflect.getBoolean(attr, MappingKeys.OWNER_TLRPC_DOCUMENT_ATTRIBUTE, flagField, false)) {
                return true;
            }
        }
        return false;
    }

}
