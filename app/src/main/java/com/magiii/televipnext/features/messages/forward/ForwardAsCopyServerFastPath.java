package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.messages.edits.EditHistory;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Optional 2-step server-side fast path for "With Source Info" media &amp; album forwards:
 * Step 1 calls {@code messages.forwardMessages(drop_author=true, drop_media_captions=hideCaption)}
 * so Telegram preserves HLS {@code alt_documents} and mixed album grouping without re-downloading.
 * Step 2 edits the newly created attribution slot message via {@code messages.editMessage} to add
 * the formatted source header (marks the message as edited). Falls back to the standard copy-forward
 * pipeline whenever Step 1 is ineligible or rejected by the server.
 */
final class ForwardAsCopyServerFastPath {

    static final int MAX_ALBUM_BUCKET_SIZE = 10;

    // MTProto TL_messages_forwardMessages flag bits (verified on Telegram 13.4.6 serializeToStream)
    static final int FWD_FLAG_SILENT = 1 << 5;               // 0x20
    static final int FWD_FLAG_TOP_MSG_ID = 1 << 9;           // 0x200
    static final int FWD_FLAG_SCHEDULE_DATE = 1 << 10;       // 0x400
    static final int FWD_FLAG_DROP_AUTHOR = 1 << 11;         // 0x800
    static final int FWD_FLAG_DROP_MEDIA_CAPTIONS = 1 << 12; // 0x1000
    static final int FWD_FLAG_SCHEDULE_REPEAT = 1 << 24;     // 0x1000000

    // MTProto TL_messages_editMessage flag bits (verified on Telegram 13.4.6 serializeToStream)
    static final int EDIT_FLAG_ENTITIES = 1 << 3;            // 0x8
    static final int EDIT_FLAG_MESSAGE = 1 << 11;            // 0x800
    static final int EDIT_FLAG_SCHEDULE_DATE = 1 << 15;      // 0x8000
    static final int EDIT_FLAG_SCHEDULE_REPEAT = 1 << 18;    // 0x40000

    private static final int MAX_AUTO_RETRY_FLOOD_SEC = 5;

    private ForwardAsCopyServerFastPath() {}

    static boolean isEditableMediaItem(
            boolean hasPhoto, boolean hasDocument, boolean isSticker, boolean isRoundVideo) {
        if (hasPhoto) return true;
        return hasDocument && !isSticker && !isRoundVideo;
    }

    static boolean isEligibleForServerFastPath(
            ForwardAttributionFormatter.Config attrConfig,
            boolean forwardFromMyName,
            boolean allowServerMediaRef,
            long targetPeer,
            long monoForumPeer,
            int bucketSize,
            boolean allItemsEditableMedia,
            boolean allSameValidSource) {
        if (attrConfig == null || !attrConfig.enabled || !attrConfig.serverFastForward) {
            return false;
        }
        if (forwardFromMyName || !allowServerMediaRef) {
            return false;
        }
        if (targetPeer == 0L || GhostPeerResolver.isEncryptedDialog(targetPeer) || monoForumPeer != 0L) {
            return false;
        }
        if (bucketSize < 1 || bucketSize > MAX_ALBUM_BUCKET_SIZE) {
            return false;
        }
        return allItemsEditableMedia && allSameValidSource;
    }

    static int computeForwardFlags(
            boolean silent,
            boolean dropAuthor,
            boolean dropMediaCaptions,
            int topMsgId,
            int scheduleDate,
            int scheduleRepeat,
            boolean hasRepeatField) {
        int flags = 0;
        if (silent) flags |= FWD_FLAG_SILENT;
        if (dropAuthor) flags |= FWD_FLAG_DROP_AUTHOR;
        if (dropMediaCaptions) flags |= FWD_FLAG_DROP_MEDIA_CAPTIONS;
        if (topMsgId > 0) flags |= FWD_FLAG_TOP_MSG_ID;
        if (scheduleDate > 0) {
            flags |= FWD_FLAG_SCHEDULE_DATE;
            if (scheduleRepeat > 0 && hasRepeatField) {
                flags |= FWD_FLAG_SCHEDULE_REPEAT;
            }
        }
        return flags;
    }

    static int computeEditFlags(
            boolean hasEntities,
            int scheduleDate,
            int scheduleRepeat,
            boolean hasRepeatField) {
        int flags = EDIT_FLAG_MESSAGE;
        if (hasEntities) flags |= EDIT_FLAG_ENTITIES;
        if (scheduleDate > 0) {
            flags |= EDIT_FLAG_SCHEDULE_DATE;
            if (scheduleRepeat > 0 && hasRepeatField) {
                flags |= EDIT_FLAG_SCHEDULE_REPEAT;
            }
        }
        return flags;
    }

    static boolean shouldSkipAttributionEdit(
            ForwardAttributionFormatter.FormattedHeader header, String composedText) {
        return header == null || composedText == null || composedText.isEmpty();
    }

    static int selectAttributionMessageId(
            List<Long> sentRandomIds,
            int attrIdx,
            Map<Long, Integer> randomIdToMsgId,
            List<Integer> orderedNewMsgIds) {
        if (attrIdx < 0) return 0;
        if (sentRandomIds != null && attrIdx < sentRandomIds.size() && randomIdToMsgId != null) {
            Integer mapped = randomIdToMsgId.get(sentRandomIds.get(attrIdx));
            if (mapped != null && mapped > 0) {
                return mapped;
            }
        }
        if (orderedNewMsgIds != null && attrIdx < orderedNewMsgIds.size()) {
            Integer fallback = orderedNewMsgIds.get(attrIdx);
            if (fallback != null && fallback > 0) {
                return fallback;
            }
        }
        return 0;
    }

    static boolean isRestrictionForwardError(String errorText) {
        if (errorText == null || errorText.isEmpty()) return false;
        String upper = errorText.toUpperCase(Locale.US);
        return upper.contains("FORWARDS_RESTRICTED") || upper.contains("PROTECTED");
    }

    static int parseShortFloodWaitSeconds(String errorText) {
        if (errorText == null || errorText.isEmpty()) return 0;
        String upper = errorText.toUpperCase(Locale.US);
        int idx = upper.indexOf("FLOOD_WAIT_");
        if (idx < 0) return 0;
        int start = idx + "FLOOD_WAIT_".length();
        int end = start;
        while (end < upper.length() && Character.isDigit(upper.charAt(end))) {
            end++;
        }
        if (end == start) return 0;
        try {
            int sec = Integer.parseInt(upper.substring(start, end));
            return (sec >= 1 && sec <= MAX_AUTO_RETRY_FLOOD_SEC) ? sec : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static final class BucketInspection {
        final long fromDialogId;
        final ArrayList<Integer> msgIds;

        BucketInspection(long fromDialogId, ArrayList<Integer> msgIds) {
            this.fromDialogId = fromDialogId;
            this.msgIds = msgIds;
        }
    }

    static boolean canUseForBucket(
            List<Object> bucket,
            long peer,
            boolean forwardFromMyName,
            long monoForumPeer,
            boolean allowServerMediaRef,
            ForwardAttributionFormatter.Config attrConfig) {
        return inspectEligibleBucket(
                bucket, peer, forwardFromMyName, monoForumPeer, allowServerMediaRef, attrConfig) != null;
    }

    private static BucketInspection inspectEligibleBucket(
            List<Object> bucket,
            long peer,
            boolean forwardFromMyName,
            long monoForumPeer,
            boolean allowServerMediaRef,
            ForwardAttributionFormatter.Config attrConfig) {
        if (bucket == null || bucket.isEmpty() || bucket.size() > MAX_ALBUM_BUCKET_SIZE) {
            return null;
        }
        if (attrConfig == null || !attrConfig.enabled || !attrConfig.serverFastForward
                || forwardFromMyName || !allowServerMediaRef
                || peer == 0L || GhostPeerResolver.isEncryptedDialog(peer) || monoForumPeer != 0L) {
            return null;
        }

        long commonDialogId = 0L;
        boolean allSameValidSource = true;
        boolean allEditableMedia = true;
        ArrayList<Integer> msgIds = new ArrayList<>(bucket.size());

        for (Object msgObj : bucket) {
            Object owner = ForwardAsCopyHelper.getOwner(msgObj);
            if (owner == null) {
                allSameValidSource = false;
                break;
            }
            int msgId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
            long did = ForwardAsCopyHelper.getMessageDialogId(msgObj, owner);
            if (msgId <= 0 || did == 0L || GhostPeerResolver.isEncryptedDialog(did)) {
                allSameValidSource = false;
                break;
            }
            if (commonDialogId == 0L) {
                commonDialogId = did;
            } else if (commonDialogId != did) {
                allSameValidSource = false;
                break;
            }

            Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
            if (ForwardAsCopyMediaResolver.isEmptyOrWebPageMedia(media)) {
                allEditableMedia = false;
                break;
            }
            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            boolean hasPhoto = !ForwardAsCopyMediaResolver.isEmptyPhoto(photo);
            Object doc = hasPhoto ? null : MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            boolean hasDoc = !hasPhoto && !ForwardAsCopyMediaResolver.isEmptyDocument(doc);
            boolean editable = isEditableMediaItem(
                    hasPhoto,
                    hasDoc,
                    hasDoc && ForwardAsCopyMediaResolver.isStickerMessage(msgObj, doc),
                    hasDoc && ForwardAsCopyMediaResolver.isRoundVideoDocument(doc));
            if (!editable) {
                allEditableMedia = false;
                break;
            }
            msgIds.add(msgId);
        }

        if (!isEligibleForServerFastPath(
                attrConfig, forwardFromMyName, allowServerMediaRef, peer, monoForumPeer,
                bucket.size(), allEditableMedia, allSameValidSource && commonDialogId != 0L)) {
            return null;
        }
        return new BucketInspection(commonDialogId, msgIds);
    }

    static boolean trySendBucket(
            Object smh,
            int account,
            List<Object> bucket,
            long peer,
            boolean forwardFromMyName,
            boolean hideCaption,
            boolean notify,
            int scheduleDate,
            int scheduleRepeat,
            Object replyToTopMsg,
            long monoForumPeer,
            boolean allowServerMediaRef,
            ForwardAttributionFormatter.Config attrConfig) {
        BucketInspection inspection = inspectEligibleBucket(
                bucket, peer, forwardFromMyName, monoForumPeer, allowServerMediaRef, attrConfig);
        if (inspection == null) return false;

        try {
            MessagesController mc = MessagesController.getInstance(account);
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            if (mc == null || mc.getMessagesControllerObject() == null
                    || cm == null || cm.getInstanceObject() == null) {
                return false;
            }

            Object fromPeer = mc.getInputPeer(inspection.fromDialogId);
            Object toPeer = mc.getInputPeer(peer);
            if (GhostPeerResolver.isEmptyInputPeer(fromPeer) || GhostPeerResolver.isEmptyInputPeer(toPeer)) {
                return false;
            }

            int attrIdx = ForwardAsCopySender.chooseAlbumAttributionForBucket(bucket, hideCaption);
            Object attrMsgObj = bucket.get(attrIdx);
            Object attrOwner = ForwardAsCopyHelper.getOwner(attrMsgObj);
            if (attrOwner == null) return false;

            ForwardAsCopyAttribution.ResolvedHeader resolved = ForwardAsCopyAttribution.buildAttribution(
                    account, attrMsgObj, attrOwner, false, attrConfig);
            ForwardAttributionFormatter.FormattedHeader header = resolved != null ? resolved.header : null;
            String rawCap = hideCaption ? "" : MappedReflect.getString(attrOwner, "TLRPC$Message", "message");
            ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                    header, attrConfig, rawCap, ForwardAttributionFormatter.MAX_CAPTION_LENGTH, true);
            ArrayList<Object> rawEnts = MappedReflect.getList(attrOwner, "TLRPC$Message", "entities");
            ArrayList<Object> combinedEntities = ForwardAsCopyAttribution.combineEntities(
                    resolved, composed, rawEnts, !hideCaption);

            ArrayList<Long> randomIds = generateUniqueRandomIds(inspection.msgIds.size());
            int topMsgId = extractTopMsgId(replyToTopMsg);

            Object fwdReq = buildForwardRequest(
                    fromPeer, toPeer, inspection.msgIds, randomIds,
                    !notify, hideCaption, topMsgId, scheduleDate, scheduleRepeat);
            if (fwdReq == null) return false;

            final List<Object> fallbackBucket = new ArrayList<>(bucket);
            final AtomicBoolean handled = new AtomicBoolean(false);
            Object delegate = RequestDelegate.run((res, err) -> {
                if (!handled.compareAndSet(false, true)) return;
                if (err != null || res == null) {
                    String errText = extractTlErrorText(err);
                    Logger.w("ForwardAsCopyServerFastPath: forwardMessages failed (" + errText
                            + "), falling back to copy sender");
                    boolean fallbackAllowRef = !isRestrictionForwardError(errText);
                    ForwardAttributionFormatter.Config fallbackCfg = attrConfig.withServerFastForward(false);
                    MainThread.post(() -> ForwardAsCopyHelper.sendCopies(
                            smh, fallbackBucket, peer, false, hideCaption,
                            notify, scheduleDate, scheduleRepeat, replyToTopMsg, monoForumPeer,
                            fallbackAllowRef, fallbackCfg));
                    return;
                }

                int newMsgId = extractAttributionMessageId(res, randomIds, attrIdx);
                mc.processUpdates(res, false);

                if (newMsgId <= 0 || shouldSkipAttributionEdit(header, composed.text)) {
                    return;
                }
                sendAttributionEdit(
                        cm, mc, account, peer, toPeer, newMsgId,
                        composed.text, combinedEntities, scheduleDate, scheduleRepeat, false);
            });
            if (delegate == null) return false;

            return cm.sendRequestWithId(fwdReq, delegate) >= 0;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static void sendAttributionEdit(
            ConnectionsManager cm,
            MessagesController mc,
            int account,
            long peer,
            Object toPeer,
            int msgId,
            String composedText,
            ArrayList<Object> entities,
            int scheduleDate,
            int scheduleRepeat,
            boolean isRetry) {
        try {
            Object editReq = buildEditMessageRequest(toPeer, msgId, composedText, entities, scheduleDate, scheduleRepeat);
            if (editReq == null) {
                Logger.w("ForwardAsCopyServerFastPath: unable to build TL_messages_editMessage for msgId=" + msgId);
                return;
            }
            EditHistory.suppressSyntheticEdit(account, peer, msgId);
            Object editDelegate = RequestDelegate.run((editRes, editErr) -> {
                if (editRes != null) {
                    mc.processUpdates(editRes, false);
                    return;
                }
                String errText = extractTlErrorText(editErr);
                if (!isRetry) {
                    int floodSec = parseShortFloodWaitSeconds(errText);
                    if (floodSec > 0) {
                        MainThread.postDelayed(() -> sendAttributionEdit(
                                cm, mc, account, peer, toPeer, msgId,
                                composedText, entities, scheduleDate, scheduleRepeat, true),
                                (floodSec + 1L) * 1000L);
                        return;
                    }
                }
                if (errText == null || !errText.toUpperCase(Locale.US).contains("MESSAGE_NOT_MODIFIED")) {
                    Logger.w("ForwardAsCopyServerFastPath: editMessage failed msgId=" + msgId + " err=" + errText);
                }
            });
            if (editDelegate != null) {
                cm.sendRequestWithId(editReq, editDelegate);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object buildForwardRequest(
            Object fromPeer,
            Object toPeer,
            ArrayList<Integer> msgIds,
            ArrayList<Long> randomIds,
            boolean silent,
            boolean hideCaption,
            int topMsgId,
            int scheduleDate,
            int scheduleRepeat) {
        Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_FORWARD_MESSAGES);
        if (req == null) return null;

        boolean ok = MappedReflect.setObject(req, "TLRPC$TL_messages_forwardMessages", "from_peer", fromPeer)
                && MappedReflect.setObject(req, "TLRPC$TL_messages_forwardMessages", "to_peer", toPeer)
                && MappedReflect.setObject(req, "TLRPC$TL_messages_forwardMessages", "id", msgIds)
                && MappedReflect.setObject(req, "TLRPC$TL_messages_forwardMessages", "random_id", randomIds)
                && MappedReflect.setBoolean(req, "TLRPC$TL_messages_forwardMessages", "drop_author", true);
        if (!ok) return null;

        if (silent) {
            MappedReflect.setBoolean(req, "TLRPC$TL_messages_forwardMessages", "silent", true);
        }
        if (hideCaption) {
            MappedReflect.setBoolean(req, "TLRPC$TL_messages_forwardMessages", "drop_media_captions", true);
        }
        boolean topSet = topMsgId > 0
                && MappedReflect.setInt(req, "TLRPC$TL_messages_forwardMessages", "top_msg_id", topMsgId);
        boolean schedSet = scheduleDate > 0
                && MappedReflect.setInt(req, "TLRPC$TL_messages_forwardMessages", "schedule_date", scheduleDate);
        boolean repeatSet = schedSet && scheduleRepeat > 0
                && MappedReflect.setInt(req, "TLRPC$TL_messages_forwardMessages", "schedule_repeat_period", scheduleRepeat);

        int flags = computeForwardFlags(
                silent, true, hideCaption,
                topSet ? topMsgId : 0,
                schedSet ? scheduleDate : 0,
                repeatSet ? scheduleRepeat : 0,
                repeatSet);
        MappedReflect.setInt(req, "TLRPC$TL_messages_forwardMessages", "flags", flags);
        return req;
    }

    private static Object buildEditMessageRequest(
            Object toPeer,
            int msgId,
            String composedText,
            ArrayList<Object> entities,
            int scheduleDate,
            int scheduleRepeat) {
        Object req = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_EDIT_MESSAGE);
        if (req == null) return null;

        boolean ok = MappedReflect.setObject(req, "TLRPC$TL_messages_editMessage", "peer", toPeer)
                && MappedReflect.setInt(req, "TLRPC$TL_messages_editMessage", "id", msgId)
                && MappedReflect.setObject(req, "TLRPC$TL_messages_editMessage", "message", composedText);
        if (!ok) return null;

        boolean entsSet = entities != null && !entities.isEmpty()
                && MappedReflect.setObject(req, "TLRPC$TL_messages_editMessage", "entities", entities);
        boolean schedSet = scheduleDate > 0
                && MappedReflect.setInt(req, "TLRPC$TL_messages_editMessage", "schedule_date", scheduleDate);
        boolean repeatSet = schedSet && scheduleRepeat > 0
                && MappedReflect.setInt(req, "TLRPC$TL_messages_editMessage", "schedule_repeat_period", scheduleRepeat);

        int flags = computeEditFlags(
                entsSet,
                schedSet ? scheduleDate : 0,
                repeatSet ? scheduleRepeat : 0,
                repeatSet);
        if (!MappedReflect.setInt(req, "TLRPC$TL_messages_editMessage", "flags", flags)) {
            return null;
        }
        return req;
    }

    private static int extractAttributionMessageId(
            Object updatesRes, List<Long> sentRandomIds, int attrIdx) {
        Map<Long, Integer> byRandomId = new HashMap<>();
        List<Integer> orderedNewIds = new ArrayList<>();
        try {
            ArrayList<Object> list = MappedReflect.getList(updatesRes, "TLRPC$Updates", "updates");
            if (list != null) {
                for (Object upd : list) {
                    collectUpdateMessageIds(upd, byRandomId, orderedNewIds);
                }
            }
            Object singleUpd = MappedReflect.getObject(updatesRes, "TLRPC$Updates", "update");
            if (singleUpd != null) {
                collectUpdateMessageIds(singleUpd, byRandomId, orderedNewIds);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return selectAttributionMessageId(sentRandomIds, attrIdx, byRandomId, orderedNewIds);
    }

    private static void collectUpdateMessageIds(
            Object upd, Map<Long, Integer> byRandomId, List<Integer> orderedNewIds) {
        if (upd == null) return;
        if (ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_MESSAGE_ID, "TL_updateMessageID")) {
            int msgId = MappedReflect.getInt(upd, "TLRPC$TL_updateMessageID", "id", 0);
            long rndId = MappedReflect.getLong(upd, "TLRPC$TL_updateMessageID", "random_id", 0L);
            if (msgId > 0 && rndId != 0L) {
                byRandomId.put(rndId, msgId);
            }
            return;
        }
        if (ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_NEW_MESSAGE, "TL_updateNewMessage")
                || ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_NEW_CHANNEL_MESSAGE, "TL_updateNewChannelMessage")
                || ClassLoad.isTlInstance(upd, ClassNames.TL_UPDATE_NEW_SCHEDULED_MESSAGE, "TL_updateNewScheduledMessage")) {
            Object msg = extractMessageFromUpdate(upd);
            if (msg != null) {
                int msgId = MappedReflect.getInt(msg, "TLRPC$Message", "id", 0);
                if (msgId > 0) {
                    orderedNewIds.add(msgId);
                }
            }
        }
    }

    private static Object extractMessageFromUpdate(Object upd) {
        Object direct = MappedReflect.getObjectOptional(upd, "TLRPC$Update", "message");
        if (direct != null) return direct;
        Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
        if (msgCls == null) return null;
        for (Class<?> c = upd.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (msgCls.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        return f.get(upd);
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static int extractTopMsgId(Object replyToTopMsg) {
        if (replyToTopMsg == null) return 0;
        Object owner = ForwardAsCopyHelper.getOwner(replyToTopMsg);
        return owner != null ? MappedReflect.getInt(owner, "TLRPC$Message", "id", 0) : 0;
    }

    private static ArrayList<Long> generateUniqueRandomIds(int count) {
        ArrayList<Long> out = new ArrayList<>(count);
        Set<Long> seen = new HashSet<>(count);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            long val;
            do {
                val = rnd.nextLong();
            } while (val == 0L || !seen.add(val));
            out.add(val);
        }
        return out;
    }

    private static String extractTlErrorText(Object error) {
        if (error == null) return "";
        String mapped = MappedReflect.getString(error, "TL_error", "text");
        if (mapped != null) return mapped;
        for (Field f : error.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(error);
                    if (v != null) return v.toString();
                } catch (Throwable ignored) {}
            }
        }
        return error.toString();
    }
}
