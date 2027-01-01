package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LocalReadWatermarkTest {

    private ConfigItem savedPrivate;
    private ConfigItem savedGroups;
    private ConfigItem savedChannel;

    @Before
    public void saveState() {
        savedPrivate = ConfigManager.hideSeenPrivateChat;
        savedGroups = ConfigManager.hideSeenGroups;
        savedChannel = ConfigManager.hideSeenChannel;
        LocalReadWatermark.clearCacheForTest();
        GhostConfig.invalidateCache();
    }

    @After
    public void resetState() {
        ConfigManager.hideSeenPrivateChat = savedPrivate;
        ConfigManager.hideSeenGroups = savedGroups;
        ConfigManager.hideSeenChannel = savedChannel;
        LocalReadWatermark.clearCacheForTest();
        GhostConfig.invalidateCache();
    }

    private static void setHideSeenFlags(boolean priv, boolean groups, boolean channels) {
        ConfigManager.hideSeenPrivateChat = new ConfigItem(ConfigItem.SWITCH, "p", priv, null);
        ConfigManager.hideSeenGroups = new ConfigItem(ConfigItem.SWITCH, "g", groups, null);
        ConfigManager.hideSeenChannel = new ConfigItem(ConfigItem.SWITCH, "c", channels, null);
    }

    @Test
    public void scopeMatchingSeparatesPrivateAndChannelAndIgnoresEncrypted() {
        long privateUser = 123456L;
        long groupOrChannel = -1001234567890L;
        long encrypted = (1L << 62) | 42L;

        setHideSeenFlags(true, false, false);
        assertTrue(LocalReadWatermark.isDialogScopeHidden(0, privateUser));
        assertFalse(LocalReadWatermark.isDialogScopeHidden(0, groupOrChannel));

        setHideSeenFlags(false, false, true);
        assertFalse(LocalReadWatermark.isDialogScopeHidden(0, privateUser));
        assertTrue(LocalReadWatermark.isDialogScopeHidden(0, groupOrChannel));

        setHideSeenFlags(true, true, true);
        assertTrue(LocalReadWatermark.isDialogScopeHidden(0, privateUser));
        assertTrue(LocalReadWatermark.isDialogScopeHidden(0, groupOrChannel));

        setHideSeenFlags(false, false, false);
        assertFalse(LocalReadWatermark.isDialogScopeHidden(0, privateUser));
        assertFalse(LocalReadWatermark.isDialogScopeHidden(0, groupOrChannel));

        setHideSeenFlags(true, true, true);
        assertFalse(LocalReadWatermark.isDialogScopeHidden(0, encrypted));
        assertFalse(LocalReadWatermark.isDialogScopeHidden(0, 0L));
    }

    @Test
    public void reconcilePreservesReadPositionAndClearsUnreadWhenNoNewMessages() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;

        // Server still thinks user stopped at 950 with 50 unread, top_message is 1000
        LocalReadWatermark.DialogReconcileResult res = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1000, 50, 0, 0, 0, true, Boolean.FALSE, -1);

        assertTrue(res.modified);
        assertFalse(res.pruned);
        assertFalse(res.needsAsyncUnreadRefinement);
        assertEquals(1000, res.newReadInboxMaxId);
        assertEquals(0, res.newUnreadCount);
        assertEquals(1000, wm.readMaxId);
    }

    @Test
    public void reconcileClampsNewUnreadAndRequestsAsyncRefinementWhenNewMessagesArrive() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;

        // 3 new incoming messages arrived (1001, 1002, 1003); server reports read=950, unread=53
        LocalReadWatermark.DialogReconcileResult res = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1003, 53, 0, 0, 0, true, Boolean.FALSE, -1);

        assertTrue(res.modified);
        assertFalse(res.pruned);
        assertTrue(res.needsAsyncUnreadRefinement);
        assertEquals(1000, res.newReadInboxMaxId);
        assertEquals(3, res.newUnreadCount);
    }

    @Test
    public void reconcileUsesExactResponseCountOrCachedSqlCountWithoutAsyncRefinement() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;

        // Exact count directly from channelDifferenceTooLong messages slice
        LocalReadWatermark.DialogReconcileResult fromResp = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1005, 55, 0, 0, 0, true, Boolean.FALSE, 2);
        assertTrue(fromResp.modified);
        assertFalse(fromResp.needsAsyncUnreadRefinement);
        assertEquals(1000, fromResp.newReadInboxMaxId);
        assertEquals(2, fromResp.newUnreadCount);

        // Exact count from cached SQLite locallyReadCount (50 read in (950, 1000])
        wm.cachedServerReadId = 950;
        wm.cachedReadMaxId = 1000;
        wm.cachedLocallyReadCount = 50;
        LocalReadWatermark.DialogReconcileResult fromCache = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1005, 53, 0, 0, 0, true, Boolean.FALSE, -1);
        assertTrue(fromCache.modified);
        assertFalse(fromCache.needsAsyncUnreadRefinement);
        assertEquals(1000, fromCache.newReadInboxMaxId);
        assertEquals(3, fromCache.newUnreadCount);
    }

    @Test
    public void reconcileAllowsZeroUnreadWhenOnlyNewTopMessageIsOutgoing() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;
        wm.cachedServerReadId = 950;
        wm.cachedReadMaxId = 1000;
        wm.cachedLocallyReadCount = 50;

        // Top message 1001 is outgoing (sent from another device), all 50 incoming were read locally
        LocalReadWatermark.DialogReconcileResult res = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1001, 50, 0, 0, 0, true, Boolean.TRUE, -1);
        assertTrue(res.modified);
        assertEquals(1000, res.newReadInboxMaxId);
        assertEquals(0, res.newUnreadCount);
    }

    @Test
    public void reconcilePrunesOnlyOnRawServerSyncNotOnStoragePut() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;

        // Storage put seeing already-patched read_inbox_max_id == 1000 MUST NOT prune watermark
        LocalReadWatermark.DialogReconcileResult storagePut = LocalReadWatermark.reconcileDialogState(
                wm, 1000, 1000, 0, 0, 0, 0, false, null, -1);
        assertFalse(storagePut.modified);
        assertFalse(storagePut.pruned);
        assertEquals(1000, wm.readMaxId);

        // Raw server RPC returning read_inbox_max_id >= 1000 DOES prune watermark
        LocalReadWatermark.DialogReconcileResult rawServer = LocalReadWatermark.reconcileDialogState(
                wm, 1000, 1005, 5, 0, 0, 0, true, null, -1);
        assertFalse(rawServer.modified);
        assertTrue(rawServer.pruned);
        assertEquals(0, wm.readMaxId);
        assertEquals(1000, rawServer.newReadInboxMaxId);
        assertEquals(5, rawServer.newUnreadCount);
    }

    @Test
    public void reconcileClearsMentionsReactionsAndPollVotesUpToClearedWatermark() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;
        wm.clearedMentionsAtId = 1000;
        wm.clearedReactionsAtId = 1000;
        wm.clearedPollVotesAtId = 1000;

        LocalReadWatermark.DialogReconcileResult res = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1000, 50, 2, 3, 1, true, Boolean.FALSE, -1);
        assertTrue(res.modified);
        assertEquals(0, res.newUnreadMentions);
        assertEquals(0, res.newUnreadReactions);
        assertEquals(0, res.newUnreadPollVotes);
        assertEquals(2, wm.clearedMentionsCount);
        assertEquals(3, wm.clearedReactionsCount);
        assertEquals(1, wm.clearedPollVotesCount);

        // Once a newer normal message 1005 arrives: already-cleared mention (2), reaction (3),
        // and poll-vote (1) counts all remain suppressed; 1 genuinely new item each shows 1.
        LocalReadWatermark.DialogReconcileResult newerNoNewSubCounters = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1005, 55, 2, 3, 1, true, Boolean.FALSE, 5);
        assertEquals(0, newerNoNewSubCounters.newUnreadMentions);
        assertEquals(0, newerNoNewSubCounters.newUnreadReactions);
        assertEquals(0, newerNoNewSubCounters.newUnreadPollVotes);

        LocalReadWatermark.DialogReconcileResult newerWithOneNewEach = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1006, 56, 3, 4, 2, true, Boolean.FALSE, 6);
        assertEquals(1, newerWithOneNewEach.newUnreadMentions);
        assertEquals(1, newerWithOneNewEach.newUnreadReactions);
        assertEquals(1, newerWithOneNewEach.newUnreadPollVotes);

        // Server catching up to 0 prunes both cleared*AtId and cleared*Count
        LocalReadWatermark.DialogReconcileResult prunedSubCounters = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1006, 56, 0, 0, 0, true, Boolean.FALSE, 6);
        assertTrue(prunedSubCounters.pruned);
        assertEquals(0, wm.clearedMentionsAtId);
        assertEquals(0, wm.clearedMentionsCount);
        assertEquals(0, wm.clearedReactionsAtId);
        assertEquals(0, wm.clearedReactionsCount);
        assertEquals(0, wm.clearedPollVotesAtId);
        assertEquals(0, wm.clearedPollVotesCount);
    }

    @Test
    public void contentReadMentionsTrackPartialAndFullClearsAndSetFlushMask() {
        long did = -4322906602L;

        // User scrolls past 1 of 2 unread mentions (top=20015, 1 mention still unread locally)
        LocalReadWatermark.recordClearedMentionsFromContentRead(0, did, 1, false, 20015, 2);
        LocalReadWatermark.WatermarkEntry wm = LocalReadWatermark.getWatermarkSnapshot(0, did);
        assertNotNull(wm);
        assertEquals(0, wm.clearedMentionsAtId);
        assertEquals(1, wm.clearedMentionsCount);
        assertEquals(1, LocalReadWatermark.getClearedSubCounterMask(0, did) & 1);

        // On reopen/sync: server still reports 2 mentions at top=20015 -> only 1 remains visible
        LocalReadWatermark.DialogReconcileResult partialSync = LocalReadWatermark.reconcileDialogState(
                wm, 19700, 20015, 10, 2, 0, 0, true, Boolean.FALSE, -1);
        assertEquals(1, partialSync.newUnreadMentions);

        // User reads the 2nd mention -> dialogs.unread_count_i drops to 0 (allClearedLocally=true)
        LocalReadWatermark.recordClearedMentionsFromContentRead(0, did, 1, true, 20015, 2);
        assertEquals(20015, wm.clearedMentionsAtId);
        assertEquals(2, wm.clearedMentionsCount);

        // Even after 50 new normal messages arrive (top=20065), old mentions stay cleared (0)
        LocalReadWatermark.DialogReconcileResult afterNormalMsgs = LocalReadWatermark.reconcileDialogState(
                wm, 19700, 20065, 60, 2, 0, 0, true, Boolean.FALSE, -1);
        assertEquals(0, afterNormalMsgs.newUnreadMentions);

        // A genuinely new 3rd mention shows 1
        LocalReadWatermark.DialogReconcileResult afterNewMention = LocalReadWatermark.reconcileDialogState(
                wm, 19700, 20066, 61, 3, 0, 0, true, Boolean.FALSE, -1);
        assertEquals(1, afterNewMention.newUnreadMentions);
    }

    @Test
    public void parseSupportsLegacySevenAndEightFieldRowsAndNineFieldMentionCountAndStartupRepair() {
        // Legacy 7-field row still parses cleanly with counts == 0
        Map<Long, LocalReadWatermark.WatermarkEntry> legacy = LocalReadWatermark.parseEntries(
                "-100123:500:490:500:0:505:1700000000000");
        LocalReadWatermark.WatermarkEntry legacyWm = legacy.get(-100123L);
        assertNotNull(legacyWm);
        assertEquals(500, legacyWm.readMaxId);
        assertEquals(490, legacyWm.clearedMentionsAtId);
        assertEquals(0, legacyWm.clearedMentionsCount);
        assertEquals(500, legacyWm.clearedReactionsAtId);
        assertEquals(0, legacyWm.clearedReactionsCount);

        // Legacy 8-field row parses clearedReactionsCount and defaults clearedMentionsCount to 0
        Map<Long, LocalReadWatermark.WatermarkEntry> legacy8 = LocalReadWatermark.parseEntries(
                "-100123:500:490:500:0:505:1700000000000:4");
        assertEquals(4, legacy8.get(-100123L).clearedReactionsCount);
        assertEquals(0, legacy8.get(-100123L).clearedMentionsCount);

        // 9-field row round-trips both clearedReactionsCount and clearedMentionsCount cleanly
        legacyWm.clearedReactionsCount = 4;
        legacyWm.clearedMentionsCount = 3;
        Map<Long, LocalReadWatermark.WatermarkEntry> roundTrip = LocalReadWatermark.parseEntries(
                LocalReadWatermark.serializeEntries(legacy));
        assertEquals(4, roundTrip.get(-100123L).clearedReactionsCount);
        assertEquals(3, roundTrip.get(-100123L).clearedMentionsCount);

        assertEquals(0, LocalReadWatermark.computeStartupRepairedReactions(4, 500, 500, 4));
        assertEquals(1, LocalReadWatermark.computeStartupRepairedReactions(5, 505, 500, 4));
        assertEquals(0, LocalReadWatermark.computeStartupRepairedMentions(3, 505, 490, 3));
        assertEquals(1, LocalReadWatermark.computeStartupRepairedMentions(4, 505, 490, 3));
    }

    @Test
    public void reconcileReadUpdateProtectsAgainstStalePartialOtherDeviceReadAndIgnoresEqualSynthetic() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;
        wm.lastKnownTopId = 1000;

        // Another device partially read up to 970 with still_unread_count=30
        LocalReadWatermark.ReadUpdateReconcileResult stale = LocalReadWatermark.reconcileReadUpdate(
                wm, 970, 30, 0);
        assertTrue(stale.modified);
        assertFalse(stale.pruned);
        assertEquals(1000, stale.newMaxId);
        assertEquals(0, stale.newStillUnreadCount);
        assertEquals(1000, wm.readMaxId);

        // Synthetic update from our own patched dialog (max_id == 1000) MUST NOT prune
        LocalReadWatermark.ReadUpdateReconcileResult equalSynthetic = LocalReadWatermark.reconcileReadUpdate(
                wm, 1000, 0, 0);
        assertFalse(equalSynthetic.modified);
        assertFalse(equalSynthetic.pruned);
        assertEquals(1000, wm.readMaxId);

        // Another device read past our local watermark (1010 > 1000) -> prune
        LocalReadWatermark.ReadUpdateReconcileResult caughtUp = LocalReadWatermark.reconcileReadUpdate(
                wm, 1010, 0, 0);
        assertFalse(caughtUp.modified);
        assertTrue(caughtUp.pruned);
        assertEquals(0, wm.readMaxId);
    }

    @Test
    public void serializationRoundTripAndBoundedEvictionAndRecordHelpers() {
        Map<Long, LocalReadWatermark.WatermarkEntry> map = new HashMap<>();
        for (int i = 1; i <= LocalReadWatermark.MAX_ENTRIES_PER_ACCOUNT + 20; i++) {
            LocalReadWatermark.WatermarkEntry e = new LocalReadWatermark.WatermarkEntry();
            e.readMaxId = 100 + i;
            e.clearedMentionsAtId = i % 2 == 0 ? 100 + i : 0;
            e.clearedReactionsAtId = i % 3 == 0 ? 100 + i : 0;
            e.clearedPollVotesAtId = i % 5 == 0 ? 100 + i : 0;
            e.lastKnownTopId = 105 + i;
            e.updatedAtMs = i * 1000L;
            map.put((long) i, e);
        }

        String serialized = LocalReadWatermark.serializeEntries(map);
        Map<Long, LocalReadWatermark.WatermarkEntry> parsed = LocalReadWatermark.parseEntries(serialized);
        assertEquals(LocalReadWatermark.MAX_ENTRIES_PER_ACCOUNT, parsed.size());
        // Oldest 20 evicted, newest preserved
        assertNull(parsed.get(1L));
        assertNull(parsed.get(20L));
        LocalReadWatermark.WatermarkEntry newest = parsed.get((long) (LocalReadWatermark.MAX_ENTRIES_PER_ACCOUNT + 20));
        assertNotNull(newest);
        assertEquals(100 + LocalReadWatermark.MAX_ENTRIES_PER_ACCOUNT + 20, newest.readMaxId);

        // Record / server catch-up / remove lifecycle
        LocalReadWatermark.recordLocalRead(0, -100999L, 500);
        LocalReadWatermark.recordLocalRead(0, -100999L, 450); // lower must not regress
        assertEquals(500, LocalReadWatermark.getWatermarkSnapshot(0, -100999L).readMaxId);

        LocalReadWatermark.recordLocalRead(0, -100999L, Integer.MAX_VALUE); // sentinel ignored
        assertEquals(500, LocalReadWatermark.getWatermarkSnapshot(0, -100999L).readMaxId);

        LocalReadWatermark.onServerCaughtUp(0, -100999L, 500);
        assertNull(LocalReadWatermark.getWatermarkSnapshot(0, -100999L));

        LocalReadWatermark.recordLocalRead(0, 777L, 88);
        LocalReadWatermark.removeWatermark(0, 777L);
        assertNull(LocalReadWatermark.getWatermarkSnapshot(0, 777L));
    }

    @Test
    public void reconcileDialogStateAppliesReadAndSubCounterWatermarksIndependently() {
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 1000;
        wm.clearedMentionsAtId = 1000;
        wm.clearedMentionsCount = 2;
        wm.clearedReactionsAtId = 1000;
        wm.clearedReactionsCount = 3;
        wm.clearedPollVotesAtId = 1000;

        // Only sub-counter watermark active (HideOnlineReadBadges=true, HideSeen=false)
        LocalReadWatermark.DialogReconcileResult subOnly = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1000, 50, 2, 3, 1, true, Boolean.FALSE, -1, false, true);
        assertTrue(subOnly.modified);
        assertEquals(950, subOnly.newReadInboxMaxId);
        assertEquals(50, subOnly.newUnreadCount);
        assertEquals(0, subOnly.newUnreadMentions);
        assertEquals(0, subOnly.newUnreadReactions);
        assertEquals(0, subOnly.newUnreadPollVotes);

        // Only read watermark active (HideSeen=true, HideOnlineReadBadges=false):
        // readMaxId + READ_CONTENTS-recorded mentions remain active, reactions/polls pass through
        LocalReadWatermark.DialogReconcileResult readOnly = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1000, 50, 2, 3, 1, true, Boolean.FALSE, -1, true, false);
        assertTrue(readOnly.modified);
        assertEquals(1000, readOnly.newReadInboxMaxId);
        assertEquals(0, readOnly.newUnreadCount);
        assertEquals(0, readOnly.newUnreadMentions);
        assertEquals(3, readOnly.newUnreadReactions);
        assertEquals(1, readOnly.newUnreadPollVotes);
    }

    @Test
    public void liveReactionClearSuppressesBadgeAfterNextDayMessages() {
        long did = -100555111L;

        // Day 1: live reaction arrives (knownServer=0), pre-clear hook captures inMem=1 before Telegram zeroes RAM
        LocalReadWatermark.recordClearedSubCounter(0, did, 1000, 2, 1, true, 0, 0);
        LocalReadWatermark.WatermarkEntry wm = LocalReadWatermark.getWatermarkSnapshot(0, did);
        assertNotNull(wm);
        assertEquals(1000, wm.clearedReactionsAtId);
        assertEquals(1, wm.clearedReactionsCount);

        // Day 2: new normal messages advance serverTopId to 1005 while server still reports reaction=1
        LocalReadWatermark.DialogReconcileResult nextDay = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1005, 5, 0, 1, 0, true, Boolean.FALSE, -1);
        assertTrue(nextDay.modified);
        assertEquals(0, nextDay.newUnreadReactions);
    }

    @Test
    public void multiDayCumulativeClearsAreIdempotentAndSurfaceNewReactionOnOlderMessage() {
        long did = -100555222L;

        // Day 1: clear 1 live reaction
        LocalReadWatermark.recordClearedSubCounter(0, did, 1000, 2, 1, true, 0, 0);
        // Day 2: another live reaction arrives (RAM delta=1, server total=2) and is cleared
        LocalReadWatermark.recordClearedSubCounter(0, did, 1005, 2, 1, true, 0, 0);
        LocalReadWatermark.WatermarkEntry wm = LocalReadWatermark.getWatermarkSnapshot(0, did);
        assertEquals(2, wm.clearedReactionsCount);

        // Idempotent re-clear with preClearInMem=0 must keep total at 2
        LocalReadWatermark.recordClearedSubCounter(0, did, 1005, 2, 0, true, 0, 0);
        assertEquals(2, wm.clearedReactionsCount);

        // Day 3: genuinely new reaction on an older message (serverTopId <= clearedReactionsAtId, serverCount=3)
        // must surface 1 instead of being swallowed
        LocalReadWatermark.DialogReconcileResult newOnOldMsg = LocalReadWatermark.reconcileDialogState(
                wm, 950, 1004, 0, 0, 3, 0, true, Boolean.FALSE, -1);
        assertTrue(newOnOldMsg.modified);
        assertEquals(1, newOnOldMsg.newUnreadReactions);
        assertEquals(2, wm.clearedReactionsCount);
    }

    @Test
    public void uncapturedFallbackUsesFloorOneAndPrunesOnServerCatchUp() {
        assertEquals(1, LocalReadWatermark.computeNextClearedSubCounterCount(0, 0, false, 0, 0));
        assertEquals(3, LocalReadWatermark.computeNextClearedSubCounterCount(3, 0, false, 0, 0));
        assertEquals(4, LocalReadWatermark.computeNextClearedSubCounterCount(2, 0, false, 1, 4));
        assertEquals(5, LocalReadWatermark.computeNextClearedSubCounterCount(2, 3, true, 0, 4));

        long did = -100555333L;
        LocalReadWatermark.recordClearedSubCounter(0, did, 500, 2, 0, false, 0, 0);
        LocalReadWatermark.WatermarkEntry wm = LocalReadWatermark.getWatermarkSnapshot(0, did);
        assertEquals(1, wm.clearedReactionsCount);

        LocalReadWatermark.DialogReconcileResult pruned = LocalReadWatermark.reconcileDialogState(
                wm, 500, 505, 0, 0, 0, 0, true, Boolean.FALSE, -1);
        assertTrue(pruned.pruned);
        assertEquals(0, wm.clearedReactionsAtId);
        assertEquals(0, wm.clearedReactionsCount);
    }

    @Test
    public void tenFieldSerializationLegacyCompatAndPollVoteFlushMask() {
        // Legacy 7/8/9-field rows default clearedPollVotesCount to 0
        assertEquals(0, LocalReadWatermark.parseEntries("-1001:500:490:500:495:505:1700000000000").get(-1001L).clearedPollVotesCount);
        assertEquals(0, LocalReadWatermark.parseEntries("-1001:500:490:500:495:505:1700000000000:4").get(-1001L).clearedPollVotesCount);
        assertEquals(0, LocalReadWatermark.parseEntries("-1001:500:490:500:495:505:1700000000000:4:3").get(-1001L).clearedPollVotesCount);

        // 10-field round-trip preserves all counts including clearedPollVotesCount
        Map<Long, LocalReadWatermark.WatermarkEntry> src = new HashMap<>();
        LocalReadWatermark.WatermarkEntry wm = new LocalReadWatermark.WatermarkEntry();
        wm.readMaxId = 500;
        wm.clearedMentionsAtId = 490;
        wm.clearedMentionsCount = 3;
        wm.clearedReactionsAtId = 500;
        wm.clearedReactionsCount = 4;
        wm.clearedPollVotesAtId = 495;
        wm.clearedPollVotesCount = 2;
        wm.lastKnownTopId = 505;
        wm.updatedAtMs = 1700000000000L;
        src.put(-1002L, wm);

        Map<Long, LocalReadWatermark.WatermarkEntry> rt = LocalReadWatermark.parseEntries(
                LocalReadWatermark.serializeEntries(src));
        LocalReadWatermark.WatermarkEntry got = rt.get(-1002L);
        assertNotNull(got);
        assertEquals(3, got.clearedMentionsCount);
        assertEquals(4, got.clearedReactionsCount);
        assertEquals(2, got.clearedPollVotesCount);

        // Flush mask includes bit 4 when only clearedPollVotesCount > 0 (clearedPollVotesAtId == 0)
        long pollDid = -100555444L;
        Map<Long, LocalReadWatermark.WatermarkEntry> onlyPoll = LocalReadWatermark.parseEntries(
                pollDid + ":0:0:0:0:0:1700000000000:0:0:2");
        LocalReadWatermark.WatermarkEntry onlyPollEntry = onlyPoll.get(pollDid);
        assertNotNull(onlyPollEntry);
        assertEquals(0, onlyPollEntry.clearedPollVotesAtId);
        assertEquals(2, onlyPollEntry.clearedPollVotesCount);
        LocalReadWatermark.recordClearedSubCounter(0, pollDid, 600, 3, 2, true, 0, 0);
        LocalReadWatermark.getWatermarkSnapshot(0, pollDid).clearedPollVotesAtId = 0;
        assertEquals(4, LocalReadWatermark.getClearedSubCounterMask(0, pollDid) & 4);
    }

    @Test
    public void startupRepairHandlesReactionsPollVotesAndPreventsDoubleSubtraction() {
        // When clearedCount > 0, subtraction governs even if curTop <= clearedAtId (new reaction on old msg)
        assertEquals(1, LocalReadWatermark.computeStartupRepairedReactions(3, 500, 500, 2));
        assertEquals(0, LocalReadWatermark.computeStartupRepairedReactions(2, 505, 500, 2));
        assertEquals(1, LocalReadWatermark.computeStartupRepairedPollVotes(3, 500, 500, 2));
        assertEquals(0, LocalReadWatermark.computeStartupRepairedPollVotes(2, 505, 500, 2));

        // Legacy fallback when clearedCount == 0 still clears when curTop <= clearedAtId
        assertEquals(0, LocalReadWatermark.computeStartupRepairedReactions(2, 500, 500, 0));
        assertEquals(2, LocalReadWatermark.computeStartupRepairedReactions(2, 505, 500, 0));

        // Idempotent in-memory repair: RAM already loaded sqlRepairedTarget=1 -> stays 1 (no double-subtract!)
        assertEquals(1, LocalReadWatermark.computeInMemoryRepairedSubCounter(1, 500, 500, 2, 1));
        // Stale pre-repair RAM=3 clamped down to sqlRepairedTarget=1
        assertEquals(1, LocalReadWatermark.computeInMemoryRepairedSubCounter(3, 500, 500, 2, 1));
        // sqlRepairedTarget == -1 falls back to computeStartupRepairedSubCounter
        assertEquals(1, LocalReadWatermark.computeInMemoryRepairedSubCounter(3, 500, 500, 2, -1));
    }
}
