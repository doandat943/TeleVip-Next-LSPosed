package com.magiii.televipnext.features.chats.export;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiTimeRangePicker;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.DurationUnit;
import com.magiii.televipnext.design.uikit.UiValuePickerRow;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.ExportFormat;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.TimeRange;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Shared option-row builders (per-chat limit via {@link UiValuePickerRow}, flexible time window via
 * {@link UiTimeRangePicker}, and output format) and summary label formatters shared by single-chat
 * and multi-account export sheets.
 */
final class ChatExportSheetUi {

    private static final ExportFormat[] FORMAT_ORDER = {
            ExportFormat.HTML_AND_JSON,
            ExportFormat.HTML_ONLY,
            ExportFormat.JSON_ONLY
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
        final NumberFormat numFmt = NumberFormat.getIntegerInstance();
        final int[] presets = ChatExportOptions.LIMIT_PRESETS;
        final String[] presetLabels = new String[presets.length];
        for (int i = 0; i < presets.length; i++) {
            presetLabels[i] = presets[i] <= 0
                    ? Translator.get(Keys.ExportChatHistoryLimitAll)
                    : numFmt.format(presets[i]);
        }

        UiValuePickerRow.Spec spec = UiValuePickerRow.Spec
                .builder(label, 50, 10_000_000, limitHolder[0])
                .desc(hint)
                .step(500)
                .sentinel(ChatExportOptions.UNLIMITED, true)
                .presets(presets, presetLabels)
                .stepper(true)
                .directEdit(true)
                .slider(false)
                .inputHint(Translator.get(Keys.ExportLimitCustomHint))
                .formatter(v -> v <= 0
                        ? Translator.get(Keys.ExportChatHistoryLimitAll)
                        : numFmt.format(v))
                .onChanged((val, fromUser, finished) -> {
                    if (!fromUser) return;
                    limitHolder[0] = val <= 0 ? ChatExportOptions.UNLIMITED : val;
                    if (finished && onChanged != null) {
                        onChanged.run();
                    }
                })
                .build();
        UiValuePickerRow.addTo(activity, p, mediumTf, rtl, card, spec, withDivider);
    }

    static void addTimeWindowSection(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            UiTimeRangeSelection[] windowHolder,
            Runnable onChanged,
            boolean withDivider) {
        LinearLayout box = createSectionBox(activity, withDivider, card, p);
        addSectionTitleAndHint(activity, p, mediumTf, rtl, box, Translator.get(Keys.ExportTimeRangeLabel), null);

        int nowSec = (int) Math.max(1L, System.currentTimeMillis() / 1000L);
        UiTimeRangeSelection initial = windowHolder[0] != null ? windowHolder[0] : UiTimeRangeSelection.all();
        UiTimeRangePicker.Config cfg = UiTimeRangePicker.Config
                .builder(UiTimeRangePicker.Mode.TIME_RANGE)
                .nowSec(nowSec)
                .bounds(UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC, nowSec)
                .initialSelection(initial)
                .allSummaryLabel(Translator.get(Keys.ExportTimeRangeAll))
                .quickPresets(
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeAll),
                                UiTimeRangeSelection.all()),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeDays, 7),
                                UiTimeRangeSelection.relative(7, DurationUnit.DAYS)),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeDays, 30),
                                UiTimeRangeSelection.relative(30, DurationUnit.DAYS)),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeDays, 90),
                                UiTimeRangeSelection.relative(90, DurationUnit.DAYS)),
                        new UiTimeRangePicker.Preset(
                                Translator.get(Keys.ExportTimeRangeYear),
                                UiTimeRangeSelection.relative(365, DurationUnit.DAYS)))
                .onSelectionChanged(sel -> {
                    windowHolder[0] = sel;
                    if (onChanged != null) onChanged.run();
                })
                .build();

        UiTimeRangePicker.Handle handle = UiTimeRangePicker.create(activity, p, mediumTf, rtl, cfg);
        LinearLayout.LayoutParams lp = UiSheetComponents.matchWrap();
        lp.topMargin = UiSheetComponents.dp(activity, 8);
        box.addView(handle.root, lp);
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
        String[] labels = new String[FORMAT_ORDER.length];
        for (int i = 0; i < FORMAT_ORDER.length; i++) {
            labels[i] = formatFormatLabel(FORMAT_ORDER[i]);
        }
        UiSheetComponents.addChipSelectorRow(
                activity, p, mediumTf, rtl, card,
                Translator.get(Keys.ExportFormatLabel),
                labels,
                () -> indexOfFormat(formatHolder[0]),
                idx -> {
                    formatHolder[0] = FORMAT_ORDER[Math.max(0, Math.min(idx, FORMAT_ORDER.length - 1))];
                    if (onChanged != null) onChanged.run();
                },
                withDivider);
    }

    private static int indexOfFormat(ExportFormat fmt) {
        for (int i = 0; i < FORMAT_ORDER.length; i++) {
            if (FORMAT_ORDER[i] == fmt) return i;
        }
        return 0;
    }

    static String formatLimitShort(int maxPerChat) {
        if (maxPerChat <= 0) {
            return Translator.get(Keys.ExportChatHistoryLimitAll);
        }
        String num = maxPerChat >= 10_000 && maxPerChat % 1_000 == 0
                ? String.format(Locale.US, "%dk", maxPerChat / 1_000)
                : NumberFormat.getIntegerInstance().format(maxPerChat);
        return Translator.get(Keys.FullExportLimitPerChatShort, num);
    }

    static String formatTimeRangeLabel(TimeRange tr) {
        if (tr == null || tr == TimeRange.ALL) return Translator.get(Keys.ExportTimeRangeAll);
        if (tr == TimeRange.YEAR_1) return Translator.get(Keys.ExportTimeRangeYear);
        return Translator.get(Keys.ExportTimeRangeDays, tr.days);
    }

    static String formatTimeWindowLabel(UiTimeRangeSelection sel) {
        if (sel == null || sel.isAll()) {
            return Translator.get(Keys.ExportTimeRangeAll);
        }
        int nowSec = (int) Math.max(1L, System.currentTimeMillis() / 1000L);
        return UiTimeRangePicker.formatSummary(
                sel, UiTimeRangePicker.Mode.TIME_RANGE, nowSec, Translator.get(Keys.ExportTimeRangeAll));
    }

    static String formatFormatLabel(ExportFormat fmt) {
        if (fmt == ExportFormat.HTML_ONLY) return Translator.get(Keys.ExportFormatHtml);
        if (fmt == ExportFormat.JSON_ONLY) return Translator.get(Keys.ExportFormatJson);
        return Translator.get(Keys.ExportFormatBoth);
    }
}
