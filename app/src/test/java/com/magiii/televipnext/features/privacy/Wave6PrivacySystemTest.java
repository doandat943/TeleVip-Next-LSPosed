package com.magiii.televipnext.features.privacy;

import com.magiii.televipnext.features.chats.FixStuckMentions;
import com.magiii.televipnext.features.connections.CallPeerInfoHook;
import com.magiii.televipnext.features.media.PreventMedia;
import com.magiii.televipnext.features.system.SuppressLanguagePopup;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Wave6PrivacySystemTest {

    @Test
    public void suppressLanguagePopupDetectsSuggestedCode() {
        assertTrue(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(true, "de"));
        assertFalse(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(false, "de"));
        assertFalse(SuppressLanguagePopup.shouldSuppressSuggestedLanguage(true, "  "));
    }

    @Test
    public void fixStuckMentionsHonorsGhostModeUnreadCountAndCooldown() {
        long now = 100_000L;
        assertTrue(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(false, false, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, true, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 3, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 0, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 2, now - 5_000L, now));
        assertTrue(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 2, now - 35_000L, now));
    }

    @Test
    public void bypassRestrictionsEvaluatesPlayStorePlatforms() {
        assertTrue(BypassRestrictionsHook.shouldBypassRestrictionPlatform(true, "android"));
        assertTrue(BypassRestrictionsHook.shouldBypassRestrictionPlatform(true, "googleplay"));
        assertTrue(BypassRestrictionsHook.shouldBypassRestrictionPlatform(true, "all"));
        assertFalse(BypassRestrictionsHook.shouldBypassRestrictionPlatform(false, "android"));
    }

    @Test
    public void burnAfterReadingSplitModeControlsReceiptsAndLocalDestructionIndependently() {
        // Both off -> normal Telegram behavior
        assertFalse(PreventMedia.shouldBlockReadReceipt(false, false));
        assertFalse(PreventMedia.shouldBlockLocalDestruction(false, false));

        // PreventMedia only -> block both read receipt and local destruction
        assertTrue(PreventMedia.shouldBlockReadReceipt(true, false));
        assertTrue(PreventMedia.shouldBlockLocalDestruction(true, false));

        // ReportViewedKeepLocal ON -> allow read receipt to sender, STILL block local destruction
        assertFalse(PreventMedia.shouldBlockReadReceipt(true, true));
        assertTrue(PreventMedia.shouldBlockLocalDestruction(true, true));
        assertFalse(PreventMedia.shouldBlockReadReceipt(false, true));
        assertTrue(PreventMedia.shouldBlockLocalDestruction(false, true));
    }

    @Test
    public void callPeerInfoParsesP2pAndRelayDebugStrings() {
        String p2pDebug = "tgcalls 2.4.4\nSelected candidate: prflx 203.0.113.42:54321 -> 198.51.100.7:12000\nRTT: 42 ms\np2p: true";
        CallPeerInfoHook.CallInfo p2p = CallPeerInfoHook.parseDebugInfo(p2pDebug);
        assertTrue(p2p.isP2p);
        assertTrue(p2p.hasUsefulData());
        assertEquals(2, p2p.endpoints.size());
        assertTrue(p2p.endpoints.contains("203.0.113.42:54321"));
        assertEquals("42 ms", p2p.latencyMs);
        assertTrue(p2p.protocol.startsWith("tgcalls"));

        String relayDebug = "libtgvoip 2.7\nrelay endpoint 149.154.167.91:1400\nping=88ms\np2p: false";
        CallPeerInfoHook.CallInfo relay = CallPeerInfoHook.parseDebugInfo(relayDebug);
        assertFalse(relay.isP2p);
        assertEquals(1, relay.endpoints.size());
        assertEquals("149.154.167.91:1400", relay.endpoints.get(0));
        assertEquals("88 ms", relay.latencyMs);

        // Explicit p2p: true wins even when relay candidates appear in debug output
        String mixedP2p = "tgcalls 2.4.4\nrelay candidates: 2\np2p: true\n203.0.113.55:40000";
        CallPeerInfoHook.CallInfo mixed = CallPeerInfoHook.parseDebugInfo(mixedP2p);
        assertTrue(mixed.isP2p);
    }
}
