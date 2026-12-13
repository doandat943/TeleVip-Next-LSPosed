package com.magiii.televipnext.features.media;

import android.media.AudioManager;
import android.view.KeyEvent;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PlaybackHooksTest {

    @Test
    public void playbackSkipAdjustmentAndConfigRoundTrip() {
        // Default 10s -> untouched
        assertEquals(20_000L, PlaybackConfig.adjustSeekTargetMs(10_000L, 20_000L, 10));
        // Forward 10s tap with 30s configured -> +30s
        assertEquals(40_000L, PlaybackConfig.adjustSeekTargetMs(10_000L, 20_000L, 30));
        // Backward 10s tap with 5s configured -> -5s
        assertEquals(25_000L, PlaybackConfig.adjustSeekTargetMs(30_000L, 20_000L, 5));
        // Scrubber jump of 45s -> NOT treated as double-tap, left untouched
        assertEquals(55_000L, PlaybackConfig.adjustSeekTargetMs(10_000L, 55_000L, 3));

        PlaybackConfig.State st = new PlaybackConfig.State();
        assertFalse(st.backgroundVideoPlayback);
        st.enabled = true;
        st.voicePlayOneAtATime = true;
        st.keepVoiceQuietWhileLocked = true;
        st.startVideosMuted = true;
        st.doubleTapSkipSeconds = 5;
        st.holdAutoDownloadOnDataSaver = true;
        st.keepVideosMutedOnVolumeKeys = true;
        st.voiceInFullMusicPlayer = true;
        st.sendBestQualityMedia = true;
        st.sequentialDownloadQueue = true;
        st.backgroundVideoPlayback = true;
        PlaybackConfig.State parsed = PlaybackConfig.deserialize(PlaybackConfig.serialize(st));
        assertTrue(parsed.enabled && parsed.voicePlayOneAtATime && parsed.startVideosMuted);
        assertTrue(parsed.keepVideosMutedOnVolumeKeys && parsed.voiceInFullMusicPlayer
                && parsed.sendBestQualityMedia && parsed.sequentialDownloadQueue
                && parsed.backgroundVideoPlayback);
        assertEquals(5, parsed.doubleTapSkipSeconds);
        assertEquals("On (10)", PlaybackConfig.formatSummaryLabel(parsed, "On", "Off"));
        assertTrue(PlaybackHooks.shouldKeepVideoPlayingInBackground(parsed));
        parsed.backgroundVideoPlayback = false;
        assertFalse(PlaybackHooks.shouldKeepVideoPlayingInBackground(parsed));
        parsed.backgroundVideoPlayback = true;
        parsed.enabled = false;
        assertFalse(PlaybackHooks.shouldKeepVideoPlayingInBackground(parsed));
        assertFalse(PlaybackHooks.shouldKeepVideoPlayingInBackground(null));
    }

    @Test
    public void lrclibParsesSyncedAndPlainLyrics() {
        String sample = "[{\"trackName\":\"Test Song\",\"artistName\":\"Demo\",\"plainLyrics\":\"\",\"syncedLyrics\":\"[00:12.34] Hello world\\n[00:15.00] Second line\"}]";
        LrclibLyricsClient.LyricsResult res = LrclibLyricsClient.parseSearchResponse(sample);
        assertNotNull(res);
        assertTrue(res.hasLyrics());
        assertEquals("Hello world\nSecond line", res.getBestDisplayText());

        List<LrclibLyricsClient.LrcLine> lines = LrclibLyricsClient.parseSyncedLines(res.syncedLyrics);
        assertEquals(2, lines.size());
        assertEquals(12340L, lines.get(0).timeMs);
        assertEquals(0, LrclibLyricsClient.findActiveLineIndex(lines, 13000L));
        assertEquals(1, LrclibLyricsClient.findActiveLineIndex(lines, 16000L));
        assertEquals(-1, LrclibLyricsClient.findActiveLineIndex(lines, 5000L));
    }

    @Test
    public void volumeKeyGuardScopesToMediaAndSequentialQueuePreservesFifoOrder() {
        assertTrue(PlaybackHooks.shouldGuardVolumeKeyForMedia(
                true, KeyEvent.KEYCODE_VOLUME_UP, AudioManager.MODE_NORMAL, false));
        assertFalse(PlaybackHooks.shouldGuardVolumeKeyForMedia(
                true, KeyEvent.KEYCODE_VOLUME_UP, AudioManager.MODE_IN_COMMUNICATION, false));
        assertFalse(PlaybackHooks.shouldGuardVolumeKeyForMedia(
                true, KeyEvent.KEYCODE_VOLUME_DOWN, AudioManager.MODE_IN_CALL, false));
        assertFalse(PlaybackHooks.shouldGuardVolumeKeyForMedia(
                true, KeyEvent.KEYCODE_VOLUME_DOWN, AudioManager.MODE_RINGTONE, false));
        assertFalse(PlaybackHooks.shouldGuardVolumeKeyForMedia(
                true, KeyEvent.KEYCODE_VOLUME_UP, AudioManager.MODE_NORMAL, true));

        List<Object> ops = new ArrayList<>(Arrays.asList("fileA", "fileB", "fileC"));
        List<Object> deferred = PlaybackHooks.trimQueueToSingleHead(ops);
        assertNotNull(deferred);
        assertEquals(Arrays.asList("fileA"), ops);
        assertEquals(Arrays.asList("fileB", "fileC"), deferred);

        PlaybackHooks.restoreQueueTail(ops, deferred);
        assertEquals(Arrays.asList("fileA", "fileB", "fileC"), ops);
    }

    @SuppressWarnings("unused")
    private static final class FakeFileLoadOp {
        int pauseCount = 0;

        public void pause() {
            pauseCount++;
        }
    }

    @Test
    public void pauseDisplacedOperationsAndRestoreDeduplicatesByIdentity() {
        FakeFileLoadOp head = new FakeFileLoadOp();
        FakeFileLoadOp displaced1 = new FakeFileLoadOp();
        FakeFileLoadOp displaced2 = new FakeFileLoadOp();

        List<Object> ops = new ArrayList<>(Arrays.asList(head, displaced1, displaced2));
        List<Object> deferred = PlaybackHooks.trimQueueToSingleHead(ops);
        assertNotNull(deferred);
        PlaybackHooks.pauseDisplacedOperations(deferred);

        assertEquals(0, head.pauseCount);
        assertEquals(1, displaced1.pauseCount);
        assertEquals(1, displaced2.pauseCount);

        // Simulate one displaced item re-queued before afterMethod restores the deferred tail.
        ops.add(displaced1);
        PlaybackHooks.restoreQueueTail(ops, deferred);
        assertEquals(3, ops.size());
        assertTrue(ops.get(0) == head && ops.get(1) == displaced1 && ops.get(2) == displaced2);
    }
}
