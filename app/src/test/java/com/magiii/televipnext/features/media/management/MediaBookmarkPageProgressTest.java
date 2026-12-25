package com.magiii.televipnext.features.media.management;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class MediaBookmarkPageProgressTest {
    private static MediaEntry media(int id) {
        return new MediaEntry(new MediaKey(0, -12345L, id), 0L, 0, null);
    }

    @Test public void seesInitialPageAndLargerPage() {
        MediaBookmarkPageProgress progress = new MediaBookmarkPageProgress();
        assertTrue(progress.update(Arrays.asList(media(10), media(9))));
        assertFalse(progress.update(Arrays.asList(media(10), media(9))));
        assertTrue(progress.update(Arrays.asList(media(10), media(9), media(8))));
    }

    @Test public void detectsChangedWindowWithSameCount() {
        MediaBookmarkPageProgress progress = new MediaBookmarkPageProgress();
        assertTrue(progress.update(Arrays.asList(media(10), media(9))));
        assertTrue(progress.update(Arrays.asList(media(9), media(8))));
        assertFalse(progress.update(Arrays.asList(media(9), media(8))));
    }

    @Test public void ignoresEmptyAndNullWithoutDestroyingBoundary() {
        MediaBookmarkPageProgress progress = new MediaBookmarkPageProgress();
        List<MediaEntry> original = Arrays.asList(media(10), media(9));
        assertTrue(progress.update(original));
        assertFalse(progress.update(Collections.emptyList()));
        assertFalse(progress.update(null));
        assertFalse(progress.update(original));
    }
}
