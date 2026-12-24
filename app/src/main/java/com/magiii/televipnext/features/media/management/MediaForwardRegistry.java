package com.magiii.televipnext.features.media.management;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Single-picker handoff to Telegram's native SendMessagesHelper forward path.
 * An exact, immutable selection snapshot is converted into album-atomic
 * <=100-item calls, without changing forwarding for any other chat or client.
 */
public final class MediaForwardRegistry {
    private static final long EXPIRY_MS = 10L * 60L * 1000L;
    private static final Map<Object, Pending> PENDING = new IdentityHashMap<>();

    private MediaForwardRegistry() {}

    public static final class Pending {
        public final AlbumAwareBatchPlanner.Plan plan;
        public final List<Object> source;
        public final List<List<Object>> batches;
        private final long createdAt;

        private Pending(AlbumAwareBatchPlanner.Plan plan, long createdAt) {
            this.plan = plan;
            this.createdAt = createdAt;
            List<Object> flattened = new ArrayList<>();
            List<List<Object>> split = new ArrayList<>();
            for (AlbumAwareBatchPlanner.Batch batch : plan.batches) {
                List<Object> chunk = new ArrayList<>();
                for (MediaEntry media : batch.entries) {
                    if (media.nativeMessage == null) {
                        throw new IllegalArgumentException("Missing native media object");
                    }
                    chunk.add(media.nativeMessage);
                    flattened.add(media.nativeMessage);
                }
                if (chunk.isEmpty() || chunk.size() > 100) {
                    throw new IllegalArgumentException("Invalid forward batch size");
                }
                split.add(Collections.unmodifiableList(chunk));
            }
            if (flattened.size() != plan.mediaCount) {
                throw new IllegalArgumentException("Mismatched selected media count");
            }
            source = Collections.unmodifiableList(flattened);
            batches = Collections.unmodifiableList(split);
        }

        public boolean matches(List<?> messages) {
            if (messages == null || messages.size() != source.size()) return false;
            IdentityHashMap<Object, Boolean> expected = new IdentityHashMap<>();
            for (Object obj : source) expected.put(obj, Boolean.TRUE);
            if (expected.size() != source.size()) return false;
            for (Object obj : messages) {
                if (expected.remove(obj) == null) return false;
            }
            return expected.isEmpty();
        }

        boolean expired(long now) {
            return now - createdAt >= EXPIRY_MS;
        }
    }

    public static final class BoundaryEvidence {
        public final boolean newestComplete;
        public final boolean oldestComplete;

        public BoundaryEvidence(boolean newestComplete, boolean oldestComplete) {
            this.newestComplete = newestComplete;
            this.oldestComplete = oldestComplete;
        }
    }

    public static Pending prepare(List<MediaEntry> newestFirst, Collection<MediaEntry> selection) {
        return prepare(newestFirst, selection, new BoundaryEvidence(false, false));
    }

    public static Pending prepare(
            List<MediaEntry> newestFirst,
            Collection<MediaEntry> selection,
            BoundaryEvidence boundaries) {
        if (newestFirst == null || selection == null || selection.size() <= 100
                || boundaries == null) {
            throw new IllegalArgumentException("No bulk selection to forward");
        }
        Map<MediaKey, MediaEntry> chosen = new HashMap<>();
        for (MediaEntry item : selection) {
            if (item == null || chosen.putIfAbsent(item.key, item) != null) {
                throw new IllegalArgumentException("Duplicate selected message");
            }
        }
        Set<MediaKey> seen = new HashSet<>();
        List<MediaEntry> oldestFirst = new ArrayList<>();
        for (int i = newestFirst.size() - 1; i >= 0; i--) {
            MediaEntry item = newestFirst.get(i);
            if (item == null) throw new IllegalArgumentException("Incomplete loaded media");
            if (chosen.containsKey(item.key)) {
                if (!seen.add(item.key)) {
                    throw new IllegalArgumentException("Repeated media in loaded timeline");
                }
                oldestFirst.add(item);
            }
        }
        if (seen.size() != chosen.size()) {
            throw new IllegalArgumentException("Selected media not fully loaded");
        }
        if (!newestFirst.isEmpty()) {
            MediaEntry first = newestFirst.get(0);
            MediaEntry last = newestFirst.get(newestFirst.size() - 1);
            if (first.groupedId != 0 && seen.contains(first.key) && !boundaries.newestComplete) {
                throw new IllegalArgumentException("Newer album messages may still be unloaded");
            }
            if (last.groupedId != 0 && seen.contains(last.key) && !boundaries.oldestComplete) {
                throw new IllegalArgumentException("Older album messages may still be unloaded");
            }
        }
        AlbumAwareBatchPlanner.Plan plan = AlbumAwareBatchPlanner.planNativeForward(oldestFirst);
        if (plan.batches.size() <= 1 || plan.mediaCount != chosen.size()) {
            throw new IllegalStateException("Bulk forward did not produce a complete plan");
        }
        return new Pending(plan, System.currentTimeMillis());
    }

    @FunctionalInterface
    public interface BatchSubmitter {
        void submit(ArrayList<Object> batch) throws Exception;
    }

    public static final class DispatchInterrupted extends Exception {
        public final int acceptedBatches;
        public final int acceptedMedia;

        private DispatchInterrupted(int acceptedBatches, int acceptedMedia, Throwable cause) {
            super("Forward enqueue interrupted; do not retry automatically", cause);
            this.acceptedBatches = acceptedBatches;
            this.acceptedMedia = acceptedMedia;
        }
    }

    public static int submit(Pending pending, BatchSubmitter submitter) throws DispatchInterrupted {
        if (pending == null || submitter == null) {
            throw new IllegalArgumentException("Missing forward plan or submitter");
        }
        int completed = 0;
        int count = 0;
        for (List<Object> batch : pending.batches) {
            try {
                submitter.submit(new ArrayList<>(batch));
                completed++;
                count += batch.size();
            } catch (Throwable error) {
                throw new DispatchInterrupted(completed, count, error);
            }
        }
        if (count != pending.plan.mediaCount) {
            throw new DispatchInterrupted(completed, count,
                    new IllegalStateException("Forward count mismatch"));
        }
        return completed;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static synchronized void register(ArrayList<?> nativeMessageList, Pending pending) {
        if (nativeMessageList == null || pending == null) {
            throw new IllegalArgumentException("Missing planned batch");
        }
        nativeMessageList.clear();
        nativeMessageList.addAll((Collection) pending.source);
        if (!pending.matches(nativeMessageList)) {
            throw new IllegalStateException("Could not hand off complete media selection");
        }
        prune(System.currentTimeMillis());
        PENDING.put(nativeMessageList, pending);
    }

    /**
     * Registers a verified bulk plan under a synthetic identity key for clients whose
     * {@code SharedMediaLayout} does not expose a {@code selectedForForward()} list hook.
     */
    public static synchronized void registerPlan(Pending pending) {
        if (pending == null) {
            throw new IllegalArgumentException("Missing planned batch");
        }
        prune(System.currentTimeMillis());
        PENDING.put(new Object(), pending);
    }

    public static synchronized Pending find(List<?> sentMessages) {
        if (sentMessages == null || sentMessages.size() <= 100) return null;
        prune(System.currentTimeMillis());
        Pending direct = PENDING.get(sentMessages);
        if (direct != null && direct.matches(sentMessages)) return direct;
        for (Pending candidate : PENDING.values()) {
            if (candidate.matches(sentMessages)) return candidate;
        }
        return null;
    }

    public static synchronized boolean conflictsWithRegisteredSelection(List<?> sent) {
        if (sent == null || sent.size() <= 100) return false;
        prune(System.currentTimeMillis());
        for (Pending pending : PENDING.values()) {
            if (pending.matches(sent)) continue;
            IdentityHashMap<Object, Boolean> referenced = new IdentityHashMap<>();
            for (Object item : pending.source) referenced.put(item, Boolean.TRUE);
            for (Object item : sent) {
                if (referenced.containsKey(item)) return true;
            }
        }
        return false;
    }

    public static synchronized void forget(Object key) {
        if (key != null) {
            PENDING.remove(key);
        }
    }

    public static synchronized void forgetPlan(Pending pending) {
        if (pending == null) return;
        PENDING.values().removeIf(candidate -> candidate == pending);
    }

    private static void prune(long now) {
        PENDING.values().removeIf(plan -> plan.expired(now));
    }
}
