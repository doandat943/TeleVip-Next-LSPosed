package com.magiii.televipnext.features.messages;

import com.magiii.televipnext.core.calendar.CalendarDate;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.features.ui.profile.ShowProfileIdDc;
import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.Test;

import java.util.Calendar;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;

public class Wave5UiCalendarTimeTest {

    @Test
    public void lunisolarCalendarConvertsTet2026Accurately() {
        // 2026-02-17 UTC noon -> Lunar 2026-01-01 (Tết Bính Ngọ)
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"), Locale.US);
        cal.set(2026, Calendar.FEBRUARY, 17, 12, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        CalendarDate cd = ConverterCalendar.toCalendar(cal.getTimeInMillis(), ConverterCalendar.CALENDAR_LUNISOLAR);
        assertNotNull(cd);
        assertEquals(2026, cd.getYear());
        assertEquals(1, cd.getMonth());
        assertEquals(1, cd.getDay());
        assertFalse(cd.isLeapMonth());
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
        assertEquals("09:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, false, Locale.US));

        st.pattern = "";
        assertEquals("09:00:00", MessageTimeConfig.formatEpochSeconds(st, epochSec, true, Locale.US));
    }

    @Test
    public void messageTimeModifierFindsTrailingTimeStartCleanly() {
        assertEquals(0, MessageTimeModifier.findTrailingTimeStart("14:25"));
        assertEquals(7, MessageTimeModifier.findTrailingTimeStart("edited 14:25"));
        assertEquals(7, MessageTimeModifier.findTrailingTimeStart("edited 2:25 PM"));
        assertEquals(-1, MessageTimeModifier.findTrailingTimeStart("no time here"));
    }

    @Test
    public void profileIdPositionRespectsTopPreference() {
        assertEquals(2, ShowProfileIdDc.resolveInsertPosition(true, 2, 4, 6, 7));
        assertEquals(5, ShowProfileIdDc.resolveInsertPosition(false, 2, 4, 6, 7));
        assertEquals(7, ShowProfileIdDc.resolveInsertPosition(false, -1, -1, 6, 7));
    }

    @Test
    public void bottomBarConfigChatsFirstMarksCustomized() {
        BottomBarTabsConfig.Config def = new BottomBarTabsConfig.Config(0, 0, false, false, false, false);
        assertFalse(def.isCustomized());
        BottomBarTabsConfig.Config chatsFirst = new BottomBarTabsConfig.Config(0, 0, false, true, false, false);
        assertTrue(chatsFirst.isCustomized());
    }

    @Test
    public void factoryResetKeySetIncludesWave5SettingsAndExcludesPersonalVaultKeys() {
        Set<String> resetKeys = SettingsBackupCodec.getAllSettingsResetKeys();
        assertTrue(resetKeys.contains(Keys.CustomMessageTimeFormat));
        assertTrue(resetKeys.contains(Keys.MessageTimeFormatData));
        assertTrue(resetKeys.contains(Keys.ProfileIdAtTop));
        assertTrue(resetKeys.contains(Keys.HideStoryCameraFab));
        assertTrue(resetKeys.contains(Keys.BottomTabsChatsFirst));
        assertFalse(resetKeys.contains(Keys.MessageBookmarksData));
    }
}
