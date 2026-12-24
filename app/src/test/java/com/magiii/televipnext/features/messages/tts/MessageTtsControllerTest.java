package com.magiii.televipnext.features.messages.tts;

import org.junit.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MessageTtsControllerTest {

    @Test
    public void sanitizeForSpeechStripsUrlsControlsAndNormalizesParagraphs() {
        assertFalse(MessageTtsController.hasSpeakableText(null));
        assertFalse(MessageTtsController.hasSpeakableText("   \u200B\uFEFF\n\t "));

        assertEquals(
                "Check this guide. Second paragraph here!",
                MessageTtsController.sanitizeForSpeech(
                        "Check this guide https://example.com/path?a=1\n\nSecond\tparagraph   here!"));

        // Pure URL message falls back to raw text rather than silently becoming empty
        assertEquals(
                "https://t.me/televipnext",
                MessageTtsController.sanitizeForSpeech("https://t.me/televipnext"));
        assertTrue(MessageTtsController.hasSpeakableText("Привет мир!"));
        assertTrue(MessageTtsController.hasSpeakableText("Xin chào mọi người"));
    }

    @Test
    public void prepareSpeechChunksSplitsAtSentenceAndWordBoundariesWithoutBreakingSurrogates() {
        String longText = "First sentence is clean and complete. "
                + "Second sentence explains more details for testing chunk boundaries. "
                + "Third sentence wraps up nicely!";
        List<String> chunks = MessageTtsController.prepareSpeechChunks(longText, 80);
        assertEquals(3, chunks.size());
        assertEquals("First sentence is clean and complete.", chunks.get(0));
        assertEquals("Second sentence explains more details for testing chunk boundaries.", chunks.get(1));
        assertEquals("Third sentence wraps up nicely!", chunks.get(2));

        // Surrogate-pair safety on continuous text without spaces
        StringBuilder emojis = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            emojis.append("\uD83D\uDE00"); // 2 UTF-16 code units per emoji
        }
        List<String> emojiChunks = MessageTtsController.prepareSpeechChunks(emojis.toString(), 65);
        assertTrue(emojiChunks.size() >= 2);
        for (String c : emojiChunks) {
            assertTrue(c.length() <= 65);
            assertFalse("Must not start with lone low surrogate", Character.isLowSurrogate(c.charAt(0)));
            assertFalse("Must not end with lone high surrogate", Character.isHighSurrogate(c.charAt(c.length() - 1)));
        }
    }

    @Test
    public void resolveLocaleCandidatesOrdersPriorityAndDeduplicates() {
        List<Locale> ruCandidates = MessageTtsController.resolveLocaleCandidates(
                "ru", "", "en", Locale.forLanguageTag("vi"), Locale.US);
        assertEquals("ru", ruCandidates.get(0).getLanguage());
        assertEquals("en", ruCandidates.get(1).getLanguage());
        assertEquals("vi", ruCandidates.get(2).getLanguage());

        // Chinese script prioritizes zh-CN before base zh
        List<Locale> zhCandidates = MessageTtsController.resolveLocaleCandidates(
                null, "zh", null, Locale.US, Locale.US);
        assertEquals("zh-CN", zhCandidates.get(0).toLanguageTag());

        // Undetermined tags are ignored cleanly
        List<Locale> fallback = MessageTtsController.resolveLocaleCandidates(
                "und", "", "und", Locale.forLanguageTag("vi"), Locale.US);
        assertEquals("vi", fallback.get(0).getLanguage());
        assertEquals("en-US", fallback.get(fallback.size() - 1).toLanguageTag());
    }

    @Test
    public void makeMessageKeyAndIdleStateBehaveConsistently() {
        assertEquals("0:-10012345:99", MessageTtsController.makeMessageKey(0, -10012345L, 99));
        assertFalse(MessageTtsController.isAnySpeaking());
        assertFalse(MessageTtsController.isSpeakingMessage(0, -10012345L, 99));
    }
}
