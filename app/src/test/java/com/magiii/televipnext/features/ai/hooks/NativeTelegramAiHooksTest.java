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

        assertEquals("TELEVIP_AI_ERROR", NativeTelegramAiHooks.formatNativeAiError(new RuntimeException()));
        assertEquals("TELEVIP_AI_ERROR: HTTP 403: Blocked",
                NativeTelegramAiHooks.formatNativeAiError(new RuntimeException("HTTP 403: Blocked\n")));

        // Telegram 13.4.6 InputAiComposeTone subclasses + legacy String tone
        assertEquals("formal", NativeTelegramAiHooks.extractToneDescriptor(" formal "));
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
