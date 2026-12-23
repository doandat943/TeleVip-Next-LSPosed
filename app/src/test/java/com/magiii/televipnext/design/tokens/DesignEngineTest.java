package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereRenderer;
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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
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
        int[][] accentSeeds = {
                {AccentColor.ROSE.ordinal(), 0xFFC81E2B, 0xFFD97706, 0xFFFDF5F3, 0xFF170D10},
                {AccentColor.BLUE.ordinal(), 0xFF2563EB, 0xFF0EA5E9, 0xFFF2F6FC, 0xFF0E1320},
                {AccentColor.EMERALD.ordinal(), 0xFF059669, 0xFF10B981, 0xFFF1FBF6, 0xFF0B1712},
                {AccentColor.AMBER.ordinal(), 0xFFD97706, 0xFFEA580C, 0xFFFDF8EE, 0xFF17120B}
        };
        AccentColor[] accents = {AccentColor.ROSE, AccentColor.BLUE, AccentColor.EMERALD, AccentColor.AMBER};
        for (SurfaceMaterial material : SurfaceMaterial.values()) {
            for (int i = 0; i < accents.length; i++) {
                AccentColor accent = accents[i];
                for (boolean light : new boolean[]{true, false}) {
                    ColorTokens tokens = PaletteEngine.synthesizeTokens(
                            material,
                            accent,
                            MaterialSpec.of(material),
                            light,
                            accentSeeds[i][1],
                            accentSeeds[i][2],
                            light ? accentSeeds[i][3] : accentSeeds[i][4]);

                    int effectiveCard = ContrastGuard.compositeOver(tokens.cardFillTop, tokens.baseBg);
                    String ctx = material + " accent=" + accent + " light=" + light;
                    assertTrue(ctx + " primary text contrast",
                            ContrastGuard.contrastRatio(tokens.textPrimary, effectiveCard) >= 4.5);
                    assertTrue(ctx + " secondary text contrast",
                            ContrastGuard.contrastRatio(tokens.textSecondary, effectiveCard) >= 4.5);
                    assertTrue(ctx + " accent text contrast",
                            ContrastGuard.contrastRatio(tokens.accentText, effectiveCard) >= 4.5);
                    assertTrue(ctx + " native chip text contrast",
                            ContrastGuard.contrastRatio(tokens.nativeChipText,
                                    ContrastGuard.compositeOver(tokens.nativeChipBg, effectiveCard)) >= 4.5);
                    assertTrue(ctx + " restart badge text contrast",
                            ContrastGuard.contrastRatio(tokens.restartBadgeText,
                                    ContrastGuard.compositeOver(tokens.restartBadgeBg, effectiveCard)) >= 4.5);
                    assertTrue(ctx + " button onAccent contrast",
                            ContrastGuard.contrastRatio(tokens.onAccentText, tokens.accentBlue) >= 3.0);
                }
            }
        }
    }

    @Test
    public void allSixMaterialsHaveDistinctIdentitiesAndVisualSignatures() {
        SurfaceMaterial[] all = SurfaceMaterial.values();
        assertEquals(6, all.length);
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        java.util.Set<String> slugs = new java.util.HashSet<>();
        java.util.Set<MaterialSpec.SurfaceStyle> styles = new java.util.HashSet<>();
        java.util.Set<String> lightSigs = new java.util.HashSet<>();
        java.util.Set<String> darkSigs = new java.util.HashSet<>();

        for (SurfaceMaterial mat : all) {
            assertTrue("Duplicate id for " + mat, ids.add(mat.id));
            assertTrue("Duplicate slug for " + mat, slugs.add(mat.slug));
            MaterialSpec spec = MaterialSpec.of(mat);
            assertTrue("Duplicate SurfaceStyle for " + mat, styles.add(spec.surfaceStyle));

            DesignConfig.setMaterial(mat);
            assertEquals(mat, DesignConfig.getCurrentMaterial());
            DesignConfig.State restored = DesignConfig.parseFromJson(DesignConfig.toJson(DesignConfig.getState()));
            assertEquals(mat, restored.resolveMaterial());

            ColorTokens light = PaletteEngine.synthesizeTokens(
                    mat, AccentColor.BLUE, spec, true, 0xFF2563EB, 0xFF0EA5E9, 0xFFF2F6FC);
            ColorTokens dark = PaletteEngine.synthesizeTokens(
                    mat, AccentColor.BLUE, spec, false, 0xFF2563EB, 0xFF0EA5E9, 0xFF0E1320);

            String lSig = light.baseBg + ":" + light.cardFillTop + ":" + light.cardBorderTop;
            String dSig = dark.baseBg + ":" + dark.cardFillTop + ":" + dark.cardBorderTop;
            assertTrue("Duplicate light signature for " + mat + ": " + lSig, lightSigs.add(lSig));
            assertTrue("Duplicate dark signature for " + mat + ": " + dSig, darkSigs.add(dSig));
        }
    }

    @Test
    public void neoBrutalBordersStayNeutralInkIndependentOfAccentColor() {
        for (boolean light : new boolean[]{true, false}) {
            ColorTokens rose = PaletteEngine.synthesizeTokens(
                    SurfaceMaterial.NEO_BRUTAL, AccentColor.ROSE,
                    MaterialSpec.of(SurfaceMaterial.NEO_BRUTAL), light,
                    0xFFE11D48, 0xFFDB2777, light ? 0xFFFDF2F4 : 0xFF1A0E12);
            ColorTokens emerald = PaletteEngine.synthesizeTokens(
                    SurfaceMaterial.NEO_BRUTAL, AccentColor.EMERALD,
                    MaterialSpec.of(SurfaceMaterial.NEO_BRUTAL), light,
                    0xFF059669, 0xFF0D9488, light ? 0xFFF1FBF6 : 0xFF0B1712);

            assertEquals("Neo-Brutal borderTop must match borderBottom (no smeared shade)",
                    rose.cardBorderTop, rose.cardBorderBottom);
            assertEquals("Neo-Brutal border must stay neutral across accents",
                    rose.cardBorderTop, emerald.cardBorderTop);
            assertEquals("Neo-Brutal baseBg must stay neutral across accents",
                    rose.baseBg, emerald.baseBg);
        }
    }

    @Test
    public void seasonalAtmosphereEngineSchedulesAllSixteenBuiltInPacksCleanly() {
        java.util.List<AtmospherePack> all = AtmospherePacks.allBuiltIn();
        assertEquals(16, all.size());
        assertEquals(3, AtmospherePacks.byCategory(AtmospherePack.Category.VIETNAM).size());
        assertEquals(4, AtmospherePacks.byCategory(AtmospherePack.Category.FESTIVALS).size());
        assertEquals(5, AtmospherePacks.byCategory(AtmospherePack.Category.CULTURE).size());
        assertEquals(4, AtmospherePacks.byCategory(AtmospherePack.Category.STYLE).size());

        java.util.Set<String> ids = new java.util.HashSet<>();
        java.util.Set<AtmospherePack.MotionKind> motions = new java.util.HashSet<>();
        java.util.Set<AtmosphereRenderer> renderers = new java.util.HashSet<>();
        for (AtmospherePack pk : all) {
            assertTrue("Duplicate pack id: " + pk.id, ids.add(pk.id));
            assertNotNull("Missing category: " + pk.id, pk.category);
            assertFalse("Empty titleKey: " + pk.id, pk.titleKey.isEmpty());
            assertFalse("Empty subtitleKey: " + pk.id, pk.subtitleKey.isEmpty());
            assertFalse("Empty greetingKey: " + pk.id, pk.greetingKey.isEmpty());
            assertNotNull("Missing renderer: " + pk.id, pk.renderer);
            assertNotEquals("Pack must provide custom renderer: " + pk.id, AtmosphereRenderer.NONE, pk.renderer);
            assertTrue("Duplicate renderer: " + pk.id, renderers.add(pk.renderer));
            assertTrue("Expected header decor: " + pk.id, pk.hasHeaderDecor());
            assertTrue("Expected title accessory: " + pk.id, pk.hasTitleAccessory());
            assertTrue("Expected full-world backdrop: " + pk.id, pk.hasBackdrop());
            assertTrue("Expected ambient scene particles: " + pk.id, pk.hasParticles());
            assertNotEquals("MotionKind cannot be NONE: " + pk.id, AtmospherePack.MotionKind.NONE, pk.motionKind);
            motions.add(pk.motionKind);
        }
        assertTrue("Expected at least 10 distinct MotionKind engines, got " + motions.size(),
                motions.size() >= 10);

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

        assertEquals(AtmospherePack.MotionKind.FLUTTER_DRIFT,
                AtmospherePacks.byId(AtmospherePacks.ID_TET).motionKind);
        assertEquals(AtmospherePack.MotionKind.FIREWORK_BURST,
                AtmospherePacks.byId(AtmospherePacks.ID_NEW_YEAR_FIREWORKS).motionKind);
        assertEquals(AtmospherePack.MotionKind.AURORA_CURTAIN,
                AtmospherePacks.byId(AtmospherePacks.ID_NORDIC_AURORA).motionKind);
        assertEquals(AtmospherePack.MotionKind.SWOOPING_FLIGHT,
                AtmospherePacks.byId(AtmospherePacks.ID_HALLOWEEN).motionKind);
        assertEquals(AtmospherePack.MotionKind.SACRED_GEOMETRY,
                AtmospherePacks.byId(AtmospherePacks.ID_ISLAMIC_QURAN).motionKind);
        assertEquals(AtmospherePack.MotionKind.GOTHIC_VEIL,
                AtmospherePacks.byId(AtmospherePacks.ID_GOTHIC_NOIR).motionKind);
        assertEquals(AtmospherePack.MotionKind.RISING_LANTERN,
                AtmospherePacks.byId(AtmospherePacks.ID_INDIA_DIWALI).motionKind);
        assertEquals(AtmospherePack.MotionKind.RISING_LANTERN,
                AtmospherePacks.byId(AtmospherePacks.ID_MID_AUTUMN).motionKind);
        assertEquals(AtmospherePack.MotionKind.DESERT_WIND,
                AtmospherePacks.byId(AtmospherePacks.ID_EGYPT_PHARAOH).motionKind);
        assertEquals(AtmospherePack.MotionKind.VAPORWAVE_HORIZON,
                AtmospherePacks.byId(AtmospherePacks.ID_CYBER_VAPORWAVE).motionKind);
        assertEquals(AtmospherePack.MotionKind.GILDED_BAROQUE,
                AtmospherePacks.byId(AtmospherePacks.ID_ROYAL_BAROQUE).motionKind);
        assertEquals(AtmospherePack.MotionKind.SNOWFALL,
                AtmospherePacks.byId(AtmospherePacks.ID_CHRISTMAS).motionKind);

        for (String newId : new String[]{
                AtmospherePacks.ID_ISLAMIC_QURAN,
                AtmospherePacks.ID_INDIA_DIWALI,
                AtmospherePacks.ID_EGYPT_PHARAOH,
                AtmospherePacks.ID_NORDIC_AURORA,
                AtmospherePacks.ID_GOTHIC_NOIR,
                AtmospherePacks.ID_CYBER_VAPORWAVE,
                AtmospherePacks.ID_ROYAL_BAROQUE,
                AtmospherePacks.ID_COTTAGE_BOTANICAL
        }) {
            AtmospherePack resolved = AtmospherePacks.byId(newId);
            assertTrue("Expected built-in pack to be active: " + newId, resolved.isActive());
            assertEquals(newId, resolved.id);
        }

        DesignConfig.State cfg = new DesignConfig.State();
        cfg.atmosphereMode = AtmosphereEngine.MODE_PACK;
        cfg.atmospherePackId = AtmospherePacks.ID_VIETNAM_NON_LA;
        AtmospherePack pinned = AtmosphereEngine.resolveActivePack(cfg, 2026, 7, 15);
        assertEquals(AtmospherePacks.ID_VIETNAM_NON_LA, pinned.id);
        assertEquals(AtmospherePack.MotionKind.FLUTTER_DRIFT, pinned.motionKind);
        assertTrue(pinned.hasTitleAccessory());

        cfg.atmosphereMode = AtmosphereEngine.MODE_OFF;
        assertFalse(AtmosphereEngine.resolveActivePack(cfg, 2026, 12, 25).isActive());
    }

    @Test
    public void atmosphereAccentIsExplicitChoiceAndLeavesOtherAccentColorsPure() {
        DesignConfig.State base = new DesignConfig.State();
        base.material = SurfaceMaterial.CLEAN.slug;
        base.accentColor = AccentColor.BLUE.slug;
        base.atmosphereMode = AtmosphereEngine.MODE_OFF;

        DesignConfig.State withPackBlue = base.copy();
        withPackBlue.atmosphereMode = AtmosphereEngine.MODE_PACK;
        withPackBlue.atmospherePackId = AtmospherePacks.ID_JAPAN_SAKURA;

        DesignConfig.State withPackAtmColor = withPackBlue.copy();
        withPackAtmColor.accentColor = AccentColor.ATMOSPHERE.slug;

        for (boolean light : new boolean[]{true, false}) {
            ColorTokens pureBlue = PaletteEngine.resolve(null, light, base, null);
            ColorTokens packWithBlue = PaletteEngine.resolve(null, light, withPackBlue, null);
            ColorTokens packWithAtm = PaletteEngine.resolve(null, light, withPackAtmColor, null);

            assertEquals("Active pack must not alter accent while AccentColor is BLUE",
                    pureBlue.accentBlue, packWithBlue.accentBlue);
            assertEquals(AccentColor.ATMOSPHERE, packWithAtm.accentColor);
            assertNotEquals("Explicit AccentColor=ATMOSPHERE must apply pure active pack colors",
                    pureBlue.accentBlue, packWithAtm.accentBlue);
        }

        // Clean 2 baseBg matches warm Tet surfaceTint when AccentColor=ATMOSPHERE and stays uniform (zero glow seam)
        DesignConfig.State clean2Blue = new DesignConfig.State();
        clean2Blue.material = SurfaceMaterial.CLEAN_2.slug;
        clean2Blue.accentColor = AccentColor.BLUE.slug;
        clean2Blue.atmosphereMode = AtmosphereEngine.MODE_PACK;
        clean2Blue.atmospherePackId = AtmospherePacks.ID_TET;
        DesignConfig.State clean2Tet = clean2Blue.copy();
        clean2Tet.accentColor = AccentColor.ATMOSPHERE.slug;

        ColorTokens blueC2 = PaletteEngine.resolve(null, true, clean2Blue, null);
        ColorTokens tetC2 = PaletteEngine.resolve(null, true, clean2Tet, null);
        assertNotEquals("Atmosphere AccentColor must update Clean 2 baseBg surfaceTint", blueC2.baseBg, tetC2.baseBg);
        assertTrue("Tet Clean 2 baseBg must lean warm (R >= B), got " + Integer.toHexString(tetC2.baseBg),
                ContrastGuard.red(tetC2.baseBg) >= ContrastGuard.blue(tetC2.baseBg));
        assertEquals("Clean 2 backdrop must stay uniform (zero half-screen glow seam)", 0, tetC2.glowPrimary);
    }

    @Test
    public void surfaceMaterialAndAccentColorPersistIndependently() {
        DesignConfig.setMaterial(SurfaceMaterial.CLEAN_2);
        assertEquals(SurfaceMaterial.CLEAN_2, DesignConfig.getCurrentMaterial());
        DesignConfig.setMaterial(SurfaceMaterial.FROSTED_GLASS);
        assertEquals(SurfaceMaterial.FROSTED_GLASS, DesignConfig.getCurrentMaterial());

        DesignConfig.setBackgroundTint(DesignConfig.BG_TINT_NEUTRAL);
        assertEquals(DesignConfig.BG_TINT_NEUTRAL, DesignConfig.getBackgroundTint());
        DesignConfig.setBackgroundTint("invalid_value");
        assertEquals(DesignConfig.BG_TINT_AUTO, DesignConfig.getBackgroundTint());
        DesignConfig.setBackgroundTint(DesignConfig.BG_TINT_TINTED);
        assertEquals(DesignConfig.BG_TINT_TINTED, DesignConfig.getBackgroundTint());

        DesignConfig.setAccentColor(AccentColor.MONET);
        assertEquals(AccentColor.MONET, DesignConfig.getCurrentAccentColor());
        DesignConfig.setAccentColor(AccentColor.AURORA);
        assertEquals(AccentColor.AURORA, DesignConfig.getCurrentAccentColor());

        DesignConfig.State restored = DesignConfig.parseFromJson(DesignConfig.toJson(DesignConfig.getState()));
        assertEquals(SurfaceMaterial.FROSTED_GLASS, restored.resolveMaterial());
        assertEquals(AccentColor.AURORA, restored.resolveAccentColor());
        assertEquals(DesignConfig.BG_TINT_TINTED, restored.backgroundTint);

        // Decoupled axes: same AccentColor produces the same seed across all 6 SurfaceMaterials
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
    }

    @Test
    public void backgroundTintModesControlCanvasTintAcrossAllMaterialsAndContrast() {
        for (SurfaceMaterial mat : SurfaceMaterial.values()) {
            for (boolean light : new boolean[]{true, false}) {
                MaterialSpec spec = MaterialSpec.of(mat);
                int tintRose = light ? 0xFFFDF2F4 : 0xFF1A0E12;
                int tintEmerald = light ? 0xFFF1FBF6 : 0xFF0B1712;

                ColorTokens neutralRose = PaletteEngine.synthesizeTokens(
                        mat, AccentColor.ROSE, spec, light, 0xFFE11D48, 0xFFDB2777, tintRose,
                        DesignConfig.BG_TINT_NEUTRAL);
                ColorTokens neutralEmerald = PaletteEngine.synthesizeTokens(
                        mat, AccentColor.EMERALD, spec, light, 0xFF059669, 0xFF0D9488, tintEmerald,
                        DesignConfig.BG_TINT_NEUTRAL);
                assertFalse(neutralRose.backgroundTinted);
                assertEquals(mat + " neutral baseBg must ignore accent (light=" + light + ")",
                        neutralRose.baseBg, neutralEmerald.baseBg);
                assertEquals(mat + " neutral glowPrimary must ignore accent (light=" + light + ")",
                        neutralRose.glowPrimary, neutralEmerald.glowPrimary);
                assertEquals(mat + " neutral cardFillTop must ignore accent (light=" + light + ")",
                        neutralRose.cardFillTop, neutralEmerald.cardFillTop);

                ColorTokens tintedRose = PaletteEngine.synthesizeTokens(
                        mat, AccentColor.ROSE, spec, light, 0xFFE11D48, 0xFFDB2777, tintRose,
                        DesignConfig.BG_TINT_TINTED);
                ColorTokens tintedEmerald = PaletteEngine.synthesizeTokens(
                        mat, AccentColor.EMERALD, spec, light, 0xFF059669, 0xFF0D9488, tintEmerald,
                        DesignConfig.BG_TINT_TINTED);
                assertTrue(tintedRose.backgroundTinted);
                assertNotEquals(mat + " tinted baseBg must reflect accent (light=" + light + ")",
                        tintedRose.baseBg, tintedEmerald.baseBg);

                for (ColorTokens tok : new ColorTokens[]{neutralRose, tintedRose, neutralEmerald, tintedEmerald}) {
                    int effCard = ContrastGuard.compositeOver(tok.cardFillTop, tok.baseBg);
                    assertTrue(mat + " textPrimary WCAG", ContrastGuard.contrastRatio(tok.textPrimary, effCard) >= 4.5);
                    assertTrue(mat + " textSecondary WCAG", ContrastGuard.contrastRatio(tok.textSecondary, effCard) >= 4.5);
                    assertTrue(mat + " accentText WCAG", ContrastGuard.contrastRatio(tok.accentText, effCard) >= 4.5);
                }
            }
        }
    }

    @Test
    public void telegramThemeConfigPersistsAndNormalizesWallpaperMode() {
        DesignConfig.State defaults = DesignConfig.getState();
        assertFalse(defaults.applyThemeToTelegram);
        assertTrue(defaults.telegramThemeAccents);
        assertTrue(defaults.telegramThemeSurfaces);
        assertTrue(defaults.telegramThemeBubbles);

        DesignConfig.setApplyThemeToTelegram(true);
        DesignConfig.setTelegramThemeAccents(false);
        DesignConfig.setTelegramThemeSurfaces(true);
        DesignConfig.setTelegramThemeBubbles(false);
        DesignConfig.setTelegramChatWallpaperMode(DesignConfig.WALLPAPER_MODE_PATTERN);
        assertEquals(0, defaults.telegramChatWallpaperBlur);
        DesignConfig.setTelegramChatWallpaperBlur(40);
        assertEquals(25, DesignConfig.getState().telegramChatWallpaperBlur);
        DesignConfig.setTelegramChatWallpaperBlur(-5);
        assertEquals(0, DesignConfig.getState().telegramChatWallpaperBlur);
        DesignConfig.setTelegramChatWallpaperBlur(14);
        String json = DesignConfig.toJson(DesignConfig.getState());
        DesignConfig.State restored = DesignConfig.parseFromJson(json);
        assertTrue(restored.applyThemeToTelegram);
        assertFalse(restored.telegramThemeAccents);
        assertTrue(restored.telegramThemeSurfaces);
        assertFalse(restored.telegramThemeBubbles);
        assertEquals(DesignConfig.WALLPAPER_MODE_PATTERN, restored.telegramChatWallpaperMode);
        assertEquals(14, restored.telegramChatWallpaperBlur);

        DesignConfig.setTelegramChatWallpaperMode("invalid_mode");
        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, DesignConfig.getState().telegramChatWallpaperMode);

        // Legacy main-screen wallpaper keys in older backups must deserialize cleanly without failing
        String legacyJson = "{\"telegramChatWallpaperMode\":\"gradient\",\"telegramChatWallpaperBlur\":9,"
                + "\"telegramMainWallpaperMode\":\"same_as_chat\",\"telegramMainWallpaperBlur\":12,"
                + "\"telegramMainWallpaperImageVer\":12345}";
        DesignConfig.State fromLegacy = DesignConfig.parseFromJson(legacyJson);
        assertEquals(DesignConfig.WALLPAPER_MODE_GRADIENT, fromLegacy.telegramChatWallpaperMode);
        assertEquals(9, fromLegacy.telegramChatWallpaperBlur);
    }

    @Test
    public void floatingToastTextColorStaysHighContrastAcrossAllMaterialsAndModes() {
        for (SurfaceMaterial material : SurfaceMaterial.values()) {
            for (boolean light : new boolean[]{true, false}) {
                ColorTokens tokens = PaletteEngine.synthesizeTokens(
                        material,
                        AccentColor.BLUE,
                        MaterialSpec.of(material),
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

    @Test
    public void backdropAnimationFlagsStaticCacheSizingAndPaletteMemoization() {
        java.util.Set<String> staticIds = new java.util.HashSet<>(java.util.Arrays.asList(
                AtmospherePacks.ID_JAPAN_SAKURA,
                AtmospherePacks.ID_KOREA_AUTUMN,
                AtmospherePacks.ID_EGYPT_PHARAOH,
                AtmospherePacks.ID_ROYAL_BAROQUE,
                AtmospherePacks.ID_COTTAGE_BOTANICAL));
        int staticCount = 0;
        int animatedCount = 0;
        for (AtmospherePack pack : AtmospherePacks.allBuiltIn()) {
            AmbientScene scene = pack.renderer.createBackdropScene(pack);
            assertNotNull("Expected backdrop scene for " + pack.id, scene);
            assertTrue("Expected static cache support for " + pack.id, scene.supportsStaticCache());
            if (staticIds.contains(pack.id)) {
                assertFalse("Expected static backdrop for " + pack.id, scene.isAnimated());
                staticCount++;
            } else {
                assertTrue("Expected animated backdrop for " + pack.id, scene.isAnimated());
                animatedCount++;
            }
        }
        assertEquals(5, staticCount);
        assertEquals(11, animatedCount);
        assertFalse(AmbientScene.NONE.isAnimated());

        ColorTokens first = PaletteEngine.synthesizeTokens(
                SurfaceMaterial.CLEAN_2, AccentColor.BLUE, MaterialSpec.of(SurfaceMaterial.CLEAN_2),
                true, 0xFF2563EB, 0xFF0EA5E9, 0xFFF2F6FC, DesignConfig.BG_TINT_AUTO);
        ColorTokens second = PaletteEngine.synthesizeTokens(
                SurfaceMaterial.CLEAN_2, AccentColor.BLUE, MaterialSpec.of(SurfaceMaterial.CLEAN_2),
                true, 0xFF2563EB, 0xFF0EA5E9, 0xFFF2F6FC, DesignConfig.BG_TINT_AUTO);
        assertSame(first, second);

        ColorTokens differentTint = PaletteEngine.synthesizeTokens(
                SurfaceMaterial.CLEAN_2, AccentColor.BLUE, MaterialSpec.of(SurfaceMaterial.CLEAN_2),
                true, 0xFF2563EB, 0xFF0EA5E9, 0xFFF2F6FC, DesignConfig.BG_TINT_NEUTRAL);
        assertNotSame(first, differentTint);
        assertNotEquals(first.baseBg, differentTint.baseBg);

        ColorTokens differentAccent = PaletteEngine.synthesizeTokens(
                SurfaceMaterial.CLEAN_2, AccentColor.ROSE, MaterialSpec.of(SurfaceMaterial.CLEAN_2),
                true, 0xFFE11D48, 0xFFDB2777, 0xFFFDF2F4, DesignConfig.BG_TINT_AUTO);
        assertNotSame(first, differentAccent);
        assertNotEquals(first.accentBlue, differentAccent.accentBlue);
    }
}
