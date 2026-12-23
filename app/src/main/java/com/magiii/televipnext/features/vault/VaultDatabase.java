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
import com.magiii.televipnext.features.vault.VaultModels.SecretMediaEntry;
import com.magiii.televipnext.features.vault.VaultModels.VaultStats;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 *     <li>{@code edited_messages} — ordered edit transitions, media snapshots, sender/chat metadata, and timestamps</li>
 *     <li>{@code secret_media} — auto-archived view-once and self-destructing media metadata and paths</li>
 * </ul>
 */
public final class VaultDatabase extends SQLiteOpenHelper {

    public static final int DB_VERSION = 3;
    static final String TABLE_DELETED = "deleted_messages";
    static final String TABLE_EDITED = "edited_messages";
    static final String TABLE_SECRET_MEDIA = "secret_media";
    private static final int MAX_CACHE_ENTRIES = 8192;
    private static final int MAX_SQL_BIND_ARGS = 500;
    static final Object EDIT_WRITE_LOCK = new Object();
    private static final java.util.concurrent.atomic.AtomicLong STATS_EPOCH =
            new java.util.concurrent.atomic.AtomicLong(1L);

    private static final class CachedStatsEntry {
        final long epoch;
        final int account;
        final Set<Long> excluded;
        final VaultStats stats;

        CachedStatsEntry(long epoch, int account, Set<Long> excluded, VaultStats stats) {
            this.epoch = epoch;
            this.account = account;
            this.excluded = excluded;
            this.stats = stats;
        }
    }

    private static volatile VaultDatabase instance;
    private static volatile boolean cacheWarmed = false;
    private volatile CachedStatsEntry cachedStats;

    private static <V> Map<String, V> newBoundedLruMap() {
        return Collections.synchronizedMap(new LinkedHashMap<String, V>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > MAX_CACHE_ENTRIES;
            }
        });
    }

    // Bounded LRU UI-thread lookup: "account:dialogId:msgId" and "account:0:msgId" -> deletedAtMs
    static final Map<String, Long> DELETED_AT_CACHE = newBoundedLruMap();
    // Bounded LRU UI-thread lookup: "account:dialogId:msgId" -> message has recorded edit history
    static final Map<String, Boolean> EDITED_KEYS_LRU = newBoundedLruMap();
    // Bounded LRU lookup for backed-up Vault media paths: "account:dialogId:msgId" and "account:0:msgId" -> mediaPath
    static final Map<String, String> MEDIA_PATH_CACHE = newBoundedLruMap();

    static void invalidateStatsCache() {
        STATS_EPOCH.incrementAndGet();
    }

    static long getStatsEpochForTest() {
        return STATS_EPOCH.get();
    }

    static void removeDeletedByPrefix(String prefix) {
        synchronized (DELETED_AT_CACHE) {
            DELETED_AT_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
        }
    }

    static void removeMediaPathByPrefix(String prefix) {
        synchronized (MEDIA_PATH_CACHE) {
            MEDIA_PATH_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
        }
    }

    static void removeEditedKey(String key) {
        if (key != null) {
            EDITED_KEYS_LRU.remove(key);
        }
    }

    static void removeEditedByPrefix(String prefix) {
        synchronized (EDITED_KEYS_LRU) {
            EDITED_KEYS_LRU.keySet().removeIf(k -> k.startsWith(prefix));
        }
    }

    public VaultDatabase(Context context) {
        super(context, VaultPaths.getDatabasePath(), null, DB_VERSION);
        try {
            setWriteAheadLoggingEnabled(true);
        } catch (Throwable ignored) {}
    }

    public static boolean hasExistingDatabase() {
        try {
            File db = VaultPaths.peekDatabaseFile();
            return db != null && db.isFile();
        } catch (Throwable ignored) {
            return false;
        }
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
                + "old_media_summary TEXT DEFAULT '', "
                + "new_media_summary TEXT DEFAULT '', "
                + "old_media_path TEXT DEFAULT '', "
                + "PRIMARY KEY (account, dialog_id, msg_id, version)"
                + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_edit_acc_at ON " + TABLE_EDITED + " (account, edited_at DESC);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_edit_acc_dialog ON " + TABLE_EDITED + " (account, dialog_id, edited_at DESC);");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SECRET_MEDIA + " ("
                + "account INTEGER NOT NULL, "
                + "dialog_id INTEGER NOT NULL, "
                + "msg_id INTEGER NOT NULL, "
                + "sender_id INTEGER DEFAULT 0, "
                + "sender_name TEXT DEFAULT '', "
                + "dialog_title TEXT DEFAULT '', "
                + "caption TEXT DEFAULT '', "
                + "media_summary TEXT DEFAULT '', "
                + "ttl_seconds INTEGER DEFAULT 0, "
                + "sent_at INTEGER DEFAULT 0, "
                + "saved_at INTEGER NOT NULL, "
                + "media_path TEXT DEFAULT '', "
                + "PRIMARY KEY (account, dialog_id, msg_id)"
                + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_secret_acc_at ON " + TABLE_SECRET_MEDIA + " (account, saved_at DESC);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_vault_secret_acc_dialog ON " + TABLE_SECRET_MEDIA + " (account, dialog_id, saved_at DESC);");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS chat_notes;");
        if (oldVersion < 3) {
            ensureColumn(db, TABLE_EDITED, "old_media_summary", "TEXT DEFAULT ''");
            ensureColumn(db, TABLE_EDITED, "new_media_summary", "TEXT DEFAULT ''");
            ensureColumn(db, TABLE_EDITED, "old_media_path", "TEXT DEFAULT ''");
        }
        onCreate(db);
    }

    @Override
    public void onDowngrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        Logger.w("VaultDatabase: schema downgrade v" + oldVersion + " -> v" + newVersion + ", preserving existing tables");
        onCreate(db);
    }

    private static void ensureColumn(SQLiteDatabase db, String table, String column, String definition) {
        Cursor c = null;
        boolean exists = false;
        try {
            c = db.rawQuery("PRAGMA table_info(" + table + ")", null);
            int nameIdx = c.getColumnIndex("name");
            while (c.moveToNext()) {
                if (nameIdx >= 0 && column.equalsIgnoreCase(c.getString(nameIdx))) {
                    exists = true;
                    break;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(c);
        }
        if (!exists) {
            try {
                db.execSQL("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition + ";");
            } catch (Throwable ignored) {}
        }
    }

    // =========================================================================
    // LOCK-FREE DELETED TIMESTAMP CACHE (UI THREAD BADGE RENDERING)
    // =========================================================================

    public static void clearCachesForTest() {
        DELETED_AT_CACHE.clear();
        EDITED_KEYS_LRU.clear();
        MEDIA_PATH_CACHE.clear();
        STATS_EPOCH.incrementAndGet();
        cacheWarmed = false;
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
                    db.loadMediaPathsIntoCache();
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
            c = db.rawQuery("SELECT account, dialog_id, msg_id FROM " + TABLE_EDITED
                    + " GROUP BY account, dialog_id, msg_id"
                    + " ORDER BY MAX(edited_at) DESC LIMIT " + MAX_CACHE_ENTRIES, null);
            while (c.moveToNext()) {
                putEditedKeyCache(cacheKey(c.getInt(0), c.getLong(1), c.getInt(2)));
            }
        } catch (Throwable t) {
            Logger.w("VaultDatabase.loadEditedKeysIntoCache failed", t);
        } finally {
            closeQuietly(c);
        }
    }

    static void putEditedKeyCache(String key) {
        if (key == null || key.isEmpty()) return;
        EDITED_KEYS_LRU.put(key, Boolean.TRUE);
    }

    private void loadMediaPathsIntoCache() {
        Cursor c = null;
        try {
            SQLiteDatabase db = getReadableDatabase();
            c = db.rawQuery("SELECT account, dialog_id, msg_id, is_channel, media_path FROM " + TABLE_DELETED
                    + " WHERE media_path IS NOT NULL AND media_path != ''"
                    + " ORDER BY deleted_at DESC LIMIT " + MAX_CACHE_ENTRIES, null);
            while (c.moveToNext()) {
                putMediaPathCache(c.getInt(0), c.getLong(1), c.getInt(2), c.getInt(3) != 0, c.getString(4));
            }
            closeQuietly(c);
            c = db.rawQuery("SELECT account, dialog_id, msg_id, media_path FROM " + TABLE_SECRET_MEDIA
                    + " WHERE media_path IS NOT NULL AND media_path != ''"
                    + " ORDER BY saved_at DESC LIMIT " + MAX_CACHE_ENTRIES, null);
            while (c.moveToNext()) {
                putMediaPathCache(c.getInt(0), c.getLong(1), c.getInt(2), false, c.getString(3));
            }
        } catch (Throwable t) {
            Logger.w("VaultDatabase.loadMediaPathsIntoCache failed", t);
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
        if (Boolean.TRUE.equals(EDITED_KEYS_LRU.get(key))) return true;
        if (cacheWarmed) return false;
        warmCacheAsync();
        if (isMainThread()) {
            // Never open SQLite synchronously on the UI thread during cold start
            return false;
        }
        boolean exists = hasEditHistory(account, dialogId, msgId);
        if (exists) putEditedKeyCache(key);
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
        if (dialogId != 0L) {
            String key = cacheKey(account, dialogId, msgId);
            synchronized (DELETED_AT_CACHE) {
                DELETED_AT_CACHE.putIfAbsent(key, deletedAtMs);
            }
        }
        if (!isChannel) {
            String key0 = cacheKey(account, 0L, msgId);
            synchronized (DELETED_AT_CACHE) {
                DELETED_AT_CACHE.putIfAbsent(key0, deletedAtMs);
            }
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

    public static boolean hasAnyCachedMedia() {
        return !MEDIA_PATH_CACHE.isEmpty();
    }

    public static String getCachedMediaPath(int account, long dialogId, int msgId, boolean isChannel) {
        if (msgId == 0) return "";
        if (dialogId != 0L) {
            String exact = MEDIA_PATH_CACHE.get(cacheKey(account, dialogId, msgId));
            if (exact != null && !exact.isEmpty()) return exact;
        }
        // Negative IDs are local Secret Chat counters that collide across dialogs, so never fall back to dialog 0.
        if (!isChannel && msgId > 0) {
            String byMsg = MEDIA_PATH_CACHE.get(cacheKey(account, 0L, msgId));
            if (byMsg != null && !byMsg.isEmpty()) return byMsg;
        }
        return "";
    }

    public static void putMediaPathCache(int account, long dialogId, int msgId, boolean isChannel, String mediaPath) {
        if (msgId == 0 || mediaPath == null || mediaPath.isEmpty()) return;
        if (msgId < 0 && dialogId == 0L) return;
        if (dialogId != 0L) {
            MEDIA_PATH_CACHE.put(cacheKey(account, dialogId, msgId), mediaPath);
        }
        if (!isChannel && msgId > 0) {
            MEDIA_PATH_CACHE.put(cacheKey(account, 0L, msgId), mediaPath);
        }
    }

    static void removeMediaPathCache(int account, long dialogId, int msgId, boolean isChannel) {
        if (msgId == 0) return;
        if (dialogId != 0L) {
            MEDIA_PATH_CACHE.remove(cacheKey(account, dialogId, msgId));
        }
        if (!isChannel && msgId > 0) {
            MEDIA_PATH_CACHE.remove(cacheKey(account, 0L, msgId));
        }
    }

    static String cacheKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    // =========================================================================
    // MODULE 1: DELETED MESSAGES
    // =========================================================================

    public static final int MEDIA_FILTER_ALL = VaultDeletedStore.MEDIA_FILTER_ALL;
    public static final int MEDIA_FILTER_TEXT = VaultDeletedStore.MEDIA_FILTER_TEXT;
    public static final int MEDIA_FILTER_PHOTO = VaultDeletedStore.MEDIA_FILTER_PHOTO;
    public static final int MEDIA_FILTER_VIDEO = VaultDeletedStore.MEDIA_FILTER_VIDEO;
    public static final int MEDIA_FILTER_VOICE = VaultDeletedStore.MEDIA_FILTER_VOICE;
    public static final int MEDIA_FILTER_FILE = VaultDeletedStore.MEDIA_FILTER_FILE;

    public int saveDeletedEntriesBatchSync(List<DeletedEntry> entries) {
        int saved = VaultDeletedStore.saveDeletedEntriesBatchSync(this, entries);
        if (saved > 0) invalidateStatsCache();
        return saved;
    }

    public DeletedEntry getDeletedEntry(int account, long dialogId, int msgId, boolean isChannel) {
        return VaultDeletedStore.getDeletedEntry(this, account, dialogId, msgId, isChannel);
    }

    public List<DeletedEntry> listDeletedEntries(
            int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.listDeletedEntries(this, account, filterDialogId, searchQuery, limit, offset, excludedDialogIds);
    }

    public List<DeletedEntry> listDeletedEntries(
            int account, long filterDialogId, String searchQuery, int mediaFilter,
            int limit, int offset, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.listDeletedEntries(
                this, account, filterDialogId, searchQuery, mediaFilter, limit, offset, excludedDialogIds);
    }

    public List<DeletedEntry> listDeletedEntriesWithRawData(
            int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.listDeletedEntriesWithRawData(this, account, filterDialogId, limit, excludedDialogIds);
    }

    public List<DialogSummary> listDeletedDialogs(int account, Set<Long> excludedDialogIds) {
        return VaultDeletedStore.listDeletedDialogs(this, account, excludedDialogIds);
    }

    public int deleteDeletedEntry(int account, long dialogId, int msgId, boolean isChannel) {
        int removed = VaultDeletedStore.deleteDeletedEntry(this, account, dialogId, msgId, isChannel);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    public int deleteDeletedDialogEntries(int account, long dialogId) {
        int removed = VaultDeletedStore.deleteDeletedDialogEntries(this, account, dialogId);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    public int clearDeletedForAccount(int account, Set<Long> excludedDialogIds) {
        int removed = VaultDeletedStore.clearDeletedForAccount(this, account, excludedDialogIds);
        if (removed > 0) invalidateStatsCache();
        return removed;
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
        recordEditAsync(account, dialogId, msgId, senderId, senderName, dialogTitle,
                oldText, currentText, isChannel, "", "", "");
    }

    public void recordEditAsync(
            final int account,
            final long dialogId,
            final int msgId,
            final long senderId,
            final String senderName,
            final String dialogTitle,
            final String oldText,
            final String currentText,
            final boolean isChannel,
            final String oldMediaSummary,
            final String newMediaSummary,
            final String oldMediaPath) {
        VaultEditedStore.recordEditAsync(
                this, account, dialogId, msgId, senderId, senderName, dialogTitle,
                oldText, currentText, isChannel, oldMediaSummary, newMediaSummary, oldMediaPath);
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
        recordEditSync(account, dialogId, msgId, senderId, senderName, dialogTitle,
                oldText, currentText, editedAtMs, isChannel, "", "", "");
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
            boolean isChannel,
            String oldMediaSummary,
            String newMediaSummary,
            String oldMediaPath) {
        VaultEditedStore.recordEditSync(
                this, account, dialogId, msgId, senderId, senderName, dialogTitle,
                oldText, currentText, editedAtMs, isChannel,
                oldMediaSummary, newMediaSummary, oldMediaPath);
        invalidateStatsCache();
    }

    public int saveImportedEditRecordsBatchSync(List<EditedRecord> records) {
        int saved = VaultEditedStore.saveImportedEditRecordsBatchSync(this, records);
        if (saved > 0) invalidateStatsCache();
        return saved;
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
        int removed = VaultEditedStore.deleteEditedMessage(this, account, dialogId, msgId);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    public int deleteEditedDialogEntries(int account, long dialogId) {
        int removed = VaultEditedStore.deleteEditedDialogEntries(this, account, dialogId);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    public int clearEditedForAccount(int account, Set<Long> excludedDialogIds) {
        int removed = VaultEditedStore.clearEditedForAccount(this, account, excludedDialogIds);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    // =========================================================================
    // MODULE 3: SECRET / VIEW-ONCE MEDIA
    // =========================================================================

    public boolean saveSecretMediaSync(SecretMediaEntry entry) {
        boolean saved = VaultSecretMediaStore.saveSecretMediaSync(this, entry);
        if (saved) invalidateStatsCache();
        return saved;
    }

    public int saveSecretMediaBatchSync(List<SecretMediaEntry> entries) {
        int saved = VaultSecretMediaStore.saveSecretMediaBatchSync(this, entries);
        if (saved > 0) invalidateStatsCache();
        return saved;
    }

    public List<SecretMediaEntry> listSecretMedia(
            int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        return VaultSecretMediaStore.listSecretMedia(
                this, account, filterDialogId, searchQuery, limit, offset, excludedDialogIds);
    }

    public List<SecretMediaEntry> listAllSecretMedia(
            int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        return VaultSecretMediaStore.listAllSecretMedia(this, account, filterDialogId, limit, excludedDialogIds);
    }

    public List<DialogSummary> listSecretMediaDialogs(int account, Set<Long> excludedDialogIds) {
        return VaultSecretMediaStore.listSecretMediaDialogs(this, account, excludedDialogIds);
    }

    public int deleteSecretMediaEntry(int account, long dialogId, int msgId) {
        int removed = VaultSecretMediaStore.deleteSecretMediaEntry(this, account, dialogId, msgId);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    public int deleteSecretMediaDialogEntries(int account, long dialogId) {
        int removed = VaultSecretMediaStore.deleteSecretMediaDialogEntries(this, account, dialogId);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    public int clearSecretMediaForAccount(int account, Set<Long> excludedDialogIds) {
        int removed = VaultSecretMediaStore.clearSecretMediaForAccount(this, account, excludedDialogIds);
        if (removed > 0) invalidateStatsCache();
        return removed;
    }

    // =========================================================================
    // UNIFIED VAULT STATS, TTL CLEANUP & CLEAR ALL
    // =========================================================================

    public VaultStats getStats(int account, Set<Long> excludedDialogIds) {
        long epochBefore = STATS_EPOCH.get();
        Set<Long> normalizedExcluded = (excludedDialogIds == null || excludedDialogIds.isEmpty())
                ? Collections.emptySet()
                : new java.util.HashSet<>(excludedDialogIds);
        CachedStatsEntry snap = cachedStats;
        if (snap != null && snap.epoch == epochBefore && snap.account == account
                && snap.excluded.equals(normalizedExcluded)) {
            return snap.stats;
        }
        int delCount = 0;
        int delDialogs = 0;
        int editMsgs = 0;
        int editVers = 0;
        int editDialogs = 0;
        int secretCount = 0;
        int secretDialogs = 0;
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

            StringBuilder q4 = new StringBuilder("SELECT COUNT(*), COUNT(DISTINCT dialog_id) FROM " + TABLE_SECRET_MEDIA + " WHERE account = ?");
            List<String> a4 = new ArrayList<>();
            a4.add(String.valueOf(account));
            appendExcludedDialogsClause(q4, a4, excludedDialogIds);
            c = db.rawQuery(q4.toString(), a4.toArray(new String[0]));
            if (c.moveToFirst()) {
                secretCount = c.getInt(0);
                secretDialogs = c.getInt(1);
            }
            closeQuietly(c);
            c = null;

            mediaBytes = VaultDeletedStore.computeVisibleMediaBytes(db, account, excludedDialogIds)
                    + VaultEditedStore.computeVisibleEditedMediaBytes(db, account, excludedDialogIds)
                    + VaultSecretMediaStore.computeVisibleSecretMediaBytes(db, account, excludedDialogIds);
            if (delCount > 0 || editVers > 0 || secretCount > 0) {
                boolean otherAccounts = hasRowsForOtherAccounts(db, account);
                if (hasExcluded || otherAccounts) {
                    dbBytes = computeVisibleDbFootprintBytes(db, account, excludedDialogIds);
                } else {
                    long fp = VaultPaths.getDatabaseFootprintBytes();
                    dbBytes = fp > 0L ? fp : computeVisibleDbFootprintBytes(db, account, excludedDialogIds);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            closeQuietly(c);
        }
        VaultStats result = new VaultStats(delCount, delDialogs, editMsgs, editVers, editDialogs, secretCount, secretDialogs, dbBytes, mediaBytes);
        if (STATS_EPOCH.get() == epochBefore) {
            cachedStats = new CachedStatsEntry(epochBefore, account, normalizedExcluded, result);
        }
        return result;
    }

    private boolean hasRowsForOtherAccounts(SQLiteDatabase db, int account) {
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT 1 FROM " + TABLE_DELETED + " WHERE account != ? LIMIT 1",
                    new String[]{String.valueOf(account)});
            if (c.moveToFirst()) return true;
            closeQuietly(c);
            c = db.rawQuery("SELECT 1 FROM " + TABLE_EDITED + " WHERE account != ? LIMIT 1",
                    new String[]{String.valueOf(account)});
            if (c.moveToFirst()) return true;
            closeQuietly(c);
            c = db.rawQuery("SELECT 1 FROM " + TABLE_SECRET_MEDIA + " WHERE account != ? LIMIT 1",
                    new String[]{String.valueOf(account)});
            if (c.moveToFirst()) return true;
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(c);
        }
        return false;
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
                            + "+ LENGTH(COALESCE(old_media_summary, '')) + LENGTH(COALESCE(new_media_summary, '')) "
                            + "+ LENGTH(COALESCE(sender_name, '')) + LENGTH(COALESCE(dialog_title, ''))), 0) FROM "
                            + TABLE_EDITED + " WHERE account = ?");
            List<String> aEdit = new ArrayList<>();
            aEdit.add(String.valueOf(account));
            appendExcludedDialogsClause(qEdit, aEdit, excludedDialogIds);
            c = db.rawQuery(qEdit.toString(), aEdit.toArray(new String[0]));
            if (c.moveToFirst()) {
                total += c.getLong(0);
            }
            closeQuietly(c);
            c = null;

            StringBuilder qSec = new StringBuilder(
                    "SELECT COALESCE(SUM(LENGTH(COALESCE(caption, '')) + LENGTH(COALESCE(media_summary, '')) "
                            + "+ LENGTH(COALESCE(sender_name, '')) + LENGTH(COALESCE(dialog_title, ''))), 0) FROM "
                            + TABLE_SECRET_MEDIA + " WHERE account = ?");
            List<String> aSec = new ArrayList<>();
            aSec.add(String.valueOf(account));
            appendExcludedDialogsClause(qSec, aSec, excludedDialogIds);
            c = db.rawQuery(qSec.toString(), aSec.toArray(new String[0]));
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

    public static final class PrunedDeletedKey {
        public final int account;
        public final long dialogId;
        public final int msgId;
        public final boolean isChannel;

        public PrunedDeletedKey(int account, long dialogId, int msgId, boolean isChannel) {
            this.account = account;
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.isChannel = isChannel;
        }
    }

    public static final class PruneResult {
        public final int totalRemoved;
        public final List<PrunedDeletedKey> prunedDeletedKeys;

        public PruneResult(int totalRemoved, List<PrunedDeletedKey> prunedDeletedKeys) {
            this.totalRemoved = totalRemoved;
            this.prunedDeletedKeys = prunedDeletedKeys != null
                    ? prunedDeletedKeys : Collections.emptyList();
        }
    }

    /**
     * Prunes entries older than {@code ttlDays} across both Deleted Messages (with their media)
     * and Edited Messages.
     */
    public int pruneExpired(int ttlDays) {
        return pruneExpiredWithDetails(ttlDays, null).totalRemoved;
    }

    /**
     * Prunes entries older than {@code ttlDays} while honoring per-account excluded dialogs
     * (such as concealed Hidden Chats) and returns the pruned deleted-message identifiers so callers
     * can synchronize cleanup in Telegram's local message storage.
     */
    public PruneResult pruneExpiredWithDetails(int ttlDays, Map<Integer, Set<Long>> excludedByAccount) {
        if (ttlDays <= 0) return new PruneResult(0, Collections.emptyList());
        long cutoff = System.currentTimeMillis() - ttlDays * 24L * 60L * 60L * 1000L;
        int totalRemoved = 0;
        List<PrunedDeletedKey> prunedKeys = new ArrayList<>();
        try {
            SQLiteDatabase db = getWritableDatabase();
            StringBuilder delWhereSb = new StringBuilder("deleted_at < ?");
            List<String> delArgsList = new ArrayList<>();
            delArgsList.add(String.valueOf(cutoff));
            appendPerAccountExcludedClause(delWhereSb, delArgsList, excludedByAccount);
            String delWhere = delWhereSb.toString();
            String[] delArgs = delArgsList.toArray(new String[0]);

            List<String> mediaPaths = new ArrayList<>();
            Cursor c = null;
            try {
                c = db.rawQuery("SELECT account, dialog_id, msg_id, is_channel, media_path FROM "
                        + TABLE_DELETED + " WHERE " + delWhere, delArgs);
                while (c.moveToNext()) {
                    prunedKeys.add(new PrunedDeletedKey(
                            c.getInt(0), c.getLong(1), c.getInt(2), c.getInt(3) != 0));
                    String mp = c.getString(4);
                    if (mp != null && !mp.isEmpty()) mediaPaths.add(mp);
                }
            } finally {
                closeQuietly(c);
            }

            int delRemoved = db.delete(TABLE_DELETED, delWhere, delArgs);
            if (delRemoved > 0) {
                for (PrunedDeletedKey k : prunedKeys) {
                    removeTimestampCache(k.account, k.dialogId, k.msgId, k.isChannel);
                    removeMediaPathCache(k.account, k.dialogId, k.msgId, k.isChannel);
                }
            }
            VaultMediaStore.deleteFilesSafe(mediaPaths);
            totalRemoved += delRemoved;

            StringBuilder editWhereSb = new StringBuilder("edited_at < ?");
            List<String> editArgsList = new ArrayList<>();
            editArgsList.add(String.valueOf(cutoff));
            appendPerAccountExcludedClause(editWhereSb, editArgsList, excludedByAccount);
            String editWhere = editWhereSb.toString();
            String[] editArgs = editArgsList.toArray(new String[0]);
            List<String> editMediaPaths = VaultEditedStore.queryEditedMediaPaths(db, editWhere, editArgs);
            int editRemoved = db.delete(TABLE_EDITED, editWhere, editArgs);
            if (editRemoved > 0) {
                EDITED_KEYS_LRU.clear();
                loadEditedKeysIntoCache();
            }
            VaultMediaStore.deleteFilesSafe(editMediaPaths);
            totalRemoved += editRemoved;

            StringBuilder secWhereSb = new StringBuilder("saved_at < ?");
            List<String> secArgsList = new ArrayList<>();
            secArgsList.add(String.valueOf(cutoff));
            appendPerAccountExcludedClause(secWhereSb, secArgsList, excludedByAccount);
            String secWhere = secWhereSb.toString();
            String[] secArgs = secArgsList.toArray(new String[0]);
            List<long[]> secKeys = new ArrayList<>();
            List<String> secMediaPaths = new ArrayList<>();
            Cursor sc = null;
            try {
                sc = db.rawQuery("SELECT account, dialog_id, msg_id, media_path FROM "
                        + TABLE_SECRET_MEDIA + " WHERE " + secWhere, secArgs);
                while (sc.moveToNext()) {
                    secKeys.add(new long[]{sc.getInt(0), sc.getLong(1), sc.getInt(2)});
                    String mp = sc.getString(3);
                    if (mp != null && !mp.isEmpty()) secMediaPaths.add(mp);
                }
            } finally {
                closeQuietly(sc);
            }
            int secRemoved = db.delete(TABLE_SECRET_MEDIA, secWhere, secArgs);
            if (secRemoved > 0) {
                for (long[] k : secKeys) {
                    removeMediaPathCache((int) k[0], k[1], (int) k[2], false);
                }
            }
            VaultMediaStore.deleteFilesSafe(secMediaPaths);
            totalRemoved += secRemoved;
            if (totalRemoved > 0) {
                invalidateStatsCache();
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        return new PruneResult(totalRemoved, prunedKeys);
    }

    private static void appendPerAccountExcludedClause(
            StringBuilder sql, List<String> args, Map<Integer, Set<Long>> excludedByAccount) {
        if (excludedByAccount == null || excludedByAccount.isEmpty()) return;
        for (Map.Entry<Integer, Set<Long>> entry : excludedByAccount.entrySet()) {
            Integer acc = entry.getKey();
            Set<Long> excluded = entry.getValue();
            if (acc == null || excluded == null || excluded.isEmpty()) continue;
            sql.append(" AND NOT (account = ? AND ");
            args.add(String.valueOf(acc));
            sql.append("dialog_id IN (");
            boolean useBind = excluded.size() <= MAX_SQL_BIND_ARGS;
            boolean first = true;
            for (Long id : excluded) {
                if (id == null) continue;
                if (!first) sql.append(',');
                if (useBind) {
                    sql.append('?');
                    args.add(String.valueOf(id));
                } else {
                    sql.append(id.longValue());
                }
                first = false;
            }
            if (first) sql.append("0");
            sql.append("))");
        }
    }

    public int clearAllForAccount(int account, Set<Long> excludedDialogIds) {
        int del = clearDeletedForAccount(account, excludedDialogIds);
        int edit = clearEditedForAccount(account, excludedDialogIds);
        int sec = clearSecretMediaForAccount(account, excludedDialogIds);
        return del + edit + sec;
    }

    static void closeQuietly(Cursor c) {
        if (c != null) {
            try { c.close(); } catch (Throwable ignored) {}
        }
    }
}
