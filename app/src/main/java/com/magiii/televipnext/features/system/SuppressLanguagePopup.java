package com.magiii.televipnext.features.system;

import android.content.Context;
import android.content.SharedPreferences;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Suppresses Telegram's recurring "Choose your language" suggestion popup ({@code suggested_lang_code})
 * when switching across multi-region accounts (FR-061).
 */
public final class SuppressLanguagePopup {

    private static final String PREF_MAINCONFIG = "mainconfig";
    private static final String KEY_SUGGESTED_LANG = "suggestedLangCode";

    private static volatile boolean loaded = false;
    private static final AtomicBoolean CLEARED_THIS_PROCESS = new AtomicBoolean(false);

    private SuppressLanguagePopup() {}

    public static boolean isEnabled() {
        return ConfigManager.suppressLanguagePopup != null
                && ConfigManager.suppressLanguagePopup.isEnable();
    }

    public static synchronized void init() {
        if (isEnabled()) {
            clearPersistedSuggestedLanguage(false);
        }
        if (loaded) {
            return;
        }

        boolean anyHooked = false;

        // 1. Hook LaunchActivity#showLanguageAlert / showLanguageAlertInternal
        try {
            Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY, Utils.classLoader, false);
            if (launchCls != null) {
                List<Method> targets = findLanguageAlertMethods(
                        launchCls,
                        Obfuscate.getMethodName("LaunchActivity", "showLanguageAlert"),
                        Obfuscate.getMethodName("LaunchActivity", "showLanguageAlertInternal"));
                BaseMethodHook suppressHook = new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (isEnabled()) {
                            param.setResult(null);
                        }
                    }
                };
                for (Method m : targets) {
                    XposedCompat.hookMethod(m, suppressHook);
                    anyHooked = true;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        // 2. Hook MessagesController#updateConfig / loadAppConfig / applyAppConfig & clear suggestedLangCode
        try {
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            if (mcCls != null) {
                final Field targetField = MappedReflect.resolveField(mcCls, "MessagesController", "suggestedLangCode");
                if (targetField != null && targetField.getType() == String.class) {
                    targetField.setAccessible(true);
                    Set<Method> targets = new LinkedHashSet<>();
                    for (String key : new String[]{"updateConfig", "loadAppConfig", "applyAppConfig"}) {
                        String mapped = Obfuscate.getMethodName("MessagesController", key);
                        for (Method m : mcCls.getDeclaredMethods()) {
                            if (Modifier.isAbstract(m.getModifiers())) continue;
                            String name = m.getName();
                            if ((mapped != null && mapped.equals(name)) || key.equals(name)) {
                                targets.add(m);
                            }
                        }
                    }
                    BaseMethodHook clearAfterConfigHook = new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (!isEnabled() || param.thisObject == null) return;
                            try {
                                targetField.set(param.thisObject, null);
                            } catch (Throwable ignored) {}
                            clearPersistedSuggestedLanguage(true);
                        }
                    };
                    for (Method m : targets) {
                        XposedCompat.hookMethod(m, clearAfterConfigHook);
                        anyHooked = true;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        // 3. Hook DialogsActivity#onResume to clear persisted suggestedLangCode
        try {
            Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
            if (dialogsCls != null) {
                String onResumeName = Obfuscate.getMethodName("BaseFragment", "onResume");
                Method onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, onResumeName);
                if (onResumeM == null && !"onResume".equals(onResumeName)) {
                    onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, "onResume");
                }
                if (onResumeM != null) {
                    XposedCompat.hookMethod(onResumeM, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (isEnabled()) {
                                clearPersistedSuggestedLanguage(false);
                            }
                        }
                    });
                    anyHooked = true;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        if (anyHooked) {
            loaded = true;
        }
    }

    static List<Method> findLanguageAlertMethods(
            Class<?> launchCls, String mappedMain, String mappedInternal) {
        if (launchCls == null) return java.util.Collections.emptyList();
        Set<Method> found = new LinkedHashSet<>();
        for (String name : new String[]{mappedMain, "showLanguageAlert"}) {
            if (name == null || name.isEmpty()) continue;
            addIfVoidInstanceMethod(found, ReflectHelper.findMethodInHierarchy(launchCls, name));
            addIfVoidInstanceMethod(found, ReflectHelper.findMethodInHierarchy(launchCls, name, boolean.class));
        }
        boolean foundInternal = false;
        ClassLoader cl = launchCls.getClassLoader();
        Class<?> localeInfoCls = ClassLoad.getClass(ClassNames.LOCALE_INFO, cl, false);
        if (localeInfoCls == null) {
            localeInfoCls = ReflectHelper.findClassIfExists(ClassNames.LOCALE_INFO, cl);
        }
        if (localeInfoCls != null) {
            for (String name : new String[]{mappedInternal, "showLanguageAlertInternal"}) {
                if (name == null || name.isEmpty()) continue;
                foundInternal |= addIfVoidInstanceMethod(found, ReflectHelper.findMethodInHierarchy(
                        launchCls, name, localeInfoCls, localeInfoCls, String.class));
                foundInternal |= addIfVoidInstanceMethod(found, ReflectHelper.findMethodInHierarchy(
                        launchCls, name, localeInfoCls, localeInfoCls, String.class, int.class));
            }
        }
        if (!foundInternal) {
            for (Method m : ReflectHelper.getDeclaredMethodsSafe(launchCls)) {
                if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())
                        || m.getReturnType() != void.class) {
                    continue;
                }
                String name = m.getName();
                boolean isInternalName = (mappedInternal != null && !mappedInternal.isEmpty() && mappedInternal.equals(name))
                        || "showLanguageAlertInternal".equals(name);
                if (!isInternalName) continue;
                Class<?>[] pt = m.getParameterTypes();
                if ((pt.length == 3 || (pt.length == 4 && pt[3] == int.class))
                        && pt[0] == pt[1] && !pt[0].isPrimitive() && pt[2] == String.class) {
                    m.setAccessible(true);
                    found.add(m);
                }
            }
        }
        return new ArrayList<>(found);
    }

    private static boolean addIfVoidInstanceMethod(Set<Method> out, Method m) {
        if (m == null || Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())
                || m.getReturnType() != void.class) {
            return false;
        }
        m.setAccessible(true);
        out.add(m);
        return true;
    }

    static List<String> buildMainConfigPrefNames(int maxAccounts) {
        int clamped = Math.max(1, Math.min(16, maxAccounts));
        List<String> names = new ArrayList<>(clamped);
        names.add(PREF_MAINCONFIG);
        for (int i = 1; i < clamped; i++) {
            names.add(PREF_MAINCONFIG + i);
        }
        return names;
    }

    private static void clearPersistedSuggestedLanguage(boolean force) {
        if (!force && !CLEARED_THIS_PROCESS.compareAndSet(false, true)) {
            return;
        }
        Runnable task = () -> {
            try {
                Context ctx = HostApplicationContext.getApplicationContext();
                if (ctx == null) return;
                int maxAccounts = Math.max(1, Math.min(16, UserConfig.getMaxAccountCount()));
                for (int i = 0; i < maxAccounts; i++) {
                    if (i > 0) {
                        if (!UserConfig.isAccountSlotAllocated(i)) {
                            continue;
                        }
                        UserConfig uc = UserConfig.getInstance(i);
                        if (uc != null && uc.getClientUserId() <= 0L) {
                            continue;
                        }
                    }
                    String prefName = i == 0 ? PREF_MAINCONFIG : PREF_MAINCONFIG + i;
                    SharedPreferences sp = ctx.getSharedPreferences(prefName, Context.MODE_PRIVATE);
                    if (sp != null && sp.contains(KEY_SUGGESTED_LANG)) {
                        sp.edit().remove(KEY_SUGGESTED_LANG).apply();
                    }
                }
            } catch (Throwable ignored) {
            }
        };
        try {
            ExecutorService pool = ModuleStorage.ioPool();
            if (pool != null) {
                pool.execute(task);
                return;
            }
        } catch (Throwable ignored) {
        }
        task.run();
    }
}
