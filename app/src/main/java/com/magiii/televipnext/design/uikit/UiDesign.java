package com.magiii.televipnext.design.uikit;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TouchDelegate;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialRenderer;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.core.utils.AndroidHelpers;

/**
 * Self-contained multi-style UI primitives, programmatic icons, segmented tab bar,
 * and iOS-inspired pill switch drawn directly on Canvas so it works cleanly inside any
 * hooked Telegram client Context without relying on module R.drawable resources.
 */
public final class UiDesign {

    private UiDesign() {}

    public static final class Palette {
        public final SurfaceMaterial style;
        public final ColorTokens tokens;
        public final boolean light;
        public final float cardRadiusDp;
        public final float dialogRadiusDp;
        public final float sheetTopRadiusDp;
        public final boolean usesFloatingChrome;
        public final boolean usesInsideSectionHeaders;
        public final boolean usesSolidBadges;

        public final int baseBg;

        public final int cardFillTop;
        public final int cardFillBottom;
        public final int cardBorderTop;
        public final int cardBorderBottom;
        public final int dialogFillTop;
        public final int dialogFillBottom;

        public final int pillFillTop;
        public final int pillFillBottom;
        public final int pillBorderTop;
        public final int pillBorderBottom;
        public final int tabThumbFill;
        public final int tabThumbBorder;

        public final int textPrimary;
        public final int textSecondary;
        public final int textMuted;
        public final int accentBlue;
        public final int accentSoft;
        public final int nativeChipBg;
        public final int nativeChipBorder;
        public final int nativeChipText;
        public final int nativeChipOnBg;
        public final int nativeChipOnBorder;
        public final int nativeChipOnText;
        public final int nativeChipConflictBg;
        public final int nativeChipConflictBorder;
        public final int nativeChipConflictText;
        public final int nativeChipOffBg;
        public final int nativeChipOffBorder;
        public final int nativeChipOffText;
        public final int nativeMutedPillBg;
        public final int restartBadgeBg;
        public final int restartBadgeBorder;
        public final int restartBadgeText;
        public final int divider;
        public final int ripple;

        public final int switchOnStart;
        public final int switchOnEnd;
        public final int switchOff;
        public final int switchDisabledTrack;
        public final int switchDisabledThumb;

        private Palette(ColorTokens t) {
            this.tokens = t;
            this.style = t.material;
            this.light = t.light;
            this.usesFloatingChrome = t.spec.usesFloatingChrome;
            this.usesInsideSectionHeaders = (t.material != SurfaceMaterial.CLEAN);
            this.usesSolidBadges = (t.material == SurfaceMaterial.FROSTED_GLASS);
            this.cardRadiusDp = t.spec.cardRadiusDp;
            this.dialogRadiusDp = t.spec.dialogRadiusDp;
            this.sheetTopRadiusDp = t.spec.dialogRadiusDp;

            this.baseBg = t.baseBg;

            this.cardFillTop = t.cardFillTop;
            this.cardFillBottom = t.cardFillBottom;
            this.cardBorderTop = t.cardBorderTop;
            this.cardBorderBottom = t.cardBorderBottom;
            this.dialogFillTop = t.dialogFillTop;
            this.dialogFillBottom = t.dialogFillBottom;

            this.pillFillTop = t.pillFillTop;
            this.pillFillBottom = t.pillFillBottom;
            this.pillBorderTop = t.pillBorderTop;
            this.pillBorderBottom = t.pillBorderBottom;
            this.tabThumbFill = t.tabThumbTop;
            this.tabThumbBorder = t.tabThumbBorderTop;

            this.textPrimary = t.textPrimary;
            this.textSecondary = t.textSecondary;
            this.textMuted = t.textTertiary;
            this.accentBlue = t.accentBlue;
            this.accentSoft = ContrastGuard.withAlpha(t.accentBlue, light ? 28 : 42);

            this.nativeChipBg = t.nativeChipBg;
            this.nativeChipBorder = t.nativeChipBorder;
            this.nativeChipText = t.nativeChipText;
            this.nativeChipOnBg = ContrastGuard.withAlpha(t.successGreen, light ? 24 : 34);
            this.nativeChipOnBorder = ContrastGuard.withAlpha(t.successGreen, light ? 64 : 78);
            this.nativeChipOnText = t.successGreen;
            this.nativeChipConflictBg = ContrastGuard.withAlpha(t.dangerRed, light ? 26 : 36);
            this.nativeChipConflictBorder = ContrastGuard.withAlpha(t.dangerRed, light ? 68 : 82);
            this.nativeChipConflictText = t.dangerRed;
            this.nativeChipOffBg = ContrastGuard.withAlpha(t.textSecondary, light ? 22 : 28);
            this.nativeChipOffBorder = ContrastGuard.withAlpha(t.textSecondary, light ? 44 : 50);
            this.nativeChipOffText = t.textSecondary;
            this.nativeMutedPillBg = t.pillFillTop;

            this.restartBadgeBg = t.restartBadgeBg;
            this.restartBadgeBorder = ContrastGuard.withAlpha(t.warningOrange, light ? 72 : 84);
            this.restartBadgeText = t.restartBadgeText;
            this.divider = t.divider;
            this.ripple = t.ripple;

            this.switchOnStart = t.switchTrackOnStart;
            this.switchOnEnd = t.switchTrackOnEnd;
            this.switchOff = t.switchTrackOff;
            this.switchDisabledTrack = ContrastGuard.withAlpha(t.switchTrackOff, light ? 28 : 32);
            this.switchDisabledThumb = ContrastGuard.withAlpha(t.switchThumb, light ? 225 : 150);
        }

        public static Palette of(boolean light) {
            return new Palette(PaletteEngine.resolve(light));
        }

        public static Palette of(boolean light, SurfaceMaterial material) {
            return new Palette(PaletteEngine.resolve(light, material));
        }

        public static Palette of(ColorTokens tokens) {
            return new Palette(tokens);
        }
    }

    public static Drawable createAuroraBackground(Palette p) {
        return MaterialRenderer.createBackdropDrawable(p.tokens);
    }

    public static Drawable createTopScrimDrawable(Palette p) {
        return MaterialRenderer.createTopScrimDrawable(p.tokens);
    }

    public static Drawable createCardDrawable(Palette p, float radiusPx) {
        return createSurfaceDrawable(
                p, p.cardFillTop, p.cardFillBottom, p.cardBorderTop, p.cardBorderBottom,
                radiusPx, 0.048f, 0.04f);
    }

    public static Drawable createDialogDrawable(Palette p, float radiusPx) {
        return createSurfaceDrawable(
                p, p.dialogFillTop, p.dialogFillBottom, p.tokens.dialogBorderTop, p.tokens.dialogBorderBottom,
                radiusPx, 0.048f, 0.04f);
    }

    public static Drawable createPillDrawable(Palette p, float radiusPx) {
        return createSurfaceDrawable(
                p, p.pillFillTop, p.pillFillBottom, p.pillBorderTop, p.pillBorderBottom,
                radiusPx, 0.055f, 0.05f);
    }

    private static Drawable createSurfaceDrawable(
            Palette p,
            int fillTop,
            int fillBottom,
            int borderTop,
            int borderBottom,
            float radiusPx,
            float specStrokeFactor,
            float flatStrokeFactor) {
        if (p.tokens.spec.specularRim) {
            return new MaterialRenderer.SpecularGlassDrawable(
                    fillTop, fillBottom, borderTop, borderBottom,
                    radiusPx, Math.max(1.5f, radiusPx * specStrokeFactor));
        }
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillTop);
        d.setCornerRadius(radiusPx);
        d.setStroke(Math.max(1, Math.min(2, Math.round(radiusPx * flatStrokeFactor))), borderTop);
        return d;
    }

    public static Drawable createPrimaryButtonDrawable(Palette p, float radiusPx) {
        final GradientDrawable d;
        if (p.switchOnStart != p.switchOnEnd) {
            d = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{p.switchOnStart, p.switchOnEnd});
        } else {
            d = new GradientDrawable();
            d.setColor(p.accentBlue);
        }
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static Drawable createFloatingToastDrawable(Context ctx, Palette p, float radiusPx) {
        float density = ctx != null ? ctx.getResources().getDisplayMetrics().density : 2.5f;
        return MaterialRenderer.createFloatingToastDrawable(p.tokens, radiusPx, density);
    }

    /**
     * Returns a WCAG-compliant text color for floating toast overlays styled with
     * {@link #createFloatingToastDrawable(Context, Palette, float)}.
     */
    public static int floatingToastTextColor(Palette p) {
        if (p == null || p.tokens == null) {
            return 0xFFF8FAFC;
        }
        return MaterialRenderer.resolveFloatingToastTextColor(p.tokens);
    }

    public static Drawable createInsetSurfaceDrawable(Palette p, float radiusPx) {
        if (!p.usesFloatingChrome) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(p.baseBg);
            d.setCornerRadius(radiusPx);
            d.setStroke(Math.max(1, Math.min(2, Math.round(radiusPx * 0.06f))), p.divider);
            return d;
        }
        return createPillDrawable(p, radiusPx);
    }

    public static Drawable createPillRippleOverlay(int rippleColor, float radiusPx) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    public static RippleDrawable createRowRipple(int rippleColor) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    public static int devBadgeTextColor(Palette p) {
        return (p != null && p.light) ? Color.rgb(180, 83, 9) : Color.rgb(251, 191, 36);
    }

    public static int devBadgeBgColor(Palette p) {
        return Color.argb((p != null && p.light) ? 34 : 44, 245, 158, 11);
    }

    /**
     * Attaches a subtle tactile press-scale spring animation to a pill or circle button.
     */
    public static void attachPressScale(View view) {
        view.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            }
            return false;
        });
    }

    /**
     * Creates a circular close button: borderless ripple in Clean mode,
     * specular floating glass pill in Liquid Glass / Neon Aurora modes.
     */
    public static ImageView createCloseCircleButton(Context context, Palette p, Runnable onClick) {
        return createHeaderCircleButton(context, p, UiVectorIcons.closeIcon(p.textSecondary), onClick);
    }

    /**
     * Creates a circular back button styled identically to {@link #createCloseCircleButton}.
     */
    public static ImageView createBackCircleButton(Context context, Palette p, Runnable onClick) {
        return createHeaderCircleButton(context, p, UiVectorIcons.backArrow(p.textSecondary), onClick);
    }

    public static void styleHeaderCircleButton(
            ImageView btn, Context context, Palette p, Drawable icon) {
        if (btn == null || p == null) return;
        btn.setImageDrawable(icon);
        btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = dp(context, p.usesFloatingChrome ? 11 : 10);
        btn.setPadding(pad, pad, pad, pad);
        float radius = dp(context, 20);
        if (p.usesFloatingChrome) {
            btn.setBackground(createPillDrawable(p, radius));
            btn.setForeground(createPillRippleOverlay(p.ripple, radius));
        } else {
            btn.setBackground(createPillRippleOverlay(p.ripple, radius));
            btn.setForeground(null);
        }
    }

    private static ImageView createHeaderCircleButton(
            Context context, Palette p, Drawable icon, Runnable onClick) {
        ImageView btn = new ImageView(context);
        styleHeaderCircleButton(btn, context, p, icon);
        attachPressScale(btn);
        if (onClick != null) {
            btn.setOnClickListener(v -> onClick.run());
        }
        return btn;
    }

    public static final class ValuePillBadge {
        public final LinearLayout root;
        public final TextView label;
        public final ImageView chevron;

        ValuePillBadge(LinearLayout root, TextView label, ImageView chevron) {
            this.root = root;
            this.label = label;
            this.chevron = chevron;
        }
    }

    /**
     * Compact accent pill with a rotating chevron indicator for inline-expandable rows.
     */
    public static ValuePillBadge createExpandableValuePill(
            Context context, Palette p, String text, boolean rtl) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(context, rtl ? 8 : 10), dp(context, 4), dp(context, rtl ? 10 : 8), dp(context, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.accentSoft);
        bg.setCornerRadius(dp(context, 10));
        box.setBackground(bg);

        int accentFg = p.tokens.accentText;
        TextView labelTv = new TextView(context);
        labelTv.setText(text);
        labelTv.setTextColor(accentFg);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        labelTv.setTypeface(AndroidHelpers.mediumTypeface());
        labelTv.setSingleLine(true);

        ImageView chevIv = new ImageView(context);
        chevIv.setImageDrawable(UiVectorIcons.chevronDown(accentFg));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(context, 13), dp(context, 13));

        if (rtl) {
            chevLp.rightMargin = dp(context, 4);
            box.addView(chevIv, chevLp);
            box.addView(labelTv);
        } else {
            chevLp.leftMargin = dp(context, 4);
            box.addView(labelTv);
            box.addView(chevIv, chevLp);
        }
        return new ValuePillBadge(box, labelTv, chevIv);
    }

    /**
     * Compact capsule count pill (e.g. "0/2 ⌄") placed inline beside an expandable switch title.
     */
    public static ValuePillBadge createCompactExpandableCountPill(
            Context context, Palette p, String text, boolean rtl) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int padStart = dp(context, 8);
        int padEnd = dp(context, 6);
        int padV = dp(context, 3);
        box.setPadding(rtl ? padEnd : padStart, padV, rtl ? padStart : padEnd, padV);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.accentSoft);
        bg.setCornerRadius(dp(context, 11));
        box.setBackground(bg);

        int accentFg = p.tokens.accentText;
        TextView labelTv = new TextView(context);
        labelTv.setText(text);
        labelTv.setTextColor(accentFg);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        labelTv.setTypeface(AndroidHelpers.mediumTypeface());
        labelTv.setSingleLine(true);
        labelTv.setIncludeFontPadding(false);

        ImageView chevIv = new ImageView(context);
        chevIv.setImageDrawable(UiVectorIcons.chevronDown(accentFg));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(context, 11), dp(context, 11));

        if (rtl) {
            chevLp.rightMargin = dp(context, 3);
            box.addView(chevIv, chevLp);
            box.addView(labelTv);
        } else {
            chevLp.leftMargin = dp(context, 3);
            box.addView(labelTv);
            box.addView(chevIv, chevLp);
        }
        return new ValuePillBadge(box, labelTv, chevIv);
    }

    /**
     * Compact inline metadata badge (used uniformly by Restart Required and Native Client Feature
     * hints beneath setting descriptions) with shared typography, padding, radius, and live
     * color-state updates.
     */
    public static final class InlineBadge {
        public final LinearLayout root;
        public final TextView label;
        public final ImageView icon;
        public final GradientDrawable bg;
        private final int strokePx;

        InlineBadge(LinearLayout root, TextView label, ImageView icon, GradientDrawable bg, int strokePx) {
            this.root = root;
            this.label = label;
            this.icon = icon;
            this.bg = bg;
            this.strokePx = strokePx;
        }

        public void applyColors(int bgColor, int borderColor, int textColor) {
            bg.setColor(bgColor);
            if (borderColor == Color.TRANSPARENT) {
                bg.setStroke(0, Color.TRANSPARENT);
            } else {
                bg.setStroke(strokePx, borderColor);
            }
            label.setTextColor(textColor);
            if (icon != null) {
                icon.setColorFilter(textColor);
            }
        }
    }

    /**
     * Builds a compact inline badge (icon + single-line 11sp medium text, 8dp x 3.5dp padding,
     * 7dp corner radius) so all status/hint badges share identical proportions.
     */
    public static InlineBadge createInlineBadge(
            Context context, Drawable iconDrawable, String text, boolean rtl) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(context, 8), dp(context, 3.5f), dp(context, 8), dp(context, 3.5f));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(context, 7));
        box.setBackground(bg);

        TextView labelTv = new TextView(context);
        if (text != null) {
            labelTv.setText(text);
        }
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        labelTv.setTypeface(AndroidHelpers.mediumTypeface());
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setIncludeFontPadding(false);
        labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        ImageView iconIv = null;
        if (iconDrawable != null) {
            iconIv = new ImageView(context);
            iconIv.setImageDrawable(iconDrawable);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(context, 11), dp(context, 11));
            if (rtl) {
                iconLp.leftMargin = dp(context, 5);
                box.addView(labelTv);
                box.addView(iconIv, iconLp);
            } else {
                iconLp.rightMargin = dp(context, 5);
                box.addView(iconIv, iconLp);
                box.addView(labelTv);
            }
        } else {
            box.addView(labelTv);
        }

        int strokePx = Math.max(1, dp(context, 0.75f));
        return new InlineBadge(box, labelTv, iconIv, bg, strokePx);
    }

    /**
     * Expands an interactive compact view's touch target invisibly inside {@code parent} without
     * inflating its visual bounds.
     */
    public static void expandTouchTarget(View parent, View target, int extraPadDp) {
        if (parent == null || target == null || extraPadDp <= 0) return;
        final int padPx = dp(target.getContext(), extraPadDp);
        final Runnable updateDelegate = () -> {
            Rect rect = new Rect();
            target.getHitRect(rect);
            if (rect.width() <= 0 || rect.height() <= 0) return;
            rect.top -= padPx;
            rect.bottom += padPx;
            rect.left -= padPx;
            rect.right += padPx;
            parent.setTouchDelegate(new TouchDelegate(rect, target));
        };
        target.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateDelegate.run());
        parent.post(updateDelegate);
    }

    /**
     * Inline expandable horizontal option rail ("train car" picker) that smoothly slides open
     * directly below a setting row and auto-collapses after an option is selected.
     */
    public static final class ExpandableOptionTray extends LinearLayout {

        public interface OnOptionSelectListener {
            void onOptionSelected(int index, Runnable commitAndCollapse);
        }

        private final Palette palette;
        private final TextView[] segments;
        private final ImageView linkedChevron;
        private int selectedIndex;
        private boolean expanded = false;
        private ValueAnimator expandAnim;
        private Runnable pendingCollapse;
        private OnOptionSelectListener listener;

        public ExpandableOptionTray(
                Context ctx,
                String[] options,
                int initialIndex,
                Palette p,
                boolean rtl,
                ImageView linkedChevron) {
            super(ctx);
            this.palette = p;
            this.linkedChevron = linkedChevron;
            this.selectedIndex = Math.max(0, Math.min(initialIndex, Math.max(0, options.length - 1)));

            setOrientation(VERTICAL);
            setVisibility(View.GONE);
            setPadding(dp(ctx, 16), dp(ctx, 6), dp(ctx, 16), dp(ctx, 14));

            LinearLayout rail = new LinearLayout(ctx);
            rail.setOrientation(HORIZONTAL);
            rail.setGravity(Gravity.CENTER_VERTICAL);
            rail.setLayoutDirection(rtl ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);

            segments = new TextView[options.length];
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            float scaledDensity = ctx.getResources().getDisplayMetrics().scaledDensity;
            int minTextPx = Math.max(1, Math.round(9.5f * scaledDensity));
            int maxTextPx = Math.max(minTextPx + 1, Math.round(13f * scaledDensity));
            int gapPx = dp(ctx, 8);

            for (int i = 0; i < options.length; i++) {
                final int idx = i;
                TextView seg = new TextView(ctx);
                seg.setText(options[i]);
                seg.setGravity(Gravity.CENTER);
                seg.setMinHeight(dp(ctx, 40));
                seg.setPadding(dp(ctx, 8), dp(ctx, 9), dp(ctx, 8), dp(ctx, 9));
                seg.setMaxLines(1);
                seg.setEllipsize(TextUtils.TruncateAt.END);
                seg.setAutoSizeTextTypeUniformWithConfiguration(
                        minTextPx, maxTextPx, 1, TypedValue.COMPLEX_UNIT_PX);
                seg.setTypeface(mediumTf);
                attachPressScale(seg);
                seg.setOnClickListener(v -> {
                    if (idx == selectedIndex) {
                        setExpanded(false, true);
                        return;
                    }
                    if (listener != null) {
                        listener.onOptionSelected(idx, () -> {
                            setSelectedIndex(idx);
                            cancelPendingCollapse();
                            pendingCollapse = () -> {
                                pendingCollapse = null;
                                setExpanded(false, true);
                            };
                            postDelayed(pendingCollapse, 140L);
                        });
                    } else {
                        setSelectedIndex(idx);
                        setExpanded(false, true);
                    }
                });
                segments[i] = seg;

                LayoutParams segLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) {
                    segLp.setMarginStart(gapPx);
                }
                rail.addView(seg, segLp);
            }

            addView(rail, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            applySegmentStyles();
        }

        public void setOnOptionSelectListener(OnOptionSelectListener listener) {
            this.listener = listener;
        }

        public void setSelectedIndex(int index) {
            if (segments.length == 0) return;
            this.selectedIndex = Math.max(0, Math.min(index, segments.length - 1));
            applySegmentStyles();
        }

        public void toggle() {
            setExpanded(!expanded, true);
        }

        public void setExpanded(boolean expand, boolean animate) {
            cancelPendingCollapse();
            cancelExpandAnim();
            this.expanded = expand;

            if (linkedChevron != null) {
                linkedChevron.animate().cancel();
                if (animate) {
                    linkedChevron.animate().rotation(expand ? 180f : 0f).setDuration(180).start();
                } else {
                    linkedChevron.setRotation(expand ? 180f : 0f);
                }
            }

            ViewGroup.LayoutParams lp = getLayoutParams();
            if (lp == null) {
                lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                setLayoutParams(lp);
            }

            if (!animate) {
                lp.height = LayoutParams.WRAP_CONTENT;
                setLayoutParams(lp);
                setAlpha(1f);
                setVisibility(expand ? View.VISIBLE : View.GONE);
                return;
            }

            if (expand) {
                int availW = 0;
                if (getParent() instanceof View) {
                    availW = ((View) getParent()).getWidth();
                }
                if (availW <= 0) {
                    availW = getResources().getDisplayMetrics().widthPixels - dp(getContext(), 28);
                }
                measure(
                        MeasureSpec.makeMeasureSpec(availW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                final int targetH = Math.max(1, getMeasuredHeight());

                lp.height = 0;
                setLayoutParams(lp);
                setAlpha(0f);
                setVisibility(View.VISIBLE);

                ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
                anim.setDuration(200);
                anim.setInterpolator(new DecelerateInterpolator(2.0f));
                anim.addUpdateListener(a -> {
                    float t = (float) a.getAnimatedValue();
                    ViewGroup.LayoutParams p = getLayoutParams();
                    p.height = Math.round(targetH * t);
                    setLayoutParams(p);
                    setAlpha(t);
                });
                anim.addListener(new AnimatorListenerAdapter() {
                    private boolean cancelled = false;

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        cancelled = true;
                    }

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (expandAnim == animation) {
                            expandAnim = null;
                        }
                        if (!cancelled) {
                            ViewGroup.LayoutParams p = getLayoutParams();
                            p.height = LayoutParams.WRAP_CONTENT;
                            setLayoutParams(p);
                            setAlpha(1f);
                        }
                    }
                });
                expandAnim = anim;
                anim.start();
            } else {
                final int startH = getHeight();
                if (startH <= 0) {
                    lp.height = LayoutParams.WRAP_CONTENT;
                    setLayoutParams(lp);
                    setAlpha(1f);
                    setVisibility(View.GONE);
                    return;
                }
                ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
                anim.setDuration(180);
                anim.setInterpolator(new DecelerateInterpolator(2.0f));
                anim.addUpdateListener(a -> {
                    float t = (float) a.getAnimatedValue();
                    ViewGroup.LayoutParams p = getLayoutParams();
                    p.height = Math.max(0, Math.round(startH * (1f - t)));
                    setLayoutParams(p);
                    setAlpha(1f - t);
                });
                anim.addListener(new AnimatorListenerAdapter() {
                    private boolean cancelled = false;

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        cancelled = true;
                    }

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (expandAnim == animation) {
                            expandAnim = null;
                        }
                        if (!cancelled) {
                            setVisibility(View.GONE);
                            ViewGroup.LayoutParams p = getLayoutParams();
                            p.height = LayoutParams.WRAP_CONTENT;
                            setLayoutParams(p);
                            setAlpha(1f);
                        }
                    }
                });
                expandAnim = anim;
                anim.start();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelPendingCollapse();
            cancelExpandAnim();
            super.onDetachedFromWindow();
        }

        private void cancelExpandAnim() {
            if (expandAnim != null) {
                ValueAnimator a = expandAnim;
                expandAnim = null;
                a.cancel();
            }
        }

        private void cancelPendingCollapse() {
            if (pendingCollapse != null) {
                removeCallbacks(pendingCollapse);
                pendingCollapse = null;
            }
        }

        private void applySegmentStyles() {
            float segR = dp(getContext(), palette.usesFloatingChrome ? 12 : 10);
            int onAccent = palette.tokens.onAccentText;
            int onAccentRipple = ContrastGuard.withAlpha(onAccent, 46);
            for (int i = 0; i < segments.length; i++) {
                TextView seg = segments[i];
                if (i == selectedIndex) {
                    seg.setBackground(createPrimaryButtonDrawable(palette, segR));
                    seg.setForeground(createPillRippleOverlay(onAccentRipple, segR));
                    seg.setTextColor(onAccent);
                } else {
                    seg.setBackground(createPillDrawable(palette, segR));
                    seg.setForeground(createPillRippleOverlay(palette.ripple, segR));
                    seg.setTextColor(palette.textSecondary);
                }
            }
        }
    }

    /**
     * Configures a bottom-sheet Dialog window for edge-to-edge rendering with transparent system bars.
     */
    public static void configureEdgeToEdgeSheetDialog(Dialog dialog, boolean light) {
        Window win = dialog.getWindow();
        if (win == null) {
            return;
        }
        win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND
                | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        win.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        win.setDimAmount(light ? 0.26f : 0.48f);
        win.setStatusBarColor(Color.TRANSPARENT);
        win.setNavigationBarColor(Color.TRANSPARENT);
        win.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            win.setDecorFitsSystemWindows(false);
        } else {
            applyLegacyEdgeToEdgeFlags(win, light);
        }
    }

    /**
     * Updates navigation bar icon contrast once the sheet Dialog window is shown.
     */
    public static void applySheetSystemBarAppearance(Dialog dialog, boolean light) {
        Window win = dialog.getWindow();
        if (win == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController ic = win.getInsetsController();
            if (ic != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                ic.setSystemBarsAppearance(light ? mask : 0, mask);
            }
        } else {
            applyLegacyEdgeToEdgeFlags(win, light);
        }
    }

    @SuppressWarnings("deprecation")
    private static void applyLegacyEdgeToEdgeFlags(Window win, boolean light) {
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (light) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        win.getDecorView().setSystemUiVisibility(flags);
    }

    static int selectInsetOrFallback(boolean hasInsets, int rawInset, int fallbackHeight) {
        return Math.max(0, hasInsets ? rawInset : fallbackHeight);
    }

    /**
     * Resolves system status bar and display cutout top inset across API 29 and API 30+.
     * Non-null {@code insets} with {@code 0} top (e.g., bottom split-screen or freeform windows)
     * preserves {@code 0} instead of falling back to {@code fallbackTopHeight}.
     */
    @SuppressWarnings("deprecation")
    public static int resolveSystemBarTopInset(WindowInsets insets, int fallbackTopHeight) {
        if (insets == null) {
            return selectInsetOrFallback(false, 0, fallbackTopHeight);
        }
        int rawTop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()).top
                : insets.getSystemWindowInsetTop();
        return selectInsetOrFallback(true, rawTop, fallbackTopHeight);
    }

    /**
     * Resolves system navigation bar bottom inset cleanly across API 29 and API 30+.
     * Passing {@code fallbackNavHeight < 0} falls back to {@code getSystemWindowInsetBottom()}.
     */
    @SuppressWarnings("deprecation")
    public static int resolveSystemBarBottomInset(WindowInsets insets, int fallbackNavHeight) {
        if (insets == null) return Math.max(0, fallbackNavHeight);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return insets.getInsets(WindowInsets.Type.systemBars()).bottom;
        }
        int stableNav = insets.getStableInsetBottom();
        if (stableNav > 0) return stableNav;
        return fallbackNavHeight >= 0 ? fallbackNavHeight : insets.getSystemWindowInsetBottom();
    }

    /**
     * Resolves soft keyboard (IME) bottom inset across API 29 and API 30+.
     */
    @SuppressWarnings("deprecation")
    public static int resolveImeBottomInset(Context ctx, WindowInsets insets, int navBottom) {
        if (insets == null) return 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return insets.getInsets(WindowInsets.Type.ime()).bottom;
        }
        int sysBottom = insets.getSystemWindowInsetBottom();
        return sysBottom > navBottom + dp(ctx, 48) ? sysBottom : 0;
    }

    private static int dp(Context ctx, float v) {
        return AndroidHelpers.dp(ctx, v);
    }

    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    public interface TabBar {
        void setOnTabSelectedListener(OnTabSelectedListener listener);
        void setDragPosition(float pos);
        void setSelectedTab(int index, boolean animate);
    }

    /**
     * Native-style underline tab bar with smoothly sliding accent indicator.
     */
    public static final class UnderlineTabBar extends FrameLayout implements TabBar {

        private final GradientDrawable indicatorDrawable;
        private final TextView[] labels;
        private final Palette palette;
        private final ArgbEvaluator labelColorEval = new ArgbEvaluator();
        private final int indicatorHeightPx;
        private int selectedIndex = 0;
        private float currentPos = 0f;
        private ValueAnimator indicatorAnim;
        private OnTabSelectedListener listener;

        public UnderlineTabBar(Context ctx, String[] titles, Palette palette, int initialIndex) {
            super(ctx);
            this.palette = palette;
            this.selectedIndex = Math.max(0, Math.min(initialIndex, titles.length - 1));
            this.currentPos = this.selectedIndex;

            float density = ctx.getResources().getDisplayMetrics().density;
            this.indicatorHeightPx = Math.max(2, Math.round(2.5f * density));

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            labels = new TextView[titles.length];
            Typeface medium = AndroidHelpers.mediumTypeface();
            int labelHPad = Math.round(6f * density);
            float scaledDensity = ctx.getResources().getDisplayMetrics().scaledDensity;
            int minTextPx = Math.max(1, Math.round(10f * scaledDensity));
            int maxTextPx = Math.max(minTextPx + 1, Math.round(14f * scaledDensity));
            int activeTextColor = palette.tokens.accentText;
            for (int i = 0; i < titles.length; i++) {
                final int idx = i;
                TextView tv = new TextView(ctx);
                tv.setText(titles[i]);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(labelHPad, 0, labelHPad, Math.round(2f * density));
                tv.setMaxLines(1);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setAutoSizeTextTypeUniformWithConfiguration(
                        minTextPx, maxTextPx, 1, TypedValue.COMPLEX_UNIT_PX);
                tv.setTypeface(medium);
                tv.setTextColor(i == selectedIndex ? activeTextColor : palette.textSecondary);
                tv.setBackground(createPillRippleOverlay(palette.ripple, 8f * density));
                tv.setOnClickListener(v -> {
                    if (idx != selectedIndex) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                    setSelectedTab(idx, true);
                    if (listener != null) listener.onTabSelected(idx);
                });
                labels[i] = tv;
                row.addView(tv, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
            }

            indicatorDrawable = new GradientDrawable();
            indicatorDrawable.setColor(palette.accentBlue);
            float r = 2f * density;
            indicatorDrawable.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        }

        public void setOnTabSelectedListener(OnTabSelectedListener listener) {
            this.listener = listener;
        }

        public void setDragPosition(float pos) {
            if (labels.length == 0) return;
            if (indicatorAnim != null) {
                indicatorAnim.cancel();
                indicatorAnim = null;
            }
            currentPos = Math.max(0f, Math.min(pos, labels.length - 1));
            selectedIndex = Math.round(currentPos);
            int activeTextColor = palette.tokens.accentText;
            for (int i = 0; i < labels.length; i++) {
                float weight = Math.max(0f, 1f - Math.abs(i - currentPos));
                int color = (int) labelColorEval.evaluate(weight, palette.textSecondary, activeTextColor);
                labels[i].setTextColor(color);
            }
            invalidate();
        }

        public void setSelectedTab(int index, boolean animate) {
            if (index < 0 || index >= labels.length) return;
            this.selectedIndex = index;
            int activeTextColor = palette.tokens.accentText;
            for (int i = 0; i < labels.length; i++) {
                labels[i].setTextColor(i == index ? activeTextColor : palette.textSecondary);
            }
            if (indicatorAnim != null) {
                indicatorAnim.cancel();
                indicatorAnim = null;
            }
            if (!animate || getWidth() <= 0) {
                currentPos = index;
                invalidate();
                return;
            }
            indicatorAnim = ValueAnimator.ofFloat(currentPos, index);
            indicatorAnim.setDuration(220);
            indicatorAnim.setInterpolator(new DecelerateInterpolator(1.6f));
            indicatorAnim.addUpdateListener(a -> {
                currentPos = (float) a.getAnimatedValue();
                invalidate();
            });
            indicatorAnim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (indicatorAnim != null) {
                indicatorAnim.cancel();
                indicatorAnim = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (labels.length == 0) return;
            int innerW = getWidth() - getPaddingLeft() - getPaddingRight();
            int h = getHeight();
            if (innerW <= 0 || h <= 0) return;

            float tabW = innerW / (float) labels.length;
            int targetW = Math.max(1, Math.round(tabW * 0.56f));
            boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float visualPos = isRtl ? ((labels.length - 1) - currentPos) : currentPos;
            int left = getPaddingLeft() + Math.round(visualPos * tabW + (tabW - targetW) * 0.5f);
            int bottom = h - getPaddingBottom();
            int top = Math.max(0, bottom - indicatorHeightPx);
            indicatorDrawable.setBounds(left, top, left + targetW, bottom);
            indicatorDrawable.draw(canvas);
        }
    }

    /**
     * Segmented tab bar with recessed/glass track and sliding active thumb.
     */
    public static final class SegmentedTabBar extends FrameLayout implements TabBar {

        private final GradientDrawable thumbDrawable;
        private final TextView[] labels;
        private Palette palette;
        private final ArgbEvaluator labelColorEval = new ArgbEvaluator();
        private int selectedIndex = 0;
        private float currentPos = 0f;
        private ValueAnimator thumbAnim;
        private OnTabSelectedListener listener;

        public SegmentedTabBar(Context ctx, String[] titles, Palette palette, int initialIndex) {
            super(ctx);
            this.palette = palette;
            this.selectedIndex = Math.max(0, Math.min(initialIndex, titles.length - 1));
            this.currentPos = this.selectedIndex;

            float density = ctx.getResources().getDisplayMetrics().density;
            int pad = Math.round(3f * density);
            setPadding(pad, pad, pad, pad);
            float trackRadiusDp = palette.usesFloatingChrome ? 18f : 12f;
            float thumbRadiusDp = palette.usesFloatingChrome ? 15f : 9.5f;
            setBackground(createPillDrawable(palette, trackRadiusDp * density));

            thumbDrawable = new GradientDrawable();
            thumbDrawable.setColor(palette.tabThumbFill);
            thumbDrawable.setCornerRadius(thumbRadiusDp * density);
            thumbDrawable.setStroke(Math.max(1, Math.round(0.75f * density)), palette.tabThumbBorder);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            labels = new TextView[titles.length];
            Typeface medium = AndroidHelpers.mediumTypeface();
            int labelHPad = Math.round(6f * density);
            float scaledDensity = ctx.getResources().getDisplayMetrics().scaledDensity;
            int minTextPx = Math.max(1, Math.round(9.5f * scaledDensity));
            int maxTextPx = Math.max(minTextPx + 1, Math.round(13.5f * scaledDensity));
            for (int i = 0; i < titles.length; i++) {
                final int idx = i;
                TextView tv = new TextView(ctx);
                tv.setText(titles[i]);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(labelHPad, 0, labelHPad, 0);
                tv.setMaxLines(1);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setAutoSizeTextTypeUniformWithConfiguration(
                        minTextPx, maxTextPx, 1, TypedValue.COMPLEX_UNIT_PX);
                tv.setTypeface(medium);
                tv.setTextColor(i == selectedIndex ? palette.textPrimary : palette.textSecondary);
                tv.setOnClickListener(v -> {
                    if (idx != selectedIndex) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                    setSelectedTab(idx, true);
                    if (listener != null) listener.onTabSelected(idx);
                });
                labels[i] = tv;
                row.addView(tv, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
            }
        }

        public void applyPalette(Palette newPalette) {
            if (newPalette == null) return;
            this.palette = newPalette;
            float density = getResources().getDisplayMetrics().density;
            float trackRadiusDp = newPalette.usesFloatingChrome ? 18f : 12f;
            float thumbRadiusDp = newPalette.usesFloatingChrome ? 15f : 9.5f;
            setBackground(createPillDrawable(newPalette, trackRadiusDp * density));

            thumbDrawable.setColor(newPalette.tabThumbFill);
            thumbDrawable.setCornerRadius(thumbRadiusDp * density);
            thumbDrawable.setStroke(Math.max(1, Math.round(0.75f * density)), newPalette.tabThumbBorder);

            for (int i = 0; i < labels.length; i++) {
                float weight = Math.max(0f, 1f - Math.abs(i - currentPos));
                int color = (int) labelColorEval.evaluate(weight, newPalette.textSecondary, newPalette.textPrimary);
                labels[i].setTextColor(color);
            }
            invalidate();
        }

        public void setOnTabSelectedListener(OnTabSelectedListener listener) {
            this.listener = listener;
        }

        public void setDragPosition(float pos) {
            if (labels.length == 0) return;
            if (thumbAnim != null) {
                thumbAnim.cancel();
                thumbAnim = null;
            }
            currentPos = Math.max(0f, Math.min(pos, labels.length - 1));
            selectedIndex = Math.round(currentPos);
            for (int i = 0; i < labels.length; i++) {
                float weight = Math.max(0f, 1f - Math.abs(i - currentPos));
                int color = (int) labelColorEval.evaluate(weight, palette.textSecondary, palette.textPrimary);
                labels[i].setTextColor(color);
            }
            invalidate();
        }

        public void setSelectedTab(int index, boolean animate) {
            if (index < 0 || index >= labels.length) return;
            this.selectedIndex = index;
            for (int i = 0; i < labels.length; i++) {
                labels[i].setTextColor(i == index ? palette.textPrimary : palette.textSecondary);
            }
            if (thumbAnim != null) {
                thumbAnim.cancel();
                thumbAnim = null;
            }
            if (!animate || getWidth() <= 0) {
                currentPos = index;
                invalidate();
                return;
            }
            thumbAnim = ValueAnimator.ofFloat(currentPos, index);
            thumbAnim.setDuration(220);
            thumbAnim.setInterpolator(new DecelerateInterpolator(1.6f));
            thumbAnim.addUpdateListener(a -> {
                currentPos = (float) a.getAnimatedValue();
                invalidate();
            });
            thumbAnim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (thumbAnim != null) {
                thumbAnim.cancel();
                thumbAnim = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (labels.length > 0) {
                int innerW = getWidth() - getPaddingLeft() - getPaddingRight();
                int innerH = getHeight() - getPaddingTop() - getPaddingBottom();
                if (innerW > 0 && innerH > 0) {
                    float tabW = innerW / (float) labels.length;
                    int targetW = Math.round(tabW);
                    boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                    float visualPos = isRtl ? ((labels.length - 1) - currentPos) : currentPos;
                    int tx = getPaddingLeft() + Math.round(visualPos * tabW);
                    int ty = getPaddingTop();
                    thumbDrawable.setBounds(tx, ty, tx + targetW, ty + innerH);
                    thumbDrawable.draw(canvas);
                }
            }
            super.dispatchDraw(canvas);
        }
    }

    /**
     * iOS-style pill switch with gradient ON track, translucent OFF track, and soft-shadowed thumb.
     */
    public static final class PillSwitchView extends View {
        private boolean checked;
        private boolean disabled;
        private float progress;
        private final Palette palette;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackGradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final ArgbEvaluator colorEval = new ArgbEvaluator();
        private int gradientWidth = -1;
        private ValueAnimator anim;

        public PillSwitchView(Context ctx, boolean initial, Palette palette) {
            super(ctx);
            this.checked = initial;
            this.progress = initial ? 1f : 0f;
            this.palette = palette;
            this.thumbPaint.setColor(palette.tokens.switchThumb);
            this.shadowPaint.setColor(Color.argb(42, 0, 0, 0));
        }

        public boolean isChecked() {
            return !disabled && checked;
        }

        public boolean isDisabled() {
            return disabled;
        }

        public void setDisabled(boolean disabled) {
            if (this.disabled == disabled) return;
            this.disabled = disabled;
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
            if (disabled) {
                setClickable(false);
            } else {
                setClickable(true);
                this.progress = this.checked ? 1f : 0f;
            }
            invalidate();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
            super.onDetachedFromWindow();
        }

        public void setChecked(boolean value, boolean animate) {
            if (this.checked == value) return;
            this.checked = value;
            float target = value ? 1f : 0f;
            if (anim != null) anim.cancel();
            if (!animate || disabled) {
                progress = target;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(progress, target);
            anim.setDuration(180);
            anim.setInterpolator(new DecelerateInterpolator(1.5f));
            anim.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            float density = getResources().getDisplayMetrics().density;
            int desiredW = Math.round(48f * density) + getPaddingLeft() + getPaddingRight();
            int desiredH = Math.round(28f * density) + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(
                    resolveSize(desiredW, widthMeasureSpec),
                    resolveSize(desiredH, heightMeasureSpec));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            trackRect.set(0, 0, w, h);
            float r = h / 2f;
            float pad = h * 0.11f;
            float thumbR = (h - pad * 2f) / 2f;
            float startX = pad + thumbR;
            float cy = h / 2f;

            if (disabled) {
                trackPaint.setColor(palette.switchDisabledTrack);
                canvas.drawRoundRect(trackRect, r, r, trackPaint);
                thumbPaint.setColor(palette.switchDisabledThumb);
                canvas.drawCircle(startX, cy, thumbR, thumbPaint);
                return;
            }

            if (palette.switchOnStart != palette.switchOnEnd) {
                trackPaint.setColor(palette.switchOff);
                canvas.drawRoundRect(trackRect, r, r, trackPaint);
                if (progress > 0f) {
                    if (w != gradientWidth) {
                        gradientWidth = w;
                        trackGradientPaint.setShader(new LinearGradient(
                                0f, 0f, w, 0f,
                                palette.switchOnStart, palette.switchOnEnd, Shader.TileMode.CLAMP));
                    }
                    trackGradientPaint.setAlpha(Math.max(0, Math.min(255, Math.round(progress * 255f))));
                    canvas.drawRoundRect(trackRect, r, r, trackGradientPaint);
                }
            } else {
                int midOn = (int) colorEval.evaluate(0.5f, palette.switchOnStart, palette.switchOnEnd);
                int color = (int) colorEval.evaluate(progress, palette.switchOff, midOn);
                trackPaint.setColor(color);
                canvas.drawRoundRect(trackRect, r, r, trackPaint);
            }

            float endX = w - pad - thumbR;
            float cx = startX + (endX - startX) * progress;

            thumbPaint.setColor(palette.tokens.switchThumb);
            canvas.drawCircle(cx, cy + h * 0.03f, thumbR, shadowPaint);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        }
    }

    /**
     * Smooth Apple-inspired horizontal slider drawn directly on Canvas, locking parent horizontal
     * pager swipes while dragging.
     */
    public static final class UiSliderView extends View {
        public interface OnValueChangeListener {
            void onChanged(int value, boolean fromUser, boolean finished);
        }

        private final Palette palette;
        private final int min;
        private final int max;
        private final int step;
        private final boolean rtl;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int value;
        private int startValue;
        private float downX;
        private float downY;
        private int fillGradW = -1;
        private boolean dragging;
        private boolean horizontalLocked;
        private boolean enabledState = true;
        private OnValueChangeListener listener;

        public UiSliderView(Context context, Palette palette, int min, int max, int step, int value, boolean rtl) {
            super(context);
            this.palette = palette;
            this.min = min;
            this.max = Math.max(min + 1, max);
            this.step = Math.max(1, step);
            this.rtl = rtl;
            this.value = snap(value);

            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);
            fillPaint.setStyle(Paint.Style.STROKE);
            fillPaint.setStrokeCap(Paint.Cap.ROUND);
            shadowPaint.setStyle(Paint.Style.FILL);
            shadowPaint.setColor(Color.argb(46, 0, 0, 0));
            thumbPaint.setStyle(Paint.Style.FILL);
            thumbBorderPaint.setStyle(Paint.Style.STROKE);
        }

        public void setOnValueChangeListener(OnValueChangeListener listener) {
            this.listener = listener;
        }

        public int getValue() {
            return value;
        }

        public boolean isDragging() {
            return dragging;
        }

        public void setValue(int newValue) {
            int snapped = snap(newValue);
            if (snapped != value) {
                value = snapped;
                invalidate();
            }
        }

        public void setEnabledState(boolean enabled) {
            if (this.enabledState != enabled) {
                this.enabledState = enabled;
                setEnabled(enabled);
                invalidate();
            }
        }

        private int snap(int raw) {
            int clamped = Math.max(min, Math.min(max, raw));
            int steps = Math.round((clamped - min) / (float) step);
            return Math.max(min, Math.min(max, min + steps * step));
        }

        private int valueForX(float x) {
            float d = getResources().getDisplayMetrics().density;
            float thumbR = 11f * d;
            float startX = thumbR;
            float endX = Math.max(startX + 1f, getWidth() - thumbR);
            float frac = Math.max(0f, Math.min(1f, (x - startX) / (endX - startX)));
            if (rtl) frac = 1f - frac;
            return snap(min + Math.round(frac * (max - min)));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            float density = getResources().getDisplayMetrics().density;
            int desiredW = Math.round(160f * density) + getPaddingLeft() + getPaddingRight();
            int desiredH = Math.round(42f * density) + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(
                    resolveSize(desiredW, widthMeasureSpec),
                    resolveSize(desiredH, heightMeasureSpec));
        }

        @Override
        public boolean canScrollHorizontally(int direction) {
            return enabledState;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!enabledState) return false;
            int action = event.getActionMasked();
            float slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                startValue = value;
                dragging = true;
                horizontalLocked = false;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (!dragging) return false;
                float dx = Math.abs(event.getX() - downX);
                float dy = Math.abs(event.getY() - downY);
                if (!horizontalLocked) {
                    if (dy > slop && dy > dx) {
                        // User is scrolling vertically; yield cleanly without corrupting slider value
                        dragging = false;
                        if (value != startValue) {
                            value = startValue;
                            invalidate();
                            if (listener != null) listener.onChanged(value, true, false);
                        }
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                        return false;
                    }
                    if (dx > slop * 0.4f) {
                        horizontalLocked = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    } else {
                        return true;
                    }
                }
                int next = valueForX(event.getX());
                if (next != value) {
                    value = next;
                    if (((max - min) / step) <= 60) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    }
                    invalidate();
                    if (listener != null) {
                        listener.onChanged(value, true, false);
                    }
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                if (dragging) {
                    dragging = false;
                    horizontalLocked = false;
                    int next = valueForX(event.getX());
                    value = next;
                    invalidate();
                    if (listener != null) {
                        listener.onChanged(value, true, true);
                    }
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                if (dragging) {
                    dragging = false;
                    if (!horizontalLocked && value != startValue) {
                        value = startValue;
                        invalidate();
                        if (listener != null) listener.onChanged(value, true, false);
                    } else if (horizontalLocked && listener != null) {
                        listener.onChanged(value, true, true);
                    }
                    horizontalLocked = false;
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float d = getResources().getDisplayMetrics().density;
            float trackStroke = 4.5f * d;
            float thumbR = (dragging ? 11.2f : 9.6f) * d;
            float padX = 11.5f * d;
            float startX = padX;
            float endX = Math.max(startX + 1f, w - padX);
            float cy = h / 2f;

            float frac = (value - min) / (float) (max - min);
            if (rtl) frac = 1f - frac;
            float cx = startX + (endX - startX) * frac;

            trackPaint.setStrokeWidth(trackStroke);
            trackPaint.setColor(palette.switchOff);
            canvas.drawLine(startX, cy, endX, cy, trackPaint);

            fillPaint.setStrokeWidth(trackStroke);
            if (palette.switchOnStart != palette.switchOnEnd) {
                if (w != fillGradW) {
                    fillGradW = w;
                    int c0 = rtl ? palette.switchOnEnd : palette.switchOnStart;
                    int c1 = rtl ? palette.switchOnStart : palette.switchOnEnd;
                    fillPaint.setShader(new LinearGradient(
                            startX, 0f, endX, 0f, c0, c1, Shader.TileMode.CLAMP));
                }
            } else {
                fillPaint.setColor(palette.accentBlue);
            }
            if (rtl) {
                canvas.drawLine(cx, cy, endX, cy, fillPaint);
            } else {
                canvas.drawLine(startX, cy, cx, cy, fillPaint);
            }

            canvas.drawCircle(cx, cy + 1.2f * d, thumbR, shadowPaint);
            thumbPaint.setColor(palette.tokens.switchThumb);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
            thumbBorderPaint.setStrokeWidth(Math.max(1f, 0.7f * d));
            thumbBorderPaint.setColor(palette.light ? Color.argb(36, 0, 20, 50) : Color.argb(50, 255, 255, 255));
            canvas.drawCircle(cx, cy, thumbR, thumbBorderPaint);
        }
    }

    /** Palette-aware brand emblem helper forwarding to {@link UiVectorIcons}. */
    public static Drawable brandEmblemDrawable(Palette p, int cornerRadiusPx) {
        if (p == null) {
            return UiVectorIcons.brandEmblemDrawable(0xFF007AFF, 0xFF3B82F6, false, cornerRadiusPx);
        }
        return UiVectorIcons.brandEmblemDrawable(
                p.accentBlue, p.tokens.accentSecondary, p.tokens.spec.gradientControls, cornerRadiusPx);
    }

    /** Palette-aware section badge helper forwarding to {@link UiVectorIcons}. */
    public static Drawable badgeDrawable(Palette p, int bgColor, int cornerRadiusPx, int iconType, int fgColor) {
        return UiVectorIcons.badgeDrawable(p != null && p.usesSolidBadges, bgColor, cornerRadiusPx, iconType, fgColor);
    }
}
