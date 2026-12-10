package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves core UI components (ActionBar, Theme, AlertDialog, Settings, Drawer, RecyclerView, HidePhone)
 * and delegates Chat and Dialogs/MainTabs targets to domain resolvers.
 */
final class UiMappingResolver {

    private UiMappingResolver() {}

    static void resolveChatPinnedMessageView(MappingContext ctx, DexScanner scanner, String chatActDesc) {
        UiChatTargetsMappingResolver.resolveChatPinnedMessageView(ctx, scanner, chatActDesc);
    }

    static void resolveChatForwardPanelTargets(MappingContext ctx, DexScanner scanner, String chatActDesc) {
        UiChatTargetsMappingResolver.resolveChatForwardPanelTargets(ctx, scanner, chatActDesc);
    }

    static void resolveChatPullUpTargets(MappingContext ctx, DexScanner scanner, String chatActDesc, String baseFragmentDesc) {
        UiChatTargetsMappingResolver.resolveChatPullUpTargets(ctx, scanner, chatActDesc, baseFragmentDesc);
    }

    static void resolveDialogsActivityProxy(
            MappingContext ctx, DexScanner scanner, String baseFragmentDesc, String actionBarDesc, String chatActDesc) {
        UiDialogsAndTabsMappingResolver.resolveDialogsActivityProxy(ctx, scanner, baseFragmentDesc, actionBarDesc, chatActDesc);
    }

    static void resolveMainTabs(MappingContext ctx, DexScanner scanner, String userConfigDesc) {
        UiDialogsAndTabsMappingResolver.resolveMainTabs(ctx, scanner, userConfigDesc);
    }

    static void resolveSpoilerTargets(MappingContext ctx, DexScanner scanner) {
        UiChatTargetsMappingResolver.resolveSpoilerTargets(ctx, scanner);
    }

    static void resolveAutoSplitTargets(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        UiChatTargetsMappingResolver.resolveAutoSplitTargets(ctx, scanner, msgCtrlDesc);
    }

    static String findActionBarMenuOnItemClick(DexScanner scanner, String actionBarDesc) {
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
    static String[] findActionBarMenuOnItemClickViaMenu(DexScanner scanner, String actionBarDesc) {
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

    static String findChatMessageCell(DexScanner scanner, String msgObjDesc) {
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

    static void resolveSettingsClasses(MappingContext ctx, DexScanner scanner) {
        final String[] uItemDescHolder = new String[1];
        final String[] factoryOfName = new String[1];
        final String[][] factoryOfParams = new String[1][];
        final String[] factoryBindName = new String[1];

        String factoryDesc = scanner.findClassByPredicate("Lorg/telegram/ui/", (desc, fields, methods) -> {
            if (desc.contains("/Components/")) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic && !desc.equals(m.returnDesc)
                        && m.returnDesc.startsWith("Lorg/telegram/ui/Components/")
                        && (m.paramDescs.length == 7 || m.paramDescs.length == 6)
                        && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                        && "I".equals(m.paramDescs[2]) && "I".equals(m.paramDescs[3])
                        && "Ljava/lang/CharSequence;".equals(m.paramDescs[4])
                        && "Ljava/lang/CharSequence;".equals(m.paramDescs[5])) {
                    uItemDescHolder[0] = m.returnDesc;
                    factoryOfName[0] = m.name;
                    factoryOfParams[0] = m.paramDescs;
                    return true;
                }
            }
            return false;
        });
        if (factoryDesc == null) {
            factoryDesc = scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (desc.contains("/Components/") || desc.startsWith("Ljava/") || desc.startsWith("Landroid/")) return false;
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic && !desc.equals(m.returnDesc)
                            && m.returnDesc.startsWith("L")
                            && !m.returnDesc.startsWith("Ljava/") && !m.returnDesc.startsWith("Landroid/")
                            && (m.paramDescs.length == 7 || m.paramDescs.length == 6)
                            && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                            && "I".equals(m.paramDescs[2]) && "I".equals(m.paramDescs[3])
                            && "Ljava/lang/CharSequence;".equals(m.paramDescs[4])
                            && "Ljava/lang/CharSequence;".equals(m.paramDescs[5])) {
                        uItemDescHolder[0] = m.returnDesc;
                        factoryOfName[0] = m.name;
                        factoryOfParams[0] = m.paramDescs;
                        return true;
                    }
                }
                return false;
            });
        }

        if (factoryDesc == null || uItemDescHolder[0] == null) return;
        final String resolvedFactoryDesc = factoryDesc;
        String uItemDesc = uItemDescHolder[0];

        ctx.addClass("org.telegram.ui.SettingsActivity$SettingCell$Factory", factoryDesc);
        ctx.addMethod("SettingsActivity$SettingCell$Factory", "of", factoryOfName[0]);
        ctx.addClass(ClassNames.UITEM, uItemDesc);

        // Find bindView on Factory: (View, UItem, Z, ...) -> V
        for (DexScanner.MethodInfo m : scanner.getMethods(factoryDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 3
                    && "Landroid/view/View;".equals(m.paramDescs[0])
                    && uItemDesc.equals(m.paramDescs[1])
                    && "Z".equals(m.paramDescs[2])) {
                factoryBindName[0] = m.name;
                break;
            }
        }
        if (factoryBindName[0] != null) {
            ctx.addMethod("SettingsActivity$SettingCell$Factory", "bindView", factoryBindName[0]);
        }

        // Primary (Telegram 13.4+ R8-repackaged & standard): resolve SettingCell from Factory#createView constructor call
        String settingCellDesc = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(factoryDesc)) {
            if (m.isStatic
                    || (!"Landroid/view/View;".equals(m.returnDesc) && !UiDialogsAndTabsMappingResolver.isViewSubclass(scanner, m.returnDesc))
                    || m.paramDescs.length < 1 || !"Landroid/content/Context;".equals(m.paramDescs[0])) {
                continue;
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    factoryDesc, m.name, m.paramDescs, null)) {
                if ("<init>".equals(ref.name)
                        && UiDialogsAndTabsMappingResolver.isViewSubclass(scanner, ref.ownerDesc)
                        && !scanner.getFields(ref.ownerDesc).isEmpty()) {
                    settingCellDesc = ref.ownerDesc;
                    break;
                }
            }
            if (settingCellDesc != null) break;
        }
        // Fallback for nested Factory subclasses when createView delegates indirectly
        if (settingCellDesc == null) {
            int dollarIdx = factoryDesc.lastIndexOf('$');
            if (dollarIdx > 0) {
                String outerCand = factoryDesc.substring(0, dollarIdx) + ";";
                if (UiDialogsAndTabsMappingResolver.isViewSubclass(scanner, outerCand) && !scanner.getFields(outerCand).isEmpty()) {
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
            }
        }

        // Resolve UItem fields from Factory static->UItem overloads (largest overload first)
        List<DexScanner.MethodInfo> ofOverloads = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(factoryDesc)) {
            if (m.isStatic && uItemDesc.equals(m.returnDesc)) {
                ofOverloads.add(m);
            }
        }
        ofOverloads.sort((a, b) -> Integer.compare(b.paramDescs.length, a.paramDescs.length));
        String firstInt = null;
        String cs1 = null, cs2 = null;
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
        if (firstInt != null) ctx.addField("UItem", "id", firstInt);
        if (cs1 != null) ctx.addField("UItem", "text", cs1);
        if (cs2 != null) ctx.addField("UItem", "subtext", cs2);

        // Find SettingsActivity by ranking top-level classes by total calls to Factory returning UItem in ArrayList methods
        final String[] bestSettingsDesc = new String[1];
        final String[] bestFillName = new String[1];
        final String[] bestUniversalAdapter = new String[1];
        final int[] bestCallScore = new int[]{0};

        scanSettingsActivityCandidates(
                scanner, "Lorg/telegram/ui/", resolvedFactoryDesc, uItemDesc, false,
                bestSettingsDesc, bestFillName, bestUniversalAdapter, bestCallScore);

        if ((bestSettingsDesc[0] == null || bestCallScore[0] < 15)
                && !MappingContext.hasClass(scanner, "Lorg/telegram/ui/SettingsActivity;")) {
            scanSettingsActivityCandidates(
                    scanner, null, resolvedFactoryDesc, uItemDesc, true,
                    bestSettingsDesc, bestFillName, bestUniversalAdapter, bestCallScore);
        }

        if (bestSettingsDesc[0] != null && bestCallScore[0] >= 15) {
            String settingsDesc = bestSettingsDesc[0];
            ctx.addClass("org.telegram.ui.SettingsActivity", settingsDesc);
            if (bestUniversalAdapter[0] != null) {
                ctx.addClass(ClassNames.UNIVERSAL_ADAPTER, bestUniversalAdapter[0]);
            }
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
                ctx.addClass("org.telegram.ui.SettingsActivity",
                        MappingContext.hasClass(scanner, directSettingsDesc) ? directSettingsDesc : lambdaClass[0]);
                ctx.addClass("org.telegram.ui.SettingsActivity$FillItemsLambda", lambdaClass[0]);
                ctx.addMethod("SettingsActivity", "fillItems", lambdaMethod[0]);

                if (MappingContext.hasClass(scanner, directSettingsDesc)) {
                    Set<String> clickCandidates = new HashSet<>();
                    for (DexScanner.MethodInfo m : scanner.getMethods(directSettingsDesc)) {
                        if (m.codeOff == 0) continue;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(directSettingsDesc, m.name, m.paramDescs, null)) {
                            if ("<init>".equals(mr.name) && mr.paramDescs.length == 1
                                    && directSettingsDesc.equals(mr.paramDescs[0])
                                    && !mr.ownerDesc.equals(directSettingsDesc)) {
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
                        ctx.addMethod("SettingsActivity", "onClick", bestClickMeth.name);
                    }
                }
                return;
            }

            String directSettingsDesc = "Lorg/telegram/ui/SettingsActivity;";
            String fill = null, click = null, universalAdapterDesc = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(directSettingsDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "Ljava/util/ArrayList;".equals(m.paramDescs[0])
                        && m.paramDescs[1].startsWith("Lorg/telegram/ui/Components/")) {
                    fill = m.name;
                    universalAdapterDesc = m.paramDescs[1];
                } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 5
                        && uItemDesc.equals(m.paramDescs[0])
                        && "Landroid/view/View;".equals(m.paramDescs[1])
                        && "I".equals(m.paramDescs[2])
                        && "F".equals(m.paramDescs[3])
                        && "F".equals(m.paramDescs[4])) {
                    if (click == null || "onClick".equals(m.name)) {
                        click = m.name;
                    }
                }
            }
            if (fill != null || click != null) {
                ctx.addClass("org.telegram.ui.SettingsActivity", directSettingsDesc);
                if (universalAdapterDesc != null) {
                    ctx.addClass(ClassNames.UNIVERSAL_ADAPTER, universalAdapterDesc);
                }
                if (fill != null) ctx.addMethod("SettingsActivity", "fillItems", fill);
                if (click != null) ctx.addMethod("SettingsActivity", "onClick", click);
            }
        }
    }

    private static void scanSettingsActivityCandidates(
            DexScanner scanner, String pkgPrefix, String resolvedFactoryDesc, String uItemDesc,
            boolean requireSuperNotObject, String[] bestSettingsDesc, String[] bestFillName,
            String[] bestUniversalAdapter, int[] bestCallScore) {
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
            String localAdapter = null;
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
                        localAdapter = null;
                        for (String p : m.paramDescs) {
                            boolean adapterPkgOk = pkgPrefix != null
                                    ? p.startsWith("Lorg/telegram/ui/Components/")
                                    : (p.startsWith("L") && !p.startsWith("Ljava/") && !p.startsWith("Landroid/"));
                            if (adapterPkgOk && !uItemDesc.equals(p)) {
                                localAdapter = p;
                                break;
                            }
                        }
                    }
                }
            }
            if (totalCalls > bestCallScore[0]) {
                bestCallScore[0] = totalCalls;
                bestSettingsDesc[0] = desc;
                bestFillName[0] = localBestFill;
                bestUniversalAdapter[0] = localAdapter;
            }
            return false;
        });
    }

    static void resolveDrawerClasses(MappingContext ctx, DexScanner scanner, String launchActDesc) {
        String dlaDesc = "Lorg/telegram/ui/Adapters/DrawerLayoutAdapter;";
        String dlcDesc = "Lorg/telegram/ui/ActionBar/DrawerLayoutContainer;";
        if (!MappingContext.hasClass(scanner, dlaDesc)) {
            return;
        }
        ctx.addClass(ClassNames.DRAWER_LAYOUT_ADAPTER, dlaDesc);

        String itemDesc = "Lorg/telegram/ui/Adapters/DrawerLayoutAdapter$Item;";
        if (MappingContext.hasClass(scanner, itemDesc)) {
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
        } else if (MappingContext.hasClass(scanner, itemDesc)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(dlaDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0
                        || m.getInsnsSize() < 120) {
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

        // LaunchActivity drawer item click handler (View, int, float, float)V — used to resolve obfuscated getId/closeDrawer.
        DexScanner.MethodInfo drawerClickHandler = null;
        if (launchActDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
                if (!m.isStatic && m.paramDescs.length == 4
                        && "Landroid/view/View;".equals(m.paramDescs[0])
                        && "I".equals(m.paramDescs[1])
                        && "F".equals(m.paramDescs[2])
                        && "F".equals(m.paramDescs[3])) {
                    drawerClickHandler = m;
                    break;
                }
            }
        }

        String getIdMethod = null;
        if (MappingContext.hasMethodNamed(scanner, dlaDesc, "getId")) {
            getIdMethod = "getId";
        } else if (drawerClickHandler != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    launchActDesc, drawerClickHandler.name, drawerClickHandler.paramDescs, dlaDesc)) {
                if ("I".equals(ref.returnDesc) && ref.paramDescs.length == 1
                        && "I".equals(ref.paramDescs[0])) {
                    getIdMethod = ref.name;
                    break;
                }
            }
        }
        if (getIdMethod != null) {
            ctx.addMethod("DrawerLayoutAdapter", "getId", getIdMethod);
        }

        String closeDrawerMethod = null;
        if (MappingContext.hasMethodNamed(scanner, dlcDesc, "closeDrawer")) {
            closeDrawerMethod = "closeDrawer";
        } else if (drawerClickHandler != null) {
            Map<String, Integer> dlcCallCounts = new HashMap<>();
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    launchActDesc, drawerClickHandler.name, drawerClickHandler.paramDescs, dlcDesc)) {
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
    }

    static String findTheme(DexScanner scanner) {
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

    static String findIsCurrentThemeDark(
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

    static void resolveAlertDialog(MappingContext ctx, DexScanner scanner) {
        String builderDesc = DexScanner.javaToDesc(ClassNames.ALERT_DIALOG_BUILDER);
        List<DexScanner.MethodInfo> methods = scanner.getMethods(builderDesc);
        if (methods.isEmpty()) return;

        // Identify Dialog class from parameterless () -> ActionBar/ or Dialog subclass methods (create & show)
        Map<String, Integer> retCounts = new HashMap<>();
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && m.paramDescs.length == 0 && m.returnDesc.startsWith("Lorg/telegram/ui/ActionBar/")) {
                retCounts.put(m.returnDesc, retCounts.getOrDefault(m.returnDesc, 0) + 1);
            }
        }
        if (retCounts.isEmpty()) {
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && m.paramDescs.length == 0 && m.returnDesc.startsWith("L")
                        && !m.returnDesc.startsWith("Ljava/") && !m.returnDesc.startsWith("Landroid/")
                        && scanner.isSubclassOf(m.returnDesc, "Landroid/app/Dialog;")) {
                    retCounts.put(m.returnDesc, retCounts.getOrDefault(m.returnDesc, 0) + 1);
                }
            }
        }
        String dialogDesc = null;
        int bestCnt = 0;
        for (Map.Entry<String, Integer> e : retCounts.entrySet()) {
            if (e.getValue() > bestCnt) {
                bestCnt = e.getValue();
                dialogDesc = e.getKey();
            }
        }

        if (dialogDesc != null) {
            String alertField = scanner.findSingleField(builderDesc, false, dialogDesc);
            if (alertField != null) {
                ctx.addField("AlertDialog$Builder", "alertDialog", alertField);
            }
        }

        // getDismissRunnable: () -> Ljava/lang/Runnable;
        String dismissRun = scanner.findSingleMethod(builderDesc, false, "Ljava/lang/Runnable;");
        if (dismissRun != null) {
            ctx.addMethod("AlertDialog$Builder", "getDismissRunnable", dismissRun);
        }

        // setView(View) -> V or Self
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && m.paramDescs.length == 1 && "Landroid/view/View;".equals(m.paramDescs[0])
                    && ("V".equals(m.returnDesc) || builderDesc.equals(m.returnDesc))) {
                ctx.addMethod("AlertDialog$Builder", "setView", m.name);
                break;
            }
        }

        if (dialogDesc == null) dialogDesc = "Lorg/telegram/ui/ActionBar/AlertDialog;";
        List<DexScanner.MethodInfo> dialogMethods = scanner.getMethods(dialogDesc);

        // OnButtonClickListener from (String/CharSequence, ?) -> V or Self
        String listenerDesc = null;
        String negBtn = null, neuBtn = null, posBtn = null;
        List<DexScanner.MethodInfo> unresolvedBtns = new ArrayList<>();
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && m.paramDescs.length == 2
                    && ("Ljava/lang/String;".equals(m.paramDescs[0]) || "Ljava/lang/CharSequence;".equals(m.paramDescs[0]))) {
                String cand = m.paramDescs[1];
                boolean listenerOk = cand.startsWith("Lorg/telegram/ui/ActionBar/");
                if (!listenerOk && cand.startsWith("L") && !cand.startsWith("Ljava/") && !cand.startsWith("Landroid/")) {
                    List<DexScanner.MethodInfo> lms = scanner.getMethods(cand);
                    if (lms.size() <= 2) {
                        for (DexScanner.MethodInfo lm : lms) {
                            if (!lm.isStatic && "V".equals(lm.returnDesc) && lm.paramDescs.length == 2 && "I".equals(lm.paramDescs[1])) {
                                listenerOk = true;
                                break;
                            }
                        }
                    }
                }
                if (listenerOk) {
                    listenerDesc = cand;
                    if (m.containsConstInt(-1)) posBtn = m.name;
                    else if (m.containsConstInt(-2)) negBtn = m.name;
                    else if (m.containsConstInt(-3)) neuBtn = m.name;
                    else unresolvedBtns.add(m);
                }
            }
        }
        if (!unresolvedBtns.isEmpty() && listenerDesc != null) {
            // In stripped builds (e.g. Cherrygram), button constants live in AlertDialog's click handlers
            Map<String, Integer> listenerFieldBtnCode = new HashMap<>();
            for (DexScanner.MethodInfo dm : dialogMethods) {
                if (dm.isStatic || dm.codeOff <= 0) continue;
                int code = dm.containsConstInt(-1) && !dm.containsConstInt(-2) ? -1
                        : (dm.containsConstInt(-2) && !dm.containsConstInt(-1) ? -2
                        : (dm.containsConstInt(-3) ? -3 : 0));
                if (code == 0) continue;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(dialogDesc, dm.name, dm.paramDescs, dialogDesc)) {
                    if (listenerDesc.equals(rf.typeDesc)) {
                        listenerFieldBtnCode.putIfAbsent(rf.name, code);
                    }
                }
            }
            List<DexScanner.MethodInfo> remaining = new ArrayList<>();
            for (DexScanner.MethodInfo m : unresolvedBtns) {
                boolean matched = false;
                for (String wf : MappingContext.collectWrittenDialogFields(scanner, builderDesc, dialogDesc, m)) {
                    Integer code = listenerFieldBtnCode.get(wf);
                    if (code == null) continue;
                    if (code == -1 && posBtn == null) { posBtn = m.name; matched = true; break; }
                    if (code == -2 && negBtn == null) { negBtn = m.name; matched = true; break; }
                    if (code == -3 && neuBtn == null) { neuBtn = m.name; matched = true; break; }
                }
                if (!matched) remaining.add(m);
            }
            for (DexScanner.MethodInfo m : remaining) {
                if ("Ljava/lang/CharSequence;".equals(m.paramDescs[0]) && posBtn == null) posBtn = m.name;
                else if (negBtn == null) negBtn = m.name;
                else if (neuBtn == null) neuBtn = m.name;
            }
        }
        if (negBtn != null) ctx.addMethod("AlertDialog$Builder", "setNegativeButton", negBtn);
        if (neuBtn != null) ctx.addMethod("AlertDialog$Builder", "setNeutralButton", neuBtn);
        if (posBtn != null) ctx.addMethod("AlertDialog$Builder", "setPositiveButton", posBtn);

        if (listenerDesc != null) {
            ctx.addClass(ClassNames.ALERT_DIALOG_BUTTON_CLICK, listenerDesc);
            for (DexScanner.MethodInfo lm : scanner.getMethods(listenerDesc)) {
                if (!lm.isStatic && lm.paramDescs.length == 2 && "I".equals(lm.paramDescs[1])) {
                    ctx.addMethod("AlertDialog$OnButtonClickListener", "onClick", lm.name);
                    break;
                }
            }
        }

        // setTitle / setMessage: match AlertDialog$Builder (CharSequence) against AlertDialog's title and message fields
        String titleField = null;
        String messageField = null;
        for (DexScanner.MethodInfo dm : dialogMethods) {
            if (!dm.isStatic && dm.paramDescs.length == 1
                    && "Ljava/lang/CharSequence;".equals(dm.paramDescs[0])
                    && "setTitle".equals(dm.name)) {
                for (DexScanner.FieldInfo f : scanner.getWrittenFieldsInMethod(dialogDesc, dm.name, dm.paramDescs, dialogDesc)) {
                    if (!f.isStatic && "Ljava/lang/CharSequence;".equals(f.typeDesc)) {
                        titleField = f.name;
                        break;
                    }
                }
                break;
            }
        }
        for (DexScanner.MethodInfo dm : dialogMethods) {
            if (!dm.isStatic && "V".equals(dm.returnDesc) && dm.paramDescs.length == 1
                    && "Ljava/lang/CharSequence;".equals(dm.paramDescs[0])
                    && !"setTitle".equals(dm.name)) {
                for (DexScanner.FieldInfo f : scanner.getWrittenFieldsInMethod(dialogDesc, dm.name, dm.paramDescs, dialogDesc)) {
                    if (!f.isStatic && "Ljava/lang/CharSequence;".equals(f.typeDesc) && !f.name.equals(titleField)) {
                        if ("setMessage".equals(dm.name) || messageField == null) {
                            messageField = f.name;
                        }
                        if ("setMessage".equals(dm.name)) break;
                    }
                }
            }
        }

        String titleMethod = null, msgMethod = null;
        String cs1 = null, cs2 = null;
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && ("V".equals(m.returnDesc) || builderDesc.equals(m.returnDesc))
                    && m.paramDescs.length == 1 && "Ljava/lang/CharSequence;".equals(m.paramDescs[0])) {
                if ("setTitle".equals(m.name)) titleMethod = m.name;
                else if ("setMessage".equals(m.name)) msgMethod = m.name;
                else {
                    Set<String> written = MappingContext.collectWrittenDialogFields(scanner, builderDesc, dialogDesc, m);
                    if (titleField != null && written.contains(titleField) && titleMethod == null) {
                        titleMethod = m.name;
                    } else if (messageField != null && written.contains(messageField) && msgMethod == null) {
                        msgMethod = m.name;
                    } else if (cs1 == null) {
                        cs1 = m.name;
                    } else if (cs2 == null) {
                        cs2 = m.name;
                    }
                }
            }
        }
        if (msgMethod == null) {
            msgMethod = (cs1 != null && !cs1.equals(titleMethod)) ? cs1 : cs2;
        }
        if (titleMethod == null) {
            titleMethod = (cs2 != null && !cs2.equals(msgMethod)) ? cs2 : (cs1 != null && !cs1.equals(msgMethod) ? cs1 : null);
        }
        if (msgMethod != null) ctx.addMethod("AlertDialog$Builder", "setMessage", msgMethod);
        if (titleMethod != null) ctx.addMethod("AlertDialog$Builder", "setTitle", titleMethod);

        // create() and show(): () -> Dialog (create is smaller than show)
        if (dialogDesc != null) {
            List<DexScanner.MethodInfo> dlgMeths = new ArrayList<>();
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && dialogDesc.equals(m.returnDesc) && m.paramDescs.length == 0) {
                    dlgMeths.add(m);
                }
            }
            if (dlgMeths.size() >= 2) {
                dlgMeths.sort((a, b) -> Integer.compare(a.getInsnsSize(), b.getInsnsSize()));
                ctx.addMethod("AlertDialog$Builder", "create", dlgMeths.get(0).name);
                ctx.addMethod("AlertDialog$Builder", "show", dlgMeths.get(dlgMeths.size() - 1).name);
            } else if (dlgMeths.size() == 1) {
                DexScanner.MethodInfo only = dlgMeths.get(0);
                boolean callsShow = false;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        builderDesc, only.name, new String[0], dialogDesc)) {
                    if ("show".equals(mr.name) && mr.paramDescs.length == 0) {
                        callsShow = true;
                        break;
                    }
                }
                ctx.addMethod("AlertDialog$Builder", callsShow ? "show" : "create", only.name);
            }
        }
    }

    static void resolveRecyclerView(MappingContext ctx, DexScanner scanner) {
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

        String smoothScrollToPos = scanner.findMethodByString(rvDesc,
                "Cannot smooth scroll without a LayoutManager set. Call setLayoutManager with a non-null argument.",
                false, "V", "I");
        ctx.addMethod("RecyclerView", "smoothScrollToPosition", smoothScrollToPos);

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

        // LinearLayoutManager & scrollToPositionWithOffset
        String llmDesc = "Landroidx/recyclerview/widget/LinearLayoutManager;";
        if (!MappingContext.hasClass(scanner, llmDesc)) {
            llmDesc = lmDesc != null
                    ? scanner.findClassByStrings(null, lmDesc, "invalid orientation:")
                    : null;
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
        ctx.addMethod("RecyclerView$Adapter", "getItemCount", getItemCountMethod);

        if (adapterDesc != null && !ctx.methodMap.containsKey("RecyclerView$Adapter#notifyDataSetChanged")) {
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

    static void resolveHidePhoneTargets(MappingContext ctx, DexScanner scanner) {
        String userDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        resolveSettingsActivityHidePhone(ctx, scanner, userDesc);
        resolveSpoilersTextViewAndCell(ctx, scanner);
        resolveTextStyleSpan(ctx, scanner);
    }

    private static void resolveSettingsActivityHidePhone(
            MappingContext ctx, DexScanner scanner, String userDesc) {
        String settingsDesc = null;
        if (ctx.classMap.containsKey(ClassNames.SETTINGS_ACTIVITY)) {
            settingsDesc = DexScanner.javaToDesc(ctx.classMap.get(ClassNames.SETTINGS_ACTIVITY));
        } else if (MappingContext.hasClass(scanner, "Lorg/telegram/ui/SettingsActivity;")) {
            settingsDesc = "Lorg/telegram/ui/SettingsActivity;";
            ctx.addClass(ClassNames.SETTINGS_ACTIVITY, settingsDesc);
        }
        if (settingsDesc == null || userDesc == null) return;

        DexScanner.MethodInfo setInfoMeth = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(settingsDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                    && userDesc.equals(m.paramDescs[0])) {
                if ("setInfo".equals(m.name)) {
                    setInfoMeth = m;
                    break;
                }
                if (setInfoMeth == null || m.getInsnsSize() > setInfoMeth.getInsnsSize()) {
                    setInfoMeth = m;
                }
            }
        }
        if (setInfoMeth == null) return;

        ctx.addMethod("SettingsActivity", "setInfo", setInfoMeth.name);
        for (DexScanner.MethodInfo m : scanner.getMethods(settingsDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("<init>".equals(m.name) || "<clinit>".equals(m.name)
                    || "onResume".equals(m.name) || "onPause".equals(m.name)
                    || "onFragmentDestroy".equals(m.name) || m.getInsnsSize() > 24) {
                continue;
            }
            boolean callsSetInfo = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    settingsDesc, m.name, m.paramDescs, settingsDesc)) {
                if (setInfoMeth.name.equals(ref.name) && ref.paramDescs.length == 1
                        && userDesc.equals(ref.paramDescs[0])) {
                    callsSetInfo = true;
                    break;
                }
            }
            if (callsSetInfo) {
                if ("setInfo".equals(m.name)) {
                    ctx.addMethod("SettingsActivity", "setInfo0", m.name);
                    break;
                }
                if (!ctx.methodMap.containsKey("SettingsActivity#setInfo0")) {
                    ctx.addMethod("SettingsActivity", "setInfo0", m.name);
                }
            }
        }

        String subtitleField = null;
        for (DexScanner.FieldInfo f : scanner.getFields(settingsDesc)) {
            if (!f.isStatic && isTextViewOrSubclass(scanner, f.typeDesc)
                    && "subtitleView".equals(f.name)) {
                subtitleField = f.name;
                break;
            }
        }
        if (subtitleField == null) {
            List<String> tvReads = new ArrayList<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    settingsDesc, setInfoMeth.name, setInfoMeth.paramDescs, settingsDesc)) {
                if (isTextViewOrSubclass(scanner, rf.typeDesc) && !tvReads.contains(rf.name)) {
                    tvReads.add(rf.name);
                }
            }
            if (tvReads.size() >= 2) {
                subtitleField = tvReads.get(1);
            }
        }
        if (subtitleField != null) {
            ctx.addField("SettingsActivity", "subtitleView", subtitleField);
        }
    }

    private static boolean isTextViewOrSubclass(DexScanner scanner, String typeDesc) {
        return "Landroid/widget/TextView;".equals(typeDesc)
                || (typeDesc != null && scanner.isSubclassOf(typeDesc, "Landroid/widget/TextView;"));
    }

    private static void resolveSpoilersTextViewAndCell(MappingContext ctx, DexScanner scanner) {
        String spoilersDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/spoilers/SpoilersTextView;")
                ? "Lorg/telegram/ui/Components/spoilers/SpoilersTextView;" : null;
        String tdcDesc = ctx.classMap.containsKey(ClassNames.TEXT_DETAIL_CELL)
                ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.TEXT_DETAIL_CELL))
                : null;
        if (spoilersDesc == null && tdcDesc != null) {
            for (DexScanner.FieldInfo f : scanner.getFields(tdcDesc)) {
                if (f.isStatic || !isSpoilersTextViewClass(scanner, f.typeDesc)) {
                    continue;
                }
                if (hasContextOneArgConstructor(scanner, f.typeDesc)) {
                    spoilersDesc = f.typeDesc;
                    break;
                }
            }
        }
        if (spoilersDesc != null) {
            ctx.addClass(ClassNames.SPOILERS_TEXT_VIEW, spoilersDesc);
        }

        if (tdcDesc != null) {
            String textViewField = null;
            if (spoilersDesc != null) {
                String firstMatch = null;
                for (DexScanner.FieldInfo f : scanner.getFields(tdcDesc)) {
                    if (!f.isStatic && spoilersDesc.equals(f.typeDesc)) {
                        if ("textView".equals(f.name)) {
                            textViewField = f.name;
                            break;
                        }
                        if (firstMatch == null) {
                            firstMatch = f.name;
                        }
                    }
                }
                if (textViewField == null) {
                    textViewField = firstMatch;
                }
            }
            if (textViewField != null) {
                ctx.addField("TextDetailCell", "textView", textViewField);
            }
        }
    }

    private static void resolveTextStyleSpan(MappingContext ctx, DexScanner scanner) {
        String tssDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/TextStyleSpan;")
                ? "Lorg/telegram/ui/Components/TextStyleSpan;" : null;
        String runDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/Components/TextStyleSpan$TextStyleRun;")
                ? "Lorg/telegram/ui/Components/TextStyleSpan$TextStyleRun;" : null;
        String msgEntityDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$MessageEntity");
        if (tssDesc == null || runDesc == null) {
            final String[] found = new String[2];
            scanner.findClassByPredicate(null, "Landroid/text/style/MetricAffectingSpan;", (desc, fields, methods) -> {
                for (DexScanner.MethodInfo m : methods) {
                    if (!"<init>".equals(m.name) || m.paramDescs.length < 1 || m.paramDescs.length > 3) continue;
                    String candRun = m.paramDescs[0];
                    if (candRun == null || !candRun.startsWith("L")
                            || candRun.startsWith("Ljava/") || candRun.startsWith("Landroid/")) {
                        continue;
                    }
                    boolean restInts = true;
                    for (int pi = 1; pi < m.paramDescs.length; pi++) {
                        if (!"I".equals(m.paramDescs[pi])) {
                            restInts = false;
                            break;
                        }
                    }
                    if (!restInts) continue;

                    int intCount = 0;
                    boolean hasMsgEntityField = false;
                    for (DexScanner.FieldInfo rf : scanner.getFields(candRun)) {
                        if (rf.isStatic) continue;
                        if ("I".equals(rf.typeDesc)) {
                            intCount++;
                        } else if (msgEntityDesc.equals(rf.typeDesc)) {
                            hasMsgEntityField = true;
                        }
                    }
                    if (intCount < 3) continue;
                    boolean hasFontString = false;
                    if (!hasMsgEntityField) {
                        for (DexScanner.MethodInfo rm : scanner.getMethods(candRun)) {
                            if (rm.usesString("fonts/mw_bold.ttf")
                                    || rm.usesString("fonts/ritalic.ttf")
                                    || rm.usesString("fonts/rmediumitalic.ttf")) {
                                hasFontString = true;
                                break;
                            }
                        }
                    }
                    if (hasMsgEntityField || hasFontString) {
                        found[0] = desc;
                        found[1] = candRun;
                        return true;
                    }
                }
                return false;
            });
            if (tssDesc == null) tssDesc = found[0];
            if (runDesc == null) runDesc = found[1];
        }
        if (tssDesc != null && runDesc != null) {
            ctx.addClass(ClassNames.TEXT_STYLE_SPAN, tssDesc);
            ctx.addClass(ClassNames.TEXT_STYLE_RUN, runDesc);
            String flagsField = null;
            for (DexScanner.FieldInfo f : scanner.getFields(runDesc)) {
                if (!f.isStatic && "I".equals(f.typeDesc) && "flags".equals(f.name)) {
                    flagsField = f.name;
                    break;
                }
            }
            if (flagsField == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(runDesc)) {
                    if ("<init>".equals(m.name) && m.paramDescs.length == 1
                            && runDesc.equals(m.paramDescs[0])) {
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                runDesc, "<init>", m.paramDescs, runDesc)) {
                            if ("I".equals(wf.typeDesc)) {
                                flagsField = wf.name;
                                break;
                            }
                        }
                        break;
                    }
                }
            }
            if (flagsField != null) {
                ctx.addField("TextStyleRun", "flags", flagsField);
            }
        }
    }

    private static boolean hasContextOneArgConstructor(DexScanner scanner, String desc) {
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if ("<init>".equals(m.name) && m.paramDescs.length == 1
                    && "Landroid/content/Context;".equals(m.paramDescs[0])) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSpoilersTextViewClass(DexScanner scanner, String desc) {
        if (desc == null || "Landroid/widget/TextView;".equals(desc)
                || !scanner.isSubclassOf(desc, "Landroid/widget/TextView;")) {
            return false;
        }
        boolean hasStack = false;
        boolean hasPath = false;
        for (DexScanner.FieldInfo f : scanner.getFields(desc)) {
            if (f.isStatic) continue;
            if ("Ljava/util/Stack;".equals(f.typeDesc)) hasStack = true;
            else if ("Landroid/graphics/Path;".equals(f.typeDesc)) hasPath = true;
            if (hasStack && hasPath) return true;
        }
        return false;
    }
}
