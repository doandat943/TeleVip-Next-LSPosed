package com.magiii.televipnext.obfuscate.auto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Structural mappings for Nekogram-specific media navigation and pagination. */
final class MediaHostMappingResolver {
    private static final String VIEW = "Landroid/view/View;";
    private static final String FRAME = "Landroid/widget/FrameLayout;";
    private static final String RECYCLER = "Landroidx/recyclerview/widget/RecyclerView;";
    private static final String PROFILE = "Lorg/telegram/ui/ProfileActivity;";

    private MediaHostMappingResolver() {}

    static void resolve(MappingContext ctx, DexScanner scanner,
                        String layoutDesc, String dataDesc) {
        Page page = findPage(scanner, layoutDesc);
        resolveRoomAndActions(ctx, scanner, layoutDesc, page);
        if (page != null) {
            ctx.addMethod("SharedMediaLayout", "mediaPage", page.getter);
            ctx.addMethod("SharedMediaLayout", "checkOlderPage", page.pagination);
            ctx.addMethod("SharedMediaLayout", "switchMediaTab", page.switchTab);
            ctx.addField("MediaPage", "recycler", page.recyclerField);
            ctx.addField("MediaPage", "layoutManager", page.managerField);
            ctx.addMethod("MediaGrid", "scrollToPosition", page.scroll);
        }

        resolvePaginationData(ctx, scanner, dataDesc);
        resolveProfile(ctx, scanner, layoutDesc, page);
    }

    private static void resolveRoomAndActions(MappingContext ctx, DexScanner scanner,
                                              String layout, Page page) {
        String dialog = null, topic = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(layout)) {
            if (!m.usesString("dialog_id") || !m.usesString("topic_id")) continue;
            DexScanner.FieldInfo d = scanner.findInstanceFieldReadAfterString(
                    layout, m.name, m.paramDescs, "dialog_id", layout, "J", 12);
            DexScanner.FieldInfo t = scanner.findInstanceFieldReadAfterString(
                    layout, m.name, m.paramDescs, "topic_id", layout, "J", 12);
            if (d == null || t == null || d.name.equals(t.name)) continue;
            if (dialog != null && (!dialog.equals(d.name) || !topic.equals(t.name))) {
                return;
            }
            dialog = d.name;
            topic = t.name;
        }
        if (dialog != null) {
            ctx.addField("SharedMediaLayout", "mediaDialogId", dialog);
            ctx.addField("SharedMediaLayout", "mediaTopicId", topic);
        }

        String search = null, forward = null;
        String menuType = findMenuFieldType(scanner, layout);
        if (menuType != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(layout)) {
                if (!"<init>".equals(m.name)) continue;
                if (m.usesString("Search")) {
                    DexScanner.FieldInfo field = scanner.findInstanceFieldWrittenBeforeString(
                            layout, m.name, m.paramDescs, "Search", layout, menuType, 65);
                    if (field != null) {
                        if (search != null && !search.equals(field.name)) search = null;
                        else search = field.name;
                    }
                }
                if (m.containsConstInt(-100)) {
                    DexScanner.FieldInfo field = scanner.findInstanceFieldWrittenAfterConstInt(
                            layout, m.name, m.paramDescs, -100, layout, menuType, 40);
                    if (field != null) {
                        if (forward != null && !forward.equals(field.name)) forward = null;
                        else forward = field.name;
                    }
                }
            }
        }
        if (search != null) ctx.addField("SharedMediaLayout", "normalSearchAction", search);
        if (forward != null) ctx.addField("SharedMediaLayout", "forwardAction", forward);

        String profileOwner = singleFieldSuperclassOf(
                scanner, layout, PROFILE);
        if (profileOwner != null) {
            ctx.addField("SharedMediaLayout", "mediaOwner", profileOwner);
        }

        if (dialog != null && topic != null) {
            // The native page loader reads both room and topic IDs plus one
            // other long, used for migrated source dialogs.
            if (page != null) {
                Set<String> distinct = new HashSet<>();
                for (DexScanner.FieldInfo field : scanner.getReadInstanceFieldsInMethod(
                        layout, page.pagination,
                        new String[]{page.type, page.recyclerType, page.managerType}, layout)) {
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
    }

    private static String findMenuFieldType(DexScanner scanner, String layout) {
        String found = null;
        Set<String> visited = new HashSet<>();
        for (DexScanner.FieldInfo field : scanner.getFields(layout)) {
            String type = field.typeDesc;
            if (field.isStatic || !visited.add(type) || !scanner.isSubclassOf(type, FRAME))
                continue;
            int count = 0;
            for (DexScanner.FieldInfo candidate : scanner.getFields(layout)) {
                if (!candidate.isStatic && type.equals(candidate.typeDesc)) count++;
            }
            if (count < 4) continue;
            if (found != null) return null;
            found = type;
        }
        return found;
    }

    private static void resolvePaginationData(MappingContext ctx, DexScanner scanner,
                                              String data) {
        if (data == null || !data.startsWith("L")) return;
        String endOlder = scanner.findSingleField(data, false, "[Z");
        String toggle = scanner.findSingleMethod(data, false, "V", "Z");
        String endNewer = null, searching = null, offset = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(data)) {
            if (!"<init>".equals(m.name) || m.paramDescs.length != 0) continue;
            Set<String> written = namesByType(scanner.getWrittenFieldsInMethod(
                    data, m.name, m.paramDescs, data), "Z");
            if (written.size() == 1) endNewer = written.iterator().next();
        }
        if (toggle != null) {
            Set<String> toggled = namesByType(scanner.getWrittenFieldsInMethod(
                    data, toggle, new String[]{"Z"}, data), "Z");
            if (toggled.size() == 1) searching = toggled.iterator().next();
        }
        if (searching != null && toggle != null) {
            Set<String> toggleWrittenInts = namesByType(scanner.getWrittenFieldsInMethod(
                    data, toggle, new String[]{"Z"}, data), "I");
            for (DexScanner.MethodInfo m : scanner.getMethods(data)) {
                if (m.isStatic || m.paramDescs.length != 0
                        || !"I".equals(m.returnDesc)) continue;
                List<DexScanner.FieldInfo> read = scanner.getReadInstanceFieldsInMethod(
                        data, m.name, m.paramDescs, data);
                if (!namesByType(read, "Z").contains(searching)) continue;
                Set<String> candidates = namesByType(read, "I");
                candidates.removeAll(toggleWrittenInts);
                if (candidates.size() == 1) {
                    if (offset != null && !offset.equals(candidates.iterator().next())) {
                        offset = null;
                        break;
                    }
                    offset = candidates.iterator().next();
                }
            }
        }
        if (endOlder != null && endNewer != null && searching != null && offset != null) {
            ctx.addField("MediaData", "loadedOffset", offset);
            ctx.addField("MediaData", "newerComplete", endNewer);
            ctx.addField("MediaData", "olderComplete", endOlder);
            ctx.addField("MediaData", "searching", searching);
        }
    }

    private static void resolveProfile(MappingContext ctx, DexScanner scanner,
                                       String layout, Page page) {
        if (!MappingContext.hasClass(scanner, PROFILE) || page == null) return;

        String mediaView = singleFieldSubclassOf(scanner, PROFILE, layout);
        String outer = scanner.findSingleMethod(PROFILE, false, page.recyclerType);
        if (mediaView != null) ctx.addField("MediaProfile", "mediaView", mediaView);
        if (outer != null) ctx.addMethod("MediaProfile", "outerRecycler", outer);

        String scrollRow = null, rowField = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(PROFILE)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || !Arrays.equals(m.paramDescs, new String[]{"Z"})) continue;
            boolean scrolls = false;
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    PROFILE, m.name, m.paramDescs, page.managerType)) {
                if (page.scroll.equals(call.name)
                        && "V".equals(call.returnDesc)
                        && Arrays.equals(call.paramDescs, new String[]{"I", "I"})) {
                    scrolls = true;
                }
            }
            if (!scrolls) continue;
            Set<String> ints = namesByType(scanner.getReadInstanceFieldsInMethod(
                    PROFILE, m.name, m.paramDescs, PROFILE), "I");
            if (ints.size() != 1) continue;
            if (scrollRow != null && !scrollRow.equals(m.name)) return;
            scrollRow = m.name;
            rowField = ints.iterator().next();
        }
        if (scrollRow != null) {
            ctx.addMethod("MediaProfile", "scrollToMedia", scrollRow);
            ctx.addField("MediaProfile", "mediaRow", rowField);
        }

        String user = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(PROFILE)) {
            if (!m.usesString("user_id")) continue;
            DexScanner.FieldInfo field = scanner.findInstanceFieldWrittenAfterString(
                    PROFILE, m.name, m.paramDescs, "user_id", PROFILE, "J", 20);
            if (field == null) continue;
            if (user != null && !user.equals(field.name)) return;
            user = field.name;
        }
        if (user != null) ctx.addField("MediaProfile", "userId", user);
    }

    private static Page findPage(DexScanner scanner, String layout) {
        Page result = null;
        for (DexScanner.FieldInfo field : scanner.getFields(layout)) {
            if (field.isStatic || !field.typeDesc.startsWith("[L")) continue;
            String page = field.typeDesc.substring(1);
            if (!scanner.isSubclassOf(page, FRAME)) continue;
            for (DexScanner.MethodInfo method : scanner.getMethods(layout)) {
                if (method.isStatic || !"V".equals(method.returnDesc)
                        || method.paramDescs.length != 3
                        || !page.equals(method.paramDescs[0])) continue;
                String list = method.paramDescs[1];
                String manager = method.paramDescs[2];
                if (!scanner.isSubclassOf(list, RECYCLER)) continue;
                String listField = null;
                for (DexScanner.FieldInfo pageField : scanner.getReadInstanceFieldsInMethod(
                        layout, method.name, method.paramDescs, page)) {
                    if (!scanner.isSubclassOf(pageField.typeDesc, list)) continue;
                    if (listField != null && !listField.equals(pageField.name)) {
                        listField = null;
                        break;
                    }
                    listField = pageField.name;
                }
                if (listField == null) continue;
                String managerField = findPageManagerField(
                        scanner, layout, page, manager, listField);
                if (managerField == null) continue;
                String getter = scanner.findSingleMethod(layout, false, page, "I");
                if (getter == null) continue;
                String scroll = findProfileGridScroll(scanner, manager);
                if (scroll == null) continue;
                String switchTab = null;
                for (DexScanner.MethodInfo m : scanner.getMethods(layout)) {
                    if (m.isStatic || !"V".equals(m.returnDesc)
                            || !Arrays.equals(m.paramDescs, new String[]{"I", "Z"})) continue;
                    boolean readsPages = namesByType(scanner.getReadInstanceFieldsInMethod(
                            layout, m.name, m.paramDescs, layout), field.typeDesc)
                            .contains(field.name);
                    if (!readsPages) continue;
                    boolean assignsTab = !namesByType(scanner.getWrittenFieldsInMethod(
                            layout, m.name, m.paramDescs, page), "I").isEmpty();
                    if (!assignsTab) continue;
                    if (switchTab != null && !switchTab.equals(m.name)) {
                        switchTab = null;
                        break;
                    }
                    switchTab = m.name;
                }
                if (switchTab == null) continue;
                if (result != null) return null;
                result = new Page(page, list, manager, method.name,
                        getter, switchTab, scroll, listField, managerField);
            }
        }
        return result;
    }

    private static String findPageManagerField(DexScanner scanner,
                                               String layout, String page,
                                               String managerType, String listField) {
        Set<String> candidates = new HashSet<>();
        for (DexScanner.MethodInfo method : scanner.getMethods(layout)) {
            if (!"<init>".equals(method.name)) continue;
            List<DexScanner.FieldInfo> used = scanner.getReadInstanceFieldsInMethod(
                    layout, method.name, method.paramDescs, page);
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
        return candidates.size() == 1 ? candidates.iterator().next() : null;
    }

    private static String findProfileGridScroll(DexScanner scanner, String manager) {
        String found = null;
        for (DexScanner.MethodInfo method : scanner.getMethods(PROFILE)) {
            if (method.isStatic || !"V".equals(method.returnDesc)
                    || !Arrays.equals(method.paramDescs, new String[]{"Z"})
                    || namesByType(scanner.getReadInstanceFieldsInMethod(
                            PROFILE, method.name, method.paramDescs, PROFILE), "I").size() != 1) {
                continue;
            }
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    PROFILE, method.name, method.paramDescs, manager)) {
                if (!"V".equals(call.returnDesc)
                        || !Arrays.equals(call.paramDescs, new String[]{"I", "I"})) continue;
                if (found != null && !found.equals(call.name)) return null;
                found = call.name;
            }
        }
        return found;
    }

    private static String singleFieldSuperclassOf(DexScanner scanner,
                                                   String owner, String descendant) {
        String found = null;
        for (DexScanner.FieldInfo field : scanner.getFields(owner)) {
            if (field.isStatic || !scanner.isSubclassOf(descendant, field.typeDesc)) continue;
            if (found != null) return null;
            found = field.name;
        }
        return found;
    }

    private static String singleFieldSubclassOf(DexScanner scanner, String owner,
                                                 String superclass) {
        String found = null;
        for (DexScanner.FieldInfo field : scanner.getFields(owner)) {
            if (field.isStatic || !scanner.isSubclassOf(field.typeDesc, superclass)) continue;
            if (found != null) return null;
            found = field.name;
        }
        return found;
    }

    private static Set<String> namesByType(List<DexScanner.FieldInfo> fields,
                                           String type) {
        Set<String> result = new HashSet<>();
        for (DexScanner.FieldInfo field : fields) {
            if (type.equals(field.typeDesc)) result.add(field.name);
        }
        return result;
    }

    private static final class Page {
        final String type, recyclerType, managerType, pagination, getter, switchTab, scroll;
        final String recyclerField, managerField;

        Page(String type, String recyclerType, String managerType,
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
