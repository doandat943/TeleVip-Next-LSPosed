package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

import com.magiii.televipnext.xposed.ReflectHelper;

import com.magiii.televipnext.core.utils.MainThread;
public class NotificationCenter {

    private static int messagesDeleted = -1;
    private static int tlSchemeParseException = -1;
    private static int dialogsNeedReload = -1;
    private static volatile Class<?> cachedAccountLookupClass;
    private static volatile Field cachedCurrentAccountField;
    private static volatile Field cachedInstanceArrayField;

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
        if (messagesDeleted == -1) {
            try {
                Class<?> cls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, com.magiii.televipnext.core.utils.Utils.classLoader, false);
                if (cls != null) {
                    messagesDeleted = ReflectHelper.getStaticIntField(cls, Obfuscate.getFieldName("NotificationCenter", "messagesDeleted"));
                }
            } catch (Throwable ignored) {
                messagesDeleted = -2;
            }
        }
        return messagesDeleted;
    }

    public static int getTlSchemeParseException() {
        if (tlSchemeParseException == -1) {
            try {
                Class<?> cls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, com.magiii.televipnext.core.utils.Utils.classLoader, false);
                if (cls != null) {
                    tlSchemeParseException = ReflectHelper.getStaticIntField(cls, Obfuscate.getFieldName("NotificationCenter", "tlSchemeParseException"));
                }
            } catch (Throwable ignored) {
                tlSchemeParseException = -2;
            }
        }
        return tlSchemeParseException;
    }

    public static int getDialogsNeedReload() {
        if (dialogsNeedReload == -1) {
            try {
                Class<?> cls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, com.magiii.televipnext.core.utils.Utils.classLoader, false);
                if (cls != null) {
                    String mapped = Obfuscate.getFieldName("NotificationCenter", "dialogsNeedReload");
                    String fieldName = (mapped != null && !mapped.isEmpty() && ReflectHelper.findFieldIfExists(cls, mapped) != null)
                            ? mapped : "dialogsNeedReload";
                    dialogsNeedReload = ReflectHelper.findFieldIfExists(cls, fieldName) != null
                            ? ReflectHelper.getStaticIntField(cls, fieldName)
                            : -2;
                }
            } catch (Throwable ignored) {
                dialogsNeedReload = -2;
            }
        }
        return dialogsNeedReload;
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
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
