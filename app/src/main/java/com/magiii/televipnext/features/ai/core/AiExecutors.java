package com.magiii.televipnext.features.ai.core;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared bounded daemon executors for TeleVip AI and Translator background work.
 *
 * <p>Core threads time out after 60s of inactivity so idle overhead inside Telegram is zero while
 * burst traffic remains strictly bounded against thread-explosion OOMs.</p>
 */
public final class AiExecutors {

    private static final ExecutorService IO_POOL = createBoundedPool("tv-ai-io", 8, 60L);
    private static final ExecutorService STREAM_POOL = createBoundedPool("tv-ai-stream", 12, 60L);

    private AiExecutors() {}

    /** Bounded worker pool for SQLite history collection, media preprocessing, STT, and settings I/O. */
    public static ExecutorService io() {
        return IO_POOL;
    }

    /** Bounded worker pool for concurrent LLM HTTP/SSE streams and tool-loop rounds. */
    public static ExecutorService stream() {
        return STREAM_POOL;
    }

    private static ExecutorService createBoundedPool(String prefix, int maxThreads, long keepAliveSec) {
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, prefix + "-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                maxThreads,
                maxThreads,
                keepAliveSec,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                tf);
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }
}
