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

    @Test
    public void computePeekMaxHeightUsesOneUnifiedDetentWhileRespectingStatusBarAndCompactDialogs() {
        // Tall phone (2400px, density 2.625 -> ~914dp), status bar 96px:
        // All standard sheets open at the single unified 80% detent (1920px), leaving 480px to expand
        assertEquals(1920, UiBottomSheet.computePeekMaxHeight(2400, 96, 0.90f, 660, 2.625f));
        assertEquals(1920, UiBottomSheet.computePeekMaxHeight(2400, 96, 0.82f, 580, 2.625f));
        assertEquals(1920, UiBottomSheet.computePeekMaxHeight(2400, 96, 0.92f, 780, 2.625f));

        // Explicitly compact modal (< 520dp) still honors maxHeightDp
        int compactDialog = UiBottomSheet.computePeekMaxHeight(2400, 96, 0.90f, 420, 2.625f);
        assertEquals(Math.round(420f * 2.625f), compactDialog);

        // Large tablet (> 1050dp tall) still honors maxHeightDp cap
        int tabletCap = UiBottomSheet.computePeekMaxHeight(2600, 64, 0.90f, 680, 2.0f);
        assertEquals(Math.round(680f * 2.0f), tabletCap);
    }

    @Test
    public void cornerRadiusAndTopInsetMorphSmoothlyAcrossExpansionAndPullDown() {
        float baseRadius = 66f; // 22dp at 3x
        float morphDist = 144f; // 48dp at 3x

        // Peek -> full screen: radius goes 66 -> 33 -> 0, top inset goes 0 -> 48 -> 96
        assertEquals(66f, UiBottomSheet.computeCornerRadiusPx(baseRadius, 0f, 0f, morphDist), 0.01f);
        assertEquals(33f, UiBottomSheet.computeCornerRadiusPx(baseRadius, 0.5f, 0f, morphDist), 0.01f);
        assertEquals(0f, UiBottomSheet.computeCornerRadiusPx(baseRadius, 1f, 0f, morphDist), 0.01f);

        assertEquals(0, UiBottomSheet.computeTopInsetPaddingPx(96, 0f));
        assertEquals(48, UiBottomSheet.computeTopInsetPaddingPx(96, 0.5f));
        assertEquals(96, UiBottomSheet.computeTopInsetPaddingPx(96, 1f));

        // Pulling down from full screen rounds corners smoothly
        assertEquals(33f, UiBottomSheet.computeCornerRadiusPx(baseRadius, 1f, 72f, morphDist), 0.01f);
        assertEquals(66f, UiBottomSheet.computeCornerRadiusPx(baseRadius, 1f, 200f, morphDist), 0.01f);
    }

    @Test
    public void resolveReleaseActionSnapsBackToPeekFromExpandedAndDismissesFromPeek() {
        float density = 3.0f;
        float visibleH = 1920f;
        float span = 480f; // full (2400) - peek (1920) = 480px

        // From PEEK: upward drag past midpoint or upward flick -> SNAP_EXPANDED
        assertEquals(UiBottomSheet.ReleaseAction.SNAP_EXPANDED,
                UiBottomSheet.resolveReleaseAction(false, true, -260f, span, 0f, visibleH, density));
        assertEquals(UiBottomSheet.ReleaseAction.SNAP_EXPANDED,
                UiBottomSheet.resolveReleaseAction(false, true, -60f, span, -1800f, visibleH, density));

        // From PEEK: downward drag or downward flick -> DISMISS
        assertEquals(UiBottomSheet.ReleaseAction.DISMISS,
                UiBottomSheet.resolveReleaseAction(false, true, 430f, span, 0f, visibleH, density));
        assertEquals(UiBottomSheet.ReleaseAction.DISMISS,
                UiBottomSheet.resolveReleaseAction(false, true, 60f, span, 2200f, visibleH, density));

        // From EXPANDED: downward drag or fast downward flick snaps cleanly back to PEEK (not accidental dismiss)
        assertEquals(UiBottomSheet.ReleaseAction.SNAP_PEEK,
                UiBottomSheet.resolveReleaseAction(true, true, -180f, span, 200f, visibleH, density));
        assertEquals(UiBottomSheet.ReleaseAction.SNAP_PEEK,
                UiBottomSheet.resolveReleaseAction(true, true, -100f, span, 4500f, visibleH, density));
        assertEquals(UiBottomSheet.ReleaseAction.SNAP_PEEK,
                UiBottomSheet.resolveReleaseAction(true, true, 40f, span, 3500f, visibleH, density));
        // Only dragging intentionally past PEEK + full dismiss distance dismisses in one stroke
        assertEquals(UiBottomSheet.ReleaseAction.DISMISS,
                UiBottomSheet.resolveReleaseAction(true, true, 430f, span, 1200f, visibleH, density));

        // Compact non-expandable sheet only snaps PEEK or DISMISS
        assertEquals(UiBottomSheet.ReleaseAction.SNAP_PEEK,
                UiBottomSheet.resolveReleaseAction(false, false, -60f, 0f, -1000f, 900f, density));
        assertEquals(UiBottomSheet.ReleaseAction.DISMISS,
                UiBottomSheet.resolveReleaseAction(false, false, 300f, 0f, 0f, 900f, density));
    }

    @Test
    public void tabPagerVisibilityAndDirectPairHelpersTightlyBoundActivePages() {
        assertTrue(UiSheetTabPager.isTabVisibleDuringDrag(1, 1.0f));
        assertTrue(UiSheetTabPager.isTabVisibleDuringDrag(0, 0.995f));
        assertFalse(UiSheetTabPager.isTabVisibleDuringDrag(0, 1.0f));
        assertFalse(UiSheetTabPager.isTabVisibleDuringDrag(0, 1.005f));
        assertTrue(UiSheetTabPager.isTabVisibleDuringDrag(0, -0.15f));
        assertTrue(UiSheetTabPager.isTabVisibleDuringDrag(3, 3.15f));
        assertFalse(UiSheetTabPager.isTabVisibleDuringDrag(2, 3.15f));

        assertFalse(UiSheetTabPager.shouldUseDirectPairSlide(0f, 1));
        assertFalse(UiSheetTabPager.shouldUseDirectPairSlide(1.2f, 1));
        assertTrue(UiSheetTabPager.shouldUseDirectPairSlide(0f, 2));
        assertTrue(UiSheetTabPager.shouldUseDirectPairSlide(3f, 0));
    }
}
