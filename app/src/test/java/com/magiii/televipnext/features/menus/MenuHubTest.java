package com.magiii.televipnext.features.menus;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MenuHubTest {

    @After
    public void tearDown() {
        MenuHubConfig.getStoreForTests().resetForTests();
    }

    @Test
    public void serializationRoundTripAndMalformedFallbackWork() {
        MenuHubConfig.State s = new MenuHubConfig.State();
        s.mainMenuMode = MenuHubConfig.MODE_FLAT;
        s.chatMenuMode = MenuHubConfig.MODE_FLAT;
        s.messageMenuMode = MenuHubConfig.MODE_HUB;
        assertTrue(MenuHubConfig.toggleMainPin(s, MenuHubConfig.MAIN_DND));
        assertTrue(MenuHubConfig.toggleChatPin(s, MenuHubConfig.CHAT_MARK_READ));
        assertTrue(MenuHubConfig.toggleMessagePin(s, MenuHubConfig.MSG_AI_ACTIONS));
        // Unpin a default-pinned contextual message action
        assertFalse(MenuHubConfig.toggleMessagePin(s, MenuHubConfig.MSG_DELETED_INFO));
        // Hide a main/chat/message item and unhide a default-hidden message item
        assertTrue(MenuHubConfig.toggleMainHidden(s, MenuHubConfig.MAIN_PROXY_SCRAPER));
        assertTrue(MenuHubConfig.toggleChatHidden(s, MenuHubConfig.CHAT_WALLPAPER));
        assertTrue(MenuHubConfig.toggleMessageHidden(s, MenuHubConfig.MSG_REPEAT));
        assertFalse(MenuHubConfig.toggleMessageHidden(s, MenuHubConfig.MSG_REPLY_IN_PRIVATE));

        // Reorder items across main, chat, and message menus
        assertTrue(MenuHubConfig.moveMainItem(
                s,
                Arrays.asList(MenuHubConfig.MAIN_TELEVIP_SETTINGS, MenuHubConfig.MAIN_PROXY, MenuHubConfig.MAIN_BOOKMARKS),
                MenuHubConfig.MAIN_BOOKMARKS,
                Integer.MIN_VALUE));
        assertTrue(MenuHubConfig.moveChatItem(
                s,
                Arrays.asList(MenuHubConfig.CHAT_GHOST_MODE, MenuHubConfig.CHAT_MARK_READ),
                MenuHubConfig.CHAT_GHOST_MODE,
                1));
        assertTrue(MenuHubConfig.moveMessageItem(
                s,
                Arrays.asList(MenuHubConfig.MSG_SAVE_TO_SAVED, MenuHubConfig.MSG_FORWARD_NO_QUOTE, MenuHubConfig.MSG_REPEAT),
                MenuHubConfig.MSG_SAVE_TO_SAVED,
                1));

        String json = MenuHubConfig.serialize(s);
        assertTrue(json.contains("\"pinnedMainIds\""));
        assertTrue(json.contains("\"pinnedChatIds\""));
        assertTrue(json.contains("\"messagePinOverrides\""));
        assertTrue(json.contains("\"hiddenMainIds\""));
        assertTrue(json.contains("\"hiddenChatIds\""));
        assertTrue(json.contains("\"messageHiddenOverrides\""));
        assertTrue(json.contains("\"mainOrder\""));
        assertTrue(json.contains("\"chatOrder\""));
        assertTrue(json.contains("\"messageOrder\""));
        assertFalse(json.contains("chatPlacements"));
        assertFalse(json.contains("messagePlacements"));

        MenuHubConfig.State restored = MenuHubConfig.deserialize(json);
        assertEquals(MenuHubConfig.MODE_FLAT, restored.mainMenuMode);
        assertEquals(MenuHubConfig.MODE_FLAT, restored.chatMenuMode);
        assertEquals(MenuHubConfig.MODE_HUB, restored.messageMenuMode);
        assertTrue(MenuHubConfig.isMainPinned(restored, MenuHubConfig.MAIN_DND));
        assertTrue(MenuHubConfig.isChatPinned(restored, MenuHubConfig.CHAT_MARK_READ));
        assertTrue(MenuHubConfig.isMessagePinned(restored, MenuHubConfig.MSG_AI_ACTIONS));
        assertFalse(MenuHubConfig.isMessagePinned(restored, MenuHubConfig.MSG_DELETED_INFO));
        assertTrue(MenuHubConfig.isMainHidden(restored, MenuHubConfig.MAIN_PROXY_SCRAPER));
        assertTrue(MenuHubConfig.isChatHidden(restored, MenuHubConfig.CHAT_WALLPAPER));
        assertTrue(MenuHubConfig.isMessageHidden(restored, MenuHubConfig.MSG_REPEAT));
        assertFalse(MenuHubConfig.isMessageHidden(restored, MenuHubConfig.MSG_REPLY_IN_PRIVATE));
        assertEquals(MenuHubConfig.MAIN_BOOKMARKS, MenuHubConfig.getOrderedMainIds(restored).get(0));
        assertEquals(MenuHubConfig.CHAT_MARK_READ, MenuHubConfig.getOrderedChatIds(restored).get(0));
        assertEquals(MenuHubConfig.MSG_FORWARD_NO_QUOTE, MenuHubConfig.getOrderedMessageIds(restored).get(0));
        assertEquals(4, MenuHubConfig.countMainCustomizations(restored));
        assertEquals(4, MenuHubConfig.countChatCustomizations(restored));
        assertEquals(5, MenuHubConfig.countMessageCustomizations(restored, null));
        assertEquals(13, MenuHubConfig.countAllCustomizations(restored, null));

        MenuHubConfig.State malformed = MenuHubConfig.deserialize("{broken-json");
        assertEquals(MenuHubConfig.MODE_HUB, malformed.mainMenuMode);
        assertEquals(MenuHubConfig.MODE_HUB, malformed.chatMenuMode);
        assertEquals(MenuHubConfig.MODE_HUB, malformed.messageMenuMode);
        assertEquals(0, MenuHubConfig.countAllCustomizations(malformed, null));
    }

    @Test
    public void reorderingVisibleNeighborJumpToEndsAndResetWork() {
        MenuHubConfig.State s = new MenuHubConfig.State();
        List<String> vis = Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_PROXY,
                MenuHubConfig.MAIN_VAULT);

        // Moving earlier from index 0 or later from last index is a no-op
        assertFalse(MenuHubConfig.moveMainItem(s, vis, MenuHubConfig.MAIN_TELEVIP_SETTINGS, -1));
        assertFalse(MenuHubConfig.moveMainItem(s, vis, MenuHubConfig.MAIN_VAULT, 1));
        assertTrue(s.mainOrder.isEmpty());

        // Swap across skipped default item MAIN_BOOKMARKS: [SETTINGS, PROXY, VAULT] -> swap PROXY & VAULT
        assertTrue(MenuHubConfig.moveMainItem(s, vis, MenuHubConfig.MAIN_PROXY, 1));
        List<String> orderedAfterSwap = MenuHubConfig.getOrderedMainIds(s);
        assertTrue(orderedAfterSwap.indexOf(MenuHubConfig.MAIN_VAULT)
                < orderedAfterSwap.indexOf(MenuHubConfig.MAIN_PROXY));
        assertFalse(s.mainOrder.isEmpty());

        // Swapping back restores default canonical order and clears custom list cleanly
        List<String> visAfterSwap = Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_VAULT,
                MenuHubConfig.MAIN_PROXY);
        assertTrue(MenuHubConfig.moveMainItem(s, visAfterSwap, MenuHubConfig.MAIN_PROXY, -1));
        assertTrue(s.mainOrder.isEmpty());

        // Jump to last & jump to first propagate through resolveMainRouting
        assertTrue(MenuHubConfig.moveMainItem(s, vis, MenuHubConfig.MAIN_TELEVIP_SETTINGS, Integer.MAX_VALUE));
        MenuHubConfig.RoutingResult r = MenuHubConfig.resolveMainRouting(s, vis);
        assertEquals(Arrays.asList(
                MenuHubConfig.MAIN_PROXY,
                MenuHubConfig.MAIN_VAULT,
                MenuHubConfig.MAIN_TELEVIP_SETTINGS), r.hubIds);

        assertTrue(MenuHubConfig.moveMainItem(
                s, r.hubIds, MenuHubConfig.MAIN_TELEVIP_SETTINGS, Integer.MIN_VALUE));
        assertEquals(Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_PROXY,
                MenuHubConfig.MAIN_VAULT), MenuHubConfig.resolveMainRouting(s, vis).hubIds);

        // Chat + Message custom order cleared by resetAllCustomizations
        MenuHubConfig.moveChatItem(
                s,
                Arrays.asList(MenuHubConfig.CHAT_GHOST_MODE, MenuHubConfig.CHAT_MARK_READ),
                MenuHubConfig.CHAT_MARK_READ, -1);
        MenuHubConfig.moveMessageItem(
                s,
                Arrays.asList(MenuHubConfig.MSG_SAVE_TO_SAVED, MenuHubConfig.MSG_FORWARD_NO_QUOTE),
                MenuHubConfig.MSG_FORWARD_NO_QUOTE, -1);
        MessageMenuConfig.State msgCfg = new MessageMenuConfig.State();
        MessageMenuConfig.moveVisibleNativeOption(msgCfg, Arrays.asList(8, 2, 3), 3, Integer.MIN_VALUE);
        assertEquals(1, MenuHubConfig.countChatCustomizations(s));
        assertEquals(2, MenuHubConfig.countMessageCustomizations(s, msgCfg));

        MenuHubConfig.resetAllCustomizations(s, msgCfg);
        assertEquals(0, MenuHubConfig.countAllCustomizations(s, msgCfg));
        assertTrue(s.mainOrder.isEmpty());
        assertTrue(s.chatOrder.isEmpty());
        assertTrue(s.messageOrder.isEmpty());
        assertTrue(msgCfg.nativeOptionOrder.isEmpty());
    }

    @Test
    public void defaultPlacementsAndHideBehaviorMatchSpec() {
        assertEquals(8, MenuHubConfig.MAIN_ACTION_META.size());
        MenuHubConfig.State s = new MenuHubConfig.State();
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MAIN_ACTION_META) {
            assertFalse("Expected unpinned default for " + meta.id, meta.defaultPinned);
            assertFalse("Expected visible default for " + meta.id, meta.defaultHidden);
            assertFalse(MenuHubConfig.isMainPinned(s, meta.id));
            assertFalse(MenuHubConfig.isMainHidden(s, meta.id));
        }

        assertEquals(16, MenuHubConfig.CHAT_ACTION_META.size());
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.CHAT_ACTION_META) {
            assertFalse("Expected unpinned default for " + meta.id, meta.defaultPinned);
            assertFalse("Expected visible default for " + meta.id, meta.defaultHidden);
            assertFalse(MenuHubConfig.isChatPinned(s, meta.id));
            assertFalse(MenuHubConfig.isChatHidden(s, meta.id));
        }

        assertEquals(23, MenuHubConfig.MESSAGE_ACTION_META.size());
        Set<String> expectedPinned = new HashSet<>(Arrays.asList(
                MenuHubConfig.MSG_OUTGOING_READ_TIME,
                MenuHubConfig.MSG_EDITS_HISTORY,
                MenuHubConfig.MSG_DELETED_INFO,
                MenuHubConfig.MSG_LOCAL_DELETE,
                MenuHubConfig.MSG_MARK_SECRET_VIEWED
        ));
        Set<String> expectedHidden = new HashSet<>(Arrays.asList(
                MenuHubConfig.MSG_REPLY_IN_PRIVATE,
                MenuHubConfig.MSG_FORWARD_PLAIN_TEXT,
                MenuHubConfig.MSG_SAVE_COVER_ART,
                MenuHubConfig.MSG_HIDE_FOR_ME
        ));
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MESSAGE_ACTION_META) {
            boolean expPin = expectedPinned.contains(meta.id);
            boolean expHidden = expectedHidden.contains(meta.id);
            assertEquals("Unexpected defaultPinned for " + meta.id, expPin, meta.defaultPinned);
            assertEquals("Unexpected defaultHidden for " + meta.id, expHidden, meta.defaultHidden);
            assertEquals(expPin, MenuHubConfig.defaultMessagePinned(meta.id));
            assertEquals(expHidden, MenuHubConfig.defaultMessageHidden(meta.id));
            assertEquals(expPin, MenuHubConfig.isMessagePinned(s, meta.id));
            assertEquals(expHidden, MenuHubConfig.isMessageHidden(s, meta.id));
        }

        // Hiding a pinned non-default-pinned item clears its pin automatically
        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_DND, true);
        MenuHubConfig.setMainHidden(s, MenuHubConfig.MAIN_DND, true);
        assertFalse(MenuHubConfig.isMainPinned(s, MenuHubConfig.MAIN_DND));
        assertTrue(MenuHubConfig.isMainHidden(s, MenuHubConfig.MAIN_DND));

        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_GHOST_MODE, true);
        MenuHubConfig.setChatHidden(s, MenuHubConfig.CHAT_GHOST_MODE, true);
        assertFalse(MenuHubConfig.isChatPinned(s, MenuHubConfig.CHAT_GHOST_MODE));
        assertTrue(MenuHubConfig.isChatHidden(s, MenuHubConfig.CHAT_GHOST_MODE));

        MenuHubConfig.setMessagePinned(s, MenuHubConfig.MSG_AI_ACTIONS, true);
        MenuHubConfig.setMessageHidden(s, MenuHubConfig.MSG_AI_ACTIONS, true);
        assertFalse(MenuHubConfig.isMessagePinned(s, MenuHubConfig.MSG_AI_ACTIONS));
        assertTrue(MenuHubConfig.isMessageHidden(s, MenuHubConfig.MSG_AI_ACTIONS));

        // Hiding a default-pinned contextual action hides it cleanly while keeping default pin when restored
        MenuHubConfig.setMessageHidden(s, MenuHubConfig.MSG_DELETED_INFO, true);
        assertTrue(MenuHubConfig.isMessageHidden(s, MenuHubConfig.MSG_DELETED_INFO));
        MenuHubConfig.setMessageHidden(s, MenuHubConfig.MSG_DELETED_INFO, false);
        assertTrue(MenuHubConfig.isMessagePinned(s, MenuHubConfig.MSG_DELETED_INFO));

        MessageMenuConfig.State msgCfg = new MessageMenuConfig.State();
        msgCfg.hiddenNativeOptionIds.add(23);
        s.mainMenuMode = MenuHubConfig.MODE_FLAT;
        assertTrue(MenuHubConfig.countAllCustomizations(s, msgCfg) > 0);

        MenuHubConfig.resetAllCustomizations(s, msgCfg);
        assertEquals(0, MenuHubConfig.countAllCustomizations(s, msgCfg));
        assertEquals(MenuHubConfig.MODE_HUB, s.mainMenuMode);
        assertFalse(MenuHubConfig.isMainHidden(s, MenuHubConfig.MAIN_DND));
        assertFalse(MenuHubConfig.isChatHidden(s, MenuHubConfig.CHAT_GHOST_MODE));
        assertFalse(MenuHubConfig.isMessageHidden(s, MenuHubConfig.MSG_AI_ACTIONS));
        assertTrue(MenuHubConfig.isMessagePinned(s, MenuHubConfig.MSG_DELETED_INFO));
        assertTrue(msgCfg.hiddenNativeOptionIds.isEmpty());
    }

    @Test
    public void resolveMainRouting_handlesHubPinHideAndFlatModes() {
        List<String> avail = Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_PROXY,
                MenuHubConfig.MAIN_DND,
                MenuHubConfig.MAIN_GHOST_MODE);

        MenuHubConfig.State s = new MenuHubConfig.State();
        MenuHubConfig.RoutingResult rHubAll = MenuHubConfig.resolveMainRouting(s, avail);
        assertTrue(rHubAll.directIds.isEmpty());
        assertEquals(avail, rHubAll.hubIds);
        assertTrue(rHubAll.hiddenIds.isEmpty());
        assertTrue(rHubAll.showHubEntry);

        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_DND, true);
        MenuHubConfig.setMainHidden(s, MenuHubConfig.MAIN_PROXY, true);
        MenuHubConfig.RoutingResult rMixed = MenuHubConfig.resolveMainRouting(s, avail);
        assertEquals(Arrays.asList(MenuHubConfig.MAIN_DND), rMixed.directIds);
        assertEquals(Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_GHOST_MODE), rMixed.hubIds);
        assertEquals(Arrays.asList(MenuHubConfig.MAIN_PROXY), rMixed.hiddenIds);
        assertTrue(rMixed.showHubEntry);

        // Pin all remaining active items while one is hidden -> Hub entry stays accessible for drawer/edit
        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_TELEVIP_SETTINGS, true);
        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_GHOST_MODE, true);
        MenuHubConfig.RoutingResult rPinnedWithHidden = MenuHubConfig.resolveMainRouting(s, avail);
        assertEquals(Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_DND,
                MenuHubConfig.MAIN_GHOST_MODE), rPinnedWithHidden.directIds);
        assertTrue(rPinnedWithHidden.hubIds.isEmpty());
        assertEquals(Arrays.asList(MenuHubConfig.MAIN_PROXY), rPinnedWithHidden.hiddenIds);
        assertTrue(rPinnedWithHidden.showHubEntry);

        // Unhiding while all others pinned -> hub empty & hidden empty -> hub entry omitted
        MenuHubConfig.setMainHidden(s, MenuHubConfig.MAIN_PROXY, false);
        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_PROXY, true);
        MenuHubConfig.RoutingResult rAllPinned = MenuHubConfig.resolveMainRouting(s, avail);
        assertEquals(avail, rAllPinned.directIds);
        assertTrue(rAllPinned.hubIds.isEmpty());
        assertTrue(rAllPinned.hiddenIds.isEmpty());
        assertFalse(rAllPinned.showHubEntry);

        // Flat mode respects hidden items
        MenuHubConfig.resetMainCustomizations(s);
        MenuHubConfig.setMainHidden(s, MenuHubConfig.MAIN_PROXY, true);
        s.mainMenuMode = MenuHubConfig.MODE_FLAT;
        MenuHubConfig.RoutingResult rFlat = MenuHubConfig.resolveMainRouting(s, avail);
        assertEquals(Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_DND,
                MenuHubConfig.MAIN_GHOST_MODE), rFlat.directIds);
        assertTrue(rFlat.hubIds.isEmpty());
        assertEquals(Arrays.asList(MenuHubConfig.MAIN_PROXY), rFlat.hiddenIds);
        assertFalse(rFlat.showHubEntry);
    }

    @Test
    public void resolveChatRouting_handlesHubPinHideAndFlatModes() {
        List<String> avail = Arrays.asList(
                MenuHubConfig.CHAT_GHOST_MODE,
                MenuHubConfig.CHAT_MARK_READ,
                MenuHubConfig.CHAT_BOOKMARKS,
                MenuHubConfig.CHAT_EXPORT_HISTORY);

        MenuHubConfig.State s = new MenuHubConfig.State();
        MenuHubConfig.RoutingResult rHubAll = MenuHubConfig.resolveChatRouting(s, avail);
        assertTrue(rHubAll.directIds.isEmpty());
        assertEquals(avail, rHubAll.hubIds);
        assertTrue(rHubAll.hiddenIds.isEmpty());
        assertTrue(rHubAll.showHubEntry);

        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_MARK_READ, true);
        MenuHubConfig.setChatHidden(s, MenuHubConfig.CHAT_EXPORT_HISTORY, true);
        MenuHubConfig.RoutingResult rMixed = MenuHubConfig.resolveChatRouting(s, avail);
        assertEquals(Arrays.asList(MenuHubConfig.CHAT_MARK_READ), rMixed.directIds);
        assertEquals(Arrays.asList(
                MenuHubConfig.CHAT_GHOST_MODE,
                MenuHubConfig.CHAT_BOOKMARKS), rMixed.hubIds);
        assertEquals(Arrays.asList(MenuHubConfig.CHAT_EXPORT_HISTORY), rMixed.hiddenIds);
        assertTrue(rMixed.showHubEntry);

        // Hide everything in MODE_HUB -> showHubEntry stays true so user can customize or run from drawer
        MenuHubConfig.setChatHidden(s, MenuHubConfig.CHAT_GHOST_MODE, true);
        MenuHubConfig.setChatHidden(s, MenuHubConfig.CHAT_MARK_READ, true);
        MenuHubConfig.setChatHidden(s, MenuHubConfig.CHAT_BOOKMARKS, true);
        MenuHubConfig.RoutingResult rAllHidden = MenuHubConfig.resolveChatRouting(s, avail);
        assertTrue(rAllHidden.directIds.isEmpty());
        assertTrue(rAllHidden.hubIds.isEmpty());
        assertEquals(avail, rAllHidden.hiddenIds);
        assertTrue(rAllHidden.showHubEntry);

        MenuHubConfig.resetChatCustomizations(s);
        s.chatMenuMode = MenuHubConfig.MODE_FLAT;
        MenuHubConfig.RoutingResult rFlat = MenuHubConfig.resolveChatRouting(s, avail);
        assertEquals(avail, rFlat.directIds);
        assertTrue(rFlat.hubIds.isEmpty());
        assertFalse(rFlat.showHubEntry);
    }

    @Test
    public void resolveMessageRouting_handlesDefaultHiddenCustomHideAndHasHiddenNative() {
        MenuHubConfig.State hub = new MenuHubConfig.State();
        List<String> avail = Arrays.asList(
                MenuHubConfig.MSG_SAVE_TO_SAVED,
                MenuHubConfig.MSG_REPEAT,
                MenuHubConfig.MSG_REPLY_IN_PRIVATE, // defaultHidden = true
                MenuHubConfig.MSG_BOOKMARK,
                MenuHubConfig.MSG_AI_ACTIONS,
                MenuHubConfig.MSG_DELETED_INFO);    // defaultPinned = true

        // Hide Repeat manually, pin Save to Saved
        MenuHubConfig.setMessageHidden(hub, MenuHubConfig.MSG_REPEAT, true);
        MenuHubConfig.setMessagePinned(hub, MenuHubConfig.MSG_SAVE_TO_SAVED, true);
        MenuHubConfig.RoutingResult rNormal = MenuHubConfig.resolveMessageRouting(hub, avail, false);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_SAVE_TO_SAVED, MenuHubConfig.MSG_DELETED_INFO), rNormal.directIds);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_BOOKMARK, MenuHubConfig.MSG_AI_ACTIONS), rNormal.hubIds);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_REPEAT, MenuHubConfig.MSG_REPLY_IN_PRIVATE), rNormal.hiddenIds);
        assertTrue(rNormal.showHubEntry);

        // Even when zero TeleVip items are in hub or hidden, hasHiddenNative keeps Hub entry accessible
        List<String> pinnedOnly = Arrays.asList(MenuHubConfig.MSG_DELETED_INFO);
        MenuHubConfig.RoutingResult rNoNativeHidden = MenuHubConfig.resolveMessageRouting(hub, pinnedOnly, false);
        assertFalse(rNoNativeHidden.showHubEntry);
        MenuHubConfig.RoutingResult rWithNativeHidden = MenuHubConfig.resolveMessageRouting(hub, pinnedOnly, true);
        assertTrue(rWithNativeHidden.showHubEntry);

        // Restore Reply in Private -> moves into hubIds
        MenuHubConfig.setMessageHidden(hub, MenuHubConfig.MSG_REPLY_IN_PRIVATE, false);
        assertTrue(MenuHubConfig.resolveMessageRouting(hub, avail, false).hubIds.contains(MenuHubConfig.MSG_REPLY_IN_PRIVATE));

        // Reset restores defaults across hub and MessageMenuConfig (hidden + unpinned + order)
        MessageMenuConfig.State msgCfg = new MessageMenuConfig.State();
        msgCfg.hiddenNativeOptionIds.add(23);
        MessageMenuConfig.toggleNativePin(msgCfg, 3);
        MenuHubConfig.setMessagePinned(hub, MenuHubConfig.MSG_DELETED_INFO, false);
        MenuHubConfig.resetMessageCustomizations(hub, msgCfg);

        assertEquals(0, MenuHubConfig.countMessageCustomizations(hub, msgCfg));
        assertTrue(msgCfg.hiddenNativeOptionIds.isEmpty());
        assertTrue(msgCfg.unpinnedNativeOptionIds.isEmpty());
        assertTrue(MenuHubConfig.isMessagePinned(hub, MenuHubConfig.MSG_DELETED_INFO));
        assertFalse(MenuHubConfig.isMessagePinned(hub, MenuHubConfig.MSG_SAVE_TO_SAVED));
        assertFalse(MenuHubConfig.isMessageHidden(hub, MenuHubConfig.MSG_REPEAT));
        assertTrue(MenuHubConfig.isMessageHidden(hub, MenuHubConfig.MSG_REPLY_IN_PRIVATE));
    }

    @Test
    public void formatSummaryLabel_reflectsModesAndHiddenNativeCount() {
        MenuHubConfig.State hub = new MenuHubConfig.State();
        MessageMenuConfig.State msgCfg = new MessageMenuConfig.State();

        assertEquals("Hub", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));

        MessageMenuConfig.toggleNativePin(msgCfg, 3);
        assertEquals("Hub \u00B7 -1", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));
        assertEquals(1, MenuHubConfig.countMessageCustomizations(hub, msgCfg));

        hub.mainMenuMode = MenuHubConfig.MODE_FLAT;
        assertEquals("Hub / Flat \u00B7 -1", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));

        hub.chatMenuMode = MenuHubConfig.MODE_FLAT;
        assertEquals("Hub / Flat \u00B7 -1", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));

        hub.messageMenuMode = MenuHubConfig.MODE_FLAT;
        // In Direct List mode, unpinned native items remain in outer menu, so summary only subtracts hidden items
        assertEquals("Flat", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));

        msgCfg.hiddenNativeOptionIds.add(23);
        msgCfg.hiddenNativeOptionIds.add(29);
        assertEquals("Flat \u00B7 -2", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));
    }

    @Test
    public void actionIdsHaveZeroCollisionsAndStayInValidRanges() {
        Set<String> mainIds = new HashSet<>();
        Set<Integer> mainMenuIds = new HashSet<>();
        mainMenuIds.add(MainMenuHubHooks.ID_MAIN_MENU_HUB);
        assertEquals(-90, MainMenuHubHooks.ID_MAIN_MENU_HUB);

        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MAIN_ACTION_META) {
            assertTrue("Duplicate main id: " + meta.id, mainIds.add(meta.id));
            assertTrue("Duplicate main numericId: " + meta.numericId, mainMenuIds.add(meta.numericId));
            assertTrue("Signed-byte violation for " + meta.id + ": " + meta.numericId,
                    meta.numericId >= -128 && meta.numericId <= -2);
        }
        assertEquals(8, mainIds.size());
        assertEquals(9, mainMenuIds.size());

        List<MainMenuHubHooks.MainMenuAction> registeredMain = MainMenuHubHooks.getRegisteredActions();
        assertEquals(8, registeredMain.size());

        Set<String> chatIds = new HashSet<>();
        Set<Integer> chatMenuIds = new HashSet<>();
        chatMenuIds.add(ChatMenuHubHooks.ID_CHAT_MENU_HUB);
        chatMenuIds.add(ChatMenuHubHooks.ID_CHAT_MENU_DIVIDER);
        assertEquals(-128, ChatMenuHubHooks.ID_CHAT_MENU_HUB);
        assertEquals(-127, ChatMenuHubHooks.ID_CHAT_MENU_DIVIDER);

        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.CHAT_ACTION_META) {
            assertTrue("Duplicate chat id: " + meta.id, chatIds.add(meta.id));
            assertTrue("Duplicate chat numericId: " + meta.numericId, chatMenuIds.add(meta.numericId));
            assertTrue("Signed-byte violation for " + meta.id + ": " + meta.numericId,
                    meta.numericId >= -128 && meta.numericId <= -2);
        }
        assertEquals(16, chatIds.size());
        assertEquals(18, chatMenuIds.size());

        for (Integer mainMenuId : mainMenuIds) {
            assertFalse("Main menu ID collides with chat menu ID: " + mainMenuId,
                    chatMenuIds.contains(mainMenuId));
        }

        List<ChatMenuHubHooks.ChatMenuAction> registeredChat = ChatMenuHubHooks.getRegisteredActions();
        assertEquals(16, registeredChat.size());

        Set<String> msgIds = new HashSet<>();
        Set<Integer> msgOptIds = new HashSet<>();
        msgOptIds.add(MessageMenuHubHooks.OPTION_MESSAGE_MENU_HUB);
        assertEquals(8353900, MessageMenuHubHooks.OPTION_MESSAGE_MENU_HUB);

        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MESSAGE_ACTION_META) {
            assertTrue("Duplicate msg id: " + meta.id, msgIds.add(meta.id));
            assertTrue("Duplicate msg optionId: " + meta.numericId, msgOptIds.add(meta.numericId));
        }
        assertEquals(23, msgIds.size());
        assertEquals(24, msgOptIds.size());

        List<MessageMenuHubHooks.MessageMenuAction> registeredMsg = MessageMenuHubHooks.getRegisteredActions();
        assertEquals(23, registeredMsg.size());
    }

    @Test
    public void settingsBackupCodecIncludesAndPreservesMenuHubData() {
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.MenuHubData));

        MenuHubConfig.State s = new MenuHubConfig.State();
        s.chatMenuMode = MenuHubConfig.MODE_FLAT;
        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_VAULT, true);
        String json = MenuHubConfig.serialize(s);

        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.MenuHubData, json);
        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(src, "2.0.0", false);
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertEquals(json, parsed.flatSettings.get(Keys.MenuHubData));
    }

    @Test
    public void popupMenuOrdering_placesDividerAndKeepsHubLastAndDirectCanonical() {
        final int dividerId = ChatMenuHubHooks.ID_CHAT_MENU_DIVIDER;
        final int hubId = ChatMenuHubHooks.ID_CHAT_MENU_HUB;
        final List<Integer> canonical = Arrays.asList(-124, -123, -120);

        // 1. Native items + Hub only -> [0..2, 3(divider), 4(hub)] already ordered, divider shown
        List<PopupMenuOrdering.LayoutEntry> hubOnly = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, true, false),
                new PopupMenuOrdering.LayoutEntry(1, 2, true, false),
                new PopupMenuOrdering.LayoutEntry(2, 3, true, false),
                new PopupMenuOrdering.LayoutEntry(3, dividerId, true, true),
                new PopupMenuOrdering.LayoutEntry(4, hubId, true, false));
        PopupMenuOrdering.OrderPlan plan1 = PopupMenuOrdering.planOrder(hubOnly, dividerId, canonical, hubId);
        assertTrue(plan1.showDivider);
        assertFalse(plan1.needsReorder);
        assertEquals(Arrays.asList(0, 1, 2, 3, 4), plan1.orderedIndices);

        // 2. Inline pin scenario: markRead (-123) appended after Hub -> moves ABOVE Hub, AFTER divider
        List<PopupMenuOrdering.LayoutEntry> inlinePinned = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, true, false),
                new PopupMenuOrdering.LayoutEntry(1, 2, true, false),
                new PopupMenuOrdering.LayoutEntry(2, dividerId, true, true),
                new PopupMenuOrdering.LayoutEntry(3, hubId, true, false),
                new PopupMenuOrdering.LayoutEntry(4, -123, true, false));
        PopupMenuOrdering.OrderPlan plan2 = PopupMenuOrdering.planOrder(inlinePinned, dividerId, canonical, hubId);
        assertTrue(plan2.showDivider);
        assertTrue(plan2.needsReorder);
        assertEquals(Arrays.asList(0, 1, 2, 4, 3), plan2.orderedIndices);

        // 3. Multiple pinned items added out of canonical order -> sorted canonically, Hub strictly last
        List<PopupMenuOrdering.LayoutEntry> multiOutOfOrder = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, true, false),
                new PopupMenuOrdering.LayoutEntry(1, hubId, true, false),
                new PopupMenuOrdering.LayoutEntry(2, -120, true, false),
                new PopupMenuOrdering.LayoutEntry(3, -123, true, false),
                new PopupMenuOrdering.LayoutEntry(4, dividerId, true, true),
                new PopupMenuOrdering.LayoutEntry(5, -124, true, false));
        PopupMenuOrdering.OrderPlan plan3 = PopupMenuOrdering.planOrder(multiOutOfOrder, dividerId, canonical, hubId);
        assertTrue(plan3.showDivider);
        assertTrue(plan3.needsReorder);
        assertEquals(Arrays.asList(0, 4, 5, 3, 2, 1), plan3.orderedIndices);

        // 4. Native trailing GapView already present -> no duplicate divider
        List<PopupMenuOrdering.LayoutEntry> trailingNativeGap = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, true, false),
                new PopupMenuOrdering.LayoutEntry(1, null, true, true),
                new PopupMenuOrdering.LayoutEntry(2, dividerId, true, true),
                new PopupMenuOrdering.LayoutEntry(3, hubId, true, false));
        PopupMenuOrdering.OrderPlan plan4 = PopupMenuOrdering.planOrder(trailingNativeGap, dividerId, canonical, hubId);
        assertFalse(plan4.showDivider);
        assertFalse(plan4.needsReorder);

        // 5. Zero visible native items -> no dangling top divider
        List<PopupMenuOrdering.LayoutEntry> noVisibleNative = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, false, false),
                new PopupMenuOrdering.LayoutEntry(1, dividerId, true, true),
                new PopupMenuOrdering.LayoutEntry(2, hubId, true, false));
        PopupMenuOrdering.OrderPlan plan5 = PopupMenuOrdering.planOrder(noVisibleNative, dividerId, canonical, hubId);
        assertFalse(plan5.showDivider);

        // 6. Zero visible TeleVip items -> no dangling bottom divider
        List<PopupMenuOrdering.LayoutEntry> noVisibleTeleVip = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, true, false),
                new PopupMenuOrdering.LayoutEntry(1, dividerId, true, true),
                new PopupMenuOrdering.LayoutEntry(2, -123, false, false),
                new PopupMenuOrdering.LayoutEntry(3, hubId, false, false));
        PopupMenuOrdering.OrderPlan plan6 = PopupMenuOrdering.planOrder(noVisibleTeleVip, dividerId, canonical, hubId);
        assertFalse(plan6.showDivider);

        // 7. Flat mode (no Hub entry, only direct items) -> divider shown, direct items ordered canonically
        List<PopupMenuOrdering.LayoutEntry> flatMode = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, true, false),
                new PopupMenuOrdering.LayoutEntry(1, -120, true, false),
                new PopupMenuOrdering.LayoutEntry(2, -124, true, false),
                new PopupMenuOrdering.LayoutEntry(3, dividerId, true, true));
        PopupMenuOrdering.OrderPlan plan7 = PopupMenuOrdering.planOrder(flatMode, dividerId, canonical, 0);
        assertTrue(plan7.showDivider);
        assertTrue(plan7.needsReorder);
        assertEquals(Arrays.asList(0, 3, 2, 1), plan7.orderedIndices);
    }

    @Test
    public void formatHubSubtext_formatsValidAndFallbackTemplates() {
        assertEquals("14 tools", PopupMenuOrdering.formatHubSubtext("%d tools", 14, "tools"));
        assertEquals("12 công cụ", PopupMenuOrdering.formatHubSubtext("%d công cụ", 12, "tools"));
        assertEquals("9 actions", PopupMenuOrdering.formatHubSubtext(null, 9, "actions"));
        assertEquals("9 actions", PopupMenuOrdering.formatHubSubtext("%s invalid %d", 9, "actions"));
        assertEquals("", PopupMenuOrdering.formatHubSubtext("%d tools", 0, "tools"));
    }

    @SuppressWarnings("unused")
    static final class DummySiblingContainer {
        CharSequence firstNull = null;
        CharSequence secondPopulated;

        DummySiblingContainer(CharSequence val) {
            this.secondPopulated = val;
        }
    }

    @SuppressWarnings("unused")
    static final class DummySubItemA {
        public void setText(CharSequence text) {}
        public void setSubtext(CharSequence subtext) {}
    }

    @SuppressWarnings("unused")
    static final class DummySubItemB {
        public void setText(CharSequence text) {}
        public void setRightIcon(int resId) {}
    }

    @Test
    public void popupMenuStyler_extractsNonNullFieldAndCachesMethodsPerClass() {
        ConcurrentHashMap<Class<?>, Field> fieldCache = new ConcurrentHashMap<>();
        DummySiblingContainer withFirstNull = new DummySiblingContainer("targetLayout");
        Object extracted = PopupMenuStyler.extractFieldByType(withFirstNull, CharSequence.class, fieldCache);
        assertEquals("targetLayout", extracted);
        assertEquals("secondPopulated", fieldCache.get(DummySiblingContainer.class).getName());

        PopupMenuStyler.SubItemMethods mA = PopupMenuStyler.resolveSubItemMethods(DummySubItemA.class);
        PopupMenuStyler.SubItemMethods mB = PopupMenuStyler.resolveSubItemMethods(DummySubItemB.class);
        assertNotNull(mA);
        assertNotNull(mB);
        assertEquals(DummySubItemA.class, mA.setText.getDeclaringClass());
        assertNotNull(mA.setSubtext);
        assertNull(mA.setRightIcon);
        assertEquals(DummySubItemB.class, mB.setText.getDeclaringClass());
        assertNull(mB.setSubtext);
        assertNotNull(mB.setRightIcon);
    }
}
