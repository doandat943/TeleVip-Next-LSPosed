package com.magiii.televipnext.features.ui.theming;

import com.magiii.televipnext.design.custom.DesignConfig;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AtmosphereAndAmoledTest {

    @Test
    public void designConfig_roundTripsAtmosphereTitleHatChatBgAndAmoled() {
        DesignConfig.State st = new DesignConfig.State();
        assertTrue(st.applyAtmosphereTitleHat);
        assertTrue(st.applyAtmosphereChatBg);
        assertTrue(st.atmosphereBackdrop);
        assertEquals("blue", st.fallbackAccentColor);
        assertEquals("atmosphere", st.accentColor);
        assertFalse(st.amoledBlackTelegram);

        st.applyAtmosphereToTelegram = true;
        st.applyAtmosphereTitleHat = false;
        st.applyAtmosphereChatBg = true;
        st.atmosphereBackdrop = false;
        st.fallbackAccentColor = "rose";
        st.amoledBlackTelegram = true;

        String json = DesignConfig.toJson(st);
        DesignConfig.State restored = DesignConfig.parseFromJson(json);
        assertTrue(restored.applyAtmosphereToTelegram);
        assertFalse(restored.applyAtmosphereTitleHat);
        assertTrue(restored.applyAtmosphereChatBg);
        assertFalse(restored.atmosphereBackdrop);
        assertEquals("rose", restored.fallbackAccentColor);
        assertTrue(restored.amoledBlackTelegram);
    }

    @Test
    public void amoledOverride_recolorsDarkSurfacesButPreservesBubblesTextAndMenus() {
        DesignConfig.State amoledOnlyState = new DesignConfig.State();
        amoledOnlyState.amoledBlackTelegram = true;
        amoledOnlyState.applyThemeToTelegram = false;

        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_PURE_BLACK),
                TelegramThemeEngine.resolveColorOverride("windowBackgroundWhite", 0xFF1C242F, null, amoledOnlyState, true));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_PURE_BLACK),
                TelegramThemeEngine.resolveColorOverride("actionBarDefault", 0xFF212D3B, null, amoledOnlyState, true));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_AMOLED_ELEVATED),
                TelegramThemeEngine.resolveColorOverride("dialogBackground", 0xFF1E2733, null, amoledOnlyState, true));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_AMOLED_DIVIDER),
                TelegramThemeEngine.resolveColorOverride("divider", 0xFF2A3441, null, amoledOnlyState, true));

        // Light mode does not apply AMOLED Pure Black overrides
        assertNull(TelegramThemeEngine.resolveColorOverride("windowBackgroundWhite", 0xFFFFFFFF, null, amoledOnlyState, false));
        assertNull(TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuBackground", 0xFFFFFFFF, null, amoledOnlyState, false));

        // Semi-transparent alpha preserved
        Integer semi = TelegramThemeEngine.resolveColorOverride("windowBackgroundGray", 0x801C242F, null, amoledOnlyState, true);
        assertNotNull(semi);
        assertEquals(0x80000000, semi.intValue());

        // Submenu surface and separator follow AMOLED palette in dark mode
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_AMOLED_ELEVATED),
                TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuBackground", 0xFF1F2A36, null, amoledOnlyState, true));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_AMOLED_DIVIDER),
                TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuSeparator", 0xFF2A3441, null, amoledOnlyState, true));

        // Bubbles, text, and menu item labels/icons MUST remain untouched
        assertNull(TelegramThemeEngine.resolveColorOverride("chat_inBubble", 0xFF182533, null, amoledOnlyState, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("chat_outBubble", 0xFF2B5278, null, amoledOnlyState, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("windowBackgroundWhiteBlackText", 0xFFFFFFFF, null, amoledOnlyState, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuItem", 0xFFFFFFFF, null, amoledOnlyState, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("actionBarDefaultSubmenuItemIcon", 0xFFFFFFFF, null, amoledOnlyState, true));
        assertNull(TelegramThemeEngine.resolveColorOverride("windowBackgroundWhite", 0x001C242F, null, amoledOnlyState, true));
    }

    @Test
    public void garlandTopMargin_neverClipsStatusBarOrCutout() {
        // 32dp status bar @ 3.0 density = 96px -> garland must start strictly below 96px
        int margin = TelegramAtmosphereHook.computeGarlandTopMarginPx(96, 3.0f);
        assertTrue("Garland top margin must stay below statusBarH (96px), got " + margin, margin >= 96);

        // Zero inset fallback still uses a non-negative clearance margin
        int fallback = TelegramAtmosphereHook.computeGarlandTopMarginPx(0, 2.5f);
        assertTrue("Fallback margin must be >= 0, got " + fallback, fallback >= 0);
    }

    @Test
    public void fireworkHeaderBandHeight_tracksActionBarAndClampsSafely() {
        assertEquals(140, TelegramAtmosphereHook.computeDialogsFireworkBandHeightPx(245, 105, 2.5f));
        assertEquals(Math.round(62f * 2.5f),
                TelegramAtmosphereHook.computeDialogsFireworkBandHeightPx(0, 105, 2.5f));
        assertEquals(Math.round(52f * 2.5f),
                TelegramAtmosphereHook.computeDialogsFireworkBandHeightPx(120, 105, 2.5f));
        assertEquals(Math.round(80f * 2.5f),
                TelegramAtmosphereHook.computeDialogsFireworkBandHeightPx(500, 105, 2.5f));
        assertEquals(Math.round(140f * 2.5f),
                TelegramAtmosphereHook.computeProfileFireworkBandHeightPx(2.5f));
    }
}
