package com.magiii.televipnext.features.ghostMode;

import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.Configs.ConfigItem;
import com.magiii.televipnext.Configs.ConfigManager;
import com.magiii.televipnext.Configs.ConfigPreferences;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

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
    public static final int CAP_ALL = CAP_READ | CAP_TYPING_TEXT | CAP_TYPING_MEDIA | CAP_STORY;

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
    private static volatile Boolean testMasterPaused = null;
    private static volatile Long testPauseUntilMs = null;
    private static volatile Long testNowMs = null;
    private static volatile Handler resumeHandler = null;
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

        public int getCapState(int capBit) {
            if (mode == OVERRIDE_FORCE_GHOST) return STATE_HIDE;
            if (mode == OVERRIDE_ALWAYS_VISIBLE) return STATE_SHOW;
            if (mode == OVERRIDE_CUSTOM) {
                if ((hideMask & capBit) != 0) return STATE_HIDE;
                if ((showMask & capBit) != 0) return STATE_SHOW;
            }
            return STATE_DEFAULT;
        }

        public boolean forcesAnyHide() {
            return mode == OVERRIDE_FORCE_GHOST || (mode == OVERRIDE_CUSTOM && hideMask != 0);
        }

        public boolean forcesReadVisible() {
            return mode == OVERRIDE_ALWAYS_VISIBLE || (mode == OVERRIDE_CUSTOM && (showMask & CAP_READ) != 0);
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
        public final boolean hideTypingMedia;
        public final boolean hideStoryView;
        public final boolean hideOnline;

        public Snapshot(
                boolean hideSeenPrivate,
                boolean hideSeenGroups,
                boolean hideSeenChannels,
                boolean markReadAfterSend,
                boolean hideTypingText,
                boolean hideTypingMedia,
                boolean hideStoryView,
                boolean hideOnline) {
            this(false, hideSeenPrivate, hideSeenGroups, hideSeenChannels,
                    markReadAfterSend, false, hideTypingText, hideTypingMedia, hideStoryView, hideOnline);
        }

        public Snapshot(
                boolean masterPaused,
                boolean hideSeenPrivate,
                boolean hideSeenGroups,
                boolean hideSeenChannels,
                boolean markReadAfterSend,
                boolean hideTypingText,
                boolean hideTypingMedia,
                boolean hideStoryView,
                boolean hideOnline) {
            this(masterPaused, hideSeenPrivate, hideSeenGroups, hideSeenChannels,
                    markReadAfterSend, false, hideTypingText, hideTypingMedia, hideStoryView, hideOnline);
        }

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
            this.masterPaused = masterPaused;
            this.hideSeenPrivate = hideSeenPrivate;
            this.hideSeenGroups = hideSeenGroups;
            this.hideSeenChannels = hideSeenChannels;
            this.markReadAfterSend = markReadAfterSend;
            this.markReadOnReaction = markReadOnReaction;
            this.hideTypingText = hideTypingText;
            this.hideTypingMedia = hideTypingMedia;
            this.hideStoryView = hideStoryView;
            this.hideOnline = hideOnline;
        }

        public boolean isAnyHideSeenEnabled() {
            return hideSeenPrivate || hideSeenGroups || hideSeenChannels;
        }

        public boolean isAnyHideTypingEnabled() {
            return hideTypingText || hideTypingMedia;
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
     * Migrates pre-unified Ghost Mode preference keys once so existing users retain
     * identical behavior after upgrading.
     */
    public static void migrateLegacyKeysIfNeeded() {
        if (!ConfigPreferences.isInitialized()) return;
        if (!ConfigPreferences.contains(Keys.HideSeenGroups)
                && ConfigPreferences.getBoolean(Keys.HideSeenChannel)) {
            ConfigPreferences.putBoolean(Keys.HideSeenGroups, true);
        }
        if (!ConfigPreferences.contains(Keys.HideTypingText)
                && !ConfigPreferences.contains(Keys.HideTypingMedia)
                && ConfigPreferences.getBoolean(Keys.HideTyping)) {
            ConfigPreferences.putBoolean(Keys.HideTypingText, true);
            ConfigPreferences.putBoolean(Keys.HideTypingMedia, true);
        }
        if (!ConfigPreferences.contains(Keys.GhostQuickToggle)) {
            ConfigPreferences.putBoolean(Keys.GhostQuickToggle, true);
        }
        if (!ConfigPreferences.contains(Keys.GhostChatIndicator)) {
            ConfigPreferences.putBoolean(Keys.GhostChatIndicator, true);
        }
        if (!ConfigPreferences.contains(Keys.MarkReadOnReaction)
                && ConfigPreferences.getBoolean(Keys.MarkReadAfterSend)) {
            ConfigPreferences.putBoolean(Keys.MarkReadOnReaction, true);
        }
    }

    public static Snapshot loadSnapshot() {
        boolean legacyTyping = isItemEnabled(ConfigManager.hideTyping);
        boolean typingText = ConfigManager.hideTypingText != null
                ? ConfigManager.hideTypingText.isEnable()
                : legacyTyping;
        boolean typingMedia = ConfigManager.hideTypingMedia != null
                ? ConfigManager.hideTypingMedia.isEnable()
                : legacyTyping;
        boolean groupsSeen = ConfigManager.hideSeenGroups != null
                ? ConfigManager.hideSeenGroups.isEnable()
                : isItemEnabled(ConfigManager.hideSeenChannel);
        return new Snapshot(
                isMasterPaused(),
                isItemEnabled(ConfigManager.hideSeenPrivateChat),
                groupsSeen,
                isItemEnabled(ConfigManager.hideSeenChannel),
                isItemEnabled(ConfigManager.markReadAfterSend),
                isItemEnabled(ConfigManager.markReadOnReaction),
                typingText,
                typingMedia,
                isItemEnabled(ConfigManager.hideStoryView),
                isItemEnabled(ConfigManager.hideOnline)
        );
    }

    private static boolean isItemEnabled(ConfigItem item) {
        return item != null && item.isEnable();
    }

    public static boolean isHideOnlineEnabled() {
        return !isMasterPaused() && isItemEnabled(ConfigManager.hideOnline);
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

    public static void setMasterPaused(boolean paused) {
        testMasterPaused = null;
        testPauseUntilMs = null;
        cancelScheduledAutoResume();
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(PREF_MASTER_PAUSED, paused);
            ConfigPreferences.putLong(PREF_MASTER_PAUSE_UNTIL_MS, 0L);
        }
        if (!paused && isItemEnabled(ConfigManager.hideOnline)) {
            try {
                GhostActions.sendOfflineNow(UserConfig.getSelectedAccount());
            } catch (Throwable ignored) {}
        }
        notifyUiStateChanged();
    }

    private static void clearMasterPauseInternal() {
        cancelScheduledAutoResume();
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(PREF_MASTER_PAUSED, false);
            ConfigPreferences.putLong(PREF_MASTER_PAUSE_UNTIL_MS, 0L);
        }
        if (isItemEnabled(ConfigManager.hideOnline)) {
            try {
                GhostActions.sendOfflineNow(UserConfig.getSelectedAccount());
            } catch (Throwable ignored) {}
        }
        notifyUiStateChanged();
    }

    private static void scheduleMasterAutoResume(long untilMs, long delayMs) {
        try {
            Looper main = Looper.getMainLooper();
            if (main == null) return;
            Handler h = resumeHandler;
            if (h == null) {
                h = new Handler(main);
                resumeHandler = h;
            }
            h.removeCallbacks(AUTO_RESUME_RUNNABLE);
            long clamped = Math.max(500L, Math.min(delayMs + 250L, 24L * 60L * 60L * 1000L));
            scheduledResumeUntilMs = untilMs;
            h.postDelayed(AUTO_RESUME_RUNNABLE, clamped);
        } catch (Throwable ignored) {}
    }

    private static void cancelScheduledAutoResume() {
        scheduledResumeUntilMs = 0L;
        try {
            Handler h = resumeHandler;
            if (h != null) {
                h.removeCallbacks(AUTO_RESUME_RUNNABLE);
            }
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
        setSwitchItem(ConfigManager.hideTypingMedia, Keys.HideTypingMedia, true);
        if (ConfigManager.hideTyping != null) ConfigManager.hideTyping.syncEnableFromChildren();
        setSwitchItem(ConfigManager.hideStoryView, Keys.HideStoryView, true);
        setSwitchItem(ConfigManager.hideOnline, Keys.HideOnline, true);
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

    public static int getForceGhostCount() {
        return countMode(OVERRIDE_FORCE_GHOST);
    }

    public static int getAlwaysVisibleCount() {
        return countMode(OVERRIDE_ALWAYS_VISIBLE);
    }

    public static int getCustomCount() {
        return countMode(OVERRIDE_CUSTOM);
    }

    public static boolean hasAnyForceGhost() {
        ensureOverridesLoaded();
        synchronized (LOCK) {
            for (OverrideEntry e : OVERRIDES.values()) {
                if (e.forcesAnyHide()) return true;
            }
        }
        return false;
    }

    public static int getTotalOverrideCount() {
        ensureOverridesLoaded();
        synchronized (LOCK) {
            return OVERRIDES.size();
        }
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

    public static String formatExceptionsSummary(String noneLabel) {
        int total = getTotalOverrideCount();
        return total <= 0 ? noneLabel : String.valueOf(total);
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

    private static int countMode(int mode) {
        ensureOverridesLoaded();
        int count = 0;
        synchronized (LOCK) {
            for (OverrideEntry e : OVERRIDES.values()) {
                if (e.mode == mode) count++;
            }
        }
        return count;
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
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putString(PREF_PER_CHAT_OVERRIDES, serializeOverrides(OVERRIDES));
    }

    static String serializeOverrides(Map<Long, OverrideEntry> map) {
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
                if (id == 0L) continue;
                if (parts.length >= 5) {
                    int hideMask = Integer.parseInt(parts[2].trim());
                    int showMask = Integer.parseInt(parts[3].trim());
                    String title = parts[4].trim();
                    if (mode == OVERRIDE_FORCE_GHOST || mode == OVERRIDE_ALWAYS_VISIBLE
                            || (mode == OVERRIDE_CUSTOM && ((hideMask | showMask) & CAP_ALL) != 0)) {
                        out.put(id, new OverrideEntry(id, mode, hideMask, showMask, title));
                    }
                } else {
                    // Legacy 3-column format: id\tmode\ttitle
                    String title = parts.length >= 3 ? parts[2].trim() : "";
                    if (mode == OVERRIDE_FORCE_GHOST || mode == OVERRIDE_ALWAYS_VISIBLE) {
                        out.put(id, new OverrideEntry(id, mode, 0, 0, title));
                    }
                }
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    static void resetForTest() {
        synchronized (LOCK) {
            OVERRIDES.clear();
            overridesLoaded = true;
            testMasterPaused = Boolean.FALSE;
            testPauseUntilMs = 0L;
            testNowMs = null;
            scheduledResumeUntilMs = 0L;
        }
    }

    static void setMasterPausedForTest(boolean paused) {
        testMasterPaused = paused;
        testPauseUntilMs = 0L;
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
        }
    }

    static void putCustomOverrideForTest(long dialogId, int hideMask, int showMask, String title) {
        synchronized (LOCK) {
            overridesLoaded = true;
            int cleanHide = hideMask & CAP_ALL;
            int cleanShow = (showMask & CAP_ALL) & ~cleanHide;
            if (cleanHide == 0 && cleanShow == 0) {
                OVERRIDES.remove(dialogId);
            } else {
                OVERRIDES.put(dialogId, new OverrideEntry(dialogId, OVERRIDE_CUSTOM, cleanHide, cleanShow, title));
            }
        }
    }
}
