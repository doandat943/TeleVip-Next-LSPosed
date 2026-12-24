package com.magiii.televipnext.features.media.management;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Isolated from SharedMediaLayout's native 100-item SparseArray selection. */
public final class BulkMediaSelection {
    private final Map<MediaKey, MediaEntry> selected = new LinkedHashMap<>();

    public synchronized int size() {
        return selected.size();
    }

    public synchronized boolean contains(MediaKey key) {
        return selected.containsKey(key);
    }

    public synchronized void setSelected(MediaEntry entry, boolean enabled) {
        Objects.requireNonNull(entry, "entry");
        if (enabled) selected.put(entry.key, entry);
        else selected.remove(entry.key);
    }

    public synchronized void addAll(Collection<MediaEntry> entries) {
        for (MediaEntry entry : entries) setSelected(entry, true);
    }

    public synchronized void clear() {
        selected.clear();
    }

    public synchronized List<MediaEntry> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(selected.values()));
    }

    /**
     * Endpoints are inclusive. If the host did not load the intervening pages,
     * fail instead of silently selecting a truncated range.
     */
    public synchronized int selectRange(
            List<MediaEntry> orderedTimeline, MediaKey start, MediaKey end, boolean entireRangeLoaded) {
        Objects.requireNonNull(orderedTimeline, "orderedTimeline");
        if (!entireRangeLoaded) throw new IllegalStateException("Range not fully loaded");
        int startIndex = -1;
        int endIndex = -1;
        for (int i = 0; i < orderedTimeline.size(); i++) {
            MediaKey key = orderedTimeline.get(i).key;
            if (start.equals(key)) startIndex = i;
            if (end.equals(key)) endIndex = i;
        }
        if (startIndex == -1 || endIndex == -1) {
            throw new IllegalArgumentException("Range endpoint not found");
        }
        int before = selected.size();
        for (int i = Math.min(startIndex, endIndex); i <= Math.max(startIndex, endIndex); i++) {
            MediaEntry e = orderedTimeline.get(i);
            selected.put(e.key, e);
        }
        return selected.size() - before;
    }

    /**
     * Prevents false "N items selected" claims when the host SparseArrays are
     * incomplete, duplicated, or failed to accept a click.
     */
    public static boolean verifyNativeSelection(
            int rawNativeCount, List<MediaEntry> identified, int rejectedOperations) {
        if (rawNativeCount < 0 || identified == null || rejectedOperations != 0
                || rawNativeCount != identified.size()) {
            return false;
        }
        Set<MediaKey> distinct = new HashSet<>();
        for (MediaEntry entry : identified) {
            if (entry == null || !distinct.add(entry.key)) return false;
        }
        return distinct.size() == rawNativeCount;
    }
}
