package com.magiii.televipnext.telegram.obfuscate.auto.ui;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves core UI components (ActionBar, Theme, AlertDialog, Settings, Drawer, RecyclerView).
 */
public final class UiCoreResolver {

    private UiCoreResolver() {}

    public static String findActionBarMenuOnItemClick(DexScanner scanner, String actionBarDesc) {
        String found = scanner.findClassByPredicate("Lorg/telegram/ui/ActionBar/", (desc, fields, methods) -> {
            if (methods.size() > 3 || fields.size() > 3) return false;
            boolean hasBoolNoArgs = false;
            boolean hasVoidInt = false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    hasBoolNoArgs = true;
                }
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                    hasVoidInt = true;
                }
            }
            return hasBoolNoArgs && hasVoidInt;
        });
        if (found == null && actionBarDesc != null) {
            for (DexScanner.MethodInfo am : scanner.getMethods(actionBarDesc)) {
                if (!am.isStatic && "V".equals(am.returnDesc) && am.paramDescs.length == 1) {
                    String cand = am.paramDescs[0];
                    if (!cand.startsWith("L") || cand.startsWith("Ljava/") || cand.startsWith("Landroid/")) continue;
                    List<DexScanner.MethodInfo> cm = scanner.getMethods(cand);
                    List<DexScanner.FieldInfo> cf = scanner.getFields(cand);
                    if (cm.size() <= 4 && cf.size() <= 3) {
                        boolean hasBoolNoArgs = false;
                        boolean hasVoidInt = false;
                        for (DexScanner.MethodInfo m : cm) {
                            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) hasBoolNoArgs = true;
                            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) hasVoidInt = true;
                        }
                        if (hasBoolNoArgs && hasVoidInt) {
                            return cand;
                        }
                    }
                }
            }
        }
        return found;
    }

    /**
     * Full-R8 fallback (e.g. Nekogram where R8 horizontally merges {@code ActionBarMenuOnItemClick}
     * into a shared base class and inlines {@code setActionBarMenuOnItemClick}):
     * traces {@code ActionBar -> ActionBarMenu (LinearLayout) -> onItemClick(int) -> actionBar.cbField.onItemClick(int)}.
     * Returns {@code {abMenuClickDesc, cbFieldName, onItemClickMethodName}} or {@code null}.
     */
    public static String[] findActionBarMenuOnItemClickViaMenu(DexScanner scanner, String actionBarDesc) {
        if (scanner == null || actionBarDesc == null) return null;
        Set<String> seenMenus = new HashSet<>();
        for (DexScanner.FieldInfo abField : scanner.getFields(actionBarDesc)) {
            if (abField.isStatic) continue;
            String menuDesc = abField.typeDesc;
            if (!menuDesc.startsWith("L") || menuDesc.startsWith("Ljava/")
                    || menuDesc.startsWith("Landroid/") || menuDesc.startsWith("Landroidx/")) {
                continue;
            }
            if (!seenMenus.add(menuDesc)) continue;
            if (!scanner.isSubclassOf(menuDesc, "Landroid/widget/LinearLayout;")) continue;
            for (DexScanner.MethodInfo m : scanner.getMethods(menuDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"I".equals(m.paramDescs[0]) || m.getInsnsSize() > 25) {
                    continue;
                }
                List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                        menuDesc, m.name, m.paramDescs, actionBarDesc);
                List<DexScanner.MethodRef> calls = scanner.getCalledMethodsInMethod(
                        menuDesc, m.name, m.paramDescs, null);
                for (DexScanner.FieldInfo r : reads) {
                    if (r.isStatic || !r.typeDesc.startsWith("L")) continue;
                    for (DexScanner.MethodRef c : calls) {
                        if (r.typeDesc.equals(c.ownerDesc)
                                && "V".equals(c.returnDesc)
                                && c.paramDescs.length == 1
                                && "I".equals(c.paramDescs[0])) {
                            return new String[]{r.typeDesc, r.name, c.name};
                        }
                    }
                }
            }
        }
        return null;
    }

    public static String findChatMessageCell(DexScanner scanner, String msgObjDesc) {
        String found = scanner.findClassByPredicate("Lorg/telegram/ui/Cells/", (desc, fields, methods) ->
                fields.size() > 300 && methods.size() > 200);
        if (found != null) return found;
        found = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (fields.size() <= 250 || methods.size() <= 150) return false;
            if (desc.contains("$") || desc.startsWith("Landroidx/") || desc.startsWith("Landroid/")) return false;
            if (msgObjDesc == null) return scanner.isSubclassOf(desc, "Landroid/view/ViewGroup;")
                    || scanner.isSubclassOf(desc, "Landroid/view/View;");
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && msgObjDesc.equals(m.paramDescs[0]) && m.readsFieldNamed("date")) {
                    return true;
                }
            }
            return false;
        });
        if (found != null) return found;
        return scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (fields.size() <= 250 || methods.size() <= 150) return false;
            if (desc.contains("$") || desc.startsWith("Landroidx/") || desc.startsWith("Landroid/")) return false;
            if (msgObjDesc == null) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && msgObjDesc.equals(m.paramDescs[0]) && m.getInsnsSize() > 1000) {
                    return true;
                }
            }
            return false;
        });
    }

    private static DexScanner.MethodInfo findSettingCellFactoryOf(
            List<DexScanner.MethodInfo> methods, String desc, boolean requireComponentsPkg) {
        DexScanner.MethodInfo best6 = null;
        DexScanner.MethodInfo bestRef7 = null;
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic || desc.equals(m.returnDesc) || m.returnDesc == null) continue;
            boolean retOk = requireComponentsPkg
                    ? m.returnDesc.startsWith("Lorg/telegram/ui/Components/")
                    : (m.returnDesc.startsWith("L")
                        && !m.returnDesc.startsWith("Ljava/") && !m.returnDesc.startsWith("Landroid/"));
            if (!retOk) continue;
            if ((m.paramDescs.length != 7 && m.paramDescs.length != 6)
                    || !"I".equals(m.paramDescs[0]) || !"I".equals(m.paramDescs[1])
                    || !"I".equals(m.paramDescs[2]) || !"I".equals(m.paramDescs[3])
                    || !"Ljava/lang/CharSequence;".equals(m.paramDescs[4])
                    || !"Ljava/lang/CharSequence;".equals(m.paramDescs[5])) {
                continue;
            }
            if (m.paramDescs.length == 7) {
                if ("Ljava/lang/CharSequence;".equals(m.paramDescs[6])) {
                    return m;
                }
                if (bestRef7 == null && m.paramDescs[6] != null && m.paramDescs[6].startsWith("L")) {
                    bestRef7 = m;
                }
            } else if (best6 == null) {
                best6 = m;
            }
        }
        return best6 != null ? best6 : bestRef7;
    }

    public static void resolveSettingsClasses(MappingContext ctx, DexScanner scanner) {
        final String[] uItemDescHolder = new String[1];
        final String[] factoryOfName = new String[1];
        final String[][] factoryOfParams = new String[1][];
        final String[] factoryBindName = new String[1];

        String factoryDesc = scanner.findClassByPredicate("Lorg/telegram/ui/", (desc, fields, methods) -> {
            if (desc.contains("/Components/")) return false;
            DexScanner.MethodInfo matched = findSettingCellFactoryOf(methods, desc, true);
            if (matched != null) {
                uItemDescHolder[0] = matched.returnDesc;
                factoryOfName[0] = matched.name;
                factoryOfParams[0] = matched.paramDescs;
                return true;
            }
            return false;
        });
        if (factoryDesc == null) {
            factoryDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (desc.contains("/Components/") || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) return false;
                DexScanner.MethodInfo matched = findSettingCellFactoryOf(methods, desc, false);
                if (matched != null) {
                    uItemDescHolder[0] = matched.returnDesc;
                    factoryOfName[0] = matched.name;
                    factoryOfParams[0] = matched.paramDescs;
                    return true;
                }
                return false;
            });
        }

        if (factoryDesc == null || uItemDescHolder[0] == null) {
            // Classic-UI forks rebased on TG 13.4+ (e.g. Nullgram) still ship UItem without SettingsActivity
            String fallbackUItem = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/UItem;")
                    ? "Lorg/telegram/ui/Components/UItem;"
                    : scanner.findClassByStrings(null, null, "UItemFactory was not setuped: ");
            if (fallbackUItem != null) {
                ctx.addClass(ClassNames.UITEM, fallbackUItem);
                if (MappingContext.hasFieldNamed(scanner, fallbackUItem, "id")) ctx.addField("UItem", "id", "id");
                if (MappingContext.hasFieldNamed(scanner, fallbackUItem, "text")) ctx.addField("UItem", "text", "text");
                if (MappingContext.hasFieldNamed(scanner, fallbackUItem, "subtext")) ctx.addField("UItem", "subtext", "subtext");
            }
            return;
        }
        final String resolvedFactoryDesc = factoryDesc;
        String uItemDesc = uItemDescHolder[0];

        ctx.addClass("org.telegram.ui.SettingsActivity$SettingCell$Factory", factoryDesc);
        ctx.addMethod("SettingsActivity$SettingCell$Factory", "of", factoryOfName[0]);
        ctx.addClass(ClassNames.UITEM, uItemDesc);

        // Find bindView on Factory: (View, UItem, Z, ...) -> V
        String[] factoryBindParams = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(factoryDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 3
                    && "Landroid/view/View;".equals(m.paramDescs[0])
                    && uItemDesc.equals(m.paramDescs[1])
                    && "Z".equals(m.paramDescs[2])) {
                factoryBindName[0] = m.name;
                factoryBindParams = m.paramDescs;
                break;
            }
        }
        if (factoryBindName[0] != null) {
            ctx.addMethod("SettingsActivity$SettingCell$Factory", "bindView", factoryBindName[0]);
        }

        // Primary (Telegram 13.4+ R8-repackaged & standard): check covariant createView return type first
        // (avoids Java synthetic bridge collision on Telegraph), then fall back to createView <init> scan.
        String settingCellDesc = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(factoryDesc)) {
            if (m.isStatic || m.paramDescs.length < 1 || !"Landroid/content/Context;".equals(m.paramDescs[0])) {
                continue;
            }
            if (MappingContext.isViewSubclass(scanner, m.returnDesc)
                    && !scanner.getFields(m.returnDesc).isEmpty()) {
                settingCellDesc = m.returnDesc;
                break;
            }
        }
        if (settingCellDesc == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(factoryDesc)) {
                if (m.isStatic
                        || (!"Landroid/view/View;".equals(m.returnDesc) && !MappingContext.isViewSubclass(scanner, m.returnDesc))
                        || m.paramDescs.length < 1 || !"Landroid/content/Context;".equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        factoryDesc, m.name, m.paramDescs, null)) {
                    if ("<init>".equals(ref.name)
                            && MappingContext.isViewSubclass(scanner, ref.ownerDesc)
                            && !scanner.getFields(ref.ownerDesc).isEmpty()) {
                        settingCellDesc = ref.ownerDesc;
                        break;
                    }
                }
                if (settingCellDesc != null) break;
            }
        }
        // Fallback for nested Factory subclasses when createView delegates indirectly
        if (settingCellDesc == null) {
            int dollarIdx = factoryDesc.lastIndexOf('$');
            if (dollarIdx > 0) {
                String outerCand = factoryDesc.substring(0, dollarIdx) + ";";
                if (MappingContext.isViewSubclass(scanner, outerCand) && !scanner.getFields(outerCand).isEmpty()) {
                    settingCellDesc = outerCand;
                }
            }
        }
        if (settingCellDesc != null) {
            List<DexScanner.FieldInfo> cellFields = scanner.getFields(settingCellDesc);
            if (!cellFields.isEmpty()) {
                ctx.addClass(ClassNames.SETTINGS_ACTIVITY_SETTING_CELL, settingCellDesc);

                DexScanner.MethodInfo bestSet = null;
                int bestSetSize = -1;
                for (DexScanner.MethodInfo m : scanner.getMethods(settingCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 6
                            && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]) && "I".equals(m.paramDescs[2])
                            && "Ljava/lang/CharSequence;".equals(m.paramDescs[3])
                            && "Ljava/lang/CharSequence;".equals(m.paramDescs[4])) {
                        int sz = m.getInsnsSize();
                        if (sz > bestSetSize) {
                            bestSetSize = sz;
                            bestSet = m;
                        }
                    }
                }

                String iconField = null;
                if (bestSet != null) {
                    ctx.addMethod("SettingsActivity$SettingCell", "set", bestSet.name);
                    for (DexScanner.FieldInfo f : scanner.getReadInstanceFieldsInMethod(
                            settingCellDesc, bestSet.name, bestSet.paramDescs, settingCellDesc)) {
                        if (!f.isStatic && ("Landroid/widget/ImageView;".equals(f.typeDesc)
                                || scanner.isSubclassOf(f.typeDesc, "Landroid/widget/ImageView;"))) {
                            iconField = f.name;
                            break;
                        }
                    }
                }

                if (iconField == null && factoryBindName[0] != null && factoryBindParams != null) {
                    // When SettingCell#set is R8-inlined into Factory#bindView (e.g. iMe), read iconView directly there
                    for (DexScanner.FieldInfo f : scanner.getReadInstanceFieldsInMethod(
                            factoryDesc, factoryBindName[0], factoryBindParams, settingCellDesc)) {
                        if (!f.isStatic && ("Landroid/widget/ImageView;".equals(f.typeDesc)
                                || scanner.isSubclassOf(f.typeDesc, "Landroid/widget/ImageView;"))) {
                            iconField = f.name;
                            break;
                        }
                    }
                }
                if (iconField == null) {
                    String uniqueImgField = null;
                    int imgCount = 0;
                    for (DexScanner.FieldInfo f : cellFields) {
                        if (!f.isStatic && "Landroid/widget/ImageView;".equals(f.typeDesc)) {
                            if ("iconView".equals(f.name)) {
                                iconField = f.name;
                            }
                            uniqueImgField = f.name;
                            imgCount++;
                        }
                    }
                    if (iconField == null && imgCount == 1) {
                        iconField = uniqueImgField;
                    }
                }
                if (iconField != null) {
                    ctx.addField("SettingsActivity$SettingCell", "iconView", iconField);
                }

                String titleField = MappingContext.hasFieldNamed(scanner, settingCellDesc, "titleView")
                        ? "titleView" : null;
                if (titleField == null && bestSet != null) {
                    for (DexScanner.FieldInfo f : scanner.getReadInstanceFieldsInMethod(
                            settingCellDesc, bestSet.name, bestSet.paramDescs, settingCellDesc)) {
                        if (!f.isStatic && ("Landroid/widget/TextView;".equals(f.typeDesc)
                                || scanner.isSubclassOf(f.typeDesc, "Landroid/widget/TextView;"))) {
                            titleField = f.name;
                            break;
                        }
                    }
                }
                if (titleField == null && factoryBindName[0] != null && factoryBindParams != null) {
                    for (DexScanner.FieldInfo f : scanner.getReadInstanceFieldsInMethod(
                            factoryDesc, factoryBindName[0], factoryBindParams, settingCellDesc)) {
                        if (!f.isStatic && ("Landroid/widget/TextView;".equals(f.typeDesc)
                                || scanner.isSubclassOf(f.typeDesc, "Landroid/widget/TextView;"))) {
                            titleField = f.name;
                            break;
                        }
                    }
                }
                if (titleField == null) {
                    for (DexScanner.FieldInfo f : cellFields) {
                        if (!f.isStatic && ("Landroid/widget/TextView;".equals(f.typeDesc)
                                || scanner.isSubclassOf(f.typeDesc, "Landroid/widget/TextView;"))) {
                            titleField = f.name;
                            break;
                        }
                    }
                }
                if (titleField != null) {
                    ctx.addField("SettingsActivity$SettingCell", "titleView", titleField);
                }
            }
        }

        // Resolve UItem fields: exact field names first, then Factory static->UItem overloads (largest first)
        String firstInt = MappingContext.hasFieldNamed(scanner, uItemDesc, "id") ? "id" : null;
        String cs1 = MappingContext.hasFieldNamed(scanner, uItemDesc, "text") ? "text" : null;
        String cs2 = MappingContext.hasFieldNamed(scanner, uItemDesc, "subtext") ? "subtext" : null;
        if (firstInt == null || cs1 == null || cs2 == null) {
            List<DexScanner.MethodInfo> ofOverloads = new ArrayList<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(factoryDesc)) {
                if (m.isStatic && uItemDesc.equals(m.returnDesc)) {
                    ofOverloads.add(m);
                }
            }
            ofOverloads.sort((a, b) -> Integer.compare(b.paramDescs.length, a.paramDescs.length));
            for (DexScanner.MethodInfo m : ofOverloads) {
                for (DexScanner.FieldInfo f : scanner.getWrittenFieldsInMethod(factoryDesc, m.name, m.paramDescs, uItemDesc)) {
                    if ("I".equals(f.typeDesc) && firstInt == null) {
                        firstInt = f.name;
                    } else if ("Ljava/lang/CharSequence;".equals(f.typeDesc)) {
                        if (cs1 == null) cs1 = f.name;
                        else if (cs2 == null && !f.name.equals(cs1)) cs2 = f.name;
                    }
                }
                if (firstInt != null && cs1 != null && cs2 != null) break;
            }
        }
        if (firstInt != null) ctx.addField("UItem", "id", firstInt);
        if (cs1 != null) ctx.addField("UItem", "text", cs1);
        if (cs2 != null) ctx.addField("UItem", "subtext", cs2);

        // Find SettingsActivity by ranking top-level classes by total calls to Factory returning UItem in ArrayList methods
        final String[] bestSettingsDesc = new String[1];
        final String[] bestFillName = new String[1];
        final int[] bestCallScore = new int[]{0};

        scanSettingsActivityCandidates(
                scanner, "Lorg/telegram/ui/", resolvedFactoryDesc, uItemDesc, false,
                bestSettingsDesc, bestFillName, bestCallScore);

        if ((bestSettingsDesc[0] == null || bestCallScore[0] < 15)
                && !MappingContext.hasClass(scanner, "Lorg/telegram/ui/SettingsActivity;")) {
            scanSettingsActivityCandidates(
                    scanner, null, resolvedFactoryDesc, uItemDesc, true,
                    bestSettingsDesc, bestFillName, bestCallScore);
        }

        if (bestSettingsDesc[0] != null && bestCallScore[0] >= 15) {
            String settingsDesc = bestSettingsDesc[0];
            ctx.addClass("org.telegram.ui.SettingsActivity", settingsDesc);
            if (bestFillName[0] != null) {
                ctx.addMethod("SettingsActivity", "fillItems", bestFillName[0]);
            }

            DexScanner.MethodInfo bestClick = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(settingsDesc)) {
                if (!"V".equals(m.returnDesc) || m.codeOff == 0) continue;
                if (m.paramDescs.length < 1 || m.paramDescs.length > 5) continue;
                boolean takesUItem = false;
                for (String p : m.paramDescs) {
                    if (uItemDesc.equals(p)) {
                        takesUItem = true;
                        break;
                    }
                }
                if (!takesUItem) continue;
                if ("onClick".equals(m.name)) {
                    bestClick = m;
                    break;
                }
                if (bestClick == null || m.getInsnsSize() > bestClick.getInsnsSize()) {
                    bestClick = m;
                }
            }
            if (bestClick != null) {
                ctx.addMethod("SettingsActivity", "onClick", bestClick.name);
            }
        } else {
            // Fallback for R8-inlined SettingsActivity lambdas (e.g. Nekogram root-repackaged lambdas)
            final String[] lambdaClass = new String[1];
            final String[] lambdaMethod = new String[1];
            final int[] lambdaScore = new int[]{0};
            final String finalFactoryDesc = factoryDesc;
            scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (desc.equals(finalFactoryDesc) || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) {
                    return false;
                }
                for (DexScanner.MethodInfo m : methods) {
                    if (m.codeOff == 0) continue;
                    int callCount = 0;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, finalFactoryDesc)) {
                        if (uItemDesc.equals(mr.returnDesc)) {
                            callCount++;
                        }
                    }
                    if (callCount > lambdaScore[0]) {
                        lambdaScore[0] = callCount;
                        lambdaClass[0] = desc;
                        lambdaMethod[0] = m.name;
                    }
                }
                return false;
            });

            if (lambdaClass[0] != null && lambdaScore[0] >= 15) {
                String directSettingsDesc = "Lorg/telegram/ui/SettingsActivity;";
                String realSettingsDesc = MappingContext.hasClass(scanner, directSettingsDesc)
                        ? directSettingsDesc : null;
                if (realSettingsDesc == null) {
                    String baseFragmentDesc = ctx.resolvedDescOrRaw(ClassNames.BASE_FRAGMENT);
                    for (DexScanner.FieldInfo f : scanner.getFields(lambdaClass[0])) {
                        if (!f.isStatic && f.typeDesc != null
                                && !f.typeDesc.equals(baseFragmentDesc)
                                && scanner.isSubclassOf(f.typeDesc, baseFragmentDesc)) {
                            realSettingsDesc = f.typeDesc;
                            break;
                        }
                    }
                }
                if (realSettingsDesc != null) {
                    ctx.addClass(ClassNames.SETTINGS_ACTIVITY, realSettingsDesc);
                }
                ctx.addClass("org.telegram.ui.SettingsActivity$FillItemsLambda", lambdaClass[0]);
                ctx.addMethod("SettingsActivity$FillItemsLambda", "fillItems", lambdaMethod[0]);

                if (realSettingsDesc != null) {
                    Set<String> clickCandidates = new HashSet<>();
                    for (DexScanner.MethodInfo m : scanner.getMethods(realSettingsDesc)) {
                        if (m.codeOff == 0) continue;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(realSettingsDesc, m.name, m.paramDescs, null)) {
                            if ("<init>".equals(mr.name) && mr.paramDescs.length == 1
                                    && realSettingsDesc.equals(mr.paramDescs[0])
                                    && !mr.ownerDesc.equals(realSettingsDesc)) {
                                clickCandidates.add(mr.ownerDesc);
                            }
                        }
                    }
                    String bestClickCls = null;
                    DexScanner.MethodInfo bestClickMeth = null;
                    for (String cand : clickCandidates) {
                        for (DexScanner.MethodInfo cm : scanner.getMethods(cand)) {
                            if (!cm.isStatic && "V".equals(cm.returnDesc) && cm.paramDescs.length == 5
                                    && cm.getInsnsSize() > 100) {
                                if (bestClickMeth == null || cm.getInsnsSize() > bestClickMeth.getInsnsSize()) {
                                    bestClickMeth = cm;
                                    bestClickCls = cand;
                                }
                            }
                        }
                    }
                    if (bestClickCls != null && bestClickMeth != null) {
                        ctx.addClass("org.telegram.ui.SettingsActivity$OnClickLambda", bestClickCls);
                        ctx.addMethod("SettingsActivity$OnClickLambda", "onClick", bestClickMeth.name);
                    }
                }
            }
        }
    }

    private static void scanSettingsActivityCandidates(
            DexScanner scanner, String pkgPrefix, String resolvedFactoryDesc, String uItemDesc,
            boolean requireSuperNotObject, String[] bestSettingsDesc, String[] bestFillName,
            int[] bestCallScore) {
        scanner.findClassByPredicate(pkgPrefix, (desc, fields, methods) -> {
            if (desc.equals(resolvedFactoryDesc) || desc.contains("$")
                    || desc.contains("/Components/") || desc.contains("/Cells/")
                    || desc.startsWith("Ljava/") || desc.startsWith("Landroid/") || desc.startsWith("Landroidx/")) {
                return false;
            }
            if (requireSuperNotObject && "Ljava/lang/Object;".equals(scanner.getSuperClass(desc))) {
                return false;
            }
            int totalCalls = 0;
            String localBestFill = null;
            int localBestFillCalls = 0;
            for (DexScanner.MethodInfo m : methods) {
                if (m.codeOff == 0) continue;
                boolean hasArrayList = false;
                for (String p : m.paramDescs) {
                    if ("Ljava/util/ArrayList;".equals(p)) {
                        hasArrayList = true;
                        break;
                    }
                }
                if (!hasArrayList) continue;
                int callCount = 0;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(desc, m.name, m.paramDescs, resolvedFactoryDesc)) {
                    if (uItemDesc.equals(mr.returnDesc)) {
                        callCount++;
                    }
                }
                if (callCount > 0) {
                    totalCalls += callCount;
                    if (callCount > localBestFillCalls) {
                        localBestFillCalls = callCount;
                        localBestFill = m.name;
                    }
                }
            }
            if (totalCalls > bestCallScore[0]) {
                bestCallScore[0] = totalCalls;
                bestSettingsDesc[0] = desc;
                bestFillName[0] = localBestFill;
            }
            return false;
        });
    }

    public static void resolveDrawerClasses(MappingContext ctx, DexScanner scanner, String launchActDesc) {
        String dlaDesc = "Lorg/telegram/ui/Adapters/DrawerLayoutAdapter;";
        String dlcDesc = "Lorg/telegram/ui/ActionBar/DrawerLayoutContainer;";
        String itemDesc = "Lorg/telegram/ui/Adapters/DrawerLayoutAdapter$Item;";
        final boolean hasRawItem = MappingContext.hasClass(scanner, itemDesc);

        if (!MappingContext.hasClass(scanner, dlaDesc) && launchActDesc != null) {
            String rvAdapterDesc = ctx.resolvedDescOrRaw(ClassNames.RECYCLER_VIEW_ADAPTER);
            String recoveredDla = null;
            String recoveredDlc = MappingContext.hasClass(scanner, dlcDesc) ? dlcDesc : null;
            for (DexScanner.FieldInfo f : scanner.getFields(launchActDesc)) {
                if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
                if (recoveredDla == null && scanner.isSubclassOf(f.typeDesc, rvAdapterDesc)) {
                    for (DexScanner.MethodInfo dm : scanner.getMethods(f.typeDesc)) {
                        if (dm.codeOff == 0) continue;
                        if (dm.usesString("NewGroup") || dm.usesString("SavedMessages")) {
                            recoveredDla = f.typeDesc;
                            break;
                        }
                        if (hasRawItem) {
                            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                    f.typeDesc, dm.name, dm.paramDescs, itemDesc)) {
                                if ("<init>".equals(ref.name)) {
                                    recoveredDla = f.typeDesc;
                                    break;
                                }
                            }
                            if (recoveredDla != null) break;
                        }
                    }
                } else if (recoveredDlc == null && scanner.isSubclassOf(f.typeDesc, "Landroid/widget/FrameLayout;")) {
                    for (DexScanner.MethodInfo dm : scanner.getMethods(f.typeDesc)) {
                        if (!dm.isStatic && "V".equals(dm.returnDesc) && dm.paramDescs.length == 2
                                && "Z".equals(dm.paramDescs[0]) && "Z".equals(dm.paramDescs[1])
                                && ("setAllowOpenDrawer".equals(dm.name) || dm.getInsnsSize() > 15)) {
                            recoveredDlc = f.typeDesc;
                            break;
                        }
                    }
                }
            }
            // Fallback when R8 also renamed DrawerLayoutAdapter$Item: match adapter constructing a drawer item
            // (has an (int, CharSequence/String, int) or (int, int, CharSequence/String) ctor + View$OnClickListener field).
            if (recoveredDla == null) {
                for (DexScanner.FieldInfo f : scanner.getFields(launchActDesc)) {
                    if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")) continue;
                    if (!scanner.isSubclassOf(f.typeDesc, rvAdapterDesc)) continue;
                    String detectedItem = findConstructedDrawerItemDesc(scanner, f.typeDesc);
                    if (detectedItem != null) {
                        recoveredDla = f.typeDesc;
                        itemDesc = detectedItem;
                        break;
                    }
                }
            }
            if (recoveredDla != null) dlaDesc = recoveredDla;
            if (recoveredDlc != null) dlcDesc = recoveredDlc;
        }
        if (!MappingContext.hasClass(scanner, dlaDesc)) {
            if (launchActDesc != null && MappingContext.hasClass(scanner, dlcDesc)) {
                String dlcField = MappingContext.hasFieldNamed(scanner, launchActDesc, "drawerLayoutContainer")
                        ? "drawerLayoutContainer"
                        : scanner.findSingleField(launchActDesc, false, dlcDesc);
                if (dlcField != null) {
                    ctx.addField("LaunchActivity", "drawerLayoutContainer", dlcField);
                }
            }
            return;
        }
        ctx.addClass(ClassNames.DRAWER_LAYOUT_ADAPTER, dlaDesc);

        if (!MappingContext.hasClass(scanner, itemDesc)) {
            String detectedItem = findConstructedDrawerItemDesc(scanner, dlaDesc);
            if (detectedItem != null) {
                itemDesc = detectedItem;
            }
        }
        boolean hasItemClass = MappingContext.hasClass(scanner, itemDesc);
        if (hasItemClass) {
            ctx.addClass("org.telegram.ui.Adapters.DrawerLayoutAdapter$Item", itemDesc);
        }

        // LaunchActivity fields: drawerLayoutAdapter and drawerLayoutContainer
        if (launchActDesc != null) {
            String dlaField = MappingContext.hasFieldNamed(scanner, launchActDesc, "drawerLayoutAdapter")
                    ? "drawerLayoutAdapter"
                    : scanner.findSingleField(launchActDesc, false, dlaDesc);
            if (dlaField != null) {
                ctx.addField("LaunchActivity", "drawerLayoutAdapter", dlaField);
            }
            String dlcField = MappingContext.hasFieldNamed(scanner, launchActDesc, "drawerLayoutContainer")
                    ? "drawerLayoutContainer"
                    : scanner.findSingleField(launchActDesc, false, dlcDesc);
            if (dlcField != null) {
                ctx.addField("LaunchActivity", "drawerLayoutContainer", dlcField);
            }
        }

        String resetItemsMethod = null;
        if (MappingContext.hasMethodNamed(scanner, dlaDesc, "resetItems")) {
            resetItemsMethod = "resetItems";
        } else if (hasItemClass) {
            for (DexScanner.MethodInfo m : scanner.getMethods(dlaDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0
                        || m.getInsnsSize() < 80) {
                    continue;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dlaDesc, m.name, m.paramDescs, itemDesc)) {
                    if ("<init>".equals(ref.name)) {
                        resetItemsMethod = m.name;
                        break;
                    }
                }
                if (resetItemsMethod != null) break;
            }
        }
        if (resetItemsMethod != null) {
            ctx.addMethod("DrawerLayoutAdapter", "resetItems", resetItemsMethod);
        }

        // Resolve drawer item click handler: either directly on LaunchActivity or inside an R8 synthetic lambda
        // holding LaunchActivity with 4 params {View, int, float, float} in any R8-reordered permutation.
        String clickOwnerDesc = null;
        DexScanner.MethodInfo drawerClickHandler = null;
        String clickCalledGetId = null;
        if (launchActDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && isDrawerClickParamSignature(m.paramDescs)) {
                    String calledId = findCalledDlaGetId(scanner, launchActDesc, m, dlaDesc);
                    if (calledId != null) {
                        clickOwnerDesc = launchActDesc;
                        drawerClickHandler = m;
                        clickCalledGetId = calledId;
                        break;
                    }
                    if (drawerClickHandler == null) {
                        clickOwnerDesc = launchActDesc;
                        drawerClickHandler = m;
                    }
                }
            }
            if (clickCalledGetId == null) {
                final String finalDlaDesc = dlaDesc;
                final String finalLaunchDesc = launchActDesc;
                final String[] bestOwner = new String[1];
                final DexScanner.MethodInfo[] bestMethod = new DexScanner.MethodInfo[1];
                final String[] bestGetId = new String[1];
                scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    if (desc.equals(finalLaunchDesc) || desc.startsWith("Ljava/")
                            || desc.startsWith("Landroid/") || desc.startsWith("Landroidx/")) {
                        return false;
                    }
                    boolean holdsLaunch = false;
                    for (DexScanner.FieldInfo f : fields) {
                        if (!f.isStatic && finalLaunchDesc.equals(f.typeDesc)) {
                            holdsLaunch = true;
                            break;
                        }
                    }
                    if (!holdsLaunch) return false;
                    for (DexScanner.MethodInfo m : methods) {
                        if (m.codeOff == 0 || m.isStatic || !"V".equals(m.returnDesc)) continue;
                        if (!isDrawerClickParamSignature(m.paramDescs)) continue;
                        String calledId = findCalledDlaGetId(scanner, desc, m, finalDlaDesc);
                        if (calledId != null) {
                            if (bestMethod[0] == null || m.getInsnsSize() > bestMethod[0].getInsnsSize()) {
                                bestOwner[0] = desc;
                                bestMethod[0] = m;
                                bestGetId[0] = calledId;
                            }
                        }
                    }
                    return false;
                });
                if (bestOwner[0] != null && bestMethod[0] != null) {
                    clickOwnerDesc = bestOwner[0];
                    drawerClickHandler = bestMethod[0];
                    clickCalledGetId = bestGetId[0];
                }
            }
        }
        if (clickOwnerDesc != null && drawerClickHandler != null) {
            if (clickOwnerDesc.equals(launchActDesc)) {
                ctx.addMethod("LaunchActivity", "drawerItemClick", drawerClickHandler.name);
            } else {
                ctx.addClass("org.telegram.ui.LaunchActivity$DrawerClickLambda", clickOwnerDesc);
                ctx.addMethod("LaunchActivity$DrawerClickLambda", "onItemClick", drawerClickHandler.name);
            }
        }

        String getIdMethod = null;
        if (MappingContext.hasMethodNamed(scanner, dlaDesc, "getId")) {
            getIdMethod = "getId";
        } else if (clickCalledGetId != null) {
            getIdMethod = clickCalledGetId;
        } else if (clickOwnerDesc != null && drawerClickHandler != null) {
            getIdMethod = findCalledDlaGetId(scanner, clickOwnerDesc, drawerClickHandler, dlaDesc);
        }
        if (getIdMethod != null) {
            ctx.addMethod("DrawerLayoutAdapter", "getId", getIdMethod);
        }

        String closeDrawerMethod = null;
        if (MappingContext.hasMethodNamed(scanner, dlcDesc, "closeDrawer")) {
            closeDrawerMethod = "closeDrawer";
        } else if (clickOwnerDesc != null && drawerClickHandler != null) {
            Map<String, Integer> dlcCallCounts = new HashMap<>();
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    clickOwnerDesc, drawerClickHandler.name, drawerClickHandler.paramDescs, dlcDesc)) {
                if ("V".equals(ref.returnDesc)
                        && (ref.paramDescs.length == 0
                        || (ref.paramDescs.length == 1 && "Z".equals(ref.paramDescs[0])))) {
                    dlcCallCounts.merge(ref.name, 1, Integer::sum);
                }
            }
            int bestCount = 0;
            for (Map.Entry<String, Integer> e : dlcCallCounts.entrySet()) {
                if (e.getValue() > bestCount) {
                    bestCount = e.getValue();
                    closeDrawerMethod = e.getKey();
                }
            }
        }
        if (closeDrawerMethod != null) {
            ctx.addMethod("DrawerLayoutContainer", "closeDrawer", closeDrawerMethod);
        }

        String itemsField = null;
        if (MappingContext.hasFieldNamed(scanner, dlaDesc, "items")) {
            itemsField = "items";
        } else if (getIdMethod != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    dlaDesc, getIdMethod, new String[]{"I"}, dlaDesc)) {
                if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                    itemsField = rf.name;
                    break;
                }
            }
        }
        if (itemsField != null) {
            ctx.addField("DrawerLayoutAdapter", "items", itemsField);
        }

        if (hasItemClass) {
            String itemIdField = MappingContext.hasFieldNamed(scanner, itemDesc, "id") ? "id" : null;
            if (itemIdField == null && getIdMethod != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        dlaDesc, getIdMethod, new String[]{"I"}, itemDesc)) {
                    if ("I".equals(rf.typeDesc)) {
                        itemIdField = rf.name;
                        break;
                    }
                }
            }
            if (itemIdField != null) {
                ctx.addField("DrawerLayoutAdapter$Item", "id", itemIdField);
            }
        }
    }

    private static boolean isDrawerClickParamSignature(String[] paramDescs) {
        if (paramDescs == null || paramDescs.length != 4) return false;
        int views = 0, ints = 0, floats = 0;
        for (String p : paramDescs) {
            if ("Landroid/view/View;".equals(p)) views++;
            else if ("I".equals(p)) ints++;
            else if ("F".equals(p)) floats++;
            else return false;
        }
        return views == 1 && ints == 1 && floats == 2;
    }

    private static String findCalledDlaGetId(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo method, String dlaDesc) {
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                ownerDesc, method.name, method.paramDescs, dlaDesc)) {
            if ("I".equals(ref.returnDesc) && ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0])) {
                return ref.name;
            }
        }
        return null;
    }

    private static String findConstructedDrawerItemDesc(DexScanner scanner, String adapterDesc) {
        for (DexScanner.MethodInfo dm : scanner.getMethods(adapterDesc)) {
            if (dm.codeOff == 0 || dm.isStatic || !"V".equals(dm.returnDesc)
                    || dm.paramDescs.length != 0 || dm.getInsnsSize() < 80) {
                continue;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    adapterDesc, dm.name, dm.paramDescs, null)) {
                if (!"<init>".equals(ref.name) || ref.paramDescs.length != 3) continue;
                int ints = 0, strs = 0;
                for (String p : ref.paramDescs) {
                    if ("I".equals(p)) ints++;
                    else if ("Ljava/lang/String;".equals(p) || "Ljava/lang/CharSequence;".equals(p)) strs++;
                }
                if (ints != 2 || strs != 1) continue;
                boolean hasClickListener = false;
                for (DexScanner.FieldInfo fi : scanner.getFields(ref.ownerDesc)) {
                    if (!fi.isStatic && "Landroid/view/View$OnClickListener;".equals(fi.typeDesc)) {
                        hasClickListener = true;
                        break;
                    }
                }
                if (hasClickListener) {
                    return ref.ownerDesc;
                }
            }
        }
        return null;
    }

    public static String findTheme(DexScanner scanner) {
        DexScanner.ClassPredicate pred = (desc, fields, methods) -> {
            int staticInts = 0;
            int staticTextPaints = 0;
            int staticPaints = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (f.isStatic) {
                    if ("I".equals(f.typeDesc)) staticInts++;
                    else if ("Landroid/text/TextPaint;".equals(f.typeDesc)) staticTextPaints++;
                    else if ("Landroid/graphics/Paint;".equals(f.typeDesc)) staticPaints++;
                }
            }
            return staticInts > 200 && (staticTextPaints >= 5 || staticPaints >= 10);
        };
        String found = scanner.findClassByPredicate("Lorg/telegram/ui/ActionBar/", pred);
        return found != null ? found : scanner.findClassByPredicate(null, pred);
    }

    public static String findIsCurrentThemeDark(
            DexScanner scanner, String themeDesc, String themeInfoDesc, String infoIsDark) {
        String bestPrimary = null;
        int bestPrimarySize = Integer.MAX_VALUE;
        String bestFieldMatch = null;
        int bestFieldSize = Integer.MAX_VALUE;
        String bestFallback = null;
        int bestFallbackSize = 0;

        String[] noArgs = new String[0];
        for (DexScanner.MethodInfo m : scanner.getMethods(themeDesc)) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0 || m.codeOff == 0) {
                continue;
            }
            int insns = m.getInsnsSize();
            boolean hasXor = scanner.methodHasOpcode(themeDesc, m.name, noArgs, 0x97, 0xb7, 0xd7, 0xdf);

            if (themeInfoDesc != null && infoIsDark != null && !hasXor) {
                boolean callsInfoIsDark = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(themeDesc, m.name, noArgs, themeInfoDesc)) {
                    if (infoIsDark.equals(ref.name) && ref.paramDescs.length == 0 && "Z".equals(ref.returnDesc)) {
                        callsInfoIsDark = true;
                        break;
                    }
                }
                if (callsInfoIsDark && insns < bestPrimarySize) {
                    bestPrimarySize = insns;
                    bestPrimary = m.name;
                }
            }

            if (hasXor || !scanner.getCalledMethodsInMethod(themeDesc, m.name, noArgs, "Ljava/lang/System;").isEmpty()) {
                continue;
            }
            if (themeInfoDesc != null) {
                boolean readsThemeInfo = false;
                for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(themeDesc, m.name, noArgs, themeDesc)) {
                    if (themeInfoDesc.equals(rf.typeDesc)) {
                        readsThemeInfo = true;
                        break;
                    }
                }
                if (readsThemeInfo && insns < bestFieldSize) {
                    bestFieldSize = insns;
                    bestFieldMatch = m.name;
                }
            }
            if (insns > bestFallbackSize) {
                bestFallbackSize = insns;
                bestFallback = m.name;
            }
        }
        if (bestPrimary != null) return bestPrimary;
        if (bestFieldMatch != null) return bestFieldMatch;
        return bestFallback;
    }

    public static void resolveRecyclerView(MappingContext ctx, DexScanner scanner) {
        String rvDesc = "Landroidx/recyclerview/widget/RecyclerView;";
        if (!MappingContext.hasClass(scanner, rvDesc)) {
            rvDesc = scanner.findClassByStrings(null, "Landroid/view/ViewGroup;",
                    "No adapter attached; skipping layout");
        }
        if (rvDesc == null) return;
        ctx.addClass("androidx.recyclerview.widget.RecyclerView", rvDesc);

        String scrollToPos = scanner.findMethodByString(rvDesc,
                "Cannot scroll to position a LayoutManager set. Call setLayoutManager with a non-null argument.",
                false, "V", "I");
        ctx.addMethod("RecyclerView", "scrollToPosition", scrollToPos);

        // mLayout & LayoutManager descriptor
        String lmDesc = null;
        String mLayoutField = null;
        DexScanner.MethodInfo setLmMethod = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(rvDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1) continue;
            String p0 = m.paramDescs[0];
            if (!p0.startsWith("L") || p0.startsWith("Ljava/") || p0.startsWith("Landroid/")) continue;
            if ("setLayoutManager".equals(m.name)
                    || m.usesString("LayoutManager ")
                    || m.usesString(" is already attached to a RecyclerView:")) {
                setLmMethod = m;
                lmDesc = p0;
                break;
            }
        }
        if (setLmMethod != null && lmDesc != null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    rvDesc, setLmMethod.name, setLmMethod.paramDescs, rvDesc)) {
                if (lmDesc.equals(wf.typeDesc)) {
                    mLayoutField = wf.name;
                    break;
                }
            }
        }
        ctx.addField("RecyclerView", "mLayout", mLayoutField);

        // LinearLayoutManager & scrollToPositionWithOffset (supports R8 vertical merge into LayoutManager)
        String llmDesc = "Landroidx/recyclerview/widget/LinearLayoutManager;";
        if (!MappingContext.hasClass(scanner, llmDesc) && lmDesc != null) {
            llmDesc = scanner.findClassByStrings(null, lmDesc, "invalid orientation:");
            if (llmDesc == null && scanner.findMethodByString(lmDesc, "invalid orientation:", false, "V", "I") != null) {
                llmDesc = lmDesc;
            }
        }
        if (llmDesc != null) {
            ctx.addClass("androidx.recyclerview.widget.LinearLayoutManager", llmDesc);
            String scrollWithOffset = null;
            DexScanner.MethodInfo smallestTwoInt = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(llmDesc)) {
                if (m.isStatic || m.name.startsWith("<") || m.name.startsWith("lambda$")) continue;
                if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])) {
                    if ("scrollToPositionWithOffset".equals(m.name)) {
                        scrollWithOffset = m.name;
                        break;
                    }
                    int sz = m.getInsnsSize();
                    if (sz > 0 && sz <= 25 && (smallestTwoInt == null || sz < smallestTwoInt.getInsnsSize())) {
                        smallestTwoInt = m;
                    }
                }
            }
            if (scrollWithOffset == null && smallestTwoInt != null) {
                scrollWithOffset = smallestTwoInt.name;
            }
            ctx.addMethod("LinearLayoutManager", "scrollToPositionWithOffset", scrollWithOffset);
        }

        // mAdapter & RecyclerView$Adapter#getItemCount
        String mAdapterField = null;
        String adapterDesc = null;
        String getItemCountMethod = null;
        for (DexScanner.FieldInfo f : scanner.getFields(rvDesc)) {
            if (!f.isStatic && "mAdapter".equals(f.name)) {
                mAdapterField = f.name;
                adapterDesc = f.typeDesc;
                break;
            }
        }
        if (adapterDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(adapterDesc)) {
                if (!m.isStatic && "getItemCount".equals(m.name)
                        && "I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    getItemCountMethod = m.name;
                    break;
                }
            }
        }
        if (mAdapterField == null || getItemCountMethod == null) {
            for (DexScanner.FieldInfo f : scanner.getFields(rvDesc)) {
                if (f.isStatic) continue;
                String ft = f.typeDesc;
                if (ft == null || !ft.startsWith("L") || ft.startsWith("Ljava/") || ft.startsWith("Landroid/")) continue;
                if (ft.equals(lmDesc)) continue;
                if (!"Ljava/lang/Object;".equals(scanner.getSuperClass(ft))) continue;
                String abstractIntName = null;
                int abstractIntCount = 0;
                boolean hasCreateVh = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(ft)) {
                    if (m.isStatic || m.codeOff != 0) continue;
                    if ("I".equals(m.returnDesc) && m.paramDescs.length == 0) {
                        abstractIntName = m.name;
                        abstractIntCount++;
                    } else if (m.paramDescs.length == 2
                            && "Landroid/view/ViewGroup;".equals(m.paramDescs[0])
                            && "I".equals(m.paramDescs[1])
                            && m.returnDesc != null && m.returnDesc.startsWith("L")) {
                        hasCreateVh = true;
                    }
                }
                if (hasCreateVh && abstractIntCount == 1 && abstractIntName != null) {
                    mAdapterField = f.name;
                    adapterDesc = ft;
                    getItemCountMethod = abstractIntName;
                    break;
                }
            }
        }
        if (adapterDesc == null) {
            for (DexScanner.FieldInfo f : scanner.getFields(rvDesc)) {
                if (f.isStatic) continue;
                String ft = f.typeDesc;
                if (ft == null || !ft.startsWith("L") || ft.startsWith("Ljava/") || ft.startsWith("Landroid/")) continue;
                if (ft.equals(lmDesc)) continue;
                if (!"Ljava/lang/Object;".equals(scanner.getSuperClass(ft))) continue;
                boolean hasObservableField = false;
                for (DexScanner.FieldInfo af : scanner.getFields(ft)) {
                    if (!af.isStatic && af.typeDesc != null
                            && scanner.isSubclassOf(af.typeDesc, "Landroid/database/Observable;")) {
                        hasObservableField = true;
                        break;
                    }
                }
                if (!hasObservableField) continue;
                boolean hasCreateVh = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(ft)) {
                    if (m.isStatic) continue;
                    if (m.paramDescs.length == 2
                            && "Landroid/view/ViewGroup;".equals(m.paramDescs[0])
                            && "I".equals(m.paramDescs[1])
                            && m.returnDesc != null && m.returnDesc.startsWith("L")) {
                        hasCreateVh = true;
                        break;
                    }
                }
                if (hasCreateVh) {
                    if (mAdapterField == null) {
                        mAdapterField = f.name;
                    }
                    adapterDesc = ft;
                    break;
                }
            }
        }
        if (adapterDesc != null && getItemCountMethod == null) {
            Set<String> zeroArgInts = new HashSet<>();
            for (DexScanner.MethodInfo am : scanner.getMethods(adapterDesc)) {
                if (!am.isStatic && "I".equals(am.returnDesc) && am.paramDescs.length == 0) {
                    zeroArgInts.add(am.name);
                }
            }
            if (!zeroArgInts.isEmpty()) {
                Map<String, Integer> rvCalls = new HashMap<>();
                for (DexScanner.MethodInfo rm : scanner.getMethods(rvDesc)) {
                    if (rm.codeOff == 0) continue;
                    for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(rvDesc, rm.name, rm.paramDescs, adapterDesc)) {
                        if ("I".equals(mr.returnDesc) && mr.paramDescs.length == 0 && zeroArgInts.contains(mr.name)) {
                            rvCalls.put(mr.name, rvCalls.getOrDefault(mr.name, 0) + 1);
                        }
                    }
                }
                int bestItemCountCalls = 0;
                for (Map.Entry<String, Integer> e : rvCalls.entrySet()) {
                    if (e.getValue() > bestItemCountCalls) {
                        bestItemCountCalls = e.getValue();
                        getItemCountMethod = e.getKey();
                    }
                }
            }
        }
        ctx.addField("RecyclerView", "mAdapter", mAdapterField);
        if (adapterDesc != null) {
            ctx.addClass(ClassNames.RECYCLER_VIEW_ADAPTER, adapterDesc);
        }
        ctx.addMethod("RecyclerView$Adapter", "getItemCount", getItemCountMethod);

        if (adapterDesc != null) {
            String notifyMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(adapterDesc)) {
                if (!m.isStatic && "notifyDataSetChanged".equals(m.name)
                        && "V".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    notifyMethod = m.name;
                    break;
                }
            }
            if (notifyMethod == null) {
                String observableField = null;
                for (DexScanner.FieldInfo f : scanner.getFields(adapterDesc)) {
                    if (!f.isStatic && f.typeDesc != null
                            && scanner.isSubclassOf(f.typeDesc, "Landroid/database/Observable;")) {
                        observableField = f.name;
                        break;
                    }
                }
                String uniqueObs = null;
                boolean multiObs = false;
                for (DexScanner.MethodInfo m : scanner.getMethods(adapterDesc)) {
                    if (m.isStatic || m.codeOff == 0
                            || m.name.startsWith("<") || m.name.startsWith("lambda$")) {
                        continue;
                    }
                    if (!"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                    int sz = m.getInsnsSize();
                    if (sz <= 0 || sz > 10) continue;
                    if (observableField != null && m.readsFieldNamed(observableField)) {
                        if (uniqueObs == null) uniqueObs = m.name;
                        else if (!uniqueObs.equals(m.name)) multiObs = true;
                    }
                }
                if (!multiObs && uniqueObs != null) {
                    notifyMethod = uniqueObs;
                }
            }
            ctx.addMethod("RecyclerView$Adapter", "notifyDataSetChanged", notifyMethod);
        }
    }

}
