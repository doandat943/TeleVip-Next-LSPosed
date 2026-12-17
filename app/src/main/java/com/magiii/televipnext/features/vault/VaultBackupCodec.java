package com.magiii.televipnext.features.vault;

import com.magiii.televipnext.features.vault.VaultModels.AccountState;
import com.magiii.televipnext.features.vault.VaultModels.DeletedEntry;
import com.magiii.televipnext.features.vault.VaultModels.EditedRecord;
import com.magiii.televipnext.features.vault.VaultModels.SecretMediaEntry;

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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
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
    public static final String LEGACY_FORMAT_ID = "televip_vault";
    public static final int SCHEMA_VERSION = 1;
    public static final String ZIP_MANIFEST_ENTRY = "vault.json";
    public static final String ZIP_MEDIA_PREFIX = "media/";

    public static final int MAX_JSON_BYTES = 128 * 1024 * 1024;
    public static final int MAX_EXPORT_RAW_BYTES = 64 * 1024;
    private static final int COPY_BUF_BYTES = 16 * 1024;

    public static final class ExportResult {
        public final int deletedCount;
        public final int editedCount;
        public final int secretMediaCount;
        public final int mediaFilesPacked;
        public final int accountStateCount;

        public ExportResult(
                int deletedCount,
                int editedCount,
                int mediaFilesPacked,
                int accountStateCount) {
            this(deletedCount, editedCount, 0, mediaFilesPacked, accountStateCount);
        }

        public ExportResult(
                int deletedCount,
                int editedCount,
                int secretMediaCount,
                int mediaFilesPacked,
                int accountStateCount) {
            this.deletedCount = deletedCount;
            this.editedCount = editedCount;
            this.secretMediaCount = secretMediaCount;
            this.mediaFilesPacked = mediaFilesPacked;
            this.accountStateCount = accountStateCount;
        }
    }

    /**
     * Lightweight read-only inspection summary returned by {@link #inspectFromStream(InputStream)}
     * without extracting or modifying any media files on disk.
     */
    public static final class BackupSummary {
        public final boolean validFormat;
        public final boolean isSettingsBackup;
        public final boolean encrypted;
        public final boolean wrongPassword;
        public final long ownerUserId;
        public final String ownerLabel;
        public final long exportedAtMs;
        public final int deletedCount;
        public final int editedCount;
        public final int secretMediaCount;
        public final int accountStateCount;

        public BackupSummary(
                boolean validFormat,
                boolean isSettingsBackup,
                long ownerUserId,
                String ownerLabel,
                long exportedAtMs,
                int deletedCount,
                int editedCount,
                int accountStateCount) {
            this(validFormat, isSettingsBackup, false, false, ownerUserId, ownerLabel, exportedAtMs,
                    deletedCount, editedCount, 0, accountStateCount);
        }

        public BackupSummary(
                boolean validFormat,
                boolean isSettingsBackup,
                long ownerUserId,
                String ownerLabel,
                long exportedAtMs,
                int deletedCount,
                int editedCount,
                int secretMediaCount,
                int accountStateCount) {
            this(validFormat, isSettingsBackup, false, false, ownerUserId, ownerLabel, exportedAtMs,
                    deletedCount, editedCount, secretMediaCount, accountStateCount);
        }

        public BackupSummary(
                boolean validFormat,
                boolean isSettingsBackup,
                boolean encrypted,
                boolean wrongPassword,
                long ownerUserId,
                String ownerLabel,
                long exportedAtMs,
                int deletedCount,
                int editedCount,
                int secretMediaCount,
                int accountStateCount) {
            this.validFormat = validFormat;
            this.isSettingsBackup = isSettingsBackup;
            this.encrypted = encrypted;
            this.wrongPassword = wrongPassword;
            this.ownerUserId = Math.max(0L, ownerUserId);
            this.ownerLabel = ownerLabel != null ? ownerLabel : "";
            this.exportedAtMs = Math.max(0L, exportedAtMs);
            this.deletedCount = deletedCount;
            this.editedCount = editedCount;
            this.secretMediaCount = secretMediaCount;
            this.accountStateCount = accountStateCount;
        }

        public static BackupSummary invalid(boolean isSettingsBackup) {
            return new BackupSummary(false, isSettingsBackup, false, false, 0L, "", 0L, 0, 0, 0, 0);
        }

        public static BackupSummary encryptedLocked() {
            return new BackupSummary(false, false, true, false, 0L, "", 0L, 0, 0, 0, 0);
        }

        public static BackupSummary wrongPassword() {
            return new BackupSummary(false, false, true, true, 0L, "", 0L, 0, 0, 0, 0);
        }

        public BackupSummary withEncrypted(boolean enc) {
            if (this.encrypted == enc) return this;
            return new BackupSummary(validFormat, isSettingsBackup, enc, wrongPassword, ownerUserId, ownerLabel,
                    exportedAtMs, deletedCount, editedCount, secretMediaCount, accountStateCount);
        }

        public int totalEntries() {
            return deletedCount + editedCount + secretMediaCount + accountStateCount;
        }
    }

    public static final class ImportBundle {
        public final boolean validFormat;
        public final boolean wrongPassword;
        public final List<DeletedEntry> deletedEntries;
        public final List<EditedRecord> editedRecords;
        public final List<SecretMediaEntry> secretMediaEntries;
        public final int mediaRestoredCount;
        public final long ownerUserId;
        public final String ownerLabel;
        public final AccountState accountState;

        public ImportBundle(
                boolean validFormat,
                List<DeletedEntry> deletedEntries,
                List<EditedRecord> editedRecords,
                int mediaRestoredCount,
                long ownerUserId,
                String ownerLabel,
                AccountState accountState) {
            this(validFormat, false, deletedEntries, editedRecords, Collections.emptyList(),
                    mediaRestoredCount, ownerUserId, ownerLabel, accountState);
        }

        public ImportBundle(
                boolean validFormat,
                List<DeletedEntry> deletedEntries,
                List<EditedRecord> editedRecords,
                List<SecretMediaEntry> secretMediaEntries,
                int mediaRestoredCount,
                long ownerUserId,
                String ownerLabel,
                AccountState accountState) {
            this(validFormat, false, deletedEntries, editedRecords, secretMediaEntries,
                    mediaRestoredCount, ownerUserId, ownerLabel, accountState);
        }

        public ImportBundle(
                boolean validFormat,
                boolean wrongPassword,
                List<DeletedEntry> deletedEntries,
                List<EditedRecord> editedRecords,
                List<SecretMediaEntry> secretMediaEntries,
                int mediaRestoredCount,
                long ownerUserId,
                String ownerLabel,
                AccountState accountState) {
            this.validFormat = validFormat;
            this.wrongPassword = wrongPassword;
            this.deletedEntries = deletedEntries != null ? deletedEntries : Collections.emptyList();
            this.editedRecords = editedRecords != null ? editedRecords : Collections.emptyList();
            this.secretMediaEntries = secretMediaEntries != null ? secretMediaEntries : Collections.emptyList();
            this.mediaRestoredCount = mediaRestoredCount;
            this.ownerUserId = Math.max(0L, ownerUserId);
            this.ownerLabel = ownerLabel != null ? ownerLabel : "";
            this.accountState = accountState != null ? accountState : AccountState.empty();
        }

        public static ImportBundle invalid() {
            return new ImportBundle(false, false, Collections.emptyList(), Collections.emptyList(),
                    Collections.emptyList(), 0, 0L, "", AccountState.empty());
        }

        public static ImportBundle wrongPassword() {
            return new ImportBundle(false, true, Collections.emptyList(), Collections.emptyList(),
                    Collections.emptyList(), 0, 0L, "", AccountState.empty());
        }

        public int totalEntries() {
            return deletedEntries.size() + editedRecords.size() + secretMediaEntries.size() + accountState.totalItemCount();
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

    private static final int MOVE_KIND_DELETED = 0;
    private static final int MOVE_KIND_SECRET = 1;
    private static final int MOVE_KIND_EDITED = 2;

    private static final class PlannedMediaMove {
        final int kind;
        final int entryIndex;
        final String stagedKey;
        final File stagedFile;
        final File finalDst;

        PlannedMediaMove(int kind, int entryIndex, String stagedKey, File stagedFile, File finalDst) {
            this.kind = kind;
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
        final boolean wrongPassword;
        private final File stagingDir;
        private final List<PlannedMediaMove> plannedMoves;
        private boolean finalized;
        private boolean closed;

        StagedImport(ImportBundle bundle, File stagingDir, List<PlannedMediaMove> plannedMoves) {
            this(bundle, stagingDir, plannedMoves, false);
        }

        StagedImport(ImportBundle bundle, File stagingDir, List<PlannedMediaMove> plannedMoves, boolean wrongPassword) {
            this.bundle = bundle != null ? bundle : ImportBundle.invalid();
            this.wrongPassword = wrongPassword || this.bundle.wrongPassword;
            this.stagingDir = stagingDir;
            this.plannedMoves = plannedMoves != null ? plannedMoves : Collections.emptyList();
        }

        static StagedImport invalid(File stagingDir) {
            if (stagingDir != null) deleteDirRecursively(stagingDir);
            return new StagedImport(ImportBundle.invalid(), null, Collections.emptyList(), false);
        }

        static StagedImport wrongPassword(File stagingDir) {
            if (stagingDir != null) deleteDirRecursively(stagingDir);
            return new StagedImport(ImportBundle.wrongPassword(), null, Collections.emptyList(), true);
        }

        public boolean isValid() {
            return bundle.validFormat;
        }

        public ImportBundle finalizeAndReturnBundle() {
            if (!bundle.validFormat) {
                close();
                return wrongPassword ? ImportBundle.wrongPassword() : ImportBundle.invalid();
            }
            if (finalized) return bundle;
            finalized = true;
            try {
                if (plannedMoves.isEmpty()) {
                    return bundle;
                }
                List<DeletedEntry> updatedDeleted = new ArrayList<>(bundle.deletedEntries);
                List<SecretMediaEntry> updatedSecret = new ArrayList<>(bundle.secretMediaEntries);
                List<EditedRecord> updatedEdited = new ArrayList<>(bundle.editedRecords);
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
                    } else if (move.kind == MOVE_KIND_DELETED
                            && move.entryIndex >= 0 && move.entryIndex < updatedDeleted.size()) {
                        updatedDeleted.set(move.entryIndex, updatedDeleted.get(move.entryIndex).withMediaPath(""));
                    } else if (move.kind == MOVE_KIND_SECRET
                            && move.entryIndex >= 0 && move.entryIndex < updatedSecret.size()) {
                        updatedSecret.set(move.entryIndex, updatedSecret.get(move.entryIndex).withMediaPath(""));
                    } else if (move.kind == MOVE_KIND_EDITED
                            && move.entryIndex >= 0 && move.entryIndex < updatedEdited.size()) {
                        updatedEdited.set(move.entryIndex, updatedEdited.get(move.entryIndex).withOldMediaPath(""));
                    }
                }
                return new ImportBundle(
                        true,
                        updatedDeleted,
                        updatedEdited,
                        updatedSecret,
                        committedCount,
                        bundle.ownerUserId,
                        bundle.ownerLabel,
                        bundle.accountState);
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
        return VaultBackupJsonCodec.serializeToJson(
                deletedEntries, editedRecords, includeMediaRefs, accountState, ownerUserId, ownerLabel);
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
        return exportToZip(out, deletedEntries, editedRecords, Collections.emptyList(),
                includeMedia, accountState, ownerUserId, ownerLabel);
    }

    /**
     * Exports a password-encrypted Vault backup ({@code TVNV1\0} AES-256-GCM envelope wrapping a
     * standard Vault {@code .zip} bundle). Falls back to unencrypted {@link #exportToZip} when
     * {@code password} is null or empty.
     */
    public static ExportResult exportToEncryptedZip(
            OutputStream out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            List<SecretMediaEntry> secretMediaEntries,
            boolean includeMedia,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel,
            char[] password) throws IOException {
        if (password == null || password.length == 0) {
            return exportToZip(
                    out, deletedEntries, editedRecords, secretMediaEntries,
                    includeMedia, accountState, ownerUserId, ownerLabel);
        }
        try (OutputStream encOut = VaultBackupCrypto.wrapEncryptingStream(out, password)) {
            return exportToZip(
                    encOut, deletedEntries, editedRecords, secretMediaEntries,
                    includeMedia, accountState, ownerUserId, ownerLabel);
        }
    }

    public static ExportResult exportToZip(
            OutputStream out,
            List<DeletedEntry> deletedEntries,
            List<EditedRecord> editedRecords,
            List<SecretMediaEntry> secretMediaEntries,
            boolean includeMedia,
            AccountState accountState,
            long ownerUserId,
            String ownerLabel) throws IOException {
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
                if (r == null || r.dialogId == 0L || r.msgId <= 0) continue;
                if (r.oldText.isEmpty() && r.currentText.isEmpty()
                        && r.oldMediaSummary.isEmpty() && r.newMediaSummary.isEmpty() && r.oldMediaPath.isEmpty()) {
                    continue;
                }
                safeEdit.add(r);
            }
        }
        List<SecretMediaEntry> safeSecret = new ArrayList<>();
        if (secretMediaEntries != null) {
            for (SecretMediaEntry s : secretMediaEntries) {
                if (s != null && s.dialogId != 0L && s.msgId > 0) safeSecret.add(s);
            }
        }
        AccountState safeState = VaultBackupJsonCodec.sanitizeAccountState(accountState);

        int packedMedia = 0;
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            ZipEntry manifestEntry = new ZipEntry(ZIP_MANIFEST_ENTRY);
            zos.putNextEntry(manifestEntry);
            // Stream manifest JSON directly into the ZIP entry to avoid DOM + String + byte[] heap spikes
            BufferedWriter bw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), COPY_BUF_BYTES);
            VaultBackupJsonCodec.writeManifestJson(
                    bw, safeDel, safeEdit, safeSecret, includeMedia, safeState, ownerUserId, ownerLabel);
            bw.write('\n');
            bw.flush();
            zos.closeEntry();

            if (includeMedia) {
                Set<String> packedNames = new HashSet<>();
                byte[] buf = new byte[COPY_BUF_BYTES];

                for (DeletedEntry e : safeDel) {
                    if (e != null && packMediaFileEntry(zos, e.mediaPath, packedNames, buf)) {
                        packedMedia++;
                    }
                }
                for (EditedRecord r : safeEdit) {
                    if (r != null && packMediaFileEntry(zos, r.oldMediaPath, packedNames, buf)) {
                        packedMedia++;
                    }
                }
                for (SecretMediaEntry s : safeSecret) {
                    if (s != null && packMediaFileEntry(zos, s.mediaPath, packedNames, buf)) {
                        packedMedia++;
                    }
                }
            }
            zos.finish();
        }

        return new ExportResult(safeDel.size(), safeEdit.size(), safeSecret.size(), packedMedia, safeState.totalItemCount());
    }

    private static boolean packMediaFileEntry(
            ZipOutputStream zos,
            String path,
            Set<String> packedNames,
            byte[] buf) throws IOException {
        if (path == null || path.isEmpty()) return false;
        File mf = new File(path);
        if (!mf.isFile() || mf.length() <= 0L) return false;
        String safeName = VaultMediaStore.sanitizeMediaBasename(mf.getName());
        if (safeName == null || !packedNames.add(safeName)) return false;

        ZipEntry mediaEntry = new ZipEntry(ZIP_MEDIA_PREFIX + safeName);
        zos.putNextEntry(mediaEntry);
        try (InputStream fis = new FileInputStream(mf)) {
            int n;
            while ((n = fis.read(buf)) != -1) {
                zos.write(buf, 0, n);
            }
        }
        zos.closeEntry();
        return true;
    }

    // =========================================================================
    // INSPECT & IMPORT (AUTO-DETECTS .ZIP AND .JSON)
    // =========================================================================

    /**
     * Inspects a Vault {@code .zip} or {@code .json} stream without writing any media files to disk,
     * allowing UI layers to validate format and warn on Telegram account mismatch before importing.
     */
    public static BackupSummary inspectFromStream(InputStream in) throws IOException {
        return inspectFromStream(in, null, null);
    }

    public static BackupSummary inspectFromStream(InputStream in, char[] password) throws IOException {
        return inspectFromStream(in, password, null);
    }

    public static BackupSummary inspectFromStream(InputStream in, char[] password, File tempDir) throws IOException {
        if (in == null) return BackupSummary.invalid(false);
        BufferedInputStream bis = new BufferedInputStream(in, 8192);
        bis.mark(16);
        byte[] magicProbe = new byte[VaultBackupCrypto.MAGIC.length];
        int magicRead = readFully(bis, magicProbe);
        bis.reset();

        if (VaultBackupCrypto.hasEncryptedMagic(magicProbe, magicRead)) {
            if (password == null || password.length == 0) {
                return BackupSummary.encryptedLocked();
            }
            File decFile = null;
            try {
                decFile = VaultBackupCrypto.decryptToTempFile(bis, password, tempDir);
                try (BufferedInputStream decBis = new BufferedInputStream(new FileInputStream(decFile), 8192)) {
                    return inspectPlaintextStream(decBis).withEncrypted(true);
                }
            } catch (VaultBackupCrypto.DecryptionFailedException e) {
                return BackupSummary.wrongPassword();
            } finally {
                deleteTempFileQuietly(decFile);
            }
        }
        return inspectPlaintextStream(bis);
    }

    private static BackupSummary inspectPlaintextStream(BufferedInputStream bis) throws IOException {
        bis.mark(8);
        byte[] header = new byte[4];
        int read = readFully(bis, header);
        bis.reset();

        String manifestJson = null;
        if (read >= 4
                && (header[0] & 0xFF) == 0x50
                && (header[1] & 0xFF) == 0x4B
                && (header[2] & 0xFF) == 0x03
                && (header[3] & 0xFF) == 0x04) {
            try (ZipInputStream zis = new ZipInputStream(bis)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (!entry.isDirectory()
                            && isSafeZipEntryPath(entry.getName())
                            && ZIP_MANIFEST_ENTRY.equals(entry.getName())) {
                        manifestJson = readUtf8StreamBounded(zis, MAX_JSON_BYTES);
                        if (manifestJson == null) {
                            return BackupSummary.invalid(false);
                        }
                        break;
                    }
                    drainZipEntry(zis);
                    zis.closeEntry();
                }
            } catch (Throwable ignored) {
                return BackupSummary.invalid(false);
            }
        } else {
            manifestJson = readUtf8StreamBounded(bis, MAX_JSON_BYTES);
        }

        return VaultBackupJsonCodec.inspectManifestJson(manifestJson);
    }

    /**
     * Imports a Vault backup from {@code in}, automatically detecting encrypted envelopes ({@code TVNV1\0}),
     * {@code .zip} bundles ({@code PK\x03\x04}), or plain UTF-8 {@code .json}.
     * When {@code mediaDir} is non-null, any referenced {@code media/<file>} entries in a ZIP bundle
     * are safely restored inside {@code mediaDir} and linked onto the imported rows.
     */
    public static ImportBundle importFromStream(
            InputStream in,
            int targetAccount,
            File mediaDir) throws IOException {
        return importFromStream(in, targetAccount, mediaDir, null);
    }

    public static ImportBundle importFromStream(
            InputStream in,
            int targetAccount,
            File mediaDir,
            char[] password) throws IOException {
        try (StagedImport staged = stageFromStream(in, targetAccount, mediaDir, password)) {
            if (!staged.isValid()) {
                return staged.wrongPassword ? ImportBundle.wrongPassword() : ImportBundle.invalid();
            }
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
        return importFromStreamWithCommit(in, targetAccount, mediaDir, null, committer);
    }

    public static ImportBundle importFromStreamWithCommit(
            InputStream in,
            int targetAccount,
            File mediaDir,
            char[] password,
            ImportCommitter committer) throws IOException {
        try (StagedImport staged = stageFromStream(in, targetAccount, mediaDir, password)) {
            if (!staged.isValid()) {
                return staged.wrongPassword ? ImportBundle.wrongPassword() : ImportBundle.invalid();
            }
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
        return stageFromStream(in, targetAccount, mediaDir, null);
    }

    public static StagedImport stageFromStream(
            InputStream in,
            int targetAccount,
            File mediaDir,
            char[] password) throws IOException {
        if (in == null) return StagedImport.invalid(null);
        BufferedInputStream bis = new BufferedInputStream(in, 8192);
        bis.mark(16);
        byte[] magicProbe = new byte[VaultBackupCrypto.MAGIC.length];
        int magicRead = readFully(bis, magicProbe);
        bis.reset();

        if (VaultBackupCrypto.hasEncryptedMagic(magicProbe, magicRead)) {
            if (password == null || password.length == 0) {
                return StagedImport.wrongPassword(null);
            }
            File decFile = null;
            try {
                decFile = VaultBackupCrypto.decryptToTempFile(bis, password, mediaDir);
                try (BufferedInputStream decBis = new BufferedInputStream(new FileInputStream(decFile), 8192)) {
                    return stagePlaintextStream(decBis, targetAccount, mediaDir);
                }
            } catch (VaultBackupCrypto.DecryptionFailedException e) {
                return StagedImport.wrongPassword(null);
            } finally {
                deleteTempFileQuietly(decFile);
            }
        }

        return stagePlaintextStream(bis, targetAccount, mediaDir);
    }

    private static StagedImport stagePlaintextStream(
            BufferedInputStream bis,
            int targetAccount,
            File mediaDir) throws IOException {
        bis.mark(8);
        byte[] header = new byte[4];
        int read = readFully(bis, header);
        bis.reset();

        if (read >= 4
                && (header[0] & 0xFF) == 0x50
                && (header[1] & 0xFF) == 0x4B
                && (header[2] & 0xFF) == 0x03
                && (header[3] & 0xFF) == 0x04) {
            return stageFromZipStream(bis, targetAccount, mediaDir);
        }

        String json = readUtf8StreamBounded(bis, MAX_JSON_BYTES);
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
            File mediaDir) {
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

        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                String name = entry.getName();
                if (!isSafeZipEntryPath(name)) {
                    return StagedImport.invalid(stagingDir);
                }
                if (ZIP_MANIFEST_ENTRY.equals(name)) {
                    manifestJson = readUtf8StreamBounded(zis, MAX_JSON_BYTES);
                    if (manifestJson == null) {
                        return StagedImport.invalid(stagingDir);
                    }
                } else if (stagingDir != null && name.startsWith(ZIP_MEDIA_PREFIX)) {
                    String baseName = name.substring(ZIP_MEDIA_PREFIX.length());
                    String safeName = VaultMediaStore.sanitizeMediaBasename(baseName);
                    if (safeName != null && !stagedMedia.containsKey(safeName)) {
                        File staged = VaultMediaStore.restoreStreamToDir(stagingDir, safeName, zis);
                        if (staged == null) {
                            return StagedImport.invalid(stagingDir);
                        }
                        stagedMedia.put(safeName, staged);
                    } else {
                        drainZipEntry(zis);
                    }
                } else {
                    drainZipEntry(zis);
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
            List<DeletedEntry> strippedDel = new ArrayList<>(parsed.deletedEntries.size());
            for (DeletedEntry e : parsed.deletedEntries) {
                strippedDel.add(e.mediaPath.isEmpty() ? e : e.withMediaPath(""));
            }
            List<EditedRecord> strippedEdit = new ArrayList<>(parsed.editedRecords.size());
            for (EditedRecord r : parsed.editedRecords) {
                strippedEdit.add(r.oldMediaPath.isEmpty() ? r : r.withOldMediaPath(""));
            }
            List<SecretMediaEntry> strippedSec = new ArrayList<>(parsed.secretMediaEntries.size());
            for (SecretMediaEntry s : parsed.secretMediaEntries) {
                strippedSec.add(s.mediaPath.isEmpty() ? s : s.withMediaPath(""));
            }
            ImportBundle noMedia = new ImportBundle(
                    true,
                    strippedDel,
                    strippedEdit,
                    strippedSec,
                    0,
                    parsed.ownerUserId,
                    parsed.ownerLabel,
                    parsed.accountState);
            return new StagedImport(noMedia, null, Collections.emptyList());
        }

        // Plan final media paths namespaced strictly to targetAccount without touching mediaDir yet
        List<DeletedEntry> plannedDeleted = new ArrayList<>(parsed.deletedEntries.size());
        List<SecretMediaEntry> plannedSecret = new ArrayList<>(parsed.secretMediaEntries.size());
        List<EditedRecord> plannedEdited = new ArrayList<>(parsed.editedRecords.size());
        List<PlannedMediaMove> plannedMoves = new ArrayList<>();
        int plannedCount = 0;

        for (DeletedEntry e : parsed.deletedEntries) {
            if (e.mediaPath.isEmpty()) {
                plannedDeleted.add(e);
                continue;
            }
            File stagedFile = new File(e.mediaPath);
            String targetName = stagedFile.isFile()
                    ? buildTargetMediaBasename(targetAccount, e.dialogId, e.msgId, stagedFile.getName()) : null;
            if (targetName == null) {
                plannedDeleted.add(e.withMediaPath(""));
                continue;
            }
            File finalDst = new File(mediaDir, targetName);
            int idx = plannedDeleted.size();
            plannedDeleted.add(e.withMediaPath(finalDst.getAbsolutePath()));
            plannedMoves.add(new PlannedMediaMove(MOVE_KIND_DELETED, idx, e.mediaPath, stagedFile, finalDst));
            plannedCount++;
        }

        for (SecretMediaEntry s : parsed.secretMediaEntries) {
            if (s.mediaPath.isEmpty()) {
                plannedSecret.add(s);
                continue;
            }
            File stagedFile = new File(s.mediaPath);
            String targetName = stagedFile.isFile()
                    ? buildTargetSecretMediaBasename(targetAccount, s.dialogId, s.msgId, stagedFile.getName()) : null;
            if (targetName == null) {
                plannedSecret.add(s.withMediaPath(""));
                continue;
            }
            File finalDst = new File(mediaDir, targetName);
            int idx = plannedSecret.size();
            plannedSecret.add(s.withMediaPath(finalDst.getAbsolutePath()));
            plannedMoves.add(new PlannedMediaMove(MOVE_KIND_SECRET, idx, s.mediaPath, stagedFile, finalDst));
            plannedCount++;
        }

        for (EditedRecord r : parsed.editedRecords) {
            if (r.oldMediaPath.isEmpty()) {
                plannedEdited.add(r);
                continue;
            }
            File stagedFile = new File(r.oldMediaPath);
            String targetName = stagedFile.isFile()
                    ? buildTargetEditMediaBasename(targetAccount, r.dialogId, r.msgId, r.version, stagedFile.getName())
                    : null;
            if (targetName == null) {
                plannedEdited.add(r.withOldMediaPath(""));
                continue;
            }
            File finalDst = new File(mediaDir, targetName);
            int idx = plannedEdited.size();
            plannedEdited.add(r.withOldMediaPath(finalDst.getAbsolutePath()));
            plannedMoves.add(new PlannedMediaMove(MOVE_KIND_EDITED, idx, r.oldMediaPath, stagedFile, finalDst));
            plannedCount++;
        }

        ImportBundle plannedBundle = new ImportBundle(
                true,
                plannedDeleted,
                plannedEdited,
                plannedSecret,
                plannedCount,
                parsed.ownerUserId,
                parsed.ownerLabel,
                parsed.accountState);
        return new StagedImport(plannedBundle, stagingDir, plannedMoves);
    }

    /**
     * Parses a canonical {@code televipnext_vault} JSON payload.
     */
    public static ImportBundle parseFromJson(
            String json,
            int targetAccount,
            Map<String, File> extractedMediaByBasename) {
        return VaultBackupJsonCodec.parseFromJson(json, targetAccount, extractedMediaByBasename);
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

    static String buildTargetSecretMediaBasename(int targetAccount, long dialogId, int msgId, String sourceName) {
        String ext = VaultMediaStore.extractSafeExtension(sourceName);
        return VaultMediaStore.sanitizeMediaBasename("acc" + targetAccount + "_secret_" + dialogId + "_" + msgId + ext);
    }

    static String buildTargetEditMediaBasename(
            int targetAccount, long dialogId, int msgId, int version, String sourceName) {
        String ext = VaultMediaStore.extractSafeExtension(sourceName);
        return VaultMediaStore.sanitizeMediaBasename(
                "acc" + targetAccount + "_edit_" + dialogId + "_" + msgId + "_v" + Math.max(1, version) + ext);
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

    private static void drainZipEntry(InputStream in) throws IOException {
        byte[] buf = new byte[8192];
        while (in.read(buf) != -1) {
            // consume entry stream cleanly
        }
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

    private static void deleteTempFileQuietly(File file) {
        if (file == null) return;
        try {
            if (file.exists() && !file.delete()) {
                file.deleteOnExit();
            }
        } catch (Throwable ignored) {}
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
}
