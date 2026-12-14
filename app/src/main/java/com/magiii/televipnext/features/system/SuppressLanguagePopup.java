package com.magiii.televipnext.features.system;

import android.content.Context;
import android.content.SharedPreferences;

import com.magiii.televipnext.core.utils.HostApplicationContext;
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

/**
 * Suppresses Telegram's recurring "Choose your language" suggestion popup ({@code suggested_lang_code})
 * when switching across multi-region accounts (FR-061).
 */
public final class SuppressLanguagePopup {

    private static final String PREF_MAINCONFIG = "mainconfig";
    private static final String KEY_SUGGESTED_LANG = "suggestedLangCode";

    private static volatile boolean loaded = false;

    private SuppressLanguagePopup() {}

    public static boolean isEnabled() {
        return ConfigManager.suppressLanguagePopup != null
                && ConfigManager.suppressLanguagePopup.isEnable();
    }

    public static synchronized void init() {
        if (isEnabled()) {
            clearPersistedSuggestedLanguage();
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
                            clearPersistedSuggestedLanguage();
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
                                clearPersistedSuggestedLanguage();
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
        for (Method m : launchCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())
                    || m.getReturnType() != void.class) {
                continue;
            }
            String name = m.getName();
            Class<?>[] pt = m.getParameterTypes();
            boolean isMainName = (mappedMain != null && !mappedMain.isEmpty() && mappedMain.equals(name))
                    || "showLanguageAlert".equals(name);
            boolean isInternalName = (mappedInternal != null && !mappedInternal.isEmpty() && mappedInternal.equals(name))
                    || "showLanguageAlertInternal".equals(name);
            if (isMainName && (pt.length == 0 || (pt.length == 1 && pt[0] == boolean.class))) {
                m.setAccessible(true);
                found.add(m);
            } else if (isInternalName && pt.length == 3 && pt[0] == pt[1]
                    && !pt[0].isPrimitive() && pt[2] == String.class) {
                m.setAccessible(true);
                found.add(m);
            }
        }
        return new ArrayList<>(found);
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

    private static void clearPersistedSuggestedLanguage() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx == null) return;
            for (String prefName : buildMainConfigPrefNames(UserConfig.getMaxAccountCount())) {
                SharedPreferences sp = ctx.getSharedPreferences(prefName, Context.MODE_PRIVATE);
                if (sp != null && sp.contains(KEY_SUGGESTED_LANG)) {
                    sp.edit().remove(KEY_SUGGESTED_LANG).apply();
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
