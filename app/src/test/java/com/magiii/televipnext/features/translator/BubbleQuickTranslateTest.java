package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.translator.TranslatorConfig.State;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BubbleQuickTranslateTest {

    static final class StubTlMessage {
        public String message;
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
    public void langDetector_identifiesScriptsAndLatinLanguages() {
        assertEquals("en", BubbleLangDetector.detectLanguage("The quick brown fox is here today"));
        assertEquals("vi", BubbleLangDetector.detectLanguage("Xin chào mọi người, cảm ơn bạn rất nhiều"));
        assertEquals("zh", BubbleLangDetector.detectLanguage("你好世界，今天天气真好"));
        assertEquals("ja", BubbleLangDetector.detectLanguage("日本語のテストメッセージです"));
        assertEquals("ja", BubbleLangDetector.detectLanguage("カタカナテスト"));
        assertEquals("ko", BubbleLangDetector.detectLanguage("안녕하세요 반갑습니다"));
        assertEquals("ru", BubbleLangDetector.detectLanguage("Привет, как дела сегодня?"));
        assertEquals("uk", BubbleLangDetector.detectLanguage("Привіт, як справи? Це дуже добре"));
        assertEquals("ar", BubbleLangDetector.detectLanguage("مرحبا بالعالم كيف حالك اليوم"));
        assertEquals("fa", BubbleLangDetector.detectLanguage("سلام چطوری گلم خوبی"));
        assertEquals("th", BubbleLangDetector.detectLanguage("สวัสดีครับ สบายดีไหม"));
        assertEquals("hi", BubbleLangDetector.detectLanguage("नमस्ते दुनिया कैसे हो"));
        assertEquals("he", BubbleLangDetector.detectLanguage("שלום עולם מה שלומך"));
        assertEquals("el", BubbleLangDetector.detectLanguage("Γεια σου κόσμε τι κάνεις"));

        assertEquals("fr", BubbleLangDetector.detectLanguage("Bonjour tout le monde, merci beaucoup"));
        assertEquals("es", BubbleLangDetector.detectLanguage("Hola amigo, ¿cómo estás hoy?"));
        assertEquals("pt", BubbleLangDetector.detectLanguage("Olá, muito obrigado pela ajuda hoje"));
        assertEquals("pt", BubbleLangDetector.detectLanguage("Não entendi o que você disse"));
        assertEquals("de", BubbleLangDetector.detectLanguage("Hallo, wie geht es dir heute? Ich bin da"));
        assertEquals("it", BubbleLangDetector.detectLanguage("Ciao amico, come stai oggi? Tutto bene"));
        assertEquals("tr", BubbleLangDetector.detectLanguage("Merhaba, nasılsın bugün çok güzel"));
        assertEquals("tr", BubbleLangDetector.detectLanguage("İçin çok güzel bir gün bugün"));
        assertEquals("id", BubbleLangDetector.detectLanguage("Terima kasih banyak untuk semua yang sudah kamu bantu"));
        assertEquals("nl", BubbleLangDetector.detectLanguage("Hallo, hoe gaat het vandaag met jou? Dank je"));
        assertEquals("pl", BubbleLangDetector.detectLanguage("Cześć, dziękuję bardzo za pomoc dzisiaj"));
        assertEquals("fil", BubbleLangDetector.detectLanguage("Magandang umaga po, maraming salamat sa mga tulong"));
    }

    @Test
    public void langDetector_returnsUndForShortOrAmbiguousStringsAndCachesBounded() {
        assertEquals("und", BubbleLangDetector.detectLanguage(null));
        assertEquals("und", BubbleLangDetector.detectLanguage(""));
        assertEquals("und", BubbleLangDetector.detectLanguage("   "));
        assertEquals("und", BubbleLangDetector.detectLanguage("ok"));
        assertEquals("und", BubbleLangDetector.detectLanguage("hi!"));
        assertEquals("und", BubbleLangDetector.detectLanguage("123456"));
        assertEquals("und", BubbleLangDetector.detectLanguage("😂🔥❤️"));
        assertEquals("und", BubbleLangDetector.detectLanguage("abcdefg"));

        // Exercise > 256 distinct Latin inputs to verify bounded LRU cache stability
        for (int i = 0; i < 300; i++) {
            assertEquals("en", BubbleLangDetector.detectLanguage("This is message number " + i + " for testing"));
        }
    }

    @Test
    public void shouldOfferBubbleButton_respectsSmartFilterAndTelegramOrigLang() {
        State st = new State();
        st.bubbleTranslateEnabled = false;
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "Hello world", "", "vi"));

        st.bubbleTranslateEnabled = true;
        st.bubbleTranslateSmartLangFilter = true;

        // Skips blank, numbers, emoji, URLs
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "", "", "vi"));
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "123456789", "", "vi"));
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "😂😂😂", "", "vi"));
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "https://t.me/televipnext", "", "vi"));

        // Regional codes match base language
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "你好世界", "", "zh-CN"));
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "你好世界", "", "zh-TW"));
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "Muito obrigado pela ajuda", "", "pt-BR"));
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "The weather is nice today", "", "en-US"));

        // Different language offers button
        assertTrue(BubbleLangDetector.shouldOfferBubbleButton(st, "The weather is nice today", "", "vi"));
        assertTrue(BubbleLangDetector.shouldOfferBubbleButton(st, "Xin chào mọi người hôm nay", "", "en"));

        // telegramOrigLang priority over text detection
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "Some random text", "vi", "vi"));
        assertTrue(BubbleLangDetector.shouldOfferBubbleButton(st, "The weather is nice today", "fr", "en"));
        // "und" falls back to detectLanguage
        assertFalse(BubbleLangDetector.shouldOfferBubbleButton(st, "The weather is nice today", "und", "en"));
        assertTrue(BubbleLangDetector.shouldOfferBubbleButton(st, "ok", "und", "en"));

        // Smart filter disabled always offers button for translatable text
        st.bubbleTranslateSmartLangFilter = false;
        assertTrue(BubbleLangDetector.shouldOfferBubbleButton(st, "The weather is nice today", "en", "en-US"));
    }
}
