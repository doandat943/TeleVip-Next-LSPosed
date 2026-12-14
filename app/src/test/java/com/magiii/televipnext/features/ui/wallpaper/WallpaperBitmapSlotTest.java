package com.magiii.televipnext.features.ui.wallpaper;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WallpaperBitmapSlotTest {

    @Test
    public void exactHitAndSamePolarityFallbackWorkAsExpected() {
        List<String> disposed = new ArrayList<>();
        WallpaperBitmapSlot<String> slot = new WallpaperBitmapSlot<>(
                v -> v != null && !v.equals("recycled"),
                disposed::add);

        // Cold lookup claims async slot
        WallpaperBitmapSlot.LookupResult<String> r1 = slot.lookupOrClaim("k1", true, true);
        assertNull(r1.value);
        assertFalse(r1.exactHit);
        assertTrue(r1.shouldDispatch);

        // Duplicate concurrent request does not dispatch twice
        WallpaperBitmapSlot.LookupResult<String> dup = slot.lookupOrClaim("k1", true, true);
        assertNull(dup.value);
        assertFalse(dup.exactHit);
        assertFalse(dup.shouldDispatch);

        assertTrue(slot.completeInFlight("k1", true, "bmp1"));
        assertTrue(disposed.isEmpty());
        assertEquals("bmp1", slot.peekExact("k1"));

        // Different key with same polarity gets fallback value
        WallpaperBitmapSlot.LookupResult<String> r2 = slot.lookupOrClaim("k2", true, true);
        assertEquals("bmp1", r2.value);
        assertFalse(r2.exactHit);
        assertTrue(r2.shouldDispatch);

        // Opposite polarity must NOT receive mismatched fallback
        WallpaperBitmapSlot.LookupResult<String> rLight = slot.lookupOrClaim("k3", false, false);
        assertNull(rLight.value);
        assertFalse(rLight.exactHit);
        assertFalse(rLight.shouldDispatch);
    }

    @Test
    public void invalidateCancelsInFlightAndDisposesStaleCompletion() {
        List<String> disposed = new ArrayList<>();
        WallpaperBitmapSlot<String> slot = new WallpaperBitmapSlot<>(v -> v != null, disposed::add);

        assertTrue(slot.claimInFlight("k1"));
        assertFalse(slot.claimInFlight("k1"));

        // Invalidate mid-flight: stale result must be disposed rather than cached
        slot.invalidate();
        assertFalse(slot.completeInFlight("k1", false, "staleBmp"));
        assertNull(slot.peekExact("k1"));
        assertEquals(1, disposed.size());
        assertEquals("staleBmp", disposed.get(0));

        // Failure releases in-flight key cleanly so retry can proceed
        assertTrue(slot.claimInFlight("k2"));
        slot.failInFlight("k2");
        assertTrue(slot.claimInFlight("k2"));
        slot.putImmediate("k2", true, "immediateBmp");
        assertEquals("immediateBmp", slot.peekExact("k2"));
        assertFalse(slot.completeInFlight("k2", true, "lateBmp"));
        assertEquals(2, disposed.size());
    }
}
