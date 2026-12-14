package com.magiii.televipnext.features.connections.callrecord;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CallAudioMixerTest {

    private static final class RecordingSink implements CallAudioMixer.Sink {
        final List<Short> samples = new ArrayList<>();

        @Override
        public void write(short[] buf, int count) throws IOException {
            for (int i = 0; i < count; i++) {
                samples.add(buf[i]);
            }
        }
    }

    private static byte[] toPcm16Le(short[] samples) {
        byte[] out = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            short v = samples[i];
            out[i * 2] = (byte) (v & 0xFF);
            out[i * 2 + 1] = (byte) ((v >>> 8) & 0xFF);
        }
        return out;
    }

    private static short[] filled(int count, short value) {
        short[] arr = new short[count];
        for (int i = 0; i < count; i++) {
            arr[i] = value;
        }
        return arr;
    }

    @Test
    public void monoMixSumsAndClampsOverflow() throws IOException {
        RecordingSink sink = new RecordingSink();
        CallAudioMixer mixer = new CallAudioMixer(sink, CallRecordConfig.MIX_MONO);
        assertEquals(1, mixer.getOutputChannels());

        short[] micPrime = filled(CallAudioMixer.PRIME_SAMPLES, (short) 0);
        short[] micSignal = {30_000, -30_000, 1_200, -500};
        short[] spkSignal = {20_000, -20_000, 800, 300};

        // Prime mic buffer completely so micSignal lines up directly at head after micPrime is consumed
        byte[] primeBytes = toPcm16Le(micPrime);
        mixer.onMicPcm(primeBytes, primeBytes.length, CallAudioMixer.OUT_RATE, 1);
        byte[] micBytes = toPcm16Le(micSignal);
        mixer.onMicPcm(micBytes, micBytes.length, CallAudioMixer.OUT_RATE, 1);

        byte[] spkZero = toPcm16Le(micPrime);
        mixer.onSpeakerPcm(spkZero, spkZero.length, CallAudioMixer.OUT_RATE, 1);
        byte[] spkBytes = toPcm16Le(spkSignal);
        mixer.onSpeakerPcm(spkBytes, spkBytes.length, CallAudioMixer.OUT_RATE, 1);

        int base = CallAudioMixer.PRIME_SAMPLES;
        assertEquals(base + 4L, mixer.getWrittenFrames());
        assertEquals(Short.MAX_VALUE, sink.samples.get(base).shortValue());
        assertEquals(Short.MIN_VALUE, sink.samples.get(base + 1).shortValue());
        assertEquals((short) 2_000, sink.samples.get(base + 2).shortValue());
        assertEquals((short) -200, sink.samples.get(base + 3).shortValue());
    }

    @Test
    public void stereoSplitMapsMicLeftAndSpeakerRight() throws IOException {
        RecordingSink sink = new RecordingSink();
        CallAudioMixer mixer = new CallAudioMixer(sink, CallRecordConfig.MIX_STEREO_SPLIT);
        assertEquals(2, mixer.getOutputChannels());

        short[] mic = filled(CallAudioMixer.PRIME_SAMPLES, (short) 1_111);
        byte[] micBytes = toPcm16Le(mic);
        mixer.onMicPcm(micBytes, micBytes.length, CallAudioMixer.OUT_RATE, 1);

        short[] spk = filled(480, (short) 3_333);
        byte[] spkBytes = toPcm16Le(spk);
        mixer.onSpeakerPcm(spkBytes, spkBytes.length, CallAudioMixer.OUT_RATE, 1);

        assertEquals(480L, mixer.getWrittenFrames());
        assertEquals(480 * 2, sink.samples.size());
        for (int i = 0; i < 480; i++) {
            assertEquals((short) 1_111, sink.samples.get(i * 2).shortValue());
            assertEquals((short) 3_333, sink.samples.get(i * 2 + 1).shortValue());
        }
    }

    @Test
    public void resamplerHandles16kAnd441kAndMidCallRateSwitch() throws IOException {
        RecordingSink sink = new RecordingSink();
        CallAudioMixer mixer = new CallAudioMixer(sink, CallRecordConfig.MIX_MONO);

        // 20 frames of 10ms @ 16kHz = 200ms (~9,600 frames @ 48kHz)
        short[] chunk16k = filled(160, (short) 500);
        byte[] b16k = toPcm16Le(chunk16k);
        for (int i = 0; i < 20; i++) {
            mixer.onSpeakerPcm(b16k, b16k.length, 16_000, 1);
        }
        long framesAfter16k = mixer.getWrittenFrames();
        assertTrue("Expected ~9600 frames after 16k->48k upsample, got " + framesAfter16k,
                framesAfter16k >= 9_500L && framesAfter16k <= 9_650L);

        // Switch sample rate mid-call to 44.1kHz (10 blocks of 441 samples = 100ms = ~4,800 frames)
        short[] chunk44k = filled(441, (short) 700);
        byte[] b44k = toPcm16Le(chunk44k);
        for (int i = 0; i < 10; i++) {
            mixer.onSpeakerPcm(b44k, b44k.length, 44_100, 1);
        }
        long delta44k = mixer.getWrittenFrames() - framesAfter16k;
        assertTrue("Expected ~4800 frames after 44.1k->48k switch, got " + delta44k,
                delta44k >= 4_750L && delta44k <= 4_850L);

        // Switch back to native 48kHz SCO/handset (480 samples)
        short[] chunk48k = filled(480, (short) 900);
        byte[] b48k = toPcm16Le(chunk48k);
        mixer.onSpeakerPcm(b48k, b48k.length, 48_000, 1);
        assertEquals(framesAfter16k + delta44k + 480L, mixer.getWrittenFrames());
    }

    @Test
    public void speakerOnlyMutedGroupListenerEmitsWithoutMicFrames() throws IOException {
        RecordingSink sink = new RecordingSink();
        CallAudioMixer mixer = new CallAudioMixer(sink, CallRecordConfig.MIX_STEREO_SPLIT);

        short[] spk = {100, 200, -300, 400};
        byte[] spkBytes = toPcm16Le(spk);
        mixer.onSpeakerPcm(spkBytes, spkBytes.length, CallAudioMixer.OUT_RATE, 1);

        assertEquals(4L, mixer.getWrittenFrames());
        assertEquals(8, sink.samples.size());
        for (int i = 0; i < 4; i++) {
            assertEquals(0, sink.samples.get(i * 2).shortValue());
            assertEquals(spk[i], sink.samples.get(i * 2 + 1).shortValue());
        }
    }

    @Test
    public void micOnlyPastAloneThresholdAndFlushDrainsAllSamples() throws IOException {
        RecordingSink sink = new RecordingSink();
        CallAudioMixer mixer = new CallAudioMixer(sink, CallRecordConfig.MIX_MONO);

        int totalInput = CallAudioMixer.ALONE_THRESHOLD + 500;
        short[] mic = filled(totalInput, (short) 250);
        byte[] micBytes = toPcm16Le(mic);
        mixer.onMicPcm(micBytes, micBytes.length, CallAudioMixer.OUT_RATE, 1);

        assertEquals(totalInput - CallAudioMixer.PRIME_SAMPLES, mixer.getWrittenFrames());
        mixer.flush();
        assertEquals(totalInput, mixer.getWrittenFrames());
        assertEquals(totalInput, sink.samples.size());
    }
}
