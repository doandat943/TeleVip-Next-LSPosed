package com.magiii.televipnext.features.messages.edits;

import android.app.Activity;
import android.text.TextUtils;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.xposed.pipelines.SendMessagePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.XposedCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.messages.deleted.DeletedMessageStorage;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
public class EditHistory {

    public static final int OPTION_EDIT_HISTORY = 8353847;

    private static final class PendingEditSnapshot {
        final long dialogId;
        final int msgId;
        final long senderId;
        final String newText;
        final String newMediaSummary;
        final String newMediaFingerprint;
        final boolean isChannel;

        PendingEditSnapshot(
                long dialogId,
                int msgId,
                long senderId,
                String newText,
                String newMediaSummary,
                String newMediaFingerprint,
                boolean isChannel) {
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.senderId = senderId;
            this.newText = newText != null ? newText : "";
            this.newMediaSummary = newMediaSummary != null ? newMediaSummary : "";
            this.newMediaFingerprint = newMediaFingerprint != null ? newMediaFingerprint : "";
            this.isChannel = isChannel;
        }
    }

    private static final class PreviousMessageSnapshot {
        final String text;
        final String mediaSummary;
        final String mediaFingerprint;
        final Object rawMsg;

        PreviousMessageSnapshot(String text, String mediaSummary, String mediaFingerprint, Object rawMsg) {
            this.text = text != null ? text : "";
            this.mediaSummary = mediaSummary != null ? mediaSummary : "";
            this.mediaFingerprint = mediaFingerprint != null ? mediaFingerprint : "";
            this.rawMsg = rawMsg;
        }
    }

    private static final long SYNTHETIC_EDIT_SUPPRESS_TTL_MS = 15_000L;
    private static final ConcurrentHashMap<String, PreviousMessageSnapshot> pendingSelfEdits = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> syntheticEditSuppressUntilMs = new ConcurrentHashMap<>();

    public static void suppressSyntheticEdit(int account, long dialogId, int msgId) {
        suppressSyntheticEditAt(account, dialogId, msgId, System.currentTimeMillis());
    }

    static void suppressSyntheticEditAt(int account, long dialogId, int msgId, long nowMs) {
        if (dialogId == 0L || msgId <= 0) return;
        if (syntheticEditSuppressUntilMs.size() > 32) {
            syntheticEditSuppressUntilMs.entrySet().removeIf(e -> e.getValue() == null || e.getValue() < nowMs);
        }
        syntheticEditSuppressUntilMs.put(account + ":" + dialogId + ":" + msgId, nowMs + SYNTHETIC_EDIT_SUPPRESS_TTL_MS);
    }

    static boolean isSyntheticEditSuppressed(int account, long dialogId, int msgId) {
        return isSyntheticEditSuppressedAt(account, dialogId, msgId, System.currentTimeMillis());
    }

    static boolean isSyntheticEditSuppressedAt(int account, long dialogId, int msgId, long nowMs) {
        if (syntheticEditSuppressUntilMs.isEmpty() || dialogId == 0L || msgId <= 0) return false;
        String key = account + ":" + dialogId + ":" + msgId;
        Long until = syntheticEditSuppressUntilMs.get(key);
        if (until == null) return false;
        if (nowMs <= until) return true;
        syntheticEditSuppressUntilMs.remove(key, until);
        return false;
    }

    static void clearSyntheticEditSuppressionsForTest() {
        syntheticEditSuppressUntilMs.clear();
    }

    public static boolean isEnable = false;

    public static boolean hasEditHistoryForMessage(Object rawMsgObj, int account) {
        if (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable() || rawMsgObj == null) {
            return false;
        }
        MessageObject messageObject = new MessageObject(rawMsgObj);
        TLRPC.Message message = messageObject.getMessageOwner();
        if (message == null || message.get_Message() == null) return false;
        int msgId = message.getId();
        if (msgId <= 0) return false;
        long dialogId = resolveDialogId(message.get_Message());
        if (dialogId == 0L) return false;
        VaultDatabase db = VaultDatabase.getInstance();
        return db != null && db.hasEditHistoryFast(account, dialogId, msgId);
    }

    public static void openEditHistoryForMessage(Object rawMsgObj, int account) {
        if (rawMsgObj == null) return;
        MessageObject messageObject = new MessageObject(rawMsgObj);
        TLRPC.Message message = messageObject.getMessageOwner();
        if (message == null || message.get_Message() == null) return;
        int msgId = message.getId();
        if (msgId <= 0) return;
        long dialogId = resolveDialogId(message.get_Message());
        if (dialogId == 0L) return;
        String currentText = getMsgText(message.get_Message());
        long currentDateMillis = 0L;
        int editSec = MappedReflect.getInt(message.get_Message(), "edit_date", 0);
        if (editSec <= 0) editSec = getMsgDate(message.get_Message());
        if (editSec > 0) currentDateMillis = editSec * 1000L;
        openEditHistory(Utils.getCurrentActivity(), account, dialogId, msgId,
                currentText, currentDateMillis, null);
    }

    public static void init() {
        VaultDatabase.warmCacheAsync();
        DeletedMessageStorage.scheduleStartupVaultTtlPruneIfNeeded();
        try {
            if (isEnable) return;
            isEnable = true;

            Class<?> mcClass = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
            if (mcClass != null) {
                String processUpdatesMethod = Obfuscate.getMethodName("MessagesController", "processUpdateArray");
                XposedCompat.hookAllMethods(mcClass, processUpdatesMethod, new BaseMethodHook() {
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            if (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable()) {
                                return;
                            }
                            if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof ArrayList)) {
                                return;
                            }
                            ArrayList<Object> updates = (ArrayList<Object>) param.args[0];
                            if (updates == null || updates.isEmpty()) return;

                            MessagesStorage ms = param.thisObject != null
                                    ? new MessagesController(param.thisObject).getMessagesStorage() : null;
                            int account = ms != null ? ms.getCurrentAccount() : UserConfig.getSelectedAccount();
                            for (Object update : updates) {
                                if (update == null) continue;
                                Object rawNewMsg = extractEditUpdateMessage(update);
                                if (rawNewMsg == null) continue;

                                int msgId = getMsgId(rawNewMsg);
                                long dialogId = resolveDialogId(rawNewMsg);
                                String newText = getMsgText(rawNewMsg);
                                String newMediaSummary = DeletedMessageStorage.describeMessageMedia(rawNewMsg);
                                String newMediaFp = computeMediaFingerprint(rawNewMsg, newMediaSummary);
                                long senderId = resolveSenderId(account, rawNewMsg, dialogId);
                                if (msgId > 0 && dialogId != 0L && (newText != null || !newMediaFp.isEmpty())) {
                                    if (isSyntheticEditSuppressed(account, dialogId, msgId)) {
                                        continue;
                                    }
                                    capturePreviousMessageVersion(
                                            account, dialogId, msgId, senderId,
                                            newText != null ? newText : "",
                                            newMediaSummary, newMediaFp,
                                            isChannelMessage(rawNewMsg), false);
                                }
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                });
            }

            Class<?> storageClass = ClassLoad.getClass(ClassNames.MESSAGES_STORAGE);
            if (storageClass != null) {
                String putMessagesMethod = Obfuscate.getMethodName("MessagesStorage", "putMessages");
                XposedCompat.hookAllMethods(storageClass, putMessagesMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            if (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable()) {
                                return;
                            }
                            if (param.args == null || param.thisObject == null) return;

                            boolean hasEditLoadType = false;
                            Object messagesObj = null;
                            Class<?> tlMsgsClass = ClassLoad.getClass(ClassNames.TL_MESSAGES_MESSAGES, Utils.classLoader, false);
                            for (Object arg : param.args) {
                                if (arg instanceof Integer && ((Integer) arg) == -2) {
                                    hasEditLoadType = true;
                                } else if (arg != null && tlMsgsClass != null && tlMsgsClass.isInstance(arg)) {
                                    messagesObj = arg;
                                }
                            }
                            if (!hasEditLoadType || messagesObj == null) return;

                            ArrayList<Object> msgList = new TLRPC.messages_Messages(messagesObj).getMessages();
                            if (msgList == null || msgList.isEmpty()) return;

                            final MessagesStorage messagesStorage = new MessagesStorage(param.thisObject);
                            final int account = messagesStorage.getCurrentAccount();

                            List<PendingEditSnapshot> snapshots = new ArrayList<>(msgList.size());
                            for (Object rawMsg : msgList) {
                                if (rawMsg == null) continue;
                                int msgId = getMsgId(rawMsg);
                                long dialogId = resolveDialogId(rawMsg);
                                String newText = getMsgText(rawMsg);
                                String newMediaSummary = DeletedMessageStorage.describeMessageMedia(rawMsg);
                                String newMediaFp = computeMediaFingerprint(rawMsg, newMediaSummary);
                                if (msgId <= 0 || dialogId == 0L || (newText == null && newMediaFp.isEmpty())) continue;
                                if (isSyntheticEditSuppressed(account, dialogId, msgId)) continue;
                                snapshots.add(new PendingEditSnapshot(
                                        dialogId, msgId, resolveSenderId(account, rawMsg, dialogId),
                                        newText != null ? newText : "",
                                        newMediaSummary, newMediaFp,
                                        isChannelMessage(rawMsg)));
                            }
                            if (snapshots.isEmpty()) return;

                            postStorageTask(messagesStorage, () -> {
                                try {
                                    SQLiteDatabase sqLiteDatabase = messagesStorage.getDatabase();
                                    if (sqLiteDatabase == null) return;
                                    for (PendingEditSnapshot s : snapshots) {
                                        PreviousMessageSnapshot oldSnap = readPreviousMessageSnapshot(
                                                sqLiteDatabase, s.dialogId, s.msgId, s.isChannel);
                                        if (oldSnap != null && shouldRecordEdit(
                                                oldSnap.text, s.newText, oldSnap.mediaFingerprint, s.newMediaFingerprint)) {
                                            String oldMediaPath = "";
                                            if (!oldSnap.mediaFingerprint.equals(s.newMediaFingerprint) && oldSnap.rawMsg != null) {
                                                oldMediaPath = VaultMediaStore.backupEditMediaForMessage(
                                                        account, s.dialogId, s.msgId, oldSnap.rawMsg);
                                            }
                                            persistEditToVault(account, s.dialogId, s.msgId, s.senderId,
                                                    oldSnap.text, s.newText, s.isChannel,
                                                    oldSnap.mediaSummary, s.newMediaSummary, oldMediaPath);
                                        }
                                    }
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                            });
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                });
            }

            SendMessagePipeline.register("save_edits_send_params", SendMessagePipeline.PRIORITY_SAVE_EDITS, ctx -> {
                try {
                    if (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable()) {
                        return;
                    }
                    Object params = ctx.sendParams;
                    Object editingMsgObj = MappedReflect.getObjectOptional(params, "SendMessageParams", "editingMessageObject");
                    if (editingMsgObj == null) return;

                    TLRPC.Message owner = new MessageObject(editingMsgObj).getMessageOwner();
                    if (owner == null || owner.get_Message() == null) return;

                    Object rawOwner = owner.get_Message();
                    int msgId = owner.getId();
                    long dialogId = resolveDialogId(rawOwner);
                    String oldText = safeString(getMsgText(rawOwner));
                    String oldMediaSummary = DeletedMessageStorage.describeMessageMedia(rawOwner);
                    String oldMediaFp = computeMediaFingerprint(rawOwner, oldMediaSummary);
                    String newText = MappedReflect.getString(params, "SendMessageParams", "message");
                    if (newText == null) {
                        newText = MappedReflect.getString(params, "SendMessageParams", "caption");
                    }
                    String safeNewText = newText != null ? newText : "";

                    if (msgId > 0 && dialogId != 0L && shouldRecordEdit(oldText, safeNewText, oldMediaFp, oldMediaFp)) {
                        long senderId = resolveSenderId(ctx.account, rawOwner, dialogId);
                        persistEditToVault(ctx.account, dialogId, msgId, senderId,
                                oldText, safeNewText, isChannelMessage(rawOwner),
                                oldMediaSummary, oldMediaSummary, "");
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            });

            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass != null) {

                String editMsgName = Obfuscate.getMethodName("SendMessagesHelper", "editMessage");
                if (TextUtils.isEmpty(editMsgName)) {
                    editMsgName = "editMessage";
                }
                XposedCompat.hookAllMethods(smhClass, editMsgName, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        try {
                            if (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable()) {
                                return;
                            }
                            if (param.args == null || param.args.length == 0 || param.args[0] == null) {
                                return;
                            }
                            Class<?> moCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
                            if (moCls != null && !moCls.isInstance(param.args[0])) {
                                return;
                            }
                            TLRPC.Message owner = new MessageObject(param.args[0]).getMessageOwner();
                            if (owner == null || owner.get_Message() == null) return;

                            Object rawOwner = owner.get_Message();
                            int msgId = owner.getId();
                            long dialogId = resolveDialogId(rawOwner);
                            if (msgId <= 0 || dialogId == 0L) return;

                            int resolvedAcc = MessagesStorage.resolveAccountFromController(param.thisObject);
                            int account = resolvedAcc >= 0 ? resolvedAcc : UserConfig.getSelectedAccount();
                            boolean isChannel = isChannelMessage(rawOwner);
                            String ownerTextBefore = safeString(getMsgText(rawOwner));
                            String ownerMediaBefore = DeletedMessageStorage.describeMessageMedia(rawOwner);
                            String ownerFpBefore = computeMediaFingerprint(rawOwner, ownerMediaBefore);
                            PreviousMessageSnapshot preOwnerSnap = new PreviousMessageSnapshot(
                                    ownerTextBefore, ownerMediaBefore, ownerFpBefore, rawOwner);

                            param.setObjectExtra("editAccount", account);
                            param.setObjectExtra("editDialogId", dialogId);
                            param.setObjectExtra("editMsgId", msgId);
                            param.setObjectExtra("editRawOwner", rawOwner);
                            param.setObjectExtra("editIsChannel", isChannel);
                            param.setObjectExtra("editPreOwnerSnap", preOwnerSnap);

                            final MessagesStorage ms = MessagesStorage.getInstance(account);
                            if (ms != null) {
                                postStorageTask(ms, () -> {
                                    try {
                                        SQLiteDatabase db = ms.getDatabase();
                                        PreviousMessageSnapshot preDb = db != null
                                                ? readPreviousMessageSnapshot(db, dialogId, msgId, isChannel) : null;
                                        PreviousMessageSnapshot best = (preDb != null
                                                && (!preDb.text.isEmpty() || !preDb.mediaFingerprint.isEmpty()))
                                                ? preDb : preOwnerSnap;
                                        if (!best.text.isEmpty() || !best.mediaFingerprint.isEmpty()) {
                                            if (pendingSelfEdits.size() > 64) {
                                                pendingSelfEdits.clear();
                                            }
                                            pendingSelfEdits.put(account + ":" + dialogId + ":" + msgId, best);
                                        }
                                    } catch (Throwable t) {
                                        Logger.e(t);
                                    }
                                });
                            } else if (!preOwnerSnap.text.isEmpty() || !preOwnerSnap.mediaFingerprint.isEmpty()) {
                                if (pendingSelfEdits.size() > 64) {
                                    pendingSelfEdits.clear();
                                }
                                pendingSelfEdits.put(account + ":" + dialogId + ":" + msgId, preOwnerSnap);
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        try {
                            if (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable()) {
                                return;
                            }
                            Object accObj = param.getObjectExtra("editAccount");
                            Object didObj = param.getObjectExtra("editDialogId");
                            Object midObj = param.getObjectExtra("editMsgId");
                            Object rawOwner = param.getObjectExtra("editRawOwner");
                            if (!(didObj instanceof Long) || !(midObj instanceof Integer) || rawOwner == null) {
                                return;
                            }
                            int account = accObj instanceof Integer ? (Integer) accObj : UserConfig.getSelectedAccount();
                            long dialogId = (Long) didObj;
                            int msgId = (Integer) midObj;
                            boolean isChannel = Boolean.TRUE.equals(param.getObjectExtra("editIsChannel"));
                            Object preObj = param.getObjectExtra("editPreOwnerSnap");
                            PreviousMessageSnapshot preOwnerSnap = preObj instanceof PreviousMessageSnapshot
                                    ? (PreviousMessageSnapshot) preObj : null;
                            String ownerTextAfter = safeString(getMsgText(rawOwner));
                            String ownerMediaAfter = DeletedMessageStorage.describeMessageMedia(rawOwner);
                            String ownerFpAfter = computeMediaFingerprint(rawOwner, ownerMediaAfter);
                            long senderId = resolveSenderId(account, rawOwner, dialogId);
                            String key = account + ":" + dialogId + ":" + msgId;

                            MessagesStorage ms = MessagesStorage.getInstance(account);
                            Runnable commitTask = () -> {
                                PreviousMessageSnapshot captured = pendingSelfEdits.get(key);
                                PreviousMessageSnapshot oldSnap = captured != null ? captured : preOwnerSnap;
                                if (oldSnap != null && shouldRecordEdit(
                                        oldSnap.text, ownerTextAfter, oldSnap.mediaFingerprint, ownerFpAfter)) {
                                    pendingSelfEdits.remove(key);
                                    String oldMediaPath = "";
                                    if (!oldSnap.mediaFingerprint.equals(ownerFpAfter) && oldSnap.rawMsg != null) {
                                        oldMediaPath = VaultMediaStore.backupEditMediaForMessage(
                                                account, dialogId, msgId, oldSnap.rawMsg);
                                    }
                                    persistEditToVault(account, dialogId, msgId, senderId,
                                            oldSnap.text, ownerTextAfter, isChannel,
                                            oldSnap.mediaSummary, ownerMediaAfter, oldMediaPath);
                                }
                            };
                            if (ms != null) {
                                postStorageTask(ms, commitTask);
                            } else {
                                commitTask.run();
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                });
            }

            OutgoingRpcPipeline.register("save_edits_rpc", OutgoingRpcPipeline.PRIORITY_SAVE_EDITS, ctx -> {
                try {
                    if (ConfigManager.editHistory == null || !ConfigManager.editHistory.isEnable()) {
                        return;
                    }
                    Object req = ctx.request;
                    if (ClassLoad.isTlInstance(req, "org.telegram.tgnet.TLRPC$TL_messages_editMessage", "TL_messages_editMessage")) {
                        int msgId = MappedReflect.getInt(req, "TLRPC$TL_messages_editMessage", "id");
                        String newText = MappedReflect.getString(req, "TLRPC$TL_messages_editMessage", "message");
                        Object peer = MappedReflect.getObject(req, "TLRPC$TL_messages_editMessage", "peer");
                        long dialogId = resolveInputPeerDialogId(peer);
                        boolean isChannel = peer != null && MappedReflect.getLong(peer, "TLRPC$InputPeer", "channel_id") != 0L;
                        if (msgId > 0 && dialogId != 0L && newText != null) {
                            long selfId = resolveClientUserId(ctx.account);
                            capturePreviousMessageVersion(
                                    ctx.account, dialogId, msgId, selfId, newText, null, null, isChannel, true);
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Loads the stored edit timeline from {@link VaultDatabase} on the background storage queue
     * and presents {@link EditHistorySheet} on the main thread (shared by in-chat menu & VaultSheet).
     */
    public static void openEditHistory(
            final Activity activity,
            final int account,
            final long dialogId,
            final int msgId,
            final String liveCurrentText,
            final long liveCurrentDateMillis,
            final Runnable onJump) {
        if (activity == null || activity.isFinishing() || dialogId == 0L || msgId <= 0) return;
        ModuleStorage.getStorage().post(() -> {
            VaultDatabase db = VaultDatabase.getInstance();
            if (db == null) return;
            List<VaultModels.EditedRecord> records = db.getEditVersions(account, dialogId, msgId);
            final List<EditHistorySheet.VersionEntry> entries = buildVersionEntries(
                    records, liveCurrentText, liveCurrentDateMillis);
            if (entries.isEmpty()) return;

            String title = Translator.get(Keys.EditsHistory);
            if (TextUtils.isEmpty(title)) title = "Edits History";
            final String finalTitle = title;

            MainThread.post(() -> {
                if (activity.isFinishing()) return;
                try {
                    EditHistorySheet.show(activity, finalTitle, msgId, entries, onJump);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            });
        });
    }

    /**
     * Pure-Java timeline builder turning ordered {@link VaultModels.EditedRecord} transitions into
     * chronological {@link EditHistorySheet.VersionEntry} items for display & diffing.
     */
    public static List<EditHistorySheet.VersionEntry> buildVersionEntries(
            List<VaultModels.EditedRecord> records,
            String liveCurrentText,
            long liveCurrentDateMillis) {
        List<EditHistorySheet.VersionEntry> entries = new ArrayList<>();
        if (records == null || records.isEmpty()) {
            if (liveCurrentText != null && !liveCurrentText.isEmpty()) {
                entries.add(new EditHistorySheet.VersionEntry(
                        1, liveCurrentText, formatHistoryDate(liveCurrentDateMillis), true));
            }
            return entries;
        }

        for (int i = 0; i < records.size(); i++) {
            VaultModels.EditedRecord r = records.get(i);
            if (r == null) continue;
            if (r.oldText.isEmpty() && r.oldMediaSummary.isEmpty() && r.newMediaSummary.isEmpty() && r.oldMediaPath.isEmpty()) {
                continue;
            }
            entries.add(new EditHistorySheet.VersionEntry(
                    entries.size() + 1, r.oldText, formatHistoryDate(r.editedAtMs), false,
                    r.oldMediaSummary, r.oldMediaPath));
        }

        VaultModels.EditedRecord last = records.get(records.size() - 1);
        String resolvedCurrent = (liveCurrentText != null && !liveCurrentText.isEmpty())
                ? liveCurrentText
                : (last != null ? last.currentText : "");
        String resolvedMedia = (last != null && !last.newMediaSummary.isEmpty())
                ? last.newMediaSummary
                : (last != null ? last.oldMediaSummary : "");
        long resolvedDate = (liveCurrentText != null && !liveCurrentText.isEmpty() && liveCurrentDateMillis > 0L)
                ? liveCurrentDateMillis
                : (last != null ? last.editedAtMs : 0L);

        boolean hasCurrentContent = (resolvedCurrent != null && !resolvedCurrent.isEmpty()) || !resolvedMedia.isEmpty();
        if (hasCurrentContent) {
            EditHistorySheet.VersionEntry tail = entries.isEmpty() ? null : entries.get(entries.size() - 1);
            String safeResolved = resolvedCurrent != null ? resolvedCurrent : "";
            boolean matchesTail = tail != null
                    && safeResolved.equals(tail.text)
                    && resolvedMedia.equals(tail.mediaSummary);
            if (!matchesTail) {
                entries.add(new EditHistorySheet.VersionEntry(
                        entries.size() + 1, safeResolved, formatHistoryDate(resolvedDate), true,
                        resolvedMedia, ""));
            }
        }
        return entries;
    }

    public static String formatHistoryDate(long millis) {
        if (millis <= 0L) return "";
        try {
            String formatted = ConverterCalendar.formatDate(millis);
            if (formatted != null && !formatted.trim().isEmpty()) {
                return formatted.trim();
            }
        } catch (Throwable ignored) {}
        boolean seconds = false;
        try {
            seconds = MessageTimeConfig.load().hasSecondsInPattern();
        } catch (Throwable ignored) {}
        String pattern = seconds ? "yyyy-MM-dd HH:mm:ss" : "yyyy-MM-dd HH:mm";
        SimpleDateFormat sdf = new SimpleDateFormat(pattern, Translator.getCurrentLocale());
        sdf.setTimeZone(MessageTimeConfig.resolveTimeZone());
        return sdf.format(new Date(millis));
    }

    private static void persistEditToVault(
            int account,
            long dialogId,
            int msgId,
            long senderId,
            String oldText,
            String currentText,
            boolean isChannel,
            String oldMediaSummary,
            String newMediaSummary,
            String oldMediaPath) {
        VaultDatabase db = VaultDatabase.getInstance();
        if (db == null) return;
        String senderName = DeletedMessageStorage.resolvePeerTitleForAccount(account, senderId);
        String dialogTitle = DeletedMessageStorage.resolvePeerTitleForAccount(account, dialogId);
        db.recordEditAsync(account, dialogId, msgId, senderId, senderName, dialogTitle,
                oldText, currentText, isChannel, oldMediaSummary, newMediaSummary, oldMediaPath);
    }

    public static boolean shouldRecordEdit(String oldText, String newText) {
        return oldText != null && !oldText.isEmpty() && newText != null && !oldText.equals(newText);
    }

    /**
     * Checks whether a message edit transition should be recorded, including caption clearing on
     * media messages ({@code "caption" -> ""}) and media replacement without text changes.
     */
    public static boolean shouldRecordEdit(
            String oldText, String newText, String oldMediaKey, String newMediaKey) {
        String o = oldText != null ? oldText : "";
        String c = newText != null ? newText : "";
        String om = oldMediaKey != null ? oldMediaKey : "";
        String nm = newMediaKey != null ? newMediaKey : "";
        boolean hasMedia = !om.isEmpty() || !nm.isEmpty();
        if (hasMedia) {
            return !o.equals(c) || !om.equals(nm);
        }
        return !o.isEmpty() && !o.equals(c);
    }

    private static String computeMediaFingerprint(Object rawMsg, String mediaSummary) {
        if (rawMsg == null) return "";
        Object media = MappedReflect.getObject(rawMsg, "TLRPC$Message", "media");
        if (media == null || ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty")) {
            return "";
        }
        String summary = (mediaSummary != null && !mediaSummary.isEmpty())
                ? mediaSummary : DeletedMessageStorage.describeMessageMedia(rawMsg);
        if (summary.isEmpty()) return "";
        long id = 0L;
        Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
        if (photo != null) {
            id = MappedReflect.getLong(photo, "TLRPC$Photo", "id", 0L);
        } else {
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null) {
                id = MappedReflect.getLong(doc, "TLRPC$Document", "id", 0L);
            }
        }
        return summary + "#" + id;
    }

    private static void capturePreviousMessageVersion(
            int account,
            long dialogId,
            int msgId,
            long senderId,
            String newText,
            String newMediaSummary,
            String newMediaFp,
            boolean isChannel,
            boolean checkPendingFirst) {
        if (newText == null) return;
        final MessagesStorage messagesStorage;
        try {
            messagesStorage = MessagesStorage.getInstance(account);
        } catch (Throwable t) {
            Logger.e(t);
            return;
        }
        if (messagesStorage == null) return;

        Runnable task = () -> {
            try {
                PreviousMessageSnapshot oldSnap = checkPendingFirst
                        ? pendingSelfEdits.remove(account + ":" + dialogId + ":" + msgId) : null;
                if (oldSnap == null || (oldSnap.text.isEmpty() && oldSnap.mediaFingerprint.isEmpty())) {
                    SQLiteDatabase sqLiteDatabase = messagesStorage.getDatabase();
                    if (sqLiteDatabase == null) return;
                    oldSnap = readPreviousMessageSnapshot(sqLiteDatabase, dialogId, msgId, isChannel);
                }
                if (oldSnap == null) return;
                String targetNewMedia = newMediaSummary != null ? newMediaSummary : oldSnap.mediaSummary;
                String targetNewFp = newMediaFp != null ? newMediaFp : oldSnap.mediaFingerprint;
                if (shouldRecordEdit(oldSnap.text, newText, oldSnap.mediaFingerprint, targetNewFp)) {
                    String oldMediaPath = "";
                    if (!oldSnap.mediaFingerprint.equals(targetNewFp) && oldSnap.rawMsg != null) {
                        oldMediaPath = VaultMediaStore.backupEditMediaForMessage(
                                account, dialogId, msgId, oldSnap.rawMsg);
                    }
                    persistEditToVault(account, dialogId, msgId, senderId,
                            oldSnap.text, newText, isChannel,
                            oldSnap.mediaSummary, targetNewMedia, oldMediaPath);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        };

        postStorageTask(messagesStorage, task);
    }

    private static void postStorageTask(MessagesStorage messagesStorage, Runnable task) {
        if (messagesStorage == null || task == null) return;
        try {
            DispatchQueue queue = messagesStorage.getStorageQueue();
            if (queue != null && queue.postRunnable(task)) {
                return;
            }
        } catch (Throwable ignored) {}
        Logger.w("EditHistory: storageQueue unavailable, skipping SQLite task");
    }

    private static PreviousMessageSnapshot readPreviousMessageSnapshot(
            SQLiteDatabase sqLiteDatabase, long dialogId, int msgId, boolean isChannel) {
        PreviousMessageSnapshot snap = queryMessageSnapshot(sqLiteDatabase,
                String.format(Locale.US, "SELECT data FROM messages_v2 WHERE mid = %d AND uid = %d", msgId, dialogId));
        if (snap != null) return snap;

        snap = queryMessageSnapshot(sqLiteDatabase,
                String.format(Locale.US, "SELECT data FROM messages_topics WHERE mid = %d AND uid = %d", msgId, dialogId));
        if (snap != null) return snap;

        if (!isChannel) {
            snap = queryMessageSnapshot(sqLiteDatabase,
                    String.format(Locale.US, "SELECT data FROM messages_v2 WHERE mid = %d AND is_channel = 0 LIMIT 1", msgId));
        }
        return snap;
    }

    private static PreviousMessageSnapshot queryMessageSnapshot(SQLiteDatabase sqLiteDatabase, String sql) {
        SQLiteCursor cursor = null;
        try {
            cursor = sqLiteDatabase.queryFinalized(sql, new Object[]{});
            if (cursor != null && cursor.next()) {
                NativeByteBuffer data = cursor.byteBufferValue(0);
                if (data != null && data.nativeByteBuffer != null) {
                    try {
                        TLRPC.Message oldMessage = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                        if (oldMessage != null && oldMessage.get_Message() != null) {
                            Object raw = oldMessage.get_Message();
                            String text = safeString(getMsgText(raw));
                            String mediaSummary = DeletedMessageStorage.describeMessageMedia(raw);
                            String fp = computeMediaFingerprint(raw, mediaSummary);
                            return new PreviousMessageSnapshot(text, mediaSummary, fp, raw);
                        }
                    } finally {
                        try {
                            data.reuse();
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (cursor != null) {
                try {
                    cursor.dispose();
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static String safeString(String s) {
        return s != null ? s : "";
    }

    private static boolean isChannelMessage(Object rawMsg) {
        Object peerId = getMsgPeerId(rawMsg);
        return peerId != null && MappedReflect.getLong(peerId, "TLRPC$Peer", "channel_id") != 0L;
    }

    private static long resolveDialogId(Object rawMsg) {
        if (rawMsg == null) return 0L;
        try {
            long did = MessageObject.getDialogId(new TLRPC.Message(rawMsg));
            if (did != 0L) return did;
        } catch (Throwable ignored) {}

        long did = MappedReflect.getLong(rawMsg, MappingKeys.OWNER_TLRPC_MESSAGE, MappingKeys.FIELD_DIALOG_ID);
        if (did != 0L) return did;

        return TLRPC.Peer.toDialogId(getMsgPeerId(rawMsg));
    }

    private static long resolveSenderId(int account, Object rawMsg, long dialogId) {
        if (rawMsg != null) {
            long peerDialogId = TLRPC.Peer.toDialogId(MappedReflect.getObject(rawMsg, "TLRPC$Message", "from_id"));
            if (peerDialogId != 0L) return peerDialogId;
            int flags = MappedReflect.getInt(rawMsg, "TLRPC$Message", "flags");
            if ((flags & 2) != 0) {
                long selfId = resolveClientUserId(account);
                if (selfId != 0L) return selfId;
            }
        }
        return dialogId > 0L ? dialogId : 0L;
    }

    private static long resolveClientUserId(int account) {
        try {
            UserConfig uc = UserConfig.getInstance(account);
            if (uc != null && uc.get_UserConfig() != null) {
                return uc.getClientUserId();
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static Object extractEditUpdateMessage(Object update) {
        if (ClassLoad.isTlInstance(update, ClassNames.TL_UPDATE_EDIT_MESSAGE, "TL_updateEditMessage")) {
            return MappedReflect.getObject(update, "TL_update$TL_updateEditMessage", "message");
        }
        if (ClassLoad.isTlInstance(update, ClassNames.TL_UPDATE_EDIT_CHANNEL_MESSAGE, "TL_updateEditChannelMessage")) {
            return MappedReflect.getObject(update, "TL_update$TL_updateEditChannelMessage", "message");
        }
        return null;
    }

    private static int getMsgId(Object rawMsg) {
        return MappedReflect.getInt(rawMsg, "TLRPC$Message", "id");
    }

    private static String getMsgText(Object rawMsg) {
        return MappedReflect.getString(rawMsg, "TLRPC$Message", "message");
    }

    private static int getMsgDate(Object rawMsg) {
        return MappedReflect.getInt(rawMsg, "TLRPC$Message", "date");
    }

    private static Object getMsgPeerId(Object rawMsg) {
        return MappedReflect.getObject(rawMsg, "TLRPC$Message", "peer_id");
    }

    private static long resolveInputPeerDialogId(Object inputPeer) {
        if (inputPeer == null) return 0L;
        long cid = MappedReflect.getLong(inputPeer, "TLRPC$InputPeer", "channel_id");
        if (cid != 0L) return -cid;
        long gid = MappedReflect.getLong(inputPeer, "TLRPC$InputPeer", "chat_id");
        if (gid != 0L) return -gid;
        long uid = MappedReflect.getLong(inputPeer, "TLRPC$InputPeer", "user_id");
        if (uid != 0L) return uid;
        if (inputPeer.getClass().getSimpleName().contains("Self")) {
            return resolveClientUserId(UserConfig.getSelectedAccount());
        }
        return 0L;
    }
}
