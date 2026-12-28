package com.magiii.televipnext.features.chats.automation;

import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class NotificationGuardTest {

    @Test
    public void notificationGuardRulesProtectContactsBotsAndTelegramService() {
        NotificationGuardConfig.State cfg = new NotificationGuardConfig.State();
        cfg.enabled = true;
        cfg.silenceNonContacts = true;
        cfg.ignoreMentionsInMuted = true;

        // Non-contact stranger DM -> silenced
        assertTrue(NotificationGuardConfig.shouldSilenceNonContact(cfg, 999999L, 12345L, false, false, false));
        // Saved contact -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 999999L, 12345L, true, false, false));
        // Bot -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 999999L, 12345L, false, true, false));
        // Telegram 777000 login codes -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 777000L, 12345L, false, false, false));
        // Saved Messages (self) -> audible
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, 12345L, 12345L, false, false, false));
        // Group -> not handled by non-contact rule
        assertFalse(NotificationGuardConfig.shouldSilenceNonContact(cfg, -100123L, 12345L, false, false, false));

        // Muted group mention/reply -> suppressed
        assertTrue(NotificationGuardConfig.shouldSuppressMutedMention(cfg, -100123L, true, true));
        assertFalse(NotificationGuardConfig.shouldSuppressMutedMention(cfg, -100123L, false, true));
        assertFalse(NotificationGuardConfig.shouldSuppressMutedMention(cfg, 999999L, true, true));

        // Round-trip & summary decoupled from session DND
        NotificationGuardConfig.setDndActive(false);
        String json = NotificationGuardConfig.serialize(cfg);
        NotificationGuardConfig.State parsed = NotificationGuardConfig.deserialize(json);
        assertTrue(parsed.enabled && parsed.silenceNonContacts && parsed.ignoreMentionsInMuted);
        assertEquals("On (2/2)", NotificationGuardConfig.formatSummaryLabel(parsed, "On", "Off"));
        NotificationGuardConfig.setDndActive(true);
        try {
            assertEquals("On (2/2)", NotificationGuardConfig.formatSummaryLabel(parsed, "On", "Off"));
        } finally {
            NotificationGuardConfig.setDndActive(false);
        }
    }

    @Test
    public void dndExemptsTelegramServiceLoginCodes() {
        assertFalse(NotificationGuardConfig.shouldSuppressUnderDnd(true, NotificationGuardConfig.TELEGRAM_SERVICE_UID));
        assertTrue(NotificationGuardConfig.shouldSuppressUnderDnd(true, 123456L));
        assertFalse(NotificationGuardConfig.shouldSuppressUnderDnd(false, 123456L));
    }

    @Test
    public void notificationGuardDistinguishesForumTopicsFromReplies() {
        NotificationGuardHooks.ReplyAndTopic plainTopicMsg =
                NotificationGuardHooks.resolveReplyAndTopic(true, true, 55, 0);
        assertFalse(plainTopicMsg.isReply);
        assertEquals(55L, plainTopicMsg.topicId);

        NotificationGuardHooks.ReplyAndTopic replyInTopic =
                NotificationGuardHooks.resolveReplyAndTopic(true, true, 88, 55);
        assertTrue(replyInTopic.isReply);
        assertEquals(55L, replyInTopic.topicId);

        NotificationGuardHooks.ReplyAndTopic normalReply =
                NotificationGuardHooks.resolveReplyAndTopic(true, false, 88, 0);
        assertTrue(normalReply.isReply);
        assertEquals(0L, normalReply.topicId);
    }

    static final class FakeChat {
        final long id;
        final boolean broadcast;

        FakeChat(long id, boolean broadcast) {
            this.id = id;
            this.broadcast = broadcast;
        }
    }

    static final class FakeHostMessagesController3Arg {
        final Map<Long, Object> chats = new HashMap<>();
        int getChatCalls;
        long lastDialogId;
        long lastTopicId;
        FakeChat lastChatArg;
        boolean globalChannelsMuted = true;
        boolean globalGroupsMuted = false;

        public Object getChat(Long id) {
            getChatCalls++;
            return chats.get(id);
        }

        public boolean isDialogMuted(long dialogId, long topicId, FakeChat chat) {
            lastDialogId = dialogId;
            lastTopicId = topicId;
            lastChatArg = chat;
            if (dialogId < 0L && chat != null) {
                return chat.broadcast ? globalChannelsMuted : globalGroupsMuted;
            }
            return false;
        }
    }

    static final class FakeHostMessagesController2Arg {
        long lastDialogId;
        long lastTopicId;
        boolean mutedResult;

        public boolean isDialogMuted(long dialogId, long topicId) {
            lastDialogId = dialogId;
            lastTopicId = topicId;
            return mutedResult;
        }
    }

    @Test
    public void isDialogMutedPassesResolvedChatForGlobalChannelAndGroupMuteCheck() {
        FakeHostMessagesController3Arg raw = new FakeHostMessagesController3Arg();
        FakeChat broadcastChannel = new FakeChat(100123L, true);
        FakeChat unmutedGroup = new FakeChat(200456L, false);
        raw.chats.put(100123L, broadcastChannel);
        raw.chats.put(200456L, unmutedGroup);
        raw.chats.put(999L, "incompatible_object");

        MessagesController mc = new MessagesController(raw);

        // Broadcast channel with global channels muted -> passes FakeChat and resolves true
        assertTrue(NotificationGuardHooks.isDialogMuted(mc, -100123L, 0L));
        assertEquals(-100123L, raw.lastDialogId);
        assertEquals(0L, raw.lastTopicId);
        assertSame(broadcastChannel, raw.lastChatArg);

        // Regular group with global groups enabled -> passes FakeChat and resolves false
        assertFalse(NotificationGuardHooks.isDialogMuted(mc, -200456L, 77L));
        assertEquals(-200456L, raw.lastDialogId);
        assertEquals(77L, raw.lastTopicId);
        assertSame(unmutedGroup, raw.lastChatArg);

        // Incompatible chat object returned by getChat -> safely falls back to null 3rd arg
        assertFalse(NotificationGuardHooks.isDialogMuted(mc, -999L, 0L));
        assertNull(raw.lastChatArg);

        // Positive private DM dialogId -> skips getChat lookup and passes null
        int callsBeforeDm = raw.getChatCalls;
        assertFalse(NotificationGuardHooks.isDialogMuted(mc, 42L, 0L));
        assertEquals(callsBeforeDm, raw.getChatCalls);
        assertNull(raw.lastChatArg);
    }

    @Test
    public void isDialogMutedFallsBackToTwoArgOverloadWhenThreeArgAbsent() {
        FakeHostMessagesController2Arg raw = new FakeHostMessagesController2Arg();
        raw.mutedResult = true;
        MessagesController mc = new MessagesController(raw);

        assertTrue(NotificationGuardHooks.isDialogMuted(mc, -100999L, 12L));
        assertEquals(-100999L, raw.lastDialogId);
        assertEquals(12L, raw.lastTopicId);
    }
}
