package com.magiii.televipnext.features.connections.callrecord;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Hardware {@link MediaCodec} + {@link MediaMuxer} encoder writing {@code .m4a} (AAC-LC)
 * or {@code .ogg} (Opus on Android 10+ when an Opus encoder is available).
 */
public final class CallAudioEncoder implements CallAudioMixer.Sink {

    private static final int AAC_MONO_BITRATE = 64_000;
    private static final int AAC_STEREO_BITRATE = 96_000;
    private static final int OPUS_MONO_BITRATE = 32_000;
    private static final int OPUS_STEREO_BITRATE = 48_000;
    private static final long WAIT_US = 10_000L;
    private static final int MAX_WAITS = 1_000;

    private final File file;
    private final int channels;
    private final MediaCodec codec;
    private final MediaMuxer muxer;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private int trackIndex = -1;
    private boolean muxing = false;
    private boolean wrote = false;
    private long framesEncoded = 0L;

    public static boolean isOpusSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        try {
            MediaFormat fmt = buildFormat(CallRecordConfig.FORMAT_OPUS, 1);
            return new MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(fmt) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static int resolveEffectiveFormat(int requestedFormat) {
        if (requestedFormat == CallRecordConfig.FORMAT_OPUS && isOpusSupported()) {
            return CallRecordConfig.FORMAT_OPUS;
        }
        return CallRecordConfig.FORMAT_M4A;
    }

    static MediaFormat buildFormat(int formatType, int channels) {
        int ch = Math.max(1, Math.min(2, channels));
        boolean opus = formatType == CallRecordConfig.FORMAT_OPUS;
        String mime = opus ? MediaFormat.MIMETYPE_AUDIO_OPUS : MediaFormat.MIMETYPE_AUDIO_AAC;
        MediaFormat fmt = MediaFormat.createAudioFormat(mime, CallAudioMixer.OUT_RATE, ch);
        if (opus) {
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, ch == 2 ? OPUS_STEREO_BITRATE : OPUS_MONO_BITRATE);
        } else {
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, ch == 2 ? AAC_STEREO_BITRATE : AAC_MONO_BITRATE);
        }
        return fmt;
    }

    CallAudioEncoder(File file, int formatType, int channels) throws IOException {
        this.file = file;
        this.channels = Math.max(1, Math.min(2, channels));
        boolean opus = formatType == CallRecordConfig.FORMAT_OPUS;
        MediaFormat fmt = buildFormat(formatType, this.channels);
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024);

        MediaCodec encoder = MediaCodec.createEncoderByType(fmt.getString(MediaFormat.KEY_MIME));
        try {
            encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            this.muxer = new MediaMuxer(
                    file.getAbsolutePath(),
                    opus ? MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
                            : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        } catch (Throwable failure) {
            try {
                encoder.release();
            } catch (Throwable ignored) {}
            if (failure instanceof IOException) throw (IOException) failure;
            throw new IOException("Encoder init failed", failure);
        }
        this.codec = encoder;
    }

    @Override
    public void write(short[] samples, int count) throws IOException {
        if (samples == null || count <= 0) return;
        int sent = 0;
        int waits = 0;
        while (sent < count) {
            int inIdx = codec.dequeueInputBuffer(WAIT_US);
            if (inIdx < 0) {
                if (++waits > MAX_WAITS) throw new IOException("Audio encoder stalled on input");
                drain(false);
                continue;
            }
            ByteBuffer inBuf = codec.getInputBuffer(inIdx);
            if (inBuf == null) throw new IOException("Audio encoder returned null input buffer");
            inBuf.clear();
            int maxShorts = inBuf.remaining() / 2;
            int chunk = Math.min(count - sent, maxShorts);
            // Align stereo chunks on 2-short frame boundaries
            if (channels == 2 && chunk > 1 && (chunk % 2) != 0) {
                chunk--;
            }
            if (chunk <= 0) break;
            inBuf.order(ByteOrder.nativeOrder()).asShortBuffer().put(samples, sent, chunk);
            long ptsUs = framesEncoded * 1_000_000L / CallAudioMixer.OUT_RATE;
            codec.queueInputBuffer(inIdx, 0, chunk * 2, ptsUs, 0);
            framesEncoded += chunk / channels;
            sent += chunk;
            drain(false);
        }
    }

    File finish() throws IOException {
        try {
            int inIdx = -1;
            for (int waits = 0; inIdx < 0; waits++) {
                if (waits > MAX_WAITS) throw new IOException("Audio encoder stalled on EOS");
                inIdx = codec.dequeueInputBuffer(WAIT_US);
                if (inIdx < 0) drain(false);
            }
            long ptsUs = framesEncoded * 1_000_000L / CallAudioMixer.OUT_RATE;
            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            drain(true);
            if (!wrote) throw new IOException("Audio encoder wrote zero samples");
            muxer.stop();
            muxing = false;
            return file;
        } finally {
            release();
        }
    }

    void abandon() {
        release();
        if (file != null && file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }

    private void release() {
        try {
            codec.release();
        } catch (Throwable ignored) {}
        try {
            if (muxing && wrote) muxer.stop();
        } catch (Throwable ignored) {}
        muxing = false;
        try {
            muxer.release();
        } catch (Throwable ignored) {}
    }

    private void drain(boolean eos) throws IOException {
        for (int waits = 0; waits <= MAX_WAITS; ) {
            int outIdx = codec.dequeueOutputBuffer(info, eos ? WAIT_US : 0L);
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!eos) return;
                waits++;
                continue;
            }
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (muxing) throw new IOException("Audio encoder format changed mid-stream");
                trackIndex = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
                muxing = true;
                continue;
            }
            if (outIdx < 0) {
                waits++;
                continue;
            }
            ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
            boolean last = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && outBuf != null) {
                if (!muxing) throw new IOException("Audio sample arrived before track format");
                outBuf.position(info.offset);
                outBuf.limit(info.offset + info.size);
                muxer.writeSampleData(trackIndex, outBuf, info);
                wrote = true;
            }
            codec.releaseOutputBuffer(outIdx, false);
            if (last) return;
        }
        if (eos) throw new IOException("Audio encoder timed out waiting for EOS");
    }
}
