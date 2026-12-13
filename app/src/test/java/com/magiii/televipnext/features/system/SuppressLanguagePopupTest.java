package com.magiii.televipnext.features.system;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SuppressLanguagePopupTest {

    @Test
    public void suppressLanguagePopupDetectsSuggestedCode() {
        assertTrue(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(true, "de"));
        assertFalse(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(false, "de"));
        assertFalse(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(true, "  "));
    }
}
