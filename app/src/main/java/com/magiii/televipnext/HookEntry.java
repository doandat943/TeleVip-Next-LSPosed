package com.magiii.televipnext;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.login.LoginCompatHooks;
import com.magiii.televipnext.features.system.DisableAppLogging;
import com.magiii.televipnext.features.ui.chatlist.DisablePredictiveBack;
import com.magiii.televipnext.features.ui.font.CustomFont;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.settings.IntroEntryBadgeHook;
import com.magiii.televipnext.settings.SettingsController;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.ui.TeleVipLauncherContract;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

/**
 * Target-package initialization invoked by ModernMainHook.
 * Keeps target hook wiring decoupled from libxposed API classes.
 */
public final class HookEntry {

    private static volatile boolean isStart = false;
    private static volatile boolean launchHooked = false;
    private static volatile boolean pendingOpenSettings = false;
    private static volatile boolean pendingOpenBugReport = false;
    private static volatile String pendingDeepLinkKey = null;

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
                    HostApplicationContext.setApplicationContext(app);
                    DiagnosticLogBuffer.installCrashHandler();
                    DisableAppLogging.initEarly(app);
                    LoginCompatHooks.initEarly(app);
                    CustomFont.initEarly(app);
                    HiddenChatsSession.initLifecycle(app);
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
                HostApplicationContext.setApplicationContext(act);
                String deepLinkKey = SettingsDeepLinkHooks.consumeDeepLinkFromIntent(act.getIntent());
                if (deepLinkKey != null) {
                    pendingDeepLinkKey = deepLinkKey;
                    pendingOpenSettings = true;
                }
                handleLauncherIntent(act, act.getIntent(), true);
                UpdateManager.init(act);
                DisablePredictiveBack.initForActivity(act);
                if (!isStart) {
                    TeleVipNext.startHook();
                    isStart = true;
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject instanceof Activity) {
                    IntroEntryBadgeHook.tryAttachToActivity((Activity) param.thisObject);
                }
            }
        });

        HMethod.hookMethod(launchClass, "onNewIntent", Intent.class, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity)) return;
                Activity act = (Activity) param.thisObject;
                Utils.setCurrentActivity(act);
                Intent newIntent = (param.args != null && param.args.length > 0 && param.args[0] instanceof Intent)
                        ? (Intent) param.args[0]
                        : act.getIntent();
                String deepLinkKey = SettingsDeepLinkHooks.consumeDeepLinkFromIntent(newIntent);
                if (deepLinkKey != null) {
                    pendingDeepLinkKey = deepLinkKey;
                    pendingOpenSettings = true;
                    if (isStart) {
                        schedulePendingSettingsOpen(act);
                    }
                }
            }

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

        Method resumeMethod = ReflectHelper.findMethodInHierarchy(launchClass, "onResume");
        if (resumeMethod != null) {
            final Class<?> targetLaunchCls = launchClass;
            HMethod.hookMethod(resumeMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Activity)) return;
                    Activity act = (Activity) param.thisObject;
                    if (targetLaunchCls.isInstance(act)) {
                        Utils.setCurrentActivity(act);
                        IntroEntryBadgeHook.tryAttachToActivity(act);
                        if (isStart) {
                            LiquidGlass.onLaunchActivityResumed(act);
                            TelegramAtmosphereHook.onLaunchActivityResumed(act);
                            LoginCompatHooks.onLaunchActivityResumed(act);
                            UpdateManager.onTelegramResumed(act);
                            if (pendingOpenSettings) {
                                schedulePendingSettingsOpen(act);
                            }
                        }
                    }
                }
            });
        }
    }

    private static void handleLauncherIntent(Activity act, Intent intent, boolean isInitialCreate) {
        if (act == null || intent == null) return;
        TeleVipLauncherContract.Action action = TeleVipLauncherContract.parseAction(
                intent.getStringExtra(TeleVipLauncherContract.EXTRA_ACTION));
        if (action == TeleVipLauncherContract.Action.NONE) {
            return;
        }
        try {
            intent.removeExtra(TeleVipLauncherContract.EXTRA_ACTION);
        } catch (Throwable ignored) {}

        switch (action) {
            case OPEN_BUG_REPORT:
                pendingOpenSettings = true;
                pendingOpenBugReport = true;
                if (!isInitialCreate && isStart) {
                    schedulePendingSettingsOpen(act);
                }
                break;

            case OPEN_SETTINGS:
                pendingOpenSettings = true;
                if (!isInitialCreate && isStart) {
                    schedulePendingSettingsOpen(act);
                }
                break;

            default:
                break;
        }
    }

    private static void schedulePendingSettingsOpen(Activity act) {
        if (!pendingOpenSettings || act == null) return;
        pendingOpenSettings = false;
        final boolean openBug = pendingOpenBugReport;
        pendingOpenBugReport = false;
        final String deepLinkKey = pendingDeepLinkKey;
        pendingDeepLinkKey = null;
        MainThread.postDelayed(() -> {
            if (act.isFinishing() || act.isDestroyed()) return;
            SettingsController sc = SettingsManager.getSettingsController();
            if (sc != null) {
                if (deepLinkKey != null && !deepLinkKey.isEmpty()) {
                    sc.openSettingByKey(deepLinkKey);
                } else {
                    sc.openView(openBug ? Keys.BugReport : null);
                }
            }
        }, 350L);
    }
}
