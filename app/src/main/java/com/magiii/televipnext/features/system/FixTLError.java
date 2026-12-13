package com.magiii.televipnext.features.system;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.ArgsResolver;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class FixTLError {

    public static volatile boolean isEnable = false;

    static boolean shouldSuppressNotification(boolean enabled, int tlErrId, Object[] args) {
        return enabled
                && tlErrId > 0
                && args != null
                && args.length > 0
                && args[0] instanceof Integer
                && ((Integer) args[0]) == tlErrId;
    }

    public static synchronized void init() {
        if (isEnable) return;
        try {
            Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY);
            if (launchCls == null) return;

            Method target = resolveDidReceivedNotificationMethod(launchCls);
            if (target == null) return;

            XposedCompat.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    boolean enabled = ConfigManager.fixTLError != null && ConfigManager.fixTLError.isEnable();
                    if (shouldSuppressNotification(
                            enabled, NotificationCenter.getTlSchemeParseException(), param.args)) {
                        param.setResult(null);
                    }
                }
            });
            isEnable = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method resolveDidReceivedNotificationMethod(Class<?> launchCls) {
        String mapped = Obfuscate.getMethodName("LaunchActivity", "didReceivedNotification");
        if (mapped == null || mapped.isEmpty() || "didReceivedNotification".equals(mapped)) {
            String delegateMapped = Obfuscate.getMethodName(
                    "NotificationCenter$NotificationCenterDelegate", "didReceivedNotification");
            if (delegateMapped != null && !delegateMapped.isEmpty()) {
                mapped = delegateMapped;
            }
        }
        Class<?>[] baseTypes = new Class<?>[]{int.class, int.class, Object[].class};
        Class<?>[] resolvedTypes = ArgsResolver.resolveObject("didReceivedNotification", baseTypes);
        Class<?>[] sig = resolvedTypes != null ? resolvedTypes : baseTypes;

        if (mapped != null && !mapped.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(launchCls, mapped, (Object[]) sig);
            if (m != null) return m;
        }
        if (!"didReceivedNotification".equals(mapped)) {
            Method raw = ReflectHelper.findMethodExactIfExists(launchCls, "didReceivedNotification", (Object[]) baseTypes);
            if (raw != null) return raw;
        }
        Method unique = null;
        for (Method m : launchCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3 && p[0] == int.class && p[1] == int.class && p[2] == Object[].class) {
                    if (unique != null) return null;
                    unique = m;
                }
            }
        }
        return unique;
    }
}
