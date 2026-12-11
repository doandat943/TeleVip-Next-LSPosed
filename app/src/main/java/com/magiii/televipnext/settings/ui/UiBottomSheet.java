package com.magiii.televipnext.settings.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.language.Translator;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared bottom sheet scaffold featuring:
 * <ul>
 *     <li>Stable fixed-height mode (eliminates jarring height jumps across tabs, search, and sub-pages)
 *         alongside natural fit-content mode for compact single-screen sheets.</li>
 *     <li>First-class swipeable tabbed pages ({@link #setupTabs}) with pinned {@link UiDesign.SegmentedTabBar},
 *         independent per-tab {@link ScrollView} state, 1:1 horizontal swipe synced to the tab thumb,
 *         and tap-active-tab scroll-to-top.</li>
 *     <li>Fluid iOS-inspired motion: Apple drawer curve, interruptible drag, upward rubber-banding
 *         with bottom apron (never exposing bottom gaps), velocity-handed-off spring snap-back,
 *         and interactive leading-edge swipe-back for pushed sub-pages ({@link #pushPage}/{@link #popPage}).</li>
 *     <li>Scroll-edge hairline separator that fades in only while content scrolls beneath fixed chrome,
 *         live navigation/IME inset sync, and automatic soft-keyboard dismissal.</li>
 * </ul>
 */
public final class UiBottomSheet {

    private static final Interpolator DRAWER_INTERPOLATOR = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    private static final float SPRING_OMEGA = 19.6f; // ~0.32s response
    private static final float PARALLAX_RATIO = 0.26f;

    public interface OnTabChangedListener {
        void onTabChanged(int index);
    }

    /**
     * Controller returned by {@link #setupTabs(String[], int)} providing independent per-tab
     * content containers, programmatic tab switching, and scroll-to-top.
     */
    public static final class TabController {
        public final UiDesign.SegmentedTabBar tabBar;
        public final LinearLayout[] pages;
        private final HorizontalTabPager pager;

        TabController(UiDesign.SegmentedTabBar tabBar, LinearLayout[] pages, HorizontalTabPager pager) {
            this.tabBar = tabBar;
            this.pages = pages;
            this.pager = pager;
        }

        public int getCurrentIndex() {
            return pager.currentTab;
        }

        public void selectTab(int index, boolean animate) {
            pager.selectTab(index, animate, true);
        }

        public void setOnTabChangedListener(OnTabChangedListener listener) {
            pager.onTabChanged = listener;
        }

        public void scrollCurrentTabToTop() {
            pager.scrollTabToTop(pager.currentTab);
        }

        public int getScrollY(int index) {
            if (index < 0 || index >= pager.scrollViews.length) return 0;
            return pager.scrollViews[index].getScrollY();
        }

        public void restoreScrollY(int index, int scrollY) {
            if (index < 0 || index >= pager.scrollViews.length || scrollY <= 0) return;
            final ScrollView sv = pager.scrollViews[index];
            sv.post(() -> sv.scrollTo(0, scrollY));
        }
    }

    public final Dialog dialog;
    public final LinearLayout content;

    private final FrameLayout scrim;
    private final DragSheetLayout dragSheet;
    private final View grabHandle;
    private final FrameLayout pageContainer;
    private final ImageView backBtn;
    private final ImageView closeBtn;
    private final TextView titleTv;
    private final TextView subTv;

    private final Activity activity;
    private UiDesign.Palette palette;
    private final SheetDialog sheetDialog;
    private final ColorDrawable scrimBg;
    private final int apronPx;
    private final int maxSheetH;
    private boolean rtl;
    private boolean fixedHeight = false;
    private int subPageHeightPx = 0;

    private final List<PageEntry> pageStack = new ArrayList<>();
    private final PageEntry rootPage;

    private ScrollView activeScrollView;
    private int maxScrimAlpha;
    private int appliedNavInsetBottom = -1;
    private int appliedImeInsetBottom = -1;
    private boolean keyboardInsetsEnabled = false;
    private TextView attachedToastView;
    private ValueAnimator activeAnimator;
    private ValueAnimator pageAnimator;
    private Runnable pendingAfterPop;
    private boolean dismissing;
    private boolean pageTransitioning;

    private static final class PageEntry {
        String title;
        String subtitle;
        final LinearLayout rootView;
        final LinearLayout pinnedBox;
        final View scrollHairline;
        ScrollView scrollView;
        final LinearLayout content;
        final View footerHairline;
        final LinearLayout footerBox;
        HorizontalTabPager tabPager;
        UiDesign.SegmentedTabBar tabBarView;
        final Runnable onPop;
        boolean popRan;

        PageEntry(
                String title,
                String subtitle,
                LinearLayout rootView,
                LinearLayout pinnedBox,
                View scrollHairline,
                ScrollView scrollView,
                LinearLayout content,
                View footerHairline,
                LinearLayout footerBox,
                Runnable onPop) {
            this.title = title;
            this.subtitle = subtitle;
            this.rootView = rootView;
            this.pinnedBox = pinnedBox;
            this.scrollHairline = scrollHairline;
            this.scrollView = scrollView;
            this.content = content;
            this.footerHairline = footerHairline;
            this.footerBox = footerBox;
            this.onPop = onPop;
        }

        boolean hasPinnedFooter() {
            return footerBox != null && footerBox.getVisibility() == View.VISIBLE;
        }

        void applyFooterBottomPadding(int hPadPx, int topPadPx, int bottomPadPx) {
            if (footerBox != null) {
                footerBox.setPadding(hPadPx, topPadPx, hPadPx, bottomPadPx);
            }
        }

        ScrollView getCurrentScrollView() {
            if (tabPager != null) {
                return tabPager.getActiveScrollView();
            }
            return scrollView;
        }

        void applyContentBottomPadding(int hPadPx, int topPadPx, int bottomPadPx) {
            if (tabPager != null) {
                for (LinearLayout col : tabPager.tabContents) {
                    col.setPadding(hPadPx, topPadPx, hPadPx, bottomPadPx);
                }
            } else if (content != null) {
                content.setPadding(hPadPx, topPadPx, hPadPx, bottomPadPx);
            }
        }

        void syncHairline(int fadeDistPx) {
            ScrollView sv = getCurrentScrollView();
            int sy = sv != null ? sv.getScrollY() : 0;
            scrollHairline.setAlpha(computeScrollEdgeAlpha(sy, fadeDistPx));
        }

        void runPopOnce() {
            if (!popRan && onPop != null) {
                popRan = true;
                onPop.run();
            }
        }
    }

    private UiBottomSheet(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String title,
            String subtitle,
            float maxHeightRatio,
            int maxHeightDp) {
        this.activity = activity;
        this.palette = p;
        this.rtl = Translator.isRtl();
        this.apronPx = dp(activity, 36);
        this.sheetDialog = new SheetDialog(activity, this);
        this.dialog = sheetDialog;

        this.scrimBg = new ColorDrawable(Color.TRANSPARENT);
        this.scrim = new FrameLayout(activity);
        this.scrim.setLayoutDirection(this.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        this.scrim.setClipToPadding(true);
        this.scrim.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        this.scrim.setBackground(scrimBg);
        this.scrim.setOnClickListener(v -> dismiss());

        int screenH = activity.getResources().getDisplayMetrics().heightPixels;
        this.maxSheetH = Math.min((int) (screenH * maxHeightRatio), dp(activity, maxHeightDp));
        float topRadius = dp(activity, p.sheetTopRadiusDp);

        this.dragSheet = new DragSheetLayout(activity, this.maxSheetH);
        dragSheet.setOrientation(LinearLayout.VERTICAL);
        dragSheet.setClickable(true);
        dragSheet.setPadding(0, 0, 0, apronPx);
        dragSheet.setBackground(UiDesign.createAuroraBackground(p));
        dragSheet.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight() + Math.round(topRadius), topRadius);
            }
        });
        dragSheet.setClipToOutline(true);
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        sheetLp.bottomMargin = -apronPx;
        this.scrim.addView(dragSheet, sheetLp);

        // 1. Grab handle
        this.grabHandle = new View(activity);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(p.light ? Color.argb(46, 15, 23, 42) : Color.argb(60, 255, 255, 255));
        handleBg.setCornerRadius(dp(activity, 2));
        this.grabHandle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(activity, 36), dp(activity, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.topMargin = dp(activity, 10);
        handleLp.bottomMargin = dp(activity, 10);
        dragSheet.addView(this.grabHandle, handleLp);

        // 2. Top bar: [Back circle] [Title (+ optional Subtitle)] [Close circle]
        boolean hasSubtitle = !TextUtils.isEmpty(subtitle);
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topBarLp.setMargins(dp(activity, 14), 0, dp(activity, 14), dp(activity, hasSubtitle ? 10 : 8));
        dragSheet.addView(topBar, topBarLp);

        this.backBtn = UiDesign.createBackCircleButton(activity, p, this::popPage);
        this.backBtn.setVisibility(View.INVISIBLE);
        this.backBtn.setAlpha(0f);
        this.backBtn.setEnabled(false);
        topBar.addView(this.backBtn, new LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32)));

        if (hasSubtitle) {
            LinearLayout titleCol = new LinearLayout(activity);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            titleCol.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            colLp.leftMargin = dp(activity, 8);
            colLp.rightMargin = dp(activity, 8);

            this.titleTv = new TextView(activity);
            this.titleTv.setText(title);
            this.titleTv.setTextColor(p.textPrimary);
            this.titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
            this.titleTv.setTypeface(mediumTf);
            this.titleTv.setLetterSpacing(-0.015f);
            this.titleTv.setGravity(Gravity.CENTER);
            this.titleTv.setSingleLine(true);
            this.titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleCol.addView(this.titleTv);

            this.subTv = new TextView(activity);
            this.subTv.setText(subtitle);
            this.subTv.setTextColor(p.textMuted);
            this.subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            this.subTv.setTypeface(mediumTf);
            this.subTv.setGravity(Gravity.CENTER);
            this.subTv.setSingleLine(true);
            titleCol.addView(this.subTv);

            topBar.addView(titleCol, colLp);
        } else {
            this.titleTv = new TextView(activity);
            this.titleTv.setText(title);
            this.titleTv.setTextColor(p.textPrimary);
            this.titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
            this.titleTv.setTypeface(mediumTf);
            this.titleTv.setLetterSpacing(-0.015f);
            this.titleTv.setGravity(Gravity.CENTER);
            this.titleTv.setSingleLine(true);
            this.titleTv.setEllipsize(TextUtils.TruncateAt.END);
            this.subTv = null;
            topBar.addView(this.titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        this.closeBtn = UiDesign.createCloseCircleButton(activity, p, this::dismiss);
        topBar.addView(this.closeBtn, new LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32)));

        // 3. Page stack container (holds root page + any pushed sub-pages)
        this.pageContainer = new FrameLayout(activity);
        this.pageContainer.setClipChildren(true);
        dragSheet.addView(this.pageContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        this.rootPage = createPageEntry(title, subtitle, getNavBarHeight(activity), null);
        this.pageStack.add(this.rootPage);
        this.activeScrollView = this.rootPage.scrollView;
        this.content = this.rootPage.content;
        this.pageContainer.addView(this.rootPage.rootView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.scrim.setOnApplyWindowInsetsListener((v, insets) -> {
            int navBottom = insets.getInsets(WindowInsets.Type.systemBars()).bottom;
            int imeBottom = keyboardInsetsEnabled
                    ? insets.getInsets(WindowInsets.Type.ime()).bottom
                    : 0;
            if (navBottom != appliedNavInsetBottom || imeBottom != appliedImeInsetBottom) {
                appliedNavInsetBottom = navBottom;
                appliedImeInsetBottom = imeBottom;
                if (keyboardInsetsEnabled) {
                    this.scrim.setPadding(0, 0, 0, imeBottom);
                }
                int contentBottom = (keyboardInsetsEnabled && imeBottom > 0)
                        ? dp(activity, 14)
                        : (navBottom + dp(activity, 22));
                int footerBottom = (keyboardInsetsEnabled && imeBottom > 0)
                        ? dp(activity, 8)
                        : (navBottom + dp(activity, 12));
                int hPad = dp(activity, 14);
                int topPad = dp(activity, 6);
                for (PageEntry entry : pageStack) {
                    if (entry.hasPinnedFooter()) {
                        entry.applyContentBottomPadding(hPad, topPad, dp(activity, 12));
                        entry.applyFooterBottomPadding(hPad, dp(activity, 8), footerBottom);
                    } else {
                        entry.applyContentBottomPadding(hPad, topPad, contentBottom);
                    }
                }
                if (attachedToastView != null
                        && attachedToastView.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams toastLp = (FrameLayout.LayoutParams) attachedToastView.getLayoutParams();
                    toastLp.bottomMargin = (keyboardInsetsEnabled && imeBottom > 0)
                            ? dp(activity, 14)
                            : (navBottom + dp(activity, 20));
                    attachedToastView.setLayoutParams(toastLp);
                }
            }
            return insets;
        });
    }

    public static UiBottomSheet create(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String title,
            float maxHeightRatio,
            int maxHeightDp) {
        return new UiBottomSheet(activity, p, mediumTf, title, null, maxHeightRatio, maxHeightDp);
    }

    public static UiBottomSheet create(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String title,
            String subtitle,
            float maxHeightRatio,
            int maxHeightDp) {
        return new UiBottomSheet(activity, p, mediumTf, title, subtitle, maxHeightRatio, maxHeightDp);
    }

    /**
     * Locks the sheet height to its configured {@code maxHeight} detent so dynamic content changes
     * (tab switches, live search filtering, collapsible sections, or sub-page pushes) never cause
     * the sheet top edge to jump vertically.
     */
    public UiBottomSheet setFixedHeight(boolean fixed) {
        if (this.fixedHeight != fixed) {
            this.fixedHeight = fixed;
            dragSheet.requestLayout();
        }
        return this;
    }

    public void enableKeyboardInsets() {
        this.keyboardInsetsEnabled = true;
    }

    public void refreshLayoutDirection() {
        this.rtl = Translator.isRtl();
        this.scrim.setLayoutDirection(this.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
    }

    /**
     * Re-themes the open bottom sheet in place (backdrop, corner radius, chrome buttons, hairlines,
     * and tab bar) without dismissing or flickering the window.
     */
    public void retheme(UiDesign.Palette newPalette) {
        if (newPalette == null) return;
        this.palette = newPalette;
        final float topRadius = dp(activity, newPalette.sheetTopRadiusDp);
        dragSheet.setBackground(UiDesign.createAuroraBackground(newPalette));
        dragSheet.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight() + Math.round(topRadius), topRadius);
            }
        });
        dragSheet.invalidateOutline();

        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(newPalette.light ? Color.argb(46, 15, 23, 42) : Color.argb(60, 255, 255, 255));
        handleBg.setCornerRadius(dp(activity, 2));
        grabHandle.setBackground(handleBg);

        titleTv.setTextColor(newPalette.textPrimary);
        if (subTv != null) {
            subTv.setTextColor(newPalette.textMuted);
        }
        UiDesign.styleHeaderCircleButton(backBtn, activity, newPalette, UiDesign.UiIcons.backArrow(newPalette.textSecondary));
        UiDesign.styleHeaderCircleButton(closeBtn, activity, newPalette, UiDesign.UiIcons.closeIcon(newPalette.textSecondary));

        for (PageEntry entry : pageStack) {
            if (entry.scrollHairline != null) entry.scrollHairline.setBackgroundColor(newPalette.divider);
            if (entry.footerHairline != null) entry.footerHairline.setBackgroundColor(newPalette.divider);
            if (entry.tabBarView != null) entry.tabBarView.applyPalette(newPalette);
        }
        if (attachedToastView != null) {
            attachedToastView.setBackground(UiDesign.createFloatingToastDrawable(newPalette, dp(activity, 20)));
        }
        UiDesign.applySheetSystemBarAppearance(dialog, newPalette.light);
    }

    public void setRootHeader(String title, String subtitle) {
        if (pageStack.isEmpty()) return;
        PageEntry root = pageStack.get(0);
        root.title = title;
        root.subtitle = subtitle;
        if (pageStack.size() == 1) {
            titleTv.setText(title);
            if (subTv != null) {
                if (TextUtils.isEmpty(subtitle)) {
                    subTv.setVisibility(View.GONE);
                } else {
                    subTv.setText(subtitle);
                    subTv.setVisibility(View.VISIBLE);
                }
            }
        }
    }

    /**
     * Pins a view above the root page's scrollable body (and above any {@link #setupTabs} tab bar).
     * Because pinned headers live inside the root page container, pushing a sub-page slides them
     * away smoothly with the root page rather than jumping vertically.
     */
    public void addPinnedHeader(View view, LinearLayout.LayoutParams lp) {
        if (view == null) return;
        rootPage.pinnedBox.setVisibility(View.VISIBLE);
        int insertIdx = rootPage.tabBarView != null
                ? rootPage.pinnedBox.indexOfChild(rootPage.tabBarView)
                : rootPage.pinnedBox.getChildCount();
        if (insertIdx < 0) insertIdx = rootPage.pinnedBox.getChildCount();
        if (lp != null) {
            rootPage.pinnedBox.addView(view, insertIdx, lp);
        } else {
            rootPage.pinnedBox.addView(view, insertIdx);
        }
    }

    /**
     * Pins a view below the root page's scrollable body (ideal for sticky action bars or multi-turn
     * follow-up input bars). Respects system navigation and IME insets automatically.
     */
    public void addPinnedFooter(View view, LinearLayout.LayoutParams lp) {
        if (view == null) return;
        rootPage.footerHairline.setVisibility(View.VISIBLE);
        rootPage.footerBox.setVisibility(View.VISIBLE);
        int navBottom = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        int footerBottom = (keyboardInsetsEnabled && appliedImeInsetBottom > 0)
                ? dp(activity, 8)
                : (navBottom + dp(activity, 12));
        rootPage.applyFooterBottomPadding(dp(activity, 14), dp(activity, 8), footerBottom);
        rootPage.applyContentBottomPadding(dp(activity, 14), dp(activity, 6), dp(activity, 12));
        if (lp != null) {
            rootPage.footerBox.addView(view, lp);
        } else {
            rootPage.footerBox.addView(view);
        }
    }

    /**
     * Returns whether the active scroll view is scrolled within {@code thresholdPx} of its bottom.
     */
    public boolean isNearBottom(int thresholdPx) {
        ScrollView sv = activeScrollView;
        if (sv == null || sv.getChildCount() == 0) return true;
        View child = sv.getChildAt(0);
        int maxScroll = Math.max(0, child.getHeight() - sv.getHeight());
        return (maxScroll - sv.getScrollY()) <= Math.max(0, thresholdPx);
    }

    /**
     * Scrolls the active scrollable pane to its bottom.
     */
    public void scrollToBottom(boolean smooth) {
        ScrollView sv = activeScrollView;
        if (sv == null || sv.getChildCount() == 0) return;
        sv.post(() -> {
            if (sv.getChildCount() == 0) return;
            int targetY = Math.max(0, sv.getChildAt(0).getHeight() - sv.getHeight());
            if (smooth) {
                sv.smoothScrollTo(0, targetY);
            } else {
                sv.scrollTo(0, targetY);
            }
        });
    }

    /**
     * Installs a pinned {@link UiDesign.SegmentedTabBar} and a swipeable multi-tab pager on the
     * root page. Automatically enables {@link #setFixedHeight(boolean) fixed height} so switching
     * tabs never jumps vertically, gives each tab its own independent {@link ScrollView}, and wires
     * 1:1 horizontal swipe + tap-active-tab scroll-to-top.
     */
    public TabController setupTabs(String[] titles, int initialIndex) {
        if (titles == null || titles.length == 0) {
            throw new IllegalArgumentException("Tab titles must not be empty");
        }
        setFixedHeight(true);

        int safeInitial = Math.max(0, Math.min(initialIndex, titles.length - 1));
        UiDesign.SegmentedTabBar tabBar = new UiDesign.SegmentedTabBar(activity, titles, palette, safeInitial);
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 40));
        tabLp.setMargins(dp(activity, 14), 0, dp(activity, 14), dp(activity, 10));
        rootPage.pinnedBox.setVisibility(View.VISIBLE);
        rootPage.pinnedBox.addView(tabBar, tabLp);
        rootPage.tabBarView = tabBar;

        // Replace rootPage's single ScrollView with the swipeable HorizontalTabPager
        if (rootPage.scrollView != null && rootPage.scrollView.getParent() == rootPage.rootView) {
            rootPage.rootView.removeView(rootPage.scrollView);
        }

        int bottomInset = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        int contentBottom = (keyboardInsetsEnabled && appliedImeInsetBottom > 0)
                ? dp(activity, 14)
                : (bottomInset + dp(activity, 22));

        HorizontalTabPager pager = new HorizontalTabPager(
                activity, titles.length, safeInitial, tabBar, contentBottom, rootPage.scrollHairline);
        rootPage.tabPager = pager;
        rootPage.scrollView = pager.getActiveScrollView();
        if (pageStack.size() == 1) {
            activeScrollView = rootPage.scrollView;
        }
        int insertAt = rootPage.rootView.indexOfChild(rootPage.footerHairline);
        LinearLayout.LayoutParams pagerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        if (insertAt >= 0) {
            rootPage.rootView.addView(pager, insertAt, pagerLp);
        } else {
            rootPage.rootView.addView(pager, pagerLp);
        }

        return new TabController(tabBar, pager.tabContents, pager);
    }

    /**
     * Slides a sub-page horizontally inside this same bottom sheet without spawning a stacked dialog.
     *
     * @return the vertical content container to populate for the pushed page, or {@code null} if
     *         the sheet is dismissing or currently mid-transition.
     */
    public LinearLayout pushPage(String pageTitle, Runnable onPop) {
        if (dismissing || pageTransitioning || pageStack.isEmpty()) {
            return null;
        }
        hideKeyboard();
        if (!fixedHeight && pageStack.size() == 1) {
            subPageHeightPx = Math.max(getVisibleSheetHeight(), Math.round(maxSheetH * 0.85f));
            dragSheet.requestLayout();
        }
        int navBottom = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        int contentBottom = (keyboardInsetsEnabled && appliedImeInsetBottom > 0)
                ? dp(activity, 14)
                : (navBottom + dp(activity, 22));
        PageEntry prev = pageStack.get(pageStack.size() - 1);
        PageEntry next = createPageEntry(pageTitle, null, Math.max(0, contentBottom - dp(activity, 22)), onPop);
        next.applyContentBottomPadding(dp(activity, 14), dp(activity, 6), contentBottom);
        pageStack.add(next);
        activeScrollView = next.getCurrentScrollView();
        pageContainer.addView(next.rootView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        float dir = rtl ? -1f : 1f;
        float w = pageContainer.getWidth() > 0 ? pageContainer.getWidth() : dp(activity, 360);
        slidePages(prev, next, dir * w, 0f, -dir * w * PARALLAX_RATIO, 1f, 0.88f, 260L, false);

        updateHeaderForTopPage(pageTitle, null, true);
        return next.content;
    }

    public boolean popPage() {
        return popPageThen(null);
    }

    /** Pops the current sub-page and runs {@code onComplete} immediately after the pop transition settles. */
    public boolean popPageThen(Runnable onComplete) {
        if (dismissing || pageTransitioning || pageStack.size() <= 1) {
            return false;
        }
        hideKeyboard();
        pendingAfterPop = onComplete;
        PageEntry outgoing = pageStack.remove(pageStack.size() - 1);
        PageEntry incoming = pageStack.get(pageStack.size() - 1);
        activeScrollView = incoming.getCurrentScrollView();

        float dir = rtl ? -1f : 1f;
        float w = pageContainer.getWidth() > 0 ? pageContainer.getWidth() : dp(activity, 360);
        float outStart = outgoing.rootView.getTranslationX();
        float inStart = -dir * w * PARALLAX_RATIO;
        slidePages(outgoing, incoming, inStart, outStart, dir * w, 0.88f, 1f, 210L, true);

        updateHeaderForTopPage(incoming.title, incoming.subtitle, pageStack.size() > 1);
        if (!fixedHeight && pageStack.size() == 1) {
            subPageHeightPx = 0;
        }
        return true;
    }

    private void slidePages(
            final PageEntry outgoing,
            final PageEntry incoming,
            final float incomingStartX,
            final float outgoingStartX,
            final float outgoingEndX,
            final float incomingStartAlpha,
            final float outgoingEndAlpha,
            long durationMs,
            final boolean removeOutgoingOnEnd) {
        cancelPageAnimator();
        pageTransitioning = true;

        if (pageStack.size() > 1) {
            // Only paint an opaque surface on the sliding sub-page during transitions so
            // it cleanly covers the parallax page underneath, then clear it once settled.
            PageEntry top = removeOutgoingOnEnd ? outgoing : incoming;
            top.rootView.setBackgroundColor(palette.baseBg);
        }

        incoming.rootView.setAlpha(incomingStartAlpha);
        incoming.rootView.setTranslationX(incomingStartX);
        incoming.rootView.setVisibility(View.VISIBLE);

        outgoing.rootView.setAlpha(1f);
        outgoing.rootView.setTranslationX(outgoingStartX);
        outgoing.rootView.setVisibility(View.VISIBLE);

        if (!areAnimationsEnabled()) {
            finishPageTransition(outgoing, incoming, outgoingEndX, removeOutgoingOnEnd);
            return;
        }

        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(durationMs);
        anim.setInterpolator(DRAWER_INTERPOLATOR);
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            incoming.rootView.setTranslationX(incomingStartX * (1f - t));
            incoming.rootView.setAlpha(incomingStartAlpha + (1f - incomingStartAlpha) * t);
            outgoing.rootView.setTranslationX(outgoingStartX + (outgoingEndX - outgoingStartX) * t);
            outgoing.rootView.setAlpha(1f + (outgoingEndAlpha - 1f) * t);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (pageAnimator == animation) {
                    pageAnimator = null;
                }
                finishPageTransition(outgoing, incoming, outgoingEndX, removeOutgoingOnEnd);
            }
        });
        pageAnimator = anim;
        anim.start();
    }

    private void finishPageTransition(
            PageEntry outgoing, PageEntry incoming, float outgoingEndX, boolean removeOutgoingOnEnd) {
        incoming.rootView.setTranslationX(0f);
        incoming.rootView.setAlpha(1f);
        incoming.rootView.setBackground(null);
        incoming.syncHairline(dp(activity, 14));
        outgoing.rootView.setTranslationX(outgoingEndX);
        outgoing.rootView.setBackground(null);
        if (removeOutgoingOnEnd) {
            pageContainer.removeView(outgoing.rootView);
            outgoing.runPopOnce();
            if (!fixedHeight && pageStack.size() == 1) {
                dragSheet.requestLayout();
            }
        } else {
            outgoing.rootView.setVisibility(View.INVISIBLE);
            outgoing.rootView.setAlpha(1f);
        }
        pageTransitioning = false;
        if (removeOutgoingOnEnd && pendingAfterPop != null) {
            Runnable cb = pendingAfterPop;
            pendingAfterPop = null;
            cb.run();
        }
    }

    private PageEntry createPageEntry(String title, String subtitle, int bottomInsetPx, Runnable onPop) {
        LinearLayout pageRoot = new LinearLayout(activity);
        pageRoot.setOrientation(LinearLayout.VERTICAL);

        LinearLayout pinnedBox = new LinearLayout(activity);
        pinnedBox.setOrientation(LinearLayout.VERTICAL);
        pinnedBox.setVisibility(View.GONE);
        pageRoot.addView(pinnedBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View hairline = new View(activity);
        hairline.setBackgroundColor(palette.divider);
        hairline.setAlpha(0f);
        pageRoot.addView(hairline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 0.75f))));

        final int fadeDist = dp(activity, 14);
        ScrollView sv = createStyledScrollView(activity, bottomInsetPx + dp(activity, 22), hairline, fadeDist);
        LinearLayout col = (LinearLayout) sv.getChildAt(0);
        pageRoot.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View footerHairline = new View(activity);
        footerHairline.setBackgroundColor(palette.divider);
        footerHairline.setVisibility(View.GONE);
        pageRoot.addView(footerHairline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 0.75f))));

        LinearLayout footerBox = new LinearLayout(activity);
        footerBox.setOrientation(LinearLayout.VERTICAL);
        footerBox.setVisibility(View.GONE);
        pageRoot.addView(footerBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return new PageEntry(title, subtitle, pageRoot, pinnedBox, hairline, sv, col, footerHairline, footerBox, onPop);
    }

    private ScrollView createStyledScrollView(
            Context ctx, int bottomPadPx, final View hairline, final int fadeDistPx) {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        sv.setClipToPadding(false);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(dp(ctx, 10));
        // Prevent lower-card EditTexts / selectable TextViews from stealing initial focus & scrolling past top cards
        sv.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        sv.setFocusable(true);
        sv.setFocusableInTouchMode(true);
        sv.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (hairline != null && v == activeScrollView) {
                hairline.setAlpha(computeScrollEdgeAlpha(scrollY, fadeDistPx));
            }
        });

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(ctx, 14), dp(ctx, 6), dp(ctx, 14), bottomPadPx);
        col.setFocusable(true);
        col.setFocusableInTouchMode(true);
        sv.addView(col, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private void updateHeaderForTopPage(String title, String subtitle, boolean showBack) {
        titleTv.animate().cancel();
        titleTv.setAlpha(0.35f);
        titleTv.setText(title);
        titleTv.animate().alpha(1f).setDuration(150).start();

        if (subTv != null) {
            if (TextUtils.isEmpty(subtitle)) {
                subTv.setVisibility(View.GONE);
            } else {
                subTv.setText(subtitle);
                subTv.setVisibility(View.VISIBLE);
            }
        }

        backBtn.animate().cancel();
        if (showBack) {
            backBtn.setVisibility(View.VISIBLE);
            backBtn.setEnabled(true);
            backBtn.setScaleX(0.85f);
            backBtn.setScaleY(0.85f);
            backBtn.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(160)
                    .withEndAction(null)
                    .start();
        } else {
            backBtn.setEnabled(false);
            backBtn.animate()
                    .alpha(0f)
                    .scaleX(0.85f)
                    .scaleY(0.85f)
                    .setDuration(150)
                    .withEndAction(() -> backBtn.setVisibility(View.INVISIBLE))
                    .start();
        }
    }

    private void runPendingPagePopCallbacks() {
        for (int i = pageStack.size() - 1; i >= 1; i--) {
            pageStack.get(i).runPopOnce();
        }
    }

    public void present(boolean light) {
        this.maxScrimAlpha = light ? 66 : 122;
        this.dismissing = false;
        dialog.setContentView(scrim);
        UiDesign.configureEdgeToEdgeSheetDialog(dialog, light);
        Window win = dialog.getWindow();
        if (win != null) {
            // Draw and fade our own edge-to-edge scrim in lockstep with sheet translation.
            win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setDimAmount(0f);
            win.setWindowAnimations(0);
            if (keyboardInsetsEnabled) {
                win.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                        | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            }
        }

        dragSheet.setAlpha(0f);
        dragSheet.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver vto = dragSheet.getViewTreeObserver();
                if (vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
                int visibleH = getVisibleSheetHeight();
                float startY = visibleH > 0 ? visibleH + dp(activity, 8) : dp(activity, 340);
                dragSheet.setAlpha(1f);
                setSheetOffset(startY);
                animateEnter(startY);
                return true;
            }
        });

        dialog.show();
        UiDesign.applySheetSystemBarAppearance(dialog, light);
        if (activeScrollView != null) {
            activeScrollView.requestFocus();
            activeScrollView.scrollTo(0, 0);
        }
    }

    public void dismiss() {
        animateDismiss(0f);
    }

    public TextView attachToastOverlay() {
        if (attachedToastView != null) {
            return attachedToastView;
        }
        TextView toastView = new TextView(activity);
        toastView.setTextColor(Color.WHITE);
        toastView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        toastView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        toastView.setPadding(dp(activity, 16), dp(activity, 9), dp(activity, 16), dp(activity, 9));
        toastView.setBackground(UiDesign.createFloatingToastDrawable(palette, dp(activity, 20)));
        toastView.setElevation(dp(activity, 6));
        toastView.setAlpha(0f);
        toastView.setVisibility(View.GONE);

        int navH = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        FrameLayout.LayoutParams toastLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        toastLp.bottomMargin = navH + dp(activity, 20);
        scrim.addView(toastView, toastLp);
        attachedToastView = toastView;
        return toastView;
    }

    public static void showToast(TextView tv, Handler handler, Runnable[] hideHolder, String text) {
        if (tv == null || handler == null || hideHolder == null) return;
        if (hideHolder[0] != null) {
            handler.removeCallbacks(hideHolder[0]);
        }
        int slidePx = dp(tv.getContext(), 12);
        tv.setText(text);
        tv.setVisibility(View.VISIBLE);
        tv.animate().cancel();
        tv.setTranslationY(slidePx);
        tv.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
        Runnable hide = () -> tv.animate()
                .alpha(0f)
                .translationY(slidePx)
                .setDuration(160)
                .withEndAction(() -> tv.setVisibility(View.GONE))
                .start();
        hideHolder[0] = hide;
        handler.postDelayed(hide, 1800);
    }

    private int getVisibleSheetHeight() {
        return Math.max(0, dragSheet.getHeight() - apronPx);
    }

    private void setSheetOffset(float translationY) {
        float minTy = -apronPx * 0.85f;
        float clamped = Math.max(minTy, translationY);
        dragSheet.setTranslationY(clamped);
        int alpha = computeScrimAlpha(maxScrimAlpha, clamped, getVisibleSheetHeight());
        scrimBg.setColor(Color.argb(alpha, 0, 0, 0));
    }

    private void setGrabHandleEngaged(boolean engaged) {
        grabHandle.animate().cancel();
        grabHandle.animate()
                .scaleX(engaged ? 1.18f : 1f)
                .alpha(engaged ? 1f : 0.78f)
                .setDuration(engaged ? 110 : 160)
                .setInterpolator(DRAWER_INTERPOLATOR)
                .start();
    }

    private void hideKeyboard() {
        try {
            View focused = dialog.getCurrentFocus();
            View tokenView = focused != null ? focused : dragSheet;
            if (tokenView != null && tokenView.getWindowToken() != null) {
                InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(tokenView.getWindowToken(), 0);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean areAnimationsEnabled() {
        try {
            return ValueAnimator.areAnimatorsEnabled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void animateEnter(float startY) {
        if (dismissing) return;
        cancelActiveAnimator();
        if (!areAnimationsEnabled()) {
            setSheetOffset(0f);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(startY, 0f);
        anim.setDuration(300);
        anim.setInterpolator(DRAWER_INTERPOLATOR);
        anim.addUpdateListener(a -> setSheetOffset((float) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (activeAnimator == animation) {
                    activeAnimator = null;
                }
            }
        });
        activeAnimator = anim;
        anim.start();
    }

    private void animateSnapBack(float velocityY) {
        if (dismissing) return;
        cancelActiveAnimator();
        final float startY = dragSheet.getTranslationY();
        if (Math.abs(startY) < 0.5f) {
            setSheetOffset(0f);
            return;
        }
        if (!areAnimationsEnabled()) {
            setSheetOffset(0f);
            return;
        }
        final float density = activity.getResources().getDisplayMetrics().density;
        final float clampedVel = Math.max(-4500f * density, Math.min(4500f * density, velocityY));
        // Subtle elastic settle only when velocity or upward rubber-band carried momentum; critically damped otherwise
        final float zeta = (startY < 0f || Math.abs(clampedVel) > 320f * density) ? 0.88f : 1.0f;
        final float settleSec = 0.42f;

        ValueAnimator anim = ValueAnimator.ofFloat(0f, settleSec);
        anim.setDuration(Math.round(settleSec * 1000f));
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            float tSec = (float) a.getAnimatedValue();
            float y = evaluateSpring(startY, clampedVel, tSec, SPRING_OMEGA, zeta);
            setSheetOffset(y);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (activeAnimator == animation) {
                    activeAnimator = null;
                    setSheetOffset(0f);
                }
            }
        });
        activeAnimator = anim;
        anim.start();
    }

    private void animateDismiss(float velocityY) {
        if (dismissing) return;
        dismissing = true;
        pageTransitioning = false;
        hideKeyboard();
        cancelActiveAnimator();
        cancelPageAnimator();
        int visibleH = getVisibleSheetHeight();
        if (visibleH <= 0 || !dialog.isShowing() || activity.isFinishing() || activity.isDestroyed()) {
            sheetDialog.superDismiss();
            return;
        }
        if (!areAnimationsEnabled()) {
            sheetDialog.superDismiss();
            return;
        }
        float currentTy = Math.max(0f, dragSheet.getTranslationY());
        float targetTy = visibleH + dp(activity, 8);
        float remaining = Math.max(0f, targetTy - currentTy);
        long duration = velocityY > 0f
                ? computeDismissDurationMs(remaining, velocityY)
                : 190L;
        ValueAnimator anim = ValueAnimator.ofFloat(currentTy, targetTy);
        anim.setDuration(duration);
        anim.setInterpolator(DRAWER_INTERPOLATOR);
        anim.addUpdateListener(a -> setSheetOffset((float) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (activeAnimator == animation) {
                    activeAnimator = null;
                }
                sheetDialog.superDismiss();
            }
        });
        activeAnimator = anim;
        anim.start();
    }

    private void cancelActiveAnimator() {
        if (activeAnimator != null) {
            ValueAnimator anim = activeAnimator;
            activeAnimator = null;
            anim.cancel();
        }
    }

    private void cancelPageAnimator() {
        if (pageAnimator != null) {
            ValueAnimator anim = pageAnimator;
            pageAnimator = null;
            anim.cancel();
        }
    }

    // -------------------------------------------------------------------------
    // Pure, unit-testable physics & layout math helpers
    // -------------------------------------------------------------------------

    static int computeScrimAlpha(int maxAlpha, float translationY, float sheetHeight) {
        if (maxAlpha <= 0 || sheetHeight <= 0f) return 0;
        float progress = 1f - Math.max(0f, translationY) / sheetHeight;
        if (progress <= 0f) return 0;
        if (progress >= 1f) return maxAlpha;
        return Math.round(maxAlpha * progress);
    }

    static boolean shouldDismissOnRelease(float translationY, float velocityY, float sheetHeight, float density) {
        if (translationY <= 0f) return false;
        float d = Math.max(1f, density);
        float minDragForFling = 12f * d;
        float flingVelThreshold = 650f * d;
        if (velocityY >= flingVelThreshold && translationY >= minDragForFling) {
            return true;
        }
        if (sheetHeight <= 0f) return false;
        float distThreshold = Math.min(sheetHeight * 0.28f, 140f * d);
        return translationY >= distThreshold;
    }

    static long computeDismissDurationMs(float remainingPx, float velocityY) {
        if (remainingPx <= 0f) return 120L;
        if (velocityY <= 0f) return 180L;
        long ms = Math.round((remainingPx / velocityY) * 1000f);
        return Math.max(120L, Math.min(220L, ms));
    }

    /**
     * Apple WWDC 2018 rubber-banding resistance curve for soft boundary overscroll.
     */
    static float applyRubberBand(float overshoot, float dimension) {
        if (overshoot == 0f || dimension <= 0f) return 0f;
        final float c = 0.55f;
        float abs = Math.abs(overshoot);
        float res = (abs * dimension * c) / (dimension + c * abs);
        return overshoot < 0f ? -res : res;
    }

    /**
     * Analytical closed-form damped harmonic oscillator settling toward {@code 0} from initial
     * displacement {@code x0} and velocity {@code v0} (px/s), frame-rate independent.
     */
    static float evaluateSpring(float x0, float v0, float tSec, float omega, float zeta) {
        if (tSec <= 0f) return x0;
        if (omega <= 0f) return 0f;
        double w = omega;
        double z = Math.max(0.1, zeta);
        double t = tSec;
        if (z >= 0.999) {
            double decay = Math.exp(-w * t);
            return (float) ((x0 + (v0 + w * x0) * t) * decay);
        }
        double wd = w * Math.sqrt(1.0 - z * z);
        double decay = Math.exp(-z * w * t);
        double a = x0;
        double b = (v0 + z * w * x0) / wd;
        return (float) (decay * (a * Math.cos(wd * t) + b * Math.sin(wd * t)));
    }

    /**
     * Smooth 0..1 opacity ramp for the scroll-edge hairline separator beneath fixed sheet chrome.
     */
    static float computeScrollEdgeAlpha(int scrollY, int fadeDistancePx) {
        if (scrollY <= 0 || fadeDistancePx <= 0) return 0f;
        if (scrollY >= fadeDistancePx) return 1f;
        return scrollY / (float) fadeDistancePx;
    }

    /**
     * Computes target tab index on horizontal swipe release using fractional progress + velocity.
     */
    static int resolveTargetTab(int currentTab, int tabCount, float dragPos, float pageVelocityPerSec) {
        if (tabCount <= 1) return 0;
        int cur = Math.max(0, Math.min(currentTab, tabCount - 1));
        float delta = dragPos - cur;
        if (pageVelocityPerSec >= 1.15f && delta > 0.04f) {
            return Math.min(tabCount - 1, cur + 1);
        }
        if (pageVelocityPerSec <= -1.15f && delta < -0.04f) {
            return Math.max(0, cur - 1);
        }
        if (delta >= 0.35f) return Math.min(tabCount - 1, cur + 1);
        if (delta <= -0.35f) return Math.max(0, cur - 1);
        return cur;
    }

    private static int getNavBarHeight(Context ctx) {
        try {
            int id = ctx.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            return id > 0 ? ctx.getResources().getDimensionPixelSize(id) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    // -------------------------------------------------------------------------
    // Dialog wrapper
    // -------------------------------------------------------------------------

    private static final class SheetDialog extends Dialog {
        private final UiBottomSheet owner;

        SheetDialog(Activity activity, UiBottomSheet owner) {
            super(activity, android.R.style.Theme_Translucent_NoTitleBar);
            this.owner = owner;
            requestWindowFeature(Window.FEATURE_NO_TITLE);
        }

        @Override
        public void dismiss() {
            owner.dismiss();
        }

        @Override
        public void cancel() {
            owner.dismiss();
        }

        @Override
        public void onBackPressed() {
            if (!owner.popPage()) {
                owner.dismiss();
            }
        }

        void superDismiss() {
            owner.runPendingPagePopCallbacks();
            try {
                if (isShowing()) {
                    super.dismiss();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    // -------------------------------------------------------------------------
    // Horizontal swipeable tab pager (phase-locked with SegmentedTabBar)
    // -------------------------------------------------------------------------

    private final class HorizontalTabPager extends FrameLayout {
        final ScrollView[] scrollViews;
        final LinearLayout[] tabContents;
        private final UiDesign.SegmentedTabBar tabBar;
        private final View hairline;
        private final int fadeDistPx;
        private final int touchSlop;
        private final float density;

        int currentTab;
        float dragPos;
        OnTabChangedListener onTabChanged;

        private ValueAnimator tabAnim;
        private boolean swiping;
        private boolean verticalLocked;
        private int activePointerId = MotionEvent.INVALID_POINTER_ID;
        private float downX;
        private float downY;
        private float dragStartPos;
        private VelocityTracker tracker;

        HorizontalTabPager(
                Context ctx,
                int tabCount,
                int initialIndex,
                UiDesign.SegmentedTabBar tabBar,
                int contentBottomPadPx,
                View hairline) {
            super(ctx);
            this.tabBar = tabBar;
            this.hairline = hairline;
            this.fadeDistPx = dp(ctx, 14);
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            this.density = ctx.getResources().getDisplayMetrics().density;
            this.currentTab = initialIndex;
            this.dragPos = initialIndex;
            this.scrollViews = new ScrollView[tabCount];
            this.tabContents = new LinearLayout[tabCount];

            setClipChildren(true);
            for (int i = 0; i < tabCount; i++) {
                ScrollView sv = createStyledScrollView(ctx, contentBottomPadPx, hairline, fadeDistPx);
                scrollViews[i] = sv;
                tabContents[i] = (LinearLayout) sv.getChildAt(0);
                sv.setVisibility(i == initialIndex ? View.VISIBLE : View.INVISIBLE);
                addView(sv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            }

            tabBar.setOnTabSelectedListener(idx -> {
                if (idx == currentTab && !swiping) {
                    scrollTabToTop(idx);
                    return;
                }
                selectTab(idx, true, true);
            });
        }

        ScrollView getActiveScrollView() {
            return scrollViews[currentTab];
        }

        void scrollTabToTop(int idx) {
            if (idx < 0 || idx >= scrollViews.length) return;
            ScrollView sv = scrollViews[idx];
            if (sv.getScrollY() > 0) {
                sv.smoothScrollTo(0, 0);
            }
        }

        void selectTab(int index, boolean animate, boolean notify) {
            if (index < 0 || index >= scrollViews.length) return;
            boolean changed = index != currentTab;
            currentTab = index;
            rootPage.scrollView = scrollViews[currentTab];
            if (pageStack.size() == 1) {
                activeScrollView = rootPage.scrollView;
            }
            if (changed && notify && onTabChanged != null) {
                onTabChanged.onTabChanged(currentTab);
            }
            animateToPosition(index, animate ? 240L : 0L);
        }

        private void animateToPosition(final float targetPos, long durationMs) {
            cancelTabAnim();
            if (durationMs <= 0L || !areAnimationsEnabled() || getWidth() <= 0 || Math.abs(dragPos - targetPos) < 0.002f) {
                dragPos = targetPos;
                applyPagerPosition(dragPos, true);
                tabBar.setDragPosition(dragPos);
                return;
            }
            final float startPos = dragPos;
            ValueAnimator anim = ValueAnimator.ofFloat(startPos, targetPos);
            anim.setDuration(durationMs);
            anim.setInterpolator(DRAWER_INTERPOLATOR);
            anim.addUpdateListener(a -> {
                dragPos = (float) a.getAnimatedValue();
                applyPagerPosition(dragPos, false);
                tabBar.setDragPosition(Math.max(0f, Math.min(scrollViews.length - 1, dragPos)));
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (tabAnim == animation) {
                        tabAnim = null;
                        dragPos = targetPos;
                        applyPagerPosition(dragPos, true);
                        tabBar.setDragPosition(dragPos);
                    }
                }
            });
            tabAnim = anim;
            anim.start();
        }

        private void cancelTabAnim() {
            if (tabAnim != null) {
                ValueAnimator a = tabAnim;
                tabAnim = null;
                a.cancel();
            }
        }

        private void applyPagerPosition(float pos, boolean settled) {
            int w = getWidth();
            float dir = rtl ? -1f : 1f;
            for (int i = 0; i < scrollViews.length; i++) {
                ScrollView sv = scrollViews[i];
                if (settled) {
                    boolean active = (i == currentTab);
                    sv.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
                    sv.setTranslationX(0f);
                } else {
                    boolean near = Math.abs(i - pos) < 1.05f;
                    sv.setVisibility(near ? View.VISIBLE : View.INVISIBLE);
                    if (near && w > 0) {
                        sv.setTranslationX((i - pos) * w * dir);
                    }
                }
            }
            if (hairline != null) {
                int lo = Math.max(0, Math.min(scrollViews.length - 1, (int) Math.floor(pos)));
                int hi = Math.max(0, Math.min(scrollViews.length - 1, (int) Math.ceil(pos)));
                float frac = Math.max(0f, Math.min(1f, pos - lo));
                float aLo = computeScrollEdgeAlpha(scrollViews[lo].getScrollY(), fadeDistPx);
                float aHi = computeScrollEdgeAlpha(scrollViews[hi].getScrollY(), fadeDistPx);
                hairline.setAlpha(aLo + (aHi - aLo) * frac);
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            applyPagerPosition(dragPos, !swiping && tabAnim == null);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (scrollViews.length <= 1 || dismissing || pageStack.size() > 1) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                swiping = false;
                verticalLocked = false;
                activePointerId = ev.getPointerId(0);
                downX = ev.getX();
                downY = ev.getY();
                dragStartPos = dragPos;
                recycleTracker();
                tracker = VelocityTracker.obtain();
                tracker.addMovement(ev);
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (swiping) return true;
                if (verticalLocked) return false;
                int ptr = ev.findPointerIndex(activePointerId);
                if (ptr < 0) return false;
                float x = ev.getX(ptr);
                float y = ev.getY(ptr);
                float dx = x - downX;
                float dy = y - downY;
                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.1f) {
                    verticalLocked = true;
                    return false;
                }
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                    if (canDescendantScrollHorizontally(scrollViews[currentTab], (int) -dx, x, y)) {
                        verticalLocked = true;
                        return false;
                    }
                    cancelTabAnim();
                    swiping = true;
                    downX = x;
                    dragStartPos = dragPos;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    return true;
                }
                return false;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                swiping = false;
                verticalLocked = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleTracker();
            }
            return swiping;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (scrollViews.length <= 1 || dismissing || pageStack.size() > 1) return false;
            int action = ev.getActionMasked();
            if (tracker == null) {
                tracker = VelocityTracker.obtain();
            }
            tracker.addMovement(ev);

            if (action == MotionEvent.ACTION_MOVE) {
                int ptr = ev.findPointerIndex(activePointerId);
                if (ptr < 0) return true;
                float x = ev.getX(ptr);
                float w = Math.max(1f, getWidth());
                float dir = rtl ? -1f : 1f;
                float rawPos = dragStartPos - ((x - downX) / w) * dir;
                float maxIdx = scrollViews.length - 1;
                if (rawPos < 0f) {
                    dragPos = applyRubberBand(rawPos, 0.32f);
                } else if (rawPos > maxIdx) {
                    dragPos = maxIdx + applyRubberBand(rawPos - maxIdx, 0.32f);
                } else {
                    dragPos = rawPos;
                }
                applyPagerPosition(dragPos, false);
                tabBar.setDragPosition(Math.max(0f, Math.min(maxIdx, dragPos)));
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                float pageVel = 0f;
                if (action == MotionEvent.ACTION_UP && tracker != null) {
                    tracker.computeCurrentVelocity(1000);
                    float vx = tracker.getXVelocity(activePointerId);
                    float w = Math.max(1f, getWidth());
                    float dir = rtl ? -1f : 1f;
                    pageVel = (-vx / w) * dir;
                }
                swiping = false;
                verticalLocked = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleTracker();

                int target = action == MotionEvent.ACTION_UP
                        ? resolveTargetTab(currentTab, scrollViews.length, dragPos, pageVel)
                        : currentTab;
                if (target != currentTab) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                selectTab(target, true, true);
                return true;
            }
            return true;
        }

        private boolean canDescendantScrollHorizontally(View v, int direction, float x, float y) {
            if (v instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) v;
                int sx = v.getScrollX();
                int sy = v.getScrollY();
                for (int i = group.getChildCount() - 1; i >= 0; i--) {
                    View child = group.getChildAt(i);
                    if (child.getVisibility() != View.VISIBLE) continue;
                    float cx = x + sx - child.getLeft();
                    float cy = y + sy - child.getTop();
                    if (cx >= 0 && cx < child.getWidth() && cy >= 0 && cy < child.getHeight()) {
                        if (canDescendantScrollHorizontally(child, direction, cx, cy)) {
                            return true;
                        }
                    }
                }
            }
            return v != this && !(v instanceof ScrollView) && v.canScrollHorizontally(direction);
        }

        private void recycleTracker() {
            if (tracker != null) {
                tracker.recycle();
                tracker = null;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Interactive drag-to-dismiss + rubber-banding + leading-edge swipe-back
    // -------------------------------------------------------------------------

    private final class DragSheetLayout extends LinearLayout {
        private final int maxSheetHeight;
        private final int touchSlop;
        private final int edgeZonePx;
        private final float density;
        private final int[] locBuf = new int[2];

        private boolean dragging;
        private boolean edgeSwiping;
        private boolean edgeSwipeEligible;
        private boolean lockedToChild;
        private boolean touchInScrollView;
        private boolean crossedDismissHaptic;
        private int activePointerId = MotionEvent.INVALID_POINTER_ID;
        private float downRawX;
        private float downRawY;
        private float dragAnchorRawY;
        private float dragStartTranslationY;
        private float edgeAnchorRawX;
        private VelocityTracker velocityTracker;

        DragSheetLayout(Context context, int maxSheetHeight) {
            super(context);
            this.maxSheetHeight = maxSheetHeight;
            this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            this.edgeZonePx = dp(context, 28);
            this.density = context.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = MeasureSpec.getSize(heightMeasureSpec);
            int availVisible = (mode == MeasureSpec.UNSPECIFIED)
                    ? maxSheetHeight
                    : Math.min(Math.max(0, size - apronPx), maxSheetHeight);
            boolean lockHeight = fixedHeight || pageStack.size() > 1;
            int targetVisible = availVisible;
            if (!fixedHeight && pageStack.size() > 1 && subPageHeightPx > 0) {
                targetVisible = Math.min(availVisible, subPageHeightPx);
            }
            int totalWithApron = Math.max(0, targetVisible) + apronPx;
            int childMode = lockHeight ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST;
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(totalWithApron, childMode));
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (dismissing) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                resetGestureState(ev);
                return false;
            }
            if (action == MotionEvent.ACTION_POINTER_UP) {
                handlePointerUp(ev);
                return dragging || edgeSwiping;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (dragging || edgeSwiping) return true;
                if (lockedToChild) return false;
                addRawMotionEvent(velocityTracker, ev);
                float rx = getPointerRawX(ev);
                float ry = getPointerRawY(ev);
                float dx = rx - downRawX;
                float dy = ry - downRawY;

                // 1. Leading-edge interactive swipe-back on pushed sub-pages
                if (edgeSwipeEligible) {
                    float inwardDx = rtl ? -dx : dx;
                    if (inwardDx > touchSlop && inwardDx > Math.abs(dy) * 1.15f) {
                        startEdgeSwipe(rx);
                        return true;
                    }
                }

                // 2. Vertical drag-to-dismiss / upward rubber-band
                if (touchInScrollView) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy)) {
                        lockedToChild = true;
                        return false;
                    }
                    if (dy < -touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                        lockedToChild = true;
                        return false;
                    }
                    if (dy > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                        if (activeScrollView == null || !activeScrollView.canScrollVertically(-1)) {
                            startDragging(ry);
                            return true;
                        }
                        lockedToChild = true;
                        return false;
                    }
                } else {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        lockedToChild = true;
                        return false;
                    }
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                        startDragging(ry);
                        return true;
                    }
                }
                return false;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (!dragging && !edgeSwiping) {
                    recycleTracker();
                    if (Math.abs(getTranslationY()) > 0.5f) {
                        animateSnapBack(0f);
                    }
                }
                lockedToChild = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
            }
            return dragging || edgeSwiping;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (dismissing) return true;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                resetGestureState(ev);
                return true;
            }
            if (action == MotionEvent.ACTION_POINTER_UP) {
                handlePointerUp(ev);
                return true;
            }
            if (velocityTracker == null) {
                velocityTracker = VelocityTracker.obtain();
            }
            addRawMotionEvent(velocityTracker, ev);

            float rx = getPointerRawX(ev);
            float ry = getPointerRawY(ev);

            if (action == MotionEvent.ACTION_MOVE) {
                float dx = rx - downRawX;
                float dy = ry - downRawY;
                if (!dragging && !edgeSwiping && !lockedToChild) {
                    if (edgeSwipeEligible) {
                        float inwardDx = rtl ? -dx : dx;
                        if (inwardDx > touchSlop && inwardDx > Math.abs(dy) * 1.15f) {
                            startEdgeSwipe(rx);
                        }
                    }
                    if (!edgeSwiping) {
                        if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                            lockedToChild = true;
                        } else if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                            startDragging(ry);
                        }
                    }
                }
                if (edgeSwiping) {
                    float inward = Math.max(0f, rtl ? (edgeAnchorRawX - rx) : (rx - edgeAnchorRawX));
                    updateEdgeSwipe(inward);
                } else if (dragging) {
                    float rawTy = dragStartTranslationY + (ry - dragAnchorRawY);
                    float ty = rawTy < 0f
                            ? applyRubberBand(rawTy, apronPx * 0.78f)
                            : rawTy;
                    setSheetOffset(ty);
                    boolean overThreshold = shouldDismissOnRelease(ty, 0f, getVisibleSheetHeight(), density);
                    if (overThreshold && !crossedDismissHaptic) {
                        crossedDismissHaptic = true;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else if (!overThreshold) {
                        crossedDismissHaptic = false;
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (edgeSwiping) {
                    float vx = 0f;
                    if (action == MotionEvent.ACTION_UP && velocityTracker != null) {
                        velocityTracker.computeCurrentVelocity(1000);
                        vx = velocityTracker.getXVelocity();
                    }
                    float inward = Math.max(0f, rtl ? (edgeAnchorRawX - rx) : (rx - edgeAnchorRawX));
                    float inwardVel = rtl ? -vx : vx;
                    edgeSwiping = false;
                    lockedToChild = false;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    recycleTracker();
                    finishEdgeSwipe(inward, inwardVel, action == MotionEvent.ACTION_UP);
                    return true;
                }
                if (dragging) {
                    float vy = 0f;
                    if (action == MotionEvent.ACTION_UP && velocityTracker != null) {
                        velocityTracker.computeCurrentVelocity(1000);
                        vy = velocityTracker.getYVelocity();
                    }
                    dragging = false;
                    lockedToChild = false;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    recycleTracker();
                    setGrabHandleEngaged(false);

                    if (action == MotionEvent.ACTION_UP
                            && shouldDismissOnRelease(getTranslationY(), vy, getVisibleSheetHeight(), density)) {
                        animateDismiss(vy);
                    } else {
                        animateSnapBack(vy);
                    }
                    return true;
                }
                lockedToChild = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleTracker();
                if (Math.abs(getTranslationY()) > 0.5f) {
                    animateSnapBack(0f);
                }
            }
            return true;
        }

        private void startEdgeSwipe(float rawX) {
            if (pageStack.size() <= 1 || pageTransitioning) return;
            cancelPageAnimator();
            edgeSwiping = true;
            edgeAnchorRawX = rawX;
            PageEntry top = pageStack.get(pageStack.size() - 1);
            PageEntry prev = pageStack.get(pageStack.size() - 2);
            top.rootView.setBackgroundColor(palette.baseBg);
            prev.rootView.setVisibility(View.VISIBLE);
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
        }

        private void updateEdgeSwipe(float inwardPx) {
            if (pageStack.size() <= 1) return;
            float w = Math.max(1f, pageContainer.getWidth());
            float clamped = Math.max(0f, Math.min(w, inwardPx));
            float progress = clamped / w;
            float dir = rtl ? -1f : 1f;
            PageEntry top = pageStack.get(pageStack.size() - 1);
            PageEntry prev = pageStack.get(pageStack.size() - 2);
            top.rootView.setTranslationX(dir * clamped);
            prev.rootView.setTranslationX(-dir * w * PARALLAX_RATIO * (1f - progress));
            prev.rootView.setAlpha(0.88f + 0.12f * progress);
        }

        private void finishEdgeSwipe(float inwardPx, float inwardVel, boolean allowCommit) {
            if (pageStack.size() <= 1) return;
            float w = Math.max(1f, pageContainer.getWidth());
            float progress = Math.max(0f, Math.min(1f, inwardPx / w));
            boolean commit = allowCommit && (progress >= 0.30f || (inwardVel >= 550f * density && progress > 0.04f));
            float dir = rtl ? -1f : 1f;
            PageEntry top = pageStack.get(pageStack.size() - 1);
            PageEntry prev = pageStack.get(pageStack.size() - 2);

            if (commit) {
                hideKeyboard();
                pageStack.remove(pageStack.size() - 1);
                activeScrollView = prev.getCurrentScrollView();
                float remaining = Math.max(0f, w - inwardPx);
                long dur = inwardVel > 0f ? computeDismissDurationMs(remaining, inwardVel) : 190L;
                slidePages(top, prev, prev.rootView.getTranslationX(), top.rootView.getTranslationX(),
                        dir * w, prev.rootView.getAlpha(), 1f, dur, true);
                updateHeaderForTopPage(prev.title, prev.subtitle, pageStack.size() > 1);
                if (!fixedHeight && pageStack.size() == 1) {
                    subPageHeightPx = 0;
                }
            } else {
                // Smoothly spring the sub-page back into place
                cancelPageAnimator();
                pageTransitioning = true;
                final float startTopX = top.rootView.getTranslationX();
                final float startPrevX = prev.rootView.getTranslationX();
                final float targetPrevX = -dir * w * PARALLAX_RATIO;
                final float startPrevAlpha = prev.rootView.getAlpha();
                ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
                anim.setDuration(190L);
                anim.setInterpolator(DRAWER_INTERPOLATOR);
                anim.addUpdateListener(a -> {
                    float t = (float) a.getAnimatedValue();
                    top.rootView.setTranslationX(startTopX * (1f - t));
                    prev.rootView.setTranslationX(startPrevX + (targetPrevX - startPrevX) * t);
                    prev.rootView.setAlpha(startPrevAlpha + (0.88f - startPrevAlpha) * t);
                });
                anim.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (pageAnimator == animation) pageAnimator = null;
                        top.rootView.setTranslationX(0f);
                        top.rootView.setBackground(null);
                        prev.rootView.setTranslationX(0f);
                        prev.rootView.setAlpha(1f);
                        prev.rootView.setVisibility(View.INVISIBLE);
                        pageTransitioning = false;
                    }
                });
                pageAnimator = anim;
                anim.start();
            }
        }

        private void resetGestureState(MotionEvent ev) {
            // Interrupt any in-flight enter/snap-back animation immediately on finger contact
            if (!dismissing && activeAnimator != null) {
                cancelActiveAnimator();
            }
            dragging = false;
            edgeSwiping = false;
            lockedToChild = false;
            crossedDismissHaptic = false;
            activePointerId = ev.getPointerId(0);
            downRawX = ev.getRawX();
            downRawY = ev.getRawY();
            dragAnchorRawY = downRawY;
            dragStartTranslationY = getTranslationY();
            touchInScrollView = isTouchInScrollView(ev);
            edgeSwipeEligible = pageStack.size() > 1 && !pageTransitioning && isLeadingEdgeTouch(ev);
            recycleTracker();
            velocityTracker = VelocityTracker.obtain();
            addRawMotionEvent(velocityTracker, ev);
        }

        private boolean isLeadingEdgeTouch(MotionEvent ev) {
            float x = ev.getX();
            int w = getWidth();
            if (w <= 0) return false;
            return rtl ? (x >= w - edgeZonePx) : (x <= edgeZonePx);
        }

        private float getPointerRawX(MotionEvent ev) {
            int idx = ev.findPointerIndex(activePointerId);
            if (idx <= 0) return ev.getRawX();
            return ev.getRawX() + (ev.getX(idx) - ev.getX(0));
        }

        private float getPointerRawY(MotionEvent ev) {
            int idx = ev.findPointerIndex(activePointerId);
            if (idx <= 0) return ev.getRawY();
            return ev.getRawY() + (ev.getY(idx) - ev.getY(0));
        }

        private void handlePointerUp(MotionEvent ev) {
            int pointerIndex = ev.getActionIndex();
            int pointerId = ev.getPointerId(pointerIndex);
            if (pointerId == activePointerId) {
                int newIndex = pointerIndex == 0 ? 1 : 0;
                if (newIndex < ev.getPointerCount()) {
                    activePointerId = ev.getPointerId(newIndex);
                    dragAnchorRawY = getPointerRawY(ev);
                    dragStartTranslationY = getTranslationY();
                    edgeAnchorRawX = getPointerRawX(ev);
                }
            }
        }

        private void startDragging(float rawY) {
            cancelActiveAnimator();
            dragging = true;
            dragAnchorRawY = rawY;
            dragStartTranslationY = getTranslationY();
            setGrabHandleEngaged(true);
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
        }

        private boolean isTouchInScrollView(MotionEvent ev) {
            ScrollView sv = activeScrollView;
            if (sv == null || sv.getVisibility() != View.VISIBLE || sv.getHeight() <= 0) {
                return false;
            }
            sv.getLocationOnScreen(locBuf);
            float rx = ev.getRawX();
            float ry = ev.getRawY();
            return rx >= locBuf[0] && rx <= locBuf[0] + sv.getWidth()
                    && ry >= locBuf[1] && ry <= locBuf[1] + sv.getHeight();
        }

        private void recycleTracker() {
            if (velocityTracker != null) {
                velocityTracker.recycle();
                velocityTracker = null;
            }
        }

        private void addRawMotionEvent(VelocityTracker tracker, MotionEvent src) {
            if (tracker == null || src == null) return;
            MotionEvent copy = MotionEvent.obtain(src);
            copy.setLocation(getPointerRawX(src), getPointerRawY(src));
            tracker.addMovement(copy);
            copy.recycle();
        }
    }
}
