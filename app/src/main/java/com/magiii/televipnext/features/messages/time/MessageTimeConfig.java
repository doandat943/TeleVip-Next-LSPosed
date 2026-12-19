package com.magiii.televipnext.features.messages.time;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.text.SimpleDateFormat;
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

        public State copy() {
            State c = new State();
            c.enabled = enabled;
            c.pattern = pattern != null ? pattern : "";
            c.timezoneId = timezoneId != null ? timezoneId : "";
            c.calendarType = sanitizeCalendarType(calendarType);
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

        public boolean isEffective() {
            return hasCustomPattern() || hasCustomTimezone() || hasCustomCalendar();
        }
    }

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
        if (pattern == null || pattern.isEmpty()) return false;
        boolean inQuote = false;
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '\'') {
                inQuote = !inQuote;
            } else if (!inQuote && c == 's') {
                return true;
            }
        }
        return false;
    }

    /**
     * Formats an epoch timestamp (in seconds) according to {@code state}, respecting custom
     * pattern and timezone override.
     */
    public static String formatEpochSeconds(
            State state, long epochSeconds, Locale locale) {
        if (state == null || (!state.hasCustomPattern() && !state.hasCustomTimezone())) return null;
        if (epochSeconds <= 0L || epochSeconds >= 0x7ffffff0L) return null;
        String pat = state.hasCustomPattern() ? state.pattern.trim() : "HH:mm";
        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        TimeZone tz = resolveTimeZone(state);
        try {
            String key = pat + "|" + safeLocale.toLanguageTag() + "|" + tz.getID();
            CachedSdf cached = SDF_CACHE.get();
            SimpleDateFormat sdf;
            if (cached != null && cached.key.equals(key)) {
                sdf = cached.sdf;
                if (!tz.equals(sdf.getTimeZone())) {
                    sdf.setTimeZone(tz);
                }
            } else {
                sdf = new SimpleDateFormat(pat, safeLocale);
                sdf.setTimeZone(tz);
                SDF_CACHE.set(new CachedSdf(key, sdf));
            }
            return sdf.format(new Date(epochSeconds * 1000L));
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String formatSummaryLabel(State state, String offLabel, String systemTzLabel) {
        return formatSummaryLabel(state, offLabel, systemTzLabel, null);
    }

    public static String formatSummaryLabel(
            State state, String offLabel, String systemTzLabel, String calendarLabel) {
        if (state == null || !state.isEffective()) {
            return offLabel;
        }
        StringBuilder sb = new StringBuilder();
        if (state.hasCustomPattern()) {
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
        return s;
    }
}
