package com.magiii.televipnext.features.media;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SecretMediaMarkViewedTest {

    @SuppressWarnings("unused")
    private static class FakeEmptyMediaRunnable {
        final byte a = 2;
        final ArrayList<Integer> d;

        FakeEmptyMediaRunnable(ArrayList<Integer> d) {
            this.d = d;
        }
    }

    @Before
    public void setUp() {
        SecretMediaMarkViewed.resetStateForTest();
    }

    @Test
    public void encryptedDialogDetectionMatchesTelegramBitmask() {
        assertTrue(SecretMediaMarkViewed.isEncryptedDialog(0x4000000000000001L));
        assertTrue(SecretMediaMarkViewed.isEncryptedDialog(0x4000000012345678L));
        assertFalse(SecretMediaMarkViewed.isEncryptedDialog(123456789L));
        assertFalse(SecretMediaMarkViewed.isEncryptedDialog(-1001234567890L));
        assertFalse(SecretMediaMarkViewed.isEncryptedDialog(0L));
    }

    @Test
    public void eligibilityChecksIncomingMediaTtlTrackedAndViewedState() {
        long userDialog = 123456L;
        long secretDialog = 0x4000000000000042L;

        // Incoming cloud secret media with TTL -> eligible
        assertTrue(SecretMediaMarkViewed.isEligibleForMarkViewed(
                userDialog, 100, 0L, false, false, true, false, false));

        // Incoming cloud secret media whose TTL was already cleared in RAM but tracked -> eligible
        assertTrue(SecretMediaMarkViewed.isEligibleForMarkViewed(
                userDialog, 100, 0L, false, false, false, true, false));

        // Outgoing -> never eligible
        assertFalse(SecretMediaMarkViewed.isEligibleForMarkViewed(
                userDialog, 100, 0L, true, false, true, true, false));

        // Already expired (empty media) -> never eligible
        assertFalse(SecretMediaMarkViewed.isEligibleForMarkViewed(
                userDialog, 100, 0L, false, true, true, true, false));

        // Already marked viewed -> hidden
        assertFalse(SecretMediaMarkViewed.isEligibleForMarkViewed(
                userDialog, 100, 0L, false, false, true, true, true));

        // Normal non-secret media -> not eligible
        assertFalse(SecretMediaMarkViewed.isEligibleForMarkViewed(
                userDialog, 100, 0L, false, false, false, false, false));

        // Secret chat requires non-zero randomId
        assertTrue(SecretMediaMarkViewed.isEligibleForMarkViewed(
                secretDialog, -55, 987654321L, false, false, true, false, false));
        assertFalse(SecretMediaMarkViewed.isEligibleForMarkViewed(
                secretDialog, -55, 0L, false, false, true, false, false));
    }

    @Test
    public void filterProtectedMidsHandlesArgListsAndMergedRunnables() {
        SecretMediaMarkViewed.addProtectedMidForTest(42);
        SecretMediaMarkViewed.addProtectedMidForTest(99);

        // All mids protected -> returns true (skip entire cleanup)
        ArrayList<Integer> allProtected = new ArrayList<>(Arrays.asList(42, 99));
        assertTrue(SecretMediaMarkViewed.filterProtectedMids(null, new Object[]{allProtected, 123L}));
        assertTrue(allProtected.isEmpty());

        // Mixed list -> removes only protected mids and returns false (let remaining proceed)
        ArrayList<Integer> mixed = new ArrayList<>(Arrays.asList(42, 77, 99));
        assertFalse(SecretMediaMarkViewed.filterProtectedMids(null, new Object[]{mixed, 123L}));
        assertEquals(Arrays.asList(77), mixed);

        // R8-extracted Runnable carrying ArrayList in an instance field
        ArrayList<Integer> runnableList = new ArrayList<>(Arrays.asList(42));
        FakeEmptyMediaRunnable runnable = new FakeEmptyMediaRunnable(runnableList);
        assertTrue(SecretMediaMarkViewed.filterProtectedMids(runnable, new Object[0]));
        assertTrue(runnableList.isEmpty());
    }

    @Test
    public void trackedAndMarkedStateTransitionsAndKeyParsing() {
        assertFalse(SecretMediaMarkViewed.isTrackedSecretMedia(0, 123L, 50));
        SecretMediaMarkViewed.trackSecretMedia(0, 123L, 50);
        assertTrue(SecretMediaMarkViewed.isTrackedSecretMedia(0, 123L, 50));
        assertFalse(SecretMediaMarkViewed.isTrackedSecretMedia(1, 123L, 50));

        assertFalse(SecretMediaMarkViewed.isMarkedViewed(0, 123L, 50));
        SecretMediaMarkViewed.recordMarkedViewed(0, 123L, 50);
        assertTrue(SecretMediaMarkViewed.isMarkedViewed(0, 123L, 50));

        assertEquals(Integer.valueOf(50), SecretMediaMarkViewed.parseMsgIdFromKey("0:123:50"));
        assertEquals(Integer.valueOf(-55), SecretMediaMarkViewed.parseMsgIdFromKey("0:4611686018427387970:-55"));
        assertNull(SecretMediaMarkViewed.parseMsgIdFromKey("invalid"));
    }

    @Test
    public void confirmationDialogRequiresLiveActivity() {
        assertTrue(SecretMediaMarkViewed.canShowConfirmationDialog(true, false, false));
        assertFalse(SecretMediaMarkViewed.canShowConfirmationDialog(false, false, false));
        assertFalse(SecretMediaMarkViewed.canShowConfirmationDialog(true, true, false));
        assertFalse(SecretMediaMarkViewed.canShowConfirmationDialog(true, false, true));
        assertFalse(SecretMediaMarkViewed.canShowConfirmationDialog(true, true, true));
    }
}
