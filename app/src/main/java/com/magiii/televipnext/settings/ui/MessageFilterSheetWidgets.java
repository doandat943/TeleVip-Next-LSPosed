package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.PresetPack;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;

import java.util.Locale;

/**
 * Reusable row builders, chip stylers, input helpers, and clipboard utilities
 * shared by {@link MessageFilterSheet}, {@link MessageFilterOptionsTab},
 * {@link MessageFilterRuleEditorPage}, and {@link FilterScopePicker}.
 */
final class MessageFilterSheetWidgets {

    @FunctionalInterface
    interface BoolGetter {
        boolean get(State s);
    }

    @FunctionalInterface
    interface BoolSetter {
        void set(State s, boolean value);
    }

    private MessageFilterSheetWidgets() {}

    static void applyMasterEnabledState(View container, boolean enabled) {
        if (container == null) return;
        container.setAlpha(enabled ? 1f : 0.45f);
        setSubtreeEnabled(container, enabled);
    }

    private static void setSubtreeEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                setSubtreeEnabled(vg.getChildAt(i), enabled);
            }
        }
    }

    static View buildQuickShadowBanRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            long peerId,
            String username,
            String displayName,
            boolean isForwardSource,
            TextView toastView,
            Handler mainHandler,
            Runnable[] hideToastHolder,
            Runnable onChanged) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 52));
        row.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView subTv = new TextView(activity);
        subTv.setText(displayName + (username != null ? " (@" + username + ")" : ""));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);
        textCol.addView(subTv);

        TextView badgeTv = new TextView(activity);
        badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        badgeTv.setTypeface(mediumTf);
        badgeTv.setSingleLine(true);
        badgeTv.setEllipsize(TextUtils.TruncateAt.END);
        badgeTv.setPadding(
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 5));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(UiSheetComponents.dp(activity, 11));
        badgeTv.setBackground(badgeBg);

        final int dangerBg = ContrastGuard.withAlpha(p.tokens.dangerRed, p.light ? 26 : 38);
        final int dangerBadgeFg = ContrastGuard.ensureContrast(
                p.tokens.dangerRed,
                ContrastGuard.compositeOver(dangerBg, p.cardFillTop),
                ContrastGuard.MIN_TEXT_CONTRAST);
        final int accentBadgeFg = ContrastGuard.ensureContrast(
                p.tokens.accentText,
                ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                ContrastGuard.MIN_TEXT_CONTRAST);

        Runnable syncBanUi = () -> {
            State st = MessageFilterConfig.getState();
            boolean banned = st.isShadowBanned(peerId);
            if (isForwardSource) {
                titleTv.setText(Translator.get(banned ? Keys.FilterUnbanForward : Keys.FilterShadowBanForward));
            } else {
                titleTv.setText(Translator.get(banned ? Keys.FilterUnbanSender : Keys.FilterShadowBanSender));
            }
            titleTv.setTextColor(banned ? p.textPrimary : p.tokens.dangerRed);
            badgeTv.setText(banned ? Translator.get(Keys.FilterReasonShadowBan) : Translator.get(Keys.FilterShadowBanAdd));
            badgeTv.setTextColor(banned ? accentBadgeFg : dangerBadgeFg);
            badgeBg.setColor(banned ? p.accentSoft : dangerBg);
        };
        syncBanUi.run();

        row.setOnClickListener(v -> {
            State st = MessageFilterConfig.getState();
            if (st.isShadowBanned(peerId)) {
                MessageFilterConfig.removeShadowBan(peerId);
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                        Translator.get(Keys.FilterShadowBanRemoved));
            } else {
                if (!MessageFilterConfig.isEnabled()) {
                    MessageFilterConfig.setEnabled(true);
                    MessageFilterHooks.init();
                }
                MessageFilterConfig.addShadowBan(peerId, username, displayName);
                UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                        Translator.get(Keys.FilterShadowBanAdded));
            }
            syncBanUi.run();
            if (onChanged != null) onChanged.run();
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
        row.addView(textCol, tLp);
        row.addView(badgeTv, UiSheetComponents.wrapWrap());
        return row;
    }

    static View buildRuleRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int errorColor,
            int warnColor,
            int successColor,
            FilterRule rule,
            long contextDialogId,
            String contextChatTitle,
            boolean allowPerChatMute,
            Runnable onEdit,
            Runnable onHardChanged,
            Runnable onSwitchToggled) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 56));
        row.setPaddingRelative(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, allowPerChatMute ? 14 : 6),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onEdit.run());

        final boolean[] ruleEnabledState = {rule.enabled};
        final boolean[] mutedInChatState = {allowPerChatMute && rule.excludesChat(contextDialogId)};

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setText(rule.getDisplayLabel());
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(subTv);

        final int blkCount = MessageFilterConfig.parseKeywordTokens(rule.getEffectiveBlockPattern()).size();
        final int whtCount = MessageFilterConfig.parseKeywordTokens(rule.getEffectiveWhitelistPattern()).size();
        final int effTypeMask = rule.getEffectiveTypeMask();
        final String scopeSum = FilterScopePicker.formatScopeSummary(rule);

        Runnable syncRowVisuals = () -> {
            boolean dimmed = !ruleEnabledState[0] || mutedInChatState[0];
            titleTv.setTextColor(dimmed ? p.textMuted : p.textPrimary);
            int mutedMetaColor = dimmed ? p.textMuted : p.textSecondary;

            SpannableStringBuilder meta = new SpannableStringBuilder();
            if (blkCount > 0) {
                appendColoredSegment(meta,
                        String.format(Locale.getDefault(), Translator.get(Keys.FilterRuleBlockCount), blkCount),
                        dimmed ? p.textMuted : errorColor, mutedMetaColor);
            }
            if (whtCount > 0) {
                appendColoredSegment(meta,
                        String.format(Locale.getDefault(), Translator.get(Keys.FilterRuleWhitelistCount), whtCount),
                        dimmed ? p.textMuted : successColor, mutedMetaColor);
            }
            if (effTypeMask != MessageFilterConfig.TYPE_MASK_ANY) {
                appendColoredSegment(meta, formatTypeMaskShort(effTypeMask), mutedMetaColor, mutedMetaColor);
            }
            if (rule.caseSensitive) {
                appendColoredSegment(meta, Translator.get(Keys.FilterModeCase), mutedMetaColor, mutedMetaColor);
            }
            if (!scopeSum.isEmpty()) {
                appendColoredSegment(meta, scopeSum, mutedMetaColor, mutedMetaColor);
            }
            if (mutedInChatState[0]) {
                appendColoredSegment(meta, Translator.get(Keys.FilterExcludedInChat), warnColor, mutedMetaColor);
            }
            if (meta.length() > 0) {
                subTv.setText(meta);
                subTv.setTextColor(mutedMetaColor);
                subTv.setVisibility(View.VISIBLE);
            } else {
                subTv.setVisibility(View.GONE);
            }
        };
        syncRowVisuals.run();

        boolean initialSwitchChecked = allowPerChatMute
                ? (ruleEnabledState[0] && !mutedInChatState[0])
                : ruleEnabledState[0];
        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, initialSwitchChecked, p);
        sw.setOnClickListener(v -> {
            boolean nextChecked;
            if (allowPerChatMute) {
                if (!ruleEnabledState[0]) {
                    ruleEnabledState[0] = true;
                    mutedInChatState[0] = false;
                    MessageFilterConfig.setRuleEnabled(rule.id, true);
                    MessageFilterConfig.setRuleExcludedInChat(rule.id, contextDialogId, contextChatTitle, false);
                } else {
                    mutedInChatState[0] = !mutedInChatState[0];
                    MessageFilterConfig.setRuleExcludedInChat(
                            rule.id, contextDialogId, contextChatTitle, mutedInChatState[0]);
                }
                nextChecked = ruleEnabledState[0] && !mutedInChatState[0];
            } else {
                ruleEnabledState[0] = !ruleEnabledState[0];
                MessageFilterConfig.setRuleEnabled(rule.id, ruleEnabledState[0]);
                nextChecked = ruleEnabledState[0];
            }
            sw.setChecked(nextChecked, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            syncRowVisuals.run();
            onSwitchToggled.run();
        });

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
        row.addView(textCol, tLp);
        row.addView(sw, swLp);

        if (!allowPerChatMute) {
            swLp.setMarginEnd(UiSheetComponents.dp(activity, 12));
            ImageView delBtn = new ImageView(activity);
            delBtn.setImageDrawable(UiDesign.UiIcons.closeIcon(p.textSecondary));
            delBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int iconPad = UiSheetComponents.dp(activity, 11);
            delBtn.setPadding(iconPad, iconPad, iconPad, iconPad);
            delBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 20)));
            delBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.FilterDeleteRule))
                    .setMessage(rule.getDisplayLabel())
                    .setPositiveButton(Translator.get(Keys.FilterDeleteRule), () -> {
                        MessageFilterConfig.removeRule(rule.id);
                        onHardChanged.run();
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show());
            LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
            row.addView(delBtn, delLp);
        }
        return row;
    }

    static View buildRemovableItemRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            String title,
            String subtitle,
            Runnable onRemove) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 50));
        row.setPaddingRelative(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 6),
                UiSheetComponents.dp(activity, 8));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setSingleLine(true);
        tTv.setEllipsize(TextUtils.TruncateAt.END);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(tTv);

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sTv = new TextView(activity);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setSingleLine(true);
            sTv.setEllipsize(TextUtils.TruncateAt.END);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            col.addView(sTv);
        }

        ImageView remBtn = new ImageView(activity);
        remBtn.setImageDrawable(UiDesign.UiIcons.closeIcon(p.textSecondary));
        remBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconPad = UiSheetComponents.dp(activity, 11);
        remBtn.setPadding(iconPad, iconPad, iconPad, iconPad);
        remBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 20)));
        remBtn.setOnClickListener(v -> onRemove.run());

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
        row.addView(col, cLp);
        row.addView(remBtn, bLp);
        return row;
    }

    static UiDesign.PillSwitchView addStateToggleRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            LinearLayout card,
            String title,
            String subtitle,
            BoolGetter getter,
            BoolSetter setter,
            Runnable onChanged,
            boolean withDivider) {
        return UiSheetComponents.addToggleRow(
                activity, p, null, rtl, card, title, subtitle,
                () -> getter.get(MessageFilterConfig.getState()),
                next -> {
                    State s = MessageFilterConfig.getMutableCopy();
                    setter.set(s, next);
                    MessageFilterConfig.saveState(s);
                },
                onChanged,
                withDivider);
    }

    static TextView makeFieldLabel(Context ctx, UiDesign.Palette p, Typeface tf, boolean rtl, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(tf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    static TextView makeFieldHint(Context ctx, UiDesign.Palette p, boolean rtl, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.textMuted);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setLineSpacing(UiSheetComponents.dp(ctx, 1.5f), 1f);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }

    static EditText buildInputField(Context ctx, UiDesign.Palette p, boolean rtl, String hint) {
        EditText et = new EditText(ctx);
        et.setBackground(null);
        et.setHint(hint);
        et.setTextColor(p.textPrimary);
        et.setHintTextColor(p.textMuted);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setPadding(
                UiSheetComponents.dp(ctx, 2),
                UiSheetComponents.dp(ctx, 8),
                UiSheetComponents.dp(ctx, 2),
                UiSheetComponents.dp(ctx, 8));
        return et;
    }

    static LinearLayout wrapInputWithClear(Context ctx, UiDesign.Palette p, boolean rtl, EditText et) {
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(UiSheetComponents.dp(ctx, 44));
        pill.setPaddingRelative(
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 2),
                UiSheetComponents.dp(ctx, 4),
                UiSheetComponents.dp(ctx, 2));
        pill.setBackground(UiDesign.createInsetSurfaceDrawable(
                p, UiSheetComponents.dp(ctx, p.usesFloatingChrome ? 14f : 10f)));

        ImageView clear = new ImageView(ctx);
        clear.setImageDrawable(UiDesign.UiIcons.closeIcon(p.textSecondary));
        clear.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int clearPad = UiSheetComponents.dp(ctx, 12);
        clear.setPadding(clearPad, clearPad, clearPad, clearPad);
        clear.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 20)));
        clear.setVisibility(et.getText() != null && et.getText().length() > 0 ? View.VISIBLE : View.GONE);
        clear.setOnClickListener(v -> et.setText(""));
        et.addTextChangedListener(new SimpleTextWatcher(() ->
                clear.setVisibility(et.getText() != null && et.getText().length() > 0 ? View.VISIBLE : View.GONE)));

        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etLp.setMarginEnd(UiSheetComponents.dp(ctx, 4));
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(ctx, 40), UiSheetComponents.dp(ctx, 40));
        pill.addView(et, etLp);
        pill.addView(clear, clLp);
        return pill;
    }

    static TextView makeChip(Context ctx, UiDesign.Palette p, Typeface tf, String text) {
        TextView chip = new TextView(ctx);
        chip.setText(text);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chip.setTypeface(tf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinimumHeight(UiSheetComponents.dp(ctx, 40));
        chip.setPadding(
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 8),
                UiSheetComponents.dp(ctx, 12),
                UiSheetComponents.dp(ctx, 8));
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(ctx, 13)));
        chip.setClipToOutline(true);
        UiDesign.attachPressScale(chip);
        styleChip(ctx, p, chip, false);
        return chip;
    }

    static TextView makeActionPill(Context ctx, UiDesign.Palette p, Typeface tf, String text, boolean primary) {
        TextView tv = UiSheetComponents.createActionButton(
                ctx, p, tf, text, primary ? UiSheetComponents.BUTTON_PRIMARY : UiSheetComponents.BUTTON_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        if (primary) {
            tv.setTextColor(p.tokens.onAccentText);
        }
        return tv;
    }

    static void styleChip(Context ctx, UiDesign.Palette p, TextView chip, boolean selected) {
        float radius = UiSheetComponents.dp(ctx, 13);
        if (selected) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(radius);
            bg.setColor(p.accentSoft);
            bg.setStroke(
                    Math.max(1, UiSheetComponents.dp(ctx, 0.8f)),
                    ContrastGuard.withAlpha(p.accentBlue, 95));
            chip.setBackground(bg);
            int selFg = ContrastGuard.ensureContrast(
                    p.tokens.accentText,
                    ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                    ContrastGuard.MIN_TEXT_CONTRAST);
            chip.setTextColor(selFg);
        } else {
            chip.setBackground(UiDesign.createPillDrawable(p, radius));
            chip.setTextColor(p.textPrimary);
        }
    }

    static String templateDisplayLabel(PresetPack pack) {
        if (pack == null) return "";
        if (!TextUtils.isEmpty(pack.labelKey)) {
            String t = Translator.get(pack.labelKey);
            if (!TextUtils.isEmpty(t) && !pack.labelKey.equals(t)) return t;
        }
        return pack.label != null ? pack.label : "";
    }

    static void appendMeta(StringBuilder sb, String part) {
        if (TextUtils.isEmpty(part)) return;
        if (sb.length() > 0) sb.append(" \u00B7 ");
        sb.append(part);
    }

    static void appendColoredSegment(
            SpannableStringBuilder sb, String text, int textColor, int sepColor) {
        if (TextUtils.isEmpty(text)) return;
        if (sb.length() > 0) {
            int sepStart = sb.length();
            sb.append(" \u00B7 ");
            sb.setSpan(new ForegroundColorSpan(sepColor), sepStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new ForegroundColorSpan(textColor), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    static String formatTypeMaskShort(int typeMask) {
        int m = typeMask & MessageFilterConfig.TYPE_MASK_ALL_KNOWN;
        if (m == 0) return "";
        int[] bits = {
                MessageFilterConfig.TYPE_BIT_LINK,
                MessageFilterConfig.TYPE_BIT_BUTTON,
                MessageFilterConfig.TYPE_BIT_MEDIA,
                MessageFilterConfig.TYPE_BIT_FORWARDED,
                MessageFilterConfig.TYPE_BIT_STICKER,
                MessageFilterConfig.TYPE_BIT_BOT
        };
        String[] labels = {
                Translator.get(Keys.FilterTypeLink),
                Translator.get(Keys.FilterTypeButton),
                Translator.get(Keys.FilterTypeMedia),
                Translator.get(Keys.FilterTypeForwarded),
                Translator.get(Keys.FilterTypeSticker),
                Translator.get(Keys.FilterTypeBot)
        };
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (int i = 0; i < bits.length; i++) {
            if ((m & bits[i]) != 0) {
                if (count < 2) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(labels[i]);
                }
                count++;
            }
        }
        if (count > 2) {
            sb.append(" +").append(count - 2);
        }
        return sb.toString();
    }

    static String readClipboard(Context ctx) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence cs = clip.getItemAt(0).coerceToText(ctx);
            return cs != null ? cs.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void copyClipboard(Context ctx, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && text != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
            }
        } catch (Throwable ignored) {}
    }

    static void hideKeyboard(Context ctx, View v) {
        try {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    static LinearLayout.LayoutParams startMarginLp(Context ctx, float dpVal) {
        LinearLayout.LayoutParams lp = UiSheetComponents.wrapWrap();
        lp.setMarginStart(UiSheetComponents.dp(ctx, dpVal));
        return lp;
    }

    static final class SimpleTextWatcher implements TextWatcher {
        private final Runnable onAfter;

        SimpleTextWatcher(Runnable onAfter) {
            this.onAfter = onAfter;
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override public void afterTextChanged(Editable s) { onAfter.run(); }
    }
}
