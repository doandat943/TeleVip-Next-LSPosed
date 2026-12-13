package com.magiii.televipnext.features.privacy;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BypassRestrictionsHookTest {

    @Test
    public void bypassRestrictionsEvaluatesPlayStorePlatforms() {
        assertTrue(BypassRestrictionsHook.shouldBypassRestrictionPlatform(true, "android"));
        assertTrue(BypassRestrictionsHook.shouldBypassRestrictionPlatform(true, "googleplay"));
        assertTrue(BypassRestrictionsHook.shouldBypassRestrictionPlatform(true, "all"));
        assertFalse(BypassRestrictionsHook.shouldBypassRestrictionPlatform(false, "android"));
    }
}
