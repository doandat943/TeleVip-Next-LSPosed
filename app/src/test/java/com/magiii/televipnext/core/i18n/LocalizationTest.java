package com.magiii.televipnext.core.i18n;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalizationTest {

    private static final Pattern FORMAT_PLACEHOLDER =
            Pattern.compile("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[sdif]");

    private static File resolveLangDir() {
        File direct = new File("src/main/assets/lang");
        if (direct.isDirectory()) return direct;
        File fromRoot = new File("app/src/main/assets/lang");
        if (fromRoot.isDirectory()) return fromRoot;
        throw new AssertionError("Could not locate assets/lang directory");
    }

    private static File resolveCreditsFile() {
        File direct = new File("src/main/assets/credits.json");
        if (direct.isFile()) return direct;
        File fromRoot = new File("app/src/main/assets/credits.json");
        if (fromRoot.isFile()) return fromRoot;
        throw new AssertionError("Could not locate assets/credits.json file");
    }

    private static JsonObject readJson(File file) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static List<String> readKeysInFileOrder(File file) throws Exception {
        List<String> keys = new ArrayList<>();
        try (JsonReader reader = new JsonReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                keys.add(reader.nextName());
                reader.skipValue();
            }
            reader.endObject();
        }
        return keys;
    }

    private static List<String> extractPlaceholders(String value) {
        List<String> nonPositional = new ArrayList<>();
        List<String> positional = new ArrayList<>();
        Matcher m = FORMAT_PLACEHOLDER.matcher(value);
        while (m.find()) {
            String ph = m.group();
            if (ph.indexOf('$') >= 0) {
                positional.add(ph);
            } else {
                nonPositional.add(ph);
            }
        }
        Collections.sort(positional);
        List<String> ordered = new ArrayList<>(nonPositional.size() + positional.size());
        ordered.addAll(nonPositional);
        ordered.addAll(positional);
        return ordered;
    }

    @Test
    public void allSupportedLanguagesMatchEnglishKeysAndPlaceholders() throws Exception {
        File langDir = resolveLangDir();
        JsonObject enJson = readJson(new File(langDir, "en.json"));
        Set<String> enKeys = enJson.keySet();
        assertFalse("en.json must not be empty", enKeys.isEmpty());

        Set<String> supportedCodes = new HashSet<>();
        for (String code : Translator.SUPPORTED_LANGS) {
            if (!Translator.LANG_AUTO.equals(code)) {
                supportedCodes.add(code);
                File f = new File(langDir, code + ".json");
                assertTrue("Missing language asset: " + f.getName(), f.isFile());
            }
        }

        File[] files = langDir.listFiles((dir, name) -> name.endsWith(".json"));
        assertTrue("Expected language JSON files", files != null && files.length > 0);
        Arrays.sort(files);

        for (File file : files) {
            String code = file.getName().substring(0, file.getName().length() - ".json".length());
            assertTrue("Asset file not listed in SUPPORTED_LANGS: " + file.getName(),
                    supportedCodes.contains(code));

            List<String> actualOrder = readKeysInFileOrder(file);
            List<String> sortedOrder = new ArrayList<>(actualOrder);
            Collections.sort(sortedOrder);
            assertEquals(file.getName() + " keys must be sorted alphabetically", sortedOrder, actualOrder);

            JsonObject obj = readJson(file);
            Set<String> keys = obj.keySet();

            Set<String> missing = new HashSet<>(enKeys);
            missing.removeAll(keys);
            assertTrue(file.getName() + " missing keys: " + missing, missing.isEmpty());

            Set<String> extra = new HashSet<>(keys);
            extra.removeAll(enKeys);
            assertTrue(file.getName() + " extra keys: " + extra, extra.isEmpty());

            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                String key = entry.getKey();
                assertTrue(file.getName() + " key '" + key + "' must be a string primitive",
                        entry.getValue().isJsonPrimitive() && entry.getValue().getAsJsonPrimitive().isString());
                String val = entry.getValue().getAsString();
                assertFalse(file.getName() + " key '" + key + "' must not be blank", val.trim().isEmpty());

                String enVal = enJson.get(key).getAsString();
                if (!enVal.startsWith(" ")) {
                    assertFalse(file.getName() + " key '" + key + "' must not start with a space",
                            val.startsWith(" "));
                }
                if ("KeepDisappearingMedia".equals(key)) {
                    assertFalse(file.getName() + " key '" + key + "' must not end with a period",
                            val.endsWith("."));
                }

                assertEquals(file.getName() + " format placeholder mismatch for '" + key + "'",
                        extractPlaceholders(enVal),
                        extractPlaceholders(val));
            }
        }
    }

    @Test
    public void normalizeLangCodeDisplayNamesAndRtlSupportAllLanguages() {
        assertTrue(Translator.SUPPORTED_LANGS.length >= 7);
        Set<String> supportedSet = new HashSet<>();
        for (String code : Translator.SUPPORTED_LANGS) {
            if (Translator.LANG_AUTO.equals(code)) continue;
            supportedSet.add(code);
            String displayName = Translator.getLanguageDisplayName(code);
            assertFalse("Blank display name for " + code, displayName == null || displayName.trim().isEmpty());
            assertFalse("Fallback to LanguageAuto key for " + code, Keys.LanguageAuto.equals(displayName));
        }

        if (supportedSet.contains("id")) {
            assertEquals("id", Translator.normalizeLangCode("in"));
            assertEquals("id", Translator.normalizeLangCode("IN"));
            assertEquals("id", Translator.normalizeLangCode("id"));
            assertEquals("Bahasa Indonesia", Translator.getLanguageDisplayName("id"));
        }
        if (supportedSet.contains("he")) {
            assertEquals("he", Translator.normalizeLangCode("iw"));
            assertEquals("he", Translator.normalizeLangCode("IW"));
            assertEquals("he", Translator.normalizeLangCode("he"));
        }
        if (supportedSet.contains("fil")) {
            assertEquals("fil", Translator.normalizeLangCode("tl"));
            assertEquals("fil", Translator.normalizeLangCode("TL"));
            assertEquals("fil", Translator.normalizeLangCode("fil"));
        }
        if (supportedSet.contains("ru")) {
            assertEquals("ru", Translator.normalizeLangCode("ru"));
            assertEquals("ru", Translator.normalizeLangCode("RU"));
            assertEquals("\u0420\u0443\u0441\u0441\u043a\u0438\u0439", Translator.getLanguageDisplayName("ru"));
        }
        assertEquals(Translator.LANG_AUTO, Translator.normalizeLangCode("unknown"));
        assertEquals(Translator.LANG_AUTO, Translator.normalizeLangCode(null));

        assertTrue(Translator.isRtlLang("ar"));
        assertTrue(Translator.isRtlLang("fa"));
        assertTrue(Translator.isRtlLang("he"));
        assertTrue(Translator.isRtlLang("ur"));
        assertFalse(Translator.isRtlLang("en"));
        assertFalse(Translator.isRtlLang("id"));
        assertFalse(Translator.isRtlLang("ru"));
        assertFalse(Translator.isRtlLang("vi"));
    }

    @Test
    public void creditsJsonHasValidMetadataNonClickableSpecialThanksAndValidKeys() throws Exception {
        JsonObject enJson = readJson(new File(resolveLangDir(), "en.json"));
        JsonObject credits = readJson(resolveCreditsFile());

        assertTrue(credits.has("sections") && credits.get("sections").isJsonArray());
        com.google.gson.JsonArray sections = credits.getAsJsonArray("sections");
        JsonObject linksSection = null;
        for (JsonElement secEl : sections) {
            JsonObject sec = secEl.getAsJsonObject();
            String titleKey = sec.get("titleKey").getAsString();
            assertFalse("Team & Authors section must be removed",
                    "CreditsAuthors".equals(titleKey));
            if ("CreditsLinks".equals(titleKey)) {
                linksSection = sec;
            }
        }
        assertTrue("CreditsLinks section must exist", linksSection != null);
        com.google.gson.JsonArray linkItems = linksSection.getAsJsonArray("items");
        JsonObject communityGroup = null;
        for (JsonElement el : linkItems) {
            JsonObject item = el.getAsJsonObject();
            if ("CreditsTelegramCommunity".equals(item.get("nameKey").getAsString())) {
                communityGroup = item;
                break;
            }
        }
        assertTrue("CreditsTelegramCommunity expandable group must exist", communityGroup != null);
        com.google.gson.JsonArray communityChildren = communityGroup.getAsJsonArray("children");
        assertEquals(3, communityChildren.size());
        assertEquals("@televipnext", communityChildren.get(0).getAsJsonObject().get("handle").getAsString());
        assertEquals("https://t.me/televipnext", communityChildren.get(0).getAsJsonObject().get("url").getAsString());
        assertEquals("@televipnext_chat", communityChildren.get(1).getAsJsonObject().get("handle").getAsString());
        assertEquals("https://t.me/televipnext_chat", communityChildren.get(1).getAsJsonObject().get("url").getAsString());
        assertEquals("@televipnext_assets", communityChildren.get(2).getAsJsonObject().get("handle").getAsString());
        assertEquals("https://t.me/televipnext_assets", communityChildren.get(2).getAsJsonObject().get("url").getAsString());

        assertTrue(credits.has("contributorMeta") && credits.get("contributorMeta").isJsonObject());
        JsonObject contributorMeta = credits.getAsJsonObject("contributorMeta");
        assertTrue(contributorMeta.has("mustafa1dev"));
        assertTrue(contributorMeta.has("doandat943"));
        assertTrue(contributorMeta.has("ronaldiputra09"));
        assertEquals("id", contributorMeta.getAsJsonObject("ronaldiputra09").get("lang").getAsString());
        assertTrue(contributorMeta.has("riolove1"));
        assertEquals("ja", contributorMeta.getAsJsonObject("riolove1").get("lang").getAsString());
        assertTrue(contributorMeta.has("imshiratama"));
        assertEquals("CreditsContributorRole", contributorMeta.getAsJsonObject("imshiratama").get("roleKey").getAsString());
        assertTrue(contributorMeta.has("autokick"));
        assertEquals("CreditsContributorRole", contributorMeta.getAsJsonObject("autokick").get("roleKey").getAsString());
        assertTrue(contributorMeta.has("revealedsouleven"));
        assertEquals("CreditsContributorRole", contributorMeta.getAsJsonObject("revealedsouleven").get("roleKey").getAsString());

        assertTrue(credits.has("specialThanks") && credits.get("specialThanks").isJsonArray());
        com.google.gson.JsonArray specialThanks = credits.getAsJsonArray("specialThanks");
        assertEquals(18, specialThanks.size());
        Map<String, JsonObject> byName = new java.util.LinkedHashMap<>();
        for (JsonElement el : specialThanks) {
            JsonObject obj = el.getAsJsonObject();
            assertFalse("specialThanks entry must not define url", obj.has("url"));
            assertFalse("specialThanks entry must not define handle", obj.has("handle"));
            assertTrue("specialThanks entry must define non-blank name",
                    obj.has("name") && !obj.get("name").getAsString().trim().isEmpty());
            assertTrue("specialThanks entry must define roleKey or lang",
                    obj.has("roleKey") || obj.has("lang"));
            String name = obj.get("name").getAsString();
            assertFalse("Duplicate specialThanks entry: " + name, byName.containsKey(name));
            byName.put(name, obj);
        }
        assertTrue(byName.containsKey("Georgi Zahariev"));
        assertEquals("bg", byName.get("Georgi Zahariev").get("lang").getAsString());

        String[] helperNames = {"Crowdboy Web", "Takahashi Moriyasu", "turlinet"};
        for (String name : helperNames) {
            assertTrue("Missing CreditsHelper entry: " + name, byName.containsKey(name));
            assertEquals("Unexpected roleKey for " + name,
                    "CreditsHelper", byName.get(name).get("roleKey").getAsString());
        }

        String[] testerNames = {"CarlosR7", "zolowod"};
        for (String name : testerNames) {
            assertTrue("Missing CreditsTester entry: " + name, byName.containsKey(name));
            assertEquals("Unexpected roleKey for " + name,
                    "CreditsTester", byName.get(name).get("roleKey").getAsString());
        }

        String[] ideaNames = {
                "\u5c0f\u56e1\u56e1",
                "Alireza Parsi",
                "\u5996\u88cf\u5996\u6c23\u7684 \u5996",
                "Tse",
                "Ho\u00e0ng.MD",
                "Near_link",
                "memexploit",
                "uu",
                "youngvx1",
                "Gone",
                "\u98d4 \u8f7b",
                "markant"
        };
        for (String name : ideaNames) {
            assertTrue("Missing CreditsIdeas entry: " + name, byName.containsKey(name));
            assertEquals("Unexpected roleKey for " + name,
                    "CreditsIdeas", byName.get(name).get("roleKey").getAsString());
        }

        assertReferencedKeysExist(credits, enJson);
    }

    @Test
    public void allEnglishKeysAreReachableFromKeysOrCredits() throws Exception {
        JsonObject enJson = readJson(new File(resolveLangDir(), "en.json"));
        JsonObject credits = readJson(resolveCreditsFile());

        Set<String> allowed = new HashSet<>();
        for (Field f : Keys.class.getDeclaredFields()) {
            int mod = f.getModifiers();
            if (Modifier.isPublic(mod) && Modifier.isStatic(mod) && Modifier.isFinal(mod)
                    && f.getType() == String.class) {
                String val = (String) f.get(null);
                if (val != null) {
                    allowed.add(val);
                    allowed.add(val + "Desc");
                }
            }
        }
        collectReferencedCreditKeys(credits, allowed);

        Set<String> orphaned = new TreeSet<>(enJson.keySet());
        orphaned.removeAll(allowed);
        assertTrue("Orphaned keys in en.json not reachable via Keys.java, <Key>Desc, or credits.json: " + orphaned,
                orphaned.isEmpty());
    }

    private static void collectReferencedCreditKeys(JsonElement el, Set<String> out) {
        if (el == null) return;
        if (el.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : el.getAsJsonObject().entrySet()) {
                String k = entry.getKey();
                if (("taglineKey".equals(k) || "titleKey".equals(k) || "nameKey".equals(k) || "roleKey".equals(k))
                        && entry.getValue().isJsonPrimitive()) {
                    out.add(entry.getValue().getAsString());
                } else {
                    collectReferencedCreditKeys(entry.getValue(), out);
                }
            }
        } else if (el.isJsonArray()) {
            for (JsonElement child : el.getAsJsonArray()) {
                collectReferencedCreditKeys(child, out);
            }
        }
    }

    private static void assertReferencedKeysExist(JsonElement el, JsonObject enJson) {
        Set<String> refs = new TreeSet<>();
        collectReferencedCreditKeys(el, refs);
        for (String refKey : refs) {
            assertTrue("credits.json references missing key in en.json: " + refKey, enJson.has(refKey));
        }
    }
}
