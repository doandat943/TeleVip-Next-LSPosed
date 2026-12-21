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
    private static class FakeController {
        final int currentAccount;

        FakeController(int currentAccount) {
            this.currentAccount = currentAccount;
        }
    }

    @SuppressWarnings("unused")
    private static class FakeEmptyMediaRunnable {
        final byte a = 2;
        final long c;
        final ArrayList<Integer> d;

        FakeEmptyMediaRunnable(long dialogId, ArrayList<Integer> d) {
            this.c = dialogId;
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
        long dialogA = 123L;
        long dialogB = 456L;
        long secretA = 0x4000000000000001L;
        long secretB = 0x4000000000000002L;
        FakeController acc0 = new FakeController(0);
        FakeController acc1 = new FakeController(1);

        SecretMediaMarkViewed.addProtectedKeyForTest(0, dialogA, 42);
        SecretMediaMarkViewed.addProtectedKeyForTest(0, dialogA, 99);
        SecretMediaMarkViewed.addProtectedKeyForTest(0, secretA, -12);

        // All mids protected on matching (account, dialogId) -> skip entire cleanup
        ArrayList<Integer> allProtected = new ArrayList<>(Arrays.asList(42, 99));
        assertTrue(SecretMediaMarkViewed.filterProtectedMids(acc0, new Object[]{allProtected, dialogA}));
        assertTrue(allProtected.isEmpty());

        // Same mids on another dialog MUST NOT be protected
        ArrayList<Integer> otherDialog = new ArrayList<>(Arrays.asList(42, 99));
        assertFalse(SecretMediaMarkViewed.filterProtectedMids(acc0, new Object[]{otherDialog, dialogB}));
        assertEquals(Arrays.asList(42, 99), otherDialog);

        // Same mids on another account MUST NOT be protected
        ArrayList<Integer> otherAccount = new ArrayList<>(Arrays.asList(42, 99));
        assertFalse(SecretMediaMarkViewed.filterProtectedMids(acc1, new Object[]{otherAccount, dialogA}));
        assertEquals(Arrays.asList(42, 99), otherAccount);

        // Mixed list -> removes only protected mids and returns false (let remaining proceed)
        ArrayList<Integer> mixed = new ArrayList<>(Arrays.asList(42, 77, 99));
        assertFalse(SecretMediaMarkViewed.filterProtectedMids(acc0, new Object[]{mixed, dialogA}));
        assertEquals(Arrays.asList(77), mixed);

        // Missing dialogId -> never cross-match another dialog
        ArrayList<Integer> noDialog = new ArrayList<>(Arrays.asList(42));
        assertFalse(SecretMediaMarkViewed.filterProtectedMids(acc0, new Object[]{noDialog}));
        assertEquals(Arrays.asList(42), noDialog);

        // R8-extracted Runnable carrying dialogId (long) and mids (ArrayList) in instance fields
        ArrayList<Integer> runnableList = new ArrayList<>(Arrays.asList(42));
        FakeEmptyMediaRunnable runnable = new FakeEmptyMediaRunnable(dialogA, runnableList);
        assertTrue(SecretMediaMarkViewed.filterProtectedMids(runnable, new Object[0]));
        assertTrue(runnableList.isEmpty());

        // Negative Secret Chat msgId isolated per Secret Chat dialogId
        ArrayList<Integer> secretListA = new ArrayList<>(Arrays.asList(-12));
        assertTrue(SecretMediaMarkViewed.filterProtectedMids(new FakeEmptyMediaRunnable(secretA, secretListA), new Object[0]));
        assertTrue(secretListA.isEmpty());

        ArrayList<Integer> secretListB = new ArrayList<>(Arrays.asList(-12));
        assertFalse(SecretMediaMarkViewed.filterProtectedMids(new FakeEmptyMediaRunnable(secretB, secretListB), new Object[0]));
        assertEquals(Arrays.asList(-12), secretListB);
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
