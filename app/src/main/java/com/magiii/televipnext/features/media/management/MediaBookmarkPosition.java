package com.magiii.televipnext.features.media.management;

import java.util.List;

/** Resolves a saved media ID to its original thumbnail or the adjacent reading boundary. */
public final class MediaBookmarkPosition {
    public static final int NONE = 0;
    public static final int EXACT = 1;
    public static final int BEFORE = 2;
    public static final int AFTER = 3;

    private MediaBookmarkPosition() {}

    public static final class Marker {
        public final int index;
        public final MediaKey key;
        public final int kind;

        private Marker(int index, MediaKey key, int kind) {
            this.index = index;
            this.key = key;
            this.kind = kind;
        }
    }

    public static Marker locate(List<MediaEntry> newestFirst, MediaKey saved,
                                boolean newestComplete, boolean oldestComplete) {
        if (newestFirst == null || newestFirst.isEmpty() || saved == null) return null;
        // Exact matches do not depend on the host's ordering.
        for (int i = 0; i < newestFirst.size(); i++) {
            MediaEntry item = newestFirst.get(i);
            if (item != null && saved.equals(item.key)) return new Marker(i, item.key, EXACT);
        }
        int newestIndex = -1;
        int oldestIndex = -1;
        int firstOlderIndex = -1;
        int previousId = Integer.MAX_VALUE;
        boolean sawNewer = false;
        for (int i = 0; i < newestFirst.size(); i++) {
            MediaEntry item = newestFirst.get(i);
            if (item == null || item.key == null || !sameSource(saved, item.key)) continue;
            int id = item.key.messageId;
            // Infer boundaries only in a newest-first timeline.
            if (id > previousId) return null;
            previousId = id;
            if (newestIndex < 0) newestIndex = i;
            oldestIndex = i;
            if (id > saved.messageId) sawNewer = true;
            else if (firstOlderIndex < 0) firstOlderIndex = i;
        }
        if (newestIndex < 0) return null;
        if (sawNewer && firstOlderIndex >= 0) {
            return new Marker(firstOlderIndex,
                    newestFirst.get(firstOlderIndex).key, BEFORE);
        }
        if (!sawNewer && firstOlderIndex >= 0 && newestComplete) {
            return new Marker(newestIndex, newestFirst.get(newestIndex).key, BEFORE);
        }
        if (sawNewer && firstOlderIndex < 0 && oldestComplete) {
            return new Marker(oldestIndex, newestFirst.get(oldestIndex).key, AFTER);
        }
        return null; // Page containing the original boundary is not loaded yet.
    }

    public static boolean newerThanLoaded(List<MediaEntry> newestFirst, MediaKey saved) {
        if (newestFirst == null || saved == null) return false;
        for (MediaEntry item : newestFirst) {
            if (item != null && item.key != null && sameSource(saved, item.key)) {
                return saved.messageId > item.key.messageId;
            }
        }
        return false;
    }

    private static boolean sameSource(MediaKey a, MediaKey b) {
        return a.accountId == b.accountId && a.sourceDialogId == b.sourceDialogId;
    }
}
