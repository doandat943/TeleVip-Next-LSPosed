package com.magiii.televipnext.features.messages.time;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java configuration and formatter for custom message timestamps (FR-054)
 * and independent timezone overrides (FR-055).
 */
public final class MessageTimeConfig {

    public static final int MAX_PATTERN_LENGTH = 40;
    public static final int MAX_TIMEZONE_LENGTH = 48;
    /** Minimum epoch millis (2000-01-01 UTC) treated as a wall-clock timestamp rather than a duration. */
    public static final long MIN_WALL_CLOCK_MILLIS = 946_684_800_000L;

    public static final String[] PRESET_PATTERNS = {
            "",
            "HH:mm",
            "HH:mm:ss",
            "hh:mm a",
            "hh:mm:ss a",
            "dd/MM HH:mm",
            "yyyy-MM-dd HH:mm"
    };

    public static final String[] PRESET_TIMEZONES = {
            "",
            "UTC",
            "Asia/Ho_Chi_Minh",
            "Asia/Shanghai",
            "Asia/Tokyo",
            "Europe/London",
            "Europe/Moscow",
            "America/New_York",
            "America/Los_Angeles"
    };

    public static final class State {
        public boolean enabled = false;
        public String pattern = "";
        public String timezoneId = "";
        public int calendarType = ConverterCalendar.CALENDAR_GREGORIAN;
        public boolean relativeTime = false;

        public State copy() {
            State c = new State();
            c.enabled = enabled;
            c.pattern = pattern != null ? pattern : "";
            c.timezoneId = timezoneId != null ? timezoneId : "";
            c.calendarType = sanitizeCalendarType(calendarType);
            c.relativeTime = relativeTime;
            return c;
        }

        public boolean hasCustomPattern() {
            return enabled && pattern != null && !pattern.trim().isEmpty();
        }

        public boolean hasSecondsInPattern() {
            return hasCustomPattern() && patternIncludesSeconds(pattern);
        }

        public boolean hasCustomTimezone() {
            return enabled && timezoneId != null && !timezoneId.trim().isEmpty();
        }

        public boolean hasCustomCalendar() {
            return enabled && sanitizeCalendarType(calendarType) != ConverterCalendar.CALENDAR_GREGORIAN;
        }

        public boolean hasRelativeTime() {
            return enabled && relativeTime;
        }

        public boolean isEffective() {
            return hasCustomPattern() || hasCustomTimezone() || hasCustomCalendar() || hasRelativeTime();
        }
    }

    /** Localized relative-time label provider (pure-Java injectable for JVM unit tests). */
    public interface RelativeLabels {
        String today();
        String yesterday();
        String daysAgo(int days);
        String weeksAgo(int weeks);
        String monthsAgo(int months);
        String yearsAgo(int years);
    }

    public static final RelativeLabels DEFAULT_ENGLISH_RELATIVE_LABELS = new RelativeLabels() {
        @Override public String today() { return "Today"; }
        @Override public String yesterday() { return "Yesterday"; }
        @Override public String daysAgo(int days) { return days == 1 ? "1 day ago" : (days + " days ago"); }
        @Override public String weeksAgo(int weeks) { return weeks == 1 ? "1 week ago" : (weeks + " weeks ago"); }
        @Override public String monthsAgo(int months) { return months == 1 ? "1 month ago" : (months + " months ago"); }
        @Override public String yearsAgo(int years) { return years == 1 ? "1 year ago" : (years + " years ago"); }
    };

    private static final JsonConfigStore<State> STORE = JsonConfigStore.builder(
                    State.class,
                    JsonConfigStore.configPrefsStorage(Keys.MessageTimeFormatData, Keys.MessageTimeFormat),
                    State::new)
            .copy(State::copy)
            .customParser(MessageTimeConfig::parseState)
            .customSerializer(MessageTimeConfig::serialize)
            .mirrorEnabled(State::isEffective)
            .build();

    private MessageTimeConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State getCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        if (state == null) return;
        State clean = state.copy();
        clean.pattern = sanitizePattern(clean.pattern);
        clean.timezoneId = sanitizeTimezoneId(clean.timezoneId);
        clean.calendarType = sanitizeCalendarType(clean.calendarType);
        STORE.save(clean);
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static void setTestStorage(JsonConfigStore.StorageAdapter storage) {
        STORE.setTestStorage(storage);
    }

    public static void resetForTests() {
        STORE.resetForTests();
    }

    public static boolean isEnabled() {
        return load().isEffective();
    }

    public static int sanitizeCalendarType(int type) {
        if (type < ConverterCalendar.CALENDAR_GREGORIAN || type > ConverterCalendar.CALENDAR_LUNISOLAR) {
            return ConverterCalendar.CALENDAR_GREGORIAN;
        }
        return type;
    }

    public static int getEffectiveCalendarType() {
        State s = load();
        if (s == null || !s.enabled) {
            return ConverterCalendar.CALENDAR_GREGORIAN;
        }
        return sanitizeCalendarType(s.calendarType);
    }

    public static TimeZone resolveTimeZone() {
        return resolveTimeZone(load());
    }

    private static final int MAX_CUSTOM_TZ_CACHE = 64;
    private static final Map<String, String> LOWERCASE_TZ_IDS = buildLowercaseTzMap();
    private static final ConcurrentHashMap<String, TimeZone> CUSTOM_TZ_CACHE = new ConcurrentHashMap<>();

    private static final class CachedSdf {
        final String key;
        final SimpleDateFormat sdf;

        CachedSdf(String key, SimpleDateFormat sdf) {
            this.key = key;
            this.sdf = sdf;
        }
    }

    private static final ThreadLocal<CachedSdf> SDF_CACHE = new ThreadLocal<>();

    private static Map<String, String> buildLowercaseTzMap() {
        String[] ids = TimeZone.getAvailableIDs();
        Map<String, String> map = new HashMap<>(ids.length * 2);
        for (String avail : ids) {
            if (avail != null) {
                map.putIfAbsent(avail.toLowerCase(Locale.US), avail);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    public static TimeZone resolveTimeZone(State state) {
        if (state == null || !state.hasCustomTimezone()) {
            return TimeZone.getDefault();
        }
        String raw = state.timezoneId != null ? state.timezoneId.trim() : "";
        TimeZone cached = CUSTOM_TZ_CACHE.get(raw);
        if (cached != null) {
            return cached;
        }
        TimeZone parsed = parseTimeZoneId(raw);
        if (parsed != null) {
            if (CUSTOM_TZ_CACHE.size() >= MAX_CUSTOM_TZ_CACHE) {
                CUSTOM_TZ_CACHE.clear();
            }
            CUSTOM_TZ_CACHE.putIfAbsent(raw, parsed);
            return parsed;
        }
        return TimeZone.getDefault();
    }

    /**
     * Parses an IANA zone ID (e.g. {@code "Asia/Ho_Chi_Minh"}) or {@code UTC+7}/{@code GMT-5} offset.
     * Returns {@code null} when the input does not match a known timezone.
     */
    public static TimeZone parseTimeZoneId(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_TIMEZONE_LENGTH) {
            return null;
        }
        String normalized = trimmed;
        if (normalized.regionMatches(true, 0, "UTC+", 0, 4)) {
            normalized = "GMT+" + normalized.substring(4);
        } else if (normalized.regionMatches(true, 0, "UTC-", 0, 4)) {
            normalized = "GMT-" + normalized.substring(4);
        } else if ("UTC".equalsIgnoreCase(normalized)) {
            return TimeZone.getTimeZone("UTC");
        }
        if (normalized.startsWith("GMT+") || normalized.startsWith("GMT-")) {
            TimeZone tz = TimeZone.getTimeZone(normalized);
            if (!"GMT".equals(tz.getID()) || normalized.equals("GMT+0") || normalized.equals("GMT-0")
                    || normalized.equals("GMT+00:00") || normalized.equals("GMT-00:00")) {
                return tz;
            }
            return null;
        }
        String canonical = LOWERCASE_TZ_IDS.get(normalized.toLowerCase(Locale.US));
        return canonical != null ? TimeZone.getTimeZone(canonical) : null;
    }

    public static boolean isValidPattern(String pattern) {
        if (pattern == null) return true;
        String trimmed = pattern.trim();
        if (trimmed.isEmpty()) return true;
        if (trimmed.length() > MAX_PATTERN_LENGTH) return false;
        try {
            new SimpleDateFormat(trimmed, Locale.US).format(new Date(0L));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String sanitizePattern(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || !isValidPattern(trimmed)) return "";
        return trimmed;
    }

    public static String sanitizeTimezoneId(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        TimeZone tz = parseTimeZoneId(trimmed);
        return tz != null ? tz.getID() : "";
    }

    public static boolean patternIncludesSeconds(String pattern) {
        return patternContainsUnquoted(pattern, "s");
    }

    public static boolean patternIncludesDate(String pattern) {
        return patternContainsUnquoted(pattern, "yMdDwWFEu");
    }

    public static boolean patternUses12Hour(String pattern) {
        return patternContainsUnquoted(pattern, "hKa");
    }

    private static boolean patternContainsUnquoted(String pattern, String symbols) {
        if (pattern == null || pattern.isEmpty()) return false;
        boolean inQuote = false;
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '\'') {
                inQuote = !inQuote;
            } else if (!inQuote && symbols.indexOf(c) >= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves the pure time-of-day pattern (without date fields) for app-wide {@code TIME_ONLY}
     * surfaces (Chat List, Last Seen, Call History, Calendar date+time).
     * When the user chose a time-only custom pattern, it is used verbatim; when the user chose a
     * date+time pattern (e.g. {@code dd/MM HH:mm:ss}), its 12h/24h style and seconds preference
     * are preserved without duplicating the date.
     */
    public static String resolveAppTimePattern(State state, boolean is24HourDevice) {
        if (state == null || !state.hasCustomPattern()) {
            return is24HourDevice ? "HH:mm" : "hh:mm a";
        }
        String pat = state.pattern.trim();
        if (!patternIncludesDate(pat)) {
            return pat;
        }
        String extracted = extractTimeFormatSpan(pat);
        if (extracted != null) {
            return extracted;
        }
        boolean is12 = patternUses12Hour(pat);
        boolean sec = patternIncludesSeconds(pat);
        if (is12) {
            return sec ? "hh:mm:ss a" : "hh:mm a";
        }
        return sec ? "HH:mm:ss" : "HH:mm";
    }

    private static String extractTimeFormatSpan(String pattern) {
        if (pattern == null || pattern.isEmpty()) return null;
        int first = -1;
        int last = -1;
        boolean inQuote = false;
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '\'') {
                inQuote = !inQuote;
            } else if (!inQuote && "HhKkmsSazZX".indexOf(c) >= 0) {
                if (first < 0) first = i;
                last = i;
            }
        }
        if (first < 0) return null;
        String span = pattern.substring(first, last + 1).trim();
        if (span.isEmpty() || patternIncludesDate(span) || !isValidPattern(span)) {
            return null;
        }
        return span;
    }

    /**
     * Formats an app-wide {@code TIME_ONLY} timestamp (in millis) using {@link #resolveAppTimePattern}
     * and {@link #resolveTimeZone(State)}. Returns {@code null} when neither custom pattern nor
     * custom timezone is active.
     */
    public static String formatTimeOnlyMillis(
            State state, long millis, boolean is24HourDevice, Locale locale) {
        if (state == null || (!state.hasCustomPattern() && !state.hasCustomTimezone())) return null;
        if (millis < MIN_WALL_CLOCK_MILLIS) return null;
        return formatMillisWithPattern(
                resolveAppTimePattern(state, is24HourDevice), resolveTimeZone(state), millis, locale);
    }

    /** Formats a time-of-day component unconditionally (used when rendering custom calendar date+time). */
    public static String formatAppTimeMillisUnconditional(
            State state, long millis, boolean is24HourDevice, Locale locale) {
        if (millis < MIN_WALL_CLOCK_MILLIS) return null;
        return formatMillisWithPattern(
                resolveAppTimePattern(state, is24HourDevice), resolveTimeZone(state), millis, locale);
    }

    /**
     * Formats a timestamp relative to {@code nowMillis} in the active display timezone:
     * <ul>
     *     <li>Same calendar day: {@code "Today 09:28"} (or {@code "Today"} when {@code includeTimeForRecent} is false)</li>
     *     <li>Previous calendar day: {@code "Yesterday 09:28"} (or {@code "Yesterday"})</li>
     *     <li>2–6 days ago: {@code "3 days ago"}</li>
     *     <li>7–29 days ago: {@code "1 week ago"} – {@code "4 weeks ago"}</li>
     *     <li>30–364 days ago: {@code "1 month ago"} – {@code "12 months ago"}</li>
     *     <li>365+ days ago: {@code "1 year ago"}+</li>
     * </ul>
     * Returns {@code null} for future timestamps (e.g. scheduled messages or clock skew) so callers
     * fall back to an absolute timestamp cleanly.
     */
    public static String formatRelativeMillis(
            State state,
            long millis,
            long nowMillis,
            boolean is24HourDevice,
            Locale locale,
            boolean includeTimeForRecent,
            RelativeLabels labels) {
        if (state == null || !state.hasRelativeTime() || millis < MIN_WALL_CLOCK_MILLIS) {
            return null;
        }
        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        TimeZone tz = resolveTimeZone(state);
        int dayDelta = computeCalendarDayDelta(nowMillis, millis, tz, safeLocale);
        if (dayDelta < 0) {
            return null;
        }
        RelativeLabels safeLabels = labels != null ? labels : DEFAULT_ENGLISH_RELATIVE_LABELS;
        if (dayDelta == 0) {
            String today = safeTrim(safeLabels.today(), "Today");
            if (!includeTimeForRecent) return today;
            String time = formatAppTimeMillisUnconditional(state, millis, is24HourDevice, safeLocale);
            return time != null && !time.isEmpty() ? (today + " " + time) : today;
        }
        if (dayDelta == 1) {
            String yesterday = safeTrim(safeLabels.yesterday(), "Yesterday");
            if (!includeTimeForRecent) return yesterday;
            String time = formatAppTimeMillisUnconditional(state, millis, is24HourDevice, safeLocale);
            return time != null && !time.isEmpty() ? (yesterday + " " + time) : yesterday;
        }
        if (dayDelta < 7) {
            return safeTrim(safeLabels.daysAgo(dayDelta), dayDelta + " days ago");
        }
        if (dayDelta < 30) {
            int weeks = Math.max(1, dayDelta / 7);
            return safeTrim(safeLabels.weeksAgo(weeks), weeks == 1 ? "1 week ago" : (weeks + " weeks ago"));
        }
        if (dayDelta < 365) {
            int months = Math.max(1, dayDelta / 30);
            return safeTrim(safeLabels.monthsAgo(months), months == 1 ? "1 month ago" : (months + " months ago"));
        }
        int years = Math.max(1, dayDelta / 365);
        return safeTrim(safeLabels.yearsAgo(years), years == 1 ? "1 year ago" : (years + " years ago"));
    }

    /**
     * Formats a message-bubble timestamp (seconds) honoring relative-time mode first when enabled,
     * falling back to custom pattern / timezone formatting for future or non-relative timestamps.
     */
    public static String formatMessageBubbleEpochSeconds(
            State state,
            long epochSeconds,
            long nowMillis,
            boolean is24HourDevice,
            Locale locale,
            RelativeLabels labels) {
        if (state == null || epochSeconds <= 0L || epochSeconds >= 0x7ffffff0L) return null;
        if (state.hasRelativeTime()) {
            String rel = formatRelativeMillis(
                    state, epochSeconds * 1000L, nowMillis, is24HourDevice, locale, true, labels);
            if (rel != null && !rel.isEmpty()) {
                return rel;
            }
        }
        return formatEpochSeconds(state, epochSeconds, is24HourDevice, locale);
    }

    static int computeCalendarDayDelta(long nowMillis, long targetMillis, TimeZone tz, Locale locale) {
        TimeZone safeTz = tz != null ? tz : TimeZone.getDefault();
        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        Calendar nowCal = Calendar.getInstance(safeTz, safeLocale);
        nowCal.setTimeInMillis(nowMillis);
        resetToNoon(nowCal);

        Calendar targetCal = Calendar.getInstance(safeTz, safeLocale);
        targetCal.setTimeInMillis(targetMillis);
        resetToNoon(targetCal);

        long diffMs = nowCal.getTimeInMillis() - targetCal.getTimeInMillis();
        return (int) Math.round(diffMs / 86_400_000d);
    }

    private static void resetToNoon(Calendar cal) {
        cal.set(Calendar.HOUR_OF_DAY, 12);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
    }

    private static String safeTrim(String val, String fallback) {
        if (val == null) return fallback;
        String t = val.trim();
        return t.isEmpty() ? fallback : t;
    }

    /**
     * Formats a message-bubble epoch timestamp (in seconds) according to {@code state}, respecting
     * the full custom pattern (including date tokens when configured) and timezone override.
     */
    public static String formatEpochSeconds(
            State state, long epochSeconds, boolean is24HourDevice, Locale locale) {
        if (state == null || (!state.hasCustomPattern() && !state.hasCustomTimezone())) return null;
        if (epochSeconds <= 0L || epochSeconds >= 0x7ffffff0L) return null;
        String pat = state.hasCustomPattern()
                ? state.pattern.trim()
                : (is24HourDevice ? "HH:mm" : "hh:mm a");
        return formatMillisWithPattern(pat, resolveTimeZone(state), epochSeconds * 1000L, locale);
    }

    private static String formatMillisWithPattern(
            String pattern, TimeZone tz, long millis, Locale locale) {
        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        TimeZone safeTz = tz != null ? tz : TimeZone.getDefault();
        try {
            String key = pattern + "|" + safeLocale.toLanguageTag() + "|" + safeTz.getID();
            CachedSdf cached = SDF_CACHE.get();
            SimpleDateFormat sdf;
            if (cached != null && cached.key.equals(key)) {
                sdf = cached.sdf;
                if (!safeTz.equals(sdf.getTimeZone())) {
                    sdf.setTimeZone(safeTz);
                }
            } else {
                sdf = new SimpleDateFormat(pattern, safeLocale);
                sdf.setTimeZone(safeTz);
                SDF_CACHE.set(new CachedSdf(key, sdf));
            }
            return sdf.format(new Date(millis));
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String formatSummaryLabel(State state, String offLabel, String systemTzLabel) {
        return formatSummaryLabel(state, offLabel, systemTzLabel, null, null);
    }

    public static String formatSummaryLabel(
            State state, String offLabel, String systemTzLabel, String calendarLabel) {
        return formatSummaryLabel(state, offLabel, systemTzLabel, calendarLabel, null);
    }

    public static String formatSummaryLabel(
            State state, String offLabel, String systemTzLabel, String calendarLabel, String relativeLabel) {
        if (state == null || !state.isEffective()) {
            return offLabel;
        }
        StringBuilder sb = new StringBuilder();
        if (state.hasRelativeTime()) {
            sb.append(relativeLabel != null && !relativeLabel.trim().isEmpty() ? relativeLabel.trim() : "Relative");
        }
        if (state.hasCustomPattern()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(state.pattern.trim());
        }
        if (state.hasCustomTimezone()) {
            if (sb.length() > 0) sb.append(" · ");
            String tz = state.timezoneId.trim();
            int slash = tz.lastIndexOf('/');
            sb.append(slash >= 0 ? tz.substring(slash + 1).replace('_', ' ') : tz);
        }
        if (state.hasCustomCalendar() && calendarLabel != null && !calendarLabel.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(calendarLabel);
        }
        return sb.length() > 0 ? sb.toString() : systemTzLabel;
    }

    public static String serialize(State state) {
        State s = state != null ? state : new State();
        JsonObject obj = new JsonObject();
        obj.addProperty("enabled", s.enabled);
        obj.addProperty("pattern", sanitizePattern(s.pattern));
        obj.addProperty("timezoneId", sanitizeTimezoneId(s.timezoneId));
        obj.addProperty("calendarType", sanitizeCalendarType(s.calendarType));
        obj.addProperty("relativeTime", s.relativeTime);
        return obj.toString();
    }

    public static State deserialize(String raw) {
        return parseState(raw);
    }

    private static State parseState(String raw) {
        State s = new State();
        JsonObject obj = JsonConfigStore.parseObject(raw);
        if (obj == null) return s;
        s.enabled = JsonConfigStore.optBool(obj, "enabled", false);
        s.pattern = sanitizePattern(JsonConfigStore.optString(obj, "pattern", ""));
        s.timezoneId = sanitizeTimezoneId(JsonConfigStore.optString(obj, "timezoneId", ""));
        s.calendarType = sanitizeCalendarType(JsonConfigStore.optInt(obj, "calendarType", ConverterCalendar.CALENDAR_GREGORIAN));
        s.relativeTime = JsonConfigStore.optBool(obj, "relativeTime", false);
        return s;
    }
}
