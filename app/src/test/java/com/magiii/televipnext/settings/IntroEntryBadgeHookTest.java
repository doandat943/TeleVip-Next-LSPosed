package com.magiii.televipnext.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class IntroEntryBadgeHookTest {

    @Test
    public void detectsLightAndDarkIntroFromTitleColor() {
        assertTrue(IntroEntryBadgeHook.isLightIntroFromTitleColor(0xFF222222));
        assertFalse(IntroEntryBadgeHook.isLightIntroFromTitleColor(0xFFFFFFFF));
    }

    @Test
    public void alignsBadgeVerticallyWithThemeToggleAndFallsBackCleanly() {
        // Moon button top=115, height=160 (center=195), badge height=90 -> top=150
        assertEquals(150, IntroEntryBadgeHook.computeBadgeTopMargin(115, 160, 90, 120));
        // When button isn't laid out yet or invalid, fall back to status bar offset
        assertEquals(120, IntroEntryBadgeHook.computeBadgeTopMargin(0, 0, 90, 120));
        assertEquals(120, IntroEntryBadgeHook.computeBadgeTopMargin(-5, 10, 90, 120));
    }

    @Test
    public void providesDistinctBadgeColorsForLightAndDarkModes() {
        int[] light = IntroEntryBadgeHook.resolveBadgeColors(true);
        int[] dark = IntroEntryBadgeHook.resolveBadgeColors(false);
        assertEquals(3, light.length);
        assertEquals(3, dark.length);
        assertNotEquals(light[2], dark[2]);
    }

    @Test
    public void showsBadgeOnlyWhenLoggedOutAndNotStealthHidden() {
        assertTrue(IntroEntryBadgeHook.shouldShowBadge(false, false));
        assertFalse(IntroEntryBadgeHook.shouldShowBadge(true, false));
        assertFalse(IntroEntryBadgeHook.shouldShowBadge(false, true));
        assertFalse(IntroEntryBadgeHook.shouldShowBadge(true, true));
    }

    @Test
    public void matchesOfficialAndForkIntroTitlesWhileIgnoringButtonsAndSubtitles() {
        float minPx = 52.5f;
        assertTrue(IntroEntryBadgeHook.isCandidateIntroTitle("Telegram", false, 68f, minPx));
        assertTrue(IntroEntryBadgeHook.isCandidateIntroTitle("Cherrygram", false, 65f, minPx));
        assertTrue(IntroEntryBadgeHook.isCandidateIntroTitle("Nekogram", false, 60f, minPx));
        assertTrue(IntroEntryBadgeHook.isCandidateIntroTitle("Nhanh", false, minPx, minPx));

        assertFalse(IntroEntryBadgeHook.isCandidateIntroTitle("Start Messaging", true, 68f, minPx));
        assertFalse(IntroEntryBadgeHook.isCandidateIntroTitle("The world's fastest messaging app.", false, 40f, minPx));
        assertFalse(IntroEntryBadgeHook.isCandidateIntroTitle("   ", false, 68f, minPx));
        assertFalse(IntroEntryBadgeHook.isCandidateIntroTitle(null, false, 68f, minPx));
    }
}
