package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.translator.TranslatorConfig.State;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class VideoCaptionsTranslatorTest {

    static final class FakeSegment {
        CharSequence text;
        int[] words;

        FakeSegment(CharSequence text, int[] words) {
            this.text = text;
            this.words = words;
        }
    }

    @Before
    public void setUp() {
        VideoCaptionsTranslator.resetForTests();
        TranslatorConfig.resetForTests(new State());
    }

    @After
    public void tearDown() {
        VideoCaptionsTranslator.resetForTests();
        TranslatorConfig.resetForTests(new State());
    }

    @Test
    public void configFlagDefaultsOffAndParticipatesInEngineActiveAndJsonRoundTrip() {
        State st = new State();
        assertFalse(st.translateVideoCaptions);
        assertFalse(st.isEngineActive());

        st.translateVideoCaptions = true;
        assertTrue(st.isEngineActive());
        assertTrue(st.hasAnyActiveFeature());
        assertTrue(st.copy().translateVideoCaptions);

        String json = TranslatorConfig.serializeForStorage(st);
        State parsed = TranslatorConfig.parseFromStorageJson(json);
        assertNotNull(parsed);
        assertTrue(parsed.translateVideoCaptions);
    }

    @Test
    public void formatCaptionDisplayHandlesSingleBilingualAndIdenticalText() {
        assertEquals("Xin chào", VideoCaptionsTranslator.formatCaptionDisplay("Hello", "Xin chào", false));
        assertEquals("Hello\nXin chào", VideoCaptionsTranslator.formatCaptionDisplay("Hello", "Xin chào", true));
        assertEquals("Hello", VideoCaptionsTranslator.formatCaptionDisplay("Hello", "hello", true));
        assertEquals("Hello", VideoCaptionsTranslator.formatCaptionDisplay("Hello", "   ", false));
    }

    @Test
    public void shouldSkipBatchByLanguageMatchesTargetOrIgnoredLanguages() {
        State st = new State();
        st.ignoredLanguages.add("fr");

        assertTrue(VideoCaptionsTranslator.shouldSkipBatchByLanguage("vi-VN", "vi", st));
        assertTrue(VideoCaptionsTranslator.shouldSkipBatchByLanguage("fr", "vi", st));
        assertFalse(VideoCaptionsTranslator.shouldSkipBatchByLanguage("en", "vi", st));
        assertFalse(VideoCaptionsTranslator.shouldSkipBatchByLanguage("und", "vi", st));
        assertFalse(VideoCaptionsTranslator.shouldSkipBatchByLanguage("", "vi", st));
    }

    @Test
    public void failureCooldownSuppressesImmediateRetriesAndExpires() {
        String key = VideoCaptionsTranslator.buildCacheKey("vi", 1, "Hello world");
        assertFalse(VideoCaptionsTranslator.isCoolingDown(key, 1000L));
        VideoCaptionsTranslator.recordFailureCooldownForTests(key, 1000L + VideoCaptionsTranslator.FAILURE_COOLDOWN_MS);
        assertTrue(VideoCaptionsTranslator.isCoolingDown(key, 2000L));
        assertFalse(VideoCaptionsTranslator.isCoolingDown(key, 1000L + VideoCaptionsTranslator.FAILURE_COOLDOWN_MS));
    }

    @Test
    public void applyCachedAndRestorePreserveOriginalsAndClearKaraokeWords() throws Exception {
        Field fText = FakeSegment.class.getDeclaredField("text");
        Field fWords = FakeSegment.class.getDeclaredField("words");
        fText.setAccessible(true);
        fWords.setAccessible(true);

        int[] origWords = new int[]{0, 5, 100, 6, 11, 200};
        FakeSegment seg1 = new FakeSegment("Hello world", origWords);
        FakeSegment seg2 = new FakeSegment("How are you", new int[]{0, 3, 100});
        FakeSegment segNum = new FakeSegment("12345", new int[]{0, 5, 100});
        List<Object> segments = Arrays.asList(seg1, seg2, segNum);

        State st = new State();
        st.translateVideoCaptions = true;
        st.bilingualMode = false;

        VideoCaptionsTranslator.putCachedTranslationForTests("vi", 1, "Hello world", "Xin chào thế giới");

        List<String> missing = VideoCaptionsTranslator.applyCachedAndCollectMissing(
                segments, null, st, "vi", 1, 1000L, fText, fWords, true);

        assertEquals("Xin chào thế giới", seg1.text);
        assertNull("Translated captions must clear word highlight offsets", seg1.words);
        assertEquals("How are you", seg2.text);
        assertEquals(Collections.singletonList("How are you"), missing);

        // Bilingual display switches from cached original without double-translating.
        st.bilingualMode = true;
        VideoCaptionsTranslator.applyCachedAndCollectMissing(
                segments, null, st, "vi", 1, 1000L, fText, fWords, false);
        assertEquals("Hello world\nXin chào thế giới", seg1.text);
        assertNull(seg1.words);

        // Disabling restores both original text and original karaoke word array.
        VideoCaptionsTranslator.restoreSegments(segments, fText, fWords);
        assertEquals("Hello world", seg1.text);
        assertArrayEquals(origWords, seg1.words);
        assertEquals("How are you", seg2.text);
    }
}
