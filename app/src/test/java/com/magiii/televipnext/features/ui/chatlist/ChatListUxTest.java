package com.magiii.televipnext.features.ui.chatlist;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatListUxTest {

    @Test
    public void chatListUxHeaderTitleAndConfigRoundTrip() {
        ChatListUxConfig.State st = new ChatListUxConfig.State();
        assertFalse(ChatListUxConfig.hasCustomHeaderTitle(st));
        st.enabled = true;
        assertFalse(ChatListUxConfig.hasCustomHeaderTitle(st));
        st.customTitle = "My TeleVip";
        st.titleEmoji = "⚡";
        assertTrue(ChatListUxConfig.hasCustomHeaderTitle(st));
        assertEquals("My TeleVip ⚡", ChatListUxConfig.formatCustomChatListTitle(st, "Telegram"));

        ChatListUxConfig.State emojiOnly = new ChatListUxConfig.State();
        emojiOnly.enabled = true;
        emojiOnly.titleEmoji = "✨";
        assertTrue(ChatListUxConfig.hasCustomHeaderTitle(emojiOnly));
        assertEquals("Telegram ✨", ChatListUxConfig.formatCustomChatListTitle(emojiOnly, "Telegram"));

        ChatListUxConfig.State disabled = st.copy();
        disabled.enabled = false;
        assertFalse(ChatListUxConfig.hasCustomHeaderTitle(disabled));
        assertEquals("Telegram", ChatListUxConfig.formatCustomChatListTitle(disabled, "Telegram"));

        assertTrue(ChatListUxConfig.isTransientHeaderTitle("Connecting..."));
        assertTrue(ChatListUxConfig.isTransientHeaderTitle("Waiting for network..."));
        assertTrue(ChatListUxConfig.isTransientHeaderTitle("Uploading\u2026"));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle("Telegram"));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle("My TeleVip ⚡"));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle(""));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle(null));

        st.disablePullToArchive = true;
        st.hideContactsOnTelegram = true;
        st.quietContactsNag = true;
        st.findStyledUnicodeNames = true;
        st.chatPreviewActionButtons = true;
        st.pinUnreadChatsOnTop = true;
        ChatListUxConfig.State restoredUx = ChatListUxConfig.deserialize(ChatListUxConfig.serialize(st));
        assertTrue(restoredUx.disablePullToArchive);
        assertTrue(restoredUx.hideContactsOnTelegram);
        assertTrue(restoredUx.quietContactsNag);
        assertTrue(restoredUx.findStyledUnicodeNames);
        assertTrue(restoredUx.chatPreviewActionButtons);
        assertTrue(restoredUx.pinUnreadChatsOnTop);
    }

    @Test
    public void styledTextNormalizerFoldsMathCircledAndFullwidthLetters() {
        assertEquals("Alex Star", StyledTextNormalizer.foldStyledLetters("\uD835\uDC00\uD835\uDC25\uD835\uDC1E\uD835\uDC31 \uD835\uDCAE\uD835\uDCC9\uD835\uDCB6\uD835\uDCC7"));
        assertEquals("Chat 2026", StyledTextNormalizer.foldStyledLetters("\u24B8\u24D7\u24D0\u24E3 \uFF12\uFF10\uFF12\uFF16"));
        assertEquals("HELLO", StyledTextNormalizer.foldStyledLetters("\uFF28\uFF25\uFF2C\uFF2C\uFF2F"));

        BottomBarTabsConfig.Config compact = new BottomBarTabsConfig.Config(0, 0, false, false, true, true);
        assertTrue(compact.isCustomized());
        assertTrue(compact.compactBottomBar);
        assertTrue(compact.swipeSideMenu);
    }

    @Test
    public void styledTextNormalizerPreservesNonLatinAndEmojiWhileFoldingLatin() {
        assertEquals("\u0439\u0451 \u0419\u0401", StyledTextNormalizer.foldStyledLetters("\u0439\u0451 \u0419\u0401"));
        assertEquals("\u304c\u30d1", StyledTextNormalizer.foldStyledLetters("\u304c\u30d1"));
        assertEquals("\ud55c\uae00", StyledTextNormalizer.foldStyledLetters("\ud55c\uae00"));
        assertEquals("\u0e2a\u0e27\u0e31\u0e2a\u0e14\u0e35", StyledTextNormalizer.foldStyledLetters("\u0e2a\u0e27\u0e31\u0e2a\u0e14\u0e35"));
        assertEquals("\u2764\uFE0F 1\uFE0F\u20E3", StyledTextNormalizer.foldStyledLetters("\u2764\uFE0F 1\uFE0F\u20E3"));
        assertEquals("Tieng Viet cafe", StyledTextNormalizer.foldStyledLetters("Ti\u1ebfng Vi\u1ec7t cafe\u0301"));
    }

    @Test
    public void swipeActionNoneConstantMatchesTelegramConstant() {
        assertEquals(5, ChatListUxHooks.SWIPE_ACTION_NONE);
    }
}
