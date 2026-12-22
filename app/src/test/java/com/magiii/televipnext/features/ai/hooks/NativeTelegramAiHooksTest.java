package com.magiii.televipnext.features.ai.hooks;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NativeTelegramAiHooksTest {

    @Test
    public void nativeTelegramAiPrompts_reflectRequestedFlags() {
        String sum = NativeTelegramAiHooks.buildSummarizeSystemPrompt("vi", "professional");
        assertTrue(sum.contains("vi"));
        assertTrue(sum.contains("professional"));

        String comp = NativeTelegramAiHooks.buildComposeSystemPrompt(true, true, "en", "friendly");
        assertTrue(comp.contains("grammar"));
        assertTrue(comp.contains("emojis"));
        assertTrue(comp.contains("translate into en"));
        assertTrue(comp.contains("friendly"));

        String emptyErr = NativeTelegramAiHooks.formatNativeAiError(new RuntimeException());
        assertEquals("AI request failed", emptyErr);
        assertFalse(emptyErr.contains("TELEVIP_AI_"));

        String httpErr = NativeTelegramAiHooks.formatNativeAiError(new RuntimeException("HTTP 403: Blocked\n"));
        assertEquals("HTTP 403: Blocked", httpErr);
        assertFalse(httpErr.contains("TELEVIP_AI_"));

        String privacyMsg = NativeTelegramAiHooks.resolvePrivacyBlockedMessage();
        assertFalse(privacyMsg.trim().isEmpty());
        assertFalse(privacyMsg.contains("TELEVIP_AI_"));

        // InputAiComposeTone subclasses
        assertEquals("", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String tone = null;
        }));
        assertEquals("casual", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String tone = "casual";
        }));
        assertEquals("custom:Write like a pirate", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String custom_prompt = "Write like a pirate";
        }));
        assertEquals("concise", NativeTelegramAiHooks.extractToneDescriptor(new Object() {
            final String slug = "concise";
        }));
        String customComp = NativeTelegramAiHooks.buildComposeSystemPrompt(
                false, false, null, "custom:Write like a pirate");
        assertTrue(customComp.contains("Write like a pirate"));
        assertFalse(customComp.contains("custom:"));
    }
}
