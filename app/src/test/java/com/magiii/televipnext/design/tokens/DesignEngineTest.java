package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.ParticleShape;
import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialRenderer;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DesignEngineTest {

    @Before
    public void setUp() {
        DesignConfig.setTestStorage(new JsonConfigStore.InMemoryStorage());
    }

    @After
    public void tearDown() {
        DesignConfig.resetForTests();
    }

    @Test
    public void contrastGuardEnforcesWcagMinimumAcrossWildInputs() {
        // Yellow on white fails WCAG -> ContrastGuard must darken it to >= 4.5
        int fixedOnLight = ContrastGuard.ensureContrast(0xFFFFFF00, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
        assertTrue(ContrastGuard.contrastRatio(fixedOnLight, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);

        // Dark navy on near-black fails WCAG -> ContrastGuard must lighten it to >= 4.5
        int fixedOnDark = ContrastGuard.ensureContrast(0xFF111827, 0xFF0A0F1A, ContrastGuard.MIN_TEXT_CONTRAST);
        assertTrue(ContrastGuard.contrastRatio(fixedOnDark, 0xFF0A0F1A) >= ContrastGuard.MIN_TEXT_CONTRAST);

        assertEquals(0xFF123456, ContrastGuard.parseHexColor("#123456", 0));
        assertEquals("#123456", ContrastGuard.toRgbHex(0xFF123456));

        // Saturated brand blue prefers crisp white foreground; bright yellow gets dark ink
        assertEquals(0xFFFFFFFF, ContrastGuard.bestOnColor(0xFF007AFF));
        assertEquals(0xFFFFFFFF, ContrastGuard.bestOnColor(0xFF2563EB));
        assertEquals(0xFF0F172A, ContrastGuard.bestOnColor(0xFFFACC15));
    }

    @Test
    public void allFourMaterialsAndBothModesPassTextContrastThresholds() {
        for (SurfaceMaterial material : SurfaceMaterial.values()) {
            for (boolean light : new boolean[]{true, false}) {
                ColorTokens tokens = PaletteEngine.synthesizeTokens(
                        material,
                        PaletteSource.TELEGRAM,
                        MaterialSpec.of(material, 1.0f),
                        AtmospherePacks.VIETNAM_NON_LA,
                        light,
                        0xFFC81E2B,
                        0xFFD97706,
                        light ? 0xFFFDF5F3 : 0xFF170D10);

                int effectiveCard = ContrastGuard.compositeOver(tokens.cardFillTop, tokens.baseBg);
                assertTrue(material + " light=" + light + " primary text contrast",
                        ContrastGuard.contrastRatio(tokens.textPrimary, effectiveCard) >= 4.5);
                assertTrue(material + " light=" + light + " secondary text contrast",
                        ContrastGuard.contrastRatio(tokens.textSecondary, effectiveCard) >= 4.5);
                assertTrue(material + " light=" + light + " accent text contrast",
                        ContrastGuard.contrastRatio(tokens.accentText, effectiveCard) >= 4.5);
                assertTrue(material + " light=" + light + " button onAccent contrast",
                        ContrastGuard.contrastRatio(tokens.onAccentText, tokens.accentBlue) >= 3.0);
            }
        }
    }

    @Test
    public void seasonalAtmosphereEngineSchedulesAllEightBuiltInPacksCleanly() {
        assertEquals(8, AtmospherePacks.allBuiltIn().size());

        // Auto seasonal Gregorian + Lunar windows
        assertEquals(AtmospherePacks.ID_NEW_YEAR_FIREWORKS,
                AtmosphereEngine.resolveSeasonalPack(2026, 1, 1).id);
        assertEquals(AtmospherePacks.ID_CHRISTMAS,
                AtmosphereEngine.resolveSeasonalPack(2026, 1, 4).id);
        assertEquals(AtmospherePacks.ID_CHRISTMAS,
                AtmosphereEngine.resolveSeasonalPack(2026, 12, 24).id);
        assertEquals(AtmospherePacks.ID_TET,
                AtmosphereEngine.resolveSeasonalPack(2026, 2, 17).id);
        assertEquals(AtmospherePacks.ID_JAPAN_SAKURA,
                AtmosphereEngine.resolveSeasonalPack(2026, 4, 2).id);
        assertEquals(AtmospherePacks.ID_MID_AUTUMN,
                AtmosphereEngine.resolveSeasonalPack(2026, 9, 25).id);
        assertEquals(AtmospherePacks.ID_KOREA_AUTUMN,
                AtmosphereEngine.resolveSeasonalPack(2026, 10, 18).id);
        assertEquals(AtmospherePacks.ID_HALLOWEEN,
                AtmosphereEngine.resolveSeasonalPack(2026, 10, 31).id);
        assertEquals(AtmospherePacks.ID_NONE,
                AtmosphereEngine.resolveSeasonalPack(2026, 7, 15).id);

        // Pinned cultural pack (e.g. Vietnam Nón Lá) works year-round regardless of date
        DesignConfig.State cfg = new DesignConfig.State();
        cfg.atmosphereMode = AtmosphereEngine.MODE_PACK;
        cfg.atmospherePackId = AtmospherePacks.ID_VIETNAM_NON_LA;
        AtmospherePack pinned = AtmosphereEngine.resolveActivePack(cfg, 2026, 7, 15);
        assertEquals(AtmospherePacks.ID_VIETNAM_NON_LA, pinned.id);
        assertEquals(AtmospherePack.EmblemHatStyle.NON_LA, pinned.emblemHatStyle);
        assertEquals(ParticleShape.LOTUS_PETAL, pinned.particleShape);

        // Off mode always resolves to NONE
        cfg.atmosphereMode = AtmosphereEngine.MODE_OFF;
        assertFalse(AtmosphereEngine.resolveActivePack(cfg, 2026, 12, 25).isActive());
    }

    @Test
    public void designConfigUpsertsActivatesAndDeletesCustomThemes() {
        CustomThemeSpec starter = CustomThemeSpec.createVietnamNonLaStarter();
        DesignConfig.upsertCustomTheme(starter, true);

        DesignConfig.State st = DesignConfig.getState();
        assertEquals(PaletteSource.CUSTOM.id, st.paletteSource);
        assertEquals(starter.id, st.activeCustomThemeId);
        assertEquals(SurfaceMaterial.LIQUID_GLASS, st.resolveMaterial());
        assertEquals(1, st.customThemes.size());

        AtmospherePack fromCustom = AtmosphereEngine.resolveActivePack(st, 2026, 7, 15);
        assertTrue(fromCustom.isActive());
        assertEquals(AtmospherePack.EmblemHatStyle.NON_LA, fromCustom.emblemHatStyle);

        assertTrue(DesignConfig.deleteCustomTheme(starter.id));
        DesignConfig.State afterDelete = DesignConfig.getState();
        assertTrue(afterDelete.customThemes.isEmpty());
        assertEquals(PaletteSource.TELEGRAM.id, afterDelete.paletteSource);
    }

    @Test
    public void reducedMotionAndCustomThemeActivationPersistCleanly() {
        DesignConfig.setReducedMotion(true);
        assertTrue(DesignConfig.getState().reducedMotion);
        assertTrue(AtmosphereEngine.isReducedMotion(null));

        DesignConfig.setReducedMotion(false);
        assertFalse(DesignConfig.getState().reducedMotion);

        CustomThemeSpec first = CustomThemeSpec.createVietnamNonLaStarter();
        first.id = "custom_a";
        first.name = "Theme A";
        first.material = SurfaceMaterial.CLEAN.slug;
        DesignConfig.upsertCustomTheme(first, false);

        CustomThemeSpec second = CustomThemeSpec.createVietnamNonLaStarter();
        second.id = "custom_b";
        second.name = "Theme B";
        second.material = SurfaceMaterial.NEON_AURORA.slug;
        DesignConfig.upsertCustomTheme(second, true);

        assertEquals("custom_b", DesignConfig.getState().activeCustomThemeId);
        assertEquals(SurfaceMaterial.NEON_AURORA, DesignConfig.getState().resolveMaterial());

        DesignConfig.activateCustomTheme("custom_a");
        DesignConfig.State st = DesignConfig.getState();
        assertEquals(PaletteSource.CUSTOM.id, st.paletteSource);
        assertEquals("custom_a", st.activeCustomThemeId);
        assertEquals(SurfaceMaterial.CLEAN, st.resolveMaterial());
    }

    @Test
    public void telegramThemeConfigPersistsAndClampsWallpaperDim() {
        DesignConfig.State defaults = DesignConfig.getState();
        assertFalse(defaults.applyThemeToTelegram);
        assertTrue(defaults.telegramThemeAccents);
        assertTrue(defaults.telegramThemeSurfaces);
        assertTrue(defaults.telegramThemeBubbles);
        assertFalse(defaults.telegramChatWallpaperTint);
        assertEquals(0, defaults.telegramChatWallpaperDim);

        DesignConfig.setApplyThemeToTelegram(true);
        DesignConfig.setTelegramThemeAccents(false);
        DesignConfig.setTelegramThemeSurfaces(true);
        DesignConfig.setTelegramThemeBubbles(false);
        DesignConfig.setTelegramChatWallpaperTint(true);
        DesignConfig.setTelegramChatWallpaperDim(99);
        assertEquals(75, DesignConfig.getState().telegramChatWallpaperDim);

        DesignConfig.setTelegramChatWallpaperDim(-12);
        assertEquals(0, DesignConfig.getState().telegramChatWallpaperDim);

        DesignConfig.setTelegramChatWallpaperDim(35);
        DesignConfig.setTelegramChatWallpaperMode(DesignConfig.WALLPAPER_MODE_PATTERN);
        String json = DesignConfig.toJson(DesignConfig.getState());
        DesignConfig.State restored = DesignConfig.parseFromJson(json);
        assertTrue(restored.applyThemeToTelegram);
        assertFalse(restored.telegramThemeAccents);
        assertTrue(restored.telegramThemeSurfaces);
        assertFalse(restored.telegramThemeBubbles);
        assertTrue(restored.telegramChatWallpaperTint);
        assertEquals(35, restored.telegramChatWallpaperDim);
        assertEquals(DesignConfig.WALLPAPER_MODE_PATTERN, restored.telegramChatWallpaperMode);

        // Unknown wallpaper mode normalizes safely back to telegram default
        DesignConfig.setTelegramChatWallpaperMode("invalid_mode");
        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, DesignConfig.getState().telegramChatWallpaperMode);
    }

    @Test
    public void materialYouSurfaceDoesNotOverrideExplicitPresetPaletteSource() {
        DesignConfig.State emerald = new DesignConfig.State();
        emerald.material = SurfaceMaterial.MATERIAL_YOU.slug;
        emerald.paletteSource = PaletteSource.PRESET.id;
        emerald.palettePreset = PaletteEngine.PRESET_EMERALD_PINE;

        DesignConfig.State sakura = new DesignConfig.State();
        sakura.material = SurfaceMaterial.MATERIAL_YOU.slug;
        sakura.paletteSource = PaletteSource.PRESET.id;
        sakura.palettePreset = PaletteEngine.PRESET_SAKURA_BLUSH;

        for (boolean light : new boolean[]{true, false}) {
            ColorTokens emeraldTokens = PaletteEngine.resolve(null, light, emerald, SurfaceMaterial.MATERIAL_YOU);
            ColorTokens sakuraTokens = PaletteEngine.resolve(null, light, sakura, SurfaceMaterial.MATERIAL_YOU);
            assertEquals(SurfaceMaterial.MATERIAL_YOU, emeraldTokens.material);
            // If Material You surface clobbered the preset, both would collapse onto the same Monet seed
            assertTrue("Preset accent must survive Material You surface (light=" + light + ")",
                    emeraldTokens.accentBlue != sakuraTokens.accentBlue);
            int acc = emeraldTokens.accentBlue;
            int r = (acc >> 16) & 0xFF;
            int g = (acc >> 8) & 0xFF;
            assertTrue("Emerald Pine accent must stay green-dominant (light=" + light + ")", g > r);
        }
    }

    @Test
    public void floatingToastTextColorStaysHighContrastAcrossAllMaterialsAndModes() {
        for (SurfaceMaterial material : SurfaceMaterial.values()) {
            for (boolean light : new boolean[]{true, false}) {
                ColorTokens tokens = PaletteEngine.synthesizeTokens(
                        material,
                        PaletteSource.PRESET,
                        MaterialSpec.of(material, 1.0f),
                        AtmospherePacks.NONE,
                        light,
                        0xFF2563EB,
                        0xFF7C3AED,
                        light ? 0xFFF2F6FC : 0xFF0E1320);
                int textColor = MaterialRenderer.resolveFloatingToastTextColor(tokens);
                assertEquals(0xFFF8FAFC, textColor);
                // Smoked dark toast surface (~0xFF141B29) must exceed 10:1 contrast with toast text
                assertTrue(ContrastGuard.contrastRatio(textColor, 0xFF141B29) >= 10.0);
            }
        }
    }

    @Test
    public void profileAtmosphereSettingPersistsAndEvaluatesGateCleanly() {
        DesignConfig.State def = DesignConfig.getState();
        assertTrue(def.applyAtmosphereProfile);
        assertFalse(TelegramAtmosphereHook.shouldShowProfileAtmosphere(def, true));

        DesignConfig.setApplyAtmosphereToTelegram(true);
        assertTrue(TelegramAtmosphereHook.shouldShowProfileAtmosphere(DesignConfig.getState(), true));
        assertFalse(TelegramAtmosphereHook.shouldShowProfileAtmosphere(DesignConfig.getState(), false));

        DesignConfig.setApplyAtmosphereProfile(false);
        assertFalse(TelegramAtmosphereHook.shouldShowProfileAtmosphere(DesignConfig.getState(), true));

        DesignConfig.State restored = DesignConfig.parseFromJson(DesignConfig.toJson(DesignConfig.getState()));
        assertFalse(restored.applyAtmosphereProfile);
        assertTrue(restored.copy().applyAtmosphereToTelegram);
        assertFalse(restored.copy().applyAtmosphereProfile);
    }
}
