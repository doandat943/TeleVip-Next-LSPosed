package com.magiii.televipnext.features.messages.edits;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class EditHistorySyntheticSuppressionTest {

    @Before
    @After
    public void resetSuppressions() {
        EditHistory.clearSyntheticEditSuppressionsForTest();
    }

    @Test
    public void suppressesOnlyMatchingTargetWithinTtlWindow() {
        long t0 = 1_000_000L;
        EditHistory.suppressSyntheticEditAt(0, -100123456L, 42, t0);

        // Suppressed within 15s window (both processUpdateArray and putMessages hooks fire)
        assertTrue(EditHistory.isSyntheticEditSuppressedAt(0, -100123456L, 42, t0));
        assertTrue(EditHistory.isSyntheticEditSuppressedAt(0, -100123456L, 42, t0 + 14_999L));
        assertTrue(EditHistory.isSyntheticEditSuppressedAt(0, -100123456L, 42, t0 + 15_000L));

        // Unrelated account, dialog, or message ID is unaffected
        assertFalse(EditHistory.isSyntheticEditSuppressedAt(1, -100123456L, 42, t0 + 100L));
        assertFalse(EditHistory.isSyntheticEditSuppressedAt(0, -100999999L, 42, t0 + 100L));
        assertFalse(EditHistory.isSyntheticEditSuppressedAt(0, -100123456L, 43, t0 + 100L));

        // Expires cleanly after TTL so real future user edits are still captured
        assertFalse(EditHistory.isSyntheticEditSuppressedAt(0, -100123456L, 42, t0 + 15_001L));
    }

    @Test
    public void ignoresInvalidDialogOrMessageIds() {
        long t0 = 2_000_000L;
        EditHistory.suppressSyntheticEditAt(0, 0L, 42, t0);
        EditHistory.suppressSyntheticEditAt(0, -100123456L, 0, t0);
        EditHistory.suppressSyntheticEditAt(0, -100123456L, -5, t0);

        assertFalse(EditHistory.isSyntheticEditSuppressedAt(0, 0L, 42, t0));
        assertFalse(EditHistory.isSyntheticEditSuppressedAt(0, -100123456L, 0, t0));
        assertFalse(EditHistory.isSyntheticEditSuppressedAt(0, -100123456L, -5, t0));
    }
}
