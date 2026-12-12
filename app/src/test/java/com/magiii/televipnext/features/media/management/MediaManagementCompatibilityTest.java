package com.magiii.televipnext.features.media.management;

import org.junit.Test;

import static org.junit.Assert.*;

public final class MediaManagementCompatibilityTest {
    @Test public void mediaToolsAvailableOnlyToNekogram() {
        assertTrue(MediaManagementFeature.supportsPackage("tw.nekomimi.nekogram"));
        assertFalse(MediaManagementFeature.supportsPackage("org.telegram.messenger"));
        assertFalse(MediaManagementFeature.supportsPackage("uz.unnarsx.cherrygram"));
        assertFalse(MediaManagementFeature.supportsPackage("xyz.nextalone.nagram"));
        assertFalse(MediaManagementFeature.supportsPackage(null));
    }
}
