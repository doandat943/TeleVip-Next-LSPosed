package com.magiii.televipnext.features.ui.profile;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class EditOnlineTextViewTest {

    @Test
    public void decideStatusResolutionHandlesAllUserStatusVariants() {
        long now = 1_796_480_000L;

        // Explicit offline with valid was_online timestamp formats via formatDateOnline
        assertEquals(EditOnlineTextView.STATUS_USE_DATE_ONLINE,
                EditOnlineTextView.decideStatusResolution("TL_userStatusOffline", (int) (now - 300), now));
        assertEquals(EditOnlineTextView.STATUS_USE_OFFLINE_FALLBACK,
                EditOnlineTextView.decideStatusResolution("TL_userStatusOffline", 0, now));

        // Expired online status falls through to formatDateOnline; active online uses offline fallback
        assertEquals(EditOnlineTextView.STATUS_USE_DATE_ONLINE,
                EditOnlineTextView.decideStatusResolution("TL_userStatusOnline", (int) (now - 60), now));
        assertEquals(EditOnlineTextView.STATUS_USE_OFFLINE_FALLBACK,
                EditOnlineTextView.decideStatusResolution("TL_userStatusOnline", (int) (now + 300), now));

        // Privacy-bucketed statuses delegate to LocaleController.formatUserStatus
        assertEquals(EditOnlineTextView.STATUS_USE_FORMAT_USER_STATUS,
                EditOnlineTextView.decideStatusResolution("TL_userStatusRecently", 0, now));
        assertEquals(EditOnlineTextView.STATUS_USE_FORMAT_USER_STATUS,
                EditOnlineTextView.decideStatusResolution("TL_userStatusLastWeek", 0, now));
        assertEquals(EditOnlineTextView.STATUS_USE_FORMAT_USER_STATUS,
                EditOnlineTextView.decideStatusResolution("TL_userStatusLastMonth", 0, now));
        assertEquals(EditOnlineTextView.STATUS_USE_FORMAT_USER_STATUS,
                EditOnlineTextView.decideStatusResolution("TL_userStatusEmpty", 0, now));

        // Null / unknown status falls back safely
        assertEquals(EditOnlineTextView.STATUS_USE_OFFLINE_FALLBACK,
                EditOnlineTextView.decideStatusResolution(null, 0, now));
        assertEquals(EditOnlineTextView.STATUS_USE_OFFLINE_FALLBACK,
                EditOnlineTextView.decideStatusResolution("", 0, now));
        assertEquals(EditOnlineTextView.STATUS_USE_OFFLINE_FALLBACK,
                EditOnlineTextView.decideStatusResolution("TL_userStatusUnknown", 0, now));
    }

    @Test
    public void recordedOfflineTimestampResolvesPerAccountAndRejectsFutureValues() {
        EditOnlineTextView.clearRecordedOfflineTimestampsForTest();
        try {
            long now = 1_796_480_000L;
            assertEquals(0, EditOnlineTextView.resolveRecordedOfflineEpoch(0, now));

            EditOnlineTextView.recordOfflineTimestamp(0, (int) (now - 120));
            EditOnlineTextView.recordOfflineTimestamp(1, (int) (now + 600));
            EditOnlineTextView.recordOfflineTimestamp(2, 0);

            assertEquals((int) (now - 120), EditOnlineTextView.resolveRecordedOfflineEpoch(0, now));
            // Recording a more recent valid offline epoch updates the stored value cleanly
            EditOnlineTextView.recordOfflineTimestamp(0, (int) (now - 30));
            assertEquals((int) (now - 30), EditOnlineTextView.resolveRecordedOfflineEpoch(0, now));
            // Zero/negative epochs never erase a valid recorded timestamp
            EditOnlineTextView.recordOfflineTimestamp(0, 0);
            EditOnlineTextView.recordOfflineTimestamp(0, -1);
            assertEquals((int) (now - 30), EditOnlineTextView.resolveRecordedOfflineEpoch(0, now));
            assertEquals(0, EditOnlineTextView.resolveRecordedOfflineEpoch(1, now));
            assertEquals(0, EditOnlineTextView.resolveRecordedOfflineEpoch(2, now));
        } finally {
            EditOnlineTextView.clearRecordedOfflineTimestampsForTest();
        }
    }

    @Test
    public void observedLastSeenStoreEnforcesMonotonicityFreshnessWindowsAndServiceExclusions() {
        ObservedLastSeenStore.clearForTest();
        try {
            long now = 1_796_480_000L;
            long uid = 123_456_789L;

            // Service IDs and invalid timestamps are ignored
            ObservedLastSeenStore.record(777000L, (int) (now - 10), ObservedLastSeenStore.SOURCE_MESSAGE, now);
            ObservedLastSeenStore.record(42777L, (int) (now - 10), ObservedLastSeenStore.SOURCE_MESSAGE, now);
            ObservedLastSeenStore.record(uid, (int) (now + 300), ObservedLastSeenStore.SOURCE_ONLINE, now);
            ObservedLastSeenStore.record(uid, 0, ObservedLastSeenStore.SOURCE_ONLINE, now);
            assertEquals(0, ObservedLastSeenStore.sizeForTest());

            // Monotonic update: newer timestamp wins, older timestamp is ignored
            int firstTs = (int) (now - 3600);
            int newerTs = (int) (now - 120);
            int olderTs = (int) (now - 7200);
            ObservedLastSeenStore.record(uid, firstTs, ObservedLastSeenStore.SOURCE_TYPING, now);
            ObservedLastSeenStore.record(uid, olderTs, ObservedLastSeenStore.SOURCE_MESSAGE, now);
            assertEquals(firstTs, ObservedLastSeenStore.getObservedEpochForStatus(
                    uid, ObservedLastSeenStore.EXPIRES_RECENTLY, now));

            ObservedLastSeenStore.record(uid, newerTs, ObservedLastSeenStore.SOURCE_MESSAGE, now);
            assertEquals(newerTs, ObservedLastSeenStore.getObservedEpochForStatus(
                    uid, ObservedLastSeenStore.EXPIRES_RECENTLY, now));
            assertEquals(newerTs, ObservedLastSeenStore.getObservedEpochForStatus(
                    uid, ObservedLastSeenStore.EXPIRES_RECENTLY_BY_ME, now));

            // Positive exact server timestamps and Invisible (-1) are never overridden
            assertEquals(0, ObservedLastSeenStore.getObservedEpochForStatus(uid, (int) (now - 60), now));
            assertEquals(0, ObservedLastSeenStore.getObservedEpochForStatus(
                    uid, ObservedLastSeenStore.EXPIRES_INVISIBLE, now));

            // Freshness window per Telegram server bucket: 5-day-old observation rejected for Recently (3d),
            // accepted for LastWeek (7d), LastMonth (30d), and Empty (0)
            long uidOld = 987_654_321L;
            int fiveDaysAgo = (int) (now - 5L * 86_400L);
            ObservedLastSeenStore.record(uidOld, fiveDaysAgo, ObservedLastSeenStore.SOURCE_OFFLINE, now);
            assertEquals(0, ObservedLastSeenStore.getObservedEpochForStatus(
                    uidOld, ObservedLastSeenStore.EXPIRES_RECENTLY, now));
            assertEquals(fiveDaysAgo, ObservedLastSeenStore.getObservedEpochForStatus(
                    uidOld, ObservedLastSeenStore.EXPIRES_LAST_WEEK, now));
            assertEquals(fiveDaysAgo, ObservedLastSeenStore.getObservedEpochForStatus(
                    uidOld, ObservedLastSeenStore.EXPIRES_LAST_MONTH, now));
            assertEquals(fiveDaysAgo, ObservedLastSeenStore.getObservedEpochForStatus(uidOld, 0, now));

            // Round-trip serialization skips malformed chunks and preserves valid records
            String serialized = ObservedLastSeenStore.serialize(now);
            ObservedLastSeenStore.clearForTest();
            ObservedLastSeenStore.deserializeIntoStore(serialized + ";bad:entry;999:notanint:1", now);
            assertEquals(newerTs, ObservedLastSeenStore.getObservedEpochForStatus(
                    uid, ObservedLastSeenStore.EXPIRES_RECENTLY, now));
            assertEquals(fiveDaysAgo, ObservedLastSeenStore.getObservedEpochForStatus(
                    uidOld, ObservedLastSeenStore.EXPIRES_LAST_WEEK, now));
        } finally {
            ObservedLastSeenStore.clearForTest();
        }
    }

    @Test
    public void observedLastSeenStoreEvictsOldestBeyondCapAndFormatsInlineLabel() {
        ObservedLastSeenStore.clearForTest();
        try {
            long now = 1_796_480_000L;
            int base = (int) (now - 10_000);
            for (int i = 1; i <= ObservedLastSeenStore.MAX_ENTRIES + 25; i++) {
                ObservedLastSeenStore.record(100_000L + i, base + i, ObservedLastSeenStore.SOURCE_MESSAGE, now);
            }
            assertEquals(ObservedLastSeenStore.MAX_ENTRIES, ObservedLastSeenStore.sizeForTest());
            // Oldest entry (100_001) evicted; newest entry retained
            assertEquals(0, ObservedLastSeenStore.getObservedEpochForStatus(100_001L, 0, now));
            assertEquals(base + ObservedLastSeenStore.MAX_ENTRIES + 25,
                    ObservedLastSeenStore.getObservedEpochForStatus(
                            100_000L + ObservedLastSeenStore.MAX_ENTRIES + 25, 0, now));

            assertEquals("last seen at 18:10 (~)", EditOnlineTextView.formatObservedInline("last seen at 18:10"));
            assertEquals(null, EditOnlineTextView.formatObservedInline(""));
            assertEquals(null, EditOnlineTextView.formatObservedInline(null));
        } finally {
            ObservedLastSeenStore.clearForTest();
        }
    }

    @Test
    public void shouldRewriteProfileStatusSkipsNullOrEmptyInitialStatusToAvoidMidCreateViewNeedLayout() {
        org.junit.Assert.assertFalse(EditOnlineTextView.shouldRewriteProfileStatus(null, "last seen recently"));
        org.junit.Assert.assertFalse(EditOnlineTextView.shouldRewriteProfileStatus("", "last seen recently"));
        org.junit.Assert.assertFalse(EditOnlineTextView.shouldRewriteProfileStatus("online", null));
        org.junit.Assert.assertFalse(EditOnlineTextView.shouldRewriteProfileStatus("online", ""));
        org.junit.Assert.assertFalse(EditOnlineTextView.shouldRewriteProfileStatus("last seen recently", "last seen recently"));
        org.junit.Assert.assertTrue(EditOnlineTextView.shouldRewriteProfileStatus("online", "last seen recently"));
    }
}
