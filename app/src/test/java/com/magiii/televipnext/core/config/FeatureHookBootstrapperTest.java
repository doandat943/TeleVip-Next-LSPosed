package com.magiii.televipnext.core.config;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FeatureHookBootstrapperTest {

    private ConfigItem savedPauseItem;
    private List<ConfigItem> savedItems;
    private ConfigItem savedHideSeen;
    private ConfigPreferencesTest.InMemorySharedPreferences prefs;

    @Before
    public void setUp() {
        savedPauseItem = ConfigManager.pauseTeleVipHooks;
        savedItems = ConfigManager.getItems();
        savedHideSeen = ConfigManager.hideSeen;
        prefs = new ConfigPreferencesTest.InMemorySharedPreferences();
        ConfigPreferences.setSharedPreferencesForTests(prefs);
        LocalHiddenMessagesStore.resetForTests();
    }

    @After
    public void tearDown() {
        ConfigManager.pauseTeleVipHooks = savedPauseItem;
        ConfigManager.setItemsForTests(savedItems);
        ConfigManager.hideSeen = savedHideSeen;
        LocalHiddenMessagesStore.resetForTests();
        ConfigPreferences.setSharedPreferencesForTests(null);
    }

    @Test
    public void isTeleVipPausedReadsItemOrPrefsFallback() {
        ConfigManager.pauseTeleVipHooks = null;
        prefs.data.put(Keys.PauseTeleVipHooks, false);
        assertFalse(FeatureHookBootstrapper.isTeleVipPaused());

        prefs.data.put(Keys.PauseTeleVipHooks, true);
        assertTrue(FeatureHookBootstrapper.isTeleVipPaused());

        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, false, null);
        assertFalse(FeatureHookBootstrapper.isTeleVipPaused());

        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, true, null);
        assertTrue(FeatureHookBootstrapper.isTeleVipPaused());
    }

    @Test
    public void safeModeSkipsReadFeatureAndSyncToggleableFeatures() {
        AtomicInteger runs = new AtomicInteger(0);
        ConfigItem switchItem = new ConfigItem(ConfigItem.SWITCH, "testFeature", true, runs::incrementAndGet);
        ConfigManager.setItemsForTests(Collections.singletonList(switchItem));

        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, true, null);
        FeatureHookBootstrapper.readFeature();
        FeatureHookBootstrapper.syncToggleableFeatures();
        switchItem.run();
        assertEquals(0, runs.get());

        // When Safe Mode is OFF, direct item execution works
        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, false, null);
        switchItem.run();
        assertEquals(1, runs.get());
    }

    @Test
    public void syncToggleableFeaturesRunsOnlyEnabledItemsAcrossAllTypes() {
        AtomicInteger switchOn = new AtomicInteger(0);
        AtomicInteger switchOff = new AtomicInteger(0);
        AtomicInteger childOn = new AtomicInteger(0);
        AtomicInteger childOff = new AtomicInteger(0);
        AtomicInteger sheetOn = new AtomicInteger(0);
        AtomicInteger sheetOff = new AtomicInteger(0);
        AtomicInteger pickerOn = new AtomicInteger(0);
        AtomicInteger pickerOff = new AtomicInteger(0);

        prefs.data.put("testPickerOnInt", 2);
        prefs.data.put("testPickerOffInt", 0);

        ConfigItem sw1 = new ConfigItem(ConfigItem.SWITCH, "testSwOn", true, switchOn::incrementAndGet);
        ConfigItem sw2 = new ConfigItem(ConfigItem.SWITCH, "testSwOff", false, switchOff::incrementAndGet);
        ConfigItem c1 = new ConfigItem(ConfigItem.SWITCH, "testChildOn", true, childOn::incrementAndGet);
        ConfigItem c2 = new ConfigItem(ConfigItem.SWITCH, "testChildOff", false, childOff::incrementAndGet);
        ConfigItem exp = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, "testGroup", Arrays.asList(c1, c2));
        boolean[] modOnBacking = {true};
        boolean[] modOffBacking = {false};
        ConfigItem modOn = ConfigItem.module("testModOn", () -> modOnBacking[0], sheetOn::incrementAndGet);
        ConfigItem modOff = ConfigItem.module("testModOff", () -> modOffBacking[0], sheetOff::incrementAndGet);
        ConfigItem modNull = ConfigItem.module("testModNull", () -> true, null);
        ConfigItem pk1 = new ConfigItem(ConfigItem.PICKER, "testPickerOn", false, pickerOn::incrementAndGet);
        ConfigItem pk2 = new ConfigItem(ConfigItem.PICKER, "testPickerOff", false, pickerOff::incrementAndGet);

        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, false, null);
        ConfigManager.setItemsForTests(Arrays.asList(sw1, sw2, exp, modOn, modOff, modNull, pk1, pk2));

        FeatureHookBootstrapper.syncToggleableFeatures();

        assertEquals(1, switchOn.get());
        assertEquals(0, switchOff.get());
        assertEquals(1, childOn.get());
        assertEquals(0, childOff.get());
        assertEquals(1, sheetOn.get());
        assertEquals(0, sheetOff.get());
        assertEquals(1, pickerOn.get());
        assertEquals(0, pickerOff.get());

        // Live BooleanSupplier evaluation reflects store mutations without calling setEnable
        modOffBacking[0] = true;
        assertTrue(modOff.isEnable());
        FeatureHookBootstrapper.syncToggleableFeatures();
        assertEquals(1, sheetOff.get());
        modOff.setEnable(false);
        assertTrue(modOff.isEnable());
    }

    @Test
    public void syncToggleableFeaturesBootsLocalHiddenFeedHooksWithoutEnablingMessageFilters() {
        ConfigManager.pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, false, null);
        ConfigManager.setItemsForTests(Collections.emptyList());
        prefs.data.put(Keys.MessageFilters, false);

        LocalHiddenMessagesStore.setTestStorage(new JsonConfigStore.InMemoryStorage());
        try {
            MessageFilterConfig.reloadFromPrefs();
            assertFalse(MessageFilterConfig.isEnabled());

            FeatureHookBootstrapper.syncToggleableFeatures();
            assertEquals(0, LocalHiddenMessagesStore.count());
            int beforeCount = FeatureHookBootstrapper.getHookHealthSnapshot().totalAttempted;
            assertFalse(FeatureHookBootstrapper.getHookHealthSnapshot().failedTags
                    .contains("MessageFilterHooks.localHidden"));

            LocalHiddenMessagesStore.hide(0, -100123L, 42);
            FeatureHookBootstrapper.syncToggleableFeatures();
            FeatureHookBootstrapper.HookHealthSnapshot after = FeatureHookBootstrapper.getHookHealthSnapshot();
            assertFalse(MessageFilterConfig.isEnabled());
            assertEquals(beforeCount + 1, after.totalAttempted);
            assertFalse(after.failedTags.contains("MessageFilterHooks.localHidden"));
        } finally {
            LocalHiddenMessagesStore.resetForTests();
            MessageFilterConfig.reloadFromPrefs();
        }
    }
}
