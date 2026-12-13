package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.ChatCellResolver;

/**
 * Resolves SendMessagesHelper, MediaController, ImageLoader, FileLoader, NotificationCenter, and AndroidUtilities mappings.
 */
public final class MediaResolver {

    private MediaResolver() {}

    public static void resolveMessageObjectAudio(MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        String docDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Document");
        String msgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String audioAttrDesc = "Lorg/telegram/tgnet/TLRPC$TL_documentAttributeAudio;";
        List<DexScanner.MethodInfo> methods = scanner.getMethods(msgObjDesc);

        DexScanner.MethodInfo musicDoc = null;
        DexScanner.MethodInfo voiceDoc = null;
        // Pass 1: match "audio/flac" (specific to isMusicDocument; avoid 16-insn isVoiceWebDocument using "audio/ogg")
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1) {
                continue;
            }
            String param = m.paramDescs[0];
            if (!docDesc.equals(param)
                    && (param.length() <= 2 || !param.startsWith("L")
                    || param.startsWith("Ljava/") || param.startsWith("Landroid/")
                    || msgDesc.equals(param) || scanner.getFields(param).size() < 8)) {
                continue;
            }
            if (m.usesString("audio/flac")) {
                if (musicDoc == null
                        || (docDesc.equals(param) && !docDesc.equals(musicDoc.paramDescs[0]))
                        || (docDesc.equals(param) == docDesc.equals(musicDoc.paramDescs[0])
                        && m.getInsnsSize() < musicDoc.getInsnsSize())) {
                    musicDoc = m;
                }
            }
        }
        if (musicDoc != null) {
            docDesc = musicDoc.paramDescs[0];
        }

        // Prefer exact unobfuscated "voice" field match, else match static (docDesc)->Z reading the same Z field as musicDoc
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1 || !docDesc.equals(m.paramDescs[0])) {
                continue;
            }
            if (m.readsFieldNamed("voice") && m.checksInstanceOf(audioAttrDesc)) {
                if (voiceDoc == null || m.getInsnsSize() < voiceDoc.getInsnsSize()) voiceDoc = m;
            }
        }
        if (voiceDoc == null && musicDoc != null) {
            Set<String> musicZKeys = new HashSet<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msgObjDesc, musicDoc.name, musicDoc.paramDescs, null)) {
                if ("Z".equals(rf.typeDesc) && !docDesc.equals(rf.name)) {
                    // Track Z fields read on attribute types; we'll check matching field name+type on attribute class
                    musicZKeys.add(rf.name);
                }
            }
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !docDesc.equals(m.paramDescs[0]) || m.name.equals(musicDoc.name)) {
                    continue;
                }
                int sz = m.getInsnsSize();
                if (sz < 15 || sz > 60) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgObjDesc, m.name, m.paramDescs, null)) {
                    if ("Z".equals(rf.typeDesc) && musicZKeys.contains(rf.name)) {
                        if (voiceDoc == null || sz < voiceDoc.getInsnsSize()) {
                            voiceDoc = m;
                        }
                        break;
                    }
                }
            }
        }

        String musicMsg = findSmallestBoolCaller(ctx, scanner, msgObjDesc, methods, true, msgDesc,
                musicDoc != null ? musicDoc.name : null);
        if (musicMsg == null && musicDoc != null) {
            DexScanner.MethodInfo bestMusicMsg = null;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 1) {
                    continue;
                }
                String param = m.paramDescs[0];
                if (!param.startsWith("L") || param.startsWith("Ljava/") || param.startsWith("Landroid/")
                        || docDesc.equals(param)) {
                    continue;
                }
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                    if (musicDoc.name.equals(mr.name)) {
                        if (bestMusicMsg == null || m.getInsnsSize() < bestMusicMsg.getInsnsSize()) {
                            bestMusicMsg = m;
                        }
                        break;
                    }
                }
            }
            if (bestMusicMsg != null) {
                musicMsg = bestMusicMsg.name;
                msgDesc = bestMusicMsg.paramDescs[0];
            }
        }
        String voiceMsg = findSmallestBoolCaller(ctx, scanner, msgObjDesc, methods, true, msgDesc,
                voiceDoc != null ? voiceDoc.name : null);

        String isMusicName = findSmallestBoolCaller(ctx, scanner, msgObjDesc, methods, false, null, musicMsg);
        if (isMusicName != null) {
            ctx.addMethod("MessageObject", "isMusic", isMusicName);
        }
        String isVoiceName = findSmallestBoolCaller(ctx, scanner, msgObjDesc, methods, false, null, voiceMsg);
        if (isVoiceName != null) {
            ctx.addMethod("MessageObject", "isVoice", isVoiceName);
        }
        String resolvedIsVoice = ctx.methodMap.get("MessageObject#isVoice");
        if (resolvedIsVoice != null || voiceMsg != null) {
            DexScanner.MethodInfo bestVoiceOnce = null;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0
                        || m.getInsnsSize() > 80 || !m.containsConstInt(0x7FFFFFFF)) {
                    continue;
                }
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        msgObjDesc, m.name, m.paramDescs, msgObjDesc)) {
                    boolean matchesVoice = (resolvedIsVoice != null && resolvedIsVoice.equals(mr.name))
                            || (voiceMsg != null && voiceMsg.equals(mr.name));
                    if (matchesVoice) {
                        if (bestVoiceOnce == null || m.getInsnsSize() < bestVoiceOnce.getInsnsSize()) {
                            bestVoiceOnce = m;
                        }
                        break;
                    }
                }
            }
            if (bestVoiceOnce != null) {
                ctx.addMethod("MessageObject", "isVoiceOnce", bestVoiceOnce.name);
            }
        }
    }

    public static String findSmallestBoolCaller(MappingContext ctx, DexScanner scanner, String classDesc, List<DexScanner.MethodInfo> methods,
                                          boolean isStatic, String singleParamDesc, String targetMethodName) {
        if (targetMethodName == null) return null;
        String[] sig = singleParamDesc != null ? new String[]{singleParamDesc} : new String[0];
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic != isStatic || !"Z".equals(m.returnDesc) || !java.util.Arrays.equals(m.paramDescs, sig)) {
                continue;
            }
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(classDesc, m.name, sig, classDesc)) {
                if (targetMethodName.equals(mr.name)) {
                    if (best == null || m.getInsnsSize() < best.getInsnsSize()) {
                        best = m;
                    }
                    break;
                }
            }
        }
        return best != null ? best.name : null;
    }

    public static void resolveSendMessagesHelper(MappingContext ctx, DexScanner scanner, String baseControllerDesc) {
        DexScanner.ClassPredicate smhPred = (desc, fields, methods) -> {
            if (methods.size() < 80) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length >= 6
                        && "Ljava/util/ArrayList;".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1])
                        && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])) {
                    return true;
                }
            }
            return false;
        };
        String smhDesc = scanner.findClassByPredicate(null, smhPred);
        if (smhDesc == null) return;

        ctx.addClass(ClassNames.SEND_MESSAGES_HELPER, smhDesc);
        String getInst = scanner.findSingleMethod(smhDesc, true, smhDesc, "I");
        if (getInst != null) ctx.addMethod("SendMessagesHelper", "getInstance", getInst);

        DexScanner.MethodInfo fwdMethod = null;
        DexScanner.MethodInfo fwdNoQuoteMethod = null;
        DexScanner.MethodInfo sendParamsMethod = null;
        DexScanner.MethodInfo prepPhoto = null;
        DexScanner.MethodInfo prepDoc = null;
        DexScanner.MethodInfo prepMedia = null;
        String accInstDesc = null;

        String tlMsgDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String msgObjParamDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        String tlSendReactionDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_SEND_REACTION);
        String msgGroupedField = ctx.fieldMap.get("TLRPC$Message#grouped_id");
        String msgMediaField = ctx.fieldMap.get("TLRPC$Message#media");
        DexScanner.MethodInfo sendReactionMethod = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(smhDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 5
                    && msgObjParamDesc.equals(m.paramDescs[0])
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[1])
                    && m.paramDescs[2].startsWith("L")
                    && "Z".equals(m.paramDescs[3])
                    && "Z".equals(m.paramDescs[4])) {
                if (!scanner.getWrittenFieldsInMethod(smhDesc, m.name, m.paramDescs, tlSendReactionDesc).isEmpty()) {
                    sendReactionMethod = m;
                }
            } else if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length >= 6
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1])
                    && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])) {
                if (fwdMethod == null || m.getInsnsSize() > fwdMethod.getInsnsSize()) {
                    fwdMethod = m;
                }
            } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1])
                    && m.getInsnsSize() > 100
                    && (m.readsFieldNamed("grouped_id") || m.readsFieldNamed("media")
                        || ChatCellResolver.readsMessageField(scanner, smhDesc, m, tlMsgDesc, msgGroupedField, msgMediaField))) {
                if (fwdNoQuoteMethod == null || m.getInsnsSize() > fwdNoQuoteMethod.getInsnsSize()) {
                    fwdNoQuoteMethod = m;
                }
            } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                    && m.paramDescs[0].startsWith("L")
                    && !m.paramDescs[0].startsWith("Ljava/") && !m.paramDescs[0].startsWith("Landroid/")
                    && !m.paramDescs[0].startsWith("[") && m.getInsnsSize() > 400) {
                if (sendParamsMethod == null || m.getInsnsSize() > sendParamsMethod.getInsnsSize()) {
                    sendParamsMethod = m;
                }
            } else if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 18
                    && "Ljava/lang/String;".equals(m.paramDescs[1])
                    && "Ljava/lang/String;".equals(m.paramDescs[2])
                    && "Landroid/net/Uri;".equals(m.paramDescs[3])
                    && "J".equals(m.paramDescs[4])) {
                if (prepPhoto == null || m.paramDescs.length > prepPhoto.paramDescs.length) {
                    prepPhoto = m;
                    accInstDesc = m.paramDescs[0];
                }
            } else if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 12
                    && "Ljava/lang/String;".equals(m.paramDescs[1])
                    && "Ljava/lang/String;".equals(m.paramDescs[2])
                    && "Landroid/net/Uri;".equals(m.paramDescs[3])
                    && "Ljava/lang/String;".equals(m.paramDescs[4])
                    && "Ljava/lang/String;".equals(m.paramDescs[5])
                    && "J".equals(m.paramDescs[6])) {
                prepDoc = m;
            } else if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 20
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[1])
                    && "J".equals(m.paramDescs[2])) {
                prepMedia = m;
            }
        }

        if (fwdMethod != null) ctx.addMethod("SendMessagesHelper", "sendMessageForward", fwdMethod.name);
        if (fwdNoQuoteMethod != null) ctx.addMethod("SendMessagesHelper", "processForwardFromMyName", fwdNoQuoteMethod.name);
        if (prepPhoto != null) ctx.addMethod("SendMessagesHelper", "prepareSendingPhoto", prepPhoto.name);
        if (prepDoc != null) ctx.addMethod("SendMessagesHelper", "prepareSendingDocument", prepDoc.name);
        if (prepMedia != null) ctx.addMethod("SendMessagesHelper", "prepareSendingMedia", prepMedia.name);
        if (sendReactionMethod != null) {
            ctx.addMethod("SendMessagesHelper", "sendReaction", sendReactionMethod.name);
            String visibleReactionDesc = sendReactionMethod.paramDescs[2];
            ctx.addClass(ClassNames.VISIBLE_REACTION, visibleReactionDesc);
            String emojiField = scanner.findSingleField(visibleReactionDesc, false, "Ljava/lang/String;");
            if (emojiField != null) {
                ctx.addField("VisibleReaction", "emojicon", emojiField);
            }
        }

        String tlEditDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$TL_messages_editMessage");
        String tlEditMsgField = "message";
        if (!MappingContext.hasFieldNamed(scanner, tlEditDesc, "message")) {
            String singleStr = scanner.findSingleField(tlEditDesc, false, "Ljava/lang/String;");
            if (singleStr != null) {
                tlEditMsgField = singleStr;
            }
        }
        DexScanner.MethodInfo editMsgMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(smhDesc)) {
            if (!m.isStatic && m.getInsnsSize() > 100) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(smhDesc, m.name, m.paramDescs, tlEditDesc)) {
                    if (tlEditMsgField.equals(wf.name) && "Ljava/lang/String;".equals(wf.typeDesc)) {
                        if (editMsgMethod == null || m.getInsnsSize() > editMsgMethod.getInsnsSize()) {
                            editMsgMethod = m;
                        }
                        break;
                    }
                }
            }
        }
        if (editMsgMethod != null) ctx.addMethod("SendMessagesHelper", "editMessage", editMsgMethod.name);

        if (accInstDesc != null) {
            ctx.addClass(ClassNames.ACCOUNT_INSTANCE, accInstDesc);
            String accGetInst = scanner.findSingleMethod(accInstDesc, true, accInstDesc, "I");
            if (accGetInst != null) ctx.addMethod("AccountInstance", "getInstance", accGetInst);
        }

        if (sendParamsMethod != null) {
            ctx.addMethod("SendMessagesHelper", "sendMessageParams", sendParamsMethod.name);
            String paramsDesc = sendParamsMethod.paramDescs[0];
            ctx.addClass(ClassNames.SEND_MESSAGE_PARAMS, paramsDesc);
            String msgMediaDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_MESSAGE_MEDIA);
            String msgMediaWebPageDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_MESSAGE_MEDIA_WEBPAGE);
            String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
            String tlDocDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_TL_DOCUMENT);
            String docBaseDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DOCUMENT);
            String photoBaseDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_PHOTO);
            String tlObjectDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
            String richMsgDesc = ctx.resolvedDescOrRaw(ClassNames.TL_IV_RICH_MESSAGE);
            DexScanner.MethodInfo masterFactory = null;
            DexScanner.MethodInfo ofDocFactory = null;
            DexScanner.MethodInfo ofTextFactory = null;
            for (DexScanner.MethodInfo pm : scanner.getMethods(paramsDesc)) {
                if (pm.isStatic && paramsDesc.equals(pm.returnDesc) && pm.paramDescs.length >= 8) {
                    if (pm.paramDescs.length >= 20 && (masterFactory == null || pm.paramDescs.length > masterFactory.paramDescs.length)) {
                        masterFactory = pm;
                    }
                    if ("Ljava/lang/String;".equals(pm.paramDescs[0]) && "J".equals(pm.paramDescs[1]) && pm.paramDescs.length <= 16) {
                        ctx.addMethod("SendMessageParams", "ofText", pm.name);
                        if (ofTextFactory == null || pm.paramDescs.length > ofTextFactory.paramDescs.length) {
                            ofTextFactory = pm;
                        }
                    } else if ((msgMediaDesc.equals(pm.paramDescs[0]) || "Lorg/telegram/tgnet/TLRPC$MessageMedia;".equals(pm.paramDescs[0]))
                            && "J".equals(pm.paramDescs[1])) {
                        ctx.addMethod("SendMessageParams", "ofMedia", pm.name);
                    } else if ((userDesc.equals(pm.paramDescs[0]) || "Lorg/telegram/tgnet/TLRPC$User;".equals(pm.paramDescs[0]))
                            && "J".equals(pm.paramDescs[1])) {
                        ctx.addMethod("SendMessageParams", "ofUser", pm.name);
                    } else if ((tlDocDesc.equals(pm.paramDescs[0]) || docBaseDesc.equals(pm.paramDescs[0])
                            || "Lorg/telegram/tgnet/TLRPC$TL_document;".equals(pm.paramDescs[0]))
                            && pm.paramDescs.length >= 15) {
                        ctx.addMethod("SendMessageParams", "ofDocument", pm.name);
                        if (ofDocFactory == null || pm.paramDescs.length > ofDocFactory.paramDescs.length) {
                            ofDocFactory = pm;
                        }
                    }
                }
            }
            if (masterFactory != null) {
                String msgObjDesc = ctx.classMap.get(ClassNames.MESSAGE_OBJECT) != null
                        ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.MESSAGE_OBJECT))
                        : null;
                String webPageParamDesc = (ofTextFactory != null && ofTextFactory.paramDescs.length > 4)
                        ? ofTextFactory.paramDescs[4] : null;
                String sendAnimParamDesc = (ofTextFactory != null && ofTextFactory.paramDescs.length > 12)
                        ? ofTextFactory.paramDescs[12] : null;
                List<String> writtenStrs = new ArrayList<>();
                List<String> writtenMsgObjs = new ArrayList<>();
                List<String> writtenBools = new ArrayList<>();
                String firstLong = null;
                String firstList = null;
                String webPageField = null;
                String sendAnimField = null;
                String photoField = null;
                String locationField = null;
                String userField = null;
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(paramsDesc, masterFactory.name, masterFactory.paramDescs, paramsDesc)) {
                    if ("Ljava/lang/String;".equals(wf.typeDesc) && !writtenStrs.contains(wf.name)) {
                        writtenStrs.add(wf.name);
                    } else if (msgObjDesc != null && msgObjDesc.equals(wf.typeDesc) && !writtenMsgObjs.contains(wf.name)) {
                        writtenMsgObjs.add(wf.name);
                    } else if ("Z".equals(wf.typeDesc) && !writtenBools.contains(wf.name)) {
                        writtenBools.add(wf.name);
                    } else if (firstLong == null && "J".equals(wf.typeDesc)) {
                        firstLong = wf.name;
                    } else if (firstList == null && "Ljava/util/ArrayList;".equals(wf.typeDesc)) {
                        firstList = wf.name;
                    } else if (webPageField == null && webPageParamDesc != null && webPageParamDesc.equals(wf.typeDesc)) {
                        webPageField = wf.name;
                    } else if (sendAnimField == null && sendAnimParamDesc != null && sendAnimParamDesc.equals(wf.typeDesc)) {
                        sendAnimField = wf.name;
                    } else if (photoField == null && photoBaseDesc != null
                            && (photoBaseDesc.equals(wf.typeDesc) || scanner.isSubclassOf(wf.typeDesc, photoBaseDesc))) {
                        photoField = wf.name;
                    } else if (locationField == null && msgMediaDesc != null && msgMediaDesc.equals(wf.typeDesc)) {
                        locationField = wf.name;
                    } else if (userField == null && userDesc != null && userDesc.equals(wf.typeDesc)) {
                        userField = wf.name;
                    }
                }
                if (writtenStrs.size() >= 1) ctx.addField("SendMessageParams", "message", writtenStrs.get(0));
                if (writtenStrs.size() >= 2) ctx.addField("SendMessageParams", "caption", writtenStrs.get(1));
                if (writtenStrs.size() >= 3) ctx.addField("SendMessageParams", "path", writtenStrs.get(2));
                if (firstLong != null) ctx.addField("SendMessageParams", "peer", firstLong);
                if (firstList != null) ctx.addField("SendMessageParams", "entities", firstList);
                if (writtenMsgObjs.size() >= 1) ctx.addField("SendMessageParams", "replyToMsg", writtenMsgObjs.get(0));
                if (writtenMsgObjs.size() >= 3) {
                    // masterFactory writes [replyToMsg, replyToTopMsg, retryMessageObject]
                    ctx.addField("SendMessageParams", "retryMessageObject", writtenMsgObjs.get(2));
                }
                if (MappingContext.hasFieldNamed(scanner, paramsDesc, "editingMessageObject")) {
                    ctx.addField("SendMessageParams", "editingMessageObject", "editingMessageObject");
                }
                if (writtenBools.size() >= 4) {
                    // Tail order is stable across forks (Nagram prepends canSendGames):
                    // [..., searchLinks, notify, updateStickersOrder, hasMediaThumb]
                    ctx.addField("SendMessageParams", "searchLinks", writtenBools.get(writtenBools.size() - 4));
                    ctx.addField("SendMessageParams", "notify", writtenBools.get(writtenBools.size() - 3));
                }
                if (webPageField != null) {
                ctx.addField("SendMessageParams", "webPage", webPageField);
                // Resolve TLRPC$WebPage#url (unobfuscated "url" on 20/21, read in sendMessage(SendMessageParams) on Nekogram)
                String webPageDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_WEB_PAGE);
                if (webPageDesc != null) {
                    String wpUrlField = MappingContext.hasFieldNamed(scanner, webPageDesc, "url")
                            ? "url" : null;
                    if (wpUrlField == null) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                smhDesc, sendParamsMethod.name, sendParamsMethod.paramDescs, webPageDesc)) {
                            if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                                wpUrlField = rf.name;
                                break;
                            }
                        }
                    }
                    if (wpUrlField != null) {
                        ctx.addField("TLRPC$WebPage", "url", wpUrlField);
                    }
                }
            }
                if (sendAnimField != null) ctx.addField("SendMessageParams", "sendAnimationData", sendAnimField);
                if (photoField != null) ctx.addField("SendMessageParams", "photo", photoField);
                if (locationField != null) ctx.addField("SendMessageParams", "location", locationField);
                if (userField != null) ctx.addField("SendMessageParams", "user", userField);
            }
            String mapParamsField = MappingContext.hasFieldNamed(scanner, paramsDesc, "params")
                    ? "params"
                    : scanner.findSingleField(paramsDesc, false, "Ljava/util/HashMap;");
            if (mapParamsField != null) {
                ctx.addField("SendMessageParams", "params", mapParamsField);
            }
            String mediaWebPageField = MappingContext.hasFieldNamed(scanner, paramsDesc, "mediaWebPage")
                    ? "mediaWebPage"
                    : (msgMediaWebPageDesc != null ? scanner.findSingleField(paramsDesc, false, msgMediaWebPageDesc) : null);
            if (mediaWebPageField != null) {
                ctx.addField("SendMessageParams", "mediaWebPage", mediaWebPageField);
            }
            String richMsgField = MappingContext.hasFieldNamed(scanner, paramsDesc, "richMessage")
                    ? "richMessage"
                    : (richMsgDesc != null ? scanner.findSingleField(paramsDesc, false, richMsgDesc) : null);
            if (richMsgField == null && tlObjectDesc != null) {
                // Nekogram fallback: TL_iv$RichMessage has exactly 6 instance fields (1 I, 2 Z, 3 ArrayList)
                for (DexScanner.FieldInfo pf : scanner.getFields(paramsDesc)) {
                    if (pf.isStatic || !scanner.isSubclassOf(pf.typeDesc, tlObjectDesc)) continue;
                    List<DexScanner.FieldInfo> rfs = scanner.getFields(pf.typeDesc);
                    int ints = 0, bools = 0, lists = 0, total = 0;
                    for (DexScanner.FieldInfo rf : rfs) {
                        if (rf.isStatic) continue;
                        total++;
                        if ("I".equals(rf.typeDesc)) ints++;
                        else if ("Z".equals(rf.typeDesc)) bools++;
                        else if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) lists++;
                    }
                    if (total == 6 && ints == 1 && bools == 2 && lists == 3) {
                        richMsgField = pf.name;
                        break;
                    }
                }
            }
            if (richMsgField != null) {
                ctx.addField("SendMessageParams", "richMessage", richMsgField);
            }
            String monoForumField = MappingContext.hasFieldNamed(scanner, paramsDesc, "monoForumPeer")
                    ? "monoForumPeer"
                    : MappingContext.findUniqueWrittenLongField(scanner, smhDesc, fwdMethod, paramsDesc);
            if (monoForumField != null) {
                ctx.addField("SendMessageParams", "monoForumPeer", monoForumField);
            }

            // SendMessageParams#document (TLRPC$TL_document)
            String docField = MappingContext.hasFieldNamed(scanner, paramsDesc, "document")
                    ? "document"
                    : scanner.findSingleField(paramsDesc, false, tlDocDesc);
            if (docField != null) {
                ctx.addField("SendMessageParams", "document", docField);
            }

            // SendMessageParams#videoEditedInfo
            String videoEditedInfoField = MappingContext.hasFieldNamed(scanner, paramsDesc, "videoEditedInfo")
                    ? "videoEditedInfo" : null;
            if (videoEditedInfoField == null && ofDocFactory != null && ofDocFactory.paramDescs.length >= 2) {
                String veiDesc = ofDocFactory.paramDescs[1];
                if (veiDesc.startsWith("L") && !veiDesc.startsWith("Ljava/")) {
                    videoEditedInfoField = scanner.findSingleField(paramsDesc, false, veiDesc);
                }
            }
            if (videoEditedInfoField != null) {
                ctx.addField("SendMessageParams", "videoEditedInfo", videoEditedInfoField);
            }
        }

        String smiDesc = null;
        if (prepPhoto != null) {
            for (Map.Entry<String, List<DexScanner.FieldInfo>> e :
                    scanner.getWrittenFieldsGroupedByOwner(smhDesc, prepPhoto.name, prepPhoto.paramDescs).entrySet()) {
                String owner = e.getKey();
                if (owner.equals(smhDesc) || owner.startsWith("Ljava/") || owner.startsWith("Landroid/")) continue;
                int strs = 0, lists = 0;
                for (DexScanner.FieldInfo f : e.getValue()) {
                    if ("Ljava/lang/String;".equals(f.typeDesc)) strs++;
                    else if ("Ljava/util/ArrayList;".equals(f.typeDesc)) lists++;
                }
                if (strs >= 2 && lists >= 1) {
                    smiDesc = owner;
                    break;
                }
            }
        }
        if (smiDesc != null) {
            ctx.addClass(ClassNames.SENDING_MEDIA_INFO, smiDesc);
            if (prepPhoto != null) {
                List<String> writtenStrs = new ArrayList<>();
                String firstList = null;
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(smhDesc, prepPhoto.name, prepPhoto.paramDescs, smiDesc)) {
                    if ("Ljava/lang/String;".equals(wf.typeDesc)) {
                        writtenStrs.add(wf.name);
                    } else if ("Ljava/util/ArrayList;".equals(wf.typeDesc) && firstList == null) {
                        firstList = wf.name;
                    }
                }
                // prepareSendingPhoto writes [path, thumbPath, caption] — NOT originalPath
                String smiPath = MappingContext.hasFieldNamed(scanner, smiDesc, "path")
                        ? "path" : (writtenStrs.size() >= 1 ? writtenStrs.get(0) : null);
                String smiThumbPath = MappingContext.hasFieldNamed(scanner, smiDesc, "thumbPath")
                        ? "thumbPath" : (writtenStrs.size() >= 2 ? writtenStrs.get(1) : null);
                String smiCaption = MappingContext.hasFieldNamed(scanner, smiDesc, "caption")
                        ? "caption" : (writtenStrs.size() >= 3 ? writtenStrs.get(2) : null);
                String smiEntities = MappingContext.hasFieldNamed(scanner, smiDesc, "entities")
                        ? "entities" : firstList;
                if (smiPath != null) ctx.addField("SendingMediaInfo", "path", smiPath);
                if (smiThumbPath != null) ctx.addField("SendingMediaInfo", "thumbPath", smiThumbPath);
                if (MappingContext.hasFieldNamed(scanner, smiDesc, "originalPath")) {
                    ctx.addField("SendingMediaInfo", "originalPath", "originalPath");
                }
                if (smiCaption != null) ctx.addField("SendingMediaInfo", "caption", smiCaption);
                if (smiEntities != null) ctx.addField("SendingMediaInfo", "entities", smiEntities);
            }
            String isVideoField = null;
            for (DexScanner.FieldInfo f : scanner.getFields(smiDesc)) {
                if (!f.isStatic && "Z".equals(f.typeDesc) && "isVideo".equals(f.name)) {
                    isVideoField = f.name;
                    break;
                }
            }
            if (isVideoField == null) {
                int bestZCount = 0;
                boolean bestIsStatic = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(smhDesc)) {
                    List<String> writtenZs = new ArrayList<>();
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(smhDesc, m.name, m.paramDescs, smiDesc)) {
                        if (!wf.isStatic && "Z".equals(wf.typeDesc) && !writtenZs.contains(wf.name)) {
                            writtenZs.add(wf.name);
                        }
                    }
                    if (writtenZs.size() >= 2 && (writtenZs.size() > bestZCount || (writtenZs.size() == bestZCount && m.isStatic && !bestIsStatic))) {
                        bestZCount = writtenZs.size();
                        bestIsStatic = m.isStatic;
                        isVideoField = writtenZs.get(0);
                    }
                }
            }
            if (isVideoField != null) {
                ctx.addField("SendingMediaInfo", "isVideo", isVideoField);
            }
        }

        resolvePlusForwardHelper(ctx, scanner, baseControllerDesc);
    }

    /**
     * Resolves Plus Messenger's custom {@code ShareAlert} copy-forward helper subclassing
     * {@code BaseController} (e.g., {@code Lsm/h;} on 13.2.2.2) and its
     * {@code processForwardFromMyName} entry point.
     */
    private static void resolvePlusForwardHelper(
            MappingContext ctx, DexScanner scanner, String baseControllerDesc) {
        ClientManager.Client current = ClientManager.getCurrent();
        if (current != null && current != ClientManager.Client.TelegramPlus) {
            return;
        }
        final String[] plusHelperMethod = new String[1];
        String plusHelperDesc = scanner.findClassByPredicate(null, baseControllerDesc, (cls, flds, mths) -> {
            DexScanner.MethodInfo best = null;
            for (DexScanner.MethodInfo m : mths) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 5
                        && "Ljava/util/ArrayList;".equals(m.paramDescs[0])
                        && "J".equals(m.paramDescs[1])
                        && "Z".equals(m.paramDescs[2])
                        && "I".equals(m.paramDescs[3])
                        && m.paramDescs[4].startsWith("L")
                        && m.getInsnsSize() > 200
                        && m.readsFieldNamed("grouped_id")
                        && m.readsFieldNamed("media")
                        && m.usesString("groupId")) {
                    if (best == null || m.getInsnsSize() > best.getInsnsSize()) {
                        best = m;
                    }
                }
            }
            if (best != null) {
                plusHelperMethod[0] = best.name;
                return true;
            }
            return false;
        });
        if (plusHelperDesc != null && plusHelperMethod[0] != null) {
            ctx.addClass(ClassNames.PLUS_FORWARD_HELPER, plusHelperDesc);
            ctx.addMethod("PlusForwardHelper", "processForwardFromMyName", plusHelperMethod[0]);
        }
    }

    public static String findNotificationCenter(DexScanner scanner) {
        DexScanner.ClassPredicate pred = (desc, fields, methods) -> {
            int staticInts = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic && "I".equals(f.typeDesc)) staticInts++;
            }
            if (staticInts < 100) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && (("I".equals(m.paramDescs[0]) && "[Ljava/lang/Object;".equals(m.paramDescs[1]))
                            || ("[Ljava/lang/Object;".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])))) {
                    return true;
                }
            }
            return false;
        };
        String found = scanner.findClassByPredicate("Lorg/telegram/messenger/", pred);
        return found != null ? found : scanner.findClassByPredicate(null, pred);
    }

    public static void resolveImageLoaderAndMediaController(MappingContext ctx, DexScanner scanner) {
        // 1. ImageLoader: instance () -> SparseArray using "cache path = "
        final String[] createPathsMethod = {null};
        final String[] getInstMethod = {null};
        DexScanner.ClassPredicate imgLoaderPred = (desc, fields, methods) -> {
            String cp = null;
            String gi = null;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "Landroid/util/SparseArray;".equals(m.returnDesc)
                        && m.paramDescs.length == 0 && m.usesString("cache path = ")) {
                    cp = m.name;
                } else if (m.isStatic && desc.equals(m.returnDesc) && m.paramDescs.length == 0) {
                    if (gi == null || "getInstance".equals(m.name)) {
                        gi = m.name;
                    }
                }
            }
            if (cp != null && gi != null) {
                createPathsMethod[0] = cp;
                getInstMethod[0] = gi;
                return true;
            }
            return false;
        };
        String imageLoaderDesc = scanner.findClassByPredicate("Lorg/telegram/messenger/", imgLoaderPred);
        if (imageLoaderDesc == null) {
            imageLoaderDesc = scanner.findClassByPredicate(null, imgLoaderPred);
        }
        if (imageLoaderDesc != null) {
            ctx.addClass(ClassNames.IMAGE_LOADER, imageLoaderDesc);
            ctx.addMethod("ImageLoader", "createMediaPaths", createPathsMethod[0]);
            ctx.addMethod("ImageLoader", "getInstance", getInstMethod[0]);
        }

        // 2. MediaController (unobfuscated across 21/21, fallback predicate for future safety)
        String mcDesc = "Lorg/telegram/messenger/MediaController;";
        if (scanner.getMethods(mcDesc).isEmpty()) {
            mcDesc = scanner.findClassByPredicate("Lorg/telegram/messenger/", (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic && "Landroid/net/Uri;".equals(m.returnDesc)
                            && m.paramDescs.length >= 3
                            && "I".equals(m.paramDescs[0])
                            && "Ljava/io/File;".equals(m.paramDescs[1])
                            && "Ljava/lang/String;".equals(m.paramDescs[2])
                            && m.usesString("relative_path")) {
                        return true;
                    }
                }
                return false;
            });
        }
        if (mcDesc != null && !scanner.getMethods(mcDesc).isEmpty()) {
            ctx.addClass(ClassNames.MEDIA_CONTROLLER, mcDesc);
            String saveInternal = null;
            String saveFile = null;
            String saveFromMsgs = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(mcDesc)) {
                if (!m.isStatic) continue;
                if (saveInternal == null && "Landroid/net/Uri;".equals(m.returnDesc)
                        && m.paramDescs.length >= 3
                        && "I".equals(m.paramDescs[0])
                        && "Ljava/io/File;".equals(m.paramDescs[1])
                        && "Ljava/lang/String;".equals(m.paramDescs[2])
                        && m.usesString("relative_path")) {
                    saveInternal = m.name;
                }
                if (saveFromMsgs == null && "V".equals(m.returnDesc)
                        && m.paramDescs.length >= 3 && m.paramDescs.length <= 5
                        && "Landroid/content/Context;".equals(m.paramDescs[0])
                        && "Ljava/util/ArrayList;".equals(m.paramDescs[2])) {
                    saveFromMsgs = m.name;
                }
                if (saveFile == null && "V".equals(m.returnDesc)
                        && m.paramDescs.length >= 5
                        && "Ljava/lang/String;".equals(m.paramDescs[0])
                        && "Landroid/content/Context;".equals(m.paramDescs[1])
                        && "I".equals(m.paramDescs[2])
                        && "Ljava/lang/String;".equals(m.paramDescs[3])
                        && "Ljava/lang/String;".equals(m.paramDescs[4])) {
                    saveFile = m.name;
                }
            }
            if (saveInternal != null) ctx.addMethod("MediaController", "saveFileInternal", saveInternal);
            if (saveFile != null) ctx.addMethod("MediaController", "saveFile", saveFile);
            if (saveFromMsgs != null) ctx.addMethod("MediaController", "saveFilesFromMessages", saveFromMsgs);
        }
    }

    public static void resolveAndroidUtilitiesFontTargets(
            MappingContext ctx, DexScanner scanner, String auDesc) {
        final String tfDesc = "Landroid/graphics/Typeface;";
        DexScanner.MethodInfo boldMeth = null;
        DexScanner.MethodInfo regularMeth = null;
        DexScanner.MethodInfo getTf1 = null;
        DexScanner.MethodInfo getTf2 = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(auDesc)) {
            if (!m.isStatic || !tfDesc.equals(m.returnDesc) || m.name.contains("$")) continue;
            if (m.paramDescs.length == 0) {
                if (boldMeth == null && m.usesString("fonts/rmedium.ttf")) {
                    boldMeth = m;
                } else if (regularMeth == null && m.usesString("fonts/rregular.ttf")) {
                    regularMeth = m;
                }
            }
        }

        // Trace calls from bold() into AndroidUtilities FIRST (handles computeIfAbsent lambdas on ExteraGram)
        if (boldMeth != null) {
            ctx.addMethod("AndroidUtilities", "bold", boldMeth.name);
            for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                    auDesc, boldMeth.name, boldMeth.paramDescs, auDesc)) {
                if (tfDesc.equals(wf.typeDesc)) {
                    ctx.addField("AndroidUtilities", "mediumTypeface", wf.name);
                    break;
                }
            }
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    auDesc, boldMeth.name, boldMeth.paramDescs, auDesc)) {
                if (!tfDesc.equals(call.returnDesc) || call.name.contains("$")) continue;
                if (getTf1 == null && call.paramDescs.length == 1 && "Ljava/lang/String;".equals(call.paramDescs[0])) {
                    getTf1 = findMethodExact(scanner, auDesc, true, call.name, call.paramDescs);
                } else if (getTf2 == null && call.paramDescs.length == 2
                        && "Ljava/lang/String;".equals(call.paramDescs[0]) && "Z".equals(call.paramDescs[1])) {
                    getTf2 = findMethodExact(scanner, auDesc, true, call.name, call.paramDescs);
                }
            }
        }
        // Fallback string scan for getTypeface / getTypeface2 (skip synthetic lambdas)
        for (DexScanner.MethodInfo m : scanner.getMethods(auDesc)) {
            if (!m.isStatic || !tfDesc.equals(m.returnDesc) || m.name.contains("$")) continue;
            if (getTf1 == null && m.paramDescs.length == 1 && "Ljava/lang/String;".equals(m.paramDescs[0])
                    && m.usesString("Could not get typeface '")) {
                getTf1 = m;
            } else if (getTf2 == null && m.paramDescs.length == 2
                    && "Ljava/lang/String;".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                    && m.usesString("Could not get typeface '")) {
                getTf2 = m;
            }
        }
        if (regularMeth != null) {
            ctx.addMethod("AndroidUtilities", "regular", regularMeth.name);
        }
        // Trace 1-arg getTypeface -> 2-arg delegate (e.g. entinyGram inu_getTypeface(String, Z))
        if (getTf1 != null && getTf2 == null) {
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    auDesc, getTf1.name, getTf1.paramDescs, auDesc)) {
                if (tfDesc.equals(call.returnDesc) && call.paramDescs.length == 2
                        && "Ljava/lang/String;".equals(call.paramDescs[0]) && "Z".equals(call.paramDescs[1])) {
                    getTf2 = findMethodExact(scanner, auDesc, true, call.name, call.paramDescs);
                    break;
                }
            }
        }
        if (getTf1 != null) ctx.addMethod("AndroidUtilities", "getTypeface", getTf1.name);
        if (getTf2 != null) ctx.addMethod("AndroidUtilities", "getTypeface2", getTf2.name);

        // typefaceCache: static Hashtable or ConcurrentHashMap read inside getTypeface / getTypeface2
        DexScanner.MethodInfo cacheReader = getTf2 != null ? getTf2 : getTf1;
        String cacheField = findTypefaceCacheField(scanner, auDesc, cacheReader);
        if (cacheField == null && cacheReader != getTf1 && getTf1 != null) {
            cacheField = findTypefaceCacheField(scanner, auDesc, getTf1);
        }
        if (cacheField != null) {
            ctx.addField("AndroidUtilities", "typefaceCache", cacheField);
        }
    }

    private static DexScanner.MethodInfo findMethodExact(
            DexScanner scanner, String classDesc, boolean isStatic, String name, String[] params) {
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.isStatic == isStatic && m.name.equals(name) && java.util.Arrays.equals(m.paramDescs, params)) {
                return m;
            }
        }
        return null;
    }

    private static String findTypefaceCacheField(
            DexScanner scanner, String auDesc, DexScanner.MethodInfo method) {
        if (method == null) return null;
        for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                auDesc, method.name, method.paramDescs, auDesc)) {
            if ("Ljava/util/Hashtable;".equals(rf.typeDesc)
                    || "Ljava/util/concurrent/ConcurrentHashMap;".equals(rf.typeDesc)
                    || "Ljava/util/HashMap;".equals(rf.typeDesc)) {
                return rf.name;
            }
        }
        return null;
    }

    public static String findAndroidUtilities(DexScanner scanner) {
        DexScanner.ClassPredicate strictPred = (desc, fields, methods) -> {
            if (methods.size() < 150) return false;
            boolean hasDp = false;
            boolean hasRun = false;
            int staticCnt = 0;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic) staticCnt++;
                if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1 && "F".equals(m.paramDescs[0])) {
                    hasDp = true;
                }
                if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "Ljava/lang/Runnable;".equals(m.paramDescs[0])) {
                    hasRun = true;
                }
            }
            return hasDp && hasRun && staticCnt * 10 >= methods.size() * 9;
        };
        String best = scanner.findClassByPredicate("Lorg/telegram/messenger/", strictPred);
        if (best != null) return best;
        best = scanner.findClassByPredicate(null, strictPred);
        if (best != null) return best;
        DexScanner.ClassPredicate relaxedPred = (desc, fields, methods) -> {
            if (methods.size() < 150) return false;
            boolean hasDp = false;
            boolean hasRun = false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1 && "F".equals(m.paramDescs[0])) {
                    hasDp = true;
                }
                if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "Ljava/lang/Runnable;".equals(m.paramDescs[0])) {
                    hasRun = true;
                }
                if (hasDp && hasRun) return true;
            }
            return false;
        };
        best = scanner.findClassByPredicate("Lorg/telegram/messenger/", relaxedPred);
        return best != null ? best : scanner.findClassByPredicate(null, relaxedPred);
    }

    public static void resolveFileUploadOperation(MappingContext ctx, DexScanner scanner) {
        String fuoDesc = MappingContext.findClassByStringsWithFallback(scanner, "Lorg/telegram/messenger/", null, "_uploaded", "_size");
        if (fuoDesc == null) return;

        ctx.addClass(ClassNames.FILE_UPLOAD_OPERATION, fuoDesc);

        String calcMethod = null;
        String startMethod = null;
        String[] initParams = null;
        String uploadChunkField = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(fuoDesc)) {
            if (!m.isStatic && "<init>".equals(m.name) && m.paramDescs.length == 5) {
                initParams = m.paramDescs;
                continue;
            }
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                int insns = m.getInsnsSize();
                if (calcMethod == null && insns >= 40 && insns <= 80) {
                    List<String> intReads = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(fuoDesc, m.name, m.paramDescs, fuoDesc)) {
                        if ("I".equals(rf.typeDesc)) {
                            intReads.add(rf.name);
                        }
                    }
                    if (intReads.size() >= 2) {
                        boolean allSame = true;
                        for (int i = 1; i < intReads.size(); i++) {
                            if (!intReads.get(0).equals(intReads.get(i))) {
                                allSame = false;
                                break;
                            }
                        }
                        if (allSame) {
                            calcMethod = m.name;
                            uploadChunkField = intReads.get(0);
                        }
                    }
                } else if (startMethod == null && insns > 400) {
                    startMethod = m.name;
                }
            }
        }

        if (calcMethod != null) {
            ctx.addMethod("FileUploadOperation", "calcTotalPartsCount", calcMethod);
        }

        String readBufferField = MappingContext.hasFieldNamed(scanner, fuoDesc, "readBuffer") ? "readBuffer" : null;
        if (MappingContext.hasFieldNamed(scanner, fuoDesc, "uploadChunkSize")) {
            uploadChunkField = "uploadChunkSize";
        }
        String maxReqField = MappingContext.hasFieldNamed(scanner, fuoDesc, "maxRequestsCount") ? "maxRequestsCount" : null;
        boolean fuoUnobfuscated = "uploadChunkSize".equals(uploadChunkField) || "maxRequestsCount".equals(maxReqField);
        String uploadConnField = MappingContext.hasFieldNamed(scanner, fuoDesc, "uploadConnectionsCount")
                ? "uploadConnectionsCount" : null;

        if (startMethod != null && (readBufferField == null || maxReqField == null || (!fuoUnobfuscated && uploadConnField == null))) {
            List<DexScanner.FieldInfo> uniqNums = new ArrayList<>();
            Set<String> seenNums = new HashSet<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(fuoDesc, startMethod, new String[0], fuoDesc)) {
                if ("[B".equals(wf.typeDesc) && readBufferField == null) {
                    readBufferField = wf.name;
                } else if (("I".equals(wf.typeDesc) || "B".equals(wf.typeDesc) || "S".equals(wf.typeDesc))
                        && seenNums.add(wf.name)) {
                    uniqNums.add(wf);
                }
            }
            for (DexScanner.FieldInfo f : uniqNums) {
                if (f.name.equals(uploadChunkField)) continue;
                if (maxReqField == null) {
                    if ("I".equals(f.typeDesc)) {
                        maxReqField = f.name;
                    }
                } else if (uploadConnField == null && !fuoUnobfuscated && !f.name.equals(maxReqField)) {
                    // R8 narrows uploadConnectionsCount (values 4/8) to byte on Telegram 13.4+ clients;
                    // on unobfuscated forks without uploadConnectionsCount, never mis-map uploadStartTime.
                    uploadConnField = f.name;
                    break;
                }
            }
        }

        String reqPerConnField = MappingContext.hasFieldNamed(scanner, fuoDesc, "uploadRequestsPerConnection")
                ? "uploadRequestsPerConnection" : null;
        if (reqPerConnField == null && initParams != null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(fuoDesc, "<init>", initParams, fuoDesc)) {
                if ("[I".equals(wf.typeDesc)) {
                    reqPerConnField = wf.name;
                    break;
                }
            }
        }

        if (readBufferField != null) ctx.addField("FileUploadOperation", "readBuffer", readBufferField);
        if (uploadChunkField != null) ctx.addField("FileUploadOperation", "uploadChunkSize", uploadChunkField);
        if (maxReqField != null) ctx.addField("FileUploadOperation", "maxRequestsCount", maxReqField);
        if (uploadConnField != null) ctx.addField("FileUploadOperation", "uploadConnectionsCount", uploadConnField);
        if (reqPerConnField != null) ctx.addField("FileUploadOperation", "uploadRequestsPerConnection", reqPerConnField);
    }

    public static String findFileLoadOperation(DexScanner scanner) {
        DexScanner.ClassPredicate pred = (desc, fields, methods) -> {
            if (methods.size() < 20) return false;
            int ints = 0, files = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic) {
                    if ("I".equals(f.typeDesc)) ints++;
                    else if ("Ljava/io/File;".equals(f.typeDesc)) files++;
                }
            }
            return ints >= 15 && files >= 4;
        };
        return scanner.findClassByPredicate(null, pred);
    }
}
