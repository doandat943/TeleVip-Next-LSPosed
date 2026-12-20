package com.magiii.televipnext.features.chats;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LocalUnlimitedFoldersTest {

    @Test
    public void unlockedLimitForConfigKeyMatchesFolderLimitsOnly() {
        assertEquals(
                LocalUnlimitedFolders.UNLOCKED_FOLDERS_LIMIT,
                LocalUnlimitedFolders.unlockedLimitForConfigKey("dialog_filters_limit_default"));
        assertEquals(
                LocalUnlimitedFolders.UNLOCKED_FOLDERS_LIMIT,
                LocalUnlimitedFolders.unlockedLimitForConfigKey("dialogFiltersLimitPremium"));
        assertEquals(
                LocalUnlimitedFolders.UNLOCKED_CHATS_PER_FOLDER_LIMIT,
                LocalUnlimitedFolders.unlockedLimitForConfigKey("dialog_filters_chats_limit_default"));
        assertEquals(
                LocalUnlimitedFolders.UNLOCKED_CHATS_PER_FOLDER_LIMIT,
                LocalUnlimitedFolders.unlockedLimitForConfigKey("dialogFiltersPinnedLimitDefault"));

        assertEquals(0, LocalUnlimitedFolders.unlockedLimitForConfigKey(null));
        assertEquals(0, LocalUnlimitedFolders.unlockedLimitForConfigKey("pinned_dialogs_count_max_default"));
        assertEquals(0, LocalUnlimitedFolders.unlockedLimitForConfigKey("stickers_faved_limit_default"));
    }

    @Test
    public void routeFolderUpdateSeparatesCloudAndLocalOverflowCleanly() {
        Set<Integer> cloudTen = new HashSet<>(Arrays.asList(2, 3, 4, 5, 6, 7, 8, 9, 10, 11));
        Set<Integer> cloudFive = new HashSet<>(Arrays.asList(2, 3, 4, 5, 6));
        Set<Integer> localSet = new HashSet<>(Arrays.asList(12, 13));

        assertEquals(
                LocalUnlimitedFolders.UpdateFolderRoute.CLOUD_NORMAL,
                LocalUnlimitedFolders.routeFolderUpdate(3, false, cloudTen, localSet, 10));
        assertEquals(
                LocalUnlimitedFolders.UpdateFolderRoute.LOCAL_SAVE,
                LocalUnlimitedFolders.routeFolderUpdate(12, false, cloudTen, localSet, 10));
        assertEquals(
                LocalUnlimitedFolders.UpdateFolderRoute.LOCAL_SAVE,
                LocalUnlimitedFolders.routeFolderUpdate(14, false, cloudTen, localSet, 10));
        assertEquals(
                LocalUnlimitedFolders.UpdateFolderRoute.CLOUD_WITH_OVERFLOW_FALLBACK,
                LocalUnlimitedFolders.routeFolderUpdate(14, false, cloudFive, localSet, 10));

        assertEquals(
                LocalUnlimitedFolders.UpdateFolderRoute.LOCAL_DELETE,
                LocalUnlimitedFolders.routeFolderUpdate(12, true, cloudTen, localSet, 10));
        assertEquals(
                LocalUnlimitedFolders.UpdateFolderRoute.CLOUD_NORMAL,
                LocalUnlimitedFolders.routeFolderUpdate(3, true, cloudTen, localSet, 10));
    }

    @Test
    public void collisionReassignmentAllocatesUnusedIdsWithoutTouchingCloud() {
        Set<Integer> cloudIds = new HashSet<>(Arrays.asList(2, 3, 4, 12));
        Set<Integer> localIds = new HashSet<>(Arrays.asList(12, 13));

        Map<Integer, Integer> reassignments =
                LocalUnlimitedFolders.planCollisionReassignments(cloudIds, localIds);
        assertEquals(1, reassignments.size());
        Integer newId = reassignments.get(12);
        assertFalse(cloudIds.contains(newId));
        assertFalse(localIds.contains(newId));
        assertEquals(Integer.valueOf(5), newId);
    }

    @Test
    public void orderStripAndMergePreservesDraggedLocalFolderPositions() {
        Set<Integer> localIds = new HashSet<>(Arrays.asList(12, 13));
        List<Integer> visualOrder = Arrays.asList(0, 2, 12, 3, 4, 13);

        List<Integer> cloudOnly = LocalUnlimitedFolders.stripLocalIdsFromOrder(visualOrder, localIds);
        assertEquals(Arrays.asList(0, 2, 3, 4), cloudOnly);

        List<Integer> merged = LocalUnlimitedFolders.mergeLocalIdsIntoOrder(
                Arrays.asList(0, 2, 3, 4, 5), visualOrder, localIds);
        assertEquals(Arrays.asList(0, 2, 12, 3, 4, 13, 5), merged);
    }

    @Test
    public void splitPeerOverflowAndCodecsRoundTripCleanly() {
        List<Object> peers = new ArrayList<>(Arrays.asList("p1", "p2", "p3", "p4", "p5"));
        List<Object> overflow = LocalUnlimitedFolders.splitPeerOverflow(peers, 3);
        assertEquals(Arrays.asList("p1", "p2", "p3"), peers);
        assertEquals(Arrays.asList("p4", "p5"), overflow);
        assertTrue(LocalUnlimitedFolders.splitPeerOverflow(peers, 3).isEmpty());

        assertNull(LocalUnlimitedFolders.encodeOverflowTriple("", "", ""));
        String triple = LocalUnlimitedFolders.encodeOverflowTriple("AAA", "", "CCC");
        assertEquals("AAA||CCC", triple);
        assertArrayEquals(new String[]{"AAA", "", "CCC"}, LocalUnlimitedFolders.decodeOverflowTriple(triple));

        Map<Integer, String> payloads = new LinkedHashMap<>();
        payloads.put(15, "YWJj");
        payloads.put(11, "eHl6");
        String encodedMap = LocalUnlimitedFolders.serializeIdPayloadMap(payloads);
        assertEquals("11=eHl6\n15=YWJj", encodedMap);
        assertEquals(payloads, LocalUnlimitedFolders.parseIdPayloadMap(encodedMap));

        assertTrue(LocalUnlimitedFolders.isFoldersTooMuchError("DIALOG_FILTERS_TOO_MUCH"));
        assertTrue(LocalUnlimitedFolders.isFoldersTooMuchError("400: FILTERS_TOO_MUCH"));
        assertFalse(LocalUnlimitedFolders.isFoldersTooMuchError("FLOOD_WAIT_10"));

        List<Integer> filters = new ArrayList<>(Arrays.asList(0, 2, 3, 12, 13));
        LocalUnlimitedFolders.reorderFilterListByIds(filters, x -> x, Arrays.asList(0, 12, 2, 13, 3));
        assertEquals(Arrays.asList(0, 12, 2, 13, 3), filters);
    }
}
