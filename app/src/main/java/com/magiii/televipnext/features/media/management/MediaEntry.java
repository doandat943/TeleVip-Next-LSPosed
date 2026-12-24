package com.magiii.televipnext.features.media.management;

import java.util.Objects;

/** Platform-independent snapshot. Native message objects are deliberately opaque. */
public final class MediaEntry {
    public final MediaKey key;
    public final long groupedId;
    public final int dateSeconds;
    public final Object nativeMessage;

    public MediaEntry(MediaKey key, long groupedId, int dateSeconds, Object nativeMessage) {
        this.key = Objects.requireNonNull(key, "key");
        this.groupedId = groupedId;
        this.dateSeconds = dateSeconds;
        this.nativeMessage = nativeMessage;
    }

    public AlbumKey albumKey() {
        return groupedId == 0 ? null : new AlbumKey(key.accountId, key.sourceDialogId, groupedId);
    }

    public static final class AlbumKey {
        public final int accountId;
        public final long sourceDialogId;
        public final long groupedId;

        public AlbumKey(int accountId, long sourceDialogId, long groupedId) {
            if (groupedId == 0) throw new IllegalArgumentException("No album ID");
            this.accountId = accountId;
            this.sourceDialogId = sourceDialogId;
            this.groupedId = groupedId;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof AlbumKey)) return false;
            AlbumKey that = (AlbumKey) other;
            return accountId == that.accountId
                    && sourceDialogId == that.sourceDialogId
                    && groupedId == that.groupedId;
        }

        @Override
        public int hashCode() {
            return Objects.hash(accountId, sourceDialogId, groupedId);
        }
    }
}
