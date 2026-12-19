package com.magiii.televipnext.features.ai.media;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.features.ai.core.AiCallHandle;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;

import okhttp3.RequestBody;
import okio.Buffer;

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
        assertEquals("https://api.openai.com/v1/audio/transcriptions",
                AiSttEngine.buildOpenAiAudioTranscriptionsUrl("https://api.openai.com/v1/chat/completions/"));
        assertEquals("https://custom.local/v1/audio/transcriptions",
                AiSttEngine.buildOpenAiAudioTranscriptionsUrl("https://custom.local/v1/audio/transcriptions"));
    }

    @Test
    public void inferAudioMimeType_andVideoContainerDetection() {
        assertEquals("audio/ogg", AiSttEngine.inferAudioMimeType("voice_123.ogg"));
        assertEquals("audio/ogg", AiSttEngine.inferAudioMimeType("voice_123.oga"));
        assertEquals("audio/ogg", AiSttEngine.inferAudioMimeType("voice_123.opus"));
        assertEquals("audio/mp4", AiSttEngine.inferAudioMimeType("track.m4a"));
        assertEquals("video/mp4", AiSttEngine.inferAudioMimeType("round_note.mp4"));
        assertEquals("audio/mpeg", AiSttEngine.inferAudioMimeType("clip.mp3"));
        assertTrue(AiSttEngine.isVideoContainerFile(new File("/tmp/round_note.mp4")));
        assertFalse(AiSttEngine.isVideoContainerFile(new File("/tmp/voice.ogg")));
    }

    @Test
    public void normalizeOpenAiUploadFileName_rewritesUnsupportedExtensionsAndMissingExtensions() {
        assertEquals("voice_123.ogg", AiSttEngine.normalizeOpenAiUploadFileName("voice_123.ogg", "audio/ogg"));
        assertEquals("voice_123.ogg", AiSttEngine.normalizeOpenAiUploadFileName("voice_123.oga", "audio/ogg"));
        assertEquals("voice_123.ogg", AiSttEngine.normalizeOpenAiUploadFileName("voice_123.opus", "audio/ogg"));
        assertEquals("539182736_1.ogg", AiSttEngine.normalizeOpenAiUploadFileName("539182736_1", "audio/ogg"));
        assertEquals("cached_audio.m4a", AiSttEngine.normalizeOpenAiUploadFileName("cached_audio.bin", "audio/mp4"));
        assertEquals("round_note.mp4", AiSttEngine.normalizeOpenAiUploadFileName("round_note.mp4", "video/mp4"));
        assertEquals("voice.ogg", AiSttEngine.normalizeOpenAiUploadFileName("", "audio/ogg"));
        assertEquals("voice.mp3", AiSttEngine.normalizeOpenAiUploadFileName(null, "audio/mpeg"));
    }

    @Test
    public void parseTranscriptionResponses_extractsTextAndRejectsNonJsonHtml() {
        String geminiResp = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Xin chào mọi người!\"}]}}]}";
        assertEquals("Xin chào mọi người!", AiSttEngine.parseGeminiTranscriptionResponse(geminiResp));

        String openAiResp = "{\"text\":\"Hello from Whisper\"}";
        assertEquals("Hello from Whisper", AiSttEngine.parseOpenAiTranscriptionResponse(openAiResp));
        assertEquals("", AiSttEngine.parseOpenAiTranscriptionResponse("<html>502 Bad Gateway</html>"));
    }

    @Test
    public void parseGeminiTranscriptionResponse_stripsThoughtParts() {
        String resp = "{\"candidates\":[{\"content\":{\"parts\":["
                + "{\"thought\":true,\"text\":\"Internal reasoning about audio\"},"
                + "{\"text\":\"Actual spoken transcript\"}"
                + "]}}]}";
        assertEquals("Actual spoken transcript", AiSttEngine.parseGeminiTranscriptionResponse(resp));
    }

    @Test
    public void streamingGeminiAudioRequestBody_emitsValidJsonAndExactBase64AcrossChunks() throws Exception {
        // Test >24KB (multiple streaming chunks) with a non-multiple-of-3 length (50,002 bytes)
        byte[] payload = new byte[50_002];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) ((i * 31 + 7) & 0xFF);
        }
        File tmpFile = Files.createTempFile("televip_stt_stream_", ".ogg").toFile();
        try {
            try (FileOutputStream fos = new FileOutputStream(tmpFile)) {
                fos.write(payload);
            }
            RequestBody body = AiSttEngine.createStreamingGeminiAudioRequestBody("audio/ogg", tmpFile, null);
            Buffer buf = new Buffer();
            body.writeTo(buf);
            String streamedJson = buf.readUtf8();
            assertEquals(body.contentLength(), streamedJson.getBytes(StandardCharsets.UTF_8).length);

            JsonObject root = JsonParser.parseString(streamedJson).getAsJsonObject();
            JsonObject inlineData = root.getAsJsonArray("contents").get(0).getAsJsonObject()
                    .getAsJsonArray("parts").get(1).getAsJsonObject()
                    .getAsJsonObject("inlineData");
            assertEquals("audio/ogg", inlineData.get("mimeType").getAsString());
            assertEquals(Base64.getEncoder().encodeToString(payload), inlineData.get("data").getAsString());

            AiCallHandle cancelledHandle = new AiCallHandle();
            cancelledHandle.cancel();
            RequestBody cancelledBody = AiSttEngine.createStreamingGeminiAudioRequestBody(
                    "audio/ogg", tmpFile, cancelledHandle);
            boolean threw = false;
            try {
                cancelledBody.writeTo(new Buffer());
            } catch (IOException expected) {
                threw = "Cancelled".equals(expected.getMessage());
            }
            assertTrue("Cancelled handle must abort streaming upload", threw);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmpFile.delete();
        }
    }
}
