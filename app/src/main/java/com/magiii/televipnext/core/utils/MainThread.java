package com.magiii.televipnext.core.utils;

import android.os.Handler;
import android.os.Looper;

/**
 * Shared main-thread UI dispatcher replacing per-class {@code MainHandlerHolder} singletons
 * and ad-hoc {@code new Handler(Looper.getMainLooper())} allocations.
 */
public final class MainThread {

    private static final class Holder {
        static final Handler HANDLER = new Handler(Looper.getMainLooper());
    }

    private MainThread() {}

    public static Handler handler() {
        return Holder.HANDLER;
    }

    public static boolean isMainThread() {
        try {
            Looper main = Looper.getMainLooper();
            return main != null && Looper.myLooper() == main;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void post(Runnable r) {
        if (r != null) {
            Holder.HANDLER.post(r);
        }
    }

    public static void postDelayed(Runnable r, long delayMs) {
        if (r != null) {
            Holder.HANDLER.postDelayed(r, delayMs);
        }
    }

    public static void removeCallbacks(Runnable r) {
        if (r != null) {
            Holder.HANDLER.removeCallbacks(r);
        }
    }

    public static void runOrPost(Runnable r) {
        if (r == null) return;
        if (isMainThread()) {
            r.run();
        } else {
            Holder.HANDLER.post(r);
        }
    }
}
