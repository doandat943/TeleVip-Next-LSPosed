package com.magiii.televipnext.settings;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NativeFeatureNavigatorTest {

    @Test
    public void evaluatePresentResultTreatsAttachedTabletFragmentAsSuccessEvenWhenFalse() {
        assertTrue(NativeFeatureNavigator.evaluatePresentResult(Boolean.FALSE, true));
        assertFalse(NativeFeatureNavigator.evaluatePresentResult(Boolean.FALSE, false));
        assertTrue(NativeFeatureNavigator.evaluatePresentResult(Boolean.TRUE, false));
        assertTrue(NativeFeatureNavigator.evaluatePresentResult(Boolean.TRUE, true));
        assertTrue(NativeFeatureNavigator.evaluatePresentResult(null, false));
    }

    @Test
    public void openUrlRejectsBlankUrlOrMissingContextSafely() {
        assertFalse(NativeFeatureNavigator.openUrl(null, null));
        assertFalse(NativeFeatureNavigator.openUrl(null, "   "));
        assertFalse(NativeFeatureNavigator.openUrl(null, "https://t.me/televipnext"));
    }
}
