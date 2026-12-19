package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.ai.core.AiModelRef;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatTranslatePrefsTest {

    @Test
    public void parsesLegacyAutoAndLangEntriesCleanly() {
        Map<String, ChatTranslatePrefs.Entry> map = ChatTranslatePrefs.parseJson(
                "{\"12345\":{\"auto\":true,\"lang\":\"es\"},\"0:-100999\":{\"auto\":false,\"lang\":\"vi\"}}");
        assertEquals(2, map.size());

        ChatTranslatePrefs.Entry legacy = map.get("12345");
        assertNotNull(legacy);
        assertTrue(legacy.auto);
        assertEquals("es", legacy.lang);
        assertEquals("", legacy.inLang);
        assertEquals("", legacy.provider);
        assertNull(legacy.getAiModelRef());
        assertFalse(legacy.hasIncomingOrEngineOverride());

        ChatTranslatePrefs.Entry scoped = map.get("0:-100999");
        assertNotNull(scoped);
        assertFalse(scoped.auto);
        assertEquals("vi", scoped.lang);
    }

    @Test
    public void roundTripsFullPerChatOverrideWithProviderAndAiModel() {
        ChatTranslatePrefs.Entry entry = new ChatTranslatePrefs.Entry(
                true, "en", "vi", TranslatorConfig.PROVIDER_OPENAI, "prov_1", "gpt-5-mini");
        assertTrue(entry.hasIncomingOrEngineOverride());
        assertEquals(new AiModelRef("prov_1", "gpt-5-mini"), entry.getAiModelRef());

        LinkedHashMap<String, ChatTranslatePrefs.Entry> map = new LinkedHashMap<>();
        map.put("0:-100123", entry);
        String json = ChatTranslatePrefs.serializeJson(map);
        Map<String, ChatTranslatePrefs.Entry> parsed = ChatTranslatePrefs.parseJson(json);

        ChatTranslatePrefs.Entry out = parsed.get("0:-100123");
        assertNotNull(out);
        assertTrue(out.auto);
        assertEquals("en", out.lang);
        assertEquals("vi", out.inLang);
        assertEquals(TranslatorConfig.PROVIDER_OPENAI, out.provider);
        assertEquals(new AiModelRef("prov_1", "gpt-5-mini"), out.getAiModelRef());
    }

    @Test
    public void dropsInvalidProviderAndPartialAiRef() {
        ChatTranslatePrefs.Entry bad = new ChatTranslatePrefs.Entry(
                false, "", "ja", "nonexistent_engine", "prov_only", "");
        assertEquals("", bad.provider);
        assertNull(bad.getAiModelRef());
        assertEquals("ja", bad.inLang);
        assertFalse(bad.isEmpty());

        ChatTranslatePrefs.Entry empty = new ChatTranslatePrefs.Entry(false, "", "", "bad", "", "orphan_model");
        assertTrue(empty.isEmpty());
    }

    @Test
    public void roundTripsTelegramPerChatProviderOverride() {
        ChatTranslatePrefs.Entry entry = new ChatTranslatePrefs.Entry(
                false, "", "vi", TranslatorConfig.PROVIDER_TELEGRAM, "", "");
        assertTrue(entry.hasIncomingOrEngineOverride());
        assertEquals(TranslatorConfig.PROVIDER_TELEGRAM, entry.provider);

        LinkedHashMap<String, ChatTranslatePrefs.Entry> map = new LinkedHashMap<>();
        map.put("0:-100555", entry);
        Map<String, ChatTranslatePrefs.Entry> parsed = ChatTranslatePrefs.parseJson(ChatTranslatePrefs.serializeJson(map));

        ChatTranslatePrefs.Entry out = parsed.get("0:-100555");
        assertNotNull(out);
        assertEquals(TranslatorConfig.PROVIDER_TELEGRAM, out.provider);
        assertEquals("vi", out.inLang);
    }
}
