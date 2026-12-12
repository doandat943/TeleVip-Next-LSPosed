package com.magiii.televipnext.settings.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.CoreFeatureCatalog;
import com.magiii.televipnext.core.config.FeatureHookBootstrapper;
import com.magiii.televipnext.core.config.SettingsTierCatalog;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.chats.FullAccountHistoryExporter;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.updater.BuildIdentity;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SettingsActivity {

    private static final int TAB_PRIVACY = 0;
    private static final int TAB_CHATS = 1;
    private static final int TAB_APPEARANCE = 2;
    private static final int TAB_TOOLS = 3;

    final Context context;

    private static final int TAB_COUNT = 4;

    final Handler uiHandler = new Handler(Looper.getMainLooper());
    private FrameLayout rootView;
    private int currentTab = TAB_PRIVACY;

    private UiDesign.TabBar tabBar;
    private SettingsTabPagerView tabPager;
    private final ScrollView[] tabScrollViews = new ScrollView[TAB_COUNT];
    private final LinearLayout[] tabContainers = new LinearLayout[TAB_COUNT];
    boolean isRtl = false;
    private int lastHeaderPadTop = 0;
    private int lastNavPadBottom = 0;
    private int appliedNavInsetBottom = -1;
    private int appliedImeInsetBottom = -1;
    private UpdateManager.Listener updateListener;

    private UiDesign.Palette currentPalette;
    private String cachedClientName;
    final NativeFeatureChipController nativeChipController;
    final SettingsSearchOverlayController searchController;
    private TextView floatingToastView;
    private Runnable hideToastRunnable;
    private final RestartChangeTracker restartTracker = new RestartChangeTracker();
    private ImageView headerRestartBtn;
    private LinearLayout headerRestartBanner;
    private TextView headerRestartBannerText;
    private Runnable onBackClick;
    private Runnable onWelcomeUnlocked;
    private WelcomeGate welcomeGate;
    private boolean welcomeUnlockedForSession = false;
    private boolean lastLightTheme;
    private LinearLayout normalHeader;

    final Map<String, Runnable> rowUiSyncRunners = new HashMap<>();
    final Map<String, List<Runnable>> dependentRowSyncRunners = new HashMap<>();
    private final SettingsEntryCardBuilder.SettingsModeBarHandle[] modeBarHandles =
            new SettingsEntryCardBuilder.SettingsModeBarHandle[TAB_COUNT];
    private final View[] showAllFooterViews = new View[TAB_COUNT];
    private final List<SectionModeBinding> sectionModeBindings = new ArrayList<>();
    private final Set<String> advancedSearchKeys = new HashSet<>();

    public SettingsActivity(Context context) {
        this.context = context;
        this.nativeChipController = new NativeFeatureChipController(context, new NativeFeatureChipController.Host() {
            @Override
            public void showToast(String text, long durationMs) {
                showFloatingToast(text, durationMs);
            }

            @Override
            public void hideToastImmediate() {
                hideFloatingToastImmediate();
            }

            @Override
            public void syncUiForKeys(Set<String> keys) {
                if (keys != null) {
                    for (String k : keys) {
                        Runnable sync = rowUiSyncRunners.get(k);
                        if (sync != null) {
                            sync.run();
                        }
                        SettingsRowBuilder.notifyDependentRows(SettingsActivity.this, k);
                    }
                }
                updateHeaderRestartIndicator();
            }
        });
        this.searchController = new SettingsSearchOverlayController(new SettingsSearchOverlayController.Host() {
            @Override public Context getContext() { return SettingsActivity.this.context; }
            @Override public Handler getUiHandler() { return uiHandler; }
            @Override public boolean isRtl() { return isRtl; }
            @Override public UiDesign.Palette getCurrentPalette() { return currentPalette; }
            @Override public View getRootView() { return rootView; }
            @Override public LinearLayout getNormalHeader() { return normalHeader; }
            @Override public SettingsTabPagerView getTabPager() { return tabPager; }
            @Override public ScrollView getTabScrollView(int tab) { return tab >= 0 && tab < TAB_COUNT ? tabScrollViews[tab] : null; }
            @Override public LinearLayout getTabContainer(int tab) { return tab >= 0 && tab < TAB_COUNT ? tabContainers[tab] : null; }
            @Override public int getTabCount() { return TAB_COUNT; }
            @Override public ImageView createCircleIconButton(UiDesign.Palette p, Drawable icon) { return SettingsActivity.this.createCircleIconButton(p, icon); }
            @Override public ImageView createBorderlessIconButton(UiDesign.Palette p, Drawable icon) { return SettingsActivity.this.createBorderlessIconButton(p, icon); }
            @Override public LinearLayout createSurfaceCard(UiDesign.Palette p) { return SettingsActivity.this.createSurfaceCard(p); }
            @Override public View createHairlineDivider(UiDesign.Palette p) { return SettingsActivity.this.createHairlineDivider(p); }
            @Override public String buildSubtitleText(ConfigItem item) { return SettingsRowBuilder.buildSubtitleText(item); }
            @Override public void ensureSearchEntryVisible(String key, String parentKey) {
                if (!SettingsTierCatalog.isSimpleModeEnabled()) return;
                if ((key != null && advancedSearchKeys.contains(key))
                        || (parentKey != null && advancedSearchKeys.contains(parentKey))) {
                    applySettingsMode(false, false, true);
                }
            }
        });
    }

    public boolean isViewAttached() {
        return rootView != null && rootView.isAttachedToWindow();
    }

    public void setOnWelcomeUnlocked(Runnable callback) {
        this.onWelcomeUnlocked = callback;
    }

    public boolean isWelcomeGateActive() {
        return welcomeGate != null && welcomeGate.isActive();
    }

    public boolean canSwipeBack(MotionEvent ev) {
        if (isWelcomeGateActive()) {
            return true;
        }
        if (searchController.isSearchActive()) {
            return false;
        }
        if (currentTab == TAB_PRIVACY) {
            return true;
        }
        if (ev == null || rootView == null) {
            return false;
        }
        int width = rootView.getWidth();
        float x = ev.getX();
        float edgeSlop = dp(32);
        return isRtl && width > 0 ? (x >= width - edgeSlop) : (x <= edgeSlop);
    }

    public boolean handleBackPress(boolean invoked) {
        if (isWelcomeGateActive()) {
            return false;
        }
        if (searchController.isSearchActive()) {
            if (invoked) {
                searchController.closeSearch();
            }
            return true;
        }
        return false;
    }

    public void onHostResume() {
        nativeChipController.onHostResumed();
        updateHeaderRestartIndicator();
        if (rootView != null && lastLightTheme != Theme.isLight()) {
            rebuildUi();
        }
    }

    public void onHostDestroy() {
        destroyWelcomeGate();
        searchController.onHostDestroy();
        clearTransientFeedback();
        nativeChipController.clear();
        rowUiSyncRunners.clear();
        dependentRowSyncRunners.clear();
        clearSettingsModeBindings();
        if (updateListener != null) {
            UpdateManager.removeListener(updateListener);
            updateListener = null;
        }
    }

    public View createView(Runnable onBackClick) {
        this.onBackClick = onBackClick;
        if (!ConfigManager.isAllowNativeClientFeatures()) {
            ConfigManager.reconcileMutualExclusion(context);
        }
        restartTracker.captureBaseline(ConfigManager.getItems());
        rootView = new FrameLayout(context);
        rootView.setClickable(true);
        rootView.setFocusable(true);
        rootView.setOnApplyWindowInsetsListener((v, insets) -> {
            int navBottom = UiDesign.resolveSystemBarBottomInset(insets, -1);
            int imeBottom = UiDesign.resolveImeBottomInset(context, insets, navBottom);
            if (navBottom != appliedNavInsetBottom || imeBottom != appliedImeInsetBottom) {
                appliedNavInsetBottom = navBottom;
                appliedImeInsetBottom = imeBottom;
                lastNavPadBottom = navBottom + dp(28);
                applyTabScrollPaddingDeferred(lastHeaderPadTop, lastNavPadBottom);
                searchController.updateBottomInset(navBottom, imeBottom);
                updateToastBottomMarginDeferred(Math.max(navBottom, imeBottom) + dp(22));
                if (welcomeGate != null) {
                    welcomeGate.updateNavBarInset(navBottom);
                }
            }
            return insets;
        });
        final ViewTreeObserver.OnWindowFocusChangeListener focusListener = hasFocus -> {
            if (hasFocus) {
                nativeChipController.onHostResumed();
            }
        };
        rootView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                try {
                    ViewTreeObserver vto = v.getViewTreeObserver();
                    if (vto != null && vto.isAlive()) {
                        vto.removeOnWindowFocusChangeListener(focusListener);
                        vto.addOnWindowFocusChangeListener(focusListener);
                    }
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                try {
                    ViewTreeObserver vto = v.getViewTreeObserver();
                    if (vto != null && vto.isAlive()) {
                        vto.removeOnWindowFocusChangeListener(focusListener);
                    }
                } catch (Throwable ignored) {
                }
                clearTransientFeedback();
            }
        });
        rebuildUi();
        return rootView;
    }

    private void toggleTheme(View anchorView) {
        boolean wasLight = Theme.isLight();
        boolean switched = Theme.toggleDayNight(anchorView);
        if (!switched) {
            return;
        }
        boolean nowLight = Theme.isLight();
        if (nowLight != wasLight) {
            rebuildUi(nowLight);
        } else {
            rebuildUi(!wasLight);
            if (rootView != null) {
                rootView.postDelayed(this::rebuildUi, 250);
            }
        }
    }

    void rebuildUi() {
        rebuildUi(Theme.isLight());
    }

    private void rebuildUi(boolean light) {
        if (rootView == null) return;
        clearTransientFeedback();
        nativeChipController.clear();
        if (updateListener != null) {
            UpdateManager.removeListener(updateListener);
            updateListener = null;
        }
        isRtl = Translator.isRtl();
        rootView.setLayoutDirection(isRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        rootView.removeAllViews();
        tabBar = null;
        tabPager = null;
        headerRestartBtn = null;
        headerRestartBanner = null;
        headerRestartBannerText = null;
        floatingToastView = null;
        normalHeader = null;
        rowUiSyncRunners.clear();
        dependentRowSyncRunners.clear();
        clearSettingsModeBindings();
        for (int i = 0; i < TAB_COUNT; i++) {
            tabScrollViews[i] = null;
            tabContainers[i] = null;
        }

        lastLightTheme = light;
        final UiDesign.Palette p = UiDesign.Palette.of(light);
        currentPalette = p;
        cachedClientName = ClientManager.getCurrentDisplayName(context);
        nativeChipController.reset(p, isRtl, cachedClientName);
        rootView.setBackground(UiDesign.createAuroraBackground(p));

        try {
            int statusH = getDimenPx("status_bar_height");
            int navH = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getDimenPx("navigation_bar_height");
            int imeH = Math.max(0, appliedImeInsetBottom);
            lastHeaderPadTop = statusH + dp(108);
            lastNavPadBottom = navH + dp(28);
            searchController.resetForRebuild(statusH + dp(70), Math.max(navH, imeH) + dp(28));

            // 1. 4-page horizontal pager with independent Pull-to-Search vertical ScrollViews
            tabPager = new SettingsTabPagerView(context, new SettingsTabPagerView.Host() {
                @Override public int getTabCount() { return TAB_COUNT; }
                @Override public int getCurrentTab() { return currentTab; }
                @Override public void setCurrentTab(int tab) { currentTab = tab; }
                @Override public UiDesign.TabBar getTabBar() { return tabBar; }
                @Override public boolean isRtl() { return isRtl; }
            });
            for (int i = 0; i < TAB_COUNT; i++) {
                LinearLayout pageCol = new LinearLayout(context);
                pageCol.setOrientation(LinearLayout.VERTICAL);

                ScrollView sv = searchController.createPullToSearchScrollView(pageCol, p);
                sv.setVerticalScrollBarEnabled(false);
                sv.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
                sv.setClipToPadding(false);
                sv.setPadding(0, lastHeaderPadTop, 0, lastNavPadBottom);
                sv.addView(pageCol, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                tabScrollViews[i] = sv;
                tabContainers[i] = pageCol;
                tabPager.addView(sv, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }
            rootView.addView(tabPager, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            populateContent(p);

            AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
            if (activePack.isActive()) {
                float pDensity = AtmosphereEngine.resolveEffectiveParticleDensity(DesignConfig.getState(), activePack);
                if (pDensity > 0.02f) {
                    ParticleOverlayView particles = new ParticleOverlayView(context);
                    particles.configure(activePack, p.light, pDensity);
                    rootView.addView(particles, new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                }
            }

            // 2. Pull-to-Search floating hint pill (shown while pulling down at top)
            LinearLayout pullHintPill = searchController.createPullHintPill(p);
            FrameLayout.LayoutParams pullLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            pullLp.topMargin = lastHeaderPadTop + dp(4);
            rootView.addView(pullHintPill, pullLp);

            // 3. Top Header + Tab Bar overlay
            normalHeader = buildFloatingHeader(p, statusH);
            rootView.addView(normalHeader, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

            if (activePack.isActive() && activePack.headerMotif != AtmospherePack.HeaderMotif.NONE) {
                AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(context);
                headerDecor.configure(activePack, p.light);
                FrameLayout.LayoutParams decorLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, dp(34), Gravity.TOP);
                decorLp.topMargin = Math.max(0, statusH - dp(2));
                rootView.addView(headerDecor, decorLp);
            }

            // 4. Fullscreen Search Overlay (results + header, supports reverse Pull-to-Search dismiss)
            FrameLayout searchOverlay = searchController.createSearchOverlay(p, statusH);
            rootView.addView(searchOverlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            // 5. Full-screen first-run Welcome notice screen (with optional pre-checked @televipnext join)
            destroyWelcomeGate();
            if (!welcomeUnlockedForSession && WelcomeGate.shouldShowGate()) {
                welcomeGate = new WelcomeGate(
                        context, p, statusH, navH,
                        new WelcomeGate.Callbacks() {
                            @Override
                            public void onUnlocked(boolean justJoined) {
                                welcomeUnlockedForSession = true;
                                welcomeGate = null;
                                if (justJoined) {
                                    showFloatingToast(Translator.get(Keys.JoinedTeleVip), 2200L);
                                }
                                if (onWelcomeUnlocked != null) {
                                    onWelcomeUnlocked.run();
                                }
                            }

                            @Override
                            public void onCloseRequested() {
                                if (onBackClick != null) {
                                    onBackClick.run();
                                }
                            }
                        });
                rootView.addView(welcomeGate.getView(), new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }

            // 6. Floating Toast overlay (for native-feature double-tap hints & onboarding feedback)
            floatingToastView = buildFloatingToastView(p);
            FrameLayout.LayoutParams toastLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            toastLp.leftMargin = dp(20);
            toastLp.rightMargin = dp(20);
            toastLp.bottomMargin = Math.max(navH, imeH) + dp(22);
            rootView.addView(floatingToastView, toastLp);

            normalHeader.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                int h = b - t;
                int targetTop = h + dp(12);
                if (h > 0 && lastHeaderPadTop != targetTop) {
                    lastHeaderPadTop = targetTop;
                    applyTabScrollPaddingDeferred(targetTop, lastNavPadBottom);
                    searchController.updatePullHintTopMargin(targetTop + dp(4));
                }
            });

            tabPager.jumpToTab(currentTab);
            if (rootView.isAttachedToWindow()) {
                rootView.requestApplyInsets();
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    private void applyTabScrollPaddingDeferred(int topPad, int bottomPad) {
        boolean defer = (normalHeader != null && normalHeader.isInLayout())
                || (rootView != null && rootView.isInLayout());
        for (int i = 0; i < TAB_COUNT; i++) {
            final ScrollView sv = tabScrollViews[i];
            if (sv == null) continue;
            if (sv.getPaddingTop() == topPad && sv.getPaddingBottom() == bottomPad) continue;
            Runnable apply = () -> {
                if (sv.getPaddingTop() != topPad || sv.getPaddingBottom() != bottomPad) {
                    sv.setPadding(0, topPad, 0, bottomPad);
                }
            };
            if (defer || sv.isInLayout()) {
                sv.post(apply);
            } else {
                apply.run();
            }
        }
    }

    private void updateToastBottomMarginDeferred(int targetBottomMargin) {
        final TextView tv = floatingToastView;
        if (tv == null || !(tv.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tv.getLayoutParams();
        if (lp.bottomMargin == targetBottomMargin) return;
        Runnable apply = () -> {
            if (tv != floatingToastView || !(tv.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
            FrameLayout.LayoutParams cur = (FrameLayout.LayoutParams) tv.getLayoutParams();
            if (cur.bottomMargin != targetBottomMargin) {
                cur.bottomMargin = targetBottomMargin;
                tv.setLayoutParams(cur);
            }
        };
        if (tv.isInLayout() || (rootView != null && rootView.isInLayout())) {
            tv.post(apply);
        } else {
            apply.run();
        }
    }

    void onDesignChanged() {
        if (rootView == null) return;
        rebuildUi();
        rootView.setAlpha(0.88f);
        rootView.animate().alpha(1f).setDuration(140).start();
    }

    private LinearLayout buildFloatingHeader(UiDesign.Palette p, int statusH) {
        LinearLayout headerBox = new LinearLayout(context);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.setBackground(UiDesign.createTopScrimDrawable(p));

        View updateDot = new View(context);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(Color.rgb(34, 197, 94));
        updateDot.setBackground(dotBg);
        updateBrandDot(updateDot, UpdateManager.getState());
        updateListener = (state, release) -> {
            updateBrandDot(updateDot, state);
            updateHeaderRestartIndicator();
        };
        UpdateManager.addListener(updateListener);

        Drawable themeIcon = p.light
                ? UiDesign.UiIcons.moonIcon(p.usesFloatingChrome ? p.textPrimary : p.textSecondary)
                : UiDesign.UiIcons.sunIcon(p.usesFloatingChrome ? p.textPrimary : p.textSecondary);

        String[] tabTitles = new String[]{
                Translator.get(Keys.TabPrivacy),
                Translator.get(Keys.TabChats),
                Translator.get(Keys.TabAppearance),
                Translator.get(Keys.TabTools)
        };

        final AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        final boolean hasAtm = activePack.isActive();
        if (p.usesFloatingChrome) {
            headerBox.setPadding(0, statusH + dp(hasAtm ? 16 : 8), 0, dp(10));

            LinearLayout topBar = new LinearLayout(context);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(dp(14), 0, dp(14), 0);

            ImageView backBtn = createCircleIconButton(p, UiDesign.UiIcons.backArrow(p.textPrimary));
            backBtn.setContentDescription("Back");
            backBtn.setOnClickListener(v -> {
                if (onBackClick != null) onBackClick.run();
            });

            FrameLayout brandSlot = new FrameLayout(context);
            LinearLayout.LayoutParams brandSlotLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            brandSlotLp.leftMargin = dp(8);
            brandSlotLp.rightMargin = dp(8);

            LinearLayout brandPill = new LinearLayout(context);
            brandPill.setOrientation(LinearLayout.HORIZONTAL);
            brandPill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            brandPill.setGravity(Gravity.CENTER_VERTICAL);
            brandPill.setMinimumHeight(dp(40));
            brandPill.setPadding(dp(8), dp(6), dp(10), dp(6));
            brandPill.setBackground(UiDesign.createPillDrawable(p, dp(20)));
            brandPill.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(20)));
            UiDesign.attachPressScale(brandPill);
            brandPill.setOnClickListener(v -> CreditsSheet.show(context, this::rebuildUi));

            ImageView emblemIv = new ImageView(context);
            emblemIv.setImageDrawable(UiDesign.UiIcons.brandEmblemDrawable(p, dp(8)));
            LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(dp(24), dp(24));

            TextView titleTv = new TextView(context);
            titleTv.setText(Translator.get(Keys.SettingsTitle));
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams titleTextLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
            ImageView chevronIv = new ImageView(context);
            chevronIv.setImageDrawable(UiDesign.UiIcons.chevronRight(p.textMuted, isRtl));
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(14), dp(14));

            TextView devBadge = BuildIdentity.isDevBuild() ? createHeaderDevBadge(p) : null;
            if (isRtl) {
                chevLp.rightMargin = dp(4);
                dotLp.rightMargin = dp(6);
                emblemLp.leftMargin = dp(8);
                brandPill.addView(chevronIv, chevLp);
                brandPill.addView(updateDot, dotLp);
                if (devBadge != null) {
                    LinearLayout.LayoutParams devLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    devLp.rightMargin = dp(6);
                    brandPill.addView(devBadge, devLp);
                }
                if (hasAtm) {
                    ImageView packIv = new ImageView(context);
                    packIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, p.accentBlue));
                    LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(16), dp(16));
                    hLp.rightMargin = dp(5);
                    brandPill.addView(packIv, hLp);
                }
                brandPill.addView(titleTv, titleTextLp);
                brandPill.addView(emblemIv, emblemLp);
            } else {
                emblemLp.rightMargin = dp(8);
                dotLp.leftMargin = dp(6);
                chevLp.leftMargin = dp(4);
                brandPill.addView(emblemIv, emblemLp);
                brandPill.addView(titleTv, titleTextLp);
                if (hasAtm) {
                    ImageView packIv = new ImageView(context);
                    packIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, p.accentBlue));
                    LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(16), dp(16));
                    hLp.leftMargin = dp(5);
                    brandPill.addView(packIv, hLp);
                }
                if (devBadge != null) {
                    LinearLayout.LayoutParams devLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    devLp.leftMargin = dp(6);
                    brandPill.addView(devBadge, devLp);
                }
                brandPill.addView(updateDot, dotLp);
                brandPill.addView(chevronIv, chevLp);
            }

            brandSlot.addView(brandPill, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40), Gravity.CENTER));

            LinearLayout actionPill = new LinearLayout(context);
            actionPill.setOrientation(LinearLayout.HORIZONTAL);
            actionPill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            actionPill.setGravity(Gravity.CENTER_VERTICAL);
            actionPill.setBackground(UiDesign.createPillDrawable(p, dp(21)));

            ImageView searchBtn = new ImageView(context);
            searchBtn.setImageDrawable(UiDesign.UiIcons.searchIcon(p.textPrimary));
            searchBtn.setContentDescription(Translator.get(Keys.SearchSettingsHint));
            searchBtn.setScaleType(ImageView.ScaleType.CENTER);
            searchBtn.setPadding(dp(9), dp(10), dp(9), dp(10));
            searchBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(21)));
            UiDesign.attachPressScale(searchBtn);
            searchBtn.setOnClickListener(v -> searchController.openSearch());

            View searchThemeDivider = new View(context);
            searchThemeDivider.setBackgroundColor(p.divider);

            ImageView themeBtn = new ImageView(context);
            themeBtn.setImageDrawable(themeIcon);
            themeBtn.setContentDescription(p.light ? "Dark mode" : "Light mode");
            themeBtn.setScaleType(ImageView.ScaleType.CENTER);
            themeBtn.setPadding(dp(9), dp(10), dp(9), dp(10));
            themeBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(21)));
            UiDesign.attachPressScale(themeBtn);
            themeBtn.setOnClickListener(v -> toggleTheme(v));

            View actionDivider = new View(context);
            actionDivider.setBackgroundColor(p.divider);

            ImageView restartBtn = new ImageView(context);
            restartBtn.setScaleType(ImageView.ScaleType.CENTER);
            restartBtn.setPadding(dp(9), dp(10), dp(9), dp(10));
            restartBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(21)));
            UiDesign.attachPressScale(restartBtn);
            headerRestartBtn = restartBtn;
            updateHeaderRestartIndicator();
            restartBtn.setContentDescription(Translator.get(Keys.RestartApp));
            restartBtn.setOnClickListener(v -> restartHostApp(v));

            if (isRtl) {
                actionPill.addView(restartBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
                actionPill.addView(actionDivider, new LinearLayout.LayoutParams(Math.max(1, dp(0.75f)), dp(18)));
                actionPill.addView(themeBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
                actionPill.addView(searchThemeDivider, new LinearLayout.LayoutParams(Math.max(1, dp(0.75f)), dp(18)));
                actionPill.addView(searchBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));

                topBar.addView(actionPill);
                topBar.addView(brandSlot, brandSlotLp);
                topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));
            } else {
                actionPill.addView(searchBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
                actionPill.addView(searchThemeDivider, new LinearLayout.LayoutParams(Math.max(1, dp(0.75f)), dp(18)));
                actionPill.addView(themeBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
                actionPill.addView(actionDivider, new LinearLayout.LayoutParams(Math.max(1, dp(0.75f)), dp(18)));
                actionPill.addView(restartBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));

                topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));
                topBar.addView(brandSlot, brandSlotLp);
                topBar.addView(actionPill);
            }

            headerBox.addView(topBar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            UiDesign.SegmentedTabBar segBar = new UiDesign.SegmentedTabBar(context, tabTitles, p, currentTab);
            tabBar = segBar;
            LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
            tabLp.setMargins(dp(14), dp(10), dp(14), 0);
            headerBox.addView(segBar, tabLp);
        } else {
            headerBox.setPadding(0, statusH + dp(hasAtm ? 12 : 0), 0, p.tokens.spec.useSegmentedTabs ? dp(8) : 0);

            // Top Bar: [Back] [Title] [Theme | Restart | About]
            LinearLayout topBar = new LinearLayout(context);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(dp(6), 0, dp(6), 0);

            ImageView backBtn = createBorderlessIconButton(p, UiDesign.UiIcons.backArrow(p.textPrimary));
            backBtn.setContentDescription("Back");
            backBtn.setOnClickListener(v -> {
                if (onBackClick != null) onBackClick.run();
            });

            FrameLayout titleSlot = new FrameLayout(context);

            LinearLayout titleGroup = new LinearLayout(context);
            titleGroup.setOrientation(LinearLayout.HORIZONTAL);
            titleGroup.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            titleGroup.setGravity(Gravity.CENTER_VERTICAL | (isRtl ? Gravity.RIGHT : Gravity.LEFT));
            titleGroup.setPadding(dp(8), dp(6), dp(8), dp(6));
            titleGroup.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(10)));
            titleGroup.setOnClickListener(v -> CreditsSheet.show(context, this::rebuildUi));

            TextView titleTv = new TextView(context);
            titleTv.setText(Translator.get(Keys.SettingsTitle));
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
            titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            titleTv.setLetterSpacing(-0.02f);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleTv.setGravity(Gravity.CENTER_VERTICAL | (isRtl ? Gravity.RIGHT : Gravity.LEFT));
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams titleTextLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

            TextView classicDevBadge = BuildIdentity.isDevBuild() ? createHeaderDevBadge(p) : null;
            if (isRtl) {
                if (classicDevBadge != null) {
                    LinearLayout.LayoutParams devLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    devLp.rightMargin = dp(6);
                    titleGroup.addView(classicDevBadge, devLp);
                }
                if (hasAtm) {
                    ImageView packIv = new ImageView(context);
                    packIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, p.accentBlue));
                    LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(18), dp(18));
                    hLp.rightMargin = dp(6);
                    titleGroup.addView(packIv, hLp);
                }
                titleGroup.addView(titleTv, titleTextLp);
            } else {
                titleGroup.addView(titleTv, titleTextLp);
                if (hasAtm) {
                    ImageView packIv = new ImageView(context);
                    packIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, p.accentBlue));
                    LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(18), dp(18));
                    hLp.leftMargin = dp(6);
                    titleGroup.addView(packIv, hLp);
                }
                if (classicDevBadge != null) {
                    LinearLayout.LayoutParams devLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    devLp.leftMargin = dp(6);
                    titleGroup.addView(classicDevBadge, devLp);
                }
            }
            titleSlot.addView(titleGroup, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL | (isRtl ? Gravity.RIGHT : Gravity.LEFT)));

            ImageView searchBtn = createBorderlessIconButton(p, UiDesign.UiIcons.searchIcon(p.textSecondary));
            searchBtn.setContentDescription(Translator.get(Keys.SearchSettingsHint));
            searchBtn.setOnClickListener(v -> searchController.openSearch());

            ImageView themeBtn = createBorderlessIconButton(p, themeIcon);
            themeBtn.setContentDescription(p.light ? "Dark mode" : "Light mode");
            themeBtn.setOnClickListener(v -> toggleTheme(v));

            ImageView restartBtn = createBorderlessIconButton(p, null);
            headerRestartBtn = restartBtn;
            updateHeaderRestartIndicator();
            restartBtn.setContentDescription(Translator.get(Keys.RestartApp));
            restartBtn.setOnClickListener(v -> restartHostApp(v));

            FrameLayout infoSlot = new FrameLayout(context);
            ImageView infoBtn = createBorderlessIconButton(p, UiDesign.UiIcons.infoIcon(p.textSecondary));
            infoBtn.setContentDescription(Translator.get(Keys.CreditsTitle));
            infoBtn.setOnClickListener(v -> CreditsSheet.show(context, this::rebuildUi));
            infoSlot.addView(infoBtn, new FrameLayout.LayoutParams(dp(40), dp(40)));

            FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP | Gravity.END);
            dotLp.topMargin = dp(7);
            dotLp.setMarginEnd(dp(7));
            infoSlot.addView(updateDot, dotLp);

            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(40), dp(40));
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (isRtl) {
                titleLp.rightMargin = dp(4);
                topBar.addView(infoSlot, iconLp);
                topBar.addView(restartBtn, iconLp);
                topBar.addView(themeBtn, iconLp);
                topBar.addView(searchBtn, iconLp);
                topBar.addView(titleSlot, titleLp);
                topBar.addView(backBtn, iconLp);
            } else {
                titleLp.leftMargin = dp(4);
                topBar.addView(backBtn, iconLp);
                topBar.addView(titleSlot, titleLp);
                topBar.addView(searchBtn, iconLp);
                topBar.addView(themeBtn, iconLp);
                topBar.addView(restartBtn, iconLp);
                topBar.addView(infoSlot, iconLp);
            }

            headerBox.addView(topBar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));

            if (p.tokens.spec.useSegmentedTabs) {
                UiDesign.SegmentedTabBar segBar = new UiDesign.SegmentedTabBar(context, tabTitles, p, currentTab);
                tabBar = segBar;
                LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
                tabLp.setMargins(dp(14), dp(4), dp(14), 0);
                headerBox.addView(segBar, tabLp);
            } else {
                UiDesign.UnderlineTabBar underlineBar = new UiDesign.UnderlineTabBar(context, tabTitles, p, currentTab);
                tabBar = underlineBar;
                LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
                tabLp.setMargins(dp(8), 0, dp(8), 0);
                headerBox.addView(underlineBar, tabLp);

                View bottomRule = new View(context);
                bottomRule.setBackgroundColor(p.divider);
                headerBox.addView(bottomRule, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.75f))));
            }
        }

        tabBar.setOnTabSelectedListener(index -> {
            if (tabPager != null) {
                tabPager.springToTab(index, 0f);
            }
        });

        LinearLayout restartBanner = new LinearLayout(context);
        restartBanner.setOrientation(LinearLayout.HORIZONTAL);
        restartBanner.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        restartBanner.setGravity(Gravity.CENTER_VERTICAL);
        restartBanner.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setCornerRadius(dp(12));
        bannerBg.setColor(p.restartBadgeBg);
        bannerBg.setStroke(Math.max(1, dp(1f)), p.restartBadgeBorder);
        restartBanner.setBackground(bannerBg);
        restartBanner.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(12)));
        UiDesign.attachPressScale(restartBanner);
        restartBanner.setVisibility(View.GONE);
        restartBanner.setOnClickListener(v -> restartHostApp(v));

        ImageView bannerIcon = new ImageView(context);
        bannerIcon.setImageDrawable(UiDesign.UiIcons.restartIcon(p.restartBadgeText));
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(dp(15), dp(15));

        TextView bannerText = new TextView(context);
        bannerText.setTextColor(p.restartBadgeText);
        bannerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        bannerText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bannerText.setSingleLine(true);
        bannerText.setEllipsize(TextUtils.TruncateAt.END);
        bannerText.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        bannerText.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView bannerBtn = new TextView(context);
        bannerBtn.setText(Translator.get(Keys.RestartApp));
        bannerBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        bannerBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        bannerBtn.setTextColor(ContrastGuard.bestOnColor(p.restartBadgeText));
        bannerBtn.setSingleLine(true);
        bannerBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable pillFill = new GradientDrawable();
        pillFill.setCornerRadius(dp(8));
        pillFill.setColor(p.restartBadgeText);
        bannerBtn.setBackground(pillFill);
        bannerBtn.setOnClickListener(v -> restartHostApp(v));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);

        if (isRtl) {
            biLp.leftMargin = dp(8);
            btLp.leftMargin = dp(8);
            restartBanner.addView(bannerBtn, bbLp);
            restartBanner.addView(bannerText, btLp);
            restartBanner.addView(bannerIcon, biLp);
        } else {
            biLp.rightMargin = dp(8);
            btLp.rightMargin = dp(8);
            restartBanner.addView(bannerIcon, biLp);
            restartBanner.addView(bannerText, btLp);
            restartBanner.addView(bannerBtn, bbLp);
        }
        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bannerLp.setMargins(dp(14), dp(8), dp(14), 0);
        headerBox.addView(restartBanner, bannerLp);
        headerRestartBanner = restartBanner;
        headerRestartBannerText = bannerText;
        updateHeaderRestartIndicator();
        return headerBox;
    }

    private ImageView createCircleIconButton(UiDesign.Palette p, Drawable icon) {
        ImageView btn = new ImageView(context);
        if (icon != null) btn.setImageDrawable(icon);
        btn.setScaleType(ImageView.ScaleType.CENTER);
        btn.setPadding(dp(9), dp(9), dp(9), dp(9));
        btn.setBackground(UiDesign.createPillDrawable(p, dp(21)));
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(21)));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private ImageView createBorderlessIconButton(UiDesign.Palette p, Drawable icon) {
        ImageView btn = new ImageView(context);
        if (icon != null) btn.setImageDrawable(icon);
        btn.setScaleType(ImageView.ScaleType.CENTER);
        btn.setPadding(dp(9), dp(9), dp(9), dp(9));
        btn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(20)));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private void populateContent(UiDesign.Palette p) {
        List<ConfigItem> items = ConfigManager.getItems();

        // Parse ConfigManager items into logical sections by HEADER
        List<SectionData> featureSections = new ArrayList<>();
        SectionData current = null;

        for (ConfigItem item : items) {
            if (item == null) continue;
            int type = item.getType();
            if (type == ConfigItem.DIVIDER) {
                current = null;
                continue;
            }
            if (type == ConfigItem.HEADER) {
                current = new SectionData(item.getKey());
                featureSections.add(current);
            } else if (type == ConfigItem.INFO) {
                if (current != null) {
                    current.footnotes.add(item);
                }
            } else if (current != null) {
                if (item == ConfigManager.hideBottomBarTabs && !HideBottomBarTabs.isSupported()) {
                    continue;
                }
                current.items.add(item);
            }
        }

        int hMargin = dp(p.usesFloatingChrome ? 12 : 14);
        int bMargin = dp(p.usesFloatingChrome ? 14 : 16);
        final boolean simpleMode = SettingsTierCatalog.isSimpleModeEnabled();

        int[] hiddenCountPerTab = new int[TAB_COUNT];
        for (SectionData sec : featureSections) {
            int tab = resolveTabForSection(sec.headerKey);
            hiddenCountPerTab[tab] += SettingsTierCatalog.countHiddenItems(sec.items, true);
        }

        final Runnable selectSimpleMode = () -> applySettingsMode(true, true, true);
        final Runnable selectAdvancedMode = () -> applySettingsMode(false, true, true);

        if (FeatureHookBootstrapper.isTeleVipPaused()) {
            for (int i = 0; i < TAB_COUNT; i++) {
                if (tabContainers[i] != null) {
                    tabContainers[i].addView(
                            SettingsEntryCardBuilder.buildSafeModeWarningBanner(this, p),
                            marginLp(hMargin, 0, hMargin, bMargin));
                }
            }
        }

        for (int i = 0; i < TAB_COUNT; i++) {
            if (tabContainers[i] != null) {
                SettingsEntryCardBuilder.SettingsModeBarHandle handle = SettingsEntryCardBuilder.buildSettingsModeBar(
                        this, p, simpleMode, hiddenCountPerTab[i], selectSimpleMode, selectAdvancedMode);
                modeBarHandles[i] = handle;
                tabContainers[i].addView(handle.card, marginLp(hMargin, 0, hMargin, bMargin));
            }
        }

        LinearLayout appearanceCol = tabContainers[TAB_APPEARANCE];
        if (appearanceCol != null) {
            searchController.setIndexingContext(
                    TAB_APPEARANCE, getTabTitle(TAB_APPEARANCE), Translator.get(Keys.DesignStudioTitle));
            LinearLayout styleCard = SettingsEntryCardBuilder.buildDesignStudioEntryCard(this, p);
            String designExtra = Translator.get(Keys.DesignMaterialClean) + " "
                    + Translator.get(Keys.DesignMaterialYou) + " "
                    + Translator.get(Keys.DesignMaterialLiquidGlass) + " "
                    + Translator.get(Keys.DesignMaterialNeonAurora) + " "
                    + Translator.get(Keys.DesignPackVietnamNonLa) + " "
                    + Translator.get(Keys.DesignPackTet) + " "
                    + Translator.get(Keys.DesignPackChristmas) + " "
                    + Translator.get(Keys.DesignPackSakura) + " "
                    + Translator.get(Keys.DesignAtmosphereTitleHat) + " "
                    + Translator.get(Keys.DesignAtmosphereChatBg) + " "
                    + Translator.get(Keys.DesignReducedMotion) + " "
                    + Translator.get(Keys.DesignTelegramThemeSection) + " "
                    + Translator.get(Keys.DesignApplyThemeToTelegram) + " "
                    + Translator.get(Keys.DesignTelegramAccents) + " "
                    + Translator.get(Keys.DesignTelegramSurfaces) + " "
                    + Translator.get(Keys.DesignTelegramBubbles) + " "
                    + Translator.get(Keys.DesignChatWallpaperMode) + " "
                    + Translator.get(Keys.DesignChatWallpaperTint) + " "
                    + Translator.get(Keys.DesignChatWallpaperDim) + " "
                    + Translator.get(Keys.DesignAmoledBlack) + " amoled black snow santa hat non la holiday wallpaper "
                    + "non la vietnam tet trung thu sakura korea halloween fireworks theme custom material you reduced motion "
                    + "monet bubble wallpaper dim attheme telegram theme accent surface background gradient pattern photo";
            searchController.registerSearchEntry(Keys.DesignStudioTitle, styleCard,
                    Translator.get(Keys.DesignStudioTitle),
                    Translator.get(Keys.DesignStudioDesc),
                    null, designExtra);
            appearanceCol.addView(styleCard, marginLp(hMargin, 0, hMargin, bMargin));
        }

        // Prominent AI Platform & Centralized Vault cards at top of Tools tab
        LinearLayout toolsColTop = tabContainers[TAB_TOOLS];
        if (toolsColTop != null) {
            searchController.setIndexingContext(
                    TAB_TOOLS, getTabTitle(TAB_TOOLS), Translator.get(Keys.AiPlatform));
            LinearLayout aiPlatformCard = SettingsEntryCardBuilder.buildAiPlatformEntryCard(this, p);
            String aiExtra = Translator.get(Keys.AiTabProviders) + " "
                    + Translator.get(Keys.AiTabModels) + " "
                    + Translator.get(Keys.AiTabActions) + " "
                    + Translator.get(Keys.AiTabTools) + " "
                    + Translator.get(Keys.AiSyncModels)
                    + " ai llm openai claude anthropic gemini deepseek groq openrouter xai mistral ollama local model api key provider routing mcp";
            searchController.registerSearchEntry(Keys.AiPlatform, aiPlatformCard,
                    Translator.get(Keys.AiPlatform),
                    Translator.get(Keys.AiPlatformDesc),
                    null, aiExtra);
            toolsColTop.addView(aiPlatformCard, marginLp(hMargin, 0, hMargin, bMargin));

            searchController.setIndexingSectionTitle(Translator.get(Keys.VaultTitle));
            LinearLayout vaultCard = SettingsEntryCardBuilder.buildVaultEntryCard(this, p);
            String vaultExtra = Translator.get(Keys.VaultTabDeleted) + " "
                    + Translator.get(Keys.VaultTabEdited) + " "
                    + Translator.get(Keys.VaultTabManage) + " "
                    + Translator.get(Keys.VaultExportBtn) + " "
                    + Translator.get(Keys.VaultImportBtn) + " "
                    + Translator.get(Keys.ShowDeletedMessages) + " "
                    + Translator.get(Keys.EditsHistory)
                    + " vault archive backup export import zip json deleted edited media restore kho";
            searchController.registerSearchEntry(Keys.VaultTitle, vaultCard,
                    Translator.get(Keys.VaultTitle),
                    Translator.get(Keys.VaultSubtitle),
                    null, vaultExtra);
            toolsColTop.addView(vaultCard, marginLp(hMargin, 0, hMargin, bMargin));
        }

        // Render all feature sections once so toggling Simple/Advanced only animates visibility in-place
        for (SectionData sec : featureSections) {
            int tab = resolveTabForSection(sec.headerKey);
            String tabTitle = getTabTitle(tab);
            String sectionTitle = Translator.get(sec.headerKey);
            searchController.setIndexingContext(tab, tabTitle, sectionTitle);

            LinearLayout pageCol = tabContainers[tab];
            List<RowModeBinding> rowBindings = new ArrayList<>();
            LinearLayout card = buildSectionCard(sec.headerKey, sec.items, p, rowBindings);
            LinearLayout.LayoutParams cardLp = marginLp(hMargin, 0, hMargin, bMargin);
            if (pageCol != null) pageCol.addView(card, cardLp);

            List<View> footnoteViews = new ArrayList<>();
            for (ConfigItem note : sec.footnotes) {
                TextView noteTv = SettingsRowBuilder.buildFootnoteView(this, note, p);
                LinearLayout.LayoutParams noteLp = marginLp(
                        dp(22), p.usesInsideSectionHeaders ? -dp(4) : -dp(8), dp(22), bMargin);
                if (pageCol != null) pageCol.addView(noteTv, noteLp);
                footnoteViews.add(noteTv);
            }

            sectionModeBindings.add(new SectionModeBinding(
                    card, footnoteViews, rowBindings, p.usesInsideSectionHeaders));
        }

        // Settings Backup, Restore & Reset card at the bottom of Tools tab
        LinearLayout toolsCol = tabContainers[TAB_TOOLS];
        if (toolsCol != null) {
            searchController.setIndexingContext(
                    TAB_TOOLS, getTabTitle(TAB_TOOLS), Translator.get(Keys.SettingsBackupTitle));
            LinearLayout settingsBackupCard = SettingsEntryCardBuilder.buildSettingsBackupEntryCard(this, p);
            String backupExtra = Translator.get(Keys.SettingsBackupExportFile) + " "
                    + Translator.get(Keys.SettingsBackupImportFile) + " "
                    + Translator.get(Keys.SettingsBackupCopyJson) + " "
                    + Translator.get(Keys.SettingsBackupPasteJson) + " "
                    + Translator.get(Keys.FactoryResetSettings) + " "
                    + Translator.get(Keys.FactoryResetSettingsDesc)
                    + " settings config backup restore export import json clipboard reset default factory sao luu khoi phuc mac dinh dat lai cau hinh";
            searchController.registerSearchEntry(Keys.SettingsBackupTitle, settingsBackupCard,
                    Translator.get(Keys.SettingsBackupTitle),
                    Translator.get(Keys.SettingsBackupSubtitle),
                    null, backupExtra);
            toolsCol.addView(settingsBackupCard, marginLp(hMargin, 0, hMargin, bMargin));
            searchController.registerActionEntry(
                    Keys.FactoryResetSettings, TAB_TOOLS,
                    Translator.get(Keys.FactoryResetSettings),
                    Translator.get(Keys.FactoryResetSettingsDesc),
                    Translator.get(Keys.SettingsBackupTitle), getTabTitle(TAB_TOOLS),
                    "reset default factory clear preferences khoi phuc mac dinh dat lai",
                    () -> openSettingsBackupSheet(currentPalette != null ? currentPalette : p));
            searchController.registerActionEntry(
                    Keys.FullExportTitle, TAB_TOOLS,
                    Translator.get(Keys.FullExportTitle),
                    Translator.get(Keys.FullExportSubtitle),
                    Translator.get(Keys.SettingsBackupTitle), getTabTitle(TAB_TOOLS),
                    "export all chats accounts zip archive html json sao luu tin nhan",
                    () -> FullAccountHistoryExporter.showFullExportSheet(context));
        }

        for (int i = 0; i < TAB_COUNT; i++) {
            if (tabContainers[i] != null && hiddenCountPerTab[i] > 0) {
                View footer = SettingsEntryCardBuilder.buildShowAllAdvancedFooter(
                        this, p, hiddenCountPerTab[i], selectAdvancedMode);
                showAllFooterViews[i] = footer;
                tabContainers[i].addView(footer, marginLp(hMargin, 0, hMargin, bMargin));
            }
        }

        searchController.registerActionEntry(
                Keys.SettingsModeLabel, TAB_PRIVACY,
                Translator.get(Keys.SettingsModeLabel),
                simpleMode ? Translator.get(Keys.SettingsModeSimple) : Translator.get(Keys.SettingsModeAdvanced),
                Translator.get(Keys.SettingsModeLabel), getTabTitle(TAB_PRIVACY),
                "simple advanced mode basic expert don gian nang cao",
                () -> applySettingsMode(!SettingsTierCatalog.isSimpleModeEnabled(), true, true));

        indexCreditsSheetEntries();
        applySettingsModeUi(simpleMode, false);
    }

    private void clearSettingsModeBindings() {
        Arrays.fill(modeBarHandles, null);
        Arrays.fill(showAllFooterViews, null);
        sectionModeBindings.clear();
        advancedSearchKeys.clear();
    }

    private void applySettingsMode(boolean simpleMode, boolean animate, boolean showToast) {
        if (SettingsTierCatalog.isSimpleModeEnabled() == simpleMode) return;
        SettingsTierCatalog.setSimpleModeEnabled(simpleMode);
        applySettingsModeUi(simpleMode, animate);
        if (showToast) {
            showFloatingToast(Translator.get(simpleMode
                    ? Keys.SettingsModeSwitchedSimple
                    : Keys.SettingsModeSwitchedAdvanced), 1600L);
        }
    }

    private void applySettingsModeUi(boolean simpleMode, boolean animate) {
        if (animate && !AtmosphereEngine.isReducedMotion(context)) {
            LinearLayout activeCol = (currentTab >= 0 && currentTab < TAB_COUNT) ? tabContainers[currentTab] : null;
            if (activeCol != null && activeCol.isAttachedToWindow()) {
                TransitionManager.endTransitions(activeCol);
                TransitionSet set = new TransitionSet().setOrdering(TransitionSet.ORDERING_TOGETHER);
                ChangeBounds bounds = new ChangeBounds();
                bounds.setDuration(210L);
                bounds.setInterpolator(new DecelerateInterpolator(1.6f));
                Fade fadeIn = new Fade(Fade.IN);
                fadeIn.setDuration(180L);
                Fade fadeOut = new Fade(Fade.OUT);
                fadeOut.setDuration(120L);
                set.addTransition(bounds).addTransition(fadeIn).addTransition(fadeOut);
                TransitionManager.beginDelayedTransition(activeCol, set);
            }
        }

        for (int i = 0; i < TAB_COUNT; i++) {
            if (modeBarHandles[i] != null) {
                modeBarHandles[i].updateState(simpleMode, currentPalette);
            }
            if (showAllFooterViews[i] != null) {
                showAllFooterViews[i].setVisibility(simpleMode ? View.VISIBLE : View.GONE);
            }
        }

        for (SectionModeBinding sec : sectionModeBindings) {
            int visibleCount = 0;
            for (RowModeBinding row : sec.rows) {
                boolean show = !simpleMode || row.essential;
                row.container.setVisibility(show ? View.VISIBLE : View.GONE);
                if (show) {
                    visibleCount++;
                    if (!sec.usesInsideHeader && row.topDivider != null) {
                        row.topDivider.setVisibility(visibleCount == 1 ? View.GONE : View.VISIBLE);
                    }
                }
            }
            int secVis = visibleCount > 0 ? View.VISIBLE : View.GONE;
            sec.sectionView.setVisibility(secVis);
            for (View noteView : sec.footnoteViews) {
                noteView.setVisibility(secVis);
            }
        }
    }

    private void indexCreditsSheetEntries() {
        String creditsSection = Translator.get(Keys.CreditsTitle);
        String toolsTab = getTabTitle(TAB_TOOLS);
        Runnable openCredits = () -> CreditsSheet.show(context, this::rebuildUi);
        searchController.registerActionEntry(
                Keys.DeveloperChannel, TAB_TOOLS,
                Translator.get(Keys.DeveloperChannel),
                "@televipnext",
                creditsSection, toolsTab,
                "channel telegram televipnext news updates",
                openCredits);
        searchController.registerActionEntry(
                Keys.Language, TAB_TOOLS,
                Translator.get(Keys.Language),
                Translator.get(Keys.LanguageAuto),
                creditsSection, toolsTab,
                "language locale translation english vietnamese arabic russian spanish german french",
                () -> CreditsSheet.show(context, this::rebuildUi, Keys.Language));
        searchController.registerActionEntry(
                Keys.CheckForUpdates, TAB_TOOLS,
                Translator.get(Keys.CheckForUpdates),
                Translator.get(Keys.CheckForUpdatesDesc),
                creditsSection, toolsTab,
                "update version release download install auto check",
                openCredits);
        searchController.registerActionEntry(
                Keys.UpdateWhatsNew, TAB_TOOLS,
                Translator.get(Keys.UpdateWhatsNewTitle),
                Translator.get(Keys.UpdateWhatsNew),
                creditsSection, toolsTab,
                "changelog release notes whats new history",
                openCredits);
        searchController.registerActionEntry(
                Keys.BugReportTitle, TAB_TOOLS,
                Translator.get(Keys.BugReportTitle),
                Translator.get(Keys.BugReportSubtitle),
                creditsSection, toolsTab,
                "bug report diagnostics logs export issue crash",
                () -> CreditsSheet.show(context, this::rebuildUi, Keys.BugReportTitle));
        searchController.registerActionEntry(
                Keys.SupportedClientsTitle, TAB_TOOLS,
                Translator.get(Keys.SupportedClientsTitle),
                Translator.get(Keys.SupportedClientsSubtitle),
                creditsSection, toolsTab,
                "supported clients telegram nekogram ayugram forkgram cherrygram nagramx exteragram",
                () -> CreditsSheet.show(context, this::rebuildUi, Keys.SupportedClientsTitle));
        searchController.registerActionEntry(
                Keys.CreditsContributors, TAB_TOOLS,
                Translator.get(Keys.CreditsContributors),
                Translator.get(Keys.CreditsTagline),
                creditsSection, toolsTab,
                "credits about contributors authors github source code license",
                () -> CreditsSheet.show(context, this::rebuildUi, Keys.CreditsContributors));
    }

    private int resolveTabForSection(String headerKey) {
        return CoreFeatureCatalog.resolveTabIndexForSection(headerKey);
    }

    private LinearLayout buildSectionCard(
            String headerKey,
            List<ConfigItem> items,
            UiDesign.Palette p,
            List<RowModeBinding> rowBindingsOut) {
        if (Keys.LiquidGlassSettings.equals(headerKey)) {
            LinearLayout glassCard = SettingsEntryCardBuilder.buildLiquidGlassEntryCard(this, p);
            String glassExtra = Translator.get(Keys.LiquidGlass) + " "
                    + Translator.get(Keys.LiquidGlassPreset) + " "
                    + Translator.get(Keys.LiquidGlassOpacity) + " "
                    + Translator.get(Keys.LiquidGlassBubbleOpacity) + " "
                    + Translator.get(Keys.LiquidGlassIntensity) + " "
                    + Translator.get(Keys.LiquidGlassThickness) + " "
                    + Translator.get(Keys.LiquidGlassRefractIndex) + " "
                    + Translator.get(Keys.LiquidGlassChromatic) + " "
                    + Translator.get(Keys.LiquidGlassExpandAll)
                    + " glass blur opacity refraction chromatic crystal ios subtle bubble";
            searchController.registerSearchEntry(Keys.LiquidGlassSettings, glassCard,
                    Translator.get(Keys.LiquidGlassSettings),
                    Translator.getOrDefault(Keys.LiquidGlass + "Desc", null),
                    null, glassExtra);
            boolean glassEssential = SettingsTierCatalog.isEssentialKey(headerKey)
                    || SettingsTierCatalog.isEssentialKey(Keys.LiquidGlass);
            if (!glassEssential) {
                advancedSearchKeys.add(Keys.LiquidGlassSettings);
                advancedSearchKeys.add(Keys.LiquidGlass);
            }
            rowBindingsOut.add(new RowModeBinding(glassCard, null, glassEssential));
            return glassCard;
        }
        if (p.usesInsideSectionHeaders) {
            LinearLayout card = createSurfaceCard(p);

            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            headerRow.setGravity((isRtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            headerRow.setPadding(dp(16), dp(14), dp(16), dp(12));

            ImageView badge = new ImageView(context);
            badge.setImageDrawable(createSectionBadge(headerKey, p));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(28), dp(28));

            TextView headerTv = new TextView(context);
            headerTv.setText(Translator.get(headerKey));
            headerTv.setTextColor(p.tokens.accentText);
            headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            headerTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            headerTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            headerTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            if (isRtl) {
                badgeLp.leftMargin = dp(12);
                headerRow.addView(headerTv);
                headerRow.addView(badge, badgeLp);
            } else {
                badgeLp.rightMargin = dp(12);
                headerRow.addView(badge, badgeLp);
                headerRow.addView(headerTv);
            }
            card.addView(headerRow);

            for (ConfigItem item : items) {
                addBoundRowToCard(card, item, p, rowBindingsOut);
            }
            return card;
        }

        LinearLayout sectionWrap = new LinearLayout(context);
        sectionWrap.setOrientation(LinearLayout.VERTICAL);

        TextView headerTv = new TextView(context);
        headerTv.setText(Translator.get(headerKey));
        headerTv.setTextColor(p.tokens.accentText);
        headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        headerTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        headerTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        headerTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        headerTv.setPadding(dp(16), dp(2), dp(16), dp(7));
        sectionWrap.addView(headerTv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout card = createSurfaceCard(p);
        for (ConfigItem item : items) {
            addBoundRowToCard(card, item, p, rowBindingsOut);
        }

        sectionWrap.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return sectionWrap;
    }

    private void addBoundRowToCard(
            LinearLayout card,
            ConfigItem item,
            UiDesign.Palette p,
            List<RowModeBinding> rowBindingsOut) {
        if (item == null) return;
        int type = item.getType();
        View rowContainer = null;
        if (type == ConfigItem.SWITCH) {
            rowContainer = SettingsRowBuilder.buildSwitchItemContainer(this, item, p, false);
        } else if (type == ConfigItem.EXPANDABLE_SWITCH) {
            rowContainer = SettingsRowBuilder.buildExpandableItemContainer(this, item, p, false);
        } else if (type == ConfigItem.TEXT) {
            rowContainer = SettingsRowBuilder.buildTextItemContainer(this, item, p, false);
        }
        if (rowContainer == null) return;
        card.addView(rowContainer);

        View topDivider = (rowContainer instanceof ViewGroup && ((ViewGroup) rowContainer).getChildCount() > 0)
                ? ((ViewGroup) rowContainer).getChildAt(0)
                : null;
        boolean essential = SettingsTierCatalog.isEssentialKey(item.getKey());
        if (!essential) {
            if (item.getKey() != null && !item.getKey().isEmpty()) {
                advancedSearchKeys.add(item.getKey());
            }
            if (type == ConfigItem.EXPANDABLE_SWITCH && item.getChildren() != null) {
                for (ConfigItem child : item.getChildren()) {
                    if (child != null && child.getKey() != null && !child.getKey().isEmpty()) {
                        advancedSearchKeys.add(child.getKey());
                    }
                }
            }
        }
        rowBindingsOut.add(new RowModeBinding(rowContainer, topDivider, essential));
    }

    void restartHostApp(View anchor) {
        RestartTrampolineActivity.restartHost(Utils.getCurrentActivity());
    }

    void openSettingsBackupSheet(UiDesign.Palette p) {
        SettingsBackupSheet.show(context, p, this::onDesignChanged, () -> {
            onDesignChanged();
            showFloatingToast(Translator.get(Keys.FactoryResetSuccess), 2400L);
        });
    }

    private TextView createHeaderDevBadge(UiDesign.Palette p) {
        TextView badge = new TextView(context);
        badge.setText(BuildIdentity.getHeaderDevBadgeLabel());
        badge.setTextColor(UiDesign.devBadgeTextColor(p));
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badge.setSingleLine(true);
        badge.setPadding(dp(5.5f), dp(1.5f), dp(5.5f), dp(1.5f));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(6));
        bg.setColor(UiDesign.devBadgeBgColor(p));
        badge.setBackground(bg);
        return badge;
    }

    void updateHeaderRestartIndicator() {
        if (headerRestartBtn == null || currentPalette == null) return;
        int pending = restartTracker.countPendingChanges(ConfigManager.getItems());
        boolean updateNeedsRestart = UpdateManager.getState() == UpdateManager.State.INSTALLED_NEEDS_RESTART;
        boolean needsRestart = pending > 0 || updateNeedsRestart;
        int iconColor = needsRestart
                ? currentPalette.restartBadgeText
                : currentPalette.textSecondary;
        headerRestartBtn.setImageDrawable(UiDesign.UiIcons.restartIcon(iconColor));
        if (headerRestartBanner != null && headerRestartBannerText != null) {
            if (needsRestart) {
                headerRestartBannerText.setText(pending > 0
                        ? Translator.get(Keys.RestartPendingBanner, pending)
                        : Translator.get(Keys.RestartRequired));
                headerRestartBanner.setVisibility(View.VISIBLE);
            } else {
                headerRestartBanner.setVisibility(View.GONE);
            }
        }
    }

    private void updateBrandDot(View updateDot, UpdateManager.State state) {
        if (updateDot == null) return;
        boolean ready = state == UpdateManager.State.READY_TO_INSTALL
                || state == UpdateManager.State.INSTALLED_NEEDS_RESTART;
        updateDot.setVisibility(ready ? View.VISIBLE : View.GONE);
    }

    private TextView buildFloatingToastView(UiDesign.Palette p) {
        TextView tv = new TextView(context);
        tv.setTextColor(UiDesign.floatingToastTextColor(p));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tv.setPadding(dp(16), dp(9), dp(16), dp(9));
        tv.setBackground(UiDesign.createFloatingToastDrawable(p, dp(20)));
        tv.setElevation(dp(6));
        tv.setAlpha(0f);
        tv.setVisibility(View.GONE);
        return tv;
    }

    void showFloatingToast(String text, long durationMs) {
        if (floatingToastView == null || TextUtils.isEmpty(text)) return;
        if (hideToastRunnable != null) {
            uiHandler.removeCallbacks(hideToastRunnable);
            hideToastRunnable = null;
        }
        floatingToastView.setText(text);
        floatingToastView.setVisibility(View.VISIBLE);
        floatingToastView.bringToFront();
        floatingToastView.animate().withEndAction(null).cancel();
        floatingToastView.animate().alpha(1f).setDuration(150).start();
        hideToastRunnable = () -> {
            if (floatingToastView != null) {
                floatingToastView.animate().alpha(0f).setDuration(220)
                        .withEndAction(() -> {
                            if (floatingToastView != null) {
                                floatingToastView.setVisibility(View.GONE);
                            }
                        }).start();
            }
        };
        uiHandler.postDelayed(hideToastRunnable, durationMs);
    }

    private void hideFloatingToastImmediate() {
        if (hideToastRunnable != null) {
            uiHandler.removeCallbacks(hideToastRunnable);
            hideToastRunnable = null;
        }
        if (floatingToastView != null) {
            floatingToastView.animate().withEndAction(null).cancel();
            floatingToastView.setAlpha(0f);
            floatingToastView.setVisibility(View.GONE);
        }
    }

    private void clearTransientFeedback() {
        hideFloatingToastImmediate();
    }

    private void destroyWelcomeGate() {
        if (welcomeGate != null) {
            WelcomeGate gate = welcomeGate;
            welcomeGate = null;
            gate.destroy();
        }
    }

    private Drawable createSectionBadge(String headerKey, UiDesign.Palette p) {
        return SettingsSheetRouter.createSectionBadge(context, headerKey, p);
    }

    LinearLayout createSurfaceCard(UiDesign.Palette p) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, dp(p.cardRadiusDp)));
        card.setClipToOutline(true);
        return card;
    }

    View createHairlineDivider(UiDesign.Palette p) {
        return createHairlineDivider(p, dp(16));
    }

    View createHairlineDivider(UiDesign.Palette p, int startMarginPx) {
        View div = new View(context);
        div.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.7f)));
        lp.leftMargin = isRtl ? dp(16) : startMarginPx;
        lp.rightMargin = isRtl ? startMarginPx : dp(16);
        div.setLayoutParams(lp);
        return div;
    }

    private LinearLayout.LayoutParams marginLp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private int getDimenPx(String name) {
        int id = context.getResources().getIdentifier(name, "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
    }

    int dp(float v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    // -------------------------------------------------------------------------
    // Pull-to-Search & Cross-Tab Search Overlay
    // -------------------------------------------------------------------------

    private String getTabTitle(int tab) {
        switch (tab) {
            case TAB_PRIVACY:
                return Translator.get(Keys.TabPrivacy);
            case TAB_CHATS:
                return Translator.get(Keys.TabChats);
            case TAB_APPEARANCE:
                return Translator.get(Keys.TabAppearance);
            default:
                return Translator.get(Keys.TabTools);
        }
    }

    private static final class RowModeBinding {
        final View container;
        final View topDivider;
        final boolean essential;

        RowModeBinding(View container, View topDivider, boolean essential) {
            this.container = container;
            this.topDivider = topDivider;
            this.essential = essential;
        }
    }

    private static final class SectionModeBinding {
        final View sectionView;
        final List<View> footnoteViews;
        final List<RowModeBinding> rows;
        final boolean usesInsideHeader;

        SectionModeBinding(
                View sectionView,
                List<View> footnoteViews,
                List<RowModeBinding> rows,
                boolean usesInsideHeader) {
            this.sectionView = sectionView;
            this.footnoteViews = footnoteViews;
            this.rows = rows;
            this.usesInsideHeader = usesInsideHeader;
        }
    }

    private static final class SectionData {
        final String headerKey;
        final List<ConfigItem> items = new ArrayList<>();
        final List<ConfigItem> footnotes = new ArrayList<>();

        SectionData(String headerKey) {
            this.headerKey = headerKey;
        }
    }
}
