package com.magiii.televipnext.design.atmosphere;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LunarCalendarTest {

    @Test
    public void convertsMajorVietnameseLunarDatesAccurately() {
        // Tết Nguyên Đán (Lunar 1/1 in Vietnam UTC+7)
        assertLunar(2024, 2, 10, 2024, 1, 1, false);
        assertLunar(2025, 1, 29, 2025, 1, 1, false);
        assertLunar(2026, 2, 17, 2026, 1, 1, false);
        assertLunar(2027, 2, 6, 2027, 1, 1, false);
        assertLunar(2028, 1, 26, 2028, 1, 1, false);
        assertLunar(2029, 2, 13, 2029, 1, 1, false);
        assertLunar(2030, 2, 2, 2030, 1, 1, false);

        // Tết Trung Thu (Lunar 8/15)
        assertLunar(2024, 9, 17, 2024, 8, 15, false);
        assertLunar(2025, 10, 6, 2025, 8, 15, false);
        assertLunar(2026, 9, 25, 2026, 8, 15, false);
        assertLunar(2027, 9, 15, 2027, 8, 15, false);
    }

    @Test
    public void detectsTetAndMidAutumnWindowsCorrectly() {
        // 2026 Tết is Feb 17 (Lunar 1/1): Ông Công Ông Táo (Lunar 12/23) = Feb 10, Lunar 1/10 = Feb 26
        assertFalse(LunarCalendar.isTetSeason(2026, 2, 9));
        assertTrue(LunarCalendar.isTetSeason(2026, 2, 10));
        assertTrue(LunarCalendar.isTetSeason(2026, 2, 17));
        assertTrue(LunarCalendar.isTetSeason(2026, 2, 26));
        assertFalse(LunarCalendar.isTetSeason(2026, 2, 27));

        // 2026 Trung Thu (Lunar 8/15) = Sep 25; window Lunar 8/1 (Sep 11) -> Lunar 8/16 (Sep 26)
        assertFalse(LunarCalendar.isMidAutumnSeason(2026, 9, 10));
        assertTrue(LunarCalendar.isMidAutumnSeason(2026, 9, 11));
        assertTrue(LunarCalendar.isMidAutumnSeason(2026, 9, 25));
        assertTrue(LunarCalendar.isMidAutumnSeason(2026, 9, 26));
        assertFalse(LunarCalendar.isMidAutumnSeason(2026, 9, 27));
    }

    private static void assertLunar(
            int gY, int gM, int gD, int expY, int expM, int expD, boolean expLeap) {
        LunarCalendar.LunarDate ld = LunarCalendar.fromGregorian(gY, gM, gD);
        assertEquals("year for " + gY + "-" + gM + "-" + gD, expY, ld.year);
        assertEquals("month for " + gY + "-" + gM + "-" + gD, expM, ld.month);
        assertEquals("day for " + gY + "-" + gM + "-" + gD, expD, ld.day);
        assertEquals("leap for " + gY + "-" + gM + "-" + gD, expLeap, ld.leapMonth);
    }
}
