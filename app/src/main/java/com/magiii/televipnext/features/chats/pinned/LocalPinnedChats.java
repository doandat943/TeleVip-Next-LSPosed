package com.magiii.televipnext.features.chats.pinned;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLitePreparedStatement;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.AppConfigIntPipeline;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unlocks Telegram's 5-chat main list pin cap locally while preserving Cloud Pin sync:
 * the top N pinned dialogs (5 for non-Premium, 10 for real server Premium) remain synced with
 * Telegram's servers, and overflow pins (#6+ / #11+) persist locally across restarts and updates.
 */
public final class LocalPinnedChats {

    static final int UNLOCKED_PIN_LIMIT = 1000;
    static final int CLOUD_PIN_BASE = 100_000;
    static final int FOLDER_MAIN = 0;
    static final int FOLDER_ARCHIVED = 1;
    static final int DEFAULT_SERVER_PIN_LIMIT = 5;
    static final int PREMIUM_SERVER_PIN_LIMIT = 10;
    static final int DEFAULT_ARCHIVED_SERVER_PIN_LIMIT = 100;
    static final int PREMIUM_ARCHIVED_SERVER_PIN_LIMIT = 200;

    private static final String PREF_KEY_PREFIX = "LocalPinnedDialogIds_";
    private static final String EXTRA_PIN_PLAN = "tv_local_pin_plan";
    private static final String EXTRA_REORDER_PLAN = "tv_local_reorder_plan";
    private static final String EXTRA_FROM_USER = "tv_local_pin_from_user";
    private static final String EXTRA_DID = "tv_local_pin_did";
    private static final String EXTRA_FOLDER_ID = "tv_local_pin_folder_id";
    private static final String EXTRA_CALLER_KIND = "tv_local_pin_caller_kind";
    private static final String EXTRA_RESTORED_PUT_PINS = "tv_local_put_restored_pins";

    static final Object LOCK = new Object();
    static final ThreadLocal<Boolean> SUPPRESS_TOGGLE_PIN_RPC = new ThreadLocal<>();
    static final ThreadLocal<Boolean> SUPPRESS_REORDER_PIN_RPC = new ThreadLocal<>();
    static final ThreadLocal<Boolean> IN_INTERNAL_SORT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_USER_PIN_DIALOG = new ThreadLocal<>();

    static final Map<Long, List<Long>> LAST_CLOUD_ORDER = new ConcurrentHashMap<>();
    private static final Map<Long, List<Long>> LOCAL_EXTRA_PINS_CACHE = new HashMap<>();
    private static final Set<Long> CLOUD_DIRTY_SCOPES = ConcurrentHashMap.newKeySet();
    private static final Map<Object, int[]> LEGACY_ORIGINAL_LIMITS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean loaded = false;

    enum PinCallerKind {
        USER_DIRECT,
        USER_BATCHED_UI,
        SERVER_OR_REPLAY
    }

    enum RpcAction {
        NORMAL_RPC,
        SUPPRESS_RPC,
        REORDER_CLOUD_RPC
    }

    static final class PinActionPlan {
        final RpcAction action;
        final List<Long> cloudIds;
        final List<Long> localIds;

        PinActionPlan(RpcAction action, List<Long> cloudIds, List<Long> localIds) {
            this.action = action;
            this.cloudIds = cloudIds;
            this.localIds = localIds;
        }
    }

    static final class UnpinActionPlan {
        final RpcAction action;
        final List<Long> cloudIds;
        final List<Long> localIds;

        UnpinActionPlan(RpcAction action, List<Long> cloudIds, List<Long> localIds) {
            this.action = action;
            this.cloudIds = cloudIds;
            this.localIds = localIds;
        }
    }

    static final class ReorderPlan {
        final List<Long> newCloud;
        final List<Long> newLocal;
        final boolean shouldSendCloudRpc;

        ReorderPlan(List<Long> newCloud, List<Long> newLocal, boolean shouldSendCloudRpc) {
            this.newCloud = newCloud;
            this.newLocal = newLocal;
            this.shouldSendCloudRpc = shouldSendCloudRpc;
        }
    }

    private LocalPinnedChats() {}

    public static boolean isEnabled() {
        return ConfigManager.unlimitedPinnedChats != null
                && ConfigManager.unlimitedPinnedChats.isEnable();
    }

    public static void init() {
        if (!loaded) {
            loaded = true;
            try {
                hookPinLimits();
                hookPinDialog();
                hookReorderPinnedDialogs();
                hookSortDialogs();
                hookDeleteDialog();
                hookMessagesStorage();
                LocalPinnedChatsRpc.hookConnectionsManager();
                LocalSavedPinnedChats.init();
            } catch (Throwable t) {
                loaded = false;
                Logger.e(t);
            }
        }
        applyLiveLimits();
        reconcilePersistedLocalPinsOnStartup();
    }

    // -------------------------------------------------------------------------
    // Pure logic helpers (unit-tested on JVM)
    // -------------------------------------------------------------------------

    static boolean isEncryptedDialog(long did) {
        return (did & 0x4000000000000000L) != 0L && (did & 0x8000000000000000L) == 0L;
    }

    static boolean isSupportedFolderId(int folderId) {
        return folderId == FOLDER_MAIN || folderId == FOLDER_ARCHIVED;
    }

    static long folderScopeKey(int account, int folderId) {
        return (((long) account) << 8) | (folderId & 0xFFL);
    }

    static String prefKeyForFolder(int account, int folderId) {
        return folderId == FOLDER_MAIN
                ? (PREF_KEY_PREFIX + account)
                : (PREF_KEY_PREFIX + account + "_f" + folderId);
    }

    static boolean isMainPinLimitKey(String key) {
        if (key == null) return false;
        switch (key) {
            case "maxPinnedDialogsCountDefault":
            case "maxPinnedDialogsCountPremium":
            case "pinned_dialogs_count_max_default":
            case "pinned_dialogs_count_max_premium":
            case "maxFolderPinnedDialogsCountDefault":
            case "maxFolderPinnedDialogsCountPremium":
            case "dialogFiltersPinnedLimitDefault":
            case "dialogFiltersPinnedLimitPremium":
            case "dialog_filters_pinned_limit_default":
            case "dialog_filters_pinned_limit_premium":
            case "savedDialogsPinnedLimitDefault":
            case "savedDialogsPinnedLimitPremium":
            case "saved_dialogs_pinned_limit_default":
            case "saved_dialogs_pinned_limit_premium":
                return true;
            default:
                return false;
        }
    }

    static List<Long> parseDialogIdList(String raw) {
        List<Long> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        Set<Long> seen = new HashSet<>();
        String[] parts = raw.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            try {
                long id = Long.parseLong(trimmed);
                if (id != 0L && seen.add(id)) {
                    out.add(id);
                }
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    static String serializeDialogIdList(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        Set<Long> seen = new HashSet<>();
        for (Long idObj : ids) {
            if (idObj == null) continue;
            long id = idObj;
            if (id == 0L || !seen.add(id)) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        return sb.toString();
    }

    static PinActionPlan planPin(
            List<Long> currentCloudIds, List<Long> currentLocalExtraIds, long did, int serverLimit) {
        List<Long> cloud = copyDeduplicated(currentCloudIds);
        List<Long> local = copyDeduplicated(currentLocalExtraIds);
        if (cloud.contains(did)) {
            local.remove(did);
            return new PinActionPlan(RpcAction.NORMAL_RPC, cloud, local);
        }
        if (cloud.size() < serverLimit) {
            local.remove(did);
            return new PinActionPlan(RpcAction.NORMAL_RPC, cloud, local);
        }
        if (!local.contains(did)) {
            local.add(did);
        }
        return new PinActionPlan(RpcAction.SUPPRESS_RPC, cloud, local);
    }

    static UnpinActionPlan planUnpin(
            List<Long> currentCloudIds, List<Long> currentLocalExtraIds, long did, int serverLimit) {
        return planUnpin(currentCloudIds, currentLocalExtraIds, did, serverLimit, Collections.emptySet());
    }

    static UnpinActionPlan planUnpin(
            List<Long> currentCloudIds,
            List<Long> currentLocalExtraIds,
            long did,
            int serverLimit,
            Set<Long> hiddenDialogIds) {
        List<Long> cloud = copyDeduplicated(currentCloudIds);
        List<Long> local = copyDeduplicated(currentLocalExtraIds);
        if (local.remove(did)) {
            return new UnpinActionPlan(RpcAction.SUPPRESS_RPC, cloud, local);
        }
        cloud.remove(did);
        Set<Long> hidden = hiddenDialogIds != null ? hiddenDialogIds : Collections.emptySet();
        boolean promoted = false;
        java.util.Iterator<Long> it = local.iterator();
        while (cloud.size() < serverLimit && it.hasNext()) {
            long nextLocal = it.next();
            if (hidden.contains(nextLocal)) {
                continue;
            }
            it.remove();
            if (!cloud.contains(nextLocal)) {
                cloud.add(nextLocal);
                promoted = true;
            }
        }
        return new UnpinActionPlan(
                promoted ? RpcAction.REORDER_CLOUD_RPC : RpcAction.NORMAL_RPC, cloud, local);
    }

    static ReorderPlan planReorder(
            List<Long> visualPinnedIds, List<Long> lastKnownCloudIds, int serverLimit) {
        return planReorder(visualPinnedIds, lastKnownCloudIds, serverLimit, Collections.emptySet());
    }

    static ReorderPlan planReorder(
            List<Long> visualPinnedIds,
            List<Long> lastKnownCloudIds,
            int serverLimit,
            Set<Long> hiddenDialogIds) {
        List<Long> deduped = copyDeduplicated(visualPinnedIds);
        Set<Long> hidden = hiddenDialogIds != null ? hiddenDialogIds : Collections.emptySet();
        List<Long> newCloud = new ArrayList<>();
        List<Long> newLocal = new ArrayList<>();
        for (Long id : deduped) {
            if (hidden.contains(id) || newCloud.size() >= Math.max(0, serverLimit)) {
                newLocal.add(id);
            } else {
                newCloud.add(id);
            }
        }
        boolean sendRpc = lastKnownCloudIds == null || !newCloud.equals(lastKnownCloudIds);
        return new ReorderPlan(newCloud, newLocal, sendRpc);
    }

    static Map<Long, Integer> computeCanonicalPinnedNums(
            List<Long> cloudIds, List<Long> localExtraIds) {
        Map<Long, Integer> result = new HashMap<>();
        List<Long> cloud = copyDeduplicated(cloudIds);
        List<Long> local = copyDeduplicated(localExtraIds);
        local.removeAll(cloud);

        for (int i = 0; i < cloud.size(); i++) {
            result.put(cloud.get(i), CLOUD_PIN_BASE + (cloud.size() - i));
        }
        for (int j = 0; j < local.size(); j++) {
            result.put(local.get(j), local.size() - j);
        }
        return result;
    }

    static List<Long> reconcileRemoteCloudPins(
            List<Long> serverCloudIds, List<Long> currentLocalExtraIds) {
        List<Long> local = copyDeduplicated(currentLocalExtraIds);
        if (serverCloudIds != null && !serverCloudIds.isEmpty()) {
            Set<Long> remote = new HashSet<>(serverCloudIds);
            local.removeAll(remote);
        }
        return local;
    }

    static List<Long> reconcileServerPinUpdate(
            List<Long> currentLocalExtraIds, long did, boolean pinned) {
        List<Long> local = copyDeduplicated(currentLocalExtraIds);
        if (pinned) {
            local.remove(did);
        }
        return local;
    }

    static ReorderPlan planReorderPreservingUnloaded(
            List<Long> visualPinnedIds,
            List<Long> previousLocalExtraIds,
            Set<Long> loadedDialogIds,
            List<Long> lastKnownCloudIds,
            int serverLimit,
            Set<Long> hiddenDialogIds) {
        ReorderPlan base = planReorder(visualPinnedIds, lastKnownCloudIds, serverLimit, hiddenDialogIds);
        if (previousLocalExtraIds == null || previousLocalExtraIds.isEmpty()) {
            return base;
        }
        Set<Long> loaded = loadedDialogIds != null ? loadedDialogIds : Collections.emptySet();
        Set<Long> present = new HashSet<>(base.newCloud);
        present.addAll(base.newLocal);
        List<Long> mergedLocal = null;
        for (Long prevId : previousLocalExtraIds) {
            if (prevId == null || prevId == 0L) continue;
            if (present.contains(prevId) || loaded.contains(prevId)) continue;
            if (mergedLocal == null) {
                mergedLocal = new ArrayList<>(base.newLocal);
            }
            mergedLocal.add(prevId);
            present.add(prevId);
        }
        if (mergedLocal == null) {
            return base;
        }
        return new ReorderPlan(base.newCloud, mergedLocal, base.shouldSendCloudRpc);
    }

    static List<Long> mergeUnpinExclusionList(
            List<Long> serverPinnedIds, List<Long> localExtraIds) {
        LinkedHashSet<Long> merged = new LinkedHashSet<>();
        if (serverPinnedIds != null) {
            for (Long id : serverPinnedIds) {
                if (id != null && id != 0L) merged.add(id);
            }
        }
        if (localExtraIds != null) {
            for (Long id : localExtraIds) {
                if (id != null && id != 0L) merged.add(id);
            }
        }
        return new ArrayList<>(merged);
    }

    static <T> boolean trimListToLimit(List<T> list, int limit) {
        if (list == null || limit < 0 || list.size() <= limit) return false;
        list.subList(limit, list.size()).clear();
        return true;
    }

    static PinCallerKind classifyPinDialogCaller(long taskId, boolean calledFromMessagesController) {
        if (taskId == 0L) return PinCallerKind.USER_DIRECT;
        if (taskId == -1L && !calledFromMessagesController) return PinCallerKind.USER_BATCHED_UI;
        return PinCallerKind.SERVER_OR_REPLAY;
    }

    static boolean isPinnedOrderClean(
            List<Long> nonFolderIds, List<Boolean> nonFolderPinned, List<Long> expectedPinnedIds) {
        if (nonFolderIds == null || nonFolderPinned == null || expectedPinnedIds == null) return false;
        if (nonFolderIds.size() != nonFolderPinned.size() || nonFolderIds.size() < expectedPinnedIds.size()) {
            return false;
        }
        for (int i = 0; i < expectedPinnedIds.size(); i++) {
            if (!Boolean.TRUE.equals(nonFolderPinned.get(i))) return false;
            Long expectedId = expectedPinnedIds.get(i);
            if (expectedId == null || !expectedId.equals(nonFolderIds.get(i))) return false;
        }
        if (nonFolderIds.size() > expectedPinnedIds.size()
                && Boolean.TRUE.equals(nonFolderPinned.get(expectedPinnedIds.size()))) {
            return false;
        }
        return true;
    }

    static boolean detectPinnedNumCollision(List<Integer> cloudPinnedNums, int localCount) {
        if (cloudPinnedNums == null || cloudPinnedNums.isEmpty() || localCount <= 0) return false;
        boolean hasHighCloud = false;
        boolean hasLowCloud = false;
        for (Integer numObj : cloudPinnedNums) {
            if (numObj == null) continue;
            int pNum = numObj;
            if (pNum >= CLOUD_PIN_BASE) {
                hasHighCloud = true;
            } else if (pNum <= localCount) {
                hasLowCloud = true;
            }
        }
        return !hasHighCloud && hasLowCloud;
    }

    private static List<Long> copyDeduplicated(List<Long> input) {
        if (input == null || input.isEmpty()) return new ArrayList<>();
        LinkedHashSet<Long> set = new LinkedHashSet<>();
        for (Long id : input) {
            if (id != null && id != 0L) set.add(id);
        }
        return new ArrayList<>(set);
    }

    // -------------------------------------------------------------------------
    // UI Pin Limit Hooks
    // -------------------------------------------------------------------------

    private static void hookPinLimits() {
        AppConfigIntPipeline.registerKeyResolver("local_pinned_chats", key ->
                (isEnabled() && isMainPinLimitKey(key)) ? UNLOCKED_PIN_LIMIT : -1);

        // Legacy MessagesController int fields (Telegram <= 13.3 & forks)
        Class<?> mcCls = LocalPinnedChatsReflect.getMessagesControllerClass();
        if (mcCls == null || !hasAnyLegacyLimitField(mcCls)) return;
        AppConfigIntPipeline.registerLegacyControllerRefresh(LocalPinnedChats::applyLimitFieldsToInstance);
    }

    private static void applyLiveLimits() {
        Class<?> mcCls = LocalPinnedChatsReflect.getMessagesControllerClass();
        if (mcCls == null || !hasAnyLegacyLimitField(mcCls)) return;

        String getInstName = Obfuscate.getMethodName("MessagesController", "getInstance");
        Method getInst = ReflectHelper.findMethodExactIfExists(mcCls, getInstName, int.class);
        if (getInst == null) return;
        int maxAccounts = getMaxAccountCount();
        for (int account = 0; account < maxAccounts; account++) {
            try {
                Object mc = getInst.invoke(null, account);
                if (mc != null) {
                    applyLimitFieldsToInstance(mc);
                }
            } catch (Throwable ignored) {}
        }
    }

    private static int getMaxAccountCount() {
        return com.magiii.televipnext.telegram.virtuals.messenger.UserConfig.getMaxAccountCount();
    }

    private static final String[] LEGACY_LIMIT_FIELD_KEYS = {
            "maxPinnedDialogsCountDefault",
            "maxPinnedDialogsCountPremium",
            "maxFolderPinnedDialogsCountDefault",
            "maxFolderPinnedDialogsCountPremium",
            "dialogFiltersPinnedLimitDefault",
            "dialogFiltersPinnedLimitPremium",
            "savedDialogsPinnedLimitDefault",
            "savedDialogsPinnedLimitPremium"
    };

    private static final int[] LEGACY_LIMIT_FALLBACK_DEFAULTS = {
            5, 10, 100, 200, 5, 10, 5, 10
    };

    private static boolean hasAnyLegacyLimitField(Class<?> mcCls) {
        if (mcCls == null) return false;
        for (String key : LEGACY_LIMIT_FIELD_KEYS) {
            String fName = Obfuscate.getFieldName("MessagesController", key);
            if (ReflectHelper.findFieldIfExists(mcCls, fName) != null) {
                return true;
            }
        }
        return false;
    }

    static List<Method> findApplyAppConfigMethods(Class<?> mcCls, String name) {
        List<Method> result = new ArrayList<>();
        if (mcCls == null || name == null || name.isEmpty()) return result;
        for (Method m : mcCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class || !name.equals(m.getName())) {
                continue;
            }
            int pc = m.getParameterCount();
            if (pc == 0 || (pc == 1 && !m.getParameterTypes()[0].isPrimitive())) {
                result.add(m);
            }
        }
        return result;
    }

    private static void applyLimitFieldsToInstance(Object mc) {
        if (mc == null) return;
        String[] fieldKeys = LEGACY_LIMIT_FIELD_KEYS;
        int[] saved = LEGACY_ORIGINAL_LIMITS.get(mc);
        boolean enabled = isEnabled();
        if (enabled) {
            if (saved == null) {
                saved = LEGACY_LIMIT_FALLBACK_DEFAULTS.clone();
                for (int i = 0; i < fieldKeys.length; i++) {
                    String fName = Obfuscate.getFieldName("MessagesController", fieldKeys[i]);
                    if (ReflectHelper.findFieldIfExists(mc.getClass(), fName) != null) {
                        int cur = ReflectHelper.getIntField(mc, fName);
                        if (cur > 0 && cur < UNLOCKED_PIN_LIMIT) {
                            saved[i] = cur;
                        }
                    }
                }
                LEGACY_ORIGINAL_LIMITS.put(mc, saved);
            }
            for (String key : fieldKeys) {
                String fName = Obfuscate.getFieldName("MessagesController", key);
                if (ReflectHelper.findFieldIfExists(mc.getClass(), fName) != null) {
                    ReflectHelper.setIntField(mc, fName, UNLOCKED_PIN_LIMIT);
                }
            }
        } else if (saved != null) {
            for (int i = 0; i < fieldKeys.length; i++) {
                String fName = Obfuscate.getFieldName("MessagesController", fieldKeys[i]);
                if (ReflectHelper.findFieldIfExists(mc.getClass(), fName) != null) {
                    ReflectHelper.setIntField(mc, fName, saved[i]);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // MessagesController Hooks (pinDialog, reorderPinnedDialogs, sortDialogs, deleteDialog)
    // -------------------------------------------------------------------------

    private static void hookPinDialog() {
        Class<?> mcCls = LocalPinnedChatsReflect.getMessagesControllerClass();
        if (mcCls == null) return;
        String pinName = Obfuscate.getMethodName("MessagesController", "pinDialog");
        Method target = LocalPinnedChatsReflect.findPinDialogMethod(mcCls, pinName);
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isEnabled() || param.thisObject == null || param.args == null || param.args.length < 4) {
                    return;
                }
                long did = (Long) param.args[0];
                boolean pin = (Boolean) param.args[1];
                long taskId = (Long) param.args[3];
                if (isEncryptedDialog(did)) return;

                Object dialog = LocalPinnedChatsReflect.lookupDialog(param.thisObject, did);
                if (dialog == null) return;
                int folderId = LocalPinnedChatsReflect.getDialogFolderId(dialog);
                if (!isSupportedFolderId(folderId)) return;
                if (LocalPinnedChatsReflect.isDialogPinned(dialog) == pin) return;

                boolean fromMsgCtrl = taskId == -1L && LocalPinnedChatsReflect.isCalledFromMessagesController(
                        param.thisObject.getClass(), target.getName());
                PinCallerKind kind = classifyPinDialogCaller(taskId, fromMsgCtrl);

                if (kind == PinCallerKind.SERVER_OR_REPLAY) {
                    if (!pin) {
                        int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                        synchronized (LOCK) {
                            if (loadLocalExtraPinsLocked(account, folderId).contains(did)) {
                                param.setResult(Boolean.TRUE);
                                return;
                            }
                        }
                    }
                    param.setObjectExtra(EXTRA_DID, did);
                    param.setObjectExtra(EXTRA_FOLDER_ID, folderId);
                    param.setObjectExtra(EXTRA_CALLER_KIND, kind);
                    param.setObjectExtra(EXTRA_FROM_USER, Boolean.FALSE);
                    return;
                }
                param.setObjectExtra(EXTRA_DID, did);
                param.setObjectExtra(EXTRA_FOLDER_ID, folderId);
                param.setObjectExtra(EXTRA_CALLER_KIND, kind);
                param.setObjectExtra(EXTRA_FROM_USER, Boolean.TRUE);
                IN_USER_PIN_DIALOG.set(Boolean.TRUE);

                int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                int serverLimit = LocalPinnedChatsReflect.getRealServerPinLimit(account, folderId);
                synchronized (LOCK) {
                    List<Long> localIds = loadLocalExtraPinsLocked(account, folderId);
                    List<Long> cloudIds = LocalPinnedChatsReflect.collectCloudPinnedIds(
                            param.thisObject, folderId, localIds);
                    if (pin) {
                        PinActionPlan plan = planPin(cloudIds, localIds, did, serverLimit);
                        saveLocalExtraPinsLocked(account, folderId, plan.localIds);
                        param.setObjectExtra(EXTRA_PIN_PLAN, plan);
                        if (plan.action == RpcAction.SUPPRESS_RPC) {
                            SUPPRESS_TOGGLE_PIN_RPC.set(Boolean.TRUE);
                        }
                    } else {
                        UnpinActionPlan plan = planUnpin(
                                cloudIds, localIds, did, serverLimit, HiddenChatsConfig.getHiddenSet(account));
                        saveLocalExtraPinsLocked(account, folderId, plan.localIds);
                        param.setObjectExtra(EXTRA_PIN_PLAN, plan);
                        if (plan.action != RpcAction.NORMAL_RPC) {
                            SUPPRESS_TOGGLE_PIN_RPC.set(Boolean.TRUE);
                        }
                    }
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    if (!isEnabled() || param.thisObject == null || param.args == null || param.args.length < 4) {
                        return;
                    }
                    Object didObj = param.getObjectExtra(EXTRA_DID);
                    Object folderObj = param.getObjectExtra(EXTRA_FOLDER_ID);
                    if (!(didObj instanceof Long) || !(folderObj instanceof Integer)) return;
                    long did = (Long) didObj;
                    int folderId = (Integer) folderObj;
                    boolean fromUser = Boolean.TRUE.equals(param.getObjectExtra(EXTRA_FROM_USER));
                    PinCallerKind kind = param.getObjectExtra(EXTRA_CALLER_KIND) instanceof PinCallerKind
                            ? (PinCallerKind) param.getObjectExtra(EXTRA_CALLER_KIND)
                            : PinCallerKind.SERVER_OR_REPLAY;
                    int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                    long scopeKey = folderScopeKey(account, folderId);

                    if (!fromUser) {
                        boolean pin = (Boolean) param.args[1];
                        synchronized (LOCK) {
                            List<Long> localIds = loadLocalExtraPinsLocked(account, folderId);
                            List<Long> updatedLocal = reconcileServerPinUpdate(localIds, did, pin);
                            if (!updatedLocal.equals(localIds)) {
                                saveLocalExtraPinsLocked(account, folderId, updatedLocal);
                            }
                            if (!updatedLocal.isEmpty()) {
                                List<Long> cloudIds = LocalPinnedChatsReflect.collectCloudPinnedIds(
                                        param.thisObject, folderId, updatedLocal);
                                if (!cloudIds.isEmpty() && !CLOUD_DIRTY_SCOPES.contains(scopeKey)) {
                                    LAST_CLOUD_ORDER.put(scopeKey, cloudIds);
                                }
                                applyCanonicalOrderAndSort(param.thisObject, account, folderId, cloudIds, updatedLocal);
                            }
                        }
                        return;
                    }

                    Object planObj = param.getObjectExtra(EXTRA_PIN_PLAN);
                    if (planObj instanceof PinActionPlan) {
                        PinActionPlan plan = (PinActionPlan) planObj;
                        List<Long> cloudIds;
                        List<Long> localIds;
                        synchronized (LOCK) {
                            localIds = loadLocalExtraPinsLocked(account, folderId);
                            cloudIds = LocalPinnedChatsReflect.collectCloudPinnedIds(
                                    param.thisObject, folderId, localIds);
                            if (kind == PinCallerKind.USER_BATCHED_UI) {
                                if (plan.action == RpcAction.NORMAL_RPC) {
                                    CLOUD_DIRTY_SCOPES.add(scopeKey);
                                } else if (!CLOUD_DIRTY_SCOPES.contains(scopeKey)
                                        && LAST_CLOUD_ORDER.get(scopeKey) == null
                                        && !cloudIds.isEmpty()) {
                                    LAST_CLOUD_ORDER.put(scopeKey, new ArrayList<>(cloudIds));
                                }
                            } else if (!cloudIds.isEmpty()) {
                                LAST_CLOUD_ORDER.put(scopeKey, new ArrayList<>(cloudIds));
                            }
                        }
                        if (!localIds.isEmpty() || !cloudIds.isEmpty()) {
                            applyCanonicalOrderAndSort(param.thisObject, account, folderId, cloudIds, localIds);
                        }
                    } else if (planObj instanceof UnpinActionPlan) {
                        UnpinActionPlan plan = (UnpinActionPlan) planObj;
                        applyCanonicalOrderAndSort(param.thisObject, account, folderId, plan.cloudIds, plan.localIds);
                        synchronized (LOCK) {
                            if (plan.action == RpcAction.REORDER_CLOUD_RPC) {
                                CLOUD_DIRTY_SCOPES.add(scopeKey);
                                LAST_CLOUD_ORDER.remove(scopeKey);
                            } else if (kind == PinCallerKind.USER_BATCHED_UI && plan.action == RpcAction.NORMAL_RPC) {
                                CLOUD_DIRTY_SCOPES.add(scopeKey);
                            } else if (plan.action == RpcAction.SUPPRESS_RPC) {
                                if (!CLOUD_DIRTY_SCOPES.contains(scopeKey)
                                        && LAST_CLOUD_ORDER.get(scopeKey) == null
                                        && !plan.cloudIds.isEmpty()) {
                                    LAST_CLOUD_ORDER.put(scopeKey, new ArrayList<>(plan.cloudIds));
                                }
                            } else {
                                LAST_CLOUD_ORDER.put(scopeKey, new ArrayList<>(plan.cloudIds));
                            }
                        }
                        if (plan.action == RpcAction.REORDER_CLOUD_RPC && kind == PinCallerKind.USER_DIRECT) {
                            LocalPinnedChatsReflect.invokeReorderPinnedDialogs(param.thisObject, folderId);
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                } finally {
                    IN_USER_PIN_DIALOG.remove();
                    SUPPRESS_TOGGLE_PIN_RPC.remove();
                }
            }
        });
    }

    private static void hookReorderPinnedDialogs() {
        Class<?> mcCls = LocalPinnedChatsReflect.getMessagesControllerClass();
        if (mcCls == null) return;
        Method target = LocalPinnedChatsReflect.getReorderPinnedDialogsMethod(mcCls);
        if (target == null) return;

        Class<?>[] pTypes = target.getParameterTypes();
        final int taskIdx = (pTypes.length == 3 && pTypes[1] == long.class) ? 1 : 2;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isEnabled() || param.thisObject == null || param.args == null || param.args.length < 3) {
                    return;
                }
                int folderId = (Integer) param.args[0];
                long taskId = (Long) param.args[taskIdx];
                if (!isSupportedFolderId(folderId) || taskId != 0L) return;

                int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                long scopeKey = folderScopeKey(account, folderId);
                int serverLimit = LocalPinnedChatsReflect.getRealServerPinLimit(account, folderId);
                List<Long> visualPinnedIds = LocalPinnedChatsReflect.collectAllPinnedIdsInDisplayOrder(
                        param.thisObject, folderId);

                ReorderPlan plan;
                synchronized (LOCK) {
                    boolean dirty = CLOUD_DIRTY_SCOPES.remove(scopeKey);
                    List<Long> lastCloud = dirty ? null : LAST_CLOUD_ORDER.get(scopeKey);
                    List<Long> prevLocal = loadLocalExtraPinsLocked(account, folderId);
                    Set<Long> loadedPrev = new HashSet<>();
                    for (Long id : prevLocal) {
                        if (id != null && LocalPinnedChatsReflect.lookupDialog(param.thisObject, id) != null) {
                            loadedPrev.add(id);
                        }
                    }
                    plan = planReorderPreservingUnloaded(
                            visualPinnedIds,
                            prevLocal,
                            loadedPrev,
                            lastCloud,
                            serverLimit,
                            HiddenChatsConfig.getHiddenSet(account));
                    saveLocalExtraPinsLocked(account, folderId, plan.newLocal);
                    if (plan.shouldSendCloudRpc || LAST_CLOUD_ORDER.get(scopeKey) == null) {
                        LAST_CLOUD_ORDER.put(scopeKey, new ArrayList<>(plan.newCloud));
                    }
                }
                param.setObjectExtra(EXTRA_REORDER_PLAN, plan);
                applyCanonicalOrderInMemory(param.thisObject, folderId, plan.newCloud, plan.newLocal);
                if (!plan.shouldSendCloudRpc) {
                    SUPPRESS_REORDER_PIN_RPC.set(Boolean.TRUE);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                try {
                    if (param.getObjectExtra(EXTRA_REORDER_PLAN) instanceof ReorderPlan) {
                        ReorderPlan plan = (ReorderPlan) param.getObjectExtra(EXTRA_REORDER_PLAN);
                        int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                        if (!plan.newLocal.isEmpty()) {
                            persistPinnedState(account, plan.newCloud, plan.newLocal);
                        }
                    }
                } finally {
                    SUPPRESS_REORDER_PIN_RPC.remove();
                }
            }
        });
    }

    private static void hookSortDialogs() {
        Class<?> mcCls = LocalPinnedChatsReflect.getMessagesControllerClass();
        if (mcCls == null) return;
        Method target = LocalPinnedChatsReflect.getSortDialogsMethod(mcCls);
        if (target == null) return;

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isEnabled() || param.thisObject == null || Boolean.TRUE.equals(IN_INTERNAL_SORT.get())) {
                    return;
                }
                int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                boolean inUserPin = Boolean.TRUE.equals(IN_USER_PIN_DIALOG.get());
                for (int folderId = FOLDER_MAIN; folderId <= FOLDER_ARCHIVED; folderId++) {
                    repairFolderPinsBeforeSort(param.thisObject, account, folderId, inUserPin);
                }
            }
        });
    }

    private static void repairFolderPinsBeforeSort(Object mc, int account, int folderId, boolean inUserPin) {
        List<Long> localIds;
        synchronized (LOCK) {
            localIds = loadLocalExtraPinsLocked(account, folderId);
        }
        if (localIds.isEmpty()) return;

        boolean listChanged = false;
        boolean needsRepair = false;
        Set<Long> localSet = new HashSet<>(localIds);

        for (int i = localIds.size() - 1; i >= 0; i--) {
            long did = localIds.get(i);
            Object d = LocalPinnedChatsReflect.lookupDialog(mc, did);
            if (d == null) continue;
            if (LocalPinnedChatsReflect.getDialogFolderId(d) != folderId) {
                localIds.remove(i);
                listChanged = true;
            } else if (!LocalPinnedChatsReflect.isDialogPinned(d)
                    || LocalPinnedChatsReflect.getDialogPinnedNum(d) <= 0
                    || (inUserPin && LocalPinnedChatsReflect.getDialogPinnedNum(d) > localIds.size())) {
                needsRepair = true;
            }
        }

        if (listChanged) {
            synchronized (LOCK) {
                saveLocalExtraPinsLocked(account, folderId, localIds);
            }
            if (localIds.isEmpty()) return;
            localSet = new HashSet<>(localIds);
        }

        boolean collision = !needsRepair
                && LocalPinnedChatsReflect.hasPinnedNumCollision(mc, folderId, localSet, localIds.size());
        if (collision) {
            needsRepair = true;
        }
        if (!needsRepair) return;

        List<Long> cloudIds = LocalPinnedChatsReflect.collectCloudPinnedIds(mc, folderId, localIds);
        long scopeKey = folderScopeKey(account, folderId);
        synchronized (LOCK) {
            if (!cloudIds.isEmpty() && !CLOUD_DIRTY_SCOPES.contains(scopeKey)) {
                LAST_CLOUD_ORDER.put(scopeKey, new ArrayList<>(cloudIds));
            }
        }
        applyCanonicalOrderInMemory(mc, folderId, cloudIds, localIds);
        if (!inUserPin) {
            persistPinnedState(account, cloudIds, localIds);
        }
    }

    private static void hookDeleteDialog() {
        Class<?> mcCls = LocalPinnedChatsReflect.getMessagesControllerClass();
        if (mcCls == null) return;
        String delName = Obfuscate.getMethodName("MessagesController", "deleteDialog");
        if (delName == null) return;
        for (Method m : mcCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && delName.equals(m.getName())) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length >= 2 && p[0] == long.class) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (!isEnabled() || param.args == null || param.args.length == 0) return;
                            // action == 0 is Clear History (keep dialog & local pin)
                            if (param.args.length >= 2 && param.args[1] instanceof Integer
                                    && (Integer) param.args[1] == 0) {
                                return;
                            }
                            if (param.args[0] instanceof Long) {
                                int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                                removeLocalExtraPin(account, (Long) param.args[0]);
                            }
                        }
                    });
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // MessagesStorage Hooks (putDialogsInternal, unpinAllDialogsExceptNew)
    // -------------------------------------------------------------------------

    private static void hookMessagesStorage() {
        Class<?> msCls = LocalPinnedChatsReflect.getMessagesStorageClass();
        if (msCls == null) return;

        // putDialogsInternal(TLRPC$messages_Dialogs, int) or (int, TLRPC$messages_Dialogs)
        String putName = Obfuscate.getMethodName("MessagesStorage", "putDialogsInternal");
        Class<?> tlDlgsCls = ClassLoad.getClass(ClassNames.TL_MESSAGES_DIALOGS, Utils.classLoader, false);
        if (putName != null && tlDlgsCls != null) {
            Method putMethod = LocalPinnedChatsReflect.findTwoArgMethodMatching(msCls, putName, tlDlgsCls, int.class);
            if (putMethod != null) {
                HMethod.hookMethod(putMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isEnabled() || param.args == null || param.args.length < 2) return;
                        Object tlDialogs = tlDlgsCls.isInstance(param.args[0]) ? param.args[0] : param.args[1];
                        if (tlDialogs == null) return;
                        int account = LocalPinnedChatsReflect.getAccountIndex(param.thisObject);
                        Map<Long, Integer> restored = restoreLocalPinsInDialogsResponseCollecting(
                                account, tlDialogs, true);
                        if (!restored.isEmpty()) {
                            param.setObjectExtra(EXTRA_RESTORED_PUT_PINS, restored);
                        }
                    }

                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterMethod(MethodHookParam param) {
                        if (!isEnabled() || param.hasThrowable() || param.args == null || param.args.length < 2) {
                            return;
                        }
                        Object restoredObj = param.getObjectExtra(EXTRA_RESTORED_PUT_PINS);
                        if (!(restoredObj instanceof Map<?, ?>)) return;
                        Map<Long, Integer> restored = (Map<Long, Integer>) restoredObj;
                        if (restored.isEmpty()) return;

                        Object tlDialogs = tlDlgsCls.isInstance(param.args[0]) ? param.args[0] : param.args[1];
                        if (tlDialogs != null) {
                            Object listObj = MappedReflect.getObject(tlDialogs, "TLRPC$messages_Dialogs", "dialogs");
                            if (listObj instanceof List<?>) {
                                for (Object d : (List<?>) listObj) {
                                    if (d == null || LocalPinnedChatsReflect.isFolderDialog(d)) continue;
                                    long did = LocalPinnedChatsReflect.extractDialogId(d);
                                    Integer expectedNum = restored.get(did);
                                    if (expectedNum != null && LocalPinnedChatsReflect.getDialogPinnedNum(d) <= 0) {
                                        LocalPinnedChatsReflect.setDialogPinnedState(d, true, expectedNum);
                                    }
                                }
                            }
                        }
                        writeRestoredPinnedNumsOnCurrentQueue(new MessagesStorage(param.thisObject), restored);
                    }
                });
            }
        }

        // unpinAllDialogsExceptNew(ArrayList<Long>, int) or (int, ArrayList<Long>)
        String unpinName = Obfuscate.getMethodName("MessagesStorage", "unpinAllDialogsExceptNew");
        Method unpinMethod = unpinName != null
                ? LocalPinnedChatsReflect.findTwoArgMethodMatching(msCls, unpinName, ArrayList.class, int.class)
                : null;
        if (unpinMethod != null) {
            final int listIdx = unpinMethod.getParameterTypes()[0] == ArrayList.class ? 0 : 1;
            final int folderIdx = 1 - listIdx;
            HMethod.hookMethod(unpinMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isEnabled() || param.args == null || param.args.length < 2) return;
                    mergeLocalPinsIntoUnpinArgs(param.thisObject, param.args, folderIdx, listIdx);
                }
            });
            return;
        }

        // Official Telegram 13.4+ R8 merges the unpin runnable into a synthetic Runnable whose
        // 3-arg <init>(MessagesStorage, ArrayList, int) is called directly by R8-inlined caller.
        Class<?> unpinRunCls = ClassLoad.getClass(ClassNames.UNPIN_DIALOGS_RUNNABLE, Utils.classLoader, false);
        if (unpinRunCls != null) {
            for (Constructor<?> ctor : unpinRunCls.getDeclaredConstructors()) {
                Class<?>[] p = ctor.getParameterTypes();
                if (p.length != 3) continue;
                int msIdx = -1, listIdx = -1, folderIdx = -1;
                for (int i = 0; i < 3; i++) {
                    if (msCls.isAssignableFrom(p[i])) msIdx = i;
                    else if (p[i] == ArrayList.class) listIdx = i;
                    else if (p[i] == int.class) folderIdx = i;
                }
                if (msIdx >= 0 && listIdx >= 0 && folderIdx >= 0) {
                    final int fMsIdx = msIdx;
                    final int fListIdx = listIdx;
                    final int fFolderIdx = folderIdx;
                    HMethod.hookConstructor(ctor, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (!isEnabled() || param.args == null || param.args.length < 3) return;
                            mergeLocalPinsIntoUnpinArgs(param.args[fMsIdx], param.args, fFolderIdx, fListIdx);
                        }
                    });
                }
            }
        }
    }

    private static void mergeLocalPinsIntoUnpinArgs(
            Object msgStorageObj, Object[] args, int folderIdx, int listIdx) {
        if (!(args[folderIdx] instanceof Integer)) return;
        int folderId = (Integer) args[folderIdx];
        if (!isSupportedFolderId(folderId)) return;
        int account = LocalPinnedChatsReflect.getAccountIndex(msgStorageObj);
        List<Long> localIds;
        synchronized (LOCK) {
            localIds = loadLocalExtraPinsLocked(account, folderId);
        }
        if (localIds.isEmpty()) return;

        Object rawList = args[listIdx];
        List<Long> serverIds = rawList instanceof List<?>
                ? LocalPinnedChatsReflect.castLongList((List<?>) rawList)
                : Collections.emptyList();
        List<Long> merged = mergeUnpinExclusionList(serverIds, localIds);
        args[listIdx] = new ArrayList<>(merged);
    }

    // -------------------------------------------------------------------------
    // Dialog / Storage Reconciliation & Helpers
    // -------------------------------------------------------------------------

    static void restoreLocalPinsInDialogsResponse(
            int account, Object tlDialogs, boolean fromStoragePut) {
        restoreLocalPinsInDialogsResponseCollecting(account, tlDialogs, fromStoragePut);
    }

    static Map<Long, Integer> restoreLocalPinsInDialogsResponseCollecting(
            int account, Object tlDialogs, boolean fromStoragePut) {
        Object listObj = MappedReflect.getObject(tlDialogs, "TLRPC$messages_Dialogs", "dialogs");
        if (!(listObj instanceof List<?>)) return Collections.emptyMap();
        List<?> dialogs = (List<?>) listObj;
        if (dialogs.isEmpty()) return Collections.emptyMap();

        Map<Long, Integer> restored = null;
        for (int folderId = FOLDER_MAIN; folderId <= FOLDER_ARCHIVED; folderId++) {
            Map<Long, Integer> folderRestored = restoreLocalPinsForFolder(account, folderId, dialogs, fromStoragePut);
            if (!folderRestored.isEmpty()) {
                if (restored == null) {
                    restored = new HashMap<>(folderRestored);
                } else {
                    restored.putAll(folderRestored);
                }
            }
        }
        return restored != null ? restored : Collections.emptyMap();
    }

    private static Map<Long, Integer> restoreLocalPinsForFolder(
            int account, int folderId, List<?> dialogs, boolean fromStoragePut) {
        List<Long> localIds;
        synchronized (LOCK) {
            localIds = loadLocalExtraPinsLocked(account, folderId);
            if (localIds.isEmpty()) return Collections.emptyMap();

            boolean changed = false;
            Set<Long> localSet = new HashSet<>(localIds);
            for (Object d : dialogs) {
                if (d == null || LocalPinnedChatsReflect.isFolderDialog(d)) continue;
                long did = LocalPinnedChatsReflect.extractDialogId(d);
                if (did == 0L) continue;
                if (localSet.contains(did)) {
                    if (LocalPinnedChatsReflect.getDialogFolderId(d) != folderId) {
                        if (localIds.remove(did)) changed = true;
                    } else if (!fromStoragePut && LocalPinnedChatsReflect.isDialogPinned(d)) {
                        if (localIds.remove(did)) changed = true;
                    }
                }
            }
            if (changed) {
                saveLocalExtraPinsLocked(account, folderId, localIds);
            }
            if (localIds.isEmpty()) return Collections.emptyMap();
        }

        Map<Long, Integer> canonical = computeCanonicalPinnedNums(Collections.emptyList(), localIds);
        Map<Long, Integer> restored = null;
        for (Object d : dialogs) {
            if (d == null || LocalPinnedChatsReflect.isFolderDialog(d)
                    || LocalPinnedChatsReflect.getDialogFolderId(d) != folderId) {
                continue;
            }
            long did = LocalPinnedChatsReflect.extractDialogId(d);
            Integer pNum = canonical.get(did);
            if (pNum != null) {
                LocalPinnedChatsReflect.setDialogPinnedState(d, true, pNum);
                if (restored == null) {
                    restored = new HashMap<>();
                }
                restored.put(did, pNum);
            }
        }
        return restored != null ? restored : Collections.emptyMap();
    }

    private static void writeRestoredPinnedNumsOnCurrentQueue(
            MessagesStorage msWrap, Map<Long, Integer> restored) {
        SQLiteDatabase db = null;
        SQLitePreparedStatement stmt = null;
        boolean inTx = false;
        try {
            db = msWrap.getDatabase();
            if (db == null) return;
            inTx = db.beginTransaction();
            stmt = db.executeFast("UPDATE dialogs SET pinned = ? WHERE did = ?");
            if (stmt == null) return;
            for (Map.Entry<Long, Integer> e : restored.entrySet()) {
                stmt.requery();
                stmt.bindInteger(1, e.getValue());
                stmt.bindLong(2, e.getKey());
                stmt.step();
            }
            if (inTx) {
                db.commitTransaction();
                inTx = false;
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (stmt != null) {
                try { stmt.dispose(); } catch (Throwable ignored) {}
            }
            if (inTx && db != null) {
                try { db.commitTransaction(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void reconcilePersistedLocalPinsOnStartup() {
        if (!isEnabled() || !ConfigPreferences.isInitialized()) return;
        Class<?> mcCls = LocalPinnedChatsReflect.getMessagesControllerClass();
        String getInstName = mcCls != null ? Obfuscate.getMethodName("MessagesController", "getInstance") : null;
        Method getInst = (mcCls != null && getInstName != null)
                ? ReflectHelper.findMethodExactIfExists(mcCls, getInstName, int.class)
                : null;
        int maxAccounts = getMaxAccountCount();
        for (int account = 0; account < maxAccounts; account++) {
            for (int folderId = FOLDER_MAIN; folderId <= FOLDER_ARCHIVED; folderId++) {
                List<Long> localIds;
                synchronized (LOCK) {
                    localIds = loadLocalExtraPinsLocked(account, folderId);
                }
                if (localIds.isEmpty()) continue;

                final int fAccount = account;
                final int fFolderId = folderId;
                final List<Long> fLocalIds = new ArrayList<>(localIds);
                final Map<Long, Integer> localNums = computeCanonicalPinnedNums(
                        Collections.emptyList(), fLocalIds);
                if (!localNums.isEmpty()) {
                    try {
                        MessagesStorage msWrap = MessagesStorage.getInstance(fAccount);
                        DispatchQueue q = msWrap != null ? msWrap.getStorageQueue() : null;
                        if (q != null) {
                            q.postRunnable(() -> {
                                SQLiteDatabase db = null;
                                SQLitePreparedStatement stmt = null;
                                boolean inTx = false;
                                try {
                                    db = msWrap.getDatabase();
                                    if (db == null) return;
                                    inTx = db.beginTransaction();
                                    stmt = db.executeFast(
                                            "UPDATE dialogs SET pinned = ? WHERE did = ? AND folder_id = ? AND pinned = 0");
                                    if (stmt == null) return;
                                    for (Map.Entry<Long, Integer> e : localNums.entrySet()) {
                                        stmt.requery();
                                        stmt.bindInteger(1, e.getValue());
                                        stmt.bindLong(2, e.getKey());
                                        stmt.bindInteger(3, fFolderId);
                                        stmt.step();
                                    }
                                    if (inTx) {
                                        db.commitTransaction();
                                        inTx = false;
                                    }
                                } catch (Throwable t) {
                                    Logger.e(t);
                                } finally {
                                    if (stmt != null) {
                                        try { stmt.dispose(); } catch (Throwable ignored) {}
                                    }
                                    if (inTx && db != null) {
                                        try { db.commitTransaction(); } catch (Throwable ignored) {}
                                    }
                                }
                            });
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }

                if (getInst != null) {
                    final Method fGetInst = getInst;
                    MainThread.runOrPost(() -> {
                        try {
                            Object mc = fGetInst.invoke(null, fAccount);
                            if (mc == null) return;
                            boolean needsRepair = false;
                            Set<Long> localSet = new HashSet<>(fLocalIds);
                            for (Long did : fLocalIds) {
                                Object d = LocalPinnedChatsReflect.lookupDialog(mc, did);
                                if (d == null) continue;
                                if (LocalPinnedChatsReflect.getDialogFolderId(d) == fFolderId
                                        && (!LocalPinnedChatsReflect.isDialogPinned(d)
                                        || LocalPinnedChatsReflect.getDialogPinnedNum(d) <= 0)) {
                                    needsRepair = true;
                                    break;
                                }
                            }
                            if (!needsRepair && LocalPinnedChatsReflect.hasPinnedNumCollision(
                                    mc, fFolderId, localSet, fLocalIds.size())) {
                                needsRepair = true;
                            }
                            if (needsRepair) {
                                List<Long> cloudIds = LocalPinnedChatsReflect.collectCloudPinnedIds(
                                        mc, fFolderId, fLocalIds);
                                applyCanonicalOrderAndSort(mc, fAccount, fFolderId, cloudIds, fLocalIds);
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    });
                }
            }
        }
    }

    private static void applyCanonicalOrderAndSort(
            Object mc, int account, int folderId, List<Long> cloudIds, List<Long> localIds) {
        boolean changed = applyCanonicalOrderInMemory(mc, folderId, cloudIds, localIds);
        boolean needSort = changed || !isPinnedPrefixSorted(mc, folderId, cloudIds, localIds);
        if (needSort) {
            LocalPinnedChatsReflect.invokeSortDialogs(mc);
        }
        persistPinnedState(account, cloudIds, localIds);
        if (changed) {
            LocalPinnedChatsReflect.postDialogsNeedReload(account);
        }
    }

    private static boolean isPinnedPrefixSorted(
            Object mc, int folderId, List<Long> cloudIds, List<Long> localIds) {
        List<Long> expected = copyDeduplicated(cloudIds);
        for (Long id : copyDeduplicated(localIds)) {
            if (!expected.contains(id)) {
                expected.add(id);
            }
        }
        List<?> dialogs = LocalPinnedChatsReflect.getDialogsForFolder(mc, folderId);
        if (dialogs == null) return false;
        int limit = expected.size() + 1;
        List<Long> ids = new ArrayList<>(limit);
        List<Boolean> pinnedFlags = new ArrayList<>(limit);
        for (Object d : dialogs) {
            if (d == null || LocalPinnedChatsReflect.isFolderDialog(d)) continue;
            long did = LocalPinnedChatsReflect.extractDialogId(d);
            if (did == 0L || isEncryptedDialog(did)) continue;
            ids.add(did);
            pinnedFlags.add(LocalPinnedChatsReflect.isDialogPinned(d));
            if (ids.size() >= limit) break;
        }
        return isPinnedOrderClean(ids, pinnedFlags, expected);
    }

    private static boolean applyCanonicalOrderInMemory(
            Object mc, int folderId, List<Long> cloudIds, List<Long> localIds) {
        boolean changed = false;
        Map<Long, Integer> map = computeCanonicalPinnedNums(cloudIds, localIds);
        for (Map.Entry<Long, Integer> e : map.entrySet()) {
            Object d = LocalPinnedChatsReflect.lookupDialog(mc, e.getKey());
            if (d != null && LocalPinnedChatsReflect.getDialogFolderId(d) == folderId) {
                int targetNum = e.getValue();
                if (!LocalPinnedChatsReflect.isDialogPinned(d)
                        || LocalPinnedChatsReflect.getDialogPinnedNum(d) != targetNum) {
                    LocalPinnedChatsReflect.setDialogPinnedState(d, true, targetNum);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static void persistPinnedState(int account, List<Long> cloudIds, List<Long> localIds) {
        Map<Long, Integer> map = computeCanonicalPinnedNums(cloudIds, localIds);
        if (map.isEmpty()) return;
        ArrayList<Long> dids = new ArrayList<>(map.size());
        ArrayList<Integer> nums = new ArrayList<>(map.size());
        for (Map.Entry<Long, Integer> e : map.entrySet()) {
            dids.add(e.getKey());
            nums.add(e.getValue());
        }
        try {
            MessagesStorage msWrap = MessagesStorage.getInstance(account);
            Object rawMs = LocalPinnedChatsReflect.getRawStorageObject(msWrap);
            if (rawMs != null) {
                Method setPinnedM = LocalPinnedChatsReflect.getSetDialogsPinnedMethod(rawMs.getClass());
                if (setPinnedM != null) {
                    setPinnedM.invoke(rawMs, dids, nums);
                    return;
                }
            }
            // Official Telegram 13.4+ R8 inlines MessagesStorage.setDialogsPinned into a synthetic
            // merged Runnable, so update the dialogs table directly on MessagesStorage's queue.
            if (msWrap == null) return;
            DispatchQueue q = msWrap.getStorageQueue();
            Runnable task = () -> {
                SQLiteDatabase db = null;
                SQLitePreparedStatement stmt = null;
                boolean inTx = false;
                try {
                    db = msWrap.getDatabase();
                    if (db == null) return;
                    inTx = db.beginTransaction();
                    stmt = db.executeFast("UPDATE dialogs SET pinned = ? WHERE did = ?");
                    if (stmt == null) return;
                    for (int i = 0; i < dids.size(); i++) {
                        stmt.requery();
                        stmt.bindInteger(1, nums.get(i));
                        stmt.bindLong(2, dids.get(i));
                        stmt.step();
                    }
                    db.commitTransaction();
                    inTx = false;
                } catch (Throwable t) {
                    Logger.e(t);
                } finally {
                    if (stmt != null) {
                        try { stmt.dispose(); } catch (Throwable ignored) {}
                    }
                    if (inTx && db != null) {
                        try { db.commitTransaction(); } catch (Throwable ignored) {}
                    }
                }
            };
            if (q == null) {
                Logger.w("LocalPinnedChats: storageQueue unavailable");
                return;
            }
            q.postRunnable(task);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static List<Long> getLocalPinnedDialogIds(int account) {
        synchronized (LOCK) {
            return loadLocalExtraPinsLocked(account, FOLDER_MAIN);
        }
    }

    public static void setLocalPinnedDialogIds(int account, List<Long> ids) {
        synchronized (LOCK) {
            saveLocalExtraPinsLocked(account, FOLDER_MAIN, copyDeduplicated(ids));
        }
    }

    static List<Long> loadLocalExtraPinsLocked(int account, int folderId) {
        long scope = folderScopeKey(account, folderId);
        List<Long> cached = LOCAL_EXTRA_PINS_CACHE.get(scope);
        if (cached != null) return new ArrayList<>(cached);
        if (!ConfigPreferences.isInitialized()) return new ArrayList<>();
        List<Long> parsed = parseDialogIdList(ConfigPreferences.getString(prefKeyForFolder(account, folderId)));
        LOCAL_EXTRA_PINS_CACHE.put(scope, new ArrayList<>(parsed));
        return parsed;
    }

    static void saveLocalExtraPinsLocked(int account, int folderId, List<Long> ids) {
        List<Long> copy = ids != null ? new ArrayList<>(ids) : new ArrayList<>();
        LOCAL_EXTRA_PINS_CACHE.put(folderScopeKey(account, folderId), copy);
        if (!ConfigPreferences.isInitialized()) return;
        String key = prefKeyForFolder(account, folderId);
        String serialized = serializeDialogIdList(copy);
        if (serialized.isEmpty()) {
            ConfigPreferences.remove(key);
        } else {
            ConfigPreferences.putString(key, serialized);
        }
    }

    static void removeLocalExtraPin(int account, long did) {
        if (did == 0L) return;
        synchronized (LOCK) {
            for (int folderId = FOLDER_MAIN; folderId <= FOLDER_ARCHIVED; folderId++) {
                List<Long> ids = loadLocalExtraPinsLocked(account, folderId);
                if (ids.remove(did)) {
                    saveLocalExtraPinsLocked(account, folderId, ids);
                }
            }
        }
    }
}
