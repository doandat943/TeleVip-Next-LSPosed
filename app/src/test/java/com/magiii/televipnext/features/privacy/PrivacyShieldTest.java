package com.magiii.televipnext.features.privacy;

import com.magiii.televipnext.features.ui.HideSponsoredAds;
import com.magiii.televipnext.logging.DiagnosticReportBuilder;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrivacyShieldTest {

    @Test
    public void configSerializeDeserializeRoundTrip() {
        PrivacyShieldConfig.State s = new PrivacyShieldConfig.State();
        s.enabled = true;
        s.disableAnalytics = true;
        s.disableCallDebugUpload = false;
        s.suppressScreenshotNotice = true;
        s.disableDraftLinkPreviews = true;
        s.keepDraftsLocal = true;
        s.localOnlySearch = true;
        s.disableIncomingSecretChats = true;
        s.blockMiniAppGeolocation = true;
        s.instantPasscodeLock = true;
        s.receiveOnlyMode = true;
        s.galleryCameraOnTap = true;
        s.hideGalleryCameraTile = true;
        s.cameraRearLensDefault = true;
        s.dontShareNumberByDefault = true;
        s.dontNotifyContactsOnJoin = true;
        s.bypassEmulatorCheck = true;
        PrivacyShieldConfig.setAccountPaused(s, 1, true);
        s.duressPinHash = PrivacyShieldConfig.hashDuressPin("9944");

        String json = PrivacyShieldConfig.serialize(s);
        PrivacyShieldConfig.State parsed = PrivacyShieldConfig.deserialize(json);

        assertTrue(parsed.enabled);
        assertTrue(parsed.disableAnalytics);
        assertFalse(parsed.disableCallDebugUpload);
        assertTrue(parsed.suppressScreenshotNotice);
        assertTrue(parsed.disableDraftLinkPreviews);
        assertTrue(parsed.keepDraftsLocal);
        assertTrue(parsed.localOnlySearch);
        assertTrue(parsed.disableIncomingSecretChats);
        assertTrue(parsed.blockMiniAppGeolocation);
        assertTrue(parsed.instantPasscodeLock);
        assertTrue(parsed.receiveOnlyMode);
        assertTrue(parsed.galleryCameraOnTap);
        assertTrue(parsed.hideGalleryCameraTile);
        assertTrue(parsed.cameraRearLensDefault);
        assertTrue(parsed.dontShareNumberByDefault);
        assertTrue(parsed.dontNotifyContactsOnJoin);
        assertTrue(parsed.bypassEmulatorCheck);
        assertFalse(PrivacyShieldConfig.isAccountPaused(parsed, 0));
        assertTrue(PrivacyShieldConfig.isAccountPaused(parsed, 1));
        assertTrue(PrivacyShieldConfig.matchesDuressPin(parsed, "9944"));
        assertFalse(PrivacyShieldConfig.matchesDuressPin(parsed, "0000"));
        assertEquals(17, parsed.activeGuardCount());
        assertEquals("On (17)", PrivacyShieldConfig.formatSummaryLabel(parsed, "On", "Off"));
    }

    @Test
    public void rpcPolicyRespectsMasterAndGranularFlags() {
        PrivacyShieldConfig.State cfg = new PrivacyShieldConfig.State();
        cfg.enabled = false;
        assertEquals(PrivacyShieldHooks.RpcVerdict.ALLOW,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, true, false, false, false, false, false, false, false));

        cfg.enabled = true;
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_WITH_BOOL_TRUE,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, true, false, false, false, false, false, false, false));
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_WITH_BOOL_TRUE,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, true, false, false, false, false, false, false));
        assertEquals(PrivacyShieldHooks.RpcVerdict.ALLOW,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, true, false, false, false, false, false));

        cfg.suppressScreenshotNotice = true;
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_WITH_BOOL_TRUE,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, true, false, false, false, false, false));

        cfg.disableDraftLinkPreviews = true;
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_SILENT,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, false, true, false, false, false));

        cfg.localOnlySearch = true;
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_SILENT,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, false, false, true, false, false));

        cfg.receiveOnlyMode = true;
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_RECEIVE_ONLY,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, false, false, false, false, true));
        // Receive-only also blocks cloud draft sync
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_WITH_BOOL_TRUE,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, true, false, false, false, false));
    }

    @Test
    public void hideSponsoredAdsEvaluatesPromoAndRecommendations() {
        assertEquals(HideSponsoredAds.BlockAction.DROP_SPONSORED,
                HideSponsoredAds.evaluateAction(true, false, false, true, false, false, false));
        assertEquals(HideSponsoredAds.BlockAction.EMPTY_PROMO_DATA,
                HideSponsoredAds.evaluateAction(false, true, false, false, true, false, false));
        assertEquals(HideSponsoredAds.BlockAction.EMPTY_CHATS,
                HideSponsoredAds.evaluateAction(false, false, true, false, false, true, false));
        assertEquals(HideSponsoredAds.BlockAction.EMPTY_POPULAR_BOTS,
                HideSponsoredAds.evaluateAction(false, false, true, false, false, false, true));
        assertEquals(HideSponsoredAds.BlockAction.ALLOW,
                HideSponsoredAds.evaluateAction(false, false, false, true, true, true, true));
    }

    @Test
    public void diagnosticRedactionScrubsSensitiveTokensAndIds() {
        String raw = "Failed for dialogId=-1001234567890 access_hash=987654321012345 phone=+84901234567 "
                + "invite https://t.me/+AbCdEf12345 apiKey=sk-secret999 v13.4.6";
        String redacted = DiagnosticReportBuilder.redactSensitiveText(raw);
        assertFalse(redacted.contains("1234567890"));
        assertFalse(redacted.contains("987654321012345"));
        assertFalse(redacted.contains("84901234567"));
        assertFalse(redacted.contains("AbCdEf12345"));
        assertFalse(redacted.contains("sk-secret999"));
        assertTrue(redacted.contains("v13.4.6"));
    }
}
