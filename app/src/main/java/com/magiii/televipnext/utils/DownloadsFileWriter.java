package com.magiii.televipnext.utils;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.magiii.televipnext.logging.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Unified helper for exporting files and streams to the user's {@code Downloads/} folder via
 * {@link MediaStore.Downloads} (with {@code IS_PENDING} atomicity on Android 10+), falling back
 * cleanly to app-private external downloads storage (or a caller-supplied fallback directory).
 */
public final class DownloadsFileWriter {

    private static final int COPY_BUF_BYTES = 16 * 1024;

    @FunctionalInterface
    public interface StreamWriter<T> {
        T write(OutputStream out) throws Exception;
    }

    public static final class WriteResult<T> {
        public final Uri uri;
        public final String displayPath;
        public final T payload;

        public WriteResult(Uri uri, String displayPath, T payload) {
            this.uri = uri;
            this.displayPath = displayPath;
            this.payload = payload;
        }
    }

    private DownloadsFileWriter() {}

    public static WriteResult<Void> writeBytes(
            Context ctx, String fileName, String mimeType, byte[] bytes) {
        return writeBytes(ctx, fileName, mimeType, Environment.DIRECTORY_DOWNLOADS, null, "Downloads/", bytes);
    }

    public static WriteResult<Void> writeBytes(
            Context ctx,
            String fileName,
            String mimeType,
            String relativePath,
            File customFallbackDir,
            String fallbackLabelPrefix,
            byte[] bytes) {
        if (bytes == null) return null;
        return writeStream(ctx, fileName, mimeType, relativePath, customFallbackDir, fallbackLabelPrefix, out -> {
            out.write(bytes);
            out.flush();
            return null;
        });
    }

    public static WriteResult<Void> writeFile(
            Context ctx,
            String displayName,
            String mimeType,
            String relativePath,
            File srcFile) {
        if (srcFile == null || !srcFile.isFile() || srcFile.length() <= 0L) return null;
        return writeStream(ctx, displayName, mimeType, relativePath, null, "Downloads/", out -> {
            try (InputStream in = new FileInputStream(srcFile)) {
                byte[] buf = new byte[COPY_BUF_BYTES];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                out.flush();
            }
            return null;
        });
    }

    public static <T> WriteResult<T> writeStream(
            Context ctx, String fileName, String mimeType, StreamWriter<T> writer) {
        return writeStream(ctx, fileName, mimeType, Environment.DIRECTORY_DOWNLOADS, null, "Downloads/", writer);
    }

    public static <T> WriteResult<T> writeStream(
            Context ctx,
            String fileName,
            String mimeType,
            String relativePath,
            File customFallbackDir,
            String fallbackLabelPrefix,
            StreamWriter<T> writer) {
        if (ctx == null || fileName == null || fileName.isEmpty() || writer == null) return null;
        String resolvedMime = (mimeType != null && !mimeType.isEmpty())
                ? mimeType : "application/octet-stream";
        String relPath = (relativePath != null && !relativePath.isEmpty())
                ? relativePath : Environment.DIRECTORY_DOWNLOADS;
        String mediaDisplayPrefix = Environment.DIRECTORY_DOWNLOADS.equals(relPath)
                ? "Downloads/" : (relPath.endsWith("/") ? relPath : relPath + "/");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Downloads.MIME_TYPE, resolvedMime);
                cv.put(MediaStore.Downloads.RELATIVE_PATH, relPath);
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                ContentResolver cr = ctx.getContentResolver();
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    boolean wrote = false;
                    try (OutputStream os = cr.openOutputStream(uri)) {
                        if (os != null) {
                            T payload = writer.write(os);
                            os.flush();
                            wrote = true;
                            ContentValues done = new ContentValues();
                            done.put(MediaStore.Downloads.IS_PENDING, 0);
                            try {
                                cr.update(uri, done, null, null);
                            } catch (Throwable t) {
                                Logger.w("DownloadsFileWriter: IS_PENDING clear failed for " + fileName + ": " + t.getMessage());
                            }
                            return new WriteResult<>(uri, mediaDisplayPrefix + fileName, payload);
                        }
                    } finally {
                        if (!wrote) {
                            try { cr.delete(uri, null, null); } catch (Throwable ignored) {}
                        }
                    }
                }
            } catch (Throwable t) {
                Logger.w("DownloadsFileWriter: MediaStore insert failed for " + fileName + ", using fallback: " + t.getMessage());
            }
        }

        File outFile = null;
        try {
            File baseDir = customFallbackDir;
            if (baseDir == null) {
                baseDir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (baseDir == null) baseDir = ctx.getExternalFilesDir(null);
            }
            if (baseDir == null) return null;
            if (!baseDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                baseDir.mkdirs();
            }
            outFile = new File(baseDir, fileName);
            T payload;
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                payload = writer.write(fos);
                fos.flush();
            }
            String prefix = fallbackLabelPrefix != null ? fallbackLabelPrefix : "Downloads/";
            return new WriteResult<>(null, prefix + outFile.getName(), payload);
        } catch (Throwable t) {
            if (outFile != null && outFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
            Logger.e(t);
            return null;
        }
    }
}
