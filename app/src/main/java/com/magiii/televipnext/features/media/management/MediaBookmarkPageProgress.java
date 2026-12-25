package com.magiii.televipnext.features.media.management;

import java.util.List;

/** Tracks changes to the loaded media window during a bookmark jump. */
public final class MediaBookmarkPageProgress {
    private int lastCount = -1;
    private MediaKey first;
    private MediaKey last;

    public boolean update(List<MediaEntry> items) {
        if (items == null || items.isEmpty()) return false;
        int count = items.size();
        MediaKey newFirst = items.get(0).key;
        MediaKey newLast = items.get(count - 1).key;
        if (count == lastCount && newFirst.equals(first) && newLast.equals(last)) {
            return false;
        }
        lastCount = count;
        first = newFirst;
        last = newLast;
        return true;
    }
}
