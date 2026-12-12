package com.magiii.televipnext.features.media.management;

import org.junit.Test;
import static org.junit.Assert.*;

public final class MediaBookmarkTabPolicyTest {
    @Test public void onlyPhotosAndVideosCanExposeBookmarkActions() {
        assertTrue(MediaBookmarkTabPolicy.canShowBookmark(0));
        for (int i = 1; i <= 12; i++) {
            assertFalse("Non-media tab " + i, MediaBookmarkTabPolicy.canShowBookmark(i));
        }
        assertFalse(MediaBookmarkTabPolicy.canShowBookmark(-1));
    }
}
