package com.magiii.televipnext.features.messages.deleted;

import android.text.TextUtils;
import android.util.SparseArray;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.features.chats.ForumTopicsHelper;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLitePreparedStatement;
import com.magiii.televipnext.telegram.virtuals.androidx.LongSparseArray;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;

public class DeletedMessageStorage {

    public interface ClearCallback {
        void onComplete(int count);
    }

    private static final class PatchedRow {
        final long uid;
        final int mid;
        final byte[] data;

        PatchedRow(long uid, int mid, byte[] data) {
            this.uid = uid;
            this.mid = mid;
            this.data = data;
        }
    }

    private static void commitTableWritesInTransaction(
            SQLiteDatabase db,
            String table,
            List<PatchedRow> patchedRows,
            List<long[]> rowsToDelete,
            boolean logErrors) {
        boolean hasPatches = patchedRows != null && !patchedRows.isEmpty();
        boolean hasDeletes = rowsToDelete != null && !rowsToDelete.isEmpty();
        if (db == null || (!hasPatches && !hasDeletes)) return;

        boolean inTx = db.beginTransaction();
        try {
            if (hasPatches) {
                SQLitePreparedStatement state = null;
                try {
                    state = db.executeFast("UPDATE " + table + " SET data = ? WHERE uid = ? AND mid = ?");
                    if (state != null) {
                        for (PatchedRow row : patchedRows) {
                            NativeByteBuffer nbb = NativeByteBuffer.fromBytes(row.data);
                            if (nbb == null) continue;
                            try {
                                state.requery();
                                state.bindByteBuffer(1, nbb);
                                state.bindLong(2, row.uid);
                                state.bindInteger(3, row.mid);
                                state.step();
                            } catch (Throwable e) {
                                if (logErrors) Logger.e(e);
                            } finally {
                                try { nbb.reuse(); } catch (Throwable ignored) {}
                            }
                        }
                    }
                } catch (Throwable e) {
                    if (logErrors) Logger.e(e);
                } finally {
                    if (state != null) {
                        try { state.dispose(); } catch (Throwable ignored) {}
                    }
                }
            }
            if (hasDeletes) {
                SQLitePreparedStatement delState = null;
                try {
                    delState = db.executeFast("DELETE FROM " + table + " WHERE uid = ? AND mid = ?");
                    if (delState != null) {
                        for (long[] row : rowsToDelete) {
                            try {
                                delState.requery();
                                delState.bindLong(1, row[0]);
                                delState.bindInteger(2, (int) row[1]);
                                delState.step();
                            } catch (Throwable e) {
                                if (logErrors) Logger.e(e);
                            }
                        }
                    }
                } catch (Throwable e) {
                    if (logErrors) Logger.e(e);
                } finally {
                    if (delState != null) {
                        try { delState.dispose(); } catch (Throwable ignored) {}
                    }
                }
            }
        } finally {
            if (inTx) db.commitTransaction();
        }
    }

    static final String[] SHARED_MEDIA_ROW_TABLES = {"media_v4", "media_topics"};
    static final String[] SHARED_MEDIA_COUNT_TABLES = {"media_counts_v2", "media_counts_topics"};

    static List<long[]> collectMediaDeleteRows(Map<Long, ArrayList<Integer>> deletedByDialog) {
        List<long[]> rows = new ArrayList<>();
        if (deletedByDialog == null || deletedByDialog.isEmpty()) return rows;
        Set<String> seen = new HashSet<>();
        for (Map.Entry<Long, ArrayList<Integer>> entry : deletedByDialog.entrySet()) {
            Long uidObj = entry.getKey();
            if (uidObj == null || uidObj == 0L) continue;
            long uid = uidObj;
            ArrayList<Integer> mids = entry.getValue();
            if (mids == null || mids.isEmpty()) continue;
            for (Integer midObj : mids) {
                if (midObj == null || midObj <= 0) continue;
                int mid = midObj;
                if (seen.add(uid + "#" + mid)) {
                    rows.add(new long[]{uid, mid});
                }
            }
        }
        return rows;
    }

    private static void deleteSharedMediaRowsAfterDelete(
            SQLiteDatabase db, Map<Long, ArrayList<Integer>> deletedByDialog) {
        List<long[]> rows = collectMediaDeleteRows(deletedByDialog);
        if (db == null || rows.isEmpty()) return;

        for (String table : SHARED_MEDIA_ROW_TABLES) {
            commitTableWritesInTransaction(db, table, null, rows, false);
        }

        Set<Long> uniqueUids = new HashSet<>();
        for (Long uidObj : deletedByDialog.keySet()) {
            if (uidObj != null && uidObj != 0L) {
                uniqueUids.add(uidObj);
            }
        }
        if (uniqueUids.isEmpty()) return;

        boolean inTx = db.beginTransaction();
        try {
            for (String countTable : SHARED_MEDIA_COUNT_TABLES) {
                SQLitePreparedStatement stmt = null;
                try {
                    stmt = db.executeFast("UPDATE " + countTable + " SET old = 1 WHERE uid = ?");
                    if (stmt != null) {
                        for (Long uid : uniqueUids) {
                            try {
                                stmt.requery();
                                stmt.bindLong(1, uid);
                                stmt.step();
                            } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (stmt != null) {
                        try { stmt.dispose(); } catch (Throwable ignored) {}
                    }
                }
            }
        } finally {
            if (inTx) db.commitTransaction();
        }
    }

    static boolean shouldRepairDialogLastMid(
            int dialogLastMid, Set<Integer> deletedIds, boolean lastMidStillExistsInMessages) {
        if (dialogLastMid <= 0) return false;
        return (deletedIds != null && deletedIds.contains(dialogLastMid)) || !lastMidStillExistsInMessages;
    }

    private static void repairDialogsLastMidAfterDelete(
            SQLiteDatabase db, int account, Map<Long, ArrayList<Integer>> deletedByDialog) {
        if (db == null || deletedByDialog == null || deletedByDialog.isEmpty()) return;
        boolean anyRepaired = false;
        for (Map.Entry<Long, ArrayList<Integer>> entry : deletedByDialog.entrySet()) {
            long did = entry.getKey() != null ? entry.getKey() : 0L;
            ArrayList<Integer> delList = entry.getValue();
            if (did == 0L || delList == null || delList.isEmpty()) continue;

            int currentLastMid = 0;
            SQLiteCursor dlgCur = null;
            try {
                dlgCur = db.queryFinalized("SELECT last_mid FROM dialogs WHERE did = " + did + " LIMIT 1", new Object[]{});
                if (dlgCur != null && dlgCur.next()) {
                    currentLastMid = dlgCur.intValue(0);
                }
            } catch (Throwable ignored) {
            } finally {
                if (dlgCur != null) try { dlgCur.dispose(); } catch (Throwable ignored) {}
            }
            if (currentLastMid <= 0) continue;

            Set<Integer> delSet = new HashSet<>(delList);
            boolean lastStillExists = rowExistsInTable(db, "messages_v2", did, currentLastMid);
            if (!shouldRepairDialogLastMid(currentLastMid, delSet, lastStillExists)) {
                continue;
            }

            int prevMid = 0;
            int prevDate = 0;
            SQLiteCursor prevCur = null;
            try {
                prevCur = db.queryFinalized(
                        "SELECT mid, date FROM messages_v2 WHERE uid = " + did
                                + " AND mid > 0 ORDER BY date DESC, mid DESC LIMIT 1",
                        new Object[]{});
                if (prevCur != null && prevCur.next()) {
                    prevMid = prevCur.intValue(0);
                    prevDate = prevCur.intValue(1);
                }
            } catch (Throwable ignored) {
            } finally {
                if (prevCur != null) try { prevCur.dispose(); } catch (Throwable ignored) {}
            }

            SQLitePreparedStatement upd = null;
            try {
                if (prevMid > 0 && prevDate > 0) {
                    upd = db.executeFast("UPDATE dialogs SET last_mid = ?, date = ? WHERE did = ?");
                    if (upd != null) {
                        upd.requery();
                        upd.bindInteger(1, prevMid);
                        upd.bindInteger(2, prevDate);
                        upd.bindLong(3, did);
                        upd.step();
                        anyRepaired = true;
                    }
                } else {
                    upd = db.executeFast("UPDATE dialogs SET last_mid = ? WHERE did = ?");
                    if (upd != null) {
                        upd.requery();
                        upd.bindInteger(1, Math.max(0, prevMid));
                        upd.bindLong(2, did);
                        upd.step();
                        anyRepaired = true;
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (upd != null) try { upd.dispose(); } catch (Throwable ignored) {}
            }
        }
        if (anyRepaired) {
            MainThread.post(() -> NotificationCenter.postDialogsNeedReload(account));
        }
    }

    public static void markMessagesDeleted(MessagesStorage messagesStorage, final long dialogId, ArrayList<Integer> delMsg) {
        markMessagesDeleted(messagesStorage, dialogId, delMsg, true, true);
    }

    public static void markMessagesDeleted(MessagesStorage messagesStorage, final long dialogId, ArrayList<Integer> delMsg, boolean allowPrivate, boolean allowGroups) {
        if (messagesStorage == null || delMsg == null || delMsg.isEmpty()) return;
        if (dialogId == 0 && !allowPrivate && !allowGroups) return;

        final int account = messagesStorage.getCurrentAccount();
        final boolean splitNonChannelScope = (dialogId == 0 && allowPrivate != allowGroups);
        final DeletedMessagesConfig.Snapshot cfg = DeletedMessagesConfig.load();
        final ArrayList<Integer> idsCopy = new ArrayList<>(delMsg);
        final long nowMs = System.currentTimeMillis();

        postToStorage(messagesStorage, () -> {
            Map<Long, ArrayList<Integer>> disallowedByDialog = null;
            Set<Long> disallowedChannels = null;
            Map<Long, ArrayList<Integer>> markedByDialog = new HashMap<>();
            List<PendingArchive> entriesToArchive = new ArrayList<>();
            Set<String> archivedKeys = new HashSet<>();
            List<long[]> deferredDisallowedV2 = null;
            List<long[]> deferredDisallowedTopics = null;
            SQLiteDatabase db = null;

            try {
                db = messagesStorage.getDatabase();
                if (db == null) return;
                String joinedIds = TextUtils.join(",", idsCopy);
                for (int i = 0; i < 2; ++i) {
                    final String table = i == 0 ? "messages_v2" : "messages_topics";
                    final boolean isTopics = (i == 1);
                    String query;
                    if (isTopics) {
                        query = "SELECT data,mid,uid,topic_id FROM messages_topics WHERE "
                                + (dialogId == 0 ? "uid > 0" : ("uid = " + dialogId))
                                + " AND mid IN (" + joinedIds + ");";
                    } else {
                        query = "SELECT data,mid,uid,is_channel FROM messages_v2 WHERE "
                                + (dialogId == 0 ? "is_channel = 0" : ("uid = " + dialogId))
                                + " AND mid IN (" + joinedIds + ");";
                    }
                    List<long[]> disallowedRows = null;
                    List<PatchedRow> patchedRows = new ArrayList<>();

                    SQLiteCursor cursor = null;
                    try {
                        cursor = db.queryFinalized(query, new Object[]{});
                        if (cursor == null) continue;

                        while (cursor.next()) {
                            NativeByteBuffer data = cursor.byteBufferValue(0);
                            if (data == null || data.nativeByteBuffer == null) continue;
                            try {
                                int mid = cursor.intValue(1);
                                long lastDialogId = cursor.longValue(2);
                                boolean isChannelRow = isTopics ? (lastDialogId < 0L) : (cursor.intValue(3) != 0);
                                long rowTopicId = isTopics ? cursor.longValue(3) : 0L;

                                boolean disallowed = false;
                                if (!cfg.canDialogEverBeProtected(lastDialogId)) {
                                    disallowed = true;
                                } else if (!cfg.isAllowlistMode() && splitNonChannelScope
                                        && !ShowDeletedMessages.shouldKeepNonChannelUid(lastDialogId, allowPrivate, allowGroups)) {
                                    disallowed = true;
                                }

                                data.position(4);
                                int flags = data.readInt32(true);
                                if (!disallowed && (flags & ShowDeletedMessages.FLAG_DELETED) != 0) {
                                    continue;
                                }
                                if (!disallowed && cfg.ignoreOwnMessages && ShowDeletedMessages.isOutgoingFlags(flags)) {
                                    disallowed = true;
                                }

                                Object rawTlMsg = null;
                                if (!disallowed) {
                                    rawTlMsg = tryDeserializeMessage(data);
                                    if (cfg.hasTopicRulesForDialog(lastDialogId)) {
                                        long effectiveTopicId = rowTopicId > 0L
                                                ? rowTopicId
                                                : ForumTopicsHelper.extractTopicIdFromMessage(rawTlMsg, true);
                                        if (!cfg.isTargetProtected(lastDialogId, effectiveTopicId)) {
                                            disallowed = true;
                                        }
                                    }
                                    if (!disallowed && cfg.ignoreBots && isBotMessage(account, lastDialogId, flags, rawTlMsg)) {
                                        disallowed = true;
                                    }
                                }

                                if (disallowed) {
                                    if (disallowedRows == null) disallowedRows = new ArrayList<>();
                                    if (disallowedByDialog == null) disallowedByDialog = new HashMap<>();
                                    disallowedRows.add(new long[]{lastDialogId, mid});
                                    ArrayList<Integer> disList = disallowedByDialog
                                            .computeIfAbsent(lastDialogId, k -> new ArrayList<>());
                                    if (!disList.contains(mid)) disList.add(mid);
                                    if (isChannelRow && lastDialogId < 0L) {
                                        if (disallowedChannels == null) disallowedChannels = new HashSet<>();
                                        disallowedChannels.add(lastDialogId);
                                    }
                                    continue;
                                }

                                flags |= ShowDeletedMessages.FLAG_DELETED;
                                data.position(4);
                                data.writeInt32(flags);
                                data.position(0);

                                byte[] patchedBytes = data.readAllBytes();
                                if (patchedBytes == null || patchedBytes.length == 0) {
                                    continue;
                                }
                                patchedRows.add(new PatchedRow(lastDialogId, mid, patchedBytes));

                                VaultDatabase.putTimestampCache(account, lastDialogId, mid, nowMs, isChannelRow);
                                ArrayList<Integer> mkList = markedByDialog
                                        .computeIfAbsent(lastDialogId, k -> new ArrayList<>());
                                if (!mkList.contains(mid)) mkList.add(mid);

                                if (archivedKeys.add(lastDialogId + "#" + mid)) {
                                    VaultModels.DeletedEntry entry = buildArchiveEntry(
                                            account, lastDialogId, mid, flags, isChannelRow, nowMs, rawTlMsg, patchedBytes);
                                    if (entry != null) {
                                        entriesToArchive.add(new PendingArchive(entry, rawTlMsg));
                                    }
                                }
                            } finally {
                                data.reuse();
                            }
                        }
                    } catch (Throwable e) {
                        if (!isTopics) Logger.e(e);
                    } finally {
                        if (cursor != null) {
                            try { cursor.dispose(); } catch (Throwable ignored) {}
                        }
                    }

                    if (disallowedRows != null && !disallowedRows.isEmpty()) {
                        if (isTopics) {
                            deferredDisallowedTopics = disallowedRows;
                        } else {
                            deferredDisallowedV2 = disallowedRows;
                        }
                    }
                    commitTableWritesInTransaction(db, table, patchedRows, null, !isTopics);
                }
            } catch (Throwable e) {
                Logger.e(e);
            }

            if (entriesToArchive != null && !entriesToArchive.isEmpty()) {
                persistPendingArchivesAsync(entriesToArchive);
            }

            if (!markedByDialog.isEmpty()) {
                final Map<Long, ArrayList<Integer>> liveRefreshMap = markedByDialog;
                MainThread.post(() -> {
                    for (Map.Entry<Long, ArrayList<Integer>> e : liveRefreshMap.entrySet()) {
                        MessageTimeModifier.refreshVisibleDeletedMessages(account, e.getKey(), e.getValue());
                    }
                });
            }

            if (disallowedByDialog != null && !disallowedByDialog.isEmpty()) {
                final Set<Long> finalChans = disallowedChannels;
                Map<Long, ArrayList<Integer>> byChannel = new HashMap<>();
                for (Map.Entry<Long, ArrayList<Integer>> e : disallowedByDialog.entrySet()) {
                    long uid = e.getKey();
                    long chId = (dialogId < 0L || (finalChans != null && finalChans.contains(uid)))
                            ? Math.abs(uid) : 0L;
                    ArrayList<Integer> list = byChannel.computeIfAbsent(chId, k -> new ArrayList<>());
                    for (Integer mid : e.getValue()) {
                        if (mid != null && !list.contains(mid)) {
                            list.add(mid);
                        }
                    }
                }

                Set<String> failedKeys = new HashSet<>();
                Map<Long, ArrayList<Integer>> failedByDialog = new HashMap<>();
                for (Map.Entry<Long, ArrayList<Integer>> e : byChannel.entrySet()) {
                    long chId = e.getKey();
                    ArrayList<Integer> chIds = e.getValue();
                    boolean replayed = ShowDeletedMessages.replayNativeMarkMessagesAsDeleted(
                            messagesStorage, chId, chIds);
                    ShowDeletedMessages.allowLocalDeleteIds(account, chId, chIds, 3000L);
                    if (replayed) {
                        continue;
                    }
                    for (Map.Entry<Long, ArrayList<Integer>> dEntry : disallowedByDialog.entrySet()) {
                        long uid = dEntry.getKey();
                        long dChId = (dialogId < 0L || (finalChans != null && finalChans.contains(uid)))
                                ? Math.abs(uid) : 0L;
                        if (dChId == chId) {
                            failedByDialog.put(uid, dEntry.getValue());
                            for (Integer mid : dEntry.getValue()) {
                                if (mid != null) {
                                    failedKeys.add(uid + "#" + mid);
                                }
                            }
                        }
                    }
                }

                if (!failedByDialog.isEmpty() && db != null) {
                    commitTableWritesInTransaction(db, "messages_v2", null, filterRowsByKeys(deferredDisallowedV2, failedKeys), true);
                    commitTableWritesInTransaction(db, "messages_topics", null, filterRowsByKeys(deferredDisallowedTopics, failedKeys), false);
                    deleteSharedMediaRowsAfterDelete(db, failedByDialog);
                    repairDialogsLastMidAfterDelete(db, account, failedByDialog);
                    for (Map.Entry<Long, ArrayList<Integer>> fe : failedByDialog.entrySet()) {
                        long fUid = fe.getKey();
                        long fChId = (dialogId < 0L || (finalChans != null && finalChans.contains(fUid)))
                                ? Math.abs(fUid) : 0L;
                        ShowDeletedMessages.replayNativeUpdateDialogsWithDeletedMessages(
                                messagesStorage, fUid, fChId, fe.getValue(), null);
                    }
                }
                final Map<Long, ArrayList<Integer>> finalDisallowedByDialog = disallowedByDialog;
                // MessagesStorage#markMessagesAsDeleted updates SQLite only; always prune RAM and notify UI.
                MainThread.post(() -> {
                    for (Map.Entry<Long, ArrayList<Integer>> e : finalDisallowedByDialog.entrySet()) {
                        long uid = e.getKey();
                        long chId = (dialogId < 0L || (finalChans != null && finalChans.contains(uid)))
                                ? Math.abs(uid) : 0L;
                        pruneInMemoryMessages(account, uid, chId, e.getValue());
                    }
                    for (Map.Entry<Long, ArrayList<Integer>> e : byChannel.entrySet()) {
                        NotificationCenter.postMessagesDeleted(account, e.getValue(), e.getKey());
                    }
                    NotificationCenter.postDialogsNeedReload(account);
                });
            }
        });
    }

    private static List<long[]> filterRowsByKeys(List<long[]> rows, Set<String> allowedKeys) {
        if (rows == null || rows.isEmpty() || allowedKeys == null || allowedKeys.isEmpty()) {
            return null;
        }
        List<long[]> filtered = new ArrayList<>();
        for (long[] row : rows) {
            if (row != null && row.length >= 2 && allowedKeys.contains(row[0] + "#" + (int) row[1])) {
                filtered.add(row);
            }
        }
        return filtered.isEmpty() ? null : filtered;
    }

    private static final int MAX_REMOTE_WIPE_MARK_LIMIT = 500;

    /**
     * Marks up to {@value #MAX_REMOTE_WIPE_MARK_LIMIT} most-recent cached messages in {@code dialogId}
     * (with {@code mid <= maxId} when {@code maxId > 0}) as {@code FLAG_DELETED} and archives them
     * to the Vault when a remote 2-way Clear History / Delete Chat wipe is intercepted.
     */
    public static void markDialogMessagesDeletedUpTo(MessagesStorage messagesStorage, final long dialogId, final int maxId) {
        if (messagesStorage == null || dialogId == 0L) return;

        final int account = messagesStorage.getCurrentAccount();
        final DeletedMessagesConfig.Snapshot cfg = DeletedMessagesConfig.load();
        if (!cfg.canDialogEverBeProtected(dialogId)) return;
        final long nowMs = System.currentTimeMillis();

        postToStorage(messagesStorage, () -> {
            ArrayList<Integer> markedIds = new ArrayList<>();
            ArrayList<Integer> disallowedIds = null;
            boolean sawChannelRow = false;
            List<PendingArchive> entriesToArchive = new ArrayList<>();
            Set<Integer> archivedMids = new HashSet<>();
            final String maxClause = maxId > 0 ? (" AND mid <= " + maxId) : "";
            List<long[]> deferredDisallowedV2 = null;
            List<long[]> deferredDisallowedTopics = null;
            SQLiteDatabase db = null;

            try {
                db = messagesStorage.getDatabase();
                if (db == null) return;

                for (int i = 0; i < 2; ++i) {
                    final String table = i == 0 ? "messages_v2" : "messages_topics";
                    final boolean isTopics = (i == 1);
                    String query = (isTopics
                            ? "SELECT data,mid,topic_id FROM messages_topics WHERE uid = "
                            : "SELECT data,mid,is_channel FROM messages_v2 WHERE uid = ")
                            + dialogId + " AND mid > 0" + maxClause
                            + " ORDER BY mid DESC LIMIT " + MAX_REMOTE_WIPE_MARK_LIMIT + ";";
                    List<long[]> disallowedRowsInTable = null;
                    List<PatchedRow> patchedRows = new ArrayList<>();

                    SQLiteCursor cursor = null;
                    try {
                        cursor = db.queryFinalized(query, new Object[]{});
                        if (cursor == null) continue;

                        while (cursor.next()) {
                            NativeByteBuffer data = cursor.byteBufferValue(0);
                            if (data == null || data.nativeByteBuffer == null) continue;
                            try {
                                int mid = cursor.intValue(1);
                                boolean isChannelRow = isTopics ? (dialogId < 0L) : (cursor.intValue(2) != 0);
                                long rowTopicId = isTopics ? cursor.longValue(2) : 0L;
                                if (isChannelRow) sawChannelRow = true;

                                data.position(4);
                                int flags = data.readInt32(true);
                                if ((flags & ShowDeletedMessages.FLAG_DELETED) != 0) {
                                    continue;
                                }

                                boolean disallowed = cfg.ignoreOwnMessages && ShowDeletedMessages.isOutgoingFlags(flags);
                                Object rawTlMsg = null;
                                if (!disallowed) {
                                    rawTlMsg = tryDeserializeMessage(data);
                                    if (cfg.hasTopicRulesForDialog(dialogId)) {
                                        long effectiveTopicId = rowTopicId > 0L
                                                ? rowTopicId
                                                : ForumTopicsHelper.extractTopicIdFromMessage(rawTlMsg, true);
                                        if (!cfg.isTargetProtected(dialogId, effectiveTopicId)) {
                                            disallowed = true;
                                        }
                                    }
                                    if (!disallowed && cfg.ignoreBots && isBotMessage(account, dialogId, flags, rawTlMsg)) {
                                        disallowed = true;
                                    }
                                }

                                if (disallowed) {
                                    if (disallowedRowsInTable == null) disallowedRowsInTable = new ArrayList<>();
                                    disallowedRowsInTable.add(new long[]{dialogId, mid});
                                    if (disallowedIds == null) disallowedIds = new ArrayList<>();
                                    if (!disallowedIds.contains(mid)) disallowedIds.add(mid);
                                    continue;
                                }

                                flags |= ShowDeletedMessages.FLAG_DELETED;
                                data.position(4);
                                data.writeInt32(flags);
                                data.position(0);

                                byte[] patchedBytes = data.readAllBytes();
                                if (patchedBytes == null || patchedBytes.length == 0) {
                                    continue;
                                }
                                patchedRows.add(new PatchedRow(dialogId, mid, patchedBytes));

                                VaultDatabase.putTimestampCache(account, dialogId, mid, nowMs, isChannelRow);
                                if (!markedIds.contains(mid)) markedIds.add(mid);

                                if (archivedMids.add(mid)) {
                                    VaultModels.DeletedEntry entry = buildArchiveEntry(
                                            account, dialogId, mid, flags, isChannelRow, nowMs, rawTlMsg, patchedBytes);
                                    if (entry != null) {
                                        entriesToArchive.add(new PendingArchive(entry, rawTlMsg));
                                    }
                                }
                            } finally {
                                data.reuse();
                            }
                        }
                    } catch (Throwable e) {
                        if (!isTopics) Logger.e(e);
                    } finally {
                        if (cursor != null) {
                            try { cursor.dispose(); } catch (Throwable ignored) {}
                        }
                    }

                    if (disallowedRowsInTable != null && !disallowedRowsInTable.isEmpty()) {
                        if (isTopics) {
                            deferredDisallowedTopics = disallowedRowsInTable;
                        } else {
                            deferredDisallowedV2 = disallowedRowsInTable;
                        }
                    }
                    commitTableWritesInTransaction(db, table, patchedRows, null, !isTopics);
                }
            } catch (Throwable e) {
                Logger.e(e);
            }

            if (entriesToArchive != null && !entriesToArchive.isEmpty()) {
                persistPendingArchivesAsync(entriesToArchive);
            }

            final long resolvedChannelId = (sawChannelRow && dialogId < 0L) ? -dialogId : 0L;
            if (!markedIds.isEmpty()) {
                final ArrayList<Integer> finalMarked = markedIds;
                MainThread.post(() -> {
                    markInMemoryDialogMessages(account, dialogId, resolvedChannelId, finalMarked);
                    MessageTimeModifier.refreshVisibleDeletedMessages(account, dialogId, finalMarked);
                });
            }

            if (disallowedIds != null && !disallowedIds.isEmpty()) {
                final ArrayList<Integer> finalDisallowed = disallowedIds;
                boolean replayed = ShowDeletedMessages.replayNativeMarkMessagesAsDeleted(
                        messagesStorage, resolvedChannelId, finalDisallowed);
                ShowDeletedMessages.allowLocalDeleteIds(account, resolvedChannelId, finalDisallowed, 3000L);
                if (!replayed) {
                    Map<Long, ArrayList<Integer>> failedByDialog = new HashMap<>();
                    failedByDialog.put(dialogId, finalDisallowed);
                    if (db != null) {
                        commitTableWritesInTransaction(db, "messages_v2", null, deferredDisallowedV2, true);
                        commitTableWritesInTransaction(db, "messages_topics", null, deferredDisallowedTopics, false);
                        deleteSharedMediaRowsAfterDelete(db, failedByDialog);
                        repairDialogsLastMidAfterDelete(db, account, failedByDialog);
                        ShowDeletedMessages.replayNativeUpdateDialogsWithDeletedMessages(
                                messagesStorage, dialogId, resolvedChannelId, finalDisallowed, null);
                    }
                }
                MainThread.post(() -> {
                    pruneInMemoryMessages(account, dialogId, resolvedChannelId, finalDisallowed);
                    NotificationCenter.postMessagesDeleted(account, finalDisallowed, resolvedChannelId);
                    NotificationCenter.postDialogsNeedReload(account);
                });
            }
        });
    }

    /**
     * Deletes a single deleted message from Telegram's local SQLite cache, TeleVip's archive DB, and open chats.
     */
    public static void deleteLocalMessage(MessagesStorage messagesStorage, final long dialogId, final long channelId, final int msgId, final Runnable onComplete) {
        if (messagesStorage == null || msgId <= 0) {
            if (onComplete != null) MainThread.post(onComplete);
            return;
        }

        final int account = messagesStorage.getCurrentAccount();
        final boolean isChannel = channelId > 0L;
        ModuleStorage.getStorage().post(() -> {
            VaultDatabase vaultDb = VaultDatabase.getInstance();
            if (vaultDb != null) {
                vaultDb.deleteDeletedEntry(account, dialogId, msgId, isChannel);
            }
        });

        postToStorage(messagesStorage, () -> {
            try {
                SQLiteDatabase db = messagesStorage.getDatabase();
                if (db != null) {
                    long effectiveDialogId = dialogId;
                    if (effectiveDialogId == 0L) {
                        SQLiteCursor uidCur = null;
                        try {
                            uidCur = db.queryFinalized(
                                    "SELECT uid FROM messages_v2 WHERE is_channel = 0 AND mid = " + msgId + " LIMIT 1",
                                    new Object[]{});
                            if (uidCur != null && uidCur.next()) {
                                effectiveDialogId = uidCur.longValue(0);
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (uidCur != null) {
                                try { uidCur.dispose(); } catch (Throwable ignored) {}
                            }
                        }
                    }
                    for (int i = 0; i < 2; ++i) {
                        final String table = i == 0 ? "messages_v2" : "messages_topics";
                        if (effectiveDialogId == 0L && i == 1) continue;
                        String sql = effectiveDialogId != 0L
                                ? ("DELETE FROM " + table + " WHERE uid = ? AND mid = ?")
                                : "DELETE FROM messages_v2 WHERE is_channel = 0 AND mid = ?";
                        SQLitePreparedStatement state = null;
                        try {
                            state = db.executeFast(sql);
                            if (state != null) {
                                state.requery();
                                if (effectiveDialogId != 0L) {
                                    state.bindLong(1, effectiveDialogId);
                                    state.bindInteger(2, msgId);
                                } else {
                                    state.bindInteger(1, msgId);
                                }
                                state.step();
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (state != null) {
                                try { state.dispose(); } catch (Throwable ignored) {}
                            }
                        }
                    }
                    if (effectiveDialogId != 0L) {
                        ArrayList<Integer> singleIds = new ArrayList<>(1);
                        singleIds.add(msgId);
                        Map<Long, ArrayList<Integer>> delMap = new HashMap<>(1);
                        delMap.put(effectiveDialogId, singleIds);
                        deleteSharedMediaRowsAfterDelete(db, delMap);
                        repairDialogsLastMidAfterDelete(db, account, delMap);
                        ShowDeletedMessages.replayNativeUpdateDialogsWithDeletedMessages(
                                messagesStorage, effectiveDialogId, channelId, singleIds, null);
                    }
                }
            } catch (Throwable e) {
                Logger.e(e);
            } finally {
                ArrayList<Integer> ids = new ArrayList<>(1);
                ids.add(msgId);
                ShowDeletedMessages.allowLocalDeleteIds(account, channelId, ids, 3000L);
                MainThread.post(() -> {
                    pruneInMemoryMessages(account, dialogId, channelId, ids);
                    NotificationCenter.postMessagesDeleted(account, ids, channelId);
                    if (onComplete != null) onComplete.run();
                });
            }
        });
    }

    /**
     * Clears every locally preserved deleted message for a specific dialog from both Telegram's
     * SQLite cache and TeleVip's archive DB.
     */
    public static void clearDialogDeletedMessages(MessagesStorage messagesStorage, final long dialogId, final ClearCallback callback) {
        if (messagesStorage == null || dialogId == 0L) {
            if (callback != null) MainThread.post(() -> callback.onComplete(0));
            return;
        }
        final int account = messagesStorage.getCurrentAccount();
        postToStorage(messagesStorage, () -> {
            Set<Integer> clearedMids = new HashSet<>();
            long resolvedChannelId = 0L;
            try {
                SQLiteDatabase db = messagesStorage.getDatabase();
                if (db != null) {
                    for (int i = 0; i < 2; ++i) {
                        final String table = i == 0 ? "messages_v2" : "messages_topics";
                        final boolean isTopics = (i == 1);
                        List<long[]> rowsToDelete = new ArrayList<>();
                        SQLiteCursor cursor = null;
                        try {
                            String query = isTopics
                                    ? ("SELECT data, mid FROM messages_topics WHERE uid = " + dialogId)
                                    : ("SELECT data, mid, is_channel FROM messages_v2 WHERE uid = " + dialogId);
                            cursor = db.queryFinalized(query, new Object[]{});
                            if (cursor != null) {
                                while (cursor.next()) {
                                    NativeByteBuffer data = cursor.byteBufferValue(0);
                                    if (data == null || data.nativeByteBuffer == null) continue;
                                    int flags = 0;
                                    try {
                                        data.position(4);
                                        flags = data.readInt32(true);
                                    } finally {
                                        data.reuse();
                                    }
                                    if ((flags & ShowDeletedMessages.FLAG_DELETED) != 0) {
                                        int mid = cursor.intValue(1);
                                        rowsToDelete.add(new long[]{dialogId, mid});
                                        clearedMids.add(mid);
                                        if (!isTopics && cursor.intValue(2) != 0 && dialogId < 0L) {
                                            resolvedChannelId = -dialogId;
                                        }
                                    }
                                }
                            }
                        } catch (Throwable e) {
                            if (!isTopics) Logger.e(e);
                        } finally {
                            if (cursor != null) try { cursor.dispose(); } catch (Throwable ignored) {}
                        }
                        commitTableWritesInTransaction(db, table, null, rowsToDelete, true);
                    }
                    if (!clearedMids.isEmpty()) {
                        ArrayList<Integer> clearedList = new ArrayList<>(clearedMids);
                        Map<Long, ArrayList<Integer>> delMap = new HashMap<>(1);
                        delMap.put(dialogId, clearedList);
                        deleteSharedMediaRowsAfterDelete(db, delMap);
                        repairDialogsLastMidAfterDelete(db, account, delMap);
                        ShowDeletedMessages.replayNativeUpdateDialogsWithDeletedMessages(
                                messagesStorage, dialogId, resolvedChannelId, clearedList, null);
                    }
                }
            } catch (Throwable e) {
                Logger.e(e);
            }

            final long chId = resolvedChannelId;
            final ArrayList<Integer> notifyIds = new ArrayList<>(clearedMids);
            ModuleStorage.getStorage().post(() -> {
                int archiveRemoved = 0;
                try {
                    VaultDatabase vaultDb = VaultDatabase.getInstance();
                    if (vaultDb != null) {
                        archiveRemoved = vaultDb.deleteDeletedDialogEntries(account, dialogId);
                    }
                } catch (Throwable ignored) {}

                final int finalCount = Math.max(clearedMids.size(), archiveRemoved);
                if (!notifyIds.isEmpty()) {
                    ShowDeletedMessages.allowLocalDeleteIds(account, chId, notifyIds, 3000L);
                }
                MainThread.post(() -> {
                    if (!notifyIds.isEmpty()) {
                        pruneInMemoryMessages(account, dialogId, chId, notifyIds);
                        NotificationCenter.postMessagesDeleted(account, notifyIds, chId);
                    }
                    if (callback != null) callback.onComplete(finalCount);
                });
            });
        });
    }

    /**
     * Clears every locally preserved deleted message (with FLAG_DELETED) across SQLite tables,
     * TeleVip's Vault DB, and active UI.
     */
    public static void clearAllDeletedMessages(MessagesStorage messagesStorage, final ClearCallback callback) {
        if (messagesStorage == null) {
            if (callback != null) MainThread.post(() -> callback.onComplete(0));
            return;
        }

        final int account = messagesStorage.getCurrentAccount();
        final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(account);
        postToStorage(messagesStorage, () -> {
            Set<String> uniqueKeys = new HashSet<>();
            Map<Long, ArrayList<Integer>> notifyByChannel = new HashMap<>();
            Map<Long, ArrayList<Integer>> pruneByDialog = new HashMap<>();
            Map<Long, Long> dialogToChannel = new HashMap<>();

            try {
                SQLiteDatabase db = messagesStorage.getDatabase();
                if (db != null) {
                    for (int i = 0; i < 2; ++i) {
                        final String table = i == 0 ? "messages_v2" : "messages_topics";
                        final boolean isTopics = (i == 1);
                        List<long[]> rowsToDelete = new ArrayList<>();

                        SQLiteCursor cursor = null;
                        try {
                            String query = isTopics
                                    ? "SELECT data, mid, uid FROM messages_topics"
                                    : "SELECT data, mid, uid, is_channel FROM messages_v2";
                            cursor = db.queryFinalized(query, new Object[]{});
                            if (cursor != null) {
                                while (cursor.next()) {
                                    NativeByteBuffer data = cursor.byteBufferValue(0);
                                    if (data == null || data.nativeByteBuffer == null) continue;
                                    int flags = 0;
                                    try {
                                        data.position(4);
                                        flags = data.readInt32(true);
                                    } finally {
                                        data.reuse();
                                    }
                                    if ((flags & ShowDeletedMessages.FLAG_DELETED) != 0) {
                                        int mid = cursor.intValue(1);
                                        long uid = cursor.longValue(2);
                                        if (!concealed.isEmpty() && concealed.contains(uid)) {
                                            continue;
                                        }
                                        long channelId = (!isTopics && cursor.intValue(3) != 0 && uid < 0) ? -uid : 0L;
                                        rowsToDelete.add(new long[]{uid, mid});
                                        if (channelId != 0L) {
                                            dialogToChannel.put(uid, channelId);
                                        }
                                        if (uniqueKeys.add(uid + "#" + mid)) {
                                            notifyByChannel.computeIfAbsent(channelId, k -> new ArrayList<>()).add(mid);
                                            pruneByDialog.computeIfAbsent(uid, k -> new ArrayList<>()).add(mid);
                                        }
                                    }
                                }
                            }
                        } catch (Throwable e) {
                            if (!isTopics) Logger.e(e);
                        } finally {
                            if (cursor != null) {
                                try { cursor.dispose(); } catch (Throwable ignored) {}
                            }
                        }

                        commitTableWritesInTransaction(db, table, null, rowsToDelete, true);
                    }
                    if (!pruneByDialog.isEmpty()) {
                        deleteSharedMediaRowsAfterDelete(db, pruneByDialog);
                        repairDialogsLastMidAfterDelete(db, account, pruneByDialog);
                        for (Map.Entry<Long, ArrayList<Integer>> pe : pruneByDialog.entrySet()) {
                            long uid = pe.getKey();
                            long chId = dialogToChannel.getOrDefault(uid, 0L);
                            ShowDeletedMessages.replayNativeUpdateDialogsWithDeletedMessages(
                                    messagesStorage, uid, chId, pe.getValue(), null);
                        }
                    }
                }
            } catch (Throwable e) {
                Logger.e(e);
            }

            ModuleStorage.getStorage().post(() -> {
                int archiveCleared = 0;
                try {
                    VaultDatabase vaultDb = VaultDatabase.getInstance();
                    if (vaultDb != null) {
                        archiveCleared = vaultDb.clearDeletedForAccount(account, concealed);
                    }
                } catch (Throwable ignored) {}

                final int clearedCount = Math.max(uniqueKeys.size(), archiveCleared);
                for (Long uid : pruneByDialog.keySet()) {
                    if (uid != null && uid != 0L) {
                        ShowDeletedMessages.allowLocalDialogWipe(account, uid, 3000L);
                    }
                }
                for (Map.Entry<Long, ArrayList<Integer>> e : notifyByChannel.entrySet()) {
                    ShowDeletedMessages.allowLocalDeleteIds(account, e.getKey(), e.getValue(), 3000L);
                }
                MainThread.post(() -> {
                    for (Map.Entry<Long, ArrayList<Integer>> e : pruneByDialog.entrySet()) {
                        long uid = e.getKey();
                        long chId = dialogToChannel.getOrDefault(uid, 0L);
                        pruneInMemoryMessages(account, uid, chId, e.getValue());
                    }
                    for (Map.Entry<Long, ArrayList<Integer>> e : notifyByChannel.entrySet()) {
                        NotificationCenter.postMessagesDeleted(account, e.getValue(), e.getKey());
                    }
                    if (callback != null) {
                        callback.onComplete(clearedCount);
                    }
                });
            });
        });
    }

    private static final AtomicBoolean STARTUP_TTL_PRUNED = new AtomicBoolean(false);

    /**
     * Runs automatic Vault + Telegram deleted-row TTL pruning once per process startup from whichever
     * Vault-backed feature initializes first ({@link ShowDeletedMessages} or {@code EditHistory}).
     */
    public static void scheduleStartupVaultTtlPruneIfNeeded() {
        if (!STARTUP_TTL_PRUNED.compareAndSet(false, true)) return;
        try {
            int ttlDays = DeletedMessagesConfig.getTtlDays();
            if (ttlDays <= 0) return;
            pruneVaultAndTelegramForTtl(ttlDays, null);
        } catch (Throwable ignored) {}
    }

    /**
     * Prunes expired Vault rows while preserving concealed Hidden Chats dialogs and synchronizes
     * expiration cleanup for expired {@code FLAG_DELETED} rows in Telegram's local database.
     */
    public static void pruneVaultAndTelegramForTtl(final int ttlDays, final Runnable onComplete) {
        if (ttlDays <= 0) {
            if (onComplete != null) MainThread.post(onComplete);
            return;
        }
        final Map<Integer, Set<Long>> concealedByAccount = new HashMap<>();
        int maxAccounts = UserConfig.getMaxAccountCount();
        for (int acc = 0; acc < maxAccounts; acc++) {
            Set<Long> hidden = HiddenChatsSession.getConcealedDialogs(acc);
            if (hidden != null && !hidden.isEmpty()) {
                concealedByAccount.put(acc, hidden);
            }
        }
        ModuleStorage.getStorage().post(() -> {
            VaultDatabase.PruneResult res = null;
            try {
                VaultDatabase vaultDb = VaultDatabase.getInstance();
                if (vaultDb != null) {
                    res = vaultDb.pruneExpiredWithDetails(ttlDays, concealedByAccount);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
            if (res != null && !res.prunedDeletedKeys.isEmpty()) {
                pruneExpiredDeletedFromTelegramStorage(res.prunedDeletedKeys);
            }
            if (onComplete != null) {
                MainThread.post(onComplete);
            }
        });
    }

    private static void pruneExpiredDeletedFromTelegramStorage(List<VaultDatabase.PrunedDeletedKey> keys) {
        if (keys == null || keys.isEmpty()) return;
        Map<Integer, List<VaultDatabase.PrunedDeletedKey>> byAccount = new HashMap<>();
        for (VaultDatabase.PrunedDeletedKey k : keys) {
            if (k == null || k.dialogId == 0L || k.msgId <= 0) continue;
            byAccount.computeIfAbsent(k.account, a -> new ArrayList<>()).add(k);
        }
        for (Map.Entry<Integer, List<VaultDatabase.PrunedDeletedKey>> accEntry : byAccount.entrySet()) {
            final int account = accEntry.getKey();
            final List<VaultDatabase.PrunedDeletedKey> accKeys = accEntry.getValue();
            final MessagesStorage ms;
            try {
                ms = MessagesStorage.getInstance(account);
            } catch (Throwable ignored) {
                continue;
            }
            if (ms == null) continue;
            postToStorage(ms, () -> {
                Map<Long, ArrayList<Integer>> deletedByDialog = new HashMap<>();
                Map<Long, Long> dialogToChannel = new HashMap<>();
                Map<Long, ArrayList<Integer>> notifyByChannel = new HashMap<>();
                try {
                    SQLiteDatabase db = ms.getDatabase();
                    if (db == null) return;
                    for (int t = 0; t < 2; t++) {
                        final String table = (t == 0) ? "messages_v2" : "messages_topics";
                        final boolean isTopics = (t == 1);
                        List<long[]> rowsToDelete = new ArrayList<>();
                        for (VaultDatabase.PrunedDeletedKey k : accKeys) {
                            SQLiteCursor cursor = null;
                            try {
                                String q = isTopics
                                        ? ("SELECT data FROM messages_topics WHERE uid = " + k.dialogId + " AND mid = " + k.msgId + " LIMIT 1")
                                        : ("SELECT data, is_channel FROM messages_v2 WHERE uid = " + k.dialogId + " AND mid = " + k.msgId + " LIMIT 1");
                                cursor = db.queryFinalized(q, new Object[]{});
                                if (cursor != null && cursor.next()) {
                                    NativeByteBuffer data = cursor.byteBufferValue(0);
                                    if (data == null || data.nativeByteBuffer == null) continue;
                                    int flags = 0;
                                    try {
                                        data.position(4);
                                        flags = data.readInt32(true);
                                    } finally {
                                        data.reuse();
                                    }
                                    if ((flags & ShowDeletedMessages.FLAG_DELETED) != 0) {
                                        rowsToDelete.add(new long[]{k.dialogId, k.msgId});
                                        long chId = (!isTopics && cursor.intValue(1) != 0 && k.dialogId < 0L)
                                                ? -k.dialogId : 0L;
                                        if (chId != 0L) dialogToChannel.put(k.dialogId, chId);
                                        ArrayList<Integer> dList = deletedByDialog.computeIfAbsent(k.dialogId, x -> new ArrayList<>());
                                        if (!dList.contains(k.msgId)) {
                                            dList.add(k.msgId);
                                            notifyByChannel.computeIfAbsent(chId, x -> new ArrayList<>()).add(k.msgId);
                                        }
                                    }
                                }
                            } catch (Throwable ignored) {
                            } finally {
                                if (cursor != null) try { cursor.dispose(); } catch (Throwable ignored) {}
                            }
                        }
                        commitTableWritesInTransaction(db, table, null, rowsToDelete, !isTopics);
                    }
                    if (!deletedByDialog.isEmpty()) {
                        deleteSharedMediaRowsAfterDelete(db, deletedByDialog);
                        repairDialogsLastMidAfterDelete(db, account, deletedByDialog);
                        for (Map.Entry<Long, ArrayList<Integer>> de : deletedByDialog.entrySet()) {
                            long uid = de.getKey();
                            long chId = dialogToChannel.getOrDefault(uid, 0L);
                            ShowDeletedMessages.replayNativeUpdateDialogsWithDeletedMessages(
                                    ms, uid, chId, de.getValue(), null);
                        }
                    }
                } catch (Throwable e) {
                    Logger.e(e);
                }

                if (!deletedByDialog.isEmpty()) {
                    for (Map.Entry<Long, ArrayList<Integer>> n : notifyByChannel.entrySet()) {
                        ShowDeletedMessages.allowLocalDeleteIds(account, n.getKey(), n.getValue(), 3000L);
                    }
                    MainThread.post(() -> {
                        for (Map.Entry<Long, ArrayList<Integer>> d : deletedByDialog.entrySet()) {
                            long uid = d.getKey();
                            long chId = dialogToChannel.getOrDefault(uid, 0L);
                            pruneInMemoryMessages(account, uid, chId, d.getValue());
                        }
                        for (Map.Entry<Long, ArrayList<Integer>> n : notifyByChannel.entrySet()) {
                            NotificationCenter.postMessagesDeleted(account, n.getValue(), n.getKey());
                        }
                    });
                }
            });
        }
    }

    /**
     * Re-inserts archived deleted messages (that have raw serialized {@code TLRPC$Message} blobs)
     * back into Telegram's {@code messages_v2} (and {@code messages_topics} for Forum topics) when they
     * are missing (e.g. after cache clear or backup import).
     */
    public static void restoreArchivedMessagesToStorage(MessagesStorage messagesStorage, final long filterDialogId, final ClearCallback callback) {
        if (messagesStorage == null) {
            if (callback != null) MainThread.post(() -> callback.onComplete(0));
            return;
        }
        final int account = messagesStorage.getCurrentAccount();
        final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(account);
        if (filterDialogId != 0L && concealed.contains(filterDialogId)) {
            if (callback != null) MainThread.post(() -> callback.onComplete(0));
            return;
        }
        ModuleStorage.getStorage().post(() -> {
            VaultDatabase vaultDb = VaultDatabase.getInstance();
            final List<VaultModels.DeletedEntry> entries = vaultDb != null
                    ? vaultDb.listDeletedEntriesWithRawData(account, filterDialogId, Integer.MAX_VALUE, concealed)
                    : null;
            if (entries == null || entries.isEmpty()) {
                if (callback != null) MainThread.post(() -> callback.onComplete(0));
                return;
            }
            postToStorage(messagesStorage, () -> {
                int restored = 0;
                SQLitePreparedStatement insertStmt = null;
                SQLitePreparedStatement topicInsertStmt = null;
                boolean topicTableUnavailable = false;
                boolean inTx = false;
                try {
                    SQLiteDatabase db = messagesStorage.getDatabase();
                    if (db == null) {
                        if (callback != null) MainThread.post(() -> callback.onComplete(0));
                        return;
                    }
                    inTx = db.beginTransaction();
                    try {
                        insertStmt = db.executeFast(
                                "INSERT OR IGNORE INTO messages_v2 "
                                        + "(mid, uid, read_state, send_state, date, data, out, ttl, media, imp, mention, forwards, is_channel) "
                                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
                        if (insertStmt == null) {
                            if (callback != null) MainThread.post(() -> callback.onComplete(0));
                            return;
                        }
                        for (VaultModels.DeletedEntry entry : entries) {
                            if (entry == null || entry.rawData == null || entry.rawData.length < 8
                                    || entry.dialogId == 0L || entry.msgId <= 0) {
                                continue;
                            }
                            if (!entry.mediaPath.isEmpty()) {
                                VaultDatabase.putMediaPathCache(
                                        entry.account, entry.dialogId, entry.msgId, entry.isChannel, entry.mediaPath);
                            }

                            byte[] copy = entry.rawData.clone();
                            int flags = readLittleEndianInt(copy, 4) | ShowDeletedMessages.FLAG_DELETED;
                            writeLittleEndianInt(copy, 4, flags);
                            int out = (flags & 2) != 0 ? 1 : 0;
                            int dateSec = entry.sentAtSec > 0L
                                    ? (int) entry.sentAtSec
                                    : (int) (entry.deletedAtMs / 1000L);
                            int mediaFlag = (!entry.mediaSummary.isEmpty() || !entry.mediaPath.isEmpty()) ? 1 : 0;

                            long topicId = 0L;
                            Object deserialized = deserializeRawMessageBytes(copy);
                            if (deserialized != null) {
                                if (mediaFlag == 0) {
                                    Object rawMedia = MappedReflect.getObject(deserialized, "TLRPC$Message", "media");
                                    if (rawMedia != null
                                            && !ClassLoad.isTlInstance(rawMedia, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty")) {
                                        mediaFlag = 1;
                                    }
                                }
                                Object replyTo = MappedReflect.getObject(deserialized, "TLRPC$Message", "reply_to");
                                if (replyTo != null && MappedReflect.getBoolean(replyTo, "TLRPC$MessageReplyHeader", "forum_topic", false)) {
                                    topicId = MappedReflect.getInt(replyTo, "TLRPC$MessageReplyHeader", "reply_to_top_id", 0);
                                    if (topicId <= 0L) {
                                        topicId = MappedReflect.getInt(replyTo, "TLRPC$MessageReplyHeader", "reply_to_msg_id", 0);
                                    }
                                }
                            }

                            boolean insertedRow = false;
                            if (!rowExistsInTable(db, "messages_v2", entry.dialogId, entry.msgId)) {
                                NativeByteBuffer nbb = NativeByteBuffer.fromBytes(copy);
                                if (nbb != null) {
                                    try {
                                        insertStmt.requery();
                                        insertStmt.bindInteger(1, entry.msgId);
                                        insertStmt.bindLong(2, entry.dialogId);
                                        insertStmt.bindInteger(3, 3);
                                        insertStmt.bindInteger(4, 0);
                                        insertStmt.bindInteger(5, dateSec);
                                        insertStmt.bindByteBuffer(6, nbb);
                                        insertStmt.bindInteger(7, out);
                                        insertStmt.bindInteger(8, 0);
                                        insertStmt.bindInteger(9, mediaFlag);
                                        insertStmt.bindInteger(10, 0);
                                        insertStmt.bindInteger(11, 0);
                                        insertStmt.bindInteger(12, 0);
                                        insertStmt.bindInteger(13, entry.isChannel ? 1 : 0);
                                        insertStmt.step();
                                        insertedRow = true;
                                    } catch (Throwable e) {
                                        Logger.e(e);
                                    } finally {
                                        try { nbb.reuse(); } catch (Throwable ignored) {}
                                    }
                                }
                            }

                            if (topicId > 0L && !topicTableUnavailable
                                    && !rowExistsInTable(db, "messages_topics", entry.dialogId, entry.msgId)) {
                                NativeByteBuffer tnbb = NativeByteBuffer.fromBytes(copy);
                                if (tnbb != null) {
                                    try {
                                        if (topicInsertStmt == null) {
                                            topicInsertStmt = db.executeFast(
                                                    "INSERT OR IGNORE INTO messages_topics "
                                                            + "(mid, uid, topic_id, read_state, send_state, date, data, out, ttl, media, imp, mention, forwards, is_channel) "
                                                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
                                        }
                                        if (topicInsertStmt != null) {
                                            topicInsertStmt.requery();
                                            topicInsertStmt.bindInteger(1, entry.msgId);
                                            topicInsertStmt.bindLong(2, entry.dialogId);
                                            topicInsertStmt.bindLong(3, topicId);
                                            topicInsertStmt.bindInteger(4, 3);
                                            topicInsertStmt.bindInteger(5, 0);
                                            topicInsertStmt.bindInteger(6, dateSec);
                                            topicInsertStmt.bindByteBuffer(7, tnbb);
                                            topicInsertStmt.bindInteger(8, out);
                                            topicInsertStmt.bindInteger(9, 0);
                                            topicInsertStmt.bindInteger(10, mediaFlag);
                                            topicInsertStmt.bindInteger(11, 0);
                                            topicInsertStmt.bindInteger(12, 0);
                                            topicInsertStmt.bindInteger(13, 0);
                                            topicInsertStmt.bindInteger(14, entry.isChannel ? 1 : 0);
                                            topicInsertStmt.step();
                                            insertedRow = true;
                                        } else {
                                            topicTableUnavailable = true;
                                        }
                                    } catch (Throwable ignored) {
                                        topicTableUnavailable = true;
                                    } finally {
                                        try { tnbb.reuse(); } catch (Throwable ignored) {}
                                    }
                                }
                            }

                            if (insertedRow) {
                                restored++;
                            }
                        }
                    } finally {
                        if (topicInsertStmt != null) {
                            try { topicInsertStmt.dispose(); } catch (Throwable ignored) {}
                            topicInsertStmt = null;
                        }
                        if (insertStmt != null) {
                            try { insertStmt.dispose(); } catch (Throwable ignored) {}
                            insertStmt = null;
                        }
                        if (inTx) db.commitTransaction();
                    }
                } catch (Throwable e) {
                    Logger.e(e);
                } finally {
                    if (topicInsertStmt != null) try { topicInsertStmt.dispose(); } catch (Throwable ignored) {}
                    if (insertStmt != null) try { insertStmt.dispose(); } catch (Throwable ignored) {}
                }
                final int count = restored;
                MainThread.post(() -> {
                    if (count > 0) {
                        NotificationCenter.postDialogsNeedReload(account);
                    }
                    if (callback != null) callback.onComplete(count);
                });
            });
        });
    }

    private static Object deserializeRawMessageBytes(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length < 8) return null;
        NativeByteBuffer nbb = null;
        try {
            nbb = NativeByteBuffer.fromBytes(rawBytes);
            if (nbb == null) return null;
            return tryDeserializeMessage(nbb);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (nbb != null) {
                try { nbb.reuse(); } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean rowExistsInTable(SQLiteDatabase db, String table, long uid, int mid) {
        SQLiteCursor c = null;
        try {
            c = db.queryFinalized("SELECT 1 FROM " + table + " WHERE uid = " + uid + " AND mid = " + mid + " LIMIT 1", new Object[]{});
            return c != null && c.next();
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (c != null) try { c.dispose(); } catch (Throwable ignored) {}
        }
    }

    private static int readLittleEndianInt(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    private static void writeLittleEndianInt(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >>> 8) & 0xFF);
        b[off + 2] = (byte) ((v >>> 16) & 0xFF);
        b[off + 3] = (byte) ((v >>> 24) & 0xFF);
    }

    private static Object tryDeserializeMessage(NativeByteBuffer data) {
        try {
            data.position(0);
            int ctor = data.readInt32(false);
            TLRPC.Message msg = TLRPC.Message.TLdeserialize(data, ctor, false);
            return msg != null ? msg.get_Message() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long resolveSenderId(int account, long dialogId, int flags, Object rawTlMsg) {
        if (rawTlMsg != null) {
            long peerDialogId = TLRPC.Peer.toDialogId(MappedReflect.getObject(rawTlMsg, "TLRPC$Message", "from_id"));
            if (peerDialogId != 0L) return peerDialogId;
        }
        boolean isOutgoing = (flags & 2) != 0;
        if (isOutgoing) {
            try {
                UserConfig uc = UserConfig.getInstance(account);
                if (uc != null && uc.get_UserConfig() != null) {
                    return uc.getClientUserId();
                }
            } catch (Throwable ignored) {}
        }
        return dialogId > 0L ? dialogId : 0L;
    }

    private static boolean isBotMessage(int account, long dialogId, int flags, Object rawTlMsg) {
        if (rawTlMsg != null && MappedReflect.getLong(rawTlMsg, "TLRPC$Message", "via_bot_id") != 0L) {
            return true;
        }
        long senderId = resolveSenderId(account, dialogId, flags, rawTlMsg);
        if (senderId <= 0L) return false;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null || mc.getMessagesControllerObject() == null) return false;
            Object user = mc.getUser(senderId);
            if (user == null) return false;
            return MappedReflect.getBoolean(user, "TLRPC$User", "bot");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final class PendingArchive {
        final VaultModels.DeletedEntry entry;
        final Object rawTlMsgForMedia;

        PendingArchive(VaultModels.DeletedEntry entry, Object rawTlMsgForMedia) {
            this.entry = entry;
            this.rawTlMsgForMedia = rawTlMsgForMedia;
        }
    }

    private static void persistPendingArchivesAsync(final List<PendingArchive> items) {
        if (items == null || items.isEmpty()) return;
        ModuleStorage.getStorage().post(() -> {
            VaultDatabase vaultDb = VaultDatabase.getInstance();
            if (vaultDb == null) return;
            List<VaultModels.DeletedEntry> resolved = new ArrayList<>(items.size());
            for (PendingArchive item : items) {
                if (item == null || item.entry == null) continue;
                VaultModels.DeletedEntry toSave = item.entry;
                if (item.rawTlMsgForMedia != null) {
                    String mediaPath = VaultMediaStore.backupMediaForMessage(
                            toSave.account, toSave.dialogId, toSave.msgId, item.rawTlMsgForMedia);
                    if (mediaPath != null && !mediaPath.isEmpty()) {
                        toSave = toSave.withMediaPath(mediaPath);
                    }
                }
                resolved.add(toSave);
            }
            vaultDb.saveDeletedEntriesBatchSync(resolved);
        });
    }

    private static VaultModels.DeletedEntry buildArchiveEntry(
            int account,
            long dialogId,
            int mid,
            int flags,
            boolean isChannel,
            long deletedAtMs,
            Object rawTlMsg,
            byte[] rawBytes) {
        long senderId = resolveSenderId(account, dialogId, flags, rawTlMsg);
        String senderName = resolvePeerTitleForAccount(account, senderId);
        String dialogTitle = resolvePeerTitleForAccount(account, dialogId);
        String text = "";
        String mediaSummary = "";
        long sentAtSec = 0L;

        if (rawTlMsg != null) {
            try {
                TLRPC.Message wrap = new TLRPC.Message(rawTlMsg);
                String rawText = wrap.getMessage();
                if (rawText != null) text = rawText.trim();
                int date = wrap.getDate();
                if (date > 0) sentAtSec = date;
            } catch (Throwable ignored) {}
            mediaSummary = describeMessageMedia(rawTlMsg);
        }

        return new VaultModels.DeletedEntry(
                account,
                dialogId,
                mid,
                senderId,
                senderName,
                dialogTitle,
                text,
                mediaSummary,
                sentAtSec,
                deletedAtMs,
                isChannel,
                rawBytes,
                "");
    }

    /**
     * Resolves a human-readable title/name for a user, group, or channel on a specific account.
     */
    public static String resolvePeerTitleForAccount(int account, long peerId) {
        if (peerId == 0L) return "";
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null || mc.getMessagesControllerObject() == null) return "";
            if (peerId > 0L) {
                Object user = mc.getUser(peerId);
                if (user != null) {
                    String name = TLRPC.User.formatDisplayName(user);
                    if (name != null && !name.isEmpty()) return name;
                }
            } else {
                Object chat = mc.getChat(-peerId);
                if (chat != null) {
                    Object title = MappedReflect.getObject(chat, "TLRPC$Chat", "title");
                    if (title instanceof String && !((String) title).trim().isEmpty()) {
                        return ((String) title).trim();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    /**
     * Extracts a compact, human-readable media descriptor from a raw {@code TLRPC$Message}
     * (e.g. {@code [Photo]}, {@code [Voice]}, {@code [Document: report.pdf]}), supporting both
     * unobfuscated clients and R8-obfuscated TL classes.
     */
    public static String describeMessageMedia(Object rawTlMsg) {
        if (rawTlMsg == null) return "";
        try {
            Object media = MappedReflect.getObject(rawTlMsg, "TLRPC$Message", "media");
            if (media == null) return "";
            String clsName = media.getClass().getSimpleName().toLowerCase(Locale.US);
            if (clsName.contains("empty") || isMappedTlClass(media, "org.telegram.tgnet.TLRPC$TL_messageMediaEmpty")) {
                return "";
            }
            if (clsName.contains("photo") || MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo") != null) {
                return "[Photo]";
            }
            if (clsName.contains("poll") || isMappedTlClass(media, "org.telegram.tgnet.TLRPC$TL_messageMediaPoll")) {
                return "[Poll]";
            }
            if (clsName.contains("geo") || clsName.contains("venue")
                    || MappedReflect.getObject(media, "TLRPC$MessageMedia", "geo") != null) {
                return "[Location]";
            }
            String contactPhone = MappedReflect.getString(media, "TLRPC$MessageMedia", "phone_number");
            if (clsName.contains("contact") || (contactPhone != null && !contactPhone.trim().isEmpty())) {
                return "[Contact]";
            }
            if (clsName.contains("dice") || isMappedTlClass(media, "org.telegram.tgnet.TLRPC$TL_messageMediaDice")) {
                return "[Dice]";
            }
            Object wp = MappedReflect.getObject(media, "TLRPC$MessageMedia", "webpage");
            if (clsName.contains("webpage") || wp != null) {
                String title = wp != null ? MappedReflect.getString(wp, "title") : null;
                if (title != null && !title.trim().isEmpty()) {
                    return "[Link: " + trimTo(title.trim(), 40) + "]";
                }
                return "[Link]";
            }
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (clsName.contains("document") || doc != null) {
                String mime = doc != null ? MappedReflect.getString(doc, "TLRPC$Document", "mime_type") : null;
                String fileName = null;
                boolean isSticker = false;
                boolean isGif = false;
                boolean isVoice = MappedReflect.getBoolean(media, "TLRPC$MessageMedia", "voice");
                boolean isRound = MappedReflect.getBoolean(media, "TLRPC$MessageMedia", "round");
                boolean isAudio = false;
                boolean isVideo = MappedReflect.getBoolean(media, "TLRPC$MessageMedia", "video");

                if (mime != null) {
                    String lm = mime.toLowerCase(Locale.US);
                    if (lm.contains("sticker") || lm.contains("webp") || lm.contains("tgsticker")) isSticker = true;
                    else if (lm.equals("image/gif")) isGif = true;
                    else if (lm.startsWith("video/")) isVideo = true;
                    else if (lm.startsWith("audio/")) isAudio = true;
                }
                Object attrs = doc != null ? MappedReflect.getObject(doc, "TLRPC$Document", "attributes") : null;
                if (attrs instanceof List) {
                    for (Object attr : (List<?>) attrs) {
                        if (attr == null) continue;
                        if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER, "sticker")
                                || ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_CUSTOM_EMOJI, "customemoji")) {
                            isSticker = true;
                        } else if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_ANIMATED, "animated")) {
                            isGif = true;
                        } else if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_AUDIO, "audio")) {
                            if (MappedReflect.getBoolean(attr, MappingKeys.OWNER_TLRPC_DOCUMENT_ATTRIBUTE, MappingKeys.FIELD_VOICE, false)) {
                                isVoice = true;
                            } else {
                                isAudio = true;
                            }
                        } else if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_VIDEO, "video")) {
                            if (MappedReflect.getBoolean(attr, MappingKeys.OWNER_TLRPC_DOCUMENT_ATTRIBUTE, MappingKeys.FIELD_ROUND_MESSAGE, false)) {
                                isRound = true;
                            } else {
                                isVideo = true;
                            }
                        } else if (ClassLoad.isTlInstance(attr, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_FILENAME, "filename")) {
                            String fn = MappedReflect.getString(attr, MappingKeys.OWNER_TLRPC_DOCUMENT_ATTRIBUTE, MappingKeys.FIELD_FILE_NAME);
                            if (fn != null && !fn.trim().isEmpty()) fileName = fn.trim();
                        }
                    }
                }
                if (isSticker) return "[Sticker]";
                if (isVoice) return "[Voice]";
                if (isRound) return "[Video Note]";
                if (isGif) return "[GIF]";
                if (isVideo) return "[Video]";
                if (isAudio) return fileName != null ? "[Audio: " + trimTo(fileName, 40) + "]" : "[Audio]";
                return fileName != null ? "[File: " + trimTo(fileName, 40) + "]" : "[Document]";
            }
            if (clsName.contains("story") || MappedReflect.getObject(media, "TLRPC$MessageMedia", "storyItem") != null) {
                return "[Story]";
            }
            if (clsName.contains("giveaway")) return "[Giveaway]";
            return "[Media]";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static boolean isMappedTlClass(Object obj, String tlClass) {
        if (obj == null) return false;
        String resolved = Obfuscate.getClassName(tlClass);
        return resolved != null && resolved.equals(obj.getClass().getName());
    }

    private static String trimTo(String s, int max) {
        return s.length() <= max ? s : (s.substring(0, max - 1) + "\u2026");
    }

    private static void markInMemoryDialogMessages(int account, long dialogId, long channelId, ArrayList<Integer> msgIds) {
        if (msgIds == null || msgIds.isEmpty()) return;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null || mc.getMessagesControllerObject() == null) return;
            Set<Integer> targetIds = new HashSet<>(msgIds);
            if (channelId == 0L) {
                SparseArray<Object> byIds = mc.getDialogMessagesByIds();
                if (byIds != null) {
                    for (int id : msgIds) {
                        Object msgObj = byIds.get(id);
                        if (msgObj != null) {
                            TLRPC.Message owner = new MessageObject(msgObj).getMessageOwner();
                            if (owner != null && owner.get_Message() != null) {
                                owner.setFlags(owner.getFlags() | ShowDeletedMessages.FLAG_DELETED);
                            }
                        }
                    }
                }
            }
            if (dialogId != 0L) {
                LongSparseArray dialogMessage = mc.getDialogMessage();
                ArrayList<Object> list = dialogMessage != null ? dialogMessage.get(dialogId) : null;
                if (list != null && !list.isEmpty()) {
                    for (Object msgObj : list) {
                        try {
                            TLRPC.Message owner = new MessageObject(msgObj).getMessageOwner();
                            if (owner != null && owner.get_Message() != null && targetIds.contains(owner.getId())) {
                                owner.setFlags(owner.getFlags() | ShowDeletedMessages.FLAG_DELETED);
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void pruneInMemoryMessages(int account, long dialogId, long channelId, ArrayList<Integer> msgIds) {
        if (msgIds == null || msgIds.isEmpty()) return;
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc == null || mc.getMessagesControllerObject() == null) return;

            if (channelId == 0) {
                SparseArray<Object> byIds = mc.getDialogMessagesByIds();
                if (byIds != null) {
                    for (int id : msgIds) {
                        byIds.remove(id);
                    }
                }
            }
            if (dialogId != 0) {
                LongSparseArray dialogMessage = mc.getDialogMessage();
                ArrayList<Object> list = dialogMessage != null ? dialogMessage.get(dialogId) : null;
                if (list != null && !list.isEmpty()) {
                    Set<Integer> targetIds = new HashSet<>(msgIds);
                    for (int i = list.size() - 1; i >= 0; i--) {
                        try {
                            int ownerId = new MessageObject(list.get(i)).getMessageOwner().getId();
                            if (targetIds.contains(ownerId)) {
                                list.remove(i);
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void postToStorage(MessagesStorage messagesStorage, Runnable task) {
        if (messagesStorage == null || task == null) return;
        try {
            DispatchQueue queue = messagesStorage.getStorageQueue();
            if (queue != null && queue.postRunnable(task)) {
                return;
            }
        } catch (Throwable ignored) {}

        Logger.w("DeletedMessageStorage: storageQueue unavailable, skipping SQLite task");
    }

}
