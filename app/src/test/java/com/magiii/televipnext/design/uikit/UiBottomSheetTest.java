package com.magiii.televipnext.design.uikit;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UiBottomSheetTest {

    @Test
    public void computeScrimAlphaFollowsSheetTranslation() {
        assertEquals(122, UiBottomSheet.computeScrimAlpha(122, 0f, 1000f));
        assertEquals(122, UiBottomSheet.computeScrimAlpha(122, -40f, 1000f));
        assertEquals(61, UiBottomSheet.computeScrimAlpha(122, 500f, 1000f));
        assertEquals(0, UiBottomSheet.computeScrimAlpha(122, 1000f, 1000f));
        assertEquals(0, UiBottomSheet.computeScrimAlpha(122, 1200f, 1000f));
        assertEquals(0, UiBottomSheet.computeScrimAlpha(122, 100f, 0f));
        assertEquals(0, UiBottomSheet.computeScrimAlpha(0, 0f, 1000f));
    }

    @Test
    public void shouldDismissOnReleaseRespectsDistanceAndVelocityThresholds() {
        float density = 3.0f; // 12dp = 36px, 140dp = 420px, 650dp/s = 1950px/s

        // Tall sheet (1600px): 28% = 448px -> capped at 140dp (420px)
        assertTrue(UiBottomSheet.shouldDismissOnRelease(420f, 0f, 1600f, density));
        assertFalse(UiBottomSheet.shouldDismissOnRelease(419f, 0f, 1600f, density));

        // Short sheet (600px): 28% = 168px (< 420px)
        assertTrue(UiBottomSheet.shouldDismissOnRelease(168f, 0f, 600f, density));
        assertFalse(UiBottomSheet.shouldDismissOnRelease(167f, 0f, 600f, density));

        // Fast downward fling requires >= 12dp downward travel first
        assertTrue(UiBottomSheet.shouldDismissOnRelease(36f, 1950f, 1600f, density));
        assertFalse(UiBottomSheet.shouldDismissOnRelease(35f, 2500f, 1600f, density));

        // Upward or slow small drag should snap back
        assertFalse(UiBottomSheet.shouldDismissOnRelease(120f, -2500f, 1600f, density));
        assertFalse(UiBottomSheet.shouldDismissOnRelease(0f, 3000f, 1600f, density));
    }

    @Test
    public void computeDismissDurationClampsCleanly() {
        // Very fast fling on small remaining distance clamps to 120ms
        assertEquals(120L, UiBottomSheet.computeDismissDurationMs(200f, 4000f));
        // Slower fling on large remaining distance clamps to 220ms
        assertEquals(220L, UiBottomSheet.computeDismissDurationMs(900f, 1500f));
        // Mid-range stays proportional
        assertEquals(160L, UiBottomSheet.computeDismissDurationMs(320f, 2000f));
        // Non-positive remaining distance or non-positive velocity returns deterministic defaults
        assertEquals(120L, UiBottomSheet.computeDismissDurationMs(0f, 1000f));
        assertEquals(180L, UiBottomSheet.computeDismissDurationMs(300f, 0f));
    }

    @Test
    public void rubberBandResistsProgressivelyAndNeverExceedsDimension() {
        assertEquals(0f, UiBottomSheet.applyRubberBand(0f, 100f), 0.001f);
        assertEquals(0f, UiBottomSheet.applyRubberBand(-50f, 0f), 0.001f);

        float small = UiBottomSheet.applyRubberBand(-20f, 100f);
        float medium = UiBottomSheet.applyRubberBand(-100f, 100f);
        float huge = UiBottomSheet.applyRubberBand(-10000f, 100f);

        assertTrue(small < 0f && small > -20f);
        assertTrue(medium < small && medium > -100f);
        assertTrue(huge < medium && huge > -100f);
        assertEquals(-small, UiBottomSheet.applyRubberBand(20f, 100f), 0.001f);
    }

    @Test
    public void evaluateSpringStartsAtInitialDisplacementAndSettlesToZero() {
        // Critically damped (zeta = 1.0): monotonic settle with zero overshoot from rest
        assertEquals(200f, UiBottomSheet.evaluateSpring(200f, 0f, 0f, 19.6f, 1.0f), 0.001f);
        float mid = UiBottomSheet.evaluateSpring(200f, 0f, 0.10f, 19.6f, 1.0f);
        assertTrue(mid > 0f && mid < 200f);
        float end = UiBottomSheet.evaluateSpring(200f, 0f, 0.42f, 19.6f, 1.0f);
        assertTrue(Math.abs(end) < 2.5f);

        // Under-damped with upward velocity hands off velocity cleanly and settles near zero
        assertEquals(-40f, UiBottomSheet.evaluateSpring(-40f, 300f, 0f, 19.6f, 0.88f), 0.001f);
        float settled = UiBottomSheet.evaluateSpring(-40f, 300f, 0.42f, 19.6f, 0.88f);
        assertTrue(Math.abs(settled) < 2.5f);
    }

    @Test
    public void scrollEdgeAlphaRampsSmoothlyAndClamps() {
        assertEquals(0f, UiBottomSheet.computeScrollEdgeAlpha(0, 42), 0.001f);
        assertEquals(0f, UiBottomSheet.computeScrollEdgeAlpha(-10, 42), 0.001f);
        assertEquals(0.5f, UiBottomSheet.computeScrollEdgeAlpha(21, 42), 0.001f);
        assertEquals(1f, UiBottomSheet.computeScrollEdgeAlpha(42, 42), 0.001f);
        assertEquals(1f, UiBottomSheet.computeScrollEdgeAlpha(500, 42), 0.001f);
    }

    @Test
    public void resolveTargetTabHonorsDistanceAndVelocityThresholds() {
        // Small drag without velocity snaps back
        assertEquals(1, UiBottomSheet.resolveTargetTab(1, 3, 1.25f, 0.2f));
        assertEquals(1, UiBottomSheet.resolveTargetTab(1, 3, 0.75f, -0.2f));
        // Past 35% threshold advances/retreats
        assertEquals(2, UiBottomSheet.resolveTargetTab(1, 3, 1.36f, 0f));
        assertEquals(0, UiBottomSheet.resolveTargetTab(1, 3, 0.64f, 0f));
        // Fast flick advances/retreats even on short drag
        assertEquals(2, UiBottomSheet.resolveTargetTab(1, 3, 1.08f, 1.5f));
        assertEquals(0, UiBottomSheet.resolveTargetTab(1, 3, 0.92f, -1.5f));
        // Clamps cleanly at edges
        assertEquals(0, UiBottomSheet.resolveTargetTab(0, 3, -0.2f, -2.0f));
        assertEquals(2, UiBottomSheet.resolveTargetTab(2, 3, 2.2f, 2.0f));
        // Degenerate single-tab sheet always resolves to 0
        assertEquals(0, UiBottomSheet.resolveTargetTab(0, 1, 0.9f, 3.0f));
    }

    @Test
    public void computeScrimAlphaMatchesUpdatedMaterialScrimAfterRetheme() {
        int cleanMax = Math.round(0.45f * 255f);
        int glassMax = Math.round(0.38f * 255f);
        int neonMax = Math.round(0.56f * 255f);

        assertEquals(cleanMax, UiBottomSheet.computeScrimAlpha(cleanMax, 0f, 1000f));
        assertEquals(glassMax, UiBottomSheet.computeScrimAlpha(glassMax, 0f, 1000f));
        assertEquals(neonMax, UiBottomSheet.computeScrimAlpha(neonMax, 0f, 1000f));
        assertTrue(UiBottomSheet.computeScrimAlpha(neonMax, 250f, 1000f)
                > UiBottomSheet.computeScrimAlpha(glassMax, 250f, 1000f));
    }
}
