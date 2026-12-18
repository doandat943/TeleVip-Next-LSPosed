package com.magiii.televipnext.features.ai.hooks;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AiVoiceSttHooksTest {

    @Test
    public void decideTranscribePremiumMode_isolatesLocalPremiumAndUnlocksActiveAiHijack() {
        assertEquals(
                AiVoiceSttHooks.TranscribePremiumMode.FORCE_AI_PREMIUM,
                AiVoiceSttHooks.decideTranscribePremiumMode(true, false));
        assertEquals(
                AiVoiceSttHooks.TranscribePremiumMode.FORCE_AI_PREMIUM,
                AiVoiceSttHooks.decideTranscribePremiumMode(true, true));
        assertEquals(
                AiVoiceSttHooks.TranscribePremiumMode.USE_REAL_PREMIUM,
                AiVoiceSttHooks.decideTranscribePremiumMode(false, true));
        assertEquals(
                AiVoiceSttHooks.TranscribePremiumMode.PASSTHROUGH,
                AiVoiceSttHooks.decideTranscribePremiumMode(false, false));
    }

    @Test
    public void isDownloadedFileComplete_rejectsMissingTempAndTruncatedFiles() throws Exception {
        assertFalse(AiVoiceSttHooks.isDownloadedFileComplete(null, 10L));

        File dir = Files.createTempDirectory("tv_stt_complete_").toFile();
        File voice = new File(dir, "voice_1.ogg");
        File temp = new File(dir, "voice_1.ogg.temp");
        File preload = new File(dir, "voice_1.ogg.preload");
        try {
            try (FileOutputStream out = new FileOutputStream(voice)) {
                out.write(new byte[100]);
            }
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(new byte[100]);
            }
            try (FileOutputStream out = new FileOutputStream(preload)) {
                out.write(new byte[100]);
            }
            assertTrue(AiVoiceSttHooks.isDownloadedFileComplete(voice, 100L));
            assertTrue(AiVoiceSttHooks.isDownloadedFileComplete(voice, 0L));
            assertFalse(AiVoiceSttHooks.isDownloadedFileComplete(voice, 200L));
            assertFalse(AiVoiceSttHooks.isDownloadedFileComplete(temp, 100L));
            assertFalse(AiVoiceSttHooks.isDownloadedFileComplete(preload, 100L));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            voice.delete();
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            //noinspection ResultOfMethodCallIgnored
            preload.delete();
            //noinspection ResultOfMethodCallIgnored
            dir.delete();
        }
    }

    @Test
    public void isWithinAutoDownloadCeiling_allowsLargerRoundVideoBeforeDemux() {
        long thirtyMb = 30L * 1024L * 1024L;
        assertFalse(AiVoiceSttHooks.isWithinAutoDownloadCeiling(thirtyMb, false));
        assertTrue(AiVoiceSttHooks.isWithinAutoDownloadCeiling(thirtyMb, true));
        assertFalse(AiVoiceSttHooks.isWithinAutoDownloadCeiling(60L * 1024L * 1024L, true));
        assertTrue(AiVoiceSttHooks.isWithinAutoDownloadCeiling(0L, false));
    }

    @Test
    public void activeTaskCancel_marksCancelledAndCancelsHttpHandle() {
        AiVoiceSttHooks.ActiveTranscribeTask task = new AiVoiceSttHooks.ActiveTranscribeTask();
        assertFalse(task.cancelled);
        assertFalse(task.handle.isCancelled());
        task.cancel();
        assertTrue(task.cancelled);
        assertTrue(task.handle.isCancelled());
    }

    @Test
    public void formatUserToastError_sanitizesNewlinesAndTruncatesLongPayloads() {
        assertEquals("STT HTTP 404: Not Found",
                AiVoiceSttHooks.formatUserToastError(new IOException("STT HTTP 404:\nNot Found"), "fallback"));
        assertEquals("fallback",
                AiVoiceSttHooks.formatUserToastError(new IOException("   "), "fallback"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 220; i++) sb.append('x');
        String formatted = AiVoiceSttHooks.formatUserToastError(new IOException(sb.toString()), "fallback");
        assertTrue(formatted.length() <= 161);
        assertTrue(formatted.endsWith("…"));
    }
}
