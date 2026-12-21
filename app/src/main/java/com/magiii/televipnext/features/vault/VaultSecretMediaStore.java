package com.magiii.televipnext.features.vault;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.features.vault.VaultModels.DialogSummary;
import com.magiii.televipnext.features.vault.VaultModels.SecretMediaEntry;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistence operations for automatically archived secret and view-once media in {@link VaultDatabase}.
 */
final class VaultSecretMediaStore {

    private VaultSecretMediaStore() {}

    static boolean saveSecretMediaSync(VaultDatabase owner, SecretMediaEntry entry) {
        if (entry == null || entry.dialogId == 0L || entry.msgId == 0) return false;
        return saveSecretMediaBatchSync(owner, java.util.Collections.singletonList(entry)) > 0;
    }

    static int saveSecretMediaBatchSync(VaultDatabase owner, List<SecretMediaEntry> entries) {
        if (entries == null || entries.isEmpty()) return 0;
        List<SecretMediaEntry> applied = new ArrayList<>(entries.size());
        SQLiteDatabase db = null;
        boolean inTx = false;
        boolean committed = false;
        try {
            db = owner.getWritableDatabase();
            db.beginTransaction();
            inTx = true;
            for (SecretMediaEntry entry : entries) {
                if (entry == null || entry.dialogId == 0L || entry.msgId == 0) continue;
                upsertSecretMedia(db, entry);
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
        for (SecretMediaEntry entry : applied) {
            if (!entry.mediaPath.isEmpty()) {
                VaultDatabase.putMediaPathCache(entry.account, entry.dialogId, entry.msgId, false, entry.mediaPath);
            }
        }
        return applied.size();
    }

    private static void upsertSecretMedia(SQLiteDatabase db, SecretMediaEntry entry) {
        ContentValues cv = new ContentValues();
        cv.put("account", entry.account);
        cv.put("dialog_id", entry.dialogId);
        cv.put("msg_id", entry.msgId);
        cv.put("sender_id", entry.senderId);
        cv.put("sender_name", entry.senderName);
        cv.put("dialog_title", entry.dialogTitle);
        cv.put("caption", entry.caption);
        cv.put("media_summary", entry.mediaSummary);
        cv.put("ttl_seconds", entry.ttlSeconds);
        cv.put("sent_at", entry.sentAtSec);
        cv.put("saved_at", entry.savedAtMs > 0L ? entry.savedAtMs : System.currentTimeMillis());
        cv.put("media_path", entry.mediaPath);
        long inserted = db.insertWithOnConflict(VaultDatabase.TABLE_SECRET_MEDIA, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
        if (inserted == -1L) {
            ContentValues patch = new ContentValues();
            if (!entry.caption.isEmpty()) patch.put("caption", entry.caption);
            if (!entry.mediaSummary.isEmpty()) patch.put("media_summary", entry.mediaSummary);
            if (!entry.senderName.isEmpty()) patch.put("sender_name", entry.senderName);
            if (!entry.dialogTitle.isEmpty()) patch.put("dialog_title", entry.dialogTitle);
            if (entry.senderId != 0L) patch.put("sender_id", entry.senderId);
            if (entry.ttlSeconds > 0) patch.put("ttl_seconds", entry.ttlSeconds);
            if (entry.sentAtSec > 0L) patch.put("sent_at", entry.sentAtSec);
            if (!entry.mediaPath.isEmpty()) patch.put("media_path", entry.mediaPath);
            if (patch.size() > 0) {
                db.update(VaultDatabase.TABLE_SECRET_MEDIA, patch, "account = ? AND dialog_id = ? AND msg_id = ?",
                        new String[]{String.valueOf(entry.account), String.valueOf(entry.dialogId), String.valueOf(entry.msgId)});
            }
        }
    }

    static List<SecretMediaEntry> listSecretMedia(
            VaultDatabase owner, int account, long filterDialogId, String searchQuery,
            int limit, int offset, Set<Long> excludedDialogIds) {
        List<SecretMediaEntry> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                            + "caption, media_summary, ttl_seconds, sent_at, saved_at, media_path FROM "
                            + VaultDatabase.TABLE_SECRET_MEDIA + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            String q = searchQuery != null ? searchQuery.trim() : "";
            if (!q.isEmpty()) {
                sql.append(" AND (caption LIKE ? OR sender_name LIKE ? OR dialog_title LIKE ? OR media_summary LIKE ?)");
                String like = "%" + q + "%";
                args.add(like);
                args.add(like);
                args.add(like);
                args.add(like);
            }
            sql.append(" ORDER BY saved_at DESC LIMIT ? OFFSET ?");
            args.add(String.valueOf(Math.max(1, limit)));
            args.add(String.valueOf(Math.max(0, offset)));
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readEntry(c));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static List<SecretMediaEntry> listAllSecretMedia(
            VaultDatabase owner, int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        List<SecretMediaEntry> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, sender_id, sender_name, dialog_title, "
                            + "caption, media_summary, ttl_seconds, sent_at, saved_at, media_path FROM "
                            + VaultDatabase.TABLE_SECRET_MEDIA + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" ORDER BY saved_at DESC");
            if (limit > 0 && limit < Integer.MAX_VALUE) {
                sql.append(" LIMIT ?");
                args.add(String.valueOf(limit));
            }
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readEntry(c));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static List<DialogSummary> listSecretMediaDialogs(VaultDatabase owner, int account, Set<Long> excludedDialogIds) {
        List<DialogSummary> out = new ArrayList<>();
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT dialog_id, MAX(dialog_title), COUNT(*), MAX(saved_at) FROM "
                            + VaultDatabase.TABLE_SECRET_MEDIA + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" GROUP BY dialog_id ORDER BY MAX(saved_at) DESC LIMIT 60");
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

    static int deleteSecretMediaEntry(VaultDatabase owner, int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId == 0) return 0;
        VaultDatabase.removeMediaPathCache(account, dialogId, msgId, false);
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            String where = "account = ? AND dialog_id = ? AND msg_id = ?";
            String[] args = {String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)};
            List<String> paths = querySecretMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_SECRET_MEDIA, where, args);
            VaultMediaStore.deleteFilesSafe(paths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static int deleteSecretMediaDialogEntries(VaultDatabase owner, int account, long dialogId) {
        if (dialogId == 0L) return 0;
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            String where = "account = ? AND dialog_id = ?";
            String[] args = {String.valueOf(account), String.valueOf(dialogId)};
            List<Integer> mids = queryMids(db, where, args);
            List<String> paths = querySecretMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_SECRET_MEDIA, where, args);
            for (int mid : mids) {
                VaultDatabase.removeMediaPathCache(account, dialogId, mid, false);
            }
            VaultMediaStore.deleteFilesSafe(paths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static int clearSecretMediaForAccount(VaultDatabase owner, int account, Set<Long> excludedDialogIds) {
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            StringBuilder whereSb = new StringBuilder("account = ?");
            List<String> argsList = new ArrayList<>();
            argsList.add(String.valueOf(account));
            VaultDatabase.appendExcludedDialogsClause(whereSb, argsList, excludedDialogIds);
            String where = whereSb.toString();
            String[] args = argsList.toArray(new String[0]);

            List<long[]> affected = querySecretKeys(db, where, args);
            List<String> paths = querySecretMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_SECRET_MEDIA, where, args);
            for (long[] k : affected) {
                VaultDatabase.removeMediaPathCache(account, k[0], (int) k[1], false);
            }
            VaultMediaStore.deleteFilesSafe(paths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static long computeVisibleSecretMediaBytes(SQLiteDatabase db, int account, Set<Long> excludedDialogIds) {
        StringBuilder whereSb = new StringBuilder("account = ?");
        List<String> argsList = new ArrayList<>();
        argsList.add(String.valueOf(account));
        VaultDatabase.appendExcludedDialogsClause(whereSb, argsList, excludedDialogIds);
        List<String> paths = querySecretMediaPaths(db, whereSb.toString(), argsList.toArray(new String[0]));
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

    static List<String> querySecretMediaPaths(SQLiteDatabase db, String where, String[] args) {
        List<String> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT media_path FROM " + VaultDatabase.TABLE_SECRET_MEDIA + " WHERE " + where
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

    private static List<Integer> queryMids(SQLiteDatabase db, String where, String[] args) {
        List<Integer> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT msg_id FROM " + VaultDatabase.TABLE_SECRET_MEDIA + " WHERE " + where, args);
            while (c.moveToNext()) {
                out.add(c.getInt(0));
            }
        } catch (Throwable ignored) {
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    private static List<long[]> querySecretKeys(SQLiteDatabase db, String where, String[] args) {
        List<long[]> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT dialog_id, msg_id FROM " + VaultDatabase.TABLE_SECRET_MEDIA + " WHERE " + where, args);
            while (c.moveToNext()) {
                out.add(new long[]{c.getLong(0), c.getInt(1)});
            }
        } catch (Throwable ignored) {
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    private static SecretMediaEntry readEntry(Cursor c) {
        return new SecretMediaEntry(
                c.getInt(0),
                c.getLong(1),
                c.getInt(2),
                c.getLong(3),
                c.getString(4),
                c.getString(5),
                c.getString(6),
                c.getString(7),
                c.getInt(8),
                c.getLong(9),
                c.getLong(10),
                c.getString(11));
    }
}
