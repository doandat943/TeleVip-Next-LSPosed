package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BubbleQuickTranslateTest {

    static final class StubTextWithEntities {
        public String text;

        StubTextWithEntities(String text) {
            this.text = text;
        }
    }

    static final class StubTlMessage {
        public String message;
        public Object translatedText;
        public Object translatedVoiceTranscription;
        public String translatedToLanguage;
        public String voiceTranscription;
        public boolean voiceTranscriptionOpen;
        public boolean voiceTranscriptionFinal;
    }

    static final class StubMessageObject {
        public StubTlMessage messageOwner;
        public CharSequence caption;
        public CharSequence messageText;
    }

    @Test
    public void extractText_ignoresTelegramMediaPlaceholderWhenMessageOwnerHasEmptyMessage() {
        // 1. Captionless photo (like album sub-item ID 208): messageOwner.message == "", messageText == "Photo"
        StubMessageObject captionlessPhoto = new StubMessageObject();
        captionlessPhoto.messageOwner = new StubTlMessage();
        captionlessPhoto.messageOwner.message = "";
        captionlessPhoto.caption = null;
        captionlessPhoto.messageText = "Photo";
        assertEquals("", MessageObject.extractText(captionlessPhoto));

        // 2. Service message: messageOwner.message == null, messageText == "Alice joined the group"
        StubMessageObject serviceMsg = new StubMessageObject();
        serviceMsg.messageOwner = new StubTlMessage();
        serviceMsg.messageOwner.message = null;
        serviceMsg.caption = null;
        serviceMsg.messageText = "Alice joined the group";
        assertEquals("", MessageObject.extractText(serviceMsg));

        // 3. Captioned photo: returns the real caption
        StubMessageObject captionedPhoto = new StubMessageObject();
        captionedPhoto.messageOwner = new StubTlMessage();
        captionedPhoto.messageOwner.message = "  React if you like it.  ";
        captionedPhoto.caption = "React if you like it.";
        captionedPhoto.messageText = "Photo";
        assertEquals("React if you like it.", MessageObject.extractText(captionedPhoto));

        // 4. Caption field populated even if raw message empty -> returns caption
        StubMessageObject captionOnly = new StubMessageObject();
        captionOnly.messageOwner = new StubTlMessage();
        captionOnly.messageOwner.message = "";
        captionOnly.caption = "Album caption";
        captionOnly.messageText = "Photo";
        assertEquals("Album caption", MessageObject.extractText(captionOnly));

        // 5. Fallback when messageOwner is absent (unmapped/stub)
        StubMessageObject noOwner = new StubMessageObject();
        noOwner.messageText = "Fallback text";
        assertEquals("Fallback text", MessageObject.extractText(noOwner));
    }

    @Test
    public void langDetector_identifiesUnambiguousScriptsOnlyAndDefersMultiLangScripts() {
        assertEquals("zh", BubbleLangDetector.detectUnambiguousScript("你好世界，今天天气真好"));
        assertEquals("ja", BubbleLangDetector.detectUnambiguousScript("日本語のテストメッセージです"));
        assertEquals("ja", BubbleLangDetector.detectUnambiguousScript("カタカナテスト"));
        assertEquals("ko", BubbleLangDetector.detectUnambiguousScript("안녕하세요 반갑습니다"));
        assertEquals("th", BubbleLangDetector.detectUnambiguousScript("สวัสดีครับ สบายดีไหม"));
        assertEquals("he", BubbleLangDetector.detectUnambiguousScript("שלום עולם מה שלומך"));
        assertEquals("el", BubbleLangDetector.detectUnambiguousScript("Γεια σου κόσμε τι κάνεις"));

        // Multi-language scripts (Latin, Cyrillic, Arabic, Devanagari) defer to on-device neural detector
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("The quick brown fox is here today"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("Xin chào mọi người, cảm ơn bạn rất nhiều"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("Привет, как дела сегодня?"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("مرحبا بالعالم كيف حالك اليوم"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("नमस्ते दुनिया कैसे हो"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript(null));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("123456"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("😂🔥❤️"));
    }

    @Test
    public void evaluateOffer_offersEligibleTextImmediatelyWithoutLanguageDetection() {
        State st = new State();
        st.bubbleTranslateEnabled = false;
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "Hello world", "", null, "vi"));

        st.bubbleTranslateEnabled = true;
        st.alwaysShowTranslate = false;

        // Skips blank, numbers, emoji, URLs, and pure technical identifiers
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "123456789", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "😂😂😂", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "https://t.me/televipnext", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "ChangeDPI_GZ.zip", "", null, "en"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "org.telegram.messenger", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "@FogSourcebot", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "/start", "", null, "vi"));

        // Eligible text is offered immediately regardless of Telegram originalLanguage, script, or target language
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "你好世界", "", null, "zh-CN"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "你好世界", "", null, "en"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "Some random text", "vi", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "The weather is nice today", "en", null, "en-US"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "Ok send me", "", null, "en"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "Ok send me", "", "en", "en"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "ok", "und", "und", "en"));
        assertTrue(BubbleLangDetector.isBubbleTextEligible("Xin chào mọi người"));
        assertFalse(BubbleLangDetector.isBubbleTextEligible("https://t.me/televipnext"));
        assertFalse(BubbleLangDetector.isBubbleTextEligible("ChangeDPI_GZ.zip"));
    }

    @Test
    public void maxMessageTextWidthReservation_guardsEligibilityAndNeverInflatesNarrowWidth() {
        assertEquals(600, BubbleQuickTranslate.adjustMaxMessageTextWidth(600, 0, 360));
        assertEquals(558, BubbleQuickTranslate.adjustMaxMessageTextWidth(600, 42, 360));
        assertEquals(360, BubbleQuickTranslate.adjustMaxMessageTextWidth(380, 42, 360));
        assertEquals(240, BubbleQuickTranslate.adjustMaxMessageTextWidth(240, 42, 360));
        assertEquals(0, BubbleQuickTranslate.adjustMaxMessageTextWidth(0, 42, 360));

        State st = new State();
        assertFalse(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, false, false, true, "Hello world"));

        st.bubbleTranslateEnabled = true;
        st.bubbleTranslateOutgoing = false;
        assertTrue(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, false, false, true, "Hello world"));
        assertFalse(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, true, false, true, "Hello world"));
        assertFalse(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, false, true, true, "Hello world"));
        assertFalse(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, false, false, false, "Hello world"));
        assertFalse(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, false, false, true, "https://t.me/test"));
        assertFalse(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, false, false, true, "   "));

        st.bubbleTranslateOutgoing = true;
        assertTrue(BubbleQuickTranslate.shouldReserveSideButtonWidth(st, true, false, true, "Hello world"));
    }

    @Test
    public void clampCellLayoutWidth_clampsWiderWidthWithoutInflatingNarrowOrInvalidWidths() {
        assertEquals(715, BubbleQuickTranslate.clampCellLayoutWidth(775, 715));
        assertEquals(500, BubbleQuickTranslate.clampCellLayoutWidth(500, 715));
        assertEquals(715, BubbleQuickTranslate.clampCellLayoutWidth(715, 715));
        assertEquals(0, BubbleQuickTranslate.clampCellLayoutWidth(0, 715));
        assertEquals(-10, BubbleQuickTranslate.clampCellLayoutWidth(-10, 715));
        assertEquals(775, BubbleQuickTranslate.clampCellLayoutWidth(775, 0));
        assertEquals(775, BubbleQuickTranslate.clampCellLayoutWidth(775, -1));
    }

    @Test
    public void onDeviceLangDetector_dedupesRequestsCachesBoundedAndNormalizesCodes() {
        OnDeviceLangDetector.clearCacheForTests();
        try {
            final int[] backendCalls = {0};
            final int[] waiterCallbacks = {0};
            final OnDeviceLangDetector.Callback[] pendingCb = {null};

            OnDeviceLangDetector.setTestBackend((ctx, textKey, cb) -> {
                backendCalls[0]++;
                pendingCb[0] = cb;
            }, true);

            String key = BubbleLangDetector.normalizeForDetectionKey("People writes me   about ads https://t.me/x");
            assertEquals("People writes me about ads", key);
            assertNull(OnDeviceLangDetector.peekCached(key));

            // Concurrent requests for the same text coalesce into a single backend invocation
            OnDeviceLangDetector.requestDetect(null, key, () -> waiterCallbacks[0]++);
            OnDeviceLangDetector.requestDetect(null, key, () -> waiterCallbacks[0]++);
            assertEquals(1, backendCalls[0]);
            assertNull(OnDeviceLangDetector.peekCached(key));

            pendingCb[0].onDetected("en-US");
            assertEquals("en", OnDeviceLangDetector.peekCached(key));
            assertEquals(2, waiterCallbacks[0]);

            // Subsequent request hits cache immediately without touching backend
            OnDeviceLangDetector.requestDetect(null, key, () -> waiterCallbacks[0]++);
            assertEquals(1, backendCalls[0]);
            assertEquals(3, waiterCallbacks[0]);

            // Undetermined or throwing backend caches "und" cleanly so cells exit PENDING
            OnDeviceLangDetector.setTestBackend((ctx, textKey, cb) -> {
                throw new RuntimeException("mlkit unavailable");
            }, true);
            OnDeviceLangDetector.requestDetect(null, "short", () -> waiterCallbacks[0]++);
            assertEquals("und", OnDeviceLangDetector.peekCached("short"));
            assertEquals(4, waiterCallbacks[0]);
        } finally {
            OnDeviceLangDetector.setTestBackend(null, false);
            OnDeviceLangDetector.clearCacheForTests();
        }
    }

    @Test
    public void inlineTranslatableOverride_appliesOnlyToInFlightAndInlineTranslatedKeys() {
        TranslatorHooks.clearInlineStateForTests();
        try {
            String outgoingKey = "0:123:456";
            String otherKey = "0:123:999";

            // Default untouched key stays false so Telegram's whole-chat translation still skips outgoing messages
            assertFalse(TranslatorHooks.shouldForceInlineTranslatableKey(null));
            assertFalse(TranslatorHooks.shouldForceInlineTranslatableKey(outgoingKey));

            // While in-flight, force translatable so loading shimmer renders
            TranslatorHooks.setInlineStateForTests(outgoingKey, null, true, false);
            assertTrue(TranslatorHooks.shouldForceInlineTranslatableKey(outgoingKey));
            assertFalse(TranslatorHooks.shouldForceInlineTranslatableKey(otherKey));

            // Once inline-translated, force translatable so MessageObject#updateTranslation renders translatedText
            TranslatorHooks.setInlineStateForTests(outgoingKey, "pt", false, false);
            assertTrue(TranslatorHooks.shouldForceInlineTranslatableKey(outgoingKey));
            assertFalse(TranslatorHooks.shouldForceInlineTranslatableKey(otherKey));

            // After reverting, stop forcing so MessageObject#updateTranslation restores original text
            TranslatorHooks.setInlineStateForTests(outgoingKey, null, false, true);
            assertFalse(TranslatorHooks.shouldForceInlineTranslatableKey(outgoingKey));
        } finally {
            TranslatorHooks.clearInlineStateForTests();
        }
    }

    @Test
    public void inlineTranslationRehydration_restoresCachedPayloadOnReplacedMessage() {
        TranslatorHooks.clearInlineStateForTests();
        try {
            String key = "0:-1001:42";
            Object twe = new Object();
            TranslatorHooks.putInlineCacheForTests(key, "vi", twe, "Hello world", 1);
            TranslatorHooks.setInlineStateForTests(key, "vi", false, false);

            StubTlMessage freshTlMsg = new StubTlMessage();
            freshTlMsg.message = "Hello world";
            freshTlMsg.translatedText = null;
            freshTlMsg.translatedToLanguage = null;

            assertTrue(TranslatorHooks.rehydrateInlineTranslationForKey(key, freshTlMsg, null));
            assertEquals(twe, freshTlMsg.translatedText);
            assertEquals("vi", freshTlMsg.translatedToLanguage);

            // Second call on already-hydrated message is an idempotent no-op
            assertFalse(TranslatorHooks.rehydrateInlineTranslationForKey(key, freshTlMsg, null));
        } finally {
            TranslatorHooks.clearInlineStateForTests();
        }
    }

    @Test
    public void inlineTranslationRehydration_evictsStaleTranslationWhenMessageWasEdited() {
        TranslatorHooks.clearInlineStateForTests();
        try {
            String key = "0:-1001:43";
            Object twe = new Object();
            TranslatorHooks.putInlineCacheForTests(key, "vi", twe, "Original text", 1);
            TranslatorHooks.setInlineStateForTests(key, "vi", false, false);

            StubTlMessage editedTlMsg = new StubTlMessage();
            editedTlMsg.message = "Edited text completely different";
            editedTlMsg.translatedText = null;
            editedTlMsg.translatedToLanguage = null;

            assertFalse(TranslatorHooks.rehydrateInlineTranslationForKey(key, editedTlMsg, null));
            assertNull(editedTlMsg.translatedText);
            assertNull(editedTlMsg.translatedToLanguage);
            assertFalse(TranslatorHooks.shouldForceInlineTranslatableKey(key));
        } finally {
            TranslatorHooks.clearInlineStateForTests();
        }
    }

    @Test
    public void inlineTranslationRehydration_skipsRevertedMessage() {
        TranslatorHooks.clearInlineStateForTests();
        try {
            String key = "0:-1001:44";
            Object twe = new Object();
            TranslatorHooks.putInlineCacheForTests(key, "vi", twe, "Hello world", 1);
            TranslatorHooks.setInlineStateForTests(key, null, false, true);

            StubTlMessage freshTlMsg = new StubTlMessage();
            freshTlMsg.message = "Hello world";
            freshTlMsg.translatedText = null;
            freshTlMsg.translatedToLanguage = null;

            assertFalse(TranslatorHooks.rehydrateInlineTranslationForKey(key, freshTlMsg, null));
            assertNull(freshTlMsg.translatedText);
            assertNull(freshTlMsg.translatedToLanguage);
        } finally {
            TranslatorHooks.clearInlineStateForTests();
        }
    }

    @Test
    public void extractText_usesOpenFinalVoiceTranscriptionAndIgnoresClosedOrStreaming() {
        StubMessageObject voice = new StubMessageObject();
        voice.messageOwner = new StubTlMessage();
        voice.messageOwner.message = "";
        voice.messageOwner.voiceTranscription = "  Hello from voice note  ";

        // Collapsed transcript -> empty
        voice.messageOwner.voiceTranscriptionOpen = false;
        voice.messageOwner.voiceTranscriptionFinal = true;
        assertEquals("", MessageObject.extractText(voice));
        assertFalse(MessageObject.isVoiceTranscriptionReady(voice.messageOwner));

        // Open but still streaming -> empty
        voice.messageOwner.voiceTranscriptionOpen = true;
        voice.messageOwner.voiceTranscriptionFinal = false;
        assertEquals("", MessageObject.extractText(voice));
        assertFalse(MessageObject.isVoiceTranscriptionReady(voice.messageOwner));

        // Open and finalized -> returns trimmed transcript
        voice.messageOwner.voiceTranscriptionFinal = true;
        assertTrue(MessageObject.isVoiceTranscriptionReady(voice.messageOwner));
        assertEquals("Hello from voice note", MessageObject.extractText(voice));

        // Open and finalized transcript takes precedence over caption/message
        voice.messageOwner.message = "Outer caption";
        voice.caption = "Outer caption";
        assertEquals("Hello from voice note", MessageObject.extractText(voice));
    }

    @Test
    public void resolveDisplayedTranslation_readsTranslatedVoiceTranscriptionWhenOpenAndSkipsWhenClosed() {
        TranslatorHooks.clearInlineStateForTests();
        try {
            StubMessageObject voice = new StubMessageObject();
            voice.messageOwner = new StubTlMessage();
            voice.messageOwner.voiceTranscription = "Bonjour tout le monde";
            voice.messageOwner.voiceTranscriptionOpen = true;
            voice.messageOwner.voiceTranscriptionFinal = true;
            voice.messageOwner.translatedVoiceTranscription = new StubTextWithEntities("Hello everyone");
            voice.messageOwner.translatedText = new StubTextWithEntities("Wrong field");
            voice.messageOwner.translatedToLanguage = "en";

            String[] outLang = new String[1];
            assertEquals("Hello everyone",
                    TranslatorHooks.resolveDisplayedTranslation(0, 100L, 1, voice, outLang));
            assertEquals("en", outLang[0]);

            voice.messageOwner.voiceTranscriptionOpen = false;
            assertEquals("Wrong field",
                    TranslatorHooks.resolveDisplayedTranslation(0, 100L, 1, voice, outLang));
            voice.messageOwner.translatedText = null;
            assertNull(TranslatorHooks.resolveDisplayedTranslation(0, 100L, 1, voice, outLang));
        } finally {
            TranslatorHooks.clearInlineStateForTests();
        }
    }

    @Test
    public void inlineTranslationRehydration_restoresVoiceTranscriptionFieldWithoutCrossWritingTranslatedText() {
        TranslatorHooks.clearInlineStateForTests();
        try {
            String key = "0:-1001:88";
            StubTextWithEntities voiceTwe = new StubTextWithEntities("Xin chào");
            TranslatorHooks.putInlineCacheForTests(key, "vi", voiceTwe, "Hello voice", 1, true);
            TranslatorHooks.setInlineStateForTests(key, "vi", false, false);

            // Collapsed transcript: skip without cross-writing translatedText or evicting state
            StubTlMessage collapsed = new StubTlMessage();
            collapsed.voiceTranscription = "Hello voice";
            collapsed.voiceTranscriptionOpen = false;
            collapsed.voiceTranscriptionFinal = true;
            assertFalse(TranslatorHooks.rehydrateInlineTranslationForKey(key, collapsed, null));
            assertNull(collapsed.translatedVoiceTranscription);
            assertNull(collapsed.translatedText);
            assertTrue(TranslatorHooks.shouldForceInlineTranslatableKey(key));

            // Expanded + finalized: hydrates translatedVoiceTranscription only
            StubTlMessage expanded = new StubTlMessage();
            expanded.voiceTranscription = "Hello voice";
            expanded.voiceTranscriptionOpen = true;
            expanded.voiceTranscriptionFinal = true;
            assertTrue(TranslatorHooks.rehydrateInlineTranslationForKey(key, expanded, null));
            assertEquals(voiceTwe, expanded.translatedVoiceTranscription);
            assertNull(expanded.translatedText);
            assertEquals("vi", expanded.translatedToLanguage);

            // Different transcript text: evicts stale cached translation
            StubTlMessage changed = new StubTlMessage();
            changed.voiceTranscription = "Different transcript text";
            changed.voiceTranscriptionOpen = true;
            changed.voiceTranscriptionFinal = true;
            assertFalse(TranslatorHooks.rehydrateInlineTranslationForKey(key, changed, null));
            assertNull(changed.translatedVoiceTranscription);
            assertFalse(TranslatorHooks.shouldForceInlineTranslatableKey(key));
        } finally {
            TranslatorHooks.clearInlineStateForTests();
        }
    }
}
