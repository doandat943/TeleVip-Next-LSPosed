package com.magiii.televipnext.core.utils;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.i18n.Translator;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class JsonAssetReaderTest {

    private static File resolveAssetsDir() {
        File direct = new File("src/main/assets");
        if (direct.isDirectory()) return direct;
        File fromRoot = new File("app/src/main/assets");
        if (fromRoot.isDirectory()) return fromRoot;
        throw new AssertionError("Could not locate src/main/assets directory");
    }

    @Test
    public void readsAllBundledLangsAndCreditsEvenWhenModulePathIsDeletedOrNull() throws Exception {
        String prevModulePath = Utils.modulePath;
        try {
            // Simulate Android 11-15 stale APK path after hot update (directory deleted by PackageManager
            // and PackageManager visibility blocked inside Telegram).
            Utils.modulePath = "/data/app/~~deleted_stale_dir~~/com.magiii.televipnext-dead/base.apk";
            JsonAssetReader.clearCacheForTests();

            List<String> langFiles = JsonAssetReader.listFiles("assets/lang/", ".json");
            int expectedLangCount = Translator.SUPPORTED_LANGS.length - 1; // exclude "auto"
            assertEquals("All supported language JSON files must be bundled in DEX",
                    expectedLangCount, langFiles.size());

            File assetsDir = resolveAssetsDir();
            String expectedEnRaw = new String(
                    Files.readAllBytes(new File(assetsDir, "lang/en.json").toPath()),
                    StandardCharsets.UTF_8);
            JsonObject enObj = JsonParser.parseString(expectedEnRaw).getAsJsonObject();

            long rawDiskLangBytes = 0L;
            long bundledLangBytes = 0L;
            Set<String> langSet = new HashSet<>(langFiles);
            for (String code : Translator.SUPPORTED_LANGS) {
                if (Translator.LANG_AUTO.equals(code)) continue;
                String fileName = code + ".json";
                assertTrue("Missing bundled lang: " + fileName, langSet.contains(fileName));
                byte[] diskBytes = Files.readAllBytes(new File(assetsDir, "lang/" + fileName).toPath());
                rawDiskLangBytes += diskBytes.length;
                String expected = new String(diskBytes, StandardCharsets.UTF_8);
                JsonObject expectedObj = JsonParser.parseString(expected).getAsJsonObject();

                String actual = JsonAssetReader.readRaw("assets/lang/" + fileName, true);
                assertNotNull("Bundled read returned null for " + fileName, actual);
                bundledLangBytes += actual.getBytes(StandardCharsets.UTF_8).length;
                JsonObject actualObj = JsonParser.parseString(actual).getAsJsonObject();

                if ("en".equals(code)) {
                    assertEquals("Bundled en.json must retain all keys/values", expectedObj, actualObj);
                } else {
                    for (Map.Entry<String, JsonElement> entry : actualObj.entrySet()) {
                        String key = entry.getKey();
                        assertTrue(fileName + " unexpected key: " + key, expectedObj.has(key));
                        assertEquals(fileName + " mismatch for key: " + key, expectedObj.get(key), entry.getValue());
                        assertTrue(fileName + " key identical to en.json should be deduplicated: " + key,
                                !enObj.has(key) || !enObj.get(key).equals(entry.getValue()));
                    }
                    for (Map.Entry<String, JsonElement> entry : expectedObj.entrySet()) {
                        String key = entry.getKey();
                        JsonElement resolved = actualObj.has(key) ? actualObj.get(key) : enObj.get(key);
                        assertEquals(fileName + " runtime fallback resolution mismatch for " + key,
                                entry.getValue(), resolved);
                    }
                }
            }

            assertTrue("Compacted & deduplicated lang bundle should be <55% of raw disk bytes ("
                            + bundledLangBytes + " vs " + rawDiskLangBytes + ")",
                    bundledLangBytes < (rawDiskLangBytes * 55L) / 100L);

            // Also verify credits.json & leading-slash normalization with modulePath == null
            Utils.modulePath = null;
            JsonAssetReader.clearCacheForTests();
            String expectedCredits = new String(
                    Files.readAllBytes(new File(assetsDir, "credits.json").toPath()),
                    StandardCharsets.UTF_8);
            JsonObject expectedCreditsObj = JsonParser.parseString(expectedCredits).getAsJsonObject();
            String actualCredits = JsonAssetReader.readRaw("/assets/credits.json", true);
            assertNotNull(actualCredits);
            assertEquals(expectedCreditsObj, JsonParser.parseString(actualCredits).getAsJsonObject());
            assertNotNull(JsonAssetReader.readRaw("/assets/lang/en.json", true));
        } finally {
            Utils.modulePath = prevModulePath;
            JsonAssetReader.clearCacheForTests();
        }
    }

    @Test
    public void handlesMissingOrInvalidPathsCleanlyWithoutDiskAccess() {
        JsonAssetReader.clearCacheForTests();
        assertNull(JsonAssetReader.readRaw(null, false));
        assertNull(JsonAssetReader.readRaw("", false));
        assertNull(JsonAssetReader.readRaw("assets/does_not_exist.json", false));
        assertTrue(JsonAssetReader.listFiles(null, ".json").isEmpty());
        assertTrue(JsonAssetReader.listFiles("assets/lang", null).isEmpty());
        assertTrue(JsonAssetReader.listFiles("assets/unknown", ".json").isEmpty());
        assertEquals(
                JsonAssetReader.listFiles("assets/lang/", ".json"),
                JsonAssetReader.listFiles("/assets/lang", ".json"));
    }
}
