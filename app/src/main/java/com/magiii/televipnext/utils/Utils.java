package com.magiii.televipnext.utils;

import android.app.Activity;

import java.lang.ref.WeakReference;

public class Utils {
    public static String pkgName = null;
    public static String modulePath = null;
    public static String sourceDir = null;
    public static ClassLoader classLoader = null;
    public static final String issue = "Your Telegram client may be an incompatible version with TeleVip Next. Please download the latest version that is compatible with TeleVip Next.";

    private static WeakReference<Activity> currentActivity;

    public static void setCurrentActivity(Activity activity) {
        currentActivity = new WeakReference<>(activity);
    }

    public static Activity getCurrentActivity() {
        return currentActivity != null ? currentActivity.get() : null;
    }

    public static String getFieldAsString(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof CharSequence) {
            return value.toString();
        }
        return String.valueOf(value);
    }
}
