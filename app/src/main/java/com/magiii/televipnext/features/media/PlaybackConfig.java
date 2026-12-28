package com.magiii.televipnext.features.media;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.i18n.Keys;

/**
 * Configuration store for Media Playback, Quality &amp; Data Saver enhancements:
 * voice playback guards, start videos muted, keep videos muted on volume keys,
 * voice messages in full music player + headset controls, custom double-tap skip duration,
 * HD photo/video defaults, sequential download queue, Data Saver auto-download hold,
 * and on-demand synced lyrics lookup via {@code lrclib.net}.
 */
public final class PlaybackConfig {

    public static final int[] SKIP_SECOND_OPTIONS = {3, 5, 10, 15, 30};
    public static final int DEFAULT_SKIP_SECONDS = 10;

    public static final int[] VIDEO_SPEED_PERCENT_OPTIONS = {50, 75, 100, 125, 150, 200};
    public static final int DEFAULT_VIDEO_SPEED_PERCENT = 100;
    public static final int MIN_VIDEO_SPEED_PERCENT = 25;
    public static final int MAX_VIDEO_SPEED_PERCENT = 300;
    public static final int VIDEO_SPEED_STEP_PERCENT = 5;

    public static final int VIDEO_QUALITY_AUTO = 0;
    public static final int VIDEO_QUALITY_HIGHEST = 1;
    public static final int VIDEO_QUALITY_ORIGINAL = 2;

    public static final class State {
        public boolean enabled = false;
        public boolean voicePlayOneAtATime = false;
        public boolean keepVoiceQuietWhileLocked = false;
        public boolean startVideosMuted = false;
        public int doubleTapSkipSeconds = DEFAULT_SKIP_SECONDS;
        public int defaultVideoSpeedPercent = DEFAULT_VIDEO_SPEED_PERCENT;
        public int defaultVideoQuality = VIDEO_QUALITY_AUTO;
        public boolean keepVideosMutedOnVolumeKeys = false;
        public boolean voiceInFullMusicPlayer = false;
        public boolean sendBestQualityMedia = false;
        public boolean sendHdPhotos = false;
        public boolean backgroundVideoPlayback = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.voicePlayOneAtATime = this.voicePlayOneAtATime;
            c.keepVoiceQuietWhileLocked = this.keepVoiceQuietWhileLocked;
            c.startVideosMuted = this.startVideosMuted;
            c.doubleTapSkipSeconds = sanitizeSkipSeconds(this.doubleTapSkipSeconds);
            c.defaultVideoSpeedPercent = sanitizeVideoSpeedPercent(this.defaultVideoSpeedPercent);
            c.defaultVideoQuality = sanitizeVideoQuality(this.defaultVideoQuality);
            c.keepVideosMutedOnVolumeKeys = this.keepVideosMutedOnVolumeKeys;
            c.voiceInFullMusicPlayer = this.voiceInFullMusicPlayer;
            c.sendBestQualityMedia = this.sendBestQualityMedia;
            c.sendHdPhotos = this.sendHdPhotos;
            c.backgroundVideoPlayback = this.backgroundVideoPlayback;
            return c;
        }

        public int activeFeatureCount() {
            int n = 0;
            if (voicePlayOneAtATime) n++;
            if (keepVoiceQuietWhileLocked) n++;
            if (startVideosMuted) n++;
            if (doubleTapSkipSeconds != DEFAULT_SKIP_SECONDS) n++;
            if (defaultVideoSpeedPercent != DEFAULT_VIDEO_SPEED_PERCENT) n++;
            if (sanitizeVideoQuality(defaultVideoQuality) != VIDEO_QUALITY_AUTO) n++;
            if (keepVideosMutedOnVolumeKeys) n++;
            if (voiceInFullMusicPlayer) n++;
            if (sendBestQualityMedia) n++;
            if (sendHdPhotos) n++;
            if (backgroundVideoPlayback) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.PlaybackData, Keys.Playback),
                    State::new)
            .copy(State::copy)
            .customParser(PlaybackConfig::deserialize)
            .customSerializer(PlaybackConfig::serialize)
            .mirrorEnabled(s -> s.enabled)
            .build();

    private PlaybackConfig() {}

    public static State load() {
        return STORE.get();
    }

    public static State loadCopy() {
        return STORE.getCopy();
    }

    public static void save(State state) {
        State norm = state != null ? state.copy() : new State();
        STORE.save(norm);
        PlaybackHooks.syncBestQualityPref();
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static final int MIN_SKIP_SECONDS = 1;
    public static final int MAX_SKIP_SECONDS = 60;

    public static int sanitizeSkipSeconds(int sec) {
        if (sec <= 0) return DEFAULT_SKIP_SECONDS;
        return Math.max(MIN_SKIP_SECONDS, Math.min(MAX_SKIP_SECONDS, sec));
    }

    public static int sanitizeVideoSpeedPercent(int percent) {
        if (percent <= 0) return DEFAULT_VIDEO_SPEED_PERCENT;
        return Math.max(MIN_VIDEO_SPEED_PERCENT, Math.min(MAX_VIDEO_SPEED_PERCENT, percent));
    }

    public static int sanitizeVideoQuality(int mode) {
        if (mode == VIDEO_QUALITY_HIGHEST || mode == VIDEO_QUALITY_ORIGINAL) {
            return mode;
        }
        return VIDEO_QUALITY_AUTO;
    }

    public static float videoSpeedFactor(int percent) {
        return sanitizeVideoSpeedPercent(percent) / 100f;
    }

    public static String formatSpeedEditText(int percent) {
        int p = sanitizeVideoSpeedPercent(percent);
        if (p % 100 == 0) {
            return String.valueOf(p / 100);
        }
        if (p % 10 == 0) {
            return String.format(java.util.Locale.US, "%.1f", p / 100f);
        }
        return String.format(java.util.Locale.US, "%.2f", p / 100f);
    }

    public static String formatSpeedPercent(int percent) {
        return formatSpeedEditText(percent) + "x";
    }

    public static Integer parseSpeedInputToPercent(String raw) {
        if (raw == null) return null;
        String s = raw.trim().replace(',', '.');
        if (s.isEmpty()) return null;
        boolean isPercent = s.endsWith("%");
        if (isPercent || s.endsWith("x") || s.endsWith("X")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        if (s.isEmpty()) return null;
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || Double.isInfinite(v) || v <= 0.0) return null;
            int pct = (int) Math.round(isPercent ? v : v * 100.0);
            return sanitizeVideoSpeedPercent(pct);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static long adjustSeekTargetMs(long currentPosMs, long requestedTargetMs, int configuredSkipSec) {
        int sec = sanitizeSkipSeconds(configuredSkipSec);
        if (sec == DEFAULT_SKIP_SECONDS || currentPosMs < 0L || requestedTargetMs < 0L) {
            return requestedTargetMs;
        }
        long delta = requestedTargetMs - currentPosMs;
        if (Math.abs(delta) >= 9_000L && Math.abs(delta) <= 11_000L) {
            long sign = delta >= 0L ? 1L : -1L;
            return Math.max(0L, currentPosMs + sign * (sec * 1000L));
        }
        return requestedTargetMs;
    }

    public static String serialize(State s) {
        if (s == null) s = new State();
        JsonObject o = new JsonObject();
        o.addProperty("enabled", s.enabled);
        o.addProperty("voicePlayOneAtATime", s.voicePlayOneAtATime);
        o.addProperty("keepVoiceQuietWhileLocked", s.keepVoiceQuietWhileLocked);
        o.addProperty("startVideosMuted", s.startVideosMuted);
        o.addProperty("doubleTapSkipSeconds", sanitizeSkipSeconds(s.doubleTapSkipSeconds));
        o.addProperty("defaultVideoSpeedPercent", sanitizeVideoSpeedPercent(s.defaultVideoSpeedPercent));
        o.addProperty("defaultVideoQuality", sanitizeVideoQuality(s.defaultVideoQuality));
        o.addProperty("keepVideosMutedOnVolumeKeys", s.keepVideosMutedOnVolumeKeys);
        o.addProperty("voiceInFullMusicPlayer", s.voiceInFullMusicPlayer);
        o.addProperty("sendBestQualityMedia", s.sendBestQualityMedia);
        o.addProperty("sendHdPhotos", s.sendHdPhotos);
        o.addProperty("backgroundVideoPlayback", s.backgroundVideoPlayback);
        return o.toString();
    }

    public static State deserialize(String json) {
        State s = new State();
        JsonObject o = JsonConfigStore.parseObject(json);
        if (o == null) return s;
        s.enabled = JsonConfigStore.optBool(o, "enabled", false);
        s.voicePlayOneAtATime = JsonConfigStore.optBool(o, "voicePlayOneAtATime", false);
        s.keepVoiceQuietWhileLocked = JsonConfigStore.optBool(o, "keepVoiceQuietWhileLocked", false);
        s.startVideosMuted = JsonConfigStore.optBool(o, "startVideosMuted", false);
        s.doubleTapSkipSeconds = sanitizeSkipSeconds(JsonConfigStore.optInt(o, "doubleTapSkipSeconds", DEFAULT_SKIP_SECONDS));
        s.defaultVideoSpeedPercent = sanitizeVideoSpeedPercent(
                JsonConfigStore.optInt(o, "defaultVideoSpeedPercent", DEFAULT_VIDEO_SPEED_PERCENT));
        s.defaultVideoQuality = sanitizeVideoQuality(
                JsonConfigStore.optInt(o, "defaultVideoQuality", VIDEO_QUALITY_AUTO));
        s.keepVideosMutedOnVolumeKeys = JsonConfigStore.optBool(o, "keepVideosMutedOnVolumeKeys", false);
        s.voiceInFullMusicPlayer = JsonConfigStore.optBool(o, "voiceInFullMusicPlayer", false);
        s.sendBestQualityMedia = JsonConfigStore.optBool(o, "sendBestQualityMedia", false);
        s.sendHdPhotos = JsonConfigStore.optBool(o, "sendHdPhotos", false);
        s.backgroundVideoPlayback = JsonConfigStore.optBool(o, "backgroundVideoPlayback", false);
        return s;
    }

    public static String formatSummaryLabel(State s, String onLabel, String offLabel) {
        if (s == null || !s.enabled) return offLabel;
        int n = s.activeFeatureCount();
        if (n <= 0) return offLabel;
        return onLabel + " (" + n + ")";
    }
}
