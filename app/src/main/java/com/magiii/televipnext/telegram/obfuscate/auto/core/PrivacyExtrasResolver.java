package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves {@code SecretChatHelper}, {@code SharedConfig} privacy/UX hooks, {@code NotificationsController}, {@code MediaController}, {@code ChatMessageCell}, and {@code PhotoViewer} extras.
 */
public final class PrivacyExtrasResolver {

    private PrivacyExtrasResolver() {}

    public static void resolvePrivacyExtras(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String baseFragmentDesc,
            String sharedConfigDesc,
            String notifCtrlDesc,
            String mediaCtrlDesc,
            String msgObjDesc,
            String photoViewerDesc,
            String chatCellDesc) {

        // 1. SecretChatHelper (unobfuscated or BaseController subclass with processUpdateEncryption(*TL_updateEncryption, *ConcurrentHashMap))
        String screenshotActDesc = ctx.resolvedDescOrRaw(ClassNames.TL_DECRYPTED_MESSAGE_ACTION_SCREENSHOT_MESSAGES);
        String encChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_ENCRYPTED_CHAT);
        String schDesc = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/SecretChatHelper;")
                ? "Lorg/telegram/messenger/SecretChatHelper;" : null;
        final String[] schProcEnc = new String[1];
        if (schDesc == null) {
            schDesc = scanner.findClassByPredicate(null, baseControllerDesc, (desc, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && m.paramDescs[1].endsWith("/ConcurrentHashMap;")
                            && m.paramDescs[0].contains("TL_updateEncryption")
                            && m.getInsnsSize() >= 80) {
                        schProcEnc[0] = m.name;
                        return true;
                    }
                }
                return false;
            });
        }
        if (schDesc == null) {
            // Fallback when TL_updateEncryption itself is obfuscated
            schDesc = scanner.findClassByPredicate(null, baseControllerDesc, (desc, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && m.paramDescs[1].endsWith("/ConcurrentHashMap;")
                            && m.getInsnsSize() >= 100) {
                        for (DexScanner.MethodInfo m2 : ms) {
                            if (!m2.isStatic && "V".equals(m2.returnDesc) && m2.paramDescs.length == 3
                                    && "Ljava/util/ArrayList;".equals(m2.paramDescs[1])
                                    && (encChatDesc == null || encChatDesc.equals(m2.paramDescs[0]))) {
                                schProcEnc[0] = m.name;
                                return true;
                            }
                        }
                    }
                }
                return false;
            });
        }
        if (schDesc != null) {
            ctx.addClass(ClassNames.SECRET_CHAT_HELPER, schDesc);
            String sendScreen = MappingContext.hasMethodNamed(scanner, schDesc, "sendScreenshotMessage")
                    ? "sendScreenshotMessage" : null;
            if (sendScreen == null && screenshotActDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(schDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                            && "Ljava/util/ArrayList;".equals(m.paramDescs[1])) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                schDesc, m.name, m.paramDescs, screenshotActDesc)) {
                            if ("<init>".equals(mr.name)) {
                                sendScreen = m.name;
                                break;
                            }
                        }
                        if (sendScreen != null) break;
                    }
                }
            }
            if (sendScreen != null) {
                ctx.addMethod("SecretChatHelper", "sendScreenshotMessage", sendScreen);
            }

            // performSendEncryptedRequest(DecryptedMessage, Message, EncryptedChat, InputEncryptedFile, String, MessageObject) -> V
            String perfSend = MappingContext.hasMethodNamed(scanner, schDesc, "performSendEncryptedRequest")
                    ? "performSendEncryptedRequest" : null;
            if (perfSend == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(schDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 6
                            && "Ljava/lang/String;".equals(m.paramDescs[4])
                            && (encChatDesc == null || encChatDesc.equals(m.paramDescs[2]))) {
                        perfSend = m.name;
                        break;
                    }
                }
            }
            if (perfSend != null) {
                ctx.addMethod("SecretChatHelper", "performSendEncryptedRequest", perfSend);
            }

            String procEnc = schProcEnc[0];
            if (procEnc == null && MappingContext.hasMethodNamed(scanner, schDesc, "processUpdateEncryption")) {
                procEnc = "processUpdateEncryption";
            }
            if (procEnc == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(schDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && m.paramDescs[1].endsWith("/ConcurrentHashMap;")
                            && m.getInsnsSize() >= 80) {
                        procEnc = m.name;
                        break;
                    }
                }
            }
            if (procEnc != null) {
                ctx.addMethod("SecretChatHelper", "processUpdateEncryption", procEnc);
            }
        }

        // 2. SharedConfig extras (getChatSwipeAction, appLocked, passcodeHash, saveConfig)
        if (sharedConfigDesc != null) {
            DexScanner.MethodInfo loadConfigM = null;
            DexScanner.MethodInfo saveConfigM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (!m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                if (m.usesString("appLocked") && m.usesString("autoLockIn")) {
                    if (m.usesString("ChatSwipeAction")) {
                        loadConfigM = m;
                    } else if (saveConfigM == null || m.getInsnsSize() > saveConfigM.getInsnsSize()) {
                        saveConfigM = m;
                    }
                }
            }

            String chatSwipeField = null;
            if (loadConfigM != null) {
                DexScanner.FieldInfo appLockedF = scanner.findStaticFieldWrittenAfterString(
                        sharedConfigDesc, loadConfigM.name, loadConfigM.paramDescs,
                        "appLocked", sharedConfigDesc, "Z", 24);
                if (appLockedF != null) {
                    ctx.addField("SharedConfig", "appLocked", appLockedF.name);
                }
                DexScanner.FieldInfo swipeF = scanner.findStaticFieldWrittenAfterString(
                        sharedConfigDesc, loadConfigM.name, loadConfigM.paramDescs,
                        "ChatSwipeAction", sharedConfigDesc, "I", 24);
                if (swipeF != null) {
                    chatSwipeField = swipeF.name;
                }
            }

            if (saveConfigM != null) {
                ctx.addMethod("SharedConfig", "saveConfig", saveConfigM.name);
                // First static String field read in saveConfig() is always passcodeHash
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                        sharedConfigDesc, saveConfigM.name, saveConfigM.paramDescs, sharedConfigDesc)) {
                    if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                        ctx.addField("SharedConfig", "passcodeHash", rf.name);
                        break;
                    }
                }
            } else if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "saveConfig")) {
                ctx.addMethod("SharedConfig", "saveConfig", "saveConfig");
            }

            if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "getChatSwipeAction")) {
                ctx.addMethod("SharedConfig", "getChatSwipeAction", "getChatSwipeAction");
            } else if (chatSwipeField != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                    if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "I".equals(m.paramDescs[0]) && m.getInsnsSize() <= 80) {
                        boolean readsSwipe = false;
                        for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                                sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                            if (chatSwipeField.equals(rf.name)) {
                                readsSwipe = true;
                                break;
                            }
                        }
                        if (readsSwipe) {
                            ctx.addMethod("SharedConfig", "getChatSwipeAction", m.name);
                            break;
                        }
                    }
                }
            }
            if (MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "appLocked")) {
                ctx.addField("SharedConfig", "appLocked", "appLocked");
            }
            if (MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "passcodeHash")) {
                ctx.addField("SharedConfig", "passcodeHash", "passcodeHash");
            }
            if (!ctx.methodMap.containsKey("SharedConfig#checkPasscode")) {
                String passcodeHashFld = ctx.fieldMap.get("SharedConfig#passcodeHash");
                if (passcodeHashFld != null) {
                    String exact1 = null;
                    String fallbackMulti = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                        if (!m.isStatic || !"Z".equals(m.returnDesc)
                                || m.paramDescs.length < 1
                                || !"Ljava/lang/String;".equals(m.paramDescs[0])) {
                            continue;
                        }
                        boolean readsHash = false;
                        for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                                sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                            if (passcodeHashFld.equals(rf.name)) {
                                readsHash = true;
                                break;
                            }
                        }
                        if (!readsHash) continue;
                        if (m.paramDescs.length == 1) {
                            exact1 = m.name;
                            break;
                        } else if (fallbackMulti == null) {
                            fallbackMulti = m.name;
                        }
                    }
                    String cp = exact1 != null ? exact1 : fallbackMulti;
                    if (cp != null) {
                        ctx.addMethod("SharedConfig", "checkPasscode", cp);
                    }
                }
            }

            // SharedConfig#archiveHidden & DialogsActivity#hasHiddenArchive
            String archiveHiddenField = MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "archiveHidden")
                    ? "archiveHidden" : null;
            if (archiveHiddenField == null && loadConfigM != null) {
                DexScanner.FieldInfo ahF = scanner.findStaticFieldWrittenAfterString(
                        sharedConfigDesc, loadConfigM.name, loadConfigM.paramDescs,
                        "archiveHidden", sharedConfigDesc, "Z", 24);
                if (ahF != null) {
                    archiveHiddenField = ahF.name;
                }
            }
            if (archiveHiddenField == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                    if (m.isStatic && m.usesString("archiveHidden")) {
                        DexScanner.FieldInfo ahF = scanner.findStaticFieldWrittenAfterString(
                                sharedConfigDesc, m.name, m.paramDescs,
                                "archiveHidden", sharedConfigDesc, "Z", 24);
                        if (ahF != null) {
                            archiveHiddenField = ahF.name;
                            break;
                        }
                    }
                }
            }
            if (archiveHiddenField != null) {
                ctx.addField("SharedConfig", "archiveHidden", archiveHiddenField);
            }

            String dialogsActDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOGS_ACTIVITY);
            String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
            if (dialogsActDesc != null) {
                String daHasArchive = MappingContext.hasZeroArgMethodNamed(
                        scanner, dialogsActDesc, "hasHiddenArchive")
                        ? "hasHiddenArchive" : null;
                if (daHasArchive == null) {
                    Set<String> mcHasArchiveCands = new LinkedHashSet<>();
                    if (msgCtrlDesc != null) {
                        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                            if (m.isStatic || !"Z".equals(m.returnDesc)) continue;
                            boolean sigOk = m.paramDescs.length == 0
                                    || (m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0]));
                            if (!sigOk) continue;
                            if ("hasHiddenArchive".equals(m.name)) {
                                mcHasArchiveCands.add(m.name);
                            } else if (archiveHiddenField != null && m.getInsnsSize() <= 70) {
                                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                                        msgCtrlDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                                    if (archiveHiddenField.equals(rf.name)) {
                                        mcHasArchiveCands.add(m.name);
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    List<String> mcCallers = new ArrayList<>();
                    List<String> directReaders = new ArrayList<>();
                    for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                        if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                        int insns = m.getInsnsSize();
                        if (insns < 8 || insns > 95) continue;
                        boolean callsMc = false;
                        if (msgCtrlDesc != null && !mcHasArchiveCands.isEmpty()) {
                            for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(
                                    dialogsActDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                                if ("Z".equals(r.returnDesc)
                                        && (r.paramDescs.length == 0
                                                || (r.paramDescs.length == 1 && "Z".equals(r.paramDescs[0])))
                                        && mcHasArchiveCands.contains(r.name)) {
                                    callsMc = true;
                                    break;
                                }
                            }
                        }
                        if (callsMc) {
                            mcCallers.add(m.name);
                            continue;
                        }
                        if (archiveHiddenField != null) {
                            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                                    dialogsActDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                                if (archiveHiddenField.equals(rf.name)) {
                                    directReaders.add(m.name);
                                    break;
                                }
                            }
                        }
                    }
                    if (mcCallers.size() == 1) {
                        daHasArchive = mcCallers.get(0);
                    } else if (mcCallers.isEmpty() && directReaders.size() == 1) {
                        daHasArchive = directReaders.get(0);
                    }
                }
                if (daHasArchive != null) {
                    ctx.addMethod("DialogsActivity", "hasHiddenArchive", daHasArchive);
                }
            }
        }

        // 3. NotificationsController#playInChatSound
        if (notifCtrlDesc != null) {
            String playSound = MappingContext.hasMethodNamed(scanner, notifCtrlDesc, "playInChatSound")
                    ? "playInChatSound" : null;
            if (playSound == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(notifCtrlDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                            && m.getInsnsSize() >= 45 && m.getInsnsSize() <= 110) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                notifCtrlDesc, m.name, m.paramDescs, "Landroid/media/AudioManager;")) {
                            if ("getRingerMode".equals(mr.name)) {
                                playSound = m.name;
                                break;
                            }
                        }
                        if (playSound != null) break;
                    }
                }
            }
            if (playSound != null) {
                ctx.addMethod("NotificationsController", "playInChatSound", playSound);
            }
        }

        // 4. MediaController playback controls (playNextMessageWithoutOrder, playNextMessage, playMessage)
        if (mediaCtrlDesc != null && msgObjDesc != null) {
            String playNextWO = MappingContext.hasMethodNamed(scanner, mediaCtrlDesc, "playNextMessageWithoutOrder")
                    ? "playNextMessageWithoutOrder" : null;
            String playMsg = MappingContext.hasMethodNamed(scanner, mediaCtrlDesc, "playMessage")
                    ? "playMessage" : null;
            if (playNextWO == null || playMsg == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(mediaCtrlDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "Z".equals(m.paramDescs[0]) && m.getInsnsSize() >= 180) {
                        String calledPlayMsg = null;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                mediaCtrlDesc, m.name, m.paramDescs, mediaCtrlDesc)) {
                            boolean matchPlay = "Z".equals(mr.returnDesc)
                                    && ((mr.paramDescs.length == 1 && msgObjDesc.equals(mr.paramDescs[0]))
                                            || (mr.paramDescs.length == 2 && msgObjDesc.equals(mr.paramDescs[0])
                                                    && "Z".equals(mr.paramDescs[1])));
                            if (matchPlay) {
                                calledPlayMsg = mr.name;
                                break;
                            }
                        }
                        if (calledPlayMsg != null) {
                            if (playNextWO == null) playNextWO = m.name;
                            if (playMsg == null) playMsg = calledPlayMsg;
                            break;
                        }
                    }
                }
            }
            if (playMsg != null) {
                ctx.addMethod("MediaController", "playMessage", playMsg);
            }
            if (playNextWO != null) {
                ctx.addMethod("MediaController", "playNextMessageWithoutOrder", playNextWO);
            }
            if (MappingContext.hasMethodNamed(scanner, mediaCtrlDesc, "playNextMessage")) {
                ctx.addMethod("MediaController", "playNextMessage", "playNextMessage");
            }
            String cleanupPlayerM = null;
            int cleanupPlayerInsns = -1;
            for (DexScanner.MethodInfo m : scanner.getMethods(mediaCtrlDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 4) continue;
                if (!"Z".equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])
                        || !"Z".equals(m.paramDescs[2]) || !"Z".equals(m.paramDescs[3])) {
                    continue;
                }
                if ("cleanupPlayer".equals(m.name)) {
                    cleanupPlayerM = m.name;
                    break;
                }
                int insns = m.getInsnsSize();
                if (insns >= 200 && insns > cleanupPlayerInsns) {
                    cleanupPlayerInsns = insns;
                    cleanupPlayerM = m.name;
                }
            }
            if (cleanupPlayerM != null) {
                ctx.addMethod("MediaController", "cleanupPlayer", cleanupPlayerM);
            }
            String playingField = MappingContext.hasFieldNamed(scanner, mediaCtrlDesc, "playingMessageObject")
                    ? "playingMessageObject" : null;
            if (playingField == null && playNextWO != null) {
                Map<String, Integer> moReads = new HashMap<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        mediaCtrlDesc, playNextWO, new String[]{"Z"}, mediaCtrlDesc)) {
                    if (msgObjDesc.equals(rf.typeDesc)) {
                        moReads.put(rf.name, moReads.getOrDefault(rf.name, 0) + 1);
                    }
                }
                int bestReads = 0;
                for (Map.Entry<String, Integer> e : moReads.entrySet()) {
                    if (e.getValue() > bestReads) {
                        bestReads = e.getValue();
                        playingField = e.getKey();
                    }
                }
            }
            if (playingField != null) {
                ctx.addField("MediaController", "playingMessageObject", playingField);
            }
        }

        // 5. ChatMessageCell#checkNeedDrawShareButton, drawReactionsLayout & hasReactionsToDraw
        if (chatCellDesc != null) {
            String shareM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "checkNeedDrawShareButton")
                    ? "checkNeedDrawShareButton" : null;
            if (shareM == null && msgObjDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                            && msgObjDesc.equals(m.paramDescs[0])
                            && m.getInsnsSize() >= 55 && m.getInsnsSize() <= 130) {
                        int msgObjBoolCalls = 0;
                        boolean callsConnMgr = false;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                chatCellDesc, m.name, m.paramDescs, null)) {
                            if (msgObjDesc.equals(mr.ownerDesc) && "Z".equals(mr.returnDesc)) {
                                msgObjBoolCalls++;
                            } else if (mr.ownerDesc.contains("ConnectionsManager")) {
                                callsConnMgr = true;
                            }
                        }
                        if (msgObjBoolCalls >= 3 && !callsConnMgr) {
                            shareM = m.name;
                            break;
                        }
                    }
                }
            }
            if (shareM != null) {
                ctx.addMethod("ChatMessageCell", "checkNeedDrawShareButton", shareM);
            }

            if (msgObjDesc != null && !ctx.methodMap.containsKey("MessageObject#needDrawShareButton")) {
                String needShareM = MappingContext.hasZeroArgMethodNamed(scanner, msgObjDesc, "needDrawShareButton")
                        ? "needDrawShareButton" : null;
                if (needShareM == null && shareM != null) {
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            chatCellDesc, shareM, new String[]{msgObjDesc}, msgObjDesc)) {
                        if ("Z".equals(mr.returnDesc) && mr.paramDescs.length == 0) {
                            needShareM = mr.name;
                        }
                    }
                }
                if (needShareM != null) {
                    ctx.addMethod("MessageObject", "needDrawShareButton", needShareM);
                }
            }

            if (!ctx.methodMap.containsKey("ChatMessageCell#getMaxNameWidth")) {
                String maxNameM = MappingContext.hasZeroArgMethodNamed(scanner, chatCellDesc, "getMaxNameWidth")
                        ? "getMaxNameWidth" : null;
                if (maxNameM == null && shareM != null && msgObjDesc != null) {
                    String groupF = ctx.fieldMap.get("ChatMessageCell#currentMessagesGroup");
                    List<String> allCands = new ArrayList<>();
                    List<String> groupCands = new ArrayList<>();
                    for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                        if (m.isStatic || m.codeOff == 0 || !"I".equals(m.returnDesc)
                                || m.paramDescs.length != 0 || m.getInsnsSize() < 250) {
                            continue;
                        }
                        boolean callsShare = false;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                chatCellDesc, m.name, m.paramDescs, chatCellDesc)) {
                            if (shareM.equals(mr.name) && mr.paramDescs.length == 1
                                    && msgObjDesc.equals(mr.paramDescs[0])) {
                                callsShare = true;
                                break;
                            }
                        }
                        if (!callsShare) continue;
                        allCands.add(m.name);
                        if (groupF != null && m.readsFieldNamed(groupF)) {
                            groupCands.add(m.name);
                        }
                    }
                    if (groupCands.size() == 1) {
                        maxNameM = groupCands.get(0);
                    } else if (allCands.size() == 1) {
                        maxNameM = allCands.get(0);
                    }
                }
                if (maxNameM != null) {
                    ctx.addMethod("ChatMessageCell", "getMaxNameWidth", maxNameM);
                }
            }

            if (!ctx.methodMap.containsKey("ChatMessageCell#calcBackgroundWidth")) {
                String calcBgM = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && "calcBackgroundWidth".equals(m.name)
                            && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                            && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                            && "I".equals(m.paramDescs[2])) {
                        calcBgM = m.name;
                        break;
                    }
                }
                if (calcBgM == null) {
                    String timeWF = ctx.fieldMap.get("ChatMessageCell#timeWidth");
                    List<String> allCands = new ArrayList<>();
                    List<String> timeCands = new ArrayList<>();
                    for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                        if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)
                                || m.paramDescs.length != 3
                                || !"I".equals(m.paramDescs[0]) || !"I".equals(m.paramDescs[1])
                                || !"I".equals(m.paramDescs[2])
                                || m.getInsnsSize() < 250) {
                            continue;
                        }
                        allCands.add(m.name);
                        if (timeWF != null && m.readsFieldNamed(timeWF)) {
                            timeCands.add(m.name);
                        }
                    }
                    if (timeCands.size() == 1) {
                        calcBgM = timeCands.get(0);
                    } else if (allCands.size() == 1) {
                        calcBgM = allCands.get(0);
                    }
                }
                if (calcBgM != null) {
                    ctx.addMethod("ChatMessageCell", "calcBackgroundWidth", calcBgM);
                }
            }

            String drawReactM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "drawReactionsLayout")
                    ? "drawReactionsLayout" : null;
            if (drawReactM == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                            && "F".equals(m.paramDescs[1])
                            && "Ljava/lang/Integer;".equals(m.paramDescs[2])) {
                        drawReactM = m.name;
                        break;
                    }
                }
            }
            if (drawReactM != null) {
                ctx.addMethod("ChatMessageCell", "drawReactionsLayout", drawReactM);
            }
            resolveReactionsLayoutTargets(ctx, scanner, chatCellDesc, msgObjDesc, drawReactM);
        }

        // 5B. ChatActivity$ChatMessageCellDelegate#didPressUrl & FileUploadOperation#uploadingFilePath
        resolveDidPressUrlTarget(ctx, scanner, chatCellDesc);
        resolveFileUploadPathTarget(ctx, scanner);

        // 6. PhotoViewer video seek, videoPlayer, parentActivity, currentMessageObject & mute
        if (photoViewerDesc != null) {
            String resolvedVpDesc = null;
            String seekMethod = null;
            String videoPlayerField = null;
            String videoPlayerDesc = null;
            for (DexScanner.FieldInfo f : scanner.getFields(photoViewerDesc)) {
                if (!f.isStatic && "videoPlayer".equals(f.name)) {
                    videoPlayerField = f.name;
                    videoPlayerDesc = f.typeDesc;
                    break;
                }
            }
            if (MappingContext.hasMethodNamed(scanner, photoViewerDesc, "seekVideoOrWebTo")) {
                seekMethod = "seekVideoOrWebTo";
            } else {
                DexScanner.MethodInfo bestSeek = null;
                String bestVpFld = null;
                String bestVpType = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "J".equals(m.paramDescs[0]) && m.getInsnsSize() >= 10 && m.getInsnsSize() <= 50) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                photoViewerDesc, m.name, m.paramDescs, photoViewerDesc)) {
                            if (isVideoPlayerType(scanner, rf.typeDesc)) {
                                if (bestSeek == null || m.getInsnsSize() < bestSeek.getInsnsSize()) {
                                    bestSeek = m;
                                    bestVpFld = rf.name;
                                    bestVpType = rf.typeDesc;
                                }
                                break;
                            }
                        }
                    }
                }
                if (bestSeek != null) {
                    seekMethod = bestSeek.name;
                    if (videoPlayerField == null) {
                        videoPlayerField = bestVpFld;
                        videoPlayerDesc = bestVpType;
                    }
                }
            }
            if (seekMethod != null) {
                ctx.addMethod("PhotoViewer", "seekVideoOrWebTo", seekMethod);
                if (videoPlayerField == null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            photoViewerDesc, seekMethod, new String[]{"J"}, photoViewerDesc)) {
                        if (isVideoPlayerType(scanner, rf.typeDesc)) {
                            videoPlayerField = rf.name;
                            videoPlayerDesc = rf.typeDesc;
                            break;
                        }
                    }
                }
            }
            if (videoPlayerField != null) {
                ctx.addField("PhotoViewer", "videoPlayer", videoPlayerField);
            }
            String resolvedVpSetMute = null;
            if (videoPlayerDesc != null) {
                resolvedVpDesc = videoPlayerDesc;
                ctx.addClass(ClassNames.VIDEO_PLAYER, videoPlayerDesc);
                String setPlayWhenReadyName = MappingContext.hasMethodNamed(scanner, videoPlayerDesc, "setPlayWhenReady")
                        ? "setPlayWhenReady" : null;
                String setMuteName = MappingContext.hasMethodNamed(scanner, videoPlayerDesc, "setMute")
                        ? "setMute" : null;
                if (setPlayWhenReadyName == null || setMuteName == null) {
                    for (DexScanner.MethodInfo vm : scanner.getMethods(videoPlayerDesc)) {
                        if (vm.isStatic || !"V".equals(vm.returnDesc) || vm.paramDescs.length != 1
                                || !"Z".equals(vm.paramDescs[0]) || vm.codeOff == 0) {
                            continue;
                        }
                        int extBoolCalls = 0;
                        int extFloatCalls = 0;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                videoPlayerDesc, vm.name, vm.paramDescs, null)) {
                            if (videoPlayerDesc.equals(mr.ownerDesc)
                                    || mr.ownerDesc.startsWith("Ljava/")
                                    || mr.ownerDesc.startsWith("Landroid/")) {
                                continue;
                            }
                            if ("V".equals(mr.returnDesc) && mr.paramDescs.length == 1) {
                                if ("Z".equals(mr.paramDescs[0])) extBoolCalls++;
                                else if ("F".equals(mr.paramDescs[0])) extFloatCalls++;
                            }
                        }
                        if (setPlayWhenReadyName == null && extBoolCalls >= 2) {
                            setPlayWhenReadyName = vm.name;
                        } else if (setMuteName == null && extFloatCalls >= 2) {
                            setMuteName = vm.name;
                        }
                    }
                }
                if (setPlayWhenReadyName != null) {
                    ctx.addMethod("VideoPlayer", "setPlayWhenReady", setPlayWhenReadyName);
                }
                resolvedVpSetMute = setMuteName;
            }
            String pvOnStopName = null;
            for (DexScanner.MethodInfo pm : scanner.getMethods(photoViewerDesc)) {
                if (!pm.isStatic && pm.codeOff != 0 && "V".equals(pm.returnDesc) && pm.paramDescs.length == 0
                        && ("onStop".equals(pm.name)
                        || pm.usesString("PhotoViewer: onStop in multi-window mode, keep playing"))) {
                    pvOnStopName = pm.name;
                    break;
                }
            }
            if (pvOnStopName == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        "Lorg/telegram/ui/LaunchActivity;", "onStop", new String[0], photoViewerDesc)) {
                    if (ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) {
                        pvOnStopName = ref.name;
                        break;
                    }
                }
            }
            if (pvOnStopName != null) {
                ctx.addMethod("PhotoViewer", "onStop", pvOnStopName);
            }
            if (resolvedVpDesc == null && ctx.classMap.containsKey(ClassNames.VIDEO_PLAYER)) {
                resolvedVpDesc = DexScanner.javaToDesc(ctx.classMap.get(ClassNames.VIDEO_PLAYER));
            }
            String pvParentAct = MappingContext.hasFieldNamed(scanner, photoViewerDesc, "parentActivity")
                    ? "parentActivity"
                    : scanner.findSingleField(photoViewerDesc, false, "Landroid/app/Activity;");
            if (pvParentAct != null) {
                ctx.addField("PhotoViewer", "parentActivity", pvParentAct);
            }
            String pvCurMsg = MappingContext.hasFieldNamed(scanner, photoViewerDesc, "currentMessageObject")
                    ? "currentMessageObject" : null;
            if (pvCurMsg == null) {
                String moDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
                String switchIdxM = ctx.methodMap.get("PhotoViewer#setIsAboutToSwitchToIndex");
                if (moDesc != null && switchIdxM != null) {
                    Set<String> moReads = new LinkedHashSet<>();
                    for (DexScanner.MethodInfo pm : scanner.getMethods(photoViewerDesc)) {
                        if (!pm.isStatic && switchIdxM.equals(pm.name) && pm.paramDescs.length == 4) {
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                    photoViewerDesc, pm.name, pm.paramDescs, photoViewerDesc)) {
                                if (moDesc.equals(rf.typeDesc)) {
                                    moReads.add(rf.name);
                                }
                            }
                        }
                    }
                    if (moReads.size() == 1) {
                        pvCurMsg = moReads.iterator().next();
                    }
                }
            }
            if (pvCurMsg != null) {
                ctx.addField("PhotoViewer", "currentMessageObject", pvCurMsg);
            }
            resolvePhotoViewerVideoPositionAndDuration(ctx, scanner, photoViewerDesc, resolvedVpDesc);
            resolvePhotoViewerMute(ctx, scanner, photoViewerDesc, resolvedVpDesc, resolvedVpSetMute);
            resolvePhotoViewerVideoSpeed(ctx, scanner, photoViewerDesc, resolvedVpDesc);
            resolveVideoPlayerQuality(ctx, scanner, resolvedVpDesc);
        }

        // 7. ThemeColors (AMOLED key mapper), EmulatorDetector, ReactionsEffectOverlay,
        // ChatAttachAlertPhotoLayout, PasscodeView, TranslateController, ChatMessageCell#drawTime, EnterView#updateSendAsButton
        final String[] themeMapperMethod = new String[1];
        String themeMapper = scanner.findClassByPredicate(null, null, (d, fs, ms) -> {
            for (DexScanner.MethodInfo m : ms) {
                if (m.usesString("windowBackgroundWhite") && m.usesString("actionBarDefault")
                        && "Landroid/util/SparseArray;".equals(m.returnDesc) && m.isStatic && m.paramDescs.length == 0) {
                    themeMapperMethod[0] = m.name;
                    return true;
                }
            }
            return false;
        });
        if (themeMapper != null) {
            ctx.addClass(ClassNames.THEME_KEY_MAPPER, themeMapper);
            if (themeMapperMethod[0] != null) {
                ctx.addMethod("ThemeColors", "getColorKeyNames", themeMapperMethod[0]);
            }
        }

        // EmulatorDetector (org.telegram.messenger.EmuDetector) — verified 25/25 APKs
        String emuCls = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/EmuDetector;")
                ? "Lorg/telegram/messenger/EmuDetector;"
                : scanner.findClassByStrings(null, null, "fstab.nox", "init.nox.rc", "droid4x");
        if (emuCls != null) {
            ctx.addClass(ClassNames.EMULATOR_DETECTOR, emuCls);
            String detectM = MappingContext.hasZeroArgMethodNamed(scanner, emuCls, "detect")
                    ? "detect" : null;
            if (detectM == null) {
                // On R8-inlined builds (official/plus/nekogram/nagram/mercury/momo), checkBasic is inlined
                // into detect(), making detect() the single largest instance ()Z method (>= 300 insns).
                DexScanner.MethodInfo largestInst = null;
                Map<String, DexScanner.MethodInfo> instBoolByName = new HashMap<>();
                for (DexScanner.MethodInfo m : scanner.getMethods(emuCls)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                        instBoolByName.put(m.name, m);
                        if (largestInst == null || m.getInsnsSize() > largestInst.getInsnsSize()) {
                            largestInst = m;
                        }
                    }
                }
                if (largestInst != null && largestInst.getInsnsSize() >= 300) {
                    detectM = largestInst.name;
                } else {
                    // On non-inlined obfuscated builds (Forkgram/Cherrygram), detect() (~45-70 insns) calls
                    // both checkBasic (>= 200 insns) and checkAdvanced (>= 70 insns).
                    for (DexScanner.MethodInfo m : instBoolByName.values()) {
                        int sz = m.getInsnsSize();
                        if (sz < 25 || sz > 90) continue;
                        boolean callsBasic = false;
                        boolean callsAdvanced = false;
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                emuCls, m.name, m.paramDescs, emuCls)) {
                            if (ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc) && !ref.name.equals(m.name)) {
                                DexScanner.MethodInfo target = instBoolByName.get(ref.name);
                                if (target != null) {
                                    int tsz = target.getInsnsSize();
                                    if (tsz >= 200) callsBasic = true;
                                    else if (tsz >= 70 && tsz < 150) callsAdvanced = true;
                                }
                            }
                        }
                        if (callsBasic && callsAdvanced) {
                            detectM = m.name;
                            break;
                        }
                    }
                }
            }
            if (detectM != null) {
                ctx.addMethod("EmulatorDetector", "detect", detectM);
            }
        }

        // ContactAddActivity & CheckBoxCell#setChecked (decoupled: TG 13.4+ ContactAddActivity uses UniversalRecyclerView)
        String contactAddDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/ContactAddActivity;")
                ? "Lorg/telegram/ui/ContactAddActivity;" : null;
        if (contactAddDesc == null && baseFragmentDesc != null) {
            final String[] bestCa = new String[1];
            final int[] bestCaFields = new int[]{Integer.MAX_VALUE};
            scanner.findClassByPredicate(null, baseFragmentDesc, (d, fs, ms) -> {
                if (fs.size() > 80 || ms.size() > 120) return false;
                boolean hasAdd = false, hasPhone = false, hasUserId = false;
                for (DexScanner.MethodInfo m : ms) {
                    if (!hasAdd && m.usesString("addContact")) hasAdd = true;
                    if (!hasPhone && m.usesString("phone")) hasPhone = true;
                    if (!hasUserId && m.usesString("user_id")) hasUserId = true;
                }
                if (!hasAdd || !hasPhone || !hasUserId) return false;
                if (fs.size() < bestCaFields[0]) {
                    bestCaFields[0] = fs.size();
                    bestCa[0] = d;
                }
                return false;
            });
            contactAddDesc = bestCa[0];
        }
        if (contactAddDesc != null) {
            ctx.addClass(ClassNames.CONTACT_ADD_ACTIVITY, contactAddDesc);
            resolveContactAddUniversalTargets(ctx, scanner, contactAddDesc);
        }

        String checkBoxDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Cells/CheckBoxCell;")
                ? "Lorg/telegram/ui/Cells/CheckBoxCell;" : null;
        if (checkBoxDesc == null) {
            checkBoxDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (d, fs, ms) -> {
                boolean hasA11yCheckBox = false;
                boolean hasSetText5 = false;
                boolean hasShortBool2 = false;
                for (DexScanner.MethodInfo m : ms) {
                    if (m.isStatic) continue;
                    if (!hasA11yCheckBox && "onInitializeAccessibilityNodeInfo".equals(m.name)
                            && m.usesString("android.widget.CheckBox")) {
                        hasA11yCheckBox = true;
                    } else if (!hasSetText5 && "V".equals(m.returnDesc) && m.paramDescs.length == 5
                            && "Ljava/lang/CharSequence;".equals(m.paramDescs[0])
                            && "Ljava/lang/String;".equals(m.paramDescs[1])
                            && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])
                            && "[Z".equals(m.paramDescs[4])) {
                        hasSetText5 = true;
                    } else if (!hasShortBool2 && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                            && m.getInsnsSize() <= 35) {
                        hasShortBool2 = true;
                    }
                }
                return hasA11yCheckBox && hasSetText5 && hasShortBool2;
            });
        }
        if (checkBoxDesc != null) {
            ctx.addClass("org.telegram.ui.Cells.CheckBoxCell", checkBoxDesc);
            String setCheckedName = MappingContext.hasMethodNamed(scanner, checkBoxDesc, "setChecked")
                    ? "setChecked" : null;
            if (setCheckedName == null) {
                DexScanner.MethodInfo shortest = null;
                for (DexScanner.MethodInfo cm : scanner.getMethods(checkBoxDesc)) {
                    if (!cm.isStatic && "V".equals(cm.returnDesc) && cm.paramDescs.length == 2
                            && "Z".equals(cm.paramDescs[0]) && "Z".equals(cm.paramDescs[1])
                            && cm.getInsnsSize() <= 35) {
                        if (shortest == null || cm.getInsnsSize() < shortest.getInsnsSize()) {
                            shortest = cm;
                        }
                    }
                }
                if (shortest != null) {
                    setCheckedName = shortest.name;
                }
            }
            if (setCheckedName != null) {
                ctx.addMethod("CheckBoxCell", "setChecked", setCheckedName);
            }
        }

        // PasscodeView & PasscodeView#processDone(Z)V (anchored via SharedConfig#checkPasscode caller)
        String passcodeViewDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/PasscodeView;")
                ? "Lorg/telegram/ui/Components/PasscodeView;" : null;
        String processDoneM = passcodeViewDesc != null && MappingContext.hasMethodNamed(scanner, passcodeViewDesc, "processDone")
                ? "processDone" : null;
        String checkPassM = ctx.methodMap.get("SharedConfig#checkPasscode");
        if ((passcodeViewDesc == null || processDoneM == null) && sharedConfigDesc != null && checkPassM != null) {
            final String fSc = sharedConfigDesc;
            final String fCp = checkPassM;
            final String[] foundPv = new String[2];
            scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (d, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                            || !"Z".equals(m.paramDescs[0]) || m.getInsnsSize() < 80) {
                        continue;
                    }
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(d, m.name, m.paramDescs, fSc)) {
                        if (fCp.equals(ref.name)) {
                            foundPv[0] = d;
                            foundPv[1] = m.name;
                            return true;
                        }
                    }
                }
                return false;
            });
            if (passcodeViewDesc == null && foundPv[0] != null) passcodeViewDesc = foundPv[0];
            if (processDoneM == null && foundPv[1] != null) processDoneM = foundPv[1];
        }
        if (passcodeViewDesc != null) {
            ctx.addClass(ClassNames.PASSCODE_VIEW, passcodeViewDesc);
            if (processDoneM != null) {
                ctx.addMethod("PasscodeView", "processDone", processDoneM);
            }
        }

        final String bfDesc = ctx.resolvedDescOrRaw(ClassNames.BASE_FRAGMENT);
        final String[] reoShow = new String[1];
        String reoCls = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/Reactions/ReactionsEffectOverlay;")
                ? "Lorg/telegram/ui/Components/Reactions/ReactionsEffectOverlay;" : null;
        if (reoCls == null) {
            reoCls = scanner.findClassByPredicate(null, null, (d, fs, ms) -> {
                String foundShow = findReactionsOverlayShowMethod(scanner, ms, bfDesc);
                if (foundShow != null) {
                    reoShow[0] = foundShow;
                    return true;
                }
                return false;
            });
        } else if (MappingContext.hasMethodNamed(scanner, reoCls, "show")) {
            reoShow[0] = "show";
        } else {
            reoShow[0] = findReactionsOverlayShowMethod(scanner, scanner.getMethods(reoCls), bfDesc);
        }
        if (reoCls != null) {
            ctx.addClass(ClassNames.REACTIONS_EFFECT_OVERLAY, reoCls);
            if (reoShow[0] != null) {
                ctx.addMethod("ReactionsEffectOverlay", "show", reoShow[0]);
            }
        }

        // ChatMessageCell#drawTime(Canvas, F, Z) / R8-reordered (F, Canvas, Z) & drawTimeInternal
        if (chatCellDesc != null) {
            String drawTimeInternalM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "drawTimeInternal")
                    ? "drawTimeInternal" : null;
            if (drawTimeInternalM == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 7
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                            && "F".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2])
                            && "Landroid/text/StaticLayout;".equals(m.paramDescs[4])
                            && m.getInsnsSize() >= 1000) {
                        drawTimeInternalM = m.name;
                        break;
                    }
                }
            }
            if (drawTimeInternalM != null) {
                ctx.addMethod("ChatMessageCell", "drawTimeInternal", drawTimeInternalM);
            }
            String drawTimeM = MappingContext.hasMethodNamed(scanner, chatCellDesc, "drawTime")
                    ? "drawTime" : null;
            String[] drawTimeParams = null;
            if (drawTimeM == null && drawTimeInternalM != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
                    boolean sigStd = "Landroid/graphics/Canvas;".equals(m.paramDescs[0])
                            && "F".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
                    boolean sigReordered = "F".equals(m.paramDescs[0])
                            && "Landroid/graphics/Canvas;".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
                    if (!sigStd && !sigReordered) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            chatCellDesc, m.name, m.paramDescs, chatCellDesc)) {
                        if (drawTimeInternalM.equals(ref.name)) {
                            drawTimeM = m.name;
                            drawTimeParams = m.paramDescs;
                            break;
                        }
                    }
                    if (drawTimeM != null) break;
                }
            } else if (drawTimeM != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(chatCellDesc)) {
                    if (!m.isStatic && drawTimeM.equals(m.name) && "V".equals(m.returnDesc)
                            && m.paramDescs.length == 3) {
                        drawTimeParams = m.paramDescs;
                        break;
                    }
                }
            }
            if (drawTimeM != null) {
                ctx.addMethod("ChatMessageCell", "drawTime", drawTimeM);
                String timeLayoutField = MappingContext.hasFieldNamed(scanner, chatCellDesc, "timeLayout")
                        ? "timeLayout" : null;
                if (timeLayoutField == null && drawTimeParams != null) {
                    java.util.Set<String> slReads = new java.util.HashSet<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            chatCellDesc, drawTimeM, drawTimeParams, chatCellDesc)) {
                        if ("Landroid/text/StaticLayout;".equals(rf.typeDesc)) {
                            slReads.add(rf.name);
                        }
                    }
                    if (slReads.size() == 1) {
                        timeLayoutField = slReads.iterator().next();
                    }
                }
                if (timeLayoutField != null) {
                    ctx.addField("ChatMessageCell", "timeLayout", timeLayoutField);
                }
            }
        }

        // ChatActivityEnterView#senderSelectView & #updateSendAsButton(Z, Z)
        String enterDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_ACTIVITY_ENTER_VIEW);
        if (enterDesc != null) {
            String senderSelectField = MappingContext.hasFieldNamed(scanner, enterDesc, "senderSelectView")
                    ? "senderSelectView" : null;
            if (senderSelectField == null) {
                String ssvDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/SenderSelectView;")
                        ? "Lorg/telegram/ui/Components/SenderSelectView;"
                        : scanner.findClassByStrings(null, "Landroid/view/View;", "AccDescrSendAsPeer");
                if (ssvDesc != null) {
                    senderSelectField = scanner.findSingleField(enterDesc, false, ssvDesc);
                }
            }
            if (senderSelectField != null) {
                ctx.addField("ChatActivityEnterView", "senderSelectView", senderSelectField);
            }
            String updSendAs = MappingContext.hasMethodNamed(scanner, enterDesc, "updateSendAsButton")
                    ? "updateSendAsButton" : null;
            if (updSendAs == null && senderSelectField != null) {
                String uniqueUpd2 = null;
                boolean multi2 = false;
                String uniqueUpd1 = null;
                boolean multi1 = false;
                for (DexScanner.MethodInfo em : scanner.getMethods(enterDesc)) {
                    if (em.isStatic || !"V".equals(em.returnDesc)
                            || em.getInsnsSize() < 250 || !em.readsFieldNamed(senderSelectField)) {
                        continue;
                    }
                    if (em.paramDescs.length == 2 && "Z".equals(em.paramDescs[0]) && "Z".equals(em.paramDescs[1])) {
                        if (uniqueUpd2 == null) uniqueUpd2 = em.name;
                        else if (!uniqueUpd2.equals(em.name)) multi2 = true;
                    } else if (em.paramDescs.length == 1 && "Z".equals(em.paramDescs[0])) {
                        if (uniqueUpd1 == null) uniqueUpd1 = em.name;
                        else if (!uniqueUpd1.equals(em.name)) multi1 = true;
                    }
                }
                if (!multi2 && uniqueUpd2 != null) {
                    updSendAs = uniqueUpd2;
                } else if (!multi1 && uniqueUpd1 != null) {
                    updSendAs = uniqueUpd1;
                }
            }
            if (updSendAs != null) {
                ctx.addMethod("ChatActivityEnterView", "updateSendAsButton", updSendAs);
            }
        }

        // ChatAttachAlertPhotoLayout#checkCamera(Z), #onShow(AttachAlertLayout), #openCamera*
        String photoLayoutDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/ChatAttachAlertPhotoLayout;")
                ? "Lorg/telegram/ui/Components/ChatAttachAlertPhotoLayout;" : null;
        final String[] checkCamM = new String[1];
        if (photoLayoutDesc == null) {
            photoLayoutDesc = scanner.findClassByPredicate(null, null, (d, fs, ms) -> {
                for (DexScanner.MethodInfo m : ms) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "Z".equals(m.paramDescs[0]) && m.usesString("android.permission.CAMERA")
                            && m.getInsnsSize() >= 80 && m.getInsnsSize() <= 350) {
                        checkCamM[0] = m.name;
                        return true;
                    }
                }
                return false;
            });
        } else if (MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "checkCamera")) {
            checkCamM[0] = "checkCamera";
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(photoLayoutDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "Z".equals(m.paramDescs[0]) && m.usesString("android.permission.CAMERA")) {
                    checkCamM[0] = m.name;
                    break;
                }
            }
        }
        if (photoLayoutDesc != null) {
            ctx.addClass(ClassNames.CHAT_ATTACH_ALERT_PHOTO_LAYOUT, photoLayoutDesc);
            if (checkCamM[0] != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "checkCamera", checkCamM[0]);
            }
            String onShowM = MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "onShow")
                    ? "onShow" : null;
            if (onShowM == null) {
                String plSuper = scanner.getSuperClass(photoLayoutDesc);
                if (plSuper != null && !"Ljava/lang/Object;".equals(plSuper)) {
                    onShowM = scanner.findSingleMethod(photoLayoutDesc, false, "V", plSuper);
                }
            }
            if (onShowM != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "onShow", onShowM);
            }
            String openCamM = MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "openCamera")
                    ? "openCamera" : null;
            String openByClickM = MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "openCameraByClick")
                    ? "openCameraByClick" : null;
            String openWithPermM = MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "openCameraWithPermissionCheck")
                    ? "openCameraWithPermissionCheck" : null;
            String showCamM = MappingContext.hasMethodNamed(scanner, photoLayoutDesc, "showCamera")
                    ? "showCamera" : null;

            List<DexScanner.MethodInfo> photoMethods = scanner.getMethods(photoLayoutDesc);
            if (openCamM == null) {
                List<DexScanner.MethodInfo> progressCands = new ArrayList<>();
                for (DexScanner.MethodInfo m : photoMethods) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "Z".equals(m.paramDescs[0]) && m.usesString("cameraOpenProgress")) {
                        progressCands.add(m);
                    }
                }
                for (DexScanner.MethodInfo caller : photoMethods) {
                    if (caller.isStatic || !"V".equals(caller.returnDesc) || caller.paramDescs.length != 0) continue;
                    int csz = caller.getInsnsSize();
                    if (csz < 8 || csz > 80) continue;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            photoLayoutDesc, caller.name, caller.paramDescs, photoLayoutDesc)) {
                        if (mr.paramDescs.length == 1 && "Z".equals(mr.paramDescs[0]) && "V".equals(mr.returnDesc)) {
                            for (DexScanner.MethodInfo cand : progressCands) {
                                if (cand.name.equals(mr.name)) {
                                    openCamM = cand.name;
                                    if (openByClickM == null) openByClickM = caller.name;
                                    break;
                                }
                            }
                        }
                        if (openCamM != null) break;
                    }
                    if (openCamM != null) break;
                }
                if (openCamM == null && !progressCands.isEmpty()) {
                    DexScanner.MethodInfo largest = progressCands.get(0);
                    for (int i = 1; i < progressCands.size(); i++) {
                        DexScanner.MethodInfo cand = progressCands.get(i);
                        if (cand.getInsnsSize() > largest.getInsnsSize()) {
                            largest = cand;
                        }
                    }
                    openCamM = largest.name;
                }
            }
            if (openByClickM == null && openCamM != null) {
                for (DexScanner.MethodInfo caller : photoMethods) {
                    if (caller.isStatic || !"V".equals(caller.returnDesc) || caller.paramDescs.length != 0) continue;
                    int csz = caller.getInsnsSize();
                    if (csz < 8 || csz > 80) continue;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            photoLayoutDesc, caller.name, caller.paramDescs, photoLayoutDesc)) {
                        if (openCamM.equals(mr.name) && mr.paramDescs.length == 1 && "Z".equals(mr.paramDescs[0])) {
                            openByClickM = caller.name;
                            break;
                        }
                    }
                    if (openByClickM != null) break;
                }
            }
            if (openWithPermM == null && openByClickM != null) {
                for (DexScanner.MethodInfo caller : photoMethods) {
                    if (caller.isStatic || !"V".equals(caller.returnDesc) || caller.paramDescs.length != 0) continue;
                    if (!caller.usesString("android.permission.CAMERA")) continue;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                            photoLayoutDesc, caller.name, caller.paramDescs, photoLayoutDesc)) {
                        if (openByClickM.equals(mr.name) && mr.paramDescs.length == 0) {
                            openWithPermM = caller.name;
                            break;
                        }
                    }
                    if (openWithPermM != null) break;
                }
            }
            if (showCamM == null && checkCamM[0] != null) {
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        photoLayoutDesc, checkCamM[0], new String[]{"Z"}, photoLayoutDesc)) {
                    if (mr.paramDescs.length == 0 && "V".equals(mr.returnDesc)) {
                        for (DexScanner.MethodInfo m : photoMethods) {
                            if (!m.isStatic && m.name.equals(mr.name) && m.paramDescs.length == 0
                                    && "V".equals(m.returnDesc) && m.getInsnsSize() >= 150) {
                                showCamM = m.name;
                                break;
                            }
                        }
                    }
                    if (showCamM != null) break;
                }
            }
            if (openByClickM != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "openCameraByClick", openByClickM);
            }
            if (openWithPermM != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "openCameraWithPermissionCheck", openWithPermM);
            }
            if (openCamM != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "openCamera", openCamM);
            }
            if (showCamM != null) {
                ctx.addMethod("ChatAttachAlertPhotoLayout", "showCamera", showCamM);
            }
        }

        resolveChannelButtonsLayout(ctx, scanner);
        resolveChatGreetingsView(ctx, scanner);
    }

    private static void resolveReactionsLayoutTargets(
            MappingContext ctx,
            DexScanner scanner,
            String chatCellDesc,
            String msgObjDesc,
            String drawReactM) {
        String[] drawParams = new String[]{"Landroid/graphics/Canvas;", "F", "Ljava/lang/Integer;"};
        String hasReact = MappingContext.hasZeroArgMethodNamed(scanner, chatCellDesc, "hasReactionsToDraw")
                ? "hasReactionsToDraw" : null;
        if (hasReact == null && drawReactM != null) {
            String candidate = null;
            boolean ambiguous = false;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    chatCellDesc, drawReactM, drawParams, chatCellDesc)) {
                if (mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)) {
                    if (candidate == null) {
                        candidate = mr.name;
                    } else if (!candidate.equals(mr.name)) {
                        ambiguous = true;
                        break;
                    }
                }
            }
            if (!ambiguous && candidate != null) {
                hasReact = candidate;
            }
        }
        if (hasReact != null) {
            ctx.addMethod("ChatMessageCell", "hasReactionsToDraw", hasReact);
        }

        String rlibDesc = MappingContext.hasClass(
                scanner, "Lorg/telegram/ui/Components/Reactions/ReactionsLayoutInBubble;")
                ? "Lorg/telegram/ui/Components/Reactions/ReactionsLayoutInBubble;" : null;
        String setMessageM = null;
        if (rlibDesc != null && msgObjDesc != null) {
            setMessageM = findReactionsSetMessageMethod(scanner, rlibDesc, msgObjDesc);
        } else if (drawReactM != null && msgObjDesc != null) {
            Set<String> checkedTypes = new LinkedHashSet<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    chatCellDesc, drawReactM, drawParams, chatCellDesc)) {
                String td = rf.typeDesc;
                if (td == null || !td.startsWith("L") || td.startsWith("Ljava/") || td.startsWith("Landroid/")) {
                    continue;
                }
                if (!checkedTypes.add(td)) continue;
                String sm = findReactionsSetMessageMethod(scanner, td, msgObjDesc);
                if (sm != null) {
                    rlibDesc = td;
                    setMessageM = sm;
                    break;
                }
            }
        }
        if (rlibDesc != null) {
            ctx.addClass(ClassNames.REACTIONS_LAYOUT_IN_BUBBLE, rlibDesc);
            if (setMessageM != null) {
                ctx.addMethod("ReactionsLayoutInBubble", "setMessage", setMessageM);
            }
        }
    }

    private static String findReactionsSetMessageMethod(
            DexScanner scanner, String rlibDesc, String msgObjDesc) {
        String candidate = null;
        boolean ambiguous = false;
        for (DexScanner.MethodInfo m : scanner.getMethods(rlibDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 3 || m.paramDescs.length > 4) {
                continue;
            }
            if (!msgObjDesc.equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            if (m.paramDescs.length == 4 && !"Z".equals(m.paramDescs[2])) {
                continue;
            }
            if ("setMessage".equals(m.name)) {
                return "setMessage";
            }
            if (m.getInsnsSize() < 150) continue;
            if (candidate == null) {
                candidate = m.name;
            } else if (!candidate.equals(m.name)) {
                ambiguous = true;
            }
        }
        return (!ambiguous) ? candidate : null;
    }

    private static void resolveContactAddUniversalTargets(
            MappingContext ctx, DexScanner scanner, String contactAddDesc) {
        DexScanner.MethodInfo createViewM = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(contactAddDesc)) {
            if (!m.isStatic
                    && "Landroid/view/View;".equals(m.returnDesc)
                    && m.paramDescs.length == 1
                    && "Landroid/content/Context;".equals(m.paramDescs[0])) {
                createViewM = m;
                if ("createView".equals(m.name)) break;
            }
        }
        if (createViewM == null) return;

        String checkShareField = MappingContext.hasFieldNamed(scanner, contactAddDesc, "checkShare")
                ? "checkShare" : null;
        if (checkShareField == null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    contactAddDesc, createViewM.name, createViewM.paramDescs, contactAddDesc)) {
                if ("Z".equals(wf.typeDesc)) {
                    checkShareField = wf.name;
                }
            }
        }
        if (checkShareField != null) {
            ctx.addField("ContactAddActivity", "checkShare", checkShareField);
        }

        String listViewField = null;
        String urvDesc = null;
        String adapterField = null;
        String adapterDesc = null;
        String updateMethod = null;

        for (DexScanner.FieldInfo f : scanner.getFields(contactAddDesc)) {
            if (!f.isStatic && "listView".equals(f.name) && f.typeDesc != null && f.typeDesc.startsWith("L")) {
                listViewField = f.name;
                urvDesc = f.typeDesc;
                break;
            }
        }
        if (urvDesc != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(urvDesc)) {
                if (!f.isStatic && "adapter".equals(f.name) && f.typeDesc != null && f.typeDesc.startsWith("L")) {
                    adapterField = f.name;
                    adapterDesc = f.typeDesc;
                    break;
                }
            }
            if (adapterDesc != null && MappingContext.hasMethodNamed(scanner, adapterDesc, "update")) {
                for (DexScanner.MethodInfo m : scanner.getMethods(adapterDesc)) {
                    if (!m.isStatic && "update".equals(m.name) && "V".equals(m.returnDesc)
                            && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                        updateMethod = "update";
                        break;
                    }
                }
            }
        }

        if (listViewField == null || adapterField == null || updateMethod == null) {
            List<DexScanner.FieldInfo> writtenRefs = new ArrayList<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    contactAddDesc, createViewM.name, createViewM.paramDescs, contactAddDesc)) {
                String td = wf.typeDesc;
                if (td != null && td.startsWith("L") && !td.startsWith("Ljava/") && !td.startsWith("Landroid/")) {
                    writtenRefs.add(wf);
                }
            }
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    contactAddDesc, createViewM.name, createViewM.paramDescs, null)) {
                if (!"V".equals(mr.returnDesc) || mr.paramDescs.length != 1 || !"Z".equals(mr.paramDescs[0])) {
                    continue;
                }
                String owner = mr.ownerDesc;
                if (owner == null || !owner.startsWith("L")
                        || owner.startsWith("Ljava/") || owner.startsWith("Landroid/")
                        || contactAddDesc.equals(owner)) {
                    continue;
                }
                for (DexScanner.FieldInfo wf : writtenRefs) {
                    String candUrv = wf.typeDesc;
                    for (DexScanner.FieldInfo uf : scanner.getFields(candUrv)) {
                        if (!uf.isStatic && owner.equals(uf.typeDesc)) {
                            listViewField = wf.name;
                            urvDesc = candUrv;
                            adapterField = uf.name;
                            adapterDesc = owner;
                            updateMethod = mr.name;
                        }
                    }
                }
            }
        }

        if (listViewField != null && adapterField != null && updateMethod != null) {
            ctx.addField("ContactAddActivity", "listView", listViewField);
            ctx.addField("UniversalRecyclerView", "adapter", adapterField);
            ctx.addMethod("UniversalAdapter", "update", updateMethod);
        }
    }

    private static void resolveChannelButtonsLayout(MappingContext ctx, DexScanner scanner) {
        String rawDesc = "Lorg/telegram/ui/Components/chat/layouts/ChatActivityChannelButtonsLayout;";
        String layoutDesc = MappingContext.hasClass(scanner, rawDesc) ? rawDesc : null;
        final String[] showBtnM = new String[1];
        if (layoutDesc != null) {
            if (MappingContext.hasMethodNamed(scanner, layoutDesc, "showButton")) {
                showBtnM[0] = "showButton";
            } else {
                showBtnM[0] = findChannelShowButtonMethod(scanner.getMethods(layoutDesc));
            }
        } else {
            layoutDesc = scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (d, fs, ms) -> {
                int staticIntArrays = 0;
                boolean hasRectF = false;
                boolean hasHashSet = false;
                for (DexScanner.FieldInfo f : fs) {
                    if ("Landroid/graphics/RectF;".equals(f.typeDesc)) {
                        hasRectF = true;
                    }
                    if (f.isStatic && "[I".equals(f.typeDesc)) {
                        staticIntArrays++;
                    } else if (!f.isStatic && "Ljava/util/HashSet;".equals(f.typeDesc)) {
                        hasHashSet = true;
                    }
                }
                if (staticIntArrays < 3 || !hasRectF || !hasHashSet) return false;
                String sb = findChannelShowButtonMethod(ms);
                if (sb != null) {
                    showBtnM[0] = sb;
                    return true;
                }
                return false;
            });
        }
        if (layoutDesc != null) {
            ctx.addClass(ClassNames.CHAT_ACTIVITY_CHANNEL_BUTTONS_LAYOUT, layoutDesc);
            if (showBtnM[0] != null) {
                ctx.addMethod("ChatActivityChannelButtonsLayout", "showButton", showBtnM[0]);
            }
        }
    }

    private static String findChannelShowButtonMethod(List<DexScanner.MethodInfo> methods) {
        String candidate = null;
        boolean ambiguous = false;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 3
                    || !"I".equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1]) || !"Z".equals(m.paramDescs[2])) {
                continue;
            }
            if ("showButton".equals(m.name)) {
                return "showButton";
            }
            int sz = m.getInsnsSize();
            if (sz < 40 || sz > 200) continue;
            if (candidate == null) {
                candidate = m.name;
            } else if (!candidate.equals(m.name)) {
                ambiguous = true;
            }
        }
        return (!ambiguous) ? candidate : null;
    }

    private static void resolveChatGreetingsView(MappingContext ctx, DexScanner scanner) {
        String rawDesc = "Lorg/telegram/ui/Components/ChatGreetingsView;";
        String greetDesc = MappingContext.hasClass(scanner, rawDesc) ? rawDesc : null;
        if (greetDesc == null) {
            greetDesc = scanner.findClassByPredicate(null, "Landroid/widget/LinearLayout;", (d, fs, ms) -> {
                boolean hasAnimSet = false;
                boolean hasFrameLayout = false;
                int textViews = 0;
                for (DexScanner.FieldInfo f : fs) {
                    if (f.isStatic) continue;
                    if ("Landroid/animation/AnimatorSet;".equals(f.typeDesc)) hasAnimSet = true;
                    else if ("Landroid/widget/FrameLayout;".equals(f.typeDesc)) hasFrameLayout = true;
                    else if ("Landroid/widget/TextView;".equals(f.typeDesc)) textViews++;
                }
                if (!hasAnimSet || !hasFrameLayout || textViews < 2) return false;
                for (DexScanner.MethodInfo m : ms) {
                    if (m.codeOff != 0 && m.usesString("paintChatActionBackground")) {
                        return true;
                    }
                }
                // Telegram 13.5+ migrated ChatGreetingsView to ThemeBind (addColorKeys) and dropped paintChatActionBackground.
                boolean hasAddColorKeys = false;
                boolean hasSetStickerStr = false;
                boolean hasSetStickerDoc = false;
                for (DexScanner.MethodInfo m : ms) {
                    if (m.isStatic) continue;
                    if ("addColorKeys".equals(m.name) && "V".equals(m.returnDesc)
                            && m.paramDescs.length == 1 && "Ljava/util/HashSet;".equals(m.paramDescs[0])) {
                        hasAddColorKeys = true;
                    } else if ("setSticker".equals(m.name) && "V".equals(m.returnDesc) && m.paramDescs.length == 1) {
                        if ("Ljava/lang/String;".equals(m.paramDescs[0])) {
                            hasSetStickerStr = true;
                        } else if (m.paramDescs[0].contains("Document")) {
                            hasSetStickerDoc = true;
                        }
                    }
                }
                return hasAddColorKeys && hasSetStickerStr && hasSetStickerDoc;
            });
        }
        if (greetDesc != null) {
            ctx.addClass(ClassNames.CHAT_GREETINGS_VIEW, greetDesc);
        }
    }

    private static boolean isVideoPlayerType(DexScanner scanner, String typeDesc) {
        if (typeDesc == null || !typeDesc.startsWith("L")
                || typeDesc.startsWith("Ljava/")
                || typeDesc.startsWith("Landroid/")
                || MappingContext.isViewSubclass(scanner, typeDesc)) {
            return false;
        }
        boolean hasSeekTo = false;
        boolean hasPlayerBoolOrFloat = false;
        for (DexScanner.MethodInfo vm : scanner.getMethods(typeDesc)) {
            if (vm.isStatic || !"V".equals(vm.returnDesc) || vm.paramDescs.length != 1) continue;
            if (!hasSeekTo && "J".equals(vm.paramDescs[0])) {
                hasSeekTo = true;
            } else if (!hasPlayerBoolOrFloat && "Z".equals(vm.paramDescs[0]) && vm.codeOff != 0) {
                int extBool = 0;
                int extFloat = 0;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(typeDesc, vm.name, vm.paramDescs, null)) {
                    if (typeDesc.equals(mr.ownerDesc) || mr.ownerDesc.startsWith("Ljava/") || mr.ownerDesc.startsWith("Landroid/")) {
                        continue;
                    }
                    if ("V".equals(mr.returnDesc) && mr.paramDescs.length == 1) {
                        if ("Z".equals(mr.paramDescs[0])) extBool++;
                        else if ("F".equals(mr.paramDescs[0])) extFloat++;
                    }
                }
                if (extBool >= 2 || extFloat >= 2) {
                    hasPlayerBoolOrFloat = true;
                }
            }
            if (hasSeekTo && hasPlayerBoolOrFloat) return true;
        }
        return false;
    }

    private static void resolvePhotoViewerVideoPositionAndDuration(
            MappingContext ctx,
            DexScanner scanner,
            String photoViewerDesc,
            String resolvedVpDesc) {
        String vpGetPos = null;
        if (resolvedVpDesc != null) {
            if (MappingContext.hasZeroArgMethodNamed(scanner, resolvedVpDesc, "getCurrentPosition")) {
                for (DexScanner.MethodInfo m : scanner.getMethods(resolvedVpDesc)) {
                    if (!m.isStatic && "J".equals(m.returnDesc) && m.paramDescs.length == 0
                            && "getCurrentPosition".equals(m.name)) {
                        vpGetPos = m.name;
                        break;
                    }
                }
            }
            if (vpGetPos == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(resolvedVpDesc)) {
                    if (m.isStatic || !"J".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                        continue;
                    }
                    for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(
                            resolvedVpDesc, m.name, m.paramDescs, null)) {
                        if (!resolvedVpDesc.equals(r.ownerDesc) && "J".equals(r.returnDesc)
                                && r.paramDescs.length == 0 && "getCurrentPosition".equals(r.name)) {
                            vpGetPos = m.name;
                            break;
                        }
                    }
                    if (vpGetPos != null) break;
                }
            }
            if (vpGetPos == null) {
                List<String> cands = new ArrayList<>();
                for (DexScanner.MethodInfo m : scanner.getMethods(resolvedVpDesc)) {
                    if (m.isStatic || !"J".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                        continue;
                    }
                    int sz = m.getInsnsSize();
                    if (sz < 15 || sz > 60) continue;
                    boolean callsDuration = false;
                    Set<String> extLongMethods = new LinkedHashSet<>();
                    for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(
                            resolvedVpDesc, m.name, m.paramDescs, null)) {
                        if (resolvedVpDesc.equals(r.ownerDesc)
                                || r.ownerDesc.startsWith("Ljava/")
                                || r.ownerDesc.startsWith("Landroid/")) {
                            continue;
                        }
                        if ("J".equals(r.returnDesc) && r.paramDescs.length == 0) {
                            if ("getDuration".equals(r.name)) {
                                callsDuration = true;
                            } else {
                                extLongMethods.add(r.name);
                            }
                        }
                    }
                    if (!callsDuration && extLongMethods.size() == 1) {
                        cands.add(m.name);
                    }
                }
                if (cands.size() == 1) {
                    vpGetPos = cands.get(0);
                }
            }
            if (vpGetPos != null) {
                ctx.addMethod("VideoPlayer", "getCurrentPosition", vpGetPos);
            }
        }

        String pvGetPos = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
            if (!m.isStatic && "J".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "getCurrentVideoPosition".equals(m.name)) {
                pvGetPos = m.name;
                break;
            }
        }
        if (pvGetPos == null && resolvedVpDesc != null && vpGetPos != null) {
            DexScanner.MethodInfo bestWeb = null;
            DexScanner.MethodInfo bestLarge = null;
            boolean largeTie = false;
            for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                if (m.isStatic || !"J".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                    continue;
                }
                boolean callsVpGetPos = false;
                boolean callsWebGetPos = false;
                for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(
                        photoViewerDesc, m.name, m.paramDescs, null)) {
                    if (resolvedVpDesc.equals(r.ownerDesc) && vpGetPos.equals(r.name)
                            && "J".equals(r.returnDesc) && r.paramDescs.length == 0) {
                        callsVpGetPos = true;
                    } else if (!resolvedVpDesc.equals(r.ownerDesc)
                            && "getCurrentPosition".equals(r.name)
                            && r.paramDescs.length == 0) {
                        callsWebGetPos = true;
                    }
                }
                if (!callsVpGetPos) continue;
                int sz = m.getInsnsSize();
                if (callsWebGetPos && (bestWeb == null || sz > bestWeb.getInsnsSize())) {
                    bestWeb = m;
                }
                if (sz >= 20) {
                    if (bestLarge == null || sz > bestLarge.getInsnsSize()) {
                        bestLarge = m;
                        largeTie = false;
                    } else if (sz == bestLarge.getInsnsSize()) {
                        largeTie = true;
                    }
                }
            }
            if (bestWeb != null) {
                pvGetPos = bestWeb.name;
            } else if (bestLarge != null && !largeTie) {
                pvGetPos = bestLarge.name;
            }
        }
        if (pvGetPos != null) {
            ctx.addMethod("PhotoViewer", "getCurrentVideoPosition", pvGetPos);
        }

        for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
            if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 0
                    && "getDoubleTapDuration".equals(m.name)) {
                ctx.addMethod("PhotoViewer", "getDoubleTapDuration", m.name);
                break;
            }
        }
    }

    private static void resolvePhotoViewerMute(
            MappingContext ctx,
            DexScanner scanner,
            String photoViewerDesc,
            String resolvedVpDesc,
            String resolvedVpSetMute) {
        String muteField = MappingContext.hasFieldNamed(scanner, photoViewerDesc, "muteVideo")
                ? "muteVideo" : null;
        String updMuteMethod = MappingContext.hasZeroArgMethodNamed(scanner, photoViewerDesc, "updateMuteButton")
                ? "updateMuteButton" : null;

        if ((muteField == null || updMuteMethod == null) && resolvedVpDesc != null) {
            Map<String, List<DexScanner.MethodInfo>> byVpCall = new HashMap<>();
            for (DexScanner.MethodInfo pm : scanner.getMethods(photoViewerDesc)) {
                if (pm.isStatic || !"V".equals(pm.returnDesc) || pm.paramDescs.length != 0) continue;
                int sz = pm.getInsnsSize();
                if (sz < 100 || sz > 350) continue;
                Set<String> vpBoolMethods = new LinkedHashSet<>();
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        photoViewerDesc, pm.name, pm.paramDescs, resolvedVpDesc)) {
                    if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 1
                            && "Z".equals(ref.paramDescs[0])) {
                        if (resolvedVpSetMute == null || resolvedVpSetMute.equals(ref.name)) {
                            vpBoolMethods.add(ref.name);
                        }
                    }
                }
                for (String vpM : vpBoolMethods) {
                    byVpCall.computeIfAbsent(vpM, k -> new ArrayList<>()).add(pm);
                }
            }

            String matchedMute = null;
            String matchedUpd = null;
            boolean ambiguous = false;
            for (List<DexScanner.MethodInfo> group : byVpCall.values()) {
                if (group.size() < 2) continue;
                List<Set<String>> methodBoolReads = new ArrayList<>(group.size());
                for (DexScanner.MethodInfo pm : group) {
                    Set<String> boolReads = new LinkedHashSet<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            photoViewerDesc, pm.name, pm.paramDescs, photoViewerDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            boolReads.add(rf.name);
                        }
                    }
                    methodBoolReads.add(boolReads);
                }
                for (int i = 0; i < group.size() && !ambiguous; i++) {
                    Set<String> syncReads = methodBoolReads.get(i);
                    if (syncReads.size() != 1) continue;
                    String candMute = syncReads.iterator().next();
                    for (int j = 0; j < group.size(); j++) {
                        if (i == j) continue;
                        Set<String> updReads = methodBoolReads.get(j);
                        if (updReads.size() >= 2 && updReads.contains(candMute)) {
                            String candUpd = group.get(j).name;
                            if (matchedMute == null) {
                                matchedMute = candMute;
                                matchedUpd = candUpd;
                            } else if (!matchedMute.equals(candMute) || !matchedUpd.equals(candUpd)) {
                                ambiguous = true;
                                break;
                            }
                        }
                    }
                }
            }
            if (!ambiguous && matchedMute != null && matchedUpd != null) {
                if (muteField == null) muteField = matchedMute;
                if (updMuteMethod == null) updMuteMethod = matchedUpd;
            } else if (resolvedVpSetMute != null) {
                List<DexScanner.MethodInfo> muteCallers = byVpCall.get(resolvedVpSetMute);
                if (muteCallers != null && muteCallers.size() == 1) {
                    DexScanner.MethodInfo sole = muteCallers.get(0);
                    if (updMuteMethod == null) {
                        updMuteMethod = sole.name;
                    }
                    if (muteField == null) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                photoViewerDesc, sole.name, sole.paramDescs, photoViewerDesc)) {
                            if ("Z".equals(rf.typeDesc)) {
                                muteField = rf.name;
                                break;
                            }
                        }
                    }
                }
            }
        }

        if (muteField != null) {
            ctx.addField("PhotoViewer", "muteVideo", muteField);
        }
        if (updMuteMethod != null) {
            ctx.addMethod("PhotoViewer", "updateMuteButton", updMuteMethod);
        }
    }

    private static void resolvePhotoViewerVideoSpeed(
            MappingContext ctx,
            DexScanner scanner,
            String photoViewerDesc,
            String resolvedVpDesc) {
        String speedField = MappingContext.hasFieldNamed(scanner, photoViewerDesc, "currentVideoSpeed")
                ? "currentVideoSpeed" : null;
        String onPhotoShowMethod = null;
        String setMenuItemIconMethod = MappingContext.hasMethodNamed(scanner, photoViewerDesc, "setMenuItemIcon")
                ? "setMenuItemIcon" : null;
        String vpSetSpeedMethod = resolvedVpDesc != null
                && MappingContext.hasMethodNamed(scanner, resolvedVpDesc, "setPlaybackSpeed")
                ? "setPlaybackSpeed" : null;

        DexScanner.MethodInfo chooseSpeedM = null;
        DexScanner.MethodInfo onPhotoShowM = null;
        for (DexScanner.MethodInfo pm : scanner.getMethods(photoViewerDesc)) {
            if (pm.isStatic || !"V".equals(pm.returnDesc) || pm.codeOff == 0) continue;
            if (!pm.usesString("playback_speed")) continue;
            boolean hasFloatParam = false;
            for (String pd : pm.paramDescs) {
                if ("F".equals(pd)) {
                    hasFloatParam = true;
                    break;
                }
            }
            if (hasFloatParam && pm.paramDescs.length <= 3) {
                chooseSpeedM = pm;
            } else if (pm.paramDescs.length >= 4) {
                onPhotoShowM = pm;
            }
        }

        if (onPhotoShowM != null) {
            onPhotoShowMethod = onPhotoShowM.name;
        } else if (MappingContext.hasMethodNamed(scanner, photoViewerDesc, "onPhotoShow")) {
            onPhotoShowMethod = "onPhotoShow";
        }

        if (speedField == null && onPhotoShowM != null) {
            DexScanner.FieldInfo written = scanner.findInstanceFieldWrittenAfterString(
                    photoViewerDesc, onPhotoShowM.name, onPhotoShowM.paramDescs,
                    "playback_speed", photoViewerDesc, "F", 80, false);
            if (written != null) {
                speedField = written.name;
            }
        }
        if (speedField == null && chooseSpeedM != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    photoViewerDesc, chooseSpeedM.name, chooseSpeedM.paramDescs, photoViewerDesc)) {
                if ("F".equals(rf.typeDesc)) {
                    speedField = rf.name;
                    break;
                }
            }
        }

        if (chooseSpeedM != null) {
            if (vpSetSpeedMethod == null && resolvedVpDesc != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        photoViewerDesc, chooseSpeedM.name, chooseSpeedM.paramDescs, resolvedVpDesc)) {
                    if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 1
                            && "F".equals(ref.paramDescs[0])) {
                        vpSetSpeedMethod = ref.name;
                        break;
                    }
                }
            }
            if (setMenuItemIconMethod == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        photoViewerDesc, chooseSpeedM.name, chooseSpeedM.paramDescs, photoViewerDesc)) {
                    if ("V".equals(ref.returnDesc)
                            && ((ref.paramDescs.length == 2
                                    && "Z".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1]))
                                || (ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])))) {
                        setMenuItemIconMethod = ref.name;
                        break;
                    }
                }
            }
        }

        if (speedField != null) {
            ctx.addField("PhotoViewer", "currentVideoSpeed", speedField);
        }
        if (onPhotoShowMethod != null) {
            ctx.addMethod("PhotoViewer", "onPhotoShow", onPhotoShowMethod);
        }
        if (setMenuItemIconMethod != null) {
            ctx.addMethod("PhotoViewer", "setMenuItemIcon", setMenuItemIconMethod);
        }
        if (vpSetSpeedMethod != null) {
            ctx.addMethod("VideoPlayer", "setPlaybackSpeed", vpSetSpeedMethod);
        }
    }

    private static void resolveVideoPlayerQuality(
            MappingContext ctx,
            DexScanner scanner,
            String resolvedVpDesc) {
        if (resolvedVpDesc == null) return;
        String prepMethod = null;
        String qDesc = null;

        List<DexScanner.MethodInfo> vpMethods = scanner.getMethods(resolvedVpDesc);
        for (DexScanner.MethodInfo m : vpMethods) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[0])
                    && m.paramDescs[1] != null && m.paramDescs[1].startsWith("L")
                    && m.usesString("hls")) {
                prepMethod = m.name;
                qDesc = m.paramDescs[1];
                break;
            }
        }

        if (prepMethod == null) {
            for (DexScanner.MethodInfo m : vpMethods) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2
                        || !"Ljava/util/ArrayList;".equals(m.paramDescs[0])) {
                    continue;
                }
                String cand = m.paramDescs[1];
                if (cand == null || !cand.startsWith("L")
                        || cand.startsWith("Ljava/") || cand.startsWith("Landroid/")) {
                    continue;
                }
                int boolCount = 0;
                int intCount = 0;
                for (DexScanner.FieldInfo f : scanner.getFields(cand)) {
                    if (f.isStatic) continue;
                    if ("Z".equals(f.typeDesc)) boolCount++;
                    else if ("I".equals(f.typeDesc)) intCount++;
                }
                if (boolCount == 1 && intCount == 2) {
                    prepMethod = m.name;
                    qDesc = cand;
                    break;
                }
            }
        }

        if (prepMethod == null || qDesc == null) return;

        ctx.addClass(ClassNames.VIDEO_PLAYER_QUALITY, qDesc);
        ctx.addMethod("VideoPlayer", "preparePlayerQuality", prepMethod);

        String exactOrig = null;
        String firstBool = null;
        String exactWidth = null;
        String exactHeight = null;
        String firstInt = null;
        String secondInt = null;
        for (DexScanner.FieldInfo f : scanner.getFields(qDesc)) {
            if (f.isStatic) continue;
            if ("Z".equals(f.typeDesc)) {
                if ("original".equals(f.name)) exactOrig = f.name;
                if (firstBool == null) firstBool = f.name;
            } else if ("I".equals(f.typeDesc)) {
                if ("width".equals(f.name)) exactWidth = f.name;
                else if ("height".equals(f.name)) exactHeight = f.name;
                if (firstInt == null) firstInt = f.name;
                else if (secondInt == null) secondInt = f.name;
            }
        }

        String origField = exactOrig != null ? exactOrig : firstBool;
        String widthField = exactWidth != null ? exactWidth : firstInt;
        String heightField = exactHeight != null ? exactHeight : secondInt;
        if (origField != null) {
            ctx.addField("VideoPlayer$Quality", "original", origField);
        }
        if (widthField != null) {
            ctx.addField("VideoPlayer$Quality", "width", widthField);
        }
        if (heightField != null) {
            ctx.addField("VideoPlayer$Quality", "height", heightField);
        }
    }

    private static String findReactionsOverlayShowMethod(
            DexScanner scanner, List<DexScanner.MethodInfo> methods, String bfDesc) {
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 9
                    && (bfDesc == null || bfDesc.equals(m.paramDescs[0]))
                    && ("Landroid/view/View;".equals(m.paramDescs[2])
                            || MappingContext.isViewSubclass(scanner, m.paramDescs[2]))
                    && ("Landroid/view/View;".equals(m.paramDescs[3])
                            || MappingContext.isViewSubclass(scanner, m.paramDescs[3]))
                    && "F".equals(m.paramDescs[4]) && "F".equals(m.paramDescs[5])
                    && "I".equals(m.paramDescs[7]) && "I".equals(m.paramDescs[8])) {
                return m.name;
            }
        }
        return null;
    }

    private static void resolveDidPressUrlTarget(
            MappingContext ctx, DexScanner scanner, String chatCellDesc) {
        if (ctx == null || scanner == null || chatCellDesc == null) return;
        String delDesc = ctx.resolvedDescOrRaw(ClassNames.CHAT_MESSAGE_CELL_DELEGATE);
        if (delDesc == null) return;
        if (MappingContext.hasMethodNamed(scanner, delDesc, "didPressUrl")) {
            ctx.addMethod("ChatActivity$ChatMessageCellDelegate", "didPressUrl", "didPressUrl");
            return;
        }
        String matched = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(delDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            boolean match3 = m.paramDescs.length == 3
                    && chatCellDesc.equals(m.paramDescs[0])
                    && "Landroid/text/style/CharacterStyle;".equals(m.paramDescs[1])
                    && "Z".equals(m.paramDescs[2]);
            boolean match4 = m.paramDescs.length == 4
                    && chatCellDesc.equals(m.paramDescs[0])
                    && "Landroid/text/style/CharacterStyle;".equals(m.paramDescs[1])
                    && "Ljava/lang/String;".equals(m.paramDescs[2])
                    && "Z".equals(m.paramDescs[3]);
            if (!match3 && !match4) continue;
            if (matched != null) return; // ambiguous
            matched = m.name;
        }
        if (matched != null) {
            ctx.addMethod("ChatActivity$ChatMessageCellDelegate", "didPressUrl", matched);
        }
    }

    private static void resolveFileUploadPathTarget(MappingContext ctx, DexScanner scanner) {
        if (ctx == null || scanner == null) return;
        String fuoDesc = ctx.resolvedDescOrRaw(ClassNames.FILE_UPLOAD_OPERATION);
        if (fuoDesc == null) return;
        if (MappingContext.hasFieldNamed(scanner, fuoDesc, "uploadingFilePath")) {
            ctx.addField("FileUploadOperation", "uploadingFilePath", "uploadingFilePath");
            return;
        }
        String startM = ctx.methodMap.get("FileUploadOperation#start");
        Set<String> readInStart = new LinkedHashSet<>();
        if (startM != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    fuoDesc, startM, new String[0], fuoDesc)) {
                if ("Ljava/lang/String;".equals(rf.typeDesc)) {
                    readInStart.add(rf.name);
                }
            }
        }
        List<String> ctorStrs = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(fuoDesc)) {
            if (!"<init>".equals(m.name)) continue;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    fuoDesc, m.name, m.paramDescs, fuoDesc)) {
                if ("Ljava/lang/String;".equals(wf.typeDesc) && !ctorStrs.contains(wf.name)) {
                    ctorStrs.add(wf.name);
                }
            }
        }
        String pathField = null;
        if (readInStart.size() == 1) {
            String only = readInStart.iterator().next();
            if (ctorStrs.contains(only)) {
                pathField = only;
            }
        }
        if (pathField == null && ctorStrs.size() == 1) {
            pathField = ctorStrs.get(0);
        }
        if (pathField != null) {
            ctx.addField("FileUploadOperation", "uploadingFilePath", pathField);
        }
    }
}
