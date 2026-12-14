package com.magiii.televipnext.features.vault;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.features.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.features.vault.VaultModels.DialogSummary;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistence operations for archived deleted messages in {@link VaultDatabase}.
 */
final class VaultDeletedStore {

    private VaultDeletedStore() {}

    static int saveDeletedEntriesBatchSync(VaultDatabase owner, List<DeletedEntry> entries) {
        if (entries == null || entries.isEmpty()) return 0;
        List<DeletedEntry> applied = new ArrayList<>(entries.size());
        SQLiteDatabase db = null;
        boolean inTx = false;
        boolean committed = false;
        try {
            db = owner.getWritableDatabase();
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
            VaultDatabase.putTimestampCache(entry.account, entry.dialogId, entry.msgId, entry.deletedAtMs, entry.isChannel);
            if (!entry.mediaPath.isEmpty()) {
                VaultDatabase.putMediaPathCache(entry.account, entry.dialogId, entry.msgId, entry.isChannel, entry.mediaPath);
            }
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
        long inserted = db.insertWithOnConflict(VaultDatabase.TABLE_DELETED, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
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
                db.update(VaultDatabase.TABLE_DELETED, patch, "account = ? AND dialog_id = ? AND msg_id = ?",
                        new String[]{String.valueOf(entry.account), String.valueOf(entry.dialogId), String.valueOf(entry.msgId)});
            }
        }
    }

    static DeletedEntry getDeletedEntry(VaultDatabase owner, int account, long dialogId, int msgId, boolean isChannel) {
        if (msgId <= 0) return null;
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            if (dialogId != 0L) {
                c = db.rawQuery("SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                                + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path, raw_data FROM "
                                + VaultDatabase.TABLE_DELETED + " WHERE account = ? AND dialog_id = ? AND msg_id = ? LIMIT 1",
                        new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
                if (c.moveToFirst()) return readDeletedEntry(c, true);
                VaultDatabase.closeQuietly(c);
                c = null;
            }
            if (!isChannel) {
                c = db.rawQuery("SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                                + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path, raw_data FROM "
                                + VaultDatabase.TABLE_DELETED + " WHERE account = ? AND is_channel = 0 AND msg_id = ? ORDER BY deleted_at DESC LIMIT 1",
                        new String[]{String.valueOf(account), String.valueOf(msgId)});
                if (c.moveToFirst()) return readDeletedEntry(c, true);
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return null;
    }

    public static final int MEDIA_FILTER_ALL = 0;
    public static final int MEDIA_FILTER_TEXT = 1;
    public static final int MEDIA_FILTER_PHOTO = 2;
    public static final int MEDIA_FILTER_VIDEO = 3;
    public static final int MEDIA_FILTER_VOICE = 4;
    public static final int MEDIA_FILTER_FILE = 5;

    static List<DeletedEntry> listDeletedEntries(
            VaultDatabase owner, int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        return listDeletedEntries(
                owner, account, filterDialogId, searchQuery, MEDIA_FILTER_ALL, limit, offset, excludedDialogIds);
    }

    static List<DeletedEntry> listDeletedEntries(
            VaultDatabase owner, int account, long filterDialogId, String searchQuery, int mediaFilter,
            int limit, int offset, Set<Long> excludedDialogIds) {
        List<DeletedEntry> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                            + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path FROM "
                            + VaultDatabase.TABLE_DELETED + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            appendMediaFilterClause(sql, args, mediaFilter);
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
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static void appendMediaFilterClause(StringBuilder sql, List<String> args, int mediaFilter) {
        if (sql == null || args == null) return;
        switch (mediaFilter) {
            case MEDIA_FILTER_TEXT:
                sql.append(" AND COALESCE(media_summary, '') = '' AND COALESCE(media_path, '') = ''");
                break;
            case MEDIA_FILTER_PHOTO:
                sql.append(" AND (LOWER(COALESCE(media_summary, '')) LIKE ? OR LOWER(COALESCE(media_summary, '')) LIKE ?"
                        + " OR LOWER(COALESCE(media_path, '')) LIKE ? OR LOWER(COALESCE(media_path, '')) LIKE ?"
                        + " OR LOWER(COALESCE(media_path, '')) LIKE ? OR LOWER(COALESCE(media_path, '')) LIKE ?)");
                args.add("%photo%");
                args.add("%sticker%");
                args.add("%.jpg");
                args.add("%.jpeg");
                args.add("%.png");
                args.add("%.webp");
                break;
            case MEDIA_FILTER_VIDEO:
                sql.append(" AND (LOWER(COALESCE(media_summary, '')) LIKE ? OR LOWER(COALESCE(media_summary, '')) LIKE ?"
                        + " OR LOWER(COALESCE(media_path, '')) LIKE ? OR LOWER(COALESCE(media_path, '')) LIKE ?"
                        + " OR LOWER(COALESCE(media_path, '')) LIKE ?)");
                args.add("%video%");
                args.add("%gif%");
                args.add("%.mp4");
                args.add("%.webm");
                args.add("%.mkv");
                break;
            case MEDIA_FILTER_VOICE:
                sql.append(" AND (LOWER(COALESCE(media_summary, '')) LIKE ? OR LOWER(COALESCE(media_summary, '')) LIKE ?"
                        + " OR LOWER(COALESCE(media_path, '')) LIKE ? OR LOWER(COALESCE(media_path, '')) LIKE ?"
                        + " OR LOWER(COALESCE(media_path, '')) LIKE ? OR LOWER(COALESCE(media_path, '')) LIKE ?)");
                args.add("%voice%");
                args.add("%audio%");
                args.add("%.ogg");
                args.add("%.opus");
                args.add("%.mp3");
                args.add("%.m4a");
                break;
            case MEDIA_FILTER_FILE:
                sql.append(" AND (LOWER(COALESCE(media_summary, '')) LIKE ? OR LOWER(COALESCE(media_summary, '')) LIKE ?"
                        + " OR LOWER(COALESCE(media_path, '')) LIKE ? OR LOWER(COALESCE(media_path, '')) LIKE ?)");
                args.add("%file%");
                args.add("%document%");
                args.add("%.pdf");
                args.add("%.zip");
                break;
            case MEDIA_FILTER_ALL:
            default:
                break;
        }
    }

    static List<DeletedEntry> listDeletedEntriesWithRawData(
            VaultDatabase owner, int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        List<DeletedEntry> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                            + "message_text, media_summary, sent_at, deleted_at, is_channel, media_path, raw_data FROM "
                            + VaultDatabase.TABLE_DELETED + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" ORDER BY deleted_at DESC");
            if (limit > 0 && limit < Integer.MAX_VALUE) {
                sql.append(" LIMIT ?");
                args.add(String.valueOf(limit));
            }
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readDeletedEntry(c, true));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static List<DialogSummary> listDeletedDialogs(VaultDatabase owner, int account, Set<Long> excludedDialogIds) {
        List<DialogSummary> out = new ArrayList<>();
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT dialog_id, MAX(dialog_title), COUNT(*), MAX(deleted_at) FROM " + VaultDatabase.TABLE_DELETED
                            + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" GROUP BY dialog_id ORDER BY MAX(deleted_at) DESC LIMIT 60");
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(new DialogSummary(c.getLong(0), c.getString(1), c.getInt(2), c.getLong(3)));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static int deleteDeletedEntry(VaultDatabase owner, int account, long dialogId, int msgId, boolean isChannel) {
        VaultDatabase.removeTimestampCache(account, dialogId, msgId, isChannel);
        VaultDatabase.removeMediaPathCache(account, dialogId, msgId, isChannel);
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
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
            int removed = db.delete(VaultDatabase.TABLE_DELETED, where, args);
            for (long[] k : affectedKeys) {
                boolean ch = k[2] != 0L;
                VaultDatabase.removeTimestampCache(account, k[0], (int) k[1], ch);
                VaultDatabase.removeMediaPathCache(account, k[0], (int) k[1], ch);
            }
            VaultMediaStore.deleteFilesSafe(mediaPaths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static int deleteDeletedDialogEntries(VaultDatabase owner, int account, long dialogId) {
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            String where = "account = ? AND dialog_id = ?";
            String[] args = new String[]{String.valueOf(account), String.valueOf(dialogId)};
            List<long[]> affectedKeys = queryDeletedCacheKeys(db, where, args);
            List<String> mediaPaths = queryDeletedMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_DELETED, where, args);
            if (removed > 0) {
                String prefix = account + ":" + dialogId + ":";
                VaultDatabase.DELETED_AT_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
                VaultDatabase.MEDIA_PATH_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
                for (long[] k : affectedKeys) {
                    if (k[2] == 0L) {
                        String key0 = VaultDatabase.cacheKey(account, 0L, (int) k[1]);
                        VaultDatabase.DELETED_AT_CACHE.remove(key0);
                        VaultDatabase.MEDIA_PATH_CACHE.remove(key0);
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

    static int clearDeletedForAccount(VaultDatabase owner, int account, Set<Long> excludedDialogIds) {
        boolean hasExcluded = excludedDialogIds != null && !excludedDialogIds.isEmpty();
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            StringBuilder whereSb = new StringBuilder("account = ?");
            List<String> argsList = new ArrayList<>();
            argsList.add(String.valueOf(account));
            VaultDatabase.appendExcludedDialogsClause(whereSb, argsList, excludedDialogIds);
            String where = whereSb.toString();
            String[] args = argsList.toArray(new String[0]);

            List<long[]> affectedKeys = hasExcluded ? queryDeletedCacheKeys(db, where, args) : null;
            List<String> mediaPaths = queryDeletedMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_DELETED, where, args);
            if (!hasExcluded) {
                String prefix = account + ":";
                VaultDatabase.DELETED_AT_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
                VaultDatabase.MEDIA_PATH_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
            } else if (affectedKeys != null) {
                for (long[] k : affectedKeys) {
                    boolean ch = k[2] != 0L;
                    VaultDatabase.removeTimestampCache(account, k[0], (int) k[1], ch);
                    VaultDatabase.removeMediaPathCache(account, k[0], (int) k[1], ch);
                }
            }
            VaultMediaStore.deleteFilesSafe(mediaPaths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static long computeVisibleMediaBytes(SQLiteDatabase db, int account, Set<Long> excludedDialogIds) {
        StringBuilder whereSb = new StringBuilder("account = ?");
        List<String> argsList = new ArrayList<>();
        argsList.add(String.valueOf(account));
        VaultDatabase.appendExcludedDialogsClause(whereSb, argsList, excludedDialogIds);
        List<String> paths = queryDeletedMediaPaths(db, whereSb.toString(), argsList.toArray(new String[0]));
        if (paths.isEmpty()) return 0L;
        Set<String> seen = new HashSet<>();
        long total = 0L;
        for (String path : paths) {
            if (path == null || path.isEmpty() || !seen.add(path)) continue;
            try {
                File f = new File(path);
                if (f.isFile()) total += f.length();
            } catch (Throwable ignored) {}
        }
        return total;
    }

    static List<String> queryDeletedMediaPaths(SQLiteDatabase db, String where, String[] args) {
        List<String> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT media_path FROM " + VaultDatabase.TABLE_DELETED + " WHERE " + where
                    + " AND media_path IS NOT NULL AND media_path != ''", args);
            while (c.moveToNext()) {
                String p = c.getString(0);
                if (p != null && !p.isEmpty()) out.add(p);
            }
        } catch (Throwable ignored) {
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    private static List<long[]> queryDeletedCacheKeys(SQLiteDatabase db, String where, String[] args) {
        List<long[]> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT dialog_id, msg_id, is_channel FROM " + VaultDatabase.TABLE_DELETED + " WHERE " + where, args);
            while (c.moveToNext()) {
                out.add(new long[]{c.getLong(0), c.getInt(1), c.getInt(2)});
            }
        } catch (Throwable ignored) {
        } finally {
            VaultDatabase.closeQuietly(c);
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
}
