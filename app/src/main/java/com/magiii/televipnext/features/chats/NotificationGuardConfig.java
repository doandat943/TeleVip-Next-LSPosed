package com.magiii.televipnext.features.chats;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

/**
 * Configuration store for Smart Notification Controls:
 * <ul>
 *     <li>Silence notifications from non-contacts (preserving contacts, bots, Saved Messages, and Telegram service codes)</li>
 *     <li>Ignore mentions &amp; replies in muted groups and channels</li>
 *     <li>Quick Do Not Disturb (DND) toggle in chat list menu (ephemeral session state, never backed up)</li>
 * </ul>
 */
public final class NotificationGuardConfig {

    public static final long TELEGRAM_SERVICE_UID = 777000L;

    public static final class State {
        public boolean enabled = false;
        public boolean silenceNonContacts = false;
        public boolean ignoreMentionsInMuted = false;
        public boolean showDndInChatListMenu = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.silenceNonContacts = this.silenceNonContacts;
            c.ignoreMentionsInMuted = this.ignoreMentionsInMuted;
            c.showDndInChatListMenu = this.showDndInChatListMenu;
            return c;
        }

        public int activeCount() {
            int n = 0;
            if (silenceNonContacts) n++;
            if (ignoreMentionsInMuted) n++;
            if (showDndInChatListMenu) n++;
            return n;
        }
    }

    /** Ephemeral Do Not Disturb session flag (intentionally not persisted in backups). */
    private static volatile boolean dndActive = false;

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.NotificationGuardData, Keys.NotificationGuard),
                    State::new)
            .copy(State::copy)
            .customParser(NotificationGuardConfig::deserialize)
            .customSerializer(NotificationGuardConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private NotificationGuardConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        if (ConfigManager.notificationGuard != null) {
            ConfigManager.notificationGuard.setEnable(norm.enabled);
        }
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static boolean isDndActive() {
        return dndActive;
    }

    public static boolean toggleDnd() {
        dndActive = !dndActive;
        return dndActive;
    }

    public static void setDndActive(boolean active) {
        dndActive = active;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("silenceNonContacts", s.silenceNonContacts);
        o.addProperty("ignoreMentionsInMuted", s.ignoreMentionsInMuted);
        o.addProperty("showDndInChatListMenu", s.showDndInChatListMenu);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.silenceNonContacts = JsonConfigStore.optBool(o, "silenceNonContacts", false);
        s.ignoreMentionsInMuted = JsonConfigStore.optBool(o, "ignoreMentionsInMuted", false);
        s.showDndInChatListMenu = JsonConfigStore.optBool(o, "showDndInChatListMenu", false);
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel, String dndLabel) {
        if (dndActive) return dndLabel;
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + "/3)";
    }

    /**
     * Pure-Java decision: returns {@code true} if a private DM notification should be forced silent
     * because the sender is outside the user's contacts (preserving contacts, bots, self, and 777000).
     */
    public static boolean shouldSilenceNonContact(
            State cfg, long dialogId, long selfId, boolean isContact, boolean isBot, boolean isSupport) {
        if (cfg == null || !cfg.enabled || !cfg.silenceNonContacts) return false;
        if (dialogId <= 0L) return false; // groups/channels handled by mute settings
        if (dialogId == selfId || dialogId == TELEGRAM_SERVICE_UID) return false;
        if (isContact || isBot || isSupport) return false;
        return true;
    }

    /**
     * Pure-Java decision: returns {@code true} if a mention/reply notification inside a muted
     * group or channel should be suppressed.
     */
    public static boolean shouldSuppressMutedMention(
            State cfg, long dialogId, boolean isDialogMuted, boolean isMentionOrReply) {
        if (cfg == null || !cfg.enabled || !cfg.ignoreMentionsInMuted) return false;
        return dialogId < 0L && isDialogMuted && isMentionOrReply;
    }

    /**
     * Pure-Java decision: Do Not Disturb suppresses notifications while always preserving
     * Telegram's official {@code 777000} login code service messages.
     */
    public static boolean shouldSuppressUnderDnd(boolean dndActive, long dialogId) {
        return dndActive && dialogId != TELEGRAM_SERVICE_UID;
    }
}
