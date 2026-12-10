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
        this.providerId = providerId != null ? providerId.trim() : "";
        this.modelId = modelId != null ? modelId.trim() : "";
    }

    public static AiModelRef of(String providerId, String modelId) {
        return new AiModelRef(providerId, modelId);
    }

    public boolean isEmpty() {
        return providerId == null || providerId.trim().isEmpty()
                || modelId == null || modelId.trim().isEmpty();
    }

    public AiModelRef copy() {
        return new AiModelRef(providerId, modelId);
    }

    public void normalize() {
        providerId = providerId != null ? providerId.trim() : "";
        modelId = modelId != null ? modelId.trim() : "";
    }

    public String toKey() {
        return (providerId != null ? providerId : "") + "::" + (modelId != null ? modelId : "");
    }

    public static AiModelRef parseKey(String raw) {
        if (raw == null) return null;
        int idx = raw.indexOf("::");
        if (idx <= 0 || idx + 2 >= raw.length()) return null;
        AiModelRef ref = new AiModelRef(raw.substring(0, idx), raw.substring(idx + 2));
        return ref.isEmpty() ? null : ref;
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
        return toKey();
    }
}
