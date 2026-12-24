package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.features.messages.time.DateTimeFormatHooks;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.util.Locale;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for configuring custom message timestamp formats (FR-054) and independent
 * timezone overrides (FR-055) with live preview and quick preset chips.
 */
public final class MessageTimeFormatSheet {

    private static final UiOptionSpec OPT_RELATIVE =
            UiOptionSpec.of("RelativeTime", Keys.MessageTimeRelative, Keys.MessageTimeRelativeDesc);
    private static final UiOptionSpec OPT_PATTERN =
            UiOptionSpec.of("Pattern", Keys.MessageTimePatternLabel);
    private static final UiOptionSpec OPT_TIMEZONE =
            UiOptionSpec.of("Timezone", Keys.MessageTimeTimezoneLabel);
    private static final UiOptionSpec OPT_CALENDAR =
            UiOptionSpec.of("Calendar", Keys.Calendar);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.MessageTimeFormat, UiSheetSpec.TAB_APPEARANCE, Keys.DisplayFormattingSettings)
            .keywords("time date timestamp seconds 24h 12h timezone utc format clock calendar gregorian hijri persian lunisolar relative today yesterday ago")
            .options(
                    OPT_RELATIVE,
                    OPT_PATTERN,
                    OPT_TIMEZONE,
                    OPT_CALENDAR)
            .build();

    private MessageTimeFormatSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            final MessageTimeConfig.State working = MessageTimeConfig.getCopy();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.MessageTimeFormat), 0.88f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            LinearLayout previewCard = ui.card();
            ui.sectionHeader(previewCard, Keys.MessageTimePreviewLabel,
                    Color.rgb(42, 133, 255), UiVectorIcons.ICON_UI);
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

            LinearLayout masterCard = ui.card();
            LinearLayout relativeCard = ui.card();
            LinearLayout patternCard = ui.card();
            LinearLayout tzCard = ui.card();
            LinearLayout calendarCard = ui.card();

            final EditText patternEt = createStyledInput(activity, p, rtl,
                    Translator.get(Keys.MessageTimePatternHint), working.pattern);
            final EditText tzEt = createStyledInput(activity, p, rtl,
                    Translator.get(Keys.MessageTimeTimezoneHint), working.timezoneId);

            final Runnable[] syncChipsRef = new Runnable[3];
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final boolean[] syncingInput = {false};

            Runnable syncDimming = () -> ui.applyEnabledAlpha(working.enabled, previewCard, relativeCard, patternCard, tzCard, calendarCard);

            Runnable updatePreview = () -> {
                long nowMs = System.currentTimeMillis();
                long nowSec = nowMs / 1000L;
                boolean is24 = DateFormat.is24HourFormat(activity);
                MessageTimeConfig.State tmp = working.copy();
                tmp.enabled = true;
                String tzName = MessageTimeConfig.resolveTimeZone(tmp).getID();
                if (tmp.relativeTime) {
                    MessageTimeConfig.RelativeLabels labels = DateTimeFormatHooks.translatedRelativeLabels();
                    String sToday = MessageTimeConfig.formatRelativeMillis(
                            tmp, nowMs, nowMs, is24, Locale.getDefault(), true, labels);
                    String sYest = MessageTimeConfig.formatRelativeMillis(
                            tmp, nowMs - 86_400_000L, nowMs, is24, Locale.getDefault(), false, labels);
                    String s3d = MessageTimeConfig.formatRelativeMillis(
                            tmp, nowMs - 3L * 86_400_000L, nowMs, is24, Locale.getDefault(), false, labels);
                    StringBuilder sb = new StringBuilder();
                    sb.append(sToday != null ? sToday : "--:--");
                    if (sYest != null && !sYest.isEmpty()) sb.append("  \u00B7  ").append(sYest);
                    if (s3d != null && !s3d.isEmpty()) sb.append("  \u00B7  ").append(s3d);
                    sb.append("\n").append(tzName);
                    previewTv.setText(sb.toString());
                } else {
                    String sample = MessageTimeConfig.formatEpochSeconds(
                            tmp, nowSec, is24, Locale.getDefault());
                    if (sample == null || sample.isEmpty()) {
                        sample = MessageTimeConfig.formatEpochSeconds(
                                createPreviewFallback(working.timezoneId), nowSec, is24, Locale.getDefault());
                    }
                    previewTv.setText((sample != null ? sample : "--:--") + "  \u00B7  " + tzName);
                }
                if (syncChipsRef[0] != null) syncChipsRef[0].run();
                if (syncChipsRef[1] != null) syncChipsRef[1].run();
                if (syncChipsRef[2] != null) syncChipsRef[2].run();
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

            masterSwRef[0] = ui.masterInline(masterCard, Keys.MessageTimeFormat, Keys.MessageTimeFormatDesc,
                    () -> working.enabled,
                    checked -> working.enabled = checked,
                    persist);
            content.addView(masterCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.toggle(relativeCard, OPT_RELATIVE,
                    () -> working.relativeTime,
                    checked -> {
                        working.relativeTime = checked;
                        if (checked) working.enabled = true;
                    },
                    persist, false);
            content.addView(relativeCard, UiSheetComponents.topMarginLp(activity, 12));

            syncChipsRef[0] = addPresetChipRow(activity, p, mediumTf, rtl, patternCard,
                    Translator.get(Keys.MessageTimePatternLabel),
                    MessageTimeConfig.PRESET_PATTERNS,
                    new String[]{
                            Translator.get(Keys.BottomTabsDefault),
                            "HH:mm",
                            "HH:mm:ss",
                            "hh:mm a",
                            "hh:mm:ss a",
                            "dd/MM HH:mm",
                            "yyyy-MM-dd HH:mm"
                    },
                    () -> working.pattern,
                    val -> {
                        working.pattern = val;
                        if (!val.isEmpty()) working.enabled = true;
                        syncingInput[0] = true;
                        try {
                            patternEt.setText(val);
                            patternEt.setSelection(val.length());
                        } finally {
                            syncingInput[0] = false;
                        }
                        persist.run();
                    });

            addInputRow(activity, patternCard, patternEt, syncingInput,
                    raw -> {
                        if (!raw.equals(working.pattern) && MessageTimeConfig.isValidPattern(raw)) {
                            working.pattern = raw;
                            if (!raw.isEmpty()) working.enabled = true;
                            persist.run();
                        }
                    },
                    raw -> {
                        if (!MessageTimeConfig.isValidPattern(raw)) {
                            sheet.showToast(Translator.get(Keys.MessageTimePatternInvalid));
                            return;
                        }
                        if (!raw.equals(working.pattern)) {
                            working.pattern = raw;
                            if (!raw.isEmpty()) working.enabled = true;
                            persist.run();
                        }
                        patternEt.clearFocus();
                        AndroidHelpers.hideKeyboard(activity, patternEt);
                    });
            ui.bind(patternCard, OPT_PATTERN);
            content.addView(patternCard, UiSheetComponents.topMarginLp(activity, 12));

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
                        syncingInput[0] = true;
                        try {
                            tzEt.setText(val);
                            tzEt.setSelection(val.length());
                        } finally {
                            syncingInput[0] = false;
                        }
                        persist.run();
                    });

            addInputRow(activity, tzCard, tzEt, syncingInput,
                    raw -> {
                        if (raw.isEmpty() || MessageTimeConfig.parseTimeZoneId(raw) != null) {
                            String norm = MessageTimeConfig.sanitizeTimezoneId(raw);
                            if (!norm.equals(working.timezoneId)) {
                                working.timezoneId = norm;
                                if (!norm.isEmpty()) working.enabled = true;
                                persist.run();
                            }
                        }
                    },
                    raw -> {
                        if (!raw.isEmpty() && MessageTimeConfig.parseTimeZoneId(raw) == null) {
                            sheet.showToast(Translator.get(Keys.MessageTimeTimezoneInvalid));
                            return;
                        }
                        String norm = MessageTimeConfig.sanitizeTimezoneId(raw);
                        working.timezoneId = norm;
                        if (!norm.equals(raw)) {
                            syncingInput[0] = true;
                            try {
                                tzEt.setText(norm);
                                tzEt.setSelection(norm.length());
                            } finally {
                                syncingInput[0] = false;
                            }
                        }
                        if (!norm.isEmpty()) working.enabled = true;
                        persist.run();
                        tzEt.clearFocus();
                        AndroidHelpers.hideKeyboard(activity, tzEt);
                    });
            ui.bind(tzCard, OPT_TIMEZONE);
            content.addView(tzCard, UiSheetComponents.topMarginLp(activity, 12));

            syncChipsRef[2] = addPresetChipRow(activity, p, mediumTf, rtl, calendarCard,
                    Translator.get(Keys.Calendar),
                    new String[]{
                            String.valueOf(ConverterCalendar.CALENDAR_GREGORIAN),
                            String.valueOf(ConverterCalendar.CALENDAR_HIJRI),
                            String.valueOf(ConverterCalendar.CALENDAR_PERSIAN),
                            String.valueOf(ConverterCalendar.CALENDAR_LUNISOLAR)
                    },
                    new String[]{
                            Translator.get(Keys.Gregorian),
                            Translator.get(Keys.Hijri),
                            Translator.get(Keys.Persian),
                            Translator.get(Keys.Lunisolar)
                    },
                    () -> String.valueOf(MessageTimeConfig.sanitizeCalendarType(working.calendarType)),
                    val -> {
                        int parsed = ConverterCalendar.CALENDAR_GREGORIAN;
                        try {
                            parsed = Integer.parseInt(val);
                        } catch (NumberFormatException ignored) {}
                        working.calendarType = MessageTimeConfig.sanitizeCalendarType(parsed);
                        if (working.calendarType != ConverterCalendar.CALENDAR_GREGORIAN) {
                            working.enabled = true;
                        }
                        persist.run();
                    });
            ui.hint(calendarCard, Keys.CalendarDesc);
            ui.bind(calendarCard, OPT_CALENDAR);
            content.addView(calendarCard, UiSheetComponents.topMarginLp(activity, 12));

            if (sheet.dialog != null) {
                sheet.dialog.setOnDismissListener(d -> {
                    boolean changed = false;
                    if (patternEt != null) {
                        String rawPattern = patternEt.getText() != null ? patternEt.getText().toString().trim() : "";
                        if (!rawPattern.equals(working.pattern) && MessageTimeConfig.isValidPattern(rawPattern)) {
                            working.pattern = rawPattern;
                            if (!rawPattern.isEmpty()) working.enabled = true;
                            changed = true;
                        }
                    }
                    if (tzEt != null) {
                        String rawTz = tzEt.getText() != null ? tzEt.getText().toString().trim() : "";
                        if (rawTz.isEmpty() || MessageTimeConfig.parseTimeZoneId(rawTz) != null) {
                            String normTz = MessageTimeConfig.sanitizeTimezoneId(rawTz);
                            if (!normTz.equals(working.timezoneId)) {
                                working.timezoneId = normTz;
                                if (!normTz.isEmpty()) working.enabled = true;
                                changed = true;
                            }
                        }
                    }
                    if (changed) {
                        MessageTimeConfig.save(working);
                        if (onChanged != null) onChanged.run();
                    }
                });
            }

            syncDimming.run();
            updatePreview.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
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
        et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return et;
    }

    private static void addInputRow(
            Activity activity,
            LinearLayout parent,
            EditText input,
            boolean[] syncingInput,
            StringSetter onLiveChange,
            StringSetter onImeDone) {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (syncingInput[0]) return;
                onLiveChange.set(s != null ? s.toString().trim() : "");
            }
        });
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                String raw = input.getText() != null ? input.getText().toString().trim() : "";
                onImeDone.set(raw);
                return true;
            }
            return false;
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 4),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 14));
        parent.addView(input, lp);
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
                boolean selected = cur.equals(values[i]);
                chipViews[i].setTextColor(selected ? p.tokens.accentText : p.textSecondary);
                chipBgs[i].setColor(selected ? p.accentSoft : p.divider);
                chipBgs[i].setStroke(
                        selected ? Math.max(1, UiSheetComponents.dp(activity, 0.8f)) : 0,
                        selected ? Color.argb(90, Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)) : Color.TRANSPARENT);
            }
        };
    }
}
