package com.magiii.televipnext.features.chats.export;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.ExportFormat;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.TimeRange;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Shared option-row builders (per-chat limit + custom dialog, time range, output format) and
 * pure summary label formatters shared by single-chat and multi-account export sheets.
 */
final class ChatExportSheetUi {

    private static final ExportFormat[] FORMAT_ORDER = {
            ExportFormat.HTML_AND_JSON,
            ExportFormat.HTML_ONLY,
            ExportFormat.JSON_ONLY
    };

    private static final TimeRange[] TIME_RANGE_ORDER = {
            TimeRange.ALL,
            TimeRange.DAYS_7,
            TimeRange.DAYS_30,
            TimeRange.DAYS_90,
            TimeRange.YEAR_1
    };

    private ChatExportSheetUi() {}

    static LinearLayout createSectionBox(Context ctx, boolean withDivider, LinearLayout card, UiDesign.Palette p) {
        if (withDivider) {
            card.addView(UiSheetComponents.createDivider(ctx, p));
        }
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(
                UiSheetComponents.dp(ctx, 16),
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 16),
                UiSheetComponents.dp(ctx, 12));
        card.addView(box, UiSheetComponents.matchWrap());
        return box;
    }

    static void addSectionTitleAndHint(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout box,
            String title,
            String hint) {
        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        box.addView(titleTv, UiSheetComponents.matchWrap());

        if (hint != null && !hint.isEmpty()) {
            TextView hintTv = new TextView(ctx);
            hintTv.setText(hint);
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            hintTv.setLineSpacing(UiSheetComponents.dp(ctx, 2f), 1.0f);
            hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams hLp = UiSheetComponents.matchWrap();
            hLp.topMargin = UiSheetComponents.dp(ctx, 3);
            box.addView(hintTv, hLp);
        }
    }

    static TextView makeChip(Context ctx, UiDesign.Palette p, Typeface tf, String text) {
        float radius = UiSheetComponents.dp(ctx, p.usesFloatingChrome ? 11f : 9f);
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        chip.setTypeface(tf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(UiSheetComponents.dp(ctx, 38));
        chip.setPadding(
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 8),
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 8));
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(chip);
        styleChip(ctx, p, chip, false);
        return chip;
    }

    static void styleChip(Context ctx, UiDesign.Palette p, TextView chip, boolean active) {
        float radius = UiSheetComponents.dp(ctx, p.usesFloatingChrome ? 11f : 9f);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(active ? p.accentBlue : p.accentSoft);
        chip.setBackground(bg);
        chip.setTextColor(active ? p.tokens.onAccentText : p.textPrimary);
    }

    static void addLimitSection(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String label,
            String hint,
            int[] limitHolder,
            Runnable onChanged,
            boolean withDivider) {
        LinearLayout box = createSectionBox(activity, withDivider, card, p);
        addSectionTitleAndHint(activity, p, mediumTf, rtl, box, label, hint);

        UiWrapFlowLayout flow = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        LinearLayout.LayoutParams fLp = UiSheetComponents.matchWrap();
        fLp.topMargin = UiSheetComponents.dp(activity, 8);
        box.addView(flow, fLp);

        final NumberFormat numFmt = NumberFormat.getIntegerInstance();
        final int[] presets = ChatExportOptions.LIMIT_PRESETS;
        final TextView[] presetChips = new TextView[presets.length];
        final TextView customChip = makeChip(activity, p, mediumTf, Translator.get(Keys.ExportLimitCustom));

        final Runnable sync = () -> {
            int val = limitHolder[0];
            boolean matchedPreset = false;
            for (int i = 0; i < presets.length; i++) {
                boolean active = (val == presets[i]);
                if (active) matchedPreset = true;
                styleChip(activity, p, presetChips[i], active);
            }
            if (!matchedPreset && val > 0) {
                customChip.setText(numFmt.format(val) + " \u270E");
                styleChip(activity, p, customChip, true);
            } else {
                customChip.setText(Translator.get(Keys.ExportLimitCustom));
                styleChip(activity, p, customChip, false);
            }
        };

        for (int i = 0; i < presets.length; i++) {
            final int preset = presets[i];
            String text = preset <= 0
                    ? Translator.get(Keys.ExportChatHistoryLimitAll)
                    : numFmt.format(preset);
            TextView chip = makeChip(activity, p, mediumTf, text);
            chip.setOnClickListener(v -> {
                if (limitHolder[0] != preset) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    limitHolder[0] = preset;
                    sync.run();
                    if (onChanged != null) onChanged.run();
                }
            });
            presetChips[i] = chip;
            flow.addView(chip);
        }

        customChip.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            final EditText input = UiDialog.createEditText(
                    activity, Translator.get(Keys.ExportLimitCustomHint), InputType.TYPE_CLASS_NUMBER);
            if (limitHolder[0] > 0) {
                input.setText(String.valueOf(limitHolder[0]));
                input.setSelection(input.getText().length());
            }
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.ExportLimitCustomTitle))
                    .setMessage(Translator.get(Keys.ExportLimitCustomHint))
                    .setView(input)
                    .setPositiveButton(Translator.get(Keys.Done), () -> {
                        String raw = input.getText() != null ? input.getText().toString().trim() : "";
                        if (raw.isEmpty()) return;
                        try {
                            long parsed = Long.parseLong(raw);
                            limitHolder[0] = parsed <= 0L
                                    ? ChatExportOptions.UNLIMITED
                                    : (int) Math.min(10_000_000L, parsed);
                            sync.run();
                            if (onChanged != null) onChanged.run();
                        } catch (NumberFormatException ignored) {}
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });
        flow.addView(customChip);
        sync.run();
    }

    static void addTimeRangeSection(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            TimeRange[] rangeHolder,
            Runnable onChanged,
            boolean withDivider) {
        LinearLayout box = createSectionBox(activity, withDivider, card, p);
        addSectionTitleAndHint(activity, p, mediumTf, rtl, box, Translator.get(Keys.ExportTimeRangeLabel), null);

        UiWrapFlowLayout flow = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        LinearLayout.LayoutParams fLp = UiSheetComponents.matchWrap();
        fLp.topMargin = UiSheetComponents.dp(activity, 8);
        box.addView(flow, fLp);

        final TextView[] chips = new TextView[TIME_RANGE_ORDER.length];
        final Runnable sync = () -> {
            for (int i = 0; i < TIME_RANGE_ORDER.length; i++) {
                styleChip(activity, p, chips[i], rangeHolder[0] == TIME_RANGE_ORDER[i]);
            }
        };

        for (int i = 0; i < TIME_RANGE_ORDER.length; i++) {
            final TimeRange tr = TIME_RANGE_ORDER[i];
            TextView chip = makeChip(activity, p, mediumTf, formatTimeRangeLabel(tr));
            chip.setOnClickListener(v -> {
                if (rangeHolder[0] != tr) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    rangeHolder[0] = tr;
                    sync.run();
                    if (onChanged != null) onChanged.run();
                }
            });
            chips[i] = chip;
            flow.addView(chip);
        }
        sync.run();
    }

    static void addFormatSection(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            ExportFormat[] formatHolder,
            Runnable onChanged,
            boolean withDivider) {
        String[] labels = {
                Translator.get(Keys.ExportFormatBoth),
                Translator.get(Keys.ExportFormatHtml),
                Translator.get(Keys.ExportFormatJson)
        };
        UiSheetComponents.addChipSelectorRow(
                activity, p, mediumTf, rtl, card,
                Translator.get(Keys.ExportFormatLabel),
                labels,
                () -> {
                    for (int i = 0; i < FORMAT_ORDER.length; i++) {
                        if (FORMAT_ORDER[i] == formatHolder[0]) return i;
                    }
                    return 0;
                },
                idx -> {
                    if (idx >= 0 && idx < FORMAT_ORDER.length) {
                        formatHolder[0] = FORMAT_ORDER[idx];
                        if (onChanged != null) onChanged.run();
                    }
                },
                withDivider);
    }

    static String formatLimitShort(int maxPerChat) {
        if (maxPerChat <= 0) {
            return Translator.get(Keys.ExportChatHistoryLimitAll);
        }
        String formatted = NumberFormat.getIntegerInstance(Translator.getCurrentLocale()).format(maxPerChat);
        return Translator.get(Keys.FullExportLimitPerChatShort, formatted);
    }

    static String formatTimeRangeLabel(TimeRange tr) {
        if (tr == null || tr == TimeRange.ALL) return Translator.get(Keys.ExportTimeRangeAll);
        if (tr == TimeRange.YEAR_1) return Translator.get(Keys.ExportTimeRangeYear);
        return Translator.get(Keys.ExportTimeRangeDays, tr.days);
    }

    static String formatFormatLabel(ExportFormat fmt) {
        if (fmt == ExportFormat.HTML_ONLY) return Translator.get(Keys.ExportFormatHtml);
        if (fmt == ExportFormat.JSON_ONLY) return Translator.get(Keys.ExportFormatJson);
        return Translator.get(Keys.ExportFormatBoth);
    }
}
