package com.magiii.televipnext.features.system;

import android.app.Activity;
import android.content.Context;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Suppresses Telegram's built-in client update checks, prompts, and downloads across
 * standard/web builds ({@code LaunchActivity}, {@code SharedConfig}), Beta builds
 * ({@code BetaUpdater}), and ExteraGram's {@code UpdaterUtils}.
 */
public class HideUpdateApp {

    public static volatile boolean isEnable = false;
    private static final Object INIT_LOCK = new Object();

    private static final BaseMethodHook SUPPRESS_HOOK = new BaseMethodHook() {
        @Override
        protected void beforeMethod(MethodHookParam param) {
            if (isHideUpdateEnabled()) {
                param.setResult(null);
            }
        }
    };

    public static void init() {
        try {
            if (isHideUpdateEnabled()) {
                clearCachedUpdates();
            }
            if (isEnable) return;
            synchronized (INIT_LOCK) {
                if (isEnable) return;
                boolean hookedAny = false;
                hookedAny |= hookLaunchActivity();
                hookedAny |= hookBetaUpdater();
                hookedAny |= hookSharedConfig();
                hookedAny |= hookExteraUpdater();
                hookedAny |= hookNekogramUpdater();
                if (hookedAny) {
                    isEnable = true;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static boolean isHideUpdateEnabled() {
        return ConfigManager.hideUpdateApp != null && ConfigManager.hideUpdateApp.isEnable();
    }

    private static void clearCachedUpdates() {
        Context ctx = HostApplicationContext.getApplicationContext();
        if (ctx != null) {
            ctx.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE).edit()
                    .remove("appUpdate")
                    .remove("appUpdateCheckTime")
                    .remove("appUpdateBuild")
                    .apply();

            ctx.getSharedPreferences("beta", Activity.MODE_PRIVATE).edit()
                    .remove("version")
                    .remove("versionCode")
                    .remove("changelog")
                    .remove("path")
                    .remove("lastCheck")
                    .apply();
        }

        Class<?> sharedConfigCls = ClassLoad.getClass(ClassNames.SHARED_CONFIG);
        if (sharedConfigCls != null) {
            String pendingField = Obfuscate.getFieldName("SharedConfig", "pendingAppUpdate");
            Field f = ReflectHelper.findFieldIfExists(sharedConfigCls, pendingField);
            if (f != null) {
                try {
                    f.set(null, null);
                } catch (Throwable ignored) {
                }
            }
        }

        Class<?> betaCls = ClassLoad.getClass(ClassNames.BETA_UPDATER, Utils.classLoader, false);
        if (betaCls != null) {
            String instField = Obfuscate.getFieldName("BetaUpdater", "instance");
            if (ReflectHelper.findFieldIfExists(betaCls, instField) != null) {
                Object inst = ReflectHelper.getStaticObjectField(betaCls, instField);
                clearBetaVersionCode(betaCls, inst);
            }
        }
    }

    private static void clearBetaVersionCode(Class<?> betaCls, Object instance) {
        if (betaCls == null || instance == null) return;
        String verCodeField = Obfuscate.getFieldName("BetaUpdater", "versionCode");
        if (ReflectHelper.findFieldIfExists(betaCls, verCodeField) != null) {
            ReflectHelper.setIntField(instance, verCodeField, 0);
        }
    }

    private static boolean hookLaunchActivity() {
        Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY);
        if (launchCls == null) return false;

        boolean hooked = false;
        List<Method> checkMethods = findCheckAppUpdateMethods(
                launchCls, Obfuscate.getMethodName("LaunchActivity", "checkAppUpdate"));
        for (Method checkMethod : checkMethods) {
            XposedCompat.hookMethod(checkMethod, SUPPRESS_HOOK);
            hooked = true;
        }

        Class<?> tlAppUpdateCls = ClassLoad.getClass(ClassNames.TL_HELP_APP_UPDATE, Utils.classLoader, false);
        if (tlAppUpdateCls != null) {
            String showName = Obfuscate.getMethodName("LaunchActivity", "showUpdateActivity");
            Method showMethod = null;
            for (String name : new String[]{showName, "showUpdateActivity"}) {
                if (name == null || name.isEmpty()) continue;
                showMethod = ReflectHelper.findMethodInHierarchy(
                        launchCls, name, int.class, tlAppUpdateCls, boolean.class);
                if (showMethod != null) break;
            }
            if (showMethod != null) {
                XposedCompat.hookMethod(showMethod, SUPPRESS_HOOK);
                hooked = true;
            }
        }
        return hooked;
    }

    private static boolean hookBetaUpdater() {
        Class<?> betaCls = ClassLoad.getClass(ClassNames.BETA_UPDATER, Utils.classLoader, false);
        if (betaCls == null) return false;

        boolean hooked = false;
        Method checkMethod = findBetaCheckForUpdateMethod(
                betaCls, Obfuscate.getMethodName("BetaUpdater", "checkForUpdate"));
        if (checkMethod != null) {
            XposedCompat.hookMethod(checkMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isHideUpdateEnabled()) return;
                    clearBetaVersionCode(betaCls, param.thisObject);
                    if (param.args != null) {
                        for (Object arg : param.args) {
                            if (arg instanceof Runnable) {
                                ((Runnable) arg).run();
                            }
                        }
                    }
                    param.setResult(null);
                }
            });
            hooked = true;
        }

        Method downloadMethod = findBetaDownloadUpdateMethod(
                betaCls, Obfuscate.getMethodName("BetaUpdater", "downloadUpdate"));
        if (downloadMethod != null) {
            XposedCompat.hookMethod(downloadMethod, SUPPRESS_HOOK);
            hooked = true;
        }
        return hooked;
    }

    private static boolean hookSharedConfig() {
        Class<?> sharedConfigClass = ClassLoad.getClass(ClassNames.SHARED_CONFIG);
        if (sharedConfigClass == null) return false;

        boolean hooked = false;
        BaseMethodHook hideUpdateHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (isHideUpdateEnabled()) {
                    boolean isVoid = param.method instanceof Method
                            && ((Method) param.method).getReturnType() == void.class;
                    param.setResult(isVoid ? null : false);
                }
            }
        };

        Class<?> tlAppUpdateClass = ClassLoad.getClass(ClassNames.TL_HELP_APP_UPDATE, Utils.classLoader, false);
        if (tlAppUpdateClass != null) {
            String setNewVer = Obfuscate.getMethodName("SharedConfig", "setNewAppVersionAvailable");
            Method setter = ReflectHelper.findMethodExactIfExists(
                    sharedConfigClass, setNewVer, tlAppUpdateClass);
            if (setter == null) {
                setter = findVoidOrBoolUpdateSetter(sharedConfigClass, setNewVer, tlAppUpdateClass);
            }
            if (setter != null) {
                XposedCompat.hookMethod(setter, hideUpdateHook);
                hooked = true;
            }
        }

        String isAvail = Obfuscate.getMethodName("SharedConfig", "isAppUpdateAvailable");
        Method isAvailM = ReflectHelper.findMethodExactIfExists(sharedConfigClass, isAvail);
        if (isAvailM == null && !"isAppUpdateAvailable".equals(isAvail)) {
            isAvailM = ReflectHelper.findMethodExactIfExists(sharedConfigClass, "isAppUpdateAvailable");
        }
        if (isAvailM != null) {
            XposedCompat.hookMethod(isAvailM, hideUpdateHook);
            hooked = true;
        }
        return hooked;
    }

    private static boolean hookExteraUpdater() {
        Class<?> exteraUpdater = ReflectHelper.findClassIfExists(
                "com.exteragram.messenger.updater.UpdaterUtils", Utils.classLoader);
        if (exteraUpdater == null) return false;
        boolean hooked = false;
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(exteraUpdater)) {
            if ("getAppUpdate".equals(m.getName()) && !Modifier.isAbstract(m.getModifiers())) {
                XposedCompat.hookMethod(m, SUPPRESS_HOOK);
                hooked = true;
            }
        }
        return hooked;
    }

    private static boolean hookNekogramUpdater() {
        Class<?> nekoUpdCls = ClassLoad.getClass(ClassNames.NEKOGRAM_UPDATE_HELPER, Utils.classLoader, false);
        if (nekoUpdCls == null) return false;
        List<Method> targets = findNekogramUpdateMethods(
                nekoUpdCls,
                Obfuscate.getMethodName("NekogramUpdateHelper", "checkUpdate"),
                Obfuscate.getMethodName("NekogramUpdateHelper", "checkUpdateInternal"));
        for (Method m : targets) {
            XposedCompat.hookMethod(m, SUPPRESS_HOOK);
        }
        return !targets.isEmpty();
    }

    static List<Method> findNekogramUpdateMethods(Class<?> cls, String mappedCheck, String mappedInternal) {
        if (cls == null) return Collections.emptyList();
        Set<Method> found = new LinkedHashSet<>();
        for (Method m : ReflectHelper.getDeclaredMethodsSafe(cls)) {
            if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())
                    || m.getReturnType() != void.class) {
                continue;
            }
            int count = m.getParameterCount();
            if (count < 1 || count > 2) continue;
            String name = m.getName();
            if ((mappedCheck != null && !mappedCheck.isEmpty() && mappedCheck.equals(name))
                    || (mappedInternal != null && !mappedInternal.isEmpty() && mappedInternal.equals(name))
                    || "checkUpdate".equals(name)
                    || "checkAppUpdate".equals(name)) {
                m.setAccessible(true);
                found.add(m);
            }
        }
        return new ArrayList<>(found);
    }

    private static Method findVoidOrBoolUpdateSetter(Class<?> cls, String mappedName, Class<?> tlAppUpdateCls) {
        for (String name : new String[]{mappedName, "setNewAppVersionAvailable"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(cls, name, tlAppUpdateCls);
            if (m != null) return m;
            m = ReflectHelper.findMethodInHierarchy(cls, name, tlAppUpdateCls, boolean.class);
            if (m != null) return m;
        }
        return null;
    }

    static List<Method> findCheckAppUpdateMethods(Class<?> launchCls, String mappedName) {
        if (launchCls == null) return Collections.emptyList();
        Set<Method> found = new LinkedHashSet<>();
        ClassLoader cl = launchCls.getClassLoader();
        Class<?> progressCls = ClassLoad.getClass(ClassNames.BROWSER_PROGRESS, cl, false);
        if (progressCls == null) {
            progressCls = ReflectHelper.findClassIfExists(ClassNames.BROWSER_PROGRESS, cl);
        }
        for (String name : new String[]{mappedName, "checkAppUpdate"}) {
            if (name == null || name.isEmpty()) continue;
            Method oneArg = ReflectHelper.findMethodInHierarchy(launchCls, name, boolean.class);
            if (oneArg != null && !Modifier.isStatic(oneArg.getModifiers()) && oneArg.getReturnType() == void.class) {
                oneArg.setAccessible(true);
                found.add(oneArg);
            }
            Method twoBoolArg = ReflectHelper.findMethodInHierarchy(launchCls, name, boolean.class, boolean.class);
            if (twoBoolArg != null && !Modifier.isStatic(twoBoolArg.getModifiers()) && twoBoolArg.getReturnType() == void.class) {
                twoBoolArg.setAccessible(true);
                found.add(twoBoolArg);
            }
            boolean foundRefOverload = false;
            if (progressCls != null) {
                Method twoArg = ReflectHelper.findMethodInHierarchy(launchCls, name, boolean.class, progressCls);
                if (twoArg != null && !Modifier.isStatic(twoArg.getModifiers()) && twoArg.getReturnType() == void.class) {
                    twoArg.setAccessible(true);
                    found.add(twoArg);
                    foundRefOverload = true;
                }
                Method threeArg = ReflectHelper.findMethodInHierarchy(
                        launchCls, name, boolean.class, progressCls, boolean.class);
                if (threeArg != null && !Modifier.isStatic(threeArg.getModifiers()) && threeArg.getReturnType() == void.class) {
                    threeArg.setAccessible(true);
                    found.add(threeArg);
                    foundRefOverload = true;
                }
            }
            if (!foundRefOverload) {
                for (Class<?> c = launchCls; c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Method m : ReflectHelper.getDeclaredMethodsSafe(c)) {
                        if (Modifier.isStatic(m.getModifiers()) || !m.getName().equals(name)
                                || m.getReturnType() != void.class) {
                            continue;
                        }
                        Class<?>[] pt = m.getParameterTypes();
                        if ((pt.length == 2 && pt[0] == boolean.class && !pt[1].isPrimitive())
                                || (pt.length == 3 && pt[0] == boolean.class && !pt[1].isPrimitive() && pt[2] == boolean.class)) {
                            m.setAccessible(true);
                            found.add(m);
                        }
                    }
                }
            }
        }
        return new ArrayList<>(found);
    }

    static Method findCheckAppUpdateMethod(Class<?> launchCls, String mappedName) {
        List<Method> methods = findCheckAppUpdateMethods(launchCls, mappedName);
        return methods.isEmpty() ? null : methods.get(0);
    }

    static Method findBetaCheckForUpdateMethod(Class<?> betaCls, String mappedName) {
        if (betaCls == null) return null;
        for (String name : new String[]{mappedName, "checkForUpdate"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(betaCls, name, Runnable.class, boolean.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodInHierarchy(betaCls, name, boolean.class, Runnable.class);
            if (m != null) return m;
        }
        return null;
    }

    static Method findBetaDownloadUpdateMethod(Class<?> betaCls, String mappedName) {
        if (betaCls == null) return null;
        for (String name : new String[]{mappedName, "downloadUpdate"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodInHierarchy(betaCls, name, boolean.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodInHierarchy(betaCls, name);
            if (m != null) return m;
        }
        return null;
    }
}
