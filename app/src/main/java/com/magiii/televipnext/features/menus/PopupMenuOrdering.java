package com.magiii.televipnext.features.menus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java popup child-ordering planner for TeleVip Next's injected menu sections.
 * Supports both legacy action-bar menus ({@link #planOrder}) and unified Main/Chat/Message
 * menus with optional native + TeleVip cross-interleaving ({@link #planUnifiedOrder}).
 */
public final class PopupMenuOrdering {

    public static final class LayoutEntry {
        public final int index;
        public final Integer tagId;
        public final boolean visible;
        public final boolean gap;

        public LayoutEntry(int index, Integer tagId, boolean visible, boolean gap) {
            this.index = index;
            this.tagId = tagId;
            this.visible = visible;
            this.gap = gap;
        }
    }

    public static final class OrderPlan {
        public final List<Integer> orderedIndices;
        public final boolean showDivider;
        public final boolean needsReorder;

        public OrderPlan(List<Integer> orderedIndices, boolean showDivider, boolean needsReorder) {
            this.orderedIndices = Collections.unmodifiableList(orderedIndices);
            this.showDivider = showDivider;
            this.needsReorder = needsReorder;
        }
    }

    public enum EntryKind {
        FIXED_TOP,
        NATIVE_ITEM,
        TELEVIP_ITEM,
        NATIVE_GAP,
        TELEVIP_DIVIDER,
        HUB
    }

    public static final class UnifiedEntry {
        public final int index;
        public final String id;
        public final EntryKind kind;
        public final boolean visible;

        public UnifiedEntry(int index, String id, EntryKind kind, boolean visible) {
            this.index = index;
            this.id = id;
            this.kind = kind;
            this.visible = visible;
        }
    }

    public static final class UnifiedOrderPlan {
        public final List<Integer> orderedIndices;
        public final boolean showDivider;
        public final List<Integer> hiddenNativeGapIndices;
        public final boolean needsReorder;

        public UnifiedOrderPlan(
                List<Integer> orderedIndices,
                boolean showDivider,
                List<Integer> hiddenNativeGapIndices,
                boolean needsReorder) {
            this.orderedIndices = Collections.unmodifiableList(orderedIndices);
            this.showDivider = showDivider;
            this.hiddenNativeGapIndices = Collections.unmodifiableList(hiddenNativeGapIndices);
            this.needsReorder = needsReorder;
        }
    }

    private PopupMenuOrdering() {}

    public static OrderPlan planOrder(
            List<LayoutEntry> entries,
            int dividerId,
            List<Integer> canonicalTeleVipIds,
            int hubId) {
        if (entries == null || entries.isEmpty()) {
            return new OrderPlan(Collections.emptyList(), false, false);
        }

        Set<Integer> directSet = canonicalTeleVipIds != null
                ? new HashSet<>(canonicalTeleVipIds)
                : Collections.emptySet();

        List<Integer> nativeIndices = new ArrayList<>();
        int dividerIndex = -1;
        List<Integer> extraDividerIndices = new ArrayList<>();
        Map<Integer, List<Integer>> directById = new LinkedHashMap<>();
        List<Integer> hubIndices = new ArrayList<>();

        boolean hasVisibleNative = false;
        boolean lastVisibleNativeIsGap = false;
        boolean hasVisibleTeleVip = false;

        for (LayoutEntry entry : entries) {
            if (entry == null) continue;
            Integer id = entry.tagId;
            if (id != null && id == dividerId) {
                if (dividerIndex < 0) {
                    dividerIndex = entry.index;
                } else {
                    extraDividerIndices.add(entry.index);
                }
            } else if (hubId != 0 && id != null && id == hubId) {
                hubIndices.add(entry.index);
                if (entry.visible) {
                    hasVisibleTeleVip = true;
                }
            } else if (id != null && directSet.contains(id)) {
                directById.computeIfAbsent(id, k -> new ArrayList<>(1)).add(entry.index);
                if (entry.visible) {
                    hasVisibleTeleVip = true;
                }
            } else {
                nativeIndices.add(entry.index);
                if (entry.visible) {
                    if (entry.gap) {
                        if (hasVisibleNative) {
                            lastVisibleNativeIsGap = true;
                        }
                    } else {
                        hasVisibleNative = true;
                        lastVisibleNativeIsGap = false;
                    }
                }
            }
        }

        boolean showDivider = hasVisibleNative && hasVisibleTeleVip && !lastVisibleNativeIsGap;

        List<Integer> ordered = new ArrayList<>(entries.size());
        ordered.addAll(nativeIndices);
        if (dividerIndex >= 0) {
            ordered.add(dividerIndex);
        }
        ordered.addAll(extraDividerIndices);
        if (canonicalTeleVipIds != null) {
            for (Integer cid : canonicalTeleVipIds) {
                if (cid == null) continue;
                List<Integer> matches = directById.remove(cid);
                if (matches != null) {
                    ordered.addAll(matches);
                }
            }
        }
        for (List<Integer> remaining : directById.values()) {
            ordered.addAll(remaining);
        }
        ordered.addAll(hubIndices);

        return new OrderPlan(ordered, showDivider, computeNeedsReorder(ordered, entries.size()));
    }

    /**
     * Plans child order and divider visibility for unified menus containing both Telegram native
     * items and TeleVip Next items. When {@code interleaved} is {@code false}, native items stay
     * above {@code TELEVIP_DIVIDER} and TeleVip items sit below it with {@code HUB} strictly last.
     * When {@code interleaved} is {@code true}, pinned native and TeleVip items appear together
     * in exact {@code orderedDirectIds} order and {@code TELEVIP_DIVIDER} moves right before {@code HUB}.
     */
    public static UnifiedOrderPlan planUnifiedOrder(
            List<UnifiedEntry> entries,
            List<String> orderedDirectIds,
            boolean interleaved) {
        if (entries == null || entries.isEmpty()) {
            return new UnifiedOrderPlan(
                    Collections.emptyList(), false, Collections.emptyList(), false);
        }

        Map<String, Integer> rankById = new HashMap<>();
        if (orderedDirectIds != null) {
            for (int i = 0; i < orderedDirectIds.size(); i++) {
                String id = orderedDirectIds.get(i);
                if (id != null) rankById.putIfAbsent(id, i);
            }
        }

        List<UnifiedEntry> fixedTop = new ArrayList<>();
        List<UnifiedEntry> nativeBlock = new ArrayList<>();
        List<UnifiedEntry> pinnedNative = new ArrayList<>();
        List<UnifiedEntry> otherNative = new ArrayList<>();
        List<UnifiedEntry> nativeGaps = new ArrayList<>();
        List<UnifiedEntry> pinnedTeleVip = new ArrayList<>();
        List<UnifiedEntry> otherTeleVip = new ArrayList<>();
        List<UnifiedEntry> dividers = new ArrayList<>();
        List<UnifiedEntry> hubs = new ArrayList<>();

        boolean hasVisibleFixedTop = false;
        boolean hasVisiblePinnedNative = false;
        boolean hasVisiblePinnedTeleVip = false;
        boolean hasVisibleHub = false;

        for (UnifiedEntry e : entries) {
            if (e == null || e.kind == null) continue;
            switch (e.kind) {
                case FIXED_TOP:
                    fixedTop.add(e);
                    if (e.visible) hasVisibleFixedTop = true;
                    break;
                case NATIVE_GAP:
                    nativeBlock.add(e);
                    nativeGaps.add(e);
                    break;
                case NATIVE_ITEM:
                    nativeBlock.add(e);
                    if (e.id != null && rankById.containsKey(e.id)) {
                        pinnedNative.add(e);
                        if (e.visible) hasVisiblePinnedNative = true;
                    } else {
                        otherNative.add(e);
                    }
                    break;
                case TELEVIP_ITEM:
                    if (e.id != null && rankById.containsKey(e.id)) {
                        pinnedTeleVip.add(e);
                        if (e.visible) hasVisiblePinnedTeleVip = true;
                    } else {
                        otherTeleVip.add(e);
                    }
                    break;
                case TELEVIP_DIVIDER:
                    dividers.add(e);
                    break;
                case HUB:
                    hubs.add(e);
                    if (e.visible) hasVisibleHub = true;
                    break;
            }
        }

        Comparator<UnifiedEntry> byRank = Comparator
                .comparingInt((UnifiedEntry e) -> rankById.getOrDefault(e.id, Integer.MAX_VALUE))
                .thenComparingInt(e -> e.index);

        List<Integer> ordered = new ArrayList<>(entries.size());
        List<Integer> hiddenNativeGaps = new ArrayList<>();
        boolean showDivider;

        for (UnifiedEntry e : fixedTop) {
            ordered.add(e.index);
        }

        if (interleaved) {
            List<UnifiedEntry> pinnedAll = new ArrayList<>(pinnedNative.size() + pinnedTeleVip.size());
            pinnedAll.addAll(pinnedNative);
            pinnedAll.addAll(pinnedTeleVip);
            pinnedAll.sort(byRank);

            boolean hasVisiblePinnedAll = hasVisiblePinnedNative || hasVisiblePinnedTeleVip;
            List<Integer> trailingHiddenGaps = new ArrayList<>();
            if (hasVisibleFixedTop && hasVisiblePinnedAll && !nativeGaps.isEmpty()) {
                ordered.add(nativeGaps.get(0).index);
                for (int i = 1; i < nativeGaps.size(); i++) {
                    trailingHiddenGaps.add(nativeGaps.get(i).index);
                    hiddenNativeGaps.add(nativeGaps.get(i).index);
                }
            } else {
                for (UnifiedEntry g : nativeGaps) {
                    trailingHiddenGaps.add(g.index);
                    hiddenNativeGaps.add(g.index);
                }
            }

            for (UnifiedEntry e : pinnedAll) ordered.add(e.index);
            for (UnifiedEntry e : otherNative) ordered.add(e.index);
            for (UnifiedEntry e : otherTeleVip) ordered.add(e.index);
            ordered.addAll(trailingHiddenGaps);

            showDivider = (hasVisibleFixedTop || hasVisiblePinnedAll) && hasVisibleHub;
            for (UnifiedEntry d : dividers) ordered.add(d.index);
            for (UnifiedEntry h : hubs) ordered.add(h.index);
        } else {
            boolean nativeReordered = isOrderChanged(pinnedNative, rankById);
            boolean hasVisibleBeforeDivider = hasVisibleFixedTop || hasVisiblePinnedNative;

            if (!nativeReordered) {
                List<Integer> blockIndices = new ArrayList<>(nativeBlock.size());
                boolean seenVisibleContent = hasVisibleFixedTop;
                int lastVisibleGapPos = -1;
                for (UnifiedEntry e : nativeBlock) {
                    if (e.kind == EntryKind.NATIVE_GAP) {
                        if (!e.visible || !seenVisibleContent || lastVisibleGapPos >= 0) {
                            hiddenNativeGaps.add(e.index);
                        } else {
                            lastVisibleGapPos = blockIndices.size();
                        }
                    } else if (e.visible) {
                        seenVisibleContent = true;
                        lastVisibleGapPos = -1;
                    }
                    blockIndices.add(e.index);
                }
                if (lastVisibleGapPos >= 0) {
                    hiddenNativeGaps.add(blockIndices.get(lastVisibleGapPos));
                }
                ordered.addAll(blockIndices);
            } else {
                pinnedNative.sort(byRank);
                if (hasVisibleFixedTop && hasVisiblePinnedNative && !nativeGaps.isEmpty()) {
                    ordered.add(nativeGaps.get(0).index);
                    for (int i = 1; i < nativeGaps.size(); i++) {
                        ordered.add(nativeGaps.get(i).index);
                        hiddenNativeGaps.add(nativeGaps.get(i).index);
                    }
                } else {
                    for (UnifiedEntry g : nativeGaps) {
                        ordered.add(g.index);
                        hiddenNativeGaps.add(g.index);
                    }
                }
                for (UnifiedEntry e : pinnedNative) ordered.add(e.index);
                for (UnifiedEntry e : otherNative) ordered.add(e.index);
            }

            pinnedTeleVip.sort(byRank);
            boolean hasVisibleAfterDivider = hasVisiblePinnedTeleVip || hasVisibleHub;
            showDivider = hasVisibleBeforeDivider && hasVisibleAfterDivider;

            for (UnifiedEntry d : dividers) ordered.add(d.index);
            for (UnifiedEntry e : pinnedTeleVip) ordered.add(e.index);
            for (UnifiedEntry e : otherTeleVip) ordered.add(e.index);
            for (UnifiedEntry h : hubs) ordered.add(h.index);
        }

        return new UnifiedOrderPlan(
                ordered, showDivider, hiddenNativeGaps, computeNeedsReorder(ordered, entries.size()));
    }

    private static boolean isOrderChanged(List<UnifiedEntry> pinnedNative, Map<String, Integer> rankById) {
        int prevRank = -1;
        for (UnifiedEntry e : pinnedNative) {
            if (!e.visible) continue;
            int r = rankById.getOrDefault(e.id, Integer.MAX_VALUE);
            if (r < prevRank) return true;
            prevRank = r;
        }
        return false;
    }

    private static boolean computeNeedsReorder(List<Integer> ordered, int entryCount) {
        if (ordered.size() != entryCount) return true;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i) != i) return true;
        }
        return false;
    }

    public static String formatHubSubtext(String template, int count, String fallbackUnit) {
        if (count <= 0) return "";
        if (template != null && !template.trim().isEmpty()) {
            try {
                if (template.contains("%")) {
                    String formatted = String.format(Locale.US, template, count);
                    if (!formatted.trim().isEmpty()) {
                        return formatted;
                    }
                }
            } catch (Throwable ignored) {}
        }
        String unit = (fallbackUnit != null && !fallbackUnit.trim().isEmpty())
                ? fallbackUnit.trim()
                : "tools";
        return count + " " + unit;
    }
}
