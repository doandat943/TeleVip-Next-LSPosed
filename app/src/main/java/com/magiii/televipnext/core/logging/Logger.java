package com.magiii.televipnext.core.logging;

import static com.magiii.televipnext.core.utils.Utils.pkgName;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.xposed.XposedCompat;

public class Logger {

    private static final String TAG = "TeleVipNext";
    private static volatile String cachedHostVersionBlock;

    private static String getHostVersionBlock() {
        String cached = cachedHostVersionBlock;
        if (cached != null) return cached;
        try {
            Context ctx = HostApplicationContext.peekApplicationContext();
            if (ctx != null) {
                PackageManager pm = ctx.getPackageManager();
                PackageInfo info = pm.getPackageInfo(ctx.getPackageName(), 0);
                String block = "versionName: " + info.versionName + "\n"
                        + "versionCode: " + info.getLongVersionCode() + "\n";
                cachedHostVersionBlock = block;
                return block;
            }
        } catch (Throwable ignored) {
            String err = "versionName/versionCode: error retrieving\n";
            cachedHostVersionBlock = err;
            return err;
        }
        return "versionName/versionCode: unavailable\n";
    }

    public static String sanitize(String text) {
        return text == null ? null : DiagnosticLogBuffer.sanitize(text);
    }

    public static void w(String text) {
        try {
            String safe = sanitize(text);
            DiagnosticLogBuffer.recordDefaultSanitized("W", safe, null, false);
            XposedCompat.log(Log.WARN, TAG, "[Warning] pkgName: " + pkgName + " " + safe);
        } catch (Throwable ignored) {}
    }

    public static void w(String text, Throwable t) {
        w(text + (t != null && t.getMessage() != null ? ": " + t.getMessage() : ""));
    }

    public static void l(String text) {
        try {
            XposedCompat.log(Log.INFO, TAG, "pkgName: " + pkgName + " " + sanitize(text));
        } catch (Throwable ignored) {}
    }

    public static void e(Throwable throwable) {
        String safeMsg = throwable != null ? sanitize(throwable.toString()) : null;
        DiagnosticLogBuffer.recordDefaultSanitized("E", safeMsg, throwable, true);
        try {
            StringBuilder log = new StringBuilder();

            log.append("[Error] pkgName: ").append(pkgName).append(" ").append(safeMsg).append("\n");
            ClientManager.Client client = ClientManager.getCurrent();
            log.append("appName = ").append(client != null ? client.getDisplayName() : pkgName).append("\n");
            log.append(getHostVersionBlock());

            log.append("OS Version: ").append(Build.VERSION.RELEASE).append("\n");
            log.append("SDK: ").append(Build.VERSION.SDK_INT).append("\n");
            log.append("Manufacturer: ").append(Build.MANUFACTURER).append("\n");
            log.append("Model: ").append(Build.MODEL).append("\n");

            if (throwable != null) {
                for (StackTraceElement element : throwable.getStackTrace()) {
                    log.append("[TeleVipNext] at ").append(element.toString()).append("\n");
                }
                Throwable cause = throwable.getCause();
                if (cause != null && cause != throwable) {
                    log.append("Caused by: ").append(sanitize(cause.toString())).append("\n");
                }
            }

            XposedCompat.log(Log.ERROR, TAG, log.toString());
        } catch (Throwable g) {}
    }

}
