package com.magiii.televipnext.features.chats;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Configuration store for Chat &amp; Composer UX enhancements:
 * Mention by User ID, Plain-Text Paste, Hide Keyboard on Scroll, Disable Pull to Next Topic,
 * Hide Channel Share Button, Hide Reactions Under Messages, Fake Typing, and My Messages search.
 */
public final class ChatUxConfig {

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
        public boolean hideKeyboardOnScroll = false;
        public boolean disablePullToNextTopic = false;
        public boolean hideChannelShareButton = false;
        public boolean hideReactionsUnderMessages = false;
        public boolean showMyMessagesMenu = true;
        public boolean enableFakeTypingMenu = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.mentionById = this.mentionById;
            c.useNormalPaste = this.useNormalPaste;
            c.hideKeyboardOnScroll = this.hideKeyboardOnScroll;
            c.disablePullToNextTopic = this.disablePullToNextTopic;
            c.hideChannelShareButton = this.hideChannelShareButton;
            c.hideReactionsUnderMessages = this.hideReactionsUnderMessages;
            c.showMyMessagesMenu = this.showMyMessagesMenu;
            c.enableFakeTypingMenu = this.enableFakeTypingMenu;
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (mentionById) n++;
            if (useNormalPaste) n++;
            if (hideKeyboardOnScroll) n++;
            if (disablePullToNextTopic) n++;
            if (hideChannelShareButton) n++;
            if (hideReactionsUnderMessages) n++;
            if (showMyMessagesMenu) n++;
            if (enableFakeTypingMenu) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.ChatUxPackData, Keys.ChatUxPack),
                    State::new)
            .copy(State::copy)
            .customParser(ChatUxConfig::deserialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private ChatUxConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        if (ConfigManager.chatUxPack != null) {
            ConfigManager.chatUxPack.setEnable(norm.enabled);
        }
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static boolean isDisablePullToNextTopic() {
        State s = load();
        return s.enabled && s.disablePullToNextTopic;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("mentionById", s.mentionById);
        o.addProperty("useNormalPaste", s.useNormalPaste);
        o.addProperty("hideKeyboardOnScroll", s.hideKeyboardOnScroll);
        o.addProperty("disablePullToNextTopic", s.disablePullToNextTopic);
        o.addProperty("hideChannelShareButton", s.hideChannelShareButton);
        o.addProperty("hideReactionsUnderMessages", s.hideReactionsUnderMessages);
        o.addProperty("showMyMessagesMenu", s.showMyMessagesMenu);
        o.addProperty("enableFakeTypingMenu", s.enableFakeTypingMenu);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.mentionById = JsonConfigStore.optBool(o, "mentionById", true);
        s.useNormalPaste = JsonConfigStore.optBool(o, "useNormalPaste", false);
        s.hideKeyboardOnScroll = JsonConfigStore.optBool(o, "hideKeyboardOnScroll", false);
        s.disablePullToNextTopic = JsonConfigStore.optBool(o, "disablePullToNextTopic", false);
        s.hideChannelShareButton = JsonConfigStore.optBool(o, "hideChannelShareButton", false);
        s.hideReactionsUnderMessages = JsonConfigStore.optBool(o, "hideReactionsUnderMessages", false);
        s.showMyMessagesMenu = JsonConfigStore.optBool(o, "showMyMessagesMenu", true);
        s.enableFakeTypingMenu = JsonConfigStore.optBool(o, "enableFakeTypingMenu", false);
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + "/8)";
    }

    /**
     * Extracts all {@code @<userId>} and {@code tg://user?id=<userId>} mention tokens from text.
     */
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
