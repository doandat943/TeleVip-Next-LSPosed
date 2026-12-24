package com.magiii.televipnext.features.ghost;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.magiii.televipnext.core.utils.MainThread;

/**
 * Single source of truth for all Ghost Mode settings, Master Pause state,
 * and per-chat override rules (preset modes and granular per-capability masks).
 */
public final class GhostConfig {

    public static final int OVERRIDE_DEFAULT = 0;
    public static final int OVERRIDE_FORCE_GHOST = 1;
    public static final int OVERRIDE_ALWAYS_VISIBLE = 2;
    public static final int OVERRIDE_CUSTOM = 3;

    // Granular per-capability mask bits for OVERRIDE_CUSTOM
    public static final int CAP_READ = 1;
    public static final int CAP_TYPING_TEXT = 1 << 1;
    public static final int CAP_TYPING_MEDIA = 1 << 2;
    public static final int CAP_STORY = 1 << 3;
    public static final int CAP_TYPING_RECORDING = 1 << 4;
    public static final int CAP_ALL = CAP_READ | CAP_TYPING_TEXT | CAP_TYPING_MEDIA | CAP_TYPING_RECORDING | CAP_STORY;

    // 3-state per-capability values
    public static final int STATE_DEFAULT = 0;
    public static final int STATE_HIDE = 1;
    public static final int STATE_SHOW = 2;

    public static final String PREF_PER_CHAT_OVERRIDES = "ghostPerChatOverrides";
    public static final String PREF_MASTER_PAUSED = "ghostMasterPaused";
    public static final String PREF_MASTER_PAUSE_UNTIL_MS = "ghostMasterPauseUntilMs";
    public static final long PAUSE_15_MIN_MS = 15L * 60L * 1000L;
    public static final long PAUSE_30_MIN_MS = 30L * 60L * 1000L;
    public static final long PAUSE_1_HOUR_MS = 60L * 60L * 1000L;
    static final int MAX_OVERRIDES = 500;

    private static final Object LOCK = new Object();
    private static final LinkedHashMap<Long, OverrideEntry> OVERRIDES = new LinkedHashMap<>();
    private static volatile boolean overridesLoaded = false;
    private static volatile boolean cachedHasAnyForceGhost = false;
    private static volatile int cachedOverrideCount = 0;
    private static volatile Boolean testMasterPaused = null;
    private static volatile Long testPauseUntilMs = null;
    private static volatile Long testNowMs = null;
    private static volatile long scheduledResumeUntilMs = 0L;
    private static final Runnable AUTO_RESUME_RUNNABLE = GhostConfig::checkAndAutoResumeMasterPause;

    public static final class OverrideEntry {
        public final long dialogId;
        public final int mode;
        public final int hideMask;
        public final int showMask;
        public final String title;

        public OverrideEntry(long dialogId, int mode, String title) {
            this(dialogId, mode, 0, 0, title);
        }

        public OverrideEntry(long dialogId, int mode, int hideMask, int showMask, String title) {
            this.dialogId = dialogId;
            this.mode = mode;
            int cleanHide = hideMask & CAP_ALL;
            int cleanShow = (showMask & CAP_ALL) & ~cleanHide;
            this.hideMask = mode == OVERRIDE_CUSTOM ? cleanHide : 0;
            this.showMask = mode == OVERRIDE_CUSTOM ? cleanShow : 0;
            this.title = title != null && !title.trim().isEmpty() ? title.trim() : ("Chat " + dialogId);
        }

        public boolean forcesAnyHide() {
            return mode == OVERRIDE_FORCE_GHOST || (mode == OVERRIDE_CUSTOM && hideMask != 0);
        }
    }

    /**
     * Immutable snapshot of global Ghost Mode toggles and master pause state.
     */
    public static final class Snapshot {
        public final boolean masterPaused;
        public final boolean hideSeenPrivate;
        public final boolean hideSeenGroups;
        public final boolean hideSeenChannels;
        public final boolean markReadAfterSend;
        public final boolean markReadOnReaction;
        public final boolean hideTypingText;
        public final boolean hideTypingRecording;
        public final boolean hideTypingMedia;
        public final boolean hideStoryView;
        public final boolean hideOnline;
        public final boolean hideOnlineStatus;
        public final boolean hideOnlineAfterAction;
        public final boolean hideOnlineReadBadges;
        public final boolean hideOnlineSavedMessages;

        public Snapshot(
                boolean masterPaused,
                boolean hideSeenPrivate,
                boolean hideSeenGroups,
                boolean hideSeenChannels,
                boolean markReadAfterSend,
                boolean markReadOnReaction,
                boolean hideTypingText,
                boolean hideTypingMedia,
                boolean hideStoryView,
                boolean hideOnline) {
            this(masterPaused, hideSeenPrivate, hideSeenGroups, hideSeenChannels,
                    markReadAfterSend, markReadOnReaction,
                    hideTypingText, hideTypingMedia, hideTypingMedia, hideStoryView,
                    hideOnline, hideOnline, hideOnline, hideOnline);
        }

        public Snapshot(
                boolean masterPaused,
                boolean hideSeenPrivate,
                boolean hideSeenGroups,
                boolean hideSeenChannels,
                boolean markReadAfterSend,
                boolean markReadOnReaction,
                boolean hideTypingText,
                boolean hideTypingRecording,
                boolean hideTypingMedia,
                boolean hideStoryView,
                boolean hideOnline) {
            this(masterPaused, hideSeenPrivate, hideSeenGroups, hideSeenChannels,
                    markReadAfterSend, markReadOnReaction,
                    hideTypingText, hideTypingRecording, hideTypingMedia, hideStoryView,
                    hideOnline, hideOnline, hideOnline, hideOnline);
        }

        public Snapshot(
                boolean masterPaused,
                boolean hideSeenPrivate,
                boolean hideSeenGroups,
                boolean hideSeenChannels,
                boolean markReadAfterSend,
                boolean markReadOnReaction,
                boolean hideTypingText,
                boolean hideTypingRecording,
                boolean hideTypingMedia,
                boolean hideStoryView,
                boolean hideOnlineStatus,
                boolean hideOnlineAfterAction,
                boolean hideOnlineReadBadges,
                boolean hideOnlineSavedMessages) {
            this.masterPaused = masterPaused;
            this.hideSeenPrivate = hideSeenPrivate;
            this.hideSeenGroups = hideSeenGroups;
            this.hideSeenChannels = hideSeenChannels;
            this.markReadAfterSend = markReadAfterSend;
            this.markReadOnReaction = markReadOnReaction;
            this.hideTypingText = hideTypingText;
            this.hideTypingRecording = hideTypingRecording;
            this.hideTypingMedia = hideTypingMedia;
            this.hideStoryView = hideStoryView;
            this.hideOnlineStatus = hideOnlineStatus;
            this.hideOnlineAfterAction = hideOnlineAfterAction;
            this.hideOnlineReadBadges = hideOnlineReadBadges;
            this.hideOnlineSavedMessages = hideOnlineSavedMessages;
            this.hideOnline = hideOnlineStatus
                    || hideOnlineAfterAction
                    || hideOnlineReadBadges
                    || hideOnlineSavedMessages;
        }

        public boolean isAnyHideSeenEnabled() {
            return hideSeenPrivate || hideSeenGroups || hideSeenChannels;
        }

        public boolean isAnyHideTypingEnabled() {
            return hideTypingText || hideTypingRecording || hideTypingMedia;
        }

        public boolean isAnyGlobalActive() {
            return isAnyHideSeenEnabled()
                    || isAnyHideTypingEnabled()
                    || hideStoryView
                    || hideOnline;
        }
    }

    private GhostConfig() {}

    /**
     * Initializes first-run defaults for Ghost UI affordances and idempotently preserves
     * recording-hiding protection when upgrading from versions that combined media &amp; recording.
     */
    public static void ensureDefaultsIfNeeded() {
        if (!ConfigPreferences.isInitialized()) return;
        if (!ConfigPreferences.contains(Keys.GhostQuickToggle)) {
            ConfigPreferences.putBoolean(Keys.GhostQuickToggle, true);
        }
        if (!ConfigPreferences.contains(Keys.GhostChatIndicator)) {
            ConfigPreferences.putBoolean(Keys.GhostChatIndicator, true);
        }
        if (!ConfigPreferences.contains(Keys.HideTypingRecording)
                && ConfigPreferences.contains(Keys.HideTypingMedia)) {
            ConfigPreferences.putBoolean(
                    Keys.HideTypingRecording,
                    ConfigPreferences.getBoolean(Keys.HideTypingMedia));
        }
        if (!ConfigPreferences.contains(Keys.HideOnlineStatus)
                && !ConfigPreferences.contains(Keys.HideOnlineAfterAction)
                && !ConfigPreferences.contains(Keys.HideOnlineReadBadges)
                && !ConfigPreferences.contains(Keys.HideOnlineSavedMessages)
                && ConfigPreferences.contains(Keys.HideOnline)) {
            boolean legacy = ConfigPreferences.getBoolean(Keys.HideOnline);
            ConfigPreferences.putBoolean(Keys.HideOnlineStatus, legacy);
            ConfigPreferences.putBoolean(Keys.HideOnlineAfterAction, legacy);
            ConfigPreferences.putBoolean(Keys.HideOnlineReadBadges, legacy);
            ConfigPreferences.putBoolean(Keys.HideOnlineSavedMessages, legacy);
        }
    }

    public static Snapshot loadSnapshot() {
        return new Snapshot(
                isMasterPaused(),
                isItemEnabled(ConfigManager.hideSeenPrivateChat),
                isItemEnabled(ConfigManager.hideSeenGroups),
                isItemEnabled(ConfigManager.hideSeenChannel),
                isItemEnabled(ConfigManager.markReadAfterSend),
                isItemEnabled(ConfigManager.markReadOnReaction),
                isItemEnabled(ConfigManager.hideTypingText),
                isItemEnabled(ConfigManager.hideTypingRecording),
                isItemEnabled(ConfigManager.hideTypingMedia),
                isItemEnabled(ConfigManager.hideStoryView),
                isItemEnabled(ConfigManager.hideOnlineStatus),
                isItemEnabled(ConfigManager.hideOnlineAfterAction),
                isItemEnabled(ConfigManager.hideOnlineReadBadges),
                isItemEnabled(ConfigManager.hideOnlineSavedMessages)
        );
    }

    private static boolean isItemEnabled(ConfigItem item) {
        return item != null && item.isEnable();
    }

    public static boolean isHideOnlineStatusEnabled() {
        return !isMasterPaused() && isItemEnabled(ConfigManager.hideOnlineStatus);
    }

    public static boolean isHideOnlineAfterActionEnabled() {
        return !isMasterPaused() && isItemEnabled(ConfigManager.hideOnlineAfterAction);
    }

    public static boolean isHideOnlineReadBadgesEnabled() {
        return !isMasterPaused() && isItemEnabled(ConfigManager.hideOnlineReadBadges);
    }

    public static boolean isHideOnlineSavedMessagesEnabled() {
        return !isMasterPaused() && isItemEnabled(ConfigManager.hideOnlineSavedMessages);
    }

    public static boolean isHideOnlineEnabled() {
        return !isMasterPaused() && (isItemEnabled(ConfigManager.hideOnlineStatus)
                || isItemEnabled(ConfigManager.hideOnlineAfterAction)
                || isItemEnabled(ConfigManager.hideOnlineReadBadges)
                || isItemEnabled(ConfigManager.hideOnlineSavedMessages));
    }

    private static long nowMs() {
        Long t = testNowMs;
        return t != null ? t : System.currentTimeMillis();
    }

    public static long getMasterPauseUntilMs() {
        Long t = testPauseUntilMs;
        if (t != null) return Math.max(0L, t);
        if (!ConfigPreferences.isInitialized()) return 0L;
        return Math.max(0L, ConfigPreferences.getLong(PREF_MASTER_PAUSE_UNTIL_MS));
    }

    public static boolean isMasterPaused() {
        Boolean testVal = testMasterPaused;
        boolean rawPaused = testVal != null
                ? testVal
                : (ConfigPreferences.isInitialized() && ConfigPreferences.getBoolean(PREF_MASTER_PAUSED));
        if (!rawPaused) return false;

        long untilMs = getMasterPauseUntilMs();
        if (untilMs > 0L) {
            long now = nowMs();
            if (now >= untilMs) {
                if (testVal != null) {
                    testMasterPaused = Boolean.FALSE;
                    testPauseUntilMs = 0L;
                } else {
                    clearMasterPauseInternal();
                }
                return false;
            }
            if (testVal == null && scheduledResumeUntilMs != untilMs) {
                scheduleMasterAutoResume(untilMs, untilMs - now);
            }
        }
        return true;
    }

    /**
     * Checks whether a timed Master Pause has reached its deadline and auto-resumes Ghost Mode.
     * Safe to invoke from timers and {@code onResume} hooks.
     *
     * @return {@code true} if Ghost Mode was just auto-resumed.
     */
    public static boolean checkAndAutoResumeMasterPause() {
        Boolean testVal = testMasterPaused;
        boolean rawPaused = testVal != null
                ? testVal
                : (ConfigPreferences.isInitialized() && ConfigPreferences.getBoolean(PREF_MASTER_PAUSED));
        if (!rawPaused) return false;
        long untilMs = getMasterPauseUntilMs();
        if (untilMs > 0L && nowMs() >= untilMs) {
            if (testVal != null) {
                testMasterPaused = Boolean.FALSE;
                testPauseUntilMs = 0L;
            } else {
                clearMasterPauseInternal();
            }
            return true;
        }
        return false;
    }

    public static long getMasterPauseRemainingMs() {
        if (!isMasterPaused()) return 0L;
        long untilMs = getMasterPauseUntilMs();
        if (untilMs <= 0L) return 0L;
        return Math.max(0L, untilMs - nowMs());
    }

    /**
     * Formats a positive remaining pause duration into a compact human label (e.g. {@code "< 1m"},
     * {@code "15m"}, {@code "1h"}, {@code "1h 15m"}).
     */
    public static String formatRemainingDuration(long remainingMs) {
        if (remainingMs <= 0L) return "";
        if (remainingMs < 60_000L) return "< 1m";
        long totalMin = (remainingMs + 59_999L) / 60_000L;
        if (totalMin < 60L) {
            return totalMin + "m";
        }
        long hours = totalMin / 60L;
        long mins = totalMin % 60L;
        return mins == 0L ? (hours + "h") : (hours + "h " + mins + "m");
    }

    /**
     * Pauses Ghost Mode for {@code durationMs} milliseconds, then automatically resumes it.
     * Passing {@code durationMs <= 0} pauses indefinitely until manually resumed.
     */
    public static void pauseMasterFor(long durationMs) {
        if (durationMs <= 0L) {
            setMasterPaused(true);
            return;
        }
        long untilMs = nowMs() + durationMs;
        if (testMasterPaused != null) {
            testMasterPaused = Boolean.TRUE;
            testPauseUntilMs = untilMs;
            return;
        }
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(PREF_MASTER_PAUSED, true);
            ConfigPreferences.putLong(PREF_MASTER_PAUSE_UNTIL_MS, untilMs);
        }
        scheduleMasterAutoResume(untilMs, durationMs);
        notifyUiStateChanged();
    }

    static boolean isAnyGlobalActiveFast() {
        return isItemEnabled(ConfigManager.hideSeenPrivateChat)
                || isItemEnabled(ConfigManager.hideSeenGroups)
                || isItemEnabled(ConfigManager.hideSeenChannel)
                || isItemEnabled(ConfigManager.hideTypingText)
                || isItemEnabled(ConfigManager.hideTypingRecording)
                || isItemEnabled(ConfigManager.hideTypingMedia)
                || isItemEnabled(ConfigManager.hideStoryView)
                || isItemEnabled(ConfigManager.hideOnlineStatus)
                || isItemEnabled(ConfigManager.hideOnlineAfterAction)
                || isItemEnabled(ConfigManager.hideOnlineReadBadges)
                || isItemEnabled(ConfigManager.hideOnlineSavedMessages);
    }

    static boolean hasAnyForceGhostFast() {
        ensureOverridesLoaded();
        return cachedHasAnyForceGhost;
    }

    static int getTotalOverrideCountFast() {
        ensureOverridesLoaded();
        return cachedOverrideCount;
    }

    private static void recomputeOverrideFlagsLocked() {
        cachedOverrideCount = OVERRIDES.size();
        boolean force = false;
        for (OverrideEntry e : OVERRIDES.values()) {
            if (e != null && e.forcesAnyHide()) {
                force = true;
                break;
            }
        }
        cachedHasAnyForceGhost = force;
    }

    public static void setMasterPaused(boolean paused) {
        testMasterPaused = null;
        testPauseUntilMs = null;
        cancelScheduledAutoResume();
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(PREF_MASTER_PAUSED, paused);
            ConfigPreferences.putLong(PREF_MASTER_PAUSE_UNTIL_MS, 0L);
        }
        if (!paused) {
            GhostMode.ensureInitializedIfNeeded();
            if (isItemEnabled(ConfigManager.hideOnlineStatus)
                    || isItemEnabled(ConfigManager.hideOnlineAfterAction)) {
                sendOfflineAllActiveAccounts();
            }
        }
        notifyUiStateChanged();
    }

    private static void clearMasterPauseInternal() {
        cancelScheduledAutoResume();
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(PREF_MASTER_PAUSED, false);
            ConfigPreferences.putLong(PREF_MASTER_PAUSE_UNTIL_MS, 0L);
        }
        if (isItemEnabled(ConfigManager.hideOnlineStatus)
                || isItemEnabled(ConfigManager.hideOnlineAfterAction)) {
            sendOfflineAllActiveAccounts();
        }
        notifyUiStateChanged();
    }

    private static void sendOfflineAllActiveAccounts() {
        boolean sentAny = false;
        try {
            int max = UserConfig.getMaxAccountCount();
            for (int i = 0; i < max; i++) {
                UserConfig uc = UserConfig.getInstance(i);
                if (uc != null && uc.get_UserConfig() != null && uc.getClientUserId() > 0L) {
                    GhostActions.sendOfflineNow(i);
                    sentAny = true;
                }
            }
        } catch (Throwable ignored) {}
        if (!sentAny) {
            try {
                GhostActions.sendOfflineNow(UserConfig.getSelectedAccount());
            } catch (Throwable ignored) {}
        }
    }

    private static void scheduleMasterAutoResume(long untilMs, long delayMs) {
        try {
            MainThread.removeCallbacks(AUTO_RESUME_RUNNABLE);
            long clamped = Math.max(500L, Math.min(delayMs + 250L, 24L * 60L * 60L * 1000L));
            scheduledResumeUntilMs = untilMs;
            MainThread.postDelayed(AUTO_RESUME_RUNNABLE, clamped);
        } catch (Throwable ignored) {}
    }

    private static void cancelScheduledAutoResume() {
        scheduledResumeUntilMs = 0L;
        try {
            MainThread.removeCallbacks(AUTO_RESUME_RUNNABLE);
        } catch (Throwable ignored) {}
    }

    /**
     * Toggles Ghost Mode on/off in one tap while preserving all sub-settings and per-chat rules.
     * If no Ghost toggle is configured yet when enabling, activates a sensible default Ghost bundle.
     *
     * @return {@code true} if Ghost Mode is now active, {@code false} if paused.
     */
    public static boolean toggleMasterQuick() {
        Snapshot snap = loadSnapshot();
        boolean configured = snap.isAnyGlobalActive() || hasAnyForceGhost();
        if (!configured) {
            enableDefaultGhostBundle();
            setMasterPaused(false);
            GhostMode.init();
            return true;
        }
        boolean nextPaused = !snap.masterPaused;
        setMasterPaused(nextPaused);
        return !nextPaused;
    }

    private static void enableDefaultGhostBundle() {
        setSwitchItem(ConfigManager.hideSeenPrivateChat, Keys.HideSeenPrivateChat, true);
        setSwitchItem(ConfigManager.hideSeenGroups, Keys.HideSeenGroups, true);
        setSwitchItem(ConfigManager.hideSeenChannel, Keys.HideSeenChannel, true);
        if (ConfigManager.hideSeen != null) ConfigManager.hideSeen.syncEnableFromChildren();
        setSwitchItem(ConfigManager.hideTypingText, Keys.HideTypingText, true);
        setSwitchItem(ConfigManager.hideTypingRecording, Keys.HideTypingRecording, true);
        setSwitchItem(ConfigManager.hideTypingMedia, Keys.HideTypingMedia, true);
        if (ConfigManager.hideTyping != null) ConfigManager.hideTyping.syncEnableFromChildren();
        setSwitchItem(ConfigManager.hideStoryView, Keys.HideStoryView, true);
        setSwitchItem(ConfigManager.hideOnlineStatus, Keys.HideOnlineStatus, true);
        setSwitchItem(ConfigManager.hideOnlineAfterAction, Keys.HideOnlineAfterAction, true);
        setSwitchItem(ConfigManager.hideOnlineReadBadges, Keys.HideOnlineReadBadges, true);
        setSwitchItem(ConfigManager.hideOnlineSavedMessages, Keys.HideOnlineSavedMessages, true);
        if (ConfigManager.hideOnline != null) ConfigManager.hideOnline.syncEnableFromChildren();
    }

    private static void setSwitchItem(ConfigItem item, String key, boolean val) {
        if (item != null) {
            item.setEnable(val);
        }
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(key, val);
        }
    }

    public static boolean isQuickToggleEnabled() {
        if (ConfigManager.ghostQuickToggle != null) {
            return ConfigManager.ghostQuickToggle.isEnable();
        }
        if (!ConfigPreferences.isInitialized()) return true;
        return !ConfigPreferences.contains(Keys.GhostQuickToggle)
                || ConfigPreferences.getBoolean(Keys.GhostQuickToggle);
    }

    public static boolean isChatIndicatorEnabled() {
        if (ConfigManager.ghostChatIndicator != null) {
            return ConfigManager.ghostChatIndicator.isEnable();
        }
        if (!ConfigPreferences.isInitialized()) return true;
        return !ConfigPreferences.contains(Keys.GhostChatIndicator)
                || ConfigPreferences.getBoolean(Keys.GhostChatIndicator);
    }

    public static void notifyUiStateChanged() {
        try {
            GhostQuickToggle.refreshAll();
        } catch (Throwable ignored) {}
        try {
            GhostChatMenu.refreshAllBadges();
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // Per-chat overrides (presets + granular per-capability custom rules)
    // -------------------------------------------------------------------------

    public static OverrideEntry getOverrideEntry(long dialogId) {
        if (dialogId == 0L) return null;
        ensureOverridesLoaded();
        synchronized (LOCK) {
            return OVERRIDES.get(dialogId);
        }
    }

    public static int getChatOverride(long dialogId) {
        OverrideEntry entry = getOverrideEntry(dialogId);
        return entry != null ? entry.mode : OVERRIDE_DEFAULT;
    }

    public static void setChatOverride(long dialogId, int mode, String title) {
        if (dialogId == 0L) return;
        ensureOverridesLoaded();
        boolean clearWatermark = false;
        synchronized (LOCK) {
            if (mode != OVERRIDE_FORCE_GHOST && mode != OVERRIDE_ALWAYS_VISIBLE) {
                if (OVERRIDES.remove(dialogId) != null) {
                    saveOverridesLocked();
                }
            } else {
                String resolvedTitle = resolveTitleLocked(dialogId, title);
                OVERRIDES.put(dialogId, new OverrideEntry(dialogId, mode, 0, 0, resolvedTitle));
                trimLocked();
                saveOverridesLocked();
                if (mode == OVERRIDE_ALWAYS_VISIBLE) {
                    clearWatermark = true;
                }
            }
        }
        if (clearWatermark) {
            LocalReadWatermark.removeWatermarkAllAccounts(dialogId);
        }
        if (mode == OVERRIDE_FORCE_GHOST) {
            GhostMode.init();
        }
        notifyUiStateChanged();
    }

    /**
     * Saves granular per-capability Ghost overrides for {@code dialogId}, automatically simplifying
     * empty or all-hide/all-show masks into {@link #OVERRIDE_DEFAULT}, {@link #OVERRIDE_FORCE_GHOST},
     * or {@link #OVERRIDE_ALWAYS_VISIBLE}.
     */
    public static void setCustomChatOverride(long dialogId, int hideMask, int showMask, String title) {
        if (dialogId == 0L) return;
        int cleanHide = hideMask & CAP_ALL;
        int cleanShow = (showMask & CAP_ALL) & ~cleanHide;
        if (cleanHide == 0 && cleanShow == 0) {
            removeChatOverride(dialogId);
            return;
        }
        if (cleanHide == CAP_ALL && cleanShow == 0) {
            setChatOverride(dialogId, OVERRIDE_FORCE_GHOST, title);
            return;
        }
        if (cleanShow == CAP_ALL && cleanHide == 0) {
            setChatOverride(dialogId, OVERRIDE_ALWAYS_VISIBLE, title);
            return;
        }
        ensureOverridesLoaded();
        synchronized (LOCK) {
            String resolvedTitle = resolveTitleLocked(dialogId, title);
            OVERRIDES.put(dialogId, new OverrideEntry(dialogId, OVERRIDE_CUSTOM, cleanHide, cleanShow, resolvedTitle));
            trimLocked();
            saveOverridesLocked();
        }
        if ((cleanShow & CAP_READ) != 0) {
            LocalReadWatermark.removeWatermarkAllAccounts(dialogId);
        }
        if (cleanHide != 0) {
            GhostMode.init();
        }
        notifyUiStateChanged();
    }

    private static String resolveTitleLocked(long dialogId, String title) {
        if (title != null && !title.trim().isEmpty()) {
            return title.trim();
        }
        OverrideEntry existing = OVERRIDES.get(dialogId);
        return existing != null ? existing.title : ("Chat " + dialogId);
    }

    public static void removeChatOverride(long dialogId) {
        setChatOverride(dialogId, OVERRIDE_DEFAULT, null);
    }

    public static Map<Long, String> getDialogsWithMode(int mode) {
        ensureOverridesLoaded();
        LinkedHashMap<Long, String> out = new LinkedHashMap<>();
        synchronized (LOCK) {
            for (OverrideEntry e : OVERRIDES.values()) {
                if (e.mode == mode) {
                    out.put(e.dialogId, e.title);
                }
            }
        }
        return out;
    }

    public static Map<Long, OverrideEntry> getCustomDialogs() {
        ensureOverridesLoaded();
        LinkedHashMap<Long, OverrideEntry> out = new LinkedHashMap<>();
        synchronized (LOCK) {
            for (OverrideEntry e : OVERRIDES.values()) {
                if (e.mode == OVERRIDE_CUSTOM) {
                    out.put(e.dialogId, e);
                }
            }
        }
        return out;
    }

    public static Map<Long, String> getForceGhostDialogs() {
        return getDialogsWithMode(OVERRIDE_FORCE_GHOST);
    }

    public static Map<Long, String> getAlwaysVisibleDialogs() {
        return getDialogsWithMode(OVERRIDE_ALWAYS_VISIBLE);
    }

    public static boolean hasAnyForceGhost() {
        ensureOverridesLoaded();
        return cachedHasAnyForceGhost;
    }

    public static int getTotalOverrideCount() {
        ensureOverridesLoaded();
        return cachedOverrideCount;
    }

    public static int getVisibleOverrideCount(Set<Long> concealedDialogs) {
        ensureOverridesLoaded();
        synchronized (LOCK) {
            if (concealedDialogs == null || concealedDialogs.isEmpty()) {
                return OVERRIDES.size();
            }
            int visible = 0;
            for (Long dialogId : OVERRIDES.keySet()) {
                if (!concealedDialogs.contains(dialogId)) {
                    visible++;
                }
            }
            return visible;
        }
    }

    public static String formatOptionsAndExceptionsSummary(int activeControls, int totalControls, int exceptionsCount) {
        int safeActive = Math.max(0, activeControls);
        int safeTotal = Math.max(0, totalControls);
        String base = safeActive + "/" + safeTotal;
        if (exceptionsCount > 0) {
            return base + " \u00B7 +" + exceptionsCount;
        }
        return base;
    }

    /**
     * Exports all per-chat Ghost overrides except concealed Hidden Chats dialogs in the canonical
     * tab-delimited serialization format.
     */
    public static String exportVisibleOverridesSerialized(Set<Long> concealedDialogs) {
        ensureOverridesLoaded();
        LinkedHashMap<Long, OverrideEntry> visible = new LinkedHashMap<>();
        synchronized (LOCK) {
            for (Map.Entry<Long, OverrideEntry> e : OVERRIDES.entrySet()) {
                Long did = e.getKey();
                if (did == null || did == 0L) continue;
                if (concealedDialogs != null && concealedDialogs.contains(did)) continue;
                visible.put(did, e.getValue());
            }
        }
        return serializeOverrides(visible);
    }

    /**
     * Merges serialized per-chat Ghost overrides into the current account-shared override table
     * without clobbering existing unaffected rules. Returns the number of entries applied.
     */
    public static int mergeImportedOverridesSerialized(String serialized) {
        LinkedHashMap<Long, OverrideEntry> incoming = parseOverrides(serialized);
        if (incoming.isEmpty()) return 0;
        ensureOverridesLoaded();
        List<Long> clearWatermarkIds = new ArrayList<>();
        synchronized (LOCK) {
            for (Map.Entry<Long, OverrideEntry> e : incoming.entrySet()) {
                long did = e.getKey();
                OverrideEntry entry = e.getValue();
                if (did == 0L || entry == null) continue;
                OVERRIDES.put(did, entry);
                if (entry.mode == OVERRIDE_ALWAYS_VISIBLE
                        || (entry.mode == OVERRIDE_CUSTOM && (entry.showMask & CAP_READ) != 0)) {
                    clearWatermarkIds.add(did);
                }
            }
            trimLocked();
            saveOverridesLocked();
        }
        for (Long did : clearWatermarkIds) {
            LocalReadWatermark.removeWatermarkAllAccounts(did);
        }
        notifyUiStateChanged();
        return incoming.size();
    }

    private static void ensureOverridesLoaded() {
        if (overridesLoaded) return;
        synchronized (LOCK) {
            if (overridesLoaded) return;
            if (!ConfigPreferences.isInitialized()) return;
            overridesLoaded = true;
            String raw = ConfigPreferences.getString(PREF_PER_CHAT_OVERRIDES);
            OVERRIDES.clear();
            OVERRIDES.putAll(parseOverrides(raw));
            recomputeOverrideFlagsLocked();
        }
    }

    private static void trimLocked() {
        while (OVERRIDES.size() > MAX_OVERRIDES) {
            Iterator<Long> it = OVERRIDES.keySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    private static void saveOverridesLocked() {
        recomputeOverrideFlagsLocked();
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putString(PREF_PER_CHAT_OVERRIDES, serializeOverrides(OVERRIDES));
    }

    public static String serializeOverrides(Map<Long, OverrideEntry> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(map.size() * 28);
        for (OverrideEntry e : map.values()) {
            if (e == null || e.dialogId == 0L) continue;
            if (e.mode != OVERRIDE_FORCE_GHOST && e.mode != OVERRIDE_ALWAYS_VISIBLE && e.mode != OVERRIDE_CUSTOM) {
                continue;
            }
            if (e.mode == OVERRIDE_CUSTOM && e.hideMask == 0 && e.showMask == 0) continue;
            if (sb.length() > 0) sb.append('\n');
            String cleanTitle = e.title.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
            sb.append(e.dialogId).append('\t')
                    .append(e.mode).append('\t')
                    .append(e.hideMask).append('\t')
                    .append(e.showMask).append('\t')
                    .append(cleanTitle);
        }
        return sb.toString();
    }

    static LinkedHashMap<Long, OverrideEntry> parseOverrides(String raw) {
        LinkedHashMap<Long, OverrideEntry> out = new LinkedHashMap<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        String[] lines = raw.split("\n");
        for (String line : lines) {
            if (line == null || line.isEmpty()) continue;
            String[] parts = line.split("\t", 5);
            if (parts.length < 2) continue;
            try {
                long id = Long.parseLong(parts[0].trim());
                int mode = Integer.parseInt(parts[1].trim());
                if (id == 0L || parts.length < 5) continue;
                int hideMask = Integer.parseInt(parts[2].trim());
                int showMask = Integer.parseInt(parts[3].trim());
                String title = parts[4].trim();
                if (mode == OVERRIDE_FORCE_GHOST || mode == OVERRIDE_ALWAYS_VISIBLE
                        || (mode == OVERRIDE_CUSTOM && ((hideMask | showMask) & CAP_ALL) != 0)) {
                    out.put(id, new OverrideEntry(id, mode, hideMask, showMask, title));
                }
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    public static void invalidateCache() {
        synchronized (LOCK) {
            OVERRIDES.clear();
            overridesLoaded = false;
            cachedHasAnyForceGhost = false;
            cachedOverrideCount = 0;
            scheduledResumeUntilMs = 0L;
        }
    }

    static void resetForTest() {
        synchronized (LOCK) {
            OVERRIDES.clear();
            overridesLoaded = true;
            cachedHasAnyForceGhost = false;
            cachedOverrideCount = 0;
            testMasterPaused = Boolean.FALSE;
            testPauseUntilMs = 0L;
            testNowMs = null;
            scheduledResumeUntilMs = 0L;
        }
    }

    static void setNowMsForTest(Long nowMs) {
        testNowMs = nowMs;
    }

    static void putOverrideForTest(long dialogId, int mode, String title) {
        synchronized (LOCK) {
            overridesLoaded = true;
            if (mode == OVERRIDE_FORCE_GHOST || mode == OVERRIDE_ALWAYS_VISIBLE) {
                OVERRIDES.put(dialogId, new OverrideEntry(dialogId, mode, 0, 0, title));
            } else {
                OVERRIDES.remove(dialogId);
            }
            recomputeOverrideFlagsLocked();
        }
    }
}
