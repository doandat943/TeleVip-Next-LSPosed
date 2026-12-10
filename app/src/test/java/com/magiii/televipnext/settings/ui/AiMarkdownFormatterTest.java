package com.magiii.televipnext.settings.ui;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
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
        assertTrue(!segs.get(0).isCode);
        assertEquals(1, segs.get(0).proseBlocks.size());
        assertTrue(segs.get(1).isCode);
        assertEquals("kotlin", segs.get(1).language);
        assertEquals("val a = 1", segs.get(1).code);
        assertTrue(!segs.get(2).isCode);
        assertTrue(segs.get(3).isCode);
        assertEquals("", segs.get(3).language);
        assertEquals("plain code", segs.get(3).code);
    }
}
