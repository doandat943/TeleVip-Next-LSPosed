package com.magiii.televipnext.features.chats;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Wave3FeaturesTest {

    @Test
    public void muteBarLabel_classifiesMultilingualLabelsSafely() {
        assertTrue(ChatMuteGuardHooks.isMuteBarLabel("Mute"));
        assertTrue(ChatMuteGuardHooks.isMuteBarLabel("\uFFFC Mute"));
        assertTrue(ChatMuteGuardHooks.isMuteBarLabel("UNMUTE"));
        assertTrue(ChatMuteGuardHooks.isMuteBarLabel("Tắt tiếng"));
        assertTrue(ChatMuteGuardHooks.isMuteBarLabel("\uFFFC Tắt tiếng"));
        assertTrue(ChatMuteGuardHooks.isMuteBarLabel("静音"));
        assertTrue(ChatMuteGuardHooks.isMuteBarLabel("Выключить звук"));
        assertFalse(ChatMuteGuardHooks.isMuteBarLabel("Join Channel"));
        assertFalse(ChatMuteGuardHooks.isMuteBarLabel("\uFFFC Join Channel"));
        assertFalse(ChatMuteGuardHooks.isMuteBarLabel("Start"));
        assertFalse(ChatMuteGuardHooks.isMuteBarLabel("Unblock"));

        assertTrue(ChatMuteGuardHooks.matchesLocalizedMuteLabel(
                "\uFFFC Tắt thông báo", "Tắt thông báo", "Bật thông báo"));
        assertTrue(ChatMuteGuardHooks.matchesLocalizedMuteLabel(
                "Silenciar", "Silenciar", "Ativar som"));
        assertFalse(ChatMuteGuardHooks.matchesLocalizedMuteLabel(
                "Discuss", "Mute", "Unmute"));
    }

    @Test
    public void autoReply_enforcesSafetyGuardsAndCooldown() {
        AutoReplyConfig.State s = new AutoReplyConfig.State();
        s.enabled = true;
        s.replyText = "Away right now";
        s.cooldownMinutes = 30;
        s.privateChatsOnly = true;
        s.ignoreBots = true;
        s.excludedChats.put(999L, "Boss");

        long now = 10_000_000L;
        assertTrue(AutoReplyConfig.shouldAutoReply(s, 12345L, 111L, false, false, 0L, now));
        assertFalse(AutoReplyConfig.shouldAutoReply(s, 12345L, 111L, true, false, 0L, now)); // outgoing
        assertFalse(AutoReplyConfig.shouldAutoReply(s, 111L, 111L, false, false, 0L, now)); // self
        assertFalse(AutoReplyConfig.shouldAutoReply(s, 777000L, 111L, false, false, 0L, now)); // Telegram service
        assertFalse(AutoReplyConfig.shouldAutoReply(s, -100123L, 111L, false, false, 0L, now)); // group
        assertFalse(AutoReplyConfig.shouldAutoReply(s, 12345L, 111L, false, true, 0L, now)); // bot
        assertFalse(AutoReplyConfig.shouldAutoReply(s, 999L, 111L, false, false, 0L, now)); // excluded
        assertFalse(AutoReplyConfig.shouldAutoReply(s, 12345L, 111L, false, false, now - 10 * 60_000L, now)); // within 30m
        assertTrue(AutoReplyConfig.shouldAutoReply(s, 12345L, 111L, false, false, now - 31 * 60_000L, now)); // expired

        // Smart message matching: service skip, anti-ping-pong, and CSV keyword + -word exclusions
        s.keywordFilter = "urgent, -spam";
        assertFalse(AutoReplyConfig.matchesIncomingMessage(s, "urgent ping", true)); // service msg skipped
        assertFalse(AutoReplyConfig.matchesIncomingMessage(s, "  AWAY RIGHT NOW ", false)); // ping-pong skipped
        assertFalse(AutoReplyConfig.matchesIncomingMessage(s, "urgent spam alert", false)); // excluded keyword
        assertTrue(AutoReplyConfig.matchesIncomingMessage(s, "Need urgent help", false));

        AutoReplyConfig.State roundTrip = AutoReplyConfig.deserialize(AutoReplyConfig.serialize(s));
        assertEquals("urgent, -spam", roundTrip.keywordFilter);
    }
}
