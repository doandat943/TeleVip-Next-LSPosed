package com.magiii.televipnext.telegram.virtuals.messenger;

import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class UserConfig {

    private static final int MIN_ACCOUNT_COUNT = 4;
    private static final int MAX_ACCOUNT_COUNT_CAP = 128;

    Object userConfig;

    public UserConfig(Object obl) {
        userConfig = obl;
    }

    public static int getSelectedAccount() {
        Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
        if (ucCls == null) return 0;
        Field f = MappedReflect.resolveField(ucCls, "UserConfig", "selectedAccount");
        if (f != null && Modifier.isStatic(f.getModifiers())) {
            try {
                return f.getInt(null);
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    public long getClientUserId() {
        if (userConfig == null) return 0L;
        Method m = MappedReflect.resolveMethod(userConfig.getClass(), "UserConfig", "getClientUserId");
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                Object res = m.invoke(userConfig);
                if (res instanceof Long) return (Long) res;
            } catch (Throwable ignored) {}
        }
        return MappedReflect.getLong(userConfig, "UserConfig", "clientUserId", 0L);
    }

    public TLRPC.User getCurrentUser() {
        if (userConfig == null) return new TLRPC.User(null);
        Method m = MappedReflect.resolveMethod(userConfig.getClass(), "UserConfig", "getCurrentUser");
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                return new TLRPC.User(m.invoke(userConfig));
            } catch (Throwable ignored) {}
        }
        return new TLRPC.User(null);
    }

    public static UserConfig getInstance(int num) {
        Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
        if (ucCls == null) return new UserConfig(null);
        Method m = MappedReflect.resolveMethod(ucCls, "UserConfig", "getInstance", int.class);
        if (m != null && Modifier.isStatic(m.getModifiers())) {
            try {
                m.setAccessible(true);
                return new UserConfig(m.invoke(null, num));
            } catch (Throwable ignored) {}
        }
        return new UserConfig(null);
    }

    public static int getMaxAccountCount() {
        try {
            Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
            return resolveMaxAccountCountFromClass(ucCls, ClientManager.getCurrent());
        } catch (Throwable ignored) {}
        return MIN_ACCOUNT_COUNT;
    }

    /**
     * Resolves a host {@code UserConfig} class's compiled account capacity from its static
     * {@code Instance} array/SparseArray (or {@code MAX_ACCOUNT_COUNT} fallback), clamped to
     * {@code [4, 128]}.
     */
    public static int resolveMaxAccountCountFromClass(Class<?> ucCls, ClientManager.Client client) {
        if (ucCls == null) return MIN_ACCOUNT_COUNT;

        Field mappedInstance = resolveStaticField(
                ucCls, MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE);
        if (mappedInstance != null) {
            if (isUserConfigArrayField(mappedInstance, ucCls)) {
                int len = readArrayLengthIfValid(mappedInstance);
                if (len >= MIN_ACCOUNT_COUNT) {
                    return clampAccountCount(len);
                }
            } else if (isSparseArrayField(mappedInstance)) {
                return resolveSparseArrayAccountCount(mappedInstance, client);
            } else {
                Method customGet = resolveCustomAccountMapGetMethod(mappedInstance.getType());
                if (customGet != null) {
                    return resolveCustomAccountMapCount(mappedInstance, customGet);
                }
            }
        }

        Field arrayField = findStaticFieldByKind(ucCls, true);
        if (arrayField != null) {
            int len = readArrayLengthIfValid(arrayField);
            if (len >= MIN_ACCOUNT_COUNT) {
                return clampAccountCount(len);
            }
        }

        Field sparseField = findStaticFieldByKind(ucCls, false);
        if (sparseField != null) {
            return resolveSparseArrayAccountCount(sparseField, client);
        }

        Field maxField = ReflectHelper.findFieldIfExists(ucCls, "MAX_ACCOUNT_COUNT");
        if (maxField != null && Modifier.isStatic(maxField.getModifiers())
                && (maxField.getType() == int.class || maxField.getType() == Integer.class)) {
            try {
                maxField.setAccessible(true);
                Object raw = maxField.get(null);
                if (raw instanceof Number) {
                    int count = ((Number) raw).intValue();
                    if (count > 0) {
                        return clampAccountCount(count);
                    }
                }
            } catch (Throwable ignored) {}
        }

        return MIN_ACCOUNT_COUNT;
    }

    /**
     * Checks whether {@code account} already has an instantiated {@code UserConfig} entry in the
     * host's static {@code Instance} storage without lazily creating empty slots.
     */
    public static boolean isAccountSlotAllocated(int account) {
        if (account < 0) return false;
        try {
            Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
            if (ucCls == null) return account < MIN_ACCOUNT_COUNT;
            Field instanceField = resolveStaticField(
                    ucCls, MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE);
            if (instanceField != null
                    && !isUserConfigArrayField(instanceField, ucCls)
                    && !isSparseArrayField(instanceField)) {
                Method customGet = resolveCustomAccountMapGetMethod(instanceField.getType());
                if (customGet != null) {
                    instanceField.setAccessible(true);
                    Object raw = instanceField.get(null);
                    if (raw == null) return account < MIN_ACCOUNT_COUNT;
                    customGet.setAccessible(true);
                    return customGet.invoke(raw, account) != null;
                }
            }
            if (instanceField == null
                    || (!isUserConfigArrayField(instanceField, ucCls) && !isSparseArrayField(instanceField))) {
                instanceField = findStaticFieldByKind(ucCls, true);
                if (instanceField == null) {
                    instanceField = findStaticFieldByKind(ucCls, false);
                }
            }
            if (instanceField == null) return account < MIN_ACCOUNT_COUNT;
            instanceField.setAccessible(true);
            Object raw = instanceField.get(null);
            if (raw == null) return account < MIN_ACCOUNT_COUNT;
            if (raw.getClass().isArray()) {
                return account < Array.getLength(raw) && Array.get(raw, account) != null;
            }
            if (raw instanceof SparseArray<?>) {
                return ((SparseArray<?>) raw).get(account) != null;
            }
        } catch (Throwable ignored) {}
        return account < MIN_ACCOUNT_COUNT;
    }

    private static int clampAccountCount(int count) {
        return Math.max(MIN_ACCOUNT_COUNT, Math.min(MAX_ACCOUNT_COUNT_CAP, count));
    }

    private static Field resolveStaticField(Class<?> cls, String classKey, String rawFieldName) {
        String mapped = Obfuscate.getFieldName(classKey, rawFieldName);
        if (mapped != null && !mapped.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(cls, mapped);
            if (f != null && Modifier.isStatic(f.getModifiers())) {
                return f;
            }
        }
        if (!rawFieldName.equals(mapped)) {
            Field f = ReflectHelper.findFieldIfExists(cls, rawFieldName);
            if (f != null && Modifier.isStatic(f.getModifiers())) {
                return f;
            }
        }
        return null;
    }

    private static Field findStaticFieldByKind(Class<?> ucCls, boolean matchArray) {
        for (Field f : ucCls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            if (matchArray ? isUserConfigArrayField(f, ucCls) : isSparseArrayField(f)) {
                return f;
            }
        }
        return null;
    }

    private static boolean isUserConfigArrayField(Field f, Class<?> ucCls) {
        Class<?> type = f.getType();
        return type.isArray() && type.getComponentType() == ucCls;
    }

    private static boolean isSparseArrayField(Field f) {
        Class<?> type = f.getType();
        return type == SparseArray.class
                || SparseArray.class.isAssignableFrom(type)
                || "android.util.SparseArray".equals(type.getName());
    }

    private static int readArrayLengthIfValid(Field arrayField) {
        try {
            arrayField.setAccessible(true);
            Object arr = arrayField.get(null);
            if (arr != null && arr.getClass().isArray()) {
                int len = Array.getLength(arr);
                if (len >= MIN_ACCOUNT_COUNT) {
                    return len;
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    private static int resolveSparseArrayAccountCount(Field sparseField, ClientManager.Client client) {
        if (client == ClientManager.Client.Nagram || isNagramExtendedAccountsMapped()) {
            return MAX_ACCOUNT_COUNT_CAP;
        }
        return resolveDynamicSparseArrayCount(sparseField);
    }

    private static boolean isNagramExtendedAccountsMapped() {
        String resolved = Obfuscate.getClassName(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS);
        return resolved != null
                && !resolved.isEmpty()
                && !MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS.equals(resolved);
    }

    private static int resolveDynamicSparseArrayCount(Field sparseField) {
        int activeCount = 0;
        int maxKey = -1;
        try {
            sparseField.setAccessible(true);
            Object raw = sparseField.get(null);
            if (raw instanceof SparseArray<?>) {
                SparseArray<?> sa = (SparseArray<?>) raw;
                int size = sa.size();
                for (int i = 0; i < size; i++) {
                    if (sa.valueAt(i) != null) {
                        activeCount++;
                        int key = sa.keyAt(i);
                        if (key > maxKey) {
                            maxKey = key;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        int estimated = Math.max(activeCount + 4, maxKey + 4);
        return clampAccountCount(Math.max(16, estimated));
    }

    private static Method resolveCustomAccountMapGetMethod(Class<?> mapCls) {
        if (mapCls == null) return null;
        String mapped = Obfuscate.getMethodName("UserConfigInstanceMap", "get");
        if (mapped == null || mapped.isEmpty()) return null;
        try {
            Method m = mapCls.getDeclaredMethod(mapped, int.class);
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == Object.class) {
                return m;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int resolveCustomAccountMapCount(Field mapField, Method getMethod) {
        int activeCount = 0;
        int maxKey = -1;
        try {
            mapField.setAccessible(true);
            Object raw = mapField.get(null);
            if (raw != null) {
                getMethod.setAccessible(true);
                for (int i = 0; i < MAX_ACCOUNT_COUNT_CAP; i++) {
                    if (getMethod.invoke(raw, i) != null) {
                        activeCount++;
                        maxKey = i;
                    }
                }
            }
        } catch (Throwable ignored) {}
        int estimated = Math.max(activeCount + 4, maxKey + 4);
        return clampAccountCount(Math.max(16, estimated));
    }

    public static UserConfig getUserConfig() {
        return getInstance(getSelectedAccount());
    }

    public Object get_UserConfig() {
        return userConfig;
    }

}
