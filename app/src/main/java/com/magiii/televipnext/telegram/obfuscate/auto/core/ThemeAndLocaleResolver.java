package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.LiquidGlassResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiCoreResolver;

/**
 * Resolves LocaleController, FastDateFormat, SharedConfig, Browser, Theme, NotificationCenter,
 * AndroidUtilities, and FileLoadOperation mappings.
 */
public final class ThemeAndLocaleResolver {

    private ThemeAndLocaleResolver() {}

    public static void resolveLocaleController(MappingContext ctx, DexScanner scanner, String chatActDesc) {
        String localeCtrlDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", null, "LanguageName");
        if (localeCtrlDesc == null) return;

        ctx.addClass(ClassNames.LOCALE_CONTROLLER, localeCtrlDesc);
        String localeGetInst = scanner.findSingleMethod(localeCtrlDesc, true, localeCtrlDesc);
        ctx.addMethod("LocaleController", "getInstance", localeGetInst);

        // LocaleController#getString: static (I) -> String (delegates to 2-arg getString(String, int) or (int, String))
        String localeGetString = null;
        String localeGetStringByKey = null;
        DexScanner.MethodInfo bestLocaleGetString = null;
        String bestTwoArgGetString = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
            if (!m.isStatic || !"Ljava/lang/String;".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])
                    || m.name.startsWith("lambda$")) {
                continue;
            }
            String twoArgTarget = null;
            if (m.getInsnsSize() > 0) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        localeCtrlDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                    if ("Ljava/lang/String;".equals(ref.returnDesc) && ref.paramDescs.length == 2
                            && (("I".equals(ref.paramDescs[0]) && "Ljava/lang/String;".equals(ref.paramDescs[1]))
                            || ("Ljava/lang/String;".equals(ref.paramDescs[0]) && "I".equals(ref.paramDescs[1])))) {
                        twoArgTarget = ref.name;
                        break;
                    }
                }
            }
            if ("getString".equals(m.name)) {
                localeGetString = m.name;
                localeGetStringByKey = twoArgTarget != null ? twoArgTarget : "getString";
                break;
            }
            if (twoArgTarget != null && (bestLocaleGetString == null
                    || m.getInsnsSize() < bestLocaleGetString.getInsnsSize())) {
                bestLocaleGetString = m;
                bestTwoArgGetString = twoArgTarget;
            }
        }
        if (localeGetString == null && bestLocaleGetString != null) {
            localeGetString = bestLocaleGetString.name;
            localeGetStringByKey = bestTwoArgGetString;
        }
        ctx.addMethod("LocaleController", "getString", localeGetString);
        if (localeGetStringByKey != null) {
            ctx.addMethod("LocaleController", "getStringByKey", localeGetStringByKey);
        }

        String isRtlField = scanner.findSingleField(localeCtrlDesc, true, "Z");
        if (isRtlField == null && chatActDesc != null) {
            Map<String, Integer> rtlReads = new HashMap<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(chatActDesc)) {
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                        chatActDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                    if ("Z".equals(rf.typeDesc)) {
                        Integer c = rtlReads.get(rf.name);
                        rtlReads.put(rf.name, c == null ? 1 : c + 1);
                    }
                }
            }
            int bestCount = 0;
            for (Map.Entry<String, Integer> e : rtlReads.entrySet()) {
                if (e.getValue() > bestCount) {
                    bestCount = e.getValue();
                    isRtlField = e.getKey();
                }
            }
        }
        ctx.addField("LocaleController", "isRTL", isRtlField);

        String getCurLocale = MappingContext.hasZeroArgMethodNamed(scanner, localeCtrlDesc, "getCurrentLocale")
                ? "getCurrentLocale"
                : scanner.findSingleMethod(localeCtrlDesc, false, "Ljava/util/Locale;");
        if (getCurLocale != null) {
            ctx.addMethod("LocaleController", "getCurrentLocale", getCurLocale);
        }
        String curLocaleField = MappingContext.hasFieldNamed(scanner, localeCtrlDesc, "currentLocale")
                ? "currentLocale" : null;
        if (curLocaleField == null && getCurLocale != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    localeCtrlDesc, getCurLocale, new String[0], localeCtrlDesc)) {
                if ("Ljava/util/Locale;".equals(rf.typeDesc)) {
                    curLocaleField = rf.name;
                    break;
                }
            }
        }
        if (curLocaleField == null) {
            curLocaleField = scanner.findSingleField(localeCtrlDesc, false, "Ljava/util/Locale;");
        }
        if (curLocaleField == null) {
            Map<String, Integer> localeReads = new HashMap<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                if (m.isStatic || m.codeOff == 0) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        localeCtrlDesc, m.name, m.paramDescs, localeCtrlDesc)) {
                    if ("Ljava/util/Locale;".equals(rf.typeDesc)) {
                        localeReads.put(rf.name, localeReads.getOrDefault(rf.name, 0) + 1);
                    }
                }
            }
            int bestReads = 0;
            for (Map.Entry<String, Integer> e : localeReads.entrySet()) {
                if (e.getValue() > bestReads) {
                    bestReads = e.getValue();
                    curLocaleField = e.getKey();
                }
            }
        }
        ctx.addField("LocaleController", "currentLocale", curLocaleField);

        String fmtShort = scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "I", "[I");
        if (fmtShort == null) {
            fmtShort = scanner.findSingleMethod(localeCtrlDesc, true, "Ljava/lang/String;", "[I", "I");
        }
        ctx.addMethod("LocaleController", "formatShortNumber", fmtShort);

        for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
            if (m.isStatic && "Ljava/lang/String;".equals(m.returnDesc)
                    && m.paramDescs.length == 2 && "J".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                    && m.usesString(" ") && m.usesString("LOC_ERR")) {
                ctx.addMethod("LocaleController", "formatYearMont", m.name);
                break;
            }
        }

        // Prefer exact method names first (avoids mis-resolving getFormatterDayWithSeconds when both strings live in recreateFormatters)
        String fastDateFmtDesc = "Lorg/telegram/messenger/time/FastDateFormat;";
        String fmtDay = null;
        String fmtDaySec = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
            if (m.isStatic || m.paramDescs.length != 0) continue;
            if ("getFormatterDay".equals(m.name) && m.returnDesc.startsWith("L") && !m.returnDesc.startsWith("Ljava/")) {
                fmtDay = m.name;
                fastDateFmtDesc = m.returnDesc;
            } else if ("getFormatterDayWithSeconds".equals(m.name) && m.returnDesc.startsWith("L") && !m.returnDesc.startsWith("Ljava/")) {
                fmtDaySec = m.name;
                fastDateFmtDesc = m.returnDesc;
            }
        }
        if (fmtDay == null) {
            fmtDay = scanner.findMethodByString(localeCtrlDesc, "formatterDay24H", false, fastDateFmtDesc);
        }
        if (fmtDaySec == null) {
            fmtDaySec = scanner.findMethodByString(localeCtrlDesc, "formatterDayWithSeconds24H", false, fastDateFmtDesc);
        }
        if (fmtDay == null || fmtDaySec == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(localeCtrlDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0 && m.returnDesc.startsWith("L") && !m.returnDesc.startsWith("Ljava/")) {
                    if (fmtDay == null && m.usesString("formatterDay24H")) {
                        fmtDay = m.name;
                        fastDateFmtDesc = m.returnDesc;
                    } else if (fmtDaySec == null && !m.name.equals(fmtDay) && m.usesString("formatterDayWithSeconds24H")) {
                        fmtDaySec = m.name;
                        fastDateFmtDesc = m.returnDesc;
                    }
                }
            }
        }
        if (fmtDay != null) {
            ctx.addMethod("LocaleController", "getFormatterDay", fmtDay);
        }
        if (fmtDaySec != null && !fmtDaySec.equals(fmtDay)) {
            ctx.addMethod("LocaleController", "getFormatterDayWithSeconds", fmtDaySec);
        }
        if ((fmtDay != null || fmtDaySec != null) && !scanner.getMethods(fastDateFmtDesc).isEmpty()) {
            ctx.addClass(ClassNames.FAST_DATE_FORMAT, fastDateFmtDesc);
            String fmtMeth = scanner.findSingleMethod(fastDateFmtDesc, false, "Ljava/lang/String;", "J");
            if (fmtMeth != null) {
                ctx.addMethod("FastDateFormat", "format", fmtMeth);
            }
        }
    }

    public static String resolveSharedConfigAndBrowser(MappingContext ctx, DexScanner scanner, String launchActDesc) {
        String sharedConfigDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", null, "mainconfig", "saveIncomingPhotos");
        if (sharedConfigDesc != null) {
            ctx.addClass(ClassNames.SHARED_CONFIG, sharedConfigDesc);
            PrivacyAndSystemResolver.resolveSharedConfigUpdate(ctx, scanner, sharedConfigDesc, launchActDesc);
            PrivacyAndSystemResolver.resolveSharedConfigProxy(ctx, scanner, sharedConfigDesc);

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

    public static String resolveTheme(MappingContext ctx, DexScanner scanner) {
        String themeDesc = UiCoreResolver.findTheme(scanner);
        if (themeDesc == null) return null;

        ctx.addClass(ClassNames.THEME, themeDesc);

        String chatTimePaint = MappingContext.hasFieldNamed(scanner, themeDesc, "chat_timePaint")
                ? "chat_timePaint"
                : scanner.findSingleField(themeDesc, true, "Landroid/text/TextPaint;");
        if (chatTimePaint != null) {
            ctx.addField("Theme", "chat_timePaint", chatTimePaint);
        }

        String getThemeMethod = null;
        String themeInfoDesc = null;
        for (int pass = 0; pass < 2 && getThemeMethod == null; pass++) {
            for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                if (m.isStatic && m.paramDescs.length == 1
                        && "Ljava/lang/String;".equals(m.paramDescs[0])
                        && (pass == 0
                                ? m.returnDesc.startsWith("Lorg/telegram/ui/ActionBar/")
                                : (m.returnDesc.startsWith("L")
                                    && !m.returnDesc.startsWith("Ljava/")
                                    && !m.returnDesc.startsWith("Landroid/")
                                    && "Ljava/lang/Object;".equals(scanner.getSuperClass(m.returnDesc))
                                    && scanner.getFields(m.returnDesc).size() >= 10
                                    && (scanner.findSingleMethod(themeDesc, true, "V", m.returnDesc, "Z", "Z") != null
                                        || scanner.findSingleMethod(themeDesc, true, "V", m.returnDesc, "Z", "I", "Landroid/view/View;") != null)))
                        && m.getInsnsSize() > 0 && m.getInsnsSize() < 30) {
                    getThemeMethod = m.name;
                    themeInfoDesc = m.returnDesc;
                    break;
                }
            }
        }
        String infoIsDark = null;
        if (getThemeMethod != null && themeInfoDesc != null) {
            ctx.addMethod("Theme", "getTheme", getThemeMethod);
            String applyAnim = scanner.findSingleMethod(themeDesc, true, "V", themeInfoDesc, "Z", "I", "Landroid/view/View;");
            if (applyAnim != null) {
                ctx.addMethod("Theme", "applyThemeAnimated", applyAnim);
            }
            String applyDirect = scanner.findSingleMethod(themeDesc, true, "V", themeInfoDesc, "Z", "Z");
            if (applyDirect != null) {
                ctx.addMethod("Theme", "applyTheme", applyDirect);
            }
            if (MappingContext.hasZeroArgMethodNamed(scanner, themeInfoDesc, "isDark")) {
                infoIsDark = "isDark";
            }
            if (infoIsDark == null) {
                infoIsDark = scanner.findSingleMethod(themeInfoDesc, false, "Z");
            }
            if (infoIsDark == null) {
                String[] noArgs = new String[0];
                for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                    if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) continue;
                    if (m.getInsnsSize() <= 25 && !scanner.methodHasOpcode(themeDesc, m.name, noArgs, 0x97, 0xb7, 0xd7, 0xdf)) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(themeDesc, m.name, noArgs, themeInfoDesc)) {
                            if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                                infoIsDark = ref.name;
                                break;
                            }
                        }
                        if (infoIsDark != null) break;
                    }
                }
            }
            if (infoIsDark != null) {
                ctx.addMethod("ThemeInfo", "isDark", infoIsDark);
            }
        }

        String isDark = UiCoreResolver.findIsCurrentThemeDark(scanner, themeDesc, themeInfoDesc, infoIsDark);
        if (isDark != null) {
            ctx.addMethod("Theme", "isCurrentThemeDark", isDark);
        }

        // Live Telegram Theme Engine hooks (19/19 APKs verified):
        // refreshThemeColors(Z, Z)->V, applyCommonTheme()->V, getCurrentTheme()->ThemeInfo, currentColors, reloadWallpaper
        String refreshColorsM = null;
        if (MappingContext.hasMethodNamed(scanner, themeDesc, "refreshThemeColors")) {
            refreshColorsM = "refreshThemeColors";
        } else {
            int bestSz = Integer.MAX_VALUE;
            for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                if (m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                    int sz = m.getInsnsSize();
                    if (sz >= 40 && sz <= 160 && sz < bestSz) {
                        bestSz = sz;
                        refreshColorsM = m.name;
                    }
                }
            }
        }
        if (refreshColorsM != null) {
            ctx.addMethod("Theme", "refreshThemeColors", refreshColorsM);

            String commonM = MappingContext.hasStaticZeroArgMethodNamed(scanner, themeDesc, "applyCommonTheme")
                    ? "applyCommonTheme" : null;
            if (commonM == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        themeDesc, refreshColorsM, new String[]{"Z", "Z"}, themeDesc)) {
                    if (ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) {
                        for (DexScanner.MethodInfo cm : scanner.getMethods(themeDesc)) {
                            if (cm.isStatic && cm.name.equals(ref.name)
                                    && cm.paramDescs.length == 0 && "V".equals(cm.returnDesc)
                                    && cm.getInsnsSize() >= 150) {
                                commonM = cm.name;
                                break;
                            }
                        }
                        if (commonM != null) break;
                    }
                }
            }
            if (commonM != null) {
                ctx.addMethod("Theme", "applyCommonTheme", commonM);
            }

            String curColorsF = MappingContext.hasFieldNamed(scanner, themeDesc, "currentColors")
                    ? "currentColors" : null;
            if (curColorsF == null) {
                for (DexScanner.FieldInfo fi : scanner.getWrittenStaticFieldsInMethod(
                        themeDesc, refreshColorsM, new String[]{"Z", "Z"}, themeDesc)) {
                    if ("Landroid/util/SparseIntArray;".equals(fi.typeDesc)) {
                        curColorsF = fi.name;
                        break;
                    }
                }
            }
            if (curColorsF != null) {
                ctx.addField("Theme", "currentColors", curColorsF);
            }

            String reloadWpM = MappingContext.hasMethodNamed(scanner, themeDesc, "reloadWallpaper")
                    ? "reloadWallpaper" : null;
            if (reloadWpM == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        themeDesc, refreshColorsM, new String[]{"Z", "Z"}, themeDesc)) {
                    if (ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])
                            && "V".equals(ref.returnDesc)) {
                        reloadWpM = ref.name;
                        break;
                    }
                }
            }
            if (reloadWpM != null) {
                ctx.addMethod("Theme", "reloadWallpaper", reloadWpM);
            }
        }

        // Theme.getDefaultColor(I)->I (19/19 APKs verified)
        String defColorM = MappingContext.hasMethodNamed(scanner, themeDesc, "getDefaultColor")
                ? "getDefaultColor" : null;
        if (defColorM == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "I".equals(m.paramDescs[0])
                        && m.getInsnsSize() >= 25 && m.getInsnsSize() <= 160) {
                    boolean readsIntArr = false;
                    boolean readsSparse = false;
                    for (DexScanner.FieldInfo fi : scanner.getReadStaticFieldsInMethod(
                            themeDesc, m.name, m.paramDescs, themeDesc)) {
                        if ("[I".equals(fi.typeDesc)) readsIntArr = true;
                        if ("Landroid/util/SparseIntArray;".equals(fi.typeDesc)) readsSparse = true;
                    }
                    if (readsIntArr && readsSparse) {
                        defColorM = m.name;
                        break;
                    }
                }
            }
        }
        if (defColorM != null) {
            ctx.addMethod("Theme", "getDefaultColor", defColorM);
        }

        // Telegram 13.4+ Theme.overrideColor(I, ResourcesProvider)->Integer & ResourcesProvider#isDark()Z
        String resourcesProviderDesc = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
            if (m.isStatic && "Ljava/lang/Integer;".equals(m.returnDesc)
                    && m.paramDescs.length == 2 && "I".equals(m.paramDescs[0])
                    && m.getInsnsSize() >= 100) {
                ctx.addMethod("Theme", "overrideColor", m.name);
                if (m.paramDescs[1].startsWith("L") && !m.paramDescs[1].startsWith("Ljava/") && !m.paramDescs[1].startsWith("Landroid/")) {
                    resourcesProviderDesc = m.paramDescs[1];
                }
                break;
            }
        }

        // Theme.getColorFromTable: static (SparseIntArray, I, [Z) -> I (insns >= 100, skips 5-insn synthetic bridges)
        String getColorFromTableM = null;
        int bestFromTableInsns = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
            if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 3
                    && "Landroid/util/SparseIntArray;".equals(m.paramDescs[0])
                    && "I".equals(m.paramDescs[1])
                    && "[Z".equals(m.paramDescs[2])
                    && m.getInsnsSize() >= 100
                    && !m.name.contains("$")) {
                if (m.getInsnsSize() > bestFromTableInsns) {
                    bestFromTableInsns = m.getInsnsSize();
                    getColorFromTableM = m.name;
                }
            }
        }
        if (getColorFromTableM != null) {
            ctx.addMethod("Theme", "getColorFromTable", getColorFromTableM);
        }

        // Theme.getColorCore: static (I, [Z, Z) -> I or R8-reordered ([Z, I, Z) -> I (largest insns >= 35)
        DexScanner.MethodInfo bestColorCore = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
            if (!m.isStatic || !"I".equals(m.returnDesc) || m.paramDescs.length != 3 || m.name.contains("$")) {
                continue;
            }
            boolean sigStandard = "I".equals(m.paramDescs[0]) && "[Z".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
            boolean sigReordered = "[Z".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
            if ((sigStandard || sigReordered) && m.getInsnsSize() >= 35) {
                if ("getColor".equals(m.name)) {
                    bestColorCore = m;
                    break;
                }
                if (bestColorCore == null || m.getInsnsSize() > bestColorCore.getInsnsSize()) {
                    bestColorCore = m;
                }
            }
        }
        if (bestColorCore != null) {
            ctx.addMethod("Theme", "getColorCore", bestColorCore.name);
        }

        // Theme.getColor(I)->I: exact name or 1-arg static (I)I delegating to getColorCore(..., false)
        String getColor1M = null;
        String getColor1Fallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
            if (m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                if ("getColor".equals(m.name)) {
                    getColor1M = "getColor";
                    break;
                }
                if (bestColorCore != null && m.getInsnsSize() <= 20) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            themeDesc, m.name, m.paramDescs, themeDesc)) {
                        if (bestColorCore.name.equals(ref.name) && ref.paramDescs.length == 3) {
                            if (!m.containsConstInt(1)) {
                                getColor1M = m.name;
                            } else if (getColor1Fallback == null) {
                                getColor1Fallback = m.name;
                            }
                            break;
                        }
                    }
                    if (getColor1M != null) break;
                }
            }
        }
        if (getColor1M == null) getColor1M = getColor1Fallback;
        if (getColor1M != null) {
            ctx.addMethod("Theme", "getColor", getColor1M);
        }

        // ResourcesProvider#isDark()Z & Theme#isCurrentThemeDarkWithProvider(ResourcesProvider)Z
        if (resourcesProviderDesc == null
                && MappingContext.hasClass(scanner, "Lorg/telegram/ui/ActionBar/Theme$ResourcesProvider;")) {
            resourcesProviderDesc = "Lorg/telegram/ui/ActionBar/Theme$ResourcesProvider;";
        }
        if (resourcesProviderDesc != null) {
            String rpIsDark = MappingContext.hasZeroArgMethodNamed(scanner, resourcesProviderDesc, "isDark")
                    ? "isDark" : null;
            String themeDarkWithRp = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                if (m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                        && resourcesProviderDesc.equals(m.paramDescs[0])
                        && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 25) {
                    if ("isCurrentThemeDark".equals(m.name)) {
                        themeDarkWithRp = m.name;
                    }
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            themeDesc, m.name, m.paramDescs, resourcesProviderDesc)) {
                        if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                            if (rpIsDark == null) rpIsDark = ref.name;
                            if (themeDarkWithRp == null) themeDarkWithRp = m.name;
                            break;
                        }
                    }
                    if (rpIsDark != null && themeDarkWithRp != null) break;
                }
            }
            if (rpIsDark != null) {
                ctx.addMethod("ResourcesProvider", "isDark", rpIsDark);
            }
            if (themeDarkWithRp != null) {
                ctx.addMethod("Theme", "isCurrentThemeDarkWithProvider", themeDarkWithRp);
            }
        }

        // Theme.getCachedWallpaper()->Drawable & getCachedWallpaperNonBlocking()->Drawable (19/19 APKs verified)
        String cachedWpM = MappingContext.hasStaticZeroArgMethodNamed(scanner, themeDesc, "getCachedWallpaper")
                ? "getCachedWallpaper" : null;
        String cachedWpNbM = MappingContext.hasStaticZeroArgMethodNamed(scanner, themeDesc, "getCachedWallpaperNonBlocking")
                ? "getCachedWallpaperNonBlocking" : null;
        if (cachedWpM == null || cachedWpNbM == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                if (!m.isStatic || m.paramDescs.length != 0
                        || !"Landroid/graphics/drawable/Drawable;".equals(m.returnDesc)) {
                    continue;
                }
                int sz = m.getInsnsSize();
                if (cachedWpNbM == null && sz >= 3 && sz <= 12) {
                    int drawReads = 0;
                    for (DexScanner.FieldInfo fi : scanner.getReadStaticFieldsInMethod(
                            themeDesc, m.name, m.paramDescs, themeDesc)) {
                        if ("Landroid/graphics/drawable/Drawable;".equals(fi.typeDesc)) drawReads++;
                    }
                    if (drawReads >= 2) {
                        cachedWpNbM = m.name;
                    }
                }
                if (cachedWpM == null && sz >= 25 && sz <= 70) {
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            themeDesc, m.name, m.paramDescs, null)) {
                        if ("Ljava/util/concurrent/CountDownLatch;".equals(ref.ownerDesc)) {
                            cachedWpM = m.name;
                            break;
                        }
                    }
                }
            }
        }
        if (cachedWpM != null) {
            ctx.addMethod("Theme", "getCachedWallpaper", cachedWpM);
        }
        if (cachedWpNbM != null) {
            ctx.addMethod("Theme", "getCachedWallpaperNonBlocking", cachedWpNbM);
        }

        if (themeInfoDesc != null) {
            String getCurM = MappingContext.hasStaticZeroArgMethodNamed(scanner, themeDesc, "getCurrentTheme")
                    ? "getCurrentTheme" : null;
            if (getCurM == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                    if (m.isStatic && m.paramDescs.length == 0 && themeInfoDesc.equals(m.returnDesc)
                            && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 18) {
                        getCurM = m.name;
                        break;
                    }
                }
            }
            if (getCurM != null) {
                ctx.addMethod("Theme", "getCurrentTheme", getCurM);
            }
        }
        return themeDesc;
    }

    public static void resolveCoreUtilitiesAndFileLoadOp(MappingContext ctx, DexScanner scanner) {
        String notifCenterDesc = MediaResolver.findNotificationCenter(scanner);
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
                    for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(mcDesc, delMeth, null, notifCenterDesc)) {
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

        String androidUtilsDesc = MediaResolver.findAndroidUtilities(scanner);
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
            MediaResolver.resolveAndroidUtilitiesFontTargets(ctx, scanner, androidUtilsDesc);
        }

        // FileLoadOperation (exact field names first to avoid ExteraGram write-order swap!)
        String fileLoadOpDesc = MediaResolver.findFileLoadOperation(scanner);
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
}
