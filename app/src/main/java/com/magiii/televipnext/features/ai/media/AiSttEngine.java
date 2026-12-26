package com.magiii.televipnext.features.ai.media;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.features.ai.core.AiCallHandle;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiHttpClient;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiProtocol;
import com.magiii.televipnext.features.ai.core.AiProtocolCodec;
import com.magiii.televipnext.features.ai.core.AiResolvedModel;
import com.magiii.televipnext.features.ai.core.AiSseParser;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSink;

/**
 * Standard-protocol Speech-to-Text engine supporting:
 * <ul>
 *     <li><b>OpenAI Audio API</b> ({@code POST {base}/audio/transcriptions} multipart upload) for
 *         OpenAI-compatible providers.</li>
 *     <li><b>DeepSeek ASR API</b> ({@code POST {base}/tools/asr} multipart {@code file}-only upload)
 *         for DeepSeek endpoints, passing Ogg Opus/WAV directly and converting other audio/video notes
 *         to 16 kHz mono 16-bit PCM WAV.</li>
 *     <li><b>Google Gemini Native Audio</b> ({@code :generateContent} with streaming Base64 {@code inlineData})
 *         for {@link AiProtocol#GEMINI_NATIVE} profiles.</li>
 * </ul>
 * Automatically strips video frames from round video notes ({@code .mp4}) into a temporary
 * {@code .m4a} audio track using Android's built-in {@link MediaExtractor} + {@link MediaMuxer}
 * and guarantees cleanup of temp files in {@code finally}.
 */
public final class AiSttEngine {

    public enum SttTransport {
        OPENAI_AUDIO,
        GEMINI_NATIVE,
        DEEPSEEK_ASR
    }

    private static final long MAX_AUDIO_BYTES = 24L * 1024L * 1024L;
    private static final long MAX_GEMINI_AUDIO_BYTES = 14L * 1024L * 1024L;
    private static final long MAX_DEEPSEEK_AUDIO_BYTES = 8L * 1024L * 1024L;
    private static final String DEEPSEEK_ASR_MODEL_LABEL = "deepseek-asr";
    private static final String GEMINI_TRANSCRIBE_PROMPT =
            "Transcribe this audio accurately verbatim in the spoken language. "
                    + "Preserve punctuation naturally. Output ONLY the transcript text.";

    public static final class SttResult {
        public final String transcript;
        public final String model;
        public final long latencyMs;

        public SttResult(String transcript, String model, long latencyMs) {
            this.transcript = transcript != null ? transcript.trim() : "";
            this.model = model != null ? model : "";
            this.latencyMs = Math.max(0L, latencyMs);
        }
    }

    private AiSttEngine() {}

    // =========================================================================
    // Pure-Java URL, MIME, and Payload helpers (JVM unit-testable)
    // =========================================================================

    public static String buildOpenAiAudioTranscriptionsUrl(String rawBaseUrl) {
        String base = AiModelUtil.normalizeBaseUrl(rawBaseUrl, AiProtocol.OPENAI_RESPONSES);
        return base.endsWith("/audio/transcriptions") ? base : (base + "/audio/transcriptions");
    }

    public static boolean isDeepSeekHost(String rawBaseUrl) {
        if (rawBaseUrl == null) return false;
        String trimmed = rawBaseUrl.trim();
        if (trimmed.isEmpty()) return false;
        String candidate = trimmed.contains("://") ? trimmed : ("https://" + trimmed);
        try {
            String host = URI.create(candidate).getHost();
            if (host == null || host.isEmpty()) return false;
            String lower = host.toLowerCase(Locale.US);
            return "api.deepseek.com".equals(lower) || lower.endsWith(".deepseek.com");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static SttTransport resolveTransport(AiProtocol proto, String rawBaseUrl) {
        if (proto == AiProtocol.GEMINI_NATIVE) {
            return SttTransport.GEMINI_NATIVE;
        }
        if (isDeepSeekHost(rawBaseUrl)) {
            return SttTransport.DEEPSEEK_ASR;
        }
        return SttTransport.OPENAI_AUDIO;
    }

    public static String buildDeepSeekAsrUrl(String rawBaseUrl) {
        String base = AiModelUtil.normalizeBaseUrl(rawBaseUrl, AiProtocol.OPENAI_CHAT_COMPLETIONS);
        String lower = base.toLowerCase(Locale.US);
        if (lower.endsWith("/anthropic")) {
            base = base.substring(0, base.length() - "/anthropic".length());
            while (base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }
            lower = base.toLowerCase(Locale.US);
        }
        if (lower.endsWith("/tools/asr")) {
            return base;
        }
        if (lower.endsWith("/v1") || lower.endsWith("/beta")) {
            return base + "/tools/asr";
        }
        return base + "/v1/tools/asr";
    }

    public static boolean isDeepSeekNativeAudioFile(File file) {
        if (file == null) return false;
        if (file.isFile() && file.length() >= 12L) {
            byte[] head = new byte[12];
            try (FileInputStream fis = new FileInputStream(file)) {
                int read = fis.read(head);
                if (read >= 12) {
                    return isDeepSeekNativeAudioHeader(head);
                }
            } catch (Throwable ignored) {}
        }
        String lower = file.getName().toLowerCase(Locale.US);
        return lower.endsWith(".ogg") || lower.endsWith(".oga")
                || lower.endsWith(".opus") || lower.endsWith(".wav");
    }

    static boolean isDeepSeekNativeAudioHeader(byte[] head) {
        if (head == null || head.length < 4) return false;
        if (head[0] == 'O' && head[1] == 'g' && head[2] == 'g' && head[3] == 'S') {
            return true;
        }
        return head.length >= 12
                && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'A' && head[10] == 'V' && head[11] == 'E';
    }

    static RequestBody buildDeepSeekAsrRequestBody(File audioFile, String uploadName, String mimeType) {
        String safeMime = mimeType != null ? mimeType : "audio/ogg";
        return new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", uploadName,
                        RequestBody.create(audioFile, MediaType.parse(safeMime)))
                .build();
    }

    public static String inferAudioMimeType(String fileName) {
        String lower = fileName != null ? fileName.toLowerCase(Locale.US) : "";
        if (lower.endsWith(".ogg") || lower.endsWith(".oga") || lower.endsWith(".opus")) {
            return "audio/ogg";
        }
        if (lower.endsWith(".m4a")) {
            return "audio/mp4";
        }
        if (lower.endsWith(".mp4")) {
            return "video/mp4";
        }
        if (lower.endsWith(".mov")) {
            return "video/quicktime";
        }
        if (lower.endsWith(".mkv")) {
            return "video/x-matroska";
        }
        if (lower.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (lower.endsWith(".wav")) {
            return "audio/wav";
        }
        if (lower.endsWith(".webm")) {
            return "audio/webm";
        }
        if (lower.endsWith(".flac")) {
            return "audio/flac";
        }
        return "audio/ogg";
    }

    public static String normalizeOpenAiUploadFileName(String rawName, String mimeType) {
        String trimmed = rawName != null ? rawName.trim() : "";
        if (trimmed.isEmpty()) {
            return "voice" + extensionForMime(mimeType);
        }
        String lower = trimmed.toLowerCase(Locale.US);
        if (lower.endsWith(".ogg") || lower.endsWith(".m4a") || lower.endsWith(".mp4")
                || lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".webm")
                || lower.endsWith(".flac") || lower.endsWith(".mpeg") || lower.endsWith(".mpga")) {
            return trimmed;
        }
        if (lower.endsWith(".oga")) {
            return trimmed.substring(0, trimmed.length() - 4) + ".ogg";
        }
        if (lower.endsWith(".opus")) {
            return trimmed.substring(0, trimmed.length() - 5) + ".ogg";
        }
        int dot = trimmed.lastIndexOf('.');
        String base = dot > 0 ? trimmed.substring(0, dot) : trimmed;
        return base + extensionForMime(mimeType);
    }

    private static String extensionForMime(String mimeType) {
        String lower = mimeType != null ? mimeType.trim().toLowerCase(Locale.US) : "";
        if ("video/mp4".equals(lower)) return ".mp4";
        if ("audio/mp4".equals(lower)) return ".m4a";
        if ("audio/mpeg".equals(lower)) return ".mp3";
        if ("audio/wav".equals(lower)) return ".wav";
        if ("audio/webm".equals(lower)) return ".webm";
        if ("audio/flac".equals(lower)) return ".flac";
        return ".ogg";
    }

    public static boolean isVideoContainerFile(File file) {
        if (file == null) return false;
        String lower = file.getName().toLowerCase(Locale.US);
        return lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".mkv");
    }

    public static String parseOpenAiTranscriptionResponse(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return "";
        try {
            JsonElement el = JsonParser.parseString(rawJson.trim());
            if (el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                if (obj.has("text") && obj.get("text").isJsonPrimitive()) {
                    return obj.get("text").getAsString().trim();
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    public static String parseGeminiTranscriptionResponse(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return "";
        try {
            JsonElement el = JsonParser.parseString(rawJson.trim());
            if (!el.isJsonObject()) return "";
            StringBuilder text = new StringBuilder();
            StringBuilder thinking = new StringBuilder();
            AiSseParser.extractNonStreamingFields(
                    el.getAsJsonObject(), AiProtocol.GEMINI_NATIVE, text, thinking, new int[2]);
            return text.toString().trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    // =========================================================================
    // Runtime Transcription & Video-Note Audio Demuxing
    // =========================================================================

    public static SttResult transcribeFile(
            File sourceFile,
            File tempCacheDir,
            AiResolvedModel modelOverride,
            boolean localOnly,
            AiCallHandle handle) throws IOException {
        if (sourceFile == null || !sourceFile.isFile() || sourceFile.length() <= 0L) {
            throw new IOException("Audio file is missing or not downloaded yet");
        }
        if (handle != null && handle.isCancelled()) {
            throw new IOException("Cancelled");
        }
        AiResolvedModel resolved = (modelOverride != null && modelOverride.isReady())
                ? modelOverride
                : AiConfig.resolveModel(AiTaskSlot.AUDIO_STT);
        if (resolved == null || !resolved.isReady()) {
            throw new IOException("No AI model configured for Audio / STT");
        }
        if (localOnly && !resolved.isLocalEndpoint()) {
            throw new IOException("Blocked by AI privacy guard: local STT endpoint required");
        }
        AiProtocol proto = resolved.resolveProtocol();
        SttTransport transport = resolveTransport(proto, resolved.getBaseUrl());
        if (proto == AiProtocol.ANTHROPIC && transport != SttTransport.DEEPSEEK_ASR) {
            throw new IOException("Anthropic Messages API does not accept raw audio; assign an OpenAI or Google Gemini model to the Audio / STT slot");
        }

        File audioToUpload = sourceFile;
        File tempExtracted = null;
        long startNs = System.nanoTime();
        try {
            if (transport == SttTransport.DEEPSEEK_ASR) {
                if (!isDeepSeekNativeAudioFile(sourceFile)) {
                    tempExtracted = AiAudioWavEncoder.decodeAudioTrackToTempWav16kMono(
                            sourceFile, tempCacheDir, MAX_DEEPSEEK_AUDIO_BYTES, handle);
                    if (handle != null && handle.isCancelled()) {
                        throw new IOException("Cancelled");
                    }
                    if (tempExtracted == null) {
                        throw new IOException("Failed to convert audio to WAV for DeepSeek ASR");
                    }
                    audioToUpload = tempExtracted;
                }
            } else if (isVideoContainerFile(sourceFile)) {
                tempExtracted = extractAudioTrackToTempM4a(sourceFile, tempCacheDir, handle);
                if (tempExtracted != null) {
                    audioToUpload = tempExtracted;
                }
            }
            long maxAllowedBytes = transport == SttTransport.DEEPSEEK_ASR
                    ? MAX_DEEPSEEK_AUDIO_BYTES
                    : (transport == SttTransport.GEMINI_NATIVE ? MAX_GEMINI_AUDIO_BYTES : MAX_AUDIO_BYTES);
            if (audioToUpload.length() > maxAllowedBytes) {
                if (transport == SttTransport.DEEPSEEK_ASR) {
                    throw new IOException("Audio exceeds 8 MB DeepSeek ASR upload limit");
                }
                throw new IOException(transport == SttTransport.GEMINI_NATIVE
                        ? "Audio exceeds 14 MB Gemini inline upload limit"
                        : "Audio exceeds 24 MB upload limit");
            }
            if (handle != null && handle.isCancelled()) {
                throw new IOException("Cancelled");
            }

            String mime = inferAudioMimeType(audioToUpload.getName());
            String transcript = executeSttRequest(resolved, transport, audioToUpload, mime, handle);

            long latencyMs = (System.nanoTime() - startNs) / 1_000_000L;
            String modelLabel = resolved.getModelId();
            if (transport == SttTransport.DEEPSEEK_ASR && (modelLabel == null || modelLabel.isEmpty())) {
                modelLabel = DEEPSEEK_ASR_MODEL_LABEL;
            }
            return new SttResult(transcript, modelLabel, latencyMs);
        } finally {
            if (tempExtracted != null && tempExtracted.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempExtracted.delete();
            }
        }
    }

    private static String executeSttRequest(
            AiResolvedModel resolved,
            SttTransport transport,
            File audioFile,
            String mime,
            AiCallHandle handle) throws IOException {
        boolean isGemini = transport == SttTransport.GEMINI_NATIVE;
        boolean isDeepSeek = transport == SttTransport.DEEPSEEK_ASR;
        String url;
        if (isGemini) {
            url = AiProtocolCodec.buildCompletionEndpointUrl(
                    resolved.getBaseUrl(), AiProtocol.GEMINI_NATIVE, resolved.getModelId(), false);
        } else if (isDeepSeek) {
            url = buildDeepSeekAsrUrl(resolved.getBaseUrl());
        } else {
            url = buildOpenAiAudioTranscriptionsUrl(resolved.getBaseUrl());
        }
        String model = !resolved.getModelId().isEmpty() ? resolved.getModelId() : "whisper-1";
        String safeMime = mime != null ? mime : "audio/ogg";
        OkHttpClient client = AiHttpClient.getAudioHttpClient();
        AiProtocol authProto = isDeepSeek ? AiProtocol.OPENAI_CHAT_COMPLETIONS : resolved.resolveProtocol();

        return AiHttpClient.executeWithKeyRotation(resolved.provider, handle, false, apiKey -> {
            String uploadName = normalizeOpenAiUploadFileName(audioFile.getName(), safeMime);
            RequestBody body;
            if (isGemini) {
                body = createStreamingGeminiAudioRequestBody(safeMime, audioFile, handle);
            } else if (isDeepSeek) {
                body = buildDeepSeekAsrRequestBody(audioFile, uploadName, safeMime);
            } else {
                body = new MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("model", model)
                        .addFormDataPart("response_format", "json")
                        .addFormDataPart("file", uploadName,
                                RequestBody.create(audioFile, MediaType.parse(safeMime)))
                        .build();
            }

            Request.Builder rb = new Request.Builder()
                    .url(url)
                    .header("User-Agent", AiHttpClient.USER_AGENT)
                    .post(body);
            AiHttpClient.applyAuthHeaders(rb, authProto, apiKey);
            AiHttpClient.applyExtraHeaders(rb, resolved.getExtraHeadersJson());

            Call call = client.newCall(rb.build());
            if (handle != null) handle.attachCall(call);
            try (Response resp = call.execute()) {
                String respStr = AiHttpClient.readBoundedBody(resp.body(), AiHttpClient.MAX_JSON_BODY_BYTES);
                if (resp.isSuccessful()) {
                    return isGemini
                            ? parseGeminiTranscriptionResponse(respStr)
                            : parseOpenAiTranscriptionResponse(respStr);
                }
                int code = resp.code();
                String prefix = isGemini ? "Gemini STT HTTP " : (isDeepSeek ? "DeepSeek ASR HTTP " : "STT HTTP ");
                throw new AiHttpClient.HttpStatusException(
                        code, prefix + code + ": " + truncateErr(respStr), respStr, resolved.getProviderId());
            }
        });
    }

    /**
     * Streams the Gemini {@code generateContent} JSON request directly from {@code audioFile} in
     * fixed 24 KB chunks (divisible by 3 for padding-free Base64 streaming), keeping heap usage
     * under ~64 KB even for 24 MB audio files.
     */
    static RequestBody createStreamingGeminiAudioRequestBody(
            final String mimeType, final File audioFile, final AiCallHandle handle) {
        final String escapedMime = AiProtocolCodec.GSON.toJson(mimeType != null ? mimeType : "audio/ogg");
        final String promptJson = AiProtocolCodec.GSON.toJson(GEMINI_TRANSCRIBE_PROMPT);
        final byte[] prefix = ("{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":"
                + promptJson
                + "},{\"inlineData\":{\"mimeType\":"
                + escapedMime
                + ",\"data\":\"")
                .getBytes(StandardCharsets.UTF_8);
        final byte[] suffix = "\"}}]}]}".getBytes(StandardCharsets.UTF_8);

        return new RequestBody() {
            @Override
            public MediaType contentType() {
                return AiHttpClient.JSON_MEDIA;
            }

            @Override
            public long contentLength() {
                long fileLen = audioFile != null ? audioFile.length() : 0L;
                long b64Len = ((fileLen + 2L) / 3L) * 4L;
                return prefix.length + b64Len + suffix.length;
            }

            @Override
            public void writeTo(BufferedSink sink) throws IOException {
                sink.write(prefix);
                // Chunk size MUST be a multiple of 3 so intermediate chunks emit no '=' padding
                final int chunkSize = 24 * 1024;
                byte[] buf = new byte[chunkSize];
                Base64.Encoder encoder = Base64.getEncoder();
                try (FileInputStream fis = new FileInputStream(audioFile)) {
                    int buffered = 0;
                    while (true) {
                        if (handle != null && handle.isCancelled()) {
                            throw new IOException("Cancelled");
                        }
                        int read = fis.read(buf, buffered, buf.length - buffered);
                        if (read == -1) {
                            if (buffered > 0) {
                                byte[] tail = new byte[buffered];
                                System.arraycopy(buf, 0, tail, 0, buffered);
                                sink.write(encoder.encode(tail));
                            }
                            break;
                        }
                        buffered += read;
                        if (buffered == buf.length) {
                            sink.write(encoder.encode(buf));
                            buffered = 0;
                        }
                    }
                }
                sink.write(suffix);
                sink.flush();
            }
        };
    }

    /**
     * Extracts ONLY the audio track from an MP4 video note into a temporary {@code .m4a} file
     * without re-encoding, reducing upload payload size by ~90%.
     */
    public static File extractAudioTrackToTempM4a(File videoFile, File cacheDir) {
        return extractAudioTrackToTempM4a(videoFile, cacheDir, null);
    }

    public static File extractAudioTrackToTempM4a(File videoFile, File cacheDir, AiCallHandle handle) {
        if (videoFile == null || !videoFile.isFile()) return null;
        MediaExtractor extractor = null;
        MediaMuxer muxer = null;
        File outFile = null;
        boolean started = false;
        try {
            extractor = new MediaExtractor();
            extractor.setDataSource(videoFile.getAbsolutePath());
            int audioTrackIdx = -1;
            MediaFormat audioFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat fmt = extractor.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrackIdx = i;
                    audioFormat = fmt;
                    break;
                }
            }
            if (audioTrackIdx < 0 || audioFormat == null) return null;

            File dir = (cacheDir != null && cacheDir.isDirectory()) ? cacheDir : videoFile.getParentFile();
            outFile = File.createTempFile("tv_stt_", ".m4a", dir);
            extractor.selectTrack(audioTrackIdx);
            muxer = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int dstTrack = muxer.addTrack(audioFormat);
            muxer.start();
            started = true;

            ByteBuffer buf = ByteBuffer.allocate(256 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (true) {
                if (handle != null && handle.isCancelled()) {
                    if (outFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        outFile.delete();
                    }
                    return null;
                }
                int sampleSize = extractor.readSampleData(buf, 0);
                if (sampleSize < 0) break;
                info.offset = 0;
                info.size = sampleSize;
                info.presentationTimeUs = extractor.getSampleTime();
                info.flags = extractor.getSampleFlags();
                muxer.writeSampleData(dstTrack, buf, info);
                extractor.advance();
            }
            muxer.stop();
            started = false;
            if (outFile.length() <= 0L) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
                return null;
            }
            return outFile;
        } catch (Throwable ignored) {
            if (outFile != null && outFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
            return null;
        } finally {
            if (muxer != null) {
                try {
                    if (started) muxer.stop();
                } catch (Throwable ignored) {}
                try { muxer.release(); } catch (Throwable ignored) {}
            }
            if (extractor != null) {
                try { extractor.release(); } catch (Throwable ignored) {}
            }
        }
    }

    private static String truncateErr(String s) {
        if (s == null) return "";
        String clean = s.replace('\n', ' ').trim();
        return clean.length() > 160 ? clean.substring(0, 160) + "…" : clean;
    }
}
