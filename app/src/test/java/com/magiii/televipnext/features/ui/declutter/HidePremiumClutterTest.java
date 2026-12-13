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

        assertFalse(HidePremiumClutter.shouldHideClutterLabel("TeleVip Next"));
        assertFalse(HidePremiumClutter.shouldHideClutterLabel("Privacy and Security"));
        assertFalse(HidePremiumClutter.shouldHideClutterLabel("Notifications and Sounds"));
    }
}
