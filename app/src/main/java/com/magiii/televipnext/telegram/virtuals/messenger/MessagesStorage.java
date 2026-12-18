package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;

import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.ConcurrentHashMap;

public class MessagesStorage {

    private static final Object MISSING_FIELD = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> ACCOUNT_FIELD_CACHE = new ConcurrentHashMap<>();
    private static volatile Object cachedMappingEpoch;

    Object messagesStorage;

    public MessagesStorage(Object obj) {
        messagesStorage = obj;
    }

    public Object getMessagesStorageObject() {
        return messagesStorage;
    }

    /**
     * Resolves {@code BaseController.currentAccount} from this storage instance, falling back to
     * {@link UserConfig#getSelectedAccount()} if unavailable.
     */
    public int getCurrentAccount() {
        int resolved = resolveAccountFromController(messagesStorage);
        return resolved >= 0 ? resolved : UserConfig.getSelectedAccount();
    }

    public static int resolveAccountFromController(Object controllerObj) {
        if (controllerObj == null) return -1;
        Object curEpoch = ObfuscationManager.peekCurrent();
        if (curEpoch != cachedMappingEpoch) {
            ACCOUNT_FIELD_CACHE.clear();
            cachedMappingEpoch = curEpoch;
        }
        Class<?> cls = controllerObj.getClass();
        Object cached = ACCOUNT_FIELD_CACHE.get(cls);
        if (cached == null) {
            Field resolved = findCurrentAccountField(cls);
            Object val = resolved != null ? resolved : MISSING_FIELD;
            Object prev = ACCOUNT_FIELD_CACHE.putIfAbsent(cls, val);
            cached = prev != null ? prev : val;
        }
        Field f = cached == MISSING_FIELD ? null : (Field) cached;
        if (f != null && f.getDeclaringClass().isInstance(controllerObj)) {
            try {
                int acc = f.getInt(controllerObj);
                if (acc >= 0) return acc;
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    static Field findCurrentAccountField(Class<?> cls) {
        if (cls == null) return null;
        String bcAcc = Obfuscate.getFieldName("BaseController", "currentAccount");
        String bfAcc = Obfuscate.getFieldName("BaseFragment", "currentAccount");
        for (String name : new String[]{bcAcc, bfAcc, "currentAccount"}) {
            if (name == null || name.isEmpty()) continue;
            Field f = ReflectHelper.findFieldIfExists(cls, name);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                f.setAccessible(true);
                return f;
            }
        }
        for (Class<?> superCls = cls.getSuperclass();
             superCls != null && superCls != Object.class;
             superCls = superCls.getSuperclass()) {
            Field unique = null;
            int count = 0;
            for (Field f : superCls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                    unique = f;
                    count++;
                    if (count > 1) break;
                }
            }
            if (count == 1 && unique != null) {
                unique.setAccessible(true);
                return unique;
            }
        }
        return null;
    }

    public SQLiteDatabase getDatabase() {
        if (messagesStorage == null) return null;
        try {
            String mName = Obfuscate.getMethodName("MessagesStorage", "getDatabase");
            if (mName != null && ReflectHelper.findMethodExactIfExists(messagesStorage.getClass(), mName) != null) {
                Object db = ReflectHelper.callMethod(messagesStorage, mName);
                if (db != null) return new SQLiteDatabase(db);
            }
            if (!"getDatabase".equals(mName)
                    && ReflectHelper.findMethodExactIfExists(messagesStorage.getClass(), "getDatabase") != null) {
                Object db = ReflectHelper.callMethod(messagesStorage, "getDatabase");
                if (db != null) return new SQLiteDatabase(db);
            }
        } catch (Throwable ignored) {}

        // Direct field lookup for R8-inlined getDatabase() (e.g. Telegram 13.4+, Plus, Nekogram, Momogram)
        try {
            String dbField = Obfuscate.getFieldName("MessagesStorage", "database");
            Field f = ReflectHelper.findFieldIfExists(messagesStorage.getClass(), dbField);
            if (f != null && !Modifier.isStatic(f.getModifiers())) {
                Object val = f.get(messagesStorage);
                if (val != null) return new SQLiteDatabase(val);
            }
        } catch (Throwable ignored) {}

        try {
            Class<?> dbCls = ClassLoad.getClass("org.telegram.SQLite.SQLiteDatabase", Utils.classLoader, false);
            if (dbCls != null) {
                for (Class<?> c = messagesStorage.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers()) && dbCls.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            Object val = f.get(messagesStorage);
                            if (val != null) return new SQLiteDatabase(val);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public DispatchQueue getStorageQueue() {
        if (messagesStorage == null) return null;
        try {
            String mName = Obfuscate.getMethodName("MessagesStorage", "getStorageQueue");
            if (mName != null && ReflectHelper.findMethodExactIfExists(messagesStorage.getClass(), mName) != null) {
                Object q = ReflectHelper.callMethod(messagesStorage, mName);
                if (q != null) return new DispatchQueue(q, "MessagesStorage.storageQueue");
            }
            if (!"getStorageQueue".equals(mName)
                    && ReflectHelper.findMethodExactIfExists(messagesStorage.getClass(), "getStorageQueue") != null) {
                Object q = ReflectHelper.callMethod(messagesStorage, "getStorageQueue");
                if (q != null) return new DispatchQueue(q, "MessagesStorage.storageQueue");
            }
        } catch (Throwable ignored) {}

        // Direct field lookup for R8-inlined getStorageQueue() (e.g. Telegram 13.4+, Plus, Nekogram, Momogram)
        try {
            String sqField = Obfuscate.getFieldName("MessagesStorage", "storageQueue");
            Field f = ReflectHelper.findFieldIfExists(messagesStorage.getClass(), sqField);
            if (f != null && !Modifier.isStatic(f.getModifiers())) {
                Object val = f.get(messagesStorage);
                if (val != null) return new DispatchQueue(val, "MessagesStorage.storageQueue");
            }
        } catch (Throwable ignored) {}

        try {
            Class<?> dqCls = ClassLoad.getClass("org.telegram.messenger.DispatchQueue", Utils.classLoader, false);
            if (dqCls != null) {
                for (Class<?> c = messagesStorage.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers()) && dqCls.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            Object val = f.get(messagesStorage);
                            if (val != null) return new DispatchQueue(val, "MessagesStorage.storageQueue");
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static MessagesStorage getInstance(int num) {
        Class<?> cls = ClassLoad.getClass(ClassNames.MESSAGES_STORAGE);
        if (cls == null) return new MessagesStorage(null);
        Method m = MappedReflect.resolveMethod(cls, "MessagesStorage", "getInstance", int.class);
        if (m != null && Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                return new MessagesStorage(m.invoke(null, num));
            } catch (Throwable ignored) {}
        }
        return new MessagesStorage(null);
    }

    public static MessagesStorage getMessagesStorage() {
        return getInstance(UserConfig.getSelectedAccount());
    }

}
