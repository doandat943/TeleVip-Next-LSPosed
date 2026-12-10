package com.magiii.televipnext.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;

import com.magiii.televipnext.xposed.ReflectHelper;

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

    public Object getMessageObject(){
        return messageObject;
    }

}
