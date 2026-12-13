package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class UserConfig {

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
            if (ucCls != null && ReflectHelper.findFieldIfExists(ucCls, "MAX_ACCOUNT_COUNT") != null) {
                int count = ReflectHelper.getStaticIntField(ucCls, "MAX_ACCOUNT_COUNT");
                return Math.max(4, Math.min(32, count));
            }
        } catch (Throwable ignored) {}
        return 4;
    }

    public static UserConfig getUserConfig() {
        return getInstance(getSelectedAccount());
    }

    public Object get_UserConfig() {
        return userConfig;
    }

}
