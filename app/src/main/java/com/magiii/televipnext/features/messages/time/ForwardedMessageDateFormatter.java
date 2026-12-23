package com.magiii.televipnext.features.messages.time;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Pure-Java date and header formatter for forwarded message headers.
 * Keeps forward timestamps compact and adaptive (time-only today, localized yesterday,
 * month+day same year, and year when older) so the header line fits cleanly inside bubbles.
 */
public final class ForwardedMessageDateFormatter {

    public static final String HEADER_SEPARATOR = " \u00b7 ";
    private static final long MAX_VALID_EPOCH_SECONDS = 0x7ffffff0L;

    private ForwardedMessageDateFormatter() {}

    /**
     * Value object representing a resolved calendar date in any calendar system.
     */
    public static final class CustomDay {
        public final int year;
        public final int day;
        public final String monthName;

        public CustomDay(int year, int day, String monthName) {
            this.year = year;
            this.day = day;
            this.monthName = monthName;
        }
    }

    /**
     * Combines Telegram's localized "Forwarded from" header text with the formatted timestamp.
     */
    public static String formatHeader(String baseTitle, String formattedDate) {
        String cleanDate = formattedDate != null ? formattedDate.trim() : "";
        String cleanBase = baseTitle != null ? baseTitle.trim() : "";
        if (cleanDate.isEmpty()) {
            return baseTitle;
        }
        if (cleanBase.isEmpty()) {
            return cleanDate;
        }
        String suffix = HEADER_SEPARATOR + cleanDate;
        if (cleanBase.endsWith(suffix)) {
            return cleanBase;
        }
        return cleanBase + suffix;
    }

    private static final class ThreadFormatterCache {
        SimpleDateFormat timeFmt;
        String timePattern;
        Locale timeLocale;
        TimeZone timeTz;
        SimpleDateFormat dateFmt;
        String datePattern;
        Locale dateLocale;
        TimeZone dateTz;
        Date reusableDate;
        Calendar msgCal;
        Calendar nowCal;
        Calendar tmpMsg;
        Calendar tmpNow;
        Locale calLocale;
        TimeZone calTz;

        Date reuseDate(long millis) {
            if (reusableDate == null) {
                reusableDate = new Date(millis);
            } else {
                reusableDate.setTime(millis);
            }
            return reusableDate;
        }

        SimpleDateFormat getTimeFormat(String pattern, Locale locale, TimeZone tz) {
            if (timeFmt == null
                    || !pattern.equals(timePattern)
                    || !locale.equals(timeLocale)
                    || !tz.equals(timeTz)) {
                timeFmt = new SimpleDateFormat(pattern, locale);
                timeFmt.setTimeZone(tz);
                timePattern = pattern;
                timeLocale = locale;
                timeTz = tz;
            }
            return timeFmt;
        }

        SimpleDateFormat getDateFormat(String pattern, Locale locale, TimeZone tz) {
            if (dateFmt == null
                    || !pattern.equals(datePattern)
                    || !locale.equals(dateLocale)
                    || !tz.equals(dateTz)) {
                dateFmt = new SimpleDateFormat(pattern, locale);
                dateFmt.setTimeZone(tz);
                datePattern = pattern;
                dateLocale = locale;
                dateTz = tz;
            }
            return dateFmt;
        }

        void ensureCalendars(TimeZone tz, Locale locale) {
            if (msgCal == null || !tz.equals(calTz) || !locale.equals(calLocale)) {
                msgCal = Calendar.getInstance(tz, locale);
                nowCal = Calendar.getInstance(tz, locale);
                tmpMsg = Calendar.getInstance(tz, locale);
                tmpNow = Calendar.getInstance(tz, locale);
                calTz = tz;
                calLocale = locale;
            }
        }
    }

    private static final ThreadLocal<ThreadFormatterCache> FORMAT_CACHE =
            ThreadLocal.withInitial(ThreadFormatterCache::new);

    /**
     * Formats an original forward epoch timestamp (seconds) relative to {@code nowMillis}.
     */
    public static String formatDate(
            long epochSec,
            long nowMillis,
            boolean is24Hour,
            Locale locale,
            TimeZone timeZone,
            String yesterdayAtPrefix,
            CustomDay customDate,
            CustomDay customNow) {
        if (epochSec <= 0L || epochSec >= MAX_VALID_EPOCH_SECONDS) {
            return null;
        }

        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        TimeZone safeTz = timeZone != null ? timeZone : TimeZone.getDefault();
        long msgMillis = epochSec * 1000L;

        ThreadFormatterCache cache = FORMAT_CACHE.get();
        Date msgDate = cache.reuseDate(msgMillis);

        String timePattern = is24Hour ? "HH:mm" : "h:mm a";
        String timeStr = cache.getTimeFormat(timePattern, safeLocale, safeTz).format(msgDate);

        cache.ensureCalendars(safeTz, safeLocale);
        cache.msgCal.setTimeInMillis(msgMillis);
        cache.nowCal.setTimeInMillis(nowMillis);

        int dayDelta = calendarDayDelta(cache.nowCal, cache.msgCal, cache.tmpNow, cache.tmpMsg);
        if (dayDelta == 0) {
            return timeStr;
        }

        if (dayDelta == 1 && yesterdayAtPrefix != null && !yesterdayAtPrefix.trim().isEmpty()) {
            String normalizedYesterday = yesterdayAtPrefix.endsWith(" ")
                    ? yesterdayAtPrefix
                    : (yesterdayAtPrefix.trim() + " ");
            return normalizedYesterday + timeStr;
        }

        if (customDate != null && customNow != null
                && customDate.monthName != null && !customDate.monthName.isEmpty()) {
            boolean sameYear = customDate.year == customNow.year;
            String datePart = sameYear
                    ? (customDate.day + " " + customDate.monthName)
                    : (customDate.day + " " + customDate.monthName + " " + customDate.year);
            return datePart + ", " + timeStr;
        }

        boolean sameYear = cache.msgCal.get(Calendar.ERA) == cache.nowCal.get(Calendar.ERA)
                && cache.msgCal.get(Calendar.YEAR) == cache.nowCal.get(Calendar.YEAR);
        String datePattern = sameYear ? "d MMM" : "d MMM yyyy";
        return cache.getDateFormat(datePattern, safeLocale, safeTz).format(msgDate) + ", " + timeStr;
    }

    private static int calendarDayDelta(Calendar nowCal, Calendar targetCal, Calendar nowStart, Calendar targetStart) {
        nowStart.setTimeInMillis(nowCal.getTimeInMillis());
        targetStart.setTimeInMillis(targetCal.getTimeInMillis());
        resetToNoon(nowStart);
        resetToNoon(targetStart);
        long diffMs = nowStart.getTimeInMillis() - targetStart.getTimeInMillis();
        return (int) Math.round(diffMs / 86_400_000d);
    }

    private static void resetToNoon(Calendar cal) {
        cal.set(Calendar.HOUR_OF_DAY, 12);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
    }
}
