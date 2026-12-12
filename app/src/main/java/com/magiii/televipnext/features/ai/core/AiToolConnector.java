package com.magiii.televipnext.features.ai.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modular external tool / Remote MCP (Streamable HTTP JSON-RPC 2.0) or REST Search connector.
 * Stored in {@link AiConfig.State#toolConnectors} with {@link #apiKey} encrypted at rest via
 * {@link AiKeyStore} and stripped on redacted backups.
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
            this.name = safeTrim(name);
            this.description = safeTrim(description);
            this.inputSchemaJson = safeTrim(inputSchemaJson);
        }

        public ToolSpec copy() {
            return new ToolSpec(name, description, inputSchemaJson);
        }

        public void normalize() {
            name = safeTrim(name);
            description = safeTrim(description);
            inputSchemaJson = safeTrim(inputSchemaJson);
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
        c.id = safeTrim(id);
        c.type = normalizeType(type);
        c.name = "";
        c.endpointUrl = "";
        c.apiKey = "";
        c.extraHeadersJson = "";
        c.defaultToolName = "web_search";
        c.enabled = true;
        c.discoveredTools = new ArrayList<>();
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
        c.discoveredTools = new ArrayList<>();
        if (discoveredTools != null) {
            for (ToolSpec ts : discoveredTools) {
                if (ts != null) c.discoveredTools.add(ts.copy());
            }
        }
        return c;
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.trim().isEmpty() && !AiKeyStore.isProtected(apiKey.trim());
    }

    public boolean isReady() {
        return enabled && endpointUrl != null && !endpointUrl.trim().isEmpty();
    }

    public boolean isMcp() {
        return TYPE_MCP_HTTP.equals(normalizeType(type));
    }

    public void normalize() {
        id = safeTrim(id);
        type = normalizeType(type);
        endpointUrl = safeTrim(endpointUrl);
        apiKey = safeTrim(apiKey);
        extraHeadersJson = safeTrim(extraHeadersJson);
        defaultToolName = safeTrim(defaultToolName);
        if (defaultToolName.isEmpty()) {
            defaultToolName = "web_search";
        }
        name = safeTrim(name);
        if (name.isEmpty()) {
            name = isMcp() ? "MCP Server" : "Web Search";
        }
        List<ToolSpec> clean = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        if (discoveredTools != null) {
            for (ToolSpec ts : discoveredTools) {
                if (ts == null) continue;
                ts.normalize();
                if (!ts.name.isEmpty() && !seen.contains(ts.name)) {
                    seen.add(ts.name);
                    clean.add(ts);
                }
            }
        }
        discoveredTools = clean;
    }

    public static String normalizeType(String raw) {
        if (raw == null) return TYPE_MCP_HTTP;
        String clean = raw.trim().toLowerCase(Locale.US);
        return TYPE_REST_SEARCH.equals(clean) ? TYPE_REST_SEARCH : TYPE_MCP_HTTP;
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }
}
