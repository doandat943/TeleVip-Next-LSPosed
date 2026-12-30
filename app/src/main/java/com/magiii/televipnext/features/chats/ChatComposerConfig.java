package com.magiii.televipnext.features.chats;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Configuration store for Composer &amp; Sending UX enhancements:
 * Mention by ID, Plain-Text Paste, Composer RTL/LTR Text Direction menu,
 * Photo Crop &amp; Caption Guard, Hide Keyboard on Scroll, and Don't Auto-Save Forwarded GIFs.
 */
public final class ChatComposerConfig {

    public static final String MARK_RLM = "\u200F";
    public static final String MARK_LRM = "\u200E";
    public static final String MARK_ZWNJ = "\u200C";

    public static final int DEFAULT_AUTO_MERGE_WINDOW_SEC = 120;
    public static final int MIN_AUTO_MERGE_WINDOW_SEC = 10;
    public static final int MAX_AUTO_MERGE_WINDOW_SEC = 3600;
    public static final int[] AUTO_MERGE_WINDOW_PRESETS = {60, 120, 300};

    public static final int MENTION_SEP_OFF = MentionSeparatorHelper.MODE_OFF;
    public static final int MENTION_SEP_COMMA = MentionSeparatorHelper.MODE_COMMA;
    public static final int MENTION_SEP_COLON = MentionSeparatorHelper.MODE_COLON;

    private static final Pattern MENTION_ID_PATTERN =
            Pattern.compile("(?:(?<![A-Za-z0-9_])@|tg://user\\?id=)(\\d{5,15})(?![0-9])");

    public static final class MentionToken {
        public final int start;
        public final int end;
        public final long userId;

        public MentionToken(int start, int end, long userId) {
            this.start = start;
            this.end = end;
            this.userId = userId;
        }
    }

    public static final class State {
        public boolean enabled = false;
        public boolean mentionById = true;
        public boolean useNormalPaste = false;
        public boolean composerTextDirectionMenu = false;
        public boolean guardPhotoCropAndCaptions = false;
        public boolean hideKeyboardOnScroll = false;
        public boolean skipForwardedGifSave = false;
        public boolean autoMergeMessages = false;
        public int autoMergeWindowSec = DEFAULT_AUTO_MERGE_WINDOW_SEC;
        public boolean showCharCounter = false;
        public int mentionSeparatorMode = MENTION_SEP_OFF;
        public boolean dropScreenshotCaption = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.mentionById = this.mentionById;
            c.useNormalPaste = this.useNormalPaste;
            c.composerTextDirectionMenu = this.composerTextDirectionMenu;
            c.guardPhotoCropAndCaptions = this.guardPhotoCropAndCaptions;
            c.hideKeyboardOnScroll = this.hideKeyboardOnScroll;
            c.skipForwardedGifSave = this.skipForwardedGifSave;
            c.autoMergeMessages = this.autoMergeMessages;
            c.autoMergeWindowSec = this.autoMergeWindowSec;
            c.showCharCounter = this.showCharCounter;
            c.mentionSeparatorMode = this.mentionSeparatorMode;
            c.dropScreenshotCaption = this.dropScreenshotCaption;
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (mentionById) n++;
            if (useNormalPaste) n++;
            if (composerTextDirectionMenu) n++;
            if (guardPhotoCropAndCaptions) n++;
            if (hideKeyboardOnScroll) n++;
            if (skipForwardedGifSave) n++;
            if (autoMergeMessages) n++;
            if (showCharCounter) n++;
            if (normalizeMentionSeparatorMode(mentionSeparatorMode) != MENTION_SEP_OFF) n++;
            if (dropScreenshotCaption) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.ChatComposerData, Keys.ChatComposer),
                    State::new)
            .copy(State::copy)
            .customParser(ChatComposerConfig::deserialize)
            .customSerializer(ChatComposerConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private ChatComposerConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        norm.autoMergeWindowSec = normalizeAutoMergeWindowSec(norm.autoMergeWindowSec);
        norm.mentionSeparatorMode = normalizeMentionSeparatorMode(norm.mentionSeparatorMode);
        STORE.save(norm);
    }

    public static int normalizeAutoMergeWindowSec(int sec) {
        if (sec < MIN_AUTO_MERGE_WINDOW_SEC) return MIN_AUTO_MERGE_WINDOW_SEC;
        if (sec > MAX_AUTO_MERGE_WINDOW_SEC) return MAX_AUTO_MERGE_WINDOW_SEC;
        return sec;
    }

    public static int normalizeMentionSeparatorMode(int mode) {
        return MentionSeparatorHelper.normalizeMode(mode);
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    /**
     * Computes the UTF-16 insertion offset for a directional control mark (RLM / LRM / ZWNJ).
     */
    public static int computeDirectionMarkerInsertOffset(CharSequence text, int cursorOffset, String marker) {
        String safe = text != null ? text.toString() : "";
        int pos = Math.max(0, Math.min(safe.length(), cursorOffset));
        if (MARK_ZWNJ.equals(marker)) {
            return pos;
        }
        int lineStart = safe.lastIndexOf('\n', Math.max(0, pos - 1));
        return lineStart < 0 ? 0 : lineStart + 1;
    }

    /**
     * Pure-Java helper that inserts a Unicode directional control mark (RLM / LRM / ZWNJ)
     * at the start of the active line or selection offset.
     */
    public static String insertDirectionMarker(String text, int cursorOffset, String marker) {
        String safe = text != null ? text : "";
        String mark = marker != null ? marker : "";
        if (mark.isEmpty()) return safe;
        int insertAt = computeDirectionMarkerInsertOffset(safe, cursorOffset, mark);
        return safe.substring(0, insertAt) + mark + safe.substring(insertAt);
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("mentionById", s.mentionById);
        o.addProperty("useNormalPaste", s.useNormalPaste);
        o.addProperty("composerTextDirectionMenu", s.composerTextDirectionMenu);
        o.addProperty("guardPhotoCropAndCaptions", s.guardPhotoCropAndCaptions);
        o.addProperty("hideKeyboardOnScroll", s.hideKeyboardOnScroll);
        o.addProperty("skipForwardedGifSave", s.skipForwardedGifSave);
        o.addProperty("autoMergeMessages", s.autoMergeMessages);
        o.addProperty("autoMergeWindowSec", normalizeAutoMergeWindowSec(s.autoMergeWindowSec));
        o.addProperty("showCharCounter", s.showCharCounter);
        o.addProperty("mentionSeparatorMode", normalizeMentionSeparatorMode(s.mentionSeparatorMode));
        o.addProperty("dropScreenshotCaption", s.dropScreenshotCaption);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.mentionById = JsonConfigStore.optBool(o, "mentionById", true);
        s.useNormalPaste = JsonConfigStore.optBool(o, "useNormalPaste", false);
        s.composerTextDirectionMenu = JsonConfigStore.optBool(o, "composerTextDirectionMenu", false);
        s.guardPhotoCropAndCaptions = JsonConfigStore.optBool(o, "guardPhotoCropAndCaptions", false);
        s.hideKeyboardOnScroll = JsonConfigStore.optBool(o, "hideKeyboardOnScroll", false);
        s.skipForwardedGifSave = JsonConfigStore.optBool(o, "skipForwardedGifSave", false);
        s.autoMergeMessages = JsonConfigStore.optBool(o, "autoMergeMessages", false);
        s.autoMergeWindowSec = normalizeAutoMergeWindowSec(
                JsonConfigStore.optInt(o, "autoMergeWindowSec", DEFAULT_AUTO_MERGE_WINDOW_SEC));
        s.showCharCounter = JsonConfigStore.optBool(o, "showCharCounter", false);
        s.mentionSeparatorMode = normalizeMentionSeparatorMode(
                JsonConfigStore.optInt(o, "mentionSeparatorMode", MENTION_SEP_OFF));
        s.dropScreenshotCaption = JsonConfigStore.optBool(o, "dropScreenshotCaption", false);
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }

    public static List<MentionToken> findMentionByIdTokens(String text) {
        List<MentionToken> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        Matcher m = MENTION_ID_PATTERN.matcher(text);
        while (m.find()) {
            try {
                long uid = Long.parseLong(m.group(1));
                if (uid > 0L) {
                    out.add(new MentionToken(m.start(), m.end(), uid));
                }
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }
}
