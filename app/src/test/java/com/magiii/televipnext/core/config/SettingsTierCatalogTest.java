package com.magiii.televipnext.core.config;

import com.magiii.televipnext.language.Keys;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SettingsTierCatalogTest {

    private static ConfigItem item(String key) {
        return new ConfigItem(ConfigItem.SWITCH, key, false, null);
    }

    @Test
    public void isEssentialKeyClassifiesCoreVsAdvanced() {
        assertTrue(SettingsTierCatalog.isEssentialKey(Keys.HideSeen));
        assertTrue(SettingsTierCatalog.isEssentialKey(Keys.ShowDeletedMessages));
        assertTrue(SettingsTierCatalog.isEssentialKey(Keys.LiquidGlass));
        assertTrue(SettingsTierCatalog.isEssentialKey(Keys.LocalPremiumStatus));
        assertTrue(SettingsTierCatalog.isEssentialKey(Keys.PauseTeleVipHooks));

        assertFalse(SettingsTierCatalog.isEssentialKey(Keys.FilterZalgoText));
        assertFalse(SettingsTierCatalog.isEssentialKey(Keys.DisableNumberRounding));
        assertFalse(SettingsTierCatalog.isEssentialKey(Keys.FixTLError));
        assertFalse(SettingsTierCatalog.isEssentialKey(null));
        assertFalse(SettingsTierCatalog.isEssentialKey(""));
    }

    @Test
    public void filterAndHiddenPartitionAllItemsCleanly() {
        List<ConfigItem> mixed = Arrays.asList(
                item(Keys.HideSeen),
                item(Keys.FilterZalgoText),
                item(Keys.TranslatorProvider),
                item(Keys.DisableNumberRounding),
                item(Keys.LocalPremiumStatus)
        );

        List<ConfigItem> advVisible = SettingsTierCatalog.filterVisibleItems(mixed, false);
        assertEquals(5, advVisible.size());
        assertTrue(SettingsTierCatalog.collectHiddenItems(mixed, false).isEmpty());
        assertEquals(0, SettingsTierCatalog.countHiddenItems(mixed, false));

        List<ConfigItem> simpleVisible = SettingsTierCatalog.filterVisibleItems(mixed, true);
        List<ConfigItem> simpleHidden = SettingsTierCatalog.collectHiddenItems(mixed, true);
        assertEquals(3, simpleVisible.size());
        assertEquals(2, simpleHidden.size());
        assertEquals(2, SettingsTierCatalog.countHiddenItems(mixed, true));
        assertEquals(Keys.HideSeen, simpleVisible.get(0).getKey());
        assertEquals(Keys.TranslatorProvider, simpleVisible.get(1).getKey());
        assertEquals(Keys.LocalPremiumStatus, simpleVisible.get(2).getKey());
        assertEquals(Keys.FilterZalgoText, simpleHidden.get(0).getKey());
        assertEquals(Keys.DisableNumberRounding, simpleHidden.get(1).getKey());
    }

    @Test
    public void settingsSimpleModeIsResettableAndPortable() {
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.SettingsSimpleMode));

        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put(Keys.SettingsSimpleMode, true);
        SettingsBackupCodec.ExportOutcome exported =
                SettingsBackupCodec.exportToJson(prefs, "1.5.2", false);
        assertTrue(exported.json.contains(Keys.SettingsSimpleMode));

        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(exported.json);
        assertTrue(parsed.validFormat);
        SettingsBackupCodec.ApplyPlan plan =
                SettingsBackupCodec.buildApplyPlan(parsed, Collections.emptyMap(), false);
        assertEquals(Boolean.TRUE, plan.valuesToWrite.get(Keys.SettingsSimpleMode));
    }
}
