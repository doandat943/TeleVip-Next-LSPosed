package com.magiii.televipnext.features.vault.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.config.VaultAccountStateBridge;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.messages.deleted.DeletedMessagesConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.core.utils.BiometricSupport;
import com.magiii.televipnext.core.utils.DownloadsFileWriter;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.features.vault.VaultBackupCodec;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultLockConfig;
import com.magiii.televipnext.features.vault.VaultLockSession;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.features.vault.VaultPaths;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.features.messages.deleted.DeletedMessageStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiValuePickerRow;

/**
 * Manage tab page for {@link VaultSheet}: storage overview, portable {@code .zip}/{@code .json}
 * export and import, TTL auto-cleanup with prune confirmation, and Danger Zone clear controls.
 */
final class VaultManageTabPage {

    private VaultManageTabPage() {}

    static void build(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiSheetScope ui,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int[] activeAccount,
            final AtomicBoolean dismissed,
            final LinearLayout parent,
            final Runnable[] reloadHolder,
            final Runnable onVaultMutated,
            final boolean loadImmediately) {

        final boolean[] includeDeleted = {true};
        final boolean[] includeEdited = {true};
        final boolean[] includeSecret = {true};
        final boolean[] includeMedia = {true};
        final boolean[] includeAccountState = {true};
        final boolean[] encryptBackup = {false};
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
        final TextView secretStatVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultTabSecret), "0");
        final TextView accStateStatVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultAccountState), "0");
        final TextView dbSizeVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultStorageDb), "0 KB");
        final TextView mediaSizeVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultStorageMedia), "0 KB");
        final TextView totalSizeVal = addStatRow(activity, statsWrap, p, mediumTf, rtl, Translator.get(Keys.VaultStorageTotal), "0 KB");
        totalSizeVal.setTextColor(p.tokens.accentText);
        storageCard.addView(statsWrap, UiSheetComponents.matchWrap());
        ui.bind(storageCard, Keys.VaultSectionStorage);
        parent.addView(storageCard, UiSheetComponents.matchWrap());

        // 2. Backup & Restore Card (.zip / .zip.enc + .json)
        LinearLayout backupCard = ui.card();

        TextView backupHeader = VaultSheet.createSectionCaption(
                activity, p, mediumTf, rtl, Translator.get(Keys.VaultSectionBackup));
        backupHeader.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 6));
        backupCard.addView(backupHeader, UiSheetComponents.matchWrap());
        ui.bind(backupHeader, Keys.VaultSectionBackup);

        final UiDesign.PillSwitchView[] mediaSwitchHolder = new UiDesign.PillSwitchView[1];
        final Runnable syncMediaRow = () -> {
            UiDesign.PillSwitchView mediaSw = mediaSwitchHolder[0];
            if (mediaSw == null) return;
            boolean enabled = includeDeleted[0] || includeEdited[0] || includeSecret[0];
            mediaSw.setEnabled(enabled);
            mediaSw.setClickable(enabled);
            if (mediaSw.getParent() instanceof View) {
                View row = (View) mediaSw.getParent();
                row.setEnabled(enabled);
                row.setClickable(enabled);
                row.setAlpha(enabled ? 1f : 0.45f);
            }
        };

        ui.toggle(
                backupCard, VaultSheet.OPT_INCLUDE_DELETED,
                () -> includeDeleted[0],
                v -> includeDeleted[0] = v,
                syncMediaRow,
                false);
        ui.toggle(
                backupCard, VaultSheet.OPT_INCLUDE_EDITED,
                () -> includeEdited[0],
                v -> includeEdited[0] = v,
                syncMediaRow,
                true);
        ui.toggle(
                backupCard, VaultSheet.OPT_INCLUDE_SECRET,
                () -> includeSecret[0],
                v -> includeSecret[0] = v,
                syncMediaRow,
                true);
        mediaSwitchHolder[0] = ui.toggle(
                backupCard, VaultSheet.OPT_INCLUDE_MEDIA,
                () -> includeMedia[0],
                v -> {
                    if (includeDeleted[0] || includeEdited[0] || includeSecret[0]) includeMedia[0] = v;
                },
                null,
                true);
        ui.toggle(
                backupCard, VaultSheet.OPT_INCLUDE_ACCOUNT_STATE,
                () -> includeAccountState[0],
                v -> includeAccountState[0] = v,
                null,
                true);
        ui.toggle(
                backupCard, VaultSheet.OPT_ENCRYPT_BACKUP,
                () -> encryptBackup[0],
                v -> encryptBackup[0] = v,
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
                activity, p, mediumTf, Translator.get(Keys.VaultExport), UiSheetComponents.BUTTON_PRIMARY);
        exportBtn.setTextColor(p.tokens.onAccentText);
        ui.bind(exportBtn, VaultSheet.OPT_EXPORT);
        TextView importBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.VaultImport), UiSheetComponents.BUTTON_SECONDARY);
        ui.bind(importBtn, VaultSheet.OPT_IMPORT);

        LinearLayout.LayoutParams exLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        exLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        btnRow.addView(exportBtn, exLp);
        btnRow.addView(importBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        backupCard.addView(btnRow, UiSheetComponents.matchWrap());
        parent.addView(backupCard, UiSheetComponents.topMarginLp(activity, 12));

        // 3. Security / Vault Lock Card
        LinearLayout securityCard = ui.card();
        TextView secHeader = VaultSheet.createSectionCaption(
                activity, p, mediumTf, rtl, Translator.get(Keys.VaultSectionSecurity));
        secHeader.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 6));
        securityCard.addView(secHeader, UiSheetComponents.matchWrap());
        ui.bind(secHeader, Keys.VaultSectionSecurity);

        final LinearLayout lockDetailsWrap = new LinearLayout(activity);
        lockDetailsWrap.setOrientation(LinearLayout.VERTICAL);

        final UiDesign.PillSwitchView[] lockSwHolder = new UiDesign.PillSwitchView[1];
        final UiDesign.PillSwitchView[] bioSwHolder = new UiDesign.PillSwitchView[1];
        final UiDesign.PillSwitchView[] secureSwHolder = new UiDesign.PillSwitchView[1];
        final UiValuePickerRow.Handle[] autoLockHandle = new UiValuePickerRow.Handle[1];

        final boolean bioAvailable = BiometricSupport.isAvailable(activity);
        final Runnable[] renderSecurityControls = new Runnable[1];
        renderSecurityControls[0] = () -> {
            VaultLockConfig.State st = VaultLockConfig.load(activity);
            boolean enabled = st.enabled && st.hasPinConfigured();
            if (lockSwHolder[0] != null) lockSwHolder[0].setChecked(enabled, false);
            if (bioSwHolder[0] != null) bioSwHolder[0].setChecked(bioAvailable && st.biometricEnabled, false);
            if (secureSwHolder[0] != null) secureSwHolder[0].setChecked(st.flagSecureEnabled, false);
            lockDetailsWrap.setVisibility(enabled ? View.VISIBLE : View.GONE);

            if (autoLockHandle[0] != null) {
                autoLockHandle[0].setValue(Math.max(0, Math.min(3600, st.autoLockSeconds)));
            }
        };

        lockSwHolder[0] = ui.toggle(
                securityCard, VaultSheet.OPT_LOCK_TOGGLE,
                () -> VaultLockConfig.isEnabled(activity),
                desired -> {
                    if (desired) {
                        if (lockSwHolder[0] != null) lockSwHolder[0].setChecked(false, false);
                        VaultLockAuth.promptCreatePin(activity, Translator.get(Keys.VaultLockCreatePin), pin -> {
                            ModuleStorage.ioPool().execute(() -> {
                                String[] h = VaultLockConfig.hashPin(pin);
                                VaultLockConfig.State updated = VaultLockConfig.load(activity).copy();
                                updated.enabled = true;
                                updated.pinHash = h[0];
                                updated.pinSalt = h[1];
                                updated.failedAttempts = 0;
                                updated.lockoutUntilMs = 0L;
                                VaultLockConfig.save(activity, updated);
                                VaultLockSession.markUnlocked();
                                MainThread.post(() -> {
                                    if (dismissed.get() || activity.isFinishing()) return;
                                    applySheetFlagSecure(sheet, updated.flagSecureEnabled);
                                    renderSecurityControls[0].run();
                                    sheet.showToast(Translator.get(Keys.VaultLockPinUpdated));
                                });
                            });
                        });
                    } else {
                        if (lockSwHolder[0] != null) lockSwHolder[0].setChecked(true, false);
                        VaultLockAuth.promptVerifyCurrentPin(activity, () -> {
                            VaultLockConfig.State updated = VaultLockConfig.load(activity).copy();
                            updated.enabled = false;
                            VaultLockConfig.save(activity, updated);
                            VaultLockSession.lockNow();
                            applySheetFlagSecure(sheet, false);
                            renderSecurityControls[0].run();
                        });
                    }
                },
                null,
                false);

        String bioDesc = bioAvailable
                ? Translator.get(VaultSheet.OPT_LOCK_BIOMETRIC.descKey)
                : (Translator.get(VaultSheet.OPT_LOCK_BIOMETRIC.descKey) + "\n" + Translator.get(Keys.BiometricUnavailableReason));
        bioSwHolder[0] = ui.toggleText(
                lockDetailsWrap, VaultSheet.OPT_LOCK_BIOMETRIC.id,
                Translator.get(VaultSheet.OPT_LOCK_BIOMETRIC.titleKey), bioDesc,
                () -> bioAvailable && VaultLockConfig.load(activity).biometricEnabled,
                val -> {
                    if (!bioAvailable) return;
                    VaultLockConfig.State updated = VaultLockConfig.load(activity).copy();
                    updated.biometricEnabled = val;
                    VaultLockConfig.save(activity, updated);
                },
                null,
                true);
        if (!bioAvailable && bioSwHolder[0].getParent() instanceof View) {
            UiSheetComponents.applyConditionDisabled((View) bioSwHolder[0].getParent(), true);
        }
        secureSwHolder[0] = ui.toggle(
                lockDetailsWrap, VaultSheet.OPT_LOCK_FLAG_SECURE,
                () -> VaultLockConfig.load(activity).flagSecureEnabled,
                val -> {
                    VaultLockConfig.State updated = VaultLockConfig.load(activity).copy();
                    updated.flagSecureEnabled = val;
                    VaultLockConfig.save(activity, updated);
                    applySheetFlagSecure(sheet, updated.enabled && val);
                },
                null,
                true);

        sheet.enableKeyboardInsets();
        final String immLbl = Translator.get(Keys.VaultLockAutoLockImmediate);
        String[] vaultLockLabels = new String[VaultLockConfig.AUTO_LOCK_PRESETS.length];
        for (int i = 0; i < VaultLockConfig.AUTO_LOCK_PRESETS.length; i++) {
            int s = VaultLockConfig.AUTO_LOCK_PRESETS[i];
            vaultLockLabels[i] = s <= 0 ? immLbl : ((s >= 60 && s % 60 == 0) ? ((s / 60) + "m") : (s + "s"));
        }
        UiValuePickerRow.Spec vaultLockSpec = UiValuePickerRow.Spec
                .builder(Translator.get(Keys.VaultLockAutoLock), 0, 3600,
                        Math.max(0, Math.min(3600, VaultLockConfig.load(activity).autoLockSeconds)))
                .step(30)
                .presets(VaultLockConfig.AUTO_LOCK_PRESETS, vaultLockLabels)
                .equalWidthPresets(true)
                .stepper(true)
                .directEdit(true)
                .slider(false)
                .inputHint("0 \u2013 3600s")
                .formatter(sec -> {
                    if (sec <= 0) return immLbl;
                    if (sec >= 60 && sec % 60 == 0) return (sec / 60) + "m";
                    if (sec > 60) return (sec / 60) + "m " + (sec % 60) + "s";
                    return sec + "s";
                })
                .onChanged((val, fromUser, finished) -> {
                    if (!fromUser || !finished) return;
                    VaultLockConfig.State updated = VaultLockConfig.load(activity).copy();
                    updated.autoLockSeconds = val;
                    VaultLockConfig.save(activity, updated);
                })
                .build();
        autoLockHandle[0] = ui.valuePicker(lockDetailsWrap, VaultSheet.OPT_LOCK_AUTO_LOCK, vaultLockSpec, true);

        TextView changePinRow = ui.action(
                lockDetailsWrap, VaultSheet.OPT_LOCK_CHANGE_PIN,
                p.tokens.accentText, true, () ->
                        VaultLockAuth.promptVerifyCurrentPin(activity, () ->
                                VaultLockAuth.promptCreatePin(activity, Translator.get(Keys.VaultLockCreatePin), pin -> {
                                    ModuleStorage.ioPool().execute(() -> {
                                        String[] h = VaultLockConfig.hashPin(pin);
                                        VaultLockConfig.State updated = VaultLockConfig.load(activity).copy();
                                        updated.pinHash = h[0];
                                        updated.pinSalt = h[1];
                                        updated.failedAttempts = 0;
                                        updated.lockoutUntilMs = 0L;
                                        VaultLockConfig.save(activity, updated);
                                        MainThread.post(() -> {
                                            if (!dismissed.get() && !activity.isFinishing()) {
                                                sheet.showToast(Translator.get(Keys.VaultLockPinUpdated));
                                            }
                                        });
                                    });
                                })));
        changePinRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));

        securityCard.addView(lockDetailsWrap, UiSheetComponents.matchWrap());
        renderSecurityControls[0].run();
        parent.addView(securityCard, UiSheetComponents.topMarginLp(activity, 12));

        // 4. Auto-Cleanup TTL Card
        LinearLayout ttlCard = ui.card();
        ttlCard.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 14));
        ttlCard.addView(
                VaultSheet.createSectionCaption(activity, p, mediumTf, rtl, Translator.get(Keys.DeletedAutoCleanup)),
                UiSheetComponents.matchWrap());

        final UiWrapFlowLayout ttlGroup = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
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
                        : Translator.get(Keys.DeletedTtlDays, days);
                TextView chip = VaultSheet.createSelectableChip(activity, p, mediumTf, lbl, curTtl == days);
                chip.setOnClickListener(v -> {
                    if (curTtl == days) return;
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    boolean shortensWindow = days > 0 && (curTtl <= 0 || days < curTtl);
                    Runnable commitTtl = () -> {
                        DeletedMessagesConfig.setTtlDays(days);
                        renderTtl[0].run();
                        if (days > 0) {
                            DeletedMessageStorage.pruneVaultAndTelegramForTtl(days, () -> {
                                if (!dismissed.get() && !activity.isFinishing()) {
                                    onVaultMutated.run();
                                }
                            });
                        }
                    };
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
        ui.bind(ttlCard, VaultSheet.OPT_AUTO_CLEANUP);
        parent.addView(ttlCard, UiSheetComponents.topMarginLp(activity, 12));

        // 5. Danger Zone Card
        LinearLayout dangerCard = ui.card();
        int dangerFg = p.tokens.dangerRed;

        TextView clearDelRow = ui.action(
                dangerCard, VaultSheet.OPT_CLEAR_DELETED, p.textPrimary, false, () -> {
                    if (ioBusy.get()) return;
                    final int acc = activeAccount[0];
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.ClearDeletedMessages))
                            .setMessage(Translator.get(Keys.ClearDeletedConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                if (ioBusy.get()) return;
                                DeletedMessageStorage.clearAllDeletedMessages(
                                        MessagesStorage.getInstance(acc), count -> {
                                            if (dismissed.get()) return;
                                            String msg = count > 0
                                                    ? Translator.get(Keys.ClearedDeletedCount, count)
                                                    : Translator.get(Keys.NoDeletedMessages);
                                            sheet.showToast(msg);
                                            onVaultMutated.run();
                                        });
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
        clearDelRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));

        TextView clearEditedRow = ui.action(
                dangerCard, VaultSheet.OPT_CLEAR_EDITED, p.textPrimary, true, () -> {
                    if (ioBusy.get()) return;
                    final int acc = activeAccount[0];
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.VaultClearEdited))
                            .setMessage(Translator.get(Keys.VaultClearEditedConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                if (ioBusy.get()) return;
                                ModuleStorage.getStorage().post(() -> {
                                    VaultDatabase db = VaultDatabase.getInstance();
                                    Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                                    int removed = db != null ? db.clearEditedForAccount(acc, concealed) : 0;
                                    MainThread.post(() -> {
                                        if (dismissed.get()) return;
                                        sheet.showToast(Translator.get(Keys.VaultClearedCount, removed));
                                        onVaultMutated.run();
                                    });
                                });
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
        clearEditedRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));

        TextView clearSecretRow = ui.action(
                dangerCard, VaultSheet.OPT_CLEAR_SECRET, p.textPrimary, true, () -> {
                    if (ioBusy.get()) return;
                    final int acc = activeAccount[0];
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.VaultClearSecret))
                            .setMessage(Translator.get(Keys.VaultClearSecretConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                if (ioBusy.get()) return;
                                ModuleStorage.getStorage().post(() -> {
                                    VaultDatabase db = VaultDatabase.getInstance();
                                    Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                                    int removed = db != null ? db.clearSecretMediaForAccount(acc, concealed) : 0;
                                    MainThread.post(() -> {
                                        if (dismissed.get()) return;
                                        sheet.showToast(Translator.get(Keys.VaultClearedCount, removed));
                                        onVaultMutated.run();
                                    });
                                });
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
        clearSecretRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));

        TextView clearAllRow = ui.action(
                dangerCard, VaultSheet.OPT_CLEAR_ALL, dangerFg, true, () -> {
                    if (ioBusy.get()) return;
                    final int acc = activeAccount[0];
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.VaultClearAll))
                            .setMessage(Translator.get(Keys.VaultClearAllConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                if (ioBusy.get()) return;
                                DeletedMessageStorage.clearAllDeletedMessages(
                                        MessagesStorage.getInstance(acc), delRemoved ->
                                                ModuleStorage.getStorage().post(() -> {
                                                    VaultDatabase db = VaultDatabase.getInstance();
                                                    Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                                                    int editRemoved = db != null
                                                            ? db.clearEditedForAccount(acc, concealed) : 0;
                                                    int secRemoved = db != null
                                                            ? db.clearSecretMediaForAccount(acc, concealed) : 0;
                                                    int totalRemoved = delRemoved + editRemoved + secRemoved;
                                                    MainThread.post(() -> {
                                                        if (dismissed.get()) return;
                                                        sheet.showToast(Translator.get(Keys.VaultClearedCount, totalRemoved));
                                                        onVaultMutated.run();
                                                    });
                                                }));
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });
        clearAllRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));
        parent.addView(dangerCard, UiSheetComponents.topMarginLp(activity, 12));

        // Reload stats helper
        final Runnable reload = () -> {
            final int acc = activeAccount[0];
            ModuleStorage.getStorage().post(() -> {
                VaultDatabase db = VaultDatabase.getInstance();
                final Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                final VaultModels.VaultStats st = db != null
                        ? db.getStats(acc, concealed)
                        : new VaultModels.VaultStats(0, 0, 0, 0, 0, 0L, 0L);
                final VaultModels.AccountState accState = VaultAccountStateBridge.captureForAccount(acc);
                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing()) return;
                    delStatVal.setText(String.valueOf(st.deletedCount));
                    String editSummary = st.editedVersionCount > 0
                            ? (st.editedMessageCount + " ("
                            + Translator.get(Keys.VaultEditCountBadge, st.editedVersionCount)
                            + ")")
                            : String.valueOf(st.editedMessageCount);
                    editStatVal.setText(editSummary);
                    secretStatVal.setText(String.valueOf(st.secretMediaCount));
                    accStateStatVal.setText(String.valueOf(accState.totalItemCount()));
                    dbSizeVal.setText(VaultSheet.formatSize(st.dbBytes));
                    mediaSizeVal.setText(VaultSheet.formatSize(st.mediaBytes));
                    totalSizeVal.setText(VaultSheet.formatSize(st.totalBytes()));
                    renderSecurityControls[0].run();
                });
            });
        };
        reloadHolder[0] = reload;

        final Runnable syncIoButtons = () -> {
            boolean busy = ioBusy.get();
            exportBtn.setEnabled(!busy);
            importBtn.setEnabled(!busy);
            exportBtn.setAlpha(busy ? 0.55f : 1f);
            importBtn.setAlpha(busy ? 0.55f : 1f);
        };

        // Wire Export Vault (.zip / .zip.enc)
        exportBtn.setOnClickListener(v -> {
            final boolean incDel = includeDeleted[0];
            final boolean incEdit = includeEdited[0];
            final boolean incSec = includeSecret[0];
            final boolean incMedia = includeMedia[0] && (incDel || incEdit || incSec);
            final boolean incAccState = includeAccountState[0];
            if (!incDel && !incEdit && !incSec && !incAccState) {
                sheet.showToast(Translator.get(Keys.VaultExportEmpty));
                return;
            }
            final int acc = activeAccount[0];
            final boolean useEnc = encryptBackup[0];
            if (useEnc) {
                promptSetBackupPassword(activity, sheet, pwChars -> runVaultExport(
                        activity, sheet, dismissed, ioBusy, syncIoButtons, acc,
                        incDel, incEdit, incSec, incMedia, incAccState, pwChars));
            } else {
                runVaultExport(
                        activity, sheet, dismissed, ioBusy, syncIoButtons, acc,
                        incDel, incEdit, incSec, incMedia, incAccState, null);
            }
        });

        // Wire Import Vault (.zip / .zip.enc / .json via shared UiFilePicker)
        importBtn.setOnClickListener(v -> {
            if (ioBusy.get()) return;
            final int acc = activeAccount[0];
            UiFilePicker.openDocument(
                    activity,
                    "*/*",
                    null,
                    uri -> {
                        if (!ioBusy.compareAndSet(false, true)) return;
                        syncIoButtons.run();
                        importVaultFromUri(
                                activity, sheet, uri, acc, dismissed, () -> {
                                    ioBusy.set(false);
                                    syncIoButtons.run();
                                }, onVaultMutated);
                    });
        });

        if (loadImmediately) {
            reload.run();
        }
    }

    private static void applySheetFlagSecure(UiBottomSheet sheet, boolean secure) {
        if (sheet == null || sheet.dialog == null || sheet.dialog.getWindow() == null) return;
        if (secure) {
            sheet.dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            sheet.dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    private interface PasswordCallback {
        void onPasswordEntered(char[] password);
    }

    private static void promptSetBackupPassword(
            final Activity activity,
            final UiBottomSheet sheet,
            final PasswordCallback callback) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);

        final EditText pwEt = UiDialog.createEditText(
                activity, Translator.get(Keys.VaultPasswordHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(pwEt, UiSheetComponents.matchWrap());

        final EditText confirmEt = UiDialog.createEditText(
                activity, Translator.get(Keys.VaultPasswordConfirmHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(confirmEt, UiSheetComponents.topMarginLp(activity, 10));

        Dialog dlg = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.VaultSetBackupPasswordTitle))
                .setView(box)
                .setPositiveButton(Translator.get(Keys.VaultExport), () -> {
                    String p1 = pwEt.getText() != null ? pwEt.getText().toString() : "";
                    String p2 = confirmEt.getText() != null ? confirmEt.getText().toString() : "";
                    if (p1.length() < 4) {
                        sheet.showToast(Translator.get(Keys.VaultPasswordTooShort));
                        promptSetBackupPassword(activity, sheet, callback);
                        return;
                    }
                    if (!p1.equals(p2)) {
                        sheet.showToast(Translator.get(Keys.VaultPasswordMismatch));
                        promptSetBackupPassword(activity, sheet, callback);
                        return;
                    }
                    callback.onPasswordEntered(p1.toCharArray());
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
        if (dlg != null && dlg.getWindow() != null) {
            dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    private static void promptEnterBackupPassword(
            final Activity activity,
            final PasswordCallback callback,
            final Runnable onCancel) {
        final EditText pwEt = UiDialog.createEditText(
                activity, Translator.get(Keys.VaultPasswordHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final AtomicBoolean confirmed = new AtomicBoolean(false);
        Dialog dlg = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.VaultEnterBackupPasswordTitle))
                .setView(pwEt)
                .setPositiveButton(Translator.get(Keys.VaultDecryptBtn), () -> {
                    confirmed.set(true);
                    String raw = pwEt.getText() != null ? pwEt.getText().toString() : "";
                    callback.onPasswordEntered(raw.toCharArray());
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
        if (dlg != null) {
            if (dlg.getWindow() != null) {
                dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
            dlg.setOnDismissListener(d -> MainThread.post(() -> {
                if (!confirmed.get() && onCancel != null) {
                    onCancel.run();
                }
            }));
        } else if (onCancel != null) {
            onCancel.run();
        }
    }

    private static void runVaultExport(
            final Activity activity,
            final UiBottomSheet sheet,
            final AtomicBoolean dismissed,
            final AtomicBoolean ioBusy,
            final Runnable syncIoButtons,
            final int acc,
            final boolean incDel,
            final boolean incEdit,
            final boolean incSec,
            final boolean incMedia,
            final boolean incAccState,
            final char[] password) {
        if (!ioBusy.compareAndSet(false, true)) {
            if (password != null) Arrays.fill(password, '\0');
            return;
        }
        syncIoButtons.run();
        ModuleStorage.heavyIo().execute(() -> {
            try {
                VaultDatabase db = VaultDatabase.getInstance();
                Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(acc);
                List<VaultModels.DeletedEntry> deletedList = (db != null && incDel)
                        ? db.listDeletedEntriesWithRawData(acc, 0L, Integer.MAX_VALUE, concealed)
                        : Collections.emptyList();
                List<VaultModels.EditedRecord> editedList = (db != null && incEdit)
                        ? db.listAllEditRecords(acc, 0L, Integer.MAX_VALUE, concealed)
                        : Collections.emptyList();
                List<VaultModels.SecretMediaEntry> secretList = (db != null && incSec)
                        ? db.listAllSecretMedia(acc, 0L, Integer.MAX_VALUE, concealed)
                        : Collections.emptyList();
                VaultModels.AccountState accState = incAccState
                        ? VaultAccountStateBridge.captureForAccount(acc)
                        : VaultModels.AccountState.empty();

                if (deletedList.isEmpty() && editedList.isEmpty()
                        && secretList.isEmpty() && accState.isEmpty()) {
                    MainThread.post(() -> {
                        ioBusy.set(false);
                        syncIoButtons.run();
                        if (!dismissed.get()) {
                            sheet.showToast(Translator.get(Keys.VaultExportEmpty));
                        }
                    });
                    return;
                }

                VaultAccountStateBridge.OwnerInfo owner = VaultAccountStateBridge.resolveOwnerInfo(acc);
                boolean encrypted = password != null && password.length > 0;
                String fileName = "TeleVipNext_Vault_"
                        + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                        + (encrypted ? ".zip.enc" : ".zip");
                ExportWriteOutcome outcome = writeVaultZipToDownloads(
                        activity, fileName, deletedList, editedList, secretList, incMedia,
                        accState, owner.userId, owner.displayLabel, password);

                MainThread.post(() -> {
                    ioBusy.set(false);
                    syncIoButtons.run();
                    if (dismissed.get()) return;
                    if (outcome != null && outcome.savedTarget != null) {
                        StringBuilder sb = new StringBuilder();
                        sb.append(Translator.get(Keys.VaultExportSuccess,
                                outcome.result.deletedCount,
                                outcome.result.editedCount,
                                outcome.savedTarget));
                        if (outcome.result.secretMediaCount > 0) {
                            sb.append(" \u00B7 ").append(outcome.result.secretMediaCount)
                                    .append(' ').append(Translator.get(Keys.VaultTabSecret));
                        }
                        if (outcome.result.accountStateCount > 0) {
                            sb.append(" \u00B7 ").append(Translator.get(Keys.VaultAccountStateCount,
                                    outcome.result.accountStateCount));
                        }
                        sheet.showToast(sb.toString());
                    } else {
                        sheet.showToast(Translator.get(Keys.DeletedExportFailed));
                    }
                });
            } catch (Throwable t) {
                Logger.e(t);
                MainThread.post(() -> {
                    ioBusy.set(false);
                    syncIoButtons.run();
                    if (!dismissed.get()) {
                        sheet.showToast(Translator.get(Keys.DeletedExportFailed));
                    }
                });
            } finally {
                if (password != null) {
                    Arrays.fill(password, '\0');
                }
            }
        });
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
            List<VaultModels.SecretMediaEntry> secretList,
            boolean includeMedia,
            VaultModels.AccountState accountState,
            long ownerUserId,
            String ownerLabel,
            char[] password) {
        boolean encrypted = password != null && password.length > 0;
        String mime = encrypted ? "application/octet-stream" : "application/zip";
        DownloadsFileWriter.WriteResult<VaultBackupCodec.ExportResult> wr = DownloadsFileWriter.writeStream(
                ctx, fileName, mime,
                os -> VaultBackupCodec.exportToEncryptedZip(
                        os, deletedList, editedList, secretList, includeMedia,
                        accountState, ownerUserId, ownerLabel, password));
        if (wr == null || wr.payload == null) return null;
        return new ExportWriteOutcome(wr.displayPath, wr.payload);
    }

    private static void importVaultFromUri(
            final Activity activity,
            final UiBottomSheet sheet,
            final Uri uri,
            final int account,
            final AtomicBoolean dismissed,
            final Runnable onDone,
            final Runnable onImported) {
        if (uri == null) {
            if (onDone != null) MainThread.post(onDone);
            return;
        }
        ModuleStorage.heavyIo().execute(() -> {
            boolean handedOff = false;
            try {
                VaultBackupCodec.BackupSummary summary = null;
                try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                    if (is != null) {
                        summary = VaultBackupCodec.inspectFromStream(is, null, activity.getCacheDir());
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }

                if (summary != null && summary.encrypted) {
                    handedOff = true;
                    MainThread.post(() -> {
                        if (dismissed.get() || activity.isFinishing()) {
                            if (onDone != null) onDone.run();
                            return;
                        }
                        promptEnterBackupPassword(activity, enteredPw -> ModuleStorage.heavyIo().execute(() -> {
                            VaultBackupCodec.BackupSummary decSummary = null;
                            try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                                if (is != null) {
                                    decSummary = VaultBackupCodec.inspectFromStream(is, enteredPw, activity.getCacheDir());
                                }
                            } catch (Throwable t) {
                                Logger.e(t);
                            }
                            if (decSummary == null || decSummary.wrongPassword) {
                                Arrays.fill(enteredPw, '\0');
                                postFeedback(sheet, dismissed,
                                        Translator.get(Keys.VaultWrongBackupPassword), onDone, null);
                                return;
                            }
                            continueImportWithSummary(
                                    activity, sheet, uri, account, decSummary, enteredPw,
                                    dismissed, onDone, onImported);
                        }), onDone);
                    });
                    return;
                }

                handedOff = true;
                continueImportWithSummary(
                        activity, sheet, uri, account, summary, null,
                        dismissed, onDone, onImported);
            } catch (Throwable t) {
                Logger.e(t);
                if (!handedOff) {
                    postFeedback(sheet, dismissed,
                            Translator.get(Keys.DeletedImportFailed), onDone, null);
                }
            }
        });
    }

    private static void continueImportWithSummary(
            final Activity activity,
            final UiBottomSheet sheet,
            final Uri uri,
            final int account,
            final VaultBackupCodec.BackupSummary summary,
            final char[] password,
            final AtomicBoolean dismissed,
            final Runnable onDone,
            final Runnable onImported) {
        if (summary == null || !summary.validFormat || summary.totalEntries() == 0) {
            if (password != null) Arrays.fill(password, '\0');
            String errMsg = (summary != null && summary.isSettingsBackup)
                    ? Translator.get(Keys.VaultImportWrongSettingsFile)
                    : Translator.get(Keys.DeletedImportFailed);
            postFeedback(sheet, dismissed, errMsg, onDone, null);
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
            MainThread.post(() -> {
                if (dismissed.get() || activity.isFinishing()) {
                    if (password != null) Arrays.fill(password, '\0');
                    if (onDone != null) onDone.run();
                    return;
                }
                final AtomicBoolean confirmed = new AtomicBoolean(false);
                android.app.Dialog dlg = new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.VaultAccountMismatchTitle))
                        .setMessage(Translator.get(Keys.VaultAccountMismatchMsg,
                                backupOwnerStr, currentOwnerStr))
                        .setPositiveButton(Translator.get(Keys.VaultImportAnyway), () -> {
                            confirmed.set(true);
                            ModuleStorage.heavyIo().execute(() -> executeVaultImport(
                                    activity, sheet, uri, account, password, dismissed,
                                    onDone, onImported));
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
                if (dlg != null) {
                    dlg.setOnDismissListener(d -> MainThread.post(() -> {
                        if (!confirmed.get()) {
                            if (password != null) Arrays.fill(password, '\0');
                            if (onDone != null) onDone.run();
                        }
                    }));
                } else {
                    if (password != null) Arrays.fill(password, '\0');
                    if (onDone != null) onDone.run();
                }
            });
            return;
        }

        executeVaultImport(
                activity, sheet, uri, account, password, dismissed,
                onDone, onImported);
    }

    private static void executeVaultImport(
            final Activity activity,
            final UiBottomSheet sheet,
            final Uri uri,
            final int account,
            final char[] password,
            final AtomicBoolean dismissed,
            final Runnable onDone,
            final Runnable onImported) {
        boolean notified = false;
        try {
            final VaultDatabase db = VaultDatabase.getInstance();
            final int[] counts = new int[3]; // delSaved, editSaved, secretSaved
            VaultBackupCodec.ImportBundle bundle = null;
            try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                if (is != null) {
                    bundle = VaultBackupCodec.importFromStreamWithCommit(
                            is, account, VaultPaths.getMediaDir(), password, stagedBundle -> {
                                if (stagedBundle == null || !stagedBundle.validFormat || stagedBundle.totalEntries() == 0) {
                                    return false;
                                }
                                if (db != null) {
                                    counts[0] = db.saveDeletedEntriesBatchSync(stagedBundle.deletedEntries);
                                    counts[1] = db.saveImportedEditRecordsBatchSync(stagedBundle.editedRecords);
                                    counts[2] = db.saveSecretMediaBatchSync(stagedBundle.secretMediaEntries);
                                }
                                return true;
                            });
                }
            } catch (Throwable t) {
                Logger.e(t);
            }

            if (bundle == null || !bundle.validFormat || bundle.totalEntries() == 0) {
                notified = true;
                String err = (bundle != null && bundle.wrongPassword)
                        ? Translator.get(Keys.VaultWrongBackupPassword)
                        : Translator.get(Keys.DeletedImportFailed);
                postFeedback(sheet, dismissed, err, onDone, null);
                return;
            }

            int delSaved = counts[0];
            int editSaved = counts[1];
            int secretSaved = counts[2];

            VaultAccountStateBridge.ApplyOutcome accOutcome =
                    VaultAccountStateBridge.applyForAccount(account, bundle.accountState);

            StringBuilder msgSb = new StringBuilder();
            msgSb.append(Translator.get(Keys.VaultImportSuccess,
                    delSaved, editSaved, bundle.mediaRestoredCount));
            if (secretSaved > 0) {
                msgSb.append(" \u00B7 ").append(secretSaved)
                        .append(' ').append(Translator.get(Keys.VaultTabSecret));
            }
            if (accOutcome.itemsApplied > 0) {
                msgSb.append(" \u00B7 ").append(Translator.get(Keys.VaultAccountStateCount, accOutcome.itemsApplied));
            }

            final String finalMsg = msgSb.toString();
            final boolean suggestRestart = accOutcome.needsRestart;
            notified = true;
            MainThread.post(() -> {
                if (onDone != null) onDone.run();
                if (!dismissed.get()) {
                    sheet.showToast(finalMsg);
                    if (onImported != null) onImported.run();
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
                postFeedback(sheet, dismissed,
                        Translator.get(Keys.DeletedImportFailed), onDone, null);
            }
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    private static void postFeedback(
            final UiBottomSheet sheet,
            final AtomicBoolean dismissed,
            final String msg,
            final Runnable onDone,
            final Runnable onSuccess) {
        MainThread.post(() -> {
            if (onDone != null) onDone.run();
            if (!dismissed.get()) {
                sheet.showToast(msg);
                if (onSuccess != null) onSuccess.run();
            }
        });
    }
}
