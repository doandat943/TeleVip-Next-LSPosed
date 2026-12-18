package com.magiii.televipnext.design.uikit;

import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.DurationUnit;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.Kind;

import org.junit.Test;

import java.util.Calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UiTimeRangeSelectionTest {

    @Test
    public void relativeSelectionResolvesCutoffsAndMinDateAccurately() {
        int now = 1_750_000_000;
        UiTimeRangeSelection all = UiTimeRangeSelection.all();
        assertTrue(all.isAll());
        assertEquals(0, all.resolveCutoffBeforeSec(now));
        assertEquals(0, all.resolveMinDateSec(now));
        assertEquals(0, all.resolveMaxDateSec());

        UiTimeRangeSelection h12 = UiTimeRangeSelection.relative(12, DurationUnit.HOURS);
        assertFalse(h12.isAll());
        assertEquals(now - 12 * 3_600, h12.resolveCutoffBeforeSec(now));
        assertEquals(now - 12 * 3_600, h12.resolveMinDateSec(now));
        assertEquals(0, h12.resolveMaxDateSec());

        UiTimeRangeSelection d3 = UiTimeRangeSelection.relative(3, DurationUnit.DAYS);
        assertEquals(now - 3 * 86_400, d3.resolveCutoffBeforeSec(now));
        assertEquals(3, d3.approxDurationDays(now));

        UiTimeRangeSelection w2 = UiTimeRangeSelection.relative(2, DurationUnit.WEEKS);
        assertEquals(now - 14 * 86_400, w2.resolveCutoffBeforeSec(now));
        assertEquals(14, w2.approxDurationDays(now));

        UiTimeRangeSelection m2 = UiTimeRangeSelection.relative(2, DurationUnit.MONTHS);
        assertEquals(now - 60 * 86_400, m2.resolveCutoffBeforeSec(now));
        assertEquals(60, m2.approxDurationDays(now));
    }

    @Test
    public void exactRangeSwapsInvertedEndpointsAndResolvesBounds() {
        UiTimeRangeSelection r = UiTimeRangeSelection.exactRange(1_750_000_000, 1_740_000_000);
        assertEquals(Kind.EXACT_RANGE, r.kind);
        assertEquals(1_740_000_000, r.fromSec);
        assertEquals(1_750_000_000, r.toSec);
        assertEquals(1_740_000_000, r.resolveMinDateSec(1_760_000_000));
        assertEquals(1_750_000_000, r.resolveMaxDateSec());
    }

    @Test
    public void calendarMathHandlesLeapYearsAndDayClamping() {
        assertTrue(UiTimeRangeSelection.isLeapYear(2024));
        assertFalse(UiTimeRangeSelection.isLeapYear(2026));
        assertFalse(UiTimeRangeSelection.isLeapYear(1900));
        assertTrue(UiTimeRangeSelection.isLeapYear(2000));

        assertEquals(29, UiTimeRangeSelection.daysInMonth(2024, 2));
        assertEquals(28, UiTimeRangeSelection.daysInMonth(2026, 2));
        assertEquals(30, UiTimeRangeSelection.daysInMonth(2026, 4));
        assertEquals(31, UiTimeRangeSelection.daysInMonth(2026, 12));

        assertEquals(28, UiTimeRangeSelection.clampDay(2026, 2, 31));
        assertEquals(29, UiTimeRangeSelection.clampDay(2024, 2, 31));

        int epoch = UiTimeRangeSelection.toEpochSeconds(2026, 2, 31, 14, 35);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(epoch * 1000L);
        assertEquals(2026, cal.get(Calendar.YEAR));
        assertEquals(Calendar.FEBRUARY, cal.get(Calendar.MONTH));
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH));
        assertEquals(14, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals(35, cal.get(Calendar.MINUTE));
    }

    @Test
    public void clampTimestampAndUnitBoundsEnforceLimits() {
        assertEquals(UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC,
                UiTimeRangeSelection.clampTimestamp(100, UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC, 1_800_000_000));
        assertEquals(1_800_000_000,
                UiTimeRangeSelection.clampTimestamp(1_900_000_000, UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC, 1_800_000_000));
        assertEquals(1, DurationUnit.HOURS.clampAmount(-5));
        assertEquals(168, DurationUnit.HOURS.clampAmount(999));
    }
}
