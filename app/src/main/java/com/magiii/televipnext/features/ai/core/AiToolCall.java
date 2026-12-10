package com.magiii.televipnext.features.ai.core;

/**
 * A single function/tool invocation requested by an LLM response.
 */
public final class AiToolCall {

    public final String id;
    public final String name;
    public final String argumentsJson;

    public AiToolCall(String id, String name, String argumentsJson) {
        this.id = id != null ? id.trim() : "";
        this.name = name != null ? name.trim() : "";
        String args = argumentsJson != null ? argumentsJson.trim() : "";
        this.argumentsJson = args.isEmpty() ? "{}" : args;
    }
}
