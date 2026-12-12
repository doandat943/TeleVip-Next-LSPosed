package com.magiii.televipnext.features.messages;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java store for hidden native Telegram message menu options and URL stripping helpers.
 */
public final class MessageMenuConfig {

    public static final class CapturedNativeOption {
        public final int optionId;
        public final String label;

        public CapturedNativeOption(int optionId, String label) {
            this.optionId = optionId;
            this.label = label != null ? label : "";
        }
    }

    /** Verified Telegram {@code ChatActivity.OPTION_*} popup IDs that users can optionally hide. */
    public static final Map<Integer, String> CUSTOMIZABLE_NATIVE_OPTIONS;
    static {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(8, "Reply");
        m.put(2, "Forward");
        m.put(3, "Copy");
        m.put(22, "Copy Link");
        m.put(13, "Pin");
        m.put(1, "Delete");
        m.put(4, "Save to Gallery");
        m.put(10, "Save to Downloads");
        m.put(11, "Add to GIFs");
        m.put(9, "Add to Stickers");
        m.put(12, "Edit");
        m.put(6, "Share");
        m.put(23, "Report");
        m.put(27, "View Replies");
        m.put(29, "Translate");
        m.put(30, "Transcribe");
        m.put(32, "View in Topic");
        CUSTOMIZABLE_NATIVE_OPTIONS = Collections.unmodifiableMap(m);
    }

    /** Returns the TeleVip {@link Keys} constant for a customizable native option ID, or {@code null}. */
    public static String getOptionLabelKey(int optionId) {
        switch (canonicalNativeOptionId(optionId)) {
            case 3: return Keys.CopyAction;
            case 22: return Keys.MsgMenuOptCopyLink;
            case 10: return Keys.MsgMenuOptSaveToDownloads;
            case 11: return Keys.MsgMenuOptAddToGifs;
            case 9: return Keys.MsgMenuOptAddToStickers;
            case 12: return Keys.AutoForwardEditRule;
            case 1: return Keys.AutoForwardDeleteRule;
            case 6: return Keys.MsgMenuOptShare;
            case 27: return Keys.MsgMenuOptViewReplies;
            case 30: return Keys.MsgMenuOptTranscribe;
            case 32: return Keys.MsgMenuOptViewInTopic;
            default: return null;
        }
    }

    /** Maps paired Telegram native option IDs (Unpin -> Pin, SaveToGallery2 -> SaveToGallery) to canonical keys. */
    public static int canonicalNativeOptionId(int optionId) {
        if (optionId == 14) return 13;
        if (optionId == 7) return 4;
        return optionId;
    }

    /** Expands user-hidden native option IDs with paired Telegram IDs (Pin/Unpin, Gallery variants). */
    public static Set<Integer> expandHiddenOptionIds(Set<Integer> hiddenIds) {
        if (hiddenIds == null || hiddenIds.isEmpty()) return Collections.emptySet();
        Set<Integer> expanded = new LinkedHashSet<>(hiddenIds);
        if (expanded.contains(13)) {
            expanded.add(14); // OPTION_UNPIN
        }
        if (expanded.contains(4)) {
            expanded.add(7); // OPTION_SAVE_TO_GALLERY2
        }
        return expanded;
    }

    public static final class State {
        public final Set<Integer> hiddenNativeOptionIds = new LinkedHashSet<>();

        public State copy() {
            State c = new State();
            c.hiddenNativeOptionIds.addAll(this.hiddenNativeOptionIds);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.MessageMenuData, null), State::new)
            .copy(State::copy)
            .customParser(MessageMenuConfig::deserialize)
            .customSerializer(MessageMenuConfig::serialize)
            .build();

    private MessageMenuConfig() {}

    public static State load() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        STORE.save(state != null ? state : new State());
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static JsonConfigStore<State> getStoreForTests() {
        return STORE;
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        JsonArray arr = new JsonArray();
        for (Integer id : s.hiddenNativeOptionIds) {
            if (id != null) arr.add(id);
        }
        o.add("hiddenNativeOptionIds", arr);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        if (o.has("hiddenNativeOptionIds") && o.get("hiddenNativeOptionIds").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("hiddenNativeOptionIds")) {
                try {
                    s.hiddenNativeOptionIds.add(el.getAsInt());
                } catch (Throwable ignored) {}
            }
        }
        return s;
    }

    /** Strips HTTP/HTTPS/t.me URLs from text for "Copy Without Links". */
    public static String stripUrls(String text) {
        if (text == null || text.isEmpty()) return "";
        String cleaned = text.replaceAll("(?i)(?:https?://|tg://|www\\.)\\S+", "");
        cleaned = cleaned.replaceAll("[ \\t]{2,}", " ").replaceAll(" *\\n *", "\n");
        return cleaned.trim();
    }

    /** Removes hidden native option IDs (plus paired IDs) from parallel popup lists in reverse order. */
    public static int pruneHiddenNativeOptions(
            List<?> items, List<Integer> options, List<Integer> icons, Set<Integer> hiddenIds) {
        return pruneAndCaptureHiddenNativeOptions(items, options, icons, hiddenIds, null, null);
    }

    /**
     * Captures localized labels & option IDs of visible and hidden native items in original menu order,
     * then removes hidden options (plus paired IDs) from parallel popup lists in reverse order.
     */
    public static int pruneAndCaptureHiddenNativeOptions(
            List<?> items,
            List<Integer> options,
            List<Integer> icons,
            Set<Integer> hiddenIds,
            List<CapturedNativeOption> outHidden,
            List<CapturedNativeOption> outVisible) {
        if (items == null || options == null) return 0;
        Set<Integer> expanded = expandHiddenOptionIds(hiddenIds);
        int n = Math.min(items.size(), options.size());
        if (outHidden != null || outVisible != null) {
            for (int i = 0; i < n; i++) {
                Integer optId = options.get(i);
                if (optId == null) continue;
                Object rawItem = items.get(i);
                String label = rawItem != null ? String.valueOf(rawItem).trim() : "";
                if (expanded.contains(optId)) {
                    if (outHidden != null) {
                        outHidden.add(new CapturedNativeOption(optId, label));
                    }
                } else if (outVisible != null) {
                    outVisible.add(new CapturedNativeOption(optId, label));
                }
            }
        }
        if (expanded.isEmpty()) return 0;
        int removed = 0;
        for (int i = n - 1; i >= 0; i--) {
            Integer optId = options.get(i);
            if (optId != null && expanded.contains(optId)) {
                items.remove(i);
                options.remove(i);
                if (icons != null && i < icons.size()) {
                    icons.remove(i);
                }
                removed++;
            }
        }
        return removed;
    }
}
