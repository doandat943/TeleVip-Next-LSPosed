package com.magiii.televipnext.features.ui.chatlist;

import android.view.View;

import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

/**
 * Silences {@link View#performHapticFeedback} across Telegram buttons, gestures, and reactions.
 */
public final class DisableHapticFeedback {

    private static volatile boolean loaded = false;

    private DisableHapticFeedback() {}

    public static boolean isEnabled() {
        return ConfigManager.disableHapticFeedback != null
                && ConfigManager.disableHapticFeedback.isEnable();
    }

    public static synchronized void init() {
        if (loaded) return;
        try {
            BaseMethodHook suppressHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (isEnabled()) {
                        param.setResult(Boolean.FALSE);
                    }
                }
            };
            boolean hooked = false;
            Method m1 = ReflectHelper.findMethodExactIfExists(View.class, "performHapticFeedback", int.class);
            if (m1 != null) {
                HMethod.hookMethod(m1, suppressHook);
                hooked = true;
            }
            Method m2 = ReflectHelper.findMethodExactIfExists(View.class, "performHapticFeedback", int.class, int.class);
            if (m2 != null) {
                HMethod.hookMethod(m2, suppressHook);
                hooked = true;
            }
            if (hooked) {
                loaded = true;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
