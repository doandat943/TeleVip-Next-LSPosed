package com.magiii.televipnext.features.chats.pinned;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Package-internal Telegram {@code MessagesController}, {@code MessagesStorage}, {@code Dialog},
 * and {@code NotificationCenter} reflection helpers for {@link LocalPinnedChats}.
 */
final class LocalPinnedChatsReflect {

    private static volatile int cachedDialogsNeedReloadId = Integer.MIN_VALUE;
    private static volatile Method cachedReorderMethod;
    private static volatile Method cachedSortDialogsMethod;
    private static volatile Method cachedGetDialogsMethod;
    private static volatile Method cachedLsaGetMethod;
    private static volatile Method cachedLsaSizeMethod;
    private static volatile Method cachedLsaValueAtMethod;
    private static volatile Method cachedSetDialogsPinnedMethod;
    private static volatile Class<?> cachedMsgCtrlClass;
    private static volatile Class<?> cachedMsgStorageClass;
    private static volatile Class<?> cachedDialogFolderClass;
    private static volatile boolean dialogFolderClassResolved = false;

    private LocalPinnedChatsReflect() {}

    static boolean isCalledFromMessagesController(Class<?> mcCls, String pinMethodName) {
        if (mcCls == null || pinMethodName == null) return false;
        if (Boolean.TRUE.equals(LocalPinnedChats.IN_INTERNAL_SORT.get())) return true;
        String mcName = mcCls.getName();
        String selfPrefix = LocalPinnedChats.class.getName();
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        int checked = 0;
        for (StackTraceElement ste : stack) {
            if (ste == null) continue;
            String clsName = ste.getClassName();
            if (clsName.startsWith(selfPrefix)
                    || "dalvik.system.VMStack".equals(clsName)
                    || "java.lang.Thread".equals(clsName)
                    || clsName.startsWith("io.github.libxposed")
                    || clsName.startsWith("LSPHooker_")) {
                continue;
            }
            if (mcName.equals(clsName) && pinMethodName.equals(ste.getMethodName())) {
                continue;
            }
            if (mcName.equals(clsName)) {
                return true;
            }
            if (++checked >= 12) {
                break;
            }
        }
        return false;
    }

    static boolean hasPinnedNumCollision(Object mc, int folderId, Set<Long> localSet, int localCount) {
        List<?> dialogs = getDialogsForFolderOrDict(mc, folderId);
        if (dialogs == null || localCount <= 0) return false;
        List<Integer> cloudPinnedNums = new ArrayList<>();
        for (Object d : dialogs) {
            if (d == null || isFolderDialog(d) || !isDialogPinned(d)) continue;
            long did = extractDialogId(d);
            if (did == 0L || LocalPinnedChats.isEncryptedDialog(did) || localSet.contains(did)) continue;
            cloudPinnedNums.add(getDialogPinnedNum(d));
        }
        return LocalPinnedChats.detectPinnedNumCollision(cloudPinnedNums, localCount);
    }

    static List<Long> collectCloudPinnedIds(Object mc, int folderId, List<Long> localIds) {
        Set<Long> localSet = new HashSet<>(localIds);
        List<Long> all = collectAllPinnedIdsInDisplayOrder(mc, folderId);
        List<Long> cloud = new ArrayList<>();
        for (Long id : all) {
            if (!localSet.contains(id)) {
                cloud.add(id);
            }
        }
        return cloud;
    }

    static List<Long> collectAllPinnedIdsInDisplayOrder(Object mc, int folderId) {
        List<?> dialogs = getDialogsForFolderOrDict(mc, folderId);
        if (dialogs == null || dialogs.isEmpty()) return new ArrayList<>();
        List<Object> pinned = new ArrayList<>();
        for (Object d : dialogs) {
            if (d == null || isFolderDialog(d)) continue;
            if (!isDialogPinned(d)) continue;
            long did = extractDialogId(d);
            if (did == 0L || LocalPinnedChats.isEncryptedDialog(did)) continue;
            pinned.add(d);
        }
        pinned.sort((a, b) -> Integer.compare(getDialogPinnedNum(b), getDialogPinnedNum(a)));
        List<Long> ids = new ArrayList<>(pinned.size());
        for (Object d : pinned) {
            long did = extractDialogId(d);
            if (did != 0L && !ids.contains(did)) ids.add(did);
        }
        return ids;
    }

    private static List<?> getDialogsForFolderOrDict(Object mc, int folderId) {
        List<?> dialogs = getDialogsForFolder(mc, folderId);
        if (dialogs != null && !dialogs.isEmpty()) {
            return dialogs;
        }
        try {
            Object dict = getDialogsDict(mc);
            if (dict == null) return dialogs;
            Method sizeM = getLsaSizeMethod(dict.getClass());
            Method valAtM = getLsaValueAtMethod(dict.getClass());
            if (sizeM == null || valAtM == null) return dialogs;
            int size = (Integer) sizeM.invoke(dict);
            if (size <= 0) return dialogs;
            List<Object> out = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                Object d = valAtM.invoke(dict, i);
                if (d != null && getDialogFolderId(d) == folderId) {
                    out.add(d);
                }
            }
            return out;
        } catch (Throwable ignored) {}
        return dialogs;
    }

    private static Object getDialogsDict(Object mc) {
        if (mc == null) return null;
        try {
            String dictField = Obfuscate.getFieldName("MessagesController", "dialogs_dict");
            Field f = ReflectHelper.findFieldIfExists(mc.getClass(), dictField);
            return f != null ? f.get(mc) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static List<?> getDialogsForFolder(Object mc, int folderId) {
        try {
            Method m = getGetDialogsMethod(mc.getClass());
            if (m == null) return null;
            Object res = m.invoke(mc, folderId);
            return res instanceof List<?> ? (List<?>) res : null;
        } catch (Throwable t) {
            return null;
        }
    }

    static void invokeSortDialogs(Object mc) {
        try {
            Method m = getSortDialogsMethod(mc.getClass());
            if (m == null) return;
            Object emptyChats = null;
            try {
                Class<?> lsaCls = ClassLoad.getClass(ClassNames.LONG_SPARES_ARRAY, Utils.classLoader, false);
                if (lsaCls != null) {
                    emptyChats = lsaCls.getDeclaredConstructor().newInstance();
                }
            } catch (Throwable ignored) {}
            LocalPinnedChats.IN_INTERNAL_SORT.set(Boolean.TRUE);
            m.invoke(mc, new Object[]{emptyChats});
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            LocalPinnedChats.IN_INTERNAL_SORT.remove();
        }
    }

    static void invokeReorderPinnedDialogs(Object mc, int folderId) {
        try {
            Method m = getReorderPinnedDialogsMethod(mc.getClass());
            if (m == null) return;
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 3 && p[1] == long.class) {
                m.invoke(mc, folderId, 0L, null);
            } else if (p.length == 3) {
                m.invoke(mc, folderId, null, 0L);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static void postDialogsNeedReload(int account) {
        try {
            int notifId = getDialogsNeedReloadId();
            if (notifId < 0) return;
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (ncCls == null) return;
            String getInst = Obfuscate.getMethodName("NotificationCenter", "getInstance");
            if (ReflectHelper.findMethodExactIfExists(ncCls, getInst, int.class) == null) return;
            Object instance = ReflectHelper.callStaticMethod(ncCls, getInst, account);
            if (instance == null) return;
            String postName = Obfuscate.getMethodName("NotificationCenter", "postNotificationName");
            Method postMethod = postName != null
                    ? ReflectHelper.findMethodExactIfExists(ncCls, postName, int.class, Object[].class)
                    : null;
            boolean reversed = false;
            if (postMethod == null && postName != null) {
                postMethod = ReflectHelper.findMethodExactIfExists(ncCls, postName, Object[].class, int.class);
                if (postMethod != null) {
                    reversed = true;
                }
            }
            if (postMethod == null && !"postNotificationName".equals(postName)) {
                postMethod = ReflectHelper.findMethodExactIfExists(ncCls, "postNotificationName", int.class, Object[].class);
            }
            if (postMethod == null) return;
            postMethod.setAccessible(true);
            if (reversed) {
                postMethod.invoke(instance, (Object) new Object[0], notifId);
            } else {
                postMethod.invoke(instance, notifId, (Object) new Object[0]);
            }
        } catch (Throwable ignored) {}
    }

    private static int getDialogsNeedReloadId() {
        if (cachedDialogsNeedReloadId == Integer.MIN_VALUE) {
            try {
                Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
                String fName = Obfuscate.getFieldName("NotificationCenter", "dialogsNeedReload");
                if (ncCls != null && ReflectHelper.findFieldIfExists(ncCls, fName) != null) {
                    cachedDialogsNeedReloadId = ReflectHelper.getStaticIntField(ncCls, fName);
                } else {
                    cachedDialogsNeedReloadId = -1;
                }
            } catch (Throwable ignored) {
                cachedDialogsNeedReloadId = -1;
            }
        }
        return cachedDialogsNeedReloadId;
    }

    static Object lookupDialog(Object mc, long did) {
        try {
            Object dict = getDialogsDict(mc);
            if (dict == null) return null;
            Method getM = getLsaGetMethod(dict.getClass());
            return getM != null ? getM.invoke(dict, did) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    static List<Long> extractNonFolderDialogIds(List<?> dialogs) {
        List<Long> ids = new ArrayList<>(dialogs.size());
        for (Object d : dialogs) {
            if (d == null || isFolderDialog(d)) continue;
            long did = extractDialogId(d);
            if (did != 0L && !LocalPinnedChats.isEncryptedDialog(did) && !ids.contains(did)) {
                ids.add(did);
            }
        }
        return ids;
    }

    static boolean isFolderDialog(Object d) {
        if (!dialogFolderClassResolved) {
            cachedDialogFolderClass = ClassLoad.getClass(ClassNames.TLRPC_TL_DIALOG_FOLDER, Utils.classLoader, false);
            dialogFolderClassResolved = true;
        }
        return cachedDialogFolderClass != null && cachedDialogFolderClass.isInstance(d);
    }

    static long extractDialogId(Object dialog) {
        long did = MappedReflect.getLong(dialog, "TLRPC$Dialog", "id", 0L);
        if (did != 0L) return did;
        Object peer = MappedReflect.getObject(dialog, "TLRPC$Dialog", "peer");
        return extractPeerDialogId(peer);
    }

    static long extractPeerDialogId(Object peer) {
        return extractPeerDialogIdByKey(peer, "TLRPC$Peer");
    }

    static long extractInputPeerDialogId(Object inputPeer) {
        return extractPeerDialogIdByKey(inputPeer, "TLRPC$InputPeer");
    }

    static long extractInputDialogPeerId(Object inputDialogPeer) {
        if (inputDialogPeer == null) return 0L;
        Object inputPeer = MappedReflect.getObject(inputDialogPeer, "TLRPC$TL_inputDialogPeer", "peer");
        return extractInputPeerDialogId(inputPeer);
    }

    private static long extractPeerDialogIdByKey(Object peer, String classKey) {
        if (peer == null) return 0L;
        long uid = MappedReflect.getLong(peer, classKey, "user_id", 0L);
        if (uid != 0L) return uid;
        long cid = MappedReflect.getLong(peer, classKey, "chat_id", 0L);
        if (cid != 0L) return -cid;
        long chId = MappedReflect.getLong(peer, classKey, "channel_id", 0L);
        return chId != 0L ? -chId : 0L;
    }

    static int getDialogFolderId(Object d) {
        return MappedReflect.getInt(d, "TLRPC$Dialog", "folder_id", 0);
    }

    static boolean isDialogPinned(Object d) {
        return MappedReflect.getBoolean(d, "TLRPC$Dialog", "pinned", false);
    }

    static int getDialogPinnedNum(Object d) {
        return MappedReflect.getInt(d, "TLRPC$Dialog", "pinnedNum", 0);
    }

    static void setDialogPinnedState(Object d, boolean pinned, int pinnedNum) {
        if (d == null) return;
        MappedReflect.setBoolean(d, "TLRPC$Dialog", "pinned", pinned);
        MappedReflect.setInt(d, "TLRPC$Dialog", "pinnedNum", pinnedNum);
    }

    static int getRealServerPinLimit(int account, int folderId) {
        boolean premium = TelePremium.isRealServerPremium(account);
        if (folderId == LocalPinnedChats.FOLDER_ARCHIVED) {
            return premium
                    ? LocalPinnedChats.PREMIUM_ARCHIVED_SERVER_PIN_LIMIT
                    : LocalPinnedChats.DEFAULT_ARCHIVED_SERVER_PIN_LIMIT;
        }
        return premium
                ? LocalPinnedChats.PREMIUM_SERVER_PIN_LIMIT
                : LocalPinnedChats.DEFAULT_SERVER_PIN_LIMIT;
    }

    static Integer getRequestFolderId(Object request, String mappingOwner) {
        if (request == null) return null;
        try {
            Field folder = MappedReflect.resolveField(request.getClass(), mappingOwner, "folder_id");
            if (folder == null || folder.getType() != int.class) return null;
            return folder.getInt(request);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static int getAccountIndex(Object baseController) {
        int resolved = MessagesStorage.resolveAccountFromController(baseController);
        if (resolved >= 0) return resolved;
        return MappedReflect.getInt(baseController, "BaseController", "currentAccount",
                UserConfig.getSelectedAccount());
    }

    static List<Long> castLongList(List<?> raw) {
        List<Long> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof Long) out.add((Long) item);
        }
        return out;
    }

    static Object getRawStorageObject(MessagesStorage wrapper) {
        if (wrapper == null) return null;
        try {
            Field f = MessagesStorage.class.getDeclaredField("messagesStorage");
            f.setAccessible(true);
            return f.get(wrapper);
        } catch (Throwable t) {
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Method Lookup Helpers
    // -------------------------------------------------------------------------

    static Class<?> getMessagesControllerClass() {
        if (cachedMsgCtrlClass == null) {
            cachedMsgCtrlClass = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        }
        return cachedMsgCtrlClass;
    }

    static Class<?> getMessagesStorageClass() {
        if (cachedMsgStorageClass == null) {
            cachedMsgStorageClass = ClassLoad.getClass(ClassNames.MESSAGES_STORAGE, Utils.classLoader, false);
        }
        return cachedMsgStorageClass;
    }

    static Method findZeroArgIntMethod(Class<?> cls, String name) {
        for (Method m : cls.getDeclaredMethods()) {
            int mods = m.getModifiers();
            if (!Modifier.isStatic(mods) && !Modifier.isAbstract(mods) && m.getName().equals(name)
                    && m.getParameterCount() == 0 && m.getReturnType() == int.class) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    static Method findPinDialogMethod(Class<?> mcCls, String name) {
        if (name == null) return null;
        for (Method m : mcCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                    && m.getReturnType() == boolean.class) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 4 && p[0] == long.class && p[1] == boolean.class && p[3] == long.class) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    static Method getReorderPinnedDialogsMethod(Class<?> mcCls) {
        if (cachedReorderMethod != null) return cachedReorderMethod;
        String name = Obfuscate.getMethodName("MessagesController", "reorderPinnedDialogs");
        if (name == null) return null;
        for (Method m : mcCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                    && m.getReturnType() == void.class) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3 && p[0] == int.class
                        && ((p[1] == ArrayList.class && p[2] == long.class)
                        || (p[1] == long.class && p[2] == ArrayList.class))) {
                    m.setAccessible(true);
                    cachedReorderMethod = m;
                    return m;
                }
            }
        }
        return null;
    }

    static Method getSortDialogsMethod(Class<?> mcCls) {
        if (cachedSortDialogsMethod != null) return cachedSortDialogsMethod;
        String name = Obfuscate.getMethodName("MessagesController", "sortDialogs");
        Class<?> lsaCls = ClassLoad.getClass(ClassNames.LONG_SPARES_ARRAY, Utils.classLoader, false);
        if (name == null || lsaCls == null) return null;
        Method m = ReflectHelper.findMethodExactIfExists(mcCls, name, lsaCls);
        if (m != null) {
            m.setAccessible(true);
            cachedSortDialogsMethod = m;
        }
        return m;
    }

    private static Method getGetDialogsMethod(Class<?> mcCls) {
        if (cachedGetDialogsMethod != null) return cachedGetDialogsMethod;
        String name = Obfuscate.getMethodName("MessagesController", "getDialogs");
        if (name == null) return null;
        Method m = ReflectHelper.findMethodExactIfExists(mcCls, name, int.class);
        if (m != null && ArrayList.class.isAssignableFrom(m.getReturnType())) {
            m.setAccessible(true);
            cachedGetDialogsMethod = m;
            return m;
        }
        return null;
    }

    private static Method getLsaGetMethod(Class<?> lsaCls) {
        if (cachedLsaGetMethod != null) return cachedLsaGetMethod;
        String name = Obfuscate.getMethodName("LongSparseArray", "get");
        if (name != null) {
            Method m = ReflectHelper.findMethodExactIfExists(lsaCls, name, long.class);
            if (m != null) {
                m.setAccessible(true);
                cachedLsaGetMethod = m;
                return m;
            }
        }
        for (Method m : lsaCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == Object.class
                    && m.getParameterCount() == 1 && m.getParameterTypes()[0] == long.class) {
                m.setAccessible(true);
                cachedLsaGetMethod = m;
                return m;
            }
        }
        return null;
    }

    private static Method getLsaSizeMethod(Class<?> lsaCls) {
        if (cachedLsaSizeMethod != null) return cachedLsaSizeMethod;
        Method exact = ReflectHelper.findMethodExactIfExists(lsaCls, "size");
        if (exact != null && exact.getReturnType() == int.class) {
            exact.setAccessible(true);
            cachedLsaSizeMethod = exact;
            return exact;
        }
        for (Method m : lsaCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == int.class
                    && m.getParameterCount() == 0 && !"hashCode".equals(m.getName())) {
                m.setAccessible(true);
                cachedLsaSizeMethod = m;
                return m;
            }
        }
        return null;
    }

    private static Method getLsaValueAtMethod(Class<?> lsaCls) {
        if (cachedLsaValueAtMethod != null) return cachedLsaValueAtMethod;
        Method exact = ReflectHelper.findMethodExactIfExists(lsaCls, "valueAt", int.class);
        if (exact != null && exact.getReturnType() == Object.class) {
            exact.setAccessible(true);
            cachedLsaValueAtMethod = exact;
            return exact;
        }
        for (Method m : lsaCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == Object.class
                    && m.getParameterCount() == 1 && m.getParameterTypes()[0] == int.class) {
                m.setAccessible(true);
                cachedLsaValueAtMethod = m;
                return m;
            }
        }
        return null;
    }

    static Method getSetDialogsPinnedMethod(Class<?> msCls) {
        if (cachedSetDialogsPinnedMethod != null) return cachedSetDialogsPinnedMethod;
        String name = Obfuscate.getMethodName("MessagesStorage", "setDialogsPinned");
        if (name == null) return null;
        Method m = ReflectHelper.findMethodExactIfExists(msCls, name, ArrayList.class, ArrayList.class);
        if (m != null) {
            m.setAccessible(true);
            cachedSetDialogsPinnedMethod = m;
        }
        return m;
    }

    static Method findTwoArgMethodMatching(
            Class<?> cls, String name, Class<?> typeA, Class<?> typeB) {
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                    && m.getReturnType() == void.class && m.getParameterCount() == 2) {
                Class<?>[] p = m.getParameterTypes();
                if ((p[0] == typeA && p[1] == typeB) || (p[0] == typeB && p[1] == typeA)) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }
}
