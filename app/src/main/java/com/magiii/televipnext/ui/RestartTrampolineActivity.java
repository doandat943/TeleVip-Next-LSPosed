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
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassNames;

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
    public static final String EXTRA_BACKUP_ALARM_REQ = "backup_alarm_req";

    private static final int BACKUP_ALARM_REQUEST_CODE = 0x54565254;
    private static final long RELAUNCH_DELAY_MS = 500L;
    private static final long KILL_DELAY_STANDARD_MS = 220L;
    private static final long KILL_DELAY_HYPEROS_MS = 380L;
    private static final long BACKUP_ALARM_DELAY_MS = 1400L;

    private boolean scheduled = false;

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
        String hostPkg = act.getPackageName();
        Intent hostLaunch = act.getPackageManager().getLaunchIntentForPackage(hostPkg);
        ComponentName hostComp = hostLaunch != null ? hostLaunch.getComponent() : null;

        // Arm a cancellable backup PendingIntent alarm first so HyperOS/MIUI BAL drops never leave the app closed.
        boolean backupArmed = scheduleBackupAlarm(act, hostLaunch, BACKUP_ALARM_DELAY_MS);
        long killDelayMs = resolveKillDelayMs(Build.MANUFACTURER, Build.BRAND);

        try {
            Intent trampoline = new Intent()
                    .setClassName("com.magiii.televipnext", RestartTrampolineActivity.class.getName())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    .putExtra(EXTRA_TARGET_PACKAGE, hostPkg)
                    .putExtra(EXTRA_BACKUP_ALARM_REQ, backupArmed ? BACKUP_ALARM_REQUEST_CODE : 0);
            if (hostComp != null) {
                trampoline.putExtra(EXTRA_TARGET_COMPONENT, hostComp);
            }
            act.startActivity(trampoline);
            act.overridePendingTransition(0, 0);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try { act.finishAffinity(); } catch (Throwable ignored) {}
                android.os.Process.killProcess(android.os.Process.myPid());
                Runtime.getRuntime().exit(0);
            }, killDelayMs);
            return;
        } catch (Throwable ignored) {}

        // Fallback if module trampoline could not be launched: shorten alarm delay and exit cleanly.
        if (hostLaunch != null) {
            scheduleBackupAlarm(act, hostLaunch, 450L);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try { act.finishAffinity(); } catch (Throwable ignored) {}
                android.os.Process.killProcess(android.os.Process.myPid());
                Runtime.getRuntime().exit(0);
            }, 180L);
        }
    }

    private static boolean scheduleBackupAlarm(Context ctx, Intent hostLaunch, long delayMs) {
        if (ctx == null || hostLaunch == null) return false;
        try {
            Intent launchCopy = new Intent(hostLaunch);
            launchCopy.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            PendingIntent pi = buildLaunchPendingIntent(ctx, launchCopy);
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null || pi == null) return false;
            long triggerAt = SystemClock.elapsedRealtime() + delayMs;
            if (am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static PendingIntent buildLaunchPendingIntent(Context ctx, Intent intent) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE;
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                ActivityOptions opts = ActivityOptions.makeBasic();
                if (Build.VERSION.SDK_INT >= 35) {
                    opts.setPendingIntentCreatorBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                }
                opts.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                return PendingIntent.getActivity(ctx, BACKUP_ALARM_REQUEST_CODE, intent, flags, opts.toBundle());
            } catch (Throwable ignored) {}
        }
        return PendingIntent.getActivity(ctx, BACKUP_ALARM_REQUEST_CODE, intent, flags);
    }

    private void cancelBackupAlarmIfNeeded(Intent launchIntent) {
        try {
            int req = getIntent() != null ? getIntent().getIntExtra(EXTRA_BACKUP_ALARM_REQ, 0) : 0;
            if (req == 0 || launchIntent == null) return;
            PendingIntent pi = PendingIntent.getActivity(
                    this, req, launchIntent, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null && pi != null) {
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

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Intent launchIntent = null;
            try {
                launchIntent = getPackageManager().getLaunchIntentForPackage(targetPkg);
                if (launchIntent == null && fallbackComp != null && targetPkg.equals(fallbackComp.getPackageName())) {
                    launchIntent = new Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(fallbackComp);
                }
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK
                            | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    cancelBackupAlarmIfNeeded(launchIntent);
                    startActivity(launchIntent);
                }
            } catch (Throwable ignored) {
            } finally {
                finish();
                overridePendingTransition(0, 0);
            }
        }, RELAUNCH_DELAY_MS);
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
