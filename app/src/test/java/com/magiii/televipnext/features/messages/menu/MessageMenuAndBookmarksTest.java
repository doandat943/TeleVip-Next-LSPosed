package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.features.menus.MenuHubConfig;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MessageMenuAndBookmarksTest {

    @Test
    public void menuConfig_roundTripAndNativeCapturePruning() {
        MessageMenuConfig.State s = new MessageMenuConfig.State();
        s.hiddenNativeOptionIds.add(23); // Report
        s.hiddenNativeOptionIds.add(13); // Pin (also captures/prunes Unpin 14)

        String json = MessageMenuConfig.serialize(s);
        MessageMenuConfig.State restored = MessageMenuConfig.deserialize(json);

        assertEquals(2, restored.hiddenNativeOptionIds.size());
        assertTrue(restored.hiddenNativeOptionIds.contains(23));
        assertTrue(restored.hiddenNativeOptionIds.contains(13));

        MessageMenuConfig.State malformed = MessageMenuConfig.deserialize("{broken");
        assertTrue(malformed.hiddenNativeOptionIds.isEmpty());

        List<String> items = new ArrayList<>(Arrays.asList(" Reply ", "Report", "Unpin", "Translate"));
        List<Integer> opts = new ArrayList<>(Arrays.asList(8, 23, 14, 29));
        List<Integer> icons = new ArrayList<>(Arrays.asList(108, 123, 114, 129));
        List<MessageMenuConfig.CapturedNativeOption> outHidden = new ArrayList<>();
        List<MessageMenuConfig.CapturedNativeOption> outVisible = new ArrayList<>();

        int removed = MessageMenuConfig.pruneAndCaptureHiddenNativeOptions(
                items, opts, icons, restored.hiddenNativeOptionIds, outHidden, outVisible);
        assertEquals(2, removed);
        assertEquals(Arrays.asList(" Reply ", "Translate"), items);
        assertEquals(Arrays.asList(8, 29), opts);
        assertEquals(Arrays.asList(108, 129), icons);

        assertEquals(2, outHidden.size());
        assertEquals(23, outHidden.get(0).optionId);
        assertEquals("Report", outHidden.get(0).label);
        assertEquals(123, outHidden.get(0).iconRes);
        assertEquals(14, outHidden.get(1).optionId);
        assertEquals("Unpin", outHidden.get(1).label);
        assertEquals(114, outHidden.get(1).iconRes);

        assertEquals(2, outVisible.size());
        assertEquals(8, outVisible.get(0).optionId);
        assertEquals("Reply", outVisible.get(0).label);
        assertEquals(108, outVisible.get(0).iconRes);
        assertEquals(29, outVisible.get(1).optionId);
        assertEquals("Translate", outVisible.get(1).label);
        assertEquals(129, outVisible.get(1).iconRes);

        // Captures visible options even when hiddenIds is empty
        List<MessageMenuConfig.CapturedNativeOption> allVis = new ArrayList<>();
        assertEquals(0, MessageMenuConfig.pruneAndCaptureHiddenNativeOptions(
                items, opts, icons, Collections.emptySet(), null, allVis));
        assertEquals(2, allVis.size());
    }

    @Test
    public void stripUrls_removesLinksCleanly() {
        String raw = "Check https://t.me/test?utm=1 and www.example.com\nNext line tg://resolve?domain=abc ok";
        assertEquals("Check and\nNext line ok", MessageMenuConfig.stripUrls(raw));
    }

    @Test
    public void bookmarksStore_serializationRoundTrip() {
        MessageBookmarksStore.State st = new MessageBookmarksStore.State();
        st.entries.add(new MessageBookmarksStore.BookmarkEntry(
                0, -100123456L, 42, "Dev Group", "Alice", "Important note", 1700000000000L));
        String json = MessageBookmarksStore.serialize(st);
        MessageBookmarksStore.State parsed = MessageBookmarksStore.deserialize(json);
        assertEquals(1, parsed.entries.size());
        MessageBookmarksStore.BookmarkEntry e = parsed.entries.get(0);
        assertEquals(-100123456L, e.dialogId);
        assertEquals(42, e.messageId);
        assertEquals("Dev Group", e.chatTitle);
        assertEquals("Important note", e.snippet);
    }

    @Test
    public void resolveAccountSafePreservesAccountZeroWhenSwitchingBack() {
        assertEquals(0, MessageMenuHooks.resolveAccountSafe(0, 2));
        assertEquals(1, MessageMenuHooks.resolveAccountSafe(1, 0));
        assertEquals(2, MessageMenuHooks.resolveAccountSafe(-1, 2));
        assertEquals(0, MessageMenuHooks.resolveAccountSafe(-1, -1));
    }

    @Test
    public void customizableNativeOptionsAndPairedExpansionWork() {
        List<Integer> expectedIds = Arrays.asList(8, 2, 3, 22, 13, 1, 4, 10, 11, 9, 12, 6, 23, 27, 29, 30, 32);
        assertEquals(expectedIds.size(), MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.size());
        for (Integer id : expectedIds) {
            assertTrue("Missing option ID " + id, MessageMenuConfig.CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(id));
        }

        assertNotNull(MessageMenuConfig.getOptionLabelKey(22));
        assertNotNull(MessageMenuConfig.getOptionLabelKey(3));
        assertNotNull(MessageMenuConfig.getOptionLabelKey(30));
        assertNull(MessageMenuConfig.getOptionLabelKey(999));

        Set<Integer> expandedPin = MessageMenuConfig.expandHiddenOptionIds(Collections.singleton(13));
        assertTrue(expandedPin.contains(13));
        assertTrue(expandedPin.contains(14));

        Set<Integer> expandedGallery = MessageMenuConfig.expandHiddenOptionIds(Collections.singleton(4));
        assertTrue(expandedGallery.contains(4));
        assertTrue(expandedGallery.contains(7));

        List<String> items = new ArrayList<>(Arrays.asList("Unpin", "SaveGal2", "Copy"));
        List<Integer> opts = new ArrayList<>(Arrays.asList(14, 7, 3));
        List<Integer> icons = new ArrayList<>(Arrays.asList(114, 107, 103));
        Set<Integer> hidden = new LinkedHashSet<>(Arrays.asList(13, 4));
        int removed = MessageMenuConfig.pruneHiddenNativeOptions(items, opts, icons, hidden);
        assertEquals(2, removed);
        assertEquals(Collections.singletonList("Copy"), items);
        assertEquals(Collections.singletonList(3), opts);

        assertEquals(13, MessageMenuConfig.canonicalNativeOptionId(14));
        assertEquals(4, MessageMenuConfig.canonicalNativeOptionId(7));
        assertEquals(8, MessageMenuConfig.canonicalNativeOptionId(8));
        assertEquals(MessageMenuConfig.getOptionLabelKey(13), MessageMenuConfig.getOptionLabelKey(14));
    }

    @Test
    public void nativeOptionOrdering_persistsMovesSortsCapturedAndPreservesUnlistedSlots() {
        MessageMenuConfig.State s = new MessageMenuConfig.State();
        List<Integer> visible = Arrays.asList(8, 2, 3, 22, 13, 1);

        // Moving Reply earlier at index 0 is a no-op
        assertFalse(MessageMenuConfig.moveVisibleNativeOption(s, visible, 8, -1));
        assertTrue(s.nativeOptionOrder.isEmpty());

        // Jump Copy (3) to first -> [3, 8, 2, ...]
        assertTrue(MessageMenuConfig.moveVisibleNativeOption(s, visible, 3, Integer.MIN_VALUE));
        String json = MessageMenuConfig.serialize(s);
        assertTrue(json.contains("\"nativeOptionOrder\""));
        MessageMenuConfig.State restored = MessageMenuConfig.deserialize(json);
        assertEquals(Integer.valueOf(3), MessageMenuConfig.getOrderedCustomizableNativeIds(restored).get(0));

        // Reorder live popup lists while keeping unlisted option 999 pinned in its original slot (index 2)
        // and mapping paired option 14 (Unpin) -> 13 (Pin)
        List<String> items = new ArrayList<>(Arrays.asList("Reply", "Forward", "SelectUnlisted", "Unpin", "Copy"));
        List<Integer> opts = new ArrayList<>(Arrays.asList(8, 2, 999, 14, 3));
        List<Integer> icons = new ArrayList<>(Arrays.asList(108, 102, 199, 114, 103));
        MessageMenuConfig.reorderNativeOptions(items, opts, icons, restored.nativeOptionOrder);

        assertEquals(Arrays.asList("Copy", "Reply", "SelectUnlisted", "Forward", "Unpin"), items);
        assertEquals(Arrays.asList(3, 8, 999, 2, 14), opts);
        assertEquals(Arrays.asList(103, 108, 199, 102, 114), icons);

        // Sort captured hidden options using same custom order
        List<MessageMenuConfig.CapturedNativeOption> captured = new ArrayList<>(Arrays.asList(
                new MessageMenuConfig.CapturedNativeOption(14, "Unpin"),
                new MessageMenuConfig.CapturedNativeOption(8, "Reply"),
                new MessageMenuConfig.CapturedNativeOption(3, "Copy")));
        MessageMenuConfig.sortCapturedNativeOptions(captured, restored.nativeOptionOrder);
        assertEquals(3, captured.get(0).optionId);
        assertEquals(8, captured.get(1).optionId);
        assertEquals(14, captured.get(2).optionId);
    }

    @Test
    public void threeStateNativeRouting_supportsPinUnpinHideAndModeHubVsFlat() {
        MessageMenuConfig.State s = new MessageMenuConfig.State();
        // Native items default to Pinned & not Hidden (even via paired ID 14 -> 13)
        assertTrue(MessageMenuConfig.isNativePinned(s, 8));
        assertTrue(MessageMenuConfig.isNativePinned(s, 14));
        assertFalse(MessageMenuConfig.isNativeHidden(s, 13));

        // Unpin Unpin(14) -> canonical 13 moves to unpinnedNativeOptionIds; hide Report(23)
        assertFalse(MessageMenuConfig.toggleNativePin(s, 14));
        assertFalse(MessageMenuConfig.isNativePinned(s, 13));
        assertTrue(s.unpinnedNativeOptionIds.contains(13));

        MessageMenuConfig.setNativeHidden(s, 23, true);
        assertTrue(MessageMenuConfig.isNativeHidden(s, 23));

        // Hiding an unpinned item removes it from unpinned set (strictly disjoint)
        MessageMenuConfig.setNativeHidden(s, 14, true);
        assertFalse(s.unpinnedNativeOptionIds.contains(13));
        assertTrue(s.hiddenNativeOptionIds.contains(13));
        // Unhiding returns cleanly to default Pinned state
        MessageMenuConfig.setNativeHidden(s, 14, false);
        assertTrue(MessageMenuConfig.isNativePinned(s, 14));

        // Unpin Copy(3) & Forward(2) for routing + serialization tests
        assertFalse(MessageMenuConfig.toggleNativePin(s, 3));
        String json = MessageMenuConfig.serialize(s);
        assertTrue(json.contains("\"unpinnedNativeOptionIds\""));
        MessageMenuConfig.State restored = MessageMenuConfig.deserialize(json);
        assertTrue(restored.hiddenNativeOptionIds.contains(23));
        assertTrue(restored.unpinnedNativeOptionIds.contains(3));

        // MODE_HUB prunes both hidden (23) and unpinned (3) from outer menu,
        // while capturing active (Reply 8 + Copy 3) into outActive and Report(23) into outHidden
        List<String> hubItems = new ArrayList<>(Arrays.asList("Reply", "Copy", "Report"));
        List<Integer> hubOpts = new ArrayList<>(Arrays.asList(8, 3, 23));
        List<Integer> hubIcons = new ArrayList<>(Arrays.asList(108, 103, 123));
        List<MessageMenuConfig.CapturedNativeOption> hubActive = new ArrayList<>();
        List<MessageMenuConfig.CapturedNativeOption> hubHidden = new ArrayList<>();
        int hubRemoved = MessageMenuConfig.applyNativeMenuConfig(
                hubItems, hubOpts, hubIcons, restored, 0 /* MODE_HUB */, hubActive, hubHidden);
        assertEquals(2, hubRemoved);
        assertEquals(Collections.singletonList("Reply"), hubItems);
        assertEquals(Collections.singletonList(8), hubOpts);
        assertEquals(2, hubActive.size());
        assertEquals(3, hubActive.get(1).optionId);
        assertEquals(1, hubHidden.size());
        assertEquals(23, hubHidden.get(0).optionId);

        // MODE_FLAT (Direct List) only prunes hidden (23) and keeps unpinned (3) in outer menu
        List<String> flatItems = new ArrayList<>(Arrays.asList("Reply", "Copy", "Report"));
        List<Integer> flatOpts = new ArrayList<>(Arrays.asList(8, 3, 23));
        List<Integer> flatIcons = new ArrayList<>(Arrays.asList(108, 103, 123));
        int flatRemoved = MessageMenuConfig.applyNativeMenuConfig(
                flatItems, flatOpts, flatIcons, restored, 1 /* MODE_FLAT */, null, null);
        assertEquals(1, flatRemoved);
        assertEquals(Arrays.asList("Reply", "Copy"), flatItems);
        assertEquals(Arrays.asList(8, 3), flatOpts);
    }

    @Test
    public void replyInPrivateAndCodePointSafeTruncation_behaveCorrectly() {
        assertTrue(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, -100123L, 55, true, false, false, false, 777L));
        assertFalse(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, -100123L, 55, true, false, false, true, 777L));
        assertFalse(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, 777L, 55, true, false, false, false, 777L));
        assertFalse(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, -100123L, 55, true, false, false, false, 0L));

        assertEquals("ab\u2026", MessageMenuHooks.truncateCodePointSafe("ab\uD83D\uDE00cd", 3));
        assertEquals("ab\uD83D\uDE00\u2026", MessageMenuHooks.truncateCodePointSafe("ab\uD83D\uDE00cd", 4));
        assertEquals("abc", MessageMenuHooks.truncateCodePointSafe("abc", 3));
        assertEquals("\u2026", MessageMenuHooks.truncateCodePointSafe("\uD83D\uDE00", 1));
    }

    @Test
    public void readingCheckpoints_serializePerTopicAndMatchAlbumBottomRowOnly() {
        MessageBookmarksStore.State st = new MessageBookmarksStore.State();
        st.entries.add(new MessageBookmarksStore.BookmarkEntry(
                0, -100999L, 77L, 120, "Forum", "", "Topic bookmark", 1700000001000L));
        MessageBookmarksStore.ReadingCheckpoint mainCp = new MessageBookmarksStore.ReadingCheckpoint(
                0, -100999L, 0L, 50, 0L, "Forum", "Main read here", 1700000002000L);
        MessageBookmarksStore.ReadingCheckpoint topicCp = new MessageBookmarksStore.ReadingCheckpoint(
                0, -100999L, 77L, 125, 987654321L, "Forum", "Album read here", 1700000003000L);
        st.checkpoints.put(MessageBookmarksStore.checkpointKey(0, -100999L, 0L), mainCp);
        st.checkpoints.put(MessageBookmarksStore.checkpointKey(0, -100999L, 77L), topicCp);

        String json = MessageBookmarksStore.serialize(st);
        MessageBookmarksStore.State parsed = MessageBookmarksStore.deserialize(json);

        assertEquals(1, parsed.entries.size());
        assertEquals(77L, parsed.entries.get(0).topicId);
        assertEquals(2, parsed.checkpoints.size());

        MessageBookmarksStore.ReadingCheckpoint restoredMain =
                parsed.checkpoints.get(MessageBookmarksStore.checkpointKey(0, -100999L, 0L));
        MessageBookmarksStore.ReadingCheckpoint restoredTopic =
                parsed.checkpoints.get(MessageBookmarksStore.checkpointKey(0, -100999L, 77L));
        assertNotNull(restoredMain);
        assertNotNull(restoredTopic);
        assertEquals(50, restoredMain.messageId);
        assertEquals(0L, restoredMain.groupedId);
        assertEquals(125, restoredTopic.messageId);
        assertEquals(987654321L, restoredTopic.groupedId);

        // Single-message checkpoint attaches only to exact message ID
        assertTrue(ReadingCheckpointRenderer.shouldAttachDividerToCell(restoredMain, 50, 0L, false, 0));
        assertFalse(ReadingCheckpointRenderer.shouldAttachDividerToCell(restoredMain, 51, 0L, false, 0));

        // Album checkpoint attaches ONLY to bottom-row cells (POSITION_FLAG_BOTTOM = 8) when position is available
        assertFalse(ReadingCheckpointRenderer.shouldAttachDividerToCell(restoredTopic, 125, 987654321L, true, 4 /* TOP */));
        assertTrue(ReadingCheckpointRenderer.shouldAttachDividerToCell(restoredTopic, 126, 987654321L, true, 8 /* BOTTOM */));
        assertFalse(ReadingCheckpointRenderer.shouldAttachDividerToCell(restoredTopic, 126, 111111L, true, 8 /* other album */));
        // Fallback when position metadata is absent matches exact saved messageId
        assertTrue(ReadingCheckpointRenderer.shouldAttachDividerToCell(restoredTopic, 125, 987654321L, false, 0));
        assertFalse(ReadingCheckpointRenderer.shouldAttachDividerToCell(restoredTopic, 126, 987654321L, false, 0));

        // Message menu action availability
        assertTrue(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_READING_CHECKPOINT, 0, -100999L, 125, false, true, false, false, 0L));
        assertFalse(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_READING_CHECKPOINT, 0, 0L, 125, false, true, false, false, 0L));
    }

    @SuppressWarnings("unused")
    private static final class FakeDecoration {
        void a(android.graphics.Rect outRect, android.view.View view, android.view.ViewGroup parent, Object state) {}
    }

    @Test
    public void readingCheckpointRenderer_findsObfuscatedItemOffsetsBySignature() {
        assertNotNull(ReadingCheckpointRenderer.findGetItemOffsetsMethod(
                FakeDecoration.class, android.widget.FrameLayout.class));
    }
}
