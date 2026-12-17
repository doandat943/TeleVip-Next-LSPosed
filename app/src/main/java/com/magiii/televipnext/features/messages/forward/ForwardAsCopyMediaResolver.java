package com.magiii.televipnext.features.messages.forward;

import android.text.TextUtils;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.features.vault.VaultPaths;

import java.io.File;
import java.io.RandomAccessFile;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Resolves local cached/downloaded media files, validates file completeness, and inspects TL media types
 * for {@link ForwardAsCopyHelper}.
 */
final class ForwardAsCopyMediaResolver {

    private static final int[] MEDIA_DIRS = {4, 5, 2, 3, 0, 1, 6, 100, 101};
    private static final int MIN_FALLBACK_PHOTO_DIM = 320;

    private static volatile Method cachedGetLocalFileMethod = null;
    private static volatile Method cachedGetDirMethod = null;
    private static volatile boolean getDirMethodScanned = false;

    private ForwardAsCopyMediaResolver() {}

    static File resolveLocalMediaFile(int account, Object rawMsgObj) {
        if (rawMsgObj == null) return null;
        try {
            Object owner = ForwardAsCopyHelper.getOwner(rawMsgObj);
            if (owner == null) return null;
            Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
            if (media == null) return null;
            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (photo != null && !isEmptyPhoto(photo)) {
                File f = resolvePhotoFile(account, owner, photo, true);
                if (f != null && f.exists()) return f;
            }
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null && !isEmptyDocument(doc)) {
                File f = resolveDocumentFile(account, owner, doc);
                if (f != null && f.exists()) return f;
            }
            FileLoader fl = FileLoader.getInstance(account);
            if (fl != null) {
                File msgPath = callGetPathToMessage(fl, owner);
                if (msgPath != null && msgPath.exists() && msgPath.isFile()) return msgPath;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    static File resolvePhotoFile(int account, Object owner, Object photo, boolean allowFallbackSize) {
        File attach = checkAttachPath(owner);
        if (attach != null && isCompletePhotoFile(attach, 0L)) return attach;

        FileLoader fl = FileLoader.getInstance(account);
        List<Object> sizesDesc = getPhotoSizesDesc(photo);
        if (!sizesDesc.isEmpty()) {
            Object best = sizesDesc.get(0);
            File bestFile = resolvePhotoFileForSize(fl, photo, best);
            if (isCompletePhotoFile(bestFile, getExpectedPhotoSizeBytes(best))) {
                return bestFile;
            }
            if (allowFallbackSize) {
                for (int i = 1; i < sizesDesc.size(); i++) {
                    Object ps = sizesDesc.get(i);
                    if (photoMaxDim(ps) < MIN_FALLBACK_PHOTO_DIM && i < sizesDesc.size() - 1) {
                        continue;
                    }
                    File f = resolvePhotoFileForSize(fl, photo, ps);
                    if (isCompletePhotoFile(f, getExpectedPhotoSizeBytes(ps))) {
                        return f;
                    }
                }
            } else {
                return null;
            }
        }
        File f = resolveExistingFile(callGetPathToAttach(fl, photo));
        if (isCompletePhotoFile(f, 0L)) return f;
        File mf = resolveExistingFile(callGetPathToMessage(fl, owner));
        if (isCompletePhotoFile(mf, 0L)) return mf;
        File vf = resolveVaultBackupFile(account, owner);
        return isCompletePhotoFile(vf, 0L) ? vf : null;
    }

    static File resolvePhotoFileForSize(FileLoader fl, Object photo, Object photoSize) {
        if (fl == null || photoSize == null) return null;
        if (photo != null) {
            Object imgLoc = ForwardMediaDownloadQueue.createImageLocationForPhoto(photoSize, photo);
            if (imgLoc != null) {
                File local = resolveExistingFile(callGetLocalFile(fl, imgLoc));
                if (local != null) return local;
            }
        }
        return resolveExistingFile(callGetPathToAttach(fl, photoSize));
    }

    static File callGetLocalFile(FileLoader fl, Object imgLoc) {
        if (fl == null || imgLoc == null) return null;
        Object flObj = fl.getFileLoaderObject();
        if (flObj == null) return null;
        Method target = cachedGetLocalFileMethod;
        if (target == null) {
            String mapped = Obfuscate.getMethodName("FileLoader", "getLocalFile");
            Class<?> flCls = flObj.getClass();
            Method fallback = null;
            for (Method m : flCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != File.class) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 1 && pt[0].isInstance(imgLoc)) {
                    if (mapped != null && m.getName().equals(mapped)) {
                        target = m;
                        break;
                    }
                    if ("getLocalFile".equals(m.getName()) || fallback == null) {
                        fallback = m;
                    }
                }
            }
            if (target == null) target = fallback;
            if (target != null) cachedGetLocalFileMethod = target;
        }
        return target != null ? invokeFileMethod(target, flObj, imgLoc) : null;
    }

    static long getExpectedPhotoSizeBytes(Object photoSize) {
        if (photoSize == null) return 0L;
        long size = MappedReflect.getLong(photoSize, "TLRPC$PhotoSize", "size", 0L);
        if (ClassLoad.isTlInstance(photoSize, ClassNames.TLRPC_TL_PHOTO_SIZE_PROGRESSIVE, "TL_photoSizeProgressive")
                || photoSize.getClass().getSimpleName().contains("Progressive")) {
            ArrayList<Object> progSizes = MappedReflect.getList(photoSize, "TLRPC$TL_photoSizeProgressive", "sizes");
            if (progSizes != null && !progSizes.isEmpty()) {
                Object last = progSizes.get(progSizes.size() - 1);
                if (last instanceof Number) {
                    size = Math.max(size, ((Number) last).longValue());
                }
            }
        }
        return Math.max(0L, size);
    }

    static boolean isCompletePhotoFile(File file, long expectedBytes) {
        if (!existsNonEmpty(file) || !file.canRead()) return false;
        long len = file.length();
        if (expectedBytes > 0L && len < expectedBytes) {
            return false;
        }
        return hasValidImageHeaderAndTail(file);
    }

    static boolean isCompleteDocumentFile(File file, long expectedBytes) {
        if (!existsNonEmpty(file) || !file.canRead()) return false;
        return expectedBytes <= 0L || file.length() >= expectedBytes;
    }

    static boolean hasValidImageHeaderAndTail(File file) {
        if (file == null || !file.isFile()) return false;
        long len = file.length();
        if (len < 12L) return false;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            byte[] head = new byte[12];
            int hRead = raf.read(head);
            if (hRead < 12) return false;

            // JPEG: starts with SOI (FF D8) and must contain EOI (FF D9) near EOF
            if ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8) {
                int tailLen = (int) Math.min(len, 64L);
                byte[] tail = new byte[tailLen];
                raf.seek(len - tailLen);
                int tRead = raf.read(tail);
                if (tRead < 2) return false;
                for (int i = tRead - 2; i >= 0; i--) {
                    if ((tail[i] & 0xFF) == 0xFF && (tail[i + 1] & 0xFF) == 0xD9) {
                        return true;
                    }
                }
                return false;
            }

            // PNG: 89 50 4E 47 0D 0A 1A 0A ... IEND
            if ((head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G'
                    && head[4] == 0x0D && head[5] == 0x0A && head[6] == 0x1A && head[7] == 0x0A) {
                int tailLen = (int) Math.min(len, 64L);
                byte[] tail = new byte[tailLen];
                raf.seek(len - tailLen);
                int tRead = raf.read(tail);
                for (int i = tRead - 4; i >= 0; i--) {
                    if (tail[i] == 'I' && tail[i + 1] == 'E' && tail[i + 2] == 'N' && tail[i + 3] == 'D') {
                        return true;
                    }
                }
                return false;
            }

            // WebP: RIFF <uint32-le size> WEBP
            if (head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                    && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P') {
                long riffPayload = (head[4] & 0xFFL)
                        | ((head[5] & 0xFFL) << 8)
                        | ((head[6] & 0xFFL) << 16)
                        | ((head[7] & 0xFFL) << 24);
                return riffPayload >= 4L && len >= riffPayload + 8L;
            }

            // GIF: GIF87a / GIF89a ending with trailer 0x3B
            if (head[0] == 'G' && head[1] == 'I' && head[2] == 'F' && head[3] == '8'
                    && (head[4] == '7' || head[4] == '9') && head[5] == 'a') {
                int tailLen = (int) Math.min(len, 16L);
                byte[] tail = new byte[tailLen];
                raf.seek(len - tailLen);
                int tRead = raf.read(tail);
                for (int i = tRead - 1; i >= 0; i--) {
                    int b = tail[i] & 0xFF;
                    if (b == 0x00) continue;
                    return b == 0x3B;
                }
                return false;
            }

            // Unknown format (e.g., HEIC/AVIF): require minimum plausible header size
            return len >= 64L;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static File pickLargerExisting(File best, File candidate) {
        if (!existsNonEmpty(candidate)) return best;
        return (best == null || candidate.length() > best.length()) ? candidate : best;
    }

    static File pickPreferredDocumentCandidate(long expectedSize, File... candidates) {
        if (candidates == null || candidates.length == 0) return null;
        File bestPartial = null;
        for (File cand : candidates) {
            if (isCompleteDocumentFile(cand, expectedSize)) {
                return cand;
            }
            bestPartial = pickLargerExisting(bestPartial, cand);
        }
        return bestPartial;
    }

    static File resolveDocumentFile(int account, Object owner, Object document) {
        long expectedSize = document != null
                ? MappedReflect.getLong(document, "TLRPC$Document", "size", 0L)
                : 0L;
        File bestPartial = null;

        File attach = checkAttachPath(owner);
        if (isCompleteDocumentFile(attach, expectedSize)) return attach;
        bestPartial = pickLargerExisting(bestPartial, attach);

        if (!ClientManager.isTgnetObfuscated()) {
            String localPath = MappedReflect.getString(document, null, "localPath");
            if (!TextUtils.isEmpty(localPath)) {
                File localFile = new File(localPath);
                if (isCompleteDocumentFile(localFile, expectedSize)) return localFile;
                bestPartial = pickLargerExisting(bestPartial, localFile);
            }
        }

        FileLoader fl = FileLoader.getInstance(account);
        File f = resolveExistingFile(callGetPathToMessage(fl, owner));
        if (isCompleteDocumentFile(f, expectedSize)) return f;
        bestPartial = pickLargerExisting(bestPartial, f);

        File af = resolveExistingFile(callGetPathToAttach(fl, document));
        if (isCompleteDocumentFile(af, expectedSize)) return af;
        bestPartial = pickLargerExisting(bestPartial, af);

        File vf = resolveVaultBackupFile(account, owner);
        return pickPreferredDocumentCandidate(expectedSize, bestPartial, vf);
    }

    static File resolveExistingFile(File candidate) {
        if (existsNonEmpty(candidate)) return candidate;
        return findInMediaDirs(candidate);
    }

    private static File checkAttachPath(Object owner) {
        String p = MappedReflect.getString(owner, "TLRPC$Message", "attachPath");
        if (p != null && !p.isEmpty()) {
            File f = new File(p);
            if (existsNonEmpty(f)) return f;
        }
        return null;
    }

    static List<Object> getPhotoSizesDesc(Object photo) {
        ArrayList<Object> sizes = MappedReflect.getList(photo, "TLRPC$Photo", "sizes");
        if (sizes == null || sizes.isEmpty()) return Collections.emptyList();
        List<Object> candidates = new ArrayList<>();
        for (Object ps : sizes) {
            if (!isDownloadablePhotoSize(ps)) continue;
            candidates.add(ps);
        }
        Collections.sort(candidates, new Comparator<Object>() {
            @Override
            public int compare(Object a, Object b) {
                return Long.compare(photoArea(b), photoArea(a));
            }
        });
        return candidates;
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

    private static int photoMaxDim(Object ps) {
        int w = MappedReflect.getInt(ps, "TLRPC$PhotoSize", "w", 0);
        int h = MappedReflect.getInt(ps, "TLRPC$PhotoSize", "h", 0);
        return Math.max(w, h);
    }

    static File callGetPathToMessage(FileLoader fl, Object owner) {
        if (owner == null) return null;
        Class<?> flClass = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
        if (flClass == null) return null;
        String mName = Obfuscate.getMethodName("FileLoader", "getPathToMessage");
        if (mName == null || "getPathToMessage".equals(mName)) mName = "getPathToMessage";
        Object flObj = fl.getFileLoaderObject();
        File firstNonNull = null;
        for (int pass = 0; pass < 2; pass++) {
            boolean wantMapped = (pass == 0);
            boolean matchedMapped = false;
            for (Method m : flClass.getDeclaredMethods()) {
                if (m.getReturnType() != File.class || m.getName().equals(mName) != wantMapped) continue;
                Class<?>[] pt = m.getParameterTypes();
                Object target = Modifier.isStatic(m.getModifiers()) ? null : flObj;
                if (pt.length == 1 && pt[0].isInstance(owner)) {
                    matchedMapped = true;
                    File f = invokeFileMethod(m, target, owner);
                    if (existsNonEmpty(f)) return f;
                    if (firstNonNull == null && f != null) firstNonNull = f;
                } else if (pt.length == 3 && pt[0].isInstance(owner)
                        && pt[1] == boolean.class && pt[2] == boolean.class) {
                    matchedMapped = true;
                    File f = invokeFileMethod(m, target, owner, Boolean.TRUE, Boolean.TRUE);
                    if (existsNonEmpty(f)) return f;
                    if (firstNonNull == null && f != null) firstNonNull = f;
                }
            }
            if (wantMapped && matchedMapped) break;
        }
        return firstNonNull;
    }

    static File callGetPathToAttach(FileLoader fl, Object tlObj) {
        if (tlObj == null) return null;
        Class<?> flClass = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
        if (flClass == null) return null;
        String mName = Obfuscate.getMethodName("FileLoader", "getPathToAttach");
        if (mName == null || "getPathToAttach".equals(mName)) mName = "getPathToAttach";
        Object flObj = fl.getFileLoaderObject();
        File firstNonNull = null;
        for (int pass = 0; pass < 2; pass++) {
            boolean wantMapped = (pass == 0);
            boolean matchedMapped = false;
            for (Method m : flClass.getDeclaredMethods()) {
                if (m.getReturnType() != File.class || m.getName().equals(mName) != wantMapped) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length < 1 || !pt[0].isInstance(tlObj)) continue;
                Object target = Modifier.isStatic(m.getModifiers()) ? null : flObj;
                if (pt.length == 1) {
                    matchedMapped = true;
                    File f = invokeFileMethod(m, target, tlObj);
                    if (existsNonEmpty(f)) return f;
                    if (firstNonNull == null && f != null) firstNonNull = f;
                } else if (pt.length == 2 && pt[1] == boolean.class) {
                    matchedMapped = true;
                    for (boolean forceCache : new boolean[]{false, true}) {
                        File f = invokeFileMethod(m, target, tlObj, forceCache);
                        if (existsNonEmpty(f)) return f;
                        if (firstNonNull == null && f != null) firstNonNull = f;
                    }
                } else if (pt.length == 3 && pt[1] == String.class && pt[2] == boolean.class) {
                    matchedMapped = true;
                    for (boolean forceCache : new boolean[]{false, true}) {
                        File f = invokeFileMethod(m, target, tlObj, null, forceCache);
                        if (existsNonEmpty(f)) return f;
                        if (firstNonNull == null && f != null) firstNonNull = f;
                    }
                }
            }
            if (wantMapped && matchedMapped) break;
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

    private static File findInMediaDirs(File orig) {
        if (orig == null) return null;
        String fileName = orig.getName();
        if (TextUtils.isEmpty(fileName)) return null;

        Method dirMethod = cachedGetDirMethod;
        if (dirMethod == null && !getDirMethodScanned) {
            synchronized (ForwardAsCopyMediaResolver.class) {
                if (!getDirMethodScanned) {
                    Class<?> flClass = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
                    if (flClass != null) {
                        String name = Obfuscate.getMethodName("FileLoader", "getDirectory");
                        if (name == null || "getDirectory".equals(name)) name = "getDirectory";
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

    static boolean existsNonEmpty(File f) {
        if (f == null || !f.exists() || !f.isFile() || f.length() <= 0) return false;
        String name = f.getName();
        return !name.endsWith(".temp") && !name.endsWith(".preload") && !name.endsWith(".part");
    }

    static boolean isEmptyPhoto(Object photo) {
        if (photo == null) return true;
        if (!ClientManager.isTgnetObfuscated() && photo.getClass().getSimpleName().contains("Empty")) {
            return true;
        }
        ArrayList<Object> sizes = MappedReflect.getList(photo, "TLRPC$Photo", "sizes");
        long id = MappedReflect.getLong(photo, "TLRPC$Photo", "id", 0L);
        return id == 0L && (sizes == null || sizes.isEmpty());
    }

    static boolean isEmptyDocument(Object document) {
        if (document == null) return true;
        if (!ClientManager.isTgnetObfuscated() && document.getClass().getSimpleName().contains("Empty")) {
            return true;
        }
        long id = MappedReflect.getLong(document, "TLRPC$Document", "id", 0L);
        long size = MappedReflect.getLong(document, "TLRPC$Document", "size", 0L);
        ArrayList<Object> attrs = MappedReflect.getList(document, "TLRPC$Document", "attributes");
        return id == 0L && size == 0L && (attrs == null || attrs.isEmpty());
    }

    static boolean isEmptyOrWebPageMedia(Object media) {
        if (media == null) return true;
        if (ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "MediaEmpty")
                || ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_WEBPAGE, "MediaWebPage")) {
            return true;
        }
        return MappedReflect.getObject(media, "TLRPC$MessageMedia", "webpage") != null;
    }

    static boolean isGeoOrVenueMedia(Object media) {
        if (media == null) return false;
        if (MappedReflect.getObject(media, "TLRPC$MessageMedia", "geo") != null) return true;
        if (!ClientManager.isTgnetObfuscated()) {
            String sn = media.getClass().getSimpleName();
            return sn.contains("Geo") || sn.contains("Venue");
        }
        return false;
    }

    static boolean isStickerMessage(Object msgObj, Object document) {
        ArrayList<Object> attrs = MappedReflect.getList(document, "TLRPC$Document", "attributes");
        if (attrs != null) {
            for (Object a : attrs) {
                if (ClassLoad.isTlInstance(a, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER, "Sticker")) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean isVideoDocument(Object document) {
        ArrayList<Object> attrs = MappedReflect.getList(document, "TLRPC$Document", "attributes");
        if (attrs != null) {
            for (Object a : attrs) {
                if (ClassLoad.isTlInstance(a, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo")) {
                    return true;
                }
            }
        }
        String mime = MappedReflect.getString(document, "TLRPC$Document", "mime_type");
        return mime != null && mime.startsWith("video/");
    }

    static boolean isVoiceDocument(Object document) {
        return MessageObject.isVoiceDocument(document);
    }

    static boolean isRoundVideoDocument(Object document) {
        return MessageObject.isRoundVideoDocument(document);
    }

    static boolean isMusicDocument(Object document) {
        if (document == null || isVoiceDocument(document)) return false;
        Object audioAttr = findDocumentAttribute(
                document, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "AttributeAudio");
        if (audioAttr != null) return true;
        String mime = MappedReflect.getString(document, "TLRPC$Document", "mime_type");
        return mime != null && mime.startsWith("audio/");
    }

    static boolean hasMediaSpoiler(Object media) {
        return media != null && MappedReflect.getBoolean(media, "TLRPC$MessageMedia", "spoiler", false);
    }

    static String extractOriginalDocumentFileName(Object document) {
        if (document == null) return null;
        Object attr = findDocumentAttribute(
                document, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_FILENAME, "Filename");
        if (attr == null) return null;
        return sanitizeFileName(MappedReflect.getString(attr, "TLRPC$DocumentAttribute", "file_name"));
    }

    static String sanitizeFileName(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        int slash = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'));
        String base = slash >= 0 ? trimmed.substring(slash + 1).trim() : trimmed;
        return base.isEmpty() || ".".equals(base) || "..".equals(base) ? null : base;
    }

    static Object findDocumentAttribute(Object document, String tlClassName, String fallbackToken) {
        if (document == null) return null;
        ArrayList<Object> attrs = MappedReflect.getList(document, "TLRPC$Document", "attributes");
        if (attrs == null) return null;
        for (Object a : attrs) {
            if (ClassLoad.isTlInstance(a, tlClassName, fallbackToken)) {
                return a;
            }
        }
        return null;
    }

    static File resolveVaultBackupFile(int account, Object owner) {
        if (owner == null) return null;
        int msgId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
        if (msgId <= 0) return null;
        long dialogId = ForwardAsCopyHelper.getMessageDialogId(null, owner);
        boolean isChannel = ShowDeletedMessages.resolveChannelId(owner) > 0L;
        try {
            VaultDatabase db = VaultDatabase.getInstance();
            if (db != null) {
                VaultModels.DeletedEntry entry = db.getDeletedEntry(account, dialogId, msgId, isChannel);
                if (entry != null && entry.mediaPath != null && !entry.mediaPath.isEmpty()) {
                    File f = resolveExistingFile(new File(entry.mediaPath));
                    if (f != null) return f;
                }
            }
        } catch (Throwable ignored) {}
        try {
            return findVaultFileInDir(VaultPaths.getMediaDir(), account, dialogId, msgId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static File findVaultFileInDir(File mediaDir, int account, long dialogId, int msgId) {
        if (mediaDir == null || msgId <= 0 || !mediaDir.isDirectory()) return null;
        File[] files = mediaDir.listFiles();
        if (files == null || files.length == 0) return null;
        String accPrefix = "acc" + account + "_";
        String dialogStr = dialogId != 0L ? String.valueOf(dialogId) : null;
        String msgIdStr = String.valueOf(msgId);
        File best = null;
        for (File f : files) {
            if (f == null || !f.isFile() || f.length() <= 0L) continue;
            String name = f.getName();
            if (!name.startsWith(accPrefix)) continue;
            String rest = name.substring(accPrefix.length());
            int sep = rest.indexOf('_');
            if (sep <= 0) continue;
            if (dialogStr != null && !dialogStr.equals(rest.substring(0, sep))) continue;
            String tail = rest.substring(sep + 1);
            if (!tail.equals(msgIdStr) && !tail.startsWith(msgIdStr + ".")) continue;
            if (best == null || f.lastModified() > best.lastModified()) {
                best = f;
            }
        }
        return best;
    }

}
