package com.magiii.televipnext.features.chats.automation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Configuration store &amp; pure-Java rule matcher for Auto-Forwarding Rules:
 * watches source chats and forwards newly received messages from others to chosen target chats
 * with optional media-only filtering, keyword matching, hide sender name, hide caption,
 * anti-loop protection, and 20-per-minute rate limiting.
 */
public final class AutoForwardConfig {

    public static final int MAX_RULES = 50;
    public static final int MAX_FORWARDS_PER_MINUTE = 20;

    public static final class Rule {
        public String id;
        public boolean enabled = true;
        public long sourceDialogId;
        public String sourceTitle = "";
        public long targetDialogId;
        public String targetTitle = "";
        public long targetTopicId = 0L;
        public String targetTopicTitle = "";
        public boolean mediaOnly = false;
        public String keywordFilter = "";
        public boolean hideSenderName = false;
        public boolean hideCaption = false;

        private transient String cachedKeywordRaw;
        private transient String[] cachedInclusions = EMPTY_STRINGS;
        private transient String[] cachedExclusions = EMPTY_STRINGS;

        private static final String[] EMPTY_STRINGS = new String[0];

        void ensureKeywordsCompiled() {
            String cur = this.keywordFilter != null ? this.keywordFilter : "";
            if (cur.equals(cachedKeywordRaw)) return;
            cachedKeywordRaw = cur;
            if (cur.trim().isEmpty()) {
                cachedInclusions = EMPTY_STRINGS;
                cachedExclusions = EMPTY_STRINGS;
                return;
            }
            List<String> inc = new ArrayList<>();
            List<String> exc = new ArrayList<>();
            for (String p : cur.split(",")) {
                String tok = p.trim().toLowerCase(Locale.ROOT);
                if (tok.isEmpty()) continue;
                if (tok.startsWith("-") && tok.length() > 1) {
                    String ex = tok.substring(1).trim();
                    if (!ex.isEmpty()) exc.add(ex);
                } else if (!"-".equals(tok)) {
                    inc.add(tok);
                }
            }
            cachedInclusions = inc.isEmpty() ? EMPTY_STRINGS : inc.toArray(EMPTY_STRINGS);
            cachedExclusions = exc.isEmpty() ? EMPTY_STRINGS : exc.toArray(EMPTY_STRINGS);
        }

        boolean matchesKeywordLower(String lowerText) {
            ensureKeywordsCompiled();
            String safeLower = lowerText != null ? lowerText : "";
            for (String ex : cachedExclusions) {
                if (safeLower.contains(ex)) return false;
            }
            if (cachedInclusions.length == 0) return true;
            if (safeLower.isEmpty()) return false;
            for (String inc : cachedInclusions) {
                if (safeLower.contains(inc)) return true;
            }
            return false;
        }

        public Rule() {
            this.id = UUID.randomUUID().toString();
        }

        public Rule copy() {
            Rule r = new Rule();
            r.id = this.id;
            r.enabled = this.enabled;
            r.sourceDialogId = this.sourceDialogId;
            r.sourceTitle = this.sourceTitle != null ? this.sourceTitle : "";
            r.targetDialogId = this.targetDialogId;
            r.targetTitle = this.targetTitle != null ? this.targetTitle : "";
            r.targetTopicId = Math.max(0L, this.targetTopicId);
            r.targetTopicTitle = this.targetTopicTitle != null ? this.targetTopicTitle : "";
            r.mediaOnly = this.mediaOnly;
            r.keywordFilter = this.keywordFilter != null ? this.keywordFilter : "";
            r.hideSenderName = this.hideSenderName;
            r.hideCaption = this.hideCaption;
            return r;
        }
    }

    public static final class State {
        public boolean enabled = false;
        public final List<Rule> rules = new ArrayList<>();

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            for (Rule r : this.rules) {
                if (r != null) c.rules.add(r.copy());
            }
            return c;
        }

        public int activeRuleCount() {
            int n = 0;
            for (Rule r : rules) {
                if (r != null && r.enabled && r.sourceDialogId != 0L && r.targetDialogId != 0L
                        && r.sourceDialogId != r.targetDialogId) {
                    n++;
                }
            }
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.AutoForwardData, Keys.AutoForward),
                    State::new)
            .copy(State::copy)
            .customParser(AutoForwardConfig::deserialize)
            .customSerializer(AutoForwardConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private AutoForwardConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject root = new JsonObject();
        root.addProperty("enabled", s.enabled);
        JsonArray arr = new JsonArray();
        for (Rule r : s.rules) {
            if (r == null) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", r.id != null ? r.id : UUID.randomUUID().toString());
            o.addProperty("enabled", r.enabled);
            o.addProperty("sourceDialogId", r.sourceDialogId);
            o.addProperty("sourceTitle", r.sourceTitle != null ? r.sourceTitle : "");
            o.addProperty("targetDialogId", r.targetDialogId);
            o.addProperty("targetTitle", r.targetTitle != null ? r.targetTitle : "");
            o.addProperty("targetTopicId", Math.max(0L, r.targetTopicId));
            o.addProperty("targetTopicTitle", r.targetTopicTitle != null ? r.targetTopicTitle : "");
            o.addProperty("mediaOnly", r.mediaOnly);
            o.addProperty("keywordFilter", r.keywordFilter != null ? r.keywordFilter : "");
            o.addProperty("hideSenderName", r.hideSenderName);
            o.addProperty("hideCaption", r.hideCaption);
            arr.add(o);
        }
        root.add("rules", arr);
        return root.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject root = JsonConfigStore.parseObject(json);
        if (root == null) return s;
        s.enabled = JsonConfigStore.optBool(root, "enabled", false);
        if (root.has("rules") && root.get("rules").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("rules")) {
                if (!el.isJsonObject() || s.rules.size() >= MAX_RULES) continue;
                JsonObject o = el.getAsJsonObject();
                Rule r = new Rule();
                r.id = JsonConfigStore.optString(o, "id", UUID.randomUUID().toString());
                r.enabled = JsonConfigStore.optBool(o, "enabled", true);
                r.sourceDialogId = JsonConfigStore.optLong(o, "sourceDialogId", 0L);
                r.sourceTitle = JsonConfigStore.optString(o, "sourceTitle", "");
                r.targetDialogId = JsonConfigStore.optLong(o, "targetDialogId", 0L);
                r.targetTitle = JsonConfigStore.optString(o, "targetTitle", "");
                r.targetTopicId = Math.max(0L, JsonConfigStore.optLong(o, "targetTopicId", 0L));
                r.targetTopicTitle = JsonConfigStore.optString(o, "targetTopicTitle", "");
                r.mediaOnly = JsonConfigStore.optBool(o, "mediaOnly", false);
                r.keywordFilter = JsonConfigStore.optString(o, "keywordFilter", "");
                r.hideSenderName = JsonConfigStore.optBool(o, "hideSenderName", false);
                r.hideCaption = JsonConfigStore.optBool(o, "hideCaption", false);
                s.rules.add(r);
            }
        }
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeRuleCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }

    /**
     * Pure-Java rule matcher with strict loop prevention (skips own messages, Saved Messages source,
     * self-referential targets, and optionally filters by media or comma-separated keywords).
     */
    public static List<Rule> matchRules(
            State cfg,
            long selfId,
            long sourceDialogId,
            boolean isOutgoing,
            boolean isForwardedFromSelf,
            boolean hasMedia,
            String text) {
        List<Rule> matched = new ArrayList<>();
        if (cfg == null || !cfg.enabled || sourceDialogId == 0L) return matched;
        if (isOutgoing || isForwardedFromSelf || sourceDialogId == selfId) return matched;
        String lowerText = text != null ? text.toLowerCase(Locale.ROOT) : "";

        for (Rule r : cfg.rules) {
            if (r == null || !r.enabled) continue;
            if (r.sourceDialogId != sourceDialogId) continue;
            if (r.targetDialogId == 0L || r.targetDialogId == sourceDialogId) continue;
            if (r.mediaOnly && !hasMedia) continue;
            if (!r.matchesKeywordLower(lowerText)) continue;
            matched.add(r);
        }
        return matched;
    }

    /**
     * Evaluates comma-separated keyword filters supporting both positive terms ({@code release})
     * and {@code -word} exclusions ({@code -ad, -promo}). Blank filter matches everything.
     */
    public static boolean matchesKeywordFilter(String text, String csvKeywords) {
        String lowerText = text != null ? text.toLowerCase(Locale.ROOT) : "";
        return matchesKeywordFilterLower(lowerText, csvKeywords);
    }

    private static boolean matchesKeywordFilterLower(String lowerText, String csvKeywords) {
        if (csvKeywords == null || csvKeywords.trim().isEmpty()) return true;
        List<String> inclusions = new ArrayList<>();
        List<String> exclusions = new ArrayList<>();
        String[] parts = csvKeywords.split(",");
        for (String p : parts) {
            String tok = p.trim().toLowerCase(Locale.ROOT);
            if (tok.isEmpty()) continue;
            if (tok.startsWith("-") && tok.length() > 1) {
                String ex = tok.substring(1).trim();
                if (!ex.isEmpty()) exclusions.add(ex);
            } else if (!"-".equals(tok)) {
                inclusions.add(tok);
            }
        }
        String safeLower = lowerText != null ? lowerText : "";
        for (String ex : exclusions) {
            if (safeLower.contains(ex)) return false;
        }
        if (inclusions.isEmpty()) return true;
        if (safeLower.isEmpty()) return false;
        for (String inc : inclusions) {
            if (safeLower.contains(inc)) return true;
        }
        return false;
    }

    /**
     * Detects 1-hop and N-hop forwarding cycles ({@code A -> B -> ... -> A}) before saving a rule.
     */
    public static boolean wouldCreateCycle(List<Rule> existingRules, Rule candidate, Rule editingExisting) {
        if (candidate == null || candidate.sourceDialogId == 0L || candidate.targetDialogId == 0L) {
            return false;
        }
        if (candidate.sourceDialogId == candidate.targetDialogId) {
            return true;
        }
        Map<Long, List<Long>> adj = new HashMap<>();
        String editId = editingExisting != null ? editingExisting.id : null;
        if (existingRules != null) {
            for (Rule r : existingRules) {
                if (r == null || !r.enabled || r.sourceDialogId == 0L || r.targetDialogId == 0L) continue;
                if (editingExisting != null && (r == editingExisting
                        || (editId != null && !editId.isEmpty() && editId.equals(r.id)))) {
                    continue;
                }
                adj.computeIfAbsent(r.sourceDialogId, k -> new ArrayList<>()).add(r.targetDialogId);
            }
        }
        adj.computeIfAbsent(candidate.sourceDialogId, k -> new ArrayList<>()).add(candidate.targetDialogId);

        Set<Long> visited = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(candidate.targetDialogId);
        visited.add(candidate.targetDialogId);
        while (!queue.isEmpty()) {
            long cur = queue.poll();
            if (cur == candidate.sourceDialogId) {
                return true;
            }
            List<Long> nexts = adj.get(cur);
            if (nexts == null) continue;
            for (long nxt : nexts) {
                if (visited.add(nxt)) {
                    queue.add(nxt);
                }
            }
        }
        return false;
    }

    /**
     * Pure-Java sliding-window rate limiter allowing at most {@link #MAX_FORWARDS_PER_MINUTE}
     * forwards within any 60-second window.
     */
    public static final class RateLimiter {
        private final long[] timestamps;
        private int count = 0;

        public RateLimiter(int maxPerMinute) {
            this.timestamps = new long[Math.max(1, maxPerMinute)];
        }

        public synchronized boolean tryAcquire(long nowMs) {
            long cutoff = nowMs - 60_000L;
            int write = 0;
            for (int i = 0; i < count; i++) {
                if (timestamps[i] >= cutoff) {
                    timestamps[write++] = timestamps[i];
                }
            }
            count = write;
            if (count >= timestamps.length) {
                return false;
            }
            timestamps[count++] = nowMs;
            return true;
        }
    }
}
