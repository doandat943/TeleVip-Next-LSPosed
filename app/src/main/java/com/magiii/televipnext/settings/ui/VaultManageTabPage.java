package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.config.VaultAccountStateBridge;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.messages.DeletedMessagesConfig;
import com.magiii.televipnext.features.notes.ChatNotesHooks;
import com.magiii.televipnext.features.notes.ChatNotesProfileHook;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.settings.ui.FilterKeywordChips.WrapChipGroup;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.utils.DownloadsFileWriter;
import com.magiii.televipnext.vault.VaultBackupCodec;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultMediaStore;
import com.magiii.televipnext.vault.VaultModels;
import com.magiii.televipnext.vault.VaultPaths;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manage tab page for {@link VaultSheet}: storage overview, portable {@code .zip}/{@code .json}
 * export and import, TTL auto-cleanup with prune confirmation, and Danger Zone clear controls.
 */
final class VaultManageTabPage {

    private static final int MAX_EXPORT_RECORDS = 10000;

    private VaultManageTabPage() {}

    static void build(
            final Activity activity,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int account,
            final Handler mainHandler,
            final AtomicBoolean dismissed,
            final TextView toastView,
            final Runnable[] hideToastHolder,
            final LinearLayout parent,
            final Runnable[] reloadHolder,
            final Runnable onVaultMutated) {

        final boolean[] includeDeleted = {true};
        final boolean[] includeEdited = {true};
        final boolean[] includeMedia = {true};
        final boolean[] includeAccountState = {true};
        final boolean[] includeChatNotes = {true};
        final AtomicBoolean ioBusy = new AtomicBoolean(false);

        // 1. Storage Overview Card
        LinearLayout storageCard = UiSheetComponents.createCard(activity, p);
        LinearLayout statsWrap = new LinearLayout(activity);
        statsWrap.setOrientation(LinearLayout.VERTICAL);
        statsWrap.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10));
        statsWrap.addView(
                VaultSheet.createSectionCaption(activity, p, mediumTf, rtl, Translator.get(Keys.VaultSectionStorage)),
                UiSheetComponents.matchWrap());

        final TextView delStatVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultTabDeleted), "0");
        final TextView editStatVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultTabEdited), "0");
        final TextView notesStatVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.PrivateChatNotes), "0");
        final TextView accStateStatVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultAccountState), "0");
        final TextView dbSizeVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultStorageDb), "0 KB");
        final TextView mediaSizeVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultStorageMedia), "0 KB");
        final TextView totalSizeVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultStorageTotal), "0 KB");
        totalSizeVal.setTextColor(p.tokens.accentText);
        storageCard.addView(statsWrap, UiSheetComponents.matchWrap());
        UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, storageCard,
                Translator.get(Keys.VaultUnlimitedStorage),
                Translator.get(Keys.VaultUnlimitedStorageDesc),
                VaultMediaStore::isUnlimitedStorageEnabled,
                VaultMediaStore::setUnlimitedStorageEnabled,
                null,
                true);
        parent.addView(storageCard, UiSheetComponents.matchWrap());

        // 2. Backup & Restore Card (.zip + .json)
        LinearLayout backupCard = UiSheetComponents.createCard(activity, p);

        TextView backupHeader = VaultSheet.createSectionCaption(
                activity, p, mediumTf, rtl, Translator.get(Keys.VaultSectionBackup));
        backupHeader.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 6));
        backupCard.addView(backupHeader, UiSheetComponents.matchWrap());

        final UiDesign.PillSwitchView[] mediaSwitchHolder = new UiDesign.PillSwitchView[1];
        final Runnable syncMediaRow = () -> {
            UiDesign.PillSwitchView mediaSw = mediaSwitchHolder[0];
            if (mediaSw == null) return;
            boolean enabled = includeDeleted[0];
            mediaSw.setEnabled(enabled);
            mediaSw.setClickable(enabled);
            if (mediaSw.getParent() instanceof View) {
                View row = (View) mediaSw.getParent();
                row.setEnabled(enabled);
                row.setClickable(enabled);
                row.setAlpha(enabled ? 1f : 0.45f);
            }
        };

        UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, backupCard,
                Translator.get(Keys.VaultIncludeDeleted), null,
                () -> includeDeleted[0],
                v -> includeDeleted[0] = v,
                syncMediaRow,
                false);
        UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, backupCard,
                Translator.get(Keys.VaultIncludeEdited), null,
                () -> includeEdited[0],
                v -> includeEdited[0] = v,
                null,
                true);
        mediaSwitchHolder[0] = UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, backupCard,
                Translator.get(Keys.VaultIncludeMedia),
                Translator.get(Keys.VaultIncludeMediaDesc),
                () -> includeMedia[0],
                v -> {
                    if (includeDeleted[0]) includeMedia[0] = v;
                },
                null,
                true);
        UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, backupCard,
                Translator.get(Keys.VaultIncludeAccountState),
                Translator.get(Keys.VaultIncludeAccountStateDesc),
                () -> includeAccountState[0],
                v -> includeAccountState[0] = v,
                null,
                true);
        UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, backupCard,
                Translator.get(Keys.VaultIncludeChatNotes),
                Translator.get(Keys.VaultIncludeChatNotesDesc),
                () -> includeChatNotes[0],
                v -> includeChatNotes[0] = v,
                null,
                true);
        syncMediaRow.run();

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        btnRow.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14));

        TextView exportBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.VaultExportBtn), UiSheetComponents.BUTTON_PRIMARY);
        exportBtn.setTextColor(p.tokens.onAccentText);
        TextView importBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.VaultImportBtn), UiSheetComponents.BUTTON_SECONDARY);

        LinearLayout.LayoutParams exLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        exLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        btnRow.addView(exportBtn, exLp);
        btnRow.addView(importBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        backupCard.addView(btnRow, UiSheetComponents.matchWrap());
        parent.addView(backupCard, UiSheetComponents.topMarginLp(activity, 12));

        // 3. Auto-Cleanup TTL Card
        LinearLayout ttlCard = UiSheetComponents.createCard(activity, p);
        ttlCard.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14));
        ttlCard.addView(
                VaultSheet.createSectionCaption(activity, p, mediumTf, rtl, Translator.get(Keys.DeletedAutoCleanup)),
                UiSheetComponents.matchWrap());

        final WrapChipGroup ttlGroup = new WrapChipGroup(activity, 8f, 8f, rtl);
        LinearLayout.LayoutParams tgLp = UiSheetComponents.matchWrap();
        tgLp.topMargin = UiSheetComponents.dp(activity, 10);
        ttlCard.addView(ttlGroup, tgLp);

        final Runnable[] renderTtl = new Runnable[1];
        renderTtl[0] = () -> {
            final int curTtl = DeletedMessagesConfig.getTtlDays();
            ttlGroup.removeAllViews();
            for (final int days : DeletedMessagesConfig.TTL_PRESET_DAYS) {
                final String lbl = days <= 0
                        ? Translator.get(Keys.DeletedTtlNever)
                        : String.format(Locale.getDefault(), Translator.get(Keys.DeletedTtlDays), days);
                TextView chip = VaultSheet.createSelectableChip(activity, p, mediumTf, lbl, curTtl == days);
                chip.setOnClickListener(v -> {
                    if (curTtl == days) return;
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    Runnable commitTtl = () -> {
                        DeletedMessagesConfig.setTtlDays(days);
                        renderTtl[0].run();
                        if (days > 0) {
                            MessageStorage.getStorage().post(() -> {
                                VaultDatabase db = VaultDatabase.getInstance();
                                if (db != null) db.pruneExpired(days);
                                mainHandler.post(() -> {
                                    if (!dismissed.get() && !activity.isFinishing()) {
                                        onVaultMutated.run();
                                    }
                                });
                            });
                        }
                    };
                    boolean shortensWindow = days > 0 && (curTtl <= 0 || days < curTtl);
                    if (shortensWindow) {
                        new UiDialog.Builder(activity)
                                .setTitle(Translator.get(Keys.DeletedAutoCleanup))
                                .setMessage(Translator.get(Keys.DeletedAutoCleanup) + ": " + lbl)
                                .setPositiveButton(Translator.get(Keys.SettingsBackupApplyBtn), commitTtl)
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .show();
                    } else {
                        commitTtl.run();
                    }
                });
                ttlGroup.addView(chip, UiSheetComponents.wrapWrap());
            }
        };
        renderTtl[0].run();
        parent.addView(ttlCard, UiSheetComponents.topMarginLp(activity, 12));

        // 4. Danger Zone Card
        LinearLayout dangerCard = UiSheetComponents.createCard(activity, p);
        int dangerFg = p.tokens.dangerRed;

        TextView clearDelRow = UiSheetComponents.addActionRow(
                activity, p, mediumTf, rtl, dangerCard,
                Translator.get(Keys.ClearDeletedMessages), p.textPrimary, false, () -> {
                    if (ioBusy.get()) return;
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.ClearDeletedMessages))
                            .setMessage(Translator.get(Keys.ClearDeletedConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                if (ioBusy.get()) return;
                                MessageStorage.clearAllDeletedMessages(
                                        MessagesStorage.getInstance(account), count -> {
                                            if (dismissed.get()) return;
                                            String msg = count > 0
                                                    ? String.format(Locale.getDefault(),
                                                    Translator.get(Keys.ClearedDeletedCount), count)
                                                    : Translator.get(Keys.NoDeletedMessages);
                                            UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
                                            onVaultMutated.run();
                                        });
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
        clearDelRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));

        TextView clearEditedRow = UiSheetComponents.addActionRow(
                activity, p, mediumTf, rtl, dangerCard,
                Translator.get(Keys.VaultClearEdited), p.textPrimary, true, () -> {
                    if (ioBusy.get()) return;
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.VaultClearEdited))
                            .setMessage(Translator.get(Keys.VaultClearEditedConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                if (ioBusy.get()) return;
                                MessageStorage.getStorage().post(() -> {
                                    VaultDatabase db = VaultDatabase.getInstance();
                                    int removed = db != null ? db.clearEditedForAccount(account) : 0;
                                    mainHandler.post(() -> {
                                        if (dismissed.get()) return;
                                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                                String.format(Locale.getDefault(),
                                                        Translator.get(Keys.VaultClearedCount), removed));
                                        onVaultMutated.run();
                                    });
                                });
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
        clearEditedRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));

        TextView clearAllRow = UiSheetComponents.addActionRow(
                activity, p, mediumTf, rtl, dangerCard,
                Translator.get(Keys.VaultClearAll), dangerFg, true, () -> {
                    if (ioBusy.get()) return;
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.VaultClearAll))
                            .setMessage(Translator.get(Keys.VaultClearAllConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                if (ioBusy.get()) return;
                                MessageStorage.getStorage().post(() -> {
                                    VaultDatabase db = VaultDatabase.getInstance();
                                    int removed = db != null ? db.clearAllForAccount(account) : 0;
                                    mainHandler.post(() -> {
                                        if (dismissed.get()) return;
                                        UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                                String.format(Locale.getDefault(),
                                                        Translator.get(Keys.VaultClearedCount), removed));
                                        onVaultMutated.run();
                                    });
                                });
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
        clearAllRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));
        parent.addView(dangerCard, UiSheetComponents.topMarginLp(activity, 12));

        // Reload stats helper
        final Runnable reload = () -> MessageStorage.getStorage().post(() -> {
            VaultDatabase db = VaultDatabase.getInstance();
            final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(account);
            final VaultModels.VaultStats st = db != null
                    ? db.getStats(account, concealed)
                    : new VaultModels.VaultStats(0, 0, 0, 0, 0, 0L, 0L);
            final VaultModels.AccountState accState = VaultAccountStateBridge.captureForAccount(account);
            mainHandler.post(() -> {
                if (dismissed.get() || activity.isFinishing()) return;
                delStatVal.setText(String.valueOf(st.deletedCount));
                String editSummary = st.editedVersionCount > 0
                        ? (st.editedMessageCount + " ("
                        + String.format(Locale.getDefault(), Translator.get(Keys.VaultEditCountBadge), st.editedVersionCount)
                        + ")")
                        : String.valueOf(st.editedMessageCount);
                editStatVal.setText(editSummary);
                notesStatVal.setText(String.valueOf(st.notesCount));
                accStateStatVal.setText(String.valueOf(accState.totalItemCount()));
                dbSizeVal.setText(VaultSheet.formatSize(st.dbBytes));
                mediaSizeVal.setText(VaultSheet.formatSize(st.mediaBytes));
                totalSizeVal.setText(VaultSheet.formatSize(st.totalBytes()));
            });
        });
        reloadHolder[0] = reload;

        final Runnable syncIoButtons = () -> {
            boolean busy = ioBusy.get();
            exportBtn.setEnabled(!busy);
            importBtn.setEnabled(!busy);
            exportBtn.setAlpha(busy ? 0.55f : 1f);
            importBtn.setAlpha(busy ? 0.55f : 1f);
        };

        // Wire Export Vault (.zip)
        exportBtn.setOnClickListener(v -> {
            final boolean incDel = includeDeleted[0];
            final boolean incEdit = includeEdited[0];
            final boolean incMedia = includeMedia[0] && incDel;
            final boolean incAccState = includeAccountState[0];
            final boolean incNotes = includeChatNotes[0];
            if (!incDel && !incEdit && !incAccState && !incNotes) {
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, Translator.get(Keys.VaultExportEmpty));
                return;
            }
            if (!ioBusy.compareAndSet(false, true)) return;
            syncIoButtons.run();
            MessageStorage.getStorage().post(() -> {
                try {
                    VaultDatabase db = VaultDatabase.getInstance();
                    Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(account);
                    int exportLimit = VaultMediaStore.isUnlimitedStorageEnabled()
                            ? Integer.MAX_VALUE : MAX_EXPORT_RECORDS;
                    List<VaultModels.DeletedEntry> deletedList = (db != null && incDel)
                            ? db.listDeletedEntriesWithRawData(account, 0L, exportLimit, concealed)
                            : Collections.emptyList();
                    List<VaultModels.EditedRecord> editedList = (db != null && incEdit)
                            ? db.listAllEditRecords(account, 0L, exportLimit, concealed)
                            : Collections.emptyList();
                    List<VaultModels.ChatNote> notesList = (db != null && incNotes)
                            ? db.listNotes(account, false, null, concealed)
                            : Collections.emptyList();
                    VaultModels.AccountState accState = incAccState
                            ? VaultAccountStateBridge.captureForAccount(account)
                            : VaultModels.AccountState.empty();

                    if (deletedList.isEmpty() && editedList.isEmpty() && accState.isEmpty() && notesList.isEmpty()) {
                        mainHandler.post(() -> {
                            ioBusy.set(false);
                            syncIoButtons.run();
                            if (!dismissed.get()) {
                                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                        Translator.get(Keys.VaultExportEmpty));
                            }
                        });
                        return;
                    }

                    VaultAccountStateBridge.OwnerInfo owner = VaultAccountStateBridge.resolveOwnerInfo(account);
                    String fileName = "TeleVipNext_Vault_"
                            + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".zip";
                    ExportWriteOutcome outcome = writeVaultZipToDownloads(
                            activity, fileName, deletedList, editedList, incMedia,
                            accState, owner.userId, owner.displayLabel, notesList);

                    mainHandler.post(() -> {
                        ioBusy.set(false);
                        syncIoButtons.run();
                        if (dismissed.get()) return;
                        if (outcome != null && outcome.savedTarget != null) {
                            StringBuilder sb = new StringBuilder();
                            sb.append(String.format(Locale.getDefault(),
                                    Translator.get(Keys.VaultExportSuccess),
                                    outcome.result.deletedCount,
                                    outcome.result.editedCount,
                                    outcome.savedTarget));
                            if (outcome.result.accountStateCount > 0) {
                                sb.append(" \u00B7 ").append(String.format(Locale.getDefault(),
                                        Translator.get(Keys.VaultAccountStateCount),
                                        outcome.result.accountStateCount));
                            }
                            if (outcome.result.chatNotesCount > 0) {
                                sb.append(" \u00B7 ").append(String.format(Locale.getDefault(),
                                        Translator.get(Keys.ChatNotesCountFormat),
                                        outcome.result.chatNotesCount));
                            }
                            UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, sb.toString());
                        } else {
                            UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                    Translator.get(Keys.DeletedExportFailed));
                        }
                    });
                } catch (Throwable t) {
                    Logger.e(t);
                    mainHandler.post(() -> {
                        ioBusy.set(false);
                        syncIoButtons.run();
                        if (!dismissed.get()) {
                            UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                    Translator.get(Keys.DeletedExportFailed));
                        }
                    });
                }
            });
        });

        // Wire Import Vault (.zip or .json via shared UiFilePicker)
        importBtn.setOnClickListener(v -> {
            if (ioBusy.get()) return;
            UiFilePicker.openDocument(
                    activity,
                    "*/*",
                    null,
                    uri -> {
                        if (!ioBusy.compareAndSet(false, true)) return;
                        syncIoButtons.run();
                        importVaultFromUri(
                                activity, uri, account, mainHandler, dismissed,
                                toastView, hideToastHolder, () -> {
                                    ioBusy.set(false);
                                    syncIoButtons.run();
                                }, onVaultMutated);
                    });
        });

        reload.run();
    }

    private static TextView addStatRow(
            Activity activity,
            LinearLayout card,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String label,
            String initialValue) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
        rLp.topMargin = UiSheetComponents.dp(activity, 8);

        TextView lblTv = new TextView(activity);
        lblTv.setText(label);
        lblTv.setTextColor(p.textSecondary);
        lblTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        lblTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lblTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lblLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        row.addView(lblTv, lblLp);

        TextView valTv = new TextView(activity);
        valTv.setText(initialValue);
        valTv.setTextColor(p.textPrimary);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        valTv.setTypeface(mediumTf);
        row.addView(valTv, UiSheetComponents.wrapWrap());

        card.addView(row, rLp);
        return valTv;
    }

    private static final class ExportWriteOutcome {
        final String savedTarget;
        final VaultBackupCodec.ExportResult result;

        ExportWriteOutcome(String savedTarget, VaultBackupCodec.ExportResult result) {
            this.savedTarget = savedTarget;
            this.result = result;
        }
    }

    private static ExportWriteOutcome writeVaultZipToDownloads(
            Context ctx,
            String fileName,
            List<VaultModels.DeletedEntry> deletedList,
            List<VaultModels.EditedRecord> editedList,
            boolean includeMedia,
            VaultModels.AccountState accountState,
            long ownerUserId,
            String ownerLabel,
            List<VaultModels.ChatNote> chatNotes) {
        DownloadsFileWriter.WriteResult<VaultBackupCodec.ExportResult> wr = DownloadsFileWriter.writeStream(
                ctx, fileName, "application/zip",
                os -> VaultBackupCodec.exportToZip(
                        os, deletedList, editedList, includeMedia,
                        accountState, ownerUserId, ownerLabel, chatNotes));
        if (wr == null || wr.payload == null) return null;
        return new ExportWriteOutcome(wr.displayPath, wr.payload);
    }

    private static void importVaultFromUri(
            final Activity activity,
            final Uri uri,
            final int account,
            final Handler mainHandler,
            final AtomicBoolean dismissed,
            final TextView toastView,
            final Runnable[] hideToastHolder,
            final Runnable onDone,
            final Runnable onImported) {
        if (uri == null) {
            if (onDone != null) mainHandler.post(onDone);
            return;
        }
        MessageStorage.getStorage().post(() -> {
            boolean handedOff = false;
            try {
                VaultBackupCodec.BackupSummary summary = null;
                try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                    if (is != null) {
                        summary = VaultBackupCodec.inspectFromStream(is);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }

                if (summary == null || !summary.validFormat || summary.totalEntries() == 0) {
                    String errMsg = (summary != null && summary.isSettingsBackup)
                            ? Translator.get(Keys.VaultImportWrongSettingsFile)
                            : Translator.get(Keys.DeletedImportFailed);
                    handedOff = true;
                    postFeedback(activity, mainHandler, dismissed, toastView, hideToastHolder, errMsg, onDone, null);
                    return;
                }

                VaultAccountStateBridge.OwnerInfo currentOwner = VaultAccountStateBridge.resolveOwnerInfo(account);
                if (summary.ownerUserId > 0L
                        && currentOwner.userId > 0L
                        && summary.ownerUserId != currentOwner.userId) {
                    final String backupOwnerStr = !summary.ownerLabel.isEmpty()
                            ? (summary.ownerLabel + " (ID " + summary.ownerUserId + ")")
                            : ("ID " + summary.ownerUserId);
                    final String currentOwnerStr = currentOwner.formattedSummary();
                    handedOff = true;
                    mainHandler.post(() -> {
                        if (dismissed.get() || activity.isFinishing()) {
                            if (onDone != null) onDone.run();
                            return;
                        }
                        final AtomicBoolean confirmed = new AtomicBoolean(false);
                        android.app.Dialog dlg = new UiDialog.Builder(activity)
                                .setTitle(Translator.get(Keys.VaultAccountMismatchTitle))
                                .setMessage(String.format(Locale.getDefault(),
                                        Translator.get(Keys.VaultAccountMismatchMsg),
                                        backupOwnerStr, currentOwnerStr))
                                .setPositiveButton(Translator.get(Keys.VaultImportAnyway), () -> {
                                    confirmed.set(true);
                                    MessageStorage.getStorage().post(() -> executeVaultImport(
                                            activity, uri, account, mainHandler, dismissed,
                                            toastView, hideToastHolder, onDone, onImported));
                                })
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .show();
                        if (dlg != null) {
                            dlg.setOnDismissListener(d -> mainHandler.post(() -> {
                                if (!confirmed.get() && onDone != null) onDone.run();
                            }));
                        } else if (onDone != null) {
                            onDone.run();
                        }
                    });
                    return;
                }

                handedOff = true;
                executeVaultImport(
                        activity, uri, account, mainHandler, dismissed,
                        toastView, hideToastHolder, onDone, onImported);
            } catch (Throwable t) {
                Logger.e(t);
                if (!handedOff) {
                    postFeedback(activity, mainHandler, dismissed, toastView, hideToastHolder,
                            Translator.get(Keys.DeletedImportFailed), onDone, null);
                }
            }
        });
    }

    private static void executeVaultImport(
            final Activity activity,
            final Uri uri,
            final int account,
            final Handler mainHandler,
            final AtomicBoolean dismissed,
            final TextView toastView,
            final Runnable[] hideToastHolder,
            final Runnable onDone,
            final Runnable onImported) {
        boolean notified = false;
        try {
            final VaultDatabase db = VaultDatabase.getInstance();
            final int[] counts = new int[3]; // delSaved, editSaved, notesSaved
            VaultBackupCodec.ImportBundle bundle = null;
            try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                if (is != null) {
                    bundle = VaultBackupCodec.importFromStreamWithCommit(
                            is, account, VaultPaths.getMediaDir(), stagedBundle -> {
                                if (stagedBundle == null || !stagedBundle.validFormat || stagedBundle.totalEntries() == 0) {
                                    return false;
                                }
                                if (db != null) {
                                    counts[0] = db.saveDeletedEntriesBatchSync(stagedBundle.deletedEntries);
                                    counts[1] = db.saveImportedEditRecordsBatchSync(stagedBundle.editedRecords);
                                    counts[2] = db.saveImportedNotesBatchSync(stagedBundle.chatNotes);
                                }
                                return true;
                            });
                }
            } catch (Throwable t) {
                Logger.e(t);
            }

            if (bundle == null || !bundle.validFormat || bundle.totalEntries() == 0) {
                notified = true;
                postFeedback(activity, mainHandler, dismissed, toastView, hideToastHolder,
                        Translator.get(Keys.DeletedImportFailed), onDone, null);
                return;
            }

            int delSaved = counts[0];
            int editSaved = counts[1];
            int notesSaved = counts[2];

            VaultAccountStateBridge.ApplyOutcome accOutcome =
                    VaultAccountStateBridge.applyForAccount(account, bundle.accountState);
            if (notesSaved > 0) {
                ChatNotesHooks.refreshAllBanners();
                ChatNotesProfileHook.refreshVisibleProfiles();
            }

            StringBuilder msgSb = new StringBuilder();
            msgSb.append(String.format(Locale.getDefault(),
                    Translator.get(Keys.VaultImportSuccess),
                    delSaved, editSaved, bundle.mediaRestoredCount));
            if (accOutcome.itemsApplied > 0) {
                msgSb.append(" \u00B7 ").append(String.format(Locale.getDefault(),
                        Translator.get(Keys.VaultAccountStateCount), accOutcome.itemsApplied));
            }
            if (notesSaved > 0) {
                msgSb.append(" \u00B7 ").append(String.format(Locale.getDefault(),
                        Translator.get(Keys.ChatNotesCountFormat), notesSaved));
            }

            final String finalMsg = msgSb.toString();
            final boolean suggestRestart = accOutcome.needsRestart;
            notified = true;
            mainHandler.post(() -> {
                if (onDone != null) onDone.run();
                if (!dismissed.get()) {
                    UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, finalMsg);
                    if (onImported != null) onImported.run();
                } else if (!activity.isFinishing()) {
                    Toast.makeText(activity, finalMsg, Toast.LENGTH_SHORT).show();
                }
                if (suggestRestart && !activity.isFinishing()) {
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.RestartRequired))
                            .setMessage(Translator.get(Keys.RestartRequiredPromptMessage))
                            .setPositiveButton(Translator.get(Keys.RestartApp),
                                    () -> RestartTrampolineActivity.restartHost(activity))
                            .setNegativeButton(Translator.get(Keys.RestartLater), null)
                            .show();
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
            if (!notified) {
                postFeedback(activity, mainHandler, dismissed, toastView, hideToastHolder,
                        Translator.get(Keys.DeletedImportFailed), onDone, null);
            }
        }
    }

    private static void postFeedback(
            final Activity activity,
            final Handler mainHandler,
            final AtomicBoolean dismissed,
            final TextView toastView,
            final Runnable[] hideToastHolder,
            final String msg,
            final Runnable onDone,
            final Runnable onSuccess) {
        mainHandler.post(() -> {
            if (onDone != null) onDone.run();
            if (!dismissed.get()) {
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder, msg);
                if (onSuccess != null) onSuccess.run();
            } else if (!activity.isFinishing()) {
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
