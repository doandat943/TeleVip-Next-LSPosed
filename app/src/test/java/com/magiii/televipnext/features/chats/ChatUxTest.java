package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceHooks;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatUxTest {

    @Test
    public void chatUxAndAppearanceRoundTripAndStickerScaleNormalization() {
        ChatUxConfig.State ux = new ChatUxConfig.State();
        ux.enabled = true;
        ux.mentionById = false;
        ux.useNormalPaste = true;
        ux.composerTextDirectionMenu = true;
        ux.defaultHideSenderForward = true;
        ux.guardPhotoCropAndCaptions = true;
        ux.hideKeyboardOnScroll = true;

        ChatUxConfig.State restoredUx = ChatUxConfig.deserialize(ChatUxConfig.serialize(ux));
        assertTrue(restoredUx.enabled);
        assertFalse(restoredUx.mentionById);
        assertTrue(restoredUx.useNormalPaste);
        assertTrue(restoredUx.composerTextDirectionMenu);
        assertTrue(restoredUx.defaultHideSenderForward);
        assertTrue(restoredUx.guardPhotoCropAndCaptions);
        assertTrue(restoredUx.hideKeyboardOnScroll);
        assertEquals(5, restoredUx.activeCount());

        ChatAppearanceConfig.State ap = new ChatAppearanceConfig.State();
        ap.enabled = true;
        ap.disableDoubleTapReaction = true;
        ap.turnOffReactionEffects = true;
        ap.hideGreetingStickers = true;
        ap.hideChannelShareButton = true;
        ap.hideChannelBarButtons = true;
        ap.hideSendAsButton = true;
        ap.hideReactionsUnderMessages = true;
        ap.hideTimeOnStickers = true;
        ap.stickerScalePercent = 72; // clamps to nearest preset 75
        ap.keepDownloadedStickers = true;

        ChatAppearanceConfig.State restoredAp = ChatAppearanceConfig.deserialize(ChatAppearanceConfig.serialize(ap));
        assertTrue(restoredAp.enabled);
        assertTrue(restoredAp.disableDoubleTapReaction);
        assertTrue(restoredAp.turnOffReactionEffects);
        assertTrue(restoredAp.hideGreetingStickers);
        assertTrue(restoredAp.hideChannelShareButton);
        assertTrue(restoredAp.hideChannelBarButtons);
        assertTrue(restoredAp.hideSendAsButton);
        assertTrue(restoredAp.hideReactionsUnderMessages);
        assertTrue(restoredAp.hideTimeOnStickers);
        assertEquals(75, restoredAp.stickerScalePercent);
        assertTrue(restoredAp.keepDownloadedStickers);
        assertEquals(10, restoredAp.activeCount());
        assertEquals("On (10)", ChatAppearanceConfig.formatSummaryLabel(restoredAp, "On", "Off"));
    }

    @Test
    public void legacyChatUxPayloadMigratesCleanlyAndIgnoresAlreadySlimmed() {
        String legacyJson = "{"
                + "\"enabled\":true,"
                + "\"mentionById\":false,"
                + "\"useNormalPaste\":false,"
                + "\"hideKeyboardOnScroll\":false,"
                + "\"disablePullToNextTopic\":true,"
                + "\"hideChannelShareButton\":true,"
                + "\"hideTranslateBar\":true,"
                + "\"stickerScalePercent\":75"
                + "}";
        ChatUxConfig.LegacyMigrationResult res = ChatUxConfig.parseLegacyPayload(legacyJson);
        assertNotNull(res);
        assertFalse(res.composerState.enabled); // all 6 composer options were off
        assertTrue(res.appearanceState.enabled);
        assertTrue(res.appearanceState.hideChannelShareButton);
        assertEquals(75, res.appearanceState.stickerScalePercent);
        assertTrue(res.disablePullToNextTopic);
        assertTrue(res.hideTranslateBar);

        assertNull(ChatUxConfig.parseLegacyPayload(ChatUxConfig.serialize(res.composerState)));
    }

    @Test
    public void insertDirectionMarkerPlacesRlmLrmAtLineStartAndZwnjAtCursor() {
        String rtl = ChatUxConfig.insertDirectionMarker("Hello\nWorld", 8, ChatUxConfig.MARK_RLM);
        assertEquals("Hello\n\u200FWorld", rtl);

        String ltr = ChatUxConfig.insertDirectionMarker("Test", 2, ChatUxConfig.MARK_LRM);
        assertEquals("\u200ETest", ltr);

        String zwnj = ChatUxConfig.insertDirectionMarker("ab", 1, ChatUxConfig.MARK_ZWNJ);
        assertEquals("a\u200Cb", zwnj);
    }

    @Test
    public void specialContactsDiffAndPersistenceRoundTrip() {
        SpecialContactsStore.Snapshot prev = new SpecialContactsStore.Snapshot();
        prev.name = "Alice";
        prev.username = "alice_old";
        prev.status = "Offline";

        SpecialContactsStore.Snapshot next = new SpecialContactsStore.Snapshot();
        next.name = "Alice Nguyen";
        next.username = "alice_new";
        next.status = "Online";

        String diff = SpecialContactsStore.diffSnapshots(prev, next);
        assertTrue(diff.contains("Alice -> Alice Nguyen"));
        assertTrue(diff.contains("@alice_old -> @alice_new"));
        assertTrue(diff.contains("Status: Online"));

        assertEquals("", SpecialContactsStore.diffSnapshots(next, next.copy()));

        SpecialContactsStore.State s = new SpecialContactsStore.State();
        s.trackedUserIds.add(4242L);
        s.lastSnapshots.put(4242L, next);
        s.events.add(new SpecialContactsStore.ChangeEvent(1700000000000L, 4242L, "Alice Nguyen", diff));

        SpecialContactsStore.State restored = SpecialContactsStore.deserialize(SpecialContactsStore.serialize(s));
        assertTrue(restored.trackedUserIds.contains(4242L));
        assertFalse(restored.events.isEmpty());
        assertEquals(diff, restored.events.get(0).changeSummary);
    }

    @Test
    public void mentionByIdRemapsExistingEntityOffsetsWithoutCorruption() {
        int[] offsets = new int[]{0, 14, 23};
        int[] lengths = new int[]{2, 4, 4};
        ChatUxHooks.remapEntityRangesForReplacements(
                offsets, lengths, Collections.singletonList(new int[]{3, 13, 5}));
        assertEquals(0, offsets[0]);
        assertEquals(2, lengths[0]);
        assertEquals(9, offsets[1]);
        assertEquals(4, lengths[1]);
        assertEquals(18, offsets[2]);
        assertEquals(4, lengths[2]);

        int[] wrapOff = new int[]{0};
        int[] wrapLen = new int[]{27};
        ChatUxHooks.remapEntityRangesForReplacements(
                wrapOff, wrapLen, Arrays.asList(new int[]{3, 13, 5}));
        assertEquals(0, wrapOff[0]);
        assertEquals(22, wrapLen[0]);
    }

    @Test
    public void stickerScaleDoesNotCompoundAcrossRepeatedOnMeasurePasses() {
        ChatAppearanceHooks.StickerScaleState state = new ChatAppearanceHooks.StickerScaleState();
        Object msg = new Object();

        float[] pass1 = ChatAppearanceHooks.computeScaledStickerSize(state, msg, 400f, 400f, 0.75f);
        assertNotNull(pass1);
        assertEquals(300f, pass1[0], 0.01f);
        assertEquals(300f, pass1[1], 0.01f);

        for (int i = 0; i < 5; i++) {
            float[] repeat = ChatAppearanceHooks.computeScaledStickerSize(state, msg, 300f, 300f, 0.75f);
            assertNull(repeat);
        }

        float[] restored = ChatAppearanceHooks.computeScaledStickerSize(state, msg, 300f, 300f, 1.0f);
        assertNotNull(restored);
        assertEquals(400f, restored[0], 0.01f);
        assertEquals(400f, restored[1], 0.01f);
    }

    @Test
    public void stickerCacheGuardAndCropFailureWindowWorkCorrectly() {
        assertTrue(ChatAppearanceHooks.shouldProtectStickerFileDelete("/data/cache/sticker_1.tgs", "globalQueue"));
        assertTrue(ChatAppearanceHooks.shouldProtectStickerFileDelete("/data/files/stickers/a.webp", "stageQueue"));
        assertFalse(ChatAppearanceHooks.shouldProtectStickerFileDelete("/data/files/stickers/a.webp", "main"));
        assertFalse(ChatAppearanceHooks.shouldProtectStickerFileDelete("/data/TeleVipNext/temp.webp", "cacheCleaner"));
        assertFalse(ChatAppearanceHooks.shouldProtectStickerFileDelete("/data/cache/foo.tmp", "globalQueue"));

        assertTrue(ChatUxHooks.isRecentCropFailureActive(1000L, 5000L));
        assertFalse(ChatUxHooks.isRecentCropFailureActive(1000L, 25000L));
        assertFalse(ChatUxHooks.isRecentCropFailureActive(0L, 5000L));
        assertEquals(6, ChatUxConfig.computeDirectionMarkerInsertOffset("Hello\nWorld", 8, ChatUxConfig.MARK_RLM));
    }

    @Test
    public void chatUxExtractsMentionByIdTokensAndSerializes() {
        List<ChatUxConfig.MentionToken> tokens = ChatUxConfig.findMentionByIdTokens(
                "Ping @123456789 and tg://user?id=987654321 not email@123456 or @123");
        assertEquals(2, tokens.size());
        assertEquals(123456789L, tokens.get(0).userId);
        assertEquals(987654321L, tokens.get(1).userId);

        ChatUxConfig.State st = new ChatUxConfig.State();
        st.enabled = true;
        st.useNormalPaste = true;
        st.hideKeyboardOnScroll = true;
        st.defaultHideSenderForward = true;
        st.composerTextDirectionMenu = true;
        st.guardPhotoCropAndCaptions = true;
        ChatUxConfig.State parsed = ChatUxConfig.deserialize(ChatUxConfig.serialize(st));
        assertTrue(parsed.enabled);
        assertTrue(parsed.useNormalPaste);
        assertTrue(parsed.hideKeyboardOnScroll);
        assertTrue(parsed.defaultHideSenderForward);
        assertTrue(parsed.composerTextDirectionMenu);
        assertTrue(parsed.guardPhotoCropAndCaptions);
        assertEquals("On (6)", ChatUxConfig.formatSummaryLabel(parsed, "On", "Off"));
    }

    @Test
    public void stickerCacheAllowsGenericCacheWebpCropGuardScopesPathAndMalformedEventsSurvive() {
        assertFalse(ChatAppearanceHooks.shouldProtectStickerFileDelete("/data/cache/avatar_123.webp", "globalQueue"));
        assertTrue(ChatAppearanceHooks.shouldProtectStickerFileDelete("/data/cache/sticker_123.webp", "globalQueue"));

        assertFalse(ChatUxHooks.shouldBlockCropFailedSend("/tmp/a.jpg", null, "/tmp/b.jpg"));
        assertTrue(ChatUxHooks.shouldBlockCropFailedSend("/tmp/a.jpg", null, "/tmp/a.jpg"));
        assertFalse(ChatUxHooks.shouldBlockCropFailedSend(null, null, "/tmp/report.pdf"));
        assertTrue(ChatUxHooks.shouldBlockCropFailedSend(null, new Object(), "/tmp/a.jpg"));

        String json = "{\"tracked\":[42],\"events\":["
                + "{\"ts\":\"bad\",\"uid\":null,\"label\":\"X\",\"summary\":\"Name: A -> B\"}"
                + "]}";
        SpecialContactsStore.State recovered = SpecialContactsStore.deserialize(json);
        assertTrue(recovered.trackedUserIds.contains(42L));
        assertEquals(1, recovered.events.size());
        assertEquals(0L, recovered.events.get(0).timestampMs);
        assertEquals(0L, recovered.events.get(0).userId);
    }
}
