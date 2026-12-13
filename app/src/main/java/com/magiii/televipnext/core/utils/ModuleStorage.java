package com.magiii.televipnext.core.utils;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

import com.magiii.televipnext.core.logging.Logger;

import java.io.File;

/**
 * Shared background storage thread and module data directory inside the host app sandbox.
 */
public final class ModuleStorage {

    private ModuleStorage() {}

    private static final class Holder {
        static final Handler STORAGE = new Handler(makeLooper("Storage"));
    }

    public static Handler getStorage() {
        return Holder.STORAGE;
    }

    public static File getStorageFile() {
        File dir = new File(
                HostApplicationContext.getApplicationContext()
                        .getFilesDir().getParentFile(),
                "TeleVipNext"
        );
        if (!dir.exists() && !dir.mkdir()) {
            Logger.w("Cannot create " + dir.getAbsolutePath());
        }
        return dir;
    }

    public static Looper makeLooper(String str) {
        HandlerThread handlerThread = new HandlerThread("TeleVipNext - " + str, Process.THREAD_PRIORITY_BACKGROUND);
        handlerThread.start();
        return handlerThread.getLooper();
    }
}
