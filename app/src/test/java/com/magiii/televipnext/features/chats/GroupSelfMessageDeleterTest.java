package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.telegram.clients.ClientManager;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GroupSelfMessageDeleterTest {

    @Test
    public void isSupportedClient_hidesOnlyVerifiedNativeClientsAndAllowsExteraAndAyu() {
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Nekogram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Nagram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.NagramXF));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.NagramXTurbo));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Hihigram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Nullgram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Momogram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Cherrygram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.forkgram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.forkgramBeta));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.ForkgramClassic));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.iMe));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.iMeWeb));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Turrit));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.EntinyGram));

        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.ExteraGram));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.AyuGram));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Telegram));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.TelegramWeb));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.TelegramBeta));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.TelegramPlus));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Nicegram));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(null));
    }

    @Test
    public void isEligibleGroup_allowsGroupsAndSupergroupsAndExcludesChannelsDmsAndLeftChats() {
        assertTrue(GroupSelfMessageDeleter.isEligibleGroup(-123456L, true, false, false, false, false));
        assertTrue(GroupSelfMessageDeleter.isEligibleGroup(-1001234567890L, true, false, true, false, false));
        assertTrue(GroupSelfMessageDeleter.isEligibleGroup(-1001234567890L, true, true, true, false, false));

        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-1001234567890L, true, true, false, false, false));
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(123456789L, true, false, false, false, false));
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(0L, true, false, false, false, false));
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-123456L, false, false, false, false, false));
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-123456L, true, false, true, true, false));
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-123456L, true, false, true, false, true));
    }

    @Test
    public void canUseAdminFastPath_enforcesSupergroupNoTopicNoDateAndNonAnonymousAdminRights() {
        assertTrue(GroupSelfMessageDeleter.canUseAdminFastPath(true, 0L, 0, true, false, false));
        assertTrue(GroupSelfMessageDeleter.canUseAdminFastPath(true, 0L, 0, false, true, false));

        assertFalse(GroupSelfMessageDeleter.canUseAdminFastPath(false, 0L, 0, true, true, false));
        assertFalse(GroupSelfMessageDeleter.canUseAdminFastPath(true, 42L, 0, true, true, false));
        assertFalse(GroupSelfMessageDeleter.canUseAdminFastPath(true, 0L, 1700000000, true, true, false));
        assertFalse(GroupSelfMessageDeleter.canUseAdminFastPath(true, 0L, 0, true, true, true));
        assertFalse(GroupSelfMessageDeleter.canUseAdminFastPath(true, 0L, 0, false, false, false));
    }

    @Test
    public void shouldFallbackFromAdminDeleteError_detectsPermissionErrorsOnly() {
        assertTrue(GroupSelfMessageDeleter.shouldFallbackFromAdminDeleteError("CHAT_ADMIN_REQUIRED"));
        assertTrue(GroupSelfMessageDeleter.shouldFallbackFromAdminDeleteError("400 USER_ADMIN_INVALID"));
        assertTrue(GroupSelfMessageDeleter.shouldFallbackFromAdminDeleteError("RIGHT_FORBIDDEN"));
        assertTrue(GroupSelfMessageDeleter.shouldFallbackFromAdminDeleteError("CHANNEL_INVALID"));
        assertFalse(GroupSelfMessageDeleter.shouldFallbackFromAdminDeleteError("FLOOD_WAIT_10"));
        assertFalse(GroupSelfMessageDeleter.shouldFallbackFromAdminDeleteError("NETWORK_ERROR"));
        assertFalse(GroupSelfMessageDeleter.shouldFallbackFromAdminDeleteError(null));
    }

    @Test
    public void computeCutoffTimestampSec_computesRelativePresetsAccurately() {
        int now = 1_750_000_000;
        assertEquals(0, GroupSelfMessageDeleter.computeCutoffTimestampSec(now, GroupSelfMessageDeleter.PRESET_ALL));
        assertEquals(now - 86_400, GroupSelfMessageDeleter.computeCutoffTimestampSec(now, GroupSelfMessageDeleter.PRESET_1_DAY));
        assertEquals(now - 7 * 86_400, GroupSelfMessageDeleter.computeCutoffTimestampSec(now, GroupSelfMessageDeleter.PRESET_1_WEEK));
        assertEquals(now - 30 * 86_400, GroupSelfMessageDeleter.computeCutoffTimestampSec(now, GroupSelfMessageDeleter.PRESET_1_MONTH));
    }

    @Test
    public void filterOwnDeletableMessages_filtersSelfNonServiceDateCutoffAndAdvancesCursor() {
        long selfId = 42000L;
        List<GroupSelfMessageDeleter.MessageCandidate> page = Arrays.asList(
                new GroupSelfMessageDeleter.MessageCandidate(500, selfId, 2000, false),
                new GroupSelfMessageDeleter.MessageCandidate(490, 99999L, 1900, false),
                new GroupSelfMessageDeleter.MessageCandidate(480, selfId, 1800, true),
                new GroupSelfMessageDeleter.MessageCandidate(470, selfId, 1500, false),
                new GroupSelfMessageDeleter.MessageCandidate(470, selfId, 1500, false),
                new GroupSelfMessageDeleter.MessageCandidate(465, selfId, 1000, false),
                new GroupSelfMessageDeleter.MessageCandidate(460, 0L, 900, false),
                new GroupSelfMessageDeleter.MessageCandidate(-5, selfId, 800, false)
        );

        // Without date filter
        GroupSelfMessageDeleter.PageFilterResult allRes =
                GroupSelfMessageDeleter.filterOwnDeletableMessages(page, selfId, 0, 0);
        assertEquals(Arrays.asList(500, 470, 465), allRes.deletableIds);
        assertEquals(460, allRes.nextOffsetId);
        assertEquals(7, allRes.rawCount);

        // With beforeDateSec = 1500 (strictly < 1500) -> only 465 qualifies
        GroupSelfMessageDeleter.PageFilterResult datedRes =
                GroupSelfMessageDeleter.filterOwnDeletableMessages(page, selfId, 0, 1500);
        assertEquals(Collections.singletonList(465), datedRes.deletableIds);
        assertEquals(460, datedRes.nextOffsetId);

        // Non-decreasing cursor terminates cleanly
        List<GroupSelfMessageDeleter.MessageCandidate> stuckPage = Collections.singletonList(
                new GroupSelfMessageDeleter.MessageCandidate(460, selfId, 800, true));
        GroupSelfMessageDeleter.PageFilterResult resStuck =
                GroupSelfMessageDeleter.filterOwnDeletableMessages(stuckPage, selfId, 460, 0);
        assertTrue(resStuck.deletableIds.isEmpty());
        assertEquals(0, resStuck.nextOffsetId);
    }

    @Test
    public void filterOwnDeletableMessagesInRange_enforcesInclusiveBoundsAndStopsEarlyBelowMinDate() {
        long selfId = 42000L;
        List<GroupSelfMessageDeleter.MessageCandidate> page = Arrays.asList(
                new GroupSelfMessageDeleter.MessageCandidate(520, selfId, 2000, false),
                new GroupSelfMessageDeleter.MessageCandidate(510, selfId, 1500, false),
                new GroupSelfMessageDeleter.MessageCandidate(505, 99999L, 1400, false),
                new GroupSelfMessageDeleter.MessageCandidate(500, selfId, 1000, false),
                new GroupSelfMessageDeleter.MessageCandidate(490, selfId, 800, false)
        );

        // Inclusive [1000, 1500] keeps 510 and 500, skips 520 (>1500), 505 (other), 490 (<1000),
        // and stops pagination early (nextOffsetId == 0) because 490 crossed below minDateSec=1000.
        GroupSelfMessageDeleter.PageFilterResult rangeRes =
                GroupSelfMessageDeleter.filterOwnDeletableMessagesInRange(page, selfId, 0, 1000, 1500, true);
        assertEquals(Arrays.asList(510, 500), rangeRes.deletableIds);
        assertEquals(0, rangeRes.nextOffsetId);

        // When all messages are still >= minDateSec=700, pagination continues cleanly.
        GroupSelfMessageDeleter.PageFilterResult contRes =
                GroupSelfMessageDeleter.filterOwnDeletableMessagesInRange(page, selfId, 0, 700, 1500, true);
        assertEquals(Arrays.asList(510, 500, 490), contRes.deletableIds);
        assertEquals(490, contRes.nextOffsetId);
    }

    @Test
    public void chunkMessageIds_splitsAtMaxBatchSize() {
        List<Integer> ids = new ArrayList<>();
        for (int i = 1; i <= 205; i++) {
            ids.add(i);
        }
        List<ArrayList<Integer>> chunks = GroupSelfMessageDeleter.chunkMessageIds(ids, 100);
        assertEquals(3, chunks.size());
        assertEquals(100, chunks.get(0).size());
        assertEquals(100, chunks.get(1).size());
        assertEquals(5, chunks.get(2).size());
        assertEquals(Integer.valueOf(1), chunks.get(0).get(0));
        assertEquals(Integer.valueOf(205), chunks.get(2).get(4));
        assertTrue(GroupSelfMessageDeleter.chunkMessageIds(Collections.emptyList(), 100).isEmpty());
    }

    @Test
    public void parseFloodWaitSeconds_extractsDurationOrReturnsNegativeOne() {
        assertEquals(12, GroupSelfMessageDeleter.parseFloodWaitSeconds("FLOOD_WAIT_12"));
        assertEquals(0, GroupSelfMessageDeleter.parseFloodWaitSeconds("flood_wait_0"));
        assertEquals(45, GroupSelfMessageDeleter.parseFloodWaitSeconds("420 FLOOD_WAIT_45 (retry)"));
        assertEquals(-1, GroupSelfMessageDeleter.parseFloodWaitSeconds("CHAT_ADMIN_REQUIRED"));
        assertEquals(-1, GroupSelfMessageDeleter.parseFloodWaitSeconds("FLOOD_WAIT_"));
        assertEquals(-1, GroupSelfMessageDeleter.parseFloodWaitSeconds(null));
    }
}
