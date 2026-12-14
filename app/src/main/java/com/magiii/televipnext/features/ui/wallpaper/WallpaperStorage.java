package com.magiii.televipnext.features.ui.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Storage and image-import pipeline for chat, dialogs main-screen, and per-chat wallpapers.
 * Enforces EXIF orientation correction, bounded WebP compression, atomic writes, and symmetric
 * memory cache invalidation on mutation.
 */
public final class WallpaperStorage {

    private static final String CHAT_WALLPAPER_FILE = "televipnext_chat_wallpaper.webp";
    private static final String MAIN_WALLPAPER_FILE = "televipnext_dialogs_wallpaper.webp";
    private static final int MAX_CUSTOM_PHOTO_EDGE = 1440;

    private WallpaperStorage() {}

    public static File getChatWallpaperFile(Context ctx) {
        Context app = AndroidHelpers.resolveContext(ctx);
        if (app == null) return null;
        return new File(app.getFilesDir(), CHAT_WALLPAPER_FILE);
    }

    public static boolean hasChatWallpaper(Context ctx) {
        return hasNonEmptyFile(getChatWallpaperFile(ctx));
    }

    public static boolean saveChatWallpaperFromUri(Context ctx, Uri uri) {
        Context app = AndroidHelpers.resolveContext(ctx);
        File outFile = getChatWallpaperFile(app);
        if (!saveImageUriToFile(app, uri, outFile)) return false;
        ChatWallpaperEngine.invalidateCache();
        MainWallpaperEngine.invalidateCache();
        return true;
    }

    public static void clearChatWallpaper(Context ctx) {
        try {
            deleteFileQuietly(getChatWallpaperFile(ctx));
            ChatWallpaperEngine.invalidateCache();
            MainWallpaperEngine.invalidateCache();
        } catch (Throwable ignored) {}
    }

    public static File getMainWallpaperFile(Context ctx) {
        Context app = AndroidHelpers.resolveContext(ctx);
        if (app == null) return null;
        return new File(app.getFilesDir(), MAIN_WALLPAPER_FILE);
    }

    public static boolean hasMainWallpaper(Context ctx) {
        return hasNonEmptyFile(getMainWallpaperFile(ctx));
    }

    public static boolean saveMainWallpaperFromUri(Context ctx, Uri uri) {
        Context app = AndroidHelpers.resolveContext(ctx);
        File outFile = getMainWallpaperFile(app);
        if (!saveImageUriToFile(app, uri, outFile)) return false;
        MainWallpaperEngine.invalidateCache();
        return true;
    }

    public static void clearMainWallpaper(Context ctx) {
        try {
            deleteFileQuietly(getMainWallpaperFile(ctx));
            MainWallpaperEngine.invalidateCache();
        } catch (Throwable ignored) {}
    }

    public static boolean hasPerChatWallpaper(Context ctx, int account, long dialogId) {
        Context app = AndroidHelpers.resolveContext(ctx);
        return hasNonEmptyFile(ChatWallpaperConfig.getPerChatWallpaperFile(app, account, dialogId));
    }

    public static boolean savePerChatWallpaperFromUri(Context ctx, int account, long dialogId, Uri uri) {
        Context app = AndroidHelpers.resolveContext(ctx);
        File outFile = ChatWallpaperConfig.getPerChatWallpaperFile(app, account, dialogId);
        if (!saveImageUriToFile(app, uri, outFile)) return false;
        ChatWallpaperEngine.invalidatePerChatCache(account, dialogId);
        return true;
    }

    public static void clearPerChatWallpaper(Context ctx, int account, long dialogId) {
        try {
            Context app = AndroidHelpers.resolveContext(ctx);
            deleteFileQuietly(ChatWallpaperConfig.getPerChatWallpaperFile(app, account, dialogId));
            ChatWallpaperEngine.invalidatePerChatCache(account, dialogId);
        } catch (Throwable ignored) {}
    }

    public static void clearAllPerChatWallpapers(Context ctx) {
        try {
            Context app = AndroidHelpers.resolveContext(ctx);
            File dir = ChatWallpaperConfig.getWallpaperDir(app);
            if (dir != null && dir.isDirectory()) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        if (f != null && f.isFile()) {
                            //noinspection ResultOfMethodCallIgnored
                            f.delete();
                        }
                    }
                }
            }
            ChatWallpaperEngine.invalidateCache();
        } catch (Throwable ignored) {}
    }

    private static boolean hasNonEmptyFile(File f) {
        return f != null && f.isFile() && f.length() > 0;
    }

    private static void deleteFileQuietly(File f) {
        if (f != null && f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /**
     * Decodes a gallery photo safely with {@code inSampleSize}, applies EXIF orientation rotation,
     * scales to &lt;= 1440px edge, and saves atomically as compressed WebP into app-private storage
     * (cleaning up any temporary file on failure without deleting an existing wallpaper first).
     */
    static boolean saveImageUriToFile(Context ctx, Uri uri, File outFile) {
        Context app = AndroidHelpers.resolveContext(ctx);
        if (app == null || uri == null || outFile == null) return false;
        Bitmap decoded = null;
        Bitmap oriented = null;
        Bitmap scaled = null;
        File tmp = null;
        try {
            int exifOrientation = readExifOrientation(app, uri);

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = app.getContentResolver().openInputStream(uri)) {
                if (is == null) return false;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;

            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > MAX_CUSTOM_PHOTO_EDGE * 2) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream is = app.getContentResolver().openInputStream(uri)) {
                if (is == null) return false;
                decoded = BitmapFactory.decodeStream(is, null, opts);
            }
            if (decoded == null) return false;

            oriented = applyExifOrientation(decoded, exifOrientation);

            int w = oriented.getWidth();
            int h = oriented.getHeight();
            if (w > MAX_CUSTOM_PHOTO_EDGE || h > MAX_CUSTOM_PHOTO_EDGE) {
                float ratio = Math.min((float) MAX_CUSTOM_PHOTO_EDGE / w, (float) MAX_CUSTOM_PHOTO_EDGE / h);
                int nw = Math.max(1, Math.round(w * ratio));
                int nh = Math.max(1, Math.round(h * ratio));
                scaled = Bitmap.createScaledBitmap(oriented, nw, nh, true);
            } else {
                scaled = oriented;
            }

            File parent = outFile.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            tmp = new File(parent, outFile.getName() + ".tmp");
            Bitmap.CompressFormat fmt = Build.VERSION.SDK_INT >= 30
                    ? Bitmap.CompressFormat.WEBP_LOSSY
                    : Bitmap.CompressFormat.WEBP;
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                if (!scaled.compress(fmt, 86, fos)) {
                    return false;
                }
                fos.flush();
            }
            if (!tmp.renameTo(outFile)) {
                if (!outFile.exists() || !outFile.delete() || !tmp.renameTo(outFile)) {
                    return false;
                }
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            deleteFileQuietly(tmp);
            if (scaled != null && scaled != oriented && scaled != decoded && !scaled.isRecycled()) {
                scaled.recycle();
            }
            if (oriented != null && oriented != decoded && !oriented.isRecycled()) {
                oriented.recycle();
            }
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
        }
    }

    private static int readExifOrientation(Context app, Uri uri) {
        try (InputStream is = app.getContentResolver().openInputStream(uri)) {
            if (is == null) return ExifInterface.ORIENTATION_NORMAL;
            ExifInterface exif = new ExifInterface(is);
            return exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Throwable ignored) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    private static Bitmap applyExifOrientation(Bitmap src, int orientation) {
        if (src == null || orientation == ExifInterface.ORIENTATION_NORMAL
                || orientation == ExifInterface.ORIENTATION_UNDEFINED) {
            return src;
        }
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.setScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                m.setRotate(180f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.setRotate(180f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.setRotate(90f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                m.setRotate(90f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.setRotate(-90f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                m.setRotate(-90f);
                break;
            default:
                return src;
        }
        try {
            Bitmap transformed = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            return transformed != null ? transformed : src;
        } catch (Throwable ignored) {
            return src;
        }
    }
}
