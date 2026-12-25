package com.magiii.televipnext.features;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import com.magiii.televipnext.features.ai.ui.AiMarkdownFormatter;
import com.magiii.televipnext.features.connections.callrecord.CallAudioMixer;
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.translator.BubbleLangDetector;
import com.magiii.televipnext.features.translator.TranslatorConfig;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class Wave4RuntimePerfTest {

    @Test
    public void callAudioMixerMonoAndStereoSplitMultiChunkParity() throws IOException {
        List<Short> monoOut = new ArrayList<>();
        CallAudioMixer mono = new CallAudioMixer((samples, count) -> {
            for (int i = 0; i < count; i++) monoOut.add(samples[i]);
        }, CallRecordConfig.MIX_MONO);

        byte[] mic1 = pcm16Le(new short[]{1000, 2000, 3000, 4000});
        byte[] spk1 = pcm16Le(new short[]{500, -500, 100, -100});
        byte[] mic2 = pcm16Le(new short[]{30000, 30000});
        byte[] spk2 = pcm16Le(new short[]{10000, -10000});
        mono.onMicPcm(mic1, mic1.length, CallAudioMixer.OUT_RATE, 1);
        mono.onSpeakerPcm(spk1, spk1.length, CallAudioMixer.OUT_RATE, 1);
        mono.onMicPcm(mic2, mic2.length, CallAudioMixer.OUT_RATE, 1);
        mono.onSpeakerPcm(spk2, spk2.length, CallAudioMixer.OUT_RATE, 1);
        mono.flush();

        assertEquals(12L, mono.getWrittenFrames());
        assertEquals(12, monoOut.size());
        // Not primed yet (< PRIME_SAMPLES), so speaker frames emit first, then flushed mic frames
        assertEquals(500, monoOut.get(0).shortValue());
        assertEquals(-500, monoOut.get(1).shortValue());
        assertEquals(100, monoOut.get(2).shortValue());
        assertEquals(-100, monoOut.get(3).shortValue());
        assertEquals(10000, monoOut.get(4).shortValue());
        assertEquals(-10000, monoOut.get(5).shortValue());
        assertEquals(1000, monoOut.get(6).shortValue());
        assertEquals(2000, monoOut.get(7).shortValue());
        assertEquals(3000, monoOut.get(8).shortValue());
        assertEquals(4000, monoOut.get(9).shortValue());
        assertEquals(30000, monoOut.get(10).shortValue());
        assertEquals(30000, monoOut.get(11).shortValue());

        // Second mixer exercising primed multi-chunk mic+speaker overlap in stereo split
        List<Short> stereoOut = new ArrayList<>();
        CallAudioMixer stereo = new CallAudioMixer((samples, count) -> {
            for (int i = 0; i < count; i++) stereoOut.add(samples[i]);
        }, CallRecordConfig.MIX_STEREO_SPLIT);
        short[] primeMic = new short[2000];
        for (int i = 0; i < primeMic.length; i++) primeMic[i] = (short) (i + 1);
        byte[] primeBytes = pcm16Le(primeMic);
        stereo.onMicPcm(primeBytes, primeBytes.length, CallAudioMixer.OUT_RATE, 1);

        short[] spkChunk = new short[512];
        for (int i = 0; i < spkChunk.length; i++) spkChunk[i] = (short) (-i - 10);
        byte[] spkBytes = pcm16Le(spkChunk);
        stereo.onSpeakerPcm(spkBytes, spkBytes.length, CallAudioMixer.OUT_RATE, 1);
        stereo.onSpeakerPcm(spkBytes, spkBytes.length, CallAudioMixer.OUT_RATE, 1);
        stereo.flush();

        assertEquals(2000L, stereo.getWrittenFrames());
        assertEquals(4000, stereoOut.size());
        // Chunk 1: L = mic[0..511], R = spk[0..511]
        assertEquals(1, stereoOut.get(0).shortValue());
        assertEquals(-10, stereoOut.get(1).shortValue());
        assertEquals(512, stereoOut.get(511 * 2).shortValue());
        assertEquals(-521, stereoOut.get(511 * 2 + 1).shortValue());
        // Chunk 2 reuses scratch buffers: L = mic[512..1023], R = spk[0..511]
        assertEquals(513, stereoOut.get(512 * 2).shortValue());
        assertEquals(-10, stereoOut.get(512 * 2 + 1).shortValue());
        // Flushed tail: L = mic[1999], R = 0
        assertEquals(2000, stereoOut.get(1999 * 2).shortValue());
        assertEquals(0, stereoOut.get(1999 * 2 + 1).shortValue());
    }

    @Test
    public void markdownSplitStreamingSegmentsSplitsProseAndPreservesCodeAndTable() {
        String md = "First paragraph.\n\nSecond paragraph.\n\n```java\nint x = 1;\n```\n\n"
                + "| A | B |\n| --- | --- |\n| 1 | 2 |\n\nThird paragraph.\n\nFourth paragraph.";

        List<AiMarkdownFormatter.Segment> standard = AiMarkdownFormatter.splitSegments(md);
        List<AiMarkdownFormatter.Segment> streaming = AiMarkdownFormatter.splitStreamingSegments(md);

        assertEquals(4, standard.size());
        assertEquals(6, streaming.size());
        assertEquals(AiMarkdownFormatter.SegmentKind.PROSE, streaming.get(0).kind);
        assertEquals(1, streaming.get(0).proseBlocks.size());
        assertEquals("First paragraph.", streaming.get(0).proseBlocks.get(0).text);
        assertEquals(AiMarkdownFormatter.SegmentKind.PROSE, streaming.get(1).kind);
        assertEquals("Second paragraph.", streaming.get(1).proseBlocks.get(0).text);
        assertEquals(AiMarkdownFormatter.SegmentKind.CODE, streaming.get(2).kind);
        assertEquals("java", streaming.get(2).language);
        assertEquals(AiMarkdownFormatter.SegmentKind.TABLE, streaming.get(3).kind);
        assertEquals(2, streaming.get(3).tableRows.size());
        assertEquals(AiMarkdownFormatter.SegmentKind.PROSE, streaming.get(4).kind);
        assertEquals("Third paragraph.", streaming.get(4).proseBlocks.get(0).text);
        assertEquals(AiMarkdownFormatter.SegmentKind.PROSE, streaming.get(5).kind);
        assertEquals("Fourth paragraph.", streaming.get(5).proseBlocks.get(0).text);

        // Flatten streaming prose blocks and verify exact parity with splitSegments
        List<String> stdTexts = new ArrayList<>();
        for (AiMarkdownFormatter.Segment s : standard) {
            if (s.kind == AiMarkdownFormatter.SegmentKind.PROSE) {
                for (AiMarkdownFormatter.Block b : s.proseBlocks) stdTexts.add(b.text);
            }
        }
        List<String> streamTexts = new ArrayList<>();
        for (AiMarkdownFormatter.Segment s : streaming) {
            if (s.kind == AiMarkdownFormatter.SegmentKind.PROSE) {
                for (AiMarkdownFormatter.Block b : s.proseBlocks) streamTexts.add(b.text);
            }
        }
        assertArrayEquals(stdTexts.toArray(), streamTexts.toArray());
    }

    @Test
    public void bubbleLangDetectorEvaluateOfferMatchesWithAndWithoutUrls() {
        TranslatorConfig.State state = new TranslatorConfig.State();
        state.bubbleTranslateEnabled = true;
        state.alwaysShowTranslate = false;

        // URL-only text should be hidden
        assertEquals(
                BubbleLangDetector.OfferDecision.HIDE,
                BubbleLangDetector.evaluateOffer(state, "https://example.com/a/b", "", "", "en"));

        // Plain English vs text containing English + URL (both offered immediately without language gating)
        assertEquals(
                BubbleLangDetector.evaluateOffer(state, "Hello world from Paris", "en", null, "en"),
                BubbleLangDetector.evaluateOffer(state, "Hello https://example.com world from Paris", "en", null, "en"));
        assertEquals(
                BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(state, "Hello https://example.com world from Paris", "en", null, "en"));

        // Foreign Japanese script with URL should still offer immediately
        assertEquals(
                BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(state, "こんにちは https://example.com 世界", "", null, "en"));

        // Latin text without origLang/cachedLang offers immediately with URL (no PENDING)
        assertEquals(
                BubbleLangDetector.OfferDecision.OFFER,
                BubbleLangDetector.evaluateOffer(state, "Bonjour tout le monde https://example.com", "", null, "en"));
    }

    private static byte[] pcm16Le(short[] samples) {
        byte[] out = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            out[i * 2] = (byte) (samples[i] & 0xFF);
            out[i * 2 + 1] = (byte) ((samples[i] >>> 8) & 0xFF);
        }
        return out;
    }
}
