package com.magiii.televipnext.features.messages.forward;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionFormatter;
import com.magiii.televipnext.features.vault.VaultMediaStore;

/**
 * Single-message and album copy-forward sending pipelines, {@code SendMessageParams} builders,
 * {@code prepareSending*} invokers, and bucket readiness/download triggers for {@link ForwardAsCopyHelper}.
 */
final class ForwardAsCopySender {

    static final long LARGE_MEDIA_THRESHOLD_BYTES = 20_000_000L;

    static final int LOCAL_MEDIA_NONE = 0;
    static final int LOCAL_MEDIA_PHOTO = 1;
    static final int LOCAL_MEDIA_VIDEO = 2;
    static final int LOCAL_MEDIA_VOICE = 3;
    static final int LOCAL_MEDIA_DOCUMENT = 4;

    private static final ExecutorService THUMB_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-FwdThumb");
        t.setDaemon(true);
        return t;
    });

    private static volatile Method cachedLoadDocMethod = null;
    private static volatile Method cachedLoadImageMethod = null;
    private static volatile Method cachedGetForPhotoMethod = null;

    private ForwardAsCopySender() {}

    /**
     * Resolved album-grouping targets on {@code SendMessagesHelper$SendMessageParams}.
     * Modern Telegram 12/13+ (both unobfuscated and R8) groups server-ref albums via the
     * {@code params} {@link HashMap} ({@code "groupId"} + {@code "final"}), while legacy/custom
     * builds may expose direct {@code long groupId} and {@code boolean finalGroupMessage} fields.
     */
    static final class AlbumGroupingBinding {
        final Field groupIdField;
        final Field finalGroupField;
        final Field paramsMapField;

        AlbumGroupingBinding(Field groupIdField, Field finalGroupField, Field paramsMapField) {
            this.groupIdField = groupIdField;
            this.finalGroupField = finalGroupField;
            this.paramsMapField = paramsMapField;
        }

        boolean hasDirectFields() {
            return groupIdField != null && finalGroupField != null;
        }

        boolean hasParamsMap() {
            return paramsMapField != null;
        }
    }

    static AlbumGroupingBinding resolveAlbumGroupingBinding(Class<?> paramsCls) {
        if (paramsCls == null) return null;
        return resolveAlbumGroupingBinding(
                paramsCls,
                Obfuscate.getFieldName("SendMessageParams", "groupId"),
                Obfuscate.getFieldName("SendMessageParams", "finalGroupMessage"),
                Obfuscate.getFieldName("SendMessageParams", "params"));
    }

    static AlbumGroupingBinding resolveAlbumGroupingBinding(
            Class<?> paramsCls,
            String mappedGroupId,
            String mappedFinalGroup,
            String mappedParamsMap) {
        if (paramsCls == null) return null;

        Field groupIdField = findTypedField(paramsCls, mappedGroupId, "groupId", long.class);
        Field finalGroupField = findTypedField(paramsCls, mappedFinalGroup, "finalGroupMessage", boolean.class);
        if (groupIdField == null || finalGroupField == null) {
            groupIdField = null;
            finalGroupField = null;
        }

        Field paramsMapField = findMapField(paramsCls, mappedParamsMap, "params");
        if (paramsMapField == null) {
            paramsMapField = findUniqueHashMapField(paramsCls);
        }

        if (groupIdField == null && paramsMapField == null) {
            return null;
        }
        if (groupIdField != null) groupIdField.setAccessible(true);
        if (finalGroupField != null) finalGroupField.setAccessible(true);
        if (paramsMapField != null) paramsMapField.setAccessible(true);
        return new AlbumGroupingBinding(groupIdField, finalGroupField, paramsMapField);
    }

    @SuppressWarnings("unchecked")
    static boolean applyAlbumGrouping(
            AlbumGroupingBinding binding, Object params, long groupId, boolean isFinal) {
        if (binding == null || params == null || groupId == 0L) return false;
        boolean applied = false;
        try {
            if (binding.hasDirectFields()) {
                binding.groupIdField.setLong(params, groupId);
                binding.finalGroupField.setBoolean(params, isFinal);
                applied = true;
            }
            if (binding.hasParamsMap()) {
                Object existing = binding.paramsMapField.get(params);
                HashMap<String, String> map;
                if (existing instanceof HashMap) {
                    map = (HashMap<String, String>) existing;
                } else {
                    map = new HashMap<>();
                    binding.paramsMapField.set(params, map);
                }
                map.put("groupId", Long.toString(groupId));
                if (isFinal) {
                    map.put("final", "1");
                } else {
                    map.remove("final");
                }
                applied = true;
            }
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
        return applied;
    }

    private static Field findTypedField(Class<?> cls, String mappedName, String rawName, Class<?> expectedType) {
        if (!ForwardAsCopyAttribution.isEmptyStr(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(cls, mappedName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == expectedType) {
                return f;
            }
        }
        if (!rawName.equals(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(cls, rawName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == expectedType) {
                return f;
            }
        }
        return null;
    }

    private static Field findMapField(Class<?> cls, String mappedName, String rawName) {
        if (!ForwardAsCopyAttribution.isEmptyStr(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(cls, mappedName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        if (!rawName.equals(mappedName)) {
            Field f = ReflectHelper.findFieldIfExists(cls, rawName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        return null;
    }

    private static Field findUniqueHashMapField(Class<?> cls) {
        Field unique = null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                if (f.getType() == HashMap.class) {
                    if (unique != null) {
                        return null;
                    }
                    unique = f;
                }
            }
        }
        return unique;
    }

    static boolean shouldAssignTopicReply(int msgObjIdx) {
        return msgObjIdx == 0 || msgObjIdx == 1;
    }

    static void applyMonoForumPeer(Object params, long monoForumPeer) {
        if (params == null || monoForumPeer == 0L) return;
        Field f = MappedReflect.resolveField(params.getClass(), "SendMessageParams", "monoForumPeer");
        if (f != null && f.getType() == long.class) {
            try {
                f.setAccessible(true);
                f.setLong(params, monoForumPeer);
            } catch (Throwable ignored) {}
        }
    }

    static int sendBucket(Object smh, int account, List<Object> bucket, long peer,
                          boolean forwardFromMyName, boolean hideCaption,
                          boolean notify, int scheduleDate, int scheduleRepeat,
                          Object replyToTopMsg, long monoForumPeer, boolean allowServerMediaRef,
                          boolean allowFallbackPhotoSize, ForwardAttributionFormatter.Config attrConfig) {
        if (bucket == null || bucket.isEmpty()) return ForwardAsCopyHelper.RESULT_OK;
        if (ForwardAsCopyServerFastPath.trySendBucket(
                smh, account, bucket, peer, forwardFromMyName, hideCaption,
                notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                allowServerMediaRef, attrConfig)) {
            return ForwardAsCopyHelper.RESULT_OK;
        }
        if (bucket.size() > 1) {
            if (allowServerMediaRef && sendServerRefAlbum(smh, account, bucket, peer, forwardFromMyName,
                    hideCaption, notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer, attrConfig)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
            if (sendMediaAlbum(smh, account, bucket, peer, forwardFromMyName, hideCaption,
                    notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                    allowFallbackPhotoSize, attrConfig)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
        }
        int status = ForwardAsCopyHelper.RESULT_OK;
        for (Object m : bucket) {
            int r = sendSingleCopy(smh, account, m, peer, forwardFromMyName, hideCaption,
                    notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                    allowServerMediaRef, allowFallbackPhotoSize, attrConfig);
            if (r == ForwardAsCopyHelper.RESULT_MISSING_MEDIA) {
                status = ForwardAsCopyHelper.RESULT_MISSING_MEDIA;
            } else if (r == ForwardAsCopyHelper.RESULT_SEND_FAILED && status == ForwardAsCopyHelper.RESULT_OK) {
                status = ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }
        }
        return status;
    }

    static void partitionBucketReadiness(
            List<Object> bucket,
            int account,
            boolean allowServerMediaRef,
            boolean allowFallbackPhotoSize,
            List<Object> readyOut,
            List<Object> unreadyOut) {
        if (bucket == null) return;
        boolean albumFastPath = allowServerMediaRef && bucket.size() > 1 && canUseServerRefAlbum(bucket);
        for (Object msgObj : bucket) {
            boolean ready = albumFastPath
                    || (allowServerMediaRef && bucket.size() == 1 && canUseServerMediaRef(msgObj))
                    || isMediaReadyForMessage(msgObj, account, allowFallbackPhotoSize);
            if (ready) {
                readyOut.add(msgObj);
            } else {
                unreadyOut.add(msgObj);
            }
        }
    }

    static boolean isBucketReady(
            List<Object> bucket, int account, boolean allowServerMediaRef, boolean allowFallbackPhotoSize) {
        if (bucket == null || bucket.isEmpty()) return true;
        if (allowServerMediaRef && bucket.size() == 1 && canUseServerMediaRef(bucket.get(0))) {
            return true;
        }
        if (allowServerMediaRef && bucket.size() > 1 && canUseServerRefAlbum(bucket)) {
            return true;
        }
        for (Object msgObj : bucket) {
            if (!isMediaReadyForMessage(msgObj, account, allowFallbackPhotoSize)) {
                return false;
            }
        }
        return true;
    }

    static boolean canUseServerRefAlbum(List<Object> bucket) {
        if (bucket == null || bucket.size() < 2) return false;
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (resolveAlbumGroupingBinding(paramsCls) == null) return false;
        for (Object msgObj : bucket) {
            if (!canUseServerAlbumItemRef(msgObj)) return false;
        }
        return true;
    }

    static boolean canUseServerAlbumItemRef(Object msgObj) {
        Object owner = ForwardAsCopyHelper.getOwner(msgObj);
        if (owner == null) return false;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
        if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) {
            return hasServerRef(photo, "TLRPC$Photo");
        }
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (!ForwardAsCopyMediaResolver.isEmptyDocument(doc)) {
            return !ForwardAsCopyMediaResolver.isStickerMessage(msgObj, doc)
                    && hasServerRef(doc, "TLRPC$Document");
        }
        return false;
    }

    static int chooseAlbumAttributionIndex(List<String> rawCaptions, boolean hideCaption) {
        if (hideCaption || rawCaptions == null || rawCaptions.isEmpty()) return 0;
        int matchIdx = -1;
        for (int i = 0; i < rawCaptions.size(); i++) {
            if (!ForwardAsCopyAttribution.isEmptyStr(rawCaptions.get(i))) {
                if (matchIdx >= 0) {
                    return 0;
                }
                matchIdx = i;
            }
        }
        return matchIdx >= 0 ? matchIdx : 0;
    }

    static int chooseAlbumAttributionForBucket(List<Object> bucket, boolean hideCaption) {
        if (hideCaption || bucket == null || bucket.isEmpty()) return 0;
        List<String> captions = new ArrayList<>(bucket.size());
        for (Object msgObj : bucket) {
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            String cap = owner != null ? MappedReflect.getString(owner, "TLRPC$Message", "message") : null;
            captions.add(cap);
        }
        return chooseAlbumAttributionIndex(captions, false);
    }

    /**
     * Server-ref fast path for multi-item unrestricted albums (FR-085): builds {@code SendMessageParams}
     * referencing existing server-side {@code TLRPC$Photo}/{@code TLRPC$Document} IDs and assigns a
     * shared album {@code groupId} + {@code final} marker (via {@code SendMessageParams#params} on
     * modern Telegram 12/13+ including R8, and direct {@code groupId}/{@code finalGroupMessage}
     * fields when present) so Telegram sends an album via {@code TL_messages_sendMultiMedia}
     * without downloading or re-uploading media.
     */
    private static boolean sendServerRefAlbum(
            Object smh, int account, List<Object> bucket, long peer,
            boolean forwardFromMyName, boolean hideCaption,
            boolean notify, int scheduleDate, int scheduleRepeat,
            Object replyToTopMsg, long monoForumPeer,
            ForwardAttributionFormatter.Config attrConfig) {
        if (smh == null || !canUseServerRefAlbum(bucket)) return false;
        try {
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            AlbumGroupingBinding groupingBinding = resolveAlbumGroupingBinding(paramsCls);
            if (groupingBinding == null) return false;

            int attrIdx = chooseAlbumAttributionForBucket(bucket, hideCaption);
            ArrayList<Object> builtParams = new ArrayList<>(bucket.size());
            for (int i = 0; i < bucket.size(); i++) {
                Object msgObj = bucket.get(i);
                Object owner = ForwardAsCopyHelper.getOwner(msgObj);
                if (owner == null) return false;
                Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
                if (media == null) return false;

                ForwardAsCopyAttribution.ResolvedHeader resolved = (i == attrIdx)
                        ? ForwardAsCopyAttribution.buildAttribution(account, msgObj, owner, forwardFromMyName, attrConfig)
                        : null;
                ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
                String rawCap = hideCaption ? "" : MappedReflect.getString(owner, "TLRPC$Message", "message");
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, attrConfig, rawCap, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
                ArrayList<Object> ents = ForwardAsCopyAttribution.combineEntities(resolved, composed,
                        MappedReflect.getList(owner, "TLRPC$Message", "entities"), !hideCaption);

                Object params = null;
                Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
                Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
                if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo) && hasServerRef(photo, "TLRPC$Photo")) {
                    File f = ForwardAsCopyMediaResolver.resolvePhotoFile(account, owner, photo, false);
                    params = buildExistingPhotoParams(photo, f, peer, replyToTopMsg,
                            composed.text, ents, notify, scheduleDate, scheduleRepeat, msgObj);
                } else if (!ForwardAsCopyMediaResolver.isEmptyDocument(doc) && hasServerRef(doc, "TLRPC$Document")) {
                    File f = ForwardAsCopyMediaResolver.resolveDocumentFile(account, owner, doc);
                    params = buildExistingDocumentParams(doc, f, peer, replyToTopMsg,
                            composed.text, ents, notify, scheduleDate, scheduleRepeat, msgObj);
                }
                if (params == null) return false;
                builtParams.add(params);
            }

            long groupId = new Random().nextLong() & Long.MAX_VALUE;
            if (groupId == 0L) groupId = Math.max(1L, System.nanoTime() & Long.MAX_VALUE);
            for (int i = 0; i < builtParams.size(); i++) {
                boolean isFinal = (i == builtParams.size() - 1);
                if (!applyAlbumGrouping(groupingBinding, builtParams.get(i), groupId, isFinal)) {
                    return false;
                }
            }
            boolean anySent = false;
            for (int i = 0; i < builtParams.size(); i++) {
                if (!invokeSendMessageParams(smh, builtParams.get(i), monoForumPeer)) {
                    if (anySent) {
                        Logger.w("ForwardAsCopy: partial server-ref album failure at index " + i);
                        return true;
                    }
                    return false;
                }
                anySent = true;
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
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
                if (!ForwardAsCopyMediaResolver.isEmptyDocument(document) && !ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) {
                    File mf = ForwardAsCopyMediaResolver.callGetPathToMessage(fl, owner);
                    if (mf != null && !ForwardAsCopyAttribution.isEmptyStr(mf.getName())) names.add(mf.getName());
                    File af = ForwardAsCopyMediaResolver.callGetPathToAttach(fl, document);
                    if (af != null && !ForwardAsCopyAttribution.isEmptyStr(af.getName())) names.add(af.getName());
                }
            }
        } catch (Throwable ignored) {}
        return names;
    }

    private static boolean canUseServerMediaRef(Object msgObj) {
        Object owner = ForwardAsCopyHelper.getOwner(msgObj);
        if (owner == null) return false;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (ForwardAsCopyMediaResolver.isEmptyOrWebPageMedia(media)) return true;

        Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
        if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) {
            return hasServerRef(photo, "TLRPC$Photo");
        }
        Object document = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (!ForwardAsCopyMediaResolver.isEmptyDocument(document)) {
            if (ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) return true;
            return hasServerRef(document, "TLRPC$Document");
        }
        return true;
    }

    private static boolean hasServerRef(Object tlMediaObj, String ownerKey) {
        return tlMediaObj != null
                && MappedReflect.getLong(tlMediaObj, ownerKey, "id", 0L) != 0L
                && MappedReflect.getLong(tlMediaObj, ownerKey, "access_hash", 0L) != 0L;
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
            if (!ForwardAsCopyMediaResolver.isEmptyDocument(document) && !ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) {
                if (triggerDocumentDownload(account, document, msgObj)) {
                    triggered = true;
                }
            }
        }
        return triggered;
    }

    private static boolean triggerDocumentDownload(int account, Object document, Object parentMsgObj) {
        try {
            FileLoader fl = FileLoader.getInstance(account);
            Object flObj = fl.getFileLoaderObject();
            if (flObj == null) return false;
            Class<?> flCls = flObj.getClass();
            String mapped = Obfuscate.getMethodName("FileLoader", "loadFileDocument");
            Method target = findFileLoaderDocumentMethod(flCls, mapped, document.getClass());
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
            Class<?> flCls = flObj.getClass();
            String mapped = Obfuscate.getMethodName("FileLoader", "loadFileImage");
            Method target = findFileLoaderImageMethod(flCls, mapped, imgLoc.getClass());
            if (target == null) return false;
            target.setAccessible(true);
            target.invoke(flObj, imgLoc, parentMsgObj, "jpg", 3, 1);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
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

    private static Method findImageLocationFactoryMethod(Class<?> imgLocCls, String mapped,
                                                         Class<?> photoSizeCls, Class<?> photoCls) {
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

    private static int sendSingleCopy(Object smh, int account, Object msgObj, long peer,
                                      boolean forwardFromMyName, boolean hideCaption,
                                      boolean notify, int scheduleDate, int scheduleRepeat,
                                      Object replyToTopMsg, long monoForumPeer, boolean allowServerMediaRef,
                                      boolean allowFallbackPhotoSize, ForwardAttributionFormatter.Config attrConfig) {
        try {
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            if (owner == null) return ForwardAsCopyHelper.RESULT_OK;

            ForwardAsCopyAttribution.ResolvedHeader resolved = ForwardAsCopyAttribution.buildAttribution(account, msgObj, owner, forwardFromMyName, attrConfig);
            ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
            Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
            String rawText = MappedReflect.getString(owner, "TLRPC$Message", "message");
            ArrayList<Object> rawEntities = MappedReflect.getList(owner, "TLRPC$Message", "entities");

            if (ForwardAsCopyMediaResolver.isEmptyOrWebPageMedia(media)) {
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, attrConfig, rawText, ForwardAttributionFormatter.MAX_TEXT_LENGTH, false);
                if (ForwardAsCopyAttribution.isEmptyStr(composed.text)) return ForwardAsCopyHelper.RESULT_OK;
                ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, true);
                Object webPage = media != null ? MappedReflect.getObject(media, "TLRPC$MessageMedia", "webpage") : null;
                boolean ok = sendTextParams(smh, composed.text, peer, replyToTopMsg, monoForumPeer, webPage, entities, notify, scheduleDate, scheduleRepeat);
                if (!ok) Logger.w("ForwardAsCopy: sendTextParams failed peer=" + peer);
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) {
                String body = hideCaption ? "" : rawText;
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, attrConfig, body, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
                ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, !hideCaption);

                File f = ForwardAsCopyMediaResolver.resolvePhotoFile(account, owner, photo, allowFallbackPhotoSize);
                if (allowServerMediaRef && hasServerRef(photo, "TLRPC$Photo")) {
                    if (sendExistingPhotoParams(smh, photo, f, peer, replyToTopMsg, monoForumPeer,
                            composed.text, entities, notify, scheduleDate, scheduleRepeat, msgObj)) {
                        return ForwardAsCopyHelper.RESULT_OK;
                    }
                }
                if (f == null || !ForwardAsCopyMediaResolver.isCompletePhotoFile(f, 0L)) {
                    Logger.w("ForwardAsCopy: photo file missing or incomplete f=" + f);
                    return ForwardAsCopyHelper.RESULT_MISSING_MEDIA;
                }
                boolean ok = sendPhotoFile(account, f, peer, replyToTopMsg, monoForumPeer, composed.text, entities,
                        notify, scheduleDate, scheduleRepeat);
                if (!ok) {
                    ok = sendSingleFileAsMedia(account, f, false, false, peer, replyToTopMsg, monoForumPeer, composed.text, entities,
                            notify, scheduleDate, scheduleRepeat);
                }
                if (!ok) Logger.w("ForwardAsCopy: sendPhotoFile failed path=" + f.getAbsolutePath());
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            Object document = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (!ForwardAsCopyMediaResolver.isEmptyDocument(document)) {
                if (ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) {
                    boolean bottomAttr = attrConfig != null && attrConfig.position == ForwardAttributionFormatter.POS_BOTTOM;
                    if (!bottomAttr && resolved != null) {
                        sendSeparateAttribution(smh, resolved, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                    }
                    boolean ok = sendStickerDocument(smh, document, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                    if (ok && bottomAttr && resolved != null) {
                        sendSeparateAttribution(smh, resolved, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                    }
                    if (!ok) Logger.w("ForwardAsCopy: sendStickerDocument failed");
                    return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
                }
                String body = hideCaption ? "" : rawText;
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, attrConfig, body, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
                ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, !hideCaption);

                File f = ForwardAsCopyMediaResolver.resolveDocumentFile(account, owner, document);
                long expectedSize = MappedReflect.getLong(document, "TLRPC$Document", "size", 0L);
                if (allowServerMediaRef && hasServerRef(document, "TLRPC$Document")) {
                    if (sendExistingDocumentParams(smh, document, f, peer, replyToTopMsg, monoForumPeer,
                            composed.text, entities, notify, scheduleDate, scheduleRepeat, msgObj)) {
                        return ForwardAsCopyHelper.RESULT_OK;
                    }
                }
                if (!ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize)) {
                    Logger.w("ForwardAsCopy: document file missing or incomplete f=" + f
                            + " len=" + (f != null ? f.length() : -1) + " expected=" + expectedSize);
                    return ForwardAsCopyHelper.RESULT_MISSING_MEDIA;
                }
                if (ForwardAsCopyMediaResolver.isVoiceDocument(document)) {
                    if (sendVoiceFileAsCopy(smh, document, f, peer, replyToTopMsg, monoForumPeer,
                            composed.text, entities, notify, scheduleDate, scheduleRepeat)) {
                        return ForwardAsCopyHelper.RESULT_OK;
                    }
                }
                if (ForwardAsCopyMediaResolver.isRoundVideoDocument(document)) {
                    if (sendRoundVideoFileAsCopy(smh, document, f, peer, replyToTopMsg, monoForumPeer,
                            composed.text, entities, notify, scheduleDate, scheduleRepeat)) {
                        return ForwardAsCopyHelper.RESULT_OK;
                    }
                }
                boolean isVideo = ForwardAsCopyMediaResolver.isVideoDocument(document);
                if (isVideo) {
                    if (sendSingleFileAsMedia(account, f, true, false, peer, replyToTopMsg, monoForumPeer,
                            composed.text, entities, notify, scheduleDate, scheduleRepeat)) {
                        return ForwardAsCopyHelper.RESULT_OK;
                    }
                } else {
                    if (sendSingleDocumentAsMedia(account, f, peer, replyToTopMsg, monoForumPeer, composed.text, entities,
                            notify, scheduleDate, scheduleRepeat)) {
                        return ForwardAsCopyHelper.RESULT_OK;
                    }
                }
                String mime = MappedReflect.getString(document, "TLRPC$Document", "mime_type");
                String fallbackCap = header != null
                        ? ForwardAttributionFormatter.compose(
                                new ForwardAttributionFormatter.FormattedHeader(header.plainFallback, header.plainFallback, header.entities),
                                attrConfig, body, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true).text
                        : body;
                boolean ok = sendDocumentFile(account, f, mime, peer, replyToTopMsg, fallbackCap, notify);
                if (!ok) Logger.w("ForwardAsCopy: sendDocumentFile failed path=" + f.getAbsolutePath());
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            boolean bottomAttr = attrConfig != null && attrConfig.position == ForwardAttributionFormatter.POS_BOTTOM;
            if (ForwardAsCopyMediaResolver.isGeoOrVenueMedia(media)) {
                if (!bottomAttr && resolved != null) {
                    sendSeparateAttribution(smh, resolved, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                }
                boolean ok = sendMediaParams(smh, media, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate);
                if (ok && bottomAttr && resolved != null) {
                    sendSeparateAttribution(smh, resolved, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                }
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            String phone = MappedReflect.getString(media, "TLRPC$MessageMedia", "phone_number");
            if (phone != null) {
                if (!bottomAttr && resolved != null) {
                    sendSeparateAttribution(smh, resolved, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                }
                boolean ok = sendContactParams(smh, media, phone, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                if (ok && bottomAttr && resolved != null) {
                    sendSeparateAttribution(smh, resolved, peer, replyToTopMsg, monoForumPeer, notify, scheduleDate, scheduleRepeat);
                }
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            // Fallback: send text/caption if present
            if (!ForwardAsCopyAttribution.isEmptyStr(rawText)) {
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, attrConfig, rawText, ForwardAttributionFormatter.MAX_TEXT_LENGTH, false);
                ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, true);
                return sendTextParams(smh, composed.text, peer, replyToTopMsg, monoForumPeer, null, entities, notify, scheduleDate, scheduleRepeat)
                        ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }
            Logger.w("ForwardAsCopy: unsupported media without text: " + media.getClass().getName());
            return classifyUnsupportedFallbackResult(true, false);
        } catch (Throwable t) {
            Logger.e(t);
            return ForwardAsCopyHelper.RESULT_SEND_FAILED;
        }
    }

    static int classifyUnsupportedFallbackResult(boolean hasNonEmptyUnsupportedMedia, boolean hasFallbackText) {
        if (hasFallbackText) return ForwardAsCopyHelper.RESULT_OK;
        return hasNonEmptyUnsupportedMedia ? ForwardAsCopyHelper.RESULT_SEND_FAILED : ForwardAsCopyHelper.RESULT_OK;
    }

    private static void sendSeparateAttribution(
            Object smh, ForwardAsCopyAttribution.ResolvedHeader resolved, long peer, Object replyToTopMsg, long monoForumPeer,
            boolean notify, int scheduleDate, int scheduleRepeat) {
        if (resolved == null || resolved.header == null) return;
        ForwardAttributionFormatter.ComposedText composed = new ForwardAttributionFormatter.ComposedText(
                resolved.header.headerText, 0, 0, 0);
        ArrayList<Object> ents = ForwardAsCopyAttribution.combineEntities(resolved, composed, null, false);
        sendTextParams(smh, composed.text, peer, replyToTopMsg, monoForumPeer, null, ents, notify, scheduleDate, scheduleRepeat);
    }

    static final int ALBUM_ITEM_LEFTOVER = 0;
    static final int ALBUM_ITEM_VISUAL = 1;
    static final int ALBUM_ITEM_DOCUMENT = 2;

    static int classifyAlbumItemKind(
            boolean isPhoto,
            boolean isDocument,
            boolean isSticker,
            boolean isVoice,
            boolean isRoundVideo,
            boolean isVideo) {
        if (isPhoto) return ALBUM_ITEM_VISUAL;
        if (isDocument) {
            if (isSticker || isVoice || isRoundVideo) return ALBUM_ITEM_LEFTOVER;
            return isVideo ? ALBUM_ITEM_VISUAL : ALBUM_ITEM_DOCUMENT;
        }
        return ALBUM_ITEM_LEFTOVER;
    }

    static boolean shouldGroupVisualAlbum(int visualCount) {
        return visualCount >= 2;
    }

    static boolean shouldGroupDocumentAlbum(int visualCount, int docCount) {
        return visualCount == 0 && docCount >= 2;
    }

    private static final class AlbumMediaEntry {
        final Object msgObj;
        final File file;
        final boolean isVideo;

        AlbumMediaEntry(Object msgObj, File file, boolean isVideo) {
            this.msgObj = msgObj;
            this.file = file;
            this.isVideo = isVideo;
        }
    }

    private static boolean sendMediaAlbum(Object smh, int account, List<Object> bucket, long peer,
                                          boolean forwardFromMyName, boolean hideCaption,
                                          boolean notify, int scheduleDate, int scheduleRepeat,
                                          Object replyToTopMsg, long monoForumPeer,
                                          boolean allowFallbackPhotoSize, ForwardAttributionFormatter.Config attrConfig) {
        try {
            Class<?> smiClass = ClassLoad.getClass(ClassNames.SENDING_MEDIA_INFO, Utils.classLoader, false);
            if (smiClass == null) return false;

            List<AlbumMediaEntry> visualEntries = new ArrayList<>();
            List<AlbumMediaEntry> docEntries = new ArrayList<>();
            List<Object> leftoverMsgs = new ArrayList<>();

            for (int i = 0; i < bucket.size(); i++) {
                Object msgObj = bucket.get(i);
                Object owner = ForwardAsCopyHelper.getOwner(msgObj);
                Object media = owner != null ? MappedReflect.getObject(owner, "TLRPC$Message", "media") : null;
                if (owner == null || media == null) {
                    leftoverMsgs.add(msgObj);
                    continue;
                }
                Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
                Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
                boolean hasPhoto = !ForwardAsCopyMediaResolver.isEmptyPhoto(photo);
                boolean hasDoc = !hasPhoto && !ForwardAsCopyMediaResolver.isEmptyDocument(doc);
                int kind = classifyAlbumItemKind(
                        hasPhoto,
                        hasDoc,
                        hasDoc && ForwardAsCopyMediaResolver.isStickerMessage(msgObj, doc),
                        hasDoc && ForwardAsCopyMediaResolver.isVoiceDocument(doc),
                        hasDoc && ForwardAsCopyMediaResolver.isRoundVideoDocument(doc),
                        hasDoc && ForwardAsCopyMediaResolver.isVideoDocument(doc));

                if (kind == ALBUM_ITEM_VISUAL) {
                    if (hasPhoto) {
                        File f = ForwardAsCopyMediaResolver.resolvePhotoFile(account, owner, photo, allowFallbackPhotoSize);
                        if (ForwardAsCopyMediaResolver.isCompletePhotoFile(f, 0L)) {
                            visualEntries.add(new AlbumMediaEntry(msgObj, f, false));
                        } else {
                            leftoverMsgs.add(msgObj);
                        }
                    } else {
                        File f = ForwardAsCopyMediaResolver.resolveDocumentFile(account, owner, doc);
                        long expectedSize = MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L);
                        if (ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize)) {
                            visualEntries.add(new AlbumMediaEntry(msgObj, f, true));
                        } else {
                            leftoverMsgs.add(msgObj);
                        }
                    }
                } else if (kind == ALBUM_ITEM_DOCUMENT) {
                    File f = ForwardAsCopyMediaResolver.resolveDocumentFile(account, owner, doc);
                    long expectedSize = MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L);
                    if (ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize)) {
                        docEntries.add(new AlbumMediaEntry(msgObj, f, false));
                    } else {
                        leftoverMsgs.add(msgObj);
                    }
                } else {
                    leftoverMsgs.add(msgObj);
                }
            }

            final List<AlbumMediaEntry> groupedEntries;
            final boolean forceDocument;
            if (shouldGroupVisualAlbum(visualEntries.size())) {
                groupedEntries = visualEntries;
                forceDocument = false;
                for (AlbumMediaEntry d : docEntries) {
                    leftoverMsgs.add(d.msgObj);
                }
            } else if (shouldGroupDocumentAlbum(visualEntries.size(), docEntries.size())) {
                groupedEntries = docEntries;
                forceDocument = true;
            } else {
                return false;
            }

            List<Object> groupedMsgs = new ArrayList<>(groupedEntries.size());
            for (AlbumMediaEntry e : groupedEntries) {
                groupedMsgs.add(e.msgObj);
            }
            int attrIdx = chooseAlbumAttributionForBucket(groupedMsgs, hideCaption);
            ArrayList<Object> mediaList = new ArrayList<>(groupedEntries.size());
            for (int i = 0; i < groupedEntries.size(); i++) {
                AlbumMediaEntry entry = groupedEntries.get(i);
                Object owner = ForwardAsCopyHelper.getOwner(entry.msgObj);
                ForwardAsCopyAttribution.ResolvedHeader resolved = (i == attrIdx)
                        ? ForwardAsCopyAttribution.buildAttribution(account, entry.msgObj, owner, forwardFromMyName, attrConfig)
                        : null;
                ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
                String rawCap = hideCaption || owner == null ? "" : MappedReflect.getString(owner, "TLRPC$Message", "message");
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, attrConfig, rawCap, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
                ArrayList<Object> rawEnts = owner != null ? MappedReflect.getList(owner, "TLRPC$Message", "entities") : null;
                ArrayList<Object> ents = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEnts, !hideCaption);
                Object smi = buildSendingMediaInfo(smiClass, entry.file, entry.isVideo, composed.text, ents);
                if (smi == null) return false;
                mediaList.add(smi);
            }

            if (mediaList.isEmpty()) return false;
            if (!invokePrepareSendingMedia(account, mediaList, peer, replyToTopMsg, monoForumPeer, forceDocument, true, notify, scheduleDate, scheduleRepeat)) {
                return false;
            }
            if (!leftoverMsgs.isEmpty() && smh != null) {
                for (Object leftover : leftoverMsgs) {
                    sendSingleCopy(smh, account, leftover, peer, forwardFromMyName, hideCaption,
                            notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                            false, allowFallbackPhotoSize, attrConfig);
                }
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static int classifyLocalMediaKind(String fileName, String mediaSummary) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return LOCAL_MEDIA_NONE;
        }
        String lower = fileName.trim().toLowerCase(java.util.Locale.US);
        int dot = lower.lastIndexOf('.');
        String ext = dot >= 0 ? lower.substring(dot) : "";
        if (".jpg".equals(ext) || ".jpeg".equals(ext) || ".png".equals(ext) || ".bmp".equals(ext)) {
            return LOCAL_MEDIA_PHOTO;
        }
        if (".mp4".equals(ext) || ".m4v".equals(ext) || ".webm".equals(ext)
                || ".mkv".equals(ext) || ".mov".equals(ext)) {
            return LOCAL_MEDIA_VIDEO;
        }
        if (".ogg".equals(ext) || ".oga".equals(ext) || ".opus".equals(ext)) {
            return LOCAL_MEDIA_VOICE;
        }
        if (ext.isEmpty()) {
            String summary = mediaSummary != null ? mediaSummary.toLowerCase(java.util.Locale.US) : "";
            if (summary.contains("photo")) return LOCAL_MEDIA_PHOTO;
            if (summary.contains("video")) return LOCAL_MEDIA_VIDEO;
            if (summary.contains("voice")) return LOCAL_MEDIA_VOICE;
        }
        return LOCAL_MEDIA_DOCUMENT;
    }

    static boolean sendLocalContentToPeer(
            Object smh,
            int account,
            long targetPeer,
            File mediaFile,
            String text,
            String mediaSummary,
            boolean notify) {
        if (targetPeer == 0L) return false;
        String cleanText = text != null ? text.trim() : "";
        String caption = cleanText.isEmpty() ? null : cleanText;
        if (mediaFile == null || !mediaFile.isFile() || mediaFile.length() <= 0L) {
            if (cleanText.isEmpty()) return false;
            return sendTextParams(smh, cleanText, targetPeer, null, 0L, null, null, notify, 0, 0);
        }
        String mime = VaultMediaStore.guessMimeType(mediaFile.getName());
        int kind = classifyLocalMediaKind(mediaFile.getName(), mediaSummary);
        switch (kind) {
            case LOCAL_MEDIA_PHOTO:
                if (sendPhotoFile(account, mediaFile, targetPeer, null, 0L, caption, null, notify, 0, 0)) {
                    return true;
                }
                if (sendSingleFileAsMedia(account, mediaFile, false, false, targetPeer, null, 0L, caption, null, notify, 0, 0)) {
                    return true;
                }
                return sendDocumentFile(account, mediaFile, mime, targetPeer, null, caption, notify);
            case LOCAL_MEDIA_VIDEO:
                if (sendSingleFileAsMedia(account, mediaFile, true, false, targetPeer, null, 0L, caption, null, notify, 0, 0)) {
                    return true;
                }
                return sendDocumentFile(account, mediaFile, mime, targetPeer, null, caption, notify);
            case LOCAL_MEDIA_VOICE:
                if (smh != null && sendVoiceFileAsCopy(smh, null, mediaFile, targetPeer, null, 0L, caption, null, notify, 0, 0)) {
                    return true;
                }
                return sendDocumentFile(account, mediaFile, mime, targetPeer, null, caption, notify);
            case LOCAL_MEDIA_DOCUMENT:
            default:
                if (sendDocumentFile(account, mediaFile, mime, targetPeer, null, caption, notify)) {
                    return true;
                }
                return sendSingleDocumentAsMedia(account, mediaFile, targetPeer, null, 0L, caption, null, notify, 0, 0);
        }
    }

    private static boolean sendSingleDocumentAsMedia(int account, File file, long peer, Object replyToTopMsg, long monoForumPeer,
                                                     String caption, ArrayList<Object> entities,
                                                     boolean notify, int scheduleDate, int scheduleRepeat) {
        return sendSingleFileAsMedia(account, file, false, true, peer, replyToTopMsg, monoForumPeer, caption, entities, notify, scheduleDate, scheduleRepeat);
    }

    private static boolean sendSingleFileAsMedia(int account, File file, boolean isVideo, boolean forceDocument,
                                                 long peer, Object replyToTopMsg, long monoForumPeer,
                                                 String caption, ArrayList<Object> entities,
                                                 boolean notify, int scheduleDate, int scheduleRepeat) {
        try {
            Class<?> smiClass = ClassLoad.getClass(ClassNames.SENDING_MEDIA_INFO, Utils.classLoader, false);
            if (smiClass == null) return false;
            Object smi = buildSendingMediaInfo(smiClass, file, isVideo, caption, entities);
            if (smi == null) return false;
            ArrayList<Object> mediaList = new ArrayList<>(1);
            mediaList.add(smi);
            return invokePrepareSendingMedia(account, mediaList, peer, replyToTopMsg, monoForumPeer, forceDocument, false, notify, scheduleDate, scheduleRepeat);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean sendTextParams(Object smh, String text, long peer, Object replyToTopMsg, long monoForumPeer,
                                          Object webPage, ArrayList<Object> entities,
                                          boolean notify, int scheduleDate, int scheduleRepeat) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return false;
        String ofText = Obfuscate.getMethodName("SendMessageParams", "ofText");
        if (ofText == null || "ofText".equals(ofText)) ofText = "of";

        Method best = findStaticParamsFactory(paramsCls, ofText, pt ->
                pt.length >= 12 && pt.length <= 16 && pt[0] == String.class && pt[1] == long.class);
        if (best == null) return false;

        Class<?>[] pt = best.getParameterTypes();
        Object[] args = new Object[pt.length];
        int msgObjIdx = 0;
        int boolIdx = 0;
        int intIdx = 0;
        args[0] = text;
        args[1] = peer;
        for (int i = 2; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == boolean.class) {
                if (boolIdx == 0) args[i] = webPage != null;
                else if (boolIdx == 1) args[i] = notify;
                else args[i] = Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (t == long.class) {
                args[i] = 0L;
            } else if (t == ArrayList.class) {
                args[i] = entities;
            } else if (webPage != null && t.isInstance(webPage)) {
                args[i] = webPage;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        Object params = null;
        try {
            best.setAccessible(true);
            params = best.invoke(null, args);
        } catch (Throwable ignored) {}
        return invokeSendMessageParams(smh, params, monoForumPeer);
    }

    private static boolean sendMediaParams(Object smh, Object media, long peer, Object replyToTopMsg, long monoForumPeer,
                                           boolean notify, int scheduleDate) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return false;
        String ofMedia = Obfuscate.getMethodName("SendMessageParams", "ofMedia");
        if (ofMedia == null || "ofMedia".equals(ofMedia)) ofMedia = "of";

        Method best = findStaticParamsFactory(paramsCls, ofMedia, pt ->
                pt.length >= 8 && pt.length <= 10 && pt[0].isInstance(media) && pt[1] == long.class);
        if (best == null) return false;

        Class<?>[] pt = best.getParameterTypes();
        Object[] args = new Object[pt.length];
        args[0] = media;
        args[1] = peer;
        int boolIdx = 0;
        int intIdx = 0;
        int msgObjIdx = 0;
        for (int i = 2; i < pt.length; i++) {
            if (pt[i] == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (pt[i] == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : 0;
                intIdx++;
            } else if (pt[i] == long.class) {
                args[i] = 0L;
            } else if (isMessageObjectParam(pt[i], replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        Object params = null;
        try {
            best.setAccessible(true);
            params = best.invoke(null, args);
        } catch (Throwable ignored) {}
        return invokeSendMessageParams(smh, params, monoForumPeer);
    }

    private static boolean sendContactParams(Object smh, Object media, String phone, long peer,
                                             Object replyToTopMsg, long monoForumPeer, boolean notify, int scheduleDate, int scheduleRepeat) {
        try {
            Object user = ClassLoad.newTlInstance(ClassNames.TLRPC_TL_USER_CONTACT_OLD2);
            if (user == null) {
                Class<?> userOldCls = ReflectHelper.findClassIfExists(ClassNames.TLRPC_TL_USER_CONTACT_OLD2, Utils.classLoader);
                if (userOldCls == null) return false;
                user = newNoArgInstance(userOldCls);
                if (user == null) return false;
            }
            MappedReflect.setObject(user, "TLRPC$User", "phone", phone);
            MappedReflect.setObject(user, "TLRPC$User", "first_name", MappedReflect.getString(media, "TLRPC$MessageMedia", "first_name"));
            MappedReflect.setObject(user, "TLRPC$User", "last_name", MappedReflect.getString(media, "TLRPC$MessageMedia", "last_name"));
            MappedReflect.setLong(user, "TLRPC$User", "id", MappedReflect.getLong(media, "TLRPC$MessageMedia", "user_id", 0L));

            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            if (paramsCls == null) return false;
            String ofUser = Obfuscate.getMethodName("SendMessageParams", "ofUser");
            if (ofUser == null || "ofUser".equals(ofUser)) ofUser = "of";

            final Object contactUser = user;
            Method best = findStaticParamsFactory(paramsCls, ofUser, pt ->
                    pt.length >= 8 && pt.length <= 10 && pt[0].isInstance(contactUser) && pt[1] == long.class);
            if (best == null) return false;

            Class<?>[] pt = best.getParameterTypes();
            Object[] args = new Object[pt.length];
            args[0] = contactUser;
            args[1] = peer;
            int boolIdx = 0;
            int intIdx = 0;
            int msgObjIdx = 0;
            for (int i = 2; i < pt.length; i++) {
                if (pt[i] == boolean.class) {
                    args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                    boolIdx++;
                } else if (pt[i] == int.class) {
                    args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                    intIdx++;
                } else if (pt[i] == long.class) {
                    args[i] = 0L;
                } else if (isMessageObjectParam(pt[i], replyToTopMsg)) {
                    if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                    msgObjIdx++;
                }
            }
            best.setAccessible(true);
            Object params = best.invoke(null, args);
            return invokeSendMessageParams(smh, params, monoForumPeer);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Object buildExistingPhotoParams(
            Object photo, File localFile, long peer, Object replyToTopMsg,
            String caption, ArrayList<Object> entities, boolean notify,
            int scheduleDate, int scheduleRepeat, Object parentObj) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return null;

        Method best = null;
        for (Method m : paramsCls.getDeclaredMethods()) {
            Class<?>[] pt = m.getParameterTypes();
            if (!Modifier.isStatic(m.getModifiers()) || !paramsCls.isAssignableFrom(m.getReturnType())) continue;
            if (pt.length < 25 || pt[0] != String.class || pt[1] != String.class) continue;
            for (Class<?> t : pt) {
                if (t.isInstance(photo)) {
                    if (best == null || pt.length > best.getParameterTypes().length) {
                        best = m;
                    }
                    break;
                }
            }
        }
        if (best == null) return null;

        String localPath = (localFile != null && localFile.exists()) ? localFile.getAbsolutePath() : null;
        Object[] args = buildExistingPhotoArgs(best.getParameterTypes(), photo, peer, replyToTopMsg,
                caption, localPath, entities, parentObj, notify, scheduleDate, scheduleRepeat);
        try {
            best.setAccessible(true);
            return best.invoke(null, args);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static Object[] buildExistingPhotoArgs(
            Class<?>[] pt, Object photo, long peer, Object replyToTopMsg,
            String caption, String localPath, ArrayList<Object> entities,
            Object parentObj, boolean notify, int scheduleDate, int scheduleRepeat) {
        Object[] args = new Object[pt.length];
        int totalBools = 0;
        for (Class<?> t : pt) {
            if (t == boolean.class) totalBools++;
        }
        int notifyBoolIdx = (totalBools > 4) ? (totalBools - 3) : 1;

        int strIdx = 0;
        int boolIdx = 0;
        int intIdx = 0;
        int longIdx = 0;
        int listIdx = 0;
        int msgObjIdx = 0;
        for (int i = 0; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == String.class) {
                if (strIdx == 1) args[i] = caption;
                else if (strIdx == 2) args[i] = localPath;
                strIdx++;
            } else if (photo != null && t != Object.class && t.isInstance(photo) && args[i] == null && i > 1 && i < 10) {
                args[i] = photo;
            } else if (t == long.class) {
                args[i] = (longIdx == 0) ? peer : 0L;
                longIdx++;
            } else if (t == boolean.class) {
                args[i] = (boolIdx == notifyBoolIdx) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (t == ArrayList.class) {
                args[i] = (listIdx == 0) ? entities : null;
                listIdx++;
            } else if (t == Object.class) {
                args[i] = parentObj;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        return args;
    }

    private static boolean sendExistingPhotoParams(
            Object smh, Object photo, File localFile, long peer, Object replyToTopMsg, long monoForumPeer,
            String caption, ArrayList<Object> entities, boolean notify,
            int scheduleDate, int scheduleRepeat, Object parentObj) {
        Object params = buildExistingPhotoParams(photo, localFile, peer, replyToTopMsg,
                caption, entities, notify, scheduleDate, scheduleRepeat, parentObj);
        return params != null && invokeSendMessageParams(smh, params, monoForumPeer);
    }

    private static Object buildExistingDocumentParams(
            Object document, File localFile, long peer, Object replyToTopMsg,
            String caption, ArrayList<Object> entities, boolean notify,
            int scheduleDate, int scheduleRepeat, Object parentObj) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return null;
        String ofDoc = Obfuscate.getMethodName("SendMessageParams", "ofDocument");
        if (ofDoc == null || "ofDocument".equals(ofDoc)) ofDoc = "of";

        Method best = findStaticParamsFactory(paramsCls, ofDoc, pt ->
                pt.length >= 15 && pt[0].isInstance(document));
        if (best == null) return null;

        String localPath = (localFile != null && localFile.exists()) ? localFile.getAbsolutePath() : null;
        Object[] args = buildExistingDocumentArgs(best.getParameterTypes(), document, peer, replyToTopMsg,
                caption, localPath, entities, parentObj, notify, scheduleDate, scheduleRepeat);
        try {
            best.setAccessible(true);
            return best.invoke(null, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Object[] buildExistingDocumentArgs(
            Class<?>[] pt, Object document, long peer, Object replyToTopMsg,
            String caption, String localPath, ArrayList<Object> entities,
            Object parentObj, boolean notify, int scheduleDate, int scheduleRepeat) {
        Object[] args = new Object[pt.length];
        args[0] = document;
        int strIdx = 0;
        int intIdx = 0;
        int boolIdx = 0;
        int longIdx = 0;
        int listIdx = 0;
        int msgObjIdx = 0;
        for (int i = 1; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == long.class) {
                args[i] = (longIdx == 0) ? peer : 0L;
                longIdx++;
            } else if (t == String.class) {
                if (strIdx == 0) args[i] = localPath;
                else if (strIdx == 1) args[i] = caption;
                strIdx++;
            } else if (t == ArrayList.class) {
                args[i] = (listIdx == 0) ? entities : null;
                listIdx++;
            } else if (t == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (t == Object.class) {
                args[i] = parentObj;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        return args;
    }

    private static boolean sendExistingDocumentParams(
            Object smh, Object document, File localFile, long peer, Object replyToTopMsg, long monoForumPeer,
            String caption, ArrayList<Object> entities, boolean notify,
            int scheduleDate, int scheduleRepeat, Object parentObj) {
        Object params = buildExistingDocumentParams(document, localFile, peer, replyToTopMsg,
                caption, entities, notify, scheduleDate, scheduleRepeat, parentObj);
        return params != null && invokeSendMessageParams(smh, params, monoForumPeer);
    }

    private static boolean sendVoiceFileAsCopy(
            Object smh, Object origDocument, File localFile, long peer, Object replyToTopMsg, long monoForumPeer,
            String caption, ArrayList<Object> entities, boolean notify, int scheduleDate, int scheduleRepeat) {
        if (smh == null || localFile == null || !localFile.isFile()) return false;
        try {
            Class<?> tlDocCls = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT, Utils.classLoader, false);
            Class<?> attrCls = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, Utils.classLoader, false);
            if (tlDocCls == null || attrCls == null) return false;

            Object freshDoc = ClassLoad.instantiateTlClass(tlDocCls, Obfuscate.getTlDiscriminator(ClassNames.TLRPC_TL_DOCUMENT));
            if (freshDoc == null) freshDoc = newNoArgInstance(tlDocCls);
            Object freshAttr = ClassLoad.instantiateTlClass(attrCls, Obfuscate.getTlDiscriminator(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO));
            if (freshAttr == null) freshAttr = newNoArgInstance(attrCls);
            if (freshDoc == null || freshAttr == null) return false;

            Object origAttr = ForwardAsCopyMediaResolver.findDocumentAttribute(
                    origDocument, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "AttributeAudio");
            byte[] waveform = null;
            if (origAttr != null) {
                Object waveObj = MappedReflect.getObject(origAttr, "TLRPC$DocumentAttribute", "waveform");
                if (waveObj instanceof byte[]) {
                    waveform = (byte[]) waveObj;
                }
            }
            double durationSec = readAttrDurationSeconds(origAttr, localFile);

            MappedReflect.setBoolean(freshAttr, "TLRPC$DocumentAttribute", "voice", true);
            int attrFlags = 1024 | (waveform != null && waveform.length > 0 ? 4 : 0);
            MappedReflect.setInt(freshAttr, "TLRPC$DocumentAttribute", "flags", attrFlags);
            applyDurationToDocumentAttr(freshAttr, durationSec);
            if (waveform != null && waveform.length > 0) {
                MappedReflect.setObject(freshAttr, "TLRPC$DocumentAttribute", "waveform", waveform.clone());
            }

            populateCopiedDocument(freshDoc, origDocument, localFile, "audio/ogg", freshAttr);

            Object params = buildExistingDocumentParams(
                    freshDoc, localFile, peer, replyToTopMsg, caption, entities, notify, scheduleDate, scheduleRepeat, null);
            return params != null && invokeSendMessageParams(smh, params, monoForumPeer);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean sendRoundVideoFileAsCopy(
            Object smh, Object origDocument, File localFile, long peer, Object replyToTopMsg, long monoForumPeer,
            String caption, ArrayList<Object> entities, boolean notify, int scheduleDate, int scheduleRepeat) {
        if (smh == null || localFile == null || !localFile.isFile()) return false;
        try {
            Class<?> tlDocCls = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT, Utils.classLoader, false);
            Class<?> attrCls = ClassLoad.getClass(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, Utils.classLoader, false);
            if (tlDocCls == null || attrCls == null) return false;

            Object freshDoc = ClassLoad.instantiateTlClass(tlDocCls, Obfuscate.getTlDiscriminator(ClassNames.TLRPC_TL_DOCUMENT));
            if (freshDoc == null) freshDoc = newNoArgInstance(tlDocCls);
            Object freshAttr = ClassLoad.instantiateTlClass(attrCls, Obfuscate.getTlDiscriminator(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO));
            if (freshAttr == null) freshAttr = newNoArgInstance(attrCls);
            if (freshDoc == null || freshAttr == null) return false;

            Object origAttr = ForwardAsCopyMediaResolver.findDocumentAttribute(
                    origDocument, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "AttributeVideo");
            double durationSec = readAttrDurationSeconds(origAttr, localFile);

            MappedReflect.setBoolean(freshAttr, "TLRPC$DocumentAttribute", "round_message", true);
            MappedReflect.setInt(freshAttr, "TLRPC$DocumentAttribute", "flags", 1 | 2);
            Field durField = applyDurationToDocumentAttr(freshAttr, durationSec);

            try {
                if (origAttr != null && origAttr.getClass() == freshAttr.getClass()) {
                    Field flagsField = MappedReflect.resolveField(freshAttr.getClass(), "TLRPC$DocumentAttribute", "flags");
                    for (Class<?> c = freshAttr.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                        for (Field fld : c.getDeclaredFields()) {
                            int mod = fld.getModifiers();
                            if (Modifier.isStatic(mod) || Modifier.isFinal(mod) || fld.getType() != int.class) continue;
                            if (fld.equals(flagsField) || fld.equals(durField)) continue;
                            fld.setAccessible(true);
                            int v = fld.getInt(origAttr);
                            if (v > 0) {
                                fld.setInt(freshAttr, v);
                            }
                        }
                    }
                }
                Field wField = ReflectHelper.findFieldIfExists(freshAttr.getClass(), "w");
                Field hField = ReflectHelper.findFieldIfExists(freshAttr.getClass(), "h");
                if (wField != null && wField.getType() == int.class && wField.getInt(freshAttr) <= 0) {
                    wField.setInt(freshAttr, 384);
                }
                if (hField != null && hField.getType() == int.class && hField.getInt(freshAttr) <= 0) {
                    hField.setInt(freshAttr, 384);
                }
            } catch (Throwable ignored) {}

            populateCopiedDocument(freshDoc, origDocument, localFile, "video/mp4", freshAttr);

            Object params = buildExistingDocumentParams(
                    freshDoc, localFile, peer, replyToTopMsg, caption, entities, notify, scheduleDate, scheduleRepeat, null);
            return params != null && invokeSendMessageParams(smh, params, monoForumPeer);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static double readAttrDurationSeconds(Object origAttr, File localFile) {
        double durationSec = 0.0;
        if (origAttr != null) {
            Object durObj = MappedReflect.getObject(origAttr, "TLRPC$DocumentAttribute", "duration");
            if (durObj instanceof Number) {
                durationSec = ((Number) durObj).doubleValue();
            }
        }
        if (durationSec <= 0.0) {
            durationSec = probeAudioDurationSeconds(localFile);
        }
        return durationSec > 0.0 ? durationSec : 1.0;
    }

    private static Field applyDurationToDocumentAttr(Object attr, double durationSec) throws IllegalAccessException {
        Field durField = MappedReflect.resolveField(attr.getClass(), "TLRPC$DocumentAttribute", "duration");
        if (durField != null) {
            durField.setAccessible(true);
            Class<?> dt = durField.getType();
            if (dt == double.class || dt == Double.class) {
                durField.set(attr, durationSec);
            } else if (dt == float.class || dt == Float.class) {
                durField.set(attr, (float) durationSec);
            } else if (dt == int.class || dt == Integer.class) {
                durField.set(attr, (int) Math.max(1L, Math.round(durationSec)));
            }
        }
        return durField;
    }

    private static void populateCopiedDocument(
            Object freshDoc, Object origDocument, File localFile, String fallbackMime, Object freshAttr) {
        MappedReflect.setLong(freshDoc, "TLRPC$Document", "id", 0L);
        MappedReflect.setLong(freshDoc, "TLRPC$Document", "access_hash", 0L);
        MappedReflect.setInt(freshDoc, "TLRPC$Document", "dc_id", 0);
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "file_reference", new byte[0]);
        MappedReflect.setInt(freshDoc, "TLRPC$Document", "date", (int) (System.currentTimeMillis() / 1000L));
        MappedReflect.setLong(freshDoc, "TLRPC$Document", "size", localFile.length());
        String origMime = origDocument != null
                ? MappedReflect.getString(origDocument, "TLRPC$Document", "mime_type")
                : null;
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "mime_type",
                (origMime != null && !origMime.isEmpty()) ? origMime : fallbackMime);
        ArrayList<Object> attrs = new ArrayList<>(1);
        attrs.add(freshAttr);
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "attributes", attrs);
        MappedReflect.setObject(freshDoc, "TLRPC$Document", "thumbs", new ArrayList<>());
    }

    private static double probeAudioDurationSeconds(File localFile) {
        if (localFile == null || !localFile.isFile()) return 0.0;
        MediaMetadataRetriever mmr = null;
        try {
            mmr = new MediaMetadataRetriever();
            mmr.setDataSource(localFile.getAbsolutePath());
            String durMsStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durMsStr != null && !durMsStr.isEmpty()) {
                long ms = Long.parseLong(durMsStr.trim());
                if (ms > 0L) {
                    return ms / 1000.0;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (mmr != null) {
                try {
                    mmr.release();
                } catch (Throwable ignored) {}
            }
        }
        return 0.0;
    }

    private static boolean sendStickerDocument(Object smh, Object document, long peer,
                                               Object replyToTopMsg, long monoForumPeer, boolean notify, int scheduleDate, int scheduleRepeat) {
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (paramsCls == null) return false;
        String ofDoc = Obfuscate.getMethodName("SendMessageParams", "ofDocument");
        if (ofDoc == null || "ofDocument".equals(ofDoc)) ofDoc = "of";

        Method best = findStaticParamsFactory(paramsCls, ofDoc, pt ->
                pt.length >= 15 && pt[0].isInstance(document));
        if (best == null) return false;

        Class<?>[] pt = best.getParameterTypes();
        Object[] args = new Object[pt.length];
        args[0] = document;
        int intIdx = 0;
        int boolIdx = 0;
        int longIdx = 0;
        int msgObjIdx = 0;
        for (int i = 1; i < pt.length; i++) {
            if (pt[i] == long.class) {
                args[i] = (longIdx == 0) ? peer : 0L;
                longIdx++;
            } else if (pt[i] == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (pt[i] == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (isMessageObjectParam(pt[i], replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        Object params = null;
        try {
            best.setAccessible(true);
            params = best.invoke(null, args);
        } catch (Throwable ignored) {}
        return invokeSendMessageParams(smh, params, monoForumPeer);
    }

    private interface ParamTypePredicate {
        boolean test(Class<?>[] paramTypes);
    }

    private static Method findStaticParamsFactory(
            Class<?> paramsCls, String preferredName, ParamTypePredicate predicate) {
        Method preferredBest = null;
        Method fallbackBest = null;
        for (Method m : paramsCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !paramsCls.isAssignableFrom(m.getReturnType())
                    || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (!predicate.test(pt)) continue;
            if (preferredName != null && m.getName().equals(preferredName)) {
                if (preferredBest == null || pt.length > preferredBest.getParameterTypes().length) {
                    preferredBest = m;
                }
            } else if (fallbackBest == null || pt.length > fallbackBest.getParameterTypes().length) {
                fallbackBest = m;
            }
        }
        return preferredBest != null ? preferredBest : fallbackBest;
    }

    private static boolean invokeSendMessageParams(Object smh, Object params, long monoForumPeer) {
        if (smh == null || params == null) return false;
        applyMonoForumPeer(params, monoForumPeer);
        String sendParamsName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageParams");
        if (sendParamsName == null || "sendMessageParams".equals(sendParamsName)) sendParamsName = "sendMessage";
        try {
            ConfirmSendingHooks.markBypass(params);
            Method m = resolveSendMessageParamsMethod(smh.getClass(), sendParamsName, params.getClass());
            if (m != null) {
                m.setAccessible(true);
                m.invoke(smh, params);
                return true;
            }
            ReflectHelper.callMethod(smh, sendParamsName, params);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Method resolveSendMessageParamsMethod(Class<?> smhClass, String preferredName, Class<?> paramsCls) {
        Method byName = ReflectHelper.findMethodExactIfExists(smhClass, preferredName, paramsCls);
        if (byName != null && !Modifier.isStatic(byName.getModifiers())) {
            return byName;
        }
        if (!"sendMessage".equals(preferredName)) {
            Method raw = ReflectHelper.findMethodExactIfExists(smhClass, "sendMessage", paramsCls);
            if (raw != null && !Modifier.isStatic(raw.getModifiers())) {
                return raw;
            }
        }
        Method unique = null;
        for (Method m : smhClass.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                    || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 1 && pt[0].isAssignableFrom(paramsCls)) {
                if (unique != null) return null;
                unique = m;
            }
        }
        return unique;
    }

    private static boolean sendPhotoFile(int account, File file, long peer, Object replyToTopMsg, long monoForumPeer,
                                         String caption, ArrayList<Object> entities,
                                         boolean notify, int scheduleDate, int scheduleRepeat) {
        Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Object accInst = getAccountInstance(account);
        if (smhClass == null || accInst == null) return false;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "prepareSendingPhoto");
        if (methodName == null || "prepareSendingPhoto".equals(methodName)) methodName = "prepareSendingPhoto";

        Method best = findStaticHelperMethod(smhClass, methodName, pt ->
                pt.length >= 18 && pt[0].isInstance(accInst)
                        && pt[1] == String.class && pt[3] == Uri.class && pt[4] == long.class);
        if (best == null) return false;

        Object[] args = buildPrepareSendingPhotoArgs(
                best.getParameterTypes(), accInst, file.getAbsolutePath(), peer,
                replyToTopMsg, monoForumPeer, caption, entities, notify, scheduleDate, scheduleRepeat);
        try {
            best.setAccessible(true);
            best.invoke(null, args);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static Object[] buildPrepareSendingPhotoArgs(
            Class<?>[] pt,
            Object accInst,
            String absPath,
            long peer,
            Object replyToTopMsg,
            long monoForumPeer,
            String caption,
            ArrayList<Object> entities,
            boolean notify,
            int scheduleDate,
            int scheduleRepeat) {
        Object[] args = new Object[pt.length];
        args[0] = accInst;
        args[1] = absPath;
        if (pt.length > 2 && pt[2] == String.class) {
            args[2] = absPath;
        }
        int totalIntsAfter2 = 0;
        for (int i = 2; i < pt.length; i++) {
            if (pt[i] == int.class) totalIntsAfter2++;
        }
        int boolIdx = 0;
        int intIdx = 0;
        int listIdx = 0;
        int longIdx = 0;
        int msgObjIdx = 0;
        for (int i = 2; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (i == 2 && t == String.class) {
                continue;
            }
            if (t == long.class) {
                args[i] = (longIdx == 0) ? peer : (longIdx == 3 ? monoForumPeer : 0L);
                longIdx++;
            } else if (t == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                if (intIdx == 1) {
                    args[i] = scheduleDate;
                } else if (intIdx == 2 && totalIntsAfter2 >= 3) {
                    args[i] = scheduleRepeat;
                } else {
                    args[i] = 0;
                }
                intIdx++;
            } else if (t == CharSequence.class) {
                args[i] = caption;
            } else if (t == ArrayList.class) {
                args[i] = (listIdx == 0) ? entities : null;
                listIdx++;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        return args;
    }

    private static boolean sendDocumentFile(int account, File file, String mime, long peer, Object replyToTopMsg,
                                            String caption, boolean notify) {
        Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Object accInst = getAccountInstance(account);
        if (smhClass == null || accInst == null) return false;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "prepareSendingDocument");
        if (methodName == null || "prepareSendingDocument".equals(methodName)) methodName = "prepareSendingDocument";

        Method best = findStaticHelperMethod(smhClass, methodName, pt ->
                pt.length >= 12 && pt[0].isInstance(accInst)
                        && pt[1] == String.class && pt[2] == String.class && pt[3] == Uri.class
                        && pt[4] == String.class && pt[5] == String.class && pt[6] == long.class);
        if (best == null) return false;

        Class<?>[] pt = best.getParameterTypes();
        Object[] args = new Object[pt.length];
        args[0] = accInst;
        args[1] = file.getAbsolutePath();
        args[2] = file.getAbsolutePath();
        args[4] = caption;
        args[5] = mime;
        args[6] = peer;
        int boolIdx = 0;
        int msgObjIdx = 0;
        for (int i = 7; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == boolean.class) {
                args[i] = (boolIdx == 0) ? notify : Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = 0;
            } else if (t == long.class) {
                args[i] = 0L;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        try {
            best.setAccessible(true);
            best.invoke(null, args);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean invokePrepareSendingMedia(int account, ArrayList<Object> mediaList, long peer,
                                                     Object replyToTopMsg, long monoForumPeer, boolean forceDocument,
                                                     boolean groupMedia, boolean notify,
                                                     int scheduleDate, int scheduleRepeat) {
        Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
        Object accInst = getAccountInstance(account);
        if (smhClass == null || accInst == null) return false;

        String methodName = Obfuscate.getMethodName("SendMessagesHelper", "prepareSendingMedia");
        if (methodName == null || "prepareSendingMedia".equals(methodName)) methodName = "prepareSendingMedia";

        Method best = findStaticHelperMethod(smhClass, methodName, pt ->
                pt.length >= 18 && pt[0].isInstance(accInst)
                        && pt[1] == ArrayList.class && pt[2] == long.class);
        if (best == null) return false;

        Class<?>[] pt = best.getParameterTypes();
        Object[] args = new Object[pt.length];
        args[0] = accInst;
        args[1] = mediaList;
        args[2] = peer;
        int boolIdx = 0;
        int intIdx = 0;
        int longIdx = 0;
        int msgObjIdx = 0;
        for (int i = 3; i < pt.length; i++) {
            Class<?> t = pt[i];
            if (t == long.class) {
                args[i] = (longIdx == 2) ? monoForumPeer : 0L;
                longIdx++;
            } else if (t == boolean.class) {
                if (boolIdx == 0) args[i] = forceDocument;
                else if (boolIdx == 1) args[i] = groupMedia;
                else if (boolIdx == 2) args[i] = notify;
                else args[i] = Boolean.FALSE;
                boolIdx++;
            } else if (t == int.class) {
                args[i] = (intIdx == 0) ? scheduleDate : (intIdx == 1 ? scheduleRepeat : 0);
                intIdx++;
            } else if (isMessageObjectParam(t, replyToTopMsg)) {
                if (shouldAssignTopicReply(msgObjIdx)) args[i] = replyToTopMsg;
                msgObjIdx++;
            }
        }
        try {
            best.setAccessible(true);
            best.invoke(null, args);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Method findStaticHelperMethod(
            Class<?> smhClass, String preferredName, ParamTypePredicate predicate) {
        Method preferredBest = null;
        Method fallbackBest = null;
        for (Method m : smhClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class
                    || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (!predicate.test(pt)) continue;
            if (preferredName != null && m.getName().equals(preferredName)) {
                if (preferredBest == null || pt.length > preferredBest.getParameterTypes().length) {
                    preferredBest = m;
                }
            } else if (fallbackBest == null || pt.length > fallbackBest.getParameterTypes().length) {
                fallbackBest = m;
            }
        }
        return preferredBest != null ? preferredBest : fallbackBest;
    }

    private static boolean isMessageObjectParam(Class<?> t, Object replyToTopMsg) {
        Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (moCls != null && t == moCls) return true;
        if (t.getName().contains("MessageObject")) return true;
        return replyToTopMsg != null && t.isInstance(replyToTopMsg);
    }

    private static Object getAccountInstance(int account) {
        Class<?> accCls = ClassLoad.getClass(ClassNames.ACCOUNT_INSTANCE, Utils.classLoader, false);
        if (accCls == null) return null;
        String getInst = Obfuscate.getMethodName("AccountInstance", "getInstance");
        if (getInst == null || "getInstance".equals(getInst)) getInst = "getInstance";
        try {
            return ReflectHelper.callStaticMethod(accCls, getInst, account);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Object buildSendingMediaInfo(
            Class<?> smiClass, File file, boolean isVideo, String caption, ArrayList<Object> entities) {
        if (smiClass == null || file == null) return null;
        Object smi = newNoArgInstance(smiClass);
        if (smi == null) return null;
        String absPath = file.getAbsolutePath();
        if (!MappedReflect.setObject(smi, "SendingMediaInfo", "path", absPath)) {
            return null;
        }
        MappedReflect.setObject(smi, "SendingMediaInfo", "originalPath", absPath);
        MappedReflect.setBoolean(smi, "SendingMediaInfo", "isVideo", isVideo);
        if (isVideo) {
            File thumb = MainThread.isMainThread()
                    ? getCachedVideoThumbnail(file)
                    : ensureVideoThumbnail(file);
            if (thumb != null) {
                MappedReflect.setObject(smi, "SendingMediaInfo", "thumbPath", thumb.getAbsolutePath());
            }
        }
        if (!ForwardAsCopyAttribution.isEmptyStr(caption)) {
            MappedReflect.setObject(smi, "SendingMediaInfo", "caption", caption);
        }
        if (entities != null && !entities.isEmpty()) {
            MappedReflect.setObject(smi, "SendingMediaInfo", "entities", entities);
        }
        return smi;
    }

    static File getCachedVideoThumbnail(File videoFile) {
        if (videoFile == null || !videoFile.isFile()) return null;
        Context appCtx = HostApplicationContext.getApplicationContext();
        File dir = appCtx != null && appCtx.getCacheDir() != null
                ? appCtx.getCacheDir()
                : videoFile.getParentFile();
        if (dir == null) return null;
        String key = Integer.toHexString(videoFile.getAbsolutePath().hashCode()) + "_" + videoFile.lastModified();
        File outFile = new File(dir, "tv_vid_thumb_" + key + ".jpg");
        return (outFile.isFile() && outFile.length() > 0L) ? outFile : null;
    }

    static boolean hasUncachedVideoThumbnail(
            List<Object> bucket, int account, boolean allowServerMediaRef, boolean allowFallbackPhotoSize) {
        if (bucket == null || bucket.isEmpty()) return false;
        if (allowServerMediaRef && bucket.size() == 1 && canUseServerMediaRef(bucket.get(0))) return false;
        if (allowServerMediaRef && bucket.size() > 1 && canUseServerRefAlbum(bucket)) return false;
        for (Object msgObj : bucket) {
            File vid = resolveLocalVideoFileForThumb(msgObj, account, allowFallbackPhotoSize);
            if (vid != null && getCachedVideoThumbnail(vid) == null) {
                return true;
            }
        }
        return false;
    }

    static void prewarmVideoThumbnailsForBucket(
            List<Object> bucket, int account, boolean allowServerMediaRef, boolean allowFallbackPhotoSize) {
        if (bucket == null || bucket.isEmpty()) return;
        for (Object msgObj : bucket) {
            File vid = resolveLocalVideoFileForThumb(msgObj, account, allowFallbackPhotoSize);
            if (vid != null && getCachedVideoThumbnail(vid) == null) {
                ensureVideoThumbnail(vid);
            }
        }
    }

    static void prewarmAndPost(Runnable task) {
        THUMB_EXEC.execute(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                Logger.e(t);
            }
        });
    }

    private static File resolveLocalVideoFileForThumb(Object msgObj, int account, boolean allowFallbackPhotoSize) {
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

    /**
     * Generates or reuses a cached JPEG thumbnail for restricted video forwarding so
     * {@code SendMessagesHelper.prepareSendingMedia} keeps a playable video entry instead of falling back to a file.
     */
    static File ensureVideoThumbnail(File videoFile) {
        File cached = getCachedVideoThumbnail(videoFile);
        if (cached != null) return cached;
        if (videoFile == null || !videoFile.isFile()) return null;
        Context appCtx = HostApplicationContext.getApplicationContext();
        File dir = appCtx != null && appCtx.getCacheDir() != null
                ? appCtx.getCacheDir()
                : videoFile.getParentFile();
        if (dir == null) return null;
        String key = Integer.toHexString(videoFile.getAbsolutePath().hashCode()) + "_" + videoFile.lastModified();
        File outFile = new File(dir, "tv_vid_thumb_" + key + ".jpg");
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
                scaled = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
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
            if (scaled != null && scaled != frame && !scaled.isRecycled()) {
                scaled.recycle();
            }
            if (frame != null && !frame.isRecycled()) {
                frame.recycle();
            }
        }
        return null;
    }

    static Object newNoArgInstance(Class<?> cls) {
        if (cls == null) return null;
        try {
            Constructor<?> ctor = cls.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Throwable ignored) {
            // R8 removes SendingMediaInfo's no-arg constructor; fall back to super-ctor/Unsafe allocation.
            try {
                return ReflectHelper.allocateInstance(cls);
            } catch (Throwable t) {
                Logger.e(t);
                return null;
            }
        }
    }
}
