package com.magiii.televipnext.features.ai.ui;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ai.core.AiMessage;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AiMarkdownFormatterTest {

    @Test
    public void parseBlocks_handlesHeadingsCodeQuotesListsAndParagraphs() {
        String md = "# Summary\n"
                + "## Key Points\n"
                + "- First bullet with **bold**\n"
                + "* Second bullet\n"
                + "1. Numbered step one\n"
                + "2. Numbered step two\n"
                + "> Quoted takeaway\n"
                + "```java\n"
                + "int x = 1;\n"
                + "int y = 2;\n"
                + "```\n"
                + "Final paragraph line 1\n"
                + "Final paragraph line 2";

        List<AiMarkdownFormatter.Block> blocks = AiMarkdownFormatter.parseBlocks(md);
        assertEquals(9, blocks.size());
        assertEquals(AiMarkdownFormatter.BlockType.HEADING_1, blocks.get(0).type);
        assertEquals("Summary", blocks.get(0).text);
        assertEquals(AiMarkdownFormatter.BlockType.HEADING_2, blocks.get(1).type);
        assertEquals("Key Points", blocks.get(1).text);
        assertEquals(AiMarkdownFormatter.BlockType.BULLET, blocks.get(2).type);
        assertEquals("First bullet with **bold**", blocks.get(2).text);
        assertEquals(AiMarkdownFormatter.BlockType.BULLET, blocks.get(3).type);
        assertEquals(AiMarkdownFormatter.BlockType.NUMBERED, blocks.get(4).type);
        assertEquals("1", blocks.get(4).meta);
        assertEquals(AiMarkdownFormatter.BlockType.NUMBERED, blocks.get(5).type);
        assertEquals("2", blocks.get(5).meta);
        assertEquals(AiMarkdownFormatter.BlockType.QUOTE, blocks.get(6).type);
        assertEquals("Quoted takeaway", blocks.get(6).text);
        assertEquals(AiMarkdownFormatter.BlockType.CODE_BLOCK, blocks.get(7).type);
        assertEquals("java", blocks.get(7).meta);
        assertEquals("int x = 1;\nint y = 2;", blocks.get(7).text);
        assertEquals(AiMarkdownFormatter.BlockType.PARAGRAPH, blocks.get(8).type);
        assertEquals("Final paragraph line 1\nFinal paragraph line 2", blocks.get(8).text);
    }

    @Test
    public void parseBlocks_handlesUnclosedStreamingCodeFence() {
        String partial = "Intro\n```python\nprint('hi')";
        List<AiMarkdownFormatter.Block> blocks = AiMarkdownFormatter.parseBlocks(partial);
        assertEquals(2, blocks.size());
        assertEquals(AiMarkdownFormatter.BlockType.PARAGRAPH, blocks.get(0).type);
        assertEquals(AiMarkdownFormatter.BlockType.CODE_BLOCK, blocks.get(1).type);
        assertEquals("python", blocks.get(1).meta);
        assertEquals("print('hi')", blocks.get(1).text);
    }

    @Test
    public void parseInline_tokenizesFormattingCitationsAndLinks() {
        String line = "Check **decision** in [#1042], `cmd`, *italic*, ~~old~~, and [Docs](https://example.com).";
        List<AiMarkdownFormatter.InlineSpanToken> tokens = AiMarkdownFormatter.parseInline(line);

        boolean foundBold = false;
        boolean foundCitation = false;
        boolean foundCode = false;
        boolean foundItalic = false;
        boolean foundStrike = false;
        boolean foundLink = false;

        for (AiMarkdownFormatter.InlineSpanToken t : tokens) {
            if (t.kind == AiMarkdownFormatter.InlineKind.BOLD && "decision".equals(t.text)) foundBold = true;
            if (t.kind == AiMarkdownFormatter.InlineKind.CITATION && "1042".equals(t.meta)) foundCitation = true;
            if (t.kind == AiMarkdownFormatter.InlineKind.CODE && "cmd".equals(t.text)) foundCode = true;
            if (t.kind == AiMarkdownFormatter.InlineKind.ITALIC && "italic".equals(t.text)) foundItalic = true;
            if (t.kind == AiMarkdownFormatter.InlineKind.STRIKE && "old".equals(t.text)) foundStrike = true;
            if (t.kind == AiMarkdownFormatter.InlineKind.LINK && "Docs".equals(t.text)
                    && "https://example.com".equals(t.meta)) foundLink = true;
        }
        assertTrue(foundBold);
        assertTrue(foundCitation);
        assertTrue(foundCode);
        assertTrue(foundItalic);
        assertTrue(foundStrike);
        assertTrue(foundLink);
    }

    @Test
    public void extractCitationIds_deduplicatesAndPreservesOrder() {
        String text = "See [#53599] and [#53596], repeated [#53599], invalid [#abc] and [#0], then [#53600].";
        List<Integer> ids = AiMarkdownFormatter.extractCitationIds(text);
        assertEquals(Arrays.asList(53599, 53596, 53600), ids);
    }

    @Test
    public void splitSegments_separatesProseAndCodeBlocksWithLanguageMetadata() {
        String md = "Intro line\n```kotlin\nval a = 1\n```\nMiddle text\n```\nplain code\n```";
        List<AiMarkdownFormatter.Segment> segs = AiMarkdownFormatter.splitSegments(md);
        assertEquals(4, segs.size());
        assertEquals(AiMarkdownFormatter.SegmentKind.PROSE, segs.get(0).kind);
        assertEquals(1, segs.get(0).proseBlocks.size());
        assertEquals(AiMarkdownFormatter.SegmentKind.CODE, segs.get(1).kind);
        assertEquals("kotlin", segs.get(1).language);
        assertEquals("val a = 1", segs.get(1).code);
        assertEquals(AiMarkdownFormatter.SegmentKind.PROSE, segs.get(2).kind);
        assertEquals(AiMarkdownFormatter.SegmentKind.CODE, segs.get(3).kind);
        assertEquals("", segs.get(3).language);
        assertEquals("plain code", segs.get(3).code);
    }

    @Test
    public void resolveCitationBg_derivesFromPaletteAccentNotHardcodedBlue() {
        int emerald = 0xFF34D399;
        int lightBg = AiMarkdownFormatter.resolveCitationBg(emerald, true);
        int darkBg = AiMarkdownFormatter.resolveCitationBg(emerald, false);

        assertEquals(ContrastGuard.withAlpha(emerald, 34), lightBg);
        assertEquals(ContrastGuard.withAlpha(emerald, 52), darkBg);
        assertEquals(emerald & 0x00FFFFFF, lightBg & 0x00FFFFFF);
        assertEquals(emerald & 0x00FFFFFF, darkBg & 0x00FFFFFF);

        int sakura = 0xFFF472B6;
        assertEquals(ContrastGuard.withAlpha(sakura, 34), AiMarkdownFormatter.resolveCitationBg(sakura, true));
        assertEquals(ContrastGuard.withAlpha(sakura, 52), AiMarkdownFormatter.resolveCitationBg(sakura, false));
    }

    @Test
    public void dpToPx_scalesByDisplayDensityWithSafeFallback() {
        assertEquals(16, AiMarkdownFormatter.dpToPx(16f, 1.0f));
        assertEquals(32, AiMarkdownFormatter.dpToPx(16f, 2.0f));
        assertEquals(48, AiMarkdownFormatter.dpToPx(16f, 3.0f));
        assertEquals(44, AiMarkdownFormatter.dpToPx(16f, 2.75f));
        // Invalid/unset density falls back safely to 1.0f
        assertEquals(16, AiMarkdownFormatter.dpToPx(16f, 0f));
        assertEquals(16, AiMarkdownFormatter.dpToPx(16f, -2f));
        assertEquals(16, AiMarkdownFormatter.dpToPx(16f, Float.NaN));
    }

    @Test
    public void resolveSafeLinkUrl_allowsHttpHttpsTgAndRejectsUnsafeSchemes() {
        assertEquals("https://example.com/docs?a=1#top",
                AiMarkdownFormatter.resolveSafeLinkUrl("https://example.com/docs?a=1#top"));
        assertEquals("http://localhost:8080/test",
                AiMarkdownFormatter.resolveSafeLinkUrl("http://localhost:8080/test"));
        assertEquals("tg://resolve?domain=telegram",
                AiMarkdownFormatter.resolveSafeLinkUrl("tg://resolve?domain=telegram"));
        assertEquals("HTTPS://Example.Org/path",
                AiMarkdownFormatter.resolveSafeLinkUrl("  HTTPS://Example.Org/path  "));

        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("javascript:alert(1)"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("file:///etc/passwd"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("content://com.example/secret"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("intent://scan/#Intent;end"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("data:text/html,<b>hi</b>"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("https://"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("https:///nohost"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("tg://"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl("https://example.com/has space"));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl(""));
        assertNull(AiMarkdownFormatter.resolveSafeLinkUrl(null));
    }

    @Test
    public void parseBlocks_quotePreservesInlineLinkAndCitationTokens() {
        String md = "> See [Guide](https://example.com) and [#77] for details.";
        List<AiMarkdownFormatter.Block> blocks = AiMarkdownFormatter.parseBlocks(md);
        assertEquals(1, blocks.size());
        assertEquals(AiMarkdownFormatter.BlockType.QUOTE, blocks.get(0).type);

        List<AiMarkdownFormatter.InlineSpanToken> tokens = AiMarkdownFormatter.parseInline(blocks.get(0).text);
        boolean foundLink = false;
        boolean foundCitation = false;
        for (AiMarkdownFormatter.InlineSpanToken tok : tokens) {
            if (tok.kind == AiMarkdownFormatter.InlineKind.LINK && "https://example.com".equals(tok.meta)) {
                foundLink = true;
            }
            if (tok.kind == AiMarkdownFormatter.InlineKind.CITATION && "77".equals(tok.meta)) {
                foundCitation = true;
            }
        }
        assertTrue(foundLink);
        assertTrue(foundCitation);
    }

    @Test
    public void sessionTurnReconcilerAndParamNormalizers_behaveSafely() {
        List<AiMessage> history = new ArrayList<>();
        history.add(AiMessage.user("First question"));
        AiResponseSheet.reconcileUnansweredTrailingUserTurn(history, "[Interrupted]");
        assertEquals(2, history.size());
        assertEquals(AiMessage.ROLE_ASSISTANT, history.get(1).role);
        assertEquals("[Interrupted]", history.get(1).text);

        // Must not duplicate assistant turn once last turn is already assistant
        AiResponseSheet.reconcileUnansweredTrailingUserTurn(history, "[Interrupted]");
        assertEquals(2, history.size());

        assertEquals(Float.valueOf(0.0f), AiResponseSubPages.normalizeSessionTemperature("-0.5"));
        assertEquals(Float.valueOf(0.7f), AiResponseSubPages.normalizeSessionTemperature("0.74"));
        assertEquals(Float.valueOf(2.0f), AiResponseSubPages.normalizeSessionTemperature("5.0"));
        assertNull(AiResponseSubPages.normalizeSessionTemperature("NaN"));
        assertNull(AiResponseSubPages.normalizeSessionTemperature("abc"));

        assertNull(AiResponseSubPages.normalizeSessionMaxTokens("0"));
        assertNull(AiResponseSubPages.normalizeSessionMaxTokens("-10"));
        assertNull(AiResponseSubPages.normalizeSessionMaxTokens("bad"));
        assertEquals(Integer.valueOf(4096), AiResponseSubPages.normalizeSessionMaxTokens("4096"));
        assertEquals(Integer.valueOf(131072), AiResponseSubPages.normalizeSessionMaxTokens("999999"));
    }

    @Test
    public void parseBlocks_handlesH4DividersNestedBulletsAndGfmTables() {
        String md = "#### Subheading\n"
                + "---\n"
                + "- Level 0\n"
                + "  - Level 1\n"
                + "    - Level 2\n"
                + "| Model | Latency | Cost |\n"
                + "| :--- | :---: | ---: |\n"
                + "| Flash | 0.4s | Low |\n"
                + "| Pro | 1.2s |\n";

        List<AiMarkdownFormatter.Block> blocks = AiMarkdownFormatter.parseBlocks(md);
        assertEquals(6, blocks.size());
        assertEquals(AiMarkdownFormatter.BlockType.HEADING_4, blocks.get(0).type);
        assertEquals("Subheading", blocks.get(0).text);
        assertEquals(AiMarkdownFormatter.BlockType.DIVIDER, blocks.get(1).type);
        assertEquals(AiMarkdownFormatter.BlockType.BULLET, blocks.get(2).type);
        assertEquals("", blocks.get(2).meta);
        assertEquals(AiMarkdownFormatter.BlockType.BULLET, blocks.get(3).type);
        assertEquals("1", blocks.get(3).meta);
        assertEquals(AiMarkdownFormatter.BlockType.BULLET, blocks.get(4).type);
        assertEquals("2", blocks.get(4).meta);
        assertEquals(AiMarkdownFormatter.BlockType.TABLE, blocks.get(5).type);
        assertEquals(3, blocks.get(5).tableRows.size());
        assertEquals(Arrays.asList("Model", "Latency", "Cost"), blocks.get(5).tableRows.get(0));
        assertEquals(Arrays.asList("Flash", "0.4s", "Low"), blocks.get(5).tableRows.get(1));
        assertEquals(Arrays.asList("Pro", "1.2s", ""), blocks.get(5).tableRows.get(2));

        List<AiMarkdownFormatter.Segment> segs = AiMarkdownFormatter.splitSegments(md);
        assertEquals(2, segs.size());
        assertEquals(AiMarkdownFormatter.SegmentKind.PROSE, segs.get(0).kind);
        assertEquals(AiMarkdownFormatter.SegmentKind.TABLE, segs.get(1).kind);
        assertEquals(3, segs.get(1).tableRows.size());
    }

    @Test
    public void parseInline_handlesUnderscoreItalicWithoutBreakingSnakeCaseAndNestedBold() {
        List<AiMarkdownFormatter.InlineSpanToken> snakeTokens =
                AiMarkdownFormatter.parseInline("Keep my_var_name intact and _emphasize this_ cleanly.");
        boolean foundItalic = false;
        boolean foundSnakePlain = false;
        for (AiMarkdownFormatter.InlineSpanToken t : snakeTokens) {
            if (t.kind == AiMarkdownFormatter.InlineKind.ITALIC && "emphasize this".equals(t.text)) {
                foundItalic = true;
            }
            if (t.kind == AiMarkdownFormatter.InlineKind.PLAIN && t.text.contains("my_var_name")) {
                foundSnakePlain = true;
            }
        }
        assertTrue(foundItalic);
        assertTrue(foundSnakePlain);

        List<AiMarkdownFormatter.InlineSpanToken> nested =
                AiMarkdownFormatter.parseInline("See ***bold italic*** and **bold `code`**.");
        boolean foundTriple = false;
        boolean foundBoldCode = false;
        for (AiMarkdownFormatter.InlineSpanToken t : nested) {
            if (t.kind == AiMarkdownFormatter.InlineKind.BOLD && "*bold italic*".equals(t.text)) {
                foundTriple = true;
            }
            if (t.kind == AiMarkdownFormatter.InlineKind.BOLD && "bold `code`".equals(t.text)) {
                foundBoldCode = true;
            }
        }
        assertTrue(foundTriple);
        assertTrue(foundBoldCode);
    }
}
