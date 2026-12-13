package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;


/**
 * Resolves obfuscated {@code MessageObject} and {@code MessageObject$GroupedMessages} mappings.
 */
public final class MessageObjectResolver {

    private MessageObjectResolver() {}

    public static void resolveMessageObject(MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        ctx.addClass(ClassNames.MESSAGE_OBJECT, msgObjDesc);
        String tlMessageDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        if (MappingContext.hasFieldNamed(scanner, msgObjDesc, MappingKeys.FIELD_CURRENT_ACCOUNT)) {
            ctx.addField(MappingKeys.OWNER_MESSAGE_OBJECT, MappingKeys.FIELD_CURRENT_ACCOUNT, MappingKeys.FIELD_CURRENT_ACCOUNT);
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (!m.isStatic && "<init>".equals(m.name) && m.paramDescs.length >= 2
                        && "I".equals(m.paramDescs[0]) && tlMessageDesc.equals(m.paramDescs[1])) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            msgObjDesc, "<init>", m.paramDescs, msgObjDesc)) {
                        if ("I".equals(wf.typeDesc)) {
                            ctx.addField(MappingKeys.OWNER_MESSAGE_OBJECT, MappingKeys.FIELD_CURRENT_ACCOUNT, wf.name);
                            break;
                        }
                    }
                    if (ctx.fieldMap.containsKey(MappingKeys.memberKey(MappingKeys.OWNER_MESSAGE_OBJECT, MappingKeys.FIELD_CURRENT_ACCOUNT))) {
                        break;
                    }
                }
            }
        }
        String rawMsgDesc = DexScanner.javaToDesc(ClassNames.MESSAGE);
        if (MappingContext.hasClass(scanner, rawMsgDesc)) {
            ctx.addField("MessageObject", "messageOwner",
                    scanner.findSingleField(msgObjDesc, false, rawMsgDesc));
        }

        // MessageObject#replyMessageObject: unique self-typed instance field
        String replyMsgObjField = MappingContext.hasFieldNamed(scanner, msgObjDesc, "replyMessageObject")
                ? "replyMessageObject"
                : scanner.findSingleField(msgObjDesc, false, msgObjDesc);
        if (replyMsgObjField != null) {
            ctx.addField("MessageObject", "replyMessageObject", replyMsgObjField);
        }

        // MessageObject#getDialogId: MUST resolve 0-arg instance ()J (never 1-arg static getDialogId(TLRPC$Message)J!)
        String instDialogId = MappingContext.hasZeroArgMethodNamed(scanner, msgObjDesc, "getDialogId")
                ? "getDialogId"
                : scanner.findSingleMethod(msgObjDesc, false, "J");
        if (instDialogId == null) {
            String msgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
            String staticDialogId = scanner.findSingleMethod(msgObjDesc, true, "J", msgDesc);
            if (staticDialogId == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                    if (m.isStatic && "J".equals(m.returnDesc) && m.paramDescs.length == 1
                            && msgDesc.equals(m.paramDescs[0]) && m.readsFieldNamed("dialog_id")) {
                        staticDialogId = m.name;
                        break;
                    }
                }
            }
            if (staticDialogId != null) {
                DexScanner.MethodInfo smallestInstCaller = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                    if (m.isStatic || !"J".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                        continue;
                    }
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                        if (staticDialogId.equals(mr.name) && mr.paramDescs.length == 1
                                && msgDesc.equals(mr.paramDescs[0])) {
                            if (smallestInstCaller == null || m.getInsnsSize() < smallestInstCaller.getInsnsSize()) {
                                smallestInstCaller = m;
                            }
                            break;
                        }
                    }
                }
                if (smallestInstCaller != null) {
                    instDialogId = smallestInstCaller.name;
                }
            }
        }
        if (instDialogId != null) {
            ctx.addMethod("MessageObject", "getDialogId", instDialogId);
        }

        DexScanner.MethodInfo isSecretMethod = null;
        DexScanner.MethodInfo bestCanForward = null;
        boolean exactCanForward = false;
        String secretMsgDesc = "Lorg/telegram/tgnet/TLRPC$TL_message_secret;";
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                if ("canForwardMessage".equals(m.name)) {
                    bestCanForward = m;
                    exactCanForward = true;
                } else if (!exactCanForward && m.readsFieldNamed("noforwards")) {
                    if (bestCanForward == null || m.getInsnsSize() < bestCanForward.getInsnsSize()) {
                        bestCanForward = m;
                    }
                } else if (m.checksInstanceOf(secretMsgDesc)) {
                    if (isSecretMethod == null || m.getInsnsSize() < isSecretMethod.getInsnsSize()) {
                        isSecretMethod = m;
                    }
                }
            }
        }
        if (bestCanForward != null) {
            ctx.addMethod("MessageObject", "canForwardMessage", bestCanForward.name);
        }
        if (isSecretMethod == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                        && (m.readsFieldNamed("destroyTime") || m.readsFieldNamed("destroyTimeMillis"))) {
                    isSecretMethod = m;
                    break;
                }
            }
        }
        if (isSecretMethod != null) {
            ctx.addMethod("MessageObject", "isSecret", isSecretMethod.name);
        }

        // Resolve TLRPC$MessageMedia#ttl_seconds and MessageObject#isSecretMedia()
        String msgMediaDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$MessageMedia");
        String ttlSecField = null;
        if (msgMediaDesc != null && MappingContext.hasFieldNamed(scanner, msgMediaDesc, "ttl_seconds")) {
            ttlSecField = "ttl_seconds";
            ctx.addField("TLRPC$MessageMedia", "ttl_seconds", ttlSecField);
        }
        if (MappingContext.hasZeroArgMethodNamed(scanner, msgObjDesc, "isSecretMedia")) {
            ctx.addMethod("MessageObject", "isSecretMedia", "isSecretMedia");
        } else if (msgMediaDesc != null && ttlSecField != null) {
            DexScanner.MethodInfo bestIsSecretMedia = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean readsTtlSec = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgObjDesc, m.name, m.paramDescs, msgMediaDesc)) {
                    if (ttlSecField.equals(rf.name) && "I".equals(rf.typeDesc)) {
                        readsTtlSec = true;
                        break;
                    }
                }
                if (!readsTtlSec) continue;
                if (m.readsFieldNamed("ttl") || m.checksInstanceOf(secretMsgDesc)) {
                    if (bestIsSecretMedia == null || m.getInsnsSize() < bestIsSecretMedia.getInsnsSize()) {
                        bestIsSecretMedia = m;
                    }
                }
            }
            if (bestIsSecretMedia != null) {
                ctx.addMethod("MessageObject", "isSecretMedia", bestIsSecretMedia.name);
            }
        }

        if (MappingContext.hasFieldNamed(scanner, msgObjDesc, "caption")) {
            ctx.addField("MessageObject", "caption", "caption");
        }
        if (MappingContext.hasFieldNamed(scanner, msgObjDesc, "messageText")) {
            ctx.addField("MessageObject", "messageText", "messageText");
        }
        MediaResolver.resolveMessageObjectAudio(ctx, scanner, msgObjDesc);
    }
}
