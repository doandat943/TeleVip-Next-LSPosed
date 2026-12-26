package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;

import java.util.List;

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

    /** Zero-allocation accumulator for locating a checkpoint boundary over loaded messages. */
    static final class Scan {
        private final ReadingCheckpoint cp;
        private boolean exactFound;
        private int exactId;
        private int olderId;
        private long olderGroup;
        private int newerId;
        private long newerGroup;

        Scan(ReadingCheckpoint cp) {
            this.cp = cp;
        }

        void accept(int id, long group) {
            if (exactFound) return;
            if (cp.matchesMessage(id, group)) {
                exactFound = true;
                exactId = id;
                return;
            }
            if (id < cp.messageId && (olderId == 0 || id > olderId)) {
                olderId = id;
                olderGroup = group;
            }
            if (id > cp.messageId && (newerId == 0 || id < newerId)) {
                newerId = id;
                newerGroup = group;
            }
        }

        CheckpointBoundary finish(CheckpointBoundary verified, boolean oldestComplete) {
            if (exactFound) {
                return new CheckpointBoundary(exactId, cp.groupedId, false);
            }
            if (olderId != 0 && newerId != 0) {
                return new CheckpointBoundary(olderId, olderGroup, false);
            }
            if (verified != null) {
                return verified;
            }
            if (olderId == 0 && newerId != 0 && oldestComplete) {
                return new CheckpointBoundary(newerId, newerGroup, true);
            }
            return original(cp);
        }
    }

    static CheckpointBoundary locate(ReadingCheckpoint cp, List<CheckpointBoundary> loaded,
                                     CheckpointBoundary verified, boolean oldestComplete) {
        Scan scan = new Scan(cp);
        for (CheckpointBoundary item : loaded) {
            scan.accept(item.id, item.group);
        }
        return scan.finish(verified, oldestComplete);
    }
}
