package com.magiii.televipnext.features.ui.chatlist;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatListUnreadPinTest {

    private static final class FakeDialog {
        final String name;
        final boolean folderOrPinned;
        final boolean unread;
        final long dialogId;
        final boolean muted;

        FakeDialog(String name, boolean folderOrPinned, boolean unread, long dialogId, boolean muted) {
            this.name = name;
            this.folderOrPinned = folderOrPinned;
            this.unread = unread;
            this.dialogId = dialogId;
            this.muted = muted;
        }
    }

    @Test
    public void partitionDialogsUnreadOnTopPreservesBucketsAndDropsNulls() {
        // Prefix determines bucket: "0:" = folder/pinned, "1:" = unmuted unread, "2:" = muted/read
        ArrayList<String> input = new ArrayList<>(Arrays.asList(
                "0:FolderA",
                null,
                "0:Pinned1",
                "2:Read1",
                "1:Unread1",
                "2:MutedUnread",
                "1:Unread2",
                "2:Read2"
        ));

        ArrayList<String> result = ChatListHooks.partitionDialogsUnreadOnTop(input, d -> {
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
    public void partitionDialogsUnreadOnTopReturnsNullWhenAlreadyOrderedOrTrivial() {
        assertNull(ChatListHooks.partitionDialogsUnreadOnTop(null, d -> 0));
        assertNull(ChatListHooks.partitionDialogsUnreadOnTop(Collections.emptyList(), d -> 0));
        assertNull(ChatListHooks.partitionDialogsUnreadOnTop(Collections.singletonList("only"), d -> 2));
        assertNull(ChatListHooks.partitionDialogsUnreadOnTop(Arrays.asList("a", "b"), null));

        ArrayList<String> ordered = new ArrayList<>(Arrays.asList("0:Folder", "1:Unread", "2:Read"));
        assertNull(ChatListHooks.partitionDialogsUnreadOnTop(ordered, d -> {
            String s = (String) d;
            if (s.startsWith("0:")) return 0;
            if (s.startsWith("1:")) return 1;
            return 2;
        }));
    }

    @Test
    public void pinUnreadChatsOnTopDefaultsFalseAndSurvivesCopy() {
        ChatListConfig.State def = new ChatListConfig.State();
        assertFalse(def.pinUnreadChatsOnTop);
        assertEquals(ChatListConfig.PIN_UNREAD_ALL, def.pinUnreadScope);
        assertFalse(def.hideAllChatsTab);

        def.pinUnreadChatsOnTop = true;
        def.pinUnreadScope = ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS;
        def.hideAllChatsTab = true;
        ChatListConfig.State copy = def.copy();
        assertTrue(copy.pinUnreadChatsOnTop);
        assertEquals(ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS, copy.pinUnreadScope);
        assertTrue(copy.hideAllChatsTab);

        String json = ChatListConfig.serialize(copy);
        ChatListConfig.State parsed = ChatListConfig.deserialize(json);
        assertTrue(parsed.pinUnreadChatsOnTop);
        assertEquals(ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS, parsed.pinUnreadScope);
        assertTrue(parsed.hideAllChatsTab);
        assertEquals(2, parsed.activeCount());
    }

    @Test
    public void sanitizePinUnreadScopeAndLegacyJsonDefaultToAll() {
        assertEquals(ChatListConfig.PIN_UNREAD_ALL,
                ChatListConfig.sanitizePinUnreadScope(ChatListConfig.PIN_UNREAD_ALL));
        assertEquals(ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS,
                ChatListConfig.sanitizePinUnreadScope(ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS));
        assertEquals(ChatListConfig.PIN_UNREAD_ALL, ChatListConfig.sanitizePinUnreadScope(-1));
        assertEquals(ChatListConfig.PIN_UNREAD_ALL, ChatListConfig.sanitizePinUnreadScope(2));
        assertEquals(ChatListConfig.PIN_UNREAD_ALL, ChatListConfig.sanitizePinUnreadScope(99));

        // Legacy JSON without pinUnreadScope defaults to PIN_UNREAD_ALL (0)
        ChatListConfig.State legacy = ChatListConfig.deserialize(
                "{\"enabled\":true,\"pinUnreadChatsOnTop\":true}");
        assertTrue(legacy.enabled);
        assertTrue(legacy.pinUnreadChatsOnTop);
        assertEquals(ChatListConfig.PIN_UNREAD_ALL, legacy.pinUnreadScope);
        assertEquals(1, legacy.activeCount());

        // Corrupted out-of-range scope sanitizes back to PIN_UNREAD_ALL on copy/serialize/deserialize
        ChatListConfig.State invalid = ChatListConfig.deserialize(
                "{\"enabled\":true,\"pinUnreadChatsOnTop\":true,\"pinUnreadScope\":42}");
        assertEquals(ChatListConfig.PIN_UNREAD_ALL, invalid.pinUnreadScope);
        invalid.pinUnreadScope = -7;
        assertEquals(ChatListConfig.PIN_UNREAD_ALL, invalid.copy().pinUnreadScope);
        assertEquals(ChatListConfig.PIN_UNREAD_ALL,
                ChatListConfig.deserialize(ChatListConfig.serialize(invalid)).pinUnreadScope);
    }

    @Test
    public void classifyDialogForUnreadPinCoversAllScopesAndStates() {
        final int all = ChatListConfig.PIN_UNREAD_ALL;
        final int groupsChannels = ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS;

        // Pinned / folder -> bucket 0 regardless of unread, mute, dialogId, or scope
        assertEquals(0, ChatListHooks.classifyDialogForUnreadPin(true, false, 42L, true, all));
        assertEquals(0, ChatListHooks.classifyDialogForUnreadPin(true, true, 42L, false, groupsChannels));
        assertEquals(0, ChatListHooks.classifyDialogForUnreadPin(true, true, -100123L, true, groupsChannels));

        // Read chats -> bucket 2 in both scopes
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, false, 42L, false, all));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, false, -100123L, false, all));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, false, -100123L, false, groupsChannels));

        // Muted unread groups/channels and DMs -> bucket 2 in both scopes
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, -100123L, true, all));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, -100123L, true, groupsChannels));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, -555L, true, groupsChannels));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, 42L, true, all));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, 42L, true, groupsChannels));

        // Unmuted unread basic group & supergroup/channel -> bucket 1 in both scopes
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, -555L, false, all));
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, -555L, false, groupsChannels));
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, -1001234567890L, false, all));
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, -1001234567890L, false, groupsChannels));

        // Unmuted unread private DM & secret chat -> bucket 1 in ALL, bucket 2 in GROUPS_AND_CHANNELS
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, 42L, false, all));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, 42L, false, groupsChannels));
        long secretChatDid = 0x4000000000000001L;
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, secretChatDid, false, all));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, secretChatDid, false, groupsChannels));

        // Unknown dialogId (0) -> bucket 1 in ALL, bucket 2 in GROUPS_AND_CHANNELS
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, 0L, true, all));
        assertEquals(2, ChatListHooks.classifyDialogForUnreadPin(false, true, 0L, false, groupsChannels));

        // Unrecognized scope sanitizes to PIN_UNREAD_ALL
        assertEquals(1, ChatListHooks.classifyDialogForUnreadPin(false, true, 42L, false, 99));
    }

    @Test
    public void partitionDialogsUnreadOnTopScopedToGroupsAndChannelsPreservesOrder() {
        List<FakeDialog> dialogs = Arrays.asList(
                new FakeDialog("FolderArchive", true, false, 0L, false),
                new FakeDialog("PinnedDM", true, false, 100L, false),
                new FakeDialog("ReadChannel", false, false, -1002001L, false),
                new FakeDialog("UnreadDM1", false, true, 101L, false),
                new FakeDialog("MutedUnreadGroup", false, true, -2002L, true),
                new FakeDialog("UnmutedUnreadChannel", false, true, -1002003L, false),
                new FakeDialog("UnreadDM2", false, true, 102L, false),
                new FakeDialog("UnmutedUnreadGroup", false, true, -2004L, false),
                new FakeDialog("ReadDM", false, false, 103L, false),
                new FakeDialog("MutedUnreadChannel", false, true, -1002005L, true)
        );

        ArrayList<FakeDialog> scoped = ChatListHooks.partitionDialogsUnreadOnTop(dialogs, item -> {
            FakeDialog d = (FakeDialog) item;
            return ChatListHooks.classifyDialogForUnreadPin(
                    d.folderOrPinned, d.unread, d.dialogId, d.muted,
                    ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS);
        });
        assertEquals(Arrays.asList(
                "FolderArchive",
                "PinnedDM",
                "UnmutedUnreadChannel",
                "UnmutedUnreadGroup",
                "ReadChannel",
                "UnreadDM1",
                "MutedUnreadGroup",
                "UnreadDM2",
                "ReadDM",
                "MutedUnreadChannel"
        ), namesOf(scoped));

        ArrayList<FakeDialog> allScope = ChatListHooks.partitionDialogsUnreadOnTop(dialogs, item -> {
            FakeDialog d = (FakeDialog) item;
            return ChatListHooks.classifyDialogForUnreadPin(
                    d.folderOrPinned, d.unread, d.dialogId, d.muted,
                    ChatListConfig.PIN_UNREAD_ALL);
        });
        assertEquals(Arrays.asList(
                "FolderArchive",
                "PinnedDM",
                "UnreadDM1",
                "UnmutedUnreadChannel",
                "UnreadDM2",
                "UnmutedUnreadGroup",
                "ReadChannel",
                "MutedUnreadGroup",
                "ReadDM",
                "MutedUnreadChannel"
        ), namesOf(allScope));
    }

    private static List<String> namesOf(List<FakeDialog> list) {
        List<String> names = new ArrayList<>(list.size());
        for (FakeDialog d : list) {
            names.add(d.name);
        }
        return names;
    }

    @Test
    public void hideAllChatsFolderFilterRemovesDefaultOnlyWhenCustomFoldersExist() {
        java.util.function.Predicate<Object> isDef = o -> "All".equals(o);

        // Only "All" -> keep intact (null means do not override)
        assertEquals(null, ChatListHooks.filterOutDefaultDialogFilter(
                Collections.singletonList("All"), isDef));
        // Only 1 custom folder -> keep "All" so Telegram does not hide tabs and snap to dialogsType=0
        assertEquals(null, ChatListHooks.filterOutDefaultDialogFilter(
                Arrays.asList("All", "Work"), isDef));
        // 2+ custom folders -> strip "All"
        assertEquals(Arrays.asList("Work", "Gaming"),
                ChatListHooks.filterOutDefaultDialogFilter(
                        Arrays.asList("All", "Work", "Gaming"), isDef));
        // Effective default tab ID falls back to firstTabId when All is absent
        assertEquals(2, ChatListHooks.resolveEffectiveDefaultTabId(true, -1, 2, 2, false));
        assertEquals(0, ChatListHooks.resolveEffectiveDefaultTabId(false, 0, 2, 3, true));
    }

    @Test
    public void unmutedUnreadFirstSortsFourBucketsCleanlyAndRoundTripsPack2Config() {
        List<FakeDialog> dialogs = Arrays.asList(
                new FakeDialog("Pinned", true, false, 1L, false),
                new FakeDialog("ReadDM", false, false, 2L, false),
                new FakeDialog("MutedUnreadGroup", false, true, -1001L, true),
                new FakeDialog("UnmutedUnreadDM", false, true, 3L, false),
                new FakeDialog("MutedUnreadDM", false, true, 4L, true),
                new FakeDialog("UnmutedUnreadGroup", false, true, -1002L, false),
                new FakeDialog("ReadGroup", false, false, -1003L, false)
        );
        ArrayList<FakeDialog> orderedAll = ChatListHooks.partitionDialogsUnreadOnTop(dialogs, item -> {
            FakeDialog d = (FakeDialog) item;
            return ChatListHooks.classifyDialogForUnreadPin(
                    d.folderOrPinned, d.unread, d.dialogId, d.muted,
                    ChatListConfig.PIN_UNREAD_ALL, true);
        });
        assertEquals(Arrays.asList(
                "Pinned",
                "UnmutedUnreadDM",
                "UnmutedUnreadGroup",
                "MutedUnreadGroup",
                "MutedUnreadDM",
                "ReadDM",
                "ReadGroup"
        ), namesOf(orderedAll));

        // Scoped to groups & channels: DMs drop into read/out-of-scope bucket 3
        ArrayList<FakeDialog> orderedGroups = ChatListHooks.partitionDialogsUnreadOnTop(dialogs, item -> {
            FakeDialog d = (FakeDialog) item;
            return ChatListHooks.classifyDialogForUnreadPin(
                    d.folderOrPinned, d.unread, d.dialogId, d.muted,
                    ChatListConfig.PIN_UNREAD_GROUPS_AND_CHANNELS, true);
        });
        assertEquals(Arrays.asList(
                "Pinned",
                "UnmutedUnreadGroup",
                "MutedUnreadGroup",
                "ReadDM",
                "UnmutedUnreadDM",
                "MutedUnreadDM",
                "ReadGroup"
        ), namesOf(orderedGroups));

        // countUnmutedUnreadDialogs
        assertEquals(2, ChatListHooks.countUnmutedUnreadDialogs(
                dialogs, d -> ((FakeDialog) d).unread, d -> ((FakeDialog) d).muted));

        // wrapTabIndex
        assertEquals(3, ChatListHooks.wrapTabIndex(0, -1, 4));
        assertEquals(0, ChatListHooks.wrapTabIndex(3, 1, 4));
        assertEquals(1, ChatListHooks.wrapTabIndex(0, 1, 4));
        assertEquals(0, ChatListHooks.wrapTabIndex(0, 1, 1));

        // formatBackButtonBadge
        assertEquals("", ChatListHooks.formatBackButtonBadge(0));
        assertEquals("", ChatListHooks.formatBackButtonBadge(-3));
        assertEquals("7", ChatListHooks.formatBackButtonBadge(7));
        assertEquals("99", ChatListHooks.formatBackButtonBadge(99));
        assertEquals("99+", ChatListHooks.formatBackButtonBadge(100));

        // Pack 2 config round-trip
        ChatListConfig.State st = new ChatListConfig.State();
        st.enabled = true;
        st.countUnmutedOnly = true;
        st.unmutedUnreadFirst = true;
        st.loopFolderTabs = true;
        st.unreadBadgeOnBackButton = true;
        st.addToFolderInChat = true;
        st.catOwner = true;
        st.catAdmin = true;
        st.catSecret = true;
        st.catMentioned = true;
        ChatListConfig.State parsed = ChatListConfig.deserialize(ChatListConfig.serialize(st));
        assertTrue(parsed.countUnmutedOnly);
        assertTrue(parsed.unmutedUnreadFirst);
        assertTrue(parsed.loopFolderTabs);
        assertTrue(parsed.unreadBadgeOnBackButton);
        assertTrue(parsed.addToFolderInChat);
        assertTrue(parsed.catOwner);
        assertTrue(parsed.catAdmin);
        assertTrue(parsed.catSecret);
        assertTrue(parsed.catMentioned);
        assertEquals(5, parsed.activeCount());
    }
}
