package com.magiii.televipnext.features.system;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SuppressLanguagePopupTest {

    @Test
    public void suppressLanguagePopupDetectsSuggestedCode() {
        assertTrue(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(true, "de"));
        assertFalse(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(false, "de"));
        assertFalse(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(true, "  "));
    }

    @Test
    public void buildsMainConfigPrefNamesAcrossClampedAccountBounds() {
        assertEquals(Collections.singletonList("mainconfig"),
                SuppressLanguagePopup.buildMainConfigPrefNames(0));
        assertEquals(Collections.singletonList("mainconfig"),
                SuppressLanguagePopup.buildMainConfigPrefNames(1));
        assertEquals(Arrays.asList("mainconfig", "mainconfig1", "mainconfig2", "mainconfig3"),
                SuppressLanguagePopup.buildMainConfigPrefNames(4));
        List<String> capped = SuppressLanguagePopup.buildMainConfigPrefNames(32);
        assertEquals(16, capped.size());
        assertEquals("mainconfig", capped.get(0));
        assertEquals("mainconfig15", capped.get(15));
    }

    @Test
    public void fixTlErrorNotificationGuardChecksIdAndArgs() {
        assertTrue(FixTLError.shouldSuppressNotification(true, 42, new Object[]{42, 0, null}));
        assertFalse(FixTLError.shouldSuppressNotification(false, 42, new Object[]{42}));
        assertFalse(FixTLError.shouldSuppressNotification(true, -1, new Object[]{-1}));
        assertFalse(FixTLError.shouldSuppressNotification(true, 0, new Object[]{0}));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, null));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, new Object[0]));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, new Object[]{"42"}));
        assertFalse(FixTLError.shouldSuppressNotification(true, 42, new Object[]{99}));
    }
}
