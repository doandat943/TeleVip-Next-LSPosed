package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Resolves {@code PhotoViewer} and {@code SecretMediaViewer} mappings and discovers {@code MessageObject}/{@code ChatActivity}.
 */
public final class PhotoViewerResolver {

    private PhotoViewerResolver() {}

    public static final class PhotoViewerTargets {
        public final String photoViewerDesc;
        public final String msgObjDesc;
        public final String chatActDesc;

        public PhotoViewerTargets(String photoViewerDesc, String msgObjDesc, String chatActDesc) {
            this.photoViewerDesc = photoViewerDesc;
            this.msgObjDesc = msgObjDesc;
            this.chatActDesc = chatActDesc;
        }
    }

    public static PhotoViewerTargets resolvePhotoViewer(MappingContext ctx, DexScanner scanner, String baseFragmentDesc) {
        String photoViewerDesc = DexScanner.javaToDesc(ClassNames.PHOTO_VIEWER);
        String msgObjDesc = null;
        String chatActDesc = null;
        String pvProviderDesc = null;

        String chatOpenPhoto = null;
        for (int pass = 0; pass < 2 && msgObjDesc == null; pass++) {
            for (DexScanner.MethodInfo m : scanner.getMethods(photoViewerDesc)) {
                boolean validReturn = "Z".equals(m.returnDesc) || "V".equals(m.returnDesc);
                if (!m.isStatic && validReturn && m.paramDescs.length == 6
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
                    if (msgObjDesc == null || "Z".equals(m.returnDesc)) {
                        msgObjDesc = m.paramDescs[0];
                        chatActDesc = m.paramDescs[1];
                        pvProviderDesc = m.paramDescs[5];
                        chatOpenPhoto = m.name;
                    }
                    if ("Z".equals(m.returnDesc)) {
                        break;
                    }
                }
            }
        }

        resolvePhotoViewerMethods(ctx, scanner, photoViewerDesc, msgObjDesc, pvProviderDesc, chatOpenPhoto);
        resolveSecretMediaViewer(ctx, scanner, msgObjDesc);

        return new PhotoViewerTargets(photoViewerDesc, msgObjDesc, chatActDesc);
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

}
