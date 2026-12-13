package com.magiii.televipnext.core.calendar;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;

import org.junit.After;
import org.junit.Test;

import java.time.ZonedDateTime;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

import ir.huri.jcal.JalaliCalendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ConverterCalendarTest {

    @After
    public void tearDown() {
        MessageTimeConfig.resetForTests();
    }

    private static void useUtcStorage() {
        JsonConfigStore.InMemoryStorage mem = new JsonConfigStore.InMemoryStorage();
        MessageTimeConfig.setTestStorage(mem);
        MessageTimeConfig.State st = new MessageTimeConfig.State();
        st.enabled = true;
        st.timezoneId = "UTC";
        MessageTimeConfig.save(st);
    }

    @Test
    public void formatDateHandlesTodayYesterdayPastMonthAndMonthYearBoundaries() {
        useUtcStorage();
        long may15Now = ZonedDateTime.of(2026, 5, 15, 14, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();

        long sameDay = ZonedDateTime.of(2026, 5, 15, 9, 5, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        assertTrue(ConverterCalendar.formatDate(sameDay, may15Now).startsWith(Keys.TodayAt));

        long yesterday = ZonedDateTime.of(2026, 5, 14, 22, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        assertTrue(ConverterCalendar.formatDate(yesterday, may15Now).startsWith(Keys.YesterdayAt));

        // Same day-of-month in an earlier month must NOT be labeled Today.
        long prevMonthSameDay = ZonedDateTime.of(2026, 4, 15, 14, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        String prevMonthFormatted = ConverterCalendar.formatDate(prevMonthSameDay, may15Now);
        assertFalse(prevMonthFormatted.startsWith(Keys.TodayAt));
        assertTrue(prevMonthFormatted.startsWith(Keys.Edited));

        // Day-1 boundary: April 30 is Yesterday when now is May 1.
        long may1Now = ZonedDateTime.of(2026, 5, 1, 10, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        long apr30 = ZonedDateTime.of(2026, 4, 30, 23, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        assertTrue(ConverterCalendar.formatDate(apr30, may1Now).startsWith(Keys.YesterdayAt));

        // Year boundary: Dec 31 is Yesterday when now is Jan 1.
        long jan1Now = ZonedDateTime.of(2026, 1, 1, 8, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        long dec31 = ZonedDateTime.of(2025, 12, 31, 21, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        assertTrue(ConverterCalendar.formatDate(dec31, jan1Now).startsWith(Keys.YesterdayAt));

        // Over 1 year old uses yyyy/m/d formatting.
        long twoYearsAgo = ZonedDateTime.of(2024, 5, 15, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();
        assertTrue(ConverterCalendar.formatDate(twoYearsAgo, may15Now).startsWith(Keys.Edited + "2024/5/15 "));
    }

    @Test
    public void toJalaliHonorsCustomTimezoneEvenAcrossMidnightBoundary() {
        TimeZone prevDefault = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            JsonConfigStore.InMemoryStorage mem = new JsonConfigStore.InMemoryStorage();
            MessageTimeConfig.setTestStorage(mem);

            // 2026-03-20T22:00:00Z -> Los Angeles is 2026-03-20 15:00 (Esfand 29, 1404),
            // Tokyo is 2026-03-21 07:00 (Farvardin 1, 1405).
            long instantMs = ZonedDateTime.of(2026, 3, 20, 22, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli();

            MessageTimeConfig.State laState = new MessageTimeConfig.State();
            laState.enabled = true;
            laState.timezoneId = "America/Los_Angeles";
            MessageTimeConfig.save(laState);
            JalaliCalendar laJalali = ConverterCalendar.toJalali(instantMs);
            assertEquals(1404, laJalali.getYear());
            assertEquals(12, laJalali.getMonth());
            assertEquals(29, laJalali.getDay());

            MessageTimeConfig.State tokyoState = new MessageTimeConfig.State();
            tokyoState.enabled = true;
            tokyoState.timezoneId = "Asia/Tokyo";
            MessageTimeConfig.save(tokyoState);
            JalaliCalendar tokyoJalali = ConverterCalendar.toJalali(instantMs);
            assertEquals(1405, tokyoJalali.getYear());
            assertEquals(1, tokyoJalali.getMonth());
            assertEquals(1, tokyoJalali.getDay());

            Calendar calArg = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            calArg.setTimeInMillis(instantMs);
            assertEquals(tokyoJalali.getDay(), ConverterCalendar.toJalali(calArg).getDay());
        } finally {
            TimeZone.setDefault(prevDefault);
        }
    }

    @Test
    public void calendarDateResolvesGregorianHijriAndPersianMonthKeysCleanly() {
        GregorianCalendar gc = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        gc.set(2026, Calendar.MARCH, 21, 12, 0, 0);
        CalendarDate greg = new CalendarDate(gc);
        assertEquals(2026, greg.getYear());
        assertEquals(3, greg.getMonth());
        assertEquals(Keys.GregorianMonthMarch, greg.getMonthName());

        CalendarDate hijri = new CalendarDate(ConverterCalendar.toHijri(gc));
        assertNotNull(hijri.getMonthName());
        assertFalse(hijri.getMonthName().isEmpty());

        CalendarDate persian = new CalendarDate(new JalaliCalendar(gc));
        assertNotNull(persian.getMonthName());
        assertFalse(persian.getMonthName().isEmpty());
    }
}
