package com.magiii.televipnext.patcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public class AlignedApkWriterTest {

    @Test
    public void alignsStoredResourcesTo4BytesAndNativeLibsTo16384Bytes() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (AlignedApkWriter writer = new AlignedApkWriter(baos)) {
            writer.writeDeflated("AndroidManifest.xml", "abc".getBytes(StandardCharsets.UTF_8));
            writer.writeStored("resources.arsc", new byte[17], AlignedApkWriter.DEFAULT_ALIGN);
            writer.writeDeflated("classes.dex", "dex-content-12345".getBytes(StandardCharsets.UTF_8));
            writer.writeStored(
                    "lib/arm64-v8a/libtelevipnext.so",
                    new byte[123],
                    AlignedApkWriter.NATIVE_LIB_ALIGN);
            writer.writeStored(
                    "lib/armeabi-v7a/libtelevipnext.so",
                    new byte[99],
                    AlignedApkWriter.NATIVE_LIB_ALIGN);
        }
        byte[] zipBytes = baos.toByteArray();
        long arscOffset = AlignedApkWriter.findDataOffset(zipBytes, "resources.arsc");
        long arm64Offset = AlignedApkWriter.findDataOffset(zipBytes, "lib/arm64-v8a/libtelevipnext.so");
        long arm32Offset = AlignedApkWriter.findDataOffset(zipBytes, "lib/armeabi-v7a/libtelevipnext.so");

        assertTrue("resources.arsc offset missing", arscOffset > 0);
        assertEquals(0L, arscOffset % 4L);
        assertTrue("arm64 so offset missing", arm64Offset > 0);
        assertEquals(0L, arm64Offset % 16384L);
        assertTrue("arm32 so offset missing", arm32Offset > 0);
        assertEquals(0L, arm32Offset % 16384L);
    }
}
