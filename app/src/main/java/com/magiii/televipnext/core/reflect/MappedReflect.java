package com.magiii.televipnext.core.reflect;

import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Single R8-safe mapped reflection utility for TeleVip Next Clean Core v2.
 * <p>
 * Resolves obfuscated field and method names through {@link Obfuscate} with an exact raw-name
 * fallback when running on unobfuscated builds or when a specific symbol is not remapped.
 * Replaces all per-hook {@code readMapped*}/{@code writeMapped*} helper duplicates.
 */
public final class MappedReflect {

    private static final int MAX_RUNTIME_MISSES = 128;
    private static final Set<String> RUNTIME_MEMBER_MISSES =
            Collections.synchronizedSet(new LinkedHashSet<>());
    private static final Object MISSING_SENTINEL = new Object();
    private static final String NULL_CLASS_KEY = "";
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> FIELD_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> ZERO_ARG_HIERARCHY_METHOD_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> ZERO_ARG_EXACT_ANY_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> ZERO_ARG_EXACT_STATIC_CACHE =
            new ConcurrentHashMap<>();
    private static final class ParamMethodKey {
        final String classKey;
        final String methodName;
        final int staticMode; // 0 = any, 1 = static, -1 = instance
        final Object[] params;
        final int hash;

        ParamMethodKey(String classKey, String methodName, int staticMode, Object[] params) {
            this.classKey = classKey != null ? classKey : NULL_CLASS_KEY;
            this.methodName = methodName;
            this.staticMode = staticMode;
            this.params = params;
            int h = this.classKey.hashCode();
            h = h * 31 + methodName.hashCode();
            h = h * 31 + staticMode;
            for (Object p : params) {
                h = h * 31 + (p != null ? p.hashCode() : 0);
            }
            this.hash = h;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ParamMethodKey)) return false;
            ParamMethodKey other = (ParamMethodKey) o;
            return staticMode == other.staticMode
                    && classKey.equals(other.classKey)
                    && methodName.equals(other.methodName)
                    && Arrays.equals(params, other.params);
        }
    }

    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> ZERO_ARG_EXACT_INSTANCE_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<ParamMethodKey, Object>> PARAM_HIERARCHY_METHOD_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<ParamMethodKey, Object>> PARAM_EXACT_METHOD_CACHE =
            new ConcurrentHashMap<>();
    private static final Object[] EMPTY_ARGS = new Object[0];
    private static final Class<?>[] EMPTY_CLASSES = new Class<?>[0];
    private static volatile Object cachedMappingRef;

    private MappedReflect() {}

    public static List<String> getRuntimeMissesSnapshot() {
        synchronized (RUNTIME_MEMBER_MISSES) {
            return new ArrayList<>(RUNTIME_MEMBER_MISSES);
        }
    }

    private static void recordRuntimeMiss(String prefix, String classKey, String memberName) {
        if (classKey == null || classKey.isEmpty() || memberName == null || memberName.isEmpty()) return;
        synchronized (RUNTIME_MEMBER_MISSES) {
            if (RUNTIME_MEMBER_MISSES.size() < MAX_RUNTIME_MISSES) {
                RUNTIME_MEMBER_MISSES.add(prefix + classKey + "#" + memberName);
            }
        }
    }

    private static void syncMappingEpoch() {
        Object cur = ObfuscationManager.peekCurrent();
        if (cur != cachedMappingRef) {
            FIELD_CACHE.clear();
            ZERO_ARG_HIERARCHY_METHOD_CACHE.clear();
            ZERO_ARG_EXACT_ANY_CACHE.clear();
            ZERO_ARG_EXACT_STATIC_CACHE.clear();
            ZERO_ARG_EXACT_INSTANCE_CACHE.clear();
            PARAM_HIERARCHY_METHOD_CACHE.clear();
            PARAM_EXACT_METHOD_CACHE.clear();
            cachedMappingRef = cur;
        }
    }

    private static ConcurrentHashMap<String, Object> getOrCreateNestedMap(
            ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> root,
            Class<?> clazz,
            String classKey) {
        ConcurrentHashMap<String, ConcurrentHashMap<String, Object>> byKey = root.get(clazz);
        if (byKey == null) {
            ConcurrentHashMap<String, ConcurrentHashMap<String, Object>> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<String, ConcurrentHashMap<String, Object>> prev = root.putIfAbsent(clazz, created);
            byKey = prev != null ? prev : created;
        }
        String normalizedKey = classKey != null ? classKey : NULL_CLASS_KEY;
        ConcurrentHashMap<String, Object> byMember = byKey.get(normalizedKey);
        if (byMember == null) {
            ConcurrentHashMap<String, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<String, Object> prev = byKey.putIfAbsent(normalizedKey, created);
            byMember = prev != null ? prev : created;
        }
        return byMember;
    }

    /**
     * Resolves a field on {@code clazz} using {@link Obfuscate#getFieldName(String, String)},
     * falling back to {@code rawFieldName} when the mapped name is absent on the runtime class.
     */
    public static Field resolveField(Class<?> clazz, String classKey, String rawFieldName) {
        return resolveFieldInternal(clazz, classKey, rawFieldName, true);
    }

    /**
     * Probes an optional version-dependent field without recording a runtime miss when absent.
     */
    public static Field probeField(Class<?> clazz, String classKey, String rawFieldName) {
        return resolveFieldInternal(clazz, classKey, rawFieldName, false);
    }

    private static Field resolveFieldInternal(
            Class<?> clazz, String classKey, String rawFieldName, boolean recordMiss) {
        if (clazz == null || rawFieldName == null || rawFieldName.isEmpty()) return null;
        syncMappingEpoch();
        ConcurrentHashMap<String, Object> byMember = getOrCreateNestedMap(FIELD_CACHE, clazz, classKey);
        Object hit = byMember.get(rawFieldName);
        if (hit != null) {
            return hit == MISSING_SENTINEL ? null : (Field) hit;
        }

        Field resolved = null;
        String mapped = classKey != null ? Obfuscate.getFieldName(classKey, rawFieldName) : rawFieldName;
        if (mapped != null && !mapped.isEmpty()) {
            resolved = ReflectHelper.findFieldIfExists(clazz, mapped);
        }
        if (resolved == null && !rawFieldName.equals(mapped)) {
            resolved = ReflectHelper.findFieldIfExists(clazz, rawFieldName);
        }
        if (resolved == null && recordMiss && classKey != null) {
            recordRuntimeMiss("F:", classKey, rawFieldName);
        }
        byMember.putIfAbsent(rawFieldName, resolved != null ? resolved : MISSING_SENTINEL);
        return resolved;
    }

    public static boolean hasField(Object target, String classKey, String rawFieldName) {
        return target != null && resolveField(target.getClass(), classKey, rawFieldName) != null;
    }

    public static Object getObject(Object target, String rawFieldName) {
        return getObject(target, null, rawFieldName);
    }

    public static Object getObject(Object target, String classKey, String rawFieldName) {
        if (target == null) return null;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return null;
        try {
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Reads an optional version-dependent field without recording a runtime miss when absent.
     */
    public static Object getObjectOptional(Object target, String classKey, String rawFieldName) {
        if (target == null) return null;
        Field f = probeField(target.getClass(), classKey, rawFieldName);
        if (f == null) return null;
        try {
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Writes an optional version-dependent field without recording a runtime miss when absent.
     */
    public static boolean setObjectOptional(Object target, String classKey, String rawFieldName, Object value) {
        if (target == null) return false;
        Field f = probeField(target.getClass(), classKey, rawFieldName);
        if (f == null) return false;
        try {
            f.set(target, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    public static ArrayList<Object> getList(Object target, String classKey, String rawFieldName) {
        Object val = getObject(target, classKey, rawFieldName);
        return val instanceof ArrayList ? (ArrayList<Object>) val : null;
    }

    public static String getString(Object target, String rawFieldName) {
        return getString(target, null, rawFieldName);
    }

    public static String getString(Object target, String classKey, String rawFieldName) {
        Object val = getObject(target, classKey, rawFieldName);
        return val instanceof String ? (String) val : null;
    }

    public static String getStringOrEmpty(Object target, String classKey, String rawFieldName) {
        String s = getString(target, classKey, rawFieldName);
        return s != null ? s : "";
    }

    public static int getInt(Object target, String classKey, String rawFieldName) {
        return getInt(target, classKey, rawFieldName, 0);
    }

    public static int getInt(Object target, String rawFieldName, int defaultValue) {
        return getInt(target, null, rawFieldName, defaultValue);
    }

    public static int getInt(Object target, String classKey, String rawFieldName, int defaultValue) {
        if (target == null) return defaultValue;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return defaultValue;
        try {
            if (f.getType() == int.class) {
                return f.getInt(target);
            }
            Object val = f.get(target);
            if (val instanceof Number) {
                return ((Number) val).intValue();
            }
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    public static long getLong(Object target, String classKey, String rawFieldName) {
        return getLong(target, classKey, rawFieldName, 0L);
    }

    public static long getLong(Object target, String rawFieldName, long defaultValue) {
        return getLong(target, null, rawFieldName, defaultValue);
    }

    public static long getLong(Object target, String classKey, String rawFieldName, long defaultValue) {
        if (target == null) return defaultValue;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return defaultValue;
        try {
            Class<?> t = f.getType();
            if (t == long.class) {
                return f.getLong(target);
            }
            if (t == int.class) {
                return f.getInt(target);
            }
            Object val = f.get(target);
            if (val instanceof Number) {
                return ((Number) val).longValue();
            }
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    public static boolean getBoolean(Object target, String classKey, String rawFieldName) {
        return getBoolean(target, classKey, rawFieldName, false);
    }

    public static boolean getBoolean(Object target, String rawFieldName, boolean defaultValue) {
        return getBoolean(target, null, rawFieldName, defaultValue);
    }

    public static boolean getBoolean(Object target, String classKey, String rawFieldName, boolean defaultValue) {
        if (target == null) return defaultValue;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return defaultValue;
        try {
            if (f.getType() == boolean.class) {
                return f.getBoolean(target);
            }
            Object val = f.get(target);
            if (val instanceof Boolean) {
                return (Boolean) val;
            }
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    public static boolean setObject(Object target, String classKey, String rawFieldName, Object value) {
        if (target == null) return false;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return false;
        try {
            f.set(target, value);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean setInt(Object target, String classKey, String rawFieldName, int value) {
        if (target == null) return false;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return false;
        try {
            Class<?> t = f.getType();
            if (t == int.class) {
                f.setInt(target, value);
            } else if (t == byte.class) {
                f.setByte(target, (byte) value);
            } else if (t == short.class) {
                f.setShort(target, (short) value);
            } else if (t == char.class) {
                f.setChar(target, (char) value);
            } else if (t == long.class) {
                f.setLong(target, value);
            } else {
                f.set(target, value);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean getStaticBoolean(
            Class<?> clazz, String classKey, String rawFieldName, boolean defaultValue) {
        if (clazz == null) return defaultValue;
        Field f = resolveField(clazz, classKey, rawFieldName);
        if (f == null) return defaultValue;
        try {
            if (f.getType() == boolean.class) {
                return f.getBoolean(null);
            }
            Object val = f.get(null);
            return val instanceof Boolean ? (Boolean) val : defaultValue;
        } catch (Throwable ignored) {
            return defaultValue;
        }
    }

    public static boolean setLong(Object target, String classKey, String rawFieldName, long value) {
        if (target == null) return false;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return false;
        try {
            if (f.getType() == long.class) {
                f.setLong(target, value);
            } else {
                f.set(target, value);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean setBoolean(Object target, String classKey, String rawFieldName, boolean value) {
        if (target == null) return false;
        Field f = resolveField(target.getClass(), classKey, rawFieldName);
        if (f == null) return false;
        try {
            if (f.getType() == boolean.class) {
                f.setBoolean(target, value);
            } else {
                f.set(target, value);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Resolves a mapped method on {@code clazz} with exact-name fallback.
     */
    public static Method resolveMethod(
            Class<?> clazz, String classKey, String rawMethodName, Object... parameterTypes) {
        return resolveExactMethod(clazz, classKey, rawMethodName, null, true, parameterTypes);
    }

    /**
     * Resolves a mapped static method declared on {@code clazz} with raw-name fallback.
     */
    public static Method resolveStaticMethod(
            Class<?> clazz, String classKey, String rawMethodName, Object... parameterTypes) {
        return resolveExactMethod(clazz, classKey, rawMethodName, Boolean.TRUE, true, parameterTypes);
    }

    /**
     * Resolves a mapped instance method declared on {@code clazz} with raw-name fallback.
     */
    public static Method resolveInstanceMethod(
            Class<?> clazz, String classKey, String rawMethodName, Object... parameterTypes) {
        return resolveExactMethod(clazz, classKey, rawMethodName, Boolean.FALSE, true, parameterTypes);
    }

    /**
     * Probes an optional or R8-inlined method without recording a runtime miss.
     */
    public static Method probeMethod(
            Class<?> clazz, String classKey, String rawMethodName, Object... parameterTypes) {
        return resolveExactMethod(clazz, classKey, rawMethodName, null, false, parameterTypes);
    }

    /**
     * Probes an optional or alternate-signature static method without recording a runtime miss.
     */
    public static Method probeStaticMethod(
            Class<?> clazz, String classKey, String rawMethodName, Object... parameterTypes) {
        return resolveExactMethod(clazz, classKey, rawMethodName, Boolean.TRUE, false, parameterTypes);
    }

    /**
     * Probes an optional or alternate-signature instance method without recording a runtime miss.
     */
    public static Method probeInstanceMethod(
            Class<?> clazz, String classKey, String rawMethodName, Object... parameterTypes) {
        return resolveExactMethod(clazz, classKey, rawMethodName, Boolean.FALSE, false, parameterTypes);
    }

    /**
     * Resolves a non-static mapped method across {@code clazz} and its superclasses.
     */
    public static Method resolveMethodInHierarchy(
            Class<?> clazz, String classKey, String rawMethodName, Class<?>... parameterTypes) {
        if (clazz == null || rawMethodName == null || rawMethodName.isEmpty()) return null;
        if (parameterTypes == null || parameterTypes.length == 0) {
            syncMappingEpoch();
            ConcurrentHashMap<String, Object> byMember =
                    getOrCreateNestedMap(ZERO_ARG_HIERARCHY_METHOD_CACHE, clazz, classKey);
            Object hit = byMember.get(rawMethodName);
            if (hit != null) {
                return hit == MISSING_SENTINEL ? null : (Method) hit;
            }
            String mapped = classKey != null ? Obfuscate.getMethodName(classKey, rawMethodName) : rawMethodName;
            Method m = findNonStaticInHierarchy(clazz, mapped);
            if (m == null && !rawMethodName.equals(mapped)) {
                m = findNonStaticInHierarchy(clazz, rawMethodName);
            }
            if (m == null && classKey != null) {
                recordRuntimeMiss("M:", classKey, rawMethodName);
            }
            byMember.putIfAbsent(rawMethodName, m != null ? m : MISSING_SENTINEL);
            return m;
        }
        syncMappingEpoch();
        ConcurrentHashMap<ParamMethodKey, Object> byParam =
                PARAM_HIERARCHY_METHOD_CACHE.get(clazz);
        if (byParam == null) {
            ConcurrentHashMap<ParamMethodKey, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<ParamMethodKey, Object> prev = PARAM_HIERARCHY_METHOD_CACHE.putIfAbsent(clazz, created);
            byParam = prev != null ? prev : created;
        }
        ParamMethodKey lookupKey = new ParamMethodKey(classKey, rawMethodName, -1, parameterTypes);
        Object cached = byParam.get(lookupKey);
        if (cached != null) {
            return cached == MISSING_SENTINEL ? null : (Method) cached;
        }
        String mapped = classKey != null ? Obfuscate.getMethodName(classKey, rawMethodName) : rawMethodName;
        Method m = findNonStaticInHierarchy(clazz, mapped, parameterTypes);
        if (m == null && !rawMethodName.equals(mapped)) {
            m = findNonStaticInHierarchy(clazz, rawMethodName, parameterTypes);
        }
        if (m == null && classKey != null) {
            recordRuntimeMiss("M:", classKey, rawMethodName);
        }
        ParamMethodKey storedKey = new ParamMethodKey(classKey, rawMethodName, -1, parameterTypes.clone());
        byParam.putIfAbsent(storedKey, m != null ? m : MISSING_SENTINEL);
        return m;
    }

    private static Method findNonStaticInHierarchy(Class<?> clazz, String name, Class<?>... parameterTypes) {
        if (name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodInHierarchy(clazz, name, false, parameterTypes);
        return (m != null && !Modifier.isStatic(m.getModifiers())) ? m : null;
    }

    private static Method resolveExactMethod(
            Class<?> clazz,
            String classKey,
            String rawMethodName,
            Boolean requireStatic,
            boolean recordMiss,
            Object... parameterTypes) {
        if (clazz == null || rawMethodName == null || rawMethodName.isEmpty()) return null;
        if (parameterTypes == null || parameterTypes.length == 0) {
            syncMappingEpoch();
            ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, ConcurrentHashMap<String, Object>>> root =
                    requireStatic == null
                            ? ZERO_ARG_EXACT_ANY_CACHE
                            : (requireStatic ? ZERO_ARG_EXACT_STATIC_CACHE : ZERO_ARG_EXACT_INSTANCE_CACHE);
            ConcurrentHashMap<String, Object> byMember = getOrCreateNestedMap(root, clazz, classKey);
            Object hit = byMember.get(rawMethodName);
            if (hit != null) {
                return hit == MISSING_SENTINEL ? null : (Method) hit;
            }
            String mapped = classKey != null ? Obfuscate.getMethodName(classKey, rawMethodName) : rawMethodName;
            Method m = findExactWithModifier(clazz, mapped, requireStatic);
            if (m == null && !rawMethodName.equals(mapped)) {
                m = findExactWithModifier(clazz, rawMethodName, requireStatic);
            }
            if (m == null && recordMiss && classKey != null) {
                recordRuntimeMiss("M:", classKey, rawMethodName);
            }
            byMember.putIfAbsent(rawMethodName, m != null ? m : MISSING_SENTINEL);
            return m;
        }
        syncMappingEpoch();
        int staticMode = requireStatic == null ? 0 : (requireStatic ? 1 : -1);
        ConcurrentHashMap<ParamMethodKey, Object> byParam = PARAM_EXACT_METHOD_CACHE.get(clazz);
        if (byParam == null) {
            ConcurrentHashMap<ParamMethodKey, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<ParamMethodKey, Object> prev = PARAM_EXACT_METHOD_CACHE.putIfAbsent(clazz, created);
            byParam = prev != null ? prev : created;
        }
        ParamMethodKey lookupKey = new ParamMethodKey(classKey, rawMethodName, staticMode, parameterTypes);
        Object cached = byParam.get(lookupKey);
        if (cached != null) {
            return cached == MISSING_SENTINEL ? null : (Method) cached;
        }
        String mapped = classKey != null ? Obfuscate.getMethodName(classKey, rawMethodName) : rawMethodName;
        Method m = findExactWithModifier(clazz, mapped, requireStatic, parameterTypes);
        if (m == null && !rawMethodName.equals(mapped)) {
            m = findExactWithModifier(clazz, rawMethodName, requireStatic, parameterTypes);
        }
        if (m == null && recordMiss && classKey != null) {
            recordRuntimeMiss("M:", classKey, rawMethodName);
        }
        ParamMethodKey storedKey = new ParamMethodKey(classKey, rawMethodName, staticMode, parameterTypes.clone());
        byParam.putIfAbsent(storedKey, m != null ? m : MISSING_SENTINEL);
        return m;
    }

    private static Method findExactWithModifier(
            Class<?> clazz, String name, Boolean requireStatic, Object... parameterTypes) {
        if (name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodExactIfExists(clazz, name, parameterTypes);
        if (m != null && requireStatic != null && Modifier.isStatic(m.getModifiers()) != requireStatic) {
            return null;
        }
        return m;
    }

    /**
     * Invokes a mapped instance method with exact-name fallback, returning {@code null} on failure.
     */
    public static Object invoke(Object target, String classKey, String rawMethodName, Object... args) {
        if (target == null || rawMethodName == null || rawMethodName.isEmpty()) return null;
        Object[] safeArgs = args != null ? args : EMPTY_ARGS;
        Class<?>[] argTypes;
        if (safeArgs.length == 0) {
            argTypes = EMPTY_CLASSES;
        } else {
            argTypes = new Class<?>[safeArgs.length];
            for (int i = 0; i < safeArgs.length; i++) {
                argTypes[i] = safeArgs[i] != null ? safeArgs[i].getClass() : null;
            }
        }
        Class<?> cls = target.getClass();
        String mapped = classKey != null ? Obfuscate.getMethodName(classKey, rawMethodName) : rawMethodName;
        Method m = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findMethodBestMatchIfExists(cls, mapped, argTypes, false)
                : null;
        if (m == null && !rawMethodName.equals(mapped)) {
            m = ReflectHelper.findMethodBestMatchIfExists(cls, rawMethodName, argTypes, false);
        }
        if (m == null) return null;
        try {
            return m.invoke(target, safeArgs);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
