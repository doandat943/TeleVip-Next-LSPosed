package com.magiii.televipnext.features.ai.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable AI completion request routed through {@link AiHttpClient}.
 */
public final class AiRequest {

    public final AiResolvedModel model;
    public final AiTaskSlot taskSlot;
    public final String systemPrompt;
    public final List<AiMessage> messages;
    public final Float temperatureOverride;
    public final String reasoningOverride;
    public final Integer maxTokensOverride;
    public final boolean quickTimeout;
    public final boolean allowFallback;
    public final boolean localOnly;

    private AiRequest(Builder b) {
        this.model = b.model != null ? b.model.copy() : null;
        this.taskSlot = b.taskSlot != null ? b.taskSlot : AiTaskSlot.DEFAULT_CHAT;
        this.systemPrompt = b.systemPrompt != null ? b.systemPrompt : "";
        this.messages = Collections.unmodifiableList(new ArrayList<>(b.messages));
        this.temperatureOverride = b.temperatureOverride;
        this.reasoningOverride = b.reasoningOverride;
        this.maxTokensOverride = b.maxTokensOverride;
        this.quickTimeout = b.quickTimeout;
        this.allowFallback = b.allowFallback;
        this.localOnly = b.localOnly;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private AiResolvedModel model;
        private AiTaskSlot taskSlot = AiTaskSlot.DEFAULT_CHAT;
        private String systemPrompt = "";
        private final List<AiMessage> messages = new ArrayList<>();
        private Float temperatureOverride;
        private String reasoningOverride;
        private Integer maxTokensOverride;
        private boolean quickTimeout = false;
        private boolean allowFallback = true;
        private boolean localOnly = false;

        public Builder model(AiResolvedModel model) {
            this.model = model;
            return this;
        }

        public Builder taskSlot(AiTaskSlot slot) {
            this.taskSlot = slot;
            return this;
        }

        public Builder systemPrompt(String prompt) {
            this.systemPrompt = prompt;
            return this;
        }

        public Builder addMessage(AiMessage msg) {
            if (msg != null) this.messages.add(msg);
            return this;
        }

        public Builder messages(List<AiMessage> list) {
            this.messages.clear();
            if (list != null) this.messages.addAll(list);
            return this;
        }

        public Builder userText(String text) {
            this.messages.add(AiMessage.user(text));
            return this;
        }

        public Builder temperature(Float temperature) {
            this.temperatureOverride = temperature;
            return this;
        }

        public Builder reasoning(String reasoningMode) {
            this.reasoningOverride = reasoningMode;
            return this;
        }

        public Builder maxTokens(Integer maxTokens) {
            this.maxTokensOverride = maxTokens;
            return this;
        }

        public Builder quickTimeout(boolean quick) {
            this.quickTimeout = quick;
            return this;
        }

        public Builder allowFallback(boolean allow) {
            this.allowFallback = allow;
            return this;
        }

        public Builder localOnly(boolean localOnly) {
            this.localOnly = localOnly;
            return this;
        }

        public AiRequest build() {
            return new AiRequest(this);
        }
    }
}
