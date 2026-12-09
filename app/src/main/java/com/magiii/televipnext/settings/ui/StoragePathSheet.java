package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.storage.SmartSavePathBuilder;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.utils.Utils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Bottom sheet for configuring Custom Storage Path (FR-128) and Smart Save Folders.
 */
final class StoragePathSheet {

    private StoragePathSheet() {}

    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean v); }

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            Handler mainHandler = new Handler(Looper.getMainLooper());

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CustomStoragePath), 0.90f, 680);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            final StoragePathConfig.State state = StoragePathConfig.load().copy();
            final boolean hasSdCard = StoragePathHooks.findRemovableSdCardMediaDir(activity) != null;

            // 1. Master Toggle Card
            LinearLayout toggleCard = createCard(activity, p);

            // 2. Mode A — Media Storage Root Card
            LinearLayout modeACard = createCard(activity, p);
            modeACard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.StorageModeASection),
                    Color.rgb(255, 77, 126), UiDesign.ICON_MEDIA));

            // 3. Mode B — Smart Save Folders Card
            LinearLayout modeBCard = createCard(activity, p);
            modeBCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.StorageModeBSection),
                    Color.rgb(0, 122, 255), UiDesign.ICON_CONNECTIONS));

            final Runnable[] refreshChips = new Runnable[1];
            final Runnable[] refreshPreview = new Runnable[1];
            final LinearLayout[] customPathBoxHolder = new LinearLayout[1];

            Runnable persistAndRefresh = () -> {
                StoragePathConfig.save(state);
                if (state.enabled) {
                    StoragePathHooks.init();
                }
                StoragePathHooks.applyLiveMediaPathsRefresh(activity);
                float alpha = state.enabled ? 1.0f : 0.55f;
                modeACard.setAlpha(alpha);
                modeBCard.setAlpha(alpha);
                if (refreshChips[0] != null) refreshChips[0].run();
                if (customPathBoxHolder[0] != null) {
                    customPathBoxHolder[0].setVisibility(
                            state.mediaMode == StoragePathConfig.MEDIA_MODE_CUSTOM ? View.VISIBLE : View.GONE);
                }
                if (refreshPreview[0] != null) refreshPreview[0].run();
                if (onChanged != null) onChanged.run();
            };

            addToggleRow(activity, p, rtl, toggleCard, Keys.CustomStoragePath, null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(Keys.CustomStoragePathHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.setMargins(CreditsSheet.dp(activity, 16), 0, CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
            toggleCard.addView(hintTv, hLp);
            content.addView(toggleCard, matchWrap());

            // Mode A Preset Chips
            modeACard.addView(CreditsSheet.createDivider(activity, p));
            LinearLayout modeABox = new LinearLayout(activity);
            modeABox.setOrientation(LinearLayout.VERTICAL);
            modeABox.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                    CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));

            List<Integer> modeIds = new ArrayList<>();
            List<String> modeLabels = new ArrayList<>();
            modeIds.add(StoragePathConfig.MEDIA_MODE_DEFAULT);
            modeLabels.add(Translator.get(Keys.StoragePresetDefault));
            modeIds.add(StoragePathConfig.MEDIA_MODE_ACCESSIBLE);
            modeLabels.add(Translator.get(Keys.StoragePresetAccessible));
            if (hasSdCard) {
                modeIds.add(StoragePathConfig.MEDIA_MODE_SDCARD);
                modeLabels.add(Translator.get(Keys.StoragePresetSdCard));
            }
            modeIds.add(StoragePathConfig.MEDIA_MODE_CUSTOM);
            modeLabels.add(Translator.get(Keys.StoragePresetCustom));

            LinearLayout chipRow = new LinearLayout(activity);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            final TextView[] chips = new TextView[modeIds.size()];
            for (int i = 0; i < modeIds.size(); i++) {
                final int modeVal = modeIds.get(i);
                TextView chip = new TextView(activity);
                chip.setText(modeLabels.get(i));
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                chip.setTypeface(mediumTf);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(CreditsSheet.dp(activity, 6), CreditsSheet.dp(activity, 8),
                        CreditsSheet.dp(activity, 6), CreditsSheet.dp(activity, 8));
                chip.setOnClickListener(v -> {
                    state.mediaMode = modeVal;
                    persistAndRefresh.run();
                });
                chips[i] = chip;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) clp.leftMargin = CreditsSheet.dp(activity, 6);
                chipRow.addView(chip, clp);
            }
            modeABox.addView(chipRow, matchWrap());

            TextView modeAPreviewTv = new TextView(activity);
            modeAPreviewTv.setTextColor(p.textSecondary);
            modeAPreviewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            modeAPreviewTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            modeAPreviewTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams mpLp = matchWrap();
            mpLp.topMargin = CreditsSheet.dp(activity, 8);
            modeABox.addView(modeAPreviewTv, mpLp);

            // Custom Path Input + Live Probe Button
            LinearLayout customPathBox = new LinearLayout(activity);
            customPathBox.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cpbLp = matchWrap();
            cpbLp.topMargin = CreditsSheet.dp(activity, 8);

            LinearLayout inputRow = new LinearLayout(activity);
            inputRow.setOrientation(LinearLayout.HORIZONTAL);
            inputRow.setGravity(Gravity.CENTER_VERTICAL);

            EditText customPathEt = new EditText(activity);
            customPathEt.setHint("/sdcard/Telegram");
            customPathEt.setText(state.customMediaPath);
            customPathEt.setSingleLine(true);
            customPathEt.setTextColor(p.textPrimary);
            customPathEt.setHintTextColor(p.textSecondary);
            customPathEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            customPathEt.setPadding(CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 9),
                    CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 9));
            customPathEt.setBackground(UiDesign.createPillDrawable(p, CreditsSheet.dp(activity, 10)));

            TextView testBtn = new TextView(activity);
            testBtn.setText(Translator.get(Keys.StorageTestPathBtn));
            testBtn.setTextColor(Color.WHITE);
            testBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            testBtn.setTypeface(mediumTf);
            testBtn.setPadding(CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 9),
                    CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 9));
            GradientDrawable tbg = new GradientDrawable();
            tbg.setCornerRadius(CreditsSheet.dp(activity, 10));
            tbg.setColor(p.accentBlue);
            testBtn.setBackground(tbg);

            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            etLp.rightMargin = CreditsSheet.dp(activity, 8);
            inputRow.addView(customPathEt, etLp);
            inputRow.addView(testBtn);
            customPathBox.addView(inputRow, matchWrap());

            TextView probeStatusTv = new TextView(activity);
            probeStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            probeStatusTv.setVisibility(View.GONE);
            LinearLayout.LayoutParams psLp = matchWrap();
            psLp.topMargin = CreditsSheet.dp(activity, 6);
            customPathBox.addView(probeStatusTv, psLp);

            testBtn.setOnClickListener(v -> {
                String raw = customPathEt.getText() != null ? customPathEt.getText().toString().trim() : "";
                String norm = SmartSavePathBuilder.normalizeCustomPath(raw);
                if (norm.isEmpty()) {
                    probeStatusTv.setTextColor(Color.rgb(229, 72, 77));
                    probeStatusTv.setText(Translator.get(Keys.StorageProbeDenied));
                    probeStatusTv.setVisibility(View.VISIBLE);
                    return;
                }
                state.customMediaPath = norm;
                StoragePathConfig.save(state);
                MessageStorage.getStorage().post(() -> {
                    boolean ok = StoragePathHooks.probeWritableDirectory(new File(norm));
                    mainHandler.post(() -> {
                        if (activity.isFinishing()) return;
                        probeStatusTv.setVisibility(View.VISIBLE);
                        if (ok) {
                            probeStatusTv.setTextColor(Color.rgb(42, 168, 92));
                            probeStatusTv.setText(Translator.get(Keys.StorageProbeWritable));
                            StoragePathHooks.applyLiveMediaPathsRefresh(activity);
                        } else {
                            probeStatusTv.setTextColor(Color.rgb(229, 72, 77));
                            probeStatusTv.setText(Translator.get(Keys.StorageProbeDenied));
                        }
                        if (refreshPreview[0] != null) refreshPreview[0].run();
                    });
                });
            });

            customPathBoxHolder[0] = customPathBox;
            modeABox.addView(customPathBox, cpbLp);
            modeACard.addView(modeABox, matchWrap());

            addToggleRow(activity, p, rtl, modeACard,
                    Keys.StorageNoMedia, Keys.StorageNoMediaDesc,
                    () -> state.createNoMediaFile, v -> state.createNoMediaFile = v,
                    persistAndRefresh, true);

            content.addView(modeACard, topMarginLp(activity, 12));

            // Mode B — Smart Save Folders controls
            addToggleRow(activity, p, rtl, modeBCard,
                    Keys.StorageSmartSave, Keys.StorageSmartSaveDesc,
                    () -> state.smartSaveEnabled, v -> state.smartSaveEnabled = v,
                    persistAndRefresh, true);

            // Base folder input
            modeBCard.addView(CreditsSheet.createDivider(activity, p));
            LinearLayout baseBox = new LinearLayout(activity);
            baseBox.setOrientation(LinearLayout.VERTICAL);
            baseBox.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                    CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));

            TextView baseLbl = new TextView(activity);
            baseLbl.setText(Translator.get(Keys.StorageBaseFolder));
            baseLbl.setTextColor(p.textPrimary);
            baseLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            baseLbl.setTypeface(mediumTf);
            baseLbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            baseLbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            baseBox.addView(baseLbl);

            EditText baseEt = new EditText(activity);
            baseEt.setHint(StoragePathConfig.DEFAULT_BASE_FOLDER);
            baseEt.setText(state.saveBaseFolder);
            baseEt.setSingleLine(true);
            baseEt.setTextColor(p.textPrimary);
            baseEt.setHintTextColor(p.textSecondary);
            baseEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            baseEt.setPadding(CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 9),
                    CreditsSheet.dp(activity, 12), CreditsSheet.dp(activity, 9));
            baseEt.setBackground(UiDesign.createPillDrawable(p, CreditsSheet.dp(activity, 10)));
            LinearLayout.LayoutParams beLp = matchWrap();
            beLp.topMargin = CreditsSheet.dp(activity, 8);
            baseBox.addView(baseEt, beLp);
            modeBCard.addView(baseBox, matchWrap());

            addToggleRow(activity, p, rtl, modeBCard,
                    Keys.StorageOrganizeByChat, Keys.StorageOrganizeByChatDesc,
                    () -> state.organizeByChat, v -> state.organizeByChat = v,
                    persistAndRefresh, true);

            addToggleRow(activity, p, rtl, modeBCard,
                    Keys.StorageSaveAllDownloads, Keys.StorageSaveAllDownloadsDesc,
                    () -> state.saveAllToDownloads, v -> state.saveAllToDownloads = v,
                    persistAndRefresh, true);

            // Live Smart Save Path Preview
            modeBCard.addView(CreditsSheet.createDivider(activity, p));
            TextView smartPreviewTv = new TextView(activity);
            smartPreviewTv.setTextColor(p.accentBlue);
            smartPreviewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            smartPreviewTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            smartPreviewTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            smartPreviewTv.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 10),
                    CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
            modeBCard.addView(smartPreviewTv, matchWrap());

            content.addView(modeBCard, topMarginLp(activity, 12));

            baseEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    state.saveBaseFolder = SmartSavePathBuilder.sanitizeFolderSegment(
                            s != null ? s.toString() : "", StoragePathConfig.DEFAULT_BASE_FOLDER);
                    StoragePathConfig.save(state);
                    if (refreshPreview[0] != null) refreshPreview[0].run();
                }
            });

            refreshChips[0] = () -> {
                for (int i = 0; i < modeIds.size(); i++) {
                    boolean active = (modeIds.get(i) == state.mediaMode);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(CreditsSheet.dp(activity, 9));
                    bg.setColor(active ? p.accentBlue : p.accentSoft);
                    chips[i].setBackground(bg);
                    chips[i].setTextColor(active ? Color.WHITE : p.textPrimary);
                }
            };

            refreshPreview[0] = () -> {
                File resolvedRoot = StoragePathHooks.resolveModeATargetRoot(activity, state);
                modeAPreviewTv.setText(resolvedRoot != null
                        ? resolvedRoot.getAbsolutePath()
                        : Translator.get(Keys.StorageDefaultPathPreview));

                StoragePathConfig.State previewCfg = state.copy();
                previewCfg.enabled = true;
                String picDir = SmartSavePathBuilder.buildRelativePath(
                        previewCfg.saveAllToDownloads ? "Download" : "Pictures", previewCfg, "Saved Messages");
                String docDir = SmartSavePathBuilder.buildRelativePath("Download", previewCfg, "Saved Messages");
                smartPreviewTv.setText(picDir + "/\n" + docDir + "/");
            };

            float initAlpha = state.enabled ? 1.0f : 0.55f;
            modeACard.setAlpha(initAlpha);
            modeBCard.setAlpha(initAlpha);
            customPathBox.setVisibility(
                    state.mediaMode == StoragePathConfig.MEDIA_MODE_CUSTOM ? View.VISIBLE : View.GONE);
            refreshChips[0].run();
            refreshPreview[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static LinearLayout createCard(Activity act, UiDesign.Palette p) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(act, p.cardRadiusDp)));
        card.setClipToOutline(true);
        return card;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams topMarginLp(Activity act, int dp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = CreditsSheet.dp(act, dp);
        return lp;
    }

    private static void addToggleRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String titleKey,
            String descKey,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        if (withDivider) {
            card.addView(CreditsSheet.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv, matchWrap());

        if (descKey != null) {
            TextView subTv = new TextView(activity);
            subTv.setText(Translator.get(descKey));
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = matchWrap();
            subLp.topMargin = CreditsSheet.dp(activity, 2);
            textCol.addView(subTv, subLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, getter.get(), p);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            swLp.rightMargin = CreditsSheet.dp(activity, 12);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = CreditsSheet.dp(activity, 12);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        Runnable toggle = () -> {
            boolean next = !getter.get();
            setter.set(next);
            sw.setChecked(next, true);
            onUpdate.run();
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());
        card.addView(row, matchWrap());
    }
}
