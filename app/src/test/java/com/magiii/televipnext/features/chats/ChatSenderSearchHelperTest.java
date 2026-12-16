package com.magiii.televipnext.features.chats;

import com.magiii.televipnext.telegram.virtuals.messenger.TelegramMessageStore;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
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
}
