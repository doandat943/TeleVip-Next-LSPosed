package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.translator.TargetLanguageCatalog.Entry;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TargetLanguageCatalogTest {

    @Test
    public void dynamicCatalogCoversIsoLanguagesAndSplitsChineseScripts() {
        List<Entry> all = TargetLanguageCatalog.listAll(Locale.ENGLISH);
        assertTrue("Expected dynamic ISO catalog (>= 150 entries), got " + all.size(), all.size() >= 150);

        // Languages well beyond the old 20-language hardcoded table are present automatically
        for (String code : new String[]{"bg", "pl", "cs", "nl", "el", "sv", "he", "ro", "hu", "uk", "fil", "zh-CN", "zh-TW"}) {
            Entry e = TargetLanguageCatalog.findByCode(code, Locale.ENGLISH);
            assertNotNull("Expected catalog entry for " + code, e);
            assertFalse(e.nativeName.isEmpty());
            assertFalse(e.englishName.isEmpty());
        }

        // Legacy JVM ISO codes canonicalize cleanly without duplicating entries
        assertEquals("he", TargetLanguageCatalog.canonicalizeCode("iw"));
        assertEquals("id", TargetLanguageCatalog.canonicalizeCode("in"));
        assertEquals("yi", TargetLanguageCatalog.canonicalizeCode("ji"));
        assertEquals("ro", TargetLanguageCatalog.canonicalizeCode("mo"));
        assertEquals("zh-CN", TargetLanguageCatalog.canonicalizeCode("zh"));
        assertEquals("zh-CN", TargetLanguageCatalog.canonicalizeCode("zh_rCN"));
        assertEquals("zh-CN", TargetLanguageCatalog.canonicalizeCode("zh-Hans"));
        assertEquals("zh-TW", TargetLanguageCatalog.canonicalizeCode("zh-Hant"));
        assertEquals("pt-BR", TargetLanguageCatalog.canonicalizeCode("pt_br"));
        assertEquals("", TargetLanguageCatalog.canonicalizeCode("auto"));
        assertEquals("", TargetLanguageCatalog.canonicalizeCode("   "));
    }

    @Test
    public void searchMatchesCodeNativeEnglishUiLocaleDiacriticsAndCustomBcp47() {
        Locale viUi = Locale.forLanguageTag("vi");

        // Exact ISO code ranks first
        List<Entry> bgByCode = TargetLanguageCatalog.search("bg", viUi);
        assertFalse(bgByCode.isEmpty());
        assertEquals("bg", bgByCode.get(0).code);

        // English name finds Bulgarian even when UI is Vietnamese
        List<Entry> bgByEnglish = TargetLanguageCatalog.search("Bulgarian", viUi);
        assertFalse(bgByEnglish.isEmpty());
        assertEquals("bg", bgByEnglish.get(0).code);

        // Native Cyrillic name finds Bulgarian
        List<Entry> bgByNative = TargetLanguageCatalog.search("български", viUi);
        assertFalse(bgByNative.isEmpty());
        assertEquals("bg", bgByNative.get(0).code);

        // UI locale name (diacritic-insensitive) finds Polish ("Tiếng Ba Lan")
        List<Entry> plByViUi = TargetLanguageCatalog.search("ba lan", viUi);
        assertTrue(plByViUi.stream().anyMatch(e -> "pl".equals(e.code)));

        // Diacritic-insensitive search finds Vietnamese ("tieng viet")
        List<Entry> viByAscii = TargetLanguageCatalog.search("tieng viet", Locale.ENGLISH);
        assertTrue(viByAscii.stream().anyMatch(e -> "vi".equals(e.code)));

        // Valid custom regional BCP-47 tag ("pt-BR") is synthesized dynamically
        List<Entry> ptBr = TargetLanguageCatalog.search("pt-BR", Locale.ENGLISH);
        assertFalse(ptBr.isEmpty());
        assertEquals("pt-BR", ptBr.get(0).code);
        assertTrue(ptBr.get(0).englishName.contains("Portuguese"));

        // Invalid garbage tag is NOT synthesized
        assertNull(TargetLanguageCatalog.findByCode("zzz", Locale.ENGLISH));
        assertTrue(TargetLanguageCatalog.search("zzz-invalid-tag", Locale.ENGLISH).isEmpty());
    }

    @Test
    public void promptNamesAndDisplayLabelsWorkDynamicallyForOpenAiAndTranslatorConfig() {
        assertEquals("Vietnamese", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_OPENAI, "vi"));
        assertEquals("Bulgarian", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_OPENAI, "bg"));
        assertEquals("Polish", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_OPENAI, "pl"));
        assertEquals("Czech", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_OPENAI, "cs"));
        assertEquals("Dutch", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_OPENAI, "nl"));
        assertEquals("Simplified Chinese (zh-CN)", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_OPENAI, "zh"));
        assertEquals("Traditional Chinese (zh-TW)", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_OPENAI, "zh-TW"));

        assertEquals("Auto", TranslatorConfig.getTargetLangLabel("", "Auto"));
        assertEquals("Polski", TranslatorConfig.getTargetLangLabel("pl", "Auto"));
        assertEquals("Български", TranslatorConfig.getTargetLangLabel("bg", "Auto"));
    }

    @Test
    public void quickLangCodesAdaptToUserLocaleAndRecentsWithoutHardcodedBias() {
        // Fresh Bulgarian user gets Bulgarian + English only (no hardcoded vi/zh/ja/ko/ru bias)
        List<String> freshBg = TargetLanguageCatalog.resolveQuickLangCodes(
                Collections.emptyList(), "bg", "bg", "", "", 6);
        assertEquals(Arrays.asList("bg", "en"), freshBg);

        // Picking new languages promotes them via MRU and caps at maxCount
        List<String> mru = TargetLanguageCatalog.updateRecentList(
                Arrays.asList("de", "fr", "pl"), "bg", 6);
        assertEquals(Arrays.asList("bg", "de", "fr", "pl"), mru);

        List<String> withActive = TargetLanguageCatalog.resolveQuickLangCodes(
                mru, "bg", "en", "es", "uk", 6);
        assertEquals(Arrays.asList("uk", "bg", "de", "fr", "pl", "es"), withActive);

        // TranslatorConfig.State persists, copies, and normalizes recentTargetLangs
        State st = new State();
        st.recentTargetLangs = Arrays.asList("iw", "zh", "bg", "zh-CN", "pl", "cs", "nl", "el");
        String json = TranslatorConfig.serializeForStorage(st);
        State parsed = TranslatorConfig.parseFromStorageJson(json);
        assertNotNull(parsed);
        assertEquals(Arrays.asList("he", "zh-CN", "bg", "pl", "cs", "nl"), parsed.recentTargetLangs);
    }
}
