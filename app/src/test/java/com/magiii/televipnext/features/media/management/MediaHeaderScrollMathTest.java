package com.magiii.televipnext.features.media.management;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class MediaHeaderScrollMathTest {
    @Test public void visibleRoomDescriptionMeansMediaRowIsNotAligned() {
        assertEquals(1, MediaHeaderScrollMath.mediaRowAlignmentState(
                580, 20, 1400));
    }
    @Test public void fullyExpandedRoomInfoRequiresOuterScroll() {
        assertEquals(1, MediaHeaderScrollMath.mediaRowAlignmentState(
                900, 20, 1400));
    }
    @Test public void mediaTabAtTopAllowsThumbSeek() {
        assertEquals(0, MediaHeaderScrollMath.mediaRowAlignmentState(
                0, 20, 1400));
        assertEquals(0, MediaHeaderScrollMath.mediaRowAlignmentState(
                18, 20, 1400));
    }
    @Test public void mediaRowAboveViewportStillMeansCollapsed() {
        assertEquals(0, MediaHeaderScrollMath.mediaRowAlignmentState(
                -200, 20, 1400));
    }
    @Test public void nonsensicalGeometryFailsClosed() {
        assertEquals(-1, MediaHeaderScrollMath.mediaRowAlignmentState(
                900, 20, 0));
        assertEquals(-1, MediaHeaderScrollMath.mediaRowAlignmentState(
                900, -1, 1400));
        assertEquals(-1, MediaHeaderScrollMath.mediaRowAlignmentState(
                5100, 20, 1400));
    }
}
