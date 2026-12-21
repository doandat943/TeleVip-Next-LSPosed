package com.magiii.televipnext.features.chats.automation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
}
