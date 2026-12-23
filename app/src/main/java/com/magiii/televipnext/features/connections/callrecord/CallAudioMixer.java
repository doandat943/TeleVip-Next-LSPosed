package com.magiii.televipnext.features.connections.callrecord;

import java.io.IOException;
import java.util.Arrays;

/**
 * Pure-Java 16-bit PCM call mixer normalizing uplink (mic) and downlink (speaker/group)
 * to {@link #OUT_RATE} Hz across mid-call Bluetooth SCO / speaker sample-rate transitions.
 * <ul>
 *     <li>{@link CallRecordConfig#MIX_MONO}: summed mono track (speaker-clocked with 2s mic ring).</li>
 *     <li>{@link CallRecordConfig#MIX_STEREO_SPLIT}: interleaved 2ch stereo (L = local mic, R = remote peer).</li>
 * </ul>
 */
public final class CallAudioMixer {

    public static final int OUT_RATE = 48_000;
    static final int RING_CAPACITY = OUT_RATE * 2;
    static final int PRIME_SAMPLES = OUT_RATE / 25;
    static final int ALONE_THRESHOLD = OUT_RATE / 2;

    public interface Sink {
        /** Receives PCM16 samples: length = frames * channels (interleaved when stereo). */
        void write(short[] samples, int count) throws IOException;
    }

    private final Sink sink;
    private final boolean stereoSplit;
    private final short[] micRing = new short[RING_CAPACITY];
    private int head = 0;
    private int held = 0;
    private boolean primed = false;
    private long writtenFrames = 0L;
    private long droppedMicSamples = 0L;
    private final Resampler micResampler = new Resampler();
    private final Resampler speakerResampler = new Resampler();
    private short[] scratchMic = new short[0];
    private short[] scratchMonoOut = new short[0];
    private short[] scratchStereoOut = new short[0];

    private static short[] ensureCapacity(short[] buf, int needed) {
        if (buf.length >= needed) return buf;
        int next = Math.max(needed, buf.length * 2);
        return new short[next];
    }

    public CallAudioMixer(Sink sink, int mixMode) {
        this.sink = sink;
        this.stereoSplit = mixMode == CallRecordConfig.MIX_STEREO_SPLIT;
    }

    public int getOutputChannels() {
        return stereoSplit ? 2 : 1;
    }

    public void onMicPcm(byte[] pcm, int length, int rate, int channels) throws IOException {
        if (pcm == null || length <= 0 || rate <= 0) return;
        short[] samples = micResampler.resample(pcm16LeToMono(pcm, length, channels), rate);
        for (short sample : samples) {
            if (held == RING_CAPACITY) {
                head = (head + 1) % RING_CAPACITY;
                held--;
                droppedMicSamples++;
            }
            micRing[(head + held) % RING_CAPACITY] = sample;
            held++;
        }
        if (!primed && held >= PRIME_SAMPLES) {
            primed = true;
        }
        if (held > ALONE_THRESHOLD) {
            int alone = held - PRIME_SAMPLES;
            scratchMic = ensureCapacity(scratchMic, alone);
            takeMic(scratchMic, alone);
            emitFrames(scratchMic, alone, null, 0, alone);
        }
    }

    public void onSpeakerPcm(byte[] pcm, int length, int rate, int channels) throws IOException {
        if (pcm == null || length <= 0 || rate <= 0) return;
        short[] spk = speakerResampler.resample(pcm16LeToMono(pcm, length, channels), rate);
        if (spk.length == 0) return;
        short[] micSlice = null;
        int micCount = 0;
        if (primed) {
            int takeCount = Math.min(spk.length, held);
            if (takeCount > 0) {
                scratchMic = ensureCapacity(scratchMic, takeCount);
                takeMic(scratchMic, takeCount);
                micSlice = scratchMic;
                micCount = takeCount;
            }
            if (takeCount < spk.length) {
                primed = false;
            }
        }
        emitFrames(micSlice, micCount, spk, spk.length, spk.length);
    }

    public void flush() throws IOException {
        if (held <= 0) return;
        int count = held;
        scratchMic = ensureCapacity(scratchMic, count);
        takeMic(scratchMic, count);
        emitFrames(scratchMic, count, null, 0, count);
    }

    public long getWrittenFrames() {
        return writtenFrames;
    }

    public long getDroppedMicSamples() {
        return droppedMicSamples;
    }

    private void emitFrames(short[] mic, int micLen, short[] speaker, int speakerLen, int frames) throws IOException {
        if (frames <= 0 || sink == null) return;
        if (!stereoSplit) {
            scratchMonoOut = ensureCapacity(scratchMonoOut, frames);
            for (int i = 0; i < frames; i++) {
                int m = (mic != null && i < micLen) ? mic[i] : 0;
                int s = (speaker != null && i < speakerLen) ? speaker[i] : 0;
                scratchMonoOut[i] = clampShort(m + s);
            }
            sink.write(scratchMonoOut, frames);
        } else {
            int outCount = frames * 2;
            scratchStereoOut = ensureCapacity(scratchStereoOut, outCount);
            for (int i = 0; i < frames; i++) {
                scratchStereoOut[i * 2] = (mic != null && i < micLen) ? mic[i] : 0;
                scratchStereoOut[i * 2 + 1] = (speaker != null && i < speakerLen) ? speaker[i] : 0;
            }
            sink.write(scratchStereoOut, outCount);
        }
        writtenFrames += frames;
    }

    private void takeMic(short[] into, int count) {
        for (int i = 0; i < count; i++) {
            into[i] = micRing[head];
            head = (head + 1) % RING_CAPACITY;
        }
        held -= count;
    }

    static short clampShort(int sample) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample));
    }

    public static short[] pcm16LeToMono(byte[] pcm, int length, int channels) {
        int ch = Math.max(1, channels);
        int width = 2 * ch;
        int frames = Math.max(0, Math.min(length, pcm.length)) / width;
        short[] out = new short[frames];
        for (int f = 0; f < frames; f++) {
            int sum = 0;
            int base = f * width;
            for (int c = 0; c < width; c += 2) {
                sum += (short) ((pcm[base + c] & 0xFF) | (pcm[base + c + 1] << 8));
            }
            out[f] = (short) (sum / ch);
        }
        return out;
    }

    /** Stateful linear resampler to {@link #OUT_RATE} Hz preserving edge continuity per rate. */
    static final class Resampler {
        private int fromRate = 0;
        private double pos = 0.0;
        private short prevSample = 0;
        private boolean started = false;

        short[] resample(short[] in, int rate) {
            if (in == null || in.length == 0 || rate <= 0) return new short[0];
            if (rate != fromRate) {
                fromRate = rate;
                pos = 0.0;
                started = false;
            }
            if (rate == OUT_RATE) return in;
            int offset = started ? 1 : 0;
            int len = in.length + offset;
            if (len < 2) {
                prevSample = in[in.length - 1];
                started = true;
                return in;
            }
            double step = rate / (double) OUT_RATE;
            int maxOut = Math.max(1, (int) Math.ceil((len - 1 - pos) / step) + 1);
            short[] out = new short[maxOut];
            int count = 0;
            while (pos < len - 1 && count < out.length) {
                int idx = (int) pos;
                double frac = pos - idx;
                int a = sampleAt(in, offset, idx);
                int b = sampleAt(in, offset, idx + 1);
                out[count++] = clampShort((int) Math.round(a + (b - a) * frac));
                pos += step;
            }
            prevSample = in[in.length - 1];
            started = true;
            pos -= (len - 1);
            if (pos < 0.0) pos = 0.0;
            return count == out.length ? out : Arrays.copyOf(out, count);
        }

        private int sampleAt(short[] in, int offset, int index) {
            return (offset == 1 && index == 0) ? prevSample : in[index - offset];
        }
    }
}
