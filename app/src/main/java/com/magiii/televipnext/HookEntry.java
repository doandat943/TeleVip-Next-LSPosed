package com.magiii.televipnext;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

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
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.controller.SettingsController;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.ui.TeleVipLauncherContract;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.utils.Utils;

/**
 * Target-package initialization invoked by ModernMainHook.
 * Keeps target hook wiring decoupled from libxposed API classes.
 */
public final class HookEntry {

    private static volatile boolean isStart = false;
    private static volatile boolean launchHooked = false;
    private static volatile boolean processStartedPaused = false;
    private static volatile boolean pendingOpenSettings = false;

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
                    boolean paused = isPausedEarly(app);
                    processStartedPaused = paused;
                    if (!paused) {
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

        Class<?> launchClass = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY);
        HMethod.hookMethod(launchClass, "onCreate", Bundle.class, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Activity act = (Activity) param.thisObject;
                Utils.setCurrentActivity(act);
                if (handleLauncherIntent(act, act.getIntent(), true)) {
                    return;
                }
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

        HMethod.hookMethod(launchClass, "onNewIntent", Intent.class, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity)) return;
                Activity act = (Activity) param.thisObject;
                Utils.setCurrentActivity(act);
                Intent newIntent = (param.args != null && param.args.length > 0 && param.args[0] instanceof Intent)
                        ? (Intent) param.args[0]
                        : act.getIntent();
                handleLauncherIntent(act, newIntent, false);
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
                        if (pendingOpenSettings) {
                            schedulePendingSettingsOpen(act);
                        }
                    }
                }
            }
        });
    }

    private static boolean handleLauncherIntent(Activity act, Intent intent, boolean isInitialCreate) {
        if (act == null || intent == null) return false;
        TeleVipLauncherContract.Action action = TeleVipLauncherContract.parseAction(
                intent.getStringExtra(TeleVipLauncherContract.EXTRA_ACTION));
        if (action == TeleVipLauncherContract.Action.NONE) {
            return false;
        }
        try {
            intent.removeExtra(TeleVipLauncherContract.EXTRA_ACTION);
        } catch (Throwable ignored) {}

        switch (action) {
            case ENABLE_SAFE_MODE:
                writePauseHooksPref(act, true);
                if (isStart) {
                    ConfigManager.setPauseTeleVipHooksEnabled(true);
                }
                showToastSafe(act, Translator.get(Keys.LauncherSafeModeEnabledToast));
                if (TeleVipLauncherContract.requiresColdRestartForSafeModeChange(processStartedPaused, true)) {
                    new Handler(Looper.getMainLooper()).postDelayed(
                            () -> RestartTrampolineActivity.restartHost(act), 150L);
                    return true;
                }
                pendingOpenSettings = true;
                if (!isInitialCreate && isStart) {
                    schedulePendingSettingsOpen(act);
                }
                return false;

            case DISABLE_SAFE_MODE:
                writePauseHooksPref(act, false);
                if (isStart) {
                    ConfigManager.setPauseTeleVipHooksEnabled(false);
                }
                showToastSafe(act, Translator.get(Keys.LauncherSafeModeDisabledToast));
                if (TeleVipLauncherContract.requiresColdRestartForSafeModeChange(processStartedPaused, false)) {
                    new Handler(Looper.getMainLooper()).postDelayed(
                            () -> RestartTrampolineActivity.restartHost(act), 150L);
                    return true;
                }
                return false;

            case OPEN_SETTINGS:
                pendingOpenSettings = true;
                if (!isInitialCreate && isStart) {
                    schedulePendingSettingsOpen(act);
                }
                return false;

            default:
                return false;
        }
    }

    private static void schedulePendingSettingsOpen(Activity act) {
        if (!pendingOpenSettings || act == null) return;
        pendingOpenSettings = false;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (act.isFinishing() || act.isDestroyed()) return;
            SettingsController sc = SettingsManager.getSettingsController();
            if (sc != null) {
                sc.openView();
            }
        }, 350L);
    }

    private static void writePauseHooksPref(Context ctx, boolean paused) {
        if (ctx == null) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(ConfigPreferences.PREFS_NAME, Context.MODE_PRIVATE);
            if (sp != null) {
                sp.edit().putBoolean(Keys.PauseTeleVipHooks, paused).commit();
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void showToastSafe(Context ctx, String msg) {
        if (ctx == null || msg == null || msg.isEmpty()) return;
        try {
            Toast.makeText(ctx.getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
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
