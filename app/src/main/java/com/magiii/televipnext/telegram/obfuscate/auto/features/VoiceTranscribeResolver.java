package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.List;

/**
 * Resolves {@code TranscribeButton} and {@code TLRPC$Message} voice-transcription fields
 * across standard, R8-obfuscated, iMe (5-arg {@code transcribePressed}), and AyuGram clients.
 */
public final class VoiceTranscribeResolver {

    private static final String ANCHOR_SENDING_TRANSCRIPTION = "sending Transcription request, msg_id=";
    private static final String ANCHOR_TRANSCRIPTION_SENT = "Transcription request sent, received final=";

    private VoiceTranscribeResolver() {}

    public static void resolveTranscribeButton(MappingContext ctx, DexScanner scanner) {
        String tbDesc = scanner.findClassByStrings(null, null, ANCHOR_SENDING_TRANSCRIPTION);
        if (tbDesc == null) {
            tbDesc = scanner.findClassByStrings(null, null, ANCHOR_TRANSCRIPTION_SENT);
        }
        if (tbDesc == null) return;

        ctx.addClass(ClassNames.TRANSCRIBE_BUTTON, tbDesc);

        String moDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        String tlMsgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String cellDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_MESSAGE_CELL);
        String ucDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        String ucIsPrem = ctx.methodMap.getOrDefault("UserConfig#isPremium", "isPremium");
        String cmDesc = ctx.resolvedDescOrRaw(ClassNames.CONNECTIONS_MANAGER);
        String cmSend = ctx.methodMap.getOrDefault("ConnectionsManager#sendRequest", "sendRequest");

        DexScanner.MethodInfo tpMethod = findTranscribePressed(scanner, tbDesc, moDesc, cmDesc, cmSend);
        if (tpMethod != null) {
            ctx.addMethod("TranscribeButton", "transcribePressed", tpMethod.name);
        }

        if (tpMethod != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(tbDesc)) {
                boolean sigOk = !m.isStatic && "V".equals(m.returnDesc)
                        && (m.paramDescs.length == 0
                        || (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])));
                if (!sigOk) continue;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(tbDesc, m.name, m.paramDescs, tbDesc)) {
                    if (tpMethod.name.equals(ref.name)) {
                        ctx.addMethod("TranscribeButton", "onTap", m.name);
                        break;
                    }
                }
                if (ctx.methodMap.containsKey("TranscribeButton#onTap")) break;
            }
        }

        String showLock = MappingContext.hasMethodNamed(scanner, tbDesc, "showTranscribeLock")
                ? "showTranscribeLock" : null;
        String staleMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(tbDesc)) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1
                    || !moDesc.equals(m.paramDescs[0])) {
                continue;
            }
            boolean callsPrem = false;
            boolean callsCm = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(tbDesc, m.name, m.paramDescs, null)) {
                if (ucDesc.equals(ref.ownerDesc)
                        && (ucIsPrem.equals(ref.name) || "isPremiumReal".equals(ref.name))) {
                    callsPrem = true;
                }
                if (cmDesc.equals(ref.ownerDesc)) {
                    callsCm = true;
                }
            }
            if (!callsPrem) continue;
            if (showLock == null && callsCm) {
                showLock = m.name;
            } else if (staleMethod == null && !m.name.equals(showLock)) {
                staleMethod = m.name;
            }
        }
        if (showLock != null) {
            ctx.addMethod("TranscribeButton", "showTranscribeLock", showLock);
        }
        if (staleMethod != null) {
            ctx.addMethod("TranscribeButton", "isLocalStale", staleMethod);
        }

        String parentField = MappingContext.hasFieldNamed(scanner, tbDesc, "parent")
                ? "parent" : scanner.findSingleField(tbDesc, false, cellDesc);
        if (parentField != null) {
            ctx.addField("TranscribeButton", "parent", parentField);
        }

        String premiumField = resolvePremiumField(scanner, tbDesc, ucDesc, ucIsPrem);
        if (premiumField != null) {
            ctx.addField("TranscribeButton", "premium", premiumField);
        }

        if (tpMethod != null && tlMsgDesc != null) {
            resolveMessageVoiceFields(ctx, scanner, tbDesc, tpMethod, tlMsgDesc);
        }

        resolveLocalTranscriptionTargets(ctx, scanner, tbDesc, moDesc, ucDesc, ucIsPrem);
    }

    private static void resolveLocalTranscriptionTargets(
            MappingContext ctx,
            DexScanner scanner,
            String tbDesc,
            String moDesc,
            String ucDesc,
            String ucIsPrem) {
        for (DexScanner.MethodInfo m : scanner.getMethods(tbDesc)) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1
                    || !moDesc.equals(m.paramDescs[0])) {
                continue;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(tbDesc, m.name, m.paramDescs, null)) {
                if (!"Z".equals(ref.returnDesc) || ref.paramDescs.length != 1 || !"I".equals(ref.paramDescs[0])
                        || ref.ownerDesc.equals(tbDesc) || ref.ownerDesc.equals(ucDesc)) {
                    continue;
                }
                if (isDictationAsrLocalToggle(scanner, ref.ownerDesc, ref.name, ucDesc, ucIsPrem)) {
                    ctx.addMethod("TranscribeButton", "useLocal", m.name);
                    ctx.addClass(ClassNames.DICTATION_ASR, ref.ownerDesc);
                    ctx.addMethod("DictationAsr", "isLocalTranscription", ref.name);
                    return;
                }
            }
        }
    }

    private static boolean isDictationAsrLocalToggle(
            DexScanner scanner, String ownerDesc, String methodName, String ucDesc, String ucIsPrem) {
        boolean classHasAsrKey = false;
        DexScanner.MethodInfo target = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(ownerDesc)) {
            if (m.usesString("asr_local_premium")) {
                classHasAsrKey = true;
            }
            if (m.isStatic && methodName.equals(m.name) && "Z".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                target = m;
            }
        }
        if (target == null) return false;
        if (target.usesString("asr_local_premium")) return true;
        if (!classHasAsrKey) return false;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, target.name, target.paramDescs, ucDesc)) {
            if (ucIsPrem.equals(ref.name) || "isPremiumReal".equals(ref.name)) {
                return true;
            }
        }
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, target.name, target.paramDescs, ownerDesc)) {
            for (DexScanner.MethodInfo helper : scanner.getMethods(ownerDesc)) {
                if (helper.name.equals(ref.name) && helper.usesString("asr_local_premium")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static DexScanner.MethodInfo findTranscribePressed(
            DexScanner scanner, String tbDesc, String moDesc, String cmDesc, String cmSend) {
        for (DexScanner.MethodInfo m : scanner.getMethods(tbDesc)) {
            if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 3
                    && moDesc.equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                    && m.usesString(ANCHOR_SENDING_TRANSCRIPTION)) {
                return m;
            }
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(tbDesc)) {
            if (!m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 3
                    || !moDesc.equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(tbDesc, m.name, m.paramDescs, cmDesc)) {
                if (cmSend.equals(ref.name)) {
                    return m;
                }
            }
        }
        return null;
    }

    private static String resolvePremiumField(
            DexScanner scanner, String tbDesc, String ucDesc, String ucIsPrem) {
        if (MappingContext.hasFieldNamed(scanner, tbDesc, "premium")) {
            return "premium";
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(tbDesc)) {
            if (!"<init>".equals(m.name) || m.paramDescs.length != 2) continue;
            boolean callsPrem = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(tbDesc, m.name, m.paramDescs, ucDesc)) {
                if (ucIsPrem.equals(ref.name) || "isPremiumReal".equals(ref.name)) {
                    callsPrem = true;
                    break;
                }
            }
            if (!callsPrem) continue;
            String lastBool = null;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(tbDesc, m.name, m.paramDescs, tbDesc)) {
                if ("Z".equals(wf.typeDesc)) {
                    lastBool = wf.name;
                }
            }
            if (lastBool != null) {
                return lastBool;
            }
        }
        return null;
    }

    private static void resolveMessageVoiceFields(
            MappingContext ctx,
            DexScanner scanner,
            String tbDesc,
            DexScanner.MethodInfo tpMethod,
            String tlMsgDesc) {
        String textField = MappingContext.hasFieldNamed(scanner, tlMsgDesc, "voiceTranscription")
                ? "voiceTranscription" : null;
        String finalField = MappingContext.hasFieldNamed(scanner, tlMsgDesc, "voiceTranscriptionFinal")
                ? "voiceTranscriptionFinal" : null;
        if (textField == null || finalField == null) {
            List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                    tbDesc, tpMethod.name, tpMethod.paramDescs, tlMsgDesc);
            for (DexScanner.FieldInfo f : reads) {
                if (textField == null && "Ljava/lang/String;".equals(f.typeDesc)) {
                    textField = f.name;
                } else if (textField != null && finalField == null && "Z".equals(f.typeDesc)) {
                    finalField = f.name;
                    break;
                }
            }
        }
        if (textField != null) {
            ctx.addField("TLRPC$Message", "voiceTranscription", textField);
        }
        if (finalField != null) {
            ctx.addField("TLRPC$Message", "voiceTranscriptionFinal", finalField);
        }
    }
}
