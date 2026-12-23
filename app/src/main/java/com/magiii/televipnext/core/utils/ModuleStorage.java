package com.magiii.televipnext.core.utils;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

import com.magiii.televipnext.core.logging.Logger;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared background storage lanes and module data directory inside the host app sandbox.
 */
public final class ModuleStorage {

    private ModuleStorage() {}

    private static final class Holder {
        static final Handler STORAGE = new Handler(makeLooper("Storage"));
    }

    private static final class IoPoolHolder {
        static final ThreadPoolExecutor IO =
                newTimeoutDaemonPool(4, 45L, "TeleVipNext-IO-", Process.THREAD_PRIORITY_BACKGROUND);
    }

    private static final class HeavyIoHolder {
        static final ThreadPoolExecutor HEAVY_IO =
                newTimeoutDaemonPool(1, 60L, "TeleVipNext-HeavyIO-", Process.THREAD_PRIORITY_BACKGROUND);
    }

    public static Handler getStorage() {
        return Holder.STORAGE;
    }

    public static ExecutorService ioPool() {
        return IoPoolHolder.IO;
    }

    public static ExecutorService heavyIo() {
        return HeavyIoHolder.HEAVY_IO;
    }

    public static ThreadPoolExecutor newTimeoutDaemonPool(int threads, long keepAliveSec, String namePrefix) {
        return newTimeoutDaemonPool(threads, keepAliveSec, namePrefix, Process.THREAD_PRIORITY_BACKGROUND);
    }

    private static ThreadPoolExecutor newTimeoutDaemonPool(
            int threads, long keepAliveSec, String namePrefix, int androidPriority) {
        int safeThreads = Math.max(1, threads);
        long safeKeepAlive = Math.max(1L, keepAliveSec);
        String prefix = (namePrefix != null && !namePrefix.isEmpty()) ? namePrefix : "TeleVipNext-Pool-";
        AtomicInteger seq = new AtomicInteger(1);
        ThreadFactory factory = r -> {
            Thread t = new Thread(() -> {
                try {
                    Process.setThreadPriority(androidPriority);
                } catch (Throwable ignored) {}
                r.run();
            }, prefix + seq.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        ThreadPoolExecutor exec = new ThreadPoolExecutor(
                safeThreads,
                safeThreads,
                safeKeepAlive,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                factory);
        exec.allowCoreThreadTimeOut(true);
        return exec;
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
