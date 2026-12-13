package com.magiii.televipnext.features.ui.chatlist;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatListUxUnreadPinTest {

    @Test
    public void partitionDialogsUnreadOnTopPreservesBucketsAndRelativeOrder() {
        // Prefix determines bucket: "0:" = folder/pinned, "1:" = unmuted unread, "2:" = muted/read
        ArrayList<String> input = new ArrayList<>(Arrays.asList(
                "0:FolderA",
                "0:Pinned1",
                "2:Read1",
                "1:Unread1",
                "2:MutedUnread",
                "1:Unread2",
                "2:Read2"
        ));

        ArrayList<String> result = ChatListUxHooks.partitionDialogsUnreadOnTop(input, d -> {
            String s = (String) d;
            if (s.startsWith("0:")) return 0;
            if (s.startsWith("1:")) return 1;
            return 2;
        });

        assertEquals(Arrays.asList(
                "0:FolderA",
                "0:Pinned1",
                "1:Unread1",
                "1:Unread2",
                "2:Read1",
                "2:MutedUnread",
                "2:Read2"
        ), result);
    }

    @Test
    public void partitionDialogsUnreadOnTopHandlesNullEmptyAndSingleElementLists() {
        assertEquals(Collections.emptyList(), ChatListUxHooks.partitionDialogsUnreadOnTop(null, d -> 0));
        assertEquals(Collections.emptyList(),
                ChatListUxHooks.partitionDialogsUnreadOnTop(Collections.emptyList(), d -> 0));
        assertEquals(Collections.singletonList("only"),
                ChatListUxHooks.partitionDialogsUnreadOnTop(Collections.singletonList("only"), d -> 2));
        assertEquals(Arrays.asList("a", "b"),
                ChatListUxHooks.partitionDialogsUnreadOnTop(Arrays.asList("a", "b"), null));
    }

    @Test
    public void pinUnreadChatsOnTopDefaultsFalseAndSurvivesCopy() {
        ChatListUxConfig.State def = new ChatListUxConfig.State();
        assertFalse(def.pinUnreadChatsOnTop);
        assertFalse(def.hideAllChatsTab);

        def.pinUnreadChatsOnTop = true;
        def.hideAllChatsTab = true;
        ChatListUxConfig.State copy = def.copy();
        assertTrue(copy.pinUnreadChatsOnTop);
        assertTrue(copy.hideAllChatsTab);

        String json = ChatListUxConfig.serialize(copy);
        ChatListUxConfig.State parsed = ChatListUxConfig.deserialize(json);
        assertTrue(parsed.hideAllChatsTab);
    }

    @Test
    public void hideAllChatsFolderFilterRemovesDefaultOnlyWhenCustomFoldersExist() {
        java.util.function.Predicate<Object> isDef = o -> "All".equals(o);

        // Only "All" -> keep intact (null means do not override)
        assertEquals(null, ChatListUxHooks.filterOutDefaultDialogFilter(
                Collections.singletonList("All"), isDef));
        // Only 1 custom folder -> keep "All" so Telegram does not hide tabs and snap to dialogsType=0
        assertEquals(null, ChatListUxHooks.filterOutDefaultDialogFilter(
                Arrays.asList("All", "Work"), isDef));
        // 2+ custom folders -> strip "All"
        assertEquals(Arrays.asList("Work", "Gaming"),
                ChatListUxHooks.filterOutDefaultDialogFilter(
                        Arrays.asList("All", "Work", "Gaming"), isDef));
        // Effective default tab ID falls back to firstTabId when All is absent
        assertEquals(2, ChatListUxHooks.resolveEffectiveDefaultTabId(true, -1, 2, 2, false));
        assertEquals(0, ChatListUxHooks.resolveEffectiveDefaultTabId(false, 0, 2, 3, true));
    }
}
