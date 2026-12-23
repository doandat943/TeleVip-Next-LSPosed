package com.magiii.televipnext.xposed.pipelines;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * Single consolidated hook hub for {@code AppConfigInt#get()} and legacy
 * {@code MessagesController} app-config refreshes, replacing duplicate hooks and
 * duplicate {@code WeakHashMap} caches across stickers, folders, and pinned chats.
 */
public final class AppConfigIntPipeline {

    private static final String UNKNOWN_KEY = "";
    private static final class ResolverEntry {
        final String id;
        final ToIntFunction<String> resolver;

        ResolverEntry(String id, ToIntFunction<String> resolver) {
            this.id = id;
            this.resolver = resolver;
        }
    }

    private static final Map<Object, String[]> INSTANCE_STRINGS_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final CopyOnWriteArrayList<ResolverEntry> RESOLVERS =
            new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Consumer<Object>> LEGACY_REFRESH_LISTENERS =
            new CopyOnWriteArrayList<>();

    private static volatile boolean appConfigHookInstalled = false;
    private static volatile boolean legacyHooksInstalled = false;
    private static volatile Method cachedGetKeyMethod = null;
    private static volatile Class<?> cachedGetKeyClass = null;

    private AppConfigIntPipeline() {}

    public static void registerKeyResolver(String id, ToIntFunction<String> keyToOverride) {
        if (id == null || id.isEmpty() || keyToOverride == null) return;
        for (int i = 0; i < RESOLVERS.size(); i++) {
            if (id.equals(RESOLVERS.get(i).id)) {
                RESOLVERS.set(i, new ResolverEntry(id, keyToOverride));
                ensureAppConfigHookInstalled();
                return;
            }
        }
        RESOLVERS.add(new ResolverEntry(id, keyToOverride));
        ensureAppConfigHookInstalled();
    }

    public static void registerLegacyControllerRefresh(Consumer<Object> updater) {
        if (updater == null) return;
        LEGACY_REFRESH_LISTENERS.addIfAbsent(updater);
        ensureLegacyHooksInstalled();
    }

    public static int resolveOverride(String key) {
        if (key == null || key.isEmpty()) return -1;
        for (ResolverEntry entry : RESOLVERS) {
            try {
                int v = entry.resolver.applyAsInt(key);
                if (v > 0) return v;
            } catch (Throwable ignored) {}
        }
        return -1;
    }

    public static void resetForTest() {
        RESOLVERS.clear();
        LEGACY_REFRESH_LISTENERS.clear();
        INSTANCE_STRINGS_CACHE.clear();
    }

    private static String[] resolveInstanceKeys(Object instance, String getKeyName) {
        String[] cached = INSTANCE_STRINGS_CACHE.get(instance);
        if (cached != null) {
            return cached;
        }
        String[] resolved = null;
        try {
            Method getKeyM = getOrFindGetKeyMethod(instance.getClass(), getKeyName);
            if (getKeyM != null) {
                Object val = getKeyM.invoke(instance);
                if (val instanceof String) {
                    String s = (String) val;
                    resolved = s.isEmpty() ? new String[0] : new String[]{s};
                }
            }
        } catch (Throwable ignored) {}
        if (resolved == null) {
            java.util.ArrayList<String> found = new java.util.ArrayList<>(2);
            for (Class<?> c = instance.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                        try {
                            f.setAccessible(true);
                            Object val = f.get(instance);
                            if (val instanceof String && !((String) val).isEmpty()) {
                                found.add((String) val);
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
            resolved = found.isEmpty() ? new String[0] : found.toArray(new String[0]);
        }
        INSTANCE_STRINGS_CACHE.put(instance, resolved);
        return resolved;
    }

    private static Method getOrFindGetKeyMethod(Class<?> cls, String getKeyName) {
        if (cls == cachedGetKeyClass && cachedGetKeyMethod != null) {
            return cachedGetKeyMethod;
        }
        Method m = findZeroArgMethod(cls, getKeyName, String.class);
        if (m == null && !"getKey".equals(getKeyName)) {
            m = findZeroArgMethod(cls, "getKey", String.class);
        }
        if (m != null) {
            m.setAccessible(true);
            cachedGetKeyClass = cls;
            cachedGetKeyMethod = m;
        }
        return m;
    }

    public static Method findZeroArgMethod(Class<?> cls, String name, Class<?> returnType) {
        if (cls == null || name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodInHierarchy(cls, name);
        if (m != null
                && !Modifier.isStatic(m.getModifiers())
                && !Modifier.isAbstract(m.getModifiers())
                && m.getParameterCount() == 0
                && m.getReturnType() == returnType) {
            m.setAccessible(true);
            return m;
        }
        return null;
    }

    private static synchronized void ensureAppConfigHookInstalled() {
        if (appConfigHookInstalled) return;
        Class<?> intCfgCls = ClassLoad.getClass(ClassNames.APP_CONFIG_INT, Utils.classLoader, false);
        if (intCfgCls == null) return;
        String getMeth = Obfuscate.getMethodName("AppConfigInt", "get");
        String getKeyMeth = Obfuscate.getMethodName("AppConfigInt", "getKey");
        if (getMeth == null || getMeth.isEmpty()) getMeth = "get";
        final String keyMethodName = (getKeyMeth != null && !getKeyMeth.isEmpty()) ? getKeyMeth : "getKey";

        Method getM = findZeroArgMethod(intCfgCls, getMeth, int.class);
        if (getM == null && !"get".equals(getMeth)) {
            getM = findZeroArgMethod(intCfgCls, "get", int.class);
        }
        if (getM == null) return;

        appConfigHookInstalled = true;
        HMethod.hookMethod(getM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (RESOLVERS.isEmpty() || param.thisObject == null) return;
                String[] keys = resolveInstanceKeys(param.thisObject, keyMethodName);
                for (int i = 0; i < keys.length; i++) {
                    String k = keys[i];
                    if (k == null || k.isEmpty() || UNKNOWN_KEY.equals(k)) continue;
                    int override = resolveOverride(k);
                    if (override > 0) {
                        param.setResult(override);
                        return;
                    }
                }
            }
        });
    }

    private static synchronized void ensureLegacyHooksInstalled() {
        if (legacyHooksInstalled) return;
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;
        legacyHooksInstalled = true;

        BaseMethodHook refreshHook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                Object mc = param.thisObject;
                if (mc == null || LEGACY_REFRESH_LISTENERS.isEmpty()) return;
                for (Consumer<Object> listener : LEGACY_REFRESH_LISTENERS) {
                    try {
                        listener.accept(mc);
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            }
        };

        for (Constructor<?> ctor : mcCls.getDeclaredConstructors()) {
            HMethod.hookConstructor(ctor, refreshHook);
        }
        hookVoidConfigRefreshMethod(mcCls, Obfuscate.getMethodName("MessagesController", "applyAppConfig"), refreshHook);
        hookVoidConfigRefreshMethod(mcCls, Obfuscate.getMethodName("MessagesController", "updateConfig"), refreshHook);
    }

    private static void hookVoidConfigRefreshMethod(Class<?> mcCls, String methodName, BaseMethodHook hook) {
        if (mcCls == null || methodName == null || methodName.isEmpty()) return;
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(mcCls)) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                    || !methodName.equals(m.getName())) {
                continue;
            }
            int pc = m.getParameterCount();
            if (pc == 0 || (pc == 1 && !m.getParameterTypes()[0].isPrimitive())) {
                HMethod.hookMethod(m, hook);
            }
        }
    }
}
