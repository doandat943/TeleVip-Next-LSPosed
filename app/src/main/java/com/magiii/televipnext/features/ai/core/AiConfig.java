package com.magiii.televipnext.features.ai.core;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.features.ai.media.AiSttEngine;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Single source of truth for TeleVip AI Platform configuration:
 * <ul>
 *     <li>Decoupled {@code Provider (1) -> Models (N)} catalog with secrets encrypted at rest via {@link AiKeyStore}.</li>
 *     <li>Per-task default model routing ({@link AiTaskSlot} -&gt; {@link AiModelRef}), fallback failover, and MRU recents.</li>
 *     <li>Modular {@link AiToolConnector} (Remote MCP / REST Search) connectors.</li>
 *     <li>Global privacy and runtime guards.</li>
 * </ul>
 */
public final class AiConfig {

    private static final int MAX_RECENT_MODELS = 8;

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.AiSettingsData, Keys.AiSettings),
                    State::new)
            .gson(AiProtocolCodec.GSON)
            .copy(State::copy)
            .afterLoad(AiConfig::unprotectKeys)
            .normalizer(State::normalize)
            .beforeSave(AiConfig::protectKeysForStorage)
            .mirrorEnabled(State::hasAnyReadyModel)
            .build();

    private AiConfig() {}

    public static final class State {
        public List<AiProvider> providers = new ArrayList<>();
        public Map<String, AiModelRef> taskRoutes = new LinkedHashMap<>();
        public AiModelRef fallbackModel = null;
        public List<AiModelRef> recentModels = new ArrayList<>();
        public List<AiToolConnector> toolConnectors = new ArrayList<>();

        // Privacy & remembered inline context
        public boolean blockSecretChats = true;
        public boolean blockHiddenChats = true;
        public int defaultContextMessages = 20;

        // Native Telegram integration
        public boolean replaceNativeTelegramAi = true;
        public boolean enableComposerDictation = false;

        public State copy() {
            State c = new State();
            for (AiProvider p : providers) {
                if (p != null) c.providers.add(p.copy());
            }
            for (Map.Entry<String, AiModelRef> e : taskRoutes.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    c.taskRoutes.put(e.getKey(), e.getValue());
                }
            }
            c.fallbackModel = fallbackModel;
            for (AiModelRef r : recentModels) {
                if (r != null) c.recentModels.add(r);
            }
            for (AiToolConnector tc : toolConnectors) {
                if (tc != null) c.toolConnectors.add(tc.copy());
            }
            c.blockSecretChats = blockSecretChats;
            c.blockHiddenChats = blockHiddenChats;
            c.defaultContextMessages = defaultContextMessages;
            c.replaceNativeTelegramAi = replaceNativeTelegramAi;
            c.enableComposerDictation = enableComposerDictation;
            return c;
        }

        public void normalize() {
            if (providers == null) providers = new ArrayList<>();
            if (taskRoutes == null) taskRoutes = new LinkedHashMap<>();
            if (recentModels == null) recentModels = new ArrayList<>();
            if (toolConnectors == null) toolConnectors = new ArrayList<>();

            // 1. Providers & nested models
            List<AiProvider> cleanProviders = new ArrayList<>();
            Set<String> validProviderIds = new HashSet<>();
            for (AiProvider p : providers) {
                if (p == null) continue;
                if (AiModelUtil.safeTrim(p.id).isEmpty()) {
                    p.id = generateProviderId();
                }
                p.normalize();
                if (validProviderIds.add(p.id)) {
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
                AiModelRef firstRef = findFirstAvailableModelRef();
                if (firstRef != null) {
                    cleanRoutes.put(AiTaskSlot.DEFAULT_CHAT.id, firstRef);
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
            Set<String> seenToolIds = new HashSet<>();
            for (AiToolConnector tc : toolConnectors) {
                if (tc == null) continue;
                if (AiModelUtil.safeTrim(tc.id).isEmpty()) {
                    tc.id = generateToolConnectorId();
                }
                tc.normalize();
                if (seenToolIds.add(tc.id)) {
                    cleanTools.add(tc);
                }
            }
            toolConnectors = cleanTools;

            defaultContextMessages = Math.max(0, Math.min(500, defaultContextMessages));
        }

        public AiProvider findProviderById(String id) {
            String needle = AiModelUtil.safeTrim(id);
            if (needle.isEmpty()) return null;
            for (AiProvider p : providers) {
                if (needle.equals(p.id)) return p;
            }
            return null;
        }

        public AiToolConnector findToolConnectorById(String id) {
            String needle = AiModelUtil.safeTrim(id);
            if (needle.isEmpty()) return null;
            for (AiToolConnector tc : toolConnectors) {
                if (needle.equals(tc.id)) return tc;
            }
            return null;
        }

        private boolean hasModelRef(AiModelRef ref) {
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
         * when a specialized slot is unassigned, then falling back to the first ready model.
         */
        public AiResolvedModel resolveModel(AiTaskSlot slot) {
            AiTaskSlot target = slot != null ? slot : AiTaskSlot.DEFAULT_CHAT;
            AiResolvedModel assigned = resolveRef(taskRoutes.get(target.id));
            if (assigned != null && assigned.isReady()) return assigned;

            if (target == AiTaskSlot.AUDIO_STT) {
                AiResolvedModel def = resolveRef(taskRoutes.get(AiTaskSlot.DEFAULT_CHAT.id));
                if (def != null && def.isReady() && isSttCapableModel(def)) return def;
                return findFirstSttCapableModel();
            }

            if (target != AiTaskSlot.DEFAULT_CHAT) {
                AiResolvedModel def = resolveRef(taskRoutes.get(AiTaskSlot.DEFAULT_CHAT.id));
                if (def != null && def.isReady()) return def;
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

        private AiResolvedModel findFirstSttCapableModel() {
            for (AiProvider p : providers) {
                if (!p.isConnectionReady()) continue;
                AiProtocol proto = p.resolveProtocol();
                if (proto == AiProtocol.ANTHROPIC && !AiSttEngine.isDeepSeekHost(p.baseUrl)) continue;
                for (AiModelEntry m : p.getEnabledModels()) {
                    if (isSttCapableEntry(proto, p.baseUrl, m)) {
                        return new AiResolvedModel(p, m);
                    }
                }
            }
            return null;
        }

        private AiModelRef findFirstAvailableModelRef() {
            for (AiProvider p : providers) {
                if (!p.isConnectionReady()) continue;
                List<AiModelEntry> enabled = p.getEnabledModels();
                if (!enabled.isEmpty()) {
                    return new AiModelRef(p.id, enabled.get(0).id);
                }
            }
            return null;
        }

        private AiResolvedModel findFirstAvailableModel() {
            for (AiProvider p : providers) {
                if (!p.isConnectionReady()) continue;
                List<AiModelEntry> enabled = p.getEnabledModels();
                if (!enabled.isEmpty()) {
                    return new AiResolvedModel(p, enabled.get(0));
                }
            }
            return null;
        }

        public boolean hasAnyLocalReadyModel() {
            for (AiProvider p : providers) {
                if (p.isLocalEndpoint() && p.hasAnyReadyModel()) return true;
            }
            return false;
        }

        public List<AiResolvedModel> listRecentReadyModels() {
            List<AiResolvedModel> out = new ArrayList<>();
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
            for (AiToolConnector tc : toolConnectors) {
                if (tc.isReady()) out.add(tc);
            }
            return Collections.unmodifiableList(out);
        }

        public boolean hasAnyReadyModel() {
            for (AiProvider p : providers) {
                if (p.hasAnyReadyModel()) return true;
            }
            return false;
        }

        public boolean hasAnyApiKey() {
            for (AiProvider p : providers) {
                if (p.hasApiKey()) return true;
            }
            for (AiToolConnector tc : toolConnectors) {
                if (tc.hasApiKey()) return true;
            }
            return false;
        }

        public int countTotalEnabledModels() {
            int total = 0;
            for (AiProvider p : providers) {
                if (p.enabled) {
                    total += p.getEnabledModels().size();
                }
            }
            return total;
        }
    }

    private static String generateId(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    public static String generateProviderId() {
        return generateId("prov_");
    }

    public static String generateToolConnectorId() {
        return generateId("tool_");
    }

    public static int getVersion() {
        return STORE.getVersion();
    }

    public static void addListener(Runnable listener) {
        STORE.addListener(listener);
    }

    public static State getState() {
        return STORE.get();
    }

    public static State getMutableCopy() {
        return STORE.getCopy();
    }

    public static void update(Consumer<State> mutator) {
        if (mutator == null) return;
        STORE.update(mutator);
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

    public static boolean hasAnyLocalReadyModel() {
        return getState().hasAnyLocalReadyModel();
    }

    private static boolean isSttCapableEntry(AiProtocol proto, String baseUrl, AiModelEntry model) {
        if (model == null) return false;
        if (AiSttEngine.isDeepSeekHost(baseUrl)) return true;
        return isSttCapableEntry(proto, model);
    }

    private static boolean isSttCapableEntry(AiProtocol proto, AiModelEntry model) {
        if (proto == AiProtocol.ANTHROPIC) return false;
        if (proto == AiProtocol.GEMINI_NATIVE) return true;
        if (model == null || model.id == null) return false;
        String lower = model.id.toLowerCase(Locale.US);
        return lower.contains("whisper")
                || lower.contains("transcribe")
                || containsAlphaToken(lower, "stt")
                || containsAlphaToken(lower, "asr");
    }

    private static boolean containsAlphaToken(String text, String token) {
        int from = 0;
        int tLen = token.length();
        int len = text.length();
        while (from <= len - tLen) {
            int idx = text.indexOf(token, from);
            if (idx < 0) return false;
            boolean leftOk = idx == 0 || !isAsciiLetter(text.charAt(idx - 1));
            int end = idx + tLen;
            boolean rightOk = end >= len || !isAsciiLetter(text.charAt(end));
            if (leftOk && rightOk) return true;
            from = idx + 1;
        }
        return false;
    }

    private static boolean isAsciiLetter(char c) {
        return c >= 'a' && c <= 'z';
    }

    public static boolean isSttCapableModel(AiResolvedModel resolved) {
        if (resolved == null || !resolved.isReady()) return false;
        return isSttCapableEntry(resolved.resolveProtocol(), resolved.getBaseUrl(), resolved.model);
    }

    public static void recordRecentModel(AiModelRef ref) {
        if (ref == null || ref.isEmpty()) return;
        STORE.updateIfChanged(next -> {
            if (!next.hasModelRef(ref)) return false;
            if (!next.recentModels.isEmpty() && ref.equals(next.recentModels.get(0))) return false;
            next.recentModels.add(0, ref);
            return true;
        });
    }

    public static void saveState(State newState) {
        if (newState == null) return;
        STORE.save(newState);
    }

    public static void reloadFromPrefs() {
        STORE.reloadFromStorage();
    }

    public static String formatSummaryLabel(State state, String unconfiguredLabel) {
        if (state == null || state.providers.isEmpty()) {
            return unconfiguredLabel;
        }
        AiResolvedModel def = state.resolveModel(AiTaskSlot.DEFAULT_CHAT);
        if (def == null) return unconfiguredLabel;
        int totalModels = state.countTotalEnabledModels();
        String base = def.getModelDisplayName();
        return totalModels > 1 ? (base + " (+" + (totalModels - 1) + ")") : base;
    }

    private static State transformSecrets(State state, UnaryOperator<String> fn) {
        if (state == null) return null;
        if (state.providers != null) {
            for (AiProvider p : state.providers) {
                if (p == null) continue;
                if (p.apiKeys != null && !p.apiKeys.isEmpty()) {
                    p.apiKeys = fn.apply(p.apiKeys);
                }
                if (p.extraHeadersJson != null && !p.extraHeadersJson.isEmpty()) {
                    p.extraHeadersJson = fn.apply(p.extraHeadersJson);
                }
            }
        }
        if (state.toolConnectors != null) {
            for (AiToolConnector tc : state.toolConnectors) {
                if (tc == null) continue;
                if (tc.apiKey != null && !tc.apiKey.isEmpty()) {
                    tc.apiKey = fn.apply(tc.apiKey);
                }
                if (tc.extraHeadersJson != null && !tc.extraHeadersJson.isEmpty()) {
                    tc.extraHeadersJson = fn.apply(tc.extraHeadersJson);
                }
            }
        }
        return state;
    }

    private static State protectKeysForStorage(State disk) {
        return transformSecrets(disk, AiKeyStore::protect);
    }

    private static State unprotectKeys(State loaded) {
        return transformSecrets(loaded, AiKeyStore::unprotectOrKeep);
    }

    /**
     * Serializes state for local disk persistence with provider &amp; tool secrets encrypted via {@link AiKeyStore}.
     */
    public static String serializeForStorage(State plainState) {
        State working = plainState != null ? plainState.copy() : new State();
        working.normalize();
        return AiProtocolCodec.GSON.toJson(protectKeysForStorage(working));
    }

    /**
     * Parses a persisted JSON blob (decrypting any {@link AiKeyStore}-protected secrets).
     */
    public static State parseFromStorageJson(String rawJson) {
        return STORE.parseFromJson(rawJson);
    }

    /** Test hook to inject deterministic state in JVM unit tests. */
    public static void resetForTests(State state) {
        STORE.setStateForTests(state);
    }
}
