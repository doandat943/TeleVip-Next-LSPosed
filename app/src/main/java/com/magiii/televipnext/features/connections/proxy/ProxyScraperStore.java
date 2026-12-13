package com.magiii.televipnext.features.connections.proxy;

import android.net.Uri;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reflection bridge to Telegram's {@code SharedConfig} proxy list, dead-proxy cleanup, and
 * {@code ProxyInfo} / {@code ProxyData} insertion for {@link ProxyScraper}.
 */
final class ProxyScraperStore {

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

    static CleanResult cleanDeadProxies() {
        try {
            Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            Class<?> proxyInfoCls = ClassLoad.getClass(ClassNames.PROXY_INFO, Utils.classLoader, false);
            if (sharedConfigCls == null || proxyInfoCls == null) {
                return new CleanResult(false, false, 0);
            }

            List<Object> deadProxies = collectDeadProxies(sharedConfigCls, proxyInfoCls);
            if (deadProxies.isEmpty()) {
                return new CleanResult(false, true, 0);
            }

            Method deleteMethod = resolveDeleteProxyMethod(sharedConfigCls, proxyInfoCls);
            if (deleteMethod == null) {
                Logger.w("ProxyScraper: SharedConfig.deleteProxy not found");
                return new CleanResult(true, false, 0);
            }
            deleteMethod.setAccessible(true);

            int removed = 0;
            for (Object dead : deadProxies) {
                try {
                    deleteMethod.invoke(null, dead);
                    removed++;
                } catch (Throwable err) {
                    Logger.w("ProxyScraper: deleteProxy failed -> " + err);
                }
            }
            return new CleanResult(true, true, removed);
        } catch (Throwable t) {
            Logger.e(t);
            return new CleanResult(false, false, 0);
        }
    }

    static int countDeadProxies() {
        try {
            Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            Class<?> proxyInfoCls = ClassLoad.getClass(ClassNames.PROXY_INFO, Utils.classLoader, false);
            if (sharedConfigCls == null || proxyInfoCls == null) return 0;
            return collectDeadProxies(sharedConfigCls, proxyInfoCls).size();
        } catch (Throwable ignored) {
            return 0;
        }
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
            Field proxyDataField = null;
            Method linkMethod = null;
            boolean probedLinkMethod = false;

            for (Object item : snapshot) {
                if (item == null) continue;
                Object linkHolder = item;
                if (proxyDataCls != null) {
                    if (proxyDataField == null) {
                        proxyDataField = findInstanceFieldOfType(item.getClass(), proxyDataCls);
                    }
                    if (proxyDataField != null) {
                        Object data = proxyDataField.get(item);
                        if (data != null) linkHolder = data;
                    }
                }
                if (!probedLinkMethod) {
                    probedLinkMethod = true;
                    linkMethod = findProxyLinkMethod(linkHolder);
                }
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

    private static Field findInstanceFieldOfType(Class<?> cls, Class<?> targetType) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == targetType) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    private static Method findProxyLinkMethod(Object holder) {
        if (holder == null) return null;
        for (Class<?> c = holder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())
                        || m.getReturnType() != String.class
                        || m.getParameterTypes().length != 0
                        || "toString".equals(m.getName())) {
                    continue;
                }
                try {
                    m.setAccessible(true);
                    Object res = m.invoke(holder);
                    if (res instanceof String && ProxyScraperParser.parseProxyUrl((String) res) != null) {
                        return m;
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static String extractDedupKeyFromClassicProxyInfo(Object item) {
        try {
            Field addrF = ReflectHelper.findFieldIfExists(item.getClass(), "address");
            Field portF = ReflectHelper.findFieldIfExists(item.getClass(), "port");
            Field secretF = ReflectHelper.findFieldIfExists(item.getClass(), "secret");
            if (addrF == null || portF == null || secretF == null) return null;
            addrF.setAccessible(true);
            portF.setAccessible(true);
            secretF.setAccessible(true);
            Object addr = addrF.get(item);
            Object secret = secretF.get(item);
            int port = portF.getInt(item);
            if (addr instanceof String && secret instanceof String && !((String) addr).isEmpty() && port > 0) {
                String cleanHost = ((String) addr).trim();
                while (cleanHost.endsWith(".")) {
                    cleanHost = cleanHost.substring(0, cleanHost.length() - 1);
                }
                return new ProxyScraper.ScrapedProxy(cleanHost, port, ((String) secret).trim()).dedupKey();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static int addProxiesToSharedConfig(List<ProxyScraper.ScrapedProxy> newestFirst) {
        try {
            Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG, Utils.classLoader, false);
            Class<?> proxyInfoCls = ClassLoad.getClass(ClassNames.PROXY_INFO, Utils.classLoader, false);
            if (sharedConfigCls == null || proxyInfoCls == null) {
                Logger.w("ProxyScraper: SharedConfig or ProxyInfo class missing");
                return 0;
            }

            Method addProxyMethod = resolveAddProxyMethod(sharedConfigCls, proxyInfoCls);
            if (addProxyMethod == null) {
                Logger.w("ProxyScraper: SharedConfig.addProxy not found");
                return 0;
            }

            // Detect Telegram 13.4+ ProxyData(Uri) vs classic 5-arg ProxyInfo constructor
            Class<?> proxyDataCls = ClassLoad.getClass(ClassNames.PROXY_DATA, Utils.classLoader, false);
            Method parseUriMethod = null;
            Constructor<?> dataCtor = null;
            if (proxyDataCls != null) {
                String parseName = Obfuscate.getMethodName("ProxyData", "parse");
                parseUriMethod = ReflectHelper.findMethodExactIfExists(proxyDataCls, parseName, Uri.class);
                if (parseUriMethod == null) {
                    for (Method m : proxyDataCls.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers())
                                && m.getReturnType() == proxyDataCls
                                && m.getParameterTypes().length == 1
                                && m.getParameterTypes()[0] == Uri.class) {
                            parseUriMethod = m;
                            break;
                        }
                    }
                }
                try {
                    dataCtor = proxyInfoCls.getDeclaredConstructor(proxyDataCls);
                    dataCtor.setAccessible(true);
                } catch (NoSuchMethodException ignored) {}
            }

            Constructor<?> classicCtor = null;
            if (dataCtor == null || parseUriMethod == null) {
                try {
                    classicCtor = proxyInfoCls.getDeclaredConstructor(
                            String.class, int.class, String.class, String.class, String.class);
                    classicCtor.setAccessible(true);
                } catch (NoSuchMethodException ignored) {}
            }

            if ((dataCtor == null || parseUriMethod == null) && classicCtor == null) {
                Logger.w("ProxyScraper: no supported ProxyInfo constructor found");
                return 0;
            }

            int added = 0;
            // Iterate oldest-to-newest so SharedConfig.addProxy (which inserts at index 0 on 13.4+)
            // leaves the newest scraped proxies at the very top of the list.
            for (int i = newestFirst.size() - 1; i >= 0; i--) {
                ProxyScraper.ScrapedProxy sp = newestFirst.get(i);
                try {
                    Object candidate;
                    if (dataCtor != null && parseUriMethod != null) {
                        parseUriMethod.setAccessible(true);
                        Object proxyData = parseUriMethod.invoke(null, Uri.parse(sp.canonicalUrl));
                        if (proxyData == null) continue;
                        candidate = dataCtor.newInstance(proxyData);
                    } else {
                        candidate = classicCtor.newInstance(sp.server, sp.port, "", "", sp.secret);
                    }

                    addProxyMethod.setAccessible(true);
                    Object returned = addProxyMethod.invoke(null, candidate);
                    if (returned == candidate) {
                        added++;
                    }
                } catch (Throwable itemErr) {
                    Logger.w("ProxyScraper: failed adding " + sp.server + ":" + sp.port + " -> " + itemErr);
                }
            }
            return added;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    private static Method resolveAddProxyMethod(Class<?> sharedConfigCls, Class<?> proxyInfoCls) {
        String mapped = Obfuscate.getMethodName("SharedConfig", "addProxy");
        Method m = ReflectHelper.findMethodExactIfExists(sharedConfigCls, mapped, proxyInfoCls);
        if (m != null && Modifier.isStatic(m.getModifiers())) return m;
        if (!"addProxy".equals(mapped)) {
            m = ReflectHelper.findMethodExactIfExists(sharedConfigCls, "addProxy", proxyInfoCls);
            if (m != null && Modifier.isStatic(m.getModifiers())) return m;
        }
        for (Method cand : sharedConfigCls.getDeclaredMethods()) {
            if (Modifier.isStatic(cand.getModifiers())
                    && cand.getReturnType() == proxyInfoCls
                    && cand.getParameterTypes().length == 1
                    && cand.getParameterTypes()[0] == proxyInfoCls) {
                return cand;
            }
        }
        return null;
    }

    private static Method resolveDeleteProxyMethod(Class<?> sharedConfigCls, Class<?> proxyInfoCls) {
        String mapped = Obfuscate.getMethodName("SharedConfig", "deleteProxy");
        Method m = ReflectHelper.findMethodExactIfExists(sharedConfigCls, mapped, proxyInfoCls);
        if (m != null && Modifier.isStatic(m.getModifiers())) return m;
        if (!"deleteProxy".equals(mapped)) {
            m = ReflectHelper.findMethodExactIfExists(sharedConfigCls, "deleteProxy", proxyInfoCls);
            if (m != null && Modifier.isStatic(m.getModifiers())) return m;
        }
        for (Method cand : sharedConfigCls.getDeclaredMethods()) {
            if (Modifier.isStatic(cand.getModifiers())
                    && cand.getReturnType() == void.class
                    && cand.getParameterTypes().length == 1
                    && cand.getParameterTypes()[0] == proxyInfoCls) {
                return cand;
            }
        }
        return null;
    }
}
