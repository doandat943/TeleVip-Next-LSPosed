package com.magiii.televipnext.features.messages.time;

import android.content.Context;
import android.text.format.DateFormat;

import com.magiii.televipnext.core.calendar.CalendarDate;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Unified app-wide Date &amp; Time formatting hooks on Telegram's {@code FastDateFormat}
 * and {@code LocaleController.formatYearMont}, driven directly by {@link MessageTimeConfig}.
 * <p>
 * Handles time-of-day pattern, seconds, display timezone, and custom calendar systems
 * from a single source of truth across Chat List, Last Seen, Call History, Message Bubbles,
 * and date headers.
 */
public final class DateTimeFormatHooks {

    private static volatile boolean hooked = false;

    private static final ThreadLocal<Integer> FORMAT_DEPTH = new ThreadLocal<>();

    private static final Pattern NUMERIC_DATE_PATTERN =
            Pattern.compile("[\\d\\u0660-\\u0669\\u06F0-\\u06F9]{1,4}[./][\\d\\u0660-\\u0669\\u06F0-\\u06F9]{1,2}[./][\\d\\u0660-\\u0669\\u06F0-\\u06F9]{1,4}");
    private static final Pattern HAS_TIME_PATTERN =
            Pattern.compile(".*[\\d\\u0660-\\u0669\\u06F0-\\u06F9]{1,2}:[\\d\\u0660-\\u0669\\u06F0-\\u06F9]{2}.*");
    private static final Pattern STRIP_TIME_PATTERN =
            Pattern.compile("[\\p{L}.]*[\\s\\u00A0\\u202F]*[\\d\\u0660-\\u0669\\u06F0-\\u06F9]{1,2}:[\\d\\u0660-\\u0669\\u06F0-\\u06F9]{2}(:[\\d\\u0660-\\u0669\\u06F0-\\u06F9]{2})?[\\s\\u00A0\\u202F]*[\\p{L}.]*");
    private static final Pattern HAS_YEAR_PATTERN = Pattern.compile(".*\\b\\d{4}\\b.*");
    private static final Pattern HAS_DAY_PATTERN = Pattern.compile(".*\\b\\d{1,2}\\b.*");
    private static final Pattern HAS_MONTH_TEXT_PATTERN = Pattern.compile(".*\\p{L}{2,}.*");

    public enum DateFormatType {
        TIME_ONLY,
        DAY_MONTH,
        DAY_MONTH_YEAR,
        TIME_DAY_MONTH_YEAR,
        NUMERIC_DATE,
        UNKNOWN
    }

    private DateTimeFormatHooks() {}

    private static void enterFormat() {
        Integer cur = FORMAT_DEPTH.get();
        FORMAT_DEPTH.set(cur != null ? cur + 1 : 1);
    }

    private static boolean exitAndCheckOutermost() {
        Integer cur = FORMAT_DEPTH.get();
        int next = cur != null ? cur - 1 : 0;
        if (next <= 0) {
            FORMAT_DEPTH.remove();
            return true;
        }
        FORMAT_DEPTH.set(next);
        return false;
    }

    public static void init() {
        if (hooked) return;
        synchronized (DateTimeFormatHooks.class) {
            if (hooked) return;
            try {
                Class<?> localeCls = ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER);
                String yearMontName = Obfuscate.getMethodName("LocaleController", "formatYearMont");
                if (localeCls != null && yearMontName != null) {
                    HMethod.hookMethod(localeCls, yearMontName, long.class, boolean.class, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (param.hasThrowable()) return;
                            MessageTimeConfig.State st = MessageTimeConfig.load();
                            if (st == null || !st.hasCustomCalendar()) return;
                            long dateSec = (long) param.args[0];
                            boolean alwaysShowYear = (boolean) param.args[1];
                            String formatted = formatYearMont(dateSec, alwaysShowYear);
                            if (formatted != null && !formatted.isEmpty()) {
                                param.setResult(formatted);
                            }
                        }
                    });
                }

                Class<?> fdfCls = ClassLoad.getClass(ClassNames.FAST_DATE_FORMAT);
                String fmtName = Obfuscate.getMethodName("FastDateFormat", "format");
                if (fdfCls != null && fmtName != null) {
                    BaseMethodHook formatHook = new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            enterFormat();
                        }

                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            boolean outermost = exitAndCheckOutermost();
                            if (!outermost || param.hasThrowable()) return;
                            MessageTimeConfig.State st = MessageTimeConfig.load();
                            if (st == null || !st.isEffective()) return;
                            Object res = param.getResult();
                            if (!(res instanceof String)) return;
                            long millis = extractMillis(param.args != null && param.args.length > 0 ? param.args[0] : null);
                            if (millis < MessageTimeConfig.MIN_WALL_CLOCK_MILLIS) return;
                            String formatted = formatAppTimestamp(
                                    st, millis, (String) res, isDevice24Hour(), resolveFormattingLocale());
                            if (formatted != null && !formatted.isEmpty()) {
                                param.setResult(formatted);
                            }
                        }
                    };
                    HMethod.hookMethod(fdfCls, fmtName, long.class, formatHook);
                    HMethod.hookMethod(fdfCls, fmtName, Calendar.class, formatHook);
                    HMethod.hookMethod(fdfCls, fmtName, Date.class, formatHook);
                }
                hooked = true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    private static long extractMillis(Object arg) {
        if (arg instanceof Long) return (Long) arg;
        if (arg instanceof Calendar) return ((Calendar) arg).getTimeInMillis();
        if (arg instanceof Date) return ((Date) arg).getTime();
        return -1L;
    }

    private static boolean isDevice24Hour() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            return ctx == null || DateFormat.is24HourFormat(ctx);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static Locale resolveFormattingLocale() {
        try {
            Locale loc = Translator.getCurrentLocale();
            if (loc != null) return loc;
        } catch (Throwable ignored) {}
        return Locale.getDefault();
    }

    /**
     * Pure formatter for {@code FastDateFormat.format} outputs.
     * Returns {@code null} when Telegram's original formatted string should be kept unchanged.
     */
    public static String formatAppTimestamp(
            MessageTimeConfig.State state,
            long millis,
            String original,
            boolean is24HourDevice,
            Locale locale) {
        if (state == null || !state.isEffective() || millis < MessageTimeConfig.MIN_WALL_CLOCK_MILLIS) {
            return null;
        }
        DateFormatType type = detectFormatType(original);
        if (type == DateFormatType.UNKNOWN) return null;

        if (type == DateFormatType.TIME_ONLY) {
            if (!state.hasCustomPattern() && !state.hasCustomTimezone()) {
                return null;
            }
            return MessageTimeConfig.formatTimeOnlyMillis(state, millis, is24HourDevice, locale);
        }

        if (!state.hasCustomCalendar()) {
            return null;
        }

        try {
            CalendarDate dateCalendar = ConverterCalendar.toCalendar(millis, state.calendarType);
            if (dateCalendar == null) return null;

            int dateDay = dateCalendar.getDay();
            int dateYear = dateCalendar.getYear();
            int dateMonth = dateCalendar.getMonth();
            String dateMonthName = dateCalendar.getMonthName();
            boolean rtl = isTelegramRtlSafe();

            switch (type) {
                case DAY_MONTH:
                    return rtl ? (dateDay + " " + dateMonthName) : (dateMonthName + " " + dateDay);

                case DAY_MONTH_YEAR:
                    return rtl
                            ? (dateDay + " " + dateMonthName + " " + dateYear)
                            : (dateMonthName + " " + dateDay + " " + dateYear);

                case TIME_DAY_MONTH_YEAR: {
                    String timePart = MessageTimeConfig.formatAppTimeMillisUnconditional(
                            state, millis, is24HourDevice, locale);
                    if (timePart == null) return null;
                    return rtl
                            ? (dateDay + " " + dateMonthName + " " + dateYear + " " + timePart)
                            : (dateMonthName + " " + dateDay + " " + dateYear + " " + timePart);
                }

                case NUMERIC_DATE:
                    return dateYear + "." + dateMonth + "." + dateDay;

                default:
                    return null;
            }
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static boolean isTelegramRtlSafe() {
        try {
            return LocaleController.isRTL();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String formatYearMont(long dateSec, boolean alwaysShowYear) {
        try {
            long dateMs = dateSec * 1000L;
            CalendarDate nowCal = ConverterCalendar.toCalendar(System.currentTimeMillis());
            CalendarDate targetCal = ConverterCalendar.toCalendar(dateMs);
            if (nowCal == null || targetCal == null) return null;

            String monthName = targetCal.getMonthName();
            if (nowCal.getYear() == targetCal.getYear() && !alwaysShowYear) {
                return monthName;
            }
            return monthName + " " + targetCal.getYear();
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    public static DateFormatType detectFormatType(String value) {
        if (value == null || value.isEmpty()) return DateFormatType.UNKNOWN;

        String v = value.trim();
        if (NUMERIC_DATE_PATTERN.matcher(v).matches()) {
            return DateFormatType.NUMERIC_DATE;
        }

        boolean hasTime = HAS_TIME_PATTERN.matcher(v).matches();
        String withoutTime = STRIP_TIME_PATTERN.matcher(v).replaceAll("").trim();

        boolean hasYear = HAS_YEAR_PATTERN.matcher(withoutTime).matches();
        boolean hasDay = HAS_DAY_PATTERN.matcher(withoutTime).matches();
        boolean hasMonthText = HAS_MONTH_TEXT_PATTERN.matcher(withoutTime).matches();

        if (hasTime && !hasDay && !hasMonthText) {
            return DateFormatType.TIME_ONLY;
        } else if (!hasTime && hasDay && hasMonthText && !hasYear) {
            return DateFormatType.DAY_MONTH;
        } else if (!hasTime && hasDay && hasMonthText) {
            return DateFormatType.DAY_MONTH_YEAR;
        } else if (hasTime && hasDay && hasMonthText) {
            return DateFormatType.TIME_DAY_MONTH_YEAR;
        }

        return DateFormatType.UNKNOWN;
    }
}
