package com.magiii.televipnext.vault;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Looper;

import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.vault.VaultModels.ChatNote;
import com.magiii.televipnext.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.vault.VaultModels.DialogSummary;
import com.magiii.televipnext.vault.VaultModels.EditedMessageSummary;
import com.magiii.televipnext.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.vault.VaultModels.VaultStats;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified WAL-enabled SQLite database for TeleVip Next's Centralized Vault
 * ({@code TeleVipNext/vault/televipnext_vault.db}).
 * <p>
 * Stores all private/sensitive archived data cleanly in normalized tables:
 * <ul>
 *     <li>{@code deleted_messages} — deleted message snapshots, timestamps, raw TL payloads, and media paths</li>
 *     <li>{@code edited_messages} — ordered edit transitions with sender/chat metadata and timestamps</li>
 *     <li>{@code chat_notes} — private per-chat notes</li>
 * </ul>
 */
public final class VaultDatabase extends SQLiteOpenHelper {

    public static final int DB_VERSION = 1;
    private static final String TABLE_DELETED = "deleted_messages";
    private static final String TABLE_EDITED = "edited_messages";
    private static final String TABLE_CHAT_NOTES = "chat_notes";
    private static final int MAX_CACHE_ENTRIES = 8192;
    private static final int MAX_SQL_BIND_ARGS = 500;
    private static final Object EDIT_WRITE_LOCK = new Object();

    private static volatile VaultDatabase instance;
    private static volatile boolean cacheWarmed = false;

    // Lock-free UI-thread lookup: "account:dialogId:msgId" and "account:0:msgId" -> deletedAtMs
    private static final ConcurrentHashMap<String, Long> DELETED_AT_CACHE = new ConcurrentHashMap<>();
    // Lock-free UI-thread lookup: "account:dialogId:msgId" -> message has recorded edit history
    private static final Set<String> EDITED_KEYS_CACHE = ConcurrentHashMap.newKeySet();
    // Lock-free UI-thread lookup: "account:dialogId" -> private ChatNote
    private static final ConcurrentHashMap<String, ChatNote> NOTES_CACHE = new ConcurrentHashMap<>();
    private static volatile boolean notesCacheWarmed = false;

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

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_CHAT_NOTES + " ("
                + "account INTEGER NOT NULL, "
                + "dialog_id INTEGER NOT NULL, "
                + "dialog_title TEXT DEFAULT '', "
                + "note_text TEXT NOT NULL DEFAULT '', "
                + "pinned INTEGER DEFAULT 0, "
                + "created_at INTEGER NOT NULL, "
                + "updated_at INTEGER NOT NULL, "
                + "PRIMARY KEY (account, dialog_id)"
                + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_notes_acc_upd ON " + TABLE_CHAT_NOTES + " (account, pinned DESC, updated_at DESC);");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        onCreate(db);
    }

    // =========================================================================
    // LOCK-FREE DELETED TIMESTAMP CACHE (UI THREAD BADGE RENDERING)
    // =========================================================================

    public static void warmCacheAsync() {
        if (cacheWarmed) return;
        try {
            MessageStorage.getStorage().post(() -> {
                if (cacheWarmed) return;
                VaultDatabase db = getInstance();
                if (db == null) return;
                if (db.loadRecentTimestampsIntoCache()) {
                    db.loadEditedKeysIntoCache();
                    db.loadChatNotesIntoCache();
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
            logWarn("VaultDatabase.loadRecentTimestampsIntoCache failed", t);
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
            logWarn("VaultDatabase.loadEditedKeysIntoCache failed", t);
        } finally {
            closeQuietly(c);
        }
    }

    private void loadChatNotesIntoCache() {
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            c = db.rawQuery("SELECT account, dialog_id, dialog_title, note_text, pinned, created_at, updated_at FROM "
                    + TABLE_CHAT_NOTES, null);
            while (c.moveToNext()) {
                ChatNote note = readChatNote(c);
                if (!note.noteText.isEmpty()) {
                    NOTES_CACHE.put(noteCacheKey(note.account, note.dialogId), note);
                }
            }
            notesCacheWarmed = true;
        } catch (Throwable t) {
            logWarn("VaultDatabase.loadChatNotesIntoCache failed", t);
        } finally {
            closeQuietly(c);
        }
    }

    private static boolean isMainThread() {
        try {
            Looper main = Looper.getMainLooper();
            return main != null && Looper.myLooper() == main;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void logWarn(String msg, Throwable t) {
        try {
            Logger.w(msg + (t != null && t.getMessage() != null ? ": " + t.getMessage() : ""));
        } catch (Throwable ignored) {}
    }

    private static String noteCacheKey(int account, long dialogId) {
        return account + ":" + dialogId;
    }

    public static ChatNote getNoteFast(int account, long dialogId) {
        if (dialogId == 0L) return null;
        String key = noteCacheKey(account, dialogId);
        ChatNote cached = NOTES_CACHE.get(key);
        if (cached != null) return cached;
        if (notesCacheWarmed) return null;
        warmCacheAsync();
        if (isMainThread()) {
            // Never open SQLite synchronously on the UI thread during cold start
            return null;
        }
        VaultDatabase db = getInstance();
        if (db == null) return null;
        ChatNote loaded = db.getNoteSync(account, dialogId);
        if (loaded != null && !loaded.noteText.isEmpty()) {
            NOTES_CACHE.put(key, loaded);
        }
        return loaded;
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

    private static void removeTimestampCache(int account, long dialogId, int msgId, boolean isChannel) {
        if (dialogId != 0L) {
            DELETED_AT_CACHE.remove(cacheKey(account, dialogId, msgId));
        }
        if (!isChannel) {
            DELETED_AT_CACHE.remove(cacheKey(account, 0L, msgId));
        }
    }

    private static String cacheKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    // =========================================================================
    // MODULE 1: DELETED MESSAGES
    // =========================================================================

    public void saveDeletedEntrySync(DeletedEntry entry) {
        if (entry == null || entry.msgId <= 0) return;
        try {
            SQLiteDatabase db = getWritableDatabase();
            upsertDeletedEntry(db, entry);
            putTimestampCache(entry.account, entry.dialogId, entry.msgId, entry.deletedAtMs, entry.isChannel);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public int saveDeletedEntriesBatchSync(List<DeletedEntry> entries) {
        if (entries == null || entries.isEmpty()) return 0;
        List<DeletedEntry> applied = new ArrayList<>(entries.size());
        SQLiteDatabase db = null;
        boolean inTx = false;
        boolean committed = false;
        try {
            db = getWritableDatabase();
            db.beginTransaction();
            inTx = true;
            for (DeletedEntry entry : entries) {
                if (entry == null || entry.msgId <= 0) continue;
                upsertDeletedEntry(db, entry);
                applied.add(entry);
            }
            db.setTransactionSuccessful();
            committed = true;
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (inTx && db != null) {
                try {
                    db.endTransaction();
                } catch (Throwable t) {
                    committed = false;
                    Logger.e(t);
                }
            }
        }
        if (!committed) return 0;
        for (DeletedEntry entry : applied) {
            putTimestampCache(entry.account, entry.dialogId, entry.msgId, entry.deletedAtMs, entry.isChannel);
        }
        return applied.size();
    }

    private static void upsertDeletedEntry(SQLiteDatabase db, DeletedEntry entry) {
        ContentValues cv = new ContentValues();
        cv.put("account", entry.account);
        cv.put("dialog_id", entry.dialogId);
        cv.put("msg_id", entry.msgId);
        cv.put("sender_id", entry.senderId);
        cv.put("sender_name", entry.senderName);
        cv.put("dialog_title", entry.dialogTitle);
        cv.put("message_text", entry.messageText);
        cv.put("media_summary", entry.mediaSummary);
        cv.put("sent_at", entry.sentAtSec);
        cv.put("deleted_at", entry.deletedAtMs);
        cv.put("is_channel", entry.isChannel ? 1 : 0);
        if (entry.rawData != null && entry.rawData.length > 0) {
            cv.put("raw_data", entry.rawData);
        }
        cv.put("media_path", entry.mediaPath);
        long inserted = db.insertWithOnConflict(TABLE_DELETED, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
        if (inserted == -1L) {
            ContentValues patch = new ContentValues();
            if (!entry.messageText.isEmpty()) patch.put("message_text", entry.messageText);
            if (!entry.mediaSummary.isEmpty()) patch.put("media_summary", entry.mediaSummary);
            if (!entry.senderName.isEmpty()) patch.put("sender_name", entry.senderName);
            if (!entry.dialogTitle.isEmpty()) patch.put("dialog_title", entry.dialogTitle);
            if (entry.senderId != 0L) patch.put("sender_id", entry.senderId);
            if (entry.sentAtSec > 0L) patch.put("sent_at", entry.sentAtSec);
            if (entry.rawData != null && entry.rawData.length > 0) patch.put("raw_data", entry.rawData);
            if (!entry.mediaPath.isEmpty()) patch.put("media_path", entry.mediaPath);
            if (patch.size() > 0) {
                db.update(TABLE_DELETED, patch, "account = ? AND dialog_id = ? AND msg_id = ?",
                        new String[]{String.valueOf(entry.account), String.valueOf(entry.dialogId), String.valueOf(entry.msgId)});
            }
        }
    }

    public DeletedEntry getDeletedEntry(int account, long dialogId, int msgId, boolean isChannel) {
        if (msgId <= 0) return null;
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            if (dialogId != 0L) {
                c = db.rawQuery("SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                                + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path, raw_data FROM " + TABLE_DELETED
                                + " WHERE account = ? AND dialog_id = ? AND msg_id = ? LIMIT 1",
                        new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
                if (c.moveToFirst()) return readDeletedEntry(c, true);
                closeQuietly(c);
                c = null;
            }
            if (!isChannel) {
                c = db.rawQuery("SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                                + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path, raw_data FROM " + TABLE_DELETED
                                + " WHERE account = ? AND is_channel = 0 AND msg_id = ? ORDER BY deleted_at DESC LIMIT 1",
                        new String[]{String.valueOf(account), String.valueOf(msgId)});
                if (c.moveToFirst()) return readDeletedEntry(c, true);
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return null;
    }

    public List<DeletedEntry> listDeletedEntries(int account, long filterDialogId, String searchQuery, int limit, int offset) {
        return listDeletedEntries(account, filterDialogId, searchQuery, limit, offset, null);
    }

    public List<DeletedEntry> listDeletedEntries(
            int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        List<DeletedEntry> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                            + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path FROM " + TABLE_DELETED
                            + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            String q = searchQuery != null ? searchQuery.trim() : "";
            if (!q.isEmpty()) {
                sql.append(" AND (message_text LIKE ? OR sender_name LIKE ? OR dialog_title LIKE ? OR media_summary LIKE ?)");
                String like = "%" + q + "%";
                args.add(like);
                args.add(like);
                args.add(like);
                args.add(like);
            }
            sql.append(" ORDER BY deleted_at DESC LIMIT ? OFFSET ?");
            args.add(String.valueOf(Math.max(1, limit)));
            args.add(String.valueOf(Math.max(0, offset)));

            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readDeletedEntry(c, false));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public List<DeletedEntry> listDeletedEntriesWithRawData(int account, long filterDialogId, int limit) {
        return listDeletedEntriesWithRawData(account, filterDialogId, limit, null);
    }

    public List<DeletedEntry> listDeletedEntriesWithRawData(
            int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        List<DeletedEntry> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                            + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path, raw_data FROM " + TABLE_DELETED
                            + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" ORDER BY deleted_at DESC LIMIT ?");
            args.add(String.valueOf(Math.max(1, limit)));
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readDeletedEntry(c, true));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public List<DialogSummary> listDeletedDialogs(int account) {
        return listDeletedDialogs(account, null);
    }

    public List<DialogSummary> listDeletedDialogs(int account, Set<Long> excludedDialogIds) {
        List<DialogSummary> out = new ArrayList<>();
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT dialog_id, MAX(dialog_title), COUNT(*), MAX(deleted_at) FROM " + TABLE_DELETED
                            + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" GROUP BY dialog_id ORDER BY MAX(deleted_at) DESC LIMIT 60");
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(new DialogSummary(c.getLong(0), c.getString(1), c.getInt(2), c.getLong(3)));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public int deleteDeletedEntry(int account, long dialogId, int msgId, boolean isChannel) {
        removeTimestampCache(account, dialogId, msgId, isChannel);
        try {
            SQLiteDatabase db = getWritableDatabase();
            String where;
            String[] args;
            if (dialogId != 0L) {
                where = "account = ? AND dialog_id = ? AND msg_id = ?";
                args = new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)};
            } else if (!isChannel) {
                where = "account = ? AND is_channel = 0 AND msg_id = ?";
                args = new String[]{String.valueOf(account), String.valueOf(msgId)};
            } else {
                return 0;
            }
            List<long[]> affectedKeys = queryDeletedCacheKeys(db, where, args);
            List<String> mediaPaths = queryDeletedMediaPaths(db, where, args);
            int removed = db.delete(TABLE_DELETED, where, args);
            for (long[] k : affectedKeys) {
                removeTimestampCache(account, k[0], (int) k[1], k[2] != 0L);
            }
            VaultMediaStore.deleteFilesSafe(mediaPaths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    public int deleteDeletedDialogEntries(int account, long dialogId) {
        try {
            SQLiteDatabase db = getWritableDatabase();
            String where = "account = ? AND dialog_id = ?";
            String[] args = new String[]{String.valueOf(account), String.valueOf(dialogId)};
            List<long[]> affectedKeys = queryDeletedCacheKeys(db, where, args);
            List<String> mediaPaths = queryDeletedMediaPaths(db, where, args);
            int removed = db.delete(TABLE_DELETED, where, args);
            if (removed > 0) {
                String prefix = account + ":" + dialogId + ":";
                DELETED_AT_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
                for (long[] k : affectedKeys) {
                    if (k[2] == 0L) {
                        DELETED_AT_CACHE.remove(cacheKey(account, 0L, (int) k[1]));
                    }
                }
            }
            VaultMediaStore.deleteFilesSafe(mediaPaths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    private static List<long[]> queryDeletedCacheKeys(SQLiteDatabase db, String where, String[] args) {
        List<long[]> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT dialog_id, msg_id, is_channel FROM " + TABLE_DELETED + " WHERE " + where, args);
            while (c.moveToNext()) {
                out.add(new long[]{c.getLong(0), c.getInt(1), c.getInt(2)});
            }
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public int clearDeletedForAccount(int account) {
        try {
            SQLiteDatabase db = getWritableDatabase();
            String where = "account = ?";
            String[] args = new String[]{String.valueOf(account)};
            List<String> mediaPaths = queryDeletedMediaPaths(db, where, args);
            int removed = db.delete(TABLE_DELETED, where, args);
            String prefix = account + ":";
            DELETED_AT_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
            VaultMediaStore.deleteFilesSafe(mediaPaths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    private static List<String> queryDeletedMediaPaths(SQLiteDatabase db, String where, String[] args) {
        List<String> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT media_path FROM " + TABLE_DELETED + " WHERE " + where
                    + " AND media_path IS NOT NULL AND media_path != ''", args);
            while (c.moveToNext()) {
                String p = c.getString(0);
                if (p != null && !p.isEmpty()) out.add(p);
            }
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    private static DeletedEntry readDeletedEntry(Cursor c, boolean includeRaw) {
        String mediaPath = c.getString(11);
        byte[] raw = includeRaw ? c.getBlob(12) : null;
        return new DeletedEntry(
                c.getInt(0),
                c.getLong(1),
                c.getInt(2),
                c.getLong(3),
                c.getString(4),
                c.getString(5),
                c.getString(6),
                c.getString(7),
                c.getLong(8),
                c.getLong(9),
                c.getInt(10) != 0,
                raw,
                mediaPath
        );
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
        if (dialogId == 0L || msgId <= 0 || oldText == null || oldText.isEmpty()) return;
        final long nowMs = System.currentTimeMillis();
        try {
            MessageStorage.getStorage().post(() -> recordEditSync(
                    account, dialogId, msgId, senderId, senderName, dialogTitle,
                    oldText, currentText, nowMs, isChannel));
        } catch (Throwable t) {
            Logger.e(t);
        }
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
        if (dialogId == 0L || msgId <= 0 || oldText == null || oldText.isEmpty()) return;
        String safeCurr = currentText != null ? currentText : "";
        String safeSender = senderName != null ? senderName : "";
        String safeDialog = dialogTitle != null ? dialogTitle : "";
        long ts = editedAtMs > 0L ? editedAtMs : System.currentTimeMillis();

        synchronized (EDIT_WRITE_LOCK) {
            SQLiteDatabase db = null;
            boolean inTx = false;
            boolean committed = false;
            boolean shouldCacheKey = false;
            Cursor c = null;
            try {
                db = getWritableDatabase();
                db.beginTransaction();
                inTx = true;

                int latestVersion = 0;
                String latestOld = null;
                String latestCurr = null;
                c = db.rawQuery("SELECT version, old_text, current_text FROM " + TABLE_EDITED
                                + " WHERE account = ? AND dialog_id = ? AND msg_id = ?"
                                + " ORDER BY version DESC LIMIT 1",
                        new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
                if (c.moveToFirst()) {
                    latestVersion = c.getInt(0);
                    latestOld = c.getString(1);
                    latestCurr = c.getString(2);
                }
                closeQuietly(c);
                c = null;

                if (latestVersion > 0 && oldText.equals(latestOld)) {
                    boolean sameCurr = safeCurr.equals(latestCurr != null ? latestCurr : "");
                    if (sameCurr || safeCurr.isEmpty()) {
                        // Duplicate observation from another hook; only enrich missing metadata if any
                        ContentValues patch = new ContentValues();
                        if (!safeSender.isEmpty()) patch.put("sender_name", safeSender);
                        if (!safeDialog.isEmpty()) patch.put("dialog_title", safeDialog);
                        if (senderId != 0L) patch.put("sender_id", senderId);
                        if (patch.size() > 0) {
                            db.update(TABLE_EDITED, patch,
                                    "account = ? AND dialog_id = ? AND msg_id = ? AND version = ?",
                                    new String[]{String.valueOf(account), String.valueOf(dialogId),
                                            String.valueOf(msgId), String.valueOf(latestVersion)});
                        }
                        db.setTransactionSuccessful();
                        committed = true;
                        shouldCacheKey = true;
                    } else if (latestCurr == null || latestCurr.isEmpty()) {
                        ContentValues patch = new ContentValues();
                        patch.put("current_text", safeCurr);
                        if (!safeSender.isEmpty()) patch.put("sender_name", safeSender);
                        if (!safeDialog.isEmpty()) patch.put("dialog_title", safeDialog);
                        if (senderId != 0L) patch.put("sender_id", senderId);
                        db.update(TABLE_EDITED, patch,
                                "account = ? AND dialog_id = ? AND msg_id = ? AND version = ?",
                                new String[]{String.valueOf(account), String.valueOf(dialogId),
                                        String.valueOf(msgId), String.valueOf(latestVersion)});
                        db.setTransactionSuccessful();
                        committed = true;
                        shouldCacheKey = true;
                    }
                }

                if (!committed) {
                    ContentValues cv = new ContentValues();
                    cv.put("account", account);
                    cv.put("dialog_id", dialogId);
                    cv.put("msg_id", msgId);
                    cv.put("version", latestVersion + 1);
                    cv.put("sender_id", senderId);
                    cv.put("sender_name", safeSender);
                    cv.put("dialog_title", safeDialog);
                    cv.put("old_text", oldText);
                    cv.put("current_text", safeCurr);
                    cv.put("edited_at", ts);
                    cv.put("is_channel", isChannel ? 1 : 0);
                    db.insertWithOnConflict(TABLE_EDITED, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                    db.setTransactionSuccessful();
                    committed = true;
                    shouldCacheKey = true;
                }
            } catch (Throwable t) {
                Logger.e(t);
            } finally {
                closeQuietly(c);
                if (inTx && db != null) {
                    try {
                        db.endTransaction();
                    } catch (Throwable t) {
                        committed = false;
                        Logger.e(t);
                    }
                }
            }
            if (committed && shouldCacheKey) {
                EDITED_KEYS_CACHE.add(cacheKey(account, dialogId, msgId));
            }
        }
    }

    /**
     * Imports a versioned {@link EditedRecord} without corrupting existing rows when per-device
     * version numbers collide: deduplicates by transition content {@code (old_text, current_text)}
     * and appends genuinely distinct versions at {@code maxVersion + 1}.
     */
    public void saveImportedEditRecordSync(EditedRecord rec) {
        if (rec == null || rec.dialogId == 0L || rec.msgId <= 0 || rec.oldText.isEmpty()) return;
        synchronized (EDIT_WRITE_LOCK) {
            try {
                SQLiteDatabase db = getWritableDatabase();
                upsertImportedEditRecord(db, rec);
                EDITED_KEYS_CACHE.add(cacheKey(rec.account, rec.dialogId, rec.msgId));
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    public int saveImportedEditRecordsBatchSync(List<EditedRecord> records) {
        if (records == null || records.isEmpty()) return 0;
        synchronized (EDIT_WRITE_LOCK) {
            List<String> keysToCache = new ArrayList<>(records.size());
            int saved = 0;
            SQLiteDatabase db = null;
            boolean inTx = false;
            boolean committed = false;
            try {
                db = getWritableDatabase();
                db.beginTransaction();
                inTx = true;
                for (EditedRecord rec : records) {
                    if (rec == null || rec.dialogId == 0L || rec.msgId <= 0 || rec.oldText.isEmpty()) continue;
                    upsertImportedEditRecord(db, rec);
                    keysToCache.add(cacheKey(rec.account, rec.dialogId, rec.msgId));
                    saved++;
                }
                db.setTransactionSuccessful();
                committed = true;
            } catch (Throwable t) {
                Logger.e(t);
            } finally {
                if (inTx && db != null) {
                    try {
                        db.endTransaction();
                    } catch (Throwable t) {
                        committed = false;
                        Logger.e(t);
                    }
                }
            }
            if (!committed) return 0;
            EDITED_KEYS_CACHE.addAll(keysToCache);
            return saved;
        }
    }

    private static void upsertImportedEditRecord(SQLiteDatabase db, EditedRecord rec) {
        int maxVersion = 0;
        boolean targetVersionTaken = false;
        int targetVersion = Math.max(1, rec.version);
        String safeCurr = rec.currentText != null ? rec.currentText : "";
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT version, old_text, current_text FROM " + TABLE_EDITED
                            + " WHERE account = ? AND dialog_id = ? AND msg_id = ? ORDER BY version ASC",
                    new String[]{String.valueOf(rec.account), String.valueOf(rec.dialogId), String.valueOf(rec.msgId)});
            while (c.moveToNext()) {
                int v = c.getInt(0);
                String existingOld = c.getString(1);
                String existingCurr = c.getString(2);
                if (v > maxVersion) maxVersion = v;
                if (v == targetVersion) targetVersionTaken = true;
                if (rec.oldText.equals(existingOld)) {
                    String safeExistingCurr = existingCurr != null ? existingCurr : "";
                    boolean exactMatch = safeCurr.equals(safeExistingCurr)
                            || safeCurr.isEmpty()
                            || safeExistingCurr.isEmpty();
                    if (exactMatch) {
                        ContentValues patch = new ContentValues();
                        if (!rec.senderName.isEmpty()) patch.put("sender_name", rec.senderName);
                        if (!rec.dialogTitle.isEmpty()) patch.put("dialog_title", rec.dialogTitle);
                        if (safeExistingCurr.isEmpty() && !safeCurr.isEmpty()) patch.put("current_text", safeCurr);
                        if (rec.senderId != 0L) patch.put("sender_id", rec.senderId);
                        if (patch.size() > 0) {
                            db.update(TABLE_EDITED, patch,
                                    "account = ? AND dialog_id = ? AND msg_id = ? AND version = ?",
                                    new String[]{String.valueOf(rec.account), String.valueOf(rec.dialogId),
                                            String.valueOf(rec.msgId), String.valueOf(v)});
                        }
                        return;
                    }
                }
            }
        } finally {
            closeQuietly(c);
        }

        int insertVer = targetVersionTaken ? (maxVersion + 1) : targetVersion;
        ContentValues cv = new ContentValues();
        cv.put("account", rec.account);
        cv.put("dialog_id", rec.dialogId);
        cv.put("msg_id", rec.msgId);
        cv.put("version", insertVer);
        cv.put("sender_id", rec.senderId);
        cv.put("sender_name", rec.senderName);
        cv.put("dialog_title", rec.dialogTitle);
        cv.put("old_text", rec.oldText);
        cv.put("current_text", safeCurr);
        cv.put("edited_at", rec.editedAtMs > 0L ? rec.editedAtMs : System.currentTimeMillis());
        cv.put("is_channel", rec.isChannel ? 1 : 0);
        db.insertWithOnConflict(TABLE_EDITED, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public boolean hasEditHistory(int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId <= 0) return false;
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            c = db.rawQuery("SELECT 1 FROM " + TABLE_EDITED
                            + " WHERE account = ? AND dialog_id = ? AND msg_id = ? LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
            return c.moveToFirst();
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            closeQuietly(c);
        }
    }

    public List<EditedRecord> getEditVersions(int account, long dialogId, int msgId) {
        List<EditedRecord> out = new ArrayList<>();
        if (dialogId == 0L || msgId <= 0) return out;
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            c = db.rawQuery("SELECT account, dialog_id, msg_id, version, sender_id, sender_name, "
                            + "dialog_title, old_text, current_text, edited_at, is_channel FROM " + TABLE_EDITED
                            + " WHERE account = ? AND dialog_id = ? AND msg_id = ? ORDER BY version ASC",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
            while (c.moveToNext()) {
                out.add(readEditedRecord(c));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public List<EditedRecord> listAllEditRecords(int account, long filterDialogId, int limit) {
        return listAllEditRecords(account, filterDialogId, limit, null);
    }

    public List<EditedRecord> listAllEditRecords(
            int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        List<EditedRecord> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, version, sender_id, sender_name, "
                            + "dialog_title, old_text, current_text, edited_at, is_channel FROM " + TABLE_EDITED
                            + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" ORDER BY edited_at DESC, version ASC LIMIT ?");
            args.add(String.valueOf(Math.max(1, limit)));
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readEditedRecord(c));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    /**
     * Lists edited messages grouped by {@code (dialog_id, msg_id)} ordered by most recent edit,
     * with search across old/current text, sender name, and chat title.
     */
    public List<EditedMessageSummary> listEditedMessages(
            int account, long filterDialogId, String searchQuery, int limit, int offset) {
        return listEditedMessages(account, filterDialogId, searchQuery, limit, offset, null);
    }

    public List<EditedMessageSummary> listEditedMessages(
            int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        List<EditedMessageSummary> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder();
            List<String> args = new ArrayList<>();

            sql.append("SELECT g.dialog_id, g.msg_id, g.edit_count, g.latest_at, "
                    + "e.sender_id, e.sender_name, e.dialog_title, e.old_text, e.current_text, e.is_channel "
                    + "FROM (SELECT dialog_id, msg_id, COUNT(*) AS edit_count, MAX(version) AS max_ver, MAX(edited_at) AS latest_at "
                    + "FROM ").append(TABLE_EDITED).append(" WHERE account = ?");
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" GROUP BY dialog_id, msg_id");
            String q = searchQuery != null ? searchQuery.trim() : "";
            if (!q.isEmpty()) {
                sql.append(" HAVING MAX(CASE WHEN old_text LIKE ? OR current_text LIKE ? OR sender_name LIKE ? OR dialog_title LIKE ? THEN 1 ELSE 0 END) = 1");
                String like = "%" + q + "%";
                args.add(like);
                args.add(like);
                args.add(like);
                args.add(like);
            }
            sql.append(" ORDER BY latest_at DESC LIMIT ? OFFSET ?) g "
                    + "JOIN ").append(TABLE_EDITED).append(" e "
                    + "ON e.account = ? AND e.dialog_id = g.dialog_id AND e.msg_id = g.msg_id AND e.version = g.max_ver "
                    + "ORDER BY g.latest_at DESC");
            args.add(String.valueOf(Math.max(1, limit)));
            args.add(String.valueOf(Math.max(0, offset)));
            args.add(String.valueOf(account));

            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(new EditedMessageSummary(
                        account,
                        c.getLong(0),
                        c.getInt(1),
                        c.getLong(4),
                        c.getString(5),
                        c.getString(6),
                        c.getString(7),
                        c.getString(8),
                        c.getInt(2),
                        c.getLong(3),
                        c.getInt(9) != 0));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public List<DialogSummary> listEditedDialogs(int account) {
        return listEditedDialogs(account, null);
    }

    public List<DialogSummary> listEditedDialogs(int account, Set<Long> excludedDialogIds) {
        List<DialogSummary> out = new ArrayList<>();
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT dialog_id, MAX(dialog_title), COUNT(DISTINCT msg_id), MAX(edited_at) FROM " + TABLE_EDITED
                            + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" GROUP BY dialog_id ORDER BY MAX(edited_at) DESC LIMIT 60");
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(new DialogSummary(c.getLong(0), c.getString(1), c.getInt(2), c.getLong(3)));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public int deleteEditedMessage(int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId <= 0) return 0;
        EDITED_KEYS_CACHE.remove(cacheKey(account, dialogId, msgId));
        try {
            SQLiteDatabase db = getWritableDatabase();
            return db.delete(TABLE_EDITED, "account = ? AND dialog_id = ? AND msg_id = ?",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    public int deleteEditedDialogEntries(int account, long dialogId) {
        if (dialogId == 0L) return 0;
        String prefix = account + ":" + dialogId + ":";
        EDITED_KEYS_CACHE.removeIf(k -> k.startsWith(prefix));
        try {
            SQLiteDatabase db = getWritableDatabase();
            return db.delete(TABLE_EDITED, "account = ? AND dialog_id = ?",
                    new String[]{String.valueOf(account), String.valueOf(dialogId)});
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    public int clearEditedForAccount(int account) {
        String prefix = account + ":";
        EDITED_KEYS_CACHE.removeIf(k -> k.startsWith(prefix));
        try {
            SQLiteDatabase db = getWritableDatabase();
            return db.delete(TABLE_EDITED, "account = ?", new String[]{String.valueOf(account)});
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    private static EditedRecord readEditedRecord(Cursor c) {
        return new EditedRecord(
                c.getInt(0),
                c.getLong(1),
                c.getInt(2),
                c.getInt(3),
                c.getLong(4),
                c.getString(5),
                c.getString(6),
                c.getString(7),
                c.getString(8),
                c.getLong(9),
                c.getInt(10) != 0);
    }

    // =========================================================================
    // MODULE 3: PRIVATE CHAT NOTES (NEVER WIPED BY TTL PRUNE OR CLEAR ALL)
    // =========================================================================

    public ChatNote getNoteSync(int account, long dialogId) {
        if (dialogId == 0L) return null;
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            c = db.rawQuery("SELECT account, dialog_id, dialog_title, note_text, pinned, created_at, updated_at FROM "
                            + TABLE_CHAT_NOTES + " WHERE account = ? AND dialog_id = ? LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(dialogId)});
            if (c.moveToFirst()) {
                ChatNote note = readChatNote(c);
                if (!note.noteText.isEmpty()) {
                    NOTES_CACHE.put(noteCacheKey(account, dialogId), note);
                    return note;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return null;
    }

    public boolean saveNoteSync(ChatNote note) {
        if (note == null || note.dialogId == 0L) return false;
        String trimmed = note.noteText != null ? note.noteText.trim() : "";
        if (trimmed.isEmpty()) {
            return deleteNoteSync(note.account, note.dialogId) > 0;
        }
        if (trimmed.length() > VaultBackupCodec.MAX_CHAT_NOTE_LENGTH) {
            trimmed = trimmed.substring(0, VaultBackupCodec.MAX_CHAT_NOTE_LENGTH);
        }
        long now = System.currentTimeMillis();
        long created = note.createdAtMs > 0L ? note.createdAtMs : now;
        long updated = note.updatedAtMs > 0L ? note.updatedAtMs : now;
        ChatNote clean = new ChatNote(
                note.account, note.dialogId, note.dialogTitle, trimmed, note.pinned, created, updated);
        try {
            SQLiteDatabase db = getWritableDatabase();
            upsertChatNote(db, clean);
            NOTES_CACHE.put(noteCacheKey(clean.account, clean.dialogId), clean);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public int saveImportedNotesBatchSync(List<ChatNote> notes) {
        if (notes == null || notes.isEmpty()) return 0;
        List<ChatNote> applied = new ArrayList<>(notes.size());
        SQLiteDatabase db = null;
        boolean inTx = false;
        boolean committed = false;
        try {
            db = getWritableDatabase();
            db.beginTransaction();
            inTx = true;
            for (ChatNote incoming : notes) {
                if (incoming == null || incoming.dialogId == 0L || incoming.noteText.trim().isEmpty()) {
                    continue;
                }
                // Newest-wins merge on updated_at
                ChatNote existing = queryChatNoteInternal(db, incoming.account, incoming.dialogId);
                if (existing != null && existing.updatedAtMs > incoming.updatedAtMs) {
                    continue;
                }
                upsertChatNote(db, incoming);
                applied.add(incoming);
            }
            db.setTransactionSuccessful();
            committed = true;
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (inTx && db != null) {
                try {
                    db.endTransaction();
                } catch (Throwable t) {
                    committed = false;
                    Logger.e(t);
                }
            }
        }
        if (!committed) return 0;
        for (ChatNote note : applied) {
            NOTES_CACHE.put(noteCacheKey(note.account, note.dialogId), note);
        }
        return applied.size();
    }

    private static ChatNote queryChatNoteInternal(SQLiteDatabase db, int account, long dialogId) {
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT account, dialog_id, dialog_title, note_text, pinned, created_at, updated_at FROM "
                            + TABLE_CHAT_NOTES + " WHERE account = ? AND dialog_id = ? LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(dialogId)});
            if (c.moveToFirst()) return readChatNote(c);
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(c);
        }
        return null;
    }

    private static void upsertChatNote(SQLiteDatabase db, ChatNote note) {
        ContentValues cv = new ContentValues();
        cv.put("account", note.account);
        cv.put("dialog_id", note.dialogId);
        cv.put("dialog_title", note.dialogTitle);
        cv.put("note_text", note.noteText);
        cv.put("pinned", note.pinned ? 1 : 0);
        cv.put("created_at", note.createdAtMs);
        cv.put("updated_at", note.updatedAtMs);
        db.insertWithOnConflict(TABLE_CHAT_NOTES, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public int deleteNoteSync(int account, long dialogId) {
        if (dialogId == 0L) return 0;
        NOTES_CACHE.remove(noteCacheKey(account, dialogId));
        try {
            SQLiteDatabase db = getWritableDatabase();
            return db.delete(TABLE_CHAT_NOTES, "account = ? AND dialog_id = ?",
                    new String[]{String.valueOf(account), String.valueOf(dialogId)});
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    public List<ChatNote> listNotes(int account, boolean pinnedOnly, String searchQuery) {
        return listNotes(account, pinnedOnly, searchQuery, null);
    }

    public List<ChatNote> listNotes(int account, boolean pinnedOnly, String searchQuery, Set<Long> excludedDialogIds) {
        List<ChatNote> out = new ArrayList<>();
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, dialog_title, note_text, pinned, created_at, updated_at FROM "
                            + TABLE_CHAT_NOTES + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (pinnedOnly) {
                sql.append(" AND pinned = 1");
            }
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            String q = searchQuery != null ? searchQuery.trim() : "";
            if (!q.isEmpty()) {
                sql.append(" AND (dialog_title LIKE ? OR note_text LIKE ?)");
                String like = "%" + q + "%";
                args.add(like);
                args.add(like);
            }
            sql.append(" ORDER BY pinned DESC, updated_at DESC");
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readChatNote(c));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return out;
    }

    public int countNotes(int account) {
        return countNotes(account, null);
    }

    public int countNotes(int account, Set<Long> excludedDialogIds) {
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM " + TABLE_CHAT_NOTES + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            appendExcludedDialogsClause(sql, args, excludedDialogIds);
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            if (c.moveToFirst()) return c.getInt(0);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        return 0;
    }

    public int clearChatNotesForAccount(int account) {
        String prefix = account + ":";
        NOTES_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
        try {
            SQLiteDatabase db = getWritableDatabase();
            return db.delete(TABLE_CHAT_NOTES, "account = ?", new String[]{String.valueOf(account)});
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    private static ChatNote readChatNote(Cursor c) {
        return new ChatNote(
                c.getInt(0),
                c.getLong(1),
                c.getString(2),
                c.getString(3),
                c.getInt(4) != 0,
                c.getLong(5),
                c.getLong(6));
    }

    // =========================================================================
    // UNIFIED VAULT STATS, TTL CLEANUP & CLEAR ALL
    // =========================================================================

    public VaultStats getStats(int account) {
        return getStats(account, null);
    }

    public VaultStats getStats(int account, Set<Long> excludedDialogIds) {
        int delCount = 0;
        int delDialogs = 0;
        int editMsgs = 0;
        int editVers = 0;
        int editDialogs = 0;
        int notesCount = 0;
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

            StringBuilder q4 = new StringBuilder("SELECT COUNT(*) FROM " + TABLE_CHAT_NOTES + " WHERE account = ?");
            List<String> a4 = new ArrayList<>();
            a4.add(String.valueOf(account));
            appendExcludedDialogsClause(q4, a4, excludedDialogIds);
            c = db.rawQuery(q4.toString(), a4.toArray(new String[0]));
            if (c.moveToFirst()) {
                notesCount = c.getInt(0);
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }

        long dbBytes = VaultPaths.getDatabaseFootprintBytes();
        long mediaBytes = VaultMediaStore.getTotalMediaBytes();
        return new VaultStats(delCount, delDialogs, editMsgs, editVers, editDialogs, notesCount, dbBytes, mediaBytes);
    }

    private static void appendExcludedDialogsClause(StringBuilder sql, List<String> args, Set<Long> excludedDialogIds) {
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
            List<String> mediaPaths = queryDeletedMediaPaths(db, delWhere, delArgs);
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

    public int clearAllForAccount(int account) {
        int del = clearDeletedForAccount(account);
        int edit = clearEditedForAccount(account);
        return del + edit;
    }

    private static void closeQuietly(Cursor c) {
        if (c != null) {
            try { c.close(); } catch (Throwable ignored) {}
        }
    }
}
