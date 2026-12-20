package com.magiii.televipnext.features.ui.chatappearance;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Configuration store for Chat Screen &amp; Declutter:
 * greeting stickers, channel share/bar clutter, Send-As button,
 * reactions visibility &amp; effects, and sticker time/size/cache protection.
 */
public final class ChatScreenConfig {

    public static final int[] STICKER_SCALE_PRESETS = {60, 75, 100, 115, 130};

    public static final class State {
        public boolean enabled = false;
        public boolean hidePinnedBar = false;
        public boolean hideGreetingStickers = false;
        public boolean hideChannelShareButton = false;
        public boolean hideChannelBarButtons = false;
        public boolean hideSendAsButton = false;
        public boolean disableDoubleTapReaction = false;
        public boolean turnOffReactionEffects = false;
        public boolean hideReactionsUnderMessages = false;
        public boolean hideTimeOnStickers = false;
        public boolean keepDownloadedStickers = false;
        public int stickerScalePercent = 100;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.hidePinnedBar = this.hidePinnedBar;
            c.hideGreetingStickers = this.hideGreetingStickers;
            c.hideChannelShareButton = this.hideChannelShareButton;
            c.hideChannelBarButtons = this.hideChannelBarButtons;
            c.hideSendAsButton = this.hideSendAsButton;
            c.disableDoubleTapReaction = this.disableDoubleTapReaction;
            c.turnOffReactionEffects = this.turnOffReactionEffects;
            c.hideReactionsUnderMessages = this.hideReactionsUnderMessages;
            c.hideTimeOnStickers = this.hideTimeOnStickers;
            c.keepDownloadedStickers = this.keepDownloadedStickers;
            c.stickerScalePercent = normalizeStickerScale(this.stickerScalePercent);
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (hidePinnedBar) n++;
            if (hideGreetingStickers) n++;
            if (hideChannelShareButton) n++;
            if (hideChannelBarButtons) n++;
            if (hideSendAsButton) n++;
            if (disableDoubleTapReaction) n++;
            if (turnOffReactionEffects) n++;
            if (hideReactionsUnderMessages) n++;
            if (hideTimeOnStickers) n++;
            if (keepDownloadedStickers) n++;
            if (normalizeStickerScale(stickerScalePercent) != 100) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.ChatScreenData, Keys.ChatScreen),
                    State::new)
            .copy(State::copy)
            .customParser(ChatScreenConfig::deserialize)
            .customSerializer(ChatScreenConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private ChatScreenConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        if (ConfigManager.chatScreen != null) {
            ConfigManager.chatScreen.setEnable(norm.enabled);
        }
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void addListener(Runnable listener) {
        STORE.addListener(listener);
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static final int MIN_STICKER_SCALE = 50;
    public static final int MAX_STICKER_SCALE = 150;

    public static int normalizeStickerScale(int pct) {
        if (pct <= 0) return 100;
        return Math.max(MIN_STICKER_SCALE, Math.min(MAX_STICKER_SCALE, pct));
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("hidePinnedBar", s.hidePinnedBar);
        o.addProperty("hideGreetingStickers", s.hideGreetingStickers);
        o.addProperty("hideChannelShareButton", s.hideChannelShareButton);
        o.addProperty("hideChannelBarButtons", s.hideChannelBarButtons);
        o.addProperty("hideSendAsButton", s.hideSendAsButton);
        o.addProperty("disableDoubleTapReaction", s.disableDoubleTapReaction);
        o.addProperty("turnOffReactionEffects", s.turnOffReactionEffects);
        o.addProperty("hideReactionsUnderMessages", s.hideReactionsUnderMessages);
        o.addProperty("hideTimeOnStickers", s.hideTimeOnStickers);
        o.addProperty("keepDownloadedStickers", s.keepDownloadedStickers);
        o.addProperty("stickerScalePercent", normalizeStickerScale(s.stickerScalePercent));
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.hidePinnedBar = JsonConfigStore.optBool(o, "hidePinnedBar", false);
        s.hideGreetingStickers = JsonConfigStore.optBool(o, "hideGreetingStickers", false);
        s.hideChannelShareButton = JsonConfigStore.optBool(o, "hideChannelShareButton", false);
        s.hideChannelBarButtons = JsonConfigStore.optBool(o, "hideChannelBarButtons", false);
        s.hideSendAsButton = JsonConfigStore.optBool(o, "hideSendAsButton", false);
        s.disableDoubleTapReaction = JsonConfigStore.optBool(o, "disableDoubleTapReaction", false);
        s.turnOffReactionEffects = JsonConfigStore.optBool(o, "turnOffReactionEffects", false);
        s.hideReactionsUnderMessages = JsonConfigStore.optBool(o, "hideReactionsUnderMessages", false);
        s.hideTimeOnStickers = JsonConfigStore.optBool(o, "hideTimeOnStickers", false);
        s.keepDownloadedStickers = JsonConfigStore.optBool(o, "keepDownloadedStickers", false);
        s.stickerScalePercent = normalizeStickerScale(JsonConfigStore.optInt(o, "stickerScalePercent", 100));
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }
}
