package com.magiii.televipnext.features.media.management;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public final class MediaForwardRegistryTest {
    private static MediaEntry item(int id, long album) {
        return new MediaEntry(new MediaKey(0, -85, id), album, 500 + id, new Object());
    }

    private static List<MediaEntry> timeline(int n) {
        List<MediaEntry> items = new ArrayList<>();
        for (int i = n; i >= 1; i--) {
            long album = i >= 98 && i <= 103 ? 11 : 0;
            items.add(item(i, album));
        }
        return items;
    }

    @Test public void oneHundredOneWithCompleteAlbumAtNewestKnownEdge() {
        // Regression for a real 101-media selection: qma.m==0 means there
        // are no unloaded thumbnails newer than the first selected album.
        List<MediaEntry> loaded = timeline(101);
        try {
            MediaForwardRegistry.prepare(loaded, loaded);
            fail("Unverified newest-page edge must still be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals("Newer album messages may still be unloaded",
                    expected.getMessage());
        }
        MediaForwardRegistry.Pending prepared = MediaForwardRegistry.prepare(
                loaded, loaded, new MediaForwardRegistry.BoundaryEvidence(true, false));
        assertEquals(101, prepared.plan.mediaCount);
        assertEquals(2, prepared.batches.size());
        assertEquals(97, prepared.batches.get(0).size());
        assertEquals(4, prepared.batches.get(1).size());
    }

    @Test public void oneHundredOneWithAlbumAtOldestKnownEdge() {
        List<MediaEntry> loaded = new ArrayList<>();
        for (int i = 101; i >= 1; i--) {
            loaded.add(item(i, i <= 3 ? 23 : 0));
        }
        try {
            MediaForwardRegistry.prepare(loaded, loaded);
            fail("Unknown older edge must remain blocked");
        } catch (IllegalArgumentException expected) {
            assertEquals("Older album messages may still be unloaded",
                    expected.getMessage());
        }
        MediaForwardRegistry.Pending prepared = MediaForwardRegistry.prepare(
                loaded, loaded, new MediaForwardRegistry.BoundaryEvidence(false, true));
        assertEquals(101, prepared.plan.mediaCount);
        // Since this album is the OLDEST, it must stay together at the
        // BEGINNING of the first 100-item batch, not be forced into the
        // last batch or broken at 100.
        assertEquals(java.util.Arrays.asList(100, 1),
                java.util.Arrays.asList(
                        prepared.batches.get(0).size(),
                        prepared.batches.get(1).size()));
        for (int i = 0; i < 3; i++) {
            assertEquals(23L, prepared.plan.batches.get(0).entries.get(i).groupedId);
        }
    }

    @Test public void partialOriginalAlbumForwardsOnlySelectedMembersTogether() {
        List<MediaEntry> loaded = timeline(104);
        List<MediaEntry> chosen = new ArrayList<>(loaded);
        chosen.removeIf(media -> media.key.messageId == 101);
        assertEquals(103, chosen.size());
        MediaForwardRegistry.Pending prepared = MediaForwardRegistry.prepare(
                loaded, chosen, new MediaForwardRegistry.BoundaryEvidence(true, true));
        assertEquals(103, prepared.source.size());
        assertEquals(2, prepared.batches.size());
        assertEquals(97, prepared.batches.get(0).size());
        assertEquals(6, prepared.batches.get(1).size());
        int albumCount = 0;
        for (MediaEntry entry : prepared.plan.batches.get(1).entries) {
            if (entry.groupedId == 11) albumCount++;
            assertFalse("Unselected original photo must not be sent",
                    entry.key.messageId == 101);
        }
        assertEquals(5, albumCount); // Selected 5 of the original 6.
    }

    @Test public void realWorldOneHundredOneOfOneHundredEightyCanStartInsideAlbum() {
        List<MediaEntry> loaded = new ArrayList<>();
        for (int id = 180; id >= 1; id--) {
            // Original oldest album spans IDs 77-83; selecting IDs 80-180
            // intentionally excludes 77-79. A 3-photo group at IDs 178-180
            // must not be cut across the native 100-item batch boundary.
            long grouped = id >= 77 && id <= 83 ? 40L
                    : id >= 178 && id <= 180 ? 55L : 0L;
            loaded.add(item(id, grouped));
        }
        List<MediaEntry> chosen = new ArrayList<>();
        for (MediaEntry entry : loaded) {
            if (entry.key.messageId >= 80) chosen.add(entry);
        }
        assertEquals(180, loaded.size());
        assertEquals(101, chosen.size());
        MediaForwardRegistry.Pending prepared = MediaForwardRegistry.prepare(
                loaded, chosen, new MediaForwardRegistry.BoundaryEvidence(true, false));
        assertEquals(101, prepared.plan.mediaCount);
        assertEquals(2, prepared.batches.size());
        assertEquals(98, prepared.batches.get(0).size());
        assertEquals(3, prepared.batches.get(1).size());
        assertEquals(80, prepared.plan.batches.get(0).entries.get(0).key.messageId);
        for (MediaEntry entry : prepared.plan.batches.get(1).entries) {
            assertEquals(55L, entry.groupedId);
        }
    }

    @Test public void selectedAlbumMayBeEntirelyInternalToLoadedPage() {
        List<MediaEntry> loaded = timeline(104);
        MediaForwardRegistry.Pending pending = MediaForwardRegistry.prepare(
                loaded, loaded, new MediaForwardRegistry.BoundaryEvidence(false, false));
        assertEquals(104, pending.source.size());
    }

    @Test public void oneHundredFourWithAlbumAcrossBoundary() throws Exception {
        List<MediaEntry> loaded = timeline(104);
        // The loaded list starts and ends with singles, not a partial album.
        MediaForwardRegistry.Pending p =
                MediaForwardRegistry.prepare(loaded, loaded);
        assertEquals(104, p.plan.mediaCount);
        assertEquals(2, p.plan.batches.size());
        assertEquals(97, p.batches.get(0).size());
        assertEquals(7, p.batches.get(1).size());
        assertEquals(104, p.source.size());
        // Chronological order must be oldest-first.
        assertSame(loaded.get(loaded.size()-1).nativeMessage, p.source.get(0));
    }

    @Test public void actualOneHundredOneSelectedFromOneHundredThirtyWithDispersedAlbum() {
        List<MediaEntry> loaded = new ArrayList<>();
        for (int id = 130; id >= 1; id--) {
            long group = id == 37 || id == 39 || id == 41 ? 1437L
                    : id >= 126 && id <= 130 ? 2222L : 0L;
            loaded.add(item(id, group));
        }
        List<MediaEntry> selected = new ArrayList<>();
        for (MediaEntry e : loaded) if (e.key.messageId >= 30) selected.add(e);
        assertEquals(101, selected.size());
        MediaForwardRegistry.Pending plan = MediaForwardRegistry.prepare(
                loaded, selected, new MediaForwardRegistry.BoundaryEvidence(true,false));
        assertEquals(101, plan.plan.mediaCount);
        assertEquals(2, plan.batches.size());
        assertEquals(96, plan.batches.get(0).size());
        assertEquals(5, plan.batches.get(1).size());
        List<Integer> ids = new ArrayList<>();
        for (List<Object> batch : plan.batches) {
            assertTrue(batch.size() <= 100);
            for (Object nativeMessage : batch) {
                for (MediaEntry e : selected) {
                    if (e.nativeMessage == nativeMessage) {
                        ids.add(e.key.messageId);
                        break;
                    }
                }
            }
        }
        assertEquals(101, ids.size());
        assertEquals(101, new java.util.HashSet<>(ids).size());
        // Non-adjacent source album members are consecutive in the forward.
        int albumStart = ids.indexOf(37);
        assertTrue(albumStart >= 0);
        assertEquals(java.util.Arrays.asList(37,39,41),
                ids.subList(albumStart, albumStart + 3));
        assertEquals(java.util.Arrays.asList(126,127,128,129,130),
                ids.subList(96,101));
    }

    @Test public void sourceArrayGetsAllMessagesAndMatchesDefensiveCopies() {
        List<MediaEntry> loaded = timeline(104);
        MediaForwardRegistry.Pending p =
                MediaForwardRegistry.prepare(loaded, loaded);
        ArrayList<Object> originallyNative = new ArrayList<>();
        for (int i = 0; i < 100; i++) originallyNative.add(loaded.get(i).nativeMessage);
        MediaForwardRegistry.register(originallyNative, p);
        assertEquals(104, originallyNative.size());
        assertSame(p, MediaForwardRegistry.find(originallyNative));
        assertSame(p, MediaForwardRegistry.find(new ArrayList<>(p.source)));
        ArrayList<Object> wrong = new ArrayList<>(p.source);
        wrong.set(80, new Object());
        assertNull(MediaForwardRegistry.find(wrong));
        MediaForwardRegistry.forget(originallyNative);
    }

    @Test public void submitOnlyOncePerBatchAndAbortWithNoAutoRetry() {
        MediaForwardRegistry.Pending p = MediaForwardRegistry.prepare(timeline(104),timeline(104));
        // These two timelines have different nativeMessage instances but IDs
        // are stable; selection uses the loaded timeline to capture real refs.
        List<Integer> sizes = new ArrayList<>();
        try {
            int sent = MediaForwardRegistry.submit(p, batch -> sizes.add(batch.size()));
            assertEquals(2, sent);
        } catch (MediaForwardRegistry.DispatchInterrupted ex) {
            fail(ex.getMessage());
        }
        assertEquals(java.util.Arrays.asList(97,7),sizes);

        sizes.clear();
        try {
            MediaForwardRegistry.submit(p, batch -> {
                if (!sizes.isEmpty()) throw new IllegalStateException("second failed");
                sizes.add(batch.size());
            });
            fail("Expected partial enqueue error");
        } catch (MediaForwardRegistry.DispatchInterrupted expected) {
            assertEquals(1, expected.acceptedBatches);
            assertEquals(97, expected.acceptedMedia);
            assertEquals(Collections.singletonList(97), sizes);
        }
    }

    @Test public void editedOversizedPickerCannotFallBackToUnsafeNativeSplit() {
        List<MediaEntry> loaded = timeline(104);
        MediaForwardRegistry.Pending plan = MediaForwardRegistry.prepare(loaded, loaded);
        ArrayList<Object> picker = new ArrayList<>();
        MediaForwardRegistry.register(picker, plan);
        ArrayList<Object> changed = new ArrayList<>(picker);
        changed.set(57, new Object());
        assertNull(MediaForwardRegistry.find(changed));
        assertTrue(MediaForwardRegistry.conflictsWithRegisteredSelection(changed));
        assertFalse(MediaForwardRegistry.conflictsWithRegisteredSelection(picker));
        MediaForwardRegistry.forget(picker);
    }

    @Test public void dispatchProducesOnlyCompleteAlbumAtomicNativeCalls() throws Exception {
        List<MediaEntry> loaded = timeline(104);
        MediaForwardRegistry.Pending plan = MediaForwardRegistry.prepare(loaded, loaded);
        List<MediaEntry> ascending = new ArrayList<>(loaded);
        Collections.reverse(ascending);
        List<Object> album = new ArrayList<>();
        for (MediaEntry item : ascending) if (item.groupedId == 11) album.add(item.nativeMessage);
        final int[] submissions = {0};
        assertEquals(2, MediaForwardRegistry.submit(plan, batch -> {
            submissions[0]++;
            assertTrue(batch.size() <= 100);
            boolean hasAlbum = false;
            for (Object obj : batch) {
                if (album.contains(obj)) hasAlbum = true;
            }
            if (hasAlbum) {
                for (Object obj : album) assertTrue("Do not cut album", batch.contains(obj));
            }
        }));
        assertEquals(2, submissions[0]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectUnknownSelectedMessageNotPresentInLoadedPage() {
        List<MediaEntry> loaded = timeline(104);
        List<MediaEntry> chosen = new ArrayList<>(loaded);
        chosen.add(item(104, 0));
        MediaForwardRegistry.prepare(loaded, chosen);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectIncompleteAlbumAtLoadedPageBoundary() {
        List<MediaEntry> loaded = timeline(104);
        loaded.set(0, item(104, 11));
        MediaForwardRegistry.prepare(loaded, loaded);
    }
}
