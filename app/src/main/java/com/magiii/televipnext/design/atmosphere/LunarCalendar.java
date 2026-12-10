package com.magiii.televipnext.design.atmosphere;

/**
 * Pure-Java astronomical Vietnamese Lunar Calendar (Âm Lịch Việt Nam, UTC+7) converter
 * based on Jean Meeus solar longitude &amp; new-moon equations (Ho Ngoc Duc algorithm).
 * <p>
 * Zero external dependencies and deterministic across host JVM and Android ART. Used by
 * {@link AtmosphereEngine} to schedule lunar holidays accurately (Tết Nguyên Đán, Trung Thu).
 */
public final class LunarCalendar {

    public static final double VIETNAM_TZ_HOURS = 7.0;

    public static final class LunarDate {
        public final int year;
        public final int month;
        public final int day;
        public final boolean leapMonth;

        public LunarDate(int year, int month, int day, boolean leapMonth) {
            this.year = year;
            this.month = month;
            this.day = day;
            this.leapMonth = leapMonth;
        }

        @Override
        public String toString() {
            return year + "-" + month + "-" + day + (leapMonth ? " (leap)" : "");
        }
    }

    private LunarCalendar() {}

    /** Converts a Gregorian date ({@code year}, 1-based {@code month}, 1-based {@code day}) to Vietnamese Lunar Date (UTC+7). */
    public static LunarDate fromGregorian(int year, int month, int day) {
        return fromGregorian(year, month, day, VIETNAM_TZ_HOURS);
    }

    /** Converts a Gregorian date to Lunar Date at the given timezone offset in hours. */
    public static LunarDate fromGregorian(int year, int month, int day, double tzHours) {
        int dayNumber = jdFromDate(day, month, year);
        int k = (int) Math.floor((dayNumber - 2415021.076998695) / 29.530588853);
        int monthStart = getNewMoonDay(k + 1, tzHours);
        if (monthStart > dayNumber) {
            monthStart = getNewMoonDay(k, tzHours);
        }
        int a11 = getLunarMonth11(year, tzHours);
        int b11 = a11;
        int lunarYear;
        if (a11 >= monthStart) {
            lunarYear = year;
            a11 = getLunarMonth11(year - 1, tzHours);
        } else {
            lunarYear = year + 1;
            b11 = getLunarMonth11(year + 1, tzHours);
        }
        int lunarDay = dayNumber - monthStart + 1;
        int diff = (int) Math.floor((monthStart - a11) / 29.0);
        boolean lunarLeap = false;
        int lunarMonth = diff + 11;
        if (b11 - a11 > 365) {
            int leapMonthDiff = getLeapMonthOffset(a11, tzHours);
            if (diff >= leapMonthDiff) {
                lunarMonth = diff + 10;
                if (diff == leapMonthDiff) {
                    lunarLeap = true;
                }
            }
        }
        if (lunarMonth > 12) {
            lunarMonth -= 12;
        }
        if (lunarMonth >= 11 && diff < 4) {
            lunarYear -= 1;
        }
        return new LunarDate(lunarYear, lunarMonth, lunarDay, lunarLeap);
    }

    /** Returns {@code true} during Tết Nguyên Đán window: Lunar Dec 23 through Lunar Jan 10. */
    public static boolean isTetSeason(int year, int month, int day) {
        LunarDate ld = fromGregorian(year, month, day);
        if (ld.leapMonth) return false;
        return (ld.month == 12 && ld.day >= 23) || (ld.month == 1 && ld.day <= 10);
    }

    /** Returns {@code true} during Mid-Autumn (Trung Thu) window: Lunar Aug 1 through Lunar Aug 16. */
    public static boolean isMidAutumnSeason(int year, int month, int day) {
        LunarDate ld = fromGregorian(year, month, day);
        return !ld.leapMonth && ld.month == 8 && ld.day >= 1 && ld.day <= 16;
    }

    private static int jdFromDate(int dd, int mm, int yy) {
        int a = (14 - mm) / 12;
        int y = yy + 4800 - a;
        int m = mm + 12 * a - 3;
        return dd + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045;
    }

    private static double newMoon(int k) {
        double T = k / 1236.85;
        double T2 = T * T;
        double T3 = T2 * T;
        double dr = Math.PI / 180.0;
        double jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * T2 - 0.000000155 * T3;
        jd1 += 0.00033 * Math.sin((166.56 + 132.87 * T - 0.009173 * T2) * dr);
        double M = 359.2242 + 29.10535608 * k - 0.0000333 * T2 - 0.00000347 * T3;
        double Mpr = 306.0253 + 385.81691806 * k + 0.0107306 * T2 + 0.00001236 * T3;
        double F = 21.2964 + 390.67050646 * k - 0.0016528 * T2 - 0.00000239 * T3;
        double c1 = (0.1734 - 0.000393 * T) * Math.sin(M * dr) + 0.0021 * Math.sin(2 * dr * M);
        c1 -= 0.4068 * Math.sin(Mpr * dr) + 0.0161 * Math.sin(dr * 2 * Mpr);
        c1 -= 0.0004 * Math.sin(dr * 3 * Mpr);
        c1 += 0.0104 * Math.sin(dr * 2 * F) - 0.0051 * Math.sin(dr * (M + Mpr));
        c1 -= 0.0074 * Math.sin(dr * (M - Mpr)) + 0.0004 * Math.sin(dr * (2 * F + M));
        c1 -= 0.0004 * Math.sin(dr * (2 * F - M)) - 0.0006 * Math.sin(dr * (2 * F + Mpr));
        c1 += 0.0010 * Math.sin(dr * (2 * F - Mpr)) + 0.0005 * Math.sin(dr * (2 * Mpr + M));
        double deltaT;
        if (T < -11.0) {
            deltaT = 0.001 + 0.000839 * T + 0.0002261 * T2 - 0.00000845 * T3 - 0.000000081 * T * T3;
        } else {
            deltaT = -0.000278 + 0.000265 * T + 0.000262 * T2;
        }
        return jd1 + c1 - deltaT;
    }

    private static int getNewMoonDay(int k, double tzHours) {
        return (int) Math.floor(newMoon(k) + 0.5 + tzHours / 24.0);
    }

    private static int getSunLongitudeSector(int jdn, double tzHours) {
        double T = (jdn - 0.5 - tzHours / 24.0 - 2451545.0) / 36525.0;
        double T2 = T * T;
        double dr = Math.PI / 180.0;
        double M = 357.52910 + 35999.05030 * T - 0.0001559 * T2 - 0.00000048 * T * T2;
        double L0 = 280.46645 + 36000.76983 * T + 0.0003032 * T2;
        double DL = (1.914600 - 0.004817 * T - 0.000014 * T2) * Math.sin(dr * M);
        DL += (0.019993 - 0.000101 * T) * Math.sin(dr * 2 * M) + 0.000290 * Math.sin(dr * 3 * M);
        double L = (L0 + DL) * dr;
        L -= Math.PI * 2.0 * Math.floor(L / (Math.PI * 2.0));
        return (int) Math.floor(L / Math.PI * 6.0);
    }

    private static int getLunarMonth11(int yy, double tzHours) {
        int off = jdFromDate(31, 12, yy) - 2415021;
        int k = (int) Math.floor(off / 29.530588853);
        int nm = getNewMoonDay(k, tzHours);
        if (getSunLongitudeSector(nm, tzHours) >= 9) {
            nm = getNewMoonDay(k - 1, tzHours);
        }
        return nm;
    }

    private static int getLeapMonthOffset(int a11, double tzHours) {
        int k = (int) Math.floor((a11 - 2415021.076998695) / 29.530588853 + 0.5);
        int last;
        int i = 1;
        int arc = getSunLongitudeSector(getNewMoonDay(k + i, tzHours), tzHours);
        do {
            last = arc;
            i++;
            arc = getSunLongitudeSector(getNewMoonDay(k + i, tzHours), tzHours);
        } while (arc != last && i < 14);
        return i - 1;
    }
}
