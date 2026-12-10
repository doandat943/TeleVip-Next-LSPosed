package com.magiii.televipnext.features.connections;

import com.magiii.televipnext.core.config.QuickSetupPresets;
import com.magiii.televipnext.language.Keys;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProxyVpnAndPresetsTest {

    @Test
    public void proxyVpnGuardStateMachinePausesAndRestoresCleanly() {
        // VPN connects while proxy is active -> PAUSE_PROXY
        assertEquals(ProxyVpnGuard.Transition.PAUSE_PROXY,
                ProxyVpnGuard.computeTransition(true, true, true, false));
        // VPN connects while proxy was already OFF -> NO_OP
        assertEquals(ProxyVpnGuard.Transition.NO_OP,
                ProxyVpnGuard.computeTransition(true, true, false, false));
        // VPN disconnects after we paused proxy -> RESTORE_PROXY
        assertEquals(ProxyVpnGuard.Transition.RESTORE_PROXY,
                ProxyVpnGuard.computeTransition(true, false, false, true));
        // VPN disconnects when we never paused -> NO_OP
        assertEquals(ProxyVpnGuard.Transition.NO_OP,
                ProxyVpnGuard.computeTransition(true, false, false, false));
        // Feature toggled off while paused -> RESTORE_PROXY
        assertEquals(ProxyVpnGuard.Transition.RESTORE_PROXY,
                ProxyVpnGuard.computeTransition(false, true, false, true));
    }

    @Test
    public void quickSetupPresetsBuildValidNonDestructiveBundles() {
        Map<String, Object> quiet = QuickSetupPresets.buildPresetValues(QuickSetupPresets.Preset.QUIET_AND_CLEAN);
        assertEquals(Boolean.TRUE, quiet.get(Keys.HideSponsoredAds));
        assertEquals(Boolean.TRUE, quiet.get(Keys.HidePromoBanners));
        assertEquals(Boolean.TRUE, quiet.get(Keys.HideRecommendations));
        assertEquals(Boolean.TRUE, quiet.get(Keys.CleanTrackingLinks));
        assertFalse(quiet.containsKey(Keys.AiPlatformData));

        Map<String, Object> privacy = QuickSetupPresets.buildPresetValues(QuickSetupPresets.Preset.PRIVACY_FORTRESS);
        assertEquals(Boolean.TRUE, privacy.get(Keys.PrivacyShield));
        assertTrue(String.valueOf(privacy.get(Keys.PrivacyShieldData)).contains("\"disableAnalytics\":true"));
        assertEquals(Boolean.TRUE, privacy.get(Keys.HideSeenPrivateChat));
        assertEquals(Boolean.TRUE, privacy.get(Keys.HideStoryView));
    }
}
