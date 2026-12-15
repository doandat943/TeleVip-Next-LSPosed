package com.magiii.televipnext.core.calendar;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.Calendar;
import java.util.Locale;

import ir.huri.jcal.JalaliCalendar;

public class CalendarDate {

    private static final String[] HIJRI_MONTH_KEYS = {
            Keys.HijriMonthMuharram, Keys.HijriMonthSafar, Keys.HijriMonthRabiAlAwal,
            Keys.HijriMonthRabiAlThani, Keys.HijriMonthJumadaAlAwal, Keys.HijriMonthJumadaAlThani,
            Keys.HijriMonthRajab, Keys.HijriMonthShaban, Keys.HijriMonthRamadan,
            Keys.HijriMonthShawwal, Keys.HijriMonthDhulQidah, Keys.HijriMonthDhulHijjah
    };

    private static final String[] PERSIAN_MONTH_KEYS = {
            Keys.PersianMonthFarvardin, Keys.PersianMonthOrdibehesht, Keys.PersianMonthKhordad,
            Keys.PersianMonthTir, Keys.PersianMonthMordad, Keys.PersianMonthShahrivar,
            Keys.PersianMonthMehr, Keys.PersianMonthAban, Keys.PersianMonthAzar,
            Keys.PersianMonthDey, Keys.PersianMonthBahman, Keys.PersianMonthEsfand
    };

    private static final String[] GREGORIAN_MONTH_KEYS = {
            Keys.GregorianMonthJanuary, Keys.GregorianMonthFebruary, Keys.GregorianMonthMarch,
            Keys.GregorianMonthApril, Keys.GregorianMonthMay, Keys.GregorianMonthJune,
            Keys.GregorianMonthJuly, Keys.GregorianMonthAugust, Keys.GregorianMonthSeptember,
            Keys.GregorianMonthOctober, Keys.GregorianMonthNovember, Keys.GregorianMonthDecember
    };

    private final int year;
    private final int month;
    private final String monthName;
    private final int day;
    private final boolean leapMonth;

    public CalendarDate(HijrahDate hijrahDate) {
        day = hijrahDate.get(ChronoField.DAY_OF_MONTH);
        month = hijrahDate.get(ChronoField.MONTH_OF_YEAR);
        year = hijrahDate.get(ChronoField.YEAR);
        leapMonth = false;
        monthName = resolveMonthName(HIJRI_MONTH_KEYS, month);
    }

    public CalendarDate(JalaliCalendar jalaliCalendar) {
        year = jalaliCalendar.getYear();
        month = jalaliCalendar.getMonth();
        day = jalaliCalendar.getDay();
        leapMonth = false;
        monthName = resolveMonthName(PERSIAN_MONTH_KEYS, month);
    }

    public CalendarDate(LunarCalendar.LunarDate lunarDate) {
        year = lunarDate.year;
        month = lunarDate.month;
        day = lunarDate.day;
        leapMonth = lunarDate.leapMonth;
        String fmt = Translator.getOrDefault(Keys.LunarMonthFormat, "Lunar M%d");
        String base;
        try {
            base = String.format(Translator.getCurrentLocale(), fmt, month);
        } catch (Throwable ignored) {
            base = "Lunar M" + month;
        }
        if (leapMonth) {
            String suffix = Translator.getOrDefault(Keys.LunarLeapSuffix, " (Leap)");
            monthName = base + suffix;
        } else {
            monthName = base;
        }
    }

    public CalendarDate(Calendar calendar) {
        year = calendar.get(Calendar.YEAR);
        month = calendar.get(Calendar.MONTH) + 1;
        day = calendar.get(Calendar.DAY_OF_MONTH);
        leapMonth = false;
        monthName = resolveMonthName(GREGORIAN_MONTH_KEYS, month);
    }

    private static String resolveMonthName(String[] keys, int oneBasedMonth) {
        if (oneBasedMonth < 1 || oneBasedMonth > keys.length) {
            return "";
        }
        return Translator.get(keys[oneBasedMonth - 1]);
    }

    public int getDay() {
        return day;
    }

    public int getMonth() {
        return month;
    }

    public int getYear() {
        return year;
    }

    public String getMonthName() {
        return monthName;
    }

    public boolean isLeapMonth() {
        return leapMonth;
    }
}
