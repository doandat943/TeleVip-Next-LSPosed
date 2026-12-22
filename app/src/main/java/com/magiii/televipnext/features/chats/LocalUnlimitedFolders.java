package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.TlBinaryCodec;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class LocalUnlimitedFolders {

    static final int UNLOCKED_FOLDERS_LIMIT = 200;
    static final int UNLOCKED_CHATS_PER_FOLDER_LIMIT = 1000;
    static final int DEFAULT_SERVER_FOLDER_LIMIT = 10;
    static final int PREMIUM_SERVER_FOLDER_LIMIT = 20;
    static final int DEFAULT_SERVER_CHATS_LIMIT = 100;
    static final int PREMIUM_SERVER_CHATS_LIMIT = 200;

    private static final String PREF_EXTRA_FOLDERS_PREFIX = "LocalExtraFolders_";
    private static final String PREF_PEER_OVERFLOW_PREFIX = "LocalFolderPeerOverflow_";
    private static final String PREF_VISUAL_ORDER_PREFIX = "LocalFolderVisualOrder_";
    private static final String INPUT_PEER_CLASS = "org.telegram.tgnet.TLRPC$InputPeer";

    private static final String[] LEGACY_LIMIT_FIELD_KEYS = {
            "dialogFiltersLimitDefault",
            "dialogFiltersLimitPremium",
            "dialogFiltersChatsLimitDefault",
            "dialogFiltersChatsLimitPremium"
    };
    private static final int[] LEGACY_LIMIT_UNLOCKED_VALUES = {
            UNLOCKED_FOLDERS_LIMIT,
            UNLOCKED_FOLDERS_LIMIT,
            UNLOCKED_CHATS_PER_FOLDER_LIMIT,
            UNLOCKED_CHATS_PER_FOLDER_LIMIT
    };
    private static final int[] LEGACY_LIMIT_FALLBACK_DEFAULTS = {10, 20, 100, 200};

    private static final Object LOCK = new Object();
    private static final Map<Integer, Set<Integer>> KNOWN_CLOUD_IDS = new ConcurrentHashMap<>();
    private static final Map<Integer, List<Integer>> LAST_CLOUD_ORDER = new ConcurrentHashMap<>();
    private static final Map<Object, Integer> APP_CONFIG_LIMIT_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, int[]> LEGACY_ORIGINAL_LIMITS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean loaded = false;

    enum UpdateFolderRoute {
        CLOUD_NORMAL,
        CLOUD_WITH_OVERFLOW_FALLBACK,
        LOCAL_SAVE,
        LOCAL_DELETE
    }

    private LocalUnlimitedFolders() {}

    public static boolean isEnabled() {
        return ConfigManager.unlimitedFolders != null
                && ConfigManager.unlimitedFolders.isEnable();
    }

    public static void init() {
        if (!loaded) {
            loaded = true;
            try {
                hookFolderLimits();
                registerRpcInterceptor();
                hookProcessUpdateArray();
            } catch (Throwable t) {
                loaded = false;
                Logger.e(t);
            }
        }
        applyLiveLimits();
    }

    static int unlockedLimitForConfigKey(String key) {
        if (key == null) return 0;
        switch (key) {
            case "dialogFiltersLimitDefault":
            case "dialogFiltersLimitPremium":
            case "dialog_filters_limit_default":
            case "dialog_filters_limit_premium":
                return UNLOCKED_FOLDERS_LIMIT;
            case "dialogFiltersChatsLimitDefault":
            case "dialogFiltersChatsLimitPremium":
            case "dialog_filters_chats_limit_default":
            case "dialog_filters_chats_limit_premium":
            case "dialogFiltersPinnedLimitDefault":
            case "dialogFiltersPinnedLimitPremium":
            case "dialog_filters_pinned_limit_default":
            case "dialog_filters_pinned_limit_premium":
                return UNLOCKED_CHATS_PER_FOLDER_LIMIT;
            default:
                return 0;
        }
    }

    static UpdateFolderRoute routeFolderUpdate(
            int filterId,
            boolean isDelete,
            Set<Integer> knownCloudIds,
            Set<Integer> localFolderIds,
            int serverFolderLimit) {
        boolean isLocal = localFolderIds != null && localFolderIds.contains(filterId);
        if (isDelete) {
            return isLocal ? UpdateFolderRoute.LOCAL_DELETE : UpdateFolderRoute.CLOUD_NORMAL;
        }
        if (isLocal) {
            return UpdateFolderRoute.LOCAL_SAVE;
        }
        if (knownCloudIds != null && knownCloudIds.contains(filterId)) {
            return UpdateFolderRoute.CLOUD_NORMAL;
        }
        int cloudCount = knownCloudIds != null ? knownCloudIds.size() : 0;
        if (cloudCount >= Math.max(0, serverFolderLimit)) {
            return UpdateFolderRoute.LOCAL_SAVE;
        }
        return UpdateFolderRoute.CLOUD_WITH_OVERFLOW_FALLBACK;
    }

    static int allocateFreeFolderId(Set<Integer> usedIds) {
        Set<Integer> used = usedIds != null ? usedIds : Collections.emptySet();
        for (int candidate = 2; candidate <= 255; candidate++) {
            if (!used.contains(candidate)) return candidate;
        }
        for (int candidate = 256; candidate <= 10_000; candidate++) {
            if (!used.contains(candidate)) return candidate;
        }
        return 10_001;
    }

    static Map<Integer, Integer> planCollisionReassignments(
            Set<Integer> cloudIds, Set<Integer> localIds) {
        if (cloudIds == null || cloudIds.isEmpty() || localIds == null || localIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Integer> used = new HashSet<>(cloudIds);
        used.addAll(localIds);
        Map<Integer, Integer> reassignments = new LinkedHashMap<>();
        List<Integer> sortedLocal = new ArrayList<>(localIds);
        Collections.sort(sortedLocal);
        for (Integer id : sortedLocal) {
            if (id != null && cloudIds.contains(id)) {
                int nextId = allocateFreeFolderId(used);
                used.add(nextId);
                reassignments.put(id, nextId);
            }
        }
        return reassignments;
    }

    static List<Integer> stripLocalIdsFromOrder(List<Integer> visualOrder, Set<Integer> localIds) {
        List<Integer> result = new ArrayList<>();
        if (visualOrder == null || visualOrder.isEmpty()) return result;
        Set<Integer> local = localIds != null ? localIds : Collections.emptySet();
        for (Integer id : visualOrder) {
            if (id != null && !local.contains(id) && !result.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    static List<Integer> mergeLocalIdsIntoOrder(
            List<Integer> serverOrder,
            List<Integer> savedVisualOrder,
            Set<Integer> localIds) {
        List<Integer> result = new ArrayList<>();
        if (serverOrder != null) {
            for (Integer id : serverOrder) {
                if (id != null && !result.contains(id)) result.add(id);
            }
        }
        if (localIds == null || localIds.isEmpty()) return result;

        List<Integer> orderedLocals = new ArrayList<>();
        if (savedVisualOrder != null) {
            for (Integer id : savedVisualOrder) {
                if (id != null && localIds.contains(id) && !orderedLocals.contains(id)) {
                    orderedLocals.add(id);
                }
            }
        }
        List<Integer> remainingLocals = new ArrayList<>(localIds);
        Collections.sort(remainingLocals);
        for (Integer id : remainingLocals) {
            if (id != null && !orderedLocals.contains(id)) {
                orderedLocals.add(id);
            }
        }

        if (savedVisualOrder == null || savedVisualOrder.isEmpty()) {
            for (Integer id : orderedLocals) {
                if (!result.contains(id)) result.add(id);
            }
            return result;
        }

        for (Integer localId : orderedLocals) {
            if (result.contains(localId)) continue;
            int visIdx = savedVisualOrder.indexOf(localId);
            int insertAt = -1;
            if (visIdx >= 0) {
                for (int prev = visIdx - 1; prev >= 0; prev--) {
                    int pos = result.indexOf(savedVisualOrder.get(prev));
                    if (pos >= 0) {
                        insertAt = pos + 1;
                        break;
                    }
                }
                if (insertAt < 0) {
                    for (int next = visIdx + 1; next < savedVisualOrder.size(); next++) {
                        int pos = result.indexOf(savedVisualOrder.get(next));
                        if (pos >= 0) {
                            insertAt = pos;
                            break;
                        }
                    }
                }
            }
            if (insertAt >= 0 && insertAt <= result.size()) {
                result.add(insertAt, localId);
            } else {
                result.add(localId);
            }
        }
        return result;
    }

    static List<Object> splitPeerOverflow(List<Object> fullList, int limit) {
        if (fullList == null || limit < 0 || fullList.size() <= limit) {
            return Collections.emptyList();
        }
        List<Object> overflow = new ArrayList<>(fullList.subList(limit, fullList.size()));
        fullList.subList(limit, fullList.size()).clear();
        return overflow;
    }

    static String encodeOverflowTriple(String pinnedB64, String includeB64, String excludeB64) {
        String p = pinnedB64 != null ? pinnedB64 : "";
        String i = includeB64 != null ? includeB64 : "";
        String e = excludeB64 != null ? excludeB64 : "";
        if (p.isEmpty() && i.isEmpty() && e.isEmpty()) return null;
        return p + "|" + i + "|" + e;
    }

    static String[] decodeOverflowTriple(String encoded) {
        if (encoded == null || encoded.isEmpty()) return null;
        String[] parts = encoded.split("\\|", -1);
        if (parts.length != 3) return null;
        if (parts[0].isEmpty() && parts[1].isEmpty() && parts[2].isEmpty()) return null;
        return parts;
    }

    static Map<Integer, String> parseIdPayloadMap(String raw) {
        Map<Integer, String> map = new TreeMap<>();
        if (raw == null || raw.isEmpty()) return map;
        String[] lines = raw.split("\n");
        for (String line : lines) {
            if (line == null || line.isEmpty()) continue;
            int eq = line.indexOf('=');
            if (eq <= 0 || eq >= line.length() - 1) continue;
            try {
                int id = Integer.parseInt(line.substring(0, eq).trim());
                String payload = line.substring(eq + 1).trim();
                if (id > 0 && !payload.isEmpty()) {
                    map.put(id, payload);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }

    static String serializeIdPayloadMap(Map<Integer, String> map) {
        if (map == null || map.isEmpty()) return "";
        Map<Integer, String> sorted = new TreeMap<>();
        for (Map.Entry<Integer, String> e : map.entrySet()) {
            if (e.getKey() != null && e.getKey() > 0 && e.getValue() != null && !e.getValue().isEmpty()) {
                sorted.put(e.getKey(), e.getValue());
            }
        }
        if (sorted.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, String> e : sorted.entrySet()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    static List<Integer> parseIntList(String raw) {
        List<Integer> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        Set<Integer> seen = new HashSet<>();
        for (String part : raw.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            try {
                int val = Integer.parseInt(t);
                if (val >= 0 && seen.add(val)) {
                    out.add(val);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static String serializeIntList(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        Set<Integer> seen = new HashSet<>();
        for (Integer id : ids) {
            if (id == null || id < 0 || !seen.add(id)) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        return sb.toString();
    }

    static boolean isFoldersTooMuchError(String errText) {
        if (errText == null || errText.isEmpty()) return false;
        String upper = errText.toUpperCase(Locale.ROOT);
        return upper.contains("DIALOG_FILTERS_TOO_MUCH") || upper.contains("FILTERS_TOO_MUCH");
    }

    static <T> void reorderFilterListByIds(
            List<T> filters, Function<T, Integer> idExtractor, List<Integer> desiredOrder) {
        if (filters == null || filters.size() < 2 || desiredOrder == null || desiredOrder.isEmpty()) {
            return;
        }
        Map<Integer, T> byId = new HashMap<>(filters.size());
        List<T> unmapped = new ArrayList<>();
        for (T item : filters) {
            Integer id = item != null ? idExtractor.apply(item) : null;
            if (id != null && !byId.containsKey(id)) {
                byId.put(id, item);
            } else {
                unmapped.add(item);
            }
        }
        List<T> reordered = new ArrayList<>(filters.size());
        Set<Integer> placed = new HashSet<>();
        for (Integer id : desiredOrder) {
            T found = byId.get(id);
            if (found != null && placed.add(id)) {
                reordered.add(found);
            }
        }
        for (T item : filters) {
            Integer id = item != null ? idExtractor.apply(item) : null;
            if (id != null && placed.add(id)) {
                reordered.add(item);
            }
        }
        reordered.addAll(unmapped);
        filters.clear();
        filters.addAll(reordered);
    }

    private static void hookFolderLimits() {
        Class<?> intCfgCls = ClassLoad.getClass(ClassNames.APP_CONFIG_INT, Utils.classLoader, false);
        String getMeth = Obfuscate.getMethodName("AppConfigInt", "get");
        String getKeyMeth = Obfuscate.getMethodName("AppConfigInt", "getKey");
        if (intCfgCls != null && getMeth != null) {
            Method m = findZeroArgIntMethod(intCfgCls, getMeth);
            if (m != null) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isEnabled() || param.thisObject == null) return;
                        int unlocked = resolveConfigUnlockedLimit(param.thisObject, getKeyMeth);
                        if (unlocked > 0) {
                            param.setResult(unlocked);
                        }
                    }
                });
            }
        }

        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null || !hasAnyLegacyLimitField(mcCls)) return;

        for (Constructor<?> ctor : mcCls.getDeclaredConstructors()) {
            HMethod.hookConstructor(ctor, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    applyLimitFieldsToInstance(param.thisObject);
                }
            });
        }
        String applyAppCfg = Obfuscate.getMethodName("MessagesController", "applyAppConfig");
        if (applyAppCfg != null && !applyAppCfg.isEmpty()) {
            for (Method m : mcCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                        || !applyAppCfg.equals(m.getName())) {
                    continue;
                }
                int pc = m.getParameterCount();
                if (pc == 0 || (pc == 1 && !m.getParameterTypes()[0].isPrimitive())) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            applyLimitFieldsToInstance(param.thisObject);
                        }
                    });
                }
            }
        }
    }

    private static void applyLiveLimits() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null || !hasAnyLegacyLimitField(mcCls)) return;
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

    private static boolean hasAnyLegacyLimitField(Class<?> mcCls) {
        for (String key : LEGACY_LIMIT_FIELD_KEYS) {
            String fName = Obfuscate.getFieldName("MessagesController", key);
            if (ReflectHelper.findFieldIfExists(mcCls, fName) != null) return true;
        }
        return false;
    }

    private static void applyLimitFieldsToInstance(Object mc) {
        if (mc == null) return;
        int[] saved = LEGACY_ORIGINAL_LIMITS.get(mc);
        if (isEnabled()) {
            if (saved == null) {
                saved = LEGACY_LIMIT_FALLBACK_DEFAULTS.clone();
                for (int i = 0; i < LEGACY_LIMIT_FIELD_KEYS.length; i++) {
                    String fName = Obfuscate.getFieldName("MessagesController", LEGACY_LIMIT_FIELD_KEYS[i]);
                    if (ReflectHelper.findFieldIfExists(mc.getClass(), fName) != null) {
                        int cur = ReflectHelper.getIntField(mc, fName);
                        if (cur > 0 && cur < LEGACY_LIMIT_UNLOCKED_VALUES[i]) {
                            saved[i] = cur;
                        }
                    }
                }
                LEGACY_ORIGINAL_LIMITS.put(mc, saved);
            }
            for (int i = 0; i < LEGACY_LIMIT_FIELD_KEYS.length; i++) {
                String fName = Obfuscate.getFieldName("MessagesController", LEGACY_LIMIT_FIELD_KEYS[i]);
                if (ReflectHelper.findFieldIfExists(mc.getClass(), fName) != null) {
                    ReflectHelper.setIntField(mc, fName, LEGACY_LIMIT_UNLOCKED_VALUES[i]);
                }
            }
        } else if (saved != null) {
            for (int i = 0; i < LEGACY_LIMIT_FIELD_KEYS.length; i++) {
                String fName = Obfuscate.getFieldName("MessagesController", LEGACY_LIMIT_FIELD_KEYS[i]);
                if (ReflectHelper.findFieldIfExists(mc.getClass(), fName) != null) {
                    ReflectHelper.setIntField(mc, fName, saved[i]);
                }
            }
        }
    }

    private static int resolveConfigUnlockedLimit(Object instance, String getKeyMeth) {
        Integer cached = APP_CONFIG_LIMIT_CACHE.get(instance);
        if (cached != null) return cached;

        int limit = 0;
        boolean keyResolved = false;
        try {
            if (getKeyMeth != null) {
                Object keyObj = ReflectHelper.callMethod(instance, getKeyMeth);
                if (keyObj instanceof String) {
                    keyResolved = true;
                    limit = unlockedLimitForConfigKey((String) keyObj);
                }
            }
            if (!keyResolved) {
                for (Class<?> c = instance.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                            f.setAccessible(true);
                            Object val = f.get(instance);
                            if (val instanceof String) {
                                int candidate = unlockedLimitForConfigKey((String) val);
                                if (candidate > 0) {
                                    limit = candidate;
                                    break;
                                }
                            }
                        }
                    }
                    if (limit > 0) break;
                }
            }
        } catch (Throwable ignored) {
        }
        APP_CONFIG_LIMIT_CACHE.put(instance, limit);
        return limit;
    }

    private static Method findZeroArgIntMethod(Class<?> cls, String name) {
        for (Method m : cls.getDeclaredMethods()) {
            int mods = m.getModifiers();
            if (!Modifier.isStatic(mods) && !Modifier.isAbstract(mods) && name.equals(m.getName())
                    && m.getParameterCount() == 0 && m.getReturnType() == int.class) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static void registerRpcInterceptor() {
        OutgoingRpcPipeline.register("local_unlimited_folders", OutgoingRpcPipeline.PRIORITY_LOCAL_FOLDERS, ctx -> {
            try {
                if (!isEnabled() || ctx.request == null) return;
                Object req = ctx.request;

                if (matchesTl(req, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTER)) {
                    handleOutgoingUpdateDialogFilter(ctx, req);
                    return;
                }

                if (matchesTl(req, ClassNames.TL_MESSAGES_UPDATE_DIALOG_FILTERS_ORDER)) {
                    handleOutgoingUpdateFiltersOrder(ctx, req);
                    return;
                }

                if (matchesTl(req, ClassNames.TL_MESSAGES_GET_DIALOG_FILTERS)) {
                    Object origDelegate = ctx.getDelegate();
                    if (origDelegate != null) {
                        Object wrapped = wrapGetDialogFiltersDelegate(origDelegate, ctx.account);
                        if (wrapped != null) {
                            ctx.setDelegate(wrapped);
                        }
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static void handleOutgoingUpdateDialogFilter(OutgoingRpcPipeline.RpcContext ctx, Object req) {
        int id = MappedReflect.getInt(req, "TLRPC$TL_messages_updateDialogFilter", "id", 0);
        if (id <= 0) return;

        Object tlFilter = MappedReflect.getObject(req, "TLRPC$TL_messages_updateDialogFilter", "filter");
        boolean isDelete = (tlFilter == null);
        if (!isDelete && !matchesTl(tlFilter, ClassNames.TL_DIALOG_FILTER)) {
            return;
        }

        int serverFolderLimit = getServerFolderLimit(ctx.account);
        int serverChatsLimit = getServerChatsLimit(ctx.account);
        UpdateFolderRoute route;
        synchronized (LOCK) {
            Map<Integer, String> localFolders = loadLocalFoldersLocked(ctx.account);
            Set<Integer> knownCloud = KNOWN_CLOUD_IDS.computeIfAbsent(ctx.account, k -> new HashSet<>());
            route = routeFolderUpdate(id, isDelete, knownCloud, localFolders.keySet(), serverFolderLimit);

            if (route == UpdateFolderRoute.LOCAL_DELETE) {
                localFolders.remove(id);
                saveLocalFoldersLocked(ctx.account, localFolders);
                removePeerOverflowLocked(ctx.account, id);
                removeIdFromVisualOrderLocked(ctx.account, id);
                PrivacyShieldHooks.deliverSyntheticBoolTrue(ctx.getDelegate());
                ctx.cancelWithSyntheticId();
                return;
            }

            if (route == UpdateFolderRoute.LOCAL_SAVE) {
                byte[] bytes = TlBinaryCodec.serialize(tlFilter);
                if (bytes != null && bytes.length > 0) {
                    localFolders.put(id, TlBinaryCodec.encodeBase64(bytes));
                    saveLocalFoldersLocked(ctx.account, localFolders);
                    removePeerOverflowLocked(ctx.account, id);
                    PrivacyShieldHooks.deliverSyntheticBoolTrue(ctx.getDelegate());
                    ctx.cancelWithSyntheticId();
                }
                return;
            }

            if (isDelete) {
                knownCloud.remove(id);
                removePeerOverflowLocked(ctx.account, id);
                removeIdFromVisualOrderLocked(ctx.account, id);
                return;
            }

            knownCloud.add(id);
        }

        byte[] fullFilterSnapshot = route == UpdateFolderRoute.CLOUD_WITH_OVERFLOW_FALLBACK
                ? TlBinaryCodec.serialize(tlFilter)
                : null;
        extractAndSavePeerOverflow(ctx.account, id, tlFilter, serverChatsLimit);

        if (route == UpdateFolderRoute.CLOUD_WITH_OVERFLOW_FALLBACK
                && fullFilterSnapshot != null && ctx.getDelegate() != null) {
            Object wrapped = wrapCreateFilterOverflowFallbackDelegate(
                    ctx.getDelegate(), ctx.account, id, fullFilterSnapshot);
            if (wrapped != null) {
                ctx.setDelegate(wrapped);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void handleOutgoingUpdateFiltersOrder(OutgoingRpcPipeline.RpcContext ctx, Object req) {
        Object orderObj = MappedReflect.getObject(req, "TLRPC$TL_messages_updateDialogFiltersOrder", "order");
        if (!(orderObj instanceof List<?>)) return;
        List<Integer> orderList = (List<Integer>) orderObj;

        synchronized (LOCK) {
            Map<Integer, String> localFolders = loadLocalFoldersLocked(ctx.account);
            if (localFolders.isEmpty()) {
                LAST_CLOUD_ORDER.put(ctx.account, new ArrayList<>(orderList));
                return;
            }
            saveVisualOrderLocked(ctx.account, new ArrayList<>(orderList));
            List<Integer> cloudOnly = stripLocalIdsFromOrder(orderList, localFolders.keySet());
            List<Integer> lastCloud = LAST_CLOUD_ORDER.get(ctx.account);
            LAST_CLOUD_ORDER.put(ctx.account, new ArrayList<>(cloudOnly));
            if (cloudOnly.isEmpty() || (lastCloud != null && cloudOnly.equals(lastCloud))) {
                PrivacyShieldHooks.deliverSyntheticBoolTrue(ctx.getDelegate());
                ctx.cancelWithSyntheticId();
                return;
            }
            orderList.clear();
            orderList.addAll(cloudOnly);
        }
    }

    private static Object wrapCreateFilterOverflowFallbackDelegate(
            Object origDelegate, int account, int filterId, byte[] fullFilterSnapshot) {
        return createDelegateProxy(origDelegate, (proxy, method, args) -> {
            Object err = args[1];
            if (err != null && isEnabled()) {
                String errText = MappedReflect.getString(err, "TL_error", "text");
                if (isFoldersTooMuchError(errText)) {
                    synchronized (LOCK) {
                        Set<Integer> knownCloud = KNOWN_CLOUD_IDS.get(account);
                        if (knownCloud != null) knownCloud.remove(filterId);
                        Map<Integer, String> localFolders = loadLocalFoldersLocked(account);
                        localFolders.put(filterId, TlBinaryCodec.encodeBase64(fullFilterSnapshot));
                        saveLocalFoldersLocked(account, localFolders);
                        removePeerOverflowLocked(account, filterId);
                    }
                    Object boolTrue = ClassLoad.newTlInstance(ClassNames.TL_BOOL_TRUE);
                    if (boolTrue != null) {
                        args[0] = boolTrue;
                        args[1] = null;
                    }
                }
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static Object wrapGetDialogFiltersDelegate(Object origDelegate, int account) {
        return createDelegateProxy(origDelegate, (proxy, method, args) -> {
            Object response = args[0];
            if (response == null || !isEnabled()
                    || !matchesTl(response, ClassNames.TL_MESSAGES_DIALOG_FILTERS)) {
                return;
            }
            Object filtersObj = MappedReflect.getObject(response, "TLRPC$TL_messages_dialogFilters", "filters");
            if (!(filtersObj instanceof List<?>)) return;
            List<Object> filters = (List<Object>) filtersObj;

            Set<Integer> cloudIds = new LinkedHashSet<>();
            List<Integer> serverOrder = new ArrayList<>();
            for (Object f : filters) {
                int fid = extractFilterId(f);
                if (fid >= 0) serverOrder.add(fid);
                if (fid > 0) cloudIds.add(fid);
            }

            Map<Integer, String> localFoldersSnapshot;
            Map<Integer, String> overflowSnapshot;
            List<Integer> visualOrderSnapshot;
            synchronized (LOCK) {
                KNOWN_CLOUD_IDS.put(account, new HashSet<>(cloudIds));
                LAST_CLOUD_ORDER.put(account, new ArrayList<>(serverOrder));

                Map<Integer, String> localFolders = loadLocalFoldersLocked(account);
                Map<Integer, Integer> reassignments = planCollisionReassignments(cloudIds, localFolders.keySet());
                if (!reassignments.isEmpty()) {
                    applyLocalFolderReassignmentsLocked(account, localFolders, reassignments);
                }
                localFoldersSnapshot = new TreeMap<>(localFolders);
                overflowSnapshot = loadPeerOverflowLocked(account);
                visualOrderSnapshot = loadVisualOrderLocked(account);
            }

            if (!overflowSnapshot.isEmpty()) {
                for (Object f : filters) {
                    int fid = extractFilterId(f);
                    if (fid > 0 && overflowSnapshot.containsKey(fid)) {
                        applyPeerOverflowToFilter(f, overflowSnapshot.get(fid));
                    }
                }
            }

            if (localFoldersSnapshot.isEmpty()) return;

            for (Map.Entry<Integer, String> e : localFoldersSnapshot.entrySet()) {
                Object deserialized = deserializeLocalFilter(e.getValue(), e.getKey());
                if (deserialized != null) {
                    filters.add(deserialized);
                }
            }

            if (!visualOrderSnapshot.isEmpty()) {
                List<Integer> desiredOrder = mergeLocalIdsIntoOrder(
                        serverOrder, visualOrderSnapshot, localFoldersSnapshot.keySet());
                reorderFilterListByIds(filters, LocalUnlimitedFolders::extractFilterId, desiredOrder);
            }
        });
    }

    private static void hookProcessUpdateArray() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;
        String mapped = Obfuscate.getMethodName("MessagesController", "processUpdateArray");
        Method target = mapped != null
                ? ReflectHelper.findMethodExactIfExists(
                        mcCls, mapped, ArrayList.class, ArrayList.class, ArrayList.class, boolean.class, int.class)
                : null;
        if (target == null && !"processUpdateArray".equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(
                    mcCls, "processUpdateArray",
                    ArrayList.class, ArrayList.class, ArrayList.class, boolean.class, int.class);
        }
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            @SuppressWarnings("unchecked")
            protected void beforeMethod(MethodHookParam param) {
                try {
                    if (!isEnabled() || param.args == null || param.args.length < 1
                            || !(param.args[0] instanceof List<?>)) {
                        return;
                    }
                    int account = param.thisObject != null
                            ? MappedReflect.getInt(
                                    param.thisObject, "BaseController", "currentAccount",
                                    UserConfig.getSelectedAccount())
                            : UserConfig.getSelectedAccount();

                    for (Object upd : (List<?>) param.args[0]) {
                        if (matchesTl(upd, ClassNames.TL_UPDATE_DIALOG_FILTER)) {
                            int id = MappedReflect.getInt(upd, "TLRPC$TL_updateDialogFilter", "id", 0);
                            Object tlFilter = MappedReflect.getObject(upd, "TLRPC$TL_updateDialogFilter", "filter");
                            if (id <= 0) continue;
                            String overflowEncoded = null;
                            synchronized (LOCK) {
                                Set<Integer> knownCloud = KNOWN_CLOUD_IDS.computeIfAbsent(account, k -> new HashSet<>());
                                if (tlFilter == null) {
                                    knownCloud.remove(id);
                                    removePeerOverflowLocked(account, id);
                                } else {
                                    knownCloud.add(id);
                                    overflowEncoded = loadPeerOverflowLocked(account).get(id);
                                }
                            }
                            if (tlFilter != null && overflowEncoded != null) {
                                applyPeerOverflowToFilter(tlFilter, overflowEncoded);
                            }
                        } else if (matchesTl(upd, ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER)) {
                            Object orderObj = MappedReflect.getObject(upd, "TLRPC$TL_updateDialogFilterOrder", "order");
                            if (!(orderObj instanceof List<?>)) continue;
                            List<Integer> orderList = (List<Integer>) orderObj;
                            synchronized (LOCK) {
                                Map<Integer, String> localFolders = loadLocalFoldersLocked(account);
                                if (localFolders.isEmpty()) continue;
                                LAST_CLOUD_ORDER.put(account, new ArrayList<>(orderList));
                                List<Integer> visualOrder = loadVisualOrderLocked(account);
                                List<Integer> merged = mergeLocalIdsIntoOrder(
                                        orderList, visualOrder, localFolders.keySet());
                                orderList.clear();
                                orderList.addAll(merged);
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static void extractAndSavePeerOverflow(int account, int filterId, Object tlFilter, int serverChatsLimit) {
        List<Object> pinned = getFilterPeerList(tlFilter, "pinned_peers");
        List<Object> include = getFilterPeerList(tlFilter, "include_peers");
        List<Object> exclude = getFilterPeerList(tlFilter, "exclude_peers");

        List<Object> pinnedOver = splitPeerOverflow(pinned, serverChatsLimit);
        List<Object> includeOver = splitPeerOverflow(include, serverChatsLimit);
        List<Object> excludeOver = splitPeerOverflow(exclude, serverChatsLimit);

        String pB64 = pinnedOver.isEmpty() ? "" : TlBinaryCodec.encodeBase64(TlBinaryCodec.serializeList(pinnedOver));
        String iB64 = includeOver.isEmpty() ? "" : TlBinaryCodec.encodeBase64(TlBinaryCodec.serializeList(includeOver));
        String eB64 = excludeOver.isEmpty() ? "" : TlBinaryCodec.encodeBase64(TlBinaryCodec.serializeList(excludeOver));
        String encoded = encodeOverflowTriple(pB64, iB64, eB64);

        synchronized (LOCK) {
            Map<Integer, String> map = loadPeerOverflowLocked(account);
            if (encoded == null) {
                if (map.remove(filterId) != null) {
                    savePeerOverflowLocked(account, map);
                }
            } else {
                map.put(filterId, encoded);
                savePeerOverflowLocked(account, map);
            }
        }
    }

    private static void applyPeerOverflowToFilter(Object tlFilter, String encodedTriple) {
        if (tlFilter == null || encodedTriple == null) return;
        String[] parts = decodeOverflowTriple(encodedTriple);
        if (parts == null) return;
        appendDecodedPeers(getFilterPeerList(tlFilter, "pinned_peers"), parts[0]);
        appendDecodedPeers(getFilterPeerList(tlFilter, "include_peers"), parts[1]);
        appendDecodedPeers(getFilterPeerList(tlFilter, "exclude_peers"), parts[2]);
    }

    private static void appendDecodedPeers(List<Object> target, String base64) {
        if (target == null || base64 == null || base64.isEmpty()) return;
        byte[] raw = TlBinaryCodec.decodeBase64(base64);
        if (raw == null || raw.length < 4) return;
        List<Object> extra = TlBinaryCodec.deserializeList(raw, INPUT_PEER_CLASS, "TLRPC$InputPeer");
        if (extra.isEmpty()) return;

        Set<Long> existingIds = new HashSet<>(target.size());
        for (Object p : target) {
            long pid = extractInputPeerId(p);
            if (pid != 0L) existingIds.add(pid);
        }
        for (Object p : extra) {
            long pid = extractInputPeerId(p);
            if (pid == 0L || existingIds.add(pid)) {
                target.add(p);
            }
        }
    }

    private static long extractInputPeerId(Object peer) {
        if (peer == null) return 0L;
        long uid = MappedReflect.getLong(peer, "TLRPC$InputPeer", "user_id", 0L);
        if (uid != 0L) return uid;
        long cid = MappedReflect.getLong(peer, "TLRPC$InputPeer", "chat_id", 0L);
        if (cid != 0L) return -cid;
        long chId = MappedReflect.getLong(peer, "TLRPC$InputPeer", "channel_id", 0L);
        return chId != 0L ? -chId : 0L;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> getFilterPeerList(Object tlFilter, String fieldName) {
        Object val = MappedReflect.getObject(tlFilter, "TLRPC$DialogFilter", fieldName);
        return val instanceof List<?> ? (List<Object>) val : null;
    }

    private static Object deserializeLocalFilter(String base64, int expectedId) {
        byte[] raw = TlBinaryCodec.decodeBase64(base64);
        if (raw == null || raw.length < 4) return null;
        Object obj = TlBinaryCodec.deserialize(raw, ClassNames.TL_DIALOG_FILTER_BASE, "TLRPC$DialogFilter");
        if (obj == null) {
            obj = TlBinaryCodec.deserializeConcrete(raw, ClassNames.TL_DIALOG_FILTER);
        }
        if (obj != null && expectedId > 0) {
            MappedReflect.setInt(obj, "TLRPC$DialogFilter", "id", expectedId);
        }
        return obj;
    }

    private static void applyLocalFolderReassignmentsLocked(
            int account, Map<Integer, String> localFolders, Map<Integer, Integer> reassignments) {
        List<Integer> visualOrder = loadVisualOrderLocked(account);
        for (Map.Entry<Integer, Integer> e : reassignments.entrySet()) {
            int oldId = e.getKey();
            int newId = e.getValue();
            String b64 = localFolders.remove(oldId);
            if (b64 == null) continue;
            Object obj = deserializeLocalFilter(b64, newId);
            byte[] reencoded = obj != null ? TlBinaryCodec.serialize(obj) : null;
            localFolders.put(newId, reencoded != null ? TlBinaryCodec.encodeBase64(reencoded) : b64);
            int idx = visualOrder.indexOf(oldId);
            if (idx >= 0) {
                visualOrder.set(idx, newId);
            }
        }
        saveLocalFoldersLocked(account, localFolders);
        if (!visualOrder.isEmpty()) {
            saveVisualOrderLocked(account, visualOrder);
        }
    }

    private static int extractFilterId(Object tlFilter) {
        if (tlFilter == null) return -1;
        if (matchesTl(tlFilter, ClassNames.TL_DIALOG_FILTER_DEFAULT)) return 0;
        if (matchesTl(tlFilter, ClassNames.TL_DIALOG_FILTER)
                || matchesTl(tlFilter, ClassNames.TL_DIALOG_FILTER_CHATLIST)) {
            return MappedReflect.getInt(tlFilter, "TLRPC$DialogFilter", "id", -1);
        }
        return -1;
    }

    private static int getServerFolderLimit(int account) {
        return TelePremium.isRealServerPremium(account)
                ? PREMIUM_SERVER_FOLDER_LIMIT
                : DEFAULT_SERVER_FOLDER_LIMIT;
    }

    private static int getServerChatsLimit(int account) {
        return TelePremium.isRealServerPremium(account)
                ? PREMIUM_SERVER_CHATS_LIMIT
                : DEFAULT_SERVER_CHATS_LIMIT;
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

    private static Map<Integer, String> loadLocalFoldersLocked(int account) {
        if (!ConfigPreferences.isInitialized()) return new TreeMap<>();
        return parseIdPayloadMap(ConfigPreferences.getString(PREF_EXTRA_FOLDERS_PREFIX + account));
    }

    private static void saveLocalFoldersLocked(int account, Map<Integer, String> map) {
        if (!ConfigPreferences.isInitialized()) return;
        String key = PREF_EXTRA_FOLDERS_PREFIX + account;
        String encoded = serializeIdPayloadMap(map);
        if (encoded.isEmpty()) {
            ConfigPreferences.remove(key);
        } else {
            ConfigPreferences.putString(key, encoded);
        }
    }

    private static Map<Integer, String> loadPeerOverflowLocked(int account) {
        if (!ConfigPreferences.isInitialized()) return new TreeMap<>();
        return parseIdPayloadMap(ConfigPreferences.getString(PREF_PEER_OVERFLOW_PREFIX + account));
    }

    private static void savePeerOverflowLocked(int account, Map<Integer, String> map) {
        if (!ConfigPreferences.isInitialized()) return;
        String key = PREF_PEER_OVERFLOW_PREFIX + account;
        String encoded = serializeIdPayloadMap(map);
        if (encoded.isEmpty()) {
            ConfigPreferences.remove(key);
        } else {
            ConfigPreferences.putString(key, encoded);
        }
    }

    private static void removePeerOverflowLocked(int account, int filterId) {
        Map<Integer, String> map = loadPeerOverflowLocked(account);
        if (map.remove(filterId) != null) {
            savePeerOverflowLocked(account, map);
        }
    }

    private static List<Integer> loadVisualOrderLocked(int account) {
        if (!ConfigPreferences.isInitialized()) return new ArrayList<>();
        return parseIntList(ConfigPreferences.getString(PREF_VISUAL_ORDER_PREFIX + account));
    }

    private static void saveVisualOrderLocked(int account, List<Integer> order) {
        if (!ConfigPreferences.isInitialized()) return;
        String key = PREF_VISUAL_ORDER_PREFIX + account;
        String encoded = serializeIntList(order);
        if (encoded.isEmpty()) {
            ConfigPreferences.remove(key);
        } else {
            ConfigPreferences.putString(key, encoded);
        }
    }

    private static void removeIdFromVisualOrderLocked(int account, int filterId) {
        List<Integer> order = loadVisualOrderLocked(account);
        if (order.remove(Integer.valueOf(filterId))) {
            saveVisualOrderLocked(account, order);
        }
    }
}
