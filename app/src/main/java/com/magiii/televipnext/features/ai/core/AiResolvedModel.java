package com.magiii.televipnext.features.ai.core;

import java.util.List;

/**
 * Runtime execution binding pairing an {@link AiProvider} connection with one concrete
 * {@link AiModelEntry}. Used by {@link AiHttpClient}, {@link com.magiii.televipnext.features.ai.media.AiSttEngine},
 * and UI model pickers without duplicating provider credentials across models.
 */
public final class AiResolvedModel {

    public final AiProvider provider;
    public final AiModelEntry model;

    public AiResolvedModel(AiProvider provider, AiModelEntry model) {
        if (provider == null || model == null) {
            throw new IllegalArgumentException("provider and model must be non-null");
        }
        this.provider = provider.copy();
        this.provider.normalize();
        this.model = model.copy();
        this.model.normalize();
    }

    public AiResolvedModel copy() {
        return new AiResolvedModel(provider, model);
    }

    public AiModelRef toRef() {
        return new AiModelRef(provider.id, model.id);
    }

    public String getProviderId() {
        return provider.id;
    }

    public String getProviderName() {
        return provider.name;
    }

    public String getModelId() {
        return model.id;
    }

    public String getModelDisplayName() {
        return model.getEffectiveName();
    }

    public String getDisplayLabel() {
        String mn = getModelDisplayName();
        String pn = getProviderName();
        if (pn.isEmpty() || pn.equals(mn)) return mn;
        return mn + " · " + pn;
    }

    public AiProtocol resolveProtocol() {
        return provider.resolveProtocol();
    }

    public String getBaseUrl() {
        return provider.baseUrl;
    }

    public List<String> getApiKeyPool() {
        return provider.getApiKeyPool();
    }

    public boolean hasApiKey() {
        return provider.hasApiKey();
    }

    public boolean isLocalEndpoint() {
        return provider.isLocalEndpoint();
    }

    public String getExtraHeadersJson() {
        return provider.extraHeadersJson;
    }

    public String getReasoningMode() {
        return model.reasoningMode;
    }

    public Float getTemperature() {
        return model.temperature;
    }

    public Integer getMaxTokens() {
        return model.maxTokens;
    }

    public boolean isReady() {
        return provider.isConnectionReady() && model.enabled && !model.id.isEmpty();
    }
}
