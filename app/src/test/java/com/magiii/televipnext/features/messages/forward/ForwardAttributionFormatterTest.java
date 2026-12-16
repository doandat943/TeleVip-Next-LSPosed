package com.magiii.televipnext.features.messages.forward;

import org.junit.Test;

import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ForwardAttributionFormatterTest {

    // 2026-11-30 11:42:00 UTC -> epoch 1796038920L
    private static final long SAMPLE_EPOCH = 1796038920L;
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private static ForwardAttributionFormatter.SourceMeta sampleMeta() {
        return new ForwardAttributionFormatter.SourceMeta(
                "\ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f",
                "https://t.me/linjiajia",
                true,
                "Kitty Network",
                "https://t.me/kittynetwork/1017577",
                1017577,
                SAMPLE_EPOCH,
                UTC);
    }

    private static ForwardAttributionFormatter.Config cfg(
            boolean showSender, boolean showChat, boolean showMsgId,
            boolean showDate, boolean showTime, boolean clickableLinks,
            int prefixStyle, int textStyle, int position, int spacing) {
        return new ForwardAttributionFormatter.Config(
                true,
                showSender, showChat, showMsgId, showDate, showTime, clickableLinks,
                prefixStyle, textStyle, position, spacing);
    }

    @Test
    public void formatSupportsAllContentSubsetsCleanly() {
        ForwardAttributionFormatter.SourceMeta meta = sampleMeta();

        // 1. All fields enabled (full format matching user request screenshot)
        ForwardAttributionFormatter.FormattedHeader full = ForwardAttributionFormatter.format(
                cfg(true, true, true, true, true, true,
                        ForwardAttributionFormatter.PREFIX_FORWARDED,
                        ForwardAttributionFormatter.STYLE_ITALIC,
                        ForwardAttributionFormatter.POS_TOP,
                        ForwardAttributionFormatter.SPACING_BLANK_LINE),
                meta);
        assertNotNull(full);
        assertEquals(
                "Forwarded from \ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f in Kitty Network (#1017577) [2026-11-30 11:42]",
                full.headerText);

        // 2. Date only, no Time
        ForwardAttributionFormatter.FormattedHeader dateOnly = ForwardAttributionFormatter.format(
                cfg(true, true, true, true, false, true, 0, 0, 0, 0), meta);
        assertNotNull(dateOnly);
        assertEquals(
                "Forwarded from \ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f in Kitty Network (#1017577) [2026-11-30]",
                dateOnly.headerText);

        // 3. Time only, no Date
        ForwardAttributionFormatter.FormattedHeader timeOnly = ForwardAttributionFormatter.format(
                cfg(true, true, true, false, true, true, 0, 0, 0, 0), meta);
        assertNotNull(timeOnly);
        assertEquals(
                "Forwarded from \ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f in Kitty Network (#1017577) [11:42]",
                timeOnly.headerText);

        // 4. Chat + ID only (sender hidden)
        ForwardAttributionFormatter.FormattedHeader chatAndId = ForwardAttributionFormatter.format(
                cfg(false, true, true, false, false, true, 0, 0, 0, 0), meta);
        assertNotNull(chatAndId);
        assertEquals("Forwarded from Kitty Network (#1017577)", chatAndId.headerText);

        // 5. Sender + ID only (chat hidden)
        ForwardAttributionFormatter.FormattedHeader senderAndId = ForwardAttributionFormatter.format(
                cfg(true, false, true, false, false, true, 0, 0, 0, 0), meta);
        assertNotNull(senderAndId);
        assertEquals("Forwarded from \ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f (#1017577)", senderAndId.headerText);

        // 6. ID only
        ForwardAttributionFormatter.FormattedHeader idOnly = ForwardAttributionFormatter.format(
                cfg(false, false, true, false, false, true, 0, 0, 0, 0), meta);
        assertNotNull(idOnly);
        assertEquals("Forwarded from #1017577", idOnly.headerText);

        // 7. Timestamp only (must NOT produce dangling "Forwarded from ")
        ForwardAttributionFormatter.FormattedHeader tsOnly = ForwardAttributionFormatter.format(
                cfg(false, false, false, true, true, true, 0, 0, 0, 0), meta);
        assertNotNull(tsOnly);
        assertEquals("[2026-11-30 11:42]", tsOnly.headerText);

        // 8. Arrow prefix on timestamp-only IS kept
        ForwardAttributionFormatter.FormattedHeader arrowTs = ForwardAttributionFormatter.format(
                cfg(false, false, false, false, true, true,
                        ForwardAttributionFormatter.PREFIX_ARROW, 0, 0, 0), meta);
        assertNotNull(arrowTs);
        assertEquals("\u21aa [11:42]", arrowTs.headerText);

        // 9. All content flags off -> null
        assertNull(ForwardAttributionFormatter.format(
                cfg(false, false, false, false, false, true, 0, 0, 0, 0), meta));
    }

    @Test
    public void entitySpansTrackEmojiUtf16OffsetsStylesAndLinkToggle() {
        ForwardAttributionFormatter.SourceMeta meta = sampleMeta();

        ForwardAttributionFormatter.FormattedHeader quoteHeader = ForwardAttributionFormatter.format(
                cfg(true, true, true, false, false, true,
                        ForwardAttributionFormatter.PREFIX_FROM,
                        ForwardAttributionFormatter.STYLE_QUOTE,
                        ForwardAttributionFormatter.POS_TOP,
                        ForwardAttributionFormatter.SPACING_NEWLINE),
                meta);
        assertNotNull(quoteHeader);
        assertEquals(
                "From \ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f in Kitty Network (#1017577)",
                quoteHeader.headerText);
        assertEquals(3, quoteHeader.entities.size());
        assertEquals(ForwardAttributionFormatter.EntityKind.BLOCKQUOTE, quoteHeader.entities.get(0).kind);
        assertEquals(0, quoteHeader.entities.get(0).offset);
        assertEquals(quoteHeader.headerText.length(), quoteHeader.entities.get(0).length);

        ForwardAttributionFormatter.EntitySpec senderLink = quoteHeader.entities.get(1);
        assertEquals(ForwardAttributionFormatter.EntityKind.TEXT_URL, senderLink.kind);
        assertEquals("https://t.me/linjiajia", senderLink.url);
        assertEquals(
                "\ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f",
                quoteHeader.headerText.substring(senderLink.offset, senderLink.offset + senderLink.length));

        ForwardAttributionFormatter.EntitySpec chatLink = quoteHeader.entities.get(2);
        assertEquals(ForwardAttributionFormatter.EntityKind.TEXT_URL, chatLink.kind);
        assertEquals("https://t.me/kittynetwork/1017577", chatLink.url);
        assertEquals(
                "Kitty Network (#1017577)",
                quoteHeader.headerText.substring(chatLink.offset, chatLink.offset + chatLink.length));

        // Plain style + links disabled -> zero entities and clean plainFallback
        ForwardAttributionFormatter.FormattedHeader plainNoLinks = ForwardAttributionFormatter.format(
                cfg(true, true, true, false, false, false,
                        ForwardAttributionFormatter.PREFIX_NONE,
                        ForwardAttributionFormatter.STYLE_PLAIN,
                        ForwardAttributionFormatter.POS_TOP,
                        ForwardAttributionFormatter.SPACING_BLANK_LINE),
                meta);
        assertNotNull(plainNoLinks);
        assertTrue(plainNoLinks.entities.isEmpty());
        assertEquals(plainNoLinks.headerText, plainNoLinks.plainFallback);
    }

    @Test
    public void composeHandlesTopBottomSpacingAndSafeCaptionTruncation() {
        ForwardAttributionFormatter.SourceMeta meta = sampleMeta();
        ForwardAttributionFormatter.Config bottomCompact = cfg(
                true, true, true, true, true, true,
                ForwardAttributionFormatter.PREFIX_ARROW,
                ForwardAttributionFormatter.STYLE_BOLD,
                ForwardAttributionFormatter.POS_BOTTOM,
                ForwardAttributionFormatter.SPACING_NEWLINE);
        ForwardAttributionFormatter.FormattedHeader header = ForwardAttributionFormatter.format(bottomCompact, meta);
        assertNotNull(header);

        ForwardAttributionFormatter.ComposedText bottom = ForwardAttributionFormatter.compose(
                header, bottomCompact, "Hello world", ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
        assertEquals("Hello world\n" + header.headerText, bottom.text);
        assertEquals(0, bottom.bodyShift);
        assertEquals("Hello world".length(), bottom.bodyLimit);
        assertEquals("Hello world\n".length(), bottom.headerShift);

        // Long caption exceeding MAX_CAPTION_LENGTH (1024) with trailing surrogate pair right on boundary
        StringBuilder longBody = new StringBuilder();
        for (int i = 0; i < 600; i++) {
            longBody.append("\ud83d\ude00"); // 2 UTF-16 code units each -> 1200 total
        }
        ForwardAttributionFormatter.ComposedText capped = ForwardAttributionFormatter.compose(
                header, bottomCompact, longBody.toString(), ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
        assertTrue(capped.text.length() <= ForwardAttributionFormatter.MAX_CAPTION_LENGTH);
        assertTrue(capped.text.endsWith(header.headerText));
        // Ensure no dangling high surrogate before ellipsis/separator
        for (int i = 0; i < capped.bodyLimit; i++) {
            char ch = capped.text.charAt(i);
            if (Character.isHighSurrogate(ch)) {
                assertTrue(i + 1 < capped.bodyLimit && Character.isLowSurrogate(capped.text.charAt(i + 1)));
                i++;
            }
        }
    }

    @Test
    public void localizedPrefixesFormatCleanlyAndShiftEntityOffsets() {
        ForwardAttributionFormatter.SourceMeta meta = sampleMeta();

        // Chinese localized "Forwarded from"
        ForwardAttributionFormatter.Config zhForwarded = new ForwardAttributionFormatter.Config(
                true, true, true, true, false, false, true,
                ForwardAttributionFormatter.PREFIX_FORWARDED,
                ForwardAttributionFormatter.STYLE_ITALIC,
                ForwardAttributionFormatter.POS_TOP,
                ForwardAttributionFormatter.SPACING_BLANK_LINE,
                "\u8f6c\u53d1\u81ea",
                "\u6765\u81ea");
        ForwardAttributionFormatter.FormattedHeader zhFwdHeader = ForwardAttributionFormatter.format(zhForwarded, meta);
        assertNotNull(zhFwdHeader);
        assertEquals(
                "\u8f6c\u53d1\u81ea \ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f in Kitty Network (#1017577)",
                zhFwdHeader.headerText);
        ForwardAttributionFormatter.EntitySpec senderLink = zhFwdHeader.entities.get(1);
        assertEquals(
                "\ud83c\udf3f\u6797\u4f73\u5609\ud83c\uddfb\ud83c\udf3f",
                zhFwdHeader.headerText.substring(senderLink.offset, senderLink.offset + senderLink.length));
        ForwardAttributionFormatter.EntitySpec chatLink = zhFwdHeader.entities.get(2);
        assertEquals(
                "Kitty Network (#1017577)",
                zhFwdHeader.headerText.substring(chatLink.offset, chatLink.offset + chatLink.length));

        // Vietnamese localized "From"
        ForwardAttributionFormatter.Config viFrom = new ForwardAttributionFormatter.Config(
                true, false, true, false, false, false, true,
                ForwardAttributionFormatter.PREFIX_FROM,
                ForwardAttributionFormatter.STYLE_PLAIN,
                ForwardAttributionFormatter.POS_TOP,
                ForwardAttributionFormatter.SPACING_BLANK_LINE,
                "Chuy\u1ec3n ti\u1ebfp t\u1eeb",
                "T\u1eeb");
        ForwardAttributionFormatter.FormattedHeader viFromHeader = ForwardAttributionFormatter.format(viFrom, meta);
        assertNotNull(viFromHeader);
        assertEquals("T\u1eeb Kitty Network", viFromHeader.headerText);

        // Timestamp-only must not emit dangling localized prefix
        ForwardAttributionFormatter.Config tsOnly = new ForwardAttributionFormatter.Config(
                true, false, false, false, true, false, true,
                ForwardAttributionFormatter.PREFIX_FORWARDED,
                ForwardAttributionFormatter.STYLE_PLAIN,
                ForwardAttributionFormatter.POS_TOP,
                ForwardAttributionFormatter.SPACING_BLANK_LINE,
                "\u8f6c\u53d1\u81ea",
                "\u6765\u81ea");
        ForwardAttributionFormatter.FormattedHeader tsHeader = ForwardAttributionFormatter.format(tsOnly, meta);
        assertNotNull(tsHeader);
        assertEquals("[2026-11-30]", tsHeader.headerText);

        // Blank/null localized prefix falls back to English defaults cleanly
        ForwardAttributionFormatter.Config blankFallback = new ForwardAttributionFormatter.Config(
                true, false, true, false, false, false, false,
                ForwardAttributionFormatter.PREFIX_FROM,
                ForwardAttributionFormatter.STYLE_PLAIN,
                ForwardAttributionFormatter.POS_TOP,
                ForwardAttributionFormatter.SPACING_BLANK_LINE,
                null,
                "   ");
        assertEquals("Forwarded from", blankFallback.forwardedPrefix);
        assertEquals("From", blankFallback.fromPrefix);
        assertEquals("From Kitty Network", ForwardAttributionFormatter.format(blankFallback, meta).headerText);

        // Uninitialized Translator must fall back safely to human-readable defaults, never key names
        assertEquals("Forwarded from", ForwardAttributionConfig.getForwardedPrefixLabel());
        assertEquals("From", ForwardAttributionConfig.getFromPrefixLabel());
    }

    @Test
    public void shouldShowForwardPickerMatchesEnabledAndSenderFlag() {
        assertFalse(ForwardAttributionFormatter.shouldShowForwardPicker(false, false));
        assertFalse(ForwardAttributionFormatter.shouldShowForwardPicker(false, true));
        assertTrue(ForwardAttributionFormatter.shouldShowForwardPicker(true, false));
        assertFalse(ForwardAttributionFormatter.shouldShowForwardPicker(true, true));
    }

    @Test
    public void resolveAutoForwardChoiceSkipsPickerAndHandlesNativeRestriction() {
        assertEquals(ForwardAttributionFormatter.DEFAULT_MODE_ASK,
                ForwardAttributionFormatter.resolveAutoForwardChoice(ForwardAttributionFormatter.DEFAULT_MODE_ASK, true));
        assertEquals(ForwardAttributionFormatter.DEFAULT_MODE_SOURCE,
                ForwardAttributionFormatter.resolveAutoForwardChoice(ForwardAttributionFormatter.DEFAULT_MODE_SOURCE, false));
        assertEquals(ForwardAttributionFormatter.DEFAULT_MODE_HIDE_SENDER,
                ForwardAttributionFormatter.resolveAutoForwardChoice(ForwardAttributionFormatter.DEFAULT_MODE_HIDE_SENDER, false));
        assertEquals(ForwardAttributionFormatter.DEFAULT_MODE_NATIVE,
                ForwardAttributionFormatter.resolveAutoForwardChoice(ForwardAttributionFormatter.DEFAULT_MODE_NATIVE, true));
        // Native mode unavailable for restricted media -> fall back to Ask
        assertEquals(ForwardAttributionFormatter.DEFAULT_MODE_ASK,
                ForwardAttributionFormatter.resolveAutoForwardChoice(ForwardAttributionFormatter.DEFAULT_MODE_NATIVE, false));
    }

    @Test
    public void hiddenAccountForwardedSenderOmitsMentionEntityWhilePreservingChatLink() {
        ForwardAttributionFormatter.SourceMeta hiddenMeta = new ForwardAttributionFormatter.SourceMeta(
                "Hidden Sender",
                null,
                false,
                "Private Group",
                "https://t.me/c/12345/99",
                99,
                SAMPLE_EPOCH,
                UTC);
        ForwardAttributionFormatter.FormattedHeader header = ForwardAttributionFormatter.format(
                cfg(true, true, true, true, true, true,
                        ForwardAttributionFormatter.PREFIX_FORWARDED,
                        ForwardAttributionFormatter.STYLE_ITALIC,
                        ForwardAttributionFormatter.POS_TOP,
                        ForwardAttributionFormatter.SPACING_BLANK_LINE),
                hiddenMeta);
        assertNotNull(header);
        assertEquals(
                "Forwarded from Hidden Sender in Private Group (#99) [2026-11-30 11:42]",
                header.headerText);
        assertEquals(2, header.entities.size());
        assertEquals(ForwardAttributionFormatter.EntityKind.ITALIC, header.entities.get(0).kind);
        assertEquals(ForwardAttributionFormatter.EntityKind.TEXT_URL, header.entities.get(1).kind);
        assertEquals("https://t.me/c/12345/99", header.entities.get(1).url);
        assertEquals(
                "Private Group (#99)",
                header.headerText.substring(
                        header.entities.get(1).offset,
                        header.entities.get(1).offset + header.entities.get(1).length));
    }
}
