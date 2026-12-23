package com.magiii.televipnext.xposed;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure Java reflection helper with cached field, method, and constructor lookups.
 */
public final class ReflectHelper {

    private static final Object[] EMPTY_ARGS = new Object[0];
    private static final Class<?>[] EMPTY_CLASSES = new Class<?>[0];
    private static final Method[] EMPTY_METHODS = new Method[0];
    private static final Object MISSING_SENTINEL = new Object();
    private static volatile ClassLoader primaryClassLoader;
    private static volatile ConcurrentHashMap<String, Object> primaryClassCache = new ConcurrentHashMap<>();
    private static final Map<ClassLoader, ConcurrentHashMap<String, Object>> SECONDARY_CLASS_CACHES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> FIELD_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> ZERO_ARG_METHOD_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> ZERO_ARG_HIERARCHY_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> ZERO_ARG_BEST_INSTANCE_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> ZERO_ARG_BEST_STATIC_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<MethodKey, Object>> HIERARCHY_METHOD_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Optional<Method>> METHOD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Optional<Constructor<?>>> CTOR_CACHE = new ConcurrentHashMap<>();

    private static final class MethodKey {
        final String name;
        final boolean onlyStatic;
        final Class<?>[] params;
        final int hash;

        MethodKey(String name, boolean onlyStatic, Class<?>[] params) {
            this.name = name;
            this.onlyStatic = onlyStatic;
            this.params = params;
            int h = name.hashCode() * 31 + (onlyStatic ? 1 : 0);
            for (int i = 0; i < params.length; i++) {
                h = h * 31 + (params[i] != null ? params[i].hashCode() : 0);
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
            if (!(o instanceof MethodKey)) return false;
            MethodKey other = (MethodKey) o;
            return onlyStatic == other.onlyStatic
                    && name.equals(other.name)
                    && Arrays.equals(params, other.params);
        }
    }
    private static final Object UNSAFE_LOCK = new Object();
    private static volatile boolean unsafeInitAttempted = false;
    private static volatile Object unsafeInstance = null;
    private static volatile Method unsafeAllocateInstance = null;

    private static final Map<Class<?>, Class<?>> PRIMITIVE_TO_WRAPPER = new HashMap<>();
    private static final Map<Class<?>, Class<?>> WRAPPER_TO_PRIMITIVE = new HashMap<>();

    static {
        PRIMITIVE_TO_WRAPPER.put(boolean.class, Boolean.class);
        PRIMITIVE_TO_WRAPPER.put(byte.class, Byte.class);
        PRIMITIVE_TO_WRAPPER.put(short.class, Short.class);
        PRIMITIVE_TO_WRAPPER.put(char.class, Character.class);
        PRIMITIVE_TO_WRAPPER.put(int.class, Integer.class);
        PRIMITIVE_TO_WRAPPER.put(long.class, Long.class);
        PRIMITIVE_TO_WRAPPER.put(float.class, Float.class);
        PRIMITIVE_TO_WRAPPER.put(double.class, Double.class);
        for (Map.Entry<Class<?>, Class<?>> e : PRIMITIVE_TO_WRAPPER.entrySet()) {
            WRAPPER_TO_PRIMITIVE.put(e.getValue(), e.getKey());
        }
    }

    private ReflectHelper() {}

    public static void clearClassCache() {
        primaryClassCache.clear();
        synchronized (SECONDARY_CLASS_CACHES) {
            primaryClassLoader = null;
            SECONDARY_CLASS_CACHES.clear();
        }
    }

    public static Class<?> findClassIfExists(String className, ClassLoader classLoader) {
        if (className == null) return null;
        ClassLoader cl = classLoader != null ? classLoader : ReflectHelper.class.getClassLoader();
        ConcurrentHashMap<String, Object> perLoader = getOrCreateClassCache(cl);
        Object cached = perLoader.get(className);
        if (cached != null) {
            return cached == MISSING_SENTINEL ? null : (Class<?>) cached;
        }
        Class<?> resolved = null;
        try {
            resolved = Class.forName(className, false, cl);
        } catch (Throwable ignored) {}
        perLoader.putIfAbsent(className, resolved != null ? resolved : MISSING_SENTINEL);
        return resolved;
    }

    private static ConcurrentHashMap<String, Object> getOrCreateClassCache(ClassLoader cl) {
        if (cl == primaryClassLoader) {
            return primaryClassCache;
        }
        if (primaryClassLoader == null) {
            synchronized (SECONDARY_CLASS_CACHES) {
                if (primaryClassLoader == null) {
                    primaryClassLoader = cl;
                    return primaryClassCache;
                }
                if (cl == primaryClassLoader) {
                    return primaryClassCache;
                }
            }
        }
        synchronized (SECONDARY_CLASS_CACHES) {
            ConcurrentHashMap<String, Object> map = SECONDARY_CLASS_CACHES.get(cl);
            if (map == null) {
                map = new ConcurrentHashMap<>();
                SECONDARY_CLASS_CACHES.put(cl, map);
            }
            return map;
        }
    }

    public static Field findFieldIfExists(Class<?> clazz, String fieldName) {
        if (clazz == null || fieldName == null) return null;
        ConcurrentHashMap<String, Object> perClass = getOrCreatePerClassMap(FIELD_CACHE, clazz);
        Object cached = perClass.get(fieldName);
        if (cached != null) {
            return cached == MISSING_SENTINEL ? null : (Field) cached;
        }

        Class<?> cur = clazz;
        Field found = null;
        while (cur != null) {
            try {
                found = cur.getDeclaredField(fieldName);
                found.setAccessible(true);
                break;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        perClass.putIfAbsent(fieldName, found != null ? found : MISSING_SENTINEL);
        return found;
    }

    private static <K> ConcurrentHashMap<K, Object> getOrCreatePerClassMap(
            ConcurrentHashMap<Class<?>, ConcurrentHashMap<K, Object>> root, Class<?> clazz) {
        ConcurrentHashMap<K, Object> perClass = root.get(clazz);
        if (perClass == null) {
            ConcurrentHashMap<K, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<K, Object> prev = root.putIfAbsent(clazz, created);
            perClass = prev != null ? prev : created;
        }
        return perClass;
    }

    private static Field findField(Class<?> clazz, String fieldName) {
        Field f = findFieldIfExists(clazz, fieldName);
        if (f == null) {
            throw new NoSuchFieldError(clazz.getName() + "#" + fieldName);
        }
        return f;
    }

    /**
     * Safely enumerates declared methods of {@code clazz}, returning an empty array when ART throws
     * {@link LinkageError} (for example {@link NoClassDefFoundError} on Android 11/13 for unrelated
     * API 31+/34+ method signatures on {@code LaunchActivity}, {@code VoIPService}, or {@code PhotoViewer}).
     */
    public static Method[] getDeclaredMethodsSafe(Class<?> clazz) {
        if (clazz == null) return EMPTY_METHODS;
        try {
            return clazz.getDeclaredMethods();
        } catch (LinkageError ignored) {
            return EMPTY_METHODS;
        }
    }

    public static Method findMethodInHierarchy(Class<?> clazz, String methodName, Class<?>... parameterTypes) {
        return findMethodInHierarchy(clazz, methodName, false, parameterTypes);
    }

    public static Method findMethodInHierarchy(
            Class<?> clazz, String methodName, boolean onlyStatic, Class<?>... parameterTypes) {
        if (clazz == null || methodName == null) return null;
        Class<?>[] safeParams = (parameterTypes == null || parameterTypes.length == 0)
                ? EMPTY_CLASSES
                : parameterTypes;

        if (!onlyStatic && safeParams.length == 0) {
            ConcurrentHashMap<String, Object> perClass = getOrCreatePerClassMap(ZERO_ARG_HIERARCHY_CACHE, clazz);
            Object cached = perClass.get(methodName);
            if (cached != null) {
                return cached == MISSING_SENTINEL ? null : (Method) cached;
            }
            Method found = searchMethodInHierarchy(clazz, methodName, false, EMPTY_CLASSES);
            perClass.putIfAbsent(methodName, found != null ? found : MISSING_SENTINEL);
            return found;
        }

        ConcurrentHashMap<MethodKey, Object> perClass = getOrCreatePerClassMap(HIERARCHY_METHOD_CACHE, clazz);
        MethodKey lookupKey = new MethodKey(methodName, onlyStatic, safeParams);
        Object cached = perClass.get(lookupKey);
        if (cached != null) {
            return cached == MISSING_SENTINEL ? null : (Method) cached;
        }
        Method found = searchMethodInHierarchy(clazz, methodName, onlyStatic, safeParams);
        MethodKey storedKey = safeParams.length == 0
                ? lookupKey
                : new MethodKey(methodName, onlyStatic, safeParams.clone());
        perClass.putIfAbsent(storedKey, found != null ? found : MISSING_SENTINEL);
        return found;
    }

    private static Method searchMethodInHierarchy(
            Class<?> clazz, String methodName, boolean onlyStatic, Class<?>[] parameterTypes) {
        for (Class<?> cur = clazz; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                Method m = cur.getDeclaredMethod(methodName, parameterTypes);
                if (onlyStatic && !Modifier.isStatic(m.getModifiers())) continue;
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    public static Method findMethodExactIfExists(Class<?> clazz, String methodName, Object... parameterTypes) {
        if (clazz == null || methodName == null) return null;
        if (parameterTypes == null || parameterTypes.length == 0) {
            ConcurrentHashMap<String, Object> perClass = getOrCreatePerClassMap(ZERO_ARG_METHOD_CACHE, clazz);
            Object cached = perClass.get(methodName);
            if (cached != null) {
                return cached == MISSING_SENTINEL ? null : (Method) cached;
            }
            Method found = null;
            try {
                found = clazz.getDeclaredMethod(methodName);
                found.setAccessible(true);
            } catch (NoSuchMethodException ignored) {
            }
            perClass.putIfAbsent(methodName, found != null ? found : MISSING_SENTINEL);
            return found;
        }

        Class<?>[] paramClasses = resolveParameterClasses(clazz.getClassLoader(), parameterTypes);
        if (paramClasses == null) return null;

        String key = buildSignatureKey(clazz, methodName, paramClasses);
        Optional<Method> cached = METHOD_CACHE.get(key);
        if (cached != null) return cached.orElse(null);

        Method found = null;
        try {
            found = clazz.getDeclaredMethod(methodName, paramClasses);
            found.setAccessible(true);
        } catch (NoSuchMethodException ignored) {
        }
        METHOD_CACHE.putIfAbsent(key, Optional.ofNullable(found));
        return found;
    }

    private static Class<?>[] resolveParameterClasses(ClassLoader loader, Object[] parameterTypes) {
        if (parameterTypes == null || parameterTypes.length == 0) {
            return EMPTY_CLASSES;
        }
        Class<?>[] out = new Class<?>[parameterTypes.length];
        for (int i = 0; i < parameterTypes.length; i++) {
            Object p = parameterTypes[i];
            if (p instanceof Class<?>) {
                out[i] = (Class<?>) p;
            } else if (p instanceof String) {
                Class<?> resolved = resolvePrimitiveType((String) p);
                if (resolved == null) {
                    resolved = findClassIfExists((String) p, loader);
                }
                if (resolved == null) return null;
                out[i] = resolved;
            } else {
                return null;
            }
        }
        return out;
    }

    private static Class<?> resolvePrimitiveType(String name) {
        if ("void".equals(name)) return void.class;
        for (Class<?> primitive : PRIMITIVE_TO_WRAPPER.keySet()) {
            if (primitive.getName().equals(name)) {
                return primitive;
            }
        }
        return null;
    }

    public static Object getObjectField(Object obj, String fieldName) {
        try {
            return findField(obj.getClass(), fieldName).get(obj);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static void setObjectField(Object obj, String fieldName, Object value) {
        try {
            findField(obj.getClass(), fieldName).set(obj, value);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static int getIntField(Object obj, String fieldName) {
        try {
            return findField(obj.getClass(), fieldName).getInt(obj);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static void setIntField(Object obj, String fieldName, int value) {
        try {
            findField(obj.getClass(), fieldName).setInt(obj, value);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static long getLongField(Object obj, String fieldName) {
        try {
            return findField(obj.getClass(), fieldName).getLong(obj);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static void setLongField(Object obj, String fieldName, long value) {
        try {
            findField(obj.getClass(), fieldName).setLong(obj, value);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static boolean getBooleanField(Object obj, String fieldName) {
        try {
            return findField(obj.getClass(), fieldName).getBoolean(obj);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static void setBooleanField(Object obj, String fieldName, boolean value) {
        try {
            findField(obj.getClass(), fieldName).setBoolean(obj, value);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static Object getStaticObjectField(Class<?> clazz, String fieldName) {
        try {
            return findField(clazz, fieldName).get(null);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static int getStaticIntField(Class<?> clazz, String fieldName) {
        try {
            return findField(clazz, fieldName).getInt(null);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static boolean getStaticBooleanField(Class<?> clazz, String fieldName) {
        try {
            return findField(clazz, fieldName).getBoolean(null);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    public static Object callMethod(Object obj, String methodName, Object... args) {
        Object[] safeArgs = args != null ? args : EMPTY_ARGS;
        Class<?>[] argTypes = getParameterTypes(safeArgs);
        Method m = findMethodBestMatch(obj.getClass(), methodName, argTypes, false);
        try {
            return m.invoke(obj, safeArgs);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        } catch (InvocationTargetException e) {
            throw wrapInvocationException(e);
        }
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) {
        Object[] safeArgs = args != null ? args : EMPTY_ARGS;
        Class<?>[] argTypes = getParameterTypes(safeArgs);
        Method m = findMethodBestMatch(clazz, methodName, argTypes, true);
        try {
            return m.invoke(null, safeArgs);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        } catch (InvocationTargetException e) {
            throw wrapInvocationException(e);
        }
    }

    public static Object newInstance(Class<?> clazz, Object... args) {
        Object[] safeArgs = args != null ? args : EMPTY_ARGS;
        Class<?>[] argTypes = getParameterTypes(safeArgs);
        Constructor<?> ctor = findConstructorBestMatch(clazz, argTypes);
        try {
            return ctor.newInstance(safeArgs);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        } catch (InstantiationException e) {
            throw new InstantiationError(e.getMessage());
        } catch (InvocationTargetException e) {
            throw wrapInvocationException(e);
        }
    }

    public static Constructor<?> findConstructorBestMatchIfExists(Class<?> clazz, Object... args) {
        if (clazz == null) return null;
        try {
            Object[] safeArgs = args != null ? args : EMPTY_ARGS;
            return findConstructorBestMatch(clazz, getParameterTypes(safeArgs));
        } catch (NoSuchMethodError ignored) {
            return null;
        }
    }

    /**
     * Allocates an instance of {@code cls} even when R8 has stripped its no-arg constructor:
     * tries the declared no-arg constructor, then superclass no-arg constructors via
     * {@link XposedCompat#newInstanceSpecial}, and finally {@code sun.misc.Unsafe.allocateInstance}.
     */
    public static Object allocateInstance(Class<?> cls) {
        if (cls == null) return null;
        try {
            Constructor<?> c = cls.getDeclaredConstructor();
            c.setAccessible(true);
            return c.newInstance();
        } catch (Throwable ignored) {}
        for (Class<?> sup = cls.getSuperclass(); sup != null; sup = sup.getSuperclass()) {
            try {
                Constructor<?> superCtor = sup.getDeclaredConstructor();
                superCtor.setAccessible(true);
                Object inst = XposedCompat.newInstanceSpecial(superCtor, cls);
                if (inst != null) return inst;
            } catch (Throwable ignored) {}
        }
        return allocateViaUnsafe(cls);
    }

    private static Object allocateViaUnsafe(Class<?> cls) {
        if (!unsafeInitAttempted) {
            synchronized (UNSAFE_LOCK) {
                if (!unsafeInitAttempted) {
                    try {
                        Class<?> unsafeCls = Class.forName("sun.misc.Unsafe");
                        Field f = unsafeCls.getDeclaredField("theUnsafe");
                        f.setAccessible(true);
                        Object inst = f.get(null);
                        Method alloc = unsafeCls.getMethod("allocateInstance", Class.class);
                        unsafeInstance = inst;
                        unsafeAllocateInstance = alloc;
                    } catch (Throwable ignored) {
                        unsafeInstance = null;
                        unsafeAllocateInstance = null;
                    } finally {
                        unsafeInitAttempted = true;
                    }
                }
            }
        }
        Object inst = unsafeInstance;
        Method alloc = unsafeAllocateInstance;
        if (inst == null || alloc == null) return null;
        try {
            return alloc.invoke(inst, cls);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Class<?>[] getParameterTypes(Object[] args) {
        if (args.length == 0) return EMPTY_CLASSES;
        Class<?>[] types = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            types[i] = args[i] != null ? args[i].getClass() : null;
        }
        return types;
    }

    public static Method findMethodBestMatchIfExists(
            Class<?> clazz, String methodName, Class<?>[] argTypes, boolean onlyStatic) {
        if (clazz == null || methodName == null) return null;
        Class<?>[] safeTypes = argTypes != null ? argTypes : EMPTY_CLASSES;
        if (safeTypes.length == 0) {
            ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> root =
                    onlyStatic ? ZERO_ARG_BEST_STATIC_CACHE : ZERO_ARG_BEST_INSTANCE_CACHE;
            ConcurrentHashMap<String, Object> perClass = getOrCreatePerClassMap(root, clazz);
            Object hit = perClass.get(methodName);
            if (hit != null) {
                return hit == MISSING_SENTINEL ? null : (Method) hit;
            }
            Method found = searchMethodBestMatch(clazz, methodName, EMPTY_CLASSES, onlyStatic);
            if (found != null) {
                found.setAccessible(true);
                perClass.putIfAbsent(methodName, found);
                return found;
            }
            perClass.putIfAbsent(methodName, MISSING_SENTINEL);
            return null;
        }

        String key = buildSignatureKey(clazz, methodName + (onlyStatic ? "$S" : "$I"), safeTypes);
        Optional<Method> cached = METHOD_CACHE.get(key);
        if (cached != null) {
            return cached.orElse(null);
        }

        Method bestMatch = searchMethodBestMatch(clazz, methodName, safeTypes, onlyStatic);
        if (bestMatch != null) {
            bestMatch.setAccessible(true);
            METHOD_CACHE.putIfAbsent(key, Optional.of(bestMatch));
            return bestMatch;
        }
        METHOD_CACHE.putIfAbsent(key, Optional.empty());
        return null;
    }

    private static Method findMethodBestMatch(Class<?> clazz, String methodName, Class<?>[] argTypes, boolean onlyStatic) {
        Method found = findMethodBestMatchIfExists(clazz, methodName, argTypes, onlyStatic);
        if (found != null) return found;
        throw new NoSuchMethodError(clazz.getName() + "#" + methodName);
    }

    private static Method searchMethodBestMatch(
            Class<?> clazz, String methodName, Class<?>[] argTypes, boolean onlyStatic) {
        Method bestMatch = null;
        int bestScore = Integer.MAX_VALUE;
        for (Class<?> cur = clazz; cur != null; cur = cur.getSuperclass()) {
            Method[] declared;
            try {
                declared = cur.getDeclaredMethods();
            } catch (LinkageError ignored) {
                Method direct = findDirectDeclaredMethod(cur, methodName, argTypes, onlyStatic);
                if (direct != null) {
                    bestMatch = direct;
                    bestScore = 0;
                    break;
                }
                continue;
            }
            for (Method m : declared) {
                if (!m.getName().equals(methodName)) continue;
                if (onlyStatic && !Modifier.isStatic(m.getModifiers())) continue;
                int score = scoreMatch(m.getParameterTypes(), argTypes);
                if (score >= 0 && score < bestScore) {
                    bestScore = score;
                    bestMatch = m;
                    if (score == 0) break;
                }
            }
            if (bestScore == 0) break;
        }
        return bestMatch;
    }

    private static Method findDirectDeclaredMethod(
            Class<?> cur, String methodName, Class<?>[] argTypes, boolean onlyStatic) {
        for (Class<?> t : argTypes) {
            if (t == null) return null;
        }
        try {
            Method m = cur.getDeclaredMethod(methodName, argTypes);
            if (!onlyStatic || Modifier.isStatic(m.getModifiers())) return m;
        } catch (NoSuchMethodException | LinkageError ignored) {}

        boolean hasWrapper = false;
        Class<?>[] unboxed = new Class<?>[argTypes.length];
        for (int i = 0; i < argTypes.length; i++) {
            Class<?> prim = WRAPPER_TO_PRIMITIVE.get(argTypes[i]);
            if (prim != null) {
                unboxed[i] = prim;
                hasWrapper = true;
            } else {
                unboxed[i] = argTypes[i];
            }
        }
        if (hasWrapper) {
            try {
                Method m = cur.getDeclaredMethod(methodName, unboxed);
                if (!onlyStatic || Modifier.isStatic(m.getModifiers())) return m;
            } catch (NoSuchMethodException | LinkageError ignored) {}
        }
        return null;
    }

    private static Constructor<?> findConstructorBestMatch(Class<?> clazz, Class<?>[] argTypes) {
        String key = buildSignatureKey(clazz, "<init>", argTypes);
        Optional<Constructor<?>> cached = CTOR_CACHE.get(key);
        if (cached != null) {
            Constructor<?> c = cached.orElse(null);
            if (c != null) return c;
            throw new NoSuchMethodError(clazz.getName() + "#<init>");
        }

        Constructor<?> bestMatch = null;
        int bestScore = Integer.MAX_VALUE;
        for (Constructor<?> c : clazz.getDeclaredConstructors()) {
            int score = scoreMatch(c.getParameterTypes(), argTypes);
            if (score >= 0 && score < bestScore) {
                bestScore = score;
                bestMatch = c;
                if (score == 0) break;
            }
        }

        if (bestMatch != null) {
            bestMatch.setAccessible(true);
            CTOR_CACHE.putIfAbsent(key, Optional.of(bestMatch));
            return bestMatch;
        }
        CTOR_CACHE.putIfAbsent(key, Optional.empty());
        throw new NoSuchMethodError(clazz.getName() + "#<init>");
    }

    private static int scoreMatch(Class<?>[] paramTypes, Class<?>[] argTypes) {
        if (paramTypes.length != argTypes.length) return -1;
        int totalScore = 0;
        for (int i = 0; i < paramTypes.length; i++) {
            int s = singleParamDistance(paramTypes[i], argTypes[i]);
            if (s < 0) return -1;
            totalScore += s;
        }
        return totalScore;
    }

    private static int singleParamDistance(Class<?> paramType, Class<?> argType) {
        if (argType == null) {
            return paramType.isPrimitive() ? -1 : 1;
        }
        if (paramType.equals(argType)) {
            return 0;
        }
        if (paramType.isPrimitive()) {
            Class<?> argPrim = argType.isPrimitive() ? argType : WRAPPER_TO_PRIMITIVE.get(argType);
            if (argPrim == null) return -1;
            if (paramType.equals(argPrim)) return 1;
            return isPrimitiveWidenable(argPrim, paramType) ? 3 : -1;
        }
        if (argType.isPrimitive()) {
            Class<?> argWrapper = PRIMITIVE_TO_WRAPPER.get(argType);
            if (paramType.equals(argWrapper)) return 1;
            argType = argWrapper;
        }
        if (!paramType.isAssignableFrom(argType)) return -1;
        if (paramType.isInterface()) return 5;
        if (paramType == Object.class) return 10;
        int distance = 0;
        Class<?> cur = argType;
        while (cur != null && !cur.equals(paramType)) {
            distance += 2;
            cur = cur.getSuperclass();
        }
        return cur != null ? distance : 10;
    }

    private static boolean isPrimitiveWidenable(Class<?> from, Class<?> to) {
        if (from == byte.class) {
            return to == short.class || to == int.class || to == long.class || to == float.class || to == double.class;
        }
        if (from == short.class || from == char.class) {
            return to == int.class || to == long.class || to == float.class || to == double.class;
        }
        if (from == int.class) {
            return to == long.class || to == float.class || to == double.class;
        }
        if (from == long.class) {
            return to == float.class || to == double.class;
        }
        if (from == float.class) {
            return to == double.class;
        }
        return false;
    }

    private static RuntimeException wrapInvocationException(InvocationTargetException e) {
        Throwable cause = e.getCause();
        if (cause instanceof RuntimeException) return (RuntimeException) cause;
        if (cause instanceof Error) throw (Error) cause;
        return new RuntimeException(cause != null ? cause : e);
    }

    private static String buildClassKey(Class<?> clazz) {
        return clazz.getName() + '@' + System.identityHashCode(clazz.getClassLoader());
    }

    private static String buildSignatureKey(Class<?> clazz, String name, Class<?>[] types) {
        StringBuilder sb = new StringBuilder(buildClassKey(clazz));
        sb.append('#').append(name).append('(');
        for (int i = 0; i < types.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(types[i] != null ? types[i].getName() : "null");
        }
        sb.append(')');
        return sb.toString();
    }
}
