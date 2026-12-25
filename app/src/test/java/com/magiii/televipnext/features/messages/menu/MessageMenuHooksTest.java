package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.features.menus.MenuHubConfig;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MessageMenuHooksTest {

    @Test
    public void stripUrls_removesLinksCleanly() {
        String raw = "Check https://t.me/test?utm=1 and www.example.com\nNext line tg://resolve?domain=abc ok";
        assertEquals("Check and\nNext line ok", MessageMenuHooks.stripUrls(raw));
        assertEquals("", MessageMenuHooks.stripUrls(null));
        assertEquals("", MessageMenuHooks.stripUrls(""));
    }

    @Test
    public void resolveAccountSafePreservesAccountZeroWhenSwitchingBack() {
        assertEquals(0, MessageMenuHooks.resolveAccountSafe(0, 2));
        assertEquals(1, MessageMenuHooks.resolveAccountSafe(1, 0));
        assertEquals(2, MessageMenuHooks.resolveAccountSafe(-1, 2));
        assertEquals(0, MessageMenuHooks.resolveAccountSafe(-1, -1));
    }

    @Test
    public void replyInPrivateAndCodePointSafeTruncation_behaveCorrectly() {
        assertTrue(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, -100123L, 55, true, false, false, false, 777L));
        assertFalse(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, -100123L, 55, true, false, false, true, 777L));
        assertFalse(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, 777L, 55, true, false, false, false, 777L));
        assertFalse(MessageMenuHooks.isPackActionAvailable(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, 0, -100123L, 55, true, false, false, false, 0L));

        assertEquals("ab\u2026", MessageMenuHooks.truncateCodePointSafe("ab\uD83D\uDE00cd", 3));
        assertEquals("ab\uD83D\uDE00\u2026", MessageMenuHooks.truncateCodePointSafe("ab\uD83D\uDE00cd", 4));
        assertEquals("abc", MessageMenuHooks.truncateCodePointSafe("abc", 3));
        assertEquals("\u2026", MessageMenuHooks.truncateCodePointSafe("\uD83D\uDE00", 1));
    }

    @Test
    public void extractPostFillNativeOptionIndicesDetectsForkInsertionsAndIgnoresTeleVipIds() {
        java.util.List<Integer> emitted = java.util.Arrays.asList(1, 2, 8353916, 8353900);
        java.util.Set<Integer> teleVipIds = new java.util.HashSet<>(java.util.Arrays.asList(8353916, 8353900));

        assertTrue(com.magiii.televipnext.features.menus.MessageMenuHubHooks
                .extractPostFillNativeOptionIndices(emitted, emitted, teleVipIds).isEmpty());

        java.util.List<Integer> mutated = java.util.Arrays.asList(0x20aac, 1, 2, 8353916, 0x20aab, 8353900);
        java.util.List<Integer> extra = com.magiii.televipnext.features.menus.MessageMenuHubHooks
                .extractPostFillNativeOptionIndices(mutated, emitted, teleVipIds);
        assertEquals(java.util.Arrays.asList(0, 4), extra);
    }
}
