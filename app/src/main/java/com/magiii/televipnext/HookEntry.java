package com.magiii.televipnext;

import android.app.Activity;
import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.other.DisableAppLogging;
import com.magiii.televipnext.features.ui.CustomFont;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.hooks.HMethod;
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
                    DisableAppLogging.initEarly(app);
                    CustomFont.initEarly(app);
                    HiddenChatsSession.initLifecycle(app);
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
                        LiquidGlass.onLaunchActivityResumed(act);
                        UpdateManager.onTelegramResumed(act);
                    }
                }
            }
        });
    }
}
