package com.magiii.televipnext.settings;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.lang.ref.WeakReference;

/**
 * Adds a pinned {@code TeleVip Next} pill badge in the top-start corner of Telegram's Intro
 * screen (outside the swipeable {@code ViewPager}) so users on both LSPosed and Standalone
 * builds can open TeleVip Next directly from any Intro page without mutating Telegram's title text.
 */
public final class IntroEntryBadgeHook {

    static final String BADGE_LABEL = "TeleVip Next";

    private static final int TAG_BADGE_VIEW = 0x5456_6301;
    private static final int TAG_BADGE_IS_LIGHT = 0x5456_6302;
    private static final int MAX_LAYOUT_RETRIES = 12;

    private static WeakReference<ViewTreeObserver.OnGlobalLayoutListener> activeListenerRef;
    private static WeakReference<View> activeBadgeRef;

    private IntroEntryBadgeHook() {}

    /**
     * Pure-Java visibility gate: show the Intro badge only when logged out and stealth mode is off.
     */
    public static boolean shouldShowBadge(boolean hasActiveAccount, boolean stealthHidden) {
        return !hasActiveAccount && !stealthHidden;
    }

    /**
     * Pure-Java heuristic matching Intro title headings (official Telegram and forks) while
     * skipping clickable buttons, subtitles, and blank text views.
     */
    public static boolean isCandidateIntroTitle(
            CharSequence text, boolean clickable, float textSizePx, float minTitleSizePx) {
        return text != null && !clickable && textSizePx >= minTitleSizePx && text.toString().trim().length() > 0;
    }

    /**
     * Pure-Java luminance check choosing light or dark badge styling from an Intro title color.
     */
    public static boolean isLightIntroFromTitleColor(int titleTextColor) {
        int r = (titleTextColor >> 16) & 0xFF;
        int g = (titleTextColor >> 8) & 0xFF;
        int b = titleTextColor & 0xFF;
        double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        return luminance < 0.5;
    }

    /**
     * Computes badge top margin aligned vertically with the top-right theme toggle button when
     * available, otherwise falls back to {@code fallbackTopPx}.
     */
    public static int computeBadgeTopMargin(
            int themeBtnTopPx, int themeBtnHeightPx, int badgeHeightPx, int fallbackTopPx) {
        if (themeBtnHeightPx > 0 && themeBtnTopPx >= 0) {
            return Math.max(0, themeBtnTopPx + (themeBtnHeightPx - badgeHeightPx) / 2);
        }
        return Math.max(0, fallbackTopPx);
    }

    /**
     * Pure-Java color tokens for the Intro badge in light or dark mode.
     *
     * @return {@code [bgColor, strokeColor, textColor]}
     */
    public static int[] resolveBadgeColors(boolean light) {
        if (light) {
            return new int[]{
                    0x1A229ED9,
                    0x48229ED9,
                    0xFF1B7FB3
            };
        }
        return new int[]{
                0x2E5AC8FA,
                0x605AC8FA,
                0xFF69CEFF
        };
    }

    public static void tryAttachToActivity(Activity activity) {
        if (activity == null) return;
        try {
            boolean activeAccount = hasActiveTelegramAccount();
            boolean stealthHidden = ModuleEntryStealth.isHidden();
            if (!shouldShowBadge(activeAccount, stealthHidden)) {
                Window window = activity.getWindow();
                View decor = window != null ? window.getDecorView() : null;
                if (decor != null) {
                    detachExistingListener(decor);
                }
                if (stealthHidden) {
                    View active = activeBadgeRef != null ? activeBadgeRef.get() : null;
                    if (active != null && active.isAttachedToWindow()) {
                        active.setVisibility(View.GONE);
                    }
                }
                return;
            }

            Window window = activity.getWindow();
            if (window == null) return;
            final View decor = window.getDecorView();
            if (decor == null) return;

            decor.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (!shouldShowBadge(hasActiveTelegramAccount(), ModuleEntryStealth.isHidden())) return;
                if (attachBadgeIfIntroPresent(activity, decor)) {
                    return;
                }
                scheduleLayoutRetry(activity, decor);
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Live-updates the active Intro badge visibility after toggling {@code HideModuleEntry}.
     */
    public static void refreshActiveBadgeVisibility() {
        boolean hidden = ModuleEntryStealth.isHidden();
        View badge = activeBadgeRef != null ? activeBadgeRef.get() : null;
        if (badge != null && badge.isAttachedToWindow()) {
            badge.setVisibility(hidden ? View.GONE : View.VISIBLE);
        } else if (!hidden) {
            tryAttachToActivity(Utils.getCurrentActivity());
        }
    }

    private static boolean hasActiveTelegramAccount() {
        try {
            return UserConfig.getUserConfig().getClientUserId() > 0L;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void scheduleLayoutRetry(Activity activity, View decor) {
        ViewTreeObserver vto = decor.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) return;
        detachExistingListener(decor);

        final int[] attempts = {0};
        final ViewTreeObserver.OnGlobalLayoutListener[] holder = new ViewTreeObserver.OnGlobalLayoutListener[1];
        ViewTreeObserver.OnGlobalLayoutListener listener = () -> {
            attempts[0]++;
            if (activity.isFinishing() || activity.isDestroyed()
                    || !shouldShowBadge(hasActiveTelegramAccount(), ModuleEntryStealth.isHidden())) {
                removeListener(decor, holder[0]);
                return;
            }
            boolean attached = false;
            try {
                attached = attachBadgeIfIntroPresent(activity, decor);
            } catch (Throwable t) {
                Logger.e(t);
            }
            if (attached || attempts[0] >= MAX_LAYOUT_RETRIES || findIntroScrollView(decor) == null) {
                removeListener(decor, holder[0]);
            }
        };
        holder[0] = listener;
        activeListenerRef = new WeakReference<>(listener);
        vto.addOnGlobalLayoutListener(listener);
    }

    private static void detachExistingListener(View decor) {
        WeakReference<ViewTreeObserver.OnGlobalLayoutListener> ref = activeListenerRef;
        if (ref == null) return;
        ViewTreeObserver.OnGlobalLayoutListener prev = ref.get();
        if (prev != null) {
            removeListener(decor, prev);
        }
        activeListenerRef = null;
    }

    private static void removeListener(View decor, ViewTreeObserver.OnGlobalLayoutListener listener) {
        if (decor == null || listener == null) return;
        try {
            ViewTreeObserver vto = decor.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.removeOnGlobalLayoutListener(listener);
            }
        } catch (Throwable ignored) {}
    }

    private static void removePreDrawListener(
            View v1, View v2, ViewTreeObserver.OnPreDrawListener listener) {
        if (listener == null) return;
        removePreDrawFromView(v1, listener);
        removePreDrawFromView(v2, listener);
    }

    private static void removePreDrawFromView(View view, ViewTreeObserver.OnPreDrawListener listener) {
        if (view == null || listener == null) return;
        try {
            ViewTreeObserver vto = view.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.removeOnPreDrawListener(listener);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean attachBadgeIfIntroPresent(Activity activity, View decor) {
        ScrollView introScroll = findIntroScrollView(decor);
        if (introScroll == null || introScroll.getChildCount() == 0) return false;
        View firstChild = introScroll.getChildAt(0);
        if (!(firstChild instanceof FrameLayout)) return false;
        FrameLayout introRoot = (FrameLayout) firstChild;

        View existing = introRoot.findViewWithTag(TAG_BADGE_VIEW);
        if (existing != null) {
            activeBadgeRef = new WeakReference<>(existing);
            if (ModuleEntryStealth.isHidden()) {
                existing.setVisibility(View.GONE);
                return true;
            }
            existing.setVisibility(View.VISIBLE);
            refreshBadgeStyleIfNeeded(existing, introRoot, null);
            return true;
        }

        View themeBtn = findTopRightThemeButton(introRoot);
        TextView titleSample = findTitleTextSample(introRoot);
        boolean isLight = titleSample != null
                ? isLightIntroFromTitleColor(titleSample.getCurrentTextColor())
                : true;

        int badgeHeightPx = dp(introRoot, 34f);
        int fallbackTopPx = resolveStatusBarHeight(activity) + dp(introRoot, 14f);
        int topMargin = computeBadgeTopMargin(
                themeBtn != null ? themeBtn.getTop() : -1,
                themeBtn != null ? themeBtn.getHeight() : 0,
                badgeHeightPx,
                fallbackTopPx);

        LinearLayout badge = buildBadgeView(introRoot, isLight, badgeHeightPx);
        badge.setTag(TAG_BADGE_VIEW);
        badge.setTag(TAG_BADGE_IS_LIGHT, Boolean.valueOf(isLight));
        badge.setOnClickListener(v -> {
            SettingsController sc = SettingsManager.getSettingsController();
            if (sc != null) {
                sc.openView();
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, badgeHeightPx, Gravity.TOP | Gravity.START);
        lp.setMarginStart(dp(introRoot, 16f));
        lp.topMargin = topMargin;
        introRoot.addView(badge, lp);
        activeBadgeRef = new WeakReference<>(badge);

        attachThemeSyncListener(badge, introRoot, themeBtn, badgeHeightPx, fallbackTopPx, titleSample);
        Logger.l("IntroEntryBadgeHook: attached pinned TeleVip Next badge on Intro screen");
        return true;
    }

    private static LinearLayout buildBadgeView(View anchor, boolean isLight, int badgeHeightPx) {
        LinearLayout pill = new LinearLayout(anchor.getContext());
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setMinimumHeight(badgeHeightPx);
        pill.setPadding(dp(anchor, 9f), 0, dp(anchor, 12f), 0);
        pill.setClickable(true);
        pill.setFocusable(true);
        pill.setContentDescription(BADGE_LABEL);

        ImageView icon = new ImageView(anchor.getContext());
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(anchor, 18f), dp(anchor, 18f));
        iconLp.setMarginEnd(dp(anchor, 6f));
        pill.addView(icon, iconLp);

        TextView label = new TextView(anchor.getContext());
        label.setText(BADGE_LABEL);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setSingleLine(true);
        pill.addView(label);

        UiDesign.attachPressScale(pill);
        applyBadgePalette(pill, icon, label, isLight, badgeHeightPx);
        return pill;
    }

    private static void applyBadgePalette(
            LinearLayout pill, ImageView icon, TextView label, boolean isLight, int badgeHeightPx) {
        int[] colors = resolveBadgeColors(isLight);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(badgeHeightPx / 2f);
        bg.setColor(colors[0]);
        bg.setStroke(Math.max(1, dp(pill, 1f)), colors[1]);
        pill.setBackground(bg);

        int rippleColor = Color.argb(isLight ? 36 : 52, 42, 171, 238);
        pill.setForeground(UiDesign.createPillRippleOverlay(rippleColor, badgeHeightPx / 2f));

        UiDesign.Palette palette = UiDesign.Palette.of(isLight);
        icon.setImageDrawable(UiDesign.brandEmblemDrawable(palette, dp(pill, 5f)));
        label.setTextColor(colors[2]);
    }

    private static void refreshBadgeStyleIfNeeded(
            View badge, ViewGroup introRoot, WeakReference<?>[] titleRef) {
        if (!(badge instanceof LinearLayout)) return;
        LinearLayout pill = (LinearLayout) badge;
        if (pill.getChildCount() < 2) return;
        View c0 = pill.getChildAt(0);
        View c1 = pill.getChildAt(1);
        if (!(c0 instanceof ImageView) || !(c1 instanceof TextView)) return;

        TextView titleSample = null;
        if (titleRef != null && titleRef[0] != null) {
            Object cached = titleRef[0].get();
            if (cached instanceof TextView && ((TextView) cached).isAttachedToWindow()) {
                titleSample = (TextView) cached;
            }
        }
        if (titleSample == null) {
            titleSample = findTitleTextSample(introRoot);
            if (titleRef != null && titleSample != null) {
                titleRef[0] = new WeakReference<>(titleSample);
            }
        }
        if (titleSample == null) return;
        boolean isLight = isLightIntroFromTitleColor(titleSample.getCurrentTextColor());
        Boolean lastLight = (Boolean) pill.getTag(TAG_BADGE_IS_LIGHT);
        if (lastLight == null || lastLight.booleanValue() != isLight) {
            pill.setTag(TAG_BADGE_IS_LIGHT, Boolean.valueOf(isLight));
            applyBadgePalette(pill, (ImageView) c0, (TextView) c1, isLight, Math.max(dp(pill, 34f), pill.getHeight()));
        }
    }

    private static void attachThemeSyncListener(
            LinearLayout badge,
            FrameLayout introRoot,
            View themeBtn,
            int badgeHeightPx,
            int fallbackTopPx,
            TextView initialTitleSample) {
        ViewTreeObserver vto = badge.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) return;
        final WeakReference<?>[] titleRef = {
                initialTitleSample != null ? new WeakReference<>(initialTitleSample) : null
        };
        final ViewTreeObserver.OnPreDrawListener[] holder = new ViewTreeObserver.OnPreDrawListener[1];
        ViewTreeObserver.OnPreDrawListener preDraw = () -> {
            if (!badge.isAttachedToWindow()) {
                removePreDrawListener(badge, introRoot, holder[0]);
                return true;
            }
            if (badge.getVisibility() != View.VISIBLE) {
                return true;
            }
            refreshBadgeStyleIfNeeded(badge, introRoot, titleRef);
            if (themeBtn != null && themeBtn.getHeight() > 0
                    && badge.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                int targetTop = computeBadgeTopMargin(
                        themeBtn.getTop(), themeBtn.getHeight(), badgeHeightPx, fallbackTopPx);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) badge.getLayoutParams();
                if (lp.topMargin != targetTop) {
                    lp.topMargin = targetTop;
                    badge.setLayoutParams(lp);
                }
            }
            return true;
        };
        holder[0] = preDraw;
        vto.addOnPreDrawListener(preDraw);
        badge.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {}

            @Override
            public void onViewDetachedFromWindow(View v) {
                removePreDrawListener(v, introRoot, preDraw);
            }
        });
    }

    private static ScrollView findIntroScrollView(View view) {
        if (view == null) return null;
        if (view instanceof ScrollView && containsTextureView((ViewGroup) view)) {
            return (ScrollView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                ScrollView found = findIntroScrollView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean containsTextureView(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof TextureView) {
                return true;
            }
            if (child instanceof ViewGroup && containsTextureView((ViewGroup) child)) {
                return true;
            }
        }
        return false;
    }

    private static View findTopRightThemeButton(ViewGroup introRoot) {
        int rootW = introRoot.getWidth();
        for (int i = 0; i < introRoot.getChildCount(); i++) {
            View child = introRoot.getChildAt(i);
            if (!(child instanceof FrameLayout)) continue;
            if (!child.isClickable()) continue;
            if (child.getWidth() > 0 && child.getHeight() > 0
                    && child.getTop() < dp(introRoot, 140f)
                    && (rootW <= 0 || child.getLeft() > rootW / 2)) {
                return child;
            }
        }
        return null;
    }

    private static TextView findTitleTextSample(ViewGroup root) {
        float minTitlePx = dp(root, 20f);
        TextView[] fallback = new TextView[1];
        TextView exact = findTitleTextSampleRecursive(root, minTitlePx, fallback);
        return exact != null ? exact : fallback[0];
    }

    private static TextView findTitleTextSampleRecursive(
            ViewGroup root, float minTitlePx, TextView[] fallback) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (Integer.valueOf(TAG_BADGE_VIEW).equals(child.getTag())) {
                continue;
            }
            if (child instanceof TextView) {
                TextView tv = (TextView) child;
                if (isCandidateIntroTitle(tv.getText(), tv.isClickable(), tv.getTextSize(), minTitlePx)) {
                    if ("Telegram".equalsIgnoreCase(tv.getText().toString().trim())) {
                        return tv;
                    }
                    if (fallback[0] == null) {
                        fallback[0] = tv;
                    }
                }
            } else if (child instanceof ViewGroup) {
                TextView exact = findTitleTextSampleRecursive((ViewGroup) child, minTitlePx, fallback);
                if (exact != null) return exact;
            }
        }
        return null;
    }

    private static int resolveStatusBarHeight(Activity activity) {
        int resId = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return resId > 0 ? activity.getResources().getDimensionPixelSize(resId) : 0;
    }

    private static int dp(View view, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, view.getResources().getDisplayMetrics()));
    }
}
