package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolves {@code NotificationCenter}, {@code AndroidUtilities} (fonts/dp/runOnUIThread), and {@code FileLoadOperation}.
 */
public final class CoreUtilitiesResolver {

    private CoreUtilitiesResolver() {}

    public static void resolveCoreUtilities(MappingContext ctx, DexScanner scanner) {
        resolveCoreUtilities(ctx, scanner, null);
    }

    public static void resolveCoreUtilities(MappingContext ctx, DexScanner scanner, String[] deleteParamDescs) {
        String notifCenterDesc = findNotificationCenter(scanner);
        if (notifCenterDesc != null) {
            ctx.addClass(ClassNames.NOTIFICATION_CENTER, notifCenterDesc);
            String notifGetInst = scanner.findSingleMethod(notifCenterDesc, true, notifCenterDesc, "I");
            if (notifGetInst != null) {
                ctx.addMethod("NotificationCenter", "getInstance", notifGetInst);
            }
            String notifGlobalInst = scanner.findSingleMethod(notifCenterDesc, true, notifCenterDesc);
            if (notifGlobalInst != null) {
                ctx.addMethod("NotificationCenter", "getGlobalInstance", notifGlobalInst);
            }
            String bestPost = null;
            int bestPostSize = -1;
            for (DexScanner.MethodInfo m : scanner.getMethods(notifCenterDesc)) {
                boolean isPostSig = !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && (("I".equals(m.paramDescs[0]) && "[Ljava/lang/Object;".equals(m.paramDescs[1]))
                            || ("[Ljava/lang/Object;".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])));
                if (isPostSig) {
                    if ("postNotificationName".equals(m.name)) {
                        bestPost = m.name;
                        break;
                    }
                    int sz = m.getInsnsSize();
                    if (sz > bestPostSize) {
                        bestPostSize = sz;
                        bestPost = m.name;
                    }
                }
            }
            if (bestPost != null) {
                ctx.addMethod("NotificationCenter", "postNotificationName", bestPost);
            }
            if (MappingContext.hasFieldNamed(scanner, notifCenterDesc, "messagesDeleted")) {
                ctx.addField("NotificationCenter", "messagesDeleted", "messagesDeleted");
            } else {
                String mcDesc = ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER) != null
                        ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER))
                        : null;
                String delMeth = ctx.methodMap.get("MessagesController#deleteMessages");
                if (mcDesc != null && delMeth != null) {
                    String lastNotifInt = null;
                    for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(mcDesc, delMeth, deleteParamDescs, notifCenterDesc)) {
                        if ("I".equals(rf.typeDesc)) {
                            lastNotifInt = rf.name;
                        }
                    }
                    if (lastNotifInt != null) {
                        ctx.addField("NotificationCenter", "messagesDeleted", lastNotifInt);
                    }
                }
            }
            if (MappingContext.hasFieldNamed(scanner, notifCenterDesc, "tlSchemeParseException")) {
                ctx.addField("NotificationCenter", "tlSchemeParseException", "tlSchemeParseException");
            } else {
                String tlErrField = scanner.findReadStaticFieldBeforeString(
                        DexScanner.javaToDesc(ClassNames.LAUNCH_ACTIVITY),
                        "didReceivedNotification",
                        new String[]{"I", "I", "[Ljava/lang/Object;"},
                        notifCenterDesc, "I", "TL Error");
                if (tlErrField == null) {
                    // Fallback (e.g. Plus Messenger): TLParseException#lambda$doThrowOrLog$0 reads tlSchemeParseException
                    String tlParseExDesc = "Lorg/telegram/tgnet/TLParseException;";
                    Set<String> exReads = new LinkedHashSet<>();
                    for (DexScanner.MethodInfo em : scanner.getMethods(tlParseExDesc)) {
                        if (em.codeOff == 0) continue;
                        for (DexScanner.FieldInfo sf : scanner.getReadStaticFieldsInMethod(
                                tlParseExDesc, em.name, em.paramDescs, notifCenterDesc)) {
                            if ("I".equals(sf.typeDesc)) {
                                exReads.add(sf.name);
                            }
                        }
                    }
                    if (exReads.size() == 1) {
                        tlErrField = exReads.iterator().next();
                    }
                }
                if (tlErrField != null) {
                    ctx.addField("NotificationCenter", "tlSchemeParseException", tlErrField);
                }
            }
            if (MappingContext.hasFieldNamed(scanner, notifCenterDesc, "dialogsNeedReload")) {
                ctx.addField("NotificationCenter", "dialogsNeedReload", "dialogsNeedReload");
            } else {
                String mcDesc = ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER) != null
                        ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.MESSAGES_CONTROLLER))
                        : null;
                String pinDialogMeth = ctx.methodMap.get("MessagesController#pinDialog");
                if (mcDesc != null && pinDialogMeth != null) {
                    String[] pinParams = new String[]{
                            "J", "Z", ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer"), "J"
                    };
                    List<DexScanner.FieldInfo> pinReads = scanner.getReadStaticFieldsInMethod(
                            mcDesc, pinDialogMeth, pinParams, notifCenterDesc);
                    if (pinReads.isEmpty()) {
                        pinReads = scanner.getReadStaticFieldsInMethod(
                                mcDesc, pinDialogMeth, null, notifCenterDesc);
                    }
                    for (DexScanner.FieldInfo sf : pinReads) {
                        if ("I".equals(sf.typeDesc)) {
                            ctx.addField("NotificationCenter", "dialogsNeedReload", sf.name);
                            break;
                        }
                    }
                }
            }
            if (MappingContext.hasFieldNamed(scanner, notifCenterDesc, "proxySettingsChanged")) {
                ctx.addField("NotificationCenter", "proxySettingsChanged", "proxySettingsChanged");
            } else {
                String plaDesc = ctx.resolvedDescOrRaw(ClassNames.PROXY_LIST_ACTIVITY);
                String piDesc = ctx.resolvedDescOrRaw(ClassNames.PROXY_INFO);
                String uniqueProxyNotif = null;
                boolean multiProxyNotif = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(plaDesc)) {
                    if (m.codeOff == 0) continue;
                    boolean takesProxyInfo = false;
                    for (String pd : m.paramDescs) {
                        if (pd.equals(piDesc)) {
                            takesProxyInfo = true;
                            break;
                        }
                    }
                    if (takesProxyInfo) continue;
                    boolean callsPost = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            plaDesc, m.name, m.paramDescs, notifCenterDesc)) {
                        if (ref.name.equals(bestPost) || "postNotificationName".equals(ref.name)) {
                            callsPost = true;
                            break;
                        }
                    }
                    if (!callsPost) continue;
                    for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                            plaDesc, m.name, m.paramDescs, notifCenterDesc)) {
                        if (!"I".equals(rf.typeDesc)) continue;
                        if (uniqueProxyNotif == null) {
                            uniqueProxyNotif = rf.name;
                        } else if (!uniqueProxyNotif.equals(rf.name)) {
                            multiProxyNotif = true;
                        }
                    }
                }
                if (!multiProxyNotif && uniqueProxyNotif != null) {
                    ctx.addField("NotificationCenter", "proxySettingsChanged", uniqueProxyNotif);
                }
            }
        }

        String androidUtilsDesc = findAndroidUtilities(scanner);
        if (androidUtilsDesc != null) {
            ctx.addClass(ClassNames.ANDROID_UTILITIES, androidUtilsDesc);
            String addToClipboard = scanner.findMethodByString(
                    androidUtilsDesc, "clipboard", true, "Z", "Ljava/lang/CharSequence;");
            if (addToClipboard != null) {
                ctx.addMethod("AndroidUtilities", "addToClipboard", addToClipboard);
            }
            if (MappingContext.hasMethodNamed(scanner, androidUtilsDesc, "translitSafe")) {
                ctx.addMethod("AndroidUtilities", "translitSafe", "translitSafe");
            }
            resolveAndroidUtilitiesFontTargets(ctx, scanner, androidUtilsDesc);
        }

        resolveEmojiReplaceTargets(ctx, scanner);
        resolveUserObjectTargets(ctx, scanner);
        resolveStaticLayoutExTargets(ctx, scanner);

        // FileLoadOperation (exact field names first to avoid ExteraGram write-order swap!)
        String fileLoadOpDesc = findFileLoadOperation(scanner);
        if (fileLoadOpDesc != null) {
            resolveFileLoadOperation(ctx, scanner, fileLoadOpDesc);
        }
    }

    private static void resolveEmojiReplaceTargets(MappingContext ctx, DexScanner scanner) {
        final String[] bestCls = new String[1];
        final String[] bestMethod = new String[1];
        final int[] bestInsns = new int[]{-1};
        scanner.findClassByPredicate(null, (cls, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic && "Ljava/lang/CharSequence;".equals(m.returnDesc)
                        && m.paramDescs.length >= 3
                        && "Ljava/lang/CharSequence;".equals(m.paramDescs[0])
                        && "Landroid/graphics/Paint$FontMetricsInt;".equals(m.paramDescs[1])
                        && "Z".equals(m.paramDescs[2])) {
                    int insns = m.getInsnsSize();
                    if (insns > bestInsns[0]) {
                        bestInsns[0] = insns;
                        bestCls[0] = cls;
                        bestMethod[0] = m.name;
                    }
                }
            }
            return false;
        });
        if (bestCls[0] != null && bestMethod[0] != null && bestInsns[0] > 50) {
            ctx.addClass(ClassNames.EMOJI, bestCls[0]);
            ctx.addMethod("Emoji", "replaceEmojiCore", bestMethod[0]);
        }
    }

    private static void resolveUserObjectTargets(MappingContext ctx, DexScanner scanner) {
        String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        if (!MappingContext.hasClass(scanner, userDesc)) return;

        final String[] foundCls = new String[1];
        final String[] foundFirstName = new String[1];
        scanner.findClassByPredicate(null, (cls, fields, methods) -> {
            boolean hasUserStr = false;
            boolean hasDeletedMarker = false;
            String candidateFirstName = null;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic || !"Ljava/lang/String;".equals(m.returnDesc)) continue;
                if (m.paramDescs.length < 1 || !userDesc.equals(m.paramDescs[0])) continue;
                hasUserStr = true;
                boolean usesDeleted = m.usesString("DELETED") || m.usesString("HiddenName") || m.usesString("DeletedAccount");
                if (usesDeleted) {
                    hasDeletedMarker = true;
                }
                if (m.paramDescs.length == 2 && "Z".equals(m.paramDescs[1])
                        && ("getFirstName".equals(m.name) || m.usesString("DELETED") || m.usesString("HiddenName"))) {
                    candidateFirstName = m.name;
                }
            }
            if (hasUserStr && hasDeletedMarker && candidateFirstName != null) {
                foundCls[0] = cls;
                foundFirstName[0] = candidateFirstName;
                return true;
            }
            return false;
        });
        if (foundCls[0] != null && foundFirstName[0] != null) {
            ctx.addClass(ClassNames.USER_OBJECT, foundCls[0]);
            ctx.addMethod("UserObject", "getFirstName", foundFirstName[0]);
        }
    }

    private static void resolveStaticLayoutExTargets(MappingContext ctx, DexScanner scanner) {
        String msgObjDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        final String[] foundCls = new String[1];
        final String[] primaryMethod = new String[1];
        final int[] primaryInsns = new int[]{-1};
        scanner.findClassByPredicate(null, (cls, fields, methods) -> {
            if (cls.equals(msgObjDesc)) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic || !"Landroid/text/StaticLayout;".equals(m.returnDesc)) continue;
                if (m.paramDescs.length < 4
                        || !"Ljava/lang/CharSequence;".equals(m.paramDescs[0])
                        || !"Landroid/text/TextPaint;".equals(m.paramDescs[1])) {
                    continue;
                }
                int insns = m.getInsnsSize();
                if (insns < 200) continue;
                boolean usesMarker = m.usesString("\u2026") || m.usesString("StaticLayoutEx");
                if (!usesMarker) {
                    for (DexScanner.MethodRef r : scanner.getCalledMethodsInMethod(
                            cls, m.name, m.paramDescs, "Landroid/text/StaticLayout$Builder;")) {
                        usesMarker = true;
                        break;
                    }
                }
                if (usesMarker && insns > primaryInsns[0]) {
                    primaryInsns[0] = insns;
                    foundCls[0] = cls;
                    primaryMethod[0] = m.name;
                }
            }
            return false;
        });
        if (foundCls[0] == null || primaryMethod[0] == null) return;

        ctx.addClass(ClassNames.STATIC_LAYOUT_EX, foundCls[0]);
        ctx.addMethod("StaticLayoutEx", "createStaticLayout", primaryMethod[0]);

        String secondaryMethod = null;
        int secondaryInsns = -1;
        for (DexScanner.MethodInfo m : scanner.getMethods(foundCls[0])) {
            if (!m.isStatic || !"Landroid/text/StaticLayout;".equals(m.returnDesc)) continue;
            if (m.paramDescs.length < 4
                    || !"Ljava/lang/CharSequence;".equals(m.paramDescs[0])
                    || !"Landroid/text/TextPaint;".equals(m.paramDescs[1])) {
                continue;
            }
            if (m.name.equals(primaryMethod[0])) continue;
            int insns = m.getInsnsSize();
            if (insns >= 40 && insns > secondaryInsns) {
                secondaryInsns = insns;
                secondaryMethod = m.name;
            }
        }
        if (secondaryMethod != null) {
            ctx.addMethod("StaticLayoutEx", "createStaticLayout2", secondaryMethod);
        }
    }

    private static void resolveFileLoadOperation(
            MappingContext ctx, DexScanner scanner, String fileLoadOpDesc) {
        ctx.addClass(ClassNames.FILE_LOAD_OPERATION, fileLoadOpDesc);
        boolean hasExactChunk = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "downloadChunkSizeBig");
        boolean hasExactMaxReq = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "maxDownloadRequests");
        boolean hasExactMaxReqBig = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "maxDownloadRequestsBig");
        boolean hasExactMaxCdn = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "maxCdnParts");
        boolean hasExactUseBudget = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "useDownloadByteBudget");
        boolean hasExactConnCount = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "downloadConnectionsCount");
        boolean hasExactCurMaxReq = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "currentMaxDownloadRequests");
        boolean hasExactCurChunk = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "currentDownloadChunkSize");
        boolean hasExactIsStory = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "isStory");
        boolean hasExactForceSmall = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "forceSmallChunk");

        if (hasExactChunk) ctx.addField("FileLoadOperation", "downloadChunkSizeBig", "downloadChunkSizeBig");
        if (hasExactMaxReq) ctx.addField("FileLoadOperation", "maxDownloadRequests", "maxDownloadRequests");
        if (hasExactMaxReqBig) ctx.addField("FileLoadOperation", "maxDownloadRequestsBig", "maxDownloadRequestsBig");
        if (hasExactMaxCdn) ctx.addField("FileLoadOperation", "maxCdnParts", "maxCdnParts");
        if (hasExactUseBudget) ctx.addField("FileLoadOperation", "useDownloadByteBudget", "useDownloadByteBudget");
        if (hasExactConnCount) ctx.addField("FileLoadOperation", "downloadConnectionsCount", "downloadConnectionsCount");
        if (hasExactCurMaxReq) ctx.addField("FileLoadOperation", "currentMaxDownloadRequests", "currentMaxDownloadRequests");
        if (hasExactCurChunk) ctx.addField("FileLoadOperation", "currentDownloadChunkSize", "currentDownloadChunkSize");
        if (hasExactIsStory) ctx.addField("FileLoadOperation", "isStory", "isStory");
        if (hasExactForceSmall) ctx.addField("FileLoadOperation", "forceSmallChunk", "forceSmallChunk");

        List<DexScanner.MethodInfo> methods = scanner.getMethods(fileLoadOpDesc);
        List<DexScanner.FieldInfo> declared = scanner.getFields(fileLoadOpDesc);

        DexScanner.MethodInfo paramsMethod = null;
        List<String> paramsFields = new ArrayList<>();
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                    && m.getInsnsSize() > 15 && m.getInsnsSize() < 200) {
                List<DexScanner.FieldInfo> writes = scanner.getWrittenFieldsInMethod(
                        fileLoadOpDesc, m.name, new String[0], fileLoadOpDesc);
                int intWrites = 0;
                List<String> uniqInts = new ArrayList<>();
                for (DexScanner.FieldInfo wf : writes) {
                    if (isNumericIntLike(wf.typeDesc)) {
                        intWrites++;
                        if (!uniqInts.contains(wf.name)) {
                            uniqInts.add(wf.name);
                        }
                    }
                }
                if (intWrites >= 4 && uniqInts.size() >= 4) {
                    paramsMethod = m;
                    ctx.addMethod("FileLoadOperation", "updateParams", m.name);
                    if (!hasExactChunk) ctx.addField("FileLoadOperation", "downloadChunkSizeBig", uniqInts.get(0));
                    if (!hasExactMaxReq) ctx.addField("FileLoadOperation", "maxDownloadRequests", uniqInts.get(1));
                    if (!hasExactMaxReqBig) ctx.addField("FileLoadOperation", "maxDownloadRequestsBig", uniqInts.get(2));
                    if (!hasExactMaxCdn) ctx.addField("FileLoadOperation", "maxCdnParts", uniqInts.get(3));
                    paramsFields.addAll(uniqInts.subList(0, 4));
                    break;
                }
            }
        }
        if (paramsMethod == null) {
            // Telegram 13.5.0+ inlines maxCdnParts, leaving 3 numeric field writes in updateParams().
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                        && m.getInsnsSize() > 15 && m.getInsnsSize() < 200
                        && (m.containsConstInt(524288) || m.containsConstInt(131072))) {
                    List<String> uniqInts = new ArrayList<>();
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            fileLoadOpDesc, m.name, new String[0], fileLoadOpDesc)) {
                        if (isNumericIntLike(wf.typeDesc) && !uniqInts.contains(wf.name)) {
                            uniqInts.add(wf.name);
                        }
                    }
                    if (uniqInts.size() == 3) {
                        paramsMethod = m;
                        ctx.addMethod("FileLoadOperation", "updateParams", m.name);
                        if (!hasExactChunk) ctx.addField("FileLoadOperation", "downloadChunkSizeBig", uniqInts.get(0));
                        if (!hasExactMaxReq) ctx.addField("FileLoadOperation", "maxDownloadRequests", uniqInts.get(1));
                        if (!hasExactMaxReqBig) ctx.addField("FileLoadOperation", "maxDownloadRequestsBig", uniqInts.get(2));
                        paramsFields.addAll(uniqInts);
                        break;
                    }
                }
            }
        }

        // Resolve updateDownloadByteBudget() and its budget/connection/chunk fields
        DexScanner.MethodInfo budgetMethod = null;
        String resolvedUseBudget = hasExactUseBudget ? "useDownloadByteBudget" : null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if (paramsMethod != null && m.name.equals(paramsMethod.name)) continue;
            boolean exactName = "updateDownloadByteBudget".equals(m.name);
            if (!exactName && (m.getInsnsSize() < 5 || m.getInsnsSize() > 200)) continue;

            List<DexScanner.FieldInfo> writes = scanner.getWrittenFieldsInMethod(
                    fileLoadOpDesc, m.name, new String[0], fileLoadOpDesc);
            List<String> numeric = new ArrayList<>();
            List<String> bools = new ArrayList<>();
            boolean overlapsParams = false;
            for (DexScanner.FieldInfo wf : writes) {
                if ("Z".equals(wf.typeDesc)) {
                    if (!bools.contains(wf.name)) bools.add(wf.name);
                } else if (isNumericIntLike(wf.typeDesc)) {
                    if (paramsFields.contains(wf.name)) {
                        overlapsParams = true;
                        break;
                    }
                    if (!numeric.contains(wf.name)) numeric.add(wf.name);
                }
            }
            if (!exactName) {
                if (overlapsParams || bools.size() != 1 || numeric.size() != 2) continue;
                if (!m.containsConstInt(2) && !m.containsConstInt(8)) continue;
            }
            budgetMethod = m;
            ctx.addMethod("FileLoadOperation", "updateDownloadByteBudget", m.name);
            if (!hasExactUseBudget && bools.size() == 1) {
                resolvedUseBudget = bools.get(0);
                ctx.addField("FileLoadOperation", "useDownloadByteBudget", resolvedUseBudget);
            }
            if ((!hasExactConnCount || !hasExactCurMaxReq) && numeric.size() == 2) {
                String a = numeric.get(0);
                String b = numeric.get(1);
                String typeA = null;
                String typeB = null;
                int indexA = -1;
                int indexB = -1;
                for (int i = 0; i < declared.size(); i++) {
                    DexScanner.FieldInfo f = declared.get(i);
                    if (f.name.equals(a)) {
                        typeA = f.typeDesc;
                        indexA = i;
                    } else if (f.name.equals(b)) {
                        typeB = f.typeDesc;
                        indexB = i;
                    }
                }
                boolean byteA = "B".equals(typeA) || "S".equals(typeA);
                boolean byteB = "B".equals(typeB) || "S".equals(typeB);
                String connections = null;
                String currentMax = null;
                if (byteA != byteB) {
                    connections = byteA ? a : b;
                    currentMax = byteA ? b : a;
                } else if (indexA >= 0 && indexB >= 0) {
                    connections = indexA < indexB ? a : b;
                    currentMax = indexA < indexB ? b : a;
                }
                if (connections != null && currentMax != null) {
                    if (!hasExactConnCount) ctx.addField("FileLoadOperation", "downloadConnectionsCount", connections);
                    if (!hasExactCurMaxReq) ctx.addField("FileLoadOperation", "currentMaxDownloadRequests", currentMax);
                }
            }
            break;
        }

        // currentDownloadChunkSize: unique instance int read in updateDownloadByteBudget() but not in updateParams()
        if (!hasExactCurChunk && budgetMethod != null && paramsMethod != null) {
            List<DexScanner.FieldInfo> budgetWrites = scanner.getWrittenFieldsInMethod(
                    fileLoadOpDesc, budgetMethod.name, new String[0], fileLoadOpDesc);
            List<String> candidates = new ArrayList<>();
            for (DexScanner.FieldInfo f : declared) {
                if (f.isStatic || !"I".equals(f.typeDesc)) continue;
                if (paramsFields.contains(f.name)) continue;
                boolean writtenInBudget = false;
                for (DexScanner.FieldInfo bw : budgetWrites) {
                    if (f.name.equals(bw.name)) {
                        writtenInBudget = true;
                        break;
                    }
                }
                if (writtenInBudget) continue;
                if (budgetMethod.readsFieldNamed(f.name) && !paramsMethod.readsFieldNamed(f.name)) {
                    candidates.add(f.name);
                }
            }
            if (candidates.size() == 1) {
                ctx.addField("FileLoadOperation", "currentDownloadChunkSize", candidates.get(0));
            }
        }

        // isStory (written in <init>) & forceSmallChunk (written only outside <init>): the two non-budget booleans read in updateParams()
        if ((!hasExactIsStory || !hasExactForceSmall) && paramsMethod != null) {
            List<String> paramBools = new ArrayList<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    fileLoadOpDesc, paramsMethod.name, paramsMethod.paramDescs, fileLoadOpDesc)) {
                if (!"Z".equals(rf.typeDesc)) continue;
                if (rf.name.equals(resolvedUseBudget)) continue;
                if (!paramBools.contains(rf.name)) {
                    paramBools.add(rf.name);
                }
            }
            if (paramBools.size() == 2) {
                List<String> ctorWritten = new ArrayList<>();
                for (DexScanner.MethodInfo m : methods) {
                    if (!"<init>".equals(m.name)) continue;
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            fileLoadOpDesc, m.name, m.paramDescs, fileLoadOpDesc)) {
                        if (paramBools.contains(wf.name) && !ctorWritten.contains(wf.name)) {
                            ctorWritten.add(wf.name);
                        }
                    }
                }
                if (ctorWritten.size() == 1) {
                    String storyField = ctorWritten.get(0);
                    String forceSmallField = paramBools.get(0).equals(storyField)
                            ? paramBools.get(1) : paramBools.get(0);
                    if (!hasExactIsStory) ctx.addField("FileLoadOperation", "isStory", storyField);
                    if (!hasExactForceSmall) ctx.addField("FileLoadOperation", "forceSmallChunk", forceSmallField);
                }
            }
        }

        resolveFileLoadOperationPause(ctx, scanner, fileLoadOpDesc, methods, paramsMethod, budgetMethod);
        resolveFileLoaderPriorityQueue(ctx, scanner, fileLoadOpDesc);
    }

    private static void resolveFileLoadOperationPause(
            MappingContext ctx,
            DexScanner scanner,
            String fileLoadOpDesc,
            List<DexScanner.MethodInfo> methods,
            DexScanner.MethodInfo paramsMethod,
            DexScanner.MethodInfo budgetMethod) {
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0 && "pause".equals(m.name)) {
                ctx.addMethod("FileLoadOperation", "pause", "pause");
                return;
            }
        }
        String utilitiesDesc = ctx.resolvedDescOrRaw(ClassNames.UTILITIES);
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if (paramsMethod != null && m.name.equals(paramsMethod.name)) continue;
            if (budgetMethod != null && m.name.equals(budgetMethod.name)) continue;
            int insns = m.getInsnsSize();
            if (insns < 10 || insns > 80) continue;
            if (scanner.getReadStaticFieldsInMethod(fileLoadOpDesc, m.name, m.paramDescs, utilitiesDesc).isEmpty()) {
                continue;
            }
            boolean writesBool = false;
            boolean writesLong = false;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    fileLoadOpDesc, m.name, m.paramDescs, fileLoadOpDesc)) {
                if ("Z".equals(wf.typeDesc)) writesBool = true;
                else if ("J".equals(wf.typeDesc)) writesLong = true;
            }
            if (writesBool && writesLong) {
                ctx.addMethod("FileLoadOperation", "pause", m.name);
                return;
            }
        }
    }

    private static void resolveFileLoaderPriorityQueue(
            MappingContext ctx, DexScanner scanner, String fileLoadOpDesc) {
        String queueDesc = null;
        String rawQueueDesc = DexScanner.javaToDesc(ClassNames.FILE_LOADER_PRIORITY_QUEUE);
        if (!scanner.getMethods(rawQueueDesc).isEmpty()) {
            queueDesc = rawQueueDesc;
        } else {
            String fileLoaderDesc = ctx.resolvedDescOrRaw(ClassNames.FILE_LOADER);
            if (fileLoaderDesc != null) {
                for (DexScanner.FieldInfo f : scanner.getFields(fileLoaderDesc)) {
                    if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("[L")) continue;
                    if (f.typeDesc.startsWith("[Ljava/") || f.typeDesc.startsWith("[Landroid/")) continue;
                    String compDesc = f.typeDesc.substring(1);
                    if (hasFileLoadOpVoidMethod(scanner, compDesc, fileLoadOpDesc)) {
                        queueDesc = compDesc;
                        break;
                    }
                }
            }
        }
        if (queueDesc == null) return;
        ctx.addClass(ClassNames.FILE_LOADER_PRIORITY_QUEUE, queueDesc);

        String allOpsField = MappingContext.hasFieldNamed(scanner, queueDesc, "allOperations")
                ? "allOperations" : null;
        if (allOpsField == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(queueDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !fileLoadOpDesc.equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        queueDesc, m.name, m.paramDescs, queueDesc)) {
                    if ("Ljava/util/ArrayList;".equals(rf.typeDesc)
                            || "Ljava/util/List;".equals(rf.typeDesc)
                            || "Ljava/lang/Object;".equals(rf.typeDesc)) {
                        allOpsField = rf.name;
                        break;
                    }
                }
                if (allOpsField != null) break;
            }
        }
        if (allOpsField != null) {
            ctx.addField("FileLoaderPriorityQueue", "allOperations", allOpsField);
        }

        String directCheck = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(queueDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("checkLoadingOperationInternal".equals(m.name)) {
                directCheck = m.name;
                break;
            }
            if (directCheck == null && !scanner.getCalledMethodsInMethod(
                    queueDesc, m.name, m.paramDescs, fileLoadOpDesc).isEmpty()) {
                directCheck = m.name;
            }
        }
        if (directCheck != null) {
            ctx.addMethod("FileLoaderPriorityQueue", "checkLoadingOperationInternal", directCheck);
            maybeResolvePauseFromMethodCalls(ctx, scanner, queueDesc, directCheck, new String[0], fileLoadOpDesc);
            return;
        }

        // R8 may inline checkLoadingOperationInternal() directly into checkOperationsRunnable.run().
        DexScanner.MethodInfo checkOpsMethod = null;
        String runnableDesc = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(queueDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"Z".equals(m.paramDescs[0])) {
                continue;
            }
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    queueDesc, m.name, m.paramDescs, null)) {
                if ("run".equals(call.name) && call.paramDescs.length == 0 && "V".equals(call.returnDesc)
                        && call.ownerDesc != null && !call.ownerDesc.startsWith("Ljava/")
                        && !call.ownerDesc.startsWith("Landroid/")) {
                    if (!scanner.getCalledMethodsInMethod(
                            call.ownerDesc, "run", new String[0], fileLoadOpDesc).isEmpty()) {
                        checkOpsMethod = m;
                        runnableDesc = call.ownerDesc;
                        break;
                    }
                }
            }
            if (runnableDesc != null) break;
        }
        if (runnableDesc == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(queueDesc)) {
                if (!"<init>".equals(m.name)) continue;
                for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                        queueDesc, m.name, m.paramDescs, null)) {
                    if ("<init>".equals(call.name) && call.ownerDesc != null
                            && !call.ownerDesc.startsWith("Ljava/") && !call.ownerDesc.startsWith("Landroid/")) {
                        if (!scanner.getCalledMethodsInMethod(
                                call.ownerDesc, "run", new String[0], fileLoadOpDesc).isEmpty()) {
                            runnableDesc = call.ownerDesc;
                            break;
                        }
                    }
                }
                if (runnableDesc != null) break;
            }
            if (runnableDesc != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(queueDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc)
                            || m.paramDescs.length != 1 || !"Z".equals(m.paramDescs[0])) {
                        continue;
                    }
                    for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                            queueDesc, m.name, m.paramDescs, null)) {
                        if ("run".equals(call.name) && call.paramDescs.length == 0 && "V".equals(call.returnDesc)) {
                            checkOpsMethod = m;
                            break;
                        }
                    }
                    if (checkOpsMethod != null) break;
                }
            }
        }
        if (runnableDesc == null) return;

        ctx.addClass(ClassNames.FILE_LOADER_PRIORITY_QUEUE_RUNNABLE, runnableDesc);
        maybeResolvePauseFromMethodCalls(ctx, scanner, runnableDesc, "run", new String[0], fileLoadOpDesc);

        String runnableQueueField = null;
        List<String> runnableObjFields = new ArrayList<>();
        for (DexScanner.FieldInfo rf : scanner.getFields(runnableDesc)) {
            if (rf.isStatic) continue;
            if (queueDesc.equals(rf.typeDesc)) {
                runnableQueueField = rf.name;
                break;
            }
            if ("Ljava/lang/Object;".equals(rf.typeDesc)) {
                runnableObjFields.add(rf.name);
            }
        }
        if (runnableQueueField == null && runnableObjFields.size() == 1) {
            runnableQueueField = runnableObjFields.get(0);
        }
        if (runnableQueueField != null) {
            ctx.addField("FileLoaderPriorityQueue$CheckOperationsRunnable", "queue", runnableQueueField);
        }

        String checkOpsRunnableField = MappingContext.hasFieldNamed(scanner, queueDesc, "checkOperationsRunnable")
                ? "checkOperationsRunnable" : null;
        if (checkOpsRunnableField == null && checkOpsMethod != null) {
            List<DexScanner.FieldInfo> readInCheckOps = scanner.getReadInstanceFieldsInMethod(
                    queueDesc, checkOpsMethod.name, checkOpsMethod.paramDescs, queueDesc);
            List<DexScanner.FieldInfo> readInRun = scanner.getReadInstanceFieldsInMethod(
                    runnableDesc, "run", new String[0], queueDesc);
            List<String> readInRunNames = new ArrayList<>();
            for (DexScanner.FieldInfo f : readInRun) {
                readInRunNames.add(f.name);
            }
            for (DexScanner.FieldInfo f : readInCheckOps) {
                if (runnableDesc.equals(f.typeDesc) || "Ljava/lang/Runnable;".equals(f.typeDesc)) {
                    checkOpsRunnableField = f.name;
                    break;
                }
            }
            if (checkOpsRunnableField == null) {
                List<String> candidates = new ArrayList<>();
                for (DexScanner.FieldInfo f : readInCheckOps) {
                    if (f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
                    if (!readInRunNames.contains(f.name) && !candidates.contains(f.name)) {
                        candidates.add(f.name);
                    }
                }
                if (candidates.size() == 1) {
                    checkOpsRunnableField = candidates.get(0);
                }
            }
        }
        if (checkOpsRunnableField != null) {
            ctx.addField("FileLoaderPriorityQueue", "checkOperationsRunnable", checkOpsRunnableField);
        }
    }

    private static boolean hasFileLoadOpVoidMethod(
            DexScanner scanner, String ownerDesc, String fileLoadOpDesc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(ownerDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && fileLoadOpDesc.equals(m.paramDescs[0])) {
                return true;
            }
        }
        return false;
    }

    private static void maybeResolvePauseFromMethodCalls(
            MappingContext ctx,
            DexScanner scanner,
            String ownerDesc,
            String methodName,
            String[] paramDescs,
            String fileLoadOpDesc) {
        if (ctx.methodMap.containsKey("FileLoadOperation#pause")) return;
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, methodName, paramDescs, fileLoadOpDesc)) {
            if (!"V".equals(ref.returnDesc) || ref.paramDescs.length != 0) continue;
            DexScanner.MethodInfo target = findMethodExact(scanner, fileLoadOpDesc, false, ref.name, ref.paramDescs);
            if (target != null && target.getInsnsSize() > 0 && target.getInsnsSize() < 100) {
                ctx.addMethod("FileLoadOperation", "pause", target.name);
                return;
            }
        }
    }

    private static boolean isNumericIntLike(String typeDesc) {
        return "I".equals(typeDesc) || "B".equals(typeDesc) || "S".equals(typeDesc);
    }

    private static String findNotificationCenter(DexScanner scanner) {
        DexScanner.ClassPredicate pred = (desc, fields, methods) -> {
            int staticInts = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic && "I".equals(f.typeDesc)) staticInts++;
            }
            if (staticInts < 100) return false;
            boolean hasPost = false;
            boolean hasGetInstance = false;
            for (DexScanner.MethodInfo m : methods) {
                if (!hasPost && !m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && (("I".equals(m.paramDescs[0]) && "[Ljava/lang/Object;".equals(m.paramDescs[1]))
                            || ("[Ljava/lang/Object;".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])))) {
                    hasPost = true;
                } else if (!hasGetInstance && m.isStatic && desc.equals(m.returnDesc)
                        && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                    hasGetInstance = true;
                }
                if (hasPost && hasGetInstance) {
                    return true;
                }
            }
            return false;
        };
        String found = scanner.findClassByPredicate("Lorg/telegram/messenger/", pred);
        return found != null ? found : scanner.findClassByPredicate(null, pred);
    }

    private static void resolveAndroidUtilitiesFontTargets(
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
                    || "Ljava/util/concurrent/ConcurrentHashMap;".equals(rf.typeDesc)) {
                return rf.name;
            }
        }
        return null;
    }

    private static String findAndroidUtilities(DexScanner scanner) {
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

    private static String findFileLoadOperation(DexScanner scanner) {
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
