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
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;

/**
 * Shared, cohesive building blocks for all TeleVip bottom sheets so spacing, typography,
 * switch dimensions ({@code 48x28dp}), press feedback ({@link UiDesign#attachPressScale}),
 * ripples, haptics, and RTL mirroring stay 100% uniform across old and new sheets.
 */
public final class UiSheetComponents {

    public static final int BUTTON_PRIMARY = 0;
    public static final int BUTTON_SECONDARY = 1;
    public static final int BUTTON_DANGER = 2;
    public static final int BUTTON_WARNING = 3;
    public static final int BUTTON_ACCENT_SOFT = 4;

    private static final int TAG_EXPAND_RUNNER = 0x5456_4558;
    private static final int TAG_CONDITION_DISABLED = 0x5456_C0D1;
    private static final int TAG_ROW_SUBTITLE = 0x5456_5355;

    /**
     * Descriptor for one child toggle inside an {@link ExpandableSwitchGroup}.
     */
    public static final class ExpandableChildSpec {
        public final UiOptionSpec opt;
        public final String title;
        public final String desc;
        public final BoolGetter getter;
        public final BoolSetter setter;

        public ExpandableChildSpec(
                UiOptionSpec opt,
                String title,
                String desc,
                BoolGetter getter,
                BoolSetter setter) {
            this.opt = opt;
            this.title = title;
            this.desc = desc;
            this.getter = getter;
            this.setter = setter;
        }
    }

    /**
     * Handle returned by {@link #addExpandableSwitchGroup} exposing the parent header row,
     * master switch, child rows, and programmatic expand/sync controls.
     */
    public static final class ExpandableSwitchGroup {
        public final LinearLayout wrapper;
        public final LinearLayout parentRow;
        public final LinearLayout childrenContainer;
        public final LinearLayout[] childRows;
        public final UiDesign.PillSwitchView masterSwitch;
        public final UiDesign.PillSwitchView[] childSwitches;
        private final Runnable expandAction;
        private final Runnable syncAction;

        ExpandableSwitchGroup(
                LinearLayout wrapper,
                LinearLayout parentRow,
                LinearLayout childrenContainer,
                LinearLayout[] childRows,
                UiDesign.PillSwitchView masterSwitch,
                UiDesign.PillSwitchView[] childSwitches,
                Runnable expandAction,
                Runnable syncAction) {
            this.wrapper = wrapper;
            this.parentRow = parentRow;
            this.childrenContainer = childrenContainer;
            this.childRows = childRows;
            this.masterSwitch = masterSwitch;
            this.childSwitches = childSwitches;
            this.expandAction = expandAction;
            this.syncAction = syncAction;
        }

        public void expand() {
            expandAction.run();
        }

        public void sync() {
            syncAction.run();
        }
    }

    /**
     * Walks upward from {@code view} and expands any collapsed {@link ExpandableSwitchGroup}
     * containers so deep-link / search arrival always reveals and scrolls cleanly to child rows.
     */
    public static void setRevealRunner(View view, Runnable revealRunner) {
        if (view != null) {
            view.setTag(TAG_EXPAND_RUNNER, revealRunner);
        }
    }

    public static void ensureAncestorsExpanded(View view) {
        if (view == null) return;
        ViewParent cur = view.getParent();
        while (cur instanceof View) {
            View v = (View) cur;
            Object tag = v.getTag(TAG_EXPAND_RUNNER);
            if (tag instanceof Runnable) {
                ((Runnable) tag).run();
            }
            cur = v.getParent();
        }
    }

    public interface BoolGetter {
        boolean get();
    }

    public interface BoolSetter {
        void set(boolean value);
    }

    public interface IntGetter {
        int get();
    }

    public interface IntSetter {
        void set(int index);
    }

    public interface IntFormatter {
        String format(int value);
    }

    public interface OnSliderChanged {
        void onChange(int value, boolean fromUser, boolean finished);
    }

    /**
     * Handle returned by {@link #addSliderRow} exposing the row view, slider widget, live value
     * pill, and helpers for syncing value or toggling interactivity.
     */
    public static final class SliderRow {
        public final LinearLayout container;
        public final UiDesign.UiSliderView slider;
        public final TextView valuePill;
        private final UiValuePickerRow.Handle handle;

        SliderRow(UiValuePickerRow.Handle handle) {
            this.handle = handle;
            this.container = handle.container;
            this.slider = handle.slider;
            this.valuePill = handle.valuePill;
        }

        public void syncValue(int value) {
            handle.setValue(value);
        }

        public void setInteractive(boolean interactive) {
            handle.setInteractive(interactive);
        }
    }

    /**
     * Handle returned by {@link #addChipGridRow} exposing the container, individual chips, and
     * selection/interactivity synchronization.
     */
    public static final class ChipGridRow {
        public final LinearLayout container;
        public final TextView[] chips;
        private final Runnable syncAction;
        private boolean interactive = true;

        ChipGridRow(LinearLayout container, TextView[] chips, Runnable syncAction) {
            this.container = container;
            this.chips = chips;
            this.syncAction = syncAction;
        }

        public void syncSelection() {
            syncAction.run();
        }

        boolean isInteractive() {
            return interactive;
        }

        public void setInteractive(boolean interactive) {
            this.interactive = interactive;
            for (TextView chip : chips) {
                chip.setEnabled(interactive);
                chip.setClickable(interactive);
            }
        }
    }

    private UiSheetComponents() {}

    public static int dp(Context ctx, float dp) {
        return AndroidHelpers.dp(ctx, dp);
    }

    /**
     * Marks a row or chip subtree as disabled due to an unmet runtime/device condition.
     * Subsequent {@link #setGroupInteractive(View, boolean)} calls with {@code true} preserve this
     * disabled state so toggling a sheet master switch ON never re-enables unmet controls.
     */
    public static void applyConditionDisabled(View view, boolean disabled) {
        if (view == null) return;
        view.setTag(TAG_CONDITION_DISABLED, disabled ? Boolean.TRUE : null);
        view.setAlpha(disabled ? 0.45f : 1f);
        setGroupInteractiveInternal(view, !disabled, true);
    }

    public static void setRowSubtitle(View row, String subtitle) {
        if (row == null) return;
        View sub = row.findViewWithTag(TAG_ROW_SUBTITLE);
        if (sub instanceof TextView) {
            TextView tv = (TextView) sub;
            boolean hasText = subtitle != null && !subtitle.isEmpty();
            tv.setText(hasText ? subtitle : "");
            tv.setVisibility(hasText ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Recursively toggles interactivity on a dimmed view subtree so nested switches and
     * sliders ignore touch events while their controlling master switch is OFF.
     */
    public static void setGroupInteractive(View view, boolean enabled) {
        setGroupInteractiveInternal(view, enabled, false);
    }

    private static void setGroupInteractiveInternal(View view, boolean enabled, boolean ignoreConditionTag) {
        if (view == null) return;
        if (enabled && !ignoreConditionTag && Boolean.TRUE.equals(view.getTag(TAG_CONDITION_DISABLED))) {
            return;
        }
        if (view instanceof UiDesign.PillSwitchView) {
            ((UiDesign.PillSwitchView) view).setDisabled(!enabled);
            return;
        }
        if (view instanceof UiDesign.UiSliderView) {
            ((UiDesign.UiSliderView) view).setEnabledState(enabled);
            return;
        }
        view.setEnabled(enabled);
        if (view.hasOnClickListeners()) {
            view.setClickable(enabled);
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                setGroupInteractiveInternal(vg.getChildAt(i), enabled, false);
            }
        }
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams topMarginLp(Context ctx, int topDp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = dp(ctx, topDp);
        return lp;
    }

    public static LinearLayout createCard(Context ctx, UiDesign.Palette p) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, dp(ctx, p.cardRadiusDp)));
        card.setClipToOutline(true);
        return card;
    }

    /**
     * Pins a compact master-enable toggle card above the sheet's scrollable area and tab bar
     * so users never lose the primary switch while switching tabs or scrolling.
     */
    public static UiDesign.PillSwitchView addPinnedMasterCard(
            Context ctx,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String subtitle,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onUpdate) {
        LinearLayout masterCard = createCard(ctx, p);
        UiDesign.PillSwitchView sw = addToggleRow(
                ctx, p, mediumTf, rtl, masterCard, title, subtitle, getter, setter, onUpdate, false);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(dp(ctx, 14), 0, dp(ctx, 14), dp(ctx, 10));
        sheet.addPinnedHeader(masterCard, lp);
        return sw;
    }

    public static View createDivider(Context ctx, UiDesign.Palette p) {
        return createDivider(ctx, p, 16);
    }

    public static View createDivider(Context ctx, UiDesign.Palette p, int startInsetDp) {
        View div = new View(ctx);
        div.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 0.7f)));
        lp.setMarginStart(dp(ctx, startInsetDp));
        lp.setMarginEnd(dp(ctx, 16));
        div.setLayoutParams(lp);
        return div;
    }

    /**
     * Builds a standardized card section header row with a rounded icon badge and accent title.
     */
    public static LinearLayout createSectionHeaderRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            String title,
            int badgeColor,
            int iconType) {
        final boolean rtl = Translator.isRtl();
        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        headerRow.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 10));

        ImageView badge = new ImageView(ctx);
        badge.setImageDrawable(UiDesign.badgeDrawable(
                p, badgeColor, dp(ctx, 6), iconType, ContrastGuard.bestOnColor(badgeColor)));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22));

        TextView headerTv = new TextView(ctx);
        headerTv.setText(title);
        headerTv.setTextColor(p.tokens.accentText);
        headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        headerTv.setTypeface(mediumTf);
        headerTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        headerTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        if (rtl) {
            badgeLp.leftMargin = dp(ctx, 10);
            headerRow.addView(headerTv);
            headerRow.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = dp(ctx, 10);
            headerRow.addView(badge, badgeLp);
            headerRow.addView(headerTv);
        }
        return headerRow;
    }

    /**
     * Adds a standardized switch toggle row to {@code card} with consistent padding, RTL layout,
     * ripple, {@code 48x28dp} {@link UiDesign.PillSwitchView}, and subtle toggle haptic.
     */
    public static UiDesign.PillSwitchView addToggleRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface titleTf,
            boolean rtl,
            LinearLayout card,
            String title,
            String desc,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        if (withDivider) {
            card.addView(createDivider(ctx, p));
        }

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 50));
        row.setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        if (titleTf != null) {
            titleTv.setTypeface(titleTf);
        }
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv, matchWrap());

        if (desc != null && !desc.isEmpty()) {
            TextView subTv = new TextView(ctx);
            subTv.setTag(TAG_ROW_SUBTITLE);
            subTv.setText(desc);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setLineSpacing(dp(ctx, 1.5f), 1.0f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = matchWrap();
            subLp.topMargin = dp(ctx, 2);
            textCol.addView(subTv, subLp);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(ctx, getter.get(), p);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 28));
        if (rtl) {
            swLp.rightMargin = dp(ctx, 12);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(ctx, 12);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        Runnable toggle = () -> {
            boolean next = !getter.get();
            setter.set(next);
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onUpdate != null) onUpdate.run();
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());

        card.addView(row, matchWrap());
        return sw;
    }

    /**
     * Adds a {@code Hide Seen}-style collapsible switch group inside {@code card}:
     * compact 1-row header with title, inline {@code N/M ▾} badge pill, vertical divider, and
     * master switch on the trailing edge; tapping the text area smoothly expands/collapses the
     * indented child toggles.
     */
    public static ExpandableSwitchGroup addExpandableSwitchGroup(
            Context ctx,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String title,
            String desc,
            BoolGetter masterGetter,
            BoolSetter masterSetter,
            ExpandableChildSpec[] children,
            boolean[] expandedState,
            Runnable onUpdate,
            boolean withDivider,
            boolean autoDisableMasterWhenEmpty) {
        if (withDivider) {
            card.addView(createDivider(ctx, p));
        }
        final int total = children != null ? children.length : 0;
        final boolean[] expanded = (expandedState != null && expandedState.length > 0)
                ? expandedState
                : new boolean[]{false};

        LinearLayout wrapper = new LinearLayout(ctx);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout parentRow = new LinearLayout(ctx);
        parentRow.setOrientation(LinearLayout.HORIZONTAL);
        parentRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        parentRow.setGravity(Gravity.CENTER_VERTICAL);
        parentRow.setMinimumHeight(dp(ctx, 52));
        parentRow.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        parentRow.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout titleRow = new LinearLayout(ctx);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams titleTvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        final UiDesign.ValuePillBadge countBadge = total > 0
                ? UiDesign.createCompactExpandableCountPill(ctx, p, "0/" + total, rtl)
                : null;
        if (countBadge != null) {
            LinearLayout.LayoutParams badgeLp = wrapWrap();
            if (rtl) {
                badgeLp.rightMargin = dp(ctx, 8);
                titleRow.addView(countBadge.root, badgeLp);
                titleRow.addView(titleTv, titleTvLp);
            } else {
                badgeLp.leftMargin = dp(ctx, 8);
                titleRow.addView(titleTv, titleTvLp);
                titleRow.addView(countBadge.root, badgeLp);
            }
        } else {
            titleRow.addView(titleTv, titleTvLp);
        }

        LinearLayout.LayoutParams titleRowLp = wrapWrap();
        titleRowLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(titleRow, titleRowLp);

        if (desc != null && !desc.isEmpty()) {
            TextView subTv = new TextView(ctx);
            subTv.setTag(TAG_ROW_SUBTITLE);
            subTv.setText(desc);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setLineSpacing(dp(ctx, 1.5f), 1.0f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = matchWrap();
            subLp.topMargin = dp(ctx, 2.5f);
            textCol.addView(subTv, subLp);
        }

        final UiDesign.PillSwitchView masterSw = new UiDesign.PillSwitchView(ctx, masterGetter.get(), p);
        FrameLayout swHitZone = new FrameLayout(ctx);
        swHitZone.setMinimumWidth(dp(ctx, 52));
        swHitZone.setMinimumHeight(dp(ctx, 44));
        swHitZone.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(ctx, 12)));
        swHitZone.addView(masterSw, new FrameLayout.LayoutParams(dp(ctx, 48), dp(ctx, 28), Gravity.CENTER));

        View vDiv = new View(ctx);
        vDiv.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams vDivLp = new LinearLayout.LayoutParams(Math.max(1, dp(ctx, 0.7f)), dp(ctx, 26));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swZoneLp = new LinearLayout.LayoutParams(dp(ctx, 52), dp(ctx, 44));
        if (rtl) {
            swZoneLp.rightMargin = dp(ctx, 10);
            textLp.leftMargin = dp(ctx, 12);
            parentRow.addView(swHitZone, swZoneLp);
            parentRow.addView(vDiv, vDivLp);
            parentRow.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(ctx, 12);
            swZoneLp.leftMargin = dp(ctx, 10);
            parentRow.addView(textCol, textLp);
            parentRow.addView(vDiv, vDivLp);
            parentRow.addView(swHitZone, swZoneLp);
        }

        final LinearLayout childrenContainer = new LinearLayout(ctx);
        childrenContainer.setOrientation(LinearLayout.VERTICAL);
        childrenContainer.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
        if (countBadge != null) {
            countBadge.chevron.setRotation(expanded[0] ? 180f : 0f);
        }

        final LinearLayout[] childRows = new LinearLayout[total];
        final UiDesign.PillSwitchView[] childSwitches = new UiDesign.PillSwitchView[total];

        final Runnable syncUi = () -> {
            boolean masterOn = masterGetter.get();
            int enabledCount = 0;
            for (int i = 0; i < total; i++) {
                boolean on = children[i].getter.get();
                if (masterOn && on) enabledCount++;
                if (childSwitches[i] != null) {
                    childSwitches[i].setChecked(masterOn && on, true);
                }
            }
            masterSw.setChecked(masterOn, true);
            if (countBadge != null) {
                countBadge.label.setText(enabledCount + "/" + total);
            }
            childrenContainer.setAlpha(masterOn ? 1f : 0.62f);
        };

        final Runnable applyExpanded = () -> {
            childrenContainer.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
            if (countBadge != null) {
                countBadge.chevron.animate()
                        .rotation(expanded[0] ? 180f : 0f)
                        .setDuration(180)
                        .start();
            }
        };

        final Runnable expandNow = () -> {
            if (!expanded[0]) {
                expanded[0] = true;
                childrenContainer.setVisibility(View.VISIBLE);
                if (countBadge != null) {
                    countBadge.chevron.setRotation(180f);
                }
            }
        };
        childrenContainer.setTag(TAG_EXPAND_RUNNER, expandNow);

        for (int i = 0; i < total; i++) {
            final int idx = i;
            final ExpandableChildSpec spec = children[i];
            childrenContainer.addView(createDivider(ctx, p, 32));

            LinearLayout childRow = new LinearLayout(ctx);
            childRow.setOrientation(LinearLayout.HORIZONTAL);
            childRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            childRow.setGravity(Gravity.CENTER_VERTICAL);
            childRow.setMinimumHeight(dp(ctx, 48));
            childRow.setPadding(
                    rtl ? dp(ctx, 16) : dp(ctx, 32),
                    dp(ctx, 11),
                    rtl ? dp(ctx, 32) : dp(ctx, 16),
                    dp(ctx, 11));
            childRow.setBackground(UiDesign.createRowRipple(p.ripple));

            LinearLayout cTextCol = new LinearLayout(ctx);
            cTextCol.setOrientation(LinearLayout.VERTICAL);
            cTextCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

            TextView cTitle = new TextView(ctx);
            cTitle.setText(spec.title);
            cTitle.setTextColor(p.textPrimary);
            cTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            cTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            cTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            cTextCol.addView(cTitle, matchWrap());

            if (spec.desc != null && !spec.desc.isEmpty()) {
                TextView cSub = new TextView(ctx);
                cSub.setText(spec.desc);
                cSub.setTextColor(p.textSecondary);
                cSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                cSub.setLineSpacing(dp(ctx, 1.5f), 1.0f);
                cSub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                cSub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams csLp = matchWrap();
                csLp.topMargin = dp(ctx, 2);
                cTextCol.addView(cSub, csLp);
            }

            UiDesign.PillSwitchView cSw = new UiDesign.PillSwitchView(
                    ctx, masterGetter.get() && spec.getter.get(), p);
            childSwitches[idx] = cSw;

            LinearLayout.LayoutParams cTextLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams cSwLp = new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 28));
            if (rtl) {
                cSwLp.rightMargin = dp(ctx, 12);
                childRow.addView(cSw, cSwLp);
                childRow.addView(cTextCol, cTextLp);
            } else {
                cTextLp.rightMargin = dp(ctx, 12);
                childRow.addView(cTextCol, cTextLp);
                childRow.addView(cSw, cSwLp);
            }

            Runnable toggleChild = () -> {
                boolean wasMasterOn = masterGetter.get();
                boolean next = !(wasMasterOn && spec.getter.get());
                spec.setter.set(next);
                if (next && !wasMasterOn) {
                    masterSetter.set(true);
                } else if (!next && wasMasterOn && autoDisableMasterWhenEmpty) {
                    boolean anyLeft = false;
                    for (ExpandableChildSpec c : children) {
                        if (c.getter.get()) {
                            anyLeft = true;
                            break;
                        }
                    }
                    if (!anyLeft) {
                        masterSetter.set(false);
                    }
                }
                syncUi.run();
                cSw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (onUpdate != null) onUpdate.run();
            };
            childRow.setOnClickListener(v -> toggleChild.run());
            cSw.setOnClickListener(v -> toggleChild.run());

            childRows[idx] = childRow;
            childrenContainer.addView(childRow, matchWrap());
        }

        Runnable toggleMaster = () -> {
            boolean next = !masterGetter.get();
            if (next && total > 0 && autoDisableMasterWhenEmpty) {
                boolean anyChildOn = false;
                for (ExpandableChildSpec c : children) {
                    if (c.getter.get()) {
                        anyChildOn = true;
                        break;
                    }
                }
                if (!anyChildOn) {
                    for (ExpandableChildSpec c : children) {
                        c.setter.set(true);
                    }
                }
            }
            masterSetter.set(next);
            syncUi.run();
            masterSw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onUpdate != null) onUpdate.run();
        };
        swHitZone.setOnClickListener(v -> toggleMaster.run());
        masterSw.setOnClickListener(v -> toggleMaster.run());

        parentRow.setOnClickListener(v -> {
            if (total == 0) {
                toggleMaster.run();
                return;
            }
            expanded[0] = !expanded[0];
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            applyExpanded.run();
        });

        wrapper.addView(parentRow, matchWrap());
        wrapper.addView(childrenContainer, matchWrap());
        card.addView(wrapper, matchWrap());
        syncUi.run();

        return new ExpandableSwitchGroup(
                wrapper, parentRow, childrenContainer, childRows,
                masterSw, childSwitches, expandNow, syncUi);
    }

    /**
     * Adds a subtle footer hint paragraph inside a card (commonly beneath a master toggle).
     */
    public static TextView addCardHint(
            Context ctx, UiDesign.Palette p, boolean rtl, LinearLayout card, String text) {
        TextView hintTv = new TextView(ctx);
        hintTv.setText(text);
        hintTv.setTextColor(p.textSecondary);
        hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        hintTv.setLineSpacing(dp(ctx, 2f), 1.0f);
        hintTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        hintTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams hLp = matchWrap();
        hLp.setMargins(dp(ctx, 16), 0, dp(ctx, 16), dp(ctx, 12));
        card.addView(hintTv, hLp);
        return hintTv;
    }

    /**
     * Adds a labeled horizontal chip selector row inside {@code card} with press-scale, ripple,
     * haptic feedback, and returns a {@link Runnable} to re-sync active chip visuals.
     */
    public static Runnable addChipSelectorRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String label,
            String[] labels,
            IntGetter selectedIdxGetter,
            IntSetter onSelected,
            boolean withDivider) {
        return addChipSelectorRow(ctx, p, mediumTf, rtl, card, label, null, labels,
                selectedIdxGetter, onSelected, null, withDivider);
    }

    public static Runnable addChipSelectorRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String label,
            String subtitle,
            String[] labels,
            IntGetter selectedIdxGetter,
            IntSetter onSelected,
            java.util.function.IntPredicate isChipEnabled,
            boolean withDivider) {
        if (withDivider) {
            card.addView(createDivider(ctx, p));
        }
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));

        if (label != null && !label.isEmpty()) {
            TextView titleTv = new TextView(ctx);
            titleTv.setText(label);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            titleTv.setTypeface(mediumTf);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            box.addView(titleTv, matchWrap());
        }

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(ctx);
            subTv.setTag(TAG_ROW_SUBTITLE);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setLineSpacing(dp(ctx, 1.5f), 1.0f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = matchWrap();
            subLp.topMargin = dp(ctx, 2);
            box.addView(subTv, subLp);
        }

        LinearLayout chipRow = new LinearLayout(ctx);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams crLp = matchWrap();
        if ((label != null && !label.isEmpty()) || (subtitle != null && !subtitle.isEmpty())) {
            crLp.topMargin = dp(ctx, 8);
        }

        final float chipRadius = dp(ctx, p.usesFloatingChrome ? 11f : 9f);
        final TextView[] chips = new TextView[labels.length];
        final Runnable sync = () -> {
            int sel = selectedIdxGetter.get();
            for (int i = 0; i < chips.length; i++) {
                boolean enabled = isChipEnabled == null || isChipEnabled.test(i);
                styleSelectChip(ctx, p, mediumTf, chips[i], enabled && i == sel);
                if (!enabled) {
                    applyConditionDisabled(chips[i], true);
                }
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean enabled = isChipEnabled == null || isChipEnabled.test(idx);
            TextView chip = new TextView(ctx);
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            chip.setTypeface(mediumTf);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMinimumHeight(dp(ctx, 40));
            chip.setPadding(dp(ctx, 6), dp(ctx, 9), dp(ctx, 6), dp(ctx, 9));
            if (enabled) {
                chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipRadius));
                UiDesign.attachPressScale(chip);
                chip.setOnClickListener(v -> {
                    if (selectedIdxGetter.get() != idx) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    onSelected.set(idx);
                    sync.run();
                });
            } else {
                applyConditionDisabled(chip, true);
            }
            chips[i] = chip;

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(dp(ctx, 6));
            chipRow.addView(chip, lp);
        }
        sync.run();
        box.addView(chipRow, crLp);
        card.addView(box, matchWrap());

        return sync;
    }

    /**
     * Adds a multi-row equal-width chip grid (e.g. {@code {2, 2}} or {@code {3, 2}}) inside
     * {@code card} with optional title, press-scale, ripple, haptic tick, and live selection sync.
     */
    public static ChipGridRow addChipGridRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String label,
            String[] labels,
            int[] rowCounts,
            IntGetter selectedIdxGetter,
            IntSetter onSelected,
            boolean withDivider) {
        if (withDivider) {
            card.addView(createDivider(ctx, p));
        }
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 14));

        if (label != null && !label.isEmpty()) {
            TextView titleTv = new TextView(ctx);
            titleTv.setText(label);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            titleTv.setTypeface(mediumTf);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            box.addView(titleTv, matchWrap());
        }

        final float chipRadius = dp(ctx, p.usesFloatingChrome ? 11f : 9f);
        final TextView[] chips = new TextView[labels.length];
        final ChipGridRow[] holder = new ChipGridRow[1];
        final Runnable sync = () -> {
            int sel = selectedIdxGetter.get();
            for (int i = 0; i < chips.length; i++) {
                styleSelectChip(ctx, p, mediumTf, chips[i], i == sel);
            }
        };

        int[] effectiveRows = (rowCounts != null && rowCounts.length > 0)
                ? rowCounts
                : new int[]{labels.length};

        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gridLp = matchWrap();
        if (label != null && !label.isEmpty()) {
            gridLp.topMargin = dp(ctx, 9);
        }

        int offset = 0;
        for (int r = 0; r < effectiveRows.length && offset < labels.length; r++) {
            int count = Math.min(Math.max(1, effectiveRows[r]), labels.length - offset);
            LinearLayout chipRow = new LinearLayout(ctx);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            chipRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            LinearLayout.LayoutParams rLp = matchWrap();
            if (r > 0) rLp.topMargin = dp(ctx, 8);

            for (int col = 0; col < count; col++) {
                final int idx = offset + col;
                TextView chip = new TextView(ctx);
                chip.setText(labels[idx]);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
                chip.setTypeface(mediumTf);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setMinimumHeight(dp(ctx, 40));
                chip.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
                UiDesign.attachPressScale(chip);
                chip.setOnClickListener(v -> {
                    if (holder[0] != null && !holder[0].isInteractive()) return;
                    if (selectedIdxGetter.get() != idx) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    onSelected.set(idx);
                    sync.run();
                });
                chips[idx] = chip;

                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col > 0) cLp.setMarginStart(dp(ctx, 4));
                if (col + 1 < count) cLp.setMarginEnd(dp(ctx, 4));
                chipRow.addView(chip, cLp);
            }
            offset += count;
            grid.addView(chipRow, rLp);
        }

        ChipGridRow handle = new ChipGridRow(box, chips, sync);
        holder[0] = handle;
        sync.run();
        box.addView(grid, gridLp);
        card.addView(box, matchWrap());
        return handle;
    }

    /**
     * Adds a standardized labeled slider row backed by {@link UiValuePickerRow}, providing a live
     * tappable value pill, {@code - / +} precision stepper buttons, inline numeric entry, and a
     * smooth {@link UiDesign.UiSliderView}.
     */
    public static SliderRow addSliderRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String title,
            String desc,
            int min,
            int max,
            int step,
            int initialValue,
            IntFormatter formatter,
            OnSliderChanged onChanged,
            boolean withDivider) {
        return addSliderRow(
                ctx, p, mediumTf, rtl, card, title, desc,
                min, max, step, initialValue, formatter,
                null, null, false, null, onChanged, withDivider);
    }

    /**
     * Adds a standardized labeled slider row with custom inline direct-input parsing/formatting
     * (for decimal ranges such as temperature or stop-indexed ranges such as max tokens).
     */
    public static SliderRow addSliderRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String title,
            String desc,
            int min,
            int max,
            int step,
            int initialValue,
            IntFormatter formatter,
            java.util.function.IntFunction<String> editTextFormatter,
            UiValuePickerRow.DirectInputParser directParser,
            boolean decimalKeyboard,
            String inputHint,
            OnSliderChanged onChanged,
            boolean withDivider) {
        final IntFormatter safeFmt = formatter != null ? formatter : String::valueOf;
        UiValuePickerRow.Spec.Builder specBuilder = UiValuePickerRow.Spec
                .builder(title, min, max, initialValue)
                .desc(desc)
                .step(step)
                .slider(true)
                .stepper(true)
                .directEdit(true)
                .decimalKeyboard(decimalKeyboard)
                .inputHint(inputHint)
                .formatter(safeFmt::format)
                .onChanged((value, fromUser, finished) -> {
                    if (onChanged != null) {
                        onChanged.onChange(value, fromUser, finished);
                    }
                });
        if (editTextFormatter != null) {
            specBuilder.editTextFormatter(editTextFormatter);
        }
        if (directParser != null) {
            specBuilder.directParser(directParser);
        }
        UiValuePickerRow.Handle handle = UiValuePickerRow.addTo(
                ctx, p, mediumTf, rtl, card, specBuilder.build(), withDivider);
        return new SliderRow(handle);
    }

    /**
     * Adds a unified {@link UiValuePickerRow} (precision {@code - [value] +} stepper with inline
     * direct edit, optional 1-tap presets, and optional slider) to {@code card}.
     */
    public static UiValuePickerRow.Handle addValuePickerRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            UiValuePickerRow.Spec spec,
            boolean withDivider) {
        return UiValuePickerRow.addTo(ctx, p, mediumTf, rtl, card, spec, withDivider);
    }

    /**
     * Adds a single-line clickable action row inside {@code card}.
     */
    public static TextView addActionRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            String label,
            int textColor,
            boolean withDivider,
            Runnable onClick) {
        if (withDivider) {
            card.addView(createDivider(ctx, p));
        }
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tv.setTypeface(mediumTf);
        tv.setGravity(Gravity.CENTER_VERTICAL | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        tv.setMinimumHeight(dp(ctx, 44));
        tv.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        tv.setBackground(UiDesign.createRowRipple(p.ripple));
        tv.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        card.addView(tv, matchWrap());
        return tv;
    }

    /**
     * Adds a standardized tappable row with title, optional subtitle, trailing accent-tinted value
     * pill, and chevron icon to {@code card}. Returns the value pill {@link TextView} so callers
     * can update its label in-place after edits.
     */
    public static TextView addValueRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface titleTf,
            boolean rtl,
            LinearLayout card,
            String title,
            String desc,
            String value,
            Runnable onClick,
            boolean withDivider) {
        if (withDivider) {
            card.addView(createDivider(ctx, p));
        }

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 50));
        row.setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onClick != null) onClick.run();
        });

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        if (titleTf != null) {
            titleTv.setTypeface(titleTf);
        }
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        if (desc != null && !desc.isEmpty()) {
            TextView descTv = new TextView(ctx);
            descTv.setText(desc);
            descTv.setTextColor(p.textSecondary);
            descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            descTv.setLineSpacing(dp(ctx, 1.5f), 1f);
            descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams dlp = matchWrap();
            dlp.topMargin = dp(ctx, 2);
            textCol.addView(descTv, dlp);
        }

        TextView valueTv = new TextView(ctx);
        valueTv.setText(value != null ? value : "");
        valueTv.setTextColor(p.tokens.accentText);
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        valueTv.setTypeface(AndroidHelpers.mediumTypeface());
        valueTv.setSingleLine(true);
        valueTv.setEllipsize(TextUtils.TruncateAt.END);
        valueTv.setMaxWidth(dp(ctx, 135));
        valueTv.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(dp(ctx, 10));
        pillBg.setColor(p.accentSoft);
        valueTv.setBackground(pillBg);

        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(UiVectorIcons.chevronRight(p.textMuted, rtl));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(ctx, 14), dp(ctx, 14));

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams valLp = wrapWrap();
        if (rtl) {
            chevLp.rightMargin = dp(ctx, 6);
            valLp.rightMargin = dp(ctx, 12);
            row.addView(chev, chevLp);
            row.addView(valueTv, valLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(ctx, 12);
            valLp.rightMargin = dp(ctx, 6);
            row.addView(textCol, textLp);
            row.addView(valueTv, valLp);
            row.addView(chev, chevLp);
        }

        card.addView(row, matchWrap());
        return valueTv;
    }

    /**
     * Creates a tactile pill button with consistent corner radius, ripple overlay, and press-scale.
     */
    public static TextView createActionButton(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String text, int style) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setMaxLines(2);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(dp(ctx, 42));
        btn.setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10));

        float radius = dp(ctx, p.usesFloatingChrome ? 12f : 10f);
        if (style == BUTTON_PRIMARY) {
            int onAccent = p.tokens.onAccentText;
            btn.setTextColor(onAccent);
            btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, radius));
            btn.setForeground(UiDesign.createPillRippleOverlay(ContrastGuard.withAlpha(onAccent, 46), radius));
        } else if (style == BUTTON_DANGER) {
            int danger = p.tokens.dangerRed;
            btn.setTextColor(danger);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radius);
            bg.setColor(ContrastGuard.withAlpha(danger, p.light ? 24 : 36));
            btn.setBackground(bg);
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        } else if (style == BUTTON_WARNING) {
            btn.setTextColor(p.restartBadgeText);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radius);
            bg.setColor(p.restartBadgeBg);
            bg.setStroke(Math.max(1, dp(ctx, 1f)), p.restartBadgeBorder);
            btn.setBackground(bg);
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        } else if (style == BUTTON_ACCENT_SOFT) {
            btn.setTextColor(p.tokens.accentText);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radius);
            bg.setColor(p.accentSoft);
            btn.setBackground(bg);
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        } else {
            btn.setTextColor(p.textPrimary);
            btn.setBackground(UiDesign.createPillDrawable(p, radius));
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        }
        UiDesign.attachPressScale(btn);
        return btn;
    }

    /**
     * Creates a consistently styled single-line pill {@link EditText} for bottom sheets.
     */
    public static EditText createInput(Context ctx, UiDesign.Palette p, boolean rtl, String hint) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setTextColor(p.textPrimary);
        et.setHintTextColor(p.textSecondary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setPadding(dp(ctx, 12), dp(ctx, 9), dp(ctx, 12), dp(ctx, 9));
        et.setBackground(UiDesign.createPillDrawable(p, dp(ctx, p.usesFloatingChrome ? 12f : 10f)));
        return et;
    }

    /**
     * Creates a selectable pill chip matching the sheet palette and 40dp touch-target height.
     */
    public static TextView createSelectChip(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String text, boolean selected) {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(dp(ctx, 40));
        chip.setMinimumWidth(dp(ctx, 40));
        chip.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        styleSelectChip(ctx, p, mediumTf, chip, selected);
        UiDesign.attachPressScale(chip);
        return chip;
    }

    /**
     * Creates a compact selectable pill chip (32dp height) for horizontal filter/control bars.
     */
    public static TextView createCompactChip(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, String text, boolean selected) {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(dp(ctx, 32));
        chip.setPadding(dp(ctx, 11), dp(ctx, 5), dp(ctx, 11), dp(ctx, 5));
        styleSelectChip(ctx, p, mediumTf, chip, selected);
        UiDesign.attachPressScale(chip);
        return chip;
    }

    public static void styleSelectChip(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, TextView chip, boolean selected) {
        if (chip == null) return;
        float r = dp(ctx, 16);
        chip.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        if (selected) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(r);
            bg.setColor(p.accentSoft);
            bg.setStroke(Math.max(1, dp(ctx, 1.25f)),
                    ContrastGuard.withAlpha(p.accentBlue, p.light ? 148 : 196));
            chip.setTextColor(p.tokens.accentText);
            chip.setBackground(bg);
            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        } else {
            chip.setTextColor(p.textPrimary);
            chip.setBackground(UiDesign.createPillDrawable(p, r));
            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        }
    }
}
