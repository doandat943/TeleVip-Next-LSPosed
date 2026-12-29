package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AutoCategoryFoldersTest {

    @Test
    public void reservedIdsAndExactFlagMasksMatchSpecification() {
        assertEquals(9001, AutoCategoryFolders.AUTO_CAT_PRIVATE_ID);
        assertEquals(9002, AutoCategoryFolders.AUTO_CAT_GROUPS_ID);
        assertEquals(9003, AutoCategoryFolders.AUTO_CAT_CHANNELS_ID);
        assertEquals(9004, AutoCategoryFolders.AUTO_CAT_BOTS_ID);
        assertEquals(9005, AutoCategoryFolders.AUTO_CAT_UNREAD_ID);

        assertEquals(131, AutoCategoryFolders.MASK_PRIVATE);
        assertEquals(132, AutoCategoryFolders.MASK_GROUPS);
        assertEquals(136, AutoCategoryFolders.MASK_CHANNELS);
        assertEquals(144, AutoCategoryFolders.MASK_BOTS);
        assertEquals(223, AutoCategoryFolders.MASK_UNREAD);

        assertEquals(131, AutoCategoryFolders.Category.PRIVATE.mcFlags);
        assertEquals(132, AutoCategoryFolders.Category.GROUPS.mcFlags);
        assertEquals(136, AutoCategoryFolders.Category.CHANNELS.mcFlags);
        assertEquals(144, AutoCategoryFolders.Category.BOTS.mcFlags);
        assertEquals(223, AutoCategoryFolders.Category.UNREAD.mcFlags);

        // Verify TL wire bit masks align with TLRPC$TL_dialogFilter schema
        assertEquals(1 | 2 | (1 << 13), AutoCategoryFolders.Category.PRIVATE.tlFlagsMask());
        assertEquals(4 | (1 << 13), AutoCategoryFolders.Category.GROUPS.tlFlagsMask());
        assertEquals(8 | (1 << 13), AutoCategoryFolders.Category.CHANNELS.tlFlagsMask());
        assertEquals(16 | (1 << 13), AutoCategoryFolders.Category.BOTS.tlFlagsMask());
        assertEquals(31 | (1 << 12) | (1 << 13), AutoCategoryFolders.Category.UNREAD.tlFlagsMask());

        assertFalse(AutoCategoryFolders.isReservedAutoCategoryId(0));
        assertFalse(AutoCategoryFolders.isReservedAutoCategoryId(9000));
        for (int id = 9001; id <= 9005; id++) {
            assertTrue(AutoCategoryFolders.isReservedAutoCategoryId(id));
        }
        assertFalse(AutoCategoryFolders.isReservedAutoCategoryId(9006));
        assertFalse(AutoCategoryFolders.isReservedAutoCategoryId(-1));
    }

    @Test
    public void localUnlimitedFoldersNeverAllocatesReservedAutoCategoryIds() {
        Set<Integer> saturatedThrough9000 = new HashSet<>();
        for (int id = 2; id <= 9000; id++) {
            saturatedThrough9000.add(id);
        }
        int allocated = LocalUnlimitedFolders.allocateFreeFolderId(saturatedThrough9000);
        assertFalse(AutoCategoryFolders.isReservedAutoCategoryId(allocated));
        assertEquals(9006, allocated);
    }

    @Test
    public void outgoingOrderStripsReservedIdsAndIncomingOrderPreservesEnabledCategories() {
        List<Integer> visualOrder = Arrays.asList(0, 2, 9001, 3, 9005, 4, 9002);
        assertEquals(
                Arrays.asList(0, 2, 3, 4),
                AutoCategoryFolders.stripReservedIdsFromOrder(visualOrder));

        assertTrue(AutoCategoryFolders.stripReservedIdsFromOrder(
                Arrays.asList(9001, 9002, 9005)).isEmpty());

        ChatListConfig.State st = new ChatListConfig.State();
        st.enabled = true;
        st.autoCategoryTabs = true;
        st.catPrivate = true;
        st.catGroups = false;
        st.catChannels = true;
        st.catBots = false;
        st.catUnread = true;

        assertEquals(
                Arrays.asList(0, 2, 5, 9001, 9003, 9005),
                AutoCategoryFolders.appendMissingEnabledIdsToOrder(Arrays.asList(0, 2, 9002, 5), st));
    }

    @Test
    public void reconciliationPlansCleanInjectionAndToggleOffTeardown() {
        // 1. Account with 0 cloud folders turns auto-categories ON -> inject default 4 tabs
        ChatListConfig.State st = new ChatListConfig.State();
        st.enabled = true;
        st.autoCategoryTabs = true;
        AutoCategoryFolders.ReconciliationPlan coldStart =
                AutoCategoryFolders.planReconciliation(Collections.emptyList(), st);
        assertTrue(coldStart.idsToRemove.isEmpty());
        assertEquals(
                Arrays.asList(
                        AutoCategoryFolders.Category.PRIVATE,
                        AutoCategoryFolders.Category.GROUPS,
                        AutoCategoryFolders.Category.CHANNELS,
                        AutoCategoryFolders.Category.BOTS),
                coldStart.categoriesToEnsure);
        assertTrue(coldStart.hasChanges(Collections.emptyList()));

        // 2. Single category (Bots 9004) toggled OFF, Unread (9005) toggled ON
        st.catBots = false;
        st.catUnread = true;
        List<Integer> current = Arrays.asList(0, 2, 9001, 9002, 9003, 9004);
        AutoCategoryFolders.ReconciliationPlan partial =
                AutoCategoryFolders.planReconciliation(current, st);
        assertEquals(Collections.singletonList(9004), partial.idsToRemove);
        assertEquals(4, partial.categoriesToEnsure.size());
        assertTrue(partial.categoriesToEnsure.contains(AutoCategoryFolders.Category.UNREAD));
        assertFalse(partial.categoriesToEnsure.contains(AutoCategoryFolders.Category.BOTS));
        assertTrue(partial.hasChanges(current));

        // 3. Master autoCategoryTabs toggled OFF -> remove all 9001..9005, never touch cloud 0, 2, 7
        st.autoCategoryTabs = false;
        List<Integer> activeIds = Arrays.asList(0, 2, 7, 9001, 9002, 9003, 9005);
        AutoCategoryFolders.ReconciliationPlan teardown =
                AutoCategoryFolders.planReconciliation(activeIds, st);
        assertEquals(Arrays.asList(9001, 9002, 9003, 9005), teardown.idsToRemove);
        assertTrue(teardown.categoriesToEnsure.isEmpty());
        assertTrue(teardown.hasChanges(activeIds));

        // 4. Already clean state reports no changes
        AutoCategoryFolders.ReconciliationPlan clean =
                AutoCategoryFolders.planReconciliation(Arrays.asList(0, 2, 7), st);
        assertFalse(clean.hasChanges(Arrays.asList(0, 2, 7)));
    }

    @Test
    public void filtersSetupGuardStripsOnlyVirtualIdsAndLiveUnreadCountsAccurately() {
        List<Integer> cloudOnly = Arrays.asList(0, 2, 5);
        assertNull(AutoCategoryFolders.filterOutAutoCategoryFilters(cloudOnly, o -> (Integer) o));

        List<Integer> mixed = Arrays.asList(0, 2, 9001, 5, 9005);
        assertEquals(
                Arrays.asList(0, 2, 5),
                AutoCategoryFolders.filterOutAutoCategoryFilters(mixed, o -> (Integer) o));

        List<String> dialogs = Arrays.asList("unread1", "read1", null, "unread2", "read2", "unread3");
        assertEquals(3, AutoCategoryFolders.countUnreadDialogs(
                dialogs, d -> ((String) d).startsWith("unread")));
        assertEquals(0, AutoCategoryFolders.countUnreadDialogs(null, d -> true));
    }
}
