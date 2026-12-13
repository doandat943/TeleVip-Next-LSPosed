package com.magiii.televipnext.features.vault;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.features.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.features.vault.VaultModels.DialogSummary;
import com.magiii.televipnext.features.vault.VaultModels.EditedMessageSummary;
import com.magiii.televipnext.features.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.features.vault.VaultModels.VaultStats;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;

/**
 * Unified WAL-enabled SQLite database for TeleVip Next's Centralized Vault
 * ({@code TeleVipNext/vault/televipnext_vault.db}).
 * <p>
 * Stores all private/sensitive archived data cleanly in normalized tables:
 * <ul>
 *     <li>{@code deleted_messages} — deleted message snapshots, timestamps, raw TL payloads, and media paths</li>
 *     <li>{@code edited_messages} — ordered edit transitions with sender/chat metadata and timestamps</li>
 * </ul>
 */
public final class VaultDatabase extends SQLiteOpenHelper {

    public static final int DB_VERSION = 2;
    static final String TABLE_DELETED = "deleted_messages";
    static final String TABLE_EDITED = "edited_messages";
    private static final int MAX_CACHE_ENTRIES = 8192;
    private static final int MAX_SQL_BIND_ARGS = 500;
    static final Object EDIT_WRITE_LOCK = new Object();

    private static volatile VaultDatabase instance;
    private static volatile boolean cacheWarmed = false;

    // Lock-free UI-thread lookup: "account:dialogId:msgId" and "account:0:msgId" -> deletedAtMs
    static final ConcurrentHashMap<String, Long> DELETED_AT_CACHE = new ConcurrentHashMap<>();
    // Lock-free UI-thread lookup: "account:dialogId:msgId" -> message has recorded edit history
    static final Set<String> EDITED_KEYS_CACHE = ConcurrentHashMap.newKeySet();

    public VaultDatabase(Context context) {
        super(context, VaultPaths.getDatabasePath(), null, DB_VERSION);
        try {
            setWriteAheadLoggingEnabled(true);
        } catch (Throwable ignored) {}
    }

    public static VaultDatabase getInstance() {
        VaultDatabase db = instance;
        if (db != null) return db;
        synchronized (VaultDatabase.class) {
            db = instance;
            if (db == null) {
                Context ctx = VaultPaths.resolveContextSafe();
                if (ctx != null) {
                    db = new VaultDatabase(ctx);
                    instance = db;
                }
            }
            return db;
        }
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_DELETED + " ("
                + "account INTEGER NOT NULL, "
                + "dialog_id INTEGER NOT NULL, "
                + "msg_id INTEGER NOT NULL, "
                + "sender_id INTEGER DEFAULT 0, "
                + "sender_name TEXT DEFAULT '', "
                + "dialog_title TEXT DEFAULT '', "
                + "message_text TEXT DEFAULT '', "
                + "media_summary TEXT DEFAULT '', "
                + "sent_at INTEGER DEFAULT 0, "
                + "deleted_at INTEGER NOT NULL, "
                + "is_channel INTEGER DEFAULT 0, "
                + "raw_data BLOB, "
                + "media_path TEXT DEFAULT '', "
                + "PRIMARY KEY (account, dialog_id, msg_id)"
                + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_del_at ON " + TABLE_DELETED + " (deleted_at DESC);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_del_acc_dialog ON " + TABLE_DELETED + " (account, dialog_id, deleted_at DESC);");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_EDITED + " ("
                + "account INTEGER NOT NULL, "
                + "dialog_id INTEGER NOT NULL, "
                + "msg_id INTEGER NOT NULL, "
                + "version INTEGER NOT NULL, "
                + "sender_id INTEGER DEFAULT 0, "
                + "sender_name TEXT DEFAULT '', "
                + "dialog_title TEXT DEFAULT '', "
                + "old_text TEXT NOT NULL DEFAULT '', "
                + "current_text TEXT NOT NULL DEFAULT '', "
                + "edited_at INTEGER NOT NULL, "
                + "is_channel INTEGER DEFAULT 0, "
                + "PRIMARY KEY (account, dialog_id, msg_id, version)"
                + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_edit_acc_at ON " + TABLE_EDITED + " (account, edited_at DESC);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_edit_acc_dialog ON " + TABLE_EDITED + " (account, dialog_id, edited_at DESC);");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS chat_notes;");
        onCreate(db);
    }

    // =========================================================================
    // LOCK-FREE DELETED TIMESTAMP CACHE (UI THREAD BADGE RENDERING)
    // =========================================================================

    public static void clearCachesForTest() {
        DELETED_AT_CACHE.clear();
        EDITED_KEYS_CACHE.clear();
    }

    public static void warmCacheAsync() {
        if (cacheWarmed) return;
        try {
            ModuleStorage.getStorage().post(() -> {
                if (cacheWarmed) return;
                VaultDatabase db = getInstance();
                if (db == null) return;
                if (db.loadRecentTimestampsIntoCache()) {
                    db.loadEditedKeysIntoCache();
                    cacheWarmed = true;
                }
            });
        } catch (Throwable ignored) {}
    }

    private boolean loadRecentTimestampsIntoCache() {
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            c = db.rawQuery("SELECT account, dialog_id, msg_id, deleted_at, is_channel FROM " + TABLE_DELETED
                    + " ORDER BY deleted_at DESC LIMIT " + MAX_CACHE_ENTRIES, null);
            while (c.moveToNext()) {
                putTimestampCache(c.getInt(0), c.getLong(1), c.getInt(2), c.getLong(3), c.getInt(4) != 0);
            }
            return true;
        } catch (Throwable t) {
            Logger.w("VaultDatabase.loadRecentTimestampsIntoCache failed", t);
            return false;
        } finally {
            closeQuietly(c);
        }
    }

    private void loadEditedKeysIntoCache() {
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            c = db.rawQuery("SELECT DISTINCT account, dialog_id, msg_id FROM " + TABLE_EDITED, null);
            while (c.moveToNext()) {
                EDITED_KEYS_CACHE.add(cacheKey(c.getInt(0), c.getLong(1), c.getInt(2)));
            }
        } catch (Throwable t) {
            Logger.w("VaultDatabase.loadEditedKeysIntoCache failed", t);
        } finally {
            closeQuietly(c);
        }
    }

    private static boolean isMainThread() {
        return MainThread.isMainThread();
    }

    /**
     * Lock-free UI-thread check for whether a message has recorded edit history.
     * Uses the warmed in-memory key set to avoid running SQLite queries on the main thread.
     */
    public boolean hasEditHistoryFast(int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId <= 0) return false;
        String key = cacheKey(account, dialogId, msgId);
        if (EDITED_KEYS_CACHE.contains(key)) return true;
        if (cacheWarmed) return false;
        warmCacheAsync();
        if (isMainThread()) {
            // Never open SQLite synchronously on the UI thread during cold start
            return false;
        }
        boolean exists = hasEditHistory(account, dialogId, msgId);
        if (exists) EDITED_KEYS_CACHE.add(key);
        return exists;
    }

    public static long getCachedDeletedAtMs(int account, long dialogId, int msgId, boolean isChannel) {
        if (msgId <= 0) return 0L;
        if (dialogId != 0L) {
            Long exact = DELETED_AT_CACHE.get(cacheKey(account, dialogId, msgId));
            if (exact != null) return exact;
        }
        if (!isChannel) {
            Long byMsg = DELETED_AT_CACHE.get(cacheKey(account, 0L, msgId));
            if (byMsg != null) return byMsg;
        }
        return 0L;
    }

    public static void putTimestampCache(int account, long dialogId, int msgId, long deletedAtMs, boolean isChannel) {
        if (msgId <= 0 || deletedAtMs <= 0L) return;
        if (DELETED_AT_CACHE.size() > MAX_CACHE_ENTRIES * 2) {
            DELETED_AT_CACHE.clear();
            cacheWarmed = false;
        }
        if (dialogId != 0L) {
            DELETED_AT_CACHE.putIfAbsent(cacheKey(account, dialogId, msgId), deletedAtMs);
        }
        if (!isChannel) {
            DELETED_AT_CACHE.putIfAbsent(cacheKey(account, 0L, msgId), deletedAtMs);
        }
    }

    static void removeTimestampCache(int account, long dialogId, int msgId, boolean isChannel) {
        if (dialogId != 0L) {
            DELETED_AT_CACHE.remove(cacheKey(account, dialogId, msgId));
        }
        if (!isChannel) {
            DELETED_AT_CACHE.remove(cacheKey(account, 0L, msgId));
        }
    }

    static String cacheKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    // =========================================================================
    // MODULE 1: DELETED MESSAGES
    // =========================================================================

    public int saveDeletedEntriesBatchSync(List<DeletedEntry> entries) {
        return VaultDeletedStore.saveDeletedEntriesBatchSync(this, entries);
    }

    public DeletedEntry getDeletedEntry(int account, long dialogId, int msgId, boolean isChannel) {
        return VaultDeletedStore.getDeletedEntry(this, account, dialogId, msgId, isChannel);
    }

    public List<DeletedEntry> listDeletedEntries(
            int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.listDeletedEntries(this, account, filterDialogId, searchQuery, limit, offset, excludedDialogIds);
    }

    public List<DeletedEntry> listDeletedEntriesWithRawData(
            int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.listDeletedEntriesWithRawData(this, account, filterDialogId, limit, excludedDialogIds);
    }

    public List<DialogSummary> listDeletedDialogs(int account, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.listDeletedDialogs(this, account, excludedDialogIds);
    }

    public int deleteDeletedEntry(int account, long dialogId, int msgId, boolean isChannel) {
        return VaultDeletedStore.deleteDeletedEntry(this, account, dialogId, msgId, isChannel);
    }

    public int deleteDeletedDialogEntries(int account, long dialogId) {
        return VaultDeletedStore.deleteDeletedDialogEntries(this, account, dialogId);
    }

    public int clearDeletedForAccount(int account, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.clearDeletedForAccount(this, account, excludedDialogIds);
    }

    // =========================================================================
    // MODULE 2: EDITED MESSAGES
    // =========================================================================

    /**
     * Records a new edit transition asynchronously on TeleVip's storage thread.
     * Consecutive duplicate observations of the exact same transition (e.g. from overlapping
     * edit hooks) are deduplicated while genuine reverts ({@code A -> B -> A}) are preserved.
     */
    public void recordEditAsync(
            final int account,
            final long dialogId,
            final int msgId,
            final long senderId,
            final String senderName,
            final String dialogTitle,
            final String oldText,
            final String currentText,
            final boolean isChannel) {
        VaultEditedStore.recordEditAsync(
                this, account, dialogId, msgId, senderId, senderName, dialogTitle, oldText, currentText, isChannel);
    }

    public void recordEditSync(
            int account,
            long dialogId,
            int msgId,
            long senderId,
            String senderName,
            String dialogTitle,
            String oldText,
            String currentText,
            long editedAtMs,
            boolean isChannel) {
        VaultEditedStore.recordEditSync(
                this, account, dialogId, msgId, senderId, senderName, dialogTitle, oldText, currentText, editedAtMs, isChannel);
    }

    public int saveImportedEditRecordsBatchSync(List<EditedRecord> records) {
        return VaultEditedStore.saveImportedEditRecordsBatchSync(this, records);
    }

    public boolean hasEditHistory(int account, long dialogId, int msgId) {
        return VaultEditedStore.hasEditHistory(this, account, dialogId, msgId);
    }

    public List<EditedRecord> getEditVersions(int account, long dialogId, int msgId) {
        return VaultEditedStore.getEditVersions(this, account, dialogId, msgId);
    }

    public List<EditedRecord> listAllEditRecords(
            int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        return VaultEditedStore.listAllEditRecords(this, account, filterDialogId, limit, excludedDialogIds);
    }

    /**
     * Lists edited messages grouped by {@code (dialog_id, msg_id)} ordered by most recent edit,
     * with search across old/current text, sender name, and chat title.
     */
    public List<EditedMessageSummary> listEditedMessages(
            int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        return VaultEditedStore.listEditedMessages(
                this, account, filterDialogId, searchQuery, limit, offset, excludedDialogIds);
    }

    public List<DialogSummary> listEditedDialogs(int account, Set<Long> excludedDialogIds) {
        return VaultEditedStore.listEditedDialogs(this, account, excludedDialogIds);
    }

    public int deleteEditedMessage(int account, long dialogId, int msgId) {
        return VaultEditedStore.deleteEditedMessage(this, account, dialogId, msgId);
    }

    public int deleteEditedDialogEntries(int account, long dialogId) {
        return VaultEditedStore.deleteEditedDialogEntries(this, account, dialogId);
    }

    public int clearEditedForAccount(int account, Set<Long> excludedDialogIds) {
        return VaultEditedStore.clearEditedForAccount(this, account, excludedDialogIds);
    }

    // =========================================================================
    // UNIFIED VAULT STATS, TTL CLEANUP & CLEAR ALL
    // =========================================================================

    public VaultStats getStats(int account, Set<Long> excludedDialogIds) {
        int delCount = 0;
        int delDialogs = 0;
        int editMsgs = 0;
        int editVers = 0;
        int editDialogs = 0;
        boolean hasExcluded = excludedDialogIds != null && !excludedDialogIds.isEmpty();
        long dbBytes = 0L;
        long mediaBytes = 0L;
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder q1 = new StringBuilder("SELECT COUNT(*), COUNT(DISTINCT dialog_id) FROM " + TABLE_DELETED + " WHERE account = ?");
            List<String> a1 = new ArrayList<>();
            a1.add(String.valueOf(account));
            appendExcludedDialogsClause(q1, a1, excludedDialogIds);
            c = db.rawQuery(q1.toString(), a1.toArray(new String[0]));
            if (c.moveToFirst()) {
                delCount = c.getInt(0);
                delDialogs = c.getInt(1);
            }
            closeQuietly(c);
            c = null;

            StringBuilder q2 = new StringBuilder("SELECT COUNT(*), COUNT(DISTINCT dialog_id) FROM " + TABLE_EDITED + " WHERE account = ?");
            List<String> a2 = new ArrayList<>();
            a2.add(String.valueOf(account));
            appendExcludedDialogsClause(q2, a2, excludedDialogIds);
            c = db.rawQuery(q2.toString(), a2.toArray(new String[0]));
            if (c.moveToFirst()) {
                editVers = c.getInt(0);
                editDialogs = c.getInt(1);
            }
            closeQuietly(c);
            c = null;

            StringBuilder q3 = new StringBuilder("SELECT COUNT(*) FROM (SELECT 1 FROM " + TABLE_EDITED + " WHERE account = ?");
            List<String> a3 = new ArrayList<>();
            a3.add(String.valueOf(account));
            appendExcludedDialogsClause(q3, a3, excludedDialogIds);
            q3.append(" GROUP BY dialog_id, msg_id)");
            c = db.rawQuery(q3.toString(), a3.toArray(new String[0]));
            if (c.moveToFirst()) {
                editMsgs = c.getInt(0);
            }
            closeQuietly(c);
            c = null;

            if (hasExcluded) {
                mediaBytes = VaultDeletedStore.computeVisibleMediaBytes(db, account, excludedDialogIds);
                if (delCount > 0 || editVers > 0) {
                    dbBytes = computeVisibleDbFootprintBytes(db, account, excludedDialogIds);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }

        if (!hasExcluded) {
            dbBytes = VaultPaths.getDatabaseFootprintBytes();
            mediaBytes = VaultMediaStore.getTotalMediaBytes();
        }
        return new VaultStats(delCount, delDialogs, editMsgs, editVers, editDialogs, dbBytes, mediaBytes);
    }

    private long computeVisibleDbFootprintBytes(SQLiteDatabase db, int account, Set<Long> excludedDialogIds) {
        long total = 0L;
        Cursor c = null;
        try {
            StringBuilder qDel = new StringBuilder(
                    "SELECT COALESCE(SUM(COALESCE(LENGTH(raw_data), 0) + LENGTH(COALESCE(message_text, '')) "
                            + "+ LENGTH(COALESCE(media_summary, '')) + LENGTH(COALESCE(sender_name, '')) "
                            + "+ LENGTH(COALESCE(dialog_title, ''))), 0) FROM " + TABLE_DELETED + " WHERE account = ?");
            List<String> aDel = new ArrayList<>();
            aDel.add(String.valueOf(account));
            appendExcludedDialogsClause(qDel, aDel, excludedDialogIds);
            c = db.rawQuery(qDel.toString(), aDel.toArray(new String[0]));
            if (c.moveToFirst()) {
                total += c.getLong(0);
            }
            closeQuietly(c);
            c = null;

            StringBuilder qEdit = new StringBuilder(
                    "SELECT COALESCE(SUM(LENGTH(COALESCE(old_text, '')) + LENGTH(COALESCE(current_text, '')) "
                            + "+ LENGTH(COALESCE(sender_name, '')) + LENGTH(COALESCE(dialog_title, ''))), 0) FROM "
                            + TABLE_EDITED + " WHERE account = ?");
            List<String> aEdit = new ArrayList<>();
            aEdit.add(String.valueOf(account));
            appendExcludedDialogsClause(qEdit, aEdit, excludedDialogIds);
            c = db.rawQuery(qEdit.toString(), aEdit.toArray(new String[0]));
            if (c.moveToFirst()) {
                total += c.getLong(0);
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return total;
    }

    static void appendExcludedDialogsClause(StringBuilder sql, List<String> args, Set<Long> excludedDialogIds) {
        if (excludedDialogIds == null || excludedDialogIds.isEmpty()) return;
        boolean useBindParams = excludedDialogIds.size() <= MAX_SQL_BIND_ARGS;
        sql.append(" AND dialog_id NOT IN (");
        boolean first = true;
        for (Long id : excludedDialogIds) {
            if (id == null) continue;
            if (!first) sql.append(',');
            if (useBindParams) {
                sql.append('?');
                args.add(String.valueOf(id));
            } else {
                // Inline primitive long literals when exceeding SQLite's bind-variable budget
                sql.append(id.longValue());
            }
            first = false;
        }
        if (first) {
            // Set contained only nulls; ensure valid SQL by emitting dummy impossible match
            sql.append("0");
        }
        sql.append(')');
    }

    /**
     * Prunes entries older than {@code ttlDays} across both Deleted Messages (with their media)
     * and Edited Messages.
     */
    public int pruneExpired(int ttlDays) {
        if (ttlDays <= 0) return 0;
        long cutoff = System.currentTimeMillis() - ttlDays * 24L * 60L * 60L * 1000L;
        int totalRemoved = 0;
        try {
            SQLiteDatabase db = getWritableDatabase();
            String delWhere = "deleted_at < ?";
            String[] delArgs = new String[]{String.valueOf(cutoff)};
            List<String> mediaPaths = VaultDeletedStore.queryDeletedMediaPaths(db, delWhere, delArgs);
            int delRemoved = db.delete(TABLE_DELETED, delWhere, delArgs);
            if (delRemoved > 0) {
                DELETED_AT_CACHE.entrySet().removeIf(e -> e.getValue() < cutoff);
            }
            VaultMediaStore.deleteFilesSafe(mediaPaths);
            totalRemoved += delRemoved;

            int editRemoved = db.delete(TABLE_EDITED, "edited_at < ?", new String[]{String.valueOf(cutoff)});
            if (editRemoved > 0) {
                EDITED_KEYS_CACHE.clear();
                loadEditedKeysIntoCache();
            }
            totalRemoved += editRemoved;
        } catch (Throwable t) {
            Logger.e(t);
        }
        return totalRemoved;
    }

    public int clearAllForAccount(int account, Set<Long> excludedDialogIds) {
        int del = clearDeletedForAccount(account, excludedDialogIds);
        int edit = clearEditedForAccount(account, excludedDialogIds);
        return del + edit;
    }

    static void closeQuietly(Cursor c) {
        if (c != null) {
            try { c.close(); } catch (Throwable ignored) {}
        }
    }
}
