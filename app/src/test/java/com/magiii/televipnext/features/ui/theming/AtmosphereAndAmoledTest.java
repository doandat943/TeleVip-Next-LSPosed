package com.magiii.televipnext.features.ui.theming;

import com.magiii.televipnext.design.custom.DesignConfig;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.magiii.televipnext.features.ui.declutter.HidePremiumClutter;

public class AtmosphereAndAmoledTest {

    @Test
    public void designConfig_roundTripsAtmosphereTitleHatChatBgAndAmoled() {
        DesignConfig.State st = new DesignConfig.State();
        assertTrue(st.applyAtmosphereTitleHat);
        assertTrue(st.applyAtmosphereChatBg);
        assertFalse(st.amoledBlackTelegram);

        st.applyAtmosphereToTelegram = true;
        st.applyAtmosphereTitleHat = false;
        st.applyAtmosphereChatBg = true;
        st.amoledBlackTelegram = true;

        String json = DesignConfig.toJson(st);
        DesignConfig.State restored = DesignConfig.parseFromJson(json);
        assertTrue(restored.applyAtmosphereToTelegram);
        assertFalse(restored.applyAtmosphereTitleHat);
        assertTrue(restored.applyAtmosphereChatBg);
        assertTrue(restored.amoledBlackTelegram);
    }

    @Test
    public void amoledOverride_recolorsDarkSurfacesButPreservesBubblesTextAndMenus() {
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_PURE_BLACK),
                TelegramThemeEngine.resolveAmoledOnlyOverride("windowBackgroundWhite", 0xFF1C242F));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_PURE_BLACK),
                TelegramThemeEngine.resolveAmoledOnlyOverride("actionBarDefault", 0xFF212D3B));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_AMOLED_ELEVATED),
                TelegramThemeEngine.resolveAmoledOnlyOverride("dialogBackground", 0xFF1E2733));
        assertEquals(Integer.valueOf(TelegramThemeEngine.COLOR_AMOLED_DIVIDER),
                TelegramThemeEngine.resolveAmoledOnlyOverride("divider", 0xFF2A3441));

        // Semi-transparent alpha preserved
        Integer semi = TelegramThemeEngine.resolveAmoledOnlyOverride("windowBackgroundGray", 0x801C242F);
        assertNotNull(semi);
        assertEquals(0x80000000, semi.intValue());

        // Bubbles, text, icons, popup menus MUST remain untouched
        assertNull(TelegramThemeEngine.resolveAmoledOnlyOverride("chat_inBubble", 0xFF182533));
        assertNull(TelegramThemeEngine.resolveAmoledOnlyOverride("chat_outBubble", 0xFF2B5278));
        assertNull(TelegramThemeEngine.resolveAmoledOnlyOverride("windowBackgroundWhiteBlackText", 0xFFFFFFFF));
        assertNull(TelegramThemeEngine.resolveAmoledOnlyOverride("actionBarDefaultSubmenuBackground", 0xFF1F2A36));
        assertNull(TelegramThemeEngine.resolveAmoledOnlyOverride("windowBackgroundWhite", 0x001C242F));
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
    public void hidePremiumClutter_matchesMonetizationRowsAndNeverHidesTeleVip() {
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Telegram Premium"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("My Stars"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Wallet"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Telegram Business"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Send a Gift"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Telegram Features"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Invite Friends"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Mời bạn bè"));

        assertFalse(HidePremiumClutter.shouldHideClutterLabel("TeleVip Next"));
        assertFalse(HidePremiumClutter.shouldHideClutterLabel("Privacy and Security"));
        assertFalse(HidePremiumClutter.shouldHideClutterLabel("Notifications and Sounds"));
    }
}
