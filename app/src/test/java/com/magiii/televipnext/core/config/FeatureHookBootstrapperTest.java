package com.magiii.televipnext.core.config;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class FeatureHookBootstrapperTest {

    private ConfigPreferencesTest.InMemorySharedPreferences prefs;
    private ConfigItem prevPauseItem;

    @Before
    public void setUp() {
        prefs = new ConfigPreferencesTest.InMemorySharedPreferences();
        ConfigPreferences.setSharedPreferencesForTests(prefs);
        prevPauseItem = ConfigManager.pauseTeleVipHooks;
        ConfigManager.pauseTeleVipHooks = null;
        SpecialContactsStore.invalidateCache();
    }

    @After
    public void tearDown() {
        ConfigManager.pauseTeleVipHooks = prevPauseItem;
        SpecialContactsStore.invalidateCache();
        ConfigPreferences.setSharedPreferencesForTests(null);
    }

    @Test
    public void isTeleVipPausedPrefersConfigItemThenFallsBackToConfigPreferences() {
        assertFalse(FeatureHookBootstrapper.isTeleVipPaused());

        ConfigPreferences.putBoolean(Keys.PauseTeleVipHooks, true);
        assertTrue(FeatureHookBootstrapper.isTeleVipPaused());

        ConfigPreferences.putBoolean(Keys.PauseTeleVipHooks, false);
        assertFalse(FeatureHookBootstrapper.isTeleVipPaused());

        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, true, true, null);
        assertTrue(FeatureHookBootstrapper.isTeleVipPaused());

        // Safe Mode short-circuits cleanly without attempting Android/Telegram class loads.
        FeatureHookBootstrapper.readFeature();
        FeatureHookBootstrapper.syncToggleableFeatures();
    }

    @Test
    public void specialContactsStoreMergeImportedStateBatchesUsersSnapshotsAndEvents() {
        SpecialContactsStore.State initial = new SpecialContactsStore.State();
        initial.trackedUserIds.add(101L);
        initial.events.add(new SpecialContactsStore.ChangeEvent(1000L, 101L, "Alice", "Name: A -> Alice"));
        assertTrue(SpecialContactsStore.mergeImportedState(initial) >= 2);

        SpecialContactsStore.State duplicateAndNew = new SpecialContactsStore.State();
        duplicateAndNew.trackedUserIds.add(101L); // duplicate user
        duplicateAndNew.trackedUserIds.add(202L); // new user
        SpecialContactsStore.Snapshot bob = new SpecialContactsStore.Snapshot();
        bob.name = "Bob";
        bob.username = "bob_u";
        duplicateAndNew.lastSnapshots.put(202L, bob);
        // 1 duplicate event + 1 newer event
        duplicateAndNew.events.add(new SpecialContactsStore.ChangeEvent(1000L, 101L, "Alice", "Name: A -> Alice"));
        duplicateAndNew.events.add(new SpecialContactsStore.ChangeEvent(2000L, 202L, "Bob", "Username: @b -> @bob_u"));

        int added = SpecialContactsStore.mergeImportedState(duplicateAndNew);
        assertEquals(2, added);
        assertTrue(SpecialContactsStore.isTracked(101L));
        assertTrue(SpecialContactsStore.isTracked(202L));
        assertEquals(2, SpecialContactsStore.getRecentEvents().size());
        assertEquals(2000L, SpecialContactsStore.getRecentEvents().get(0).timestampMs);
    }

    @Test
    public void configItemUnifiesNativeTargetEvenWhenTextChildPrecedesSwitchChild() {
        NativeFeatureTarget target = NativeFeatureTarget.fragment("org.telegram.ui.SampleAct").build();
        ConfigItem textChildFirst = new ConfigItem(ConfigItem.TEXT, "textKey").setNativeTarget(target);
        ConfigItem switchChildSecond = new ConfigItem(ConfigItem.SWITCH, "switchKey").setNativeTarget(target);
        ConfigItem group = new ConfigItem(
                ConfigItem.EXPANDABLE_SWITCH,
                "groupKey",
                Arrays.asList(textChildFirst, switchChildSecond));

        assertNotNull(group.getUnifiedNativeEquivalentChildrenTarget());
        assertTrue(target.hasSameDestination(group.getUnifiedNativeEquivalentChildrenTarget()));
    }
}
