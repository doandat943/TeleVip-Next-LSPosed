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
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CustomAppFont), 0.90f, 680)
                    .setFixedHeight(true);
            LinearLayout content = sheet.content;

            final CustomFontConfig.State state = CustomFontConfig.load(activity).copy();

            // Show notice if previous launch auto-disabled a broken font
            if (CustomFontConfig.consumeBootFallbackNotice(activity)) {
                TextView warnTv = new TextView(activity);
                warnTv.setText(Translator.get(Keys.CustomFontBootFallback));
                warnTv.setTextColor(Color.rgb(229, 72, 77));
                warnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                warnTv.setPadding(CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 10),
                        CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 10));
                GradientDrawable wbg = new GradientDrawable();
                wbg.setCornerRadius(CreditsSheet.dp(activity, 12));
                wbg.setColor(Color.argb(26, 229, 72, 77));
                warnTv.setBackground(wbg);
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                wlp.bottomMargin = CreditsSheet.dp(activity, 10);
                content.addView(warnTv, wlp);
            }

            // 1. Master Toggle Card
            LinearLayout toggleCard = new LinearLayout(activity);
            toggleCard.setOrientation(LinearLayout.VERTICAL);
            toggleCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            toggleCard.setClipToOutline(true);

            // 2. Live Preview Card
            LinearLayout previewCard = new LinearLayout(activity);
            previewCard.setOrientation(LinearLayout.VERTICAL);
            previewCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            previewCard.setClipToOutline(true);
            previewCard.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 14),
                    CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 14));

            TextView prevHeader = new TextView(activity);
            prevHeader.setText(Translator.get(Keys.CustomFontPreviewTitle));
            prevHeader.setTextColor(p.accentBlue);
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
            slotsCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            slotsCard.setClipToOutline(true);
            slotsCard.addView(CreditsSheet.createSectionHeaderRow(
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
                        slotVals[i].setTextColor(set ? p.accentBlue : p.textSecondary);
                    }
                    if (slotClears[i] != null) {
                        slotClears[i].setVisibility(set ? View.VISIBLE : View.GONE);
                    }
                }
                if (masterSwHolder[0] != null) {
                    masterSwHolder[0].setChecked(state.enabled && state.hasAnyFont(), true);
                }
                slotsCard.setAlpha(state.enabled || !state.hasAnyFont() ? 1.0f : 0.72f);

                // Refresh Live Preview Card directly from disk/loaded typefaces
                CustomFont.runWithoutOverride(() -> {
                    Typeface reg = null, bold = null, ital = null, mono = null;
                    if (state.enabled && state.hasAnyFont()) {
                        File rf = CustomFontConfig.resolveSlotFile(activity, state.regular);
                        File bf = CustomFontConfig.resolveSlotFile(activity, state.bold);
                        File itf = CustomFontConfig.resolveSlotFile(activity, state.italic);
                        File mf = CustomFontConfig.resolveSlotFile(activity, state.mono);
                        if (rf != null) reg = CustomFontValidator.buildTypefaceSafe(rf, null);
                        if (bf != null) bold = CustomFontValidator.buildTypefaceSafe(bf, null);
                        if (itf != null) ital = CustomFontValidator.buildTypefaceSafe(itf, null);
                        if (mf != null) mono = CustomFontValidator.buildTypefaceSafe(mf, null);
                        if (bold == null && reg != null) {
                            if (state.regular.variableFont && rf != null) {
                                bold = CustomFontValidator.buildTypefaceSafe(rf, "'wght' 600");
                            }
                            if (bold == null) bold = Typeface.create(reg, Typeface.BOLD);
                        }
                        if (ital == null && reg != null) ital = Typeface.create(reg, Typeface.ITALIC);
                    }
                    prevReg.setTypeface(reg != null ? reg : Typeface.DEFAULT);
                    prevBold.setTypeface(bold != null ? bold : Typeface.DEFAULT_BOLD);
                    prevItalic.setTypeface(ital != null ? ital : Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
                    prevMono.setTypeface(mono != null ? mono : Typeface.MONOSPACE);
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
            masterRow.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                    CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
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
                    CreditsSheet.dp(activity, 48), CreditsSheet.dp(activity, 28));
            if (rtl) {
                msLp.rightMargin = CreditsSheet.dp(activity, 12);
                masterRow.addView(masterSw, msLp);
                masterRow.addView(masterTitle, mtLp);
            } else {
                mtLp.rightMargin = CreditsSheet.dp(activity, 12);
                masterRow.addView(masterTitle, mtLp);
                masterRow.addView(masterSw, msLp);
            }
            Runnable toggleMaster = () -> {
                if (!state.enabled && !state.hasAnyFont()) {
                    Toast.makeText(activity, Translator.get(Keys.CustomFontImportFirst), Toast.LENGTH_SHORT).show();
                    return;
                }
                state.enabled = !state.enabled;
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
            hLp.setMargins(CreditsSheet.dp(activity, 16), 0, CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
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
                slotsCard.addView(CreditsSheet.createDivider(activity, p));
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                        CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 12));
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
                clearBtn.setTextColor(Color.rgb(229, 72, 77));
                clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
                clearBtn.setPadding(CreditsSheet.dp(activity, 10), CreditsSheet.dp(activity, 4),
                        CreditsSheet.dp(activity, 10), CreditsSheet.dp(activity, 4));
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
                pickBtn.setTextColor(p.accentBlue);
                pickBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                pickBtn.setTypeface(mediumTf);
                GradientDrawable pbg = new GradientDrawable();
                pbg.setCornerRadius(CreditsSheet.dp(activity, 9));
                pbg.setColor(p.accentSoft);
                pickBtn.setBackground(pbg);
                pickBtn.setPadding(CreditsSheet.dp(activity, 10), CreditsSheet.dp(activity, 6),
                        CreditsSheet.dp(activity, 10), CreditsSheet.dp(activity, 6));
                UiDesign.attachPressScale(pickBtn);

                View.OnClickListener pickListener = v -> UiFilePicker.openDocument(activity, "*/*", null, uri -> {
                    if (uri == null) return;
                    MessageStorage.getStorage().post(() -> importFontFromUri(
                            activity, uri, slotFileNames[idx], (ok, displayName, isVar) -> mainHandler.post(() -> {
                                if (activity.isFinishing()) return;
                                if (!ok) {
                                    Toast.makeText(activity, Translator.get(Keys.CustomFontInvalidFile), Toast.LENGTH_LONG).show();
                                    return;
                                }
                                CustomFontConfig.SlotInfo slot = getSlot(state, idx);
                                slot.fileName = slotFileNames[idx];
                                slot.displayName = displayName;
                                slot.variableFont = isVar;
                                state.enabled = true;
                                persistAndApply.run();
                                Toast.makeText(activity, Translator.get(Keys.CustomFontAppliedToast), Toast.LENGTH_SHORT).show();
                            })));
                });
                row.setOnClickListener(pickListener);
                pickBtn.setOnClickListener(pickListener);

                LinearLayout.LayoutParams slotTextLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                slotTextLp.rightMargin = CreditsSheet.dp(activity, 8);
                row.addView(textCol, slotTextLp);
                row.addView(clearBtn);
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
            });

            TextView restartBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.RestartApp), UiSheetComponents.BUTTON_PRIMARY);
            restartBtn.setOnClickListener(v -> RestartTrampolineActivity.restartHost(activity));

            LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0, CreditsSheet.dp(activity, 42), 1f);
            r1.rightMargin = CreditsSheet.dp(activity, 8);
            footer.addView(resetBtn, r1);
            footer.addView(restartBtn, new LinearLayout.LayoutParams(0, CreditsSheet.dp(activity, 42), 1f));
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
