package com.magiii.televipnext.settings.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.connections.DownloadSpeed;
import com.magiii.televipnext.features.connections.UploadSpeed;
import com.magiii.televipnext.features.system.TelePremium;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class WelcomeSetupPresetTest {

    @Test
    public void recommendedOptions_containsThirtyFiveCategorizedZeroInputFeatures() {
        List<WelcomeSetupPreset.PresetOption> options = WelcomeSetupPreset.getRecommendedOptions();
        assertEquals(35, options.size());

        Set<String> seenKeys = new HashSet<>();
        Map<String, Integer> categoryCounts = new LinkedHashMap<>();
        String prevCategory = null;
        Set<String> closedCategories = new HashSet<>();
        int moduleCount = 0;

        for (WelcomeSetupPreset.PresetOption opt : options) {
            assertTrue("Duplicate key: " + opt.key, seenKeys.add(opt.key));
            assertNotNull(opt.categoryKey);
            assertFalse(opt.categoryKey.isEmpty());
            assertNotNull(opt.titleKey);
            assertEquals(opt.key + "Desc", opt.descKey);
            assertNotNull(opt.kind);

            if (!opt.categoryKey.equals(prevCategory)) {
                if (prevCategory != null) {
                    closedCategories.add(prevCategory);
                }
                assertFalse("Category block not contiguous: " + opt.categoryKey,
                        closedCategories.contains(opt.categoryKey));
                prevCategory = opt.categoryKey;
            }
            categoryCounts.put(opt.categoryKey, categoryCounts.getOrDefault(opt.categoryKey, 0) + 1);
            if (opt.isModule) {
                moduleCount++;
            }
        }

        assertEquals(
                Arrays.asList(Keys.TabPrivacy, Keys.TabChats, Keys.TabAppearance, Keys.TabTools),
                Arrays.asList(categoryCounts.keySet().toArray(new String[0])));
        assertEquals(Integer.valueOf(5), categoryCounts.get(Keys.TabPrivacy));
        assertEquals(Integer.valueOf(11), categoryCounts.get(Keys.TabChats));
        assertEquals(Integer.valueOf(6), categoryCounts.get(Keys.TabAppearance));
        assertEquals(Integer.valueOf(13), categoryCounts.get(Keys.TabTools));
        assertEquals(6, moduleCount);

        Set<String> expectedModules = new HashSet<>(Arrays.asList(
                Keys.CleanLinks,
                Keys.PrivacyShield,
                Keys.DeletedMessages,
                Keys.MediaFileSize,
                Keys.AutoSplit,
                Keys.PeerBadges));
        int foundModules = 0;
        boolean foundDownload = false;
        boolean foundUpload = false;
        boolean foundLocalPremium = false;
        for (WelcomeSetupPreset.PresetOption opt : options) {
            if (expectedModules.contains(opt.key)) {
                assertTrue("Expected module flag for " + opt.key, opt.isModule);
                foundModules++;
            }
            if (Keys.DownloadSpeed.equals(opt.key)) {
                assertEquals(DownloadSpeed.MODE_FAST, opt.intTargetValue);
                assertEquals(Keys.SpeedFast, opt.valueLabelKey);
                foundDownload = true;
            }
            if (Keys.UploadSpeed.equals(opt.key)) {
                assertEquals(UploadSpeed.MODE_FAST, opt.intTargetValue);
                assertEquals(Keys.SpeedFast, opt.valueLabelKey);
                foundUpload = true;
            }
            if (Keys.LocalPremium.equals(opt.key)) {
                assertEquals(WelcomeSetupPreset.OptionKind.PICKER, opt.kind);
                assertEquals(TelePremium.MODE_SAFE, opt.intTargetValue);
                assertEquals(Keys.LocalPremiumSafe, opt.valueLabelKey);
                foundLocalPremium = true;
            }
        }
        assertEquals(expectedModules.size(), foundModules);
        assertTrue(foundDownload);
        assertTrue(foundUpload);
        assertTrue(foundLocalPremium);
    }

    @Test
    public void recommendedOptions_allReferencedKeysExistInEnglishLocale() throws Exception {
        Path enPath = Paths.get("src/main/assets/lang/en.json");
        if (!Files.exists(enPath)) {
            enPath = Paths.get("app/src/main/assets/lang/en.json");
        }
        String raw = new String(Files.readAllBytes(enPath), StandardCharsets.UTF_8);
        JsonObject en = JsonParser.parseString(raw).getAsJsonObject();

        for (WelcomeSetupPreset.PresetOption opt : WelcomeSetupPreset.getRecommendedOptions()) {
            assertTrue("Missing categoryKey: " + opt.categoryKey, en.has(opt.categoryKey));
            assertTrue("Missing titleKey: " + opt.titleKey, en.has(opt.titleKey));
            assertTrue("Missing descKey: " + opt.descKey, en.has(opt.descKey));
            if (opt.valueLabelKey != null) {
                assertTrue("Missing valueLabelKey: " + opt.valueLabelKey, en.has(opt.valueLabelKey));
            }
        }
    }

    @Test
    public void firstRunDefaultsToRecommendedAndRejectsKeepCurrent() {
        WelcomeSetupPreset.SetupSelectionModel model =
                WelcomeSetupPreset.SetupSelectionModel.createDefault(false, Collections.emptySet());
        assertEquals(WelcomeSetupPreset.SetupMode.RECOMMENDED, model.getMode());
        assertEquals(35, model.selectableCount());
        assertEquals(35, model.selectedCount());
        assertEquals(35, model.selectedRecommendedOptions().size());
        assertFalse(model.selectMode(WelcomeSetupPreset.SetupMode.KEEP_CURRENT));
        assertTrue(model.selectMode(WelcomeSetupPreset.SetupMode.FRESH));
        assertEquals(WelcomeSetupPreset.SetupMode.FRESH, model.getMode());
        assertTrue(model.selectedRecommendedOptions().isEmpty());
    }

    @Test
    public void reopenedFromCreditsDefaultsToKeepCurrentWithoutOverwriting() {
        WelcomeSetupPreset.SetupSelectionModel model =
                WelcomeSetupPreset.SetupSelectionModel.createDefault(true, Collections.emptySet());
        assertEquals(WelcomeSetupPreset.SetupMode.KEEP_CURRENT, model.getMode());
        assertTrue(model.selectedRecommendedOptions().isEmpty());

        WelcomeSetupPreset.ApplyResult keepResult = WelcomeSetupPreset.apply(null, model);
        assertEquals(WelcomeSetupPreset.SetupMode.KEEP_CURRENT, keepResult.mode);
        assertEquals(0, keepResult.changedCount);

        assertTrue(model.selectMode(WelcomeSetupPreset.SetupMode.RECOMMENDED));
        assertEquals(35, model.selectedRecommendedOptions().size());
    }

    @Test
    public void toggleOptionExcludesNativeProvidedAndAutoSwitchesToFreshWhenEmpty() {
        Set<String> nativeKeys = new HashSet<>();
        nativeKeys.add(Keys.ShowUserID);
        nativeKeys.add(Keys.DownloadSpeed);
        WelcomeSetupPreset.SetupSelectionModel model =
                WelcomeSetupPreset.SetupSelectionModel.createDefault(false, nativeKeys);

        assertEquals(33, model.selectableCount());
        assertEquals(33, model.selectedCount());
        assertTrue(model.isNativeProvided(Keys.ShowUserID));
        assertFalse(model.isOptionChecked(Keys.ShowUserID));
        assertFalse(model.toggleOption(Keys.ShowUserID));

        List<WelcomeSetupPreset.PresetOption> options = WelcomeSetupPreset.getRecommendedOptions();
        String lastKey = null;
        for (WelcomeSetupPreset.PresetOption opt : options) {
            if (nativeKeys.contains(opt.key)) {
                continue;
            }
            if (lastKey != null) {
                assertTrue(model.toggleOption(lastKey));
                assertEquals(WelcomeSetupPreset.SetupMode.RECOMMENDED, model.getMode());
            }
            lastKey = opt.key;
        }
        assertNotNull(lastKey);

        // Unchecking the last remaining selectable option switches cleanly to FRESH
        assertTrue(model.toggleOption(lastKey));
        assertEquals(WelcomeSetupPreset.SetupMode.FRESH, model.getMode());
        assertEquals(0, model.selectedCount());

        // Re-enabling a single item switches back to RECOMMENDED with just that item
        assertTrue(model.toggleOption(Keys.ShowMessageID));
        assertEquals(WelcomeSetupPreset.SetupMode.RECOMMENDED, model.getMode());
        assertEquals(1, model.selectedRecommendedOptions().size());
        assertEquals(Keys.ShowMessageID, model.selectedRecommendedOptions().get(0).key);
    }

    @Test
    public void allNativeProvidedFallsBackToFreshAndBlocksRecommended() {
        Set<String> allKeys = new HashSet<>();
        for (WelcomeSetupPreset.PresetOption opt : WelcomeSetupPreset.getRecommendedOptions()) {
            allKeys.add(opt.key);
        }
        WelcomeSetupPreset.SetupSelectionModel model =
                WelcomeSetupPreset.SetupSelectionModel.createDefault(false, allKeys);
        assertEquals(WelcomeSetupPreset.SetupMode.FRESH, model.getMode());
        assertEquals(0, model.selectableCount());
        assertFalse(model.selectMode(WelcomeSetupPreset.SetupMode.RECOMMENDED));
    }
}
