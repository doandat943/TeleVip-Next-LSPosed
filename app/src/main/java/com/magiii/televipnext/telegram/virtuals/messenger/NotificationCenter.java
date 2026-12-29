package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

import com.magiii.televipnext.xposed.ReflectHelper;

import com.magiii.televipnext.core.utils.MainThread;
public class NotificationCenter {

    private static volatile int messagesDeleted = -1;
    private static volatile int tlSchemeParseException = -1;
    private static volatile int dialogsNeedReload = -1;
    private static volatile int dialogFiltersUpdated = -1;
    private static volatile int proxySettingsChanged = -1;
    private static volatile Object cachedMappingEpoch;
    private static volatile Class<?> cachedAccountLookupClass;
    private static volatile Field cachedCurrentAccountField;
    private static volatile Field cachedInstanceArrayField;

    private static void syncMappingEpoch() {
        Object cur = ObfuscationManager.peekCurrent();
        if (cur != cachedMappingEpoch) {
            synchronized (NotificationCenter.class) {
                if (cur != cachedMappingEpoch) {
                    messagesDeleted = -1;
                    tlSchemeParseException = -1;
                    dialogsNeedReload = -1;
                    dialogFiltersUpdated = -1;
                    proxySettingsChanged = -1;
                    cachedAccountLookupClass = null;
                    cachedCurrentAccountField = null;
                    cachedInstanceArrayField = null;
                    cachedMappingEpoch = cur;
                }
            }
        }
    }

    /**
     * Resolves the Telegram account index owning a {@code NotificationCenter} instance without
     * instantiating unused accounts. Falls back to {@link UserConfig#getSelectedAccount()}.
     */
    public static int resolveAccount(Object ncInstance) {
        int resolved = resolveAccountFromObject(ncInstance);
        return resolved >= 0 ? resolved : UserConfig.getSelectedAccount();
    }

    public static int resolveAccountFromObject(Object ncInstance) {
        if (ncInstance == null) return -1;
        syncMappingEpoch();
        Class<?> cls = ncInstance.getClass();
        Field accField;
        Field arrField;
        if (cachedAccountLookupClass == cls) {
            accField = cachedCurrentAccountField;
            arrField = cachedInstanceArrayField;
        } else {
            synchronized (NotificationCenter.class) {
                if (cachedAccountLookupClass != cls) {
                    accField = findAccountIntField(cls);
                    arrField = findStaticInstanceArrayField(cls);
                    cachedCurrentAccountField = accField;
                    cachedInstanceArrayField = arrField;
                    cachedAccountLookupClass = cls;
                } else {
                    accField = cachedCurrentAccountField;
                    arrField = cachedInstanceArrayField;
                }
            }
        }
        if (accField != null) {
            try {
                int acc = accField.getInt(ncInstance);
                if (acc >= 0) return acc;
            } catch (Throwable ignored) {
            }
        }
        if (arrField != null) {
            try {
                Object arr = arrField.get(null);
                if (arr != null && arr.getClass().isArray()) {
                    int len = Array.getLength(arr);
                    for (int i = 0; i < len; i++) {
                        if (Array.get(arr, i) == ncInstance) {
                            return i;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    private static Field findAccountIntField(Class<?> cls) {
        Field f = ReflectHelper.findFieldIfExists(cls, "currentAccount");
        if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static Field findStaticInstanceArrayField(Class<?> cls) {
        Field unique = null;
        int count = 0;
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())
                    && f.getType().isArray()
                    && f.getType().getComponentType() == cls) {
                unique = f;
                count++;
                if (count > 1) return null;
            }
        }
        if (count == 1 && unique != null) {
            unique.setAccessible(true);
            return unique;
        }
        return null;
    }

    public static int getMessagesDeleted() {
        syncMappingEpoch();
        if (messagesDeleted == -1) {
            messagesDeleted = resolveStaticIntConstant("messagesDeleted");
        }
        return messagesDeleted;
    }

    public static int getTlSchemeParseException() {
        syncMappingEpoch();
        if (tlSchemeParseException == -1) {
            tlSchemeParseException = resolveStaticIntConstant("tlSchemeParseException");
        }
        return tlSchemeParseException;
    }

    public static int getDialogsNeedReload() {
        syncMappingEpoch();
        if (dialogsNeedReload == -1) {
            dialogsNeedReload = resolveStaticIntConstant("dialogsNeedReload");
        }
        return dialogsNeedReload;
    }

    public static int getDialogFiltersUpdated() {
        syncMappingEpoch();
        if (dialogFiltersUpdated == -1) {
            dialogFiltersUpdated = resolveStaticIntConstant("dialogFiltersUpdated");
        }
        return dialogFiltersUpdated;
    }

    public static void postDialogFiltersUpdated(int account) {
        int notifId = getDialogFiltersUpdated();
        if (notifId < 0) return;
        Runnable task = () -> postNotificationOnCurrentThread(account, notifId, new Object[0]);
        if (MainThread.isMainThread()) {
            task.run();
        } else {
            MainThread.post(task);
        }
    }

    public static int getProxySettingsChanged() {
        syncMappingEpoch();
        if (proxySettingsChanged == -1) {
            proxySettingsChanged = resolveStaticIntConstant("proxySettingsChanged");
        }
        return proxySettingsChanged;
    }

    private static int resolveStaticIntConstant(String rawFieldName) {
        try {
            Class<?> cls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (cls == null) return -1;
            Field f = MappedReflect.resolveField(cls, "NotificationCenter", rawFieldName);
            if (f != null && Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                return f.getInt(null);
            }
            return -2;
        } catch (Throwable ignored) {
            return -2;
        }
    }

    /**
     * Posts Telegram's {@code dialogsNeedReload} notification on the main thread to refresh unread badges.
     */
    public static void postDialogsNeedReload(int account) {
        int notifId = getDialogsNeedReload();
        if (notifId < 0) return;
        Runnable task = () -> postNotificationOnCurrentThread(account, notifId, new Object[0]);
        if (MainThread.isMainThread()) {
            task.run();
        } else {
            MainThread.post(task);
        }
    }

    /**
     * Posts Telegram's {@code messagesDeleted} notification on the main thread so open chats drop local messages.
     */
    public static void postMessagesDeleted(int account, ArrayList<Integer> msgIds, long channelId) {
        if (msgIds == null || msgIds.isEmpty()) return;
        int notifId = getMessagesDeleted();
        if (notifId < 0) return;

        MainThread.post(() -> {
            ShowDeletedMessages.allowLocalDeleteIds(account, channelId, msgIds, 3000L);
            postNotificationOnCurrentThread(account, notifId,
                    new Object[]{msgIds, channelId, Boolean.FALSE, Boolean.FALSE, Boolean.FALSE, 0});
        });
    }

    /**
     * Posts Telegram's global {@code proxySettingsChanged} notification on the main thread
     * so top-bar proxy icons and open {@code ProxyListActivity} instances refresh immediately.
     */
    public static void postProxySettingsChanged() {
        int notifId = getProxySettingsChanged();
        if (notifId < 0) return;
        Runnable task = () -> postGlobalNotificationOnCurrentThread(notifId, new Object[0]);
        if (MainThread.isMainThread()) {
            task.run();
        } else {
            MainThread.post(task);
        }
    }

    private static void postGlobalNotificationOnCurrentThread(int notifId, Object[] payload) {
        try {
            Class<?> cls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (cls == null) return;
            Method getGlobal = MappedReflect.resolveMethod(cls, "NotificationCenter", "getGlobalInstance");
            if (getGlobal == null || !Modifier.isStatic(getGlobal.getModifiers())) return;
            Object instance = getGlobal.invoke(null);
            if (instance == null) return;
            invokePostNotification(cls, instance, notifId, payload);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void postNotificationOnCurrentThread(int account, int notifId, Object[] payload) {
        try {
            Class<?> cls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (cls == null) return;
            String getInst = Obfuscate.getMethodName("NotificationCenter", "getInstance");
            Object instance = null;
            if (getInst != null && ReflectHelper.findMethodExactIfExists(cls, getInst, int.class) != null) {
                instance = ReflectHelper.callStaticMethod(cls, getInst, account);
            } else if (ReflectHelper.findMethodExactIfExists(cls, "getInstance", int.class) != null) {
                instance = ReflectHelper.callStaticMethod(cls, "getInstance", account);
            }
            if (instance == null) return;
            invokePostNotification(cls, instance, notifId, payload);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void invokePostNotification(Class<?> cls, Object instance, int notifId, Object[] payload)
            throws Exception {
        String postName = Obfuscate.getMethodName("NotificationCenter", "postNotificationName");
        Method postMethod = postName != null
                ? ReflectHelper.findMethodExactIfExists(cls, postName, int.class, Object[].class)
                : null;
        boolean reversed = false;
        if (postMethod == null && postName != null) {
            postMethod = ReflectHelper.findMethodExactIfExists(cls, postName, Object[].class, int.class);
            if (postMethod != null) {
                reversed = true;
            }
        }
        if (postMethod == null && !"postNotificationName".equals(postName)) {
            postMethod = ReflectHelper.findMethodExactIfExists(cls, "postNotificationName", int.class, Object[].class);
        }
        if (postMethod == null) return;
        postMethod.setAccessible(true);
        Object[] safePayload = payload != null ? payload : new Object[0];
        if (reversed) {
            postMethod.invoke(instance, (Object) safePayload, notifId);
        } else {
            postMethod.invoke(instance, notifId, (Object) safePayload);
        }
    }
}
