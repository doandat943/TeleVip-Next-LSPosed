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
    public void isSupportedClient_hidesClientsWithNativeDeleteAllFromSelf() {
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Nekogram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Nagram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.NagramXF));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.NagramXTurbo));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Momogram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.ExteraGram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.AyuGram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Cherrygram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.forkgram));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.forkgramBeta));
        assertFalse(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.ForkgramClassic));

        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.Telegram));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.TelegramWeb));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.TelegramBeta));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.TelegramPlus));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(ClientManager.Client.iMe));
        assertTrue(GroupSelfMessageDeleter.isSupportedClient(null));
    }

    @Test
    public void isEligibleGroup_allowsGroupsAndSupergroupsAndExcludesChannelsDmsAndLeftChats() {
        // Basic group (negative dialogId, not broadcast, not megagroup)
        assertTrue(GroupSelfMessageDeleter.isEligibleGroup(-123456L, true, false, false, false, false));
        // Supergroup / megagroup
        assertTrue(GroupSelfMessageDeleter.isEligibleGroup(-1001234567890L, true, false, true, false, false));
        // Broadcast-flagged megagroup
        assertTrue(GroupSelfMessageDeleter.isEligibleGroup(-1001234567890L, true, true, true, false, false));

        // Pure broadcast channel excluded
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-1001234567890L, true, true, false, false, false));
        // 1-on-1 DM / Saved Messages excluded
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(123456789L, true, false, false, false, false));
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(0L, true, false, false, false, false));
        // Missing chat object excluded
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-123456L, false, false, false, false, false));
        // Left or kicked group excluded
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-123456L, true, false, true, true, false));
        assertFalse(GroupSelfMessageDeleter.isEligibleGroup(-123456L, true, false, true, false, true));
    }

    @Test
    public void filterOwnDeletableMessages_filtersStrictlyToSelfNonServiceAndAdvancesCursor() {
        long selfId = 42000L;
        List<GroupSelfMessageDeleter.MessageCandidate> page = Arrays.asList(
                new GroupSelfMessageDeleter.MessageCandidate(500, selfId, false),
                new GroupSelfMessageDeleter.MessageCandidate(490, 99999L, false),  // another user
                new GroupSelfMessageDeleter.MessageCandidate(480, selfId, true),   // own service message
                new GroupSelfMessageDeleter.MessageCandidate(470, selfId, false),
                new GroupSelfMessageDeleter.MessageCandidate(470, selfId, false),  // duplicate ID
                new GroupSelfMessageDeleter.MessageCandidate(460, 0L, false),      // anonymous channel post
                new GroupSelfMessageDeleter.MessageCandidate(-5, selfId, false)    // invalid local ID
        );

        GroupSelfMessageDeleter.PageFilterResult res =
                GroupSelfMessageDeleter.filterOwnDeletableMessages(page, selfId, 0);
        assertEquals(Arrays.asList(500, 470), res.deletableIds);
        assertEquals(460, res.nextOffsetId);
        assertEquals(6, res.rawCount);

        // Next page with strictly older min ID advances cursor
        List<GroupSelfMessageDeleter.MessageCandidate> page2 = Collections.singletonList(
                new GroupSelfMessageDeleter.MessageCandidate(400, selfId, false));
        GroupSelfMessageDeleter.PageFilterResult res2 =
                GroupSelfMessageDeleter.filterOwnDeletableMessages(page2, selfId, 460);
        assertEquals(Collections.singletonList(400), res2.deletableIds);
        assertEquals(400, res2.nextOffsetId);

        // Non-decreasing cursor returns nextOffsetId = 0 to prevent infinite loops
        List<GroupSelfMessageDeleter.MessageCandidate> stuckPage = Collections.singletonList(
                new GroupSelfMessageDeleter.MessageCandidate(400, selfId, true));
        GroupSelfMessageDeleter.PageFilterResult resStuck =
                GroupSelfMessageDeleter.filterOwnDeletableMessages(stuckPage, selfId, 400);
        assertTrue(resStuck.deletableIds.isEmpty());
        assertEquals(0, resStuck.nextOffsetId);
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
