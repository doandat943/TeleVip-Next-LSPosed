package com.magiii.televipnext.core.config;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Looper;

import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.logging.Logger;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class ConfigPreferences {

    public static final String PREFS_NAME = "TeleVipNext";

    private static volatile SharedPreferences sharedPreferences;


    public static void init() {
        sharedPreferences = ApplicationLoaderHook.getApplicationContext().getSharedPreferences(PREFS_NAME, Activity.MODE_PRIVATE);
    }

    public static boolean isInitialized() {
        return sharedPreferences != null;
    }

    public static boolean contains(String key) {
        SharedPreferences sp = sharedPreferences;
        return sp != null && key != null && sp.contains(key);
    }

    public static boolean getBoolean(String key) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return false;
        try {
            return sp.getBoolean(key, false);
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
            return false;
        }
    }

    public static void putBoolean(String key, boolean b) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return;
        try {
            sp.edit().putBoolean(key, b).apply();
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
        }
    }

    public static int getInt(String key) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return 0;
        try {
            return sp.getInt(key, 0);
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
            return 0;
        }
    }

    public static void putInt(String key, int var) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return;
        try {
            sp.edit().putInt(key, var).apply();
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
        }
    }

    public static long getLong(String key) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return 0L;
        try {
            return sp.getLong(key, 0L);
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
            return 0L;
        }
    }

    public static void putLong(String key, long val) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return;
        try {
            sp.edit().putLong(key, val).apply();
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
        }
    }

    public static String getString(String key) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return null;
        try {
            return sp.getString(key, null);
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
            return null;
        }
    }

    public static void putString(String key, String v) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return;
        try {
            sp.edit().putString(key, v).apply();
        } catch (ClassCastException e) {
            sp.edit().remove(key).apply();
        }
    }

    public static void remove(String key) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return;
        try {
            if (key == null) return;
            sp.edit().remove(key).apply();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Returns an immutable point-in-time snapshot of all entries stored in {@code TeleVipNext} prefs.
     */
    public static Map<String, Object> getAllSnapshot() {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return Collections.emptyMap();
        try {
            Map<String, ?> all = sp.getAll();
            if (all == null || all.isEmpty()) return Collections.emptyMap();
            return new LinkedHashMap<>(all);
        } catch (Throwable t) {
            Logger.e(t);
            return Collections.emptyMap();
        }
    }

    /**
     * Atomically removes {@code keysToRemove} and writes typed {@code values} ({@link Boolean},
     * {@link Integer}, or {@link String}) in a single {@link SharedPreferences.Editor} transaction.
     * Uses non-blocking {@code apply()} on the main/UI thread and synchronous {@code commit()} off-main.
     */
    public static boolean applyBatch(Map<String, Object> values, Set<String> keysToRemove) {
        SharedPreferences sp = sharedPreferences;
        if (sp == null) return false;
        try {
            SharedPreferences.Editor editor = sp.edit();
            if (keysToRemove != null) {
                for (String key : keysToRemove) {
                    if (key != null) editor.remove(key);
                }
            }
            if (values != null) {
                for (Map.Entry<String, Object> entry : values.entrySet()) {
                    String key = entry.getKey();
                    Object val = entry.getValue();
                    if (key == null) continue;
                    if (val instanceof Boolean) {
                        editor.putBoolean(key, (Boolean) val);
                    } else if (val instanceof Integer) {
                        editor.putInt(key, (Integer) val);
                    } else if (val instanceof String) {
                        editor.putString(key, (String) val);
                    }
                }
            }
            if (isOnMainThread()) {
                editor.apply();
                return true;
            }
            return editor.commit();
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean isOnMainThread() {
        try {
            Looper main = Looper.getMainLooper();
            return main != null && Looper.myLooper() == main;
        } catch (Throwable ignored) {
            return false;
        }
    }

}
