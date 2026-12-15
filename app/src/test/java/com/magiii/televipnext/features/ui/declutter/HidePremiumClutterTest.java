package com.magiii.televipnext.features.ui.declutter;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HidePremiumClutterTest {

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

        // iMe Premium & ad-removal upsell rows
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Disabling ads"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Отключение рекламы"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Get iMe Premium"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Оформить iMe Premium"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Ads in iMe"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("Stars for Ads"));
        assertTrue(HidePremiumClutter.shouldHideClutterLabel("  Grow faster  "));

        assertFalse(HidePremiumClutter.shouldHideClutterLabel("TeleVip Next"));
        assertFalse(HidePremiumClutter.shouldHideClutterLabel("TeleVip Disabling ads"));
        assertFalse(HidePremiumClutter.shouldHideClutterLabel("Privacy and Security"));
        assertFalse(HidePremiumClutter.shouldHideClutterLabel("Notifications and Sounds"));
    }
}
