package com.magiii.televipnext.features.messages.confirm;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ConfirmSendingConfigTest {

    @Test
    public void classifyDocumentKindHandlesPriorityAndExclusions() {
        // Custom emoji are always excluded even if sticker/animated flags are set
        assertEquals(ConfirmSendingConfig.KIND_NONE,
                ConfirmSendingConfig.classifyDocumentKind(true, true, false, false, true, false));

        // Animated stickers must classify as STICKER, never GIF
        assertEquals(ConfirmSendingConfig.KIND_STICKER,
                ConfirmSendingConfig.classifyDocumentKind(false, true, false, false, true, false));

        // Plain sticker
        assertEquals(ConfirmSendingConfig.KIND_STICKER,
                ConfirmSendingConfig.classifyDocumentKind(false, true, false, false, false, false));

        // Round video message ALWAYS classifies as ROUND_VIDEO even with VideoEditedInfo present
        assertEquals(ConfirmSendingConfig.KIND_ROUND_VIDEO,
                ConfirmSendingConfig.classifyDocumentKind(false, false, true, false, false, true));

        // Voice message
        assertEquals(ConfirmSendingConfig.KIND_VOICE,
                ConfirmSendingConfig.classifyDocumentKind(false, false, false, true, false, false));

        // Saved / inline / Gboard GIF (no VideoEditedInfo)
        assertEquals(ConfirmSendingConfig.KIND_GIF,
                ConfirmSendingConfig.classifyDocumentKind(false, false, false, false, true, false));

        // Intentional muted video sent as GIF from Gallery (VideoEditedInfo != null) -> excluded
        assertEquals(ConfirmSendingConfig.KIND_NONE,
                ConfirmSendingConfig.classifyDocumentKind(false, false, false, false, true, true));

        // Regular gallery video / music / document -> KIND_NONE
        assertEquals(ConfirmSendingConfig.KIND_NONE,
                ConfirmSendingConfig.classifyDocumentKind(false, false, false, false, false, true));
    }

    @Test
    public void configRespectsMasterAndPerActionToggles() {
        ConfirmSendingConfig.Config disabled = new ConfirmSendingConfig.Config(
                false, true, true, true, true, true, true, true);
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_STICKER));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_GIF));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_VOICE));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_ROUND_VIDEO));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_CALL_VOICE));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_CALL_VIDEO));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_PAID_REACTION));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_REACTION));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_BOT_COMMAND));
        assertFalse(disabled.isKindEnabled(ConfirmSendingConfig.KIND_NONE));

        ConfirmSendingConfig.Config partial = new ConfirmSendingConfig.Config(
                true, true, false, true, false, true, false, true);
        assertTrue(partial.isKindEnabled(ConfirmSendingConfig.KIND_STICKER));
        assertFalse(partial.isKindEnabled(ConfirmSendingConfig.KIND_GIF));
        assertTrue(partial.isKindEnabled(ConfirmSendingConfig.KIND_VOICE));
        assertFalse(partial.isKindEnabled(ConfirmSendingConfig.KIND_ROUND_VIDEO));
        assertTrue(partial.isKindEnabled(ConfirmSendingConfig.KIND_CALL_VOICE));
        assertTrue(partial.isKindEnabled(ConfirmSendingConfig.KIND_CALL_VIDEO));
        assertFalse(partial.isKindEnabled(ConfirmSendingConfig.KIND_PAID_REACTION));
        assertFalse(partial.isKindEnabled(ConfirmSendingConfig.KIND_REACTION));
        assertTrue(partial.isKindEnabled(ConfirmSendingConfig.KIND_BOT_COMMAND));
        assertFalse(partial.isKindEnabled(ConfirmSendingConfig.KIND_NONE));
        assertEquals(4, partial.enabledTypeCount());
        ConfirmSendingConfig.Config reactionOnly = new ConfirmSendingConfig.Config(
                true, false, false, false, false, false, true, false);
        assertTrue(reactionOnly.isKindEnabled(ConfirmSendingConfig.KIND_PAID_REACTION));
        assertTrue(reactionOnly.isKindEnabled(ConfirmSendingConfig.KIND_REACTION));
        assertFalse(reactionOnly.isKindEnabled(ConfirmSendingConfig.KIND_BOT_COMMAND));
    }

    @Test
    public void summaryLabelFormatsOffOnAndFraction() {
        assertEquals("Off", ConfirmSendingConfig.formatSummaryLabel(null, "On", "Off"));

        ConfirmSendingConfig.Config off = new ConfirmSendingConfig.Config(
                false, true, true, true, true, true, true, true);
        assertEquals("Off", ConfirmSendingConfig.formatSummaryLabel(off, "On", "Off"));

        ConfirmSendingConfig.Config noneSelected = new ConfirmSendingConfig.Config(
                true, false, false, false, false, false, false, false);
        assertEquals("Off", ConfirmSendingConfig.formatSummaryLabel(noneSelected, "On", "Off"));

        ConfirmSendingConfig.Config allSelected = new ConfirmSendingConfig.Config(
                true, true, true, true, true, true, true, true);
        assertEquals("On", ConfirmSendingConfig.formatSummaryLabel(allSelected, "On", "Off"));

        ConfirmSendingConfig.Config partial = new ConfirmSendingConfig.Config(
                true, true, true, false, false, true, true, false);
        assertEquals("4/7", ConfirmSendingConfig.formatSummaryLabel(partial, "On", "Off"));
    }

    @Test
    public void durationFormatsSubSecondMinuteAndHourCleanly() {
        assertEquals("", ConfirmSendingConfig.formatDuration(0d));
        assertEquals("", ConfirmSendingConfig.formatDuration(-5d));
        assertEquals("", ConfirmSendingConfig.formatDuration(Double.NaN));
        assertEquals("", ConfirmSendingConfig.formatDuration(Double.POSITIVE_INFINITY));
        assertEquals("0:01", ConfirmSendingConfig.formatDuration(0.3d));
        assertEquals("0:14", ConfirmSendingConfig.formatDuration(14.2d));
        assertEquals("1:05", ConfirmSendingConfig.formatDuration(65.0d));
        assertEquals("1:01:01", ConfirmSendingConfig.formatDuration(3661.0d));
    }

    @Test
    public void calleeNameAndPromptsHandlePercentRecipientAndDuration() {
        assertEquals("Alice Smith", ConfirmSendingConfig.formatCalleeName(" Alice ", " Smith ", "alice"));
        assertEquals("Alice", ConfirmSendingConfig.formatCalleeName("Alice", "", "alice"));
        assertEquals("Smith", ConfirmSendingConfig.formatCalleeName(null, "Smith", "alice"));
        assertEquals("@alice", ConfirmSendingConfig.formatCalleeName("", null, "alice"));
        assertEquals("@alice", ConfirmSendingConfig.formatCalleeName(null, null, "@alice"));
        assertEquals("", ConfirmSendingConfig.formatCalleeName(" ", " ", " "));

        // Literal % in display name must not crash formatting
        assertEquals("Start a voice call with 100% Real?",
                ConfirmSendingConfig.formatCallPromptMessage(
                        "Start a voice call with %s?",
                        "Start this voice call?",
                        "100% Real"));

        // Blank callee name falls back cleanly
        assertEquals("Start this video call?",
                ConfirmSendingConfig.formatCallPromptMessage(
                        "Start a video call with %s?",
                        "Start this video call?",
                        "  "));

        // Send prompt with recipient + duration
        assertEquals("Send this voice message to Team 100%?\nDuration: 0:14",
                ConfirmSendingConfig.formatSendPromptMessage(
                        "Send this voice message to %s?",
                        "Send this voice message?",
                        "Team 100%",
                        "Duration: %s",
                        "0:14"));

        // Send prompt with duration only (unresolved recipient)
        assertEquals("Send this video message?\nDuration: 0:08",
                ConfirmSendingConfig.formatSendPromptMessage(
                        "Send this video message to %s?",
                        "Send this video message?",
                        "",
                        "Duration: %s",
                        "0:08"));

        // Send prompt with recipient only (sticker / GIF)
        assertEquals("Send this sticker to Saved Messages?",
                ConfirmSendingConfig.formatSendPromptMessage(
                        "Send this sticker to %s?",
                        "Send this sticker?",
                        "Saved Messages",
                        "Duration: %s",
                        ""));

        // Paid Star reaction prompt preserves literal % in channel titles and clamps min count
        assertEquals("Send 50 Star(s) reaction to 100% Channel?",
                ConfirmSendingConfig.formatPaidReactionPromptMessage(
                        "Send %d Star(s) reaction to %s?",
                        "Send %d Star(s) reaction?",
                        50,
                        "100% Channel"));
        assertEquals("Send 1 Star(s) reaction?",
                ConfirmSendingConfig.formatPaidReactionPromptMessage(
                        "Send %d Star(s) reaction to %s?",
                        "Send %d Star(s) reaction?",
                        0,
                        "   "));

        // Reaction prompt handles emoji prefix, recipient with %, and custom emoji (no emojicon)
        assertEquals("❤️ Send this reaction to 100% Group?",
                ConfirmSendingConfig.formatReactionPromptMessage(
                        "Send this reaction to %s?",
                        "Send this reaction?",
                        "❤️",
                        "100% Group"));
        assertEquals("Send this reaction?",
                ConfirmSendingConfig.formatReactionPromptMessage(
                        "Send this reaction to %s?",
                        "Send this reaction?",
                        "",
                        "   "));
    }

    @Test
    public void isSafeCacheTempFileOnlyAllowsFilesStrictlyInsideAppCacheDirs() {
        String intCache = "/data/user/0/org.telegram.messenger/cache";
        String extCache = "/storage/emulated/0/Android/data/org.telegram.messenger/cache";

        assertTrue(ConfirmSendingConfig.isSafeCacheTempFile(
                intCache + "/audio_123.ogg", intCache, extCache));
        assertTrue(ConfirmSendingConfig.isSafeCacheTempFile(
                extCache + "/video_456.mp4", intCache, extCache));

        // Rejects directory itself, sibling prefix collisions, gallery files, and path traversal
        assertFalse(ConfirmSendingConfig.isSafeCacheTempFile(intCache, intCache, extCache));
        assertFalse(ConfirmSendingConfig.isSafeCacheTempFile(intCache + "_other/a.ogg", intCache, extCache));
        assertFalse(ConfirmSendingConfig.isSafeCacheTempFile("/storage/emulated/0/DCIM/a.mp4", intCache, extCache));
        assertFalse(ConfirmSendingConfig.isSafeCacheTempFile(intCache + "/../files/secret.ogg", intCache, extCache));
        assertFalse(ConfirmSendingConfig.isSafeCacheTempFile("", intCache, extCache));
        assertFalse(ConfirmSendingConfig.isSafeCacheTempFile(null, intCache, extCache));
    }

    @SuppressWarnings("unused")
    private static final class FakeVisibleReaction {
        String emojicon;
        long documentId;

        FakeVisibleReaction(String emojicon, long documentId) {
            this.emojicon = emojicon;
            this.documentId = documentId;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeReactionEmoji {
        final String emoticon;
        FakeReactionEmoji(String emoticon) { this.emoticon = emoticon; }
    }

    @SuppressWarnings("unused")
    private static final class FakeReactionCustomEmoji {
        final long document_id;
        FakeReactionCustomEmoji(long documentId) { this.document_id = documentId; }
    }

    @SuppressWarnings("unused")
    private static final class FakeReactionCount {
        int flags;
        boolean chosen;
        Object reaction;

        FakeReactionCount(boolean chosen, int flags, Object reaction) {
            this.chosen = chosen;
            this.flags = flags;
            this.reaction = reaction;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeMessageReactions {
        final List<Object> results;
        FakeMessageReactions(List<Object> results) { this.results = results; }
    }

    @SuppressWarnings("unused")
    private static final class FakeMessageOwner {
        FakeMessageReactions reactions;
    }

    @SuppressWarnings("unused")
    private static final class FakeStoryItem {
        Object sent_reaction;
    }

    @Test
    public void consumeBypassIsOneShotAndReactionChosenDetectionHandlesEmojiAndCustomEmoji() {
        Object token = new Object();
        ConfirmSendingHooks.markBypass(token);
        assertTrue(ConfirmSendingHooks.consumeBypass(token));
        assertFalse(ConfirmSendingHooks.consumeBypass(token));
        assertFalse(ConfirmSendingHooks.consumeBypass(null));

        FakeMessageOwner owner = new FakeMessageOwner();
        owner.reactions = new FakeMessageReactions(Arrays.asList(
                new FakeReactionCount(true, 1, new FakeReactionEmoji("👍")),
                new FakeReactionCount(false, 0, new FakeReactionEmoji("🔥")),
                new FakeReactionCount(false, 1, new FakeReactionCustomEmoji(987654321L))));

        assertTrue(ConfirmSendingHooks.isReactionAlreadyChosenOnMessage(
                owner, new FakeVisibleReaction("👍", 0L)));
        assertFalse(ConfirmSendingHooks.isReactionAlreadyChosenOnMessage(
                owner, new FakeVisibleReaction("🔥", 0L)));
        assertFalse(ConfirmSendingHooks.isReactionAlreadyChosenOnMessage(
                owner, new FakeVisibleReaction("❤️", 0L)));
        assertTrue(ConfirmSendingHooks.isReactionAlreadyChosenOnMessage(
                owner, new FakeVisibleReaction("", 987654321L)));
        assertFalse(ConfirmSendingHooks.isReactionAlreadyChosenOnMessage(
                owner, new FakeVisibleReaction("", 111111111L)));

        FakeStoryItem story = new FakeStoryItem();
        story.sent_reaction = new FakeReactionEmoji("😍");
        assertTrue(ConfirmSendingHooks.isStoryReactionAlreadySent(
                story, new FakeVisibleReaction("😍", 0L)));
        assertFalse(ConfirmSendingHooks.isStoryReactionAlreadySent(
                story, new FakeVisibleReaction("👍", 0L)));
    }

    @SuppressWarnings("unused")
    private static final class FakeEnterView {
        public void K1(Object msg, String cmd, boolean longPress, boolean username) {}
        public void other(Object msg, String cmd, boolean flag) {}
    }

    @Test
    public void botCommandDetectionFormattingAndSetCommandLookupWork() {
        assertTrue(ConfirmSendingConfig.isBotCommandMessage("/start"));
        assertTrue(ConfirmSendingConfig.isBotCommandMessage(" /check@CheatrChecker_Bot "));
        assertTrue(ConfirmSendingConfig.isBotCommandMessage("/cmd_123@My_Bot_1"));

        assertFalse(ConfirmSendingConfig.isBotCommandMessage(null));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage(""));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("/"));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("hello"));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("/check 5787885650"));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("/sdcard/Download"));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("//comment"));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("/cmd@ab"));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("/cmd@bot@extra"));
        assertFalse(ConfirmSendingConfig.isBotCommandMessage("/cmd\nline2"));

        assertEquals(
                "Send command /check@CheatrChecker_Bot to 100% Group?",
                ConfirmSendingConfig.formatBotCommandPromptMessage(
                        "Send command %1$s to %2$s?",
                        "Send command %s?",
                        "/check@CheatrChecker_Bot",
                        "100% Group"));
        // Reversed placeholder order (Chinese/Korean) + literal token safety
        assertEquals(
                "向 TeleVip Next 发送指令 /start?",
                ConfirmSendingConfig.formatBotCommandPromptMessage(
                        "向 %2$s 发送指令 %1$s?",
                        "发送指令 %s?",
                        "/start",
                        "TeleVip Next"));
        assertEquals(
                "Send command /help?",
                ConfirmSendingConfig.formatBotCommandPromptMessage(
                        "Send command %1$s to %2$s?",
                        "Send command %s?",
                        "/help",
                        ""));

        Method found = ConfirmSendingHooks.findSetCommandMethod(FakeEnterView.class, "K1");
        assertNotNull(found);
        assertEquals("K1", found.getName());
        Method fallback = ConfirmSendingHooks.findSetCommandMethod(FakeEnterView.class, "setCommand");
        assertNotNull(fallback);
        assertEquals("K1", fallback.getName());
    }
}
