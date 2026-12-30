package com.magiii.televipnext.features.translator;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Persistent configuration and provider definitions for TeleVip Next's Translator subsystem.
 */
public final class TranslatorConfig {

    public static final int SCHEMA_VERSION = 1;

    public static final String PROVIDER_TELEGRAM = "telegram";
    public static final String PROVIDER_GOOGLE = "google";
    public static final String PROVIDER_BING = "bing";
    public static final String PROVIDER_YANDEX = "yandex";
    public static final String PROVIDER_DEEPL = "deepl";
    public static final String PROVIDER_AI = "ai";

    public static final String[] ALL_PROVIDERS = new String[]{
            PROVIDER_TELEGRAM,
            PROVIDER_GOOGLE,
            PROVIDER_BING,
            PROVIDER_YANDEX,
            PROVIDER_DEEPL,
            PROVIDER_AI
    };

    public static final String BILINGUAL_STYLE_PLAIN = "plain";
    public static final String BILINGUAL_STYLE_QUOTE = "quote";
    public static final String BILINGUAL_STYLE_ITALIC = "italic";
    public static final String BILINGUAL_STYLE_QUOTE_ITALIC = "quote_italic";

    public static final String[] ALL_BILINGUAL_STYLES = new String[]{
            BILINGUAL_STYLE_PLAIN,
            BILINGUAL_STYLE_QUOTE,
            BILINGUAL_STYLE_ITALIC,
            BILINGUAL_STYLE_QUOTE_ITALIC
    };

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.TranslatorData, Keys.Translator),
                    State::new)
            .gson(GSON)
            .copy(State::copy)
            .normalizer(State::normalize)
            .customParser(TranslatorConfig::parseFromStorageJson)
            .beforeSave(TranslatorConfig::protectKeysForStorage)
            .afterLoad(s -> {
                if (ConfigPreferences.isInitialized() && ConfigPreferences.contains(Keys.Translator)) {
                    s.enabled = ConfigPreferences.getBoolean(Keys.Translator);
                }
                return s;
            })
            .mirrorEnabled(s -> s.enabled)
            .build();

    private TranslatorConfig() {}

    public static final class State {
        public int schemaVersion = SCHEMA_VERSION;
        public boolean enabled = false;
        public String provider = PROVIDER_GOOGLE;
        public boolean autoFallback = true;
        public String targetLangOverride = "";
        public String outgoingTargetLang = "";
        public String deeplApiKey = "";
        public String deeplCustomUrl = "";
        public String aiPrompt = "";
        public boolean bilingualMode = false;
        public String bilingualStyle = BILINGUAL_STYLE_PLAIN;
        public boolean alwaysShowTranslate = false;
        public int contextWindow = 5;
        public boolean forceGlobalTranslate = false;
        public boolean showComposeTranslateButton = false;
        public boolean bubbleTranslateEnabled = false;
        public boolean bubbleTranslateOutgoing = false;
        public int bubbleTranslateHoldMs = 450;
        public boolean translateBotButtons = false;
        public boolean translateInstantView = false;
        public boolean translateBotGreeting = false;
        public Set<String> ignoredLanguages = new LinkedHashSet<>();
        public List<String> recentTargetLangs = new ArrayList<>();
        /** Ephemeral per-chat AI model override applied at runtime; never persisted in global JSON. */
        public transient AiModelRef aiModelOverride;

        /** Returns {@code true} when the compose-bar quick translate button is enabled. */
        public boolean isComposeFeatureActive() {
            return showComposeTranslateButton;
        }

        /** Returns {@code true} when any feature that invokes the translation engine is active. */
        public boolean isEngineActive() {
            return enabled || bubbleTranslateEnabled || translateBotButtons
                    || translateInstantView || translateBotGreeting || isComposeFeatureActive();
        }

        /** Returns {@code true} when any Translator option (engine or chat display tweak) is active. */
        public boolean hasAnyActiveFeature() {
            return isEngineActive()
                    || bilingualMode
                    || forceGlobalTranslate
                    || alwaysShowTranslate;
        }

        public State copy() {
            State s = new State();
            s.schemaVersion = SCHEMA_VERSION;
            s.enabled = enabled;
            s.provider = provider;
            s.autoFallback = autoFallback;
            s.targetLangOverride = targetLangOverride;
            s.outgoingTargetLang = outgoingTargetLang;
            s.deeplApiKey = deeplApiKey;
            s.deeplCustomUrl = deeplCustomUrl;
            s.aiPrompt = aiPrompt;
            s.bilingualMode = bilingualMode;
            s.bilingualStyle = bilingualStyle;
            s.alwaysShowTranslate = alwaysShowTranslate;
            s.contextWindow = contextWindow;
            s.forceGlobalTranslate = forceGlobalTranslate;
            s.showComposeTranslateButton = showComposeTranslateButton;
            s.bubbleTranslateEnabled = bubbleTranslateEnabled;
            s.bubbleTranslateOutgoing = bubbleTranslateOutgoing;
            s.bubbleTranslateHoldMs = bubbleTranslateHoldMs;
            s.translateBotButtons = translateBotButtons;
            s.translateInstantView = translateInstantView;
            s.translateBotGreeting = translateBotGreeting;
            s.ignoredLanguages = normalizeIgnoredLanguages(ignoredLanguages);
            s.recentTargetLangs = recentTargetLangs != null ? new ArrayList<>(recentTargetLangs) : new ArrayList<>();
            s.aiModelOverride = aiModelOverride != null ? new AiModelRef(aiModelOverride.providerId, aiModelOverride.modelId) : null;
            return s;
        }

        public void normalize() {
            schemaVersion = SCHEMA_VERSION;
            provider = normalizeProvider(provider);
            bilingualStyle = normalizeBilingualStyle(bilingualStyle);
            targetLangOverride = safeTrim(targetLangOverride);
            outgoingTargetLang = safeTrim(outgoingTargetLang);
            deeplApiKey = safeTrim(deeplApiKey);
            deeplCustomUrl = safeTrim(deeplCustomUrl);
            aiPrompt = safeTrim(aiPrompt);
            if (contextWindow < 0) contextWindow = 0;
            if (contextWindow > 20) contextWindow = 20;
            if (bubbleTranslateHoldMs <= 0) {
                bubbleTranslateHoldMs = 450;
            } else {
                if (bubbleTranslateHoldMs < 300) bubbleTranslateHoldMs = 300;
                if (bubbleTranslateHoldMs > 1000) bubbleTranslateHoldMs = 1000;
            }
            recentTargetLangs = TargetLanguageCatalog.updateRecentList(
                    recentTargetLangs, "", TargetLanguageCatalog.MAX_RECENT_LANGS);
            ignoredLanguages = normalizeIgnoredLanguages(ignoredLanguages);
        }
    }

    public static Set<String> normalizeIgnoredLanguages(Set<String> raw) {
        Set<String> clean = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty()) return clean;
        for (String code : raw) {
            String base = BubbleLangDetector.toBaseLangCode(code);
            if (!base.isEmpty() && !"und".equals(base) && !"auto".equals(base)) {
                clean.add(base);
            }
        }
        return clean;
    }

    public static boolean isLanguageIgnored(State state, String rawLangCode) {
        return BubbleLangDetector.isIgnoredLanguage(state, rawLangCode);
    }

    public static int getVersion() {
        return STORE.getVersion();
    }

    public static void addListener(Runnable listener) {
        STORE.addListener(listener);
    }

    public static void removeListener(Runnable listener) {
        STORE.removeListener(listener);
    }

    public static boolean isEnabled() {
        return getState().enabled;
    }

    public static boolean isBubbleFeatureActive() {
        return getState().bubbleTranslateEnabled;
    }

    public static boolean isBotButtonsFeatureActive() {
        return getState().translateBotButtons;
    }

    public static State getState() {
        return STORE.get();
    }

    public static State getMutableCopy() {
        return STORE.getCopy();
    }

    public static void saveState(State newState) {
        if (newState == null) return;
        STORE.save(newState);
    }

    public static void recordRecentTargetLang(String rawCode) {
        String canonical = TargetLanguageCatalog.canonicalizeCode(rawCode);
        if (canonical.isEmpty()) return;
        State cur = getState();
        List<String> next = TargetLanguageCatalog.updateRecentList(
                cur.recentTargetLangs, canonical, TargetLanguageCatalog.MAX_RECENT_LANGS);
        if (next.equals(cur.recentTargetLangs)) return;
        State copy = cur.copy();
        copy.recentTargetLangs = next;
        saveState(copy);
    }

    public static void reloadFromPrefs() {
        STORE.reloadFromStorage();
    }

    public static String normalizeProvider(String raw) {
        if (raw == null) return PROVIDER_GOOGLE;
        String clean = raw.trim().toLowerCase(Locale.US);
        for (String p : ALL_PROVIDERS) {
            if (p.equals(clean)) return p;
        }
        return PROVIDER_GOOGLE;
    }

    public static String normalizeBilingualStyle(String raw) {
        if (raw == null) return BILINGUAL_STYLE_PLAIN;
        String clean = raw.trim().toLowerCase(Locale.US);
        for (String style : ALL_BILINGUAL_STYLES) {
            if (style.equals(clean)) return style;
        }
        return BILINGUAL_STYLE_PLAIN;
    }

    public static int bilingualStyleIndex(String style) {
        String norm = normalizeBilingualStyle(style);
        for (int i = 0; i < ALL_BILINGUAL_STYLES.length; i++) {
            if (ALL_BILINGUAL_STYLES[i].equals(norm)) return i;
        }
        return 0;
    }

    public static String getProviderDisplayName(String provider) {
        switch (normalizeProvider(provider)) {
            case PROVIDER_TELEGRAM:
                return "Telegram";
            case PROVIDER_BING:
                return "Microsoft Bing";
            case PROVIDER_YANDEX:
                return "Yandex Translate";
            case PROVIDER_DEEPL:
                return "DeepL / DeepLX";
            case PROVIDER_AI:
                return "AI Core";
            case PROVIDER_GOOGLE:
            default:
                return "Google Translate";
        }
    }

    public static String getProviderShortName(String provider) {
        switch (normalizeProvider(provider)) {
            case PROVIDER_TELEGRAM:
                return "Telegram";
            case PROVIDER_BING:
                return "Bing";
            case PROVIDER_YANDEX:
                return "Yandex";
            case PROVIDER_DEEPL:
                return "DeepL";
            case PROVIDER_AI:
                return "AI Core";
            case PROVIDER_GOOGLE:
            default:
                return "Google";
        }
    }

    public static String resolveDefaultOutgoingLang(State state) {
        if (state != null && state.outgoingTargetLang != null && !state.outgoingTargetLang.trim().isEmpty()) {
            return state.outgoingTargetLang.trim();
        }
        return "en";
    }

    public static String getTargetLangLabel(String code, String autoLabel) {
        return TargetLanguageCatalog.getDisplayLabel(code, autoLabel);
    }

    /**
     * Resolves an English language name suitable for AI prompts (e.g. {@code "vi"} ->
     * {@code "Vietnamese"}, {@code ""} -> user's preferred Telegram language).
     */
    public static String resolveLanguagePromptName(String code) {
        String resolved = TargetLanguageCatalog.resolvePromptName(code);
        return !resolved.isEmpty() ? resolved : AiModelUtil.resolvePreferredLanguageName();
    }

    public static String formatSummaryLabel(State state, String offLabel) {
        return formatSummaryLabel(state, offLabel, "On");
    }

    public static String formatSummaryLabel(State state, String offLabel, String onLabel) {
        if (state == null || !state.hasAnyActiveFeature()) {
            return offLabel;
        }
        if (!state.isEngineActive()) {
            return (onLabel != null && !onLabel.isEmpty()) ? onLabel : offLabel;
        }
        String name = getProviderShortName(state.provider);
        String prefix = state.enabled ? name : ("\u6587A \u00B7 " + name);
        if (state.targetLangOverride != null && !state.targetLangOverride.trim().isEmpty()) {
            return prefix + " \u00B7 " + state.targetLangOverride.trim().toUpperCase(Locale.US);
        }
        return prefix;
    }

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
    }

    private static volatile String cachedPlainDeeplKey;
    private static volatile String cachedProtectedDeeplKey;

    private static State protectKeysForStorage(State disk) {
        if (disk == null) return new State();
        if (disk.deeplApiKey != null && !disk.deeplApiKey.isEmpty()) {
            String plain = disk.deeplApiKey;
            String cachedProt = cachedProtectedDeeplKey;
            if (plain.equals(cachedPlainDeeplKey) && cachedProt != null && !cachedProt.isEmpty()) {
                disk.deeplApiKey = cachedProt;
            } else {
                String enc = AiKeyStore.protect(plain);
                if (!plain.equals(enc)) {
                    cachedPlainDeeplKey = plain;
                    cachedProtectedDeeplKey = enc;
                }
                disk.deeplApiKey = enc;
            }
        } else {
            cachedPlainDeeplKey = "";
            cachedProtectedDeeplKey = "";
        }
        return disk;
    }

    public static String serializeForStorage(State plainState) {
        State copy = plainState != null ? plainState.copy() : new State();
        copy.normalize();
        return GSON.toJson(protectKeysForStorage(copy));
    }

    public static State parseFromStorageJson(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return null;
        try {
            State s = GSON.fromJson(rawJson, State.class);
            if (s == null) return null;
            if (s.deeplApiKey != null && !s.deeplApiKey.isEmpty()) {
                String stored = s.deeplApiKey;
                String unprot = AiKeyStore.unprotectOrKeep(stored);
                if (AiKeyStore.isProtected(stored) && !stored.equals(unprot)) {
                    cachedPlainDeeplKey = unprot;
                    cachedProtectedDeeplKey = stored;
                }
                s.deeplApiKey = unprot;
            }
            s.normalize();
            return s;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Test hook to reset in-memory cached state between unit tests. */
    static void resetForTests(State state) {
        cachedPlainDeeplKey = null;
        cachedProtectedDeeplKey = null;
        STORE.setStateForTests(state);
    }
}
