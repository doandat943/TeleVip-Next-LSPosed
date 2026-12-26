package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CheckpointHistoryLookupTest {

    private static ReadingCheckpoint cp(long dialogId, long topicId, int messageId, long groupedId) {
        return new ReadingCheckpoint(0, dialogId, topicId, messageId, groupedId, "Chat", "Snippet", 1L);
    }

    @Test
    public void isLookupEligible_guardsInvalidAndEncryptedDialogs() {
        assertFalse(CheckpointHistoryLookup.isLookupEligible(null));
        assertFalse(CheckpointHistoryLookup.isLookupEligible(cp(0L, 0L, 10, 0L)));
        assertFalse(CheckpointHistoryLookup.isLookupEligible(cp(12345L, 0L, 0, 0L)));
        assertFalse(CheckpointHistoryLookup.isLookupEligible(cp(12345L, 0L, -5, 0L)));
        assertFalse(CheckpointHistoryLookup.isLookupEligible(
                cp(GhostPeerResolver.makeEncryptedDialogId(42), 0L, 10, 0L)));
        assertFalse(CheckpointHistoryLookup.isLookupEligible(
                cp(-100123456L, (long) Integer.MAX_VALUE + 1L, 10, 0L)));

        assertTrue(CheckpointHistoryLookup.isLookupEligible(cp(12345L, 0L, 10, 0L)));
        assertTrue(CheckpointHistoryLookup.isLookupEligible(cp(-100123456L, 0L, 10, 0L)));
        assertTrue(CheckpointHistoryLookup.isLookupEligible(cp(-100123456L, 77L, 10, 0L)));
    }

    @Test
    public void offsetComputation_handlesOlderNewerAndMaxValue() {
        assertEquals(51, CheckpointHistoryLookup.computeOffsetId(50, false));
        assertEquals(Integer.MAX_VALUE, CheckpointHistoryLookup.computeOffsetId(Integer.MAX_VALUE, false));
        assertEquals(50, CheckpointHistoryLookup.computeOffsetId(50, true));
        assertEquals(0, CheckpointHistoryLookup.computeAddOffset(false));
        assertEquals(-1, CheckpointHistoryLookup.computeAddOffset(true));
    }

    @Test
    public void pickBoundaryFromMessage_classifiesExactAlbumOlderNewerAndFiltersOutOfRange() {
        ReadingCheckpoint single = cp(-100L, 0L, 50, 0L);
        assertNull(CheckpointHistoryLookup.pickBoundaryFromMessage(single, 0, 0L, false));
        assertNull(CheckpointHistoryLookup.pickBoundaryFromMessage(single, 55, 0L, false));
        assertNull(CheckpointHistoryLookup.pickBoundaryFromMessage(single, 45, 0L, true));

        CheckpointBoundary older = CheckpointHistoryLookup.pickBoundaryFromMessage(single, 48, 7L, false);
        assertNotNull(older);
        assertEquals(48, older.id);
        assertEquals(7L, older.group);
        assertFalse(older.before);

        CheckpointBoundary newer = CheckpointHistoryLookup.pickBoundaryFromMessage(single, 52, 0L, true);
        assertNotNull(newer);
        assertEquals(52, newer.id);
        assertTrue(newer.before);

        CheckpointBoundary exactNewer = CheckpointHistoryLookup.pickBoundaryFromMessage(single, 50, 0L, true);
        assertNotNull(exactNewer);
        assertEquals(50, exactNewer.id);
        assertFalse(exactNewer.before);

        ReadingCheckpoint album = cp(-100L, 0L, 50, 999L);
        CheckpointBoundary sibling = CheckpointHistoryLookup.pickBoundaryFromMessage(album, 51, 999L, true);
        assertNotNull(sibling);
        assertEquals(51, sibling.id);
        assertEquals(999L, sibling.group);
        assertFalse(sibling.before);
    }
}
