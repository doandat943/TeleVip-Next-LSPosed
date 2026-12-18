package com.magiii.televipnext.design.uikit;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.DurationUnit;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.Kind;

import java.util.Calendar;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Unified inline time/date range picker for TeleVip Next.
 * <p>
 * Combines two seamlessly switchable panels inside the host card/sheet (zero extra modal chains
 * and zero unstyled Android system date/time dialogs):
 * <ul>
 *     <li><b>Quick</b>: 1-tap preset pills + inline custom duration stepper
 *         ({@code - N +} with tap-to-edit + {@code Hours / Days / Weeks / Months}).</li>
 *     <li><b>Date &amp; Time</b>: iOS-style 5-column synchronized wheel drum
 *         ({@code Day | Month | Year | Hour : Min}) styled to {@link UiDesign.Palette}, supporting
 *         both single-point cutoff ({@link Mode#BEFORE_POINT}) and dual-endpoint ranges
 *         ({@link Mode#TIME_RANGE}, {@code From -> To}).</li>
 * </ul>
 */
public final class UiTimeRangePicker {

    public enum Mode {
        /** Single cutoff timestamp ("Older than / Before ..."), e.g. Delete all from yourself. */
        BEFORE_POINT,
        /** Lower+upper time window ("Last X" or "From -> To"), e.g. Chat Export & AI Catch-up. */
        TIME_RANGE
    }

    public static final class Preset {
        public final String label;
        public final UiTimeRangeSelection selection;

        public Preset(String label, UiTimeRangeSelection selection) {
            this.label = label;
            this.selection = selection;
        }
    }

    public static final class Config {
        public final Mode mode;
        public final int nowSec;
        public final int minTimestampSec;
        public final int maxTimestampSec;
        public final Preset[] quickPresets;
        public final UiTimeRangeSelection initialSelection;
        public final String allSummaryLabel;
        public final Consumer<UiTimeRangeSelection> onSelectionChanged;
        public final boolean showSummaryPill;

        private Config(Builder b) {
            this.mode = b.mode;
            int fallbackNow = (int) Math.max(1L, System.currentTimeMillis() / 1000L);
            this.nowSec = b.nowSec > 0 ? b.nowSec : fallbackNow;
            this.minTimestampSec = b.minTimestampSec > 0
                    ? b.minTimestampSec
                    : UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC;
            this.maxTimestampSec = b.maxTimestampSec > 0
                    ? Math.max(this.minTimestampSec, b.maxTimestampSec)
                    : Math.max(this.minTimestampSec, this.nowSec);
            this.quickPresets = b.quickPresets != null ? b.quickPresets.clone() : new Preset[0];
            this.initialSelection = b.initialSelection != null
                    ? b.initialSelection
                    : UiTimeRangeSelection.all();
            this.allSummaryLabel = !TextUtils.isEmpty(b.allSummaryLabel)
                    ? b.allSummaryLabel
                    : Translator.get(Keys.ExportTimeRangeAll);
            this.onSelectionChanged = b.onSelectionChanged;
            this.showSummaryPill = b.showSummaryPill;
        }

        public static Builder builder(Mode mode) {
            return new Builder(mode);
        }

        public static final class Builder {
            private final Mode mode;
            private int nowSec;
            private int minTimestampSec = UiTimeRangeSelection.TELEGRAM_MIN_TIMESTAMP_SEC;
            private int maxTimestampSec;
            private Preset[] quickPresets;
            private UiTimeRangeSelection initialSelection = UiTimeRangeSelection.all();
            private String allSummaryLabel;
            private Consumer<UiTimeRangeSelection> onSelectionChanged;
            private boolean showSummaryPill = true;

            Builder(Mode mode) {
                this.mode = mode != null ? mode : Mode.TIME_RANGE;
            }

            public Builder nowSec(int nowSec) {
                this.nowSec = nowSec;
                return this;
            }

            public Builder bounds(int minSec, int maxSec) {
                this.minTimestampSec = minSec;
                this.maxTimestampSec = maxSec;
                return this;
            }

            public Builder quickPresets(Preset... presets) {
                this.quickPresets = presets;
                return this;
            }

            public Builder initialSelection(UiTimeRangeSelection selection) {
                this.initialSelection = selection;
                return this;
            }

            public Builder allSummaryLabel(String label) {
                this.allSummaryLabel = label;
                return this;
            }

            public Builder showSummaryPill(boolean show) {
                this.showSummaryPill = show;
                return this;
            }

            public Builder onSelectionChanged(Consumer<UiTimeRangeSelection> listener) {
                this.onSelectionChanged = listener;
                return this;
            }

            public Config build() {
                return new Config(this);
            }
        }
    }

    public static final class Handle {
        public final LinearLayout root;
        private final Config config;
        private UiTimeRangeSelection selection;
        private final Runnable refreshUi;

        Handle(LinearLayout root, Config config, UiTimeRangeSelection initial, Runnable refreshUi) {
            this.root = root;
            this.config = config;
            this.selection = initial;
            this.refreshUi = refreshUi;
        }

        public UiTimeRangeSelection getSelection() {
            return selection;
        }

        void updateSelection(UiTimeRangeSelection next, boolean notify) {
            this.selection = next != null ? next : UiTimeRangeSelection.all();
            if (refreshUi != null) refreshUi.run();
            if (notify && config.onSelectionChanged != null) {
                config.onSelectionChanged.accept(this.selection);
            }
        }

        public String formatSummary() {
            return UiTimeRangePicker.formatSummary(selection, config.mode, config.nowSec, config.allSummaryLabel);
        }
    }

    private UiTimeRangePicker() {}

    // =========================================================================
    // Localized human-readable formatting
    // =========================================================================

    public static String formatDurationAmount(int amount, DurationUnit unit) {
        DurationUnit u = unit != null ? unit : DurationUnit.DAYS;
        int n = u.clampAmount(amount);
        switch (u) {
            case HOURS:
                return Translator.get(Keys.PickerRelativeHours, n);
            case WEEKS:
                return Translator.get(Keys.PickerRelativeWeeks, n);
            case MONTHS:
                return Translator.get(Keys.PickerRelativeMonths, n);
            case DAYS:
            default:
                return Translator.get(Keys.ExportTimeRangeDays, n);
        }
    }

    public static String formatSummary(
            UiTimeRangeSelection sel, Mode mode, int nowSec, String allLabel) {
        if (sel == null || sel.isAll()) {
            return !TextUtils.isEmpty(allLabel) ? allLabel : Translator.get(Keys.ExportTimeRangeAll);
        }
        if (sel.kind == Kind.RELATIVE) {
            String dur = formatDurationAmount(sel.relativeAmount, sel.relativeUnit);
            if (mode == Mode.BEFORE_POINT) {
                String older = Translator.get(Keys.PickerOlderThan, dur);
                int cutoff = sel.resolveCutoffBeforeSec(nowSec);
                return cutoff > 0
                        ? (older + " \u00B7 " + UiTimeRangeSelection.formatCompactEndpoint(cutoff))
                        : older;
            }
            return Translator.get(Keys.PickerLastDuration, dur);
        }
        if (sel.kind == Kind.EXACT_POINT) {
            return Translator.get(
                    Keys.PickerBeforeSummary,
                    UiTimeRangeSelection.formatDateTimeShort(sel.fromSec));
        }
        return UiTimeRangeSelection.formatCompactEndpoint(sel.fromSec)
                + " \u2192 "
                + UiTimeRangeSelection.formatCompactEndpoint(sel.toSec);
    }

    // =========================================================================
    // Android View builder
    // =========================================================================

    public static Handle create(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            Config config) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);

        final UiTimeRangeSelection[] currentSel = {config.initialSelection};
        final boolean startOnDateTab = currentSel[0].kind == Kind.EXACT_POINT
                || currentSel[0].kind == Kind.EXACT_RANGE;
        final int[] activeTab = {startOnDateTab ? 1 : 0};

        // Mutable relative draft state (for Quick tab custom duration stepper)
        final DurationUnit[] draftUnit = {
                currentSel[0].kind == Kind.RELATIVE ? currentSel[0].relativeUnit : DurationUnit.DAYS
        };
        final int[] draftAmount = {
                currentSel[0].kind == Kind.RELATIVE ? currentSel[0].relativeAmount : 3
        };

        // Mutable exact timestamps (for Date & Time wheel tab)
        int defaultFrom = currentSel[0].kind == Kind.EXACT_POINT || currentSel[0].kind == Kind.EXACT_RANGE
                ? currentSel[0].fromSec
                : (currentSel[0].kind == Kind.RELATIVE
                        ? Math.max(config.minTimestampSec, currentSel[0].resolveMinDateSec(config.nowSec))
                        : Math.max(config.minTimestampSec, config.nowSec - 7 * 86_400));
        int defaultTo = currentSel[0].kind == Kind.EXACT_RANGE
                ? currentSel[0].toSec
                : config.maxTimestampSec;
        final int[] exactFromSec = {
                UiTimeRangeSelection.clampTimestamp(defaultFrom, config.minTimestampSec, config.maxTimestampSec)
        };
        final int[] exactToSec = {
                UiTimeRangeSelection.clampTimestamp(
                        Math.max(exactFromSec[0], defaultTo), config.minTimestampSec, config.maxTimestampSec)
        };
        final boolean[] editingToEndpoint = {false};

        // 1. Segmented mode tab bar: Quick | Date & Time
        String[] modeTabs = {
                Translator.get(Keys.PickerModeQuick),
                Translator.get(Keys.PickerModeDateTime)
        };
        UiDesign.SegmentedTabBar tabBar = new UiDesign.SegmentedTabBar(ctx, modeTabs, p, activeTab[0]);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(ctx, 36));
        root.addView(tabBar, tbLp);

        // 2. Live summary pill
        final TextView summaryPill;
        if (config.showSummaryPill) {
            summaryPill = new TextView(ctx);
            summaryPill.setTextColor(p.tokens.accentText);
            summaryPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
            summaryPill.setTypeface(mediumTf);
            summaryPill.setGravity(Gravity.CENTER);
            summaryPill.setSingleLine(true);
            summaryPill.setEllipsize(TextUtils.TruncateAt.END);
            summaryPill.setPadding(
                    UiSheetComponents.dp(ctx, 12), UiSheetComponents.dp(ctx, 6),
                    UiSheetComponents.dp(ctx, 12), UiSheetComponents.dp(ctx, 6));
            GradientDrawable sumBg = new GradientDrawable();
            sumBg.setColor(p.accentSoft);
            sumBg.setCornerRadius(UiSheetComponents.dp(ctx, 10));
            summaryPill.setBackground(sumBg);
            LinearLayout.LayoutParams sumLp = UiSheetComponents.matchWrap();
            sumLp.topMargin = UiSheetComponents.dp(ctx, 8);
            root.addView(summaryPill, sumLp);
        } else {
            summaryPill = null;
        }

        // 3. Quick panel (1-tap presets + custom duration [ - N + ] + [ Hours | Days | Weeks | Months ])
        LinearLayout quickPanel = new LinearLayout(ctx);
        quickPanel.setOrientation(LinearLayout.VERTICAL);

        final TextView[] presetChips = new TextView[config.quickPresets.length];
        if (config.quickPresets.length > 0) {
            UiWrapFlowLayout flow = new UiWrapFlowLayout(ctx, 6f, 6f, rtl);
            for (int i = 0; i < config.quickPresets.length; i++) {
                final Preset preset = config.quickPresets[i];
                TextView ch = UiSheetComponents.createCompactChip(ctx, p, mediumTf, preset.label, false);
                presetChips[i] = ch;
                flow.addView(ch);
            }
            LinearLayout.LayoutParams flp = UiSheetComponents.matchWrap();
            flp.topMargin = UiSheetComponents.dp(ctx, 10);
            quickPanel.addView(flow, flp);
        }

        // Custom duration card inside Quick panel
        LinearLayout customDurBox = new LinearLayout(ctx);
        customDurBox.setOrientation(LinearLayout.VERTICAL);
        customDurBox.setBackground(UiDesign.createPillDrawable(p, UiSheetComponents.dp(ctx, 14)));
        customDurBox.setPadding(
                UiSheetComponents.dp(ctx, 12), UiSheetComponents.dp(ctx, 10),
                UiSheetComponents.dp(ctx, 12), UiSheetComponents.dp(ctx, 10));
        LinearLayout.LayoutParams cdLp = UiSheetComponents.matchWrap();
        cdLp.topMargin = UiSheetComponents.dp(ctx, 10);
        quickPanel.addView(customDurBox, cdLp);

        final Handle[] handleRef = new Handle[1];
        final UiValuePickerRow.Handle[] amountStepperRef = new UiValuePickerRow.Handle[1];
        final DurationUnit[] units = {
                DurationUnit.HOURS, DurationUnit.DAYS, DurationUnit.WEEKS, DurationUnit.MONTHS
        };
        final String[] unitLabels = {
                Translator.get(Keys.PickerUnitHours),
                Translator.get(Keys.PickerUnitDays),
                Translator.get(Keys.PickerUnitWeeks),
                Translator.get(Keys.PickerUnitMonths)
        };
        final TextView[] unitChips = new TextView[units.length];
        final boolean[] syncingStepper = {false};

        UiValuePickerRow.Spec amountSpec = UiValuePickerRow.Spec
                .builder(Translator.get(Keys.PickerCustomDuration), 1, 365, draftAmount[0])
                .step(1)
                .stepper(true)
                .directEdit(true)
                .slider(false)
                .compactPadding(true)
                .formatter(v -> String.valueOf(draftUnit[0].clampAmount(v)))
                .directParser(raw -> {
                    Integer parsed = UiValuePickerRow.parseDirectInput(
                            raw, 1, draftUnit[0].maxAmount, UiValuePickerRow.NO_SENTINEL, false);
                    return parsed;
                })
                .onChanged((val, fromUser, finished) -> {
                    if (syncingStepper[0] || !fromUser) return;
                    int clamped = draftUnit[0].clampAmount(val);
                    draftAmount[0] = clamped;
                    if (clamped != val && amountStepperRef[0] != null) {
                        syncingStepper[0] = true;
                        amountStepperRef[0].setValue(clamped);
                        syncingStepper[0] = false;
                    }
                    if (finished && handleRef[0] != null) {
                        handleRef[0].updateSelection(
                                UiTimeRangeSelection.relative(draftAmount[0], draftUnit[0]), true);
                    }
                })
                .build();
        amountStepperRef[0] = UiValuePickerRow.addTo(ctx, p, mediumTf, rtl, customDurBox, amountSpec, false);
        amountStepperRef[0].container.setPadding(0, 0, 0, UiSheetComponents.dp(ctx, 8));

        LinearLayout unitRow = new LinearLayout(ctx);
        unitRow.setOrientation(LinearLayout.HORIZONTAL);
        unitRow.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < units.length; i++) {
            final DurationUnit u = units[i];
            TextView uch = UiSheetComponents.createCompactChip(ctx, p, mediumTf, unitLabels[i], false);
            uch.setGravity(Gravity.CENTER);
            uch.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                draftUnit[0] = u;
                draftAmount[0] = u.clampAmount(draftAmount[0]);
                syncingStepper[0] = true;
                if (amountStepperRef[0] != null) {
                    amountStepperRef[0].setValue(draftAmount[0]);
                }
                syncingStepper[0] = false;
                if (handleRef[0] != null) {
                    handleRef[0].updateSelection(
                            UiTimeRangeSelection.relative(draftAmount[0], draftUnit[0]), true);
                }
            });
            unitChips[i] = uch;
            LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) uLp.setMarginStart(UiSheetComponents.dp(ctx, 6));
            unitRow.addView(uch, uLp);
        }
        customDurBox.addView(unitRow, UiSheetComponents.matchWrap());
        root.addView(quickPanel, UiSheetComponents.matchWrap());

        // 4. Date & Time panel (iOS-style 5-column synchronized wheel picker)
        LinearLayout datePanel = new LinearLayout(ctx);
        datePanel.setOrientation(LinearLayout.VERTICAL);

        final TextView fromEndpointValueTv;
        final TextView toEndpointValueTv;
        final LinearLayout fromEndpointBox;
        final LinearLayout toEndpointBox;

        if (config.mode == Mode.TIME_RANGE) {
            LinearLayout endpointsRow = new LinearLayout(ctx);
            endpointsRow.setOrientation(LinearLayout.HORIZONTAL);
            endpointsRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            endpointsRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView[] fromHolder = new TextView[1];
            TextView[] toHolder = new TextView[1];
            fromEndpointBox = buildEndpointCard(ctx, p, mediumTf, Translator.get(Keys.PickerFromLabel), fromHolder);
            toEndpointBox = buildEndpointCard(ctx, p, mediumTf, Translator.get(Keys.PickerToLabel), toHolder);
            fromEndpointValueTv = fromHolder[0];
            toEndpointValueTv = toHolder[0];

            TextView arrowTv = new TextView(ctx);
            arrowTv.setText("\u2192");
            arrowTv.setTextColor(p.textMuted);
            arrowTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            arrowTv.setTypeface(mediumTf);
            arrowTv.setGravity(Gravity.CENTER);
            arrowTv.setPadding(UiSheetComponents.dp(ctx, 6), 0, UiSheetComponents.dp(ctx, 6), 0);

            endpointsRow.addView(fromEndpointBox, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            endpointsRow.addView(arrowTv, UiSheetComponents.wrapWrap());
            endpointsRow.addView(toEndpointBox, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout.LayoutParams epLp = UiSheetComponents.matchWrap();
            epLp.topMargin = UiSheetComponents.dp(ctx, 10);
            datePanel.addView(endpointsRow, epLp);
        } else {
            fromEndpointBox = null;
            toEndpointBox = null;
            fromEndpointValueTv = null;
            toEndpointValueTv = null;
        }

        // Column captions row aligned directly above the 5 wheels
        LinearLayout colHeaderRow = new LinearLayout(ctx);
        colHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        colHeaderRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        colHeaderRow.setPadding(UiSheetComponents.dp(ctx, 6), UiSheetComponents.dp(ctx, 8),
                UiSheetComponents.dp(ctx, 6), UiSheetComponents.dp(ctx, 4));
        colHeaderRow.addView(buildColCaption(ctx, p, mediumTf, Translator.get(Keys.PickerColDay)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        colHeaderRow.addView(buildColCaption(ctx, p, mediumTf, Translator.get(Keys.PickerColMonth)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        colHeaderRow.addView(buildColCaption(ctx, p, mediumTf, Translator.get(Keys.PickerColYear)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.42f));
        colHeaderRow.addView(new View(ctx), new LinearLayout.LayoutParams(UiSheetComponents.dp(ctx, 9), 1));
        colHeaderRow.addView(buildColCaption(ctx, p, mediumTf, Translator.get(Keys.PickerColHour)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        colHeaderRow.addView(new View(ctx), new LinearLayout.LayoutParams(UiSheetComponents.dp(ctx, 10), 1));
        colHeaderRow.addView(buildColCaption(ctx, p, mediumTf, Translator.get(Keys.PickerColMinute)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        datePanel.addView(colHeaderRow, UiSheetComponents.matchWrap());

        // Unified iOS-style Wheel Drum with single continuous center selection capsule
        FrameLayout drumFrame = new FrameLayout(ctx);
        drumFrame.setBackground(UiDesign.createPillDrawable(p, UiSheetComponents.dp(ctx, 16)));
        drumFrame.setPadding(UiSheetComponents.dp(ctx, 6), UiSheetComponents.dp(ctx, 2),
                UiSheetComponents.dp(ctx, 6), UiSheetComponents.dp(ctx, 2));

        // Continuous center selection highlight pill spanning all 5 wheels
        View centerBand = new View(ctx);
        GradientDrawable bandBg = new GradientDrawable();
        bandBg.setColor(p.accentSoft);
        bandBg.setCornerRadius(UiSheetComponents.dp(ctx, 11));
        bandBg.setStroke(Math.max(1, UiSheetComponents.dp(ctx, 1)),
                ContrastGuard.withAlpha(p.accentBlue, p.light ? 56 : 74));
        centerBand.setBackground(bandBg);
        FrameLayout.LayoutParams bandLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(ctx, 36), Gravity.CENTER);
        bandLp.leftMargin = UiSheetComponents.dp(ctx, 2);
        bandLp.rightMargin = UiSheetComponents.dp(ctx, 2);
        drumFrame.addView(centerBand, bandLp);

        // Build year range from minTimestampSec .. maxTimestampSec
        Calendar minCal = Calendar.getInstance();
        minCal.setTimeInMillis(config.minTimestampSec * 1000L);
        Calendar maxCal = Calendar.getInstance();
        maxCal.setTimeInMillis(config.maxTimestampSec * 1000L);
        final int minYear = minCal.get(Calendar.YEAR);
        final int maxYear = Math.max(minYear, maxCal.get(Calendar.YEAR));

        String[] yearItems = new String[maxYear - minYear + 1];
        for (int i = 0; i < yearItems.length; i++) {
            yearItems[i] = String.valueOf(minYear + i);
        }
        String[] monthItems = formatTwoDigitSequence(1, 12);
        String[] hourItems = formatTwoDigitSequence(0, 23);
        String[] minuteItems = formatTwoDigitSequence(0, 59);

        final int[] curParts = decomposeEpoch(exactFromSec[0]); // [year, month1, day, hour, minute]
        final int[] curDayCount = {UiTimeRangeSelection.daysInMonth(curParts[0], curParts[1])};

        UiWheelPickerView dayWheel = new UiWheelPickerView(
                ctx, p, mediumTf, formatTwoDigitSequence(1, curDayCount[0]), curParts[2] - 1, false);
        UiWheelPickerView monthWheel = new UiWheelPickerView(
                ctx, p, mediumTf, monthItems, curParts[1] - 1, true);
        UiWheelPickerView yearWheel = new UiWheelPickerView(
                ctx, p, mediumTf, yearItems, Math.max(0, Math.min(yearItems.length - 1, curParts[0] - minYear)), false);
        UiWheelPickerView hourWheel = new UiWheelPickerView(
                ctx, p, mediumTf, hourItems, curParts[3], true);
        UiWheelPickerView minuteWheel = new UiWheelPickerView(
                ctx, p, mediumTf, minuteItems, curParts[4], true);

        LinearLayout wheelsRow = new LinearLayout(ctx);
        wheelsRow.setOrientation(LinearLayout.HORIZONTAL);
        wheelsRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        wheelsRow.setGravity(Gravity.CENTER_VERTICAL);

        wheelsRow.addView(dayWheel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        wheelsRow.addView(monthWheel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        wheelsRow.addView(yearWheel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.42f));

        View dateTimeDivider = new View(ctx);
        dateTimeDivider.setBackgroundColor(ContrastGuard.withAlpha(p.divider, 180));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                Math.max(1, UiSheetComponents.dp(ctx, 1)), UiSheetComponents.dp(ctx, 96));
        divLp.leftMargin = UiSheetComponents.dp(ctx, 4);
        divLp.rightMargin = UiSheetComponents.dp(ctx, 4);
        wheelsRow.addView(dateTimeDivider, divLp);

        wheelsRow.addView(hourWheel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView colonTv = new TextView(ctx);
        colonTv.setText(":");
        colonTv.setTextColor(p.textPrimary);
        colonTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        colonTv.setTypeface(mediumTf);
        colonTv.setGravity(Gravity.CENTER);
        wheelsRow.addView(colonTv, new LinearLayout.LayoutParams(
                UiSheetComponents.dp(ctx, 10), ViewGroup.LayoutParams.WRAP_CONTENT));

        wheelsRow.addView(minuteWheel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        drumFrame.addView(wheelsRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        datePanel.addView(drumFrame, UiSheetComponents.matchWrap());
        root.addView(datePanel, UiSheetComponents.matchWrap());

        // Synchronization closures
        final boolean[] syncingWheels = {false};

        Runnable loadActiveEndpointIntoWheels = () -> {
            syncingWheels[0] = true;
            int ts = (config.mode == Mode.TIME_RANGE && editingToEndpoint[0]) ? exactToSec[0] : exactFromSec[0];
            int[] parts = decomposeEpoch(ts);
            int days = UiTimeRangeSelection.daysInMonth(parts[0], parts[1]);
            if (days != curDayCount[0]) {
                curDayCount[0] = days;
                dayWheel.setItems(formatTwoDigitSequence(1, days), parts[2] - 1, false);
            } else {
                dayWheel.setSelectedIndex(parts[2] - 1, true);
            }
            monthWheel.setSelectedIndex(parts[1] - 1, true);
            yearWheel.setSelectedIndex(Math.max(0, Math.min(yearItems.length - 1, parts[0] - minYear)), true);
            hourWheel.setSelectedIndex(parts[3], true);
            minuteWheel.setSelectedIndex(parts[4], true);
            syncingWheels[0] = false;
        };

        java.util.function.Consumer<Boolean> commitWheelsToSelection = settled -> {
            if (syncingWheels[0]) return;
            int y = minYear + yearWheel.getSelectedIndex();
            int m = monthWheel.getSelectedIndex() + 1;
            int maxDay = UiTimeRangeSelection.daysInMonth(y, m);
            int d = Math.min(dayWheel.getSelectedIndex() + 1, maxDay);
            if (settled && maxDay != curDayCount[0]) {
                syncingWheels[0] = true;
                curDayCount[0] = maxDay;
                dayWheel.setItems(formatTwoDigitSequence(1, maxDay), d - 1, false);
                syncingWheels[0] = false;
            }
            int h = hourWheel.getSelectedIndex();
            int min = minuteWheel.getSelectedIndex();
            int ts = UiTimeRangeSelection.toEpochSeconds(y, m, d, h, min);
            int clamped = UiTimeRangeSelection.clampTimestamp(ts, config.minTimestampSec, config.maxTimestampSec);
            if (clamped != ts) {
                if (config.mode == Mode.TIME_RANGE && editingToEndpoint[0]) {
                    exactToSec[0] = clamped;
                } else {
                    exactFromSec[0] = clamped;
                }
                if (settled) {
                    loadActiveEndpointIntoWheels.run();
                }
            } else {
                if (config.mode == Mode.TIME_RANGE && editingToEndpoint[0]) {
                    exactToSec[0] = clamped;
                    if (exactToSec[0] < exactFromSec[0]) {
                        exactFromSec[0] = exactToSec[0];
                    }
                } else {
                    exactFromSec[0] = clamped;
                    if (config.mode == Mode.TIME_RANGE && exactFromSec[0] > exactToSec[0]) {
                        exactToSec[0] = exactFromSec[0];
                    }
                }
            }
            if (handleRef[0] != null) {
                UiTimeRangeSelection next = config.mode == Mode.TIME_RANGE
                        ? UiTimeRangeSelection.exactRange(exactFromSec[0], exactToSec[0])
                        : UiTimeRangeSelection.exactPoint(exactFromSec[0]);
                handleRef[0].updateSelection(next, settled);
            }
        };

        UiWheelPickerView.OnItemSelectedListener wheelListener = (index, fromUser, settled) -> {
            if (!fromUser || syncingWheels[0]) return;
            commitWheelsToSelection.accept(settled);
        };
        dayWheel.setOnItemSelectedListener(wheelListener);
        monthWheel.setOnItemSelectedListener(wheelListener);
        yearWheel.setOnItemSelectedListener(wheelListener);
        hourWheel.setOnItemSelectedListener(wheelListener);
        minuteWheel.setOnItemSelectedListener(wheelListener);

        Runnable refreshUi = () -> {
            UiTimeRangeSelection sel = handleRef[0] != null ? handleRef[0].selection : currentSel[0];
            currentSel[0] = sel;

            quickPanel.setVisibility(activeTab[0] == 0 ? View.VISIBLE : View.GONE);
            datePanel.setVisibility(activeTab[0] == 1 ? View.VISIBLE : View.GONE);

            if (summaryPill != null) {
                summaryPill.setText(formatSummary(sel, config.mode, config.nowSec, config.allSummaryLabel));
            }

            // Sync Quick preset chips
            for (int i = 0; i < config.quickPresets.length; i++) {
                boolean active = config.quickPresets[i].selection.equals(sel);
                UiSheetComponents.styleSelectChip(ctx, p, mediumTf, presetChips[i], active);
            }

            // Sync custom duration unit chips
            for (int i = 0; i < units.length; i++) {
                boolean active = sel.kind == Kind.RELATIVE && sel.relativeUnit == units[i];
                UiSheetComponents.styleSelectChip(ctx, p, mediumTf, unitChips[i], active);
            }

            // Sync From -> To endpoint cards
            if (fromEndpointBox != null && toEndpointBox != null) {
                fromEndpointValueTv.setText(UiTimeRangeSelection.formatCompactEndpoint(exactFromSec[0]));
                toEndpointValueTv.setText(UiTimeRangeSelection.formatCompactEndpoint(exactToSec[0]));
                styleEndpointCard(ctx, p, fromEndpointBox, !editingToEndpoint[0]);
                styleEndpointCard(ctx, p, toEndpointBox, editingToEndpoint[0]);
            }
        };

        if (fromEndpointBox != null && toEndpointBox != null) {
            fromEndpointBox.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                editingToEndpoint[0] = false;
                loadActiveEndpointIntoWheels.run();
                refreshUi.run();
            });
            toEndpointBox.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                editingToEndpoint[0] = true;
                loadActiveEndpointIntoWheels.run();
                refreshUi.run();
            });
        }

        // Bind Quick preset clicks
        for (int i = 0; i < config.quickPresets.length; i++) {
            final Preset preset = config.quickPresets[i];
            presetChips[i].setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (preset.selection.kind == Kind.RELATIVE) {
                    draftUnit[0] = preset.selection.relativeUnit;
                    draftAmount[0] = preset.selection.relativeAmount;
                    syncingStepper[0] = true;
                    if (amountStepperRef[0] != null) amountStepperRef[0].setValue(draftAmount[0]);
                    syncingStepper[0] = false;
                }
                if (handleRef[0] != null) {
                    handleRef[0].updateSelection(preset.selection, true);
                }
            });
        }

        // Mode switcher handler
        tabBar.setOnTabSelectedListener(idx -> {
            if (activeTab[0] == idx) return;
            activeTab[0] = idx;
            if (idx == 1) {
                // Seed wheels cleanly from whatever Quick selection is currently active
                if (currentSel[0].kind == Kind.RELATIVE) {
                    int resolved = config.mode == Mode.BEFORE_POINT
                            ? currentSel[0].resolveCutoffBeforeSec(config.nowSec)
                            : currentSel[0].resolveMinDateSec(config.nowSec);
                    exactFromSec[0] = UiTimeRangeSelection.clampTimestamp(
                            resolved, config.minTimestampSec, config.maxTimestampSec);
                    exactToSec[0] = config.maxTimestampSec;
                } else if (currentSel[0].kind == Kind.ALL) {
                    exactFromSec[0] = UiTimeRangeSelection.clampTimestamp(
                            config.nowSec - 7 * 86_400, config.minTimestampSec, config.maxTimestampSec);
                    exactToSec[0] = config.maxTimestampSec;
                }
                loadActiveEndpointIntoWheels.run();
                UiTimeRangeSelection next = config.mode == Mode.TIME_RANGE
                        ? UiTimeRangeSelection.exactRange(exactFromSec[0], exactToSec[0])
                        : UiTimeRangeSelection.exactPoint(exactFromSec[0]);
                if (handleRef[0] != null) {
                    handleRef[0].updateSelection(next, true);
                }
            } else {
                refreshUi.run();
            }
        });

        Handle handle = new Handle(root, config, currentSel[0], refreshUi);
        handleRef[0] = handle;
        refreshUi.run();
        return handle;
    }

    private static LinearLayout buildEndpointCard(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String caption, TextView[] valueOut) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiSheetComponents.dp(ctx, 10), UiSheetComponents.dp(ctx, 7),
                UiSheetComponents.dp(ctx, 10), UiSheetComponents.dp(ctx, 7));
        UiDesign.attachPressScale(box);

        TextView capTv = new TextView(ctx);
        capTv.setText(caption);
        capTv.setTextColor(p.textMuted);
        capTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        capTv.setTypeface(mediumTf);
        capTv.setSingleLine(true);
        box.addView(capTv, UiSheetComponents.matchWrap());

        TextView valTv = new TextView(ctx);
        valTv.setTextColor(p.textPrimary);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
        valTv.setTypeface(mediumTf);
        valTv.setSingleLine(true);
        valTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams vlp = UiSheetComponents.matchWrap();
        vlp.topMargin = UiSheetComponents.dp(ctx, 2);
        box.addView(valTv, vlp);

        valueOut[0] = valTv;
        return box;
    }

    private static void styleEndpointCard(Context ctx, UiDesign.Palette p, LinearLayout box, boolean active) {
        float r = UiSheetComponents.dp(ctx, 12);
        if (active) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(p.accentSoft);
            bg.setCornerRadius(r);
            bg.setStroke(Math.max(1, UiSheetComponents.dp(ctx, 1.3f)), p.accentBlue);
            box.setBackground(bg);
        } else {
            box.setBackground(UiDesign.createPillDrawable(p, r));
        }
        box.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
    }

    private static TextView buildColCaption(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String label) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(p.textMuted);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(mediumTf);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }

    private static String[] formatTwoDigitSequence(int startInclusive, int endInclusive) {
        int count = Math.max(0, endInclusive - startInclusive + 1);
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            out[i] = String.format(Locale.US, "%02d", startInclusive + i);
        }
        return out;
    }

    private static int[] decomposeEpoch(int epochSec) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(epochSec * 1000L);
        return new int[]{
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE)
        };
    }
}
