package com.magiii.televipnext.features.ui.chatlist;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Disables Android 14+ predictive back slide/scale animations in Telegram by wrapping any
 * registered {@link OnBackAnimationCallback} into a plain {@link OnBackInvokedCallback}.
 */
public final class DisablePredictiveBack {

    private static final Set<Class<?>> HOOKED_DISPATCHER_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, WeakReference<Object>> WRAPPED_CALLBACKS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private DisablePredictiveBack() {}

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 34;
    }

    static boolean shouldWrapCallback(int sdkInt, boolean enabled, boolean isAnimationCallback) {
        return sdkInt >= 34 && enabled && isAnimationCallback;
    }

    public static boolean isEnabledEarly(Context ctx) {
        if (ctx == null) return false;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(ConfigPreferences.PREFS_NAME, Context.MODE_PRIVATE);
            return sp != null && sp.getBoolean(Keys.DisablePredictiveBack, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void init() {
        // Requires restart; applied early during LaunchActivity#onCreate before Telegram registers callbacks.
    }

    public static void initForActivity(Activity activity) {
        if (activity == null || !isSupported() || !isEnabledEarly(activity)) return;
        try {
            Api34Helper.install(activity);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    @SuppressLint("NewApi")
    private static final class Api34Helper {
        static void install(Activity activity) {
            OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
            if (dispatcher == null) return;
            Class<?> dispatcherCls = dispatcher.getClass();
            if (!HOOKED_DISPATCHER_CLASSES.add(dispatcherCls)) return;

            Method regM = ReflectHelper.findMethodInHierarchy(
                    dispatcherCls, "registerOnBackInvokedCallback", int.class, OnBackInvokedCallback.class);
            if (regM != null) {
                HMethod.hookMethod(regM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 2) return;
                        Object cb = param.args[1];
                        if (!shouldWrapCallback(Build.VERSION.SDK_INT, true, cb instanceof OnBackAnimationCallback)) {
                            return;
                        }
                        final WeakReference<OnBackInvokedCallback> origRef =
                                new WeakReference<>((OnBackInvokedCallback) cb);
                        OnBackInvokedCallback plain = () -> {
                            OnBackInvokedCallback target = origRef.get();
                            if (target != null) {
                                target.onBackInvoked();
                            }
                        };
                        WRAPPED_CALLBACKS.put(cb, new WeakReference<>(plain));
                        param.args[1] = plain;
                    }
                });
            }

            Method unregM = ReflectHelper.findMethodInHierarchy(
                    dispatcherCls, "unregisterOnBackInvokedCallback", OnBackInvokedCallback.class);
            if (unregM != null) {
                HMethod.hookMethod(unregM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length < 1 || param.args[0] == null) return;
                        WeakReference<Object> wrappedRef = WRAPPED_CALLBACKS.remove(param.args[0]);
                        Object wrapped = wrappedRef != null ? wrappedRef.get() : null;
                        if (wrapped != null) {
                            param.args[0] = wrapped;
                        }
                    }
                });
            }
        }
    }
}
