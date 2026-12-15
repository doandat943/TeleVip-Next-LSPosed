package com.magiii.televipnext.settings.about;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.FeatureHookBootstrapper;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient;

import java.io.File;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * In-sheet Bug Report sub-page pushed from {@link CreditsSheet}.
 * Prepares privacy-safe environment diagnostics and recent error logs automatically without
 * requiring manual form entry, then sends the full {@code .txt} report directly as a file
 * attachment to the developer's Telegram support bot and opens the chat.
 */
public final class BugReportSheet {

    private static final int BUG_BADGE_COLOR = Color.rgb(249, 115, 22);

    private final Activity activity;
    private final UiBottomSheet sheet;
    private final UiDesign.Palette p;
    private final Typeface mediumTf;
    private final boolean rtl;
    private final String displayHandle;
    private final String reportId;
    private final AtomicBoolean sending = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private DiagnosticReportBuilder.EnvironmentSnapshot snapshot;
    private TelegramChannelClient.Handle activeResolveHandle;
    private Runnable pendingDispatchRunnable;
    private int snapshotLoadGeneration = 0;

    private String selectedCategoryKey = "";
    private final List<CategoryChip> categoryChips = new ArrayList<>();
    private EditText descriptionEt;

    private boolean includeFeatures = true;
    private boolean includeLogs = true;
    private boolean userToggledIncludeLogs = false;
    private boolean previewExpanded = false;

    private TextView moduleValueTv;
    private TextView frameworkValueTv;
    private TextView hooksValueTv;
    private TextView clientValueTv;
    private TextView mappingValueTv;
    private TextView deviceValueTv;
    private TextView systemValueTv;
    private TextView featuresValueTv;
    private TextView logsValueTv;
    private View includeLogsRow;
    private TextView previewToggleTv;
    private ImageView previewChevronIv;
    private TextView previewBodyTv;
    private TextView sendBtnTv;
    private TextView copyBtnTv;
    private TextView saveBtnTv;
    private View clearLogsBtn;

    private static final String[] CATEGORY_KEYS = {
            Keys.BugReportCategoryCrash,
            Keys.BugReportCategoryUi,
            Keys.BugReportCategoryGhost,
            Keys.BugReportCategoryAi,
            Keys.BugReportCategoryMedia,
            Keys.BugReportCategoryMessages,
            Keys.BugReportCategoryOther
    };

    private static final class CategoryChip {
        final String key;
        final TextView view;

        CategoryChip(String key, TextView view) {
            this.key = key;
            this.view = view;
        }
    }

    private BugReportSheet(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            String botHandle) {
        this.activity = activity;
        this.sheet = sheet;
        this.p = p;
        this.mediumTf = mediumTf;
        this.rtl = Translator.isRtl();
        this.displayHandle = DiagnosticReportBuilder.formatDisplayHandle(botHandle);
        this.reportId = DiagnosticReportBuilder.ReportMetadata.generateReportId();
    }

    public static void pushInto(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            String botHandle) {
        if (activity == null || sheet == null) return;
        try {
            new BugReportSheet(activity, sheet, p, mediumTf, botHandle).render();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private void render() {
        LinearLayout page = sheet.pushPage(Translator.get(Keys.BugReportTitle), this::onPageClosed);
        if (page == null) return;
        DiagnosticLogBuffer.recordBreadcrumbDefault("Screen", "BugReport");

        // 1. Helpful intro banner (explains 1-tap file attachment + natural chat workflow)
        page.addView(buildIntroBanner(), UiSheetComponents.matchWrap());

        // 2. Auto-collected diagnostics summary + live expandable preview
        LinearLayout.LayoutParams diagLp = UiSheetComponents.matchWrap();
        diagLp.topMargin = dp(12);
        page.addView(buildDiagnosticsCard(), diagLp);

        // 3. Optional issue details (category + short description baked into .txt & caption)
        LinearLayout.LayoutParams issueLp = UiSheetComponents.matchWrap();
        issueLp.topMargin = dp(12);
        page.addView(buildIssueDetailsCard(), issueLp);

        // 4. Privacy toggles card
        LinearLayout.LayoutParams privLp = UiSheetComponents.matchWrap();
        privLp.topMargin = dp(12);
        page.addView(buildPrivacyCard(), privLp);

        // 5. Action buttons (Primary: Send .txt to bot | Secondary: Copy Full & Save .txt | Optional: Clear logs)
        LinearLayout.LayoutParams actLp = UiSheetComponents.matchWrap();
        actLp.topMargin = dp(14);
        page.addView(buildActionsSection(), actLp);

        refreshDynamicViews();
        loadDiagnosticsAsync(true);
    }

    private void onPageClosed() {
        closed.set(true);
        snapshotLoadGeneration++;
        TelegramChannelClient.Handle h = activeResolveHandle;
        activeResolveHandle = null;
        if (h != null) {
            try { h.cancel(); } catch (Throwable ignored) {}
        }
        Runnable pending = pendingDispatchRunnable;
        pendingDispatchRunnable = null;
        if (pending != null) {
            MainThread.removeCallbacks(pending);
        }
    }

    private boolean isInactive() {
        return closed.get() || activity.isFinishing() || !sheet.dialog.isShowing();
    }

    private View buildIntroBanner() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.accentSoft);
        bg.setCornerRadius(dp(p.cardRadiusDp));
        box.setBackground(bg);

        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(UiDesign.badgeDrawable(
                p, p.accentBlue, dp(8), UiVectorIcons.ICON_TELEGRAM, p.tokens.onAccentText));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(30), dp(30));

        TextView tv = new TextView(activity);
        tv.setText(Translator.get(Keys.BugReportHint, displayHandle));
        tv.setTextColor(p.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setLineSpacing(dp(2.5f), 1.0f);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        if (rtl) {
            iconLp.leftMargin = dp(12);
            box.addView(tv, tvLp);
            box.addView(icon, iconLp);
        } else {
            iconLp.rightMargin = dp(12);
            box.addView(icon, iconLp);
            box.addView(tv, tvLp);
        }
        return box;
    }

    private View buildDiagnosticsCard() {
        LinearLayout card = CreditsItemRenderer.createOptionsCard(
                activity, p, mediumTf, BUG_BADGE_COLOR, UiVectorIcons.ICON_BUG, Keys.BugReportSectionDiagnostics);

        moduleValueTv = addInfoRow(card, Translator.get(Keys.BugReportModuleLabel), "...");
        frameworkValueTv = addInfoRow(card, Translator.get(Keys.BugReportFrameworkLabel), "...");
        hooksValueTv = addInfoRow(card, Translator.get(Keys.BugReportHooksLabel), "...");
        clientValueTv = addInfoRow(card, Translator.get(Keys.BugReportClientLabel), "...");
        mappingValueTv = addInfoRow(card, Translator.get(Keys.BugReportResolverLabel), "...");
        deviceValueTv = addInfoRow(card, Translator.get(Keys.BugReportDeviceLabel), "...");
        systemValueTv = addInfoRow(card, Translator.get(Keys.BugReportSystemLabel), "...");
        featuresValueTv = addInfoRow(card, Translator.get(Keys.BugReportFeaturesLabel), "...");
        logsValueTv = addInfoRow(card, Translator.get(Keys.BugReportLogsLabel), "...");

        // Expandable live preview toggle
        card.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout toggleRow = new LinearLayout(activity);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        toggleRow.setPadding(dp(16), dp(11), dp(16), dp(11));
        toggleRow.setMinimumHeight(dp(44));
        toggleRow.setBackground(UiDesign.createRowRipple(p.ripple));

        previewToggleTv = new TextView(activity);
        previewToggleTv.setTextColor(p.tokens.accentText);
        previewToggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        previewToggleTv.setTypeface(mediumTf);
        previewToggleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        previewToggleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        previewChevronIv = new ImageView(activity);
        previewChevronIv.setImageDrawable(UiVectorIcons.chevronDown(p.tokens.accentText));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(14), dp(14));
        LinearLayout.LayoutParams togTvLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            chevLp.rightMargin = dp(8);
            toggleRow.addView(previewChevronIv, chevLp);
            toggleRow.addView(previewToggleTv, togTvLp);
        } else {
            chevLp.leftMargin = dp(8);
            toggleRow.addView(previewToggleTv, togTvLp);
            toggleRow.addView(previewChevronIv, chevLp);
        }

        toggleRow.setOnClickListener(v -> {
            previewExpanded = !previewExpanded;
            refreshDynamicViews();
        });
        card.addView(toggleRow, UiSheetComponents.matchWrap());

        previewBodyTv = new TextView(activity);
        previewBodyTv.setTypeface(Typeface.MONOSPACE);
        previewBodyTv.setTextColor(p.textSecondary);
        previewBodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        previewBodyTv.setLineSpacing(dp(2f), 1.0f);
        previewBodyTv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        previewBodyTv.setTextDirection(View.TEXT_DIRECTION_LTR);
        previewBodyTv.setGravity(Gravity.LEFT);
        previewBodyTv.setTextIsSelectable(true);
        previewBodyTv.setPadding(dp(12), dp(10), dp(12), dp(10));
        previewBodyTv.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(10)));
        previewBodyTv.setVisibility(View.GONE);

        LinearLayout.LayoutParams codeLp = UiSheetComponents.matchWrap();
        codeLp.setMargins(dp(14), dp(2), dp(14), dp(14));
        card.addView(previewBodyTv, codeLp);

        return card;
    }

    private TextView addInfoRow(LinearLayout card, String label, String value) {
        card.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));

        TextView labelTv = new TextView(activity);
        labelTv.setText(label);
        labelTv.setTextColor(p.textSecondary);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setMaxWidth(dp(150));

        TextView valueTv = new TextView(activity);
        valueTv.setText(value);
        valueTv.setTextColor(p.textPrimary);
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        valueTv.setTypeface(mediumTf);
        valueTv.setMaxLines(2);
        valueTv.setEllipsize(TextUtils.TruncateAt.END);
        valueTv.setGravity(rtl ? Gravity.LEFT : Gravity.RIGHT);
        valueTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        if (rtl) {
            labelLp.leftMargin = dp(12);
            row.addView(valueTv, valueLp);
            row.addView(labelTv, labelLp);
        } else {
            labelLp.rightMargin = dp(12);
            row.addView(labelTv, labelLp);
            row.addView(valueTv, valueLp);
        }
        card.addView(row, UiSheetComponents.matchWrap());
        return valueTv;
    }

    private View buildIssueDetailsCard() {
        LinearLayout card = CreditsItemRenderer.createOptionsCard(
                activity, p, mediumTf, p.accentBlue, UiVectorIcons.ICON_MESSAGES, Keys.BugReportSectionIssue);
        card.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout inner = new LinearLayout(activity);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(16), dp(12), dp(16), dp(14));

        TextView catLabel = new TextView(activity);
        catLabel.setText(Translator.get(Keys.BugReportCategoryLabel));
        catLabel.setTextColor(p.textSecondary);
        catLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        catLabel.setTypeface(mediumTf);
        catLabel.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        catLabel.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        inner.addView(catLabel, UiSheetComponents.matchWrap());

        UiWrapFlowLayout chipGroup = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
        categoryChips.clear();
        for (int i = 0; i < CATEGORY_KEYS.length; i++) {
            final String key = CATEGORY_KEYS[i];
            TextView chip = new TextView(activity);
            chip.setText(Translator.get(key));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            chip.setTypeface(mediumTf);
            chip.setSingleLine(true);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            chip.setOnClickListener(v -> {
                selectedCategoryKey = key.equals(selectedCategoryKey) ? "" : key;
                refreshCategoryChipStyles();
                if (previewExpanded) {
                    refreshDynamicViews();
                }
            });
            UiDesign.attachPressScale(chip);
            chipGroup.addView(chip);
            categoryChips.add(new CategoryChip(key, chip));
        }
        LinearLayout.LayoutParams groupLp = UiSheetComponents.matchWrap();
        groupLp.topMargin = dp(8);
        inner.addView(chipGroup, groupLp);
        refreshCategoryChipStyles();

        descriptionEt = new EditText(activity);
        descriptionEt.setHint(Translator.get(Keys.BugReportDescriptionHint));
        descriptionEt.setHintTextColor(p.textMuted);
        descriptionEt.setTextColor(p.textPrimary);
        descriptionEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        descriptionEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP);
        descriptionEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        descriptionEt.setMinLines(2);
        descriptionEt.setMaxLines(4);
        descriptionEt.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        descriptionEt.setImeOptions(EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        descriptionEt.setPadding(dp(12), dp(10), dp(12), dp(10));
        descriptionEt.setBackground(UiDesign.createInsetSurfaceDrawable(p, dp(10)));
        descriptionEt.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (previewExpanded) {
                    refreshDynamicViews();
                }
            }
        });
        LinearLayout.LayoutParams etLp = UiSheetComponents.matchWrap();
        etLp.topMargin = dp(10);
        inner.addView(descriptionEt, etLp);

        card.addView(inner, UiSheetComponents.matchWrap());
        return card;
    }

    private void refreshCategoryChipStyles() {
        float r = dp(14);
        for (CategoryChip item : categoryChips) {
            boolean active = item.key.equals(selectedCategoryKey);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(r);
            bg.setColor(active ? p.accentSoft : p.pillFillTop);
            if (active) {
                bg.setStroke(Math.max(1, dp(1f)), p.accentBlue);
            }
            item.view.setBackground(bg);
            item.view.setTextColor(active ? p.tokens.accentText : p.textSecondary);
        }
    }

    private DiagnosticReportBuilder.ReportMetadata buildMetadata() {
        String cat = !selectedCategoryKey.isEmpty() ? Translator.get(selectedCategoryKey) : "";
        String desc = (descriptionEt != null && descriptionEt.getText() != null)
                ? descriptionEt.getText().toString().trim()
                : "";
        return new DiagnosticReportBuilder.ReportMetadata(reportId, cat, desc);
    }

    private View buildPrivacyCard() {
        LinearLayout card = CreditsItemRenderer.createOptionsCard(
                activity, p, mediumTf, Color.rgb(52, 199, 89), UiVectorIcons.ICON_VAULT, Keys.BugReportSectionPrivacy);

        card.addView(UiSheetComponents.createDivider(activity, p));
        card.addView(CreditsItemRenderer.createSwitchRow(
                activity, p, Keys.BugReportIncludeFeatures, Keys.BugReportIncludeFeaturesDesc,
                includeFeatures, checked -> {
                    includeFeatures = checked;
                    refreshDynamicViews();
                }));

        card.addView(UiSheetComponents.createDivider(activity, p));
        includeLogsRow = CreditsItemRenderer.createSwitchRow(
                activity, p, Keys.BugReportIncludeLogs, Keys.BugReportIncludeLogsDesc,
                includeLogs, checked -> {
                    userToggledIncludeLogs = true;
                    includeLogs = checked;
                    refreshDynamicViews();
                });
        card.addView(includeLogsRow);

        return card;
    }

    private View buildActionsSection() {
        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);

        // Primary CTA: Send .txt report file directly to @televipnext_bot
        sendBtnTv = new TextView(activity);
        sendBtnTv.setText(Translator.get(Keys.BugReportOpenBot, displayHandle));
        sendBtnTv.setTextColor(p.tokens.onAccentText);
        sendBtnTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        sendBtnTv.setTypeface(mediumTf);
        sendBtnTv.setGravity(Gravity.CENTER);
        sendBtnTv.setPadding(dp(16), dp(13), dp(16), dp(13));
        sendBtnTv.setMinimumHeight(dp(48));
        float btnRadius = dp(14);
        sendBtnTv.setBackground(UiDesign.createPrimaryButtonDrawable(p, btnRadius));
        sendBtnTv.setForeground(UiDesign.createPillRippleOverlay(
                ContrastGuard.withAlpha(p.tokens.onAccentText, 46), btnRadius));
        sendBtnTv.setClipToOutline(true);
        sendBtnTv.setOnClickListener(v -> sendReportFileToBot());
        UiDesign.attachPressScale(sendBtnTv);
        container.addView(sendBtnTv, UiSheetComponents.matchWrap());

        // Secondary row: Copy Full Report | Save Log (.txt)
        LinearLayout secRow = new LinearLayout(activity);
        secRow.setOrientation(LinearLayout.HORIZONTAL);
        secRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams secLp = UiSheetComponents.matchWrap();
        secLp.topMargin = dp(10);

        TextView copyBtn = createSecondaryPill(Translator.get(Keys.BugReportCopyFull), p.tokens.accentText, p.accentSoft, false);
        copyBtn.setOnClickListener(v -> copyFullReport());
        copyBtnTv = copyBtn;

        TextView saveBtn = createSecondaryPill(Translator.get(Keys.BugReportSaveFile), p.textPrimary, 0, true);
        final AtomicBoolean saving = new AtomicBoolean(false);
        saveBtn.setOnClickListener(v -> saveFullReportAsync(saving));
        saveBtnTv = saveBtn;

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.setMarginEnd(dp(8));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        secRow.addView(copyBtn, leftLp);
        secRow.addView(saveBtn, rightLp);
        container.addView(secRow, secLp);

        // Tertiary action: Clear Recent Logs (only shown when logs exist)
        int dangerFg = p.tokens.dangerRed;
        int dangerBg = ContrastGuard.withAlpha(dangerFg, p.light ? 26 : 38);
        TextView clearBtn = createSecondaryPill(Translator.get(Keys.BugReportClearLogs), dangerFg, dangerBg, false);
        clearBtn.setOnClickListener(v -> confirmClearRecentLogs());
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearLp.topMargin = dp(10);
        clearLogsBtn = clearBtn;
        container.addView(clearBtn, clearLp);

        return container;
    }

    private TextView createSecondaryPill(String label, int textColor, int bgColor, boolean usePalettePill) {
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMinimumHeight(dp(42));
        tv.setPadding(dp(12), dp(9), dp(12), dp(9));
        float r = dp(12);
        if (usePalettePill) {
            tv.setBackground(UiDesign.createPillDrawable(p, r));
        } else {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(bgColor);
            bg.setCornerRadius(r);
            tv.setBackground(bg);
        }
        tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tv.setClipToOutline(true);
        UiDesign.attachPressScale(tv);
        return tv;
    }

    private void refreshDynamicViews() {
        final DiagnosticReportBuilder.EnvironmentSnapshot snap = snapshot;
        boolean ready = snap != null;
        if (sendBtnTv != null) {
            if (ready) {
                setSendingState(sending.get());
            } else {
                sendBtnTv.setEnabled(false);
                sendBtnTv.setAlpha(0.55f);
            }
        }
        if (copyBtnTv != null) {
            copyBtnTv.setEnabled(ready);
            copyBtnTv.setAlpha(ready ? 1f : 0.55f);
        }
        if (saveBtnTv != null) {
            saveBtnTv.setEnabled(ready);
            saveBtnTv.setAlpha(ready ? 1f : 0.55f);
        }

        if (ready) {
            String modValue = snap.moduleVersion.isEmpty() ? "Unknown" : snap.moduleVersion;
            String frameworkValue = snap.xposedBackend.isEmpty() ? "Unknown" : snap.xposedBackend;
            String hooksValue = formatHooksStatusUi(snap);
            String clientValue = snap.clientVersion.isEmpty()
                    ? snap.clientName
                    : (snap.clientName + " " + snap.clientVersion);
            String compatTag = formatCompatUiTag(snap.clientCompatSummary);
            if (!compatTag.isEmpty()) {
                clientValue = clientValue + " (" + compatTag + ")";
            }
            String mappingValue = formatMappingUi(snap);
            String deviceValue = snap.deviceSummary.isEmpty() ? "Unknown" : snap.deviceSummary;
            String featuresValue = Translator.get(Keys.BugReportFeaturesCount, snap.activeFeatures.size());

            if (moduleValueTv != null) moduleValueTv.setText(modValue);
            if (frameworkValueTv != null) frameworkValueTv.setText(frameworkValue);
            if (hooksValueTv != null) {
                hooksValueTv.setText(hooksValue);
                if (snap.safeModeActive) {
                    hooksValueTv.setTextColor(p.tokens.warningOrange);
                } else if (!snap.failedHooks.isEmpty()) {
                    hooksValueTv.setTextColor(p.tokens.dangerRed);
                } else {
                    hooksValueTv.setTextColor(p.textPrimary);
                }
            }
            if (clientValueTv != null) {
                clientValueTv.setText(clientValue);
                clientValueTv.setTextColor(!compatTag.isEmpty() ? p.tokens.warningOrange : p.textPrimary);
            }
            if (mappingValueTv != null) {
                mappingValueTv.setText(mappingValue);
                mappingValueTv.setTextColor(snap.mappingSummary.startsWith("AutoMapping FAILED")
                        ? p.tokens.warningOrange : p.textPrimary);
            }
            if (deviceValueTv != null) deviceValueTv.setText(deviceValue);
            if (systemValueTv != null) systemValueTv.setText(snap.formatSystemSummary());
            if (featuresValueTv != null) featuresValueTv.setText(featuresValue);
        }

        int logCount = snap != null ? snap.recentLogs.size() : 0;
        if (logsValueTv != null) {
            if (!ready) {
                logsValueTv.setText("...");
                logsValueTv.setTextColor(p.textMuted);
            } else if (logCount > 0) {
                logsValueTv.setText(Translator.get(Keys.BugReportLogsCount, logCount));
                logsValueTv.setTextColor(p.tokens.warningOrange);
            } else {
                logsValueTv.setText(Translator.get(Keys.BugReportLogsEmpty));
                logsValueTv.setTextColor(p.textMuted);
            }
        }
        if (previewToggleTv != null) {
            previewToggleTv.setText(Translator.get(
                    previewExpanded ? Keys.BugReportPreviewHide : Keys.BugReportPreviewShow));
        }
        if (previewChevronIv != null) {
            previewChevronIv.animate().cancel();
            previewChevronIv.animate().rotation(previewExpanded ? 180f : 0f).setDuration(160).start();
        }
        if (previewBodyTv != null) {
            if (previewExpanded) {
                previewBodyTv.setText(ready
                        ? DiagnosticReportBuilder.buildFullReport(snap, buildMetadata(), includeFeatures, includeLogs)
                        : "...");
                previewBodyTv.setVisibility(View.VISIBLE);
            } else {
                previewBodyTv.setVisibility(View.GONE);
            }
        }
        if (clearLogsBtn != null) {
            clearLogsBtn.setVisibility(ready && logCount > 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void loadDiagnosticsAsync(boolean initialLoad) {
        final int gen = ++snapshotLoadGeneration;
        ModuleStorage.getStorage().post(() -> {
            DiagnosticReportBuilder.EnvironmentSnapshot collected = null;
            try {
                collected = DiagnosticReportBuilder.collect(activity);
            } catch (Throwable t) {
                Logger.e(t);
            }
            final DiagnosticReportBuilder.EnvironmentSnapshot result = collected;
            MainThread.post(() -> {
                if (isInactive() || gen != snapshotLoadGeneration || result == null) {
                    return;
                }
                snapshot = result;
                if (initialLoad && !userToggledIncludeLogs) {
                    boolean hasLogs = !result.recentLogs.isEmpty();
                    if (includeLogs != hasLogs) {
                        includeLogs = hasLogs;
                        syncIncludeLogsSwitch(hasLogs);
                    }
                }
                refreshDynamicViews();
            });
        });
    }

    private void syncIncludeLogsSwitch(boolean checked) {
        if (!(includeLogsRow instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) includeLogsRow;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child instanceof UiDesign.PillSwitchView) {
                ((UiDesign.PillSwitchView) child).setChecked(checked, false);
                return;
            }
        }
    }

    private void setSendingState(boolean busy) {
        if (sendBtnTv == null) return;
        sendBtnTv.setEnabled(!busy);
        sendBtnTv.setAlpha(busy ? 0.72f : 1f);
        sendBtnTv.setText(busy
                ? Translator.get(Keys.BugReportSending)
                : Translator.get(Keys.BugReportOpenBot, displayHandle));
    }

    /**
     * Generates the full {@code .txt} diagnostic report, resolves {@code @televipnext_bot},
     * attaches and sends the file directly via Telegram's native {@code SendMessagesHelper},
     * then opens the bot chat so the user can describe the issue or send screenshots naturally.
     * Falls back cleanly to Telegram's native {@code ACTION_SEND} file share picker if direct
     * sending is unavailable.
     */
    private void sendReportFileToBot() {
        DiagnosticReportBuilder.EnvironmentSnapshot snap = snapshot;
        if (snap == null || !sending.compareAndSet(false, true)) return;
        setSendingState(true);

        final int account = safeSelectedAccount();
        final DiagnosticReportBuilder.ReportMetadata metadata = buildMetadata();
        final String fullReport = DiagnosticReportBuilder.buildFullReport(snap, metadata, includeFeatures, includeLogs);
        final String caption = DiagnosticReportBuilder.buildAttachmentCaption(snap, metadata, includeFeatures, includeLogs);

        ModuleStorage.getStorage().post(() -> {
            final File reportFile = DiagnosticReportBuilder.writeTempReportFile(activity, fullReport);
            MainThread.post(() -> {
                if (isInactive()) {
                    sending.set(false);
                    return;
                }
                if (reportFile == null) {
                    fallbackShareOrOpenBot(fullReport, caption);
                    return;
                }
                activeResolveHandle = TelegramChannelClient.resolveUser(account, displayHandle, true, userInfo -> {
                    activeResolveHandle = null;
                    if (isInactive()) {
                        sending.set(false);
                        return;
                    }
                    if (userInfo == null || userInfo.userId <= 0L) {
                        fallbackShareOrOpenBot(fullReport, caption);
                        return;
                    }
                    final long botUserId = userInfo.userId;
                    boolean alreadyStarted = LocalDialogCatalog.hasDialog(account, botUserId);
                    Runnable dispatchDocument = () -> {
                        pendingDispatchRunnable = null;
                        if (isInactive()) {
                            sending.set(false);
                            return;
                        }
                        boolean sent = TelegramChannelClient.sendDocumentToPeer(
                                account, botUserId, reportFile, "text/plain", caption);
                        if (sent) {
                            sending.set(false);
                            setSendingState(false);
                            sheet.showToast(Translator.get(Keys.BugReportOpeningBotToast, displayHandle));
                            openBotChat(botUserId);
                        } else {
                            fallbackShareOrOpenBot(fullReport, caption);
                        }
                    };

                    if (!alreadyStarted) {
                        // First contact with the support bot: send /start first and poll dialog readiness
                        // up to ~1050ms before dispatching the diagnostic attachment.
                        TelegramChannelClient.sendTextToPeer(account, botUserId, "/start");
                        scheduleDispatchAfterStart(account, botUserId, dispatchDocument, 0);
                    } else {
                        dispatchDocument.run();
                    }
                });
            });
        });
    }

    private void scheduleDispatchAfterStart(
            int account, long botUserId, Runnable dispatchDocument, int attempt) {
        Runnable probe = () -> {
            pendingDispatchRunnable = null;
            if (isInactive()) {
                sending.set(false);
                return;
            }
            if (attempt >= 2 || LocalDialogCatalog.hasDialog(account, botUserId)) {
                dispatchDocument.run();
            } else {
                scheduleDispatchAfterStart(account, botUserId, dispatchDocument, attempt + 1);
            }
        };
        pendingDispatchRunnable = probe;
        MainThread.postDelayed(probe, 350L);
    }

    private String formatHooksStatusUi(DiagnosticReportBuilder.EnvironmentSnapshot snap) {
        FeatureHookBootstrapper.HookHealthSnapshot health = FeatureHookBootstrapper.getHookHealthSnapshot();
        if (snap.safeModeActive || health.safeModePaused) {
            return Translator.get(Keys.BugReportHooksSafeMode);
        }
        if (health.totalAttempted <= 0) {
            return snap.hooksSummary.isEmpty() ? Translator.get(Keys.BugReportHooksNotInit) : snap.hooksSummary;
        }
        if (!health.failedTags.isEmpty()) {
            return Translator.get(Keys.BugReportHooksFailedCount,
                    health.succeededCount, health.totalAttempted, health.failedTags.size());
        }
        return Translator.get(Keys.BugReportHooksOkCount, health.succeededCount, health.totalAttempted);
    }

    private String formatMappingUi(DiagnosticReportBuilder.EnvironmentSnapshot snap) {
        if (snap.mappingSummary.isEmpty() || snap.mappingSummary.startsWith("Direct (unobfuscated)")) {
            String suffix = snap.mappingSummary.contains("(Miss:")
                    ? snap.mappingSummary.substring(snap.mappingSummary.indexOf(" (Miss:"))
                    : "";
            return Translator.get(Keys.BugReportResolverDirect) + suffix;
        }
        if (snap.mappingSummary.startsWith("AutoMapping FAILED/Pending")) {
            return Translator.get(Keys.BugReportResolverFailed,
                    snap.mappingSource.isEmpty() ? "error" : snap.mappingSource);
        }
        return snap.mappingSummary;
    }

    private String formatCompatUiTag(String compatSummary) {
        if (compatSummary == null || compatSummary.isEmpty()) return "";
        if (compatSummary.startsWith("NEWER than tested v")) {
            return Translator.get(Keys.BugReportClientNewer,
                    compatSummary.substring("NEWER than tested v".length()));
        }
        if (compatSummary.startsWith("Older than tested v")) {
            int sp = compatSummary.indexOf(" (v");
            if (sp > 0 && compatSummary.endsWith(")")) {
                String max = compatSummary.substring("Older than tested v".length(), sp);
                String cur = compatSummary.substring(sp + 3, compatSummary.length() - 1);
                return Translator.get(Keys.BugReportClientOlder, max, cur);
            }
        }
        return "";
    }

    private static int safeSelectedAccount() {
        try {
            return UserConfig.getSelectedAccount();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private void openBotChat(long botUserId) {
        try {
            if (sheet.dialog.isShowing()) {
                sheet.dialog.dismiss();
            }
        } catch (Throwable ignored) {}

        if (botUserId > 0L) {
            try {
                Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
                if (chatCls != null) {
                    Constructor<?> ctor = chatCls.getDeclaredConstructor(Bundle.class);
                    ctor.setAccessible(true);
                    Bundle args = new Bundle();
                    args.putLong("user_id", botUserId);
                    Object fragment = ctor.newInstance(args);
                    if (NativeFeatureNavigator.presentFragment(activity, fragment, false, false)) {
                        return;
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        String url = DiagnosticReportBuilder.buildTelegramBotUrl(displayHandle);
        CreditsItemRenderer.openUrl(activity, url, null);
    }

    private void fallbackShareOrOpenBot(String fullReport, String caption) {
        ModuleStorage.getStorage().post(() -> {
            final DiagnosticReportBuilder.ExportedReport exported =
                    DiagnosticReportBuilder.exportReportToDownloadsWithUri(activity, fullReport);
            MainThread.post(() -> {
                sending.set(false);
                setSendingState(false);
                if (isInactive()) return;

                if (exported != null && exported.contentUri != null) {
                    try {
                        Intent share = new Intent(Intent.ACTION_SEND);
                        share.setType("text/plain");
                        share.putExtra(Intent.EXTRA_STREAM, exported.contentUri);
                        share.putExtra(Intent.EXTRA_SUBJECT, "TeleVip Next Bug Report");
                        share.putExtra(Intent.EXTRA_TEXT, caption);
                        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        String pkg = !TextUtils.isEmpty(Utils.pkgName) ? Utils.pkgName : activity.getPackageName();
                        if (!TextUtils.isEmpty(pkg)) {
                            share.setPackage(pkg);
                        }
                        if (sheet.dialog.isShowing()) {
                            sheet.dialog.dismiss();
                        }
                        activity.startActivity(share);
                        return;
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }

                if (exported != null && exported.displayPath != null) {
                    sheet.showToast(Translator.get(Keys.BugReportSavedFile, exported.displayPath));
                }
                String url = DiagnosticReportBuilder.buildTelegramBotUrl(displayHandle);
                CreditsItemRenderer.openUrl(activity, url, sheet.dialog);
            });
        });
    }

    private void copyFullReport() {
        DiagnosticReportBuilder.EnvironmentSnapshot snap = snapshot;
        if (snap == null) return;
        String full = DiagnosticReportBuilder.buildFullReport(snap, buildMetadata(), includeFeatures, includeLogs);
        AndroidHelpers.copyToClipboard(activity, "TeleVip Next Diagnostic Report", full);
        sheet.showToast(Translator.get(Keys.BugReportCopiedFull));
    }

    private void saveFullReportAsync(AtomicBoolean saving) {
        DiagnosticReportBuilder.EnvironmentSnapshot snap = snapshot;
        if (snap == null || !saving.compareAndSet(false, true)) return;
        final String full = DiagnosticReportBuilder.buildFullReport(snap, buildMetadata(), includeFeatures, includeLogs);
        ModuleStorage.getStorage().post(() -> {
            String savedPath = null;
            try {
                savedPath = DiagnosticReportBuilder.exportReportToDownloads(activity, full);
            } catch (Throwable t) {
                Logger.e(t);
            }
            final String target = savedPath;
            MainThread.post(() -> {
                saving.set(false);
                if (isInactive()) return;
                if (target != null) {
                    sheet.showToast(Translator.get(Keys.BugReportSavedFile, target));
                } else {
                    sheet.showToast(Translator.get(Keys.BugReportSaveFailed));
                }
            });
        });
    }

    private void confirmClearRecentLogs() {
        if (isInactive()) return;
        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.BugReportClearLogs))
                .setMessage(Translator.get(Keys.BugReportClearLogsConfirm))
                .setPositiveButton(Translator.get(Keys.ClearAction), this::clearRecentLogs)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private void clearRecentLogs() {
        final int gen = ++snapshotLoadGeneration;
        ModuleStorage.getStorage().post(() -> {
            DiagnosticLogBuffer.getDefault().clear();
            DiagnosticReportBuilder.EnvironmentSnapshot collected = null;
            try {
                collected = DiagnosticReportBuilder.collect(activity);
            } catch (Throwable t) {
                Logger.e(t);
            }
            final DiagnosticReportBuilder.EnvironmentSnapshot result = collected;
            MainThread.post(() -> {
                if (isInactive() || gen != snapshotLoadGeneration || result == null) {
                    return;
                }
                snapshot = result;
                refreshDynamicViews();
                sheet.showToast(Translator.get(Keys.BugReportLogsCleared));
            });
        });
    }

    private int dp(float v) {
        return UiSheetComponents.dp(activity, v);
    }

}
