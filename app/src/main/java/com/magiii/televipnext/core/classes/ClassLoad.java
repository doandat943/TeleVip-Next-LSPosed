package com.magiii.televipnext.core.classes;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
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
    private static volatile ClassLoader primaryLoader;
    private static volatile ConcurrentHashMap<String, Class<?>> primaryCache;
    private static final ConcurrentHashMap<String, TlDiscriminator> DISC_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Field>> DISC_FIELD_CACHE =
            new ConcurrentHashMap<>();
    private static final Field MISSING_DISC_FIELD;

    static {
        Field sentinel = null;
        try {
            sentinel = ClassLoad.class.getDeclaredField("cache");
        } catch (Throwable ignored) {}
        MISSING_DISC_FIELD = sentinel;
    }

    public static List<String> getRuntimeMissesSnapshot() {
        synchronized (RUNTIME_CLASS_MISSES) {
            return new ArrayList<>(RUNTIME_CLASS_MISSES);
        }
    }

    public static void clearRuntimeMissesForTest() {
        RUNTIME_CLASS_MISSES.clear();
    }

    public static Class<?> getClass(String name) {
        return getClass(name, Utils.classLoader, true);
    }

    public static Class<?> getClass(String name, ClassLoader classLoader) {
        return getClass(name, classLoader, true);
    }

    public static Class<?> getClass(String name, ClassLoader classLoader, boolean log) {
        if (name == null) return null;
        String resolved = Obfuscate.getClassName(name);
        if (resolved == null) return null;

        Map<String, Class<?>> loaderCache = getLoaderCache(classLoader);

        Class<?> cached = loaderCache.get(resolved);
        if (cached != null) {
            return cached;
        }

        try {
            Class<?> cls = ReflectHelper.findClassIfExists(
                    resolved,
                    classLoader
            );

            if (cls != null) {
                loaderCache.put(resolved, cls);
            } else {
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
        if (mapped != null && cls.equals(mapped)) {
            String disc = Obfuscate.getTlDiscriminator(className);
            if (disc == null) {
                return true;
            }
            return matchesTlDiscriminator(obj, cls, disc);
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
        ConcurrentHashMap<String, Field> perClass = DISC_FIELD_CACHE.get(cls);
        if (perClass == null) {
            ConcurrentHashMap<String, Field> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<String, Field> prev = DISC_FIELD_CACHE.putIfAbsent(cls, created);
            perClass = prev != null ? prev : created;
        }
        Field f = perClass.get(fieldName);
        if (f == null) {
            Field found = ReflectHelper.findFieldIfExists(cls, fieldName);
            f = found != null ? found : MISSING_DISC_FIELD;
            perClass.putIfAbsent(fieldName, f);
        }
        return f == MISSING_DISC_FIELD ? null : f;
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
        if (disc == null) {
            return ReflectHelper.newInstance(cls);
        }
        TlDiscriminator parsed = parseTlDiscriminator(disc);
        if (parsed == null) return null;

        Object inst = tryConstructWithArg(cls, byte.class, (byte) parsed.value);
        if (inst != null && matchesTlDiscriminator(inst, cls, disc)) return inst;
        inst = tryConstructWithArg(cls, int.class, parsed.value);
        if (inst != null && matchesTlDiscriminator(inst, cls, disc)) return inst;

        try {
            inst = ReflectHelper.newInstance(cls);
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
