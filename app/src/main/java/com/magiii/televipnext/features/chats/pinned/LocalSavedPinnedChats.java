package com.magiii.televipnext.features.chats.pinned;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class LocalSavedPinnedChats {

    static final int FLAG_SAVED_DIALOG_PINNED = 0x04;
    private static final String PREF_KEY_PREFIX = "LocalSavedPinnedDialogIds_";

    private static final Object LOCK = new Object();
    private static final ThreadLocal<Boolean> IN_USER_SAVED_REORDER = new ThreadLocal<>();
    private static final Map<Integer, List<Long>> LAST_CLOUD_ORDER = new ConcurrentHashMap<>();

    private static volatile boolean hooked = false;

    static final class RemoteMergePlan {
        final List<Long> newLocal;
        final List<Long> mergedOrder;

        RemoteMergePlan(List<Long> newLocal, List<Long> mergedOrder) {
            this.newLocal = newLocal;
            this.mergedOrder = mergedOrder;
        }
    }

    static final class SavedDialogsResponsePlan {
        final List<Integer> targetOrder;
        final Set<Integer> indicesToMarkPinned;

        SavedDialogsResponsePlan(List<Integer> targetOrder, Set<Integer> indicesToMarkPinned) {
            this.targetOrder = targetOrder;
            this.indicesToMarkPinned = indicesToMarkPinned;
        }
    }

    private LocalSavedPinnedChats() {}

    static void init() {
        if (hooked) return;
        hooked = true;
        try {
            hookSavedMessagesController();
        } catch (Throwable t) {
            hooked = false;
            Logger.e(t);
        }
    }

    private static void hookSavedMessagesController() {
        Class<?> smcCls = ClassLoad.getClass(ClassNames.SAVED_MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (smcCls == null) return;

        String toServerName = Obfuscate.getMethodName("SavedMessagesController", "updatePinnedOrderToServer");
        Method toServerMethod = findExactMethod(smcCls, toServerName, "updatePinnedOrderToServer", void.class, ArrayList.class);
        if (toServerMethod != null) {
            HMethod.hookMethod(toServerMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (LocalPinnedChats.isEnabled()) {
                        IN_USER_SAVED_REORDER.set(Boolean.TRUE);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    IN_USER_SAVED_REORDER.remove();
                }
            });
        }

        String updateOrderName = Obfuscate.getMethodName("SavedMessagesController", "updatePinnedOrder");
        Method updateOrderMethod = findExactMethod(
                smcCls, updateOrderName, "updatePinnedOrder", boolean.class, ArrayList.class, ArrayList.class);
        if (updateOrderMethod != null) {
            HMethod.hookMethod(updateOrderMethod, new BaseMethodHook() {
                @Override
                @SuppressWarnings("unchecked")
                protected void beforeMethod(MethodHookParam param) {
                    if (!LocalPinnedChats.isEnabled() || Boolean.TRUE.equals(IN_USER_SAVED_REORDER.get())) {
                        return;
                    }
                    if (param.args == null || param.args.length < 2 || !(param.args[1] instanceof List<?>)) {
                        return;
                    }
                    int account = resolveSavedControllerAccount(param.thisObject);
                    List<Long> remoteOrder = LocalPinnedChatsReflect.castLongList((List<?>) param.args[1]);
                    RemoteMergePlan plan;
                    synchronized (LOCK) {
                        List<Long> localIds = loadLocalSavedPinsLocked(account);
                        if (localIds.isEmpty()) {
                            LAST_CLOUD_ORDER.put(account, new ArrayList<>(remoteOrder));
                            return;
                        }
                        plan = mergeRemoteSavedOrderWithLocal(remoteOrder, localIds);
                        LAST_CLOUD_ORDER.put(account, new ArrayList<>(remoteOrder));
                        if (!plan.newLocal.equals(localIds)) {
                            saveLocalSavedPinsLocked(account, plan.newLocal);
                        }
                    }
                    if (!plan.mergedOrder.equals(remoteOrder)) {
                        param.args[1] = new ArrayList<>(plan.mergedOrder);
                    }
                }
            });
        }
    }

    static boolean handleOutgoingReorderPinnedSavedDialogs(int account, Object req) {
        Object orderObj = MappedReflect.getObject(req, "TLRPC$TL_messages_reorderPinnedSavedDialogs", "order");
        if (!(orderObj instanceof List<?>)) return false;

        List<?> orderList = (List<?>) orderObj;
        List<Long> visualOrder = new ArrayList<>(orderList.size());
        for (Object item : orderList) {
            long did = LocalPinnedChatsReflect.extractInputDialogPeerId(item);
            if (did != 0L && !visualOrder.contains(did)) {
                visualOrder.add(did);
            }
        }

        int serverLimit = LocalPinnedChatsReflect.getRealServerPinLimit(account, LocalPinnedChats.FOLDER_MAIN);
        LocalPinnedChats.ReorderPlan plan;
        synchronized (LOCK) {
            List<Long> lastCloud = LAST_CLOUD_ORDER.get(account);
            plan = LocalPinnedChats.planReorder(visualOrder, lastCloud, serverLimit);
            saveLocalSavedPinsLocked(account, plan.newLocal);
            LAST_CLOUD_ORDER.put(account, new ArrayList<>(plan.newCloud));
        }

        if (!plan.shouldSendCloudRpc) {
            return true;
        }
        LocalPinnedChats.trimListToLimit(orderList, serverLimit);
        return false;
    }

    static boolean isFirstPageSavedDialogsRequest(Object req) {
        if (req == null) return false;
        return MappedReflect.getInt(req, "TLRPC$TL_messages_getSavedDialogs", "offset_id", 0) == 0;
    }

    @SuppressWarnings("unchecked")
    static void handleSavedDialogsResponse(int account, Object response, boolean reconcileCloud) {
        if (response == null || !LocalPinnedChats.isEnabled()) return;
        if (response.getClass().getName().contains("NotModified")) return;
        String ownerKey;
        if (ClassLoad.isTlInstance(
                response, ClassNames.TL_MESSAGES_SAVED_DIALOGS_SLICE, "TL_messages_savedDialogsSlice")) {
            ownerKey = "TLRPC$TL_messages_savedDialogsSlice";
        } else if (ClassLoad.isTlInstance(
                response, ClassNames.TL_MESSAGES_SAVED_DIALOGS, "TL_messages_savedDialogs")) {
            ownerKey = "TLRPC$TL_messages_savedDialogs";
        } else {
            return;
        }

        Object dlgsObj = MappedReflect.getObject(response, ownerKey, "dialogs");
        if (!(dlgsObj instanceof List<?>)) return;
        List<Object> dialogs = (List<Object>) dlgsObj;
        if (dialogs.isEmpty()) return;

        List<Long> ids = new ArrayList<>(dialogs.size());
        List<Boolean> serverPinned = new ArrayList<>(dialogs.size());
        List<Long> cloudIds = new ArrayList<>();
        for (Object d : dialogs) {
            Object peer = MappedReflect.getObject(d, "TLRPC$savedDialog", "peer");
            long did = LocalPinnedChatsReflect.extractPeerDialogId(peer);
            boolean pinned = MappedReflect.getBoolean(d, "TLRPC$savedDialog", "pinned", false);
            ids.add(did);
            serverPinned.add(pinned);
            if (pinned && did != 0L && !cloudIds.contains(did)) {
                cloudIds.add(did);
            }
        }

        List<Long> localIds;
        synchronized (LOCK) {
            List<Long> stored = loadLocalSavedPinsLocked(account);
            if (reconcileCloud) {
                LAST_CLOUD_ORDER.put(account, new ArrayList<>(cloudIds));
                localIds = LocalPinnedChats.reconcileRemoteCloudPins(cloudIds, stored);
                if (!localIds.equals(stored)) {
                    saveLocalSavedPinsLocked(account, localIds);
                }
            } else {
                localIds = stored;
            }
        }
        if (localIds.isEmpty()) return;

        SavedDialogsResponsePlan plan = buildSavedDialogsResponseReorder(ids, serverPinned, localIds);
        if (plan.indicesToMarkPinned.isEmpty()) return;

        for (Integer idx : plan.indicesToMarkPinned) {
            Object d = dialogs.get(idx);
            if (d == null) continue;
            MappedReflect.setBoolean(d, "TLRPC$savedDialog", "pinned", true);
            int flags = MappedReflect.getInt(d, "TLRPC$savedDialog", "flags", 0);
            MappedReflect.setInt(d, "TLRPC$savedDialog", "flags", flags | FLAG_SAVED_DIALOG_PINNED);
        }

        List<Object> reordered = new ArrayList<>(dialogs.size());
        for (Integer idx : plan.targetOrder) {
            reordered.add(dialogs.get(idx));
        }
        dialogs.clear();
        dialogs.addAll(reordered);
    }

    static RemoteMergePlan mergeRemoteSavedOrderWithLocal(
            List<Long> remoteCloudOrder, List<Long> currentLocalExtra) {
        List<Long> cloud = remoteCloudOrder != null ? new ArrayList<>(remoteCloudOrder) : new ArrayList<>();
        List<Long> newLocal = LocalPinnedChats.reconcileRemoteCloudPins(cloud, currentLocalExtra);
        List<Long> merged = new ArrayList<>(cloud.size() + newLocal.size());
        Set<Long> seen = new HashSet<>();
        for (Long id : cloud) {
            if (id != null && id != 0L && seen.add(id)) merged.add(id);
        }
        for (Long id : newLocal) {
            if (id != null && id != 0L && seen.add(id)) merged.add(id);
        }
        return new RemoteMergePlan(newLocal, merged);
    }

    static SavedDialogsResponsePlan buildSavedDialogsResponseReorder(
            List<Long> dialogIds, List<Boolean> serverPinned, List<Long> localExtraIds) {
        int n = dialogIds != null ? dialogIds.size() : 0;
        if (n == 0 || serverPinned == null || serverPinned.size() != n
                || localExtraIds == null || localExtraIds.isEmpty()) {
            List<Integer> identity = new ArrayList<>(n);
            for (int i = 0; i < n; i++) identity.add(i);
            return new SavedDialogsResponsePlan(identity, Collections.emptySet());
        }

        Map<Long, Integer> idToIndex = new HashMap<>(n);
        List<Integer> cloudIndices = new ArrayList<>();
        Set<Integer> placed = new HashSet<>();
        for (int i = 0; i < n; i++) {
            Long id = dialogIds.get(i);
            if (id != null && id != 0L && !idToIndex.containsKey(id)) {
                idToIndex.put(id, i);
            }
            if (Boolean.TRUE.equals(serverPinned.get(i))) {
                cloudIndices.add(i);
                placed.add(i);
            }
        }

        List<Integer> localIndices = new ArrayList<>();
        Set<Integer> toMarkPinned = new HashSet<>();
        for (Long localId : localExtraIds) {
            Integer idx = idToIndex.get(localId);
            if (idx != null && !placed.contains(idx)) {
                localIndices.add(idx);
                placed.add(idx);
                toMarkPinned.add(idx);
            }
        }

        List<Integer> targetOrder = new ArrayList<>(n);
        targetOrder.addAll(cloudIndices);
        targetOrder.addAll(localIndices);
        for (int i = 0; i < n; i++) {
            if (!placed.contains(i)) {
                targetOrder.add(i);
            }
        }
        return new SavedDialogsResponsePlan(targetOrder, toMarkPinned);
    }

    private static int resolveSavedControllerAccount(Object controller) {
        if (controller == null) return UserConfig.getSelectedAccount();
        int acc = MappedReflect.getInt(controller, "SavedMessagesController", "currentAccount", -1);
        return acc >= 0 ? acc : UserConfig.getSelectedAccount();
    }

    private static Method findExactMethod(
            Class<?> cls, String mappedName, String rawName, Class<?> returnType, Class<?>... params) {
        Method m = mappedName != null
                ? ReflectHelper.findMethodExactIfExists(cls, mappedName, (Object[]) params)
                : null;
        if (m == null && !rawName.equals(mappedName)) {
            m = ReflectHelper.findMethodExactIfExists(cls, rawName, (Object[]) params);
        }
        return (m != null && m.getReturnType() == returnType) ? m : null;
    }

    private static List<Long> loadLocalSavedPinsLocked(int account) {
        if (!ConfigPreferences.isInitialized()) return new ArrayList<>();
        return LocalPinnedChats.parseDialogIdList(ConfigPreferences.getString(PREF_KEY_PREFIX + account));
    }

    private static void saveLocalSavedPinsLocked(int account, List<Long> ids) {
        if (!ConfigPreferences.isInitialized()) return;
        String serialized = LocalPinnedChats.serializeDialogIdList(ids);
        if (serialized.isEmpty()) {
            ConfigPreferences.remove(PREF_KEY_PREFIX + account);
        } else {
            ConfigPreferences.putString(PREF_KEY_PREFIX + account, serialized);
        }
    }
}
