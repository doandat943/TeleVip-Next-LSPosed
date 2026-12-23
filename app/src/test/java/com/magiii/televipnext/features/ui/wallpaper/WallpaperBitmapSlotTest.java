package com.magiii.televipnext.features.ui.wallpaper;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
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
    public void invalidateAndPutImmediateCancelInFlightAndDisposeStaleCompletion() {
        List<String> disposed = new ArrayList<>();
        WallpaperBitmapSlot<String> slot = new WallpaperBitmapSlot<>(v -> v != null, disposed::add);

        assertTrue(slot.lookupOrClaim("k1", false, true).shouldDispatch);
        assertFalse(slot.lookupOrClaim("k1", false, true).shouldDispatch);

        // Invalidate mid-flight: stale result must be disposed rather than cached
        slot.invalidate();
        assertFalse(slot.completeInFlight("k1", false, "staleBmp"));
        assertNull(slot.peekExact("k1"));
        assertEquals(1, disposed.size());
        assertEquals("staleBmp", disposed.get(0));

        // Failure releases in-flight key cleanly so retry can proceed
        assertTrue(slot.lookupOrClaim("k2", true, true).shouldDispatch);
        slot.failInFlight("k2");
        assertTrue(slot.lookupOrClaim("k2", true, true).shouldDispatch);

        // putImmediate with a newer key must supersede any earlier in-flight async key
        slot.putImmediate("k3", true, "immediateBmp");
        assertEquals("immediateBmp", slot.peekExact("k3"));
        assertFalse(slot.completeInFlight("k2", true, "lateBmp"));
        assertEquals("immediateBmp", slot.peekExact("k3"));
        assertEquals(2, disposed.size());
        assertEquals("lateBmp", disposed.get(1));
    }

    @Test
    public void computeNativeCaptureSizePreservesAspectRatioAndCapsEdges() {
        assertArrayEquals(new int[]{720, 1600}, WallpaperRenderer.computeNativeCaptureSize(1080, 2400, 1080, 2400));
        assertArrayEquals(new int[]{720, 1600}, WallpaperRenderer.computeNativeCaptureSize(1440, 3200, 1440, 3200));
        assertArrayEquals(new int[]{720, 1280}, WallpaperRenderer.computeNativeCaptureSize(720, 1280, 720, 1280));
        assertArrayEquals(new int[]{1600, 720}, WallpaperRenderer.computeNativeCaptureSize(2400, 1080, 2400, 1080));
        assertArrayEquals(new int[]{720, 1600}, WallpaperRenderer.computeNativeCaptureSize(0, 0, 0, 0));
    }

    @Test
    public void computeNativeBlurCaptureSizeMatchesBlurScaleDiv() {
        assertArrayEquals(new int[]{360, 800},
                WallpaperRenderer.computeNativeBlurCaptureSize(1080, 2400, 1080, 2400, 3));
        assertArrayEquals(new int[]{240, 533},
                WallpaperRenderer.computeNativeBlurCaptureSize(1080, 2400, 1080, 2400, 8));
        assertArrayEquals(new int[]{180, 400},
                WallpaperRenderer.computeNativeBlurCaptureSize(1080, 2400, 1080, 2400, 20));
        assertEquals(2, WallpaperRenderer.resolveBlurScaleDiv(3));
        assertEquals(3, WallpaperRenderer.resolveBlurScaleDiv(8));
        assertEquals(4, WallpaperRenderer.resolveBlurScaleDiv(20));
    }
}
