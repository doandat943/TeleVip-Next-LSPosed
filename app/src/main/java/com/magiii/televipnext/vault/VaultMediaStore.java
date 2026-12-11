package com.magiii.televipnext.vault;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.storage.SmartSavePathBuilder;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.DownloadsFileWriter;
import com.magiii.televipnext.virtuals.messenger.FileLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collection;
import java.util.Locale;

/**
 * Local Vault media backup store ({@code TeleVipNext/vault/media/}) with strict per-file (15 MB)
 * and total vault (200 MB) size caps, atomic copies, safe cleanup scoped strictly to the Vault
 * media directory, and MediaStore export for viewing/saving backed-up media.
 */
public final class VaultMediaStore {

    public static final long MAX_FILE_BYTES = 15L * 1024L * 1024L;
    public static final long MAX_TOTAL_MEDIA_BYTES = 200L * 1024L * 1024L;
    public static final long UNLIMITED_BYTES = Long.MAX_VALUE;
    public static final String IMPORT_STAGING_PREFIX = ".vault_import_";
    private static final int COPY_BUF_BYTES = 16 * 1024;

    public static boolean isUnlimitedStorageEnabled() {
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.VaultUnlimitedStorage);
    }

    public static void setUnlimitedStorageEnabled(boolean enabled) {
        if (!ConfigPreferences.isInitialized()) return;
        ConfigPreferences.putBoolean(Keys.VaultUnlimitedStorage, enabled);
    }

    public static long getEffectiveMaxFileBytes() {
        return isUnlimitedStorageEnabled() ? UNLIMITED_BYTES : MAX_FILE_BYTES;
    }

    public static long getEffectiveMaxTotalMediaBytes() {
        return isUnlimitedStorageEnabled() ? UNLIMITED_BYTES : MAX_TOTAL_MEDIA_BYTES;
    }

    public static final class ExportResult {
        public final Uri contentUri;
        public final String displayTarget;
        public final String mimeType;

        public ExportResult(Uri contentUri, String displayTarget, String mimeType) {
            this.contentUri = contentUri;
            this.displayTarget = displayTarget;
            this.mimeType = mimeType;
        }
    }

    private VaultMediaStore() {}

    public static File getMediaDir() {
        return VaultPaths.getMediaDir();
    }

    /**
     * Resolves any locally cached Telegram media file for {@code rawTlMsg} and copies it into
     * {@code TeleVipNext/vault/media/} if within size limits. Returns the backup absolute path or {@code ""}.
     */
    public static String backupMediaForMessage(int account, long dialogId, int msgId, Object rawTlMsg) {
        if (rawTlMsg == null || msgId <= 0) return "";
        try {
            File src = resolveLocalMediaFile(account, rawTlMsg);
            if (src == null) return "";
            return backupFileToDir(
                    getMediaDir(), account, dialogId, msgId, src,
                    getEffectiveMaxFileBytes(), getEffectiveMaxTotalMediaBytes());
        } catch (Throwable t) {
            logWarn("VaultMediaStore.backupMediaForMessage failed", t);
            return "";
        }
    }

    private static File resolveLocalMediaFile(int account, Object rawTlMsg) {
        try {
            String attachPath = MappedReflect.getString(rawTlMsg, "TLRPC$Message", "attachPath");
            if (attachPath != null && !attachPath.isEmpty()) {
                File f = new File(attachPath);
                if (f.isFile() && f.length() > 0L) return f;
            }
        } catch (Throwable t) {
            logWarn("VaultMediaStore.resolveLocalMediaFile attachPath lookup failed", t);
        }

        try {
            FileLoader fl = FileLoader.getInstance(account);
            if (fl != null) {
                File f = fl.getPathToMessage(rawTlMsg);
                if (f != null && f.isFile() && f.length() > 0L) {
                    return f;
                }
            }
        } catch (Throwable t) {
            logWarn("VaultMediaStore.resolveLocalMediaFile FileLoader lookup failed", t);
        }
        return null;
    }

    /**
     * Copies {@code src} into {@code mediaDir} using an atomic temp-file swap while enforcing
     * {@code maxFileBytes} and {@code maxTotalBytes}. Pure Java helper for unit testing.
     */
    public static String backupFileToDir(
            File mediaDir,
            int account,
            long dialogId,
            int msgId,
            File src,
            long maxFileBytes,
            long maxTotalBytes) {
        if (mediaDir == null || src == null || msgId <= 0 || !src.isFile()) return "";
        long len = src.length();
        if (len <= 0L) return "";
        if (maxFileBytes > 0L && maxFileBytes < Long.MAX_VALUE && len > maxFileBytes) return "";
        if (!mediaDir.exists() && !mediaDir.mkdirs()) return "";

        String ext = extractSafeExtension(src.getName());
        String baseName = "acc" + account + "_" + dialogId + "_" + msgId + ext;
        File dst = new File(mediaDir, baseName);
        if (dst.isFile() && dst.length() == len) {
            return dst.getAbsolutePath();
        }
        if (maxTotalBytes > 0L && maxTotalBytes < Long.MAX_VALUE) {
            long currentTotal = computeDirBytes(mediaDir);
            long existingDst = dst.isFile() ? dst.length() : 0L;
            if (currentTotal - existingDst + len > maxTotalBytes) {
                return "";
            }
        }

        File tmp = new File(mediaDir, baseName + ".tmp");
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[COPY_BUF_BYTES];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (Throwable t) {
            logWarn("VaultMediaStore.backupFileToDir copy failed for " + baseName, t);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return "";
        }
        if (tmp.renameTo(dst)) {
            return dst.getAbsolutePath();
        }
        if (dst.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
        }
        if (tmp.renameTo(dst)) {
            return dst.getAbsolutePath();
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.delete();
        return "";
    }

    /**
     * Restores a single media stream (e.g. from a Vault {@code .zip} backup) into {@code mediaDir}
     * under a sanitized basename while enforcing per-file and total size caps.
     */
    public static File restoreStreamToDir(
            File mediaDir,
            String rawFileName,
            InputStream in,
            long maxFileBytes,
            long maxTotalBytes) {
        if (mediaDir == null || in == null) return null;
        String safeName = sanitizeMediaBasename(rawFileName);
        if (safeName == null) return null;
        if (!mediaDir.exists() && !mediaDir.mkdirs()) return null;

        File dst = new File(mediaDir, safeName);
        long effectiveCap;
        if (maxTotalBytes <= 0L || maxTotalBytes == Long.MAX_VALUE) {
            effectiveCap = (maxFileBytes <= 0L) ? Long.MAX_VALUE : maxFileBytes;
        } else {
            long existingDirBytes = computeDirBytes(mediaDir);
            long existingDstBytes = dst.isFile() ? dst.length() : 0L;
            long availableForFile = maxTotalBytes - (existingDirBytes - existingDstBytes);
            if (availableForFile <= 0L) return null;
            effectiveCap = (maxFileBytes <= 0L) ? availableForFile : Math.min(maxFileBytes, availableForFile);
        }

        return restoreStreamWithCap(mediaDir, safeName, dst, in, effectiveCap);
    }

    /**
     * Restores a single media stream into {@code mediaDir} using a caller-tracked remaining total
     * byte budget, avoiding repeated {@code O(N)} directory scans when staging large backups.
     * Pass {@link #UNLIMITED_BYTES} ({@code Long.MAX_VALUE}) for no total cap.
     */
    public static File restoreStreamToDirWithBudget(
            File mediaDir,
            String rawFileName,
            InputStream in,
            long maxFileBytes,
            long remainingTotalBytes) {
        if (mediaDir == null || in == null) return null;
        String safeName = sanitizeMediaBasename(rawFileName);
        if (safeName == null) return null;
        if (!mediaDir.exists() && !mediaDir.mkdirs()) return null;

        long effectiveCap;
        if (remainingTotalBytes == Long.MAX_VALUE) {
            effectiveCap = (maxFileBytes <= 0L) ? Long.MAX_VALUE : maxFileBytes;
        } else {
            if (remainingTotalBytes <= 0L) return null;
            effectiveCap = (maxFileBytes <= 0L) ? remainingTotalBytes : Math.min(maxFileBytes, remainingTotalBytes);
        }

        return restoreStreamWithCap(mediaDir, safeName, new File(mediaDir, safeName), in, effectiveCap);
    }

    private static File restoreStreamWithCap(
            File mediaDir, String safeName, File dst, InputStream in, long effectiveCap) {
        File tmp = new File(mediaDir, safeName + ".restore.tmp");
        long written = 0L;
        try (OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[COPY_BUF_BYTES];
            int n;
            while ((n = in.read(buf)) != -1) {
                written += n;
                if (written > effectiveCap) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                    return null;
                }
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (Throwable t) {
            logWarn("VaultMediaStore.restoreStreamWithCap failed for " + safeName, t);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return null;
        }
        if (written <= 0L) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return null;
        }
        if (tmp.renameTo(dst)) {
            return dst;
        }
        if (dst.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
        }
        if (tmp.renameTo(dst)) {
            return dst;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.delete();
        return null;
    }

    /**
     * Validates and returns a safe single-segment filename (no path traversal or special characters).
     */
    public static String sanitizeMediaBasename(String rawName) {
        if (rawName == null) return null;
        String s = rawName.trim();
        if (s.isEmpty() || s.length() > 128) return null;
        if (s.equals(".") || s.equals("..") || s.contains("..")) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.';
            if (!ok) return null;
        }
        if (s.startsWith(".")) return null;
        return s;
    }

    public static String extractSafeExtension(String fileName) {
        if (fileName == null || fileName.isEmpty()) return "";
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) return "";
        String raw = fileName.substring(dot + 1).toLowerCase(Locale.US);
        if (raw.length() > 8) return "";
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))) {
                return "";
            }
        }
        return "." + raw;
    }

    public static boolean isImageFile(String path) {
        if (path == null || path.isEmpty()) return false;
        String ext = extractSafeExtension(path);
        return ".jpg".equals(ext) || ".jpeg".equals(ext) || ".png".equals(ext)
                || ".webp".equals(ext) || ".bmp".equals(ext);
    }

    public static boolean isAudioFile(String path) {
        if (path == null || path.isEmpty()) return false;
        String ext = extractSafeExtension(path);
        return ".ogg".equals(ext) || ".oga".equals(ext) || ".opus".equals(ext)
                || ".mp3".equals(ext) || ".m4a".equals(ext) || ".aac".equals(ext)
                || ".wav".equals(ext) || ".flac".equals(ext);
    }

    public static String guessMimeType(String path) {
        String ext = extractSafeExtension(path);
        switch (ext) {
            case ".jpg":
            case ".jpeg":
                return "image/jpeg";
            case ".png":
                return "image/png";
            case ".webp":
                return "image/webp";
            case ".gif":
                return "image/gif";
            case ".bmp":
                return "image/bmp";
            case ".mp4":
            case ".m4v":
                return "video/mp4";
            case ".webm":
                return "video/webm";
            case ".mkv":
                return "video/x-matroska";
            case ".mov":
                return "video/quicktime";
            case ".ogg":
            case ".oga":
            case ".opus":
                return "audio/ogg";
            case ".mp3":
                return "audio/mpeg";
            case ".m4a":
                return "audio/mp4";
            case ".aac":
                return "audio/aac";
            case ".wav":
                return "audio/wav";
            case ".flac":
                return "audio/flac";
            case ".pdf":
                return "application/pdf";
            case ".zip":
                return "application/zip";
            case ".txt":
                return "text/plain";
            default:
                return "application/octet-stream";
        }
    }

    public static boolean hasSavedFile(String path) {
        if (path == null || path.isEmpty()) return false;
        try {
            File f = new File(path);
            return f.isFile() && f.length() > 0L;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Decodes an image file downsampled to fit within {@code maxDimPx} along both axes so UI
     * previews never exhaust heap memory on high-resolution photos.
     */
    public static Bitmap decodeSampledBitmap(String path, int maxDimPx) {
        if (path == null || path.isEmpty() || maxDimPx <= 0) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = 1;
            while ((w / sample) > maxDimPx || (h / sample) > maxDimPx) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Deletes a backed-up media file ONLY if it resides strictly inside {@code TeleVipNext/vault/media/}.
     */
    public static void deleteFileSafe(String path) {
        if (path == null || path.isEmpty()) return;
        try {
            File dir = getMediaDir();
            if (dir == null) return;
            File mediaDir = dir.getCanonicalFile();
            File target = new File(path).getCanonicalFile();
            String dirPrefix = mediaDir.getPath() + File.separator;
            if (target.getPath().startsWith(dirPrefix) && target.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
        } catch (Throwable ignored) {}
    }

    public static void deleteFilesSafe(Collection<String> paths) {
        if (paths == null || paths.isEmpty()) return;
        for (String p : paths) {
            deleteFileSafe(p);
        }
    }

    public static void clearAllMediaFiles() {
        try {
            File dir = getMediaDir();
            if (dir == null || !dir.isDirectory()) return;
            File[] files = dir.listFiles();
            if (files == null) return;
            for (File f : files) {
                if (f == null) continue;
                if (f.isFile()) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                } else if (f.isDirectory() && f.getName().startsWith(IMPORT_STAGING_PREFIX)) {
                    deleteDirRecursively(f);
                }
            }
        } catch (Throwable t) {
            logWarn("VaultMediaStore.clearAllMediaFiles failed", t);
        }
    }

    /**
     * Removes any orphaned {@code .vault_import_*} staging directories inside {@code mediaDir}
     * left behind by interrupted/crashed imports.
     */
    public static int cleanupStaleImportDirs(File mediaDir) {
        return cleanupStaleImportDirs(mediaDir, null);
    }

    public static int cleanupStaleImportDirs(File mediaDir, File excludeDir) {
        if (mediaDir == null || !mediaDir.isDirectory()) return 0;
        int removed = 0;
        try {
            File[] children = mediaDir.listFiles();
            if (children == null) return 0;
            for (File child : children) {
                if (child == null || !child.isDirectory()) continue;
                if (!child.getName().startsWith(IMPORT_STAGING_PREFIX)) continue;
                if (excludeDir != null && child.equals(excludeDir)) continue;
                deleteDirRecursively(child);
                if (!child.exists()) removed++;
            }
        } catch (Throwable t) {
            logWarn("VaultMediaStore.cleanupStaleImportDirs failed", t);
        }
        return removed;
    }

    private static void deleteDirRecursively(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child == null) continue;
                if (child.isDirectory()) {
                    deleteDirRecursively(child);
                } else {
                    //noinspection ResultOfMethodCallIgnored
                    child.delete();
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    private static void logWarn(String msg, Throwable t) {
        try {
            Logger.w(msg + (t != null && t.getMessage() != null ? ": " + t.getMessage() : ""));
        } catch (Throwable ignored) {}
    }

    public static long getTotalMediaBytes() {
        try {
            return computeDirBytes(getMediaDir());
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static long computeDirBytes(File dir) {
        if (dir == null || !dir.isDirectory()) return 0L;
        File[] files = dir.listFiles();
        if (files == null) return 0L;
        long total = 0L;
        for (File f : files) {
            if (f != null && f.isFile()) {
                total += f.length();
            }
        }
        return total;
    }

    /**
     * Exports a backed-up media file into the user's Downloads folder via MediaStore
     * (returning a shareable {@code content://} Uri for {@code ACTION_VIEW}), falling back to
     * app-private external storage if MediaStore insertion fails.
     */
    public static ExportResult exportToDownloads(Context ctx, File src) {
        if (ctx == null || src == null || !src.isFile() || src.length() <= 0L) return null;
        String mime = guessMimeType(src.getName());
        String displayName = "TeleVipNext_" + src.getName();
        String relPath = SmartSavePathBuilder.buildVaultExportRelativePath(StoragePathConfig.load());
        DownloadsFileWriter.WriteResult<Void> res = DownloadsFileWriter.writeFile(
                ctx, displayName, mime, relPath, src);
        if (res == null) {
            logWarn("VaultMediaStore.exportToDownloads failed for " + displayName, null);
            return null;
        }
        return new ExportResult(res.uri, res.displayPath, mime);
    }
}
