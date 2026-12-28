package com.magiii.televipnext.features.connections.callrecord;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Pure filename formatter and scoped-storage MediaStore publisher for saved call recordings.
 */
public final class CallRecordingStorage {

    private static final String FOLDER_NAME = "TeleVip Next";
    private static final String UPLOAD_STAGE_DIR_NAME = "televip_callrec_upload";
    static final long STAGED_UPLOAD_TTL_MS = 24L * 60L * 60L * 1000L;

    private CallRecordingStorage() {}

    public static String getDisplaySavePath() {
        if (Build.VERSION.SDK_INT >= 31) {
            return "Recordings/" + FOLDER_NAME;
        }
        return "Music/" + FOLDER_NAME;
    }

    public static String getRelativeMediaStorePath() {
        String base = Build.VERSION.SDK_INT >= 31
                ? Environment.DIRECTORY_RECORDINGS
                : Environment.DIRECTORY_MUSIC;
        return base + "/" + FOLDER_NAME;
    }

    /**
     * Builds a clean cross-filesystem filename: {@code Call_<SanitizedPeer>_YYYYMMDD_HHmmss.<ext>}.
     */
    public static String buildFilename(
            String peerName, long peerId, boolean isGroup, long epochMs, String ext) {
        String sanitized = sanitizePeerLabel(peerName);
        if (sanitized.isEmpty()) {
            if (peerId != 0L) {
                sanitized = (isGroup ? "Group_" : "User_") + Math.abs(peerId);
            } else {
                sanitized = isGroup ? "GroupCall" : "Call";
            }
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
        String ts = sdf.format(new Date(Math.max(0L, epochMs)));
        String cleanExt = (ext != null && !ext.trim().isEmpty()) ? ext.trim().toLowerCase(Locale.ROOT) : "m4a";
        if (cleanExt.startsWith(".")) cleanExt = cleanExt.substring(1);
        return "Call_" + sanitized + "_" + ts + "." + cleanExt;
    }

    static String sanitizePeerLabel(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_");
        cleaned = cleaned.replaceAll("\\s+", "_").replaceAll("_+", "_");
        cleaned = cleaned.replaceAll("^[_.]+|[_.]+$", "");
        if (cleaned.length() > 40) {
            cleaned = cleaned.substring(0, 40).replaceAll("[_.]+$", "");
        }
        return cleaned;
    }

    static String buildSavedMessagesCaption(String peerName, long peerId, boolean isGroup, long durationMs) {
        long totalSec = durationMs <= 0L ? 0L : (durationMs / 1_000L);
        long hours = totalSec / 3_600L;
        long mins = (totalSec % 3_600L) / 60L;
        long secs = totalSec % 60L;
        String durationText = hours > 0L
                ? String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
                : String.format(Locale.US, "%02d:%02d", mins, secs);

        String trimmed = peerName != null ? peerName.trim() : "";
        String label;
        if (!trimmed.isEmpty()) {
            label = trimmed;
        } else if (peerId != 0L) {
            label = (isGroup ? "Group #" : "User #") + Math.abs(peerId);
        } else {
            label = isGroup ? "Group Call" : "Call";
        }
        return label + " \u00B7 " + durationText;
    }

    static File stageCopyForSavedMessages(Context ctx, File sourceFile, String displayName) throws IOException {
        if (ctx == null) {
            throw new IOException("Missing context for upload staging");
        }
        return stageCopyForSavedMessages(
                new File(ctx.getCacheDir(), UPLOAD_STAGE_DIR_NAME),
                sourceFile,
                displayName,
                System.currentTimeMillis());
    }

    static File stageCopyForSavedMessages(
            File uploadDir, File sourceFile, String displayName, long nowMs) throws IOException {
        if (uploadDir == null || sourceFile == null || !sourceFile.isFile()) {
            throw new IOException("Missing source recording file for staging");
        }
        if (displayName == null || displayName.trim().isEmpty()) {
            throw new IOException("Missing display name for staged recording");
        }
        if (!uploadDir.exists() && !uploadDir.mkdirs()) {
            throw new IOException("Unable to create upload staging directory: " + uploadDir);
        }
        File[] existing = uploadDir.listFiles();
        if (existing != null) {
            for (File f : existing) {
                if (f != null && f.isFile()) {
                    long mtime = f.lastModified();
                    if (mtime > 0L && (nowMs - mtime) > STAGED_UPLOAD_TTL_MS) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                }
            }
        }
        File dest = new File(uploadDir, displayName);
        try (InputStream in = new FileInputStream(sourceFile);
             OutputStream out = new FileOutputStream(dest)) {
            copyStream(in, out);
        }
        return dest;
    }

    /**
     * Publishes {@code tempFile} into MediaStore Audio (zero runtime storage permissions on API 29+)
     * with an app-external fallback so recordings are never lost on MediaStore errors.
     */
    static String saveRecording(Context ctx, File tempFile, String displayName, String mimeType) throws IOException {
        if (ctx == null || tempFile == null || !tempFile.isFile()) {
            throw new IOException("Missing temporary recording file");
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                ContentResolver cr = ctx.getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, getRelativeMediaStorePath());
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);

                Uri itemUri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
                if (itemUri != null) {
                    try {
                        try (InputStream in = new FileInputStream(tempFile);
                             OutputStream out = cr.openOutputStream(itemUri)) {
                            if (out == null) throw new IOException("Null MediaStore output stream");
                            copyStream(in, out);
                        }
                        cv.clear();
                        cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                        cr.update(itemUri, cv, null, null);
                        //noinspection ResultOfMethodCallIgnored
                        tempFile.delete();
                        return getDisplaySavePath() + "/" + displayName;
                    } catch (Throwable copyErr) {
                        try {
                            cr.delete(itemUri, null, null);
                        } catch (Throwable ignored) {}
                        throw copyErr;
                    }
                }
            } catch (Throwable ignored) {
                // Fall through to app-external fallback so recording is preserved.
            }
        }

        File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC), FOLDER_NAME);
        if (!dir.exists() && !dir.mkdirs()) {
            dir = ctx.getFilesDir();
        }
        File dest = new File(dir, displayName);
        if (!tempFile.renameTo(dest)) {
            try (InputStream in = new FileInputStream(tempFile);
                 OutputStream out = new FileOutputStream(dest)) {
                copyStream(in, out);
            }
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
        }
        return dest.getAbsolutePath();
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) >= 0) {
            if (n > 0) out.write(buf, 0, n);
        }
        out.flush();
    }
}
