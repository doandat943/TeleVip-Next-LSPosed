package com.magiii.televipnext.features.media;

import com.google.gson.JsonObject;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.language.Keys;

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

    public static final class State {
        public boolean enabled = false;
        public boolean voicePlayOneAtATime = false;
        public boolean keepVoiceQuietWhileLocked = false;
        public boolean startVideosMuted = false;
        public int doubleTapSkipSeconds = DEFAULT_SKIP_SECONDS;
        public boolean holdAutoDownloadOnDataSaver = false;
        public boolean enableLyricsLookup = true;
        // Wave 2 Playback & Media Quality
        public boolean keepVideosMutedOnVolumeKeys = false;
        public boolean voiceInFullMusicPlayer = false;
        public boolean sendBestQualityMedia = false;
        public boolean sequentialDownloadQueue = false;
        public boolean backgroundVideoPlayback = false;

        public State copy() {
            State c = new State();
            c.enabled = this.enabled;
            c.voicePlayOneAtATime = this.voicePlayOneAtATime;
            c.keepVoiceQuietWhileLocked = this.keepVoiceQuietWhileLocked;
            c.startVideosMuted = this.startVideosMuted;
            c.doubleTapSkipSeconds = sanitizeSkipSeconds(this.doubleTapSkipSeconds);
            c.holdAutoDownloadOnDataSaver = this.holdAutoDownloadOnDataSaver;
            c.enableLyricsLookup = this.enableLyricsLookup;
            c.keepVideosMutedOnVolumeKeys = this.keepVideosMutedOnVolumeKeys;
            c.voiceInFullMusicPlayer = this.voiceInFullMusicPlayer;
            c.sendBestQualityMedia = this.sendBestQualityMedia;
            c.sequentialDownloadQueue = this.sequentialDownloadQueue;
            c.backgroundVideoPlayback = this.backgroundVideoPlayback;
            return c;
        }

        public int activeFeatureCount() {
            int n = 0;
            if (voicePlayOneAtATime) n++;
            if (keepVoiceQuietWhileLocked) n++;
            if (startVideosMuted) n++;
            if (doubleTapSkipSeconds != DEFAULT_SKIP_SECONDS) n++;
            if (holdAutoDownloadOnDataSaver) n++;
            if (enableLyricsLookup) n++;
            if (keepVideosMutedOnVolumeKeys) n++;
            if (voiceInFullMusicPlayer) n++;
            if (sendBestQualityMedia) n++;
            if (sequentialDownloadQueue) n++;
            if (backgroundVideoPlayback) n++;
            return n;
        }
    }

    private static final JsonConfigStore<State> STORE = JsonConfigStore
            .builder(State.class,
                    JsonConfigStore.configPrefsStorage(Keys.PlaybackPackData, Keys.PlaybackPack),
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
        if (ConfigManager.playbackPack != null) {
            ConfigManager.playbackPack.setEnable(norm.enabled);
        }
        PlaybackHooks.syncBestQualityPref();
    }

    public static boolean isEnabled() {
        return load().enabled;
    }

    public static void invalidateCache() {
        STORE.invalidateCache();
    }

    public static int sanitizeSkipSeconds(int sec) {
        for (int opt : SKIP_SECOND_OPTIONS) {
            if (opt == sec) return opt;
        }
        return DEFAULT_SKIP_SECONDS;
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
        o.addProperty("holdAutoDownloadOnDataSaver", s.holdAutoDownloadOnDataSaver);
        o.addProperty("enableLyricsLookup", s.enableLyricsLookup);
        o.addProperty("keepVideosMutedOnVolumeKeys", s.keepVideosMutedOnVolumeKeys);
        o.addProperty("voiceInFullMusicPlayer", s.voiceInFullMusicPlayer);
        o.addProperty("sendBestQualityMedia", s.sendBestQualityMedia);
        o.addProperty("sequentialDownloadQueue", s.sequentialDownloadQueue);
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
        s.holdAutoDownloadOnDataSaver = JsonConfigStore.optBool(o, "holdAutoDownloadOnDataSaver", false);
        s.enableLyricsLookup = JsonConfigStore.optBool(o, "enableLyricsLookup", true);
        s.keepVideosMutedOnVolumeKeys = JsonConfigStore.optBool(o, "keepVideosMutedOnVolumeKeys", false);
        s.voiceInFullMusicPlayer = JsonConfigStore.optBool(o, "voiceInFullMusicPlayer", false);
        s.sendBestQualityMedia = JsonConfigStore.optBool(o, "sendBestQualityMedia", false);
        s.sequentialDownloadQueue = JsonConfigStore.optBool(o, "sequentialDownloadQueue", false);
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
