package com.magiii.televipnext.ui;

import android.app.PendingIntent;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RestartTrampolineActivityTest {

    @Test
    public void hyperOsRestartUsesLongerHandoffDelay() {
        assertTrue(RestartTrampolineActivity.isHyperOsOrMiui("Xiaomi", "Redmi"));
        assertTrue(RestartTrampolineActivity.isHyperOsOrMiui("Xiaomi", "POCO"));
        assertFalse(RestartTrampolineActivity.isHyperOsOrMiui("Google", "google"));
        assertTrue(RestartTrampolineActivity.resolveKillDelayMs("Xiaomi", "Redmi")
                > RestartTrampolineActivity.resolveKillDelayMs("Google", "Pixel"));
    }

    @Test
    public void backupAlarmLookupFlagsMatchCreatedPendingIntentKeyFlags() {
        // Matches AOSP PendingIntentController.getIntentSenderWithFeature stripping.
        int strippedMask = ~(PendingIntent.FLAG_NO_CREATE
                | PendingIntent.FLAG_CANCEL_CURRENT
                | PendingIntent.FLAG_UPDATE_CURRENT);
        assertEquals(
                RestartTrampolineActivity.backupAlarmCreateFlags() & strippedMask,
                RestartTrampolineActivity.backupAlarmLookupFlags() & strippedMask);
        assertTrue((RestartTrampolineActivity.legacyBackupAlarmLookupFlags() & PendingIntent.FLAG_ONE_SHOT) != 0);
    }

    @Test
    public void restartDebounceBlocksRapidDoubleTapAndAllowsAfterCooldown() {
        RestartTrampolineActivity.resetRestartSlotForTests();
        assertTrue(RestartTrampolineActivity.tryAcquireRestartSlot(0L));
        assertFalse(RestartTrampolineActivity.tryAcquireRestartSlot(500L));
        assertFalse(RestartTrampolineActivity.tryAcquireRestartSlot(2499L));
        assertTrue(RestartTrampolineActivity.tryAcquireRestartSlot(2500L));
        assertFalse(RestartTrampolineActivity.tryAcquireRestartSlot(3000L));
        RestartTrampolineActivity.resetRestartSlotForTests();
        assertTrue(RestartTrampolineActivity.tryAcquireRestartSlot(3000L));
    }
}
