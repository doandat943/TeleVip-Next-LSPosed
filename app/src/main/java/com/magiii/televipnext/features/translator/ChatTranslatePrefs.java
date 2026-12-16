package com.magiii.televipnext.features.translator;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Single source of truth for per-chat translation overrides (incoming target language, outgoing
 * target language, auto-translate before send, engine provider, and AI model override).
 * Persisted under {@link Keys#TranslatorOutgoingData} with full compatibility for existing
 * {@code {"auto":...,"lang":...}} entries.
 */
public final class ChatTranslatePrefs {

    static final int MAX_CHATS_STORED = 200;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Object LOCK = new Object();
    private static final AtomicInteger VERSION = new AtomicInteger(1);
    private static volatile LinkedHashMap<String, Entry> cache;

    public static final class Entry {
        public boolean auto;
        /** Outgoing target language code (empty = inherit default). */
        public String lang;
        /** Incoming target language code for chat/bubble/deep translate (empty = inherit default). */
        public String inLang;
        /** Translation provider override (empty = inherit default; google/bing/yandex/deepl/openai). */
        public String provider;
        /** AI provider ID override when using AI Core or Deep AI Translate (empty = inherit slot). */
        public String aiProv;
        /** AI model ID override paired with {@link #aiProv}. */
        public String aiModel;

        public Entry() {
            this(false, "", "", "", "", "");
        }

        public Entry(boolean auto, String lang, String inLang, String provider, String aiProv, String aiModel) {
            this.auto = auto;
            this.lang = trim(lang);
            this.inLang = trim(inLang);
            this.provider = normalizeProviderOverride(provider);
            this.aiProv = trim(aiProv);
            this.aiModel = trim(aiModel);
            if (this.aiProv.isEmpty() || this.aiModel.isEmpty()) {
                this.aiProv = "";
                this.aiModel = "";
            }
        }

        public Entry copy() {
            return new Entry(auto, lang, inLang, provider, aiProv, aiModel);
        }

        public AiModelRef getAiModelRef() {
            return (!aiProv.isEmpty() && !aiModel.isEmpty()) ? new AiModelRef(aiProv, aiModel) : null;
        }

        public void setAiModelRef(AiModelRef ref) {
            if (ref == null || ref.isEmpty()) {
                this.aiProv = "";
                this.aiModel = "";
            } else {
                this.aiProv = trim(ref.providerId);
                this.aiModel = trim(ref.modelId);
            }
        }

        public boolean isEmpty() {
            return !auto
                    && lang.isEmpty()
                    && inLang.isEmpty()
                    && provider.isEmpty()
                    && (aiProv.isEmpty() || aiModel.isEmpty());
        }

        public boolean hasIncomingOrEngineOverride() {
            return !inLang.isEmpty() || !provider.isEmpty() || getAiModelRef() != null;
        }
    }

    private ChatTranslatePrefs() {}

    public static int getVersion() {
        return VERSION.get();
    }

    public static void invalidateCache() {
        synchronized (LOCK) {
            cache = null;
            VERSION.incrementAndGet();
        }
    }

    public static Entry get(int account, long dialogId) {
        if (dialogId == 0L) return new Entry();
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked();
            Entry e = map.get(dialogKey(account, dialogId));
            if (e == null) {
                e = map.get(String.valueOf(dialogId));
            }
            return e != null ? e.copy() : new Entry();
        }
    }

    public static void save(int account, long dialogId, Entry raw) {
        if (dialogId == 0L) return;
        Entry clean = raw != null ? raw.copy() : new Entry();
        String key = dialogKey(account, dialogId);
        synchronized (LOCK) {
            LinkedHashMap<String, Entry> map = loadLocked();
            map.remove(String.valueOf(dialogId));
            if (clean.isEmpty()) {
                map.remove(key);
            } else {
                map.put(key, clean);
                while (map.size() > MAX_CHATS_STORED) {
                    String oldest = map.keySet().iterator().next();
                    map.remove(oldest);
                }
            }
            VERSION.incrementAndGet();
            persistLocked(map);
        }
    }

    public static void reset(int account, long dialogId) {
        save(account, dialogId, new Entry());
    }

    /**
     * Returns a copy of {@code base} with this chat's provider, incoming language, and AI model
     * overrides applied (or {@code base} unchanged when no override applies).
     */
    public static TranslatorConfig.State applyToState(
            int account, long dialogId, TranslatorConfig.State base) {
        if (base == null || dialogId == 0L) return base;
        Entry entry = get(account, dialogId);
        if (!entry.hasIncomingOrEngineOverride()) return base;
        TranslatorConfig.State copy = base.copy();
        if (!entry.provider.isEmpty()) {
            copy.provider = entry.provider;
        }
        if (!entry.inLang.isEmpty()) {
            copy.targetLangOverride = entry.inLang;
        }
        AiModelRef ref = entry.getAiModelRef();
        if (ref != null) {
            copy.aiModelOverride = ref;
        }
        return copy;
    }

    public static String resolveIncomingLang(int account, long dialogId, TranslatorConfig.State base) {
        Entry entry = get(account, dialogId);
        if (!entry.inLang.isEmpty()) {
            return entry.inLang;
        }
        return base != null && base.targetLangOverride != null ? base.targetLangOverride.trim() : "";
    }

    public static String resolveOutgoingLang(int account, long dialogId, TranslatorConfig.State base) {
        Entry entry = get(account, dialogId);
        if (!entry.lang.isEmpty()) {
            return entry.lang;
        }
        if (base != null && base.targetLangOverride != null && !base.targetLangOverride.trim().isEmpty()) {
            return base.targetLangOverride.trim();
        }
        return "en";
    }

    public static AiResolvedModel resolveDeepTranslateModel(int account, long dialogId) {
        Entry entry = get(account, dialogId);
        AiModelRef ref = entry.getAiModelRef();
        if (ref != null) {
            AiResolvedModel resolved = AiConfig.getState().resolveRef(ref);
            if (resolved != null && resolved.isReady()) {
                return resolved;
            }
        }
        return AiConfig.resolveModel(AiTaskSlot.DEEP_TRANSLATE);
    }

    static LinkedHashMap<String, Entry> parseJson(String raw) {
        LinkedHashMap<String, Entry> loaded = new LinkedHashMap<>();
        if (raw == null || raw.trim().isEmpty()) return loaded;
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (!el.isJsonObject()) return loaded;
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                try {
                    String key = e.getKey();
                    if (!isValidKey(key) || !e.getValue().isJsonObject()) continue;
                    JsonObject obj = e.getValue().getAsJsonObject();
                    Entry parsed = new Entry(
                            getBool(obj, "auto"),
                            getStr(obj, "lang"),
                            getStr(obj, "inLang"),
                            getStr(obj, "provider"),
                            getStr(obj, "aiProv"),
                            getStr(obj, "aiModel"));
                    if (!parsed.isEmpty()) {
                        loaded.put(key, parsed);
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return loaded;
    }

    static String serializeJson(Map<String, Entry> map) {
        JsonObject root = new JsonObject();
        for (Map.Entry<String, Entry> e : map.entrySet()) {
            Entry v = e.getValue();
            if (v == null || v.isEmpty()) continue;
            JsonObject obj = new JsonObject();
            if (v.auto) obj.addProperty("auto", true);
            if (!v.lang.isEmpty()) obj.addProperty("lang", v.lang);
            if (!v.inLang.isEmpty()) obj.addProperty("inLang", v.inLang);
            if (!v.provider.isEmpty()) obj.addProperty("provider", v.provider);
            if (!v.aiProv.isEmpty() && !v.aiModel.isEmpty()) {
                obj.addProperty("aiProv", v.aiProv);
                obj.addProperty("aiModel", v.aiModel);
            }
            root.add(e.getKey(), obj);
        }
        return GSON.toJson(root);
    }

    private static LinkedHashMap<String, Entry> loadLocked() {
        if (cache != null) return cache;
        String raw = ConfigPreferences.isInitialized()
                ? ConfigPreferences.getString(Keys.TranslatorOutgoingData) : null;
        cache = parseJson(raw);
        return cache;
    }

    private static void persistLocked(Map<String, Entry> map) {
        try {
            if (ConfigPreferences.isInitialized()) {
                ConfigPreferences.putString(Keys.TranslatorOutgoingData, serializeJson(map));
            }
        } catch (Throwable ignored) {}
    }

    private static String dialogKey(int account, long dialogId) {
        return account + ":" + dialogId;
    }

    private static boolean isValidKey(String rawKey) {
        if (rawKey == null || rawKey.isEmpty()) return false;
        int colon = rawKey.indexOf(':');
        try {
            if (colon < 0) {
                Long.parseLong(rawKey);
                return true;
            }
            Integer.parseInt(rawKey.substring(0, colon));
            Long.parseLong(rawKey.substring(colon + 1));
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static String normalizeProviderOverride(String raw) {
        String clean = trim(raw).toLowerCase(Locale.US);
        if (clean.isEmpty()) return "";
        for (String p : TranslatorConfig.ALL_PROVIDERS) {
            if (p.equals(clean)) return p;
        }
        return "";
    }

    private static boolean getBool(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsBoolean();
    }

    private static String getStr(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : "";
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
