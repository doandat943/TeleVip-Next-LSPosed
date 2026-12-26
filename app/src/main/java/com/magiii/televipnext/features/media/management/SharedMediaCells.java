package com.magiii.televipnext.features.media.management;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Resolves thumbnail/album media cell checkbox bindings across clients and keeps
 * recycled cell checkmarks in sync with virtual (>100) selections.
 */
final class SharedMediaCells {

    interface SelectionChecker {
        boolean isVirtuallySelected(View cell, MediaKey key);
    }

    static final class Checkbox {
        final Field bound;
        final Method setter;
        final boolean album;

        Checkbox(Field bound, Method setter, boolean album) {
            this.bound = bound;
            this.setter = setter;
            this.album = album;
        }
    }

    private static final Map<Class<?>, Checkbox> KNOWN =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> UNKNOWN =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Class<?>, Field> THUMBNAILS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> NON_MEDIA =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Method> HOOKED_SETTERS = new HashSet<>();

    private static volatile SharedMediaBinding activeBinding;
    private static volatile SelectionChecker activeChecker;

    private SharedMediaCells() {}

    static synchronized void installCheckHooks(SharedMediaBinding binding, SelectionChecker checker) {
        if (binding == null || checker == null) return;
        activeBinding = binding;
        activeChecker = checker;
    }

    static synchronized void observe(Checkbox access) {
        if (access == null || activeBinding == null || activeChecker == null
                || HOOKED_SETTERS.contains(access.setter)) {
            return;
        }
        try {
            XposedCompat.hookMethod(access.setter, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam p) {
                    if (!MediaManagementFeature.isEnabled()) return;
                    SharedMediaBinding binding = activeBinding;
                    SelectionChecker checker = activeChecker;
                    if (binding == null || checker == null
                            || !(p.thisObject instanceof View) || p.args == null) {
                        return;
                    }
                    int checkedArg = access.album ? 1 : 0;
                    if (p.args.length <= checkedArg || !Boolean.FALSE.equals(p.args[checkedArg])) {
                        return;
                    }
                    try {
                        Object message;
                        if (access.album) {
                            Object raw = access.bound.get(p.thisObject);
                            if (!(raw instanceof Object[]) || !(p.args[0] instanceof Number)) {
                                return;
                            }
                            Object[] items = (Object[]) raw;
                            int index = ((Number) p.args[0]).intValue();
                            if (index < 0 || index >= items.length) return;
                            message = items[index];
                        } else {
                            message = access.bound.get(p.thisObject);
                        }
                        MediaEntry entry = binding.snapshot(message);
                        if (entry != null && checker.isVirtuallySelected((View) p.thisObject, entry.key)) {
                            p.args[checkedArg] = true;
                        }
                    } catch (Throwable error) {
                        Logger.e(error);
                    }
                }
            });
            HOOKED_SETTERS.add(access.setter);
        } catch (Throwable error) {
            Logger.e(error);
        }
    }

    static Checkbox checkbox(Class<?> type, Class<?> messageClass) {
        if (type == null || messageClass == null) return null;
        synchronized (KNOWN) {
            if (KNOWN.containsKey(type)) return KNOWN.get(type);
            if (UNKNOWN.contains(type)) return null;
            Checkbox result = resolveMappedOrFallback(type, messageClass);
            if (result == null) UNKNOWN.add(type);
            else KNOWN.put(type, result);
            return result;
        }
    }

    private static Checkbox resolveMappedOrFallback(Class<?> type, Class<?> messageClass) {
        Class<?> cell2Cls = ClassLoad.getClass(ClassNames.SHARED_PHOTO_VIDEO_CELL2);
        if (cell2Cls != null && cell2Cls == type) {
            Checkbox mapped = resolve(
                    type,
                    messageClass,
                    Obfuscate.getFieldName("SharedPhotoVideoCell2", "currentMessageObject"),
                    Obfuscate.getMethodName("SharedPhotoVideoCell2", "setChecked"));
            if (mapped != null) return mapped;
        }
        Class<?> cellCls = ClassLoad.getClass(ClassNames.SHARED_PHOTO_VIDEO_CELL);
        if (cellCls != null && cellCls == type) {
            Checkbox mapped = resolve(
                    type,
                    messageClass,
                    Obfuscate.getFieldName("SharedPhotoVideoCell", "messageObjects"),
                    Obfuscate.getMethodName("SharedPhotoVideoCell", "setChecked"));
            if (mapped != null) return mapped;
        }
        return resolveByReflection(type, messageClass);
    }

    static Checkbox resolve(
            Class<?> type, Class<?> messageClass, String fieldName, String methodName) {
        if (type == null || messageClass == null || fieldName == null
                || methodName == null || !FrameLayout.class.isAssignableFrom(type)) {
            return null;
        }
        try {
            Field field = type.getDeclaredField(fieldName);
            if (Modifier.isStatic(field.getModifiers())) return null;
            boolean album = field.getType().isArray()
                    && field.getType().getComponentType() == messageClass;
            if (!album && field.getType() != messageClass) return null;
            Method setter = album
                    ? type.getDeclaredMethod(methodName, int.class, boolean.class, boolean.class)
                    : type.getDeclaredMethod(methodName, boolean.class, boolean.class);
            if (Modifier.isStatic(setter.getModifiers()) || setter.getReturnType() != void.class) {
                return null;
            }
            field.setAccessible(true);
            setter.setAccessible(true);
            return new Checkbox(field, setter, album);
        } catch (ReflectiveOperationException | SecurityException ignored) {
            return null;
        }
    }

    private static Checkbox resolveByReflection(Class<?> type, Class<?> messageClass) {
        if (!FrameLayout.class.isAssignableFrom(type)) return null;
        try {
            Field bound = null;
            boolean album = false;
            for (Field f : type.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                boolean isArr = f.getType().isArray()
                        && f.getType().getComponentType() == messageClass;
                boolean isSingle = f.getType() == messageClass;
                if (!isArr && !isSingle) continue;
                if (bound != null) return null;
                bound = f;
                album = isArr;
            }
            if (bound == null) return null;

            Method exact = null;
            Method unique = null;
            int matches = 0;
            for (Method m : type.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                Class<?>[] pt = m.getParameterTypes();
                boolean sigOk = album
                        ? (pt.length == 3 && pt[0] == int.class && pt[1] == boolean.class && pt[2] == boolean.class)
                        : (pt.length == 2 && pt[0] == boolean.class && pt[1] == boolean.class);
                if (!sigOk) continue;
                if ("setChecked".equals(m.getName())) exact = m;
                unique = m;
                matches++;
            }
            Method setter = exact != null ? exact : (matches == 1 ? unique : null);
            if (setter == null) return null;
            bound.setAccessible(true);
            setter.setAccessible(true);
            return new Checkbox(bound, setter, album);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Object boundMessage(View cell, Class<?> messageClass) {
        if (cell == null || messageClass == null) return null;
        Class<?> type = cell.getClass();
        if (!FrameLayout.class.isAssignableFrom(type) || NON_MEDIA.contains(type)) return null;
        try {
            Checkbox cb = checkbox(type, messageClass);
            if (cb != null && !cb.album) {
                Object value = cb.bound.get(cell);
                return messageClass.isInstance(value) ? value : null;
            }
            Field known = THUMBNAILS.get(type);
            if (known != null) {
                Object value = known.get(cell);
                return messageClass.isInstance(value) ? value : null;
            }

            Field candidate = null;
            boolean hasCandidateType = false;
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                if (field.getType() != messageClass && field.getType() != Object.class) continue;
                hasCandidateType = true;
                field.setAccessible(true);
                if (!messageClass.isInstance(field.get(cell))) continue;
                if (candidate != null) return null;
                candidate = field;
            }
            if (candidate == null) {
                if (!hasCandidateType) NON_MEDIA.add(type);
                return null;
            }
            THUMBNAILS.put(type, candidate);
            return candidate.get(cell);
        } catch (ReflectiveOperationException | SecurityException ignored) {
            return null;
        }
    }

    static void refreshVisible(ViewGroup root, SharedMediaBinding binding, Set<MediaKey> selected) {
        if (root != null && binding != null && selected != null && !selected.isEmpty()) {
            walk(root, binding, selected, true, 0, new int[]{0});
        }
    }

    static void clearVisible(ViewGroup root, SharedMediaBinding binding, Set<MediaKey> selected) {
        if (root == null || binding == null || selected == null || selected.isEmpty()) return;
        walk(root, binding, selected, false, 0, new int[]{0});
    }

    static void uncheckVisible(ViewGroup root, SharedMediaBinding binding, MediaKey key) {
        if (root == null || binding == null || key == null) return;
        walk(root, binding, Collections.singleton(key), false, 0, new int[]{0});
    }

    private static void walk(
            View view,
            SharedMediaBinding binding,
            Set<MediaKey> selected,
            boolean checked,
            int depth,
            int[] budget) {
        if (depth > 28 || budget[0]++ > 3500 || view.getVisibility() != View.VISIBLE) return;

        Checkbox access = checkbox(view.getClass(), binding.messageClass);
        if (access != null) {
            observe(access);
            try {
                if (access.album) {
                    Object list = access.bound.get(view);
                    if (list instanceof Object[]) {
                        Object[] messages = (Object[]) list;
                        for (int i = 0; i < messages.length; i++) {
                            MediaEntry message = binding.snapshot(messages[i]);
                            if (message == null || !selected.contains(message.key)) continue;
                            access.setter.invoke(view, i, checked, false);
                        }
                    }
                } else {
                    MediaEntry message = binding.snapshot(access.bound.get(view));
                    if (message != null && selected.contains(message.key)) {
                        access.setter.invoke(view, checked, false);
                    }
                }
            } catch (Throwable ignored) {
                // Recycled cell can momentarily lose its bound message.
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child != null) walk(child, binding, selected, checked, depth + 1, budget);
            }
        }
    }
}
