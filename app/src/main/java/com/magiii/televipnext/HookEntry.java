package com.magiii.televipnext;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.login.LoginCompatHooks;
import com.magiii.televipnext.features.system.DisableAppLogging;
import com.magiii.televipnext.features.ui.CustomFont;
import com.magiii.televipnext.features.ui.DisablePredictiveBack;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.utils.Utils;

/**
 * Target-package initialization invoked by ModernMainHook.
 * Keeps target hook wiring decoupled from libxposed API classes.
 */
public final class HookEntry {

    private static volatile boolean isStart = false;
    private static volatile boolean launchHooked = false;

    private HookEntry() {}

    public static void onPackageLoaded(String packageName, ClassLoader classLoader, ApplicationInfo appInfo) {
        if (launchHooked) return;
        if (!ClientManager.containsPackage(packageName, classLoader)) return;

        launchHooked = true;
        Utils.classLoader = classLoader;
        Utils.pkgName = packageName;
        Utils.sourceDir = appInfo != null ? appInfo.sourceDir : null;

        HMethod.hookMethod(Application.class, "onCreate", new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject instanceof Application) {
                    Application app = (Application) param.thisObject;
                    if (!isPausedEarly(app)) {
                        DisableAppLogging.initEarly(app);
                        LoginCompatHooks.initEarly(app);
                        CustomFont.initEarly(app);
                        HiddenChatsSession.initLifecycle(app);
                    } else {
                        Logger.w("TeleVip Next: Safe Mode (PauseTeleVipHooks) is ON — skipping early hooks");
                    }
                    UpdateManager.init(app);
                }
            }
        });

        HMethod.hookMethod(ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY), "onCreate", Bundle.class, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Activity act = (Activity) param.thisObject;
                Utils.setCurrentActivity(act);
                UpdateManager.init(act);
                if (!isPausedEarly(act)) {
                    DisablePredictiveBack.initForActivity(act);
                }
                if (!isStart) {
                    TeleVipNext.startHook();
                    isStart = true;
                }
            }
        });

        HMethod.hookMethod(Activity.class, "onResume", new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity)) return;
                Activity act = (Activity) param.thisObject;
                Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY);
                if (launchCls != null && launchCls.isInstance(act)) {
                    Utils.setCurrentActivity(act);
                    if (isStart) {
                        if (!ConfigManager.isTeleVipPaused()) {
                            LiquidGlass.onLaunchActivityResumed(act);
                            LoginCompatHooks.onLaunchActivityResumed(act);
                        }
                        UpdateManager.onTelegramResumed(act);
                    }
                }
            }
        });
    }

    private static boolean isPausedEarly(Context ctx) {
        if (ctx == null) return false;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(ConfigPreferences.PREFS_NAME, Context.MODE_PRIVATE);
            return sp != null && sp.getBoolean(Keys.PauseTeleVipHooks, false);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
