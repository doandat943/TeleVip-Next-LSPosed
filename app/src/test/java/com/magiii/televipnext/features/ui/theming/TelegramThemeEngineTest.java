package com.magiii.televipnext.features.ui.theming;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.AccentColor;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperConfig;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperRenderer;

public class TelegramThemeEngineTest {

    private static ColorTokens makeTokens(SurfaceMaterial material, boolean light, int accent, int secondary) {
        int tint = light ? 0xFFF2F6FC : 0xFF0E1320;
        return PaletteEngine.synthesizeTokens(
                material,
                AccentColor.AURORA,
                MaterialSpec.of(material),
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
            assertEquals("All " + SurfaceMaterial.values().length + " materials should produce distinct surfaces (isDark=" + isDark + ")",
                    SurfaceMaterial.values().length, secondarySurfaces.size());
        }

        // Neutral and tinted modes also produce 6 distinct surfaces and respond to backgroundTint
        for (String tintMode : new String[]{DesignConfig.BG_TINT_NEUTRAL, DesignConfig.BG_TINT_TINTED}) {
            for (boolean isDark : new boolean[]{false, true}) {
                Set<Integer> secs = new HashSet<>();
                for (SurfaceMaterial mat : SurfaceMaterial.values()) {
                    ColorTokens tokens = PaletteEngine.synthesizeTokens(
                            mat, AccentColor.AURORA, MaterialSpec.of(mat), !isDark,
                            0xFF7C3AED, 0xFFEC4899, isDark ? 0xFF0E1320 : 0xFFF2F6FC, tintMode);
                    Integer sec = TelegramThemeEngine.resolveColorOverride(
                            "windowBackgroundGray", isDark ? 0xFF141820 : 0xFFF0F0F0, tokens, st, isDark);
                    assertNotNull("Expected surface override for " + mat + " mode=" + tintMode, sec);
                    secs.add(sec);
                }
                assertEquals("All 6 materials distinct for mode=" + tintMode + " isDark=" + isDark,
                        SurfaceMaterial.values().length, secs.size());
            }
        }
        DesignConfig.State sigState = activeThemeState();
        sigState.backgroundTint = DesignConfig.BG_TINT_NEUTRAL;
        String neutralSig = TelegramThemeEngine.buildPaletteAndMaterialSignature(sigState);
        sigState.backgroundTint = DesignConfig.BG_TINT_TINTED;
        assertNotEquals(neutralSig, TelegramThemeEngine.buildPaletteAndMaterialSignature(sigState));
    }

    @Test
    public void smartActionBarAdaptsToModernLightAndClassicColoredHeaders() {
        DesignConfig.State st = activeThemeState();
        ColorTokens tokens = makeTokens(SurfaceMaterial.CLEAN_2, true, 0xFFEAB308, 0xFFEA580C);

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
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.FROSTED_GLASS, false, 0xFF38BDF8, 0xFFC084FC);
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
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.CLEAN_2, false, 0xFFA855F7, 0xFFEC4899);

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
        assertEquals(Integer.valueOf(ContrastGuard.withAlpha(tokens.surfaceElevated, 0xFF)),
                TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuBackground", 0xFF1F2A36, tokens, st, true));
        assertEquals(Integer.valueOf(ContrastGuard.withAlpha(tokens.surfaceElevated, 0xD8)),
                TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuBackground", 0xD81F2A36, tokens, st, true));
        assertEquals(Integer.valueOf(ContrastGuard.withAlpha(tokens.surfaceDivider, 0xFF)),
                TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuSeparator", 0xFF2B3746, tokens, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuItem", 0xFFFFFFFF, tokens, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuItemIcon", 0xFFFFFFFF, tokens, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("dialogPopupBackground", 0xFF1F2A36, tokens, st, true));

        st.applyThemeToTelegram = false;
        st.amoledBlackTelegram = false;
        assertFalse(TelegramThemeEngine.isAnyTelegramThemeActive(st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("windowBackgroundWhite", 0xFF1C242F, tokens, st, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuBackground", 0xFF1F2A36, tokens, st, true));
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

        ColorTokens darkTokens = makeTokens(SurfaceMaterial.FROSTED_GLASS, false, 0xFFA855F7, 0xFFEC4899);
        int[] darkWp = WallpaperRenderer.resolveGradientColors(darkTokens, true, false);
        assertEquals(4, darkWp.length);
        assertTrue(ContrastGuard.relativeLuminance(darkWp[0]) < 0.15);

        int[] amoledWp = WallpaperRenderer.resolveGradientColors(darkTokens, true, true);
        assertEquals(4, amoledWp.length);
        assertTrue(ContrastGuard.relativeLuminance(amoledWp[1]) < 0.01);
    }

    @Test
    public void lightGradientStopsAndBannerSurfacesStayOpaqueAndLuminousWithDarkAccents() {
        ColorTokens darkOliveMonet = makeTokens(SurfaceMaterial.CLEAN_2, true, 0xFF6A5F00, 0xFF606144);
        int[] stops = WallpaperRenderer.resolveGradientColors(darkOliveMonet, false, false);
        assertEquals(4, stops.length);
        for (int stop : stops) {
            assertEquals("Light gradient stops must be opaque", 0xFF, ContrastGuard.alpha(stop));
            assertTrue("Light gradient stops must stay bright", ContrastGuard.relativeLuminance(stop) > 0.72);
        }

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
        // Explicit Dark ResourcesProvider allows bright Dark-mode accents (e.g. #4ADE80 replacing #3390EC)
        assertFalse(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFF3390EC, 0xFF4ADE80, true, Boolean.TRUE));
        // Explicit Light ResourcesProvider allows dark Light-mode accents (e.g. #6A5F00 replacing #64B5F6)
        assertFalse(TelegramThemeEngine.shouldSkipResourcesProviderOverride(
                0xFF64B5F6, 0xFF6A5F00, false, Boolean.FALSE));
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
        off.material = "frosted_glass";
        off.accentColor = AccentColor.AURORA.slug;
        off.atmosphereMode = "pack";
        assertEquals(offSig1, TelegramThemeEngine.buildColorThemeSignature(off));

        DesignConfig.State on = activeThemeState();
        on.accentColor = AccentColor.BLUE.slug;
        String sigBlue = TelegramThemeEngine.buildColorThemeSignature(on);
        on.accentColor = AccentColor.EMERALD.slug;
        assertNotEquals(sigBlue, TelegramThemeEngine.buildColorThemeSignature(on));
        on.accentColor = AccentColor.ATMOSPHERE.slug;
        String sigAtmBlueFallback = TelegramThemeEngine.buildColorThemeSignature(on);
        assertNotEquals(sigBlue, sigAtmBlueFallback);
        on.fallbackAccentColor = AccentColor.ROSE.slug;
        assertNotEquals(sigAtmBlueFallback, TelegramThemeEngine.buildColorThemeSignature(on));

        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(off));
        off.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_GRADIENT;
        assertNotEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(off));

        // Master applyThemeToTelegram=true with all 3 sub-toggles disabled behaves identically to off/amoled
        DesignConfig.State emptySub = new DesignConfig.State();
        emptySub.applyThemeToTelegram = true;
        emptySub.telegramThemeAccents = false;
        emptySub.telegramThemeSurfaces = false;
        emptySub.telegramThemeBubbles = false;
        assertEquals("off", TelegramThemeEngine.buildColorThemeSignature(emptySub));
        emptySub.amoledBlackTelegram = true;
        assertEquals("amoled", TelegramThemeEngine.buildColorThemeSignature(emptySub));

        // Pattern chat wallpaper tracks applyAtmosphereToTelegram
        DesignConfig.State pat = new DesignConfig.State();
        pat.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_PATTERN;
        pat.applyAtmosphereToTelegram = false;
        String patOff = TelegramThemeEngine.buildChatWallpaperSignature(pat);
        pat.applyAtmosphereToTelegram = true;
        assertNotEquals(patOff, TelegramThemeEngine.buildChatWallpaperSignature(pat));

        // Telegram default mode with Atmosphere scenic backdrop active tracks pack, backdrop toggle, and AMOLED
        DesignConfig.State atmBg = new DesignConfig.State();
        atmBg.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
        atmBg.telegramChatWallpaperBlur = 0;
        atmBg.applyAtmosphereToTelegram = true;
        atmBg.applyAtmosphereChatBg = true;
        atmBg.atmosphereBackdrop = true;
        atmBg.atmosphereMode = "pack";
        atmBg.atmospherePackId = "new_year_fireworks";
        String atmSig1 = TelegramThemeEngine.buildChatWallpaperSignature(atmBg);
        assertNotEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, atmSig1);
        atmBg.atmospherePackId = "christmas";
        assertNotEquals(atmSig1, TelegramThemeEngine.buildChatWallpaperSignature(atmBg));
        atmBg.atmospherePackId = "new_year_fireworks";
        atmBg.amoledBlackTelegram = true;
        assertNotEquals(atmSig1, TelegramThemeEngine.buildChatWallpaperSignature(atmBg));
        atmBg.amoledBlackTelegram = false;
        atmBg.atmosphereBackdrop = false;
        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(atmBg));

        // Per-chat wallpaper overrides prevent short-circuiting to bare "telegram" signature
        ChatWallpaperConfig.resetForTests();
        ChatWallpaperConfig.setTestStorage(new JsonConfigStore.InMemoryStorage());
        try {
            ChatWallpaperConfig.setOverride(0, 12345L, DesignConfig.WALLPAPER_MODE_GRADIENT);
            DesignConfig.State tgGlobal = new DesignConfig.State();
            tgGlobal.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
            assertNotEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(tgGlobal));
        } finally {
            ChatWallpaperConfig.resetForTests();
        }
    }

    @Test
    public void problematicNativeKeysStayUntouchedAndDialogCardsKeepHierarchy() {
        DesignConfig.State st = activeThemeState();
        st.amoledBlackTelegram = true;
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.CLEAN_2, false, 0xFF38BDF8, 0xFF818CF8);
        ColorTokens lightOlive = makeTokens(SurfaceMaterial.CLEAN_2, true, 0xFF6A5F00, 0xFF606144);

        String[] untouchedKeys = {
                "chats_pinnedOverlay",
                "windowBackgroundUnchecked",
                "listSelectorSDK21",
                "switchTrackBlueThumbChecked",
                "chat_outFileBackground",
                "chat_outLoader"
        };
        for (String key : untouchedKeys) {
            assertNull("Expected " + key + " to stay untouched in Dark/AMOLED",
                    TelegramThemeEngine.resolveColorOverride(key, 0xFF3390EC, darkTokens, st, true));
            assertNull("Expected " + key + " to stay untouched in Light",
                    TelegramThemeEngine.resolveColorOverride(key, 0xFF3390EC, lightOlive, st, false));
        }

        // dialogBackground (elevated) and dialogBackgroundGray (secondary) remain distinct in both modes
        st.amoledBlackTelegram = false;
        Integer lightDialogBg = TelegramThemeEngine.resolveColorOverride("dialogBackground", 0xFFFFFFFF, lightOlive, st, false);
        Integer lightDialogGray = TelegramThemeEngine.resolveColorOverride("dialogBackgroundGray", 0xFFF2F4F8, lightOlive, st, false);
        assertNotNull(lightDialogBg);
        assertNotNull(lightDialogGray);
        assertNotEquals("Dialog card and gray backdrop must stay distinct in Light mode", lightDialogBg, lightDialogGray);

        Integer darkDialogBg = TelegramThemeEngine.resolveColorOverride("dialogBackground", 0xFF1F2A36, darkTokens, st, true);
        Integer darkDialogGray = TelegramThemeEngine.resolveColorOverride("dialogBackgroundGray", 0xFF141820, darkTokens, st, true);
        assertNotNull(darkDialogBg);
        assertNotNull(darkDialogGray);
        assertNotEquals("Dialog card and gray backdrop must stay distinct in Dark mode", darkDialogBg, darkDialogGray);

        // Dark olive Monet accent stays luminous on Light Material You surfaces & pastel bubbles
        assertTrue("Light Material You secondary surface must not turn muddy",
                ContrastGuard.relativeLuminance(lightDialogGray) > 0.72);
        Integer pastelBubble = TelegramThemeEngine.resolveColorOverride("chat_outBubble", 0xFFE3F5D4, lightOlive, st, false);
        assertNotNull(pastelBubble);
        assertTrue("Light pastel bubble with dark olive accent must remain bright",
                ContrastGuard.relativeLuminance(pastelBubble) > 0.75);
        assertTrue(ContrastGuard.contrastRatio(0xFF000000, pastelBubble) >= 12.0);
    }

    @Test
    public void wallpaperEngineIsDecoupledFromSurfaceMaterial() {
        // Mesh gradient palette depends strictly on AccentColor + Light/Dark/AMOLED, never SurfaceMaterial
        for (boolean isDark : new boolean[]{false, true}) {
            for (boolean amoled : isDark ? new boolean[]{false, true} : new boolean[]{false}) {
                int[] cleanStops = WallpaperRenderer.resolveGradientColors(
                        makeTokens(SurfaceMaterial.CLEAN, !isDark, 0xFF7C3AED, 0xFFEC4899), isDark, amoled);
                for (SurfaceMaterial mat : SurfaceMaterial.values()) {
                    int[] matStops = WallpaperRenderer.resolveGradientColors(
                            makeTokens(mat, !isDark, 0xFF7C3AED, 0xFFEC4899), isDark, amoled);
                    for (int i = 0; i < cleanStops.length; i++) {
                        assertEquals(cleanStops[i], matStops[i]);
                    }
                }
            }
        }

        // Chat wallpaper signature ignores SurfaceMaterial changes while tracking AccentColor
        DesignConfig.State st = new DesignConfig.State();
        st.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_GRADIENT;
        st.accentColor = AccentColor.BLUE.slug;
        st.material = SurfaceMaterial.CLEAN.slug;
        String baseSig = TelegramThemeEngine.buildChatWallpaperSignature(st);
        for (SurfaceMaterial mat : SurfaceMaterial.values()) {
            st.material = mat.slug;
            assertEquals(baseSig, TelegramThemeEngine.buildChatWallpaperSignature(st));
        }

        st.accentColor = AccentColor.ROSE.slug;
        assertNotEquals(baseSig, TelegramThemeEngine.buildChatWallpaperSignature(st));

        // Chat Blur tracks Telegram native wallpaper too (0 -> bare "telegram", >0 -> distinct signature)
        DesignConfig.State tgBlur = new DesignConfig.State();
        tgBlur.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
        tgBlur.telegramChatWallpaperBlur = 0;
        assertEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(tgBlur));
        tgBlur.telegramChatWallpaperBlur = 12;
        assertNotEquals(DesignConfig.WALLPAPER_MODE_TELEGRAM, TelegramThemeEngine.buildChatWallpaperSignature(tgBlur));
    }

    @Test
    public void actionBarDefaultSearchTextColorIsNeverOverriddenToPureBlack() {
        DesignConfig.State st = activeThemeState();
        st.amoledBlackTelegram = true;
        ColorTokens darkTokens = makeTokens(SurfaceMaterial.CLEAN_2, false, 0xFF38BDF8, 0xFFC084FC);
        // actionBarDefaultSearch is a TextView text color key (not a background surface)
        assertNull("actionBarDefaultSearch must never be recolored to AMOLED pure black",
                TelegramThemeEngine.resolveColorOverride(
                        "actionBarDefaultSearch", 0xFFFFFFFF, darkTokens, st, true));
        assertNull("actionBarDefaultSearch must not be recolored as an ActionBar surface in light mode",
                TelegramThemeEngine.resolveColorOverride(
                        "actionBarDefaultSearch", 0xFF222222,
                        makeTokens(SurfaceMaterial.CLEAN, true, 0xFF3390EC, 0xFF0EA5E9), st, false));
    }

    @Test
    public void detachedThemeBindWalkSelectionSkipsAttachedAndAlreadyWalkedAncestors() {
        Object mainTabsRoot = new Object();
        Object viewPager = new Object();
        Object activeSettingsTab = new Object();
        Object detachedChatsTab = new Object();

        Map<Object, Object> parents = new HashMap<>();
        parents.put(viewPager, mainTabsRoot);
        parents.put(activeSettingsTab, viewPager);
        // detachedChatsTab has no parent (detached from ViewPagerFixed when switching to Settings tab)

        IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>();

        // Attached roots are already refreshed by Telegram's ThemeBind.updateAll(null, true)
        assertFalse(TelegramThemeEngine.shouldWalkDetachedNode(true, mainTabsRoot, parents::get, visited));
        assertFalse(TelegramThemeEngine.shouldWalkDetachedNode(false, null, parents::get, visited));

        // Detached MainTabsActivity root must be walked once, then skipped on repeat
        assertTrue(TelegramThemeEngine.shouldWalkDetachedNode(false, mainTabsRoot, parents::get, visited));
        visited.put(mainTabsRoot, Boolean.TRUE);
        assertFalse(TelegramThemeEngine.shouldWalkDetachedNode(false, mainTabsRoot, parents::get, visited));

        // Active Settings tab is inside already-walked MainTabsActivity root -> skip duplicate walk
        assertFalse(TelegramThemeEngine.shouldWalkDetachedNode(false, activeSettingsTab, parents::get, visited));

        // Inactive Chats tab (DialogsActivity$ContentView) was detached from ViewPagerFixed -> MUST walk
        assertTrue(TelegramThemeEngine.shouldWalkDetachedNode(false, detachedChatsTab, parents::get, visited));
        visited.put(detachedChatsTab, Boolean.TRUE);
        assertFalse(TelegramThemeEngine.shouldWalkDetachedNode(false, detachedChatsTab, parents::get, visited));

        // Standalone BaseFragment#onThemeColorsChanged outside ActionBarLayout pass (visited == null)
        assertTrue(TelegramThemeEngine.shouldWalkDetachedNode(false, detachedChatsTab, parents::get, null));
        assertFalse(TelegramThemeEngine.shouldWalkDetachedNode(true, detachedChatsTab, parents::get, null));
    }

    @Test
    public void dynamicOverrideCacheMatchesDirectResolverAndCachesNullSentinel() {
        DesignConfig.State st = activeThemeState();
        ColorTokens tokens = makeTokens(SurfaceMaterial.CLEAN_2, true, 0xFF2563EB, 0xFF0EA5E9);
        TelegramThemeEngine.ActiveThemeSnapshot snap = TelegramThemeEngine.createSnapshotForTest(tokens, st, false);

        Integer directModernBar = TelegramThemeEngine.resolveColorOverride(
                "actionBarDefault", 0xFFFFFFFF, tokens, st, false);
        Integer cachedFirst = TelegramThemeEngine.resolveCachedDynamicOverride(
                snap, 10, "actionBarDefault", 0xFFFFFFFF);
        Integer cachedSecond = TelegramThemeEngine.resolveCachedDynamicOverride(
                snap, 10, "actionBarDefault", 0xFFFFFFFF);
        assertNotNull(directModernBar);
        assertEquals(directModernBar, cachedFirst);
        assertEquals(directModernBar, cachedSecond);

        // Classic white active tab text on colored ActionBar returns null (cached via sentinel)
        assertNull(TelegramThemeEngine.resolveCachedDynamicOverride(
                snap, 11, "actionBarTabActiveText", 0xFFFFFFFF));
        assertNull(TelegramThemeEngine.resolveCachedDynamicOverride(
                snap, 11, "actionBarTabActiveText", 0xFFFFFFFF));
        assertEquals(2, snap.dynamicOverrideCache.size());

        // Distinct original color produces distinct cache entry
        Integer dayTabText = TelegramThemeEngine.resolveColorOverride(
                "actionBarTabActiveText", 0xFF3390EC, tokens, st, false);
        assertEquals(dayTabText, TelegramThemeEngine.resolveCachedDynamicOverride(
                snap, 11, "actionBarTabActiveText", 0xFF3390EC));
        assertEquals(3, snap.dynamicOverrideCache.size());
    }

    @Test
    public void incomingLoaderFileContactAndLocationIconsMaintainContrastOnBrightDarkAccents() {
        DesignConfig.State st = activeThemeState();
        st.amoledBlackTelegram = true;

        int[] brightDarkAccents = {
                0xFFFFFFFF, // Pure white / monochrome Monet dark accent
                0xFFE5E7EB, // Light silver Monet accent
                0xFF93C5FD, // Monet pastel blue dark accent
                0xFF34D399, // Emerald dark accent
                0xFFFBBF24  // Amber dark accent
        };
        String[][] fillIconPairs = {
                {"chat_inLoader", "chat_inMediaIcon"},
                {"chat_inLoaderSelected", "chat_inMediaIconSelected"},
                {"chat_inFileBackground", "chat_inMediaIcon"},
                {"chat_inFileBackgroundSelected", "chat_inMediaIconSelected"},
                {"chat_inLoader", "chat_inFileProgress"},
                {"chat_inLoaderSelected", "chat_inFileProgressSelected"},
                {"chat_inContactBackground", "chat_inContactIcon"},
                {"chat_inLocationBackground", "chat_inLocationIcon"},
                {"contacts_inviteBackground", "contacts_inviteText"},
                {"share_linkBackground", "share_linkText"},
                {"location_actionBackground", "location_actionIcon"},
                {"location_actionPressedBackground", "location_actionActiveIcon"},
                {"location_sendLocationBackground", "location_sendLocationIcon"},
                {"location_sendLiveLocationBackground", "location_sendLiveLocationIcon"}
        };

        for (int accent : brightDarkAccents) {
            ColorTokens darkTokens = makeTokens(SurfaceMaterial.CLEAN, false, accent, accent);
            for (String[] pair : fillIconPairs) {
                Integer fill = TelegramThemeEngine.resolveColorOverride(
                        pair[0], 0xFF3390EC, darkTokens, st, true);
                Integer icon = TelegramThemeEngine.resolveColorOverride(
                        pair[1], 0xFFFFFFFF, darkTokens, st, true);
                assertNotNull("Expected fill override for " + pair[0], fill);
                assertNotNull("Expected icon override for " + pair[1], icon);
                double ratio = ContrastGuard.contrastRatio(icon, fill);
                assertTrue("Expected contrast >= 4.5 for " + pair[1] + " on " + pair[0]
                                + " (accent=" + Integer.toHexString(accent) + "), got " + ratio,
                        ratio >= ContrastGuard.MIN_TEXT_CONTRAST);
            }
        }

        // Saturated Light mode accent keeps crisp white icons inside circular loaders
        ColorTokens lightBlue = makeTokens(SurfaceMaterial.CLEAN, true, 0xFF007AFF, 0xFF3B82F6);
        assertEquals(Integer.valueOf(0xFFFFFFFF),
                TelegramThemeEngine.resolveColorOverride("chat_inMediaIcon", 0xFFFFFFFF, lightBlue, st, false));
        assertEquals(Integer.valueOf(0xFFFFFFFF),
                TelegramThemeEngine.resolveColorOverride("chat_inFileProgress", 0xFFFFFFFF, lightBlue, st, false));
    }
}
