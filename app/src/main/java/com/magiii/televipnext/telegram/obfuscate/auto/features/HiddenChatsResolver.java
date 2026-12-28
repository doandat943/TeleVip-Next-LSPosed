package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolves Hidden Chats UI targets (DialogsActivity, ActionBar, ShareAlert/Adapters, DialogsAdapter, Search).
 */
public final class HiddenChatsResolver {

    private HiddenChatsResolver() {}

    public static void resolveHiddenChatsUiTargets(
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
            String createTitleMeth = resolveActionBarCreateTitleTextView(scanner, actionBarDesc, titleFld);
            if (createTitleMeth != null) {
                ctx.addMethod("ActionBar", "createTitleTextView", createTitleMeth);
            }
            String setTitleMeth = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(actionBarDesc)) {
                if (!m.isStatic && "setTitle".equals(m.name) && "V".equals(m.returnDesc)
                        && m.paramDescs.length == 1 && "Ljava/lang/CharSequence;".equals(m.paramDescs[0])) {
                    setTitleMeth = m.name;
                    break;
                }
            }
            if (setTitleMeth == null) {
                setTitleMeth = ctx.methodMap.get("ActionBar#setTitle");
            }
            if (setTitleMeth == null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(actionBarDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc)
                            && m.paramDescs.length == 1 && "Ljava/lang/CharSequence;".equals(m.paramDescs[0])) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                actionBarDesc, m.name, m.paramDescs, actionBarDesc)) {
                            if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                                    && "Ljava/lang/CharSequence;".equals(ref.paramDescs[0])) {
                                setTitleMeth = m.name;
                                break;
                            }
                        }
                        if (setTitleMeth != null) break;
                    }
                }
            }
            if (setTitleMeth != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        actionBarDesc, setTitleMeth, new String[]{"Ljava/lang/CharSequence;"}, actionBarDesc)) {
                    if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                            && "Ljava/lang/CharSequence;".equals(ref.paramDescs[0])) {
                        ctx.addMethod("ActionBar", "setTitleDrawable", ref.name);
                        String lastTitleFld = null;
                        String lastRightDrawableFld = null;
                        for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                                actionBarDesc, ref.name, ref.paramDescs, actionBarDesc)) {
                            if (lastTitleFld == null && "Ljava/lang/CharSequence;".equals(wf.typeDesc)) {
                                lastTitleFld = wf.name;
                            } else if (lastRightDrawableFld == null
                                    && (ref.paramDescs[1].equals(wf.typeDesc)
                                            || scanner.isAssignableTo(ref.paramDescs[1], wf.typeDesc))) {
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
            String ssCount = resolveAdapterGetItemCount(ctx, scanner, shareSearchDesc);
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
                    String sdCount = resolveAdapterGetItemCount(ctx, scanner, shareDialogsDesc);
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
            ctx.addClass(ClassNames.DIALOGS_MOVE_OWNER, moveOwnerDesc);
            ctx.addMethod("DialogsMoveOwner", "moveDialogs", moveDialogsName[0]);
            if (scanner.isSubclassOf(moveOwnerDesc, ctx.resolvedDescOrRaw(ClassNames.RECYCLER_VIEW_ADAPTER))) {
                ctx.addClass(ClassNames.DIALOGS_ADAPTER, moveOwnerDesc);
                ctx.addMethod("DialogsAdapter", "moveDialogs", moveDialogsName[0]);
            }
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
            String getItemCount = resolveAdapterGetItemCount(ctx, scanner, searchAdapterDesc);
            if (getItemCount != null) {
                ctx.addMethod("DialogsSearchAdapter", "getItemCount", getItemCount);
            }
            String srFld = MappingContext.hasFieldNamed(scanner, searchAdapterDesc, "searchResult") ? "searchResult" : null;
            String srnFld = MappingContext.hasFieldNamed(scanner, searchAdapterDesc, "searchResultNames") ? "searchResultNames" : null;
            DexScanner.MethodInfo getItemM = null;
            DexScanner.MethodInfo onBindM = null;
            DexScanner.MethodInfo searchDialogsM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(searchAdapterDesc)) {
                if (m.isStatic) continue;
                if ("Ljava/lang/Object;".equals(m.returnDesc) && m.paramDescs.length == 1 && "I".equals(m.paramDescs[0])) {
                    if (getItemM == null || m.getInsnsSize() > getItemM.getInsnsSize()) getItemM = m;
                } else if ("V".equals(m.returnDesc) && m.paramDescs.length == 2
                        && m.paramDescs[0].startsWith("L") && "I".equals(m.paramDescs[1]) && m.getInsnsSize() >= 200) {
                    if (onBindM == null || m.getInsnsSize() > onBindM.getInsnsSize()) onBindM = m;
                } else if ("V".equals(m.returnDesc) && (m.paramDescs.length == 2 || m.paramDescs.length == 3)) {
                    boolean hasStr = false;
                    boolean hasInt = false;
                    boolean allValid = true;
                    for (String p : m.paramDescs) {
                        if ("Ljava/lang/String;".equals(p)) {
                            if (hasStr) allValid = false;
                            hasStr = true;
                        } else if ("I".equals(p)) {
                            if (hasInt) allValid = false;
                            hasInt = true;
                        } else if (!"Z".equals(p)) {
                            allValid = false;
                        }
                    }
                    if (hasStr && hasInt && allValid) {
                        boolean isNamed = "searchDialogs".equals(m.name);
                        boolean prevNamed = searchDialogsM != null && "searchDialogs".equals(searchDialogsM.name);
                        if (searchDialogsM == null
                                || (isNamed && !prevNamed)
                                || (isNamed == prevNamed && m.getInsnsSize() > searchDialogsM.getInsnsSize())) {
                            searchDialogsM = m;
                        }
                    }
                }
            }
            if ((srFld == null || srnFld == null) && getItemM != null && onBindM != null) {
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
            if (srFld != null) ctx.addField("DialogsSearchAdapter", "searchResult", srFld);
            if (srnFld != null) ctx.addField("DialogsSearchAdapter", "searchResultNames", srnFld);

            if (searchDialogsM != null) {
                ctx.addMethod("DialogsSearchAdapter", "searchDialogs", searchDialogsM.name);
            }
            String lastSearchFld = MappingContext.hasFieldNamed(scanner, searchAdapterDesc, "lastSearchText")
                    ? "lastSearchText" : null;
            if (lastSearchFld == null && searchDialogsM != null) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        searchAdapterDesc, searchDialogsM.name, searchDialogsM.paramDescs, searchAdapterDesc)) {
                    if ("Ljava/lang/String;".equals(wf.typeDesc)) {
                        lastSearchFld = wf.name;
                        break;
                    }
                }
            }
            if (lastSearchFld != null) {
                ctx.addField("DialogsSearchAdapter", "lastSearchText", lastSearchFld);
            }

            // ProfileSearchCell + setData(Object, EncryptedChat, CharSequence, CharSequence, boolean, boolean)
            String profileSearchCellDesc = null;
            String profileSearchSetData = null;
            if (onBindM != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        searchAdapterDesc, onBindM.name, onBindM.paramDescs, null)) {
                    if ("V".equals(ref.returnDesc)
                            && ref.paramDescs.length == 6
                            && "Ljava/lang/Object;".equals(ref.paramDescs[0])
                            && "Ljava/lang/CharSequence;".equals(ref.paramDescs[2])
                            && "Ljava/lang/CharSequence;".equals(ref.paramDescs[3])
                            && "Z".equals(ref.paramDescs[4])
                            && "Z".equals(ref.paramDescs[5])) {
                        profileSearchCellDesc = ref.ownerDesc;
                        profileSearchSetData = ref.name;
                        break;
                    }
                }
            }
            if (profileSearchCellDesc == null
                    && MappingContext.hasClass(scanner, "Lorg/telegram/ui/Cells/ProfileSearchCell;")) {
                profileSearchCellDesc = "Lorg/telegram/ui/Cells/ProfileSearchCell;";
                for (DexScanner.MethodInfo m : scanner.getMethods(profileSearchCellDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 6
                            && "Ljava/lang/Object;".equals(m.paramDescs[0])
                            && "Ljava/lang/CharSequence;".equals(m.paramDescs[2])
                            && "Ljava/lang/CharSequence;".equals(m.paramDescs[3])
                            && "Z".equals(m.paramDescs[4]) && "Z".equals(m.paramDescs[5])) {
                        profileSearchSetData = m.name;
                        break;
                    }
                }
            }
            if (profileSearchCellDesc != null) {
                ctx.addClass(ClassNames.PROFILE_SEARCH_CELL, profileSearchCellDesc);
                if (profileSearchSetData != null) {
                    ctx.addMethod("ProfileSearchCell", "setData", profileSearchSetData);
                }
            }
        }

        // 6. SearchAdapterHelper ("DELETE FROM hashtag_recent_v2 WHERE 1")
        String sahDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/ui/Adapters/", null, "DELETE FROM hashtag_recent_v2 WHERE 1");
        if (sahDesc != null && countArrayListFields(scanner, sahDesc) < 3) {
            // R8 synthetic Runnable lambda (e.g., Les9; on Telegram 13.4.6) holds a reference
            // to the real SearchAdapterHelper class (Lhs9;, which owns >= 5 ArrayList fields).
            for (DexScanner.FieldInfo fi : scanner.getFields(sahDesc)) {
                if (!fi.isStatic && fi.typeDesc.startsWith("L")
                        && !fi.typeDesc.startsWith("Ljava/") && !fi.typeDesc.startsWith("Landroid/")
                        && countArrayListFields(scanner, fi.typeDesc) >= 3) {
                    sahDesc = fi.typeDesc;
                    break;
                }
            }
        }
        if (sahDesc != null) {
            ctx.addClass(ClassNames.SEARCH_ADAPTER_HELPER, sahDesc);
        }
    }

    private static int countArrayListFields(DexScanner scanner, String classDesc) {
        int count = 0;
        for (DexScanner.FieldInfo f : scanner.getFields(classDesc)) {
            if (!f.isStatic && "Ljava/util/ArrayList;".equals(f.typeDesc)) {
                count++;
            }
        }
        return count;
    }

    private static String resolveAdapterGetItemCount(
            MappingContext ctx, DexScanner scanner, String adapterDesc) {
        String rvGetItemCount = ctx.methodMap.get("RecyclerView$Adapter#getItemCount");
        if (rvGetItemCount != null && MappingContext.hasZeroArgMethodNamed(scanner, adapterDesc, rvGetItemCount)) {
            return rvGetItemCount;
        }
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

    private static String resolveActionBarCreateTitleTextView(
            DexScanner scanner, String actionBarDesc, String titleFld) {
        if (MappingContext.hasMethodNamed(scanner, actionBarDesc, "createTitleTextView")) {
            return "createTitleTextView";
        }
        if (titleFld == null) return null;
        String uniqueOneArg = findUniqueTitleViewCreator(scanner, actionBarDesc, titleFld, new String[]{"I"}, 75);
        if (uniqueOneArg != null) return uniqueOneArg;
        return findUniqueTitleViewCreator(scanner, actionBarDesc, titleFld, new String[]{"I", "Z"}, 100);
    }

    private static String findUniqueTitleViewCreator(
            DexScanner scanner, String actionBarDesc, String titleFld, String[] params, int minInsns) {
        String match = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(actionBarDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != params.length) continue;
            boolean sigOk = true;
            for (int i = 0; i < params.length; i++) {
                if (!params[i].equals(m.paramDescs[i])) {
                    sigOk = false;
                    break;
                }
            }
            if (!sigOk || m.getInsnsSize() < minInsns) continue;
            boolean usesTitle = false;
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                    actionBarDesc, m.name, m.paramDescs, actionBarDesc)) {
                if (titleFld.equals(rf.name)) {
                    usesTitle = true;
                    break;
                }
            }
            if (!usesTitle) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                        actionBarDesc, m.name, m.paramDescs, actionBarDesc)) {
                    if (titleFld.equals(wf.name)) {
                        usesTitle = true;
                        break;
                    }
                }
            }
            if (!usesTitle) continue;
            if (match != null && !match.equals(m.name)) {
                return null;
            }
            match = m.name;
        }
        return match;
    }
}
