package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.xposed.ReflectHelper;

public class ClassLoad {

    private static final int MAX_RUNTIME_MISSES = 128;
    private static final Set<String> RUNTIME_CLASS_MISSES =
            Collections.synchronizedSet(new LinkedHashSet<>());
    private static final Map<ClassLoader, Map<String, Class<?>>> cache =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Class<?> MISSING_CLASS = Void.TYPE;
    private static volatile ClassLoader primaryLoader;
    private static volatile ConcurrentHashMap<String, Class<?>> primaryCache;
    private static volatile ConcurrentHashMap<String, Class<?>> primaryRawCache;
    private static volatile ClientObfuscationData lastMappingEpoch;
    private static final ConcurrentHashMap<String, TlDiscriminator> DISC_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> DISC_FIELD_CACHE =
            new ConcurrentHashMap<>();
    private static final Object MISSING_DISC_FIELD = new Object();
    private static volatile Object cachedUnsafe;
    private static volatile Method cachedAllocateInstance;
    private static volatile boolean unsafeInitAttempted;

    public static List<String> getRuntimeMissesSnapshot() {
        synchronized (RUNTIME_CLASS_MISSES) {
            return new ArrayList<>(RUNTIME_CLASS_MISSES);
        }
    }

    public static Class<?> getClass(String name) {
        return getClass(name, Utils.classLoader, true);
    }

    public static Class<?> getClass(String name, ClassLoader classLoader) {
        return getClass(name, classLoader, true);
    }

    /**
     * Resolves a synthetic mapping owner key (ignoring unmapped sentinel returns where
     * {@link Obfuscate#getClassName(String)} echoes {@code ownerKey}) with an optional fallback class name.
     */
    public static Class<?> getMappedClass(String ownerKey, String fallbackName) {
        return getMappedClass(ownerKey, fallbackName, Utils.classLoader);
    }

    public static Class<?> getMappedClass(String ownerKey, String fallbackName, ClassLoader classLoader) {
        boolean wasMapped = false;
        if (ownerKey != null) {
            String mapped = Obfuscate.getClassName(ownerKey);
            if (mapped != null && !mapped.isEmpty() && !ownerKey.equals(mapped)) {
                wasMapped = true;
                Class<?> cls = ReflectHelper.findClassIfExists(mapped, classLoader);
                if (cls != null) return cls;
            }
        }
        boolean hasFallback = fallbackName != null && !fallbackName.isEmpty();
        if (hasFallback) {
            Class<?> fb = ReflectHelper.findClassIfExists(fallbackName, classLoader);
            if (fb != null) return fb;
        }
        if ((wasMapped || hasFallback) && ownerKey != null && !ownerKey.isEmpty()) {
            synchronized (RUNTIME_CLASS_MISSES) {
                if (RUNTIME_CLASS_MISSES.size() < MAX_RUNTIME_MISSES) {
                    RUNTIME_CLASS_MISSES.add("C:" + ownerKey);
                }
            }
        }
        return null;
    }

    public static Class<?> getClass(String name, ClassLoader classLoader, boolean log) {
        if (name == null) return null;
        syncMappingEpoch();
        if (classLoader != null && classLoader == primaryLoader) {
            ConcurrentHashMap<String, Class<?>> rawCache = primaryRawCache;
            if (rawCache != null) {
                Class<?> rawHit = rawCache.get(name);
                if (rawHit != null) {
                    return rawHit == MISSING_CLASS ? null : rawHit;
                }
            }
        }
        String resolved = Obfuscate.getClassName(name);
        if (resolved == null) return null;

        Map<String, Class<?>> loaderCache = getLoaderCache(classLoader);
        ConcurrentHashMap<String, Class<?>> rawCache = (classLoader != null && classLoader == primaryLoader)
                ? primaryRawCache : null;

        Class<?> cached = loaderCache.get(resolved);
        if (cached != null) {
            if (rawCache != null) {
                rawCache.putIfAbsent(name, cached);
            }
            return cached == MISSING_CLASS ? null : cached;
        }

        try {
            Class<?> cls = ReflectHelper.findClassIfExists(
                    resolved,
                    classLoader
            );

            if (cls != null) {
                loaderCache.put(resolved, cls);
                if (rawCache != null) {
                    rawCache.putIfAbsent(name, cls);
                }
            } else {
                loaderCache.put(resolved, MISSING_CLASS);
                if (rawCache != null) {
                    rawCache.putIfAbsent(name, MISSING_CLASS);
                }
                if (log || !name.equals(resolved)) {
                    synchronized (RUNTIME_CLASS_MISSES) {
                        if (RUNTIME_CLASS_MISSES.size() < MAX_RUNTIME_MISSES) {
                            RUNTIME_CLASS_MISSES.add(!name.equals(resolved)
                                    ? ("C:" + name + " -> " + resolved)
                                    : ("C:" + name));
                        }
                    }
                }
                if (log) {
                    if (name.equals(resolved)) {
                        Logger.w("Not found " + name + " " + Utils.issue);
                    } else {
                        Logger.w("Not found " + name + ", " + resolved + " " + Utils.issue);
                    }
                }
            }

            return cls;

        } catch (Throwable e) {
            Logger.e(e);
            return null;
        }
    }

    private static void syncMappingEpoch() {
        ClientObfuscationData current = ObfuscationManager.peekCurrent();
        if (current != lastMappingEpoch) {
            synchronized (cache) {
                if (current != lastMappingEpoch) {
                    cache.clear();
                    primaryCache = null;
                    primaryRawCache = null;
                    primaryLoader = null;
                    DISC_CACHE.clear();
                    ReflectHelper.clearClassCache();
                    lastMappingEpoch = current;
                }
            }
        }
    }

    private static Map<String, Class<?>> getLoaderCache(ClassLoader classLoader) {
        if (classLoader != null && classLoader == primaryLoader) {
            ConcurrentHashMap<String, Class<?>> pc = primaryCache;
            if (pc != null) return pc;
        }
        synchronized (cache) {
            if (classLoader != null && primaryLoader == null) {
                ConcurrentHashMap<String, Class<?>> pc = new ConcurrentHashMap<>();
                cache.put(classLoader, pc);
                primaryCache = pc;
                primaryRawCache = new ConcurrentHashMap<>();
                primaryLoader = classLoader;
                return pc;
            }
            Map<String, Class<?>> loaderCache = cache.get(classLoader);
            if (loaderCache == null) {
                loaderCache = new ConcurrentHashMap<>();
                cache.put(classLoader, loaderCache);
            }
            return loaderCache;
        }
    }

    public static boolean isTlInstance(Object obj, String className, String rawSubstring) {
        if (obj == null) return false;
        Class<?> cls = obj.getClass();
        Class<?> mapped = getClass(className, Utils.classLoader, false);
        if (mapped != null) {
            String disc = Obfuscate.getTlDiscriminator(className);
            if (mapped.isEnum()) {
                Object unwrapped = unwrapTlEnumObject(obj, mapped);
                return unwrapped != null && mapped.isInstance(unwrapped)
                        && (disc == null || matchesTlDiscriminator(unwrapped, mapped, disc));
            }
            if (disc != null) {
                return cls.equals(mapped) && matchesTlDiscriminator(obj, cls, disc);
            }
            return mapped.isInstance(obj);
        }
        return !ClientManager.isTgnetObfuscated() && rawSubstring != null && cls.getName().contains(rawSubstring);
    }

    private static final class TlDiscriminator {
        final String fieldName;
        final int value;

        TlDiscriminator(String fieldName, int value) {
            this.fieldName = fieldName;
            this.value = value;
        }
    }

    private static TlDiscriminator parseTlDiscriminator(String disc) {
        if (disc == null) return null;
        TlDiscriminator cached = DISC_CACHE.get(disc);
        if (cached != null) return cached;
        int colon = disc.indexOf(':');
        if (colon <= 0 || colon >= disc.length() - 1) return null;
        try {
            TlDiscriminator parsed = new TlDiscriminator(disc.substring(0, colon), Integer.parseInt(disc.substring(colon + 1)));
            DISC_CACHE.putIfAbsent(disc, parsed);
            return parsed;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Field resolveDiscriminatorField(Class<?> cls, String fieldName) {
        ConcurrentHashMap<String, Object> perClass = DISC_FIELD_CACHE.get(cls);
        if (perClass == null) {
            ConcurrentHashMap<String, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<String, Object> prev = DISC_FIELD_CACHE.putIfAbsent(cls, created);
            perClass = prev != null ? prev : created;
        }
        Object cached = perClass.get(fieldName);
        if (cached == null) {
            Field found = ReflectHelper.findFieldIfExists(cls, fieldName);
            cached = found != null ? found : MISSING_DISC_FIELD;
            perClass.putIfAbsent(fieldName, cached);
        }
        return cached instanceof Field ? (Field) cached : null;
    }

    public static boolean matchesTlDiscriminator(Object obj, Class<?> cls, String disc) {
        if (obj == null || cls == null) return false;
        TlDiscriminator parsed = parseTlDiscriminator(disc);
        if (parsed == null) return false;
        Field f = resolveDiscriminatorField(cls, parsed.fieldName);
        if (f == null) return false;
        try {
            Object val = f.get(obj);
            return val instanceof Number && ((Number) val).intValue() == parsed.value;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Object newTlInstance(String className) {
        Class<?> cls = getClass(className);
        if (cls == null) return null;
        return instantiateTlClass(cls, Obfuscate.getTlDiscriminator(className));
    }

    public static Object instantiateTlClass(Class<?> cls, String disc) {
        if (cls == null) return null;
        if (cls.isEnum()) {
            return instantiateTlEnumObject(cls, disc);
        }
        if (disc == null) {
            return instantiateNoArgOrR8Stripped(cls);
        }
        TlDiscriminator parsed = parseTlDiscriminator(disc);
        if (parsed == null) return null;

        Object inst = tryConstructWithArg(cls, byte.class, (byte) parsed.value);
        if (inst != null && matchesTlDiscriminator(inst, cls, disc)) {
            initNullArrayListFields(inst, cls);
            return inst;
        }
        inst = tryConstructWithArg(cls, int.class, parsed.value);
        if (inst != null && matchesTlDiscriminator(inst, cls, disc)) {
            initNullArrayListFields(inst, cls);
            return inst;
        }

        try {
            inst = instantiateNoArgOrR8Stripped(cls);
            Field f = resolveDiscriminatorField(cls, parsed.fieldName);
            if (inst != null && f != null) {
                if (f.getType() == byte.class) {
                    f.setByte(inst, (byte) parsed.value);
                    return inst;
                } else if (f.getType() == int.class) {
                    f.setInt(inst, parsed.value);
                    return inst;
                }
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
        return null;
    }

    static Object instantiateNoArgOrR8Stripped(Class<?> cls) {
        if (cls == null) return null;
        try {
            Constructor<?> c = cls.getDeclaredConstructor();
            c.setAccessible(true);
            Object inst = c.newInstance();
            if (inst != null) {
                initNullArrayListFields(inst, cls);
            }
            return inst;
        } catch (NoSuchMethodException ignored) {
            int mods = cls.getModifiers();
            if (!Modifier.isAbstract(mods) && !cls.isInterface()
                    && cls.getDeclaredConstructors().length == 0) {
                Object allocated = allocateViaUnsafe(cls);
                if (allocated != null) {
                    initNullArrayListFields(allocated, cls);
                    return allocated;
                }
            }
            Object fallback = ReflectHelper.newInstance(cls);
            if (fallback != null) {
                initNullArrayListFields(fallback, cls);
            }
            return fallback;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Object allocateViaUnsafe(Class<?> cls) {
        if (!unsafeInitAttempted) {
            synchronized (ClassLoad.class) {
                if (!unsafeInitAttempted) {
                    try {
                        Class<?> unsafeCls = Class.forName("sun.misc.Unsafe");
                        Field f = unsafeCls.getDeclaredField("theUnsafe");
                        f.setAccessible(true);
                        Object u = f.get(null);
                        Method alloc = unsafeCls.getMethod("allocateInstance", Class.class);
                        cachedUnsafe = u;
                        cachedAllocateInstance = alloc;
                    } catch (Throwable ignored) {
                    } finally {
                        unsafeInitAttempted = true;
                    }
                }
            }
        }
        Object u = cachedUnsafe;
        Method alloc = cachedAllocateInstance;
        if (u == null || alloc == null) return null;
        try {
            return alloc.invoke(u, cls);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static void initNullArrayListFields(Object instance, Class<?> cls) {
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType() != ArrayList.class) continue;
                try {
                    f.setAccessible(true);
                    if (f.get(instance) == null) {
                        f.set(instance, new ArrayList<>());
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }

    static Object instantiateTlEnumObject(Class<?> enumCls, String disc) {
        Object enumConst = resolveTlEnumConstant(enumCls, disc);
        if (enumConst == null) return null;
        return wrapTlEnumObject(enumConst, enumCls.getClassLoader());
    }

    static Object resolveTlEnumConstant(Class<?> enumCls, String disc) {
        if (enumCls == null || !enumCls.isEnum() || disc == null) return null;
        Object[] constants = enumCls.getEnumConstants();
        if (constants == null) return null;
        for (Object c : constants) {
            if (matchesTlDiscriminator(c, enumCls, disc)) {
                return c;
            }
        }
        return null;
    }

    private static Object wrapTlEnumObject(Object enumConst, ClassLoader loader) {
        if (enumConst == null) return null;
        ClassLoader cl = loader != null ? loader : Utils.classLoader;
        Class<?> wrapperCls = ReflectHelper.findClassIfExists("org.telegram.tgnet.TLEnumObject", cl);
        if (wrapperCls == null && cl != Utils.classLoader && Utils.classLoader != null) {
            wrapperCls = ReflectHelper.findClassIfExists("org.telegram.tgnet.TLEnumObject", Utils.classLoader);
        }
        if (wrapperCls == null) return null;
        for (Constructor<?> ctor : wrapperCls.getDeclaredConstructors()) {
            Class<?>[] pts = ctor.getParameterTypes();
            if (pts.length == 1 && pts[0].isAssignableFrom(enumConst.getClass())) {
                try {
                    ctor.setAccessible(true);
                    return ctor.newInstance(enumConst);
                } catch (Throwable t) {
                    Logger.e(t);
                    return null;
                }
            }
        }
        return null;
    }

    private static Object unwrapTlEnumObject(Object obj, Class<?> enumCls) {
        if (obj == null || enumCls == null) return null;
        if (enumCls.isInstance(obj)) return obj;
        Class<?> objCls = obj.getClass();
        if (!"org.telegram.tgnet.TLEnumObject".equals(objCls.getName())) return null;
        Field valueField = resolveDiscriminatorField(objCls, "value");
        if (valueField != null) {
            try {
                return valueField.get(obj);
            } catch (Throwable ignored) {
                return null;
            }
        }
        for (Field f : objCls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            Class<?> ft = f.getType();
            if (ft != Object.class && ft.isAssignableFrom(enumCls)) {
                try {
                    f.setAccessible(true);
                    return f.get(obj);
                } catch (Throwable ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static Object tryConstructWithArg(Class<?> cls, Class<?> paramType, Object arg) {
        try {
            Constructor<?> c = cls.getDeclaredConstructor(paramType);
            c.setAccessible(true);
            return c.newInstance(arg);
        } catch (Throwable ignored) {
            return null;
        }
    }

}
