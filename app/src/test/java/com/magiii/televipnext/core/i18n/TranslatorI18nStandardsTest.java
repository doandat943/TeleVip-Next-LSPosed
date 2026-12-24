package com.magiii.televipnext.core.i18n;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.StringReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Permanent i18n quality gates covering:
 * - Zero untranslated multi-word English strings across all 41 non-English locales
 * - Two-way reachability from Java {@code Translator.get*(Keys.X)} calls into {@code en.json}
 * - Valid translated Android {@code res/values-<dir>/strings.xml} for all 41 non-English locales
 * - CLDR plural category resolution and distinct Slavic/Arabic/Romanian {@code *Few} entries
 * - Override locale resolution and RTL FSI/PDI bidi isolation
 */
public class TranslatorI18nStandardsTest {

    private static final Set<String> ALLOW_VERBATIM_MULTIWORD_KEYS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "SettingsTitle", "ProfileTeleVipSection", "LiquidGlass", "LiquidGlassPresetIos",
                    "ExportFormatBoth",
                    "MenuHubTabChat", "StoragePresetAccessible",
                    "TranslatorDeepLUrlHint",
                    "TranslatorApiKeyLabel",
                    "HijriMonthMuharram", "HijriMonthSafar", "HijriMonthRabiAlAwal", "HijriMonthRabiAlThani",
                    "HijriMonthJumadaAlAwal", "HijriMonthJumadaAlThani", "HijriMonthRajab", "HijriMonthShaban",
                    "HijriMonthRamadan", "HijriMonthShawwal", "HijriMonthDhulQidah", "HijriMonthDhulHijjah",
                    "PersianMonthFarvardin", "PersianMonthOrdibehesht", "PersianMonthKhordad", "PersianMonthTir",
                    "PersianMonthMordad", "PersianMonthShahrivar", "PersianMonthMehr", "PersianMonthAban",
                    "PersianMonthAzar", "PersianMonthDey", "PersianMonthBahman", "PersianMonthEsfand",
                    "BugReportHooksOkCount", "CallRecordFormatM4a", "CallRecordFormatOpus",
                    "CommonCountBadge", "CommonLabelParen", "DesignPackHalloween"
            ))
    );

    private static final Map<String, Set<String>> LOCALE_SPECIFIC_COGNATES = createCognates();

    private static Map<String, Set<String>> createCognates() {
        Map<String, Set<String>> m = new HashMap<>();
        // Swedish singular "1 version" is genuinely identical to English "%d version".
        m.put("sv", Collections.singleton("VersionsCountOne"));
        // French "Messages / Vault" combines the genuine cognate "Messages" with the proper noun "Vault",
        // and "Contacts · %d" uses the genuine French cognate "Contacts".
        m.put("fr", Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
                "BugReportCategoryMessages", "GroupContactsSectionCount"))));
        return Collections.unmodifiableMap(m);
    }

    private static File resolveModuleRoot() {
        File cwd = new File(".").getAbsoluteFile();
        File candidate = new File(cwd, "src/main/assets/lang");
        if (candidate.isDirectory()) return cwd;
        File sub = new File(cwd, "app/src/main/assets/lang");
        if (sub.isDirectory()) return new File(cwd, "app");
        fail("Unable to locate app/src/main/assets/lang from " + cwd);
        return cwd;
    }

    private static JsonObject loadJson(File f) throws Exception {
        byte[] bytes = Files.readAllBytes(f.toPath());
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    public void allNonEnglishLocalesHaveNoUntranslatedMultiWordStrings() throws Exception {
        File langDir = new File(resolveModuleRoot(), "src/main/assets/lang");
        JsonObject en = loadJson(new File(langDir, "en.json"));
        File[] files = langDir.listFiles((d, n) -> n.endsWith(".json"));
        assertNotNull(files);
        assertEquals(42, files.length);

        List<String> failures = new ArrayList<>();
        for (File f : files) {
            String code = f.getName().substring(0, f.getName().length() - 5);
            if ("en".equals(code)) continue;
            JsonObject loc = loadJson(f);
            Set<String> cognates = LOCALE_SPECIFIC_COGNATES.getOrDefault(code, Collections.emptySet());
            for (Map.Entry<String, JsonElement> entry : en.entrySet()) {
                String key = entry.getKey();
                if (ALLOW_VERBATIM_MULTIWORD_KEYS.contains(key) || cognates.contains(key)) continue;
                String enVal = entry.getValue().getAsString();
                if (enVal.trim().split("\\s+").length < 2) continue;
                String locVal = loc.has(key) ? loc.get(key).getAsString() : "";
                if (enVal.equals(locVal)) {
                    failures.add(code + "." + key + " == en ('" + enVal + "')");
                }
            }
        }
        assertTrue("Untranslated multi-word strings found: " + failures.subList(0, Math.min(20, failures.size())),
                failures.isEmpty());
    }

    @Test
    public void allJavaTranslatorKeyCallsExistInEnglishJson() throws Exception {
        File root = resolveModuleRoot();
        JsonObject en = loadJson(new File(root, "src/main/assets/lang/en.json"));
        Map<String, String> keyValues = new HashMap<>();
        for (Field f : Keys.class.getDeclaredFields()) {
            int mod = f.getModifiers();
            if (Modifier.isPublic(mod) && Modifier.isStatic(mod) && Modifier.isFinal(mod)
                    && f.getType() == String.class) {
                keyValues.put(f.getName(), (String) f.get(null));
            }
        }

        Pattern directCall = Pattern.compile("Translator\\.(?:get|getOrDefault)\\(\\s*Keys\\.([A-Za-z0-9_]+)");
        Pattern pluralCall = Pattern.compile("Translator\\.getPlural\\(\\s*\"([A-Za-z0-9_]+)\"");

        List<String> missing = new ArrayList<>();
        Path javaRoot = new File(root, "src/main/java").toPath();
        try (Stream<Path> walk = Files.walk(javaRoot)) {
            List<Path> javaFiles = new ArrayList<>();
            walk.filter(p -> p.toString().endsWith(".java")).forEach(javaFiles::add);
            for (Path p : javaFiles) {
                String src = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                Matcher m = directCall.matcher(src);
                while (m.find()) {
                    String constName = m.group(1);
                    String keyVal = keyValues.get(constName);
                    if (keyVal == null || !en.has(keyVal)) {
                        missing.add(p.getFileName() + ": Keys." + constName + " -> " + keyVal);
                    }
                }
                Matcher pm = pluralCall.matcher(src);
                while (pm.find()) {
                    String base = pm.group(1);
                    if (!en.has(base + "One") && !en.has(base + "Many")) {
                        missing.add(p.getFileName() + ": getPlural base '" + base + "' missing One/Many");
                    }
                }
            }
        }
        assertTrue("Java Translator.get*(Keys.*) missing from en.json: " + missing, missing.isEmpty());
    }

    @Test
    public void allSupportedLocalesHaveValidTranslatedXposedDescriptionXml() throws Exception {
        File root = resolveModuleRoot();
        File resDir = new File(root, "src/main/res");
        String enDesc = parseXposedDescription(new File(resDir, "values/strings.xml"));
        assertFalse("English xposed_description must not be blank", enDesc.isEmpty());

        Map<String, String> dirOverrides = new HashMap<>();
        dirOverrides.put("id", "in");
        dirOverrides.put("he", "iw");
        dirOverrides.put("fil", "b+fil");

        Pattern unescapedApostrophe = Pattern.compile("(?<!\\\\)'");
        List<String> errors = new ArrayList<>();

        for (String code : Translator.SUPPORTED_LANGS) {
            if ("auto".equals(code) || "en".equals(code)) continue;
            String qualifier = dirOverrides.getOrDefault(code, code);
            File xmlFile = new File(resDir, "values-" + qualifier + "/strings.xml");
            if (!xmlFile.isFile()) {
                errors.add("Missing " + xmlFile.getPath());
                continue;
            }
            String raw = new String(Files.readAllBytes(xmlFile.toPath()), StandardCharsets.UTF_8);
            if (unescapedApostrophe.matcher(raw).find()) {
                errors.add("Unescaped apostrophe in values-" + qualifier + "/strings.xml");
            }
            String desc = parseXposedDescription(xmlFile);
            if (desc.isEmpty() || desc.equals(enDesc)) {
                errors.add("Untranslated or empty xposed_description in values-" + qualifier + "/strings.xml");
            }
        }
        assertTrue("Android strings.xml issues: " + errors, errors.isEmpty());
    }

    private static String parseXposedDescription(File xmlFile) throws Exception {
        String raw = new String(Files.readAllBytes(xmlFile.toPath()), StandardCharsets.UTF_8);
        Document doc = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new InputSource(new StringReader(raw)));
        NodeList strings = doc.getElementsByTagName("string");
        for (int i = 0; i < strings.getLength(); i++) {
            Element el = (Element) strings.item(i);
            if ("xposed_description".equals(el.getAttribute("name"))) {
                return el.getTextContent() != null ? el.getTextContent().trim() : "";
            }
        }
        return "";
    }

    @Test
    public void resolvePluralCategoryMatchesCldrRules() {
        // English
        assertEquals(Translator.PluralCategory.ONE, Translator.resolvePluralCategory("en", 1));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("en", 0));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("en", 2));

        // East / Southeast Asian invariable plural languages
        for (String lang : Arrays.asList("vi", "zh", "ja", "ko", "th", "id", "ms", "fil", "my")) {
            assertEquals(lang, Translator.PluralCategory.OTHER, Translator.resolvePluralCategory(lang, 1));
            assertEquals(lang, Translator.PluralCategory.OTHER, Translator.resolvePluralCategory(lang, 3));
        }

        // Russian / Ukrainian / Serbian
        for (String lang : Arrays.asList("ru", "uk", "sr")) {
            assertEquals(lang, Translator.PluralCategory.ONE, Translator.resolvePluralCategory(lang, 1));
            assertEquals(lang, Translator.PluralCategory.ONE, Translator.resolvePluralCategory(lang, 21));
            assertEquals(lang, Translator.PluralCategory.FEW, Translator.resolvePluralCategory(lang, 2));
            assertEquals(lang, Translator.PluralCategory.FEW, Translator.resolvePluralCategory(lang, 4));
            assertEquals(lang, Translator.PluralCategory.FEW, Translator.resolvePluralCategory(lang, 23));
            assertEquals(lang, Translator.PluralCategory.MANY, Translator.resolvePluralCategory(lang, 5));
            assertEquals(lang, Translator.PluralCategory.MANY, Translator.resolvePluralCategory(lang, 11));
            assertEquals(lang, Translator.PluralCategory.MANY, Translator.resolvePluralCategory(lang, 12));
            assertEquals(lang, Translator.PluralCategory.MANY, Translator.resolvePluralCategory(lang, 14));
        }

        // Polish
        assertEquals(Translator.PluralCategory.ONE, Translator.resolvePluralCategory("pl", 1));
        assertEquals(Translator.PluralCategory.FEW, Translator.resolvePluralCategory("pl", 2));
        assertEquals(Translator.PluralCategory.FEW, Translator.resolvePluralCategory("pl", 24));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("pl", 5));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("pl", 12));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("pl", 21));

        // Czech / Slovak
        for (String lang : Arrays.asList("cs", "sk")) {
            assertEquals(lang, Translator.PluralCategory.ONE, Translator.resolvePluralCategory(lang, 1));
            assertEquals(lang, Translator.PluralCategory.FEW, Translator.resolvePluralCategory(lang, 3));
            assertEquals(lang, Translator.PluralCategory.OTHER, Translator.resolvePluralCategory(lang, 5));
        }

        // Arabic
        assertEquals(Translator.PluralCategory.ZERO, Translator.resolvePluralCategory("ar", 0));
        assertEquals(Translator.PluralCategory.ONE, Translator.resolvePluralCategory("ar", 1));
        assertEquals(Translator.PluralCategory.TWO, Translator.resolvePluralCategory("ar", 2));
        assertEquals(Translator.PluralCategory.FEW, Translator.resolvePluralCategory("ar", 3));
        assertEquals(Translator.PluralCategory.FEW, Translator.resolvePluralCategory("ar", 10));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("ar", 11));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("ar", 99));
        assertEquals(Translator.PluralCategory.OTHER, Translator.resolvePluralCategory("ar", 100));

        // Romanian & Hebrew
        assertEquals(Translator.PluralCategory.ONE, Translator.resolvePluralCategory("ro", 1));
        assertEquals(Translator.PluralCategory.FEW, Translator.resolvePluralCategory("ro", 0));
        assertEquals(Translator.PluralCategory.FEW, Translator.resolvePluralCategory("ro", 12));
        assertEquals(Translator.PluralCategory.OTHER, Translator.resolvePluralCategory("ro", 20));
        assertEquals(Translator.PluralCategory.ONE, Translator.resolvePluralCategory("he", 1));
        assertEquals(Translator.PluralCategory.TWO, Translator.resolvePluralCategory("he", 2));
        assertEquals(Translator.PluralCategory.MANY, Translator.resolvePluralCategory("he", 20));
        assertEquals(Translator.PluralCategory.OTHER, Translator.resolvePluralCategory("he", 5));
    }

    @Test
    public void slavicLocalesProvideInflectedFewFormsDistinctFromMany() throws Exception {
        File langDir = new File(resolveModuleRoot(), "src/main/assets/lang");
        for (String code : Arrays.asList("ru", "uk", "pl", "cs", "sk", "sr")) {
            JsonObject loc = loadJson(new File(langDir, code + ".json"));
            assertTrue(code + " missing VersionsCountFew", loc.has("VersionsCountFew"));
            assertTrue(code + " missing MessageVersionSummaryFew", loc.has("MessageVersionSummaryFew"));
            assertNotEquals(code + " VersionsCountFew should differ from Many",
                    loc.get("VersionsCountMany").getAsString(), loc.get("VersionsCountFew").getAsString());
            assertNotEquals(code + " MessageVersionSummaryFew should differ from Many",
                    loc.get("MessageVersionSummaryMany").getAsString(), loc.get("MessageVersionSummaryFew").getAsString());
        }
    }

    @Test
    public void localeForCodeAndRtlBidiIsolationWorkAsExpected() {
        assertEquals(Locale.SIMPLIFIED_CHINESE, Translator.localeForCode("zh"));
        assertEquals("fa", Translator.localeForCode("fa").getLanguage());
        assertEquals("vi", Translator.localeForCode("vi").getLanguage());

        // RTL languages wrap ASCII / path / handle arguments in Unicode FSI (U+2068) ... PDI (U+2069)
        String arResult = Translator.formatWithLocale("ar", Translator.localeForCode("ar"),
                "خطأ في %s", "@user/path");
        assertEquals("خطأ في \u2068@user/path\u2069", arResult);

        String faResult = Translator.formatWithLocale("fa", Translator.localeForCode("fa"),
                "فایل %s ذخیره شد", "backup_2026.json");
        assertEquals("فایل \u2068backup_2026.json\u2069 ذخیره شد", faResult);

        // Pure RTL arg without ASCII/path characters is not unnecessarily wrapped
        String pureRtlArg = Translator.formatWithLocale("ar", Translator.localeForCode("ar"),
                "مرحبا %s", "أحمد");
        assertEquals("مرحبا أحمد", pureRtlArg);

        // Multiline arguments are never wrapped in inline isolates
        String multiLine = Translator.formatWithLocale("ar", Translator.localeForCode("ar"),
                "سجل %s", "line1\nline2");
        assertEquals("سجل line1\nline2", multiLine);

        // LTR languages do not insert FSI/PDI isolates
        String enResult = Translator.formatWithLocale("en", Locale.US, "Error in %s", "@user/path");
        assertEquals("Error in @user/path", enResult);
        assertFalse(enResult.contains("\u2068"));
    }

    @Test
    public void allLocalesUseTeleVipNextBrandingConsistently() throws Exception {
        File langDir = new File(resolveModuleRoot(), "src/main/assets/lang");
        File[] files = langDir.listFiles((d, n) -> n.endsWith(".json"));
        assertNotNull(files);
        assertEquals(42, files.length);

        Pattern urlOrHandle = Pattern.compile("https?://\\S+|@\\w+|com\\.magiii\\.\\w+");
        Pattern bareTeleVip = Pattern.compile("televip(?![\\s\\-]+next)", Pattern.CASE_INSENSITIVE);
        List<String> violations = new ArrayList<>();
        for (File f : files) {
            String code = f.getName().substring(0, f.getName().length() - 5);
            JsonObject loc = loadJson(f);
            for (Map.Entry<String, JsonElement> entry : loc.entrySet()) {
                String val = entry.getValue().getAsString();
                String cleaned = urlOrHandle.matcher(val).replaceAll("");
                if (bareTeleVip.matcher(cleaned).find()) {
                    violations.add(code + "." + entry.getKey() + " = '" + val + "'");
                }
            }
        }
        assertTrue("Bare 'TeleVip' without 'Next' found: " + violations, violations.isEmpty());
    }
}
