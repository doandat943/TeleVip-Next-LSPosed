package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.custom.DesignConfig;

import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Axis 3 — Cultural &amp; Holiday Atmosphere Engine.
 * <p>
 * Resolves the active {@link AtmospherePack} from user preferences, active {@link CustomThemeSpec},
 * or automatic Gregorian + Vietnamese Lunar seasonal windows, and respects system/app reduced motion.
 */
public final class AtmosphereEngine {

    public static final String MODE_AUTO = "auto";
    public static final String MODE_PACK = "pack";
    public static final String MODE_OFF = "off";

    private static final long SYSTEM_MOTION_TTL_MS = 5000L;
    private static final long PACK_CACHE_TTL_MS = 5000L;
    private static volatile boolean cachedSystemReducedMotion;
    private static volatile long cachedSystemReducedMotionAtMs = Long.MIN_VALUE;
    private static final AtomicBoolean MOTION_REFRESH_RUNNING = new AtomicBoolean(false);
    private static final ExecutorService MOTION_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-MotionScale");
        t.setDaemon(true);
        return t;
    });

    private static final class CachedPack {
        final int configVersion;
        final long epochDay;
        final long checkedAtMs;
        final AtmospherePack pack;

        CachedPack(int configVersion, long epochDay, long checkedAtMs, AtmospherePack pack) {
            this.configVersion = configVersion;
            this.epochDay = epochDay;
            this.checkedAtMs = checkedAtMs;
            this.pack = pack;
        }
    }

    private static volatile CachedPack cachedActivePack;

    private AtmosphereEngine() {}

    public static String normalizeMode(String mode) {
        if (MODE_PACK.equalsIgnoreCase(mode)) return MODE_PACK;
        if (MODE_OFF.equalsIgnoreCase(mode)) return MODE_OFF;
        return MODE_AUTO;
    }

    /** Resolves the active {@link AtmospherePack} for today's local date and current {@link DesignConfig}. */
    public static AtmospherePack resolveActivePack() {
        int cfgVersion = DesignConfig.getVersion();
        long nowMs = safeUptimeMillis();
        CachedPack cached = cachedActivePack;
        if (cached != null
                && cached.configVersion == cfgVersion
                && nowMs >= cached.checkedAtMs
                && (nowMs - cached.checkedAtMs) < PACK_CACHE_TTL_MS) {
            return cached.pack;
        }
        Calendar cal = Calendar.getInstance();
        int year = cal.get(Calendar.YEAR);
        int month = cal.get(Calendar.MONTH) + 1;
        int day = cal.get(Calendar.DAY_OF_MONTH);
        long dayKey = year * 10000L + month * 100L + day;
        if (cached != null && cached.configVersion == cfgVersion && cached.epochDay == dayKey) {
            cachedActivePack = new CachedPack(cfgVersion, dayKey, nowMs, cached.pack);
            return cached.pack;
        }
        AtmospherePack resolved = resolveActivePack(DesignConfig.getState(), year, month, day);
        cachedActivePack = new CachedPack(cfgVersion, dayKey, nowMs, resolved);
        return resolved;
    }

    /** Pure deterministic pack resolver suitable for host-JVM unit testing. */
    public static AtmospherePack resolveActivePack(DesignConfig.State cfg, int year, int month, int day) {
        if (cfg == null) return AtmospherePacks.NONE;

        String mode = normalizeMode(cfg.atmosphereMode);
        if (MODE_OFF.equals(mode)) {
            return AtmospherePacks.NONE;
        }
        if (MODE_PACK.equals(mode)) {
            return AtmospherePacks.byId(cfg.atmospherePackId);
        }
        return resolveSeasonalPack(year, month, day);
    }

    /** Resolves the highest-priority seasonal pack active on Gregorian {@code (year, month, day)}. */
    public static AtmospherePack resolveSeasonalPack(int year, int month, int day) {
        for (AtmospherePack pack : AtmospherePacks.seasonalPriorityOrder()) {
            if (pack.isInSeason(year, month, day)) {
                return pack;
            }
        }
        return AtmospherePacks.NONE;
    }

    public static float resolveEffectiveParticleDensity(DesignConfig.State cfg, AtmospherePack pack) {
        if (cfg == null || pack == null || !pack.hasParticles()) return 0f;
        float scale = Math.max(0f, Math.min(1f, cfg.particleIntensity / 100f));
        return pack.particleDensity * scale;
    }

    public static boolean isReducedMotion(Context ctx) {
        DesignConfig.State st = DesignConfig.getState();
        if (st != null && st.reducedMotion) return true;
        if (ctx == null) return false;
        long now = safeUptimeMillis();
        long last = cachedSystemReducedMotionAtMs;
        if (last != Long.MIN_VALUE && now >= last && (now - last) < SYSTEM_MOTION_TTL_MS) {
            return cachedSystemReducedMotion;
        }
        if (MainThread.isMainThread()) {
            scheduleMotionScaleRefresh(ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx);
            return cachedSystemReducedMotion;
        }
        return refreshMotionScaleSync(ctx, now);
    }

    private static void scheduleMotionScaleRefresh(final Context appCtx) {
        if (appCtx == null || !MOTION_REFRESH_RUNNING.compareAndSet(false, true)) return;
        MOTION_EXECUTOR.execute(() -> {
            try {
                refreshMotionScaleSync(appCtx, safeUptimeMillis());
            } finally {
                MOTION_REFRESH_RUNNING.set(false);
            }
        });
    }

    private static boolean refreshMotionScaleSync(Context ctx, long nowMs) {
        boolean reduced = false;
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            reduced = scale <= 0.01f;
        } catch (Throwable ignored) {
        }
        cachedSystemReducedMotion = reduced;
        cachedSystemReducedMotionAtMs = nowMs;
        return reduced;
    }

    private static long safeUptimeMillis() {
        try {
            return SystemClock.uptimeMillis();
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
