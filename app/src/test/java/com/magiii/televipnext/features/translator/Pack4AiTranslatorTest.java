package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.actions.AiReplyTone;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.ai.hooks.ComposerDictationHelper;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class Pack4AiTranslatorTest {

    @Before
    public void setUp() {
        TranslatorConfig.resetForTests(new State());
        AiConfig.resetForTests(new AiConfig.State());
    }

    @After
    public void tearDown() {
        TranslatorConfig.resetForTests(null);
        AiConfig.resetForTests(null);
    }

    // -------------------------------------------------------------------------
    // 1. Draft Reply Tone Picker
    // -------------------------------------------------------------------------

    @Test
    public void aiReplyTone_catalogAndDraftReplyPromptRenderingWork() {
        assertEquals(5, AiReplyTone.values().length);
        assertEquals(AiReplyTone.NEUTRAL, AiReplyTone.fromId(null));
        assertEquals(AiReplyTone.NEUTRAL, AiReplyTone.fromId("unknown"));
        assertEquals(AiReplyTone.FRIENDLY, AiReplyTone.fromId("friendly"));
        assertEquals(AiReplyTone.FORMAL, AiReplyTone.fromId("FORMAL"));
        assertEquals(AiReplyTone.CONCISE, AiReplyTone.fromId("concise"));
        assertEquals(AiReplyTone.CASUAL, AiReplyTone.fromId("casual"));

        assertTrue(AiReplyTone.templateUsesTone("Use a {{tone}} tone"));
        assertTrue(AiReplyTone.templateUsesTone("Tone: {{ tone }}"));
        assertFalse(AiReplyTone.templateUsesTone("No placeholder here"));

        AiAction draftReply = null;
        for (AiAction a : AiActionRegistry.createBuiltins()) {
            if ("builtin_draft_reply".equals(a.id)) {
                draftReply = a;
            }
        }
        assertNotNull(draftReply);
        assertTrue(AiReplyTone.actionUsesTone(draftReply));

        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("text", "Can we move our call to 5 PM?");
        vars.put("chat_title", "Team");
        vars.put("reply_author", "Alice");
        vars.put("lang", "English");
        vars.put("tone", AiReplyTone.FORMAL.promptDescriptor);

        AiActionRegistry.RenderedPrompt rendered = AiActionRegistry.renderAction(draftReply, vars);
        assertTrue(rendered.systemPrompt.contains(AiReplyTone.FORMAL.promptDescriptor));
        assertTrue(rendered.userPrompt.contains(AiReplyTone.FORMAL.promptDescriptor));
        assertFalse(rendered.systemPrompt.contains("{{tone}}"));
        assertFalse(rendered.userPrompt.contains("{{tone}}"));
        assertTrue(rendered.systemPrompt.contains("English"));
    }

    // -------------------------------------------------------------------------
    // 2. Composer Voice Dictation helpers & draft append
    // -------------------------------------------------------------------------

    @Test
    public void composerDictation_helpersAndAppendPreserveExistingDraft() throws Exception {
        assertFalse(new AiConfig.State().enableComposerDictation);
        AiConfig.State cfg = new AiConfig.State();
        cfg.enableComposerDictation = true;
        assertTrue(cfg.copy().enableComposerDictation);

        assertFalse(ComposerDictationHelper.canStartWithState(false, true, false));
        assertFalse(ComposerDictationHelper.canStartWithState(true, false, false));
        assertFalse(ComposerDictationHelper.canStartWithState(true, true, true));
        assertTrue(ComposerDictationHelper.canStartWithState(true, true, false));
        assertTrue(ComposerDictationHelper.shouldCancelOnDismiss(false));
        assertFalse(ComposerDictationHelper.shouldCancelOnDismiss(true));

        assertEquals("00:00", ComposerDictationHelper.formatElapsedSeconds(0L));
        assertEquals("00:05", ComposerDictationHelper.formatElapsedSeconds(5400L));
        assertEquals("01:05", ComposerDictationHelper.formatElapsedSeconds(65_000L));
        assertEquals("00:00", ComposerDictationHelper.formatElapsedSeconds(-100L));

        File tmp = File.createTempFile("tv_dict_test_", ".m4a");
        assertTrue(tmp.exists());
        ComposerDictationHelper.safeDeleteTempFile(tmp);
        assertFalse(tmp.exists());
        ComposerDictationHelper.safeDeleteTempFile(null);

        assertEquals("Hello world", ComposeTranslateHooks.mergeDraftForAppend("", "  Hello world  "));
        assertEquals("Hello world", ComposeTranslateHooks.mergeDraftForAppend(null, "Hello world"));
        assertEquals("Existing", ComposeTranslateHooks.mergeDraftForAppend("Existing", "   "));
        assertEquals("Existing next part", ComposeTranslateHooks.mergeDraftForAppend("Existing", "next part"));
        assertEquals("Existing next part", ComposeTranslateHooks.mergeDraftForAppend("Existing ", "next part"));
        assertEquals("Line 1\nLine 2", ComposeTranslateHooks.mergeDraftForAppend("Line 1\n", "Line 2"));
    }

    // -------------------------------------------------------------------------
    // 3. Translator Ignored Languages serialization & skip logic
    // -------------------------------------------------------------------------

    @Test
    public void ignoredLanguages_normalizesSerializesAndSkipsMatchingMessages() {
        State st = new State();
        assertTrue(st.ignoredLanguages.isEmpty());
        st.bubbleTranslateEnabled = true;

        Set<String> raw = new LinkedHashSet<>(Arrays.asList("EN-US", "iw", "in", "zh-CN", "und", "auto", "  "));
        st.ignoredLanguages = raw;
        st.normalize();
        assertEquals(new LinkedHashSet<>(Arrays.asList("en", "he", "id", "zh")), st.ignoredLanguages);

        // Defensive copy
        State copy = st.copy();
        copy.ignoredLanguages.add("fr");
        assertFalse(st.ignoredLanguages.contains("fr"));

        // JSON serialization round-trip as JSON array
        String json = TranslatorConfig.serializeForStorage(st);
        assertTrue(json.contains("\"ignoredLanguages\":[\"en\",\"he\",\"id\",\"zh\"]"));
        State restored = TranslatorConfig.parseFromStorageJson(json);
        assertNotNull(restored);
        assertEquals(st.ignoredLanguages, restored.ignoredLanguages);

        // Offer skipping via telegramOrigLang, cachedDetectedLang, and unambiguous script
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "Hello everyone", "en-GB", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "Hello everyone", "", "en", "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "你好世界，今天不错", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(st, "שלום עולם", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "こんにちは世界", "", null, "vi"));
        assertEquals(BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(st, "Bonjour tout le monde", "fr", null, "vi"));

        // shouldUnrestrictLanguage respects ignored languages unless alwaysShowTranslate=true
        st.forceGlobalTranslate = true;
        st.alwaysShowTranslate = false;
        assertFalse(TranslatorHooks.shouldUnrestrictLanguage(st, "en-US", "vi"));
        assertTrue(TranslatorHooks.shouldUnrestrictLanguage(st, "fr", "vi"));
        st.alwaysShowTranslate = true;
        assertTrue(TranslatorHooks.shouldUnrestrictLanguage(st, "en-US", "vi"));
    }

    // -------------------------------------------------------------------------
    // 4. AI Calibrate Translation prompt & privacy gate
    // -------------------------------------------------------------------------

    @Test
    public void aiCalibrate_buildsNonceWrappedPromptsAndRespectsPrivacy() {
        String sys = AiMessageMenuHooks.buildCalibrateSystemPrompt("Vietnamese", "data_abc123");
        assertTrue(sys.contains("Vietnamese"));
        assertTrue(sys.contains("<data_abc123>"));
        String user = AiMessageMenuHooks.buildCalibrateUserPrompt(
                "Break a leg!", "Hãy gãy chân!", "Vietnamese", "data_abc123");
        assertTrue(user.contains("Target language: Vietnamese"));
        assertTrue(user.contains("<data_abc123>"));
        assertTrue(user.contains("Break a leg!"));
        assertTrue(user.contains("Hãy gãy chân!"));

        // Secret chat blocks cloud AI calibration entry
        AiConfig.State ai = new AiConfig.State();
        ai.blockSecretChats = true;
        AiProvider cloud = AiProvider.createBlank("prov_cloud", AiProtocol.OPENAI_RESPONSES);
        cloud.name = "Cloud";
        cloud.baseUrl = "https://api.openai.com/v1";
        cloud.apiKeys = "sk-test";
        cloud.enabled = true;
        cloud.upsertModel(AiModelEntry.create("gpt-4o-mini"));
        ai.providers.add(cloud);
        AiConfig.resetForTests(ai);

        long secretDid = GhostPeerResolver.makeEncryptedDialogId(12);
        BubbleQuickTranslateTest.StubMessageObject mo = new BubbleQuickTranslateTest.StubMessageObject();
        mo.messageOwner = new BubbleQuickTranslateTest.StubTlMessage();
        mo.messageOwner.message = "Hello";
        mo.messageOwner.translatedText = new BubbleQuickTranslateTest.StubTextWithEntities("Xin chào");
        mo.messageOwner.translatedToLanguage = "vi";

        assertFalse(AiMessageMenuHooks.isAiCalibrateAvailable(mo, 0, secretDid));
        assertTrue(AiMessageMenuHooks.isAiCalibrateAvailable(mo, 0, 123456L));

        // Without displayed translation, AI Calibrate must be unavailable
        mo.messageOwner.translatedToLanguage = null;
        assertFalse(AiMessageMenuHooks.isAiCalibrateAvailable(mo, 0, 123456L));
    }

    // -------------------------------------------------------------------------
    // 5. Bot Greeting & Instant View helpers + config flags
    // -------------------------------------------------------------------------

    @Test
    public void botGreeting_configCacheAndSkipLogicWork() {
        State st = new State();
        assertFalse(st.translateBotGreeting);
        assertFalse(st.translateInstantView);
        assertFalse(st.isEngineActive());

        st.translateBotGreeting = true;
        assertTrue(st.isEngineActive());
        assertTrue(st.copy().translateBotGreeting);

        State ivOnly = new State();
        ivOnly.translateInstantView = true;
        assertTrue(ivOnly.isEngineActive());
        assertTrue(ivOnly.copy().translateInstantView);

        String k1 = BotGreetingTranslator.buildCacheKey(42L, "Welcome!", "vi");
        String k2 = BotGreetingTranslator.buildCacheKey(42L, "Welcome!", "VI-vn");
        String k3 = BotGreetingTranslator.buildCacheKey(99L, "Welcome!", "vi");
        assertEquals(k1, k2);
        assertFalse(k1.equals(k3));

        BotGreetingTranslator cache = new BotGreetingTranslator();
        assertNull(cache.getCached(k1));
        assertTrue(cache.tryStartInflight(k1));
        assertFalse(cache.tryStartInflight(k1));
        cache.finishSuccess(k1, "Chào mừng!");
        assertEquals("Chào mừng!", cache.getCached(k1));
        cache.clear();
        assertNull(cache.getCached(k1));

        st.ignoredLanguages = new LinkedHashSet<>(Collections.singletonList("en"));
        assertTrue(BotGreetingTranslator.shouldSkipGreeting(st, "Welcome to this bot", "en"));
        assertTrue(BotGreetingTranslator.shouldSkipGreeting(st, "https://t.me/bot", null));
        assertFalse(BotGreetingTranslator.shouldSkipGreeting(st, "Bienvenue sur ce bot", "fr"));
        st.ignoredLanguages = new LinkedHashSet<>(Collections.singletonList("zh"));
        assertTrue(BotGreetingTranslator.shouldSkipGreeting(st, "欢迎使用这个机器人", null));
        st.translateBotGreeting = false;
        assertTrue(BotGreetingTranslator.shouldSkipGreeting(st, "Bonjour", "fr"));
    }

    // Synthetic unobfuscated + R8-obfuscated Instant View fixtures
    public static class FakeIv {
        public static class WebPage {
            public Page cached_page;
        }
        public static class Page {
            public ArrayList<Object> blocks = new ArrayList<>();
        }
        public static class pageBlockParagraph {
            public Object text;
        }
        public static class pageBlockPreformatted {
            public Object text;
        }
        public static class textPlain {
            public String text;
            public textPlain() {}
            public textPlain(String text) { this.text = text; }
        }
    }

    public static class FakeObfIv {
        public static class Wrapper {
            public Wp w;
        }
        public static class Wp {
            public Pg t;
        }
        public static class Pg {
            public ArrayList<Object> e = new ArrayList<>();
        }
        public static class Blk {
            public Object a;
        }
        public static class Tp {
            public String g;
            public Tp() {}
            public Tp(String g) { this.g = g; }
        }
        public static class Anchor {
            public String g;
            public Anchor() {}
            public Anchor(String g) { this.g = g; }
        }
    }

    @Test
    public void instantViewTranslator_unwrapsMessagesWebPageWrapperAndSkipsObfuscatedAnchors() {
        State st = new State();
        st.translateInstantView = true;

        FakeObfIv.Wrapper wrapper = new FakeObfIv.Wrapper();
        wrapper.w = new FakeObfIv.Wp();
        wrapper.w.t = new FakeObfIv.Pg();

        FakeObfIv.Blk textBlk = new FakeObfIv.Blk();
        textBlk.a = new FakeObfIv.Tp("Read full guide");
        FakeObfIv.Blk anchorBlk = new FakeObfIv.Blk();
        anchorBlk.a = new FakeObfIv.Anchor("section-getting-started");
        wrapper.w.t.e.addAll(Arrays.asList(textBlk, anchorBlk));

        InstantViewTranslator.PreparedPage prep = InstantViewTranslator.prepare(
                wrapper,
                FakeObfIv.Wp.class,
                st,
                new InstantViewTranslator.FieldNames("t", "e", "g"),
                FakeObfIv.Tp.class.getName());
        assertNotNull(prep);
        assertEquals(Collections.singletonList("Read full guide"), prep.coreTexts);

        FakeObfIv.Pg origPage = wrapper.w.t;
        prep.applyTranslations(Collections.singletonList("Đọc hướng dẫn đầy đủ"));
        prep.attachClonedPage();

        assertNotSame(origPage, wrapper.w.t);
        assertEquals("Đọc hướng dẫn đầy đủ",
                ((FakeObfIv.Tp) ((FakeObfIv.Blk) wrapper.w.t.e.get(0)).a).g);
        assertEquals("section-getting-started",
                ((FakeObfIv.Anchor) ((FakeObfIv.Blk) wrapper.w.t.e.get(1)).a).g);
        assertEquals("Read full guide", ((FakeObfIv.Tp) textBlk.a).g);
    }

    @Test
    public void instantViewTranslator_clonesTranslatesUnobfuscatedAndObfuscatedPagesSafely() {
        State st = new State();
        st.translateInstantView = true;
        st.ignoredLanguages = new LinkedHashSet<>(Collections.singletonList("zh"));

        // 1. Unobfuscated TL_iv$Page
        FakeIv.WebPage wp = new FakeIv.WebPage();
        wp.cached_page = new FakeIv.Page();
        FakeIv.pageBlockParagraph para = new FakeIv.pageBlockParagraph();
        para.text = new FakeIv.textPlain("  Hello Instant View  ");
        FakeIv.pageBlockParagraph zhPara = new FakeIv.pageBlockParagraph();
        zhPara.text = new FakeIv.textPlain("你好世界，今天不错");
        FakeIv.pageBlockPreformatted pre = new FakeIv.pageBlockPreformatted();
        pre.text = new FakeIv.textPlain("System.out.println(1);");
        wp.cached_page.blocks.addAll(Arrays.asList(para, zhPara, pre));

        InstantViewTranslator.PreparedPage prep = InstantViewTranslator.prepare(
                wp, st, new InstantViewTranslator.FieldNames("cached_page", "blocks", "text"), null);
        assertNotNull(prep);
        assertEquals(Collections.singletonList("Hello Instant View"), prep.coreTexts);

        FakeIv.Page origPage = wp.cached_page;
        prep.applyTranslations(Collections.singletonList("Xin chào Instant View"));
        prep.attachClonedPage();

        assertNotSame(origPage, wp.cached_page);
        assertEquals("  Xin chào Instant View  ",
                ((FakeIv.textPlain) ((FakeIv.pageBlockParagraph) wp.cached_page.blocks.get(0)).text).text);
        assertEquals("  Hello Instant View  ", ((FakeIv.textPlain) para.text).text);
        assertEquals("System.out.println(1);",
                ((FakeIv.textPlain) ((FakeIv.pageBlockPreformatted) wp.cached_page.blocks.get(2)).text).text);

        // 2. Obfuscated field names (e.g. iMe: WebPage.t, Page.e, textPlain.g)
        FakeObfIv.Wp obfWp = new FakeObfIv.Wp();
        obfWp.t = new FakeObfIv.Pg();
        FakeObfIv.Blk obfBlk = new FakeObfIv.Blk();
        obfBlk.a = new FakeObfIv.Tp("Read article");
        obfWp.t.e.add(obfBlk);

        InstantViewTranslator.PreparedPage obfPrep = InstantViewTranslator.prepare(
                obfWp, st, new InstantViewTranslator.FieldNames("t", "e", "g"), FakeObfIv.Tp.class.getName());
        assertNotNull(obfPrep);
        assertEquals(Collections.singletonList("Read article"), obfPrep.coreTexts);
        obfPrep.applyTranslations(Collections.singletonList("Đọc bài viết"));
        obfPrep.attachClonedPage();
        assertEquals("Đọc bài viết", ((FakeObfIv.Tp) ((FakeObfIv.Blk) obfWp.t.e.get(0)).a).g);
        assertEquals("Read article", ((FakeObfIv.Tp) obfBlk.a).g);
    }
}
