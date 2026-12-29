package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.telegram.obfuscate.auto.ui.UiCoreResolver;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
                                    && scanner.findSingleMethod(themeDesc, true, "V", m.returnDesc, "Z", "Z") != null))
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

        // Theme.getColorCore: static (I, [Z, Z) -> I or R8-reordered ([Z, I, Z) -> I (insns >= 20, calls getColorFromTable or reads SparseIntArray)
        DexScanner.MethodInfo bestColorCore = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
            if (!m.isStatic || !"I".equals(m.returnDesc) || m.paramDescs.length != 3 || m.name.contains("$")) {
                continue;
            }
            boolean sigStandard = "I".equals(m.paramDescs[0]) && "[Z".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
            boolean sigReordered = "[Z".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2]);
            if (!(sigStandard || sigReordered) || m.getInsnsSize() < 20) {
                continue;
            }
            boolean isCore = m.getInsnsSize() >= 35;
            if (!isCore && getColorFromTableM != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        themeDesc, m.name, m.paramDescs, themeDesc)) {
                    if (getColorFromTableM.equals(ref.name)) {
                        isCore = true;
                        break;
                    }
                }
            }
            if (!isCore) {
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                        themeDesc, m.name, m.paramDescs, themeDesc)) {
                    if ("Landroid/util/SparseIntArray;".equals(rf.typeDesc)) {
                        isCore = true;
                        break;
                    }
                }
            }
            if (!isCore) continue;
            if ("getColor".equals(m.name) && m.getInsnsSize() >= 35) {
                bestColorCore = m;
                break;
            }
            if (bestColorCore == null || m.getInsnsSize() > bestColorCore.getInsnsSize()) {
                bestColorCore = m;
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

        // ResourcesProvider#isDark()Z (never conflate with Theme#isCompactMode(RP) / RP#isCompactMode())
        if (resourcesProviderDesc == null
                && MappingContext.hasClass(scanner, "Lorg/telegram/ui/ActionBar/Theme$ResourcesProvider;")) {
            resourcesProviderDesc = "Lorg/telegram/ui/ActionBar/Theme$ResourcesProvider;";
        }
        if (resourcesProviderDesc == null) {
            // Derive ResourcesProvider from Theme.getColor(int, ResourcesProvider) -> int
            for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                if (!m.isStatic || !"I".equals(m.returnDesc) || m.paramDescs.length != 2
                        || !"I".equals(m.paramDescs[0])) {
                    continue;
                }
                String p1 = m.paramDescs[1];
                if (p1 != null && p1.startsWith("L") && !p1.startsWith("Ljava/") && !p1.startsWith("Landroid/")
                        && !p1.equals(themeInfoDesc) && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 40) {
                    resourcesProviderDesc = p1;
                    break;
                }
            }
        }
        if (resourcesProviderDesc != null) {
            final String fRpDesc = resourcesProviderDesc;
            final String fThemeDesc = themeDesc;
            final String fThemeInfoDesc = themeInfoDesc;
            final String fIsDark = isDark;
            final String fInfoIsDark = infoIsDark;
            String rpIsDark = MappingContext.hasZeroArgMethodNamed(scanner, fRpDesc, "isDark")
                    ? "isDark" : null;
            if (rpIsDark == null) {
                // 1. Check default/bridge ()Z methods on ResourcesProvider itself calling Theme.isCurrentThemeDark / ThemeInfo.isDark
                for (DexScanner.MethodInfo m : scanner.getMethods(fRpDesc)) {
                    if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                        continue;
                    }
                    if (callsDarkCheck(scanner, fRpDesc, m, fThemeDesc, fIsDark, fThemeInfoDesc, fInfoIsDark)) {
                        rpIsDark = m.name;
                        break;
                    }
                }
            }
            if (rpIsDark == null) {
                // 2. Majority-vote ()Z method across ResourcesProvider implementors calling Theme.isCurrentThemeDark / ThemeInfo.isDark
                final java.util.Map<String, Integer> votes = new java.util.HashMap<>();
                scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    if (!scanner.getInterfaces(desc).contains(fRpDesc)) return false;
                    for (DexScanner.MethodInfo m : methods) {
                        if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                            continue;
                        }
                        if (callsDarkCheck(scanner, desc, m, fThemeDesc, fIsDark, fThemeInfoDesc, fInfoIsDark)) {
                            votes.put(m.name, votes.getOrDefault(m.name, 0) + 1);
                        }
                    }
                    return false;
                });
                int bestVotes = 0;
                for (java.util.Map.Entry<String, Integer> e : votes.entrySet()) {
                    if (e.getValue() > bestVotes) {
                        bestVotes = e.getValue();
                        rpIsDark = e.getKey();
                    }
                }
            }
            if (rpIsDark != null) {
                ctx.addMethod("ResourcesProvider", "isDark", rpIsDark);
            }

            // Only map Theme#isCurrentThemeDarkWithProvider if Theme actually has a static (RP)Z calling rpIsDark + dark check
            String themeDarkWithRp = null;
            if (rpIsDark != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
                    if (m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                            && fRpDesc.equals(m.paramDescs[0])
                            && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 25) {
                        if ("isCurrentThemeDark".equals(m.name)) {
                            themeDarkWithRp = m.name;
                            break;
                        }
                        boolean callsRpDark = false;
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                themeDesc, m.name, m.paramDescs, fRpDesc)) {
                            if (rpIsDark.equals(ref.name) && "Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                                callsRpDark = true;
                                break;
                            }
                        }
                        if (callsRpDark && callsDarkCheck(scanner, themeDesc, m, fThemeDesc, fIsDark, fThemeInfoDesc, fInfoIsDark)) {
                            themeDarkWithRp = m.name;
                            break;
                        }
                    }
                }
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
    private static boolean callsDarkCheck(
            DexScanner scanner,
            String ownerDesc,
            DexScanner.MethodInfo m,
            String themeDesc,
            String isDarkName,
            String themeInfoDesc,
            String infoIsDarkName) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(ownerDesc, m.name, m.paramDescs, null)) {
            if (!"Z".equals(ref.returnDesc) || ref.paramDescs.length != 0) continue;
            if (themeDesc != null && isDarkName != null
                    && themeDesc.equals(ref.ownerDesc) && isDarkName.equals(ref.name)) {
                return true;
            }
            if (themeInfoDesc != null && infoIsDarkName != null
                    && themeInfoDesc.equals(ref.ownerDesc) && infoIsDarkName.equals(ref.name)) {
                return true;
            }
        }
        return false;
    }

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

        resolvePreviewNavigationMappings(ctx, scanner, baseFragmentDesc, ablDesc);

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

    private static void resolvePreviewNavigationMappings(
            MappingContext ctx, DexScanner scanner, String baseFragmentDesc, String ablDesc) {
        if (baseFragmentDesc == null || ablDesc == null) return;

        String parentLayoutF = MappingContext.hasFieldNamed(scanner, baseFragmentDesc, "parentLayout")
                ? "parentLayout" : null;
        if (parentLayoutF == null) {
            Set<String> ablTypes = new HashSet<>(scanner.getInterfaces(ablDesc));
            ablTypes.add(ablDesc);
            for (DexScanner.FieldInfo fi : scanner.getFields(baseFragmentDesc)) {
                if (!fi.isStatic && ablTypes.contains(fi.typeDesc)) {
                    parentLayoutF = fi.name;
                    break;
                }
            }
        }
        String parentLayoutType = null;
        if (parentLayoutF != null) {
            ctx.addField("BaseFragment", "parentLayout", parentLayoutF);
            for (DexScanner.FieldInfo fi : scanner.getFields(baseFragmentDesc)) {
                if (parentLayoutF.equals(fi.name)) {
                    parentLayoutType = fi.typeDesc;
                    break;
                }
            }
        }

        String finishPrevM = MappingContext.hasZeroArgMethodNamed(scanner, baseFragmentDesc, "finishPreviewFragment")
                ? "finishPreviewFragment" : null;
        if (finishPrevM == null && parentLayoutF != null && parentLayoutType != null) {
            String candidate = null;
            int count = 0;
            for (DexScanner.MethodInfo mi : scanner.getMethods(baseFragmentDesc)) {
                if (mi.isStatic || !"V".equals(mi.returnDesc) || mi.paramDescs.length != 0) continue;
                int sz = mi.getInsnsSize();
                if (sz < 5 || sz > 18) continue;
                List<DexScanner.FieldInfo> rfs = scanner.getReadInstanceFieldsInMethod(
                        baseFragmentDesc, mi.name, mi.paramDescs, baseFragmentDesc);
                if (rfs.size() != 1 || !parentLayoutF.equals(rfs.get(0).name)) continue;
                List<DexScanner.MethodRef> calls = scanner.getCalledMethodsInMethod(
                        baseFragmentDesc, mi.name, mi.paramDescs, null);
                if (calls.size() == 1
                        && (parentLayoutType.equals(calls.get(0).ownerDesc) || ablDesc.equals(calls.get(0).ownerDesc))
                        && "V".equals(calls.get(0).returnDesc)
                        && calls.get(0).paramDescs.length == 0) {
                    candidate = mi.name;
                    count++;
                }
            }
            if (count == 1) {
                finishPrevM = candidate;
            }
        }
        if (finishPrevM != null) {
            ctx.addMethod("BaseFragment", "finishPreviewFragment", finishPrevM);
        }

        // BaseFragment#removeSelfFromStack(boolean) -> V
        String remSelfBoolM = null;
        for (DexScanner.MethodInfo mi : scanner.getMethods(baseFragmentDesc)) {
            if (!mi.isStatic && "removeSelfFromStack".equals(mi.name)
                    && "V".equals(mi.returnDesc) && mi.paramDescs.length == 1 && "Z".equals(mi.paramDescs[0])) {
                remSelfBoolM = mi.name;
                break;
            }
        }
        if (remSelfBoolM == null && parentLayoutType != null) {
            String candidate = null;
            int count = 0;
            for (DexScanner.MethodInfo mi : scanner.getMethods(baseFragmentDesc)) {
                if (mi.isStatic || !"V".equals(mi.returnDesc)
                        || mi.paramDescs.length != 1 || !"Z".equals(mi.paramDescs[0])) {
                    continue;
                }
                int sz = mi.getInsnsSize();
                if (sz < 10 || sz > 40) continue;
                boolean callsDismiss = false;
                boolean callsRemoveOnLayout = false;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        baseFragmentDesc, mi.name, mi.paramDescs, null)) {
                    if ("dismiss".equals(mr.name) && mr.paramDescs.length == 0
                            && ("Landroid/app/Dialog;".equals(mr.ownerDesc)
                                    || scanner.isSubclassOf(mr.ownerDesc, "Landroid/app/Dialog;"))) {
                        callsDismiss = true;
                    } else if ((parentLayoutType.equals(mr.ownerDesc) || ablDesc.equals(mr.ownerDesc))
                            && "V".equals(mr.returnDesc)
                            && mr.paramDescs.length == 2
                            && baseFragmentDesc.equals(mr.paramDescs[0])
                            && "Z".equals(mr.paramDescs[1])) {
                        callsRemoveOnLayout = true;
                    }
                }
                if (callsDismiss && callsRemoveOnLayout) {
                    candidate = mi.name;
                    count++;
                }
            }
            if (count == 1) {
                remSelfBoolM = candidate;
            }
        }
        ctx.addMethod("BaseFragment", "removeSelfFromStackBool", remSelfBoolM);

        String expandPrevM = MappingContext.hasZeroArgMethodNamed(scanner, ablDesc, "expandPreviewFragment")
                ? "expandPreviewFragment" : null;
        if (expandPrevM == null) {
            String candidate = null;
            int count = 0;
            for (DexScanner.MethodInfo mi : scanner.getMethods(ablDesc)) {
                if (mi.isStatic || !"V".equals(mi.returnDesc) || mi.paramDescs.length != 0) continue;
                int sz = mi.getInsnsSize();
                if (sz < 60 || sz > 500) continue;
                Set<String> bfBoolSetters = new LinkedHashSet<>();
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        ablDesc, mi.name, mi.paramDescs, baseFragmentDesc)) {
                    if (isPreviewBoolSetterSignature(mr)) {
                        bfBoolSetters.add(mr.name);
                    }
                }
                if (bfBoolSetters.size() >= 2) {
                    candidate = mi.name;
                    count++;
                }
            }
            if (count == 1) {
                expandPrevM = candidate;
            }
        }
        if (expandPrevM != null) {
            ctx.addMethod("ActionBarLayout", "expandPreviewFragment", expandPrevM);
        }

        String inPrevF = MappingContext.hasFieldNamed(scanner, baseFragmentDesc, "inPreviewMode")
                ? "inPreviewMode" : null;
        if (inPrevF == null && expandPrevM != null) {
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    ablDesc, expandPrevM, new String[0], baseFragmentDesc)) {
                if (isPreviewBoolSetterSignature(mr)) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            baseFragmentDesc, mr.name, mr.paramDescs, baseFragmentDesc)) {
                        if ("Z".equals(wf.typeDesc)) {
                            inPrevF = wf.name;
                            break;
                        }
                    }
                    if (inPrevF != null) break;
                }
            }
        }
        if (inPrevF != null) {
            ctx.addField("BaseFragment", "inPreviewMode", inPrevF);
        }
    }

    private static boolean isPreviewBoolSetterSignature(DexScanner.MethodRef mr) {
        if (!"V".equals(mr.returnDesc)) return false;
        return (mr.paramDescs.length == 1 && "Z".equals(mr.paramDescs[0]))
                || (mr.paramDescs.length == 2 && "Z".equals(mr.paramDescs[0]) && "Z".equals(mr.paramDescs[1]));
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
