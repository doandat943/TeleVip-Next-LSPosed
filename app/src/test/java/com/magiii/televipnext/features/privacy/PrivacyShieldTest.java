package com.magiii.televipnext.features.privacy;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.features.ui.declutter.HideSponsoredAds;
import com.magiii.televipnext.settings.about.DiagnosticReportBuilder;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PrivacyShieldTest {

    @Test
    public void configSerializeDeserializeRoundTrip() {
        PrivacyShieldConfig.State s = new PrivacyShieldConfig.State();
        s.enabled = true;
        s.disableAnalytics = true;
        s.disableCallDebugUpload = false;
        s.disableAppLogging = true;
        s.suppressScreenshotNotice = true;
        s.disableDraftLinkPreviews = true;
        s.keepDraftsLocal = true;
        s.localOnlySearch = true;
        s.disableIncomingSecretChats = true;
        s.blockMiniAppGeolocation = true;
        s.instantPasscodeLock = true;
        s.receiveOnlyMode = true;
        s.galleryCameraMode = PrivacyShieldConfig.GALLERY_CAMERA_HIDE;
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
        assertTrue(parsed.disableAppLogging);
        assertTrue(parsed.suppressScreenshotNotice);
        assertTrue(parsed.disableDraftLinkPreviews);
        assertTrue(parsed.keepDraftsLocal);
        assertTrue(parsed.localOnlySearch);
        assertTrue(parsed.disableIncomingSecretChats);
        assertTrue(parsed.blockMiniAppGeolocation);
        assertTrue(parsed.instantPasscodeLock);
        assertTrue(parsed.receiveOnlyMode);
        assertEquals(PrivacyShieldConfig.GALLERY_CAMERA_HIDE, parsed.galleryCameraMode);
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
    public void deserializesLegacyGalleryCameraBooleansIntoUnifiedMode() {
        PrivacyShieldConfig.State bothLegacy = PrivacyShieldConfig.deserialize(
                "{\"galleryCameraOnTap\":true,\"hideGalleryCameraTile\":true}");
        assertEquals(PrivacyShieldConfig.GALLERY_CAMERA_HIDE, bothLegacy.galleryCameraMode);

        PrivacyShieldConfig.State onTapLegacy = PrivacyShieldConfig.deserialize(
                "{\"galleryCameraOnTap\":true,\"hideGalleryCameraTile\":false}");
        assertEquals(PrivacyShieldConfig.GALLERY_CAMERA_ON_TAP, onTapLegacy.galleryCameraMode);

        PrivacyShieldConfig.State defaultLegacy = PrivacyShieldConfig.deserialize(
                "{\"galleryCameraOnTap\":false,\"hideGalleryCameraTile\":false}");
        assertEquals(PrivacyShieldConfig.GALLERY_CAMERA_DEFAULT, defaultLegacy.galleryCameraMode);

        PrivacyShieldConfig.State explicitWins = PrivacyShieldConfig.deserialize(
                "{\"galleryCameraMode\":1,\"hideGalleryCameraTile\":true}");
        assertEquals(PrivacyShieldConfig.GALLERY_CAMERA_ON_TAP, explicitWins.galleryCameraMode);

        PrivacyShieldConfig.State invalidSanitized = PrivacyShieldConfig.deserialize(
                "{\"galleryCameraMode\":99}");
        assertEquals(PrivacyShieldConfig.GALLERY_CAMERA_DEFAULT, invalidSanitized.galleryCameraMode);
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
        String raw = "Failed for dialogId=-1001234567890 peer=-10099887766 access_hash=987654321012345 phone=+84901234567 "
                + "invite https://t.me/+AbCdEf12345 apiKey=sk-secret999 {\"token\": \"quotedTok\", \"api_key\":\"quotedKey\"} "
                + "vault=acc0_-100123456_789.jpg path=/storage/emulated/0/Download/secret_chat.pdf "
                + "ProxyScraper failed for @my_private_proxy v13.4.6";
        String redacted = DiagnosticReportBuilder.redactSensitiveText(raw);
        assertFalse(redacted.contains("1234567890"));
        assertFalse(redacted.contains("99887766"));
        assertFalse(redacted.contains("987654321012345"));
        assertFalse(redacted.contains("84901234567"));
        assertFalse(redacted.contains("AbCdEf12345"));
        assertFalse(redacted.contains("sk-secret999"));
        assertFalse(redacted.contains("quotedTok"));
        assertFalse(redacted.contains("quotedKey"));
        assertFalse(redacted.contains("acc0_-100123456_789"));
        assertFalse(redacted.contains("secret_chat.pdf"));
        assertFalse(redacted.contains("my_private_proxy"));
        assertTrue(redacted.contains("v13.4.6"));
    }

    @SuppressWarnings("unused")
    private static final class FakeAnimatingPinView {
        private final StringBuilder obfuscatedBuf = new StringBuilder("9944");
    }

    @SuppressWarnings("unused")
    private static final class FakeSharedConfigR8 {
        public static boolean g(String passcode) {
            return "1234".equals(passcode);
        }
    }

    @Test
    public void duressSessionEnforcesReceiveOnlyAndExtractsAnimatingPinView() {
        PrivacyShieldConfig.State cfg = new PrivacyShieldConfig.State();
        cfg.enabled = true;
        cfg.receiveOnlyMode = false;
        cfg.keepDraftsLocal = false;

        // Without duress, mutating actions & drafts are allowed when receiveOnlyMode is OFF
        assertEquals(PrivacyShieldHooks.RpcVerdict.ALLOW,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, false, false, false, false, true, false));
        assertEquals(PrivacyShieldHooks.RpcVerdict.ALLOW,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, true, false, false, false, false, false));

        // With duressSessionActive == true, mutating actions & drafts MUST be blocked even if receiveOnlyMode == false
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_RECEIVE_ONLY,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, false, false, false, false, true, true));
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_WITH_BOOL_TRUE,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, true, false, false, false, false, true));

        // Even if PrivacyShield master toggle is flipped OFF during an active duress session, duress holds until real unlock
        cfg.enabled = false;
        assertEquals(PrivacyShieldHooks.RpcVerdict.DROP_RECEIVE_ONLY,
                PrivacyShieldHooks.evaluateRpcPolicy(cfg, false, false, false, false, false, false, false, true, true));

        // Extract 4-digit PIN from obfuscated AnimatingTextView StringBuilder field
        assertEquals("9944", PrivacyShieldHooks.extractEnteredPasscode(new FakeAnimatingPinView()));

        // Resolve unique static boolean(String) SharedConfig.checkPasscode on R8
        Method checkM = PrivacyShieldHooks.findSharedConfigCheckPasscode(FakeSharedConfigR8.class);
        assertNotNull(checkM);
        assertEquals("g", checkM.getName());
    }

    private static final class TL_messages_deleteMessages {}
    private static final class TL_channels_deleteMessages {}
    private static final class TL_messages_deleteHistory {}
    private static final class TL_channels_leaveChannel {}
    private static final class TL_account {
        private static final class resetAuthorization {}
        private static final class deleteAccount {}
    }
    private static final class TL_auth_logOut {}
    private static final class TL_auth_acceptLoginToken {}
    private static final class TL_messages_sendVote {}
    private static final class TL_messages_sendScheduledMessages {}
    private static final class TL_messages_sendQuickReplyMessages {}
    private static final class TL_phone {
        private static final class requestCall {}
    }
    private static final class TL_stories_sendStory {}
    private static final class TL_messages_sendEncryptedService {}
    private static final class TL_messages_getDialogs {}

    @Test
    public void duressPasscodeRequiresAppLockedAndReceiveOnlyBlocksDestructiveRpcs() {
        PrivacyShieldConfig.State cfg = new PrivacyShieldConfig.State();
        cfg.enabled = true;
        cfg.duressPinHash = PrivacyShieldConfig.hashDuressPin("9944");

        // Passcode Settings attack blocked when appLocked == false; accepted only when locked
        assertFalse(PrivacyShieldHooks.shouldAcceptDuressPasscode(cfg, "9944", false));
        assertTrue(PrivacyShieldHooks.shouldAcceptDuressPasscode(cfg, "9944", true));
        assertFalse(PrivacyShieldHooks.shouldAcceptDuressPasscode(cfg, "0000", true));

        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_messages_deleteMessages()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_channels_deleteMessages()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_messages_deleteHistory()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_channels_leaveChannel()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_account.resetAuthorization()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_auth_logOut()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_account.deleteAccount()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_auth_acceptLoginToken()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_messages_sendVote()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_messages_sendScheduledMessages()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_messages_sendQuickReplyMessages()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_phone.requestCall()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_stories_sendStory()));
        assertTrue(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_messages_sendEncryptedService()));

        assertFalse(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(new TL_messages_getDialogs()));
        assertFalse(PrivacyShieldHooks.isReceiveOnlyMutatingRpc(null));

        // Local-only search delivers matching empty TL response class so UI stops shimmering
        assertEquals(ClassNames.TL_CONTACTS_FOUND,
                PrivacyShieldHooks.resolveEmptySearchResponseClassKey(true));
        assertEquals(ClassNames.TL_MESSAGES_MESSAGES_CONCRETE,
                PrivacyShieldHooks.resolveEmptySearchResponseClassKey(false));
    }
}
