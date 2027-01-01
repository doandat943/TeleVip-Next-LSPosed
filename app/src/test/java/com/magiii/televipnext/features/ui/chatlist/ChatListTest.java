package com.magiii.televipnext.features.ui.chatlist;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatListTest {

    @Test
    public void customAppTitleSanitizesMigratesAndDetectsTransientHeaders() {
        assertEquals("Telegram", CustomAppTitle.resolveDisplayTitle("", "Telegram"));
        assertEquals("Telegram", CustomAppTitle.resolveDisplayTitle("   \n ", "Telegram"));
        assertEquals("My TeleVip ⚡", CustomAppTitle.resolveDisplayTitle("  My TeleVip ⚡ ", "Telegram"));
        assertEquals("GayGram 🏳️‍🌈", CustomAppTitle.resolveDisplayTitle("GayGram\n🏳️‍🌈", "Telegram"));

        // Surrogate-safe max length truncation
        StringBuilder longEmojis = new StringBuilder();
        for (int i = 0; i < 20; i++) longEmojis.append("\uD83D\uDE80"); // 40 UTF-16 chars
        String truncated = CustomAppTitle.sanitize(longEmojis.toString());
        assertTrue(truncated.length() <= CustomAppTitle.MAX_LENGTH);
        assertFalse(Character.isHighSurrogate(truncated.charAt(truncated.length() - 1)));

        assertTrue(CustomAppTitle.isTransientHeaderTitle("Connecting..."));
        assertTrue(CustomAppTitle.isTransientHeaderTitle("Waiting for network..."));
        assertTrue(CustomAppTitle.isTransientHeaderTitle("Uploading\u2026"));
        assertFalse(CustomAppTitle.isTransientHeaderTitle("Telegram"));
        assertFalse(CustomAppTitle.isTransientHeaderTitle("My TeleVip ⚡"));
        assertFalse(CustomAppTitle.isTransientHeaderTitle(""));
        assertFalse(CustomAppTitle.isTransientHeaderTitle(null));

        ChatListConfig.State st = new ChatListConfig.State();
        st.enabled = true;
        st.disablePullToArchive = true;
        st.hideContactsOnTelegram = true;
        st.findStyledUnicodeNames = true;
        st.chatPreviewActionButtons = true;
        st.pinUnreadChatsOnTop = true;
        st.pinUnreadScope = ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS;
        ChatListConfig.State restoredUx = ChatListConfig.deserialize(ChatListConfig.serialize(st));
        assertTrue(restoredUx.disablePullToArchive);
        assertTrue(restoredUx.hideContactsOnTelegram);
        assertTrue(restoredUx.findStyledUnicodeNames);
        assertTrue(restoredUx.chatPreviewActionButtons);
        assertTrue(restoredUx.pinUnreadChatsOnTop);
        assertEquals(ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS, restoredUx.pinUnreadScope);
        assertEquals(5, restoredUx.activeCount());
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
        assertEquals(5, ChatListHooks.SWIPE_ACTION_NONE);
    }

    @Test
    public void disablePullArchiveStripsFolderDialogOnlyOnMainListWithoutMutatingSource() {
        ChatListConfig.State cfg = new ChatListConfig.State();
        assertFalse(ChatListHooks.shouldStripArchiveFolderFromDialogsArray(cfg, 0, 0));
        cfg.enabled = true;
        assertFalse(ChatListHooks.shouldStripArchiveFolderFromDialogsArray(cfg, 0, 0));
        cfg.disablePullToArchive = true;
        assertTrue(ChatListHooks.shouldStripArchiveFolderFromDialogsArray(cfg, 0, 0));
        assertFalse(ChatListHooks.shouldStripArchiveFolderFromDialogsArray(cfg, 0, 1));
        assertFalse(ChatListHooks.shouldStripArchiveFolderFromDialogsArray(cfg, 1, 0));
        assertFalse(ChatListHooks.shouldStripArchiveFolderFromDialogsArray(null, 0, 0));

        Object archive = "ARCHIVE_FOLDER";
        Object chat1 = "CHAT_1";
        Object chat2 = "CHAT_2";

        ArrayList<Object> withoutArchive = new ArrayList<>(Arrays.asList(chat1, chat2));
        assertNull(ChatListHooks.stripArchiveFolderDialogs(withoutArchive, archive::equals));

        ArrayList<Object> withArchive = new ArrayList<>(Arrays.asList(archive, chat1, chat2));
        ArrayList<Object> stripped = ChatListHooks.stripArchiveFolderDialogs(withArchive, archive::equals);
        assertNotNull(stripped);
        assertEquals(Arrays.asList(chat1, chat2), stripped);
        assertEquals(Arrays.asList(archive, chat1, chat2), withArchive);

        ArrayList<Object> onlyArchive = new ArrayList<>(Arrays.asList(archive));
        ArrayList<Object> emptied = ChatListHooks.stripArchiveFolderDialogs(onlyArchive, archive::equals);
        assertNotNull(emptied);
        assertTrue(emptied.isEmpty());
        assertEquals(Arrays.asList(archive), onlyArchive);
    }
}
