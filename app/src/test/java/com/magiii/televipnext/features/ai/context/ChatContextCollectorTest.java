package com.magiii.televipnext.features.ai.context;

import com.magiii.televipnext.telegram.virtuals.messenger.TelegramMessageStore;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatContextCollectorTest {

    @Test
    public void formatTranscript_formatsChronologicallyWithMsgIdCitations() {
        List<ChatContextCollector.ChatEntry> entries = Arrays.asList(
                new ChatContextCollector.ChatEntry(101, 0L, "Alice", "Let's ship v2 on Friday"),
                new ChatContextCollector.ChatEntry(102, 0L, "Bob", "Sounds good!\nI'll handle QA."),
                new ChatContextCollector.ChatEntry(103, 0L, "", "   ")
        );
        ChatContextCollector.CollectedBatch batch = ChatContextCollector.formatTranscript(entries, 10_000);
        assertEquals(2, batch.entries.size());
        assertTrue(batch.formattedTranscript.contains("[#101] Alice: Let's ship v2 on Friday"));
        assertTrue(batch.formattedTranscript.contains("[#102] Bob: Sounds good! I'll handle QA."));
        assertFalse(batch.formattedTranscript.contains("[#103]"));
    }

    @Test
    public void formatTranscript_dropsOldestMessagesWhenExceedingCharBudget() {
        List<ChatContextCollector.ChatEntry> entries = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            entries.add(new ChatContextCollector.ChatEntry(
                    i, 0L, "User" + i, "Message payload content number " + i + " padding text here"));
        }
        ChatContextCollector.CollectedBatch batch = ChatContextCollector.formatTranscript(entries, 600);
        assertTrue(batch.entries.size() < entries.size());
        assertTrue(batch.formattedTranscript.length() <= 600);
        assertTrue("Newest message must be retained", batch.formattedTranscript.contains("[#50]"));
        assertFalse("Oldest message should be trimmed", batch.formattedTranscript.contains("[#1] "));
    }

    @Test
    public void buildCatchupPrompts_includeCitationInstructionAndNonceWrapping() {
        String sys = ChatContextCollector.buildCatchupSystemPrompt(ChatContextCollector.STYLE_BRIEF, "Vietnamese");
        assertTrue(sys.contains("Vietnamese"));
        assertTrue(sys.contains("[#12345]"));

        String usr = ChatContextCollector.buildCatchupUserPrompt("[#10] Alice: hello", "Any deadlines?");
        assertTrue(usr.contains("Focus question: Any deadlines?"));
        assertTrue(usr.contains("<msg_data_"));
        assertTrue(usr.contains("[#10] Alice: hello"));
    }

    @Test
    public void formatTranscript_keepsEntriesAlignedWhenEmptyMessagesSkipped() {
        List<ChatContextCollector.ChatEntry> entries = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            entries.add(new ChatContextCollector.ChatEntry(i * 2 - 1, 0L, "Empty", "   "));
            entries.add(new ChatContextCollector.ChatEntry(
                    i * 2, 0L, "User" + i,
                    "Long valid payload number " + i + " with extra filler characters to exceed budget cleanly"));
        }
        ChatContextCollector.CollectedBatch batch = ChatContextCollector.formatTranscript(entries, 550);
        assertTrue(batch.entries.size() < 15);
        assertFalse(batch.entries.isEmpty());
        for (ChatContextCollector.ChatEntry kept : batch.entries) {
            assertFalse("Kept entries must never include skipped empty messages", kept.text.trim().isEmpty());
            assertTrue("Formatted transcript must include kept msgId #" + kept.msgId,
                    batch.formattedTranscript.contains("[#" + kept.msgId + "]"));
        }
        assertEquals(30, batch.entries.get(batch.entries.size() - 1).msgId);
    }

    @Test
    public void filterAndLimitEntries_filtersBySenderIdAndAppliesTailLimit() {
        List<ChatContextCollector.ChatEntry> raw = new ArrayList<>();
        raw.add(new ChatContextCollector.ChatEntry(1, 101L, "Alice", "one"));
        raw.add(new ChatContextCollector.ChatEntry(2, 202L, "Bob", "two"));
        raw.add(new ChatContextCollector.ChatEntry(3, 101L, "Alice", "three"));
        raw.add(new ChatContextCollector.ChatEntry(4, 101L, "Alice", "four"));
        raw.add(new ChatContextCollector.ChatEntry(5, 101L, "Alice", "five"));

        // 0L keeps all senders, preserving tail `limit` entries
        List<ChatContextCollector.ChatEntry> allLast2 = ChatContextCollector.filterAndLimitEntries(raw, 0L, 2);
        assertEquals(2, allLast2.size());
        assertEquals(4, allLast2.get(0).msgId);
        assertEquals(5, allLast2.get(1).msgId);

        // Sender filter keeps only sender 101L and truncates to last 2
        List<ChatContextCollector.ChatEntry> aliceLast2 = ChatContextCollector.filterAndLimitEntries(raw, 101L, 2);
        assertEquals(2, aliceLast2.size());
        assertEquals(4, aliceLast2.get(0).msgId);
        assertEquals(101L, aliceLast2.get(0).senderId);
        assertEquals(5, aliceLast2.get(1).msgId);

        // Edge cases
        assertTrue(ChatContextCollector.filterAndLimitEntries(null, 0L, 5).isEmpty());
        assertTrue(ChatContextCollector.filterAndLimitEntries(raw, 0L, 0).isEmpty());
        assertTrue(ChatContextCollector.filterAndLimitEntries(raw, 999L, 5).isEmpty());
    }

    @Test
    public void summarizeSendersAndParseClampedCountWorkCleanly() {
        List<ChatContextCollector.ChatEntry> entries = Arrays.asList(
                new ChatContextCollector.ChatEntry(1, 101L, "Alice", "hi"),
                new ChatContextCollector.ChatEntry(2, 202L, "Bob", "hey"),
                new ChatContextCollector.ChatEntry(3, 101L, "Alice Updated", "yo"),
                new ChatContextCollector.ChatEntry(4, 303L, "Charlie", "ok"),
                new ChatContextCollector.ChatEntry(5, 0L, "Channel", "ignored zero"),
                new ChatContextCollector.ChatEntry(6, 101L, "Alice Updated", "three"),
                new ChatContextCollector.ChatEntry(7, 202L, "Bob", "two")
        );
        List<TelegramMessageStore.SenderSummary> top2 = ChatContextCollector.summarizeSenders(entries, 2);
        assertEquals(2, top2.size());
        assertEquals(101L, top2.get(0).senderId);
        assertEquals("Alice Updated", top2.get(0).name);
        assertEquals(3, top2.get(0).messageCount);
        assertEquals(202L, top2.get(1).senderId);
        assertEquals(2, top2.get(1).messageCount);

        assertEquals(75, ChatContextCollector.parseClampedMessageCount("75", 1, 500, 20));
        assertEquals(1, ChatContextCollector.parseClampedMessageCount("0", 1, 500, 20));
        assertEquals(500, ChatContextCollector.parseClampedMessageCount("9999", 1, 500, 20));
        assertEquals(20, ChatContextCollector.parseClampedMessageCount("abc", 1, 500, 20));
        assertEquals(20, ChatContextCollector.parseClampedMessageCount("   ", 1, 500, 20));
    }

    @Test
    public void formatTranscript_unlimitedModeRetainsAllMessagesPastEightThousandChars() {
        List<ChatContextCollector.ChatEntry> entries = new ArrayList<>();
        String body = "Payload segment repeating cleanly to exceed the legacy 8000 character cap with plenty of margin.";
        for (int i = 1; i <= 220; i++) {
            entries.add(new ChatContextCollector.ChatEntry(i, 0L, "User" + i, i + " " + body));
        }
        ChatContextCollector.CollectedBatch batch =
                ChatContextCollector.formatTranscript(entries, ChatContextCollector.UNLIMITED_MAX_CHARS);
        assertEquals(220, batch.entries.size());
        assertTrue(batch.formattedTranscript.length() > 20_000);
        assertTrue(batch.formattedTranscript.contains("[#1] User1:"));
        assertTrue(batch.formattedTranscript.contains("[#220] User220:"));
    }
}
