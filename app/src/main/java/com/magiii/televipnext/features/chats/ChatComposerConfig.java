package com.magiii.televipnext.features.chats;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Configuration store for Composer &amp; Sending UX enhancements:
 * Mention by ID, Plain-Text Paste, Composer RTL/LTR Text Direction menu,
 * Default Hide Sender on Forward, Photo Crop &amp; Caption Guard, and Hide Keyboard on Scroll.
 */
public final class ChatComposerConfig {

    public static final String MARK_RLM = "\u200F";
    public static final String MARK_LRM = "\u200E";
    public static final String MARK_ZWNJ = "\u200C";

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
        public boolean defaultHideSenderForward = false;
        public boolean guardPhotoCropAndCaptions = false;
        public boolean hideKeyboardOnScroll = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.mentionById = this.mentionById;
            c.useNormalPaste = this.useNormalPaste;
            c.composerTextDirectionMenu = this.composerTextDirectionMenu;
            c.defaultHideSenderForward = this.defaultHideSenderForward;
            c.guardPhotoCropAndCaptions = this.guardPhotoCropAndCaptions;
            c.hideKeyboardOnScroll = this.hideKeyboardOnScroll;
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (mentionById) n++;
            if (useNormalPaste) n++;
            if (composerTextDirectionMenu) n++;
            if (defaultHideSenderForward) n++;
            if (guardPhotoCropAndCaptions) n++;
            if (hideKeyboardOnScroll) n++;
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
        STORE.save(norm);
        if (ConfigManager.chatComposer != null) {
            ConfigManager.chatComposer.setEnable(norm.enabled);
        }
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
        o.addProperty("defaultHideSenderForward", s.defaultHideSenderForward);
        o.addProperty("guardPhotoCropAndCaptions", s.guardPhotoCropAndCaptions);
        o.addProperty("hideKeyboardOnScroll", s.hideKeyboardOnScroll);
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
        s.defaultHideSenderForward = JsonConfigStore.optBool(o, "defaultHideSenderForward", false);
        s.guardPhotoCropAndCaptions = JsonConfigStore.optBool(o, "guardPhotoCropAndCaptions", false);
        s.hideKeyboardOnScroll = JsonConfigStore.optBool(o, "hideKeyboardOnScroll", false);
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
