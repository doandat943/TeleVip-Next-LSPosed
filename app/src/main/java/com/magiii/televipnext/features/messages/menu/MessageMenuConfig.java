package com.magiii.televipnext.features.messages.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java store for hidden native Telegram message menu options, custom native ordering,
 * and URL stripping helpers.
 */
public final class MessageMenuConfig {

    public static final class CapturedNativeOption {
        public final int optionId;
        public final String label;
        public final int iconRes;

        public CapturedNativeOption(int optionId, String label) {
            this(optionId, label, 0);
        }

        public CapturedNativeOption(int optionId, String label, int iconRes) {
            this.optionId = optionId;
            this.label = label != null ? label : "";
            this.iconRes = iconRes;
        }
    }

    /** Verified Telegram {@code ChatActivity.OPTION_*} popup IDs that users can optionally hide or reorder. */
    public static final Map<Integer, String> CUSTOMIZABLE_NATIVE_OPTIONS;
    public static final List<Integer> DEFAULT_NATIVE_ORDER;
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
        DEFAULT_NATIVE_ORDER = Collections.unmodifiableList(new ArrayList<>(m.keySet()));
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
        public final Set<Integer> unpinnedNativeOptionIds = new LinkedHashSet<>();
        public final List<Integer> nativeOptionOrder = new ArrayList<>();

        public State copy() {
            State c = new State();
            c.hiddenNativeOptionIds.addAll(this.hiddenNativeOptionIds);
            c.unpinnedNativeOptionIds.addAll(this.unpinnedNativeOptionIds);
            c.nativeOptionOrder.addAll(this.nativeOptionOrder);
            return c;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.MessageMenuData, null), State::new)
            .copy(State::copy)
            .customParser(MessageMenuConfig::deserialize)
            .customSerializer(MessageMenuConfig::serialize)
            .normalizer(MessageMenuConfig::normalizeState)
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

    private static void normalizeState(State s) {
        if (s == null) return;
        s.hiddenNativeOptionIds.removeIf(id -> id == null || !CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(id));
        s.unpinnedNativeOptionIds.removeIf(id ->
                id == null
                        || !CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(id)
                        || s.hiddenNativeOptionIds.contains(id));
        MenuHubConfig.normalizeOrder(
                s.nativeOptionOrder, CUSTOMIZABLE_NATIVE_OPTIONS.keySet(), DEFAULT_NATIVE_ORDER);
    }

    public static boolean isNativePinned(State s, int optionId) {
        int c = canonicalNativeOptionId(optionId);
        if (!CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(c) || s == null) return true;
        return !s.hiddenNativeOptionIds.contains(c) && !s.unpinnedNativeOptionIds.contains(c);
    }

    public static void setNativePinned(State s, int optionId, boolean pinned) {
        if (s == null) return;
        int c = canonicalNativeOptionId(optionId);
        if (!CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(c)) return;
        if (pinned) {
            s.unpinnedNativeOptionIds.remove(c);
            s.hiddenNativeOptionIds.remove(c);
        } else if (!s.hiddenNativeOptionIds.contains(c)) {
            s.unpinnedNativeOptionIds.add(c);
        }
    }

    public static boolean toggleNativePin(State s, int optionId) {
        boolean next = !isNativePinned(s, optionId);
        setNativePinned(s, optionId, next);
        return next;
    }

    public static boolean isNativeHidden(State s, int optionId) {
        return s != null && s.hiddenNativeOptionIds.contains(canonicalNativeOptionId(optionId));
    }

    public static void setNativeHidden(State s, int optionId, boolean hidden) {
        if (s == null) return;
        int c = canonicalNativeOptionId(optionId);
        if (!CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(c)) return;
        if (hidden) {
            s.hiddenNativeOptionIds.add(c);
            s.unpinnedNativeOptionIds.remove(c);
        } else {
            s.hiddenNativeOptionIds.remove(c);
        }
    }

    public static Set<Integer> resolveOuterPrunedOptionIds(State s, int messageMenuMode) {
        if (s == null) return Collections.emptySet();
        if (MenuHubConfig.clampMode(messageMenuMode) == MenuHubConfig.MODE_FLAT) {
            return new LinkedHashSet<>(s.hiddenNativeOptionIds);
        }
        Set<Integer> pruned = new LinkedHashSet<>(s.hiddenNativeOptionIds);
        pruned.addAll(s.unpinnedNativeOptionIds);
        return pruned;
    }

    public static List<Integer> getOrderedCustomizableNativeIds(State s) {
        return MenuHubConfig.mergeOrder(s != null ? s.nativeOptionOrder : null, DEFAULT_NATIVE_ORDER);
    }

    public static boolean moveVisibleNativeOption(
            State s, List<Integer> visibleIds, int targetId, int delta) {
        return s != null && MenuHubConfig.moveVisibleItem(
                s.nativeOptionOrder, DEFAULT_NATIVE_ORDER, visibleIds, targetId, delta);
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        JsonArray arr = new JsonArray();
        for (Integer id : s.hiddenNativeOptionIds) {
            if (id != null) arr.add(id);
        }
        o.add("hiddenNativeOptionIds", arr);
        if (!s.unpinnedNativeOptionIds.isEmpty()) {
            JsonArray unpinArr = new JsonArray();
            for (Integer id : s.unpinnedNativeOptionIds) {
                if (id != null && CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(id)) {
                    unpinArr.add(id);
                }
            }
            if (unpinArr.size() > 0) {
                o.add("unpinnedNativeOptionIds", unpinArr);
            }
        }
        if (!s.nativeOptionOrder.isEmpty()) {
            JsonArray ordArr = new JsonArray();
            for (Integer id : s.nativeOptionOrder) {
                if (id != null && CUSTOMIZABLE_NATIVE_OPTIONS.containsKey(id)) {
                    ordArr.add(id);
                }
            }
            if (ordArr.size() > 0) {
                o.add("nativeOptionOrder", ordArr);
            }
        }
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
        if (o.has("unpinnedNativeOptionIds") && o.get("unpinnedNativeOptionIds").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("unpinnedNativeOptionIds")) {
                try {
                    s.unpinnedNativeOptionIds.add(el.getAsInt());
                } catch (Throwable ignored) {}
            }
        }
        if (o.has("nativeOptionOrder") && o.get("nativeOptionOrder").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("nativeOptionOrder")) {
                try {
                    s.nativeOptionOrder.add(el.getAsInt());
                } catch (Throwable ignored) {}
            }
        }
        normalizeState(s);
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
     * Applies 3-state routing for Telegram native options: captures hidden options into
     * {@code outHidden} and active options (both pinned-outer and unpinned-in-hub) into
     * {@code outActive}, then prunes outer-menu items according to {@code messageMenuMode}.
     */
    public static int applyNativeMenuConfig(
            List<?> items,
            List<Integer> options,
            List<Integer> icons,
            State msgCfg,
            int messageMenuMode,
            List<CapturedNativeOption> outActive,
            List<CapturedNativeOption> outHidden) {
        Set<Integer> hiddenCaptureIds = msgCfg != null ? msgCfg.hiddenNativeOptionIds : Collections.emptySet();
        Set<Integer> outerPruneIds = resolveOuterPrunedOptionIds(msgCfg, messageMenuMode);
        return applyCaptureAndPrune(
                items, options, icons, hiddenCaptureIds, outerPruneIds, outActive, outHidden);
    }

    /**
     * Captures localized labels &amp; option IDs of visible and hidden native items in original menu order,
     * then removes hidden options (plus paired IDs) from parallel popup lists in reverse order.
     */
    public static int pruneAndCaptureHiddenNativeOptions(
            List<?> items,
            List<Integer> options,
            List<Integer> icons,
            Set<Integer> hiddenIds,
            List<CapturedNativeOption> outHidden,
            List<CapturedNativeOption> outVisible) {
        return applyCaptureAndPrune(
                items, options, icons, hiddenIds, hiddenIds, outVisible, outHidden);
    }

    private static int applyCaptureAndPrune(
            List<?> items,
            List<Integer> options,
            List<Integer> icons,
            Set<Integer> hiddenCaptureIds,
            Set<Integer> outerPruneIds,
            List<CapturedNativeOption> outActive,
            List<CapturedNativeOption> outHidden) {
        if (items == null || options == null) return 0;
        Set<Integer> expandedHidden = expandHiddenOptionIds(hiddenCaptureIds);
        Set<Integer> expandedOuterPrune = expandHiddenOptionIds(outerPruneIds);
        int n = Math.min(items.size(), options.size());
        if (outHidden != null || outActive != null) {
            for (int i = 0; i < n; i++) {
                Integer optId = options.get(i);
                if (optId == null) continue;
                Object rawItem = items.get(i);
                String label = rawItem != null ? String.valueOf(rawItem).trim() : "";
                int iconRes = (icons != null && i < icons.size() && icons.get(i) != null)
                        ? icons.get(i) : 0;
                if (expandedHidden.contains(optId)) {
                    if (outHidden != null) {
                        outHidden.add(new CapturedNativeOption(optId, label, iconRes));
                    }
                } else if (outActive != null) {
                    outActive.add(new CapturedNativeOption(optId, label, iconRes));
                }
            }
        }
        if (expandedOuterPrune.isEmpty()) return 0;
        int removed = 0;
        for (int i = n - 1; i >= 0; i--) {
            Integer optId = options.get(i);
            if (optId != null && expandedOuterPrune.contains(optId)) {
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

    private static final class RankedNativeSlot<T> {
        final int rank;
        final int origIdx;
        final T item;
        final Integer optionId;
        final Integer icon;

        RankedNativeSlot(int rank, int origIdx, T item, Integer optionId, Integer icon) {
            this.rank = rank;
            this.origIdx = origIdx;
            this.item = item;
            this.optionId = optionId;
            this.icon = icon;
        }
    }

    /**
     * Stably reorders customizable native Telegram options in-place across their original slots
     * while leaving unlisted native options untouched in place.
     */
    public static <T> void reorderNativeOptions(
            List<T> items,
            List<Integer> options,
            List<Integer> icons,
            List<Integer> customOrder) {
        if (items == null || options == null || customOrder == null || customOrder.isEmpty()) return;
        int n = Math.min(items.size(), options.size());
        if (n < 2) return;

        Map<Integer, Integer> rankById = new HashMap<>(customOrder.size());
        for (int i = 0; i < customOrder.size(); i++) {
            Integer id = customOrder.get(i);
            if (id != null) rankById.putIfAbsent(id, i);
        }

        List<Integer> slotIndices = new ArrayList<>();
        List<RankedNativeSlot<T>> slots = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Integer optId = options.get(i);
            if (optId == null) continue;
            Integer rank = rankById.get(canonicalNativeOptionId(optId));
            if (rank != null) {
                slotIndices.add(i);
                Integer icon = (icons != null && i < icons.size()) ? icons.get(i) : null;
                slots.add(new RankedNativeSlot<>(rank, i, items.get(i), optId, icon));
            }
        }
        if (slots.size() < 2) return;

        slots.sort(Comparator.comparingInt((RankedNativeSlot<T> a) -> a.rank).thenComparingInt(a -> a.origIdx));
        for (int k = 0; k < slotIndices.size(); k++) {
            int slot = slotIndices.get(k);
            RankedNativeSlot<T> entry = slots.get(k);
            items.set(slot, entry.item);
            options.set(slot, entry.optionId);
            if (icons != null && slot < icons.size() && entry.icon != null) {
                icons.set(slot, entry.icon);
            }
        }
    }

    /** Stably sorts captured native options according to {@code customOrder}. */
    public static void sortCapturedNativeOptions(
            List<CapturedNativeOption> list, List<Integer> customOrder) {
        if (list == null || list.size() < 2 || customOrder == null || customOrder.isEmpty()) return;
        Map<Integer, Integer> rankById = new HashMap<>(customOrder.size());
        for (int i = 0; i < customOrder.size(); i++) {
            Integer id = customOrder.get(i);
            if (id != null) rankById.putIfAbsent(id, i);
        }
        list.sort(Comparator.comparingInt(o ->
                rankById.getOrDefault(canonicalNativeOptionId(o.optionId), Integer.MAX_VALUE)));
    }
}
