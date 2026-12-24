package com.magiii.televipnext.telegram.obfuscate.auto.features;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves multi-client {@code SharedMediaLayout} structural targets for shared-media selection,
 * album-safe bulk forwarding, pagination evidence, profile header scroll, and media cell checkboxes.
 */
public final class SharedMediaResolver {

    private static final String VIEW = "Landroid/view/View;";
    private static final String FRAME = "Landroid/widget/FrameLayout;";
    private static final String RECYCLER = "Landroidx/recyclerview/widget/RecyclerView;";
    private static final String ARRAY_LIST = "Ljava/util/ArrayList;";
    private static final String SPARSE_ARRAYS = "[Landroid/util/SparseArray;";

    private SharedMediaResolver() {}

    public static void resolve(MappingContext ctx, DexScanner scanner) {
        String layoutDesc = ctx.resolvedDescOrRaw(ClassNames.SHARED_MEDIA_LAYOUT);
        String msgObjDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        if (!MappingContext.hasClass(scanner, layoutDesc)
                || !MappingContext.hasClass(scanner, msgObjDesc)) {
            return;
        }

        String selectedField = singleFieldByType(scanner.getFields(layoutDesc), SPARSE_ARRAYS);
        if (selectedField != null) {
            ctx.addField("SharedMediaLayout", "selectedMedia", selectedField);
        }

        String[] dataHolder = findMediaListArray(scanner, layoutDesc);
        String dataField = dataHolder != null ? dataHolder[0] : null;
        String dataDesc = dataHolder != null ? dataHolder[1] : null;
        if (dataField != null && dataDesc != null) {
            ctx.addField("SharedMediaLayout", "mediaData", dataField);
            ctx.addClass(ClassNames.SHARED_MEDIA_DATA, dataDesc);
        }

        DexScanner.MethodInfo clickMethod = findMediaItemClick(scanner, layoutDesc, msgObjDesc);
        DexScanner.MethodInfo longClickMethod = findMediaItemLongClick(scanner, layoutDesc, msgObjDesc);
        if (clickMethod != null) {
            ctx.addMethod("SharedMediaLayout", "mediaItemClick", clickMethod.name);
        }
        if (longClickMethod != null) {
            ctx.addMethod("SharedMediaLayout", "mediaItemLongClick", longClickMethod.name);
        }

        if (clickMethod != null && longClickMethod != null) {
            String counter = findSelectionCounter(scanner, layoutDesc, clickMethod, longClickMethod);
            if (counter != null) {
                ctx.addMethod("SharedMediaLayout", "updateSelectionCounter", counter);
            } else {
                String counterView = findSelectionCounterView(scanner, layoutDesc, clickMethod, longClickMethod);
                if (counterView != null) {
                    ctx.addField("SharedMediaLayout", "selectionCounterView", counterView);
                }
            }
            String currentTab = findCurrentTab(scanner, layoutDesc, clickMethod, longClickMethod);
            if (currentTab != null) {
                ctx.addMethod("SharedMediaLayout", "currentMediaTab", currentTab);
            }
            resolveSelectionMode(ctx, scanner, layoutDesc, clickMethod, longClickMethod);
        }

        if (selectedField != null) {
            resolveActionAndForwardTargets(ctx, scanner, layoutDesc, selectedField);
        }

        PageTarget page = findPage(ctx, scanner, layoutDesc);
        resolveRoomAndActions(ctx, scanner, layoutDesc, selectedField, page);
        if (page != null) {
            ctx.addClass(ClassNames.SHARED_MEDIA_PAGE, page.type);
            ctx.addMethod("SharedMediaLayout", "mediaPage", page.getter);
            ctx.addMethod("SharedMediaLayout", "checkOlderPage", page.pagination);
            if (page.switchTab != null) {
                ctx.addMethod("SharedMediaLayout", "switchMediaTab", page.switchTab);
            }
            ctx.addField("SharedMediaLayout$MediaPage", "recycler", page.recyclerField);
            ctx.addField("SharedMediaLayout$MediaPage", "layoutManager", page.managerField);
            ctx.addClass(ClassNames.SHARED_MEDIA_LAYOUT_MANAGER, page.managerType);
            ctx.addMethod("SharedMediaLayout$LayoutManager", "scrollToPositionWithOffset", page.scroll);
        }

        if (dataDesc != null) {
            resolvePaginationData(ctx, scanner, dataDesc);
        }

        resolveProfileTargets(ctx, scanner, layoutDesc, page);
        resolveMediaCells(ctx, scanner, msgObjDesc);
    }

    private static DexScanner.MethodInfo findMediaItemClick(
            DexScanner scanner, String layoutDesc, String msgObjDesc) {
        DexScanner.MethodInfo exact = null;
        DexScanner.MethodInfo unique = null;
        int count = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)) continue;
            if ((m.paramDescs.length == 4 || m.paramDescs.length == 5)
                    && "I".equals(m.paramDescs[0])
                    && (VIEW.equals(m.paramDescs[1]) || FRAME.equals(m.paramDescs[1]))
                    && msgObjDesc.equals(m.paramDescs[2])
                    && "I".equals(m.paramDescs[3])
                    && (m.paramDescs.length == 4 || "I".equals(m.paramDescs[4]))) {
                if ("onItemClick".equals(m.name)) {
                    exact = m;
                }
                unique = m;
                count++;
            }
        }
        if (exact != null) return exact;
        return count == 1 ? unique : null;
    }

    private static DexScanner.MethodInfo findMediaItemLongClick(
            DexScanner scanner, String layoutDesc, String msgObjDesc) {
        DexScanner.MethodInfo exact = null;
        DexScanner.MethodInfo unique = null;
        int count = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
            if (m.isStatic || !"Z".equals(m.returnDesc)) continue;
            if ((m.paramDescs.length == 4 || m.paramDescs.length == 5)
                    && msgObjDesc.equals(m.paramDescs[0])
                    && (VIEW.equals(m.paramDescs[1]) || FRAME.equals(m.paramDescs[1]))
                    && "I".equals(m.paramDescs[2])
                    && "Z".equals(m.paramDescs[3])
                    && (m.paramDescs.length == 4 || "I".equals(m.paramDescs[4]))) {
                if ("onItemLongClick".equals(m.name)) {
                    exact = m;
                }
                unique = m;
                count++;
            }
        }
        if (exact != null) return exact;
        return count == 1 ? unique : null;
    }

    private static List<DexScanner.MethodInfo> collectOneHopCallees(
            DexScanner scanner, String layoutDesc, DexScanner.MethodInfo root) {
        List<DexScanner.MethodInfo> callees = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layoutDesc, root.name, root.paramDescs, layoutDesc)) {
            if (root.name.equals(ref.name) && Arrays.equals(root.paramDescs, ref.paramDescs)) {
                continue;
            }
            String sig = ref.name + Arrays.toString(ref.paramDescs);
            if (!seen.add(sig)) continue;
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (!m.isStatic && m.codeOff != 0 && m.name.equals(ref.name)
                        && Arrays.equals(m.paramDescs, ref.paramDescs)) {
                    callees.add(m);
                    break;
                }
            }
        }
        return callees;
    }

    private static String findSelectionCounter(
            DexScanner scanner, String layoutDesc,
            DexScanner.MethodInfo click, DexScanner.MethodInfo longClick) {
        Set<String> fromClick = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layoutDesc, click.name, click.paramDescs, layoutDesc)) {
            if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                    && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1])) {
                fromClick.add(ref.name);
            }
        }
        for (DexScanner.MethodInfo hop : collectOneHopCallees(scanner, layoutDesc, click)) {
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    layoutDesc, hop.name, hop.paramDescs, layoutDesc)) {
                if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                        && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1])) {
                    fromClick.add(ref.name);
                }
            }
        }
        Set<String> both = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layoutDesc, longClick.name, longClick.paramDescs, layoutDesc)) {
            if (fromClick.contains(ref.name) && "V".equals(ref.returnDesc)
                    && ref.paramDescs.length == 2
                    && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1])) {
                both.add(ref.name);
            }
        }
        return both.size() == 1 ? both.iterator().next() : null;
    }

    private static String findSelectionCounterView(
            DexScanner scanner, String layoutDesc,
            DexScanner.MethodInfo click, DexScanner.MethodInfo longClick) {
        Set<String> readByClick = new HashSet<>();
        for (DexScanner.FieldInfo f : scanner.getReadInstanceFieldsInMethod(
                layoutDesc, click.name, click.paramDescs, layoutDesc)) {
            if (f.typeDesc != null && f.typeDesc.endsWith("/NumberTextView;")) {
                readByClick.add(f.name);
            }
        }
        Set<String> readByBoth = new HashSet<>();
        for (DexScanner.FieldInfo f : scanner.getReadInstanceFieldsInMethod(
                layoutDesc, longClick.name, longClick.paramDescs, layoutDesc)) {
            if (readByClick.contains(f.name)) {
                readByBoth.add(f.name);
            }
        }
        if (readByBoth.contains("selectedMessagesCountTextView")) {
            return "selectedMessagesCountTextView";
        }
        return readByBoth.size() == 1 ? readByBoth.iterator().next() : null;
    }

    private static String findCurrentTab(
            DexScanner scanner, String layoutDesc,
            DexScanner.MethodInfo click, DexScanner.MethodInfo longClick) {
        Map<String, Integer> count = new HashMap<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layoutDesc, click.name, click.paramDescs, layoutDesc)) {
            if ("I".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                count.merge(ref.name, 1, Integer::sum);
            }
        }
        Set<String> pressed = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layoutDesc, longClick.name, longClick.paramDescs, layoutDesc)) {
            if ("I".equals(ref.returnDesc) && ref.paramDescs.length == 0) {
                pressed.add(ref.name);
            }
        }
        String candidate = null;
        int max = 1;
        boolean tied = false;
        for (Map.Entry<String, Integer> e : count.entrySet()) {
            if (!pressed.contains(e.getKey()) || e.getValue() < 2) continue;
            if (e.getValue() > max) {
                max = e.getValue();
                candidate = e.getKey();
                tied = false;
            } else if (e.getValue() == max) {
                tied = true;
            }
        }
        if (!tied && candidate != null) {
            return candidate;
        }
        return MappingContext.hasZeroArgMethodNamed(scanner, layoutDesc, "getClosestTab")
                ? "getClosestTab" : null;
    }

    private static void resolveSelectionMode(
            MappingContext ctx, DexScanner scanner, String layoutDesc,
            DexScanner.MethodInfo click, DexScanner.MethodInfo longClick) {
        Set<String> clicked = new HashSet<>();
        for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                layoutDesc, click.name, click.paramDescs, layoutDesc)) {
            if ("V".equals(call.returnDesc)
                    && call.paramDescs.length == 1 && "Z".equals(call.paramDescs[0])) {
                clicked.add(call.name);
            }
        }
        for (DexScanner.MethodInfo hop : collectOneHopCallees(scanner, layoutDesc, click)) {
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    layoutDesc, hop.name, hop.paramDescs, layoutDesc)) {
                if ("V".equals(call.returnDesc)
                        && call.paramDescs.length == 1 && "Z".equals(call.paramDescs[0])) {
                    clicked.add(call.name);
                }
            }
        }
        String setter = null;
        String stateField = null;
        for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                layoutDesc, longClick.name, longClick.paramDescs, layoutDesc)) {
            if (!clicked.contains(call.name) || !"V".equals(call.returnDesc)
                    || call.paramDescs.length != 1 || !"Z".equals(call.paramDescs[0])) {
                continue;
            }
            String writtenBoolean = null;
            for (DexScanner.FieldInfo field : scanner.getWrittenFieldsInMethod(
                    layoutDesc, call.name, call.paramDescs, layoutDesc)) {
                if (!"Z".equals(field.typeDesc)) continue;
                if (writtenBoolean != null && !writtenBoolean.equals(field.name)) {
                    writtenBoolean = null;
                    break;
                }
                writtenBoolean = field.name;
            }
            if (writtenBoolean == null) continue;
            if (setter != null && !setter.equals(call.name)) return;
            setter = call.name;
            stateField = writtenBoolean;
        }
        if (setter != null) {
            ctx.addField("SharedMediaLayout", "selectionMode", stateField);
            ctx.addMethod("SharedMediaLayout", "setSelectionMode", setter);
        }
    }

    private static void resolveActionAndForwardTargets(
            MappingContext ctx, DexScanner scanner, String layoutDesc, String selectedField) {
        DexScanner.MethodInfo actionMethod = null;
        int strMatches = 0;
        for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
            if (!isMediaActionSig(m) || m.codeOff == 0) continue;
            if (m.usesString("onlySelect") && m.usesString("canSelectTopics")) {
                actionMethod = m;
                strMatches++;
            }
        }
        if (strMatches > 1) {
            actionMethod = null;
        }
        if (actionMethod == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (isMediaActionSig(m) && "onActionBarItemClick".equals(m.name)) {
                    actionMethod = m;
                    break;
                }
            }
        }
        if (actionMethod == null) {
            DexScanner.MethodInfo uniqueBig = null;
            int bigCount = 0;
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (!isMediaActionSig(m) || m.codeOff == 0 || m.getInsnsSize() < 500) continue;
                if (readsField(scanner, layoutDesc, m, layoutDesc, selectedField)) {
                    uniqueBig = m;
                    bigCount++;
                }
            }
            if (bigCount == 1) {
                actionMethod = uniqueBig;
            }
        }

        String selectedForForward = null;
        if (actionMethod != null) {
            ctx.addMethod("SharedMediaLayout", "mediaAction", actionMethod.name);
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    layoutDesc, actionMethod.name, actionMethod.paramDescs, layoutDesc)) {
                if (!ARRAY_LIST.equals(ref.returnDesc) || ref.paramDescs.length != 0) continue;
                if ("getThemeDescriptions".equals(ref.name)) continue;
                if (selectedForForward != null && !selectedForForward.equals(ref.name)) {
                    selectedForForward = null;
                    break;
                }
                selectedForForward = ref.name;
            }
            if (selectedForForward != null) {
                ctx.addMethod("SharedMediaLayout", "selectedForForward", selectedForForward);
            }
        } else {
            // R8-outlined ActionBarMenuOnItemClick handler (e.g. TG 13.4/13.5, Nagram, Nicegram, Forkgram, iMe)
            final String[] handlerHolder = new String[2];
            scanner.findClassByPredicate(null, (cls, fs, ms) -> {
                if (cls.equals(layoutDesc)) return false;
                for (DexScanner.MethodInfo m : ms) {
                    if (m.isStatic || !"onClick".equals(m.name) || !"V".equals(m.returnDesc)
                            || m.paramDescs.length != 1 || !VIEW.equals(m.paramDescs[0])
                            || m.codeOff == 0) {
                        continue;
                    }
                    if (!m.usesString("onlySelect") || !m.usesString("canSelectTopics")) continue;
                    if (!readsField(scanner, cls, m, layoutDesc, selectedField)) continue;
                    if (handlerHolder[0] != null) {
                        handlerHolder[0] = null;
                        handlerHolder[1] = null;
                        return true;
                    }
                    handlerHolder[0] = cls;
                    handlerHolder[1] = m.name;
                }
                return false;
            });
            if (handlerHolder[0] != null && handlerHolder[1] != null) {
                ctx.addClass(ClassNames.SHARED_MEDIA_ACTION_HANDLER, handlerHolder[0]);
                ctx.addMethod("SharedMediaLayout$ActionHandler", "onClick", handlerHolder[1]);
            }
        }

        if (selectedForForward == null) {
            resolveForwardDelegate(ctx, scanner, layoutDesc, selectedField, actionMethod);
        }
    }

    private static void resolveForwardDelegate(
            MappingContext ctx,
            DexScanner scanner,
            String layoutDesc,
            String selectedField,
            DexScanner.MethodInfo actionMethod) {
        // Pass 1: method with >= 7 params containing ArrayList and returning Z that reads selectedMedia
        final String[] found = new String[2];
        final boolean[] ambiguous = new boolean[1];
        scanner.findClassByPredicate(null, (cls, fs, ms) -> {
            for (DexScanner.MethodInfo m : ms) {
                if (!isForwardDelegateSig(m) || m.codeOff == 0) continue;
                if (!readsField(scanner, cls, m, layoutDesc, selectedField)) continue;
                if (found[0] != null && (!found[0].equals(cls) || !found[1].equals(m.name))) {
                    ambiguous[0] = true;
                    return true;
                }
                found[0] = cls;
                found[1] = m.name;
            }
            return false;
        });
        if (!ambiguous[0] && found[0] != null && found[1] != null) {
            if (layoutDesc.equals(found[0])) {
                ctx.addMethod("SharedMediaLayout", "forwardDelegate", found[1]);
            } else {
                ctx.addClass(ClassNames.SHARED_MEDIA_FORWARD_DELEGATE, found[0]);
                ctx.addMethod("SharedMediaLayout$ForwardDelegate", "didSelectDialogs", found[1]);
            }
            return;
        }

        // Pass 2: thin DialogsActivityDelegate wrappers constructed with <init>(SML) (no ArrayList arg)
        if (actionMethod == null) return;
        Set<String> thinCandidates = new LinkedHashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layoutDesc, actionMethod.name, actionMethod.paramDescs, null)) {
            if (!"<init>".equals(ref.name) || ref.ownerDesc.equals(layoutDesc)) continue;
            if (ref.paramDescs.length != 1 || !layoutDesc.equals(ref.paramDescs[0])) continue;
            boolean hasArrayListCtor = false;
            for (DexScanner.MethodInfo cm : scanner.getMethods(ref.ownerDesc)) {
                if ("<init>".equals(cm.name) && Arrays.asList(cm.paramDescs).contains(ARRAY_LIST)) {
                    hasArrayListCtor = true;
                    break;
                }
            }
            if (hasArrayListCtor) continue;
            thinCandidates.add(ref.ownerDesc);
        }
        String delegateCls = null;
        String delegateMethod = null;
        for (String cand : thinCandidates) {
            for (DexScanner.MethodInfo m : scanner.getMethods(cand)) {
                if (!isForwardDelegateSig(m)) continue;
                if (delegateCls != null && (!delegateCls.equals(cand) || !delegateMethod.equals(m.name))) {
                    return;
                }
                delegateCls = cand;
                delegateMethod = m.name;
            }
        }
        if (delegateCls != null && delegateMethod != null) {
            ctx.addClass(ClassNames.SHARED_MEDIA_FORWARD_DELEGATE, delegateCls);
            ctx.addMethod("SharedMediaLayout$ForwardDelegate", "didSelectDialogs", delegateMethod);
        }
    }

    private static boolean isMediaActionSig(DexScanner.MethodInfo m) {
        if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 2) return false;
        return ("I".equals(m.paramDescs[0]) && VIEW.equals(m.paramDescs[1]))
                || (VIEW.equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]));
    }

    private static boolean isForwardDelegateSig(DexScanner.MethodInfo m) {
        if (m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length < 7) return false;
        for (String p : m.paramDescs) {
            if (ARRAY_LIST.equals(p)) return true;
        }
        return false;
    }

    private static void resolveRoomAndActions(
            MappingContext ctx,
            DexScanner scanner,
            String layoutDesc,
            String selectedField,
            PageTarget page) {
        String dialog = null;
        String topic = null;
        if (hasInstanceField(scanner, layoutDesc, "dialog_id", "J")
                && hasInstanceField(scanner, layoutDesc, "topicId", "J")) {
            dialog = "dialog_id";
            topic = "topicId";
        } else {
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (m.codeOff == 0 || !m.usesString("dialog_id") || !m.usesString("topic_id")) continue;
                DexScanner.FieldInfo d = scanner.findInstanceFieldReadAfterString(
                        layoutDesc, m.name, m.paramDescs, "dialog_id", layoutDesc, "J", 12);
                DexScanner.FieldInfo t = scanner.findInstanceFieldReadAfterString(
                        layoutDesc, m.name, m.paramDescs, "topic_id", layoutDesc, "J", 12);
                if (d == null || t == null || d.name.equals(t.name)) continue;
                if (dialog != null && (!dialog.equals(d.name) || !topic.equals(t.name))) {
                    dialog = null;
                    topic = null;
                    break;
                }
                dialog = d.name;
                topic = t.name;
            }
        }
        if (dialog != null && topic != null) {
            ctx.addField("SharedMediaLayout", "mediaDialogId", dialog);
            ctx.addField("SharedMediaLayout", "mediaTopicId", topic);
            if (page != null) {
                Set<String> distinct = new HashSet<>();
                for (DexScanner.FieldInfo field : scanner.getReadInstanceFieldsInMethod(
                        layoutDesc, page.pagination,
                        new String[]{page.type, page.recyclerType, page.managerType}, layoutDesc)) {
                    if ("J".equals(field.typeDesc) && !dialog.equals(field.name)
                            && !topic.equals(field.name)) {
                        distinct.add(field.name);
                    }
                }
                if (distinct.size() == 1) {
                    ctx.addField("SharedMediaLayout", "migratedDialogId",
                            distinct.iterator().next());
                }
            }
        }

        String abmiDesc = ctx.resolvedDescOrRaw(ClassNames.ACTION_BAR_MENU_ITEM);
        if (!MappingContext.hasClass(scanner, abmiDesc)) {
            abmiDesc = findMenuFieldType(scanner, layoutDesc);
        }

        String searchItem = MappingContext.hasFieldNamed(scanner, layoutDesc, "searchItem")
                ? "searchItem" : null;
        if (searchItem == null && abmiDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (!m.isStatic && abmiDesc.equals(m.returnDesc) && m.paramDescs.length == 0
                        && "getSearchItem".equals(m.name) && m.codeOff != 0) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            layoutDesc, m.name, m.paramDescs, layoutDesc)) {
                        if (abmiDesc.equals(rf.typeDesc)) {
                            searchItem = rf.name;
                            break;
                        }
                    }
                    if (searchItem != null) break;
                }
            }
        }
        if (searchItem == null && abmiDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "I".equals(m.paramDescs[0]) && m.codeOff != 0 && m.getInsnsSize() <= 40) {
                    Set<String> s = new HashSet<>();
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            layoutDesc, m.name, m.paramDescs, layoutDesc)) {
                        if (abmiDesc.equals(rf.typeDesc)) s.add(rf.name);
                    }
                    if (s.size() == 1) {
                        searchItem = s.iterator().next();
                        break;
                    }
                }
            }
        }
        if (searchItem == null && abmiDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (!"<init>".equals(m.name) || m.codeOff == 0 || !m.usesString("Search")) continue;
                DexScanner.FieldInfo field = scanner.findInstanceFieldWrittenBeforeString(
                        layoutDesc, m.name, m.paramDescs, "Search", layoutDesc, abmiDesc, 65);
                if (field != null) {
                    if (searchItem != null && !searchItem.equals(field.name)) {
                        searchItem = null;
                        break;
                    }
                    searchItem = field.name;
                }
            }
        }
        if (searchItem != null) {
            ctx.addField("SharedMediaLayout", "normalSearchAction", searchItem);
        }

        String forwardItem = MappingContext.hasFieldNamed(scanner, layoutDesc, "forwardItem")
                ? "forwardItem" : null;
        if (forwardItem == null && abmiDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (!"<init>".equals(m.name) || m.codeOff == 0 || !m.containsConstInt(-100)) continue;
                DexScanner.FieldInfo field = scanner.findInstanceFieldWrittenAfterConstInt(
                        layoutDesc, m.name, m.paramDescs, -100, layoutDesc, abmiDesc, 40);
                if (field != null) {
                    if (forwardItem != null && !forwardItem.equals(field.name)) {
                        forwardItem = null;
                        break;
                    }
                    forwardItem = field.name;
                }
            }
        }
        if (forwardItem == null && abmiDesc != null && selectedField != null) {
            String noFwdMethod = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0
                        && m.codeOff != 0 && m.getInsnsSize() >= 40 && m.getInsnsSize() <= 200
                        && readsField(scanner, layoutDesc, m, layoutDesc, selectedField)) {
                    noFwdMethod = m.name;
                    break;
                }
            }
            if (noFwdMethod != null) {
                for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                    if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 0
                            && m.codeOff != 0 && m.getInsnsSize() <= 200) {
                        boolean callsNoFwd = false;
                        for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                                layoutDesc, m.name, m.paramDescs, layoutDesc)) {
                            if (noFwdMethod.equals(mr.name)) {
                                callsNoFwd = true;
                                break;
                            }
                        }
                        if (!callsNoFwd) continue;
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                layoutDesc, m.name, m.paramDescs, layoutDesc)) {
                            if (abmiDesc.equals(rf.typeDesc)) {
                                forwardItem = rf.name;
                                break;
                            }
                        }
                        if (forwardItem != null) break;
                    }
                }
            }
        }
        if (forwardItem != null) {
            ctx.addField("SharedMediaLayout", "forwardAction", forwardItem);
        }

        String profileDesc = ctx.resolvedDescOrRaw(ClassNames.PROFILE_ACTIVITY);
        if (MappingContext.hasClass(scanner, profileDesc)) {
            String owner = singleFieldSuperclassOf(scanner, layoutDesc, profileDesc);
            if (owner != null) {
                ctx.addField("SharedMediaLayout", "mediaOwner", owner);
            }
        }
    }

    private static String findMenuFieldType(DexScanner scanner, String layoutDesc) {
        String found = null;
        Set<String> visited = new HashSet<>();
        for (DexScanner.FieldInfo field : scanner.getFields(layoutDesc)) {
            String type = field.typeDesc;
            if (field.isStatic || !visited.add(type) || !scanner.isSubclassOf(type, FRAME)) {
                continue;
            }
            int count = 0;
            for (DexScanner.FieldInfo candidate : scanner.getFields(layoutDesc)) {
                if (!candidate.isStatic && type.equals(candidate.typeDesc)) count++;
            }
            if (count < 4) continue;
            if (found != null) return null;
            found = type;
        }
        return found;
    }

    private static void resolvePaginationData(MappingContext ctx, DexScanner scanner, String dataDesc) {
        String endOlder = scanner.findSingleField(dataDesc, false, "[Z");
        String endNewer = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(dataDesc)) {
            if (!"<init>".equals(m.name) || m.paramDescs.length != 0 || m.codeOff == 0) continue;
            Set<String> written = namesByType(scanner.getWrittenFieldsInMethod(
                    dataDesc, m.name, m.paramDescs, dataDesc), "Z");
            if (written.size() == 1) {
                endNewer = written.iterator().next();
                break;
            }
        }
        if (endOlder != null) {
            ctx.addField("SharedMediaLayout$SharedMediaData", "olderComplete", endOlder);
        }
        if (endNewer != null) {
            ctx.addField("SharedMediaLayout$SharedMediaData", "newerComplete", endNewer);
        }

        if (hasInstanceField(scanner, dataDesc, "isFrozen", "Z")
                && hasInstanceField(scanner, dataDesc, "startOffset", "I")) {
            ctx.addField("SharedMediaLayout$SharedMediaData", "searching", "isFrozen");
            ctx.addField("SharedMediaLayout$SharedMediaData", "loadedOffset", "startOffset");
            return;
        }

        String toggle = scanner.findSingleMethod(dataDesc, false, "V", "Z");
        if (toggle == null) return;

        String searching = null;
        Set<String> toggled = namesByType(scanner.getWrittenFieldsInMethod(
                dataDesc, toggle, new String[]{"Z"}, dataDesc), "Z");
        if (toggled.size() == 1) {
            searching = toggled.iterator().next();
        }
        if (searching == null) return;

        String offset = null;
        boolean ambiguousOffset = false;
        Set<String> toggleWrittenInts = namesByType(scanner.getWrittenFieldsInMethod(
                dataDesc, toggle, new String[]{"Z"}, dataDesc), "I");
        for (DexScanner.MethodInfo m : scanner.getMethods(dataDesc)) {
            if (m.isStatic || m.paramDescs.length != 0 || !"I".equals(m.returnDesc) || m.codeOff == 0) {
                continue;
            }
            List<DexScanner.FieldInfo> read = scanner.getReadInstanceFieldsInMethod(
                    dataDesc, m.name, m.paramDescs, dataDesc);
            if (!namesByType(read, "Z").contains(searching)) continue;
            Set<String> candidates = namesByType(read, "I");
            candidates.removeAll(toggleWrittenInts);
            if (candidates.size() == 1) {
                String cand = candidates.iterator().next();
                if ("getStartOffset".equals(m.name)) {
                    offset = cand;
                    ambiguousOffset = false;
                    break;
                }
                if (offset != null && !offset.equals(cand)) {
                    ambiguousOffset = true;
                } else {
                    offset = cand;
                }
            }
        }
        if (!ambiguousOffset && offset != null) {
            ctx.addField("SharedMediaLayout$SharedMediaData", "searching", searching);
            ctx.addField("SharedMediaLayout$SharedMediaData", "loadedOffset", offset);
        }
    }

    private static void resolveProfileTargets(
            MappingContext ctx, DexScanner scanner, String layoutDesc, PageTarget page) {
        String profileDesc = ctx.resolvedDescOrRaw(ClassNames.PROFILE_ACTIVITY);
        if (!MappingContext.hasClass(scanner, profileDesc) || page == null) return;

        if (!ctx.fieldMap.containsKey("ProfileActivity#sharedMediaLayout")) {
            String mediaView = singleFieldSubclassOf(scanner, profileDesc, layoutDesc);
            if (mediaView != null) {
                ctx.addField("ProfileActivity", "sharedMediaLayout", mediaView);
            }
        }
        String outer = scanner.findSingleMethod(profileDesc, false, page.recyclerType);
        if (outer != null) {
            ctx.addMethod("ProfileActivity", "outerRecycler", outer);
        }

        String scrollRow = null;
        String rowField = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.codeOff == 0
                    || !Arrays.equals(m.paramDescs, new String[]{"Z"})) {
                continue;
            }
            boolean scrolls = false;
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    profileDesc, m.name, m.paramDescs, page.managerType)) {
                if (page.scroll.equals(call.name) && "V".equals(call.returnDesc)
                        && Arrays.equals(call.paramDescs, new String[]{"I", "I"})) {
                    scrolls = true;
                    break;
                }
            }
            if (!scrolls) continue;
            Set<String> ints = namesByType(scanner.getReadInstanceFieldsInMethod(
                    profileDesc, m.name, m.paramDescs, profileDesc), "I");
            if (ints.size() != 1) continue;
            if (scrollRow != null && !scrollRow.equals(m.name)) {
                scrollRow = null;
                rowField = null;
                break;
            }
            scrollRow = m.name;
            rowField = ints.iterator().next();
        }
        if (scrollRow != null) {
            ctx.addMethod("ProfileActivity", "scrollToMedia", scrollRow);
            if (rowField != null && !ctx.fieldMap.containsKey("ProfileActivity#sharedMediaRow")) {
                ctx.addField("ProfileActivity", "sharedMediaRow", rowField);
            }
        }

        if (!ctx.fieldMap.containsKey("ProfileActivity#userId")) {
            String user = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(profileDesc)) {
                if (m.codeOff == 0 || !m.usesString("user_id")) continue;
                DexScanner.FieldInfo field = scanner.findInstanceFieldWrittenAfterString(
                        profileDesc, m.name, m.paramDescs, "user_id", profileDesc, "J", 20);
                if (field == null) continue;
                if (user != null && !user.equals(field.name)) {
                    user = null;
                    break;
                }
                user = field.name;
            }
            if (user != null) {
                ctx.addField("ProfileActivity", "userId", user);
            }
        }
    }

    private static PageTarget findPage(MappingContext ctx, DexScanner scanner, String layoutDesc) {
        String rvDesc = ctx.resolvedDescOrRaw(ClassNames.RECYCLER_VIEW);
        String profileDesc = ctx.resolvedDescOrRaw(ClassNames.PROFILE_ACTIVITY);
        PageTarget result = null;
        for (DexScanner.FieldInfo field : scanner.getFields(layoutDesc)) {
            if (field.isStatic || !field.typeDesc.startsWith("[L")) continue;
            String pageDesc = field.typeDesc.substring(1);
            if (!scanner.isSubclassOf(pageDesc, FRAME)) continue;
            for (DexScanner.MethodInfo method : scanner.getMethods(layoutDesc)) {
                if (method.isStatic || !"V".equals(method.returnDesc) || method.codeOff == 0
                        || method.paramDescs.length != 3 || !pageDesc.equals(method.paramDescs[0])) {
                    continue;
                }
                String listDesc = method.paramDescs[1];
                String managerDesc = method.paramDescs[2];
                boolean isRecycler = scanner.isSubclassOf(listDesc, RECYCLER)
                        || (rvDesc != null && scanner.isSubclassOf(listDesc, rvDesc));
                if (!isRecycler) continue;

                String listField = resolveSinglePageFieldThroughBridge(
                        scanner, layoutDesc, method.name, method.paramDescs, pageDesc, listDesc);
                if (listField == null && hasInstanceFieldSubclassOf(scanner, pageDesc, "listView", listDesc)) {
                    listField = "listView";
                }
                if (listField == null) continue;

                String managerField = findPageManagerField(
                        scanner, layoutDesc, pageDesc, managerDesc, listField);
                if (managerField == null) continue;

                String getter = scanner.findSingleMethod(layoutDesc, false, pageDesc, "I");
                if (getter == null) continue;

                String scroll = findProfileGridScroll(scanner, profileDesc, managerDesc);
                if (scroll == null) continue;

                String switchTab = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(layoutDesc)) {
                    if (m.isStatic || !"V".equals(m.returnDesc) || m.codeOff == 0
                            || !Arrays.equals(m.paramDescs, new String[]{"I", "Z"})) {
                        continue;
                    }
                    boolean readsPages = namesByType(scanner.getReadInstanceFieldsInMethod(
                            layoutDesc, m.name, m.paramDescs, layoutDesc), field.typeDesc)
                            .contains(field.name);
                    if (!readsPages) continue;
                    boolean assignsTab = !namesByType(scanner.getWrittenFieldsInMethod(
                            layoutDesc, m.name, m.paramDescs, pageDesc), "I").isEmpty();
                    if (!assignsTab) continue;
                    if (switchTab != null && !switchTab.equals(m.name)) {
                        switchTab = null;
                        break;
                    }
                    switchTab = m.name;
                }
                if (result != null) return null;
                result = new PageTarget(pageDesc, listDesc, managerDesc, method.name,
                        getter, switchTab, scroll, listField, managerField);
            }
        }
        return result;
    }

    private static String findPageManagerField(
            DexScanner scanner, String layoutDesc, String pageDesc,
            String managerType, String listField) {
        Set<String> candidates = new HashSet<>();
        for (DexScanner.MethodInfo method : scanner.getMethods(layoutDesc)) {
            if (!"<init>".equals(method.name) || method.codeOff == 0) continue;
            List<DexScanner.FieldInfo> used = scanner.getReadInstanceFieldsInMethod(
                    layoutDesc, method.name, method.paramDescs, pageDesc);
            boolean mainList = false;
            for (DexScanner.FieldInfo field : used) {
                if (listField.equals(field.name)) {
                    mainList = true;
                    break;
                }
            }
            if (!mainList) continue;
            for (DexScanner.FieldInfo field : used) {
                if (scanner.isSubclassOf(field.typeDesc, managerType)) {
                    candidates.add(field.name);
                }
            }
        }
        if (candidates.size() == 1) return candidates.iterator().next();
        if (candidates.isEmpty()) {
            if (hasInstanceFieldSubclassOf(scanner, pageDesc, "layoutManager", managerType)) {
                return "layoutManager";
            }
            Set<String> bridged = new HashSet<>();
            for (DexScanner.MethodInfo method : scanner.getMethods(layoutDesc)) {
                if (!"<init>".equals(method.name) || method.codeOff == 0) continue;
                Set<String> directAndBridged = collectPageFieldsThroughBridge(
                        scanner, layoutDesc, method.name, method.paramDescs, pageDesc, "Ljava/lang/Object;");
                if (!directAndBridged.contains(listField)) continue;
                bridged.addAll(collectPageFieldsThroughBridge(
                        scanner, layoutDesc, method.name, method.paramDescs, pageDesc, managerType));
            }
            if (bridged.size() == 1) return bridged.iterator().next();
        }
        return null;
    }

    private static String resolveSinglePageFieldThroughBridge(
            DexScanner scanner, String ownerDesc, String methodName, String[] paramDescs,
            String pageDesc, String requiredSuperType) {
        Set<String> found = collectPageFieldsThroughBridge(
                scanner, ownerDesc, methodName, paramDescs, pageDesc, requiredSuperType);
        return found.size() == 1 ? found.iterator().next() : null;
    }

    private static Set<String> collectPageFieldsThroughBridge(
            DexScanner scanner, String ownerDesc, String methodName, String[] paramDescs,
            String pageDesc, String requiredSuperType) {
        Set<String> found = new HashSet<>();
        for (DexScanner.FieldInfo pageField : scanner.getReadInstanceFieldsInMethod(
                ownerDesc, methodName, paramDescs, pageDesc)) {
            if (scanner.isSubclassOf(pageField.typeDesc, requiredSuperType)) {
                found.add(pageField.name);
            }
        }
        for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                ownerDesc, methodName, paramDescs, pageDesc)) {
            if (!scanner.isSubclassOf(call.returnDesc, requiredSuperType)) continue;
            boolean validBridgeSig = call.paramDescs.length == 0
                    || (call.paramDescs.length == 1 && pageDesc.equals(call.paramDescs[0]));
            if (!validBridgeSig) continue;
            for (DexScanner.FieldInfo pf : scanner.getReadInstanceFieldsInMethod(
                    pageDesc, call.name, call.paramDescs, pageDesc)) {
                if (scanner.isSubclassOf(pf.typeDesc, requiredSuperType)) {
                    found.add(pf.name);
                }
            }
        }
        return found;
    }

    private static boolean hasInstanceField(
            DexScanner scanner, String ownerDesc, String name, String typeDesc) {
        for (DexScanner.FieldInfo f : scanner.getFields(ownerDesc)) {
            if (!f.isStatic && name.equals(f.name) && typeDesc.equals(f.typeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasInstanceFieldSubclassOf(
            DexScanner scanner, String ownerDesc, String name, String superTypeDesc) {
        for (DexScanner.FieldInfo f : scanner.getFields(ownerDesc)) {
            if (!f.isStatic && name.equals(f.name) && scanner.isSubclassOf(f.typeDesc, superTypeDesc)) {
                return true;
            }
        }
        return false;
    }

    private static String findProfileGridScroll(
            DexScanner scanner, String profileDesc, String managerDesc) {
        if (!MappingContext.hasClass(scanner, profileDesc)) return null;
        String found = null;
        for (DexScanner.MethodInfo method : scanner.getMethods(profileDesc)) {
            if (method.isStatic || !"V".equals(method.returnDesc) || method.codeOff == 0
                    || !Arrays.equals(method.paramDescs, new String[]{"Z"})
                    || namesByType(scanner.getReadInstanceFieldsInMethod(
                            profileDesc, method.name, method.paramDescs, profileDesc), "I").size() != 1) {
                continue;
            }
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    profileDesc, method.name, method.paramDescs, managerDesc)) {
                if (!"V".equals(call.returnDesc)
                        || !Arrays.equals(call.paramDescs, new String[]{"I", "I"})) {
                    continue;
                }
                if (found != null && !found.equals(call.name)) return null;
                found = call.name;
            }
        }
        return found;
    }

    private static void resolveMediaCells(
            MappingContext ctx, DexScanner scanner, String msgObjDesc) {
        String msgArray = "[" + msgObjDesc;
        String imgRecDesc = ctx.resolvedDescOrRaw(ClassNames.IMAGE_RECEIVER);
        boolean checkImgRec = MappingContext.hasClass(scanner, imgRecDesc);

        // SharedPhotoVideoCell (album grid row holding MessageObject[])
        final String[] albumCell = new String[3];
        scanner.findClassByPredicate(null, (cls, fs, ms) -> {
            if (!scanner.isSubclassOf(cls, FRAME)) return false;
            DexScanner.FieldInfo arrField = null;
            for (DexScanner.FieldInfo f : fs) {
                if (f.isStatic) continue;
                if (msgArray.equals(f.typeDesc)) {
                    if (arrField != null) return false;
                    arrField = f;
                } else if (msgObjDesc.equals(f.typeDesc)) {
                    return false;
                }
            }
            if (arrField == null) return false;
            DexScanner.MethodInfo setter = pickCellSetter(
                    scanner, cls, ms, new String[]{"I", "Z", "Z"});
            if (setter == null) return false;
            albumCell[0] = cls;
            albumCell[1] = arrField.name;
            albumCell[2] = setter.name;
            return true;
        });
        if (albumCell[0] != null) {
            ctx.addClass(ClassNames.SHARED_PHOTO_VIDEO_CELL, albumCell[0]);
            ctx.addField("SharedPhotoVideoCell", "messageObjects", albumCell[1]);
            ctx.addMethod("SharedPhotoVideoCell", "setChecked", albumCell[2]);
        }

        // SharedPhotoVideoCell2 (single thumbnail cell with CheckBoxBase, self crossfadeView, and >=2 ImageReceivers)
        final String[] singleCell = new String[3];
        String rawCell2 = DexScanner.javaToDesc(ClassNames.SHARED_PHOTO_VIDEO_CELL2);
        if (MappingContext.hasClass(scanner, rawCell2)) {
            matchSingleMediaCell(scanner, rawCell2, msgObjDesc, singleCell);
        }
        if (singleCell[0] == null) {
            scanner.findClassByPredicate(null, (cls, fs, ms) -> {
                if (!scanner.isSubclassOf(cls, FRAME)) return false;
                boolean hasCheckBox = false;
                boolean hasSelfField = false;
                int imgRecCount = 0;
                DexScanner.FieldInfo moField = null;
                for (DexScanner.FieldInfo f : fs) {
                    if (f.isStatic) continue;
                    if (msgObjDesc.equals(f.typeDesc)) {
                        if (moField != null) return false;
                        moField = f;
                    } else if (msgArray.equals(f.typeDesc)) {
                        return false;
                    } else if (isCheckBoxType(f.typeDesc)) {
                        hasCheckBox = true;
                    } else if (cls.equals(f.typeDesc)) {
                        hasSelfField = true;
                    } else if (checkImgRec && imgRecDesc.equals(f.typeDesc)) {
                        imgRecCount++;
                    }
                }
                if (moField == null || !hasCheckBox) return false;
                if (checkImgRec ? imgRecCount < 2 : !hasSelfField) return false;
                DexScanner.MethodInfo setter = pickCellSetter(
                        scanner, cls, ms, new String[]{"Z", "Z"});
                if (setter == null) return false;
                singleCell[0] = cls;
                singleCell[1] = moField.name;
                singleCell[2] = setter.name;
                return true;
            });
        }
        if (singleCell[0] != null) {
            ctx.addClass(ClassNames.SHARED_PHOTO_VIDEO_CELL2, singleCell[0]);
            ctx.addField("SharedPhotoVideoCell2", "currentMessageObject", singleCell[1]);
            ctx.addMethod("SharedPhotoVideoCell2", "setChecked", singleCell[2]);
        }
    }

    private static void matchSingleMediaCell(
            DexScanner scanner, String cls, String msgObjDesc, String[] out) {
        DexScanner.FieldInfo moField = null;
        for (DexScanner.FieldInfo f : scanner.getFields(cls)) {
            if (f.isStatic) continue;
            if (msgObjDesc.equals(f.typeDesc)) {
                if ("currentMessageObject".equals(f.name)) {
                    moField = f;
                    break;
                }
                if (moField == null) moField = f;
            }
        }
        if (moField == null) return;
        DexScanner.MethodInfo setter = pickCellSetter(
                scanner, cls, scanner.getMethods(cls), new String[]{"Z", "Z"});
        if (setter == null) return;
        out[0] = cls;
        out[1] = moField.name;
        out[2] = setter.name;
    }

    private static DexScanner.MethodInfo pickCellSetter(
            DexScanner scanner, String cls, List<DexScanner.MethodInfo> methods, String[] params) {
        List<DexScanner.MethodInfo> matches = new ArrayList<>();
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc) && Arrays.equals(m.paramDescs, params)) {
                if ("setChecked".equals(m.name)) return m;
                matches.add(m);
            }
        }
        if (matches.size() == 1) return matches.get(0);
        if (matches.size() > 1) {
            // Pass A: method that invokes (I,Z,Z)V or (Z,Z)V on CheckBoxBase/CheckBox2 or writes it.
            DexScanner.MethodInfo strong = null;
            int strongCount = 0;
            for (DexScanner.MethodInfo m : matches) {
                if (m.codeOff == 0) continue;
                boolean invokesCheck = false;
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        cls, m.name, m.paramDescs, null)) {
                    if (!isCheckBoxType(ref.ownerDesc) || !"V".equals(ref.returnDesc)) continue;
                    if (Arrays.equals(ref.paramDescs, new String[]{"I", "Z", "Z"})
                            || Arrays.equals(ref.paramDescs, new String[]{"Z", "Z"})) {
                        invokesCheck = true;
                        break;
                    }
                }
                boolean writesCheck = false;
                if (!invokesCheck) {
                    for (DexScanner.FieldInfo wf : scanner.getWrittenFieldsInMethod(
                            cls, m.name, m.paramDescs, cls)) {
                        if (isCheckBoxType(wf.typeDesc)) {
                            writesCheck = true;
                            break;
                        }
                    }
                }
                if (invokesCheck || writesCheck) {
                    strong = m;
                    strongCount++;
                }
            }
            if (strongCount == 1) return strong;
            if (strongCount > 1) return null;

            // Pass B: fallback to unique method reading a CheckBoxBase/CheckBox2 field.
            DexScanner.MethodInfo found = null;
            for (DexScanner.MethodInfo m : matches) {
                if (m.codeOff == 0) continue;
                boolean readsCheckBox = false;
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        cls, m.name, m.paramDescs, cls)) {
                    if (isCheckBoxType(rf.typeDesc)) {
                        readsCheckBox = true;
                        break;
                    }
                }
                if (!readsCheckBox) continue;
                if (found != null) return null;
                found = m;
            }
            return found;
        }
        return null;
    }

    private static boolean isCheckBoxType(String typeDesc) {
        return typeDesc != null && (typeDesc.endsWith("/CheckBoxBase;")
                || typeDesc.endsWith("/CheckBox2;"));
    }

    private static boolean readsField(
            DexScanner scanner, String ownerDesc, DexScanner.MethodInfo method,
            String targetOwner, String targetFieldName) {
        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                ownerDesc, method.name, method.paramDescs, targetOwner)) {
            if (targetFieldName.equals(rf.name)) return true;
        }
        return false;
    }

    private static String singleFieldByType(List<DexScanner.FieldInfo> fields, String desc) {
        String found = null;
        for (DexScanner.FieldInfo f : fields) {
            if (f.isStatic || !desc.equals(f.typeDesc)) continue;
            if (found != null) return null;
            found = f.name;
        }
        return found;
    }

    private static String[] findMediaListArray(DexScanner scanner, String layoutDesc) {
        String foundField = null;
        String foundComp = null;
        for (DexScanner.FieldInfo f : scanner.getFields(layoutDesc)) {
            if (f.isStatic || !f.typeDesc.startsWith("[L") || !f.typeDesc.endsWith(";")) continue;
            String component = f.typeDesc.substring(1);
            int lists = 0;
            int maps = 0;
            int sparse = 0;
            for (DexScanner.FieldInfo member : scanner.getFields(component)) {
                if (member.isStatic) continue;
                if (ARRAY_LIST.equals(member.typeDesc)) lists++;
                if ("Ljava/util/HashMap;".equals(member.typeDesc)) maps++;
                if (SPARSE_ARRAYS.equals(member.typeDesc)) sparse++;
            }
            if (lists < 2 || maps < 1 || sparse != 1) continue;
            if (foundField != null) return null;
            foundField = f.name;
            foundComp = component;
        }
        return foundField != null ? new String[]{foundField, foundComp} : null;
    }

    private static String singleFieldSuperclassOf(
            DexScanner scanner, String ownerDesc, String descendantDesc) {
        String found = null;
        for (DexScanner.FieldInfo field : scanner.getFields(ownerDesc)) {
            if (field.isStatic || !scanner.isSubclassOf(descendantDesc, field.typeDesc)) continue;
            if (found != null) return null;
            found = field.name;
        }
        return found;
    }

    private static String singleFieldSubclassOf(
            DexScanner scanner, String ownerDesc, String superclassDesc) {
        String found = null;
        for (DexScanner.FieldInfo field : scanner.getFields(ownerDesc)) {
            if (field.isStatic || !scanner.isSubclassOf(field.typeDesc, superclassDesc)) continue;
            if (found != null) return null;
            found = field.name;
        }
        return found;
    }

    private static Set<String> namesByType(List<DexScanner.FieldInfo> fields, String type) {
        Set<String> result = new HashSet<>();
        for (DexScanner.FieldInfo field : fields) {
            if (type.equals(field.typeDesc)) result.add(field.name);
        }
        return result;
    }

    private static final class PageTarget {
        final String type;
        final String recyclerType;
        final String managerType;
        final String pagination;
        final String getter;
        final String switchTab;
        final String scroll;
        final String recyclerField;
        final String managerField;

        PageTarget(
                String type, String recyclerType, String managerType,
                String pagination, String getter, String switchTab, String scroll,
                String recyclerField, String managerField) {
            this.type = type;
            this.recyclerType = recyclerType;
            this.managerType = managerType;
            this.pagination = pagination;
            this.getter = getter;
            this.switchTab = switchTab;
            this.scroll = scroll;
            this.recyclerField = recyclerField;
            this.managerField = managerField;
        }
    }
}
