package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

/** Resolves a missing checkpoint boundary through AutoMapped read-only history/replies RPCs. */
final class CheckpointHistoryLookup {
    interface Callback {
        void complete(CheckpointBoundary boundary);
    }

    private interface PageCallback {
        void complete(boolean success, CheckpointBoundary boundary);
    }

    private CheckpointHistoryLookup() {}

    static boolean isLookupEligible(ReadingCheckpoint cp) {
        return cp != null
                && cp.dialogId != 0L
                && cp.messageId > 0
                && !PrivacyContext.isEncryptedDialog(cp.dialogId)
                && cp.topicId >= 0L
                && cp.topicId <= Integer.MAX_VALUE;
    }

    static int computeOffsetId(int checkpointMsgId, boolean newer) {
        if (newer) return checkpointMsgId;
        return checkpointMsgId == Integer.MAX_VALUE ? checkpointMsgId : checkpointMsgId + 1;
    }

    static int computeAddOffset(boolean newer) {
        return newer ? -1 : 0;
    }

    static CheckpointBoundary pickBoundaryFromMessage(
            ReadingCheckpoint cp, int id, long group, boolean newer) {
        if (cp == null || id <= 0 || (newer ? id < cp.messageId : id > cp.messageId)) {
            return null;
        }
        return new CheckpointBoundary(id, group, newer && !cp.matchesMessage(id, group));
    }

    static void find(ReadingCheckpoint cp, Callback callback) {
        if (callback == null) return;
        if (!isLookupEligible(cp)) {
            MainThread.post(() -> callback.complete(null));
            return;
        }
        request(cp, false, (success, older) -> {
            if (!success) {
                callback.complete(null);
                return;
            }
            if (older == null || (cp.groupedId != 0L && older.group != cp.groupedId)) {
                request(cp, true, (newerSuccess, newer) -> {
                    if (newerSuccess && newer != null && cp.matchesMessage(newer.id, newer.group)) {
                        callback.complete(new CheckpointBoundary(newer.id, newer.group, false));
                    } else if (older != null) {
                        callback.complete(older);
                    } else {
                        callback.complete(newerSuccess ? newer : null);
                    }
                });
            } else {
                callback.complete(older);
            }
        });
    }

    private static void request(ReadingCheckpoint cp, boolean newer, PageCallback callback) {
        try {
            boolean topic = cp.topicId > 0L;
            String className = topic ? ClassNames.TL_MESSAGES_GET_REPLIES : ClassNames.TL_MESSAGES_GET_HISTORY;
            String fieldOwner = topic ? "TL_messages_getReplies" : "TL_messages_getHistory";

            Object peer = MessagesController.getInstance(cp.account).getInputPeer(cp.dialogId);
            if (peer == null) {
                MainThread.post(() -> callback.complete(false, null));
                return;
            }
            Class<?> reqCls = ClassLoad.getClass(className, Utils.classLoader, false);
            if (reqCls == null) {
                MainThread.post(() -> callback.complete(false, null));
                return;
            }
            Object req = ClassLoad.instantiateTlClass(reqCls, Obfuscate.getTlDiscriminator(className));
            if (req == null) {
                MainThread.post(() -> callback.complete(false, null));
                return;
            }
            Field peerField = MappedReflect.resolveField(reqCls, fieldOwner, "peer");
            if (peerField == null) {
                for (Field f : reqCls.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && f.getType().isInstance(peer)) {
                        f.setAccessible(true);
                        peerField = f;
                        break;
                    }
                }
            }
            if (peerField == null || !peerField.getType().isInstance(peer)) {
                MainThread.post(() -> callback.complete(false, null));
                return;
            }
            peerField.set(req, peer);

            if (topic && !MappedReflect.setInt(req, fieldOwner, "msg_id", (int) cp.topicId)) {
                MainThread.post(() -> callback.complete(false, null));
                return;
            }
            if (!MappedReflect.setInt(req, fieldOwner, "offset_id", computeOffsetId(cp.messageId, newer))
                    || !MappedReflect.setInt(req, fieldOwner, "offset_date", 0)
                    || !MappedReflect.setInt(req, fieldOwner, "add_offset", computeAddOffset(newer))
                    || !MappedReflect.setInt(req, fieldOwner, "limit", 1)) {
                MainThread.post(() -> callback.complete(false, null));
                return;
            }

            Object delegate = RequestDelegate.run((response, error) -> {
                CheckpointBoundary result = null;
                boolean valid = false;
                if (response != null && error == null) {
                    try {
                        List<Object> messages = new TLRPC.messages_Messages(response).getMessages();
                        if (messages != null) {
                            valid = true;
                            for (Object raw : messages) {
                                int id = MappedReflect.getInt(raw, "TLRPC$Message", "id", 0);
                                long group = MappedReflect.getLong(raw, "TLRPC$Message", "grouped_id", 0L);
                                CheckpointBoundary picked = pickBoundaryFromMessage(cp, id, group, newer);
                                if (picked != null) {
                                    result = picked;
                                    break;
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                        valid = false;
                    }
                }
                CheckpointBoundary found = result;
                boolean success = valid;
                MainThread.post(() -> callback.complete(success, found));
            });
            if (delegate == null
                    || ConnectionsManager.getInstance(cp.account).sendRequestWithId(req, delegate) < 0) {
                MainThread.post(() -> callback.complete(false, null));
            }
        } catch (Throwable ignored) {
            MainThread.post(() -> callback.complete(false, null));
        }
    }
}
