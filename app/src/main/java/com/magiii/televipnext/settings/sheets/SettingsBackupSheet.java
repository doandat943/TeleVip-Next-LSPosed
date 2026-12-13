package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.core.config.SettingsBackupCodec;
import com.magiii.televipnext.core.config.SettingsBackupManager;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.chats.export.FullAccountHistoryExporter;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.vault.VaultBackupCodec;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiFilePicker;
/**
 * Self-contained bottom sheet for exporting, restoring, and factory-resetting portable
 * TeleVip Next app-wide Settings configurations via {@code .json} files or clipboard JSON with a
 * full Import Preview and Merge vs. Reset &amp; Apply selector.
 */
public final class SettingsBackupSheet {

    private SettingsBackupSheet() {}

    public static void show(
            Context ctx,
            UiDesign.Palette palette,
            Runnable onSettingsRestored,
            Runnable onFactoryReset) {
        final Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            final UiDesign.Palette p = palette != null ? palette : UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final boolean rtl = Translator.isRtl();
            final AtomicBoolean dismissed = new AtomicBoolean(false);
            final AtomicBoolean ioBusy = new AtomicBoolean(false);
            final boolean[] includeApiKeys = {false};

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.SettingsBackupTitle),
                    Translator.get(Keys.SettingsBackupSubtitle),
                    0.88f, 640)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            final LinearLayout content = sheet.content;

            // 1. Scope & Privacy Info Card
            LinearLayout infoCard = UiSheetComponents.createCard(activity, p);
            infoCard.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13));
            TextView scopeTv = new TextView(activity);
            scopeTv.setText(Translator.get(Keys.SettingsBackupScopeHint));
            scopeTv.setTextColor(p.textSecondary);
            scopeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            scopeTv.setLineSpacing(AndroidHelpers.dp(activity, 2.2f), 1f);
            scopeTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            scopeTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            infoCard.addView(scopeTv, UiSheetComponents.matchWrap());
            content.addView(infoCard, UiSheetComponents.matchWrap());

            // 2. Export Card
            LinearLayout exportCard = UiSheetComponents.createCard(activity, p);
            LinearLayout.LayoutParams exCardLp = UiSheetComponents.matchWrap();
            exCardLp.topMargin = AndroidHelpers.dp(activity, 12);

            TextView exportHeader = createSectionCaption(activity, p, mediumTf, rtl,
                    Translator.get(Keys.SettingsBackupSectionExport));
            exportHeader.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 6));
            exportCard.addView(exportHeader, UiSheetComponents.matchWrap());

            final TextView apiWarnTv = new TextView(activity);
            apiWarnTv.setText(Translator.get(Keys.SettingsBackupApiKeyWarn));
            apiWarnTv.setTextColor(p.tokens.warningOrange);
            apiWarnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            apiWarnTv.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
            apiWarnTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            apiWarnTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            apiWarnTv.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));
            GradientDrawable warnBg = new GradientDrawable();
            warnBg.setColor(ContrastGuard.withAlpha(p.tokens.warningOrange, p.light ? 26 : 38));
            warnBg.setCornerRadius(AndroidHelpers.dp(activity, 10));
            apiWarnTv.setBackground(warnBg);
            apiWarnTv.setVisibility(View.GONE);

            exportCard.addView(buildSwitchRow(activity, p, mediumTf, rtl,
                    Translator.get(Keys.SettingsBackupIncludeApiKeys),
                    Translator.get(Keys.SettingsBackupIncludeApiKeysDesc),
                    false,
                    v -> {
                        includeApiKeys[0] = v;
                        apiWarnTv.setVisibility(v ? View.VISIBLE : View.GONE);
                    }));

            LinearLayout.LayoutParams warnLp = UiSheetComponents.matchWrap();
            warnLp.setMargins(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4));
            exportCard.addView(apiWarnTv, warnLp);

            LinearLayout exportBtnRow = new LinearLayout(activity);
            exportBtnRow.setOrientation(LinearLayout.HORIZONTAL);
            exportBtnRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            exportBtnRow.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14));

            TextView exportFileBtn = createActionPill(activity, p, mediumTf,
                    Translator.get(Keys.SettingsBackupExportFile), true);
            TextView copyJsonBtn = createActionPill(activity, p, mediumTf,
                    Translator.get(Keys.SettingsBackupCopyJson), false);

            LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            b1Lp.setMarginEnd(AndroidHelpers.dp(activity, 8));
            exportBtnRow.addView(exportFileBtn, b1Lp);
            exportBtnRow.addView(copyJsonBtn, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            exportCard.addView(exportBtnRow, UiSheetComponents.matchWrap());
            content.addView(exportCard, exCardLp);

            // 3. Import Card
            LinearLayout importCard = UiSheetComponents.createCard(activity, p);
            LinearLayout.LayoutParams imCardLp = UiSheetComponents.matchWrap();
            imCardLp.topMargin = AndroidHelpers.dp(activity, 12);

            TextView importHeader = createSectionCaption(activity, p, mediumTf, rtl,
                    Translator.get(Keys.SettingsBackupSectionImport));
            importHeader.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4));
            importCard.addView(importHeader, UiSheetComponents.matchWrap());

            TextView importHintTv = new TextView(activity);
            importHintTv.setText(Translator.get(Keys.SettingsBackupImportHint));
            importHintTv.setTextColor(p.textSecondary);
            importHintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            importHintTv.setLineSpacing(AndroidHelpers.dp(activity, 1.8f), 1f);
            importHintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            importHintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            importHintTv.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 2), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4));
            importCard.addView(importHintTv, UiSheetComponents.matchWrap());

            LinearLayout importBtnRow = new LinearLayout(activity);
            importBtnRow.setOrientation(LinearLayout.HORIZONTAL);
            importBtnRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            importBtnRow.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14));

            TextView importFileBtn = createActionPill(activity, p, mediumTf,
                    Translator.get(Keys.SettingsBackupImportFile), true);
            TextView pasteJsonBtn = createActionPill(activity, p, mediumTf,
                    Translator.get(Keys.SettingsBackupPasteJson), false);

            LinearLayout.LayoutParams ib1Lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ib1Lp.setMarginEnd(AndroidHelpers.dp(activity, 8));
            importBtnRow.addView(importFileBtn, ib1Lp);
            importBtnRow.addView(pasteJsonBtn, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            importCard.addView(importBtnRow, UiSheetComponents.matchWrap());
            content.addView(importCard, imCardLp);

            // 3b. Full Multi-Account Chat Archive Card
            LinearLayout fullArchiveCard = UiSheetComponents.createCard(activity, p);
            LinearLayout.LayoutParams fullArchLp = UiSheetComponents.matchWrap();
            fullArchLp.topMargin = AndroidHelpers.dp(activity, 12);

            TextView fullArchHeader = createSectionCaption(activity, p, mediumTf, rtl,
                    Translator.get(Keys.FullExportTitle));
            fullArchHeader.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4));
            fullArchiveCard.addView(fullArchHeader, UiSheetComponents.matchWrap());

            TextView fullArchHintTv = new TextView(activity);
            fullArchHintTv.setText(Translator.get(Keys.FullExportSubtitle));
            fullArchHintTv.setTextColor(p.textSecondary);
            fullArchHintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            fullArchHintTv.setLineSpacing(AndroidHelpers.dp(activity, 1.8f), 1f);
            fullArchHintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            fullArchHintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            fullArchHintTv.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 2), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4));
            fullArchiveCard.addView(fullArchHintTv, UiSheetComponents.matchWrap());

            LinearLayout fullArchBtnWrap = new LinearLayout(activity);
            fullArchBtnWrap.setOrientation(LinearLayout.VERTICAL);
            fullArchBtnWrap.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14));
            TextView fullExportBtn = createActionPill(activity, p, mediumTf,
                    Translator.get(Keys.FullExportAction), false);
            fullExportBtn.setOnClickListener(v -> {
                if (ioBusy.get()) return;
                sheet.dismiss();
                FullAccountHistoryExporter.showFullExportSheet(activity);
            });
            fullArchBtnWrap.addView(fullExportBtn, UiSheetComponents.matchWrap());
            fullArchiveCard.addView(fullArchBtnWrap, UiSheetComponents.matchWrap());
            content.addView(fullArchiveCard, fullArchLp);

            // 4. Reset to Default Card
            LinearLayout resetCard = UiSheetComponents.createCard(activity, p);
            LinearLayout.LayoutParams resetCardLp = UiSheetComponents.matchWrap();
            resetCardLp.topMargin = AndroidHelpers.dp(activity, 12);

            TextView resetHeader = createSectionCaption(activity, p, mediumTf, rtl,
                    Translator.get(Keys.FactoryResetSettings));
            resetHeader.setTextColor(p.tokens.dangerRed);
            resetHeader.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4));
            resetCard.addView(resetHeader, UiSheetComponents.matchWrap());

            TextView resetHintTv = new TextView(activity);
            resetHintTv.setText(Translator.get(Keys.FactoryResetSettingsDesc));
            resetHintTv.setTextColor(p.textSecondary);
            resetHintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            resetHintTv.setLineSpacing(AndroidHelpers.dp(activity, 1.8f), 1f);
            resetHintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            resetHintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            resetHintTv.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 2), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 4));
            resetCard.addView(resetHintTv, UiSheetComponents.matchWrap());

            LinearLayout resetBtnWrap = new LinearLayout(activity);
            resetBtnWrap.setOrientation(LinearLayout.VERTICAL);
            resetBtnWrap.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 14));
            TextView resetBtn = createDangerPill(activity, p, mediumTf,
                    Translator.get(Keys.FactoryResetConfirmAction));
            resetBtnWrap.addView(resetBtn, UiSheetComponents.matchWrap());
            resetCard.addView(resetBtnWrap, UiSheetComponents.matchWrap());
            content.addView(resetCard, resetCardLp);

            final Runnable syncBusy = () -> {
                boolean busy = ioBusy.get();
                float alpha = busy ? 0.55f : 1f;
                exportFileBtn.setEnabled(!busy);
                copyJsonBtn.setEnabled(!busy);
                importFileBtn.setEnabled(!busy);
                pasteJsonBtn.setEnabled(!busy);
                fullExportBtn.setEnabled(!busy);
                resetBtn.setEnabled(!busy);
                exportFileBtn.setAlpha(alpha);
                copyJsonBtn.setAlpha(alpha);
                importFileBtn.setAlpha(alpha);
                pasteJsonBtn.setAlpha(alpha);
                fullExportBtn.setAlpha(alpha);
                resetBtn.setAlpha(alpha);
            };

            resetBtn.setOnClickListener(v -> {
                if (ioBusy.get()) return;
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.FactoryResetConfirmTitle))
                        .setMessage(Translator.get(Keys.FactoryResetConfirmMessage))
                        .setPositiveButton(Translator.get(Keys.FactoryResetConfirmAction), () -> {
                            if (!ioBusy.compareAndSet(false, true)) return;
                            syncBusy.run();
                            ModuleStorage.getStorage().post(() -> {
                                boolean ok = false;
                                try {
                                    ok = SettingsBackupManager.factoryResetAllSettings();
                                } catch (Throwable t) {
                                    Logger.e(t);
                                }
                                final boolean resetOk = ok;
                                MainThread.post(() -> {
                                    try {
                                        if (resetOk) {
                                            try {
                                                sheet.dialog.dismiss();
                                            } catch (Throwable ignored) {}
                                            if (onFactoryReset != null
                                                    && !activity.isFinishing() && !activity.isDestroyed()) {
                                                try {
                                                    onFactoryReset.run();
                                                } catch (Throwable t) {
                                                    Logger.e(t);
                                                }
                                            }
                                            if (!activity.isFinishing() && !activity.isDestroyed()) {
                                                new UiDialog.Builder(activity)
                                                        .setTitle(Translator.get(Keys.FactoryResetSuccess))
                                                        .setMessage(Translator.get(Keys.RestartRequiredPromptMessage))
                                                        .setPositiveButton(Translator.get(Keys.RestartApp),
                                                                () -> RestartTrampolineActivity.restartHost(activity))
                                                        .setNegativeButton(Translator.get(Keys.RestartLater), null)
                                                        .show();
                                            }
                                        }
                                    } finally {
                                        ioBusy.set(false);
                                        syncBusy.run();
                                    }
                                });
                            });
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
            });

            // Wire Export .json to Downloads
            exportFileBtn.setOnClickListener(v -> {
                if (!ioBusy.compareAndSet(false, true)) return;
                syncBusy.run();
                final boolean incKeys = includeApiKeys[0];
                ModuleStorage.getStorage().post(() -> {
                    try {
                        SettingsBackupCodec.ExportOutcome outcome =
                                SettingsBackupManager.exportCurrentSettings(incKeys);
                        String fileName = "TeleVipNext_Settings_"
                                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".json";
                        String savedTarget = SettingsBackupManager.writeJsonToDownloads(
                                activity, fileName, outcome.json);
                        MainThread.post(() -> {
                            ioBusy.set(false);
                            syncBusy.run();
                            if (dismissed.get()) return;
                            if (savedTarget != null) {
                                String msg = Translator.get(Keys.SettingsBackupExportSuccess,
                                        outcome.settingCount, savedTarget);
                                sheet.showToast(msg);
                            } else {
                                sheet.showToast(Translator.get(Keys.SettingsBackupExportFailed));
                            }
                        });
                    } catch (Throwable t) {
                        Logger.e(t);
                        MainThread.post(() -> {
                            ioBusy.set(false);
                            syncBusy.run();
                            if (!dismissed.get()) {
                                sheet.showToast(Translator.get(Keys.SettingsBackupExportFailed));
                            }
                        });
                    }
                });
            });

            // Wire Copy JSON to Clipboard (off UI thread)
            copyJsonBtn.setOnClickListener(v -> {
                if (!ioBusy.compareAndSet(false, true)) return;
                syncBusy.run();
                final boolean incKeys = includeApiKeys[0];
                ModuleStorage.getStorage().post(() -> {
                    try {
                        SettingsBackupCodec.ExportOutcome outcome =
                                SettingsBackupManager.exportCurrentSettings(incKeys);
                        MainThread.post(() -> {
                            ioBusy.set(false);
                            syncBusy.run();
                            if (dismissed.get()) return;
                            AndroidHelpers.copyToClipboard(activity, "TeleVip Next Settings", outcome.json, outcome.includesApiKeys);
                            sheet.showToast(Translator.get(Keys.SettingsBackupCopied, outcome.settingCount));
                        });
                    } catch (Throwable t) {
                        Logger.e(t);
                        MainThread.post(() -> {
                            ioBusy.set(false);
                            syncBusy.run();
                            if (!dismissed.get()) {
                                sheet.showToast(Translator.get(Keys.SettingsBackupExportFailed));
                            }
                        });
                    }
                });
            });

            // Wire Import .json via shared UiFilePicker
            importFileBtn.setOnClickListener(v -> {
                if (ioBusy.get()) return;
                UiFilePicker.openDocument(
                        activity,
                        "*/*",
                        null,
                        uri -> readJsonUriAndPreview(
                                activity, sheet, p, mediumTf, rtl, uri,
                                ioBusy, syncBusy, dismissed, onSettingsRestored));
            });

            // Wire Paste JSON (auto-preview clipboard off UI thread if valid JSON, otherwise open paste box)
            pasteJsonBtn.setOnClickListener(v -> {
                if (ioBusy.get()) return;
                final String clip = AndroidHelpers.readClipboardText(activity);
                if (!TextUtils.isEmpty(clip) && clip.length() <= SettingsBackupCodec.MAX_JSON_BYTES) {
                    if (!ioBusy.compareAndSet(false, true)) return;
                    syncBusy.run();
                    ModuleStorage.getStorage().post(() -> {
                        final SettingsBackupCodec.ParseResult quick = SettingsBackupCodec.parseFromJson(clip);
                        MainThread.post(() -> {
                            ioBusy.set(false);
                            syncBusy.run();
                            if (dismissed.get() || activity.isFinishing()) return;
                            if (quick.validFormat) {
                                showImportPreviewDialog(
                                        activity, sheet, p, mediumTf, rtl, quick,
                                        ioBusy, syncBusy, dismissed, onSettingsRestored);
                                return;
                            }
                            if (quick.isVaultBackup) {
                                sheet.showToast(Translator.get(Keys.SettingsBackupWrongVaultFile));
                                return;
                            }
                            if (quick.unsupportedVersion) {
                                sheet.showToast(Translator.get(Keys.SettingsBackupUnsupportedVersion));
                                return;
                            }
                            showPasteDialog(
                                    activity, sheet, p, mediumTf, rtl, clip,
                                    ioBusy, syncBusy, dismissed, onSettingsRestored);
                        });
                    });
                    return;
                }
                showPasteDialog(
                        activity, sheet, p, mediumTf, rtl, clip,
                        ioBusy, syncBusy, dismissed, onSettingsRestored);
            });

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                UiFilePicker.clearPendingCallback();
            });

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void readJsonUriAndPreview(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final Uri uri,
            final AtomicBoolean ioBusy,
            final Runnable syncBusy,
            final AtomicBoolean dismissed,
            final Runnable onSettingsRestored) {
        if (uri == null) return;
        if (!ioBusy.compareAndSet(false, true)) return;
        syncBusy.run();

        ModuleStorage.getStorage().post(() -> {
            String rawJson = null;
            try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                if (is != null) {
                    rawJson = VaultBackupCodec.readUtf8StreamBounded(is, SettingsBackupCodec.MAX_JSON_BYTES);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
            final SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(rawJson);
            MainThread.post(() -> {
                ioBusy.set(false);
                syncBusy.run();
                if (dismissed.get() || activity.isFinishing()) return;
                handleParseResultForPreview(
                        activity, sheet, p, mediumTf, rtl, parsed,
                        ioBusy, syncBusy, dismissed, onSettingsRestored);
            });
        });
    }

    private static void showPasteDialog(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final String initialText,
            final AtomicBoolean ioBusy,
            final Runnable syncBusy,
            final AtomicBoolean dismissed,
            final Runnable onSettingsRestored) {
        EditText input = UiDialog.createEditText(
                activity,
                Translator.get(Keys.SettingsBackupPasteHint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(false);
        input.setMinLines(4);
        input.setMaxLines(7);
        input.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        if (!TextUtils.isEmpty(initialText)
                && initialText.length() <= 64 * 1024
                && initialText.trim().startsWith("{")) {
            input.setText(initialText);
        }

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.SettingsBackupPasteJson))
                .setView(input)
                .setPositiveButton(Translator.get(Keys.SettingsBackupPreviewBtn), () -> {
                    final String text = input.getText() != null ? input.getText().toString() : "";
                    if (!ioBusy.compareAndSet(false, true)) return;
                    syncBusy.run();
                    ModuleStorage.getStorage().post(() -> {
                        final SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(text);
                        MainThread.post(() -> {
                            ioBusy.set(false);
                            syncBusy.run();
                            if (dismissed.get() || activity.isFinishing()) return;
                            handleParseResultForPreview(
                                    activity, sheet, p, mediumTf, rtl, parsed,
                                    ioBusy, syncBusy, dismissed, onSettingsRestored);
                        });
                    });
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private static void handleParseResultForPreview(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            SettingsBackupCodec.ParseResult parsed,
            AtomicBoolean ioBusy,
            Runnable syncBusy,
            AtomicBoolean dismissed,
            Runnable onSettingsRestored) {
        if (parsed == null || !parsed.validFormat) {
            String err;
            if (parsed != null && parsed.isVaultBackup) {
                err = Translator.get(Keys.SettingsBackupWrongVaultFile);
            } else if (parsed != null && parsed.unsupportedVersion) {
                err = Translator.get(Keys.SettingsBackupUnsupportedVersion);
            } else {
                err = Translator.get(Keys.SettingsBackupInvalidFile);
            }
            sheet.showToast(err);
            return;
        }
        showImportPreviewDialog(
                activity, sheet, p, mediumTf, rtl, parsed,
                ioBusy, syncBusy, dismissed, onSettingsRestored);
    }

    private static void showImportPreviewDialog(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final SettingsBackupCodec.ParseResult parsed,
            final AtomicBoolean ioBusy,
            final Runnable syncBusy,
            final AtomicBoolean dismissed,
            final Runnable onSettingsRestored) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);

        // Metadata summary card
        LinearLayout metaCard = new LinearLayout(activity);
        metaCard.setOrientation(LinearLayout.VERTICAL);
        metaCard.setPadding(AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 11));
        metaCard.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 12)));

        boolean firstMetaRow = true;
        if (parsed.exportedAtMs > 0L) {
            String dateStr = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                    .format(new Date(parsed.exportedAtMs));
            addMetaRow(activity, metaCard, p, mediumTf, rtl,
                    Translator.get(Keys.SettingsBackupPreviewDate), dateStr, !firstMetaRow);
            firstMetaRow = false;
        }
        if (!parsed.appVersion.isEmpty()) {
            String verText = (parsed.appVersion.startsWith("v") || parsed.appVersion.startsWith("V"))
                    ? parsed.appVersion
                    : ("v" + parsed.appVersion);
            addMetaRow(activity, metaCard, p, mediumTf, rtl,
                    Translator.get(Keys.SettingsBackupPreviewVersion), verText, !firstMetaRow);
            firstMetaRow = false;
        }
        addMetaRow(activity, metaCard, p, mediumTf, rtl,
                Translator.get(Keys.SettingsBackupPreviewItems),
                Translator.get(Keys.SettingsBackupPreviewCount, parsed.totalSettingItems()),
                !firstMetaRow);

        String catSummary = buildCategorySummary(parsed);
        if (!catSummary.isEmpty()) {
            TextView catTv = new TextView(activity);
            catTv.setText(catSummary);
            catTv.setTextColor(p.textSecondary);
            catTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            catTv.setLineSpacing(AndroidHelpers.dp(activity, 2f), 1f);
            catTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            catTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
            cLp.topMargin = AndroidHelpers.dp(activity, 8);
            metaCard.addView(catTv, cLp);
        }

        // API key status pill
        int keyTint = parsed.hasApiKeys ? p.tokens.warningOrange : p.tokens.successGreen;
        TextView keyBadge = new TextView(activity);
        keyBadge.setText(Translator.get(parsed.hasApiKeys
                ? Keys.SettingsBackupPreviewHasKeys
                : Keys.SettingsBackupPreviewNoKeys));
        keyBadge.setTextColor(keyTint);
        keyBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        keyBadge.setTypeface(mediumTf);
        keyBadge.setPadding(AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 4), AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 4));
        GradientDrawable kbBg = new GradientDrawable();
        kbBg.setColor(ContrastGuard.withAlpha(keyTint, p.light ? 26 : 38));
        kbBg.setCornerRadius(AndroidHelpers.dp(activity, 8));
        keyBadge.setBackground(kbBg);
        LinearLayout.LayoutParams kbLp = UiSheetComponents.wrapWrap();
        kbLp.topMargin = AndroidHelpers.dp(activity, 9);
        kbLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
        metaCard.addView(keyBadge, kbLp);

        body.addView(metaCard, UiSheetComponents.matchWrap());

        // Import mode selector (Merge vs Reset & Apply)
        final boolean[] resetFirst = {false};

        TextView modeCaption = createSectionCaption(activity, p, mediumTf, rtl,
                Translator.get(Keys.SettingsBackupModeTitle));
        LinearLayout.LayoutParams mcLp = UiSheetComponents.matchWrap();
        mcLp.topMargin = AndroidHelpers.dp(activity, 14);
        mcLp.bottomMargin = AndroidHelpers.dp(activity, 6);
        body.addView(modeCaption, mcLp);

        final LinearLayout[] modeCards = new LinearLayout[2];
        final View[] radioDots = new View[2];
        final TextView[] modeTitles = new TextView[2];

        Runnable updateModeSelection = () -> {
            float modeRadius = AndroidHelpers.dp(activity, 12);
            for (int i = 0; i < 2; i++) {
                boolean selected = (i == 0 && !resetFirst[0]) || (i == 1 && resetFirst[0]);
                boolean destructive = (i == 1);
                int selAccent = destructive ? p.tokens.dangerRed : p.accentBlue;
                int selSoft = destructive
                        ? ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 24 : 38)
                        : p.accentSoft;
                if (selected) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(modeRadius);
                    bg.setColor(selSoft);
                    bg.setStroke(AndroidHelpers.dp(activity, 1.5f), selAccent);
                    modeCards[i].setBackground(bg);
                } else {
                    modeCards[i].setBackground(UiDesign.createPillDrawable(p, modeRadius));
                }
                if (modeTitles[i] != null) {
                    modeTitles[i].setTextColor(selected && destructive ? p.tokens.dangerRed : p.textPrimary);
                }

                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                if (selected) {
                    dotBg.setColor(selAccent);
                    dotBg.setStroke(AndroidHelpers.dp(activity, 2f), selAccent);
                } else {
                    dotBg.setColor(Color.TRANSPARENT);
                    dotBg.setStroke(AndroidHelpers.dp(activity, 1.5f), p.textMuted);
                }
                radioDots[i].setBackground(dotBg);
            }
        };

        modeCards[0] = buildModeOptionCard(activity, p, mediumTf, rtl,
                Translator.get(Keys.SettingsBackupModeMerge),
                Translator.get(Keys.SettingsBackupModeMergeDesc),
                radioDots, modeTitles, 0, () -> {
                    resetFirst[0] = false;
                    updateModeSelection.run();
                });
        body.addView(modeCards[0], UiSheetComponents.matchWrap());

        modeCards[1] = buildModeOptionCard(activity, p, mediumTf, rtl,
                Translator.get(Keys.SettingsBackupModeReset),
                Translator.get(Keys.SettingsBackupModeResetDesc),
                radioDots, modeTitles, 1, () -> {
                    resetFirst[0] = true;
                    updateModeSelection.run();
                });
        LinearLayout.LayoutParams m2Lp = UiSheetComponents.matchWrap();
        m2Lp.topMargin = AndroidHelpers.dp(activity, 8);
        body.addView(modeCards[1], m2Lp);
        updateModeSelection.run();

        TextView vaultSafeNote = new TextView(activity);
        vaultSafeNote.setText(Translator.get(Keys.SettingsBackupVaultUntouched));
        vaultSafeNote.setTextColor(p.textMuted);
        vaultSafeNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        vaultSafeNote.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
        vaultSafeNote.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        vaultSafeNote.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams vsLp = UiSheetComponents.matchWrap();
        vsLp.topMargin = AndroidHelpers.dp(activity, 10);
        body.addView(vaultSafeNote, vsLp);

        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.SettingsBackupPreviewTitle))
                .setScrollableView(scroll)
                .setPositiveButton(Translator.get(Keys.SettingsBackupApplyBtn), () -> {
                    if (!ioBusy.compareAndSet(false, true)) return;
                    syncBusy.run();
                    final boolean shouldResetFirst = resetFirst[0];
                    ModuleStorage.getStorage().post(() -> {
                        SettingsBackupManager.RestoreResult res;
                        try {
                            res = SettingsBackupManager.applyParsedSettings(parsed, shouldResetFirst);
                        } catch (Throwable t) {
                            Logger.e(t);
                            res = new SettingsBackupManager.RestoreResult(false, 0);
                        }
                        final SettingsBackupManager.RestoreResult finalRes = res;
                        MainThread.post(() -> {
                            try {
                                if (!finalRes.success) {
                                    if (!dismissed.get()) {
                                        sheet.showToast(Translator.get(Keys.SettingsBackupInvalidFile));
                                    }
                                    return;
                                }
                                if (onSettingsRestored != null
                                        && !activity.isFinishing() && !activity.isDestroyed()) {
                                    try {
                                        onSettingsRestored.run();
                                    } catch (Throwable t) {
                                        Logger.e(t);
                                    }
                                }
                                try {
                                    sheet.dialog.dismiss();
                                } catch (Throwable ignored) {}

                                if (!activity.isFinishing() && !activity.isDestroyed()) {
                                    new UiDialog.Builder(activity)
                                            .setTitle(Translator.get(Keys.SettingsBackupAppliedTitle))
                                            .setMessage(Translator.get(
                                                    Keys.SettingsBackupAppliedMsg, finalRes.appliedSettingCount))
                                            .setPositiveButton(Translator.get(Keys.RestartApp),
                                                    () -> RestartTrampolineActivity.restartHost(activity))
                                            .setNegativeButton(Translator.get(Keys.RestartLater), null)
                                            .show();
                                }
                            } finally {
                                ioBusy.set(false);
                                syncBusy.run();
                            }
                        });
                    });
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private static String buildCategorySummary(SettingsBackupCodec.ParseResult parsed) {
        List<String> parts = new ArrayList<>();
        Map<String, Integer> cats = parsed.categoryCounts;
        appendCat(parts, cats, SettingsBackupCodec.CAT_PRIVACY, Translator.get(Keys.TabPrivacy));
        appendCat(parts, cats, SettingsBackupCodec.CAT_STORIES, Translator.get(Keys.StoriesSettings));
        appendCat(parts, cats, SettingsBackupCodec.CAT_MESSAGES, Translator.get(Keys.MessagesSettings));
        appendCat(parts, cats, SettingsBackupCodec.CAT_MEDIA, Translator.get(Keys.MediaSettings));
        appendCat(parts, cats, SettingsBackupCodec.CAT_CONNECTIONS, Translator.get(Keys.ConnectionsSettings));
        appendCat(parts, cats, SettingsBackupCodec.CAT_APPEARANCE, Translator.get(Keys.TabAppearance));
        appendCat(parts, cats, SettingsBackupCodec.CAT_OTHER, Translator.get(Keys.OtherFeaturesSettings));
        if (parsed.messageFilters != null) {
            parts.add(Translator.get(Keys.MessageFilters) + " (" + parsed.filterRuleCount() + ")");
        }
        if (parsed.translator != null) {
            parts.add(Translator.get(Keys.TranslatorProvider) + " ("
                    + TranslatorConfig.getProviderShortName(parsed.translator.provider) + ")");
        }
        if (parsed.aiPlatform != null) {
            int providerCount = parsed.aiPlatform.providers != null ? parsed.aiPlatform.providers.size() : 0;
            parts.add(Translator.get(Keys.AiPlatform)
                    + (providerCount > 0 ? " (" + providerCount + ")" : ""));
        }
        return TextUtils.join(" \u00B7 ", parts);
    }

    private static void appendCat(List<String> out, Map<String, Integer> cats, String key, String label) {
        Integer count = cats.get(key);
        if (count != null && count > 0) {
            out.add(label + " (" + count + ")");
        }
    }

    // =========================================================================
    // UI HELPERS
    // =========================================================================

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private static LinearLayout buildModeOptionCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String desc,
            View[] dotHolder,
            TextView[] titleHolder,
            int index,
            Runnable onSelect) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 10));
        card.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 12)));
        card.setClipToOutline(true);

        View dot = new View(activity);
        dotHolder[index] = dot;
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tTv.setTypeface(mediumTf);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        titleHolder[index] = tTv;
        textCol.addView(tTv, UiSheetComponents.matchWrap());

        TextView dTv = new TextView(activity);
        dTv.setText(desc);
        dTv.setTextColor(p.textSecondary);
        dTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        dTv.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
        dTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        dTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams dtLp = UiSheetComponents.matchWrap();
        dtLp.topMargin = AndroidHelpers.dp(activity, 2);
        textCol.addView(dTv, dtLp);

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            tcLp.rightMargin = AndroidHelpers.dp(activity, 10);
            card.addView(textCol, tcLp);
            card.addView(dot, dLp);
        } else {
            dLp.rightMargin = AndroidHelpers.dp(activity, 10);
            card.addView(dot, dLp);
            card.addView(textCol, tcLp);
        }

        card.setOnClickListener(v -> onSelect.run());
        UiDesign.attachPressScale(card);
        return card;
    }

    private static void addMetaRow(
            Activity activity,
            LinearLayout parent,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String label,
            String value,
            boolean addTopMargin) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
        if (addTopMargin) rLp.topMargin = AndroidHelpers.dp(activity, 5);

        TextView lblTv = new TextView(activity);
        lblTv.setText(label);
        lblTv.setTextColor(p.textSecondary);
        lblTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        lblTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lblTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        row.addView(lblTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView valTv = new TextView(activity);
        valTv.setText(value);
        valTv.setTextColor(p.textPrimary);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        valTv.setTypeface(mediumTf);
        row.addView(valTv, UiSheetComponents.wrapWrap());

        parent.addView(row, rLp);
    }

    private static View buildSwitchRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String subtitle,
            boolean initialValue,
            BoolConsumer onToggle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 50));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setTypeface(mediumTf);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv, UiSheetComponents.matchWrap());

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sTv = new TextView(activity);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setLineSpacing(AndroidHelpers.dp(activity, 1.5f), 1f);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
            sLp.topMargin = AndroidHelpers.dp(activity, 2);
            textCol.addView(sTv, sLp);
        }

        final boolean[] state = {initialValue};
        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, initialValue, p);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 48), AndroidHelpers.dp(activity, 28));
        if (rtl) {
            swLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(sw, swLp);
            row.addView(textCol, tLp);
        } else {
            tLp.rightMargin = AndroidHelpers.dp(activity, 12);
            row.addView(textCol, tLp);
            row.addView(sw, swLp);
        }

        Runnable toggle = () -> {
            state[0] = !state[0];
            sw.setChecked(state[0], true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onToggle.accept(state[0]);
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());
        return row;
    }

    private static TextView createActionPill(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String text,
            boolean primary) {
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setMaxLines(2);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        btn.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8));
        float r = AndroidHelpers.dp(activity, 12);
        if (primary) {
            btn.setTextColor(p.tokens.onAccentText);
            btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, r));
            btn.setForeground(UiDesign.createPillRippleOverlay(
                    ContrastGuard.withAlpha(p.tokens.onAccentText, 46), r));
        } else {
            btn.setTextColor(p.textPrimary);
            btn.setBackground(UiDesign.createPillDrawable(p, r));
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        }
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private static TextView createDangerPill(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String text) {
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(p.tokens.dangerRed);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setMaxLines(2);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        btn.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8));
        float r = AndroidHelpers.dp(activity, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 24 : 38));
        bg.setStroke(Math.max(1, AndroidHelpers.dp(activity, 1f)),
                ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 68 : 82));
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(
                ContrastGuard.withAlpha(p.tokens.dangerRed, 46), r));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private static TextView createSectionCaption(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

}
