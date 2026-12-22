package com.magiii.televipnext.features.chats.automation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatMuteGuardHooksTest {

    @Test
    public void matchesMuteGuardMethodCoversUnobfuscatedAndR8ReorderedSignatures() {
        // Unobfuscated
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "muteDialog", new Class<?>[]{long.class, long.class, boolean.class}, null, null, null));
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "muteUntil", new Class<?>[]{long.class, long.class, int.class}, null, null, null));
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "setDialogNotificationsSettings", new Class<?>[]{long.class, long.class, int.class}, null, null, null));

        // R8 mapped + reordered (long, int, long) on Nekogram/TGWeb/TG/Forkgram
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "H", new Class<?>[]{long.class, long.class, boolean.class}, "H", "I", "U"));
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "I", new Class<?>[]{long.class, int.class, long.class}, "H", "I", "U"));
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "U", new Class<?>[]{long.class, int.class, long.class}, "H", "I", "U"));

        // R8 mapped + flag-first (boolean, long, long) / (int, long, long) on Nicegram/iMe/Momo/Telegraph
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "F", new Class<?>[]{boolean.class, long.class, long.class}, "F", "G", "U"));
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "E", new Class<?>[]{int.class, long.class, long.class}, "D", "E", "Q"));
        assertTrue(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "Q", new Class<?>[]{int.class, long.class, long.class}, "D", "E", "Q"));

        // dialogId is always the first long parameter
        assertEquals(0, ChatMuteGuardHooks.findDialogIdArgIndex(
                new Class<?>[]{long.class, long.class, boolean.class}));
        assertEquals(0, ChatMuteGuardHooks.findDialogIdArgIndex(
                new Class<?>[]{long.class, int.class, long.class}));
        assertEquals(1, ChatMuteGuardHooks.findDialogIdArgIndex(
                new Class<?>[]{boolean.class, long.class, long.class}));
        assertEquals(1, ChatMuteGuardHooks.findDialogIdArgIndex(
                new Class<?>[]{int.class, long.class, long.class}));

        // Non-matching names or signatures rejected
        assertFalse(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "X", new Class<?>[]{long.class, int.class, long.class}, "H", "I", "U"));
        assertFalse(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "H", new Class<?>[]{long.class, int.class, long.class}, "H", "I", "U"));
        assertFalse(ChatMuteGuardHooks.matchesMuteGuardMethod(
                "E", new Class<?>[]{int.class, int.class, long.class}, "D", "E", "Q"));
    }
}
