package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.CoreFeatureCatalog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.settings.ui.SettingsSearchIndex;
import com.magiii.televipnext.settings.ui.SettingsSheetRouter;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Structural Single-Source-of-Truth invariant tests pinning per-sheet {@link UiSheetSpec}
 * declarations, {@link SettingsSheetRegistry}, {@link SettingsDeepLink}, {@link SettingsSheetRouter},
 * {@link CoreFeatureCatalog}, {@code Keys.java}, all 42 locale JSON bundles, {@code design/}
 * package layering, and {@link SettingsSearchIndex} sub-option discoverability.
 */
public class SettingsSourceOfTruthTest {

    private static final String[] FORBIDDEN_ID_SUFFIXES = {
            "Title", "Pack", "Group", "Section", "Label", "Hint"
    };

    @Test
    public void all32SheetsHaveUniqueCleanIdsAndRoundTripUrls() throws Exception {
        Map<String, String> en = loadJsonFile(resolveRepoFile("src/main/assets/lang/en.json"));
        List<UiSheetSpec> sheets = SettingsSheetRegistry.allSheets();
        assertEquals(33, sheets.size());

        Set<String> seenIds = new HashSet<>();
        int rowCount = 0;
        int cardCount = 0;
        int creditsCount = 0;

        for (UiSheetSpec spec : sheets) {
            assertTrue("Duplicate sheet ID: " + spec.id, seenIds.add(spec.id.toLowerCase(Locale.ROOT)));
            assertCleanId("sheet", spec.id);
            assertTrue("Missing en.json entry for sheet ID " + spec.id, en.containsKey(spec.id));

            if (spec.kind == UiSheetSpec.Kind.SHEET_ROW) rowCount++;
            else if (spec.kind == UiSheetSpec.Kind.ENTRY_CARD) cardCount++;
            else if (spec.kind == UiSheetSpec.Kind.CREDITS) creditsCount++;

            String url = SettingsDeepLink.buildUrl(spec.id);
            assertEquals(SettingsDeepLink.CANONICAL_PREFIX + spec.id, url);
            SettingsDeepLink.Target parsed = SettingsDeepLink.parseTarget(url);
            assertNotNull("Failed round-trip for " + url, parsed);
            assertEquals(spec.id, parsed.parentKey);
            assertFalse("Sheet root should not have optionId: " + url, parsed.hasOption());
        }

        assertEquals(30, rowCount);
        assertEquals(2, cardCount);
        assertEquals(1, creditsCount);
    }

    @Test
    public void routerBindingsMatchAll32RegistrySheetsOneToOne() {
        Set<String> registryIds = new HashSet<>();
        for (UiSheetSpec spec : SettingsSheetRegistry.allSheets()) {
            registryIds.add(spec.id);
        }
        Set<String> routerKeys = SettingsSheetRouter.registeredSheetKeys();
        assertEquals(
                "SettingsSheetRouter bindings must match all 33 SettingsSheetRegistry IDs 1-to-1",
                registryIds,
                routerKeys);
    }

    @Test
    public void coreSectionsMatchScreenSchemaTabsAndBadges() {
        Map<String, CoreFeatureCatalog.SectionSpec> sections = CoreFeatureCatalog.allSections();
        assertEquals(16, sections.size());
        for (SettingsScreenSchema.TabSpec tab : SettingsScreenSchema.allTabs()) {
            for (SettingsScreenSchema.BlockSpec block : tab.blocks) {
                if (block instanceof SettingsScreenSchema.SectionBlock) {
                    SettingsScreenSchema.SectionBlock sb = (SettingsScreenSchema.SectionBlock) block;
                    CoreFeatureCatalog.SectionSpec sec = sections.get(sb.sectionKey);
                    assertNotNull("Section missing in CoreFeatureCatalog: " + sb.sectionKey, sec);
                    assertEquals("Tab mismatch for section " + sb.sectionKey, sec.tab.index, tab.tabIndex);
                }
            }
        }
    }

    @Test
    public void everySheetOptionHasUniqueCleanIdRoundTripsAndExistsInEnglishI18n() throws Exception {
        Map<String, String> en = loadJsonFile(resolveRepoFile("src/main/assets/lang/en.json"));
        int totalOptions = 0;

        for (UiSheetSpec spec : SettingsSheetRegistry.allSheets()) {
            Set<String> seenOptIds = new HashSet<>();
            for (UiOptionSpec opt : spec.options) {
                totalOptions++;
                assertTrue(
                        "Missing en.json title key " + opt.titleKey + " for sheet " + spec.id,
                        en.containsKey(opt.titleKey));
                if (opt.descKey != null) {
                    assertTrue(
                            "Missing en.json desc key " + opt.descKey + " for sheet " + spec.id,
                            en.containsKey(opt.descKey));
                }

                assertCleanId(spec.id + "." + opt.titleKey, opt.id);
                assertTrue(
                        "Duplicate option ID in " + spec.id + ": " + opt.id,
                        seenOptIds.add(opt.id.toLowerCase(Locale.ROOT)));

                String url = SettingsDeepLink.buildOptionUrl(spec.id, opt.id);
                assertEquals(SettingsDeepLink.CANONICAL_PREFIX + spec.id + "." + opt.id, url);
                SettingsDeepLink.Target parsed = SettingsDeepLink.parseTarget(url);
                assertNotNull("Failed parse for " + url, parsed);
                assertEquals(spec.id, parsed.parentKey);
                assertEquals(opt.id, parsed.optionId);
            }
        }
        assertTrue("Expected > 250 declared sheet options, got " + totalOptions, totalOptions > 250);
    }

    @Test
    public void keysConstantsMatchTheirValuesOneToOneAndAll42LocalesHaveExactKeyParity() throws Exception {
        File keysFile = resolveRepoFile("src/main/java/com/magiii/televipnext/core/i18n/Keys.java");
        String keysRaw = new String(Files.readAllBytes(keysFile.toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("public static final String (\\w+)\\s*=\\s*\"([^\"]+)\";").matcher(keysRaw);
        int count = 0;
        while (m.find()) {
            count++;
            assertEquals("Keys.java constant/value mismatch", m.group(1), m.group(2));
        }
        assertTrue("Expected > 2000 Keys constants, got " + count, count > 2000);

        File langDir = resolveRepoFile("src/main/assets/lang");
        File[] jsonFiles = langDir.listFiles((dir, name) -> name.endsWith(".json"));
        assertNotNull(jsonFiles);
        assertEquals("Expected 42 locale JSON files", 42, jsonFiles.length);

        Set<String> enKeys = loadJsonFile(new File(langDir, "en.json")).keySet();
        for (File jf : jsonFiles) {
            Set<String> locKeys = loadJsonFile(jf).keySet();
            assertEquals("Locale key parity mismatch in " + jf.getName(), enKeys, locKeys);
        }
    }

    @Test
    public void designPackageHasZeroImportsFromSettingsPackage() throws Exception {
        File designDir = resolveRepoFile("src/main/java/com/magiii/televipnext/design");
        List<File> javaFiles = new ArrayList<>();
        collectJavaFiles(designDir, javaFiles);
        assertFalse("Expected Java files under design/", javaFiles.isEmpty());
        for (File f : javaFiles) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            assertFalse(
                    "Layering violation: design/ file references settings/: " + f.getName(),
                    src.contains("com.magiii.televipnext.settings."));
        }
    }

    @Test
    public void searchIndexFindsSheetSubOptionsDirectlyFromSheetSpecs() throws Exception {
        Map<String, String> en = loadJsonFile(resolveRepoFile("src/main/assets/lang/en.json"));
        List<SettingsSearchIndex.Entry> entries = new ArrayList<>();

        for (UiSheetSpec spec : SettingsSheetRegistry.allSheets()) {
            String sheetTitle = en.getOrDefault(spec.id, spec.id);
            entries.add(new SettingsSearchIndex.Entry(
                    spec.id, spec.tabIndex, sheetTitle, "", sheetTitle, "Tab" + spec.tabIndex,
                    spec.id, null, spec.keywords));
            for (UiOptionSpec opt : spec.options) {
                String canonicalKey = spec.id + "." + opt.id;
                String title = en.getOrDefault(opt.titleKey, opt.id);
                String desc = opt.descKey != null ? en.getOrDefault(opt.descKey, "") : "";
                String extra = !opt.keywords.isEmpty() ? opt.keywords : sheetTitle;
                entries.add(new SettingsSearchIndex.Entry(
                        canonicalKey, spec.tabIndex, title, desc, sheetTitle, "Tab" + spec.tabIndex,
                        canonicalKey, spec.id, extra));
            }
        }

        List<SettingsSearchIndex.Entry> r1 = SettingsSearchIndex.search(entries, "receive only");
        assertFalse(r1.isEmpty());
        assertEquals("PrivacyShield.ReceiveOnly", r1.get(0).key);

        List<SettingsSearchIndex.Entry> r2 = SettingsSearchIndex.search(entries, "double tap video skip");
        assertFalse(r2.isEmpty());
        assertEquals("Playback.DoubleTapSkip", r2.get(0).key);

        List<SettingsSearchIndex.Entry> r3 = SettingsSearchIndex.search(entries, "report a bug");
        assertFalse(r3.isEmpty());
        assertEquals("Credits.BugReport", r3.get(0).key);

        List<SettingsSearchIndex.Entry> r4 = SettingsSearchIndex.search(entries, "reset all settings");
        assertFalse(r4.isEmpty());
        assertEquals("BackupRestore.FactoryReset", r4.get(0).key);

        List<SettingsSearchIndex.Entry> r5 = SettingsSearchIndex.search(entries, "hide greeting stickers");
        assertFalse(r5.isEmpty());
        assertEquals("ChatScreen.HideGreetingStickers", r5.get(0).key);

        List<SettingsSearchIndex.Entry> r6 = SettingsSearchIndex.search(entries, "mention by numeric");
        assertFalse(r6.isEmpty());
        assertEquals("ChatComposer.MentionById", r6.get(0).key);

        List<SettingsSearchIndex.Entry> r7 = SettingsSearchIndex.search(entries, "televipnext_chat");
        assertFalse(r7.isEmpty());
        assertEquals("Credits.Chat", r7.get(0).key);

        List<SettingsSearchIndex.Entry> r8 = SettingsSearchIndex.search(entries, "televipnext_assets");
        assertFalse(r8.isEmpty());
        assertEquals("Credits.Assets", r8.get(0).key);

        // Stealth check: HiddenChats options remain marked stealth-protected
        assertTrue(SettingsDeepLink.isStealthBlocked("HiddenChats.Biometric", true));
        assertFalse(SettingsDeepLink.isStealthBlocked("HiddenChats.Biometric", false));
    }

    @Test
    public void screenSchemaCoversAllEntryCardsAndSheetRowsWithValidI18nAndZeroDuplicates() throws Exception {
        Map<String, String> en = loadJsonFile(resolveRepoFile("src/main/assets/lang/en.json"));
        assertEquals(4, SettingsScreenSchema.allTabs().size());

        Set<String> schemaEntryCardIds = new HashSet<>();
        Set<String> schemaSheetRowIds = new HashSet<>();
        Set<String> seenAllKeys = new HashSet<>();

        for (SettingsScreenSchema.EntryCardBlock card : SettingsScreenSchema.allEntryCards()) {
            assertTrue("Duplicate entry card key: " + card.sheetId, seenAllKeys.add(card.sheetId));
            schemaEntryCardIds.add(card.sheetId);
            assertTrue("Missing en.json entry card title: " + card.sheetId, en.containsKey(card.sheetId));
            assertTrue("Missing en.json entry card subtitle: " + card.subtitleKey, en.containsKey(card.subtitleKey));
        }

        for (SettingsScreenSchema.SectionBlock sec : SettingsScreenSchema.allSections()) {
            assertTrue("Missing en.json section header: " + sec.sectionKey, en.containsKey(sec.sectionKey));
            for (String fn : sec.footnoteKeys) {
                assertTrue("Missing en.json footnote: " + fn, en.containsKey(fn));
            }
            for (SettingsScreenSchema.RowSpec row : sec.rows) {
                assertTrue("Duplicate row key in schema: " + row.key, seenAllKeys.add(row.key));
                assertTrue("Missing en.json row title: " + row.key, en.containsKey(row.key));
                if (row.kind == SettingsScreenSchema.RowSpec.Kind.SHEET) {
                    schemaSheetRowIds.add(row.key);
                } else if (row.kind == SettingsScreenSchema.RowSpec.Kind.INLINE_PICKER) {
                    assertFalse("Inline picker must declare option keys: " + row.key, row.pickerOptionKeys.isEmpty());
                    for (String optKey : row.pickerOptionKeys) {
                        assertTrue("Missing en.json picker option: " + optKey, en.containsKey(optKey));
                    }
                } else if (row.kind == SettingsScreenSchema.RowSpec.Kind.TEXT_INPUT) {
                    if (row.inputHintKey != null) {
                        assertTrue("Missing en.json input hint: " + row.inputHintKey, en.containsKey(row.inputHintKey));
                    }
                    if (row.defaultBadgeKey != null) {
                        assertTrue("Missing en.json default badge: " + row.defaultBadgeKey, en.containsKey(row.defaultBadgeKey));
                    }
                }
                if (row.unsupportedReasonKey != null) {
                    assertTrue("Missing en.json unsupported reason key: " + row.unsupportedReasonKey,
                            en.containsKey(row.unsupportedReasonKey));
                }
                if (row.confirmBeforeEnable != null) {
                    assertTrue(en.containsKey(row.confirmBeforeEnable.titleKey));
                    assertTrue(en.containsKey(row.confirmBeforeEnable.messageKey));
                    assertTrue(en.containsKey(row.confirmBeforeEnable.confirmBtnKey));
                }
            }
        }

        Set<String> registryCards = new HashSet<>();
        Set<String> registryRows = new HashSet<>();
        for (UiSheetSpec spec : SettingsSheetRegistry.allSheets()) {
            if (spec.kind == UiSheetSpec.Kind.ENTRY_CARD) registryCards.add(spec.id);
            else if (spec.kind == UiSheetSpec.Kind.SHEET_ROW) registryRows.add(spec.id);
        }
        assertEquals("Screen schema entry cards must match registry ENTRY_CARD specs 1-to-1",
                registryCards, schemaEntryCardIds);
        assertEquals("Screen schema sheet rows must match registry SHEET_ROW specs 1-to-1",
                registryRows, schemaSheetRowIds);
    }

    @Test
    public void configItemHasZeroUiLayoutTypesAndBuildersHaveNoHardcodedKeyBranches() throws Exception {
        Set<String> constantNames = new HashSet<>();
        for (java.lang.reflect.Field f : ConfigItem.class.getFields()) {
            constantNames.add(f.getName());
        }
        assertFalse("ConfigItem must not reintroduce HEADER", constantNames.contains("HEADER"));
        assertFalse("ConfigItem must not reintroduce DIVIDER", constantNames.contains("DIVIDER"));
        assertFalse("ConfigItem must not reintroduce INFO", constantNames.contains("INFO"));
        assertFalse("ConfigItem must not reintroduce TEXT", constantNames.contains("TEXT"));
        assertFalse("ConfigItem must not reintroduce SHEET", constantNames.contains("SHEET"));
        assertTrue(constantNames.contains("SWITCH"));
        assertTrue(constantNames.contains("PICKER"));
        assertTrue(constantNames.contains("MODULE"));
        assertTrue(constantNames.contains("EXPANDABLE_SWITCH"));

        String mutexSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/core/config/NativeMutualExclusionEngine.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("NativeMutualExclusionEngine must not import BottomBarTabsConfig",
                mutexSrc.contains("BottomBarTabsConfig"));
        assertFalse("NativeMutualExclusionEngine must not import MessageFilterConfig",
                mutexSrc.contains("MessageFilterConfig"));
        assertFalse("NativeMutualExclusionEngine must not import StoragePathConfig",
                mutexSrc.contains("StoragePathConfig"));

        String restartTrackerSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/settings/ui/RestartChangeTracker.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("RestartChangeTracker must not import CustomFontConfig",
                restartTrackerSrc.contains("CustomFontConfig"));
        assertFalse("RestartChangeTracker must not import Keys",
                restartTrackerSrc.contains("com.magiii.televipnext.core.i18n.Keys"));

        String activitySrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/settings/ui/SettingsActivity.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("SettingsActivity must not branch on Keys.LiquidGlass", activitySrc.contains("Keys.LiquidGlass.equals"));

        String rowBuilderSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/settings/ui/SettingsRowBuilder.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse(rowBuilderSrc.contains("Keys.LocalPremiumServerGuard"));
        assertFalse(rowBuilderSrc.contains("Keys.PauseTeleVipHooks"));
        assertFalse(rowBuilderSrc.contains("Keys.Calendar"));
        assertFalse(rowBuilderSrc.contains("Keys.DownloadSpeed"));
    }

    @Test
    public void migratedSheetsUseSharedUiKitWithZeroTextScrapingOrDuplicatedWidgets() throws Exception {
        String designStudioSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/design/ui/DesignStudioSheet.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("DesignStudioSheet must not scrape views by text",
                designStudioSrc.contains("findChildContainingText"));
        assertFalse("DesignStudioSheet must not duplicate wallpaper slider builder",
                designStudioSrc.contains("addWallpaperSliderRow"));
        assertFalse("DesignStudioSheet must not duplicate mode chip grid builder",
                designStudioSrc.contains("addModeChipGrid"));

        String vaultSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/features/vault/ui/VaultSheet.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("VaultSheet must not scrape views by text",
                vaultSrc.contains("findChildContainingText"));
        assertFalse("VaultSheet must not scrape views by text",
                vaultSrc.contains("findDescendantByText"));

        String glassSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/design/ui/DesignLiquidGlassTabBuilder.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("DesignLiquidGlassTabBuilder must use ui.slider/ui.chipGrid with zero manual ui.bind calls",
                glassSrc.contains("ui.bind("));
        assertFalse("DesignLiquidGlassTabBuilder must not duplicate grid chip builder",
                glassSrc.contains("createGlassGridChip"));

        String translatorSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/settings/sheets/TranslatorSheet.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("TranslatorSheet must not duplicate switch row builder",
                translatorSrc.contains("buildSwitchRow("));
        assertFalse("TranslatorSheet must not duplicate slider row builder",
                translatorSrc.contains("buildHoldDurationSliderRow("));
        assertFalse("TranslatorSheet must not duplicate primary button builder",
                translatorSrc.contains("makePrimaryButton("));
        assertFalse("TranslatorSheet must declare options in SPEC instead of raw ui.bind(..., Keys.)",
                Pattern.compile("ui\\.bind\\([^;]*Keys\\.").matcher(translatorSrc).find());

        String aiSettingsSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/features/ai/ui/AiSettingsSheet.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("AiSettingsSheet must not scrape views by text",
                aiSettingsSrc.contains("findDescendantByText"));
        assertFalse("AiSettingsSheet must not scrape views by text",
                aiSettingsSrc.contains("findChildContainingText"));
        assertFalse("AiSettingsSheet must not duplicate picker summary builder",
                aiSettingsSrc.contains("buildPickerSummaryRow("));
        assertFalse("AiSettingsSheet must not duplicate button builders",
                aiSettingsSrc.contains("buildPrimaryButton(")
                        || aiSettingsSrc.contains("buildTintedAccentButton(")
                        || aiSettingsSrc.contains("buildDangerButton("));
        assertFalse("AiSettingsSheet must not duplicate inline input builder",
                aiSettingsSrc.contains("createInlineInput("));
        assertFalse("AiSettingsSheet must use UiSheetComponents select chips",
                aiSettingsSrc.contains("buildSelectChip(") || aiSettingsSrc.contains("styleSelectChip("));
        assertFalse("AiSettingsSheet must not reintroduce static ToolDiscoveryHook",
                aiSettingsSrc.contains("ToolDiscoveryHook"));

        String aiResponseSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/features/ai/ui/AiResponseSheet.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("AiResponseSheet must not reintroduce static ToolRuntimeHook",
                aiResponseSrc.contains("ToolRuntimeHook"));

        String aiSubPagesSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/features/ai/ui/AiResponseSubPages.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("AiResponseSubPages must use UiSheetComponents instead of local createPrimaryButton/createSubPageInput",
                aiSubPagesSrc.contains("createPrimaryButton(") || aiSubPagesSrc.contains("createSubPageInput("));

        String aiToolsSrc = new String(
                Files.readAllBytes(resolveRepoFile("src/main/java/com/magiii/televipnext/features/ai/ui/AiToolsTabPage.java").toPath()),
                StandardCharsets.UTF_8);
        assertFalse("AiToolsTabPage must not import features.ai.hooks",
                aiToolsSrc.contains("import com.magiii.televipnext.features.ai.hooks."));

        File aiMediaDir = resolveRepoFile("src/main/java/com/magiii/televipnext/features/ai/media");
        List<File> mediaFiles = new ArrayList<>();
        collectJavaFiles(aiMediaDir, mediaFiles);
        assertFalse("Expected Java files under features/ai/media", mediaFiles.isEmpty());
        for (File mf : mediaFiles) {
            String src = new String(Files.readAllBytes(mf.toPath()), StandardCharsets.UTF_8);
            assertFalse("Layering violation: features/ai/media imports features/ai/hooks: " + mf.getName(),
                    src.contains("import com.magiii.televipnext.features.ai.hooks."));
        }
    }

    @Test
    public void codebaseUsesUiKitWithZeroLegacyWidgetsOrDeadWrappers() throws Exception {
        File javaRoot = resolveRepoFile("src/main/java/com/magiii/televipnext");
        List<File> files = new ArrayList<>();
        collectJavaFiles(javaRoot, files);
        assertTrue("Expected Java sources under " + javaRoot, files.size() > 200);

        List<String> violations = new ArrayList<>();
        for (File f : files) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            String name = f.getName();
            if (src.contains("new AlertDialog.Builder(")) {
                violations.add(name + ": raw AlertDialog.Builder (use UiDialog.Builder)");
            }
            if (src.contains("new SeekBar(")) {
                violations.add(name + ": raw SeekBar (use UiDesign.UiSliderView)");
            }
            if (src.contains("new Switch(")) {
                violations.add(name + ": raw android.widget.Switch (use UiDesign.PillSwitchView)");
            }
            if (src.contains("addKeyToggleRow(")) {
                violations.add(name + ": legacy addKeyToggleRow wrapper");
            }
            if (src.contains("setStartExpanded(")) {
                violations.add(name + ": legacy per-sheet setStartExpanded detent override");
            }
        }
        assertTrue("Legacy UI widget or dead wrapper regression:\n" + String.join("\n", violations),
                violations.isEmpty());
    }

    @Test
    public void aiSubsystemLayeringAndDeletedShimsStayClean() throws Exception {
        assertNoPackageImport("src/main/java/com/magiii/televipnext/features/translator",
                "import com.magiii.televipnext.features.ai.hooks.");
        assertNoPackageImport("src/main/java/com/magiii/televipnext/features/privacy",
                "import com.magiii.televipnext.features.ai.tools.");
        assertNoPackageImport("src/main/java/com/magiii/televipnext/features/chats",
                "import com.magiii.televipnext.features.ai.");
        assertNoPackageImport("src/main/java/com/magiii/televipnext/features/ai/core",
                "import com.magiii.televipnext.features.ai.actions.");
        assertNoPackageImport("src/main/java/com/magiii/televipnext/features/ai/tools",
                "import com.magiii.televipnext.features.ai.ui.");

        assertFalse("Deleted AiFeatureBootstrap must not be reintroduced",
                new File("src/main/java/com/magiii/televipnext/features/ai/core/AiFeatureBootstrap.java").exists()
                        || new File("app/src/main/java/com/magiii/televipnext/features/ai/core/AiFeatureBootstrap.java").exists());
        assertFalse("Deleted AiWebSearchClient must not be reintroduced",
                new File("src/main/java/com/magiii/televipnext/features/ai/tools/AiWebSearchClient.java").exists()
                        || new File("app/src/main/java/com/magiii/televipnext/features/ai/tools/AiWebSearchClient.java").exists());
    }

    private static void assertNoPackageImport(String relativeDir, String forbiddenImportPrefix) throws Exception {
        File dir = resolveRepoFile(relativeDir);
        List<File> files = new ArrayList<>();
        collectJavaFiles(dir, files);
        assertFalse("Expected Java files under " + relativeDir, files.isEmpty());
        for (File f : files) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            assertFalse("Layering violation in " + f.getName() + ": forbidden import " + forbiddenImportPrefix,
                    src.contains(forbiddenImportPrefix));
        }
    }

    private static void assertCleanId(String context, String id) {
        assertNotNull("Null ID for " + context, id);
        assertFalse("Blank ID for " + context, id.isEmpty());
        for (String suffix : FORBIDDEN_ID_SUFFIXES) {
            if ("TriggerTitle".equals(id) || "CustomTitle".equals(id)) continue;
            assertFalse(
                    "Forbidden internal UI suffix '" + suffix + "' leaked in " + context + " -> " + id,
                    id.endsWith(suffix) && !id.equals(suffix));
        }
    }

    private static File resolveRepoFile(String relativeFromApp) {
        File direct = new File(relativeFromApp);
        File fromRoot = new File("app/" + relativeFromApp);
        File resolved = direct.exists() ? direct : fromRoot;
        assertTrue("Could not find " + relativeFromApp, resolved.exists());
        return resolved;
    }

    private static void collectJavaFiles(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File c : children) {
            if (c.isDirectory()) collectJavaFiles(c, out);
            else if (c.getName().endsWith(".java")) out.add(c);
        }
    }

    private static Map<String, String> loadJsonFile(File f) throws Exception {
        String raw = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        Map<String, String> out = new HashMap<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(raw);
        while (m.find()) {
            out.put(m.group(1), m.group(2).replace("\\\"", "\"").replace("\\n", "\n"));
        }
        assertTrue(f.getName() + " parsed too few keys: " + out.size(), out.size() > 1000);
        return out;
    }
}
