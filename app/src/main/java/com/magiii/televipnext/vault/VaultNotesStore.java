package com.magiii.televipnext.vault;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.vault.VaultModels.ChatNote;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Persistence operations for private per-chat notes in {@link VaultDatabase}.
 */
final class VaultNotesStore {

    private VaultNotesStore() {}

    static ChatNote getNoteSync(VaultDatabase owner, int account, long dialogId) {
        if (dialogId == 0L) return null;
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            c = db.rawQuery("SELECT account, dialog_id, dialog_title, note_text, pinned, created_at, updated_at FROM "
                            + VaultDatabase.TABLE_CHAT_NOTES + " WHERE account = ? AND dialog_id = ? LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(dialogId)});
            if (c.moveToFirst()) {
                ChatNote note = readChatNote(c);
                if (!note.noteText.isEmpty()) {
                    VaultDatabase.NOTES_CACHE.put(VaultDatabase.noteCacheKey(account, dialogId), note);
                    return note;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return null;
    }

    static boolean saveNoteSync(VaultDatabase owner, ChatNote note) {
        if (note == null || note.dialogId == 0L) return false;
        String trimmed = note.noteText != null ? note.noteText.trim() : "";
        if (trimmed.isEmpty()) {
            return deleteNoteSync(owner, note.account, note.dialogId) > 0;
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
            SQLiteDatabase db = owner.getWritableDatabase();
            upsertChatNote(db, clean);
            VaultDatabase.NOTES_CACHE.put(VaultDatabase.noteCacheKey(clean.account, clean.dialogId), clean);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    static int saveImportedNotesBatchSync(VaultDatabase owner, List<ChatNote> notes) {
        if (notes == null || notes.isEmpty()) return 0;
        List<ChatNote> applied = new ArrayList<>(notes.size());
        SQLiteDatabase db = null;
        boolean inTx = false;
        boolean committed = false;
        try {
            db = owner.getWritableDatabase();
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
            VaultDatabase.NOTES_CACHE.put(VaultDatabase.noteCacheKey(note.account, note.dialogId), note);
        }
        return applied.size();
    }

    private static ChatNote queryChatNoteInternal(SQLiteDatabase db, int account, long dialogId) {
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT account, dialog_id, dialog_title, note_text, pinned, created_at, updated_at FROM "
                            + VaultDatabase.TABLE_CHAT_NOTES + " WHERE account = ? AND dialog_id = ? LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(dialogId)});
            if (c.moveToFirst()) return readChatNote(c);
        } catch (Throwable ignored) {
        } finally {
            VaultDatabase.closeQuietly(c);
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
        db.insertWithOnConflict(VaultDatabase.TABLE_CHAT_NOTES, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    static int deleteNoteSync(VaultDatabase owner, int account, long dialogId) {
        if (dialogId == 0L) return 0;
        VaultDatabase.NOTES_CACHE.remove(VaultDatabase.noteCacheKey(account, dialogId));
        try {
            SQLiteDatabase db = owner.getWritableDatabase();
            return db.delete(VaultDatabase.TABLE_CHAT_NOTES, "account = ? AND dialog_id = ?",
                    new String[]{String.valueOf(account), String.valueOf(dialogId)});
        } catch (Throwable t) {
            Logger.e(t);
            return 0;
        }
    }

    static List<ChatNote> listNotes(
            VaultDatabase owner, int account, boolean pinnedOnly, String searchQuery, Set<Long> excludedDialogIds) {
        List<ChatNote> out = new ArrayList<>();
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder(
                    "SELECT account, dialog_id, dialog_title, note_text, pinned, created_at, updated_at FROM "
                            + VaultDatabase.TABLE_CHAT_NOTES + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            if (pinnedOnly) {
                sql.append(" AND pinned = 1");
            }
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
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
            VaultDatabase.closeQuietly(c);
        }
        return out;
    }

    static int countNotes(VaultDatabase owner, int account, Set<Long> excludedDialogIds) {
        Cursor c = null;
        try {
            SQLiteDatabase db = owner.getReadableDatabase();
            StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM " + VaultDatabase.TABLE_CHAT_NOTES + " WHERE account = ?");
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(account));
            VaultDatabase.appendExcludedDialogsClause(sql, args, excludedDialogIds);
            c = db.rawQuery(sql.toString(), args.toArray(new String[0]));
            if (c.moveToFirst()) return c.getInt(0);
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            VaultDatabase.closeQuietly(c);
        }
        return 0;
    }

    static ChatNote readChatNote(Cursor c) {
        return new ChatNote(
                c.getInt(0),
                c.getLong(1),
                c.getString(2),
                c.getString(3),
                c.getInt(4) != 0,
                c.getLong(5),
                c.getLong(6));
    }
}
