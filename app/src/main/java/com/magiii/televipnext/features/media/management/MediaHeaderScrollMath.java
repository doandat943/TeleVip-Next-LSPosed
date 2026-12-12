package com.magiii.televipnext.features.media.management;

/**
 * Actual OUTER profile shared-media row location, independent of the
 * avatar/header animation progress. A root media row that still starts
 * hundreds of pixels below the top has not been promoted to the viewport.
 */
public final class MediaHeaderScrollMath {
    private MediaHeaderScrollMath() {}

    /**
     * -1 = invalid geometry, 0 = media row aligned at top, 1 = row still
     * below top and requires the host's native outer media-row scroll.
     */
    public static int mediaRowAlignmentState(int mediaRowTop, int tolerance,
                                             int viewportHeight) {
        if (tolerance < 0 || viewportHeight <= 0) return -1;
        if (mediaRowTop <= tolerance) return 0;
        if ((long) mediaRowTop > (long) viewportHeight * 3L) return -1;
        return 1;
    }
}
