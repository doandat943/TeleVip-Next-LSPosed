package com.magiii.televipnext.settings.ui;

import com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WelcomeGateTest {

    @Test
    public void resolveContinueAction_joinsOnlyWhenOptedInAndNotYetMember() {
        assertEquals(
                WelcomeGate.ContinueAction.JOIN_AND_UNLOCK,
                WelcomeGate.resolveContinueAction(true, false));
        assertEquals(
                WelcomeGate.ContinueAction.UNLOCK_IMMEDIATELY,
                WelcomeGate.resolveContinueAction(false, false));
        assertEquals(
                WelcomeGate.ContinueAction.UNLOCK_IMMEDIATELY,
                WelcomeGate.resolveContinueAction(true, true));
        assertEquals(
                WelcomeGate.ContinueAction.UNLOCK_IMMEDIATELY,
                WelcomeGate.resolveContinueAction(false, true));
    }

    @Test
    public void canToggleJoinOptIn_blocksToggleWhenAlreadyMemberJoiningOrUnlocked() {
        assertTrue(WelcomeGate.canToggleJoinOptIn(false, false, false));
        assertFalse(WelcomeGate.canToggleJoinOptIn(true, false, false));
        assertFalse(WelcomeGate.canToggleJoinOptIn(false, true, false));
        assertFalse(WelcomeGate.canToggleJoinOptIn(false, false, true));
    }

    @Test
    public void shouldToastJoined_onlyOnJoinedOutcome() {
        assertTrue(WelcomeGate.shouldToastJoined(TelegramChannelClient.JoinOutcome.JOINED));
        assertFalse(WelcomeGate.shouldToastJoined(TelegramChannelClient.JoinOutcome.FAILED_PERMANENT));
        assertFalse(WelcomeGate.shouldToastJoined(TelegramChannelClient.JoinOutcome.FAILED_TRANSIENT));
        assertFalse(WelcomeGate.shouldToastJoined(null));
    }

    @Test
    public void shouldShowGateForVersion_reshowsOnceUntilCurrentVersionSeen() {
        assertTrue(WelcomeGate.shouldShowGateForVersion(0));
        assertTrue(WelcomeGate.shouldShowGateForVersion(1));
        assertFalse(WelcomeGate.shouldShowGateForVersion(WelcomeGate.CURRENT_WELCOME_VERSION));
        assertFalse(WelcomeGate.shouldShowGateForVersion(WelcomeGate.CURRENT_WELCOME_VERSION + 1));
    }

    @Test
    public void communitySelectionModel_defaultsSelectAllTargets() {
        WelcomeGate.CommunitySelectionModel model = WelcomeGate.CommunitySelectionModel.createDefault();
        assertEquals(3, model.size());
        assertEquals(3, model.activeCount());
        assertTrue(model.isMasterChecked());
        assertFalse(model.isAllAlreadyJoined());
        assertEquals(3, model.pendingJoinTargets().size());
        assertEquals("televipnext", model.pendingJoinTargets().get(0).username);
        assertEquals("televipnext_chat", model.pendingJoinTargets().get(1).username);
        assertEquals("televipnext_assets", model.pendingJoinTargets().get(2).username);
        assertEquals("@televipnext, @televipnext_chat, @televipnext_assets", model.pendingHandlesSummary());
    }

    @Test
    public void communitySelectionModel_toggleEntryAndMasterRespectLocksAndMembership() {
        WelcomeGate.CommunitySelectionModel model = WelcomeGate.CommunitySelectionModel.createDefault();
        assertFalse(model.toggleEntry(-1, false));
        assertFalse(model.toggleEntry(3, false));
        assertFalse(model.toggleEntry(1, true));
        assertTrue(model.toggleEntry(1, false));
        assertEquals(2, model.activeCount());
        assertEquals("@televipnext, @televipnext_assets", model.pendingHandlesSummary());

        assertFalse(model.toggleMaster(true));
        assertTrue(model.toggleMaster(false));
        assertEquals(0, model.activeCount());
        assertFalse(model.isMasterChecked());
        assertEquals("", model.pendingHandlesSummary());

        assertTrue(model.toggleMaster(false));
        assertEquals(3, model.activeCount());
        assertTrue(model.isMasterChecked());
        assertEquals("@televipnext, @televipnext_chat, @televipnext_assets", model.pendingHandlesSummary());
    }

    @Test
    public void communitySelectionModel_markPeerInfoPromotesMembershipAndLocksJoinedEntries() {
        WelcomeGate.CommunitySelectionModel model = WelcomeGate.CommunitySelectionModel.createDefault();
        TelegramChannelClient.ChannelInfo notJoined = new TelegramChannelClient.ChannelInfo(10L, 100L, false, "televipnext");
        TelegramChannelClient.ChannelInfo joinedMain = new TelegramChannelClient.ChannelInfo(10L, 100L, true, "televipnext");
        TelegramChannelClient.ChannelInfo joinedChat = new TelegramChannelClient.ChannelInfo(20L, 200L, true, "televipnext_chat");
        TelegramChannelClient.ChannelInfo joinedAssets = new TelegramChannelClient.ChannelInfo(30L, 300L, true, "televipnext_assets");

        assertFalse(model.markPeerInfo("televipnext", notJoined));
        assertEquals(notJoined, model.get(0).knownPeer);
        assertFalse(model.get(0).alreadyMember);

        assertTrue(model.markPeerInfo("TELEVIPNEXT", joinedMain));
        assertFalse(model.markPeerInfo("televipnext", joinedMain));
        assertFalse(model.toggleEntry(0, false));
        assertEquals(3, model.activeCount());
        assertEquals("@televipnext_chat, @televipnext_assets", model.pendingHandlesSummary());

        assertTrue(model.toggleMaster(false));
        assertEquals(1, model.activeCount());
        assertFalse(model.hasPendingJoins());
        assertFalse(model.isMasterChecked());
        assertTrue(model.get(0).alreadyMember);
        assertEquals("", model.pendingHandlesSummary());

        assertTrue(model.markPeerInfo("televipnext_chat", joinedChat));
        assertFalse(model.isAllAlreadyJoined());
        assertTrue(model.markPeerInfo("televipnext_assets", joinedAssets));
        assertTrue(model.isAllAlreadyJoined());
        assertTrue(model.isMasterChecked());
        assertFalse(model.toggleMaster(false));
        assertTrue(model.pendingJoinTargets().isEmpty());
    }

    @Test
    public void communitySelectionModel_masterUnchecksWhenAlreadyMemberAndUnjoinedDeselected() {
        WelcomeGate.CommunitySelectionModel model = WelcomeGate.CommunitySelectionModel.createDefault();
        model.markPeerInfo("televipnext", new TelegramChannelClient.ChannelInfo(10L, 100L, true, "televipnext"));

        assertTrue(model.isMasterChecked());
        assertTrue(model.hasPendingJoins());

        assertTrue(model.toggleMaster(false));
        assertFalse(model.hasPendingJoins());
        assertFalse(model.isMasterChecked());
        assertTrue(model.pendingJoinTargets().isEmpty());
    }

    @Test
    public void communitySelectionModel_uncheckingRemainingChildrenUnchecksMaster() {
        WelcomeGate.CommunitySelectionModel model = WelcomeGate.CommunitySelectionModel.createDefault();
        model.markPeerInfo("televipnext", new TelegramChannelClient.ChannelInfo(10L, 100L, true, "televipnext"));

        assertTrue(model.toggleEntry(1, false));
        assertTrue(model.isMasterChecked());
        assertTrue(model.toggleEntry(2, false));
        assertFalse(model.isMasterChecked());
        assertTrue(model.pendingJoinTargets().isEmpty());
    }

    @Test
    public void communitySelectionModel_asyncMembershipArrivalDoesNotRecheckDeselectedMaster() {
        WelcomeGate.CommunitySelectionModel model = WelcomeGate.CommunitySelectionModel.createDefault();
        assertTrue(model.toggleMaster(false));
        assertFalse(model.isMasterChecked());
        assertTrue(model.pendingJoinTargets().isEmpty());

        assertTrue(model.markPeerInfo(
                "televipnext", new TelegramChannelClient.ChannelInfo(10L, 100L, true, "televipnext")));
        assertEquals(1, model.activeCount());
        assertFalse(model.isMasterChecked());
        assertTrue(model.pendingJoinTargets().isEmpty());
    }
}
