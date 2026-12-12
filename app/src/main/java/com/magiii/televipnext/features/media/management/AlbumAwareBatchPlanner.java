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

/**
 * Pure planning layer. Never cuts a selected album at a batch boundary.
 * Its input must already follow the host's verified media timeline order.
 */
public final class AlbumAwareBatchPlanner {
    public static final int DEFAULT_MAX_BATCH_SIZE = 100;

    private AlbumAwareBatchPlanner() {}

    public static Plan plan(List<MediaEntry> timeline) {
        return plan(timeline, DEFAULT_MAX_BATCH_SIZE, Collections.emptySet());
    }

    public static Plan plan(List<MediaEntry> timeline, int maxBatchSize,
                            Set<MediaEntry.AlbumKey> incompleteAlbums) {
        return planInternal(timeline, maxBatchSize, incompleteAlbums, false);
    }

    /** Keeps batches within one source dialog to prevent grouped-ID collisions. */
    public static Plan planNativeForward(List<MediaEntry> timeline) {
        return planInternal(timeline, DEFAULT_MAX_BATCH_SIZE,
                Collections.emptySet(), true);
    }

    private static Plan planInternal(List<MediaEntry> timeline, int maxBatchSize,
                                     Set<MediaEntry.AlbumKey> incompleteAlbums,
                                     boolean splitOnDialogChange) {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(incompleteAlbums, "incompleteAlbums");
        if (maxBatchSize < 1) throw new IllegalArgumentException("Invalid batch size");

        // Preserve the caller's verified chronology, not the message ID order.
        Map<MediaKey, MediaEntry> unique = new LinkedHashMap<>();
        for (MediaEntry entry : timeline) {
            if (entry == null) throw new IllegalArgumentException("Null media entry");
            MediaEntry prior = unique.putIfAbsent(entry.key, entry);
            if (prior != null && prior.groupedId != entry.groupedId) {
                throw new IllegalArgumentException("Conflicting duplicate media: " + entry.key);
            }
        }
        List<Unit> units = new ArrayList<>();
        if (splitOnDialogChange) {
            // Coalesce selected album members at their first chronological occurrence.
            // Keep each chosen message once and never split a group across batches.
            Map<MediaEntry.AlbumKey, List<MediaEntry>> members = new LinkedHashMap<>();
            for (MediaEntry entry : unique.values()) {
                MediaEntry.AlbumKey album = entry.albumKey();
                if (album == null) continue;
                if (incompleteAlbums.contains(album)) {
                    throw new IllegalArgumentException("Unverified album: "
                            + album.groupedId);
                }
                members.computeIfAbsent(album, ignored -> new ArrayList<>()).add(entry);
            }
            Set<MediaEntry.AlbumKey> emitted = new HashSet<>();
            for (MediaEntry entry : unique.values()) {
                MediaEntry.AlbumKey album = entry.albumKey();
                if (album == null) {
                    units.add(new Unit(null, Collections.singletonList(entry)));
                } else if (emitted.add(album)) {
                    units.add(new Unit(album, members.get(album)));
                }
            }
        } else {
            // Generic planning retains its strict contiguous-album contract.
            Set<MediaEntry.AlbumKey> closedAlbums = new HashSet<>();
            MediaEntry.AlbumKey activeAlbum = null;
            List<MediaEntry> activeItems = new ArrayList<>();
            for (MediaEntry entry : unique.values()) {
                MediaEntry.AlbumKey nextAlbum = entry.albumKey();
                if (!Objects.equals(activeAlbum, nextAlbum)) {
                    if (!activeItems.isEmpty()) {
                        units.add(new Unit(activeAlbum, activeItems));
                        if (activeAlbum != null) closedAlbums.add(activeAlbum);
                    }
                    if (nextAlbum != null && (closedAlbums.contains(nextAlbum)
                            || incompleteAlbums.contains(nextAlbum))) {
                        throw new IllegalArgumentException("Unverified or noncontiguous album: "
                                + nextAlbum.groupedId);
                    }
                    activeItems = new ArrayList<>();
                    activeAlbum = nextAlbum;
                }
                activeItems.add(entry);
                if (activeAlbum == null) {
                    units.add(new Unit(null, activeItems));
                    activeItems = new ArrayList<>();
                }
            }
            if (!activeItems.isEmpty()) {
                units.add(new Unit(activeAlbum, activeItems));
            }
        }

        List<Batch> batches = new ArrayList<>();
        List<Unit> current = new ArrayList<>();
        int count = 0;
        long dialog = Long.MIN_VALUE;
        for (Unit unit : units) {
            if (unit.items.size() > maxBatchSize) {
                throw new IllegalArgumentException("Album exceeds maximum batch size");
            }
            long nextDialog = unit.items.get(0).key.sourceDialogId;
            if (!current.isEmpty() && (count + unit.items.size() > maxBatchSize
                    || (splitOnDialogChange && dialog != nextDialog))) {
                batches.add(new Batch(current));
                current = new ArrayList<>();
                count = 0;
            }
            if (current.isEmpty()) dialog = nextDialog;
            current.add(unit);
            count += unit.items.size();
        }
        if (!current.isEmpty()) batches.add(new Batch(current));
        return new Plan(batches, unique.size());
    }

    public static final class Unit {
        public final MediaEntry.AlbumKey albumKey;
        public final List<MediaEntry> items;

        private Unit(MediaEntry.AlbumKey albumKey, Collection<MediaEntry> items) {
            this.albumKey = albumKey;
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
        }
    }

    public static final class Batch {
        public final List<Unit> units;
        public final List<MediaEntry> entries;

        private Batch(Collection<Unit> units) {
            this.units = Collections.unmodifiableList(new ArrayList<>(units));
            List<MediaEntry> combined = new ArrayList<>();
            for (Unit u : units) combined.addAll(u.items);
            this.entries = Collections.unmodifiableList(combined);
        }
    }

    public static final class Plan {
        public final List<Batch> batches;
        public final int mediaCount;

        private Plan(Collection<Batch> batches, int mediaCount) {
            this.batches = Collections.unmodifiableList(new ArrayList<>(batches));
            this.mediaCount = mediaCount;
        }
    }
}
