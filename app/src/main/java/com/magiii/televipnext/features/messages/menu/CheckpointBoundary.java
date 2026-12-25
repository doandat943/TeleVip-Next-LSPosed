package com.magiii.televipnext.features.messages.menu;

import java.util.List;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;

/** Visual anchor independent of the saved checkpoint ID. */
final class CheckpointBoundary {
    final int id;
    final long group;
    final boolean before;

    CheckpointBoundary(int id, long group, boolean before) {
        this.id = id;
        this.group = group;
        this.before = before;
    }

    static CheckpointBoundary original(ReadingCheckpoint cp) {
        return new CheckpointBoundary(cp.messageId, cp.groupedId, false);
    }

    boolean same(CheckpointBoundary other) {
        return other != null && id == other.id && group == other.group && before == other.before;
    }

    static CheckpointBoundary locate(ReadingCheckpoint cp, List<CheckpointBoundary> loaded,
                                     CheckpointBoundary verified, boolean oldestComplete) {
        CheckpointBoundary older = null, newer = null;
        for (CheckpointBoundary item : loaded) {
            if (cp.matchesMessage(item.id, item.group)) {
                return new CheckpointBoundary(item.id, cp.groupedId, false);
            }
            if (item.id < cp.messageId && (older == null || item.id > older.id)) older = item;
            if (item.id > cp.messageId && (newer == null || item.id < newer.id)) newer = item;
        }
        if (older != null && newer != null) return older;
        if (verified != null) return verified;
        if (older == null && newer != null && oldestComplete) {
            return new CheckpointBoundary(newer.id, newer.group, true);
        }
        return original(cp);
    }
}
