package com.magiii.televipnext.features.privacy;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

/**
 * Opt-in bypass for Play Store client-side channel and link restrictions (FR-114).
 * Strips client-evaluated {@code restriction_reason} blocks (e.g. {@code android}/{@code googleplay})
 * and reports standalone-build status where Telegram queries it.
 */
public final class BypassRestrictionsHook {

    private static volatile boolean loaded = false;

    private BypassRestrictionsHook() {}

    public static boolean isEnabled() {
        return ConfigManager.bypassPlayStoreRestrictions != null
                && ConfigManager.bypassPlayStoreRestrictions.isEnable();
    }

    public static void init() {
        if (loaded) return;
        loaded = true;
        try {
            // 1. Hook MessagesController#getRestrictionReason(ArrayList) -> return null when enabled
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            if (mcCls != null) {
                Method target = findGetRestrictionReasonMethod(mcCls);
                if (target != null) {
                    HMethod.hookMethod(target, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (isEnabled()) {
                                param.setResult(null);
                            }
                        }
                    });
                }
            }

            // 2. Hook ApplicationLoader#isStandaloneBuild() if present on Play Store builds
            Class<?> appLoaderCls = ClassLoad.getClass(ClassNames.APPLICATION_LOADER, Utils.classLoader, false);
            if (appLoaderCls != null) {
                for (String name : new String[]{"isStandaloneBuild", "isBetaBuild"}) {
                    Method m = ReflectHelper.findMethodExactIfExists(appLoaderCls, name);
                    if (m != null && m.getReturnType() == boolean.class && "isStandaloneBuild".equals(name)) {
                        HMethod.hookMethod(m, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (isEnabled()) {
                                    param.setResult(true);
                                }
                            }
                        });
                    }
                }
            }
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    /**
     * Pure-Java helper evaluating whether a client-side restriction platform token should be bypassed.
     */
    public static boolean shouldBypassRestrictionPlatform(boolean enabled, String platform) {
        if (!enabled) return false;
        if (platform == null || platform.trim().isEmpty()) return true;
        String lower = platform.trim().toLowerCase(java.util.Locale.ROOT);
        return "all".equals(lower) || "android".equals(lower) || "googleplay".equals(lower)
                || "play".equals(lower) || "ios".equals(lower);
    }

    private static Method findGetRestrictionReasonMethod(Class<?> mcCls) {
        String mapped = Obfuscate.getMethodName("MessagesController", "getRestrictionReason");
        for (String name : new String[]{mapped, "getRestrictionReason"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(mcCls, name, ArrayList.class);
            if (m != null && m.getReturnType() == String.class) {
                m.setAccessible(true);
                return m;
            }
        }
        // Structural fallback: unique static (ArrayList)String on MessagesController
        Method unique = null;
        int count = 0;
        for (Method m : mcCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == String.class) {
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 1 && pt[0] == ArrayList.class) {
                    unique = m;
                    count++;
                }
            }
        }
        if (count == 1 && unique != null) {
            unique.setAccessible(true);
            return unique;
        }
        return null;
    }
}
