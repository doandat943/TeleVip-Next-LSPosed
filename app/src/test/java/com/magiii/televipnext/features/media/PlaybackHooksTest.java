package com.magiii.televipnext.features.media;

import android.media.AudioManager;
import android.view.KeyEvent;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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
        // Custom non-preset value (7s) works and clamps cleanly to 1..60s
        assertEquals(17_000L, PlaybackConfig.adjustSeekTargetMs(10_000L, 20_000L, 7));
        assertEquals(60, PlaybackConfig.sanitizeSkipSeconds(120));
        assertEquals(10, PlaybackConfig.sanitizeSkipSeconds(0));
        // Scrubber jump of 45s -> NOT treated as double-tap, left untouched
        assertEquals(55_000L, PlaybackConfig.adjustSeekTargetMs(10_000L, 55_000L, 3));

        PlaybackConfig.State st = new PlaybackConfig.State();
        assertFalse(st.backgroundVideoPlayback);
        st.enabled = true;
        st.voicePlayOneAtATime = true;
        st.keepVoiceQuietWhileLocked = true;
        st.startVideosMuted = true;
        st.doubleTapSkipSeconds = 5;
        st.defaultVideoSpeedPercent = 150;
        st.defaultVideoQuality = PlaybackConfig.VIDEO_QUALITY_ORIGINAL;
        st.keepVideosMutedOnVolumeKeys = true;
        st.voiceInFullMusicPlayer = true;
        st.sendBestQualityMedia = true;
        st.sendHdPhotos = true;
        st.backgroundVideoPlayback = true;
        PlaybackConfig.State parsed = PlaybackConfig.deserialize(PlaybackConfig.serialize(st));
        assertTrue(parsed.enabled && parsed.voicePlayOneAtATime && parsed.startVideosMuted);
        assertTrue(parsed.keepVideosMutedOnVolumeKeys && parsed.voiceInFullMusicPlayer
                && parsed.sendBestQualityMedia && parsed.sendHdPhotos && parsed.backgroundVideoPlayback);
        assertEquals(5, parsed.doubleTapSkipSeconds);
        assertEquals(150, parsed.defaultVideoSpeedPercent);
        assertEquals(PlaybackConfig.VIDEO_QUALITY_ORIGINAL, parsed.defaultVideoQuality);
        assertEquals("On (11)", PlaybackConfig.formatSummaryLabel(parsed, "On", "Off"));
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

    @Test
    public void backgroundStopRequiresLiveHostActivityAndBoundedLyricsReadHandlesZeroAndOverflow() throws Exception {
        PlaybackConfig.State cfg = new PlaybackConfig.State();
        cfg.enabled = true;
        cfg.backgroundVideoPlayback = true;
        assertTrue(PlaybackHooks.shouldSkipPhotoViewerOnStop(cfg, true, true));
        assertFalse(PlaybackHooks.shouldSkipPhotoViewerOnStop(cfg, true, false));
        assertFalse(PlaybackHooks.shouldSkipPhotoViewerOnStop(cfg, false, true));
        cfg.backgroundVideoPlayback = false;
        assertFalse(PlaybackHooks.shouldSkipPhotoViewerOnStop(cfg, true, true));
        cfg.backgroundVideoPlayback = true;
        cfg.enabled = false;
        assertFalse(PlaybackHooks.shouldSkipPhotoViewerOnStop(cfg, true, true));
        assertFalse(PlaybackHooks.shouldSkipPhotoViewerOnStop(null, true, true));

        assertEquals("hello", LrclibLyricsClient.readUtf8Bounded(
                new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)), 10));
        assertNull(LrclibLyricsClient.readUtf8Bounded(
                new ByteArrayInputStream("too long payload".getBytes(StandardCharsets.UTF_8)), 5));

        InputStream zeroChunkStream = new InputStream() {
            private int step = 0;
            private final byte[] first = "ab".getBytes(StandardCharsets.UTF_8);
            private final byte[] second = "cd".getBytes(StandardCharsets.UTF_8);

            @Override
            public int read() {
                return -1;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (step == 0) {
                    step++;
                    System.arraycopy(first, 0, b, off, first.length);
                    return first.length;
                }
                if (step == 1) {
                    step++;
                    return 0;
                }
                if (step == 2) {
                    step++;
                    System.arraycopy(second, 0, b, off, second.length);
                    return second.length;
                }
                return -1;
            }
        };
        assertEquals("abcd", LrclibLyricsClient.readUtf8Bounded(zeroChunkStream, 16));
    }

    @SuppressWarnings("unused")
    private static final class FakeMergedPriorityQueue {
        Object d; // widened allOperations (ArrayList) or unrelated UI state
        Object g; // checkVisibleStoryRunnable
        Object h; // checkOperationsRunnable

        void checkLoadingOperationInternal() {}
    }

    @SuppressWarnings("unused")
    private static final class FakeMergedQueueRunnable implements Runnable {
        final byte a;
        final FakeMergedPriorityQueue b;

        FakeMergedQueueRunnable(FakeMergedPriorityQueue b, byte a) {
            this.b = b;
            this.a = a;
        }

        @Override
        public void run() {}
    }

    @Test
    public void sequentialQueueBindingHandlesDirectAndR8InlinedMergedRunnables() throws Exception {
        FakeMergedPriorityQueue queue = new FakeMergedPriorityQueue();
        queue.d = new ArrayList<>(Arrays.asList("op1", "op2"));
        FakeMergedQueueRunnable visibleStoryRunner = new FakeMergedQueueRunnable(queue, (byte) 0);
        FakeMergedQueueRunnable checkOpsRunner = new FakeMergedQueueRunnable(queue, (byte) 1);
        queue.g = visibleStoryRunner;
        queue.h = checkOpsRunner;

        PlaybackHooks.SequentialQueueBinding directBinding = new PlaybackHooks.SequentialQueueBinding(
                FakeMergedPriorityQueue.class,
                FakeMergedPriorityQueue.class.getDeclaredMethod("checkLoadingOperationInternal"),
                FakeMergedPriorityQueue.class.getDeclaredField("d"),
                null,
                null);
        assertEquals(queue, directBinding.extractActiveQueue(queue));
        assertNull(directBinding.extractActiveQueue("not-a-queue"));

        PlaybackHooks.SequentialQueueBinding inlinedBinding = new PlaybackHooks.SequentialQueueBinding(
                FakeMergedPriorityQueue.class,
                FakeMergedQueueRunnable.class.getDeclaredMethod("run"),
                FakeMergedPriorityQueue.class.getDeclaredField("d"),
                FakeMergedQueueRunnable.class.getDeclaredField("b"),
                FakeMergedPriorityQueue.class.getDeclaredField("h"));
        // Only checkOperationsRunnable (queue.h) activates sequential trimming; checkVisibleStoryRunnable (queue.g) is ignored
        assertEquals(queue, inlinedBinding.extractActiveQueue(checkOpsRunner));
        assertNull(inlinedBinding.extractActiveQueue(visibleStoryRunner));
        assertNull(inlinedBinding.extractActiveQueue(null));
    }

    @SuppressWarnings("unused")
    private static final class FakeSharedConfig {
        static boolean c1 = false;
        static int other = 0;
    }

    @Test
    public void hdPhotoDefaultRespectsExplicitOverrideAndUpdatesSharedConfigField() {
        PlaybackConfig.State cfg = new PlaybackConfig.State();
        assertFalse(PlaybackHooks.shouldForceHdPhoto(cfg, null));

        cfg.enabled = true;
        cfg.sendHdPhotos = true;
        assertTrue(PlaybackHooks.shouldForceHdPhoto(cfg, null));
        assertFalse(PlaybackHooks.shouldForceHdPhoto(cfg, Boolean.FALSE));
        assertFalse(PlaybackHooks.shouldForceHdPhoto(cfg, Boolean.TRUE));

        cfg.enabled = false;
        assertFalse(PlaybackHooks.shouldForceHdPhoto(cfg, null));

        FakeSharedConfig.c1 = false;
        assertTrue(PlaybackHooks.setSharedConfigPhotoHighQuality(FakeSharedConfig.class, "c1", true));
        assertTrue(FakeSharedConfig.c1);
        assertTrue(PlaybackHooks.setSharedConfigPhotoHighQuality(FakeSharedConfig.class, "c1", false));
        assertFalse(FakeSharedConfig.c1);
        assertFalse(PlaybackHooks.setSharedConfigPhotoHighQuality(FakeSharedConfig.class, "other", true));
        assertFalse(PlaybackHooks.setSharedConfigPhotoHighQuality(FakeSharedConfig.class, "missing", true));
    }

    @Test
    public void nativeDoubleTapDurationAndForwardDrawableAdjustmentHandleOverridesAndClamping() {
        PlaybackConfig.State cfg = new PlaybackConfig.State();
        assertFalse(PlaybackHooks.shouldOverrideNativeDoubleTapDuration(null));
        assertFalse(PlaybackHooks.shouldOverrideNativeDoubleTapDuration(cfg));

        cfg.enabled = true;
        cfg.doubleTapSkipSeconds = PlaybackConfig.DEFAULT_SKIP_SECONDS;
        assertFalse(PlaybackHooks.shouldOverrideNativeDoubleTapDuration(cfg));
        assertEquals(10_000, PlaybackHooks.resolveNativeDoubleTapDurationMs(cfg));

        cfg.doubleTapSkipSeconds = 12;
        assertTrue(PlaybackHooks.shouldOverrideNativeDoubleTapDuration(cfg));
        assertEquals(12_000, PlaybackHooks.resolveNativeDoubleTapDurationMs(cfg));

        cfg.doubleTapSkipSeconds = 120;
        assertEquals(60_000, PlaybackHooks.resolveNativeDoubleTapDurationMs(cfg));
        assertEquals(10_000, PlaybackHooks.resolveNativeDoubleTapDurationMs(null));

        assertEquals(10_000L, PlaybackHooks.adjustForwardDrawableTimeMs(10_000L, 10));
        assertEquals(-10_000L, PlaybackHooks.adjustForwardDrawableTimeMs(-10_000L, 10));
        assertEquals(15_000L, PlaybackHooks.adjustForwardDrawableTimeMs(10_000L, 15));
        assertEquals(-15_000L, PlaybackHooks.adjustForwardDrawableTimeMs(-10_000L, 15));
        assertEquals(20_000L, PlaybackHooks.adjustForwardDrawableTimeMs(20_000L, 15));
        assertEquals(5_000L, PlaybackHooks.adjustForwardDrawableTimeMs(5_000L, 15));
    }

    @Test
    public void suppressVoiceAutoAdvanceCleanupMatchesOnlyVoiceEndWhenEnabled() {
        PlaybackConfig.State cfg = new PlaybackConfig.State();
        assertFalse(PlaybackHooks.shouldSuppressVoiceAutoAdvanceCleanup(null, true, true));
        assertFalse(PlaybackHooks.shouldSuppressVoiceAutoAdvanceCleanup(cfg, true, true));

        cfg.enabled = true;
        assertFalse(PlaybackHooks.shouldSuppressVoiceAutoAdvanceCleanup(cfg, true, true));

        cfg.voicePlayOneAtATime = true;
        assertTrue(PlaybackHooks.shouldSuppressVoiceAutoAdvanceCleanup(cfg, true, true));
        assertFalse(PlaybackHooks.shouldSuppressVoiceAutoAdvanceCleanup(cfg, false, true));
        assertFalse(PlaybackHooks.shouldSuppressVoiceAutoAdvanceCleanup(cfg, true, false));

        cfg.enabled = false;
        assertFalse(PlaybackHooks.shouldSuppressVoiceAutoAdvanceCleanup(cfg, true, true));
    }

    @Test
    public void defaultVideoSpeedFormattingParsingAndEligibilityGuards() {
        assertEquals(100, PlaybackConfig.sanitizeVideoSpeedPercent(0));
        assertEquals(100, PlaybackConfig.sanitizeVideoSpeedPercent(-50));
        assertEquals(25, PlaybackConfig.sanitizeVideoSpeedPercent(10));
        assertEquals(300, PlaybackConfig.sanitizeVideoSpeedPercent(999));
        assertEquals(1.5f, PlaybackConfig.videoSpeedFactor(150), 0.0001f);

        assertEquals("1x", PlaybackConfig.formatSpeedPercent(100));
        assertEquals("2x", PlaybackConfig.formatSpeedPercent(200));
        assertEquals("1.5x", PlaybackConfig.formatSpeedPercent(150));
        assertEquals("1.25x", PlaybackConfig.formatSpeedPercent(125));
        assertEquals("0.5x", PlaybackConfig.formatSpeedPercent(50));
        assertEquals("1.25", PlaybackConfig.formatSpeedEditText(125));
        assertEquals("1", PlaybackConfig.formatSpeedEditText(100));

        assertEquals(Integer.valueOf(150), PlaybackConfig.parseSpeedInputToPercent("1.5"));
        assertEquals(Integer.valueOf(150), PlaybackConfig.parseSpeedInputToPercent("1,5x"));
        assertEquals(Integer.valueOf(175), PlaybackConfig.parseSpeedInputToPercent("1.75X"));
        assertEquals(Integer.valueOf(125), PlaybackConfig.parseSpeedInputToPercent("125%"));
        assertEquals(Integer.valueOf(300), PlaybackConfig.parseSpeedInputToPercent("5.0"));
        assertEquals(Integer.valueOf(25), PlaybackConfig.parseSpeedInputToPercent("0.1"));
        assertNull(PlaybackConfig.parseSpeedInputToPercent(""));
        assertNull(PlaybackConfig.parseSpeedInputToPercent("0"));
        assertNull(PlaybackConfig.parseSpeedInputToPercent("-1.5"));
        assertNull(PlaybackConfig.parseSpeedInputToPercent("abc"));

        PlaybackConfig.State cfg = new PlaybackConfig.State();
        assertFalse(PlaybackHooks.shouldApplyDefaultVideoSpeed(null, 1.0f));
        assertFalse(PlaybackHooks.shouldApplyDefaultVideoSpeed(cfg, 1.0f));

        cfg.enabled = true;
        assertFalse(PlaybackHooks.shouldApplyDefaultVideoSpeed(cfg, 1.0f));

        cfg.defaultVideoSpeedPercent = 150;
        assertTrue(PlaybackHooks.shouldApplyDefaultVideoSpeed(cfg, 1.0f));
        // Respect explicit per-video speed saved by Telegram
        assertFalse(PlaybackHooks.shouldApplyDefaultVideoSpeed(cfg, 2.0f));
        assertFalse(PlaybackHooks.shouldApplyDefaultVideoSpeed(cfg, 0.75f));

        cfg.enabled = false;
        assertFalse(PlaybackHooks.shouldApplyDefaultVideoSpeed(cfg, 1.0f));
    }

    @Test
    public void defaultVideoQualitySanitizationSerializationAndSelection() {
        assertEquals(PlaybackConfig.VIDEO_QUALITY_AUTO, PlaybackConfig.sanitizeVideoQuality(-1));
        assertEquals(PlaybackConfig.VIDEO_QUALITY_AUTO, PlaybackConfig.sanitizeVideoQuality(0));
        assertEquals(PlaybackConfig.VIDEO_QUALITY_HIGHEST, PlaybackConfig.sanitizeVideoQuality(1));
        assertEquals(PlaybackConfig.VIDEO_QUALITY_ORIGINAL, PlaybackConfig.sanitizeVideoQuality(2));
        assertEquals(PlaybackConfig.VIDEO_QUALITY_AUTO, PlaybackConfig.sanitizeVideoQuality(99));

        PlaybackConfig.State def = PlaybackConfig.deserialize("{}");
        assertEquals(PlaybackConfig.VIDEO_QUALITY_AUTO, def.defaultVideoQuality);
        assertEquals(0, def.activeFeatureCount());

        PlaybackConfig.State invalid = PlaybackConfig.deserialize("{\"enabled\":true,\"defaultVideoQuality\":42}");
        assertEquals(PlaybackConfig.VIDEO_QUALITY_AUTO, invalid.defaultVideoQuality);
        assertEquals(0, invalid.activeFeatureCount());

        PlaybackConfig.State high = new PlaybackConfig.State();
        high.enabled = true;
        high.defaultVideoQuality = PlaybackConfig.VIDEO_QUALITY_HIGHEST;
        PlaybackConfig.State highParsed = PlaybackConfig.deserialize(PlaybackConfig.serialize(high));
        assertEquals(PlaybackConfig.VIDEO_QUALITY_HIGHEST, highParsed.defaultVideoQuality);
        assertEquals(1, highParsed.activeFeatureCount());
        assertEquals(PlaybackConfig.VIDEO_QUALITY_HIGHEST, highParsed.copy().defaultVideoQuality);

        PlaybackConfig.State cfg = new PlaybackConfig.State();
        assertFalse(PlaybackHooks.isDefaultVideoQualityActive(null));
        assertFalse(PlaybackHooks.isDefaultVideoQualityActive(cfg));
        cfg.enabled = true;
        assertFalse(PlaybackHooks.isDefaultVideoQualityActive(cfg));
        cfg.defaultVideoQuality = PlaybackConfig.VIDEO_QUALITY_HIGHEST;
        assertTrue(PlaybackHooks.isDefaultVideoQualityActive(cfg));
        cfg.defaultVideoQuality = PlaybackConfig.VIDEO_QUALITY_ORIGINAL;
        assertTrue(PlaybackHooks.isDefaultVideoQualityActive(cfg));
        cfg.defaultVideoQuality = 99;
        assertFalse(PlaybackHooks.isDefaultVideoQualityActive(cfg));
        cfg.defaultVideoQuality = PlaybackConfig.VIDEO_QUALITY_ORIGINAL;
        cfg.enabled = false;
        assertFalse(PlaybackHooks.isDefaultVideoQualityActive(cfg));

        boolean[] originals = {false, false, true};
        int[] widths = {640, 1920, 1280};
        int[] heights = {360, 1080, 720};

        // Auto / invalid returns -1
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_AUTO, originals, widths, heights));
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(99, originals, widths, heights));

        // Highest picks largest pixel area
        assertEquals(1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST, originals, widths, heights));

        // Highest breaks area ties in favor of original == true
        assertEquals(1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST,
                new boolean[]{false, true},
                new int[]{1920, 1920},
                new int[]{1080, 1080}));
        assertEquals(0, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST,
                new boolean[]{true, false},
                new int[]{1920, 1920},
                new int[]{1080, 1080}));

        // Original prefers original == true even if another stream has larger area
        assertEquals(2, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_ORIGINAL, originals, widths, heights));

        // Original breaks ties among multiple original == true entries by largest pixel area
        assertEquals(2, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_ORIGINAL,
                new boolean[]{true, false, true},
                new int[]{1280, 3840, 1920},
                new int[]{720, 2160, 1080}));

        // Original falls back to highest pixel area when no item is marked original
        assertEquals(1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_ORIGINAL,
                new boolean[]{false, false, false},
                new int[]{640, 1920, 1280},
                new int[]{360, 1080, 720}));

        // Large resolutions avoid 32-bit int overflow and negative dimensions clamp to 0
        assertEquals(1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST,
                new boolean[]{false, false, false},
                new int[]{50000, 60000, -100000},
                new int[]{50000, 60000, -100000}));

        // Null / empty / mismatched arrays return -1
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST, null, widths, heights));
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST, originals, null, heights));
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST, originals, widths, null));
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST, new boolean[0], new int[0], new int[0]));
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_HIGHEST, new boolean[]{false}, widths, heights));
        assertEquals(-1, PlaybackHooks.selectDefaultQualityIndex(
                PlaybackConfig.VIDEO_QUALITY_ORIGINAL, originals, new int[]{100}, heights));
    }
}
