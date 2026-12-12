package com.magiii.televipnext.features.media.management;

/** SharedMediaLayout photos/videos tab ID; only this tab has verified
 * thumbnail positions for media bookmark creation and navigation. */
public final class MediaBookmarkTabPolicy {
    public static final int PHOTOS_AND_VIDEOS = 0;

    private MediaBookmarkTabPolicy() { }

    public static boolean canShowBookmark(int nativeTab) {
        return nativeTab == PHOTOS_AND_VIDEOS;
    }
}
