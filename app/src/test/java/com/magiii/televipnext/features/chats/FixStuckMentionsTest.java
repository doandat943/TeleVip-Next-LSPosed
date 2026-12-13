package com.magiii.televipnext.features.chats;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FixStuckMentionsTest {

    @Test
    public void staleMentionsAndReactionsHonorEnableGhostUnreadAndCooldown() {
        long now = 1_000_000L;

        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(false, false, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleReactions(false, false, 0, 2, 0L, now));

        // Ghost Mode blocks read acknowledgements
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, true, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleReactions(true, true, 0, 2, 0L, now));

        // Unread messages remain -> don't clear
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 3, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleReactions(true, false, 3, 2, 0L, now));

        // Counter is 0 -> nothing to clear
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 0, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleReactions(true, false, 0, 0, 0L, now));

        // Inside cooldown window -> throttled
        long recent = now - FixStuckMentions.CLEAR_COOLDOWN_MS + 1000L;
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 1, recent, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleReactions(true, false, 0, 1, recent, now));

        // Valid first clear & expired cooldown
        assertTrue(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 1, 0L, now));
        assertTrue(FixStuckMentions.shouldAutoClearStaleReactions(true, false, 0, 2, 0L, now));
        long expired = now - FixStuckMentions.CLEAR_COOLDOWN_MS;
        assertTrue(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 1, expired, now));
        assertTrue(FixStuckMentions.shouldAutoClearStaleReactions(true, false, 0, 4, expired, now));
    }

    @Test
    public void fixStuckMentionsHonorsGhostModeUnreadCountAndCooldown() {
        long now = 100_000L;
        assertTrue(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(false, false, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, true, 0, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 3, 2, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 0, 0L, now));
        assertFalse(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 2, now - 5_000L, now));
        assertTrue(FixStuckMentions.shouldAutoClearStaleMentions(true, false, 0, 2, now - 35_000L, now));
    }
}
