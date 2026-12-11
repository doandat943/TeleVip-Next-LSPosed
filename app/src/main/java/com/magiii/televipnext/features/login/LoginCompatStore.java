package com.magiii.televipnext.features.login;

import android.content.Context;
import android.content.SharedPreferences;

import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.utils.Utils;

/**
 * Persists fixed Telegram Web v12 login-compatibility state in {@code TeleVipNext} prefs so it can
 * be read both in early {@code Application.onCreate} (before native {@code ConnectionsManager.init})
 * and inside {@code LoginActivity} without exposing manual version/layer parameters.
 */
public final class LoginCompatStore {

    public static final String PREF_V12_LOGIN_MODE = "LoginV12CompatMode";
    public static final String PREF_V12_PENDING_REOPEN_LOGIN = "LoginV12PendingReopenLogin";
    public static final String PREF_V12_POST_LOGIN_CLEANED = "LoginV12PostLoginCleaned";

    // Fixed Telegram Web 12 profile (last v12 series before Web v13 SMS-fee enforcement)
    public static final int V12_VERSION_CODE = 70379;
    public static final int V12_LAYER = 229;
    public static final String V12_APP_VERSION = "12.10.1 (70379)";

    private LoginCompatStore() {}

    public static boolean isV12CompatEnabled(Context ctx) {
        SharedPreferences sp = resolvePrefs(ctx);
        return sp != null && sp.getBoolean(PREF_V12_LOGIN_MODE, false);
    }

    public static void setV12CompatEnabled(Context ctx, boolean enabled) {
        SharedPreferences sp = resolvePrefs(ctx);
        if (sp == null) return;
        sp.edit().putBoolean(PREF_V12_LOGIN_MODE, enabled).commit();
    }

    public static boolean consumePendingReopenLogin(Context ctx) {
        SharedPreferences sp = resolvePrefs(ctx);
        if (sp == null || !sp.getBoolean(PREF_V12_PENDING_REOPEN_LOGIN, false)) {
            return false;
        }
        sp.edit().putBoolean(PREF_V12_PENDING_REOPEN_LOGIN, false).apply();
        return true;
    }

    public static void setPendingReopenLogin(Context ctx, boolean pending) {
        SharedPreferences sp = resolvePrefs(ctx);
        if (sp == null) return;
        sp.edit().putBoolean(PREF_V12_PENDING_REOPEN_LOGIN, pending).commit();
    }

    private static SharedPreferences resolvePrefs(Context ctx) {
        Context target = ctx;
        if (target == null) {
            target = ApplicationLoaderHook.peekApplicationContext();
        }
        if (target == null) {
            target = Utils.getCurrentActivity();
        }
        if (target == null) {
            target = ApplicationLoaderHook.getApplicationContext();
        }
        if (target == null) return null;
        try {
            return target.getSharedPreferences(ConfigPreferences.PREFS_NAME, Context.MODE_PRIVATE);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
