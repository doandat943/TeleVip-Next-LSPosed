package com.magiii.televipnext.features.ui;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.language.Keys;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Configuration store for Peer Badges (master toggle, per-badge bitmask, and display surfaces).
 * Pure-Java model safe for JVM unit tests.
 */
public final class PeerBadgesConfig {

    public static final int SURFACE_AVATAR = 1 << 0;
    public static final int SURFACE_PROFILE = 1 << 1;
    public static final int SURFACE_ALL = SURFACE_AVATAR | SURFACE_PROFILE;

    public static final int DEFAULT_BADGES_MASK = PeerBadgeKind.ALL_MASK;
    public static final int DEFAULT_SURFACES_MASK = SURFACE_ALL;
    /** Mask of the original 15 badge bits shipped before PeerBadgesKnownMask existed. */
    static final int LEGACY_V1_BADGES_MASK = (1 << 15) - 1;

    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Config cachedConfig;

    public static final class Config {
        public final boolean enabled;
        public final int badgesMask;
        public final int surfacesMask;

        public Config(boolean enabled, int badgesMask, int surfacesMask) {
            this.enabled = enabled;
            this.badgesMask = badgesMask & PeerBadgeKind.ALL_MASK;
            this.surfacesMask = surfacesMask & SURFACE_ALL;
        }

        public boolean isBadgeEnabled(PeerBadgeKind kind) {
            return kind != null && (badgesMask & kind.bit) != 0;
        }

        public boolean isSurfaceEnabled(int surfaceBit) {
            return (surfacesMask & surfaceBit) != 0;
        }

        public boolean hasAnyActiveWork() {
            return enabled && badgesMask != 0 && surfacesMask != 0;
        }

        public int getEnabledBadgeCount() {
            return Integer.bitCount(badgesMask);
        }
    }

    private PeerBadgesConfig() {}

    /**
     * Merges a user's saved badge bitmask with any badge bits newly introduced since
     * {@code knownMask} was recorded, preserving all prior opt-outs while enabling new badges.
     */
    static int mergeMaskWithNewBadges(int savedMask, int knownMask, int allMask) {
        int newlyAdded = allMask & ~knownMask;
        return (savedMask | newlyAdded) & allMask;
    }

    public static Config load() {
        boolean enabled = ConfigPreferences.getBoolean(Keys.PeerBadges);
        int badgesMask = getBadgesMask();
        int surfacesMask = ConfigPreferences.contains(Keys.PeerBadgesSurfaces)
                ? (ConfigPreferences.getInt(Keys.PeerBadgesSurfaces) & SURFACE_ALL)
                : DEFAULT_SURFACES_MASK;
        Config cfg = new Config(enabled, badgesMask, surfacesMask);
        cachedConfig = cfg;
        return cfg;
    }

    /** Fast cached snapshot for 60-120fps draw hot paths. */
    public static Config getCached() {
        Config c = cachedConfig;
        return c != null ? c : load();
    }

    /** Clears the in-memory cached snapshot (call after external backup import or tests). */
    public static void invalidateCache() {
        cachedConfig = null;
    }

    public static boolean isEnabled() {
        return ConfigPreferences.getBoolean(Keys.PeerBadges);
    }

    public static void setEnabled(boolean enabled) {
        ConfigPreferences.putBoolean(Keys.PeerBadges, enabled);
        notifyListeners();
    }

    public static int getBadgesMask() {
        if (!ConfigPreferences.contains(Keys.PeerBadgesMask)) {
            return DEFAULT_BADGES_MASK;
        }
        int saved = ConfigPreferences.getInt(Keys.PeerBadgesMask);
        int known = ConfigPreferences.contains(Keys.PeerBadgesKnownMask)
                ? ConfigPreferences.getInt(Keys.PeerBadgesKnownMask)
                : LEGACY_V1_BADGES_MASK;
        int merged = mergeMaskWithNewBadges(saved, known, PeerBadgeKind.ALL_MASK);
        if ((known & PeerBadgeKind.ALL_MASK) != PeerBadgeKind.ALL_MASK) {
            if (merged != (saved & PeerBadgeKind.ALL_MASK)) {
                ConfigPreferences.putInt(Keys.PeerBadgesMask, merged);
            }
            ConfigPreferences.putInt(Keys.PeerBadgesKnownMask, PeerBadgeKind.ALL_MASK);
        }
        return merged;
    }

    public static void setBadgesMask(int mask) {
        ConfigPreferences.putInt(Keys.PeerBadgesMask, mask & PeerBadgeKind.ALL_MASK);
        ConfigPreferences.putInt(Keys.PeerBadgesKnownMask, PeerBadgeKind.ALL_MASK);
        notifyListeners();
    }

    public static boolean isBadgeEnabled(PeerBadgeKind kind) {
        return kind != null && (getBadgesMask() & kind.bit) != 0;
    }

    public static void setBadgeEnabled(PeerBadgeKind kind, boolean enabled) {
        if (kind == null) return;
        int cur = getBadgesMask();
        int next = enabled ? (cur | kind.bit) : (cur & ~kind.bit);
        setBadgesMask(next);
    }

    public static int getSurfacesMask() {
        return ConfigPreferences.contains(Keys.PeerBadgesSurfaces)
                ? (ConfigPreferences.getInt(Keys.PeerBadgesSurfaces) & SURFACE_ALL)
                : DEFAULT_SURFACES_MASK;
    }

    public static void setSurfacesMask(int mask) {
        ConfigPreferences.putInt(Keys.PeerBadgesSurfaces, mask & SURFACE_ALL);
        notifyListeners();
    }

    public static boolean isSurfaceEnabled(int surfaceBit) {
        return (getSurfacesMask() & surfaceBit) != 0;
    }

    public static void setSurfaceEnabled(int surfaceBit, boolean enabled) {
        int cur = getSurfacesMask();
        int next = enabled ? (cur | surfaceBit) : (cur & ~surfaceBit);
        setSurfacesMask(next & SURFACE_ALL);
    }

    public static int getTotalBadgeCount() {
        return PeerBadgeKind.values().length;
    }

    public static int getEnabledBadgeCount() {
        return Integer.bitCount(getBadgesMask());
    }

    public static String formatSummaryLabel(Config cfg, String onLabel, String offLabel) {
        if (cfg == null || !cfg.enabled || cfg.badgesMask == 0 || cfg.surfacesMask == 0) {
            return offLabel;
        }
        int enabled = cfg.getEnabledBadgeCount();
        int total = getTotalBadgeCount();
        return enabled == total ? onLabel : (onLabel + " · " + enabled + "/" + total);
    }

    public static void addListener(Runnable listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    private static void notifyListeners() {
        cachedConfig = null;
        for (int i = 0, n = LISTENERS.size(); i < n; i++) {
            try {
                LISTENERS.get(i).run();
            } catch (Throwable ignored) {}
        }
    }
}
