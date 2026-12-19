package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiCoreResolver;

import java.util.List;

/**
 * Resolves obfuscated {@code Theme}, {@code ThemeInfo}, {@code MessageDrawable}, and theme resource mappings.
 */
public final class ThemeResolver {

    private ThemeResolver() {}

    public static String resolveTheme(MappingContext ctx, DexScanner scanner) {
        String themeDesc = UiCoreResolver.findTheme(scanner);
        if (themeDesc == null) return null;

        ctx.addClass(ClassNames.THEME, themeDesc);

        if (MappingContext.hasFieldNamed(scanner, themeDesc, "chat_timePaint")) {
            ctx.addField("Theme", "chat_timePaint", "chat_timePaint");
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

    /**
     * Resolves Telegram 13.2+ {@code ThemeBind} ({@code obtainWalker}, {@code Walker#walk},
     * {@code Walker#end}) and {@code ActionBarLayout} ({@code notifyFragmentsThemeColorsChanged},
     * {@code getFragmentStack}) so live theme refreshes also update detached fragment/tab View trees.
     */
    public static void resolveThemeBind(
            MappingContext ctx,
            DexScanner scanner,
            String themeDesc,
            String baseFragmentDesc,
            String launchActDesc) {
        String ablDesc = "Lorg/telegram/ui/ActionBar/ActionBarLayout;";
        if (!MappingContext.hasClass(scanner, ablDesc)) {
            return;
        }
        ctx.addClass(ClassNames.ACTION_BAR_LAYOUT, ablDesc);

        String getStackM = MappingContext.hasZeroArgMethodNamed(scanner, ablDesc, "getFragmentStack")
                ? "getFragmentStack"
                : scanner.findSingleMethod(ablDesc, false, "Ljava/util/List;");
        if (getStackM == null) {
            String tinyGetter = null;
            int tinyCount = 0;
            for (DexScanner.MethodInfo m : scanner.getMethods(ablDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0 && "Ljava/util/List;".equals(m.returnDesc)
                        && m.getInsnsSize() > 0 && m.getInsnsSize() <= 6) {
                    tinyGetter = m.name;
                    tinyCount++;
                }
            }
            if (tinyCount == 1) {
                getStackM = tinyGetter;
            }
        }
        if (getStackM != null) {
            ctx.addMethod("ActionBarLayout", "getFragmentStack", getStackM);
        }

        // Resolve ThemeBind class via unobfuscated name or static calls inside ActionBarLayout
        String themeBindDesc = null;
        if (MappingContext.hasClass(scanner, "Lorg/telegram/ui/ActionBar/ThemeBind;")) {
            themeBindDesc = "Lorg/telegram/ui/ActionBar/ThemeBind;";
        } else {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    ablDesc, "setThemeAnimationValue", new String[]{"F"}, null)) {
                String owner = ref.ownerDesc;
                if (owner == null || owner.equals(ablDesc) || owner.equals(themeDesc)
                        || owner.startsWith("Ljava/") || owner.startsWith("Landroid/")) {
                    continue;
                }
                if (findThemeBindObtainWalker(scanner, owner) != null) {
                    themeBindDesc = owner;
                    break;
                }
            }
            if (themeBindDesc == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(ablDesc)) {
                    if (m.isStatic || m.codeOff == 0) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            ablDesc, m.name, m.paramDescs, null)) {
                        if (!"V".equals(ref.returnDesc) || ref.paramDescs.length != 3) continue;
                        boolean viewParam = "Landroid/view/View;".equals(ref.paramDescs[0])
                                || "Landroid/view/View;".equals(ref.paramDescs[2]);
                        if (!viewParam) continue;
                        String owner = ref.ownerDesc;
                        if (owner == null || owner.equals(ablDesc) || owner.equals(themeDesc)
                                || owner.startsWith("Ljava/") || owner.startsWith("Landroid/")) {
                            continue;
                        }
                        if (findThemeBindObtainWalker(scanner, owner) != null) {
                            themeBindDesc = owner;
                            break;
                        }
                    }
                    if (themeBindDesc != null) break;
                }
            }
        }

        String onThemeColorsChangedM = (baseFragmentDesc != null
                && MappingContext.hasZeroArgMethodNamed(scanner, baseFragmentDesc, "onThemeColorsChanged"))
                ? "onThemeColorsChanged"
                : null;

        String notifyThemeM = MappingContext.hasZeroArgMethodNamed(
                scanner, ablDesc, "notifyFragmentsThemeColorsChanged")
                ? "notifyFragmentsThemeColorsChanged"
                : null;
        if (notifyThemeM == null && onThemeColorsChangedM != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(ablDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                int sz = m.getInsnsSize();
                if (sz < 15 || sz > 120) continue;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        ablDesc, m.name, m.paramDescs, baseFragmentDesc)) {
                    if (onThemeColorsChangedM.equals(ref.name)
                            && "V".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                        notifyThemeM = m.name;
                        break;
                    }
                }
                if (notifyThemeM != null) break;
            }
        }
        // Fallback for R8 builds that also obfuscate BaseFragment#onThemeColorsChanged (e.g. Nekogram):
        // LaunchActivity#didReceivedNotification calls ThemeBind#updateAll(..., Z)V immediately followed
        // by a zero-arg helper that invokes ActionBarLayout#notifyFragmentsThemeColorsChanged().
        if (notifyThemeM == null && themeBindDesc != null && launchActDesc != null) {
            List<DexScanner.MethodRef> laCalls = scanner.getCalledMethodsInMethod(
                    launchActDesc,
                    "didReceivedNotification",
                    new String[]{"I", "I", "[Ljava/lang/Object;"},
                    null);
            for (int i = 0; i < laCalls.size(); i++) {
                DexScanner.MethodRef ref = laCalls.get(i);
                if (!themeBindDesc.equals(ref.ownerDesc) || !"V".equals(ref.returnDesc)
                        || ref.paramDescs.length != 2 || !"Z".equals(ref.paramDescs[1])) {
                    continue;
                }
                int limit = Math.min(laCalls.size(), i + 4);
                for (int j = i + 1; j < limit; j++) {
                    DexScanner.MethodRef next = laCalls.get(j);
                    if (!"V".equals(next.returnDesc) || next.paramDescs.length != 0) continue;
                    if (ablDesc.equals(next.ownerDesc)) {
                        notifyThemeM = next.name;
                        break;
                    }
                    if (launchActDesc.equals(next.ownerDesc)) {
                        for (DexScanner.MethodRef sub : scanner.getCalledMethodsInMethod(
                                launchActDesc, next.name, new String[0], ablDesc)) {
                            if ("V".equals(sub.returnDesc) && sub.paramDescs.length == 0) {
                                notifyThemeM = sub.name;
                                break;
                            }
                        }
                        if (notifyThemeM != null) break;
                    }
                }
                if (notifyThemeM != null) break;
            }
        }
        if (onThemeColorsChangedM == null && notifyThemeM != null && baseFragmentDesc != null) {
            String candidate = null;
            int candidateCount = 0;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    ablDesc, notifyThemeM, new String[0], baseFragmentDesc)) {
                if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                    if (!ref.name.equals(candidate)) {
                        candidate = ref.name;
                        candidateCount++;
                    }
                }
            }
            if (candidateCount == 1) {
                onThemeColorsChangedM = candidate;
            }
        }

        if (onThemeColorsChangedM != null) {
            ctx.addMethod("BaseFragment", "onThemeColorsChanged", onThemeColorsChangedM);
        }
        if (notifyThemeM != null) {
            ctx.addMethod("ActionBarLayout", "notifyFragmentsThemeColorsChanged", notifyThemeM);
        }

        if (themeBindDesc == null) {
            return;
        }
        ctx.addClass(ClassNames.THEME_BIND, themeBindDesc);

        DexScanner.MethodInfo obtainWalker = findThemeBindObtainWalker(scanner, themeBindDesc);
        if (obtainWalker != null) {
            ctx.addMethod("ThemeBind", "obtainWalker", obtainWalker.name);
            String walkerDesc = obtainWalker.returnDesc;
            String walkM = null;
            int bestWalkInsns = 0;
            for (DexScanner.MethodInfo m : scanner.getMethods(walkerDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"Landroid/view/View;".equals(m.paramDescs[0])) {
                    continue;
                }
                if ("walk".equals(m.name)) {
                    walkM = m.name;
                    break;
                }
                int sz = m.getInsnsSize();
                if (sz > bestWalkInsns) {
                    bestWalkInsns = sz;
                    walkM = m.name;
                }
            }
            if (walkM != null) {
                ctx.addMethod("ThemeBindWalker", "walk", walkM);
            }
            String endM = MappingContext.hasZeroArgMethodNamed(scanner, walkerDesc, "end")
                    ? "end"
                    : scanner.findSingleMethod(walkerDesc, false, "V");
            if (endM != null) {
                ctx.addMethod("ThemeBindWalker", "end", endM);
            }
        }
    }

    private static DexScanner.MethodInfo findThemeBindObtainWalker(DexScanner scanner, String ownerDesc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(ownerDesc)) {
            if (m.isStatic && m.paramDescs.length == 3
                    && "Z".equals(m.paramDescs[0])
                    && "I".equals(m.paramDescs[1])
                    && "Ljava/util/HashSet;".equals(m.paramDescs[2])
                    && m.returnDesc.startsWith("L")
                    && !m.returnDesc.startsWith("Ljava/")
                    && !m.returnDesc.startsWith("Landroid/")) {
                return m;
            }
        }
        return null;
    }

}
