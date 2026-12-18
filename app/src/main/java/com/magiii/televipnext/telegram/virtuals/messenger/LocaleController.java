package com.magiii.televipnext.telegram.virtuals.messenger;

import android.content.Context;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.core.utils.Utils;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.xposed.ReflectHelper;

public class LocaleController {

    Object localeController;

    public LocaleController() {
        ensureInstance();
    }

    private void ensureInstance() {
        if (localeController != null) return;
        try {
            Class<?> cls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
            if (cls != null) {
                Method m = MappedReflect.resolveMethod(cls, "LocaleController", "getInstance");
                if (m != null && Modifier.isStatic(m.getModifiers())) {
                    m.setAccessible(true);
                    localeController = m.invoke(null);
                }
            }
        } catch (Throwable ignored) {}
    }

    public Locale getCurrentLocale() {
        ensureInstance();
        if (localeController != null) {
            Class<?> cls = localeController.getClass();
            try {
                String mappedMethod = Obfuscate.getMethodName("LocaleController", "getCurrentLocale");
                if (ReflectHelper.findMethodExactIfExists(cls, mappedMethod) != null) {
                    Object val = ReflectHelper.callMethod(localeController, mappedMethod);
                    if (val instanceof Locale) return (Locale) val;
                }
                if (!"getCurrentLocale".equals(mappedMethod)
                        && ReflectHelper.findMethodExactIfExists(cls, "getCurrentLocale") != null) {
                    Object val = ReflectHelper.callMethod(localeController, "getCurrentLocale");
                    if (val instanceof Locale) return (Locale) val;
                }
                Method singleGetter = null;
                int count = 0;
                for (Method m : cls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers())
                            && m.getParameterTypes().length == 0
                            && m.getReturnType() == Locale.class) {
                        singleGetter = m;
                        count++;
                    }
                }
                if (count == 1 && singleGetter != null) {
                    singleGetter.setAccessible(true);
                    Object val = singleGetter.invoke(localeController);
                    if (val instanceof Locale) return (Locale) val;
                }
            } catch (Throwable ignored) {}

            Object byField = MappedReflect.getObject(localeController, "LocaleController", "currentLocale");
            if (byField instanceof Locale) return (Locale) byField;

            try {
                for (Field f : cls.getDeclaredFields()) {
                    if (f.getType() == Locale.class && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        Object val = f.get(localeController);
                        if (val instanceof Locale) return (Locale) val;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return Locale.getDefault();
    }

    public static boolean isRTL() {
        Class<?> cls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
        return MappedReflect.getStaticBoolean(cls, "LocaleController", "isRTL", false);
    }

    private static volatile Object cachedMappingEpoch;
    private static volatile boolean statusFormattersResolved;
    private static Method formatDateOnlineMethod;
    private static boolean formatDateOnlineSwapped;
    private static Method formatUserStatus4Method;
    private static Method formatUserStatus3Method;
    private static Method formatUserStatus2Method;

    private static final String STRING_RESOURCE_IDS_ASSET = "string_resource_ids.bin";
    private static final int MAX_BINARY_STRING_ENTRIES = 200_000;
    private static final ConcurrentHashMap<String, Integer> KEY_RES_ID_CACHE = new ConcurrentHashMap<>();
    private static final Object MISSING_METHOD = new Object();
    private static final ConcurrentHashMap<Class<?>, ConcurrentHashMap<String, Object>> GET_STRING_METHOD_CACHE =
            new ConcurrentHashMap<>();
    private static volatile boolean binaryResIdsLoaded;
    private static volatile Map<Integer, Integer> binaryHashToResId;

    private static void syncMappingEpoch() {
        Object cur = ObfuscationManager.peekCurrent();
        if (cur != cachedMappingEpoch) {
            synchronized (LocaleController.class) {
                if (cur != cachedMappingEpoch) {
                    statusFormattersResolved = false;
                    formatDateOnlineMethod = null;
                    formatDateOnlineSwapped = false;
                    formatUserStatus4Method = null;
                    formatUserStatus3Method = null;
                    formatUserStatus2Method = null;
                    binaryResIdsLoaded = false;
                    binaryHashToResId = null;
                    GET_STRING_METHOD_CACHE.clear();
                    cachedMappingEpoch = cur;
                }
            }
        }
    }

    private static Method findCachedStaticStringMethod(
            Class<?> localeCls, String cacheKey, String methodName, Class<?>... paramTypes) {
        if (localeCls == null || methodName == null || methodName.isEmpty()) return null;
        syncMappingEpoch();
        String fullKey = cacheKey + "#" + methodName;
        ConcurrentHashMap<String, Object> perClass = GET_STRING_METHOD_CACHE.get(localeCls);
        if (perClass == null) {
            ConcurrentHashMap<String, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<String, Object> prev = GET_STRING_METHOD_CACHE.putIfAbsent(localeCls, created);
            perClass = prev != null ? prev : created;
        }
        Object hit = perClass.get(fullKey);
        if (hit != null) {
            return hit == MISSING_METHOD ? null : (Method) hit;
        }
        Method m = ReflectHelper.findMethodInHierarchy(localeCls, methodName, true, paramTypes);
        Method valid = (m != null && m.getReturnType() == String.class) ? m : null;
        if (valid != null) {
            valid.setAccessible(true);
        }
        perClass.putIfAbsent(fullKey, valid != null ? valid : MISSING_METHOD);
        return valid;
    }

    static boolean isValidLocalizedString(String value) {
        return value != null && !value.isEmpty() && !value.startsWith("LOC_ERR");
    }

    /**
     * Resolves a Telegram localized string by string key, falling back to resource ID lookup
     * ({@code Resources.getIdentifier}, {@code R$string}, and {@code assets/string_resource_ids.bin})
     * and Android resources when needed. Never caches the localized text itself so live language
     * switches in Telegram take effect immediately.
     */
    public static String getString(Context ctx, String key) {
        if (key == null || key.isEmpty()) return null;
        Class<?> localeCls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
        String mappedByKey = Obfuscate.getMethodName("LocaleController", "getStringByKey");
        String mappedByInt = Obfuscate.getMethodName("LocaleController", "getString");

        String direct = getStringFromLocaleClass(localeCls, mappedByKey, mappedByInt, key, 0);
        if (isValidLocalizedString(direct)) {
            return direct;
        }

        int resId = resolveStringResId(ctx, key);
        if (resId > 0) {
            String localized = getStringFromLocaleClass(localeCls, mappedByKey, mappedByInt, key, resId);
            if (isValidLocalizedString(localized)) {
                return localized;
            }
            if (ctx != null) {
                try {
                    String s = ctx.getString(resId);
                    if (isValidLocalizedString(s)) return s;
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    static String getStringFromLocaleClass(
            Class<?> localeCls,
            String mappedByKey,
            String mappedByInt,
            String key,
            int resId) {
        if (localeCls == null) return null;
        if (key != null && !key.isEmpty()) {
            String byMapped = invokeTwoArgGetString(localeCls, mappedByKey, key, resId);
            if (isValidLocalizedString(byMapped)) return byMapped;

            if (!"getString".equals(mappedByKey)) {
                String byPlainTwoArg = invokeTwoArgGetString(localeCls, "getString", key, resId);
                if (isValidLocalizedString(byPlainTwoArg)) return byPlainTwoArg;
            }

            String byPlainOneArg = invokeOneArgStringGetString(localeCls, "getString", key);
            if (isValidLocalizedString(byPlainOneArg)) return byPlainOneArg;
        }
        if (resId > 0) {
            return getStringByRes(localeCls, mappedByInt, resId);
        }
        return null;
    }

    private static String invokeTwoArgGetString(Class<?> localeCls, String methodName, String key, int resId) {
        if (methodName == null || methodName.isEmpty()) return null;
        try {
            Method strInt = findCachedStaticStringMethod(
                    localeCls, "si", methodName, String.class, int.class);
            if (strInt != null) {
                Object res = strInt.invoke(null, key, resId);
                if (res instanceof String && isValidLocalizedString((String) res)) {
                    return (String) res;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Method intStr = findCachedStaticStringMethod(
                    localeCls, "is", methodName, int.class, String.class);
            if (intStr != null) {
                Object res = intStr.invoke(null, resId, key);
                if (res instanceof String && isValidLocalizedString((String) res)) {
                    return (String) res;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String invokeOneArgStringGetString(Class<?> localeCls, String methodName, String key) {
        if (methodName == null || methodName.isEmpty()) return null;
        try {
            Method m = findCachedStaticStringMethod(localeCls, "s", methodName, String.class);
            if (m != null) {
                Object res = m.invoke(null, key);
                if (res instanceof String && isValidLocalizedString((String) res)) {
                    return (String) res;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String getStringByRes(Class<?> localeCls, String mappedByInt, int resId) {
        if (localeCls == null || resId <= 0) return null;
        try {
            Method m = mappedByInt != null
                    ? findCachedStaticStringMethod(localeCls, "i", mappedByInt, int.class)
                    : null;
            if (m == null && !"getString".equals(mappedByInt)) {
                m = findCachedStaticStringMethod(localeCls, "i", "getString", int.class);
            }
            if (m != null) {
                Object res = m.invoke(null, resId);
                if (res instanceof String && isValidLocalizedString((String) res)) {
                    return (String) res;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static int resolveStringResId(Context ctx, String key) {
        Integer cached = KEY_RES_ID_CACHE.get(key);
        if (cached != null) return cached;

        int resId = 0;
        if (ctx != null && ctx.getResources() != null) {
            try {
                resId = ctx.getResources().getIdentifier(key, "string", ctx.getPackageName());
            } catch (Throwable ignored) {
            }
        }
        if (resId == 0) {
            Class<?> rString = ClassLoad.getClass("org.telegram.messenger.R$string", Utils.classLoader, false);
            if (rString != null) {
                try {
                    resId = ReflectHelper.getStaticIntField(rString, key);
                } catch (Throwable ignored) {
                }
            }
        }
        if (resId == 0 && ctx != null) {
            Map<Integer, Integer> table = loadBinaryStringResourceIds(ctx);
            if (table != null) {
                Integer fromTable = table.get(key.hashCode());
                if (fromTable != null) {
                    resId = fromTable;
                }
            }
        }
        if (resId != 0 || (ctx != null && ctx.getResources() != null)) {
            KEY_RES_ID_CACHE.put(key, resId);
        }
        return resId;
    }

    private static Map<Integer, Integer> loadBinaryStringResourceIds(Context ctx) {
        syncMappingEpoch();
        if (binaryResIdsLoaded) return binaryHashToResId;
        if (ctx == null || ctx.getAssets() == null) return null;
        synchronized (LocaleController.class) {
            if (binaryResIdsLoaded) return binaryHashToResId;
            try (InputStream in = ctx.getAssets().open(STRING_RESOURCE_IDS_ASSET)) {
                binaryHashToResId = parseStringResourceIdTable(in);
            } catch (Throwable ignored) {
            }
            binaryResIdsLoaded = true;
            return binaryHashToResId;
        }
    }

    static Map<Integer, Integer> parseStringResourceIdTable(InputStream in) {
        if (in == null) return null;
        try {
            DataInputStream dis = new DataInputStream(new BufferedInputStream(in));
            int count = Integer.reverseBytes(dis.readInt());
            if (count <= 0 || count > MAX_BINARY_STRING_ENTRIES) {
                return null;
            }
            Map<Integer, Integer> hashToResId = new HashMap<>(count);
            for (int i = 0; i < count; i++) {
                int resId = Integer.reverseBytes(dis.readInt());
                int keyHash = Integer.reverseBytes(dis.readInt());
                if (resId != 0) {
                    hashToResId.putIfAbsent(keyHash, resId);
                }
            }
            return hashToResId;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensureStatusFormatters() {
        syncMappingEpoch();
        if (statusFormattersResolved) return;
        synchronized (LocaleController.class) {
            if (statusFormattersResolved) return;
            Class<?> lcCls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
            Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            if (lcCls == null || userCls == null) return;
            try {
                String mappedFdo = Obfuscate.getMethodName("LocaleController", "formatDateOnline");
                Method fdo = findStaticByMappedOrUnique(
                        lcCls, mappedFdo, "formatDateOnline", String.class, long.class, boolean[].class);
                boolean swapped = false;
                if (fdo == null) {
                    fdo = findStaticByMappedOrUnique(
                            lcCls, mappedFdo, "formatDateOnline", String.class, boolean[].class, long.class);
                    swapped = fdo != null;
                }
                formatDateOnlineMethod = fdo;
                formatDateOnlineSwapped = swapped;

                String mappedFus = Obfuscate.getMethodName("LocaleController", "formatUserStatus");
                formatUserStatus4Method = findStaticByMappedOrUnique(
                        lcCls, mappedFus, "formatUserStatus", String.class,
                        int.class, userCls, boolean[].class, boolean[].class);
                formatUserStatus3Method = findUniqueStaticMethod(
                        lcCls, "formatUserStatus", String.class,
                        int.class, userCls, boolean[].class);
                formatUserStatus2Method = findUniqueStaticMethod(
                        lcCls, "formatUserStatus", String.class,
                        int.class, userCls);
            } catch (Throwable ignored) {
            }
            statusFormattersResolved = true;
        }
    }

    private static Method findStaticByMappedOrUnique(
            Class<?> cls, String mappedName, String fallbackName, Class<?> retType, Class<?>... paramTypes) {
        if (mappedName != null && !mappedName.isEmpty()) {
            Method mapped = ReflectHelper.findMethodExactIfExists(cls, mappedName, (Object[]) paramTypes);
            if (mapped != null && Modifier.isStatic(mapped.getModifiers()) && mapped.getReturnType() == retType) {
                mapped.setAccessible(true);
                return mapped;
            }
        }
        return findUniqueStaticMethod(cls, fallbackName, retType, paramTypes);
    }

    /**
     * Returns all static {@code formatUserStatus(int, TLRPC$User, boolean[], boolean[]) -> String}
     * methods on {@code LocaleController} (1 on standard/R8 clients, 2 on Cherrygram).
     */
    public static java.util.List<Method> getFormatUserStatusMethods() {
        Class<?> lcCls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
        Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
        if (lcCls == null || userCls == null) return java.util.Collections.emptyList();
        java.util.List<Method> out = new java.util.ArrayList<>();
        for (Method m : lcCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != String.class) continue;
            Class<?>[] pts = m.getParameterTypes();
            if (pts.length == 4
                    && pts[0] == int.class
                    && pts[1] == userCls
                    && pts[2] == boolean[].class
                    && pts[3] == boolean[].class) {
                m.setAccessible(true);
                out.add(m);
            }
        }
        return out;
    }

    private static Method findUniqueStaticMethod(
            Class<?> cls, String preferredName, Class<?> retType, Class<?>... paramTypes) {
        Method direct = ReflectHelper.findMethodExactIfExists(cls, preferredName, (Object[]) paramTypes);
        if (direct != null && Modifier.isStatic(direct.getModifiers()) && direct.getReturnType() == retType) {
            direct.setAccessible(true);
            return direct;
        }
        Method match = null;
        int count = 0;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != retType) continue;
            Class<?>[] pts = m.getParameterTypes();
            if (pts.length != paramTypes.length) continue;
            boolean ok = true;
            for (int i = 0; i < pts.length; i++) {
                if (pts[i] != paramTypes[i]) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                match = m;
                count++;
            }
        }
        if (count == 1 && match != null) {
            match.setAccessible(true);
            return match;
        }
        return null;
    }

    /**
     * Formats a unix-seconds {@code was_online} timestamp into Telegram's localized
     * {@code "last seen ..."} string using {@code LocaleController.formatDateOnline(long, boolean[])}.
     */
    public static String formatDateOnline(long unixSeconds) {
        if (unixSeconds <= 0L) return null;
        ensureStatusFormatters();
        Method m = formatDateOnlineMethod;
        if (m == null) return null;
        try {
            Object res = formatDateOnlineSwapped
                    ? m.invoke(null, new boolean[1], unixSeconds)
                    : m.invoke(null, unixSeconds, new boolean[1]);
            return res instanceof String ? (String) res : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Formats unix seconds into localized "Month Year" using Telegram's mapped
     * {@code LocaleController.formatYearMont(long, boolean)} (honoring Hijri/custom calendar hooks).
     */
    public static String formatYearMont(long unixSeconds, boolean alwaysShowYear) {
        if (unixSeconds <= 0L) return null;
        Class<?> lcCls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
        if (lcCls == null) return null;
        try {
            String mapped = Obfuscate.getMethodName("LocaleController", "formatYearMont");
            Method m = mapped != null
                    ? findCachedStaticStringMethod(lcCls, "ym", mapped, long.class, boolean.class)
                    : null;
            if (m == null && !"formatYearMont".equals(mapped)) {
                m = findCachedStaticStringMethod(lcCls, "ym", "formatYearMont", long.class, boolean.class);
            }
            if (m != null) {
                Object res = m.invoke(null, unixSeconds, alwaysShowYear);
                return res instanceof String ? (String) res : null;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Formats a {@code TLRPC$User}'s status into Telegram's localized status label.
     * When {@code isOnlineOut} is provided (length >= 1), it receives Telegram's online flag.
     */
    public static String formatUserStatus(int currentAccount, Object tlUser, boolean[] isOnlineOut) {
        if (tlUser == null) return null;
        ensureStatusFormatters();
        boolean[] onlineFlag = (isOnlineOut != null && isOnlineOut.length > 0) ? isOnlineOut : new boolean[1];
        try {
            if (formatUserStatus4Method != null) {
                Object res = formatUserStatus4Method.invoke(null, currentAccount, tlUser, onlineFlag, null);
                return res instanceof String ? (String) res : null;
            }
            if (formatUserStatus3Method != null) {
                Object res = formatUserStatus3Method.invoke(null, currentAccount, tlUser, onlineFlag);
                return res instanceof String ? (String) res : null;
            }
            if (formatUserStatus2Method != null) {
                Object res = formatUserStatus2Method.invoke(null, currentAccount, tlUser);
                return res instanceof String ? (String) res : null;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

}
