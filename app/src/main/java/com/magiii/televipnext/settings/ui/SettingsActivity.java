package com.magiii.televipnext.settings.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.CoreFeatureCatalog;
import com.magiii.televipnext.core.config.FeatureHookBootstrapper;
import com.magiii.televipnext.core.config.NativeFeatureTarget;
import com.magiii.televipnext.core.config.QuickSetupPresets;
import com.magiii.televipnext.core.config.SettingsBackupManager;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.ui.DesignStudioSheet;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.updater.BuildIdentity;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultModels;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.messenger.browser.Browser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class SettingsActivity {

    private static final int TAB_PRIVACY = 0;
    private static final int TAB_CHATS = 1;
    private static final int TAB_APPEARANCE = 2;
    private static final int TAB_TOOLS = 3;

    private final Context context;

    private static final int TAB_COUNT = 4;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private FrameLayout rootView;
    private int currentTab = TAB_PRIVACY;

    private UiDesign.TabBar tabBar;
    private SettingsTabPagerView tabPager;
    private final ScrollView[] tabScrollViews = new ScrollView[TAB_COUNT];
    private final LinearLayout[] tabContainers = new LinearLayout[TAB_COUNT];
    private boolean isRtl = false;
    private int lastHeaderPadTop = 0;
    private int lastNavPadBottom = 0;
    private int appliedNavInsetBottom = -1;
    private int appliedImeInsetBottom = -1;
    private UpdateManager.Listener updateListener;

    private UiDesign.Palette currentPalette;
    private String cachedClientName;
    private final NativeFeatureChipController nativeChipController;
    private final SettingsSearchOverlayController searchController;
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

    private final Map<String, Runnable> rowUiSyncRunners = new HashMap<>();
    private final Map<String, List<Runnable>> dependentRowSyncRunners = new HashMap<>();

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
                        notifyDependentRows(k);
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
            @Override public String buildSubtitleText(ConfigItem item) { return SettingsActivity.this.buildSubtitleText(item); }
        });
    }

    public boolean hasPendingRestartChanges() {
        return restartTracker.hasPendingChanges(ConfigManager.getItems());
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

    private void rebuildUi() {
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

    private void onDesignChanged() {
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
        List<ConfigItem> standaloneActions = new ArrayList<>();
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
            } else if (type == ConfigItem.TEXT) {
                standaloneActions.add(item);
            }
        }

        int hMargin = dp(p.usesFloatingChrome ? 12 : 14);
        int bMargin = dp(p.usesFloatingChrome ? 14 : 16);

        if (FeatureHookBootstrapper.isTeleVipPaused()) {
            for (int i = 0; i < TAB_COUNT; i++) {
                if (tabContainers[i] != null) {
                    tabContainers[i].addView(buildSafeModeWarningBanner(p), marginLp(hMargin, 0, hMargin, bMargin));
                }
            }
        }

        LinearLayout appearanceCol = tabContainers[TAB_APPEARANCE];
        if (appearanceCol != null) {
            searchController.setIndexingContext(
                    TAB_APPEARANCE, getTabTitle(TAB_APPEARANCE), Translator.get(Keys.DesignStudioTitle));
            LinearLayout styleCard = buildDesignStudioEntryCard(p);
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
            LinearLayout aiPlatformCard = buildAiPlatformEntryCard(p);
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
            LinearLayout vaultCard = buildVaultEntryCard(p);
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

        // Render feature sections as grouped surface cards styled by the active SurfaceMaterial
        for (SectionData sec : featureSections) {
            int tab = resolveTabForSection(sec.headerKey);
            searchController.setIndexingContext(tab, getTabTitle(tab), Translator.get(sec.headerKey));
            LinearLayout pageCol = tabContainers[tab];
            LinearLayout card = buildSectionCard(sec.headerKey, sec.items, p);
            LinearLayout.LayoutParams cardLp = marginLp(hMargin, 0, hMargin, bMargin);
            if (pageCol != null) pageCol.addView(card, cardLp);

            for (ConfigItem note : sec.footnotes) {
                TextView noteTv = buildFootnoteView(note, p);
                LinearLayout.LayoutParams noteLp = marginLp(
                        dp(22), p.usesInsideSectionHeaders ? -dp(4) : -dp(8), dp(22), bMargin);
                if (pageCol != null) pageCol.addView(noteTv, noteLp);
            }
        }

        // Quick Setup Presets card at bottom of Privacy tab
        LinearLayout privacyCol = tabContainers[TAB_PRIVACY];
        if (privacyCol != null) {
            searchController.setIndexingContext(
                    TAB_PRIVACY, getTabTitle(TAB_PRIVACY), Translator.get(Keys.QuickPresetsSection));
            LinearLayout presetsCard = buildQuickPresetsCard(p);
            String presetsExtra = Translator.get(Keys.QuickPresetQuietBtn) + " "
                    + Translator.get(Keys.QuickPresetPrivacyBtn)
                    + " preset quick setup bundle quiet privacy fortress";
            searchController.registerSearchEntry(Keys.QuickPresetsSection, presetsCard,
                    Translator.get(Keys.QuickPresetsSection),
                    Translator.get(Keys.QuickPresetsHint),
                    null, presetsExtra);
            privacyCol.addView(presetsCard, marginLp(hMargin, 0, hMargin, bMargin));
        }

        // Settings Backup & Restore card above bottom standalone actions in Tools tab
        LinearLayout toolsCol = tabContainers[TAB_TOOLS];
        if (toolsCol != null) {
            searchController.setIndexingContext(
                    TAB_TOOLS, getTabTitle(TAB_TOOLS), Translator.get(Keys.SettingsBackupTitle));
            LinearLayout settingsBackupCard = buildSettingsBackupEntryCard(p);
            String backupExtra = Translator.get(Keys.SettingsBackupExportFile) + " "
                    + Translator.get(Keys.SettingsBackupImportFile) + " "
                    + Translator.get(Keys.SettingsBackupCopyJson) + " "
                    + Translator.get(Keys.SettingsBackupPasteJson) + " "
                    + Translator.get(Keys.QuickPresetsSection) + " "
                    + Translator.get(Keys.QuickPresetQuietBtn) + " "
                    + Translator.get(Keys.QuickPresetPrivacyBtn)
                    + " settings config backup restore export import json clipboard profile preset quick setup sao luu khoi phuc cau hinh";
            searchController.registerSearchEntry(Keys.SettingsBackupTitle, settingsBackupCard,
                    Translator.get(Keys.SettingsBackupTitle),
                    Translator.get(Keys.SettingsBackupSubtitle),
                    null, backupExtra);
            toolsCol.addView(settingsBackupCard, marginLp(hMargin, 0, hMargin, bMargin));
        }

        // Render standalone action items (Developer Channel, Restart App, Factory Reset) in Tools tab
        if (!standaloneActions.isEmpty()) {
            searchController.setIndexingContext(
                    TAB_TOOLS, getTabTitle(TAB_TOOLS), Translator.get(Keys.SettingsTitle));
            LinearLayout actionsCard = buildActionsCard(standaloneActions, p);
            LinearLayout.LayoutParams actionsLp = marginLp(hMargin, 0, hMargin, bMargin);
            if (toolsCol != null) toolsCol.addView(actionsCard, actionsLp);
        }

        indexCreditsSheetEntries();
    }

    private void indexCreditsSheetEntries() {
        String creditsSection = Translator.get(Keys.CreditsTitle);
        String toolsTab = getTabTitle(TAB_TOOLS);
        Runnable openCredits = () -> CreditsSheet.show(context, this::rebuildUi);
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

    private LinearLayout buildSectionCard(String headerKey, List<ConfigItem> items, UiDesign.Palette p) {
        if (Keys.LiquidGlassSettings.equals(headerKey)) {
            LinearLayout glassCard = buildLiquidGlassEntryCard(p);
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
                int type = item.getType();
                if (type == ConfigItem.SWITCH) {
                    card.addView(buildSwitchItemContainer(item, p, false));
                } else if (type == ConfigItem.EXPANDABLE_SWITCH) {
                    card.addView(buildExpandableItemContainer(item, p, false));
                } else if (type == ConfigItem.TEXT) {
                    card.addView(buildTextItemContainer(item, p, false));
                }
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
        for (int i = 0; i < items.size(); i++) {
            ConfigItem item = items.get(i);
            boolean isFirst = (i == 0);
            int type = item.getType();
            if (type == ConfigItem.SWITCH) {
                card.addView(buildSwitchItemContainer(item, p, isFirst));
            } else if (type == ConfigItem.EXPANDABLE_SWITCH) {
                card.addView(buildExpandableItemContainer(item, p, isFirst));
            } else if (type == ConfigItem.TEXT) {
                card.addView(buildTextItemContainer(item, p, isFirst));
            }
        }

        sectionWrap.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return sectionWrap;
    }

    private LinearLayout buildQuickPresetsCard(UiDesign.Palette p) {
        android.app.Activity hostAct = context instanceof android.app.Activity
                ? (android.app.Activity) context
                : Utils.getCurrentActivity();
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LinearLayout card = createSurfaceCard(p);
        card.addView(UiSheetComponents.createSectionHeaderRow(
                hostAct, p, mediumTf,
                Translator.get(Keys.QuickPresetsSection),
                Color.rgb(52, 199, 89), UiDesign.ICON_PALETTE));

        UiSheetComponents.addCardHint(context, p, isRtl, card, Translator.get(Keys.QuickPresetsHint));

        LinearLayout btnRow = new LinearLayout(context);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutDirection(isRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        btnRow.setPadding(dp(16), dp(2), dp(16), dp(14));

        TextView quietBtn = UiSheetComponents.createActionButton(
                context, p, mediumTf, Translator.get(Keys.QuickPresetQuietBtn), UiSheetComponents.BUTTON_SECONDARY);
        TextView privacyBtn = UiSheetComponents.createActionButton(
                context, p, mediumTf, Translator.get(Keys.QuickPresetPrivacyBtn), UiSheetComponents.BUTTON_PRIMARY);

        quietBtn.setOnClickListener(v -> confirmAndApplyQuickPreset(
                QuickSetupPresets.Preset.QUIET_AND_CLEAN, Translator.get(Keys.QuickPresetQuietBtn)));
        privacyBtn.setOnClickListener(v -> confirmAndApplyQuickPreset(
                QuickSetupPresets.Preset.PRIVACY_FORTRESS, Translator.get(Keys.QuickPresetPrivacyBtn)));

        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.setMarginEnd(dp(8));
        btnRow.addView(quietBtn, b1);
        btnRow.addView(privacyBtn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(btnRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void confirmAndApplyQuickPreset(QuickSetupPresets.Preset preset, String label) {
        new UiDialog.Builder(context)
                .setTitle(label)
                .setMessage(Translator.get(Keys.QuickPresetsHint))
                .setPositiveButton(Translator.get(Keys.SettingsBackupApplyBtn), () -> {
                    int applied = SettingsBackupManager.applyQuickPreset(preset);
                    if (applied > 0) {
                        onDesignChanged();
                        showFloatingToast(Translator.get(Keys.QuickPresetAppliedToast, label), 2200L);
                    }
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private LinearLayout buildActionsCard(List<ConfigItem> actions, UiDesign.Palette p) {
        LinearLayout card = createSurfaceCard(p);
        for (int i = 0; i < actions.size(); i++) {
            card.addView(buildTextItemContainer(actions.get(i), p, i == 0));
        }
        return card;
    }

    private TextView createEntryStatusPill(UiDesign.Palette p, String text, int maxWidthDp) {
        TextView pill = new TextView(context);
        if (text != null) {
            pill.setText(text);
        }
        pill.setTextColor(p.tokens.accentText);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setMaxWidth(dp(maxWidthDp));
        pill.setMinHeight(dp(26));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(p.accentSoft);
        pillBg.setCornerRadius(dp(10));
        pill.setBackground(pillBg);
        pill.setPadding(dp(10), dp(4.5f), dp(10), dp(4.5f));
        return pill;
    }

    private LinearLayout buildSafeModeWarningBanner(UiDesign.Palette p) {
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(p.cardRadiusDp));
        bg.setColor(p.restartBadgeBg);
        bg.setStroke(Math.max(1, dp(1f)), p.restartBadgeBorder);
        card.setBackground(bg);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.SafeModeActiveTitle));
        titleTv.setTextColor(p.restartBadgeText);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        card.addView(titleTv);

        TextView descTv = new TextView(context);
        descTv.setText(Translator.get(Keys.SafeModeActiveDesc));
        descTv.setTextColor(p.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        descTv.setLineSpacing(dp(2f), 1.0f);
        descTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(4);
        card.addView(descTv, descLp);

        TextView btn = new TextView(context);
        btn.setText(Translator.get(Keys.SafeModeDisableRestartBtn));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(14), dp(9), dp(14), dp(9));
        int fillColor = ContrastGuard.ensureContrast(p.tokens.warningOrange, Color.WHITE, ContrastGuard.MIN_TEXT_CONTRAST);
        btn.setTextColor(ContrastGuard.bestOnColor(fillColor));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(fillColor);
        btnBg.setCornerRadius(dp(12));
        btn.setBackground(btnBg);
        btn.setOnClickListener(v -> {
            ConfigManager.setPauseTeleVipHooksEnabled(false);
            RestartTrampolineActivity.restartHost(Utils.getCurrentActivity());
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = dp(10);
        card.addView(btn, btnLp);
        return card;
    }

    private void notifyDependentRows(String parentKey) {
        if (parentKey == null) return;
        List<Runnable> deps = dependentRowSyncRunners.get(parentKey);
        if (deps != null) {
            for (Runnable r : deps) {
                r.run();
            }
        }
    }

    private LinearLayout buildDesignStudioEntryCard(UiDesign.Palette p) {
        DesignConfig.State cfg = DesignConfig.getState();
        SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        AtmospherePack activePack = AtmosphereEngine.resolveActivePack();

        LinearLayout card = createSurfaceCard(p);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(60));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        ImageView iconBadge = new ImageView(context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, p.accentBlue, dp(9), UiDesign.ICON_PALETTE, p.tokens.onAccentText));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(34), dp(34));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.DesignStudioTitle));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        TextView subTv = new TextView(context);
        subTv.setText(DesignStudioSheet.formatEntrySubtitle(cfg, activePack));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        subTv.setLineSpacing(dp(2f), 1.0f);
        subTv.setMaxLines(2);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2f);
        textCol.addView(subTv, subLp);

        LinearLayout trailingBox = new LinearLayout(context);
        trailingBox.setOrientation(LinearLayout.HORIZONTAL);
        trailingBox.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        trailingBox.setGravity(Gravity.CENTER_VERTICAL);

        TextView materialPill = createEntryStatusPill(p, Translator.get(activeMaterial.labelKey), 120);

        if (activePack.isActive()) {
            int packAccent = p.light ? activePack.accentLight : activePack.accentDark;
            ImageView packIv = new ImageView(context);
            packIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, packAccent));
            LinearLayout.LayoutParams pkLp = new LinearLayout.LayoutParams(dp(18), dp(18));
            if (isRtl) {
                pkLp.leftMargin = dp(6);
                trailingBox.addView(materialPill);
                trailingBox.addView(packIv, pkLp);
            } else {
                pkLp.rightMargin = dp(6);
                trailingBox.addView(packIv, pkLp);
                trailingBox.addView(materialPill);
            }
        } else {
            trailingBox.addView(materialPill);
        }

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams trailLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (isRtl) {
            trailLp.rightMargin = dp(12);
            iconLp.leftMargin = dp(14);
            row.addView(trailingBox, trailLp);
            row.addView(textCol, textLp);
            row.addView(iconBadge, iconLp);
        } else {
            iconLp.rightMargin = dp(14);
            trailLp.leftMargin = dp(10);
            row.addView(iconBadge, iconLp);
            row.addView(textCol, textLp);
            row.addView(trailingBox, trailLp);
        }

        row.setOnClickListener(v -> DesignStudioSheet.show(context, this::onDesignChanged));
        card.addView(row);
        return card;
    }

    private LinearLayout buildLiquidGlassEntryCard(UiDesign.Palette p) {
        LinearLayout card = createSurfaceCard(p);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(60));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        int glassBadgeBg = Color.rgb(14, 165, 233);
        ImageView iconBadge = new ImageView(context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, glassBadgeBg, dp(9), UiDesign.ICON_GLASS, ContrastGuard.bestOnColor(glassBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(34), dp(34));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.LiquidGlassSettings));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        String subtitle = Translator.getOrDefault(Keys.LiquidGlass + "Desc", null);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(context);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subTv.setLineSpacing(dp(2f), 1.0f);
            subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2f);
            textCol.addView(subTv, subLp);
        }

        final ConfigItem glassItem = ConfigManager.liquidGlass;
        if (glassItem != null && glassItem.hasNativeEquivalent()) {
            nativeChipController.attachNativeHintChip(textCol, null, glassItem, glassItem.getNativeTarget(), p);
        }

        final TextView statusPill = createEntryStatusPill(p, null, 145);

        Runnable refreshStatus = () -> statusPill.setText(LiquidGlassSheet.resolveSummaryLabel());
        refreshStatus.run();
        rowUiSyncRunners.put(Keys.LiquidGlass, refreshStatus);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (isRtl) {
            pillLp.rightMargin = dp(12);
            iconLp.leftMargin = dp(14);
            row.addView(statusPill, pillLp);
            row.addView(textCol, textLp);
            row.addView(iconBadge, iconLp);
        } else {
            iconLp.rightMargin = dp(14);
            pillLp.leftMargin = dp(10);
            row.addView(iconBadge, iconLp);
            row.addView(textCol, textLp);
            row.addView(statusPill, pillLp);
        }

        row.setOnClickListener(v -> LiquidGlassSheet.show(context, p, () -> {
            refreshStatus.run();
            if (glassItem != null) {
                if (LiquidGlass.hasActiveOverride(LiquidGlass.getMode(), LiquidGlass.isDefaultTuning())) {
                    nativeChipController.onTeleVipItemEnabled(glassItem);
                } else {
                    nativeChipController.refreshNativeChipStates();
                }
            }
            updateHeaderRestartIndicator();
        }));
        card.addView(row);
        return card;
    }

    private LinearLayout buildVaultEntryCard(UiDesign.Palette p) {
        LinearLayout card = createSurfaceCard(p);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(60));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        int vaultBadgeBg = Color.rgb(124, 77, 255);
        ImageView iconBadge = new ImageView(context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, vaultBadgeBg, dp(9), UiDesign.ICON_VAULT, ContrastGuard.bestOnColor(vaultBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(34), dp(34));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.VaultTitle));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        final TextView subTv = new TextView(context);
        subTv.setText(Translator.get(Keys.VaultSubtitle));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        subTv.setLineSpacing(dp(2f), 1.0f);
        subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2f);
        textCol.addView(subTv, subLp);

        TextView openPill = createEntryStatusPill(p, Translator.get(Keys.VaultOpenBtn), 135);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (isRtl) {
            pillLp.rightMargin = dp(12);
            iconLp.leftMargin = dp(14);
            row.addView(openPill, pillLp);
            row.addView(textCol, textLp);
            row.addView(iconBadge, iconLp);
        } else {
            iconLp.rightMargin = dp(14);
            pillLp.leftMargin = dp(10);
            row.addView(iconBadge, iconLp);
            row.addView(textCol, textLp);
            row.addView(openPill, pillLp);
        }

        final Runnable refreshSummary = () -> {
            final int account = UserConfig.getSelectedAccount();
            MessageStorage.getStorage().post(() -> {
                VaultDatabase db = VaultDatabase.getInstance();
                if (db == null) return;
                final VaultModels.VaultStats st = db.getStats(account, HiddenChatsSession.getConcealedDialogs(account));
                uiHandler.post(() -> {
                    if (!isViewAttached() || !subTv.isAttachedToWindow()) return;
                    if (st.totalItems() > 0) {
                        subTv.setText(String.format(Locale.getDefault(),
                                Translator.get(Keys.VaultCardSummaryFormat),
                                st.deletedCount, st.editedMessageCount, VaultSheet.formatSize(st.totalBytes())));
                    } else {
                        subTv.setText(Translator.get(Keys.VaultSubtitle));
                    }
                });
            });
        };
        refreshSummary.run();

        row.setOnClickListener(v -> VaultSheet.show(context, p, refreshSummary));
        card.addView(row);
        return card;
    }

    private LinearLayout buildSettingsBackupEntryCard(UiDesign.Palette p) {
        LinearLayout card = createSurfaceCard(p);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(60));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        int backupBadgeBg = Color.rgb(14, 165, 233);
        ImageView iconBadge = new ImageView(context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, backupBadgeBg, dp(9), UiDesign.ICON_BACKUP, ContrastGuard.bestOnColor(backupBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(34), dp(34));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.SettingsBackupTitle));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        TextView subTv = new TextView(context);
        subTv.setText(Translator.get(Keys.SettingsBackupSubtitle));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        subTv.setLineSpacing(dp(2f), 1.0f);
        subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2f);
        textCol.addView(subTv, subLp);

        TextView openPill = createEntryStatusPill(p, Translator.get(Keys.VaultOpenBtn), 135);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (isRtl) {
            pillLp.rightMargin = dp(12);
            iconLp.leftMargin = dp(14);
            row.addView(openPill, pillLp);
            row.addView(textCol, textLp);
            row.addView(iconBadge, iconLp);
        } else {
            iconLp.rightMargin = dp(14);
            pillLp.leftMargin = dp(10);
            row.addView(iconBadge, iconLp);
            row.addView(textCol, textLp);
            row.addView(openPill, pillLp);
        }

        row.setOnClickListener(v -> SettingsBackupSheet.show(context, p, this::onDesignChanged));
        card.addView(row);
        return card;
    }

    private LinearLayout buildAiPlatformEntryCard(UiDesign.Palette p) {
        LinearLayout card = createSurfaceCard(p);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(60));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        int aiBadgeBg = Color.rgb(124, 77, 255);
        ImageView iconBadge = new ImageView(context);
        iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, aiBadgeBg, dp(9), UiDesign.ICON_SPARKLES, ContrastGuard.bestOnColor(aiBadgeBg)));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(34), dp(34));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.AiPlatform));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        TextView subTv = new TextView(context);
        subTv.setText(Translator.get(Keys.AiPlatformDesc));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        subTv.setLineSpacing(dp(2f), 1.0f);
        subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2f);
        textCol.addView(subTv, subLp);

        final TextView statusPill = createEntryStatusPill(p, null, 135);

        Runnable refreshStatus = () -> statusPill.setText(AiConfig.formatSummaryLabel(
                AiConfig.getState(), Translator.get(Keys.VaultOpenBtn)));
        refreshStatus.run();

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (isRtl) {
            pillLp.rightMargin = dp(12);
            iconLp.leftMargin = dp(14);
            row.addView(statusPill, pillLp);
            row.addView(textCol, textLp);
            row.addView(iconBadge, iconLp);
        } else {
            iconLp.rightMargin = dp(14);
            pillLp.leftMargin = dp(10);
            row.addView(iconBadge, iconLp);
            row.addView(textCol, textLp);
            row.addView(statusPill, pillLp);
        }

        row.setOnClickListener(v -> AiPlatformSheet.show(context, p, refreshStatus));
        card.addView(row);
        return card;
    }

    private View buildSwitchItemContainer(ConfigItem item, UiDesign.Palette p, boolean hideTopDivider) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        if (!hideTopDivider) {
            wrapper.addView(createHairlineDivider(p));
        }

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(13), dp(16), dp(13));
        row.setMinimumHeight(dp(52));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(item.getKey()));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        String subtitle = buildSubtitleText(item);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(context);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subTv.setLineSpacing(dp(2f), 1.0f);
            subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2.5f);
            textCol.addView(subTv, subLp);
        }
        if (item.isRestartRequired()) {
            attachRestartRequiredBadge(textCol, p);
        }
        if (item.hasNativeEquivalent()) {
            nativeChipController.attachNativeHintChip(textCol, null, item, item.getNativeTarget(), p);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(context, item.isEnable(), p);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(48), dp(28));
        if (isRtl) {
            swLp.rightMargin = dp(14);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(14);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        final String itemKey = item.getKey();
        if (itemKey != null) {
            rowUiSyncRunners.put(itemKey, () -> {
                sw.setChecked(item.isEnable(), true);
                notifyDependentRows(itemKey);
            });
        }

        if (Keys.ProfileIdAtTop.equals(itemKey)) {
            Runnable syncDep = () -> {
                boolean parentOn = ConfigManager.showUserID != null && ConfigManager.showUserID.isEnable();
                row.setAlpha(parentOn ? 1f : 0.45f);
                row.setEnabled(parentOn);
                row.setClickable(parentOn);
                sw.setDisabled(!parentOn);
            };
            syncDep.run();
            dependentRowSyncRunners
                    .computeIfAbsent(Keys.ShowUserID, k -> new ArrayList<>())
                    .add(syncDep);
        }

        row.setOnClickListener(v -> {
            if (sw.isDisabled()) return;
            boolean next = !sw.isChecked();
            if (Keys.PauseTeleVipHooks.equals(itemKey) && next) {
                new AlertDialog.Builder(context)
                        .setTitle(Translator.get(Keys.SafeModeConfirmTitle))
                        .setMessage(Translator.get(Keys.SafeModeConfirmMessage))
                        .setPositiveButton(Translator.get(Keys.SafeModeConfirmEnable), (d, which) -> {
                            sw.setChecked(true, true);
                            sw.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                            ConfigManager.setPauseTeleVipHooksEnabled(true);
                            item.run();
                            RestartTrampolineActivity.restartHost(Utils.getCurrentActivity());
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
                return;
            }
            sw.setChecked(next, true);
            sw.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            item.setEnable(next);
            item.run();
            if (next) {
                nativeChipController.onTeleVipItemEnabled(item);
            } else {
                nativeChipController.refreshNativeChipStates();
            }
            notifyDependentRows(itemKey);
            updateHeaderRestartIndicator();
        });

        wrapper.addView(row);
        searchController.registerSearchEntry(itemKey, row, Translator.get(itemKey), subtitle, null, null);
        return wrapper;
    }

    private View buildExpandableItemContainer(ConfigItem parentItem, UiDesign.Palette p, boolean hideTopDivider) {
        List<ConfigItem> children = parentItem.getChildren();

        final int totalSwitchChildren = parentItem.getActiveSwitchChildCount();
        final int initialEnabled = parentItem.getEnabledActiveSwitchChildCount();
        parentItem.setEnable(initialEnabled > 0);

        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        if (!hideTopDivider) {
            wrapper.addView(createHairlineDivider(p));
        }

        LinearLayout childrenContainer = new LinearLayout(context);
        childrenContainer.setOrientation(LinearLayout.VERTICAL);
        childrenContainer.setVisibility(View.GONE);

        LinearLayout parentRow = new LinearLayout(context);
        parentRow.setOrientation(LinearLayout.HORIZONTAL);
        parentRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        parentRow.setGravity(Gravity.CENTER_VERTICAL);
        parentRow.setPadding(dp(16), dp(13), dp(16), dp(13));
        parentRow.setMinimumHeight(dp(52));
        parentRow.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(parentItem.getKey()));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams titleTvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

        final UiDesign.ValuePillBadge countBadge = totalSwitchChildren > 0
                ? UiDesign.createCompactExpandableCountPill(
                        context, p, initialEnabled + "/" + totalSwitchChildren, isRtl)
                : null;
        if (countBadge != null) {
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (isRtl) {
                badgeLp.rightMargin = dp(8);
                titleRow.addView(countBadge.root, badgeLp);
                titleRow.addView(titleTv, titleTvLp);
            } else {
                badgeLp.leftMargin = dp(8);
                titleRow.addView(titleTv, titleTvLp);
                titleRow.addView(countBadge.root, badgeLp);
            }
        } else {
            titleRow.addView(titleTv, titleTvLp);
        }

        LinearLayout.LayoutParams titleRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleRowLp.gravity = isRtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(titleRow, titleRowLp);

        String subtitle = buildSubtitleText(parentItem);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(context);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subTv.setLineSpacing(dp(2f), 1.0f);
            subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2.5f);
            textCol.addView(subTv, subLp);
        }
        if (parentItem.isRestartRequired()) {
            attachRestartRequiredBadge(textCol, p);
        }
        NativeFeatureTarget unifiedNativeTarget = parentItem.getUnifiedNativeEquivalentChildrenTarget();
        if (unifiedNativeTarget != null) {
            nativeChipController.attachNativeHintChip(textCol, null, parentItem, unifiedNativeTarget, p);
        }

        UiDesign.PillSwitchView parentSw = new UiDesign.PillSwitchView(context, initialEnabled > 0, p);
        FrameLayout parentSwHitZone = new FrameLayout(context);
        parentSwHitZone.setMinimumWidth(dp(52));
        parentSwHitZone.setMinimumHeight(dp(44));
        parentSwHitZone.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(12)));
        parentSwHitZone.addView(parentSw, new FrameLayout.LayoutParams(
                dp(48), dp(28), Gravity.CENTER));
        View vDivider = new View(context);
        vDivider.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams vDivLp = new LinearLayout.LayoutParams(Math.max(1, dp(0.7f)), dp(26));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pSwLp = new LinearLayout.LayoutParams(dp(52), dp(44));
        if (isRtl) {
            pSwLp.rightMargin = dp(10);
            textLp.leftMargin = dp(12);
            parentRow.addView(parentSwHitZone, pSwLp);
            parentRow.addView(vDivider, vDivLp);
            parentRow.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(12);
            pSwLp.leftMargin = dp(10);
            parentRow.addView(textCol, textLp);
            parentRow.addView(vDivider, vDivLp);
            parentRow.addView(parentSwHitZone, pSwLp);
        }

        wrapper.addView(parentRow);
        wrapper.addView(childrenContainer);

        final UiDesign.PillSwitchView[] childSwitches = children != null
                ? new UiDesign.PillSwitchView[children.size()]
                : new UiDesign.PillSwitchView[0];

        final Runnable syncExpandableUi = () -> {
            int count = 0;
            if (children != null) {
                for (int i = 0; i < children.size(); i++) {
                    ConfigItem c = children.get(i);
                    if (c == null || c.getType() != ConfigItem.SWITCH) continue;
                    boolean on = c.isEnable();
                    if (on) count++;
                    if (childSwitches[i] != null) childSwitches[i].setChecked(on, true);
                }
            }
            parentItem.setEnable(count > 0);
            parentSw.setChecked(count > 0, true);
            if (countBadge != null) {
                countBadge.label.setText(count + "/" + totalSwitchChildren);
            }
        };
        if (parentItem.getKey() != null) {
            rowUiSyncRunners.put(parentItem.getKey(), syncExpandableUi);
        }

        if (children != null) {
            for (int i = 0; i < children.size(); i++) {
                final ConfigItem child = children.get(i);

                childrenContainer.addView(createHairlineDivider(p, dp(32)));

                LinearLayout childRow = new LinearLayout(context);
                childRow.setOrientation(LinearLayout.HORIZONTAL);
                childRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                childRow.setGravity(Gravity.CENTER_VERTICAL);
                childRow.setPadding(isRtl ? dp(16) : dp(32), dp(13), isRtl ? dp(32) : dp(16), dp(13));
                childRow.setMinimumHeight(dp(50));
                childRow.setBackground(UiDesign.createRowRipple(p.ripple));

                LinearLayout cTextCol = new LinearLayout(context);
                cTextCol.setOrientation(LinearLayout.VERTICAL);
                cTextCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

                TextView childTitle = new TextView(context);
                childTitle.setText(Translator.get(child.getKey()));
                childTitle.setTextColor(p.textPrimary);
                childTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                childTitle.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
                childTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                cTextCol.addView(childTitle);
                String childSub = buildSubtitleText(child);
                if (childSub != null && !childSub.isEmpty()) {
                    TextView childSubTv = new TextView(context);
                    childSubTv.setText(childSub);
                    childSubTv.setTextColor(p.textSecondary);
                    childSubTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                    childSubTv.setLineSpacing(dp(1.5f), 1.0f);
                    childSubTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
                    childSubTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    csLp.topMargin = dp(2f);
                    cTextCol.addView(childSubTv, csLp);
                }
                if (child.isRestartRequired()) {
                    attachRestartRequiredBadge(cTextCol, p);
                }
                if (child.hasNativeEquivalent()) {
                    nativeChipController.attachNativeHintChip(cTextCol, null, child, child.getNativeTarget(), p);
                }

                UiDesign.PillSwitchView childSw = new UiDesign.PillSwitchView(context, child.isEnable(), p);
                childSwitches[i] = childSw;
                if (child.getKey() != null) {
                    rowUiSyncRunners.put(child.getKey(), syncExpandableUi);
                }
                LinearLayout.LayoutParams cTextLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                LinearLayout.LayoutParams cSwLp = new LinearLayout.LayoutParams(dp(48), dp(28));
                if (isRtl) {
                    cSwLp.rightMargin = dp(14);
                    childRow.addView(childSw, cSwLp);
                    childRow.addView(cTextCol, cTextLp);
                } else {
                    cTextLp.rightMargin = dp(14);
                    childRow.addView(cTextCol, cTextLp);
                    childRow.addView(childSw, cSwLp);
                }

                childRow.setOnClickListener(v -> {
                    boolean next = !childSw.isChecked();
                    child.setEnable(next);
                    syncExpandableUi.run();
                    childSw.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    child.run();
                    if (next) {
                        nativeChipController.onTeleVipItemEnabled(child);
                    } else {
                        nativeChipController.refreshNativeChipStates();
                    }
                    updateHeaderRestartIndicator();
                });

                childrenContainer.addView(childRow);
                searchController.registerSearchEntry(child.getKey(), childRow, Translator.get(child.getKey()),
                        buildSubtitleText(child), parentItem.getKey(), null);
            }
        }

        parentSwHitZone.setOnClickListener(v -> {
            boolean next = !parentSw.isChecked();
            parentSw.setChecked(next, true);
            parentSw.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            parentItem.setEnable(next);
            if (children != null) {
                for (int i = 0; i < children.size(); i++) {
                    ConfigItem c = children.get(i);
                    if (c.getType() != ConfigItem.SWITCH) continue;
                    c.setEnable(next);
                    c.run();
                    if (childSwitches[i] != null) childSwitches[i].setChecked(next, true);
                }
                if (countBadge != null) {
                    countBadge.label.setText((next ? totalSwitchChildren : 0) + "/" + totalSwitchChildren);
                }
            }
            if (next) {
                nativeChipController.onTeleVipItemEnabled(parentItem);
            } else {
                nativeChipController.refreshNativeChipStates();
            }
            updateHeaderRestartIndicator();
        });

        parentRow.setOnClickListener(v -> {
            boolean show = childrenContainer.getVisibility() != View.VISIBLE;
            childrenContainer.setVisibility(show ? View.VISIBLE : View.GONE);
            if (countBadge != null) {
                countBadge.chevron.animate().rotation(show ? 180f : 0f).setDuration(180).start();
            }
        });

        searchController.registerSearchEntry(parentItem.getKey(), parentRow, Translator.get(parentItem.getKey()), subtitle,
                null, searchController.collectChildrenSearchTerms(children));
        searchController.registerExpandableOpenRunner(parentItem.getKey(), () -> {
            if (childrenContainer.getVisibility() != View.VISIBLE) {
                childrenContainer.setVisibility(View.VISIBLE);
                if (countBadge != null) {
                    countBadge.chevron.setRotation(180f);
                }
            }
        });

        return wrapper;
    }

    private View buildTextItemContainer(ConfigItem item, UiDesign.Palette p, boolean hideTopDivider) {
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        if (!hideTopDivider) {
            wrapper.addView(createHairlineDivider(p));
        }

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(13), dp(16), dp(13));
        row.setMinimumHeight(dp(52));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        String key = item.getKey();
        boolean isChannel = Keys.DeveloperChannel.equals(key);
        boolean isRestart = Keys.RestartApp.equals(key);
        boolean isFactoryReset = Keys.FactoryResetSettings.equals(key);
        boolean isCalendar = Keys.Calendar.equals(key);
        boolean isDownloadSpeed = Keys.DownloadSpeed.equals(key);
        boolean isAlwaysShowProxy = Keys.AlwaysShowProxy.equals(key);
        boolean isHidePhone = Keys.HidePhone.equals(key);

        ImageView iconBadge = null;
        LinearLayout.LayoutParams iconLp = null;
        if (isChannel || isRestart || isFactoryReset) {
            iconBadge = new ImageView(context);
            if (isChannel) {
                iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                        p, p.accentBlue, dp(9), UiDesign.ICON_TELEGRAM, p.tokens.onAccentText));
            } else {
                int dangerBg = p.tokens.dangerRed;
                iconBadge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                        p, dangerBg, dp(9), UiDesign.ICON_RESTART, ContrastGuard.bestOnColor(dangerBg)));
            }
            iconLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        }

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(key));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTextColor(isChannel ? p.tokens.accentText : (isFactoryReset ? p.tokens.dangerRed : p.textPrimary));
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        if (isChannel || isRestart || isFactoryReset) {
            titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        textCol.addView(titleTv);

        String subtitle = buildSubtitleText(item);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(context);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subTv.setLineSpacing(dp(2f), 1.0f);
            subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2f);
            textCol.addView(subTv, subLp);
        }
        if (item.isRestartRequired()) {
            attachRestartRequiredBadge(textCol, p);
        }
        if (item.hasNativeEquivalent()) {
            nativeChipController.attachNativeHintChip(textCol, null, item, item.getNativeTarget(), p);
        }

        boolean isInlinePicker = isCalendar || isDownloadSpeed || isAlwaysShowProxy || isHidePhone;
        boolean isSheetPicker = SettingsSheetRouter.isSheetKey(key);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

        if (isInlinePicker) {
            final String[] options;
            if (isCalendar) {
                options = new String[]{
                        Translator.get(Keys.Gregorian),
                        Translator.get(Keys.Hijri),
                        Translator.get(Keys.Persian),
                        Translator.get(Keys.Lunisolar)
                };
            } else if (isDownloadSpeed) {
                options = new String[]{
                        Translator.get(Keys.SpeedOff),
                        Translator.get(Keys.SpeedFast),
                        Translator.get(Keys.SpeedUltra)
                };
            } else if (isHidePhone) {
                options = new String[]{
                        Translator.get(Keys.HidePhoneOff),
                        Translator.get(Keys.HidePhoneHide),
                        Translator.get(Keys.HidePhoneSpoiler)
                };
            } else {
                options = new String[]{
                        Translator.get(Keys.ProxyDisplayOff),
                        Translator.get(Keys.ProxyDisplayMenu),
                        Translator.get(Keys.ProxyDisplayTopBar)
                };
            }
            int currentVal = item.getIntValue();
            if (currentVal < 0 || currentVal >= options.length) currentVal = 0;

            final UiDesign.ValuePillBadge pillBadge = UiDesign.createExpandableValuePill(
                    context, p, options[currentVal], isRtl);
            if (isRtl) {
                LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                valLp.rightMargin = dp(12);
                row.addView(pillBadge.root, valLp);
                row.addView(textCol, textLp);
            } else {
                textLp.rightMargin = dp(12);
                row.addView(textCol, textLp);
                row.addView(pillBadge.root);
            }
            wrapper.addView(row);

            final UiDesign.ExpandableOptionTray tray = new UiDesign.ExpandableOptionTray(
                    context, options, currentVal, p, isRtl, pillBadge.chevron);
            wrapper.addView(tray, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            if (key != null) {
                rowUiSyncRunners.put(key, () -> {
                    int v = item.getIntValue();
                    if (v < 0 || v >= options.length) v = 0;
                    pillBadge.label.setText(options[v]);
                    tray.setSelectedIndex(v);
                });
            }

            row.setOnClickListener(v -> tray.toggle());
            tray.setOnOptionSelectListener((which, commitAndCollapse) -> {
                item.setIntValue(which);
                item.run();
                pillBadge.label.setText(options[which]);
                if (which > 0) {
                    nativeChipController.onTeleVipItemEnabled(item);
                } else {
                    nativeChipController.refreshNativeChipStates();
                }
                updateHeaderRestartIndicator();
                commitAndCollapse.run();
            });
            searchController.registerSearchEntry(key, row, Translator.get(key), subtitle, null, String.join(" ", options));
            return wrapper;
        } else if (isSheetPicker) {
            TextView valTv = new TextView(context);
            valTv.setTextColor(p.tokens.accentText);
            valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            valTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            valTv.setSingleLine(true);
            valTv.setEllipsize(TextUtils.TruncateAt.END);
            valTv.setMaxWidth(dp(145));
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(p.accentSoft);
            pill.setCornerRadius(dp(10));
            valTv.setBackground(pill);
            valTv.setPadding(dp(10), dp(4), dp(10), dp(4));

            valTv.setText(SettingsSheetRouter.resolveSummaryLabel(context, key));
            if (SettingsSheetRouter.isAsyncSummaryKey(key)) {
                SettingsSheetRouter.loadSummaryLabelAsync(context, key, label -> {
                    if (isViewAttached() && valTv.isAttachedToWindow()) {
                        valTv.setText(label);
                    }
                });
            }

            if (isRtl) {
                LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                valLp.rightMargin = dp(12);
                row.addView(valTv, valLp);
                row.addView(textCol, textLp);
            } else {
                textLp.rightMargin = dp(12);
                row.addView(textCol, textLp);
                row.addView(valTv);
            }

            final Runnable syncSheetLabel = () -> {
                if (SettingsSheetRouter.isAsyncSummaryKey(key)) {
                    SettingsSheetRouter.loadSummaryLabelAsync(context, key, label -> {
                        if (isViewAttached() && valTv.isAttachedToWindow()) {
                            valTv.setText(label);
                        }
                    });
                } else {
                    valTv.setText(SettingsSheetRouter.resolveSummaryLabel(context, key));
                }
            };
            if (key != null) {
                rowUiSyncRunners.put(key, syncSheetLabel);
            }

            row.setOnClickListener(v -> SettingsSheetRouter.openSheet(
                    context, item, p, new SettingsSheetRouter.HostCallbacks() {
                        @Override public void onLabelChanged(String newLabel) { valTv.setText(newLabel); }
                        @Override public void onRestartStateChanged() { updateHeaderRestartIndicator(); }
                        @Override public void onNativeItemEnabled(ConfigItem target) { nativeChipController.onTeleVipItemEnabled(target); }
                        @Override public void onRefreshNativeChips() { nativeChipController.refreshNativeChipStates(); }
                    }));
        } else {
            if (iconBadge != null && iconLp != null) {
                if (isRtl) {
                    iconLp.leftMargin = dp(14);
                    row.addView(textCol, textLp);
                    row.addView(iconBadge, iconLp);
                } else {
                    iconLp.rightMargin = dp(14);
                    row.addView(iconBadge, iconLp);
                    row.addView(textCol, textLp);
                }
            } else {
                row.addView(textCol, textLp);
            }
            if (isChannel) {
                row.setOnClickListener(v -> {
                    try {
                        Browser.openUrl(context, "https://t.me/televipnext");
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                });
            } else if (isRestart) {
                row.setOnClickListener(v -> restartHostApp(row));
            } else if (isFactoryReset) {
                row.setOnClickListener(v -> confirmAndFactoryReset());
            }
        }

        wrapper.addView(row);
        String extraTerms = SettingsSheetRouter.resolveExtraSearchTerms(key);
        searchController.registerSearchEntry(key, row, Translator.get(key), subtitle, null, extraTerms);
        return wrapper;
    }

    private TextView buildFootnoteView(ConfigItem item, UiDesign.Palette p) {
        TextView tv = new TextView(context);
        tv.setText(Translator.get(item.getKey()));
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setLineSpacing(dp(2f), 1.0f);
        tv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        tv.setPadding(dp(4), dp(4), dp(4), dp(4));
        tv.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(8)));
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        final boolean[] expanded = {false};
        tv.setOnClickListener(v -> {
            expanded[0] = !expanded[0];
            if (expanded[0]) {
                tv.setMaxLines(Integer.MAX_VALUE);
                tv.setEllipsize(null);
            } else {
                tv.setMaxLines(2);
                tv.setEllipsize(TextUtils.TruncateAt.END);
            }
        });
        return tv;
    }

    private void restartHostApp(View anchor) {
        RestartTrampolineActivity.restartHost(Utils.getCurrentActivity());
    }

    private void confirmAndFactoryReset() {
        try {
            new UiDialog.Builder(context)
                    .setTitle(Translator.get(Keys.FactoryResetConfirmTitle))
                    .setMessage(Translator.get(Keys.FactoryResetConfirmMessage))
                    .setPositiveButton(Translator.get(Keys.FactoryResetConfirmAction), () -> {
                        if (com.magiii.televipnext.core.config.SettingsBackupManager.factoryResetAllSettings()) {
                            onDesignChanged();
                            showFloatingToast(Translator.get(Keys.FactoryResetSuccess), 2400L);
                        }
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        } catch (Throwable t) {
            Logger.e(t);
        }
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

    private void updateHeaderRestartIndicator() {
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

    private void showFloatingToast(String text, long durationMs) {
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

    private void attachRestartRequiredBadge(LinearLayout textCol, UiDesign.Palette p) {
        LinearLayout badgeBox = new LinearLayout(context);
        badgeBox.setOrientation(LinearLayout.HORIZONTAL);
        badgeBox.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        badgeBox.setGravity(Gravity.CENTER_VERTICAL);
        badgeBox.setPadding(dp(8), dp(3.5f), dp(8), dp(3.5f));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(6));
        badgeBg.setColor(p.restartBadgeBg);
        badgeBg.setStroke(Math.max(1, dp(0.75f)), p.restartBadgeBorder);
        badgeBox.setBackground(badgeBg);

        ImageView iconIv = new ImageView(context);
        iconIv.setImageDrawable(UiDesign.UiIcons.restartIcon(p.restartBadgeText));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(11), dp(11));

        TextView labelTv = new TextView(context);
        labelTv.setText(Translator.get(Keys.RestartRequired));
        labelTv.setTextColor(p.restartBadgeText);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        labelTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelTv.setSingleLine(true);
        labelTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        if (isRtl) {
            iconLp.leftMargin = dp(5);
            badgeBox.addView(labelTv);
            badgeBox.addView(iconIv, iconLp);
        } else {
            iconLp.rightMargin = dp(5);
            badgeBox.addView(iconIv, iconLp);
            badgeBox.addView(labelTv);
        }

        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        badgeLp.topMargin = dp(6f);
        badgeLp.gravity = isRtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(badgeBox, badgeLp);
    }

    private String buildSubtitleText(ConfigItem item) {
        String desc = Translator.getOrDefault(item.getKey() + "Desc", null);
        if (desc == null || desc.isEmpty()) {
            desc = item.getValue();
        }
        return desc;
    }

    private Drawable createSectionBadge(String headerKey, UiDesign.Palette p) {
        return SettingsSheetRouter.createSectionBadge(context, headerKey, p);
    }

    private LinearLayout createSurfaceCard(UiDesign.Palette p) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, dp(p.cardRadiusDp)));
        card.setClipToOutline(true);
        return card;
    }

    private View createHairlineDivider(UiDesign.Palette p) {
        return createHairlineDivider(p, dp(16));
    }

    private View createHairlineDivider(UiDesign.Palette p, int startMarginPx) {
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

    private int dp(float v) {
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

    private static final class SectionData {
        final String headerKey;
        final List<ConfigItem> items = new ArrayList<>();
        final List<ConfigItem> footnotes = new ArrayList<>();

        SectionData(String headerKey) {
            this.headerKey = headerKey;
        }
    }
}
