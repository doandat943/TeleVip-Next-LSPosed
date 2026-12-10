package com.magiii.televipnext.features.ai.core;

/**
 * Streaming callback interface for SSE &amp; tool-calling responses in {@link AiHttpClient}.
 */
public interface AiStreamListener {
    default void onThinking(String thoughtDelta) {}
    default void onToolStep(AiToolStepEvent step) {}
    void onDelta(String textDelta);
    void onComplete(AiResponse response);
    void onError(Throwable error);
}
