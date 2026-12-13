package com.magiii.televipnext.updater.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.WeakHashMap;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Floating notification banner anchored at the top of the foreground Activity.
 * Designed for 1-tap update installation and 1-tap post-update host restart.
 */
public final class UpdateBanner {

    private static final String BANNER_TAG = "televipnext_update_banner";
    private static final WeakHashMap<View, String> BANNER_KEYS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> DISMISSING_BANNERS = new WeakHashMap<>();

    private UpdateBanner() {}

    public static void show(
            Activity activity,
            boolean isRestartMode,
            CharSequence title,
            CharSequence subtitle,
            CharSequence actionLabel,
            Runnable onPrimaryClick,
            Runnable onDismiss) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            ViewGroup root = activity.findViewById(android.R.id.content);
            if (root == null) return;

            String bannerKey = (isRestartMode ? "R:" : "U:") + title + "|" + subtitle + "|" + actionLabel;
            View existing = root.findViewWithTag(BANNER_TAG);
            if (existing != null) {
                if (bannerKey.equals(BANNER_KEYS.get(existing))
                        && !Boolean.TRUE.equals(DISMISSING_BANNERS.get(existing))) {
                    existing.bringToFront();
                    return;
                }
                existing.animate().withEndAction(null).cancel();
                BANNER_KEYS.remove(existing);
                DISMISSING_BANNERS.remove(existing);
                root.removeView(existing);
            }

            final boolean light = Theme.isLight();
            final boolean rtl = Translator.isRtl();
            final UiDesign.Palette p = UiDesign.Palette.of(light);
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();

            final int touchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
            final LinearLayout card = new LinearLayout(activity) {
                private float downY;
                private float downX;
                private boolean draggingUp;

                @Override
                public boolean onInterceptTouchEvent(MotionEvent ev) {
                    int action = ev.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        downX = ev.getRawX();
                        downY = ev.getRawY();
                        draggingUp = false;
                    } else if (action == MotionEvent.ACTION_MOVE) {
                        float dy = ev.getRawY() - downY;
                        float dx = Math.abs(ev.getRawX() - downX);
                        if (dy < -touchSlop && Math.abs(dy) > dx * 1.2f) {
                            draggingUp = true;
                            return true;
                        }
                    }
                    return super.onInterceptTouchEvent(ev);
                }

                @Override
                public boolean onTouchEvent(MotionEvent ev) {
                    int action = ev.getActionMasked();
                    if (draggingUp) {
                        if (action == MotionEvent.ACTION_MOVE) {
                            float dy = ev.getRawY() - downY;
                            setTranslationY(Math.min(0f, dy));
                            float fade = 1f - Math.min(1f, Math.abs(dy) / AndroidHelpers.dp(activity, 90));
                            setAlpha(Math.max(0.2f, fade));
                            return true;
                        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                            float dy = ev.getRawY() - downY;
                            draggingUp = false;
                            if (dy < -AndroidHelpers.dp(activity, 26)) {
                                animateDismiss(this, root, onDismiss);
                            } else {
                                animate().translationY(0f).alpha(1f).setDuration(140).start();
                            }
                            return true;
                        }
                    }
                    return super.onTouchEvent(ev);
                }
            };

            card.setTag(BANNER_TAG);
            card.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 10));
            float cardRadius = AndroidHelpers.dp(activity, p.cardRadiusDp);
            card.setBackground(UiDesign.createDialogDrawable(p, cardRadius));
            card.setForeground(UiDesign.createPillRippleOverlay(p.ripple, cardRadius));
            card.setClipToOutline(true);
            card.setElevation(AndroidHelpers.dp(activity, 8));
            card.setClickable(true);
            card.setFocusable(true);

            int restartFill = ContrastGuard.ensureContrast(p.tokens.successGreen, Color.WHITE, ContrastGuard.MIN_TEXT_CONTRAST);
            int badgeColor = isRestartMode ? restartFill : p.accentBlue;
            int badgeIconFg = isRestartMode ? ContrastGuard.bestOnColor(restartFill) : p.tokens.onAccentText;
            int iconType = isRestartMode ? UiVectorIcons.ICON_RESTART : UiVectorIcons.ICON_UPDATE;
            ImageView iconIv = new ImageView(activity);
            iconIv.setImageDrawable(UiDesign.badgeDrawable(p, badgeColor, AndroidHelpers.dp(activity, 10), iconType, badgeIconFg));
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 34), AndroidHelpers.dp(activity, 34));
            if (rtl) {
                iconLp.leftMargin = AndroidHelpers.dp(activity, 10);
            } else {
                iconLp.rightMargin = AndroidHelpers.dp(activity, 10);
            }
            card.addView(iconIv, iconLp);

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

            TextView titleTv = new TextView(activity);
            titleTv.setText(title);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            titleTv.setTypeface(mediumTf);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(titleTv);

            if (!TextUtils.isEmpty(subtitle)) {
                TextView subTv = new TextView(activity);
                subTv.setText(subtitle);
                subTv.setTextColor(p.textSecondary);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                subTv.setMaxLines(2);
                subTv.setEllipsize(TextUtils.TruncateAt.END);
                subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                subLp.topMargin = AndroidHelpers.dp(activity, 1.5f);
                textCol.addView(subTv, subLp);
            }

            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                textLp.leftMargin = AndroidHelpers.dp(activity, 8);
            } else {
                textLp.rightMargin = AndroidHelpers.dp(activity, 8);
            }
            card.addView(textCol, textLp);

            Runnable triggerAction = () -> {
                animateDismiss(card, root, null);
                if (onPrimaryClick != null) {
                    onPrimaryClick.run();
                }
            };

            int ctaFg = isRestartMode ? ContrastGuard.bestOnColor(restartFill) : p.tokens.onAccentText;
            TextView ctaBtn = new TextView(activity);
            ctaBtn.setText(actionLabel);
            ctaBtn.setTextColor(ctaFg);
            ctaBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            ctaBtn.setTypeface(mediumTf);
            ctaBtn.setSingleLine(true);
            ctaBtn.setEllipsize(android.text.TextUtils.TruncateAt.END);
            ctaBtn.setGravity(Gravity.CENTER);
            ctaBtn.setMinimumHeight(AndroidHelpers.dp(activity, 40));
            ctaBtn.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));
            float ctaRadius = AndroidHelpers.dp(activity, p.usesFloatingChrome ? 12f : 10f);
            final android.graphics.drawable.Drawable ctaBg;
            if (isRestartMode) {
                GradientDrawable solidBg = new GradientDrawable();
                solidBg.setColor(badgeColor);
                solidBg.setCornerRadius(ctaRadius);
                ctaBg = solidBg;
            } else {
                ctaBg = UiDesign.createPrimaryButtonDrawable(p, ctaRadius);
            }
            GradientDrawable ctaMask = new GradientDrawable();
            ctaMask.setColor(Color.WHITE);
            ctaMask.setCornerRadius(ctaRadius);
            ctaBtn.setBackground(ctaBg);
            ctaBtn.setForeground(new RippleDrawable(
                    ColorStateList.valueOf(ContrastGuard.withAlpha(ctaFg, 48)), null, ctaMask));
            UiDesign.attachPressScale(ctaBtn);
            ctaBtn.setOnClickListener(v -> triggerAction.run());

            LinearLayout.LayoutParams ctaLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rtl) {
                ctaLp.leftMargin = AndroidHelpers.dp(activity, 6);
            } else {
                ctaLp.rightMargin = AndroidHelpers.dp(activity, 6);
            }
            card.addView(ctaBtn, ctaLp);

            ImageView closeBtn = UiDesign.createCloseCircleButton(
                    activity, p, () -> animateDismiss(card, root, onDismiss));
            closeBtn.setContentDescription(Translator.get(Keys.Cancel));
            int closeSize = AndroidHelpers.dp(activity, 40);
            int closePad = AndroidHelpers.dp(activity, 10);
            closeBtn.setPadding(closePad, closePad, closePad, closePad);
            card.addView(closeBtn, new LinearLayout.LayoutParams(closeSize, closeSize));

            card.setOnClickListener(v -> triggerAction.run());

            int statusH = getTopInset(activity, root);
            FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
            cardLp.leftMargin = AndroidHelpers.dp(activity, 12);
            cardLp.rightMargin = AndroidHelpers.dp(activity, 12);
            cardLp.topMargin = statusH + AndroidHelpers.dp(activity, 10);

            root.addView(card, cardLp);
            BANNER_KEYS.put(card, bannerKey);
            card.bringToFront();

            card.setTranslationY(-AndroidHelpers.dp(activity, 90));
            card.setAlpha(0f);
            card.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void bringToFrontIfShown(Activity activity) {
        if (activity == null) return;
        try {
            ViewGroup root = activity.findViewById(android.R.id.content);
            if (root == null) return;
            View banner = root.findViewWithTag(BANNER_TAG);
            if (banner != null) {
                banner.bringToFront();
            }
        } catch (Throwable ignored) {}
    }

    private static void animateDismiss(View banner, ViewGroup root, Runnable onDismiss) {
        if (banner == null || banner.getParent() != root) return;
        BANNER_KEYS.remove(banner);
        DISMISSING_BANNERS.put(banner, Boolean.TRUE);
        banner.animate().withEndAction(null).cancel();
        banner.animate()
                .translationY(-AndroidHelpers.dp(banner.getContext(), 90))
                .alpha(0f)
                .setDuration(170)
                .setInterpolator(new AccelerateInterpolator(1.5f))
                .withEndAction(() -> {
                    DISMISSING_BANNERS.remove(banner);
                    if (banner.getParent() == root) {
                        root.removeView(banner);
                    }
                    if (onDismiss != null) {
                        onDismiss.run();
                    }
                })
                .start();
    }

    private static int getTopInset(Activity activity, View root) {
        try {
            if (root != null) {
                WindowInsets insets = root.getRootWindowInsets();
                if (insets != null) {
                    @SuppressWarnings("deprecation")
                    int top = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                            ? insets.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top
                            : insets.getSystemWindowInsetTop();
                    if (top > 0) return top;
                }
            }
        } catch (Throwable ignored) {
        }
        int id = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? activity.getResources().getDimensionPixelSize(id) : AndroidHelpers.dp(activity, 24);
    }

}
