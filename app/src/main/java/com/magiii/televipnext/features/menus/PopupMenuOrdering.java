package com.magiii.televipnext.features.menus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java popup child-ordering planner for TeleVip Next's injected menu sections.
 * Guarantees that native Telegram items stay in their original relative order, followed by at most
 * one native divider (suppressed when there are no preceding visible native items, no visible
 * TeleVip items, or a visible native gap already sits immediately before the TeleVip section),
 * followed by canonical-order direct TeleVip actions, and finally the TeleVip Hub entry last.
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

        boolean needsReorder = ordered.size() != entries.size();
        if (!needsReorder) {
            for (int i = 0; i < ordered.size(); i++) {
                if (ordered.get(i) != i) {
                    needsReorder = true;
                    break;
                }
            }
        }
        return new OrderPlan(ordered, showDivider, needsReorder);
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
