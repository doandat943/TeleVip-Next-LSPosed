package com.magiii.televipnext.features.ui.chatlist;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.features.chats.AutoCategoryFolders;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatListStartupAndAutoCategoryTest {

    @Before
    public void setUp() {
        ChatListConfig.setTestStorage(new JsonConfigStore.InMemoryStorage());
    }

    @After
    public void tearDown() {
        ChatListConfig.resetForTests();
    }

    @Test
    public void configDefaultsAndJsonRoundTripPreserveAutoCategoriesAndPerAccountStartupFolders() {
        ChatListConfig.State def = new ChatListConfig.State();
        assertFalse(def.autoCategoryTabs);
        assertTrue(def.catPrivate);
        assertTrue(def.catGroups);
        assertTrue(def.catChannels);
        assertTrue(def.catBots);
        assertFalse(def.catUnread);
        assertFalse(def.hasAnyStartupFolder());
        assertEquals(ChatListConfig.STARTUP_FOLDER_DEFAULT, def.getStartupFolderId(1001L));
        assertEquals(0, def.activeCount());

        def.enabled = true;
        def.autoCategoryTabs = true;
        def.catPrivate = true;
        def.catGroups = false;
        def.catChannels = true;
        def.catBots = false;
        def.catUnread = true;
        def.setStartupFolderId(1001L, AutoCategoryFolders.AUTO_CAT_UNREAD_ID);
        def.setStartupFolderId(2002L, ChatListConfig.STARTUP_FOLDER_ALL_CHATS);
        def.setStartupFolderId(3003L, 42);
        def.setStartupFolderId(4004L, -1); // default -> not stored

        assertEquals(2, def.activeCount()); // autoCategoryTabs + startupFolder
        assertTrue(def.isAutoCategoryTabsActive());
        assertTrue(def.hasAnyStartupFolder());

        // Copy must isolate mutable startupFolderByUserId map
        ChatListConfig.State copy = def.copy();
        copy.setStartupFolderId(1001L, 7);
        assertEquals(AutoCategoryFolders.AUTO_CAT_UNREAD_ID, def.getStartupFolderId(1001L));
        assertEquals(7, copy.getStartupFolderId(1001L));

        String json = ChatListConfig.serialize(def);
        ChatListConfig.State parsed = ChatListConfig.deserialize(json);
        assertTrue(parsed.enabled);
        assertTrue(parsed.autoCategoryTabs);
        assertTrue(parsed.catPrivate);
        assertFalse(parsed.catGroups);
        assertTrue(parsed.catChannels);
        assertFalse(parsed.catBots);
        assertTrue(parsed.catUnread);
        assertEquals(AutoCategoryFolders.AUTO_CAT_UNREAD_ID, parsed.getStartupFolderId(1001L));
        assertEquals(0, parsed.getStartupFolderId(2002L));
        assertEquals(42, parsed.getStartupFolderId(3003L));
        assertEquals(ChatListConfig.STARTUP_FOLDER_DEFAULT, parsed.getStartupFolderId(4004L));
        assertEquals(ChatListConfig.STARTUP_FOLDER_DEFAULT, parsed.getStartupFolderId(9999L));
        assertEquals(2, parsed.activeCount());
    }

    @Test
    public void deserializeIgnoresMalformedOrNegativeStartupFolderEntries() {
        String raw = "{\"enabled\":true,\"autoCategoryTabs\":true,"
                + "\"startupFolderByUserId\":{\"notANum\":5,\"0\":3,\"-10\":2,\"555\":-1,\"777\":9001}}";
        ChatListConfig.State s = ChatListConfig.deserialize(raw);
        assertEquals(1, s.startupFolderByUserId.size());
        assertEquals(9001, s.getStartupFolderId(777L));
        assertEquals(ChatListConfig.STARTUP_FOLDER_DEFAULT, s.getStartupFolderId(555L));
        assertEquals(ChatListConfig.STARTUP_FOLDER_DEFAULT, s.getStartupFolderId(0L));
    }

    @Test
    public void storeHelpersIsolateAccountsAndDisableAutoCategoryCleanly() {
        ChatListConfig.setStartupFolderId(101L, AutoCategoryFolders.AUTO_CAT_UNREAD_ID);
        ChatListConfig.setStartupFolderId(202L, 0);

        assertTrue(ChatListConfig.isEnabled());
        assertTrue(ChatListConfig.hasAnyStartupFolder());
        assertEquals(AutoCategoryFolders.AUTO_CAT_UNREAD_ID, ChatListConfig.getStartupFolderId(101L));
        assertEquals(0, ChatListConfig.getStartupFolderId(202L));
        assertEquals(ChatListConfig.STARTUP_FOLDER_DEFAULT, ChatListConfig.getStartupFolderId(303L));

        // Reset account 101 back to Default (-1) without affecting account 202
        ChatListConfig.setStartupFolderId(101L, ChatListConfig.STARTUP_FOLDER_DEFAULT);
        assertEquals(ChatListConfig.STARTUP_FOLDER_DEFAULT, ChatListConfig.getStartupFolderId(101L));
        assertEquals(0, ChatListConfig.getStartupFolderId(202L));
        assertTrue(ChatListConfig.hasAnyStartupFolder());

        // Disabling the last active auto category turns autoCategoryTabs off
        ChatListConfig.State st = ChatListConfig.loadCopy();
        st.autoCategoryTabs = true;
        st.catPrivate = false;
        st.catGroups = false;
        st.catChannels = false;
        st.catBots = true;
        st.catUnread = false;
        ChatListConfig.save(st);
        assertTrue(ChatListConfig.isAutoCategoryTabsActive());

        assertTrue(ChatListConfig.disableAutoCategoryById(AutoCategoryFolders.AUTO_CAT_BOTS_ID));
        assertFalse(ChatListConfig.load().catBots);
        assertFalse(ChatListConfig.load().autoCategoryTabs);
        assertFalse(ChatListConfig.isAutoCategoryTabsActive());
        assertFalse(ChatListConfig.disableAutoCategoryById(42));
    }

    @Test
    public void startupTabSelectionDefersUntilFoldersLoadThenFiresOncePerDialogsInstance() {
        Map<Object, Boolean> tracker = new IdentityHashMap<>();
        Object dialogsA = new Object();
        Object dialogsB = new Object();
        List<Integer> selected = new ArrayList<>();

        // Cold start before folders load -> DEFER (do not mark applied, do not select)
        assertEquals(
                ChatListHooks.StartupTabAction.DEFER_WAIT_FOR_FOLDERS,
                ChatListHooks.evaluateStartupTab(true, 9005, false, Collections.emptyList()));
        assertFalse(ChatListHooks.applyStartupTabOnce(
                tracker, dialogsA, true, 9005, Collections.singletonList(0), selected::add));
        assertTrue(selected.isEmpty());
        assertFalse(tracker.containsKey(dialogsA));

        // Folders finish loading -> SELECT_TARGET once
        List<Integer> loadedTabs = Arrays.asList(0, 2, 9001, 9005);
        assertTrue(ChatListHooks.applyStartupTabOnce(
                tracker, dialogsA, true, 9005, loadedTabs, selected::add));
        assertEquals(Collections.singletonList(9005), selected);
        assertTrue(Boolean.TRUE.equals(tracker.get(dialogsA)));

        // Subsequent updateTabsMetadata calls on same DialogsActivity must NEVER fight user switches
        assertFalse(ChatListHooks.applyStartupTabOnce(
                tracker, dialogsA, true, 9005, loadedTabs, selected::add));
        assertEquals(Collections.singletonList(9005), selected);

        // A new DialogsActivity instance applies independently
        assertTrue(ChatListHooks.applyStartupTabOnce(
                tracker, dialogsB, true, 2, loadedTabs, selected::add));
        assertEquals(Arrays.asList(9005, 2), selected);
    }

    @Test
    public void startupTabGracefullyHandlesDeletedFolderOrDisabledConfig() {
        Map<Object, Boolean> tracker = new IdentityHashMap<>();
        Object dialogs = new Object();
        List<Integer> selected = new ArrayList<>();

        // Target folder 77 was deleted on another device; loaded tabs only have [0, 2, 3]
        assertEquals(
                ChatListHooks.StartupTabAction.MISSING_STAY_DEFAULT,
                ChatListHooks.evaluateStartupTab(true, 77, false, Arrays.asList(0, 2, 3)));
        assertFalse(ChatListHooks.applyStartupTabOnce(
                tracker, dialogs, true, 77, Arrays.asList(0, 2, 3), selected::add));
        assertTrue(selected.isEmpty());
        assertTrue(Boolean.TRUE.equals(tracker.get(dialogs)));

        // Disabled feature or Default (-1) is always NO_OP
        assertEquals(
                ChatListHooks.StartupTabAction.NO_OP,
                ChatListHooks.evaluateStartupTab(false, 2, false, Arrays.asList(0, 2, 3)));
        assertEquals(
                ChatListHooks.StartupTabAction.NO_OP,
                ChatListHooks.evaluateStartupTab(true, ChatListConfig.STARTUP_FOLDER_DEFAULT,
                        false, Arrays.asList(0, 2, 3)));
    }
}
