package com.magiii.televipnext.design.uikit;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable domain model and deterministic calendar math for unified time/date range selections
 * (All, Relative duration, Exact cutoff point, or Exact From-To range).
 */
public final class UiTimeRangeSelection {

    /** Telegram public launch date (2013-08-14 00:00:00 UTC). */
    public static final int TELEGRAM_MIN_TIMESTAMP_SEC = 1_376_438_400;

    public enum Kind {
        ALL,
        RELATIVE,
        EXACT_POINT,
        EXACT_RANGE
    }

    public enum DurationUnit {
        HOURS(3_600L, 168),
        DAYS(86_400L, 365),
        WEEKS(7L * 86_400L, 104),
        MONTHS(30L * 86_400L, 60);

        public final long seconds;
        public final int maxAmount;

        DurationUnit(long seconds, int maxAmount) {
            this.seconds = seconds;
            this.maxAmount = maxAmount;
        }

        public int clampAmount(int raw) {
            return Math.max(1, Math.min(maxAmount, raw));
        }
    }

    public final Kind kind;
    public final int relativeAmount;
    public final DurationUnit relativeUnit;
    /** Exact cutoff timestamp (for {@link Kind#EXACT_POINT}) or inclusive start timestamp (for {@link Kind#EXACT_RANGE}). */
    public final int fromSec;
    /** Inclusive end timestamp (for {@link Kind#EXACT_RANGE}), or {@code 0} otherwise. */
    public final int toSec;

    private UiTimeRangeSelection(
            Kind kind,
            int relativeAmount,
            DurationUnit relativeUnit,
            int fromSec,
            int toSec) {
        this.kind = kind;
        this.relativeAmount = relativeAmount;
        this.relativeUnit = relativeUnit;
        this.fromSec = fromSec;
        this.toSec = toSec;
    }

    public static UiTimeRangeSelection all() {
        return new UiTimeRangeSelection(Kind.ALL, 0, DurationUnit.DAYS, 0, 0);
    }

    public static UiTimeRangeSelection relative(int amount, DurationUnit unit) {
        DurationUnit safeUnit = unit != null ? unit : DurationUnit.DAYS;
        int safeAmount = safeUnit.clampAmount(amount);
        return new UiTimeRangeSelection(Kind.RELATIVE, safeAmount, safeUnit, 0, 0);
    }

    public static UiTimeRangeSelection exactPoint(int timestampSec) {
        int safe = Math.max(1, timestampSec);
        return new UiTimeRangeSelection(Kind.EXACT_POINT, 0, DurationUnit.DAYS, safe, 0);
    }

    public static UiTimeRangeSelection exactRange(int fromSec, int toSec) {
        int safeFrom = Math.max(1, fromSec);
        int safeTo = Math.max(1, toSec);
        if (safeFrom > safeTo) {
            int tmp = safeFrom;
            safeFrom = safeTo;
            safeTo = tmp;
        }
        return new UiTimeRangeSelection(Kind.EXACT_RANGE, 0, DurationUnit.DAYS, safeFrom, safeTo);
    }

    public boolean isAll() {
        return kind == Kind.ALL;
    }

    /**
     * Resolves an exclusive upper-bound cutoff timestamp in seconds ("delete messages older than /
     * before this timestamp"), or {@code 0} when {@link Kind#ALL} is selected.
     */
    public int resolveCutoffBeforeSec(long nowSec) {
        if (kind == Kind.ALL) return 0;
        if (kind == Kind.EXACT_POINT || kind == Kind.EXACT_RANGE) {
            return Math.max(1, fromSec);
        }
        if (nowSec <= 0L) return 0;
        long cutoff = nowSec - (relativeAmount * relativeUnit.seconds);
        return cutoff <= 1L ? 1 : (int) Math.min(Integer.MAX_VALUE, cutoff);
    }

    /**
     * Resolves an inclusive lower-bound UNIX timestamp in seconds ("include messages on or after
     * this timestamp"), or {@code 0} when unbounded ({@link Kind#ALL}).
     */
    public int resolveMinDateSec(long nowSec) {
        if (kind == Kind.ALL) return 0;
        if (kind == Kind.EXACT_RANGE || kind == Kind.EXACT_POINT) {
            return Math.max(1, fromSec);
        }
        if (nowSec <= 0L) return 0;
        long cutoff = nowSec - (relativeAmount * relativeUnit.seconds);
        return cutoff <= 1L ? 1 : (int) Math.min(Integer.MAX_VALUE, cutoff);
    }

    /**
     * Resolves an inclusive upper-bound UNIX timestamp in seconds for {@link Kind#EXACT_RANGE},
     * or {@code 0} when unbounded on the upper side.
     */
    public int resolveMaxDateSec() {
        if (kind == Kind.EXACT_RANGE && toSec > 0) {
            return toSec;
        }
        return 0;
    }

    /**
     * Returns approximate duration in whole days for legacy metadata reporting (or {@code 0} when
     * {@link Kind#ALL}).
     */
    public int approxDurationDays(long nowSec) {
        if (kind == Kind.ALL) return 0;
        if (kind == Kind.RELATIVE) {
            long totalSec = relativeAmount * relativeUnit.seconds;
            return (int) Math.max(1L, Math.round(totalSec / 86_400.0));
        }
        if (kind == Kind.EXACT_RANGE && toSec >= fromSec) {
            return (int) Math.max(1L, Math.round((toSec - fromSec) / 86_400.0));
        }
        if (kind == Kind.EXACT_POINT && nowSec > fromSec) {
            return (int) Math.max(1L, Math.round((nowSec - fromSec) / 86_400.0));
        }
        return 0;
    }

    // =========================================================================
    // Pure-Java calendar & timestamp helpers
    // =========================================================================

    public static boolean isLeapYear(int year) {
        return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
    }

    public static int daysInMonth(int year, int month1Based) {
        switch (month1Based) {
            case 2:
                return isLeapYear(year) ? 29 : 28;
            case 4:
            case 6:
            case 9:
            case 11:
                return 30;
            default:
                return 31;
        }
    }

    public static int clampDay(int year, int month1Based, int day) {
        int maxDay = daysInMonth(year, Math.max(1, Math.min(12, month1Based)));
        return Math.max(1, Math.min(maxDay, day));
    }

    public static int clampTimestamp(int sec, int minSec, int maxSec) {
        int safeMin = Math.max(1, minSec);
        int safeMax = Math.max(safeMin, maxSec);
        return Math.max(safeMin, Math.min(safeMax, sec));
    }

    public static int toEpochSeconds(int year, int month1Based, int day, int hour24, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.MILLISECOND, 0);
        cal.set(Calendar.SECOND, 0);
        int safeMonth = Math.max(1, Math.min(12, month1Based));
        int safeDay = clampDay(year, safeMonth, day);
        cal.set(Calendar.YEAR, year);
        cal.set(Calendar.MONTH, safeMonth - 1);
        cal.set(Calendar.DAY_OF_MONTH, safeDay);
        cal.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour24)));
        cal.set(Calendar.MINUTE, Math.max(0, Math.min(59, minute)));
        long sec = cal.getTimeInMillis() / 1000L;
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, sec));
    }

    public static String formatDateTimeShort(int epochSec) {
        if (epochSec <= 0) return "";
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        return fmt.format(new Date(epochSec * 1000L));
    }

    public static String formatCompactEndpoint(int epochSec) {
        if (epochSec <= 0) return "";
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault());
        return fmt.format(new Date(epochSec * 1000L));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof UiTimeRangeSelection)) return false;
        UiTimeRangeSelection other = (UiTimeRangeSelection) o;
        return kind == other.kind
                && relativeAmount == other.relativeAmount
                && relativeUnit == other.relativeUnit
                && fromSec == other.fromSec
                && toSec == other.toSec;
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, relativeAmount, relativeUnit, fromSec, toSec);
    }
}
