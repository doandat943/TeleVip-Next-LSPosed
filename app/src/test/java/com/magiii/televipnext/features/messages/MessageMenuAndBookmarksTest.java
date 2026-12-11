package com.magiii.televipnext.features.messages;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MessageMenuAndBookmarksTest {

    @Test
    public void menuConfig_roundTripAndNativePruning() {
        MessageMenuConfig.State s = new MessageMenuConfig.State();
        s.enabled = true;
        s.saveToSavedMessages = true;
        s.repeatMessage = false;
        s.replyInPrivate = true;
        s.hiddenNativeOptionIds.add(16); // Report
        s.hiddenNativeOptionIds.add(24); // Translate

        String json = MessageMenuConfig.serialize(s);
        MessageMenuConfig.State restored = MessageMenuConfig.deserialize(json);

        assertTrue(restored.enabled);
        assertTrue(restored.saveToSavedMessages);
        assertFalse(restored.repeatMessage);
        assertTrue(restored.replyInPrivate);
        assertTrue(restored.hiddenNativeOptionIds.contains(16));
        assertTrue(restored.hiddenNativeOptionIds.contains(24));

        List<String> items = new ArrayList<>(Arrays.asList("Reply", "Report", "Copy", "Translate"));
        List<Integer> opts = new ArrayList<>(Arrays.asList(1, 16, 3, 24));
        List<Integer> icons = new ArrayList<>(Arrays.asList(101, 116, 103, 124));
        int removed = MessageMenuConfig.pruneHiddenNativeOptions(items, opts, icons, restored.hiddenNativeOptionIds);
        assertEquals(2, removed);
        assertEquals(Arrays.asList("Reply", "Copy"), items);
        assertEquals(Arrays.asList(1, 3), opts);
        assertEquals(Arrays.asList(101, 103), icons);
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
}
