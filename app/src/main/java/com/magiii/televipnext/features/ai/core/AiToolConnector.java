package com.magiii.televipnext.features.ai.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Modular external tool / Remote MCP (Streamable HTTP JSON-RPC 2.0) or REST Search connector.
 * Stored in {@link AiConfig.State#toolConnectors} with secrets encrypted at rest via {@link AiKeyStore}.
 */
public final class AiToolConnector {

    /** Streamable HTTP JSON-RPC 2.0 Model Context Protocol server ({@code tools/list} + {@code tools/call}). */
    public static final String TYPE_MCP_HTTP = "mcp_http";
    /** Simple HTTPS REST search endpoint ({@code POST {"query": "..."}}). */
    public static final String TYPE_REST_SEARCH = "rest_search";

    public static final class ToolSpec {
        public String name = "";
        public String description = "";
        /** Raw JSON Schema object string for tool parameters (defaults to {@code {"type":"object"}}). */
        public String inputSchemaJson = "";

        public ToolSpec() {}

        public ToolSpec(String name, String description, String inputSchemaJson) {
            this.name = AiModelUtil.safeTrim(name);
            this.description = AiModelUtil.safeTrim(description);
            this.inputSchemaJson = AiModelUtil.safeTrim(inputSchemaJson);
        }

        public ToolSpec copy() {
            return new ToolSpec(name, description, inputSchemaJson);
        }

        public void normalize() {
            name = AiModelUtil.safeTrim(name);
            description = AiModelUtil.safeTrim(description);
            inputSchemaJson = AiModelUtil.safeTrim(inputSchemaJson);
        }
    }

    public String id = "";
    public String name = "";
    public String type = TYPE_MCP_HTTP;
    public String endpointUrl = "";
    /** Optional Bearer token / API key (encrypted via {@link AiKeyStore} at rest). */
    public String apiKey = "";
    /** Optional JSON object string of custom HTTP headers. */
    public String extraHeadersJson = "";
    /** Default tool name when type is REST search or before MCP tools/list discovery runs. */
    public String defaultToolName = "web_search";
    public boolean enabled = true;
    /** Cached tools returned by MCP {@code tools/list} discovery. */
    public List<ToolSpec> discoveredTools = new ArrayList<>();

    public static AiToolConnector createBlank(String id, String type) {
        AiToolConnector c = new AiToolConnector();
        c.id = AiModelUtil.safeTrim(id);
        c.type = normalizeType(type);
        return c;
    }

    public AiToolConnector copy() {
        AiToolConnector c = new AiToolConnector();
        c.id = id;
        c.name = name;
        c.type = type;
        c.endpointUrl = endpointUrl;
        c.apiKey = apiKey;
        c.extraHeadersJson = extraHeadersJson;
        c.defaultToolName = defaultToolName;
        c.enabled = enabled;
        if (discoveredTools != null) {
            for (ToolSpec ts : discoveredTools) {
                if (ts != null) c.discoveredTools.add(ts.copy());
            }
        }
        return c;
    }

    public boolean hasApiKey() {
        String k = AiModelUtil.safeTrim(apiKey);
        return !k.isEmpty() && !AiKeyStore.isProtected(k);
    }

    public boolean isReady() {
        return enabled && !AiModelUtil.safeTrim(endpointUrl).isEmpty();
    }

    public boolean isMcp() {
        return TYPE_MCP_HTTP.equals(type);
    }

    public void normalize() {
        id = AiModelUtil.safeTrim(id);
        type = normalizeType(type);
        endpointUrl = AiModelUtil.safeTrim(endpointUrl);
        apiKey = AiModelUtil.safeTrim(apiKey);
        extraHeadersJson = AiModelUtil.safeTrim(extraHeadersJson);
        defaultToolName = AiModelUtil.safeTrim(defaultToolName);
        if (defaultToolName.isEmpty()) {
            defaultToolName = "web_search";
        }
        name = AiModelUtil.safeTrim(name);
        if (name.isEmpty()) {
            name = isMcp() ? "MCP Server" : "Web Search";
        }
        List<ToolSpec> clean = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (discoveredTools != null) {
            for (ToolSpec ts : discoveredTools) {
                if (ts == null) continue;
                ts.normalize();
                if (!ts.name.isEmpty() && seen.add(ts.name)) {
                    clean.add(ts);
                }
            }
        }
        discoveredTools = clean;
    }

    private static String normalizeType(String raw) {
        String clean = AiModelUtil.safeTrim(raw).toLowerCase(Locale.US);
        return TYPE_REST_SEARCH.equals(clean) ? TYPE_REST_SEARCH : TYPE_MCP_HTTP;
    }
}
