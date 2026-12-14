package com.magiii.televipnext.updater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.magiii.televipnext.ui.UpdateInstallerActivity;

/**
 * Non-exported receiver for explicit {@code PackageInstaller} commit status callbacks
 * required on Android 14+ ({@code targetSdk 34+}) when using {@code PendingIntent.FLAG_MUTABLE}.
 */
public final class UpdateSessionStatusReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        UpdateInstallerActivity.onSessionStatusBroadcast(intent);
    }
}
