package com.magiii.televipnext.features.chats;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;

public class ChatUxTest {

    @Test
    public void chatUxConfigWave2RoundTripAndStickerScaleNormalization() {
        ChatUxConfig.State st = new ChatUxConfig.State();
        st.enabled = true;
        st.disableDoubleTapReaction = true;
        st.turnOffReactionEffects = true;
        st.hideGreetingStickers = true;
        st.hideTranslateBar = true;
        st.hideChannelBarButtons = true;
        st.hideSendAsButton = true;
        st.hideTimeOnStickers = true;
        st.stickerScalePercent = 72; // clamps to nearest preset 75
        st.keepDownloadedStickers = true;
        st.defaultHideSenderForward = true;
        st.composerTextDirectionMenu = true;
        st.guardPhotoCropAndCaptions = true;

        ChatUxConfig.State restored = ChatUxConfig.deserialize(ChatUxConfig.serialize(st));
        assertTrue(restored.disableDoubleTapReaction);
        assertTrue(restored.turnOffReactionEffects);
        assertTrue(restored.hideGreetingStickers);
        assertTrue(restored.hideTranslateBar);
        assertTrue(restored.hideChannelBarButtons);
        assertTrue(restored.hideSendAsButton);
        assertTrue(restored.hideTimeOnStickers);
        assertEquals(75, restored.stickerScalePercent);
        assertTrue(restored.keepDownloadedStickers);
        assertTrue(restored.defaultHideSenderForward);
        assertTrue(restored.composerTextDirectionMenu);
        assertTrue(restored.guardPhotoCropAndCaptions);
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
        // Original: "Hi @123456789 bold and link"
        // Replace "@123456789" [3..13) (len 10) with "Alice" (len 5) -> delta = -5
        int[] offsets = new int[]{0, 14, 23}; // "Hi", "bold", "link"
        int[] lengths = new int[]{2, 4, 4};
        ChatUxHooks.remapEntityRangesForReplacements(
                offsets, lengths, Collections.singletonList(new int[]{3, 13, 5}));
        assertEquals(0, offsets[0]);
        assertEquals(2, lengths[0]);
        assertEquals(9, offsets[1]);
        assertEquals(4, lengths[1]);
        assertEquals(18, offsets[2]);
        assertEquals(4, lengths[2]);

        // Wrapping entity [0..27) shrinks by 5 -> [0..22)
        int[] wrapOff = new int[]{0};
        int[] wrapLen = new int[]{27};
        ChatUxHooks.remapEntityRangesForReplacements(
                wrapOff, wrapLen, Arrays.asList(new int[]{3, 13, 5}));
        assertEquals(0, wrapOff[0]);
        assertEquals(22, wrapLen[0]);
    }

    @Test
    public void stickerScaleDoesNotCompoundAcrossRepeatedOnMeasurePasses() {
        ChatUxHooks.StickerScaleState state = new ChatUxHooks.StickerScaleState();
        Object msg = new Object();

        float[] pass1 = ChatUxHooks.computeScaledStickerSize(state, msg, 400f, 400f, 0.75f);
        assertNotNull(pass1);
        assertEquals(300f, pass1[0], 0.01f);
        assertEquals(300f, pass1[1], 0.01f);

        // Subsequent onMeasure passes reading back 300x300 MUST NOT shrink again to 225x225!
        for (int i = 0; i < 5; i++) {
            float[] repeat = ChatUxHooks.computeScaledStickerSize(state, msg, 300f, 300f, 0.75f);
            assertNull(repeat);
        }

        // Restoring scale to 100% cleanly returns baseline 400x400
        float[] restored = ChatUxHooks.computeScaledStickerSize(state, msg, 300f, 300f, 1.0f);
        assertNotNull(restored);
        assertEquals(400f, restored[0], 0.01f);
        assertEquals(400f, restored[1], 0.01f);
    }

    @Test
    public void stickerCacheGuardAndCropFailureWindowWorkCorrectly() {
        assertTrue(ChatUxHooks.shouldProtectStickerFileDelete("/data/cache/sticker_1.tgs", "globalQueue"));
        assertTrue(ChatUxHooks.shouldProtectStickerFileDelete("/data/files/stickers/a.webp", "stageQueue"));
        assertFalse(ChatUxHooks.shouldProtectStickerFileDelete("/data/files/stickers/a.webp", "main"));
        assertFalse(ChatUxHooks.shouldProtectStickerFileDelete("/data/TeleVipNext/temp.webp", "cacheCleaner"));
        assertFalse(ChatUxHooks.shouldProtectStickerFileDelete("/data/cache/foo.tmp", "globalQueue"));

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
        st.disablePullToNextTopic = true;
        st.hideChannelShareButton = true;
        st.hideReactionsUnderMessages = true;
        ChatUxConfig.State parsed = ChatUxConfig.deserialize(ChatUxConfig.serialize(st));
        assertTrue(parsed.enabled);
        assertTrue(parsed.useNormalPaste);
        assertTrue(parsed.disablePullToNextTopic);
        assertTrue(parsed.hideChannelShareButton);
        assertTrue(parsed.hideReactionsUnderMessages);
        assertEquals("On (6)", ChatUxConfig.formatSummaryLabel(parsed, "On", "Off"));
    }

    @Test
    public void stickerCacheAllowsGenericCacheWebpCropGuardScopesPathAndMalformedEventsSurvive() {
        assertFalse(ChatUxHooks.shouldProtectStickerFileDelete("/data/cache/avatar_123.webp", "globalQueue"));
        assertTrue(ChatUxHooks.shouldProtectStickerFileDelete("/data/cache/sticker_123.webp", "globalQueue"));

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
