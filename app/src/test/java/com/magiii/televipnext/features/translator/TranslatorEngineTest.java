package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TranslatorEngineTest {

    @Before
    public void setUp() {
        TranslatorEngine.clearCache();
        TranslatorConfig.resetForTests(new State());
    }

    @After
    public void tearDown() {
        TranslatorEngine.setTelegramNativeTranslator(null);
        TranslatorEngine.clearCache();
        TranslatorHooks.clearDialogContextForTests();
        TranslatorConfig.resetForTests(null);
        AiConfig.resetForTests(null);
        HiddenChatsConfig.save(new HiddenChatsConfig.State());
    }

    @Test
    public void configNormalizeAndSummary() {
        State st = new State();
        st.provider = "  DEEPL  ";
        st.aiPrompt = "  keep slang  ";
        st.targetLangOverride = " vi ";
        st.normalize();

        assertEquals(TranslatorConfig.PROVIDER_DEEPL, st.provider);
        assertEquals("keep slang", st.aiPrompt);
        assertEquals("vi", st.targetLangOverride);
        assertFalse(st.isEngineActive());
        assertEquals("Off", TranslatorConfig.formatSummaryLabel(st, "Off"));

        st.bubbleTranslateEnabled = true;
        assertTrue(st.isEngineActive());
        assertEquals("\u6587A \u00B7 DeepL \u00B7 VI", TranslatorConfig.formatSummaryLabel(st, "Off"));

        st.enabled = true;
        assertEquals("DeepL \u00B7 VI", TranslatorConfig.formatSummaryLabel(st, "Off"));

        st.provider = "unknown_provider";
        st.targetLangOverride = "";
        st.normalize();
        assertEquals(TranslatorConfig.PROVIDER_GOOGLE, st.provider);
        assertEquals("Google", TranslatorConfig.formatSummaryLabel(st, "Off"));
    }

    @Test
    public void languageNormalizationPerProvider() {
        assertEquals("zh-CN", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_GOOGLE, "zh"));
        assertEquals("zh-TW", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_GOOGLE, "zh-Hant"));
        assertEquals("no", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_GOOGLE, "nb"));

        assertEquals("zh-Hans", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_BING, "zh"));
        assertEquals("zh-Hant", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_BING, "zh-TW"));
        assertEquals("he", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_BING, "iw"));
        assertEquals("nb", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_BING, "no"));

        assertEquals("zh", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_YANDEX, "zh-CN"));
        assertEquals("pt", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_YANDEX, "pt-BR"));
        assertEquals("ru", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_YANDEX, "ru"));

        assertEquals("ZH-HANS", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_DEEPL, "zh"));
        assertEquals("ZH-HANT", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_DEEPL, "zh-TW"));
        assertEquals("PT-BR", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_DEEPL, "pt"));
        assertEquals("VI", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_DEEPL, "vi"));

        assertEquals("Vietnamese", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_AI, "vi"));
        assertEquals("Simplified Chinese (zh-CN)", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_AI, "zh"));
    }

    @Test
    public void skipTranslationForUrlsEmojiAndNumbers() {
        assertTrue(TranslatorEngine.shouldSkipTranslation(""));
        assertTrue(TranslatorEngine.shouldSkipTranslation("   "));
        assertTrue(TranslatorEngine.shouldSkipTranslation("123456"));
        assertTrue(TranslatorEngine.shouldSkipTranslation("😂🔥❤️"));
        assertTrue(TranslatorEngine.shouldSkipTranslation("https://t.me/televipnext"));

        assertFalse(TranslatorEngine.shouldSkipTranslation("Hello world"));
        assertFalse(TranslatorEngine.shouldSkipTranslation("Xin chào"));
        assertFalse(TranslatorEngine.shouldSkipTranslation("你好世界"));
        assertFalse(TranslatorEngine.shouldSkipTranslation("Привет"));
    }

    @Test
    public void fallbackChainRespectsAutoFallbackFlag() {
        State st = new State();
        st.provider = TranslatorConfig.PROVIDER_DEEPL;
        st.autoFallback = false;
        assertEquals(List.of("deepl"), TranslatorEngine.buildProviderChain(st));

        st.autoFallback = true;
        assertEquals(Arrays.asList("deepl", "google", "yandex", "bing"), TranslatorEngine.buildProviderChain(st));

        st.provider = TranslatorConfig.PROVIDER_GOOGLE;
        assertEquals(Arrays.asList("google", "yandex", "bing"), TranslatorEngine.buildProviderChain(st));
    }

    @Test
    public void parseGoogleResponses() throws Exception {
        String gtx = "[[[\"Xin chào \",\"Hello \",null,null,10],[\"thế giới!\",\"world!\",null,null,10]],null,\"en\"]";
        assertEquals("Xin chào thế giới!", TranslatorEngine.parseGoogleGtxResponse(gtx));

        String clients5Batch = "[[\"Xin chào\",\"en\"],[\"Chào buổi sáng\",\"en\"]]";
        assertEquals(
                Arrays.asList("Xin chào", "Chào buổi sáng"),
                TranslatorEngine.parseGoogleClients5BatchResponse(clients5Batch, 2));

        String clients5Single = "[\"Xin chào\"]";
        assertEquals(
                List.of("Xin chào"),
                TranslatorEngine.parseGoogleClients5BatchResponse(clients5Single, 1));
    }

    @Test
    public void parseBingYandexDeepLAndOpenAIResponses() throws Exception {
        String bing = "[{\"translations\":[{\"text\":\"Xin chào thế giới!\",\"to\":\"vi\"}],\"usedLLM\":true}]";
        assertEquals("Xin chào thế giới!", TranslatorEngine.parseBingResponse(bing));

        String yandex = "{\"code\":200,\"lang\":\"en-vi\",\"text\":[\"Xin chào\",\"Tạm biệt\"]}";
        assertEquals(Arrays.asList("Xin chào", "Tạm biệt"), TranslatorEngine.parseYandexResponse(yandex, 2));

        String deeplV2 = "{\"translations\":[{\"detected_source_language\":\"EN\",\"text\":\"Bonjour\"},{\"text\":\"Salut\"}]}";
        assertEquals(Arrays.asList("Bonjour", "Salut"), TranslatorEngine.parseDeepLV2Response(deeplV2, 2));

        String deeplx = "{\"code\":200,\"data\":\"こんにちは\"}";
        assertEquals("こんにちは", TranslatorEngine.parseDeepLXResponse(deeplx));

        assertEquals(Arrays.asList("Một", "Hai"),
                TranslatorEngine.parseOpenAIBatchArray("```json\n[\"Một\", \"Hai\"]\n```", 2));
    }

    @Test
    public void skipOnlyBatchReturnsWithoutNetwork() throws Exception {
        State st = new State();
        st.provider = TranslatorConfig.PROVIDER_AI;
        st.autoFallback = false;

        TranslatorEngine.TranslationResponse res = TranslatorEngine.translateBatch(
                st, Arrays.asList("😂😂", "https://t.me/televipnext", "2026"), "vi");
        assertTrue(res.fromCache);
        assertEquals(Arrays.asList("😂😂", "https://t.me/televipnext", "2026"), res.texts);
    }

    @Test
    public void entityCodec_preservesNestedSpoilersAndMergesBilingualEntities() {
        String original = "Hello secret world!";
        List<TranslationEntityCodec.EntitySpan> origSpans = Arrays.asList(
                new TranslationEntityCodec.EntitySpan(6, 6, null, "spoiler"),
                new TranslationEntityCodec.EntitySpan(0, 18, null, "bold"));

        TranslationEntityCodec.EncodedText enc = TranslationEntityCodec.encode(original, origSpans);
        assertEquals("<e0>Hello <e1>secret</e1> world</e0>!", enc.markedText);

        // Simulated translation where positions shift completely
        String translatedMarked = "<e0>Xin chào thế giới <e1>bí mật</e1></e0>!";
        TranslationEntityCodec.DecodedText dec = TranslationEntityCodec.decode(translatedMarked, enc.indexedSpans);
        assertEquals("Xin chào thế giới bí mật!", dec.plainText);
        assertEquals(2, dec.spans.size());

        TranslationEntityCodec.EntitySpan spoiler = null;
        TranslationEntityCodec.EntitySpan bold = null;
        for (TranslationEntityCodec.EntitySpan s : dec.spans) {
            if ("spoiler".equals(s.kind)) spoiler = s;
            if ("bold".equals(s.kind)) bold = s;
        }
        assertTrue(spoiler != null);
        assertTrue(bold != null);
        assertEquals("bí mật", dec.plainText.substring(spoiler.offset, spoiler.offset + spoiler.length));
        assertEquals("Xin chào thế giới bí mật", dec.plainText.substring(bold.offset, bold.offset + bold.length));

        // Bilingual merge keeps BOTH original and translated entities aligned
        TranslationEntityCodec.DecodedText bilingual = TranslationEntityCodec.buildBilingual(
                original, origSpans, dec.plainText, dec.spans);
        assertEquals(original + TranslationEntityCodec.BILINGUAL_SEPARATOR + dec.plainText, bilingual.plainText);
        assertEquals(4, bilingual.spans.size());
        TranslationEntityCodec.EntitySpan translatedSpoiler = bilingual.spans.get(2);
        assertEquals("bí mật", bilingual.plainText.substring(
                translatedSpoiler.offset, translatedSpoiler.offset + translatedSpoiler.length));
    }

    @Test
    public void aiPromptIncludesCustomInstructionsInBatchAndStripsThinkTags() throws Exception {
        String batchPrompt = TranslatorEngine.buildAiSystemPrompt(
                "Vietnamese",
                "Use casual slang in {{to}}",
                true,
                3,
                "data-123456");
        assertTrue(batchPrompt.contains("Use casual slang in Vietnamese"));
        assertFalse(batchPrompt.contains("<CONTEXT>"));
        assertTrue(batchPrompt.contains("JSON array of exactly 3"));
        assertTrue(batchPrompt.contains("<data-123456>"));

        String userPayload = TranslatorEngine.buildAiUserPayload(
                "data-123456",
                "[\"Hello\"]",
                Arrays.asList("How's it going?", "Pretty good!"));
        assertTrue(userPayload.contains("<msg_data_"));
        assertTrue(userPayload.contains("How's it going?"));
        assertTrue(userPayload.contains("<data-123456>"));

        List<String> parsed = TranslatorEngine.parseOpenAIBatchArray(
                "<think>translating carefully...</think>\n```json\n[\"Chào\", \"Khỏe không\"]\n```", 2);
        assertEquals(Arrays.asList("Chào", "Khỏe không"), parsed);
    }

    @Test
    public void preparePrivacySafeState_failsClosedForCloudAndAllowsLocalWithoutFallback() {
        long secretDialogId = GhostPeerResolver.makeEncryptedDialogId(42);
        long normalDialogId = 123456L;

        // Configure AI platform with a cloud provider and a local Ollama provider
        AiConfig.State aiState = new AiConfig.State();
        aiState.blockSecretChats = true;

        AiProvider cloud = AiProvider.createBlank("prov_cloud", AiProtocol.OPENAI_RESPONSES);
        cloud.name = "Cloud";
        cloud.baseUrl = "https://api.openai.com/v1";
        cloud.apiKeys = "sk-test";
        cloud.enabled = true;
        cloud.upsertModel(AiModelEntry.create("gpt-4o-mini"));

        AiProvider local = AiProvider.createBlank("prov_local", AiProtocol.OPENAI_RESPONSES);
        local.name = "Local Ollama";
        local.baseUrl = "http://127.0.0.1:11434/v1";
        local.enabled = true;
        local.upsertModel(AiModelEntry.create("qwen2.5:7b"));

        aiState.providers.add(cloud);
        aiState.providers.add(local);
        aiState.taskRoutes.put(AiTaskSlot.FAST_TRANSLATE.id, new AiModelRef("prov_cloud", "gpt-4o-mini"));
        AiConfig.resetForTests(aiState);

        // 1. Secret chat + Google/DeepL/Cloud OpenAI MUST return null regardless of autoFallback
        State google = new State();
        google.provider = TranslatorConfig.PROVIDER_GOOGLE;
        google.autoFallback = true;
        assertNull(TranslatorHooks.preparePrivacySafeState(0, secretDialogId, google));
        assertNull("Unknown dialogId == 0L MUST fail closed when privacy guards are enabled",
                TranslatorHooks.preparePrivacySafeState(0, 0L, google));

        State cloudAiNoFallback = new State();
        cloudAiNoFallback.provider = TranslatorConfig.PROVIDER_AI;
        cloudAiNoFallback.autoFallback = false;
        assertNull("Cloud AI with autoFallback=false MUST fail closed on Secret chat",
                TranslatorHooks.preparePrivacySafeState(0, secretDialogId, cloudAiNoFallback));

        State cloudAiWithFallback = new State();
        cloudAiWithFallback.provider = TranslatorConfig.PROVIDER_AI;
        cloudAiWithFallback.autoFallback = true;
        assertNull("Cloud AI with autoFallback=true MUST NOT fall back to cloud Google on Secret chat",
                TranslatorHooks.preparePrivacySafeState(0, secretDialogId, cloudAiWithFallback));

        // 2. Normal chat passes through unchanged
        assertEquals(cloudAiWithFallback,
                TranslatorHooks.preparePrivacySafeState(0, normalDialogId, cloudAiWithFallback));

        // 3. Secret chat + Local LLM endpoint is allowed ONLY with autoFallback forced to false
        aiState.taskRoutes.put(AiTaskSlot.FAST_TRANSLATE.id, new AiModelRef("prov_local", "qwen2.5:7b"));
        AiConfig.resetForTests(aiState);

        State localReq = new State();
        localReq.provider = TranslatorConfig.PROVIDER_AI;
        localReq.autoFallback = true;
        // Local LLM on Secret chat must disable cloud autoFallback
        State safeLocal = TranslatorHooks.preparePrivacySafeState(0, secretDialogId, localReq);
        assertNotNull(safeLocal);
        assertEquals(TranslatorConfig.PROVIDER_AI, safeLocal.provider);
        assertFalse("Local LLM on Secret chat must disable cloud autoFallback", safeLocal.autoFallback);
    }

    @Test
    public void prepareDirectTextPrivacySafeState_allowsNormalAndNonChatWhileBlockingSecretHiddenAndProtectedUi() {
        long secretDialogId = GhostPeerResolver.makeEncryptedDialogId(77);
        long hiddenDialogId = -100777888L;
        long normalDialogId = 987654L;

        AiConfig.State aiState = new AiConfig.State();
        aiState.blockSecretChats = true;
        aiState.blockHiddenChats = true;
        AiProvider local = AiProvider.createBlank("prov_local", AiProtocol.OPENAI_RESPONSES);
        local.name = "Local Ollama";
        local.baseUrl = "http://127.0.0.1:11434/v1";
        local.enabled = true;
        local.upsertModel(AiModelEntry.create("qwen2.5:7b"));
        aiState.providers.add(local);
        aiState.taskRoutes.put(AiTaskSlot.FAST_TRANSLATE.id, new AiModelRef("prov_local", "qwen2.5:7b"));
        AiConfig.resetForTests(aiState);

        HiddenChatsConfig.State hiddenCfg = new HiddenChatsConfig.State();
        String[] pin = HiddenChatsConfig.hashPin("1357");
        hiddenCfg.pinHash = pin[0];
        hiddenCfg.pinSalt = pin[1];
        hiddenCfg.enabled = true;
        hiddenCfg.hiddenDialogs.put("0", Collections.singletonList(hiddenDialogId));
        HiddenChatsConfig.save(hiddenCfg);

        State google = new State();
        google.provider = TranslatorConfig.PROVIDER_GOOGLE;
        google.autoFallback = true;

        // 1. Normal resolved foreground chat -> allowed
        assertEquals(google, TranslatorHooks.prepareDirectTextPrivacySafeState(
                0, normalDialogId, false, false, google));

        // 2. Secret resolved chat -> cloud blocked, local AI allowed with autoFallback=false
        assertNull(TranslatorHooks.prepareDirectTextPrivacySafeState(
                0, secretDialogId, false, false, google));
        State localAi = new State();
        localAi.provider = TranslatorConfig.PROVIDER_AI;
        localAi.autoFallback = true;
        State safeLocal = TranslatorHooks.prepareDirectTextPrivacySafeState(
                0, secretDialogId, false, false, localAi);
        assertNotNull(safeLocal);
        assertFalse(safeLocal.autoFallback);

        // 3. Hidden resolved chat -> cloud blocked
        assertNull(TranslatorHooks.prepareDirectTextPrivacySafeState(
                0, hiddenDialogId, false, false, google));

        // 4. peerWasPresent == true but resolvedDialogId == 0L -> fails closed
        assertNull(TranslatorHooks.prepareDirectTextPrivacySafeState(
                0, 0L, true, false, google));

        // 5. Protected UI active with unknown dialogId -> fails closed
        assertNull(TranslatorHooks.prepareDirectTextPrivacySafeState(
                0, 0L, false, true, google));

        // 6. Non-chat / bio / poll (no peer, no protected UI, no foreground chat) -> allowed
        assertEquals(google, TranslatorHooks.prepareDirectTextPrivacySafeState(
                0, 0L, false, false, google));
    }

    @Test
    public void stateDefaultsMigrationAndSummaryCoverDecoupledFeatures() {
        State def = new State();
        assertEquals(TranslatorConfig.SCHEMA_VERSION, def.schemaVersion);
        assertFalse(def.enabled);
        assertFalse(def.forceGlobalTranslate);
        assertFalse(def.showComposeTranslateButton);
        assertFalse(def.translateBotButtons);
        assertFalse(def.bilingualMode);
        assertFalse(def.isEngineActive());
        assertFalse(def.hasAnyActiveFeature());
        assertEquals("Off", TranslatorConfig.formatSummaryLabel(def, "Off", "On"));

        // Independent chat display tweak (without engine override/bubble/compose) -> "On"
        def.bilingualMode = true;
        assertFalse(def.isEngineActive());
        assertTrue(def.hasAnyActiveFeature());
        assertEquals("On", TranslatorConfig.formatSummaryLabel(def, "Off", "On"));

        // Independent compose feature activates engine summary even with Override disabled
        def.bilingualMode = false;
        def.showComposeTranslateButton = true;
        assertTrue(def.isComposeFeatureActive());
        assertTrue(def.isEngineActive());
        assertEquals("\u6587A \u00B7 Google", TranslatorConfig.formatSummaryLabel(def, "Off", "On"));

        def.forceGlobalTranslate = true;
        def.showComposeTranslateButton = true;
        State copied = def.copy();
        assertTrue(copied.forceGlobalTranslate);
        assertTrue(copied.showComposeTranslateButton);

        // Decoupled flags persist independently of enabled
        String independentOff = "{\"schemaVersion\":1,\"enabled\":false,\"provider\":\"google\","
                + "\"forceGlobalTranslate\":true,\"showComposeTranslateButton\":true}";
        State parsedOff = TranslatorConfig.parseFromStorageJson(independentOff);
        assertNotNull(parsedOff);
        assertEquals(TranslatorConfig.SCHEMA_VERSION, parsedOff.schemaVersion);
        assertFalse(parsedOff.enabled);
        assertTrue(parsedOff.forceGlobalTranslate);
        assertTrue(parsedOff.showComposeTranslateButton);

        String independentOn = "{\"schemaVersion\":1,\"enabled\":true,\"provider\":\"telegram\","
                + "\"forceGlobalTranslate\":false,\"showComposeTranslateButton\":true}";
        State parsedOn = TranslatorConfig.parseFromStorageJson(independentOn);
        assertNotNull(parsedOn);
        assertEquals(TranslatorConfig.SCHEMA_VERSION, parsedOn.schemaVersion);
        assertTrue(parsedOn.enabled);
        assertEquals(TranslatorConfig.PROVIDER_TELEGRAM, parsedOn.provider);
        assertFalse(parsedOn.forceGlobalTranslate);
        assertTrue(parsedOn.showComposeTranslateButton);
    }

    @Test
    public void composeTranslateButtonLayoutAvoidsAttachOverlapAndRestoresPadding() {
        // Paperclip visible (e.g. 144px = 48dp): button clears attach strip completely
        assertEquals(144, ComposeTranslateHooks.computeComposeButtonMarginEnd(144, 18));
        // Paperclip + AI/notify visible (288px): button clears full trailing strip
        assertEquals(288, ComposeTranslateHooks.computeComposeButtonMarginEnd(288, 18));
        // No trailing buttons visible: falls back to idle gap
        assertEquals(18, ComposeTranslateHooks.computeComposeButtonMarginEnd(0, 18));

        // EditText padding clears 文A + gap beyond EditText's 48dp marginEnd
        assertEquals(114, ComposeTranslateHooks.computeEditTextPaddingEnd(0, 144, 144, 96, 18, true));
        // When attachLayout is hidden (etMarginEnd=0), padding clears idle gap + 文A + textGap
        assertEquals(132, ComposeTranslateHooks.computeEditTextPaddingEnd(0, 0, 18, 96, 18, true));
        // When draft cleared (btnVisible=false), original base padding is restored
        assertEquals(12, ComposeTranslateHooks.computeEditTextPaddingEnd(12, 144, 144, 96, 18, false));

        // Vertical centering inside 44dp (110px) and 48dp (120px) composer rows with 26dp (65px) button
        assertEquals(22, ComposeTranslateHooks.computeComposeButtonBottomMargin(110, 65, 22));
        assertEquals(27, ComposeTranslateHooks.computeComposeButtonBottomMargin(120, 65, 22));
        assertEquals(22, ComposeTranslateHooks.computeComposeButtonBottomMargin(0, 65, 22));
    }

    @Test
    public void siblingTrailingExtentHandlesTransformsRtlAndVisibilityThresholds() {
        // LTR stationary icon occupying 824..934 in 934px parent -> 110px
        assertEquals(110, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 824, 934, 110, 0f, 1f, 1f, 55f, 1f));
        // LTR sliding right by 40px -> 70px
        assertEquals(70, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 824, 934, 110, 40f, 1f, 1f, 55f, 0.6f));
        // LTR shrinking around center pivotX=55 to scaleX=0.5 -> visualLeft=824+27.5=851.5 -> 934-852=82
        assertEquals(82, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 824, 934, 110, 0f, 0.5f, 0.5f, 55f, 0.5f));
        // LTR hidden via alpha, scaleX, or scaleY <= 0.05f -> 0
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 824, 934, 110, 0f, 1f, 1f, 55f, 0.05f));
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 824, 934, 110, 0f, 0.05f, 1f, 55f, 1f));
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 824, 934, 110, 0f, 1f, 0.05f, 55f, 1f));
        // LTR translated past parent edge -> clamped to 0
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 824, 934, 110, 150f, 1f, 1f, 55f, 1f));
        // LTR leading-side icon and full-width overlay ignored
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 108, 218, 110, 0f, 1f, 1f, 55f, 1f));
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, false, 0, 934, 934, 0f, 1f, 1f, 467f, 1f));

        // RTL stationary trailing icon at 0..110 -> 110px
        assertEquals(110, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, true, 0, 110, 110, 0f, 1f, 1f, 55f, 1f));
        // RTL sliding left by -40px -> 70px
        assertEquals(70, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, true, 0, 110, 110, -40f, 1f, 1f, 55f, 0.6f));
        // RTL shrinking around center pivotX=55 to scaleX=0.5 -> visualRight=55+27.5=82.5 -> 83
        assertEquals(83, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, true, 0, 110, 110, 0f, 0.5f, 0.5f, 55f, 0.5f));
        // RTL translated past leading edge -> clamped to 0
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, true, 0, 110, 110, -150f, 1f, 1f, 55f, 1f));
        // RTL leading-side (right half) icon ignored
        assertEquals(0, ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                934, true, 824, 934, 110, 0f, 1f, 1f, 55f, 1f));
    }

    @Test
    public void firstCharTypingHideAnimationConvergesComposeBadgeToIdleEdge() {
        final int parentW = 934;
        final int etEdgeGap = 5;
        final int btnW = 107;
        final int idleGap = 15;
        final int textGap = 15;

        // Frame 0: attachLayout (714..824) and attachButton (824..934) still visible at alpha=1, scale=1
        int f0AttachLayout = ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                parentW, false, 714, 824, 110, 0f, 1f, 1f, 55f, 1f);
        int f0AttachBtn = ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                parentW, false, 824, 934, 110, 0f, 1f, 1f, 55f, 1f);
        int f0MarginEnd = ComposeTranslateHooks.computeComposeButtonMarginEnd(
                Math.max(f0AttachLayout, f0AttachBtn), idleGap);
        int f0PadEnd = ComposeTranslateHooks.computeEditTextPaddingEnd(0, etEdgeGap, f0MarginEnd, btnW, textGap, true);
        assertEquals(220, f0MarginEnd);
        assertEquals(337, f0PadEnd);

        // Mid-animation: attachLayout slides right 55px & fades, attachButton scales to 0.5 & fades
        int fMidAttachLayout = ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                parentW, false, 714, 824, 110, 55f, 1f, 1f, 55f, 0.5f);
        int fMidAttachBtn = ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                parentW, false, 824, 934, 110, 0f, 0.5f, 0.5f, 55f, 0.5f);
        int fMidMarginEnd = ComposeTranslateHooks.computeComposeButtonMarginEnd(
                Math.max(fMidAttachLayout, fMidAttachBtn), idleGap);
        assertEquals(165, fMidMarginEnd);
        assertTrue(ComposeTranslateHooks.needsMarginSync(f0MarginEnd, 22, fMidMarginEnd, 22));

        // Settled frame: attachLayout gone/alpha=0, attachButton remains VISIBLE at alpha=0, scale=0.1
        int fEndAttachLayout = ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                parentW, false, 714, 824, 110, 110f, 1f, 1f, 55f, 0f);
        int fEndAttachBtn = ComposeTranslateHooks.computeSiblingTrailingExtentPx(
                parentW, false, 824, 934, 110, 0f, 0.1f, 0.1f, 55f, 0f);
        int fEndMarginEnd = ComposeTranslateHooks.computeComposeButtonMarginEnd(
                Math.max(fEndAttachLayout, fEndAttachBtn), idleGap);
        int fEndPadEnd = ComposeTranslateHooks.computeEditTextPaddingEnd(0, etEdgeGap, fEndMarginEnd, btnW, textGap, true);
        assertEquals(15, fEndMarginEnd);
        assertEquals(132, fEndPadEnd);
        assertTrue(ComposeTranslateHooks.needsMarginSync(fMidMarginEnd, 22, fEndMarginEnd, 22));
        assertTrue(ComposeTranslateHooks.needsMarginSync(15, 20, fEndMarginEnd, 22));
        assertFalse(ComposeTranslateHooks.needsMarginSync(fEndMarginEnd, 22, fEndMarginEnd, 22));
    }

    @Test
    public void entityCodecRecoversMangledFullWidthTagsAndStrippedVerbatimLinks() {
        String original = "Check https://example.com/a and @televipnext now";
        List<TranslationEntityCodec.EntitySpan> spans = Arrays.asList(
                new TranslationEntityCodec.EntitySpan(6, "https://example.com/a".length(), null, "url"),
                new TranslationEntityCodec.EntitySpan(32, "@televipnext".length(), null, "mention"));
        TranslationEntityCodec.EncodedText encoded = TranslationEntityCodec.encode(original, spans);

        // 1. Spaced, uppercase, and full-width CJK tag brackets inserted by translation engines
        String cjkMangled = "查看 ＜e0＞https://example.com/a＜／e0＞ 和 < E1 >@televipnext< / e1 >";
        TranslationEntityCodec.DecodedText decMangled =
                TranslationEntityCodec.decode(cjkMangled, encoded.indexedSpans, original);
        assertEquals("查看 https://example.com/a 和 @televipnext", decMangled.plainText);
        assertEquals(2, decMangled.spans.size());
        assertEquals("https://example.com/a", decMangled.plainText.substring(
                decMangled.spans.get(0).offset,
                decMangled.spans.get(0).offset + decMangled.spans.get(0).length));
        assertEquals("@televipnext", decMangled.plainText.substring(
                decMangled.spans.get(1).offset,
                decMangled.spans.get(1).offset + decMangled.spans.get(1).length));

        // 2. Engine strips tags completely around verbatim URL & @mention
        String stripped = "Hãy xem https://example.com/a và @televipnext ngay";
        TranslationEntityCodec.DecodedText decRecovered =
                TranslationEntityCodec.decode(stripped, encoded.indexedSpans, original);
        assertEquals(stripped, decRecovered.plainText);
        assertEquals(2, decRecovered.spans.size());
        assertEquals("https://example.com/a", decRecovered.plainText.substring(
                decRecovered.spans.get(0).offset,
                decRecovered.spans.get(0).offset + decRecovered.spans.get(0).length));
        assertEquals("@televipnext", decRecovered.plainText.substring(
                decRecovered.spans.get(1).offset,
                decRecovered.spans.get(1).offset + decRecovered.spans.get(1).length));
    }

    @Test
    public void entityCodecHandlesNestedMangledTagsWithoutOutOfBoundsSpans() {
        String original = "First Second";
        List<TranslationEntityCodec.EntitySpan> spans = Arrays.asList(
                new TranslationEntityCodec.EntitySpan(0, 5, null, "bold"),
                new TranslationEntityCodec.EntitySpan(6, 6, null, "italic"));
        TranslationEntityCodec.EncodedText encoded = TranslationEntityCodec.encode(original, spans);

        // Nested/recombining leftover tags inside decoded output ("<<e0>e1>" -> "<e1>" -> "")
        String mangled = "<e0>First<<e0>e1> Second</e1>";
        TranslationEntityCodec.DecodedText decoded =
                TranslationEntityCodec.decode(mangled, encoded.indexedSpans, original);
        assertFalse(decoded.plainText.contains("<e"));
        for (TranslationEntityCodec.EntitySpan s : decoded.spans) {
            assertTrue(s.offset >= 0);
            assertTrue(s.length > 0);
            assertTrue(s.offset + s.length <= decoded.plainText.length());
        }
    }

    @Test
    public void bubbleTranslateStateDefaultsNormalizeClampAndCopy() {
        State def = new State();
        assertFalse(def.bubbleTranslateEnabled);
        assertFalse(def.alwaysShowTranslate);
        assertFalse(def.bubbleTranslateOutgoing);
        assertEquals(450, def.bubbleTranslateHoldMs);
        assertFalse(TranslatorConfig.isBubbleFeatureActive());

        def.bubbleTranslateEnabled = true;
        def.alwaysShowTranslate = true;
        def.bubbleTranslateOutgoing = true;
        def.bubbleTranslateHoldMs = 0;
        def.normalize();
        assertEquals(450, def.bubbleTranslateHoldMs);

        def.bubbleTranslateHoldMs = 100;
        def.normalize();
        assertEquals(300, def.bubbleTranslateHoldMs);

        def.bubbleTranslateHoldMs = 2500;
        def.normalize();
        assertEquals(1000, def.bubbleTranslateHoldMs);

        def.bubbleTranslateHoldMs = 650;
        def.normalize();
        assertEquals(650, def.bubbleTranslateHoldMs);

        State copied = def.copy();
        assertTrue(copied.bubbleTranslateEnabled);
        assertTrue(copied.alwaysShowTranslate);
        assertTrue(copied.bubbleTranslateOutgoing);
        assertEquals(650, copied.bubbleTranslateHoldMs);
    }

    @Test
    public void entityCodecShieldsOpaqueCodeBlocksDropsUnclosedTagsAndPreservesLiteralTags() {
        // 1. Messages with NO entities keep literal <e0> untouched
        TranslationEntityCodec.DecodedText noEnt = TranslationEntityCodec.decode("Use <e0> tag here", Collections.emptyList());
        assertEquals("Use <e0> tag here", noEnt.plainText);

        // 2. Opaque code/pre/custom_emoji entities are shielded as <xN/> and restored verbatim
        String original = "Run git status now";
        List<TranslationEntityCodec.EntitySpan> spans = Collections.singletonList(
                new TranslationEntityCodec.EntitySpan(4, "git status".length(), null, "TL_messageEntityCode"));
        TranslationEntityCodec.EncodedText enc = TranslationEntityCodec.encode(original, spans);
        assertEquals("Run <x0/> now", enc.markedText);
        TranslationEntityCodec.DecodedText dec = TranslationEntityCodec.decode(
                "Chạy <x0/> ngay", enc.indexedSpans, original);
        assertEquals("Chạy git status ngay", dec.plainText);
        assertEquals(1, dec.spans.size());
        assertEquals("git status", dec.plainText.substring(
                dec.spans.get(0).offset, dec.spans.get(0).offset + dec.spans.get(0).length));

        // 3. Unclosed <e0> tag must NOT swallow the rest of the message into a spoiler
        String spoilerMsg = "Secret word followed by public text";
        List<TranslationEntityCodec.EntitySpan> spoilerSpans = Collections.singletonList(
                new TranslationEntityCodec.EntitySpan(0, 6, null, "spoiler"));
        TranslationEntityCodec.EncodedText encSpoiler = TranslationEntityCodec.encode(spoilerMsg, spoilerSpans);
        TranslationEntityCodec.DecodedText unclosed = TranslationEntityCodec.decode(
                "<e0>Bí mật tiếp theo là chữ công khai", encSpoiler.indexedSpans, spoilerMsg);
        assertEquals("Bí mật tiếp theo là chữ công khai", unclosed.plainText);
        assertTrue("Unclosed entity tag must be dropped instead of spanning entire message", unclosed.spans.isEmpty());

        // 4. Cyrillic homoglyph <е0>...</е0> is decoded cleanly
        TranslationEntityCodec.DecodedText cyr = TranslationEntityCodec.decode(
                "<\u04350>Bí mật</\u04350> công khai", encSpoiler.indexedSpans, spoilerMsg);
        assertEquals("Bí mật công khai", cyr.plainText);
        assertEquals(1, cyr.spans.size());
        assertEquals("Bí mật", cyr.plainText.substring(cyr.spans.get(0).offset, cyr.spans.get(0).offset + cyr.spans.get(0).length));
    }

    @Test
    public void engineHardening_deepLEnUsThinkBracketSafeSplitAndLocalDeepLXPrivacy() throws Exception {
        // DeepL bare "en" normalizes to "EN-US"
        assertEquals("EN-US", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_DEEPL, "en"));

        // <think> block containing brackets "[" does not break batch JSON extraction
        List<String> batch = TranslatorEngine.parseOpenAIBatchArray(
                "<think>Checking [2] items carefully...</think>\n[\"Xin chào\", \"Tạm biệt\"]", 2);
        assertEquals(Arrays.asList("Xin chào", "Tạm biệt"), batch);

        // splitTextChunks never splits inside <e0> or UTF-16 surrogate pairs
        String emojiAndTag = "Hello 😀😀😀 <e0>world</e0> end";
        List<String> chunks = TranslatorEngine.splitTextChunks(emojiAndTag, 13);
        StringBuilder reassembled = new StringBuilder();
        for (String c : chunks) {
            assertFalse("Chunk must not end on orphan high surrogate", Character.isHighSurrogate(c.charAt(c.length() - 1)));
            assertFalse("Chunk must not start on orphan low surrogate", Character.isLowSurrogate(c.charAt(0)));
            reassembled.append(c);
        }
        assertEquals(emojiAndTag, reassembled.toString());

        // Local LAN DeepLX endpoint is permitted in Secret chats with autoFallback disabled
        AiConfig.State aiState = new AiConfig.State();
        aiState.blockSecretChats = true;
        AiConfig.resetForTests(aiState);
        long secretDid = GhostPeerResolver.makeEncryptedDialogId(99);
        State localDeeplx = new State();
        localDeeplx.provider = TranslatorConfig.PROVIDER_DEEPL;
        localDeeplx.deeplCustomUrl = "http://127.0.0.1:1188/translate";
        localDeeplx.autoFallback = true;
        State safeDeeplx = TranslatorHooks.preparePrivacySafeState(0, secretDid, localDeeplx);
        assertNotNull(safeDeeplx);
        assertFalse(safeDeeplx.autoFallback);
    }

    @SuppressWarnings("unused")
    private static final class TL_inputPeerEmpty {
        long channel_id = 0L;
        long chat_id = 0L;
        long user_id = 0L;
    }

    @SuppressWarnings("unused")
    private static final class TL_inputPeerUserFake {
        long channel_id = 0L;
        long chat_id = 0L;
        long user_id = 12345L;
    }

    @Test
    public void targetLangOverrideRespectsAppLocaleBulgarianDetectionAndEmptyInputPeer() {
        // 1. OS locale is "en" while Telegram UI is "vi" and user set targetLangOverride="bg"
        State st = new State();
        st.targetLangOverride = "bg";
        assertEquals("bg", TranslatorEngine.resolveTargetLang(st, "vi", "vi", "en"));
        assertEquals("bg", TranslatorEngine.resolveTargetLang(st, "en", "vi", "en"));
        // Explicit 3rd-language picker choice ("ja") still wins
        assertEquals("ja", TranslatorEngine.resolveTargetLang(st, "ja", "vi", "en"));
        assertEquals("Bulgarian", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_AI, "bg"));

        // 2. isLanguageRestricted does not unrestrict user's own target language unless alwaysShowTranslate=true
        st.forceGlobalTranslate = true;
        st.alwaysShowTranslate = false;
        assertFalse(TranslatorHooks.shouldUnrestrictLanguage(st, "bg", "en"));
        assertTrue(TranslatorHooks.shouldUnrestrictLanguage(st, "en", "en"));
        st.targetLangOverride = "";
        assertFalse(TranslatorHooks.shouldUnrestrictLanguage(st, "vi", "vi"));
        assertTrue(TranslatorHooks.shouldUnrestrictLanguage(st, "ru", "vi"));
        st.alwaysShowTranslate = true;
        assertTrue(TranslatorHooks.shouldUnrestrictLanguage(st, "vi", "vi"));

        // 3. Multi-language Cyrillic scripts defer to on-device neural detection (not hardcoded stopwords)
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("Здравей, това е български текст и съм много доволен"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("Привет, это русский текст и всё работает отлично"));
        assertEquals("", BubbleLangDetector.detectUnambiguousScript("Привіт, це український текст з їжаком"));

        // 4. TL_inputPeerEmpty must be treated as empty (no false privacy block outside Secret/Hidden chats)
        assertTrue(GhostPeerResolver.isEmptyInputPeer(null));
        assertTrue(GhostPeerResolver.isEmptyInputPeer(new TL_inputPeerEmpty()));
        assertFalse(GhostPeerResolver.isEmptyInputPeer(new TL_inputPeerUserFake()));
    }

    @Test
    public void telegramProvider_configLangNormalizationBridgeCachingFallbackAndPrivacy() throws Exception {
        // 1. Config normalization, display/short names, and summary formatting
        State st = new State();
        st.provider = "  TELEGRAM  ";
        st.targetLangOverride = "vi";
        st.enabled = true;
        st.normalize();
        assertEquals(TranslatorConfig.PROVIDER_TELEGRAM, st.provider);
        assertEquals("Telegram", TranslatorConfig.getProviderDisplayName(st.provider));
        assertEquals("Telegram", TranslatorConfig.getProviderShortName(st.provider));
        assertEquals("Telegram \u00B7 VI", TranslatorConfig.formatSummaryLabel(st, "Off"));

        // 2. Language code normalization matches Telegram TranslateController rules
        assertEquals("zh-cn", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "zh-CN"));
        assertEquals("zh-cn", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "zh-Hans"));
        assertEquals("zh-tw", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "zh-TW"));
        assertEquals("zh-tw", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "zh-Hant"));
        assertEquals("zh", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "zh"));
        assertEquals("pt-br", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "pt-BR"));
        assertEquals("pt", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "pt-PT"));
        assertEquals("he", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "iw"));
        assertEquals("id", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "in"));
        assertEquals("no", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "nb"));
        assertEquals("tl", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "fil"));
        assertEquals("en", TranslatorEngine.normalizeLangCode(TranslatorConfig.PROVIDER_TELEGRAM, "en-US"));

        // 3. Fallback chain: telegram falls back to free engines, never added as fallback for other engines
        State tgNoFb = new State();
        tgNoFb.provider = TranslatorConfig.PROVIDER_TELEGRAM;
        tgNoFb.autoFallback = false;
        assertEquals(List.of("telegram"), TranslatorEngine.buildProviderChain(tgNoFb));

        State tgWithFb = new State();
        tgWithFb.provider = TranslatorConfig.PROVIDER_TELEGRAM;
        tgWithFb.autoFallback = true;
        assertEquals(Arrays.asList("telegram", "google", "yandex", "bing"),
                TranslatorEngine.buildProviderChain(tgWithFb));

        State fallbackCopy = TranslatorHooks.buildTelegramFallbackState(tgNoFb);
        assertEquals(TranslatorConfig.PROVIDER_GOOGLE, fallbackCopy.provider);
        assertTrue(fallbackCopy.autoFallback);
        assertEquals(TranslatorConfig.PROVIDER_TELEGRAM, tgNoFb.provider);

        // Short homographs are not cached (source language is auto-detected)
        assertFalse(TranslatorEngine.isCacheableText("chat"));
        assertFalse(TranslatorEngine.isCacheableText("pain"));
        assertTrue(TranslatorEngine.isCacheableText("Hello from Telegram"));
        assertTrue(TranslatorEngine.isCacheableText("bonjour le monde entier"));

        // 4. Native bridge dispatch + LRU cache hit + localOnly fail-closed
        int[] calls = new int[]{0};
        String[] seenLang = new String[]{null};
        TranslatorEngine.setTelegramNativeTranslator((texts, toLang) -> {
            calls[0]++;
            seenLang[0] = toLang;
            return Collections.singletonList("Xin ch\u00E0o t\u1EEB Telegram");
        });

        TranslatorEngine.TranslationResponse first = TranslatorEngine.translateBatch(
                tgNoFb, Collections.singletonList("Hello from Telegram"), "vi", true, null, false);
        assertEquals(1, calls[0]);
        assertEquals("vi", seenLang[0]);
        assertFalse(first.fromCache);
        assertFalse(first.usedFallback);
        assertEquals(TranslatorConfig.PROVIDER_TELEGRAM, first.usedProvider);
        assertEquals(List.of("Xin ch\u00E0o t\u1EEB Telegram"), first.texts);

        TranslatorEngine.TranslationResponse cached = TranslatorEngine.translateBatch(
                tgNoFb, Collections.singletonList("Hello from Telegram"), "vi", true, null, false);
        assertEquals(1, calls[0]);
        assertTrue(cached.fromCache);
        assertEquals(List.of("Xin ch\u00E0o t\u1EEB Telegram"), cached.texts);

        boolean blockedLocalOnly = false;
        try {
            TranslatorEngine.translateBatch(
                    tgNoFb, Collections.singletonList("Secret message"), "vi", false, null, true);
        } catch (Exception expected) {
            blockedLocalOnly = true;
        }
        assertTrue("Telegram bridge must fail closed when localOnly=true", blockedLocalOnly);
        assertEquals(1, calls[0]);

        // 5. Privacy guard treats Telegram as cloud provider (blocked on Secret chats)
        AiConfig.State aiState = new AiConfig.State();
        aiState.blockSecretChats = true;
        AiConfig.resetForTests(aiState);
        long secretDid = GhostPeerResolver.makeEncryptedDialogId(55);
        long normalDid = 445566L;
        assertNull(TranslatorHooks.preparePrivacySafeState(0, secretDid, tgWithFb));
        assertEquals(tgWithFb, TranslatorHooks.preparePrivacySafeState(0, normalDid, tgWithFb));
    }

    @Test
    public void buildContextFingerprint_distinguishesPerChatAiModelOverride() {
        AiConfig.State aiState = new AiConfig.State();
        AiProvider prov = AiProvider.createBlank("prov_1", AiProtocol.OPENAI_RESPONSES);
        prov.name = "OpenAI";
        prov.baseUrl = "https://api.openai.com/v1";
        prov.apiKeys = "sk-test";
        prov.enabled = true;
        prov.upsertModel(AiModelEntry.create("gpt-4o-mini"));
        prov.upsertModel(AiModelEntry.create("gpt-4.1"));
        aiState.providers.add(prov);
        aiState.taskRoutes.put(AiTaskSlot.FAST_TRANSLATE.id, new AiModelRef("prov_1", "gpt-4o-mini"));
        AiConfig.resetForTests(aiState);

        State globalState = new State();
        globalState.provider = TranslatorConfig.PROVIDER_AI;

        State overrideState = new State();
        overrideState.provider = TranslatorConfig.PROVIDER_AI;
        overrideState.aiModelOverride = new AiModelRef("prov_1", "gpt-4.1");

        List<String> ctx = Collections.singletonList("Previous line");
        String fpGlobal = TranslatorEngine.buildContextFingerprint(globalState, ctx);
        String fpOverride = TranslatorEngine.buildContextFingerprint(overrideState, ctx);
        assertFalse(fpGlobal.isEmpty());
        assertFalse(fpOverride.isEmpty());
        assertNotEquals(fpGlobal, fpOverride);
    }

    @Test
    public void dialogContextRing_retainsFullTwentyMessageWindow() {
        TranslatorHooks.clearDialogContextForTests();
        long dialogId = 998877L;
        for (int id = 1; id <= 22; id++) {
            TranslatorHooks.recordDialogContext(0, dialogId, id, "msg-" + id);
        }
        List<String> ctx = TranslatorHooks.collectRecentContext(0, dialogId, 22, 20);
        assertEquals(20, ctx.size());
        assertEquals("msg-2", ctx.get(0));
        assertEquals("msg-21", ctx.get(19));
    }

    @Test
    public void deepTranslatePrompt_appliesCustomInstructionsWhenProvided() {
        String withCustom = TranslatorHooks.buildDeepTranslateSystemPrompt(
                "data-abc123", "Vietnamese", "Keep dev terms in English when translating to {{to}}");
        assertTrue(withCustom.contains("<USER_INSTRUCTIONS>"));
        assertTrue(withCustom.contains("Keep dev terms in English when translating to Vietnamese"));

        String withoutCustom = TranslatorHooks.buildDeepTranslateSystemPrompt(
                "data-abc123", "Vietnamese", "   ");
        assertFalse(withoutCustom.contains("<USER_INSTRUCTIONS>"));
    }

    @Test
    public void executeBoundedBatch_preservesOrderCapsConcurrencyAndPropagatesErrors() throws Exception {
        Thread callerThread = Thread.currentThread();
        List<String> singleOut = TranslatorEngine.executeBoundedBatch(
                Collections.singletonList("only"), 3, item -> {
                    assertEquals(callerThread, Thread.currentThread());
                    return item.toUpperCase();
                });
        assertEquals(Collections.singletonList("ONLY"), singleOut);

        java.util.concurrent.atomic.AtomicInteger active = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger peak = new java.util.concurrent.atomic.AtomicInteger(0);
        List<Integer> inputs = Arrays.asList(0, 1, 2, 3, 4, 5);
        List<String> out = TranslatorEngine.executeBoundedBatch(inputs, 3, idx -> {
            int cur = active.incrementAndGet();
            peak.accumulateAndGet(cur, Math::max);
            try {
                Thread.sleep(idx == 0 ? 120L : 40L);
                return "item-" + idx;
            } finally {
                active.decrementAndGet();
            }
        });
        assertEquals(Arrays.asList("item-0", "item-1", "item-2", "item-3", "item-4", "item-5"), out);
        assertTrue("Expected bounded parallel execution > 1, got " + peak.get(), peak.get() > 1);
        assertTrue("Expected peak <= 3, got " + peak.get(), peak.get() <= 3);

        try {
            TranslatorEngine.executeBoundedBatch(Arrays.asList("ok", "boom", "later"), 3, item -> {
                if ("boom".equals(item)) {
                    throw new java.io.IOException("simulated upstream failure");
                }
                return item;
            });
            throw new AssertionError("Expected IOException");
        } catch (java.io.IOException expected) {
            assertEquals("simulated upstream failure", expected.getMessage());
        }
    }

    @Test
    public void bilingualStyleNormalizesAndBuildsNativeStyleEntities() {
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_PLAIN, TranslatorConfig.normalizeBilingualStyle(null));
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_PLAIN, TranslatorConfig.normalizeBilingualStyle("invalid"));
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_QUOTE, TranslatorConfig.normalizeBilingualStyle("QUOTE"));
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_ITALIC, TranslatorConfig.normalizeBilingualStyle("italic"));
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC, TranslatorConfig.normalizeBilingualStyle("quote_italic"));
        assertEquals(0, TranslatorConfig.bilingualStyleIndex("plain"));
        assertEquals(1, TranslatorConfig.bilingualStyleIndex("quote"));
        assertEquals(2, TranslatorConfig.bilingualStyleIndex("italic"));
        assertEquals(3, TranslatorConfig.bilingualStyleIndex("quote_italic"));

        State st = new State();
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_PLAIN, st.bilingualStyle);
        st.bilingualMode = true;
        st.bilingualStyle = TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC;
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC, st.copy().bilingualStyle);

        String orig = "Hello world";
        String trans = "Xin chào";
        int plainShift = orig.length() + TranslationEntityCodec.BILINGUAL_SEPARATOR.length();
        int quoteShift = orig.length() + 1; // "\n"

        TranslationEntityCodec.DecodedText plain = TranslationEntityCodec.buildBilingual(
                orig, Collections.emptyList(), trans, Collections.emptyList(), TranslatorConfig.BILINGUAL_STYLE_PLAIN);
        assertEquals(orig + TranslationEntityCodec.BILINGUAL_SEPARATOR + trans, plain.plainText);
        assertTrue(plain.spans.isEmpty());

        TranslationEntityCodec.DecodedText quote = TranslationEntityCodec.buildBilingual(
                orig, Collections.emptyList(), trans, Collections.emptyList(), TranslatorConfig.BILINGUAL_STYLE_QUOTE);
        assertEquals(orig + "\n" + trans, quote.plainText);
        assertEquals(1, quote.spans.size());
        assertEquals("blockquote", quote.spans.get(0).kind);
        assertNull(quote.spans.get(0).templateEntity);
        assertEquals(quoteShift, quote.spans.get(0).offset);
        assertEquals(trans.length(), quote.spans.get(0).length);

        TranslationEntityCodec.DecodedText italic = TranslationEntityCodec.buildBilingual(
                orig, Collections.emptyList(), trans, Collections.emptyList(), TranslatorConfig.BILINGUAL_STYLE_ITALIC);
        assertEquals(orig + TranslationEntityCodec.BILINGUAL_SEPARATOR + trans, italic.plainText);
        assertEquals(1, italic.spans.size());
        assertEquals("italic", italic.spans.get(0).kind);
        assertNull(italic.spans.get(0).templateEntity);
        assertEquals(plainShift, italic.spans.get(0).offset);
        assertEquals(trans.length(), italic.spans.get(0).length);

        TranslationEntityCodec.DecodedText both = TranslationEntityCodec.buildBilingual(
                orig, Collections.emptyList(), trans, Collections.emptyList(), TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC);
        assertEquals(orig + "\n" + trans, both.plainText);
        assertEquals(2, both.spans.size());
        assertEquals("blockquote", both.spans.get(0).kind);
        assertEquals("italic", both.spans.get(1).kind);

        // Existing blockquote in translated segment must not be wrapped by a duplicate synthetic blockquote
        Object existingTemplate = new Object();
        TranslationEntityCodec.EntitySpan existingQuote =
                new TranslationEntityCodec.EntitySpan(0, trans.length(), existingTemplate, "blockquote");
        TranslationEntityCodec.DecodedText noNestedQuote = TranslationEntityCodec.buildBilingual(
                orig, Collections.emptyList(), trans, Collections.singletonList(existingQuote),
                TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC);
        assertEquals(2, noNestedQuote.spans.size());
        assertEquals(existingTemplate, noNestedQuote.spans.get(0).templateEntity);
        assertEquals("italic", noNestedQuote.spans.get(1).kind);
    }

    @Test
    public void entityCodecTranslatesUntaggedProsePreBlocksWhileProtectingCodeAndTaggedPre() {
        // 1. Untagged <pre> containing natural prose / KernelSU commit summary IS translated
        String changelog = "CI\nmanager: Match superuser arrows to Miuix preference by YuKongA";
        int off1 = changelog.indexOf("manager:");
        TranslationEntityCodec.EntitySpan prosePre = new TranslationEntityCodec.EntitySpan(
                off1, changelog.length() - off1, null, "TL_messageEntityPre", "");
        TranslationEntityCodec.EncodedText encProse = TranslationEntityCodec.encode(
                changelog, Collections.singletonList(prosePre));
        assertEquals("CI\n<e0>manager: Match superuser arrows to Miuix preference by YuKongA</e0>", encProse.markedText);
        TranslationEntityCodec.DecodedText decProse = TranslationEntityCodec.decode(
                "CI\n<e0>管理器：将超级用户箭头与 Miuix 偏好设置匹配</e0>", encProse.indexedSpans, changelog);
        assertEquals(1, decProse.spans.size());
        assertEquals("TL_messageEntityPre", decProse.spans.get(0).kind);
        assertEquals("管理器：将超级用户箭头与 Miuix 偏好设置匹配", decProse.plainText.substring(
                decProse.spans.get(0).offset, decProse.spans.get(0).offset + decProse.spans.get(0).length));

        String changelog2 = "kernel: Select MO support by kernel version (#4121) by 5ec1cff";
        TranslationEntityCodec.EncodedText encProse2 = TranslationEntityCodec.encode(
                changelog2, Collections.singletonList(new TranslationEntityCodec.EntitySpan(
                        0, changelog2.length(), null, "TL_messageEntityPre", null)));
        assertEquals("<e0>" + changelog2 + "</e0>", encProse2.markedText);

        // 2. Tagged <pre> with explicit language stays opaque (<x0/>)
        for (String lang : new String[]{"java", "bash"}) {
            String text = "hello world";
            TranslationEntityCodec.EncodedText enc = TranslationEntityCodec.encode(
                    text, Collections.singletonList(new TranslationEntityCodec.EntitySpan(
                            0, text.length(), null, "TL_messageEntityPre", lang)));
            assertEquals("Tagged <pre lang=" + lang + "> must remain opaque", "<x0/>", enc.markedText);
        }

        // 3. Untagged <pre> containing source code, JSON, or shell commands stays opaque (<x0/>)
        String[] codeSnippets = new String[]{
                "public static void main(String[] args) {\n    System.out.println(1);\n}",
                "{\"a\": 1, \"b\": true}",
                "$ git status && adb devices"
        };
        for (String snippet : codeSnippets) {
            TranslationEntityCodec.EncodedText enc = TranslationEntityCodec.encode(
                    snippet, Collections.singletonList(new TranslationEntityCodec.EntitySpan(
                            0, snippet.length(), null, "TL_messageEntityPre", "")));
            assertEquals("Code snippet must remain opaque: " + snippet, "<x0/>", enc.markedText);
        }

        // 4. Inline <code> ALWAYS stays opaque (<x0/>)
        String inlineCode = "Run status now";
        TranslationEntityCodec.EncodedText encCode = TranslationEntityCodec.encode(
                inlineCode, Collections.singletonList(new TranslationEntityCodec.EntitySpan(
                        4, "status".length(), null, "TL_messageEntityCode")));
        assertEquals("Run <x0/> now", encCode.markedText);
    }
}
