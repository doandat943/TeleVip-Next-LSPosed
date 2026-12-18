package com.magiii.televipnext.features.connections.proxy;

import android.net.Uri;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection bridge to Telegram's {@code SharedConfig} proxy list, dead-proxy cleanup, and
 * {@code ProxyInfo} / {@code ProxyData} insertion for {@link ProxyScraper}.
 */
final class ProxyScraperStore {

    private static final Object MISSING_MEMBER = new Object();
    private static final Map<Class<?>, Object> PROXY_DATA_FIELD_CACHE = new ConcurrentHashMap<>();

    interface CleanCallback {
        void onComplete(CleanResult result);
    }

    interface AddCallback {
        void onComplete(int addedCount);
    }

    private ProxyScraperStore() {}

    static final class CleanResult {
        final boolean hadDead;
        final boolean deleteSupported;
        final int removedCount;

        CleanResult(boolean hadDead, boolean deleteSupported, int removedCount) {
            this.hadDead = hadDead;
            this.deleteSupported = deleteSupported;
            this.removedCount = removedCount;
        }
    }

    static void cleanDeadProxiesChunked(int chunkSize, CleanCallback callback) {
        final int stepSize = chunkSize > 0 ? chunkSize : 5;
        try {
            Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            Class<?> proxyInfoCls = ClassLoad.getClass(ClassNames.PROXY_INFO, Utils.classLoader, false);
            if (sharedConfigCls == null || proxyInfoCls == null) {
                if (callback != null) callback.onComplete(new CleanResult(false, false, 0));
                return;
            }

            final List<Object> deadProxies = collectDeadProxies(sharedConfigCls, proxyInfoCls);
            if (deadProxies.isEmpty()) {
                if (callback != null) callback.onComplete(new CleanResult(false, true, 0));
                return;
            }

            final ProxyOp deleteOp = resolveProxyOp(sharedConfigCls, "deleteProxy", void.class, proxyInfoCls);
            if (deleteOp == null) {
                Logger.w("ProxyScraper: deleteProxy not found on SharedConfig or ProxyController");
                if (callback != null) callback.onComplete(new CleanResult(true, false, 0));
                return;
            }

            final int[] cursor = {0};
            final int[] removed = {0};
            Runnable batchRunner = new Runnable() {
                @Override
                public void run() {
                    int end = Math.min(cursor[0] + stepSize, deadProxies.size());
                    for (int i = cursor[0]; i < end; i++) {
                        try {
                            deleteOp.invoke(deadProxies.get(i));
                            removed[0]++;
                        } catch (Throwable err) {
                            Logger.w("ProxyScraper: deleteProxy failed -> " + err);
                        }
                    }
                    cursor[0] = end;
                    if (cursor[0] < deadProxies.size()) {
                        MainThread.post(this);
                    } else if (callback != null) {
                        callback.onComplete(new CleanResult(true, true, removed[0]));
                    }
                }
            };
            MainThread.runOrPost(batchRunner);
        } catch (Throwable t) {
            Logger.e(t);
            if (callback != null) callback.onComplete(new CleanResult(false, false, 0));
        }
    }

    static int countDeadProxies() {
        Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
        Class<?> proxyInfoCls = ClassLoad.getClass(ClassNames.PROXY_INFO, Utils.classLoader, false);
        if (sharedConfigCls == null || proxyInfoCls == null) return 0;
        return collectDeadProxies(sharedConfigCls, proxyInfoCls).size();
    }

    private static List<Object> collectDeadProxies(Class<?> sharedConfigCls, Class<?> proxyInfoCls) {
        List<Object> dead = new ArrayList<>();
        try {
            Field listField = MappedReflect.resolveField(sharedConfigCls, "SharedConfig", "proxyList");
            if (listField == null) return dead;
            Object rawList = listField.get(null);
            if (!(rawList instanceof List)) return dead;

            Field curField = MappedReflect.resolveField(sharedConfigCls, "SharedConfig", "currentProxy");
            Object currentProxy = curField != null ? curField.get(null) : null;

            Field checkingF = MappedReflect.resolveField(proxyInfoCls, "ProxyInfo", "checking");
            Field availableF = MappedReflect.resolveField(proxyInfoCls, "ProxyInfo", "available");
            Field checkTimeF = MappedReflect.resolveField(proxyInfoCls, "ProxyInfo", "availableCheckTime");
            if (checkingF == null || availableF == null || checkTimeF == null) return dead;

            List<?> snapshot = new ArrayList<>((List<?>) rawList);
            for (Object item : snapshot) {
                if (item == null || item == currentProxy) continue;
                boolean checking = checkingF.getBoolean(item);
                boolean available = availableF.getBoolean(item);
                long checkTime = checkTimeF.getLong(item);
                if (ProxyScraperParser.isProxyDead(false, checking, available, checkTime)) {
                    dead.add(item);
                }
            }
        } catch (Throwable ignored) {}
        return dead;
    }

    static Set<String> collectExistingProxyKeys() {
        Set<String> keys = new HashSet<>();
        try {
            Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            if (sharedConfigCls == null) return keys;
            Field listField = MappedReflect.resolveField(sharedConfigCls, "SharedConfig", "proxyList");
            if (listField == null) return keys;
            Object rawList = listField.get(null);
            if (!(rawList instanceof List)) return keys;

            Class<?> proxyDataCls = ClassLoad.getClass(ClassNames.PROXY_DATA, Utils.classLoader, false);
            List<?> snapshot = new ArrayList<>((List<?>) rawList);

            for (Object item : snapshot) {
                if (item == null) continue;
                Object linkHolder = item;
                Field proxyDataField = resolveProxyDataField(item.getClass(), proxyDataCls);
                if (proxyDataField != null) {
                    Object data = proxyDataField.get(item);
                    if (data != null) linkHolder = data;
                }
                Method linkMethod = resolveProxyLinkMethod(linkHolder.getClass());
                String dedupKey = null;
                if (linkMethod != null && linkMethod.getDeclaringClass().isInstance(linkHolder)) {
                    Object rawUrl = linkMethod.invoke(linkHolder);
                    if (rawUrl instanceof String) {
                        ProxyScraper.ScrapedProxy parsed = ProxyScraperParser.parseProxyUrl((String) rawUrl);
                        if (parsed != null) dedupKey = parsed.dedupKey();
                    }
                }
                if (dedupKey == null) {
                    dedupKey = extractDedupKeyFromClassicProxyInfo(item);
                }
                if (dedupKey != null) {
                    keys.add(dedupKey);
                }
            }
        } catch (Throwable ignored) {}
        return keys;
    }

    static Method resolveProxyLinkMethod(Class<?> holderCls) {
        if (holderCls == null) return null;
        Method m = MappedReflect.resolveMethodInHierarchy(holderCls, "ProxyData", "getLink");
        if (m != null && !Modifier.isStatic(m.getModifiers())
                && m.getReturnType() == String.class && m.getParameterTypes().length == 0) {
            return m;
        }
        Method fallback = ReflectHelper.findMethodExactIfExists(holderCls, "getUrl");
        if (fallback != null && !Modifier.isStatic(fallback.getModifiers())
                && fallback.getReturnType() == String.class) {
            fallback.setAccessible(true);
            return fallback;
        }
        return null;
    }

    private static Field resolveProxyDataField(Class<?> itemCls, Class<?> proxyDataCls) {
        if (itemCls == null) return null;
        Object cached = PROXY_DATA_FIELD_CACHE.get(itemCls);
        if (cached == MISSING_MEMBER) return null;
        if (cached instanceof Field) return (Field) cached;

        Field f = MappedReflect.resolveField(itemCls, "ProxyInfo", "proxy");
        if (f == null && proxyDataCls != null) {
            for (Class<?> c = itemCls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field cand : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(cand.getModifiers()) && cand.getType() == proxyDataCls) {
                        cand.setAccessible(true);
                        f = cand;
                        break;
                    }
                }
                if (f != null) break;
            }
        }
        PROXY_DATA_FIELD_CACHE.put(itemCls, f != null ? f : MISSING_MEMBER);
        return f;
    }

    private static String extractDedupKeyFromClassicProxyInfo(Object item) {
        try {
            Object addr = MappedReflect.getObject(item, "ProxyInfo", "address");
            int port = MappedReflect.getInt(item, "ProxyInfo", "port", 0);
            Object secret = MappedReflect.getObject(item, "ProxyInfo", "secret");
            if (addr instanceof String && secret instanceof String && !((String) addr).isEmpty() && port > 0) {
                String cleanHost = ((String) addr).trim();
                while (cleanHost.endsWith(".")) {
                    cleanHost = cleanHost.substring(0, cleanHost.length() - 1);
                }
                return ProxyScraper.ScrapedProxy.buildDedupKey(cleanHost, port, ((String) secret).trim());
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static void addProxiesToSharedConfigChunked(
            List<ProxyScraper.ScrapedProxy> newestFirst, int chunkSize, AddCallback callback) {
        final int stepSize = chunkSize > 0 ? chunkSize : 5;
        if (newestFirst == null || newestFirst.isEmpty()) {
            if (callback != null) callback.onComplete(0);
            return;
        }
        final List<ProxyScraper.ScrapedProxy> items = new ArrayList<>(newestFirst);
        try {
            Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            Class<?> proxyInfoCls = ClassLoad.getClass(ClassNames.PROXY_INFO, Utils.classLoader, false);
            if (sharedConfigCls == null || proxyInfoCls == null) {
                Logger.w("ProxyScraper: SharedConfig or ProxyInfo class missing");
                if (callback != null) callback.onComplete(0);
                return;
            }

            final ProxyOp addProxyOp = resolveProxyOp(sharedConfigCls, "addProxy", proxyInfoCls, proxyInfoCls);
            if (addProxyOp == null) {
                Logger.w("ProxyScraper: addProxy not found on SharedConfig or ProxyController");
                if (callback != null) callback.onComplete(0);
                return;
            }

            // Detect Telegram 13.4+ ProxyData.parse(Uri) vs classic 5-arg ProxyInfo constructor
            Class<?> proxyDataCls = ClassLoad.getClass(ClassNames.PROXY_DATA, Utils.classLoader, false);
            Method resolvedParseUri = null;
            Constructor<?> resolvedDataCtor = null;
            if (proxyDataCls != null) {
                resolvedParseUri = MappedReflect.resolveMethod(proxyDataCls, "ProxyData", "parse", Uri.class);
                if (resolvedParseUri == null) {
                    for (Method m : proxyDataCls.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers())
                                && m.getReturnType() == proxyDataCls
                                && m.getParameterTypes().length == 1
                                && m.getParameterTypes()[0] == Uri.class) {
                            resolvedParseUri = m;
                            break;
                        }
                    }
                }
                if (resolvedParseUri != null) {
                    resolvedParseUri.setAccessible(true);
                }
                try {
                    resolvedDataCtor = proxyInfoCls.getDeclaredConstructor(proxyDataCls);
                    resolvedDataCtor.setAccessible(true);
                } catch (NoSuchMethodException ignored) {}
            }

            Constructor<?> resolvedClassicCtor = null;
            if (resolvedDataCtor == null || resolvedParseUri == null) {
                try {
                    resolvedClassicCtor = proxyInfoCls.getDeclaredConstructor(
                            String.class, int.class, String.class, String.class, String.class);
                    resolvedClassicCtor.setAccessible(true);
                } catch (NoSuchMethodException ignored) {}
            }

            if ((resolvedDataCtor == null || resolvedParseUri == null) && resolvedClassicCtor == null) {
                Logger.w("ProxyScraper: no supported ProxyInfo constructor found");
                if (callback != null) callback.onComplete(0);
                return;
            }

            final Method parseUriMethod = resolvedParseUri;
            final Constructor<?> dataCtor = resolvedDataCtor;
            final Constructor<?> classicCtor = resolvedClassicCtor;
            final int[] cursor = {items.size() - 1};
            final int[] added = {0};

            // Iterate oldest-to-newest across frames so addProxy (which prepends at 0)
            // leaves newest scraped proxies at the top without blocking the UI thread.
            Runnable batchRunner = new Runnable() {
                @Override
                public void run() {
                    int lower = Math.max(0, cursor[0] - stepSize + 1);
                    for (int i = cursor[0]; i >= lower; i--) {
                        ProxyScraper.ScrapedProxy sp = items.get(i);
                        try {
                            Object candidate;
                            if (dataCtor != null && parseUriMethod != null) {
                                Object proxyData = parseUriMethod.invoke(null, Uri.parse(sp.canonicalUrl));
                                if (proxyData == null) continue;
                                candidate = dataCtor.newInstance(proxyData);
                            } else {
                                candidate = classicCtor.newInstance(sp.server, sp.port, "", "", sp.secret);
                            }
                            Object returned = addProxyOp.invoke(candidate);
                            if (returned == candidate) {
                                added[0]++;
                            }
                        } catch (Throwable itemErr) {
                            Logger.w("ProxyScraper: failed adding " + sp.server + ":" + sp.port + " -> " + itemErr);
                        }
                    }
                    cursor[0] = lower - 1;
                    if (cursor[0] >= 0) {
                        MainThread.post(this);
                    } else if (callback != null) {
                        callback.onComplete(added[0]);
                    }
                }
            };
            MainThread.runOrPost(batchRunner);
        } catch (Throwable t) {
            Logger.e(t);
            if (callback != null) callback.onComplete(0);
        }
    }

    static final class ProxyOp {
        final Object receiver;
        final Method method;

        ProxyOp(Object receiver, Method method) {
            this.receiver = receiver;
            this.method = method;
            this.method.setAccessible(true);
        }

        Object invoke(Object proxyInfo) throws Exception {
            return method.invoke(receiver, proxyInfo);
        }
    }

    private static ProxyOp resolveProxyOp(
            Class<?> sharedConfigCls, String logicalName, Class<?> returnType, Class<?> paramType) {
        Class<?> controllerCls = ClassLoad.getClass(ClassNames.PROXY_CONTROLLER, Utils.classLoader, false);
        return resolveProxyOp(sharedConfigCls, controllerCls, logicalName, returnType, paramType);
    }

    static ProxyOp resolveProxyOp(
            Class<?> sharedConfigCls,
            Class<?> proxyControllerCls,
            String logicalName,
            Class<?> returnType,
            Class<?> paramType) {
        if (sharedConfigCls != null) {
            Method m = MappedReflect.resolveMethod(sharedConfigCls, "SharedConfig", logicalName, paramType);
            if (m != null && Modifier.isStatic(m.getModifiers()) && m.getReturnType() == returnType) {
                return new ProxyOp(null, m);
            }
            Method unique = findUniqueSingleArgMethod(sharedConfigCls, true, returnType, paramType);
            if (unique != null) {
                return new ProxyOp(null, unique);
            }
        }
        if (proxyControllerCls != null) {
            Object controller = resolveProxyControllerInstance(proxyControllerCls);
            if (controller != null) {
                Method m = MappedReflect.resolveMethod(proxyControllerCls, "ProxyController", logicalName, paramType);
                if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == returnType) {
                    return new ProxyOp(controller, m);
                }
                Method exact = ReflectHelper.findMethodExactIfExists(proxyControllerCls, logicalName, paramType);
                if (exact != null && !Modifier.isStatic(exact.getModifiers()) && exact.getReturnType() == returnType) {
                    return new ProxyOp(controller, exact);
                }
                Method unique = findUniqueSingleArgMethod(proxyControllerCls, false, returnType, paramType);
                if (unique != null) {
                    return new ProxyOp(controller, unique);
                }
            }
        }
        return null;
    }

    private static Object resolveProxyControllerInstance(Class<?> proxyControllerCls) {
        try {
            Method getInst = MappedReflect.resolveMethod(proxyControllerCls, "ProxyController", "getInstance");
            if (getInst == null || !Modifier.isStatic(getInst.getModifiers())
                    || getInst.getReturnType() != proxyControllerCls) {
                getInst = null;
                int matches = 0;
                for (Method cand : proxyControllerCls.getDeclaredMethods()) {
                    if (Modifier.isStatic(cand.getModifiers())
                            && cand.getParameterTypes().length == 0
                            && cand.getReturnType() == proxyControllerCls) {
                        getInst = cand;
                        matches++;
                    }
                }
                if (matches != 1) return null;
            }
            getInst.setAccessible(true);
            return getInst.invoke(null);
        } catch (Throwable t) {
            Logger.w("ProxyScraper: ProxyController.getInstance failed -> " + t);
            return null;
        }
    }

    private static Method findUniqueSingleArgMethod(
            Class<?> cls, boolean wantStatic, Class<?> returnType, Class<?> paramType) {
        Method found = null;
        int count = 0;
        for (Method cand : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(cand.getModifiers()) != wantStatic) continue;
            if (cand.getReturnType() == returnType
                    && cand.getParameterTypes().length == 1
                    && cand.getParameterTypes()[0] == paramType) {
                found = cand;
                count++;
            }
        }
        return count == 1 ? found : null;
    }
}
