package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.LiquidGlassResolver;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves obfuscated {@code SharedConfig}, {@code Browser}, and in-app update dialog mappings.
 */
public final class SharedConfigResolver {

    private SharedConfigResolver() {}

    public static String resolveSharedConfigAndBrowser(MappingContext ctx, DexScanner scanner, String launchActDesc) {
        String sharedConfigDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", null, "mainconfig", "saveIncomingPhotos");
        if (sharedConfigDesc != null) {
            ctx.addClass(ClassNames.SHARED_CONFIG, sharedConfigDesc);
            resolveSharedConfigUpdate(ctx, scanner, sharedConfigDesc, launchActDesc);
            resolveSharedConfigProxy(ctx, scanner, sharedConfigDesc);
            resolvePhotoHighQualityDefault(ctx, scanner, sharedConfigDesc);

            String checkPassM = MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "checkPasscode")
                    ? "checkPasscode"
                    : scanner.findSingleMethod(sharedConfigDesc, true, "Z", "Ljava/lang/String;");
            if (checkPassM != null) {
                ctx.addMethod("SharedConfig", "checkPasscode", checkPassM);
            }
        }
        LiquidGlassResolver.resolveLiquidGlass(ctx, scanner, sharedConfigDesc);

        String browserDesc = scanner.findClassByStrings(null, null,
                "com.android.browser.application_id", "android.intent.category.BROWSABLE");
        if (browserDesc != null) {
            resolveBrowser(ctx, scanner, browserDesc);
        }
        return sharedConfigDesc;
    }

    private static void resolveBrowser(MappingContext ctx, DexScanner scanner, String browserDesc) {
        ctx.addClass(ClassNames.BROWSER, browserDesc);
        String openUrlMeth = null;
        Map<String, Integer> csVoidCounts = new HashMap<>();
        List<String> csVoidNames = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(browserDesc)) {
            if (m.isStatic && ("V".equals(m.returnDesc) || "Z".equals(m.returnDesc)) && m.paramDescs.length >= 2
                    && "Landroid/content/Context;".equals(m.paramDescs[0])
                    && ("Ljava/lang/String;".equals(m.paramDescs[1]) || "Landroid/net/Uri;".equals(m.paramDescs[1]))) {
                csVoidCounts.put(m.name, csVoidCounts.getOrDefault(m.name, 0) + 1);
                if ("V".equals(m.returnDesc) && m.paramDescs.length == 2 && "Ljava/lang/String;".equals(m.paramDescs[1])) {
                    if ("openUrl".equals(m.name)) {
                        openUrlMeth = m.name;
                        break;
                    }
                    csVoidNames.add(m.name);
                }
            }
        }
        if (openUrlMeth == null && csVoidNames.size() == 1) {
            openUrlMeth = csVoidNames.get(0);
        } else if (openUrlMeth == null && !csVoidNames.isEmpty()) {
            for (String cand : csVoidNames) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        browserDesc, cand, new String[]{"Landroid/content/Context;", "Ljava/lang/String;"}, browserDesc)) {
                    if (ref.paramDescs.length >= 3
                            && "Landroid/content/Context;".equals(ref.paramDescs[0])
                            && ("Ljava/lang/String;".equals(ref.paramDescs[1]) || "Landroid/net/Uri;".equals(ref.paramDescs[1]))
                            && "Z".equals(ref.paramDescs[2]) && ref.paramDescs.length <= 4) {
                        openUrlMeth = cand;
                        break;
                    }
                }
                if (openUrlMeth != null) break;
            }
            if (openUrlMeth == null) {
                int bestOverloads = 0;
                for (String cand : csVoidNames) {
                    int cnt = csVoidCounts.getOrDefault(cand, 0);
                    if (cnt > bestOverloads) {
                        bestOverloads = cnt;
                        openUrlMeth = cand;
                    }
                }
            }
        }
        if (openUrlMeth != null) {
            ctx.addMethod("Browser", "openUrl", openUrlMeth);
        }

        // Browser#openUrlCore (10+ param static void taking (Context, Uri, boolean, boolean, boolean, ...))
        DexScanner.MethodInfo openUrlCoreMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(browserDesc)) {
            if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 10
                    && "Landroid/content/Context;".equals(m.paramDescs[0])
                    && "Landroid/net/Uri;".equals(m.paramDescs[1])
                    && "Z".equals(m.paramDescs[2])
                    && "Z".equals(m.paramDescs[3])
                    && "Z".equals(m.paramDescs[4])
                    && m.getInsnsSize() >= 500) {
                if (openUrlCoreMethod == null || m.getInsnsSize() > openUrlCoreMethod.getInsnsSize()) {
                    openUrlCoreMethod = m;
                }
            }
        }
        if (openUrlCoreMethod != null) {
            ctx.addMethod("Browser", "openUrlCore", openUrlCoreMethod.name);
        }

        String openExternalName = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(browserDesc)) {
            if (m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 4
                    && "Landroid/content/Context;".equals(m.paramDescs[0])
                    && "Ljava/lang/String;".equals(m.paramDescs[1])
                    && m.usesString("com.android.browser.application_id")
                    && m.usesString("intent")) {
                openExternalName = m.name;
                break;
            }
        }
        if (openExternalName != null) {
            ctx.addMethod("Browser", "openInExternalBrowser", openExternalName);
        }

        if (openUrlCoreMethod != null && openExternalName != null) {
            List<DexScanner.MethodRef> calls = scanner.getCalledMethodsInMethod(
                    browserDesc, openUrlCoreMethod.name, openUrlCoreMethod.paramDescs, browserDesc);
            int extIdx = -1;
            for (int i = 0; i < calls.size(); i++) {
                if (openExternalName.equals(calls.get(i).name)) {
                    extIdx = i;
                    break;
                }
            }
            if (extIdx > 0) {
                for (int i = extIdx - 1; i >= 0; i--) {
                    DexScanner.MethodRef cand = calls.get(i);
                    if (cand.name.equals(openExternalName) || cand.name.equals(openUrlCoreMethod.name)) continue;
                    if (cand.paramDescs.length <= 4) {
                        boolean hasString = false;
                        for (String pd : cand.paramDescs) {
                            if ("Ljava/lang/String;".equals(pd)) {
                                hasString = true;
                                break;
                            }
                        }
                        if (hasString) {
                            ctx.addMethod("Browser", "openInTelegramBrowser", cand.name);
                            break;
                        }
                    }
                }
            }
        }
    }


    private static void resolveSharedConfigUpdate(
            MappingContext ctx, DexScanner scanner, String sharedConfigDesc, String launchActDesc) {
        String tlAppUpdateDesc = ctx.resolvedDescOrRaw(ClassNames.TL_HELP_APP_UPDATE);
        String appUpdateField = scanner.findSingleField(sharedConfigDesc, true, tlAppUpdateDesc);
        if (appUpdateField != null) {
            ctx.addField("SharedConfig", "pendingAppUpdate", appUpdateField);
        }

        String setVer = null;
        if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "setNewAppVersionAvailable")) {
            setVer = "setNewAppVersionAvailable";
        }
        if (setVer == null) {
            setVer = scanner.findSingleMethod(sharedConfigDesc, true, "Z", tlAppUpdateDesc);
        }
        if (setVer == null && appUpdateField != null) {
            DexScanner.MethodInfo bestVoidSetter = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (!m.isStatic || !"V".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !tlAppUpdateDesc.equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                        sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                    if (appUpdateField.equals(wf.name)) {
                        if (bestVoidSetter == null || m.getInsnsSize() < bestVoidSetter.getInsnsSize()) {
                            bestVoidSetter = m;
                        }
                        break;
                    }
                }
            }
            if (bestVoidSetter != null) {
                setVer = bestVoidSetter.name;
            }
        }
        if (setVer != null) {
            ctx.addMethod("SharedConfig", "setNewAppVersionAvailable", setVer);
        }

        if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "isAppUpdateAvailable")) {
            ctx.addMethod("SharedConfig", "isAppUpdateAvailable", "isAppUpdateAvailable");
        } else if (appUpdateField != null) {
            String isAvail = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(sharedConfigDesc, m.name, new String[0], sharedConfigDesc)) {
                    if (appUpdateField.equals(rf.name)) {
                        isAvail = m.name;
                        break;
                    }
                }
                if (isAvail != null) {
                    ctx.addMethod("SharedConfig", "isAppUpdateAvailable", isAvail);
                    break;
                }
            }
        }

        resolveAppUpdateHooks(ctx, scanner, launchActDesc, tlAppUpdateDesc);
        resolveNekogramUpdateHelper(ctx, scanner);
    }

    private static void resolveNekogramUpdateHelper(MappingContext ctx, DexScanner scanner) {
        String nekoUpdDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            boolean hasCheckStr = false;
            boolean hasInfoStr = false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.codeOff == 0) continue;
                if (m.usesString("check_for_updates")) hasCheckStr = true;
                if (m.usesString("update_info")) hasInfoStr = true;
                if (hasCheckStr && hasInfoStr) return true;
            }
            return false;
        });
        if (nekoUpdDesc == null) return;

        ctx.addClass(ClassNames.NEKOGRAM_UPDATE_HELPER, nekoUpdDesc);
        String exactCheck = null;
        String uniqueCheck = null;
        int checkCands = 0;
        String checkInternal = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(nekoUpdDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 1) {
                String p0 = m.paramDescs[0];
                if ("checkUpdate".equals(m.name)) {
                    exactCheck = m.name;
                } else if (p0.startsWith("L") && !p0.startsWith("Ljava/") && !p0.startsWith("Landroid/")) {
                    uniqueCheck = m.name;
                    checkCands++;
                }
            } else if (m.paramDescs.length == 2
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[0])
                    && m.codeOff != 0 && m.usesString("update_info")) {
                checkInternal = m.name;
            }
        }
        String checkMethod = exactCheck != null ? exactCheck : (checkCands == 1 ? uniqueCheck : null);
        if (checkMethod != null) {
            ctx.addMethod("NekogramUpdateHelper", "checkUpdate", checkMethod);
        }
        if (checkInternal != null) {
            ctx.addMethod("NekogramUpdateHelper", "checkUpdateInternal", checkInternal);
        }
    }

    private static void resolveSharedConfigProxy(
            MappingContext ctx, DexScanner scanner, String sharedConfigDesc) {
        String proxyInfoDesc = null;
        String addProxyMethod = null;
        String proxyListField = null;
        String currentProxyField = null;

        if (MappingContext.hasClass(scanner, "Lorg/telegram/messenger/SharedConfig$ProxyInfo;")) {
            proxyInfoDesc = "Lorg/telegram/messenger/SharedConfig$ProxyInfo;";
        }

        // Locate SharedConfig.addProxy(ProxyInfo) -> ProxyInfo via unique static T -> T signature
        for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
            if (!m.isStatic || m.paramDescs.length != 1) continue;
            String argDesc = m.paramDescs[0];
            if (!argDesc.equals(m.returnDesc) || !argDesc.startsWith("L")) continue;
            if (argDesc.startsWith("Ljava/") || argDesc.startsWith("Landroid/")) continue;
            if (proxyInfoDesc != null && !proxyInfoDesc.equals(argDesc)) continue;

            String curField = scanner.findSingleField(sharedConfigDesc, true, argDesc);
            if (curField == null) continue;

            String listField = null;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                if ("Ljava/util/ArrayList;".equals(rf.typeDesc)
                        || "Ljava/util/LinkedList;".equals(rf.typeDesc)
                        || "Ljava/util/List;".equals(rf.typeDesc)
                        || "Ljava/util/concurrent/CopyOnWriteArrayList;".equals(rf.typeDesc)) {
                    listField = rf.name;
                    break;
                }
            }
            if (listField == null && !"addProxy".equals(m.name)) continue;

            proxyInfoDesc = argDesc;
            addProxyMethod = m.name;
            currentProxyField = curField;
            proxyListField = listField;
            if ("addProxy".equals(m.name)) break;
        }

        if (proxyInfoDesc == null) return;
        ctx.addClass(ClassNames.PROXY_INFO, proxyInfoDesc);

        if (addProxyMethod != null) {
            ctx.addMethod("SharedConfig", "addProxy", addProxyMethod);
        }
        if (proxyListField == null && MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "proxyList")) {
            proxyListField = "proxyList";
        }
        if (proxyListField != null) {
            ctx.addField("SharedConfig", "proxyList", proxyListField);
        }
        if (currentProxyField == null && MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "currentProxy")) {
            currentProxyField = "currentProxy";
        }
        if (currentProxyField != null) {
            ctx.addField("SharedConfig", "currentProxy", currentProxyField);
        }

        // Locate SharedConfig.deleteProxy(ProxyInfo) -> void
        String deleteProxyMethod = resolveDeleteProxyMethod(scanner, sharedConfigDesc, proxyInfoDesc, proxyListField);
        if (deleteProxyMethod != null) {
            ctx.addMethod("SharedConfig", "deleteProxy", deleteProxyMethod);
        }

        // ExteraGram / AyuGram delegate addProxy & deleteProxy to a singleton ProxyController
        if (addProxyMethod == null || deleteProxyMethod == null) {
            resolveProxyController(ctx, scanner, sharedConfigDesc, proxyInfoDesc);
        }

        // Resolve ProxyInfo#checking, available, availableCheckTime
        String availableField = MappingContext.hasFieldNamed(scanner, proxyInfoDesc, "available") ? "available" : null;
        String checkingField = MappingContext.hasFieldNamed(scanner, proxyInfoDesc, "checking") ? "checking" : null;
        String checkTimeField = MappingContext.hasFieldNamed(scanner, proxyInfoDesc, "availableCheckTime")
                ? "availableCheckTime" : null;

        if (availableField == null || checkingField == null || checkTimeField == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(proxyInfoDesc)) {
                if (!m.isStatic || !proxyInfoDesc.equals(m.returnDesc)
                        || m.paramDescs.length != 2 || !"I".equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        proxyInfoDesc, m.name, m.paramDescs, proxyInfoDesc)) {
                    if (availableField == null && "Z".equals(wf.typeDesc)) {
                        availableField = wf.name;
                    } else if (checkTimeField == null && "J".equals(wf.typeDesc)) {
                        checkTimeField = wf.name;
                    }
                }
                if (availableField != null) break;
            }
            if (checkingField == null && availableField != null) {
                for (DexScanner.FieldInfo f : scanner.getFields(proxyInfoDesc)) {
                    if (!f.isStatic && "Z".equals(f.typeDesc) && !availableField.equals(f.name)) {
                        checkingField = f.name;
                        break;
                    }
                }
            }
        }
        if (availableField != null) ctx.addField("ProxyInfo", "available", availableField);
        if (checkingField != null) ctx.addField("ProxyInfo", "checking", checkingField);
        if (checkTimeField != null) ctx.addField("ProxyInfo", "availableCheckTime", checkTimeField);

        // Telegram 13.4+ wraps address/port/secret inside a ProxyData value object parsed from Uri
        String proxyDataDesc = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(proxyInfoDesc)) {
            if (!"<init>".equals(m.name) || m.paramDescs.length != 1) continue;
            String candidateDataDesc = m.paramDescs[0];
            if (!candidateDataDesc.startsWith("L")
                    || candidateDataDesc.startsWith("Ljava/")
                    || candidateDataDesc.startsWith("Landroid/")) {
                continue;
            }
            String parseUriMethod = scanner.findSingleMethod(
                    candidateDataDesc, true, candidateDataDesc, "Landroid/net/Uri;");
            if (parseUriMethod != null) {
                proxyDataDesc = candidateDataDesc;
                ctx.addClass(ClassNames.PROXY_DATA, candidateDataDesc);
                ctx.addMethod("ProxyData", "parse", parseUriMethod);
                String dataField = scanner.findSingleField(proxyInfoDesc, false, candidateDataDesc);
                if (dataField != null) {
                    ctx.addField("ProxyInfo", "proxy", dataField);
                }
                String fromPrefsMethod = scanner.findSingleMethod(
                        candidateDataDesc, true, candidateDataDesc, "Landroid/content/SharedPreferences;");
                if (fromPrefsMethod != null) {
                    ctx.addMethod("ProxyData", "fromSharedPreferences", fromPrefsMethod);
                }
                String getLinkMethod = resolveProxyDataGetLink(scanner, candidateDataDesc);
                if (getLinkMethod != null) {
                    ctx.addMethod("ProxyData", "getLink", getLinkMethod);
                }
                break;
            }
        }

        resolveConnectionsManagerSetProxy(ctx, scanner, proxyDataDesc, proxyInfoDesc);
    }

    private static String resolveProxyDataGetLink(DexScanner scanner, String proxyDataDesc) {
        String longCand = null;
        boolean longAmbig = false;
        for (DexScanner.MethodInfo m : scanner.getMethods(proxyDataDesc)) {
            if (m.isStatic || m.paramDescs.length != 0 || !"Ljava/lang/String;".equals(m.returnDesc)
                    || "toString".equals(m.name)) {
                continue;
            }
            if ("getLink".equals(m.name)) {
                return m.name;
            }
            if (m.getInsnsSize() >= 20) {
                if (longCand == null) {
                    longCand = m.name;
                } else if (!longCand.equals(m.name)) {
                    longAmbig = true;
                }
            }
        }
        return !longAmbig ? longCand : null;
    }

    private static String resolveDeleteProxyMethod(
            DexScanner scanner, String sharedConfigDesc, String proxyInfoDesc, String proxyListField) {
        if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "deleteProxy")) {
            return "deleteProxy";
        }
        String singleCand = null;
        int totalCount = 0;
        String structCand = null;
        int structCount = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
            if (!m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !proxyInfoDesc.equals(m.paramDescs[0])) {
                continue;
            }
            singleCand = m.name;
            totalCount++;

            boolean readsList = proxyListField == null;
            if (!readsList) {
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                        sharedConfigDesc, m.name, m.paramDescs, sharedConfigDesc)) {
                    if (proxyListField.equals(rf.name)) {
                        readsList = true;
                        break;
                    }
                }
            }
            if (readsList && methodCallsCollectionRemove(scanner, sharedConfigDesc, m)) {
                structCand = m.name;
                structCount++;
            }
        }
        if (structCount == 1) return structCand;
        return totalCount == 1 ? singleCand : null;
    }

    private static boolean methodCallsCollectionRemove(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, null)) {
            if ("remove".equals(ref.name)
                    && ref.paramDescs.length == 1
                    && "Ljava/lang/Object;".equals(ref.paramDescs[0])) {
                return true;
            }
        }
        return false;
    }

    private static void resolveProxyController(
            MappingContext ctx, DexScanner scanner, String sharedConfigDesc, String proxyInfoDesc) {
        String pcDesc = null;
        String knownDesc = "Lcom/exteragram/messenger/proxy/ProxyController;";
        if (MappingContext.hasClass(scanner, knownDesc)) {
            pcDesc = knownDesc;
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
                if (!m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        sharedConfigDesc, m.name, m.paramDescs, null)) {
                    if (ref.paramDescs.length != 0 || !ref.ownerDesc.equals(ref.returnDesc)) continue;
                    String cand = ref.ownerDesc;
                    if (cand.equals(sharedConfigDesc)
                            || cand.startsWith("Ljava/")
                            || cand.startsWith("Landroid/")) {
                        continue;
                    }
                    if (scanner.findSingleMethod(cand, false, proxyInfoDesc, proxyInfoDesc) != null) {
                        pcDesc = cand;
                        break;
                    }
                }
                if (pcDesc != null) break;
            }
        }
        if (pcDesc == null) return;

        String getInst = MappingContext.hasMethodNamed(scanner, pcDesc, "getInstance")
                ? "getInstance"
                : scanner.findSingleMethod(pcDesc, true, pcDesc);
        if (getInst == null) return;

        String addMethod = null;
        String deleteMethod = null;
        String deleteStruct = null;
        int deleteStructCount = 0;
        String deleteAny = null;
        int deleteAnyCount = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(pcDesc)) {
            if (m.isStatic || m.paramDescs.length != 1 || !proxyInfoDesc.equals(m.paramDescs[0])) continue;
            if (proxyInfoDesc.equals(m.returnDesc)) {
                if ("addProxy".equals(m.name) || addMethod == null) {
                    addMethod = m.name;
                }
            } else if ("V".equals(m.returnDesc)) {
                if ("deleteProxy".equals(m.name)) {
                    deleteMethod = m.name;
                }
                deleteAny = m.name;
                deleteAnyCount++;
                if (methodCallsCollectionRemove(scanner, pcDesc, m)) {
                    deleteStruct = m.name;
                    deleteStructCount++;
                }
            }
        }
        if (deleteMethod == null) {
            deleteMethod = deleteStructCount == 1 ? deleteStruct : (deleteAnyCount == 1 ? deleteAny : null);
        }
        if (addMethod == null && deleteMethod == null) return;

        ctx.addClass(ClassNames.PROXY_CONTROLLER, pcDesc);
        ctx.addMethod("ProxyController", "getInstance", getInst);
        if (addMethod != null) {
            ctx.addMethod("ProxyController", "addProxy", addMethod);
        }
        if (deleteMethod != null) {
            ctx.addMethod("ProxyController", "deleteProxy", deleteMethod);
        }
    }

    private static void resolveConnectionsManagerSetProxy(
            MappingContext ctx, DexScanner scanner, String proxyDataDesc, String proxyInfoDesc) {
        String cmDesc = ctx.resolvedDescOrRaw(ClassNames.CONNECTIONS_MANAGER);
        if (cmDesc == null) return;
        String matched = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(cmDesc)) {
            if (!m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 2 && "Z".equals(m.paramDescs[0])
                    && (m.paramDescs[1].equals(proxyDataDesc) || m.paramDescs[1].equals(proxyInfoDesc))) {
                matched = m.name;
                if ("setProxySettings".equals(m.name)) break;
            }
        }
        if (matched != null) {
            ctx.addMethod("ConnectionsManager", "setProxySettings", matched);
        }
    }

    private static void resolveAppUpdateHooks(
            MappingContext ctx, DexScanner scanner, String launchActDesc, String tlAppUpdateDesc) {
        String betaUpdaterDesc = MappingContext.hasClass(scanner, "Lorg/telegram/messenger/BetaUpdater;")
                ? "Lorg/telegram/messenger/BetaUpdater;"
                : scanner.findClassByStrings(null, "Ljava/lang/Object;",
                        "https://telegram.org/dl/android/apk-public-beta.json", "beta", "lastCheck");
        if (betaUpdaterDesc != null) {
            ctx.addClass(ClassNames.BETA_UPDATER, betaUpdaterDesc);
            String instField = scanner.findSingleField(betaUpdaterDesc, true, betaUpdaterDesc);
            if (instField != null) {
                ctx.addField("BetaUpdater", "instance", instField);
            }
            String verCodeField = MappingContext.hasFieldNamed(scanner, betaUpdaterDesc, "versionCode")
                    ? "versionCode"
                    : scanner.findSingleField(betaUpdaterDesc, false, "I");
            if (verCodeField != null) {
                ctx.addField("BetaUpdater", "versionCode", verCodeField);
            }
            String checkForUpdate = MappingContext.hasMethodNamed(scanner, betaUpdaterDesc, "checkForUpdate")
                    ? "checkForUpdate" : null;
            if (checkForUpdate == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(betaUpdaterDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc)
                            && m.usesString("https://telegram.org/dl/android/apk-public-beta.json")) {
                        checkForUpdate = m.name;
                        break;
                    }
                }
            }
            if (checkForUpdate != null) {
                ctx.addMethod("BetaUpdater", "checkForUpdate", checkForUpdate);
            }
            String downloadUpdate = MappingContext.hasMethodNamed(scanner, betaUpdaterDesc, "downloadUpdate")
                    ? "downloadUpdate" : null;
            if (downloadUpdate == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(betaUpdaterDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            betaUpdaterDesc, m.name, m.paramDescs, "Lorg/telegram/ui/web/HttpGetFileTask;")) {
                        downloadUpdate = m.name;
                        break;
                    }
                    if (downloadUpdate != null) break;
                }
            }
            if (downloadUpdate != null) {
                ctx.addMethod("BetaUpdater", "downloadUpdate", downloadUpdate);
            }
        }

        if (launchActDesc == null) return;

        String showUpd = MappingContext.hasMethodNamed(scanner, launchActDesc, "showUpdateActivity")
                ? "showUpdateActivity"
                : scanner.findSingleMethod(launchActDesc, false, "V", "I", tlAppUpdateDesc, "Z");
        if (showUpd != null) {
            ctx.addMethod("LaunchActivity", "showUpdateActivity", showUpd);
        }

        String checkUpd = MappingContext.hasMethodNamed(scanner, launchActDesc, "checkAppUpdate")
                ? "checkAppUpdate" : null;
        if (checkUpd == null) {
            String getAppUpdateDesc = ctx.resolvedDescOrRaw(ClassNames.TL_HELP_GET_APP_UPDATE);
            String match = null;
            boolean ambiguous = false;
            for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                if (m.paramDescs.length < 1 || m.paramDescs.length > 3
                        || !"Z".equals(m.paramDescs[0])) {
                    continue;
                }
                boolean triggersUpdate = m.instantiatesClass("Lorg/telegram/tgnet/TLRPC$TL_help_getAppUpdate;")
                        || (getAppUpdateDesc != null && m.instantiatesClass(getAppUpdateDesc));
                if (!triggersUpdate) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            launchActDesc, m.name, m.paramDescs, null)) {
                        if ("Lorg/telegram/tgnet/TLRPC$TL_help_getAppUpdate;".equals(ref.ownerDesc)
                                || (getAppUpdateDesc != null && getAppUpdateDesc.equals(ref.ownerDesc))
                                || (betaUpdaterDesc != null && betaUpdaterDesc.equals(ref.ownerDesc))) {
                            triggersUpdate = true;
                            break;
                        }
                    }
                }
                if (triggersUpdate) {
                    if (match != null && !match.equals(m.name)) {
                        ambiguous = true;
                        break;
                    }
                    match = m.name;
                }
            }
            if (!ambiguous) {
                checkUpd = match;
            }
        }
        if (checkUpd != null) {
            ctx.addMethod("LaunchActivity", "checkAppUpdate", checkUpd);
            for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
                if (!m.isStatic && checkUpd.equals(m.name) && "V".equals(m.returnDesc)
                        && m.paramDescs.length >= 2 && m.paramDescs.length <= 3
                        && "Z".equals(m.paramDescs[0])
                        && m.paramDescs[1].startsWith("L")) {
                    ctx.addClass(ClassNames.BROWSER_PROGRESS, m.paramDescs[1]);
                    break;
                }
            }
        }
    }

    private static void resolvePhotoHighQualityDefault(
            MappingContext ctx, DexScanner scanner, String sharedConfigDesc) {
        String hdField = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(sharedConfigDesc)) {
            if (!m.usesString("photoHighQualityDefault")) continue;
            DexScanner.FieldInfo fi = scanner.findStaticFieldWrittenAfterString(
                    sharedConfigDesc, m.name, m.paramDescs,
                    "photoHighQualityDefault", sharedConfigDesc, "Z", 12);
            if (fi != null) {
                hdField = fi.name;
                break;
            }
        }
        if (hdField == null) return;
        ctx.addField("SharedConfig", "photoHighQualityDefault", hdField);

        final String targetHd = hdField;
        final String[] isHqMethodHolder = new String[1];
        final String[] hqFieldHolder = new String[1];
        String editStateDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            boolean hasBoolObjField = false;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && "Ljava/lang/Boolean;".equals(f.typeDesc)) {
                    hasBoolObjField = true;
                    break;
                }
            }
            if (!hasBoolObjField) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0
                        || m.getInsnsSize() > 50) {
                    continue;
                }
                boolean readsHd = false;
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                        desc, m.name, m.paramDescs, sharedConfigDesc)) {
                    if (targetHd.equals(rf.name)) {
                        readsHd = true;
                        break;
                    }
                }
                if (!readsHd) continue;
                for (DexScanner.FieldInfo ifi : scanner.getReadInstanceFieldsInMethod(
                        desc, m.name, m.paramDescs, desc)) {
                    if ("Ljava/lang/Boolean;".equals(ifi.typeDesc)) {
                        isHqMethodHolder[0] = m.name;
                        hqFieldHolder[0] = ifi.name;
                        return true;
                    }
                }
            }
            return false;
        });
        if (editStateDesc != null && isHqMethodHolder[0] != null) {
            ctx.addClass(ClassNames.MEDIA_EDIT_STATE, editStateDesc);
            ctx.addMethod("MediaController$MediaEditState", "isHighQuality", isHqMethodHolder[0]);
            if (hqFieldHolder[0] != null) {
                ctx.addField("MediaController$MediaEditState", "highQuality", hqFieldHolder[0]);
            }
        }
    }

}
