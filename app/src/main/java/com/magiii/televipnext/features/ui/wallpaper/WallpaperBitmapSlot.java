package com.magiii.televipnext.features.ui.wallpaper;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Thread-safe single-slot async cache with same-polarity fallback and in-flight key deduplication
 * shared by {@link MainWallpaperEngine} and {@link ChatWallpaperEngine}.
 */
final class WallpaperBitmapSlot<T> {

    static final class LookupResult<T> {
        final T value;
        final boolean exactHit;
        final boolean shouldDispatch;

        LookupResult(T value, boolean exactHit, boolean shouldDispatch) {
            this.value = value;
            this.exactHit = exactHit;
            this.shouldDispatch = shouldDispatch;
        }
    }

    private final Object lock = new Object();
    private final Predicate<T> validator;
    private final Consumer<T> disposer;

    private String cachedKey = "";
    private boolean cachedIsDark = false;
    private T cachedValue = null;
    private String inFlightKey = "";

    WallpaperBitmapSlot(Predicate<T> validator, Consumer<T> disposer) {
        this.validator = validator;
        this.disposer = disposer;
    }

    T peekExact(String key) {
        if (key == null) return null;
        synchronized (lock) {
            return (key.equals(cachedKey) && validator.test(cachedValue)) ? cachedValue : null;
        }
    }

    LookupResult<T> lookupOrClaim(String key, boolean isDark, boolean claimAsync) {
        if (key == null) {
            return new LookupResult<>(null, false, false);
        }
        synchronized (lock) {
            boolean valid = validator.test(cachedValue);
            if (key.equals(cachedKey) && valid) {
                return new LookupResult<>(cachedValue, true, false);
            }
            T fallback = (cachedIsDark == isDark && valid) ? cachedValue : null;
            boolean dispatch = claimAsync && !key.equals(inFlightKey);
            if (dispatch) {
                inFlightKey = key;
            }
            return new LookupResult<>(fallback, false, dispatch);
        }
    }

    boolean claimInFlight(String key) {
        if (key == null) return false;
        synchronized (lock) {
            if (!key.equals(inFlightKey)) {
                inFlightKey = key;
                return true;
            }
            return false;
        }
    }

    void putImmediate(String key, boolean isDark, T value) {
        synchronized (lock) {
            cachedKey = key != null ? key : "";
            cachedIsDark = isDark;
            cachedValue = value;
            if (key != null && key.equals(inFlightKey)) {
                inFlightKey = "";
            }
        }
    }

    boolean completeInFlight(String key, boolean isDark, T value) {
        boolean updated;
        synchronized (lock) {
            updated = key != null && key.equals(inFlightKey);
            if (updated) {
                cachedKey = key;
                cachedIsDark = isDark;
                cachedValue = value;
                inFlightKey = "";
            }
        }
        if (!updated && disposer != null && value != null) {
            disposer.accept(value);
        }
        return updated;
    }

    void failInFlight(String key) {
        if (key == null) return;
        synchronized (lock) {
            if (key.equals(inFlightKey)) {
                inFlightKey = "";
            }
        }
    }

    void invalidate() {
        synchronized (lock) {
            cachedKey = "";
            cachedValue = null;
            inFlightKey = "";
        }
    }
}
