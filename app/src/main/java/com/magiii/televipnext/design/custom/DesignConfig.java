package com.magiii.televipnext.design.custom;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.AccentColor;

import java.util.function.Consumer;

/**
 * Single Source of Truth for TeleVip Next's Surface Material, Wallpapers, and Atmosphere
 * configuration, backed by {@link JsonConfigStore}.
 */
public final class DesignConfig {

    public static final String WALLPAPER_MODE_TELEGRAM = "telegram";
    public static final String WALLPAPER_MODE_GRADIENT = "gradient";
    public static final String WALLPAPER_MODE_PATTERN = "pattern";
    public static final String WALLPAPER_MODE_IMAGE = "image";

    public static final String BG_TINT_AUTO = "auto";
    public static final String BG_TINT_NEUTRAL = "neutral";
    public static final String BG_TINT_TINTED = "tinted";

    public static String normalizeWallpaperMode(String mode) {
        if (WALLPAPER_MODE_GRADIENT.equals(mode)) return WALLPAPER_MODE_GRADIENT;
        if (WALLPAPER_MODE_PATTERN.equals(mode)) return WALLPAPER_MODE_PATTERN;
        if (WALLPAPER_MODE_IMAGE.equals(mode)) return WALLPAPER_MODE_IMAGE;
        return WALLPAPER_MODE_TELEGRAM;
    }

    public static String normalizeBackgroundTint(String mode) {
        if (BG_TINT_NEUTRAL.equals(mode)) return BG_TINT_NEUTRAL;
        if (BG_TINT_TINTED.equals(mode)) return BG_TINT_TINTED;
        return BG_TINT_AUTO;
    }

    public static final class State {
        /** Surface Material slug ({@code clean}, {@code clean_2}, {@code frosted_glass}, {@code neo_brutal}, {@code editorial_paper}, {@code cyber_hud}). */
        public String material = SurfaceMaterial.CLEAN.slug;
        /** Accent Color source slug ({@code monet}, {@code atmosphere}, {@code blue}, {@code aurora}, {@code emerald}, {@code amber}, {@code rose}, {@code cyan}). */
        public String accentColor = AccentColor.ATMOSPHERE.slug;
        /** Preferred non-Atmosphere accent color restored when {@code accentColor == "atmosphere"} and Atmosphere is off/inactive. */
        public String fallbackAccentColor = AccentColor.BLUE.slug;
        /** Background accent-tint mode ({@code auto}, {@code neutral}, {@code tinted}). */
        public String backgroundTint = BG_TINT_AUTO;
        /** Atmosphere mode ({@code auto}, {@code pack}, {@code off}). */
        public String atmosphereMode = AtmosphereEngine.MODE_AUTO;
        /** Pinned cultural/holiday pack ID when {@code atmosphereMode == "pack"}. */
        public String atmospherePackId = AtmospherePacks.ID_VIETNAM_NON_LA;
        /** Show the active Atmosphere pack's full-bleed scenic backdrop behind Settings and default chat backgrounds. */
        public boolean atmosphereBackdrop = true;
        /** Particle intensity percentage in {@code [0, 100]}. */
        public int particleIntensity = 80;
        /** Opt-in projection of active Atmosphere pack onto Telegram's top header &amp; drawer. */
        public boolean applyAtmosphereToTelegram = false;
        /** Draw active Atmosphere pack's hat/crown accessory onto Telegram's chat list title. */
        public boolean applyAtmosphereTitleHat = true;
        /** Project active Atmosphere pack's falling particles onto Telegram's chat wallpaper background. */
        public boolean applyAtmosphereChatBg = true;
        /** Project active Atmosphere pack's particles onto Telegram profile screens. */
        public boolean applyAtmosphereProfile = true;
        /** Pure #000000 AMOLED Black surface override for Telegram Night/Dark themes. */
        public boolean amoledBlackTelegram = false;
        /** Master opt-in: project TeleVip's active Surface Material onto Telegram's native UI. */
        public boolean applyThemeToTelegram = false;
        /** Recolor Telegram's accents, buttons, badges, switches, tabs, links &amp; checkmarks. */
        public boolean telegramThemeAccents = true;
        /** Project active Surface Material's tonal canvas, ActionBar, cards &amp; panels onto Telegram. */
        public boolean telegramThemeSurfaces = true;
        /** Harmonize Telegram's outgoing &amp; incoming message bubbles with the active material. */
        public boolean telegramThemeBubbles = true;
        /** Chat wallpaper replacement mode ({@code telegram}, {@code gradient}, {@code pattern}, {@code image}). */
        public String telegramChatWallpaperMode = WALLPAPER_MODE_TELEGRAM;
        /** Monotonic version counter bumped whenever user picks or clears a custom chat wallpaper photo. */
        public long telegramChatWallpaperImageVer = 0L;
        /** Pre-blur radius ({@code 0..25}) applied to chat wallpaper bitmap. */
        public int telegramChatWallpaperBlur = 0;

        public State copy() {
            State c = new State();
            c.material = material;
            c.accentColor = accentColor;
            c.fallbackAccentColor = fallbackAccentColor;
            c.backgroundTint = backgroundTint;
            c.atmosphereMode = atmosphereMode;
            c.atmospherePackId = atmospherePackId;
            c.atmosphereBackdrop = atmosphereBackdrop;
            c.particleIntensity = particleIntensity;
            c.applyAtmosphereToTelegram = applyAtmosphereToTelegram;
            c.applyAtmosphereTitleHat = applyAtmosphereTitleHat;
            c.applyAtmosphereChatBg = applyAtmosphereChatBg;
            c.applyAtmosphereProfile = applyAtmosphereProfile;
            c.amoledBlackTelegram = amoledBlackTelegram;
            c.applyThemeToTelegram = applyThemeToTelegram;
            c.telegramThemeAccents = telegramThemeAccents;
            c.telegramThemeSurfaces = telegramThemeSurfaces;
            c.telegramThemeBubbles = telegramThemeBubbles;
            c.telegramChatWallpaperMode = telegramChatWallpaperMode;
            c.telegramChatWallpaperImageVer = telegramChatWallpaperImageVer;
            c.telegramChatWallpaperBlur = telegramChatWallpaperBlur;
            return c;
        }

        public void normalize() {
            material = SurfaceMaterial.fromSlug(material).slug;
            accentColor = AccentColor.fromSlug(accentColor).slug;
            AccentColor fb = AccentColor.fromSlug(fallbackAccentColor);
            fallbackAccentColor = (fb == AccentColor.ATMOSPHERE ? AccentColor.BLUE : fb).slug;
            backgroundTint = normalizeBackgroundTint(backgroundTint);
            atmosphereMode = AtmosphereEngine.normalizeMode(atmosphereMode);
            if (!AtmospherePacks.isBuiltInId(atmospherePackId) || AtmospherePacks.ID_NONE.equals(atmospherePackId)) {
                atmospherePackId = AtmospherePacks.ID_VIETNAM_NON_LA;
            }
            particleIntensity = Math.max(0, Math.min(100, particleIntensity));
            telegramChatWallpaperMode = normalizeWallpaperMode(telegramChatWallpaperMode);
            if (telegramChatWallpaperImageVer < 0L) telegramChatWallpaperImageVer = 0L;
            telegramChatWallpaperBlur = Math.max(0, Math.min(25, telegramChatWallpaperBlur));
        }

        public SurfaceMaterial resolveMaterial() {
            return SurfaceMaterial.fromSlug(material);
        }

        public AccentColor resolveAccentColor() {
            return AccentColor.fromSlug(accentColor);
        }

        public AccentColor resolveFallbackAccentColor() {
            AccentColor fb = AccentColor.fromSlug(fallbackAccentColor);
            return fb == AccentColor.ATMOSPHERE ? AccentColor.BLUE : fb;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.DesignEngineData, null), State::new)
            .copy(State::copy)
            .normalizer(State::normalize)
            .build();

    private DesignConfig() {}

    public static State getState() {
        return STORE.get();
    }

    public static State getStateCopy() {
        return STORE.getCopy();
    }

    public static State update(Consumer<State> mutator) {
        return STORE.update(mutator);
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static int getVersion() {
        return STORE.getVersion();
    }

    public static void addListener(Runnable listener) {
        STORE.addListener(listener);
    }

    public static void removeListener(Runnable listener) {
        STORE.removeListener(listener);
    }

    public static SurfaceMaterial getCurrentMaterial() {
        return getState().resolveMaterial();
    }

    public static void setMaterial(SurfaceMaterial material) {
        if (material == null) return;
        update(s -> s.material = material.slug);
    }

    public static AccentColor getCurrentAccentColor() {
        return getState().resolveAccentColor();
    }

    public static void setAccentColor(AccentColor color) {
        if (color == null) return;
        update(s -> {
            s.accentColor = color.slug;
            if (color != AccentColor.ATMOSPHERE) {
                s.fallbackAccentColor = color.slug;
            }
        });
    }

    public static boolean isAtmosphereBackdropEnabled() {
        return getState().atmosphereBackdrop;
    }

    public static void setAtmosphereBackdrop(boolean enabled) {
        update(s -> s.atmosphereBackdrop = enabled);
    }

    public static String getBackgroundTint() {
        return getState().backgroundTint;
    }

    public static void setBackgroundTint(String mode) {
        update(s -> s.backgroundTint = normalizeBackgroundTint(mode));
    }

    public static void setAtmosphereMode(String mode, String packId) {
        update(s -> {
            s.atmosphereMode = AtmosphereEngine.normalizeMode(mode);
            if (packId != null && AtmospherePacks.isBuiltInId(packId) && !AtmospherePacks.ID_NONE.equals(packId)) {
                s.atmospherePackId = packId;
            }
        });
    }

    public static void setParticleIntensity(int intensityPercent) {
        update(s -> s.particleIntensity = intensityPercent);
    }

    public static void setApplyAtmosphereToTelegram(boolean enabled) {
        update(s -> s.applyAtmosphereToTelegram = enabled);
    }

    public static void setApplyAtmosphereTitleHat(boolean enabled) {
        update(s -> s.applyAtmosphereTitleHat = enabled);
    }

    public static void setApplyAtmosphereChatBg(boolean enabled) {
        update(s -> s.applyAtmosphereChatBg = enabled);
    }

    public static void setApplyAtmosphereProfile(boolean enabled) {
        update(s -> s.applyAtmosphereProfile = enabled);
    }

    public static void setAmoledBlackTelegram(boolean enabled) {
        update(s -> s.amoledBlackTelegram = enabled);
    }

    public static void setApplyThemeToTelegram(boolean enabled) {
        update(s -> s.applyThemeToTelegram = enabled);
    }

    public static void setTelegramThemeAccents(boolean enabled) {
        update(s -> s.telegramThemeAccents = enabled);
    }

    public static void setTelegramThemeSurfaces(boolean enabled) {
        update(s -> s.telegramThemeSurfaces = enabled);
    }

    public static void setTelegramThemeBubbles(boolean enabled) {
        update(s -> s.telegramThemeBubbles = enabled);
    }

    public static void setTelegramChatWallpaperMode(String mode) {
        update(s -> s.telegramChatWallpaperMode = mode);
    }

    public static void setTelegramChatWallpaperBlur(int blurRadius) {
        update(s -> s.telegramChatWallpaperBlur = blurRadius);
    }

    public static State parseFromJson(String json) {
        return STORE.parseFromJson(json);
    }

    public static String toJson(State state) {
        return STORE.toJson(state);
    }

    public static void setTestStorage(JsonConfigStore.StorageAdapter storage) {
        STORE.setTestStorage(storage);
    }

    public static void resetForTests() {
        STORE.resetForTests();
    }
}
