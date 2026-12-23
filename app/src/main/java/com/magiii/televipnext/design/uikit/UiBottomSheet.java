package com.magiii.televipnext.design.uikit;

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
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

import java.util.ArrayList;
import java.util.List;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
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

    private static volatile Interpolator drawerInterpolator;
    private static final float SPRING_OMEGA = 19.6f; // ~0.32s response
    private static final float PARALLAX_RATIO = 0.26f;

    static Interpolator drawerInterpolator() {
        Interpolator cached = drawerInterpolator;
        if (cached == null) {
            cached = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
            drawerInterpolator = cached;
        }
        return cached;
    }

    public interface OnTabChangedListener {
        void onTabChanged(int index);
    }

    /**
     * Pure UI-kit hook installed once by the settings layer so every settings {@link UiBottomSheet}
     * automatically receives deep-link header/option copy bindings and post-enter spotlight arrival
     * without coupling {@code design.uikit} to {@code settings}.
     */
    public interface SheetNavigationHost {
        SheetSession onSheetCreated(UiBottomSheet sheet);
    }

    public interface SheetSession {
        void bindSheetRoot(View view);
        void bindOption(View view, String optionKey, String displayTitle);
        void bindAction(View rowOrNull, String optionKey, String displayTitle, Runnable action);
        void bindTab(int tabIndex, String tabKey);
        void clearBindings();
        void prepareBeforePresent();
        void onPresented();
        default String getTargetOptionId() { return null; }
    }

    private static volatile SheetNavigationHost navigationHost;

    public static void setNavigationHost(SheetNavigationHost host) {
        navigationHost = host;
    }

    /**
     * Controller returned by {@link #setupTabs(String[], int)} providing independent per-tab
     * content containers, programmatic tab switching, and scroll-to-top.
     */
    public static final class TabController {
        public final UiDesign.SegmentedTabBar tabBar;
        public final LinearLayout[] pages;
        private final UiSheetTabPager pager;

        TabController(UiDesign.SegmentedTabBar tabBar, LinearLayout[] pages, UiSheetTabPager pager) {
            this.tabBar = tabBar;
            this.pages = pages;
            this.pager = pager;
        }

        public void selectTab(int index, boolean animate) {
            pager.selectTab(index, animate, true);
        }

        public void setOnTabChangedListener(OnTabChangedListener listener) {
            pager.onTabChanged = listener;
        }

        public void setOnTabPrepareListener(java.util.function.IntConsumer listener) {
            pager.onTabPrepare = listener;
        }

        public int getCurrentTab() {
            return pager.currentTab;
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
    private final UiSheetDragLayout dragSheet;
    private final FrameLayout grabHandleHitArea;
    private final View grabHandle;
    private final FrameLayout pageContainer;
    private final FrameLayout leftActionSlot;
    private final ImageView backBtn;
    private ImageView rootLeftBtn;
    private Drawable rootLeftIcon;
    private boolean rootLeftAccentActive = false;
    private boolean rootLeftConfigured = false;
    private final ImageView closeBtn;
    private final TextView titleTv;
    private final TextView subTv;
    private Runnable rootTitleClickListener;

    private final Activity activity;
    private UiDesign.Palette palette;
    private final SheetDialog sheetDialog;
    private final SheetSession navSession;
    private final ColorDrawable scrimBg;
    private final int apronPx;
    private boolean rtl;
    private boolean fixedHeight = false;
    private boolean expandable = true;
    private float expansionProgress = 0f;
    private float baseTopRadiusPx;
    private float currentCornerRadiusPx;
    private final float cornerMorphDistPx;
    private int appliedStatusInsetTop;
    private int subPageHeightPx = 0;

    private final List<PageEntry> pageStack = new ArrayList<>();
    private final PageEntry rootPage;

    private ScrollView activeScrollView;
    private int maxScrimAlpha;
    private int appliedNavInsetBottom = -1;
    private int appliedImeInsetBottom = -1;
    private boolean keyboardInsetsEnabled = false;
    private TextView attachedToastView;
    private final Runnable[] toastHideHolder = new Runnable[1];
    private ValueAnimator activeAnimator;
    private ValueAnimator pageAnimator;
    private ValueAnimator scrollAnimator;
    private Runnable pendingAfterPop;
    private final List<Runnable> enterSettledListeners = new ArrayList<>();
    private boolean enterSettled;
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
        UiSheetTabPager tabPager;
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
                setPaddingSafe(footerBox, hPadPx, topPadPx, hPadPx, bottomPadPx);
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
                    setPaddingSafe(col, hPadPx, topPadPx, hPadPx, bottomPadPx);
                }
            } else if (content != null) {
                setPaddingSafe(content, hPadPx, topPadPx, hPadPx, bottomPadPx);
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
        this.apronPx = AndroidHelpers.dp(activity, 36);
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

        this.baseTopRadiusPx = AndroidHelpers.dp(activity, p.sheetTopRadiusDp);
        this.currentCornerRadiusPx = this.baseTopRadiusPx;
        this.cornerMorphDistPx = AndroidHelpers.dp(activity, 48);
        this.appliedStatusInsetTop = getStatusBarHeight(activity);

        this.dragSheet = new UiSheetDragLayout(activity, this, maxHeightRatio, maxHeightDp);
        dragSheet.setOrientation(LinearLayout.VERTICAL);
        dragSheet.setClickable(true);
        dragSheet.setPadding(0, 0, 0, apronPx);
        dragSheet.setBackground(UiDesign.createAuroraBackground(p));
        dragSheet.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                float r = currentCornerRadiusPx;
                if (r <= 0.5f) {
                    outline.setRect(0, 0, view.getWidth(), view.getHeight());
                } else {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight() + Math.round(r), r);
                }
            }
        });
        dragSheet.setClipToOutline(true);
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        sheetLp.bottomMargin = -apronPx;
        this.scrim.addView(dragSheet, sheetLp);

        // 1. Grab handle (with generous touch target for drag + 1-tap expand/collapse)
        this.grabHandleHitArea = new FrameLayout(activity);
        this.grabHandleHitArea.setOnClickListener(v -> {
            if (canExpandToFullScreen()) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (isExpanded()) {
                    collapse();
                } else {
                    expand();
                }
            }
        });
        this.grabHandle = new View(activity);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(p.light ? Color.argb(46, 15, 23, 42) : Color.argb(60, 255, 255, 255));
        handleBg.setCornerRadius(AndroidHelpers.dp(activity, 2));
        this.grabHandle.setBackground(handleBg);
        FrameLayout.LayoutParams handleLp = new FrameLayout.LayoutParams(
                AndroidHelpers.dp(activity, 36), AndroidHelpers.dp(activity, 4), Gravity.CENTER);
        this.grabHandleHitArea.addView(this.grabHandle, handleLp);
        dragSheet.addView(this.grabHandleHitArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 24)));

        // 2. Top bar: [Back circle] [Title (+ optional Subtitle)] [Close circle]
        boolean hasSubtitle = !TextUtils.isEmpty(subtitle);
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topBarLp.setMargins(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, hasSubtitle ? 10 : 8));
        dragSheet.addView(topBar, topBarLp);

        this.leftActionSlot = new FrameLayout(activity);
        this.backBtn = UiDesign.createBackCircleButton(activity, p, this::popPage);
        this.backBtn.setContentDescription(Translator.get(Keys.CommonBack));
        this.backBtn.setVisibility(View.INVISIBLE);
        this.backBtn.setAlpha(0f);
        this.backBtn.setEnabled(false);
        this.leftActionSlot.addView(this.backBtn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        topBar.addView(this.leftActionSlot, new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 40), AndroidHelpers.dp(activity, 40)));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = AndroidHelpers.dp(activity, 6);
        colLp.rightMargin = AndroidHelpers.dp(activity, 6);

        this.titleTv = new TextView(activity);
        this.titleTv.setText(title);
        this.titleTv.setTextColor(p.textPrimary);
        this.titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, hasSubtitle ? 16.5f : 17f);
        this.titleTv.setTypeface(mediumTf);
        this.titleTv.setLetterSpacing(-0.015f);
        this.titleTv.setGravity(Gravity.CENTER);
        this.titleTv.setSingleLine(true);
        this.titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(this.titleTv);

        this.subTv = new TextView(activity);
        this.subTv.setText(hasSubtitle ? subtitle : "");
        this.subTv.setTextColor(p.textMuted);
        this.subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        this.subTv.setTypeface(mediumTf);
        this.subTv.setGravity(Gravity.CENTER);
        this.subTv.setSingleLine(true);
        this.subTv.setEllipsize(TextUtils.TruncateAt.END);
        this.subTv.setVisibility(hasSubtitle ? View.VISIBLE : View.GONE);
        titleCol.addView(this.subTv);

        topBar.addView(titleCol, colLp);

        this.closeBtn = UiDesign.createCloseCircleButton(activity, p, this::dismiss);
        this.closeBtn.setContentDescription(Translator.get(Keys.Cancel));
        topBar.addView(this.closeBtn, new LinearLayout.LayoutParams(AndroidHelpers.dp(activity, 40), AndroidHelpers.dp(activity, 40)));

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
            int statusTop = UiDesign.resolveSystemBarTopInset(insets, getStatusBarHeight(activity));
            if (statusTop != appliedStatusInsetTop) {
                appliedStatusInsetTop = statusTop;
                lastLayoutExpandPx = -1;
                applyExpansionVisuals();
                dragSheet.requestLayout();
            }
            int navBottom = UiDesign.resolveSystemBarBottomInset(insets, getNavBarHeight(activity));
            int imeBottom = keyboardInsetsEnabled
                    ? UiDesign.resolveImeBottomInset(activity, insets, navBottom)
                    : 0;
            if (navBottom != appliedNavInsetBottom || imeBottom != appliedImeInsetBottom) {
                appliedNavInsetBottom = navBottom;
                appliedImeInsetBottom = imeBottom;
                if (keyboardInsetsEnabled) {
                    setPaddingSafe(this.scrim, 0, 0, 0, imeBottom);
                }
                int contentBottom = (keyboardInsetsEnabled && imeBottom > 0)
                        ? AndroidHelpers.dp(activity, 14)
                        : (navBottom + AndroidHelpers.dp(activity, 22));
                int footerBottom = (keyboardInsetsEnabled && imeBottom > 0)
                        ? AndroidHelpers.dp(activity, 8)
                        : (navBottom + AndroidHelpers.dp(activity, 12));
                int hPad = AndroidHelpers.dp(activity, 14);
                int topPad = AndroidHelpers.dp(activity, 6);
                for (PageEntry entry : pageStack) {
                    if (entry.hasPinnedFooter()) {
                        entry.applyContentBottomPadding(hPad, topPad, AndroidHelpers.dp(activity, 12));
                        entry.applyFooterBottomPadding(hPad, AndroidHelpers.dp(activity, 8), footerBottom);
                    } else {
                        entry.applyContentBottomPadding(hPad, topPad, contentBottom);
                    }
                }
                if (attachedToastView != null
                        && attachedToastView.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                    final int newToastBottom = computeToastBottomMargin(navBottom, imeBottom);
                    final TextView toastTv = attachedToastView;
                    FrameLayout.LayoutParams toastLp = (FrameLayout.LayoutParams) toastTv.getLayoutParams();
                    if (toastLp.bottomMargin != newToastBottom) {
                        Runnable applyToastMargin = () -> {
                            if (toastTv.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                                FrameLayout.LayoutParams lpNow = (FrameLayout.LayoutParams) toastTv.getLayoutParams();
                                if (lpNow.bottomMargin != newToastBottom) {
                                    lpNow.bottomMargin = newToastBottom;
                                    toastTv.setLayoutParams(lpNow);
                                }
                            }
                        };
                        if (toastTv.isInLayout()) {
                            toastTv.post(applyToastMargin);
                        } else {
                            applyToastMargin.run();
                        }
                    }
                }
            }
            return insets;
        });

        SheetNavigationHost host = navigationHost;
        this.navSession = host != null ? host.onSheetCreated(this) : null;
        if (this.navSession != null) {
            View headerTitle = getTitleView();
            if (headerTitle != null) {
                this.navSession.bindSheetRoot(headerTitle);
            }
        }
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
            this.lastLayoutExpandPx = -1;
            dragSheet.requestLayout();
        }
        return this;
    }

    /**
     * Enables or disables dragging / tapping to expand this sheet into a 100% full-screen
     * Screen-Sheet. Defaults to {@code true}.
     */
    public UiBottomSheet setExpandable(boolean expandable) {
        this.expandable = expandable;
        if (!expandable && expansionProgress > 0f) {
            setExpansionProgress(0f);
        }
        return this;
    }

    public boolean isExpanded() {
        return expansionProgress >= 0.99f;
    }

    public void expand() {
        if (dismissing || !canExpandToFullScreen()) return;
        animateToExpansion(1f, 0f);
    }

    public void collapse() {
        if (dismissing) return;
        animateToExpansion(0f, 0f);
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
        this.maxScrimAlpha = newPalette.light ? 66 : 122;
        int currentScrimAlpha = computeScrimAlpha(
                this.maxScrimAlpha, dragSheet.getTranslationY(), getVisibleSheetHeight());
        this.scrimBg.setColor(Color.argb(currentScrimAlpha, 0, 0, 0));

        this.baseTopRadiusPx = AndroidHelpers.dp(activity, newPalette.sheetTopRadiusDp);
        dragSheet.setBackground(UiDesign.createAuroraBackground(newPalette));
        applyExpansionVisuals();

        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(newPalette.light ? Color.argb(46, 15, 23, 42) : Color.argb(60, 255, 255, 255));
        handleBg.setCornerRadius(AndroidHelpers.dp(activity, 2));
        grabHandle.setBackground(handleBg);

        titleTv.setTextColor(newPalette.textPrimary);
        if (subTv != null) {
            subTv.setTextColor(newPalette.textMuted);
        }
        UiDesign.styleHeaderCircleButton(backBtn, activity, newPalette, UiVectorIcons.backArrow(newPalette.textSecondary));
        UiDesign.styleHeaderCircleButton(closeBtn, activity, newPalette, UiVectorIcons.closeIcon(newPalette.textSecondary));
        if (rootLeftConfigured && rootLeftBtn != null && rootLeftIcon != null) {
            applyRootLeftButtonStyle(rootLeftBtn, newPalette, rootLeftIcon, rootLeftAccentActive);
        }

        for (PageEntry entry : pageStack) {
            if (entry.scrollHairline != null) entry.scrollHairline.setBackgroundColor(newPalette.divider);
            if (entry.footerHairline != null) entry.footerHairline.setBackgroundColor(newPalette.divider);
            if (entry.tabBarView != null) entry.tabBarView.applyPalette(newPalette);
        }
        if (attachedToastView != null) {
            attachedToastView.setTextColor(UiDesign.floatingToastTextColor(newPalette));
            attachedToastView.setBackground(UiDesign.createFloatingToastDrawable(activity, newPalette, AndroidHelpers.dp(activity, 20)));
        }
        UiDesign.applySheetSystemBarAppearance(dialog, newPalette.light);
    }

    /**
     * Makes the root header title pill interactive (e.g. tapping the active model title to switch
     * models), automatically reverting to a static title while a sub-page is pushed.
     */
    public void setRootTitleClickListener(Runnable onClick) {
        this.rootTitleClickListener = onClick;
        syncRootTitleInteractive(pageStack.size() == 1);
    }

    private void syncRootTitleInteractive(boolean atRoot) {
        View headerCol = getTitleView();
        if (headerCol == null) return;
        boolean interactive = atRoot && rootTitleClickListener != null;
        if (interactive) {
            int padH = AndroidHelpers.dp(activity, 10);
            int padV = AndroidHelpers.dp(activity, 3);
            headerCol.setPadding(padH, padV, padH, padV);
            headerCol.setBackground(UiDesign.createPillRippleOverlay(
                    palette.ripple, AndroidHelpers.dp(activity, 14)));
            UiDesign.attachPressScale(headerCol);
            headerCol.setOnClickListener(v -> {
                if (pageStack.size() == 1 && rootTitleClickListener != null) {
                    rootTitleClickListener.run();
                }
            });
            headerCol.setClickable(true);
        } else {
            headerCol.setPadding(0, 0, 0, 0);
            headerCol.setBackground(null);
            headerCol.setOnTouchListener(null);
            headerCol.setOnClickListener(null);
            headerCol.setClickable(false);
        }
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

    public void setRootLeftAction(
            Drawable icon, String contentDesc, boolean accentActive, Runnable onClick) {
        if (icon == null || onClick == null) {
            rootLeftConfigured = false;
            if (rootLeftBtn != null) {
                rootLeftBtn.setEnabled(false);
                rootLeftBtn.setVisibility(View.GONE);
                rootLeftBtn.setOnClickListener(null);
            }
            return;
        }
        if (rootLeftBtn == null) {
            rootLeftBtn = new ImageView(activity);
            UiDesign.attachPressScale(rootLeftBtn);
            leftActionSlot.addView(rootLeftBtn, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        rootLeftConfigured = true;
        rootLeftIcon = icon;
        rootLeftAccentActive = accentActive;
        applyRootLeftButtonStyle(rootLeftBtn, palette, icon, accentActive);
        rootLeftBtn.setContentDescription(contentDesc);
        rootLeftBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        boolean atRoot = pageStack.size() <= 1;
        rootLeftBtn.setAlpha(atRoot ? 1f : 0f);
        rootLeftBtn.setScaleX(atRoot ? 1f : 0.85f);
        rootLeftBtn.setScaleY(atRoot ? 1f : 0.85f);
        rootLeftBtn.setEnabled(atRoot);
        rootLeftBtn.setVisibility(atRoot ? View.VISIBLE : View.INVISIBLE);
    }

    public int getActiveScrollY() {
        return activeScrollView != null ? activeScrollView.getScrollY() : 0;
    }

    public void setActiveScrollY(int y) {
        ScrollView sv = activeScrollView;
        if (sv != null) {
            sv.post(() -> sv.scrollTo(0, Math.max(0, y)));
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
        addPagePinnedFooter(rootPage, view, lp);
    }

    /** Pins a view above the currently active top page's scrollable content (e.g. search bar). */
    public void addTopPagePinnedHeader(View view, LinearLayout.LayoutParams lp) {
        if (view == null || pageStack.isEmpty()) return;
        PageEntry top = pageStack.get(pageStack.size() - 1);
        top.pinnedBox.setVisibility(View.VISIBLE);
        if (lp != null) {
            top.pinnedBox.addView(view, lp);
        } else {
            top.pinnedBox.addView(view);
        }
    }

    /** Pins a view below the currently active top page's scrollable content (e.g. sticky Apply CTA). */
    public void addTopPagePinnedFooter(View view, LinearLayout.LayoutParams lp) {
        if (view == null || pageStack.isEmpty()) return;
        addPagePinnedFooter(pageStack.get(pageStack.size() - 1), view, lp);
    }

    private void addPagePinnedFooter(PageEntry target, View view, LinearLayout.LayoutParams lp) {
        if (target == null || view == null) return;
        target.footerHairline.setVisibility(View.VISIBLE);
        target.footerBox.setVisibility(View.VISIBLE);
        int navBottom = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        int footerBottom = (keyboardInsetsEnabled && appliedImeInsetBottom > 0)
                ? AndroidHelpers.dp(activity, 8)
                : (navBottom + AndroidHelpers.dp(activity, 12));
        target.applyFooterBottomPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 8), footerBottom);
        target.applyContentBottomPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 6), AndroidHelpers.dp(activity, 12));
        if (lp != null) {
            target.footerBox.addView(view, lp);
        } else {
            target.footerBox.addView(view);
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

    public Activity getActivity() {
        return activity;
    }

    public UiDesign.Palette getPalette() {
        return palette;
    }

    /** Returns the title header column view (generous touch target for sheet-level long-press). */
    public View getTitleView() {
        android.view.ViewParent parent = titleTv != null ? titleTv.getParent() : null;
        return parent instanceof View ? (View) parent : titleTv;
    }

    public void bindMaster(View view) {
        if (navSession == null || view == null) return;
        View rowTarget = (view instanceof UiDesign.PillSwitchView && view.getParent() instanceof View)
                ? (View) view.getParent()
                : view;
        navSession.bindSheetRoot(rowTarget);
        if (rowTarget != view) {
            navSession.bindSheetRoot(view);
        }
    }

    public void bindOption(View view, String optionKey) {
        if (navSession == null || view == null || optionKey == null || optionKey.isEmpty()) return;
        navSession.bindOption(view, optionKey, Translator.get(optionKey));
    }

    public void bindOption(View view, String optionKey, String displayTitle) {
        if (navSession == null || view == null || optionKey == null || optionKey.isEmpty()) return;
        navSession.bindOption(view, optionKey, displayTitle);
    }

    public void bindAction(View rowOrNull, String optionKey, String displayTitle, Runnable action) {
        if (navSession == null || optionKey == null || optionKey.isEmpty()) return;
        navSession.bindAction(rowOrNull, optionKey, displayTitle, action);
    }

    public void bindTab(int tabIndex, String tabKey) {
        if (navSession == null || tabIndex < 0 || tabKey == null || tabKey.isEmpty()) return;
        navSession.bindTab(tabIndex, tabKey);
    }

    public void clearOptionBindings() {
        if (navSession != null) {
            navSession.clearBindings();
        }
    }

    /**
     * Convenience wrapper over {@link #setupTabs(String[], int)} that translates every tab key once
     * and automatically registers each tab for deep-link navigation.
     */
    public TabController setupTabsByKeys(String[] tabKeys, int initialIndex) {
        if (tabKeys == null || tabKeys.length == 0) {
            throw new IllegalArgumentException("Tab keys must not be empty");
        }
        String[] titles = new String[tabKeys.length];
        for (int i = 0; i < tabKeys.length; i++) {
            titles[i] = Translator.get(tabKeys[i]);
        }
        TabController tc = setupTabs(titles, initialIndex);
        for (int i = 0; i < tabKeys.length; i++) {
            bindTab(i, tabKeys[i]);
        }
        return tc;
    }

    public void addOnEnterSettledListener(Runnable listener) {
        if (listener == null || dismissing) return;
        if (enterSettled) {
            MainThread.post(() -> {
                if (!dismissing && dialog.isShowing() && !activity.isFinishing()) {
                    listener.run();
                }
            });
            return;
        }
        enterSettledListeners.add(listener);
    }

    private void notifyEnterSettled() {
        if (enterSettled || dismissing) return;
        enterSettled = true;
        if (enterSettledListeners.isEmpty()) return;
        List<Runnable> pending = new ArrayList<>(enterSettledListeners);
        enterSettledListeners.clear();
        for (Runnable r : pending) {
            if (dismissing || !dialog.isShowing() || activity.isFinishing()) break;
            r.run();
        }
    }

    public int getTabCount() {
        return rootPage.tabPager != null ? rootPage.tabPager.scrollViews.length : 0;
    }

    public boolean selectTab(int index, boolean animate) {
        if (rootPage.tabPager == null || index < 0 || index >= rootPage.tabPager.scrollViews.length) {
            return false;
        }
        rootPage.tabPager.selectTab(index, animate, true);
        return true;
    }

    /**
     * Finds the root tab index whose container holds {@code target}, or {@code -1} if this sheet
     * is not tabbed or {@code target} is outside tab pages (e.g. pinned header).
     */
    public int findTabIndexContaining(View target) {
        if (target == null || rootPage.tabPager == null) return -1;
        LinearLayout[] cols = rootPage.tabPager.tabContents;
        View cur = target;
        while (cur != null) {
            for (int i = 0; i < cols.length; i++) {
                if (cur == cols[i]) return i;
            }
            android.view.ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return -1;
    }

    /**
     * Switches to the tab containing {@code target} if the sheet uses {@link #setupTabs}.
     */
    public boolean selectTabContainingView(View target, boolean animate) {
        int idx = findTabIndexContaining(target);
        if (idx < 0) return false;
        rootPage.tabPager.selectTab(idx, animate, true);
        return true;
    }

    /**
     * Scrolls the active scrollable pane so {@code target} is visible near the top.
     */
    public void scrollToView(View target, boolean smooth) {
        scrollToViewCentered(target, smooth, null);
    }

    /**
     * Smoothly scrolls the pane containing {@code target} so {@code target} lands comfortably
     * in the upper-center of the viewport, then invokes {@code onArrived}.
     */
    public void scrollToViewCentered(View target, boolean smooth, Runnable onArrived) {
        if (target == null || dismissing) {
            if (onArrived != null) onArrived.run();
            return;
        }
        ScrollView targetSv = activeScrollView;
        int tabIdx = findTabIndexContaining(target);
        if (tabIdx >= 0 && rootPage.tabPager != null) {
            if (rootPage.tabPager.currentTab != tabIdx) {
                rootPage.tabPager.selectTab(tabIdx, smooth, true);
            }
            targetSv = rootPage.tabPager.scrollViews[tabIdx];
        }
        final ScrollView sv = targetSv;
        if (sv == null || sv.getChildCount() == 0) {
            if (onArrived != null) onArrived.run();
            return;
        }
        Runnable perform = () -> {
            if (dismissing || sv.getChildCount() == 0 || !sv.isAttachedToWindow()) {
                if (onArrived != null && !dismissing) onArrived.run();
                return;
            }
            View ancestor = sv.getChildAt(0);
            if (!isDescendantOf(target, ancestor)) {
                if (onArrived != null) onArrived.run();
                return;
            }
            int relTop = 0;
            View cur = target;
            while (cur != null && cur != ancestor && cur != sv) {
                relTop += cur.getTop();
                android.view.ViewParent parent = cur.getParent();
                cur = parent instanceof View ? (View) parent : null;
            }
            int viewportH = sv.getHeight();
            int maxScroll = Math.max(0, ancestor.getHeight() - viewportH);
            int targetY = computeCenteredScrollY(
                    relTop, target.getHeight(), viewportH, maxScroll, AndroidHelpers.dp(activity, 18));
            smoothScrollViewTo(sv, targetY, smooth, onArrived);
        };
        if (sv.getHeight() > 0 && target.getHeight() > 0) {
            sv.post(perform);
        } else {
            sv.postDelayed(perform, 32L);
        }
    }

    private static boolean isDescendantOf(View view, View ancestor) {
        View cur = view;
        while (cur != null) {
            if (cur == ancestor) return true;
            android.view.ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return false;
    }

    static int computeCenteredScrollY(int relTop, int targetH, int viewportH, int maxScroll, int minTopInsetPx) {
        if (maxScroll <= 0) return 0;
        int desiredOffset = viewportH > 0
                ? Math.max(minTopInsetPx, (viewportH - Math.max(0, targetH)) / 3)
                : minTopInsetPx;
        int raw = relTop - desiredOffset;
        return Math.max(0, Math.min(maxScroll, raw));
    }

    private void smoothScrollViewTo(ScrollView sv, int targetY, boolean smooth, Runnable onArrived) {
        cancelScrollAnimator();
        int startY = sv.getScrollY();
        int delta = Math.abs(targetY - startY);
        if (!smooth || !areAnimationsEnabled() || delta <= 4) {
            sv.scrollTo(0, targetY);
            if (onArrived != null && !dismissing) onArrived.run();
            return;
        }
        float density = activity.getResources().getDisplayMetrics().density;
        long duration = Math.max(180L, Math.min(380L, Math.round(150f + delta / Math.max(1f, 4.5f * density))));
        final int[] lastAppliedY = {startY};
        ValueAnimator anim = ValueAnimator.ofInt(startY, targetY);
        anim.setDuration(duration);
        anim.setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f));
        anim.addUpdateListener(a -> {
            if (dismissing || !sv.isAttachedToWindow()) {
                a.cancel();
                return;
            }
            if (Math.abs(sv.getScrollY() - lastAppliedY[0]) > 16) {
                // User manually scrolled; yield immediately without fighting their gesture.
                a.cancel();
                return;
            }
            int nextY = (Integer) a.getAnimatedValue();
            lastAppliedY[0] = nextY;
            sv.scrollTo(0, nextY);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
                if (scrollAnimator == animation) scrollAnimator = null;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (scrollAnimator == animation) scrollAnimator = null;
                if (!cancelled && !dismissing && onArrived != null) {
                    onArrived.run();
                }
            }
        });
        scrollAnimator = anim;
        anim.start();
    }

    private void cancelScrollAnimator() {
        if (scrollAnimator != null) {
            ValueAnimator a = scrollAnimator;
            scrollAnimator = null;
            a.cancel();
        }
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
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 40));
        tabLp.setMargins(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        rootPage.pinnedBox.setVisibility(View.VISIBLE);
        rootPage.pinnedBox.addView(tabBar, tabLp);
        rootPage.tabBarView = tabBar;

        // Replace rootPage's single ScrollView with the swipeable HorizontalTabPager
        if (rootPage.scrollView != null && rootPage.scrollView.getParent() == rootPage.rootView) {
            rootPage.rootView.removeView(rootPage.scrollView);
        }

        int bottomInset = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        int contentBottom = (keyboardInsetsEnabled && appliedImeInsetBottom > 0)
                ? AndroidHelpers.dp(activity, 14)
                : (bottomInset + AndroidHelpers.dp(activity, 22));

        UiSheetTabPager pager = new UiSheetTabPager(
                activity, this, titles.length, safeInitial, tabBar, contentBottom, rootPage.scrollHairline);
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
            subPageHeightPx = Math.max(getVisibleSheetHeight(), Math.round(dragSheet.computeMaxSheetHeight() * 0.85f));
            dragSheet.requestLayout();
        }
        int navBottom = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        int contentBottom = (keyboardInsetsEnabled && appliedImeInsetBottom > 0)
                ? AndroidHelpers.dp(activity, 14)
                : (navBottom + AndroidHelpers.dp(activity, 22));
        PageEntry prev = pageStack.get(pageStack.size() - 1);
        PageEntry next = createPageEntry(pageTitle, null, Math.max(0, contentBottom - AndroidHelpers.dp(activity, 22)), onPop);
        next.applyContentBottomPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 6), contentBottom);
        pageStack.add(next);
        activeScrollView = next.getCurrentScrollView();
        pageContainer.addView(next.rootView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        float dir = rtl ? -1f : 1f;
        float w = pageContainer.getWidth() > 0 ? pageContainer.getWidth() : AndroidHelpers.dp(activity, 360);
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
        float w = pageContainer.getWidth() > 0 ? pageContainer.getWidth() : AndroidHelpers.dp(activity, 360);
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

        // Paint an opaque surface on the top sliding page during transitions so it cleanly
        // covers the parallax page underneath (including root pops after pageStack removal).
        PageEntry top = removeOutgoingOnEnd ? outgoing : incoming;
        top.rootView.setBackgroundColor(palette.baseBg);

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
        anim.setInterpolator(drawerInterpolator());
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            incoming.rootView.setTranslationX(incomingStartX * (1f - t));
            incoming.rootView.setAlpha(incomingStartAlpha + (1f - incomingStartAlpha) * t);
            outgoing.rootView.setTranslationX(outgoingStartX + (outgoingEndX - outgoingStartX) * t);
            outgoing.rootView.setAlpha(1f + (outgoingEndAlpha - 1f) * t);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (pageAnimator == animation) {
                    pageAnimator = null;
                }
                if (cancelled || dismissing) {
                    return;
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
        incoming.syncHairline(AndroidHelpers.dp(activity, 14));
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
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AndroidHelpers.dp(activity, 0.75f))));

        final int fadeDist = AndroidHelpers.dp(activity, 14);
        ScrollView sv = createStyledScrollView(activity, bottomInsetPx + AndroidHelpers.dp(activity, 22), hairline, fadeDist);
        LinearLayout col = (LinearLayout) sv.getChildAt(0);
        pageRoot.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View footerHairline = new View(activity);
        footerHairline.setBackgroundColor(palette.divider);
        footerHairline.setVisibility(View.GONE);
        pageRoot.addView(footerHairline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AndroidHelpers.dp(activity, 0.75f))));

        LinearLayout footerBox = new LinearLayout(activity);
        footerBox.setOrientation(LinearLayout.VERTICAL);
        footerBox.setVisibility(View.GONE);
        pageRoot.addView(footerBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return new PageEntry(title, subtitle, pageRoot, pinnedBox, hairline, sv, col, footerHairline, footerBox, onPop);
    }

    ScrollView createStyledScrollView(
            Context ctx, int bottomPadPx, final View hairline, final int fadeDistPx) {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        sv.setClipToPadding(false);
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
        col.setPadding(AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 6), AndroidHelpers.dp(ctx, 14), bottomPadPx);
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
        syncRootTitleInteractive(!showBack);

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
        if (rootLeftBtn != null && rootLeftConfigured) {
            rootLeftBtn.animate().cancel();
            if (!showBack) {
                rootLeftBtn.setVisibility(View.VISIBLE);
                rootLeftBtn.setEnabled(true);
                rootLeftBtn.setScaleX(0.85f);
                rootLeftBtn.setScaleY(0.85f);
                rootLeftBtn.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(160)
                        .withEndAction(null)
                        .start();
            } else {
                rootLeftBtn.setEnabled(false);
                rootLeftBtn.animate()
                        .alpha(0f)
                        .scaleX(0.85f)
                        .scaleY(0.85f)
                        .setDuration(150)
                        .withEndAction(() -> rootLeftBtn.setVisibility(View.INVISIBLE))
                        .start();
            }
        }
    }

    private void runPendingPagePopCallbacks() {
        for (int i = pageStack.size() - 1; i >= 1; i--) {
            pageStack.get(i).runPopOnce();
        }
    }

    public void present(boolean light) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (navSession != null) {
            navSession.prepareBeforePresent();
        }
        this.maxScrimAlpha = light ? 66 : 122;
        this.dismissing = false;
        this.enterSettled = false;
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
                float startY = visibleH > 0 ? visibleH + AndroidHelpers.dp(activity, 8) : AndroidHelpers.dp(activity, 340);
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
        if (navSession != null) {
            navSession.onPresented();
        }
    }

    public void dismiss() {
        animateDismiss(0f);
    }

    public void showToast(String text) {
        showToast(text, false);
    }

    public void showToast(String text, boolean isError) {
        if (dismissing || TextUtils.isEmpty(text)) return;
        MainThread.runOrPost(() -> {
            if (dismissing || activity.isFinishing() || activity.isDestroyed()) return;
            TextView tv = attachToastOverlay();
            if (isError) {
                int errBg = palette.tokens.dangerRed;
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(AndroidHelpers.dp(activity, 20));
                bg.setColor(errBg);
                tv.setBackground(bg);
                tv.setTextColor(ContrastGuard.bestOnColor(errBg));
            } else {
                tv.setBackground(UiDesign.createFloatingToastDrawable(activity, palette, AndroidHelpers.dp(activity, 20)));
                tv.setTextColor(UiDesign.floatingToastTextColor(palette));
            }
            animateToastBanner(tv, text, isError ? 2200L : 1800L);
        });
    }

    private void applyRootLeftButtonStyle(ImageView btn, UiDesign.Palette p, Drawable icon, boolean accentActive) {
        if (accentActive) {
            int pad = AndroidHelpers.dp(activity, 10);
            btn.setPadding(pad, pad, pad, pad);
            btn.setImageDrawable(icon);
            btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable accentBg = new GradientDrawable();
            accentBg.setShape(GradientDrawable.OVAL);
            accentBg.setColor(p.accentBlue);
            btn.setBackground(accentBg);
            btn.setForeground(UiDesign.createPillRippleOverlay(
                    ContrastGuard.withAlpha(p.tokens.onAccentText, 56), AndroidHelpers.dp(activity, 20)));
        } else {
            UiDesign.styleHeaderCircleButton(btn, activity, p, icon);
        }
    }

    private int computeToastBottomMargin(int navBottom, int imeBottom) {
        int baseMargin = (keyboardInsetsEnabled && imeBottom > 0)
                ? AndroidHelpers.dp(activity, 14)
                : (navBottom + AndroidHelpers.dp(activity, 32));
        if (!pageStack.isEmpty()) {
            PageEntry top = pageStack.get(pageStack.size() - 1);
            if (top != null && top.hasPinnedFooter() && top.footerBox.getVisibility() == View.VISIBLE) {
                int footerH = top.footerBox.getHeight();
                if (footerH <= 0) {
                    footerH = top.footerBox.getMeasuredHeight();
                }
                if (footerH <= 0) {
                    footerH = AndroidHelpers.dp(activity, 64);
                }
                return Math.max(baseMargin, footerH + AndroidHelpers.dp(activity, 12));
            }
        }
        return baseMargin;
    }

    private void clearToastOverlay() {
        if (toastHideHolder[0] != null) {
            MainThread.removeCallbacks(toastHideHolder[0]);
        }
        toastHideHolder[0] = null;
        if (attachedToastView != null) {
            attachedToastView.animate().cancel();
            attachedToastView.setVisibility(View.GONE);
        }
    }

    private TextView attachToastOverlay() {
        if (attachedToastView != null) {
            return attachedToastView;
        }
        TextView toastView = new TextView(activity);
        toastView.setTextColor(UiDesign.floatingToastTextColor(palette));
        toastView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        toastView.setTypeface(AndroidHelpers.mediumTypeface());
        toastView.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 9), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 9));
        toastView.setBackground(UiDesign.createFloatingToastDrawable(activity, palette, AndroidHelpers.dp(activity, 20)));
        toastView.setElevation(AndroidHelpers.dp(activity, 6));
        toastView.setAlpha(0f);
        toastView.setVisibility(View.GONE);

        int navH = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
        int imeH = Math.max(0, appliedImeInsetBottom);
        FrameLayout.LayoutParams toastLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        toastLp.bottomMargin = computeToastBottomMargin(navH, imeH);
        scrim.addView(toastView, toastLp);
        attachedToastView = toastView;
        return toastView;
    }

    private void animateToastBanner(TextView tv, String text, long holdMs) {
        if (tv == null) return;
        if (toastHideHolder[0] != null) {
            MainThread.removeCallbacks(toastHideHolder[0]);
        }
        int slidePx = AndroidHelpers.dp(activity, 12);
        if (tv.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            int navH = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getNavBarHeight(activity);
            int imeH = Math.max(0, appliedImeInsetBottom);
            int targetBottom = computeToastBottomMargin(navH, imeH);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tv.getLayoutParams();
            if (lp.bottomMargin != targetBottom) {
                lp.bottomMargin = targetBottom;
                tv.setLayoutParams(lp);
            }
        }
        tv.setText(text);
        tv.setVisibility(View.VISIBLE);
        tv.animate().withEndAction(null).cancel();
        tv.setAlpha(0f);
        tv.setTranslationY(slidePx);
        tv.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
        Runnable hide = () -> {
            if (dismissing) return;
            tv.animate()
                    .alpha(0f)
                    .translationY(slidePx)
                    .setDuration(160)
                    .withEndAction(() -> tv.setVisibility(View.GONE))
                    .start();
        };
        toastHideHolder[0] = hide;
        MainThread.postDelayed(hide, holdMs);
    }

    int getApronPx() {
        return apronPx;
    }

    boolean isFixedHeight() {
        return fixedHeight;
    }

    float getExpansionProgress() {
        return expansionProgress;
    }

    int getStatusBarInsetTop() {
        return appliedStatusInsetTop;
    }

    boolean canExpandToFullScreen() {
        if (!expandable) return false;
        if (expansionProgress > 0.001f) return true;
        int fullH = dragSheet.getFullHeightPx();
        int peekH = dragSheet.getPeekHeightPx();
        return fullH > peekH + AndroidHelpers.dp(activity, 20);
    }

    float getCurrentExpansionOffsetPx() {
        return expansionProgress * dragSheet.getExpansionSpanPx();
    }

    private int lastLayoutExpandPx = -1;

    void setExpansionProgress(float progress) {
        float clamped = Math.max(0f, Math.min(1f, progress));
        this.expansionProgress = clamped;
        applyExpansionVisuals();
        int nextExpandPx = Math.round(clamped * dragSheet.getExpansionSpanPx());
        if (lastLayoutExpandPx < 0 || Math.abs(nextExpandPx - lastLayoutExpandPx) >= 1) {
            lastLayoutExpandPx = nextExpandPx;
            dragSheet.requestLayout();
        }
    }

    private void applyExpansionVisuals() {
        int topPad = computeTopInsetPaddingPx(appliedStatusInsetTop, expansionProgress);
        setPaddingSafe(dragSheet, 0, topPad, 0, apronPx);
        updateCornerRadius(dragSheet.getTranslationY());
    }

    private void updateCornerRadius(float translationY) {
        float nextRadius = computeCornerRadiusPx(
                baseTopRadiusPx, expansionProgress, translationY, cornerMorphDistPx);
        if (Math.abs(nextRadius - currentCornerRadiusPx) >= 0.25f) {
            currentCornerRadiusPx = nextRadius;
            dragSheet.invalidateOutline();
        }
    }

    int getSubPageHeightPx() {
        return subPageHeightPx;
    }

    boolean isRtl() {
        return rtl;
    }

    boolean isDismissing() {
        return dismissing;
    }

    boolean isPageTransitioning() {
        return pageTransitioning;
    }

    boolean hasPushedPages() {
        return pageStack.size() > 1;
    }

    ScrollView getActiveScrollView() {
        return activeScrollView;
    }

    public String getPendingNavigationTarget() {
        return navSession != null ? navSession.getTargetOptionId() : null;
    }

    void onRootTabScrollViewChanged(ScrollView sv) {
        rootPage.scrollView = sv;
        if (pageStack.size() == 1) {
            activeScrollView = sv;
        }
    }

    void interruptActiveAnimatorIfIdle() {
        if (!dismissing && activeAnimator != null) {
            cancelActiveAnimator();
        }
    }

    boolean beginEdgeSwipe() {
        if (pageStack.size() <= 1 || pageTransitioning) return false;
        cancelPageAnimator();
        PageEntry top = pageStack.get(pageStack.size() - 1);
        PageEntry prev = pageStack.get(pageStack.size() - 2);
        top.rootView.setBackgroundColor(palette.baseBg);
        prev.rootView.setVisibility(View.VISIBLE);
        return true;
    }

    void updateEdgeSwipe(float inwardPx) {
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

    void finishEdgeSwipe(float inwardPx, float inwardVel, boolean allowCommit, float density) {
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
            cancelPageAnimator();
            pageTransitioning = true;
            final float startTopX = top.rootView.getTranslationX();
            final float startPrevX = prev.rootView.getTranslationX();
            final float targetPrevX = -dir * w * PARALLAX_RATIO;
            final float startPrevAlpha = prev.rootView.getAlpha();
            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(190L);
            anim.setInterpolator(drawerInterpolator());
            anim.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                top.rootView.setTranslationX(startTopX * (1f - t));
                prev.rootView.setTranslationX(startPrevX + (targetPrevX - startPrevX) * t);
                prev.rootView.setAlpha(startPrevAlpha + (0.88f - startPrevAlpha) * t);
            });
            anim.addListener(new AnimatorListenerAdapter() {
                private boolean cancelled = false;

                @Override
                public void onAnimationCancel(Animator animation) {
                    cancelled = true;
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (pageAnimator == animation) pageAnimator = null;
                    if (cancelled || dismissing) return;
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

    int getVisibleSheetHeight() {
        return Math.max(0, dragSheet.getHeight() - apronPx);
    }

    void setSheetOffset(float translationY) {
        float minTy = -apronPx * 0.85f;
        float clamped = Math.max(minTy, translationY);
        dragSheet.setTranslationY(clamped);
        updateCornerRadius(clamped);
        int alpha = computeScrimAlpha(maxScrimAlpha, clamped, getVisibleSheetHeight());
        scrimBg.setColor(Color.argb(alpha, 0, 0, 0));
    }

    void setGrabHandleEngaged(boolean engaged) {
        grabHandle.animate().cancel();
        grabHandle.animate()
                .scaleX(engaged ? 1.18f : 1f)
                .alpha(engaged ? 1f : 0.78f)
                .setDuration(engaged ? 110 : 160)
                .setInterpolator(drawerInterpolator())
                .start();
    }

    public void hideKeyboard() {
        View focused = dialog != null ? dialog.getCurrentFocus() : null;
        AndroidHelpers.hideKeyboard(activity, focused != null ? focused : dragSheet);
    }

    static boolean areAnimationsEnabled() {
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
            notifyEnterSettled();
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(startY, 0f);
        anim.setDuration(300);
        anim.setInterpolator(drawerInterpolator());
        anim.addUpdateListener(a -> setSheetOffset((float) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (activeAnimator == animation) {
                    activeAnimator = null;
                }
                if (!cancelled && !dismissing) {
                    notifyEnterSettled();
                }
            }
        });
        activeAnimator = anim;
        anim.start();
    }

    void animateSnapBack(float velocityY) {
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

    /**
     * Springs smoothly in the unified sheet coordinate (0 = PEEK, -expandSpan = FULL SCREEN)
     * with Apple WWDC velocity handoff from the user's release gesture.
     */
    void animateToExpansion(float targetExpansion, float releaseVelocityY) {
        if (dismissing) return;
        cancelActiveAnimator();
        final float clampedTarget = Math.max(0f, Math.min(1f, targetExpansion));
        final float span = dragSheet.getExpansionSpanPx();
        if (span <= 1f || !areAnimationsEnabled()) {
            setSheetOffset(0f);
            setExpansionProgress(clampedTarget);
            return;
        }
        final float startCoord = dragSheet.getTranslationY() - (expansionProgress * span);
        final float targetCoord = -clampedTarget * span;
        final float x0 = startCoord - targetCoord;
        if (Math.abs(x0) < 0.5f && Math.abs(dragSheet.getTranslationY()) < 0.5f) {
            setSheetOffset(0f);
            setExpansionProgress(clampedTarget);
            return;
        }
        final float density = activity.getResources().getDisplayMetrics().density;
        final float clampedVel = Math.max(-4500f * density, Math.min(4500f * density, releaseVelocityY));
        final float zeta = Math.abs(clampedVel) > 320f * density ? 0.90f : 1.0f;
        final float settleSec = 0.40f;

        ValueAnimator anim = ValueAnimator.ofFloat(0f, settleSec);
        anim.setDuration(Math.round(settleSec * 1000f));
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            float tSec = (float) a.getAnimatedValue();
            float coord = targetCoord + evaluateSpring(x0, clampedVel, tSec, SPRING_OMEGA, zeta);
            applyUnifiedDragCoord(coord, span);
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (activeAnimator == animation) {
                    activeAnimator = null;
                    if (!cancelled && !dismissing) {
                        setSheetOffset(0f);
                        setExpansionProgress(clampedTarget);
                    }
                }
            }
        });
        activeAnimator = anim;
        anim.start();
    }

    void applyUnifiedDragCoord(float coord, float expandSpan) {
        if (coord >= 0f) {
            if (expansionProgress > 0f) {
                setExpansionProgress(0f);
            }
            setSheetOffset(coord);
        } else if (expandSpan > 1f && coord >= -expandSpan) {
            if (Math.abs(dragSheet.getTranslationY()) > 0.1f) {
                setSheetOffset(0f);
            }
            setExpansionProgress(-coord / expandSpan);
        } else {
            if (expandSpan > 1f && expansionProgress < 1f) {
                setExpansionProgress(1f);
            }
            float overshoot = expandSpan > 1f ? (coord + expandSpan) : coord;
            setSheetOffset(applyRubberBand(overshoot, apronPx * 0.65f));
        }
    }

    void animateDismiss(float velocityY) {
        if (dismissing) return;
        dismissing = true;
        pageTransitioning = false;
        pendingAfterPop = null;
        enterSettledListeners.clear();
        clearToastOverlay();
        hideKeyboard();
        cancelActiveAnimator();
        cancelPageAnimator();
        cancelScrollAnimator();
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
        float targetTy = visibleH + AndroidHelpers.dp(activity, 8);
        float remaining = Math.max(0f, targetTy - currentTy);
        long duration = velocityY > 0f
                ? computeDismissDurationMs(remaining, velocityY)
                : 190L;
        ValueAnimator anim = ValueAnimator.ofFloat(currentTy, targetTy);
        anim.setDuration(duration);
        anim.setInterpolator(drawerInterpolator());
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

    void cancelActiveAnimator() {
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

    enum ReleaseAction {
        DISMISS,
        SNAP_PEEK,
        SNAP_EXPANDED
    }

    static final float UNIFIED_PEEK_RATIO = 0.80f;

    /**
     * Computes the single unified resting PEEK height across all sheets so every standard sheet
     * opens at a consistent detent (~80% of screen height) with generous room to drag up to 100%
     * full screen. Compact popups ({@code maxHeightDp < 520}) and tall tablets ({@code > 1050dp})
     * still honor their explicit {@code maxHeightDp} ceiling.
     */
    static int computePeekMaxHeight(
            int availHeightPx, int statusBarInsetPx, float maxHeightRatio, int maxHeightDp, float density) {
        if (availHeightPx <= 0) return 0;
        float d = Math.max(1f, density);
        boolean isCompactDialog = maxHeightDp > 0 && maxHeightDp < 520;
        float ratio = isCompactDialog
                ? Math.max(0.2f, Math.min(1f, maxHeightRatio))
                : Math.min(UNIFIED_PEEK_RATIO, Math.max(0.2f, maxHeightRatio));
        int ratioCap = Math.round(availHeightPx * ratio);
        int belowStatusCap = Math.max(0, availHeightPx - Math.max(0, statusBarInsetPx) - Math.round(12f * d));
        int cap = Math.min(ratioCap, belowStatusCap);
        boolean applyDpCap = isCompactDialog || (maxHeightDp > 0 && (availHeightPx / d) > 1050f);
        if (applyDpCap) {
            cap = Math.min(cap, Math.round(maxHeightDp * d));
        }
        return Math.max(0, cap);
    }

    /**
     * Smoothly morphs the sheet top corner radius from {@code baseRadiusPx} (at PEEK) to
     * {@code 0} (at 100% full screen).
     */
    static float computeCornerRadiusPx(
            float baseRadiusPx, float expansionProgress, float translationY, float morphDistancePx) {
        if (baseRadiusPx <= 0f) return 0f;
        float exp = Math.max(0f, Math.min(1f, expansionProgress));
        if (exp >= 0.999f && translationY > 0f && morphDistancePx > 0f) {
            float pullFraction = Math.max(0f, Math.min(1f, translationY / morphDistancePx));
            return baseRadiusPx * pullFraction;
        }
        return baseRadiusPx * (1f - exp);
    }

    /** Smoothly ramps internal top padding from {@code 0} (peek) to {@code statusBarInsetPx} (full screen). */
    static int computeTopInsetPaddingPx(int statusBarInsetPx, float expansionProgress) {
        if (statusBarInsetPx <= 0) return 0;
        float exp = Math.max(0f, Math.min(1f, expansionProgress));
        return Math.round(statusBarInsetPx * exp);
    }

    /** Apple WWDC exponential momentum projection for snapping between sheet detents. */
    static float projectDisplacement(float velocityPxPerSec) {
        final float decel = 0.992f;
        return (velocityPxPerSec / 1000f) * decel / (1f - decel);
    }

    /**
     * Resolves the target detent or dismissal when the user releases a vertical sheet drag.
     * Unified coordinate: {@code 0 = PEEK}, {@code -expandSpan = EXPANDED}, {@code > 0 = dismiss pull}.
     *
     * <p>Dragging down from {@code EXPANDED} always settles back to the resting {@code PEEK} detent
     * unless the user intentionally drags all the way past {@code PEEK} and past the distance
     * dismiss threshold in a single continuous stroke.
     */
    static ReleaseAction resolveReleaseAction(
            boolean startedExpanded,
            boolean canExpand,
            float currentCoord,
            float expandSpan,
            float velocityY,
            float visibleSheetHeight,
            float density) {
        if (!canExpand || expandSpan <= 1f) {
            return shouldDismissOnRelease(currentCoord, velocityY, visibleSheetHeight, density)
                    ? ReleaseAction.DISMISS
                    : ReleaseAction.SNAP_PEEK;
        }
        float d = Math.max(1f, density);
        if (startedExpanded) {
            float distThreshold = Math.min(visibleSheetHeight * 0.28f, 140f * d);
            if (currentCoord >= distThreshold && distThreshold > 0f) {
                return ReleaseAction.DISMISS;
            }
            float projected = currentCoord + projectDisplacement(velocityY);
            return projected <= (-expandSpan * 0.5f)
                    ? ReleaseAction.SNAP_EXPANDED
                    : ReleaseAction.SNAP_PEEK;
        }
        if (currentCoord > 0f && shouldDismissOnRelease(currentCoord, velocityY, visibleSheetHeight, density)) {
            return ReleaseAction.DISMISS;
        }
        float projected = currentCoord + projectDisplacement(velocityY);
        return projected <= (-expandSpan * 0.5f)
                ? ReleaseAction.SNAP_EXPANDED
                : ReleaseAction.SNAP_PEEK;
    }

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

    private static int getStatusBarHeight(Context ctx) {
        try {
            int id = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
            return id > 0 ? ctx.getResources().getDimensionPixelSize(id) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int getNavBarHeight(Context ctx) {
        try {
            int id = ctx.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            return id > 0 ? ctx.getResources().getDimensionPixelSize(id) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static void setPaddingSafe(View view, int l, int t, int r, int b) {
        if (view == null) return;
        if (view.getPaddingLeft() == l && view.getPaddingTop() == t
                && view.getPaddingRight() == r && view.getPaddingBottom() == b) {
            return;
        }
        if (view.isInLayout()) {
            view.post(() -> {
                if (view.getPaddingLeft() != l || view.getPaddingTop() != t
                        || view.getPaddingRight() != r || view.getPaddingBottom() != b) {
                    view.setPadding(l, t, r, b);
                }
            });
        } else {
            view.setPadding(l, t, r, b);
        }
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
            owner.clearToastOverlay();
            owner.runPendingPagePopCallbacks();
            try {
                if (isShowing()) {
                    super.dismiss();
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
