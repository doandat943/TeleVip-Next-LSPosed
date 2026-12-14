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

            String checkPassM = MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "checkPasscode")
                    ? "checkPasscode"
                    : scanner.findSingleMethod(sharedConfigDesc, true, "Z", "Ljava/lang/String;");
            if (checkPassM != null) {
                ctx.addMethod("SharedConfig", "checkPasscode", checkPassM);
            }
            if (MappingContext.hasFieldNamed(scanner, sharedConfigDesc, "proxyEnabled")) {
                ctx.addField("SharedConfig", "proxyEnabled", "proxyEnabled");
            }
            if (MappingContext.hasStaticZeroArgMethodNamed(scanner, sharedConfigDesc, "isProxyEnabled")) {
                ctx.addMethod("SharedConfig", "isProxyEnabled", "isProxyEnabled");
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
        if (setVer == null) {
            setVer = scanner.findSingleMethod(sharedConfigDesc, true, "Z", tlAppUpdateDesc, "Z");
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
        String deleteProxyMethod = null;
        if (MappingContext.hasMethodNamed(scanner, sharedConfigDesc, "deleteProxy")) {
            deleteProxyMethod = "deleteProxy";
        } else {
            deleteProxyMethod = scanner.findSingleMethod(sharedConfigDesc, true, "V", proxyInfoDesc);
        }
        if (deleteProxyMethod != null) {
            ctx.addMethod("SharedConfig", "deleteProxy", deleteProxyMethod);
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
                ctx.addClass(ClassNames.PROXY_DATA, candidateDataDesc);
                ctx.addMethod("ProxyData", "parse", parseUriMethod);
                String dataField = scanner.findSingleField(proxyInfoDesc, false, candidateDataDesc);
                if (dataField != null) {
                    ctx.addField("ProxyInfo", "proxy", dataField);
                }
                break;
            }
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
            String match = null;
            boolean ambiguous = false;
            for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                if ((m.paramDescs.length != 1 && m.paramDescs.length != 2)
                        || !"Z".equals(m.paramDescs[0])) {
                    continue;
                }
                boolean triggersUpdate = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        launchActDesc, m.name, m.paramDescs, null)) {
                    if ("Lorg/telegram/tgnet/TLRPC$TL_help_getAppUpdate;".equals(ref.ownerDesc)
                            || (betaUpdaterDesc != null && betaUpdaterDesc.equals(ref.ownerDesc))) {
                        triggersUpdate = true;
                        break;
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
        }
    }

}
