package com.magiii.televipnext.features.ai.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Decoupled AI API provider connection vault owning {@code 1 -> N} {@link AiModelEntry} models.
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
        p.id = AiModelUtil.safeTrim(providerId);
        p.protocol = proto.id;
        p.baseUrl = proto.defaultBaseUrl;
        return p;
    }

    AiProvider copyConnectionOnly() {
        AiProvider c = new AiProvider();
        c.id = id;
        c.name = name;
        c.protocol = protocol;
        c.baseUrl = baseUrl;
        c.apiKeys = apiKeys;
        c.extraHeadersJson = extraHeadersJson;
        c.enabled = enabled;
        return c;
    }

    public AiProvider copy() {
        AiProvider c = copyConnectionOnly();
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
        String raw = AiModelUtil.safeTrim(apiKeys);
        if (raw.isEmpty()) return out;
        for (String part : raw.split("[,\\r\\n]+")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !AiKeyStore.isProtected(trimmed) && !out.contains(trimmed)) {
                out.add(trimmed);
            }
        }
        return out;
    }

    public boolean hasApiKey() {
        String raw = AiModelUtil.safeTrim(apiKeys);
        if (raw.isEmpty()) return false;
        for (String part : raw.split("[,\\r\\n]+")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !AiKeyStore.isProtected(trimmed)) {
                return true;
            }
        }
        return false;
    }

    public boolean isLocalEndpoint() {
        return AiModelUtil.isLocalUrl(baseUrl);
    }

    public boolean isConnectionReady() {
        return enabled && !AiModelUtil.safeTrim(baseUrl).isEmpty() && (hasApiKey() || isLocalEndpoint());
    }

    public boolean hasAnyReadyModel() {
        if (!isConnectionReady()) return false;
        for (AiModelEntry m : models) {
            if (m.enabled && !m.id.isEmpty()) return true;
        }
        return false;
    }

    public AiModelEntry findModel(String modelId) {
        String needle = AiModelUtil.safeTrim(modelId);
        if (needle.isEmpty()) return null;
        for (AiModelEntry m : models) {
            if (needle.equals(m.id)) return m;
        }
        return null;
    }

    public List<AiModelEntry> getEnabledModels() {
        List<AiModelEntry> out = new ArrayList<>();
        for (AiModelEntry m : models) {
            if (m.enabled && !m.id.isEmpty()) {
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
        for (int i = 0; i < models.size(); i++) {
            if (copy.id.equals(models.get(i).id)) {
                models.set(i, copy);
                return;
            }
        }
        models.add(copy);
    }

    public boolean removeModel(String modelId) {
        if (modelId == null) return false;
        String needle = modelId.trim();
        return models.removeIf(m -> needle.equals(m.id));
    }

    public void normalize() {
        id = AiModelUtil.safeTrim(id);
        AiProtocol proto = resolveProtocol();
        protocol = proto.id;
        baseUrl = AiModelUtil.normalizeBaseUrl(baseUrl, proto);
        if (baseUrl.isEmpty()) {
            baseUrl = proto.defaultBaseUrl;
        }
        apiKeys = AiModelUtil.safeTrim(apiKeys);
        extraHeadersJson = AiModelUtil.safeTrim(extraHeadersJson);
        name = AiModelUtil.safeTrim(name);
        if (name.isEmpty()) {
            name = proto.displayName;
        }
        List<AiModelEntry> cleanModels = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        if (models != null) {
            for (AiModelEntry m : models) {
                if (m == null) continue;
                m.normalize();
                if (!m.id.isEmpty() && seenIds.add(m.id)) {
                    cleanModels.add(m);
                }
            }
        }
        models = cleanModels;
    }
}
