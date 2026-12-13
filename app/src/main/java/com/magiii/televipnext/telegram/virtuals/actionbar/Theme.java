package com.magiii.televipnext.telegram.virtuals.actionbar;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextPaint;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import com.magiii.televipnext.xposed.ReflectHelper;

public class Theme {

    public static TextPaint getTextPaint() {
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls != null) {
                Object val = ReflectHelper.getStaticObjectField(themeCls, Obfuscate.getFieldName("Theme", "chat_timePaint"));
                if (val instanceof TextPaint) return (TextPaint) val;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean isLight(){
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls != null) {
                String method = Obfuscate.getMethodName("Theme", "isCurrentThemeDark");
                if (ReflectHelper.findMethodExactIfExists(themeCls, method) != null) {
                    return !((boolean) ReflectHelper.callStaticMethod(themeCls, method));
                }
            }
        } catch (Throwable ignored) {}
        return true;
    }

    /**
     * Switches Telegram's active theme between its configured Day and Night themes.
     */
    public static boolean toggleDayNight(View anchorView) {
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return false;

            Method getThemeMethod = findGetThemeMethod(themeCls);
            if (getThemeMethod == null) return false;

            Context ctx = HostApplicationContext.getApplicationContext();
            if (ctx == null) ctx = Utils.getCurrentActivity();
            SharedPreferences prefs = ctx != null ? ctx.getSharedPreferences("themeconfig", Context.MODE_PRIVATE) : null;
            String dayName = prefs != null ? prefs.getString("lastDayTheme", prefs.getString("lastDayCustomTheme", "Blue")) : "Blue";
            String nightName = prefs != null ? prefs.getString("lastDarkTheme", prefs.getString("lastDarkCustomTheme", "Dark Blue")) : "Dark Blue";

            Object dayTheme = invokeGetTheme(getThemeMethod, dayName);
            if (dayTheme == null || isThemeInfoDark(dayTheme)) {
                dayTheme = invokeGetTheme(getThemeMethod, "Blue");
                if (dayTheme == null || isThemeInfoDark(dayTheme)) {
                    dayTheme = invokeGetTheme(getThemeMethod, "Day");
                }
            }

            Object nightTheme = invokeGetTheme(getThemeMethod, nightName);
            if (nightTheme == null || !isThemeInfoDark(nightTheme)) {
                nightTheme = invokeGetTheme(getThemeMethod, "Dark Blue");
                if (nightTheme == null || !isThemeInfoDark(nightTheme)) {
                    nightTheme = invokeGetTheme(getThemeMethod, "Night");
                }
            }

            Object targetTheme = isLight() ? nightTheme : dayTheme;
            if (targetTheme == null) return false;

            Class<?> themeInfoCls = targetTheme.getClass();
            Method applyAnim = findStaticMethod(
                    themeCls,
                    Obfuscate.getMethodName("Theme", "applyThemeAnimated"),
                    null,
                    themeInfoCls, boolean.class, int.class, View.class);
            if (applyAnim != null) {
                applyAnim.invoke(null, targetTheme, false, -1, anchorView);
                return true;
            }

            String applyDirectName = Obfuscate.getMethodName("Theme", "applyTheme");
            Method applyDirect3 = findStaticMethod(
                    themeCls, applyDirectName, "applyTheme",
                    themeInfoCls, boolean.class, boolean.class);
            if (applyDirect3 != null) {
                applyDirect3.invoke(null, targetTheme, false, false);
                return true;
            }

            Method applyDirect2 = findStaticMethod(
                    themeCls, applyDirectName, "applyTheme",
                    themeInfoCls, boolean.class);
            if (applyDirect2 != null) {
                applyDirect2.invoke(null, targetTheme, false);
                return true;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    /**
     * Triggers Telegram's native {@code Theme.refreshThemeColors(false, false)} so any changed
     * TeleVip theme overrides (or revert back to original Telegram colors) take effect immediately
     * across all live screens, Paints, Drawables, and message bubbles without restarting Telegram.
     */
    public static boolean refreshCurrentThemeColors() {
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return false;

            Method refreshM = findStaticMethod(
                    themeCls,
                    Obfuscate.getMethodName("Theme", "refreshThemeColors"),
                    "refreshThemeColors",
                    boolean.class, boolean.class);
            if (refreshM != null) {
                refreshM.invoke(null, false, false);
                return true;
            }

            // Fallback: re-apply current ThemeInfo via applyTheme(currentTheme, isDark, false)
            Method getCurM = findStaticMethod(
                    themeCls,
                    Obfuscate.getMethodName("Theme", "getCurrentTheme"),
                    "getCurrentTheme");
            if (getCurM != null) {
                Object curTheme = getCurM.invoke(null);
                if (curTheme != null) {
                    boolean dark = !isLight();
                    Method apply3 = findStaticMethod(
                            themeCls,
                            Obfuscate.getMethodName("Theme", "applyTheme"),
                            "applyTheme",
                            curTheme.getClass(), boolean.class, boolean.class);
                    if (apply3 != null) {
                        apply3.invoke(null, curTheme, dark, false);
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    /**
     * Reads Telegram's active color for {@code keyId} via {@code Theme.getColor(int)} or
     * {@code Theme.getColor(int, boolean[], boolean)}.
     */
    public static int getColor(int keyId, int fallback) {
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return fallback;
            Method m = findStaticMethod(
                    themeCls,
                    Obfuscate.getMethodName("Theme", "getColor"),
                    "getColor",
                    int.class);
            if (m != null && m.getReturnType() == int.class) {
                Object res = m.invoke(null, keyId);
                if (res instanceof Integer) {
                    return (Integer) res;
                }
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    /**
     * Determines whether a Telegram {@code Theme.ResourcesProvider} instance represents a dark
     * palette (e.g. {@code PhotoViewer} or {@code Stories} forced-dark overlay). Returns
     * {@code null} when the provider polarity cannot be determined.
     */
    public static Boolean isResourcesProviderDark(Object resourcesProvider) {
        if (resourcesProvider == null) return null;
        try {
            Class<?> rpCls = resourcesProvider.getClass();
            String mapped = Obfuscate.getMethodName("ResourcesProvider", "isDark");
            Method m = null;
            if (mapped != null && !mapped.isEmpty()) {
                m = ReflectHelper.findMethodExactIfExists(rpCls, mapped);
            }
            if (m == null) {
                m = ReflectHelper.findMethodExactIfExists(rpCls, "isDark");
            }
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                m.setAccessible(true);
                Object res = m.invoke(resourcesProvider);
                if (res instanceof Boolean) {
                    return (Boolean) res;
                }
            }
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls != null) {
                String mappedThemeDark = Obfuscate.getMethodName("Theme", "isCurrentThemeDarkWithProvider");
                if (mappedThemeDark != null && !mappedThemeDark.isEmpty()) {
                    for (Method tm : themeCls.getDeclaredMethods()) {
                        if (Modifier.isStatic(tm.getModifiers()) && mappedThemeDark.equals(tm.getName())
                                && tm.getParameterCount() == 1 && tm.getReturnType() == boolean.class
                                && tm.getParameterTypes()[0].isInstance(resourcesProvider)) {
                            tm.setAccessible(true);
                            Object res = tm.invoke(null, resourcesProvider);
                            if (res instanceof Boolean) {
                                return (Boolean) res;
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Reads Telegram's built-in default color for {@code keyId} via {@code Theme.getDefaultColor(int)}
     * without consulting {@code currentColors} or triggering any override recursion.
     */
    public static int getDefaultColor(int keyId, int fallback) {
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return fallback;
            Method m = findStaticMethod(
                    themeCls,
                    Obfuscate.getMethodName("Theme", "getDefaultColor"),
                    "getDefaultColor",
                    int.class);
            if (m != null) {
                Object res = m.invoke(null, keyId);
                if (res instanceof Integer) {
                    return (Integer) res;
                }
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    /**
     * Reloads Telegram's chat wallpaper and broadcasts {@code didSetNewWallpapper} to all live chats.
     */
    public static boolean reloadWallpaper() {
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return false;
            Method m = findStaticMethod(
                    themeCls,
                    Obfuscate.getMethodName("Theme", "reloadWallpaper"),
                    "reloadWallpaper",
                    boolean.class);
            if (m != null) {
                m.invoke(null, false);
                return true;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return false;
    }

    private static Method findGetThemeMethod(Class<?> themeCls) {
        Method m = ReflectHelper.findMethodExactIfExists(
                themeCls, Obfuscate.getMethodName("Theme", "getTheme"), String.class);
        if (m == null) {
            m = ReflectHelper.findMethodExactIfExists(themeCls, "getTheme", String.class);
        }
        if (m != null && Modifier.isStatic(m.getModifiers())) {
            m.setAccessible(true);
            return m;
        }
        return null;
    }

    private static Method findStaticMethod(
            Class<?> cls, String mappedName, String fallbackName, Class<?>... paramTypes) {
        Method m = null;
        if (mappedName != null) {
            m = ReflectHelper.findMethodExactIfExists(cls, mappedName, (Object[]) paramTypes);
        }
        if (m == null && fallbackName != null && !fallbackName.equals(mappedName)) {
            m = ReflectHelper.findMethodExactIfExists(cls, fallbackName, (Object[]) paramTypes);
        }
        if (m != null && Modifier.isStatic(m.getModifiers())) {
            m.setAccessible(true);
            return m;
        }
        return null;
    }

    private static Object invokeGetTheme(Method getThemeMethod, String name) {
        if (name == null) return null;
        try {
            return getThemeMethod.invoke(null, name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isThemeInfoDark(Object themeInfo) {
        if (themeInfo == null) return false;
        try {
            Class<?> cls = themeInfo.getClass();
            Method m = ReflectHelper.findMethodExactIfExists(cls, Obfuscate.getMethodName("ThemeInfo", "isDark"));
            if (m == null) {
                m = ReflectHelper.findMethodExactIfExists(cls, "isDark");
            }
            if (m != null) {
                m.setAccessible(true);
                return (boolean) m.invoke(themeInfo);
            }
        } catch (Throwable ignored) {}
        return false;
    }
}
