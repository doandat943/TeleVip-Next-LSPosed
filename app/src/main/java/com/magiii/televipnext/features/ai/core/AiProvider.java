package com.magiii.televipnext.features.ai.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Decoupled AI API provider connection vault owning {@code 1 -> N} {@link AiModelEntry} models.
 * <p>
 * Stores endpoint, standard protocol, encrypted API key pool (supporting round-robin rotation
 * and failover), optional custom headers, and the user's enabled model catalog for this provider.
 */
public final class AiProvider {

    public String id = "";
    public String name = "";
    public String protocol = AiProtocol.OPENAI_RESPONSES.id;
    public String baseUrl = AiProtocol.OPENAI_RESPONSES.defaultBaseUrl;
    /** Raw comma/newline-separated API keys (stored encrypted at rest in prefs, decrypted in memory). */
    public String apiKeys = "";
    /** Optional JSON object string of custom HTTP headers. */
    public String extraHeadersJson = "";
    public boolean enabled = true;
    public List<AiModelEntry> models = new ArrayList<>();

    public static AiProvider createBlank(String providerId, AiProtocol protocol) {
        AiProtocol proto = protocol != null ? protocol : AiProtocol.OPENAI_RESPONSES;
        AiProvider p = new AiProvider();
        p.id = safeTrim(providerId);
        p.name = "";
        p.protocol = proto.id;
        p.baseUrl = proto.defaultBaseUrl;
        p.apiKeys = "";
        p.extraHeadersJson = "";
        p.enabled = true;
        p.models = new ArrayList<>();
        return p;
    }

    public AiProvider copy() {
        AiProvider c = new AiProvider();
        c.id = id;
        c.name = name;
        c.protocol = protocol;
        c.baseUrl = baseUrl;
        c.apiKeys = apiKeys;
        c.extraHeadersJson = extraHeadersJson;
        c.enabled = enabled;
        c.models = new ArrayList<>();
        if (models != null) {
            for (AiModelEntry m : models) {
                if (m != null) c.models.add(m.copy());
            }
        }
        return c;
    }

    public AiProtocol resolveProtocol() {
        return AiProtocol.fromId(protocol);
    }

    public List<String> getApiKeyPool() {
        List<String> out = new ArrayList<>();
        if (apiKeys == null || apiKeys.trim().isEmpty()) return out;
        String[] parts = apiKeys.split("[,\\r\\n]+");
        for (String part : parts) {
            String trimmed = part != null ? part.trim() : "";
            if (!trimmed.isEmpty() && !AiKeyStore.isProtected(trimmed) && !out.contains(trimmed)) {
                out.add(trimmed);
            }
        }
        return out;
    }

    public boolean hasApiKey() {
        return !getApiKeyPool().isEmpty();
    }

    public boolean isLocalEndpoint() {
        return AiModelUtil.isLocalUrl(baseUrl);
    }

    public boolean isConnectionReady() {
        if (!enabled) return false;
        if (baseUrl == null || baseUrl.trim().isEmpty()) return false;
        return hasApiKey() || isLocalEndpoint();
    }

    public boolean hasAnyReadyModel() {
        if (!isConnectionReady() || models == null) return false;
        for (AiModelEntry m : models) {
            if (m != null && m.enabled && m.id != null && !m.id.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public AiModelEntry findModel(String modelId) {
        if (modelId == null || modelId.trim().isEmpty() || models == null) return null;
        String needle = modelId.trim();
        for (AiModelEntry m : models) {
            if (m != null && needle.equals(m.id)) {
                return m;
            }
        }
        return null;
    }

    public List<AiModelEntry> getEnabledModels() {
        List<AiModelEntry> out = new ArrayList<>();
        if (models == null) return out;
        for (AiModelEntry m : models) {
            if (m != null && m.enabled && m.id != null && !m.id.trim().isEmpty()) {
                out.add(m);
            }
        }
        return out;
    }

    public void upsertModel(AiModelEntry entry) {
        if (entry == null) return;
        AiModelEntry copy = entry.copy();
        copy.normalize();
        if (copy.id.isEmpty()) return;
        if (models == null) models = new ArrayList<>();
        for (int i = 0; i < models.size(); i++) {
            AiModelEntry cur = models.get(i);
            if (cur != null && copy.id.equals(cur.id)) {
                models.set(i, copy);
                return;
            }
        }
        models.add(copy);
    }

    public boolean removeModel(String modelId) {
        if (modelId == null || models == null) return false;
        String needle = modelId.trim();
        return models.removeIf(m -> m != null && needle.equals(m.id));
    }

    public void normalize() {
        id = safeTrim(id);
        AiProtocol proto = resolveProtocol();
        protocol = proto.id;
        baseUrl = AiModelUtil.normalizeBaseUrl(baseUrl, proto);
        if (baseUrl.isEmpty()) {
            baseUrl = proto.defaultBaseUrl;
        }
        apiKeys = safeTrim(apiKeys);
        extraHeadersJson = safeTrim(extraHeadersJson);
        name = safeTrim(name);
        if (name.isEmpty()) {
            name = proto.displayName;
        }
        List<AiModelEntry> cleanModels = new ArrayList<>();
        List<String> seenIds = new ArrayList<>();
        if (models != null) {
            for (AiModelEntry m : models) {
                if (m == null) continue;
                m.normalize();
                if (!m.id.isEmpty() && !seenIds.contains(m.id)) {
                    seenIds.add(m.id);
                    cleanModels.add(m);
                }
            }
        }
        models = cleanModels;
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }
}
