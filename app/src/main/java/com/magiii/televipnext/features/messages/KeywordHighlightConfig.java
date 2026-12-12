package com.magiii.televipnext.features.messages;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java config & matcher for Keyword Highlighting in chat bubbles.
 */
public final class KeywordHighlightConfig {

    public static final int[] PRESET_COLORS = {
            0xFFFFB020, // Amber Gold
            0xFFFF4D6D, // Coral Rose
            0xFF10B981, // Emerald
            0xFF38BDF8, // Sky Cyan
            0xFFA855F7, // Violet
            0xFFF97316  // Tangerine
    };

    public static final class HighlightRule {
        public String keyword = "";
        public int colorArgb = PRESET_COLORS[0];

        public HighlightRule() {}

        public HighlightRule(String keyword, int colorArgb) {
            this.keyword = keyword != null ? keyword.trim() : "";
            this.colorArgb = colorArgb;
        }
    }

    public static final class MatchSpan {
        public final int start;
        public final int end;
        public final int colorArgb;

        public MatchSpan(int start, int end, int colorArgb) {
            this.start = start;
            this.end = end;
            this.colorArgb = colorArgb;
        }
    }

    public static final class State {
        public boolean enabled = false;
        public boolean caseSensitive = false;
        public boolean tintBubble = true;
        public final List<HighlightRule> rules = new ArrayList<>();

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.caseSensitive = this.caseSensitive;
            c.tintBubble = this.tintBubble;
            for (HighlightRule r : this.rules) {
                if (r != null) c.rules.add(new HighlightRule(r.keyword, r.colorArgb));
            }
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.KeywordHighlightData, Keys.KeywordHighlight), State::new)
            .copy(State::copy)
            .customParser(KeywordHighlightConfig::deserialize)
            .customSerializer(KeywordHighlightConfig::serialize)
            .mirrorEnabled(s -> s.enabled && !s.rules.isEmpty())
            .build();

    private KeywordHighlightConfig() {}

    public static State load() {
        return STORE.getCopy();
    }

    public static State peek() {
        return STORE.get();
    }

    public static void save(State state) {
        STORE.save(state != null ? state : new State());
    }

    public static boolean isEnabled() {
        State s = STORE.get();
        return s.enabled && !s.rules.isEmpty();
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    /** Returns the first matching highlight ARGB color for {@code text}, or {@code 0} if none matches. */
    public static int matchFirstColor(CharSequence text, State state) {
        if (text == null || text.length() == 0 || state == null || !state.enabled || state.rules.isEmpty()) {
            return 0;
        }
        String src = state.caseSensitive ? text.toString() : text.toString().toLowerCase(Locale.ROOT);
        for (HighlightRule r : state.rules) {
            if (r == null || r.keyword == null || r.keyword.isEmpty()) continue;
            String needle = state.caseSensitive ? r.keyword : r.keyword.toLowerCase(Locale.ROOT);
            if (src.contains(needle)) return r.colorArgb;
        }
        return 0;
    }

    /** Finds all non-overlapping keyword spans in {@code text}. */
    public static List<MatchSpan> findMatches(CharSequence text, State state) {
        List<MatchSpan> out = new ArrayList<>();
        if (text == null || text.length() == 0 || state == null || !state.enabled || state.rules.isEmpty()) {
            return out;
        }
        String src = state.caseSensitive ? text.toString() : text.toString().toLowerCase(Locale.ROOT);
        for (HighlightRule r : state.rules) {
            if (r == null || r.keyword == null || r.keyword.isEmpty()) continue;
            String needle = state.caseSensitive ? r.keyword : r.keyword.toLowerCase(Locale.ROOT);
            int idx = 0;
            while ((idx = src.indexOf(needle, idx)) >= 0) {
                int end = idx + needle.length();
                out.add(new MatchSpan(idx, end, r.colorArgb));
                idx = end;
                if (out.size() >= 64) return out;
            }
        }
        return out;
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("caseSensitive", s.caseSensitive);
        o.addProperty("tintBubble", s.tintBubble);
        JsonArray arr = new JsonArray();
        for (HighlightRule r : s.rules) {
            if (r == null || r.keyword == null || r.keyword.trim().isEmpty()) continue;
            JsonObject ro = new JsonObject();
            ro.addProperty("keyword", r.keyword.trim());
            ro.addProperty("colorArgb", r.colorArgb);
            arr.add(ro);
        }
        o.add("rules", arr);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.caseSensitive = JsonConfigStore.optBool(o, "caseSensitive", false);
        s.tintBubble = JsonConfigStore.optBool(o, "tintBubble", true);
        if (o.has("rules") && o.get("rules").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("rules")) {
                if (!el.isJsonObject()) continue;
                JsonObject ro = el.getAsJsonObject();
                String kw = JsonConfigStore.optString(ro, "keyword", "").trim();
                if (kw.isEmpty()) continue;
                int col = JsonConfigStore.optInt(ro, "colorArgb", PRESET_COLORS[0]);
                s.rules.add(new HighlightRule(kw, col));
            }
        }
        return s;
    }

    public static String formatSummaryLabel(State s, String offLabel) {
        if (s == null || !s.enabled || s.rules.isEmpty()) return offLabel;
        return String.valueOf(s.rules.size());
    }
}
