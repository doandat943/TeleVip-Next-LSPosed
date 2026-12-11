package com.magiii.televipnext.features.messages;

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
    public void menuConfig_roundTripAndNativePruning() {
        MessageMenuConfig.State s = new MessageMenuConfig.State();
        s.enabled = true;
        s.saveToSavedMessages = true;
        s.repeatMessage = false;
        s.replyInPrivate = true;
        s.hiddenNativeOptionIds.add(23); // Report
        s.hiddenNativeOptionIds.add(29); // Translate

        String json = MessageMenuConfig.serialize(s);
        MessageMenuConfig.State restored = MessageMenuConfig.deserialize(json);

        assertTrue(restored.enabled);
        assertTrue(restored.saveToSavedMessages);
        assertFalse(restored.repeatMessage);
        assertTrue(restored.replyInPrivate);
        assertTrue(restored.hiddenNativeOptionIds.contains(23));
        assertTrue(restored.hiddenNativeOptionIds.contains(29));

        List<String> items = new ArrayList<>(Arrays.asList("Reply", "Report", "Copy", "Translate"));
        List<Integer> opts = new ArrayList<>(Arrays.asList(8, 23, 3, 29));
        List<Integer> icons = new ArrayList<>(Arrays.asList(108, 123, 103, 129));
        int removed = MessageMenuConfig.pruneHiddenNativeOptions(items, opts, icons, restored.hiddenNativeOptionIds);
        assertEquals(2, removed);
        assertEquals(Arrays.asList("Reply", "Copy"), items);
        assertEquals(Arrays.asList(8, 3), opts);
        assertEquals(Arrays.asList(108, 103), icons);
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

        MessageMenuConfig.State disabledWithHidden = new MessageMenuConfig.State();
        disabledWithHidden.enabled = false;
        disabledWithHidden.hiddenNativeOptionIds.add(13);
        disabledWithHidden.hiddenNativeOptionIds.add(4);
        assertEquals("-2", MessageMenuConfig.formatSummaryLabel(disabledWithHidden, "On", "Off"));
    }
}
