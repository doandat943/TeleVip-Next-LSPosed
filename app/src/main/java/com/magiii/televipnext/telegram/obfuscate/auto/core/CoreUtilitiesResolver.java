package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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

        // FileLoadOperation (exact field names first to avoid ExteraGram write-order swap!)
        String fileLoadOpDesc = findFileLoadOperation(scanner);
        if (fileLoadOpDesc != null) {
            ctx.addClass(ClassNames.FILE_LOAD_OPERATION, fileLoadOpDesc);
            boolean hasExactChunk = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "downloadChunkSizeBig");
            boolean hasExactMaxReq = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "maxDownloadRequests");
            boolean hasExactMaxReqBig = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "maxDownloadRequestsBig");
            boolean hasExactMaxCdn = MappingContext.hasFieldNamed(scanner, fileLoadOpDesc, "maxCdnParts");
            if (hasExactChunk) ctx.addField("FileLoadOperation", "downloadChunkSizeBig", "downloadChunkSizeBig");
            if (hasExactMaxReq) ctx.addField("FileLoadOperation", "maxDownloadRequests", "maxDownloadRequests");
            if (hasExactMaxReqBig) ctx.addField("FileLoadOperation", "maxDownloadRequestsBig", "maxDownloadRequestsBig");
            if (hasExactMaxCdn) ctx.addField("FileLoadOperation", "maxCdnParts", "maxCdnParts");

            for (DexScanner.MethodInfo m : scanner.getMethods(fileLoadOpDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                        && m.getInsnsSize() > 15 && m.getInsnsSize() < 200) {
                    List<DexScanner.FieldInfo> writes = scanner.getWrittenFieldsInMethod(
                            fileLoadOpDesc, m.name, new String[0], fileLoadOpDesc);
                    int intWrites = 0;
                    for (DexScanner.FieldInfo wf : writes) {
                        if ("I".equals(wf.typeDesc) || "B".equals(wf.typeDesc) || "S".equals(wf.typeDesc)) intWrites++;
                    }
                    if (intWrites >= 4) {
                        ctx.addMethod("FileLoadOperation", "updateParams", m.name);
                        if (!(hasExactChunk && hasExactMaxReq && hasExactMaxReqBig && hasExactMaxCdn)) {
                            List<String> uniqInts = new ArrayList<>();
                            for (DexScanner.FieldInfo wf : writes) {
                                if (("I".equals(wf.typeDesc) || "B".equals(wf.typeDesc) || "S".equals(wf.typeDesc))
                                        && !uniqInts.contains(wf.name)) {
                                    uniqInts.add(wf.name);
                                }
                            }
                            if (uniqInts.size() >= 4) {
                                if (!hasExactChunk) ctx.addField("FileLoadOperation", "downloadChunkSizeBig", uniqInts.get(0));
                                if (!hasExactMaxReq) ctx.addField("FileLoadOperation", "maxDownloadRequests", uniqInts.get(1));
                                if (!hasExactMaxReqBig) ctx.addField("FileLoadOperation", "maxDownloadRequestsBig", uniqInts.get(2));
                                if (!hasExactMaxCdn) ctx.addField("FileLoadOperation", "maxCdnParts", uniqInts.get(3));
                            }
                        }
                        break;
                    }
                }
            }
        }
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
                    || "Ljava/util/concurrent/ConcurrentHashMap;".equals(rf.typeDesc)
                    || "Ljava/util/HashMap;".equals(rf.typeDesc)) {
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
