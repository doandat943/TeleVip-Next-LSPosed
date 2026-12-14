package com.magiii.televipnext.features.ui.chatlist;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HideBottomBarTabsTest {

    @Test
    public void resolveTabLayout_usesStandardIndicesWhenNoSettingsSlideOrFeedFirst() {
        HideBottomBarTabs.TabLayout layout = HideBottomBarTabs.resolveTabLayout(5, false, false, 4, 2, 3);

        assertEquals(-1, layout.idxSettingsSlide);
        assertEquals(0, layout.idxChats);
        assertEquals(1, layout.idxContacts);
        assertEquals(2, layout.idxSettings);
        assertEquals(3, layout.idxCalls);
        assertEquals(4, layout.idxProfile);
        assertEquals(5, layout.idxFeed);
        assertEquals(0, layout.posChats);
        assertEquals(1, layout.posContacts);
        assertEquals(2, layout.posCallsOrSettings);
        assertEquals(3, layout.posProfile);
        assertEquals(4, layout.tabsCount);
        assertFalse(layout.feedFirstLayout);
        assertFalse(layout.nagramSettingsSlide);
    }

    @Test
    public void resolveTabLayout_usesFeedFirstLayoutWhenFeedFlagPresent() {
        HideBottomBarTabs.TabLayout layout = HideBottomBarTabs.resolveTabLayout(6, true, false, 4, 2, 3);

        assertEquals(-1, layout.idxSettingsSlide);
        assertEquals(0, layout.idxChats);
        assertEquals(1, layout.idxFeed);
        assertEquals(2, layout.idxContacts);
        assertEquals(3, layout.idxSettings);
        assertEquals(4, layout.idxCalls);
        assertEquals(5, layout.idxProfile);
        assertEquals(0, layout.posChats);
        assertEquals(1, layout.posContacts);
        assertEquals(2, layout.posCallsOrSettings);
        assertEquals(3, layout.posProfile);
        assertEquals(4, layout.tabsCount);
        assertTrue(layout.feedFirstLayout);
        assertFalse(layout.nagramSettingsSlide);
    }

    @Test
    public void resolveTabLayout_keepsStandardIndicesForNagramWithoutSidebarSettings() {
        HideBottomBarTabs.TabLayout layout = HideBottomBarTabs.resolveTabLayout(5, false, true, 4, 2, 3);

        assertEquals(-1, layout.idxSettingsSlide);
        assertEquals(0, layout.idxChats);
        assertEquals(1, layout.idxContacts);
        assertEquals(2, layout.idxSettings);
        assertEquals(3, layout.idxCalls);
        assertEquals(4, layout.idxProfile);
        assertEquals(5, layout.idxFeed);
        assertEquals(0, layout.posChats);
        assertEquals(1, layout.posContacts);
        assertEquals(2, layout.posCallsOrSettings);
        assertEquals(3, layout.posProfile);
        assertEquals(4, layout.tabsCount);
        assertFalse(layout.feedFirstLayout);
        assertFalse(layout.nagramSettingsSlide);
    }

    @Test
    public void resolveTabLayout_shiftsIndicesForNagramSidebarSettingsLayout() {
        HideBottomBarTabs.TabLayout layout = HideBottomBarTabs.resolveTabLayout(6, false, true, 4, 2, 3);

        assertEquals(0, layout.idxSettingsSlide);
        assertEquals(1, layout.idxChats);
        assertEquals(2, layout.idxContacts);
        assertEquals(3, layout.idxSettings);
        assertEquals(4, layout.idxCalls);
        assertEquals(5, layout.idxProfile);
        assertEquals(-1, layout.idxFeed);
        assertEquals(1, layout.posChats);
        assertEquals(2, layout.posContacts);
        assertEquals(3, layout.posCallsOrSettings);
        assertEquals(4, layout.posProfile);
        assertEquals(5, layout.tabsCount);
        assertFalse(layout.feedFirstLayout);
        assertTrue(layout.nagramSettingsSlide);
    }

    @Test
    public void resolveDynamicPositions_placesNewsOnLeftAndChatsAtOneOnTelegram1341() {
        HideBottomBarTabs.TabLayout base = HideBottomBarTabs.resolveTabLayout(6, true, false, 4, 2, 3);
        HideBottomBarTabs.TabLayout updated = HideBottomBarTabs.resolveDynamicPositions(base, 1, 0, 2, 3);

        assertEquals(1, updated.posChats);
        assertEquals(0, updated.posContacts);
        assertEquals(2, updated.posCallsOrSettings);
        assertEquals(3, updated.posProfile);
        assertEquals(4, updated.tabsCount);
    }

    @Test
    public void resolveDynamicPositions_keepsChatsAtZeroWhenNewsDisabled() {
        HideBottomBarTabs.TabLayout base = HideBottomBarTabs.resolveTabLayout(6, true, false, 4, 2, 3);
        HideBottomBarTabs.TabLayout updated = HideBottomBarTabs.resolveDynamicPositions(base, 0, 1, 2, 3);

        assertEquals(0, updated.posChats);
        assertEquals(1, updated.posContacts);
        assertEquals(2, updated.posCallsOrSettings);
        assertEquals(3, updated.posProfile);
    }

    @Test
    public void resolveDynamicPositions_rejectsConflictingOrOutOfBoundsPositions() {
        HideBottomBarTabs.TabLayout base = HideBottomBarTabs.resolveTabLayout(6, true, false, 4, 2, 3);

        HideBottomBarTabs.TabLayout conflict = HideBottomBarTabs.resolveDynamicPositions(base, 1, 1, 2, 3);
        assertEquals(base.posChats, conflict.posChats);
        assertEquals(base.posContacts, conflict.posContacts);

        HideBottomBarTabs.TabLayout conflictSettings = HideBottomBarTabs.resolveDynamicPositions(base, 2, 0, 2, 3);
        assertEquals(base.posChats, conflictSettings.posChats);
        assertEquals(base.posCallsOrSettings, conflictSettings.posCallsOrSettings);

        HideBottomBarTabs.TabLayout conflictProfile = HideBottomBarTabs.resolveDynamicPositions(base, 3, 0, 2, 3);
        assertEquals(base.posChats, conflictProfile.posChats);
        assertEquals(base.posProfile, conflictProfile.posProfile);

        HideBottomBarTabs.TabLayout oob = HideBottomBarTabs.resolveDynamicPositions(base, -1, 0, 2, 4);
        assertEquals(base.posChats, oob.posChats);
        assertEquals(base.posProfile, oob.posProfile);
    }

    @Test
    public void fallbackSettingsLabel_usesLocalizedLabelOrDefaultsToSettings() {
        assertEquals("Налаштування", HideBottomBarTabs.fallbackSettingsLabel("Налаштування"));
        assertEquals("Cài đặt", HideBottomBarTabs.fallbackSettingsLabel("  Cài đặt  "));
        assertEquals("Settings", HideBottomBarTabs.fallbackSettingsLabel(null));
        assertEquals("Settings", HideBottomBarTabs.fallbackSettingsLabel(""));
        assertEquals("Settings", HideBottomBarTabs.fallbackSettingsLabel("   "));
    }

    @Test
    public void isSettingsMenuLabel_matchesLocalizedSettingsLabelCaseInsensitively() {
        assertTrue(HideBottomBarTabs.isSettingsMenuLabel("Налаштування", "Налаштування"));
        assertTrue(HideBottomBarTabs.isSettingsMenuLabel("Налаштування", "  налаштування "));
        assertFalse(HideBottomBarTabs.isSettingsMenuLabel("Налаштування", "Settings"));
        assertFalse(HideBottomBarTabs.isSettingsMenuLabel("Налаштування", "Контактики"));
        assertTrue(HideBottomBarTabs.isSettingsMenuLabel(null, "Settings"));
        assertFalse(HideBottomBarTabs.isSettingsMenuLabel("Settings", null));
        assertFalse(HideBottomBarTabs.isSettingsMenuLabel("Settings", "   "));
    }

    // -------------------------------------------------------------------------
    // Direct (unobfuscated) Telegram 13.4.5/13.4.6 symbol resolution tests
    // -------------------------------------------------------------------------

    @SuppressWarnings("unused")
    private static final class FakeMainTabs1346 {
        private boolean newsTabShown;
        private boolean callsTabShown;
        private void checkUi_optionalTabsVisible(boolean animated) {}
    }

    @SuppressWarnings("unused")
    private static final class FakeLegacyMainTabs {
        private void checkUi_callTabVisible(boolean visible, boolean animated) {}
    }

    @SuppressWarnings("unused")
    private static final class FakeDialogs1346 {
        private void showItemOptions() {}
    }

    @SuppressWarnings("unused")
    private static final class FakeItemOptions1346 {
        public FakeItemOptions1346 add(int iconResId, CharSequence text, Runnable onClick) { return this; }
    }

    @SuppressWarnings("unused")
    private static final class FakeMessagesController1346 {
        public boolean newsFeedAllowed() { return false; }
        public boolean callsTabShown() { return false; }
    }

    @SuppressWarnings("unused")
    private static final class FakeR8MessagesController {
        public boolean F3() { return true; }
        public boolean w() { return false; }
    }

    @Test
    public void directUnobfuscated1346_resolvesRenamedMainTabsAndOverflowSymbols() {
        String feedField = HideBottomBarTabs.resolveExistingFieldName(
                FakeMainTabs1346.class, "showFeedTab", "newsTabShown", "showFeedTab");
        String callsField = HideBottomBarTabs.resolveExistingFieldName(
                FakeMainTabs1346.class, "showCallsTab", "callsTabShown", "showCallsTab");
        assertEquals("newsTabShown", feedField);
        assertEquals("callsTabShown", callsField);

        // Legacy MainTabsActivity without newsTabShown/showFeedTab must still resolve null
        assertNull(HideBottomBarTabs.resolveExistingFieldName(
                FakeLegacyMainTabs.class, "showFeedTab", "newsTabShown", "showFeedTab"));

        Method optTabsM = HideBottomBarTabs.resolveCheckTabVisibleMethod(
                FakeMainTabs1346.class, "checkUi_callTabVisible");
        assertNotNull(optTabsM);
        assertEquals("checkUi_optionalTabsVisible", optTabsM.getName());
        assertEquals(1, optTabsM.getParameterCount());

        Method legacyTabsM = HideBottomBarTabs.resolveCheckTabVisibleMethod(
                FakeLegacyMainTabs.class, "checkUi_callTabVisible");
        assertNotNull(legacyTabsM);
        assertEquals("checkUi_callTabVisible", legacyTabsM.getName());
        assertEquals(2, legacyTabsM.getParameterCount());

        assertEquals("showItemOptions", HideBottomBarTabs.resolveExistingNoArgMethodName(
                FakeDialogs1346.class, "showOverflowMenu", "showItemOptions", "showOverflowMenu"));

        Method addIconM = HideBottomBarTabs.findAddIconItemMethodInClass(
                FakeItemOptions1346.class, "addIconItem");
        assertNotNull(addIconM);
        assertEquals("add", addIconM.getName());
        assertEquals(3, addIconM.getParameterCount());
    }

    @Test
    public void enableNewsFeed_resolvesNewsFeedAllowedOnDirect1346AndR8Mappings() {
        Method directNews = EnableNewsFeed.findGateMethodInClass(
                FakeMessagesController1346.class, "isNewsFeedAvailable", "isNewsFeedAvailable");
        assertNotNull(directNews);
        assertEquals("newsFeedAllowed", directNews.getName());

        Method directCalls = EnableNewsFeed.findGateMethodInClass(
                FakeMessagesController1346.class, "callsTabShown", "callsTabShown");
        assertNotNull(directCalls);
        assertEquals("callsTabShown", directCalls.getName());

        Method r8News = EnableNewsFeed.findGateMethodInClass(
                FakeR8MessagesController.class, "F3", "isNewsFeedAvailable");
        assertNotNull(r8News);
        assertEquals("F3", r8News.getName());
    }

    @Test
    public void compactBottomBarGateAndSafeEdgeSwipeBandWorkCorrectly() {
        // Compact bottom bar MUST trigger bar updates even when 0 tabs are hidden,
        // while swipeSideMenu alone must NOT mutate the bottom bar.
        assertFalse(new BottomBarTabsConfig.Config(0, 0, false, false, false, false).affectsBottomBar());
        assertFalse(new BottomBarTabsConfig.Config(0, 0, false, false, false, true).affectsBottomBar());
        assertTrue(new BottomBarTabsConfig.Config(0, 0, false, false, true, false).affectsBottomBar());

        // Edge swipe side menu MUST stay clear of Android's <= 28dp system back edge
        float density = 3.0f;
        assertFalse(ChatListUxHooks.isSafeSideMenuSwipeStart(10f * density, 1080, density, false));
        assertFalse(ChatListUxHooks.isSafeSideMenuSwipeStart(28f * density, 1080, density, false));
        assertTrue(ChatListUxHooks.isSafeSideMenuSwipeStart(40f * density, 1080, density, false));
        assertFalse(ChatListUxHooks.isSafeSideMenuSwipeStart(100f * density, 1080, density, false));

        // RTL mirrors from right edge
        assertFalse(ChatListUxHooks.isSafeSideMenuSwipeStart(1080 - 20f * density, 1080, density, true));
        assertTrue(ChatListUxHooks.isSafeSideMenuSwipeStart(1080 - 45f * density, 1080, density, true));
    }

    @SuppressWarnings("unused")
    private static final class FakeMainTabsWithOptional {
        void checkOptionalTabs() {}
    }

    @Test
    public void computeHasFeedFirstSignal_ignoresSixTabUnobfuscatedClientWithoutCheckOptionalTabs() {
        FakeLegacyMainTabs sixTabNoOptional = new FakeLegacyMainTabs();
        assertFalse(HideBottomBarTabs.computeHasFeedFirstSignal(
                sixTabNoOptional, 6, false, null, false));
        assertFalse(HideBottomBarTabs.computeHasFeedFirstSignal(
                sixTabNoOptional, 6, false, "checkOptionalTabs", false));

        FakeMainTabsWithOptional sixTabWithOptional = new FakeMainTabsWithOptional();
        assertTrue(HideBottomBarTabs.computeHasFeedFirstSignal(
                sixTabWithOptional, 6, false, "checkOptionalTabs", false));
        assertFalse(HideBottomBarTabs.computeHasFeedFirstSignal(
                sixTabWithOptional, 6, false, "checkOptionalTabs", true));
        assertTrue(HideBottomBarTabs.computeHasFeedFirstSignal(
                sixTabNoOptional, 6, true, null, true));

        assertNull(HideBottomBarTabs.resolveExistingNoArgMethodName(
                FakeMainTabsWithOptional.class, "missingMappedMethod", "missingFallback"));
    }

    @SuppressWarnings("unused")
    private static class FakeMainTabsVariants {
        void a() {}
        void b(boolean animated) {}
        void c(boolean a, boolean b) {}
        void d() {}
        static void e() {}
        int f() { return 0; }
    }

    @Test
    public void resolveCheckTabAndContactsFeedMethodsSupportZeroOneAndTwoArgVariants() {
        Method zeroArgCallTab = HideBottomBarTabs.resolveCheckTabVisibleMethod(FakeMainTabsVariants.class, "a");
        assertNotNull(zeroArgCallTab);
        assertEquals("a", zeroArgCallTab.getName());
        assertEquals(0, zeroArgCallTab.getParameterCount());

        Method oneArgFeed = HideBottomBarTabs.resolveCheckContactsFeedMethod(FakeMainTabsVariants.class, "b");
        assertNotNull(oneArgFeed);
        assertEquals("b", oneArgFeed.getName());
        assertEquals(1, oneArgFeed.getParameterCount());

        Method twoArgFeed = HideBottomBarTabs.resolveCheckContactsFeedMethod(FakeMainTabsVariants.class, "c");
        assertNotNull(twoArgFeed);
        assertEquals("c", twoArgFeed.getName());
        assertEquals(2, twoArgFeed.getParameterCount());

        Method zeroArgFeed = HideBottomBarTabs.resolveCheckContactsFeedMethod(FakeMainTabsVariants.class, "d");
        assertNotNull(zeroArgFeed);
        assertEquals("d", zeroArgFeed.getName());
        assertEquals(0, zeroArgFeed.getParameterCount());

        assertNull(HideBottomBarTabs.resolveCheckTabVisibleMethod(FakeMainTabsVariants.class, "e"));
        assertNull(HideBottomBarTabs.resolveCheckContactsFeedMethod(FakeMainTabsVariants.class, "f"));
    }
}
