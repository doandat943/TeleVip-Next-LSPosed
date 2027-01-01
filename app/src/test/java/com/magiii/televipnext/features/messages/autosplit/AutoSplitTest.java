package com.magiii.televipnext.features.messages.autosplit;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AutoSplitTest {

    @Test
    public void shortMessageRemainsSingleChunkUntouched() {
        String text = "Hello Telegram!";
        List<AutoSplitEngine.EntitySpan> spans = Collections.singletonList(
                new AutoSplitEngine.EntitySpan(0, 0, 5, false, false));

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, spans, 100);
        assertEquals(1, chunks.size());
        assertEquals(text, chunks.get(0).text);
        assertEquals(1, chunks.get(0).entities.size());
        assertEquals(0, chunks.get(0).entities.get(0).offset);
        assertEquals(5, chunks.get(0).entities.get(0).length);
    }

    @Test
    public void prefersClosestParagraphBreakOverEarliestNewline() {
        // Put an early newline at index 10 and a paragraph break close to limit 60
        StringBuilder sb = new StringBuilder();
        sb.append("Title\n"); // index 5
        sb.append("First paragraph with enough characters to stay intact."); // 54 chars -> len 60
        sb.append("\n\n");
        sb.append("Second paragraph continues here nicely.");
        String text = sb.toString();

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, null, 70);
        assertEquals(2, chunks.size());
        assertTrue(chunks.get(0).text.endsWith("stay intact."));
        assertEquals("Second paragraph continues here nicely.", chunks.get(1).text);
    }

    @Test
    public void preservesCodeIndentationAcrossChunks() {
        String text = "if (x) {\n        doThing();\n        doOther();\n}\n"
                + "        indented tail line that keeps going and going";
        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, null, 40);
        assertTrue(chunks.size() >= 2);
        boolean foundIndented = false;
        for (AutoSplitEngine.Chunk c : chunks) {
            assertFalse("chunk must not end with trailing space", c.text.endsWith(" "));
            if (c.text.contains("\n        do") || c.text.startsWith("        indented")) {
                foundIndented = true;
            }
        }
        assertTrue("code indentation must survive splitting", foundIndented);
    }

    @Test
    public void preservesLeadingIndentOnLongUnbrokenCodeLineAndTrimsProseDelimiters() {
        String longCode = "        very_long_function_call(arg1,arg2,arg3);";
        List<AutoSplitEngine.Chunk> codeChunks = AutoSplitEngine.split(longCode, null, 30);
        assertEquals(2, codeChunks.size());
        assertTrue("leading indentation on unbroken code line must survive",
                codeChunks.get(0).text.startsWith("        very_long_"));

        String prose = "First sentence ends here. Second sentence follows cleanly. Third sentence wraps up nicely here.";
        List<AutoSplitEngine.Chunk> sentenceChunks = AutoSplitEngine.split(prose, null, 35);
        assertTrue(sentenceChunks.size() >= 2);
        for (AutoSplitEngine.Chunk c : sentenceChunks) {
            assertFalse("prose chunk must not start with space: [" + c.text + "]", c.text.startsWith(" "));
            assertFalse("prose chunk must not end with space: [" + c.text + "]", c.text.endsWith(" "));
        }

        String words = "alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu";
        List<AutoSplitEngine.Chunk> wordChunks = AutoSplitEngine.split(words, null, 25);
        assertTrue(wordChunks.size() >= 3);
        for (AutoSplitEngine.Chunk c : wordChunks) {
            assertFalse("word-split chunk must not start with space: [" + c.text + "]", c.text.startsWith(" "));
            assertFalse("word-split chunk must not end with space: [" + c.text + "]", c.text.endsWith(" "));
        }
    }

    @Test
    public void hardCutNeverDropsCharacters() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 120; i++) {
            sb.append((char) ('a' + (i % 26)));
        }
        String text = sb.toString();

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, null, 50);
        assertEquals(3, chunks.size());
        StringBuilder reassembled = new StringBuilder();
        for (AutoSplitEngine.Chunk c : chunks) {
            assertTrue(c.text.length() <= 50);
            reassembled.append(c.text);
        }
        assertEquals("Hard cuts must never drop any character", text, reassembled.toString());
    }

    @Test
    public void neverBisectsSurrogatePairsOrZwjEmojiClusters() {
        // Family ZWJ emoji: 👨‍👩‍👧‍👦 (11 UTF-16 code units)
        String family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 15; i++) {
            sb.append("x");
        }
        sb.append(family);
        sb.append("trailing_content_here");
        String text = sb.toString();

        // Hard limit 20 falls squarely inside the ZWJ family emoji (15..26)
        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, null, 20);
        assertTrue(chunks.size() >= 2);
        StringBuilder joined = new StringBuilder();
        for (AutoSplitEngine.Chunk c : chunks) {
            assertTrue("Chunk exceeded limit", c.text.length() <= 20);
            // Verify no lone surrogate at chunk boundaries
            assertFalse(Character.isHighSurrogate(c.text.charAt(c.text.length() - 1)));
            assertFalse(Character.isLowSurrogate(c.text.charAt(0)));
            joined.append(c.text);
        }
        assertEquals(text, joined.toString());
        // The intact ZWJ family sequence must appear unbroken in one of the chunks
        boolean foundIntact = false;
        for (AutoSplitEngine.Chunk c : chunks) {
            if (c.text.contains(family)) {
                foundIntact = true;
                break;
            }
        }
        assertTrue("ZWJ family emoji must not be split across chunks", foundIntact);
    }

    @Test
    public void splittableFormattingEntitiesReSliceCleanlyWithValidBounds() {
        // Bold span covering entire multi-chunk text
        String text = "Alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi omicron pi";
        List<AutoSplitEngine.EntitySpan> spans = Collections.singletonList(
                new AutoSplitEngine.EntitySpan(0, 0, text.length(), false, false));

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, spans, 30);
        assertTrue(chunks.size() >= 3);
        for (AutoSplitEngine.Chunk c : chunks) {
            assertTrue(c.text.length() <= 30);
            assertEquals("Each chunk must carry its re-sliced Bold entity", 1, c.entities.size());
            AutoSplitEngine.SlicedEntity se = c.entities.get(0);
            assertEquals(0, se.originalIndex);
            assertEquals(0, se.offset);
            assertEquals(c.text.length(), se.length);
        }
    }

    @Test
    public void atomicEntitiesLikeUrlsAndCustomEmojisAreNeverBisected() {
        String prefix = "Check out this link: "; // 21 chars
        String url = "https://example.com/very/long/path"; // 34 chars (offset 21..55)
        String suffix = " and enjoy!";
        String text = prefix + url + suffix;

        List<AutoSplitEngine.EntitySpan> spans = Collections.singletonList(
                new AutoSplitEngine.EntitySpan(0, prefix.length(), url.length(), true, false));

        // Limit 40 falls right inside the URL
        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, spans, 40);
        assertTrue(chunks.size() >= 2);
        boolean urlIntact = false;
        for (AutoSplitEngine.Chunk c : chunks) {
            if (c.text.contains(url)) {
                urlIntact = true;
                assertEquals(1, c.entities.size());
                int idx = c.text.indexOf(url);
                assertEquals(idx, c.entities.get(0).offset);
                assertEquals(url.length(), c.entities.get(0).length);
            }
        }
        assertTrue("Atomic URL entity must stay intact in a single chunk", urlIntact);
    }

    @Test
    public void customEmojiSpaceFallbackIsNotTrimmedAway() {
        // Custom emoji placed on whitespace or edge char must not be stripped by whitespace trimming
        String text = "Hello world here    \nNext line continues here right now";
        int ceOffset = 16; // space char covered by custom emoji
        List<AutoSplitEngine.EntitySpan> spans = Arrays.asList(
                new AutoSplitEngine.EntitySpan(0, ceOffset, 2, true, true));

        List<AutoSplitEngine.Chunk> chunks = AutoSplitEngine.split(text, spans, 22);
        assertTrue(chunks.size() >= 2);
        boolean foundCe = false;
        for (AutoSplitEngine.Chunk c : chunks) {
            for (AutoSplitEngine.SlicedEntity se : c.entities) {
                if (se.originalIndex == 0) {
                    assertEquals(2, se.length);
                    assertTrue(se.offset >= 0 && se.offset + se.length <= c.text.length());
                    foundCe = true;
                }
            }
        }
        assertTrue("Custom emoji span must survive chunk trimming intact", foundCe);
    }

    @Test
    public void configNormalizationAndSummaryFormatting() {
        AutoSplitConfig.State raw = new AutoSplitConfig.State();
        raw.enabled = true;
        raw.maxChunkLength = 100; // below min 500
        raw.chunkDelayMs = 9999; // above max 3000

        AutoSplitConfig.State norm = AutoSplitConfig.normalize(raw);
        assertEquals(AutoSplitConfig.MIN_CHUNK_LENGTH, norm.maxChunkLength);
        assertEquals(AutoSplitConfig.MAX_CHUNK_DELAY_MS, norm.chunkDelayMs);

        raw.maxChunkLength = 10000;
        raw.chunkDelayMs = -50;
        norm = AutoSplitConfig.normalize(raw);
        assertEquals(AutoSplitConfig.MAX_CHUNK_LENGTH, norm.maxChunkLength);
        assertEquals(0, norm.chunkDelayMs);

        assertEquals("Off", AutoSplitConfig.formatSummaryLabel(new AutoSplitConfig.State(), "Off", "Instant"));
        assertEquals("4096 · Instant", AutoSplitConfig.formatSummaryLabel(norm, "Off", "Instant"));

        norm.chunkDelayMs = 250;
        assertEquals("4096 · 250ms", AutoSplitConfig.formatSummaryLabel(norm, "Off", "Instant"));

        norm.chunkDelayMs = 1000;
        assertEquals("4096 · 1s", AutoSplitConfig.formatSummaryLabel(norm, "Off", "Instant"));

        AutoSplitConfig.State roundTrip = AutoSplitConfig.parse(AutoSplitConfig.serialize(norm));
        assertTrue(roundTrip.enabled);
        assertEquals(4096, roundTrip.maxChunkLength);
        assertEquals(1000, roundTrip.chunkDelayMs);
    }

    @Test
    public void bypassSetEvictsFifoWithoutDroppingRecentEntries() {
        List<Object> objs = new ArrayList<>();
        for (int i = 0; i < 130; i++) {
            Object o = new Object();
            objs.add(o);
            AutoSplitHooks.markBypass(o);
        }
        assertEquals(128, AutoSplitHooks.getBypassCountForTest());
        // Oldest two entries were evicted FIFO while recent entries survived
        assertFalse(AutoSplitHooks.consumeBypass(objs.get(0)));
        assertFalse(AutoSplitHooks.consumeBypass(objs.get(1)));
        assertTrue(AutoSplitHooks.consumeBypass(objs.get(2)));
        assertTrue(AutoSplitHooks.consumeBypass(objs.get(129)));
        for (int i = 3; i < 129; i++) {
            assertTrue(AutoSplitHooks.consumeBypass(objs.get(i)));
        }
        assertEquals(0, AutoSplitHooks.getBypassCountForTest());
    }
}
