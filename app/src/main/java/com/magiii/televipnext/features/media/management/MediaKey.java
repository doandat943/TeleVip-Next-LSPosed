package com.magiii.televipnext.features.media.management;

import java.util.Objects;

/** Account and source-dialog scoped message identity, including migrated chats. */
public final class MediaKey {
    public final int accountId;
    public final long sourceDialogId;
    public final int messageId;

    public MediaKey(int accountId, long sourceDialogId, int messageId) {
        if (accountId < 0 || sourceDialogId == 0 || messageId <= 0) {
            throw new IllegalArgumentException("Invalid media identity");
        }
        this.accountId = accountId;
        this.sourceDialogId = sourceDialogId;
        this.messageId = messageId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof MediaKey)) return false;
        MediaKey that = (MediaKey) other;
        return accountId == that.accountId
                && sourceDialogId == that.sourceDialogId
                && messageId == that.messageId;
    }

    @Override
    public int hashCode() {
        return Objects.hash(accountId, sourceDialogId, messageId);
    }

    @Override
    public String toString() {
        return accountId + ":" + sourceDialogId + ":" + messageId;
    }
}
