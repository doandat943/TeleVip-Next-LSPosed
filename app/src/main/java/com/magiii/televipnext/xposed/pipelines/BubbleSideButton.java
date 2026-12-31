package com.magiii.televipnext.xposed.pipelines;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Single Source of Truth contract, registry ordering helper, and pure-JVM stacked layout engine
 * for floating {@code 32dp} side buttons rendered beside Telegram {@code ChatMessageCell} bubbles.
 *
 * <p>Kept free of Android runtime class instantiation so JVM unit tests can exercise layout math
 * and registry deduplication/ordering directly without Looper or Canvas stubs.</p>
 */
public final class BubbleSideButton {

    public static final int PRIORITY_TRANSLATE = 10;
    public static final int PRIORITY_FILTER_REHIDE = 20;
    public static final int PRIORITY_CUSTOM_ACTION = 30;

    public static final int POSITION_FLAG_LEFT = 1;
    public static final int POSITION_FLAG_RIGHT = 2;
    public static final int POSITION_FLAG_TOP = 4;
    public static final int POSITION_FLAG_BOTTOM = 8;

    static final float MIN_TIGHT_BTN_RATIO = 0.75f;
    static final float TIGHT_GAP_RATIO = 0.125f;
    static final float TIGHT_EDGE_RATIO = 0.5f;
    static final float NATIVE_SIDE_SPAN_RATIO = 1.15f;

    /**
     * Mirrors Telegram's {@code ChatMessageCell#checkNeedDrawShareButton} / {@code drawSideButton}
     * album anchor rule: only the bottom-outer corner cell of a media album (or the {@code last}
     * cell of a document group) hosts side buttons.
     */
    public static boolean isGroupSideButtonAnchor(
            boolean inGroup,
            boolean isDocuments,
            int positionFlags,
            boolean positionLast,
            boolean isOutgoing) {
        if (!inGroup) {
            return true;
        }
        if (isDocuments || positionFlags == 0) {
            return positionLast;
        }
        int outerHoriz = isOutgoing ? POSITION_FLAG_LEFT : POSITION_FLAG_RIGHT;
        return (positionFlags & POSITION_FLAG_BOTTOM) != 0 && (positionFlags & outerHoriz) != 0;
    }

    private static final Comparator<Action> ACTION_ORDER =
            Comparator.comparingInt(Action::getPriority).thenComparing(Action::getId);

    private BubbleSideButton() {}

    /**
     * Immutable visual state returned by {@link Action#evaluate(View, Object)}.
     * Use {@link #IDLE}, {@link #ACTIVE}, {@link #LOADING}, or {@link #of(boolean, boolean)}
     * to avoid per-frame allocations during draw passes.
     */
    public static final class ButtonState {
        public static final ButtonState IDLE = new ButtonState(false, false);
        public static final ButtonState ACTIVE = new ButtonState(true, false);
        public static final ButtonState LOADING = new ButtonState(false, true);
        public static final ButtonState ACTIVE_LOADING = new ButtonState(true, true);

        public final boolean active;
        public final boolean loading;

        private ButtonState(boolean active, boolean loading) {
            this.active = active;
            this.loading = loading;
        }

        public static ButtonState of(boolean active, boolean loading) {
            if (active && loading) return ACTIVE_LOADING;
            if (active) return ACTIVE;
            if (loading) return LOADING;
            return IDLE;
        }
    }

    /** Feature button plugin hosted by {@link BubbleSideButtonHost}. */
    public interface Action {
        /** Globally unique identifier (used for deduplication and tie-break ordering). */
        String getId();

        /** Lower priority sits closest to the bubble bottom anchor; higher stacks cleanly above. */
        int getPriority();

        /** Fast O(1) global check letting the pipeline skip per-cell draw work when the feature is inactive. */
        default boolean isGloballyEnabled() {
            return true;
        }

        /** Evaluates visibility and visual state on {@code cell}; {@code null} hides the button. */
        ButtonState evaluate(View cell, Object rawMsgObj);

        /** Draws the centered icon inside the {@code 32dp} button circle. */
        void drawIcon(
                Context ctx,
                Canvas canvas,
                float cx,
                float cy,
                float iconSizePx,
                ButtonState state);

        /** Handles a tap within the button hit area. */
        void onTap(View cell, Object rawMsgObj);

        /** Optional long-press delay in milliseconds ({@code <= 0} means tap-only). */
        default int getLongPressTimeoutMs(View cell, Object rawMsgObj) {
            return 0;
        }

        /** Handles a long-press once {@link #getLongPressTimeoutMs(View, Object)} elapses. */
        default void onLongPress(View cell, Object rawMsgObj) {}
    }

    /** Pure-JVM immutable circle geometry for one rendered side button slot. */
    public static final class SlotLayout {
        public static final SlotLayout HIDDEN = new SlotLayout(false, 0f, 0f, 0f, false);

        public final boolean visible;
        public final float cx;
        public final float cy;
        public final float radius;
        public final boolean insideBubble;

        public SlotLayout(boolean visible, float cx, float cy, float radius, boolean insideBubble) {
            this.visible = visible;
            this.cx = cx;
            this.cy = cy;
            this.radius = radius;
            this.insideBubble = insideBubble;
        }
    }

    /**
     * Pure-JVM sorted registry helper: deduplicates by {@link Action#getId()} and orders
     * deterministically by {@code (priority, id)}.
     */
    public static List<Action> upsertSortedActions(List<Action> current, Action action) {
        if (action == null) {
            return current != null ? current : Collections.emptyList();
        }
        String id = action.getId();
        if (id == null || id.trim().isEmpty()) {
            return current != null ? current : Collections.emptyList();
        }
        int initialSize = current != null ? current.size() + 1 : 1;
        List<Action> next = new ArrayList<>(initialSize);
        if (current != null) {
            for (int i = 0, n = current.size(); i < n; i++) {
                Action existing = current.get(i);
                if (existing != null && !id.equals(existing.getId())) {
                    next.add(existing);
                }
            }
        }
        next.add(action);
        next.sort(ACTION_ORDER);
        return Collections.unmodifiableList(next);
    }

    /** Convenience single-slot wrapper around {@link #computeStackedLayouts}. */
    public static SlotLayout computeButtonPosition(
            int cellWidth,
            int cellHeight,
            int bgLeft,
            int bgTop,
            int bgRight,
            int bgBottom,
            boolean isOutgoing,
            boolean sideButtonVisible,
            float sideStartX,
            float sideStartY,
            float btnSizePx,
            float hGapPx,
            float vGapPx,
            float edgePadPx,
            float minBubbleWidthPx,
            float minBubbleHeightPx,
            boolean rtl) {
        SlotLayout[] slots = computeStackedLayouts(
                1, cellWidth, cellHeight, bgLeft, bgTop, bgRight, bgBottom,
                isOutgoing, sideButtonVisible, sideStartX, sideStartY,
                btnSizePx, hGapPx, vGapPx, edgePadPx, minBubbleWidthPx, minBubbleHeightPx, rtl);
        return slots.length > 0 ? slots[0] : SlotLayout.HIDDEN;
    }

    /**
     * Computes {@code slotCount} non-overlapping {@link SlotLayout} circles of diameter
     * {@code btnSizePx}, avoiding Telegram's native {@code drawSideButton} when visible.
     *
     * <p>Slot {@code 0} sits closest to the bottom bubble anchor (or directly above the native side
     * button in the exact same column). Subsequent slots stack vertically upward, stepping cleanly
     * into an adjacent outer column (or top-end inside full-width bubbles) before ever overlapping.</p>
     */
    public static SlotLayout[] computeStackedLayouts(
            int slotCount,
            int cellWidth,
            int cellHeight,
            int bgLeft,
            int bgTop,
            int bgRight,
            int bgBottom,
            boolean isOutgoing,
            boolean sideButtonVisible,
            float sideStartX,
            float sideStartY,
            float btnSizePx,
            float hGapPx,
            float vGapPx,
            float edgePadPx,
            float minBubbleWidthPx,
            float minBubbleHeightPx,
            boolean rtl) {
        return computeStackedLayouts(
                slotCount,
                cellWidth, cellHeight,
                bgLeft, bgTop, bgRight, bgBottom,
                isOutgoing,
                sideButtonVisible, sideStartX, sideStartY, btnSizePx,
                false, -1f, -1f,
                btnSizePx, hGapPx, vGapPx, edgePadPx, minBubbleWidthPx, minBubbleHeightPx,
                rtl);
    }

    /**
     * Full native-aware stacked layout solver accounting for variable-height native side buttons
     * (e.g. {@code 64dp} sponsored close+more or {@code 50dp} sticker comment counter) and
     * Telegram's secondary native side button ({@code drawSummarizeButton}).
     */
    public static SlotLayout[] computeStackedLayouts(
            int slotCount,
            int cellWidth,
            int cellHeight,
            int bgLeft,
            int bgTop,
            int bgRight,
            int bgBottom,
            boolean isOutgoing,
            boolean sideButtonVisible,
            float sideStartX,
            float sideStartY,
            float nativeSideHeightPx,
            boolean nativeSecondVisible,
            float secondStartX,
            float secondStartY,
            float btnSizePx,
            float hGapPx,
            float vGapPx,
            float edgePadPx,
            float minBubbleWidthPx,
            float minBubbleHeightPx,
            boolean rtl) {
        if (slotCount <= 0) {
            return new SlotLayout[0];
        }
        SlotLayout[] out = new SlotLayout[slotCount];
        if (cellWidth <= 0 || cellHeight <= 0 || btnSizePx <= 0f) {
            Arrays.fill(out, SlotLayout.HIDDEN);
            return out;
        }
        if (bgRight <= bgLeft + minBubbleWidthPx || bgBottom <= bgTop + minBubbleHeightPx) {
            Arrays.fill(out, SlotLayout.HIDDEN);
            return out;
        }
        float anchorTop = Math.max(0f, bgTop);
        float anchorBottom = Math.min(cellHeight, bgBottom);
        if (anchorBottom <= anchorTop) {
            Arrays.fill(out, SlotLayout.HIDDEN);
            return out;
        }

        float radius = btnSizePx / 2f;
        float minCx = radius + edgePadPx;
        float maxCx = Math.max(minCx, cellWidth - radius - edgePadPx);
        float minCy = radius + edgePadPx;
        float maxCy = Math.max(minCy, cellHeight - radius - edgePadPx);

        boolean hasNativeSideBtn = sideButtonVisible
                && sideStartX > 0f
                && sideStartX + btnSizePx <= cellWidth + edgePadPx
                && sideStartY >= 0f
                && sideStartY < cellHeight;
        float effNativeHeightPx = Math.max(btnSizePx, nativeSideHeightPx);
        float sideButtonSpanPx = Math.max(btnSizePx, btnSizePx * NATIVE_SIDE_SPAN_RATIO);
        boolean hasNativeSecondBtn = hasNativeSideBtn
                && nativeSecondVisible
                && secondStartX > 0f
                && secondStartX + btnSizePx <= cellWidth + edgePadPx
                && secondStartY >= 0f
                && secondStartY < cellHeight;

        out[0] = computeSlotZero(
                cellWidth, bgLeft, bgRight, anchorTop, anchorBottom,
                isOutgoing,
                hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, effNativeHeightPx,
                hasNativeSecondBtn, secondStartX, secondStartY,
                btnSizePx, radius, hGapPx, vGapPx, edgePadPx, minCx, maxCx, minCy, maxCy, rtl);

        if (slotCount == 1) {
            return out;
        }

        float colRadius = out[0].radius;
        float colBtnSize = (!out[0].insideBubble && colRadius < radius) ? (colRadius * 2f) : btnSizePx;
        float colEdgePad = (!out[0].insideBubble && colRadius < radius)
                ? Math.max(1f, edgePadPx * TIGHT_EDGE_RATIO) : edgePadPx;
        float colMinCx = colRadius + colEdgePad;
        float colMaxCx = Math.max(colMinCx, cellWidth - colRadius - colEdgePad);
        float colMinCy = colRadius + colEdgePad;
        float colMaxCy = Math.max(colMinCy, cellHeight - colRadius - colEdgePad);

        float anchorBottomCy = clamp(
                Math.max(anchorTop + colRadius + colEdgePad, anchorBottom - colEdgePad - colRadius),
                colMinCy, colMaxCy);
        float nativeRowCy = clamp(sideStartY + radius, minCy, maxCy);
        float minTopCy = Math.max(colEdgePad, anchorTop) + colRadius;
        float stepX = colBtnSize + hGapPx;

        for (int i = 1; i < slotCount; i++) {
            SlotLayout prev = out[i - 1];
            SlotLayout next = null;

            // 1. Stack vertically directly above Slot i - 1 when outer gutter has vertical headroom
            float aboveCy = prev.cy - colBtnSize - vGapPx;
            if (!prev.insideBubble && aboveCy >= minTopCy - 2f) {
                float candCy = Math.max(colMinCy, aboveCy);
                if (!overlapsAny(prev.cx, candCy, colBtnSize, colRadius, out, i,
                        hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, effNativeHeightPx,
                        hasNativeSecondBtn, secondStartX, secondStartY)) {
                    next = new SlotLayout(true, prev.cx, candCy, colRadius, false);
                } else if (hasNativeSecondBtn) {
                    // Jump cleanly above Telegram's native summarize button when Slot i - 1 sat just below it
                    float aboveSecondCy = secondStartY - vGapPx - colRadius;
                    if (aboveSecondCy >= minTopCy - 2f) {
                        float cand2Cy = Math.max(colMinCy, aboveSecondCy);
                        if (!overlapsAny(prev.cx, cand2Cy, colBtnSize, colRadius, out, i,
                                hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, effNativeHeightPx,
                                hasNativeSecondBtn, secondStartX, secondStartY)) {
                            next = new SlotLayout(true, prev.cx, cand2Cy, colRadius, false);
                        }
                    }
                }
            }

            // 2. Step horizontally into an adjacent outer column (or inside top-end if full-width)
            if (next == null) {
                float resetCy = (hasNativeSideBtn && Math.abs(prev.cy - nativeRowCy) <= 2f)
                        ? prev.cy
                        : anchorBottomCy;
                if (!prev.insideBubble) {
                    next = findOuterColumnSlot(
                            prev, i, out, bgLeft, bgRight, isOutgoing,
                            hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, effNativeHeightPx,
                            hasNativeSecondBtn, secondStartX, secondStartY,
                            nativeRowCy, colBtnSize, colRadius, hGapPx, colEdgePad, stepX, resetCy, colMinCx, colMaxCx);
                }
                if (next == null) {
                    next = findInsideBubbleSlot(
                            prev, i, out, bgLeft, bgRight, anchorTop, isOutgoing,
                            hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, effNativeHeightPx,
                            hasNativeSecondBtn, secondStartX, secondStartY,
                            btnSizePx, radius, hGapPx, vGapPx, edgePadPx, btnSizePx + hGapPx,
                            minCx, maxCx, minCy, maxCy, rtl);
                }
            }

            out[i] = next != null ? next : SlotLayout.HIDDEN;
        }
        return out;
    }

    private static SlotLayout computeSlotZero(
            int cellWidth,
            int bgLeft,
            int bgRight,
            float anchorTop,
            float anchorBottom,
            boolean isOutgoing,
            boolean hasNativeSideBtn,
            float sideStartX,
            float sideStartY,
            float sideButtonSpanPx,
            float nativeSideHeightPx,
            boolean hasNativeSecondBtn,
            float secondStartX,
            float secondStartY,
            float btnSizePx,
            float radius,
            float hGapPx,
            float vGapPx,
            float edgePadPx,
            float minCx,
            float maxCx,
            float minCy,
            float maxCy,
            boolean rtl) {
        float cx;
        float cy = 0f;
        float effRadius = radius;
        float effEdge = edgePadPx;
        boolean insideBubble = false;

        if (hasNativeSideBtn) {
            cx = sideStartX + radius;
            float aboveCy = sideStartY - vGapPx - radius;
            float minTopCy = Math.max(edgePadPx, anchorTop) + radius;
            boolean placed = false;

            if (aboveCy >= minTopCy - 2f
                    && !overlapsRect(cx, aboveCy, radius, hasNativeSecondBtn, secondStartX, secondStartY, btnSizePx, btnSizePx)) {
                cy = aboveCy;
                placed = true;
            } else if (hasNativeSecondBtn) {
                float aboveSecondCy = Math.min(sideStartY, secondStartY) - vGapPx - radius;
                if (aboveSecondCy >= minTopCy - 2f
                        && !overlapsRect(cx, aboveSecondCy, radius, true, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx)
                        && !overlapsRect(cx, aboveSecondCy, radius, true, secondStartX, secondStartY, btnSizePx, btnSizePx)) {
                    cy = aboveSecondCy;
                    placed = true;
                }
            }

            if (!placed) {
                float belowCy = sideStartY + nativeSideHeightPx + vGapPx + radius;
                if (belowCy + radius <= anchorBottom + 2f && belowCy <= maxCy
                        && !overlapsRect(cx, belowCy, radius, hasNativeSecondBtn, secondStartX, secondStartY, btnSizePx, btnSizePx)) {
                    cy = belowCy;
                } else if (sideStartX + sideButtonSpanPx + btnSizePx + hGapPx <= cellWidth - edgePadPx) {
                    cx = sideStartX + sideButtonSpanPx + hGapPx + radius;
                    cy = sideStartY + radius;
                } else if (bgLeft > sideStartX && sideStartX - hGapPx - btnSizePx >= edgePadPx) {
                    cx = sideStartX - hGapPx - radius;
                    cy = sideStartY + radius;
                } else {
                    cy = Math.max(radius + edgePadPx, aboveCy);
                }
            }
        } else {
            float minGap = Math.min(hGapPx, btnSizePx * TIGHT_GAP_RATIO);
            float minEdge = Math.max(1f, edgePadPx * TIGHT_EDGE_RATIO);
            float minBtn = btnSizePx * MIN_TIGHT_BTN_RATIO;

            if (!isOutgoing) {
                float outerGutter = cellWidth - bgRight;
                if (outerGutter >= btnSizePx + hGapPx + edgePadPx) {
                    cx = bgRight + hGapPx + radius;
                } else if (outerGutter >= btnSizePx + minGap + minEdge) {
                    effEdge = clamp(outerGutter - btnSizePx - minGap, minEdge, edgePadPx);
                    cx = cellWidth - effEdge - radius;
                } else if (outerGutter >= minBtn + minGap + minEdge) {
                    float effBtn = clamp(outerGutter - minGap - minEdge, minBtn, btnSizePx);
                    effRadius = effBtn * 0.5f;
                    effEdge = minEdge;
                    cx = cellWidth - effEdge - effRadius;
                } else {
                    insideBubble = true;
                    cx = rtl ? (bgLeft + hGapPx + radius) : (bgRight - hGapPx - radius);
                    cy = Math.max(edgePadPx, anchorTop + edgePadPx * 2f) + radius;
                }
            } else {
                float outerGutter = bgLeft;
                if (outerGutter >= btnSizePx + hGapPx + edgePadPx) {
                    cx = bgLeft - hGapPx - radius;
                } else if (outerGutter >= btnSizePx + minGap + minEdge) {
                    effEdge = clamp(outerGutter - btnSizePx - minGap, minEdge, edgePadPx);
                    cx = effEdge + radius;
                } else if (outerGutter >= minBtn + minGap + minEdge) {
                    float effBtn = clamp(outerGutter - minGap - minEdge, minBtn, btnSizePx);
                    effRadius = effBtn * 0.5f;
                    effEdge = minEdge;
                    cx = effEdge + effRadius;
                } else {
                    insideBubble = true;
                    cx = rtl ? (bgRight - hGapPx - radius) : (bgLeft + hGapPx + radius);
                    cy = Math.max(edgePadPx, anchorTop + edgePadPx * 2f) + radius;
                }
            }
            if (!insideBubble) {
                cy = Math.max(anchorTop + effRadius + effEdge, anchorBottom - effEdge - effRadius);
            }
        }

        float effMinCx = effRadius + effEdge;
        float effMaxCx = Math.max(effMinCx, cellWidth - effRadius - effEdge);
        float effMinCy = effRadius + effEdge;
        float effMaxCy = (effRadius < radius || effEdge < edgePadPx)
                ? Math.max(effMinCy, (maxCy + radius + edgePadPx) - effRadius - effEdge)
                : maxCy;
        return new SlotLayout(true, clamp(cx, effMinCx, effMaxCx), clamp(cy, effMinCy, effMaxCy), effRadius, insideBubble);
    }

    private static SlotLayout findOuterColumnSlot(
            SlotLayout prev,
            int placedCount,
            SlotLayout[] placed,
            int bgLeft,
            int bgRight,
            boolean isOutgoing,
            boolean hasNativeSideBtn,
            float sideStartX,
            float sideStartY,
            float sideButtonSpanPx,
            float nativeSideHeightPx,
            boolean hasNativeSecondBtn,
            float secondStartX,
            float secondStartY,
            float nativeRowCy,
            float btnSizePx,
            float radius,
            float hGapPx,
            float edgePadPx,
            float stepX,
            float resetCy,
            float minCx,
            float maxCx) {
        if (!isOutgoing) {
            SlotLayout right = tryOuterRightColumn(
                    prev, placedCount, placed, bgRight,
                    hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx,
                    hasNativeSecondBtn, secondStartX, secondStartY,
                    nativeRowCy, btnSizePx, radius, hGapPx, stepX, resetCy, maxCx);
            if (right != null) return right;

            return tryOuterLeftColumn(
                    null, placedCount, placed, bgLeft,
                    hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx,
                    hasNativeSecondBtn, secondStartX, secondStartY,
                    btnSizePx, radius, hGapPx, edgePadPx, stepX, resetCy, minCx);
        }

        SlotLayout left = tryOuterLeftColumn(
                prev, placedCount, placed, bgLeft,
                hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx,
                hasNativeSecondBtn, secondStartX, secondStartY,
                btnSizePx, radius, hGapPx, edgePadPx, stepX, resetCy, minCx);
        if (left != null) return left;

        return tryOuterRightColumn(
                null, placedCount, placed, bgRight,
                hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx,
                hasNativeSecondBtn, secondStartX, secondStartY,
                nativeRowCy, btnSizePx, radius, hGapPx, stepX, resetCy, maxCx);
    }

    private static SlotLayout tryOuterRightColumn(
            SlotLayout prev,
            int placedCount,
            SlotLayout[] placed,
            int bgRight,
            boolean hasNativeSideBtn,
            float sideStartX,
            float sideStartY,
            float sideButtonSpanPx,
            float nativeSideHeightPx,
            boolean hasNativeSecondBtn,
            float secondStartX,
            float secondStartY,
            float nativeRowCy,
            float btnSizePx,
            float radius,
            float hGapPx,
            float stepX,
            float resetCy,
            float maxCx) {
        float candCx;
        if (prev != null && prev.cx >= bgRight - 1f) {
            candCx = prev.cx + stepX;
        } else {
            float maxRight = maxOuterRightCx(placed, placedCount, bgRight);
            candCx = Float.isNaN(maxRight) ? (bgRight + hGapPx + radius) : (maxRight + stepX);
        }
        if (hasNativeSideBtn && Math.abs(resetCy - nativeRowCy) < Math.max(btnSizePx, nativeSideHeightPx)) {
            float minClearNative = sideStartX + sideButtonSpanPx + hGapPx + radius;
            if (candCx > sideStartX - radius && candCx < minClearNative) {
                candCx = minClearNative;
            }
        }
        if (candCx <= maxCx
                && candCx - radius >= bgRight - 1f
                && !overlapsAny(candCx, resetCy, btnSizePx, radius, placed, placedCount,
                        hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx,
                        hasNativeSecondBtn, secondStartX, secondStartY)) {
            return new SlotLayout(true, candCx, resetCy, radius, false);
        }
        return null;
    }

    private static SlotLayout tryOuterLeftColumn(
            SlotLayout prev,
            int placedCount,
            SlotLayout[] placed,
            int bgLeft,
            boolean hasNativeSideBtn,
            float sideStartX,
            float sideStartY,
            float sideButtonSpanPx,
            float nativeSideHeightPx,
            boolean hasNativeSecondBtn,
            float secondStartX,
            float secondStartY,
            float btnSizePx,
            float radius,
            float hGapPx,
            float edgePadPx,
            float stepX,
            float resetCy,
            float minCx) {
        float candCx;
        if (prev != null && prev.cx <= bgLeft + 1f) {
            candCx = prev.cx - stepX;
        } else {
            float minLeft = minOuterLeftCx(placed, placedCount, bgLeft);
            if (Float.isNaN(minLeft)) {
                candCx = bgLeft - hGapPx - radius;
                if (candCx < minCx && bgLeft >= edgePadPx + btnSizePx) {
                    candCx = minCx;
                }
            } else {
                candCx = minLeft - stepX;
            }
        }
        if (candCx >= minCx
                && candCx + radius <= bgLeft + 1f
                && !overlapsAny(candCx, resetCy, btnSizePx, radius, placed, placedCount,
                        hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx,
                        hasNativeSecondBtn, secondStartX, secondStartY)) {
            return new SlotLayout(true, candCx, resetCy, radius, false);
        }
        return null;
    }

    private static SlotLayout findInsideBubbleSlot(
            SlotLayout prev,
            int placedCount,
            SlotLayout[] placed,
            int bgLeft,
            int bgRight,
            float anchorTop,
            boolean isOutgoing,
            boolean hasNativeSideBtn,
            float sideStartX,
            float sideStartY,
            float sideButtonSpanPx,
            float nativeSideHeightPx,
            boolean hasNativeSecondBtn,
            float secondStartX,
            float secondStartY,
            float btnSizePx,
            float radius,
            float hGapPx,
            float vGapPx,
            float edgePadPx,
            float stepX,
            float minCx,
            float maxCx,
            float minCy,
            float maxCy,
            boolean rtl) {
        float baseCy = prev.insideBubble
                ? prev.cy
                : clamp(Math.max(edgePadPx, anchorTop + edgePadPx * 2f) + radius, minCy, maxCy);
        float startCx;
        float dir;
        if (!isOutgoing) {
            startCx = rtl ? (bgLeft + hGapPx + radius) : (bgRight - hGapPx - radius);
            dir = rtl ? 1f : -1f;
        } else {
            startCx = rtl ? (bgRight - hGapPx - radius) : (bgLeft + hGapPx + radius);
            dir = rtl ? -1f : 1f;
        }
        float initialCx = prev.insideBubble ? (prev.cx + dir * stepX) : startCx;
        float stepY = btnSizePx + vGapPx;

        for (int row = 0; row < 4; row++) {
            float cy = clamp(baseCy + row * stepY, minCy, maxCy);
            float rowStartCx = (row == 0) ? initialCx : startCx;
            for (int col = 0; col < 6; col++) {
                float candCx = clamp(rowStartCx + dir * col * stepX, minCx, maxCx);
                if (!overlapsAny(candCx, cy, btnSizePx, radius, placed, placedCount,
                        hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx,
                        hasNativeSecondBtn, secondStartX, secondStartY)) {
                    return new SlotLayout(true, candCx, cy, radius, true);
                }
            }
        }
        return null;
    }

    private static float maxOuterRightCx(SlotLayout[] placed, int count, int bgRight) {
        float max = Float.NaN;
        for (int i = 0; i < count; i++) {
            SlotLayout s = placed[i];
            if (s != null && s.visible && !s.insideBubble && s.cx >= bgRight - 1f) {
                if (Float.isNaN(max) || s.cx > max) {
                    max = s.cx;
                }
            }
        }
        return max;
    }

    private static float minOuterLeftCx(SlotLayout[] placed, int count, int bgLeft) {
        float min = Float.NaN;
        for (int i = 0; i < count; i++) {
            SlotLayout s = placed[i];
            if (s != null && s.visible && !s.insideBubble && s.cx <= bgLeft + 1f) {
                if (Float.isNaN(min) || s.cx < min) {
                    min = s.cx;
                }
            }
        }
        return min;
    }

    private static boolean overlapsAny(
            float cx,
            float cy,
            float btnSizePx,
            float radius,
            SlotLayout[] placed,
            int count,
            boolean hasNativeSideBtn,
            float sideStartX,
            float sideStartY,
            float sideButtonSpanPx,
            float nativeSideHeightPx,
            boolean hasNativeSecondBtn,
            float secondStartX,
            float secondStartY) {
        float minDistSq = (btnSizePx - 1f) * (btnSizePx - 1f);
        for (int i = 0; i < count; i++) {
            SlotLayout s = placed[i];
            if (s == null || !s.visible) continue;
            float dx = cx - s.cx;
            float dy = cy - s.cy;
            if (dx * dx + dy * dy < minDistSq) {
                return true;
            }
        }
        if (overlapsRect(cx, cy, radius, hasNativeSideBtn, sideStartX, sideStartY, sideButtonSpanPx, nativeSideHeightPx)) {
            return true;
        }
        return overlapsRect(cx, cy, radius, hasNativeSecondBtn, secondStartX, secondStartY, btnSizePx, btnSizePx);
    }

    private static boolean overlapsRect(
            float cx,
            float cy,
            float radius,
            boolean active,
            float left,
            float top,
            float width,
            float height) {
        if (!active) return false;
        float dx = 0f;
        if (cx < left) {
            dx = left - cx;
        } else if (cx > left + width) {
            dx = cx - (left + width);
        }
        float dy = 0f;
        if (cy < top) {
            dy = top - cy;
        } else if (cy > top + height) {
            dy = cy - (top + height);
        }
        float clearR = Math.max(0f, radius - 1f);
        return dx * dx + dy * dy < clearR * clearR;
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
