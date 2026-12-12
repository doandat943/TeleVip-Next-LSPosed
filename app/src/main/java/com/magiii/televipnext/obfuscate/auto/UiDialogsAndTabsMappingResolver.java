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
 * Resolves DialogsActivity, Hidden Chats UI, MainTabs, NewsFeed gates, ItemOptions, and ProxyListActivity mappings.
 */
final class UiDialogsAndTabsMappingResolver {

    private UiDialogsAndTabsMappingResolver() {}

    static void resolveHiddenChatsUiTargets(
            MappingContext ctx, DexScanner scanner, String dialogsActDesc, String actionBarDesc) {
        // 1. DialogsActivity#getDialogsArray: (I, I, I, Z) -> ArrayList picking LARGEST insns (avoids Turrit getRealDialogsArray)
        if (dialogsActDesc != null) {
            DexScanner.MethodInfo bestGetDialogs = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
                if (!m.isStatic && "Ljava/util/ArrayList;".equals(m.returnDesc)
                        && m.paramDescs.length == 4
                        && "I".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                        && "I".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])) {
                    if (bestGetDialogs == null || m.getInsnsSize() > bestGetDialogs.getInsnsSize()) {
                        bestGetDialogs = m;
                    }
                }
            }
            if (bestGetDialogs != null) {
                ctx.addMethod("DialogsActivity", "getDialogsArray", bestGetDialogs.name);
            }
        }

        // 2. ActionBar#titleTextView (SimpleTextView or SimpleTextView[] field, covers Turrit widget)
        if (actionBarDesc != null) {
            String titleFld = MappingContext.hasFieldNamed(scanner, actionBarDesc, "titleTextView")
                    ? "titleTextView" : null;
            if (titleFld == null) {
                // Find array of non-android View subclass ([L...;) read in setTitle(CharSequence)
                for (DexScanner.MethodInfo m : scanner.getMethods(actionBarDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc)
                            && m.paramDescs.length == 1 && "Ljava/lang/CharSequence;".equals(m.paramDescs[0])
                            && m.getInsnsSize() >= 15) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                actionBarDesc, m.name, m.paramDescs, actionBarDesc)) {
                            if (rf.typeDesc.startsWith("[L") && !rf.typeDesc.startsWith("[Ljava/")) {
                                titleFld = rf.name;
                                break;
                            }
                        }
                        if (titleFld != null) break;
                    }
                }
            }
            if (titleFld == null) {
                for (DexScanner.FieldInfo f : scanner.getFields(actionBarDesc)) {
                    if (!f.isStatic && f.typeDesc.startsWith("[L") && !f.typeDesc.startsWith("[Ljava/")
                            && !f.typeDesc.startsWith("[Landroid/")) {
                        titleFld = f.name;
                        break;
                    }
                }
            }
            if (titleFld != null) {
                ctx.addField("ActionBar", "titleTextView", titleFld);
            }
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    actionBarDesc, "setTitle", new String[]{"Ljava/lang/CharSequence;"}, actionBarDesc)) {
                if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                        && "Ljava/lang/CharSequence;".equals(ref.paramDescs[0])) {
                    ctx.addMethod("ActionBar", "setTitleDrawable", ref.name);
                    String lastTitleFld = null;
                    String lastRightDrawableFld = null;
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            actionBarDesc, ref.name, ref.paramDescs, actionBarDesc)) {
                        if (lastTitleFld == null && "Ljava/lang/CharSequence;".equals(wf.typeDesc)) {
                            lastTitleFld = wf.name;
                        } else if (lastRightDrawableFld == null && ref.paramDescs[1].equals(wf.typeDesc)) {
                            lastRightDrawableFld = wf.name;
                        }
                    }
                    if (lastTitleFld != null) {
                        ctx.addField("ActionBar", "lastTitle", lastTitleFld);
                    }
                    if (lastRightDrawableFld != null) {
                        ctx.addField("ActionBar", "lastRightDrawable", lastRightDrawableFld);
                    }
                    break;
                }
            }
        }

        // 3. ShareAlert + ShareSearchAdapter + ShareDialogsAdapter (also gives us SelectionAdapter superclass!)
        String selectionAdapterDesc = null;
        String sqlOwnerDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/", null, "SELECT did, date FROM dialogs ORDER BY date DESC LIMIT 400");
        String shareSearchDesc = sqlOwnerDesc;
        if (shareSearchDesc != null && "Ljava/lang/Object;".equals(scanner.getSuperClass(shareSearchDesc))) {
            // R8 synthetic lambda holding reference to ShareSearchAdapter (Official TG, Nekogram, Nicegram, etc.)
            for (DexScanner.FieldInfo fi : scanner.getFields(shareSearchDesc)) {
                if (!fi.isStatic && fi.typeDesc.startsWith("L")
                        && !fi.typeDesc.startsWith("Ljava/") && !fi.typeDesc.startsWith("Landroid/")) {
                    shareSearchDesc = fi.typeDesc;
                    break;
                }
            }
        }
        if (shareSearchDesc != null) {
            selectionAdapterDesc = scanner.getSuperClass(shareSearchDesc);
            ctx.addClass(ClassNames.SHARE_SEARCH_ADAPTER, shareSearchDesc);
            String ssCount = resolveAdapterGetItemCount(scanner, shareSearchDesc);
            if (ssCount != null) {
                ctx.addMethod("ShareSearchAdapter", "getItemCount", ssCount);
            }
            // Enclosing ShareAlert is the non-std reference field type on ShareSearchAdapter with >= 30 fields (excluding androidx!)
            String shareAlertDesc = null;
            int bestFields = 0;
            for (DexScanner.FieldInfo f : scanner.getFields(shareSearchDesc)) {
                if (f.isStatic || !f.typeDesc.startsWith("L")
                        || f.typeDesc.startsWith("Ljava/")
                        || f.typeDesc.startsWith("Landroid/")
                        || f.typeDesc.startsWith("Landroidx/")) {
                    continue;
                }
                int fc = scanner.getFields(f.typeDesc).size();
                if (fc > bestFields && fc >= 30) {
                    bestFields = fc;
                    shareAlertDesc = f.typeDesc;
                }
            }
            if (shareAlertDesc != null) {
                ctx.addClass(ClassNames.SHARE_ALERT, shareAlertDesc);
                // ShareDialogsAdapter: subclass of selectionAdapterDesc, != shareSearchDesc, has Context + ArrayList/Object, 0 booleans
                // (supports Nekogram R8-merged Lv42; where this$0 & dialogs are erased to Object)
                String shareDialogsDesc = null;
                for (DexScanner.FieldInfo f : scanner.getFields(shareAlertDesc)) {
                    String cand = f.typeDesc;
                    if (f.isStatic || !cand.startsWith("L")
                            || cand.startsWith("Ljava/") || cand.startsWith("Landroid/") || cand.startsWith("Landroidx/")
                            || cand.equals(shareSearchDesc)) {
                        continue;
                    }
                    if (selectionAdapterDesc != null && !scanner.isSubclassOf(cand, selectionAdapterDesc)) {
                        continue;
                    }
                    int boolCnt = 0;
                    int objCnt = 0;
                    boolean hasArrayList = false;
                    boolean hasContext = false;
                    boolean hasShareAlertRef = false;
                    for (DexScanner.FieldInfo cf : scanner.getFields(cand)) {
                        if (cf.isStatic) continue;
                        if ("Z".equals(cf.typeDesc)) boolCnt++;
                        else if ("Ljava/util/ArrayList;".equals(cf.typeDesc)) hasArrayList = true;
                        else if ("Ljava/lang/Object;".equals(cf.typeDesc)) objCnt++;
                        else if ("Landroid/content/Context;".equals(cf.typeDesc)) hasContext = true;
                        if (shareAlertDesc.equals(cf.typeDesc)) hasShareAlertRef = true;
                    }
                    if (cand.contains("ShareDialogsAdapter")) {
                        shareDialogsDesc = cand;
                        break;
                    }
                    if (boolCnt == 0 && hasContext && ((hasArrayList && hasShareAlertRef) || objCnt >= 2)) {
                        shareDialogsDesc = cand;
                        break;
                    }
                }
                if (shareDialogsDesc != null) {
                    ctx.addClass(ClassNames.SHARE_DIALOGS_ADAPTER, shareDialogsDesc);
                    String sdCount = resolveAdapterGetItemCount(scanner, shareDialogsDesc);
                    if (sdCount != null) {
                        ctx.addMethod("ShareDialogsAdapter", "getItemCount", sdCount);
                    }
                }
            }
        }

        // 4. DialogsAdapter#moveDialogs OR R8-inlined TouchHelperCallback#onMove (calls Collections#swap + DialogsActivity#getDialogsArray)
        final String resolvedGetDialogsName = ctx.methodMap.getOrDefault("DialogsActivity#getDialogsArray", "getDialogsArray");
        final String[] moveDialogsName = {null};
        DexScanner.ClassPredicate moveSwapPred = (desc, fields, methods) -> {
            for (DexScanner.MethodInfo m : methods) {
                if (m.isStatic || m.paramDescs.length < 2 || m.paramDescs.length > 3 || m.getInsnsSize() < 35) continue;
                boolean hasSwap = false;
                for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                        desc, m.name, m.paramDescs, "Ljava/util/Collections;")) {
                    if ("swap".equals(call.name)) {
                        hasSwap = true;
                        break;
                    }
                }
                if (!hasSwap) continue;
                // Confirm it touches DialogsActivity#getDialogsArray (eliminates unrelated Collections.swap callers)
                boolean callsGetDialogs = false;
                if (dialogsActDesc != null) {
                    for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                            desc, m.name, m.paramDescs, dialogsActDesc)) {
                        if (resolvedGetDialogsName.equals(call.name)) {
                            callsGetDialogs = true;
                            break;
                        }
                    }
                }
                if (callsGetDialogs || desc.contains("DialogsAdapter")) {
                    moveDialogsName[0] = m.name;
                    return true;
                }
            }
            return false;
        };
        String moveOwnerDesc = scanner.findClassByPredicate("Lorg/telegram/ui/Adapters/", moveSwapPred);
        if (moveOwnerDesc == null) {
            moveOwnerDesc = scanner.findClassByPredicate(null, moveSwapPred);
        }
        if (moveOwnerDesc != null && moveDialogsName[0] != null) {
            ctx.addClass(ClassNames.DIALOGS_ADAPTER, moveOwnerDesc);
            ctx.addMethod("DialogsAdapter", "moveDialogs", moveDialogsName[0]);
        }

        // 5. DialogsSearchAdapter: subclass of SelectionAdapter with >= 10 ArrayList fields + (J, TLObject)V putRecentSearch
        String tlObjectDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        final String selAdapterFinal = selectionAdapterDesc;
        final String[] putRecentName = {null};
        DexScanner.ClassPredicate searchAdapterPred = (desc, fields, methods) -> {
            if (selAdapterFinal != null && !scanner.isSubclassOf(desc, selAdapterFinal)) {
                return false;
            }
            int listCount = 0;
            for (DexScanner.FieldInfo f : fields) {
                if (!f.isStatic && "Ljava/util/ArrayList;".equals(f.typeDesc)) listCount++;
            }
            if (listCount < 10) return false;
            for (DexScanner.MethodInfo m : methods) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && "J".equals(m.paramDescs[0])
                        && (tlObjectDesc.equals(m.paramDescs[1]) || "Lorg/telegram/tgnet/TLObject;".equals(m.paramDescs[1]))) {
                    putRecentName[0] = m.name;
                    return true;
                }
            }
            return false;
        };
        String searchAdapterDesc = scanner.findClassByPredicate("Lorg/telegram/ui/Adapters/", searchAdapterPred);
        if (searchAdapterDesc == null) {
            searchAdapterDesc = scanner.findClassByPredicate(null, searchAdapterPred);
        }
        if (searchAdapterDesc != null) {
            ctx.addClass(ClassNames.DIALOGS_SEARCH_ADAPTER, searchAdapterDesc);
            if (putRecentName[0] != null) {
                ctx.addMethod("DialogsSearchAdapter", "putRecentSearch", putRecentName[0]);
            }
            String getItemCount = resolveAdapterGetItemCount(scanner, searchAdapterDesc);
            if (getItemCount != null) {
                ctx.addMethod("DialogsSearchAdapter", "getItemCount", getItemCount);
            }
            String srFld = MappingContext.hasFieldNamed(scanner, searchAdapterDesc, "searchResult") ? "searchResult" : null;
            String srnFld = MappingContext.hasFieldNamed(scanner, searchAdapterDesc, "searchResultNames") ? "searchResultNames" : null;
            if (srFld == null || srnFld == null) {
                DexScanner.MethodInfo getItemM = null;
                DexScanner.MethodInfo onBindM = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(searchAdapterDesc)) {
                    if (m.isStatic) continue;
                    if ("Ljava/lang/Object;".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                        if (getItemM == null || m.getInsnsSize() > getItemM.getInsnsSize()) getItemM = m;
                    } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                            && m.paramDescs[0].startsWith("L") && "I".equals(m.paramDescs[1]) && m.getInsnsSize() >= 200) {
                        if (onBindM == null || m.getInsnsSize() > onBindM.getInsnsSize()) onBindM = m;
                    }
                }
                if (getItemM != null && onBindM != null) {
                    Set<String> inGetItem = new LinkedHashSet<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            searchAdapterDesc, getItemM.name, getItemM.paramDescs, searchAdapterDesc)) {
                        if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) inGetItem.add(rf.name);
                    }
                    List<String> bindReads = new ArrayList<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            searchAdapterDesc, onBindM.name, onBindM.paramDescs, searchAdapterDesc)) {
                        if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) bindReads.add(rf.name);
                    }
                    for (int i = 0; i + 1 < bindReads.size(); i++) {
                        String a = bindReads.get(i);
                        String b = bindReads.get(i + 1);
                        if (inGetItem.contains(a) && !inGetItem.contains(b)) {
                            if (srFld == null) srFld = a;
                            if (srnFld == null) srnFld = b;
                            break;
                        }
                    }
                }
            }
            if (srFld != null) ctx.addField("DialogsSearchAdapter", "searchResult", srFld);
            if (srnFld != null) ctx.addField("DialogsSearchAdapter", "searchResultNames", srnFld);
        }

        // 6. SearchAdapterHelper ("DELETE FROM hashtag_recent_v2 WHERE 1")
        String sahDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/Adapters/", null, "DELETE FROM hashtag_recent_v2 WHERE 1");
        if (sahDesc != null) {
            ctx.addClass(ClassNames.SEARCH_ADAPTER_HELPER, sahDesc);
        }
    }

    private static String resolveAdapterGetItemCount(DexScanner scanner, String adapterDesc) {
        if (MappingContext.hasZeroArgMethodNamed(scanner, adapterDesc, "getItemCount")) {
            return "getItemCount";
        }
        // RecyclerView.Adapter#getItemCount() -> int (instance 0-arg returning I; prefer matching superclass)
        DexScanner.MethodInfo best = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(adapterDesc)) {
            if (!m.isStatic && "I".equals(m.returnDesc) && m.paramDescs.length == 0
                    && !m.name.equals("hashCode") && m.getInsnsSize() >= 4) {
                if (best == null || m.getInsnsSize() > best.getInsnsSize()) {
                    best = m;
                }
            }
        }
        return best != null ? best.name : null;
    }

    static void resolveDialogsActivityDownloads(MappingContext ctx, DexScanner scanner, String dialogsActDesc, String updateProxyName) {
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

    static void resolveDialogsActivityProxy(MappingContext ctx, DexScanner scanner, String baseFragmentDesc, String actionBarDesc, String chatActDesc) {
        String proxyListDesc = "Lorg/telegram/ui/ProxyListActivity;";
        if (MappingContext.hasClass(scanner, proxyListDesc)) {
            ctx.addClass(ClassNames.PROXY_LIST_ACTIVITY, proxyListDesc);
            resolveProxyListActivity(ctx, scanner, proxyListDesc);
        }

        String filterTabsDesc = "Lorg/telegram/ui/Components/FilterTabsView;";
        if (!MappingContext.hasClass(scanner, filterTabsDesc)) {
            DexScanner.ClassPredicate ftPred = (desc, fields, methods) -> {
                if (!scanner.isSubclassOf(desc, "Landroid/widget/FrameLayout;")) return false;
                boolean hasSetEditing = false;
                boolean hasTabId = false;
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "setIsEditing".equals(m.name)
                            && m.paramDescs.length == 1 && "Z".equals(m.paramDescs[0])) {
                        hasSetEditing = true;
                    } else if (!m.isStatic && m.paramDescs.length == 0
                            && ("getDefaultTabId".equals(m.name)
                                || "getFirstTabId".equals(m.name)
                                || "getCurrentTabId".equals(m.name))) {
                        hasTabId = true;
                    }
                }
                return hasSetEditing && hasTabId;
            };
            filterTabsDesc = scanner.findClassByPredicate(null, ftPred);
        }
        if (filterTabsDesc != null && MappingContext.hasClass(scanner, filterTabsDesc)) {
            ctx.addClass(ClassNames.FILTER_TABS_VIEW, filterTabsDesc);
            String ftvTabsField = MappingContext.hasFieldNamed(scanner, filterTabsDesc, "tabs")
                    ? "tabs"
                    : scanner.findSingleField(filterTabsDesc, false, "Ljava/util/ArrayList;");
            if (ftvTabsField != null) {
                ctx.addField("FilterTabsView", "tabs", ftvTabsField);
            }
            String ftvAddTab = MappingContext.hasMethodNamed(scanner, filterTabsDesc, "addTab")
                    ? "addTab"
                    : scanner.findSingleMethod(filterTabsDesc, false, "V",
                    "I", "I", "Ljava/lang/String;", "Ljava/util/ArrayList;", "Z", "Z", "Z");
            if (ftvAddTab != null) {
                ctx.addMethod("FilterTabsView", "addTab", ftvAddTab);
            }
            String ftvHasTab = MappingContext.hasMethodNamed(scanner, filterTabsDesc, "hasTab")
                    ? "hasTab"
                    : scanner.findSingleMethod(filterTabsDesc, false, "Z", "I");
            if (ftvHasTab != null) {
                ctx.addMethod("FilterTabsView", "hasTab", ftvHasTab);
            }
            String ftvSelectTab = MappingContext.hasMethodNamed(scanner, filterTabsDesc, "selectTabWithId")
                    ? "selectTabWithId"
                    : scanner.findSingleMethod(filterTabsDesc, false, "V", "I", "F");
            if (ftvSelectTab != null) {
                ctx.addMethod("FilterTabsView", "selectTabWithId", ftvSelectTab);
            }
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

        // DialogsActivity#filterTabsView (may be an anonymous subclass of FilterTabsView on R8!)
        String daFtvField = MappingContext.hasFieldNamed(scanner, dialogsActDesc, "filterTabsView")
                ? "filterTabsView" : null;
        if (daFtvField == null && filterTabsDesc != null) {
            String uniqueFtv = null;
            int ftvCnt = 0;
            for (DexScanner.FieldInfo f : scanner.getFields(dialogsActDesc)) {
                if (!f.isStatic && (filterTabsDesc.equals(f.typeDesc)
                        || scanner.isSubclassOf(f.typeDesc, filterTabsDesc))) {
                    uniqueFtv = f.name;
                    ftvCnt++;
                }
            }
            if (ftvCnt == 1) {
                daFtvField = uniqueFtv;
            }
        }
        if (daFtvField != null) {
            ctx.addField("DialogsActivity", "filterTabsView", daFtvField);
        }

        String dialogsCreateView = scanner.findSingleMethod(
                dialogsActDesc, false, "Landroid/view/View;", "Landroid/content/Context;");
        if (dialogsCreateView != null) {
            ctx.addMethod("DialogsActivity", "createView", dialogsCreateView);
        }

        String ftvAddTabName = ctx.methodMap.get("FilterTabsView#addTab");
        String updTabsMeta = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(dialogsActDesc)) {
            if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 2 || !"Z".equals(m.paramDescs[0]) || !"Z".equals(m.paramDescs[1])) {
                continue;
            }
            if ("updateTabsMetadata".equals(m.name)) {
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
        if (updTabsMeta != null) {
            ctx.addMethod("DialogsActivity", "updateTabsMetadata", updTabsMeta);
            String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
            String getFiltersMethod = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getDialogFilters")
                    ? "getDialogFilters" : null;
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
            if (getFiltersMethod != null) {
                ctx.addMethod("MessagesController", "getDialogFilters", getFiltersMethod);
                java.util.LinkedHashSet<String> callerNames = new java.util.LinkedHashSet<>();
                callerNames.add(updTabsMeta);
                for (DexScanner.MethodInfo dm : scanner.getMethods(dialogsActDesc)) {
                    if (dm.isStatic || dm.codeOff == 0) continue;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            dialogsActDesc, dm.name, dm.paramDescs, msgCtrlDesc)) {
                        if (getFiltersMethod.equals(ref.name)) {
                            callerNames.add(dm.name);
                            break;
                        }
                    }
                }
                ctx.addMethod("DialogsActivity", "dialogFilterCallers", String.join(",", callerNames));
            }
            if (dialogFilterDesc != null && dialogFilterIsDefault != null) {
                ctx.addClass(ClassNames.DIALOG_FILTER, dialogFilterDesc);
                ctx.addMethod("DialogFilter", "isDefault", dialogFilterIsDefault);
            }
        }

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
                    for (DexScanner.MethodInfo m : scanner.getMethods(ref.returnDesc)) {
                        if (!m.isStatic && m.paramDescs.length == 2
                                && "I".equals(m.paramDescs[0])
                                && "Landroid/graphics/drawable/Drawable;".equals(m.paramDescs[1])
                                && m.returnDesc != null) {
                            boolean itemPkgOk = requireActionBarPkg
                                    ? m.returnDesc.startsWith("Lorg/telegram/ui/ActionBar/")
                                    : (m.returnDesc.startsWith("L")
                                        && !m.returnDesc.startsWith("Landroid/") && !m.returnDesc.startsWith("Ljava/")
                                        && (scanner.isSubclassOf(m.returnDesc, "Landroid/widget/FrameLayout;")
                                            || scanner.isSubclassOf(m.returnDesc, "Landroid/view/View;")));
                            if (itemPkgOk) {
                                ctx.addMethod("ActionBar", "createMenu", ref.name);
                                ctx.addClass(ClassNames.ACTION_BAR_MENU, ref.returnDesc);
                                ctx.addMethod("ActionBarMenu", "addItemDrawable", m.name);
                                menuItemDesc = m.returnDesc;
                                break;
                            }
                        }
                    }
                    if (menuItemDesc != null) break;
                }
            }
            // Fallback (e.g. Telegraph): scan ActionBar's own methods for ActionBarMenu (LinearLayout with addItem(int, Drawable[, int, String/CharSequence]))
            if (menuItemDesc == null) {
                for (DexScanner.MethodInfo abm : scanner.getMethods(actionBarDesc)) {
                    if (abm.isStatic || abm.paramDescs.length != 0 || abm.returnDesc == null) continue;
                    if ("getActionMode".equals(abm.name)) continue;
                    if (!abm.returnDesc.startsWith("L") || abm.returnDesc.startsWith("Landroid/") || abm.returnDesc.startsWith("Ljava/")) continue;
                    if (!scanner.isSubclassOf(abm.returnDesc, "Landroid/widget/LinearLayout;")) continue;
                    String createMenuName = ("createMenu".equals(abm.name) || "getMenu".equals(abm.name)) ? abm.name : null;
                    if (createMenuName == null) {
                        if (MappingContext.hasMethodNamed(scanner, actionBarDesc, "createMenu")) {
                            createMenuName = "createMenu";
                        } else if (MappingContext.hasMethodNamed(scanner, actionBarDesc, "getMenu")) {
                            createMenuName = "getMenu";
                        }
                    }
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
                            ctx.addMethod("ActionBar", "createMenu", createMenuName != null ? createMenuName : abm.name);
                            ctx.addClass(ClassNames.ACTION_BAR_MENU, abm.returnDesc);
                            ctx.addMethod("ActionBarMenu", "addItemDrawable", m.name);
                            menuItemDesc = m.returnDesc;
                            break;
                        }
                    }
                    if (menuItemDesc != null) break;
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
                            && "J".equals(dm.paramDescs[0]) && "Landroid/view/View;".equals(dm.paramDescs[1])) {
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
                resolveHiddenChatsUiTargets(ctx, scanner, dialogsActDesc, actionBarDesc);
            }
        }
        if (menuItemDesc != null) {
            ctx.addClass("org.telegram.ui.ActionBar.ActionBarMenuItem", menuItemDesc);
            String lazilyAddSubItem = null;
            String addSubItem = null;
            String addColoredGap = null;
            String gapViewDesc = null;
            String popupLayoutDesc = "Lorg/telegram/ui/ActionBar/ActionBarPopupWindow$ActionBarPopupWindowLayout;";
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
            for (DexScanner.MethodInfo mm : scanner.getMethods(menuItemDesc)) {
                if (mm.isStatic || !"V".equals(mm.returnDesc) || mm.paramDescs.length != 0 || mm.codeOff == 0) continue;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        menuItemDesc, mm.name, mm.paramDescs, popupLayoutDesc)) {
                    if ("addView".equals(mr.name) && mr.paramDescs.length == 1
                            && "Landroid/view/View;".equals(mr.paramDescs[0])) {
                        if ("addLazyItems".equals(mm.name) || addLazyItems == null) {
                            addLazyItems = mm.name;
                        }
                        break;
                    }
                }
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
                String chatDialogIdFld = resolveChatActivityDialogIdField(scanner, chatActDesc);
                if (chatDialogIdFld != null) ctx.addField("ChatActivity", "dialog_id", chatDialogIdFld);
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
                        && ref.paramDescs[0].startsWith("Lorg/telegram/ui/ActionBar/")) {
                    itemOptionsDesc = ref.ownerDesc;
                    addViewName = ref.name;
                    subItemDesc = ref.paramDescs[0];
                    ctx.addClass(ClassNames.ITEM_OPTIONS, itemOptionsDesc);
                    ctx.addMethod("ItemOptions", "addViewSubItem", addViewName);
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
                            && scanner.isSubclassOf(ref.paramDescs[0], "Landroid/widget/FrameLayout;")) {
                        addViewName = ref.name;
                        subItemDesc = ref.paramDescs[0];
                        ctx.addMethod("ItemOptions", "addViewSubItem", addViewName);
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
            if (overflowItemName != null) {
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
    }

    static boolean isItemOptionsIconAddParams(String[] p) {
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

    static String resolveItemOptionsAddIconMethod(DexScanner scanner, String itemOptionsDesc) {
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

    static void resolveMainTabs(MappingContext ctx, DexScanner scanner, String userConfigDesc) {
        String mainTabsDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/", null, "askAboutContacts2", "my_profile");
        if (mainTabsDesc == null || "Lorg/telegram/ui/ContactsActivity;".equals(mainTabsDesc)) {
            mainTabsDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/ui/", null, "askAboutContacts2", "SwitchAccountHint");
        }
        if ((mainTabsDesc == null || "Lorg/telegram/ui/ContactsActivity;".equals(mainTabsDesc))
                && !scanner.getMethods("Lorg/telegram/ui/MainTabsActivity;").isEmpty()) {
            mainTabsDesc = "Lorg/telegram/ui/MainTabsActivity;";
        }
        if (mainTabsDesc == null || "Lorg/telegram/ui/ContactsActivity;".equals(mainTabsDesc)) {
            return;
        }
        ctx.addClass(ClassNames.MAIN_TABS_ACTIVITY, mainTabsDesc);

        String tabsArrField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "tabs") ? "tabs" : null;
        String wrapperField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "tabsViewWrapper") ? "tabsViewWrapper" : null;
        String fadeViewField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "fadeView") ? "fadeView" : null;
        String tabsViewField = MappingContext.hasFieldNamed(scanner, mainTabsDesc, "tabsView") ? "tabsView" : null;
        String animLinearDesc = null;
        String setViewVisibleMethod = null;
        int frameLayoutFieldCount = 0;
        String uniqueFrameLayoutField = null;

        for (DexScanner.FieldInfo f : scanner.getFields(mainTabsDesc)) {
            if (f.isStatic) continue;
            if (tabsArrField == null && f.typeDesc.startsWith("[L") && !f.typeDesc.startsWith("[Ljava/")) {
                tabsArrField = f.name;
            }
            if ("Landroid/widget/FrameLayout;".equals(f.typeDesc)) {
                frameLayoutFieldCount++;
                uniqueFrameLayoutField = f.name;
            }
            if (setViewVisibleMethod == null && f.typeDesc.startsWith("L")
                    && !f.typeDesc.startsWith("Ljava/") && !f.typeDesc.startsWith("Landroid/") && !f.typeDesc.startsWith("[")) {
                String sup = scanner.getSuperClass(f.typeDesc);
                if (sup != null && !"Ljava/lang/Object;".equals(sup)) {
                    String candidateVisible = null;
                    for (DexScanner.MethodInfo m : scanner.getMethods(sup)) {
                        if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 3
                                && "Landroid/view/View;".equals(m.paramDescs[0])
                                && "Z".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2])) {
                            if ("setViewVisible".equals(m.name)) {
                                candidateVisible = m.name;
                                break;
                            }
                            if (candidateVisible == null) {
                                candidateVisible = m.name;
                            }
                        }
                    }
                    if (candidateVisible != null) {
                        if (tabsViewField == null) tabsViewField = f.name;
                        animLinearDesc = sup;
                        setViewVisibleMethod = candidateVisible;
                    }
                }
            }
        }

        if (tabsArrField != null) ctx.addField("MainTabsActivity", "tabs", tabsArrField);
        if (tabsViewField != null) ctx.addField("MainTabsActivity", "tabsView", tabsViewField);
        if (setViewVisibleMethod != null) ctx.addMethod("AnimatedLinearLayout", "setViewVisible", setViewVisibleMethod);

        String checkCallTabMethod = null;
        String[] checkCallTabParams = null;
        String selectTabMethod = null;
        String tabsPosMethod = null;
        String fadeViewMethod = null;

        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if (checkCallTabMethod == null && m.paramDescs.length == 2
                    && "Z".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])
                    && !"prepareFragmentToSlide".equals(m.name) && setViewVisibleMethod != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, null)) {
                    if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                            && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                        checkCallTabMethod = m.name;
                        checkCallTabParams = m.paramDescs;
                        break;
                    }
                }
            } else if (selectTabMethod == null && m.paramDescs.length == 2
                    && "I".equals(m.paramDescs[0]) && "Z".equals(m.paramDescs[1])) {
                selectTabMethod = m.name;
            } else if (tabsPosMethod == null && m.paramDescs.length == 4
                    && "I".equals(m.paramDescs[0]) && "F".equals(m.paramDescs[1]) && "F".equals(m.paramDescs[2])) {
                List<String> selfVoidCalls = new ArrayList<>();
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, mainTabsDesc)) {
                    if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                        selfVoidCalls.add(ref.name);
                    }
                }
                if (selfVoidCalls.size() >= 2) {
                    tabsPosMethod = selfVoidCalls.get(0);
                    fadeViewMethod = selfVoidCalls.get(1);
                } else if (selfVoidCalls.size() == 1) {
                    tabsPosMethod = selfVoidCalls.get(0);
                }
            }
        }

        // Resolve tabsViewWrapper via checkUi_tabsPosition (never pick searchTabButton alphabetically!)
        if (wrapperField == null && tabsPosMethod != null) {
            Map<String, Integer> flReads = new HashMap<>();
            String firstFl = null;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    mainTabsDesc, tabsPosMethod, new String[0], mainTabsDesc)) {
                if ("Landroid/widget/FrameLayout;".equals(rf.typeDesc)
                        || (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")
                            && !rf.name.equals(tabsViewField)
                            && scanner.isSubclassOf(rf.typeDesc, "Landroid/widget/FrameLayout;"))) {
                    if (firstFl == null) firstFl = rf.name;
                    flReads.put(rf.name, flReads.getOrDefault(rf.name, 0) + 1);
                }
            }
            int bestFlCnt = 0;
            for (Map.Entry<String, Integer> e : flReads.entrySet()) {
                if (e.getValue() > bestFlCnt) {
                    bestFlCnt = e.getValue();
                    wrapperField = e.getKey();
                }
            }
            if (wrapperField == null) wrapperField = firstFl;
        }
        if (wrapperField == null && frameLayoutFieldCount == 1) {
            wrapperField = uniqueFrameLayoutField;
        }
        if (wrapperField != null) ctx.addField("MainTabsActivity", "tabsViewWrapper", wrapperField);

        if (fadeViewField == null && fadeViewMethod != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    mainTabsDesc, fadeViewMethod, new String[0], mainTabsDesc)) {
                if ("Landroid/view/View;".equals(rf.typeDesc)
                        || (rf.typeDesc.startsWith("L") && !rf.typeDesc.startsWith("Ljava/") && !rf.typeDesc.startsWith("Landroid/")
                        && "Landroid/view/View;".equals(scanner.getSuperClass(rf.typeDesc)))) {
                    fadeViewField = rf.name;
                    break;
                }
            }
        }
        if (checkCallTabMethod == null && setViewVisibleMethod != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
                if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1
                        || !"Z".equals(m.paramDescs[0])) {
                    continue;
                }
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, m.name, m.paramDescs, null)) {
                    if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                            && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                        checkCallTabMethod = m.name;
                        checkCallTabParams = m.paramDescs;
                        break;
                    }
                }
                if (checkCallTabMethod != null) break;
            }
        }
        if (checkCallTabMethod != null && checkCallTabParams != null && setViewVisibleMethod != null) {
            int setVisCalls = 0;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, checkCallTabMethod, checkCallTabParams, null)) {
                if (setViewVisibleMethod.equals(ref.name) && ref.paramDescs.length == 3
                        && isAnimatedLinearOwner(scanner, ref.ownerDesc, animLinearDesc)) {
                    setVisCalls++;
                }
            }
            if (setVisCalls >= 4) {
                List<String> uniqZFields = new ArrayList<>();
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        mainTabsDesc, checkCallTabMethod, checkCallTabParams, mainTabsDesc)) {
                    if ("Z".equals(rf.typeDesc) && !uniqZFields.contains(rf.name)) {
                        uniqZFields.add(rf.name);
                    }
                }
                if (uniqZFields.size() >= 2) {
                    ctx.addField("MainTabsActivity", "showFeedTab", uniqZFields.get(0));
                    ctx.addField("MainTabsActivity", "showCallsTab", uniqZFields.get(1));
                }
            }
        }
        if (fadeViewField == null) {
            // Only fall back to a unique raw android.view.View field (never mis-map HintView2/accountSwitchHint!)
            fadeViewField = scanner.findSingleField(mainTabsDesc, false, "Landroid/view/View;");
        }

        if (fadeViewField != null) ctx.addField("MainTabsActivity", "fadeView", fadeViewField);
        if (checkCallTabMethod != null) ctx.addMethod("MainTabsActivity", "checkUi_callTabVisible", checkCallTabMethod);
        if (selectTabMethod != null) {
            ctx.addMethod("MainTabsActivity", "selectTab", selectTabMethod);
            String indexToPosMethod = resolveMainTabsIndexToPosition(scanner, mainTabsDesc, selectTabMethod);
            if (indexToPosMethod != null) {
                ctx.addMethod("MainTabsActivity", "indexToPosition", indexToPosMethod);
            }
        }
        if (tabsPosMethod != null) ctx.addMethod("MainTabsActivity", "checkUi_tabsPosition", tabsPosMethod);
        if (fadeViewMethod != null) ctx.addMethod("MainTabsActivity", "checkUi_fadeView", fadeViewMethod);

        resolveNewsFeedGates(ctx, scanner, mainTabsDesc);

        String vpaDesc = scanner.getSuperClass(mainTabsDesc);
        if (vpaDesc != null && !"Ljava/lang/Object;".equals(vpaDesc)) {
            String vpFieldName = null;
            String vpLayoutDesc = null;
            String vpFixedDesc = null;
            for (DexScanner.FieldInfo f : scanner.getFields(vpaDesc)) {
                if (f.isStatic) continue;
                String sup = scanner.getSuperClass(f.typeDesc);
                if (sup != null && !sup.startsWith("Landroid/") && !sup.startsWith("Ljava/")) {
                    vpFieldName = f.name;
                    vpLayoutDesc = f.typeDesc;
                    vpFixedDesc = sup;
                    break;
                }
            }
            if (vpFieldName != null && vpLayoutDesc != null) {
                ctx.addField("ViewPagerActivity", "viewPager", vpFieldName);
                ctx.addClass(ClassNames.VIEW_PAGER_ACTIVITY_PAGER_LAYOUT, vpLayoutDesc);

                String backwardMeth = null;
                String forwardMeth = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(vpLayoutDesc)) {
                    if (!m.isStatic && "Z".equals(m.returnDesc)
                            && m.paramDescs.length == 1 && "Landroid/view/MotionEvent;".equals(m.paramDescs[0])) {
                        if ("canScrollBackward".equals(m.name)) {
                            backwardMeth = m.name;
                        } else if ("canScrollForward".equals(m.name)) {
                            forwardMeth = m.name;
                        } else if (m.containsConstInt(1)) {
                            forwardMeth = m.name;
                        } else {
                            backwardMeth = m.name;
                        }
                    }
                }
                if (backwardMeth != null) ctx.addMethod("ViewPagerActivityPagerLayout", "canScrollBackward", backwardMeth);
                if (forwardMeth != null) ctx.addMethod("ViewPagerActivityPagerLayout", "canScrollForward", forwardMeth);

                String getPosMeth = null;
                String scrollToPosMeth = null;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(mainTabsDesc, "onBackPressed", new String[]{"Z"}, null)) {
                    if (!ref.ownerDesc.equals(vpFixedDesc) && !ref.ownerDesc.equals(vpLayoutDesc)) continue;
                    if (getPosMeth == null && ref.paramDescs.length == 0 && "I".equals(ref.returnDesc)) {
                        getPosMeth = ref.name;
                    } else if (scrollToPosMeth == null && ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0])
                            && ("Z".equals(ref.returnDesc) || "V".equals(ref.returnDesc))) {
                        scrollToPosMeth = ref.name;
                    }
                }
                if (getPosMeth == null && vpFixedDesc != null && MappingContext.hasZeroArgMethodNamed(scanner, vpFixedDesc, "getCurrentPosition")) {
                    getPosMeth = "getCurrentPosition";
                }
                if (scrollToPosMeth == null && vpFixedDesc != null) {
                    for (DexScanner.MethodInfo m : scanner.getMethods(vpFixedDesc)) {
                        if (!m.isStatic && "scrollToPosition".equals(m.name)
                                && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                            scrollToPosMeth = "scrollToPosition";
                            break;
                        }
                    }
                }
                if (getPosMeth != null) ctx.addMethod("ViewPagerFixed", "getCurrentPosition", getPosMeth);
                if (scrollToPosMeth != null) ctx.addMethod("ViewPagerFixed", "scrollToPosition", scrollToPosMeth);
            }
        }

        if (userConfigDesc != null) {
            String showCallsTabField = null;
            if (MappingContext.hasFieldNamed(scanner, userConfigDesc, "showCallsTab")) {
                showCallsTabField = "showCallsTab";
            }
            if (showCallsTabField == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
                    if (m.codeOff == 0 || !m.usesString("showCallsTab")) continue;
                    DexScanner.FieldInfo fi = scanner.findInstanceFieldWrittenAfterString(
                            userConfigDesc, m.name, m.paramDescs, "showCallsTab", userConfigDesc, "Z", 12);
                    if (fi != null) {
                        showCallsTabField = fi.name;
                        break;
                    }
                }
            }
            if (showCallsTabField != null) {
                ctx.addField("UserConfig", "showCallsTab", showCallsTabField);
            }
        }
    }

    private static boolean isAnimatedLinearOwner(DexScanner scanner, String ownerDesc, String animLinearDesc) {
        if (ownerDesc == null) return false;
        return ownerDesc.equals(animLinearDesc)
                || "Lorg/telegram/ui/Components/AnimatedLinearLayout;".equals(ownerDesc)
                || (animLinearDesc != null && scanner.isSubclassOf(ownerDesc, animLinearDesc));
    }

    private static void resolveNewsFeedGates(MappingContext ctx, DexScanner scanner, String mainTabsDesc) {
        String msgCtrlDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGES_CONTROLLER);
        if (msgCtrlDesc == null || mainTabsDesc == null) return;

        Set<String> calledBoolMethods = new LinkedHashSet<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.codeOff == 0) continue;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    mainTabsDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                    calledBoolMethods.add(ref.name);
                }
            }
        }
        if (calledBoolMethods.isEmpty()) return;

        String availMethod = null;
        Set<String> stringMatchedAvail = new LinkedHashSet<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                    && m.usesString("enabled") && m.usesString("disabled") && m.usesString("premium")) {
                stringMatchedAvail.add(m.name);
                if (availMethod == null && calledBoolMethods.contains(m.name)) {
                    availMethod = m.name;
                }
            }
        }
        String userConfigDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        // Fallback for forks (e.g. Forkgram 13.4.5+) that wrap isNewsFeedAvailable() with a custom toggle before calling the original method
        if (availMethod == null && !stringMatchedAvail.isEmpty()) {
            Set<String> wrapperCandidates = new LinkedHashSet<>();
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0
                        || !calledBoolMethods.contains(m.name)
                        || "callsTabShown".equals(m.name)) {
                    continue;
                }
                boolean delegatesToAvail = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                    if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0
                            && stringMatchedAvail.contains(ref.name)) {
                        delegatesToAvail = true;
                        break;
                    }
                }
                if (!delegatesToAvail) continue;
                if (readsUserConfigBoolField(scanner, msgCtrlDesc, m, userConfigDesc)) {
                    continue;
                }
                wrapperCandidates.add(m.name);
            }
            if (wrapperCandidates.size() == 1) {
                availMethod = wrapperCandidates.iterator().next();
            }
        }
        if (availMethod == null) return;
        ctx.addMethod("MessagesController", "isNewsFeedAvailable", availMethod);

        String callsTabShownMethod = resolveCallsTabShownMethod(
                ctx, scanner, msgCtrlDesc, calledBoolMethods, availMethod, stringMatchedAvail);
        if (callsTabShownMethod != null) {
            ctx.addMethod("MessagesController", "callsTabShown", callsTabShownMethod);
        }

        String checkOptionalTabsMethod = resolveMainTabsCheckOptionalTabsMethod(
                ctx, scanner, mainTabsDesc, msgCtrlDesc, availMethod, callsTabShownMethod);
        if (checkOptionalTabsMethod != null) {
            ctx.addMethod("MainTabsActivity", "checkOptionalTabs", checkOptionalTabsMethod);
        }
    }

    static boolean isViewSubclass(DexScanner scanner, String classDesc) {
        if (classDesc == null || !classDesc.startsWith("L")
                || classDesc.startsWith("Ljava/")
                || classDesc.startsWith("Landroid/")
                || classDesc.startsWith("Landroidx/")) {
            return false;
        }
        return scanner.isSubclassOf(classDesc, "Landroid/widget/LinearLayout;")
                || scanner.isSubclassOf(classDesc, "Landroid/widget/FrameLayout;")
                || scanner.isSubclassOf(classDesc, "Landroid/view/ViewGroup;")
                || scanner.isSubclassOf(classDesc, "Landroid/view/View;");
    }

    private static boolean readsUserConfigBoolField(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo m, String userConfigDesc) {
        if (userConfigDesc == null) return false;
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                ownerDesc, m.name, m.paramDescs, userConfigDesc)) {
            if ("Z".equals(rf.typeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static String resolveCallsTabShownMethod(
            MappingContext ctx,
            DexScanner scanner,
            String msgCtrlDesc,
            Set<String> calledBoolMethods,
            String availMethod,
            Set<String> stringMatchedAvail) {
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (!m.isStatic && "callsTabShown".equals(m.name)
                    && m.paramDescs.length == 0 && "Z".equals(m.returnDesc)) {
                return m.name;
            }
        }
        String userConfigDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0
                    || availMethod.equals(m.name)
                    || (stringMatchedAvail != null && stringMatchedAvail.contains(m.name))
                    || !calledBoolMethods.contains(m.name)) {
                continue;
            }
            boolean callsAvail = false;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ((availMethod.equals(ref.name)
                        || (stringMatchedAvail != null && stringMatchedAvail.contains(ref.name)))
                        && ref.paramDescs.length == 0
                        && "Z".equals(ref.returnDesc)) {
                    callsAvail = true;
                    break;
                }
            }
            if (!callsAvail) continue;
            if (userConfigDesc != null && !readsUserConfigBoolField(scanner, msgCtrlDesc, m, userConfigDesc)) {
                continue;
            }
            return m.name;
        }
        return null;
    }

    private static String resolveMainTabsCheckOptionalTabsMethod(
            MappingContext ctx,
            DexScanner scanner,
            String mainTabsDesc,
            String msgCtrlDesc,
            String availMethod,
            String callsTabShownMethod) {
        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (!m.isStatic && "checkOptionalTabs".equals(m.name)
                    && m.paramDescs.length == 0 && "V".equals(m.returnDesc)) {
                return m.name;
            }
        }
        String mappedOnResume = ctx.methodMap.get("MainTabsActivity#onResume");
        String mappedTabsPos = ctx.methodMap.get("MainTabsActivity#checkUi_tabsPosition");
        String mappedFadeView = ctx.methodMap.get("MainTabsActivity#checkUi_fadeView");
        String showFeedField = ctx.fieldMap.get("MainTabsActivity#showFeedTab");

        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("<init>".equals(m.name) || "<clinit>".equals(m.name)
                    || "onFragmentCreate".equals(m.name) || "onResume".equals(m.name)
                    || (mappedOnResume != null && mappedOnResume.equals(m.name))
                    || (mappedTabsPos != null && mappedTabsPos.equals(m.name))
                    || (mappedFadeView != null && mappedFadeView.equals(m.name))) {
                continue;
            }
            boolean callsAvail = false;
            boolean callsCallsShown = (callsTabShownMethod == null);
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    mainTabsDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                    if (availMethod.equals(ref.name)) callsAvail = true;
                    if (callsTabShownMethod != null && callsTabShownMethod.equals(ref.name)) {
                        callsCallsShown = true;
                    }
                }
            }
            if (!callsAvail || !callsCallsShown) continue;

            boolean writesBoolField = false;
            for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                    mainTabsDesc, m.name, m.paramDescs, mainTabsDesc)) {
                if (!wf.isStatic && "Z".equals(wf.typeDesc)
                        && (showFeedField == null || showFeedField.equals(wf.name))) {
                    writesBoolField = true;
                    break;
                }
            }
            if (writesBoolField) {
                return m.name;
            }
        }
        return null;
    }

    private static String resolveMainTabsIndexToPosition(
            DexScanner scanner, String mainTabsDesc, String selectTabMethod) {
        if (selectTabMethod != null) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    mainTabsDesc, selectTabMethod, new String[]{"I", "Z"}, mainTabsDesc)) {
                if (ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0]) && "I".equals(ref.returnDesc)) {
                    return ref.name;
                }
            }
        }
        String single = null;
        int count = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(mainTabsDesc)) {
            if (m.paramDescs.length == 1 && "I".equals(m.paramDescs[0]) && "I".equals(m.returnDesc)) {
                if ("indexToPosition".equals(m.name)) {
                    return m.name;
                }
                single = m.name;
                count++;
            }
        }
        return count == 1 ? single : null;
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
        if (MappingContext.hasFieldNamed(scanner, proxyListDesc, "useProxyRow")) {
            ctx.addField("ProxyListActivity", "useProxyRow", "useProxyRow");
        }
        if (MappingContext.hasFieldNamed(scanner, proxyListDesc, "proxyAddRow")) {
            ctx.addField("ProxyListActivity", "proxyAddRow", "proxyAddRow");
        }

        String listViewField = null;
        boolean listViewIsRecycler = false;
        String listAdapterField = null;
        for (DexScanner.FieldInfo f : scanner.getFields(proxyListDesc)) {
            if (f.isStatic || !f.typeDesc.startsWith("L")) continue;
            boolean isRecycler = scanner.isSubclassOf(f.typeDesc, "Landroidx/recyclerview/widget/RecyclerView;");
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

    private static String resolveChatActivityDialogIdField(DexScanner scanner, String chatActDesc) {
        if (chatActDesc == null) return null;
        if (MappingContext.hasFieldNamed(scanner, chatActDesc, "dialog_id")) {
            return "dialog_id";
        }
        Set<String> encWrittenLongs = new HashSet<>();
        List<DexScanner.MethodInfo> chatMethods = scanner.getMethods(chatActDesc);
        for (DexScanner.MethodInfo m : chatMethods) {
            if (!m.isStatic && m.codeOff != 0 && m.usesString("enc_id") && m.usesString("chat_id")) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                    if ("J".equals(wf.typeDesc)) {
                        encWrittenLongs.add(wf.name);
                    }
                }
            }
        }
        Set<String> getterFields = new LinkedHashSet<>();
        for (DexScanner.MethodInfo m : chatMethods) {
            if (!m.isStatic && m.paramDescs.length == 0 && "J".equals(m.returnDesc) && m.getInsnsSize() <= 4) {
                List<DexScanner.FieldInfo> rf = scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc);
                if (rf.size() == 1 && "J".equals(rf.get(0).typeDesc)
                        && (encWrittenLongs.isEmpty() || encWrittenLongs.contains(rf.get(0).name))) {
                    getterFields.add(rf.get(0).name);
                }
            }
        }
        if (getterFields.isEmpty()) {
            getterFields.addAll(encWrittenLongs);
        }
        if (getterFields.size() == 1) {
            return getterFields.iterator().next();
        }
        if (getterFields.isEmpty()) return null;

        Map<String, Integer> readCounts = new HashMap<>();
        for (String cand : getterFields) {
            readCounts.put(cand, 0);
        }
        for (DexScanner.MethodInfo m : chatMethods) {
            if (m.isStatic || m.codeOff == 0) continue;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(chatActDesc, m.name, m.paramDescs, chatActDesc)) {
                if ("J".equals(rf.typeDesc) && readCounts.containsKey(rf.name)) {
                    readCounts.put(rf.name, readCounts.get(rf.name) + 1);
                }
            }
        }
        String best = null;
        int bestCount = 0;
        for (Map.Entry<String, Integer> e : readCounts.entrySet()) {
            if (e.getValue() > bestCount) {
                bestCount = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }
}
