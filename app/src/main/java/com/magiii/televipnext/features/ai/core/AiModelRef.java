package com.magiii.televipnext.features.ai.core;

import java.util.Objects;

/**
 * Lightweight serializable reference identifying a specific model inside an {@link AiProvider}.
 */
public final class AiModelRef {

    public String providerId = "";
    public String modelId = "";

    public AiModelRef() {}

    public AiModelRef(String providerId, String modelId) {
        this.providerId = AiModelUtil.safeTrim(providerId);
        this.modelId = AiModelUtil.safeTrim(modelId);
    }

    public boolean isEmpty() {
        return AiModelUtil.safeTrim(providerId).isEmpty() || AiModelUtil.safeTrim(modelId).isEmpty();
    }

    public void normalize() {
        providerId = AiModelUtil.safeTrim(providerId);
        modelId = AiModelUtil.safeTrim(modelId);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AiModelRef)) return false;
        AiModelRef that = (AiModelRef) o;
        return Objects.equals(providerId, that.providerId)
                && Objects.equals(modelId, that.modelId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(providerId, modelId);
    }

    @Override
    public String toString() {
        return (providerId != null ? providerId : "") + "::" + (modelId != null ? modelId : "");
    }
}
