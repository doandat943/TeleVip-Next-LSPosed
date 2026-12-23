package com.magiii.televipnext.design.material;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NeoBrutalGeometryTest {

    @Test
    public void standardCardOffsetsShadowDownRightInsideBounds() {
        float[] out = new float[8];
        MaterialRenderer.computeNeoBrutalRects(0, 0, 1000, 400, 4f, 7, out);

        assertEquals(2f, out[0], 0.001f);
        assertEquals(2f, out[1], 0.001f);
        assertEquals(991f, out[2], 0.001f);
        assertEquals(391f, out[3], 0.001f);

        assertEquals(7f, out[4], 0.001f);
        assertEquals(7f, out[5], 0.001f);
        assertEquals(1000f, out[6], 0.001f);
        assertEquals(400f, out[7], 0.001f);
    }

    @Test
    public void pillWithoutShadowFillsFullBoundsMinusHalfStroke() {
        float[] out = new float[8];
        MaterialRenderer.computeNeoBrutalRects(10, 20, 210, 120, 3f, 0, out);

        assertEquals(11.5f, out[0], 0.001f);
        assertEquals(21.5f, out[1], 0.001f);
        assertEquals(208.5f, out[2], 0.001f);
        assertEquals(118.5f, out[3], 0.001f);

        assertEquals(10f, out[4], 0.001f);
        assertEquals(20f, out[5], 0.001f);
        assertEquals(210f, out[6], 0.001f);
        assertEquals(120f, out[7], 0.001f);
    }

    @Test
    public void tinyCardClampsShadowSoBodyNeverInverts() {
        float[] out = new float[8];
        MaterialRenderer.computeNeoBrutalRects(0, 0, 20, 12, 2f, 7, out);

        assertEquals(3f, out[4], 0.001f);
        assertEquals(3f, out[5], 0.001f);
        assertEquals(20f, out[6], 0.001f);
        assertEquals(12f, out[7], 0.001f);

        assertEquals(1f, out[0], 0.001f);
        assertEquals(1f, out[1], 0.001f);
        assertEquals(16f, out[2], 0.001f);
        assertEquals(8f, out[3], 0.001f);
        assertTrue(out[2] > out[0]);
        assertTrue(out[3] > out[1]);
    }
}
