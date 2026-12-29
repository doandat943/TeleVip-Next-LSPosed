package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.features.menus.MenuHubConfig;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GroupMemberMessagesHooksTest {

    @Test
    public void isFeatureEnabledTracksMenuHubSenderSearchVisibility() {
        MenuHubConfig.State state = new MenuHubConfig.State();
        assertTrue(GroupMemberMessagesHooks.isFeatureEnabled(null));
        assertTrue(GroupMemberMessagesHooks.isFeatureEnabled(state));

        // Hiding only one entry point keeps member-list filtering enabled
        MenuHubConfig.setHidden(state, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_SEARCH_SENDER, true);
        assertTrue(GroupMemberMessagesHooks.isFeatureEnabled(state));

        // Hiding both message and chat sender-search actions disables member-list injection cleanly
        MenuHubConfig.setHidden(state, MenuHubConfig.Scope.CHAT, MenuHubConfig.CHAT_SEARCH_BY_SENDER, true);
        assertFalse(GroupMemberMessagesHooks.isFeatureEnabled(state));

        // Re-enabling message sender search restores it
        MenuHubConfig.setHidden(state, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_SEARCH_SENDER, false);
        assertTrue(GroupMemberMessagesHooks.isFeatureEnabled(state));
    }

    @Test
    public void isEligibleGroupContextExcludesPrivateChatsChannelsPickersAndInvalidSenders() {
        assertTrue(GroupMemberMessagesHooks.isEligibleGroupContext(123456L, false, 0, 999L));
        assertTrue(GroupMemberMessagesHooks.isEligibleGroupContext(123456L, false, 0, -100555L));

        // Private chat (chatId == 0)
        assertFalse(GroupMemberMessagesHooks.isEligibleGroupContext(0L, false, 0, 999L));
        assertFalse(GroupMemberMessagesHooks.isEligibleGroupContext(-123L, false, 0, 999L));
        // Broadcast-only channel
        assertFalse(GroupMemberMessagesHooks.isEligibleGroupContext(123456L, true, 0, 999L));
        // ChatUsersActivity selection/picker mode
        assertFalse(GroupMemberMessagesHooks.isEligibleGroupContext(123456L, false, 1, 999L));
        // Unresolved sender
        assertFalse(GroupMemberMessagesHooks.isEligibleGroupContext(123456L, false, 0, 0L));
    }

    @Test
    public void resolveParticipantPeerIdHandlesUsersChannelsAndAnonymousGroupPeers() {
        assertEquals(777L, GroupMemberMessagesHooks.resolveParticipantPeerId(777L, 0L, 0L, 0L));
        assertEquals(888L, GroupMemberMessagesHooks.resolveParticipantPeerId(0L, 888L, 0L, 0L));
        assertEquals(-555L, GroupMemberMessagesHooks.resolveParticipantPeerId(0L, 0L, 555L, 0L));
        assertEquals(-444L, GroupMemberMessagesHooks.resolveParticipantPeerId(0L, 0L, 0L, 444L));
        assertEquals(0L, GroupMemberMessagesHooks.resolveParticipantPeerId(0L, 0L, 0L, 0L));
    }

    @Test
    public void planGroupChatNavigationReusesMatchingChatDirectlyBelowProfile() {
        // Stack: [Dialogs(0), Chat(-1001)(1), Profile(2)]
        GroupMemberMessagesHooks.FragmentStackPlan plan =
                GroupMemberMessagesHooks.planGroupChatNavigation(
                        Arrays.asList(0L, -1001L, 0L),
                        Arrays.asList(false, true, false),
                        1001L);

        assertTrue(plan.valid);
        assertTrue(plan.reuseExisting);
        assertEquals(1, plan.targetIndex);
        assertTrue(plan.intermediateIndicesToRemove.isEmpty());
        assertTrue(plan.shouldFinishTop);
    }

    @Test
    public void planGroupChatNavigationPopsMultipleIntermediatesInReverseOrder() {
        // Stack: [Dialogs(0), Chat(-2002)(1), Profile(2), GroupEdit(3), ChatUsers(4)]
        GroupMemberMessagesHooks.FragmentStackPlan plan =
                GroupMemberMessagesHooks.planGroupChatNavigation(
                        Arrays.asList(0L, -2002L, 0L, 0L, 0L),
                        Arrays.asList(false, true, false, false, false),
                        2002L);

        assertTrue(plan.valid);
        assertTrue(plan.reuseExisting);
        assertEquals(1, plan.targetIndex);
        assertEquals(Arrays.asList(3, 2), plan.intermediateIndicesToRemove);
        assertTrue(plan.shouldFinishTop);
    }

    @Test
    public void planGroupChatNavigationPrefersNearestMatchingChatOnStack() {
        // Stack: [Dialogs(0), Chat(-3003)(1), Profile(2), Chat(-3003)(3), Profile(4)]
        GroupMemberMessagesHooks.FragmentStackPlan plan =
                GroupMemberMessagesHooks.planGroupChatNavigation(
                        Arrays.asList(0L, -3003L, 0L, -3003L, 0L),
                        Arrays.asList(false, true, false, true, false),
                        3003L);

        assertTrue(plan.valid);
        assertTrue(plan.reuseExisting);
        assertEquals(3, plan.targetIndex);
        assertTrue(plan.intermediateIndicesToRemove.isEmpty());
        assertTrue(plan.shouldFinishTop);
    }

    @Test
    public void planGroupChatNavigationOpensFreshBundleWhenGroupChatNotOnStack() {
        // Stack: [Dialogs(0), Chat(-9999)(1), Profile(for 4004)(2)]
        GroupMemberMessagesHooks.FragmentStackPlan plan =
                GroupMemberMessagesHooks.planGroupChatNavigation(
                        Arrays.asList(0L, -9999L, 0L),
                        Arrays.asList(false, true, false),
                        4004L);

        assertTrue(plan.valid);
        assertFalse(plan.reuseExisting);
        assertEquals(-1, plan.targetIndex);
        assertEquals(4004L, plan.targetChatId);
        assertFalse(plan.shouldFinishTop);

        // Non-group / invalid chatId rejected
        GroupMemberMessagesHooks.FragmentStackPlan invalid =
                GroupMemberMessagesHooks.planGroupChatNavigation(
                        Collections.emptyList(), Collections.emptyList(), 0L);
        assertFalse(invalid.valid);
    }
}
