package com.magiii.televipnext.features.ui.remarks;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Per-account, per-dialog Local Chat Remarks store.
 * <p>
 * Personal remarks live in {@link Keys#ChatRemarksData} (account-scoped, excluded from portable
 * Settings backups and preserved across Factory Reset), while the app-wide portable toggles
 * {@link Keys#ChatRemarks} (enabled, default {@code true}) and {@link Keys#ChatRemarksShowOriginal}
 * (display {@code Remark (Original)}, default {@code false}) live in {@link ConfigPreferences}.
 */
public final class ChatRemarksConfig {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_REMARK_LENGTH = 80;
    private static final int MAX_HUB_BADGE_LENGTH = 16;

    private static final Pattern COMBINING_MARKS_RE = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern WHITESPACE_RUN_RE = Pattern.compile("[\\r\\n\\t]+");

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.ChatRemarksData, null), State::new)
            .copy(State::copy)
            .normalizer(State::normalize)
            .build();

    private static volatile Boolean cachedEnabled;
    private static volatile Boolean cachedShowOriginal;
    private static volatile Boolean testEnabledOverride;
    private static volatile Boolean testShowOriginalOverride;

    private ChatRemarksConfig() {}

    public static final class State {
        public int schemaVersion = SCHEMA_VERSION;
        public Map<String, String> remarks = new LinkedHashMap<>();

        public State copy() {
            State c = new State();
            c.schemaVersion = SCHEMA_VERSION;
            c.remarks = new LinkedHashMap<>();
            if (remarks != null) {
                for (Map.Entry<String, String> e : remarks.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        c.remarks.put(e.getKey(), e.getValue());
                    }
                }
            }
            return c;
        }

        public void normalize() {
            schemaVersion = SCHEMA_VERSION;
            if (remarks == null) {
                remarks = new LinkedHashMap<>();
                return;
            }
            Map<String, String> cleaned = new LinkedHashMap<>();
            Iterator<Map.Entry<String, String>> it = remarks.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, String> e = it.next();
                String key = e.getKey();
                if (key == null || !isValidDialogKey(key)) continue;
                String val = sanitizeRemark(e.getValue());
                if (!val.isEmpty()) {
                    cleaned.put(key.trim(), val);
                }
            }
            remarks = cleaned;
        }
    }

    public static String dialogKey(int account, long dialogId) {
        return Math.max(0, account) + ":" + dialogId;
    }

    static boolean isValidDialogKey(String rawKey) {
        if (rawKey == null) return false;
        String k = rawKey.trim();
        int sep = k.indexOf(':');
        if (sep <= 0 || sep >= k.length() - 1) return false;
        try {
            int acc = Integer.parseInt(k.substring(0, sep));
            long did = Long.parseLong(k.substring(sep + 1));
            return acc >= 0 && did != 0L;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    public static String sanitizeRemark(String raw) {
        if (raw == null) return "";
        String singleLine = WHITESPACE_RUN_RE.matcher(raw).replaceAll(" ");
        StringBuilder sb = new StringBuilder(singleLine.length());
        for (int i = 0; i < singleLine.length(); i++) {
            char c = singleLine.charAt(i);
            if (c < 0x20 || c == 0x7F) continue;
            sb.append(c);
        }
        String trimmed = sb.toString().trim();
        if (trimmed.length() > MAX_REMARK_LENGTH) {
            int cut = MAX_REMARK_LENGTH;
            if (Character.isHighSurrogate(trimmed.charAt(cut - 1))) {
                cut--;
            }
            trimmed = trimmed.substring(0, cut).trim();
        }
        return trimmed;
    }

    public static boolean isEnabled() {
        Boolean testOv = testEnabledOverride;
        if (testOv != null) return testOv;
        Boolean cached = cachedEnabled;
        if (cached != null) return cached;
        boolean val = !ConfigPreferences.isInitialized()
                || !ConfigPreferences.contains(Keys.ChatRemarks)
                || ConfigPreferences.getBoolean(Keys.ChatRemarks);
        cachedEnabled = val;
        return val;
    }

    public static void setEnabled(boolean enabled) {
        if (testEnabledOverride != null) {
            testEnabledOverride = enabled;
        } else if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.ChatRemarks, enabled);
        }
        cachedEnabled = enabled;
    }

    public static boolean isShowOriginalEnabled() {
        Boolean testOv = testShowOriginalOverride;
        if (testOv != null) return testOv;
        Boolean cached = cachedShowOriginal;
        if (cached != null) return cached;
        boolean val = ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.ChatRemarksShowOriginal);
        cachedShowOriginal = val;
        return val;
    }

    public static void setShowOriginalEnabled(boolean enabled) {
        if (testShowOriginalOverride != null) {
            testShowOriginalOverride = enabled;
        } else if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.ChatRemarksShowOriginal, enabled);
        }
        cachedShowOriginal = enabled;
    }

    /**
     * Zero-allocation hot-path guard for UI hooks.
     */
    public static boolean isActive() {
        if (!isEnabled()) return false;
        Map<String, String> map = STORE.get().remarks;
        return map != null && !map.isEmpty();
    }

    public static int getVersion() {
        return STORE.getVersion();
    }

    public static State getState() {
        return STORE.get();
    }

    public static void addListener(Runnable listener) {
        STORE.addListener(listener);
    }

    /**
     * Returns the stored remark regardless of whether the master toggle is currently ON.
     * Used by editors and the manager sheet.
     */
    public static String getStoredRemark(int account, long dialogId) {
        if (dialogId == 0L) return null;
        Map<String, String> map = STORE.get().remarks;
        if (map == null || map.isEmpty()) return null;
        String val = map.get(dialogKey(account, dialogId));
        return (val != null && !val.isEmpty()) ? val : null;
    }

    /**
     * Returns the active remark for display, or {@code null} if disabled or unset.
     */
    public static String getRemark(int account, long dialogId) {
        if (!isEnabled()) return null;
        return getStoredRemark(account, dialogId);
    }

    /**
     * Formats the final display name for UI rendering, respecting {@link #isEnabled()} and
     * {@link #isShowOriginalEnabled()}. Returns {@code null} when no override should be applied.
     */
    public static String formatDisplayName(int account, long dialogId, CharSequence originalName) {
        String remark = getRemark(account, dialogId);
        if (remark == null) return null;
        if (!isShowOriginalEnabled() || originalName == null) {
            return remark;
        }
        String orig = originalName.toString().trim();
        if (orig.isEmpty() || orig.equalsIgnoreCase(remark)) {
            return remark;
        }
        return remark + " (" + orig + ")";
    }

    public static void setRemark(int account, long dialogId, String rawRemark) {
        if (dialogId == 0L) return;
        final String clean = sanitizeRemark(rawRemark);
        final String key = dialogKey(account, dialogId);
        STORE.updateIfChanged(s -> {
            String prev = s.remarks.get(key);
            if (clean.isEmpty()) {
                return s.remarks.remove(key) != null;
            }
            if (clean.equals(prev)) {
                return false;
            }
            s.remarks.put(key, clean);
            return true;
        });
    }

    public static void clearRemark(int account, long dialogId) {
        setRemark(account, dialogId, null);
    }

    public static void clearAllRemarks(int account) {
        final String prefix = Math.max(0, account) + ":";
        STORE.updateIfChanged(s -> {
            boolean removed = false;
            Iterator<String> it = s.remarks.keySet().iterator();
            while (it.hasNext()) {
                String k = it.next();
                if (k != null && k.startsWith(prefix)) {
                    it.remove();
                    removed = true;
                }
            }
            return removed;
        });
    }

    public static void clearAllRemarks() {
        STORE.updateIfChanged(s -> {
            if (s.remarks.isEmpty()) return false;
            s.remarks.clear();
            return true;
        });
    }

    public static Map<Long, String> getRemarksForAccount(int account) {
        Map<String, String> all = STORE.get().remarks;
        if (all == null || all.isEmpty()) return Collections.emptyMap();
        String prefix = Math.max(0, account) + ":";
        Map<Long, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : all.entrySet()) {
            String k = e.getKey();
            String v = e.getValue();
            if (k == null || v == null || v.isEmpty() || !k.startsWith(prefix)) continue;
            try {
                long did = Long.parseLong(k.substring(prefix.length()));
                if (did != 0L) {
                    out.put(did, v);
                }
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    public static int countAll() {
        Map<String, String> all = STORE.get().remarks;
        return all != null ? all.size() : 0;
    }

    public static List<Long> findMatchingDialogIds(int account, String rawQuery) {
        String normQuery = normalizeForSearch(rawQuery);
        if (normQuery.isEmpty() || !isActive()) return Collections.emptyList();
        Map<String, String> all = STORE.get().remarks;
        if (all == null || all.isEmpty()) return Collections.emptyList();

        String prefix = Math.max(0, account) + ":";
        List<Long> matches = new ArrayList<>();
        for (Map.Entry<String, String> e : all.entrySet()) {
            String k = e.getKey();
            String v = e.getValue();
            if (k == null || v == null || v.isEmpty() || !k.startsWith(prefix)) continue;
            if (normalizeForSearch(v).contains(normQuery)) {
                try {
                    long did = Long.parseLong(k.substring(prefix.length()));
                    if (did != 0L) {
                        matches.add(did);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        return matches;
    }

    public static String normalizeForSearch(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        String decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD);
        String stripped = COMBINING_MARKS_RE.matcher(decomposed).replaceAll("");
        return stripped.replace('\u0111', 'd').replace('\u0110', 'd').toLowerCase(Locale.ROOT);
    }

    public static String badgeLabelForChat(int account, long dialogId) {
        String remark = getRemark(account, dialogId);
        if (remark == null) return null;
        if (remark.length() <= MAX_HUB_BADGE_LENGTH) {
            return remark;
        }
        int cut = MAX_HUB_BADGE_LENGTH - 1;
        if (Character.isHighSurrogate(remark.charAt(cut - 1))) {
            cut--;
        }
        return remark.substring(0, cut).trim() + "\u2026";
    }

    public static String formatSummaryLabel(
            boolean enabled, int visibleCount, String offLabel, String noneLabel, String countFormat) {
        if (!enabled) return offLabel;
        if (visibleCount <= 0) return noneLabel;
        try {
            return String.format(Locale.getDefault(), countFormat, visibleCount);
        } catch (Throwable ignored) {
            return String.valueOf(visibleCount);
        }
    }

    public static void invalidateCache() {
        cachedEnabled = null;
        cachedShowOriginal = null;
        STORE.invalidateCache();
    }

    public static State parseFromJson(String json) {
        return STORE.parseFromJson(json);
    }

    public static String toJson(State state) {
        return STORE.toJson(state);
    }

    public static void setTestStorage(JsonConfigStore.StorageAdapter storage) {
        testEnabledOverride = Boolean.TRUE;
        testShowOriginalOverride = Boolean.FALSE;
        cachedEnabled = null;
        cachedShowOriginal = null;
        STORE.setTestStorage(storage);
    }

    public static void resetForTests() {
        testEnabledOverride = null;
        testShowOriginalOverride = null;
        cachedEnabled = null;
        cachedShowOriginal = null;
        STORE.resetForTests();
    }
}
