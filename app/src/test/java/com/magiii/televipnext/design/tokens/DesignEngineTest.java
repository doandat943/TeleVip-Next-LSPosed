package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.ParticleShape;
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
import static org.junit.Assert.assertNotEquals;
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
        int fixedOnLight = ContrastGuard.ensureContrast(0xFFFFFF00, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
        assertTrue(ContrastGuard.contrastRatio(fixedOnLight, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);

        int fixedOnDark = ContrastGuard.ensureContrast(0xFF111827, 0xFF0A0F1A, ContrastGuard.MIN_TEXT_CONTRAST);
        assertTrue(ContrastGuard.contrastRatio(fixedOnDark, 0xFF0A0F1A) >= ContrastGuard.MIN_TEXT_CONTRAST);

        // Mid-tone backgrounds (L in 0.179..0.45) must pick the higher-contrast pole (dark ink)
        int fixedOnGold = ContrastGuard.ensureContrast(0xFF007AFF, 0xFFE6A100, ContrastGuard.MIN_TEXT_CONTRAST);
        assertTrue(ContrastGuard.contrastRatio(fixedOnGold, 0xFFE6A100) >= ContrastGuard.MIN_TEXT_CONTRAST);

        // Translucent blend tint must preserve base alpha (never leak low alpha into opaque surfaces)
        int blendedOpaque = ContrastGuard.blend(0xFFFFFFFF, 0x166A5F00, 0.25f);
        assertEquals(0xFF, ContrastGuard.alpha(blendedOpaque));

        assertEquals(0xFFFFFFFF, ContrastGuard.bestOnColor(0xFF007AFF));
        assertEquals(0xFFFFFFFF, ContrastGuard.bestOnColor(0xFF2563EB));
        assertEquals(0xFF0F172A, ContrastGuard.bestOnColor(0xFFFACC15));
    }

    @Test
    public void allMaterialsAndBothModesPassTextContrastThresholds() {
        for (SurfaceMaterial material : SurfaceMaterial.values()) {
            for (boolean light : new boolean[]{true, false}) {
                ColorTokens tokens = PaletteEngine.synthesizeTokens(
                        material,
                        AccentColor.ROSE,
                        MaterialSpec.of(material),
                        true,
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
                assertTrue(material + " light=" + light + " native chip text contrast",
                        ContrastGuard.contrastRatio(tokens.nativeChipText,
                                ContrastGuard.compositeOver(tokens.nativeChipBg, effectiveCard)) >= 4.5);
                assertTrue(material + " light=" + light + " restart badge text contrast",
                        ContrastGuard.contrastRatio(tokens.restartBadgeText,
                                ContrastGuard.compositeOver(tokens.restartBadgeBg, effectiveCard)) >= 4.5);
                assertTrue(material + " light=" + light + " button onAccent contrast",
                        ContrastGuard.contrastRatio(tokens.onAccentText, tokens.accentBlue) >= 3.0);
            }
        }
    }

    @Test
    public void seasonalAtmosphereEngineSchedulesAllEightBuiltInPacksCleanly() {
        assertEquals(8, AtmospherePacks.allBuiltIn().size());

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

        DesignConfig.State cfg = new DesignConfig.State();
        cfg.atmosphereMode = AtmosphereEngine.MODE_PACK;
        cfg.atmospherePackId = AtmospherePacks.ID_VIETNAM_NON_LA;
        AtmospherePack pinned = AtmosphereEngine.resolveActivePack(cfg, 2026, 7, 15);
        assertEquals(AtmospherePacks.ID_VIETNAM_NON_LA, pinned.id);
        assertEquals(AtmospherePack.EmblemHatStyle.NON_LA, pinned.emblemHatStyle);
        assertEquals(ParticleShape.LOTUS_PETAL, pinned.particleShape);

        cfg.atmosphereMode = AtmosphereEngine.MODE_OFF;
        assertFalse(AtmosphereEngine.resolveActivePack(cfg, 2026, 12, 25).isActive());
    }

    @Test
    public void atmosphereTintUiIsOptInAndLeavesMaterialPureByDefault() {
        DesignConfig.State base = new DesignConfig.State();
        base.material = SurfaceMaterial.CLEAN.slug;
        base.atmosphereMode = AtmosphereEngine.MODE_OFF;
        assertFalse(base.atmosphereTintUi);

        DesignConfig.State withPackNoTint = base.copy();
        withPackNoTint.atmosphereMode = AtmosphereEngine.MODE_PACK;
        withPackNoTint.atmospherePackId = AtmospherePacks.ID_JAPAN_SAKURA;
        withPackNoTint.atmosphereTintUi = false;

        DesignConfig.State withPackTinted = withPackNoTint.copy();
        withPackTinted.atmosphereTintUi = true;

        for (boolean light : new boolean[]{true, false}) {
            ColorTokens pure = PaletteEngine.resolve(null, light, base, null);
            ColorTokens untintedPack = PaletteEngine.resolve(null, light, withPackNoTint, null);
            ColorTokens tintedPack = PaletteEngine.resolve(null, light, withPackTinted, null);

            assertFalse(untintedPack.atmosphereTinted);
            assertEquals("Active pack must not alter accent while atmosphereTintUi is false",
                    pure.accentBlue, untintedPack.accentBlue);

            assertTrue(tintedPack.atmosphereTinted);
            assertNotEquals("Explicit atmosphereTintUi=true must tint accent with active pack colors",
                    pure.accentBlue, tintedPack.accentBlue);
        }

        DesignConfig.setAtmosphereTintUi(true);
        assertTrue(DesignConfig.getState().atmosphereTintUi);
        DesignConfig.State restored = DesignConfig.parseFromJson(DesignConfig.toJson(DesignConfig.getState()));
        assertTrue(restored.atmosphereTintUi);
    }

    @Test
    public void surfaceMaterialAndAccentColorPersistIndependently() {
        DesignConfig.setMaterial(SurfaceMaterial.CLEAN_2);
        assertEquals(SurfaceMaterial.CLEAN_2, DesignConfig.getCurrentMaterial());
        DesignConfig.setMaterial(SurfaceMaterial.FROSTED_GLASS);
        assertEquals(SurfaceMaterial.FROSTED_GLASS, DesignConfig.getCurrentMaterial());

        DesignConfig.setAccentColor(AccentColor.MONET);
        assertEquals(AccentColor.MONET, DesignConfig.getCurrentAccentColor());
        DesignConfig.setAccentColor(AccentColor.AURORA);
        assertEquals(AccentColor.AURORA, DesignConfig.getCurrentAccentColor());

        DesignConfig.State restored = DesignConfig.parseFromJson(DesignConfig.toJson(DesignConfig.getState()));
        assertEquals(SurfaceMaterial.FROSTED_GLASS, restored.resolveMaterial());
        assertEquals(AccentColor.AURORA, restored.resolveAccentColor());

        // Decoupled axes: same AccentColor produces the same seed across all 3 SurfaceMaterials
        DesignConfig.State cleanAura = new DesignConfig.State();
        cleanAura.material = SurfaceMaterial.CLEAN.slug;
        cleanAura.accentColor = AccentColor.EMERALD.slug;
        cleanAura.atmosphereMode = AtmosphereEngine.MODE_OFF;
        DesignConfig.State glassAura = cleanAura.copy();
        glassAura.material = SurfaceMaterial.FROSTED_GLASS.slug;
        ColorTokens tClean = PaletteEngine.resolve(null, true, cleanAura, null);
        ColorTokens tGlass = PaletteEngine.resolve(null, true, glassAura, null);
        assertEquals(AccentColor.EMERALD, tClean.accentColor);
        assertEquals(AccentColor.EMERALD, tGlass.accentColor);
        assertEquals(SurfaceMaterial.CLEAN, tClean.material);
        assertEquals(SurfaceMaterial.FROSTED_GLASS, tGlass.material);
        assertEquals(tClean.accentBlue, tGlass.accentBlue);
        assertNotEquals(tClean.baseBg, tGlass.baseBg);

        // Clean 2 baseBg updates its surfaceTint when atmosphereTintUi is enabled (no stale blue tint)
        DesignConfig.State clean2Blue = new DesignConfig.State();
        clean2Blue.material = SurfaceMaterial.CLEAN_2.slug;
        clean2Blue.accentColor = AccentColor.BLUE.slug;
        clean2Blue.atmosphereMode = AtmosphereEngine.MODE_PACK;
        clean2Blue.atmospherePackId = AtmospherePacks.ID_TET;
        clean2Blue.atmosphereTintUi = false;
        DesignConfig.State clean2TetTinted = clean2Blue.copy();
        clean2TetTinted.atmosphereTintUi = true;

        ColorTokens untintedC2 = PaletteEngine.resolve(null, true, clean2Blue, null);
        ColorTokens tintedC2 = PaletteEngine.resolve(null, true, clean2TetTinted, null);
        assertNotEquals("Atmosphere UI tint must update Clean 2 baseBg surfaceTint", untintedC2.baseBg, tintedC2.baseBg);
        assertTrue("Tet-tinted Clean 2 baseBg must lean warm (R >= B), got " + Integer.toHexString(tintedC2.baseBg),
                ContrastGuard.red(tintedC2.baseBg) >= ContrastGuard.blue(tintedC2.baseBg));
        assertEquals("Clean 2 backdrop must stay uniform (zero half-screen glow seam)", 0, tintedC2.glowPrimary);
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

        DesignConfig.setTelegramChatWallpaperMode("invalid_mode");
        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, DesignConfig.getState().telegramChatWallpaperMode);
    }

    @Test
    public void floatingToastTextColorStaysHighContrastAcrossAllMaterialsAndModes() {
        for (SurfaceMaterial material : SurfaceMaterial.values()) {
            for (boolean light : new boolean[]{true, false}) {
                ColorTokens tokens = PaletteEngine.synthesizeTokens(
                        material,
                        AccentColor.BLUE,
                        MaterialSpec.of(material),
                        false,
                        light,
                        0xFF2563EB,
                        0xFF7C3AED,
                        light ? 0xFFF2F6FC : 0xFF0E1320);
                int textColor = MaterialRenderer.resolveFloatingToastTextColor(tokens);
                assertEquals(0xFFF8FAFC, textColor);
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
