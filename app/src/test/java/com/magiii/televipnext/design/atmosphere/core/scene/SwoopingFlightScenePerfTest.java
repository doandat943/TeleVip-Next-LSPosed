package com.magiii.televipnext.design.atmosphere.core.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SwoopingFlightScenePerfTest {

    @Test
    public void quantizeFlapBucketIsBoundedAndMonotonicAndJvmLifecycleSafe() {
        assertEquals(0, SwoopingFlightScene.quantizeFlapBucket(-2f));
        assertEquals(0, SwoopingFlightScene.quantizeFlapBucket(-1f));
        assertEquals(0, SwoopingFlightScene.quantizeFlapBucket(Float.NaN));
        assertEquals(SwoopingFlightScene.FLAP_BUCKETS - 1, SwoopingFlightScene.quantizeFlapBucket(1f));
        assertEquals(SwoopingFlightScene.FLAP_BUCKETS - 1, SwoopingFlightScene.quantizeFlapBucket(5f));

        int prev = -1;
        for (int i = 0; i <= 20; i++) {
            float f = -1f + (2f * i) / 20f;
            int b = SwoopingFlightScene.quantizeFlapBucket(f);
            assertTrue(b >= 0 && b < SwoopingFlightScene.FLAP_BUCKETS);
            assertTrue(b >= prev);
            prev = b;
        }

        SwoopingFlightScene scene = new SwoopingFlightScene(null, null);
        scene.init(1080, 1920, 3f, 1f, false, 42L);
        float x0 = scene.getFirstFlierX();
        scene.step(0.016f, 0.5f, 1080, 1920, 3f);
        assertTrue(scene.getFirstFlierX() != x0);
        scene.release();
    }
}
