package com.magiii.televipnext.core.config;

import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class FeatureRegistryTest {

    @Test
    public void registersQueriesAggregatesBackupKeysAndDispatchesHooks() {
        FeatureRegistry registry = new FeatureRegistry();
        AtomicInteger hookInitCount = new AtomicInteger(0);
        AtomicInteger uiRefreshCount = new AtomicInteger(0);

        registry.register(FeatureSpec.builder(
                        "HideOnline",
                        FeatureSpec.Tab.PRIVACY,
                        "GhostModeSettings",
                        FeatureSpec.ControlKind.SWITCH)
                .backup(FeatureSpec.BackupType.BOOLEAN, "privacy")
                .searchKeywords("ghost", "offline")
                .hookInitializer(hookInitCount::incrementAndGet)
                .liveUiRefresher(uiRefreshCount::incrementAndGet)
                .diagnosticSummary(() -> "HideOnline")
                .build());

        registry.register(FeatureSpec.builder(
                        "DesignEngine",
                        FeatureSpec.Tab.APPEARANCE,
                        "AppearanceStyle",
                        FeatureSpec.ControlKind.CUSTOM_CARD)
                .backup("DesignConfigData", FeatureSpec.BackupType.STRING, "appearance")
                .extraBackupKey("DesignAtmospherePack", FeatureSpec.BackupType.STRING, "appearance")
                .hookInitializer(hookInitCount::incrementAndGet)
                .build());

        assertEquals(2, registry.size());
        assertTrue(registry.contains("HideOnline"));
        assertFalse(registry.contains("Unknown"));

        List<FeatureSpec> privacy = registry.byTab(FeatureSpec.Tab.PRIVACY);
        assertEquals(1, privacy.size());
        assertEquals("HideOnline", privacy.get(0).key);
        assertEquals(2, privacy.get(0).searchKeywords.size());

        List<FeatureSpec> styleSection = registry.bySection("AppearanceStyle");
        assertEquals(1, styleSection.size());
        assertEquals("DesignEngine", styleSection.get(0).key);

        Map<String, FeatureSpec.ExtraBackupKey> backupKeys = registry.collectBackupKeys();
        assertEquals(3, backupKeys.size());
        assertNotNull(backupKeys.get("HideOnline"));
        assertEquals(FeatureSpec.BackupType.BOOLEAN, backupKeys.get("HideOnline").type);
        assertNotNull(backupKeys.get("DesignConfigData"));
        assertNotNull(backupKeys.get("DesignAtmospherePack"));

        registry.initAllHooks();
        assertEquals(2, hookInitCount.get());

        assertTrue(registry.refreshLiveUi("HideOnline"));
        assertFalse(registry.refreshLiveUi("DesignEngine"));
        assertEquals(1, uiRefreshCount.get());

        registry.refreshAllLiveUi();
        assertEquals(2, uiRefreshCount.get());

        registry.clear();
        assertEquals(0, registry.size());
    }
}
