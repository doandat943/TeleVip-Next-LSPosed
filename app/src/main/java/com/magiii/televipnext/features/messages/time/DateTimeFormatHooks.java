package com.magiii.televipnext.features.messages.time;

import android.content.Context;
import android.text.format.DateFormat;

import com.magiii.televipnext.core.calendar.CalendarDate;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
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
    private static final long SYSTEM_PREF_CACHE_TTL_NS = 5_000_000_000L;
    private static volatile long last24HourCheckNs = 0L;
    private static volatile boolean cachedIs24Hour = true;
    private static volatile long lastLocaleCheckNs = 0L;
    private static volatile Locale cachedLocale = null;

    private static final String EXTRA_EFFECTIVE_STATE = "tv_dtf_state";
    private static final ThreadLocal<int[]> FORMAT_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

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

    private static final MessageTimeConfig.RelativeLabels TRANSLATED_RELATIVE_LABELS =
            new MessageTimeConfig.RelativeLabels() {
                @Override
                public String today() {
                    return Translator.getOrDefault(Keys.MessageTimeRelativeToday, "Today");
                }

                @Override
                public String yesterday() {
                    return Translator.getOrDefault(Keys.MessageTimeRelativeYesterday, "Yesterday");
                }

                @Override
                public String daysAgo(int days) {
                    return Translator.getPlural("MessageTimeRelativeDaysAgo", days, days);
                }

                @Override
                public String weeksAgo(int weeks) {
                    return Translator.getPlural("MessageTimeRelativeWeeksAgo", weeks, weeks);
                }

                @Override
                public String monthsAgo(int months) {
                    return Translator.getPlural("MessageTimeRelativeMonthsAgo", months, months);
                }

                @Override
                public String yearsAgo(int years) {
                    return Translator.getPlural("MessageTimeRelativeYearsAgo", years, years);
                }
            };

    public static MessageTimeConfig.RelativeLabels translatedRelativeLabels() {
        return TRANSLATED_RELATIVE_LABELS;
    }

    private DateTimeFormatHooks() {}

    private static void enterFormat() {
        FORMAT_DEPTH.get()[0]++;
    }

    private static boolean exitAndCheckOutermost() {
        int[] cell = FORMAT_DEPTH.get();
        int next = cell[0] - 1;
        if (next <= 0) {
            cell[0] = 0;
            return true;
        }
        cell[0] = next;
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
                            MessageTimeConfig.State st = MessageTimeConfig.load();
                            if (st == null || !st.isEffective()) return;
                            param.setObjectExtra(EXTRA_EFFECTIVE_STATE, st);
                            enterFormat();
                        }

                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            Object extra = param.getObjectExtra(EXTRA_EFFECTIVE_STATE);
                            if (!(extra instanceof MessageTimeConfig.State)) return;
                            boolean outermost = exitAndCheckOutermost();
                            if (!outermost || param.hasThrowable()) return;
                            MessageTimeConfig.State st = (MessageTimeConfig.State) extra;
                            Object res = param.getResult();
                            if (!(res instanceof String)) return;
                            long millis = extractMillis(param.args != null && param.args.length > 0 ? param.args[0] : null);
                            if (millis < MessageTimeConfig.MIN_WALL_CLOCK_MILLIS) return;
                            String formatted = formatAppTimestamp(
                                    st, millis, System.currentTimeMillis(), (String) res,
                                    isDevice24HourCached(), resolveFormattingLocale(), TRANSLATED_RELATIVE_LABELS);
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

    static boolean isDevice24HourCached() {
        long nowNs = System.nanoTime();
        long prevNs = last24HourCheckNs;
        if (prevNs != 0L && (nowNs - prevNs) < SYSTEM_PREF_CACHE_TTL_NS) {
            return cachedIs24Hour;
        }
        boolean val = isDevice24Hour();
        cachedIs24Hour = val;
        last24HourCheckNs = nowNs;
        return val;
    }

    private static boolean isDevice24Hour() {
        try {
            Context ctx = HostApplicationContext.getApplicationContext();
            return ctx == null || DateFormat.is24HourFormat(ctx);
        } catch (Throwable ignored) {
            return true;
        }
    }

    static Locale resolveFormattingLocale() {
        long nowNs = System.nanoTime();
        Locale prev = cachedLocale;
        if (prev != null && (nowNs - lastLocaleCheckNs) < SYSTEM_PREF_CACHE_TTL_NS) {
            return prev;
        }
        Locale resolved = null;
        try {
            resolved = Translator.getCurrentLocale();
        } catch (Throwable ignored) {}
        if (resolved == null) {
            resolved = Locale.getDefault();
        }
        cachedLocale = resolved;
        lastLocaleCheckNs = nowNs;
        return resolved;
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
        return formatAppTimestamp(
                state, millis, System.currentTimeMillis(), original, is24HourDevice, locale,
                MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS);
    }

    /**
     * Pure formatter for {@code FastDateFormat.format} outputs with explicit wall clock and labels.
     * Note: {@code TIME_ONLY} never prepends relative day words because Telegram wraps it inside
     * phrases like {@code "last seen today at %s"}.
     */
    public static String formatAppTimestamp(
            MessageTimeConfig.State state,
            long millis,
            long nowMillis,
            String original,
            boolean is24HourDevice,
            Locale locale,
            MessageTimeConfig.RelativeLabels relativeLabels) {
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

        if (state.hasRelativeTime()) {
            boolean includeTime = (type == DateFormatType.TIME_DAY_MONTH_YEAR);
            String rel = MessageTimeConfig.formatRelativeMillis(
                    state, millis, nowMillis, is24HourDevice, locale, includeTime, relativeLabels);
            if (rel != null && !rel.isEmpty()) {
                return rel;
            }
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
        int len = v.length();
        if (len == 0) return DateFormatType.UNKNOWN;

        boolean hasColon = false;
        boolean hasDotOrSlash = false;
        boolean hasDigit = false;
        for (int i = 0; i < len; i++) {
            char c = v.charAt(i);
            if (c == ':') {
                hasColon = true;
            } else if (c == '.' || c == '/') {
                hasDotOrSlash = true;
            } else if ((c >= '0' && c <= '9')
                    || (c >= '\u0660' && c <= '\u0669')
                    || (c >= '\u06F0' && c <= '\u06F9')) {
                hasDigit = true;
            }
        }
        if (!hasDigit) {
            return DateFormatType.UNKNOWN;
        }
        if (hasColon && !hasDotOrSlash && isSimpleAsciiTimeOnly(v)) {
            return DateFormatType.TIME_ONLY;
        }
        if (hasDotOrSlash && NUMERIC_DATE_PATTERN.matcher(v).matches()) {
            return DateFormatType.NUMERIC_DATE;
        }

        boolean hasTime = hasColon && HAS_TIME_PATTERN.matcher(v).matches();
        String withoutTime = hasTime ? STRIP_TIME_PATTERN.matcher(v).replaceAll("").trim() : v;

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

    private static boolean isSimpleAsciiTimeOnly(String v) {
        int len = v.length();
        int i = 0;
        int hDigits = 0;
        while (i < len && isAsciiDigit(v.charAt(i))) {
            hDigits++;
            i++;
        }
        if (hDigits < 1 || hDigits > 2 || i >= len || v.charAt(i) != ':') return false;
        i++;
        if (i + 2 > len || !isAsciiDigit(v.charAt(i)) || !isAsciiDigit(v.charAt(i + 1))) return false;
        i += 2;
        if (i < len && v.charAt(i) == ':') {
            i++;
            if (i + 2 > len || !isAsciiDigit(v.charAt(i)) || !isAsciiDigit(v.charAt(i + 1))) return false;
            i += 2;
        }
        if (i == len) return true;
        while (i < len && (v.charAt(i) == ' ' || v.charAt(i) == '\u00A0' || v.charAt(i) == '\u202F')) {
            i++;
        }
        if (i + 2 != len) return false;
        char c0 = v.charAt(i);
        char c1 = v.charAt(i + 1);
        return (c0 == 'A' || c0 == 'a' || c0 == 'P' || c0 == 'p') && (c1 == 'M' || c1 == 'm');
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
