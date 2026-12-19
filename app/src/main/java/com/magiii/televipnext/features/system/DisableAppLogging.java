package com.magiii.televipnext.features.system;

import android.content.Context;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Suppresses Telegram client debug, network, and MTProto file logging at the source
 * ({@code systemConfig.logsEnabled}, {@code BuildVars.LOGS_ENABLED}, {@code FileLog},
 * and {@code ConnectionsManager.native_init}).
 */
public class DisableAppLogging {

    private static final String TELEVIPNEXT_PREFS = ConfigPreferences.PREFS_NAME;
    private static final String SYSTEM_CONFIG_PREFS = "systemConfig";
    private static final String SYSTEM_LOGS_KEY = "logsEnabled";

    private static final Object HOOK_LOCK = new Object();
    private static volatile boolean earlyInitDone = false;
    private static volatile boolean fileLogHooksInstalled = false;
    private static volatile boolean nativeInitHooksInstalled = false;
    private static volatile Context cachedAppContext = null;

    public static void initEarly(Context appContext) {
        if (appContext != null) {
            cachedAppContext = appContext;
        }
        if (earlyInitDone) return;
        earlyInitDone = true;
        try {
            if (!isDisableLoggingEnabled(appContext)) {
                return;
            }
            ObfuscationManager.initRuntimeResolver(appContext);
            installAndApply(appContext, false, true);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void init() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (!isDisableLoggingEnabled(ctx)) {
                return;
            }
            installAndApply(ctx, true, false);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void installAndApply(
            Context appContext, boolean applyLoadedClassesNow, boolean fromEarlyInit) {
        clearSystemConfigPref(appContext);
        if (applyLoadedClassesNow || HostApplicationContext.getApplicationContext() != null) {
            applyBuildVarsDisabled();
            closeActiveFileLogWriters();
        }

        synchronized (HOOK_LOCK) {
            if (!fileLogHooksInstalled) {
                try {
                    if (hookFileLog()) {
                        fileLogHooksInstalled = true;
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }

            // Only hook JNI ConnectionsManager.native_init during early startup (before ConnectionsManager
            // initializes). Avoids hooking static native methods live mid-session on toggle (restartRequired=true).
            if (shouldHookNativeInit(fromEarlyInit) && !nativeInitHooksInstalled) {
                try {
                    if (hookConnectionsManagerNativeInit()) {
                        nativeInitHooksInstalled = true;
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }
    }

    static boolean shouldHookNativeInit(boolean fromEarlyInit) {
        return fromEarlyInit;
    }

    private static Context resolveContext(Context appContext) {
        if (appContext != null) return appContext;
        if (cachedAppContext != null) return cachedAppContext;
        return HostApplicationContext.getApplicationContext();
    }

    private static boolean isDisableLoggingEnabled(Context appContext) {
        if (ConfigPreferences.isInitialized()) {
            PrivacyShieldConfig.State st = PrivacyShieldConfig.load();
            return st != null && st.enabled && st.disableAppLogging;
        }
        Context ctx = resolveContext(appContext);
        if (ctx != null) {
            String raw = ctx.getSharedPreferences(TELEVIPNEXT_PREFS, Context.MODE_PRIVATE)
                    .getString(Keys.PrivacyShieldData, null);
            PrivacyShieldConfig.State st = PrivacyShieldConfig.deserialize(raw);
            return st.enabled && st.disableAppLogging;
        }
        return false;
    }

    private static void clearSystemConfigPref(Context appContext) {
        Context ctx = resolveContext(appContext);
        if (ctx != null) {
            ctx.getSharedPreferences(SYSTEM_CONFIG_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(SYSTEM_LOGS_KEY, false)
                    .apply();
        }
    }

    private static void applyBuildVarsDisabled() {
        Class<?> buildVarsCls = ClassLoad.getClass(ClassNames.BUILD_VARS, Utils.classLoader, false);
        if (buildVarsCls == null) return;
        String logsFieldName = Obfuscate.getFieldName("BuildVars", "LOGS_ENABLED");
        Field f = ReflectHelper.findFieldIfExists(buildVarsCls, logsFieldName);
        if (f != null && f.getType() == boolean.class) {
            try {
                f.setAccessible(true);
                f.setBoolean(null, false);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void closeActiveFileLogWriters() {
        Class<?> fileLogCls = ClassLoad.getClass(ClassNames.FILE_LOG, Utils.classLoader, false);
        if (fileLogCls == null) return;

        String instFieldName = Obfuscate.getFieldName("FileLog", "Instance");
        Field instField = ReflectHelper.findFieldIfExists(fileLogCls, instFieldName);
        if (instField == null) return;

        Object instance = null;
        try {
            instField.setAccessible(true);
            instance = instField.get(null);
        } catch (Throwable ignored) {
        }
        if (instance == null) return;
        // Serialize writer teardown on FileLog's own DispatchQueue to avoid racing with background writes.
        dispatchCloseWritersOnInstance(instance);
    }

    static boolean dispatchCloseWritersOnInstance(Object instance) {
        if (instance == null) return false;
        String postName = resolvePostRunnableName();
        for (Field f : instance.getClass().getDeclaredFields()) {
            Class<?> ft = f.getType();
            if (ft.isPrimitive() || ft == String.class || Writer.class.isAssignableFrom(ft)) continue;
            try {
                f.setAccessible(true);
                Object candidate = f.get(instance);
                if (candidate == null) continue;
                Method postM = ReflectHelper.findMethodExactIfExists(candidate.getClass(), postName, Runnable.class);
                if (postM == null && !"postRunnable".equals(postName)) {
                    postM = ReflectHelper.findMethodExactIfExists(candidate.getClass(), "postRunnable", Runnable.class);
                }
                if (postM != null) {
                    postM.setAccessible(true);
                    postM.invoke(candidate, (Runnable) () -> closeWritersOnInstance(instance));
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static String resolvePostRunnableName() {
        try {
            String mapped = Obfuscate.getMethodName("DispatchQueue", "postRunnable");
            return (mapped != null && !mapped.isEmpty()) ? mapped : "postRunnable";
        } catch (Throwable ignored) {
            return "postRunnable";
        }
    }

    static void closeWritersOnInstance(Object instance) {
        if (instance == null) return;
        for (Field f : instance.getClass().getDeclaredFields()) {
            if (!Writer.class.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object writerObj = f.get(instance);
                if (writerObj instanceof Writer) {
                    try {
                        ((Writer) writerObj).flush();
                    } catch (Throwable ignored) {
                    }
                    try {
                        ((Writer) writerObj).close();
                    } catch (Throwable ignored) {
                    }
                    f.set(instance, null);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean hookFileLog() {
        Class<?> fileLogCls = ClassLoad.getClass(ClassNames.FILE_LOG, Utils.classLoader, false);
        if (fileLogCls == null) return false;

        int hookedCount = 0;

        Method getInstanceMethod = MappedReflect.resolveMethod(fileLogCls, "FileLog", "getInstance");
        if (getInstanceMethod != null) {
            XposedCompat.hookMethod(getInstanceMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (isDisableLoggingEnabled(null)) {
                        applyBuildVarsDisabled();
                    }
                }
            });
            hookedCount++;
        }

        Method initMethod = MappedReflect.resolveMethod(fileLogCls, "FileLog", "init");
        if (initMethod != null) {
            XposedCompat.hookMethod(initMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (isDisableLoggingEnabled(null)) {
                        applyBuildVarsDisabled();
                        param.setResult(null);
                    }
                }
            });
            hookedCount++;
        }

        BaseMethodHook emptyPathHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (isDisableLoggingEnabled(null)) {
                    param.setResult("");
                }
            }
        };
        Method netPathMethod = MappedReflect.probeMethod(fileLogCls, "FileLog", "getNetworkLogPath");
        if (netPathMethod != null) {
            XposedCompat.hookMethod(netPathMethod, emptyPathHook);
            hookedCount++;
        }
        Method tonPathMethod = MappedReflect.probeMethod(fileLogCls, "FileLog", "getTonlibLogPath");
        if (tonPathMethod != null) {
            XposedCompat.hookMethod(tonPathMethod, emptyPathHook);
            hookedCount++;
        }
        return hookedCount > 0;
    }

    private static boolean hookConnectionsManagerNativeInit() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return false;

        BaseMethodHook initHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (isDisableLoggingEnabled(null)) {
                    applyBuildVarsDisabled();
                    sanitizeNativeInitArgs(param.args);
                }
            }
        };
        // Hook Java ConnectionsManager.init(...) rather than JNI static native native_init(...):
        // init() forwards logPath directly to native_init(), and hooking JNI RegisterNatives methods
        // crashes LSPatch/Vector on Android 11 with UnsatisfiedLinkError.
        int hookedCount = 0;
        for (Method m : cmCls.getDeclaredMethods()) {
            if ("init".equals(m.getName())
                    && !Modifier.isNative(m.getModifiers())
                    && !Modifier.isAbstract(m.getModifiers())
                    && m.getParameterCount() >= 10) {
                XposedCompat.hookMethod(m, initHook);
                hookedCount++;
            }
        }
        return hookedCount > 0;
    }

    public static boolean isLogPathArg(String arg) {
        if (arg == null || arg.isEmpty()) return false;
        return arg.endsWith("_net.txt") || (arg.contains("/logs/") && arg.endsWith(".txt"));
    }

    public static void sanitizeNativeInitArgs(Object[] args) {
        if (args == null) return;
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof String && isLogPathArg((String) args[i])) {
                args[i] = "";
            }
        }
    }
}
