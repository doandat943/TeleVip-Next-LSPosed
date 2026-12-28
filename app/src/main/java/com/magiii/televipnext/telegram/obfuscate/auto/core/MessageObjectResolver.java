package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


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
        } else {
            resolveObfuscatedMessageTextField(ctx, scanner, msgObjDesc);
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
                // Skip field-initializer int writes (e.g. type = 1000, contentType = -1):
                // in every MessageObject.<init>(int accountNum, TLRPC$Message message, ...),
                // `this.currentAccount = accountNum` is the last int written before `this.messageOwner = message`.
                String resolvedAcc = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                    if (!m.isStatic && "<init>".equals(m.name) && m.paramDescs.length >= 2
                            && "I".equals(m.paramDescs[0]) && tlMessageDesc.equals(m.paramDescs[1])) {
                        String lastIntBeforeMsgOwner = null;
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                msgObjDesc, "<init>", m.paramDescs, msgObjDesc)) {
                            if ("I".equals(wf.typeDesc)) {
                                lastIntBeforeMsgOwner = wf.name;
                            } else if (tlMessageDesc.equals(wf.typeDesc) && lastIntBeforeMsgOwner != null) {
                                resolvedAcc = lastIntBeforeMsgOwner;
                                break;
                            }
                        }
                        if (resolvedAcc != null) {
                            break;
                        }
                    }
                }
                if (resolvedAcc != null) {
                    ctx.addField(MappingKeys.OWNER_MESSAGE_OBJECT, MappingKeys.FIELD_CURRENT_ACCOUNT, resolvedAcc);
                }
            }
        }

        if (!ctx.fieldMap.containsKey("MessageObject#caption")) {
            resolveObfuscatedCaptionField(ctx, scanner, msgObjDesc);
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
        resolveTranslationAndOwnerMembers(ctx, scanner, msgObjDesc);
    }

    private static void resolveTranslationAndOwnerMembers(
            MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        String updTr = ctx.methodMap.get("MessageObject#updateTranslation");
        if (updTr == null) {
            String tcDesc = ctx.resolvedDescOrRaw(ClassNames.TRANSLATE_CONTROLLER);
            String isTrDlg = ctx.methodMap.get("TranslateController#isTranslatingDialog");
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !"Z".equals(m.paramDescs[0])) {
                    continue;
                }
                if ("updateTranslation".equals(m.name)) {
                    updTr = m.name;
                    break;
                }
                if (isTrDlg != null && tcDesc != null) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            msgObjDesc, m.name, m.paramDescs, tcDesc)) {
                        if (isTrDlg.equals(ref.name)) {
                            updTr = m.name;
                            break;
                        }
                    }
                    if (updTr != null) break;
                } else if (ctx.classMap.containsKey(ClassNames.TRANSLATE_CONTROLLER)
                        && m.usesString("NEWSTR")) {
                    updTr = m.name;
                }
            }
            if (updTr != null) {
                ctx.addMethod("MessageObject", "updateTranslation", updTr);
            }
        }

        if (!ctx.fieldMap.containsKey("MessageObject#translated")) {
            String translated = findExactInstanceFieldNamed(scanner, msgObjDesc, "translated", "Z");
            if (translated == null && updTr != null) {
                translated = resolveTranslatedFieldFromUpdateTranslation(scanner, msgObjDesc, updTr);
            }
            if (translated != null) {
                ctx.addField("MessageObject", "translated", translated);
            }
        }

        if (!ctx.methodMap.containsKey("MessageObject#applyNewText")) {
            String applyNewText = resolveApplyNewTextMethod(scanner, msgObjDesc, updTr);
            if (applyNewText != null) {
                ctx.addMethod("MessageObject", "applyNewText", applyNewText);
            }
        }

        if (!ctx.methodMap.containsKey("MessageObject#generateLayout")) {
            String tlUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
            String generateLayout = resolveGenerateLayoutMethod(ctx, scanner, msgObjDesc, tlUserDesc, updTr);
            if (generateLayout != null) {
                ctx.addMethod("MessageObject", "generateLayout", generateLayout);
            }
        }

        if (!ctx.methodMap.containsKey("MessageObject#getMaxMessageTextWidth")) {
            String maxTextWidth = resolveMaxMessageTextWidthMethod(ctx, scanner, msgObjDesc);
            if (maxTextWidth != null) {
                ctx.addMethod("MessageObject", "getMaxMessageTextWidth", maxTextWidth);
            }
        }

        if (!ctx.methodMap.containsKey("MessageObject#isOutOwner")) {
            String isOutOwner = resolveIsOutOwnerMethod(ctx, scanner, msgObjDesc);
            if (isOutOwner != null) {
                ctx.addMethod("MessageObject", "isOutOwner", isOutOwner);
            }
        }

        if (!ctx.fieldMap.containsKey("MessageObject#forceUpdate")) {
            String forceUpdate = findExactInstanceFieldNamed(scanner, msgObjDesc, "forceUpdate", "Z");
            if (forceUpdate != null) {
                ctx.addField("MessageObject", "forceUpdate", forceUpdate);
            }
        }

        if (!ctx.fieldMap.containsKey("MessageObject#wantedBotKeyboardWidth")) {
            String wantedWidth = findExactInstanceFieldNamed(scanner, msgObjDesc, "wantedBotKeyboardWidth", "I");
            if (wantedWidth != null) {
                ctx.addField("MessageObject", "wantedBotKeyboardWidth", wantedWidth);
            }
        }

        resolveTlMessageTranslationFields(ctx, scanner, msgObjDesc, updTr);
        resolveIsTranslateDialogHidden(ctx, scanner, msgObjDesc, updTr);
    }

    private static void resolveIsTranslateDialogHidden(
            MappingContext ctx, DexScanner scanner, String msgObjDesc, String updTr) {
        if (ctx.methodMap.containsKey("TranslateController#isTranslateDialogHidden")) return;
        String tcDesc = ctx.resolvedDescOrRaw(ClassNames.TRANSLATE_CONTROLLER);
        if (tcDesc == null) return;
        String isTrDlg = ctx.methodMap.get("TranslateController#isTranslatingDialog");
        if (MappingContext.hasMethodNamed(scanner, tcDesc, "isTranslateDialogHidden")) {
            ctx.addMethod("TranslateController", "isTranslateDialogHidden", "isTranslateDialogHidden");
            return;
        }
        if (updTr == null) return;
        Set<String> cands = new LinkedHashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                msgObjDesc, updTr, new String[]{"Z"}, tcDesc)) {
            if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 1
                    && "J".equals(ref.paramDescs[0])
                    && !ref.name.equals(isTrDlg)) {
                cands.add(ref.name);
            }
        }
        if (cands.size() == 1) {
            ctx.addMethod("TranslateController", "isTranslateDialogHidden", cands.iterator().next());
        }
    }

    private static void resolveTlMessageTranslationFields(
            MappingContext ctx, DexScanner scanner, String msgObjDesc, String updTr) {
        String tlMsgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        if (tlMsgDesc == null) return;
        String tweDesc = ctx.resolvedDescOrRaw(ClassNames.TL_TEXT_WITH_ENTITIES);
        String tcDesc = ctx.resolvedDescOrRaw(ClassNames.TRANSLATE_CONTROLLER);

        if (!ctx.fieldMap.containsKey("TLRPC$Message#originalLanguage")) {
            String origLang = findExactInstanceFieldNamed(scanner, tlMsgDesc, "originalLanguage", "Ljava/lang/String;");
            if (origLang == null && tcDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc)
                            || m.paramDescs.length != 1 || !msgObjDesc.equals(m.paramDescs[0])
                            || !m.usesString("und")) {
                        continue;
                    }
                    Set<String> readStrs = new LinkedHashSet<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            tcDesc, m.name, m.paramDescs, tlMsgDesc)) {
                        if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                            readStrs.add(rf.name);
                        }
                    }
                    if (readStrs.size() == 1) {
                        origLang = readStrs.iterator().next();
                        break;
                    }
                }
            }
            if (origLang != null) {
                ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "originalLanguage", origLang);
            }
        }

        String trText = ctx.fieldMap.get("TLRPC$Message#translatedText");
        if (trText == null && tweDesc != null) {
            trText = findExactInstanceFieldNamed(scanner, tlMsgDesc, "translatedText", tweDesc);
        }
        String trToLang = ctx.fieldMap.get("TLRPC$Message#translatedToLanguage");
        if (trToLang == null) {
            trToLang = findExactInstanceFieldNamed(scanner, tlMsgDesc, "translatedToLanguage", "Ljava/lang/String;");
        }
        if ((trText == null || trToLang == null) && tcDesc != null && tweDesc != null) {
            Set<String> updReads = new LinkedHashSet<>();
            if (updTr != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgObjDesc, updTr, new String[]{"Z"}, tlMsgDesc)) {
                    updReads.add(rf.name);
                }
            }
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc)
                        || (m.paramDescs.length != 3 && m.paramDescs.length != 4)
                        || !msgObjDesc.equals(m.paramDescs[0])
                        || !"Z".equals(m.paramDescs[1])
                        || !"Z".equals(m.paramDescs[2])) {
                    continue;
                }
                if (scanner.getReadInstanceFieldsInMethod(tcDesc, m.name, m.paramDescs, tlMsgDesc).isEmpty()) {
                    continue;
                }
                Set<String> writtenTwe = new LinkedHashSet<>();
                Set<String> writtenStr = new LinkedHashSet<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        tcDesc, m.name, m.paramDescs, tlMsgDesc)) {
                    if (tweDesc.equals(wf.typeDesc)) {
                        writtenTwe.add(wf.name);
                    } else if ("Ljava/lang/String;".equals(wf.typeDesc)) {
                        writtenStr.add(wf.name);
                    }
                }
                if (writtenTwe.size() != 1 || writtenStr.size() != 1) {
                    continue;
                }
                String candText = writtenTwe.iterator().next();
                String candLang = writtenStr.iterator().next();
                if (!updReads.isEmpty() && (!updReads.contains(candText) || !updReads.contains(candLang))) {
                    continue;
                }
                if (trText == null) trText = candText;
                if (trToLang == null) trToLang = candLang;
                break;
            }
        }
        if (trText != null) {
            ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "translatedText", trText);
        }
        if (trToLang != null) {
            ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "translatedToLanguage", trToLang);
        }

        String voiceTr = ctx.fieldMap.get("TLRPC$Message#voiceTranscription");
        if (voiceTr == null) {
            voiceTr = findExactInstanceFieldNamed(scanner, tlMsgDesc, "voiceTranscription", "Ljava/lang/String;");
        }
        String voiceOpen = ctx.fieldMap.get("TLRPC$Message#voiceTranscriptionOpen");
        if (voiceOpen == null) {
            voiceOpen = findExactInstanceFieldNamed(scanner, tlMsgDesc, "voiceTranscriptionOpen", "Z");
        }
        String voiceFinal = ctx.fieldMap.get("TLRPC$Message#voiceTranscriptionFinal");
        if (voiceFinal == null) {
            voiceFinal = findExactInstanceFieldNamed(scanner, tlMsgDesc, "voiceTranscriptionFinal", "Z");
        }
        String trVoice = ctx.fieldMap.get("TLRPC$Message#translatedVoiceTranscription");
        if (trVoice == null && tweDesc != null) {
            trVoice = findExactInstanceFieldNamed(scanner, tlMsgDesc, "translatedVoiceTranscription", tweDesc);
        }

        if ((voiceOpen == null || trVoice == null) && updTr != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msgObjDesc, updTr, new String[]{"Z"}, tlMsgDesc)) {
                if (voiceOpen == null && "Z".equals(rf.typeDesc)) {
                    voiceOpen = rf.name;
                } else if (trVoice == null && tweDesc != null && tweDesc.equals(rf.typeDesc)
                        && !rf.name.equals(trText)) {
                    trVoice = rf.name;
                }
                if (voiceOpen != null && trVoice != null) break;
            }
        }

        String isTranslatable = ctx.methodMap.get("TranslateController#isTranslatable");
        if ((voiceOpen == null || voiceFinal == null || voiceTr == null)
                && tcDesc != null && isTranslatable != null) {
            String msgField = ctx.fieldMap.get("TLRPC$Message#message");
            for (DexScanner.MethodInfo m : scanner.getMethods(tcDesc)) {
                if (!isTranslatable.equals(m.name) || m.paramDescs.length < 1 || m.paramDescs.length > 2) {
                    continue;
                }
                if (!msgObjDesc.equals(m.paramDescs[0])) continue;
                if (m.paramDescs.length == 2 && !"Z".equals(m.paramDescs[1])) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        tcDesc, m.name, m.paramDescs, tlMsgDesc)) {
                    if ("Z".equals(rf.typeDesc)) {
                        if (voiceOpen == null) {
                            voiceOpen = rf.name;
                        } else if (voiceFinal == null && !rf.name.equals(voiceOpen)) {
                            voiceFinal = rf.name;
                        }
                    } else if (voiceTr == null && "Ljava/lang/String;".equals(rf.typeDesc)
                            && !rf.name.equals(msgField) && !"message".equals(rf.name)) {
                        voiceTr = rf.name;
                    }
                }
                if (voiceOpen != null && voiceFinal != null && voiceTr != null) break;
            }
        }

        if (voiceTr != null) {
            ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "voiceTranscription", voiceTr);
        }
        if (voiceOpen != null) {
            ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "voiceTranscriptionOpen", voiceOpen);
        }
        if (voiceFinal != null) {
            ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "voiceTranscriptionFinal", voiceFinal);
        }
        if (trVoice != null) {
            ctx.addField(MappingKeys.OWNER_TLRPC_MESSAGE, "translatedVoiceTranscription", trVoice);
        }
    }

    private static String findExactInstanceFieldNamed(
            DexScanner scanner, String ownerDesc, String fieldName, String typeDesc) {
        for (DexScanner.FieldInfo f : scanner.getFields(ownerDesc)) {
            if (!f.isStatic && fieldName.equals(f.name) && typeDesc.equals(f.typeDesc)) {
                return f.name;
            }
        }
        return null;
    }

    private static String resolveTranslatedFieldFromUpdateTranslation(
            DexScanner scanner, String msgObjDesc, String updTrName) {
        Set<String> writtenBools = new LinkedHashSet<>();
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                msgObjDesc, updTrName, new String[]{"Z"}, msgObjDesc)) {
            if ("Z".equals(wf.typeDesc)) {
                writtenBools.add(wf.name);
            }
        }
        writtenBools.remove("summarized");
        if (writtenBools.isEmpty()) return null;
        if (writtenBools.size() == 1) return writtenBools.iterator().next();

        String bestField = null;
        int bestCharSeqScore = -1;
        int bestTotalReads = -1;
        int bestOrder = -1;
        int order = 0;
        List<DexScanner.MethodInfo> methods = scanner.getMethods(msgObjDesc);
        for (String cand : writtenBools) {
            boolean readInCharSeq0 = false;
            int totalReads = 0;
            for (DexScanner.MethodInfo m : methods) {
                boolean readsCand = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                    if (cand.equals(rf.name) && "Z".equals(rf.typeDesc)) {
                        readsCand = true;
                        break;
                    }
                }
                if (!readsCand) continue;
                totalReads++;
                if (!m.isStatic && m.paramDescs.length == 0
                        && "Ljava/lang/CharSequence;".equals(m.returnDesc)) {
                    readInCharSeq0 = true;
                }
            }
            int csScore = readInCharSeq0 ? 1 : 0;
            if (csScore > bestCharSeqScore
                    || (csScore == bestCharSeqScore && totalReads > bestTotalReads)
                    || (csScore == bestCharSeqScore && totalReads == bestTotalReads && order > bestOrder)) {
                bestCharSeqScore = csScore;
                bestTotalReads = totalReads;
                bestOrder = order;
                bestField = cand;
            }
            order++;
        }
        return bestField;
    }

    private static String resolveApplyNewTextMethod(
            DexScanner scanner, String msgObjDesc, String updTrName) {
        String[] sig = new String[]{"Ljava/lang/CharSequence;"};
        String[] sig2 = new String[]{"Ljava/lang/CharSequence;", "Ljava/lang/String;"};
        List<DexScanner.MethodInfo> cands = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if ("applyNewText".equals(m.name)
                    && (Arrays.equals(m.paramDescs, sig) || Arrays.equals(m.paramDescs, sig2))) {
                return m.name;
            }
            if (Arrays.equals(m.paramDescs, sig) && !m.name.startsWith("applyTimestamps")) {
                cands.add(m);
            }
        }
        if (updTrName != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgObjDesc, updTrName, new String[]{"Z"}, msgObjDesc)) {
                if ("V".equals(ref.returnDesc)
                        && (Arrays.equals(ref.paramDescs, sig) || Arrays.equals(ref.paramDescs, sig2))) {
                    return ref.name;
                }
            }
        }
        return cands.size() == 1 ? cands.get(0).name : null;
    }

    private static String resolveGenerateLayoutMethod(
            MappingContext ctx, DexScanner scanner, String msgObjDesc, String tlUserDesc, String updTrName) {
        if (tlUserDesc == null) return null;
        String[] sig = new String[]{tlUserDesc};
        List<DexScanner.MethodInfo> cands = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && Arrays.equals(m.paramDescs, sig)) {
                if ("generateLayout".equals(m.name)) {
                    return m.name;
                }
                cands.add(m);
            }
        }
        if (updTrName != null) {
            Set<String> called = new LinkedHashSet<>();
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgObjDesc, updTrName, new String[]{"Z"}, msgObjDesc)) {
                if ("V".equals(ref.returnDesc) && Arrays.equals(ref.paramDescs, sig)) {
                    called.add(ref.name);
                }
            }
            if (called.size() == 1) {
                return called.iterator().next();
            }
            if (!called.isEmpty()) {
                DexScanner.MethodInfo best = null;
                for (DexScanner.MethodInfo m : cands) {
                    if (called.contains(m.name) && (best == null || m.getInsnsSize() > best.getInsnsSize())) {
                        best = m;
                    }
                }
                if (best != null) return best.name;
            }
        }
        if (cands.size() == 1) return cands.get(0).name;
        if (updTrName == null && !ctx.classMap.containsKey(ClassNames.TRANSLATE_CONTROLLER)) {
            return null;
        }
        DexScanner.MethodInfo largest = null;
        for (DexScanner.MethodInfo m : cands) {
            if (m.getInsnsSize() >= 500 && (largest == null || m.getInsnsSize() > largest.getInsnsSize())) {
                largest = m;
            }
        }
        return largest != null ? largest.name : null;
    }

    private static String resolveMaxMessageTextWidthMethod(
            MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        if (msgObjDesc == null) return null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "getMaxMessageTextWidth".equals(m.name)) {
                return m.name;
            }
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 0
                    && m.codeOff != 0 && m.usesString("telegram_background")) {
                return m.name;
            }
        }
        String genLayout = ctx.methodMap.get("MessageObject#generateLayout");
        String tlUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        if (genLayout != null && tlUserDesc != null) {
            Set<String> cands = new LinkedHashSet<>();
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgObjDesc, genLayout, new String[]{tlUserDesc}, msgObjDesc)) {
                if ("I".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                        if (!m.isStatic && ref.name.equals(m.name) && "I".equals(m.returnDesc)
                                && m.paramDescs.length == 0 && m.getInsnsSize() >= 200) {
                            cands.add(m.name);
                            break;
                        }
                    }
                }
            }
            if (cands.size() == 1) {
                return cands.iterator().next();
            }
        }
        return null;
    }

    private static String resolveIsOutOwnerMethod(
            MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "isOutOwner".equals(m.name)) {
                return m.name;
            }
        }
        String ucDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        String getClientUid = ctx.methodMap.get("UserConfig#getClientUserId");
        if (ucDesc != null && getClientUid != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean readsBoxedBool = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                    if ("Ljava/lang/Boolean;".equals(rf.typeDesc)) {
                        readsBoxedBool = true;
                        break;
                    }
                }
                if (!readsBoxedBool) continue;
                boolean writesBoxedBool = false;
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                    if ("Ljava/lang/Boolean;".equals(wf.typeDesc)) {
                        writesBoxedBool = true;
                        break;
                    }
                }
                if (!writesBoxedBool) continue;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        msgObjDesc, m.name, m.paramDescs, ucDesc)) {
                    if (getClientUid.equals(ref.name)) {
                        return m.name;
                    }
                }
            }
        }
        return null;
    }

    private static void resolveObfuscatedMessageTextField(
            MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        java.util.Map<String, Integer> writeCounts = new java.util.HashMap<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (m.isStatic || m.codeOff == 0) continue;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                if ("Ljava/lang/CharSequence;".equals(wf.typeDesc)) {
                    writeCounts.merge(wf.name, 1, Integer::sum);
                }
            }
        }
        String best = null;
        int bestCount = 0;
        int secondBest = 0;
        for (java.util.Map.Entry<String, Integer> e : writeCounts.entrySet()) {
            int c = e.getValue();
            if (c > bestCount) {
                secondBest = bestCount;
                bestCount = c;
                best = e.getKey();
            } else if (c > secondBest) {
                secondBest = c;
            }
        }
        // MessageObject#messageText is written across dozens of constructors/builders (490+ writes vs <25 for others)
        if (best != null && bestCount >= 3 && bestCount >= secondBest * 3) {
            ctx.addField("MessageObject", "messageText", best);
        }
    }

    private static void resolveObfuscatedCaptionField(
            MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        String messageTextFld = ctx.fieldMap.get("MessageObject#messageText");
        String webPageMediaDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_MESSAGE_MEDIA_WEBPAGE);
        String candidate = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgObjDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                continue;
            }
            if (m.getInsnsSize() < 80 || !m.checksInstanceOf(webPageMediaDesc)) {
                continue;
            }
            Set<String> readCs = new LinkedHashSet<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                if ("Ljava/lang/CharSequence;".equals(rf.typeDesc)) {
                    readCs.add(rf.name);
                }
            }
            Set<String> writtenCs = new LinkedHashSet<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                if ("Ljava/lang/CharSequence;".equals(wf.typeDesc)) {
                    writtenCs.add(wf.name);
                }
            }
            if (messageTextFld != null && writtenCs.contains(messageTextFld)) {
                continue;
            }
            // generateCaption() guards with `if (caption != null) return;` then populates `caption`
            String matched = null;
            for (String w : writtenCs) {
                if (readCs.contains(w) && !w.equals(messageTextFld)) {
                    if (matched != null) {
                        matched = null;
                        break;
                    }
                    matched = w;
                }
            }
            if (matched != null) {
                if (candidate != null && !candidate.equals(matched)) {
                    return; // ambiguous
                }
                candidate = matched;
            }
        }
        if (candidate != null) {
            ctx.addField("MessageObject", "caption", candidate);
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
