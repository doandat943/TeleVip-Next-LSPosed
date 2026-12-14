package com.magiii.televipnext.features.ui.chatlist;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BottomBarTabsConfigTest {

    @Test
    public void sanitizeClampsOutOfRangeValuesToAuto() {
        assertEquals(BottomBarTabsConfig.SLOT2_AUTO, BottomBarTabsConfig.sanitizeSlot2Mode(-1));
        assertEquals(BottomBarTabsConfig.SLOT2_CONTACTS, BottomBarTabsConfig.sanitizeSlot2Mode(1));
        assertEquals(BottomBarTabsConfig.SLOT2_NEWS, BottomBarTabsConfig.sanitizeSlot2Mode(2));
        assertEquals(BottomBarTabsConfig.SLOT2_HIDE, BottomBarTabsConfig.sanitizeSlot2Mode(3));
        assertEquals(BottomBarTabsConfig.SLOT2_AUTO, BottomBarTabsConfig.sanitizeSlot2Mode(99));

        assertEquals(BottomBarTabsConfig.SLOT3_AUTO, BottomBarTabsConfig.sanitizeSlot3Mode(-5));
        assertEquals(BottomBarTabsConfig.SLOT3_SETTINGS, BottomBarTabsConfig.sanitizeSlot3Mode(1));
        assertEquals(BottomBarTabsConfig.SLOT3_CALLS, BottomBarTabsConfig.sanitizeSlot3Mode(2));
        assertEquals(BottomBarTabsConfig.SLOT3_HIDE, BottomBarTabsConfig.sanitizeSlot3Mode(3));
        assertEquals(BottomBarTabsConfig.SLOT3_AUTO, BottomBarTabsConfig.sanitizeSlot3Mode(4));
    }

    @Test
    public void configFlagsAndOverflowSafetyNetReflectSlotStates() {
        BottomBarTabsConfig.Config def = new BottomBarTabsConfig.Config(
                BottomBarTabsConfig.SLOT2_AUTO, BottomBarTabsConfig.SLOT3_AUTO, false, false, false, false);
        assertFalse(def.isCustomized());
        assertFalse(def.isAnyTabHidden());
        assertFalse(def.isHideEntireBar());
        assertFalse(def.shouldEnsureSettingsInOverflow());

        BottomBarTabsConfig.Config newsAndCalls = new BottomBarTabsConfig.Config(
                BottomBarTabsConfig.SLOT2_NEWS, BottomBarTabsConfig.SLOT3_CALLS, false, false, false, false);
        assertTrue(newsAndCalls.isCustomized());
        assertFalse(newsAndCalls.isAnyTabHidden());
        assertFalse(newsAndCalls.isHideEntireBar());
        assertTrue(newsAndCalls.shouldEnsureSettingsInOverflow());

        BottomBarTabsConfig.Config settingsOnly = new BottomBarTabsConfig.Config(
                BottomBarTabsConfig.SLOT2_CONTACTS, BottomBarTabsConfig.SLOT3_SETTINGS, false, false, false, false);
        assertTrue(settingsOnly.isCustomized());
        assertFalse(settingsOnly.shouldEnsureSettingsInOverflow());

        BottomBarTabsConfig.Config partialHidden = new BottomBarTabsConfig.Config(
                BottomBarTabsConfig.SLOT2_HIDE, BottomBarTabsConfig.SLOT3_HIDE, false, false, false, false);
        assertTrue(partialHidden.isAnyTabHidden());
        assertFalse(partialHidden.isHideEntireBar());
        assertTrue(partialHidden.shouldEnsureSettingsInOverflow());

        BottomBarTabsConfig.Config allHidden = new BottomBarTabsConfig.Config(
                BottomBarTabsConfig.SLOT2_HIDE, BottomBarTabsConfig.SLOT3_HIDE, true, false, false, false);
        assertTrue(allHidden.isAnyTabHidden());
        assertTrue(allHidden.isHideEntireBar());
        assertTrue(allHidden.shouldEnsureSettingsInOverflow());
    }

    @Test
    public void formatSummaryLabelMatchesDefaultCustomAndHiddenStates() {
        assertEquals("Default", BottomBarTabsConfig.formatSummaryLabel(
                new BottomBarTabsConfig.Config(0, 0, false, false, false, false), "Default", "Custom", "Hidden"));
        assertEquals("Custom", BottomBarTabsConfig.formatSummaryLabel(
                new BottomBarTabsConfig.Config(BottomBarTabsConfig.SLOT2_NEWS, 0, false, false, false, false), "Default", "Custom", "Hidden"));
        assertEquals("Custom", BottomBarTabsConfig.formatSummaryLabel(
                new BottomBarTabsConfig.Config(BottomBarTabsConfig.SLOT2_HIDE, 0, false, false, false, false), "Default", "Custom", "Hidden"));
        assertEquals("Hidden", BottomBarTabsConfig.formatSummaryLabel(
                new BottomBarTabsConfig.Config(BottomBarTabsConfig.SLOT2_HIDE, BottomBarTabsConfig.SLOT3_HIDE, true, false, false, false),
                "Default", "Custom", "Hidden"));
    }

    @Test
    public void bottomBarConfigChatsFirstMarksCustomized() {
        BottomBarTabsConfig.Config def = new BottomBarTabsConfig.Config(0, 0, false, false, false, false);
        assertFalse(def.isCustomized());
        BottomBarTabsConfig.Config chatsFirst = new BottomBarTabsConfig.Config(0, 0, false, true, false, false);
        assertTrue(chatsFirst.isCustomized());
    }

    @Test
    public void affectsBottomBarExcludesSwipeSideMenuOnly() {
        assertFalse(new BottomBarTabsConfig.Config(0, 0, false, false, false, false).affectsBottomBar());
        assertFalse(new BottomBarTabsConfig.Config(0, 0, false, false, false, true).affectsBottomBar());

        assertTrue(new BottomBarTabsConfig.Config(BottomBarTabsConfig.SLOT2_NEWS, 0, false, false, false, false).affectsBottomBar());
        assertTrue(new BottomBarTabsConfig.Config(0, BottomBarTabsConfig.SLOT3_CALLS, false, false, false, false).affectsBottomBar());
        assertTrue(new BottomBarTabsConfig.Config(0, 0, true, false, false, false).affectsBottomBar());
        assertTrue(new BottomBarTabsConfig.Config(0, 0, false, true, false, false).affectsBottomBar());
        assertTrue(new BottomBarTabsConfig.Config(0, 0, false, false, true, false).affectsBottomBar());
    }
}
