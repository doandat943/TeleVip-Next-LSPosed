package com.magiii.televipnext.features.messages.forward;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Manages media readiness checks, {@code FileLoader} downloads, video thumbnail prewarming,
 * and background polling for copy-forward buckets that require local files (restricted/deleted chats).
 */
final class ForwardMediaDownloadQueue {

    static final long LARGE_MEDIA_THRESHOLD_BYTES = 20_000_000L;

    private static final long POLL_INTERVAL_MS = 400L;
    private static final long RETRIGGER_DOWNLOAD_MS = 15_000L;
    private static final long DEFAULT_DOWNLOAD_TIMEOUT_MS = 90_000L;
    private static final long LARGE_DOWNLOAD_TIMEOUT_MS = 180_000L;
    private static final long DELETED_DOWNLOAD_TIMEOUT_MS = 12_000L;

    private static final ScheduledExecutorService DOWNLOAD_POLL_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "TeleVipNext-ForwardDownload");
                t.setDaemon(true);
                return t;
            });

    private static final CopyOnWriteArrayList<PendingForwardTask> ACTIVE_PENDING_TASKS =
            new CopyOnWriteArrayList<>();

    private static volatile Method cachedLoadDocMethod = null;
    private static volatile Method cachedLoadImageMethod = null;
    private static volatile Method cachedGetForPhotoMethod = null;

    private ForwardMediaDownloadQueue() {}

    static void initFileLoadNotificationHook() {
        try {
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (ncCls == null) return;
            final int fileLoadedId = readNotificationEventId(ncCls, "fileLoaded");
            final int fileLoadFailedId = readNotificationEventId(ncCls, "fileLoadFailed");
            String postName = Obfuscate.getMethodName("NotificationCenter", "postNotificationName");
            if (ForwardAsCopyAttribution.isEmptyStr(postName)) postName = "postNotificationName";
            XposedCompat.hookAllMethods(ncCls, postName, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (ACTIVE_PENDING_TASKS.isEmpty() || param.args == null || param.args.length < 2) {
                        return;
                    }
                    int notifId = (param.args[0] instanceof Integer) ? (Integer) param.args[0] : -1;
                    if (fileLoadedId >= 0 && fileLoadFailedId >= 0 && notifId >= 0
                            && notifId != fileLoadedId && notifId != fileLoadFailedId) {
                        return;
                    }
                    Object[] payload = null;
                    if (param.args[1] instanceof Object[]) {
                        payload = (Object[]) param.args[1];
                    } else if (param.args[0] instanceof Object[]) {
                        payload = (Object[]) param.args[0];
                    }
                    if (payload == null || payload.length < 2 || !(payload[0] instanceof String)) {
                        return;
                    }
                    String fileName = (String) payload[0];
                    int notifAccount = NotificationCenter.resolveAccountFromObject(param.thisObject);
                    if (payload[1] instanceof File
                            && (notifId < 0 || fileLoadedId < 0 || notifId == fileLoadedId)) {
                        for (PendingForwardTask task : ACTIVE_PENDING_TASKS) {
                            if (notifAccount >= 0 && task.opts.account != notifAccount) continue;
                            task.onFileLoaded(fileName);
                        }
                    } else if (payload[1] instanceof Integer
                            && (notifId < 0 || fileLoadFailedId < 0 || notifId == fileLoadFailedId)) {
                        int state = (Integer) payload[1];
                        for (PendingForwardTask task : ACTIVE_PENDING_TASKS) {
                            if (notifAccount >= 0 && task.opts.account != notifAccount) continue;
                            task.onFileLoadFailed(fileName, state);
                        }
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static boolean isBucketReadyForOptions(
            List<Object> bucket, ForwardOptions bucketOpts, boolean allowFallbackPhotoSize) {
        if (bucket == null || bucket.isEmpty()) return true;
        if (ForwardAsCopyServerFastPath.canUseForBucket(bucket, bucketOpts)) {
            return true;
        }
        return isBucketReady(bucket, bucketOpts.account, bucketOpts.allowServerMediaRef, allowFallbackPhotoSize);
    }

    static boolean isBucketReady(
            List<Object> bucket, int account, boolean allowServerMediaRef, boolean allowFallbackPhotoSize) {
        if (bucket == null || bucket.isEmpty()) return true;
        if (allowServerMediaRef && bucket.size() == 1 && ForwardAsCopySender.canUseServerMediaRef(bucket.get(0))) {
            return true;
        }
        if (allowServerMediaRef && bucket.size() > 1 && ForwardAsCopySender.canUseServerRefAlbum(bucket)) {
            return true;
        }
        for (Object msgObj : bucket) {
            if (!isMediaReadyForMessage(msgObj, account, allowFallbackPhotoSize)) {
                return false;
            }
        }
        return true;
    }

    static void partitionBucketReadiness(
            List<Object> bucket,
            int account,
            boolean allowServerMediaRef,
            boolean allowFallbackPhotoSize,
            List<Object> readyOut,
            List<Object> unreadyOut) {
        if (bucket == null) return;
        boolean albumFastPath = allowServerMediaRef && bucket.size() > 1 && ForwardAsCopySender.canUseServerRefAlbum(bucket);
        for (Object msgObj : bucket) {
            boolean ready = albumFastPath
                    || (allowServerMediaRef && bucket.size() == 1 && ForwardAsCopySender.canUseServerMediaRef(msgObj))
                    || isMediaReadyForMessage(msgObj, account, allowFallbackPhotoSize);
            if (ready) {
                readyOut.add(msgObj);
            } else {
                unreadyOut.add(msgObj);
            }
        }
    }

    static boolean hasLargeMedia(List<Object> bucket) {
        if (bucket == null) return false;
        for (Object msgObj : bucket) {
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null && MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L) > LARGE_MEDIA_THRESHOLD_BYTES) {
                return true;
            }
        }
        return false;
    }

    static boolean hasUncachedVideoThumbnail(
            List<Object> bucket, ForwardOptions bucketOpts, boolean allowFallbackPhotoSize) {
        if (bucket == null || bucket.isEmpty()) return false;
        if (ForwardAsCopyServerFastPath.canUseForBucket(bucket, bucketOpts)) return false;
        if (bucketOpts.allowServerMediaRef && bucket.size() == 1
                && ForwardAsCopySender.canUseServerMediaRef(bucket.get(0))) {
            return false;
        }
        if (bucketOpts.allowServerMediaRef && bucket.size() > 1
                && ForwardAsCopySender.canUseServerRefAlbum(bucket)) {
            return false;
        }
        for (Object msgObj : bucket) {
            File vid = resolveLocalVideoFileForThumb(msgObj, bucketOpts.account);
            if (vid != null && getCachedVideoThumbnail(vid) == null) {
                return true;
            }
        }
        return false;
    }

    static void prewarmVideoThumbnailsForBucket(List<Object> bucket, int account) {
        if (bucket == null || bucket.isEmpty()) return;
        for (Object msgObj : bucket) {
            File vid = resolveLocalVideoFileForThumb(msgObj, account);
            if (vid != null && getCachedVideoThumbnail(vid) == null) {
                ensureVideoThumbnail(vid);
            }
        }
    }

    static boolean triggerDownloadsForBucket(List<Object> bucket, int account) {
        if (bucket == null || bucket.isEmpty()) return false;
        boolean triggered = false;
        for (Object msgObj : bucket) {
            if (isMediaReadyForMessage(msgObj, account, false)) continue;
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
            if (media == null) continue;

            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) {
                List<Object> sizesDesc = ForwardAsCopyMediaResolver.getPhotoSizesDesc(photo);
                Object bestSize = !sizesDesc.isEmpty() ? sizesDesc.get(0) : null;
                if (bestSize != null && triggerPhotoDownload(account, photo, bestSize, msgObj)) {
                    triggered = true;
                }
                continue;
            }

            Object document = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (!ForwardAsCopyMediaResolver.isEmptyDocument(document)
                    && !ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) {
                if (triggerDocumentDownload(account, document, msgObj)) {
                    triggered = true;
                }
            }
        }
        return triggered;
    }

    static Set<String> collectExpectedFileNames(List<Object> bucket, int account) {
        if (bucket == null || bucket.isEmpty()) return Collections.emptySet();
        Set<String> names = new HashSet<>();
        try {
            FileLoader fl = FileLoader.getInstance(account);
            for (Object msgObj : bucket) {
                Object owner = ForwardAsCopyHelper.getOwner(msgObj);
                if (owner == null) continue;
                Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
                if (ForwardAsCopyMediaResolver.isEmptyOrWebPageMedia(media)) continue;
                Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
                if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) {
                    List<Object> sizesDesc = ForwardAsCopyMediaResolver.getPhotoSizesDesc(photo);
                    if (!sizesDesc.isEmpty()) {
                        Object best = sizesDesc.get(0);
                        Object imgLoc = createImageLocationForPhoto(best, photo);
                        File lf = imgLoc != null ? ForwardAsCopyMediaResolver.callGetLocalFile(fl, imgLoc) : null;
                        if (lf != null && !ForwardAsCopyAttribution.isEmptyStr(lf.getName())) names.add(lf.getName());
                        File af = ForwardAsCopyMediaResolver.callGetPathToAttach(fl, best);
                        if (af != null && !ForwardAsCopyAttribution.isEmptyStr(af.getName())) names.add(af.getName());
                    }
                    continue;
                }
                Object document = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
                if (!ForwardAsCopyMediaResolver.isEmptyDocument(document)
                        && !ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) {
                    File mf = ForwardAsCopyMediaResolver.callGetPathToMessage(fl, owner);
                    if (mf != null && !ForwardAsCopyAttribution.isEmptyStr(mf.getName())) names.add(mf.getName());
                    File af = ForwardAsCopyMediaResolver.callGetPathToAttach(fl, document);
                    if (af != null && !ForwardAsCopyAttribution.isEmptyStr(af.getName())) names.add(af.getName());
                }
            }
        } catch (Throwable ignored) {}
        return names;
    }

    static Object createImageLocationForPhoto(Object photoSize, Object photo) {
        try {
            Class<?> imgLocCls = ClassLoad.getClass(ClassNames.IMAGE_LOCATION, Utils.classLoader, false);
            if (imgLocCls == null) return null;
            String mapped = Obfuscate.getMethodName("ImageLocation", "getForPhoto");
            Method target = findImageLocationFactoryMethod(imgLocCls, mapped, photoSize.getClass(), photo.getClass());
            if (target == null) return null;
            target.setAccessible(true);
            return target.invoke(null, photoSize, photo);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static File getCachedVideoThumbnail(File videoFile) {
        if (videoFile == null || !videoFile.isFile()) return null;
        File outFile = resolveThumbCacheFile(videoFile);
        return (outFile != null && outFile.isFile() && outFile.length() > 0L) ? outFile : null;
    }

    static File ensureVideoThumbnail(File videoFile) {
        File cached = getCachedVideoThumbnail(videoFile);
        if (cached != null) return cached;
        if (videoFile == null || !videoFile.isFile()) return null;
        File outFile = resolveThumbCacheFile(videoFile);
        if (outFile == null) return null;

        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap frame = null;
        Bitmap scaled = null;
        try {
            retriever.setDataSource(videoFile.getAbsolutePath());
            frame = retriever.getFrameAtTime(-1L);
            if (frame == null) {
                frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            }
            if (frame == null) return null;
            int w = frame.getWidth();
            int h = frame.getHeight();
            Bitmap toSave = frame;
            int maxDim = Math.max(w, h);
            if (maxDim > 512 && w > 0 && h > 0) {
                float scale = 512f / maxDim;
                scaled = Bitmap.createScaledBitmap(
                        frame, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
                if (scaled != null) toSave = scaled;
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                if (toSave.compress(Bitmap.CompressFormat.JPEG, 85, fos)) {
                    fos.flush();
                    return outFile.length() > 0L ? outFile : null;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            try { retriever.release(); } catch (Throwable ignored) {}
            if (scaled != null && scaled != frame && !scaled.isRecycled()) scaled.recycle();
            if (frame != null && !frame.isRecycled()) frame.recycle();
        }
        return null;
    }

    static void enqueuePendingBuckets(
            List<List<Object>> orderedBuckets, int startIdx, ForwardOptions opts, boolean immediateTick) {
        PendingForwardTask task = new PendingForwardTask(orderedBuckets, startIdx, opts);
        task.start(immediateTick);
    }

    static void notifyErrorToast(boolean missingMedia, boolean sendFailed) {
        if (missingMedia) {
            AndroidHelpers.showToast(null, Translator.get(Keys.DownloadMediaForForwardFailed));
        } else if (sendFailed) {
            AndroidHelpers.showToast(null, Translator.get(Keys.ForwardRestrictedFailed));
        }
    }

    private static final class PendingForwardTask {
        final List<List<Object>> buckets;
        final ForwardOptions opts;

        int nextIdx;
        long bucketStartMs;
        boolean retriggered;
        int headFailCount;
        Set<String> headExpectedFiles;
        boolean missingToastShown;
        boolean failedToastShown;
        volatile boolean finished;
        volatile ScheduledFuture<?> future;

        PendingForwardTask(List<List<Object>> buckets, int startIdx, ForwardOptions opts) {
            this.buckets = buckets;
            this.opts = opts;
            this.nextIdx = startIdx;
            this.bucketStartMs = System.currentTimeMillis();
            this.headExpectedFiles = collectExpectedFileNames(
                    startIdx < buckets.size() ? buckets.get(startIdx) : null, opts.account);
        }

        void start(boolean immediateTick) {
            ACTIVE_PENDING_TASKS.add(this);
            future = DOWNLOAD_POLL_EXECUTOR.scheduleAtFixedRate(
                    this::pollTick, POLL_INTERVAL_MS, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
            if (immediateTick) {
                DOWNLOAD_POLL_EXECUTOR.execute(this::pollTick);
            }
        }

        void onFileLoaded(String fileName) {
            if (finished || ForwardAsCopyAttribution.isEmptyStr(fileName)) return;
            DOWNLOAD_POLL_EXECUTOR.execute(() -> {
                if (finished) return;
                if (headExpectedFiles == null || headExpectedFiles.isEmpty()
                        || headExpectedFiles.contains(fileName)) {
                    pollTick();
                }
            });
        }

        void onFileLoadFailed(String fileName, int state) {
            if (finished || ForwardAsCopyAttribution.isEmptyStr(fileName)) return;
            DOWNLOAD_POLL_EXECUTOR.execute(() -> {
                if (finished || nextIdx >= buckets.size()) return;
                if (headExpectedFiles == null || !headExpectedFiles.contains(fileName)) {
                    return;
                }
                List<Object> head = buckets.get(nextIdx);
                ForwardOptions bucketOpts = opts.withAllowServerMediaRef(
                        ForwardAsCopyHelper.resolveBucketAllowServerRef(head, opts.account, opts.allowServerMediaRef));
                if (isBucketReadyForOptions(head, bucketOpts, false)) {
                    pollTick();
                    return;
                }
                headFailCount++;
                if (!retriggered && state != 1) {
                    retriggered = true;
                    MainThread.post(() -> triggerDownloadsForBucket(head, opts.account));
                    return;
                }
                if (state == 1 || headFailCount >= 2) {
                    dispatchReadyOnlyAndAdvance(head, bucketOpts);
                    pollTick();
                }
            });
        }

        private void pollTick() {
            if (finished) return;
            try {
                while (nextIdx < buckets.size()) {
                    List<Object> head = buckets.get(nextIdx);
                    ForwardOptions bucketOpts = opts.withAllowServerMediaRef(
                            ForwardAsCopyHelper.resolveBucketAllowServerRef(head, opts.account, opts.allowServerMediaRef));
                    if (isBucketReadyForOptions(head, bucketOpts, false)) {
                        dispatchBucket(head, bucketOpts.withAllowFallbackPhotoSize(false));
                        advance();
                        continue;
                    }

                    long elapsed = System.currentTimeMillis() - bucketStartMs;
                    long timeoutMs = ForwardAsCopyHelper.isDeletedBucket(head, opts.account)
                            ? DELETED_DOWNLOAD_TIMEOUT_MS
                            : (hasLargeMedia(head) ? LARGE_DOWNLOAD_TIMEOUT_MS : DEFAULT_DOWNLOAD_TIMEOUT_MS);
                    if (!retriggered && elapsed >= RETRIGGER_DOWNLOAD_MS) {
                        retriggered = true;
                        MainThread.post(() -> triggerDownloadsForBucket(head, opts.account));
                    }
                    if (elapsed >= timeoutMs) {
                        dispatchReadyOnlyAndAdvance(head, bucketOpts);
                        continue;
                    }
                    break;
                }

                if (nextIdx >= buckets.size()) {
                    finish();
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        private void dispatchReadyOnlyAndAdvance(List<Object> head, ForwardOptions bucketOpts) {
            List<Object> readyItems = new ArrayList<>();
            List<Object> unreadyItems = new ArrayList<>();
            partitionBucketReadiness(head, opts.account, bucketOpts.allowServerMediaRef, true, readyItems, unreadyItems);
            if (!readyItems.isEmpty()) {
                dispatchBucket(readyItems, bucketOpts.withAllowFallbackPhotoSize(true));
            }
            if (!unreadyItems.isEmpty()) {
                MainThread.post(() -> {
                    if (!missingToastShown) {
                        missingToastShown = true;
                        AndroidHelpers.showToast(null, Translator.get(Keys.DownloadMediaForForwardFailed));
                    }
                });
            }
            advance();
        }

        private void dispatchBucket(List<Object> items, ForwardOptions bucketOpts) {
            if (!ForwardAsCopyServerFastPath.canUseForBucket(items, bucketOpts)) {
                prewarmVideoThumbnailsForBucket(items, opts.account);
            }
            MainThread.post(() -> {
                int r = ForwardAsCopySender.sendBucket(items, bucketOpts);
                if (r == ForwardAsCopyHelper.RESULT_MISSING_MEDIA && !missingToastShown) {
                    missingToastShown = true;
                    AndroidHelpers.showToast(null, Translator.get(Keys.DownloadMediaForForwardFailed));
                } else if (r == ForwardAsCopyHelper.RESULT_SEND_FAILED && !failedToastShown) {
                    failedToastShown = true;
                    AndroidHelpers.showToast(null, Translator.get(Keys.ForwardRestrictedFailed));
                }
            });
        }

        private void advance() {
            nextIdx++;
            bucketStartMs = System.currentTimeMillis();
            retriggered = false;
            headFailCount = 0;
            headExpectedFiles = nextIdx < buckets.size()
                    ? collectExpectedFileNames(buckets.get(nextIdx), opts.account)
                    : Collections.emptySet();
        }

        private void finish() {
            finished = true;
            ACTIVE_PENDING_TASKS.remove(this);
            ScheduledFuture<?> f = future;
            if (f != null) f.cancel(false);
        }
    }

    private static boolean isMediaReadyForMessage(Object msgObj, int account, boolean allowFallbackPhotoSize) {
        Object owner = ForwardAsCopyHelper.getOwner(msgObj);
        if (owner == null) return true;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (ForwardAsCopyMediaResolver.isEmptyOrWebPageMedia(media)) return true;

        Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
        if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) {
            return ForwardAsCopyMediaResolver.resolvePhotoFile(account, owner, photo, allowFallbackPhotoSize) != null;
        }

        Object document = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (!ForwardAsCopyMediaResolver.isEmptyDocument(document)) {
            if (ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) return true;
            File f = ForwardAsCopyMediaResolver.resolveDocumentFile(account, owner, document);
            long expectedSize = MappedReflect.getLong(document, "TLRPC$Document", "size", 0L);
            return ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize);
        }
        return true;
    }

    private static File resolveLocalVideoFileForThumb(Object msgObj, int account) {
        Object owner = ForwardAsCopyHelper.getOwner(msgObj);
        if (owner == null) return null;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return null;
        Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
        if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) return null;
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (ForwardAsCopyMediaResolver.isEmptyDocument(doc) || !ForwardAsCopyMediaResolver.isVideoDocument(doc)) {
            return null;
        }
        File f = ForwardAsCopyMediaResolver.resolveDocumentFile(account, owner, doc);
        long expectedSize = MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L);
        return ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize) ? f : null;
    }

    private static File resolveThumbCacheFile(File videoFile) {
        Context appCtx = HostApplicationContext.getApplicationContext();
        File dir = appCtx != null && appCtx.getCacheDir() != null
                ? appCtx.getCacheDir()
                : videoFile.getParentFile();
        if (dir == null) return null;
        String key = Integer.toHexString(videoFile.getAbsolutePath().hashCode()) + "_" + videoFile.lastModified();
        return new File(dir, "tv_vid_thumb_" + key + ".jpg");
    }

    private static boolean triggerDocumentDownload(int account, Object document, Object parentMsgObj) {
        try {
            FileLoader fl = FileLoader.getInstance(account);
            Object flObj = fl.getFileLoaderObject();
            if (flObj == null) return false;
            String mapped = Obfuscate.getMethodName("FileLoader", "loadFileDocument");
            Method target = findFileLoaderDocumentMethod(flObj.getClass(), mapped, document.getClass());
            if (target == null) return false;
            target.setAccessible(true);
            target.invoke(flObj, document, parentMsgObj, 3, 0);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean triggerPhotoDownload(int account, Object photo, Object photoSize, Object parentMsgObj) {
        try {
            Object imgLoc = createImageLocationForPhoto(photoSize, photo);
            if (imgLoc == null) return false;
            FileLoader fl = FileLoader.getInstance(account);
            Object flObj = fl.getFileLoaderObject();
            if (flObj == null) return false;
            String mapped = Obfuscate.getMethodName("FileLoader", "loadFileImage");
            Method target = findFileLoaderImageMethod(flObj.getClass(), mapped, imgLoc.getClass());
            if (target == null) return false;
            target.setAccessible(true);
            target.invoke(flObj, imgLoc, parentMsgObj, "jpg", 3, 1);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Method findFileLoaderDocumentMethod(Class<?> flCls, String mapped, Class<?> docCls) {
        if (cachedLoadDocMethod != null) return cachedLoadDocMethod;
        Method fallbackByName = null;
        Method fallbackBySig = null;
        for (Method m : flCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 4 && pt[0].isAssignableFrom(docCls) && pt[1] == Object.class
                    && pt[2] == int.class && pt[3] == int.class) {
                if (mapped != null && m.getName().equals(mapped)) {
                    cachedLoadDocMethod = m;
                    return m;
                }
                if ("loadFile".equals(m.getName()) && fallbackByName == null) fallbackByName = m;
                if (fallbackBySig == null) fallbackBySig = m;
            }
        }
        Method res = fallbackByName != null ? fallbackByName : fallbackBySig;
        if (res != null) cachedLoadDocMethod = res;
        return res;
    }

    private static Method findFileLoaderImageMethod(Class<?> flCls, String mapped, Class<?> imgLocCls) {
        if (cachedLoadImageMethod != null) return cachedLoadImageMethod;
        Method fallbackByName = null;
        Method fallbackBySig = null;
        for (Method m : flCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 5 && pt[0].isAssignableFrom(imgLocCls) && pt[1] == Object.class
                    && pt[2] == String.class && pt[3] == int.class && pt[4] == int.class) {
                if (mapped != null && m.getName().equals(mapped)) {
                    cachedLoadImageMethod = m;
                    return m;
                }
                if ("loadFile".equals(m.getName()) && fallbackByName == null) fallbackByName = m;
                if (fallbackBySig == null) fallbackBySig = m;
            }
        }
        Method res = fallbackByName != null ? fallbackByName : fallbackBySig;
        if (res != null) cachedLoadImageMethod = res;
        return res;
    }

    private static Method findImageLocationFactoryMethod(
            Class<?> imgLocCls, String mapped, Class<?> photoSizeCls, Class<?> photoCls) {
        if (cachedGetForPhotoMethod != null) return cachedGetForPhotoMethod;
        Method fallbackByName = null;
        Method fallbackBySig = null;
        for (Method m : imgLocCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !imgLocCls.isAssignableFrom(m.getReturnType())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 2 && pt[0].isAssignableFrom(photoSizeCls) && pt[1].isAssignableFrom(photoCls)) {
                if (mapped != null && m.getName().equals(mapped)) {
                    cachedGetForPhotoMethod = m;
                    return m;
                }
                if ("getForPhoto".equals(m.getName()) && fallbackByName == null) fallbackByName = m;
                if (fallbackBySig == null) fallbackBySig = m;
            }
        }
        Method res = fallbackByName != null ? fallbackByName : fallbackBySig;
        if (res != null) cachedGetForPhotoMethod = res;
        return res;
    }

    private static int readNotificationEventId(Class<?> ncCls, String rawFieldName) {
        try {
            String mapped = Obfuscate.getFieldName("NotificationCenter", rawFieldName);
            for (String candidate : new String[]{mapped, rawFieldName}) {
                if (ForwardAsCopyAttribution.isEmptyStr(candidate)) continue;
                Field f = ReflectHelper.findFieldIfExists(ncCls, candidate);
                if (f != null && Modifier.isStatic(f.getModifiers()) && f.getType() == int.class) {
                    f.setAccessible(true);
                    return f.getInt(null);
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }
}
