package com.magiii.televipnext.features.system;

import android.content.Context;
import android.content.SharedPreferences;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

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

    public static void init() {
        if (loaded) {
            if (isEnabled()) {
                clearPersistedSuggestedLanguage();
            }
            return;
        }
        loaded = true;
        try {
            if (isEnabled()) {
                clearPersistedSuggestedLanguage();
            }

            // 1. Hook AlertsCreator#createLanguageAlert (present on standard & fork builds)
            Class<?> alertsCls = ReflectHelper.findClassIfExists(
                    "org.telegram.ui.Components.AlertsCreator", Utils.classLoader);
            if (alertsCls != null) {
                for (Method m : alertsCls.getDeclaredMethods()) {
                    String name = m.getName();
                    if ("createLanguageAlert".equals(name) || "showLanguageAlert".equals(name)) {
                        HMethod.hookMethod(m, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (isEnabled()) {
                                    param.setResult(null);
                                }
                            }
                        });
                    }
                }
            }

            // 2. Hook MessagesController#updateConfig / suggestedLangCode field resets
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            if (mcCls != null) {
                Field suggestedField = ReflectHelper.findFieldIfExists(mcCls, "suggestedLangCode");
                if (suggestedField != null && suggestedField.getType() == String.class) {
                    suggestedField.setAccessible(true);
                    final Field targetField = suggestedField;
                    for (Method m : mcCls.getDeclaredMethods()) {
                        String name = m.getName();
                        if ("updateConfig".equals(name) || "loadAppConfig".equals(name)) {
                            HMethod.hookMethod(m, new BaseMethodHook() {
                                @Override
                                protected void afterMethod(MethodHookParam param) {
                                    if (!isEnabled() || param.thisObject == null) return;
                                    try {
                                        targetField.set(param.thisObject, null);
                                    } catch (Throwable ignored) {}
                                    clearPersistedSuggestedLanguage();
                                }
                            });
                        }
                    }
                }
            }

            // 3. Hook DialogsActivity#onResume / LaunchActivity#checkAppLaunchState to clear suggestedLangCode
            Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
            if (dialogsCls != null) {
                String onResumeName = Obfuscate.getMethodName("BaseFragment", "onResume");
                Method onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, onResumeName);
                if (onResumeM == null && !"onResume".equals(onResumeName)) {
                    onResumeM = ReflectHelper.findMethodInHierarchy(dialogsCls, "onResume");
                }
                if (onResumeM != null) {
                    HMethod.hookMethod(onResumeM, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (isEnabled()) {
                                clearPersistedSuggestedLanguage();
                            }
                        }
                    });
                }
            }

            // 4. Hook LocaleController#getSuggestedLangCode if present
            Class<?> lcCls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER, Utils.classLoader, false);
            if (lcCls != null && ReflectHelper.findMethodExactIfExists(lcCls, "getSuggestedLangCode") != null) {
                XposedCompat.hookAllMethods(lcCls, "getSuggestedLangCode", new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (isEnabled()) {
                            param.setResult(null);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Pure-Java helper deciding whether a suggested language code should be suppressed.
     */
    public static boolean shouldSuppressSuggestedLanguage(boolean enabled, String suggestedLangCode) {
        return enabled && suggestedLangCode != null && !suggestedLangCode.trim().isEmpty();
    }

    private static void clearPersistedSuggestedLanguage() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx == null) return;
            SharedPreferences sp = ctx.getSharedPreferences(PREF_MAINCONFIG, Context.MODE_PRIVATE);
            if (sp != null && sp.contains(KEY_SUGGESTED_LANG)) {
                sp.edit().remove(KEY_SUGGESTED_LANG).apply();
            }
        } catch (Throwable ignored) {
        }
    }
}
