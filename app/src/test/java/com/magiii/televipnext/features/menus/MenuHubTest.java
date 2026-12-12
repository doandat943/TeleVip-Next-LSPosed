package com.magiii.televipnext.features.menus;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.language.Keys;

import org.junit.After;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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

        String json = MenuHubConfig.serialize(s);
        assertTrue(json.contains("\"pinnedMainIds\""));
        assertTrue(json.contains("\"pinnedChatIds\""));
        assertTrue(json.contains("\"messagePinOverrides\""));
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
        assertEquals(4, MenuHubConfig.countCustomPinnedOverrides(restored));

        MenuHubConfig.State malformed = MenuHubConfig.deserialize("{broken-json");
        assertEquals(MenuHubConfig.MODE_HUB, malformed.mainMenuMode);
        assertEquals(MenuHubConfig.MODE_HUB, malformed.chatMenuMode);
        assertEquals(MenuHubConfig.MODE_HUB, malformed.messageMenuMode);
        assertEquals(0, MenuHubConfig.countCustomPinnedOverrides(malformed));
    }

    @Test
    public void defaultPlacementsMatchSpec() {
        assertEquals(8, MenuHubConfig.MAIN_ACTION_META.size());
        MenuHubConfig.State s = new MenuHubConfig.State();
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MAIN_ACTION_META) {
            assertFalse("Expected unpinned default for " + meta.id, meta.defaultPinned);
            assertFalse(MenuHubConfig.isMainPinned(s, meta.id));
        }

        assertEquals(16, MenuHubConfig.CHAT_ACTION_META.size());
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.CHAT_ACTION_META) {
            assertFalse("Expected unpinned default for " + meta.id, meta.defaultPinned);
            assertFalse(MenuHubConfig.isChatPinned(s, meta.id));
        }

        assertEquals(23, MenuHubConfig.MESSAGE_ACTION_META.size());
        Set<String> expectedPinned = new HashSet<>(Arrays.asList(
                MenuHubConfig.MSG_OUTGOING_READ_TIME,
                MenuHubConfig.MSG_EDITS_HISTORY,
                MenuHubConfig.MSG_DELETED_INFO,
                MenuHubConfig.MSG_LOCAL_DELETE,
                MenuHubConfig.MSG_MARK_SECRET_VIEWED
        ));
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MESSAGE_ACTION_META) {
            boolean expected = expectedPinned.contains(meta.id);
            assertEquals("Unexpected defaultPinned for " + meta.id, expected, meta.defaultPinned);
            assertEquals(expected, MenuHubConfig.defaultMessagePinned(meta.id));
            assertEquals(expected, MenuHubConfig.isMessagePinned(s, meta.id));
        }

        assertEquals(0, MenuHubConfig.countCustomPinnedOverrides(s));
        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_DND, true);
        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_GHOST_MODE, true);
        MenuHubConfig.setMessagePinned(s, MenuHubConfig.MSG_DELETED_INFO, false);
        assertEquals(3, MenuHubConfig.countCustomPinnedOverrides(s));

        MenuHubConfig.resetPinnedOverrides(s);
        assertEquals(0, MenuHubConfig.countCustomPinnedOverrides(s));
        assertFalse(MenuHubConfig.isMainPinned(s, MenuHubConfig.MAIN_DND));
        assertFalse(MenuHubConfig.isChatPinned(s, MenuHubConfig.CHAT_GHOST_MODE));
        assertTrue(MenuHubConfig.isMessagePinned(s, MenuHubConfig.MSG_DELETED_INFO));
    }

    @Test
    public void resolveMainRouting_handlesHubPinAndFlatModes() {
        List<String> avail = Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_PROXY,
                MenuHubConfig.MAIN_DND,
                MenuHubConfig.MAIN_GHOST_MODE);

        MenuHubConfig.State s = new MenuHubConfig.State();
        MenuHubConfig.RoutingResult rHubAll = MenuHubConfig.resolveMainRouting(s, avail);
        assertTrue(rHubAll.directIds.isEmpty());
        assertEquals(avail, rHubAll.hubIds);
        assertTrue(rHubAll.showHubEntry);

        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_DND, true);
        MenuHubConfig.RoutingResult rMixed = MenuHubConfig.resolveMainRouting(s, avail);
        assertEquals(Arrays.asList(MenuHubConfig.MAIN_DND), rMixed.directIds);
        assertEquals(Arrays.asList(
                MenuHubConfig.MAIN_TELEVIP_SETTINGS,
                MenuHubConfig.MAIN_PROXY,
                MenuHubConfig.MAIN_GHOST_MODE), rMixed.hubIds);
        assertTrue(rMixed.showHubEntry);

        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_TELEVIP_SETTINGS, true);
        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_PROXY, true);
        MenuHubConfig.setMainPinned(s, MenuHubConfig.MAIN_GHOST_MODE, true);
        MenuHubConfig.RoutingResult rAllPinned = MenuHubConfig.resolveMainRouting(s, avail);
        assertEquals(avail, rAllPinned.directIds);
        assertTrue(rAllPinned.hubIds.isEmpty());
        assertFalse(rAllPinned.showHubEntry);

        MenuHubConfig.resetPinnedOverrides(s);
        s.mainMenuMode = MenuHubConfig.MODE_FLAT;
        MenuHubConfig.RoutingResult rFlat = MenuHubConfig.resolveMainRouting(s, avail);
        assertEquals(avail, rFlat.directIds);
        assertTrue(rFlat.hubIds.isEmpty());
        assertFalse(rFlat.showHubEntry);
    }

    @Test
    public void resolveChatRouting_handlesHubPinAndFlatModes() {
        List<String> avail = Arrays.asList(
                MenuHubConfig.CHAT_GHOST_MODE,
                MenuHubConfig.CHAT_MARK_READ,
                MenuHubConfig.CHAT_BOOKMARKS,
                MenuHubConfig.CHAT_EXPORT_HISTORY);

        // 1. Default HUB: all 4 in hub, 0 direct
        MenuHubConfig.State s = new MenuHubConfig.State();
        MenuHubConfig.RoutingResult rHubAll = MenuHubConfig.resolveChatRouting(s, avail);
        assertTrue(rHubAll.directIds.isEmpty());
        assertEquals(avail, rHubAll.hubIds);
        assertTrue(rHubAll.showHubEntry);

        // 2. Mixed: 1 pinned, 3 in hub
        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_MARK_READ, true);
        MenuHubConfig.RoutingResult rMixed = MenuHubConfig.resolveChatRouting(s, avail);
        assertEquals(Arrays.asList(MenuHubConfig.CHAT_MARK_READ), rMixed.directIds);
        assertEquals(Arrays.asList(
                MenuHubConfig.CHAT_GHOST_MODE,
                MenuHubConfig.CHAT_BOOKMARKS,
                MenuHubConfig.CHAT_EXPORT_HISTORY), rMixed.hubIds);
        assertTrue(rMixed.showHubEntry);

        // 3. All pinned -> hub entry omitted cleanly
        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_GHOST_MODE, true);
        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_BOOKMARKS, true);
        MenuHubConfig.setChatPinned(s, MenuHubConfig.CHAT_EXPORT_HISTORY, true);
        MenuHubConfig.RoutingResult rAllPinned = MenuHubConfig.resolveChatRouting(s, avail);
        assertEquals(avail, rAllPinned.directIds);
        assertTrue(rAllPinned.hubIds.isEmpty());
        assertFalse(rAllPinned.showHubEntry);

        // 4. FLAT mode -> every available item direct even after reset, hub never shown
        MenuHubConfig.resetPinnedOverrides(s);
        s.chatMenuMode = MenuHubConfig.MODE_FLAT;
        MenuHubConfig.RoutingResult rFlat = MenuHubConfig.resolveChatRouting(s, avail);
        assertEquals(avail, rFlat.directIds);
        assertTrue(rFlat.hubIds.isEmpty());
        assertFalse(rFlat.showHubEntry);
    }

    @Test
    public void resolveMessageRouting_syncsWithMessageMenuConfigAndMasterSwitch() {
        MenuHubConfig.State hub = new MenuHubConfig.State();
        MessageMenuConfig.State msgCfg = new MessageMenuConfig.State();

        // Turn off a pack action -> excluded from both direct & hub
        msgCfg.repeatMessage = false;
        MenuHubConfig.setMessagePinned(hub, MenuHubConfig.MSG_SAVE_TO_SAVED, true);
        List<String> avail = Arrays.asList(
                MenuHubConfig.MSG_SAVE_TO_SAVED,
                MenuHubConfig.MSG_REPEAT,
                MenuHubConfig.MSG_BOOKMARK,
                MenuHubConfig.MSG_AI_ACTIONS,
                MenuHubConfig.MSG_DELETED_INFO);
        MenuHubConfig.RoutingResult rNormal = MenuHubConfig.resolveMessageRouting(hub, msgCfg, avail);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_SAVE_TO_SAVED, MenuHubConfig.MSG_DELETED_INFO), rNormal.directIds);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_BOOKMARK, MenuHubConfig.MSG_AI_ACTIONS), rNormal.hubIds);
        assertTrue(rNormal.showHubEntry);

        // Disabling master switch hides all 12 pack actions while preserving independent features
        msgCfg.enabled = false;
        MenuHubConfig.RoutingResult rDisabledPack = MenuHubConfig.resolveMessageRouting(hub, msgCfg, avail);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_DELETED_INFO), rDisabledPack.directIds);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_AI_ACTIONS), rDisabledPack.hubIds);
        assertTrue(rDisabledPack.showHubEntry);

        // Unpinning contextual action moves it to hub; resetPinnedOverrides restores pin defaults
        // while preserving MessageMenuConfig booleans and hiddenNativeOptionIds
        msgCfg.enabled = true;
        msgCfg.hiddenNativeOptionIds.add(23);
        msgCfg.replyInPrivate = true;
        MenuHubConfig.setMessagePinned(hub, MenuHubConfig.MSG_DELETED_INFO, false);
        assertFalse(MenuHubConfig.isMessagePinned(hub, MenuHubConfig.MSG_DELETED_INFO));

        MenuHubConfig.resetPinnedOverrides(hub);
        assertEquals(0, MenuHubConfig.countCustomPinnedOverrides(hub));
        assertTrue(MenuHubConfig.isMessagePinned(hub, MenuHubConfig.MSG_DELETED_INFO));
        assertFalse(MenuHubConfig.isMessagePinned(hub, MenuHubConfig.MSG_SAVE_TO_SAVED));
        assertTrue(msgCfg.replyInPrivate);
        assertTrue(msgCfg.hiddenNativeOptionIds.contains(23));
    }

    @Test
    public void formatSummaryLabel_reflectsModesAndHiddenNativeCount() {
        MenuHubConfig.State hub = new MenuHubConfig.State();
        MessageMenuConfig.State msgCfg = new MessageMenuConfig.State();

        assertEquals("Hub", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));

        hub.mainMenuMode = MenuHubConfig.MODE_FLAT;
        assertEquals("Hub / Flat", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));

        hub.chatMenuMode = MenuHubConfig.MODE_FLAT;
        assertEquals("Hub / Flat", MenuHubConfig.formatSummaryLabel(hub, msgCfg, "Hub", "Flat"));

        hub.messageMenuMode = MenuHubConfig.MODE_FLAT;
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
}
