package com.magiii.televipnext.features.chats;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ForwardedGifTrackerTest {

    @Test
    public void blocksAutoAddOnlyInsideUpdateMediaPathsAndPreservesManualSave() {
        ForwardedGifTracker tracker = new ForwardedGifTracker();
        long t0 = 10_000L;

        tracker.recordForward(0, 777L, false, t0);

        assertTrue(tracker.shouldBlockAutoAdd(0, 777L, true, t0 + 500L));
        assertFalse(tracker.shouldBlockAutoAdd(0, 777L, false, t0 + 500L));
        assertFalse(tracker.shouldBlockAutoAdd(0, 888L, true, t0 + 500L));
        assertFalse(tracker.shouldBlockAutoAdd(1, 777L, true, t0 + 500L));
    }

    @Test
    public void consumesServerUnsaveAtMostOnceForPreviouslyUnsavedGif() {
        ForwardedGifTracker tracker = new ForwardedGifTracker();
        long t0 = 50_000L;

        tracker.recordForward(0, 12345L, false, t0);

        assertTrue(tracker.consumeServerUnsave(0, 12345L, t0 + 100L));
        assertFalse(tracker.consumeServerUnsave(0, 12345L, t0 + 200L));
        assertTrue(tracker.shouldBlockAutoAdd(0, 12345L, true, t0 + 300L));
    }

    @Test
    public void neverUnsavesGifThatWasAlreadyInRecentGifs() {
        ForwardedGifTracker tracker = new ForwardedGifTracker();
        long t0 = 20_000L;

        tracker.recordForward(0, 999L, true, t0);

        assertTrue(tracker.shouldBlockAutoAdd(0, 999L, true, t0 + 100L));
        assertFalse(tracker.consumeServerUnsave(0, 999L, t0 + 100L));

        // Subsequent forward within TTL preserves needsServerUnsave == false
        tracker.recordForward(0, 999L, false, t0 + 500L);
        assertFalse(tracker.consumeServerUnsave(0, 999L, t0 + 600L));
    }

    @Test
    public void expiresAfterTtlAndIgnoresZeroDocId() {
        ForwardedGifTracker tracker = new ForwardedGifTracker();
        long t0 = 1_000L;

        tracker.recordForward(0, 0L, false, t0);
        assertFalse(tracker.shouldBlockAutoAdd(0, 0L, true, t0 + 1L));
        assertFalse(tracker.consumeServerUnsave(0, 0L, t0 + 1L));

        tracker.recordForward(0, 42L, false, t0);
        long justBeforeExpiry = t0 + ForwardedGifTracker.DEFAULT_TTL_MS - 1L;
        long atExpiry = t0 + ForwardedGifTracker.DEFAULT_TTL_MS;

        assertTrue(tracker.shouldBlockAutoAdd(0, 42L, true, justBeforeExpiry));
        assertFalse(tracker.shouldBlockAutoAdd(0, 42L, true, atExpiry));
        assertFalse(tracker.consumeServerUnsave(0, 42L, atExpiry));
    }

    @Test
    public void enforcesBoundedCapacityAndPrunesExpiredEntries() {
        ForwardedGifTracker tracker = new ForwardedGifTracker();
        long t0 = 5_000L;

        for (long i = 1; i <= ForwardedGifTracker.DEFAULT_MAX_ENTRIES + 32; i++) {
            tracker.recordForward(0, i, false, t0 + i);
        }
        assertEquals(ForwardedGifTracker.DEFAULT_MAX_ENTRIES, tracker.size());
        assertFalse(tracker.shouldBlockAutoAdd(0, 1L, true, t0 + 200L));
        assertTrue(tracker.shouldBlockAutoAdd(0, ForwardedGifTracker.DEFAULT_MAX_ENTRIES + 32, true, t0 + 200L));

        // After TTL, recording a single new entry prunes all expired entries
        long afterTtl = t0 + ForwardedGifTracker.DEFAULT_TTL_MS + 1_000L;
        tracker.recordForward(0, 999_999L, false, afterTtl);
        assertEquals(1, tracker.size());

        tracker.clear();
        assertEquals(0, tracker.size());
    }
}
