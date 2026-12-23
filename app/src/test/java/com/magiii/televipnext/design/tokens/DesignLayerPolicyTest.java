package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperRenderer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DesignLayerPolicyTest {

    @Before
    public void setUp() {
        DesignConfig.setTestStorage(new JsonConfigStore.InMemoryStorage());
    }

    @After
    public void tearDown() {
        DesignConfig.resetForTests();
    }

    @Test
    public void defaultsUseAtmosphereAccentBlueFallbackAndBackdropEnabled() {
        DesignConfig.State def = new DesignConfig.State();
        assertEquals(AccentColor.ATMOSPHERE.slug, def.accentColor);
        assertEquals(AccentColor.BLUE.slug, def.fallbackAccentColor);
        assertTrue(def.atmosphereBackdrop);
        assertEquals(AccentColor.ATMOSPHERE, def.resolveAccentColor());
        assertEquals(AccentColor.BLUE, def.resolveFallbackAccentColor());

        // normalize() must reject "atmosphere" as fallbackAccentColor
        def.fallbackAccentColor = AccentColor.ATMOSPHERE.slug;
        def.normalize();
        assertEquals(AccentColor.BLUE.slug, def.fallbackAccentColor);
    }

    @Test
    public void atmosphereAccentRestoresRememberedFallbackColorWhenAtmosphereIsOff() {
        DesignConfig.setAccentColor(AccentColor.ROSE);
        assertEquals(AccentColor.ROSE.slug, DesignConfig.getState().fallbackAccentColor);

        DesignConfig.setAccentColor(AccentColor.ATMOSPHERE);
        assertEquals(AccentColor.ATMOSPHERE.slug, DesignConfig.getState().accentColor);
        assertEquals(AccentColor.ROSE.slug, DesignConfig.getState().fallbackAccentColor);

        DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_OFF, AtmospherePacks.ID_NONE);
        DesignConfig.State offState = DesignConfig.getState();

        for (boolean light : new boolean[]{true, false}) {
            ColorTokens resolved = PaletteEngine.resolve(null, light, offState, SurfaceMaterial.CLEAN);
            int expectedSeed = light ? AccentColor.ROSE.accentLight : AccentColor.ROSE.accentDark;
            assertEquals("Expected remembered ROSE fallback seed (light=" + light + ")",
                    expectedSeed, resolved.accentSeed);
        }
    }

    @Test
    public void settingsAndTelegramBackdropPolicyEnforcesAmoledAndCustomWallpaperGuards() {
        AtmospherePack christmas = AtmospherePacks.byId(AtmospherePacks.ID_CHRISTMAS);
        DesignConfig.State cfg = new DesignConfig.State();
        cfg.atmosphereMode = AtmosphereEngine.MODE_PACK;
        cfg.atmospherePackId = AtmospherePacks.ID_CHRISTMAS;
        cfg.atmosphereBackdrop = true;
        cfg.applyAtmosphereToTelegram = true;
        cfg.applyAtmosphereChatBg = true;
        cfg.amoledBlackTelegram = false;
        cfg.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;

        assertTrue(DesignLayerPolicy.shouldShowSettingsBackdrop(cfg, christmas));
        assertFalse(DesignLayerPolicy.shouldShowSettingsBackdrop(cfg, AtmospherePacks.NONE));
        assertTrue(DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, false, false));
        assertTrue(DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, true, false));
        assertEquals(1.0f, DesignLayerPolicy.resolveTelegramChatBackdropAlpha(false), 0.0001f);
        assertEquals(1.0f, DesignLayerPolicy.resolveTelegramChatBackdropAlpha(true), 0.0001f);

        // AMOLED Black suppresses scenic backdrop in Dark mode only
        cfg.amoledBlackTelegram = true;
        assertFalse(DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, true, false));
        assertTrue(DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, false, false));

        // Custom wallpaper modes suppress scenic backdrop in both Light and Dark
        cfg.amoledBlackTelegram = false;
        for (String mode : new String[]{
                DesignConfig.WALLPAPER_MODE_GRADIENT,
                DesignConfig.WALLPAPER_MODE_PATTERN,
                DesignConfig.WALLPAPER_MODE_IMAGE
        }) {
            cfg.telegramChatWallpaperMode = mode;
            assertFalse("Expected backdrop suppressed for mode=" + mode,
                    DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, false, false));
            assertFalse("Expected backdrop suppressed for mode=" + mode,
                    DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, true, false));
        }

        // Per-chat override suppresses scenic backdrop even when global mode is Telegram
        cfg.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
        assertFalse(DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, false, true));

        // Explicit atmosphereBackdrop toggle suppresses both Settings and Telegram backdrops
        cfg.atmosphereBackdrop = false;
        assertFalse(DesignLayerPolicy.shouldShowSettingsBackdrop(cfg, christmas));
        assertFalse(DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, christmas, false, false));
    }

    @Test
    public void resolveForBackdropAppliesPerMaterialAlphaWcagAndOpaqueUnifiedSurfaces() {
        for (AtmospherePack pack : AtmospherePacks.allBuiltIn()) {
            DesignConfig.State cfg = new DesignConfig.State();
            cfg.atmosphereMode = AtmosphereEngine.MODE_PACK;
            cfg.atmospherePackId = pack.id;
            cfg.accentColor = AccentColor.ATMOSPHERE.slug;

            for (boolean light : new boolean[]{true, false}) {
                ColorTokens glass = PaletteEngine.resolve(
                        null, light, cfg, SurfaceMaterial.FROSTED_GLASS, null, pack);
                ColorTokens brutal = PaletteEngine.resolve(
                        null, light, cfg, SurfaceMaterial.NEO_BRUTAL, null, pack);
                ColorTokens paper = PaletteEngine.resolve(
                        null, light, cfg, SurfaceMaterial.EDITORIAL_PAPER, null, pack);
                assertTrue("Glass must be more translucent than Neo-Brutal over backdrop",
                        ContrastGuard.alpha(glass.cardFillTop) < ContrastGuard.alpha(brutal.cardFillTop));
                assertTrue("Glass must be more translucent than Editorial Paper over backdrop",
                        ContrastGuard.alpha(glass.cardFillTop) < ContrastGuard.alpha(paper.cardFillTop));

                int wash = light ? pack.backdropWashLight : pack.backdropWashDark;
                for (SurfaceMaterial mat : SurfaceMaterial.values()) {
                    MaterialSpec spec = MaterialSpec.of(mat);
                    ColorTokens tok = PaletteEngine.resolve(null, light, cfg, mat, null, pack);
                    String ctx = mat + " pack=" + pack.id + " light=" + light;

                    assertTrue(ctx + " backdropActive", tok.backdropActive);
                    assertEquals(ctx + " cardFillTop alpha",
                            light ? spec.backdropCardAlphaLight : spec.backdropCardAlphaDark,
                            ContrastGuard.alpha(tok.cardFillTop));
                    assertEquals(ctx + " pillFillTop alpha",
                            light ? spec.backdropPillAlphaLight : spec.backdropPillAlphaDark,
                            ContrastGuard.alpha(tok.pillFillTop));

                    // Unified Telegram surface tokens must always be opaque
                    assertEquals(ctx + " surfacePrimary opaque", 0xFF, ContrastGuard.alpha(tok.surfacePrimary));
                    assertEquals(ctx + " surfaceSecondary opaque", 0xFF, ContrastGuard.alpha(tok.surfaceSecondary));
                    assertEquals(ctx + " surfaceElevated opaque", 0xFF, ContrastGuard.alpha(tok.surfaceElevated));
                    assertEquals(ctx + " surfaceDivider opaque", 0xFF, ContrastGuard.alpha(tok.surfaceDivider));

                    int backdropRef = wash != 0 ? ContrastGuard.compositeOver(wash, tok.baseBg) : tok.baseBg;
                    int effectiveCard = ContrastGuard.compositeOver(tok.cardFillTop, backdropRef);
                    assertTrue(ctx + " textPrimary WCAG",
                            ContrastGuard.contrastRatio(tok.textPrimary, effectiveCard) >= ContrastGuard.MIN_TEXT_CONTRAST);
                    assertTrue(ctx + " textSecondary WCAG",
                            ContrastGuard.contrastRatio(tok.textSecondary, effectiveCard) >= ContrastGuard.MIN_TEXT_CONTRAST);
                    assertTrue(ctx + " accentText WCAG",
                            ContrastGuard.contrastRatio(tok.accentText, effectiveCard) >= ContrastGuard.MIN_TEXT_CONTRAST);
                }
            }
        }
    }

    @Test
    public void atmosphereBackdropMetricsScaleProportionallyAndClampFallbacks() {
        float[] metrics = WallpaperRenderer.computeAtmosphereBackdropMetrics(1080, 2400, 2.625f);
        assertEquals(540f, metrics[0], 0.001f);
        assertEquals(1200f, metrics[1], 0.001f);
        assertEquals(1.3125f, metrics[2], 0.001f);

        float[] tall = WallpaperRenderer.computeAtmosphereBackdropMetrics(1080, 2640, 2.625f);
        assertEquals(540f, tall[0], 0.001f);
        assertEquals(1320f, tall[1], 0.001f);
        assertEquals(1.3125f, tall[2], 0.001f);

        float[] fallback = WallpaperRenderer.computeAtmosphereBackdropMetrics(0, 0, 0f);
        assertEquals(540f, fallback[0], 0.001f);
        assertTrue(fallback[1] >= 720f && fallback[1] <= 1280f);
        assertTrue(fallback[2] > 0f);
    }
}
