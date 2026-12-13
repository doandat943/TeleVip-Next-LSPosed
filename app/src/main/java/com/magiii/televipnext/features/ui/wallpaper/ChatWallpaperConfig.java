package com.magiii.televipnext.features.ui.wallpaper;

import android.content.Context;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.core.i18n.Keys;

import java.io.File;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-chat wallpaper override configuration store.
 * <p>
 * Stores optional per-dialog wallpaper modes (ambient gradient, procedural pattern, or custom photo)
 * alongside {@link State#overrideGroupThemeWallpapers}, allowing TeleVip Next wallpapers to override
 * group/chat themes natively via {@code ChatActivity$ThemeDelegate}.
 */
public final class ChatWallpaperConfig {

    public static final int SCHEMA_VERSION = 1;
    private static final String WALLPAPER_SUBDIR = "televip_wallpapers";

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class, JsonConfigStore.configPrefsStorage(Keys.PerChatWallpapersData, null), State::new)
            .gson(GSON)
            .copy(State::copy)
            .normalizer(State::normalize)
            .build();

    private ChatWallpaperConfig() {}

    public static final class ChatOverride {
        public String mode = DesignConfig.WALLPAPER_MODE_GRADIENT;
        public long imageVersion = 0L;

        public ChatOverride() {}

        public ChatOverride(String mode, long imageVersion) {
            this.mode = normalizeOverrideMode(mode);
            this.imageVersion = Math.max(0L, imageVersion);
        }

        public ChatOverride copy() {
            return new ChatOverride(mode, imageVersion);
        }

        public boolean normalize() {
            String norm = normalizeOverrideMode(mode);
            if (norm == null) return false;
            mode = norm;
            if (imageVersion < 0L) imageVersion = 0L;
            return true;
        }
    }

    public static final class State {
        public int schemaVersion = SCHEMA_VERSION;
        public boolean overrideGroupThemeWallpapers = false;
        public Map<String, ChatOverride> overrides = new LinkedHashMap<>();

        public State copy() {
            State c = new State();
            c.schemaVersion = SCHEMA_VERSION;
            c.overrideGroupThemeWallpapers = overrideGroupThemeWallpapers;
            c.overrides = new LinkedHashMap<>();
            if (overrides != null) {
                for (Map.Entry<String, ChatOverride> e : overrides.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        c.overrides.put(e.getKey(), e.getValue().copy());
                    }
                }
            }
            return c;
        }

        public void normalize() {
            schemaVersion = SCHEMA_VERSION;
            if (overrides == null) {
                overrides = new LinkedHashMap<>();
                return;
            }
            Iterator<Map.Entry<String, ChatOverride>> it = overrides.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, ChatOverride> e = it.next();
                String k = e.getKey();
                ChatOverride v = e.getValue();
                if (k == null || k.trim().isEmpty() || v == null || !v.normalize()) {
                    it.remove();
                }
            }
        }
    }

    public static String normalizeOverrideMode(String mode) {
        if (DesignConfig.WALLPAPER_MODE_GRADIENT.equals(mode)) return DesignConfig.WALLPAPER_MODE_GRADIENT;
        if (DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode)) return DesignConfig.WALLPAPER_MODE_PATTERN;
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) return DesignConfig.WALLPAPER_MODE_IMAGE;
        return null;
    }

    public static String dialogKey(int account, long dialogId) {
        return Math.max(0, account) + ":" + dialogId;
    }

    public static State getState() {
        return STORE.get();
    }

    public static boolean isOverrideGroupThemeWallpapers() {
        return STORE.get().overrideGroupThemeWallpapers;
    }

    public static void setOverrideGroupThemeWallpapers(boolean enabled) {
        STORE.update(s -> s.overrideGroupThemeWallpapers = enabled);
    }

    public static ChatOverride getOverride(int account, long dialogId) {
        if (dialogId == 0L) return null;
        ChatOverride ov = STORE.get().overrides.get(dialogKey(account, dialogId));
        return ov != null ? ov.copy() : null;
    }

    public static void setOverride(int account, long dialogId, String mode) {
        if (dialogId == 0L) return;
        String norm = normalizeOverrideMode(mode);
        if (norm == null) {
            clearOverride(account, dialogId);
            return;
        }
        final String key = dialogKey(account, dialogId);
        STORE.update(s -> {
            ChatOverride existing = s.overrides.get(key);
            long ver = existing != null ? existing.imageVersion : 0L;
            s.overrides.put(key, new ChatOverride(norm, ver));
        });
    }

    public static void setImageOverride(int account, long dialogId) {
        if (dialogId == 0L) return;
        final String key = dialogKey(account, dialogId);
        final long ver = System.currentTimeMillis();
        STORE.update(s -> s.overrides.put(key, new ChatOverride(DesignConfig.WALLPAPER_MODE_IMAGE, ver)));
    }

    public static void clearOverride(int account, long dialogId) {
        if (dialogId == 0L) return;
        final String key = dialogKey(account, dialogId);
        STORE.update(s -> s.overrides.remove(key));
    }

    public static void clearAllOverrides() {
        STORE.update(s -> s.overrides.clear());
    }

    public static int countOverrides() {
        return STORE.get().overrides.size();
    }

    public static File getWallpaperDir(Context ctx) {
        if (ctx == null) return null;
        return new File(ctx.getFilesDir(), WALLPAPER_SUBDIR);
    }

    public static File getPerChatWallpaperFile(Context ctx, int account, long dialogId) {
        if (ctx == null || dialogId == 0L) return null;
        return new File(getWallpaperDir(ctx), Math.max(0, account) + "_" + dialogId + ".webp");
    }

    public static State parseFromJson(String json) {
        return STORE.parseFromJson(json);
    }

    public static String toJson(State state) {
        return STORE.toJson(state);
    }

    public static void setTestStorage(JsonConfigStore.StorageAdapter storage) {
        STORE.setTestStorage(storage);
    }

    public static void resetForTests() {
        STORE.resetForTests();
    }
}
