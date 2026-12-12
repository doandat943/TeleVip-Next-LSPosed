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
 * Mention by ID, Plain-Text Paste, Hide Keyboard on Scroll, Disable Pull to Next Topic,
 * Reactions &amp; Stickers controls (double-tap off, effects off, hide time, sticker scale, keep cache),
 * Chat Declutter (channel share, channel bar buttons, greeting stickers, translate bar, Send as),
 * Default Hide Sender on Forward, Composer RTL/LTR Text Direction menu, Crop &amp; Caption Guard,
 * My Messages, Fake Typing, and Special Contacts tracking.
 */
public final class ChatUxConfig {

    public static final int[] STICKER_SCALE_PRESETS = {60, 75, 100, 115, 130};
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
        public boolean hideKeyboardOnScroll = false;
        public boolean disablePullToNextTopic = false;
        public boolean hideChannelShareButton = false;
        public boolean hideReactionsUnderMessages = false;
        public boolean showMyMessagesMenu = true;
        public boolean enableFakeTypingMenu = false;
        // Wave 2 Chat & Composer UX
        public boolean disableDoubleTapReaction = false;
        public boolean turnOffReactionEffects = false;
        public boolean hideGreetingStickers = false;
        public boolean hideTranslateBar = false;
        public boolean hideChannelBarButtons = false;
        public boolean hideSendAsButton = false;
        public boolean hideTimeOnStickers = false;
        public int stickerScalePercent = 100;
        public boolean keepDownloadedStickers = false;
        public boolean defaultHideSenderForward = false;
        public boolean composerTextDirectionMenu = false;
        public boolean guardPhotoCropAndCaptions = false;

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
            c.disableDoubleTapReaction = this.disableDoubleTapReaction;
            c.turnOffReactionEffects = this.turnOffReactionEffects;
            c.hideGreetingStickers = this.hideGreetingStickers;
            c.hideTranslateBar = this.hideTranslateBar;
            c.hideChannelBarButtons = this.hideChannelBarButtons;
            c.hideSendAsButton = this.hideSendAsButton;
            c.hideTimeOnStickers = this.hideTimeOnStickers;
            c.stickerScalePercent = normalizeStickerScale(this.stickerScalePercent);
            c.keepDownloadedStickers = this.keepDownloadedStickers;
            c.defaultHideSenderForward = this.defaultHideSenderForward;
            c.composerTextDirectionMenu = this.composerTextDirectionMenu;
            c.guardPhotoCropAndCaptions = this.guardPhotoCropAndCaptions;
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
            if (disableDoubleTapReaction) n++;
            if (turnOffReactionEffects) n++;
            if (hideGreetingStickers) n++;
            if (hideTranslateBar) n++;
            if (hideChannelBarButtons) n++;
            if (hideSendAsButton) n++;
            if (hideTimeOnStickers) n++;
            if (normalizeStickerScale(stickerScalePercent) != 100) n++;
            if (keepDownloadedStickers) n++;
            if (defaultHideSenderForward) n++;
            if (composerTextDirectionMenu) n++;
            if (guardPhotoCropAndCaptions) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.ChatUxPackData, Keys.ChatUxPack),
                    State::new)
            .copy(State::copy)
            .customParser(ChatUxConfig::deserialize)
            .customSerializer(ChatUxConfig::serialize)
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

    public static int normalizeStickerScale(int pct) {
        int best = 100;
        int bestDist = Integer.MAX_VALUE;
        for (int p : STICKER_SCALE_PRESETS) {
            int d = Math.abs(p - pct);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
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
        o.addProperty("hideKeyboardOnScroll", s.hideKeyboardOnScroll);
        o.addProperty("disablePullToNextTopic", s.disablePullToNextTopic);
        o.addProperty("hideChannelShareButton", s.hideChannelShareButton);
        o.addProperty("hideReactionsUnderMessages", s.hideReactionsUnderMessages);
        o.addProperty("showMyMessagesMenu", s.showMyMessagesMenu);
        o.addProperty("enableFakeTypingMenu", s.enableFakeTypingMenu);
        o.addProperty("disableDoubleTapReaction", s.disableDoubleTapReaction);
        o.addProperty("turnOffReactionEffects", s.turnOffReactionEffects);
        o.addProperty("hideGreetingStickers", s.hideGreetingStickers);
        o.addProperty("hideTranslateBar", s.hideTranslateBar);
        o.addProperty("hideChannelBarButtons", s.hideChannelBarButtons);
        o.addProperty("hideSendAsButton", s.hideSendAsButton);
        o.addProperty("hideTimeOnStickers", s.hideTimeOnStickers);
        o.addProperty("stickerScalePercent", normalizeStickerScale(s.stickerScalePercent));
        o.addProperty("keepDownloadedStickers", s.keepDownloadedStickers);
        o.addProperty("defaultHideSenderForward", s.defaultHideSenderForward);
        o.addProperty("composerTextDirectionMenu", s.composerTextDirectionMenu);
        o.addProperty("guardPhotoCropAndCaptions", s.guardPhotoCropAndCaptions);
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
        s.disableDoubleTapReaction = JsonConfigStore.optBool(o, "disableDoubleTapReaction", false);
        s.turnOffReactionEffects = JsonConfigStore.optBool(o, "turnOffReactionEffects", false);
        s.hideGreetingStickers = JsonConfigStore.optBool(o, "hideGreetingStickers", false);
        s.hideTranslateBar = JsonConfigStore.optBool(o, "hideTranslateBar", false);
        s.hideChannelBarButtons = JsonConfigStore.optBool(o, "hideChannelBarButtons", false);
        s.hideSendAsButton = JsonConfigStore.optBool(o, "hideSendAsButton", false);
        s.hideTimeOnStickers = JsonConfigStore.optBool(o, "hideTimeOnStickers", false);
        s.stickerScalePercent = normalizeStickerScale(JsonConfigStore.optInt(o, "stickerScalePercent", 100));
        s.keepDownloadedStickers = JsonConfigStore.optBool(o, "keepDownloadedStickers", false);
        s.defaultHideSenderForward = JsonConfigStore.optBool(o, "defaultHideSenderForward", false);
        s.composerTextDirectionMenu = JsonConfigStore.optBool(o, "composerTextDirectionMenu", false);
        s.guardPhotoCropAndCaptions = JsonConfigStore.optBool(o, "guardPhotoCropAndCaptions", false);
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
