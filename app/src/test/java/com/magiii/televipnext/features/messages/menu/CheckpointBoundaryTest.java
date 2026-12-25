package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class CheckpointBoundaryTest {
    private ReadingCheckpoint cp(int id, long group) {
        return new ReadingCheckpoint(0, -100, 0, id, group, "", "", 0);
    }
    private CheckpointBoundary item(int id, long group) {
        return new CheckpointBoundary(id, group, false);
    }
    @Test public void missingMessageUsesNearestOlderMessage() {
        CheckpointBoundary b = CheckpointBoundary.locate(cp(50, 0),
                Arrays.asList(item(70, 0), item(52, 0), item(48, 7), item(40, 0)), null, false);
        assertEquals(48, b.id);
        assertEquals(7, b.group);
        assertFalse(b.before);
    }
    @Test public void exactOrSurvivingAlbumTakesPriority() {
        assertEquals(50, CheckpointBoundary.locate(cp(50, 0),
                Arrays.asList(item(70, 0), item(50, 0), item(48, 0)), null, false).id);
        CheckpointBoundary b = CheckpointBoundary.locate(cp(50, 99),
                Arrays.asList(item(70, 0), item(51, 99), item(48, 0)), null, false);
        assertEquals(51, b.id);
        assertEquals(99, b.group);
    }
    @Test public void partialWindowDoesNotGuessDeletedPosition() {
        assertEquals(50, CheckpointBoundary.locate(cp(50, 0),
                Arrays.asList(item(40, 0), item(35, 0)), null, false).id);
        assertEquals(50, CheckpointBoundary.locate(cp(50, 0),
                Collections.emptyList(), null, false).id);
    }
    @Test public void verifiedNewestDeletionAndOldestBoundary() {
        CheckpointBoundary previous = item(48, 0);
        assertEquals(48, CheckpointBoundary.locate(cp(50, 0),
                Arrays.asList(item(48, 0), item(40, 0)), previous, false).id);
        CheckpointBoundary first = CheckpointBoundary.locate(cp(50, 0),
                Arrays.asList(item(70, 0), item(52, 0)), null, true);
        assertEquals(52, first.id);
        assertTrue(first.before);
    }
    @Test public void subsequentDeletionReplacesStaleBoundary() {
        assertEquals(48, CheckpointBoundary.locate(cp(50, 0),
                Arrays.asList(item(70, 0), item(48, 0)), item(49, 0), false).id);
    }
}
