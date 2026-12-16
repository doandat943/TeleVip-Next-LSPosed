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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for configuring Custom Storage Path (FR-128) and Smart Save Folders.
 */
public final class StoragePathSheet {

    private static final UiOptionSpec OPT_MODE_A = UiOptionSpec.of("ModeA", Keys.StorageModeASection);
    private static final UiOptionSpec OPT_NO_MEDIA = UiOptionSpec.of(
            "NoMedia", Keys.StorageNoMedia, Keys.StorageNoMediaDesc);
    private static final UiOptionSpec OPT_SMART_SAVE = UiOptionSpec.of(
            "SmartSave", Keys.StorageSmartSave, Keys.StorageSmartSaveDesc);
    private static final UiOptionSpec OPT_BASE_FOLDER = UiOptionSpec.of("BaseFolder", Keys.StorageBaseFolder);
    private static final UiOptionSpec OPT_ORGANIZE_BY_CHAT = UiOptionSpec.of(
            "OrganizeByChat", Keys.StorageOrganizeByChat, Keys.StorageOrganizeByChatDesc);
    private static final UiOptionSpec OPT_SAVE_ALL_DOWNLOADS = UiOptionSpec.of(
            "SaveAllDownloads", Keys.StorageSaveAllDownloads, Keys.StorageSaveAllDownloadsDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.StoragePath, UiSheetSpec.TAB_CHATS, Keys.MediaSettings)
            .keywords("storage path download folder sdcard gallery nomedia media save organize")
            .options(
                    OPT_MODE_A,
                    OPT_NO_MEDIA,
                    OPT_SMART_SAVE,
                    OPT_BASE_FOLDER,
                    OPT_ORGANIZE_BY_CHAT,
                    OPT_SAVE_ALL_DOWNLOADS)
            .build();

    private StoragePathSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            Handler mainHandler = new Handler(Looper.getMainLooper());

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.StoragePath), 0.90f, 680)
                    .setFixedHeight(true);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            final StoragePathConfig.State state = StoragePathConfig.load().copy();
            final AtomicBoolean dismissed = new AtomicBoolean(false);
            final AtomicInteger previewGen = new AtomicInteger(0);

            LinearLayout toggleCard = ui.card();

            LinearLayout modeACard = ui.card();
            ui.sectionHeader(modeACard, Keys.StorageModeASection,
                    Color.rgb(255, 77, 126), UiVectorIcons.ICON_MEDIA);

            LinearLayout modeBCard = ui.card();
            ui.sectionHeader(modeBCard, Keys.StorageModeBSection,
                    Color.rgb(0, 122, 255), UiVectorIcons.ICON_CONNECTIONS);

            final Runnable[] refreshChips = new Runnable[1];
            final Runnable[] refreshPreview = new Runnable[1];
            final Runnable[] captureInputs = new Runnable[1];
            final LinearLayout[] customPathBoxHolder = new LinearLayout[1];
            final LinearLayout[] modeBSubGroupHolder = new LinearLayout[1];
            final Runnable[] pendingTextSave = new Runnable[1];
            final boolean[] textDirty = {false};
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];

            Runnable syncDimming = () -> {
                float alpha = state.enabled ? 1.0f : 0.55f;
                modeACard.setAlpha(alpha);
                modeBCard.setAlpha(alpha);
                if (modeBSubGroupHolder[0] != null) {
                    modeBSubGroupHolder[0].setAlpha(state.enabled ? (state.smartSaveEnabled ? 1.0f : 0.55f) : 1.0f);
                }
            };

            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            Runnable flushTextSave = () -> {
                if (pendingTextSave[0] != null) {
                    mainHandler.removeCallbacks(pendingTextSave[0]);
                    pendingTextSave[0] = null;
                }
                if (captureInputs[0] != null) captureInputs[0].run();
                if (!textDirty[0]) return;
                textDirty[0] = false;
                final StoragePathConfig.State snapshot = state.copy();
                ModuleStorage.getStorage().post(() -> {
                    StoragePathConfig.save(snapshot);
                    MainThread.post(() -> {
                        if (snapshot.enabled) {
                            StoragePathHooks.init();
                            StoragePathHooks.applyLiveMediaPathsRefresh(activity);
                        }
                        if (onChanged != null) onChanged.run();
                    });
                });
            };

            Runnable persistAndRefresh = () -> {
                if (pendingTextSave[0] != null) {
                    mainHandler.removeCallbacks(pendingTextSave[0]);
                    pendingTextSave[0] = null;
                }
                if (captureInputs[0] != null) captureInputs[0].run();
                textDirty[0] = false;
                final StoragePathConfig.State snapshot = state.copy();
                syncDimming.run();
                if (refreshChips[0] != null) refreshChips[0].run();
                if (customPathBoxHolder[0] != null) {
                    customPathBoxHolder[0].setVisibility(
                            state.mediaMode == StoragePathConfig.MEDIA_MODE_CUSTOM ? View.VISIBLE : View.GONE);
                }
                if (refreshPreview[0] != null) refreshPreview[0].run();
                ModuleStorage.getStorage().post(() -> {
                    StoragePathConfig.save(snapshot);
                    MainThread.post(() -> {
                        if (snapshot.enabled) {
                            StoragePathHooks.init();
                            StoragePathHooks.applyLiveMediaPathsRefresh(activity);
                        }
                        if (onChanged != null) onChanged.run();
                    });
                });
            };

            masterSwRef[0] = UiSheetComponents.addKeyToggleRow(activity, p, rtl, toggleCard, Keys.StoragePath, null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            ui.bindMaster(masterSwRef[0]);

            TextView hintTv = new TextView(activity);
            hintTv.setText(Translator.get(Keys.StoragePathHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.setMargins(UiSheetComponents.dp(activity, 16), 0, UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            toggleCard.addView(hintTv, hLp);
            content.addView(toggleCard, UiSheetComponents.matchWrap());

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
            modeIds.add(StoragePathConfig.MEDIA_MODE_SDCARD);
            modeLabels.add(Translator.get(Keys.StoragePresetSdCard));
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
                    ensureMasterEnabled.run();
                    state.mediaMode = modeVal;
                    persistAndRefresh.run();
                });
                if (modeVal == StoragePathConfig.MEDIA_MODE_SDCARD
                        && state.mediaMode != StoragePathConfig.MEDIA_MODE_SDCARD) {
                    chip.setVisibility(View.GONE);
                }
                chips[i] = chip;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) clp.setMarginStart(UiSheetComponents.dp(activity, 6));
                chipRow.addView(chip, clp);
            }
            ModuleStorage.getStorage().post(() -> {
                boolean hasSd = StoragePathHooks.findRemovableSdCardMediaDir(activity) != null;
                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing()) return;
                    int sdIdx = modeIds.indexOf(StoragePathConfig.MEDIA_MODE_SDCARD);
                    if (sdIdx >= 0 && chips[sdIdx] != null) {
                        chips[sdIdx].setVisibility(
                                hasSd || state.mediaMode == StoragePathConfig.MEDIA_MODE_SDCARD
                                        ? View.VISIBLE : View.GONE);
                    }
                });
            });
            modeABox.addView(chipRow, UiSheetComponents.matchWrap());

            TextView modeAPreviewTv = new TextView(activity);
            modeAPreviewTv.setTextColor(p.textSecondary);
            modeAPreviewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            modeAPreviewTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            modeAPreviewTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams mpLp = UiSheetComponents.matchWrap();
            mpLp.topMargin = UiSheetComponents.dp(activity, 8);
            modeABox.addView(modeAPreviewTv, mpLp);

            LinearLayout customPathBox = new LinearLayout(activity);
            customPathBox.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cpbLp = UiSheetComponents.matchWrap();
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
            customPathBox.addView(inputRow, UiSheetComponents.matchWrap());

            TextView probeStatusTv = new TextView(activity);
            probeStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            probeStatusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            probeStatusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            probeStatusTv.setVisibility(View.GONE);
            LinearLayout.LayoutParams psLp = UiSheetComponents.matchWrap();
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
                ensureMasterEnabled.run();
                if (captureInputs[0] != null) captureInputs[0].run();
                state.customMediaPath = norm;
                textDirty[0] = false;
                syncDimming.run();
                final StoragePathConfig.State snap = state.copy();
                ModuleStorage.getStorage().post(() -> {
                    StoragePathConfig.save(snap);
                    boolean ok = StoragePathHooks.probeWritableDirectory(new File(norm));
                    MainThread.post(() -> {
                        if (dismissed.get() || activity.isFinishing()) return;
                        probeStatusTv.setVisibility(View.VISIBLE);
                        if (ok) {
                            probeStatusTv.setTextColor(p.tokens.successGreen);
                            probeStatusTv.setText(Translator.get(Keys.StorageProbeWritable));
                            if (snap.enabled) {
                                StoragePathHooks.applyLiveMediaPathsRefresh(activity);
                            }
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
            modeACard.addView(modeABox, UiSheetComponents.matchWrap());
            ui.bind(modeABox, OPT_MODE_A);

            ui.toggle(modeACard,
                    OPT_NO_MEDIA,
                    () -> state.createNoMediaFile, v -> { ensureMasterEnabled.run(); state.createNoMediaFile = v; },
                    persistAndRefresh);

            content.addView(modeACard, UiSheetComponents.topMarginLp(activity, 12));

            ui.toggle(modeBCard,
                    OPT_SMART_SAVE,
                    () -> state.smartSaveEnabled, v -> { if (v) ensureMasterEnabled.run(); state.smartSaveEnabled = v; },
                    persistAndRefresh);

            LinearLayout modeBSubGroup = new LinearLayout(activity);
            modeBSubGroup.setOrientation(LinearLayout.VERTICAL);
            modeBSubGroupHolder[0] = modeBSubGroup;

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
            LinearLayout.LayoutParams beLp = UiSheetComponents.matchWrap();
            beLp.topMargin = UiSheetComponents.dp(activity, 8);
            baseBox.addView(baseEt, beLp);
            modeBSubGroup.addView(baseBox, UiSheetComponents.matchWrap());
            ui.bind(baseBox, OPT_BASE_FOLDER);

            ui.toggle(modeBSubGroup,
                    OPT_ORGANIZE_BY_CHAT,
                    () -> state.organizeByChat, v -> { if (v) ensureMasterEnabled.run(); state.organizeByChat = v; },
                    persistAndRefresh);

            ui.toggle(modeBSubGroup,
                    OPT_SAVE_ALL_DOWNLOADS,
                    () -> state.saveAllToDownloads, v -> { if (v) ensureMasterEnabled.run(); state.saveAllToDownloads = v; },
                    persistAndRefresh);

            modeBSubGroup.addView(UiSheetComponents.createDivider(activity, p));
            TextView smartPreviewTv = new TextView(activity);
            smartPreviewTv.setTextColor(p.tokens.accentText);
            smartPreviewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            smartPreviewTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            smartPreviewTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            smartPreviewTv.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
            modeBSubGroup.addView(smartPreviewTv, UiSheetComponents.matchWrap());

            modeBCard.addView(modeBSubGroup, UiSheetComponents.matchWrap());
            content.addView(modeBCard, UiSheetComponents.topMarginLp(activity, 12));

            captureInputs[0] = () -> {
                String rawBase = baseEt.getText() != null ? baseEt.getText().toString() : "";
                String nextBase = SmartSavePathBuilder.sanitizeFolderSegment(
                        rawBase, StoragePathConfig.DEFAULT_BASE_FOLDER);
                if (!nextBase.equals(state.saveBaseFolder)) {
                    state.saveBaseFolder = nextBase;
                    textDirty[0] = true;
                }
                String rawCustom = customPathEt.getText() != null ? customPathEt.getText().toString().trim() : "";
                String nextCustom = rawCustom.isEmpty() ? "" : SmartSavePathBuilder.normalizeCustomPath(rawCustom);
                if (!nextCustom.isEmpty() || rawCustom.isEmpty()) {
                    if (!nextCustom.equals(state.customMediaPath)) {
                        state.customMediaPath = nextCustom;
                        textDirty[0] = true;
                    }
                }
            };

            Runnable scheduleTextSave = () -> {
                textDirty[0] = true;
                if (refreshPreview[0] != null) refreshPreview[0].run();
                if (pendingTextSave[0] != null) mainHandler.removeCallbacks(pendingTextSave[0]);
                pendingTextSave[0] = flushTextSave;
                mainHandler.postDelayed(pendingTextSave[0], 350L);
            };

            baseEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    state.saveBaseFolder = SmartSavePathBuilder.sanitizeFolderSegment(
                            s != null ? s.toString() : "", StoragePathConfig.DEFAULT_BASE_FOLDER);
                    scheduleTextSave.run();
                }
            });

            customPathEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    String raw = s != null ? s.toString().trim() : "";
                    if (raw.isEmpty()) {
                        state.customMediaPath = "";
                        scheduleTextSave.run();
                    } else {
                        String norm = SmartSavePathBuilder.normalizeCustomPath(raw);
                        if (!norm.isEmpty()) {
                            state.customMediaPath = norm;
                            scheduleTextSave.run();
                        }
                    }
                }
            });

            if (sheet.dialog != null) {
                sheet.dialog.setOnDismissListener(d -> {
                    dismissed.set(true);
                    flushTextSave.run();
                });
            }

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
                StoragePathConfig.State previewCfg = state.copy();
                previewCfg.enabled = true;
                String savedChatLabel = Translator.get(Keys.ConfirmSendSavedMessages);
                String picDir = SmartSavePathBuilder.buildRelativePath(
                        previewCfg.saveAllToDownloads ? "Download" : "Pictures", previewCfg, savedChatLabel);
                String docDir = SmartSavePathBuilder.buildRelativePath("Download", previewCfg, savedChatLabel);
                smartPreviewTv.setText(picDir + "/\n" + docDir + "/");

                final int gen = previewGen.incrementAndGet();
                final StoragePathConfig.State modeASnap = state.copy();
                ModuleStorage.getStorage().post(() -> {
                    File resolvedRoot = StoragePathHooks.resolveModeATargetRoot(activity, modeASnap);
                    final String rootLabel = resolvedRoot != null
                            ? resolvedRoot.getAbsolutePath()
                            : Translator.get(Keys.StorageDefaultPathPreview);
                    MainThread.post(() -> {
                        if (dismissed.get() || activity.isFinishing() || previewGen.get() != gen) return;
                        modeAPreviewTv.setText(rootLabel);
                    });
                });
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

}
