package com.magiii.televipnext.features.ai.core;

/**
 * Completed AI response with optional extracted reasoning trace, token usage telemetry,
 * and whether the configured fallback model handled the request.
 */
public final class AiResponse {

    public final String text;
    public final String thinking;
    public final String model;
    public final String providerName;
    public final long latencyMs;
    public final int promptTokens;
    public final int completionTokens;
    public final boolean usedFallback;

    public AiResponse(
            String text,
            String thinking,
            String model,
            String providerName,
            long latencyMs,
            int promptTokens,
            int completionTokens) {
        this(text, thinking, model, providerName, latencyMs, promptTokens, completionTokens, false);
    }

    public AiResponse(
            String text,
            String thinking,
            String model,
            String providerName,
            long latencyMs,
            int promptTokens,
            int completionTokens,
            boolean usedFallback) {
        this.text = text != null ? text : "";
        this.thinking = thinking != null ? thinking : "";
        this.model = model != null ? model : "";
        this.providerName = providerName != null ? providerName : "";
        this.latencyMs = Math.max(0L, latencyMs);
        this.promptTokens = Math.max(0, promptTokens);
        this.completionTokens = Math.max(0, completionTokens);
        this.usedFallback = usedFallback;
    }

    public AiResponse withUsedFallback(boolean fallback) {
        if (this.usedFallback == fallback) return this;
        return new AiResponse(text, thinking, model, providerName, latencyMs,
                promptTokens, completionTokens, fallback);
    }
}
