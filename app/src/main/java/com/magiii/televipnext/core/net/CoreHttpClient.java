package com.magiii.televipnext.core.net;

import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.OkHttpClient;

/**
 * Shared module-wide OkHttp base client so AI, Translator, and Updater reuse a single
 * {@link ConnectionPool} and daemon {@link Dispatcher} instead of spawning three separate stacks.
 */
public final class CoreHttpClient {

    private static final class Holder {
        private static final AtomicInteger THREAD_SEQ = new AtomicInteger(1);
        private static final ThreadFactory DAEMON_FACTORY = r -> {
            Thread t = new Thread(r, "TeleVipNext-HTTP-" + THREAD_SEQ.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        static final OkHttpClient BASE = new OkHttpClient.Builder()
                .dispatcher(new Dispatcher(new ThreadPoolExecutor(
                        0,
                        Integer.MAX_VALUE,
                        60L,
                        TimeUnit.SECONDS,
                        new SynchronousQueue<>(),
                        DAEMON_FACTORY)))
                .connectionPool(new ConnectionPool(5, 5, TimeUnit.MINUTES))
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
    }

    private CoreHttpClient() {}

    public static OkHttpClient base() {
        return Holder.BASE;
    }

    public static OkHttpClient.Builder newBuilder() {
        return Holder.BASE.newBuilder();
    }
}
