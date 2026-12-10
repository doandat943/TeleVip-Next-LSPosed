package com.magiii.televipnext.features.ai.media;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AiImagePreprocessorTest {

    @Test
    public void isSupportedImagePath_acceptsPhotosAndRejectsAudioVideo() {
        assertTrue(AiImagePreprocessor.isSupportedImagePath("/storage/photo.jpg"));
        assertTrue(AiImagePreprocessor.isSupportedImagePath("SCAN.JPEG"));
        assertTrue(AiImagePreprocessor.isSupportedImagePath("screenshot.png"));
        assertTrue(AiImagePreprocessor.isSupportedImagePath("sticker.webp"));
        assertFalse(AiImagePreprocessor.isSupportedImagePath("voice.ogg"));
        assertFalse(AiImagePreprocessor.isSupportedImagePath("video.mp4"));
        assertFalse(AiImagePreprocessor.isSupportedImagePath(""));
    }

    @Test
    public void computeTargetDimensions_preservesAspectRatioWithoutUpscaling() {
        assertArrayEquals(new int[]{800, 600},
                AiImagePreprocessor.computeTargetDimensions(800, 600, 2048));
        assertArrayEquals(new int[]{2048, 1024},
                AiImagePreprocessor.computeTargetDimensions(4096, 2048, 2048));
        assertArrayEquals(new int[]{1024, 2048},
                AiImagePreprocessor.computeTargetDimensions(1500, 3000, 2048));
    }

    @Test
    public void nextLowerQuality_stepsDownAndClampsAtMinimum() {
        assertEquals(76, AiImagePreprocessor.nextLowerQuality(88));
        assertEquals(64, AiImagePreprocessor.nextLowerQuality(76));
        assertEquals(AiImagePreprocessor.MIN_JPEG_QUALITY, AiImagePreprocessor.nextLowerQuality(45));
    }
}
