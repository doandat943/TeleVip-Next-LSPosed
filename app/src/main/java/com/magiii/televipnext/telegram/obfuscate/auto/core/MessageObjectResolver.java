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

        // MessageObject#replyMessageObject: unique self-typed instance field
        String replyMsgObjField = MappingContext.hasFieldNamed(scanner, msgObjDesc, "replyMessageObject")
                ? "replyMessageObject"
                : scanner.findSingleField(msgObjDesc, false, msgObjDesc);
        if (replyMsgObjField != null) {
            ctx.addField("MessageObject", "replyMessageObject", replyMsgObjField);
        }

        DexScanner.MethodInfo bestCanForward = null;
        boolean exactCanForward = false;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                if ("canForwardMessage".equals(m.name)) {
                    bestCanForward = m;
                    exactCanForward = true;
                } else if (!exactCanForward && m.readsFieldNamed("noforwards")) {
                    if (bestCanForward == null || m.getInsnsSize() < bestCanForward.getInsnsSize()) {
                        bestCanForward = m;
                    }
                }
            }
        }
        if (bestCanForward != null) {
            ctx.addMethod("MessageObject", "canForwardMessage", bestCanForward.name);
        }

        if (MappingContext.hasFieldNamed(scanner, msgObjDesc, "caption")) {
            ctx.addField("MessageObject", "caption", "caption");
        }
        if (MappingContext.hasFieldNamed(scanner, msgObjDesc, "messageText")) {
            ctx.addField("MessageObject", "messageText", "messageText");
        }

        MediaResolver.resolveMessageObjectAudio(ctx, scanner, msgObjDesc);

        // Instance 0-arg getDialogId()J does not depend on TGNet; resolve early in Stage 2
        String instDialogId = MappingContext.hasZeroArgMethodNamed(scanner, msgObjDesc, "getDialogId")
                ? "getDialogId"
                : scanner.findSingleMethod(msgObjDesc, false, "J");
        if (instDialogId != null) {
            ctx.addMethod("MessageObject", "getDialogId", instDialogId);
        }

        // If TGNet classes are already present (unobfuscated/direct invocation), resolve TGNet-dependent members immediately.
        if (MappingContext.hasClass(scanner, ctx.resolvedDescOrRaw(ClassNames.MESSAGE))) {
            resolveTgnetDependentMembers(ctx, scanner, msgObjDesc);
        }
    }

    public static void resolveTgnetDependentMembers(MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        if (msgObjDesc == null) return;
        String tlMessageDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String accKey = MappingKeys.memberKey(MappingKeys.OWNER_MESSAGE_OBJECT, MappingKeys.FIELD_CURRENT_ACCOUNT);
        if (!ctx.fieldMap.containsKey(accKey)) {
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
                        if (ctx.fieldMap.containsKey(accKey)) {
                            break;
                        }
                    }
                }
            }
        }

        if (!ctx.fieldMap.containsKey("MessageObject#messageOwner") && MappingContext.hasClass(scanner, tlMessageDesc)) {
            ctx.addField("MessageObject", "messageOwner",
                    scanner.findSingleField(msgObjDesc, false, tlMessageDesc));
        }

        // Static 1-arg getDialogId(TLRPC$Message)J -> MessageObject#getDialogIdStatic
        String staticDialogId = findStaticDialogIdMethod(ctx, scanner, msgObjDesc, tlMessageDesc);
        if (staticDialogId != null) {
            ctx.addMethod("MessageObject", "getDialogIdStatic", staticDialogId);
        }

        // Instance 0-arg getDialogId()J -> MessageObject#getDialogId (fallback via static caller if unique signature missed in Stage 2)
        String instDialogId = ctx.methodMap.get("MessageObject#getDialogId");
        if (instDialogId == null) {
            instDialogId = MappingContext.hasZeroArgMethodNamed(scanner, msgObjDesc, "getDialogId")
                    ? "getDialogId"
                    : scanner.findSingleMethod(msgObjDesc, false, "J");
        }
        if (instDialogId == null && staticDialogId != null) {
            DexScanner.MethodInfo smallestInstCaller = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (m.isStatic || !"J".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                    continue;
                }
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                    if (staticDialogId.equals(mr.name) && mr.paramDescs.length == 1
                            && tlMessageDesc.equals(mr.paramDescs[0])) {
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
        if (instDialogId != null) {
            ctx.addMethod("MessageObject", "getDialogId", instDialogId);
        }

        String secretMsgDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$TL_message_secret");
        DexScanner.MethodInfo isSecretMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && m.checksInstanceOf(secretMsgDesc)) {
                if (isSecretMethod == null || m.getInsnsSize() < isSecretMethod.getInsnsSize()) {
                    isSecretMethod = m;
                }
            }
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
        String ttlSecField = ctx.fieldMap.get("TLRPC$MessageMedia#ttl_seconds");
        if (ttlSecField == null && msgMediaDesc != null && MappingContext.hasFieldNamed(scanner, msgMediaDesc, "ttl_seconds")) {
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

        if (!ctx.methodMap.containsKey("MessageObject#isVoice")) {
            MediaResolver.resolveMessageObjectAudio(ctx, scanner, msgObjDesc);
        }
    }

    private static String findStaticDialogIdMethod(
            MappingContext ctx, DexScanner scanner, String msgObjDesc, String tlMessageDesc) {
        String existing = ctx.methodMap.get("MessageObject#getDialogIdStatic");
        if (existing != null) {
            return existing;
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (m.isStatic && "getDialogId".equals(m.name) && "J".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && tlMessageDesc.equals(m.paramDescs[0])) {
                return m.name;
            }
        }
        String single = scanner.findSingleMethod(msgObjDesc, true, "J", tlMessageDesc);
        if (single != null) {
            return single;
        }
        String dialogIdField = ctx.fieldMap.get("TLRPC$Message#dialog_id");
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (m.isStatic && "J".equals(m.returnDesc) && m.paramDescs.length == 1
                    && tlMessageDesc.equals(m.paramDescs[0])
                    && (m.readsFieldNamed("dialog_id")
                        || (dialogIdField != null && m.readsFieldNamed(dialogIdField)))) {
                return m.name;
            }
        }
        return null;
    }
}
