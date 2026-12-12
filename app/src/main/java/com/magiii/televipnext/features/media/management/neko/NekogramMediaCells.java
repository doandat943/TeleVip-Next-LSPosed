package com.magiii.televipnext.features.media.management.neko;

import android.view.View;
import android.widget.FrameLayout;

import com.magiii.televipnext.obfuscate.Obfuscate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

final class NekogramMediaCells {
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

    private NekogramMediaCells() {}

    static Checkbox checkbox(Class<?> type, Class<?> messageClass) {
        if (type == null || messageClass == null) return null;
        synchronized (KNOWN) {
            if (KNOWN.containsKey(type)) return KNOWN.get(type);
            if (UNKNOWN.contains(type)) return null;
            String key = "MediaCell:" + type.getName();
            Checkbox result = resolve(type, messageClass,
                    Obfuscate.getFieldName(key, "boundMessage"),
                    Obfuscate.getMethodName(key, "checkedSetter"));
            if (result == null) UNKNOWN.add(type);
            else KNOWN.put(type, result);
            return result;
        }
    }

    static Checkbox resolve(Class<?> type, Class<?> messageClass,
                            String fieldName, String methodName) {
        if (type == null || messageClass == null || fieldName == null
                || methodName == null || !FrameLayout.class.isAssignableFrom(type)) return null;
        try {
            Field field = type.getDeclaredField(fieldName);
            if (Modifier.isStatic(field.getModifiers())) return null;
            boolean album = field.getType().isArray()
                    && field.getType().getComponentType() == messageClass;
            if (!album && field.getType() != messageClass) return null;
            Method setter = album
                    ? type.getDeclaredMethod(methodName, int.class, boolean.class, boolean.class)
                    : type.getDeclaredMethod(methodName, boolean.class, boolean.class);
            if (Modifier.isStatic(setter.getModifiers())
                    || setter.getReturnType() != void.class) return null;
            field.setAccessible(true);
            setter.setAccessible(true);
            return new Checkbox(field, setter, album);
        } catch (ReflectiveOperationException | SecurityException ignored) {
            return null;
        }
    }

    static Object boundMessage(View cell, Class<?> messageClass) {
        if (cell == null || messageClass == null) return null;
        Class<?> type = cell.getClass();
        if (!FrameLayout.class.isAssignableFrom(type) || NON_MEDIA.contains(type)) return null;
        try {
            Checkbox checkbox = checkbox(type, messageClass);
            if (checkbox != null && !checkbox.album) {
                Object value = checkbox.bound.get(cell);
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
}
