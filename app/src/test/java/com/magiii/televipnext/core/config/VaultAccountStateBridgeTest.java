package com.magiii.televipnext.core.config;

import com.magiii.televipnext.features.chats.LocalFolderOrder;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.chats.pinned.LocalPinnedChats;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.messages.deleted.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.vault.VaultModels;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VaultAccountStateBridgeTest {

    private static final long HIDDEN_USER_ID = 777L;
    private static final long HIDDEN_CHANNEL_ID = -100999L;
    private static final long VISIBLE_USER_ID = 888L;
    private static final long VISIBLE_CHANNEL_ID = -100111L;

    @Before
    public void setUp() {
        ConfigPreferences.setSharedPreferencesForTests(
                new ConfigPreferencesTest.InMemorySharedPreferences());
        resetStores();
    }

    @After
    public void tearDown() {
        resetStores();
        ConfigPreferences.setSharedPreferencesForTests(null);
    }

    private static void resetStores() {
        HiddenChatsSession.lockNow();
        HiddenChatsConfig.save(new HiddenChatsConfig.State());
        DeletedMessagesConfig.invalidateCache();
        MessageFilterConfig.reloadFromPrefs();
        MessageBookmarksStore.invalidateCache();
        SpecialContactsStore.invalidateCache();
        LocalHiddenMessagesStore.resetForTests();
        if (com.magiii.televipnext.core.config.ConfigPreferences.isInitialized()) {
            com.magiii.televipnext.core.config.ConfigPreferences.putString(
                    com.magiii.televipnext.features.ghost.GhostConfig.PREF_PER_CHAT_OVERRIDES, "");
        }
        com.magiii.televipnext.features.ghost.GhostConfig.invalidateCache();
    }

    @Test
    public void ownerInfoFormattedSummaryHandlesAllFieldCombinations() {
        assertEquals("Alice (@alice) (ID 42)",
                new VaultAccountStateBridge.OwnerInfo(42L, " Alice (@alice) ").formattedSummary());
        assertEquals("Alice",
                new VaultAccountStateBridge.OwnerInfo(0L, "Alice").formattedSummary());
        assertEquals("ID 42",
                new VaultAccountStateBridge.OwnerInfo(42L, "   ").formattedSummary());
        assertEquals("",
                new VaultAccountStateBridge.OwnerInfo(-5L, null).formattedSummary());
    }

    @Test
    public void captureForAccountScrubsConcealedDialogsWhenLockedAndRevealsWhenRealUnlocked() {
        HiddenChatsConfig.State hState = new HiddenChatsConfig.State();
        String[] pin = HiddenChatsConfig.hashPin("1357");
        hState.pinHash = pin[0];
        hState.pinSalt = pin[1];
        hState.enabled = true;
        hState.hiddenDialogs.put("0", Arrays.asList(HIDDEN_USER_ID, HIDDEN_CHANNEL_ID));
        HiddenChatsConfig.save(hState);
        HiddenChatsSession.lockNow();

        // Populate account 0 + shared state with both visible and concealed dialogs
        LocalPinnedChats.setLocalPinnedDialogIds(0, Arrays.asList(HIDDEN_CHANNEL_ID, VISIBLE_CHANNEL_ID));
        LocalFolderOrder.setLocalAllChatsIndex(0, 3);

        Map<Long, String> excluded = new LinkedHashMap<>();
        excluded.put(HIDDEN_CHANNEL_ID, "Secret Chan");
        excluded.put(VISIBLE_CHANNEL_ID, "Public Chan");
        DeletedMessagesConfig.saveExcludedDialogs(excluded);

        MessageFilterConfig.State mf = new MessageFilterConfig.State();
        mf.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(HIDDEN_USER_ID, "hidden", "Hidden"));
        mf.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(VISIBLE_USER_ID, "visible", "Visible"));
        mf.whitelistedChats.add(new MessageFilterConfig.ChatRef(HIDDEN_CHANNEL_ID, "Secret Chan"));
        mf.whitelistedChats.add(new MessageFilterConfig.ChatRef(VISIBLE_CHANNEL_ID, "Public Chan"));
        MessageFilterConfig.saveState(mf);

        MessageBookmarksStore.toggle(new MessageBookmarksStore.BookmarkEntry(
                0, HIDDEN_CHANNEL_ID, 10, "Secret", "U", "hidden snippet", 100L));
        MessageBookmarksStore.toggle(new MessageBookmarksStore.BookmarkEntry(
                0, VISIBLE_CHANNEL_ID, 11, "Public", "U", "visible snippet", 200L));

        SpecialContactsStore.toggleTracked(HIDDEN_USER_ID, "HiddenUser", "hu");
        SpecialContactsStore.recordSnapshotIfChanged(HIDDEN_USER_ID, "HiddenUser2", "hu", "online", 1000L);
        SpecialContactsStore.toggleTracked(VISIBLE_USER_ID, "VisibleUser", "vu");
        SpecialContactsStore.recordSnapshotIfChanged(VISIBLE_USER_ID, "VisibleUser2", "vu", "online", 2000L);

        LocalHiddenMessagesStore.hide(0, HIDDEN_CHANNEL_ID, 20);
        LocalHiddenMessagesStore.hide(0, VISIBLE_CHANNEL_ID, 21);

        // Locked session: concealed dialogs scrubbed everywhere
        VaultModels.AccountState lockedCapture = VaultAccountStateBridge.captureForAccount(0);
        assertEquals(Collections.singletonList(VISIBLE_CHANNEL_ID), lockedCapture.localPinnedDialogs);
        assertEquals(3, lockedCapture.localAllChatsIndex);
        assertEquals(1, lockedCapture.deletedExcludedChats.size());
        assertTrue(lockedCapture.deletedExcludedChats.containsKey(VISIBLE_CHANNEL_ID));
        assertFalse(lockedCapture.deletedExcludedChats.containsKey(HIDDEN_CHANNEL_ID));

        assertEquals(1, lockedCapture.filterShadowBans.size());
        assertEquals(VISIBLE_USER_ID, lockedCapture.filterShadowBans.get(0).peerId);
        assertEquals(1, lockedCapture.filterWhitelistedChats.size());
        assertEquals(VISIBLE_CHANNEL_ID, lockedCapture.filterWhitelistedChats.get(0).dialogId);

        MessageBookmarksStore.State bmLocked = MessageBookmarksStore.deserialize(lockedCapture.messageBookmarksJson);
        assertEquals(1, bmLocked.entries.size());
        assertEquals(VISIBLE_CHANNEL_ID, bmLocked.entries.get(0).dialogId);

        SpecialContactsStore.State scLocked = SpecialContactsStore.deserialize(lockedCapture.specialContactsJson);
        assertFalse(scLocked.trackedUserIds.contains(HIDDEN_USER_ID));
        assertTrue(scLocked.trackedUserIds.contains(VISIBLE_USER_ID));
        assertEquals(1, scLocked.events.size());
        assertEquals(VISIBLE_USER_ID, scLocked.events.get(0).userId);

        LocalHiddenMessagesStore.State lhLocked = LocalHiddenMessagesStore.deserialize(lockedCapture.localHiddenMessagesJson);
        assertEquals(1, lhLocked.keys.size());
        assertTrue(lhLocked.keys.contains("0:" + VISIBLE_CHANNEL_ID + ":21"));

        // Real unlock: concealed dialogs are included for owner export
        HiddenChatsSession.markUnlocked(false);
        VaultModels.AccountState unlockedCapture = VaultAccountStateBridge.captureForAccount(0);
        assertEquals(2, unlockedCapture.localPinnedDialogs.size());
        assertEquals(2, unlockedCapture.deletedExcludedChats.size());
        assertEquals(2, unlockedCapture.filterShadowBans.size());
        assertEquals(2, unlockedCapture.filterWhitelistedChats.size());
        assertEquals(2, MessageBookmarksStore.deserialize(unlockedCapture.messageBookmarksJson).entries.size());
        assertEquals(2, LocalHiddenMessagesStore.deserialize(unlockedCapture.localHiddenMessagesJson).keys.size());
    }

    @Test
    public void applyForAccountRemapsPerAccountStateAndMergesWithoutClobbering() {
        long existingAcc1Pin = -100333L;
        long existingExcluded = -100444L;
        long importedPin = -100222L;

        // Pre-existing state on account 1
        LocalPinnedChats.setLocalPinnedDialogIds(1, Collections.singletonList(existingAcc1Pin));
        Map<Long, String> existingDel = new LinkedHashMap<>();
        existingDel.put(existingExcluded, "Keep Me");
        DeletedMessagesConfig.saveExcludedDialogs(existingDel);

        MessageBookmarksStore.toggle(new MessageBookmarksStore.BookmarkEntry(
                1, existingAcc1Pin, 5, "ExistingChat", "A", "keep", 500L));
        LocalHiddenMessagesStore.hide(1, existingAcc1Pin, 7);

        // Incoming state captured from account 0
        MessageBookmarksStore.State incomingBm = new MessageBookmarksStore.State();
        incomingBm.entries.add(new MessageBookmarksStore.BookmarkEntry(
                0, importedPin, 12, "ImportedChat", "B", "imported", 600L));

        LocalHiddenMessagesStore.State incomingHidden = new LocalHiddenMessagesStore.State();
        incomingHidden.keys.add("0:" + importedPin + ":19");

        SpecialContactsStore.State incomingSc = new SpecialContactsStore.State();
        incomingSc.trackedUserIds.add(9001L);

        VaultModels.AccountState importedState = new VaultModels.AccountState(
                Collections.singletonList(importedPin),
                4,
                Collections.singletonMap(importedPin, "Imported Excluded"),
                Collections.singletonList(new VaultModels.ShadowBanItem(9002L, "ban", "Banner")),
                Collections.singletonList(new VaultModels.ChatRefItem(importedPin, "Whitelisted")),
                MessageBookmarksStore.serialize(incomingBm),
                SpecialContactsStore.serialize(incomingSc),
                LocalHiddenMessagesStore.serialize(incomingHidden));

        VaultAccountStateBridge.ApplyOutcome outcome = VaultAccountStateBridge.applyForAccount(1, importedState);
        assertTrue(outcome.itemsApplied >= 7);
        assertTrue(outcome.needsRestart);

        List<Long> pinsAcc1 = LocalPinnedChats.getLocalPinnedDialogIds(1);
        assertTrue(pinsAcc1.contains(importedPin));
        assertTrue(pinsAcc1.contains(existingAcc1Pin));
        assertEquals(4, LocalFolderOrder.getLocalAllChatsIndex(1));

        Map<Long, String> mergedExcluded = DeletedMessagesConfig.getExcludedDialogs();
        assertEquals("Keep Me", mergedExcluded.get(existingExcluded));
        assertEquals("Imported Excluded", mergedExcluded.get(importedPin));

        assertTrue(MessageBookmarksStore.isBookmarked(1, existingAcc1Pin, 5));
        assertTrue(MessageBookmarksStore.isBookmarked(1, importedPin, 12));
        assertTrue(SpecialContactsStore.isTracked(9001L));
        assertTrue(LocalHiddenMessagesStore.isHidden(1, existingAcc1Pin, 7));
        assertTrue(LocalHiddenMessagesStore.isHidden(1, importedPin, 19));
    }

    @Test
    public void captureAndApplyRespectGhostOverridesAndHiddenChatPrivacy() {
        HiddenChatsConfig.State hc = new HiddenChatsConfig.State();
        hc.enabled = true;
        String[] h = HiddenChatsConfig.hashPin("1234");
        hc.pinHash = h[0];
        hc.pinSalt = h[1];
        HiddenChatsConfig.save(hc);
        HiddenChatsConfig.setDialogHidden(0, -100777L, true);

        com.magiii.televipnext.features.ghost.GhostConfig.setChatOverride(
                -100777L, com.magiii.televipnext.features.ghost.GhostConfig.OVERRIDE_FORCE_GHOST, "Hidden Room");
        com.magiii.televipnext.features.ghost.GhostConfig.setChatOverride(
                -100888L, com.magiii.televipnext.features.ghost.GhostConfig.OVERRIDE_ALWAYS_VISIBLE, "Visible Room");

        HiddenChatsSession.lockNow();
        VaultModels.AccountState lockedCapture = VaultAccountStateBridge.captureForAccount(0);
        assertTrue(lockedCapture.ghostOverridesData.contains("-100888"));
        org.junit.Assert.assertFalse(lockedCapture.ghostOverridesData.contains("-100777"));

        HiddenChatsSession.markUnlocked(false);
        VaultModels.AccountState unlockedCapture = VaultAccountStateBridge.captureForAccount(0);
        assertTrue(unlockedCapture.ghostOverridesData.contains("-100888"));
        assertTrue(unlockedCapture.ghostOverridesData.contains("-100777"));

        VaultModels.AccountState importedState = new VaultModels.AccountState(
                null, -1, null, null, null, "", "", "",
                "-100999\t" + com.magiii.televipnext.features.ghost.GhostConfig.OVERRIDE_FORCE_GHOST + "\t0\t0\tImported Ghost");
        VaultAccountStateBridge.ApplyOutcome outcome = VaultAccountStateBridge.applyForAccount(1, importedState);
        assertTrue(outcome.itemsApplied >= 1);
        assertEquals(
                com.magiii.televipnext.features.ghost.GhostConfig.OVERRIDE_FORCE_GHOST,
                com.magiii.televipnext.features.ghost.GhostConfig.getChatOverride(-100999L));
        assertEquals(
                com.magiii.televipnext.features.ghost.GhostConfig.OVERRIDE_ALWAYS_VISIBLE,
                com.magiii.televipnext.features.ghost.GhostConfig.getChatOverride(-100888L));
    }
}
