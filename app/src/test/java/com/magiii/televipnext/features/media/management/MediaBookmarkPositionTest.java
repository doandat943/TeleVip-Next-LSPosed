package com.magiii.televipnext.features.media.management;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class MediaBookmarkPositionTest {
    private static MediaEntry m(int id) {
        return new MediaEntry(new MediaKey(7, -1234L, id), 0L, id, null);
    }
    private static MediaKey key(int id) {
        return m(id).key;
    }
    private static List<MediaEntry> list(int... ids) {
        MediaEntry[] items = new MediaEntry[ids.length];
        for (int i = 0; i < ids.length; i++) items[i] = m(ids[i]);
        return Arrays.asList(items);
    }

    @Test public void exactBookmarkStaysOnOriginalMedia() {
        MediaBookmarkPosition.Marker at = MediaBookmarkPosition.locate(
                list(24124, 24097, 23979), key(24097), true, true);
        assertNotNull(at);
        assertEquals(MediaBookmarkPosition.EXACT, at.kind);
        assertEquals(1, at.index);
        assertEquals(24097, at.key.messageId);
    }

    @Test public void missingBookmarkShowsBoundaryBeforeNextOlderMedia() {
        MediaBookmarkPosition.Marker at = MediaBookmarkPosition.locate(
                list(24124, 23979, 23870), key(24097), true, true);
        assertNotNull(at);
        assertEquals(MediaBookmarkPosition.BEFORE, at.kind);
        assertEquals(1, at.index);
        assertEquals(23979, at.key.messageId);
    }

    @Test public void missingBookmarkWaitsForOlderPageBeforeShowingMarker() {
        assertNull(MediaBookmarkPosition.locate(
                list(24741, 24730, 24124), key(24097), true, false));
    }

    @Test public void markerAtEndOfFullyLoadedTimeline() {
        MediaBookmarkPosition.Marker at = MediaBookmarkPosition.locate(
                list(24124, 23979), key(24000), true, true);
        assertNotNull(at);
        assertEquals(MediaBookmarkPosition.BEFORE, at.kind);
        assertEquals(1, at.index);
        MediaBookmarkPosition.Marker end = MediaBookmarkPosition.locate(
                list(24124, 23979), key(20000), true, true);
        assertEquals(MediaBookmarkPosition.AFTER, end.kind);
        assertEquals(1, end.index);
    }

    @Test public void markerAtStartRequiresNewerBoundaryProof() {
        assertNull(MediaBookmarkPosition.locate(
                list(23979, 23970), key(24097), false, true));
        MediaBookmarkPosition.Marker at = MediaBookmarkPosition.locate(
                list(23979, 23970), key(24097), true, true);
        assertNotNull(at);
        assertEquals(MediaBookmarkPosition.BEFORE, at.kind);
        assertEquals(0, at.index);
        assertTrue(MediaBookmarkPosition.newerThanLoaded(list(23979), key(24097)));
    }

    @Test public void neverUsesWrongAccountOrSource() {
        List<MediaEntry> foreign = Arrays.asList(
                new MediaEntry(new MediaKey(8, -1234L, 24097), 0, 0, null),
                new MediaEntry(new MediaKey(7, -5678L, 24097), 0, 0, null));
        assertNull(MediaBookmarkPosition.locate(foreign, key(24097), true, true));
    }

    @Test public void exactMatchDoesNotRequireChronologicalOrder() {
        MediaBookmarkPosition.Marker at = MediaBookmarkPosition.locate(
                list(10, 30, 20), key(20), true, true);
        assertNotNull(at);
        assertEquals(MediaBookmarkPosition.EXACT, at.kind);
        assertEquals(2, at.index);
    }

    @Test public void rejectsNonChronologicalSourceAndEmptyPages() {
        assertNull(MediaBookmarkPosition.locate(
                list(23800, 24124, 23979), key(24097), true, true));
        assertNull(MediaBookmarkPosition.locate(
                Collections.emptyList(), key(24097), true, true));
    }
}
