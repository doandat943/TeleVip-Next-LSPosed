package com.magiii.televipnext.features.ai.core;

import java.util.Locale;

/**
 * Standard wire protocols supported by TeleVip AI Core.
 */
public enum AiProtocol {
    OPENAI_RESPONSES("openai_responses", "OpenAI Responses", "https://api.openai.com/v1"),
    OPENAI_CHAT_COMPLETIONS("openai_chat", "OpenAI Chat Completions", "https://api.openai.com/v1"),
    ANTHROPIC("anthropic", "Anthropic Claude", "https://api.anthropic.com/v1"),
    GEMINI_NATIVE("gemini_native", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta");

    public final String id;
    public final String displayName;
    public final String defaultBaseUrl;

    AiProtocol(String id, String displayName, String defaultBaseUrl) {
        this.id = id;
        this.displayName = displayName;
        this.defaultBaseUrl = defaultBaseUrl;
    }

    public static AiProtocol fromId(String raw) {
        String clean = AiModelUtil.safeTrim(raw).toLowerCase(Locale.US);
        if (clean.isEmpty()) return OPENAI_RESPONSES;
        for (AiProtocol p : values()) {
            if (p.id.equals(clean)) return p;
        }
        return OPENAI_RESPONSES;
    }

    public static boolean isAnyDefaultBaseUrl(String url) {
        String clean = AiModelUtil.stripTrailingSlashes(url);
        if (clean.isEmpty()) return true;
        for (AiProtocol p : values()) {
            if (p.defaultBaseUrl.equalsIgnoreCase(clean)) return true;
        }
        return false;
    }
}
