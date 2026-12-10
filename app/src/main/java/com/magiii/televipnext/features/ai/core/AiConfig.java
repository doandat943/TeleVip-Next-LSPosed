package com.magiii.televipnext.features.ai.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Single source of truth for TeleVip AI Platform configuration (Schema v2):
 * <ul>
 *     <li>Decoupled {@code Provider (1) -> Models (N)} catalog with API keys encrypted at rest
 *         via {@link AiKeyStore}.</li>
 *     <li>Per-task default model routing ({@link AiTaskSlot} -&gt; {@link AiModelRef}) with
 *         optional global {@link State#fallbackModel} failover and MRU {@link State#recentModels}.</li>
 *     <li>Modular {@link AiToolConnector} (Remote MCP / REST Search) connectors.</li>
 *     <li>Global privacy &amp; runtime guards (Secret Chat block, Hidden Chats block, thinking strip, concurrency).</li>
 * </ul>
 */
public final class AiConfig {

    public static final int SCHEMA_VERSION = 2;
    public static final int MAX_RECENT_MODELS = 8;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final AtomicInteger VERSION = new AtomicInteger(1);
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private static volatile State cachedState;

    private AiConfig() {}

    public static final class State {
        public int schemaVersion = SCHEMA_VERSION;
        public List<AiProvider> providers = new ArrayList<>();
        public Map<String, AiModelRef> taskRoutes = new LinkedHashMap<>();
        public AiModelRef fallbackModel = null;
        public List<AiModelRef> recentModels = new ArrayList<>();
        public List<AiToolConnector> toolConnectors = new ArrayList<>();

        // Privacy & limits
        public boolean blockSecretChats = true;
        public boolean blockHiddenChats = true;
        public int maxConcurrency = 4;

        // Native Telegram & input integrations
        public boolean replaceNativeTelegramAi = true;
        public boolean hijackNativeTranscribe = true;
        public boolean sttCleanupPass = false;
        public boolean enableVoiceDictation = false;

        public State copy() {
            State c = new State();
            c.schemaVersion = SCHEMA_VERSION;
            c.providers = new ArrayList<>();
            if (providers != null) {
                for (AiProvider p : providers) {
                    if (p != null) c.providers.add(p.copy());
                }
            }
            c.taskRoutes = new LinkedHashMap<>();
            if (taskRoutes != null) {
                for (Map.Entry<String, AiModelRef> e : taskRoutes.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        c.taskRoutes.put(e.getKey(), e.getValue().copy());
                    }
                }
            }
            c.fallbackModel = fallbackModel != null ? fallbackModel.copy() : null;
            c.recentModels = new ArrayList<>();
            if (recentModels != null) {
                for (AiModelRef r : recentModels) {
                    if (r != null) c.recentModels.add(r.copy());
                }
            }
            c.toolConnectors = new ArrayList<>();
            if (toolConnectors != null) {
                for (AiToolConnector tc : toolConnectors) {
                    if (tc != null) c.toolConnectors.add(tc.copy());
                }
            }
            c.blockSecretChats = blockSecretChats;
            c.blockHiddenChats = blockHiddenChats;
            c.maxConcurrency = maxConcurrency;
            c.replaceNativeTelegramAi = replaceNativeTelegramAi;
            c.hijackNativeTranscribe = hijackNativeTranscribe;
            c.sttCleanupPass = sttCleanupPass;
            c.enableVoiceDictation = enableVoiceDictation;
            return c;
        }

        public void normalize() {
            schemaVersion = SCHEMA_VERSION;
            if (providers == null) providers = new ArrayList<>();
            if (taskRoutes == null) taskRoutes = new LinkedHashMap<>();
            if (recentModels == null) recentModels = new ArrayList<>();
            if (toolConnectors == null) toolConnectors = new ArrayList<>();

            // 1. Providers & nested models
            List<AiProvider> cleanProviders = new ArrayList<>();
            List<String> validProviderIds = new ArrayList<>();
            for (AiProvider p : providers) {
                if (p == null) continue;
                if (p.id == null || p.id.trim().isEmpty()) {
                    p.id = generateProviderId();
                }
                p.normalize();
                if (!validProviderIds.contains(p.id)) {
                    validProviderIds.add(p.id);
                    cleanProviders.add(p);
                }
            }
            providers = cleanProviders;

            // 2. Task routes (only keep refs pointing to existing provider + model)
            Map<String, AiModelRef> cleanRoutes = new LinkedHashMap<>();
            for (AiTaskSlot slot : AiTaskSlot.values()) {
                AiModelRef ref = taskRoutes.get(slot.id);
                if (ref != null) {
                    ref.normalize();
                    if (hasModelRef(ref)) {
                        cleanRoutes.put(slot.id, ref);
                    }
                }
            }
            if (!cleanRoutes.containsKey(AiTaskSlot.DEFAULT_CHAT.id)) {
                AiResolvedModel first = findFirstAvailableModel();
                if (first != null) {
                    cleanRoutes.put(AiTaskSlot.DEFAULT_CHAT.id, first.toRef());
                }
            }
            taskRoutes = cleanRoutes;

            // 3. Fallback model
            if (fallbackModel != null) {
                fallbackModel.normalize();
                if (!hasModelRef(fallbackModel)) {
                    fallbackModel = null;
                }
            }

            // 4. MRU recent models
            List<AiModelRef> cleanRecent = new ArrayList<>();
            for (AiModelRef r : recentModels) {
                if (r == null) continue;
                r.normalize();
                if (hasModelRef(r) && !cleanRecent.contains(r)) {
                    cleanRecent.add(r);
                    if (cleanRecent.size() >= MAX_RECENT_MODELS) break;
                }
            }
            recentModels = cleanRecent;

            // 5. Tool / MCP connectors
            List<AiToolConnector> cleanTools = new ArrayList<>();
            List<String> seenToolIds = new ArrayList<>();
            for (AiToolConnector tc : toolConnectors) {
                if (tc == null) continue;
                if (tc.id == null || tc.id.trim().isEmpty()) {
                    tc.id = generateToolConnectorId();
                }
                tc.normalize();
                if (!seenToolIds.contains(tc.id)) {
                    seenToolIds.add(tc.id);
                    cleanTools.add(tc);
                }
            }
            toolConnectors = cleanTools;

            if (maxConcurrency < 1) maxConcurrency = 1;
            if (maxConcurrency > 8) maxConcurrency = 8;
        }

        public AiProvider findProviderById(String id) {
            if (id == null || id.trim().isEmpty() || providers == null) return null;
            String needle = id.trim();
            for (AiProvider p : providers) {
                if (p != null && needle.equals(p.id)) return p;
            }
            return null;
        }

        public AiToolConnector findToolConnectorById(String id) {
            if (id == null || id.trim().isEmpty() || toolConnectors == null) return null;
            String needle = id.trim();
            for (AiToolConnector tc : toolConnectors) {
                if (tc != null && needle.equals(tc.id)) return tc;
            }
            return null;
        }

        public boolean hasModelRef(AiModelRef ref) {
            if (ref == null || ref.isEmpty()) return false;
            AiProvider p = findProviderById(ref.providerId);
            return p != null && p.findModel(ref.modelId) != null;
        }

        public AiResolvedModel resolveRef(AiModelRef ref) {
            if (ref == null || ref.isEmpty()) return null;
            AiProvider p = findProviderById(ref.providerId);
            if (p == null || !p.enabled) return null;
            AiModelEntry m = p.findModel(ref.modelId);
            if (m == null || !m.enabled) return null;
            return new AiResolvedModel(p, m);
        }

        /**
         * Resolves the effective model for {@code slot}, inheriting {@link AiTaskSlot#DEFAULT_CHAT}
         * when a specialized slot is left unassigned, then falling back to the first ready model.
         */
        public AiResolvedModel resolveModel(AiTaskSlot slot) {
            AiTaskSlot target = slot != null ? slot : AiTaskSlot.DEFAULT_CHAT;
            if (taskRoutes != null) {
                AiResolvedModel assigned = resolveRef(taskRoutes.get(target.id));
                if (assigned != null && assigned.isReady()) return assigned;

                if (target != AiTaskSlot.DEFAULT_CHAT) {
                    AiResolvedModel def = resolveRef(taskRoutes.get(AiTaskSlot.DEFAULT_CHAT.id));
                    if (def != null && def.isReady()) return def;
                }
            }
            return findFirstAvailableModel();
        }

        public AiResolvedModel resolveFallbackModel(AiResolvedModel primary) {
            if (fallbackModel == null || fallbackModel.isEmpty()) return null;
            AiResolvedModel fb = resolveRef(fallbackModel);
            if (fb == null || !fb.isReady()) return null;
            if (primary != null && fb.toRef().equals(primary.toRef())) return null;
            return fb;
        }

        private AiResolvedModel findFirstAvailableModel() {
            if (providers == null) return null;
            // Prefer ready (enabled + has key or local) models first
            for (AiProvider p : providers) {
                if (p == null || !p.isConnectionReady()) continue;
                List<AiModelEntry> enabled = p.getEnabledModels();
                if (!enabled.isEmpty()) {
                    return new AiResolvedModel(p, enabled.get(0));
                }
            }
            // Otherwise return first enabled provider + model even if key not entered yet
            for (AiProvider p : providers) {
                if (p == null || !p.enabled) continue;
                List<AiModelEntry> enabled = p.getEnabledModels();
                if (!enabled.isEmpty()) {
                    return new AiResolvedModel(p, enabled.get(0));
                }
            }
            return null;
        }

        public List<AiResolvedModel> listAllReadyModels() {
            List<AiResolvedModel> out = new ArrayList<>();
            if (providers == null) return out;
            for (AiProvider p : providers) {
                if (p == null || !p.isConnectionReady()) continue;
                for (AiModelEntry m : p.getEnabledModels()) {
                    out.add(new AiResolvedModel(p, m));
                }
            }
            return out;
        }

        public List<AiResolvedModel> listAllEnabledModels() {
            List<AiResolvedModel> out = new ArrayList<>();
            if (providers == null) return out;
            for (AiProvider p : providers) {
                if (p == null || !p.enabled) continue;
                for (AiModelEntry m : p.getEnabledModels()) {
                    out.add(new AiResolvedModel(p, m));
                }
            }
            return out;
        }

        public List<AiResolvedModel> listRecentReadyModels() {
            List<AiResolvedModel> out = new ArrayList<>();
            if (recentModels == null) return out;
            for (AiModelRef ref : recentModels) {
                AiResolvedModel resolved = resolveRef(ref);
                if (resolved != null && resolved.isReady()) {
                    out.add(resolved);
                }
            }
            return out;
        }

        public List<AiToolConnector> getEnabledToolConnectors() {
            List<AiToolConnector> out = new ArrayList<>();
            if (toolConnectors == null) return out;
            for (AiToolConnector tc : toolConnectors) {
                if (tc != null && tc.isReady()) {
                    out.add(tc.copy());
                }
            }
            return out;
        }

        public boolean hasAnyReadyModel() {
            if (providers == null) return false;
            for (AiProvider p : providers) {
                if (p != null && p.hasAnyReadyModel()) return true;
            }
            return false;
        }

        public boolean hasAnyApiKey() {
            if (providers != null) {
                for (AiProvider p : providers) {
                    if (p != null && p.hasApiKey()) return true;
                }
            }
            if (toolConnectors != null) {
                for (AiToolConnector tc : toolConnectors) {
                    if (tc != null && tc.hasApiKey()) return true;
                }
            }
            return false;
        }

        public int countTotalEnabledModels() {
            int total = 0;
            if (providers != null) {
                for (AiProvider p : providers) {
                    if (p != null && p.enabled) {
                        total += p.getEnabledModels().size();
                    }
                }
            }
            return total;
        }
    }

    public static String generateProviderId() {
        return "prov_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    public static String generateToolConnectorId() {
        return "tool_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    public static int getVersion() {
        return VERSION.get();
    }

    public static void addListener(Runnable listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(Runnable listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static State getState() {
        State s = cachedState;
        if (s != null) return s;
        synchronized (AiConfig.class) {
            if (cachedState == null) {
                cachedState = loadFromPrefs();
            }
            return cachedState;
        }
    }

    public static State getMutableCopy() {
        return getState().copy();
    }

    public static AiResolvedModel resolveModel(AiTaskSlot slot) {
        return getState().resolveModel(slot);
    }

    public static AiResolvedModel resolveModel(AiModelRef ref) {
        return getState().resolveRef(ref);
    }

    public static AiResolvedModel resolveFallbackModel(AiResolvedModel primary) {
        return getState().resolveFallbackModel(primary);
    }

    public static boolean isConfigured() {
        return getState().hasAnyReadyModel();
    }

    public static void recordRecentModel(AiModelRef ref) {
        if (ref == null || ref.isEmpty()) return;
        State cur = getState();
        if (!cur.hasModelRef(ref)) return;
        if (!cur.recentModels.isEmpty() && ref.equals(cur.recentModels.get(0))) {
            return;
        }
        State next = cur.copy();
        next.recentModels.removeIf(r -> r != null && ref.equals(r));
        next.recentModels.add(0, ref.copy());
        while (next.recentModels.size() > MAX_RECENT_MODELS) {
            next.recentModels.remove(next.recentModels.size() - 1);
        }
        saveState(next);
    }

    public static void saveState(State newState) {
        if (newState == null) return;
        State clean = newState.copy();
        clean.normalize();
        synchronized (AiConfig.class) {
            cachedState = clean;
            VERSION.incrementAndGet();
            try {
                if (ConfigPreferences.isInitialized()) {
                    String json = serializeForStorage(clean);
                    ConfigPreferences.putString(Keys.AiPlatformData, json);
                    ConfigPreferences.putBoolean(Keys.AiPlatform, clean.hasAnyReadyModel());
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        notifyListeners();
    }

    public static void reloadFromPrefs() {
        synchronized (AiConfig.class) {
            cachedState = loadFromPrefs();
            VERSION.incrementAndGet();
        }
        notifyListeners();
    }

    public static String formatSummaryLabel(State state, String unconfiguredLabel) {
        if (state == null || state.providers == null || state.providers.isEmpty()) {
            return unconfiguredLabel;
        }
        AiResolvedModel def = state.resolveModel(AiTaskSlot.DEFAULT_CHAT);
        if (def == null) return unconfiguredLabel;
        int totalModels = state.countTotalEnabledModels();
        String base = def.getModelDisplayName();
        if (totalModels > 1) {
            return base + " (+" + (totalModels - 1) + ")";
        }
        return base;
    }

    /**
     * Serializes state for local disk persistence with provider &amp; tool API keys encrypted via {@link AiKeyStore}.
     */
    public static String serializeForStorage(State plainState) {
        State disk = plainState.copy();
        for (AiProvider p : disk.providers) {
            if (p.apiKeys != null && !p.apiKeys.isEmpty()) {
                p.apiKeys = AiKeyStore.protect(p.apiKeys);
            }
        }
        for (AiToolConnector tc : disk.toolConnectors) {
            if (tc.apiKey != null && !tc.apiKey.isEmpty()) {
                tc.apiKey = AiKeyStore.protect(tc.apiKey);
            }
        }
        return GSON.toJson(disk);
    }

    /**
     * Parses a persisted Schema v2 JSON blob (decrypting any {@link AiKeyStore}-protected API keys),
     * sanitizing any legacy Schema v1 string-valued route entries so upgrades never throw Gson
     * {@code IllegalStateException}.
     */
    public static State parseFromStorageJson(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return null;
        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            if (parsed == null || !parsed.isJsonObject()) return null;
            JsonObject root = sanitizeStorageJsonObject(parsed.getAsJsonObject());
            State s = GSON.fromJson(root, State.class);
            if (s == null) return null;
            if (s.providers != null) {
                for (AiProvider p : s.providers) {
                    if (p != null && p.apiKeys != null && !p.apiKeys.isEmpty()) {
                        p.apiKeys = AiKeyStore.unprotect(p.apiKeys);
                    }
                }
            }
            if (s.toolConnectors != null) {
                for (AiToolConnector tc : s.toolConnectors) {
                    if (tc != null && tc.apiKey != null && !tc.apiKey.isEmpty()) {
                        tc.apiKey = AiKeyStore.unprotect(tc.apiKey);
                    }
                }
            }
            s.normalize();
            return s;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    public static JsonObject sanitizeStorageJsonObject(JsonObject root) {
        if (root.has("taskRoutes")) {
            JsonElement tr = root.get("taskRoutes");
            if (tr != null && tr.isJsonObject()) {
                JsonObject trObj = tr.getAsJsonObject();
                List<String> invalidKeys = new ArrayList<>();
                for (Map.Entry<String, JsonElement> e : trObj.entrySet()) {
                    if (e.getValue() == null || !e.getValue().isJsonObject()) {
                        invalidKeys.add(e.getKey());
                    }
                }
                for (String k : invalidKeys) {
                    trObj.remove(k);
                }
            } else {
                root.remove("taskRoutes");
            }
        }
        if (root.has("fallbackModel")) {
            JsonElement fb = root.get("fallbackModel");
            if (fb == null || !fb.isJsonObject()) {
                root.remove("fallbackModel");
            }
        }
        if (root.has("recentModels")) {
            JsonElement rm = root.get("recentModels");
            if (rm != null && rm.isJsonArray()) {
                JsonArray clean = new JsonArray();
                for (JsonElement el : rm.getAsJsonArray()) {
                    if (el != null && el.isJsonObject()) {
                        clean.add(el);
                    }
                }
                root.add("recentModels", clean);
            } else {
                root.remove("recentModels");
            }
        }
        if (root.has("providers") && !root.get("providers").isJsonArray()) {
            root.remove("providers");
        }
        if (root.has("toolConnectors") && !root.get("toolConnectors").isJsonArray()) {
            root.remove("toolConnectors");
        }
        return root;
    }

    private static State loadFromPrefs() {
        State state = null;
        try {
            if (ConfigPreferences.isInitialized()) {
                String json = ConfigPreferences.getString(Keys.AiPlatformData);
                if (json != null && !json.trim().isEmpty()) {
                    state = parseFromStorageJson(json);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        if (state == null) {
            state = new State();
        }
        state.normalize();
        return state;
    }

    private static void notifyListeners() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    /** Test hook to inject deterministic state in JVM unit tests. */
    public static void resetForTests(State state) {
        if (state != null) {
            State copy = state.copy();
            copy.normalize();
            cachedState = copy;
        } else {
            cachedState = null;
        }
        VERSION.incrementAndGet();
    }
}
