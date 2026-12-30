package com.magiii.televipnext.telegram.obfuscate.auto.ui;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;
import com.magiii.televipnext.telegram.obfuscate.auto.features.HiddenChatsResolver;

import com.magiii.televipnext.core.classes.ClassNames;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves DialogsActivity, ItemOptions, and ProxyListActivity mappings.
 */
public final class UiDialogsResolver {

    private UiDialogsResolver() {}


    public static void resolveDialogsActivityDownloads(MappingContext ctx, DexScanner scanner, String dialogsActDesc, String updateProxyName) {
        if (dialogsActDesc == null) return;
        if (updateProxyName != null) {
            boolean foundVis = false;
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                if (!updateProxyName.equals(m.name) || m.isStatic || !"V".equals(m.returnDesc)) continue;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, m.name, m.paramDescs, dialogsActDesc)) {
                    if (!"V".equals(mr.returnDesc) || mr.paramDescs.length != 0) continue;
                    boolean callsAnimVis = false;
                    for (DexScanner.MethodRef cmr : scanner.getCalledMethodsInMethod(
                            dialogsActDesc, mr.name, new String[0], null)) {
                        if ("V".equals(cmr.returnDesc) && cmr.paramDescs.length == 2
                                && "Landroid/view/View;".equals(cmr.paramDescs[0])
                                && "F".equals(cmr.paramDescs[1])) {
                            callsAnimVis = true;
                            break;
                        }
                    }
                    if (!callsAnimVis) continue;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            dialogsActDesc, mr.name, new String[0], dialogsActDesc)) {
                        if ("Z".equals(rf.typeDesc)) {
                            ctx.addMethod("DialogsActivity", "checkUi_itemDownloadsVisibility", mr.name);
                            ctx.addField("DialogsActivity", "downloadsItemVisible", rf.name);
                            foundVis = true;
                            break;
                        }
                    }
                    if (foundVis) break;
                }
                if (foundVis) break;
            }
        }

        String dpiDesc = null;
        for (DexScanner.FieldInfo f : scanner.getFields(dialogsActDesc)) {
            if (f.isStatic || f.typeDesc.startsWith("Landroid/")) continue;
            if (!scanner.isSubclassOf(f.typeDesc, "Landroid/view/View;")) continue;
            int paints = 0, floats = 0, arrLists = 0, bools = 0;
            for (DexScanner.FieldInfo df : scanner.getFields(f.typeDesc)) {
                if (df.isStatic) continue;
                if ("Landroid/graphics/Paint;".equals(df.typeDesc)) paints++;
                else if ("F".equals(df.typeDesc)) floats++;
                else if ("Ljava/util/ArrayList;".equals(df.typeDesc)) arrLists++;
                else if ("Z".equals(df.typeDesc)) bools++;
            }
            if (paints >= 2 && floats >= 3 && arrLists >= 1 && bools >= 2) {
                dpiDesc = f.typeDesc;
                ctx.addClass(ClassNames.DOWNLOAD_PROGRESS_ICON, dpiDesc);
                ctx.addField("DialogsActivity", "downloadProgressIcon", f.name);
                break;
            }
        }
        if (dpiDesc == null) return;

        String wasDrawn = null;
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                dpiDesc, "setAlpha", new String[]{"F"}, dpiDesc)) {
            if ("Z".equals(wf.typeDesc)) {
                wasDrawn = wf.name;
                break;
            }
        }

        String showCompletedField = null;
        String currentProgressField = null;
        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                dpiDesc, "onDraw", new String[]{"Landroid/graphics/Canvas;"}, dpiDesc)) {
            if ("Z".equals(wf.typeDesc) && !wf.name.equals(wasDrawn)) {
                showCompletedField = wf.name;
            } else if ("F".equals(wf.typeDesc)) {
                currentProgressField = wf.name;
            }
        }

        String updListeners = null;
        String progressField = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(dpiDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            boolean callsClear = false;
            for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                    dpiDesc, m.name, m.paramDescs, "Ljava/util/ArrayList;")) {
                if ("clear".equals(mr.name)) {
                    callsClear = true;
                    break;
                }
            }
            if (!callsClear) continue;
            List<String> writtenFloats = new ArrayList<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    dpiDesc, m.name, m.paramDescs, dpiDesc)) {
                if ("F".equals(wf.typeDesc)) {
                    writtenFloats.add(wf.name);
                }
            }
            if (writtenFloats.size() >= 2) {
                updListeners = m.name;
                for (String fn : writtenFloats) {
                    if (!fn.equals(currentProgressField)) {
                        progressField = fn;
                        break;
                    }
                }
                break;
            }
        }

        String currentListeners = null;
        for (DexScanner.FieldInfo df : scanner.getFields(dpiDesc)) {
            if (!df.isStatic && "Ljava/util/ArrayList;".equals(df.typeDesc)) {
                currentListeners = df.name;
                break;
            }
        }

        if (updListeners != null) ctx.addMethod("DownloadProgressIcon", "updateDownloadingListeners", updListeners);
        if (currentListeners != null) ctx.addField("DownloadProgressIcon", "currentListeners", currentListeners);
        if (progressField != null) ctx.addField("DownloadProgressIcon", "progress", progressField);
        if (currentProgressField != null) ctx.addField("DownloadProgressIcon", "currentProgress", currentProgressField);
        if (showCompletedField != null) ctx.addField("DownloadProgressIcon", "showCompletedIcon", showCompletedField);
    }

    public static void resolveDialogsActivityProxy(MappingContext ctx, DexScanner scanner, String baseFragmentDesc, String actionBarDesc, String chatActDesc) {
        String proxyListDesc = "Lorg/telegram/ui/ProxyListActivity;";
        if (MappingContext.hasClass(scanner, proxyListDesc)) {
            ctx.addClass(ClassNames.PROXY_LIST_ACTIVITY, proxyListDesc);
            resolveProxyListActivity(ctx, scanner, proxyListDesc);
        }

        String ftvAddTab = null;
        String filterTabsDesc = resolveStructuralFilterTabsView(scanner);
        if (filterTabsDesc == null) {
            filterTabsDesc = "Lorg/telegram/ui/Components/FilterTabsView;";
            if (!MappingContext.hasClass(scanner, filterTabsDesc)) {
                DexScanner.ClassPredicate ftPred = (desc, fields, methods) -> {
                    if (!scanner.isSubclassOf(desc, "Landroid/widget/FrameLayout;")) return false;
                    boolean hasSetEditing = false;
                    boolean hasTabId = false;
                    boolean hasAddTab = false;
                    for (DexScanner.MethodInfo m : methods) {
                        if (!m.isStatic && "setIsEditing".equals(m.name)
                                && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                            hasSetEditing = true;
                        } else if (!m.isStatic && m.paramDescs.length == 0
                                && ("getDefaultTabId".equals(m.name)
                                    || "getFirstTabId".equals(m.name)
                                    || "getCurrentTabId".equals(m.name))) {
                            hasTabId = true;
                        } else if (isFilterTabsAddTabSig(m)) {
                            hasAddTab = true;
                        }
                    }
                    return hasSetEditing && hasTabId && hasAddTab;
                };
                filterTabsDesc = scanner.findClassByPredicate(null, ftPred);
            }
        }
        if (filterTabsDesc != null && MappingContext.hasClass(scanner, filterTabsDesc)) {
            ftvAddTab = registerFilterTabsViewMembers(ctx, scanner, filterTabsDesc);
        }

        String filtersSetupDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/FiltersSetupActivity;")
                ? "Lorg/telegram/ui/FiltersSetupActivity;" : null;
        if (filtersSetupDesc == null && baseFragmentDesc != null) {
            filtersSetupDesc = scanner.findClassByStrings(null, baseFragmentDesc, "LimitReachedReorderFolder");
        }
        if (filtersSetupDesc == null) {
            filtersSetupDesc = scanner.findClassByStrings(null, null, "LimitReachedReorderFolder");
        }
        if (filtersSetupDesc != null) {
            ctx.addClass(ClassNames.FILTERS_SETUP_ACTIVITY, filtersSetupDesc);
        }

        String dialogsActDesc = MappingContext.hasClass(scanner, "Lorg/telegram/ui/DialogsActivity;")
                ? "Lorg/telegram/ui/DialogsActivity;" : null;
        if (dialogsActDesc == null) {
            // "archivehint" disambiguates DialogsActivity from ChatActivity (both use dialogsType + proxy_enabled)
            dialogsActDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/ui/", null, "dialogsType", "proxy_enabled", "archivehint");
        }
        if (dialogsActDesc == null || dialogsActDesc.equals(chatActDesc)) {
            dialogsActDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/ui/", baseFragmentDesc, "dialogsType", "proxy_enabled");
        }
        if (dialogsActDesc == null || dialogsActDesc.equals(chatActDesc)) {
            dialogsActDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/ui/", null, "dialogsType", "proxy_enabled");
        }
        if (dialogsActDesc == null || dialogsActDesc.equals(chatActDesc)) return;
        ctx.addClass(ClassNames.DIALOGS_ACTIVITY, dialogsActDesc);

        if (filterTabsDesc == null) {
            String uniqueFtvCand = null;
            boolean ambiguousFtv = false;
            for (DexScanner.FieldInfo f : scanner.getFields(dialogsActDesc)) {
                if (f.isStatic || f.typeDesc == null || !f.typeDesc.startsWith("L")
                        || f.typeDesc.startsWith("Landroid/") || f.typeDesc.startsWith("Ljava/")
                        || !scanner.isSubclassOf(f.typeDesc, "Landroid/widget/FrameLayout;")) {
                    continue;
                }
                int sparseCount = 0;
                int arrListCount = 0;
                for (DexScanner.FieldInfo ff : scanner.getFields(f.typeDesc)) {
                    if (ff.isStatic) continue;
                    if ("Landroid/util/SparseIntArray;".equals(ff.typeDesc)) sparseCount++;
                    else if ("Ljava/util/ArrayList;".equals(ff.typeDesc)) arrListCount++;
                }
                if (sparseCount >= 3 && arrListCount == 1) {
                    if (uniqueFtvCand != null && !uniqueFtvCand.equals(f.typeDesc)) {
                        ambiguousFtv = true;
                        break;
                    }
                    uniqueFtvCand = f.typeDesc;
                }
            }
            if (!ambiguousFtv && uniqueFtvCand != null) {
                filterTabsDesc = uniqueFtvCand;
                ftvAddTab = registerFilterTabsViewMembers(ctx, scanner, filterTabsDesc);
            }
        }

        // DialogsActivity#dialogsType (used by TelegramAtmosphereHook to exclude Share/Archive/non-main dialogs)
        String dialogsTypeField = MappingContext.hasFieldNamed(scanner, dialogsActDesc, "dialogsType")
                ? "dialogsType" : null;
        if (dialogsTypeField == null) {
            for (DexScanner.MethodInfo dm : scanner.getMethods(dialogsActDesc)) {
                if (!dm.isStatic && "Z".equals(dm.returnDesc) && dm.paramDescs.length == 0
                        && dm.usesString("dialogsType")) {
                    DexScanner.FieldInfo dtFi = scanner.findInstanceFieldWrittenAfterString(
                            dialogsActDesc, dm.name, dm.paramDescs,
                            "dialogsType", dialogsActDesc, "I", 12);
                    if (dtFi != null) {
                        dialogsTypeField = dtFi.name;
                        break;
                    }
                }
            }
        }
        if (dialogsTypeField != null) {
            ctx.addField("DialogsActivity", "dialogsType", dialogsTypeField);
        }

        String folderIdField = MappingContext.hasFieldNamed(scanner, dialogsActDesc, "folderId")
                ? "folderId" : null;
        if (folderIdField == null) {
            for (DexScanner.MethodInfo dm : scanner.getMethods(dialogsActDesc)) {
                if (!dm.isStatic && "Z".equals(dm.returnDesc) && dm.paramDescs.length == 0
                        && dm.usesString("folderId")) {
                    DexScanner.FieldInfo fi = scanner.findInstanceFieldWrittenAfterString(
                            dialogsActDesc, dm.name, dm.paramDescs,
                            "folderId", dialogsActDesc, "I", 12);
                    if (fi != null) {
                        folderIdField = fi.name;
                        break;
                    }
                }
            }
        }
        if (folderIdField != null) {
            ctx.addField("DialogsActivity", "folderId", folderIdField);
        }

        String dialogsCreateView = scanner.findSingleMethod(
                dialogsActDesc, false, "Landroid/view/View;", "Landroid/content/Context;");
        if (dialogsCreateView != null) {
            ctx.addMethod("DialogsActivity", "createView", dialogsCreateView);
        }

        String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        String getFiltersMethod = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getDialogFilters")
                ? "getDialogFilters" : null;

        String ftvAddTabName = ftvAddTab;
        String updTabsMeta = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
            if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 2 || !"Z".equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            if ("updateTabsMetadata".equals(m.name) || "updateFilterTabs".equals(m.name)) {
                updTabsMeta = m.name;
                break;
            }
            if (filterTabsDesc != null && ftvAddTabName != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, m.name, m.paramDescs, filterTabsDesc)) {
                    if (ftvAddTabName.equals(ref.name)) {
                        updTabsMeta = m.name;
                        break;
                    }
                }
                if (updTabsMeta != null) break;
            }
        }
        // Fallback for forks whose FilterTabsView#addTab has a custom arity (e.g., iMe, Forkgram, Telegraph, Cherrygram)
        if (updTabsMeta == null && filterTabsDesc != null) {
            int bestInsns = -1;
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)
                        || m.paramDescs.length != 2 || !"Z".equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])) {
                    continue;
                }
                boolean callsFtv = !scanner.getCalledMethodsInMethod(
                        dialogsActDesc, m.name, m.paramDescs, filterTabsDesc).isEmpty();
                if (!callsFtv) continue;
                boolean callsGetFilters = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                    if (ref.paramDescs.length == 0 && "Ljava/util/ArrayList;".equals(ref.returnDesc)
                            && (getFiltersMethod == null || getFiltersMethod.equals(ref.name))) {
                        callsGetFilters = true;
                        break;
                    }
                }
                if (callsGetFilters && m.getInsnsSize() > bestInsns) {
                    bestInsns = m.getInsnsSize();
                    updTabsMeta = m.name;
                }
            }
        }
        if (updTabsMeta != null) {
            ctx.addMethod("DialogsActivity", "updateTabsMetadata", updTabsMeta);
            String dialogFilterDesc = null;
            String dialogFilterIsDefault = null;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    dialogsActDesc, updTabsMeta, new String[]{"Z", "Z"}, null)) {
                if (getFiltersMethod == null && msgCtrlDesc.equals(ref.ownerDesc)
                        && ref.paramDescs.length == 0 && "Ljava/util/ArrayList;".equals(ref.returnDesc)) {
                    getFiltersMethod = ref.name;
                } else if (dialogFilterIsDefault == null && ref.paramDescs.length == 0
                        && "Z".equals(ref.returnDesc)
                        && !ref.ownerDesc.startsWith("Ljava/") && !ref.ownerDesc.startsWith("Landroid/")
                        && !ref.ownerDesc.equals(msgCtrlDesc) && !ref.ownerDesc.equals(dialogsActDesc)
                        && (filterTabsDesc == null || !ref.ownerDesc.equals(filterTabsDesc))) {
                    int strCount = 0;
                    int listCount = 0;
                    for (DexScanner.FieldInfo f : scanner.getFields(ref.ownerDesc)) {
                        if (!f.isStatic) {
                            if ("Ljava/lang/String;".equals(f.typeDesc)) strCount++;
                            else if ("Ljava/util/ArrayList;".equals(f.typeDesc)) listCount++;
                        }
                    }
                    if (strCount >= 1 && listCount >= 4) {
                        dialogFilterDesc = ref.ownerDesc;
                        dialogFilterIsDefault = "isDefault".equals(ref.name) || MappingContext.hasMethodNamed(
                                scanner, ref.ownerDesc, "isDefault") ? "isDefault" : ref.name;
                    }
                }
            }
            if (dialogFilterDesc != null && dialogFilterIsDefault != null) {
                ctx.addClass(ClassNames.DIALOG_FILTER, dialogFilterDesc);
                ctx.addMethod("DialogFilter", "isDefault", dialogFilterIsDefault);
            }
        }
        if (getFiltersMethod != null) {
            ctx.addMethod("MessagesController", "getDialogFilters", getFiltersMethod);
            recordDialogFilterCallers(ctx, scanner, dialogsActDesc, msgCtrlDesc, getFiltersMethod, updTabsMeta, "DialogsActivity");
        }
        resolveFilterTabsDelegateImpl(ctx, scanner, filterTabsDesc, dialogsActDesc, msgCtrlDesc, updTabsMeta);
        resolveDialogFolderAndTabTargets(ctx, scanner, dialogsActDesc, filterTabsDesc, msgCtrlDesc);

        if (actionBarDesc == null || scanner.getMethods(actionBarDesc).isEmpty()) {
            String rawActionBar = "Lorg/telegram/ui/ActionBar/ActionBar;";
            if (!scanner.getMethods(rawActionBar).isEmpty()) {
                actionBarDesc = rawActionBar;
            }
        }

        // Locate updateProxyButton fallback (takes boolean(s) and uses "proxy_enabled"), e.g. when setConnected is inlined
        DexScanner.MethodInfo proxyUpdateFallback = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length < 1 || m.paramDescs.length > 2) continue;
            boolean allBool = true;
            for (String p : m.paramDescs) {
                if (!"Z".equals(p)) {
                    allBool = false;
                    break;
                }
            }
            if (allBool && m.usesString("proxy_enabled")) {
                if (proxyUpdateFallback == null || m.paramDescs.length == 2) {
                    proxyUpdateFallback = m;
                }
            }
        }

        Set<String> updateReadFields = new HashSet<>();
        Set<String> updateWrittenOwners = new HashSet<>();
        if (proxyUpdateFallback != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    dialogsActDesc, proxyUpdateFallback.name, proxyUpdateFallback.paramDescs, dialogsActDesc)) {
                updateReadFields.add(rf.name);
            }
            updateWrittenOwners.addAll(scanner.getWrittenFieldsGroupedByOwner(
                    dialogsActDesc, proxyUpdateFallback.name, proxyUpdateFallback.paramDescs).keySet());
        }

        String proxyDrawableDesc = null;
        String proxyDrawableFieldName = null;
        String setConnectedName = null;
        List<DexScanner.FieldInfo> daFields = scanner.getFields(dialogsActDesc);
        for (DexScanner.FieldInfo f : daFields) {
            if (f.isStatic || f.typeDesc.startsWith("Landroid/")) continue;
            if (!scanner.isSubclassOf(f.typeDesc, "Landroid/graphics/drawable/Drawable;")) continue;
            String setConn = scanner.findSingleMethod(f.typeDesc, false, "V", "Z", "Z", "Z");
            if (setConn != null) {
                boolean betterMatch = updateReadFields.contains(f.name) || updateWrittenOwners.contains(f.typeDesc);
                if (proxyDrawableDesc == null || betterMatch) {
                    proxyDrawableDesc = f.typeDesc;
                    proxyDrawableFieldName = f.name;
                    setConnectedName = setConn;
                    if (betterMatch) break;
                }
            }
        }

        // Pass 2: R8 may inline ProxyDrawable#setConnected(Z,Z,Z) (e.g. Nagram); identify ProxyDrawable by (Drawable)V + <=10 methods
        if (proxyDrawableDesc == null) {
            for (DexScanner.FieldInfo f : daFields) {
                if (f.isStatic || f.typeDesc.startsWith("Landroid/")) continue;
                if (!scanner.isSubclassOf(f.typeDesc, "Landroid/graphics/drawable/Drawable;")) continue;
                boolean hasDrawableSetter = false;
                int nonCtorInstanceMethods = 0;
                for (DexScanner.MethodInfo pm : scanner.getMethods(f.typeDesc)) {
                    if (pm.isStatic || pm.name.startsWith("<")) continue;
                    nonCtorInstanceMethods++;
                    if ("V".equals(pm.returnDesc) && pm.paramDescs.length == 1
                            && "Landroid/graphics/drawable/Drawable;".equals(pm.paramDescs[0])) {
                        hasDrawableSetter = true;
                    }
                }
                if (hasDrawableSetter && nonCtorInstanceMethods <= 10) {
                    boolean betterMatch = updateReadFields.contains(f.name) || updateWrittenOwners.contains(f.typeDesc);
                    if (proxyDrawableDesc == null || betterMatch) {
                        proxyDrawableDesc = f.typeDesc;
                        proxyDrawableFieldName = f.name;
                        if (betterMatch) break;
                    }
                }
            }
        }

        if (proxyDrawableDesc != null && proxyDrawableFieldName != null) {
            ctx.addClass(ClassNames.PROXY_DRAWABLE, proxyDrawableDesc);
            ctx.addField("DialogsActivity", "proxyDrawable", proxyDrawableFieldName);
            if (setConnectedName != null) {
                ctx.addMethod("ProxyDrawable", "setConnected", setConnectedName);
            }
        }

        if (actionBarDesc != null && !ctx.fieldMap.containsKey("ActionBar#backButtonImageView")) {
            String abBack = resolveActionBarBackButtonField(scanner, actionBarDesc);
            if (abBack != null) {
                ctx.addField("ActionBar", "backButtonImageView", abBack);
            }
        }

        if (dialogsActDesc != null && !ctx.fieldMap.containsKey("DialogsActivity#viewPages")) {
            String vpField = resolveDialogsViewPagesField(scanner, dialogsActDesc);
            if (vpField != null) {
                ctx.addField("DialogsActivity", "viewPages", vpField);
            }
        }

        String menuItemDesc = null;
        if (actionBarDesc != null) {
            String createViewTarget = dialogsCreateView != null ? dialogsCreateView : "createView";
            for (int pass = 0; pass < 2 && menuItemDesc == null; pass++) {
                boolean requireActionBarPkg = (pass == 0);
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, createViewTarget, new String[]{"Landroid/content/Context;"}, actionBarDesc)) {
                    if (ref.paramDescs.length != 0 || ref.returnDesc == null) {
                        continue;
                    }
                    boolean menuPkgOk = requireActionBarPkg
                            ? ref.returnDesc.startsWith("Lorg/telegram/ui/ActionBar/")
                            : (ref.returnDesc.startsWith("L")
                                && !ref.returnDesc.startsWith("Landroid/") && !ref.returnDesc.startsWith("Ljava/"));
                    if (!menuPkgOk || !scanner.isSubclassOf(ref.returnDesc, "Landroid/widget/LinearLayout;")) {
                        continue;
                    }
                    DexScanner.MethodInfo bestDrawableMethod = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(ref.returnDesc)) {
                        if (m.isStatic || m.returnDesc == null) continue;
                        boolean sig2 = m.paramDescs.length == 2
                                && "I".equals(m.paramDescs[0])
                                && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[1]);
                        boolean sig4 = m.paramDescs.length == 4
                                && "I".equals(m.paramDescs[0])
                                && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[1])
                                && "I".equals(m.paramDescs[2])
                                && ("Ljava/lang/String;".equals(m.paramDescs[3]) || "Ljava/lang/CharSequence;".equals(m.paramDescs[3]));
                        if (sig2 || sig4) {
                            boolean itemPkgOk = requireActionBarPkg
                                    ? m.returnDesc.startsWith("Lorg/telegram/ui/ActionBar/")
                                    : (m.returnDesc.startsWith("L")
                                        && !m.returnDesc.startsWith("Landroid/") && !m.returnDesc.startsWith("Ljava/")
                                        && (scanner.isSubclassOf(m.returnDesc, "Landroid/widget/FrameLayout;")
                                            || scanner.isSubclassOf(m.returnDesc, "Landroid/view/View;")));
                            if (itemPkgOk) {
                                if (sig2) {
                                    bestDrawableMethod = m;
                                    break;
                                }
                                if (bestDrawableMethod == null) {
                                    bestDrawableMethod = m;
                                }
                            }
                        }
                    }
                    if (bestDrawableMethod != null) {
                        ctx.addMethod("ActionBar", "createMenu", ref.name);
                        ctx.addClass(ClassNames.ACTION_BAR_MENU, ref.returnDesc);
                        ctx.addMethod("ActionBarMenu", "addItemDrawable", bestDrawableMethod.name);
                        menuItemDesc = bestDrawableMethod.returnDesc;
                        break;
                    }
                }
            }
            // Fallback (e.g. Telegraph): scan ActionBar's own methods for ActionBarMenu (never pick getMenu!)
            if (menuItemDesc == null) {
                for (DexScanner.MethodInfo abm : scanner.getMethods(actionBarDesc)) {
                    if (abm.isStatic || abm.paramDescs.length != 0 || abm.returnDesc == null) continue;
                    if ("getActionMode".equals(abm.name) || "getMenu".equals(abm.name)) continue;
                    if (!abm.returnDesc.startsWith("L") || abm.returnDesc.startsWith("Landroid/") || abm.returnDesc.startsWith("Ljava/")) continue;
                    if (!scanner.isSubclassOf(abm.returnDesc, "Landroid/widget/LinearLayout;")) continue;
                    if (!"createMenu".equals(abm.name) && abm.getInsnsSize() < 15) continue;
                    String createMenuName = MappingContext.hasZeroArgMethodNamed(scanner, actionBarDesc, "createMenu")
                            ? "createMenu" : abm.name;
                    DexScanner.MethodInfo bestDrawableMethod = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(abm.returnDesc)) {
                        if (m.isStatic || m.returnDesc == null) continue;
                        boolean sig2 = m.paramDescs.length == 2
                                && "I".equals(m.paramDescs[0])
                                && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[1]);
                        boolean sig4 = m.paramDescs.length == 4
                                && "I".equals(m.paramDescs[0])
                                && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[1])
                                && "I".equals(m.paramDescs[2])
                                && ("Ljava/lang/String;".equals(m.paramDescs[3]) || "Ljava/lang/CharSequence;".equals(m.paramDescs[3]));
                        if ((sig2 || sig4)
                                && (scanner.isSubclassOf(m.returnDesc, "Landroid/widget/FrameLayout;")
                                    || scanner.isSubclassOf(m.returnDesc, "Landroid/view/View;"))) {
                            if (sig2) {
                                bestDrawableMethod = m;
                                break;
                            }
                            if (bestDrawableMethod == null) {
                                bestDrawableMethod = m;
                            }
                        }
                    }
                    if (bestDrawableMethod != null) {
                        ctx.addMethod("ActionBar", "createMenu", createMenuName);
                        ctx.addClass(ClassNames.ACTION_BAR_MENU, abm.returnDesc);
                        ctx.addMethod("ActionBarMenu", "addItemDrawable", bestDrawableMethod.name);
                        menuItemDesc = bestDrawableMethod.returnDesc;
                        break;
                    }
                }
            }

            // Resolve ActionBar#getActionMode, createActionMode, actionMode field, and DialogsActivity ActionMode hooks
            String resolvedAbmDesc = ctx.resolvedDescOrRaw(ClassNames.ACTION_BAR_MENU);
            String abCreateMenuName = ctx.methodMap.get("ActionBar#createMenu");
            String abCreateActionMode = null;
            String abGetActionMode = null;
            for (DexScanner.MethodInfo abm : scanner.getMethods(actionBarDesc)) {
                if (abm.isStatic || !resolvedAbmDesc.equals(abm.returnDesc)) continue;
                if (abm.paramDescs.length == 0) {
                    if ("getActionMode".equals(abm.name)) {
                        abGetActionMode = abm.name;
                    } else if (abGetActionMode == null && (abCreateMenuName == null || !abCreateMenuName.equals(abm.name))
                            && abm.getInsnsSize() <= 8) {
                        abGetActionMode = abm.name;
                    }
                } else if ((abm.paramDescs.length == 2 && "Z".equals(abm.paramDescs[0]) && "Ljava/lang/String;".equals(abm.paramDescs[1]))
                        || (abm.paramDescs.length == 1 && "Ljava/lang/String;".equals(abm.paramDescs[0]))) {
                    abCreateActionMode = abm.name;
                }
            }
            if (abGetActionMode != null) {
                ctx.addMethod("ActionBar", "getActionMode", abGetActionMode);
            }
            String amField = MappingContext.hasFieldNamed(scanner, actionBarDesc, "actionMode") ? "actionMode" : null;
            if (abCreateActionMode != null) {
                ctx.addMethod("ActionBar", "createActionMode", abCreateActionMode);
                if (amField == null) {
                    for (DexScanner.MethodInfo abm : scanner.getMethods(actionBarDesc)) {
                        if (!abm.isStatic && abCreateActionMode.equals(abm.name) && abm.codeOff != 0) {
                            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                    actionBarDesc, abm.name, abm.paramDescs, actionBarDesc)) {
                                if (resolvedAbmDesc.equals(wf.typeDesc)
                                        || scanner.isSubclassOf(wf.typeDesc, resolvedAbmDesc)) {
                                    amField = wf.name;
                                    break;
                                }
                            }
                        }
                        if (amField != null) break;
                    }
                }
            }
            if (amField == null && abGetActionMode != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        actionBarDesc, abGetActionMode, new String[0], actionBarDesc)) {
                    if (resolvedAbmDesc.equals(rf.typeDesc)
                            || scanner.isSubclassOf(rf.typeDesc, resolvedAbmDesc)) {
                        amField = rf.name;
                        break;
                    }
                }
            }
            if (amField != null) {
                ctx.addField("ActionBar", "actionMode", amField);
            }
            String abHideActionMode = MappingContext.hasZeroArgMethodNamed(scanner, actionBarDesc, "hideActionMode")
                    ? "hideActionMode" : null;
            if (abHideActionMode == null && amField != null) {
                String uniqueHide = null;
                boolean multiHide = false;
                for (DexScanner.MethodInfo abm : scanner.getMethods(actionBarDesc)) {
                    if (!abm.isStatic && "V".equals(abm.returnDesc) && abm.paramDescs.length == 0
                            && abm.getInsnsSize() >= 150 && abm.readsFieldNamed(amField)) {
                        if (uniqueHide == null) uniqueHide = abm.name;
                        else if (!uniqueHide.equals(abm.name)) multiHide = true;
                    }
                }
                if (!multiHide && uniqueHide != null) {
                    abHideActionMode = uniqueHide;
                }
            }
            if (abHideActionMode != null) {
                ctx.addMethod("ActionBar", "hideActionMode", abHideActionMode);
            }

            String abSearchVisField = MappingContext.hasFieldNamed(scanner, actionBarDesc, "isSearchFieldVisible")
                    ? "isSearchFieldVisible" : null;
            if (abSearchVisField == null) {
                DexScanner.MethodInfo searchVisMethod = null;
                boolean multiVis = false;
                for (DexScanner.MethodInfo abm : scanner.getMethods(actionBarDesc)) {
                    if (!abm.isStatic && "V".equals(abm.returnDesc) && abm.paramDescs.length == 1
                            && "Z".equals(abm.paramDescs[0]) && abm.getInsnsSize() >= 180) {
                        if (searchVisMethod == null) searchVisMethod = abm;
                        else multiVis = true;
                    }
                }
                if (!multiVis && searchVisMethod != null) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            actionBarDesc, searchVisMethod.name, searchVisMethod.paramDescs, actionBarDesc)) {
                        if ("Z".equals(wf.typeDesc)) {
                            abSearchVisField = wf.name;
                            break;
                        }
                    }
                }
            }
            if (abSearchVisField != null) {
                ctx.addField("ActionBar", "isSearchFieldVisible", abSearchVisField);
            }
            if (dialogsActDesc != null) {
                String daCreateAM = MappingContext.hasMethodNamed(scanner, dialogsActDesc, "createActionMode")
                        ? "createActionMode" : null;
                String daPerf5 = null;
                String daPerf4 = null;
                String daSelDialogs = MappingContext.hasFieldNamed(scanner, dialogsActDesc, "selectedDialogs")
                        ? "selectedDialogs" : null;
                for (DexScanner.MethodInfo dm : scanner.getMethods(dialogsActDesc)) {
                    if (dm.isStatic || dm.codeOff == 0) continue;
                    if (daCreateAM == null && abCreateActionMode != null && "V".equals(dm.returnDesc)
                            && dm.paramDescs.length == 1 && "Ljava/lang/String;".equals(dm.paramDescs[0])) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                dialogsActDesc, dm.name, dm.paramDescs, actionBarDesc)) {
                            if (abCreateActionMode.equals(ref.name)) {
                                daCreateAM = dm.name;
                                break;
                            }
                        }
                    }
                    if ("V".equals(dm.returnDesc) && dm.paramDescs.length == 5
                            && "Ljava/util/ArrayList;".equals(dm.paramDescs[0])
                            && "I".equals(dm.paramDescs[1]) && "Z".equals(dm.paramDescs[2])
                            && "Z".equals(dm.paramDescs[3]) && "Ljava/util/HashSet;".equals(dm.paramDescs[4])) {
                        daPerf5 = dm.name;
                    } else if ("V".equals(dm.returnDesc) && dm.paramDescs.length == 4
                            && "Ljava/util/ArrayList;".equals(dm.paramDescs[0])
                            && "I".equals(dm.paramDescs[1]) && "Z".equals(dm.paramDescs[2])
                            && "Z".equals(dm.paramDescs[3])) {
                        daPerf4 = dm.name;
                    }
                    if (daSelDialogs == null && "Z".equals(dm.returnDesc) && dm.paramDescs.length == 2
                            && (("J".equals(dm.paramDescs[0]) && "Landroid/view/View;".equals(dm.paramDescs[1]))
                                    || ("Landroid/view/View;".equals(dm.paramDescs[0]) && "J".equals(dm.paramDescs[1])))) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                dialogsActDesc, dm.name, dm.paramDescs, dialogsActDesc)) {
                            if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                                daSelDialogs = rf.name;
                                break;
                            }
                        }
                    }
                }
                if (daCreateAM != null) {
                    ctx.addMethod("DialogsActivity", "createActionMode", daCreateAM);
                }
                if (daPerf5 != null || daPerf4 != null) {
                    ctx.addMethod("DialogsActivity", "performSelectedDialogsAction", daPerf5 != null ? daPerf5 : daPerf4);
                }
                if (daSelDialogs != null) {
                    ctx.addField("DialogsActivity", "selectedDialogs", daSelDialogs);
                }
            }
            HiddenChatsResolver.resolveHiddenChatsUiTargets(ctx, scanner, dialogsActDesc, actionBarDesc);
        }
        if (menuItemDesc != null) {
            ctx.addClass("org.telegram.ui.ActionBar.ActionBarMenuItem", menuItemDesc);
            String lazilyAddSubItem = null;
            String addSubItem = null;
            String lazyItemDesc = null;
            String addColoredGap = null;
            String gapViewDesc = null;
            String popupLayoutDesc = ctx.resolvedDescOrRaw(ClassNames.ACTION_BAR_POPUP_WINDOW_LAYOUT);
            for (DexScanner.MethodInfo mm : scanner.getMethods(menuItemDesc)) {
                if (!mm.isStatic && mm.paramDescs.length == 0 && "getPopupLayout".equals(mm.name)
                        && mm.returnDesc.startsWith("L")) {
                    popupLayoutDesc = mm.returnDesc;
                    break;
                }
            }
            for (DexScanner.MethodInfo mm : scanner.getMethods(menuItemDesc)) {
                if (mm.isStatic) continue;
                if (mm.paramDescs.length == 3
                        && "I".equals(mm.paramDescs[0]) && "I".equals(mm.paramDescs[1])
                        && ("Ljava/lang/CharSequence;".equals(mm.paramDescs[2]) || "Ljava/lang/String;".equals(mm.paramDescs[2]))) {
                    String retSup = scanner.getSuperClass(mm.returnDesc);
                    if ("Ljava/lang/Object;".equals(retSup)) {
                        if ("lazilyAddSubItem".equals(mm.name) || lazilyAddSubItem == null) {
                            lazilyAddSubItem = mm.name;
                            lazyItemDesc = mm.returnDesc;
                        }
                    } else if (!"V".equals(mm.returnDesc)) {
                        if ("addSubItem".equals(mm.name) || addSubItem == null) {
                            addSubItem = mm.name;
                        }
                    }
                } else if (mm.paramDescs.length == 1 && "I".equals(mm.paramDescs[0])
                        && !"V".equals(mm.returnDesc)
                        && "Landroid/widget/FrameLayout;".equals(scanner.getSuperClass(mm.returnDesc))) {
                    if ("addColoredGap".equals(mm.name) || addColoredGap == null) {
                        addColoredGap = mm.name;
                        gapViewDesc = mm.returnDesc;
                    }
                }
            }
            String addLazyItems = null;
            String addLazyFallback = null;
            for (DexScanner.MethodInfo mm : scanner.getMethods(menuItemDesc)) {
                if (mm.isStatic || !"V".equals(mm.returnDesc) || mm.paramDescs.length != 0 || mm.codeOff == 0) continue;
                if ("layoutLazyItems".equals(mm.name) || "addLazyItems".equals(mm.name)) {
                    addLazyItems = mm.name;
                    if ("layoutLazyItems".equals(mm.name)) break;
                    continue;
                }
                boolean callsPopupAddView = false;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        menuItemDesc, mm.name, mm.paramDescs, popupLayoutDesc)) {
                    if ("addView".equals(mr.name) && mr.paramDescs.length == 1
                            && "Landroid/view/View;".equals(mr.paramDescs[0])) {
                        callsPopupAddView = true;
                        break;
                    }
                }
                if (callsPopupAddView) {
                    if (addLazyFallback == null) {
                        addLazyFallback = mm.name;
                    }
                    continue;
                }
                if (lazyItemDesc != null) {
                    boolean usesLazyItem = !scanner.getReadInstanceFieldsInMethod(
                            menuItemDesc, mm.name, mm.paramDescs, lazyItemDesc).isEmpty();
                    if (!usesLazyItem) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                menuItemDesc, mm.name, mm.paramDescs, lazyItemDesc)) {
                            boolean retOk = "V".equals(mr.returnDesc)
                                    || (mr.returnDesc != null && mr.returnDesc.startsWith("L"));
                            boolean direct = mr.paramDescs.length == 1
                                    && menuItemDesc.equals(mr.paramDescs[0]);
                            boolean r8Bridge = mr.paramDescs.length == 2
                                    && lazyItemDesc.equals(mr.paramDescs[0])
                                    && menuItemDesc.equals(mr.paramDescs[1]);
                            if (retOk && (direct || r8Bridge)) {
                                usesLazyItem = true;
                                break;
                            }
                        }
                    }
                    if (usesLazyItem) {
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                menuItemDesc, mm.name, mm.paramDescs, "Ljava/util/ArrayList;")) {
                            if ("clear".equals(mr.name) && mr.paramDescs.length == 0) {
                                addLazyFallback = mm.name;
                                break;
                            }
                        }
                    }
                }
            }
            if (addLazyItems == null) {
                addLazyItems = addLazyFallback;
            }
            if (lazilyAddSubItem != null) ctx.addMethod("ActionBarMenuItem", "lazilyAddSubItem", lazilyAddSubItem);
            if (addSubItem != null) ctx.addMethod("ActionBarMenuItem", "addSubItem", addSubItem);
            if (addColoredGap != null) ctx.addMethod("ActionBarMenuItem", "addColoredGap", addColoredGap);
            if (gapViewDesc != null) ctx.addClass(ClassNames.ACTION_BAR_POPUP_GAP_VIEW, gapViewDesc);
            if (addLazyItems != null) ctx.addMethod("ActionBarMenuItem", "addLazyItems", addLazyItems);
            if (chatActDesc != null) {
                String headerFld = null;
                if (MappingContext.hasFieldNamed(scanner, chatActDesc, "headerItem")) {
                    headerFld = "headerItem";
                } else {
                    String chatCreateView = ctx.methodMap.getOrDefault("ChatActivity#createView", "createView");
                    Map<String, Integer> readCounts = new LinkedHashMap<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            chatActDesc, chatCreateView, new String[]{"Landroid/content/Context;"}, chatActDesc)) {
                        if (menuItemDesc.equals(rf.typeDesc)) {
                            readCounts.put(rf.name, readCounts.getOrDefault(rf.name, 0) + 1);
                        }
                    }
                    int bestCount = 0;
                    for (Map.Entry<String, Integer> e : readCounts.entrySet()) {
                        if (e.getValue() > bestCount) {
                            bestCount = e.getValue();
                            headerFld = e.getKey();
                        }
                    }
                    if (headerFld == null) {
                        for (DexScanner.FieldInfo f : scanner.getFields(chatActDesc)) {
                            if (!f.isStatic && menuItemDesc.equals(f.typeDesc)) {
                                headerFld = f.name;
                                break;
                            }
                        }
                    }
                }
                if (headerFld != null) ctx.addField("ChatActivity", "headerItem", headerFld);
            }
        }

        boolean resolvedUpdateProxy = false;
        if (proxyDrawableDesc != null && setConnectedName != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc)) continue;
                boolean callsSetConn = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, m.name, m.paramDescs, proxyDrawableDesc)) {
                    if (setConnectedName.equals(ref.name)) {
                        callsSetConn = true;
                        break;
                    }
                }
                if (callsSetConn) {
                    ctx.addMethod("DialogsActivity", "updateProxyButton", m.name);
                    resolvedUpdateProxy = true;
                    break;
                }
            }
        }
        if (!resolvedUpdateProxy && proxyUpdateFallback != null) {
            ctx.addMethod("DialogsActivity", "updateProxyButton", proxyUpdateFallback.name);
        }
        resolveDialogsActivityDownloads(ctx, scanner, dialogsActDesc, ctx.methodMap.get("DialogsActivity#updateProxyButton"));

        String overflowItemName = null;
        String updateHeaderVisName = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            int selfVoidCalls = 0;
            boolean callsAlphaHelper = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    dialogsActDesc, m.name, m.paramDescs, null)) {
                if (dialogsActDesc.equals(ref.ownerDesc) && ref.paramDescs.length == 0 && "V".equals(ref.returnDesc)) {
                    selfVoidCalls++;
                } else if (ref.paramDescs.length == 2
                        && "Landroid/view/View;".equals(ref.paramDescs[0])
                        && "F".equals(ref.paramDescs[1])
                        && "V".equals(ref.returnDesc)) {
                    callsAlphaHelper = true;
                }
            }
            if (callsAlphaHelper && selfVoidCalls >= 3) {
                updateHeaderVisName = m.name;
                ctx.addMethod("DialogsActivity", "updateHeaderVisibility", m.name);
                if (menuItemDesc != null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            dialogsActDesc, m.name, m.paramDescs, dialogsActDesc)) {
                        if (menuItemDesc.equals(rf.typeDesc)) {
                            overflowItemName = rf.name;
                            ctx.addField("DialogsActivity", "overflowItem", rf.name);
                            break;
                        }
                    }
                }
                break;
            }
        }

        String showMenuName = scanner.findMethodByString(dialogsActDesc, "proxy_enabled", false, "V");
        if (showMenuName == null) {
            int bestAddCalls = 1;
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                int addCalls = 0;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, m.name, m.paramDescs, null)) {
                    if (ref.ownerDesc.startsWith("L")
                            && !ref.ownerDesc.startsWith("Ljava/") && !ref.ownerDesc.startsWith("Landroid/")
                            && ("V".equals(ref.returnDesc) || ref.ownerDesc.equals(ref.returnDesc))
                            && isItemOptionsIconAddParams(ref.paramDescs)) {
                        addCalls++;
                    }
                }
                if (addCalls > bestAddCalls) {
                    bestAddCalls = addCalls;
                    showMenuName = m.name;
                }
            }
        }
        String itemOptionsDesc = null;
        if (showMenuName != null) {
            ctx.addMethod("DialogsActivity", "showOverflowMenu", showMenuName);
            String[] noParams = new String[0];
            String addViewName = null;
            String subItemDesc = null;
            String subItemFieldName = null;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    dialogsActDesc, showMenuName, noParams, null)) {
                if (ref.ownerDesc.startsWith("Lorg/telegram/ui/Components/")
                        && ("V".equals(ref.returnDesc) || ref.ownerDesc.equals(ref.returnDesc))
                        && ref.paramDescs.length == 1
                        && ref.paramDescs[0].startsWith("Lorg/telegram/ui/ActionBar/")
                        && isActionBarMenuSubItem(scanner, ref.paramDescs[0], menuItemDesc)) {
                    itemOptionsDesc = ref.ownerDesc;
                    addViewName = ref.name;
                    subItemDesc = ref.paramDescs[0];
                    ctx.addClass(ClassNames.ITEM_OPTIONS, itemOptionsDesc);
                    break;
                }
            }
            if (itemOptionsDesc == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, showMenuName, noParams, null)) {
                    if (ref.ownerDesc.startsWith("L")
                            && !ref.ownerDesc.startsWith("Ljava/") && !ref.ownerDesc.startsWith("Landroid/")
                            && ("V".equals(ref.returnDesc) || ref.ownerDesc.equals(ref.returnDesc))
                            && isItemOptionsIconAddParams(ref.paramDescs)) {
                        itemOptionsDesc = ref.ownerDesc;
                        ctx.addClass(ClassNames.ITEM_OPTIONS, itemOptionsDesc);
                        break;
                    }
                }
            }
            if (itemOptionsDesc != null && addViewName == null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        dialogsActDesc, showMenuName, noParams, itemOptionsDesc)) {
                    if (("V".equals(ref.returnDesc) || itemOptionsDesc.equals(ref.returnDesc))
                            && ref.paramDescs.length == 1
                            && ref.paramDescs[0].startsWith("L")
                            && !ref.paramDescs[0].startsWith("Ljava/")
                            && !ref.paramDescs[0].startsWith("Landroid/")
                            && scanner.isSubclassOf(ref.paramDescs[0], "Landroid/widget/FrameLayout;")
                            && isActionBarMenuSubItem(scanner, ref.paramDescs[0], menuItemDesc)) {
                        addViewName = ref.name;
                        subItemDesc = ref.paramDescs[0];
                        break;
                    }
                }
            }
            if (itemOptionsDesc != null) {
                String addIconName = resolveItemOptionsAddIconMethod(scanner, itemOptionsDesc);
                if (addIconName != null) {
                    ctx.addMethod("ItemOptions", "addIconItem", addIconName);
                }
            }
            if (subItemDesc != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        dialogsActDesc, showMenuName, noParams, dialogsActDesc)) {
                    if (subItemDesc.equals(rf.typeDesc)) {
                        subItemFieldName = rf.name;
                        ctx.addField("DialogsActivity", "proxySubItem", rf.name);
                        break;
                    }
                }
            }
            if (subItemFieldName == null) {
                if (MappingContext.hasFieldNamed(scanner, dialogsActDesc, "proxySubItem")) {
                    subItemFieldName = "proxySubItem";
                } else if (MappingContext.hasFieldNamed(scanner, dialogsActDesc, "proxyMenuSubItem")) {
                    subItemFieldName = "proxyMenuSubItem";
                } else {
                    String updProxyName = ctx.methodMap.get("DialogsActivity#updateProxyButton");
                    if (updProxyName != null) {
                        for (DexScanner.MethodInfo dm : scanner.getMethods(dialogsActDesc)) {
                            if (dm.isStatic || !updProxyName.equals(dm.name) || dm.codeOff == 0) continue;
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                    dialogsActDesc, dm.name, dm.paramDescs, dialogsActDesc)) {
                                if (rf.typeDesc != null && rf.typeDesc.startsWith("L")
                                        && !rf.typeDesc.startsWith("Landroid/") && !rf.typeDesc.startsWith("Ljava/")
                                        && scanner.isSubclassOf(rf.typeDesc, "Landroid/widget/FrameLayout;")
                                        && isActionBarMenuSubItem(scanner, rf.typeDesc, menuItemDesc)) {
                                    subItemFieldName = rf.name;
                                    subItemDesc = rf.typeDesc;
                                    break;
                                }
                            }
                            if (subItemFieldName != null) break;
                        }
                    }
                }
                if (subItemFieldName != null) {
                    ctx.addField("DialogsActivity", "proxySubItem", subItemFieldName);
                }
            }
            if (overflowItemName == null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        dialogsActDesc, showMenuName, noParams, dialogsActDesc)) {
                    boolean typeMatch = (menuItemDesc != null && menuItemDesc.equals(rf.typeDesc))
                            || (menuItemDesc == null
                                && rf.typeDesc.startsWith("L")
                                && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")
                                && !rf.typeDesc.startsWith("[")
                                && !rf.name.equals(subItemFieldName)
                                && (subItemDesc == null || !subItemDesc.equals(rf.typeDesc)));
                    if (typeMatch) {
                        overflowItemName = rf.name;
                        ctx.addField("DialogsActivity", "overflowItem", overflowItemName);
                        break;
                    }
                }
            }
            if (itemOptionsDesc != null) {
                List<DexScanner.MethodRef> optCalls = scanner.getCalledMethodsInMethod(
                        dialogsActDesc, showMenuName, noParams, itemOptionsDesc);
                String exactGap = MappingContext.hasZeroArgMethodNamed(scanner, itemOptionsDesc, "addGap")
                        ? "addGap" : null;
                String exactShow = MappingContext.hasZeroArgMethodNamed(scanner, itemOptionsDesc, "show")
                        ? "show" : null;
                if (addViewName != null) {
                    int addIdx = -1;
                    for (int i = 0; i < optCalls.size(); i++) {
                        DexScanner.MethodRef c = optCalls.get(i);
                        if (addViewName.equals(c.name) && c.paramDescs.length == 1) {
                            addIdx = i;
                            break;
                        }
                    }
                    String addGapName = exactGap;
                    if (addGapName == null && addIdx >= 0) {
                        for (int i = addIdx - 1; i >= 0; i--) {
                            DexScanner.MethodRef c = optCalls.get(i);
                            if (c.paramDescs.length == 0
                                    && ("V".equals(c.returnDesc) || itemOptionsDesc.equals(c.returnDesc))) {
                                addGapName = c.name;
                                break;
                            }
                        }
                    }
                    if (addGapName != null) {
                        ctx.addMethod("ItemOptions", "addGap", addGapName);
                    }
                    String showName = exactShow;
                    if (showName == null && addIdx >= 0) {
                        for (int i = addIdx + 1; i < optCalls.size(); i++) {
                            DexScanner.MethodRef c = optCalls.get(i);
                            if (c.paramDescs.length == 0
                                    && (addGapName == null || !addGapName.equals(c.name))
                                    && ("V".equals(c.returnDesc) || itemOptionsDesc.equals(c.returnDesc))) {
                                showName = c.name;
                                break;
                            }
                        }
                    }
                    if (showName != null) {
                        ctx.addMethod("ItemOptions", "show", showName);
                    }
                } else {
                    String gapMethod = exactGap;
                    int firstAdd = -1;
                    int lastAdd = -1;
                    for (int i = 0; i < optCalls.size(); i++) {
                        DexScanner.MethodRef c = optCalls.get(i);
                        if (isItemOptionsIconAddParams(c.paramDescs)) {
                            if (firstAdd < 0) firstAdd = i;
                            lastAdd = i;
                        }
                    }
                    if (gapMethod == null && firstAdd >= 0 && lastAdd > firstAdd) {
                        for (int i = firstAdd + 1; i < lastAdd; i++) {
                            DexScanner.MethodRef c = optCalls.get(i);
                            if (c.paramDescs.length == 0
                                    && ("V".equals(c.returnDesc) || itemOptionsDesc.equals(c.returnDesc))) {
                                gapMethod = c.name;
                                break;
                            }
                        }
                    }
                    if (gapMethod != null) {
                        ctx.addMethod("ItemOptions", "addGap", gapMethod);
                    }
                    String showMethod = exactShow;
                    if (showMethod == null && lastAdd >= 0) {
                        for (int i = lastAdd + 1; i < optCalls.size(); i++) {
                            DexScanner.MethodRef c = optCalls.get(i);
                            if (c.paramDescs.length == 0
                                    && ("V".equals(c.returnDesc) || itemOptionsDesc.equals(c.returnDesc))
                                    && (gapMethod == null || !gapMethod.equals(c.name))) {
                                showMethod = c.name;
                                break;
                            }
                        }
                    }
                    if (showMethod != null) {
                        ctx.addMethod("ItemOptions", "show", showMethod);
                    }
                }
            }
        }

        if (updateHeaderVisName == null && overflowItemName != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
                    boolean readsOverflow = false;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            dialogsActDesc, m.name, m.paramDescs, dialogsActDesc)) {
                        if (overflowItemName.equals(rf.name)) {
                            readsOverflow = true;
                            break;
                        }
                    }
                    if (!readsOverflow) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            dialogsActDesc, m.name, m.paramDescs, null)) {
                        if (ref.paramDescs.length == 2
                                && "Landroid/view/View;".equals(ref.paramDescs[0])
                                && "F".equals(ref.paramDescs[1])
                                && "V".equals(ref.returnDesc)) {
                            ctx.addMethod("DialogsActivity", "updateHeaderVisibility", m.name);
                            updateHeaderVisName = m.name;
                            break;
                        }
                    }
                    if (updateHeaderVisName != null) break;
            }
        }
    }

    public static boolean isItemOptionsIconAddParams(String[] p) {
        if (p == null) return false;
        if (p.length == 3) {
            return "I".equals(p[0])
                    && "Ljava/lang/CharSequence;".equals(p[1])
                    && "Ljava/lang/Runnable;".equals(p[2]);
        }
        if (p.length == 4) {
            return "I".equals(p[0])
                    && "Ljava/lang/CharSequence;".equals(p[1])
                    && (("Ljava/lang/Runnable;".equals(p[2]) && "Z".equals(p[3]))
                        || ("Z".equals(p[2]) && "Ljava/lang/Runnable;".equals(p[3])));
        }
        return false;
    }

    public static String resolveItemOptionsAddIconMethod(DexScanner scanner, String itemOptionsDesc) {
        String best4Arg = null;
        int best4Score = -1;
        for (DexScanner.MethodInfo m : scanner.getMethods(itemOptionsDesc)) {
            if (m.isStatic || !("V".equals(m.returnDesc) || itemOptionsDesc.equals(m.returnDesc))) {
                continue;
            }
            if (!isItemOptionsIconAddParams(m.paramDescs)) continue;
            if (m.paramDescs.length == 3) {
                return m.name;
            }
            if ("add".equals(m.name)) {
                return "add";
            }
            int staticReads = scanner.getReadStaticFieldsInMethod(
                    itemOptionsDesc, m.name, m.paramDescs, null).size();
            int score = staticReads * 1000 + m.getInsnsSize();
            if (score > best4Score) {
                best4Score = score;
                best4Arg = m.name;
            }
        }
        return best4Arg;
    }

    private static void resolveProxyListActivity(
            MappingContext ctx, DexScanner scanner, String proxyListDesc) {
        String updateRowsName = null;
        int updateRowsParamCount = Integer.MAX_VALUE;
        java.util.LinkedHashSet<String> rowFields = new java.util.LinkedHashSet<>();

        for (DexScanner.MethodInfo m : scanner.getMethods(proxyListDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) {
                continue;
            }
            boolean isOneBool = m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0]);
            boolean isTwoBool = m.paramDescs.length == 2
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1]);
            if (!isOneBool && !isTwoBool) {
                continue;
            }
            java.util.LinkedHashSet<String> intFields = new java.util.LinkedHashSet<>();
            for (DexScanner.FieldInfo f : scanner.getWrittenFieldsInMethod(
                    proxyListDesc, m.name, m.paramDescs, proxyListDesc)) {
                if ("I".equals(f.typeDesc)) {
                    intFields.add(f.name);
                }
            }
            if ("updateRows".equals(m.name) || intFields.size() >= 4) {
                boolean prefer = updateRowsName == null
                        || "updateRows".equals(m.name)
                        || (m.paramDescs.length < updateRowsParamCount && !"updateRows".equals(updateRowsName))
                        || (m.paramDescs.length == updateRowsParamCount && intFields.size() > rowFields.size());
                if (prefer) {
                    updateRowsName = m.name;
                    updateRowsParamCount = m.paramDescs.length;
                    rowFields = intFields;
                }
                if ("updateRows".equals(m.name) && isOneBool) break;
            }
        }

        if (updateRowsName != null) {
            ctx.addMethod("ProxyListActivity", "updateRows", updateRowsName);
        }
        if (!rowFields.isEmpty()) {
            ctx.addField("ProxyListActivity", "rowFields", String.join(",", rowFields));
        }

        String listViewField = null;
        boolean listViewIsRecycler = false;
        String listAdapterField = null;
        for (DexScanner.FieldInfo f : scanner.getFields(proxyListDesc)) {
            if (f.isStatic || !f.typeDesc.startsWith("L")) continue;
            boolean isRecycler = scanner.isSubclassOf(f.typeDesc, ctx.resolvedDescOrRaw(ClassNames.RECYCLER_VIEW));
            boolean isNamedViewGroup = "listView".equals(f.name)
                    && (isRecycler || scanner.isSubclassOf(f.typeDesc, "Landroid/view/ViewGroup;"));
            if (isRecycler) {
                if (!listViewIsRecycler || "listView".equals(f.name)) {
                    listViewField = f.name;
                    listViewIsRecycler = true;
                }
            } else if (isNamedViewGroup) {
                if (listViewField == null) {
                    listViewField = f.name;
                }
            } else if (listAdapterField == null && !"Ljava/util/ArrayList;".equals(f.typeDesc)) {
                for (DexScanner.MethodInfo ctor : scanner.getMethods(f.typeDesc)) {
                    if ("<init>".equals(ctor.name)
                            && ctor.paramDescs.length == 2
                            && proxyListDesc.equals(ctor.paramDescs[0])
                            && "Landroid/content/Context;".equals(ctor.paramDescs[1])) {
                        listAdapterField = f.name;
                        break;
                    }
                }
            }
        }
        if (listViewField != null) {
            ctx.addField("ProxyListActivity", "listView", listViewField);
        }
        if (listAdapterField != null) {
            ctx.addField("ProxyListActivity", "listAdapter", listAdapterField);
        }
    }

    private static boolean isActionBarMenuSubItem(DexScanner scanner, String desc, String menuItemDesc) {
        if (desc == null || desc.equals(menuItemDesc)) return false;
        int csVoid = 0;
        boolean hasDrawable = false;
        boolean hasIntCharSeq = false;
        for (DexScanner.MethodInfo m : scanner.getMethods(desc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (m.paramDescs.length == 1) {
                if ("Ljava/lang/CharSequence;".equals(m.paramDescs[0])) csVoid++;
                else if ("Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[0])) hasDrawable = true;
            } else if (m.paramDescs.length == 2
                    && (("I".equals(m.paramDescs[0]) && "Ljava/lang/CharSequence;".equals(m.paramDescs[1]))
                            || ("Ljava/lang/CharSequence;".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])))) {
                hasIntCharSeq = true;
            }
        }
        return csVoid >= 2 && (hasDrawable || hasIntCharSeq);
    }

    private static boolean isFilterTabsAddTabSig(DexScanner.MethodInfo m) {
        if (m.isStatic || !"V".equals(m.returnDesc)) return false;
        if (m.paramDescs.length == 7) {
            return "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                    && "Ljava/lang/String;".equals(m.paramDescs[2])
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[3])
                    && "Z".equals(m.paramDescs[4]) && "Z".equals(m.paramDescs[5]) && "Z".equals(m.paramDescs[6]);
        }
        if (m.paramDescs.length == 8) {
            return "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                    && "Ljava/lang/String;".equals(m.paramDescs[2])
                    && "Ljava/lang/String;".equals(m.paramDescs[3])
                    && "Ljava/util/ArrayList;".equals(m.paramDescs[4])
                    && "Z".equals(m.paramDescs[5]) && "Z".equals(m.paramDescs[6]) && "Z".equals(m.paramDescs[7]);
        }
        return false;
    }

    private static String registerFilterTabsViewMembers(
            MappingContext ctx, DexScanner scanner, String filterTabsDesc) {
        ctx.addClass(ClassNames.FILTER_TABS_VIEW, filterTabsDesc);
        String ftvTabsField = MappingContext.hasFieldNamed(scanner, filterTabsDesc, "tabs")
                ? "tabs"
                : scanner.findSingleField(filterTabsDesc, false, "Ljava/util/ArrayList;");
        if (ftvTabsField != null) {
            ctx.addField("FilterTabsView", "tabs", ftvTabsField);
        }
        String ftvAddTab = MappingContext.hasMethodNamed(scanner, filterTabsDesc, "addTab")
                ? "addTab" : null;
        if (ftvAddTab == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(filterTabsDesc)) {
                if (isFilterTabsAddTabSig(m)) {
                    ftvAddTab = m.name;
                    break;
                }
            }
        }
        String ftvHasTab = MappingContext.hasMethodNamed(scanner, filterTabsDesc, "hasTab")
                ? "hasTab"
                : scanner.findSingleMethod(filterTabsDesc, false, "Z", "I");
        if (ftvHasTab != null) {
            ctx.addMethod("FilterTabsView", "hasTab", ftvHasTab);
        }
        String ftvSetEditing = MappingContext.hasMethodNamed(scanner, filterTabsDesc, "setIsEditing")
                ? "setIsEditing"
                : scanner.findSingleMethod(filterTabsDesc, false, "V", "Z");
        if (ftvSetEditing != null) {
            ctx.addMethod("FilterTabsView", "setIsEditing", ftvSetEditing);
        }
        String ftvScrollToTab = null;
        String tabDesc = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(filterTabsDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) continue;
            String p0 = m.paramDescs[0];
            if (p0.startsWith("L") && !p0.startsWith("Ljava/") && !p0.startsWith("Landroid/")
                    && "I".equals(m.paramDescs[1])) {
                if ("scrollToTab".equals(m.name) || ftvScrollToTab == null) {
                    ftvScrollToTab = m.name;
                    tabDesc = p0;
                    if ("scrollToTab".equals(m.name)) break;
                }
            }
        }
        if (ftvScrollToTab != null && tabDesc != null) {
            ctx.addMethod("FilterTabsView", "scrollToTab", ftvScrollToTab);
            ctx.addClass(ClassNames.FILTER_TABS_VIEW_TAB, tabDesc);
            String selectedTabField = MappingContext.hasFieldNamed(scanner, filterTabsDesc, "selectedTabId")
                    ? "selectedTabId" : null;
            if (selectedTabField == null) {
                List<String> writtenInts = new ArrayList<>();
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        filterTabsDesc, ftvScrollToTab, new String[]{tabDesc, "I"}, filterTabsDesc)) {
                    if ("I".equals(wf.typeDesc) && !writtenInts.contains(wf.name)) {
                        writtenInts.add(wf.name);
                    }
                }
                // scrollToTab writes [scrollingToChild, previousPosition, previousId, currentPosition, selectedTabId]
                if (writtenInts.size() >= 5) {
                    selectedTabField = writtenInts.get(4);
                }
            }
            if (selectedTabField != null) {
                ctx.addField("FilterTabsView", "selectedTabId", selectedTabField);
            }
            String tabIdField = MappingContext.hasFieldNamed(scanner, tabDesc, "id") ? "id" : null;
            if (tabIdField == null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        filterTabsDesc, ftvScrollToTab, new String[]{tabDesc, "I"}, tabDesc)) {
                    if ("I".equals(rf.typeDesc)) {
                        tabIdField = rf.name;
                        break;
                    }
                }
            }
            if (tabIdField != null) {
                ctx.addField("FilterTabsView$Tab", "id", tabIdField);
            }
        }
        return ftvAddTab;
    }

    /**
     * Resolves {@code DialogsActivity#filterTabsView}, {@code DialogsActivity#scrollToFolder},
     * {@code MessagesController$DialogFilter} + fields, {@code MessagesController} folder lists &amp;
     * mutators ({@code dialogFilters}, {@code dialogFiltersById}, {@code removeFilter},
     * {@code updateFilterDialogs}), and {@code MessagesStorage#deleteDialogFilter(Internal)}.
     */
    public static void resolveDialogFolderAndTabTargets(
            MappingContext ctx,
            DexScanner scanner,
            String dialogsActDesc,
            String filterTabsDesc,
            String msgCtrlDesc) {
        if (dialogsActDesc != null && filterTabsDesc != null) {
            String ftvField = MappingContext.hasFieldNamed(scanner, dialogsActDesc, "filterTabsView")
                    ? "filterTabsView" : null;
            if (ftvField == null) {
                for (DexScanner.FieldInfo fi : scanner.getFields(dialogsActDesc)) {
                    if (!fi.isStatic && (filterTabsDesc.equals(fi.typeDesc)
                            || scanner.isSubclassOf(fi.typeDesc, filterTabsDesc))) {
                        ftvField = fi.name;
                        break;
                    }
                }
            }
            if (ftvField != null) {
                ctx.addField("DialogsActivity", "filterTabsView", ftvField);
            }

            String scrollToTabName = ctx.methodMap.get("FilterTabsView#scrollToTab");
            String scrollToFolderName = null;
            int bestScrollInsns = -1;
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)
                        || m.paramDescs.length != 1 || !"I".equals(m.paramDescs[0])) {
                    continue;
                }
                if ("scrollToFolder".equals(m.name)) {
                    scrollToFolderName = m.name;
                    break;
                }
                if (scrollToTabName != null) {
                    boolean callsScrollToTab = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            dialogsActDesc, m.name, m.paramDescs, filterTabsDesc)) {
                        if (scrollToTabName.equals(ref.name)) {
                            callsScrollToTab = true;
                            break;
                        }
                    }
                    if (callsScrollToTab && m.getInsnsSize() > bestScrollInsns) {
                        bestScrollInsns = m.getInsnsSize();
                        scrollToFolderName = m.name;
                    }
                }
            }
            if (scrollToFolderName != null) {
                ctx.addMethod("DialogsActivity", "scrollToFolder", scrollToFolderName);
            }
        }

        if (msgCtrlDesc == null) return;

        // Ensure MessagesController$DialogFilter is resolved even when updateTabsMetadata delegates (e.g., iMe, Forkgram, Telegraph)
        String dfDesc = ctx.classMap.containsKey(ClassNames.DIALOG_FILTER)
                ? ctx.resolvedDescOrRaw(ClassNames.DIALOG_FILTER) : null;
        if (dfDesc == null) {
            for (DexScanner.FieldInfo fi : scanner.getFields(msgCtrlDesc)) {
                if (fi.isStatic || fi.typeDesc == null || !fi.typeDesc.startsWith("[L")
                        || fi.typeDesc.startsWith("[Ljava/") || fi.typeDesc.startsWith("[Landroid/")) {
                    continue;
                }
                String comp = fi.typeDesc.substring(1);
                int listCount = 0;
                int strCount = 0;
                for (DexScanner.FieldInfo dff : scanner.getFields(comp)) {
                    if (!dff.isStatic) {
                        if ("Ljava/util/ArrayList;".equals(dff.typeDesc)) listCount++;
                        else if ("Ljava/lang/String;".equals(dff.typeDesc)) strCount++;
                    }
                }
                if (listCount >= 4 && strCount >= 1) {
                    dfDesc = comp;
                    ctx.addClass(ClassNames.DIALOG_FILTER, dfDesc);
                    break;
                }
            }
        }
        if (dfDesc == null) return;

        String removeFilterM = null;
        String updateFilterDialogsM = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !dfDesc.equals(m.paramDescs[0])) {
                continue;
            }
            boolean callsSaRemove = false;
            boolean callsAlClear = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, null)) {
                if ("Landroid/util/SparseArray;".equals(ref.ownerDesc) && "remove".equals(ref.name)) {
                    callsSaRemove = true;
                } else if ("Ljava/util/ArrayList;".equals(ref.ownerDesc) && "clear".equals(ref.name)) {
                    callsAlClear = true;
                }
            }
            if (callsSaRemove && (removeFilterM == null || "removeFilter".equals(m.name))) {
                removeFilterM = m.name;
            }
            if (callsAlClear && (updateFilterDialogsM == null || "updateFilterDialogs".equals(m.name))) {
                updateFilterDialogsM = m.name;
            }
        }
        if (removeFilterM != null) {
            ctx.addMethod("MessagesController", "removeFilter", removeFilterM);
            String dfListF = MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "dialogFilters")
                    ? "dialogFilters" : null;
            String dfByIdF = MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "dialogFiltersById")
                    ? "dialogFiltersById" : null;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msgCtrlDesc, removeFilterM, new String[]{dfDesc}, msgCtrlDesc)) {
                if (dfListF == null && "Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                    dfListF = rf.name;
                } else if (dfByIdF == null && "Landroid/util/SparseArray;".equals(rf.typeDesc)) {
                    dfByIdF = rf.name;
                }
            }
            if (dfListF != null) ctx.addField("MessagesController", "dialogFilters", dfListF);
            if (dfByIdF != null) ctx.addField("MessagesController", "dialogFiltersById", dfByIdF);
        }
        if (updateFilterDialogsM != null) {
            ctx.addMethod("MessagesController", "updateFilterDialogs", updateFilterDialogsM);
        }

        // MessagesStorage#deleteDialogFilter / deleteDialogFilterInternal & saveDialogFilterInternal
        String msDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_STORAGE);
        DexScanner.MethodInfo msSaveInt = null;
        DexScanner.MethodInfo msDelInt = null;
        DexScanner.MethodInfo msDelWrap = null;
        if (msDesc != null && MappingContext.hasClass(scanner, msDesc)) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msDesc)) {
                if (m.isStatic || m.codeOff == 0
                        || m.paramDescs.length == 0 || !dfDesc.equals(m.paramDescs[0])) {
                    continue;
                }
                if (m.paramDescs.length >= 2 && m.getInsnsSize() >= 250
                        && ("V".equals(m.returnDesc) || "Z".equals(m.returnDesc))) {
                    if (msSaveInt == null || "saveDialogFilterInternal".equals(m.name)) {
                        msSaveInt = m;
                    }
                } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 1) {
                    if (m.getInsnsSize() >= 60) {
                        if (msDelInt == null || "deleteDialogFilterInternal".equals(m.name)) {
                            msDelInt = m;
                        }
                    } else if (m.getInsnsSize() <= 30 && !m.name.contains("lambda$")) {
                        if (msDelWrap == null || "deleteDialogFilter".equals(m.name)) {
                            msDelWrap = m;
                        }
                    }
                }
            }
            if (msDelWrap != null) {
                ctx.addMethod("MessagesStorage", "deleteDialogFilter", msDelWrap.name);
            }
            if (msDelInt != null) {
                ctx.addMethod("MessagesStorage", "deleteDialogFilterInternal", msDelInt.name);
            }
        }

        // DialogFilter fields: id, flags, localId, name, order, unreadCount, color, dialogs
        String dfId = MappingContext.hasFieldNamed(scanner, dfDesc, "id") ? "id" : null;
        if (dfId == null && msDelInt != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msDesc, msDelInt.name, msDelInt.paramDescs, dfDesc)) {
                if ("I".equals(rf.typeDesc)) {
                    dfId = rf.name;
                    break;
                }
            }
        }
        if (dfId == null && removeFilterM != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msgCtrlDesc, removeFilterM, new String[]{dfDesc}, dfDesc)) {
                if ("I".equals(rf.typeDesc)) {
                    dfId = rf.name;
                    break;
                }
            }
        }
        if (dfId != null) ctx.addField("DialogFilter", "id", dfId);

        if (!ctx.methodMap.containsKey("DialogFilter#isDefault")) {
            String isDefM = MappingContext.hasZeroArgMethodNamed(scanner, dfDesc, "isDefault") ? "isDefault" : null;
            if (isDefM == null && dfId != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(dfDesc)) {
                    if (!m.isStatic && m.codeOff != 0 && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                dfDesc, m.name, m.paramDescs, dfDesc)) {
                            if (dfId.equals(rf.name)) {
                                isDefM = m.name;
                                break;
                            }
                        }
                        if (isDefM != null) break;
                    }
                }
            }
            if (isDefM != null) {
                ctx.addMethod("DialogFilter", "isDefault", isDefM);
            }
        }

        String dfFlags = MappingContext.hasFieldNamed(scanner, dfDesc, "flags") ? "flags" : null;
        if (dfFlags == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(dfDesc)) {
                if (m.isStatic || m.codeOff == 0 || !"Z".equals(m.returnDesc) || m.paramDescs.length < 3) continue;
                Map<String, Integer> counts = new LinkedHashMap<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        dfDesc, m.name, m.paramDescs, dfDesc)) {
                    if ("I".equals(rf.typeDesc)) {
                        counts.put(rf.name, counts.getOrDefault(rf.name, 0) + 1);
                    }
                }
                int best = 0;
                for (Map.Entry<String, Integer> e : counts.entrySet()) {
                    if (e.getValue() > best) {
                        best = e.getValue();
                        dfFlags = e.getKey();
                    }
                }
                if (best >= 5) break;
            }
        }
        if (dfFlags != null) ctx.addField("DialogFilter", "flags", dfFlags);

        String dfLocalId = MappingContext.hasFieldNamed(scanner, dfDesc, "localId") ? "localId" : null;
        if (dfLocalId == null) {
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(dfDesc, "<init>", new String[0], dfDesc)) {
                if ("I".equals(wf.typeDesc)) {
                    dfLocalId = wf.name;
                    break;
                }
            }
        }
        if (dfLocalId != null) ctx.addField("DialogFilter", "localId", dfLocalId);

        String dfName = MappingContext.hasFieldNamed(scanner, dfDesc, "name") ? "name" : null;
        String dfOrder = MappingContext.hasFieldNamed(scanner, dfDesc, "order") ? "order" : null;
        String dfUnread = MappingContext.hasFieldNamed(scanner, dfDesc, "unreadCount") ? "unreadCount" : null;
        String dfColor = MappingContext.hasFieldNamed(scanner, dfDesc, "color") ? "color" : null;
        if (msSaveInt != null && (dfName == null || dfOrder == null || dfUnread == null || dfColor == null)) {
            List<String> distinctInts = new ArrayList<>();
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msDesc, msSaveInt.name, msSaveInt.paramDescs, dfDesc)) {
                if ("I".equals(rf.typeDesc) && !distinctInts.contains(rf.name)) {
                    distinctInts.add(rf.name);
                } else if (dfName == null && "Ljava/lang/String;".equals(rf.typeDesc)) {
                    dfName = rf.name;
                }
            }
            // SQLite bind order in saveDialogFilterInternal: id(0), order(1), unreadCount(2), flags(3), color(4)
            if (distinctInts.size() >= 5) {
                if (dfOrder == null) dfOrder = distinctInts.get(1);
                if (dfUnread == null) dfUnread = distinctInts.get(2);
                if (dfColor == null) dfColor = distinctInts.get(4);
            }
        }
        if (dfName != null) ctx.addField("DialogFilter", "name", dfName);
        if (dfOrder != null) ctx.addField("DialogFilter", "order", dfOrder);
        if (dfUnread != null) ctx.addField("DialogFilter", "unreadCount", dfUnread);
        if (dfColor != null) ctx.addField("DialogFilter", "color", dfColor);

        String dfDialogs = MappingContext.hasFieldNamed(scanner, dfDesc, "dialogs") ? "dialogs" : null;
        if (dfDialogs == null && updateFilterDialogsM != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msgCtrlDesc, updateFilterDialogsM, new String[]{dfDesc}, dfDesc)) {
                if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                    dfDialogs = rf.name;
                    break;
                }
            }
        }
        if (msSaveInt != null) {
            ctx.addMethod("MessagesStorage", "saveDialogFilterInternal", msSaveInt.name);
        }
        if (dfDialogs != null) ctx.addField("DialogFilter", "dialogs", dfDialogs);

        String dfPinned = MappingContext.hasFieldNamed(scanner, dfDesc, "pinnedDialogs") ? "pinnedDialogs" : null;
        if (dfPinned == null) {
            String nonListCand = null;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(dfDesc, "<init>", new String[0], dfDesc)) {
                if (wf.typeDesc.startsWith("L")
                        && !"Ljava/util/ArrayList;".equals(wf.typeDesc)
                        && !"Ljava/lang/String;".equals(wf.typeDesc)) {
                    if (nonListCand != null && !nonListCand.equals(wf.name)) {
                        nonListCand = null;
                        break;
                    }
                    nonListCand = wf.name;
                }
            }
            dfPinned = nonListCand;
        }
        if (dfPinned != null) ctx.addField("DialogFilter", "pinnedDialogs", dfPinned);

        String dfEntities = MappingContext.hasFieldNamed(scanner, dfDesc, "entities") ? "entities" : null;
        String dfAlways = MappingContext.hasFieldNamed(scanner, dfDesc, "alwaysShow") ? "alwaysShow" : null;
        String dfNever = MappingContext.hasFieldNamed(scanner, dfDesc, "neverShow") ? "neverShow" : null;
        if (dfEntities == null || dfAlways == null || dfNever == null) {
            List<String> ctorLists = new ArrayList<>();
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(dfDesc, "<init>", new String[0], dfDesc)) {
                if ("Ljava/util/ArrayList;".equals(wf.typeDesc) && !ctorLists.contains(wf.name)) {
                    ctorLists.add(wf.name);
                }
            }
            if (ctorLists.size() >= 3) {
                if (dfEntities == null) dfEntities = ctorLists.get(0);
                if (dfAlways == null) dfAlways = ctorLists.get(1);
                if (dfNever == null) dfNever = ctorLists.get(2);
            }
        }
        if (dfEntities != null) ctx.addField("DialogFilter", "entities", dfEntities);
        if (dfAlways != null) ctx.addField("DialogFilter", "alwaysShow", dfAlways);
        if (dfNever != null) ctx.addField("DialogFilter", "neverShow", dfNever);

        String dfForward = MappingContext.hasFieldNamed(scanner, dfDesc, "dialogsForward") ? "dialogsForward" : null;
        if (dfForward == null && updateFilterDialogsM != null && dfDialogs != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    msgCtrlDesc, updateFilterDialogsM, new String[]{dfDesc}, dfDesc)) {
                if ("Ljava/util/ArrayList;".equals(rf.typeDesc) && !dfDialogs.equals(rf.name)) {
                    dfForward = rf.name;
                    break;
                }
            }
        }
        if (dfForward != null) ctx.addField("DialogFilter", "dialogsForward", dfForward);
    }

    private static String resolveActionBarBackButtonField(DexScanner scanner, String actionBarDesc) {
        if (MappingContext.hasFieldNamed(scanner, actionBarDesc, "backButtonImageView")) {
            return "backButtonImageView";
        }
        String singleCand = null;
        for (DexScanner.FieldInfo f : scanner.getFields(actionBarDesc)) {
            if (f.isStatic) continue;
            if ("Landroid/widget/ImageView;".equals(f.typeDesc)) {
                if (singleCand != null) return null;
                singleCand = f.name;
            }
        }
        return singleCand;
    }

    private static String resolveDialogsViewPagesField(DexScanner scanner, String dialogsActDesc) {
        if (MappingContext.hasFieldNamed(scanner, dialogsActDesc, "viewPages")) {
            return "viewPages";
        }
        String cand = null;
        for (DexScanner.FieldInfo f : scanner.getFields(dialogsActDesc)) {
            if (f.isStatic || !f.typeDesc.startsWith("[L")
                    || f.typeDesc.startsWith("[Landroid/") || f.typeDesc.startsWith("[Ljava/")) {
                continue;
            }
            if (f.typeDesc.contains("UndoView")) continue;
            String elem = f.typeDesc.substring(1);
            if (scanner.isSubclassOf(elem, "Landroid/widget/FrameLayout;")) {
                if (cand != null) return null;
                cand = f.name;
            }
        }
        return cand;
    }

    /**
     * Resolves {@code NotificationCenter#dialogFiltersUpdated} after {@link com.magiii.televipnext.telegram.obfuscate.auto.core.CoreUtilitiesResolver}
     * has mapped {@code NotificationCenter}.
     */
    public static void resolveDialogFiltersNotification(MappingContext ctx, DexScanner scanner) {
        String ncDesc = ctx.resolvedDescOrRaw(ClassNames.NOTIFICATION_CENTER);
        if (ncDesc == null || !MappingContext.hasClass(scanner, ncDesc)) return;
        String field = MappingContext.hasFieldNamed(scanner, ncDesc, "dialogFiltersUpdated")
                ? "dialogFiltersUpdated" : null;
        if (field == null) {
            String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
            String dfDesc = ctx.resolvedDescOrRaw(ClassNames.DIALOG_FILTER);
            String removeFilterM = ctx.methodMap.get("MessagesController#removeFilter");
            if (msgCtrlDesc != null && dfDesc != null && removeFilterM != null) {
                for (DexScanner.FieldInfo sf : scanner.getReadStaticFieldsInMethod(
                        msgCtrlDesc, removeFilterM, new String[]{dfDesc}, ncDesc)) {
                    if ("I".equals(sf.typeDesc)) {
                        field = sf.name;
                        break;
                    }
                }
            }
        }
        if (field != null) {
            ctx.addField("NotificationCenter", "dialogFiltersUpdated", field);
        }
    }

    private static String methodSig(DexScanner.MethodInfo m) {
        return m.name + "(" + String.join(",", m.paramDescs) + ")" + m.returnDesc;
    }

    /**
     * Finds the {@code FilterTabsViewDelegate} interface field type on a {@code FilterTabsView}
     * candidate by its unique {@code (float)->void}, {@code (int)->int}, and {@code (int,int)->void}
     * callback shape.
     */
    private static String findFilterTabsDelegateType(DexScanner scanner, String clsDesc) {
        for (DexScanner.FieldInfo fi : scanner.getFields(clsDesc)) {
            if (fi.isStatic || !fi.typeDesc.startsWith("L")
                    || fi.typeDesc.startsWith("Landroid/") || fi.typeDesc.startsWith("Ljava/")) {
                continue;
            }
            if (!"Ljava/lang/Object;".equals(scanner.getSuperClass(fi.typeDesc))) {
                continue;
            }
            List<DexScanner.MethodInfo> dm = scanner.getMethods(fi.typeDesc);
            if (dm.size() < 5 || dm.size() > 16) continue;
            boolean hasFloat = false;
            boolean hasIntInt = false;
            boolean hasReorder = false;
            for (DexScanner.MethodInfo m : dm) {
                if (m.isStatic) continue;
                if (m.paramDescs.length == 1 && "F".equals(m.paramDescs[0]) && "V".equals(m.returnDesc)) {
                    hasFloat = true;
                } else if (m.paramDescs.length == 1 && "I".equals(m.paramDescs[0]) && "I".equals(m.returnDesc)) {
                    hasIntInt = true;
                } else if (m.paramDescs.length == 2
                        && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                        && "V".equals(m.returnDesc)) {
                    hasReorder = true;
                }
            }
            if (hasFloat && hasIntInt && hasReorder) {
                return fi.typeDesc;
            }
        }
        return null;
    }

    private static String resolveStructuralFilterTabsView(DexScanner scanner) {
        List<String> matches = new ArrayList<>();
        scanner.findClassByPredicate(null, "Landroid/widget/FrameLayout;", (desc, fields, methods) -> {
            if (findFilterTabsDelegateType(scanner, desc) != null) {
                matches.add(desc);
            }
            return false;
        });
        if (matches.isEmpty()) {
            scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (scanner.isSubclassOf(desc, "Landroid/widget/FrameLayout;")
                        && findFilterTabsDelegateType(scanner, desc) != null) {
                    matches.add(desc);
                }
                return false;
            });
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private static void recordDialogFilterCallers(
            MappingContext ctx,
            DexScanner scanner,
            String ownerDesc,
            String msgCtrlDesc,
            String getFiltersMethod,
            String extraCaller,
            String ownerKey) {
        if (ownerDesc == null || msgCtrlDesc == null || getFiltersMethod == null) return;
        LinkedHashSet<String> callerNames = new LinkedHashSet<>();
        if (extraCaller != null && !extraCaller.isEmpty()) {
            callerNames.add(extraCaller);
        }
        for (DexScanner.MethodInfo dm : scanner.getMethods(ownerDesc)) {
            if (dm.isStatic || dm.codeOff == 0) continue;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    ownerDesc, dm.name, dm.paramDescs, msgCtrlDesc)) {
                if (getFiltersMethod.equals(ref.name) && ref.paramDescs.length == 0) {
                    callerNames.add(dm.name);
                    break;
                }
            }
        }
        if (!callerNames.isEmpty()) {
            ctx.addMethod(ownerKey, "dialogFilterCallers", String.join(",", callerNames));
        }
    }

    private static void resolveFilterTabsDelegateImpl(
            MappingContext ctx,
            DexScanner scanner,
            String filterTabsDesc,
            String dialogsActDesc,
            String msgCtrlDesc,
            String updTabsMeta) {
        if (filterTabsDesc == null || dialogsActDesc == null) return;
        String delDesc = findFilterTabsDelegateType(scanner, filterTabsDesc);
        String getTabCounterName = null;
        Set<String> ifaceSigs = new HashSet<>();
        if (delDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(delDesc)) {
                if (m.isStatic || m.name.startsWith("<")) continue;
                ifaceSigs.add(methodSig(m));
                if (m.paramDescs.length == 1 && "I".equals(m.paramDescs[0]) && "I".equals(m.returnDesc)) {
                    getTabCounterName = m.name;
                }
            }
        }

        List<String> implMatches = new ArrayList<>();
        if (delDesc != null && !ifaceSigs.isEmpty()) {
            final String fDel = delDesc;
            scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                if (desc.equals(fDel)) return false;
                boolean hasDialogsField = false;
                for (DexScanner.FieldInfo fi : fields) {
                    if (!fi.isStatic && dialogsActDesc.equals(fi.typeDesc)) {
                        hasDialogsField = true;
                        break;
                    }
                }
                if (!hasDialogsField) return false;
                Set<String> haveSigs = new HashSet<>();
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && m.codeOff != 0) {
                        haveSigs.add(methodSig(m));
                    }
                }
                if (haveSigs.containsAll(ifaceSigs)) {
                    implMatches.add(desc);
                }
                return false;
            });
            // R8 horizontal class merge fallback (e.g. Nekogram Lg0g;): implements delDesc + getTabCounter calls MessagesController.()ArrayList
            if (implMatches.isEmpty() && getTabCounterName != null && msgCtrlDesc != null) {
                final String fTabCounter = getTabCounterName;
                scanner.findClassByPredicate(null, (desc, fields, methods) -> {
                    if (desc.equals(fDel) || !scanner.getInterfaces(desc).contains(fDel)) return false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            desc, fTabCounter, new String[]{"I"}, msgCtrlDesc)) {
                        if (ref.paramDescs.length == 0 && "Ljava/util/ArrayList;".equals(ref.returnDesc)) {
                            implMatches.add(desc);
                            break;
                        }
                    }
                    return false;
                });
            }
        } else {
            // R8 devirtualized delegate fallback (e.g. Nicegram): FilterTabsView invokes (I)I & (F)V directly on concrete impl holding DialogsActivity
            Set<String> calledOwners = new LinkedHashSet<>();
            for (DexScanner.MethodInfo fm : scanner.getMethods(filterTabsDesc)) {
                if (fm.codeOff == 0) continue;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        filterTabsDesc, fm.name, fm.paramDescs, null)) {
                    if (ref.ownerDesc != null && !ref.ownerDesc.equals(filterTabsDesc)
                            && !ref.ownerDesc.startsWith("Landroid/") && !ref.ownerDesc.startsWith("Ljava/")
                            && "I".equals(ref.returnDesc) && ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0])) {
                        calledOwners.add(ref.ownerDesc);
                    }
                }
            }
            for (String cand : calledOwners) {
                boolean hasDialogsField = false;
                for (DexScanner.FieldInfo fi : scanner.getFields(cand)) {
                    if (!fi.isStatic && dialogsActDesc.equals(fi.typeDesc)) {
                        hasDialogsField = true;
                        break;
                    }
                }
                if (!hasDialogsField) continue;
                boolean hasFloatVoid = false;
                String candCounter = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(cand)) {
                    if (m.isStatic || m.codeOff == 0) continue;
                    if ("V".equals(m.returnDesc) && m.paramDescs.length == 1 && "F".equals(m.paramDescs[0])) {
                        hasFloatVoid = true;
                    } else if ("I".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                        candCounter = m.name;
                    }
                }
                if (hasFloatVoid && candCounter != null) {
                    implMatches.add(cand);
                    getTabCounterName = candCounter;
                }
            }
        }
        if (implMatches.size() != 1) return;

        String implDesc = implMatches.get(0);
        ctx.addClass(ClassNames.FILTER_TABS_DELEGATE_IMPL, implDesc);
        if (getTabCounterName != null) {
            ctx.addMethod("DialogsActivity$FilterTabsDelegateImpl", "getTabCounter", getTabCounterName);
        }

        String getFiltersMethod = ctx.methodMap.get("MessagesController#getDialogFilters");
        if (getFiltersMethod == null && msgCtrlDesc != null && getTabCounterName != null) {
            Set<String> mcArrayListCalls = new LinkedHashSet<>();
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    implDesc, getTabCounterName, new String[]{"I"}, msgCtrlDesc)) {
                if (ref.paramDescs.length == 0 && "Ljava/util/ArrayList;".equals(ref.returnDesc)) {
                    mcArrayListCalls.add(ref.name);
                }
            }
            if (mcArrayListCalls.size() == 1) {
                getFiltersMethod = mcArrayListCalls.iterator().next();
                ctx.addMethod("MessagesController", "getDialogFilters", getFiltersMethod);
            }
        }
        if (getFiltersMethod != null) {
            if (!ctx.methodMap.containsKey("DialogsActivity#dialogFilterCallers")) {
                recordDialogFilterCallers(
                        ctx, scanner, dialogsActDesc, msgCtrlDesc, getFiltersMethod, updTabsMeta, "DialogsActivity");
            }
            recordDialogFilterCallers(
                    ctx, scanner, implDesc, msgCtrlDesc, getFiltersMethod, null, "DialogsActivity$FilterTabsDelegateImpl");
        }
    }
}
