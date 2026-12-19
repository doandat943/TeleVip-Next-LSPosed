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
        assertEquals("09:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, Locale.US));

        st.pattern = "";
        assertEquals("09:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, Locale.US));

        st.pattern = "HH:mm:ss";
        assertEquals("09:00:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, Locale.US));
        assertTrue(st.hasSecondsInPattern());
        assertTrue(MessageTimeConfig.patternIncludesSeconds("hh:mm:ss a"));
        assertTrue(MessageTimeConfig.patternIncludesSeconds("dd/MM HH:mm:ss"));
        assertFalse(MessageTimeConfig.patternIncludesSeconds("HH:mm"));
        assertFalse(MessageTimeConfig.patternIncludesSeconds("'sec' HH:mm"));
    }

    @Test
    public void messageTimeModifierFindsTrailingTimeStartCleanly() {
        assertEquals(0, MessageTimeModifier.findTrailingTimeStart("14:25"));
        assertEquals(7, MessageTimeModifier.findTrailingTimeStart("edited 14:25"));
        assertEquals(7, MessageTimeModifier.findTrailingTimeStart("edited 2:25 PM"));
        assertEquals(-1, MessageTimeModifier.findTrailingTimeStart("no time here"));
    }

    @Test
    public void hijriDateTimePatternAndCachedTimeZonesBehaveAccurately() {
        assertEquals("HH:mm", HijriDate.resolveTimePattern(true, false));
        assertEquals("HH:mm:ss", HijriDate.resolveTimePattern(true, true));
        assertEquals("hh:mm a", HijriDate.resolveTimePattern(false, false));
        assertEquals("hh:mm:ss a", HijriDate.resolveTimePattern(false, true));

        MessageTimeConfig.State st = new MessageTimeConfig.State();
        st.enabled = true;
        st.pattern = "HH:mm";
        st.timezoneId = "Asia/Tokyo";
        long epochSec = 1767225600L; // 2026-01-01 00:00:00 UTC
        assertEquals("09:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, Locale.US));
        assertEquals("09:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, Locale.US));

        st.timezoneId = "UTC";
        assertEquals("UTC", MessageTimeConfig.resolveTimeZone(st).getID());
        assertEquals("00:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, Locale.US));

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
        assertNull(MessageTimeConfig.formatEpochSeconds(st, 1767225600L, Locale.US));

        MessageTimeConfig.State parsed = MessageTimeConfig.deserialize(MessageTimeConfig.serialize(st));
        assertTrue(parsed.enabled);
        assertEquals(ConverterCalendar.CALENDAR_PERSIAN, parsed.calendarType);
        assertEquals("Solar Hijri", MessageTimeConfig.formatSummaryLabel(parsed, "Off", "Default", "Solar Hijri"));

        parsed.pattern = "HH:mm";
        assertEquals("HH:mm · Solar Hijri", MessageTimeConfig.formatSummaryLabel(parsed, "Off", "Default", "Solar Hijri"));
        assertEquals(ConverterCalendar.CALENDAR_GREGORIAN, MessageTimeConfig.sanitizeCalendarType(99));
        assertEquals(ConverterCalendar.CALENDAR_GREGORIAN, MessageTimeConfig.sanitizeCalendarType(-1));
    }
}
