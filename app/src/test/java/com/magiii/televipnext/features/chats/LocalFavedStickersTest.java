package com.magiii.televipnext.features.chats;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class LocalFavedStickersTest {

    @Test
    public void recognizesFavedStickersAppConfigKeysOnly() {
        assertTrue(LocalFavedStickers.isFavedStickersLimitKey("stickersFavedLimitDefault"));
        assertTrue(LocalFavedStickers.isFavedStickersLimitKey("stickersFavedLimitPremium"));
        assertTrue(LocalFavedStickers.isFavedStickersLimitKey("stickers_faved_limit_default"));
        assertTrue(LocalFavedStickers.isFavedStickersLimitKey("stickers_faved_limit_premium"));

        assertFalse(LocalFavedStickers.isFavedStickersLimitKey(null));
        assertFalse(LocalFavedStickers.isFavedStickersLimitKey("maxRecentStickersCount"));
        assertFalse(LocalFavedStickers.isFavedStickersLimitKey("dialogFiltersLimitDefault"));
    }

    @Test
    public void orderedStickerMapRoundTripsPreservingExactMruOrder() {
        LinkedHashMap<Long, String> src = new LinkedHashMap<>();
        src.put(900L, "AAA=");
        src.put(100L, "BBB=");
        src.put(500L, "CCC=");

        String raw = LocalFavedStickers.serializeOrderedStickerMap(src);
        LinkedHashMap<Long, String> parsed = LocalFavedStickers.parseOrderedStickerMap(raw + "\nbadline\n0=ZERO\n");

        assertEquals(Arrays.asList(900L, 100L, 500L), new ArrayList<>(parsed.keySet()));
        assertEquals("AAA=", parsed.get(900L));
        assertEquals("BBB=", parsed.get(100L));
        assertEquals("CCC=", parsed.get(500L));
    }

    @Test
    public void upsertFrontMovesExistingToFrontAndCapsAtMax() {
        LinkedHashMap<Long, String> map = new LinkedHashMap<>();
        map.put(1L, "one");
        map.put(2L, "two");
        map.put(3L, "three");

        LinkedHashMap<Long, String> promoted = LocalFavedStickers.upsertFront(map, 2L, "two-new", 3);
        assertEquals(Arrays.asList(2L, 1L, 3L), new ArrayList<>(promoted.keySet()));
        assertEquals("two-new", promoted.get(2L));

        LinkedHashMap<Long, String> capped = LocalFavedStickers.upsertFront(promoted, 4L, "four", 3);
        assertEquals(Arrays.asList(4L, 2L, 1L), new ArrayList<>(capped.keySet()));
        assertFalse(capped.containsKey(3L));
    }

    @Test
    public void appendMissingTailCapturesExistingCloudStickersWithoutOverridingFront() {
        LinkedHashMap<Long, String> local = new LinkedHashMap<>();
        local.put(10L, "ten-local");

        List<Map.Entry<Long, String>> live = Arrays.asList(
                new HashMap.SimpleImmutableEntry<>(10L, "ten-stale"),
                new HashMap.SimpleImmutableEntry<>(20L, "twenty"),
                new HashMap.SimpleImmutableEntry<>(30L, "thirty"));

        LinkedHashMap<Long, String> seeded = LocalFavedStickers.appendMissingTail(local, live, 5);
        assertEquals(Arrays.asList(10L, 20L, 30L), new ArrayList<>(seeded.keySet()));
        assertEquals("ten-local", seeded.get(10L));
        assertEquals("twenty", seeded.get(20L));
    }

    @Test
    public void reconcileWithServerKeepsOverflowWhenServerAtCap() {
        // Server holds top 5 [8, 7, 6, 5, 4]; local holds [7, 6, 5, 4, 3, 2, 1]
        LinkedHashMap<Long, String> server = new LinkedHashMap<>();
        server.put(8L, "fresh-8");
        server.put(7L, "fresh-7");
        server.put(6L, "fresh-6");
        server.put(5L, "fresh-5");
        server.put(4L, "fresh-4");

        LinkedHashMap<Long, String> local = new LinkedHashMap<>();
        local.put(7L, "old-7");
        local.put(6L, "old-6");
        local.put(5L, "old-5");
        local.put(4L, "old-4");
        local.put(3L, "old-3");
        local.put(2L, "old-2");
        local.put(1L, "old-1");

        Set<Long> prevCloud = new LinkedHashSet<>(Arrays.asList(7L, 6L, 5L, 4L, 3L));

        LinkedHashMap<Long, String> merged =
                LocalFavedStickers.reconcileWithServer(server, local, prevCloud, 5, 500);

        assertEquals(Arrays.asList(8L, 7L, 6L, 5L, 4L, 3L, 2L, 1L), new ArrayList<>(merged.keySet()));
        assertEquals("fresh-7", merged.get(7L));
        assertEquals("old-3", merged.get(3L));
    }

    @Test
    public void reconcileWithServerDropsRemotelyUnfavedCloudStickersWhenBelowCap() {
        // User unstarred 4L and 3L on Desktop so server only has 3 (< 5), while 2L/1L were local overflow
        LinkedHashMap<Long, String> server = new LinkedHashMap<>();
        server.put(7L, "fresh-7");
        server.put(6L, "fresh-6");
        server.put(5L, "fresh-5");

        LinkedHashMap<Long, String> local = new LinkedHashMap<>();
        local.put(7L, "old-7");
        local.put(6L, "old-6");
        local.put(5L, "old-5");
        local.put(4L, "old-4");
        local.put(3L, "old-3");
        local.put(2L, "old-2");
        local.put(1L, "old-1");

        Set<Long> prevCloud = new LinkedHashSet<>(Arrays.asList(7L, 6L, 5L, 4L, 3L));

        LinkedHashMap<Long, String> merged =
                LocalFavedStickers.reconcileWithServer(server, local, prevCloud, 5, 500);

        assertEquals(Arrays.asList(7L, 6L, 5L, 2L, 1L), new ArrayList<>(merged.keySet()));
        assertFalse(merged.containsKey(4L));
        assertFalse(merged.containsKey(3L));
    }

    @Test
    public void removeByIdAndIdSetSerializationWorkCleanly() {
        LinkedHashMap<Long, String> map = new LinkedHashMap<>();
        map.put(11L, "a");
        map.put(22L, "b");
        assertTrue(LocalFavedStickers.removeById(map, 11L));
        assertFalse(LocalFavedStickers.removeById(map, 11L));
        assertEquals(Collections.singletonList(22L), new ArrayList<>(map.keySet()));

        Set<Long> ids = new LinkedHashSet<>(Arrays.asList(100L, 200L, 300L));
        String encoded = LocalFavedStickers.serializeIdSet(ids);
        assertEquals("100,200,300", encoded);
        assertEquals(ids, LocalFavedStickers.parseIdSet(encoded + ",invalid,0"));
    }
}
