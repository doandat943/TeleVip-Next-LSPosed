package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

import java.util.Locale;

/**
 * Bottom sheet for configuring custom message timestamp formats (FR-054) and independent
 * timezone overrides (FR-055) with live preview and quick preset chips.
 */
final class MessageTimeFormatSheet {

    private MessageTimeFormatSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            Handler mainHandler = new Handler(Looper.getMainLooper());
            final MessageTimeConfig.State working = MessageTimeConfig.getCopy();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CustomMessageTimeFormat), 0.88f, 680);
            sheet.enableKeyboardInsets();
            TextView toastView = sheet.attachToastOverlay();
            final Runnable[] hideToast = new Runnable[1];
            LinearLayout content = sheet.content;

            // Live preview card
            LinearLayout previewCard = UiSheetComponents.createCard(activity, p);
            previewCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf,
                    Translator.get(Keys.MessageTimePreviewLabel), Color.rgb(42, 133, 255), UiDesign.ICON_UI));
            final TextView previewTv = new TextView(activity);
            previewTv.setTextColor(p.tokens.accentText);
            previewTv.setTypeface(mediumTf);
            previewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
            previewTv.setGravity(Gravity.CENTER);
            previewTv.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 14));
            previewCard.addView(previewTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            content.addView(previewCard);

            // Master switch card (remains full opacity when OFF)
            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout patternCard = UiSheetComponents.createCard(activity, p);
            LinearLayout tzCard = UiSheetComponents.createCard(activity, p);

            final EditText patternEt = createStyledInput(activity, p, rtl,
                    Translator.get(Keys.MessageTimePatternHint), working.pattern);
            final EditText tzEt = createStyledInput(activity, p, rtl,
                    Translator.get(Keys.MessageTimeTimezoneHint), working.timezoneId);

            final Runnable[] syncChipsRef = new Runnable[2];
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];

            Runnable syncDimming = () -> {
                float alpha = working.enabled ? 1.0f : 0.55f;
                previewCard.setAlpha(alpha);
                patternCard.setAlpha(alpha);
                tzCard.setAlpha(alpha);
            };

            Runnable updatePreview = () -> {
                long nowSec = System.currentTimeMillis() / 1000L;
                MessageTimeConfig.State tmp = working.copy();
                tmp.enabled = true;
                String sample = MessageTimeConfig.formatEpochSeconds(
                        tmp, nowSec, MessageTimeModifier.isSecondsEnabled(), Locale.getDefault());
                if (sample == null || sample.isEmpty()) {
                    sample = MessageTimeConfig.formatEpochSeconds(
                            createPreviewFallback(working.timezoneId), nowSec,
                            MessageTimeModifier.isSecondsEnabled(), Locale.getDefault());
                }
                String tzName = MessageTimeConfig.resolveTimeZone(tmp).getID();
                previewTv.setText((sample != null ? sample : "--:--") + "  \u00B7  " + tzName);
                if (syncChipsRef[0] != null) syncChipsRef[0].run();
                if (syncChipsRef[1] != null) syncChipsRef[1].run();
            };

            Runnable persist = () -> {
                MessageTimeConfig.save(working);
                if (masterSwRef[0] != null) {
                    masterSwRef[0].setChecked(working.enabled, true);
                }
                syncDimming.run();
                updatePreview.run();
                if (onChanged != null) onChanged.run();
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.CustomMessageTimeFormat),
                    Translator.get(Keys.CustomMessageTimeFormatDesc),
                    () -> working.enabled,
                    checked -> working.enabled = checked,
                    persist,
                    false);
            content.addView(masterCard, UiSheetComponents.topMarginLp(activity, 12));

            // Pattern card
            syncChipsRef[0] = addPresetChipRow(activity, p, mediumTf, rtl, patternCard,
                    Translator.get(Keys.MessageTimePatternLabel),
                    MessageTimeConfig.PRESET_PATTERNS,
                    new String[]{
                            Translator.get(Keys.BottomTabsDefault),
                            "HH:mm",
                            "HH:mm:ss",
                            "hh:mm a",
                            "dd/MM HH:mm",
                            "yyyy-MM-dd HH:mm"
                    },
                    () -> working.pattern,
                    val -> {
                        working.pattern = val;
                        working.enabled = true;
                        patternEt.setText(val);
                        persist.run();
                    });

            addInputWithApplyRow(activity, p, mediumTf, patternCard, patternEt, () -> {
                String raw = patternEt.getText() != null ? patternEt.getText().toString().trim() : "";
                if (!MessageTimeConfig.isValidPattern(raw)) {
                    UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                            Translator.get(Keys.MessageTimePatternInvalid));
                    return;
                }
                working.pattern = raw;
                if (!raw.isEmpty()) working.enabled = true;
                persist.run();
                hideKeyboard(activity, patternEt);
                UiBottomSheet.showToast(toastView, mainHandler, hideToast, Translator.get(Keys.Done));
            });
            content.addView(patternCard, UiSheetComponents.topMarginLp(activity, 12));

            // Timezone card
            String[] tzLabels = new String[MessageTimeConfig.PRESET_TIMEZONES.length];
            tzLabels[0] = Translator.get(Keys.MessageTimeTimezoneSystem);
            for (int i = 1; i < MessageTimeConfig.PRESET_TIMEZONES.length; i++) {
                String id = MessageTimeConfig.PRESET_TIMEZONES[i];
                int slash = id.lastIndexOf('/');
                tzLabels[i] = slash >= 0 ? id.substring(slash + 1).replace('_', ' ') : id;
            }
            syncChipsRef[1] = addPresetChipRow(activity, p, mediumTf, rtl, tzCard,
                    Translator.get(Keys.MessageTimeTimezoneLabel),
                    MessageTimeConfig.PRESET_TIMEZONES,
                    tzLabels,
                    () -> working.timezoneId,
                    val -> {
                        working.timezoneId = val;
                        if (!val.isEmpty()) working.enabled = true;
                        tzEt.setText(val);
                        persist.run();
                    });

            addInputWithApplyRow(activity, p, mediumTf, tzCard, tzEt, () -> {
                String raw = tzEt.getText() != null ? tzEt.getText().toString().trim() : "";
                if (!raw.isEmpty() && MessageTimeConfig.parseTimeZoneId(raw) == null) {
                    UiBottomSheet.showToast(toastView, mainHandler, hideToast,
                            Translator.get(Keys.MessageTimeTimezoneInvalid));
                    return;
                }
                working.timezoneId = MessageTimeConfig.sanitizeTimezoneId(raw);
                tzEt.setText(working.timezoneId);
                if (!working.timezoneId.isEmpty()) working.enabled = true;
                persist.run();
                hideKeyboard(activity, tzEt);
                UiBottomSheet.showToast(toastView, mainHandler, hideToast, Translator.get(Keys.Done));
            });
            content.addView(tzCard, UiSheetComponents.topMarginLp(activity, 12));

            syncDimming.run();
            updatePreview.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hideKeyboard(Activity activity, View focusView) {
        if (focusView != null) {
            focusView.clearFocus();
        }
        try {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && focusView != null && focusView.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(focusView.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {}
    }

    private static MessageTimeConfig.State createPreviewFallback(String tzId) {
        MessageTimeConfig.State s = new MessageTimeConfig.State();
        s.enabled = true;
        s.pattern = "HH:mm";
        s.timezoneId = tzId != null ? tzId : "";
        return s;
    }

    private static EditText createStyledInput(Context ctx, UiDesign.Palette p, boolean rtl, String hint, String initial) {
        EditText et = UiSheetComponents.createInput(ctx, p, rtl, hint);
        et.setText(initial != null ? initial : "");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return et;
    }

    private static void addInputWithApplyRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            LinearLayout parent,
            EditText input,
            Runnable onApply) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 4),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 14));

        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        row.addView(input, etLp);

        TextView applyBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.Done), UiSheetComponents.BUTTON_PRIMARY);
        applyBtn.setOnClickListener(v -> onApply.run());
        row.addView(applyBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row);
    }

    @FunctionalInterface
    private interface StringGetter {
        String get();
    }

    @FunctionalInterface
    private interface StringSetter {
        void set(String value);
    }

    private static Runnable addPresetChipRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parent,
            String label,
            String[] values,
            String[] titles,
            StringGetter getter,
            StringSetter setter) {
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 8));

        if (!TextUtils.isEmpty(label)) {
            TextView lblTv = new TextView(activity);
            lblTv.setText(label);
            lblTv.setTextColor(p.textSecondary);
            lblTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            lblTv.setTypeface(mediumTf);
            lblTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            lblTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblLp.bottomMargin = UiSheetComponents.dp(activity, 8);
            section.addView(lblTv, lblLp);
        }

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chipRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        final TextView[] chipViews = new TextView[titles.length];
        final GradientDrawable[] chipBgs = new GradientDrawable[titles.length];

        for (int i = 0; i < titles.length; i++) {
            final String val = values[i];
            TextView chip = new TextView(activity);
            chip.setText(titles[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            chip.setTypeface(mediumTf);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setMinimumHeight(UiSheetComponents.dp(activity, 40));
            chip.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9));

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(UiSheetComponents.dp(activity, 14));
            chip.setBackground(bg);
            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 14)));
            chip.setClipToOutline(true);
            UiDesign.attachPressScale(chip);

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cLp.setMarginStart(UiSheetComponents.dp(activity, 8));
            chipRow.addView(chip, cLp);

            chipViews[i] = chip;
            chipBgs[i] = bg;
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                setter.set(val);
            });
        }

        scroll.addView(chipRow);
        section.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(section);

        return () -> {
            String cur = getter.get();
            if (cur == null) cur = "";
            for (int i = 0; i < chipViews.length; i++) {
                boolean selected = cur.equalsIgnoreCase(values[i]);
                chipViews[i].setTextColor(selected ? p.tokens.accentText : p.textSecondary);
                chipBgs[i].setColor(selected ? p.accentSoft : p.divider);
                chipBgs[i].setStroke(
                        selected ? Math.max(1, UiSheetComponents.dp(activity, 0.8f)) : 0,
                        selected ? Color.argb(90, Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)) : Color.TRANSPARENT);
            }
        };
    }
}
