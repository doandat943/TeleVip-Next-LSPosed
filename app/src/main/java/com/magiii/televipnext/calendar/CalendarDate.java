package com.magiii.televipnext.calendar;

import com.magiii.televipnext.design.atmosphere.LunarCalendar;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;

import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.Calendar;
import java.util.Locale;

import ir.huri.jcal.JalaliCalendar;

public class CalendarDate {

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
        String[] hijriMonths = { Translator.get(Keys.HijriMonthMuharram), Translator.get(Keys.HijriMonthSafar), Translator.get(Keys.HijriMonthRabiAlAwal), Translator.get(Keys.HijriMonthRabiAlThani), Translator.get(Keys.HijriMonthJumadaAlAwal), Translator.get(Keys.HijriMonthJumadaAlThani), Translator.get(Keys.HijriMonthRajab), Translator.get(Keys.HijriMonthShaban), Translator.get(Keys.HijriMonthRamadan), Translator.get(Keys.HijriMonthShawwal), Translator.get(Keys.HijriMonthDhulQidah), Translator.get(Keys.HijriMonthDhulHijjah) };
        monthName = hijriMonths[month - 1];
    }

    public CalendarDate(JalaliCalendar jalaliCalendar) {
        year = jalaliCalendar.getYear();
        month = jalaliCalendar.getMonth();
        day = jalaliCalendar.getDay();
        leapMonth = false;
        String[] persianMonths = { Translator.get(Keys.PersianMonthFarvardin), Translator.get(Keys.PersianMonthOrdibehesht), Translator.get(Keys.PersianMonthKhordad), Translator.get(Keys.PersianMonthTir), Translator.get(Keys.PersianMonthMordad), Translator.get(Keys.PersianMonthShahrivar), Translator.get(Keys.PersianMonthMehr), Translator.get(Keys.PersianMonthAban), Translator.get(Keys.PersianMonthAzar), Translator.get(Keys.PersianMonthDey), Translator.get(Keys.PersianMonthBahman), Translator.get(Keys.PersianMonthEsfand)};
        monthName = persianMonths[month - 1];
    }

    public CalendarDate(LunarCalendar.LunarDate lunarDate) {
        year = lunarDate.year;
        month = lunarDate.month;
        day = lunarDate.day;
        leapMonth = lunarDate.leapMonth;
        String fmt = Translator.getOrDefault(Keys.LunarMonthFormat, "Lunar M%d");
        String base;
        try {
            base = String.format(Locale.getDefault(), fmt, month);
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
        String[] gregorianMonths = {
                Translator.get(Keys.GregorianMonthJanuary),
                Translator.get(Keys.GregorianMonthFebruary),
                Translator.get(Keys.GregorianMonthMarch),
                Translator.get(Keys.GregorianMonthApril),
                Translator.get(Keys.GregorianMonthMay),
                Translator.get(Keys.GregorianMonthJune),
                Translator.get(Keys.GregorianMonthJuly),
                Translator.get(Keys.GregorianMonthAugust),
                Translator.get(Keys.GregorianMonthSeptember),
                Translator.get(Keys.GregorianMonthOctober),
                Translator.get(Keys.GregorianMonthNovember),
                Translator.get(Keys.GregorianMonthDecember)
        };

        monthName = gregorianMonths[month - 1];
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
