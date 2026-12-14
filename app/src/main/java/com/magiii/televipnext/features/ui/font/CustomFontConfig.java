package com.magiii.televipnext.features.ui.font;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;

import java.io.File;

/**
 * Local device-scoped configuration store for Custom App Font ({@code .ttf} / {@code .otf}).
 * Stored in its own {@link SharedPreferences} file so it is readable during {@code Application.onCreate}
 * before Telegram finishes initializing and is never exported in portable Settings backups.
 */
public final class CustomFontConfig {

    private static final String PREFS_NAME = "TeleVipNext_CustomFont";
    private static final String KEY_STATE_JSON = "state_json";
    private static final String KEY_BOOT_IN_PROGRESS = "boot_in_progress";
    private static final String KEY_BOOT_FALLBACK_NOTICE = "boot_fallback_notice";
    private static final String FONTS_DIR_NAME = "televipnext_fonts";

    private static final Gson GSON = new Gson();
    private static volatile State cached;

    public static final class SlotInfo {
        public String fileName = "";
        public String displayName = "";
        public boolean variableFont = false;

        public SlotInfo copy() {
            SlotInfo s = new SlotInfo();
            s.fileName = this.fileName != null ? this.fileName : "";
            s.displayName = this.displayName != null ? this.displayName : "";
            s.variableFont = this.variableFont;
            return s;
        }

        public boolean isSet() {
            return fileName != null && !fileName.trim().isEmpty();
        }
    }

    public static final class State {
        public boolean enabled = false;
        public SlotInfo regular = new SlotInfo();
        public SlotInfo bold = new SlotInfo();
        public SlotInfo italic = new SlotInfo();
        public SlotInfo mono = new SlotInfo();

        public State copy() {
            State s = new State();
            s.enabled = this.enabled;
            s.regular = this.regular != null ? this.regular.copy() : new SlotInfo();
            s.bold = this.bold != null ? this.bold.copy() : new SlotInfo();
            s.italic = this.italic != null ? this.italic.copy() : new SlotInfo();
            s.mono = this.mono != null ? this.mono.copy() : new SlotInfo();
            return s;
        }

        public boolean hasAnyFont() {
            return regular.isSet() || bold.isSet() || italic.isSet() || mono.isSet();
        }

        public int configuredSlotCount() {
            int n = 0;
            if (regular.isSet()) n++;
            if (bold.isSet()) n++;
            if (italic.isSet()) n++;
            if (mono.isSet()) n++;
            return n;
        }
    }

    private CustomFontConfig() {}

    public static File getFontsDir(Context ctx) {
        if (ctx == null) return null;
        File dir = new File(ctx.getFilesDir(), FONTS_DIR_NAME);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File resolveSlotFile(Context ctx, SlotInfo slot) {
        if (ctx == null || slot == null || !slot.isSet()) return null;
        File dir = getFontsDir(ctx);
        if (dir == null) return null;
        File f = new File(dir, slot.fileName);
        return f.isFile() ? f : null;
    }

    public static State load(Context ctx) {
        State c = cached;
        if (c != null) return c;
        Context useCtx = ctx != null ? ctx : Utils.getCurrentActivity();
        if (useCtx == null) {
            useCtx = HostApplicationContext.peekApplicationContext();
        }
        if (useCtx == null) {
            return new State();
        }
        State parsed = new State();
        try {
            SharedPreferences sp = useCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_STATE_JSON, null);
            parsed = parse(raw);
        } catch (Throwable ignored) {}
        cached = parsed;
        return parsed;
    }

    static void resetForTests() {
        cached = null;
    }

    public static boolean isEnabled() {
        State st = load(null);
        return st.enabled && st.hasAnyFont();
    }

    public static void save(Context ctx, State state) {
        State norm = state != null ? state.copy() : new State();
        cached = norm;
        Context useCtx = ctx != null ? ctx : Utils.getCurrentActivity();
        if (useCtx == null) {
            useCtx = HostApplicationContext.peekApplicationContext();
        }
        if (useCtx != null) {
            try {
                SharedPreferences sp = useCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                SharedPreferences.Editor ed = sp.edit().putString(KEY_STATE_JSON, serialize(norm));
                if (MainThread.isMainThread()) {
                    ed.apply();
                } else {
                    ed.commit();
                }
            } catch (Throwable ignored) {}
        }
        if (ConfigManager.customAppFont != null) {
            ConfigManager.customAppFont.setEnable(norm.enabled && norm.hasAnyFont());
        }
    }

    public static void clearAll(Context ctx) {
        Context useCtx = ctx != null ? ctx : Utils.getCurrentActivity();
        if (useCtx == null) {
            useCtx = HostApplicationContext.peekApplicationContext();
        }
        save(useCtx, new State());
        if (useCtx != null) {
            try {
                File dir = new File(useCtx.getFilesDir(), FONTS_DIR_NAME);
                File[] files = dir.isDirectory() ? dir.listFiles() : null;
                if (files != null) {
                    for (File f : files) {
                        if (f != null && f.isFile()) {
                            //noinspection ResultOfMethodCallIgnored
                            f.delete();
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Crash-safe boot guard: returns {@code true} if the previous launch crashed while loading a
     * custom font and automatically disabled it to prevent boot loops.
     */
    public static boolean checkAndArmBootGuard(Context ctx) {
        if (ctx == null) return false;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (sp.getBoolean(KEY_BOOT_IN_PROGRESS, false)) {
                // Previous boot failed while CustomFont was active — auto-disable safely!
                State st = load(ctx).copy();
                st.enabled = false;
                save(ctx, st);
                sp.edit()
                        .putBoolean(KEY_BOOT_IN_PROGRESS, false)
                        .putBoolean(KEY_BOOT_FALLBACK_NOTICE, true)
                        .apply();
                return true;
            }
            sp.edit().putBoolean(KEY_BOOT_IN_PROGRESS, true).commit();
        } catch (Throwable ignored) {}
        return false;
    }

    public static void markBootSucceeded(Context ctx) {
        if (ctx == null) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (sp.getBoolean(KEY_BOOT_IN_PROGRESS, false)) {
                sp.edit().putBoolean(KEY_BOOT_IN_PROGRESS, false).apply();
            }
        } catch (Throwable ignored) {}
    }

    public static boolean consumeBootFallbackNotice(Context ctx) {
        if (ctx == null) return false;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (sp.getBoolean(KEY_BOOT_FALLBACK_NOTICE, false)) {
                sp.edit().putBoolean(KEY_BOOT_FALLBACK_NOTICE, false).apply();
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static String serialize(State state) {
        return GSON.toJson(state != null ? state.copy() : new State());
    }

    public static State parse(String json) {
        if (json == null || json.trim().isEmpty()) return new State();
        try {
            State s = GSON.fromJson(json, State.class);
            return s != null ? s.copy() : new State();
        } catch (Throwable ignored) {
            return new State();
        }
    }

    public static String formatSummaryLabel(State state, String offLabel, String customLabel) {
        if (state == null || !state.enabled || !state.hasAnyFont()) return offLabel;
        if (state.regular.isSet() && !state.regular.displayName.isEmpty()) {
            return state.regular.displayName;
        }
        return customLabel + " (" + state.configuredSlotCount() + ")";
    }
}
