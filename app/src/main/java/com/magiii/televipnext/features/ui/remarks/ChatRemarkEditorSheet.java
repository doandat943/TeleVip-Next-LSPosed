package com.magiii.televipnext.features.ui.remarks;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;

/**
 * Per-chat Local Remark editor sheet (WeChat-style {@code 备注}), showing an editable alias input,
 * the unmodified original Telegram chat/group/channel name with a one-tap Fill chip, and live save/reset.
 */
public final class ChatRemarkEditorSheet {

    private ChatRemarkEditorSheet() {}

    public static void show(Object chatActivityObj, int account, long dialogId, Runnable onSaved) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || dialogId == 0L) return;

        try {
            final UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final boolean rtl = Translator.isRtl();
            final String originalName = resolveOriginalName(account, dialogId);
            final String existingRemark = ChatRemarksConfig.getStoredRemark(account, dialogId);

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity,
                    p,
                    mediumTf,
                    Translator.get(Keys.ChatRemarks),
                    Translator.get(Keys.ChatRemarkOnlyVisibleToYou),
                    0.72f,
                    500);
            sheet.enableKeyboardInsets();

            LinearLayout content = sheet.content;
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            LinearLayout inner = new LinearLayout(activity);
            inner.setOrientation(LinearLayout.VERTICAL);
            int padH = UiSheetComponents.dp(activity, 16);
            int padV = UiSheetComponents.dp(activity, 14);
            inner.setPadding(padH, padV, padH, padV);

            EditText input = UiSheetComponents.createInput(
                    activity, p, rtl, Translator.get(Keys.ChatRemarkInputHint));
            input.setSingleLine(true);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ChatRemarksConfig.MAX_REMARK_LENGTH)});
            if (existingRemark != null) {
                input.setText(existingRemark);
                input.setSelection(existingRemark.length());
            }
            inner.addView(input, UiSheetComponents.matchWrap());

            // Original Telegram name reference row with one-tap Fill chip
            LinearLayout origRow = new LinearLayout(activity);
            origRow.setOrientation(LinearLayout.HORIZONTAL);
            origRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams origLp = UiSheetComponents.topMarginLp(activity, 10);

            TextView origTv = new TextView(activity);
            origTv.setText(Translator.get(Keys.ChatRemarkOriginalName, originalName));
            origTv.setTextColor(p.textSecondary);
            origTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            origTv.setMaxLines(2);
            origTv.setEllipsize(TextUtils.TruncateAt.END);
            origTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            origTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams origTvLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                origTvLp.leftMargin = UiSheetComponents.dp(activity, 8);
            } else {
                origTvLp.rightMargin = UiSheetComponents.dp(activity, 8);
            }

            TextView fillChip = UiSheetComponents.createCompactChip(
                    activity, p, mediumTf, Translator.get(Keys.ChatRemarkFillOriginal), true);
            fillChip.setOnClickListener(v -> {
                String clean = ChatRemarksConfig.sanitizeRemark(originalName);
                input.setText(clean);
                input.setSelection(clean.length());
                input.requestFocus();
            });

            if (rtl) {
                origRow.addView(fillChip);
                origRow.addView(origTv, origTvLp);
            } else {
                origRow.addView(origTv, origTvLp);
                origRow.addView(fillChip);
            }
            inner.addView(origRow, origLp);

            // Live character counter
            TextView counterTv = new TextView(activity);
            counterTv.setTextColor(p.textSecondary);
            counterTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            counterTv.setGravity(rtl ? Gravity.LEFT : Gravity.RIGHT);
            counterTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            Runnable updateCounter = () -> {
                int len = input.getText() != null ? input.getText().length() : 0;
                counterTv.setText(len + " / " + ChatRemarksConfig.MAX_REMARK_LENGTH);
            };
            updateCounter.run();
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) { updateCounter.run(); }
            });
            inner.addView(counterTv, UiSheetComponents.topMarginLp(activity, 6));

            card.addView(inner, UiSheetComponents.matchWrap());
            content.addView(card, UiSheetComponents.matchWrap());

            // Save button
            TextView saveBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.Done), UiSheetComponents.BUTTON_PRIMARY);
            saveBtn.setOnClickListener(v -> {
                String val = input.getText() != null ? input.getText().toString() : "";
                String sanitized = ChatRemarksConfig.sanitizeRemark(val);
                if (!sanitized.isEmpty() && !ChatRemarksConfig.isEnabled()) {
                    ChatRemarksConfig.setEnabled(true);
                }
                ChatRemarksConfig.setRemark(account, dialogId, sanitized);
                ChatRemarksHooks.init();
                ChatRemarksHooks.refreshForDialog(account, dialogId);
                if (onSaved != null) onSaved.run();
                Toast.makeText(
                        activity,
                        Translator.get(sanitized.isEmpty() ? Keys.ChatRemarkClearedToast : Keys.ChatRemarkSavedToast),
                        Toast.LENGTH_SHORT).show();
                sheet.dismiss();
            });
            content.addView(saveBtn, UiSheetComponents.topMarginLp(activity, 12));

            // Reset to original button when a remark is already set
            if (existingRemark != null) {
                TextView resetBtn = UiSheetComponents.createActionButton(
                        activity, p, mediumTf, Translator.get(Keys.ChatRemarkReset), UiSheetComponents.BUTTON_DANGER);
                resetBtn.setOnClickListener(v -> {
                    ChatRemarksConfig.clearRemark(account, dialogId);
                    ChatRemarksHooks.init();
                    ChatRemarksHooks.refreshForDialog(account, dialogId);
                    if (onSaved != null) onSaved.run();
                    Toast.makeText(activity, Translator.get(Keys.ChatRemarkClearedToast), Toast.LENGTH_SHORT).show();
                    sheet.dismiss();
                });
                content.addView(resetBtn, UiSheetComponents.topMarginLp(activity, 8));
            }

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String resolveOriginalName(int account, long dialogId) {
        String title = LocalDialogCatalog.resolvePeerTitle(account, dialogId);
        if (title != null && !title.trim().isEmpty()) {
            return title.trim();
        }
        return String.valueOf(dialogId);
    }
}
