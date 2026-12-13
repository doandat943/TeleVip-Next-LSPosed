package com.magiii.televipnext.design.custom;

import android.graphics.Bitmap;

import com.magiii.televipnext.core.utils.MainThread;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Shared bounded LRU cache + single background worker for decoding custom WebP Base64 badges and
 * header banners without stalling the UI thread or double-decoding across views.
 * <p>
 * Bitmaps held here are intentionally NOT recycled explicitly while cached so concurrent
 * {@code Canvas.drawBitmap} passes on hardware layers never observe a recycled bitmap.
 */
public final class CustomMediaCache {

    private static final int MAX_ENTRIES = 12;

    private static final Map<String, Bitmap> LRU = new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-CustomMedia");
        t.setDaemon(true);
        return t;
    });

    private CustomMediaCache() {}

    public static Bitmap getCached(String base64) {
        if (base64 == null || base64.isEmpty()) return null;
        synchronized (LRU) {
            Bitmap bmp = LRU.get(base64);
            if (bmp != null && !bmp.isRecycled()) {
                return bmp;
            }
            if (bmp != null) {
                LRU.remove(base64);
            }
            return null;
        }
    }

    public static Bitmap decodeSyncCached(String base64) {
        if (base64 == null || base64.isEmpty()) return null;
        Bitmap cached = getCached(base64);
        if (cached != null) return cached;
        Bitmap decoded = CustomThemeCodec.decodeBase64Bitmap(base64);
        if (decoded != null && !decoded.isRecycled()) {
            putCached(base64, decoded);
            return decoded;
        }
        return null;
    }

    public static void decodeAsync(String base64, Consumer<Bitmap> onMainThread) {
        if (base64 == null || base64.isEmpty() || onMainThread == null) return;
        Bitmap cached = getCached(base64);
        if (cached != null) {
            onMainThread.accept(cached);
            return;
        }
        EXECUTOR.execute(() -> {
            Bitmap decoded = decodeSyncCached(base64);
            if (decoded == null || decoded.isRecycled()) return;
            MainThread.post(() -> {
                if (!decoded.isRecycled()) {
                    onMainThread.accept(decoded);
                }
            });
        });
    }

    private static void putCached(String base64, Bitmap bmp) {
        synchronized (LRU) {
            LRU.put(base64, bmp);
        }
    }
}
