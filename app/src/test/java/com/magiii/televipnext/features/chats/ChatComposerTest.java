package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenHooks;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatComposerTest {

    @Test
    public void chatUxAndAppearanceRoundTripAndStickerScaleNormalization() {
        ChatComposerConfig.State ux = new ChatComposerConfig.State();
        assertFalse(ux.skipForwardedGifSave);
        assertFalse(ux.autoMergeMessages);
        assertEquals(120, ux.autoMergeWindowSec);
        assertFalse(ux.showCharCounter);
        assertEquals(ChatComposerConfig.MENTION_SEP_OFF, ux.mentionSeparatorMode);
        assertFalse(ux.dropScreenshotCaption);

        ux.enabled = true;
        ux.mentionById = false;
        ux.useNormalPaste = true;
        ux.composerTextDirectionMenu = true;
        ux.guardPhotoCropAndCaptions = true;
        ux.hideKeyboardOnScroll = true;
        ux.skipForwardedGifSave = true;
        ux.autoMergeMessages = true;
        ux.autoMergeWindowSec = 300;
        ux.showCharCounter = true;
        ux.mentionSeparatorMode = ChatComposerConfig.MENTION_SEP_COLON;
        ux.dropScreenshotCaption = true;

        ChatComposerConfig.State copiedUx = ux.copy();
        assertTrue(copiedUx.skipForwardedGifSave);
        assertTrue(copiedUx.autoMergeMessages);
        assertEquals(300, copiedUx.autoMergeWindowSec);
        assertTrue(copiedUx.showCharCounter);
        assertEquals(ChatComposerConfig.MENTION_SEP_COLON, copiedUx.mentionSeparatorMode);
        assertTrue(copiedUx.dropScreenshotCaption);

        ChatComposerConfig.State restoredUx = ChatComposerConfig.deserialize(ChatComposerConfig.serialize(ux));
        assertTrue(restoredUx.enabled);
        assertFalse(restoredUx.mentionById);
        assertTrue(restoredUx.useNormalPaste);
        assertTrue(restoredUx.composerTextDirectionMenu);
        assertTrue(restoredUx.guardPhotoCropAndCaptions);
        assertTrue(restoredUx.hideKeyboardOnScroll);
        assertTrue(restoredUx.skipForwardedGifSave);
        assertTrue(restoredUx.autoMergeMessages);
        assertEquals(300, restoredUx.autoMergeWindowSec);
        assertTrue(restoredUx.showCharCounter);
        assertEquals(ChatComposerConfig.MENTION_SEP_COLON, restoredUx.mentionSeparatorMode);
        assertTrue(restoredUx.dropScreenshotCaption);
        assertEquals(9, restoredUx.activeCount());

        assertEquals(10, ChatComposerConfig.normalizeAutoMergeWindowSec(1));
        assertEquals(3600, ChatComposerConfig.normalizeAutoMergeWindowSec(99999));
        assertEquals(ChatComposerConfig.MENTION_SEP_OFF, ChatComposerConfig.normalizeMentionSeparatorMode(7));

        ChatComposerConfig.State legacyUx = ChatComposerConfig.deserialize("{\"enabled\":true}");
        assertFalse(legacyUx.skipForwardedGifSave);
        assertFalse(legacyUx.autoMergeMessages);
        assertEquals(120, legacyUx.autoMergeWindowSec);
        assertFalse(legacyUx.showCharCounter);
        assertEquals(0, legacyUx.mentionSeparatorMode);
        assertFalse(legacyUx.dropScreenshotCaption);

        ChatScreenConfig.State ap = new ChatScreenConfig.State();
        ap.enabled = true;
        ap.hidePinnedBar = true;
        ap.disableDoubleTapReaction = true;
        ap.turnOffReactionEffects = true;
        ap.hideGreetingStickers = true;
        ap.hideChannelShareButton = true;
        ap.hideChannelBarButtons = true;
        ap.hideSendAsButton = true;
        ap.hideReactionsUnderMessages = true;
        ap.hideTimeOnStickers = true;
        ap.stickerScalePercent = 72; // preserved verbatim within continuous 50..150 range
        ap.keepDownloadedStickers = true;

        ChatScreenConfig.State restoredAp = ChatScreenConfig.deserialize(ChatScreenConfig.serialize(ap));
        assertTrue(restoredAp.enabled);
        assertTrue(restoredAp.hidePinnedBar);
        assertTrue(restoredAp.disableDoubleTapReaction);
        assertTrue(restoredAp.turnOffReactionEffects);
        assertTrue(restoredAp.hideGreetingStickers);
        assertTrue(restoredAp.hideChannelShareButton);
        assertTrue(restoredAp.hideChannelBarButtons);
        assertTrue(restoredAp.hideSendAsButton);
        assertTrue(restoredAp.hideReactionsUnderMessages);
        assertTrue(restoredAp.hideTimeOnStickers);
        assertEquals(72, restoredAp.stickerScalePercent);
        assertEquals(50, ChatScreenConfig.normalizeStickerScale(20));
        assertEquals(150, ChatScreenConfig.normalizeStickerScale(240));
        assertEquals(100, ChatScreenConfig.normalizeStickerScale(0));
        assertTrue(restoredAp.keepDownloadedStickers);
        assertEquals(11, restoredAp.activeCount());
        assertEquals("On (11)", ChatScreenConfig.formatSummaryLabel(restoredAp, "On", "Off"));
    }

    @Test
    public void insertDirectionMarkerPlacesRlmLrmAtLineStartAndZwnjAtCursor() {
        String rtl = ChatComposerConfig.insertDirectionMarker("Hello\nWorld", 8, ChatComposerConfig.MARK_RLM);
        assertEquals("Hello\n\u200FWorld", rtl);

        String ltr = ChatComposerConfig.insertDirectionMarker("Test", 2, ChatComposerConfig.MARK_LRM);
        assertEquals("\u200ETest", ltr);

        String zwnj = ChatComposerConfig.insertDirectionMarker("ab", 1, ChatComposerConfig.MARK_ZWNJ);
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
        ChatComposerHooks.remapEntityRangesForReplacements(
                offsets, lengths, Collections.singletonList(new int[]{3, 13, 5}));
        assertEquals(0, offsets[0]);
        assertEquals(2, lengths[0]);
        assertEquals(9, offsets[1]);
        assertEquals(4, lengths[1]);
        assertEquals(18, offsets[2]);
        assertEquals(4, lengths[2]);

        int[] wrapOff = new int[]{0};
        int[] wrapLen = new int[]{27};
        ChatComposerHooks.remapEntityRangesForReplacements(
                wrapOff, wrapLen, Arrays.asList(new int[]{3, 13, 5}));
        assertEquals(0, wrapOff[0]);
        assertEquals(22, wrapLen[0]);
    }

    @Test
    public void stickerScaleDoesNotCompoundAcrossRepeatedOnMeasurePasses() {
        ChatScreenHooks.StickerScaleState state = new ChatScreenHooks.StickerScaleState();
        Object msg = new Object();

        float[] pass1 = ChatScreenHooks.computeScaledStickerSize(state, msg, 400f, 400f, 0.75f);
        assertNotNull(pass1);
        assertEquals(300f, pass1[0], 0.01f);
        assertEquals(300f, pass1[1], 0.01f);

        for (int i = 0; i < 5; i++) {
            float[] repeat = ChatScreenHooks.computeScaledStickerSize(state, msg, 300f, 300f, 0.75f);
            assertNull(repeat);
        }

        float[] restored = ChatScreenHooks.computeScaledStickerSize(state, msg, 300f, 300f, 1.0f);
        assertNotNull(restored);
        assertEquals(400f, restored[0], 0.01f);
        assertEquals(400f, restored[1], 0.01f);
    }

    @Test
    public void stickerCacheGuardAndCropFailureWindowWorkCorrectly() {
        assertTrue(ChatScreenHooks.shouldProtectStickerFileDelete("/data/cache/sticker_1.tgs", "globalQueue"));
        assertTrue(ChatScreenHooks.shouldProtectStickerFileDelete("/data/files/stickers/a.webp", "stageQueue"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete("/data/files/stickers/a.webp", "main"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete("/data/TeleVipNext/temp.webp", "cacheCleaner"));
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete("/data/cache/foo.tmp", "globalQueue"));

        assertTrue(ChatComposerHooks.isRecentCropFailureActive(1000L, 5000L));
        assertFalse(ChatComposerHooks.isRecentCropFailureActive(1000L, 25000L));
        assertFalse(ChatComposerHooks.isRecentCropFailureActive(0L, 5000L));
        assertEquals(6, ChatComposerConfig.computeDirectionMarkerInsertOffset("Hello\nWorld", 8, ChatComposerConfig.MARK_RLM));
    }

    @Test
    public void chatUxExtractsMentionByIdTokensAndSerializes() {
        List<ChatComposerConfig.MentionToken> tokens = ChatComposerConfig.findMentionByIdTokens(
                "Ping @123456789 and tg://user?id=987654321 not email@123456 or @123");
        assertEquals(2, tokens.size());
        assertEquals(123456789L, tokens.get(0).userId);
        assertEquals(987654321L, tokens.get(1).userId);

        ChatComposerConfig.State st = new ChatComposerConfig.State();
        st.enabled = true;
        st.useNormalPaste = true;
        st.hideKeyboardOnScroll = true;
        st.composerTextDirectionMenu = true;
        st.guardPhotoCropAndCaptions = true;
        ChatComposerConfig.State parsed = ChatComposerConfig.deserialize(ChatComposerConfig.serialize(st));
        assertTrue(parsed.enabled);
        assertTrue(parsed.useNormalPaste);
        assertTrue(parsed.hideKeyboardOnScroll);
        assertTrue(parsed.composerTextDirectionMenu);
        assertTrue(parsed.guardPhotoCropAndCaptions);
        assertEquals("On (5)", ChatComposerConfig.formatSummaryLabel(parsed, "On", "Off"));
    }

    @Test
    public void stickerCacheAllowsGenericCacheWebpCropGuardScopesPathAndMalformedEventsSurvive() {
        assertFalse(ChatScreenHooks.shouldProtectStickerFileDelete("/data/cache/avatar_123.webp", "globalQueue"));
        assertTrue(ChatScreenHooks.shouldProtectStickerFileDelete("/data/cache/sticker_123.webp", "globalQueue"));

        assertFalse(ChatComposerHooks.shouldBlockCropFailedSend("/tmp/a.jpg", null, "/tmp/b.jpg"));
        assertTrue(ChatComposerHooks.shouldBlockCropFailedSend("/tmp/a.jpg", null, "/tmp/a.jpg"));
        assertFalse(ChatComposerHooks.shouldBlockCropFailedSend(null, null, "/tmp/report.pdf"));
        assertTrue(ChatComposerHooks.shouldBlockCropFailedSend(null, new Object(), "/tmp/a.jpg"));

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
