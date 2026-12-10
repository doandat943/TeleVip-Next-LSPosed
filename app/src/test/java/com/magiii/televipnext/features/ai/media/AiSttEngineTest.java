package com.magiii.televipnext.features.ai.media;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AiSttEngineTest {

    @Test
    public void buildOpenAiAudioTranscriptionsUrl_normalizesStandardEndpoints() {
        assertEquals("https://api.openai.com/v1/audio/transcriptions",
                AiSttEngine.buildOpenAiAudioTranscriptionsUrl("https://api.openai.com/v1"));
        assertEquals("https://api.openai.com/v1/audio/transcriptions",
                AiSttEngine.buildOpenAiAudioTranscriptionsUrl("https://api.openai.com/v1/responses/"));
        assertEquals("https://custom.local/v1/audio/transcriptions",
                AiSttEngine.buildOpenAiAudioTranscriptionsUrl("https://custom.local/v1/audio/transcriptions"));
    }

    @Test
    public void inferAudioMimeType_andVideoContainerDetection() {
        assertEquals("audio/ogg", AiSttEngine.inferAudioMimeType("voice_123.ogg"));
        assertEquals("audio/mp4", AiSttEngine.inferAudioMimeType("track.m4a"));
        assertEquals("audio/mpeg", AiSttEngine.inferAudioMimeType("clip.mp3"));
        assertTrue(AiSttEngine.isVideoContainerFile(new File("/tmp/round_note.mp4")));
        assertFalse(AiSttEngine.isVideoContainerFile(new File("/tmp/voice.ogg")));
    }

    @Test
    public void buildAndParseGeminiAudioRequestAndResponse() {
        String req = AiSttEngine.buildGeminiAudioRequestJson("audio/ogg", "hello".getBytes(StandardCharsets.UTF_8));
        assertTrue(req.contains("\"mimeType\":\"audio/ogg\""));
        assertTrue(req.contains("\"inlineData\""));
        assertTrue(req.contains("aGVsbG8="));

        String geminiResp = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Xin chào mọi người!\"}]}}]}";
        assertEquals("Xin chào mọi người!", AiSttEngine.parseGeminiTranscriptionResponse(geminiResp));

        String openAiResp = "{\"text\":\"Hello from Whisper\"}";
        assertEquals("Hello from Whisper", AiSttEngine.parseOpenAiTranscriptionResponse(openAiResp));
    }
}
