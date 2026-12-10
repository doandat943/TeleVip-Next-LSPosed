package com.magiii.televipnext.features.media;

import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.LocalPeerAliasStore;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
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
        st.enabled = true;
        st.voicePlayOneAtATime = true;
        st.keepVoiceQuietWhileLocked = true;
        st.startVideosMuted = true;
        st.doubleTapSkipSeconds = 5;
        st.holdAutoDownloadOnDataSaver = true;
        PlaybackConfig.State parsed = PlaybackConfig.deserialize(PlaybackConfig.serialize(st));
        assertTrue(parsed.enabled && parsed.voicePlayOneAtATime && parsed.startVideosMuted);
        assertEquals(5, parsed.doubleTapSkipSeconds);
        assertEquals("On (6/6)", PlaybackConfig.formatSummaryLabel(parsed, "On", "Off"));
    }

    @Test
    public void lrclibParsesSyncedAndPlainLyrics() {
        String sample = "[{\"trackName\":\"Test Song\",\"artistName\":\"Demo\",\"plainLyrics\":\"\",\"syncedLyrics\":\"[00:12.34] Hello world\\n[00:15.00] Second line\"}]";
        LrclibLyricsClient.LyricsResult res = LrclibLyricsClient.parseSearchResponse(sample);
        assertNotNull(res);
        assertTrue(res.hasLyrics());
        assertEquals("Hello world\nSecond line", res.getBestDisplayText());
    }

    @Test
    public void chatListUxTitleDialogIdAndLocalAliases() {
        ChatListUxConfig.State st = new ChatListUxConfig.State();
        st.enabled = true;
        st.customTitle = "My TeleVip";
        st.titleEmoji = "⚡";
        assertEquals("My TeleVip ⚡", ChatListUxConfig.formatCustomChatListTitle(st, "Telegram"));

        assertEquals(123456L, ChatListUxConfig.parseOpenByDialogId("123456"));
        assertEquals(-1234567890L, ChatListUxConfig.parseOpenByDialogId("-1001234567890"));
        assertEquals(-98765L, ChatListUxConfig.parseOpenByDialogId("-98765"));
        assertEquals(0L, ChatListUxConfig.parseOpenByDialogId("invalid"));

        LocalPeerAliasStore.State a = new LocalPeerAliasStore.State();
        a.aliases.put(555L, "Boss");
        a.aliases.put(-100999L, "Work Group");
        LocalPeerAliasStore.State restored = LocalPeerAliasStore.deserialize(LocalPeerAliasStore.serialize(a));
        assertEquals("Boss", restored.aliases.get(555L));
        assertEquals("Work Group", restored.aliases.get(-100999L));
    }
}
