package com.magiii.televipnext.features.ui;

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
        assertEquals(Integer.valueOf(AmoledThemeHook.COLOR_PURE_BLACK),
                AmoledThemeHook.resolveAmoledOverride("windowBackgroundWhite", 0xFF1C242F));
        assertEquals(Integer.valueOf(AmoledThemeHook.COLOR_PURE_BLACK),
                AmoledThemeHook.resolveAmoledOverride("actionBarDefault", 0xFF212D3B));
        assertEquals(Integer.valueOf(AmoledThemeHook.COLOR_AMOLED_ELEVATED),
                AmoledThemeHook.resolveAmoledOverride("dialogBackground", 0xFF1E2733));
        assertEquals(Integer.valueOf(AmoledThemeHook.COLOR_AMOLED_DIVIDER),
                AmoledThemeHook.resolveAmoledOverride("divider", 0xFF2A3441));

        // Semi-transparent alpha preserved
        Integer semi = AmoledThemeHook.resolveAmoledOverride("windowBackgroundGray", 0x801C242F);
        assertNotNull(semi);
        assertEquals(0x80000000, semi.intValue());

        // Bubbles, text, icons, popup menus MUST remain untouched
        assertNull(AmoledThemeHook.resolveAmoledOverride("chat_inBubble", 0xFF182533));
        assertNull(AmoledThemeHook.resolveAmoledOverride("chat_outBubble", 0xFF2B5278));
        assertNull(AmoledThemeHook.resolveAmoledOverride("windowBackgroundWhiteBlackText", 0xFFFFFFFF));
        assertNull(AmoledThemeHook.resolveAmoledOverride("actionBarDefaultSubmenuBackground", 0xFF1F2A36));
        assertNull(AmoledThemeHook.resolveAmoledOverride("windowBackgroundWhite", 0x001C242F));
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
