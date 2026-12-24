package com.magiii.televipnext.features.media.management;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MediaManagementCoreTest {
    private static MediaEntry m(int n) {
        return m(0, -42, n, 0);
    }

    private static MediaEntry m(int account, long dialog, int n, long group) {
        return new MediaEntry(new MediaKey(account, dialog, n), group, n + 1000, new Object());
    }

    private static List<MediaEntry> singles(int n) {
        List<MediaEntry> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) list.add(m(i));
        return list;
    }

    private static void album(List<MediaEntry> timeline, int start, int count, long groupedId) {
        for (int i = 0; i < count; i++) timeline.add(m(0, -42, start + i, groupedId));
    }

    @Test
    public void ninetySevenThenSixStaysTogether() {
        List<MediaEntry> messages = singles(97);
        album(messages, 98, 6, 31);
        AlbumAwareBatchPlanner.Plan plan = AlbumAwareBatchPlanner.plan(messages);
        assertEquals(2, plan.batches.size());
        assertEquals(97, plan.batches.get(0).entries.size());
        assertEquals(6, plan.batches.get(1).entries.size());
        assertEquals(1, plan.batches.get(1).units.size());
    }

    @Test
    public void ninetyNineThenSixStaysTogether() {
        List<MediaEntry> messages = singles(99);
        album(messages, 100, 6, 31);
        AlbumAwareBatchPlanner.Plan plan = AlbumAwareBatchPlanner.plan(messages);
        assertEquals(99, plan.batches.get(0).entries.size());
        assertEquals(6, plan.batches.get(1).entries.size());
    }

    @Test
    public void exactlyOneHundredAndOneHundredOne() {
        assertEquals(1, AlbumAwareBatchPlanner.plan(singles(100)).batches.size());
        AlbumAwareBatchPlanner.Plan p = AlbumAwareBatchPlanner.plan(singles(101));
        assertEquals(2, p.batches.size());
        assertEquals(100, p.batches.get(0).entries.size());
        assertEquals(1, p.batches.get(1).entries.size());
    }

    @Test
    public void albumAtBatchBoundaryNeverSplits() {
        List<MediaEntry> timeline = singles(96);
        album(timeline, 97, 7, 333);
        album(timeline, 104, 4, 444);
        AlbumAwareBatchPlanner.Plan plan = AlbumAwareBatchPlanner.plan(timeline);
        assertEquals(96, plan.batches.get(0).entries.size());
        assertEquals(11, plan.batches.get(1).entries.size());
        assertEquals(2, plan.batches.get(1).units.size());
    }

    @Test
    public void sameGroupIdDifferentDialogIsNotOneAlbum() {
        List<MediaEntry> data = Arrays.asList(m(0, -5, 1, 9), m(0, -5, 2, 9),
                m(0, -6, 1, 9), m(0, -6, 2, 9));
        AlbumAwareBatchPlanner.Plan p = AlbumAwareBatchPlanner.plan(
                data, 3, Collections.emptySet());
        assertEquals(2, p.batches.size());
        assertEquals(2, p.batches.get(0).units.get(0).items.size());
        assertEquals(2, p.batches.get(1).units.get(0).items.size());
    }

    @Test
    public void nativeForwardNeverMixesSourceDialogsWithSameAlbumId() {
        List<MediaEntry> items = Arrays.asList(
                m(0, -4, 1, 81), m(0, -4, 2, 81),
                m(0, -5, 3, 81), m(0, -5, 4, 81));
        AlbumAwareBatchPlanner.Plan plan = AlbumAwareBatchPlanner.planNativeForward(items);
        assertEquals(2, plan.batches.size());
        assertEquals(-4, plan.batches.get(0).entries.get(0).key.sourceDialogId);
        assertEquals(-5, plan.batches.get(1).entries.get(0).key.sourceDialogId);
    }

    @Test
    public void sameMessageIdInDifferentDialogIsDistinct() {
        AlbumAwareBatchPlanner.Plan p = AlbumAwareBatchPlanner.plan(
                Arrays.asList(m(0, -8, 1, 0), m(0, -9, 1, 0)));
        assertEquals(2, p.mediaCount);
    }

    @Test
    public void duplicateSelectedMessageRemoved() {
        List<MediaEntry> source = singles(4);
        source.add(m(2));
        assertEquals(4, AlbumAwareBatchPlanner.plan(source).mediaCount);
    }

    @Test
    public void nativeForwardCoalescesDispersedAlbumWithExactSelectedCount() {
        List<MediaEntry> input = Arrays.asList(
                m(0, -42, 1, 7), m(0, -42, 2, 0), m(0, -42, 3, 7),
                m(0, -42, 4, 0), m(0, -42, 5, 7));
        AlbumAwareBatchPlanner.Plan plan = AlbumAwareBatchPlanner.planNativeForward(input);
        assertEquals(5, plan.mediaCount);
        assertEquals(1, plan.batches.size());
        assertEquals(3, plan.batches.get(0).units.get(0).items.size());
        int[] actual = new int[5];
        for (int i = 0; i < actual.length; i++) {
            actual[i] = plan.batches.get(0).entries.get(i).key.messageId;
        }
        assertArrayEquals(new int[]{1, 3, 5, 2, 4}, actual);
    }

    @Test
    public void dispersedAlbumAcrossNativeHundredLimitIsNeverSplit() {
        List<MediaEntry> selected = singles(99);
        selected.add(m(0, -42, 100, 999));
        selected.add(m(101));
        for (int id = 102; id <= 105; id++) {
            selected.add(m(0, -42, id, 999));
        }
        AlbumAwareBatchPlanner.Plan plan = AlbumAwareBatchPlanner.planNativeForward(selected);
        assertEquals(105, plan.mediaCount);
        assertEquals(2, plan.batches.size());
        assertEquals(99, plan.batches.get(0).entries.size());
        assertEquals(6, plan.batches.get(1).entries.size());
        assertEquals(5, plan.batches.get(1).units.get(0).items.size());
        for (MediaEntry entry : plan.batches.get(1).units.get(0).items) {
            assertEquals(999L, entry.groupedId);
        }
        assertEquals(101, plan.batches.get(1).entries.get(5).key.messageId);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nativeForwardStillRejectsOversizedDispersedAlbum() {
        List<MediaEntry> input = new ArrayList<>();
        for (int id = 1; id <= 102; id++) {
            input.add(m(0, -42, id, id == 51 ? 0 : 911));
        }
        AlbumAwareBatchPlanner.planNativeForward(input);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectNonContiguousAlbum() {
        AlbumAwareBatchPlanner.plan(Arrays.asList(m(0, -1, 1, 7), m(0, -1, 2, 0), m(0, -1, 3, 7)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectIncompleteAlbumAtLoadedPageBoundary() {
        List<MediaEntry> source = Arrays.asList(m(0, -42, 1, 7), m(0, -42, 2, 7));
        Set<MediaEntry.AlbumKey> unknown = new HashSet<>();
        unknown.add(source.get(0).albumKey());
        AlbumAwareBatchPlanner.plan(source, 100, unknown);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectOversizedAtomicAlbum() {
        List<MediaEntry> source = new ArrayList<>();
        album(source, 1, 101, 5);
        AlbumAwareBatchPlanner.plan(source);
    }

    @Test
    public void rangeSelectionIsInclusiveInEitherDirection() {
        List<MediaEntry> source = singles(10);
        BulkMediaSelection state = new BulkMediaSelection();
        assertEquals(6, state.selectRange(source, m(3).key, m(8).key, true));
        assertTrue(state.contains(m(3).key));
        assertTrue(state.contains(m(8).key));
        assertEquals(0, state.selectRange(source, m(8).key, m(3).key, true));
        assertEquals(6, state.size());
    }

    @Test(expected = IllegalStateException.class)
    public void rangeMustLoadAllPages() {
        new BulkMediaSelection().selectRange(singles(10), m(1).key, m(10).key, false);
    }

    @Test
    public void verifyNativeSelectionMatchesExactDistinctCount() {
        List<MediaEntry> entries = new ArrayList<>();
        for (int i = 1; i <= 64; i++) entries.add(m(0, -101, i, 0));
        assertTrue(BulkMediaSelection.verifyNativeSelection(64, entries, 0));
        assertFalse(BulkMediaSelection.verifyNativeSelection(65, entries, 0));
        assertFalse(BulkMediaSelection.verifyNativeSelection(63, entries, 0));
    }

    @Test
    public void verifyNativeSelectionRejectsDuplicatesOrFailedClicks() {
        assertFalse(BulkMediaSelection.verifyNativeSelection(
                2, Arrays.asList(m(0, -101, 1, 0), m(0, -101, 1, 0)), 0));
        assertFalse(BulkMediaSelection.verifyNativeSelection(
                2, Arrays.asList(m(0, -101, 1, 0), m(0, -101, 2, 0)), 1));
        assertFalse(BulkMediaSelection.verifyNativeSelection(
                1, Arrays.asList(m(0, -101, 1, 0), null), 0));
        assertTrue(BulkMediaSelection.verifyNativeSelection(0, Collections.emptyList(), 0));
        assertFalse(BulkMediaSelection.verifyNativeSelection(-1, Collections.emptyList(), 0));
        assertFalse(BulkMediaSelection.verifyNativeSelection(0, null, 0));
    }

    @Test
    public void onlyPhotosAndVideosTabCanExposeBookmarkActions() {
        assertTrue(MediaBookmarkStore.canBookmarkTab(MediaBookmarkStore.PHOTOS_AND_VIDEOS_TAB));
        for (int i = 1; i <= 12; i++) {
            assertFalse("Non-media tab " + i, MediaBookmarkStore.canBookmarkTab(i));
        }
        assertFalse(MediaBookmarkStore.canBookmarkTab(-1));
    }

    @Test
    public void mediaRowAlignmentStateHandlesExpandedCollapsedAndInvalidGeometry() {
        assertEquals(1, SharedMediaBinding.mediaRowAlignmentState(580, 20, 1400));
        assertEquals(1, SharedMediaBinding.mediaRowAlignmentState(900, 20, 1400));
        assertEquals(0, SharedMediaBinding.mediaRowAlignmentState(0, 20, 1400));
        assertEquals(0, SharedMediaBinding.mediaRowAlignmentState(18, 20, 1400));
        assertEquals(0, SharedMediaBinding.mediaRowAlignmentState(-200, 20, 1400));
        assertEquals(-1, SharedMediaBinding.mediaRowAlignmentState(900, 20, 0));
        assertEquals(-1, SharedMediaBinding.mediaRowAlignmentState(900, -1, 1400));
        assertEquals(-1, SharedMediaBinding.mediaRowAlignmentState(5100, 20, 1400));
    }
}
