package com.magiii.televipnext.features.ai.media;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import com.magiii.televipnext.features.ai.core.AiCallHandle;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java 16-bit PCM WAV header/resampling helpers paired with an Android
 * {@link MediaExtractor} + {@link MediaCodec} decoder that converts non-Ogg/non-WAV
 * media (such as Telegram round video notes) into 16 kHz mono 16-bit PCM WAV for
 * DeepSeek ASR ({@code POST /v1/tools/asr}).
 */
public final class AiAudioWavEncoder {

    static final int[] DEEPSEEK_WAV_SAMPLE_RATES = {
            8000, 16000, 22050, 24000, 32000, 44100, 48000
    };
    static final int TARGET_SAMPLE_RATE = 16000;
    private static final int WAV_HEADER_BYTES = 44;
    private static final int BITS_PER_SAMPLE = 16;
    private static final long DECODE_TIMEOUT_US = 10_000L;

    private AiAudioWavEncoder() {}

    // =========================================================================
    // Pure-Java WAV / PCM-16 helpers (JVM unit-testable)
    // =========================================================================

    static boolean isSupportedDeepSeekWavSampleRate(int rate) {
        for (int supported : DEEPSEEK_WAV_SAMPLE_RATES) {
            if (supported == rate) return true;
        }
        return false;
    }

    static int nearestDeepSeekWavSampleRate(int rate) {
        if (rate <= 0) return TARGET_SAMPLE_RATE;
        int best = DEEPSEEK_WAV_SAMPLE_RATES[0];
        int bestDiff = Math.abs(rate - best);
        for (int i = 1; i < DEEPSEEK_WAV_SAMPLE_RATES.length; i++) {
            int candidate = DEEPSEEK_WAV_SAMPLE_RATES[i];
            int diff = Math.abs(rate - candidate);
            if (diff < bestDiff) {
                best = candidate;
                bestDiff = diff;
            }
        }
        return best;
    }

    static byte[] buildWavHeader(long pcmDataBytes, int sampleRate, int channels, int bitsPerSample) {
        long safeDataLen = Math.max(0L, pcmDataBytes);
        int safeRate = sampleRate > 0 ? sampleRate : TARGET_SAMPLE_RATE;
        int safeChannels = Math.max(1, channels);
        int safeBits = bitsPerSample > 0 ? bitsPerSample : BITS_PER_SAMPLE;
        int blockAlign = safeChannels * (safeBits / 8);
        long byteRate = (long) safeRate * blockAlign;
        long riffChunkSize = 36L + safeDataLen;

        byte[] header = new byte[WAV_HEADER_BYTES];
        ByteBuffer bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        bb.put((byte) 'R').put((byte) 'I').put((byte) 'F').put((byte) 'F');
        bb.putInt((int) Math.min(riffChunkSize, 0xFFFF_FFFFL));
        bb.put((byte) 'W').put((byte) 'A').put((byte) 'V').put((byte) 'E');
        bb.put((byte) 'f').put((byte) 'm').put((byte) 't').put((byte) ' ');
        bb.putInt(16);
        bb.putShort((short) 1);
        bb.putShort((short) safeChannels);
        bb.putInt(safeRate);
        bb.putInt((int) byteRate);
        bb.putShort((short) blockAlign);
        bb.putShort((short) safeBits);
        bb.put((byte) 'd').put((byte) 'a').put((byte) 't').put((byte) 'a');
        bb.putInt((int) Math.min(safeDataLen, 0xFFFF_FFFFL));
        return header;
    }

    static byte[] downmixToMono16BitPcm(byte[] interleavedPcm, int length, int channels) {
        if (interleavedPcm == null || length <= 0) return new byte[0];
        int safeLen = Math.min(length, interleavedPcm.length);
        int safeChannels = Math.max(1, channels);
        if (safeChannels == 1) {
            int aligned = safeLen & ~1;
            byte[] copy = new byte[aligned];
            System.arraycopy(interleavedPcm, 0, copy, 0, aligned);
            return copy;
        }
        int frameBytes = safeChannels * 2;
        int frames = safeLen / frameBytes;
        byte[] out = new byte[frames * 2];
        for (int f = 0; f < frames; f++) {
            int base = f * frameBytes;
            int sum = 0;
            for (int c = 0; c < safeChannels; c++) {
                int off = base + c * 2;
                int sample = (short) ((interleavedPcm[off] & 0xFF) | (interleavedPcm[off + 1] << 8));
                sum += sample;
            }
            int avg = sum / safeChannels;
            if (avg > Short.MAX_VALUE) avg = Short.MAX_VALUE;
            else if (avg < Short.MIN_VALUE) avg = Short.MIN_VALUE;
            int outOff = f * 2;
            out[outOff] = (byte) (avg & 0xFF);
            out[outOff + 1] = (byte) ((avg >> 8) & 0xFF);
        }
        return out;
    }

    static byte[] floatPcmTo16BitPcm(byte[] floatBytes, int length) {
        if (floatBytes == null || length <= 0) return new byte[0];
        int safeLen = Math.min(length, floatBytes.length);
        int sampleCount = safeLen / 4;
        ByteBuffer in = ByteBuffer.wrap(floatBytes, 0, sampleCount * 4).order(ByteOrder.LITTLE_ENDIAN);
        byte[] out = new byte[sampleCount * 2];
        for (int i = 0; i < sampleCount; i++) {
            float v = in.getFloat();
            if (Float.isNaN(v)) v = 0f;
            if (v > 1f) v = 1f;
            else if (v < -1f) v = -1f;
            int s = Math.round(v * 32767f);
            if (s > Short.MAX_VALUE) s = Short.MAX_VALUE;
            else if (s < Short.MIN_VALUE) s = Short.MIN_VALUE;
            int off = i * 2;
            out[off] = (byte) (s & 0xFF);
            out[off + 1] = (byte) ((s >> 8) & 0xFF);
        }
        return out;
    }

    static byte[] resampleMono16BitPcm(byte[] monoPcm, int length, int srcRate, int dstRate) {
        if (monoPcm == null || length <= 0) return new byte[0];
        int safeLen = Math.min(length, monoPcm.length) & ~1;
        if (safeLen <= 0) return new byte[0];
        if (srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) {
            byte[] copy = new byte[safeLen];
            System.arraycopy(monoPcm, 0, copy, 0, safeLen);
            return copy;
        }
        int inSamples = safeLen / 2;
        int outSamples = Math.max(1, (int) Math.round(((double) inSamples * dstRate) / srcRate));
        byte[] out = new byte[outSamples * 2];
        double ratio = (double) srcRate / dstRate;
        for (int i = 0; i < outSamples; i++) {
            double srcPos = i * ratio;
            int idx0 = (int) srcPos;
            if (idx0 >= inSamples - 1) {
                idx0 = inSamples - 1;
                int off = idx0 * 2;
                out[i * 2] = monoPcm[off];
                out[i * 2 + 1] = monoPcm[off + 1];
                continue;
            }
            double frac = srcPos - idx0;
            int off0 = idx0 * 2;
            int off1 = off0 + 2;
            int s0 = (short) ((monoPcm[off0] & 0xFF) | (monoPcm[off0 + 1] << 8));
            int s1 = (short) ((monoPcm[off1] & 0xFF) | (monoPcm[off1 + 1] << 8));
            int val = (int) Math.round(s0 + (s1 - s0) * frac);
            if (val > Short.MAX_VALUE) val = Short.MAX_VALUE;
            else if (val < Short.MIN_VALUE) val = Short.MIN_VALUE;
            int outOff = i * 2;
            out[outOff] = (byte) (val & 0xFF);
            out[outOff + 1] = (byte) ((val >> 8) & 0xFF);
        }
        return out;
    }

    static void writeWavFile(File outFile, byte[] monoPcm16, int sampleRate) throws IOException {
        byte[] safePcm = monoPcm16 != null ? monoPcm16 : new byte[0];
        byte[] header = buildWavHeader(safePcm.length, sampleRate, 1, BITS_PER_SAMPLE);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(header);
            fos.write(safePcm);
        }
    }

    // =========================================================================
    // Android MediaExtractor + MediaCodec runtime decoder
    // =========================================================================

    public static File decodeAudioTrackToTempWav16kMono(
            File sourceFile, File cacheDir, long maxBytes, AiCallHandle handle) {
        if (sourceFile == null || !sourceFile.isFile()) return null;
        MediaExtractor extractor = null;
        MediaCodec codec = null;
        File outFile = null;
        FileOutputStream fos = null;
        boolean codecStarted = false;
        long pcmBytesWritten = 0L;
        long maxPcmBytes = maxBytes > WAV_HEADER_BYTES ? (maxBytes - WAV_HEADER_BYTES) : Long.MAX_VALUE;

        try {
            extractor = new MediaExtractor();
            extractor.setDataSource(sourceFile.getAbsolutePath());
            int audioTrackIdx = -1;
            MediaFormat inputFormat = null;
            String mime = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat fmt = extractor.getTrackFormat(i);
                String trackMime = fmt.getString(MediaFormat.KEY_MIME);
                if (trackMime != null && trackMime.startsWith("audio/")) {
                    audioTrackIdx = i;
                    inputFormat = fmt;
                    mime = trackMime;
                    break;
                }
            }
            if (audioTrackIdx < 0 || inputFormat == null || mime == null) return null;

            int sampleRate = getIntegerOrDefault(inputFormat, MediaFormat.KEY_SAMPLE_RATE, 48000);
            int channelCount = getIntegerOrDefault(inputFormat, MediaFormat.KEY_CHANNEL_COUNT, 1);
            int pcmEncoding = getIntegerOrDefault(
                    inputFormat, MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);

            extractor.selectTrack(audioTrackIdx);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(inputFormat, null, null, 0);
            codec.start();
            codecStarted = true;

            File dir = (cacheDir != null && cacheDir.isDirectory()) ? cacheDir : sourceFile.getParentFile();
            outFile = File.createTempFile("tv_stt_ds_", ".wav", dir);
            fos = new FileOutputStream(outFile);
            fos.write(new byte[WAV_HEADER_BYTES]);

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputEos = false;
            boolean outputEos = false;
            byte[] chunkBuf = null;

            while (!outputEos) {
                if (handle != null && handle.isCancelled()) {
                    return null;
                }
                if (!inputEos) {
                    int inIdx = codec.dequeueInputBuffer(DECODE_TIMEOUT_US);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = codec.getInputBuffer(inIdx);
                        if (inBuf != null) {
                            int sampleSize = extractor.readSampleData(inBuf, 0);
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputEos = true;
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.getSampleTime(), 0);
                                extractor.advance();
                            }
                        }
                    }
                }

                int outIdx = codec.dequeueOutputBuffer(info, DECODE_TIMEOUT_US);
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFmt = codec.getOutputFormat();
                    sampleRate = getIntegerOrDefault(outFmt, MediaFormat.KEY_SAMPLE_RATE, sampleRate);
                    channelCount = getIntegerOrDefault(outFmt, MediaFormat.KEY_CHANNEL_COUNT, channelCount);
                    pcmEncoding = getIntegerOrDefault(
                            outFmt, MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
                } else if (outIdx >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputEos = true;
                    }
                    if (info.size > 0) {
                        ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                        if (outBuf != null) {
                            outBuf.position(info.offset);
                            outBuf.limit(info.offset + info.size);
                            if (chunkBuf == null || chunkBuf.length < info.size) {
                                chunkBuf = new byte[info.size];
                            }
                            outBuf.get(chunkBuf, 0, info.size);
                            byte[] pcm16 = (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT)
                                    ? floatPcmTo16BitPcm(chunkBuf, info.size)
                                    : chunkBuf;
                            int pcmLen = (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT)
                                    ? pcm16.length
                                    : info.size;
                            byte[] mono = downmixToMono16BitPcm(pcm16, pcmLen, channelCount);
                            byte[] resampled = resampleMono16BitPcm(mono, mono.length, sampleRate, TARGET_SAMPLE_RATE);
                            if (resampled.length > 0) {
                                if (pcmBytesWritten + resampled.length > maxPcmBytes) {
                                    codec.releaseOutputBuffer(outIdx, false);
                                    return null;
                                }
                                fos.write(resampled);
                                pcmBytesWritten += resampled.length;
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                }
            }

            fos.flush();
            fos.close();
            fos = null;

            if (pcmBytesWritten <= 0L) {
                return null;
            }
            byte[] header = buildWavHeader(pcmBytesWritten, TARGET_SAMPLE_RATE, 1, BITS_PER_SAMPLE);
            try (RandomAccessFile raf = new RandomAccessFile(outFile, "rw")) {
                raf.seek(0L);
                raf.write(header);
            }
            File result = outFile;
            outFile = null;
            return result;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (Throwable ignored) {}
            }
            if (outFile != null && outFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
            if (codec != null) {
                try {
                    if (codecStarted) codec.stop();
                } catch (Throwable ignored) {}
                try { codec.release(); } catch (Throwable ignored) {}
            }
            if (extractor != null) {
                try { extractor.release(); } catch (Throwable ignored) {}
            }
        }
    }

    private static int getIntegerOrDefault(MediaFormat format, String key, int fallback) {
        if (format == null || !format.containsKey(key)) return fallback;
        try {
            return format.getInteger(key);
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
