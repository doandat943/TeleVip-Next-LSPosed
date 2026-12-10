package com.magiii.televipnext.features.ai.core;

import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;

/**
 * Cancellable handle returned by async/streaming {@link AiHttpClient} requests.
 */
public final class AiCallHandle {

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile Call activeCall;

    public void attachCall(Call call) {
        this.activeCall = call;
        if (cancelled.get() && call != null) {
            try {
                call.cancel();
            } catch (Throwable ignored) {}
        }
    }

    public void cancel() {
        cancelled.set(true);
        Call c = activeCall;
        if (c != null) {
            try {
                c.cancel();
            } catch (Throwable ignored) {}
        }
    }

    public boolean isCancelled() {
        return cancelled.get();
    }
}
