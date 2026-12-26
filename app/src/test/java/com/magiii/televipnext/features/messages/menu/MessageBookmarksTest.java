package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.features.menus.MenuHubConfig;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class MessageBookmarksTest {
    @Test
    public void readingCheckpointRenderer_refreshesLabelWhenNullOrLanguageChanges() {
        String[] values = {null, "en", "vi"};
        for (String label : values) {
            for (String language : values) {
                for (String cachedLanguage : values) {
                    boolean expected = label == null || !java.util.Objects.equals(language, cachedLanguage);
                    assertEquals(expected,
                            ReadingCheckpointRenderer.shouldRefreshLabel(label, language, cachedLanguage));
                }
            }
        }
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
        // Before-boundary album checkpoint attaches ONLY to top-row cells (POSITION_FLAG_TOP = 4)
        assertTrue(ReadingCheckpointRenderer.shouldAttachDividerToCell(
                125, 987654321L, true, 125, 987654321L, true, ReadingCheckpointRenderer.POSITION_FLAG_TOP));
        assertFalse(ReadingCheckpointRenderer.shouldAttachDividerToCell(
                125, 987654321L, true, 126, 987654321L, true, ReadingCheckpointRenderer.POSITION_FLAG_BOTTOM));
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
