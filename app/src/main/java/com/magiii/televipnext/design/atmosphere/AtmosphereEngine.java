package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteSource;

import java.util.Calendar;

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
    private static volatile boolean cachedSystemReducedMotion;
    private static volatile long cachedSystemReducedMotionAtMs = Long.MIN_VALUE;

    private AtmosphereEngine() {}

    public static String normalizeMode(String mode) {
        if (MODE_PACK.equalsIgnoreCase(mode)) return MODE_PACK;
        if (MODE_OFF.equalsIgnoreCase(mode)) return MODE_OFF;
        return MODE_AUTO;
    }

    /** Resolves the active {@link AtmospherePack} for today's local date and current {@link DesignConfig}. */
    public static AtmospherePack resolveActivePack() {
        Calendar cal = Calendar.getInstance();
        return resolveActivePack(
                DesignConfig.getState(),
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH));
    }

    /** Pure deterministic pack resolver suitable for host-JVM unit testing. */
    public static AtmospherePack resolveActivePack(DesignConfig.State cfg, int year, int month, int day) {
        if (cfg == null) return AtmospherePacks.NONE;

        // If user activated a Custom Theme with custom particles/banner/atmosphere overlay, honor it first
        if (PaletteSource.CUSTOM.id.equals(cfg.paletteSource)) {
            CustomThemeSpec custom = cfg.getActiveCustomTheme();
            if (custom != null && hasCustomAtmosphere(custom)) {
                return buildPackFromCustomTheme(custom);
            }
        }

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
        boolean reduced = false;
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
            reduced = scale <= 0.01f;
        } catch (Throwable ignored) {
        }
        cachedSystemReducedMotion = reduced;
        cachedSystemReducedMotionAtMs = now;
        return reduced;
    }

    private static long safeUptimeMillis() {
        try {
            return SystemClock.uptimeMillis();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static boolean hasCustomAtmosphere(CustomThemeSpec custom) {
        return custom.resolveParticleShape() != ParticleShape.NONE
                || custom.hasHeaderBanner()
                || custom.hasBadgeImage()
                || !AtmospherePacks.ID_NONE.equals(custom.baseAtmosphereId);
    }

    private static AtmospherePack buildPackFromCustomTheme(CustomThemeSpec custom) {
        AtmospherePack base = AtmospherePacks.byId(custom.baseAtmosphereId);
        int accL = ContrastGuard.parseHexColor(custom.accentLight, base.accentLight);
        int accD = ContrastGuard.parseHexColor(custom.accentDark, base.accentDark);
        int secL = ContrastGuard.parseHexColor(custom.secondaryLight, base.secondaryLight);
        int secD = ContrastGuard.parseHexColor(custom.secondaryDark, base.secondaryDark);
        int pColL = ContrastGuard.parseHexColor(custom.particleColorLight, accL);
        int pColD = ContrastGuard.parseHexColor(custom.particleColorDark, accD);

        ParticleShape shape = custom.resolveParticleShape() != ParticleShape.NONE
                ? custom.resolveParticleShape()
                : base.particleShape;
        float density = custom.resolveParticleShape() != ParticleShape.NONE
                ? custom.particleDensity
                : base.particleDensity;
        AtmospherePack.HeaderMotif motif = custom.hasHeaderBanner()
                ? AtmospherePack.HeaderMotif.CUSTOM_BANNER
                : base.headerMotif;

        return AtmospherePack.builder("custom:" + custom.id)
                .customTitle(custom.name)
                .keys(base.titleKey, base.subtitleKey, base.greetingKey)
                .accents(accL, accD, secL, secD)
                .backdropWash(ContrastGuard.withAlpha(accL, 20), ContrastGuard.withAlpha(accD, 28))
                .particles(
                        shape,
                        density,
                        new int[]{pColL, ContrastGuard.blend(pColL, secL, 0.5f), accL},
                        new int[]{pColD, ContrastGuard.blend(pColD, secD, 0.5f), accD})
                .artwork(base.emblemHatStyle, motif)
                .customMedia(custom.badgeImageWebpBase64, custom.headerBannerWebpBase64)
                .build();
    }
}
