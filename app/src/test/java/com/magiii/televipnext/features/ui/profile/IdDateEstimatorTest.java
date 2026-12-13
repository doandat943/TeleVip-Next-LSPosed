package com.magiii.televipnext.features.ui.profile;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class IdDateEstimatorTest {

    private static final long MIN_TS = 1383264000000L;
    private static final long MAX_TS = 1758758400000L;

    @Test
    public void handlesBelowMinAndExactBoundaries() {
        IdDateEstimator.AgeResult neg = IdDateEstimator.getDate(-10L);
        assertEquals(-1, neg.status);
        assertEquals(MIN_TS, neg.timestampMs);

        IdDateEstimator.AgeResult zero = IdDateEstimator.getDate(0L);
        assertEquals(-1, zero.status);
        assertEquals(MIN_TS, zero.timestampMs);

        IdDateEstimator.AgeResult justBelowMin = IdDateEstimator.getDate(2768408L);
        assertEquals(-1, justBelowMin.status);
        assertEquals(MIN_TS, justBelowMin.timestampMs);

        IdDateEstimator.AgeResult exactMin = IdDateEstimator.getDate(2768409L);
        assertEquals(0, exactMin.status);
        assertEquals(MIN_TS, exactMin.timestampMs);

        IdDateEstimator.AgeResult exactMax = IdDateEstimator.getDate(8235679900L);
        assertEquals(0, exactMax.status);
        assertEquals(MAX_TS, exactMax.timestampMs);

        IdDateEstimator.AgeResult aboveMax = IdDateEstimator.getDate(9_000_000_000L);
        assertEquals(1, aboveMax.status);
        assertEquals(MAX_TS, aboveMax.timestampMs);
    }

    @Test
    public void interpolatesLinearlyAndMonotonicallyAcrossSegments() {
        long lowId = 5795034000L;
        long lowTs = 1662076800000L;
        long highId = 6227468000L;
        long highTs = 1679270400000L;
        long midId = lowId + (highId - lowId) / 2L;

        IdDateEstimator.AgeResult mid = IdDateEstimator.getDate(midId);
        assertEquals(0, mid.status);
        long expectedMid = (long) Math.floor(0.5d * (highTs - lowTs) + lowTs);
        assertEquals(expectedMid, mid.timestampMs);

        IdDateEstimator.AgeResult q1 = IdDateEstimator.getDate(lowId + (highId - lowId) / 4L);
        IdDateEstimator.AgeResult q3 = IdDateEstimator.getDate(lowId + ((highId - lowId) * 3L) / 4L);
        assertTrue(lowTs < q1.timestampMs);
        assertTrue(q1.timestampMs < mid.timestampMs);
        assertTrue(mid.timestampMs < q3.timestampMs);
        assertTrue(q3.timestampMs < highTs);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void anchorTableIsStrictlyMonotonicInIdsAndTimestamps() throws Exception {
        Field agesF = IdDateEstimator.class.getDeclaredField("AGES");
        agesF.setAccessible(true);
        Map<Long, Long> ages = (Map<Long, Long>) agesF.get(null);
        long prevId = Long.MIN_VALUE;
        long prevTs = Long.MIN_VALUE;
        for (Map.Entry<Long, Long> entry : ages.entrySet()) {
            assertTrue("Non-monotonic ID " + entry.getKey() + " <= " + prevId, entry.getKey() > prevId);
            assertTrue("Non-monotonic timestamp " + entry.getValue() + " <= " + prevTs, entry.getValue() > prevTs);
            prevId = entry.getKey();
            prevTs = entry.getValue();
        }

        long prevEst = 0L;
        for (long id = 100_000_000L; id <= 160_000_000L; id += 2_000_000L) {
            IdDateEstimator.AgeResult res = IdDateEstimator.getDate(id);
            assertTrue("Estimate went backwards at id=" + id, res.timestampMs >= prevEst);
            prevEst = res.timestampMs;
        }
    }
}
