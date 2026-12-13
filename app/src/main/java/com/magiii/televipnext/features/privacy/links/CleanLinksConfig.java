package com.magiii.televipnext.features.privacy.links;

import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Pure-Java configuration store for Clean Tracking Links, ClearURLs custom rules,
 * Redirect Unwrapping, External Browser, No Telegram Auto Sign-In, Safe Link Preview,
 * and Social Link Preview Fixer backed by {@link JsonConfigStore}.
 */
public final class CleanLinksConfig {

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.CleanTrackingLinksData, Keys.CleanTrackingLinks),
                    State::new)
            .copy(State::copy)
            .afterLoad(s -> {
                if (ConfigPreferences.isInitialized() && ConfigPreferences.contains(Keys.CleanTrackingLinks)) {
                    s.enabled = ConfigPreferences.getBoolean(Keys.CleanTrackingLinks);
                }
                if (s.linkPreviewRules == null || s.linkPreviewRules.trim().isEmpty()) {
                    s.linkPreviewRules = LinkPreviewFixer.DEFAULT_RULES;
                }
                loadCustomClearUrlsIntoEngine();
                return s;
            })
            .mirrorEnabled(s -> s.enabled)
            .build();

    public static final int TOTAL_FEATURES = 9;

    public static final class State {
        public boolean enabled = false;
        public boolean cleanIncomingOpen = true;
        public boolean cleanOutgoingSend = true;
        public boolean cleanClipboardCopy = false;
        public boolean safeLinkPreview = true;
        public boolean unwrapRedirects = true;
        public boolean cleanOnPaste = false;
        public boolean openLinksExternally = false;
        public boolean noTelegramAutoSignIn = false;
        public boolean fixLinkPreviews = false;
        public String linkPreviewRules = LinkPreviewFixer.DEFAULT_RULES;

        public State copy() {
            State s = new State();
            s.enabled = this.enabled;
            s.cleanIncomingOpen = this.cleanIncomingOpen;
            s.cleanOutgoingSend = this.cleanOutgoingSend;
            s.cleanClipboardCopy = this.cleanClipboardCopy;
            s.safeLinkPreview = this.safeLinkPreview;
            s.unwrapRedirects = this.unwrapRedirects;
            s.cleanOnPaste = this.cleanOnPaste;
            s.openLinksExternally = this.openLinksExternally;
            s.noTelegramAutoSignIn = this.noTelegramAutoSignIn;
            s.fixLinkPreviews = this.fixLinkPreviews;
            s.linkPreviewRules = this.linkPreviewRules != null
                    ? this.linkPreviewRules : LinkPreviewFixer.DEFAULT_RULES;
            return s;
        }

        public int activeFeatureCount() {
            int n = 0;
            if (cleanIncomingOpen) n++;
            if (cleanOutgoingSend) n++;
            if (cleanClipboardCopy) n++;
            if (safeLinkPreview) n++;
            if (unwrapRedirects) n++;
            if (cleanOnPaste) n++;
            if (openLinksExternally) n++;
            if (noTelegramAutoSignIn) n++;
            if (fixLinkPreviews) n++;
            return n;
        }
    }

    private CleanLinksConfig() {}

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static State load() {
        return STORE.get();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        if (ConfigManager.cleanTrackingLinks != null) {
            ConfigManager.cleanTrackingLinks.setEnable(norm.enabled);
        }
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static void setStateForTests(State state) {
        STORE.setStateForTests(state);
    }

    public static void resetForTests() {
        STORE.resetForTests();
    }

    public static String serialize(State state) {
        return STORE.toJson(state);
    }

    public static State parse(String json) {
        State parsed = STORE.parseFromJson(json);
        return parsed != null ? parsed : new State();
    }

    public static String formatSummaryLabel(State state, String onLabel, String offLabel) {
        if (state == null || !state.enabled) return offLabel;
        int count = state.activeFeatureCount();
        if (count <= 0) return offLabel;
        return onLabel + " (" + count + "/" + TOTAL_FEATURES + ")";
    }

    public static void saveCustomClearUrlsJson(String json) {
        ClearUrlsRuleEngine.RuleSet parsed = (json == null || json.trim().isEmpty())
                ? null : ClearUrlsRuleEngine.parseClearUrlsJson(json);
        saveCustomClearUrlsJson(json, parsed);
    }

    public static void saveCustomClearUrlsJson(String json, ClearUrlsRuleEngine.RuleSet preParsed) {
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putString(Keys.ClearUrlsCustomRules, json != null ? json : "");
        }
        ClearUrlsRuleEngine.setCustomRuleSet(preParsed != null && !preParsed.isEmpty() ? preParsed : null);
    }

    public static void loadCustomClearUrlsIntoEngine() {
        if (!ConfigPreferences.isInitialized()) return;
        String raw = ConfigPreferences.getString(Keys.ClearUrlsCustomRules);
        if (raw == null || raw.trim().isEmpty()) {
            ClearUrlsRuleEngine.setCustomRuleSet(null);
        } else {
            ClearUrlsRuleEngine.setCustomRuleSet(ClearUrlsRuleEngine.parseClearUrlsJson(raw));
        }
    }
}
