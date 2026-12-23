package com.magiii.televipnext.features.vault;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.DownloadsFileWriter;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Local Vault media backup store ({@code TeleVipNext/vault/media/}) with unlimited media capacity,
 * atomic file swaps, safe cleanup scoped strictly to the Vault media directory, multi-path Telegram
 * cache resolution, and MediaStore export for viewing/saving backed-up media.
 */
public final class VaultMediaStore {

    public static final String IMPORT_STAGING_PREFIX = ".vault_import_";
    private static final int COPY_BUF_BYTES = 16 * 1024;
    private static final int[] MEDIA_DIRS = {4, 5, 2, 3, 0, 1, 6, 100, 101};

    private static final ThreadLocal<Boolean> RESOLVING_MEDIA_PATH = new ThreadLocal<>();
    private static volatile Method cachedGetDirMethod = null;
    private static volatile boolean getDirMethodScanned = false;
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method[]> PATH_TO_MSG_METHODS_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method[]> PATH_TO_ATTACH_METHODS_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile File cachedRawMediaDir;
    private static volatile String cachedCanonicalMediaDirPrefix;

    private static Method[] resolveFileMethods(
            Class<?> flClass,
            java.util.concurrent.ConcurrentHashMap<Class<?>, Method[]> cache,
            String obfuscateKey,
            String fallbackName) {
        Method[] cached = cache.get(flClass);
        if (cached != null) return cached;
        String mName = Obfuscate.getMethodName("FileLoader", obfuscateKey);
        if (mName == null || mName.isEmpty()) mName = fallbackName;
        List<Method> mapped = new ArrayList<>();
        List<Method> fallback = new ArrayList<>();
        for (Method m : flClass.getDeclaredMethods()) {
            if (m.getReturnType() != File.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 1 || pt.length > 3) continue;
            m.setAccessible(true);
            if (m.getName().equals(mName)) {
                mapped.add(m);
            } else {
                fallback.add(m);
            }
        }
        Method[] result = (!mapped.isEmpty() ? mapped : fallback).toArray(new Method[0]);
        cache.put(flClass, result);
        return result;
    }

    private static String getCanonicalMediaDirPrefix() {
        File dir = VaultPaths.getMediaDir();
        if (dir == null) return null;
        File prevDir = cachedRawMediaDir;
        String prevPrefix = cachedCanonicalMediaDirPrefix;
        if (prevPrefix != null && dir.equals(prevDir)) {
            return prevPrefix;
        }
        try {
            File canonical = dir.getCanonicalFile();
            String prefix = canonical.getPath() + File.separator;
            cachedRawMediaDir = dir;
            cachedCanonicalMediaDirPrefix = prefix;
            return prefix;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isResolvingMediaPath() {
        return Boolean.TRUE.equals(RESOLVING_MEDIA_PATH.get());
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

    /**
     * Resolves any locally cached Telegram media file for {@code rawTlMsg} and copies it into
     * {@code TeleVipNext/vault/media/}. Returns the backup absolute path or {@code ""}.
     */
    public static String backupMediaForMessage(int account, long dialogId, int msgId, Object rawTlMsg) {
        if (rawTlMsg == null || msgId <= 0) return "";
        try {
            File src = resolveLocalMediaFile(account, rawTlMsg);
            if (src == null) return "";
            return backupFileToDir(VaultPaths.getMediaDir(), account, dialogId, msgId, src);
        } catch (Throwable t) {
            Logger.w("VaultMediaStore.backupMediaForMessage failed", t);
            return "";
        }
    }

    /**
     * Copies a secret / view-once media file into Vault using the collision-free {@code acc<account>_secret_<dialogId>_<msgId><ext>}
     * naming convention.
     */
    public static String backupSecretMediaFile(int account, long dialogId, int msgId, File src) {
        if (msgId == 0 || src == null) return "";
        return backupNamedFileToDir(
                VaultPaths.getMediaDir(),
                "acc" + account + "_secret_" + dialogId + "_" + msgId,
                src);
    }

    /**
     * Resolves any locally cached media file for an edited message prior to replacement and saves
     * a snapshot copy into Vault using {@code acc<account>_edit_<dialogId>_<msgId>_<ts><ext>}.
     */
    public static String backupEditMediaForMessage(int account, long dialogId, int msgId, Object rawTlMsg) {
        if (rawTlMsg == null || msgId <= 0) return "";
        try {
            File src = resolveLocalMediaFile(account, rawTlMsg);
            if (src == null) return "";
            return backupNamedFileToDir(
                    VaultPaths.getMediaDir(),
                    "acc" + account + "_edit_" + dialogId + "_" + msgId + "_" + System.currentTimeMillis(),
                    src);
        } catch (Throwable t) {
            Logger.w("VaultMediaStore.backupEditMediaForMessage failed", t);
            return "";
        }
    }

    /**
     * Resolves a locally cached Telegram media file for {@code rawTlMsg} across {@code attachPath},
     * {@code FileLoader#getPathToMessage} overloads, {@code Photo.sizes} ({@code getPathToAttach}),
     * {@code Document} ({@code getPathToAttach}), and Telegram's media directories.
     */
    public static File resolveLocalMediaFile(int account, Object rawTlMsg) {
        if (rawTlMsg == null) return null;
        if (Boolean.TRUE.equals(RESOLVING_MEDIA_PATH.get())) return null;
        RESOLVING_MEDIA_PATH.set(Boolean.TRUE);
        try {
            try {
                String attachPath = MappedReflect.getString(rawTlMsg, "TLRPC$Message", "attachPath");
                if (attachPath != null && !attachPath.isEmpty()) {
                    File f = new File(attachPath);
                    if (existsNonEmpty(f)) return f;
                }
            } catch (Throwable t) {
                Logger.w("VaultMediaStore.resolveLocalMediaFile attachPath lookup failed", t);
            }

            FileLoader fl = FileLoader.getInstance(account);
            if (fl != null) {
                File msgFile = resolveExistingFile(callGetPathToMessageAllOverloads(fl, rawTlMsg));
                if (msgFile != null) return msgFile;
            }

            Object media = MappedReflect.getObject(rawTlMsg, "TLRPC$Message", "media");
            if (media == null) return null;

            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (photo != null && !isEmptyPhoto(photo)) {
                File pf = resolvePhotoFile(fl, photo);
                if (pf != null) return pf;
            }

            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null && !isEmptyDocument(doc)) {
                File df = resolveExistingFile(callGetPathToAttachAllOverloads(fl, doc));
                if (df != null) return df;
            }
        } catch (Throwable t) {
            Logger.w("VaultMediaStore.resolveLocalMediaFile lookup failed", t);
        } finally {
            RESOLVING_MEDIA_PATH.remove();
        }
        return null;
    }

    private static File resolvePhotoFile(FileLoader fl, Object photo) {
        if (fl == null || photo == null) return null;
        ArrayList<Object> rawSizes = MappedReflect.getList(photo, "TLRPC$Photo", "sizes");
        if (rawSizes != null && !rawSizes.isEmpty()) {
            List<Object> candidates = new ArrayList<>();
            for (Object ps : rawSizes) {
                if (isDownloadablePhotoSize(ps)) {
                    candidates.add(ps);
                }
            }
            candidates.sort((a, b) -> Long.compare(photoArea(b), photoArea(a)));
            for (Object ps : candidates) {
                File f = resolveExistingFile(callGetPathToAttachAllOverloads(fl, ps));
                if (f != null) return f;
            }
        }
        return resolveExistingFile(callGetPathToAttachAllOverloads(fl, photo));
    }

    private static boolean isDownloadablePhotoSize(Object ps) {
        if (ps == null) return false;
        if (ClassLoad.isTlInstance(ps, ClassNames.TLRPC_TL_PHOTO_SIZE, "TL_photoSize")
                || ClassLoad.isTlInstance(ps, ClassNames.TLRPC_TL_PHOTO_SIZE_PROGRESSIVE, "TL_photoSizeProgressive")) {
            return true;
        }
        if (ClientManager.isTgnetObfuscated()) {
            return false;
        }
        String sn = ps.getClass().getSimpleName();
        return !sn.contains("Empty") && !sn.contains("Stripped")
                && !sn.contains("Path") && !sn.contains("Cached");
    }

    private static long photoArea(Object ps) {
        int w = MappedReflect.getInt(ps, "TLRPC$PhotoSize", "w", 0);
        int h = MappedReflect.getInt(ps, "TLRPC$PhotoSize", "h", 0);
        return (long) w * h;
    }

    private static boolean isEmptyPhoto(Object photo) {
        if (photo == null) return true;
        if (!ClientManager.isTgnetObfuscated() && photo.getClass().getSimpleName().contains("Empty")) {
            return true;
        }
        ArrayList<Object> sizes = MappedReflect.getList(photo, "TLRPC$Photo", "sizes");
        long id = MappedReflect.getLong(photo, "TLRPC$Photo", "id", 0L);
        return id == 0L && (sizes == null || sizes.isEmpty());
    }

    private static boolean isEmptyDocument(Object document) {
        if (document == null) return true;
        if (!ClientManager.isTgnetObfuscated() && document.getClass().getSimpleName().contains("Empty")) {
            return true;
        }
        long id = MappedReflect.getLong(document, "TLRPC$Document", "id", 0L);
        long size = MappedReflect.getLong(document, "TLRPC$Document", "size", 0L);
        ArrayList<Object> attrs = MappedReflect.getList(document, "TLRPC$Document", "attributes");
        return id == 0L && size == 0L && (attrs == null || attrs.isEmpty());
    }

    private static File callGetPathToMessageAllOverloads(FileLoader fl, Object owner) {
        if (fl == null || owner == null) return null;
        Object flObj = fl.getFileLoaderObject();
        Class<?> flClass = flObj != null
                ? flObj.getClass()
                : ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
        if (flClass == null) return null;
        Method[] candidates = resolveFileMethods(flClass, PATH_TO_MSG_METHODS_CACHE, "getPathToMessage", "getPathToMessage");
        File firstNonNull = null;
        for (Method m : candidates) {
            Class<?>[] pt = m.getParameterTypes();
            Object target = Modifier.isStatic(m.getModifiers()) ? null : flObj;
            if (target == null && !Modifier.isStatic(m.getModifiers())) continue;
            if (pt.length == 1 && pt[0].isInstance(owner)) {
                File f = invokeFileMethod(m, target, owner);
                if (existsNonEmpty(f)) return f;
                if (firstNonNull == null && f != null) firstNonNull = f;
            } else if (pt.length == 2 && pt[0].isInstance(owner) && pt[1] == boolean.class) {
                for (boolean flag : new boolean[]{false, true}) {
                    File f = invokeFileMethod(m, target, owner, flag);
                    if (existsNonEmpty(f)) return f;
                    if (firstNonNull == null && f != null) firstNonNull = f;
                }
            } else if (pt.length == 3 && pt[0].isInstance(owner)
                    && pt[1] == boolean.class && pt[2] == boolean.class) {
                for (boolean b2 : new boolean[]{true, false}) {
                    File f = invokeFileMethod(m, target, owner, Boolean.TRUE, b2);
                    if (existsNonEmpty(f)) return f;
                    if (firstNonNull == null && f != null) firstNonNull = f;
                }
            }
        }
        return firstNonNull;
    }

    private static File callGetPathToAttachAllOverloads(FileLoader fl, Object tlObj) {
        if (fl == null || tlObj == null) return null;
        Object flObj = fl.getFileLoaderObject();
        Class<?> flClass = flObj != null
                ? flObj.getClass()
                : ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
        if (flClass == null) return null;
        Method[] candidates = resolveFileMethods(flClass, PATH_TO_ATTACH_METHODS_CACHE, "getPathToAttach", "getPathToAttach");
        File firstNonNull = null;
        for (Method m : candidates) {
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length < 1 || !pt[0].isInstance(tlObj)) continue;
            Object target = Modifier.isStatic(m.getModifiers()) ? null : flObj;
            if (target == null && !Modifier.isStatic(m.getModifiers())) continue;
            if (pt.length == 1) {
                File f = invokeFileMethod(m, target, tlObj);
                if (existsNonEmpty(f)) return f;
                if (firstNonNull == null && f != null) firstNonNull = f;
            } else if (pt.length == 2 && pt[1] == boolean.class) {
                for (boolean forceCache : new boolean[]{false, true}) {
                    File f = invokeFileMethod(m, target, tlObj, forceCache);
                    if (existsNonEmpty(f)) return f;
                    if (firstNonNull == null && f != null) firstNonNull = f;
                }
            } else if (pt.length == 3 && pt[1] == String.class && pt[2] == boolean.class) {
                for (boolean forceCache : new boolean[]{false, true}) {
                    File f = invokeFileMethod(m, target, tlObj, null, forceCache);
                    if (existsNonEmpty(f)) return f;
                    if (firstNonNull == null && f != null) firstNonNull = f;
                }
            }
        }
        return firstNonNull;
    }

    private static File invokeFileMethod(Method m, Object target, Object... args) {
        try {
            m.setAccessible(true);
            Object res = m.invoke(target, args);
            return res instanceof File ? (File) res : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static File resolveExistingFile(File candidate) {
        if (existsNonEmpty(candidate)) return candidate;
        return findInTelegramMediaDirs(candidate);
    }

    private static File findInTelegramMediaDirs(File orig) {
        if (orig == null) return null;
        String fileName = orig.getName();
        if (fileName == null || fileName.isEmpty()) return null;
        Method dirMethod = cachedGetDirMethod;
        if (dirMethod == null && !getDirMethodScanned) {
            synchronized (VaultMediaStore.class) {
                if (!getDirMethodScanned) {
                    Class<?> flClass = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
                    if (flClass != null) {
                        String name = Obfuscate.getMethodName("FileLoader", "getDirectory");
                        if (name == null || name.isEmpty()) name = "getDirectory";
                        Method mapped = ReflectHelper.findMethodExactIfExists(flClass, name, int.class);
                        if (mapped != null && mapped.getReturnType() == File.class) {
                            cachedGetDirMethod = mapped;
                        } else {
                            for (Method m : flClass.getDeclaredMethods()) {
                                Class<?>[] pt = m.getParameterTypes();
                                if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == File.class
                                        && pt.length == 1 && pt[0] == int.class) {
                                    cachedGetDirMethod = m;
                                    break;
                                }
                            }
                        }
                    }
                    getDirMethodScanned = true;
                    dirMethod = cachedGetDirMethod;
                }
            }
        }
        if (dirMethod == null) return null;
        for (int dirId : MEDIA_DIRS) {
            File dir = invokeFileMethod(dirMethod, null, dirId);
            if (dir != null) {
                File candidate = new File(dir, fileName);
                if (existsNonEmpty(candidate)) return candidate;
            }
        }
        return null;
    }

    private static boolean existsNonEmpty(File f) {
        if (f == null || !f.isFile() || f.length() <= 0L) return false;
        String name = f.getName();
        return !name.endsWith(".temp") && !name.endsWith(".preload");
    }

    /**
     * Copies {@code src} into {@code mediaDir} using an atomic temp-file swap without artificial size caps.
     */
    public static String backupFileToDir(
            File mediaDir,
            int account,
            long dialogId,
            int msgId,
            File src) {
        if (msgId <= 0) return "";
        return backupNamedFileToDir(mediaDir, "acc" + account + "_" + dialogId + "_" + msgId, src);
    }

    /**
     * Copies {@code src} into {@code mediaDir} under {@code baseNameWithoutExt + safeExt}
     * using an atomic temp-file swap without artificial size caps.
     */
    public static String backupNamedFileToDir(
            File mediaDir,
            String baseNameWithoutExt,
            File src) {
        if (mediaDir == null || baseNameWithoutExt == null || baseNameWithoutExt.isEmpty()
                || src == null || !src.isFile()) {
            return "";
        }
        long len = src.length();
        if (len <= 0L) return "";
        if (!mediaDir.exists() && !mediaDir.mkdirs()) return "";

        String ext = extractSafeExtension(src.getName());
        String baseName = sanitizeMediaBasename(baseNameWithoutExt + ext);
        if (baseName == null) return "";
        File dst = new File(mediaDir, baseName);
        if (dst.isFile() && dst.length() == len) {
            return dst.getAbsolutePath();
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
            Logger.w("VaultMediaStore.backupNamedFileToDir copy failed for " + baseName, t);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return "";
        }
        if (tmp.renameTo(dst)) {
            String abs = dst.getAbsolutePath();
            VaultMediaHooks.invalidatePathCache(abs);
            return abs;
        }
        if (dst.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
        }
        if (tmp.renameTo(dst)) {
            String abs = dst.getAbsolutePath();
            VaultMediaHooks.invalidatePathCache(abs);
            return abs;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.delete();
        return "";
    }

    /**
     * Restores a single media stream into {@code mediaDir} using an atomic temp-file swap.
     */
    public static File restoreStreamToDir(
            File mediaDir,
            String rawFileName,
            InputStream in) {
        if (mediaDir == null || in == null) return null;
        String safeName = sanitizeMediaBasename(rawFileName);
        if (safeName == null) return null;
        if (!mediaDir.exists() && !mediaDir.mkdirs()) return null;

        File dst = new File(mediaDir, safeName);
        File tmp = new File(mediaDir, safeName + ".restore.tmp");
        long written = 0L;
        try (OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[COPY_BUF_BYTES];
            int n;
            while ((n = in.read(buf)) != -1) {
                written += n;
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (Throwable t) {
            Logger.w("VaultMediaStore.restoreStreamToDir failed for " + safeName, t);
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
            String dirPrefix = getCanonicalMediaDirPrefix();
            if (dirPrefix == null) return;
            File target = new File(path).getCanonicalFile();
            if (target.getPath().startsWith(dirPrefix) && target.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
                VaultMediaHooks.invalidatePathCache(path);
                VaultMediaHooks.invalidatePathCache(target.getPath());
            }
        } catch (Throwable ignored) {}
    }

    public static void deleteFilesSafe(Collection<String> paths) {
        if (paths == null || paths.isEmpty()) return;
        for (String p : paths) {
            deleteFileSafe(p);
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
            Logger.w("VaultMediaStore.cleanupStaleImportDirs failed", t);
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

    public static long getTotalMediaBytes() {
        try {
            return computeDirBytes(VaultPaths.getMediaDir());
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
    public static ExportResult exportToDownloads(Context ctx, File src, String relativePath) {
        if (ctx == null || src == null || !src.isFile() || src.length() <= 0L) return null;
        String mime = guessMimeType(src.getName());
        String displayName = "TeleVipNext_" + src.getName();
        String relPath = (relativePath != null && !relativePath.trim().isEmpty()) ? relativePath : null;
        DownloadsFileWriter.WriteResult<Void> res = DownloadsFileWriter.writeFile(
                ctx, displayName, mime, relPath, src);
        if (res == null) {
            Logger.w("VaultMediaStore.exportToDownloads failed for " + displayName);
            return null;
        }
        return new ExportResult(res.uri, res.displayPath, mime);
    }
}
