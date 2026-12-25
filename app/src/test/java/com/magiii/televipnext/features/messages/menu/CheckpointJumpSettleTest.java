package com.magiii.televipnext.features.messages.menu;

import org.junit.Test;
import static org.junit.Assert.*;

public class CheckpointJumpSettleTest {
    @Test public void nativeMotionAndDelayedRepositionResetStability() {
        CheckpointJumpSettle s = new CheckpointJumpSettle();
        assertEquals(0, s.observe(100, 500, 0, 1000, true, true, true));
        assertEquals(0, s.observe(160, 500, 0, 1000, true, true, false));
        assertTrue(s.observe(220, 500, 0, 1000, true, true, false) < CheckpointJumpSettle.VERIFY_MS);
        assertEquals(0, s.observe(230, 700, 0, 1000, true, false, false));
        assertEquals(CheckpointJumpSettle.ADJUST_MS, s.observe(230 + CheckpointJumpSettle.ADJUST_MS, 700, 0, 1000, true, false, false));
        s.reset();
        assertEquals(0, s.observe(300, 500, 0, 1000, true, true, false));
        assertEquals(CheckpointJumpSettle.VERIFY_MS, s.observe(300 + CheckpointJumpSettle.VERIFY_MS, 500, 0, 1000, true, true, false));
    }
    @Test public void albumRowAndViewportChangesInvalidateSample() {
        CheckpointJumpSettle s = new CheckpointJumpSettle();
        s.observe(0, 800, 0, 1000, false, false, false);
        assertEquals(0, s.observe(300, 800, 0, 1000, true, false, false));
        assertEquals(0, s.observe(600, 800, 100, 1000, true, false, false));
        assertEquals(0, s.observe(900, Float.NaN, 100, 1000, false, false, false));
        assertEquals(0, s.observe(1200, 550, 100, 1000, true, true, false));
    }
}
