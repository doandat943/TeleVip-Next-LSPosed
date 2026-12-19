package com.magiii.televipnext.features.ai.ui;

import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiResponse;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiResponseSubPagesTest {

    @Test
    public void extractNonceTagAndStripCleanly() {
        String msgTag = AiModelUtil.randomDataTag("msg_data_");
        String wrappedMsg = "Recent chat context:\nAlice: hi\n\nTarget message:\n"
                + AiModelUtil.wrapWithTag(msgTag, "Hello world!");

        assertEquals(msgTag, AiResponseSubPages.extractNonceTag(wrappedMsg));
        assertNull(AiResponseSubPages.extractNonceTag("Plain user message without tags"));
        assertNull(AiResponseSubPages.extractNonceTag(null));

        String displayMsg = AiModelUtil.stripLeakedNonceTags(wrappedMsg).trim();
        assertFalse(displayMsg.contains("<" + msgTag + ">"));
        assertFalse(displayMsg.contains("</" + msgTag + ">"));
        assertTrue(displayMsg.contains("Hello world!"));

        String dataTag = AiModelUtil.randomDataTag();
        String wrappedData = AiModelUtil.wrapWithTag(dataTag, "Bonjour le monde");
        assertEquals(dataTag, AiResponseSubPages.extractNonceTag(wrappedData));
        String displayData = AiModelUtil.stripLeakedNonceTags(wrappedData).trim();
        assertEquals("Bonjour le monde", displayData);

        // Auto-prepended chat history must be separated cleanly from editable prompt text
        String prefix = AiResponseSubPages.extractLeadingContextPrefix(wrappedMsg);
        assertEquals("Recent chat context:\nAlice: hi\n\nTarget message:\n", prefix);
        assertEquals("Hello world!", AiResponseSubPages.extractCleanUserPrompt(wrappedMsg));
        assertEquals("", AiResponseSubPages.extractLeadingContextPrefix("Plain follow-up"));
        assertEquals("Plain follow-up", AiResponseSubPages.extractCleanUserPrompt("Plain follow-up"));

        // Display quote strips both chat history and action-template boilerplate
        String templatedPrompt = "Recent chat context:\nAlice: hi\n\nTarget message:\nSummarize the following message:\n"
                + AiModelUtil.wrapWithTag(msgTag, "The test version shall rise.");
        assertEquals("The test version shall rise.",
                AiResponseSubPages.extractDisplayUserQuote(templatedPrompt));
        assertEquals("Plain follow-up", AiResponseSubPages.extractDisplayUserQuote("Plain follow-up"));

        // Max token slider stops map cleanly
        assertEquals(0, AiResponseSubPages.nearestMaxTokenStopIndex(null));
        assertEquals("Auto", AiResponseSubPages.formatMaxTokensStop(0, "Auto"));
        assertEquals("4k", AiResponseSubPages.formatMaxTokensStop(
                AiResponseSubPages.nearestMaxTokenStopIndex(4096), "Auto"));
    }

    @Test
    public void normalizeSessionOverridesClampAndRejectInvalid() {
        assertEquals(Float.valueOf(0.7f), AiResponseSubPages.normalizeSessionTemperature("0.74"));
        assertEquals(Float.valueOf(2.0f), AiResponseSubPages.normalizeSessionTemperature("5.5"));
        assertEquals(Float.valueOf(0.0f), AiResponseSubPages.normalizeSessionTemperature("-1.0"));
        assertNull(AiResponseSubPages.normalizeSessionTemperature(""));
        assertNull(AiResponseSubPages.normalizeSessionTemperature("NaN"));

        assertEquals(Integer.valueOf(4096), AiResponseSubPages.normalizeSessionMaxTokens("4096"));
        assertEquals(Integer.valueOf(131072), AiResponseSubPages.normalizeSessionMaxTokens("999999"));
        assertNull(AiResponseSubPages.normalizeSessionMaxTokens("0"));
        assertNull(AiResponseSubPages.normalizeSessionMaxTokens("-5"));

        // Inline tap-to-edit step parsers for Temperature & Max Tokens sliders
        assertEquals(Integer.valueOf(0), AiResponseSubPages.parseTemperatureStepInput("0"));
        assertEquals(Integer.valueOf(7), AiResponseSubPages.parseTemperatureStepInput("0.7"));
        assertEquals(Integer.valueOf(12), AiResponseSubPages.parseTemperatureStepInput("1,2"));
        assertEquals(Integer.valueOf(20), AiResponseSubPages.parseTemperatureStepInput("4.5"));
        assertNull(AiResponseSubPages.parseTemperatureStepInput("abc"));

        assertEquals(Integer.valueOf(0), AiResponseSubPages.parseMaxTokensStopInput("0"));
        assertEquals(Integer.valueOf(AiResponseSubPages.nearestMaxTokenStopIndex(4096)),
                AiResponseSubPages.parseMaxTokensStopInput("4k"));
        assertEquals(Integer.valueOf(AiResponseSubPages.nearestMaxTokenStopIndex(8192)),
                AiResponseSubPages.parseMaxTokensStopInput("8,192"));
        assertNull(AiResponseSubPages.parseMaxTokensStopInput(""));
    }

    @Test
    public void launchSpecSupportsPreflightExplicitModelAndLanguageBuilder() {
        AiModelRef ref = new AiModelRef("openai", "gpt-4.1");
        AiResponseSheet.ContextConfig ctxCfg = new AiResponseSheet.ContextConfig(
                10, 42L, (count, sender) -> null);

        AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                .title("AI Actions")
                .autoRun(false)
                .explicitModel(ref)
                .initialLanguageCode("vi")
                .languageSystemPromptBuilder(lang -> "Translate to " + lang)
                .contextConfig(ctxCfg)
                .userText("Test message")
                .build();

        assertFalse(spec.autoRun);
        assertEquals(ref, spec.explicitModel);
        assertEquals("vi", spec.initialLanguageCode);
        assertNotNull(spec.languageSystemPromptBuilder);
        assertEquals("Translate to Vietnamese", spec.languageSystemPromptBuilder.apply("Vietnamese"));
        assertEquals(10, spec.contextConfig.initialCount);
        assertEquals(42L, spec.contextConfig.messageSenderId);
    }

    @Test
    public void launchSpecInitialTurnRunnerForcesAutoRunAndCarriesResult() throws Exception {
        AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                .title("Voice Transcript")
                .autoRun(false)
                .taskSlot(AiTaskSlot.AUDIO_STT)
                .initialTurnRunner("voice_transcript", "Transcribing…", (model, localOnly, handle) ->
                        new AiResponseSheet.InitialTurnResult(
                                "Hello from voice",
                                "Voice message transcript:\nHello from voice",
                                new AiResponse("Hello from voice", "", "whisper-1", 850L, 0, 0, false),
                                AiTaskSlot.DEFAULT_CHAT))
                .build();

        assertTrue(spec.autoRun);
        assertEquals("voice_transcript", spec.initialTurnActionId);
        assertEquals("Transcribing…", spec.initialTurnStatusText);
        assertNotNull(spec.initialTurnRunner);

        AiResponseSheet.InitialTurnResult res = spec.initialTurnRunner.run(null, false, new AiCallHandle());
        assertEquals("Hello from voice", res.assistantText);
        assertEquals("Voice message transcript:\nHello from voice", res.sourceUserText);
        assertEquals(AiTaskSlot.DEFAULT_CHAT, res.nextFollowUpSlot);
        assertEquals("whisper-1", res.responseMeta.model);
        assertEquals(850L, res.responseMeta.latencyMs);
    }

    @Test
    public void reconcileTrailingUserTurnAppendsAssistantPlaceholder() {
        List<AiMessage> history = new ArrayList<>();
        history.add(AiMessage.user("Question"));
        AiResponseSheet.reconcileUnansweredTrailingUserTurn(history, "[Stopped]");
        assertEquals(2, history.size());
        assertEquals(AiMessage.ROLE_ASSISTANT, history.get(1).role);
        assertEquals("[Stopped]", history.get(1).text);
    }

    @Test
    public void unifiedSheetArchitectureHasNoIntermediateGateOrHiddenSlidersTray() throws Exception {
        Path root = Paths.get("src/main/java/com/magiii/televipnext/features/ai");
        if (!Files.exists(root)) {
            root = Paths.get("app/src/main/java/com/magiii/televipnext/features/ai");
        }
        String menuHooks = new String(
                Files.readAllBytes(root.resolve("hooks/AiMessageMenuHooks.java")), StandardCharsets.UTF_8);
        String responseSheet = new String(
                Files.readAllBytes(root.resolve("ui/AiResponseSheet.java")), StandardCharsets.UTF_8);

        assertFalse("Intermediate gate sheet must stay deleted", menuHooks.contains("showActionGateSheet"));
        assertFalse("Hidden bottom sliders tray must stay deleted", responseSheet.contains("optionsTrayHsv"));
    }
}
