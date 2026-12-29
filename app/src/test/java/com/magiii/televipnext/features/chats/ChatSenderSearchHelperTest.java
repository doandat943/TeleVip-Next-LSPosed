package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.telegram.virtuals.messenger.TelegramMessageStore;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatSenderSearchHelperTest {

    @Test
    public void parseNumericSenderIdHandlesUsersChannelsAndInvalidInput() {
        assertEquals(123456L, ChatSenderSearchHelper.parseNumericSenderId("123456"));
        assertEquals(-100987654L, ChatSenderSearchHelper.parseNumericSenderId("  -100987654 "));
        assertEquals(0L, ChatSenderSearchHelper.parseNumericSenderId("0"));
        assertEquals(0L, ChatSenderSearchHelper.parseNumericSenderId(""));
        assertEquals(0L, ChatSenderSearchHelper.parseNumericSenderId(null));
        assertEquals(0L, ChatSenderSearchHelper.parseNumericSenderId("@alice"));
    }

    @Test
    public void filterSendersByQueryMatchesNameAndIdCaseInsensitively() {
        List<TelegramMessageStore.SenderSummary> all = Arrays.asList(
                new TelegramMessageStore.SenderSummary(101L, "Alice Nguyen", 15),
                new TelegramMessageStore.SenderSummary(202L, "Bob Tran", 8),
                new TelegramMessageStore.SenderSummary(-100303L, "Announcements Channel", 3)
        );

        assertEquals(3, ChatSenderSearchHelper.filterSendersByQuery(all, "").size());
        assertEquals(3, ChatSenderSearchHelper.filterSendersByQuery(all, null).size());

        List<TelegramMessageStore.SenderSummary> byName =
                ChatSenderSearchHelper.filterSendersByQuery(all, "ALICE");
        assertEquals(1, byName.size());
        assertEquals(101L, byName.get(0).senderId);

        List<TelegramMessageStore.SenderSummary> byId =
                ChatSenderSearchHelper.filterSendersByQuery(all, "202");
        assertEquals(1, byId.size());
        assertEquals("Bob Tran", byId.get(0).name);

        assertTrue(ChatSenderSearchHelper.filterSendersByQuery(all, "nomatch").isEmpty());
    }

    @Test
    public void formatMediaItemSummaryAndFlagsWork() {
        assertEquals("[Photo] Check this sunset",
                ChatSenderSearchHelper.formatMediaItemSummary("[Photo]", "Check\nthis sunset", 42));
        assertEquals("[File] (#99)",
                ChatSenderSearchHelper.formatMediaItemSummary("[File]", "", 99));
        assertEquals("#7", ChatSenderSearchHelper.formatMediaItemSummary("", "", 7));

        assertEquals(1, ChatSenderSearchHelper.computeSearchFlags(0L));
        assertEquals(3, ChatSenderSearchHelper.computeSearchFlags(456L));
        assertEquals(6, ChatSenderSearchHelper.SenderMediaFilter.values().length);
    }

    @Test
    public void matchesMediaSignalsClassifiesAllSixSenderMediaFiltersAccurately() {
        // Photo -> PHOTOS_VIDEOS only
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.PHOTOS_VIDEOS,
                true, false, false, "", false, false, false, false, false, false));
        assertEquals(false, ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.FILES,
                true, false, false, "", false, false, false, false, false, false));

        // Regular video -> PHOTOS_VIDEOS, not FILES or GIFS
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.PHOTOS_VIDEOS,
                false, false, true, "video/mp4", true, false, false, false, false, false));
        assertEquals(false, ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.GIFS,
                false, false, true, "video/mp4", true, false, false, false, false, false));

        // GIF -> GIFS only (not PHOTOS_VIDEOS or FILES)
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.GIFS,
                false, false, true, "video/mp4", false, true, false, false, false, false));
        assertEquals(false, ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.PHOTOS_VIDEOS,
                false, false, true, "video/mp4", false, true, false, false, false, false));

        // PDF document -> FILES only (stickers excluded)
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.FILES,
                false, false, true, "application/pdf", false, false, false, false, false, false));
        assertEquals(false, ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.FILES,
                false, false, true, "image/webp", false, false, false, false, true, false));

        // Music vs Voice/Round
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.MUSIC,
                false, false, true, "audio/mpeg", false, false, true, false, false, false));
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.VOICE_ROUND,
                false, false, true, "audio/ogg", false, false, false, true, false, false));

        // Links (webpage or raw URL)
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.LINKS,
                false, true, false, "", false, false, false, false, false, false));
        assertTrue(ChatSenderSearchHelper.matchesMediaSignals(
                ChatSenderSearchHelper.SenderMediaFilter.LINKS,
                false, false, false, "", false, false, false, false, false, true));
    }

    @Test
    public void autoListSessionIsOneShotAndNeverFightsManualShowAsChatToggle() {
        ChatSenderSearchHelper.AutoListSession session = new ChatSenderSearchHelper.AutoListSession();
        int gen1 = ChatSenderSearchHelper.beginAutoListSession(session);
        assertEquals(1, gen1);

        // Synthetic calls from our own helper must not cancel the one-shot post-open check
        ChatSenderSearchHelper.recordObservedShowListCall(session, true, true);
        ChatSenderSearchHelper.recordObservedShowListCall(session, false, true);
        assertTrue(ChatSenderSearchHelper.consumeDeferredAutoListCheck(session, gen1));
        // One-shot: second consume for the same generation returns false
        assertFalse(ChatSenderSearchHelper.consumeDeferredAutoListCheck(session, gen1));

        // New sender filter starts a fresh generation; manual "Show as Chat" (false, non-synthetic)
        // immediately cancels pending verification so we never re-open list view against the user.
        int gen2 = ChatSenderSearchHelper.beginAutoListSession(session);
        assertEquals(2, gen2);
        assertFalse(ChatSenderSearchHelper.consumeDeferredAutoListCheck(session, gen1));
        ChatSenderSearchHelper.recordObservedShowListCall(session, false, false);
        assertFalse(ChatSenderSearchHelper.consumeDeferredAutoListCheck(session, gen2));

        // Subsequent sender filter resets userToggledOff cleanly for the new search
        int gen3 = ChatSenderSearchHelper.beginAutoListSession(session);
        assertEquals(3, gen3);
        ChatSenderSearchHelper.recordObservedShowListCall(session, true, false);
        assertTrue(ChatSenderSearchHelper.consumeDeferredAutoListCheck(session, gen3));
    }
}
