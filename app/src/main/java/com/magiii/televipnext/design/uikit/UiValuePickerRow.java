package com.magiii.televipnext.design.uikit;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.components.UiVectorIcons;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * Unified inline numeric/range picker combining a precision {@code - [value] +} capsule with
 * tap-to-type inline input, optional 1-tap preset pills, and an optional {@link UiDesign.UiSliderView}.
 * <p>
 * Eliminates ad-hoc {@code Custom...} EditText dialogs and rigid preset-only chips across AI
 * Context, AI Catch-up, Chat Export, and Settings sheets.
 */
public final class UiValuePickerRow {

    public static final int NO_SENTINEL = Integer.MIN_VALUE;

    public interface DirectInputParser {
        /** Parses user-typed text into a logical value, or returns {@code null} when invalid. */
        Integer parse(String raw);
    }

    public interface OnValueChanged {
        void onChange(int value, boolean fromUser, boolean finished);
    }

    public static final class Spec {
        public final String title;
        public final String desc;
        public final int min;
        public final int max;
        public final int step;
        public final int initialValue;
        public final int sentinelValue;
        public final boolean zeroMeansSentinel;
        public final int[] presets;
        public final String[] presetLabels;
        public final boolean showSlider;
        public final int sliderMin;
        public final int sliderMax;
        public final int sliderStep;
        public final boolean showStepper;
        public final boolean allowDirectEdit;
        public final boolean decimalKeyboard;
        public final String inputHint;
        public final IntFunction<String> valueFormatter;
        public final IntFunction<String> editTextFormatter;
        public final DirectInputParser directParser;
        public final OnValueChanged onChanged;
        public final boolean equalWidthPresets;
        public final boolean compactPadding;

        private Spec(Builder b) {
            this.title = b.title;
            this.desc = b.desc;
            this.min = b.min;
            this.max = Math.max(b.min, b.max);
            this.step = Math.max(1, b.step);
            this.sentinelValue = b.sentinelValue;
            this.zeroMeansSentinel = b.zeroMeansSentinel;
            this.initialValue = clampValue(b.initialValue, this.min, this.max, this.sentinelValue);
            this.presets = b.presets != null ? b.presets.clone() : null;
            this.presetLabels = b.presetLabels != null ? b.presetLabels.clone() : null;
            this.showSlider = b.showSlider;
            this.sliderMin = b.hasCustomSliderBounds ? b.sliderMin : this.min;
            this.sliderMax = b.hasCustomSliderBounds ? Math.max(this.sliderMin + 1, b.sliderMax) : Math.max(this.min + 1, this.max);
            this.sliderStep = b.sliderStep > 0 ? b.sliderStep : this.step;
            this.showStepper = b.showStepper;
            this.allowDirectEdit = b.allowDirectEdit;
            this.decimalKeyboard = b.decimalKeyboard;
            this.inputHint = b.inputHint;
            this.valueFormatter = b.valueFormatter != null ? b.valueFormatter : String::valueOf;
            this.editTextFormatter = b.editTextFormatter != null
                    ? b.editTextFormatter
                    : v -> (sentinelValue != NO_SENTINEL && v == sentinelValue) ? "" : String.valueOf(v);
            this.directParser = b.directParser;
            this.onChanged = b.onChanged;
            this.equalWidthPresets = b.equalWidthPresets;
            this.compactPadding = b.compactPadding;
        }

        public static Builder builder(String title, int min, int max, int initialValue) {
            return new Builder(title, min, max, initialValue);
        }

        public static final class Builder {
            private final String title;
            private final int min;
            private final int max;
            private final int initialValue;
            private String desc;
            private int step = 1;
            private int sentinelValue = NO_SENTINEL;
            private boolean zeroMeansSentinel = false;
            private int[] presets;
            private String[] presetLabels;
            private boolean showSlider = false;
            private boolean hasCustomSliderBounds = false;
            private int sliderMin;
            private int sliderMax;
            private int sliderStep;
            private boolean showStepper = true;
            private boolean allowDirectEdit = true;
            private boolean decimalKeyboard = false;
            private String inputHint;
            private IntFunction<String> valueFormatter;
            private IntFunction<String> editTextFormatter;
            private DirectInputParser directParser;
            private OnValueChanged onChanged;
            private boolean equalWidthPresets = false;
            private boolean compactPadding = false;

            Builder(String title, int min, int max, int initialValue) {
                this.title = title;
                this.min = min;
                this.max = max;
                this.initialValue = initialValue;
            }

            public Builder desc(String desc) {
                this.desc = desc;
                return this;
            }

            public Builder step(int step) {
                this.step = Math.max(1, step);
                return this;
            }

            public Builder sentinel(int sentinelValue, boolean zeroMeansSentinel) {
                this.sentinelValue = sentinelValue;
                this.zeroMeansSentinel = zeroMeansSentinel;
                return this;
            }

            public Builder presets(int[] presets, String[] labels) {
                this.presets = presets;
                this.presetLabels = labels;
                return this;
            }

            public Builder presets(int[] presets) {
                this.presets = presets;
                this.presetLabels = null;
                return this;
            }

            public Builder equalWidthPresets(boolean equalWidth) {
                this.equalWidthPresets = equalWidth;
                return this;
            }

            public Builder slider(boolean show) {
                this.showSlider = show;
                return this;
            }

            public Builder sliderBounds(int min, int max, int step) {
                this.showSlider = true;
                this.hasCustomSliderBounds = true;
                this.sliderMin = min;
                this.sliderMax = max;
                this.sliderStep = Math.max(1, step);
                return this;
            }

            public Builder stepper(boolean show) {
                this.showStepper = show;
                return this;
            }

            public Builder directEdit(boolean allow) {
                this.allowDirectEdit = allow;
                return this;
            }

            public Builder decimalKeyboard(boolean decimal) {
                this.decimalKeyboard = decimal;
                return this;
            }

            public Builder inputHint(String hint) {
                this.inputHint = hint;
                return this;
            }

            public Builder formatter(IntFunction<String> formatter) {
                this.valueFormatter = formatter;
                return this;
            }

            public Builder editTextFormatter(IntFunction<String> formatter) {
                this.editTextFormatter = formatter;
                return this;
            }

            public Builder directParser(DirectInputParser parser) {
                this.directParser = parser;
                return this;
            }

            public Builder onChanged(OnValueChanged listener) {
                this.onChanged = listener;
                return this;
            }

            public Builder onFinalValue(IntConsumer listener) {
                this.onChanged = (v, fromUser, finished) -> {
                    if (finished && listener != null) listener.accept(v);
                };
                return this;
            }

            public Builder compactPadding(boolean compact) {
                this.compactPadding = compact;
                return this;
            }

            public Spec build() {
                return new Spec(this);
            }
        }
    }

    public static final class Handle {
        public final LinearLayout container;
        public final LinearLayout headerRow;
        public final TextView valuePill;
        public final UiDesign.UiSliderView slider;
        private final Spec spec;
        private final TextView minusBtn;
        private final TextView plusBtn;
        private final TextView[] presetChips;
        private final LinearLayout inlineEditorWrap;
        private final EditText inlineInput;
        private final Context ctx;
        private final UiDesign.Palette palette;
        private final Typeface mediumTf;
        private int currentValue;
        private boolean interactive = true;
        private boolean editing = false;

        Handle(
                Context ctx,
                UiDesign.Palette palette,
                Typeface mediumTf,
                Spec spec,
                LinearLayout container,
                LinearLayout headerRow,
                TextView minusBtn,
                TextView valuePill,
                TextView plusBtn,
                LinearLayout inlineEditorWrap,
                EditText inlineInput,
                TextView[] presetChips,
                UiDesign.UiSliderView slider) {
            this.ctx = ctx;
            this.palette = palette;
            this.mediumTf = mediumTf;
            this.spec = spec;
            this.container = container;
            this.headerRow = headerRow;
            this.minusBtn = minusBtn;
            this.valuePill = valuePill;
            this.plusBtn = plusBtn;
            this.inlineEditorWrap = inlineEditorWrap;
            this.inlineInput = inlineInput;
            this.presetChips = presetChips;
            this.slider = slider;
            this.currentValue = spec.initialValue;
            syncVisuals(true);
        }

        public int getValue() {
            return currentValue;
        }

        public void setValue(int newValue) {
            setValueInternal(newValue, false, true);
        }

        public void setInteractive(boolean enabled) {
            this.interactive = enabled;
            if (slider != null) slider.setEnabledState(enabled);
            if (!enabled && editing) {
                closeInlineEditor(false);
            }
            syncVisuals(false);
        }

        public boolean isEditing() {
            return editing;
        }

        public void closeInlineEditor(boolean commit) {
            if (!editing) return;
            if (commit && inlineInput != null) {
                String raw = inlineInput.getText() != null ? inlineInput.getText().toString() : "";
                Integer parsed = spec.directParser != null
                        ? spec.directParser.parse(raw)
                        : parseDirectInput(raw, spec.min, spec.max, spec.sentinelValue, spec.zeroMeansSentinel);
                if (parsed != null) {
                    setValueInternal(parsed, true, true);
                }
            }
            editing = false;
            if (inlineEditorWrap != null) {
                inlineEditorWrap.setVisibility(View.GONE);
            }
            if (inlineInput != null) {
                inlineInput.clearFocus();
                hideKeyboard(ctx, inlineInput);
            }
        }

        void openInlineEditor() {
            if (!interactive || !spec.allowDirectEdit || inlineEditorWrap == null || inlineInput == null) {
                return;
            }
            if (editing) {
                closeInlineEditor(false);
                return;
            }
            editing = true;
            String seed = spec.editTextFormatter.apply(currentValue);
            inlineInput.setText(seed != null ? seed : "");
            if (inlineInput.getText() != null) {
                inlineInput.setSelection(0, inlineInput.getText().length());
            }
            inlineEditorWrap.setVisibility(View.VISIBLE);
            inlineInput.requestFocus();
            inlineInput.post(() -> {
                try {
                    InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(inlineInput, InputMethodManager.SHOW_IMPLICIT);
                    }
                } catch (Throwable ignored) {}
            });
        }

        void stepBy(int direction) {
            if (!interactive) return;
            int next = stepValue(currentValue, direction, spec.min, spec.max, spec.step, spec.sentinelValue);
            if (next != currentValue) {
                setValueInternal(next, true, true);
            }
        }

        void setValueInternal(int rawValue, boolean fromUser, boolean finished) {
            int clamped = clampValue(rawValue, spec.min, spec.max, spec.sentinelValue);
            boolean changed = clamped != currentValue;
            currentValue = clamped;
            syncVisuals(true);
            if (spec.onChanged != null && (changed || finished)) {
                spec.onChanged.onChange(currentValue, fromUser, finished);
            }
        }

        void syncFromSlider(int sliderVal, boolean fromUser, boolean finished) {
            int clamped = clampValue(sliderVal, spec.min, spec.max, spec.sentinelValue);
            currentValue = clamped;
            syncVisuals(false);
            if (spec.onChanged != null) {
                spec.onChanged.onChange(currentValue, fromUser, finished);
            }
        }

        private void syncVisuals(boolean updateSlider) {
            valuePill.setText(spec.valueFormatter.apply(currentValue));
            boolean isSentinel = spec.sentinelValue != NO_SENTINEL && currentValue == spec.sentinelValue;

            if (minusBtn != null) {
                boolean canDec = interactive && canStep(currentValue, -1, spec.min, spec.max, spec.sentinelValue);
                minusBtn.setEnabled(canDec);
                minusBtn.setAlpha(canDec ? 1f : 0.34f);
            }
            if (plusBtn != null) {
                boolean canInc = interactive && canStep(currentValue, +1, spec.min, spec.max, spec.sentinelValue);
                plusBtn.setEnabled(canInc);
                plusBtn.setAlpha(canInc ? 1f : 0.34f);
            }
            valuePill.setEnabled(interactive && spec.allowDirectEdit);
            valuePill.setAlpha(interactive ? 1f : 0.45f);

            if (presetChips != null && spec.presets != null) {
                int matched = findMatchingPresetIndex(currentValue, spec.presets);
                for (int i = 0; i < presetChips.length; i++) {
                    UiSheetComponents.styleSelectChip(ctx, palette, mediumTf, presetChips[i], i == matched);
                    presetChips[i].setEnabled(interactive);
                    presetChips[i].setAlpha(interactive ? 1f : 0.45f);
                }
            }
            if (slider != null) {
                if (updateSlider) {
                    int sliderTarget = isSentinel
                            ? spec.sliderMin
                            : Math.max(spec.sliderMin, Math.min(spec.sliderMax, currentValue));
                    slider.setValue(sliderTarget);
                }
                slider.setAlpha(interactive ? (isSentinel && spec.sentinelValue < spec.sliderMin ? 0.55f : 1f) : 0.45f);
            }
        }
    }

    private UiValuePickerRow() {}

    // =========================================================================
    // Pure-Java math & parsing helpers (JVM unit-testable)
    // =========================================================================

    public static int clampValue(int raw, int min, int max, int sentinelValue) {
        int safeMax = Math.max(min, max);
        if (sentinelValue != NO_SENTINEL && raw == sentinelValue) {
            return sentinelValue;
        }
        return Math.max(min, Math.min(safeMax, raw));
    }

    public static boolean canStep(int current, int direction, int min, int max, int sentinelValue) {
        int safeMax = Math.max(min, max);
        if (direction == 0) return false;
        if (sentinelValue != NO_SENTINEL && current == sentinelValue) {
            if (direction > 0) return sentinelValue < safeMax;
            return sentinelValue > min;
        }
        if (direction < 0) return current > min;
        return current < safeMax;
    }

    public static int stepValue(int current, int direction, int min, int max, int step, int sentinelValue) {
        int safeMax = Math.max(min, max);
        int safeStep = Math.max(1, step);
        if (direction == 0) return clampValue(current, min, safeMax, sentinelValue);

        if (sentinelValue != NO_SENTINEL && current == sentinelValue) {
            if (direction > 0) {
                return sentinelValue < min ? min : Math.min(safeMax, sentinelValue + safeStep);
            }
            return sentinelValue > safeMax ? safeMax : Math.max(min, sentinelValue - safeStep);
        }

        int base = Math.max(min, Math.min(safeMax, current));
        if (direction > 0) {
            int rem = (base - min) % safeStep;
            int next = rem == 0 ? base + safeStep : base + (safeStep - rem);
            return Math.min(safeMax, next);
        } else {
            int rem = (base - min) % safeStep;
            int next = rem == 0 ? base - safeStep : base - rem;
            return Math.max(min, next);
        }
    }

    public static Integer parseDirectInput(
            String raw, int min, int max, int sentinelValue, boolean zeroMeansSentinel) {
        if (raw == null) return null;
        String cleaned = raw.trim().replace(",", "").replace("_", "").replace(" ", "");
        if (cleaned.isEmpty()) return null;
        try {
            long parsed = Long.parseLong(cleaned);
            if (zeroMeansSentinel && sentinelValue != NO_SENTINEL && parsed <= 0L) {
                return sentinelValue;
            }
            if (sentinelValue != NO_SENTINEL && parsed == sentinelValue) {
                return sentinelValue;
            }
            long clamped = Math.max(min, Math.min(Math.max(min, max), parsed));
            return (int) clamped;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static int findMatchingPresetIndex(int value, int[] presets) {
        if (presets == null) return -1;
        for (int i = 0; i < presets.length; i++) {
            if (presets[i] == value) return i;
        }
        return -1;
    }

    // =========================================================================
    // Android View builder
    // =========================================================================

    public static Handle addTo(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parent,
            Spec spec,
            boolean withDivider) {
        if (withDivider) {
            parent.addView(UiSheetComponents.createDivider(ctx, p));
        }

        int padH = UiSheetComponents.dp(ctx, spec.compactPadding ? 12 : 16);
        int padTop = UiSheetComponents.dp(ctx, spec.compactPadding ? 8 : 12);
        int padBot = UiSheetComponents.dp(ctx, spec.compactPadding ? 8 : 12);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padH, padTop, padH, padBot);

        // Row 1: Title/desc + Precision Capsule (- [value] +)
        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        if (!TextUtils.isEmpty(spec.title)) {
            TextView titleTv = new TextView(ctx);
            titleTv.setText(spec.title);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spec.compactPadding ? 13.8f : 14.8f);
            titleTv.setTypeface(mediumTf);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(titleTv, UiSheetComponents.matchWrap());
        }

        if (!TextUtils.isEmpty(spec.desc)) {
            TextView descTv = new TextView(ctx);
            descTv.setText(spec.desc);
            descTv.setTextColor(p.textSecondary);
            descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
            descTv.setLineSpacing(UiSheetComponents.dp(ctx, 1.5f), 1f);
            descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams dLp = UiSheetComponents.matchWrap();
            dLp.topMargin = UiSheetComponents.dp(ctx, 2);
            textCol.addView(descTv, dLp);
        }

        // Precision control capsule
        LinearLayout capsule = new LinearLayout(ctx);
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        capsule.setGravity(Gravity.CENTER_VERTICAL);

        final Handle[] handleRef = new Handle[1];
        TextView minusBtn = null;
        TextView plusBtn = null;

        if (spec.showStepper) {
            float capR = UiSheetComponents.dp(ctx, 12);
            capsule.setBackground(UiDesign.createPillDrawable(p, capR));
            capsule.setPadding(
                    UiSheetComponents.dp(ctx, 2), UiSheetComponents.dp(ctx, 2),
                    UiSheetComponents.dp(ctx, 2), UiSheetComponents.dp(ctx, 2));

            minusBtn = buildStepButton(ctx, p, mediumTf, "\u2212", () -> {
                if (handleRef[0] != null) handleRef[0].stepBy(-1);
            });
            capsule.addView(minusBtn, new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(ctx, 28), UiSheetComponents.dp(ctx, 28)));
        }

        TextView valuePill = new TextView(ctx);
        valuePill.setText(spec.valueFormatter.apply(spec.initialValue));
        valuePill.setTextColor(p.tokens.accentText);
        valuePill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        valuePill.setTypeface(mediumTf);
        valuePill.setSingleLine(true);
        valuePill.setGravity(Gravity.CENTER);
        valuePill.setMinimumWidth(UiSheetComponents.dp(ctx, 44));
        valuePill.setMinimumHeight(UiSheetComponents.dp(ctx, 28));
        valuePill.setPadding(
                UiSheetComponents.dp(ctx, 10), UiSheetComponents.dp(ctx, 4),
                UiSheetComponents.dp(ctx, 10), UiSheetComponents.dp(ctx, 4));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(UiSheetComponents.dp(ctx, 10));
        valuePill.setBackground(pillBg);
        if (spec.allowDirectEdit) {
            valuePill.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 10)));
            UiDesign.attachPressScale(valuePill);
            valuePill.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (handleRef[0] != null) handleRef[0].openInlineEditor();
            });
        }
        LinearLayout.LayoutParams vpLp = UiSheetComponents.wrapWrap();
        if (spec.showStepper) {
            vpLp.leftMargin = UiSheetComponents.dp(ctx, 2);
            vpLp.rightMargin = UiSheetComponents.dp(ctx, 2);
        }
        capsule.addView(valuePill, vpLp);

        if (spec.showStepper) {
            plusBtn = buildStepButton(ctx, p, mediumTf, "+", () -> {
                if (handleRef[0] != null) handleRef[0].stepBy(+1);
            });
            capsule.addView(plusBtn, new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(ctx, 28), UiSheetComponents.dp(ctx, 28)));
        }

        boolean hasText = !TextUtils.isEmpty(spec.title) || !TextUtils.isEmpty(spec.desc);
        if (!hasText) {
            headerRow.setGravity(Gravity.CENTER);
            headerRow.addView(capsule, UiSheetComponents.wrapWrap());
        } else {
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.rightMargin = UiSheetComponents.dp(ctx, 10);
                headerRow.addView(capsule, cLp);
                headerRow.addView(textCol, textLp);
            } else {
                textLp.rightMargin = UiSheetComponents.dp(ctx, 10);
                headerRow.addView(textCol, textLp);
                headerRow.addView(capsule, UiSheetComponents.wrapWrap());
            }
        }
        root.addView(headerRow, UiSheetComponents.matchWrap());

        // Row 1b: Collapsible inline direct-entry editor (zero extra popup dialog!)
        LinearLayout inlineEditorWrap = null;
        EditText inlineInput = null;
        if (spec.allowDirectEdit) {
            inlineEditorWrap = new LinearLayout(ctx);
            inlineEditorWrap.setOrientation(LinearLayout.HORIZONTAL);
            inlineEditorWrap.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            inlineEditorWrap.setGravity(Gravity.CENTER_VERTICAL);
            inlineEditorWrap.setVisibility(View.GONE);

            String hint = !TextUtils.isEmpty(spec.inputHint)
                    ? spec.inputHint
                    : (spec.min + " \u2013 " + spec.max);
            inlineInput = UiSheetComponents.createInput(ctx, p, rtl, hint);
            inlineInput.setInputType(spec.decimalKeyboard
                    ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL)
                    : InputType.TYPE_CLASS_NUMBER);
            inlineInput.setSingleLine(true);
            inlineInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
            inlineInput.setMinimumHeight(UiSheetComponents.dp(ctx, 38));
            inlineInput.setPadding(
                    UiSheetComponents.dp(ctx, 12), UiSheetComponents.dp(ctx, 6),
                    UiSheetComponents.dp(ctx, 12), UiSheetComponents.dp(ctx, 6));
            inlineInput.setOnEditorActionListener((tv, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                    if (handleRef[0] != null) handleRef[0].closeInlineEditor(true);
                    return true;
                }
                return false;
            });

            FrameLayout okBtn = new FrameLayout(ctx);
            GradientDrawable okBg = new GradientDrawable();
            okBg.setColor(p.accentBlue);
            okBg.setCornerRadius(UiSheetComponents.dp(ctx, 10));
            okBtn.setBackground(okBg);
            okBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 10)));
            UiDesign.attachPressScale(okBtn);
            ImageView okIv = new ImageView(ctx);
            okIv.setImageDrawable(UiVectorIcons.checkIcon(p.tokens.onAccentText));
            okBtn.addView(okIv, new FrameLayout.LayoutParams(
                    UiSheetComponents.dp(ctx, 16), UiSheetComponents.dp(ctx, 16), Gravity.CENTER));
            okBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (handleRef[0] != null) handleRef[0].closeInlineEditor(true);
            });

            FrameLayout cancelBtn = new FrameLayout(ctx);
            cancelBtn.setBackground(UiDesign.createPillDrawable(p, UiSheetComponents.dp(ctx, 10)));
            cancelBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 10)));
            UiDesign.attachPressScale(cancelBtn);
            ImageView cancelIv = new ImageView(ctx);
            cancelIv.setImageDrawable(UiVectorIcons.closeIcon(p.textMuted));
            cancelBtn.addView(cancelIv, new FrameLayout.LayoutParams(
                    UiSheetComponents.dp(ctx, 14), UiSheetComponents.dp(ctx, 14), Gravity.CENTER));
            cancelBtn.setOnClickListener(v -> {
                if (handleRef[0] != null) handleRef[0].closeInlineEditor(false);
            });

            LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                    0, UiSheetComponents.dp(ctx, 38), 1f);
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(ctx, 38), UiSheetComponents.dp(ctx, 38));
            btnLp.leftMargin = UiSheetComponents.dp(ctx, 6);
            LinearLayout.LayoutParams cBtnLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(ctx, 36), UiSheetComponents.dp(ctx, 38));
            cBtnLp.leftMargin = UiSheetComponents.dp(ctx, 6);

            inlineEditorWrap.addView(inlineInput, inLp);
            inlineEditorWrap.addView(okBtn, btnLp);
            inlineEditorWrap.addView(cancelBtn, cBtnLp);

            LinearLayout.LayoutParams edLp = UiSheetComponents.matchWrap();
            edLp.topMargin = UiSheetComponents.dp(ctx, 8);
            root.addView(inlineEditorWrap, edLp);
        }

        // Row 2: Optional 1-tap preset chips
        TextView[] presetChips = null;
        if (spec.presets != null && spec.presets.length > 0) {
            presetChips = new TextView[spec.presets.length];
            boolean useEqualRow = spec.equalWidthPresets
                    || (spec.presets.length <= 5 && allPresetLabelsShort(spec));

            if (useEqualRow) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                for (int i = 0; i < spec.presets.length; i++) {
                    final int presetVal = spec.presets[i];
                    String lbl = presetLabelFor(spec, i);
                    TextView ch = UiSheetComponents.createCompactChip(
                            ctx, p, mediumTf, lbl, presetVal == spec.initialValue);
                    ch.setGravity(Gravity.CENTER);
                    ch.setOnClickListener(v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (handleRef[0] != null) {
                            handleRef[0].closeInlineEditor(false);
                            handleRef[0].setValueInternal(presetVal, true, true);
                        }
                    });
                    presetChips[i] = ch;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    if (i > 0) lp.setMarginStart(UiSheetComponents.dp(ctx, 6));
                    row.addView(ch, lp);
                }
                LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
                rLp.topMargin = UiSheetComponents.dp(ctx, 10);
                root.addView(row, rLp);
            } else {
                UiWrapFlowLayout flow = new UiWrapFlowLayout(ctx, 6f, 6f, rtl);
                for (int i = 0; i < spec.presets.length; i++) {
                    final int presetVal = spec.presets[i];
                    String lbl = presetLabelFor(spec, i);
                    TextView ch = UiSheetComponents.createCompactChip(
                            ctx, p, mediumTf, lbl, presetVal == spec.initialValue);
                    ch.setOnClickListener(v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (handleRef[0] != null) {
                            handleRef[0].closeInlineEditor(false);
                            handleRef[0].setValueInternal(presetVal, true, true);
                        }
                    });
                    presetChips[i] = ch;
                    flow.addView(ch);
                }
                LinearLayout.LayoutParams fLp = UiSheetComponents.matchWrap();
                fLp.topMargin = UiSheetComponents.dp(ctx, 10);
                root.addView(flow, fLp);
            }
        }

        // Row 3: Optional smooth slider
        UiDesign.UiSliderView slider = null;
        if (spec.showSlider) {
            int initSlider = (spec.sentinelValue != NO_SENTINEL && spec.initialValue == spec.sentinelValue)
                    ? spec.sliderMin
                    : Math.max(spec.sliderMin, Math.min(spec.sliderMax, spec.initialValue));
            slider = new UiDesign.UiSliderView(
                    ctx, p, spec.sliderMin, spec.sliderMax, spec.sliderStep, initSlider, rtl);
            slider.setOnValueChangeListener((value, fromUser, finished) -> {
                if (!fromUser) return;
                if (handleRef[0] != null) {
                    handleRef[0].closeInlineEditor(false);
                    handleRef[0].syncFromSlider(value, true, finished);
                }
            });
            LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(ctx, 40));
            slLp.topMargin = UiSheetComponents.dp(ctx, 4);
            root.addView(slider, slLp);
        }

        Handle handle = new Handle(
                ctx, p, mediumTf, spec, root, headerRow,
                minusBtn, valuePill, plusBtn,
                inlineEditorWrap, inlineInput,
                presetChips, slider);
        handleRef[0] = handle;

        parent.addView(root, UiSheetComponents.matchWrap());
        return handle;
    }

    private static String presetLabelFor(Spec spec, int index) {
        if (spec.presetLabels != null && index < spec.presetLabels.length && spec.presetLabels[index] != null) {
            return spec.presetLabels[index];
        }
        return spec.valueFormatter.apply(spec.presets[index]);
    }

    private static boolean allPresetLabelsShort(Spec spec) {
        for (int i = 0; i < spec.presets.length; i++) {
            String lbl = presetLabelFor(spec, i);
            if (lbl != null && lbl.length() > 8) return false;
        }
        return true;
    }

    private static TextView buildStepButton(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String glyph, Runnable stepAction) {
        TextView btn = new TextView(ctx);
        btn.setText(glyph);
        btn.setTextColor(p.textPrimary);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setIncludeFontPadding(false);
        btn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 10)));

        // Single tap + smooth long-press auto-repeat with finger-drift cancellation
        final Handler repeatHandler = new Handler(Looper.getMainLooper());
        final boolean[] repeating = {false};
        final boolean[] firedRepeat = {false};
        final float slopPx = UiSheetComponents.dp(ctx, 14);
        final Runnable repeatTick = new Runnable() {
            @Override
            public void run() {
                if (!btn.isEnabled() || !repeating[0] || !btn.isAttachedToWindow()) {
                    repeating[0] = false;
                    return;
                }
                firedRepeat[0] = true;
                btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                stepAction.run();
                repeatHandler.postDelayed(this, 90L);
            }
        };

        btn.setOnTouchListener((v, ev) -> {
            if (!v.isEnabled()) return false;
            int action = ev.getActionMasked();
            boolean inside = ev.getX() >= -slopPx && ev.getX() <= v.getWidth() + slopPx
                    && ev.getY() >= -slopPx && ev.getY() <= v.getHeight() + slopPx;
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(85L).start();
                repeating[0] = true;
                firedRepeat[0] = false;
                repeatHandler.removeCallbacks(repeatTick);
                repeatHandler.postDelayed(repeatTick, 380L);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (!inside && repeating[0]) {
                    repeating[0] = false;
                    repeatHandler.removeCallbacks(repeatTick);
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110L).start();
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(110L).start();
                boolean shouldTap = action == MotionEvent.ACTION_UP && inside && !firedRepeat[0];
                repeating[0] = false;
                firedRepeat[0] = false;
                repeatHandler.removeCallbacks(repeatTick);
                if (shouldTap) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    stepAction.run();
                }
                return true;
            }
            return false;
        });
        return btn;
    }

    private static void hideKeyboard(Context ctx, View focusView) {
        try {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && focusView != null && focusView.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(focusView.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {}
    }
}
