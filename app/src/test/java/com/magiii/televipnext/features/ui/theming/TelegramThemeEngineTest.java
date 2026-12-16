package com.magiii.televipnext.features.ui.theming;

import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperRenderer;

public class TelegramThemeEngineTest {

    private static ColorTokens makeTokens(SurfaceMaterial material, boolean light, int accent, int secondary) {
        int tint = light ? 0xFFF2F6FC : 0xFF0E1320;
        return PaletteEngine.synthesizeTokens(
                material,
                MaterialSpec.of(material),
                AtmospherePacks.NONE,
                true,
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
        ColorTokens lightTokens = makeTokens(SurfaceMaterial.FROSTED_GLASS, true, 0xFF6D28D9, 0xFFDB2777);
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
    public void telegram134GlassKeysAndChatWallpaperGradientResolveCleanly() {
        DesignConfig.State st = activeThemeState();
        ColorTokens lightTokens = makeTokens(SurfaceMaterial.FROSTED_GLASS, true, 0xFF7C3AED, 0xFFEC4899);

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

        // WallpaperRenderer resolves 4 distinct-feel stops for Light, Dark, and AMOLED
        int[] lightWp = WallpaperRenderer.resolveGradientColors(lightTokens, false, false);
        assertEquals(4, lightWp.length);
        assertTrue(ContrastGuard.relativeLuminance(lightWp[0]) > 0.55);

        ColorTokens darkTokens = makeTokens(SurfaceMaterial.NEON_AURORA, false, 0xFFA855F7, 0xFFEC4899);
        int[] darkWp = WallpaperRenderer.resolveGradientColors(darkTokens, true, false);
        assertEquals(4, darkWp.length);
        assertTrue(ContrastGuard.relativeLuminance(darkWp[0]) < 0.15);

        int[] amoledWp = WallpaperRenderer.resolveGradientColors(darkTokens, true, true);
        assertEquals(4, amoledWp.length);
        assertTrue(ContrastGuard.relativeLuminance(amoledWp[1]) < 0.01);
    }

    @Test
    public void lightMeshGradientStaysLuminousAndOpaqueWithDarkMaterialYouAccents() {
        ColorTokens darkOliveMonet = makeTokens(SurfaceMaterial.MATERIAL_YOU, true, 0xFF6A5F00, 0xFF606144);
        int[] stops = WallpaperRenderer.resolveGradientColors(darkOliveMonet, false, false);
        assertEquals(4, stops.length);
        for (int stop : stops) {
            assertEquals("Light gradient stops must be opaque", 0xFF, ContrastGuard.alpha(stop));
            assertTrue("Light gradient stops must stay bright", ContrastGuard.relativeLuminance(stop) > 0.72);
        }

        int[] orbs = WallpaperRenderer.resolveMeshOrbColors(stops, darkOliveMonet, false, false);
        assertEquals(3, orbs.length);
        int topRight = ContrastGuard.compositeOver(orbs[0], stops[0]);
        int botLeft = ContrastGuard.compositeOver(orbs[1], stops[2]);
        int center = ContrastGuard.compositeOver(orbs[2], stops[1]);
        assertTrue("Top-right orb must not darken light Material You wallpaper",
                ContrastGuard.relativeLuminance(topRight) > 0.72);
        assertTrue("Bottom-left orb must not darken light Material You wallpaper",
                ContrastGuard.relativeLuminance(botLeft) > 0.72);
        assertTrue("Center orb must stay luminous in light mode",
                ContrastGuard.relativeLuminance(center) > 0.75);

        // Frosted Glass Light banner surface must also strip alpha from translucent glowPrimary
        ColorTokens frostedLight = makeTokens(SurfaceMaterial.FROSTED_GLASS, true, 0xFF007AFF, 0xFF5856D6);
        DesignConfig.State st = activeThemeState();
        int bannerBg = TelegramThemeEngine.resolveSettingsBannerSurfaceColor(st, frostedLight, true);
        assertEquals("Frosted Glass banner surface must be opaque", 0xFF, ContrastGuard.alpha(bannerBg));
    }

    @Test
    public void darkModeWcagFixesPreserveUnreadFolderPillActiveTabIconAndWhiteGlyphAccents() {
        DesignConfig.State st = activeThemeState();
        // Bright Emerald dark accent (#34D399) previously failed WCAG against white glyphs on profile/voice buttons
        ColorTokens darkEmerald = makeTokens(SurfaceMaterial.CLEAN, false, 0xFF34D399, 0xFF10B981);

        // 1. Folder unread inactive pill must NOT be overwritten to dark navy surface
        assertNull(TelegramThemeEngine.resolveColorOverride(
                "chats_tabUnreadUnactiveBackground", 0xFF4E5B6B, darkEmerald, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride(
                "chats_tabUnreadUnactiveBackground", 0xFFC5C9CC, makeTokens(SurfaceMaterial.CLEAN, true, 0xFF059669, 0xFF10B981), st, false));

        // 2. Telegram 13.4+ glass_tabSelected is the opaque active bottom-bar icon tint (NOT 18% wash!)
        Integer tabIconDark = TelegramThemeEngine.resolveColorOverride(
                "glass_tabSelected", 0xFF5FA8F5, darkEmerald, st, true);
        assertNotNull(tabIconDark);
        assertEquals(0xFF, (tabIconDark >>> 24) & 0xFF);
        assertTrue("Active dark bottom-bar icon must remain clearly legible on dark nav bar",
                ContrastGuard.contrastRatio(tabIconDark, 0xFF141820) >= ContrastGuard.MIN_TEXT_CONTRAST);

        ColorTokens lightEmerald = makeTokens(SurfaceMaterial.FROSTED_GLASS, true, 0xFF059669, 0xFF10B981);
        Integer tabIconLight = TelegramThemeEngine.resolveColorOverride(
                "glass_tabSelected", 0xFF007AFF, lightEmerald, st, false);
        assertNotNull(tabIconLight);
        assertEquals(0xFF, (tabIconLight >>> 24) & 0xFF);
        assertTrue("Active light bottom-bar icon must remain clearly legible on light nav bar",
                ContrastGuard.contrastRatio(tabIconLight, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);

        // 3. White-glyph accent buttons (profile action & voice button) must satisfy WCAG >= 4.5 against white
        Integer profileActionBg = TelegramThemeEngine.resolveColorOverride(
                "profile_actionBackground", 0xFF34D399, darkEmerald, st, true);
        assertNotNull(profileActionBg);
        assertTrue("profile_actionBackground must satisfy WCAG >= 4.5 against white icons, got "
                        + ContrastGuard.contrastRatio(profileActionBg, 0xFFFFFFFF),
                ContrastGuard.contrastRatio(profileActionBg, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);

        Integer voiceBtnBg = TelegramThemeEngine.resolveColorOverride(
                "chat_messagePanelVoiceBackground", 0xFF34D399, darkEmerald, st, true);
        assertNotNull(voiceBtnBg);
        assertTrue("chat_messagePanelVoiceBackground must satisfy WCAG >= 4.5 against white mic icon",
                ContrastGuard.contrastRatio(voiceBtnBg, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);

        assertEquals(Integer.valueOf(0xFFFFFFFF), TelegramThemeEngine.resolveColorOverride(
                "profile_actionIcon", 0xFFFFFFFF, darkEmerald, st, true));

        // 4. Telegram Settings avatar camera FAB (d0a.K) uses featuredStickers_addButton with white icon
        Integer settingsCamBg = TelegramThemeEngine.resolveColorOverride(
                "featuredStickers_addButton", 0xFF34D399, darkEmerald, st, true);
        assertNotNull(settingsCamBg);
        assertTrue("featuredStickers_addButton must satisfy WCAG >= 4.5 against white camera glyph, got "
                        + ContrastGuard.contrastRatio(settingsCamBg, 0xFFFFFFFF),
                ContrastGuard.contrastRatio(settingsCamBg, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);

        // 5. DialogsActivity "You:" / sender prefix (chats_nameMessage) recolors in Light mode
        Integer nameMsg = TelegramThemeEngine.resolveColorOverride(
                "chats_nameMessage", 0xFF3390EC, lightEmerald, st, false);
        assertNotNull(nameMsg);
        assertTrue(ContrastGuard.contrastRatio(nameMsg, 0xFFFFFFFF) >= ContrastGuard.MIN_TEXT_CONTRAST);
    }

    @Test
    public void resourcesProviderGuardProtectsDarkOverlaysInLightModeAndLightOverlaysInDarkMode() {
        // Explicit dark ResourcesProvider (PhotoViewer / Stories) while active theme is Light:
        // must skip BOTH dark surfaces AND bright-on-dark accent text!
        assertTrue(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFF141820, 0xFFF2F6FC, false, Boolean.TRUE));
        assertTrue(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFF64B5F6, 0xFF047857, false, Boolean.TRUE));

        // Unknown ResourcesProvider in Light mode still guards dark surface -> light replacement
        assertTrue(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFF141820, 0xFFF2F6FC, false, null));

        // Explicit Light ResourcesProvider in Light mode allows normal Light recoloring
        assertFalse(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFFFFFFFF, 0xFFF2F6FC, false, Boolean.FALSE));
        assertFalse(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFF007AFF, 0xFF047857, false, Boolean.FALSE));

        // Explicit Light ResourcesProvider while active theme is Dark -> skip!
        assertTrue(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFFFFFFFF, 0xFF0E1320, true, Boolean.FALSE));
        // Explicit Dark ResourcesProvider while active theme is Dark -> allow!
        assertFalse(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFF1C242F, 0xFF0E1320, true, Boolean.TRUE));
    }

    @Test
    public void settingsBannerSurfaceColorAdaptsToAmoledTonalAndNativeDarkCards() {
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.CLEAN, false, 0xFF38BDF8, 0xFF818CF8);
        DesignConfig.State amoledOnly = new DesignConfig.State();
        amoledOnly.applyThemeToTelegram = false;
        amoledOnly.amoledBlackTelegram = true;
        assertEquals(TelegramThemeEngine.COLOR_PURE_BLACK,
                TelegramThemeEngine.resolveSettingsBannerSurfaceColor(amoledOnly, darkTokens, false));

        DesignConfig.State nativeDark = new DesignConfig.State();
        nativeDark.applyThemeToTelegram = false;
        nativeDark.amoledBlackTelegram = false;
        int nativeCard = TelegramThemeEngine.resolveSettingsBannerSurfaceColor(nativeDark, darkTokens, false);
        assertTrue("Native dark card fallback must stay dark", ContrastGuard.relativeLuminance(nativeCard) < 0.08);

        DesignConfig.State themed = activeThemeState();
        int themedCard = TelegramThemeEngine.resolveSettingsBannerSurfaceColor(themed, darkTokens, false);
        assertNotEquals(TelegramThemeEngine.COLOR_PURE_BLACK, themedCard);
        assertTrue("Themed dark banner card must stay a dark tonal surface",
                ContrastGuard.relativeLuminance(themedCard) < 0.15);
    }

    @Test
    public void amoledOnlyModePreservesFabAndReplyAccentContrast() {
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.CLEAN, false, 0xFF38BDF8, 0xFF818CF8);
        DesignConfig.State amoledOnly = new DesignConfig.State();
        amoledOnly.applyThemeToTelegram = false;
        amoledOnly.amoledBlackTelegram = true;

        assertNull(TelegramThemeEngine.resolveColorOverride(
                "chats_actionBackground", 0xFF3390EC, darkTokens, amoledOnly, true));
        assertNull(TelegramThemeEngine.resolveColorOverride(
                "profile_actionBackground", 0xFF3390EC, darkTokens, amoledOnly, true));
        assertNull(TelegramThemeEngine.resolveColorOverride(
                "featuredStickers_addButtonPressed", 0xFF3390EC, darkTokens, amoledOnly, true));
        assertNull(TelegramThemeEngine.resolveColorOverride(
                "chat_replyPanelLine", 0xFF3390EC, darkTokens, amoledOnly, true));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_PURE_BLACK),
                TelegramThemeEngine.resolveColorOverride("dialogSearchBackground", 0xFF1F2A36, darkTokens, amoledOnly, true));
    }

    @Test
    public void colorAndWallpaperSignaturesTrackActiveFlags() {
        DesignConfig.State off = new DesignConfig.State();
        off.applyThemeToTelegram = false;
        off.amoledBlackTelegram = false;
        off.material = "clean";
        String offSig1 = TelegramThemeEngine.buildColorThemeSignature(off);
        assertEquals("off", offSig1);
        off.material = "neon_aurora";
        off.atmosphereMode = "pack";
        off.atmosphereTintUi = true;
        assertEquals(offSig1, TelegramThemeEngine.buildColorThemeSignature(off));

        DesignConfig.State on = activeThemeState();
        String sigUntinted = TelegramThemeEngine.buildColorThemeSignature(on);
        on.atmosphereTintUi = true;
        assertNotEquals(sigUntinted, TelegramThemeEngine.buildColorThemeSignature(on));

        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(off));
        off.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_GRADIENT;
        assertNotEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(off));
    }
}
