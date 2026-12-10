package com.magiii.televipnext.features.ai.core;

/**
 * Standard JSON-Schema tool definition sent to LLM providers in native function-calling requests.
 */
public final class AiToolDefinition {

    public final String name;
    public final String description;
    /** Valid JSON Schema object string (e.g. {@code {"type":"object","properties":{...}}}). */
    public final String inputSchemaJson;

    public AiToolDefinition(String name, String description, String inputSchemaJson) {
        this.name = name != null ? name.trim() : "";
        this.description = description != null ? description.trim() : "";
        String schema = inputSchemaJson != null ? inputSchemaJson.trim() : "";
        this.inputSchemaJson = schema.startsWith("{") ? schema : "{\"type\":\"object\",\"properties\":{}}";
    }
}
