package com.magiii.televipnext.settings.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.FeatureHookBootstrapper;
import com.magiii.televipnext.core.config.NativeFeatureRegistry;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.DesignLayerPolicy;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.settings.SettingsDeepLink;
import com.magiii.televipnext.settings.SettingsScreenSchema;
import com.magiii.televipnext.settings.SettingsSheetNavigationHost;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.updater.BuildIdentity;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.settings.about.CreditsSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.components.UiVectorIcons;
public class SettingsActivity {

    private static final int TAB_PRIVACY = 0;
    private static final int TAB_CHATS = 1;
    private static final int TAB_APPEARANCE = 2;
    private static final int TAB_TOOLS = 3;

    final Context context;

    private static final int TAB_COUNT = 4;
    private static final Map<String, Integer> CACHED_HEADER_HEIGHTS = new HashMap<>();

    private FrameLayout rootView;
    private int currentTab = TAB_PRIVACY;

    private UiDesign.TabBar tabBar;
    private SettingsTabPagerView tabPager;
    private final ScrollView[] tabScrollViews = new ScrollView[TAB_COUNT];
    private final LinearLayout[] tabContainers = new LinearLayout[TAB_COUNT];
    boolean isRtl = false;
    private int lastHeaderPadTop = 0;
    private int lastNavPadBottom = 0;
    private int appliedStatusInsetTop = -1;
    private int appliedNavInsetBottom = -1;
    private int appliedImeInsetBottom = -1;
    private UpdateManager.Listener updateListener;

    private UiDesign.Palette currentPalette;
    private String cachedClientName;
    final NativeFeatureChipController nativeChipController;
    final SettingsSearchOverlayController searchController;
    private TextView floatingToastView;
    private Runnable hideToastRunnable;
    private final RestartChangeTracker restartTracker = RestartChangeTracker.processInstance();
    private ImageView headerRestartBtn;
    private LinearLayout headerRestartBanner;
    private TextView headerRestartBannerText;
    private Runnable onBackClick;
    private Runnable onWelcomeUnlocked;
    private WelcomeGate welcomeGate;
    private boolean welcomeUnlockedForSession = false;
    private boolean welcomeOpenedFromCredits = false;
    private boolean destroyed = false;
    private Runnable pendingThemeRebuild;
    private boolean lastLightTheme;
    private LinearLayout normalHeader;
    private LinearLayout headerBox;
    private int headerTopExtraPx = 0;
    private View atmosphereHeaderDecor;
    private final boolean[] tabBuilt = new boolean[TAB_COUNT];
    private boolean catalogSubOptionsIndexed = false;
    private int uiBuildGen = 0;
    private UiDesign.Palette activeContentPalette;
    private boolean activeBackdropMode = false;
    private boolean searchOverlayAttached = false;
    private int activeSearchStatusH = 0;
    private UiDesign.Palette activeSearchPalette;
    private final List<Runnable> pendingTabBuilds = new ArrayList<>();

    final Map<String, Runnable> rowUiSyncRunners = new HashMap<>();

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
                    }
                }
                updateHeaderRestartIndicator();
            }
        });
        this.searchController = new SettingsSearchOverlayController(new SettingsSearchOverlayController.Host() {
            @Override public Context getContext() { return SettingsActivity.this.context; }
            @Override public Handler getUiHandler() { return com.magiii.televipnext.core.utils.MainThread.handler(); }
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
            @Override public void showFloatingToast(String text, long durationMs) { SettingsActivity.this.showFloatingToast(text, durationMs); }
            @Override public void ensureAllTabsBuilt() { SettingsActivity.this.ensureAllTabsBuilt(); }
            @Override public void ensureSearchOverlayAttached() { SettingsActivity.this.ensureSearchOverlayAttached(); }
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

    public boolean isWelcomeOverlayFromCredits() {
        return welcomeOpenedFromCredits && isWelcomeGateActive();
    }

    public void showWelcomeScreen() {
        if (destroyed || rootView == null || isWelcomeGateActive()) return;
        destroyWelcomeGate();
        UiDesign.Palette p = currentPalette != null ? currentPalette : UiDesign.Palette.of(Theme.isLight());
        int statusH = appliedStatusInsetTop >= 0 ? appliedStatusInsetTop : getDimenPx("status_bar_height");
        int navH = appliedNavInsetBottom >= 0 ? appliedNavInsetBottom : getDimenPx("navigation_bar_height");
        welcomeOpenedFromCredits = true;
        welcomeGate = new WelcomeGate(
                context, p, statusH, navH, true,
                new WelcomeGate.Callbacks() {
                    @Override
                    public void onUnlocked(boolean justJoined) {
                        welcomeUnlockedForSession = true;
                        welcomeOpenedFromCredits = false;
                        welcomeGate = null;
                        if (justJoined) {
                            showFloatingToast(Translator.get(Keys.JoinedTeleVip), 2200L);
                        }
                    }

                    @Override
                    public void onSetupApplied(WelcomeSetupPreset.ApplyResult result) {
                        if (!destroyed && rootView != null && result != null && result.changedCount > 0) {
                            rebuildUi();
                            String msgKey = result.mode == WelcomeSetupPreset.SetupMode.FRESH
                                    ? Keys.WelcomeSetupFreshToast
                                    : Keys.WelcomeSetupAppliedToast;
                            showFloatingToast(Translator.get(msgKey, result.changedCount), 2400L);
                        }
                    }

                    @Override
                    public void onJoinedInBackground() {
                        if (!destroyed && rootView != null) {
                            showFloatingToast(Translator.get(Keys.JoinedTeleVip), 2200L);
                        }
                    }

                    @Override
                    public void onCloseRequested() {
                        dismissWelcomeScreen();
                    }
                });
        int insertIdx = rootView.getChildCount();
        if (floatingToastView != null) {
            int toastIdx = rootView.indexOfChild(floatingToastView);
            if (toastIdx >= 0 && toastIdx < insertIdx) {
                insertIdx = toastIdx;
            }
        }
        rootView.addView(welcomeGate.getView(), insertIdx, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    public void dismissWelcomeScreen() {
        WelcomeGate gate = welcomeGate;
        welcomeGate = null;
        welcomeOpenedFromCredits = false;
        if (gate != null) {
            View v = gate.getView();
            if (v != null && v.getParent() instanceof ViewGroup) {
                ((ViewGroup) v.getParent()).removeView(v);
            }
            gate.destroy();
        }
    }

    public boolean canSwipeBack(MotionEvent ev) {
        if (isWelcomeGateActive()) {
            return welcomeGate == null || !welcomeGate.isOnSecondStep();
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
            return welcomeGate != null && welcomeGate.handleBackPress(invoked);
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
        destroyed = true;
        cancelPendingThemeRebuild();
        cancelPendingTabBuilds();
        destroyWelcomeGate();
        searchController.onHostDestroy();
        clearTransientFeedback();
        nativeChipController.clear();
        rowUiSyncRunners.clear();
        if (updateListener != null) {
            UpdateManager.removeListener(updateListener);
            updateListener = null;
        }
        normalHeader = null;
        headerBox = null;
        headerTopExtraPx = 0;
        atmosphereHeaderDecor = null;
        activeBackdropMode = false;
        searchOverlayAttached = false;
        activeSearchPalette = null;
        rootView = null;
    }

    private void cancelPendingTabBuilds() {
        Handler h = com.magiii.televipnext.core.utils.MainThread.handler();
        for (int i = 0; i < pendingTabBuilds.size(); i++) {
            Runnable r = pendingTabBuilds.get(i);
            if (h != null && r != null) {
                h.removeCallbacks(r);
            }
        }
        pendingTabBuilds.clear();
    }

    private void cancelPendingThemeRebuild() {
        if (pendingThemeRebuild != null) {
            if (rootView != null) {
                rootView.removeCallbacks(pendingThemeRebuild);
            }
            pendingThemeRebuild = null;
        }
    }

    public View createView(Runnable onBackClick) {
        SettingsSheetNavigationHost.install();
        destroyed = false;
        this.onBackClick = onBackClick;
        if (!ConfigManager.isAllowNativeClientFeatures()
                && NativeFeatureRegistry.hasAnyForClient(ClientManager.getCurrent())) {
            ConfigManager.reconcileMutualExclusion(context);
        }
        restartTracker.ensureBaselineCaptured(ConfigManager.getItems());
        rootView = new FrameLayout(context);
        rootView.setClickable(true);
        rootView.setFocusable(true);
        rootView.setOnApplyWindowInsetsListener((v, insets) -> {
            int statusTop = UiDesign.resolveSystemBarTopInset(
                    insets,
                    appliedStatusInsetTop >= 0
                            ? appliedStatusInsetTop
                            : AndroidHelpers.getStatusBarHeightPx(context));
            if (statusTop != appliedStatusInsetTop) {
                appliedStatusInsetTop = statusTop;
                updateHeaderTopInsetDeferred(statusTop);
                updateMarginDeferred(atmosphereHeaderDecor, true, Math.max(0, statusTop - dp(2)));
                searchController.updateTopInset(statusTop);
                if (welcomeGate != null) {
                    welcomeGate.updateStatusBarInset(statusTop);
                }
            }
            int navBottom = UiDesign.resolveSystemBarBottomInset(insets, -1);
            int imeBottom = UiDesign.resolveImeBottomInset(context, insets, navBottom);
            if (navBottom != appliedNavInsetBottom || imeBottom != appliedImeInsetBottom) {
                appliedNavInsetBottom = navBottom;
                appliedImeInsetBottom = imeBottom;
                lastNavPadBottom = navBottom + dp(28);
                applyTabScrollPaddingDeferred(lastHeaderPadTop, lastNavPadBottom);
                searchController.updateBottomInset(navBottom, imeBottom);
                updateMarginDeferred(floatingToastView, false, Math.max(navBottom, imeBottom) + dp(22));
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
            if (!destroyed && rootView != null) {
                cancelPendingThemeRebuild();
                pendingThemeRebuild = () -> {
                    pendingThemeRebuild = null;
                    rebuildUi();
                };
                rootView.postDelayed(pendingThemeRebuild, 250);
            }
        }
    }

    public void openCreditsDestination(String destinationKey) {
        if (destroyed || isWelcomeGateActive() || destinationKey == null || destinationKey.isEmpty()) {
            return;
        }
        CreditsSheet.show(context, this::rebuildUi, destinationKey);
    }

    public void navigateToSettingKey(String rawKey) {
        navigateToSettingKey(rawKey, false);
    }

    public void navigateToSettingKey(String rawKey, boolean coldOpen) {
        if (destroyed || isWelcomeGateActive()) {
            return;
        }
        SettingsDeepLink.Target target = SettingsDeepLink.parseTargetToken(rawKey);
        if (target == null || SettingsDeepLink.isStealthBlocked(rawKey, HiddenChatsConfig.isStealthHiddenInSettings())) {
            showFloatingToast(Translator.get(Keys.SettingsLinkUnavailable), 2400L);
            return;
        }
        if (SettingsDeepLink.KEY_OPEN_ROOT.equalsIgnoreCase(target.parentKey) && !target.hasOption()) {
            return;
        }
        ensureAllTabsBuilt();
        if (!searchController.navigateToDeepLink(target, coldOpen)) {
            showFloatingToast(Translator.get(Keys.SettingsLinkUnavailable), 2400L);
        }
    }

    void rebuildUi() {
        rebuildUi(Theme.isLight());
    }

    private void rebuildUi(boolean light) {
        if (destroyed || rootView == null) return;
        cancelPendingThemeRebuild();
        cancelPendingTabBuilds();
        uiBuildGen++;
        java.util.Arrays.fill(tabBuilt, false);
        catalogSubOptionsIndexed = false;
        activeContentPalette = null;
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
        headerBox = null;
        headerTopExtraPx = 0;
        atmosphereHeaderDecor = null;
        rowUiSyncRunners.clear();
        for (int i = 0; i < TAB_COUNT; i++) {
            tabScrollViews[i] = null;
            tabContainers[i] = null;
        }

        lastLightTheme = light;
        final DesignConfig.State designCfg = DesignConfig.getState();
        final AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        activeBackdropMode = DesignLayerPolicy.shouldShowSettingsBackdrop(designCfg, activePack);
        searchOverlayAttached = false;
        final UiDesign.Palette basePalette = UiDesign.Palette.of(light);
        final UiDesign.Palette p = activeBackdropMode
                ? UiDesign.Palette.of(light, activePack)
                : basePalette;
        currentPalette = basePalette;
        activeSearchPalette = p;
        cachedClientName = ClientManager.getCurrentDisplayName(context);
        nativeChipController.reset(p, isRtl, cachedClientName);
        rootView.setBackground(UiDesign.createAuroraBackground(basePalette));

        try {
            int statusH = resolveInitialTopInset();
            int navH = resolveInitialNavInset();
            int imeH = Math.max(0, appliedImeInsetBottom);
            activeSearchStatusH = statusH;
            final boolean initialRestartBannerVis =
                    restartTracker.countPendingChanges(ConfigManager.getItems()) > 0
                            || UpdateManager.getState() == UpdateManager.State.INSTALLED_NEEDS_RESTART;
            final String headerHeightKey = p.usesFloatingChrome + "|" + p.tokens.spec.useSegmentedTabs
                    + "|" + activePack.isActive() + "|" + statusH + "|" + initialRestartBannerVis;
            Integer cachedHeaderH = CACHED_HEADER_HEIGHTS.get(headerHeightKey);
            float density = context.getResources().getDisplayMetrics().density;
            int initialHeaderH = (cachedHeaderH != null && cachedHeaderH > 0)
                    ? cachedHeaderH
                    : estimateInitialHeaderHeightPx(
                            p.usesFloatingChrome, p.tokens.spec.useSegmentedTabs, activePack.isActive(), statusH, density);
            lastHeaderPadTop = activeBackdropMode ? initialHeaderH : (initialHeaderH + dp(12));
            lastNavPadBottom = navH + dp(28);
            searchController.resetForRebuild(statusH + dp(70), Math.max(navH, imeH) + dp(28));

            // 0. Full-bleed living thematic world backdrop behind scrollable cards
            if (activeBackdropMode) {
                AtmosphereArtwork.AtmosphereBackdropView backdropView =
                        new AtmosphereArtwork.AtmosphereBackdropView(context);
                backdropView.configure(activePack, p.light);
                rootView.addView(backdropView, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }

            final boolean fireworkBehindCards = activePack.motionKind == AtmospherePack.MotionKind.FIREWORK_BURST;
            final float pDensity = activePack.isActive()
                    ? AtmosphereEngine.resolveEffectiveParticleDensity(designCfg, activePack)
                    : 0f;
            if (fireworkBehindCards && pDensity > 0.02f) {
                ParticleOverlayView particles = new ParticleOverlayView(context);
                particles.setPresentation(AmbientScene.Presentation.BACKGROUND_CALM);
                particles.setSceneAlpha(p.light ? 0.76f : 0.86f);
                particles.configure(activePack, p.light, pDensity);
                rootView.addView(particles, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }

            // 1. 4-page horizontal pager with independent Pull-to-Search vertical ScrollViews
            tabPager = new SettingsTabPagerView(context, new SettingsTabPagerView.Host() {
                @Override public int getTabCount() { return TAB_COUNT; }
                @Override public int getCurrentTab() { return currentTab; }
                @Override public void setCurrentTab(int tab) { currentTab = tab; }
                @Override public UiDesign.TabBar getTabBar() { return tabBar; }
                @Override public boolean isRtl() { return isRtl; }
                @Override public void ensureTabBuilt(int tab) { SettingsActivity.this.ensureTabBuilt(tab); }
            });
            int initialTab = Math.max(0, Math.min(TAB_COUNT - 1, currentTab));
            for (int i = 0; i < TAB_COUNT; i++) {
                LinearLayout pageCol = new LinearLayout(context);
                pageCol.setOrientation(LinearLayout.VERTICAL);

                ScrollView sv = searchController.createPullToSearchScrollView(pageCol, p);
                sv.setVerticalScrollBarEnabled(false);
                sv.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
                sv.setVisibility(i == initialTab ? View.VISIBLE : View.GONE);
                if (activeBackdropMode) {
                    sv.setClipToPadding(true);
                    sv.setPadding(0, lastHeaderPadTop, 0, 0);
                    pageCol.setPadding(0, dp(12), 0, lastNavPadBottom);
                } else {
                    sv.setClipToPadding(false);
                    sv.setPadding(0, lastHeaderPadTop, 0, lastNavPadBottom);
                }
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

            if (!fireworkBehindCards && activePack.isActive() && pDensity > 0.02f) {
                ParticleOverlayView particles = new ParticleOverlayView(context);
                particles.setSceneAlpha(activeBackdropMode ? 0.84f : 1.0f);
                particles.configure(activePack, p.light, pDensity);
                rootView.addView(particles, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }

            // 2. Pull-to-Search floating hint pill (shown while pulling down at top)
            LinearLayout pullHintPill = searchController.createPullHintPill(p);
            FrameLayout.LayoutParams pullLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            pullLp.topMargin = activeBackdropMode ? (lastHeaderPadTop + dp(10)) : (lastHeaderPadTop + dp(4));
            rootView.addView(pullHintPill, pullLp);

            // 3. Top Header + Tab Bar overlay (scrim adapts automatically to backdropActive tokens)
            normalHeader = buildFloatingHeader(p, statusH);
            rootView.addView(normalHeader, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

            if (activePack.hasHeaderDecor()) {
                AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(context);
                headerDecor.configure(activePack, p.light);
                FrameLayout.LayoutParams decorLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, dp(34), Gravity.TOP);
                decorLp.topMargin = statusH + dp(2);
                rootView.addView(headerDecor, decorLp);
                atmosphereHeaderDecor = headerDecor;
            }

            // 4. Fullscreen Search Overlay is lazily inflated on first openSearch() call.

            // 5. Full-screen first-run Welcome notice screen (with optional pre-checked @televipnext join)
            destroyWelcomeGate();
            if (!welcomeUnlockedForSession && WelcomeGate.shouldShowGate()) {
                welcomeGate = new WelcomeGate(
                        context, p, statusH, navH, WelcomeGate.hasSeenPreviousWelcome(),
                        new WelcomeGate.Callbacks() {
                            @Override
                            public void onUnlocked(boolean justJoined) {
                                welcomeUnlockedForSession = true;
                                welcomeGate = null;
                                if (justJoined) {
                                    showFloatingToast(Translator.get(Keys.JoinedTeleVip), 2200L);
                                }
                                if (onWelcomeUnlocked != null) {
                                    com.magiii.televipnext.core.utils.MainThread.post(() -> {
                                        if (!destroyed && onWelcomeUnlocked != null) {
                                            onWelcomeUnlocked.run();
                                        }
                                    });
                                }
                            }

                            @Override
                            public void onSetupApplied(WelcomeSetupPreset.ApplyResult result) {
                                if (!destroyed && rootView != null && result != null && result.changedCount > 0) {
                                    rebuildUi();
                                    String msgKey = result.mode == WelcomeSetupPreset.SetupMode.FRESH
                                            ? Keys.WelcomeSetupFreshToast
                                            : Keys.WelcomeSetupAppliedToast;
                                    showFloatingToast(Translator.get(msgKey, result.changedCount), 2400L);
                                }
                            }

                            @Override
                            public void onJoinedInBackground() {
                                if (!destroyed && rootView != null) {
                                    showFloatingToast(Translator.get(Keys.JoinedTeleVip), 2200L);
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
                if (h > 0) {
                    boolean curBannerVis = headerRestartBanner != null
                            && headerRestartBanner.getVisibility() == View.VISIBLE;
                    if (curBannerVis == initialRestartBannerVis) {
                        CACHED_HEADER_HEIGHTS.put(headerHeightKey, h);
                    }
                }
                int targetTop = activeBackdropMode ? h : (h + dp(12));
                if (h > 0 && lastHeaderPadTop != targetTop) {
                    lastHeaderPadTop = targetTop;
                    applyTabScrollPaddingDeferred(targetTop, lastNavPadBottom);
                    searchController.updatePullHintTopMargin(
                            activeBackdropMode ? (targetTop + dp(10)) : (targetTop + dp(4)));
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

    void ensureSearchOverlayAttached() {
        if (searchOverlayAttached || destroyed || rootView == null) return;
        searchOverlayAttached = true;
        UiDesign.Palette p = activeSearchPalette != null ? activeSearchPalette : currentPalette;
        if (p == null) return;
        int statusH = appliedStatusInsetTop >= 0 ? appliedStatusInsetTop : activeSearchStatusH;
        FrameLayout searchOverlay = searchController.createSearchOverlay(p, statusH);
        int insertIdx = rootView.getChildCount();
        if (welcomeGate != null && welcomeGate.getView() != null) {
            int idx = rootView.indexOfChild(welcomeGate.getView());
            if (idx >= 0 && idx < insertIdx) insertIdx = idx;
        }
        if (floatingToastView != null) {
            int idx = rootView.indexOfChild(floatingToastView);
            if (idx >= 0 && idx < insertIdx) insertIdx = idx;
        }
        rootView.addView(searchOverlay, insertIdx, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void applyTabScrollPaddingDeferred(int topPad, int bottomPad) {
        boolean defer = (normalHeader != null && normalHeader.isInLayout())
                || (rootView != null && rootView.isInLayout());
        final boolean backdrop = activeBackdropMode;
        final int svTop = topPad;
        final int svBot = backdrop ? 0 : bottomPad;
        final int pageTop = dp(12);
        final int pageBot = bottomPad;
        for (int i = 0; i < TAB_COUNT; i++) {
            final ScrollView sv = tabScrollViews[i];
            if (sv == null) continue;
            final LinearLayout pageCol = backdrop ? tabContainers[i] : null;
            boolean svNeeds = sv.getPaddingTop() != svTop || sv.getPaddingBottom() != svBot;
            boolean pageNeeds = pageCol != null
                    && (pageCol.getPaddingTop() != pageTop || pageCol.getPaddingBottom() != pageBot);
            if (!svNeeds && !pageNeeds) continue;
            Runnable apply = () -> {
                if (sv.getPaddingTop() != svTop || sv.getPaddingBottom() != svBot) {
                    sv.setPadding(0, svTop, 0, svBot);
                }
                if (pageCol != null
                        && (pageCol.getPaddingTop() != pageTop || pageCol.getPaddingBottom() != pageBot)) {
                    pageCol.setPadding(0, pageTop, 0, pageBot);
                }
            };
            if (defer || sv.isInLayout()) {
                sv.post(apply);
            } else {
                apply.run();
            }
        }
    }

    private int resolveInitialTopInset() {
        if (appliedStatusInsetTop >= 0) {
            return appliedStatusInsetTop;
        }
        WindowInsets rootInsets = rootView != null ? rootView.getRootWindowInsets() : null;
        return UiDesign.resolveSystemBarTopInset(
                rootInsets, AndroidHelpers.getStatusBarHeightPx(context));
    }

    private int resolveInitialNavInset() {
        if (appliedNavInsetBottom >= 0) {
            return appliedNavInsetBottom;
        }
        WindowInsets rootInsets = rootView != null ? rootView.getRootWindowInsets() : null;
        return UiDesign.resolveSystemBarBottomInset(
                rootInsets, getDimenPx("navigation_bar_height"));
    }

    private void updateHeaderTopInsetDeferred(int statusTop) {
        final LinearLayout target = headerBox;
        if (target == null) return;
        final int targetTopPad = Math.max(0, statusTop) + headerTopExtraPx;
        if (target.getPaddingTop() == targetTopPad) return;
        Runnable apply = () -> {
            if (destroyed || target != headerBox) return;
            if (target.getPaddingTop() != targetTopPad) {
                target.setPadding(0, targetTopPad, 0, target.getPaddingBottom());
            }
        };
        if (target.isInLayout() || (rootView != null && rootView.isInLayout())) {
            target.post(apply);
        } else {
            apply.run();
        }
    }

    private void updateMarginDeferred(final View target, final boolean top, final int targetMargin) {
        if (target == null || target.getParent() != rootView
                || !(target.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            return;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) target.getLayoutParams();
        if ((top ? lp.topMargin : lp.bottomMargin) == targetMargin) return;
        Runnable apply = () -> {
            if (destroyed || target.getParent() != rootView
                    || !(target.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
                return;
            }
            FrameLayout.LayoutParams cur = (FrameLayout.LayoutParams) target.getLayoutParams();
            int curMargin = top ? cur.topMargin : cur.bottomMargin;
            if (curMargin != targetMargin) {
                if (top) {
                    cur.topMargin = targetMargin;
                } else {
                    cur.bottomMargin = targetMargin;
                }
                target.setLayoutParams(cur);
            }
        };
        if (target.isInLayout() || (rootView != null && rootView.isInLayout())) {
            target.post(apply);
        } else {
            apply.run();
        }
    }

    void onDesignChanged() {
        if (rootView == null) return;
        rebuildUi();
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
                ? UiVectorIcons.moonIcon(p.usesFloatingChrome ? p.textPrimary : p.textSecondary)
                : UiVectorIcons.sunIcon(p.usesFloatingChrome ? p.textPrimary : p.textSecondary);

        String[] tabTitles = new String[]{
                Translator.get(Keys.TabPrivacy),
                Translator.get(Keys.TabChats),
                Translator.get(Keys.TabAppearance),
                Translator.get(Keys.TabTools)
        };

        final AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        final boolean hasAtm = activePack.isActive();
        this.headerBox = headerBox;
        if (p.usesFloatingChrome) {
            headerTopExtraPx = dp(hasAtm ? 16 : 8);
            headerBox.setPadding(0, statusH + headerTopExtraPx, 0, dp(10));

            LinearLayout topBar = new LinearLayout(context);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(dp(14), 0, dp(14), 0);

            ImageView backBtn = createCircleIconButton(p, UiVectorIcons.backArrow(p.textPrimary));
            backBtn.setContentDescription(Translator.get(Keys.CommonBack));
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
            SettingsDeepLinkHooks.attachCopyLongClick(
                    brandPill, context, Keys.Credits, Translator.get(Keys.Credits),
                    msg -> showFloatingToast(msg, 2100L));

            ImageView emblemIv = new ImageView(context);
            emblemIv.setImageDrawable(UiDesign.brandEmblemDrawable(p, dp(8)));
            LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(dp(24), dp(24));

            TextView titleTv = new TextView(context);
            titleTv.setText(Translator.get(Keys.SettingsTitle));
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            titleTv.setTypeface(AndroidHelpers.mediumTypeface());
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams titleTextLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
            ImageView chevronIv = new ImageView(context);
            chevronIv.setImageDrawable(UiVectorIcons.chevronRight(p.textMuted, isRtl));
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

            ImageView themeBtn = new ImageView(context);
            themeBtn.setImageDrawable(themeIcon);
            themeBtn.setContentDescription(Translator.get(p.light ? Keys.ContentDescriptionDarkMode : Keys.ContentDescriptionLightMode));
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

                topBar.addView(actionPill);
                topBar.addView(brandSlot, brandSlotLp);
                topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));
            } else {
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
            headerTopExtraPx = dp(hasAtm ? 12 : 0);
            headerBox.setPadding(0, statusH + headerTopExtraPx, 0, p.tokens.spec.useSegmentedTabs ? dp(8) : 0);

            // Top Bar: [Back] [Title] [Theme | Restart | About]
            LinearLayout topBar = new LinearLayout(context);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setPadding(dp(6), 0, dp(6), 0);

            ImageView backBtn = createBorderlessIconButton(p, UiVectorIcons.backArrow(p.textPrimary));
            backBtn.setContentDescription(Translator.get(Keys.CommonBack));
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
            titleTv.setTypeface(AndroidHelpers.mediumTypeface());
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

            ImageView themeBtn = createBorderlessIconButton(p, themeIcon);
            themeBtn.setContentDescription(Translator.get(p.light ? Keys.ContentDescriptionDarkMode : Keys.ContentDescriptionLightMode));
            themeBtn.setOnClickListener(v -> toggleTheme(v));

            ImageView restartBtn = createBorderlessIconButton(p, null);
            headerRestartBtn = restartBtn;
            updateHeaderRestartIndicator();
            restartBtn.setContentDescription(Translator.get(Keys.RestartApp));
            restartBtn.setOnClickListener(v -> restartHostApp(v));

            FrameLayout infoSlot = new FrameLayout(context);
            ImageView infoBtn = createBorderlessIconButton(p, UiVectorIcons.infoIcon(p.textSecondary));
            infoBtn.setContentDescription(Translator.get(Keys.Credits));
            infoBtn.setOnClickListener(v -> CreditsSheet.show(context, this::rebuildUi));
            SettingsDeepLinkHooks.attachCopyLongClick(
                    infoBtn, context, Keys.Credits, Translator.get(Keys.Credits),
                    msg -> showFloatingToast(msg, 2100L));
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
                topBar.addView(titleSlot, titleLp);
                topBar.addView(backBtn, iconLp);
            } else {
                titleLp.leftMargin = dp(4);
                topBar.addView(backBtn, iconLp);
                topBar.addView(titleSlot, titleLp);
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
            ensureTabBuilt(index);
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
        bannerIcon.setImageDrawable(UiVectorIcons.restartIcon(p.restartBadgeText));
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(dp(15), dp(15));

        TextView bannerText = new TextView(context);
        bannerText.setTextColor(p.restartBadgeText);
        bannerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        bannerText.setTypeface(AndroidHelpers.mediumTypeface());
        bannerText.setSingleLine(true);
        bannerText.setEllipsize(TextUtils.TruncateAt.END);
        bannerText.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        bannerText.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView bannerBtn = new TextView(context);
        bannerBtn.setText(Translator.get(Keys.RestartApp));
        bannerBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        bannerBtn.setTypeface(AndroidHelpers.mediumTypeface());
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
        activeContentPalette = p;
        int initialTab = Math.max(0, Math.min(TAB_COUNT - 1, currentTab));
        ensureTabBuilt(initialTab);

        final int gen = uiBuildGen;
        Handler h = com.magiii.televipnext.core.utils.MainThread.handler();
        List<Integer> remaining = new ArrayList<>(TAB_COUNT - 1);
        for (int dist = 1; dist < TAB_COUNT; dist++) {
            int right = initialTab + dist;
            int left = initialTab - dist;
            if (right < TAB_COUNT) remaining.add(right);
            if (left >= 0) remaining.add(left);
        }
        if (h == null) {
            for (int tabIdx : remaining) {
                ensureTabBuilt(tabIdx);
            }
            return;
        }
        for (int i = 0; i < remaining.size(); i++) {
            final int tabIdx = remaining.get(i);
            Runnable task = () -> {
                if (destroyed || rootView == null || gen != uiBuildGen) return;
                ensureTabBuilt(tabIdx);
            };
            pendingTabBuilds.add(task);
            h.postDelayed(task, 380L + i * 90L);
        }
    }

    private void ensureTabBuilt(int tabIndex) {
        if (tabIndex < 0 || tabIndex >= TAB_COUNT || tabBuilt[tabIndex]) return;
        UiDesign.Palette p = activeContentPalette;
        LinearLayout pageCol = tabContainers[tabIndex];
        if (p == null || pageCol == null) return;
        tabBuilt[tabIndex] = true;

        int hMargin = dp(p.usesFloatingChrome ? 12 : 14);
        int bMargin = dp(p.usesFloatingChrome ? 14 : 16);

        if (FeatureHookBootstrapper.isTeleVipPaused()) {
            pageCol.addView(
                    SettingsEntryCardBuilder.buildSafeModeWarningBanner(this, p),
                    marginLp(hMargin, 0, hMargin, bMargin));
        }

        String tabTitle = getTabTitle(tabIndex);
        for (SettingsScreenSchema.TabSpec tab : SettingsScreenSchema.allTabs()) {
            if (tab.tabIndex != tabIndex) continue;
            for (SettingsScreenSchema.BlockSpec block : tab.blocks) {
                if (!SettingsScreenSchema.isVisible(block.visibility)) continue;

                if (block instanceof SettingsScreenSchema.EntryCardBlock) {
                    SettingsScreenSchema.EntryCardBlock cardBlock = (SettingsScreenSchema.EntryCardBlock) block;
                    searchController.setIndexingContext(tab.tabIndex, tabTitle, Translator.get(cardBlock.sheetId));
                    LinearLayout entryCard = SettingsEntryCardBuilder.buildEntryCard(this, cardBlock, p);
                    pageCol.addView(entryCard, marginLp(hMargin, 0, hMargin, bMargin));
                } else if (block instanceof SettingsScreenSchema.SectionBlock) {
                    SettingsScreenSchema.SectionBlock secBlock = (SettingsScreenSchema.SectionBlock) block;
                    searchController.setIndexingContext(tab.tabIndex, tabTitle, Translator.get(secBlock.sectionKey));
                    LinearLayout sectionCard = buildSectionCard(secBlock, p);
                    pageCol.addView(sectionCard, marginLp(hMargin, 0, hMargin, bMargin));

                    for (String footnoteKey : secBlock.footnoteKeys) {
                        TextView noteTv = SettingsRowBuilder.buildFootnoteView(this, footnoteKey, p);
                        LinearLayout.LayoutParams noteLp = marginLp(
                                dp(22), p.usesInsideSectionHeaders ? -dp(4) : -dp(8), dp(22), bMargin);
                        pageCol.addView(noteTv, noteLp);
                    }
                }
            }
        }
    }

    private void ensureAllTabsBuilt() {
        cancelPendingTabBuilds();
        for (int i = 0; i < TAB_COUNT; i++) {
            ensureTabBuilt(i);
        }
        ensureCatalogSubOptionsIndexed();
    }

    private void ensureCatalogSubOptionsIndexed() {
        if (catalogSubOptionsIndexed) return;
        final UiDesign.Palette p = activeContentPalette;
        if (p == null) return;
        catalogSubOptionsIndexed = true;
        searchController.indexCatalogSubOptions(this::getTabTitle, () -> SettingsSheetRouter.openSheet(
                context, Keys.Credits, null, p, new SettingsSheetRouter.HostCallbacks() {
                    @Override
                    public void onRebuildRequested() {
                        rebuildUi();
                    }
                }));
    }

    private LinearLayout buildSectionCard(
            SettingsScreenSchema.SectionBlock secBlock,
            UiDesign.Palette p) {
        String headerKey = secBlock.sectionKey;
        List<SettingsScreenSchema.RowSpec> visibleRows = new ArrayList<>();
        for (SettingsScreenSchema.RowSpec row : secBlock.rows) {
            if (SettingsScreenSchema.isVisible(row.visibility)) {
                visibleRows.add(row);
            }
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
            headerTv.setTypeface(AndroidHelpers.mediumTypeface());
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

            for (SettingsScreenSchema.RowSpec row : visibleRows) {
                addRowToCard(card, row, p, false);
            }
            return card;
        }

        LinearLayout sectionWrap = new LinearLayout(context);
        sectionWrap.setOrientation(LinearLayout.VERTICAL);

        TextView headerTv = new TextView(context);
        headerTv.setText(Translator.get(headerKey));
        headerTv.setTextColor(p.tokens.accentText);
        headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        headerTv.setTypeface(AndroidHelpers.mediumTypeface());
        headerTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        headerTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        headerTv.setPadding(dp(16), dp(2), dp(16), dp(7));
        sectionWrap.addView(headerTv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout card = createSurfaceCard(p);
        for (int i = 0; i < visibleRows.size(); i++) {
            addRowToCard(card, visibleRows.get(i), p, i == 0);
        }

        sectionWrap.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return sectionWrap;
    }

    private void addRowToCard(
            LinearLayout card, SettingsScreenSchema.RowSpec row, UiDesign.Palette p, boolean hideTopDivider) {
        if (row == null) return;
        ConfigItem item = ConfigManager.getItem(row.key);
        if (row.kind == SettingsScreenSchema.RowSpec.Kind.SHEET) {
            card.addView(SettingsRowBuilder.buildSheetRowContainer(this, row, item, p, hideTopDivider));
            return;
        }
        if (item == null) return;
        switch (row.kind) {
            case SWITCH:
                card.addView(SettingsRowBuilder.buildSwitchItemContainer(this, row, item, p, hideTopDivider));
                break;
            case EXPANDABLE_GROUP:
                card.addView(SettingsRowBuilder.buildExpandableItemContainer(this, item, p, hideTopDivider));
                break;
            case INLINE_PICKER:
                card.addView(SettingsRowBuilder.buildInlinePickerContainer(this, row, item, p, hideTopDivider));
                break;
            case TEXT_INPUT:
                card.addView(SettingsRowBuilder.buildTextInputRowContainer(this, row, item, p, hideTopDivider));
                break;
            default:
                break;
        }
    }

    void restartHostApp(View anchor) {
        RestartTrampolineActivity.restartHost(Utils.getCurrentActivity());
    }

    private TextView createHeaderDevBadge(UiDesign.Palette p) {
        TextView badge = new TextView(context);
        badge.setText(BuildIdentity.getHeaderDevBadgeLabel());
        badge.setTextColor(UiDesign.devBadgeTextColor(p));
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        badge.setTypeface(AndroidHelpers.mediumBoldTypeface());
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
        headerRestartBtn.setImageDrawable(UiVectorIcons.restartIcon(iconColor));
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
        tv.setTypeface(AndroidHelpers.mediumTypeface());
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tv.setPadding(dp(16), dp(9), dp(16), dp(9));
        tv.setBackground(UiDesign.createFloatingToastDrawable(context, p, dp(20)));
        tv.setElevation(dp(6));
        tv.setAlpha(0f);
        tv.setVisibility(View.GONE);
        return tv;
    }

    void showFloatingToast(String text, long durationMs) {
        if (floatingToastView == null || TextUtils.isEmpty(text)) return;
        if (hideToastRunnable != null) {
            com.magiii.televipnext.core.utils.MainThread.removeCallbacks(hideToastRunnable);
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
        com.magiii.televipnext.core.utils.MainThread.postDelayed(hideToastRunnable, durationMs);
    }

    private void hideFloatingToastImmediate() {
        if (hideToastRunnable != null) {
            com.magiii.televipnext.core.utils.MainThread.removeCallbacks(hideToastRunnable);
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
        welcomeOpenedFromCredits = false;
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

    static int estimateInitialHeaderHeightPx(
            boolean floatingChrome, boolean segmentedTabs, boolean hasAtm, int statusH, float density) {
        float d = (Float.isNaN(density) || Float.isInfinite(density) || density <= 0f) ? 2f : density;
        if (floatingChrome) {
            return statusH + Math.round((hasAtm ? 16f : 8f) * d) + Math.round(42f * d)
                    + Math.round(10f * d) + Math.round(42f * d) + Math.round(10f * d);
        }
        if (segmentedTabs) {
            return statusH + Math.round((hasAtm ? 12f : 0f) * d) + Math.round(52f * d)
                    + Math.round(4f * d) + Math.round(42f * d) + Math.round(8f * d);
        }
        return statusH + Math.round((hasAtm ? 12f : 0f) * d) + Math.round(52f * d)
                + Math.round(42f * d) + Math.max(1, Math.round(0.75f * d));
    }

    int dp(float v) {
        return AndroidHelpers.dp(context, v);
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
}
