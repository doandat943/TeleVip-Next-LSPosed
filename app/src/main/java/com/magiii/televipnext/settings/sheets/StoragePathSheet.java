package com.magiii.televipnext.settings.sheets;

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
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.storage.SmartSavePathBuilder;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for configuring Custom Storage Path (FR-128) and Smart Save Folders.
 */
public final class StoragePathSheet {

    private StoragePathSheet() {}

    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean v); }

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            Handler mainHandler = new Handler(Looper.getMainLooper());

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CustomStoragePath), 0.90f, 680)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            final StoragePathConfig.State state = StoragePathConfig.load().copy();
            final boolean hasSdCard = StoragePathHooks.findRemovableSdCardMediaDir(activity) != null;

            // 1. Master Toggle Card
            LinearLayout toggleCard = createCard(activity, p);

            // 2. Mode A — Media Storage Root Card
            LinearLayout modeACard = createCard(activity, p);
            modeACard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.StorageModeASection),
                    Color.rgb(255, 77, 126), UiVectorIcons.ICON_MEDIA));

            // 3. Mode B — Smart Save Folders Card
            LinearLayout modeBCard = createCard(activity, p);
            modeBCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.StorageModeBSection),
                    Color.rgb(0, 122, 255), UiVectorIcons.ICON_CONNECTIONS));

            final Runnable[] refreshChips = new Runnable[1];
            final Runnable[] refreshPreview = new Runnable[1];
            final LinearLayout[] customPathBoxHolder = new LinearLayout[1];
            final LinearLayout[] modeBSubGroupHolder = new LinearLayout[1];
            final Runnable[] pendingBaseSave = new Runnable[1];
            final boolean[] baseDirty = {false};

            Runnable syncDimming = () -> {
                float alpha = state.enabled ? 1.0f : 0.55f;
                modeACard.setAlpha(alpha);
                modeBCard.setAlpha(alpha);
                if (modeBSubGroupHolder[0] != null) {
                    modeBSubGroupHolder[0].setAlpha(state.enabled ? (state.smartSaveEnabled ? 1.0f : 0.55f) : 1.0f);
                }
            };

            Runnable flushBaseSave = () -> {
                if (pendingBaseSave[0] != null) {
                    mainHandler.removeCallbacks(pendingBaseSave[0]);
                    pendingBaseSave[0] = null;
                }
                if (!baseDirty[0]) return;
                baseDirty[0] = false;
                final StoragePathConfig.State snapshot = state.copy();
                ModuleStorage.getStorage().post(() -> {
                    StoragePathConfig.save(snapshot);
                    mainHandler.post(() -> {
                        if (onChanged != null) onChanged.run();
                    });
                });
            };

            Runnable persistAndRefresh = () -> {
                if (pendingBaseSave[0] != null) {
                    mainHandler.removeCallbacks(pendingBaseSave[0]);
                    pendingBaseSave[0] = null;
                }
                baseDirty[0] = false;
                StoragePathConfig.save(state);
                if (state.enabled) {
                    StoragePathHooks.init();
                }
                StoragePathHooks.applyLiveMediaPathsRefresh(activity);
                syncDimming.run();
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
            hLp.setMargins(UiSheetComponents.dp(activity, 16), 0, UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            toggleCard.addView(hintTv, hLp);
            content.addView(toggleCard, matchWrap());

            // Mode A Preset Chips
            modeACard.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout modeABox = new LinearLayout(activity);
            modeABox.setOrientation(LinearLayout.VERTICAL);
            modeABox.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));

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
            final float chipRadius = UiSheetComponents.dp(activity, p.usesFloatingChrome ? 11f : 9f);
            for (int i = 0; i < modeIds.size(); i++) {
                final int modeVal = modeIds.get(i);
                TextView chip = new TextView(activity);
                chip.setText(modeLabels.get(i));
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                chip.setTypeface(mediumTf);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                chip.setMinimumHeight(UiSheetComponents.dp(activity, 40));
                chip.setPadding(UiSheetComponents.dp(activity, 6), UiSheetComponents.dp(activity, 9),
                        UiSheetComponents.dp(activity, 6), UiSheetComponents.dp(activity, 9));
                chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipRadius));
                UiDesign.attachPressScale(chip);
                chip.setOnClickListener(v -> {
                    if (state.mediaMode != modeVal) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    state.mediaMode = modeVal;
                    persistAndRefresh.run();
                });
                chips[i] = chip;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) clp.setMarginStart(UiSheetComponents.dp(activity, 6));
                chipRow.addView(chip, clp);
            }
            modeABox.addView(chipRow, matchWrap());

            TextView modeAPreviewTv = new TextView(activity);
            modeAPreviewTv.setTextColor(p.textSecondary);
            modeAPreviewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            modeAPreviewTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            modeAPreviewTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams mpLp = matchWrap();
            mpLp.topMargin = UiSheetComponents.dp(activity, 8);
            modeABox.addView(modeAPreviewTv, mpLp);

            // Custom Path Input + Live Probe Button
            LinearLayout customPathBox = new LinearLayout(activity);
            customPathBox.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cpbLp = matchWrap();
            cpbLp.topMargin = UiSheetComponents.dp(activity, 8);

            LinearLayout inputRow = new LinearLayout(activity);
            inputRow.setOrientation(LinearLayout.HORIZONTAL);
            inputRow.setGravity(Gravity.CENTER_VERTICAL);

            EditText customPathEt = UiSheetComponents.createInput(activity, p, rtl, "/sdcard/Telegram");
            customPathEt.setText(state.customMediaPath);
            customPathEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);

            TextView testBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.StorageTestPathBtn), UiSheetComponents.BUTTON_PRIMARY);
            testBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);

            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            etLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            inputRow.addView(customPathEt, etLp);
            inputRow.addView(testBtn);
            customPathBox.addView(inputRow, matchWrap());

            TextView probeStatusTv = new TextView(activity);
            probeStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            probeStatusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            probeStatusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            probeStatusTv.setVisibility(View.GONE);
            LinearLayout.LayoutParams psLp = matchWrap();
            psLp.topMargin = UiSheetComponents.dp(activity, 6);
            customPathBox.addView(probeStatusTv, psLp);

            testBtn.setOnClickListener(v -> {
                String raw = customPathEt.getText() != null ? customPathEt.getText().toString().trim() : "";
                String norm = SmartSavePathBuilder.normalizeCustomPath(raw);
                if (norm.isEmpty()) {
                    probeStatusTv.setTextColor(p.tokens.dangerRed);
                    probeStatusTv.setText(Translator.get(Keys.StorageProbeDenied));
                    probeStatusTv.setVisibility(View.VISIBLE);
                    return;
                }
                state.customMediaPath = norm;
                final StoragePathConfig.State snap = state.copy();
                ModuleStorage.getStorage().post(() -> {
                    StoragePathConfig.save(snap);
                    boolean ok = StoragePathHooks.probeWritableDirectory(new File(norm));
                    mainHandler.post(() -> {
                        if (activity.isFinishing()) return;
                        probeStatusTv.setVisibility(View.VISIBLE);
                        if (ok) {
                            probeStatusTv.setTextColor(p.tokens.successGreen);
                            probeStatusTv.setText(Translator.get(Keys.StorageProbeWritable));
                            StoragePathHooks.applyLiveMediaPathsRefresh(activity);
                        } else {
                            probeStatusTv.setTextColor(p.tokens.dangerRed);
                            probeStatusTv.setText(Translator.get(Keys.StorageProbeDenied));
                        }
                        if (refreshPreview[0] != null) refreshPreview[0].run();
                        if (onChanged != null) onChanged.run();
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

            LinearLayout modeBSubGroup = new LinearLayout(activity);
            modeBSubGroup.setOrientation(LinearLayout.VERTICAL);
            modeBSubGroupHolder[0] = modeBSubGroup;

            // Base folder input
            modeBSubGroup.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout baseBox = new LinearLayout(activity);
            baseBox.setOrientation(LinearLayout.VERTICAL);
            baseBox.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));

            TextView baseLbl = new TextView(activity);
            baseLbl.setText(Translator.get(Keys.StorageBaseFolder));
            baseLbl.setTextColor(p.textPrimary);
            baseLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            baseLbl.setTypeface(mediumTf);
            baseLbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            baseLbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            baseBox.addView(baseLbl);

            EditText baseEt = UiSheetComponents.createInput(activity, p, rtl, StoragePathConfig.DEFAULT_BASE_FOLDER);
            baseEt.setText(state.saveBaseFolder);
            LinearLayout.LayoutParams beLp = matchWrap();
            beLp.topMargin = UiSheetComponents.dp(activity, 8);
            baseBox.addView(baseEt, beLp);
            modeBSubGroup.addView(baseBox, matchWrap());

            addToggleRow(activity, p, rtl, modeBSubGroup,
                    Keys.StorageOrganizeByChat, Keys.StorageOrganizeByChatDesc,
                    () -> state.organizeByChat, v -> state.organizeByChat = v,
                    persistAndRefresh, true);

            addToggleRow(activity, p, rtl, modeBSubGroup,
                    Keys.StorageSaveAllDownloads, Keys.StorageSaveAllDownloadsDesc,
                    () -> state.saveAllToDownloads, v -> state.saveAllToDownloads = v,
                    persistAndRefresh, true);

            // Live Smart Save Path Preview
            modeBSubGroup.addView(UiSheetComponents.createDivider(activity, p));
            TextView smartPreviewTv = new TextView(activity);
            smartPreviewTv.setTextColor(p.tokens.accentText);
            smartPreviewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            smartPreviewTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            smartPreviewTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            smartPreviewTv.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            modeBSubGroup.addView(smartPreviewTv, matchWrap());

            modeBCard.addView(modeBSubGroup, matchWrap());
            content.addView(modeBCard, topMarginLp(activity, 12));

            baseEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    state.saveBaseFolder = SmartSavePathBuilder.sanitizeFolderSegment(
                            s != null ? s.toString() : "", StoragePathConfig.DEFAULT_BASE_FOLDER);
                    baseDirty[0] = true;
                    if (refreshPreview[0] != null) refreshPreview[0].run();
                    if (pendingBaseSave[0] != null) mainHandler.removeCallbacks(pendingBaseSave[0]);
                    pendingBaseSave[0] = flushBaseSave;
                    mainHandler.postDelayed(pendingBaseSave[0], 350L);
                }
            });

            sheet.dialog.setOnDismissListener(d -> flushBaseSave.run());

            refreshChips[0] = () -> {
                for (int i = 0; i < modeIds.size(); i++) {
                    boolean active = (modeIds.get(i) == state.mediaMode);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(chipRadius);
                    bg.setColor(active ? p.accentBlue : p.accentSoft);
                    chips[i].setBackground(bg);
                    chips[i].setTextColor(active ? p.tokens.onAccentText : p.textPrimary);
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

            syncDimming.run();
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
        card.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(act, p.cardRadiusDp)));
        card.setClipToOutline(true);
        return card;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams topMarginLp(Activity act, int dp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = UiSheetComponents.dp(act, dp);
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
        UiSheetComponents.addToggleRow(activity, p, null, rtl, card,
                Translator.get(titleKey), descKey != null ? Translator.get(descKey) : null,
                getter::get, setter::set, onUpdate, withDivider);
    }
}
