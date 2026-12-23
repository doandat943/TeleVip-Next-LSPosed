package com.magiii.televipnext.patcher;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Pure-Java ZIP/APK writer that tracks exact byte offsets and pads {@code STORED} entries'
 * ZIP extra field so data starts on a 4-byte boundary (16384-byte boundary for {@code .so}
 * native libraries, matching {@code zipalign -P 16 -p 4}).
 */
public final class AlignedApkWriter implements Closeable {

    public static final int DEFAULT_ALIGN = 4;
    public static final int NATIVE_LIB_ALIGN = 16384;

    private static final int LOCAL_FILE_HEADER_FIXED_BYTES = 30;
    // DOS-representable timestamp (1981-01-01 01:01:00) avoids Java's 9-byte Extended Timestamp
    // extra field that would shift STORED entry data offsets.
    private static final LocalDateTime FIXED_DOS_TIME = LocalDateTime.of(1981, 1, 1, 1, 1, 0);

    private final CountingOutputStream countingOut;
    private final ZipOutputStream zos;

    private static final class CountingOutputStream extends OutputStream {
        private final OutputStream delegate;
        long bytesWritten = 0L;

        CountingOutputStream(OutputStream delegate) {
            this.delegate = delegate;
        }

        @Override
        public void write(int b) throws IOException {
            delegate.write(b);
            bytesWritten++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            delegate.write(b, off, len);
            bytesWritten += len;
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }

    public AlignedApkWriter(OutputStream out) {
        this.countingOut = new CountingOutputStream(out);
        this.zos = new ZipOutputStream(countingOut);
        this.zos.setLevel(Deflater.DEFAULT_COMPRESSION);
    }

    public void writeStored(String name, byte[] data, int alignment) throws IOException {
        int safeAlign = alignment > 0 ? alignment : DEFAULT_ALIGN;
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        zos.flush();
        long headerStart = countingOut.bytesWritten;
        // Align against the actual underlying stream position so padding is exact.
        long baseDataOffset = headerStart + LOCAL_FILE_HEADER_FIXED_BYTES + nameBytes.length;
        int rem = (int) (baseDataOffset % safeAlign);
        int pad = rem == 0 ? 0 : (safeAlign - rem);

        // Some ZIP readers require extra field size to fit cleanly; zero bytes work with
        // zipalign, Android's libziparchive, and apksig.
        ZipEntry entry = new ZipEntry(name);
        entry.setMethod(ZipEntry.STORED);
        entry.setTimeLocal(FIXED_DOS_TIME);
        entry.setSize(data.length);
        entry.setCompressedSize(data.length);
        CRC32 crc = new CRC32();
        crc.update(data);
        entry.setCrc(crc.getValue());
        if (pad > 0) {
            entry.setExtra(new byte[pad]);
        }

        zos.putNextEntry(entry);
        zos.write(data);
        zos.closeEntry();
        zos.flush();
    }

    public void writeDeflated(String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setMethod(ZipEntry.DEFLATED);
        entry.setTimeLocal(FIXED_DOS_TIME);
        zos.putNextEntry(entry);
        zos.write(data);
        zos.closeEntry();
        zos.flush();
    }

    public void writeEntry(String name, byte[] data, int method, int storedAlignment) throws IOException {
        if (method == ZipEntry.STORED) {
            writeStored(name, data, storedAlignment);
        } else {
            writeDeflated(name, data);
        }
    }

    public static int alignmentForStoredEntry(String name) {
        if (name != null && name.startsWith("lib/") && name.endsWith(".so")) {
            return NATIVE_LIB_ALIGN;
        }
        return DEFAULT_ALIGN;
    }

    /**
     * Reads back the exact file-data start offset for {@code entryName} directly from a ZIP byte
     * buffer by walking the Central Directory (handles {@code DEFLATED} entries with data
     * descriptors cleanly).
     */
    public static long findDataOffset(byte[] zipBytes, String entryName) {
        ByteBuffer buf = ByteBuffer.wrap(zipBytes).order(ByteOrder.LITTLE_ENDIAN);
        int eocdPos = -1;
        int minPos = Math.max(0, zipBytes.length - 65557);
        for (int i = zipBytes.length - 22; i >= minPos; i--) {
            if (buf.getInt(i) == 0x06054b50) {
                eocdPos = i;
                break;
            }
        }
        if (eocdPos < 0) return -1L;

        int totalEntries = buf.getShort(eocdPos + 10) & 0xFFFF;
        int cdPos = buf.getInt(eocdPos + 16);
        byte[] targetName = entryName.getBytes(StandardCharsets.UTF_8);

        for (int i = 0; i < totalEntries && cdPos + 46 <= zipBytes.length; i++) {
            if (buf.getInt(cdPos) != 0x02014b50) break;
            int nameLen = buf.getShort(cdPos + 28) & 0xFFFF;
            int extraLen = buf.getShort(cdPos + 30) & 0xFFFF;
            int commentLen = buf.getShort(cdPos + 32) & 0xFFFF;
            int localHeaderOff = buf.getInt(cdPos + 42);
            int nameStart = cdPos + 46;
            if (nameLen == targetName.length) {
                boolean match = true;
                for (int j = 0; j < nameLen; j++) {
                    if (zipBytes[nameStart + j] != targetName[j]) {
                        match = false;
                        break;
                    }
                }
                if (match) {
                    int lfhNameLen = buf.getShort(localHeaderOff + 26) & 0xFFFF;
                    int lfhExtraLen = buf.getShort(localHeaderOff + 28) & 0xFFFF;
                    return localHeaderOff + LOCAL_FILE_HEADER_FIXED_BYTES + lfhNameLen + lfhExtraLen;
                }
            }
            cdPos = nameStart + nameLen + extraLen + commentLen;
        }
        return -1L;
    }

    @Override
    public void close() throws IOException {
        zos.close();
    }
}
