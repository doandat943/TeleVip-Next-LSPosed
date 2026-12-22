package com.magiii.televipnext.features.vault;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.features.vault.VaultModels.DialogSummary;
import com.magiii.televipnext.features.vault.VaultModels.EditedMessageSummary;
import com.magiii.televipnext.features.vault.VaultModels.EditedRecord;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.magiii.televipnext.core.utils.ModuleStorage;

/**
 * Persistence operations for archived message edit history in {@link VaultDatabase}.
 */
final class VaultEditedStore {

    private VaultEditedStore() {}

    static void recordEditAsync(
            final VaultDatabase owner,
            final int account,
            final long dialogId,
            final int msgId,
            final long senderId,
            final String senderName,
            final String dialogTitle,
            final String oldText,
            final String currentText,
            final boolean isChannel) {
        recordEditAsync(owner, account, dialogId, msgId, senderId, senderName, dialogTitle,
                oldText, currentText, isChannel, "", "", "");
    }

    static void recordEditAsync(
            final VaultDatabase owner,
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
        if (dialogId == 0L || msgId <= 0 || !hasMeaningfulTransition(
                oldText, currentText, oldMediaSummary, newMediaSummary, oldMediaPath)) {
            return;
        }
        final long nowMs = System.currentTimeMillis();
        try {
            ModuleStorage.getStorage().post(() -> recordEditSync(
                    owner, account, dialogId, msgId, senderId, senderName, dialogTitle,
                    oldText, currentText, nowMs, isChannel,
                    oldMediaSummary, newMediaSummary, oldMediaPath));
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static void recordEditSync(
            VaultDatabase owner,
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
        recordEditSync(owner, account, dialogId, msgId, senderId, senderName, dialogTitle,
                oldText, currentText, editedAtMs, isChannel, "", "", "");
    }

    static void recordEditSync(
            VaultDatabase owner,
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
        if (dialogId == 0L || msgId <= 0 || !hasMeaningfulTransition(
                oldText, currentText, oldMediaSummary, newMediaSummary, oldMediaPath)) {
            return;
        }
        String safeOld = oldText != null ? oldText : "";
        String safeCurr = currentText != null ? currentText : "";
        String safeOldMedia = oldMediaSummary != null ? oldMediaSummary : "";
        String safeNewMedia = newMediaSummary != null ? newMediaSummary : "";
        String safeOldMediaPath = oldMediaPath != null ? oldMediaPath : "";
        String safeSender = senderName != null ? senderName : "";
        String safeDialog = dialogTitle != null ? dialogTitle : "";
        long ts = editedAtMs > 0L ? editedAtMs : System.currentTimeMillis();

        synchronized (VaultDatabase.EDIT_WRITE_LOCK) {
            SQLiteDatabase db = null;
            boolean inTx = false;
            boolean committed = false;
            boolean shouldCacheKey = false;
            Cursor c = null;
            try {
                db = owner.getWritableDatabase();
                db.beginTransaction();
                inTx = true;

                int latestVersion = 0;
                String latestOld = null;
                String latestCurr = null;
                String latestOldMedia = "";
                String latestNewMedia = "";
                c = db.rawQuery("SELECT version, old_text, current_text, old_media_summary, new_media_summary FROM "
                                + VaultDatabase.TABLE_EDITED
                                + " WHERE account = ? AND dialog_id = ? AND msg_id = ?"
                                + " ORDER BY version DESC LIMIT 1",
                        new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
                if (c.moveToFirst()) {
                    latestVersion = c.getInt(0);
                    latestOld = c.getString(1);
                    latestCurr = c.getString(2);
                    latestOldMedia = safe(c.getString(3));
                    latestNewMedia = safe(c.getString(4));
                }
                VaultDatabase.closeQuietly(c);
                c = null;

                if (latestVersion > 0 && safeOld.equals(latestOld != null ? latestOld : "")
                        && safeOldMedia.equals(latestOldMedia)) {
                    String safeLatestCurr = latestCurr != null ? latestCurr : "";
                    boolean sameCurr = safeCurr.equals(safeLatestCurr)
                            && safeNewMedia.equals(latestNewMedia);
                    if (sameCurr || (safeCurr.isEmpty() && safeNewMedia.isEmpty() && !safeLatestCurr.isEmpty())) {
                        ContentValues patch = buildMetadataPatch(safeSender, safeDialog, senderId);
                        if (!safeOldMediaPath.isEmpty()) patch.put("old_media_path", safeOldMediaPath);
                        if (patch.size() > 0) {
                            updateEditedVersion(db, account, dialogId, msgId, latestVersion, patch);
                        }
                        db.setTransactionSuccessful();
                        committed = true;
                        shouldCacheKey = true;
                    } else if (safeLatestCurr.isEmpty() && !safeCurr.isEmpty() && latestNewMedia.equals(safeNewMedia)) {
                        ContentValues patch = buildMetadataPatch(safeSender, safeDialog, senderId);
                        patch.put("current_text", safeCurr);
                        if (!safeOldMediaPath.isEmpty()) patch.put("old_media_path", safeOldMediaPath);
                        updateEditedVersion(db, account, dialogId, msgId, latestVersion, patch);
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
                    cv.put("old_text", safeOld);
                    cv.put("current_text", safeCurr);
                    cv.put("edited_at", ts);
                    cv.put("is_channel", isChannel ? 1 : 0);
                    cv.put("old_media_summary", safeOldMedia);
                    cv.put("new_media_summary", safeNewMedia);
                    cv.put("old_media_path", safeOldMediaPath);
                    db.insertWithOnConflict(VaultDatabase.TABLE_EDITED, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                    db.setTransactionSuccessful();
                    committed = true;
                    shouldCacheKey = true;
                }
            } catch (Throwable t) {
                Logger.e(t);
            } finally {
                VaultDatabase.closeQuietly(c);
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
                VaultDatabase.putEditedKeyCache(VaultDatabase.cacheKey(account, dialogId, msgId));
            }
        }
    }

    private static boolean hasMeaningfulTransition(
            String oldText, String currentText,
            String oldMediaSummary, String newMediaSummary, String oldMediaPath) {
        String o = safe(oldText);
        String c = safe(currentText);
        String om = safe(oldMediaSummary);
        String nm = safe(newMediaSummary);
        String mp = safe(oldMediaPath);
        if (!om.isEmpty() || !nm.isEmpty() || !mp.isEmpty()) {
            return !o.equals(c) || !om.equals(nm) || !mp.isEmpty();
        }
        return !o.isEmpty() && !o.equals(c);
    }

    static int saveImportedEditRecordsBatchSync(VaultDatabase owner, List<EditedRecord> records) {
        if (records == null || records.isEmpty()) return 0;
        synchronized (VaultDatabase.EDIT_WRITE_LOCK) {
            List<String> keysToCache = new ArrayList<>(records.size());
            int saved = 0;
            SQLiteDatabase db = null;
            boolean inTx = false;
            boolean committed = false;
            try {
                db = owner.getWritableDatabase();
                db.beginTransaction();
                inTx = true;
                for (EditedRecord rec : records) {
                    if (rec == null || rec.dialogId == 0L || rec.msgId <= 0 || !hasMeaningfulTransition(
                            rec.oldText, rec.currentText, rec.oldMediaSummary, rec.newMediaSummary, rec.oldMediaPath)) {
                        continue;
                    }
                    upsertImportedEditRecord(db, rec);
                    keysToCache.add(VaultDatabase.cacheKey(rec.account, rec.dialogId, rec.msgId));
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
            for (String k : keysToCache) {
                VaultDatabase.putEditedKeyCache(k);
            }
            return saved;
        }
    }

    private static void upsertImportedEditRecord(SQLiteDatabase db, EditedRecord rec) {
        int maxVersion = 0;
        boolean targetVersionTaken = false;
        int targetVersion = Math.max(1, rec.version);
        String safeCurr = safe(rec.currentText);
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT version, old_text, current_text, old_media_summary, new_media_summary FROM "
                            + VaultDatabase.TABLE_EDITED
                            + " WHERE account = ? AND dialog_id = ? AND msg_id = ? ORDER BY version ASC",
                    new String[]{String.valueOf(rec.account), String.valueOf(rec.dialogId), String.valueOf(rec.msgId)});
            while (c.moveToNext()) {
                int v = c.getInt(0);
                String existingOld = safe(c.getString(1));
                String existingCurr = safe(c.getString(2));
                String existingOldMedia = safe(c.getString(3));
                String existingNewMedia = safe(c.getString(4));
                if (v > maxVersion) maxVersion = v;
                if (v == targetVersion) targetVersionTaken = true;
                if (rec.oldText.equals(existingOld)
                        && rec.oldMediaSummary.equals(existingOldMedia)
                        && rec.newMediaSummary.equals(existingNewMedia)) {
                    boolean exactMatch = safeCurr.equals(existingCurr)
                            || (safeCurr.isEmpty() && !existingCurr.isEmpty())
                            || existingCurr.isEmpty();
                    if (exactMatch) {
                        ContentValues patch = buildMetadataPatch(rec.senderName, rec.dialogTitle, rec.senderId);
                        if (existingCurr.isEmpty() && !safeCurr.isEmpty()) patch.put("current_text", safeCurr);
                        if (!rec.oldMediaPath.isEmpty()) patch.put("old_media_path", rec.oldMediaPath);
                        if (patch.size() > 0) {
                            updateEditedVersion(db, rec.account, rec.dialogId, rec.msgId, v, patch);
                        }
                        return;
                    }
                }
            }
        } finally {
            VaultDatabase.closeQuietly(c);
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
        cv.put("old_media_summary", rec.oldMediaSummary);
        cv.put("new_media_summary", rec.newMediaSummary);
        cv.put("old_media_path", rec.oldMediaPath);
        db.insertWithOnConflict(VaultDatabase.TABLE_EDITED, null, cv, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private static ContentValues buildMetadataPatch(String senderName, String dialogTitle, long senderId) {
        ContentValues patch = new ContentValues();
        if (senderName != null && !senderName.isEmpty()) patch.put("sender_name", senderName);
        if (dialogTitle != null && !dialogTitle.isEmpty()) patch.put("dialog_title", dialogTitle);
        if (senderId != 0L) patch.put("sender_id", senderId);
        return patch;
    }

    private static void updateEditedVersion(
            SQLiteDatabase db, int account, long dialogId, int msgId, int version, ContentValues patch) {
        db.update(VaultDatabase.TABLE_EDITED, patch,
                "account = ? AND dialog_id = ? AND msg_id = ? AND version = ?",
                new String[]{String.valueOf(account), String.valueOf(dialogId),
                        String.valueOf(msgId), String.valueOf(version)});
    }

    static boolean hasEditHistory(VaultDatabase owner, int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId <= 0) return false;
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            c = db.rawQuery("SELECT 1 FROM " + VaultDatabase.TABLE_EDITED
                            + " WHERE account = ? AND dialog_id = ? AND msg_id = ? LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
            return c.moveToFirst();
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            VaultDatabase.closeQuietly(c);
        }
    }

    static List<EditedRecord> getEditVersions(VaultDatabase owner, int account, long dialogId, int msgId) {
        List<EditedRecord> out = new ArrayList<>();
        if (dialogId == 0L || msgId <= 0) return out;
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            c = db.rawQuery("SELECT account, dialog_id, msg_id, version, sender_id, sender_name, "
                            + "dialog_title, old_text, current_text, edited_at, is_channel, "
                            + "old_media_summary, new_media_summary, old_media_path FROM "
                            + VaultDatabase.TABLE_EDITED + " WHERE account = ? AND dialog_id = ? AND msg_id = ? ORDER BY version ASC",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
            while (c.moveToNext()) {
                out.add(readEditedRecord(c));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static List<EditedRecord> listAllEditRecords(
            VaultDatabase owner, int account, long filterDialogId, int limit, Set<Long> excludedDialogIds) {
        List<EditedRecord> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, msg_id, version, sender_id, sender_name, "
                            + "dialog_title, old_text, current_text, edited_at, is_channel, "
                            + "old_media_summary, new_media_summary, old_media_path FROM "
                            + VaultDatabase.TABLE_EDITED + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" ORDER BY edited_at DESC, version ASC");
            if (limit > 0 && limit < Integer.MAX_VALUE) {
                sql.append(" LIMIT ?");
                args.add(String.valueOf(limit));
            }
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            while (c.moveToNext()) {
                out.add(readEditedRecord(c));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static List<EditedMessageSummary> listEditedMessages(
            VaultDatabase owner, int account, long filterDialogId, String searchQuery, int limit, int offset, Set<Long> excludedDialogIds) {
        List<EditedMessageSummary> out = new ArrayList<>();
        if (filterDialogId != 0L && excludedDialogIds != null && excludedDialogIds.contains(filterDialogId)) {
            return out;
        }
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder();
            List<String> args = new ArrayList<>();

            sql.append("SELECT g.dialog_id, g.msg_id, g.edit_count, g.latest_at, "
                    + "e.sender_id, e.sender_name, e.dialog_title, e.old_text, e.current_text, e.is_channel, "
                    + "COALESCE(NULLIF(e.new_media_summary, ''), e.old_media_summary), g.has_media "
                    + "FROM (SELECT dialog_id, msg_id, COUNT(*) AS edit_count, MAX(version) AS max_ver, MAX(edited_at) AS latest_at, "
                    + "MAX(CASE WHEN old_media_path IS NOT NULL AND old_media_path != '' THEN 1 ELSE 0 END) AS has_media "
                    + "FROM ").append(VaultDatabase.TABLE_EDITED).append(" WHERE account = ?");
            args.add(String.valueOf(account));
            if (filterDialogId != 0L) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(filterDialogId));
            }
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" GROUP BY dialog_id, msg_id");
            String q = searchQuery != null ? searchQuery.trim() : "";
            if (!q.isEmpty()) {
                sql.append(" HAVING MAX(CASE WHEN old_text LIKE ? OR current_text LIKE ? OR sender_name LIKE ? OR dialog_title LIKE ? OR old_media_summary LIKE ? OR new_media_summary LIKE ? THEN 1 ELSE 0 END) = 1");
                String like = "%" + q + "%";
                args.add(like);
                args.add(like);
                args.add(like);
                args.add(like);
                args.add(like);
                args.add(like);
            }
            sql.append(" ORDER BY latest_at DESC LIMIT ? OFFSET ?) g "
                    + "JOIN ").append(VaultDatabase.TABLE_EDITED).append(" e "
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
                        c.getInt(9) != 0,
                        c.getString(10),
                        c.getInt(11) != 0));
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static List<DialogSummary> listEditedDialogs(VaultDatabase owner, int account, Set<Long> excludedDialogIds) {
        List<DialogSummary> out = new ArrayList<>();
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT dialog_id, MAX(dialog_title), COUNT(DISTINCT msg_id), MAX(edited_at) FROM "
                            + VaultDatabase.TABLE_EDITED + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            sql.append(" GROUP BY dialog_id ORDER BY MAX(edited_at) DESC LIMIT 60");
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

    static int deleteEditedMessage(VaultDatabase owner, int account, long dialogId, int msgId) {
        if (dialogId == 0L || msgId <= 0) return 0;
        VaultDatabase.EDITED_KEYS_CACHE.remove(VaultDatabase.cacheKey(account, dialogId, msgId));
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            String where = "account = ? AND dialog_id = ? AND msg_id = ?";
            String[] args = {String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)};
            List<String> paths = queryEditedMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_EDITED, where, args);
            VaultMediaStore.deleteFilesSafe(paths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static int deleteEditedDialogEntries(VaultDatabase owner, int account, long dialogId) {
        if (dialogId == 0L) return 0;
        String prefix = account + ":" + dialogId + ":";
        VaultDatabase.EDITED_KEYS_CACHE.removeIf(k -> k.startsWith(prefix));
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            String where = "account = ? AND dialog_id = ?";
            String[] args = {String.valueOf(account), String.valueOf(dialogId)};
            List<String> paths = queryEditedMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_EDITED, where, args);
            VaultMediaStore.deleteFilesSafe(paths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static int clearEditedForAccount(VaultDatabase owner, int account, Set<Long> excludedDialogIds) {
        boolean hasExcluded = excludedDialogIds != null && !excludedDialogIds.isEmpty();
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            StringBuilder whereSb = new StringBuilder("account = ?");
            List<String> argsList = new ArrayList<>();
            argsList.add(String.valueOf(account));
            VaultDatabase.appendExcludedDialogsClause(whereSb, argsList, excludedDialogIds);
            String where = whereSb.toString();
            String[] args = argsList.toArray(new String[0]);

            if (!hasExcluded) {
                String prefix = account + ":";
                VaultDatabase.EDITED_KEYS_CACHE.removeIf(k -> k.startsWith(prefix));
            } else {
                Cursor c = null;
                try {
                    c = db.rawQuery("SELECT DISTINCT dialog_id, msg_id FROM "
                            + VaultDatabase.TABLE_EDITED + " WHERE " + where, args);
                    while (c.moveToNext()) {
                        VaultDatabase.EDITED_KEYS_CACHE.remove(
                                VaultDatabase.cacheKey(account, c.getLong(0), c.getInt(1)));
                    }
                } finally {
                    VaultDatabase.closeQuietly(c);
                }
            }
            List<String> paths = queryEditedMediaPaths(db, where, args);
            int removed = db.delete(VaultDatabase.TABLE_EDITED, where, args);
            VaultMediaStore.deleteFilesSafe(paths);
            return removed;
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static long computeVisibleEditedMediaBytes(SQLiteDatabase db, int account, Set<Long> excludedDialogIds) {
        StringBuilder whereSb = new StringBuilder("account = ?");
        List<String> argsList = new ArrayList<>();
        argsList.add(String.valueOf(account));
        VaultDatabase.appendExcludedDialogsClause(whereSb, argsList, excludedDialogIds);
        List<String> paths = queryEditedMediaPaths(db, whereSb.toString(), argsList.toArray(new String[0]));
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

    static List<String> queryEditedMediaPaths(SQLiteDatabase db, String where, String[] args) {
        List<String> out = new ArrayList<>();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT old_media_path FROM " + VaultDatabase.TABLE_EDITED + " WHERE " + where
                    + " AND old_media_path IS NOT NULL AND old_media_path != ''", args);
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

    private static String safe(String s) {
        return s != null ? s : "";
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
                c.getInt(10) != 0,
                c.getString(11),
                c.getString(12),
                c.getString(13));
    }
}
