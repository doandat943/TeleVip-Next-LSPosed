package com.magiii.televipnext.features.ui;

import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.design.tokens.PaletteSource;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TelegramThemeEngineTest {

    private static ColorTokens makeTokens(SurfaceMaterial material, boolean light, int accent, int secondary) {
        int tint = light ? 0xFFF2F6FC : 0xFF0E1320;
        return PaletteEngine.synthesizeTokens(
                material,
                PaletteSource.PRESET,
                MaterialSpec.of(material, 1.0f),
                AtmospherePacks.NONE,
                light,
                accent,
                secondary,
                tint);
    }

    private static DesignConfig.State activeThemeState() {
        DesignConfig.State st = new DesignConfig.State();
        st.applyThemeToTelegram = true;
        st.telegramThemeAccents = true;
        st.telegramThemeSurfaces = true;
        st.telegramThemeBubbles = true;
        return st;
    }

    @Test
    public void allFourMaterialsProduceDistinctTonalSurfacesInBothModes() {
        DesignConfig.State st = activeThemeState();
        for (boolean isDark : new boolean[]{false, true}) {
            Set<Integer> secondarySurfaces = new HashSet<>();
            for (SurfaceMaterial mat : SurfaceMaterial.values()) {
                ColorTokens tokens = makeTokens(mat, !isDark, 0xFF7C3AED, 0xFFEC4899);
                Integer sec = TelegramThemeEngine.resolveColorOverride(
                        "windowBackgroundGray", isDark ? 0xFF141820 : 0xFFF0F0F0, tokens, st, isDark);
                assertNotNull("Expected surface override for " + mat, sec);
                secondarySurfaces.add(sec);

                // Divider must remain subtle (never raw full-saturation accent) even when original is opaque
                Integer div = TelegramThemeEngine.resolveColorOverride(
                        "divider", isDark ? 0xFF282E3A : 0xFFD9D9D9, tokens, st, isDark);
                assertNotNull(div);
                assertNotEquals(tokens.accentBlue, div.intValue());
                assertEquals(0xFF, (div >>> 24) & 0xFF);
            }
            assertEquals("All 4 materials should produce distinct surfaces (isDark=" + isDark + ")",
                    4, secondarySurfaces.size());
        }
    }

    @Test
    public void smartActionBarAdaptsToModernLightAndClassicColoredHeaders() {
        DesignConfig.State st = activeThemeState();
        ColorTokens tokens = makeTokens(SurfaceMaterial.MATERIAL_YOU, true, 0xFFEAB308, 0xFFEA580C);

        // Modern white Day ActionBar -> gets light tonal surface
        Integer modernBar = TelegramThemeEngine.resolveColorOverride(
                "actionBarDefault", 0xFFFFFFFF, tokens, st, false);
        assertNotNull(modernBar);
        assertTrue("Modern white ActionBar should remain bright",
                ContrastGuard.relativeLuminance(modernBar) > 0.70);

        // Classic colored Telegram ActionBar (#517DA2, dark background with white icons/title) -> WCAG-safe accent
        Integer classicBar = TelegramThemeEngine.resolveColorOverride(
                "actionBarDefault", 0xFF517DA2, tokens, st, false);
        assertNotNull(classicBar);
        assertTrue("Classic colored ActionBar must stay WCAG >= 4.5 against white icons",
                ContrastGuard.contrastRatio(classicBar, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);

        // Classic white active tab text on colored ActionBar must NOT be darkened into unreadable contrast
        assertNull(TelegramThemeEngine.resolveColorOverride(
                "actionBarTabActiveText", 0xFFFFFFFF, tokens, st, false));

        // Modern Day blue active tab text IS recolored safely
        Integer dayTabText = TelegramThemeEngine.resolveColorOverride(
                "actionBarTabActiveText", 0xFF3390EC, tokens, st, false);
        assertNotNull(dayTabText);
    }

    @Test
    public void outgoingBubblesAdaptToPastelLightSaturatedLightAndDarkWithWcagContrast() {
        DesignConfig.State st = activeThemeState();

        // 1. Light Day pastel bubble (#E3F5D4) -> stays light pastel so black message text remains legible
        ColorTokens lightTokens = makeTokens(SurfaceMaterial.LIQUID_GLASS, true, 0xFF6D28D9, 0xFFDB2777);
        Integer pastelOut = TelegramThemeEngine.resolveColorOverride(
                "chat_outBubble", 0xFFE3F5D4, lightTokens, st, false);
        assertNotNull(pastelOut);
        assertTrue("Pastel outgoing bubble must keep high contrast for dark message text",
                ContrastGuard.contrastRatio(0xFF000000, pastelOut) >= 7.0);

        // 2. Light saturated outgoing bubble (white message text, e.g. #40A7E3) -> WCAG >= 4.5 against white
        Integer satOut = TelegramThemeEngine.resolveColorOverride(
                "chat_outBubble", 0xFF40A7E3, lightTokens, st, false);
        assertNotNull(satOut);
        assertTrue("Saturated light outgoing bubble must keep WCAG >= 4.5 against white text",
                ContrastGuard.contrastRatio(0xFFFFFFFF, satOut) >= ContrastGuard.MIN_TEXT_CONTRAST);

        // 3. Dark outgoing bubble (#2B5278, white text) -> WCAG >= 5.0 against white
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.NEON_AURORA, false, 0xFF38BDF8, 0xFFC084FC);
        Integer darkOut = TelegramThemeEngine.resolveColorOverride(
                "chat_outBubble", 0xFF2B5278, darkTokens, st, true);
        assertNotNull(darkOut);
        assertTrue("Dark outgoing bubble must keep WCAG >= 5.0 against white text",
                ContrastGuard.contrastRatio(0xFFFFFFFF, darkOut) >= 5.0);
    }

    @Test
    public void amoledBlackComposesWithActiveThemeAccentsAndBubbles() {
        DesignConfig.State st = activeThemeState();
        st.amoledBlackTelegram = true;
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.MATERIAL_YOU, false, 0xFFA855F7, 0xFFEC4899);

        // Surfaces become Pure AMOLED Black
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_PURE_BLACK),
                TelegramThemeEngine.resolveColorOverride("windowBackgroundWhite", 0xFF1C242F, darkTokens, st, true));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_PURE_BLACK),
                TelegramThemeEngine.resolveColorOverride("actionBarDefault", 0xFF212D3B, darkTokens, st, true));

        // Accents & FAB stay vivid instead of turning black
        Integer fab = TelegramThemeEngine.resolveColorOverride(
                "chats_actionBackground", 0xFF5288C1, darkTokens, st, true);
        assertNotNull(fab);
        assertEquals(darkTokens.accentBlue, fab.intValue());

        // Reply line keeps accent color in combined mode
        Integer replyLine = TelegramThemeEngine.resolveColorOverride(
                "chat_replyPanelLine", 0xFF5288C1, darkTokens, st, true);
        assertNotNull(replyLine);
        assertNotEquals(TelegramThemeEngine.COLOR_AMOLED_ELEVATED, replyLine.intValue());

        // Bubbles still harmonize cleanly on top of AMOLED black
        Integer inBubble = TelegramThemeEngine.resolveColorOverride(
                "chat_inBubble", 0xFF182533, darkTokens, st, true);
        assertEquals(Integer.valueOf(0xFF151820), inBubble);
    }

    @Test
    public void guardsProtectTransparentPopupSubmenuAndDisabledStates() {
        DesignConfig.State st = activeThemeState();
        ColorTokens tokens = makeTokens(SurfaceMaterial.CLEAN, false, 0xFF38BDF8, 0xFF818CF8);

        assertNull(TelegramThemeEngine.resolveColorOverride("windowBackgroundWhite", 0x001C242F, tokens, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuBackground", 0xFF1F2A36, tokens, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("dialogPopupBackground", 0xFF1F2A36, tokens, st, true));

        st.applyThemeToTelegram = false;
        st.amoledBlackTelegram = false;
        assertFalse(TelegramThemeEngine.isAnyTelegramThemeActive(st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("windowBackgroundWhite", 0xFF1C242F, tokens, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("chats_actionBackground", 0xFF5288C1, tokens, st, true));
    }

    @Test
    public void buildAtThemeContentGeneratesValidNativeTelegramThemeLines() {
        DesignConfig.State cfg = activeThemeState();
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.NEON_AURORA, false, 0xFFA855F7, 0xFFEC4899);
        String darkDoc = TelegramThemeEngine.buildAtThemeContent("Sakura Glow", darkTokens, cfg, true);

        assertTrue(darkDoc.startsWith("# TeleVip Next Native Theme Export\n"));
        assertTrue(darkDoc.contains("# Name: Sakura Glow\n"));
        assertTrue(darkDoc.contains("# Mode: Dark | Material: neon_aurora\n"));
        assertTrue(darkDoc.contains("windowBackgroundWhite="));
        assertTrue(darkDoc.contains("chats_actionBackground="));
        assertTrue(darkDoc.contains("chat_outBubble="));
        assertTrue(darkDoc.contains("chat_outBubbleGradient="));
        assertTrue(darkDoc.contains("chat_inBubble="));
        assertTrue(darkDoc.contains("chat_wallpaper="));
        assertTrue(darkDoc.contains("chat_wallpaper_gradient_to3="));

        // Verify every non-comment line is valid key=signedInt format
        int entries = 0;
        for (String line : darkDoc.split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            assertTrue("Expected key=value format: " + line, eq > 0);
            Integer.parseInt(line.substring(eq + 1));
            entries++;
        }
        assertTrue("Expected at least 65 native .attheme entries, got " + entries, entries >= 65);
    }

    @Test
    public void telegram134GlassKeysAndChatWallpaperGradientResolveCleanly() {
        DesignConfig.State st = activeThemeState();
        ColorTokens lightTokens = makeTokens(SurfaceMaterial.LIQUID_GLASS, true, 0xFF7C3AED, 0xFFEC4899);

        // Telegram 13.4+ floating glass nav & search keys keep exact alpha while recoloring
        Integer glassTabs = TelegramThemeEngine.resolveColorOverride(
                "glass_targetMainTabs", 0xD8FFFFFF, lightTokens, st, false);
        assertNotNull(glassTabs);
        assertEquals(0xD8, (glassTabs >>> 24) & 0xFF);
        assertNotEquals(0xD8FFFFFF, glassTabs.intValue());

        Integer glassSelText = TelegramThemeEngine.resolveColorOverride(
                "glass_tabSelectedText", 0xFF007AFF, lightTokens, st, false);
        assertNotNull(glassSelText);

        Integer outGrad = TelegramThemeEngine.resolveColorOverride(
                "chat_outBubbleGradient", 0xFFE3F5D4, lightTokens, st, false);
        assertNotNull(outGrad);

        // ChatWallpaperEngine resolves 4 distinct-feel stops for Light, Dark, and AMOLED
        int[] lightWp = ChatWallpaperEngine.resolveGradientColors(lightTokens, false, false);
        assertEquals(4, lightWp.length);
        assertTrue(ContrastGuard.relativeLuminance(lightWp[0]) > 0.55);

        ColorTokens darkTokens = makeTokens(SurfaceMaterial.NEON_AURORA, false, 0xFFA855F7, 0xFFEC4899);
        int[] darkWp = ChatWallpaperEngine.resolveGradientColors(darkTokens, true, false);
        assertEquals(4, darkWp.length);
        assertTrue(ContrastGuard.relativeLuminance(darkWp[0]) < 0.15);

        int[] amoledWp = ChatWallpaperEngine.resolveGradientColors(darkTokens, true, true);
        assertEquals(4, amoledWp.length);
        assertTrue(ContrastGuard.relativeLuminance(amoledWp[1]) < 0.01);
    }
}
