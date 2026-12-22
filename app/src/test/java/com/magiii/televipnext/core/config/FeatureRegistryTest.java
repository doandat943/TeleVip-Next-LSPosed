package com.magiii.televipnext.core.config;

import com.magiii.televipnext.core.i18n.Keys;

import org.junit.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class FeatureRegistryTest {

    @Test
    public void registersQueriesRefreshesLiveUiAndResolvesTabs() {
        FeatureRegistry registry = new FeatureRegistry();
        AtomicInteger uiRefreshCount = new AtomicInteger(0);

        registry.register(FeatureSpec.liveRefresh(
                "HidePhone",
                FeatureSpec.Tab.PRIVACY,
                "PrivacyProtectionSettings",
                uiRefreshCount::incrementAndGet));

        registry.register(FeatureSpec.liveRefresh(
                "NoRefresher",
                FeatureSpec.Tab.APPEARANCE,
                "DesignStudio",
                null));

        assertEquals(2, registry.size());
        assertTrue(registry.contains("HidePhone"));
        assertFalse(registry.contains("Unknown"));
        assertNotNull(registry.get("HidePhone"));
        assertNull(registry.get("Unknown"));

        List<FeatureSpec> all = registry.all();
        assertEquals(2, all.size());
        assertEquals(FeatureSpec.Tab.PRIVACY, all.get(0).tab);
        assertEquals("PrivacyProtectionSettings", all.get(0).sectionKey);

        assertTrue(registry.refreshLiveUi("HidePhone"));
        assertFalse(registry.refreshLiveUi("NoRefresher"));
        assertFalse(registry.refreshLiveUi("Missing"));
        assertEquals(1, uiRefreshCount.get());

        registry.refreshAllLiveUi();
        assertEquals(2, uiRefreshCount.get());

        registry.clear();
        assertEquals(0, registry.size());

        assertEquals(FeatureSpec.Tab.PRIVACY.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.GhostModeSettings));
        assertEquals(FeatureSpec.Tab.PRIVACY.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.PrivacyProtectionSettings));
        assertEquals(FeatureSpec.Tab.PRIVACY.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.NotificationsMuteSettings));
        assertEquals(FeatureSpec.Tab.CHATS.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.MessagesSettings));
        assertEquals(FeatureSpec.Tab.CHATS.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.FiltersAutomationSettings));
        assertEquals(FeatureSpec.Tab.APPEARANCE.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.DesignStudio));
        assertEquals(FeatureSpec.Tab.APPEARANCE.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.NavigationShortcutsSettings));
        assertEquals(FeatureSpec.Tab.TOOLS.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.ConnectionsSettings));
        assertEquals(FeatureSpec.Tab.TOOLS.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.CallsSettings));
        assertEquals(FeatureSpec.Tab.TOOLS.index, CoreFeatureCatalog.resolveTabIndexForSection(Keys.DataBackupSettings));
        assertEquals(FeatureSpec.Tab.TOOLS.index, CoreFeatureCatalog.resolveTabIndexForSection("UnknownSection"));
    }

    @Test
    public void coreFeatureCatalog_registersFilterZalgoTextLiveRefresher() {
        CoreFeatureCatalog.ensureRegistered();
        FeatureSpec spec = FeatureRegistry.getDefault().get(Keys.FilterZalgoText);
        assertNotNull(spec);
        assertNotNull(spec.liveUiRefresher);
    }
}
