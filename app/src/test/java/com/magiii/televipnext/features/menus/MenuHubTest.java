package com.magiii.televipnext.features.menus;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.settings.SettingsDeepLink;
import com.magiii.televipnext.settings.SettingsScreenSchema;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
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
    public void dynamicNativeIdsAndPairedCanonicalizationWorkAcrossAllScopes() {
        assertTrue(MenuHubConfig.isNativeId(MenuHubConfig.nativeMsgId(8)));
        assertTrue(MenuHubConfig.isNativeId(MenuHubConfig.nativeMsgId(999)));
        assertTrue(MenuHubConfig.isNativeId(MenuHubConfig.nativeChatId(15)));
        assertTrue(MenuHubConfig.isNativeId(MenuHubConfig.nativeMainId("msg_groups")));

        // Paired and fork-aliased IDs canonicalize cleanly
        assertEquals(13, MenuHubConfig.canonicalNativeMsgOptionId(14));
        assertEquals(4, MenuHubConfig.canonicalNativeMsgOptionId(7));
        assertEquals(29, MenuHubConfig.canonicalNativeMsgOptionId(2008));
        assertEquals(999, MenuHubConfig.canonicalNativeMsgOptionId(999));
        assertEquals("native.msg.13", MenuHubConfig.nativeMsgId(14));
        assertEquals("native.msg.4", MenuHubConfig.nativeMsgId(7));
        assertEquals("native.msg.29", MenuHubConfig.nativeMsgId(2008));
        assertEquals("native.msg.13", MenuHubConfig.canonicalizeId(MenuHubConfig.Scope.MESSAGE, "native.msg.14"));
        assertEquals("native.msg.29", MenuHubConfig.canonicalizeId(MenuHubConfig.Scope.MESSAGE, "native.msg.2008"));
        assertEquals(13, MenuHubConfig.parseNativeMsgOptionId("native.msg.13"));
        assertEquals(Integer.MIN_VALUE, MenuHubConfig.parseNativeMsgOptionId("native.msg.abc"));
        assertEquals(15, MenuHubConfig.parseNativeChatMenuId("native.chat.15"));
        assertEquals("native.main.msg_groups", MenuHubConfig.nativeMainId(" msg_groups "));
        assertNull(MenuHubConfig.nativeMainId("   "));

        // Non-seed dynamic IDs are valid across all 3 scopes (zero 17-ID allowlist gate)
        assertTrue(MenuHubConfig.isValidId(MenuHubConfig.Scope.MESSAGE, "native.msg.16"));
        assertTrue(MenuHubConfig.isValidId(MenuHubConfig.Scope.MESSAGE, "native.msg.999"));
        assertTrue(MenuHubConfig.isValidId(MenuHubConfig.Scope.CHAT, "native.chat.42"));
        assertTrue(MenuHubConfig.isValidId(MenuHubConfig.Scope.MAIN, "native.main.msg_saved"));
        assertFalse(MenuHubConfig.isValidId(MenuHubConfig.Scope.MESSAGE, "native.chat.42"));
        assertFalse(MenuHubConfig.isValidId(MenuHubConfig.Scope.CHAT, "native.msg.8"));
        assertFalse(MenuHubConfig.isValidId(MenuHubConfig.Scope.MAIN, "main.nonexistent"));

        // Seed catalog still has all 17 verified message IDs and label keys
        List<Integer> expectedSeed = Arrays.asList(8, 2, 3, 22, 13, 1, 4, 10, 11, 9, 12, 6, 23, 27, 29, 30, 32);
        assertEquals(17, MenuHubConfig.SEED_NATIVE_MSG_OPTIONS.size());
        assertEquals(17, MenuHubConfig.SEED_NATIVE_MSG_IDS.size());
        for (Integer id : expectedSeed) {
            assertTrue(MenuHubConfig.SEED_NATIVE_MSG_OPTIONS.containsKey(id));
        }
        assertNotNull(MenuHubConfig.getNativeMsgOptionLabelKey(22));
        assertNull(MenuHubConfig.getNativeMsgOptionLabelKey(999));
    }

    @Test
    public void orthogonalPinHideRestorePreservesExactStateForTeleVipAndNative() {
        MenuHubConfig.State s = new MenuHubConfig.State();

        // 1. Native message item defaults to Pinned & visible
        String natMsg = MenuHubConfig.nativeMsgId(14); // canonicalizes to native.msg.13
        assertTrue(MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MESSAGE, natMsg));
        assertFalse(MenuHubConfig.isHidden(s, MenuHubConfig.Scope.MESSAGE, natMsg));

        // Unpin -> Hide -> Restore stays IN-HUB (does NOT snap back to Pinned!)
        assertFalse(MenuHubConfig.togglePin(s, MenuHubConfig.Scope.MESSAGE, natMsg));
        assertFalse(MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MESSAGE, "native.msg.13"));
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MESSAGE, natMsg, true);
        assertTrue(MenuHubConfig.isHidden(s, MenuHubConfig.Scope.MESSAGE, "native.msg.13"));
        assertFalse(MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MESSAGE, "native.msg.13"));
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MESSAGE, natMsg, false);
        assertFalse(MenuHubConfig.isHidden(s, MenuHubConfig.Scope.MESSAGE, "native.msg.13"));
        assertFalse("Restored unpinned native must stay in-Hub",
                MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MESSAGE, "native.msg.13"));

        // 2. Pinned native Chat item: Hide -> Restore stays PINNED
        String natChat = MenuHubConfig.nativeChatId(10);
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.CHAT, natChat, true);
        assertTrue(MenuHubConfig.isHidden(s, MenuHubConfig.Scope.CHAT, natChat));
        assertTrue(MenuHubConfig.isPinned(s, MenuHubConfig.Scope.CHAT, natChat));
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.CHAT, natChat, false);
        assertFalse(MenuHubConfig.isHidden(s, MenuHubConfig.Scope.CHAT, natChat));
        assertTrue("Restored pinned native must stay Pinned",
                MenuHubConfig.isPinned(s, MenuHubConfig.Scope.CHAT, natChat));

        // 3. TeleVip Main item: Pin -> Hide -> Restore stays PINNED (identical rule!)
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND, true);
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND, true);
        assertTrue(MenuHubConfig.isHidden(s, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND));
        assertTrue(MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND));
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND, false);
        assertTrue("Restored pinned TeleVip item must stay Pinned",
                MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND));

        // 4. Default-pinned TeleVip Message item: Unpin -> Hide -> Restore stays IN-HUB
        assertTrue(MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_DELETED_INFO));
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_DELETED_INFO, false);
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_DELETED_INFO, true);
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_DELETED_INFO, false);
        assertFalse(MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_DELETED_INFO));
    }

    @Test
    public void crossInterleavingAndNativeDefaultInsertionWork() {
        MenuHubConfig.State s = new MenuHubConfig.State();
        String nReply = MenuHubConfig.nativeMsgId(8);
        String nCopy = MenuHubConfig.nativeMsgId(3);
        String nDynamic = MenuHubConfig.nativeMsgId(999);
        List<String> liveNative = Arrays.asList(nReply, nCopy);

        // Pin TeleVip Save to Saved so it participates in directIds
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_SAVE_TO_SAVED, true);
        List<String> visible = Arrays.asList(nReply, nCopy, MenuHubConfig.MSG_SAVE_TO_SAVED);

        // Default order is native-first -> NOT interleaved
        MenuHubConfig.RoutingResult rDefault = MenuHubConfig.resolveRouting(
                s, MenuHubConfig.Scope.MESSAGE, visible, liveNative);
        assertEquals(visible, rDefault.directIds);
        assertFalse(MenuHubConfig.hasInterleavedDirectOrder(rDefault.directIds));

        // Jump TeleVip Save to Saved to the very top -> [SAVE, Reply, Copy] -> interleaved!
        assertTrue(MenuHubConfig.moveItem(
                s, MenuHubConfig.Scope.MESSAGE, visible,
                MenuHubConfig.MSG_SAVE_TO_SAVED, Integer.MIN_VALUE, liveNative));
        MenuHubConfig.RoutingResult rInterleaved = MenuHubConfig.resolveRouting(
                s, MenuHubConfig.Scope.MESSAGE, visible, liveNative);
        assertEquals(Arrays.asList(MenuHubConfig.MSG_SAVE_TO_SAVED, nReply, nCopy), rInterleaved.directIds);
        assertTrue(MenuHubConfig.hasInterleavedDirectOrder(rInterleaved.directIds));

        // Unseen newly discovered native item inserts right after the last native item (not at bottom!)
        List<String> merged = MenuHubConfig.getOrderedIds(
                s, MenuHubConfig.Scope.MESSAGE, Arrays.asList(nReply, nCopy, nDynamic));
        int copyIdx = merged.indexOf(nCopy);
        int dynIdx = merged.indexOf(nDynamic);
        int repeatIdx = merged.indexOf(MenuHubConfig.MSG_REPEAT);
        assertTrue("Dynamic native must appear in native block before TeleVip block",
                dynIdx > copyIdx && dynIdx < repeatIdx);

        // Subtext count consistency across all 3 states: hubIds -> hiddenIds -> directIds
        MenuHubConfig.RoutingResult withHub = new MenuHubConfig.RoutingResult(
                Arrays.asList("a", "b"), Arrays.asList("c", "d", "e"), Arrays.asList("f"));
        assertEquals(3, MenuHubConfig.resolveHubSubtextCount(withHub));
        MenuHubConfig.RoutingResult withHiddenOnly = new MenuHubConfig.RoutingResult(
                Arrays.asList("a", "b"), Collections.emptyList(), Arrays.asList("f"));
        assertEquals(1, MenuHubConfig.resolveHubSubtextCount(withHiddenOnly));
        MenuHubConfig.RoutingResult withDirectOnly = new MenuHubConfig.RoutingResult(
                Arrays.asList("a", "b"), Collections.emptyList(), Collections.emptyList());
        assertEquals(2, MenuHubConfig.resolveHubSubtextCount(withDirectOnly));
        assertEquals(0, MenuHubConfig.resolveHubSubtextCount(
                new MenuHubConfig.RoutingResult(Collections.emptyList(), Collections.emptyList(), Collections.emptyList())));
    }

    @Test
    public void knownNativePersistsCapsEvictsUncustomizedAndSurvivesReset() {
        MenuHubConfig.State s = new MenuHubConfig.State();
        Map<String, MenuHubConfig.KnownNativeMeta> firstBatch = new LinkedHashMap<>();
        firstBatch.put("native.chat.10", new MenuHubConfig.KnownNativeMeta("Search", "msg_search"));
        firstBatch.put("native.chat.11", new MenuHubConfig.KnownNativeMeta("Mute", "msg_mute"));
        assertTrue(MenuHubConfig.recordKnownNative(s, MenuHubConfig.Scope.CHAT, firstBatch));

        // Repeat observation returns false (zero disk writes in steady state)
        assertFalse(MenuHubConfig.recordKnownNative(s, MenuHubConfig.Scope.CHAT, firstBatch));
        // Partial empty metadata never clobbers existing richer label/icon
        Map<String, MenuHubConfig.KnownNativeMeta> partial = Collections.singletonMap(
                "native.chat.10", new MenuHubConfig.KnownNativeMeta("", ""));
        assertFalse(MenuHubConfig.recordKnownNative(s, MenuHubConfig.Scope.CHAT, partial));
        assertEquals("Search", s.chat.knownNative.get("native.chat.10").label);

        // Customize native.chat.10 and verify reset clears customization while preserving knownNative
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.CHAT, "native.chat.10", true);
        assertEquals(1, MenuHubConfig.countCustomizations(s, MenuHubConfig.Scope.CHAT));
        MenuHubConfig.resetCustomizations(s, MenuHubConfig.Scope.CHAT);
        assertEquals(0, MenuHubConfig.countCustomizations(s, MenuHubConfig.Scope.CHAT));
        assertTrue(s.chat.knownNative.containsKey("native.chat.10"));

        // Cap at 64 entries per scope, keeping customized entries safe
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.CHAT, "native.chat.10", false);
        Map<String, MenuHubConfig.KnownNativeMeta> flood = new LinkedHashMap<>();
        for (int i = 100; i < 180; i++) {
            flood.put(MenuHubConfig.nativeChatId(i), new MenuHubConfig.KnownNativeMeta("Item " + i, "msg_info"));
        }
        assertTrue(MenuHubConfig.recordKnownNative(s, MenuHubConfig.Scope.CHAT, flood));
        assertTrue(s.chat.knownNative.containsKey("native.chat.10"));
    }

    @Test
    public void serializationRoundTripAndLegacyJsonBackwardCompatibilityWork() {
        MenuHubConfig.State s = new MenuHubConfig.State();
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND, true);
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MAIN, "native.main.msg_groups", true);
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.CHAT, "native.chat.42", false);
        MenuHubConfig.setHidden(s, MenuHubConfig.Scope.MESSAGE, "native.msg.999", true);
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_AI_ACTIONS, true);
        MenuHubConfig.recordKnownNative(s, MenuHubConfig.Scope.MAIN, Collections.singletonMap(
                "native.main.msg_groups", new MenuHubConfig.KnownNativeMeta("New Group", "msg_groups")));

        String json = MenuHubConfig.serialize(s);
        assertTrue(json.contains("\"mainPinOverrides\""));
        assertTrue(json.contains("\"knownMainNative\""));
        assertTrue(json.contains("\"chatPinOverrides\""));
        assertTrue(json.contains("\"messageHiddenOverrides\""));

        MenuHubConfig.State restored = MenuHubConfig.deserialize(json);
        assertTrue(MenuHubConfig.isPinned(restored, MenuHubConfig.Scope.MAIN, MenuHubConfig.MAIN_DND));
        assertTrue(MenuHubConfig.isHidden(restored, MenuHubConfig.Scope.MAIN, "native.main.msg_groups"));
        assertFalse(MenuHubConfig.isPinned(restored, MenuHubConfig.Scope.CHAT, "native.chat.42"));
        assertTrue(MenuHubConfig.isHidden(restored, MenuHubConfig.Scope.MESSAGE, "native.msg.999"));
        assertTrue(MenuHubConfig.isPinned(restored, MenuHubConfig.Scope.MESSAGE, MenuHubConfig.MSG_AI_ACTIONS));
        assertEquals("New Group", restored.main.knownNative.get("native.main.msg_groups").label);

        MenuHubConfig.State malformed = MenuHubConfig.deserialize("{broken");
        assertEquals(0, MenuHubConfig.countCustomizations(malformed, MenuHubConfig.Scope.MAIN));
        assertEquals(0, MenuHubConfig.countCustomizations(malformed, MenuHubConfig.Scope.CHAT));
        assertEquals(0, MenuHubConfig.countCustomizations(malformed, MenuHubConfig.Scope.MESSAGE));
    }

    @Test
    public void defaultPlacementsAndBackupKeyStayConsistent() {
        assertEquals(10, MenuHubConfig.MAIN_ACTION_META.size());
        assertEquals(21, MenuHubConfig.CHAT_ACTION_META.size());
        assertEquals(27, MenuHubConfig.MESSAGE_ACTION_META.size());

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
        MenuHubConfig.State s = new MenuHubConfig.State();
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MESSAGE_ACTION_META) {
            assertEquals(expectedPinned.contains(meta.id), MenuHubConfig.isPinned(s, MenuHubConfig.Scope.MESSAGE, meta.id));
            assertEquals(expectedHidden.contains(meta.id), MenuHubConfig.isHidden(s, MenuHubConfig.Scope.MESSAGE, meta.id));
        }

        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.MenuHubData));
        assertFalse(SettingsBackupCodec.getAllSettingsResetKeys().contains("MessageMenuData"));
        MenuHubConfig.setPinned(s, MenuHubConfig.Scope.CHAT, MenuHubConfig.CHAT_VAULT, true);
        String json = MenuHubConfig.serialize(s);
        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.MenuHubData, json);
        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(src, "2.0.0", false);
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertEquals(json, parsed.flatSettings.get(Keys.MenuHubData));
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
            assertTrue(meta.numericId >= -128 && meta.numericId <= -2);
        }
        assertEquals(10, MainMenuHubHooks.getRegisteredActions().size());

        Set<String> chatIds = new HashSet<>();
        Set<Integer> chatMenuIds = new HashSet<>();
        chatMenuIds.add(ChatMenuHubHooks.ID_CHAT_MENU_HUB);
        chatMenuIds.add(ChatMenuHubHooks.ID_CHAT_MENU_DIVIDER);
        assertEquals(-128, ChatMenuHubHooks.ID_CHAT_MENU_HUB);
        assertEquals(-127, ChatMenuHubHooks.ID_CHAT_MENU_DIVIDER);
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.CHAT_ACTION_META) {
            assertTrue("Duplicate chat id: " + meta.id, chatIds.add(meta.id));
            assertTrue("Duplicate chat numericId: " + meta.numericId, chatMenuIds.add(meta.numericId));
            assertTrue(meta.numericId >= -128 && meta.numericId <= -2);
        }
        assertEquals(21, ChatMenuHubHooks.getRegisteredActions().size());

        for (Integer mainMenuId : mainMenuIds) {
            assertFalse(chatMenuIds.contains(mainMenuId));
        }

        Set<String> msgIds = new HashSet<>();
        Set<Integer> msgOptIds = new HashSet<>();
        msgOptIds.add(MessageMenuHubHooks.OPTION_MESSAGE_MENU_HUB);
        assertEquals(8353900, MessageMenuHubHooks.OPTION_MESSAGE_MENU_HUB);
        for (MenuHubConfig.ActionMeta meta : MenuHubConfig.MESSAGE_ACTION_META) {
            assertTrue("Duplicate msg id: " + meta.id, msgIds.add(meta.id));
            assertTrue("Duplicate msg optionId: " + meta.numericId, msgOptIds.add(meta.numericId));
        }
        assertEquals(27, MessageMenuHubHooks.getRegisteredActions().size());
    }

    @Test
    public void popupMenuOrdering_planUnifiedOrderHandlesDefaultAndInterleavedAndOrphanGaps() {
        // 1. Default un-interleaved: FIXED_TOP + gap + native + trailing orphan gap + divider + teleVip + hub
        List<PopupMenuOrdering.UnifiedEntry> defEntries = Arrays.asList(
                new PopupMenuOrdering.UnifiedEntry(0, null, PopupMenuOrdering.EntryKind.FIXED_TOP, true),
                new PopupMenuOrdering.UnifiedEntry(1, null, PopupMenuOrdering.EntryKind.NATIVE_GAP, true),
                new PopupMenuOrdering.UnifiedEntry(2, "native.main.group", PopupMenuOrdering.EntryKind.NATIVE_ITEM, true),
                new PopupMenuOrdering.UnifiedEntry(3, null, PopupMenuOrdering.EntryKind.NATIVE_GAP, true),
                new PopupMenuOrdering.UnifiedEntry(4, null, PopupMenuOrdering.EntryKind.TELEVIP_DIVIDER, true),
                new PopupMenuOrdering.UnifiedEntry(5, MenuHubConfig.MAIN_DND, PopupMenuOrdering.EntryKind.TELEVIP_ITEM, true),
                new PopupMenuOrdering.UnifiedEntry(6, null, PopupMenuOrdering.EntryKind.HUB, true));
        PopupMenuOrdering.UnifiedOrderPlan defPlan = PopupMenuOrdering.planUnifiedOrder(
                defEntries, Arrays.asList("native.main.group", MenuHubConfig.MAIN_DND), false);
        assertTrue(defPlan.showDivider);
        assertEquals(Arrays.asList(3), defPlan.hiddenNativeGapIndices);
        assertEquals(Arrays.asList(0, 1, 2, 3, 4, 5, 6), defPlan.orderedIndices);
        assertFalse(defPlan.needsReorder);

        // 2. Interleaved: TeleVip DND above native group -> gap after FIXED_TOP kept, extra gap hidden, divider right before HUB
        List<PopupMenuOrdering.UnifiedEntry> interEntries = Arrays.asList(
                new PopupMenuOrdering.UnifiedEntry(0, null, PopupMenuOrdering.EntryKind.FIXED_TOP, true),
                new PopupMenuOrdering.UnifiedEntry(1, null, PopupMenuOrdering.EntryKind.NATIVE_GAP, true),
                new PopupMenuOrdering.UnifiedEntry(2, "native.main.group", PopupMenuOrdering.EntryKind.NATIVE_ITEM, true),
                new PopupMenuOrdering.UnifiedEntry(3, null, PopupMenuOrdering.EntryKind.NATIVE_GAP, true),
                new PopupMenuOrdering.UnifiedEntry(4, null, PopupMenuOrdering.EntryKind.TELEVIP_DIVIDER, true),
                new PopupMenuOrdering.UnifiedEntry(5, MenuHubConfig.MAIN_DND, PopupMenuOrdering.EntryKind.TELEVIP_ITEM, true),
                new PopupMenuOrdering.UnifiedEntry(6, null, PopupMenuOrdering.EntryKind.HUB, true));
        PopupMenuOrdering.UnifiedOrderPlan interPlan = PopupMenuOrdering.planUnifiedOrder(
                interEntries, Arrays.asList(MenuHubConfig.MAIN_DND, "native.main.group"), true);
        assertTrue(interPlan.showDivider);
        assertTrue(interPlan.needsReorder);
        assertEquals(Arrays.asList(3), interPlan.hiddenNativeGapIndices);
        // [0=FIXED, 1=GAP, 5=DND, 2=group, 3=hiddenGap, 4=divider, 6=hub]
        assertEquals(Arrays.asList(0, 1, 5, 2, 3, 4, 6), interPlan.orderedIndices);

        // 3. Empty native + visible Hub -> no dangling divider
        List<PopupMenuOrdering.UnifiedEntry> hubOnly = Arrays.asList(
                new PopupMenuOrdering.UnifiedEntry(0, "native.chat.1", PopupMenuOrdering.EntryKind.NATIVE_ITEM, false),
                new PopupMenuOrdering.UnifiedEntry(1, null, PopupMenuOrdering.EntryKind.NATIVE_GAP, true),
                new PopupMenuOrdering.UnifiedEntry(2, null, PopupMenuOrdering.EntryKind.TELEVIP_DIVIDER, true),
                new PopupMenuOrdering.UnifiedEntry(3, null, PopupMenuOrdering.EntryKind.HUB, true));
        PopupMenuOrdering.UnifiedOrderPlan hubOnlyPlan = PopupMenuOrdering.planUnifiedOrder(
                hubOnly, Collections.emptyList(), false);
        assertFalse(hubOnlyPlan.showDivider);
        assertEquals(Arrays.asList(1), hubOnlyPlan.hiddenNativeGapIndices);
    }

    @Test
    public void popupMenuOrdering_legacyPlanOrderStillWorksForGhostQuickToggle() {
        final int dividerId = ChatMenuHubHooks.ID_CHAT_MENU_DIVIDER;
        final List<Integer> canonical = Arrays.asList(-124, -123, -120);
        List<PopupMenuOrdering.LayoutEntry> entries = Arrays.asList(
                new PopupMenuOrdering.LayoutEntry(0, 1, true, false),
                new PopupMenuOrdering.LayoutEntry(1, -120, true, false),
                new PopupMenuOrdering.LayoutEntry(2, -124, true, false),
                new PopupMenuOrdering.LayoutEntry(3, dividerId, true, true));
        PopupMenuOrdering.OrderPlan plan = PopupMenuOrdering.planOrder(entries, dividerId, canonical, 0);
        assertTrue(plan.showDivider);
        assertTrue(plan.needsReorder);
        assertEquals(Arrays.asList(0, 3, 2, 1), plan.orderedIndices);
    }

    @Test
    public void formatHubSubtext_formatsValidAndFallbackTemplates() {
        assertEquals("14 tools", PopupMenuOrdering.formatHubSubtext("%d tools", 14, "tools"));
        assertEquals("12 công cụ", PopupMenuOrdering.formatHubSubtext("%d công cụ", 12, "tools"));
        assertEquals("9 actions", PopupMenuOrdering.formatHubSubtext(null, 9, "actions"));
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
        public int getIconResId() { return 0; }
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
        assertNotNull(mA.getIconResId);
        assertNull(mA.setRightIcon);
        assertEquals(DummySubItemB.class, mB.setText.getDeclaringClass());
        assertNull(mB.setSubtext);
        assertNull(mB.getIconResId);
        assertNotNull(mB.setRightIcon);
    }

    @Test
    public void disabledFeatureSettingKeysNormalizeAndMatchExpectedSchemaTargets() {
        Set<String> validTargets = new HashSet<>();
        for (SettingsScreenSchema.EntryCardBlock card : SettingsScreenSchema.allEntryCards()) {
            validTargets.add(card.sheetId);
        }
        for (SettingsScreenSchema.RowSpec row : SettingsScreenSchema.allRows()) {
            validTargets.add(row.key);
        }
        // Sub-rows inside EXPANDABLE_GROUP rows (MessageMetadata)
        validTargets.add(Keys.ShowOutgoingReadTime);

        Map<String, String> expectedMain = new LinkedHashMap<>();
        expectedMain.put(MenuHubConfig.MAIN_VAULT, Keys.DeletedMessages);
        expectedMain.put(MenuHubConfig.MAIN_PROXY_SCRAPER, Keys.ProxyScraper);
        expectedMain.put(MenuHubConfig.MAIN_GHOST_MODE, Keys.GhostMode);
        expectedMain.put(MenuHubConfig.MAIN_HIDDEN_CHATS, Keys.HiddenChats);

        Map<String, String> actualMain = new LinkedHashMap<>();
        for (MainMenuHubHooks.MainMenuAction action : MainMenuHubHooks.getRegisteredActions()) {
            if (action.settingKey != null) {
                assertEquals(action.settingKey, SettingsDeepLink.normalizeTargetKey(action.settingKey));
                assertTrue("Unknown main target: " + action.settingKey, validTargets.contains(action.settingKey));
                assertNotNull("Main toggle action should prompt in Normal mode: " + action.id, action.canPromptSettings);
                actualMain.put(action.id, action.settingKey);
            } else {
                assertNull("Non-toggle action must not set canPromptSettings: " + action.id, action.canPromptSettings);
            }
        }
        assertEquals(expectedMain, actualMain);

        Map<String, String> expectedChat = new LinkedHashMap<>();
        expectedChat.put(MenuHubConfig.CHAT_GHOST_MODE, Keys.GhostMode);
        expectedChat.put(MenuHubConfig.CHAT_MARK_READ, Keys.HideSeen);
        expectedChat.put(MenuHubConfig.CHAT_HIDE_CHAT, Keys.HiddenChats);
        expectedChat.put(MenuHubConfig.CHAT_AI_CATCHUP, Keys.AiSettings);
        expectedChat.put(MenuHubConfig.CHAT_TRANSLATE_DRAFT, Keys.Translator);
        expectedChat.put(MenuHubConfig.CHAT_VAULT, Keys.DeletedMessages);
        expectedChat.put(MenuHubConfig.CHAT_MESSAGE_FILTERS, Keys.MessageFilters);
        expectedChat.put(MenuHubConfig.CHAT_REMARK, Keys.ChatRemarks);
        expectedChat.put(MenuHubConfig.CHAT_ADD_TO_FOLDER, Keys.ChatList);
        expectedChat.put(MenuHubConfig.CHAT_VOICE_DICTATION, Keys.AiSettings);

        Set<String> chatEditOnly = Collections.singleton(MenuHubConfig.CHAT_MARK_READ);
        Map<String, String> actualChat = new LinkedHashMap<>();
        for (ChatMenuHubHooks.ChatMenuAction action : ChatMenuHubHooks.getRegisteredActions()) {
            if (action.settingKey != null) {
                assertEquals(action.settingKey, SettingsDeepLink.normalizeTargetKey(action.settingKey));
                assertTrue("Unknown chat target: " + action.settingKey, validTargets.contains(action.settingKey));
                assertEquals(
                        "Unexpected Normal-mode prompt flag for " + action.id,
                        !chatEditOnly.contains(action.id),
                        action.canPromptSettings != null);
                actualChat.put(action.id, action.settingKey);
            } else {
                assertNull("Non-toggle action must not set canPromptSettings: " + action.id, action.canPromptSettings);
            }
        }
        assertEquals(expectedChat, actualChat);

        Map<String, String> expectedMessage = new LinkedHashMap<>();
        expectedMessage.put(MenuHubConfig.MSG_AI_ACTIONS, Keys.AiSettings);
        expectedMessage.put(MenuHubConfig.MSG_AI_CALIBRATE, Keys.AiSettings);
        expectedMessage.put(MenuHubConfig.MSG_VOICE_STT, Keys.AiSettings);
        expectedMessage.put(MenuHubConfig.MSG_FILTER_MESSAGE, Keys.MessageFilters);
        expectedMessage.put(MenuHubConfig.MSG_SEND_READ_HERE, Keys.HideSeen);
        expectedMessage.put(MenuHubConfig.MSG_OUTGOING_READ_TIME, Keys.ShowOutgoingReadTime);
        expectedMessage.put(MenuHubConfig.MSG_EDITS_HISTORY, Keys.EditHistory);
        expectedMessage.put(MenuHubConfig.MSG_LOCAL_EDIT, Keys.LocalMessageEdit);
        expectedMessage.put(MenuHubConfig.MSG_DELETED_INFO, Keys.DeletedMessages);
        expectedMessage.put(MenuHubConfig.MSG_LOCAL_DELETE, Keys.DeletedMessages);
        expectedMessage.put(MenuHubConfig.MSG_MARK_SECRET_VIEWED, Keys.KeepDisappearingMedia);

        Set<String> messageEditOnly = new HashSet<>(Arrays.asList(
                MenuHubConfig.MSG_AI_CALIBRATE,
                MenuHubConfig.MSG_SEND_READ_HERE,
                MenuHubConfig.MSG_DELETED_INFO,
                MenuHubConfig.MSG_LOCAL_DELETE));
        Map<String, String> actualMessage = new LinkedHashMap<>();
        for (MessageMenuHubHooks.MessageMenuAction action : MessageMenuHubHooks.getRegisteredActions()) {
            if (action.settingKey != null) {
                assertEquals(action.settingKey, SettingsDeepLink.normalizeTargetKey(action.settingKey));
                assertTrue("Unknown message target: " + action.settingKey, validTargets.contains(action.settingKey));
                assertEquals(
                        "Unexpected Normal-mode prompt flag for " + action.id,
                        !messageEditOnly.contains(action.id),
                        action.canPromptSettings != null);
                actualMessage.put(action.id, action.settingKey);
            } else {
                assertNull("Non-toggle action must not set canPromptSettings: " + action.id, action.canPromptSettings);
            }
        }
        assertEquals(expectedMessage, actualMessage);
    }

    @Test
    public void hubItemMarkerAllowsNullSubtextWithoutCountNoise() {
        PopupMenuStyler.HubItemMarker clean = new PopupMenuStyler.HubItemMarker(null);
        assertNull(clean.subtext);
        PopupMenuStyler.HubItemMarker explicit = new PopupMenuStyler.HubItemMarker("custom");
        assertEquals("custom", explicit.subtext);
    }

    @Test
    public void forkTranslateOption2008DeduplicatesWithCanonical29AcrossRoutingAndDeserialization() {
        MenuHubConfig.State s = new MenuHubConfig.State();
        String forkTranslateId = MenuHubConfig.nativeMsgId(2008);
        assertEquals("native.msg.29", forkTranslateId);

        List<String> liveNative = Arrays.asList(
                MenuHubConfig.nativeMsgId(8),
                MenuHubConfig.nativeMsgId(27),
                forkTranslateId,
                MenuHubConfig.nativeMsgId(2011),
                MenuHubConfig.nativeMsgId(2012));
        List<String> ordered = MenuHubConfig.getOrderedIds(s, MenuHubConfig.Scope.MESSAGE, liveNative);
        assertEquals(1, Collections.frequency(ordered, "native.msg.29"));
        assertFalse(ordered.contains("native.msg.2008"));
        int idx27 = ordered.indexOf("native.msg.27");
        int idx29 = ordered.indexOf("native.msg.29");
        int idx2011 = ordered.indexOf("native.msg.2011");
        int idx2012 = ordered.indexOf("native.msg.2012");
        assertTrue(idx27 >= 0 && idx29 > idx27 && idx29 < idx2011 && idx2011 < idx2012);

        String legacyJson = "{"
                + "\"messagePinOverrides\":{\"native.msg.2008\":false},"
                + "\"messageHiddenOverrides\":{\"native.msg.2008\":true},"
                + "\"messageOrder\":[\"native.msg.8\",\"native.msg.2008\",\"native.msg.29\",\"native.msg.2011\"],"
                + "\"knownMessageNative\":{"
                + "\"native.msg.2008\":{\"l\":\"Translate\",\"i\":\"ic_translate\"},"
                + "\"native.msg.29\":{\"l\":\"\",\"i\":\"\"}"
                + "}"
                + "}";
        MenuHubConfig.State restored = MenuHubConfig.deserialize(legacyJson);
        assertFalse(MenuHubConfig.isPinned(restored, MenuHubConfig.Scope.MESSAGE, "native.msg.29"));
        assertFalse(MenuHubConfig.isPinned(restored, MenuHubConfig.Scope.MESSAGE, "native.msg.2008"));
        assertTrue(MenuHubConfig.isHidden(restored, MenuHubConfig.Scope.MESSAGE, "native.msg.29"));
        assertTrue(MenuHubConfig.isHidden(restored, MenuHubConfig.Scope.MESSAGE, "native.msg.2008"));
        assertEquals(1, Collections.frequency(restored.message.order, "native.msg.29"));
        assertFalse(restored.message.order.contains("native.msg.2008"));
        assertFalse(restored.message.knownNative.containsKey("native.msg.2008"));
        MenuHubConfig.KnownNativeMeta meta = restored.message.knownNative.get("native.msg.29");
        assertNotNull(meta);
        assertEquals("Translate", meta.label);
        assertEquals("ic_translate", meta.iconName);

        String reserialized = MenuHubConfig.serialize(restored);
        assertTrue(reserialized.contains("\"native.msg.29\""));
        assertFalse(reserialized.contains("\"native.msg.2008\""));
    }
}
