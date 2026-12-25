package com.magiii.televipnext.xposed.pipelines;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import com.magiii.televipnext.xposed.pipelines.BubbleSideButton.Action;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton.ButtonState;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton.SlotLayout;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class BubbleSideButtonLayoutTest {

    private static final float BTN = 80f;      // 32dp * 2.5
    private static final float H_GAP = 15f;    // 6dp * 2.5
    private static final float V_GAP = 15f;    // 6dp * 2.5
    private static final float EDGE = 10f;     // 4dp * 2.5
    private static final float MIN_W = 90f;    // 36dp * 2.5
    private static final float MIN_H = 50f;    // 20dp * 2.5
    private static final float RADIUS = BTN / 2f;

    @Test
    public void singleSlot_placesIncomingOutgoingWideFullWidthAndRejectsInvalidBounds() {
        // 1. Incoming right gutter
        SlotLayout inLayout = BubbleSideButton.computeButtonPosition(
                1080, 220, 120, 20, 600, 200,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(inLayout.visible);
        assertFalse(inLayout.insideBubble);
        assertEquals(600f + H_GAP + RADIUS, inLayout.cx, 0.01f);
        assertEquals(200f - EDGE - RADIUS, inLayout.cy, 0.01f);

        // 2. Outgoing left gutter
        SlotLayout outLayout = BubbleSideButton.computeButtonPosition(
                1080, 220, 480, 20, 1020, 200,
                true, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(outLayout.visible);
        assertFalse(outLayout.insideBubble);
        assertEquals(480f - H_GAP - RADIUS, outLayout.cx, 0.01f);
        assertEquals(200f - EDGE - RADIUS, outLayout.cy, 0.01f);

        // 3. Wide quoted incoming bubble (90px = 36dp outer gutter): adapts diameter to keep strict clearance
        SlotLayout wideIn = BubbleSideButton.computeButtonPosition(
                1080, 260, 120, 20, 990, 240,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(wideIn.visible);
        assertFalse(wideIn.insideBubble);
        float minGap = Math.min(H_GAP, BTN * BubbleSideButton.TIGHT_GAP_RATIO);
        float minEdge = Math.max(1f, EDGE * BubbleSideButton.TIGHT_EDGE_RATIO);
        assertTrue("Wide bubble button must clear bgRight by minGap", wideIn.cx - wideIn.radius >= 990f + minGap - 0.01f);
        assertTrue("Wide bubble button must stay inside cell by minEdge", wideIn.cx + wideIn.radius <= 1080f - minEdge + 0.01f);
        assertTrue(wideIn.cy > 20f && wideIn.cy < 240f);

        // 4. Full-width bubble falls back inside top-end corner, clamped within cell
        SlotLayout fullWidth = BubbleSideButton.computeButtonPosition(
                1080, 220, 10, 20, 1060, 200,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(fullWidth.visible);
        assertTrue(fullWidth.insideBubble);
        assertTrue(fullWidth.cx >= RADIUS + EDGE && fullWidth.cx <= 1080f - RADIUS - EDGE);
        assertTrue(fullWidth.cy >= RADIUS + EDGE && fullWidth.cy <= 220f - RADIUS - EDGE);

        // 5. Hidden native side button ignores stale sideStartX/Y coordinates
        SlotLayout staleNativeIgnored = BubbleSideButton.computeButtonPosition(
                1080, 320, 120, 20, 600, 300,
                false, false, 700f, 50f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertEquals(600f + H_GAP + RADIUS, staleNativeIgnored.cx, 0.01f);
        assertEquals(300f - EDGE - RADIUS, staleNativeIgnored.cy, 0.01f);

        // 6. Invalid / zero / tiny sticker-like bounds rejected
        assertFalse(BubbleSideButton.computeButtonPosition(
                0, 200, 10, 20, 500, 180,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false).visible);
        assertFalse(BubbleSideButton.computeButtonPosition(
                1080, 200, 100, 20, 160, 180,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false).visible);
        assertFalse(BubbleSideButton.computeButtonPosition(
                1080, 200, 100, 20, 500, 60,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false).visible);
    }

    @Test
    public void singleSlot_avoidsNativeSideButtonVerticallyAndHorizontally() {
        // Tall bubble: stacks directly above native side button in exact column
        SlotLayout tallSide = BubbleSideButton.computeButtonPosition(
                1080, 320, 120, 20, 600, 300,
                false, true, 620f, 210f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(tallSide.visible);
        assertFalse(tallSide.insideBubble);
        assertEquals(620f + RADIUS, tallSide.cx, 0.01f);
        assertEquals(210f - V_GAP - RADIUS, tallSide.cy, 0.01f);

        // Short bubble near top: shifts horizontally past native side button span
        SlotLayout shortSide = BubbleSideButton.computeButtonPosition(
                1080, 140, 120, 20, 600, 120,
                false, true, 620f, 35f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(shortSide.visible);
        assertFalse(shortSide.insideBubble);
        assertEquals(620f + (BTN * BubbleSideButton.NATIVE_SIDE_SPAN_RATIO) + H_GAP + RADIUS, shortSide.cx, 0.01f);
        assertEquals(35f + RADIUS, shortSide.cy, 0.01f);
    }

    @Test
    public void multiSlot_stacksVerticallyOnTallIncomingAndOutgoingBubbles() {
        // Tall incoming bubble: Slot 0 near bottom-right, Slot 1 directly above Slot 0
        SlotLayout[] inSlots = BubbleSideButton.computeStackedLayouts(
                2, 1080, 360, 120, 20, 600, 340,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertEquals(2, inSlots.length);
        assertValidAndNonOverlapping(inSlots, 1080, 360, false, -1f, -1f);
        assertFalse(inSlots[0].insideBubble);
        assertFalse(inSlots[1].insideBubble);
        assertEquals(inSlots[0].cx, inSlots[1].cx, 0.01f);
        assertEquals(inSlots[0].cy - BTN - V_GAP, inSlots[1].cy, 0.01f);
        assertTrue(inSlots[0].cy > inSlots[1].cy);

        // Tall outgoing bubble: Slot 0 near bottom-left, Slot 1 directly above Slot 0
        SlotLayout[] outSlots = BubbleSideButton.computeStackedLayouts(
                2, 1080, 360, 480, 20, 1020, 340,
                true, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertEquals(2, outSlots.length);
        assertValidAndNonOverlapping(outSlots, 1080, 360, false, -1f, -1f);
        assertFalse(outSlots[0].insideBubble);
        assertFalse(outSlots[1].insideBubble);
        assertEquals(480f - H_GAP - RADIUS, outSlots[0].cx, 0.01f);
        assertEquals(outSlots[0].cx, outSlots[1].cx, 0.01f);
        assertEquals(outSlots[0].cy - BTN - V_GAP, outSlots[1].cy, 0.01f);
    }

    @Test
    public void multiSlot_shiftsHorizontallyOnShortBubblesWithoutOverlapping() {
        // Short incoming bubble: not enough vertical height -> Slot 1 steps into outer right column
        SlotLayout[] shortIn = BubbleSideButton.computeStackedLayouts(
                2, 1080, 130, 120, 20, 600, 110,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertValidAndNonOverlapping(shortIn, 1080, 130, false, -1f, -1f);
        assertFalse(shortIn[0].insideBubble);
        assertFalse(shortIn[1].insideBubble);
        assertEquals(shortIn[0].cx + BTN + H_GAP, shortIn[1].cx, 0.01f);
        assertEquals(shortIn[0].cy, shortIn[1].cy, 0.01f);

        // Short outgoing bubble: steps leftward into outer left column
        SlotLayout[] shortOut = BubbleSideButton.computeStackedLayouts(
                2, 1080, 130, 480, 20, 1020, 110,
                true, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertValidAndNonOverlapping(shortOut, 1080, 130, false, -1f, -1f);
        assertFalse(shortOut[0].insideBubble);
        assertFalse(shortOut[1].insideBubble);
        assertEquals(shortOut[0].cx - BTN - H_GAP, shortOut[1].cx, 0.01f);
        assertEquals(shortOut[0].cy, shortOut[1].cy, 0.01f);

        // Short wide incoming bubble near right edge -> wraps cleanly to clear left outer gutter
        SlotLayout[] wrapLeft = BubbleSideButton.computeStackedLayouts(
                2, 1080, 130, 200, 20, 920, 110,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertValidAndNonOverlapping(wrapLeft, 1080, 130, false, -1f, -1f);
        assertFalse(wrapLeft[0].insideBubble);
        assertFalse(wrapLeft[1].insideBubble);
        assertTrue(wrapLeft[1].cx + RADIUS <= 200f);

        // Short full-width bubble -> both slots inside top-end side-by-side without overlap
        SlotLayout[] shortFull = BubbleSideButton.computeStackedLayouts(
                2, 1080, 130, 10, 20, 1060, 110,
                false, false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertValidAndNonOverlapping(shortFull, 1080, 130, false, -1f, -1f);
        assertTrue(shortFull[0].insideBubble);
        assertTrue(shortFull[1].insideBubble);
    }

    @Test
    public void multiSlot_stacksCleanlyAboveNativeSideButtonAndShiftsWhenShort() {
        // Tall cell with native side button + 2 TeleVip buttons -> all 3 stacked cleanly in one column
        SlotLayout[] tallNative = BubbleSideButton.computeStackedLayouts(
                2, 1080, 440, 120, 20, 600, 420,
                false, true, 620f, 320f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertValidAndNonOverlapping(tallNative, 1080, 440, true, 620f, 320f);
        assertEquals(620f + RADIUS, tallNative[0].cx, 0.01f);
        assertEquals(620f + RADIUS, tallNative[1].cx, 0.01f);
        assertEquals(320f - V_GAP - RADIUS, tallNative[0].cy, 0.01f);
        assertEquals(tallNative[0].cy - BTN - V_GAP, tallNative[1].cy, 0.01f);

        // Short cell with native side button + 2 TeleVip buttons -> shifted outward, zero overlap
        SlotLayout[] shortNative = BubbleSideButton.computeStackedLayouts(
                2, 1080, 140, 120, 20, 600, 120,
                false, true, 620f, 35f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertValidAndNonOverlapping(shortNative, 1080, 140, true, 620f, 35f);
        assertFalse(shortNative[0].insideBubble);
        assertFalse(shortNative[1].insideBubble);
    }

    @Test
    public void registryHelpers_deduplicateByIdSortByPriorityAndCacheButtonStates() {
        Action rehide = dummyAction("filter_rehide", BubbleSideButton.PRIORITY_FILTER_REHIDE);
        Action translate = dummyAction("quick_translate", BubbleSideButton.PRIORITY_TRANSLATE);
        Action translateUpdated = dummyAction("quick_translate", BubbleSideButton.PRIORITY_TRANSLATE);
        Action alphaTie = dummyAction("alpha_btn", BubbleSideButton.PRIORITY_TRANSLATE);

        List<Action> list = BubbleSideButton.upsertSortedActions(Collections.emptyList(), rehide);
        list = BubbleSideButton.upsertSortedActions(list, translate);
        list = BubbleSideButton.upsertSortedActions(list, alphaTie);
        // Re-registering same ID replaces prior entry without duplicating
        list = BubbleSideButton.upsertSortedActions(list, translateUpdated);
        // Null or blank IDs are ignored safely
        list = BubbleSideButton.upsertSortedActions(list, null);
        list = BubbleSideButton.upsertSortedActions(list, dummyAction("   ", 1));

        assertEquals(3, list.size());
        assertEquals("alpha_btn", list.get(0).getId());
        assertSame(translateUpdated, list.get(1));
        assertSame(rehide, list.get(2));

        assertSame(ButtonState.IDLE, ButtonState.of(false, false));
        assertSame(ButtonState.ACTIVE, ButtonState.of(true, false));
        assertSame(ButtonState.LOADING, ButtonState.of(false, true));
        assertSame(ButtonState.ACTIVE_LOADING, ButtonState.of(true, true));
    }

    @Test
    public void groupAnchorRule_restrictsAlbumsToSingleBottomOuterCell() {
        // Standalone messages always allowed
        assertTrue(BubbleSideButton.isGroupSideButtonAnchor(false, false, 0, false, false));
        assertTrue(BubbleSideButton.isGroupSideButtonAnchor(false, false, 0, false, true));

        int leftOnly = BubbleSideButton.POSITION_FLAG_LEFT | BubbleSideButton.POSITION_FLAG_TOP | BubbleSideButton.POSITION_FLAG_BOTTOM;
        int rightOnly = BubbleSideButton.POSITION_FLAG_RIGHT | BubbleSideButton.POSITION_FLAG_TOP | BubbleSideButton.POSITION_FLAG_BOTTOM;
        int topRight = BubbleSideButton.POSITION_FLAG_RIGHT | BubbleSideButton.POSITION_FLAG_TOP;
        int bottomLeft = BubbleSideButton.POSITION_FLAG_LEFT | BubbleSideButton.POSITION_FLAG_BOTTOM;
        int bottomRight = BubbleSideButton.POSITION_FLAG_RIGHT | BubbleSideButton.POSITION_FLAG_BOTTOM;

        // Incoming 2-photo side-by-side album: ONLY right cell anchors side buttons
        assertFalse(BubbleSideButton.isGroupSideButtonAnchor(true, false, leftOnly, false, false));
        assertTrue(BubbleSideButton.isGroupSideButtonAnchor(true, false, rightOnly, true, false));

        // Outgoing 2-photo side-by-side album: ONLY left cell anchors side buttons
        assertTrue(BubbleSideButton.isGroupSideButtonAnchor(true, false, leftOnly, false, true));
        assertFalse(BubbleSideButton.isGroupSideButtonAnchor(true, false, rightOnly, true, true));

        // 2x2 incoming grid: top-right & bottom-left rejected, ONLY bottom-right accepted
        assertFalse(BubbleSideButton.isGroupSideButtonAnchor(true, false, topRight, false, false));
        assertFalse(BubbleSideButton.isGroupSideButtonAnchor(true, false, bottomLeft, false, false));
        assertTrue(BubbleSideButton.isGroupSideButtonAnchor(true, false, bottomRight, true, false));

        // Document groups follow position.last regardless of flags
        assertFalse(BubbleSideButton.isGroupSideButtonAnchor(true, true, bottomRight, false, false));
        assertTrue(BubbleSideButton.isGroupSideButtonAnchor(true, true, topRight, true, false));

        // Missing flags fallback uses position.last
        assertFalse(BubbleSideButton.isGroupSideButtonAnchor(true, false, 0, false, false));
        assertTrue(BubbleSideButton.isGroupSideButtonAnchor(true, false, 0, true, false));
    }

    @Test
    public void nativeObstacles_avoidsSponsoredDualButtonAndSummarizeButton() {
        // 1. Sponsored dual button (64dp = 160px tall at top-right of bubble): places slot cleanly BELOW
        float sponsoredH = BTN * 2f;
        SlotLayout[] sponsoredSlots = BubbleSideButton.computeStackedLayouts(
                1, 1080, 440, 120, 20, 600, 420,
                false, true, 620f, 15f, sponsoredH,
                false, -1f, -1f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(sponsoredSlots[0].visible);
        assertFalse(sponsoredSlots[0].insideBubble);
        assertEquals(620f + RADIUS, sponsoredSlots[0].cx, 0.01f);
        assertEquals(15f + sponsoredH + V_GAP + RADIUS, sponsoredSlots[0].cy, 0.01f);

        // 2. Native Forward + native Summarize stacked right above it -> slot jumps cleanly above Summarize
        float fwdY = 360f;
        float sumY = 260f; // 42dp above forward
        SlotLayout[] sumSlots = BubbleSideButton.computeStackedLayouts(
                1, 1080, 480, 120, 20, 600, 460,
                false, true, 620f, fwdY, BTN,
                true, 620f, sumY,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertTrue(sumSlots[0].visible);
        assertFalse(sumSlots[0].insideBubble);
        assertEquals(620f + RADIUS, sumSlots[0].cx, 0.01f);
        assertEquals(sumY - V_GAP - RADIUS, sumSlots[0].cy, 0.01f);

        // 3. Tall message: Forward at bottom, sticky Summarize at top, 2 TeleVip slots -> zero overlap
        SlotLayout[] tallSticky = BubbleSideButton.computeStackedLayouts(
                2, 1080, 600, 120, 20, 600, 580,
                false, true, 620f, 480f, BTN,
                true, 620f, 40f,
                BTN, H_GAP, V_GAP, EDGE, MIN_W, MIN_H, false);
        assertValidAndNonOverlapping(tallSticky, 1080, 600, true, 620f, 480f);
        for (SlotLayout s : tallSticky) {
            double distSum = Math.hypot(s.cx - (620f + RADIUS), s.cy - (40f + RADIUS));
            assertTrue("Slot must not overlap sticky summarize button: " + distSum, distSum >= BTN - 1f);
        }
    }

    @Test
    public void wideGutterSweep_neverOverlapsBubbleEdgeForIncomingOutgoingAndStacked() {
        float density = 2.5f;
        float btn = 32f * density;
        float hGap = 8f * density;
        float vGap = 6f * density;
        float edge = 4f * density;
        float minGap = Math.min(hGap, btn * BubbleSideButton.TIGHT_GAP_RATIO);
        float minEdge = Math.max(1f, edge * BubbleSideButton.TIGHT_EDGE_RATIO);
        float[] guttersDp = {20f, 29f, 30f, 34.4f, 36.5f, 38f, 40f, 44f};

        for (float gutterDp : guttersDp) {
            int gutterPx = Math.round(gutterDp * density);
            int cellW = 1080;
            int cellH = 360;

            SlotLayout[] inSlots = BubbleSideButton.computeStackedLayouts(
                    2, cellW, cellH, 120, 20, cellW - gutterPx, 340,
                    false, false, -1f, -1f,
                    btn, hGap, vGap, edge, MIN_W, MIN_H, false);
            for (int i = 0; i < inSlots.length; i++) {
                SlotLayout s = inSlots[i];
                assertTrue("in slot visible gutter=" + gutterDp, s.visible);
                if (gutterDp < 30f) {
                    assertTrue("gutter=" + gutterDp + " should fall back insideBubble", s.insideBubble);
                } else {
                    assertFalse("gutter=" + gutterDp + " should stay outside", s.insideBubble);
                    assertTrue("in overlap gutter=" + gutterDp + " slot=" + i,
                            s.cx - s.radius >= (cellW - gutterPx) + minGap - 0.5f);
                    assertTrue("in edge clip gutter=" + gutterDp + " slot=" + i,
                            s.cx + s.radius <= cellW - minEdge + 0.5f);
                }
            }
            if (!inSlots[0].insideBubble && !inSlots[1].insideBubble) {
                assertEquals(inSlots[0].cx, inSlots[1].cx, 0.01f);
                assertEquals(inSlots[0].radius, inSlots[1].radius, 0.01f);
            }

            SlotLayout[] outSlots = BubbleSideButton.computeStackedLayouts(
                    2, cellW, cellH, gutterPx, 20, 960, 340,
                    true, false, -1f, -1f,
                    btn, hGap, vGap, edge, MIN_W, MIN_H, false);
            for (int i = 0; i < outSlots.length; i++) {
                SlotLayout s = outSlots[i];
                assertTrue("out slot visible gutter=" + gutterDp, s.visible);
                if (gutterDp < 30f) {
                    assertTrue("out gutter=" + gutterDp + " should fall back insideBubble", s.insideBubble);
                } else {
                    assertFalse("out gutter=" + gutterDp + " should stay outside", s.insideBubble);
                    assertTrue("out overlap gutter=" + gutterDp + " slot=" + i,
                            s.cx + s.radius <= gutterPx - minGap + 0.5f);
                    assertTrue("out edge clip gutter=" + gutterDp + " slot=" + i,
                            s.cx - s.radius >= minEdge - 0.5f);
                }
            }
            if (!outSlots[0].insideBubble && !outSlots[1].insideBubble) {
                assertEquals(outSlots[0].cx, outSlots[1].cx, 0.01f);
                assertEquals(outSlots[0].radius, outSlots[1].radius, 0.01f);
            }
        }
    }

    private static Action dummyAction(String id, int priority) {
        return new Action() {
            @Override public String getId() { return id; }
            @Override public int getPriority() { return priority; }
            @Override public ButtonState evaluate(View cell, Object rawMsgObj) { return ButtonState.IDLE; }
            @Override public void drawIcon(Context ctx, Canvas canvas, float cx, float cy, float iconSizePx, ButtonState state) {}
            @Override public void onTap(View cell, Object rawMsgObj) {}
        };
    }

    private static void assertValidAndNonOverlapping(
            SlotLayout[] layouts, int cellW, int cellH,
            boolean hasNative, float sideX, float sideY) {
        for (int i = 0; i < layouts.length; i++) {
            SlotLayout s = layouts[i];
            assertTrue("Slot " + i + " should be visible", s.visible);
            assertTrue("Slot " + i + " cx out of bounds: " + s.cx,
                    s.cx >= RADIUS + EDGE - 0.01f && s.cx <= cellW - RADIUS - EDGE + 0.01f);
            assertTrue("Slot " + i + " cy out of bounds: " + s.cy,
                    s.cy >= RADIUS + EDGE - 0.01f && s.cy <= cellH - RADIUS - EDGE + 0.01f);

            for (int j = i + 1; j < layouts.length; j++) {
                SlotLayout other = layouts[j];
                double dist = Math.hypot(s.cx - other.cx, s.cy - other.cy);
                assertTrue("Slots " + i + " and " + j + " overlap: dist=" + dist,
                        dist >= BTN - 1f);
            }
            if (hasNative) {
                float nativeSpan = BTN * BubbleSideButton.NATIVE_SIDE_SPAN_RATIO;
                float dx = Math.max(0f, Math.max(sideX - s.cx, s.cx - (sideX + nativeSpan)));
                float dy = Math.max(0f, Math.max(sideY - s.cy, s.cy - (sideY + BTN)));
                double nativeDist = Math.hypot(dx, dy);
                assertTrue("Slot " + i + " overlaps native side button: dist=" + nativeDist,
                        nativeDist >= RADIUS - 1f);
            }
        }
    }
}
