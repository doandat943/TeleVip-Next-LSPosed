package com.magiii.televipnext.features.ai.actions;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.util.regex.Pattern;

/**
 * Typed reply tone catalog used by {@link AiAction} templates referencing {@code {{tone}}}.
 */
public enum AiReplyTone {
    NEUTRAL("neutral", Keys.AiToneNeutral, "neutral, balanced, and clear"),
    FRIENDLY("friendly", Keys.AiToneFriendly, "warm, friendly, and approachable"),
    FORMAL("formal", Keys.AiToneFormal, "formal, polite, and professional"),
    CONCISE("concise", Keys.AiToneConcise, "concise, direct, and brief"),
    CASUAL("casual", Keys.AiToneCasual, "casual, relaxed, and conversational");

    private static final Pattern TONE_PLACEHOLDER = Pattern.compile("\\{\\{\\s*tone\\s*\\}\\}");

    public final String id;
    public final String labelKey;
    public final String promptDescriptor;

    AiReplyTone(String id, String labelKey, String promptDescriptor) {
        this.id = id;
        this.labelKey = labelKey;
        this.promptDescriptor = promptDescriptor;
    }

    public String getDisplayLabel() {
        return Translator.getOrDefault(labelKey, capitalizeId());
    }

    private String capitalizeId() {
        return id.isEmpty() ? id : (Character.toUpperCase(id.charAt(0)) + id.substring(1));
    }

    public static AiReplyTone fromId(String rawId) {
        if (rawId == null) return NEUTRAL;
        String needle = rawId.trim();
        for (AiReplyTone tone : values()) {
            if (tone.id.equalsIgnoreCase(needle) || tone.name().equalsIgnoreCase(needle)) {
                return tone;
            }
        }
        return NEUTRAL;
    }

    public static boolean templateUsesTone(String template) {
        return template != null && !template.isEmpty() && TONE_PLACEHOLDER.matcher(template).find();
    }

    public static boolean actionUsesTone(AiAction action) {
        if (action == null) return false;
        return templateUsesTone(action.systemPrompt) || templateUsesTone(action.userPromptTemplate);
    }
}
