package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.translator.BubbleQuickTranslate.ButtonLayout;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BubbleQuickTranslateTest {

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
        assertEquals("de", BubbleLangDetector.detectLanguage("Hallo, wie geht es dir heute? Ich bin da"));
        assertEquals("it", BubbleLangDetector.detectLanguage("Ciao amico, come stai oggi? Tutto bene"));
        assertEquals("tr", BubbleLangDetector.detectLanguage("Merhaba, nasılsın bugün çok güzel"));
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

    @Test
    public void computeButtonPosition_handlesIncomingOutgoingSideAvoidanceClampAndSmallBounds() {
        float btn = 70f;     // 28dp * 2.5
        float hGap = 20f;    // 8dp * 2.5
        float vGap = 15f;    // 6dp * 2.5
        float edge = 10f;    // 4dp * 2.5
        float minW = 90f;    // 36dp * 2.5
        float minH = 50f;    // 20dp * 2.5
        float radius = btn / 2f;

        // 1. Incoming right gutter
        ButtonLayout inLayout = BubbleQuickTranslate.computeButtonPosition(
                1080, 200, 120, 20, 600, 180,
                false, false, -1f, -1f,
                btn, hGap, vGap, edge, minW, minH, false);
        assertTrue(inLayout.visible);
        assertFalse(inLayout.insideBubble);
        assertEquals(600f + hGap + radius, inLayout.cx, 0.01f);
        assertTrue(inLayout.cy > 20f && inLayout.cy < 180f);

        // 2. Outgoing left gutter
        ButtonLayout outLayout = BubbleQuickTranslate.computeButtonPosition(
                1080, 200, 480, 20, 1020, 180,
                true, false, -1f, -1f,
                btn, hGap, vGap, edge, minW, minH, false);
        assertTrue(outLayout.visible);
        assertFalse(outLayout.insideBubble);
        assertEquals(480f - hGap - radius, outLayout.cx, 0.01f);

        // 3. Tall bubble with native sideButtonVisible -> stacks cleanly above sideStartY in same column
        ButtonLayout tallSide = BubbleQuickTranslate.computeButtonPosition(
                1080, 320, 120, 20, 600, 300,
                false, true, 620f, 220f,
                btn, hGap, vGap, edge, minW, minH, false);
        assertTrue(tallSide.visible);
        assertFalse(tallSide.insideBubble);
        assertEquals(620f + radius, tallSide.cx, 0.01f);
        assertEquals(220f - vGap - radius, tallSide.cy, 0.01f);

        // 4. Short bubble with native sideButtonVisible near top -> shifts horizontally outward past native side button span
        ButtonLayout shortSide = BubbleQuickTranslate.computeButtonPosition(
                1080, 140, 120, 20, 600, 120,
                false, true, 620f, 35f,
                btn, hGap, vGap, edge, minW, minH, false);
        assertTrue(shortSide.visible);
        assertFalse(shortSide.insideBubble);
        assertEquals(620f + (btn * 1.15f) + hGap + radius, shortSide.cx, 0.01f);
        assertEquals(35f + radius, shortSide.cy, 0.01f);

        // 4b. Wide quoted incoming bubble (~90px free margin on right) stays OUTSIDE bottom-right cleanly
        ButtonLayout wideQuoted = BubbleQuickTranslate.computeButtonPosition(
                1080, 260, 120, 20, 990, 240,
                false, false, -1f, -1f,
                btn, hGap, vGap, edge, minW, minH, false);
        assertTrue(wideQuoted.visible);
        assertFalse(wideQuoted.insideBubble);
        assertEquals(1080f - edge - radius, wideQuoted.cx, 0.01f);
        assertTrue(wideQuoted.cy > 180f && wideQuoted.cy < 240f);

        // 5. Truly full-width bubble with near-zero gutter -> falls back inside bubble, clamped within cell
        ButtonLayout fullWidth = BubbleQuickTranslate.computeButtonPosition(
                1080, 200, 10, 20, 1060, 180,
                false, false, -1f, -1f,
                btn, hGap, vGap, edge, minW, minH, false);
        assertTrue(fullWidth.visible);
        assertTrue(fullWidth.insideBubble);
        assertTrue(fullWidth.cx >= radius + edge && fullWidth.cx <= 1080f - radius - edge);
        assertTrue(fullWidth.cy >= radius + edge && fullWidth.cy <= 200f - radius - edge);

        // 6. Small / zero / sticker-like bounds rejected
        assertFalse(BubbleQuickTranslate.computeButtonPosition(
                0, 200, 10, 20, 500, 180,
                false, false, -1f, -1f,
                btn, hGap, vGap, edge, minW, minH, false).visible);
        assertFalse(BubbleQuickTranslate.computeButtonPosition(
                1080, 200, 100, 20, 160, 180,
                false, false, -1f, -1f,
                btn, hGap, vGap, edge, minW, minH, false).visible);
        assertFalse(BubbleQuickTranslate.computeButtonPosition(
                1080, 200, 100, 20, 500, 60,
                false, false, -1f, -1f,
                btn, hGap, vGap, edge, minW, minH, false).visible);
    }
}
