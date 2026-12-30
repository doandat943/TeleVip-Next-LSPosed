package com.magiii.televipnext.features.ui.profile;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class IdDateEstimatorTest {

    private static final long NOV_2026_SEC = 1793491200L; // 2026-11-01 UTC

    @Test
    public void handlesBelowMinExactAndAboveMaxBoundaries() {
        long minId = IdDateEstimator.getMinId();
        long maxId = IdDateEstimator.getMaxId();
        long minTs = IdDateEstimator.getMinTimestampMs();
        long maxTs = IdDateEstimator.getMaxTimestampMs();

        assertEquals(1_000_000L, minId);
        assertTrue("Expected max ID to cover late 2026 (> 9B)", maxId >= 9_000_000_000L);
        assertTrue("Expected dense anchor table (>= 150 anchors)", IdDateEstimator.getAnchorCount() >= 150);

        IdDateEstimator.AgeResult neg = IdDateEstimator.getDate(-10L);
        assertEquals(IdDateEstimator.STATUS_BEFORE_MIN, neg.status);
        assertEquals(minTs, neg.timestampMs);

        IdDateEstimator.AgeResult zero = IdDateEstimator.getDate(0L);
        assertEquals(IdDateEstimator.STATUS_BEFORE_MIN, zero.status);
        assertEquals(minTs, zero.timestampMs);

        IdDateEstimator.AgeResult justBelowMin = IdDateEstimator.getDate(minId - 1L);
        assertEquals(IdDateEstimator.STATUS_BEFORE_MIN, justBelowMin.status);
        assertEquals(minTs, justBelowMin.timestampMs);

        IdDateEstimator.AgeResult exactMin = IdDateEstimator.getDate(minId);
        assertEquals(IdDateEstimator.STATUS_ESTIMATED, exactMin.status);
        assertEquals(minTs, exactMin.timestampMs);

        IdDateEstimator.AgeResult exactMax = IdDateEstimator.getDate(maxId);
        assertEquals(IdDateEstimator.STATUS_ESTIMATED, exactMax.status);
        assertEquals(maxTs, exactMax.timestampMs);

        IdDateEstimator.AgeResult aboveMax = IdDateEstimator.getDate(maxId + 500_000_000L);
        assertEquals(IdDateEstimator.STATUS_AFTER_MAX, aboveMax.status);
        assertEquals(maxTs, aboveMax.timestampMs);
    }

    @Test
    public void interpolatesLinearlyAndMonotonicallyAcrossSegments() {
        long[] ids = IdDateEstimator.getAnchorIdsForTest();
        long[] ts = IdDateEstimator.getAnchorTimestampsMsForTest();

        int segIdx = ids.length / 2;
        long lowId = ids[segIdx];
        long lowTs = ts[segIdx];
        long highId = ids[segIdx + 1];
        long highTs = ts[segIdx + 1];
        long midId = lowId + (highId - lowId) / 2L;

        IdDateEstimator.AgeResult mid = IdDateEstimator.getDate(midId);
        assertEquals(IdDateEstimator.STATUS_ESTIMATED, mid.status);
        double ratio = (double) (midId - lowId) / (double) (highId - lowId);
        long expectedMid = (long) Math.floor(ratio * (highTs - lowTs) + lowTs);
        assertEquals(expectedMid, mid.timestampMs);

        IdDateEstimator.AgeResult q1 = IdDateEstimator.getDate(lowId + (highId - lowId) / 4L);
        IdDateEstimator.AgeResult q3 = IdDateEstimator.getDate(lowId + ((highId - lowId) * 3L) / 4L);
        assertTrue(lowTs <= q1.timestampMs);
        assertTrue(q1.timestampMs <= mid.timestampMs);
        assertTrue(mid.timestampMs <= q3.timestampMs);
        assertTrue(q3.timestampMs <= highTs);
    }

    @Test
    public void anchorTableIsStrictlyMonotonicInIdsAndTimestamps() {
        long[] ids = IdDateEstimator.getAnchorIdsForTest();
        long[] ts = IdDateEstimator.getAnchorTimestampsMsForTest();
        assertEquals(ids.length, ts.length);

        long prevId = Long.MIN_VALUE;
        long prevTs = Long.MIN_VALUE;
        for (int i = 0; i < ids.length; i++) {
            assertTrue("Non-monotonic ID at " + i + ": " + ids[i] + " <= " + prevId, ids[i] > prevId);
            assertTrue("Non-monotonic timestamp at " + i + ": " + ts[i] + " <= " + prevTs, ts[i] > prevTs);
            prevId = ids[i];
            prevTs = ts[i];
        }

        long prevEst = 0L;
        for (long id = 500_000L; id <= 9_500_000_000L; id += 50_000_000L) {
            IdDateEstimator.AgeResult res = IdDateEstimator.getDate(id);
            assertTrue("Estimate went backwards at id=" + id, res.timestampMs >= prevEst);
            prevEst = res.timestampMs;
        }
    }

    @Test
    public void resolveCreationDate_prioritizesExactRegistrationMonthOverEstimateAndPhotos() {
        long earlierPhotoSec = 1640995200L; // 2022-01-01
        IdDateEstimator.CreationDateResult res = IdDateEstimator.resolveCreationDate(
                7_500_000_000L, "04.2023", earlierPhotoSec, NOV_2026_SEC);

        assertEquals(IdDateEstimator.Precision.EXACT, res.precision);
        assertEquals("04.2023", res.registrationMonth);
        assertEquals(ProfilePeerInfoHelper.parseRegistrationMonthEpochSec("04.2023") * 1000L, res.timestampMs);
    }

    @Test
    public void resolveCreationDate_clampsNonExactEstimateWithEarlierProfilePhoto() {
        long userId = 8_200_000_000L;
        IdDateEstimator.AgeResult raw = IdDateEstimator.getDate(userId);

        long earlierPhotoSec = (raw.timestampMs / 1000L) - 90L * 86_400L;
        IdDateEstimator.CreationDateResult clamped = IdDateEstimator.resolveCreationDate(
                userId, null, earlierPhotoSec, NOV_2026_SEC);
        assertEquals(IdDateEstimator.Precision.BEFORE, clamped.precision);
        assertEquals(earlierPhotoSec * 1000L, clamped.timestampMs);
        assertNull(clamped.registrationMonth);

        long laterPhotoSec = (raw.timestampMs / 1000L) + 60L * 86_400L;
        IdDateEstimator.CreationDateResult kept = IdDateEstimator.resolveCreationDate(
                userId, null, laterPhotoSec, NOV_2026_SEC);
        assertEquals(IdDateEstimator.Precision.APPROXIMATE, kept.precision);
        assertEquals(raw.timestampMs, kept.timestampMs);
    }

    @Test
    public void resolveCreationDate_handlesOutOfRangeIdsAndIgnoresInvalidPhotos() {
        long belowMinId = 500_000L;
        IdDateEstimator.CreationDateResult beforeMin = IdDateEstimator.resolveCreationDate(
                belowMinId, null, 0L, NOV_2026_SEC);
        assertEquals(IdDateEstimator.Precision.BEFORE, beforeMin.precision);
        assertEquals(IdDateEstimator.getMinTimestampMs(), beforeMin.timestampMs);

        // Pre-Telegram-launch photo timestamp is ignored
        IdDateEstimator.CreationDateResult bogusOldPhoto = IdDateEstimator.resolveCreationDate(
                belowMinId, null, 1_000_000_000L, NOV_2026_SEC);
        assertEquals(IdDateEstimator.Precision.BEFORE, bogusOldPhoto.precision);
        assertEquals(IdDateEstimator.getMinTimestampMs(), bogusOldPhoto.timestampMs);

        // Valid August 2013 photo tightens the upper bound below minTs (Sep 2013)
        long aug2013Sec = 1376956800L; // 2013-08-20 UTC
        IdDateEstimator.CreationDateResult tightenedEarly = IdDateEstimator.resolveCreationDate(
                belowMinId, null, aug2013Sec, NOV_2026_SEC);
        assertEquals(IdDateEstimator.Precision.BEFORE, tightenedEarly.precision);
        assertEquals(aug2013Sec * 1000L, tightenedEarly.timestampMs);

        long aboveMaxId = IdDateEstimator.getMaxId() + 100_000_000L;
        IdDateEstimator.CreationDateResult afterMax = IdDateEstimator.resolveCreationDate(
                aboveMaxId, null, NOV_2026_SEC, NOV_2026_SEC);
        assertEquals(IdDateEstimator.Precision.AFTER, afterMax.precision);
        assertEquals(IdDateEstimator.getMaxTimestampMs(), afterMax.timestampMs);

        // Above max ID with an earlier photo is bounded as BEFORE that photo
        long jun2026Sec = 1781481600L; // 2026-06-15 UTC
        IdDateEstimator.CreationDateResult clampedAfterMax = IdDateEstimator.resolveCreationDate(
                aboveMaxId, null, jun2026Sec, NOV_2026_SEC);
        assertEquals(IdDateEstimator.Precision.BEFORE, clampedAfterMax.precision);
        assertEquals(jun2026Sec * 1000L, clampedAfterMax.timestampMs);
    }
}
