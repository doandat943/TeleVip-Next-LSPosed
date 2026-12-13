package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class MessageObject {

    private final Object messageObject;

    public MessageObject(Object obj){
        messageObject = obj;
    }

    public TLRPC.Message getMessageOwner(){
        return new TLRPC.Message(ReflectHelper.getObjectField(messageObject, Obfuscate.getFieldName("MessageObject","messageOwner")));
    }

    public long getDialogId() {
        String method = Obfuscate.getMethodName("MessageObject", "getDialogId");
        if (messageObject != null && ReflectHelper.findMethodExactIfExists(messageObject.getClass(), method) != null) {
            return (long) ReflectHelper.callMethod(messageObject, method);
        }
        TLRPC.Message owner = getMessageOwner();
        if (owner != null && owner.get_Message() != null) {
            try {
                return getDialogId(owner);
            } catch (Throwable ignored) {
                String dialogField = Obfuscate.getFieldName("TLRPC$Message", "dialog_id");
                if (ReflectHelper.findFieldIfExists(owner.get_Message().getClass(), dialogField) != null) {
                    return ReflectHelper.getLongField(owner.get_Message(), dialogField);
                }
                if (!"dialog_id".equals(dialogField)
                        && ReflectHelper.findFieldIfExists(owner.get_Message().getClass(), "dialog_id") != null) {
                    return ReflectHelper.getLongField(owner.get_Message(), "dialog_id");
                }
            }
        }
        return 0L;
    }

    public boolean isVoice() {
        return (boolean) ReflectHelper.callMethod(messageObject, Obfuscate.getMethodName("MessageObject", "isVoice"));
    }

    public static long getDialogId(TLRPC.Message message) {
        return (long) ReflectHelper.callStaticMethod(ClassLoad.getClass(ClassNames.MESSAGE_OBJECT), Obfuscate.getMethodName("MessageObject", "getDialogId"), message.get_Message());
    }

    /**
     * Resolves the Telegram dialog ID from a {@code MessageObject} and/or its backing
     * {@code TLRPC$Message} owner across obfuscated and unobfuscated client builds.
     */
    public static long resolveDialogId(Object rawMsgObj, Object owner) {
        if (rawMsgObj != null) {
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

}
