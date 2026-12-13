package com.magiii.televipnext.features.messages.time;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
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
}
