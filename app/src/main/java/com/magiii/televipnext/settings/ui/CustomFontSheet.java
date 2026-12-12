package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ui.CustomFont;
import com.magiii.televipnext.features.ui.CustomFontConfig;
import com.magiii.televipnext.features.ui.CustomFontValidator;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.utils.Utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bottom sheet for importing, previewing, and managing Custom App Fonts ({@code .ttf} / {@code .otf})
 * across 4 slots (Regular, Bold/Medium, Italic, Monospace) with a real-time multi-weight preview card.
 */
final class CustomFontSheet {

    private CustomFontSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            Handler mainHandler = new Handler(Looper.getMainLooper());
            Runnable[] hideToastHolder = new Runnable[1];
            AtomicBoolean dismissed = new AtomicBoolean(false);
            AtomicInteger previewGen = new AtomicInteger(0);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CustomAppFont), 0.90f, 680)
                    .setFixedHeight(true);
            TextView toastView = sheet.attachToastOverlay();
            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                previewGen.incrementAndGet();
                UiFilePicker.clearPendingCallback();
                if (hideToastHolder[0] != null) {
                    mainHandler.removeCallbacks(hideToastHolder[0]);
                    hideToastHolder[0] = null;
                }
            });
            LinearLayout content = sheet.content;

            final CustomFontConfig.State state = CustomFontConfig.load(activity).copy();

            // Show notice if previous launch auto-disabled a broken font
            if (CustomFontConfig.consumeBootFallbackNotice(activity)) {
                TextView warnTv = new TextView(activity);
                warnTv.setText(Translator.get(Keys.CustomFontBootFallback));
                warnTv.setTextColor(p.tokens.dangerRed);
                warnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                warnTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                warnTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                warnTv.setPadding(UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 10),
                        UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 10));
                GradientDrawable wbg = new GradientDrawable();
                wbg.setCornerRadius(UiSheetComponents.dp(activity, 12));
                wbg.setColor(ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 26 : 38));
                warnTv.setBackground(wbg);
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                wlp.bottomMargin = UiSheetComponents.dp(activity, 10);
                content.addView(warnTv, wlp);
            }

            // 1. Master Toggle Card
            LinearLayout toggleCard = new LinearLayout(activity);
            toggleCard.setOrientation(LinearLayout.VERTICAL);
            toggleCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            toggleCard.setClipToOutline(true);

            // 2. Live Preview Card
            LinearLayout previewCard = new LinearLayout(activity);
            previewCard.setOrientation(LinearLayout.VERTICAL);
            previewCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            previewCard.setClipToOutline(true);
            previewCard.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 14));

            TextView prevHeader = new TextView(activity);
            prevHeader.setText(Translator.get(Keys.CustomFontPreviewTitle));
            prevHeader.setTextColor(p.tokens.accentText);
            prevHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            prevHeader.setTypeface(mediumTf);
            prevHeader.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            prevHeader.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            previewCard.addView(prevHeader);

            TextView prevBold = createPreviewLine(activity, p.textPrimary, 16.5f);
            prevBold.setText("TeleVip Next — Bold Header 2026");
            TextView prevReg = createPreviewLine(activity, p.textPrimary, 14.5f);
            prevReg.setText("The quick brown fox · Tiếng Việt · Привет · 123,456 \uD83D\uDE80\u2728");
            TextView prevItalic = createPreviewLine(activity, p.textSecondary, 14f);
            prevItalic.setText("Italic emphasis & quoted replies look crisp and readable.");
            TextView prevMono = createPreviewLine(activity, p.textSecondary, 13f);
            prevMono.setText("monospace_code(0x42) // inline & pre blocks");

            previewCard.addView(prevBold, topMarginLp(activity, 8));
            previewCard.addView(prevReg, topMarginLp(activity, 4));
            previewCard.addView(prevItalic, topMarginLp(activity, 4));
            previewCard.addView(prevMono, topMarginLp(activity, 4));

            // 3. Slots Card
            LinearLayout slotsCard = new LinearLayout(activity);
            slotsCard.setOrientation(LinearLayout.VERTICAL);
            slotsCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            slotsCard.setClipToOutline(true);
            slotsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CustomFontSlotsSection),
                    Color.rgb(42, 196, 155), UiDesign.ICON_UI));

            final TextView[] slotVals = new TextView[4];
            final View[] slotClears = new View[4];
            final UiDesign.PillSwitchView[] masterSwHolder = new UiDesign.PillSwitchView[1];

            Runnable refreshUi = () -> {
                CustomFontConfig.SlotInfo[] infos = {state.regular, state.bold, state.italic, state.mono};
                for (int i = 0; i < 4; i++) {
                    boolean set = infos[i].isSet();
                    if (slotVals[i] != null) {
                        slotVals[i].setText(set ? infos[i].displayName : Translator.get(Keys.CustomFontSystemDefault));
                        slotVals[i].setTextColor(set ? p.tokens.accentText : p.textSecondary);
                    }
                    if (slotClears[i] != null) {
                        slotClears[i].setVisibility(set ? View.VISIBLE : View.GONE);
                    }
                }
                if (masterSwHolder[0] != null) {
                    masterSwHolder[0].setChecked(state.enabled && state.hasAnyFont(), true);
                }
                slotsCard.setAlpha(state.enabled || !state.hasAnyFont() ? 1.0f : 0.72f);

                // Refresh Live Preview Card off the main UI thread (guarded by generation counter)
                final int gen = previewGen.incrementAndGet();
                final CustomFontConfig.State snap = state.copy();
                if (!snap.enabled || !snap.hasAnyFont()) {
                    CustomFont.runWithoutOverride(() -> {
                        prevReg.setTypeface(Typeface.DEFAULT);
                        prevBold.setTypeface(Typeface.DEFAULT_BOLD);
                        prevItalic.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
                        prevMono.setTypeface(Typeface.MONOSPACE);
                    });
                    return;
                }
                MessageStorage.getStorage().post(() -> {
                    final Typeface[] loaded = new Typeface[4];
                    CustomFont.runWithoutOverride(() -> {
                        File rf = CustomFontConfig.resolveSlotFile(activity, snap.regular);
                        File bf = CustomFontConfig.resolveSlotFile(activity, snap.bold);
                        File itf = CustomFontConfig.resolveSlotFile(activity, snap.italic);
                        File mf = CustomFontConfig.resolveSlotFile(activity, snap.mono);
                        Typeface reg = rf != null ? CustomFontValidator.buildTypefaceSafe(rf, null) : null;
                        Typeface bold = bf != null ? CustomFontValidator.buildTypefaceSafe(bf, null) : null;
                        Typeface ital = itf != null ? CustomFontValidator.buildTypefaceSafe(itf, null) : null;
                        Typeface mono = mf != null ? CustomFontValidator.buildTypefaceSafe(mf, null) : null;
                        if (bold == null && reg != null) {
                            if (snap.regular.variableFont && rf != null) {
                                bold = CustomFontValidator.buildTypefaceSafe(rf, "'wght' 600");
                            }
                            if (bold == null) bold = Typeface.create(reg, Typeface.BOLD);
                        }
                        if (ital == null && reg != null) ital = Typeface.create(reg, Typeface.ITALIC);
                        loaded[0] = reg;
                        loaded[1] = bold;
                        loaded[2] = ital;
                        loaded[3] = mono;
                    });
                    mainHandler.post(() -> {
                        if (dismissed.get() || gen != previewGen.get() || activity.isFinishing()) return;
                        CustomFont.runWithoutOverride(() -> {
                            prevReg.setTypeface(loaded[0] != null ? loaded[0] : Typeface.DEFAULT);
                            prevBold.setTypeface(loaded[1] != null ? loaded[1] : Typeface.DEFAULT_BOLD);
                            prevItalic.setTypeface(loaded[2] != null ? loaded[2] : Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
                            prevMono.setTypeface(loaded[3] != null ? loaded[3] : Typeface.MONOSPACE);
                        });
                    });
                });
            };

            Runnable persistAndApply = () -> {
                CustomFontConfig.save(activity, state);
                CustomFont.reloadLiveAndSweep(activity);
                refreshUi.run();
                if (onChanged != null) onChanged.run();
            };

            // Master Toggle Row
            LinearLayout masterRow = new LinearLayout(activity);
            masterRow.setOrientation(LinearLayout.HORIZONTAL);
            masterRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            masterRow.setGravity(Gravity.CENTER_VERTICAL);
            masterRow.setMinimumHeight(UiSheetComponents.dp(activity, 50));
            masterRow.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            masterRow.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView masterTitle = new TextView(activity);
            masterTitle.setText(Translator.get(Keys.CustomAppFont));
            masterTitle.setTextColor(p.textPrimary);
            masterTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            masterTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            masterTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            UiDesign.PillSwitchView masterSw = new UiDesign.PillSwitchView(activity, state.enabled && state.hasAnyFont(), p);
            masterSwHolder[0] = masterSw;
            LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
            if (rtl) {
                msLp.rightMargin = UiSheetComponents.dp(activity, 12);
                masterRow.addView(masterSw, msLp);
                masterRow.addView(masterTitle, mtLp);
            } else {
                mtLp.rightMargin = UiSheetComponents.dp(activity, 12);
                masterRow.addView(masterTitle, mtLp);
                masterRow.addView(masterSw, msLp);
            }
            Runnable toggleMaster = () -> {
                if (!state.enabled && !state.hasAnyFont()) {
                    UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                            Translator.get(Keys.CustomFontImportFirst));
                    return;
                }
                state.enabled = !state.enabled;
                masterSw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                persistAndApply.run();
            };
            masterRow.setOnClickListener(v -> toggleMaster.run());
            masterSw.setOnClickListener(v -> toggleMaster.run());
            toggleCard.addView(masterRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(Keys.CustomAppFontHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.setMargins(UiSheetComponents.dp(activity, 16), 0, UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            toggleCard.addView(hintTv, hLp);

            content.addView(toggleCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            content.addView(previewCard, topMarginLp(activity, 12));

            // 4 Slot Rows
            String[] slotTitleKeys = {
                    Keys.CustomFontSlotRegular,
                    Keys.CustomFontSlotBold,
                    Keys.CustomFontSlotItalic,
                    Keys.CustomFontSlotMono
            };
            String[] slotFileNames = {"regular.ttf", "bold.ttf", "italic.ttf", "mono.ttf"};
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                slotsCard.addView(UiSheetComponents.createDivider(activity, p));
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPaddingRelative(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12),
                        UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 12));
                row.setBackground(UiDesign.createRowRipple(p.ripple));

                LinearLayout textCol = new LinearLayout(activity);
                textCol.setOrientation(LinearLayout.VERTICAL);

                TextView tTv = new TextView(activity);
                tTv.setText(Translator.get(slotTitleKeys[i]));
                tTv.setTextColor(p.textPrimary);
                tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                textCol.addView(tTv);

                TextView vTv = new TextView(activity);
                vTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                vTv.setSingleLine(true);
                vTv.setEllipsize(TextUtils.TruncateAt.END);
                vTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                vTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                textCol.addView(vTv);
                slotVals[i] = vTv;

                TextView clearBtn = new TextView(activity);
                clearBtn.setText("\u00D7");
                clearBtn.setTextColor(p.tokens.dangerRed);
                clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
                clearBtn.setGravity(Gravity.CENTER);
                clearBtn.setMinWidth(UiSheetComponents.dp(activity, 40));
                clearBtn.setMinHeight(UiSheetComponents.dp(activity, 40));
                clearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 10)));
                clearBtn.setOnClickListener(v -> {
                    CustomFontConfig.SlotInfo slot = getSlot(state, idx);
                    deleteSlotFile(activity, slot);
                    slot.fileName = "";
                    slot.displayName = "";
                    slot.variableFont = false;
                    if (!state.hasAnyFont()) state.enabled = false;
                    persistAndApply.run();
                });
                slotClears[i] = clearBtn;

                TextView pickBtn = new TextView(activity);
                pickBtn.setText(Translator.get(Keys.CustomFontImportBtn));
                pickBtn.setTextColor(p.tokens.accentText);
                pickBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                pickBtn.setTypeface(mediumTf);
                pickBtn.setGravity(Gravity.CENTER);
                pickBtn.setMinHeight(UiSheetComponents.dp(activity, 40));
                float pickRadius = UiSheetComponents.dp(activity, 9);
                GradientDrawable pbg = new GradientDrawable();
                pbg.setCornerRadius(pickRadius);
                pbg.setColor(p.accentSoft);
                pickBtn.setBackground(pbg);
                pickBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, pickRadius));
                pickBtn.setPadding(UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 8),
                        UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 8));
                UiDesign.attachPressScale(pickBtn);

                View.OnClickListener pickListener = v -> UiFilePicker.openDocument(activity, "*/*", null, uri -> {
                    if (uri == null) return;
                    MessageStorage.getStorage().post(() -> importFontFromUri(
                            activity, uri, slotFileNames[idx], (ok, displayName, isVar) -> mainHandler.post(() -> {
                                if (dismissed.get() || activity.isFinishing()) return;
                                if (!ok) {
                                    UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                            Translator.get(Keys.CustomFontInvalidFile));
                                    return;
                                }
                                CustomFontConfig.SlotInfo slot = getSlot(state, idx);
                                slot.fileName = slotFileNames[idx];
                                slot.displayName = displayName;
                                slot.variableFont = isVar;
                                state.enabled = true;
                                persistAndApply.run();
                                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                                        Translator.get(Keys.CustomFontAppliedToast));
                            })));
                });
                row.setOnClickListener(pickListener);
                pickBtn.setOnClickListener(pickListener);

                LinearLayout.LayoutParams slotTextLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                slotTextLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
                LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
                clearLp.setMarginEnd(UiSheetComponents.dp(activity, 6));
                row.addView(textCol, slotTextLp);
                row.addView(clearBtn, clearLp);
                row.addView(pickBtn);
                slotsCard.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            content.addView(slotsCard, topMarginLp(activity, 12));

            // 4. Footer actions: Reset All + Restart App
            LinearLayout footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            TextView resetBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.CustomFontResetAll), UiSheetComponents.BUTTON_DANGER);
            resetBtn.setOnClickListener(v -> {
                if (!state.hasAnyFont()) return;
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.CustomFontResetAll))
                        .setMessage(Translator.get(Keys.CustomAppFontHint))
                        .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                            if (dismissed.get()) return;
                            deleteSlotFile(activity, state.regular);
                            deleteSlotFile(activity, state.bold);
                            deleteSlotFile(activity, state.italic);
                            deleteSlotFile(activity, state.mono);
                            state.enabled = false;
                            state.regular = new CustomFontConfig.SlotInfo();
                            state.bold = new CustomFontConfig.SlotInfo();
                            state.italic = new CustomFontConfig.SlotInfo();
                            state.mono = new CustomFontConfig.SlotInfo();
                            persistAndApply.run();
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
            });

            TextView restartBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.RestartApp), UiSheetComponents.BUTTON_PRIMARY);
            restartBtn.setTextColor(p.tokens.onAccentText);
            restartBtn.setOnClickListener(v -> RestartTrampolineActivity.restartHost(activity));

            LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            r1.setMarginEnd(UiSheetComponents.dp(activity, 8));
            footer.addView(resetBtn, r1);
            footer.addView(restartBtn, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            content.addView(footer, topMarginLp(activity, 12));

            refreshUi.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private interface ImportCallback {
        void onResult(boolean ok, String displayName, boolean isVariableFont);
    }

    private static void importFontFromUri(Context ctx, Uri uri, String targetFileName, ImportCallback cb) {
        File dir = CustomFontConfig.getFontsDir(ctx);
        if (dir == null) {
            cb.onResult(false, "", false);
            return;
        }
        File tempFile = new File(dir, targetFileName + ".tmp");
        File finalFile = new File(dir, targetFileName);
        try {
            long total = 0L;
            try (InputStream is = ctx.getContentResolver().openInputStream(uri);
                 OutputStream os = new FileOutputStream(tempFile)) {
                if (is == null) {
                    cb.onResult(false, "", false);
                    return;
                }
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = is.read(buf)) > 0) {
                    total += n;
                    if (total > CustomFontValidator.MAX_FONT_BYTES) {
                        //noinspection ResultOfMethodCallIgnored
                        tempFile.delete();
                        cb.onResult(false, "", false);
                        return;
                    }
                    os.write(buf, 0, n);
                }
            }
            CustomFontValidator.ValidationResult vr = CustomFontValidator.validateFontFile(tempFile);
            if (!vr.valid) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
                cb.onResult(false, "", false);
                return;
            }
            if (finalFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                finalFile.delete();
            }
            if (!tempFile.renameTo(finalFile)) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
                cb.onResult(false, "", false);
                return;
            }
            String displayName = resolveDisplayName(ctx, uri, targetFileName);
            cb.onResult(true, displayName, vr.isVariableFont);
        } catch (Throwable t) {
            Logger.e(t);
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
            cb.onResult(false, "", false);
        }
    }

    private static String resolveDisplayName(Context ctx, Uri uri, String fallback) {
        try (Cursor c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.trim().isEmpty()) {
                    return name.replaceAll("\\.(ttf|otf|ttc)$", "");
                }
            }
        } catch (Throwable ignored) {}
        return fallback.replaceAll("\\.(ttf|otf|ttc)$", "");
    }

    private static CustomFontConfig.SlotInfo getSlot(CustomFontConfig.State st, int idx) {
        switch (idx) {
            case 0: return st.regular;
            case 1: return st.bold;
            case 2: return st.italic;
            default: return st.mono;
        }
    }

    private static void deleteSlotFile(Context ctx, CustomFontConfig.SlotInfo slot) {
        File f = CustomFontConfig.resolveSlotFile(ctx, slot);
        if (f != null && f.isFile()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private static TextView createPreviewLine(Activity act, int color, float sp) {
        TextView tv = new TextView(act);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return tv;
    }

    private static LinearLayout.LayoutParams topMarginLp(Activity act, int dp) {
        return UiSheetComponents.topMarginLp(act, dp);
    }
}
