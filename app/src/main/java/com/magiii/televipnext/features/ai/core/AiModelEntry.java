package com.magiii.televipnext.features.ai.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A single model configured under an {@link AiProvider}.
 * <p>
 * Capabilities ({@code vision}, {@code reasoning}, {@code audio}, {@code tools}) are declared
 * explicitly by the user or parsed from standard API metadata returned by {@code /models} —
 * never guessed from model name strings. Optional generation overrides ({@code reasoningMode=auto},
 * {@code temperature=null}, {@code maxTokens=null}) are omitted from wire requests so each
 * official SDK/API uses its own server default.
 */
public final class AiModelEntry {

    public static final String REASONING_AUTO = "auto";
    public static final String REASONING_OFF = "off";
    public static final String REASONING_LOW = "low";
    public static final String REASONING_MEDIUM = "medium";
    public static final String REASONING_HIGH = "high";

    public static final String CAP_VISION = "vision";
    public static final String CAP_REASONING = "reasoning";
    public static final String CAP_AUDIO = "audio";
    public static final String CAP_TOOLS = "tools";

    public static final List<String> ALL_CAPABILITIES = Collections.unmodifiableList(
            Arrays.asList(CAP_VISION, CAP_REASONING, CAP_AUDIO, CAP_TOOLS));

    public String id = "";
    public String displayName = "";
    public boolean enabled = true;
    public List<String> capabilities = new ArrayList<>();
    public String reasoningMode = REASONING_AUTO;
    /** Optional temperature override; {@code null} omits the field so the server uses its default. */
    public Float temperature = null;
    /** Optional max-tokens override; {@code null} omits the field (except Anthropic where required). */
    public Integer maxTokens = null;

    public static AiModelEntry create(String modelId) {
        return create(modelId, "");
    }

    public static AiModelEntry create(String modelId, String displayName) {
        AiModelEntry m = new AiModelEntry();
        m.id = safeTrim(modelId);
        m.displayName = safeTrim(displayName);
        m.enabled = true;
        m.reasoningMode = REASONING_AUTO;
        m.temperature = null;
        m.maxTokens = null;
        return m;
    }

    public AiModelEntry copy() {
        AiModelEntry c = new AiModelEntry();
        c.id = id;
        c.displayName = displayName;
        c.enabled = enabled;
        c.capabilities = capabilities != null ? new ArrayList<>(capabilities) : new ArrayList<>();
        c.reasoningMode = reasoningMode;
        c.temperature = temperature;
        c.maxTokens = maxTokens;
        return c;
    }

    public String getEffectiveName() {
        String dn = safeTrim(displayName);
        return !dn.isEmpty() ? dn : safeTrim(id);
    }

    public boolean hasCapability(String capability) {
        if (capability == null || capabilities == null) return false;
        String clean = capability.trim().toLowerCase(Locale.US);
        for (String c : capabilities) {
            if (clean.equals(c)) return true;
        }
        return false;
    }

    public void setCapability(String capability, boolean active) {
        if (capability == null) return;
        String clean = capability.trim().toLowerCase(Locale.US);
        if (!ALL_CAPABILITIES.contains(clean)) return;
        if (capabilities == null) capabilities = new ArrayList<>();
        capabilities.remove(clean);
        if (active) {
            capabilities.add(clean);
        }
    }

    public void normalize() {
        id = safeTrim(id);
        displayName = safeTrim(displayName);
        if (displayName.equals(id)) {
            displayName = "";
        }
        List<String> cleanCaps = new ArrayList<>();
        if (capabilities != null) {
            for (String c : capabilities) {
                if (c == null) continue;
                String norm = c.trim().toLowerCase(Locale.US);
                if (ALL_CAPABILITIES.contains(norm) && !cleanCaps.contains(norm)) {
                    cleanCaps.add(norm);
                }
            }
        }
        capabilities = cleanCaps;
        reasoningMode = normalizeReasoningMode(reasoningMode);
        if (temperature != null) {
            float clamped = Math.max(0f, Math.min(2f, temperature));
            temperature = Math.round(clamped * 10f) / 10f;
        }
        if (maxTokens != null) {
            if (maxTokens <= 0) {
                maxTokens = null;
            } else if (maxTokens > 131072) {
                maxTokens = 131072;
            }
        }
    }

    public static String normalizeReasoningMode(String raw) {
        if (raw == null) return REASONING_AUTO;
        String clean = raw.trim().toLowerCase(Locale.US);
        switch (clean) {
            case REASONING_OFF:
            case REASONING_LOW:
            case REASONING_MEDIUM:
            case REASONING_HIGH:
                return clean;
            default:
                return REASONING_AUTO;
        }
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }
}
