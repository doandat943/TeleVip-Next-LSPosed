package com.magiii.televipnext.features.ai.core;

/**
 * Single conversation message for {@link AiRequest}, optionally carrying a base64-encoded image
 * for multimodal Vision/OCR models across OpenAI, Anthropic, and Gemini protocols.
 */
public final class AiMessage {

    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";

    public final String role;
    public final String text;
    public final String imageBase64;
    public final String imageMimeType;

    public AiMessage(String role, String text) {
        this(role, text, null, null);
    }

    public AiMessage(String role, String text, String imageBase64, String imageMimeType) {
        this.role = role != null ? role : ROLE_USER;
        this.text = text != null ? text : "";
        this.imageBase64 = imageBase64;
        this.imageMimeType = imageMimeType;
    }

    public static AiMessage user(String text) {
        return new AiMessage(ROLE_USER, text);
    }

    public static AiMessage userWithImage(String text, String imageBase64, String mimeType) {
        return new AiMessage(ROLE_USER, text, imageBase64, mimeType != null ? mimeType : "image/jpeg");
    }

    public static AiMessage assistant(String text) {
        return new AiMessage(ROLE_ASSISTANT, text);
    }

    public boolean hasImage() {
        return imageBase64 != null && !imageBase64.isEmpty();
    }
}
