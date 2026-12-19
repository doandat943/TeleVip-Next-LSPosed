package com.magiii.televipnext.telegram.clients;

import android.content.Context;
import android.content.SharedPreferences;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.config.NativeMappingKeys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;

public class Nagram {

    private static final String PREFS_NA_CONFIG = "nkmrcfg";
    private static final String KEY_SHOW_HIDDEN_FEATURE = "ShowHiddenFeature";
    private static final String CLASS_NA_CONFIG = "xyz.nextalone.nagram.NaConfig";

    public static boolean isHiddenFeatureEnabled(Context context) {
        if (context == null) return false;
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NA_CONFIG, Context.MODE_PRIVATE);
            return prefs != null && prefs.getBoolean(KEY_SHOW_HIDDEN_FEATURE, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean enableHiddenFeatures() {
        return enableHiddenFeatureOnConfigClass(ClassLoad.getClass(CLASS_NA_CONFIG));
    }

    static boolean enableHiddenFeatureOnConfigClass(Class<?> naConfigCls) {
        if (naConfigCls == null) return false;
        try {
            Field[] fields = naConfigCls.getDeclaredFields();
            for (Field f : fields) {
                if (!Modifier.isStatic(f.getModifiers())
                        || !Collection.class.isAssignableFrom(f.getType())) {
                    continue;
                }
                f.setAccessible(true);
                Object val = f.get(null);
                if (!(val instanceof Collection<?>)) continue;
                for (Object item : (Collection<?>) val) {
                    if (item != null && isShowHiddenFeatureConfigItem(item)) {
                        return invokeSetConfigBoolTrue(item);
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    private static boolean isShowHiddenFeatureConfigItem(Object obj) {
        for (Class<?> cur = obj.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType() != String.class) continue;
                try {
                    f.setAccessible(true);
                    if (KEY_SHOW_HIDDEN_FEATURE.equals(f.get(obj))) {
                        return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    private static boolean invokeSetConfigBoolTrue(Object configItem) {
        Class<?> itemCls = configItem.getClass();
        Method setMethod = ReflectHelper.findMethodInHierarchy(itemCls, "setConfigBool", false, boolean.class);
        if (setMethod == null) {
            String mapped = Obfuscate.getMethodName(NativeMappingKeys.NEKO_CONFIG_ITEM, "setConfigBool");
            if (mapped != null && !mapped.isEmpty() && !"setConfigBool".equals(mapped)) {
                setMethod = ReflectHelper.findMethodInHierarchy(itemCls, mapped, false, boolean.class);
            }
        }
        if (setMethod == null || Modifier.isStatic(setMethod.getModifiers())) return false;
        try {
            setMethod.setAccessible(true);
            setMethod.invoke(configItem, Boolean.TRUE);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

}
