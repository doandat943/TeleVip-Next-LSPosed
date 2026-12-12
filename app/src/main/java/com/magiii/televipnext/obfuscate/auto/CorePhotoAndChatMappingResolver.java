package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.obfuscate.MappingKeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves PhotoViewer, SecretMediaViewer, MessageObject, ChatActivity, and PhotoViewerProvider mappings.
 */
final class CorePhotoAndChatMappingResolver {

    private CorePhotoAndChatMappingResolver() {}

    static final class PhotoChatTargets {
        final String photoViewerDesc;
        final String msgObjDesc;
        final String chatActDesc;
        final String pvProviderDesc;

        PhotoChatTargets(String photoViewerDesc, String msgObjDesc, String chatActDesc, String pvProviderDesc) {
            this.photoViewerDesc = photoViewerDesc;
            this.msgObjDesc = msgObjDesc;
            this.chatActDesc = chatActDesc;
            this.pvProviderDesc = pvProviderDesc;
        }
    }

    static PhotoChatTargets resolvePhotoAndChat(MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        String photoViewerDesc = DexScanner.javaToDesc(ClassNames.PHOTO_VIEWER);
        String msgObjDesc = null;
        String chatActDesc = null;
        String pvProviderDesc = null;

        String chatOpenPhoto = null;
        for (int pass = 0; pass < 2 && msgObjDesc == null; pass++) {
            for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 6
                        && "J".equals(m.paramDescs[2]) && "J".equals(m.paramDescs[3]) && "J".equals(m.paramDescs[4])
                        && (pass == 0
                                ? m.paramDescs[0].startsWith("Lorg/telegram/messenger/")
                                : (m.paramDescs[0].startsWith("L") && !m.paramDescs[0].startsWith("Ljava/") && !m.paramDescs[0].startsWith("Landroid/")))
                        && (pass == 0
                                ? m.paramDescs[1].startsWith("Lorg/telegram/ui/")
                                : (baseFragmentDesc != null
                                        ? scanner.isSubclassOf(m.paramDescs[1], baseFragmentDesc)
                                        : (m.paramDescs[1].startsWith("L") && !m.paramDescs[1].startsWith("Ljava/") && !m.paramDescs[1].startsWith("Landroid/"))))
                        && m.paramDescs[5].startsWith("L")
                        && !m.paramDescs[5].startsWith("Ljava/")
                        && !m.paramDescs[5].startsWith("Landroid/")) {
                    msgObjDesc = m.paramDescs[0];
                    chatActDesc = m.paramDescs[1];
                    pvProviderDesc = m.paramDescs[5];
                    chatOpenPhoto = m.name;
                    break;
                }
            }
        }

        resolvePhotoViewerMethods(ctx, scanner, photoViewerDesc, msgObjDesc, pvProviderDesc, chatOpenPhoto);
        resolveSecretMediaViewer(ctx, scanner, msgObjDesc);

        if (msgObjDesc != null) {
            resolveMessageObject(ctx, scanner, msgObjDesc);
        }

        if (chatActDesc != null) {
            resolveChatActivity(ctx, scanner, chatActDesc, msgObjDesc, baseFragmentDesc);
        }

        if (pvProviderDesc != null) {
            resolvePhotoViewerProvider(ctx, scanner, pvProviderDesc, msgObjDesc);
        }

        return new PhotoChatTargets(photoViewerDesc, msgObjDesc, chatActDesc, pvProviderDesc);
    }

    private static void resolvePhotoViewerMethods(
            MappingContext ctx,
            DexScanner scanner,
            String photoViewerDesc,
            String msgObjDesc,
            String pvProviderDesc,
            String chatOpenPhoto) {
        String callerOpenPhoto = null;
        if (msgObjDesc != null && pvProviderDesc != null) {
            callerOpenPhoto = scanner.findSingleMethod(photoViewerDesc, false, "Z",
                    msgObjDesc, "J", "J", "J", pvProviderDesc, "Z");
        }
        if (callerOpenPhoto != null) {
            ctx.addMethod("PhotoViewer", "openPhoto", callerOpenPhoto);
        } else if (chatOpenPhoto != null) {
            ctx.addMethod("PhotoViewer", "openPhoto", chatOpenPhoto);
        }

        // PhotoViewer#getInstance: largest static () -> PhotoViewer
        DexScanner.MethodInfo bestPvInst = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
            if (m.isStatic && photoViewerDesc.equals(m.returnDesc) && m.paramDescs.length == 0) {
                if (bestPvInst == null || m.getInsnsSize() > bestPvInst.getInsnsSize()) {
                    bestPvInst = m;
                }
            }
        }
        if (bestPvInst != null) {
            ctx.addMethod("PhotoViewer", "getInstance", bestPvInst.name);
        }

        // PhotoViewer#setParentActivity: prefer 1-arg (Activity) -> V, else largest (Activity, ...) -> V
        String setParentExact = scanner.findSingleMethod(photoViewerDesc, false, "V", "Landroid/app/Activity;");
        if (setParentExact != null) {
            ctx.addMethod("PhotoViewer", "setParentActivity", setParentExact);
        } else {
            DexScanner.MethodInfo bestSetParent = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 1 && m.paramDescs.length <= 3) {
                    boolean hasActivity = false;
                    for (String p : m.paramDescs) {
                        if ("Landroid/app/Activity;".equals(p)) {
                            hasActivity = true;
                            break;
                        }
                    }
                    if (hasActivity && (bestSetParent == null || m.getInsnsSize() > bestSetParent.getInsnsSize())) {
                        bestSetParent = m;
                    }
                }
            }
            if (bestSetParent != null) {
                ctx.addMethod("PhotoViewer", "setParentActivity", bestSetParent.name);
            }
        }

        // PhotoViewer#setIsAboutToSwitchToIndex: larger (I, Z, Z, Z) -> V or R8-reordered (Z, Z, Z, I) -> V
        DexScanner.MethodInfo bestSwitchIdx = null;
        DexScanner.MethodInfo smallSwitchIdx = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
            boolean matchesSig = !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                    && (("I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                            && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]))
                        || ("Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                            && "Z".equals(m.paramDescs[2]) && "I".equals(m.paramDescs[3])));
            if (matchesSig) {
                if (bestSwitchIdx == null || m.getInsnsSize() > bestSwitchIdx.getInsnsSize()) {
                    bestSwitchIdx = m;
                }
                if (smallSwitchIdx == null || m.getInsnsSize() < smallSwitchIdx.getInsnsSize()) {
                    smallSwitchIdx = m;
                }
            }
        }
        if (bestSwitchIdx != null) {
            ctx.addMethod("PhotoViewer", "setIsAboutToSwitchToIndex", bestSwitchIdx.name);
            String galleryField = MappingContext.hasFieldNamed(scanner, photoViewerDesc, "galleryButton")
                    ? "galleryButton" : null;
            if (galleryField == null && smallSwitchIdx != null && !smallSwitchIdx.name.equals(bestSwitchIdx.name)) {
                Set<String> smallSubItems = new HashSet<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        photoViewerDesc, smallSwitchIdx.name, smallSwitchIdx.paramDescs, photoViewerDesc)) {
                    if (rf.typeDesc.startsWith("Lorg/telegram/ui/ActionBar/")
                            || (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/")
                            && !rf.typeDesc.startsWith("Landroid/") && !rf.typeDesc.startsWith("["))) {
                        int mCnt = scanner.getMethods(rf.typeDesc).size();
                        if (mCnt >= 20 && mCnt <= 70) {
                            smallSubItems.add(rf.name);
                        }
                    }
                }
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        photoViewerDesc, bestSwitchIdx.name, bestSwitchIdx.paramDescs, photoViewerDesc)) {
                    if (smallSubItems.contains(rf.name)) {
                        galleryField = rf.name;
                        break;
                    }
                }
            }
            if (galleryField != null) {
                ctx.addField("PhotoViewer", "galleryButton", galleryField);
            }
        }
    }

    private static void resolveSecretMediaViewer(MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        String secretViewerDesc = DexScanner.javaToDesc(ClassNames.SECRET_MEDIA_VIEWER);
        DexScanner.MethodInfo bestClosePhoto = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(secretViewerDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                if (bestClosePhoto == null || m.getInsnsSize() > bestClosePhoto.getInsnsSize()) {
                    bestClosePhoto = m;
                }
            }
        }
        if (bestClosePhoto != null) {
            ctx.addMethod("SecretMediaViewer", "closePhoto", bestClosePhoto.name);
        }

        if (msgObjDesc != null) {
            DexScanner.MethodInfo openMediaMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(secretViewerDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                        && msgObjDesc.equals(m.paramDescs[0])) {
                    if (openMediaMethod == null || m.getInsnsSize() > openMediaMethod.getInsnsSize()) {
                        openMediaMethod = m;
                    }
                }
            }
            String resolvedOnClose = null;
            if (openMediaMethod != null) {
                ctx.addMethod("SecretMediaViewer", "openMedia", openMediaMethod.name);
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        secretViewerDesc, openMediaMethod.name, openMediaMethod.paramDescs, secretViewerDesc)) {
                    if ("Ljava/lang/Runnable;".equals(wf.typeDesc)) {
                        resolvedOnClose = wf.name;
                        ctx.addField("SecretMediaViewer", "onClose", wf.name);
                        break;
                    }
                }
            }
            if (resolvedOnClose == null && bestClosePhoto != null) {
                Map<String, Integer> readCounts = new LinkedHashMap<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        secretViewerDesc, bestClosePhoto.name, bestClosePhoto.paramDescs, secretViewerDesc)) {
                    if ("Ljava/lang/Runnable;".equals(rf.typeDesc)) {
                        readCounts.put(rf.name, readCounts.getOrDefault(rf.name, 0) + 1);
                    }
                }
                Map<String, Integer> writeCounts = new LinkedHashMap<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        secretViewerDesc, bestClosePhoto.name, bestClosePhoto.paramDescs, secretViewerDesc)) {
                    if ("Ljava/lang/Runnable;".equals(wf.typeDesc)) {
                        writeCounts.put(wf.name, writeCounts.getOrDefault(wf.name, 0) + 1);
                    }
                }
                for (Map.Entry<String, Integer> e : readCounts.entrySet()) {
                    if (e.getValue() >= 2 && Integer.valueOf(1).equals(writeCounts.get(e.getKey()))) {
                        resolvedOnClose = e.getKey();
                        break;
                    }
                }
                if (resolvedOnClose != null) {
                    ctx.addField("SecretMediaViewer", "onClose", resolvedOnClose);
                }
            }
        }
    }

    private static void resolveMessageObject(MappingContext ctx, DexScanner scanner, String msgObjDesc) {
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
        ctx.addField("MessageObject", "messageOwner",
                scanner.findSingleField(msgObjDesc, false, DexScanner.javaToDesc(ClassNames.MESSAGE)));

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
                if (m.readsFieldNamed("voice")) {
                    ctx.addMethod("MessageObject", "isVoice", m.name);
                } else if ("canForwardMessage".equals(m.name)) {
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
        CoreMediaMappingResolver.resolveMessageObjectAudio(ctx, scanner, msgObjDesc);
    }

    private static void resolveChatActivity(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc,
            String msgObjDesc,
            String baseFragmentDesc) {
        ctx.addClass(ClassNames.CHAT_ACTIVITY, chatActDesc);
        String chatCreateView = MappingContext.hasMethodNamed(scanner, chatActDesc, "createView")
                ? "createView"
                : scanner.findSingleMethod(chatActDesc, false, "Landroid/view/View;", "Landroid/content/Context;");
        ctx.addMethod("ChatActivity", "createView", chatCreateView);

        String chatSwipeBack = scanner.findSingleMethod(chatActDesc, false, "Z", "Landroid/view/MotionEvent;");
        if (chatSwipeBack == null) chatSwipeBack = ctx.methodMap.get("BaseFragment#isSwipeBackEnabled");
        if (chatSwipeBack != null) ctx.addMethod("ChatActivity", "isSwipeBackEnabled", chatSwipeBack);

        String scrollToMsg = CorePrivacyAndStorageMappingResolver.resolveScrollToMessageIdMethod(scanner, chatActDesc);
        if (scrollToMsg != null) {
            ctx.addMethod("ChatActivity", "scrollToMessageId", scrollToMsg);
        }

        String fillMenuName = null;
        String[] fillMenuParams = null;
        if (msgObjDesc != null) {
            String[][] fillMenuVariants = new String[][]{
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"},
                    {msgObjDesc, msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/lang/CharSequence;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Landroid/view/View;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/HashMap;"},
                    {msgObjDesc, "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;"}
            };
            for (String[] variant : fillMenuVariants) {
                fillMenuName = scanner.findSingleMethod(chatActDesc, false, "V", variant);
                if (fillMenuName != null) {
                    fillMenuParams = variant;
                    break;
                }
            }
            if (fillMenuName == null) {
                DexScanner.MethodInfo bestFillMenu = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length < 4
                            || !msgObjDesc.equals(m.paramDescs[0]) || m.getInsnsSize() <= 1000) {
                        continue;
                    }
                    int alCount = 0;
                    for (String p : m.paramDescs) {
                        if ("Ljava/util/ArrayList;".equals(p)) alCount++;
                    }
                    if (alCount >= 3 && (bestFillMenu == null || m.getInsnsSize() > bestFillMenu.getInsnsSize())) {
                        bestFillMenu = m;
                    }
                }
                if (bestFillMenu != null) {
                    fillMenuName = bestFillMenu.name;
                    fillMenuParams = bestFillMenu.paramDescs;
                }
            }
            ctx.addMethod("ChatActivity", "fillMessageMenu", fillMenuName);

            String getMsgTypeName = scanner.findMethodByString(chatActDesc, "attheme", false, "I", msgObjDesc);
            if (getMsgTypeName != null) {
                ctx.addMethod("ChatActivity", "getMessageType", getMsgTypeName);
            }
            boolean ttlObf = !MappingContext.hasFieldNamed(scanner, DexScanner.javaToDesc(ClassNames.MESSAGE), "ttl");
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                if (!m.isStatic && !"V".equals(m.returnDesc)) {
                    boolean nonStdRet = m.returnDesc.startsWith("L")
                            && !m.returnDesc.startsWith("Ljava/") && !m.returnDesc.startsWith("Landroid/");
                    if (m.paramDescs.length == 2 && msgObjDesc.equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                            && ((m.readsFieldNamed("ttl") && m.readsFieldNamed("destroyTime"))
                                || (ttlObf && m.containsConstInt(0x7FFFFFFF) && nonStdRet))) {
                        ctx.addMethod("ChatActivity", "sendSecretMessageRead", m.name);
                    } else if (m.paramDescs.length == 1 && msgObjDesc.equals(m.paramDescs[0])
                            && m.containsConstInt(0x7FFFFFFF)
                            && (m.readsFieldNamed("ttl") || (ttlObf && nonStdRet))) {
                        ctx.addMethod("ChatActivity", "sendSecretMediaDelete", m.name);
                    }
                }
            }
        }

        DexScanner.MethodInfo bestOpt = null;
        DexScanner.MethodInfo bestHasNoforwards = null;
        boolean exactHasNoforwards = MappingContext.hasZeroArgMethodNamed(
                scanner, chatActDesc, "hasSelectedNoforwardsMessage");
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                if (bestOpt == null || m.getInsnsSize() > bestOpt.getInsnsSize()) {
                    bestOpt = m;
                }
            } else if (!exactHasNoforwards && !m.isStatic && "Z".equals(m.returnDesc)
                    && m.paramDescs.length == 0 && m.readsFieldNamed("noforwards")) {
                if (bestHasNoforwards == null || m.getInsnsSize() < bestHasNoforwards.getInsnsSize()) {
                    bestHasNoforwards = m;
                }
            }
        }
        if (exactHasNoforwards) {
            ctx.addMethod("ChatActivity", "hasSelectedNoforwardsMessage", "hasSelectedNoforwardsMessage");
        } else if (bestHasNoforwards != null) {
            ctx.addMethod("ChatActivity", "hasSelectedNoforwardsMessage", bestHasNoforwards.name);
        }
        if (bestOpt != null && bestOpt.getInsnsSize() > 500) {
            ctx.addMethod("ChatActivity", "processSelectedOption", bestOpt.name);
        }

        if (msgObjDesc != null) {
            String probeMethod = fillMenuName != null ? fillMenuName : (bestOpt != null ? bestOpt.name : null);
            String[] probeParams = fillMenuName != null
                    ? fillMenuParams
                    : (bestOpt != null ? new String[]{"I"} : null);
            if (probeMethod != null && probeParams != null) {
                Map<String, Integer> moReads = new HashMap<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        chatActDesc, probeMethod, probeParams, chatActDesc)) {
                    if (msgObjDesc.equals(rf.typeDesc)) {
                        Integer c = moReads.get(rf.name);
                        moReads.put(rf.name, c == null ? 1 : c + 1);
                    }
                }
                String bestSelectedObj = null;
                int bestReads = 0;
                for (Map.Entry<String, Integer> e : moReads.entrySet()) {
                    if (e.getValue() > bestReads) {
                        bestReads = e.getValue();
                        bestSelectedObj = e.getKey();
                    }
                }
                if (bestSelectedObj != null) {
                    ctx.addField("ChatActivity", "selectedObject", bestSelectedObj);
                }
            }
        }

        UiMappingResolver.resolveChatPinnedMessageView(ctx, scanner, chatActDesc);
        UiMappingResolver.resolveChatForwardPanelTargets(ctx, scanner, chatActDesc);
        UiMappingResolver.resolveChatPullUpTargets(ctx, scanner, chatActDesc, baseFragmentDesc);
        CoreChatCellMappingResolver.resolveChatActivityFeedAdapter(ctx, scanner, chatActDesc);
        resolveChatActivityBottomOverlayTargets(ctx, scanner, chatActDesc);
        resolveChatActivityThemeDelegate(ctx, scanner, chatActDesc);
        resolveChatActivitySearchMethods(ctx, scanner, chatActDesc);
    }

    private static void resolveChatActivityBottomOverlayTargets(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc) {
        String updateBottomOverlay = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
            if (!m.isStatic && "updateBottomOverlay".equals(m.name)
                    && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                updateBottomOverlay = "updateBottomOverlay";
                break;
            }
        }
        if (updateBottomOverlay == null) {
            updateBottomOverlay = scanner.findMethodByString(
                    chatActDesc, "dialog_join_requested_time_", false, "V", "Z");
        }
        if (updateBottomOverlay == null) {
            updateBottomOverlay = scanner.findMethodByString(
                    chatActDesc, "_muted", false, "V", "Z");
        }
        if (updateBottomOverlay != null) {
            ctx.addMethod("ChatActivity", "updateBottomOverlay", updateBottomOverlay);
        }

        String literalBottomOverlay = null;
        String literalBottomOverlayChat = null;
        String literalBottomOverlayChatText = null;
        for (DexScanner.FieldInfo fi : scanner.getFields(chatActDesc)) {
            if (fi.isStatic) continue;
            if ("bottomOverlay".equals(fi.name)) literalBottomOverlay = "bottomOverlay";
            else if ("bottomOverlayChat".equals(fi.name)) literalBottomOverlayChat = "bottomOverlayChat";
            else if ("bottomOverlayChatText".equals(fi.name)) literalBottomOverlayChatText = "bottomOverlayChatText";
        }

        String resolvedOverlay = literalBottomOverlay != null ? literalBottomOverlay : literalBottomOverlayChat;
        String resolvedOverlayText = literalBottomOverlayChatText;

        if (resolvedOverlay == null || resolvedOverlayText == null) {
            for (DexScanner.FieldInfo fi : scanner.getFields(chatActDesc)) {
                if (fi.isStatic || fi.typeDesc == null || !fi.typeDesc.startsWith("L")) continue;
                if (fi.typeDesc.startsWith("Ljava/") || fi.typeDesc.startsWith("Landroid/")) continue;
                if (resolvedOverlay == null && hasMethodInSuperChain(scanner, fi.typeDesc, "setCenterMenuVisible")) {
                    resolvedOverlay = fi.name;
                }
                if (resolvedOverlayText == null && hasMethodInSuperChain(scanner, fi.typeDesc, "setTextInfo")) {
                    resolvedOverlayText = fi.name;
                }
                if (resolvedOverlay != null && resolvedOverlayText != null) break;
            }
        }

        if (resolvedOverlay != null) {
            ctx.addField("ChatActivity", "bottomOverlay", resolvedOverlay);
        }
        if (resolvedOverlayText != null) {
            ctx.addField("ChatActivity", "bottomOverlayChatText", resolvedOverlayText);
        }
    }

    private static boolean hasMethodInSuperChain(DexScanner scanner, String typeDesc, String methodName) {
        String cur = typeDesc;
        for (int hop = 0; cur != null && hop < 5; hop++) {
            if (cur.startsWith("Ljava/") || cur.startsWith("Landroid/")) break;
            for (DexScanner.MethodInfo m : scanner.getMethods(cur)) {
                if (!m.isStatic && methodName.equals(m.name)) {
                    return true;
                }
            }
            cur = scanner.getSuperClass(cur);
        }
        return false;
    }

    static void resolveChatActivitySearchMethods(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc) {
        String userDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$User");
        String chatDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Chat");

        String openUserM = MappingContext.hasMethodNamed(scanner, chatActDesc, "openSearchWithUser")
                ? "openSearchWithUser"
                : scanner.findSingleMethod(chatActDesc, false, "V", userDesc);
        ctx.addMethod("ChatActivity", "openSearchWithUser", openUserM);

        String openChatM = MappingContext.hasMethodNamed(scanner, chatActDesc, "openSearchWithChat")
                ? "openSearchWithChat"
                : scanner.findSingleMethod(chatActDesc, false, "V", chatDesc);
        ctx.addMethod("ChatActivity", "openSearchWithChat", openChatM);

        String openTextM = null;
        if (MappingContext.hasMethodNamed(scanner, chatActDesc, "openSearchWithText")) {
            openTextM = "openSearchWithText";
        } else {
            Set<String> userIzCallees = new HashSet<>();
            if (openUserM != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        chatActDesc, openUserM, new String[]{userDesc}, chatActDesc)) {
                    if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                            && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1])) {
                        userIzCallees.add(ref.name);
                    }
                }
            }
            String mdcDesc = ctx.resolvedDescOrRaw("org.telegram.messenger.MediaDataController");
            String bestFallback = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"Ljava/lang/String;".equals(m.paramDescs[0])) {
                    continue;
                }
                if (!m.usesString("")) continue;

                boolean callsMdc = false;
                boolean callsSharedIz = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        chatActDesc, m.name, m.paramDescs, null)) {
                    if ("getMediaDataController".equals(ref.name)
                            || (mdcDesc != null && mdcDesc.equals(ref.returnDesc) && ref.paramDescs.length == 0)) {
                        callsMdc = true;
                    } else if (chatActDesc.equals(ref.ownerDesc) && userIzCallees.contains(ref.name)
                            && "V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                            && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1])) {
                        callsSharedIz = true;
                    }
                }
                if (callsMdc && callsSharedIz) {
                    openTextM = m.name;
                    break;
                }
                if (bestFallback == null && (callsMdc || callsSharedIz)) {
                    bestFallback = m.name;
                }
            }
            if (openTextM == null) openTextM = bestFallback;
        }
        ctx.addMethod("ChatActivity", "openSearchWithText", openTextM);
    }

    static void resolveChatActivityThemeDelegate(
            MappingContext ctx,
            DexScanner scanner,
            String chatActDesc) {
        Map<String, List<String>> candidateFields = new LinkedHashMap<>();
        for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
            if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
            if (f.typeDesc.startsWith("Ljava/") || f.typeDesc.startsWith("Landroid/")
                    || f.typeDesc.startsWith("Lorg/telegram/tgnet/")) {
                continue;
            }
            candidateFields.computeIfAbsent(f.typeDesc, k -> new ArrayList<>()).add(f.name);
        }

        String tdDesc = null;
        String thisFld = null;
        String curWpFld = null;
        String wpFld = null;
        String getDrawableM = null;
        String setBgM = null;
        String loadWpM = null;
        String themeFldType = null;

        for (String cand : candidateFields.keySet()) {
            String fThis = scanner.findSingleField(cand, false, chatActDesc);
            String fCurWp = scanner.findSingleField(cand, false, "Landroid/graphics/drawable/Drawable;");
            String fWp = scanner.findSingleField(cand, false, "Lorg/telegram/tgnet/TLRPC$WallPaper;");
            if (fThis == null || fCurWp == null || fWp == null) continue;

            String mGet = MappingContext.hasZeroArgMethodNamed(scanner, cand, "getWallpaperDrawable")
                    ? "getWallpaperDrawable"
                    : scanner.findSingleMethod(cand, false, "Landroid/graphics/drawable/Drawable;");
            String mSet = scanner.findSingleMethod(cand, false, "V", "Landroid/graphics/drawable/Drawable;");
            if (mGet == null || mSet == null) continue;

            DexScanner.MethodInfo loadM = null;
            int loadCount = 0;
            for (DexScanner.MethodInfo m : scanner.getMethods(cand)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                        && "Lorg/telegram/tgnet/TLRPC$WallPaper;".equals(m.paramDescs[1])
                        && "Z".equals(m.paramDescs[2])) {
                    loadM = m;
                    loadCount++;
                }
            }
            if (loadCount != 1 || loadM == null) continue;

            tdDesc = cand;
            thisFld = fThis;
            curWpFld = fCurWp;
            wpFld = fWp;
            getDrawableM = mGet;
            setBgM = mSet;
            loadWpM = loadM.name;
            themeFldType = loadM.paramDescs[0];
            break;
        }

        if (tdDesc == null) return;

        ctx.addClass(ClassNames.CHAT_ACTIVITY_THEME_DELEGATE, tdDesc);
        ctx.addField("ChatActivity$ThemeDelegate", "this$0", thisFld);
        ctx.addField("ChatActivity$ThemeDelegate", "currentWallpaper", curWpFld);
        ctx.addField("ChatActivity$ThemeDelegate", "wallpaper", wpFld);
        ctx.addMethod("ChatActivity$ThemeDelegate", "getWallpaperDrawable", getDrawableM);
        ctx.addMethod("ChatActivity$ThemeDelegate", "setBackgroundDrawable", setBgM);
        ctx.addMethod("ChatActivity$ThemeDelegate", "loadWallpaper", loadWpM);

        if (themeFldType != null && themeFldType.startsWith("L")) {
            String curThemeFld = scanner.findSingleField(tdDesc, false, themeFldType);
            if (curThemeFld != null) {
                ctx.addField("ChatActivity$ThemeDelegate", "currentTheme", curThemeFld);
            }
        }

        String themeDesc = DexScanner.javaToDesc(ClassNames.THEME);
        String cachedWpM = ctx.methodMap.get("Theme#getCachedWallpaper");
        String reloadM = null;
        if (MappingContext.hasZeroArgMethodNamed(scanner, tdDesc, "reloadWallpaper")) {
            reloadM = "reloadWallpaper";
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(tdDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                boolean callsSetBg = false;
                boolean callsCachedWp = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(tdDesc, m.name, m.paramDescs, null)) {
                    if (tdDesc.equals(ref.ownerDesc) && setBgM.equals(ref.name)
                            && ref.paramDescs.length == 1
                            && "Landroid/graphics/drawable/Drawable;".equals(ref.paramDescs[0])) {
                        callsSetBg = true;
                    } else if (themeDesc.equals(ref.ownerDesc)
                            && ((cachedWpM != null && cachedWpM.equals(ref.name))
                                    || ("Landroid/graphics/drawable/Drawable;".equals(ref.returnDesc)
                                            && ref.paramDescs.length == 0))) {
                        callsCachedWp = true;
                    }
                }
                if (callsSetBg && callsCachedWp) {
                    reloadM = m.name;
                    break;
                }
            }
        }
        if (reloadM != null) {
            ctx.addMethod("ChatActivity$ThemeDelegate", "reloadWallpaper", reloadM);
        }

        List<String> caFields = candidateFields.get(tdDesc);
        if (caFields != null && !caFields.isEmpty()) {
            String chosenField = null;
            if (caFields.contains("themeDelegate")) {
                chosenField = "themeDelegate";
            } else if (caFields.size() == 1) {
                chosenField = caFields.get(0);
            } else {
                Set<String> readInSetBg = new HashSet<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        tdDesc, setBgM, new String[]{"Landroid/graphics/drawable/Drawable;"}, chatActDesc)) {
                    readInSetBg.add(rf.name);
                }
                for (String fName : caFields) {
                    if (!readInSetBg.contains(fName)) {
                        chosenField = fName;
                        break;
                    }
                }
            }
            if (chosenField != null) {
                ctx.addField("ChatActivity", "themeDelegate", chosenField);
            }
        }
    }

    private static void resolvePhotoViewerProvider(
            MappingContext ctx, DexScanner scanner, String pvProviderDesc, String msgObjDesc) {
        ctx.addClass(ClassNames.PHOTO_VIEWER_PROVIDER, pvProviderDesc);
        if (msgObjDesc == null) return;
        for (DexScanner.MethodInfo m : scanner.getMethods(pvProviderDesc)) {
            if (!m.isStatic && m.paramDescs.length == 5 && msgObjDesc.equals(m.paramDescs[0])
                    && "I".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3]) && "Z".equals(m.paramDescs[4])) {
                ctx.addMethod("PhotoViewer$PhotoViewerProvider", "getPlaceForPhoto", m.name);
                String placeDesc = m.returnDesc;
                if (placeDesc != null && placeDesc.startsWith("L")) {
                    ctx.addClass("org.telegram.ui.PhotoViewer$PlaceProviderObject", placeDesc);
                    String imgRecvField = scanner.findSingleField(placeDesc, false, "Lorg/telegram/messenger/ImageReceiver;");
                    if (imgRecvField != null) {
                        ctx.addField("PhotoViewer$PlaceProviderObject", "imageReceiver", imgRecvField);
                    }
                }
                break;
            }
        }
    }
}
