package com.magiii.televipnext.features.media;

import com.magiii.televipnext.core.reflect.MappedReflect;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ShowMediaFileSizeOverlayTest {

    @SuppressWarnings("unused")
    private static class FakeR8ChatMessageCell {
        Object q2; // videoInfoLayout
        Object D3; // loadingProgressLayout
        Object A3; // infoLayout
        boolean K5; // autoPlayingMedia
    }

    @Test
    public void albumVideoDetectsMappedObfuscatedTopLeftOverlayFields() throws Exception {
        Field videoInfo = FakeR8ChatMessageCell.class.getDeclaredField("q2");
        Field loading = FakeR8ChatMessageCell.class.getDeclaredField("D3");
        Field info = FakeR8ChatMessageCell.class.getDeclaredField("A3");
        Field autoPlay = FakeR8ChatMessageCell.class.getDeclaredField("K5");
        videoInfo.setAccessible(true);
        loading.setAccessible(true);
        info.setAccessible(true);
        autoPlay.setAccessible(true);

        FakeR8ChatMessageCell cell = new FakeR8ChatMessageCell();
        assertFalse(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, true, videoInfo, loading, autoPlay, info));

        cell.q2 = new Object();
        assertTrue(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, true, videoInfo, loading, autoPlay, info));

        cell.q2 = null;
        cell.D3 = new Object();
        assertTrue(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, true, videoInfo, loading, autoPlay, info));

        cell.D3 = null;
        cell.K5 = true;
        assertFalse(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, true, videoInfo, loading, autoPlay, info));

        cell.A3 = new Object();
        assertTrue(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, true, videoInfo, loading, autoPlay, info));
    }

    @Test
    public void albumVideoFailsSafeWhenAllOverlayFieldsAreUnmapped() {
        FakeR8ChatMessageCell cell = new FakeR8ChatMessageCell();
        assertTrue(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, true, null, null, null, null));
        assertFalse(MediaFileSizeConfig.hasTopLeftVideoOverlay(null, true, null, null, null, null));
    }

    @Test
    public void singleVideoChecksInfoOrVideoInfoLayouts() throws Exception {
        Field videoInfo = FakeR8ChatMessageCell.class.getDeclaredField("q2");
        Field loading = FakeR8ChatMessageCell.class.getDeclaredField("D3");
        Field info = FakeR8ChatMessageCell.class.getDeclaredField("A3");
        Field autoPlay = FakeR8ChatMessageCell.class.getDeclaredField("K5");
        videoInfo.setAccessible(true);
        loading.setAccessible(true);
        info.setAccessible(true);
        autoPlay.setAccessible(true);

        FakeR8ChatMessageCell cell = new FakeR8ChatMessageCell();
        assertFalse(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, false, videoInfo, loading, autoPlay, info));

        cell.A3 = new Object();
        assertTrue(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, false, videoInfo, loading, autoPlay, info));

        cell.A3 = null;
        cell.q2 = new Object();
        assertTrue(MediaFileSizeConfig.hasTopLeftVideoOverlay(cell, false, videoInfo, loading, autoPlay, info));
    }

    @SuppressWarnings("unused")
    private static class FakePhoto {
        ArrayList<Object> sizes;
    }

    @SuppressWarnings("unused")
    private static class FakePhotoSizeBase {
        int w;
        int h;
        int size;
        byte[] bytes;
    }

    @SuppressWarnings("unused")
    private static class FakeTL_photoCachedSize extends FakePhotoSizeBase {}

    @SuppressWarnings("unused")
    private static class FakeTL_photoSizeProgressive extends FakePhotoSizeBase {
        ArrayList<Integer> sizes;
    }

    @Test
    public void extractInMemoryPhotoSizeDoesNotRecordProgressiveMissOnCachedPhotoSize() {
        FakeTL_photoCachedSize cached = new FakeTL_photoCachedSize();
        cached.w = 100;
        cached.h = 100;
        cached.size = 0;
        cached.bytes = new byte[321];

        FakePhoto cachedPhoto = new FakePhoto();
        cachedPhoto.sizes = new ArrayList<>(Arrays.asList(cached));

        assertEquals(321L, MediaFileSizeConfig.extractInMemoryPhotoSize(cachedPhoto));
        assertFalse(MappedReflect.getRuntimeMissesSnapshot().contains("F:TLRPC$TL_photoSizeProgressive#sizes"));

        FakeTL_photoSizeProgressive prog = new FakeTL_photoSizeProgressive();
        prog.w = 800;
        prog.h = 600;
        prog.size = 0;
        prog.sizes = new ArrayList<>(Arrays.asList(1200, 5400, 18900));

        FakePhoto progPhoto = new FakePhoto();
        progPhoto.sizes = new ArrayList<>(Arrays.asList(prog));

        assertEquals(18900L, MediaFileSizeConfig.extractInMemoryPhotoSize(progPhoto));
        assertFalse(MappedReflect.getRuntimeMissesSnapshot().contains("F:TLRPC$TL_photoSizeProgressive#sizes"));
    }
}
