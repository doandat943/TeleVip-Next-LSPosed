package com.magiii.televipnext.features.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Test;

public class LrclibLyricsClientPerfTest {

    @After
    public void tearDown() {
        LrclibLyricsClient.clearCacheForTest();
    }

    @Test
    public void sessionCacheEvictsLeastRecentlyUsedAt64Entries() {
        LrclibLyricsClient.clearCacheForTest();
        for (int i = 0; i < 64; i++) {
            LrclibLyricsClient.putCacheForTest(
                    "k" + i, new LrclibLyricsClient.LyricsResult("T" + i, "A", "Lyrics " + i, ""));
        }
        assertEquals(64, LrclibLyricsClient.getCacheSizeForTest());

        // Access k0 so it becomes most-recently-used; k1 should become eldest
        assertNotNull(LrclibLyricsClient.getCacheForTest("k0"));

        LrclibLyricsClient.putCacheForTest(
                "k64", new LrclibLyricsClient.LyricsResult("T64", "A", "Lyrics 64", ""));
        assertEquals(64, LrclibLyricsClient.getCacheSizeForTest());
        assertNotNull(LrclibLyricsClient.getCacheForTest("k0"));
        assertNull(LrclibLyricsClient.getCacheForTest("k1"));
        assertNotNull(LrclibLyricsClient.getCacheForTest("k64"));
    }
}
