package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.TlBinaryCodec;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.AppConfigIntPipeline;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class LocalFavedStickers {

    static final int UNLOCKED_FAVED_STICKERS_LIMIT = 500;
    static final int DEFAULT_SERVER_FAVE_LIMIT = 5;
    static final int PREMIUM_SERVER_FAVE_LIMIT = 10;
    static final int TYPE_FAVE = 2;

    private static final String PREF_LOCAL_FAVES_PREFIX = "LocalFavedStickers_";
    private static final String PREF_LAST_CLOUD_IDS_PREFIX = "LocalFavedStickersCloudIds_";

    private static final String[] LIMIT_FIELD_KEYS = {
            "maxFaveStickersCount",
            "stickersFavedLimitDefault",
            "stickersFavedLimitPremium"
    };
    private static final int[] LIMIT_FALLBACK_DEFAULTS = {5, 5, 10};

    private static final Object LOCK = new Object();
    private static final Set<Integer> SYNCED_THIS_SESSION = ConcurrentHashMap.newKeySet();
    private static final Map<Object, int[]> ORIGINAL_LIMITS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Integer, LinkedHashMap<Long, String>> LOCAL_FAVES_CACHE = new HashMap<>();
    private static final Map<Integer, Set<Long>> LAST_CLOUD_IDS_CACHE = new HashMap<>();

    private static volatile boolean loaded = false;

    private LocalFavedStickers() {}

    public static boolean isEnabled() {
        return ConfigManager.unlimitedFavedStickers != null
                && ConfigManager.unlimitedFavedStickers.isEnable();
    }

    public static void init() {
        if (!loaded) {
            loaded = true;
            try {
                hookFaveLimits();
                hookAddRecentSticker();
                registerRpcInterceptor();
            } catch (Throwable t) {
                loaded = false;
                Logger.e(t);
            }
        }
        applyLiveLimits();
    }

    static boolean isFavedStickersLimitKey(String key) {
        if (key == null) return false;
        switch (key) {
            case "stickersFavedLimitDefault":
            case "stickersFavedLimitPremium":
            case "stickers_faved_limit_default":
            case "stickers_faved_limit_premium":
                return true;
            default:
                return false;
        }
    }

    static LinkedHashMap<Long, String> parseOrderedStickerMap(String raw) {
        LinkedHashMap<Long, String> map = new LinkedHashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        String[] lines = raw.split("\n");
        for (String line : lines) {
            if (line == null || line.isEmpty()) continue;
            int sep = line.indexOf('=');
            if (sep <= 0 || sep >= line.length() - 1) continue;
            try {
                long docId = Long.parseLong(line.substring(0, sep).trim());
                String payload = line.substring(sep + 1).trim();
                if (docId != 0L && !payload.isEmpty()) {
                    map.put(docId, payload);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }

    static String serializeOrderedStickerMap(LinkedHashMap<Long, String> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Long, String> entry : map.entrySet()) {
            Long id = entry.getKey();
            String payload = entry.getValue();
            if (id == null || id == 0L || payload == null || payload.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(id).append('=').append(payload);
        }
        return sb.toString();
    }

    static LinkedHashMap<Long, String> upsertFront(
            LinkedHashMap<Long, String> existing, long docId, String b64, int maxEntries) {
        LinkedHashMap<Long, String> next = new LinkedHashMap<>();
        int cap = Math.max(1, maxEntries);
        if (docId != 0L && b64 != null && !b64.isEmpty()) {
            next.put(docId, b64);
        }
        if (existing != null) {
            for (Map.Entry<Long, String> entry : existing.entrySet()) {
                if (next.size() >= cap) break;
                Long id = entry.getKey();
                String payload = entry.getValue();
                if (id != null && id != 0L && id != docId && payload != null && !payload.isEmpty()) {
                    next.put(id, payload);
                }
            }
        }
        return next;
    }

    static LinkedHashMap<Long, String> appendMissingTail(
            LinkedHashMap<Long, String> existing,
            List<Map.Entry<Long, String>> orderedSeed,
            int maxEntries) {
        LinkedHashMap<Long, String> next = new LinkedHashMap<>();
        int cap = Math.max(1, maxEntries);
        if (existing != null) {
            for (Map.Entry<Long, String> entry : existing.entrySet()) {
                if (next.size() >= cap) break;
                Long id = entry.getKey();
                String payload = entry.getValue();
                if (id != null && id != 0L && payload != null && !payload.isEmpty()) {
                    next.put(id, payload);
                }
            }
        }
        if (orderedSeed != null) {
            for (Map.Entry<Long, String> entry : orderedSeed) {
                if (next.size() >= cap) break;
                if (entry == null) continue;
                Long id = entry.getKey();
                String payload = entry.getValue();
                if (id != null && id != 0L && payload != null && !payload.isEmpty() && !next.containsKey(id)) {
                    next.put(id, payload);
                }
            }
        }
        return next;
    }

    static boolean removeById(LinkedHashMap<Long, String> map, long docId) {
        return map != null && docId != 0L && map.remove(docId) != null;
    }

    static Set<Long> parseIdSet(String raw) {
        Set<Long> set = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty()) return set;
        for (String part : raw.split(",")) {
            String trimmed = part != null ? part.trim() : "";
            if (trimmed.isEmpty()) continue;
            try {
                long id = Long.parseLong(trimmed);
                if (id != 0L) set.add(id);
            } catch (NumberFormatException ignored) {
            }
        }
        return set;
    }

    static String serializeIdSet(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) {
            if (id == null || id == 0L) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        return sb.toString();
    }

    static LinkedHashMap<Long, String> reconcileWithServer(
            LinkedHashMap<Long, String> serverOrdered,
            LinkedHashMap<Long, String> localOrdered,
            Set<Long> lastCloudIds,
            int serverLimit,
            int maxEntries) {
        int cap = Math.max(1, maxEntries);
        LinkedHashMap<Long, String> server = serverOrdered != null ? serverOrdered : new LinkedHashMap<>();
        LinkedHashMap<Long, String> local = localOrdered != null ? localOrdered : new LinkedHashMap<>();

        Set<Long> deletedRemotely = new HashSet<>();
        if (server.size() < Math.max(0, serverLimit) && lastCloudIds != null) {
            for (Long prevCloudId : lastCloudIds) {
                if (prevCloudId != null && !server.containsKey(prevCloudId)) {
                    deletedRemotely.add(prevCloudId);
                }
            }
        }

        LinkedHashMap<Long, String> merged = new LinkedHashMap<>();
        for (Map.Entry<Long, String> entry : server.entrySet()) {
            if (merged.size() >= cap) break;
            Long id = entry.getKey();
            if (id == null || id == 0L) continue;
            String payload = entry.getValue();
            if (payload == null || payload.isEmpty()) {
                payload = local.get(id);
            }
            if (payload != null && !payload.isEmpty()) {
                merged.put(id, payload);
            }
        }
        for (Map.Entry<Long, String> entry : local.entrySet()) {
            if (merged.size() >= cap) break;
            Long id = entry.getKey();
            String payload = entry.getValue();
            if (id == null || id == 0L || payload == null || payload.isEmpty()) continue;
            if (merged.containsKey(id) || deletedRemotely.contains(id)) continue;
            merged.put(id, payload);
        }
        return merged;
    }

    private static void hookFaveLimits() {
        AppConfigIntPipeline.registerKeyResolver("local_faved_stickers", key ->
                (isEnabled() && isFavedStickersLimitKey(key)) ? UNLOCKED_FAVED_STICKERS_LIMIT : -1);

        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null || !hasAnyLimitField(mcCls)) return;
        AppConfigIntPipeline.registerLegacyControllerRefresh(LocalFavedStickers::applyLimitFieldsToInstance);
    }

    private static void applyLiveLimits() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null || !hasAnyLimitField(mcCls)) return;
        String getInstName = Obfuscate.getMethodName("MessagesController", "getInstance");
        Method getInst = ReflectHelper.findMethodExactIfExists(mcCls, getInstName, int.class);
        if (getInst == null) return;
        int maxAccounts = UserConfig.getMaxAccountCount();
        for (int account = 0; account < maxAccounts; account++) {
            try {
                Object mc = getInst.invoke(null, account);
                if (mc != null) {
                    applyLimitFieldsToInstance(mc);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void ensureAccountLimitsApplied(int account) {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null || !hasAnyLimitField(mcCls)) return;
        String getInstName = Obfuscate.getMethodName("MessagesController", "getInstance");
        Method getInst = ReflectHelper.findMethodExactIfExists(mcCls, getInstName, int.class);
        if (getInst == null) return;
        try {
            Object mc = getInst.invoke(null, account);
            if (mc != null) {
                applyLimitFieldsToInstance(mc);
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean hasAnyLimitField(Class<?> mcCls) {
        for (String key : LIMIT_FIELD_KEYS) {
            String fName = Obfuscate.getFieldName("MessagesController", key);
            if (ReflectHelper.findFieldIfExists(mcCls, fName) != null) return true;
        }
        return false;
    }

    private static void applyLimitFieldsToInstance(Object mc) {
        if (mc == null) return;
        int[] saved = ORIGINAL_LIMITS.get(mc);
        if (isEnabled()) {
            if (saved == null) {
                saved = LIMIT_FALLBACK_DEFAULTS.clone();
                for (int i = 0; i < LIMIT_FIELD_KEYS.length; i++) {
                    String fName = Obfuscate.getFieldName("MessagesController", LIMIT_FIELD_KEYS[i]);
                    Field field = ReflectHelper.findFieldIfExists(mc.getClass(), fName);
                    if (field != null) {
                        int cur = readNumericField(mc, field, saved[i]);
                        if (cur > 0 && cur < UNLOCKED_FAVED_STICKERS_LIMIT) {
                            saved[i] = cur;
                        }
                    }
                }
                ORIGINAL_LIMITS.put(mc, saved);
            }
            for (String key : LIMIT_FIELD_KEYS) {
                String fName = Obfuscate.getFieldName("MessagesController", key);
                Field field = ReflectHelper.findFieldIfExists(mc.getClass(), fName);
                if (field != null) {
                    writeNumericField(mc, field, UNLOCKED_FAVED_STICKERS_LIMIT);
                }
            }
        } else if (saved != null) {
            for (int i = 0; i < LIMIT_FIELD_KEYS.length; i++) {
                String fName = Obfuscate.getFieldName("MessagesController", LIMIT_FIELD_KEYS[i]);
                Field field = ReflectHelper.findFieldIfExists(mc.getClass(), fName);
                if (field != null) {
                    writeNumericField(mc, field, saved[i]);
                }
            }
        }
    }

    private static int readNumericField(Object target, Field field, int fallback) {
        try {
            Class<?> t = field.getType();
            if (t == int.class) return field.getInt(target);
            if (t == short.class) return field.getShort(target);
            if (t == byte.class) return field.getByte(target);
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static void writeNumericField(Object target, Field field, int value) {
        try {
            Class<?> t = field.getType();
            if (t == int.class) {
                field.setInt(target, value);
            } else if (t == short.class) {
                field.setShort(target, (short) Math.min(value, Short.MAX_VALUE));
            } else if (t == byte.class) {
                field.setByte(target, (byte) Math.min(value, Byte.MAX_VALUE));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void hookAddRecentSticker() {
        Class<?> mdcCls = ClassLoad.getClass(ClassNames.MEDIA_DATA_CONTROLLER, Utils.classLoader, false);
        Class<?> docCls = ClassLoad.getClass(ClassNames.TLRPC_DOCUMENT, Utils.classLoader, false);
        if (mdcCls == null || docCls == null) return;

        String methodName = Obfuscate.getMethodName("MediaDataController", "addRecentSticker");
        Method target = ReflectHelper.findMethodExactIfExists(
                mdcCls, methodName, int.class, Object.class, docCls, int.class, boolean.class);
        if (target == null && !"addRecentSticker".equals(methodName)) {
            target = ReflectHelper.findMethodExactIfExists(
                    mdcCls, "addRecentSticker", int.class, Object.class, docCls, int.class, boolean.class);
        }
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isEnabled() || param.args == null || param.args.length < 5) return;
                if (!(param.args[0] instanceof Integer) || (Integer) param.args[0] != TYPE_FAVE) return;
                Object doc = param.args[2];
                if (doc == null) return;
                boolean remove = Boolean.TRUE.equals(param.args[4]);

                int account = resolveMediaControllerAccount(param.thisObject);
                ensureAccountLimitsApplied(account);

                long docId = extractDocumentId(doc);
                if (docId == 0L) return;

                synchronized (LOCK) {
                    LinkedHashMap<Long, String> localMap = loadLocalFavesLocked(account);
                    if (remove) {
                        if (removeById(localMap, docId)) {
                            saveLocalFavesLocked(account, localMap);
                        }
                        Set<Long> cloudIds = loadLastCloudIdsLocked(account);
                        if (cloudIds.remove(docId)) {
                            saveLastCloudIdsLocked(account, cloudIds);
                        }
                        return;
                    }

                    List<Object> liveSnapshot = snapshotLiveFavedDocs(param.thisObject);
                    byte[] raw = TlBinaryCodec.serialize(doc);
                    String b64 = TlBinaryCodec.encodeBase64(raw);
                    if (!b64.isEmpty()) {
                        if (!liveSnapshot.isEmpty()) {
                            List<Map.Entry<Long, String>> liveSeed = serializeLiveFavedDocs(liveSnapshot);
                            if (!liveSeed.isEmpty()) {
                                localMap = appendMissingTail(localMap, liveSeed, UNLOCKED_FAVED_STICKERS_LIMIT);
                            }
                        }
                        localMap = upsertFront(localMap, docId, b64, UNLOCKED_FAVED_STICKERS_LIMIT);
                        saveLocalFavesLocked(account, localMap);
                    }
                }
            }
        });
    }

    private static void registerRpcInterceptor() {
        OutgoingRpcPipeline.register("local_faved_stickers", OutgoingRpcPipeline.PRIORITY_LOCAL_STICKERS, ctx -> {
            try {
                if (!isEnabled() || ctx.request == null) return;
                if (!matchesTl(ctx.request, ClassNames.TL_MESSAGES_GET_FAVED_STICKERS)) return;

                int account = ctx.account;
                if (!SYNCED_THIS_SESSION.contains(account)) {
                    boolean hasLocal;
                    synchronized (LOCK) {
                        hasLocal = !loadLocalFavesLocked(account).isEmpty();
                    }
                    if (hasLocal) {
                        MappedReflect.setLong(ctx.request, "TLRPC$TL_messages_getFavedStickers", "hash", 0L);
                    }
                }

                if (ctx.delegateArgIndex < 0 || ctx.delegateArgIndex >= ctx.args.length) return;
                Object origDelegate = ctx.args[ctx.delegateArgIndex];
                if (origDelegate == null) return;

                Object wrapped = createDelegateProxy(origDelegate, (proxy, method, args) -> {
                    Object response = args[0];
                    Object error = args[1];
                    if (error == null && isEnabled()
                            && matchesTl(response, ClassNames.TL_MESSAGES_FAVED_STICKERS)) {
                        ensureAccountLimitsApplied(account);
                        mergeFavedStickersResponse(account, response);
                    }
                });
                if (wrapped != null) {
                    ctx.args[ctx.delegateArgIndex] = wrapped;
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static void mergeFavedStickersResponse(int account, Object response) {
        Object stickersObj = MappedReflect.getObject(response, "TLRPC$messages_FavedStickers", "stickers");
        if (!(stickersObj instanceof List<?>)) return;
        List<Object> serverList = (List<Object>) stickersObj;

        LinkedHashMap<Long, String> serverOrdered = new LinkedHashMap<>();
        Map<Long, Object> serverDocsById = new HashMap<>();
        for (Object doc : serverList) {
            if (doc == null) continue;
            long id = extractDocumentId(doc);
            if (id == 0L || serverDocsById.containsKey(id)) continue;
            byte[] raw = TlBinaryCodec.serialize(doc);
            String b64 = TlBinaryCodec.encodeBase64(raw);
            serverOrdered.put(id, b64);
            serverDocsById.put(id, doc);
        }

        int serverLimit = TelePremium.isRealServerPremium(account)
                ? PREMIUM_SERVER_FAVE_LIMIT
                : DEFAULT_SERVER_FAVE_LIMIT;

        LinkedHashMap<Long, String> merged;
        List<Object> finalDocs = new ArrayList<>();
        synchronized (LOCK) {
            LinkedHashMap<Long, String> localMap = loadLocalFavesLocked(account);
            Set<Long> lastCloudIds = loadLastCloudIdsLocked(account);
            merged = reconcileWithServer(
                    serverOrdered, localMap, lastCloudIds, serverLimit, UNLOCKED_FAVED_STICKERS_LIMIT);

            LinkedHashMap<Long, String> validMerged = new LinkedHashMap<>();
            for (Map.Entry<Long, String> entry : merged.entrySet()) {
                long id = entry.getKey();
                String b64 = entry.getValue();
                Object liveDoc = serverDocsById.get(id);
                if (liveDoc != null) {
                    finalDocs.add(liveDoc);
                    validMerged.put(id, b64);
                    continue;
                }
                byte[] raw = TlBinaryCodec.decodeBase64(b64);
                Object decoded = TlBinaryCodec.deserialize(raw, ClassNames.TLRPC_DOCUMENT, "TLRPC$Document");
                if (decoded != null) {
                    finalDocs.add(decoded);
                    validMerged.put(id, b64);
                }
            }

            saveLocalFavesLocked(account, validMerged);
            saveLastCloudIdsLocked(account, new LinkedHashSet<>(serverOrdered.keySet()));
            SYNCED_THIS_SESSION.add(account);
        }

        if (!finalDocs.isEmpty() || !serverList.isEmpty()) {
            serverList.clear();
            serverList.addAll(finalDocs);
        }
    }

    private static List<Object> snapshotLiveFavedDocs(Object mdc) {
        if (mdc == null) return Collections.emptyList();
        Object arrObj = MappedReflect.getObject(mdc, "MediaDataController", "recentStickers");
        if (!(arrObj instanceof Object[])) return Collections.emptyList();
        Object[] buckets = (Object[]) arrObj;
        if (buckets.length <= TYPE_FAVE || !(buckets[TYPE_FAVE] instanceof List<?>)) {
            return Collections.emptyList();
        }
        return new ArrayList<>((List<?>) buckets[TYPE_FAVE]);
    }

    private static List<Map.Entry<Long, String>> serializeLiveFavedDocs(List<Object> faves) {
        List<Map.Entry<Long, String>> seed = new ArrayList<>(faves.size());
        for (Object doc : faves) {
            if (doc == null) continue;
            long id = extractDocumentId(doc);
            if (id == 0L) continue;
            byte[] raw = TlBinaryCodec.serialize(doc);
            String b64 = TlBinaryCodec.encodeBase64(raw);
            if (!b64.isEmpty()) {
                seed.add(new HashMap.SimpleImmutableEntry<>(id, b64));
            }
        }
        return seed;
    }

    private static int resolveMediaControllerAccount(Object mdc) {
        if (mdc == null) return UserConfig.getSelectedAccount();
        String mapped = Obfuscate.getFieldName("MediaDataController", "currentAccount");
        // Prefer superclass (BaseController) first so R8 field shadowing on MediaDataController cannot hijack the lookup.
        for (Class<?> c = mdc.getClass().getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
            Integer val = readIntFieldExact(c, mdc, mapped);
            if (val != null) return val;
            if (!"currentAccount".equals(mapped)) {
                val = readIntFieldExact(c, mdc, "currentAccount");
                if (val != null) return val;
            }
        }
        Integer direct = readIntFieldExact(mdc.getClass(), mdc, mapped);
        if (direct != null) return direct;
        return UserConfig.getSelectedAccount();
    }

    private static Integer readIntFieldExact(Class<?> owner, Object instance, String fieldName) {
        if (owner == null || instance == null || fieldName == null || fieldName.isEmpty()) return null;
        try {
            Field f = owner.getDeclaredField(fieldName);
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                f.setAccessible(true);
                int val = f.getInt(instance);
                if (val >= 0) return val;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static long extractDocumentId(Object doc) {
        return MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L);
    }

    private interface DelegateResponseHook {
        void onRun(Object proxy, Method method, Object[] args);
    }

    private static Object createDelegateProxy(Object origDelegate, DelegateResponseHook hook) {
        Class<?> delegateIface = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (delegateIface == null || !delegateIface.isInterface() || !delegateIface.isInstance(origDelegate)) {
            return null;
        }
        String runMethodName = Obfuscate.getMethodName("RequestDelegate", "run");
        return Proxy.newProxyInstance(
                delegateIface.getClassLoader(),
                new Class<?>[]{delegateIface},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return method.invoke(origDelegate, args);
                    }
                    if (args != null && args.length == 2
                            && (runMethodName == null || runMethodName.equals(method.getName()))) {
                        try {
                            hook.onRun(proxy, method, args);
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                    return method.invoke(origDelegate, args);
                });
    }

    private static boolean matchesTl(Object obj, String className) {
        if (obj == null || className == null) return false;
        Class<?> mapped = ClassLoad.getClass(className, Utils.classLoader, false);
        if (mapped == null || !mapped.isInstance(obj)) return false;
        String discriminator = Obfuscate.getTlDiscriminator(className);
        return discriminator == null || ClassLoad.matchesTlDiscriminator(obj, mapped, discriminator);
    }

    private static LinkedHashMap<Long, String> loadLocalFavesLocked(int account) {
        LinkedHashMap<Long, String> cached = LOCAL_FAVES_CACHE.get(account);
        if (cached != null) return new LinkedHashMap<>(cached);
        if (!ConfigPreferences.isInitialized()) return new LinkedHashMap<>();
        LinkedHashMap<Long, String> parsed = parseOrderedStickerMap(
                ConfigPreferences.getString(PREF_LOCAL_FAVES_PREFIX + account));
        LOCAL_FAVES_CACHE.put(account, new LinkedHashMap<>(parsed));
        return parsed;
    }

    private static void saveLocalFavesLocked(int account, LinkedHashMap<Long, String> map) {
        LinkedHashMap<Long, String> snapshot = map != null ? new LinkedHashMap<>(map) : new LinkedHashMap<>();
        LOCAL_FAVES_CACHE.put(account, snapshot);
        if (!ConfigPreferences.isInitialized()) return;
        final String key = PREF_LOCAL_FAVES_PREFIX + account;
        Runnable persist = () -> {
            String encoded = serializeOrderedStickerMap(snapshot);
            if (encoded.isEmpty()) {
                ConfigPreferences.remove(key);
            } else {
                ConfigPreferences.putString(key, encoded);
            }
        };
        try {
            com.magiii.televipnext.core.utils.ModuleStorage.getStorage().post(persist);
        } catch (Throwable ignored) {
            persist.run();
        }
    }

    private static Set<Long> loadLastCloudIdsLocked(int account) {
        Set<Long> cached = LAST_CLOUD_IDS_CACHE.get(account);
        if (cached != null) return new LinkedHashSet<>(cached);
        if (!ConfigPreferences.isInitialized()) return new LinkedHashSet<>();
        Set<Long> parsed = parseIdSet(ConfigPreferences.getString(PREF_LAST_CLOUD_IDS_PREFIX + account));
        LAST_CLOUD_IDS_CACHE.put(account, new LinkedHashSet<>(parsed));
        return parsed;
    }

    private static void saveLastCloudIdsLocked(int account, Set<Long> ids) {
        Set<Long> snapshot = ids != null ? new LinkedHashSet<>(ids) : new LinkedHashSet<>();
        LAST_CLOUD_IDS_CACHE.put(account, snapshot);
        if (!ConfigPreferences.isInitialized()) return;
        final String key = PREF_LAST_CLOUD_IDS_PREFIX + account;
        Runnable persist = () -> {
            String encoded = serializeIdSet(snapshot);
            if (encoded.isEmpty()) {
                ConfigPreferences.remove(key);
            } else {
                ConfigPreferences.putString(key, encoded);
            }
        };
        try {
            com.magiii.televipnext.core.utils.ModuleStorage.getStorage().post(persist);
        } catch (Throwable ignored) {
            persist.run();
        }
    }
}
