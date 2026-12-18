package com.magiii.televipnext.design.uikit;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Self-contained modal dialog that renders without relying on Telegram's ActionBar.AlertDialog
 * while syncing its palette with {@link Theme}.
 */
public final class UiDialog {

    private UiDialog() {}

    public static EditText createEditText(Context ctx, String hint, int inputType) {
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        boolean rtl = Translator.isRtl();

        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setTextColor(p.textPrimary);
        et.setHintTextColor(p.textSecondary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        et.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setPadding(AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 12));
        et.setBackground(UiDesign.createPillDrawable(p, AndroidHelpers.dp(ctx, p.usesFloatingChrome ? 14f : 10f)));
        return et;
    }

    public static EditText createMultilineEditText(Context ctx, String hint, int minLines, boolean monospace) {
        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        boolean rtl = Translator.isRtl();

        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setMinLines(Math.max(2, minLines));
        et.setMaxLines(Math.max(minLines + 4, 10));
        et.setTextColor(p.textPrimary);
        et.setHintTextColor(p.textSecondary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, monospace ? 12.5f : 14.5f);
        if (monospace) {
            et.setTypeface(Typeface.MONOSPACE);
        }
        et.setGravity(Gravity.TOP | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        et.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        et.setPadding(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 10));
        et.setBackground(UiDesign.createPillDrawable(p, AndroidHelpers.dp(ctx, p.usesFloatingChrome ? 14f : 10f)));
        return et;
    }

    public static final class Builder {
        private final Context context;
        private UiDesign.Palette paletteOverride;
        private boolean showBrandEmblem = false;
        private CharSequence title;
        private CharSequence message;
        private View customView;
        private boolean customViewScrollable = false;
        private CharSequence positiveText;
        private Runnable positiveAction;
        private boolean positiveDestructive = false;
        private CharSequence negativeText;
        private Runnable negativeAction;
        private CharSequence neutralText;
        private Runnable neutralAction;
        private boolean cancelable = true;

        public Builder(Context context) {
            this.context = context;
        }

        public Builder setPalette(UiDesign.Palette palette) {
            this.paletteOverride = palette;
            return this;
        }

        public Builder setShowBrandEmblem(boolean showBrandEmblem) {
            this.showBrandEmblem = showBrandEmblem;
            return this;
        }

        public Builder setTitle(CharSequence title) {
            this.title = title;
            return this;
        }

        public Builder setMessage(CharSequence message) {
            this.message = message;
            return this;
        }

        public Builder setView(View customView) {
            this.customView = customView;
            this.customViewScrollable = false;
            return this;
        }

        public Builder setScrollableView(View scrollableView) {
            this.customView = scrollableView;
            this.customViewScrollable = true;
            return this;
        }

        public Builder setPositiveButton(CharSequence text, Runnable onClick) {
            this.positiveText = text;
            this.positiveAction = onClick;
            return this;
        }

        public Builder setPositiveDestructive(boolean destructive) {
            this.positiveDestructive = destructive;
            return this;
        }

        public Builder setNegativeButton(CharSequence text, Runnable onClick) {
            this.negativeText = text;
            this.negativeAction = onClick;
            return this;
        }

        public Builder setNeutralButton(CharSequence text, Runnable onClick) {
            this.neutralText = text;
            this.neutralAction = onClick;
            return this;
        }

        public Builder setCancelable(boolean cancelable) {
            this.cancelable = cancelable;
            return this;
        }

        public Dialog show() {
            Activity activity = AndroidHelpers.resolveActivityOrCurrent(context);
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;

            try {
                boolean rtl = Translator.isRtl();
                UiDesign.Palette p = paletteOverride != null
                        ? paletteOverride
                        : UiDesign.Palette.of(Theme.isLight());
                Typeface mediumTf = AndroidHelpers.mediumTypeface();

                boolean hasInput = customView != null && !customViewScrollable;
                Dialog dialog = createBaseDialog(activity, hasInput);
                dialog.setCancelable(cancelable);
                dialog.setCanceledOnTouchOutside(cancelable);

                FrameLayout scrim = createScrim(activity, cancelable, dialog);
                scrim.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                LinearLayout card = createCardContainer(activity, p);
                card.setPadding(AndroidHelpers.dp(activity, 20), AndroidHelpers.dp(activity, 20), AndroidHelpers.dp(activity, 20), AndroidHelpers.dp(activity, 18));

                if (showBrandEmblem) {
                    ImageView emblem = new ImageView(activity);
                    emblem.setImageDrawable(UiDesign.brandEmblemDrawable(p, AndroidHelpers.dp(activity, 13)));
                    emblem.setElevation(AndroidHelpers.dp(activity, 4));
                    LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 44), AndroidHelpers.dp(activity, 44));
                    emLp.gravity = Gravity.CENTER_HORIZONTAL;
                    emLp.bottomMargin = AndroidHelpers.dp(activity, 12);
                    card.addView(emblem, emLp);
                }

                if (!TextUtils.isEmpty(title)) {
                    TextView titleTv = new TextView(activity);
                    titleTv.setText(title);
                    titleTv.setTextColor(p.textPrimary);
                    titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                    titleTv.setTypeface(mediumTf);
                    titleTv.setGravity(showBrandEmblem ? Gravity.CENTER_HORIZONTAL : (rtl ? Gravity.RIGHT : Gravity.LEFT));
                    titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tLp.bottomMargin = (!TextUtils.isEmpty(message) || customView != null) ? AndroidHelpers.dp(activity, 10) : AndroidHelpers.dp(activity, 16);
                    card.addView(titleTv, tLp);
                }

                if (!TextUtils.isEmpty(message)) {
                    ScrollView msgScroll = new ScrollView(activity);
                    msgScroll.setVerticalScrollBarEnabled(false);
                    msgScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

                    TextView msgTv = new TextView(activity);
                    msgTv.setText(message);
                    msgTv.setTextColor(p.textSecondary);
                    msgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                    msgTv.setLineSpacing(AndroidHelpers.dp(activity, 3), 1.0f);
                    msgTv.setGravity(showBrandEmblem ? Gravity.CENTER_HORIZONTAL : (rtl ? Gravity.RIGHT : Gravity.LEFT));
                    msgTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    msgScroll.addView(msgTv, new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    LinearLayout.LayoutParams mLp = (customView != null && customViewScrollable)
                            ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                            : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
                    mLp.bottomMargin = AndroidHelpers.dp(activity, (customView != null && customViewScrollable) ? 12 : 16);
                    card.addView(msgScroll, mLp);
                }

                if (customView != null) {
                    if (customView.getParent() instanceof ViewGroup) {
                        ((ViewGroup) customView.getParent()).removeView(customView);
                    }
                    FrameLayout customHolder = new FrameLayout(activity);
                    View attachedCustom = customView;
                    boolean alreadyScrollable = isOrContainsScrollable(customView);
                    if (customViewScrollable && !alreadyScrollable) {
                        ScrollView sv = new ScrollView(activity);
                        sv.setVerticalScrollBarEnabled(false);
                        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
                        sv.addView(customView, new ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                        attachedCustom = sv;
                    }
                    customHolder.addView(attachedCustom, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    LinearLayout.LayoutParams cLp = customViewScrollable
                            ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                            : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cLp.bottomMargin = AndroidHelpers.dp(activity, 16);
                    card.addView(customHolder, cLp);
                }

                boolean hasPos = !TextUtils.isEmpty(positiveText);
                boolean hasNeg = !TextUtils.isEmpty(negativeText);
                if (hasPos || hasNeg) {
                    LinearLayout btnRow = new LinearLayout(activity);
                    btnRow.setOrientation(LinearLayout.HORIZONTAL);
                    btnRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    btnRow.setGravity(Gravity.CENTER_VERTICAL);

                    if (hasPos && hasNeg) {
                        TextView posBtn = createActionPill(activity, p, mediumTf, positiveText, true, positiveDestructive, AndroidHelpers.dp(activity, 42));
                        posBtn.setOnClickListener(v -> {
                            dialog.dismiss();
                            if (positiveAction != null) positiveAction.run();
                        });

                        TextView negBtn = createActionPill(activity, p, mediumTf, negativeText, false, false, AndroidHelpers.dp(activity, 42));
                        negBtn.setOnClickListener(v -> {
                            dialog.dismiss();
                            if (negativeAction != null) negativeAction.run();
                        });

                        LinearLayout.LayoutParams firstLp = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f);
                        firstLp.rightMargin = AndroidHelpers.dp(activity, 10);
                        LinearLayout.LayoutParams secondLp = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f);

                        if (rtl) {
                            btnRow.addView(posBtn, firstLp);
                            btnRow.addView(negBtn, secondLp);
                        } else {
                            btnRow.addView(negBtn, firstLp);
                            btnRow.addView(posBtn, secondLp);
                        }
                    } else if (hasPos) {
                        TextView posBtn = createActionPill(activity, p, mediumTf, positiveText, true, positiveDestructive, AndroidHelpers.dp(activity, 42));
                        posBtn.setOnClickListener(v -> {
                            dialog.dismiss();
                            if (positiveAction != null) positiveAction.run();
                        });
                        btnRow.addView(posBtn, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42)));
                    } else {
                        TextView negBtn = createActionPill(activity, p, mediumTf, negativeText, false, false, AndroidHelpers.dp(activity, 42));
                        negBtn.setOnClickListener(v -> {
                            dialog.dismiss();
                            if (negativeAction != null) negativeAction.run();
                        });
                        btnRow.addView(negBtn, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42)));
                    }

                    card.addView(btnRow, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }

                if (!TextUtils.isEmpty(neutralText)) {
                    TextView neutralBtn = new TextView(activity);
                    neutralBtn.setText(neutralText);
                    neutralBtn.setTextColor(p.textSecondary);
                    neutralBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    neutralBtn.setTypeface(mediumTf);
                    neutralBtn.setGravity(Gravity.CENTER);
                    neutralBtn.setSingleLine(true);
                    neutralBtn.setEllipsize(TextUtils.TruncateAt.END);
                    neutralBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 12)));
                    UiDesign.attachPressScale(neutralBtn);
                    neutralBtn.setOnClickListener(v -> {
                        dialog.dismiss();
                        if (neutralAction != null) neutralAction.run();
                    });
                    LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 40));
                    nLp.topMargin = AndroidHelpers.dp(activity, 8);
                    card.addView(neutralBtn, nLp);
                }

                attachAndShow(dialog, scrim, card, p.light, hasInput, customView instanceof EditText ? customView : null);
                return dialog;
            } catch (Throwable t) {
                Logger.e(t);
                return null;
            }
        }
    }

    private static Dialog createBaseDialog(Activity activity, boolean forInput) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window win = dialog.getWindow();
        if (win != null && forInput) {
            win.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        return dialog;
    }

    private static FrameLayout createScrim(Activity activity, boolean cancelable, Dialog dialog) {
        FrameLayout scrim = new FrameLayout(activity);
        scrim.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.setBackgroundColor(Color.TRANSPARENT);
        if (cancelable) {
            scrim.setOnClickListener(v -> dialog.dismiss());
        }
        return scrim;
    }

    private static LinearLayout createCardContainer(Activity activity, UiDesign.Palette p) {
        LinearLayout card = new LinearLayout(activity) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int screenW = getResources().getDisplayMetrics().widthPixels;
                int screenH = getResources().getDisplayMetrics().heightPixels;
                int cardW = Math.min(screenW - AndroidHelpers.dp(getContext(), 40), AndroidHelpers.dp(getContext(), 360));
                int maxCardH = Math.round(screenH * 0.78f);
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                int capped = (mode == MeasureSpec.UNSPECIFIED) ? maxCardH : Math.min(size, maxCardH);
                super.onMeasure(
                        MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(capped, MeasureSpec.AT_MOST));
            }
        };
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setBackground(UiDesign.createDialogDrawable(p, AndroidHelpers.dp(activity, p.dialogRadiusDp)));
        card.setClipToOutline(true);
        card.setElevation(AndroidHelpers.dp(activity, 8));
        return card;
    }

    private static void attachAndShow(
            Dialog dialog, FrameLayout scrim, LinearLayout card, boolean light, boolean forInput, View focusTarget) {
        if (forInput) {
            scrim.setOnApplyWindowInsetsListener((v, insets) -> {
                int navBottom = UiDesign.resolveSystemBarBottomInset(insets, 0);
                int imeBottom = UiDesign.resolveImeBottomInset(v.getContext(), insets, navBottom);
                v.setPadding(0, 0, 0, imeBottom);
                return insets;
            });
        }
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        scrim.addView(card, cardLp);

        dialog.setContentView(scrim);
        UiDesign.configureEdgeToEdgeSheetDialog(dialog, light);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setDimAmount(light ? 0.36f : 0.62f);
        }

        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        card.setAlpha(0f);
        dialog.show();
        UiDesign.applySheetSystemBarAppearance(dialog, light);
        card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();

        if (focusTarget != null) {
            focusTarget.requestFocus();
            focusTarget.post(() -> {
                InputMethodManager imm = (InputMethodManager) dialog.getContext()
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(focusTarget, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private static TextView createActionPill(
            Context ctx, UiDesign.Palette p, Typeface mediumTf, CharSequence label, boolean primary, boolean destructive, int heightPx) {
        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(AndroidHelpers.dp(ctx, 12), 0, AndroidHelpers.dp(ctx, 12), 0);
        btn.setMinHeight(heightPx);

        float pillRadius = AndroidHelpers.dp(ctx, p.usesFloatingChrome ? 14f : 10f);
        if (primary && destructive) {
            int dangerBg = p.tokens.dangerRed;
            int onDanger = ContrastGuard.bestOnColor(dangerBg);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(pillRadius);
            bg.setColor(dangerBg);
            btn.setBackground(bg);
            btn.setForeground(UiDesign.createPillRippleOverlay(ContrastGuard.withAlpha(onDanger, 46), pillRadius));
            btn.setTextColor(onDanger);
        } else if (primary) {
            int onAccent = p.tokens.onAccentText;
            btn.setBackground(UiDesign.createPrimaryButtonDrawable(p, pillRadius));
            btn.setForeground(UiDesign.createPillRippleOverlay(ContrastGuard.withAlpha(onAccent, 46), pillRadius));
            btn.setTextColor(onAccent);
        } else {
            btn.setBackground(UiDesign.createPillDrawable(p, pillRadius));
            btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, pillRadius));
            btn.setTextColor(p.textPrimary);
        }
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private static boolean isOrContainsScrollable(View view) {
        if (view == null) return false;
        if ((view instanceof ScrollView)
                || (view instanceof android.widget.AbsListView)
                || view.getClass().getName().toLowerCase().contains("recycler")) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (isOrContainsScrollable(vg.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

}
