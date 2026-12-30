package com.magiii.televipnext.features.privacy;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java, non-destructive metadata stripper for outgoing JPEG, PNG, WebP, MP4/MOV/M4V,
 * and HEIF/HEIC media files. Always writes cleaned output to a bounded cache directory and
 * falls back untouched on any unrecognized or malformed layout.
 */
public final class MediaMetadataCleaner {

    public enum Format {
        UNKNOWN, JPEG, PNG, WEBP, MP4, HEIF
    }

    public static final class CleanResult {
        public final File outputFile;
        public final Format format;
        public final boolean modified;
        public final int strippedItems;

        public CleanResult(File outputFile, Format format, boolean modified, int strippedItems) {
            this.outputFile = outputFile;
            this.format = format;
            this.modified = modified;
            this.strippedItems = strippedItems;
        }
    }

    public static final long DEFAULT_MAX_CACHE_BYTES = 64L * 1024L * 1024L;
    public static final long DEFAULT_MAX_FILE_BYTES = 256L * 1024L * 1024L;
    private static final int MAX_IN_MEMORY_MOOV_BYTES = 32 * 1024 * 1024;
    private static final int MAX_IN_MEMORY_IMAGE_BYTES = 64 * 1024 * 1024;
    private static final int IO_BUFFER_SIZE = 64 * 1024;

    private static final byte[] PNG_SIG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private static final Set<String> PNG_STRIP_CHUNKS = new HashSet<>(Arrays.asList(
            "eXIf", "tEXt", "zTXt", "iTXt", "tIME"
    ));

    private static final Set<String> MP4_BRANDS = new HashSet<>(Arrays.asList(
            "isom", "iso2", "iso3", "iso4", "iso5", "iso6",
            "mp41", "mp42", "avc1", "qt  ",
            "m4v ", "m4a ", "m4b ", "m4p ",
            "3gp4", "3gp5", "3gp6", "3gp7", "3g2a",
            "f4v ", "mp71", "dash", "msnv"
    ));

    private static final Set<String> HEIF_BRANDS = new HashSet<>(Arrays.asList(
            "heic", "heix", "hevc", "hevx", "heim", "heis", "hevm", "hevs",
            "mif1", "msf1", "avif", "avis", "miaf"
    ));

    private static final byte[] EXIF_HEADER = new byte[]{'E', 'x', 'i', 'f', 0, 0};

    private MediaMetadataCleaner() {}

    /**
     * Produces a cleaned copy of {@code source} inside {@code cacheDir} when metadata is found.
     * Never modifies {@code source}. Returns {@code source} with {@code modified = false} if
     * no strippable metadata exists, the format is unsupported, or parsing encounters any anomaly.
     */
    public static CleanResult cleanToCache(File source, File cacheDir) {
        return cleanToCache(source, cacheDir, DEFAULT_MAX_CACHE_BYTES, DEFAULT_MAX_FILE_BYTES);
    }

    public static CleanResult cleanToCache(
            File source, File cacheDir, long maxCacheBytes, long maxFileBytes) {
        if (source == null || cacheDir == null || !source.isFile() || !source.canRead()) {
            return new CleanResult(source, Format.UNKNOWN, false, 0);
        }
        try {
            if (isInsideDirectory(source, cacheDir)) {
                return new CleanResult(source, Format.UNKNOWN, false, 0);
            }
        } catch (Throwable ignored) {}

        long fileLen = source.length();
        if (fileLen < 12L || fileLen > maxFileBytes) {
            return new CleanResult(source, Format.UNKNOWN, false, 0);
        }

        Format format = detectFormat(source);
        if (format == Format.UNKNOWN) {
            return new CleanResult(source, Format.UNKNOWN, false, 0);
        }

        if (!cacheDir.exists() && !cacheDir.mkdirs()) {
            return new CleanResult(source, format, false, 0);
        }

        String ext = extractExtension(source.getName());
        String key = buildCacheFileName(source, fileLen, ext);
        File target = new File(cacheDir, key);
        if (target.isFile() && target.length() > 0L) {
            target.setLastModified(System.currentTimeMillis());
            return new CleanResult(target, format, true, 1);
        }

        File tmp = new File(cacheDir, key + ".tmp." + Thread.currentThread().getId());
        try {
            int stripped;
            switch (format) {
                case JPEG:
                    stripped = cleanJpeg(source, tmp, fileLen);
                    break;
                case PNG:
                    stripped = cleanPng(source, tmp, fileLen);
                    break;
                case WEBP:
                    stripped = cleanWebp(source, tmp, fileLen);
                    break;
                case MP4:
                    stripped = cleanMp4(source, tmp, fileLen);
                    break;
                case HEIF:
                    stripped = cleanHeif(source, tmp, fileLen);
                    break;
                default:
                    stripped = 0;
                    break;
            }
            if (stripped <= 0 || !tmp.isFile() || tmp.length() == 0L) {
                deleteQuietly(tmp);
                return new CleanResult(source, format, false, 0);
            }
            if (!tmp.renameTo(target)) {
                // Concurrent write may already have published target
                deleteQuietly(tmp);
                if (target.isFile() && target.length() > 0L) {
                    return new CleanResult(target, format, true, stripped);
                }
                return new CleanResult(source, format, false, 0);
            }
            trimCache(cacheDir, maxCacheBytes, target);
            return new CleanResult(target, format, true, stripped);
        } catch (Throwable ignored) {
            deleteQuietly(tmp);
            return new CleanResult(source, format, false, 0);
        }
    }

    public static Format detectFormat(File file) {
        byte[] head = new byte[16];
        int n;
        try (InputStream in = new FileInputStream(file)) {
            n = readUpTo(in, head, head.length);
        } catch (IOException e) {
            return Format.UNKNOWN;
        }
        return detectFormat(head, n);
    }

    public static Format detectFormat(byte[] head, int len) {
        if (head == null || len < 2) return Format.UNKNOWN;
        if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8) {
            return Format.JPEG;
        }
        if (len >= 8 && matchesBytes(head, 0, PNG_SIG)) {
            return Format.PNG;
        }
        if (len >= 12
                && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
            return Format.WEBP;
        }
        if (len >= 12
                && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') {
            String brand = ascii(head, 8, 4).toLowerCase(Locale.ROOT);
            if (HEIF_BRANDS.contains(brand)) {
                return Format.HEIF;
            }
            if (MP4_BRANDS.contains(brand)) {
                return Format.MP4;
            }
            return Format.UNKNOWN;
        }
        return Format.UNKNOWN;
    }

    // -------------------------------------------------------------------------
    // JPEG: strip APP1 (preserve Orientation 2..8 as minimal 1-tag APP1), APP12, APP13, COM
    // -------------------------------------------------------------------------

    private static int cleanJpeg(File src, File dst, long fileLen) throws IOException {
        if (fileLen > MAX_IN_MEMORY_IMAGE_BYTES) return 0;
        byte[] data = readAllBytes(src, (int) fileLen);
        if (data.length < 4 || (data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0xD8) return 0;

        // First scan segments to validate structure & read EXIF orientation before writing
        int orientation = 1;
        int stripped = 0;
        int pos = 2;
        boolean sawSos = false;
        boolean sawNonMinimalApp1 = false;
        boolean keptMinimalOriApp1 = false;

        List<int[]> segments = new ArrayList<>(); // {segStart, segEnd, action(0=keep,1=strip,2=strip+emitOriSlot)}
        while (pos < data.length) {
            int markerStart = pos;
            if ((data[pos] & 0xFF) != 0xFF) return 0;
            while (pos < data.length && (data[pos] & 0xFF) == 0xFF) pos++;
            if (pos >= data.length) return 0;
            int marker = data[pos++] & 0xFF;

            if (marker == 0xD9) { // EOI
                segments.add(new int[]{markerStart, pos, 0});
                break;
            }
            if (marker == 0xDA) { // SOS — rest of file is entropy-coded scan data
                segments.add(new int[]{markerStart, data.length, 0});
                sawSos = true;
                break;
            }
            if (marker == 0x00 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                segments.add(new int[]{markerStart, pos, 0});
                continue;
            }
            if (pos + 2 > data.length) return 0;
            int segLen = readU16BE(data, pos);
            if (segLen < 2 || pos + segLen > data.length) return 0;
            int segEnd = pos + segLen;
            int payloadOff = pos + 2;
            int payloadLen = segLen - 2;

            if (marker == 0xE1) { // APP1 (EXIF / XMP)
                if (isMinimalOrientationApp1(data, payloadOff, payloadLen)) {
                    segments.add(new int[]{markerStart, segEnd, 0});
                    keptMinimalOriApp1 = true;
                    int ori = parseExifOrientation(data, payloadOff, payloadLen);
                    if (ori >= 2 && ori <= 8) orientation = ori;
                } else {
                    sawNonMinimalApp1 = true;
                    int ori = parseExifOrientation(data, payloadOff, payloadLen);
                    if (ori >= 2 && ori <= 8 && orientation == 1) {
                        orientation = ori;
                    }
                    stripped++;
                    segments.add(new int[]{markerStart, segEnd, 1});
                }
            } else if (marker == 0xEC || marker == 0xED || marker == 0xFE) { // APP12, APP13, COM
                stripped++;
                segments.add(new int[]{markerStart, segEnd, 1});
            } else {
                segments.add(new int[]{markerStart, segEnd, 0});
            }
            pos = segEnd;
        }

        if (!sawSos || stripped == 0) return 0;

        byte[] minimalOriApp1 = (!keptMinimalOriApp1 && orientation >= 2 && orientation <= 8 && sawNonMinimalApp1)
                ? buildMinimalOrientationApp1(orientation) : null;
        boolean oriWritten = minimalOriApp1 == null;
        boolean hasApp0 = false;
        for (int[] seg : segments) {
            if (seg[2] == 0 && seg[1] - seg[0] >= 4 && (data[seg[0] + 1] & 0xFF) == 0xE0) {
                hasApp0 = true;
                break;
            }
        }

        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(dst), IO_BUFFER_SIZE)) {
            out.write(0xFF);
            out.write(0xD8);
            for (int[] seg : segments) {
                int start = seg[0];
                int end = seg[1];
                int action = seg[2];
                if (action == 1) {
                    if (!oriWritten && !hasApp0) {
                        out.write(minimalOriApp1);
                        oriWritten = true;
                    }
                    continue;
                }
                out.write(data, start, end - start);
                if (!oriWritten && hasApp0 && end - start >= 4 && (data[start + 1] & 0xFF) == 0xE0) {
                    out.write(minimalOriApp1);
                    oriWritten = true;
                }
            }
            if (!oriWritten) {
                return 0;
            }
        }
        return stripped;
    }

    static int parseExifOrientation(byte[] data, int off, int len) {
        if (len < 14 || !matchesBytes(data, off, EXIF_HEADER)) return 1;
        int tiff = off + 6;
        int tiffLen = len - 6;
        if (tiffLen < 8) return 1;

        boolean littleEndian;
        if (data[tiff] == 'I' && data[tiff + 1] == 'I') {
            littleEndian = true;
        } else if (data[tiff] == 'M' && data[tiff + 1] == 'M') {
            littleEndian = false;
        } else {
            return 1;
        }
        int magic = readU16(data, tiff + 2, littleEndian);
        if (magic != 0x002A) return 1;
        long ifdOff = readU32(data, tiff + 4, littleEndian);
        if (ifdOff < 8 || ifdOff + 2 > tiffLen) return 1;

        int ifd = tiff + (int) ifdOff;
        int entryCount = readU16(data, ifd, littleEndian);
        int cursor = ifd + 2;
        for (int i = 0; i < entryCount; i++) {
            if (cursor + 12 > tiff + tiffLen) return 1;
            int tag = readU16(data, cursor, littleEndian);
            int type = readU16(data, cursor + 2, littleEndian);
            long count = readU32(data, cursor + 4, littleEndian);
            if (tag == 0x0112 && type == 3 && count == 1) {
                int ori = readU16(data, cursor + 8, littleEndian);
                return (ori >= 1 && ori <= 8) ? ori : 1;
            }
            cursor += 12;
        }
        return 1;
    }

    private static boolean isMinimalOrientationApp1(byte[] data, int off, int len) {
        if (len != 32) return false;
        if (!matchesBytes(data, off, EXIF_HEADER)) return false;
        return data[off + 6] == 'M' && data[off + 7] == 'M'
                && data[off + 8] == 0x00 && data[off + 9] == 0x2A
                && readU16BE(data, off + 14) == 1
                && readU16BE(data, off + 16) == 0x0112;
    }

    static byte[] buildMinimalOrientationApp1(int orientation) {
        // FF E1 (2) + length 0x0022=34 (2) + "Exif\0\0" (6) + TIFF header (8)
        // + IFD count=1 (2) + Orientation entry (12) + nextIFD=0 (4) = 36 bytes total
        return new byte[]{
                (byte) 0xFF, (byte) 0xE1,
                0x00, 0x22,
                'E', 'x', 'i', 'f', 0x00, 0x00,
                'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,
                0x00, 0x01,
                0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01,
                0x00, (byte) (orientation & 0xFF), 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00
        };
    }

    // -------------------------------------------------------------------------
    // PNG: strip eXIf, tEXt, zTXt, iTXt, tIME (preserve critical/visual chunks + CRCs)
    // -------------------------------------------------------------------------

    private static int cleanPng(File src, File dst, long fileLen) throws IOException {
        if (fileLen < 8L) return 0;
        List<long[]> chunks = new ArrayList<>(); // {offset, totalChunkLen, strip(0/1)}
        int stripped = 0;
        boolean sawIhdr = false;
        boolean sawIend = false;

        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            byte[] sig = new byte[8];
            raf.readFully(sig);
            if (!matchesBytes(sig, 0, PNG_SIG)) return 0;

            long pos = 8L;
            byte[] hdr = new byte[8];
            while (pos + 12L <= fileLen) {
                raf.seek(pos);
                raf.readFully(hdr);
                long chunkLen = readU32BE(hdr, 0);
                String type = ascii(hdr, 4, 4);
                long totalLen = 12L + chunkLen;
                if (chunkLen < 0 || pos + totalLen > fileLen) return 0;
                if (!sawIhdr) {
                    if (!"IHDR".equals(type)) return 0;
                    sawIhdr = true;
                }
                boolean strip = PNG_STRIP_CHUNKS.contains(type);
                if (strip) stripped++;
                chunks.add(new long[]{pos, totalLen, strip ? 1L : 0L});
                pos += totalLen;
                if ("IEND".equals(type)) {
                    sawIend = true;
                    break;
                }
            }
        }
        if (!sawIhdr || !sawIend || stripped == 0) return 0;

        try (RandomAccessFile in = new RandomAccessFile(src, "r");
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst), IO_BUFFER_SIZE)) {
            out.write(PNG_SIG);
            byte[] buf = new byte[IO_BUFFER_SIZE];
            for (long[] c : chunks) {
                if (c[2] == 1L) continue;
                copyRange(in, c[0], c[1], out, buf);
            }
        }
        return stripped;
    }

    // -------------------------------------------------------------------------
    // WebP (RIFF): strip EXIF and XMP  chunks, update RIFF size and VP8X flags
    // -------------------------------------------------------------------------

    private static int cleanWebp(File src, File dst, long fileLen) throws IOException {
        if (fileLen < 12L) return 0;
        List<long[]> chunks = new ArrayList<>(); // {offset, totalWithPad, strip(0/1), isVp8x(0/1), payloadLen}
        int stripped = 0;
        boolean needVp8xFlagClear = false;
        long newBodySize = 4L; // "WEBP"

        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            byte[] riffHdr = new byte[12];
            raf.readFully(riffHdr);
            if (riffHdr[0] != 'R' || riffHdr[1] != 'I' || riffHdr[2] != 'F' || riffHdr[3] != 'F'
                    || riffHdr[8] != 'W' || riffHdr[9] != 'E' || riffHdr[10] != 'B' || riffHdr[11] != 'P') {
                return 0;
            }
            long riffSize = readU32LE(riffHdr, 4);
            long riffEnd = Math.min(fileLen, 8L + riffSize);
            if (riffSize < 4L || 8L + riffSize > fileLen) return 0;

            long pos = 12L;
            byte[] hdr = new byte[8];
            while (pos < riffEnd) {
                if (pos + 8L > riffEnd) return 0;
                raf.seek(pos);
                raf.readFully(hdr);
                String fourCc = ascii(hdr, 0, 4);
                long chunkSize = readU32LE(hdr, 4);
                long pad = (chunkSize & 1L);
                long total = 8L + chunkSize + pad;
                if (pos + 8L + chunkSize > riffEnd) return 0;
                if (pos + total > riffEnd) total = riffEnd - pos;

                boolean strip = "EXIF".equals(fourCc) || "XMP ".equals(fourCc);
                boolean isVp8x = "VP8X".equals(fourCc) && chunkSize >= 10L && chunkSize <= 1024L;
                if (isVp8x) {
                    int flags = raf.readUnsignedByte();
                    if ((flags & 0x0C) != 0) needVp8xFlagClear = true;
                }
                if (strip) {
                    stripped++;
                } else {
                    newBodySize += total;
                }
                chunks.add(new long[]{pos, total, strip ? 1L : 0L, isVp8x ? 1L : 0L, chunkSize});
                pos += total;
            }
            if (pos != riffEnd) return 0;
        }

        if (stripped == 0 && !needVp8xFlagClear) return 0;
        if (newBodySize > 0xFFFFFFFFL) return 0;

        try (RandomAccessFile in = new RandomAccessFile(src, "r");
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst), IO_BUFFER_SIZE)) {
            byte[] riffHdr = new byte[12];
            riffHdr[0] = 'R'; riffHdr[1] = 'I'; riffHdr[2] = 'F'; riffHdr[3] = 'F';
            writeU32LE(riffHdr, 4, newBodySize);
            riffHdr[8] = 'W'; riffHdr[9] = 'E'; riffHdr[10] = 'B'; riffHdr[11] = 'P';
            out.write(riffHdr);

            byte[] buf = new byte[IO_BUFFER_SIZE];
            for (long[] c : chunks) {
                if (c[2] == 1L) continue;
                if (c[3] == 1L) {
                    byte[] vp8x = new byte[(int) c[1]];
                    in.seek(c[0]);
                    in.readFully(vp8x);
                    // Clear EXIF (0x08) and XMP (0x04) bits in VP8X flags byte
                    vp8x[8] = (byte) (vp8x[8] & ~0x0C);
                    out.write(vp8x);
                } else {
                    copyRange(in, c[0], c[1], out, buf);
                }
            }
        }
        return Math.max(stripped, 1);
    }

    // -------------------------------------------------------------------------
    // MP4 / MOV / M4V: strip udta (incl. GPS ©xyz, nested meta) & meta boxes,
    // update parent container sizes and shift stco/co64 chunk offsets
    // -------------------------------------------------------------------------

    private static final class BoxHeader {
        final long start;
        final long size;
        final int headerSize;
        final boolean isLargeSize;
        final boolean sizeZeroToEof;
        final String type;

        BoxHeader(long start, long size, int headerSize, boolean isLargeSize, boolean sizeZeroToEof, String type) {
            this.start = start;
            this.size = size;
            this.headerSize = headerSize;
            this.isLargeSize = isLargeSize;
            this.sizeZeroToEof = sizeZeroToEof;
            this.type = type;
        }
    }

    private static int cleanMp4(File src, File dst, long fileLen) throws IOException {
        List<BoxHeader> topBoxes = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            long pos = 0L;
            while (pos < fileLen) {
                BoxHeader bh = readBoxHeader(raf, pos, fileLen);
                if (bh == null) return 0;
                topBoxes.add(bh);
                pos += bh.size;
            }
        }
        if (topBoxes.isEmpty() || !"ftyp".equals(topBoxes.get(0).type)) return 0;

        List<long[]> removedRanges = new ArrayList<>();
        int strippedTopMeta = 0;
        long moovStart = -1L;
        long moovSize = -1L;
        boolean hasMoof = false;

        for (BoxHeader bh : topBoxes) {
            if ("meta".equals(bh.type)) {
                removedRanges.add(new long[]{bh.start, bh.start + bh.size});
                strippedTopMeta++;
            } else if ("moov".equals(bh.type)) {
                if (moovStart >= 0) return 0; // multiple moov boxes unsupported
                moovStart = bh.start;
                moovSize = bh.size;
            } else if ("moof".equals(bh.type)) {
                hasMoof = true;
            }
        }

        // Guard: require a moov box so non-movie ftyp containers never lose top-level meta
        if (moovStart < 0L) return 0;

        // Parse & rewrite moov in-memory to strip moov/udta, moov/meta, trak/udta, trak/meta
        byte[] moovBytes;
        byte[] newMoov = null;
        int strippedInMoov;
        if (moovSize > MAX_IN_MEMORY_MOOV_BYTES || moovSize < 8L) return 0;
        moovBytes = new byte[(int) moovSize];
        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            raf.seek(moovStart);
            raf.readFully(moovBytes);
        }
        BoxHeader moovHdr = readBoxHeader(moovBytes, 0, moovBytes.length);
        if (moovHdr == null) return 0;

        List<long[]> moovLocalRemoved = new ArrayList<>();
        strippedInMoov = collectMp4Removals(
                moovBytes, moovHdr.headerSize, moovBytes.length, moovStart, moovLocalRemoved);
        if (strippedInMoov > 0) {
            removedRanges.addAll(moovLocalRemoved);
        }

        if (removedRanges.isEmpty()) return 0;
        // Guard fragmented MP4 if anything before moof is removed
        if (hasMoof) return 0;

        removedRanges.sort(Comparator.comparingLong(a -> a[0]));

        // Build rewritten moov with adjusted parent sizes AND adjusted stco/co64 chunk offsets
        newMoov = rebuildMp4Box(moovBytes, 0, moovBytes.length, moovStart, removedRanges);
        if (newMoov == null) return 0;

        // Stream output file copying non-removed top-level boxes and substituting rebuilt moov
        try (RandomAccessFile in = new RandomAccessFile(src, "r");
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst), IO_BUFFER_SIZE)) {
            byte[] buf = new byte[IO_BUFFER_SIZE];
            for (BoxHeader bh : topBoxes) {
                if ("meta".equals(bh.type)) {
                    continue;
                }
                if ("moov".equals(bh.type) && newMoov != null) {
                    out.write(newMoov);
                } else {
                    copyRange(in, bh.start, bh.size, out, buf);
                }
            }
        }
        return strippedTopMeta + strippedInMoov;
    }

    private static int collectMp4Removals(
            byte[] buf, int start, int end, long fileBase, List<long[]> outRemoved) {
        int count = 0;
        int pos = start;
        while (pos < end) {
            BoxHeader bh = readBoxHeader(buf, pos, end);
            if (bh == null) return -1;
            int boxEnd = pos + (int) bh.size;
            if ("udta".equals(bh.type) || "meta".equals(bh.type)) {
                outRemoved.add(new long[]{fileBase + pos, fileBase + boxEnd});
                count++;
            } else if ("trak".equals(bh.type)) {
                int sub = collectMp4Removals(buf, pos + bh.headerSize, boxEnd, fileBase, outRemoved);
                if (sub < 0) return -1;
                count += sub;
            }
            pos = boxEnd;
        }
        return count;
    }

    private static byte[] rebuildMp4Box(
            byte[] buf, int start, int end, long fileBase, List<long[]> removedRanges) {
        BoxHeader bh = readBoxHeader(buf, start, end);
        if (bh == null) return null;
        int bodyStart = start + bh.headerSize;
        int bodyEnd = start + (int) bh.size;
        if (bodyEnd > end) return null;

        long absStart = fileBase + start;
        long absEnd = fileBase + bodyEnd;
        if (isExactRemovedRange(absStart, absEnd, removedRanges)) {
            return new byte[0];
        }

        if ("stco".equals(bh.type) || "co64".equals(bh.type)) {
            byte[] copy = Arrays.copyOfRange(buf, start, bodyEnd);
            if (!adjustChunkOffsets(copy, bh.headerSize, "co64".equals(bh.type), removedRanges)) {
                return null;
            }
            return copy;
        }

        if ("moov".equals(bh.type) || "trak".equals(bh.type)
                || "mdia".equals(bh.type) || "minf".equals(bh.type) || "stbl".equals(bh.type)) {
            ByteArrayOutputStream childrenOut = new ByteArrayOutputStream(bodyEnd - bodyStart);
            int pos = bodyStart;
            while (pos < bodyEnd) {
                BoxHeader ch = readBoxHeader(buf, pos, bodyEnd);
                if (ch == null) return null;
                byte[] rebuiltChild = rebuildMp4Box(buf, pos, pos + (int) ch.size, fileBase, removedRanges);
                if (rebuiltChild == null) return null;
                childrenOut.write(rebuiltChild, 0, rebuiltChild.length);
                pos += (int) ch.size;
            }
            byte[] children = childrenOut.toByteArray();
            long newSize = bh.headerSize + (long) children.length;
            byte[] out = new byte[(int) newSize];
            System.arraycopy(buf, start, out, 0, bh.headerSize);
            if (bh.isLargeSize) {
                writeU32BE(out, 0, 1L);
                writeU64BE(out, 8, newSize);
            } else if (!bh.sizeZeroToEof) {
                if (newSize > 0xFFFFFFFFL) return null;
                writeU32BE(out, 0, newSize);
            }
            System.arraycopy(children, 0, out, bh.headerSize, children.length);
            return out;
        }

        return Arrays.copyOfRange(buf, start, bodyEnd);
    }

    private static boolean adjustChunkOffsets(
            byte[] box, int headerSize, boolean is64, List<long[]> removedRanges) {
        if (box.length < headerSize + 8) return false;
        long entryCount = readU32BE(box, headerSize + 4);
        int entrySize = is64 ? 8 : 4;
        long expected = headerSize + 8L + entryCount * entrySize;
        if (entryCount < 0 || expected > box.length) return false;

        int pos = headerSize + 8;
        for (long i = 0; i < entryCount; i++) {
            long off = is64 ? readU64BE(box, pos) : readU32BE(box, pos);
            long shift = 0L;
            for (long[] r : removedRanges) {
                if (r[1] <= off) {
                    shift += (r[1] - r[0]);
                } else if (r[0] < off) {
                    // Chunk offset points inside a removed region — unsafe, abort!
                    return false;
                }
            }
            long updated = off - shift;
            if (updated < 0L) return false;
            if (is64) {
                writeU64BE(box, pos, updated);
            } else {
                if (updated > 0xFFFFFFFFL) return false;
                writeU32BE(box, pos, updated);
            }
            pos += entrySize;
        }
        return true;
    }

    private static boolean isExactRemovedRange(long start, long end, List<long[]> removedRanges) {
        for (long[] r : removedRanges) {
            if (r[0] == start && r[1] == end) return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // HEIF / HEIC: keep required top-level meta box intact; scrub Exif/XMP item
    // payloads safely in-place (preserving exact iloc offsets & lengths)
    // -------------------------------------------------------------------------

    private static final class HeifExtent {
        final int itemId;
        final long offset;
        final long length;
        final boolean isExif;

        HeifExtent(int itemId, long offset, long length, boolean isExif) {
            this.itemId = itemId;
            this.offset = offset;
            this.length = length;
            this.isExif = isExif;
        }
    }

    private static int cleanHeif(File src, File dst, long fileLen) throws IOException {
        List<BoxHeader> topBoxes = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            long pos = 0L;
            while (pos < fileLen) {
                BoxHeader bh = readBoxHeader(raf, pos, fileLen);
                if (bh == null) return 0;
                topBoxes.add(bh);
                pos += bh.size;
            }
        }
        if (topBoxes.isEmpty() || !"ftyp".equals(topBoxes.get(0).type)) return 0;

        BoxHeader metaBox = null;
        List<long[]> mdatRanges = new ArrayList<>();
        for (BoxHeader bh : topBoxes) {
            if ("meta".equals(bh.type)) {
                if (metaBox != null) return 0; // ambiguous multiple top-level meta
                metaBox = bh;
            } else if ("mdat".equals(bh.type)) {
                mdatRanges.add(new long[]{bh.start + bh.headerSize, bh.start + bh.size});
            }
        }
        if (metaBox == null || mdatRanges.isEmpty() || metaBox.size > MAX_IN_MEMORY_MOOV_BYTES) {
            return 0;
        }

        byte[] metaBytes = new byte[(int) metaBox.size];
        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            raf.seek(metaBox.start);
            raf.readFully(metaBytes);
        }

        // meta is a FullBox: headerSize + 4 (version+flags)
        int metaBodyStart = metaBox.headerSize + 4;
        if (metaBodyStart >= metaBytes.length) return 0;

        Map<Integer, Boolean> metadataItemIds = new HashMap<>(); // itemId -> isExif (false = XMP)
        byte[] iinfBox = null;
        byte[] ilocBox = null;

        int pos = metaBodyStart;
        while (pos < metaBytes.length) {
            BoxHeader bh = readBoxHeader(metaBytes, pos, metaBytes.length);
            if (bh == null) return 0;
            if ("iinf".equals(bh.type)) {
                iinfBox = Arrays.copyOfRange(metaBytes, pos, pos + (int) bh.size);
            } else if ("iloc".equals(bh.type)) {
                ilocBox = Arrays.copyOfRange(metaBytes, pos, pos + (int) bh.size);
            }
            pos += (int) bh.size;
        }
        if (iinfBox == null || ilocBox == null) return 0;
        if (!parseHeifIinf(iinfBox, metadataItemIds) || metadataItemIds.isEmpty()) {
            return 0;
        }

        List<HeifExtent> targetExtents = new ArrayList<>();
        List<long[]> otherExtents = new ArrayList<>();
        if (!parseHeifIloc(ilocBox, metadataItemIds, targetExtents, otherExtents) || targetExtents.isEmpty()) {
            return 0;
        }

        // Safety checks: every metadata extent must lie strictly inside an mdat payload
        // and must NOT overlap any non-metadata item extent
        List<HeifExtent> activeExtents = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(src, "r")) {
            for (HeifExtent ext : targetExtents) {
                if (ext.offset < 0 || ext.length <= 0 || ext.offset > fileLen || ext.length > fileLen - ext.offset) {
                    return 0;
                }
                long end = ext.offset + ext.length;
                if (!isContainedInAny(ext.offset, end, mdatRanges)) return 0;
                for (long[] other : otherExtents) {
                    if (other[0] < end && ext.offset < other[1]) return 0;
                }
                // Skip already-scrubbed items
                long scrubStart = ext.isExif && ext.length > 4 ? ext.offset + 4 : ext.offset;
                long scrubLen = end - scrubStart;
                if (scrubLen > 0 && hasNonZeroByte(raf, scrubStart, scrubLen)) {
                    activeExtents.add(ext);
                }
            }
        }
        if (activeExtents.isEmpty()) return 0;

        // Copy full file to tmp and zero metadata item payloads in-place
        copyFullFile(src, dst);
        try (RandomAccessFile outRaf = new RandomAccessFile(dst, "rw")) {
            byte[] zeros = new byte[4096];
            for (HeifExtent ext : activeExtents) {
                long scrubStart = ext.isExif && ext.length > 4 ? ext.offset + 4 : ext.offset;
                long remaining = (ext.offset + ext.length) - scrubStart;
                if (ext.isExif && ext.length >= 4) {
                    // Normalize 4-byte exif_tiff_header_offset to 0
                    outRaf.seek(ext.offset);
                    outRaf.write(zeros, 0, 4);
                }
                outRaf.seek(scrubStart);
                while (remaining > 0) {
                    int n = (int) Math.min(zeros.length, remaining);
                    outRaf.write(zeros, 0, n);
                    remaining -= n;
                }
            }
        }
        return activeExtents.size();
    }

    private static boolean parseHeifIinf(byte[] iinf, Map<Integer, Boolean> outMetaIds) {
        BoxHeader bh = readBoxHeader(iinf, 0, iinf.length);
        if (bh == null) return false;
        int fullStart = bh.headerSize;
        if (fullStart + 4 > iinf.length) return false;
        int version = iinf[fullStart] & 0xFF;
        int pos = fullStart + 4;
        long entryCount;
        if (version == 0) {
            if (pos + 2 > iinf.length) return false;
            entryCount = readU16BE(iinf, pos);
            pos += 2;
        } else if (version == 1) {
            if (pos + 4 > iinf.length) return false;
            entryCount = readU32BE(iinf, pos);
            pos += 4;
        } else {
            return false;
        }
        for (long i = 0; i < entryCount; i++) {
            BoxHeader infe = readBoxHeader(iinf, pos, iinf.length);
            if (infe == null || !"infe".equals(infe.type)) return false;
            int body = pos + infe.headerSize;
            int end = pos + (int) infe.size;
            if (body + 4 > end) return false;
            int infeVer = iinf[body] & 0xFF;
            int cur = body + 4;
            int itemId;
            if (infeVer == 2) {
                if (cur + 8 > end) return false;
                itemId = readU16BE(iinf, cur);
                cur += 4; // id(2) + protection_index(2)
            } else if (infeVer == 3) {
                if (cur + 10 > end) return false;
                itemId = (int) readU32BE(iinf, cur);
                cur += 6; // id(4) + protection_index(2)
            } else {
                return false;
            }
            String itemType = ascii(iinf, cur, 4);
            cur += 4;
            if ("Exif".equals(itemType)) {
                outMetaIds.put(itemId, Boolean.TRUE);
            } else if ("mime".equals(itemType)) {
                String tail = new String(iinf, cur, end - cur, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
                if (tail.contains("xmp") || tail.contains("rdf+xml")) {
                    outMetaIds.put(itemId, Boolean.FALSE);
                }
            }
            pos = end;
        }
        return true;
    }

    private static boolean parseHeifIloc(
            byte[] iloc,
            Map<Integer, Boolean> metaIds,
            List<HeifExtent> outTargets,
            List<long[]> outOthers) {
        BoxHeader bh = readBoxHeader(iloc, 0, iloc.length);
        if (bh == null) return false;
        int fullStart = bh.headerSize;
        if (fullStart + 6 > iloc.length) return false;
        int version = iloc[fullStart] & 0xFF;
        if (version > 2) return false;
        int cur = fullStart + 4;

        int b0 = iloc[cur++] & 0xFF;
        int offsetSize = (b0 >> 4) & 0x0F;
        int lengthSize = b0 & 0x0F;
        int b1 = iloc[cur++] & 0xFF;
        int baseOffsetSize = (b1 >> 4) & 0x0F;
        int indexSize = (version == 1 || version == 2) ? (b1 & 0x0F) : 0;

        if (!isValidIlocFieldSize(offsetSize)
                || !isValidIlocFieldSize(lengthSize)
                || !isValidIlocFieldSize(baseOffsetSize)
                || !isValidIlocFieldSize(indexSize)) {
            return false;
        }

        long itemCount;
        if (version < 2) {
            if (cur + 2 > iloc.length) return false;
            itemCount = readU16BE(iloc, cur);
            cur += 2;
        } else {
            if (cur + 4 > iloc.length) return false;
            itemCount = readU32BE(iloc, cur);
            cur += 4;
        }

        for (long i = 0; i < itemCount; i++) {
            int itemId;
            if (version < 2) {
                if (cur + 2 > iloc.length) return false;
                itemId = readU16BE(iloc, cur);
                cur += 2;
            } else {
                if (cur + 4 > iloc.length) return false;
                itemId = (int) readU32BE(iloc, cur);
                cur += 4;
            }
            int constructionMethod = 0;
            if (version == 1 || version == 2) {
                if (cur + 2 > iloc.length) return false;
                constructionMethod = iloc[cur + 1] & 0x0F;
                cur += 2;
            }
            if (cur + 2 + baseOffsetSize + 2 > iloc.length) return false;
            int dataRefIdx = readU16BE(iloc, cur);
            cur += 2;
            long baseOffset = readVarUIntBE(iloc, cur, baseOffsetSize);
            cur += baseOffsetSize;
            int extentCount = readU16BE(iloc, cur);
            cur += 2;

            Boolean metaFlag = metaIds.get(itemId);
            if (metaFlag != null && (constructionMethod != 0 || dataRefIdx != 0 || extentCount > 16)) {
                return false;
            }
            for (int e = 0; e < extentCount; e++) {
                if (cur + indexSize + offsetSize + lengthSize > iloc.length) return false;
                cur += indexSize;
                long extOffset = readVarUIntBE(iloc, cur, offsetSize);
                cur += offsetSize;
                long extLen = readVarUIntBE(iloc, cur, lengthSize);
                cur += lengthSize;
                if (constructionMethod == 0 && dataRefIdx == 0 && extLen > 0) {
                    if (baseOffset < 0 || extOffset < 0 || extOffset > Long.MAX_VALUE - baseOffset) return false;
                    long absOff = baseOffset + extOffset;
                    if (extLen > Long.MAX_VALUE - absOff) return false;
                    if (metaFlag != null) {
                        outTargets.add(new HeifExtent(itemId, absOff, extLen, metaFlag));
                    } else {
                        outOthers.add(new long[]{absOff, absOff + extLen});
                    }
                }
            }
        }
        return true;
    }

    private static boolean isValidIlocFieldSize(int sz) {
        return sz == 0 || sz == 4 || sz == 8;
    }

    // -------------------------------------------------------------------------
    // Shared binary & cache helpers
    // -------------------------------------------------------------------------

    private static BoxHeader readBoxHeader(RandomAccessFile raf, long pos, long limit) throws IOException {
        if (pos + 8L > limit) return null;
        raf.seek(pos);
        byte[] hdr = new byte[8];
        raf.readFully(hdr);
        long size32 = readU32BE(hdr, 0);
        String type = ascii(hdr, 4, 4);
        if (size32 == 1L) {
            if (pos + 16L > limit) return null;
            byte[] ext = new byte[8];
            raf.readFully(ext);
            long size64 = readU64BE(ext, 0);
            if (size64 < 16L || pos + size64 > limit) return null;
            return new BoxHeader(pos, size64, 16, true, false, type);
        }
        if (size32 == 0L) {
            long rem = limit - pos;
            if (rem < 8L) return null;
            return new BoxHeader(pos, rem, 8, false, true, type);
        }
        if (size32 < 8L || pos + size32 > limit) return null;
        return new BoxHeader(pos, size32, 8, false, false, type);
    }

    private static BoxHeader readBoxHeader(byte[] buf, int pos, int limit) {
        if (pos + 8 > limit) return null;
        long size32 = readU32BE(buf, pos);
        String type = ascii(buf, pos + 4, 4);
        if (size32 == 1L) {
            if (pos + 16 > limit) return null;
            long size64 = readU64BE(buf, pos + 8);
            if (size64 < 16L || pos + size64 > limit) return null;
            return new BoxHeader(pos, size64, 16, true, false, type);
        }
        if (size32 == 0L) {
            long rem = limit - pos;
            if (rem < 8L) return null;
            return new BoxHeader(pos, rem, 8, false, true, type);
        }
        if (size32 < 8L || pos + size32 > limit) return null;
        return new BoxHeader(pos, size32, 8, false, false, type);
    }

    private static boolean hasNonZeroByte(RandomAccessFile raf, long start, long len) throws IOException {
        raf.seek(start);
        byte[] buf = new byte[(int) Math.min(4096L, len)];
        long remaining = len;
        while (remaining > 0L) {
            int n = raf.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (n <= 0) return false;
            for (int i = 0; i < n; i++) {
                if (buf[i] != 0) return true;
            }
            remaining -= n;
        }
        return false;
    }

    private static boolean isContainedInAny(long start, long end, List<long[]> ranges) {
        for (long[] r : ranges) {
            if (start >= r[0] && end <= r[1]) return true;
        }
        return false;
    }

    private static void copyFullFile(File src, File dst) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(src), IO_BUFFER_SIZE);
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst), IO_BUFFER_SIZE)) {
            byte[] buf = new byte[IO_BUFFER_SIZE];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    private static void copyRange(
            RandomAccessFile in, long start, long len, OutputStream out, byte[] buf) throws IOException {
        in.seek(start);
        long rem = len;
        while (rem > 0L) {
            int toRead = (int) Math.min(buf.length, rem);
            int n = in.read(buf, 0, toRead);
            if (n <= 0) throw new EOFException();
            out.write(buf, 0, n);
            rem -= n;
        }
    }

    private static byte[] readAllBytes(File file, int size) throws IOException {
        byte[] out = new byte[size];
        try (InputStream in = new BufferedInputStream(new FileInputStream(file), IO_BUFFER_SIZE)) {
            int off = 0;
            while (off < size) {
                int n = in.read(out, off, size - off);
                if (n <= 0) break;
                off += n;
            }
            if (off != size) return Arrays.copyOf(out, off);
        }
        return out;
    }

    private static int readUpTo(InputStream in, byte[] dst, int max) throws IOException {
        int off = 0;
        while (off < max) {
            int n = in.read(dst, off, max - off);
            if (n <= 0) break;
            off += n;
        }
        return off;
    }

    private static String buildCacheFileName(File src, long len, String ext) {
        String key = src.getAbsolutePath() + "|" + len + "|" + src.lastModified();
        long h1 = 1125899906842597L;
        long h2 = 0xcbf29ce484222325L;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            h1 = 31L * h1 + c;
            h2 ^= c;
            h2 *= 0x100000001b3L;
        }
        return String.format(Locale.ROOT, "clean_%016x_%016x%s", h1, h2, ext);
    }

    private static String extractExtension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot + 1 >= name.length()) return "";
        String ext = name.substring(dot).toLowerCase(Locale.ROOT);
        if (ext.length() > 8) return "";
        for (int i = 1; i < ext.length(); i++) {
            char c = ext.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))) return "";
        }
        return ext;
    }

    private static boolean isInsideDirectory(File file, File dir) throws IOException {
        String fPath = file.getCanonicalPath();
        String dPath = dir.getCanonicalPath();
        if (!dPath.endsWith(File.separator)) dPath = dPath + File.separator;
        return fPath.startsWith(dPath);
    }

    private static void trimCache(File cacheDir, long maxBytes, File keep) {
        File[] files = cacheDir.listFiles();
        if (files == null || files.length == 0) return;
        long total = 0L;
        List<File> evictable = new ArrayList<>(files.length);
        for (File f : files) {
            if (!f.isFile()) continue;
            if (f.getName().contains(".tmp.")) {
                if (System.currentTimeMillis() - f.lastModified() > 60_000L) {
                    deleteQuietly(f);
                }
                continue;
            }
            total += f.length();
            if (keep == null || !f.equals(keep)) {
                evictable.add(f);
            }
        }
        if (total <= maxBytes) return;
        evictable.sort(Comparator.comparingLong(File::lastModified));
        for (File f : evictable) {
            if (total <= maxBytes) break;
            long len = f.length();
            if (f.delete()) {
                total -= len;
            }
        }
    }

    private static void deleteQuietly(File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private static boolean matchesBytes(byte[] src, int off, byte[] expected) {
        if (off + expected.length > src.length) return false;
        for (int i = 0; i < expected.length; i++) {
            if (src[off + i] != expected[i]) return false;
        }
        return true;
    }

    private static String ascii(byte[] buf, int off, int len) {
        return new String(buf, off, len, StandardCharsets.ISO_8859_1);
    }

    private static int readU16BE(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static int readU16(byte[] b, int off, boolean le) {
        return le ? ((b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8)) : readU16BE(b, off);
    }

    private static long readU32BE(byte[] b, int off) {
        return ((long) (b[off] & 0xFF) << 24)
                | ((long) (b[off + 1] & 0xFF) << 16)
                | ((long) (b[off + 2] & 0xFF) << 8)
                | (b[off + 3] & 0xFFL);
    }

    private static long readU32LE(byte[] b, int off) {
        return (b[off] & 0xFFL)
                | ((long) (b[off + 1] & 0xFF) << 8)
                | ((long) (b[off + 2] & 0xFF) << 16)
                | ((long) (b[off + 3] & 0xFF) << 24);
    }

    private static long readU32(byte[] b, int off, boolean le) {
        return le ? readU32LE(b, off) : readU32BE(b, off);
    }

    private static long readU64BE(byte[] b, int off) {
        return (readU32BE(b, off) << 32) | readU32BE(b, off + 4);
    }

    private static long readVarUIntBE(byte[] b, int off, int size) {
        if (size == 0) return 0L;
        if (size == 4) return readU32BE(b, off);
        if (size == 8) return readU64BE(b, off);
        return 0L;
    }

    private static void writeU32BE(byte[] b, int off, long v) {
        b[off] = (byte) ((v >>> 24) & 0xFF);
        b[off + 1] = (byte) ((v >>> 16) & 0xFF);
        b[off + 2] = (byte) ((v >>> 8) & 0xFF);
        b[off + 3] = (byte) (v & 0xFF);
    }

    private static void writeU32LE(byte[] b, int off, long v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >>> 8) & 0xFF);
        b[off + 2] = (byte) ((v >>> 16) & 0xFF);
        b[off + 3] = (byte) ((v >>> 24) & 0xFF);
    }

    private static void writeU64BE(byte[] b, int off, long v) {
        writeU32BE(b, off, v >>> 32);
        writeU32BE(b, off + 4, v & 0xFFFFFFFFL);
    }
}
