package com.magiii.televipnext.core.config;

import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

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
    }

    @After
    public void tearDown() {
        ConfigManager.pauseTeleVipHooks = savedPauseItem;
        ConfigManager.setItemsForTests(savedItems);
        ConfigManager.hideSeen = savedHideSeen;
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
}
