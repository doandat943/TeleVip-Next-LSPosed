package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Clean 4-tier copy-forward dispatch waterfall:
 * <ol>
 *   <li>Tier 1 (opt-in): {@link ForwardAsCopyServerFastPath} ({@code forwardMessages + editMessage})</li>
 *   <li>Tier 2 (default unrestricted): 1-step server-ref albums via {@code SendMessageParams}</li>
 *   <li>Tier 3 (restricted/deleted albums): local re-upload grouped albums (visual / audio / document)</li>
 *   <li>Tier 4: single-message copy (server-ref when allowed, otherwise local copy preserving spoiler &amp; filename)</li>
 * </ol>
 */
final class ForwardAsCopySender {

    static final int MAX_ALBUM_CHUNK_SIZE = 10;

    static final int ALBUM_ITEM_LEFTOVER = 0;
    static final int ALBUM_ITEM_VISUAL = 1;
    static final int ALBUM_ITEM_DOCUMENT = 2;
    static final int ALBUM_ITEM_AUDIO = 3;

    private ForwardAsCopySender() {}

    static int sendBucket(List<Object> bucket, ForwardOptions opts) {
        if (bucket == null || bucket.isEmpty() || opts == null) {
            return ForwardAsCopyHelper.RESULT_OK;
        }
        // Tier 1 (opt-in): 2-step server forward + edit (preserves HLS alt_documents & mixed albums)
        if (ForwardAsCopyServerFastPath.trySendBucket(bucket, opts)) {
            return ForwardAsCopyHelper.RESULT_OK;
        }
        // Tier 2 & 3: multi-item album pipelines (chunked to Telegram's 10-item album cap)
        if (bucket.size() > 1) {
            if (opts.allowServerMediaRef && sendServerRefAlbum(bucket, opts)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
            if (sendLocalMediaAlbum(bucket, opts)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
        }
        // Tier 4: single-item pipeline
        int status = ForwardAsCopyHelper.RESULT_OK;
        for (Object msgObj : bucket) {
            int r = sendSingleCopy(msgObj, opts);
            if (r == ForwardAsCopyHelper.RESULT_MISSING_MEDIA) {
                status = ForwardAsCopyHelper.RESULT_MISSING_MEDIA;
            } else if (r == ForwardAsCopyHelper.RESULT_SEND_FAILED && status == ForwardAsCopyHelper.RESULT_OK) {
                status = ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }
        }
        return status;
    }

    static boolean canUseServerRefAlbum(List<Object> bucket) {
        if (bucket == null || bucket.size() < 2) return false;
        Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
        if (ForwardSendBridge.resolveAlbumGroupingBinding(paramsCls) == null) return false;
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

    static boolean canUseServerMediaRef(Object msgObj) {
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

    static int chooseAlbumAttributionIndex(List<String> rawCaptions, boolean hideCaption) {
        return chooseAlbumAttributionIndex(rawCaptions, hideCaption, false);
    }

    /**
     * Selects the album item carrying the source attribution header.
     * Matches Telegram's UI rules: visual (photo/video) albums display a shared caption on the
     * first item (index 0), whereas document and audio albums display it on the last item
     * (index {@code size - 1}) unless another single item already owns the only caption.
     */
    static int chooseAlbumAttributionIndex(
            List<String> rawCaptions, boolean hideCaption, boolean captionOnLastByDefault) {
        if (rawCaptions == null || rawCaptions.isEmpty()) return 0;
        int defaultIdx = captionOnLastByDefault ? (rawCaptions.size() - 1) : 0;
        if (hideCaption) return defaultIdx;
        int matchIdx = -1;
        for (int i = 0; i < rawCaptions.size(); i++) {
            if (!ForwardAsCopyAttribution.isEmptyStr(rawCaptions.get(i))) {
                if (matchIdx >= 0) {
                    return defaultIdx;
                }
                matchIdx = i;
            }
        }
        return matchIdx >= 0 ? matchIdx : defaultIdx;
    }

    static int chooseAlbumAttributionForBucket(List<Object> bucket, boolean hideCaption) {
        return chooseAlbumAttributionForBucket(bucket, hideCaption, isDocumentOrAudioAlbum(bucket));
    }

    static int chooseAlbumAttributionForBucket(
            List<Object> bucket, boolean hideCaption, boolean captionOnLastByDefault) {
        if (bucket == null || bucket.isEmpty()) return 0;
        List<String> captions = new ArrayList<>(bucket.size());
        for (Object msgObj : bucket) {
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            String cap = owner != null ? MappedReflect.getString(owner, "TLRPC$Message", "message") : null;
            captions.add(cap);
        }
        return chooseAlbumAttributionIndex(captions, hideCaption, captionOnLastByDefault);
    }

    static boolean isDocumentOrAudioAlbum(List<Object> bucket) {
        if (bucket == null || bucket.size() < 2) return false;
        boolean hasAnyDoc = false;
        for (Object msgObj : bucket) {
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            Object media = owner != null ? MappedReflect.getObject(owner, "TLRPC$Message", "media") : null;
            if (media == null) return false;
            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) return false;
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (ForwardAsCopyMediaResolver.isEmptyDocument(doc)) return false;
            if (ForwardAsCopyMediaResolver.isVideoDocument(doc)) return false;
            hasAnyDoc = true;
        }
        return hasAnyDoc;
    }

    static <T> List<List<T>> chunkAlbumItems(List<T> items, int maxChunkSize) {
        if (items == null || items.isEmpty()) return Collections.emptyList();
        int cap = Math.max(1, maxChunkSize);
        if (items.size() <= cap) return Collections.singletonList(items);
        List<List<T>> chunks = new ArrayList<>((items.size() + cap - 1) / cap);
        for (int start = 0; start < items.size(); start += cap) {
            chunks.add(items.subList(start, Math.min(items.size(), start + cap)));
        }
        return chunks;
    }

    static int classifyAlbumItemKind(
            boolean isPhoto,
            boolean isDocument,
            boolean isSticker,
            boolean isVoice,
            boolean isRoundVideo,
            boolean isVideo) {
        return classifyAlbumItemKind(isPhoto, isDocument, isSticker, isVoice, isRoundVideo, isVideo, false);
    }

    static int classifyAlbumItemKind(
            boolean isPhoto,
            boolean isDocument,
            boolean isSticker,
            boolean isVoice,
            boolean isRoundVideo,
            boolean isVideo,
            boolean isMusic) {
        if (isPhoto) return ALBUM_ITEM_VISUAL;
        if (isDocument) {
            if (isSticker || isVoice || isRoundVideo) return ALBUM_ITEM_LEFTOVER;
            if (isVideo) return ALBUM_ITEM_VISUAL;
            return isMusic ? ALBUM_ITEM_AUDIO : ALBUM_ITEM_DOCUMENT;
        }
        return ALBUM_ITEM_LEFTOVER;
    }

    static boolean shouldGroupVisualAlbum(int visualCount) {
        return visualCount >= 2;
    }

    static boolean shouldGroupAudioAlbum(int visualCount, int audioCount) {
        return visualCount == 0 && audioCount >= 2;
    }

    static boolean shouldGroupDocumentAlbum(int visualCount, int docCount) {
        return visualCount == 0 && docCount >= 2;
    }

    static int classifyUnsupportedFallbackResult(boolean hasNonEmptyUnsupportedMedia, boolean hasFallbackText) {
        if (hasFallbackText) return ForwardAsCopyHelper.RESULT_OK;
        return hasNonEmptyUnsupportedMedia ? ForwardAsCopyHelper.RESULT_SEND_FAILED : ForwardAsCopyHelper.RESULT_OK;
    }

    // -------------------------------------------------------------------------
    // Tier 2: Server-ref album (1-step SendMessageParams, zero re-download)
    // -------------------------------------------------------------------------

    private static boolean sendServerRefAlbum(List<Object> bucket, ForwardOptions opts) {
        if (opts.smh == null || !canUseServerRefAlbum(bucket)) return false;
        List<List<Object>> chunks = chunkAlbumItems(bucket, MAX_ALBUM_CHUNK_SIZE);
        boolean sentAnyChunk = false;
        for (List<Object> chunk : chunks) {
            if (chunk.size() == 1) {
                if (sendSingleCopy(chunk.get(0), opts) == ForwardAsCopyHelper.RESULT_OK) {
                    sentAnyChunk = true;
                }
                continue;
            }
            if (!sendServerRefAlbumChunk(chunk, opts)) {
                if (!sentAnyChunk) {
                    return false;
                }
                if (!sendLocalMediaAlbum(chunk, opts)) {
                    for (Object item : chunk) {
                        sendSingleCopy(item, opts);
                    }
                }
                continue;
            }
            sentAnyChunk = true;
        }
        return sentAnyChunk;
    }

    private static boolean sendServerRefAlbumChunk(List<Object> chunk, ForwardOptions opts) {
        try {
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            ForwardSendBridge.AlbumGroupingBinding groupingBinding =
                    ForwardSendBridge.resolveAlbumGroupingBinding(paramsCls);
            if (groupingBinding == null) return false;

            int attrIdx = chooseAlbumAttributionForBucket(chunk, opts.hideCaption);
            ArrayList<Object> builtParams = new ArrayList<>(chunk.size());
            boolean[] spoilers = new boolean[chunk.size()];
            for (int i = 0; i < chunk.size(); i++) {
                Object msgObj = chunk.get(i);
                Object owner = ForwardAsCopyHelper.getOwner(msgObj);
                if (owner == null) return false;
                Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
                if (media == null) return false;
                boolean hasSpoiler = ForwardAsCopyMediaResolver.hasMediaSpoiler(media);
                spoilers[i] = hasSpoiler;

                ForwardAsCopyAttribution.ResolvedHeader resolved = (i == attrIdx)
                        ? ForwardAsCopyAttribution.buildAttribution(
                                opts.account, msgObj, owner, opts.forwardFromMyName, opts.attrConfig)
                        : null;
                ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
                String rawCap = opts.hideCaption ? "" : MappedReflect.getString(owner, "TLRPC$Message", "message");
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, opts.attrConfig, rawCap, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
                ArrayList<Object> ents = ForwardAsCopyAttribution.combineEntities(
                        resolved, composed, MappedReflect.getList(owner, "TLRPC$Message", "entities"), !opts.hideCaption);

                Object params = null;
                Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
                Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
                if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo) && hasServerRef(photo, "TLRPC$Photo")) {
                    File f = ForwardAsCopyMediaResolver.resolvePhotoFile(opts.account, owner, photo, false);
                    params = ForwardSendBridge.buildExistingPhotoParams(
                            photo, f, opts.peer, opts.replyToTopMsg, composed.text, ents,
                            opts.notify, opts.scheduleDate, opts.scheduleRepeat, msgObj, hasSpoiler);
                } else if (!ForwardAsCopyMediaResolver.isEmptyDocument(doc) && hasServerRef(doc, "TLRPC$Document")) {
                    File f = ForwardAsCopyMediaResolver.resolveDocumentFile(opts.account, owner, doc);
                    params = ForwardSendBridge.buildExistingDocumentParams(
                            doc, f, opts.peer, opts.replyToTopMsg, composed.text, ents,
                            opts.notify, opts.scheduleDate, opts.scheduleRepeat, msgObj, hasSpoiler);
                }
                if (params == null) return false;
                builtParams.add(params);
            }

            long groupId = new Random().nextLong() & Long.MAX_VALUE;
            if (groupId == 0L) groupId = Math.max(1L, System.nanoTime() & Long.MAX_VALUE);
            for (int i = 0; i < builtParams.size(); i++) {
                boolean isFinal = (i == builtParams.size() - 1);
                if (!ForwardSendBridge.applyAlbumGrouping(groupingBinding, builtParams.get(i), groupId, isFinal)) {
                    return false;
                }
            }
            boolean anySent = false;
            for (int i = 0; i < builtParams.size(); i++) {
                if (!ForwardSendBridge.invokeSendMessageParams(
                        opts.smh, builtParams.get(i), opts.monoForumPeer, spoilers[i])) {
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

    // -------------------------------------------------------------------------
    // Tier 3: Local re-upload album (visual / audio / document, chunked by 10)
    // -------------------------------------------------------------------------

    private static final class AlbumMediaEntry {
        final Object msgObj;
        final File file;
        final boolean isVideo;
        final boolean hasMediaSpoiler;

        AlbumMediaEntry(Object msgObj, File file, boolean isVideo, boolean hasMediaSpoiler) {
            this.msgObj = msgObj;
            this.file = file;
            this.isVideo = isVideo;
            this.hasMediaSpoiler = hasMediaSpoiler;
        }
    }

    private static boolean sendLocalMediaAlbum(List<Object> bucket, ForwardOptions opts) {
        try {
            Class<?> smiClass = ClassLoad.getClass(ClassNames.SENDING_MEDIA_INFO, Utils.classLoader, false);
            if (smiClass == null) return false;

            List<AlbumMediaEntry> visualEntries = new ArrayList<>();
            List<AlbumMediaEntry> audioEntries = new ArrayList<>();
            List<AlbumMediaEntry> docEntries = new ArrayList<>();
            List<Object> leftoverMsgs = new ArrayList<>();

            for (Object msgObj : bucket) {
                Object owner = ForwardAsCopyHelper.getOwner(msgObj);
                Object media = owner != null ? MappedReflect.getObject(owner, "TLRPC$Message", "media") : null;
                if (owner == null || media == null) {
                    leftoverMsgs.add(msgObj);
                    continue;
                }
                boolean hasSpoiler = ForwardAsCopyMediaResolver.hasMediaSpoiler(media);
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
                        hasDoc && ForwardAsCopyMediaResolver.isVideoDocument(doc),
                        hasDoc && ForwardAsCopyMediaResolver.isMusicDocument(doc));

                if (kind == ALBUM_ITEM_VISUAL) {
                    if (hasPhoto) {
                        File f = ForwardAsCopyMediaResolver.resolvePhotoFile(
                                opts.account, owner, photo, opts.allowFallbackPhotoSize);
                        if (ForwardAsCopyMediaResolver.isCompletePhotoFile(f, 0L)) {
                            visualEntries.add(new AlbumMediaEntry(msgObj, f, false, hasSpoiler));
                        } else {
                            leftoverMsgs.add(msgObj);
                        }
                    } else {
                        File f = ForwardAsCopyMediaResolver.resolveDocumentFile(opts.account, owner, doc);
                        long expectedSize = MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L);
                        if (ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize)) {
                            visualEntries.add(new AlbumMediaEntry(msgObj, f, true, hasSpoiler));
                        } else {
                            leftoverMsgs.add(msgObj);
                        }
                    }
                } else if (kind == ALBUM_ITEM_AUDIO || kind == ALBUM_ITEM_DOCUMENT) {
                    File f = ForwardAsCopyMediaResolver.resolveDocumentFile(opts.account, owner, doc);
                    long expectedSize = MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L);
                    if (ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize)) {
                        if (kind == ALBUM_ITEM_AUDIO) {
                            audioEntries.add(new AlbumMediaEntry(msgObj, f, false, hasSpoiler));
                        } else {
                            docEntries.add(new AlbumMediaEntry(msgObj, f, false, hasSpoiler));
                        }
                    } else {
                        leftoverMsgs.add(msgObj);
                    }
                } else {
                    leftoverMsgs.add(msgObj);
                }
            }

            final List<AlbumMediaEntry> groupedEntries;
            final boolean forceDocument;
            final boolean captionOnLast;
            if (shouldGroupVisualAlbum(visualEntries.size())) {
                groupedEntries = visualEntries;
                forceDocument = false;
                captionOnLast = false;
                for (AlbumMediaEntry a : audioEntries) leftoverMsgs.add(a.msgObj);
                for (AlbumMediaEntry d : docEntries) leftoverMsgs.add(d.msgObj);
            } else if (shouldGroupAudioAlbum(visualEntries.size(), audioEntries.size())) {
                groupedEntries = audioEntries;
                forceDocument = true;
                captionOnLast = true;
                for (AlbumMediaEntry d : docEntries) leftoverMsgs.add(d.msgObj);
            } else if (shouldGroupDocumentAlbum(visualEntries.size(), docEntries.size())) {
                groupedEntries = docEntries;
                forceDocument = true;
                captionOnLast = true;
                for (AlbumMediaEntry a : audioEntries) leftoverMsgs.add(a.msgObj);
            } else {
                return false;
            }

            boolean anySent = false;
            for (List<AlbumMediaEntry> chunk : chunkAlbumItems(groupedEntries, MAX_ALBUM_CHUNK_SIZE)) {
                if (chunk.size() == 1) {
                    leftoverMsgs.add(chunk.get(0).msgObj);
                    continue;
                }
                if (!sendLocalAlbumChunk(smiClass, chunk, opts, forceDocument, captionOnLast)) {
                    if (!anySent) {
                        return false;
                    }
                    for (AlbumMediaEntry entry : chunk) {
                        leftoverMsgs.add(entry.msgObj);
                    }
                    continue;
                }
                anySent = true;
            }
            if (!anySent) return false;

            if (!leftoverMsgs.isEmpty() && opts.smh != null) {
                ForwardOptions localOpts = opts.withAllowServerMediaRef(false);
                for (Object leftover : leftoverMsgs) {
                    sendSingleCopy(leftover, localOpts);
                }
            }
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static boolean isAllVideoAlbumChunk(boolean forceDocument, List<Boolean> isVideoFlags) {
        if (forceDocument || isVideoFlags == null || isVideoFlags.size() < 2) return false;
        for (Boolean isVid : isVideoFlags) {
            if (!Boolean.TRUE.equals(isVid)) return false;
        }
        return true;
    }

    private static boolean sendLocalVideoAlbumChunk(
            List<AlbumMediaEntry> chunk, ForwardOptions opts, boolean captionOnLast) {
        if (opts.smh == null) return false;
        try {
            Class<?> paramsCls = ClassLoad.getClass(ClassNames.SEND_MESSAGE_PARAMS, Utils.classLoader, false);
            ForwardSendBridge.AlbumGroupingBinding groupingBinding =
                    ForwardSendBridge.resolveAlbumGroupingBinding(paramsCls);
            if (groupingBinding == null) return false;

            List<Object> chunkMsgs = new ArrayList<>(chunk.size());
            for (AlbumMediaEntry e : chunk) chunkMsgs.add(e.msgObj);
            int attrIdx = chooseAlbumAttributionForBucket(chunkMsgs, opts.hideCaption, captionOnLast);

            ArrayList<Object> builtParams = new ArrayList<>(chunk.size());
            boolean[] spoilers = new boolean[chunk.size()];
            for (int i = 0; i < chunk.size(); i++) {
                AlbumMediaEntry entry = chunk.get(i);
                spoilers[i] = entry.hasMediaSpoiler;
                Object owner = ForwardAsCopyHelper.getOwner(entry.msgObj);
                Object media = owner != null ? MappedReflect.getObject(owner, "TLRPC$Message", "media") : null;
                Object origDoc = media != null ? MappedReflect.getObject(media, "TLRPC$MessageMedia", "document") : null;

                ForwardAsCopyAttribution.ResolvedHeader resolved = (i == attrIdx)
                        ? ForwardAsCopyAttribution.buildAttribution(
                                opts.account, entry.msgObj, owner, opts.forwardFromMyName, opts.attrConfig)
                        : null;
                ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
                String rawCap = opts.hideCaption || owner == null
                        ? "" : MappedReflect.getString(owner, "TLRPC$Message", "message");
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, opts.attrConfig, rawCap, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
                ArrayList<Object> rawEnts = owner != null ? MappedReflect.getList(owner, "TLRPC$Message", "entities") : null;
                ArrayList<Object> ents = ForwardAsCopyAttribution.combineEntities(
                        resolved, composed, rawEnts, !opts.hideCaption);

                Object params = ForwardSendBridge.buildLocalVideoParams(
                        origDoc, entry.file, opts, composed.text, ents, entry.hasMediaSpoiler);
                if (params == null) return false;
                builtParams.add(params);
            }

            long groupId = new Random().nextLong() & Long.MAX_VALUE;
            if (groupId == 0L) groupId = Math.max(1L, System.nanoTime() & Long.MAX_VALUE);
            for (int i = 0; i < builtParams.size(); i++) {
                boolean isFinal = (i == builtParams.size() - 1);
                if (!ForwardSendBridge.applyAlbumGrouping(groupingBinding, builtParams.get(i), groupId, isFinal)) {
                    return false;
                }
            }
            boolean anySent = false;
            for (int i = 0; i < builtParams.size(); i++) {
                if (!ForwardSendBridge.invokeSendMessageParams(
                        opts.smh, builtParams.get(i), opts.monoForumPeer, spoilers[i])) {
                    if (anySent) {
                        Logger.w("ForwardAsCopy: partial local video album failure at index " + i);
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

    private static boolean sendLocalAlbumChunk(
            Class<?> smiClass,
            List<AlbumMediaEntry> chunk,
            ForwardOptions opts,
            boolean forceDocument,
            boolean captionOnLast) {
        List<Boolean> videoFlags = new ArrayList<>(chunk.size());
        for (AlbumMediaEntry e : chunk) videoFlags.add(e.isVideo);
        if (isAllVideoAlbumChunk(forceDocument, videoFlags)
                && sendLocalVideoAlbumChunk(chunk, opts, captionOnLast)) {
            return true;
        }
        List<Object> chunkMsgs = new ArrayList<>(chunk.size());
        for (AlbumMediaEntry e : chunk) chunkMsgs.add(e.msgObj);
        int attrIdx = chooseAlbumAttributionForBucket(chunkMsgs, opts.hideCaption, captionOnLast);

        ArrayList<Object> mediaList = new ArrayList<>(chunk.size());
        for (int i = 0; i < chunk.size(); i++) {
            AlbumMediaEntry entry = chunk.get(i);
            Object owner = ForwardAsCopyHelper.getOwner(entry.msgObj);
            ForwardAsCopyAttribution.ResolvedHeader resolved = (i == attrIdx)
                    ? ForwardAsCopyAttribution.buildAttribution(
                            opts.account, entry.msgObj, owner, opts.forwardFromMyName, opts.attrConfig)
                    : null;
            ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
            String rawCap = opts.hideCaption || owner == null
                    ? "" : MappedReflect.getString(owner, "TLRPC$Message", "message");
            ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                    header, opts.attrConfig, rawCap, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
            ArrayList<Object> rawEnts = owner != null ? MappedReflect.getList(owner, "TLRPC$Message", "entities") : null;
            ArrayList<Object> ents = ForwardAsCopyAttribution.combineEntities(
                    resolved, composed, rawEnts, !opts.hideCaption);
            Object smi = ForwardSendBridge.buildSendingMediaInfo(
                    smiClass, entry.file, entry.isVideo, composed.text, ents, entry.hasMediaSpoiler);
            if (smi == null) return false;
            mediaList.add(smi);
        }
        return !mediaList.isEmpty() && ForwardSendBridge.invokePrepareSendingMedia(
                opts.account, mediaList, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                forceDocument, true, opts.notify, opts.scheduleDate, opts.scheduleRepeat);
    }

    // -------------------------------------------------------------------------
    // Tier 4: Single-item copy (server-ref when allowed, else local copy)
    // -------------------------------------------------------------------------

    private static int sendSingleCopy(Object msgObj, ForwardOptions opts) {
        try {
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            if (owner == null) return ForwardAsCopyHelper.RESULT_OK;

            ForwardAsCopyAttribution.ResolvedHeader resolved = ForwardAsCopyAttribution.buildAttribution(
                    opts.account, msgObj, owner, opts.forwardFromMyName, opts.attrConfig);
            ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
            Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
            String rawText = MappedReflect.getString(owner, "TLRPC$Message", "message");
            ArrayList<Object> rawEntities = MappedReflect.getList(owner, "TLRPC$Message", "entities");

            if (ForwardAsCopyMediaResolver.isEmptyOrWebPageMedia(media)) {
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, opts.attrConfig, rawText, ForwardAttributionFormatter.MAX_TEXT_LENGTH, false);
                if (ForwardAsCopyAttribution.isEmptyStr(composed.text)) return ForwardAsCopyHelper.RESULT_OK;
                ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, true);
                Object webPage = media != null ? MappedReflect.getObject(media, "TLRPC$MessageMedia", "webpage") : null;
                boolean ok = ForwardSendBridge.sendTextParams(
                        opts.smh, composed.text, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                        webPage, entities, opts.notify, opts.scheduleDate, opts.scheduleRepeat);
                if (!ok) Logger.w("ForwardAsCopy: sendTextParams failed peer=" + opts.peer);
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            boolean hasSpoiler = ForwardAsCopyMediaResolver.hasMediaSpoiler(media);

            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (!ForwardAsCopyMediaResolver.isEmptyPhoto(photo)) {
                return sendSinglePhoto(msgObj, owner, photo, resolved, header, rawText, rawEntities, hasSpoiler, opts);
            }

            Object document = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (!ForwardAsCopyMediaResolver.isEmptyDocument(document)) {
                return sendSingleDocument(msgObj, owner, document, resolved, header, rawText, rawEntities, hasSpoiler, opts);
            }

            boolean bottomAttr = opts.attrConfig != null
                    && opts.attrConfig.position == ForwardAttributionFormatter.POS_BOTTOM;
            if (ForwardAsCopyMediaResolver.isGeoOrVenueMedia(media)) {
                if (!bottomAttr && resolved != null) sendSeparateAttribution(resolved, opts);
                boolean ok = ForwardSendBridge.sendMediaParams(
                        opts.smh, media, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                        opts.notify, opts.scheduleDate);
                if (ok && bottomAttr && resolved != null) sendSeparateAttribution(resolved, opts);
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            String phone = MappedReflect.getString(media, "TLRPC$MessageMedia", "phone_number");
            if (phone != null) {
                if (!bottomAttr && resolved != null) sendSeparateAttribution(resolved, opts);
                boolean ok = ForwardSendBridge.sendContactParams(
                        opts.smh, media, phone, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                        opts.notify, opts.scheduleDate, opts.scheduleRepeat);
                if (ok && bottomAttr && resolved != null) sendSeparateAttribution(resolved, opts);
                return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }

            if (!ForwardAsCopyAttribution.isEmptyStr(rawText)) {
                ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                        header, opts.attrConfig, rawText, ForwardAttributionFormatter.MAX_TEXT_LENGTH, false);
                ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, true);
                return ForwardSendBridge.sendTextParams(
                        opts.smh, composed.text, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                        null, entities, opts.notify, opts.scheduleDate, opts.scheduleRepeat)
                        ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
            }
            Logger.w("ForwardAsCopy: unsupported media without text: " + media.getClass().getName());
            return classifyUnsupportedFallbackResult(true, false);
        } catch (Throwable t) {
            Logger.e(t);
            return ForwardAsCopyHelper.RESULT_SEND_FAILED;
        }
    }

    private static int sendSinglePhoto(
            Object msgObj, Object owner, Object photo,
            ForwardAsCopyAttribution.ResolvedHeader resolved,
            ForwardAttributionFormatter.FormattedHeader header,
            String rawText, ArrayList<Object> rawEntities,
            boolean hasSpoiler, ForwardOptions opts) {
        String body = opts.hideCaption ? "" : rawText;
        ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                header, opts.attrConfig, body, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
        ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, !opts.hideCaption);

        File f = ForwardAsCopyMediaResolver.resolvePhotoFile(opts.account, owner, photo, opts.allowFallbackPhotoSize);
        if (opts.allowServerMediaRef && hasServerRef(photo, "TLRPC$Photo")) {
            Object params = ForwardSendBridge.buildExistingPhotoParams(
                    photo, f, opts.peer, opts.replyToTopMsg, composed.text, entities,
                    opts.notify, opts.scheduleDate, opts.scheduleRepeat, msgObj, hasSpoiler);
            if (params != null && ForwardSendBridge.invokeSendMessageParams(
                    opts.smh, params, opts.monoForumPeer, hasSpoiler)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
        }
        if (f == null || !ForwardAsCopyMediaResolver.isCompletePhotoFile(f, 0L)) {
            Logger.w("ForwardAsCopy: photo file missing or incomplete f=" + f);
            return ForwardAsCopyHelper.RESULT_MISSING_MEDIA;
        }
        boolean ok;
        if (hasSpoiler) {
            // SendingMediaInfo carries hasMediaSpoilers directly; fall back to prepareSendingPhoto if unavailable.
            ok = ForwardSendBridge.sendSingleFileAsMedia(
                    opts.account, f, false, false, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                    composed.text, entities, true, opts.notify, opts.scheduleDate, opts.scheduleRepeat)
                    || ForwardSendBridge.sendPhotoFile(
                            opts.account, f, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                            composed.text, entities, opts.notify, opts.scheduleDate, opts.scheduleRepeat);
        } else {
            ok = ForwardSendBridge.sendPhotoFile(
                    opts.account, f, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                    composed.text, entities, opts.notify, opts.scheduleDate, opts.scheduleRepeat)
                    || ForwardSendBridge.sendSingleFileAsMedia(
                            opts.account, f, false, false, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                            composed.text, entities, false, opts.notify, opts.scheduleDate, opts.scheduleRepeat);
        }
        if (!ok) Logger.w("ForwardAsCopy: sendPhoto failed path=" + f.getAbsolutePath());
        return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
    }

    private static int sendSingleDocument(
            Object msgObj, Object owner, Object document,
            ForwardAsCopyAttribution.ResolvedHeader resolved,
            ForwardAttributionFormatter.FormattedHeader header,
            String rawText, ArrayList<Object> rawEntities,
            boolean hasSpoiler, ForwardOptions opts) {
        if (ForwardAsCopyMediaResolver.isStickerMessage(msgObj, document)) {
            boolean bottomAttr = opts.attrConfig != null
                    && opts.attrConfig.position == ForwardAttributionFormatter.POS_BOTTOM;
            if (!bottomAttr && resolved != null) sendSeparateAttribution(resolved, opts);
            boolean ok = ForwardSendBridge.sendStickerDocument(
                    opts.smh, document, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                    opts.notify, opts.scheduleDate, opts.scheduleRepeat);
            if (ok && bottomAttr && resolved != null) sendSeparateAttribution(resolved, opts);
            if (!ok) Logger.w("ForwardAsCopy: sendStickerDocument failed");
            return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
        }

        String body = opts.hideCaption ? "" : rawText;
        ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                header, opts.attrConfig, body, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
        ArrayList<Object> entities = ForwardAsCopyAttribution.combineEntities(resolved, composed, rawEntities, !opts.hideCaption);

        File f = ForwardAsCopyMediaResolver.resolveDocumentFile(opts.account, owner, document);
        long expectedSize = MappedReflect.getLong(document, "TLRPC$Document", "size", 0L);
        if (opts.allowServerMediaRef && hasServerRef(document, "TLRPC$Document")) {
            Object params = ForwardSendBridge.buildExistingDocumentParams(
                    document, f, opts.peer, opts.replyToTopMsg, composed.text, entities,
                    opts.notify, opts.scheduleDate, opts.scheduleRepeat, msgObj, hasSpoiler);
            if (params != null && ForwardSendBridge.invokeSendMessageParams(
                    opts.smh, params, opts.monoForumPeer, hasSpoiler)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
        }
        if (!ForwardAsCopyMediaResolver.isCompleteDocumentFile(f, expectedSize)) {
            Logger.w("ForwardAsCopy: document file missing or incomplete f=" + f
                    + " len=" + (f != null ? f.length() : -1) + " expected=" + expectedSize);
            return ForwardAsCopyHelper.RESULT_MISSING_MEDIA;
        }
        if (ForwardAsCopyMediaResolver.isVoiceDocument(document)
                && ForwardSendBridge.sendVoiceFileAsCopy(opts.smh, document, f, opts, composed.text, entities)) {
            return ForwardAsCopyHelper.RESULT_OK;
        }
        if (ForwardAsCopyMediaResolver.isRoundVideoDocument(document)
                && ForwardSendBridge.sendRoundVideoFileAsCopy(opts.smh, document, f, opts, composed.text, entities)) {
            return ForwardAsCopyHelper.RESULT_OK;
        }
        if (ForwardAsCopyMediaResolver.isVideoDocument(document)) {
            if (ForwardSendBridge.sendVideoFileAsCopy(
                    opts.smh, document, f, opts, composed.text, entities, hasSpoiler)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
            if (ForwardSendBridge.sendSingleFileAsMedia(
                    opts.account, f, true, false, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                    composed.text, entities, hasSpoiler, opts.notify, opts.scheduleDate, opts.scheduleRepeat)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
        } else {
            // Preserve original document filename, audio metadata, entities, schedule, and spoiler with zero disk copy
            ArrayList<Object> copiedAttrs = collectPreservedDocumentAttributes(document, f);
            if (!copiedAttrs.isEmpty() && ForwardSendBridge.sendLocalDocumentAsCopy(
                    opts.smh, document, f, "application/octet-stream", copiedAttrs,
                    opts, composed.text, entities, hasSpoiler)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
            if (ForwardSendBridge.sendSingleFileAsMedia(
                    opts.account, f, false, true, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                    composed.text, entities, hasSpoiler, opts.notify, opts.scheduleDate, opts.scheduleRepeat)) {
                return ForwardAsCopyHelper.RESULT_OK;
            }
        }
        String mime = MappedReflect.getString(document, "TLRPC$Document", "mime_type");
        String fallbackCap = header != null
                ? ForwardAttributionFormatter.compose(
                        new ForwardAttributionFormatter.FormattedHeader(header.plainFallback, header.plainFallback, header.entities),
                        opts.attrConfig, body, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true).text
                : body;
        boolean ok = ForwardSendBridge.sendDocumentFileFallback(
                opts.account, f, mime, opts.peer, opts.replyToTopMsg, fallbackCap, opts.notify);
        if (!ok) Logger.w("ForwardAsCopy: sendDocumentFileFallback failed path=" + f.getAbsolutePath());
        return ok ? ForwardAsCopyHelper.RESULT_OK : ForwardAsCopyHelper.RESULT_SEND_FAILED;
    }

    private static ArrayList<Object> collectPreservedDocumentAttributes(Object document, File localFile) {
        ArrayList<Object> attrs = new ArrayList<>(2);
        String origName = ForwardAsCopyMediaResolver.extractOriginalDocumentFileName(document);
        if (ForwardAsCopyAttribution.isEmptyStr(origName) && localFile != null) {
            origName = ForwardAsCopyMediaResolver.sanitizeFileName(localFile.getName());
        }
        Object nameAttr = ForwardSendBridge.createFilenameAttribute(origName);
        if (nameAttr != null) {
            attrs.add(nameAttr);
        }
        if (ForwardAsCopyMediaResolver.isMusicDocument(document)) {
            Object audioAttr = ForwardAsCopyMediaResolver.findDocumentAttribute(
                    document, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "AttributeAudio");
            if (audioAttr != null) {
                attrs.add(audioAttr);
            }
        }
        return attrs;
    }

    private static void sendSeparateAttribution(
            ForwardAsCopyAttribution.ResolvedHeader resolved, ForwardOptions opts) {
        if (resolved == null || resolved.header == null) return;
        ForwardAttributionFormatter.ComposedText composed = new ForwardAttributionFormatter.ComposedText(
                resolved.header.headerText, 0, 0, 0);
        ArrayList<Object> ents = ForwardAsCopyAttribution.combineEntities(resolved, composed, null, false);
        ForwardSendBridge.sendTextParams(
                opts.smh, composed.text, opts.peer, opts.replyToTopMsg, opts.monoForumPeer,
                null, ents, opts.notify, opts.scheduleDate, opts.scheduleRepeat);
    }

    private static boolean hasServerRef(Object tlMediaObj, String ownerKey) {
        return tlMediaObj != null
                && MappedReflect.getLong(tlMediaObj, ownerKey, "id", 0L) != 0L
                && MappedReflect.getLong(tlMediaObj, ownerKey, "access_hash", 0L) != 0L;
    }
}
