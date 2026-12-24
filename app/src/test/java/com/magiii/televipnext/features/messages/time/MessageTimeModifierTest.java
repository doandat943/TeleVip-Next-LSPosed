package com.magiii.televipnext.features.messages.time;

import com.magiii.televipnext.core.calendar.ConverterCalendar;

import org.junit.Test;

import java.util.Locale;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MessageTimeModifierTest {

    @Test
    public void negativeAndZeroPendingIdsAreSuppressedAndTrackedForRefresh() {
        // Pending local outgoing message (-2100000001) must NOT display as "ID -2100000001"
        assertFalse(MessageTimeModifier.shouldDisplayMessageId(true, -2100000001, false));
        assertTrue(MessageTimeModifier.isPendingMessageId(true, -2100000001, false));

        // Zero placeholder ID is also suppressed and tracked
        assertFalse(MessageTimeModifier.shouldDisplayMessageId(true, 0, false));
        assertTrue(MessageTimeModifier.isPendingMessageId(true, 0, false));

        // Confirmed positive server ID displays and is no longer pending
        assertTrue(MessageTimeModifier.shouldDisplayMessageId(true, 7076, false));
        assertFalse(MessageTimeModifier.isPendingMessageId(true, 7076, false));

        // Disabled toggle suppresses both display and pending tracking
        assertFalse(MessageTimeModifier.shouldDisplayMessageId(false, 7076, false));
        assertFalse(MessageTimeModifier.isPendingMessageId(false, -2100000001, false));

        // Deleted flag takes precedence over ID display and pending tracking
        assertFalse(MessageTimeModifier.shouldDisplayMessageId(true, 7076, true));
        assertFalse(MessageTimeModifier.isPendingMessageId(true, -2100000001, true));
    }

    @Test
    public void idempotentPrefixHelpersDetectExactRepeatedAndMissingPrefixes() {
        assertTrue(MessageTimeModifier.hasMatchingPrefixSegment("ID 7076 ", "ID 7076 "));
        assertFalse(MessageTimeModifier.hasMatchingPrefixSegment("ID 7077 ", "ID 7076 "));
        assertFalse(MessageTimeModifier.hasMatchingPrefixSegment(null, "ID 7076 "));

        assertTrue(MessageTimeModifier.startsWithPrefixText("ID 7076 12:34", "ID 7076 "));
        assertTrue(MessageTimeModifier.startsWithPrefixText("deleted ID 7076 12:34", "deleted "));
        assertFalse(MessageTimeModifier.startsWithPrefixText("12:34", "ID 7076 "));
        assertFalse(MessageTimeModifier.startsWithPrefixText("ID", "ID 7076 "));
        assertFalse(MessageTimeModifier.startsWithPrefixText(null, "deleted "));
        assertFalse(MessageTimeModifier.startsWithPrefixText("12:34", ""));
    }

    @Test
    public void messageTimeConfigValidatesPatternsAndTimezones() {
        assertTrue(MessageTimeConfig.isValidPattern(""));
        assertTrue(MessageTimeConfig.isValidPattern("HH:mm:ss"));
        assertTrue(MessageTimeConfig.isValidPattern("dd/MM HH:mm"));
        assertFalse(MessageTimeConfig.isValidPattern("invalid pattern %Q"));

        TimeZone utcPlus7 = MessageTimeConfig.parseTimeZoneId("UTC+7");
        assertNotNull(utcPlus7);
        assertEquals(7 * 3600 * 1000, utcPlus7.getRawOffset());

        TimeZone tokyo = MessageTimeConfig.parseTimeZoneId("Asia/Tokyo");
        assertNotNull(tokyo);
        assertEquals("Asia/Tokyo", tokyo.getID());

        assertNull(MessageTimeConfig.parseTimeZoneId("Mars/Olympus_Mons"));
    }

    @Test
    public void messageTimeConfigFormatsTimestampWithOverrideTimezone() {
        MessageTimeConfig.State st = new MessageTimeConfig.State();
        st.enabled = true;
        st.pattern = "HH:mm";
        st.timezoneId = "Asia/Tokyo"; // UTC+9

        // 2026-01-01 00:00:00 UTC -> 09:00 in Asia/Tokyo
        long epochSec = 1767225600L;
        assertEquals("09:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, true, Locale.US));

        st.pattern = "";
        assertEquals("09:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, true, Locale.US));
        assertEquals("09:00 AM", MessageTimeConfig.formatEpochSeconds(st, epochSec, false, Locale.US));

        st.pattern = "HH:mm:ss";
        assertEquals("09:00:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, true, Locale.US));
        assertTrue(st.hasSecondsInPattern());
        assertTrue(MessageTimeConfig.patternIncludesSeconds("hh:mm:ss a"));
        assertTrue(MessageTimeConfig.patternIncludesSeconds("dd/MM HH:mm:ss"));
        assertFalse(MessageTimeConfig.patternIncludesSeconds("HH:mm"));
        assertFalse(MessageTimeConfig.patternIncludesSeconds("'sec' HH:mm"));
        assertTrue(MessageTimeConfig.patternIncludesDate("dd/MM HH:mm"));
        assertFalse(MessageTimeConfig.patternIncludesDate("HH:mm:ss"));
        assertFalse(MessageTimeConfig.patternIncludesDate("'day' HH:mm"));
    }

    @Test
    public void messageTimeModifierFindsTrailingTimeStartCleanly() {
        assertEquals(0, MessageTimeModifier.findTrailingTimeStart("14:25"));
        assertEquals(7, MessageTimeModifier.findTrailingTimeStart("edited 14:25"));
        assertEquals(7, MessageTimeModifier.findTrailingTimeStart("edited 2:25 PM"));
        assertEquals(-1, MessageTimeModifier.findTrailingTimeStart("no time here"));
    }

    @Test
    public void unifiedDateTimeFormatterHandlesTimeOnlyTimezoneCalendarAndGuards() {
        MessageTimeConfig.State st = new MessageTimeConfig.State();
        st.enabled = true;
        st.pattern = "HH:mm:ss";
        st.timezoneId = "Asia/Tokyo";
        long epochMs = 1767225600_000L; // 2026-01-01 00:00:00 UTC -> 09:00:00 Tokyo

        // App-wide TIME_ONLY formatting honors both pattern (24h+seconds) and timezone even on 12h phone
        assertEquals("09:00:00",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "12:00 AM", false, Locale.US));
        // Narrow no-break space before AM/PM (Android 14+ ICU) is recognized as TIME_ONLY
        assertEquals("09:00:00",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "12:00\u202FAM", false, Locale.US));

        // Date+time pattern strips date on TIME_ONLY slots while preserving exact time format
        st.pattern = "dd/MM H:mm:ss";
        assertEquals("9:00:00",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "00:00", true, Locale.US));
        st.pattern = "yyyy-MM-dd HH.mm";
        assertEquals("09.00",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "00:00", true, Locale.US));
        st.pattern = "HH'h'mm dd/MM";
        assertEquals("09h00",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "00:00", true, Locale.US));
        st.pattern = "dd/MM h:mm a";
        assertEquals("9:00 AM",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "00:00", true, Locale.US));

        // Message bubble still receives the full date+time pattern
        assertEquals("01/01 9:00 AM",
                MessageTimeConfig.formatEpochSeconds(st, epochMs / 1000L, true, Locale.US));

        // Timezone-only respects device 12h/24h setting
        st.pattern = "";
        assertEquals("09:00",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "00:00", true, Locale.US));
        assertEquals("09:00 AM",
                DateTimeFormatHooks.formatAppTimestamp(st, epochMs, "12:00 AM", false, Locale.US));

        // Durations (< year 2000) are never rewritten
        assertNull(DateTimeFormatHooks.formatAppTimestamp(st, 5_000L, "00:05", true, Locale.US));

        // Calendar-only mode leaves TIME_ONLY untouched
        MessageTimeConfig.State calOnly = new MessageTimeConfig.State();
        calOnly.enabled = true;
        calOnly.calendarType = ConverterCalendar.CALENDAR_PERSIAN;
        assertNull(DateTimeFormatHooks.formatAppTimestamp(calOnly, epochMs, "12:00", true, Locale.US));

        // Timezone cache updates accurately
        st.timezoneId = "UTC";
        assertEquals("UTC", MessageTimeConfig.resolveTimeZone(st).getID());
        assertEquals("00:00", MessageTimeConfig.formatEpochSeconds(st, epochMs / 1000L, true, Locale.US));

        st.timezoneId = "Invalid/Zone";
        assertEquals(TimeZone.getDefault(), MessageTimeConfig.resolveTimeZone(st));
    }

    @Test
    public void messageTimeConfigCalendarTypeRoundTripsAndSummarizes() {
        MessageTimeConfig.State st = new MessageTimeConfig.State();
        assertFalse(st.hasCustomCalendar());
        assertFalse(st.isEffective());

        st.enabled = true;
        st.calendarType = ConverterCalendar.CALENDAR_PERSIAN;
        assertTrue(st.hasCustomCalendar());
        assertTrue(st.isEffective());
        assertNull(MessageTimeConfig.formatEpochSeconds(st, 1767225600L, true, Locale.US));

        MessageTimeConfig.State parsed = MessageTimeConfig.deserialize(MessageTimeConfig.serialize(st));
        assertTrue(parsed.enabled);
        assertEquals(ConverterCalendar.CALENDAR_PERSIAN, parsed.calendarType);
        assertEquals("Solar Hijri", MessageTimeConfig.formatSummaryLabel(parsed, "Off", "Default", "Solar Hijri"));

        parsed.pattern = "HH:mm";
        assertEquals("HH:mm · Solar Hijri", MessageTimeConfig.formatSummaryLabel(parsed, "Off", "Default", "Solar Hijri"));
        assertEquals(ConverterCalendar.CALENDAR_GREGORIAN, MessageTimeConfig.sanitizeCalendarType(99));
        assertEquals(ConverterCalendar.CALENDAR_GREGORIAN, MessageTimeConfig.sanitizeCalendarType(-1));
    }

    @Test
    public void relativeTimeFormatsAllBucketsHonorsTimezoneAndAvoidsTimeOnlyDuplication() {
        MessageTimeConfig.State st = new MessageTimeConfig.State();
        assertFalse(st.hasRelativeTime());
        assertFalse(st.isEffective());

        st.enabled = true;
        st.relativeTime = true;
        st.timezoneId = "UTC";
        assertTrue(st.hasRelativeTime());
        assertTrue(st.isEffective());

        // Fixed reference: 2026-06-15 14:30:00 UTC
        long nowMs = 1781533800_000L;
        long today0928Ms = nowMs - (5L * 3600 + 2L * 60) * 1000L; // 2026-06-15 09:28:00 UTC
        long yesterday2355Ms = nowMs - (14L * 3600 + 35L * 60) * 1000L; // 2026-06-14 23:55:00 UTC (<24h but previous calendar day!)
        long threeDaysAgoMs = nowMs - 3L * 86_400_000L;
        long twoWeeksAgoMs = nowMs - 16L * 86_400_000L;
        long threeMonthsAgoMs = nowMs - 95L * 86_400_000L;
        long twoYearsAgoMs = nowMs - 740L * 86_400_000L;
        long futureTomorrowMs = nowMs + 86_400_000L;

        // Message bubbles include time-of-day for Today & Yesterday, and clean relative labels for older dates
        assertEquals("Today 09:28", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, today0928Ms / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        assertEquals("Yesterday 23:55", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, yesterday2355Ms / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        assertEquals("3 days ago", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, threeDaysAgoMs / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        assertEquals("2 weeks ago", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, twoWeeksAgoMs / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        assertEquals("3 months ago", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, threeMonthsAgoMs / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        assertEquals("2 years ago", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, twoYearsAgoMs / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));

        // Future timestamp (scheduled message) falls back cleanly to absolute clock instead of negative relative text
        assertEquals("14:30", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, futureTomorrowMs / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));

        // Time-of-day pattern (seconds / 12h) composes cleanly with relative time
        st.pattern = "hh:mm:ss a";
        assertEquals("Today 09:28:00 AM", MessageTimeConfig.formatMessageBubbleEpochSeconds(
                st, today0928Ms / 1000L, nowMs, true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        st.pattern = "";

        // App-wide FastDateFormat: TIME_ONLY stays time-only (so "last seen today at 09:28" never duplicates "Today")
        assertEquals("09:28", DateTimeFormatHooks.formatAppTimestamp(
                st, today0928Ms, nowMs, "09:28", true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        // Date-only formats (DAY_MONTH, DAY_MONTH_YEAR, NUMERIC_DATE) use compact relative labels
        assertEquals("Yesterday", DateTimeFormatHooks.formatAppTimestamp(
                st, yesterday2355Ms, nowMs, "Jun 14", true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        assertEquals("3 days ago", DateTimeFormatHooks.formatAppTimestamp(
                st, threeDaysAgoMs, nowMs, "Jun 12", true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        assertEquals("2 years ago", DateTimeFormatHooks.formatAppTimestamp(
                st, twoYearsAgoMs, nowMs, "05.06.24", true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));
        // Full date+time format includes clock time for Today / Yesterday
        assertEquals("Today 09:28", DateTimeFormatHooks.formatAppTimestamp(
                st, today0928Ms, nowMs, "Jun 15, 2026 09:28", true, Locale.US, MessageTimeConfig.DEFAULT_ENGLISH_RELATIVE_LABELS));

        // Serialization round-trip + summary label
        MessageTimeConfig.State parsed = MessageTimeConfig.deserialize(MessageTimeConfig.serialize(st));
        assertTrue(parsed.enabled);
        assertTrue(parsed.relativeTime);
        assertEquals("Relative · UTC", MessageTimeConfig.formatSummaryLabel(
                parsed, "Off", "Default", null, "Relative"));
    }
}
