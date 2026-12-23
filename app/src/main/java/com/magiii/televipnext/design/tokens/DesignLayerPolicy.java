package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;

/**
 * Pure-Java Single Source of Truth for Design System layering precedence across Settings,
 * Telegram Chat, and Design Studio previews.
 */
public final class DesignLayerPolicy {

    private DesignLayerPolicy() {}

    /**
     * Returns {@code true} when TeleVip Next Settings / WelcomeGate should render the active
     * Atmosphere pack's full-bleed scenic backdrop behind cards.
     */
    public static boolean shouldShowSettingsBackdrop(DesignConfig.State cfg, AtmospherePack activePack) {
        return cfg != null
                && cfg.atmosphereBackdrop
                && activePack != null
                && activePack.hasBackdrop();
    }

    /**
     * Returns {@code true} when Telegram's {@code ChatActivity} (and Tab 2 preview) should render
     * the active Atmosphere pack's scenic backdrop behind messages.
     * <p>
     * Automatically suppressed for AMOLED Pure Black (Dark mode) and any custom or per-chat
     * wallpaper so backgrounds never stack or wash out personal photos.
     */
    public static boolean shouldShowTelegramChatBackdrop(
            DesignConfig.State cfg,
            AtmospherePack activePack,
            boolean isDark,
            boolean hasPerChatWallpaperOverride) {
        if (cfg == null
                || !cfg.applyAtmosphereToTelegram
                || !cfg.applyAtmosphereChatBg
                || !cfg.atmosphereBackdrop
                || activePack == null
                || !activePack.hasBackdrop()) {
            return false;
        }
        if (isDark && cfg.amoledBlackTelegram) {
            return false;
        }
        if (hasPerChatWallpaperOverride) {
            return false;
        }
        return DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(
                DesignConfig.normalizeWallpaperMode(cfg.telegramChatWallpaperMode));
    }

    /** Full opacity ({@code 1.0f}) so Atmosphere cleanly replaces Telegram's default doodle wallpaper without blending. */
    public static float resolveTelegramChatBackdropAlpha(boolean isDark) {
        return 1.0f;
    }

    /** Returns {@code true} when UI accents actively follow the current Atmosphere pack palette. */
    public static boolean shouldTintUiWithAtmosphere(DesignConfig.State cfg, AtmospherePack activePack) {
        return cfg != null
                && cfg.resolveAccentColor() == AccentColor.ATMOSPHERE
                && activePack != null
                && activePack.isActive();
    }

    /** Returns the user's preferred non-Atmosphere fallback accent color (never {@link AccentColor#ATMOSPHERE}). */
    public static AccentColor resolveEffectiveFallbackAccent(DesignConfig.State cfg) {
        return cfg != null ? cfg.resolveFallbackAccentColor() : AccentColor.BLUE;
    }
}
