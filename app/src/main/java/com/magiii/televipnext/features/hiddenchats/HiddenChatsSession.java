package com.magiii.televipnext.features.hiddenchats;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;

import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages the in-memory unlock session, background/screen-off auto-lock, automatic dismissal of
 * open hidden {@code ChatActivity} fragments, and {@code FLAG_SECURE} window protection.
 */
public final class HiddenChatsSession {

    private static final Object LOCK = new Object();
    private static volatile boolean lifecycleRegistered = false;

    private static volatile boolean unlocked = false;
    private static volatile boolean decoySession = false;
    private static volatile long backgroundSinceMs = 0L;
    private static volatile long suppressBackgroundLockUntilMs = 0L;

    private static final AtomicInteger STARTED_ACTIVITIES = new AtomicInteger(0);
    private static final AtomicInteger PROTECTED_DIALOGS = new AtomicInteger(0);
    private static final Map<Object, Boolean> OPEN_HIDDEN_CHATS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Activity, Boolean> SECURED_ACTIVITIES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private static final Runnable DELAYED_LOCK_TASK = () -> {
        if (STARTED_ACTIVITIES.get() <= 0) {
            lockNow();
        }
    };

    private HiddenChatsSession() {}

    public static void initLifecycle(Application app) {
        if (app == null || lifecycleRegistered) return;
        synchronized (LOCK) {
            if (lifecycleRegistered) return;
            lifecycleRegistered = true;
            try {
                app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                    @Override public void onActivityCreated(Activity a, Bundle b) {}
                    @Override public void onActivityResumed(Activity a) {
                        checkElapsedBackgroundLock();
                    }
                    @Override public void onActivityPaused(Activity a) {}
                    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                    @Override public void onActivityDestroyed(Activity a) {
                        SECURED_ACTIVITIES.remove(a);
                    }

                    @Override
                    public void onActivityStarted(Activity a) {
                        int count = STARTED_ACTIVITIES.incrementAndGet();
                        if (count == 1) {
                            MainHandlerHolder.INSTANCE.removeCallbacks(DELAYED_LOCK_TASK);
                            checkElapsedBackgroundLock();
                            backgroundSinceMs = 0L;
                        }
                    }

                    @Override
                    public void onActivityStopped(Activity a) {
                        int count = STARTED_ACTIVITIES.decrementAndGet();
                        if (count <= 0) {
                            STARTED_ACTIVITIES.set(0);
                            onAppEnteredBackground();
                        }
                    }
                });

                IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
                app.registerReceiver(new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (Intent.ACTION_SCREEN_OFF.equals(intent != null ? intent.getAction() : null)) {
                            lockNow();
                        }
                    }
                }, filter);
            } catch (Throwable t) {
                lifecycleRegistered = false;
                Logger.e(t);
            }
        }
    }

    public static boolean isUnlocked() {
        return unlocked;
    }

    public static boolean isDecoySession() {
        return unlocked && decoySession;
    }

    /**
     * Returns {@code true} only when the user unlocked with the real PIN or biometrics
     * (never when locked or inside a Decoy PIN session).
     */
    public static boolean isRealUnlocked() {
        return unlocked && !decoySession;
    }

    /**
     * Returns the set of dialog IDs on {@code account} that must be concealed across TeleVip UI
     * surfaces (Vault, Private Notes, chat pickers, exceptions, exports) in the current lock state.
     */
    public static Set<Long> getConcealedDialogs(int account) {
        if (isRealUnlocked()) {
            return Collections.emptySet();
        }
        return resolveConcealedDialogs(false, HiddenChatsConfig.load(), account);
    }

    /**
     * Returns {@code true} if {@code dialogId} on {@code account} should currently be hidden from
     * TeleVip UI surfaces.
     */
    public static boolean shouldConcealDialog(int account, long dialogId) {
        if (dialogId == 0L || isRealUnlocked()) {
            return false;
        }
        return resolveConcealedDialogs(false, HiddenChatsConfig.load(), account).contains(dialogId);
    }

    static Set<Long> resolveConcealedDialogs(boolean realUnlocked, HiddenChatsConfig.State state, int account) {
        if (realUnlocked || state == null || !state.enabled || !state.hasPinConfigured()) {
            return Collections.emptySet();
        }
        List<Long> ids = state.hiddenDialogs != null ? state.hiddenDialogs.get(String.valueOf(account)) : null;
        if (ids == null || ids.isEmpty()) {
            return Collections.emptySet();
        }
        return new java.util.LinkedHashSet<>(ids);
    }

    public static void markUnlocked(boolean decoy) {
        unlocked = true;
        decoySession = decoy;
        backgroundSinceMs = 0L;
        MainHandlerHolder.INSTANCE.removeCallbacks(DELAYED_LOCK_TASK);
    }

    public static boolean hasActiveProtectedUi() {
        return !OPEN_HIDDEN_CHATS.isEmpty() || PROTECTED_DIALOGS.get() > 0;
    }

    public static void registerProtectedDialog() {
        PROTECTED_DIALOGS.incrementAndGet();
    }

    public static void unregisterProtectedDialog() {
        PROTECTED_DIALOGS.updateAndGet(v -> Math.max(0, v - 1));
    }

    public static void suppressNextBackgroundLock(long durationMs) {
        suppressBackgroundLockUntilMs = durationMs > 0L
                ? System.currentTimeMillis() + durationMs
                : 0L;
    }

    public static void registerOpenHiddenChat(Object chatActivityObj, Activity hostActivity) {
        if (chatActivityObj != null) {
            OPEN_HIDDEN_CHATS.put(chatActivityObj, Boolean.TRUE);
        }
        if (hostActivity != null && HiddenChatsConfig.load().flagSecureEnabled) {
            applyFlagSecure(hostActivity, true);
        }
    }

    public static void unregisterOpenHiddenChat(Object chatActivityObj, Activity hostActivity) {
        if (chatActivityObj != null) {
            OPEN_HIDDEN_CHATS.remove(chatActivityObj);
        }
        if (hostActivity != null && OPEN_HIDDEN_CHATS.isEmpty()) {
            applyFlagSecure(hostActivity, false);
        }
    }

    public static void applyFlagSecure(Activity activity, boolean secure) {
        if (activity == null || activity.isFinishing() || activity.getWindow() == null) return;
        AndroidUtilities.runOnUIThread(() -> {
            try {
                if (secure) {
                    activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                    SECURED_ACTIVITIES.put(activity, Boolean.TRUE);
                } else if (SECURED_ACTIVITIES.remove(activity) != null) {
                    activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                }
            } catch (Throwable ignored) {}
        });
    }

    public static void lockNow() {
        boolean wasOpen = unlocked || !OPEN_HIDDEN_CHATS.isEmpty();
        unlocked = false;
        decoySession = false;
        backgroundSinceMs = 0L;
        MainHandlerHolder.INSTANCE.removeCallbacks(DELAYED_LOCK_TASK);
        if (!wasOpen) return;

        AndroidUtilities.runOnUIThread(() -> {
            List<Object> chats;
            synchronized (OPEN_HIDDEN_CHATS) {
                chats = new ArrayList<>(OPEN_HIDDEN_CHATS.keySet());
                OPEN_HIDDEN_CHATS.clear();
            }
            for (Object chatObj : chats) {
                finishFragmentImmediate(chatObj);
            }
            List<Activity> acts;
            synchronized (SECURED_ACTIVITIES) {
                acts = new ArrayList<>(SECURED_ACTIVITIES.keySet());
                SECURED_ACTIVITIES.clear();
            }
            for (Activity act : acts) {
                try {
                    if (act != null && !act.isFinishing() && act.getWindow() != null) {
                        act.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void onAppEnteredBackground() {
        long suppressUntil = suppressBackgroundLockUntilMs;
        if (suppressUntil > 0L) {
            suppressBackgroundLockUntilMs = 0L;
            if (System.currentTimeMillis() < suppressUntil) {
                return;
            }
        }
        if (!unlocked && OPEN_HIDDEN_CHATS.isEmpty()) return;
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        if (cfg.autoLockSeconds <= 0) {
            lockNow();
        } else {
            backgroundSinceMs = System.currentTimeMillis();
            MainHandlerHolder.INSTANCE.removeCallbacks(DELAYED_LOCK_TASK);
            MainHandlerHolder.INSTANCE.postDelayed(DELAYED_LOCK_TASK, cfg.autoLockSeconds * 1000L);
        }
    }

    private static void checkElapsedBackgroundLock() {
        if (!unlocked) return;
        long bg = backgroundSinceMs;
        if (bg <= 0L) return;
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        if (cfg.autoLockSeconds <= 0
                || (System.currentTimeMillis() - bg) >= cfg.autoLockSeconds * 1000L) {
            lockNow();
        }
    }

    public static void closeFragmentImmediate(Object fragmentObj) {
        finishFragmentImmediate(fragmentObj);
    }

    private static void finishFragmentImmediate(Object fragmentObj) {
        if (fragmentObj == null) return;
        try {
            String mBool = Obfuscate.getMethodName("BaseFragment", "finishFragmentBool");
            Method m = ReflectHelper.findMethodInHierarchy(fragmentObj.getClass(), mBool, boolean.class);
            if (m == null && !"finishFragment".equals(mBool)) {
                m = ReflectHelper.findMethodInHierarchy(fragmentObj.getClass(), "finishFragment", boolean.class);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(fragmentObj, false);
                return;
            }
            String m0 = Obfuscate.getMethodName("BaseFragment", "finishFragment");
            Method zero = ReflectHelper.findMethodInHierarchy(fragmentObj.getClass(), m0);
            if (zero != null) {
                zero.setAccessible(true);
                zero.invoke(fragmentObj);
            }
        } catch (Throwable ignored) {}
    }
}
