package com.magiii.televipnext.features.media;

import android.media.AudioManager;
import android.view.KeyEvent;

import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxConfig;
import com.magiii.televipnext.features.ui.chatlist.StyledTextNormalizer;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PlaybackAndChatListUxTest {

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

        java.util.List<LrclibLyricsClient.LrcLine> lines = LrclibLyricsClient.parseSyncedLines(res.syncedLyrics);
        assertEquals(2, lines.size());
        assertEquals(12340L, lines.get(0).timeMs);
        assertEquals(0, LrclibLyricsClient.findActiveLineIndex(lines, 13000L));
        assertEquals(1, LrclibLyricsClient.findActiveLineIndex(lines, 16000L));
        assertEquals(-1, LrclibLyricsClient.findActiveLineIndex(lines, 5000L));
    }

    @Test
    public void chatListUxHeaderTitleAndConfigRoundTrip() {
        ChatListUxConfig.State st = new ChatListUxConfig.State();
        assertFalse(ChatListUxConfig.hasCustomHeaderTitle(st));
        st.enabled = true;
        assertFalse(ChatListUxConfig.hasCustomHeaderTitle(st));
        st.customTitle = "My TeleVip";
        st.titleEmoji = "⚡";
        assertTrue(ChatListUxConfig.hasCustomHeaderTitle(st));
        assertEquals("My TeleVip ⚡", ChatListUxConfig.formatCustomChatListTitle(st, "Telegram"));

        ChatListUxConfig.State emojiOnly = new ChatListUxConfig.State();
        emojiOnly.enabled = true;
        emojiOnly.titleEmoji = "✨";
        assertTrue(ChatListUxConfig.hasCustomHeaderTitle(emojiOnly));
        assertEquals("Telegram ✨", ChatListUxConfig.formatCustomChatListTitle(emojiOnly, "Telegram"));

        ChatListUxConfig.State disabled = st.copy();
        disabled.enabled = false;
        assertFalse(ChatListUxConfig.hasCustomHeaderTitle(disabled));
        assertEquals("Telegram", ChatListUxConfig.formatCustomChatListTitle(disabled, "Telegram"));

        assertTrue(ChatListUxConfig.isTransientHeaderTitle("Connecting..."));
        assertTrue(ChatListUxConfig.isTransientHeaderTitle("Waiting for network..."));
        assertTrue(ChatListUxConfig.isTransientHeaderTitle("Uploading\u2026"));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle("Telegram"));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle("My TeleVip ⚡"));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle(""));
        assertFalse(ChatListUxConfig.isTransientHeaderTitle(null));

        st.disablePullToArchive = true;
        st.hideContactsOnTelegram = true;
        st.quietContactsNag = true;
        st.findStyledUnicodeNames = true;
        st.chatPreviewActionButtons = true;
        st.pinUnreadChatsOnTop = true;
        ChatListUxConfig.State restoredUx = ChatListUxConfig.deserialize(ChatListUxConfig.serialize(st));
        assertTrue(restoredUx.disablePullToArchive);
        assertTrue(restoredUx.hideContactsOnTelegram);
        assertTrue(restoredUx.quietContactsNag);
        assertTrue(restoredUx.findStyledUnicodeNames);
        assertTrue(restoredUx.chatPreviewActionButtons);
        assertTrue(restoredUx.pinUnreadChatsOnTop);
    }

    @Test
    public void styledTextNormalizerFoldsMathCircledAndFullwidthLetters() {
        assertEquals("Alex Star", StyledTextNormalizer.foldStyledLetters("\uD835\uDC00\uD835\uDC25\uD835\uDC1E\uD835\uDC31 \uD835\uDCAE\uD835\uDCC9\uD835\uDCB6\uD835\uDCC7"));
        assertEquals("Chat 2026", StyledTextNormalizer.foldStyledLetters("\u24B8\u24D7\u24D0\u24E3 \uFF12\uFF10\uFF12\uFF16"));
        assertEquals("HELLO", StyledTextNormalizer.foldStyledLetters("\uFF28\uFF25\uFF2C\uFF2C\uFF2F"));

        BottomBarTabsConfig.Config compact = new BottomBarTabsConfig.Config(0, 0, false, false, true, true);
        assertTrue(compact.isCustomized());
        assertTrue(compact.compactBottomBar);
        assertTrue(compact.swipeSideMenu);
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
}
