package com.magiii.televipnext.features.ghost;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GhostUnifiedTest {

    @SuppressWarnings("unused")
    private static class FakeInputPeer {
        long user_id;
        long chat_id;
        long channel_id;

        static FakeInputPeer user(long id) { FakeInputPeer p = new FakeInputPeer(); p.user_id = id; return p; }
        static FakeInputPeer chat(long id) { FakeInputPeer p = new FakeInputPeer(); p.chat_id = id; return p; }
        static FakeInputPeer channel(long id) { FakeInputPeer p = new FakeInputPeer(); p.channel_id = id; return p; }
    }

    @SuppressWarnings("unused")
    private static class FakeInputEncryptedChat {
        int chat_id;
        long access_hash;
        FakeInputEncryptedChat(int chatId, long ah) { this.chat_id = chatId; this.access_hash = ah; }
    }

    @SuppressWarnings("unused")
    private static class TL_sendMessageTypingAction {}
    @SuppressWarnings("unused")
    private static class TL_sendMessageCancelAction {}
    @SuppressWarnings("unused")
    private static class TL_sendMessageRecordAudioAction {}
    @SuppressWarnings("unused")
    private static class TL_sendMessageRecordVideoAction {}
    @SuppressWarnings("unused")
    private static class TL_sendMessageRecordRoundAction {}
    @SuppressWarnings("unused")
    private static class TL_sendMessageUploadPhotoAction {}

    @SuppressWarnings("unused")
    private static class TL_messages_setTyping {
        FakeInputPeer peer;
        Object action;
        TL_messages_setTyping(FakeInputPeer peer, Object action) { this.peer = peer; this.action = action; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_setEncryptedTyping {
        FakeInputEncryptedChat peer;
        boolean typing;
        TL_messages_setEncryptedTyping(FakeInputEncryptedChat peer, boolean typing) { this.peer = peer; this.typing = typing; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readEncryptedHistory {
        FakeInputEncryptedChat peer;
        int max_date;
        TL_messages_readEncryptedHistory(FakeInputEncryptedChat peer, int maxDate) { this.peer = peer; this.max_date = maxDate; }
    }

    @SuppressWarnings("unused")
    private static class TL_stories_readStories {
        FakeInputPeer peer;
        TL_stories_readStories(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendEncrypted {
        FakeInputEncryptedChat peer;
        TL_messages_sendEncrypted(FakeInputEncryptedChat peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class FakeInputReplyTo {
        int reply_to_msg_id;
        int top_msg_id;
        FakeInputReplyTo(int replyToMsgId, int topMsgId) {
            this.reply_to_msg_id = replyToMsgId;
            this.top_msg_id = topMsgId;
        }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendMessage {
        FakeInputPeer peer;
        FakeInputReplyTo reply_to;
        TL_messages_sendMessage(FakeInputPeer peer) { this.peer = peer; }
        TL_messages_sendMessage(FakeInputPeer peer, FakeInputReplyTo replyTo) {
            this.peer = peer;
            this.reply_to = replyTo;
        }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendReaction {
        FakeInputPeer peer;
        TL_messages_sendReaction(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendPaidReaction {
        FakeInputPeer peer;
        TL_messages_sendPaidReaction(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_forwardMessages {
        FakeInputPeer to_peer;
        int top_msg_id;
        TL_messages_forwardMessages(FakeInputPeer toPeer) { this.to_peer = toPeer; }
        TL_messages_forwardMessages(FakeInputPeer toPeer, int topMsgId) {
            this.to_peer = toPeer;
            this.top_msg_id = topMsgId;
        }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendInlineBotResult {
        FakeInputPeer peer;
        TL_messages_sendInlineBotResult(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_editMessage {
        FakeInputPeer peer;
        TL_messages_editMessage(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendVote {
        FakeInputPeer peer;
        TL_messages_sendVote(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendScheduledMessages {
        FakeInputPeer peer;
        TL_messages_sendScheduledMessages(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_sendQuickReplyMessages {
        FakeInputPeer peer;
        TL_messages_sendQuickReplyMessages(FakeInputPeer peer) { this.peer = peer; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readMessageContents {
        java.util.List<Integer> id = Collections.singletonList(42);
    }

    @Before
    public void setUp() {
        GhostConfig.resetForTest();
        OutgoingReadTimeStore.resetForTest();
    }

    @After
    public void tearDown() {
        GhostConfig.resetForTest();
        OutgoingReadTimeStore.resetForTest();
    }

    @Test
    public void policyRespectsGranularScopesAndMarkReadAfterSendGate() {
        GhostConfig.Snapshot privateOnly = new GhostConfig.Snapshot(
                false, true, false, false, true, false, true, false, false, false);

        assertTrue(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.READ_RECEIPT));
        assertTrue(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.SECRET, GhostPolicy.Capability.READ_RECEIPT));
        assertFalse(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.READ_RECEIPT));
        assertFalse(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.CHANNEL, GhostPolicy.Capability.READ_RECEIPT));

        // MarkReadAfterSend only fires when READ_RECEIPT is actually hidden for that scope
        assertTrue(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_AFTER_SEND));
        assertFalse(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.MARK_READ_AFTER_SEND));
        assertFalse(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.CHANNEL, GhostPolicy.Capability.MARK_READ_AFTER_SEND));

        // Granular typing: text hidden, recording inherited from media=false, media allowed
        assertTrue(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.TYPING_TEXT));
        assertFalse(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.TYPING_RECORDING));
        assertFalse(GhostPolicy.shouldHide(privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.TYPING_MEDIA));

        // Recording & media upload toggle independently in 11-arg snapshot
        GhostConfig.Snapshot recordingOnly = new GhostConfig.Snapshot(
                false, false, false, false, false, false, false, true, false, false, false);
        assertFalse(GhostPolicy.shouldHide(recordingOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_TEXT));
        assertTrue(GhostPolicy.shouldHide(recordingOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_RECORDING));
        assertFalse(GhostPolicy.shouldHide(recordingOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_MEDIA));
    }

    @Test
    public void perChatOverridesBeatGlobalSettings() {
        GhostConfig.Snapshot allOn = new GhostConfig.Snapshot(
                false, true, true, true, true, false, true, true, true, true);
        GhostConfig.Snapshot allOff = new GhostConfig.Snapshot(
                false, false, false, false, false, false, false, false, false, false);
        GhostConfig.Snapshot onlyMarkAfterSend = new GhostConfig.Snapshot(
                false, false, false, false, true, false, false, false, false, false);

        // Always Visible disables everything in that chat even when all globals are ON
        for (GhostPolicy.Capability cap : GhostPolicy.Capability.values()) {
            assertFalse(GhostPolicy.shouldHide(allOn, GhostConfig.OVERRIDE_ALWAYS_VISIBLE, GhostPolicy.ChatScope.PRIVATE, cap));
        }

        // Force Ghost hides read, typing text, typing media, and story view even when all globals are OFF
        assertTrue(GhostPolicy.shouldHide(allOff, GhostConfig.OVERRIDE_FORCE_GHOST, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.READ_RECEIPT));
        assertTrue(GhostPolicy.shouldHide(allOff, GhostConfig.OVERRIDE_FORCE_GHOST, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.TYPING_TEXT));
        assertTrue(GhostPolicy.shouldHide(allOff, GhostConfig.OVERRIDE_FORCE_GHOST, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.TYPING_MEDIA));
        assertTrue(GhostPolicy.shouldHide(allOff, GhostConfig.OVERRIDE_FORCE_GHOST, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.STORY_VIEW));
        assertFalse(GhostPolicy.shouldHide(allOff, GhostConfig.OVERRIDE_FORCE_GHOST, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.MARK_READ_AFTER_SEND));
        assertTrue(GhostPolicy.shouldHide(onlyMarkAfterSend, GhostConfig.OVERRIDE_FORCE_GHOST, GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.MARK_READ_AFTER_SEND));
    }

    @Test
    public void encryptedDialogIdRoundTripHandlesSignedAndUnsignedIds() {
        int[] ids = {1, 42, 123456789, -1, Integer.MIN_VALUE + 5};
        for (int chatId : ids) {
            long did = GhostPeerResolver.makeEncryptedDialogId(chatId);
            assertTrue("Expected encrypted dialog flag for " + chatId, GhostPeerResolver.isEncryptedDialog(did));
            assertEquals(chatId, GhostPeerResolver.getEncryptedChatId(did));
        }
        assertFalse(GhostPeerResolver.isEncryptedDialog(0L));
        assertFalse(GhostPeerResolver.isEncryptedDialog(12345L));
        assertFalse(GhostPeerResolver.isEncryptedDialog(-1001234567890L));
    }

    @Test
    public void configOverridesRoundTripAndMutualExclusion() {
        Map<Long, GhostConfig.OverrideEntry> map = new LinkedHashMap<>();
        map.put(111L, new GhostConfig.OverrideEntry(111L, GhostConfig.OVERRIDE_FORCE_GHOST, "Alice"));
        map.put(-222L, new GhostConfig.OverrideEntry(-222L, GhostConfig.OVERRIDE_ALWAYS_VISIBLE, "Work Group"));

        String json = GhostConfig.serializeOverrides(map);
        Map<Long, GhostConfig.OverrideEntry> parsed = GhostConfig.parseOverrides(json);
        assertEquals(2, parsed.size());
        assertEquals(GhostConfig.OVERRIDE_FORCE_GHOST, parsed.get(111L).mode);
        assertEquals("Alice", parsed.get(111L).title);
        assertEquals(GhostConfig.OVERRIDE_ALWAYS_VISIBLE, parsed.get(-222L).mode);
        assertEquals("Work Group", parsed.get(-222L).title);

        // Switching a chat's mode replaces the previous mode rather than duplicating
        GhostConfig.putOverrideForTest(111L, GhostConfig.OVERRIDE_FORCE_GHOST, "Alice");
        assertEquals(1, GhostConfig.getForceGhostDialogs().size());
        assertEquals(0, GhostConfig.getAlwaysVisibleDialogs().size());
        assertEquals(1, GhostConfig.getTotalOverrideCount());

        GhostConfig.putOverrideForTest(111L, GhostConfig.OVERRIDE_ALWAYS_VISIBLE, "Alice");
        assertEquals(0, GhostConfig.getForceGhostDialogs().size());
        assertEquals(1, GhostConfig.getAlwaysVisibleDialogs().size());

        GhostConfig.putOverrideForTest(111L, GhostConfig.OVERRIDE_DEFAULT, null);
        assertEquals(0, GhostConfig.getTotalOverrideCount());
    }

    @Test
    public void classifierSplitsTypingActionsEncryptedRpcsAndStories() {
        GhostRpcClassifier.RpcInfo typingText = GhostRpcClassifier.classify(
                new TL_messages_setTyping(FakeInputPeer.user(77L), new TL_sendMessageTypingAction()), 0);
        assertEquals(GhostRpcClassifier.Kind.TYPING_TEXT, typingText.kind);
        assertEquals(77L, typingText.dialogId);

        GhostRpcClassifier.RpcInfo recAudio = GhostRpcClassifier.classify(
                new TL_messages_setTyping(FakeInputPeer.chat(88L), new TL_sendMessageRecordAudioAction()), 0);
        assertEquals(GhostRpcClassifier.Kind.TYPING_RECORDING, recAudio.kind);
        assertEquals(-88L, recAudio.dialogId);

        GhostRpcClassifier.RpcInfo recVideo = GhostRpcClassifier.classify(
                new TL_messages_setTyping(FakeInputPeer.chat(88L), new TL_sendMessageRecordVideoAction()), 0);
        assertEquals(GhostRpcClassifier.Kind.TYPING_RECORDING, recVideo.kind);

        GhostRpcClassifier.RpcInfo recRound = GhostRpcClassifier.classify(
                new TL_messages_setTyping(FakeInputPeer.user(77L), new TL_sendMessageRecordRoundAction()), 0);
        assertEquals(GhostRpcClassifier.Kind.TYPING_RECORDING, recRound.kind);

        GhostRpcClassifier.RpcInfo typingMedia = GhostRpcClassifier.classify(
                new TL_messages_setTyping(FakeInputPeer.chat(88L), new TL_sendMessageUploadPhotoAction()), 0);
        assertEquals(GhostRpcClassifier.Kind.TYPING_MEDIA, typingMedia.kind);
        assertEquals(-88L, typingMedia.dialogId);

        GhostRpcClassifier.RpcInfo typingCancel = GhostRpcClassifier.classify(
                new TL_messages_setTyping(FakeInputPeer.user(77L), new TL_sendMessageCancelAction()), 0);
        assertEquals(GhostRpcClassifier.Kind.TYPING_CANCEL, typingCancel.kind);

        FakeInputEncryptedChat enc = new FakeInputEncryptedChat(555, 9999L);
        long expectedEncDid = GhostPeerResolver.makeEncryptedDialogId(555);

        GhostRpcClassifier.RpcInfo encRead = GhostRpcClassifier.classify(
                new TL_messages_readEncryptedHistory(enc, 1700000000), 0);
        assertEquals(GhostRpcClassifier.Kind.READ_ENCRYPTED_HISTORY, encRead.kind);
        assertEquals(expectedEncDid, encRead.dialogId);
        assertTrue(encRead.encrypted);

        GhostRpcClassifier.RpcInfo encTyping = GhostRpcClassifier.classify(
                new TL_messages_setEncryptedTyping(enc, true), 0);
        assertEquals(GhostRpcClassifier.Kind.TYPING_TEXT, encTyping.kind);
        assertEquals(expectedEncDid, encTyping.dialogId);

        GhostRpcClassifier.RpcInfo encSend = GhostRpcClassifier.classify(
                new TL_messages_sendEncrypted(enc), 0);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE, encSend.kind);
        assertEquals(expectedEncDid, encSend.dialogId);

        GhostRpcClassifier.RpcInfo cloudMsg = GhostRpcClassifier.classify(
                new TL_messages_sendMessage(FakeInputPeer.user(77L)), 0);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE, cloudMsg.kind);
        assertEquals(77L, cloudMsg.dialogId);

        GhostRpcClassifier.RpcInfo reaction = GhostRpcClassifier.classify(
                new TL_messages_sendReaction(FakeInputPeer.chat(88L)), 0);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_REACTION, reaction.kind);
        assertEquals(-88L, reaction.dialogId);

        GhostRpcClassifier.RpcInfo paidReaction = GhostRpcClassifier.classify(
                new TL_messages_sendPaidReaction(FakeInputPeer.channel(1234L)), 0);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_REACTION, paidReaction.kind);
        assertEquals(-1234L, paidReaction.dialogId);

        GhostRpcClassifier.RpcInfo story = GhostRpcClassifier.classify(
                new TL_stories_readStories(FakeInputPeer.user(99L)), 0);
        assertEquals(GhostRpcClassifier.Kind.STORY_VIEW, story.kind);
        assertEquals(99L, story.dialogId);
    }

    @Test
    public void allowlistIsSingleUseByObjectIdentity() {
        Object req1 = new Object();
        Object req2 = new Object();
        GhostRpcClassifier.allowRequest(req1);
        assertTrue(GhostRpcClassifier.consumeAllowedRequest(req1));
        assertFalse(GhostRpcClassifier.consumeAllowedRequest(req1));
        assertFalse(GhostRpcClassifier.consumeAllowedRequest(req2));
    }

    @Test
    public void masterPauseDisablesAllCapabilitiesIncludingForceGhostAndCustom() {
        GhostConfig.Snapshot pausedAllOn = new GhostConfig.Snapshot(
                true, true, true, true, true, false, true, true, true, true);
        GhostConfig.OverrideEntry force = new GhostConfig.OverrideEntry(
                10L, GhostConfig.OVERRIDE_FORCE_GHOST, "Force");
        GhostConfig.OverrideEntry custom = new GhostConfig.OverrideEntry(
                20L, GhostConfig.OVERRIDE_CUSTOM, GhostConfig.CAP_READ | GhostConfig.CAP_TYPING_TEXT, 0, "Custom");

        for (GhostPolicy.Capability cap : GhostPolicy.Capability.values()) {
            assertFalse(GhostPolicy.shouldHide(pausedAllOn, (GhostConfig.OverrideEntry) null, GhostPolicy.ChatScope.PRIVATE, cap));
            assertFalse(GhostPolicy.shouldHide(pausedAllOn, force, GhostPolicy.ChatScope.PRIVATE, cap));
            assertFalse(GhostPolicy.shouldHide(pausedAllOn, custom, GhostPolicy.ChatScope.PRIVATE, cap));
        }
    }

    @Test
    public void granularCustomOverrideControlsEachCapabilityIndependently() {
        // Global: hideSeenPrivate=false, hideTypingText=true, hideTypingMedia=true, hideStoryView=false, markReadAfterSend=true
        GhostConfig.Snapshot cfg = new GhostConfig.Snapshot(
                false, false, false, false, true, false, true, true, false, false);

        // Custom for this chat: Hide Read, Show Typing Text, Hide Recording, Default Media Upload, Hide Stories
        GhostConfig.OverrideEntry custom = new GhostConfig.OverrideEntry(
                42L,
                GhostConfig.OVERRIDE_CUSTOM,
                GhostConfig.CAP_READ | GhostConfig.CAP_TYPING_RECORDING | GhostConfig.CAP_STORY,
                GhostConfig.CAP_TYPING_TEXT,
                "Boss");

        assertTrue(GhostPolicy.shouldHide(cfg, custom, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.READ_RECEIPT));
        assertFalse(GhostPolicy.shouldHide(cfg, custom, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_TEXT));
        assertTrue(GhostPolicy.shouldHide(cfg, custom, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_RECORDING));
        assertTrue(GhostPolicy.shouldHide(cfg, custom, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_MEDIA)); // inherits global true
        assertTrue(GhostPolicy.shouldHide(cfg, custom, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.STORY_VIEW));
        assertTrue(GhostPolicy.shouldHide(cfg, custom, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_AFTER_SEND));

        // Recording can be explicitly revealed in custom mode even while Media remains hidden globally
        GhostConfig.OverrideEntry showRecOnly = new GhostConfig.OverrideEntry(
                44L, GhostConfig.OVERRIDE_CUSTOM, 0, GhostConfig.CAP_TYPING_RECORDING, "Voice Friend");
        assertFalse(GhostPolicy.shouldHide(cfg, showRecOnly, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_RECORDING));
        assertTrue(GhostPolicy.shouldHide(cfg, showRecOnly, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_MEDIA));

        // If custom explicitly shows Read, MARK_READ_AFTER_SEND must NOT fire
        GhostConfig.Snapshot allReadOn = new GhostConfig.Snapshot(
                false, true, true, true, true, false, true, true, true, true);
        GhostConfig.OverrideEntry showReadOnly = new GhostConfig.OverrideEntry(
                43L, GhostConfig.OVERRIDE_CUSTOM, 0, GhostConfig.CAP_READ, "Partner");
        assertFalse(GhostPolicy.shouldHide(allReadOn, showReadOnly, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.READ_RECEIPT));
        assertFalse(GhostPolicy.shouldHide(allReadOn, showReadOnly, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_AFTER_SEND));
        assertTrue(GhostPolicy.shouldHide(allReadOn, showReadOnly, GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.TYPING_TEXT));
    }

    @Test
    public void customOverrideSerializationAndLegacyThreeColumnParsing() {
        Map<Long, GhostConfig.OverrideEntry> map = new LinkedHashMap<>();
        map.put(50L, new GhostConfig.OverrideEntry(
                50L, GhostConfig.OVERRIDE_CUSTOM, GhostConfig.CAP_READ, GhostConfig.CAP_TYPING_TEXT, "Custom Chat"));
        map.put(60L, new GhostConfig.OverrideEntry(
                60L, GhostConfig.OVERRIDE_FORCE_GHOST, "Ghost Chat"));

        String encoded = GhostConfig.serializeOverrides(map);
        Map<Long, GhostConfig.OverrideEntry> parsed = GhostConfig.parseOverrides(encoded);
        assertEquals(2, parsed.size());
        assertEquals(GhostConfig.OVERRIDE_CUSTOM, parsed.get(50L).mode);
        assertEquals(GhostConfig.CAP_READ, parsed.get(50L).hideMask);
        assertEquals(GhostConfig.CAP_TYPING_TEXT, parsed.get(50L).showMask);
        assertEquals("Custom Chat", parsed.get(50L).title);
        assertEquals(GhostConfig.OVERRIDE_FORCE_GHOST, parsed.get(60L).mode);
        assertTrue(GhostConfig.parseOverrides("777\t1\tLegacy Friend").isEmpty());
    }

    @Test
    public void briefDialogReadAllowlistPermitsAndExpiresCleanly() {
        GhostRpcClassifier.clearBriefDialogReadsForTest();
        assertFalse(GhostRpcClassifier.isDialogReadAllowedBriefly(999L));
        GhostRpcClassifier.allowDialogReadBriefly(999L, 5000L);
        assertTrue(GhostRpcClassifier.isDialogReadAllowedBriefly(999L));
        assertFalse(GhostRpcClassifier.isDialogReadAllowedBriefly(1000L));
        GhostRpcClassifier.clearBriefDialogReadsForTest();
    }

    @Test
    public void chatAndDialogsMenuIds_fitSignedByteRangeAndDoNotCollideWithExistingChatMenus() {
        // Existing ChatActivity overflow sub-item IDs:
        // ChatNavigationHelper (-117, -118), MessageFilterHooks (-119), ShowDeletedMessages Vault (-120).
        int[] reserved = {-117, -118, -119, -120};
        int[] ghostIds = {
                GhostQuickToggle.ID_DIALOGS_MARK_READ,
                GhostQuickToggle.ID_DIALOGS_GHOST_MODE
        };
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int r : reserved) seen.add(r);
        for (int id : ghostIds) {
            assertTrue("ID must fit signed byte (-128..-2): " + id, id >= -128 && id <= -2);
            assertTrue("Menu ID collision detected for " + id, seen.add(id));
        }
    }

    @Test
    public void markReadOnReaction_isIndependentFromMarkReadAfterSendAndHonorsOverrides() {
        // HideSeen Private ON, MarkReadAfterSend OFF, MarkReadOnReaction ON
        GhostConfig.Snapshot reactionOnly = new GhostConfig.Snapshot(
                false, true, false, false, false, true, false, false, false, false);

        assertFalse(GhostPolicy.shouldHide(reactionOnly, GhostConfig.OVERRIDE_DEFAULT,
                GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_AFTER_SEND));
        assertTrue(GhostPolicy.shouldHide(reactionOnly, GhostConfig.OVERRIDE_DEFAULT,
                GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_ON_REACTION));
        assertFalse(GhostPolicy.shouldHide(reactionOnly, GhostConfig.OVERRIDE_DEFAULT,
                GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.MARK_READ_ON_REACTION));

        // Force Ghost in a group enables MarkReadOnReaction when toggle is ON
        assertTrue(GhostPolicy.shouldHide(reactionOnly, GhostConfig.OVERRIDE_FORCE_GHOST,
                GhostPolicy.ChatScope.GROUP, GhostPolicy.Capability.MARK_READ_ON_REACTION));

        // Always Visible disables MarkReadOnReaction
        assertFalse(GhostPolicy.shouldHide(reactionOnly, GhostConfig.OVERRIDE_ALWAYS_VISIBLE,
                GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_ON_REACTION));

        // Custom override showing Read suppresses MarkReadOnReaction
        GhostConfig.OverrideEntry showRead = new GhostConfig.OverrideEntry(
                10L, GhostConfig.OVERRIDE_CUSTOM, 0, GhostConfig.CAP_READ, "Peer");
        assertFalse(GhostPolicy.shouldHide(reactionOnly, showRead,
                GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_ON_REACTION));

        // Master Pause disables MarkReadOnReaction
        GhostConfig.Snapshot paused = new GhostConfig.Snapshot(
                true, true, true, true, true, true, true, true, true, true);
        assertFalse(GhostPolicy.shouldHide(paused, GhostConfig.OVERRIDE_FORCE_GHOST,
                GhostPolicy.ChatScope.PRIVATE, GhostPolicy.Capability.MARK_READ_ON_REACTION));
    }

    @Test
    public void timedMasterPause_tracksRemainingTimeAndAutoResumesAtDeadline() {
        long t0 = 1_700_000_000_000L;
        GhostConfig.setNowMsForTest(t0);
        assertFalse(GhostConfig.isMasterPaused());
        assertEquals(0L, GhostConfig.getMasterPauseRemainingMs());

        GhostConfig.pauseMasterFor(GhostConfig.PAUSE_15_MIN_MS);
        assertTrue(GhostConfig.isMasterPaused());
        assertEquals(GhostConfig.PAUSE_15_MIN_MS, GhostConfig.getMasterPauseRemainingMs());
        assertEquals("15m", GhostConfig.formatRemainingDuration(GhostConfig.getMasterPauseRemainingMs()));

        // Advance 14m 30s -> still paused with < 1m remaining
        GhostConfig.setNowMsForTest(t0 + GhostConfig.PAUSE_15_MIN_MS - 30_000L);
        assertTrue(GhostConfig.isMasterPaused());
        assertEquals(30_000L, GhostConfig.getMasterPauseRemainingMs());
        assertEquals("< 1m", GhostConfig.formatRemainingDuration(GhostConfig.getMasterPauseRemainingMs()));

        // Advance to exact deadline -> auto-resumes transparently
        GhostConfig.setNowMsForTest(t0 + GhostConfig.PAUSE_15_MIN_MS);
        assertFalse(GhostConfig.isMasterPaused());
        assertEquals(0L, GhostConfig.getMasterPauseRemainingMs());

        // Formatting edge cases
        assertEquals("", GhostConfig.formatRemainingDuration(0L));
        assertEquals("1m", GhostConfig.formatRemainingDuration(60_000L));
        assertEquals("30m", GhostConfig.formatRemainingDuration(GhostConfig.PAUSE_30_MIN_MS));
        assertEquals("1h", GhostConfig.formatRemainingDuration(GhostConfig.PAUSE_1_HOUR_MS));
        assertEquals("1h 15m", GhostConfig.formatRemainingDuration(GhostConfig.PAUSE_1_HOUR_MS + GhostConfig.PAUSE_15_MIN_MS));
    }

    @Test
    public void outgoingReadTimeStore_tracksRangesServerHarvestBaselineAndSerialization() {
        int acc = 0;
        long dialog = 12345L;

        // 1. Cold unknown baseline: only tags the exact top message (no false hits on ancient messages)
        assertTrue(OutgoingReadTimeStore.recordLiveOutboxAdvance(acc, dialog, 0, false, 500, 1_700_000_100L));
        assertNull(OutgoingReadTimeStore.lookup(acc, dialog, 499, 1_700_000_000L));
        OutgoingReadTimeStore.ReadRecord r500 = OutgoingReadTimeStore.lookup(acc, dialog, 500, 1_700_000_050L);
        assertNotNull(r500);
        assertEquals(1_700_000_100L, r500.readAtSec);
        assertEquals(OutgoingReadTimeStore.SOURCE_LIVE, r500.source);

        // 2. Subsequent batch advance (500 -> 503): tags 501, 502, 503
        assertTrue(OutgoingReadTimeStore.recordLiveOutboxAdvance(acc, dialog, 500, true, 503, 1_700_000_250L));
        assertEquals(1_700_000_250L, OutgoingReadTimeStore.lookup(acc, dialog, 501, 1_700_000_120L).readAtSec);
        assertEquals(1_700_000_250L, OutgoingReadTimeStore.lookup(acc, dialog, 503, 1_700_000_200L).readAtSec);
        assertNull(OutgoingReadTimeStore.lookup(acc, dialog, 504, 1_700_000_260L));

        // 3. Duplicate or backward update is ignored
        assertFalse(OutgoingReadTimeStore.recordLiveOutboxAdvance(acc, dialog, 500, true, 503, 1_700_000_999L));
        assertFalse(OutgoingReadTimeStore.recordLiveOutboxAdvance(acc, dialog, 490, true, 502, 1_700_000_999L));

        // 4. Exact server TL_outboxReadDate overrides live range for that specific message
        assertTrue(OutgoingReadTimeStore.recordExactServerReadDate(acc, dialog, 502, 1_700_000_247L));
        OutgoingReadTimeStore.ReadRecord r502 = OutgoingReadTimeStore.lookup(acc, dialog, 502, 1_700_000_150L);
        assertNotNull(r502);
        assertEquals(1_700_000_247L, r502.readAtSec);
        assertEquals(OutgoingReadTimeStore.SOURCE_SERVER, r502.source);
        // Neighbors still use the live range
        assertEquals(1_700_000_250L, OutgoingReadTimeStore.lookup(acc, dialog, 501, 1_700_000_120L).readAtSec);

        // 5. Skew guard rejects read timestamp > 60s before sentAtSec
        assertNull(OutgoingReadTimeStore.lookup(acc, dialog, 501, 1_700_000_500L));

        // 6. Reliable baseline 0 (brand-new chat) tags all messages 1..3
        long newChat = 99999L;
        assertTrue(OutgoingReadTimeStore.recordLiveOutboxAdvance(acc, newChat, 0, true, 3, 1_700_001_000L));
        assertNotNull(OutgoingReadTimeStore.lookup(acc, newChat, 1, 1_700_000_900L));
        assertNotNull(OutgoingReadTimeStore.lookup(acc, newChat, 3, 1_700_000_950L));

        // 7. Seeded baseline before live update
        long seededChat = 77777L;
        OutgoingReadTimeStore.seedBaselineIfUnknown(acc, seededChat, 100);
        assertNull(OutgoingReadTimeStore.lookup(acc, seededChat, 100, 0L));
        assertTrue(OutgoingReadTimeStore.recordLiveOutboxAdvance(acc, seededChat, 0, false, 102, 1_700_002_000L));
        assertNull(OutgoingReadTimeStore.lookup(acc, seededChat, 100, 0L));
        assertEquals(1_700_002_000L, OutgoingReadTimeStore.lookup(acc, seededChat, 101, 0L).readAtSec);
        assertEquals(1_700_002_000L, OutgoingReadTimeStore.lookup(acc, seededChat, 102, 0L).readAtSec);

        // 8. Serialization round-trip
        Map<Long, OutgoingReadTimeStore.DialogReadHistory> raw = new LinkedHashMap<>();
        OutgoingReadTimeStore.DialogReadHistory h = new OutgoingReadTimeStore.DialogReadHistory();
        h.lastKnownOutboxKey = 503;
        h.ranges.add(new OutgoingReadTimeStore.ReadRecord(500, 503, 1_700_000_250L, OutgoingReadTimeStore.SOURCE_LIVE));
        h.ranges.add(new OutgoingReadTimeStore.ReadRecord(501, 502, 1_700_000_247L, OutgoingReadTimeStore.SOURCE_SERVER));
        raw.put(dialog, h);
        String encoded = OutgoingReadTimeStore.serializeAccount(raw);
        LinkedHashMap<Long, OutgoingReadTimeStore.DialogReadHistory> decoded = OutgoingReadTimeStore.parseAccount(encoded);
        assertEquals(1, decoded.size());
        assertEquals(503, decoded.get(dialog).lastKnownOutboxKey);
        assertEquals(2, decoded.get(dialog).ranges.size());
        assertEquals(OutgoingReadTimeStore.SOURCE_SERVER, decoded.get(dialog).ranges.get(1).source);

        // 9. Delta formatting
        assertEquals("45s", OutgoingReadTimeStore.formatReadDelta(1000L, 1045L));
        assertEquals("2m", OutgoingReadTimeStore.formatReadDelta(1000L, 1120L));
        assertEquals("2m 15s", OutgoingReadTimeStore.formatReadDelta(1000L, 1135L));
        assertEquals("3h 5m", OutgoingReadTimeStore.formatReadDelta(1000L, 1000L + 3 * 3600L + 5 * 60L));
        assertEquals("2d 4h", OutgoingReadTimeStore.formatReadDelta(1000L, 1000L + 2 * 86400L + 4 * 3600L));
        assertEquals("", OutgoingReadTimeStore.formatReadDelta(2000L, 1000L));
    }

    @Test
    public void ghostOptionsAndExceptionsSummary_formatsCountsAndRespectsConcealedDialogs() {
        assertEquals("0/4", GhostConfig.formatOptionsAndExceptionsSummary(0, 4, 0));
        assertEquals("2/4", GhostConfig.formatOptionsAndExceptionsSummary(2, 4, 0));
        assertEquals("2/4 \u00B7 +3", GhostConfig.formatOptionsAndExceptionsSummary(2, 4, 3));
        assertEquals("4/4 \u00B7 +1", GhostConfig.formatOptionsAndExceptionsSummary(4, 4, 1));

        GhostConfig.setChatOverride(1001L, GhostConfig.OVERRIDE_FORCE_GHOST, "Alice");
        GhostConfig.setChatOverride(1002L, GhostConfig.OVERRIDE_ALWAYS_VISIBLE, "Secret Bob");
        GhostConfig.setCustomChatOverride(1003L, GhostConfig.CAP_READ, 0, "Custom Group");

        assertEquals(3, GhostConfig.getTotalOverrideCount());
        assertEquals(3, GhostConfig.getVisibleOverrideCount(null));
        assertEquals(3, GhostConfig.getVisibleOverrideCount(Collections.emptySet()));
        assertEquals(2, GhostConfig.getVisibleOverrideCount(Collections.singleton(1002L)));
    }

    @Test
    public void avatarContainerWidthClamp_preventsOverflowInLiquidGlassAndClassicActionBars() {
        // Liquid Glass 2-icon [Ghost + ⋮] on 1080px (432dp @ 2.5x) screen:
        // passed = 820, actionBarW = 1080, leftMargin = 130, menu = 215, gap = 35 -> 700
        assertEquals(700, GhostChatMenu.clampAvatarContainerWidth(820, 1080, 130, 215, 35, 275));

        // Liquid Glass 3-icon [Call + Ghost + ⋮]: menu = 310 -> 605
        assertEquals(605, GhostChatMenu.clampAvatarContainerWidth(820, 1080, 130, 310, 35, 275));

        // Classic ActionBar 2-icon: passed = 800, actionBarW = 1080, leftMargin = 140, menu = 240, gap = 35 -> 665
        assertEquals(665, GhostChatMenu.clampAvatarContainerWidth(800, 1080, 140, 240, 35, 275));

        // Never widens beyond passedWidth when Telegram already gave a tighter spec
        assertEquals(500, GhostChatMenu.clampAvatarContainerWidth(500, 1080, 130, 215, 35, 275));

        // Honors minWidthPx floor on ultra-narrow split-screen panes
        assertEquals(275, GhostChatMenu.clampAvatarContainerWidth(300, 400, 130, 215, 35, 275));

        // Invalid dimensions pass through untouched
        assertEquals(0, GhostChatMenu.clampAvatarContainerWidth(0, 1080, 130, 215, 35, 275));
        assertEquals(820, GhostChatMenu.clampAvatarContainerWidth(820, 0, 130, 215, 35, 275));
        assertEquals(820, GhostChatMenu.clampAvatarContainerWidth(820, 1080, 130, 0, 35, 275));
    }

    @Test
    public void unknownChatScopeFailsClosedAndExtendedOutgoingRpcsAreClassified() {
        GhostConfig.Snapshot channelsOnly = new GhostConfig.Snapshot(
                false, false, false, true, false, false, false, false, false, false);
        GhostConfig.Snapshot privateOnly = new GhostConfig.Snapshot(
                false, true, false, false, false, false, false, false, false, false);
        GhostConfig.Snapshot allReadOff = new GhostConfig.Snapshot(
                false, false, false, false, false, false, false, false, false, false);

        assertTrue(GhostPolicy.shouldHide(
                channelsOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.UNKNOWN, GhostPolicy.Capability.READ_RECEIPT));
        assertTrue(GhostPolicy.shouldHide(
                channelsOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.GROUP_OR_CHANNEL, GhostPolicy.Capability.READ_RECEIPT));
        assertFalse(GhostPolicy.shouldHide(
                privateOnly, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.GROUP_OR_CHANNEL, GhostPolicy.Capability.READ_RECEIPT));
        assertFalse(GhostPolicy.shouldHide(
                allReadOff, GhostConfig.OVERRIDE_DEFAULT, GhostPolicy.ChatScope.UNKNOWN, GhostPolicy.Capability.READ_RECEIPT));

        assertEquals(GhostPolicy.ChatScope.GROUP_OR_CHANNEL, GhostPeerResolver.resolveChatScope(0, -100123456L));

        GhostRpcClassifier.RpcInfo fwd = GhostRpcClassifier.classify(
                new TL_messages_forwardMessages(FakeInputPeer.channel(555L)), 0);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE, fwd.kind);
        assertEquals(-555L, fwd.dialogId);

        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE,
                GhostRpcClassifier.classify(new TL_messages_sendInlineBotResult(FakeInputPeer.user(11L)), 0).kind);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE,
                GhostRpcClassifier.classify(new TL_messages_editMessage(FakeInputPeer.chat(22L)), 0).kind);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE,
                GhostRpcClassifier.classify(new TL_messages_sendVote(FakeInputPeer.channel(33L)), 0).kind);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE,
                GhostRpcClassifier.classify(new TL_messages_sendScheduledMessages(FakeInputPeer.user(44L)), 0).kind);
        assertEquals(GhostRpcClassifier.Kind.OUTGOING_MESSAGE,
                GhostRpcClassifier.classify(new TL_messages_sendQuickReplyMessages(FakeInputPeer.user(55L)), 0).kind);

        GhostRpcClassifier.RpcInfo unresolvedContents = GhostRpcClassifier.classify(
                new TL_messages_readMessageContents(), 0);
        assertEquals(GhostRpcClassifier.Kind.READ_CONTENTS, unresolvedContents.kind);
        assertEquals(0L, unresolvedContents.dialogId);
        assertEquals(GhostPolicy.ChatScope.UNKNOWN, unresolvedContents.scopeHint);
    }

    @Test
    public void discussionTopicTrackingAndReplyToTopMsgIdExtractionAreScoped() {
        GhostRpcClassifier.clearBlockedDiscussionTopicsForTests();
        try {
            assertEquals(0, GhostRpcClassifier.getBlockedDiscussionTopic(0, -100123L));

            GhostRpcClassifier.recordBlockedDiscussionTopic(0, -100123L, 420);
            assertEquals(420, GhostRpcClassifier.getBlockedDiscussionTopic(0, -100123L));
            assertEquals(0, GhostRpcClassifier.getBlockedDiscussionTopic(1, -100123L));
            assertEquals(0, GhostRpcClassifier.getBlockedDiscussionTopic(0, -100999L));

            GhostRpcClassifier.clearBlockedDiscussionTopic(0, -100123L);
            assertEquals(0, GhostRpcClassifier.getBlockedDiscussionTopic(0, -100123L));

            TL_messages_sendMessage topicReply = new TL_messages_sendMessage(
                    FakeInputPeer.channel(123L), new FakeInputReplyTo(500, 420));
            assertEquals(420, GhostRpcClassifier.extractReplyToTopMsgId(topicReply));
            assertEquals(420, GhostRpcClassifier.classify(topicReply, 0).topMsgId);

            TL_messages_sendMessage normalReply = new TL_messages_sendMessage(
                    FakeInputPeer.channel(123L), new FakeInputReplyTo(500, 0));
            assertEquals(0, GhostRpcClassifier.extractReplyToTopMsgId(normalReply));

            TL_messages_forwardMessages topicFwd = new TL_messages_forwardMessages(
                    FakeInputPeer.channel(123L), 777);
            assertEquals(777, GhostRpcClassifier.extractReplyToTopMsgId(topicFwd));
            assertEquals(0, GhostRpcClassifier.extractReplyToTopMsgId(null));
        } finally {
            GhostRpcClassifier.clearBlockedDiscussionTopicsForTests();
        }
    }

    @Test
    public void cancelDecisionRespectsThreeWaySplitAcrossTextRecordingAndMedia() {
        long now = 1_700_000_000_000L;
        assertFalse(GhostMode.shouldBlockTypingCancel(false, false, false, null, now));
        assertTrue(GhostMode.shouldBlockTypingCancel(true, true, true, now - 1000L, now));
        // Mixed mode: recent allowed action permits cancel within 15s window, blocks stale/absent
        assertFalse(GhostMode.shouldBlockTypingCancel(false, true, false, now - 3000L, now));
        assertTrue(GhostMode.shouldBlockTypingCancel(false, true, false, now - 20_000L, now));
        assertTrue(GhostMode.shouldBlockTypingCancel(false, true, false, null, now));
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readHistory {
        FakeInputPeer peer;
        int max_id;
        TL_messages_readHistory(FakeInputPeer peer, int maxId) { this.peer = peer; this.max_id = maxId; }
    }
    @SuppressWarnings("unused")
    private static class TL_account$updateStatus {
        boolean offline;
        TL_account$updateStatus(boolean offline) { this.offline = offline; }
    }
    @SuppressWarnings("unused") private static class TL_messages_markDialogUnread {}
    @SuppressWarnings("unused") private static class TL_messages_updatePinnedMessage {}
    @SuppressWarnings("unused") private static class TL_stories_sendStory {}
    @SuppressWarnings("unused") private static class TL_stories_sendReaction {}
    @SuppressWarnings("unused") private static class TL_phone$requestCall {}
    @SuppressWarnings("unused") private static class TL_phone$acceptCall {}
    @SuppressWarnings("unused") private static class TL_phone$confirmCall {}
    @SuppressWarnings("unused") private static class TL_messages_createChat {}
    @SuppressWarnings("unused") private static class TL_channels_createChannel {}

    @Test
    public void unifiedServerOnlineDetectionCoversReadsStoriesAndOnlineActivitiesWithoutRecursing() {
        GhostRpcClassifier.RpcInfo readHist = GhostRpcClassifier.classify(
                new TL_messages_readHistory(FakeInputPeer.user(10L), 55), 0);
        assertEquals(GhostRpcClassifier.Kind.READ_HISTORY, readHist.kind);
        assertTrue(readHist.triggersServerOnline);
        assertTrue(GhostMode.shouldScheduleOfflineAfterPassThrough(true, false, readHist));
        assertFalse(GhostMode.shouldScheduleOfflineAfterPassThrough(true, true, readHist));
        assertFalse(GhostMode.shouldScheduleOfflineAfterPassThrough(false, false, readHist));

        GhostRpcClassifier.RpcInfo readContents = GhostRpcClassifier.classify(
                new TL_messages_readMessageContents(), 0);
        assertTrue(readContents.triggersServerOnline);
        assertTrue(GhostMode.shouldScheduleOfflineAfterPassThrough(true, false, readContents));

        GhostRpcClassifier.RpcInfo statusUpdate = GhostRpcClassifier.classify(
                new TL_account$updateStatus(true), 0);
        assertEquals(GhostRpcClassifier.Kind.ONLINE_STATUS, statusUpdate.kind);
        assertFalse(statusUpdate.triggersServerOnline);
        assertFalse(GhostMode.shouldScheduleOfflineAfterPassThrough(true, false, statusUpdate));

        assertFalse(GhostRpcClassifier.doesKindTriggerServerOnline(GhostRpcClassifier.Kind.DIALOG_SYNC));
        assertFalse(GhostRpcClassifier.doesKindTriggerServerOnline(GhostRpcClassifier.Kind.TYPING_CANCEL));
        assertTrue(GhostRpcClassifier.doesKindTriggerServerOnline(GhostRpcClassifier.Kind.STORY_VIEW));
        assertTrue(GhostRpcClassifier.doesKindTriggerServerOnline(GhostRpcClassifier.Kind.DIALOG_CLEANUP));

        Object[] onlineActivities = {
                new TL_messages_markDialogUnread(),
                new TL_messages_updatePinnedMessage(),
                new TL_stories_sendStory(),
                new TL_stories_sendReaction(),
                new TL_phone$requestCall(),
                new TL_phone$acceptCall(),
                new TL_phone$confirmCall(),
                new TL_messages_createChat(),
                new TL_channels_createChannel(),
        };
        for (Object req : onlineActivities) {
            GhostRpcClassifier.RpcInfo info = GhostRpcClassifier.classify(req, 0);
            assertEquals(req.getClass().getSimpleName(), GhostRpcClassifier.Kind.ONLINE_ACTIVITY, info.kind);
            assertTrue(req.getClass().getSimpleName(), info.triggersServerOnline);
            assertTrue(GhostMode.shouldScheduleOfflineAfterPassThrough(true, false, info));
        }
    }

    private static class FakeView extends android.view.View {
        int visibility = VISIBLE;
        float alpha = 1f;

        FakeView() { super(null); }

        @Override public int getVisibility() { return visibility; }
        @Override public float getAlpha() { return alpha; }
    }

    @SuppressWarnings("unused")
    private static class TL_messages_readMentions {
        FakeInputPeer peer;
        TL_messages_readMentions(FakeInputPeer peer) { this.peer = peer; }
    }
    @SuppressWarnings("unused")
    private static class TL_messages_readReactions {
        FakeInputPeer peer;
        TL_messages_readReactions(FakeInputPeer peer) { this.peer = peer; }
    }
    @SuppressWarnings("unused")
    private static class TL_messages_readPollVotes {
        FakeInputPeer peer;
        TL_messages_readPollVotes(FakeInputPeer peer) { this.peer = peer; }
    }
    @SuppressWarnings("unused")
    private static class TL_messages_readSavedHistory {
        FakeInputPeer parent_peer;
        FakeInputPeer peer;
        TL_messages_readSavedHistory(FakeInputPeer parentPeer, FakeInputPeer peer) {
            this.parent_peer = parentPeer;
            this.peer = peer;
        }
    }

    @Test
    public void hideOnlineSubOptionsClassifySubCountersAndSavedHistoryIndependently() {
        GhostRpcClassifier.RpcInfo mentions = GhostRpcClassifier.classify(
                new TL_messages_readMentions(FakeInputPeer.channel(55L)), 0);
        assertEquals(GhostRpcClassifier.Kind.READ_SUBCOUNTER, mentions.kind);
        assertEquals(1, mentions.subCounterKind);
        assertTrue(mentions.triggersServerOnline);
        assertTrue(GhostRpcClassifier.isReadKind(mentions.kind));

        GhostRpcClassifier.RpcInfo reactions = GhostRpcClassifier.classify(
                new TL_messages_readReactions(FakeInputPeer.chat(66L)), 0);
        assertEquals(GhostRpcClassifier.Kind.READ_SUBCOUNTER, reactions.kind);
        assertEquals(2, reactions.subCounterKind);
        assertTrue(reactions.triggersServerOnline);

        GhostRpcClassifier.RpcInfo polls = GhostRpcClassifier.classify(
                new TL_messages_readPollVotes(FakeInputPeer.channel(77L)), 0);
        assertEquals(GhostRpcClassifier.Kind.READ_SUBCOUNTER, polls.kind);
        assertEquals(3, polls.subCounterKind);
        assertTrue(polls.triggersServerOnline);

        GhostRpcClassifier.RpcInfo saved = GhostRpcClassifier.classify(
                new TL_messages_readSavedHistory(FakeInputPeer.user(10L), FakeInputPeer.user(20L)), 0);
        assertEquals(GhostRpcClassifier.Kind.READ_SAVED_HISTORY, saved.kind);
        assertEquals(10L, saved.dialogId);
        assertTrue(saved.triggersServerOnline);
        assertTrue(GhostRpcClassifier.isReadKind(saved.kind));

        // 14-arg Snapshot tracks all 4 HideOnline sub-options independently from HideSeen
        GhostConfig.Snapshot badgesOnly = new GhostConfig.Snapshot(
                false, false, false, false, false, false, false, false, false, false,
                false, false, true, false);
        assertFalse(badgesOnly.isAnyHideSeenEnabled());
        assertFalse(badgesOnly.hideOnlineStatus);
        assertFalse(badgesOnly.hideOnlineAfterAction);
        assertTrue(badgesOnly.hideOnlineReadBadges);
        assertFalse(badgesOnly.hideOnlineSavedMessages);
        assertTrue(badgesOnly.hideOnline);
        assertTrue(badgesOnly.isAnyGlobalActive());

        GhostConfig.Snapshot legacyOff = new GhostConfig.Snapshot(
                false, true, true, true, false, false, false, false, false, false,
                false, false, false, false);
        assertTrue(legacyOff.isAnyHideSeenEnabled());
        assertFalse(legacyOff.hideOnline);
        assertFalse(legacyOff.hideOnlineReadBadges);
        assertFalse(legacyOff.hideOnlineSavedMessages);

        GhostConfig.Snapshot statusAndAfter = new GhostConfig.Snapshot(
                false, false, false, false, false, false, false, false, false, false,
                true, true, false, false);
        assertTrue(statusAndAfter.hideOnlineStatus);
        assertTrue(statusAndAfter.hideOnlineAfterAction);
        assertFalse(statusAndAfter.hideOnlineReadBadges);
        assertFalse(statusAndAfter.hideOnlineSavedMessages);
        assertTrue(statusAndAfter.hideOnline);
    }

    @Test
    public void findVisibleMenuAnchorFallsBackToAttachItemWhenHeaderIsHidden() {
        FakeView header = new FakeView();
        FakeView attach = new FakeView();
        FakeView badge = new FakeView();

        // Header visible -> returns header
        header.visibility = android.view.View.VISIBLE;
        header.alpha = 1f;
        attach.visibility = android.view.View.GONE;
        assertEquals(header, GhostChatMenu.selectVisibleMenuAnchor(header, attach, badge));

        // Header gone while typing, attachItem visible -> returns attachItem
        header.visibility = android.view.View.GONE;
        attach.visibility = android.view.View.VISIBLE;
        attach.alpha = 1f;
        assertEquals(attach, GhostChatMenu.selectVisibleMenuAnchor(header, attach, badge));

        // Badge itself is never selected as its own anchor
        assertNull(GhostChatMenu.selectVisibleMenuAnchor(header, badge, badge));

        // Both gone (search / action mode) -> returns null
        attach.visibility = android.view.View.GONE;
        assertNull(GhostChatMenu.selectVisibleMenuAnchor(header, attach, badge));
    }
}
