package com.magiii.televipnext.features.hiddenchats;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.WindowManager;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Manages the in-memory unlock session, background/screen-off auto-lock, automatic dismissal of
 * open hidden {@code ChatActivity} fragments, and {@code FLAG_SECURE} window protection.
 */
public final class HiddenChatsSession {

    private enum SessionState {
        LOCKED,
        UNLOCKED_REAL,
        UNLOCKED_DECOY
    }

    private static final Object LOCK = new Object();
    private static volatile boolean lifecycleRegistered = false;
    private static volatile Context appContext;

    private static final AtomicReference<SessionState> SESSION_STATE =
            new AtomicReference<>(SessionState.LOCKED);
    private static final AtomicReference<HiddenChatsWifiMonitor.WifiSnapshot> LAST_WIFI_SNAPSHOT =
            new AtomicReference<>(HiddenChatsWifiMonitor.WifiSnapshot.EMPTY);
    private static volatile long backgroundSinceMs = 0L;
    private static volatile long suppressBackgroundLockUntilMs = 0L;
    private static volatile Long testMonotonicNowMs = null;

    private static final AtomicInteger STARTED_ACTIVITIES = new AtomicInteger(0);
    private static final AtomicInteger PROTECTED_DIALOGS = new AtomicInteger(0);
    private static final Map<Object, Boolean> OPEN_HIDDEN_CHATS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Runnable> PROTECTED_SHEETS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Activity, Boolean> SECURED_ACTIVITIES =
            Collections.synchronizedMap(new WeakHashMap<>());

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
            appContext = app.getApplicationContext();
            try {
                HiddenChatsWifiMonitor.init(app);
                app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                    @Override public void onActivityCreated(Activity a, Bundle b) {}
                    @Override public void onActivityResumed(Activity a) {
                        onForegroundCheck();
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
                            MainThread.removeCallbacks(DELAYED_LOCK_TASK);
                            onForegroundCheck();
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
                            onScreenOff();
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
        return SESSION_STATE.get() != SessionState.LOCKED;
    }

    public static boolean isDecoySession() {
        return SESSION_STATE.get() == SessionState.UNLOCKED_DECOY;
    }

    /**
     * Returns {@code true} only when the user unlocked with the real PIN or biometrics
     * (never when locked or inside a Decoy PIN session).
     */
    public static boolean isRealUnlocked() {
        return SESSION_STATE.get() == SessionState.UNLOCKED_REAL;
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
        SESSION_STATE.set(decoy ? SessionState.UNLOCKED_DECOY : SessionState.UNLOCKED_REAL);
        backgroundSinceMs = 0L;
        removeDelayedLockCallbacks();
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        if (cfg.wifiRulesEnabled) {
            LAST_WIFI_SNAPSHOT.set(HiddenChatsWifiMonitor.getCurrentSnapshot(appContext));
        }
    }

    public static boolean hasActiveProtectedUi() {
        return !OPEN_HIDDEN_CHATS.isEmpty()
                || PROTECTED_DIALOGS.get() > 0
                || !PROTECTED_SHEETS.isEmpty();
    }

    public static void registerProtectedDialog() {
        PROTECTED_DIALOGS.incrementAndGet();
    }

    public static void unregisterProtectedDialog() {
        PROTECTED_DIALOGS.updateAndGet(v -> Math.max(0, v - 1));
    }

    public static void registerProtectedSheet(Object token, Runnable onLockDismiss) {
        if (token != null && onLockDismiss != null) {
            PROTECTED_SHEETS.put(token, onLockDismiss);
        }
    }

    public static void unregisterProtectedSheet(Object token) {
        if (token != null) {
            PROTECTED_SHEETS.remove(token);
        }
    }

    public static void suppressNextBackgroundLock(long durationMs) {
        suppressBackgroundLockUntilMs = durationMs > 0L
                ? monotonicNowMs() + durationMs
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
        MainThread.post(() -> {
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
        SessionState prev = SESSION_STATE.getAndSet(SessionState.LOCKED);
        boolean wasOpen = prev != SessionState.LOCKED
                || !OPEN_HIDDEN_CHATS.isEmpty()
                || !PROTECTED_SHEETS.isEmpty();
        backgroundSinceMs = 0L;
        removeDelayedLockCallbacks();
        if (!wasOpen) return;

        runCleanupNowOrPost(() -> {
            List<Object> chats;
            synchronized (OPEN_HIDDEN_CHATS) {
                chats = new ArrayList<>(OPEN_HIDDEN_CHATS.keySet());
                OPEN_HIDDEN_CHATS.clear();
            }
            for (Object chatObj : chats) {
                finishFragmentImmediate(chatObj);
            }
            List<Runnable> sheets;
            synchronized (PROTECTED_SHEETS) {
                sheets = new ArrayList<>(PROTECTED_SHEETS.values());
                PROTECTED_SHEETS.clear();
            }
            for (Runnable dismissTask : sheets) {
                try {
                    if (dismissTask != null) dismissTask.run();
                } catch (Throwable ignored) {}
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

    static void onScreenOff() {
        if (!isUnlocked() && OPEN_HIDDEN_CHATS.isEmpty() && PROTECTED_SHEETS.isEmpty()) return;
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        if (cfg.wifiRulesEnabled) {
            HiddenChatsWifiMonitor.WifiSnapshot cur = HiddenChatsWifiMonitor.getCurrentSnapshot(appContext);
            HiddenChatsWifiMonitor.WifiSnapshot prev = LAST_WIFI_SNAPSHOT.getAndSet(cur);
            if (HiddenChatsWifiMonitor.evaluateLockDecision(
                    prev, cur, HiddenChatsWifiMonitor.LockEvent.SCREEN_OFF, cfg)
                    == HiddenChatsWifiMonitor.LockDecision.KEEP_UNLOCKED) {
                return;
            }
        }
        lockNow();
    }

    static void onForegroundCheck() {
        if (isUnlocked() || !OPEN_HIDDEN_CHATS.isEmpty() || !PROTECTED_SHEETS.isEmpty()) {
            HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
            if (cfg.wifiRulesEnabled) {
                HiddenChatsWifiMonitor.WifiSnapshot cur = HiddenChatsWifiMonitor.getCurrentSnapshot(appContext);
                HiddenChatsWifiMonitor.WifiSnapshot prev = LAST_WIFI_SNAPSHOT.getAndSet(cur);
                if (HiddenChatsWifiMonitor.evaluateLockDecision(
                        prev, cur, HiddenChatsWifiMonitor.LockEvent.FOREGROUND_CHECK, cfg)
                        == HiddenChatsWifiMonitor.LockDecision.LOCK_NOW) {
                    lockNow();
                    return;
                }
            }
        }
        checkElapsedBackgroundLock();
    }

    static void onWifiSnapshotChanged(HiddenChatsWifiMonitor.WifiSnapshot cur) {
        HiddenChatsWifiMonitor.WifiSnapshot next = cur != null ? cur : HiddenChatsWifiMonitor.WifiSnapshot.EMPTY;
        HiddenChatsWifiMonitor.WifiSnapshot prev = LAST_WIFI_SNAPSHOT.getAndSet(next);
        if (!isUnlocked() && OPEN_HIDDEN_CHATS.isEmpty() && PROTECTED_SHEETS.isEmpty()) return;
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        if (HiddenChatsWifiMonitor.evaluateLockDecision(
                prev, next, HiddenChatsWifiMonitor.LockEvent.NETWORK_CHANGED, cfg)
                == HiddenChatsWifiMonitor.LockDecision.LOCK_NOW) {
            lockNow();
        }
    }

    static void onAppEnteredBackground() {
        long suppressUntil = suppressBackgroundLockUntilMs;
        if (suppressUntil > 0L) {
            suppressBackgroundLockUntilMs = 0L;
            if (monotonicNowMs() < suppressUntil) {
                return;
            }
        }
        if (!isUnlocked() && OPEN_HIDDEN_CHATS.isEmpty() && PROTECTED_SHEETS.isEmpty()) return;
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        if (cfg.wifiRulesEnabled) {
            HiddenChatsWifiMonitor.WifiSnapshot cur = HiddenChatsWifiMonitor.getCurrentSnapshot(appContext);
            HiddenChatsWifiMonitor.WifiSnapshot prev = LAST_WIFI_SNAPSHOT.getAndSet(cur);
            HiddenChatsWifiMonitor.LockDecision decision = HiddenChatsWifiMonitor.evaluateLockDecision(
                    prev, cur, HiddenChatsWifiMonitor.LockEvent.BACKGROUND, cfg);
            if (decision == HiddenChatsWifiMonitor.LockDecision.LOCK_NOW) {
                lockNow();
                return;
            }
            if (decision == HiddenChatsWifiMonitor.LockDecision.KEEP_UNLOCKED) {
                backgroundSinceMs = 0L;
                removeDelayedLockCallbacks();
                return;
            }
        }
        if (cfg.autoLockSeconds <= 0) {
            lockNow();
        } else {
            backgroundSinceMs = monotonicNowMs();
            if (hasMainLooper()) {
                MainThread.removeCallbacks(DELAYED_LOCK_TASK);
                MainThread.postDelayed(DELAYED_LOCK_TASK, cfg.autoLockSeconds * 1000L);
            }
        }
    }

    static void checkElapsedBackgroundLock() {
        if (!isUnlocked()) return;
        long bg = backgroundSinceMs;
        if (bg <= 0L) return;
        HiddenChatsConfig.State cfg = HiddenChatsConfig.load();
        long elapsed = monotonicNowMs() - bg;
        if (cfg.autoLockSeconds <= 0 || elapsed < 0L || elapsed >= cfg.autoLockSeconds * 1000L) {
            lockNow();
        }
    }

    static long monotonicNowMs() {
        Long testNow = testMonotonicNowMs;
        if (testNow != null) return testNow;
        try {
            long rt = SystemClock.elapsedRealtime();
            if (rt > 0L) return rt;
        } catch (Throwable ignored) {}
        return System.nanoTime() / 1_000_000L;
    }

    static void setMonotonicNowMsForTest(Long ms) {
        testMonotonicNowMs = ms;
    }

    static void resetForTest() {
        testMonotonicNowMs = null;
        appContext = null;
        SESSION_STATE.set(SessionState.LOCKED);
        LAST_WIFI_SNAPSHOT.set(HiddenChatsWifiMonitor.WifiSnapshot.EMPTY);
        HiddenChatsWifiMonitor.resetForTest();
        backgroundSinceMs = 0L;
        suppressBackgroundLockUntilMs = 0L;
        STARTED_ACTIVITIES.set(0);
        PROTECTED_DIALOGS.set(0);
        OPEN_HIDDEN_CHATS.clear();
        PROTECTED_SHEETS.clear();
        SECURED_ACTIVITIES.clear();
    }

    private static boolean hasMainLooper() {
        try {
            return Looper.getMainLooper() != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void removeDelayedLockCallbacks() {
        if (hasMainLooper()) {
            MainThread.removeCallbacks(DELAYED_LOCK_TASK);
        }
    }

    private static void runCleanupNowOrPost(Runnable r) {
        if (r == null) return;
        if (MainThread.isMainThread() || !hasMainLooper()) {
            r.run();
        } else {
            MainThread.post(r);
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
