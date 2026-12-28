package com.magiii.televipnext.features.chats;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded, TTL-scoped state tracker for recently forwarded GIF documents per account.
 * <p>
 * Separates two independent decisions:
 * <ul>
 *     <li>Blocking local {@code MediaDataController#addRecentGif} auto-saves strictly while
 *         inside {@code SendMessagesHelper#updateMediaPaths} (manual "Save to GIFs" is never blocked).</li>
 *     <li>Dispatching an idempotent server-side {@code messages.saveGif(unsave=true)} at most once
 *         for GIFs that were not already saved before forwarding.</li>
 * </ul>
 */
public final class ForwardedGifTracker {

    public static final long DEFAULT_TTL_MS = 120_000L;
    public static final int DEFAULT_MAX_ENTRIES = 128;

    private static final class Key {
        final int account;
        final long docId;

        Key(int account, long docId) {
            this.account = account;
            this.docId = docId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key)) return false;
            Key other = (Key) o;
            return account == other.account && docId == other.docId;
        }

        @Override
        public int hashCode() {
            return 31 * account + (int) (docId ^ (docId >>> 32));
        }
    }

    private static final class Entry {
        final long expiresAtMs;
        boolean needsServerUnsave;

        Entry(long expiresAtMs, boolean needsServerUnsave) {
            this.expiresAtMs = expiresAtMs;
            this.needsServerUnsave = needsServerUnsave;
        }
    }

    private final long ttlMs;
    private final int maxEntries;
    private final LinkedHashMap<Key, Entry> entries = new LinkedHashMap<>(32, 0.75f, true);

    public ForwardedGifTracker() {
        this(DEFAULT_TTL_MS, DEFAULT_MAX_ENTRIES);
    }

    ForwardedGifTracker(long ttlMs, int maxEntries) {
        if (ttlMs <= 0L) throw new IllegalArgumentException("ttlMs must be > 0");
        if (maxEntries <= 0) throw new IllegalArgumentException("maxEntries must be > 0");
        this.ttlMs = ttlMs;
        this.maxEntries = maxEntries;
    }

    public synchronized void recordForward(
            int account, long docId, boolean alreadyInRecentGifs, long nowMs) {
        if (docId == 0L) return;
        pruneExpiredLocked(nowMs);
        Key key = new Key(account, docId);
        Entry existing = entries.get(key);
        boolean needsServerUnsave = !alreadyInRecentGifs;
        if (existing != null && !existing.needsServerUnsave) {
            needsServerUnsave = false;
        }
        entries.put(key, new Entry(nowMs + ttlMs, needsServerUnsave));
        while (entries.size() > maxEntries) {
            Iterator<Map.Entry<Key, Entry>> it = entries.entrySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    public synchronized boolean shouldBlockAutoAdd(
            int account, long docId, boolean inUpdateMediaPaths, long nowMs) {
        return inUpdateMediaPaths && isTrackedLocked(account, docId, nowMs);
    }

    public synchronized boolean consumeServerUnsave(int account, long docId, long nowMs) {
        if (docId == 0L) return false;
        Key key = new Key(account, docId);
        Entry entry = entries.get(key);
        if (entry == null) return false;
        if (nowMs >= entry.expiresAtMs) {
            entries.remove(key);
            return false;
        }
        if (!entry.needsServerUnsave) return false;
        entry.needsServerUnsave = false;
        return true;
    }

    public synchronized boolean isTracked(int account, long docId, long nowMs) {
        return isTrackedLocked(account, docId, nowMs);
    }

    public synchronized void clear() {
        entries.clear();
    }

    synchronized int size() {
        return entries.size();
    }

    private boolean isTrackedLocked(int account, long docId, long nowMs) {
        if (docId == 0L) return false;
        Key key = new Key(account, docId);
        Entry entry = entries.get(key);
        if (entry == null) return false;
        if (nowMs >= entry.expiresAtMs) {
            entries.remove(key);
            return false;
        }
        return true;
    }

    private void pruneExpiredLocked(long nowMs) {
        Iterator<Map.Entry<Key, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            if (nowMs >= it.next().getValue().expiresAtMs) {
                it.remove();
            }
        }
    }
}
