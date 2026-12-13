package com.magiii.televipnext.features.messages.time;

import android.content.Context;
import android.text.format.DateFormat;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.calendar.CalendarDate;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.ArgsResolver;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

public class HijriDate {

    public static volatile boolean isEnable = false;

    private static final ThreadLocal<Integer> FORMAT_DEPTH = new ThreadLocal<>();

    private static final Pattern NUMERIC_DATE_PATTERN = Pattern.compile("\\d{1,4}[./]\\d{1,2}[./]\\d{1,4}");
    private static final Pattern HAS_TIME_PATTERN = Pattern.compile(".*\\d{1,2}:\\d{2}.*");
    private static final Pattern STRIP_TIME_PATTERN = Pattern.compile("\\p{L}*\\s*\\d{1,2}:\\d{2}(:\\d{2})?\\s*\\p{L}*");
    private static final Pattern HAS_YEAR_PATTERN = Pattern.compile(".*\\b\\d{4}\\b.*");
    private static final Pattern HAS_DAY_PATTERN = Pattern.compile(".*\\b\\d{1,2}\\b.*");
    private static final Pattern HAS_MONTH_TEXT_PATTERN = Pattern.compile(".*\\p{L}{2,}.*");

    private static boolean isCustomCalendarEnabled() {
        return ConfigManager.customCalendar != null && ConfigManager.customCalendar.getIntValue() != 0;
    }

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

    static String resolveTimePattern(boolean is24Hour, boolean showSeconds) {
        if (is24Hour) {
            return showSeconds ? "HH:mm:ss" : "HH:mm";
        }
        return showSeconds ? "hh:mm:ss a" : "hh:mm a";
    }

    public static void init() {
        if (!isCustomCalendarEnabled() || isEnable) return;
        synchronized (HijriDate.class) {
            if (isEnable) return;
            try {
                HMethod.hookMethod(
                        ClassLoad.getClass(ClassNames.LOCALE_CONTROLLER),
                        Obfuscate.getMethodName("LocaleController", "formatYearMont"),
                        ArgsResolver.merge("formatYearMont", new Class[]{long.class, boolean.class}, new BaseMethodHook() {
                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                if (!isCustomCalendarEnabled() || param.hasThrowable()) {
                                    return;
                                }
                                long date = (long) param.args[0];
                                boolean alwaysShowYear = (boolean) param.args[1];

                                String yearMont = formatYearMont(date, alwaysShowYear);

                                if (yearMont != null && !yearMont.isEmpty()) {
                                    param.setResult(yearMont);
                                }
                            }
                        }));
                HMethod.hookMethod(
                        ClassLoad.getClass(ClassNames.FAST_DATE_FORMAT),
                        Obfuscate.getMethodName("FastDateFormat", "format"),
                        ArgsResolver.merge("format", new Class[]{long.class}, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                enterFormat();
                            }

                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                boolean outermost = exitAndCheckOutermost();
                                if (!outermost || param.hasThrowable() || !isCustomCalendarEnabled()) {
                                    return;
                                }
                                Object res = param.getResult();
                                if (!(res instanceof String)) return;
                                long date = (long) param.args[0];
                                String formatted = formatDate(date, (String) res);
                                if (formatted != null && !formatted.isEmpty()) {
                                    param.setResult(formatted);
                                }
                            }
                        }));

                HMethod.hookMethod(
                        ClassLoad.getClass(ClassNames.FAST_DATE_FORMAT),
                        Obfuscate.getMethodName("FastDateFormat", "format"),
                        ArgsResolver.merge("format", new Class[]{Calendar.class}, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                enterFormat();
                            }

                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                boolean outermost = exitAndCheckOutermost();
                                if (!outermost || param.hasThrowable() || !isCustomCalendarEnabled()) {
                                    return;
                                }
                                Object res = param.getResult();
                                if (!(res instanceof String)) return;
                                Calendar calendar = (Calendar) param.args[0];
                                String formatted = formatDate(calendar, (String) res);
                                if (formatted != null && !formatted.isEmpty()) {
                                    param.setResult(formatted);
                                }
                            }
                        }));
                HMethod.hookMethod(
                        ClassLoad.getClass(ClassNames.FAST_DATE_FORMAT),
                        Obfuscate.getMethodName("FastDateFormat", "format"),
                        ArgsResolver.merge("format", new Class[]{Date.class}, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                enterFormat();
                            }

                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                boolean outermost = exitAndCheckOutermost();
                                if (!outermost || param.hasThrowable() || !isCustomCalendarEnabled()) {
                                    return;
                                }
                                Object res = param.getResult();
                                if (!(res instanceof String)) return;
                                Date date = (Date) param.args[0];
                                String formatted = formatDate(date, (String) res);
                                if (formatted != null && !formatted.isEmpty()) {
                                    param.setResult(formatted);
                                }
                            }
                        }));
                isEnable = true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public static String formatDate(Object date, String org) {
        try {
            DateFormatType type = detectFormatType(org);
            if (type == DateFormatType.UNKNOWN || type == DateFormatType.TIME_ONLY) return org;

            CalendarDate dateCalendar = null;
            Context ctx = HostApplicationContext.getApplicationContext();
            boolean is24 = ctx != null && DateFormat.is24HourFormat(ctx);
            String timePattern = resolveTimePattern(is24, MessageTimeModifier.isSecondsEnabled());
            SimpleDateFormat sdfTime = new SimpleDateFormat(timePattern, Locale.getDefault());
            sdfTime.setTimeZone(MessageTimeConfig.resolveTimeZone());
            String dateHour = null;

            if (date instanceof Long) {
                long l = (long) date;
                dateCalendar = ConverterCalendar.toCalendar(l);
                dateHour = sdfTime.format(new Date(l));
            } else if (date instanceof Calendar) {
                Calendar calendar = (Calendar) date;
                dateCalendar = ConverterCalendar.toCalendar(calendar);
                dateHour = sdfTime.format(calendar.getTime());
            } else if (date instanceof Date) {
                Date date1 = (Date) date;
                dateCalendar = ConverterCalendar.toCalendar(date1);
                dateHour = sdfTime.format(date1);
            }

            if (dateCalendar == null) return null;

            int dateDay = dateCalendar.getDay();
            int dateYear = dateCalendar.getYear();
            int dateMonth = dateCalendar.getMonth();
            String dateMonthName = dateCalendar.getMonthName();

            switch (type) {
                case DAY_MONTH:
                    return LocaleController.isRTL()
                            ? dateDay + " " + dateMonthName
                            : dateMonthName + " " + dateDay;

                case DAY_MONTH_YEAR:
                    return LocaleController.isRTL()
                            ? dateDay + " " + dateMonthName + " " + dateYear
                            : dateMonthName + " " + dateDay + " " + dateYear;

                case TIME_DAY_MONTH_YEAR:
                    return LocaleController.isRTL()
                            ? dateDay + " " + dateMonthName + " " + dateYear + " " + dateHour
                            : dateMonthName + " " + dateDay + " " + dateYear + " " + dateHour;

                case NUMERIC_DATE:
                    return dateYear + "." + dateMonth + "." + dateDay;

                default:
                    return null;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return null;
    }

    public static String formatYearMont(long date, boolean alwaysShowYear) {
        try {
            date *= 1000;

            Calendar calendar = Calendar.getInstance();
            calendar.setTimeInMillis(System.currentTimeMillis());
            CalendarDate rightNow = ConverterCalendar.toCalendar(calendar);

            int year = rightNow.getYear();

            rightNow = ConverterCalendar.toCalendar(date);

            int dateYear = rightNow.getYear();
            String dateMonthName = rightNow.getMonthName();

            if (year == dateYear && !alwaysShowYear) {
                return dateMonthName;
            } else {
                return dateMonthName + " " + dateYear;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return null;
    }

    public enum DateFormatType {
        TIME_ONLY,
        DAY_MONTH,
        DAY_MONTH_YEAR,
        TIME_DAY_MONTH_YEAR,
        NUMERIC_DATE,
        UNKNOWN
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