package com.magiii.televipnext.features.ui.chatappearance;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.Locale;

/**
 * Configuration store for Chat Screen &amp; Declutter:
 * greeting stickers, channel share/bar clutter, Send-As button,
 * chat gestures (double-tap, swipe, floating side button),
 * reactions visibility &amp; effects, and sticker time/size/cache protection.
 */
public final class ChatScreenConfig {

    public static final int[] STICKER_SCALE_PRESETS = {60, 75, 100, 115, 130};

    /**
     * Typed gesture action domain shared by double-tap, swipe, and floating side-button slots.
     */
    public enum ChatGestureAction {
        DEFAULT("default", Keys.ChatGestureActionDefault),
        NONE("none", Keys.ChatGestureActionNone),
        REPLY("reply", Keys.ChatGestureActionReply),
        TRANSLATE("translate", Keys.ChatGestureActionTranslate),
        FORWARD("forward", Keys.ChatGestureActionForward),
        FORWARD_NO_QUOTE("forward_no_quote", Keys.ChatGestureActionForwardNoQuote),
        COPY("copy", Keys.ChatGestureActionCopy),
        SAVE("save", Keys.ChatGestureActionSave),
        BOOKMARK("bookmark", Keys.ChatGestureActionBookmark),
        DETAILS("details", Keys.ChatGestureActionDetails),
        EDIT("edit", Keys.ChatGestureActionEdit),
        DELETE("delete", Keys.ChatGestureActionDelete),
        AI_ACTIONS("ai_actions", Keys.ChatGestureActionAi),
        MULTI_ACTION_PICKER("multi_action_picker", Keys.ChatGestureActionPicker);

        public static final ChatGestureAction[] DOUBLE_TAP_OPTIONS = values();

        public static final ChatGestureAction[] SWIPE_OPTIONS = {
                DEFAULT, NONE, TRANSLATE, FORWARD, FORWARD_NO_QUOTE,
                COPY, SAVE, BOOKMARK, DETAILS, EDIT, DELETE, AI_ACTIONS, MULTI_ACTION_PICKER
        };

        public static final ChatGestureAction[] SIDE_BUTTON_OPTIONS = {
                DEFAULT, REPLY, TRANSLATE, FORWARD, FORWARD_NO_QUOTE,
                COPY, SAVE, BOOKMARK, DETAILS, EDIT, DELETE, AI_ACTIONS, MULTI_ACTION_PICKER
        };

        public final String id;
        public final String labelKey;

        ChatGestureAction(String id, String labelKey) {
            this.id = id;
            this.labelKey = labelKey;
        }

        public static ChatGestureAction fromId(String raw) {
            if (raw == null) return DEFAULT;
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            if (normalized.isEmpty()) return DEFAULT;
            for (ChatGestureAction a : values()) {
                if (a.id.equals(normalized)) return a;
            }
            return DEFAULT;
        }

        public static ChatGestureAction sanitizeForDoubleTap(ChatGestureAction action) {
            return action != null ? action : DEFAULT;
        }

        public static ChatGestureAction sanitizeForSwipe(ChatGestureAction action) {
            if (action == null || action == REPLY) return DEFAULT;
            return action;
        }

        public static ChatGestureAction sanitizeForSideButton(ChatGestureAction action) {
            if (action == null || action == NONE) return DEFAULT;
            return action;
        }
    }

    public static final class State {
        public boolean enabled = false;
        public boolean hidePinnedBar = false;
        public boolean hideGreetingStickers = false;
        public boolean hideChannelShareButton = false;
        public boolean hideChannelBarButtons = false;
        public boolean hideSendAsButton = false;
        public boolean disableDoubleTapReaction = false;
        public ChatGestureAction doubleTapAction = ChatGestureAction.DEFAULT;
        public ChatGestureAction sideButtonAction = ChatGestureAction.DEFAULT;
        public ChatGestureAction swipeAction = ChatGestureAction.DEFAULT;
        public boolean turnOffReactionEffects = false;
        public boolean hideReactionsUnderMessages = false;
        public boolean hideTimeOnStickers = false;
        public boolean keepDownloadedStickers = false;
        public int stickerScalePercent = 100;

        public ChatGestureAction effectiveDoubleTapAction() {
            ChatGestureAction a = ChatGestureAction.sanitizeForDoubleTap(doubleTapAction);
            if (a == ChatGestureAction.DEFAULT && disableDoubleTapReaction) {
                return ChatGestureAction.NONE;
            }
            return a;
        }

        public void setDoubleTapAction(ChatGestureAction action) {
            ChatGestureAction norm = ChatGestureAction.sanitizeForDoubleTap(action);
            this.doubleTapAction = norm;
            this.disableDoubleTapReaction = (norm == ChatGestureAction.NONE);
        }

        public ChatGestureAction effectiveSwipeAction() {
            return ChatGestureAction.sanitizeForSwipe(swipeAction);
        }

        public void setSwipeAction(ChatGestureAction action) {
            this.swipeAction = ChatGestureAction.sanitizeForSwipe(action);
        }

        public ChatGestureAction effectiveSideButtonAction() {
            return ChatGestureAction.sanitizeForSideButton(sideButtonAction);
        }

        public void setSideButtonAction(ChatGestureAction action) {
            this.sideButtonAction = ChatGestureAction.sanitizeForSideButton(action);
        }

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.hidePinnedBar = this.hidePinnedBar;
            c.hideGreetingStickers = this.hideGreetingStickers;
            c.hideChannelShareButton = this.hideChannelShareButton;
            c.hideChannelBarButtons = this.hideChannelBarButtons;
            c.hideSendAsButton = this.hideSendAsButton;
            ChatGestureAction dt = effectiveDoubleTapAction();
            c.doubleTapAction = dt;
            c.disableDoubleTapReaction = (dt == ChatGestureAction.NONE);
            c.sideButtonAction = effectiveSideButtonAction();
            c.swipeAction = effectiveSwipeAction();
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
            if (effectiveDoubleTapAction() != ChatGestureAction.DEFAULT) n++;
            if (effectiveSideButtonAction() != ChatGestureAction.DEFAULT) n++;
            if (effectiveSwipeAction() != ChatGestureAction.DEFAULT) n++;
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
        ChatGestureAction dt = s.effectiveDoubleTapAction();
        o.addProperty("disableDoubleTapReaction", dt == ChatGestureAction.NONE);
        o.addProperty("doubleTapAction", dt.id);
        o.addProperty("sideButtonAction", s.effectiveSideButtonAction().id);
        o.addProperty("swipeAction", s.effectiveSwipeAction().id);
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
        boolean legacyDisable = JsonConfigStore.optBool(o, "disableDoubleTapReaction", false);
        if (o.has("doubleTapAction") && !o.get("doubleTapAction").isJsonNull()) {
            s.setDoubleTapAction(ChatGestureAction.fromId(
                    JsonConfigStore.optString(o, "doubleTapAction", ChatGestureAction.DEFAULT.id)));
        } else {
            s.setDoubleTapAction(legacyDisable ? ChatGestureAction.NONE : ChatGestureAction.DEFAULT);
        }
        s.setSideButtonAction(ChatGestureAction.fromId(
                JsonConfigStore.optString(o, "sideButtonAction", ChatGestureAction.DEFAULT.id)));
        s.setSwipeAction(ChatGestureAction.fromId(
                JsonConfigStore.optString(o, "swipeAction", ChatGestureAction.DEFAULT.id)));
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
