package com.magiii.televipnext.ui;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.utils.MainThread;

import java.util.Locale;
/**
 * Cross-process restart trampoline hosted in the module APK.
 * Holds foreground focus briefly while the host Telegram client exits, then cold-starts it.
 * Hardened for Xiaomi HyperOS / MIUI background-activity-launch restrictions (BUG-029) by
 * pairing the foreground trampoline with a cancellable exact/idle AlarmManager backup.
 */
public class RestartTrampolineActivity extends Activity {

    public static final String EXTRA_TARGET_PACKAGE = "target_package";
    public static final String EXTRA_TARGET_COMPONENT = "target_component";

    private static final int BACKUP_ALARM_REQUEST_CODE = 0x54565254;
    private static final long RELAUNCH_DELAY_MS = 500L;
    private static final long KILL_DELAY_STANDARD_MS = 220L;
    private static final long KILL_DELAY_HYPEROS_MS = 380L;
    private static final long BACKUP_ALARM_DELAY_MS = 1400L;
    private static final long FALLBACK_ALARM_DELAY_MS = 450L;
    private static final long RESTART_DEBOUNCE_MS = 2500L;

    private static long lastRestartAttemptElapsedMs = Long.MIN_VALUE;

    private boolean scheduled = false;
    private Runnable relaunchRunnable;
    private PendingIntent armedBackupAlarm;

    static int backupAlarmCreateFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    }

    static int backupAlarmLookupFlags() {
        return PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE;
    }

    static int legacyBackupAlarmLookupFlags() {
        return PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE;
    }

    static synchronized boolean tryAcquireRestartSlot(long nowElapsedMs) {
        if (lastRestartAttemptElapsedMs != Long.MIN_VALUE
                && nowElapsedMs >= lastRestartAttemptElapsedMs
                && nowElapsedMs - lastRestartAttemptElapsedMs < RESTART_DEBOUNCE_MS) {
            return false;
        }
        lastRestartAttemptElapsedMs = nowElapsedMs;
        return true;
    }

    private static synchronized void clearRestartSlot() {
        lastRestartAttemptElapsedMs = Long.MIN_VALUE;
    }

    static synchronized void resetRestartSlotForTests() {
        clearRestartSlot();
    }

    public static boolean isHyperOsOrMiui(String manufacturer, String brand) {
        String m = manufacturer != null ? manufacturer.toLowerCase(Locale.ROOT) : "";
        String b = brand != null ? brand.toLowerCase(Locale.ROOT) : "";
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")
                || b.contains("xiaomi") || b.contains("redmi") || b.contains("poco");
    }

    public static long resolveKillDelayMs(String manufacturer, String brand) {
        return isHyperOsOrMiui(manufacturer, brand) ? KILL_DELAY_HYPEROS_MS : KILL_DELAY_STANDARD_MS;
    }

    public static void restartHost(Activity act) {
        if (act == null) return;
        if (!tryAcquireRestartSlot(SystemClock.elapsedRealtime())) return;
        String hostPkg = act.getPackageName();
        Intent hostLaunch = buildTargetLaunchIntent(act, hostPkg, null);
        ComponentName hostComp = hostLaunch != null ? hostLaunch.getComponent() : null;
        long killDelayMs = resolveKillDelayMs(Build.MANUFACTURER, Build.BRAND);

        try {
            Intent trampoline = new Intent()
                    .setClassName(BuildConfig.APPLICATION_ID, RestartTrampolineActivity.class.getName())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    .putExtra(EXTRA_TARGET_PACKAGE, hostPkg);
            if (hostComp != null) {
                trampoline.putExtra(EXTRA_TARGET_COMPONENT, hostComp);
            }
            act.startActivity(trampoline);
            act.overridePendingTransition(0, 0);
            MainThread.postDelayed(() -> {
                try { act.finishAffinity(); } catch (Throwable ignored) {}
                android.os.Process.killProcess(android.os.Process.myPid());
                Runtime.getRuntime().exit(0);
            }, killDelayMs);
            return;
        } catch (Throwable ignored) {}

        // Fallback when module trampoline could not be launched: schedule alarm under host UID and exit.
        if (hostLaunch != null) {
            scheduleBackupAlarm(act.getApplicationContext(), hostPkg, hostComp, FALLBACK_ALARM_DELAY_MS);
            MainThread.postDelayed(() -> {
                try { act.finishAffinity(); } catch (Throwable ignored) {}
                android.os.Process.killProcess(android.os.Process.myPid());
                Runtime.getRuntime().exit(0);
            }, 180L);
        } else {
            clearRestartSlot();
        }
    }

    private static Intent buildTargetLaunchIntent(Context ctx, String targetPkg, ComponentName fallbackComp) {
        if (ctx == null || targetPkg == null || targetPkg.isEmpty()) return null;
        Intent launchIntent = ctx.getPackageManager().getLaunchIntentForPackage(targetPkg);
        if (launchIntent == null && fallbackComp != null && targetPkg.equals(fallbackComp.getPackageName())) {
            launchIntent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(fallbackComp);
        }
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }
        return launchIntent;
    }

    private static PendingIntent scheduleBackupAlarm(
            Context ctx, String targetPkg, ComponentName fallbackComp, long delayMs) {
        Intent launchIntent = buildTargetLaunchIntent(ctx, targetPkg, fallbackComp);
        if (ctx == null || launchIntent == null) return null;
        try {
            PendingIntent pi = buildLaunchPendingIntent(ctx, launchIntent);
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null || pi == null) return null;
            long triggerAt = SystemClock.elapsedRealtime() + delayMs;
            boolean canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms();
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            }
            return pi;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static PendingIntent buildLaunchPendingIntent(Context ctx, Intent intent) {
        int flags = backupAlarmCreateFlags();
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                ActivityOptions opts = ActivityOptions.makeBasic();
                if (Build.VERSION.SDK_INT >= 35) {
                    opts.setPendingIntentCreatorBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                } else {
                    opts.setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                }
                return PendingIntent.getActivity(ctx, BACKUP_ALARM_REQUEST_CODE, intent, flags, opts.toBundle());
            } catch (Throwable ignored) {}
        }
        return PendingIntent.getActivity(ctx, BACKUP_ALARM_REQUEST_CODE, intent, flags);
    }

    private static void cancelBackupAlarm(
            Context ctx, PendingIntent armed, String targetPkg, ComponentName fallbackComp) {
        if (ctx == null) return;
        AlarmManager am = null;
        try {
            am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        } catch (Throwable ignored) {}
        if (armed != null) {
            try {
                if (am != null) am.cancel(armed);
                armed.cancel();
            } catch (Throwable ignored) {}
        }
        Intent launchIntent = buildTargetLaunchIntent(ctx, targetPkg, fallbackComp);
        if (launchIntent == null || am == null) return;
        cancelAlarmByLookup(ctx, am, launchIntent, backupAlarmLookupFlags());
        cancelAlarmByLookup(ctx, am, launchIntent, legacyBackupAlarmLookupFlags());
    }

    private static void cancelAlarmByLookup(Context ctx, AlarmManager am, Intent launchIntent, int flags) {
        try {
            PendingIntent pi = PendingIntent.getActivity(ctx, BACKUP_ALARM_REQUEST_CODE, launchIntent, flags);
            if (pi != null) {
                am.cancel(pi);
                pi.cancel();
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        if (!isAllowedPackage(getIntent() != null ? getIntent().getStringExtra(EXTRA_TARGET_PACKAGE) : null)) {
            finish();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (scheduled) return;
        scheduled = true;

        Intent incoming = getIntent();
        String targetPkg = incoming != null ? incoming.getStringExtra(EXTRA_TARGET_PACKAGE) : null;
        if (!isAllowedPackage(targetPkg)) {
            finish();
            return;
        }
        @SuppressWarnings("deprecation")
        ComponentName fallbackComp = incoming != null ? incoming.getParcelableExtra(EXTRA_TARGET_COMPONENT) : null;
        final Context appCtx = getApplicationContext();

        // Cancel any stale module alarm, then arm a backup alarm under this module's UID so BAL drops recover.
        cancelBackupAlarm(appCtx, armedBackupAlarm, targetPkg, fallbackComp);
        armedBackupAlarm = scheduleBackupAlarm(appCtx, targetPkg, fallbackComp, BACKUP_ALARM_DELAY_MS);

        relaunchRunnable = () -> {
            relaunchRunnable = null;
            try {
                Intent launchIntent = buildTargetLaunchIntent(this, targetPkg, fallbackComp);
                if (launchIntent != null) {
                    startActivity(launchIntent);
                    cancelBackupAlarm(appCtx, armedBackupAlarm, targetPkg, fallbackComp);
                    armedBackupAlarm = null;
                }
            } catch (Throwable ignored) {
            } finally {
                finish();
                overridePendingTransition(0, 0);
            }
        };
        MainThread.postDelayed(relaunchRunnable, RELAUNCH_DELAY_MS);
    }

    @Override
    protected void onDestroy() {
        if (relaunchRunnable != null) {
            MainThread.removeCallbacks(relaunchRunnable);
            relaunchRunnable = null;
        }
        super.onDestroy();
    }

    private boolean isAllowedPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        for (ClientManager.Client c : ClientManager.Client.values()) {
            if (c.hasPackage(pkg)) return true;
        }
        try {
            return getPackageManager().getActivityInfo(
                    new ComponentName(pkg, ClassNames.LAUNCH_ACTIVITY), 0) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
