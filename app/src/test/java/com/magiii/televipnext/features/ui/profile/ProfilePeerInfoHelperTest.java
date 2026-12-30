package com.magiii.televipnext.features.ui.profile;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ProfilePeerInfoHelperTest {

    @SuppressWarnings("unused")
    private static final class FakePhoto {
        int date;

        FakePhoto(int date) {
            this.date = date;
        }
    }

    @Test
    public void countryCodeToFlagEmojiHandlesIsoSpecialAndInvalidCodes() {
        assertEquals("\uD83C\uDDF7\uD83C\uDDFA", ProfilePeerInfoHelper.countryCodeToFlagEmoji("RU"));
        assertEquals("\uD83C\uDDF7\uD83C\uDDFA", ProfilePeerInfoHelper.countryCodeToFlagEmoji(" ru "));
        assertEquals("\uD83C\uDDFB\uD83C\uDDF3", ProfilePeerInfoHelper.countryCodeToFlagEmoji("VN"));
        assertEquals("\uD83D\uDC8E", ProfilePeerInfoHelper.countryCodeToFlagEmoji("FT"));
        assertEquals("\uD83D\uDEF0", ProfilePeerInfoHelper.countryCodeToFlagEmoji("XG"));
        assertEquals("\uD83C\uDF0D", ProfilePeerInfoHelper.countryCodeToFlagEmoji("XV"));
        assertNull(ProfilePeerInfoHelper.countryCodeToFlagEmoji("YL"));
        assertNull(ProfilePeerInfoHelper.countryCodeToFlagEmoji(""));
        assertNull(ProfilePeerInfoHelper.countryCodeToFlagEmoji("USA"));
        assertNull(ProfilePeerInfoHelper.countryCodeToFlagEmoji("12"));
        assertNull(ProfilePeerInfoHelper.countryCodeToFlagEmoji(null));
    }

    @Test
    public void formatCountryDisplayFormatsIsoAndSpecialCodesCleanly() {
        String ru = ProfilePeerInfoHelper.formatCountryDisplay("RU", Locale.ENGLISH, "Fragment", "Satellite", "Global");
        assertTrue(ru.startsWith("\uD83C\uDDF7\uD83C\uDDFA "));
        assertTrue(ru.contains("Russia"));

        assertEquals("\uD83D\uDC8E Fragment", ProfilePeerInfoHelper.formatCountryDisplay("ft", Locale.ENGLISH, "Fragment", "Satellite", "Global"));
        assertEquals("\uD83D\uDEF0 Satellite", ProfilePeerInfoHelper.formatCountryDisplay("XG", Locale.ENGLISH, "Fragment", "Satellite", "Global"));
        assertEquals("\uD83C\uDF0D Global", ProfilePeerInfoHelper.formatCountryDisplay("XV", Locale.ENGLISH, "Fragment", "Satellite", "Global"));
        String yl = ProfilePeerInfoHelper.formatCountryDisplay("YL", Locale.ENGLISH, "Fragment", "Satellite", "Global");
        assertFalse(yl.isEmpty());
        assertFalse(yl.startsWith("\uD83C"));
    }

    @Test
    public void parseAndFormatRegistrationMonthHandlesValidAndInvalidInputs() {
        long sec = ProfilePeerInfoHelper.parseRegistrationMonthEpochSec("04.2023");
        assertTrue(sec > 0L);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(sec * 1000L);
        assertEquals(2023, cal.get(Calendar.YEAR));
        assertEquals(Calendar.APRIL, cal.get(Calendar.MONTH));

        String formattedEn = ProfilePeerInfoHelper.formatRegistrationMonthJava(sec, Locale.ENGLISH);
        assertEquals("April 2023", formattedEn);

        assertEquals(-1L, ProfilePeerInfoHelper.parseRegistrationMonthEpochSec(null));
        assertEquals(-1L, ProfilePeerInfoHelper.parseRegistrationMonthEpochSec(""));
        assertEquals(-1L, ProfilePeerInfoHelper.parseRegistrationMonthEpochSec("13.2023"));
        assertEquals(-1L, ProfilePeerInfoHelper.parseRegistrationMonthEpochSec("00.2023"));
        assertEquals(-1L, ProfilePeerInfoHelper.parseRegistrationMonthEpochSec("04.2010"));
        assertEquals(-1L, ProfilePeerInfoHelper.parseRegistrationMonthEpochSec("bad.input"));
    }

    @Test
    public void injectedRowsShiftAndClearOnRowRemoval() {
        ShowProfileIdDc.InjectedRows rows = ShowProfileIdDc.buildSection(
                2, true, true, true, "\uD83C\uDDF7\uD83C\uDDFA Russia", "April 2023", false);
        assertTrue(rows != null && rows.hasAny());
        // HEADER=2, ID_DC=3, PEER_COUNTRY=4, PEER_REG_DATE=5, SHADOW=6
        assertEquals(5, rows.size());
        assertTrue(rows.contains(2));
        assertTrue(rows.contains(4));
        assertTrue(rows.contains(5));
        assertTrue(rows.contains(6));
        assertFalse(rows.contains(1));

        // Remove row at position 1 (before section) -> entire section shifts up by 1
        rows.onRowRemoved(1);
        assertEquals(1, rows.entries.get(0).position);
        assertEquals(2, rows.entries.get(1).position);
        assertEquals(3, rows.entries.get(2).position);
        assertEquals(4, rows.entries.get(3).position);
        assertEquals(5, rows.entries.get(4).position);

        // Remove row directly at position 3 (PEER_COUNTRY) -> removed, subsequent rows shift down
        rows.onRowRemoved(3);
        assertEquals(4, rows.size());
        assertEquals(ShowProfileIdDc.EntryKind.PEER_REG_DATE, rows.findByPosition(3).kind);
        assertEquals(ShowProfileIdDc.EntryKind.SHADOW, rows.findByPosition(4).kind);
    }

    @Test
    public void registrationMonthCacheRoundTripsValidatesAndEvictsBounded() {
        ProfilePeerInfoHelper.clearRegistrationMonthCacheForTest();
        try {
            ProfilePeerInfoHelper.recordRegistrationMonth(1001L, "04.2023");
            ProfilePeerInfoHelper.recordRegistrationMonth(1002L, " 11.2019 ");
            ProfilePeerInfoHelper.recordRegistrationMonth(777000L, "08.2013"); // service account ignored
            ProfilePeerInfoHelper.recordRegistrationMonth(1003L, "99.2023");   // invalid month ignored

            assertEquals("04.2023", ProfilePeerInfoHelper.getCachedRegistrationMonth(1001L));
            assertEquals("11.2019", ProfilePeerInfoHelper.getCachedRegistrationMonth(1002L));
            assertNull(ProfilePeerInfoHelper.getCachedRegistrationMonth(777000L));
            assertNull(ProfilePeerInfoHelper.getCachedRegistrationMonth(1003L));

            String serialized = ProfilePeerInfoHelper.serializeRegistrationMonths();
            ProfilePeerInfoHelper.clearRegistrationMonthCacheForTest();
            ProfilePeerInfoHelper.deserializeRegistrationMonths(serialized + ";bad;1004:00.2020;777000:08.2013");

            assertEquals(2, ProfilePeerInfoHelper.cachedRegistrationMonthCountForTest());
            assertEquals("04.2023", ProfilePeerInfoHelper.getCachedRegistrationMonth(1001L));
            assertEquals("11.2019", ProfilePeerInfoHelper.getCachedRegistrationMonth(1002L));

            // Bounded eviction keeps size <= MAX_CACHED_REG_MONTHS
            for (int i = 0; i < ProfilePeerInfoHelper.MAX_CACHED_REG_MONTHS + 25; i++) {
                ProfilePeerInfoHelper.recordRegistrationMonth(10_000L + i, "01.2024");
            }
            assertEquals(ProfilePeerInfoHelper.MAX_CACHED_REG_MONTHS,
                    ProfilePeerInfoHelper.cachedRegistrationMonthCountForTest());
            assertNull(ProfilePeerInfoHelper.getCachedRegistrationMonth(10_000L));
            assertEquals("01.2024", ProfilePeerInfoHelper.getCachedRegistrationMonth(
                    10_000L + ProfilePeerInfoHelper.MAX_CACHED_REG_MONTHS + 24));
        } finally {
            ProfilePeerInfoHelper.clearRegistrationMonthCacheForTest();
        }
    }

    @Test
    public void findEarliestPhotoEpochSecPicksMinimumValidPhotoAcrossSources() {
        long nowSec = 1793491200L; // 2026-11-01
        FakePhoto profilePhoto = new FakePhoto(1700000000);   // 2023-11-14
        FakePhoto fallbackPhoto = new FakePhoto(1680000000);  // 2023-03-28
        FakePhoto olderDialogPhoto = new FakePhoto(1600000000); // 2020-09-13
        FakePhoto invalidZero = new FakePhoto(0);
        FakePhoto invalidPreLaunch = new FakePhoto(1200000000); // 2008
        FakePhoto invalidFuture = new FakePhoto((int) (nowSec + 500_000L));

        long earliest = ProfilePeerInfoHelper.findEarliestPhotoEpochSec(
                Arrays.asList(invalidZero, invalidPreLaunch, olderDialogPhoto, invalidFuture),
                profilePhoto,
                fallbackPhoto,
                nowSec);
        assertEquals(1600000000L, earliest);

        long onlyProfileAndFallback = ProfilePeerInfoHelper.findEarliestPhotoEpochSec(
                null, profilePhoto, fallbackPhoto, nowSec);
        assertEquals(1680000000L, onlyProfileAndFallback);

        long noneValid = ProfilePeerInfoHelper.findEarliestPhotoEpochSec(
                Arrays.asList(invalidZero, invalidPreLaunch, invalidFuture), null, null, nowSec);
        assertEquals(0L, noneValid);
    }
}
