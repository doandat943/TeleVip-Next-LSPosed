package com.magiii.televipnext.features.storage;

import com.google.gson.Gson;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.language.Keys;

/**
 * Pure-Java configuration store for Custom Storage Path (FR-128) &amp; Smart Save Folders.
 */
public final class StoragePathConfig {

    public static final int MEDIA_MODE_DEFAULT = 0;
    public static final int MEDIA_MODE_ACCESSIBLE = 1;
    public static final int MEDIA_MODE_SDCARD = 2;
    public static final int MEDIA_MODE_CUSTOM = 3;

    public static final String DEFAULT_BASE_FOLDER = "Telegram";

    private static final Gson GSON = new Gson();
    private static volatile State cached;

    public static final class State {
        public boolean enabled = false;

        // Mode A: Custom Media/Download Storage Path (FR-128)
        public int mediaMode = MEDIA_MODE_DEFAULT;
        public String customMediaPath = "";
        public boolean createNoMediaFile = false;

        // Mode B: Smart Save Folders (Android 10-15 zero-permission MediaStore relative_path)
        public boolean smartSaveEnabled = true;
        public String saveBaseFolder = DEFAULT_BASE_FOLDER;
        public boolean organizeByChat = true;
        public boolean saveAllToDownloads = false;

        public State copy() {
            State s = new State();
            s.enabled = this.enabled;
            s.mediaMode = this.mediaMode;
            s.customMediaPath = this.customMediaPath != null ? this.customMediaPath : "";
            s.createNoMediaFile = this.createNoMediaFile;
            s.smartSaveEnabled = this.smartSaveEnabled;
            s.saveBaseFolder = this.saveBaseFolder != null ? this.saveBaseFolder : DEFAULT_BASE_FOLDER;
            s.organizeByChat = this.organizeByChat;
            s.saveAllToDownloads = this.saveAllToDownloads;
            return s;
        }
    }

    private StoragePathConfig() {}

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static State load() {
        State c = cached;
        if (c != null) return c;
        State parsed = new State();
        if (ConfigPreferences.isInitialized()) {
            String raw = ConfigPreferences.getString(Keys.CustomStoragePathData);
            if (raw != null && !raw.trim().isEmpty()) {
                try {
                    State fromJson = GSON.fromJson(raw, State.class);
                    if (fromJson != null) {
                        parsed = normalize(fromJson);
                    }
                } catch (Throwable ignored) {}
            }
            parsed.enabled = ConfigPreferences.getBoolean(Keys.CustomStoragePath);
        }
        cached = parsed;
        return parsed;
    }

    public static void save(State state) {
        State norm = normalize(state);
        cached = norm;
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.CustomStoragePath, norm.enabled);
            ConfigPreferences.putString(Keys.CustomStoragePathData, GSON.toJson(norm));
        }
        if (ConfigManager.customStoragePath != null) {
            ConfigManager.customStoragePath.setEnable(norm.enabled);
        }
    }

    public static void invalidateCache() {
        cached = null;
    }

    public static State normalize(State raw) {
        State out = raw != null ? raw.copy() : new State();
        if (out.mediaMode < MEDIA_MODE_DEFAULT || out.mediaMode > MEDIA_MODE_CUSTOM) {
            out.mediaMode = MEDIA_MODE_DEFAULT;
        }
        out.customMediaPath = SmartSavePathBuilder.normalizeCustomPath(out.customMediaPath);
        out.saveBaseFolder = SmartSavePathBuilder.sanitizeFolderSegment(out.saveBaseFolder, DEFAULT_BASE_FOLDER);
        return out;
    }

    public static String serialize(State state) {
        return GSON.toJson(normalize(state));
    }

    public static State parse(String json) {
        if (json == null || json.trim().isEmpty()) return new State();
        try {
            return normalize(GSON.fromJson(json, State.class));
        } catch (Throwable ignored) {
            return new State();
        }
    }

    public static String formatSummaryLabel(State state, String offLabel, String smartLabel, String customLabel) {
        if (state == null || !state.enabled) return offLabel;
        if (state.mediaMode != MEDIA_MODE_DEFAULT) {
            return customLabel;
        }
        if (state.smartSaveEnabled) {
            return smartLabel;
        }
        return offLabel;
    }
}
