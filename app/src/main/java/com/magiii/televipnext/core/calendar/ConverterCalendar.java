package com.magiii.televipnext.core.calendar;

import android.content.Context;
import android.text.format.DateFormat;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.chrono.HijrahDate;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

import ir.huri.jcal.JalaliCalendar;

public class ConverterCalendar {

    public static final int CALENDAR_GREGORIAN = 0;
    public static final int CALENDAR_HIJRI = 1;
    public static final int CALENDAR_PERSIAN = 2;
    public static final int CALENDAR_LUNISOLAR = 3;

    private static ZoneId activeZoneId() {
        TimeZone tz = MessageTimeConfig.resolveTimeZone();
        return tz != null ? tz.toZoneId() : ZoneId.systemDefault();
    }

    public static HijrahDate toHijri(long date) {
        ZonedDateTime zdt = Instant
                .ofEpochMilli(date)
                .atZone(activeZoneId());

        return HijrahDate.from(zdt);
    }

    public static HijrahDate toHijri(Calendar calendar) {
        ZonedDateTime zdt = Instant
                .ofEpochMilli(calendar.getTimeInMillis())
                .atZone(activeZoneId());

        return HijrahDate.from(zdt);
    }

    public static JalaliCalendar toJalali(long date) {
        GregorianCalendar calendar = new GregorianCalendar(MessageTimeConfig.resolveTimeZone());
        calendar.setTimeInMillis(date);
        return new JalaliCalendar(calendar);
    }

    public static JalaliCalendar toJalali(Calendar calendar) {
        return toJalali(calendar.getTimeInMillis());
    }

    public static LunarCalendar.LunarDate toLunar(long dateMs) {
        TimeZone tz = MessageTimeConfig.resolveTimeZone();
        Calendar cal = Calendar.getInstance(tz);
        cal.setTimeInMillis(dateMs);
        double tzHours = tz.getOffset(dateMs) / 3_600_000.0;
        return LunarCalendar.fromGregorian(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH),
                tzHours);
    }

    public static LunarCalendar.LunarDate toLunar(Calendar calendar) {
        return toLunar(calendar.getTimeInMillis());
    }

    public static CalendarDate toCalendar(long date) {
        return toCalendar(date, MessageTimeConfig.getEffectiveCalendarType());
    }

    public static CalendarDate toCalendar(long date, int calendarType) {
        if (calendarType == CALENDAR_HIJRI) {
            return new CalendarDate(toHijri(date));
        } else if (calendarType == CALENDAR_PERSIAN) {
            return new CalendarDate(toJalali(date));
        } else if (calendarType == CALENDAR_LUNISOLAR) {
            return new CalendarDate(toLunar(date));
        }
        Calendar calendar = Calendar.getInstance(MessageTimeConfig.resolveTimeZone());
        calendar.setTimeInMillis(date);
        return new CalendarDate(calendar);
    }

    public static CalendarDate toCalendar(Date date) {
        if (date == null) return null;
        return toCalendar(date.getTime());
    }

    public static CalendarDate toCalendar(Calendar calendar) {
        if (calendar == null) return null;
        int mode = MessageTimeConfig.getEffectiveCalendarType();
        if (mode == CALENDAR_HIJRI) {
            return new CalendarDate(toHijri(calendar));
        } else if (mode == CALENDAR_PERSIAN) {
            return new CalendarDate(toJalali(calendar));
        } else if (mode == CALENDAR_LUNISOLAR) {
            return new CalendarDate(toLunar(calendar));
        }
        return new CalendarDate(calendar);
    }

    public static String formatDate(long date) {
        return formatDate(date, System.currentTimeMillis());
    }

    static String formatDate(long date, long nowMs) {
        try {
            TimeZone tz = MessageTimeConfig.resolveTimeZone();
            Calendar now = Calendar.getInstance(tz);
            now.setTimeInMillis(nowMs);
            CalendarDate todayDate = ConverterCalendar.toCalendar(now);

            Calendar yesterday = (Calendar) now.clone();
            yesterday.add(Calendar.DAY_OF_YEAR, -1);
            CalendarDate yesterdayDate = ConverterCalendar.toCalendar(yesterday);

            boolean is24 = true;
            try {
                Context ctx = HostApplicationContext.getApplicationContext();
                if (ctx != null) is24 = DateFormat.is24HourFormat(ctx);
            } catch (Throwable ignored) {}
            String timePattern = MessageTimeConfig.resolveAppTimePattern(MessageTimeConfig.load(), is24);
            SimpleDateFormat sdf = new SimpleDateFormat(timePattern, Translator.getCurrentLocale());
            sdf.setTimeZone(tz);
            String dateHour = sdf.format(new Date(date));

            CalendarDate targetDate = ConverterCalendar.toCalendar(date);
            int dateDay = targetDate.getDay();
            int dateYear = targetDate.getYear();
            int dateMonth = targetDate.getMonth();
            String dateMonthName = targetDate.getMonthName();

            if (sameCalendarDay(targetDate, todayDate)) {
                return Translator.get(Keys.TodayAt) + dateHour;
            } else if (sameCalendarDay(targetDate, yesterdayDate)) {
                return Translator.get(Keys.YesterdayAt) + dateHour;
            } else if (Math.abs(nowMs - date) < 31536000000L) {
                return Translator.get(Keys.Edited) + dateDay + " " + dateMonthName + " " + dateHour;
            } else {
                return Translator.get(Keys.Edited) + dateYear + "/" + dateMonth + "/" + dateDay + " " + dateHour;
            }
        } catch (Exception e) {}
        return null;
    }

    private static boolean sameCalendarDay(CalendarDate a, CalendarDate b) {
        return a != null && b != null
                && a.getYear() == b.getYear()
                && a.getMonth() == b.getMonth()
                && a.getDay() == b.getDay()
                && a.isLeapMonth() == b.isLeapMonth();
    }

}