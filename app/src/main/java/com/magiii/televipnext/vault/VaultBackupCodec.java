package com.magiii.televipnext.vault;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonWriter;
import com.magiii.televipnext.vault.VaultModels.AccountState;
import com.magiii.televipnext.vault.VaultModels.ChatNote;
import com.magiii.televipnext.vault.VaultModels.ChatRefItem;
import com.magiii.televipnext.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.vault.VaultModels.ShadowBanItem;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Pure-Java portable export/import codec for TeleVip Next Vault backups.
 * <p>
 * Supports:
 * <ul>
 *     <li><b>Unified {@code .zip} bundle</b>: {@code vault.json} + optional {@code media/<file>} entries</li>
 *     <li><b>Standalone {@code .json}</b>: portable schema ({@code format = "televipnext_vault", version = 1})</li>
 * </ul>
 * Uses Gson + {@code java.util.zip} with zero Android stub dependencies so the entire codec is
 * strictly verified by JVM unit tests.
 */
public final class VaultBackupCodec {

    public static final String FORMAT_ID = "televipnext_vault";
    public static final int SCHEMA_VERSION = 1;
    public static final String ZIP_MANIFEST_ENTRY = "vault.json";
    public static final String ZIP_MEDIA_PREFIX = "media/";

    public static final int MAX_JSON_BYTES = 16 * 1024 * 1024;
    public static final int MAX_UNLIMITED_JSON_BYTES = 128 * 1024 * 1024;
    public static final int MAX_EXPORT_RAW_BYTES = 64 * 1024;
    public static final int MAX_ZIP_ENTRIES = 5000;
    public static final int MAX_CHAT_NOTE_LENGTH = 8192;
    private static final int COPY_BUF_BYTES = 16 * 1024;

    private static int effectiveMaxZipEntries(boolean unlimitedStorage) {
        return unlimitedStorage ? Integer.MAX_VALUE : MAX_ZIP_ENTRIES;
    }

    private static int effectiveMaxJsonBytes(boolean unlimitedStorage) {
        return unlimitedStorage ? MAX_UNLIMITED_JSON_BYTES : MAX_JSON_BYTES;
    }

    private static long effectiveMaxFileBytes(boolean unlimitedStorage) {
        return unlimitedStorage ? VaultMediaStore.UNLIMITED_BYTES : VaultMediaStore.MAX_FILE_BYTES;
    }

    private static long effectiveMaxTotalMediaBytes(boolean unlimitedStorage) {
        return unlimitedStorage ? VaultMediaStore.UNLIMITED_BYTES : VaultMediaStore.MAX_TOTAL_MEDIA_BYTES;
    }

    public static final class ExportResult {
        public final int deletedCount;
        public final int editedCount;
        public final int mediaFilesPacked;
        public final int accountStateCount;
        public final int chatNotesCount;

        public ExportResult(int deletedCount, int editedCount, int mediaFilesPacked) {
            this(deletedCount, editedCount, mediaFilesPacked, 0, 0);
        }

        public ExportResult(int deletedCount, int editedCount, int mediaFilesPacked, int accountStateCount) {
            this(deletedCount, editedCount, mediaFilesPacked, accountStateCount, 0);
        }

        public ExportResult(
                int deletedCount,
                int editedCount,
                int mediaFilesPacked,
                int accountStateCount,
                int chatNotesCount) {
            this.deletedCount = deletedCount;
            this.editedCount = editedCount;
            this.mediaFilesPacked = mediaFilesPacked;
            this.accountStateCount = accountStateCount;
            this.chatNotesCount = Math.max(0, chatNotesCount);
        }
    }

    /**
     * Lightweight read-only inspection summary returned by {@link #inspectFromStream(InputStream)}
     * without extracting or modifying any media files on disk.
     */
    public static final class BackupSummary {
        public final boolean validFormat;
        public final boolean isSettingsBackup;
        public final long ownerUserId;
        public final String ownerLabel;
        public final long exportedAtMs;
        public final int deletedCount;
        public final int editedCount;
        public final int accountStateCount;
        public final int chatNotesCount;

        public BackupSummary(
                boolean validFormat,
                boolean isSettingsBackup,
                long ownerUserId,
                String ownerLabel,
                long exportedAtMs,
                int deletedCount,
                int editedCount,
                int accountStateCount) {
            this(validFormat, isSettingsBackup, ownerUserId, ownerLabel, exportedAtMs,
                    deletedCount, editedCount, accountStateCount, 0);
        }

        public BackupSummary(
                boolean validFormat,
                boolean isSettingsBackup,
                long ownerUserId,
                String ownerLabel,
                long exportedAtMs,
                int deletedCount,
                int editedCount,
                int accountStateCount,
                int chatNotesCount) {
            this.validFormat = validFormat;
            this.isSettingsBackup = isSettingsBackup;
            this.ownerUserId = Math.max(0L, ownerUserId);
            this.ownerLabel = ownerLabel != null ? ownerLabel : "";
            this.exportedAtMs = Math.max(0L, exportedAtMs);
            this.deletedCount = deletedCount;
            this.editedCount = editedCount;
            this.accountStateCount = accountStateCount;
            this.chatNotesCount = Math.max(0, chatNotesCount);
        }

        public static BackupSummary invalid(boolean isSettingsBackup) {
            return new BackupSummary(false, isSettingsBackup, 0L, "", 0L, 0, 0, 0, 0);
        }

        public int totalEntries() {
            return deletedCount + editedCount + accountStateCount + chatNotesCount;
        }
    }

    public static final class ImportBundle {
        public final boolean validFormat;
        public final List<DeletedEntry> deletedEntries;
        public final List<EditedRecord> editedRecords;
        public final int mediaRestoredCount;
        public final long ownerUserId;
        public final String ownerLabel;
        public final AccountState accountState;
        public final List<ChatNote> chatNotes;

        public ImportBundle(
                boolean validFormat,
                List<DeletedEntry> deletedEntries,
                List<EditedRecord> editedRecords,
                int mediaRestoredCount) {
            this(validFormat, deletedEntries, editedRecords, mediaRestoredCount,
                    0L, "", AccountState.empty(), Collections.emptyList());
        }

        public ImportBundle(
                boolean validFormat,
                List<DeletedEntry> deletedEntries,
                List<EditedRecord> editedRecords,
                int mediaRestoredCount,
                long ownerUserId,
                String ownerLabel,
                AccountState accountState) {
            this(validFormat, deletedEntries, editedRecords, mediaRestoredCount,
                    ownerUserId, ownerLabel, accountState, Collections.emptyList());
        }

        public ImportBundle(
                boolean validFormat,
                List<DeletedEntry> deletedEntries,
                List<EditedRecord> editedRecords,
                int mediaRestoredCount,
                long ownerUserId,
                String ownerLabel,
                AccountState accountState,
                List<ChatNote> chatNotes) {
            this.validFormat = validFormat;
            this.deletedEntries = deletedEntries != null ? deletedEntries : Collections.emptyList();
            this.editedRecords = editedRecords != null ? editedRecords : Collections.emptyList();
            this.mediaRestoredCount = mediaRestoredCount;
            this.ownerUserId = Math.max(0L, ownerUserId);
            this.ownerLabel = ownerLabel != null ? ownerLabel : "";
            this.accountState = accountState != null ? accountState : AccountState.empty();
            this.chatNotes = chatNotes != null ? chatNotes : Collections.emptyList();
        }

        public static ImportBundle invalid() {
            return new ImportBundle(false, Collections.emptyList(), Collections.emptyList(), 0);
        }

        public int totalEntries() {
            return deletedEntries.size() + editedRecords.size() + accountState.totalItemCount() + chatNotes.size();
        }
    }

    /**
     * Callback used by {@link #importFromStreamWithCommit} to persist database rows and account state
     * BEFORE staged media files are finalized into the live Vault media directory.
     */
    @FunctionalInterface
    public interface ImportCommitter {
        boolean commit(ImportBundle bundle) throws Exception;
    }

    private static final class PlannedMediaMove {
        final int entryIndex;
        final String stagedKey;
        final File stagedFile;
        final File finalDst;

        PlannedMediaMove(int entryIndex, String stagedKey, File stagedFile, File finalDst) {
            this.entryIndex = entryIndex;
            this.stagedKey = stagedKey;
            this.stagedFile = stagedFile;
            this.finalDst = finalDst;
        }
    }

    /**
     * Two-phase staged import handle. Holds validated entries with planned final media paths while
     * keeping physical files isolated in {@code .vault_import_*} until {@link #finalizeAndReturnBundle()}
     * is invoked after the SQLite transaction commits. Closing without finalizing rolls back cleanly
     * without touching the live media directory.
     */
    public static final class StagedImport implements AutoCloseable {
        public final ImportBundle bundle;
        private final File stagingDir;
        private final List<PlannedMediaMove> plannedMoves;
        private boolean finalized;
        private boolean closed;

        StagedImport(ImportBundle bundle, File stagingDir, List<PlannedMediaMove> plannedMoves) {
            this.bundle = bundle != null ? bundle : ImportBundle.invalid();
            this.stagingDir = stagingDir;
            this.plannedMoves = plannedMoves != null ? plannedMoves : Collections.emptyList();
        }

        static StagedImport invalid(File stagingDir) {
            if (stagingDir != null) deleteDirRecursively(stagingDir);
            return new StagedImport(ImportBundle.invalid(), null, Collections.emptyList());
        }

        public boolean isValid() {
            return bundle.validFormat;
        }

        public ImportBundle finalizeAndReturnBundle() {
            if (!bundle.validFormat) {
                close();
                return ImportBundle.invalid();
            }
            if (finalized) return bundle;
            finalized = true;
            try {
                if (plannedMoves.isEmpty()) {
                    return bundle;
                }
                List<DeletedEntry> updatedDeleted = new ArrayList<>(bundle.deletedEntries);
                Map<String, File> committedSourceByStagedPath = new HashMap<>();
                int committedCount = 0;
                for (PlannedMediaMove move : plannedMoves) {
                    File priorCommitted = committedSourceByStagedPath.get(move.stagedKey);
                    File srcFile = move.stagedFile.isFile() ? move.stagedFile : priorCommitted;
                    boolean placed = false;
                    if (srcFile != null && srcFile.isFile()) {
                        if (priorCommitted == null && srcFile.equals(move.stagedFile)) {
                            placed = moveAtomically(move.stagedFile, move.finalDst);
                            if (placed) {
                                committedSourceByStagedPath.put(move.stagedKey, move.finalDst);
                            }
                        } else if (move.finalDst.equals(priorCommitted)) {
                            placed = true;
                        } else {
                            placed = copyFileAtomically(srcFile, move.finalDst);
                        }
                    }
                    if (placed) {
                        committedCount++;
                    } else if (move.entryIndex >= 0 && move.entryIndex < updatedDeleted.size()) {
                        updatedDeleted.set(move.entryIndex, updatedDeleted.get(move.entryIndex).withMediaPath(""));
                    }
                }
                return new ImportBundle(
                        true,
                        updatedDeleted,
                        bundle.editedRecords,
                        committedCount,
                        bundle.ownerUserId,
                        bundle.ownerLabel,
                        bundle.accountState,
                        bundle.chatNotes);
            } finally {
                close();
            }
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            if (stagingDir != null) {
                deleteDirRecursively(stagingDir);
            }
        }
    }

    private VaultBackupCodec() {}

    // =========================================================================
    // EXPORT
    // =========================================================================

    /**
     * Serializes the selected Vault modules to canonical UTF-8 JSON.
     * Only sanitized media basenames (never absolute paths) are written when {@code includeMediaRefs} is true.
     */
    public static String serializeToJson(
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMediaRefs) {
        return serializeToJson(deletedEntries, editedRecords, includeMediaRefs, null, 0L, null);
    }

    /**
     * Serializes the selected Vault modules (including optional account-scoped state and owner metadata)
     * to canonical UTF-8 JSON. Only sanitized media basenames (never absolute paths) are written when
     * {@code includeMediaRefs} is true.
     */
    public static String serializeToJson(
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMediaRefs,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel) {
        return serializeToJson(deletedEntries, editedRecords, includeMediaRefs,
                accountState, ownerUserId, ownerLabel, null);
    }

    public static String serializeToJson(
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMediaRefs,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel,
            List<ChatNote> chatNotes) {
        StringWriter sw = new StringWriter();
        try {
            writeManifestJson(
                    sw,
                    deletedEntries,
                    editedRecords,
                    includeMediaRefs,
                    accountState,
                    ownerUserId,
                    ownerLabel,
                    chatNotes,
                    VaultMediaStore.getEffectiveMaxFileBytes());
            sw.write('\n');
        } catch (IOException ignored) {}
        return sw.toString();
    }

    private static void writeManifestJson(
            Writer out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMediaRefs,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel,
            List<ChatNote> chatNotes,
            long maxMediaFileBytes) throws IOException {
        JsonWriter jw = new JsonWriter(out);
        jw.setIndent("  ");
        jw.setHtmlSafe(false);
        jw.beginObject();
        jw.name("format").value(FORMAT_ID);
        jw.name("version").value(SCHEMA_VERSION);
        jw.name("exported_at").value(System.currentTimeMillis());
        if (ownerUserId > 0L) {
            jw.name("owner_user_id").value(ownerUserId);
        }
        String cleanOwner = ownerLabel != null ? ownerLabel.trim() : "";
        if (!cleanOwner.isEmpty()) {
            jw.name("owner_label").value(cleanOwner);
        }

        jw.name("modules").beginObject();

        jw.name("deleted_messages").beginArray();
        if (deletedEntries != null) {
            for (DeletedEntry e : deletedEntries) {
                if (e == null || e.msgId <= 0) continue;
                jw.beginObject();
                jw.name("account").value(e.account);
                jw.name("dialog_id").value(e.dialogId);
                jw.name("msg_id").value(e.msgId);
                jw.name("sender_id").value(e.senderId);
                jw.name("sender_name").value(e.senderName);
                jw.name("dialog_title").value(e.dialogTitle);
                jw.name("message_text").value(e.messageText);
                jw.name("media_summary").value(e.mediaSummary);
                jw.name("sent_at").value(e.sentAtSec);
                jw.name("deleted_at").value(e.deletedAtMs);
                jw.name("is_channel").value(e.isChannel);
                if (e.rawData != null && e.rawData.length > 0 && e.rawData.length <= MAX_EXPORT_RAW_BYTES) {
                    jw.name("raw_b64").value(Base64.getEncoder().encodeToString(e.rawData));
                }
                if (includeMediaRefs && !e.mediaPath.isEmpty()) {
                    File mf = new File(e.mediaPath);
                    if (mf.isFile() && mf.length() > 0L && mf.length() <= maxMediaFileBytes) {
                        String safeName = VaultMediaStore.sanitizeMediaBasename(mf.getName());
                        if (safeName != null) {
                            jw.name("media_file").value(safeName);
                        }
                    }
                }
                jw.endObject();
            }
        }
        jw.endArray();

        jw.name("edited_messages").beginArray();
        if (editedRecords != null) {
            for (EditedRecord r : editedRecords) {
                if (r == null || r.dialogId == 0L || r.msgId <= 0 || r.oldText.isEmpty()) continue;
                jw.beginObject();
                jw.name("account").value(r.account);
                jw.name("dialog_id").value(r.dialogId);
                jw.name("msg_id").value(r.msgId);
                jw.name("version").value(Math.max(1, r.version));
                jw.name("sender_id").value(r.senderId);
                jw.name("sender_name").value(r.senderName);
                jw.name("dialog_title").value(r.dialogTitle);
                jw.name("old_text").value(r.oldText);
                jw.name("current_text").value(r.currentText);
                jw.name("edited_at").value(r.editedAtMs);
                jw.name("is_channel").value(r.isChannel);
                jw.endObject();
            }
        }
        jw.endArray();

        AccountState cleanState = sanitizeAccountState(accountState);
        if (!cleanState.isEmpty()) {
            jw.name("account_state");
            writeAccountState(jw, cleanState);
        }

        List<ChatNote> cleanNotes = sanitizeChatNotes(chatNotes);
        if (!cleanNotes.isEmpty()) {
            jw.name("chat_notes").beginArray();
            for (ChatNote n : cleanNotes) {
                jw.beginObject();
                jw.name("dialog_id").value(n.dialogId);
                jw.name("dialog_title").value(n.dialogTitle);
                jw.name("note_text").value(n.noteText);
                jw.name("pinned").value(n.pinned);
                jw.name("created_at").value(n.createdAtMs);
                jw.name("updated_at").value(n.updatedAtMs);
                jw.endObject();
            }
            jw.endArray();
        }

        jw.endObject();
        jw.endObject();
        jw.flush();
    }

    /**
     * Writes a unified {@code .zip} Vault bundle ({@code vault.json} + optional {@code media/<file>}
     * attachments) directly to {@code out}.
     */
    public static ExportResult exportToZip(
            OutputStream out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMedia) throws IOException {
        return exportToZip(out, deletedEntries, editedRecords, includeMedia, null, 0L, null);
    }

    /**
     * Writes a unified {@code .zip} Vault bundle including optional account-scoped state and owner metadata.
     */
    public static ExportResult exportToZip(
            OutputStream out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMedia,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel) throws IOException {
        return exportToZip(out, deletedEntries, editedRecords, includeMedia,
                accountState, ownerUserId, ownerLabel, null);
    }

    public static ExportResult exportToZip(
            OutputStream out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMedia,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel,
            List<ChatNote> chatNotes) throws IOException {
        return exportToZip(out, deletedEntries, editedRecords, includeMedia,
                accountState, ownerUserId, ownerLabel, chatNotes,
                VaultMediaStore.isUnlimitedStorageEnabled());
    }

    public static ExportResult exportToZip(
            OutputStream out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            boolean includeMedia,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel,
            List<ChatNote> chatNotes,
            boolean unlimitedStorage) throws IOException {
        if (out == null) throw new IOException("Output stream is null");

        List<DeletedEntry> safeDel = new ArrayList<>();
        if (deletedEntries != null) {
            for (DeletedEntry e : deletedEntries) {
                if (e != null && e.msgId > 0) safeDel.add(e);
            }
        }
        List<EditedRecord> safeEdit = new ArrayList<>();
        if (editedRecords != null) {
            for (EditedRecord r : editedRecords) {
                if (r != null && r.dialogId != 0L && r.msgId > 0 && !r.oldText.isEmpty()) safeEdit.add(r);
            }
        }
        AccountState safeState = sanitizeAccountState(accountState);
        List<ChatNote> safeNotes = sanitizeChatNotes(chatNotes);

        long maxFile = effectiveMaxFileBytes(unlimitedStorage);
        long maxTotal = effectiveMaxTotalMediaBytes(unlimitedStorage);
        int maxEntries = effectiveMaxZipEntries(unlimitedStorage);

        int packedMedia = 0;
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            ZipEntry manifestEntry = new ZipEntry(ZIP_MANIFEST_ENTRY);
            zos.putNextEntry(manifestEntry);
            // Stream manifest JSON directly into the ZIP entry to avoid DOM + String + byte[] heap spikes
            BufferedWriter bw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), COPY_BUF_BYTES);
            writeManifestJson(
                    bw, safeDel, safeEdit, includeMedia, safeState, ownerUserId, ownerLabel, safeNotes, maxFile);
            bw.write('\n');
            bw.flush();
            zos.closeEntry();

            if (includeMedia) {
                Set<String> packedNames = new HashSet<>();
                long totalPackedBytes = 0L;
                byte[] buf = new byte[COPY_BUF_BYTES];

                for (DeletedEntry e : safeDel) {
                    if (packedMedia + 1 >= maxEntries) break;
                    if (e == null || e.mediaPath.isEmpty()) continue;
                    File mf = new File(e.mediaPath);
                    if (!mf.isFile()) continue;
                    long len = mf.length();
                    if (len <= 0L || len > maxFile) continue;
                    if (maxTotal < Long.MAX_VALUE && totalPackedBytes + len > maxTotal) continue;

                    String safeName = VaultMediaStore.sanitizeMediaBasename(mf.getName());
                    if (safeName == null || !packedNames.add(safeName)) continue;

                    ZipEntry mediaEntry = new ZipEntry(ZIP_MEDIA_PREFIX + safeName);
                    zos.putNextEntry(mediaEntry);
                    try (InputStream fis = new FileInputStream(mf)) {
                        int n;
                        while ((n = fis.read(buf)) != -1) {
                            zos.write(buf, 0, n);
                        }
                    }
                    zos.closeEntry();
                    totalPackedBytes += len;
                    packedMedia++;
                }
            }
            zos.finish();
        }

        return new ExportResult(safeDel.size(), safeEdit.size(), packedMedia, safeState.totalItemCount(), safeNotes.size());
    }

    // =========================================================================
    // INSPECT & IMPORT (AUTO-DETECTS .ZIP AND .JSON)
    // =========================================================================

    /**
     * Inspects a Vault {@code .zip} or {@code .json} stream without writing any media files to disk,
     * allowing UI layers to validate format and warn on Telegram account mismatch before importing.
     */
    public static BackupSummary inspectFromStream(InputStream in) throws IOException {
        return inspectFromStream(in, VaultMediaStore.isUnlimitedStorageEnabled());
    }

    public static BackupSummary inspectFromStream(InputStream in, boolean unlimitedStorage) throws IOException {
        if (in == null) return BackupSummary.invalid(false);
        BufferedInputStream bis = new BufferedInputStream(in, 8192);
        bis.mark(8);
        byte[] header = new byte[4];
        int read = readFully(bis, header);
        bis.reset();

        int maxEntries = effectiveMaxZipEntries(unlimitedStorage);
        int maxJsonBytes = effectiveMaxJsonBytes(unlimitedStorage);
        long maxSkipBytes = effectiveMaxFileBytes(unlimitedStorage);

        String manifestJson = null;
        if (read >= 4
                && (header[0] & 0xFF) == 0x50
                && (header[1] & 0xFF) == 0x4B
                && (header[2] & 0xFF) == 0x03
                && (header[3] & 0xFF) == 0x04) {
            int entryCount = 0;
            try (ZipInputStream zis = new ZipInputStream(bis)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    entryCount++;
                    if (entryCount > maxEntries) {
                        return BackupSummary.invalid(false);
                    }
                    if (!entry.isDirectory()
                            && isSafeZipEntryPath(entry.getName())
                            && ZIP_MANIFEST_ENTRY.equals(entry.getName())) {
                        manifestJson = readUtf8StreamBounded(zis, maxJsonBytes);
                        if (manifestJson == null) {
                            // Exceeded maxJsonBytes: abort immediately without closeEntry() draining the stream
                            return BackupSummary.invalid(false);
                        }
                        break;
                    }
                    // Honor effective per-file budget so Unlimited exports with >15 MB entries before vault.json pass
                    if (!skipEntryBounded(zis, maxSkipBytes)) {
                        return BackupSummary.invalid(false);
                    }
                    zis.closeEntry();
                }
            } catch (Throwable ignored) {
                return BackupSummary.invalid(false);
            }
        } else {
            manifestJson = readUtf8StreamBounded(bis, maxJsonBytes);
        }

        if (manifestJson == null || manifestJson.trim().isEmpty()) {
            return BackupSummary.invalid(false);
        }
        String trimmed = stripUtf8Bom(manifestJson).trim();
        if (!trimmed.startsWith("{")) return BackupSummary.invalid(false);

        final JsonObject root;
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (!el.isJsonObject()) return BackupSummary.invalid(false);
            root = el.getAsJsonObject();
        } catch (Throwable ignored) {
            return BackupSummary.invalid(false);
        }

        String format = getString(root, "format", "");
        if ("televipnext_settings".equals(format)) {
            return BackupSummary.invalid(true);
        }
        if (!FORMAT_ID.equals(format)) {
            return BackupSummary.invalid(false);
        }
        ImportBundle parsed = parseFromJson(trimmed, 0, Collections.emptyMap());
        if (!parsed.validFormat) {
            return BackupSummary.invalid(false);
        }
        long exportedAt = getLong(root, "exported_at", 0L);
        return new BackupSummary(
                true,
                false,
                parsed.ownerUserId,
                parsed.ownerLabel,
                exportedAt,
                parsed.deletedEntries.size(),
                parsed.editedRecords.size(),
                parsed.accountState.totalItemCount(),
                parsed.chatNotes.size());
    }

    /**
     * Imports a Vault backup from {@code in}, automatically detecting whether the stream is a
     * {@code .zip} bundle ({@code PK\x03\x04}) or plain UTF-8 {@code .json}.
     * When {@code mediaDir} is non-null, any referenced {@code media/<file>} entries in a ZIP bundle
     * are safely restored inside {@code mediaDir} and linked onto the imported {@link DeletedEntry} rows.
     */
    public static ImportBundle importFromStream(
            InputStream in,
            int targetAccount,
            File mediaDir) throws IOException {
        return importFromStream(in, targetAccount, mediaDir, VaultMediaStore.isUnlimitedStorageEnabled());
    }

    public static ImportBundle importFromStream(
            InputStream in,
            int targetAccount,
            File mediaDir,
            boolean unlimitedStorage) throws IOException {
        try (StagedImport staged = stageFromStream(in, targetAccount, mediaDir, unlimitedStorage)) {
            if (!staged.isValid()) return ImportBundle.invalid();
            return staged.finalizeAndReturnBundle();
        }
    }

    /**
     * Two-phase atomic import: stages and validates media in an isolated temp directory, invokes
     * {@code committer} to commit DB rows FIRST, and ONLY moves staged media into {@code mediaDir}
     * if {@code committer.commit(bundle)} returns {@code true}. If DB commit fails or throws,
     * {@code mediaDir} is never mutated and staging files are deleted.
     */
    public static ImportBundle importFromStreamWithCommit(
            InputStream in,
            int targetAccount,
            File mediaDir,
            ImportCommitter committer) throws IOException {
        return importFromStreamWithCommit(
                in, targetAccount, mediaDir, VaultMediaStore.isUnlimitedStorageEnabled(), committer);
    }

    public static ImportBundle importFromStreamWithCommit(
            InputStream in,
            int targetAccount,
            File mediaDir,
            boolean unlimitedStorage,
            ImportCommitter committer) throws IOException {
        try (StagedImport staged = stageFromStream(in, targetAccount, mediaDir, unlimitedStorage)) {
            if (!staged.isValid()) return ImportBundle.invalid();
            if (committer != null) {
                boolean committed;
                try {
                    committed = committer.commit(staged.bundle);
                } catch (Exception e) {
                    throw new IOException("Vault DB commit failed before media finalization", e);
                }
                if (!committed) {
                    return ImportBundle.invalid();
                }
            }
            return staged.finalizeAndReturnBundle();
        }
    }

    /**
     * Stages a Vault backup stream without mutating {@code mediaDir}. Callers should commit DB state
     * from {@code staged.bundle} and then call {@link StagedImport#finalizeAndReturnBundle()} inside
     * a try-with-resources block.
     */
    public static StagedImport stageFromStream(
            InputStream in,
            int targetAccount,
            File mediaDir) throws IOException {
        return stageFromStream(in, targetAccount, mediaDir, VaultMediaStore.isUnlimitedStorageEnabled());
    }

    public static StagedImport stageFromStream(
            InputStream in,
            int targetAccount,
            File mediaDir,
            boolean unlimitedStorage) throws IOException {
        if (in == null) return StagedImport.invalid(null);
        BufferedInputStream bis = new BufferedInputStream(in, 8192);
        bis.mark(8);
        byte[] header = new byte[4];
        int read = readFully(bis, header);
        bis.reset();

        if (read >= 4
                && (header[0] & 0xFF) == 0x50
                && (header[1] & 0xFF) == 0x4B
                && (header[2] & 0xFF) == 0x03
                && (header[3] & 0xFF) == 0x04) {
            return stageFromZipStream(bis, targetAccount, mediaDir, unlimitedStorage);
        }

        String json = readUtf8StreamBounded(bis, effectiveMaxJsonBytes(unlimitedStorage));
        if (json == null || json.trim().isEmpty()) {
            return StagedImport.invalid(null);
        }
        ImportBundle parsed = parseFromJson(json, targetAccount, Collections.emptyMap());
        if (!parsed.validFormat) {
            return StagedImport.invalid(null);
        }
        return new StagedImport(parsed, null, Collections.emptyList());
    }

    private static StagedImport stageFromZipStream(
            InputStream in,
            int targetAccount,
            File mediaDir,
            boolean unlimitedStorage) {
        String manifestJson = null;
        Map<String, File> stagedMedia = new HashMap<>();
        File stagingDir = null;
        if (mediaDir != null) {
            if (!mediaDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                mediaDir.mkdirs();
            }
            stagingDir = new File(mediaDir, VaultMediaStore.IMPORT_STAGING_PREFIX + System.nanoTime());
            if (!stagingDir.mkdirs()) {
                stagingDir = null;
            }
            // Sweep any orphaned .vault_import_* dirs left behind by prior crashed imports
            VaultMediaStore.cleanupStaleImportDirs(mediaDir, stagingDir);
        }

        int entryCount = 0;
        int maxEntries = effectiveMaxZipEntries(unlimitedStorage);
        int maxJsonBytes = effectiveMaxJsonBytes(unlimitedStorage);
        long maxFile = effectiveMaxFileBytes(unlimitedStorage);
        long maxTotal = effectiveMaxTotalMediaBytes(unlimitedStorage);
        long stagedBytes = 0L;

        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > maxEntries) {
                    return StagedImport.invalid(stagingDir);
                }
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                String name = entry.getName();
                if (!isSafeZipEntryPath(name)) {
                    return StagedImport.invalid(stagingDir);
                }
                if (ZIP_MANIFEST_ENTRY.equals(name)) {
                    manifestJson = readUtf8StreamBounded(zis, maxJsonBytes);
                    if (manifestJson == null) {
                        // Abort without closeEntry() so an oversized manifest is never drained
                        return StagedImport.invalid(stagingDir);
                    }
                } else if (stagingDir != null && name.startsWith(ZIP_MEDIA_PREFIX)) {
                    String baseName = name.substring(ZIP_MEDIA_PREFIX.length());
                    String safeName = VaultMediaStore.sanitizeMediaBasename(baseName);
                    if (safeName != null && !stagedMedia.containsKey(safeName)) {
                        long remainingBudget = (maxTotal == Long.MAX_VALUE)
                                ? Long.MAX_VALUE
                                : (maxTotal - stagedBytes);
                        File staged = VaultMediaStore.restoreStreamToDirWithBudget(
                                stagingDir, safeName, zis, maxFile, remainingBudget);
                        if (staged == null) {
                            // Cap exceeded or invalid media entry: abort without draining zip-bomb stream
                            return StagedImport.invalid(stagingDir);
                        }
                        stagedBytes += staged.length();
                        stagedMedia.put(safeName, staged);
                    } else if (!skipEntryBounded(zis, maxFile)) {
                        return StagedImport.invalid(stagingDir);
                    }
                } else if (!skipEntryBounded(zis, maxFile)) {
                    return StagedImport.invalid(stagingDir);
                }
                zis.closeEntry();
            }
        } catch (Throwable t) {
            return StagedImport.invalid(stagingDir);
        }

        if (manifestJson == null || manifestJson.trim().isEmpty()) {
            return StagedImport.invalid(stagingDir);
        }

        // First validate manifest against staged files so invalid zips never mutate mediaDir
        ImportBundle parsed = parseFromJson(manifestJson, targetAccount, stagedMedia);
        if (!parsed.validFormat) {
            return StagedImport.invalid(stagingDir);
        }

        if (mediaDir == null || stagedMedia.isEmpty()) {
            if (stagingDir != null) deleteDirRecursively(stagingDir);
            ImportBundle noMedia = new ImportBundle(
                    true,
                    parsed.deletedEntries,
                    parsed.editedRecords,
                    0,
                    parsed.ownerUserId,
                    parsed.ownerLabel,
                    parsed.accountState,
                    parsed.chatNotes);
            return new StagedImport(noMedia, null, Collections.emptyList());
        }

        // Plan final media paths namespaced strictly to targetAccount without touching mediaDir yet
        List<DeletedEntry> plannedDeleted = new ArrayList<>(parsed.deletedEntries.size());
        List<PlannedMediaMove> plannedMoves = new ArrayList<>();
        Set<File> accountedExistingDsts = new HashSet<>();
        long currentMediaBytes = VaultMediaStore.computeDirBytes(mediaDir);
        int plannedCount = 0;

        for (DeletedEntry e : parsed.deletedEntries) {
            if (e.mediaPath.isEmpty()) {
                plannedDeleted.add(e);
                continue;
            }
            File stagedFile = new File(e.mediaPath);
            if (!stagedFile.isFile()) {
                plannedDeleted.add(e.withMediaPath(""));
                continue;
            }

            String targetName = buildTargetMediaBasename(
                    targetAccount, e.dialogId, e.msgId, stagedFile.getName());
            if (targetName == null) {
                plannedDeleted.add(e.withMediaPath(""));
                continue;
            }
            File finalDst = new File(mediaDir, targetName);
            long existingDstBytes = (finalDst.isFile() && accountedExistingDsts.add(finalDst))
                    ? finalDst.length() : 0L;
            long incomingBytes = stagedFile.length();
            if (maxTotal < Long.MAX_VALUE
                    && currentMediaBytes - existingDstBytes + incomingBytes > maxTotal) {
                plannedDeleted.add(e.withMediaPath(""));
                continue;
            }

            currentMediaBytes = currentMediaBytes - existingDstBytes + incomingBytes;
            int idx = plannedDeleted.size();
            plannedDeleted.add(e.withMediaPath(finalDst.getAbsolutePath()));
            plannedMoves.add(new PlannedMediaMove(idx, e.mediaPath, stagedFile, finalDst));
            plannedCount++;
        }

        ImportBundle plannedBundle = new ImportBundle(
                true,
                plannedDeleted,
                parsed.editedRecords,
                plannedCount,
                parsed.ownerUserId,
                parsed.ownerLabel,
                parsed.accountState,
                parsed.chatNotes);
        return new StagedImport(plannedBundle, stagingDir, plannedMoves);
    }

    /**
     * Parses a canonical {@code televipnext_vault} JSON payload.
     */
    public static ImportBundle parseFromJson(
            String json,
            int targetAccount,
            Map<String, File> extractedMediaByBasename) {
        if (json == null || json.trim().isEmpty()) return ImportBundle.invalid();
        String trimmed = stripUtf8Bom(json).trim();
        if (!trimmed.startsWith("{")) return ImportBundle.invalid();

        final JsonObject root;
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (!el.isJsonObject()) return ImportBundle.invalid();
            root = el.getAsJsonObject();
        } catch (Throwable ignored) {
            return ImportBundle.invalid();
        }

        String format = getString(root, "format", "");
        if (!FORMAT_ID.equals(format)) {
            return ImportBundle.invalid();
        }
        int version = getInt(root, "version", 0);
        if (version <= 0 || version > SCHEMA_VERSION) {
            return ImportBundle.invalid();
        }
        JsonElement modulesEl = root.get("modules");
        if (modulesEl == null || !modulesEl.isJsonObject()) {
            return ImportBundle.invalid();
        }
        JsonObject modules = modulesEl.getAsJsonObject();
        Map<String, File> mediaMap = extractedMediaByBasename != null
                ? extractedMediaByBasename : Collections.emptyMap();

        List<DeletedEntry> deletedOut = new ArrayList<>();
        JsonElement delEl = modules.get("deleted_messages");
        if (delEl != null && delEl.isJsonArray()) {
            for (JsonElement item : delEl.getAsJsonArray()) {
                if (!item.isJsonObject()) continue;
                JsonObject obj = item.getAsJsonObject();
                int msgId = getInt(obj, "msg_id", 0);
                if (msgId <= 0) continue;

                byte[] rawData = null;
                String rawB64 = getString(obj, "raw_b64", "");
                if (!rawB64.isEmpty()) {
                    try {
                        byte[] decoded = Base64.getDecoder().decode(rawB64);
                        if (decoded.length <= MAX_EXPORT_RAW_BYTES) {
                            rawData = decoded;
                        }
                    } catch (Throwable ignored) {}
                }

                String mediaPath = "";
                String mediaFile = VaultMediaStore.sanitizeMediaBasename(getString(obj, "media_file", ""));
                if (mediaFile != null) {
                    File restored = mediaMap.get(mediaFile);
                    if (restored != null && restored.isFile()) {
                        mediaPath = restored.getAbsolutePath();
                    }
                }

                deletedOut.add(new DeletedEntry(
                        targetAccount,
                        getLong(obj, "dialog_id", 0L),
                        msgId,
                        getLong(obj, "sender_id", 0L),
                        getString(obj, "sender_name", ""),
                        getString(obj, "dialog_title", ""),
                        getString(obj, "message_text", ""),
                        getString(obj, "media_summary", ""),
                        getLong(obj, "sent_at", 0L),
                        getLong(obj, "deleted_at", System.currentTimeMillis()),
                        getBoolean(obj, "is_channel", false),
                        rawData,
                        mediaPath));
            }
        }

        List<EditedRecord> editedOut = new ArrayList<>();
        JsonElement editEl = modules.get("edited_messages");
        if (editEl != null && editEl.isJsonArray()) {
            for (JsonElement item : editEl.getAsJsonArray()) {
                if (!item.isJsonObject()) continue;
                JsonObject obj = item.getAsJsonObject();
                long dialogId = getLong(obj, "dialog_id", 0L);
                int msgId = getInt(obj, "msg_id", 0);
                String oldText = getString(obj, "old_text", "");
                if (dialogId == 0L || msgId <= 0 || oldText.isEmpty()) continue;

                editedOut.add(new EditedRecord(
                        targetAccount,
                        dialogId,
                        msgId,
                        Math.max(1, getInt(obj, "version", 1)),
                        getLong(obj, "sender_id", 0L),
                        getString(obj, "sender_name", ""),
                        getString(obj, "dialog_title", ""),
                        oldText,
                        getString(obj, "current_text", ""),
                        getLong(obj, "edited_at", System.currentTimeMillis()),
                        getBoolean(obj, "is_channel", false)));
            }
        }

        long ownerUserId = Math.max(0L, getLong(root, "owner_user_id", 0L));
        String ownerLabel = getString(root, "owner_label", "");
        AccountState accountState = parseAccountState(modules.get("account_state"));
        List<ChatNote> chatNotes = parseChatNotes(modules.get("chat_notes"), targetAccount);

        return new ImportBundle(true, deletedOut, editedOut, 0, ownerUserId, ownerLabel, accountState, chatNotes);
    }

    private static List<ChatNote> sanitizeChatNotes(List<ChatNote> notes) {
        if (notes == null || notes.isEmpty()) return Collections.emptyList();
        LinkedHashMap<Long, ChatNote> dedup = new LinkedHashMap<>();
        for (ChatNote n : notes) {
            if (n == null || n.dialogId == 0L) continue;
            String text = n.noteText != null ? n.noteText.trim() : "";
            if (text.isEmpty()) continue;
            if (text.length() > MAX_CHAT_NOTE_LENGTH) {
                text = text.substring(0, MAX_CHAT_NOTE_LENGTH);
            }
            String title = n.dialogTitle != null ? n.dialogTitle.trim() : "";
            ChatNote clean = new ChatNote(
                    n.account, n.dialogId, title, text, n.pinned, n.createdAtMs, n.updatedAtMs);
            ChatNote prev = dedup.get(clean.dialogId);
            if (prev == null || clean.updatedAtMs >= prev.updatedAtMs) {
                dedup.put(clean.dialogId, clean);
            }
        }
        return new ArrayList<>(dedup.values());
    }

    private static List<ChatNote> parseChatNotes(JsonElement el, int targetAccount) {
        if (el == null || !el.isJsonArray()) return Collections.emptyList();
        LinkedHashMap<Long, ChatNote> dedup = new LinkedHashMap<>();
        long now = System.currentTimeMillis();
        for (JsonElement item : el.getAsJsonArray()) {
            if (item == null || !item.isJsonObject()) continue;
            JsonObject obj = item.getAsJsonObject();
            long dialogId = getLong(obj, "dialog_id", 0L);
            String text = getString(obj, "note_text", "").trim();
            if (dialogId == 0L || text.isEmpty()) continue;
            if (text.length() > MAX_CHAT_NOTE_LENGTH) {
                text = text.substring(0, MAX_CHAT_NOTE_LENGTH);
            }
            String title = getString(obj, "dialog_title", "").trim();
            boolean pinned = getBoolean(obj, "pinned", false);
            long created = Math.max(0L, getLong(obj, "created_at", now));
            long updated = Math.max(created, getLong(obj, "updated_at", created));
            ChatNote note = new ChatNote(targetAccount, dialogId, title, text, pinned, created, updated);
            ChatNote prev = dedup.get(dialogId);
            if (prev == null || note.updatedAtMs >= prev.updatedAtMs) {
                dedup.put(dialogId, note);
            }
        }
        return new ArrayList<>(dedup.values());
    }

    private static AccountState sanitizeAccountState(AccountState state) {
        if (state == null) return AccountState.empty();

        Set<Long> seenPins = new LinkedHashSet<>();
        List<Long> cleanPins = new ArrayList<>();
        if (state.localPinnedDialogs != null) {
            for (Long id : state.localPinnedDialogs) {
                if (id != null && id != 0L && seenPins.add(id)) {
                    cleanPins.add(id);
                }
            }
        }

        int cleanAllIdx = state.localAllChatsIndex > 0 ? state.localAllChatsIndex : -1;

        LinkedHashMap<Long, String> cleanExcluded = new LinkedHashMap<>();
        if (state.deletedExcludedChats != null) {
            for (Map.Entry<Long, String> e : state.deletedExcludedChats.entrySet()) {
                if (e.getKey() == null || e.getKey() == 0L) continue;
                String title = e.getValue() != null ? e.getValue().trim() : "";
                cleanExcluded.put(e.getKey(), title.isEmpty() ? String.valueOf(e.getKey()) : title);
            }
        }

        Set<Long> seenBans = new LinkedHashSet<>();
        List<ShadowBanItem> cleanBans = new ArrayList<>();
        if (state.filterShadowBans != null) {
            for (ShadowBanItem b : state.filterShadowBans) {
                if (b == null) continue;
                long pid = Math.abs(b.peerId);
                if (pid <= 0L || !seenBans.add(pid)) continue;
                cleanBans.add(new ShadowBanItem(pid, b.username.trim(), b.displayName.trim()));
            }
        }

        LinkedHashMap<Long, ChatRefItem> cleanWhitelist = new LinkedHashMap<>();
        if (state.filterWhitelistedChats != null) {
            for (ChatRefItem c : state.filterWhitelistedChats) {
                if (c == null || c.dialogId == 0L) continue;
                cleanWhitelist.put(c.dialogId, new ChatRefItem(c.dialogId, c.title.trim()));
            }
        }

        return new AccountState(
                cleanPins,
                cleanAllIdx,
                cleanExcluded,
                cleanBans,
                new ArrayList<>(cleanWhitelist.values()),
                sanitizeJsonBlob(state.messageBookmarksJson),
                sanitizeJsonBlob(state.specialContactsJson),
                sanitizeJsonBlob(state.localPeerAliasesJson),
                sanitizeJsonBlob(state.localHiddenMessagesJson));
    }

    private static String sanitizeJsonBlob(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        return (t.startsWith("{") || t.startsWith("[")) ? t : "";
    }

    private static void writeAccountState(JsonWriter jw, AccountState state) throws IOException {
        jw.beginObject();
        if (!state.localPinnedDialogs.isEmpty()) {
            jw.name("local_pinned_dialogs").beginArray();
            for (Long id : state.localPinnedDialogs) {
                jw.value(id.longValue());
            }
            jw.endArray();
        }
        if (state.localAllChatsIndex > 0) {
            jw.name("local_all_chats_index").value(state.localAllChatsIndex);
        }
        if (!state.deletedExcludedChats.isEmpty()) {
            jw.name("deleted_excluded_chats").beginArray();
            for (Map.Entry<Long, String> e : state.deletedExcludedChats.entrySet()) {
                jw.beginObject();
                jw.name("dialog_id").value(e.getKey().longValue());
                jw.name("title").value(e.getValue());
                jw.endObject();
            }
            jw.endArray();
        }
        if (!state.filterShadowBans.isEmpty()) {
            jw.name("filter_shadow_bans").beginArray();
            for (ShadowBanItem b : state.filterShadowBans) {
                jw.beginObject();
                jw.name("peer_id").value(b.peerId);
                if (!b.username.isEmpty()) jw.name("username").value(b.username);
                if (!b.displayName.isEmpty()) jw.name("display_name").value(b.displayName);
                jw.endObject();
            }
            jw.endArray();
        }
        if (!state.filterWhitelistedChats.isEmpty()) {
            jw.name("filter_whitelisted_chats").beginArray();
            for (ChatRefItem c : state.filterWhitelistedChats) {
                jw.beginObject();
                jw.name("dialog_id").value(c.dialogId);
                if (!c.title.isEmpty()) jw.name("title").value(c.title);
                jw.endObject();
            }
            jw.endArray();
        }
        if (!state.messageBookmarksJson.isEmpty()) {
            jw.name("message_bookmarks_json").value(state.messageBookmarksJson);
        }
        if (!state.specialContactsJson.isEmpty()) {
            jw.name("special_contacts_json").value(state.specialContactsJson);
        }
        if (!state.localPeerAliasesJson.isEmpty()) {
            jw.name("local_peer_aliases_json").value(state.localPeerAliasesJson);
        }
        if (!state.localHiddenMessagesJson.isEmpty()) {
            jw.name("local_hidden_messages_json").value(state.localHiddenMessagesJson);
        }
        jw.endObject();
    }

    private static AccountState parseAccountState(JsonElement el) {
        if (el == null || !el.isJsonObject()) return AccountState.empty();
        JsonObject obj = el.getAsJsonObject();

        List<Long> pins = new ArrayList<>();
        JsonElement pinsEl = obj.get("local_pinned_dialogs");
        if (pinsEl != null && pinsEl.isJsonArray()) {
            for (JsonElement item : pinsEl.getAsJsonArray()) {
                if (item != null && item.isJsonPrimitive() && item.getAsJsonPrimitive().isNumber()) {
                    try {
                        long id = item.getAsLong();
                        if (id != 0L) pins.add(id);
                    } catch (Throwable ignored) {}
                }
            }
        }

        int allIdx = getInt(obj, "local_all_chats_index", -1);

        LinkedHashMap<Long, String> excluded = new LinkedHashMap<>();
        JsonElement excEl = obj.get("deleted_excluded_chats");
        if (excEl != null && excEl.isJsonArray()) {
            for (JsonElement item : excEl.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) continue;
                JsonObject jo = item.getAsJsonObject();
                long did = getLong(jo, "dialog_id", 0L);
                if (did == 0L) continue;
                String title = getString(jo, "title", "");
                excluded.put(did, title.isEmpty() ? String.valueOf(did) : title);
            }
        }

        List<ShadowBanItem> bans = new ArrayList<>();
        JsonElement bansEl = obj.get("filter_shadow_bans");
        if (bansEl != null && bansEl.isJsonArray()) {
            for (JsonElement item : bansEl.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) continue;
                JsonObject jo = item.getAsJsonObject();
                long pid = Math.abs(getLong(jo, "peer_id", 0L));
                if (pid <= 0L) continue;
                bans.add(new ShadowBanItem(
                        pid,
                        getString(jo, "username", ""),
                        getString(jo, "display_name", "")));
            }
        }

        List<ChatRefItem> whitelist = new ArrayList<>();
        JsonElement wlEl = obj.get("filter_whitelisted_chats");
        if (wlEl != null && wlEl.isJsonArray()) {
            for (JsonElement item : wlEl.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) continue;
                JsonObject jo = item.getAsJsonObject();
                long did = getLong(jo, "dialog_id", 0L);
                if (did == 0L) continue;
                whitelist.add(new ChatRefItem(did, getString(jo, "title", "")));
            }
        }

        String messageBookmarksJson = getString(obj, "message_bookmarks_json", "");
        String specialContactsJson = getString(obj, "special_contacts_json", "");
        String localPeerAliasesJson = getString(obj, "local_peer_aliases_json", "");
        String localHiddenMessagesJson = getString(obj, "local_hidden_messages_json", "");

        return sanitizeAccountState(new AccountState(
                pins, allIdx, excluded, bans, whitelist,
                messageBookmarksJson, specialContactsJson, localPeerAliasesJson, localHiddenMessagesJson));
    }

    /**
     * Reads UTF-8 text from {@code in} up to {@code maxBytes}. Returns {@code null} if the
     * stream exceeds {@code maxBytes}.
     */
    public static String readUtf8StreamBounded(InputStream in, int maxBytes) throws IOException {
        if (in == null || maxBytes <= 0) return null;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) {
                return null;
            }
            baos.write(buf, 0, n);
        }
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    public static boolean isSafeZipEntryPath(String name) {
        if (name == null || name.isEmpty() || name.length() > 256) return false;
        if (name.startsWith("/") || name.startsWith("\\")) return false;
        if (name.contains("\\") || name.contains("..") || name.indexOf('\0') >= 0) return false;
        return true;
    }

    static String buildTargetMediaBasename(int targetAccount, long dialogId, int msgId, String sourceName) {
        String ext = VaultMediaStore.extractSafeExtension(sourceName);
        if (dialogId != 0L && msgId > 0) {
            return VaultMediaStore.sanitizeMediaBasename("acc" + targetAccount + "_" + dialogId + "_" + msgId + ext);
        }
        String safe = VaultMediaStore.sanitizeMediaBasename(sourceName);
        if (safe == null) return null;
        String stripped = safe.replaceFirst("^acc\\d+_", "");
        return VaultMediaStore.sanitizeMediaBasename("acc" + targetAccount + "_" + stripped);
    }

    private static boolean moveAtomically(File src, File dst) {
        if (src.renameTo(dst)) return true;
        if (dst.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
        }
        return src.renameTo(dst);
    }

    private static boolean copyFileAtomically(File src, File dst) {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".copy.tmp");
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[COPY_BUF_BYTES];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (Throwable ignored) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        if (moveAtomically(tmp, dst)) return true;
        //noinspection ResultOfMethodCallIgnored
        tmp.delete();
        return false;
    }

    private static boolean skipEntryBounded(InputStream in, long maxBytes) throws IOException {
        byte[] buf = new byte[8192];
        long skipped = 0L;
        int n;
        while ((n = in.read(buf)) != -1) {
            skipped += n;
            if (skipped > maxBytes) {
                return false;
            }
        }
        return true;
    }

    private static int readFully(InputStream in, byte[] dst) throws IOException {
        int off = 0;
        while (off < dst.length) {
            int n = in.read(dst, off, dst.length - off);
            if (n < 0) break;
            off += n;
        }
        return off;
    }

    private static void deleteDirRecursively(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    deleteDirRecursively(child);
                } else {
                    //noinspection ResultOfMethodCallIgnored
                    child.delete();
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    private static String stripUtf8Bom(String s) {
        return (!s.isEmpty() && s.charAt(0) == '\uFEFF') ? s.substring(1) : s;
    }

    private static String getString(JsonObject obj, String key, String def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsString();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int getInt(JsonObject obj, String key, int def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsInt();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static long getLong(JsonObject obj, String key, long def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsLong();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsBoolean();
        } catch (Throwable ignored) {
            return def;
        }
    }
}
