package com.magiii.televipnext.obfuscate.auto;

import com.magiii.televipnext.Class.ClassNames;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Structural mappings for Nekogram shared-media controls. */
final class MediaLayoutMappingResolver {
    private static final String VIEW = "Landroid/view/View;";
    private static final String SPARSE_ARRAYS = "[Landroid/util/SparseArray;";

    private MediaLayoutMappingResolver() {}

    static void resolve(MappingContext ctx, DexScanner scanner) {
        String layout = ctx.resolvedDescOrRaw(ClassNames.SHARED_MEDIA_LAYOUT);
        String message = ctx.resolvedDescOrRaw(ClassNames.MESSAGE_OBJECT);
        if (!MappingContext.hasClass(scanner, layout)
                || !MappingContext.hasClass(scanner, message)) return;

        String click = scanner.findSingleMethod(layout, false, "V", "I", VIEW, message, "I");
        String longPress = scanner.findSingleMethod(layout, false, "Z", message, VIEW, "I", "Z");
        if (click == null || longPress == null) return;

        String selected = singleField(scanner.getFields(layout), SPARSE_ARRAYS);
        String loaded = findMediaListArray(scanner, layout);
        if (selected == null || loaded == null) return;

        ctx.addField("SharedMediaLayout", "selectedMedia", selected);
        ctx.addField("SharedMediaLayout", "mediaData", loaded);
        ctx.addMethod("SharedMediaLayout", "mediaItemClick", click);
        ctx.addMethod("SharedMediaLayout", "mediaItemLongClick", longPress);

        String counter = findSelectionCounter(scanner, layout, click, longPress, message);
        if (counter != null) ctx.addMethod("SharedMediaLayout", "updateSelectionCounter", counter);

        String forward = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(layout)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 2 || !"I".equals(m.paramDescs[0])
                    || !VIEW.equals(m.paramDescs[1])) continue;
            if (m.usesString("onlySelect") && m.usesString("canSelectTopics")) {
                if (forward != null) { forward = null; break; }
                forward = m.name;
            }
        }
        if (forward != null) {
            ctx.addMethod("SharedMediaLayout", "mediaAction", forward);
            String sourceList = null;
            for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                    layout, forward, new String[]{"I", VIEW}, layout)) {
                if (!"Ljava/util/ArrayList;".equals(ref.returnDesc)
                        || ref.paramDescs.length != 0) continue;
                if (sourceList != null && !sourceList.equals(ref.name)) {
                    sourceList = null;
                    break;
                }
                sourceList = ref.name;
            }
            if (sourceList != null)
                ctx.addMethod("SharedMediaLayout", "selectedForForward", sourceList);
        }

        String tab = findCurrentTab(scanner, layout, click, longPress, message);
        if (tab != null) ctx.addMethod("SharedMediaLayout", "currentMediaTab", tab);

        resolveSelectionMode(ctx, scanner, layout, click, longPress, message);

        String getDialog = findMessageDialogId(ctx, scanner, layout, message);
        if (getDialog != null) ctx.addMethod("MediaManagement", "messageDialogId", getDialog);

        resolveCellCheckSetters(ctx, scanner, message);
        String dataClass = null;
        for (DexScanner.FieldInfo field : scanner.getFields(layout)) {
            if (!field.isStatic && field.name.equals(loaded)) {
                dataClass = field.typeDesc.substring(1);
                break;
            }
        }
        MediaHostMappingResolver.resolve(ctx, scanner, layout, dataClass);
    }

    private static void resolveSelectionMode(MappingContext ctx, DexScanner scanner,
                                             String layout, String click, String longPress,
                                             String message) {
        String[] clickArgs = {"I", VIEW, message, "I"};
        String[] longArgs = {message, VIEW, "I", "Z"};
        Set<String> clicked = new HashSet<>();
        for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                layout, click, clickArgs, layout)) {
            if ("V".equals(call.returnDesc)
                    && Arrays.equals(call.paramDescs, new String[]{"Z"})) {
                clicked.add(call.name);
            }
        }
        String setter = null;
        String stateField = null;
        for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                layout, longPress, longArgs, layout)) {
            if (!clicked.contains(call.name) || !"V".equals(call.returnDesc)
                    || !Arrays.equals(call.paramDescs, new String[]{"Z"})) continue;
            String writtenBoolean = null;
            for (DexScanner.FieldInfo field : scanner.getWrittenFieldsInMethod(
                    layout, call.name, new String[]{"Z"}, layout)) {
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

    private static void resolveCellCheckSetters(
            MappingContext ctx, DexScanner scanner, String message) {
        String array = "[" + message;
        for (String cls : scanner.getClassDescriptors()) {
            if (!scanner.isSubclassOf(cls, "Landroid/widget/FrameLayout;")) continue;

            DexScanner.FieldInfo bound = null;
            boolean album = false;
            for (DexScanner.FieldInfo field : scanner.getFields(cls)) {
                if (field.isStatic || (!message.equals(field.typeDesc)
                        && !array.equals(field.typeDesc))) continue;
                if (bound != null) {
                    bound = null;
                    break;
                }
                bound = field;
                album = array.equals(field.typeDesc);
            }
            if (bound == null) continue;

            String[] expectedParams = album
                    ? new String[]{"I", "Z", "Z"} : new String[]{"Z", "Z"};
            List<DexScanner.MethodInfo> matches = new ArrayList<>();
            for (DexScanner.MethodInfo method : scanner.getMethods(cls)) {
                if (!method.isStatic && "V".equals(method.returnDesc)
                        && Arrays.equals(method.paramDescs, expectedParams)) {
                    matches.add(method);
                }
            }

            DexScanner.MethodInfo setter = null;
            if (matches.size() == 1) {
                setter = matches.get(0);
            } else if (matches.size() > 1) {
                for (DexScanner.MethodInfo method : matches) {
                    boolean checkbox = false;
                    for (DexScanner.FieldInfo ref : scanner.getReadInstanceFieldsInMethod(
                            cls, method.name, method.paramDescs, cls)) {
                        if (ref.typeDesc.endsWith("/CheckBoxBase;")) {
                            checkbox = true;
                            break;
                        }
                    }
                    if (checkbox) {
                        if (setter != null) {
                            setter = null;
                            break;
                        }
                        setter = method;
                    }
                }
            }
            if (setter == null) continue;
            String classKey = "MediaCell:" + cls.substring(1, cls.length() - 1)
                    .replace('/', '.');
            ctx.addField(classKey, "boundMessage", bound.name);
            ctx.addMethod(classKey, "checkedSetter", setter.name);
        }
    }

    private static String findSelectionCounter(DexScanner scanner, String layout,
                                                String click, String longPress,
                                                String message) {
        String[] clickArgs = {"I", VIEW, message, "I"};
        String[] longArgs = {message, VIEW, "I", "Z"};
        Set<String> candidates = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layout, click, clickArgs, layout)) {
            if ("V".equals(ref.returnDesc) && ref.paramDescs.length == 2
                    && "I".equals(ref.paramDescs[0]) && "Z".equals(ref.paramDescs[1])) {
                candidates.add(ref.name);
            }
        }
        Set<String> found = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layout, longPress, longArgs, layout)) {
            if (candidates.contains(ref.name) && "V".equals(ref.returnDesc)
                    && ref.paramDescs.length == 2 && "I".equals(ref.paramDescs[0])
                    && "Z".equals(ref.paramDescs[1])) {
                found.add(ref.name);
            }
        }
        return found.size() == 1 ? found.iterator().next() : null;
    }

    private static String findMessageDialogId(MappingContext ctx, DexScanner scanner,
                                              String layoutDesc, String messageObjDesc) {
        String tlMessageDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);
        String peerField = ctx.fieldMap.get("TLRPC$Message#peer_id");
        if (peerField == null || !MappingContext.hasClass(scanner, tlMessageDesc)) return null;
        Map<String, Integer> layoutCalls = new HashMap<>();
        for (DexScanner.MethodInfo method : scanner.getMethods(layoutDesc)) {
            for (DexScanner.MethodRef call : scanner.getCalledMethodsInMethod(
                    layoutDesc, method.name, method.paramDescs, messageObjDesc)) {
                if (!"J".equals(call.returnDesc) || call.paramDescs.length != 1
                        || !tlMessageDesc.equals(call.paramDescs[0])) continue;
                layoutCalls.merge(call.name, 1, Integer::sum);
            }
        }
        String found = null;
        for (DexScanner.MethodInfo method : scanner.getMethods(messageObjDesc)) {
            if (!method.isStatic || !"J".equals(method.returnDesc)
                    || method.paramDescs.length != 1
                    || !tlMessageDesc.equals(method.paramDescs[0])
                    || !layoutCalls.containsKey(method.name)) continue;
            boolean inspectsPeer = false;
            for (DexScanner.FieldInfo field : scanner.getReadInstanceFieldsInMethod(
                    messageObjDesc, method.name, method.paramDescs, tlMessageDesc)) {
                if (peerField.equals(field.name)) {
                    inspectsPeer = true;
                    break;
                }
            }
            if (!inspectsPeer || method.getInsnsSize() < 20) continue;
            if (found != null && !found.equals(method.name)) return null;
            found = method.name;
        }
        return found;
    }

    private static String singleField(List<DexScanner.FieldInfo> fields, String desc) {
        String found = null;
        for (DexScanner.FieldInfo f : fields) {
            if (f.isStatic || !desc.equals(f.typeDesc)) continue;
            if (found != null) return null;
            found = f.name;
        }
        return found;
    }

    private static String findMediaListArray(DexScanner scanner, String layout) {
        String found = null;
        for (DexScanner.FieldInfo f : scanner.getFields(layout)) {
            if (f.isStatic || !f.typeDesc.startsWith("[L")
                    || !f.typeDesc.endsWith(";")) continue;
            String component = f.typeDesc.substring(1);
            int lists = 0, maps = 0, sparse = 0;
            for (DexScanner.FieldInfo member : scanner.getFields(component)) {
                if (member.isStatic) continue;
                if ("Ljava/util/ArrayList;".equals(member.typeDesc)) lists++;
                if ("Ljava/util/HashMap;".equals(member.typeDesc)) maps++;
                if (SPARSE_ARRAYS.equals(member.typeDesc)) sparse++;
            }
            if (lists < 2 || maps < 1 || sparse != 1) continue;
            if (found != null) return null;
            found = f.name;
        }
        return found;
    }

    private static String findCurrentTab(DexScanner scanner, String layout,
                                         String click, String longPress, String message) {
        String[] clickArgs = {"I", VIEW, message, "I"};
        String[] longArgs = {message, VIEW, "I", "Z"};
        Map<String, Integer> count = new HashMap<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layout, click, clickArgs, layout)) {
            if (!"I".equals(ref.returnDesc) || ref.paramDescs.length != 0) continue;
            count.merge(ref.name, 1, Integer::sum);
        }
        Set<String> pressed = new HashSet<>();
        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                layout, longPress, longArgs, layout)) {
            if ("I".equals(ref.returnDesc) && ref.paramDescs.length == 0)
                pressed.add(ref.name);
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
        return tied ? null : candidate;
    }
}
