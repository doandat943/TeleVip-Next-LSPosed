package com.magiii.televipnext.design.custom;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.material.SurfaceMaterial;

import java.util.function.Consumer;

/**
 * Single Source of Truth for TeleVip Next's Surface Material, Wallpapers, and Atmosphere
 * configuration, backed by {@link JsonConfigStore}.
 */
public final class DesignConfig {

    public static final int SCHEMA_VERSION = 2;

    public static final String WALLPAPER_MODE_TELEGRAM = "telegram";
    public static final String WALLPAPER_MODE_GRADIENT = "gradient";
    public static final String WALLPAPER_MODE_PATTERN = "pattern";
    public static final String WALLPAPER_MODE_IMAGE = "image";

    public static final String MAIN_WALLPAPER_OFF = "off";
    public static final String MAIN_WALLPAPER_SAME_AS_CHAT = "same_as_chat";
    public static final String MAIN_WALLPAPER_GRADIENT = WALLPAPER_MODE_GRADIENT;
    public static final String MAIN_WALLPAPER_PATTERN = WALLPAPER_MODE_PATTERN;
    public static final String MAIN_WALLPAPER_IMAGE = WALLPAPER_MODE_IMAGE;

    public static String normalizeWallpaperMode(String mode) {
        if (WALLPAPER_MODE_GRADIENT.equals(mode)) return WALLPAPER_MODE_GRADIENT;
        if (WALLPAPER_MODE_PATTERN.equals(mode)) return WALLPAPER_MODE_PATTERN;
        if (WALLPAPER_MODE_IMAGE.equals(mode)) return WALLPAPER_MODE_IMAGE;
        return WALLPAPER_MODE_TELEGRAM;
    }

    public static String normalizeMainWallpaperMode(String mode) {
        if (MAIN_WALLPAPER_SAME_AS_CHAT.equals(mode)) return MAIN_WALLPAPER_SAME_AS_CHAT;
        if (MAIN_WALLPAPER_GRADIENT.equals(mode)) return MAIN_WALLPAPER_GRADIENT;
        if (MAIN_WALLPAPER_PATTERN.equals(mode)) return MAIN_WALLPAPER_PATTERN;
        if (MAIN_WALLPAPER_IMAGE.equals(mode)) return MAIN_WALLPAPER_IMAGE;
        return MAIN_WALLPAPER_OFF;
    }

    public static boolean isMainWallpaperEnabled() {
        return !MAIN_WALLPAPER_OFF.equals(getState().telegramMainWallpaperMode);
    }

    public static final class State {
        public int schemaVersion = SCHEMA_VERSION;
        /** Surface Material slug ({@code clean}, {@code material_you}, {@code frosted_glass}, {@code neon_aurora}). */
        public String material = SurfaceMaterial.CLEAN.slug;
        /** Atmosphere mode ({@code auto}, {@code pack}, {@code off}). */
        public String atmosphereMode = AtmosphereEngine.MODE_AUTO;
        /** Pinned cultural/holiday pack ID when {@code atmosphereMode == "pack"}. */
        public String atmospherePackId = AtmospherePacks.ID_VIETNAM_NON_LA;
        /** Opt-in: blend active Atmosphere pack colors into UI accents &amp; buttons (off by default). */
        public boolean atmosphereTintUi = false;
        /** Particle intensity percentage in {@code [0, 100]}. */
        public int particleIntensity = 80;
        /** User reduced-motion preference (disables ambient particle animation). */
        public boolean reducedMotion = false;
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
        /** Overlay a subtle Material atmospheric wash on Telegram chat wallpapers. */
        public boolean telegramChatWallpaperTint = false;
        /** Dim Telegram chat wallpapers by {@code 0..75}% behind message bubbles. */
        public int telegramChatWallpaperDim = 0;
        /** Chat wallpaper replacement mode ({@code telegram}, {@code gradient}, {@code pattern}, {@code image}). */
        public String telegramChatWallpaperMode = WALLPAPER_MODE_TELEGRAM;
        /** Monotonic version counter bumped whenever user picks or clears a custom chat wallpaper photo. */
        public long telegramChatWallpaperImageVer = 0L;
        /** Main screen ({@code DialogsActivity}) wallpaper mode ({@code off}, {@code same_as_chat}, {@code gradient}, {@code pattern}, {@code image}). */
        public String telegramMainWallpaperMode = MAIN_WALLPAPER_OFF;
        /** Monotonic version counter bumped whenever user picks or clears a custom main-screen wallpaper photo. */
        public long telegramMainWallpaperImageVer = 0L;
        /** Apply active Material tint overlay to main-screen wallpaper. */
        public boolean telegramMainWallpaperTint = true;
        /** Scrim/dim percentage ({@code 0..85}%) on main-screen wallpaper for chat row readability. */
        public int telegramMainWallpaperDim = 20;
        /** Pre-blur radius ({@code 0..25}) applied to main-screen wallpaper bitmap. */
        public int telegramMainWallpaperBlur = 0;

        public State copy() {
            State c = new State();
            c.schemaVersion = schemaVersion;
            c.material = material;
            c.atmosphereMode = atmosphereMode;
            c.atmospherePackId = atmospherePackId;
            c.atmosphereTintUi = atmosphereTintUi;
            c.particleIntensity = particleIntensity;
            c.reducedMotion = reducedMotion;
            c.applyAtmosphereToTelegram = applyAtmosphereToTelegram;
            c.applyAtmosphereTitleHat = applyAtmosphereTitleHat;
            c.applyAtmosphereChatBg = applyAtmosphereChatBg;
            c.applyAtmosphereProfile = applyAtmosphereProfile;
            c.amoledBlackTelegram = amoledBlackTelegram;
            c.applyThemeToTelegram = applyThemeToTelegram;
            c.telegramThemeAccents = telegramThemeAccents;
            c.telegramThemeSurfaces = telegramThemeSurfaces;
            c.telegramThemeBubbles = telegramThemeBubbles;
            c.telegramChatWallpaperTint = telegramChatWallpaperTint;
            c.telegramChatWallpaperDim = telegramChatWallpaperDim;
            c.telegramChatWallpaperMode = telegramChatWallpaperMode;
            c.telegramChatWallpaperImageVer = telegramChatWallpaperImageVer;
            c.telegramMainWallpaperMode = telegramMainWallpaperMode;
            c.telegramMainWallpaperImageVer = telegramMainWallpaperImageVer;
            c.telegramMainWallpaperTint = telegramMainWallpaperTint;
            c.telegramMainWallpaperDim = telegramMainWallpaperDim;
            c.telegramMainWallpaperBlur = telegramMainWallpaperBlur;
            return c;
        }

        public void normalize() {
            schemaVersion = SCHEMA_VERSION;
            material = SurfaceMaterial.fromSlug(material).slug;
            atmosphereMode = AtmosphereEngine.normalizeMode(atmosphereMode);
            if (!AtmospherePacks.isBuiltInId(atmospherePackId) || AtmospherePacks.ID_NONE.equals(atmospherePackId)) {
                atmospherePackId = AtmospherePacks.ID_VIETNAM_NON_LA;
            }
            particleIntensity = Math.max(0, Math.min(100, particleIntensity));
            telegramChatWallpaperDim = Math.max(0, Math.min(75, telegramChatWallpaperDim));
            telegramChatWallpaperMode = normalizeWallpaperMode(telegramChatWallpaperMode);
            if (telegramChatWallpaperImageVer < 0L) telegramChatWallpaperImageVer = 0L;
            telegramMainWallpaperMode = normalizeMainWallpaperMode(telegramMainWallpaperMode);
            if (telegramMainWallpaperImageVer < 0L) telegramMainWallpaperImageVer = 0L;
            telegramMainWallpaperDim = Math.max(0, Math.min(85, telegramMainWallpaperDim));
            telegramMainWallpaperBlur = Math.max(0, Math.min(25, telegramMainWallpaperBlur));
        }

        public SurfaceMaterial resolveMaterial() {
            return SurfaceMaterial.fromSlug(material);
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

    public static void setAtmosphereMode(String mode, String packId) {
        update(s -> {
            s.atmosphereMode = AtmosphereEngine.normalizeMode(mode);
            if (packId != null && AtmospherePacks.isBuiltInId(packId) && !AtmospherePacks.ID_NONE.equals(packId)) {
                s.atmospherePackId = packId;
            }
        });
    }

    public static void setAtmosphereTintUi(boolean enabled) {
        update(s -> s.atmosphereTintUi = enabled);
    }

    public static void setParticleIntensity(int intensityPercent) {
        update(s -> s.particleIntensity = Math.max(0, Math.min(100, intensityPercent)));
    }

    public static void setReducedMotion(boolean enabled) {
        update(s -> s.reducedMotion = enabled);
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

    public static void setTelegramChatWallpaperTint(boolean enabled) {
        update(s -> s.telegramChatWallpaperTint = enabled);
    }

    public static void setTelegramChatWallpaperDim(int dimPercent) {
        update(s -> s.telegramChatWallpaperDim = Math.max(0, Math.min(75, dimPercent)));
    }

    public static void setTelegramChatWallpaperMode(String mode) {
        String normalized = normalizeWallpaperMode(mode);
        update(s -> s.telegramChatWallpaperMode = normalized);
    }

    public static void bumpTelegramChatWallpaperImageVersion() {
        update(s -> s.telegramChatWallpaperImageVer = System.currentTimeMillis());
    }

    public static void setTelegramMainWallpaperMode(String mode) {
        String normalized = normalizeMainWallpaperMode(mode);
        update(s -> s.telegramMainWallpaperMode = normalized);
    }

    public static void bumpTelegramMainWallpaperImageVersion() {
        update(s -> s.telegramMainWallpaperImageVer = System.currentTimeMillis());
    }

    public static void setTelegramMainWallpaperTint(boolean enabled) {
        update(s -> s.telegramMainWallpaperTint = enabled);
    }

    public static void setTelegramMainWallpaperDim(int dimPercent) {
        update(s -> s.telegramMainWallpaperDim = Math.max(0, Math.min(85, dimPercent)));
    }

    public static void setTelegramMainWallpaperBlur(int blurRadius) {
        update(s -> s.telegramMainWallpaperBlur = Math.max(0, Math.min(25, blurRadius)));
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
