package com.magiii.televipnext.features.ai.media;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiProtocol;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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

    @Test
    public void deepSeekHostAndTransportAndUrlNormalization() {
        assertTrue(AiSttEngine.isDeepSeekHost("api.deepseek.com"));
        assertTrue(AiSttEngine.isDeepSeekHost("https://api.deepseek.com/v1"));
        assertTrue(AiSttEngine.isDeepSeekHost("https://api.deepseek.com/anthropic"));
        assertTrue(AiSttEngine.isDeepSeekHost("https://SUB.DEEPSEEK.COM/v1"));
        assertFalse(AiSttEngine.isDeepSeekHost("https://api.openai.com/v1"));
        assertFalse(AiSttEngine.isDeepSeekHost("https://evil-deepseek.com/v1"));
        assertFalse(AiSttEngine.isDeepSeekHost("https://api.deepseek.com.evil.tld/v1"));
        assertFalse(AiSttEngine.isDeepSeekHost(""));
        assertFalse(AiSttEngine.isDeepSeekHost(null));

        assertEquals(AiSttEngine.SttTransport.GEMINI_NATIVE,
                AiSttEngine.resolveTransport(AiProtocol.GEMINI_NATIVE, "https://api.deepseek.com/v1"));
        assertEquals(AiSttEngine.SttTransport.DEEPSEEK_ASR,
                AiSttEngine.resolveTransport(AiProtocol.OPENAI_CHAT_COMPLETIONS, "https://api.deepseek.com/v1"));
        assertEquals(AiSttEngine.SttTransport.DEEPSEEK_ASR,
                AiSttEngine.resolveTransport(AiProtocol.ANTHROPIC, "https://api.deepseek.com/anthropic"));
        assertEquals(AiSttEngine.SttTransport.OPENAI_AUDIO,
                AiSttEngine.resolveTransport(AiProtocol.OPENAI_CHAT_COMPLETIONS, "https://api.openai.com/v1"));

        assertEquals("https://api.deepseek.com/v1/tools/asr",
                AiSttEngine.buildDeepSeekAsrUrl("https://api.deepseek.com"));
        assertEquals("https://api.deepseek.com/v1/tools/asr",
                AiSttEngine.buildDeepSeekAsrUrl("https://api.deepseek.com/v1"));
        assertEquals("https://api.deepseek.com/v1/tools/asr",
                AiSttEngine.buildDeepSeekAsrUrl("https://api.deepseek.com/v1/"));
        assertEquals("https://api.deepseek.com/v1/tools/asr",
                AiSttEngine.buildDeepSeekAsrUrl("https://api.deepseek.com/v1/chat/completions"));
        assertEquals("https://api.deepseek.com/v1/tools/asr",
                AiSttEngine.buildDeepSeekAsrUrl("https://api.deepseek.com/anthropic"));
        assertEquals("https://api.deepseek.com/v1/tools/asr",
                AiSttEngine.buildDeepSeekAsrUrl("https://api.deepseek.com/v1/tools/asr"));
    }

    @Test
    public void deepSeekAsrRequestBodyContainsOnlyFileAndParsesResponse() throws Exception {
        File tmpOgg = Files.createTempFile("televip_ds_req_", ".ogg").toFile();
        try {
            byte[] oggBytes = "OggS\0\0\0\0\0\0\0\0payload".getBytes(StandardCharsets.ISO_8859_1);
            Files.write(tmpOgg.toPath(), oggBytes);

            RequestBody body = AiSttEngine.buildDeepSeekAsrRequestBody(tmpOgg, "voice.ogg", "audio/ogg");
            Buffer buf = new Buffer();
            body.writeTo(buf);
            String raw = buf.readString(StandardCharsets.ISO_8859_1);
            assertTrue(raw.contains("name=\"file\""));
            assertTrue(raw.contains("filename=\"voice.ogg\""));
            assertFalse(raw.contains("name=\"model\""));
            assertFalse(raw.contains("name=\"response_format\""));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmpOgg.delete();
        }

        String deepSeekJson = "{\"request_id\":\"0b8c1c7e-3c0e-4d0f-9d3a-5f2a6f7e8b90\","
                + "\"text\":\"What is the weather like in Shanghai today?\","
                + "\"duration_ms\":3200}";
        assertEquals("What is the weather like in Shanghai today?",
                AiSttEngine.parseOpenAiTranscriptionResponse(deepSeekJson));
    }

    @Test
    public void isDeepSeekNativeAudioFileChecksMagicHeaders() throws Exception {
        File ogg = Files.createTempFile("televip_ds_ogg_", ".bin").toFile();
        File wav = Files.createTempFile("televip_ds_wav_", ".bin").toFile();
        File mp4 = Files.createTempFile("televip_ds_mp4_", ".ogg").toFile();
        try {
            Files.write(ogg.toPath(), "OggS\0\0\0\0\0\0\0\0".getBytes(StandardCharsets.ISO_8859_1));
            Files.write(wav.toPath(), "RIFF\0\0\0\0WAVE".getBytes(StandardCharsets.ISO_8859_1));
            Files.write(mp4.toPath(), "\0\0\0\u0018ftypmp42".getBytes(StandardCharsets.ISO_8859_1));

            assertTrue(AiSttEngine.isDeepSeekNativeAudioFile(ogg));
            assertTrue(AiSttEngine.isDeepSeekNativeAudioFile(wav));
            assertFalse("MP4 disguised with .ogg extension must be rejected by magic check",
                    AiSttEngine.isDeepSeekNativeAudioFile(mp4));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            ogg.delete();
            //noinspection ResultOfMethodCallIgnored
            wav.delete();
            //noinspection ResultOfMethodCallIgnored
            mp4.delete();
        }
    }

    @Test
    public void wavEncoderBuildsExactRiffHeaderDownmixesAndResamples() throws Exception {
        assertTrue(AiAudioWavEncoder.isSupportedDeepSeekWavSampleRate(16000));
        assertTrue(AiAudioWavEncoder.isSupportedDeepSeekWavSampleRate(48000));
        assertFalse(AiAudioWavEncoder.isSupportedDeepSeekWavSampleRate(12345));
        assertEquals(16000, AiAudioWavEncoder.nearestDeepSeekWavSampleRate(0));
        assertEquals(16000, AiAudioWavEncoder.nearestDeepSeekWavSampleRate(15500));
        assertEquals(44100, AiAudioWavEncoder.nearestDeepSeekWavSampleRate(45000));

        // Stereo 2 frames: (1000, 3000) -> 2000; (-2000, -4000) -> -3000
        byte[] stereo = new byte[8];
        ByteBuffer.wrap(stereo).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 1000).putShort((short) 3000)
                .putShort((short) -2000).putShort((short) -4000);
        byte[] mono = AiAudioWavEncoder.downmixToMono16BitPcm(stereo, stereo.length, 2);
        assertEquals(4, mono.length);
        ByteBuffer monoBuf = ByteBuffer.wrap(mono).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(2000, monoBuf.getShort());
        assertEquals(-3000, monoBuf.getShort());

        // Resample 48 kHz (480 samples) -> 16 kHz (160 samples)
        byte[] pcm48k = new byte[480 * 2];
        ByteBuffer p48 = ByteBuffer.wrap(pcm48k).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 480; i++) {
            p48.putShort((short) (i * 10));
        }
        byte[] pcm16k = AiAudioWavEncoder.resampleMono16BitPcm(pcm48k, pcm48k.length, 48000, 16000);
        assertEquals(160 * 2, pcm16k.length);
        ByteBuffer p16 = ByteBuffer.wrap(pcm16k).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0, p16.getShort(0));
        assertEquals(30, p16.getShort(2));

        // Exact 44-byte RIFF/WAVE header verification
        File tmpWav = Files.createTempFile("televip_ds_wavout_", ".wav").toFile();
        try {
            AiAudioWavEncoder.writeWavFile(tmpWav, pcm16k, 16000);
            byte[] all = Files.readAllBytes(tmpWav.toPath());
            assertEquals(44 + pcm16k.length, all.length);
            ByteBuffer hdr = ByteBuffer.wrap(all, 0, 44).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals("RIFF", new String(all, 0, 4, StandardCharsets.US_ASCII));
            assertEquals(36 + pcm16k.length, hdr.getInt(4));
            assertEquals("WAVE", new String(all, 8, 4, StandardCharsets.US_ASCII));
            assertEquals("fmt ", new String(all, 12, 4, StandardCharsets.US_ASCII));
            assertEquals(16, hdr.getInt(16));
            assertEquals(1, hdr.getShort(20));
            assertEquals(1, hdr.getShort(22));
            assertEquals(16000, hdr.getInt(24));
            assertEquals(32000, hdr.getInt(28));
            assertEquals(2, hdr.getShort(32));
            assertEquals(16, hdr.getShort(34));
            assertEquals("data", new String(all, 36, 4, StandardCharsets.US_ASCII));
            assertEquals(pcm16k.length, hdr.getInt(40));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmpWav.delete();
        }
    }
}
