package com.magiii.televipnext.features.privacy;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class MediaMetadataCleanerTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void stripsJpegMetadataAndPreservesJfifIccAndOrientation() throws Exception {
        File cacheDir = tmp.newFolder("cache");
        byte[] origBytes = buildSyntheticJpeg(true, 6);
        File src = writeTempFile("photo.jpg", origBytes);

        MediaMetadataCleaner.CleanResult res = MediaMetadataCleaner.cleanToCache(src, cacheDir);
        assertTrue(res.modified);
        assertEquals(MediaMetadataCleaner.Format.JPEG, res.format);
        assertNotEquals(src.getAbsolutePath(), res.outputFile.getAbsolutePath());
        // Original file MUST remain completely untouched
        assertArrayEquals(origBytes, Files.readAllBytes(src.toPath()));

        byte[] cleaned = Files.readAllBytes(res.outputFile.toPath());
        assertFalse(containsAscii(cleaned, "GPS_LAT_37"));
        assertFalse(containsAscii(cleaned, "Canon EOS"));
        assertFalse(containsAscii(cleaned, "adobe.com/xap"));
        assertFalse(containsAscii(cleaned, "IPTC_SECRET"));
        assertFalse(containsAscii(cleaned, "APP12_TAG"));
        assertFalse(containsAscii(cleaned, "SECRET_COMMENT"));
        // JFIF, ICC profile, DQT, SOS scan payload preserved
        assertTrue(containsAscii(cleaned, "JFIF"));
        assertTrue(containsAscii(cleaned, "ICC_PROFILE"));
        assertTrue(containsAscii(cleaned, "SCAN_PIXELS"));

        // Minimal Orientation-only APP1 preserved with orientation=6
        int app1Idx = indexOfMarker(cleaned, 0xE1);
        assertTrue("Expected minimal APP1 for orientation=6", app1Idx > 0);
        int app1Len = u16be(cleaned, app1Idx + 2);
        assertEquals(34, app1Len);
        assertEquals(6, MediaMetadataCleaner.parseExifOrientation(cleaned, app1Idx + 4, app1Len - 2));
        // Second APP1 (XMP) must be gone
        assertEquals(-1, indexOfMarkerFrom(cleaned, 0xE1, app1Idx + 2 + app1Len));

        // Re-cleaning the already-cleaned copy (copied outside cacheDir) is a no-op
        File recopy = writeTempFile("already_clean.jpg", cleaned);
        MediaMetadataCleaner.CleanResult second = MediaMetadataCleaner.cleanToCache(recopy, cacheDir);
        assertFalse(second.modified);
    }

    @Test
    public void stripsJpegApp1CompletelyWhenOrientationIsNormal() throws Exception {
        File cacheDir = tmp.newFolder("cache");
        byte[] origBytes = buildSyntheticJpeg(false, 1);
        File src = writeTempFile("normal.jpg", origBytes);

        MediaMetadataCleaner.CleanResult res = MediaMetadataCleaner.cleanToCache(src, cacheDir);
        assertTrue(res.modified);
        byte[] cleaned = Files.readAllBytes(res.outputFile.toPath());
        assertEquals(-1, indexOfMarker(cleaned, 0xE1));
        assertFalse(containsAscii(cleaned, "GPS_LAT_37"));
        assertTrue(containsAscii(cleaned, "SCAN_PIXELS"));
    }

    @Test
    public void stripsPngMetadataChunksAndKeepsValidCrcs() throws Exception {
        File cacheDir = tmp.newFolder("cache");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        writePngChunk(out, "IHDR", new byte[13]);
        writePngChunk(out, "sRGB", new byte[]{0});
        writePngChunk(out, "eXIf", "MM_EXIF_GPS".getBytes(StandardCharsets.ISO_8859_1));
        writePngChunk(out, "tEXt", "Comment\0PRIVATE".getBytes(StandardCharsets.ISO_8859_1));
        writePngChunk(out, "zTXt", "Desc\0\0ZDATA".getBytes(StandardCharsets.ISO_8859_1));
        writePngChunk(out, "iTXt", "XML:com.adobe.xmp\0\0\0\0\0XMP".getBytes(StandardCharsets.ISO_8859_1));
        writePngChunk(out, "tIME", new byte[]{7, (byte) 0xE9, 1, 1, 12, 0, 0});
        writePngChunk(out, "IDAT", new byte[]{1, 2, 3, 4, 5});
        writePngChunk(out, "IEND", new byte[0]);

        byte[] orig = out.toByteArray();
        File src = writeTempFile("img.png", orig);
        MediaMetadataCleaner.CleanResult res = MediaMetadataCleaner.cleanToCache(src, cacheDir);
        assertTrue(res.modified);
        assertEquals(MediaMetadataCleaner.Format.PNG, res.format);
        assertEquals(5, res.strippedItems);
        assertArrayEquals(orig, Files.readAllBytes(src.toPath()));

        byte[] cleaned = Files.readAllBytes(res.outputFile.toPath());
        assertFalse(containsAscii(cleaned, "eXIf"));
        assertFalse(containsAscii(cleaned, "tEXt"));
        assertFalse(containsAscii(cleaned, "zTXt"));
        assertFalse(containsAscii(cleaned, "iTXt"));
        assertFalse(containsAscii(cleaned, "tIME"));
        assertTrue(containsAscii(cleaned, "IHDR"));
        assertTrue(containsAscii(cleaned, "sRGB"));
        assertTrue(containsAscii(cleaned, "IDAT"));
        assertTrue(containsAscii(cleaned, "IEND"));
        assertTrue(verifyAllPngCrcs(cleaned));
    }

    @Test
    public void stripsWebpExifAndXmpAndUpdatesRiffSizeAndVp8xFlags() throws Exception {
        File cacheDir = tmp.newFolder("cache");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write("WEBP".getBytes(StandardCharsets.ISO_8859_1));
        byte[] vp8x = new byte[10];
        vp8x[0] = (byte) (0x08 | 0x04 | 0x02); // EXIF | XMP | Animation
        writeRiffChunk(body, "VP8X", vp8x);
        writeRiffChunk(body, "ICCP", new byte[]{10, 20, 30, 40});
        writeRiffChunk(body, "VP8 ", new byte[]{1, 2, 3, 4, 5, 6});
        writeRiffChunk(body, "EXIF", "GPS_EXIF!".getBytes(StandardCharsets.ISO_8859_1)); // odd length (9)
        writeRiffChunk(body, "XMP ", "<xmp>SECRET</xmp>".getBytes(StandardCharsets.ISO_8859_1));

        byte[] bodyBytes = body.toByteArray();
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write("RIFF".getBytes(StandardCharsets.ISO_8859_1));
        writeU32le(file, bodyBytes.length);
        file.write(bodyBytes);

        byte[] orig = file.toByteArray();
        File src = writeTempFile("pic.webp", orig);
        MediaMetadataCleaner.CleanResult res = MediaMetadataCleaner.cleanToCache(src, cacheDir);
        assertTrue(res.modified);
        assertEquals(MediaMetadataCleaner.Format.WEBP, res.format);
        assertEquals(2, res.strippedItems);
        assertArrayEquals(orig, Files.readAllBytes(src.toPath()));

        byte[] cleaned = Files.readAllBytes(res.outputFile.toPath());
        long riffSize = u32le(cleaned, 4);
        assertEquals(cleaned.length - 8L, riffSize);
        assertFalse(containsAscii(cleaned, "GPS_EXIF"));
        assertFalse(containsAscii(cleaned, "SECRET"));
        assertTrue(containsAscii(cleaned, "ICCP"));
        assertTrue(containsAscii(cleaned, "VP8 "));
        // Verify VP8X flags cleared EXIF(0x08) and XMP(0x04), kept Animation(0x02)
        assertEquals("VP8X", new String(cleaned, 12, 4, StandardCharsets.ISO_8859_1));
        assertEquals(0x02, cleaned[20] & 0xFF);
    }

    @Test
    public void stripsMp4UdtaAndTopMetaAndShiftsStcoAndCo64Offsets() throws Exception {
        File cacheDir = tmp.newFolder("cache");
        byte[] ftyp = makeBox("ftyp", concat("isom".getBytes(StandardCharsets.ISO_8859_1), new byte[4]));
        byte[] topMeta = makeBox("meta", concat(new byte[4], "TOP_META_SECRET".getBytes(StandardCharsets.ISO_8859_1)));
        byte[] mdatPayload = "REAL_VIDEO_FRAMES_START_HERE".getBytes(StandardCharsets.ISO_8859_1);
        byte[] mdat = makeBox("mdat", mdatPayload);

        byte[] udta = makeBox("udta", makeBox("meta", "GPS_XYZ_+37.77-122.41".getBytes(StandardCharsets.ISO_8859_1)));
        byte[] mvhd = makeBox("mvhd", new byte[12]);

        // Build placeholder moov to compute exact mdat payload offset
        byte[] stcoPlaceholder = makeBox("stco", buildStco(0));
        byte[] co64Placeholder = makeBox("co64", buildCo64(0L));
        byte[] stblPlaceholder = makeBox("stbl", concat(stcoPlaceholder, co64Placeholder));
        byte[] minfPlaceholder = makeBox("minf", stblPlaceholder);
        byte[] mdiaPlaceholder = makeBox("mdia", minfPlaceholder);
        byte[] trakPlaceholder = makeBox("trak", mdiaPlaceholder);
        byte[] moovPlaceholder = makeBox("moov", concat(mvhd, trakPlaceholder, udta));

        int origMdatPayloadOffset = ftyp.length + topMeta.length + moovPlaceholder.length + 8;
        byte[] stco = makeBox("stco", buildStco(origMdatPayloadOffset));
        byte[] co64 = makeBox("co64", buildCo64(origMdatPayloadOffset));
        byte[] stbl = makeBox("stbl", concat(stco, co64));
        byte[] minf = makeBox("minf", stbl);
        byte[] mdia = makeBox("mdia", minf);
        byte[] trak = makeBox("trak", mdia);
        byte[] moov = makeBox("moov", concat(mvhd, trak, udta));

        byte[] orig = concat(ftyp, topMeta, moov, mdat);
        File src = writeTempFile("clip.mp4", orig);

        MediaMetadataCleaner.CleanResult res = MediaMetadataCleaner.cleanToCache(src, cacheDir);
        assertTrue(res.modified);
        assertEquals(MediaMetadataCleaner.Format.MP4, res.format);
        assertArrayEquals(orig, Files.readAllBytes(src.toPath()));

        byte[] cleaned = Files.readAllBytes(res.outputFile.toPath());
        assertFalse(containsAscii(cleaned, "TOP_META_SECRET"));
        assertFalse(containsAscii(cleaned, "GPS_XYZ"));
        assertTrue(containsAscii(cleaned, "REAL_VIDEO_FRAMES_START_HERE"));

        int delta = topMeta.length + udta.length;
        assertEquals(orig.length - delta, cleaned.length);
        int expectedNewOffset = origMdatPayloadOffset - delta;

        // Verify stco and co64 offsets point directly at mdat payload bytes!
        int stcoOff = indexOfBox(cleaned, "stco");
        assertTrue(stcoOff > 0);
        int updatedStcoVal = (int) u32be(cleaned, stcoOff + 16);
        assertEquals(expectedNewOffset, updatedStcoVal);
        assertEquals("REAL_VIDEO_FRAMES_START_HERE",
                new String(cleaned, updatedStcoVal, mdatPayload.length, StandardCharsets.ISO_8859_1));

        int co64Off = indexOfBox(cleaned, "co64");
        assertTrue(co64Off > 0);
        long updatedCo64Val = u64be(cleaned, co64Off + 16);
        assertEquals(expectedNewOffset, updatedCo64Val);
    }

    @Test
    public void scrubsHeifExifAndXmpPayloadsInPlacePreservingMetaAndImage() throws Exception {
        File cacheDir = tmp.newFolder("cache");
        byte[] ftyp = makeBox("ftyp", concat("heic".getBytes(StandardCharsets.ISO_8859_1), new byte[4]));

        byte[] imgData = "HEVC_IMAGE_PAYLOAD".getBytes(StandardCharsets.ISO_8859_1);
        byte[] exifData = concat(new byte[]{0, 0, 0, 0}, "MM_EXIF_GPS_SECRET".getBytes(StandardCharsets.ISO_8859_1));
        byte[] xmpData = "<x:xmpmeta>HOME_ADDR</x:xmpmeta>".getBytes(StandardCharsets.ISO_8859_1);
        byte[] mdat = makeBox("mdat", concat(imgData, exifData, xmpData));

        // Build iinf v0 with 3 infe v2 entries (id 1=hvc1, 2=Exif, 3=mime xmp)
        byte[] infe1 = makeInfeV2(1, "hvc1", "");
        byte[] infe2 = makeInfeV2(2, "Exif", "");
        byte[] infe3 = makeInfeV2(3, "mime", "application/rdf+xml");
        byte[] iinf = makeBox("iinf", concat(new byte[]{0, 0, 0, 0, 0, 3}, infe1, infe2, infe3));

        // Build placeholder meta to compute absolute file offsets for iloc
        byte[] ilocPlaceholder = makeIlocV0(0, imgData.length, 0, exifData.length, 0, xmpData.length);
        byte[] metaPlaceholder = makeBox("meta", concat(new byte[4], iinf, ilocPlaceholder));
        int mdatDataBase = ftyp.length + metaPlaceholder.length + 8;

        byte[] iloc = makeIlocV0(
                mdatDataBase, imgData.length,
                mdatDataBase + imgData.length, exifData.length,
                mdatDataBase + imgData.length + exifData.length, xmpData.length);
        byte[] meta = makeBox("meta", concat(new byte[4], iinf, iloc));

        byte[] orig = concat(ftyp, meta, mdat);
        File src = writeTempFile("photo.heic", orig);

        MediaMetadataCleaner.CleanResult res = MediaMetadataCleaner.cleanToCache(src, cacheDir);
        assertTrue(res.modified);
        assertEquals(MediaMetadataCleaner.Format.HEIF, res.format);
        assertEquals(2, res.strippedItems);
        assertArrayEquals(orig, Files.readAllBytes(src.toPath()));

        byte[] cleaned = Files.readAllBytes(res.outputFile.toPath());
        assertEquals(orig.length, cleaned.length); // exact size & iloc offsets preserved
        assertTrue(containsAscii(cleaned, "HEVC_IMAGE_PAYLOAD"));
        assertTrue(containsAscii(cleaned, "meta"));
        assertFalse(containsAscii(cleaned, "GPS_SECRET"));
        assertFalse(containsAscii(cleaned, "HOME_ADDR"));
    }

    @Test
    public void fallsBackUntouchedOnMalformedFilesAndEvictsOldCache() throws Exception {
        File cacheDir = tmp.newFolder("cache");

        // Truncated JPEG
        File badJpg = writeTempFile("bad.jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0x05, 0x00});
        MediaMetadataCleaner.CleanResult r1 = MediaMetadataCleaner.cleanToCache(badJpg, cacheDir);
        assertFalse(r1.modified);
        assertEquals(badJpg, r1.outputFile);

        // Truncated PNG
        File badPng = writeTempFile("bad.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 5});
        MediaMetadataCleaner.CleanResult r2 = MediaMetadataCleaner.cleanToCache(badPng, cacheDir);
        assertFalse(r2.modified);

        // Unknown format
        File txt = writeTempFile("note.txt", "hello world secret".getBytes(StandardCharsets.UTF_8));
        MediaMetadataCleaner.CleanResult r3 = MediaMetadataCleaner.cleanToCache(txt, cacheDir);
        assertFalse(r3.modified);

        // Unknown ftyp brand (e.g. Canon CR3/crx ) must fall back untouched without deleting meta
        byte[] crx = concat(
                makeBox("ftyp", concat("crx ".getBytes(StandardCharsets.ISO_8859_1), new byte[4])),
                makeBox("meta", concat(new byte[4], "REQUIRED_META".getBytes(StandardCharsets.ISO_8859_1))),
                makeBox("mdat", "RAW_SENSOR".getBytes(StandardCharsets.ISO_8859_1)));
        File crxFile = writeTempFile("photo.cr3", crx);
        MediaMetadataCleaner.CleanResult rCrx = MediaMetadataCleaner.cleanToCache(crxFile, cacheDir);
        assertEquals(MediaMetadataCleaner.Format.UNKNOWN, rCrx.format);
        assertFalse(rCrx.modified);
        assertEquals(crxFile, rCrx.outputFile);

        // AVIF (ftypavif) routes to HEIF handler so required top-level meta box stays intact
        byte[] avifImg = "AV1_IMAGE_DATA".getBytes(StandardCharsets.ISO_8859_1);
        byte[] avifExif = concat(new byte[]{0, 0, 0, 0}, "MM_AVIF_GPS".getBytes(StandardCharsets.ISO_8859_1));
        byte[] avifFtyp = makeBox("ftyp", concat("avif".getBytes(StandardCharsets.ISO_8859_1), new byte[4]));
        byte[] avifInfe1 = makeInfeV2(1, "av01", "");
        byte[] avifInfe2 = makeInfeV2(2, "Exif", "");
        byte[] avifIinf = makeBox("iinf", concat(new byte[]{0, 0, 0, 0, 0, 2}, avifInfe1, avifInfe2));
        byte[] avifIlocPh = makeIlocV0Two(0, avifImg.length, 0, avifExif.length);
        byte[] avifMetaPh = makeBox("meta", concat(new byte[4], avifIinf, avifIlocPh));
        int avifMdatBase = avifFtyp.length + avifMetaPh.length + 8;
        byte[] avifIloc = makeIlocV0Two(avifMdatBase, avifImg.length, avifMdatBase + avifImg.length, avifExif.length);
        byte[] avifMeta = makeBox("meta", concat(new byte[4], avifIinf, avifIloc));
        byte[] avifMdat = makeBox("mdat", concat(avifImg, avifExif));
        File avifFile = writeTempFile("img.avif", concat(avifFtyp, avifMeta, avifMdat));
        MediaMetadataCleaner.CleanResult rAvif = MediaMetadataCleaner.cleanToCache(avifFile, cacheDir);
        assertEquals(MediaMetadataCleaner.Format.HEIF, rAvif.format);
        assertTrue(rAvif.modified);
        byte[] avifCleaned = Files.readAllBytes(rAvif.outputFile.toPath());
        assertTrue(containsAscii(avifCleaned, "meta"));
        assertTrue(containsAscii(avifCleaned, "AV1_IMAGE_DATA"));
        assertFalse(containsAscii(avifCleaned, "AVIF_GPS"));

        // JPEG with existing minimal Orientation APP1 + XMP APP1 must NOT emit duplicate Orientation APP1
        ByteArrayOutputStream dupJpg = new ByteArrayOutputStream();
        dupJpg.write(0xFF); dupJpg.write(0xD8);
        byte[] minOri = MediaMetadataCleaner.buildMinimalOrientationApp1(6);
        dupJpg.write(minOri, 0, minOri.length);
        writeJpegSeg(dupJpg, 0xE1, "http://ns.adobe.com/xap/1.0/\0<xmp/>".getBytes(StandardCharsets.ISO_8859_1));
        dupJpg.write(0xFF); dupJpg.write(0xDA);
        byte[] scan = "SCAN_PIXELS".getBytes(StandardCharsets.ISO_8859_1);
        dupJpg.write(scan, 0, scan.length);
        dupJpg.write(0xFF); dupJpg.write(0xD9);
        File dupFile = writeTempFile("dup_ori.jpg", dupJpg.toByteArray());
        MediaMetadataCleaner.CleanResult rDup = MediaMetadataCleaner.cleanToCache(dupFile, cacheDir);
        assertTrue(rDup.modified);
        byte[] dupCleaned = Files.readAllBytes(rDup.outputFile.toPath());
        int firstApp1 = indexOfMarker(dupCleaned, 0xE1);
        assertTrue(firstApp1 > 0);
        int firstApp1Len = u16be(dupCleaned, firstApp1 + 2);
        assertEquals(-1, indexOfMarkerFrom(dupCleaned, 0xE1, firstApp1 + 2 + firstApp1Len));
        assertFalse(containsAscii(dupCleaned, "adobe.com/xap"));

        // Bounded cache eviction check
        File tinyCache = tmp.newFolder("tiny_cache");
        File f1 = writeTempFile("a.jpg", buildSyntheticJpeg(true, 1));
        File f2 = writeTempFile("b.jpg", buildSyntheticJpeg(true, 1));
        MediaMetadataCleaner.CleanResult c1 = MediaMetadataCleaner.cleanToCache(f1, tinyCache, 100L, 1024 * 1024L);
        assertTrue(c1.modified);
        c1.outputFile.setLastModified(System.currentTimeMillis() - 10_000L);
        MediaMetadataCleaner.CleanResult c2 = MediaMetadataCleaner.cleanToCache(f2, tinyCache, 100L, 1024 * 1024L);
        assertTrue(c2.modified);
        assertFalse("Oldest cached file should be evicted", c1.outputFile.exists());
        assertTrue(c2.outputFile.exists());
    }

    private static byte[] makeIlocV0Two(int off1, int len1, int off2, int len2) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(new byte[]{0, 0, 0, 0}, 0, 4);
        b.write(0x44);
        b.write(0x00);
        b.write(0); b.write(2);
        int[][] items = {{1, off1, len1}, {2, off2, len2}};
        for (int[] it : items) {
            b.write((it[0] >> 8) & 0xFF); b.write(it[0] & 0xFF);
            b.write(0); b.write(0);
            b.write(0); b.write(1);
            writeU32be(b, it[1]);
            writeU32be(b, it[2]);
        }
        return makeBox("iloc", b.toByteArray());
    }

    // ---- Synthetic fixture builders ----

    private File writeTempFile(String name, byte[] data) throws Exception {
        File f = tmp.newFile(name);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data);
        }
        return f;
    }

    private static byte[] buildSyntheticJpeg(boolean littleEndian, int orientation) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF); out.write(0xD8); // SOI
        writeJpegSeg(out, 0xE0, concat("JFIF\0".getBytes(StandardCharsets.ISO_8859_1), new byte[]{1, 2, 0, 0, 1, 0, 1, 0, 0}));
        writeJpegSeg(out, 0xE1, buildExifPayload(littleEndian, orientation));
        writeJpegSeg(out, 0xE1, "http://ns.adobe.com/xap/1.0/\0<xmp/>".getBytes(StandardCharsets.ISO_8859_1));
        writeJpegSeg(out, 0xE2, "ICC_PROFILE\0\1\1DATA".getBytes(StandardCharsets.ISO_8859_1));
        writeJpegSeg(out, 0xEC, "APP12_TAG".getBytes(StandardCharsets.ISO_8859_1));
        writeJpegSeg(out, 0xED, "IPTC_SECRET".getBytes(StandardCharsets.ISO_8859_1));
        writeJpegSeg(out, 0xFE, "SECRET_COMMENT".getBytes(StandardCharsets.ISO_8859_1));
        writeJpegSeg(out, 0xDB, new byte[6]); // DQT stub
        out.write(0xFF); out.write(0xDA); // SOS
        byte[] scan = "SCAN_PIXELS".getBytes(StandardCharsets.ISO_8859_1);
        out.write(scan, 0, scan.length);
        out.write(0xFF); out.write(0xD9); // EOI
        return out.toByteArray();
    }

    private static byte[] buildExifPayload(boolean le, int orientation) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] hdr = "Exif\0\0".getBytes(StandardCharsets.ISO_8859_1);
        b.write(hdr, 0, hdr.length);
        if (le) {
            b.write(new byte[]{'I', 'I', 0x2A, 0x00, 0x08, 0x00, 0x00, 0x00}, 0, 8);
            b.write(new byte[]{0x02, 0x00}, 0, 2); // 2 tags
            // Tag 0x010F Make (ASCII)
            b.write(new byte[]{0x0F, 0x01, 0x02, 0x00, 0x0A, 0x00, 0x00, 0x00, 0x26, 0x00, 0x00, 0x00}, 0, 12);
            // Tag 0x0112 Orientation (SHORT)
            b.write(new byte[]{0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, (byte) orientation, 0x00, 0x00, 0x00}, 0, 12);
        } else {
            b.write(new byte[]{'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08}, 0, 8);
            b.write(new byte[]{0x00, 0x02}, 0, 2);
            b.write(new byte[]{0x01, 0x0F, 0x00, 0x02, 0x00, 0x00, 0x00, 0x0A, 0x00, 0x00, 0x00, 0x26}, 0, 12);
            b.write(new byte[]{0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, (byte) orientation, 0x00, 0x00}, 0, 12);
        }
        b.write(new byte[]{0, 0, 0, 0}, 0, 4); // next IFD
        byte[] extra = "Canon EOS GPS_LAT_37".getBytes(StandardCharsets.ISO_8859_1);
        b.write(extra, 0, extra.length);
        return b.toByteArray();
    }

    private static void writeJpegSeg(ByteArrayOutputStream out, int marker, byte[] payload) {
        out.write(0xFF);
        out.write(marker);
        int len = payload.length + 2;
        out.write((len >> 8) & 0xFF);
        out.write(len & 0xFF);
        out.write(payload, 0, payload.length);
    }

    private static void writePngChunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] t = type.getBytes(StandardCharsets.ISO_8859_1);
        writeU32be(out, data.length);
        out.write(t, 0, 4);
        out.write(data, 0, data.length);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        writeU32be(out, crc.getValue());
    }

    private static boolean verifyAllPngCrcs(byte[] png) {
        int pos = 8;
        while (pos + 12 <= png.length) {
            int len = (int) u32be(png, pos);
            CRC32 crc = new CRC32();
            crc.update(png, pos + 4, 4 + len);
            long actual = u32be(png, pos + 8 + len);
            if (crc.getValue() != actual) return false;
            pos += 12 + len;
        }
        return pos == png.length;
    }

    private static void writeRiffChunk(ByteArrayOutputStream out, String fourCc, byte[] data) {
        out.write(fourCc.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        writeU32le(out, data.length);
        out.write(data, 0, data.length);
        if ((data.length & 1) != 0) out.write(0);
    }

    private static byte[] makeBox(String type, byte[] body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeU32be(out, 8 + body.length);
        out.write(type.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    private static byte[] buildStco(int offset) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(new byte[]{0, 0, 0, 0, 0, 0, 0, 1}, 0, 8);
        writeU32be(b, offset);
        return b.toByteArray();
    }

    private static byte[] buildCo64(long offset) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(new byte[]{0, 0, 0, 0, 0, 0, 0, 1}, 0, 8);
        writeU32be(b, offset >>> 32);
        writeU32be(b, offset & 0xFFFFFFFFL);
        return b.toByteArray();
    }

    private static byte[] makeInfeV2(int id, String type, String contentType) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(new byte[]{2, 0, 0, 0}, 0, 4);
        b.write((id >> 8) & 0xFF); b.write(id & 0xFF);
        b.write(0); b.write(0); // protection_index
        b.write(type.getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        b.write(0); // empty item_name
        if (!contentType.isEmpty()) {
            byte[] ct = contentType.getBytes(StandardCharsets.ISO_8859_1);
            b.write(ct, 0, ct.length);
            b.write(0);
        }
        return makeBox("infe", b.toByteArray());
    }

    private static byte[] makeIlocV0(int off1, int len1, int off2, int len2, int off3, int len3) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(new byte[]{0, 0, 0, 0}, 0, 4); // version=0, flags=0
        b.write(0x44); // offset_size=4, length_size=4
        b.write(0x00); // base_offset_size=0, reserved=0
        b.write(0); b.write(3); // item_count=3
        int[][] items = {{1, off1, len1}, {2, off2, len2}, {3, off3, len3}};
        for (int[] it : items) {
            b.write((it[0] >> 8) & 0xFF); b.write(it[0] & 0xFF);
            b.write(0); b.write(0); // data_ref_index
            b.write(0); b.write(1); // extent_count
            writeU32be(b, it[1]);
            writeU32be(b, it[2]);
        }
        return makeBox("iloc", b.toByteArray());
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (byte[] p : parts) b.write(p, 0, p.length);
        return b.toByteArray();
    }

    private static boolean containsAscii(byte[] data, String needle) {
        byte[] n = needle.getBytes(StandardCharsets.ISO_8859_1);
        outer:
        for (int i = 0; i <= data.length - n.length; i++) {
            for (int j = 0; j < n.length; j++) {
                if (data[i + j] != n[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    private static int indexOfMarker(byte[] jpg, int marker) {
        return indexOfMarkerFrom(jpg, marker, 2);
    }

    private static int indexOfMarkerFrom(byte[] jpg, int marker, int from) {
        int pos = from;
        while (pos + 4 <= jpg.length) {
            if ((jpg[pos] & 0xFF) != 0xFF) return -1;
            int m = jpg[pos + 1] & 0xFF;
            if (m == marker) return pos;
            if (m == 0xDA || m == 0xD9) return -1;
            int len = u16be(jpg, pos + 2);
            pos += 2 + len;
        }
        return -1;
    }

    private static int indexOfBox(byte[] mp4, String type) {
        byte[] t = type.getBytes(StandardCharsets.ISO_8859_1);
        outer:
        for (int i = 4; i <= mp4.length - 4; i++) {
            for (int j = 0; j < 4; j++) {
                if (mp4[i + j] != t[j]) continue outer;
            }
            return i - 4;
        }
        return -1;
    }

    private static int u16be(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static long u32be(byte[] b, int off) {
        return ((long) (b[off] & 0xFF) << 24) | ((long) (b[off + 1] & 0xFF) << 16)
                | ((long) (b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFFL);
    }

    private static long u32le(byte[] b, int off) {
        return (b[off] & 0xFFL) | ((long) (b[off + 1] & 0xFF) << 8)
                | ((long) (b[off + 2] & 0xFF) << 16) | ((long) (b[off + 3] & 0xFF) << 24);
    }

    private static long u64be(byte[] b, int off) {
        return (u32be(b, off) << 32) | u32be(b, off + 4);
    }

    private static void writeU32be(ByteArrayOutputStream out, long v) {
        out.write((int) ((v >>> 24) & 0xFF));
        out.write((int) ((v >>> 16) & 0xFF));
        out.write((int) ((v >>> 8) & 0xFF));
        out.write((int) (v & 0xFF));
    }

    private static void writeU32le(ByteArrayOutputStream out, long v) {
        out.write((int) (v & 0xFF));
        out.write((int) ((v >>> 8) & 0xFF));
        out.write((int) ((v >>> 16) & 0xFF));
        out.write((int) ((v >>> 24) & 0xFF));
    }
}
