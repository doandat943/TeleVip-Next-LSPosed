package com.magiii.televipnext.features.ui.declutter;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CherrygramAdBlockerTest {

    @Test
    public void shouldBlockMethod_matchesExpectedAdsGramTargetsOnly() {
        assertTrue(CherrygramAdBlocker.shouldBlockMethod("AdsGramApi", "fetchRealIp"));
        assertTrue(CherrygramAdBlocker.shouldBlockMethod("AdsGramApi", "loadAd"));
        assertFalse(CherrygramAdBlocker.shouldBlockMethod("AdsGramApi", "getBatteryLevel"));

        assertTrue(CherrygramAdBlocker.shouldBlockMethod("NewsAdsGram", "isEnabled"));
        assertTrue(CherrygramAdBlocker.shouldBlockMethod("NewsAdsGram", "load"));
        assertTrue(CherrygramAdBlocker.shouldBlockMethod("NewsAdsGram", "request"));
        assertTrue(CherrygramAdBlocker.shouldBlockMethod("NewsAdsGram", "toSponsoredMessage"));
        assertFalse(CherrygramAdBlocker.shouldBlockMethod("NewsAdsGram", "getImageUrl"));

        assertTrue(CherrygramAdBlocker.shouldBlockMethod("AdsGramCell", "setAd"));
        assertTrue(CherrygramAdBlocker.shouldBlockMethod("AdsGramCell", "openTracking"));
        assertFalse(CherrygramAdBlocker.shouldBlockMethod("AdsGramCell", "onAttachedToWindow"));

        assertFalse(CherrygramAdBlocker.shouldBlockMethod("OtherClass", "loadAd"));
        assertFalse(CherrygramAdBlocker.shouldBlockMethod(null, "loadAd"));
        assertFalse(CherrygramAdBlocker.shouldBlockMethod("AdsGramApi", null));
    }
}
