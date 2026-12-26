package com.magiii.televipnext.features.messages.menu;

import org.junit.Test;
import static org.junit.Assert.*;

public class CheckpointJumpGeometryTest {
    @Test public void centersBelowAndAboveViewportCenter() {
        assertEquals(300, CheckpointJumpGeometry.scrollDelta(800, 0, 1000));
        assertEquals(-300, CheckpointJumpGeometry.scrollDelta(200, 0, 1000));
        assertEquals(0, CheckpointJumpGeometry.scrollDelta(500, 0, 1000));
    }
    @Test public void centersInActualVisibleArea() {
        assertEquals(100, CheckpointJumpGeometry.scrollDelta(600, 100, 900));
        assertEquals(0, CheckpointJumpGeometry.scrollDelta(Float.NaN, 100, 900));
        assertEquals(0, CheckpointJumpGeometry.scrollDelta(600, 900, 100));
    }
}
