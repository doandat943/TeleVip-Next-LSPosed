package com.magiii.televipnext.features.system;

import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalPremiumServerGuardTest {

    @Test
    public void normalizesTlClassNamesAcrossR8AndLegacyPackages() {
        assertEquals("TL_account_updateEmojiStatus",
                LocalPremiumServerGuard.normalizeTlTypeName(
                        "org.telegram.tgnet.tl.TL_account$updateEmojiStatus"));
        assertEquals("TL_messages_toggleDialogFilterTags",
                LocalPremiumServerGuard.normalizeTlTypeName(
                        "org.telegram.tgnet.TLRPC$TL_messages_toggleDialogFilterTags"));
        assertEquals("TL_channels_updateColor",
                LocalPremiumServerGuard.normalizeTlTypeName(
                        "org.telegram.tgnet.TLRPC$TL_channels_updateColor"));
    }

    @Test
    public void identifiesPersonalServerOnlyPremiumRpcsAndSkipsChannelBoostAndStories() {
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateEmojiStatus"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateColor"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updatePersonalChannel"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.TLRPC$TL_messages_toggleDialogFilterTags"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateBusinessWorkHours"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateBusinessLocation"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateBusinessGreetingMessage"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateBusinessAwayMessage"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateBusinessIntro"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$toggleConnectedBotPaused"));
        assertTrue(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_account$updateConnectedBot"));

        // Channel boost features & story posting must NOT be blocked here
        assertFalse(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.TLRPC$TL_channels_updateColor"));
        assertFalse(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.TLRPC$TL_channels_updateEmojiStatus"));
        assertFalse(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(
                "org.telegram.tgnet.tl.TL_stories$TL_stories_sendStory"));
        assertFalse(LocalPremiumServerGuard.isServerOnlyPersonalPremiumRequest(null));
    }

    @SuppressWarnings("unused")
    private static final class FakeObfRenamedEmojiStatus {}

    @SuppressWarnings("unused")
    private static final class FakeObfMergedUpdateColor {
        byte d;

        FakeObfMergedUpdateColor(byte d) {
            this.d = d;
        }
    }

    @Test
    public void matchesPersonalPremiumRulesAcrossR8RenamedAndMergedClasses() {
        String renamed = FakeObfRenamedEmojiStatus.class.getName();
        String merged = FakeObfMergedUpdateColor.class.getName();
        String json = "{"
                + "\"classes\":["
                + "{\"o\":\"org.telegram.tgnet.tl.TL_account$updateEmojiStatus\",\"r\":\"" + renamed + "\"},"
                + "{\"o\":\"org.telegram.tgnet.tl.TL_account$updateColor\",\"r\":\"" + merged + "\"}"
                + "],"
                + "\"fields\":[],"
                + "\"methods\":[],"
                + "\"tlDiscriminators\":["
                + "{\"o\":\"org.telegram.tgnet.tl.TL_account$updateColor\",\"d\":\"d:1\"}"
                + "]"
                + "}";

        ClientObfuscationData prevData = ObfuscationManager.peekCurrent();
        ClassLoader prevCl = Utils.classLoader;
        try {
            Utils.classLoader = LocalPremiumServerGuardTest.class.getClassLoader();
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.parse(json));
            assertTrue(LocalPremiumServerGuard.matchesPersonalPremiumRulesForTest(new FakeObfRenamedEmojiStatus()));
            assertTrue(LocalPremiumServerGuard.matchesPersonalPremiumRulesForTest(new FakeObfMergedUpdateColor((byte) 1)));
            assertFalse(LocalPremiumServerGuard.matchesPersonalPremiumRulesForTest(new FakeObfMergedUpdateColor((byte) 2)));
        } finally {
            ObfuscationManager.setCurrentForTest(prevData);
            Utils.classLoader = prevCl;
        }
    }

    @Test
    public void matchesAndHumanizesPremiumRejectionCodes() {
        assertTrue(LocalPremiumServerGuard.isPremiumServerRejection("PREMIUM_ACCOUNT_REQUIRED"));
        assertTrue(LocalPremiumServerGuard.isPremiumServerRejection("USER_PREMIUM_REQUIRED"));
        assertTrue(LocalPremiumServerGuard.isPremiumServerRejection("DIALOG_FILTERS_TOO_MUCH"));
        assertTrue(LocalPremiumServerGuard.isPremiumServerRejection("PINNED_DIALOGS_TOO_MUCH"));
        assertTrue(LocalPremiumServerGuard.isPremiumServerRejection("STORY_CAPTION_TOO_LONG"));
        assertFalse(LocalPremiumServerGuard.isPremiumServerRejection("FLOOD_WAIT_30"));
        assertFalse(LocalPremiumServerGuard.isPremiumServerRejection(""));
        assertFalse(LocalPremiumServerGuard.isPremiumServerRejection(null));

        assertEquals("PREMIUM_ACCOUNT_REQUIRED", LocalPremiumServerGuard.humanizePremiumError(null));
        assertEquals("DIALOG_FILTERS_TOO_MUCH",
                LocalPremiumServerGuard.humanizePremiumError(" DIALOG_FILTERS_TOO_MUCH "));
        assertEquals(406, LocalPremiumServerGuard.SILENT_TL_ERROR_CODE);
    }

    @Test
    public void skipsErrorExplainerWrappingOnReadTypingUploadAndPingRpcs() {
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(null));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(""));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_messages_readHistory"));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_channels_readHistory"));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_messages_readMessageContents"));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_messages_setTyping"));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_upload_saveFilePart"));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_ping_delay_disconnect"));
        assertFalse(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_account_updateStatus"));

        assertTrue(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_messages_sendMessage"));
        assertTrue(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.tl.TL_stories$TL_stories_sendStory"));
        assertTrue(LocalPremiumServerGuard.shouldWrapDelegateForErrorExplainer(
                "org.telegram.tgnet.TLRPC$TL_messages_updateDialogFilter"));
    }
}
