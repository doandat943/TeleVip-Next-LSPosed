package com.magiii.televipnext.features.ai.media;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AiImagePreprocessorTest {

    @Test
    public void isSupportedImagePath_acceptsPhotosAndRejectsAudioVideo() {
        assertTrue(AiMediaResolver.isSupportedImagePath("/storage/photo.jpg"));
        assertTrue(AiMediaResolver.isSupportedImagePath("SCAN.JPEG"));
        assertTrue(AiMediaResolver.isSupportedImagePath("screenshot.png"));
        assertTrue(AiMediaResolver.isSupportedImagePath("sticker.webp"));
        assertFalse(AiMediaResolver.isSupportedImagePath("voice.ogg"));
        assertFalse(AiMediaResolver.isSupportedImagePath("video.mp4"));
        assertFalse(AiMediaResolver.isSupportedImagePath(""));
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
}
