package com.magiii.televipnext.settings.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.DesignLayerPolicy;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Full-screen two-step Welcome onboarding flow inside TeleVip Next Settings:
 * <ol>
 *     <li>Step 1 (Notices): brand hero, privacy, disclaimer, and quick tips.</li>
 *     <li>Step 2 (Quick Setup &amp; Community): {@link WelcomeSetupPreset.SetupMode} choice
 *     ({@code Keep Current} when reopened from Credits, {@code Fresh Start}, or expandable
 *     {@code Recommended} essentials) alongside the optional expandable Telegram community
 *     join card ({@code @televipnext}, {@code @televipnext_chat}, {@code @televipnext_assets}).</li>
 * </ol>
 */
public final class WelcomeGate {

    public static final String OFFICIAL_CHANNEL_USERNAME = "televipnext";
    public static final String COMMUNITY_CHAT_USERNAME = "televipnext_chat";
    public static final String ASSETS_CHANNEL_USERNAME = "televipnext_assets";
    public static final String PREF_JOIN_DISMISSED = "JTV";
    public static final String PREF_WELCOME_VERSION = "JTV_V";
    public static final int CURRENT_WELCOME_VERSION = 2;

    static final int STEP_NOTICES = 0;
    static final int STEP_SETUP = 1;

    static final class CommunityTarget {
        final String username;
        final String nameKey;
        final String roleKey;
        final int iconType;
        final int accentColor;
        boolean selected;
        boolean alreadyMember;
        TelegramChannelClient.ChannelInfo knownPeer;

        CommunityTarget(
                String username,
                String nameKey,
                String roleKey,
                int iconType,
                int accentColor,
                boolean defaultSelected) {
            this.username = username;
            this.nameKey = nameKey;
            this.roleKey = roleKey;
            this.iconType = iconType;
            this.accentColor = accentColor;
            this.selected = defaultSelected;
        }
    }

    static final class CommunitySelectionModel {
        private final List<CommunityTarget> targets;

        private CommunitySelectionModel(List<CommunityTarget> targets) {
            this.targets = targets;
        }

        static CommunitySelectionModel createDefault() {
            List<CommunityTarget> list = new ArrayList<>(3);
            list.add(new CommunityTarget(
                    OFFICIAL_CHANNEL_USERNAME,
                    Keys.DeveloperChannel,
                    Keys.CreditsChannelRole,
                    UiVectorIcons.ICON_TELEGRAM,
                    0xFF28A8EA,
                    true));
            list.add(new CommunityTarget(
                    COMMUNITY_CHAT_USERNAME,
                    Keys.CreditsChatGroup,
                    Keys.CreditsChatGroupRole,
                    UiVectorIcons.ICON_MESSAGES,
                    0xFF34C759,
                    true));
            list.add(new CommunityTarget(
                    ASSETS_CHANNEL_USERNAME,
                    Keys.CreditsAssetsChannel,
                    Keys.CreditsAssetsChannelRole,
                    UiVectorIcons.ICON_VAULT,
                    0xFFFF9F0A,
                    true));
            return new CommunitySelectionModel(list);
        }

        int size() {
            return targets.size();
        }

        CommunityTarget get(int index) {
            return targets.get(index);
        }

        int activeCount() {
            int count = 0;
            for (CommunityTarget target : targets) {
                if (target.alreadyMember || target.selected) {
                    count++;
                }
            }
            return count;
        }

        boolean isAllAlreadyJoined() {
            for (CommunityTarget target : targets) {
                if (!target.alreadyMember) {
                    return false;
                }
            }
            return !targets.isEmpty();
        }

        boolean hasPendingJoins() {
            for (CommunityTarget target : targets) {
                if (!target.alreadyMember && target.selected) {
                    return true;
                }
            }
            return false;
        }

        boolean isMasterChecked() {
            return isAllAlreadyJoined() || hasPendingJoins();
        }

        List<CommunityTarget> pendingJoinTargets() {
            List<CommunityTarget> pending = new ArrayList<>();
            for (CommunityTarget target : targets) {
                if (!target.alreadyMember && target.selected) {
                    pending.add(target);
                }
            }
            return pending;
        }

        String pendingHandlesSummary() {
            StringBuilder sb = new StringBuilder();
            for (CommunityTarget target : targets) {
                if (!target.alreadyMember && target.selected) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append('@').append(target.username);
                }
            }
            return sb.toString();
        }

        boolean toggleEntry(int index, boolean locked) {
            if (locked || index < 0 || index >= targets.size()) {
                return false;
            }
            CommunityTarget target = targets.get(index);
            if (target.alreadyMember) {
                return false;
            }
            target.selected = !target.selected;
            return true;
        }

        boolean toggleMaster(boolean locked) {
            if (locked || isAllAlreadyJoined()) {
                return false;
            }
            boolean nextState = !hasPendingJoins();
            for (CommunityTarget target : targets) {
                if (!target.alreadyMember) {
                    target.selected = nextState;
                }
            }
            return true;
        }

        boolean markPeerInfo(String username, TelegramChannelClient.ChannelInfo info) {
            if (username == null) return false;
            for (CommunityTarget target : targets) {
                if (target.username.equalsIgnoreCase(username)) {
                    target.knownPeer = info;
                    if (info != null && info.member && !target.alreadyMember) {
                        target.alreadyMember = true;
                        return true;
                    }
                    return false;
                }
            }
            return false;
        }
    }

    enum ContinueAction {
        UNLOCK_IMMEDIATELY,
        JOIN_AND_UNLOCK
    }

    public interface Callbacks {
        void onUnlocked(boolean justJoined);
        default void onSetupApplied(WelcomeSetupPreset.ApplyResult result) {}
        default void onJoinedInBackground() {}
        void onCloseRequested();
    }

    private final Context context;
    private final UiDesign.Palette palette;
    private final UiDesign.Palette cardPalette;
    private final boolean rtl;
    private final boolean openedFromCredits;
    private final Typeface mediumTf;
    private final Typeface boldTf;
    private final Callbacks callbacks;

    private final FrameLayout root;
    private final LinearLayout topBar;
    private final int topBarExtraPx;
    private final View stepDot1;
    private final View stepDot2;
    private final LinearLayout step1Page;
    private final LinearLayout step2Page;
    private final LinearLayout step1BottomDock;
    private final LinearLayout step2BottomDock;
    private View headerDecor;

    // Step 2: Starter setup preset state & views
    private final WelcomeSetupPreset.SetupSelectionModel setupModel;
    private LinearLayout keepCurrentCard;
    private CircleCheckboxView keepCurrentCheckbox;
    private LinearLayout freshCard;
    private CircleCheckboxView freshCheckbox;
    private LinearLayout recommendedCard;
    private LinearLayout recommendedChildrenContainer;
    private UiDesign.ValuePillBadge recommendedCountPill;
    private CircleCheckboxView recommendedMasterCheckbox;
    private LinearLayout[] recommendedChildRows;
    private CircleCheckboxView[] recommendedChildCheckboxes;
    private boolean recommendedExpanded = false;

    // Step 2: Telegram community state & views
    private final CommunitySelectionModel selectionModel;
    private LinearLayout communityCard;
    private LinearLayout communityChildrenContainer;
    private UiDesign.ValuePillBadge communityCountPill;
    private FrameLayout masterCheckHitZone;
    private TextView joinDescTv;
    private CircleCheckboxView joinCheckbox;
    private LinearLayout[] childRows;
    private TextView[] childDescViews;
    private CircleCheckboxView[] childCheckboxes;
    private boolean communityExpanded = false;

    private TextView finishBtn;
    private int currentStep = STEP_NOTICES;
    private final List<TelegramChannelClient.Handle> activeHandles = new ArrayList<>();
    private boolean joining = false;
    private boolean unlocked = false;
    private boolean destroyed = false;

    public static boolean shouldShowGate() {
        return shouldShowGateForVersion(ConfigPreferences.getInt(PREF_WELCOME_VERSION));
    }

    public static boolean hasSeenPreviousWelcome() {
        return ConfigPreferences.getBoolean(PREF_JOIN_DISMISSED);
    }

    static boolean shouldShowGateForVersion(int seenVersion) {
        return seenVersion < CURRENT_WELCOME_VERSION;
    }

    static ContinueAction resolveContinueAction(boolean joinOptIn, boolean alreadyMember) {
        return (joinOptIn && !alreadyMember)
                ? ContinueAction.JOIN_AND_UNLOCK
                : ContinueAction.UNLOCK_IMMEDIATELY;
    }

    static boolean shouldToastJoined(TelegramChannelClient.JoinOutcome outcome) {
        return outcome == TelegramChannelClient.JoinOutcome.JOINED;
    }

    static boolean canToggleJoinOptIn(boolean alreadyMember, boolean joining, boolean unlocked) {
        return !alreadyMember && !joining && !unlocked;
    }

    public WelcomeGate(
            Context context,
            UiDesign.Palette p,
            int statusBarHeight,
            int navBarHeight,
            Callbacks callbacks) {
        this(context, p, statusBarHeight, navBarHeight, false, callbacks);
    }

    public WelcomeGate(
            Context context,
            UiDesign.Palette p,
            int statusBarHeight,
            int navBarHeight,
            boolean openedFromCredits,
            Callbacks callbacks) {
        this.context = context;
        this.palette = p;
        this.rtl = Translator.isRtl();
        this.openedFromCredits = openedFromCredits;
        this.callbacks = callbacks;

        this.mediumTf = AndroidHelpers.mediumTypeface();
        this.boldTf = AndroidHelpers.mediumBoldTypeface();

        final AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        final boolean hasAtm = activePack.isActive();
        final boolean showBackdrop = DesignLayerPolicy.shouldShowSettingsBackdrop(DesignConfig.getState(), activePack);
        this.cardPalette = showBackdrop ? UiDesign.Palette.of(p.light, activePack) : p;

        Set<String> nativeProvided = WelcomeSetupPreset.readNativeProvidedKeys(context);
        this.setupModel = WelcomeSetupPreset.SetupSelectionModel.createDefault(openedFromCredits, nativeProvided);
        this.selectionModel = CommunitySelectionModel.createDefault();

        this.root = new FrameLayout(context);
        this.root.setBackground(UiDesign.createAuroraBackground(p));
        this.root.setClickable(true);
        this.root.setFocusable(true);
        if (showBackdrop) {
            AtmosphereArtwork.AtmosphereBackdropView backdropView =
                    new AtmosphereArtwork.AtmosphereBackdropView(context);
            backdropView.configure(activePack, p.light);
            this.root.addView(backdropView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);

        // Shared top bar with Back button and centered 2-step indicator
        boolean hasHeaderDecor = activePack.hasHeaderDecor();
        this.topBarExtraPx = dp(hasHeaderDecor ? 34 : 10);
        this.topBar = new LinearLayout(context);
        this.topBar.setOrientation(LinearLayout.HORIZONTAL);
        this.topBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        this.topBar.setGravity(Gravity.CENTER_VERTICAL);
        this.topBar.setPadding(dp(14), Math.max(0, statusBarHeight) + topBarExtraPx, dp(14), dp(4));

        ImageView backBtn = UiDesign.createBackCircleButton(context, p, this::onTopBarBackClicked);
        backBtn.setContentDescription(Translator.get(Keys.CommonBack));
        if (rtl) {
            backBtn.setScaleX(-1f);
        }

        LinearLayout stepIndicator = new LinearLayout(context);
        stepIndicator.setOrientation(LinearLayout.HORIZONTAL);
        stepIndicator.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        stepIndicator.setGravity(Gravity.CENTER);
        this.stepDot1 = new View(context);
        this.stepDot2 = new View(context);
        LinearLayout.LayoutParams d1Lp = new LinearLayout.LayoutParams(dp(22), dp(5));
        LinearLayout.LayoutParams d2Lp = new LinearLayout.LayoutParams(dp(6), dp(5));
        if (rtl) {
            d2Lp.rightMargin = dp(6);
            stepIndicator.addView(this.stepDot2, d2Lp);
            stepIndicator.addView(this.stepDot1, d1Lp);
        } else {
            d1Lp.rightMargin = dp(6);
            stepIndicator.addView(this.stepDot1, d1Lp);
            stepIndicator.addView(this.stepDot2, d2Lp);
        }

        View spacer = new View(context);
        LinearLayout.LayoutParams indicatorLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            this.topBar.addView(spacer, new LinearLayout.LayoutParams(dp(40), dp(40)));
            this.topBar.addView(stepIndicator, indicatorLp);
            this.topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        } else {
            this.topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
            this.topBar.addView(stepIndicator, indicatorLp);
            this.topBar.addView(spacer, new LinearLayout.LayoutParams(dp(40), dp(40)));
        }
        column.addView(this.topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2-step page container
        FrameLayout stepContainer = new FrameLayout(context);
        this.step1BottomDock = new LinearLayout(context);
        this.step1Page = buildStep1Notices(navBarHeight, hasAtm, activePack, this.step1BottomDock);
        this.step2BottomDock = new LinearLayout(context);
        this.step2Page = buildStep2SetupAndCommunity(navBarHeight, this.step2BottomDock);
        this.step2Page.setVisibility(View.GONE);

        stepContainer.addView(this.step1Page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        stepContainer.addView(this.step2Page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        column.addView(stepContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        this.root.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        if (hasAtm) {
            float densityVal = AtmosphereEngine.resolveEffectiveParticleDensity(DesignConfig.getState(), activePack);
            if (densityVal > 0.02f) {
                ParticleOverlayView particles = new ParticleOverlayView(context);
                particles.configure(activePack, p.light, densityVal);
                this.root.addView(particles, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }
            if (activePack.hasHeaderDecor()) {
                AtmosphereArtwork.HeaderDecorView decorView = new AtmosphereArtwork.HeaderDecorView(context);
                decorView.configure(activePack, p.light);
                FrameLayout.LayoutParams decorLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, dp(34), Gravity.TOP);
                decorLp.topMargin = Math.max(0, statusBarHeight - dp(2));
                this.headerDecor = decorView;
                this.root.addView(decorView, decorLp);
            }
        }

        updateStepIndicator();
        syncSetupUi(false);
        syncCommunityUi(false);
        startSilentMembershipCheck();
    }

    private LinearLayout buildStep1Notices(
            int navBarHeight,
            boolean hasAtm,
            AtmospherePack activePack,
            LinearLayout dock) {
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);

        LinearLayout contentWrap = new LinearLayout(context);
        contentWrap.setOrientation(LinearLayout.VERTICAL);
        contentWrap.setGravity(Gravity.CENTER_VERTICAL);
        contentWrap.setPadding(dp(20), dp(8), dp(20), dp(20));

        ImageView emblem = new ImageView(context);
        emblem.setImageDrawable(UiDesign.brandEmblemDrawable(palette, dp(16)));
        emblem.setElevation(dp(6));
        LinearLayout.LayoutParams emblemLp = new LinearLayout.LayoutParams(dp(58), dp(58));
        emblemLp.gravity = Gravity.CENTER_HORIZONTAL;
        emblemLp.bottomMargin = dp(12);
        contentWrap.addView(emblem, emblemLp);

        TextView titleTv = new TextView(context);
        titleTv.setText("TeleVip Next");
        titleTv.setTextColor(palette.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f);
        titleTv.setTypeface(boldTf);
        titleTv.setLetterSpacing(-0.02f);
        titleTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.bottomMargin = dp(5);
        contentWrap.addView(titleTv, titleLp);

        TextView subtitleTv = new TextView(context);
        subtitleTv.setText(Translator.get(Keys.WelcomeSubtitle));
        subtitleTv.setTextColor(palette.textSecondary);
        subtitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        subtitleTv.setLineSpacing(dp(2.5f), 1.0f);
        subtitleTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.leftMargin = dp(8);
        subLp.rightMargin = dp(8);
        subLp.bottomMargin = dp(hasAtm ? 10 : 18);
        contentWrap.addView(subtitleTv, subLp);

        if (hasAtm) {
            LinearLayout greetPill = buildAtmosphereGreetingPill(palette, activePack);
            LinearLayout.LayoutParams greetLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            greetLp.gravity = Gravity.CENTER_HORIZONTAL;
            greetLp.bottomMargin = dp(18);
            contentWrap.addView(greetPill, greetLp);
        }

        contentWrap.addView(buildSectionLabel(Translator.get(Keys.WelcomeNoticeHeader), 0));

        LinearLayout noticeCard = new LinearLayout(context);
        noticeCard.setOrientation(LinearLayout.VERTICAL);
        noticeCard.setBackground(UiDesign.createCardDrawable(cardPalette, dp(palette.cardRadiusDp)));
        noticeCard.setClipToOutline(true);

        int badgeRadius = dp(10);
        int privacyColor = Color.rgb(52, 199, 89);
        int disclaimerColor = Color.rgb(255, 149, 0);
        int tipsColor = Color.rgb(139, 107, 255);

        noticeCard.addView(buildNoticeRow(
                createCustomBadgeDrawable(palette, privacyColor, badgeRadius,
                        createShieldCheckIcon(palette.usesSolidBadges ? ContrastGuard.bestOnColor(privacyColor) : privacyColor)),
                Translator.get(Keys.WelcomeNoticePrivacyTitle),
                Translator.get(Keys.WelcomeNoticePrivacyDesc)));
        noticeCard.addView(createInsetDivider(palette));
        noticeCard.addView(buildNoticeRow(
                createCustomBadgeDrawable(palette, disclaimerColor, badgeRadius,
                        UiVectorIcons.infoIcon(palette.usesSolidBadges ? ContrastGuard.bestOnColor(disclaimerColor) : disclaimerColor)),
                Translator.get(Keys.WelcomeNoticeDisclaimerTitle),
                Translator.get(Keys.WelcomeNoticeDisclaimerDesc)));
        noticeCard.addView(createInsetDivider(palette));
        noticeCard.addView(buildNoticeRow(
                UiDesign.badgeDrawable(palette, tipsColor, badgeRadius, UiVectorIcons.ICON_SPARKLES, ContrastGuard.bestOnColor(tipsColor)),
                Translator.get(Keys.WelcomeNoticeTipsTitle),
                Translator.get(Keys.WelcomeNoticeTipsDesc)));

        contentWrap.addView(noticeCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(contentWrap, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        page.addView(createHorizontalDivider(palette));

        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(dp(20), dp(14), dp(20), navBarHeight + dp(14));

        TextView continueBtn = buildPrimaryButton(Translator.get(Keys.WelcomeContinue), () -> showStep(STEP_SETUP));
        dock.addView(continueBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView closeBtn = buildSecondaryButton(Translator.get(Keys.WelcomeClose), () -> {
            if (callbacks != null) callbacks.onCloseRequested();
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        closeLp.topMargin = dp(6);
        dock.addView(closeBtn, closeLp);

        page.addView(dock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return page;
    }

    private LinearLayout buildStep2SetupAndCommunity(int navBarHeight, LinearLayout dock) {
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);

        LinearLayout contentWrap = new LinearLayout(context);
        contentWrap.setOrientation(LinearLayout.VERTICAL);
        contentWrap.setPadding(dp(20), dp(10), dp(20), dp(20));

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.WelcomeSetupTitle));
        titleTv.setTextColor(palette.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        titleTv.setTypeface(boldTf);
        titleTv.setLetterSpacing(-0.02f);
        titleTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.bottomMargin = dp(4);
        contentWrap.addView(titleTv, titleLp);

        TextView subtitleTv = new TextView(context);
        subtitleTv.setText(Translator.get(Keys.WelcomeSetupSubtitle));
        subtitleTv.setTextColor(palette.textSecondary);
        subtitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.2f);
        subtitleTv.setLineSpacing(dp(2f), 1.0f);
        subtitleTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.leftMargin = dp(8);
        subLp.rightMargin = dp(8);
        subLp.bottomMargin = dp(18);
        contentWrap.addView(subtitleTv, subLp);

        // Section 1: Setup Profile (Keep Current on reopen / Fresh Start / Expandable Recommended)
        contentWrap.addView(buildSectionLabel(Translator.get(Keys.WelcomeSetupHeader), 0));

        if (openedFromCredits) {
            this.keepCurrentCheckbox = new CircleCheckboxView(
                    context, palette, setupModel.getMode() == WelcomeSetupPreset.SetupMode.KEEP_CURRENT);
            this.keepCurrentCard = buildSimpleSetupCard(
                    Color.rgb(100, 116, 139),
                    createCustomBadgeDrawable(palette, Color.rgb(100, 116, 139), dp(10),
                            createShieldCheckIcon(palette.usesSolidBadges ? ContrastGuard.bestOnColor(Color.rgb(100, 116, 139)) : Color.rgb(100, 116, 139))),
                    Translator.get(Keys.WelcomeSetupKeepCurrent),
                    Translator.get(Keys.WelcomeSetupKeepCurrentDesc),
                    this.keepCurrentCheckbox,
                    () -> onSetupModeSelected(WelcomeSetupPreset.SetupMode.KEEP_CURRENT));
            LinearLayout.LayoutParams keepLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            keepLp.bottomMargin = dp(10);
            contentWrap.addView(this.keepCurrentCard, keepLp);
        }

        int freshColor = Color.rgb(42, 196, 155);
        this.freshCheckbox = new CircleCheckboxView(
                context, palette, setupModel.getMode() == WelcomeSetupPreset.SetupMode.FRESH);
        String freshDescKey = openedFromCredits ? Keys.WelcomeSetupFreshResetDesc : Keys.WelcomeSetupFreshDesc;
        this.freshCard = buildSimpleSetupCard(
                freshColor,
                UiDesign.badgeDrawable(palette, freshColor, dp(10), UiVectorIcons.ICON_UI, ContrastGuard.bestOnColor(freshColor)),
                Translator.get(Keys.WelcomeSetupFresh),
                Translator.get(freshDescKey),
                this.freshCheckbox,
                () -> onSetupModeSelected(WelcomeSetupPreset.SetupMode.FRESH));
        LinearLayout.LayoutParams freshLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        freshLp.bottomMargin = dp(10);
        contentWrap.addView(this.freshCard, freshLp);

        this.recommendedCard = buildRecommendedSetupCard();
        contentWrap.addView(this.recommendedCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Section 2: Expandable Telegram Community card
        contentWrap.addView(buildSectionLabel(Translator.get(Keys.CreditsTelegramCommunity), dp(18)));
        this.communityCard = buildCommunityCard();
        contentWrap.addView(this.communityCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll.addView(contentWrap, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        page.addView(createHorizontalDivider(palette));

        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(dp(20), dp(14), dp(20), navBarHeight + dp(14));

        this.finishBtn = buildPrimaryButton(resolveFinishLabel(), this::onFinishClicked);
        dock.addView(this.finishBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView backStepBtn = buildSecondaryButton(Translator.get(Keys.CommonBack), () -> showStep(STEP_NOTICES));
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        backLp.topMargin = dp(6);
        dock.addView(backStepBtn, backLp);

        page.addView(dock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return page;
    }

    private LinearLayout buildSimpleSetupCard(
            int badgeAccent,
            Drawable badgeDrawable,
            String title,
            String desc,
            CircleCheckboxView checkbox,
            Runnable onClick) {
        float cardR = dp(palette.usesFloatingChrome ? 16f : 14f);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(createSelectableCardBackground(cardR, false));
        card.setForeground(UiDesign.createPillRippleOverlay(palette.ripple, cardR));
        card.setClipToOutline(true);
        card.setOnClickListener(v -> {
            if (destroyed || unlocked || joining) return;
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        ImageView badgeIv = new ImageView(context);
        badgeIv.setImageDrawable(badgeDrawable);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(36), dp(36));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(context);
        titleTv.setText(title);
        titleTv.setTextColor(palette.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView descTv = new TextView(context);
        descTv.setText(desc);
        descTv.setTextColor(palette.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        descTv.setLineSpacing(dp(1.8f), 1.0f);
        descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(2);
        textCol.addView(descTv, descLp);

        LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.leftMargin = dp(12);
        textLp.rightMargin = dp(12);
        if (rtl) {
            card.addView(checkbox, checkLp);
            card.addView(textCol, textLp);
            card.addView(badgeIv, badgeLp);
        } else {
            card.addView(badgeIv, badgeLp);
            card.addView(textCol, textLp);
            card.addView(checkbox, checkLp);
        }
        return card;
    }

    private LinearLayout buildRecommendedSetupCard() {
        float cardR = dp(palette.usesFloatingChrome ? 16f : 14f);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(createSelectableCardBackground(cardR, false));
        card.setClipToOutline(true);

        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout expandZone = new LinearLayout(context);
        expandZone.setOrientation(LinearLayout.HORIZONTAL);
        expandZone.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        expandZone.setGravity(Gravity.CENTER_VERTICAL);
        expandZone.setPadding(
                dp(rtl ? 10 : 14),
                dp(12),
                dp(rtl ? 14 : 10),
                dp(12));
        expandZone.setBackground(UiDesign.createRowRipple(palette.ripple));
        expandZone.setOnClickListener(v -> onRecommendedHeaderToggled());

        ImageView recBadge = new ImageView(context);
        recBadge.setImageDrawable(UiDesign.badgeDrawable(
                palette, palette.accentBlue, dp(10), UiVectorIcons.ICON_SPARKLES, palette.tokens.onAccentText));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(36), dp(36));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        titleRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(context);
        titleTv.setText(Translator.get(Keys.WelcomeSetupRecommended));
        titleTv.setTextColor(palette.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        this.recommendedCountPill = UiDesign.createCompactExpandableCountPill(
                context, palette, "0/" + setupModel.size(), rtl);
        LinearLayout.LayoutParams titleTvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            pillLp.rightMargin = dp(6);
            titleRow.addView(this.recommendedCountPill.root, pillLp);
            titleRow.addView(titleTv, titleTvLp);
        } else {
            pillLp.leftMargin = dp(6);
            titleRow.addView(titleTv, titleTvLp);
            titleRow.addView(this.recommendedCountPill.root, pillLp);
        }
        LinearLayout.LayoutParams titleRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleRowLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(titleRow, titleRowLp);

        TextView descTv = new TextView(context);
        descTv.setText(Translator.get(Keys.WelcomeSetupRecommendedDesc));
        descTv.setTextColor(palette.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        descTv.setLineSpacing(dp(1.8f), 1.0f);
        descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(2);
        textCol.addView(descTv, descLp);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            badgeLp.leftMargin = dp(12);
            expandZone.addView(textCol, textLp);
            expandZone.addView(recBadge, badgeLp);
        } else {
            badgeLp.rightMargin = dp(12);
            expandZone.addView(recBadge, badgeLp);
            expandZone.addView(textCol, textLp);
        }

        View vDiv = new View(context);
        vDiv.setBackgroundColor(palette.divider);
        LinearLayout.LayoutParams vDivLp = new LinearLayout.LayoutParams(Math.max(1, dp(0.7f)), dp(26));

        this.recommendedMasterCheckbox = new CircleCheckboxView(
                context, palette, setupModel.getMode() == WelcomeSetupPreset.SetupMode.RECOMMENDED);
        FrameLayout selectHitZone = new FrameLayout(context);
        selectHitZone.setMinimumWidth(dp(48));
        selectHitZone.setMinimumHeight(dp(48));
        selectHitZone.setForeground(UiDesign.createPillRippleOverlay(palette.ripple, dp(12)));
        selectHitZone.addView(this.recommendedMasterCheckbox,
                new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        selectHitZone.setOnClickListener(v -> {
            if (destroyed || unlocked || joining) return;
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onSetupModeSelected(WelcomeSetupPreset.SetupMode.RECOMMENDED);
        });

        LinearLayout.LayoutParams expandLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams hitLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        hitLp.leftMargin = dp(4);
        hitLp.rightMargin = dp(4);
        if (rtl) {
            headerRow.addView(selectHitZone, hitLp);
            headerRow.addView(vDiv, vDivLp);
            headerRow.addView(expandZone, expandLp);
        } else {
            headerRow.addView(expandZone, expandLp);
            headerRow.addView(vDiv, vDivLp);
            headerRow.addView(selectHitZone, hitLp);
        }
        card.addView(headerRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        this.recommendedChildrenContainer = new LinearLayout(context);
        this.recommendedChildrenContainer.setOrientation(LinearLayout.VERTICAL);
        this.recommendedChildrenContainer.setVisibility(View.GONE);
        this.recommendedCountPill.chevron.setRotation(0f);

        card.addView(this.recommendedChildrenContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void ensureRecommendedChildrenBuilt() {
        if (this.recommendedChildRows != null) return;
        List<WelcomeSetupPreset.PresetOption> options = setupModel.getOptions();
        this.recommendedChildRows = new LinearLayout[options.size()];
        this.recommendedChildCheckboxes = new CircleCheckboxView[options.size()];
        String lastCategory = null;
        for (int i = 0; i < options.size(); i++) {
            final int idx = i;
            final WelcomeSetupPreset.PresetOption opt = options.get(i);
            final boolean isNative = setupModel.isNativeProvided(opt.key);
            if (!opt.categoryKey.equals(lastCategory)) {
                this.recommendedChildrenContainer.addView(createHorizontalDivider(palette));
                TextView catHeader = new TextView(context);
                catHeader.setText(Translator.get(opt.categoryKey));
                catHeader.setTextColor(palette.tokens.accentText);
                catHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                catHeader.setTypeface(mediumTf);
                catHeader.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                catHeader.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                catHeader.setPadding(
                        dp(rtl ? 14 : 18),
                        dp(9),
                        dp(rtl ? 18 : 14),
                        dp(4));
                this.recommendedChildrenContainer.addView(catHeader, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                lastCategory = opt.categoryKey;
            } else {
                this.recommendedChildrenContainer.addView(createInsetDivider(palette, 18));
            }

            LinearLayout childRow = new LinearLayout(context);
            childRow.setOrientation(LinearLayout.HORIZONTAL);
            childRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            childRow.setGravity(Gravity.CENTER_VERTICAL);
            childRow.setMinimumHeight(dp(48));
            childRow.setPadding(
                    dp(rtl ? 14 : 18),
                    dp(8),
                    dp(rtl ? 18 : 14),
                    dp(8));
            childRow.setBackground(UiDesign.createRowRipple(palette.ripple));

            LinearLayout cTextCol = new LinearLayout(context);
            cTextCol.setOrientation(LinearLayout.VERTICAL);
            cTextCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

            LinearLayout cTitleLine = new LinearLayout(context);
            cTitleLine.setOrientation(LinearLayout.HORIZONTAL);
            cTitleLine.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            cTitleLine.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

            TextView cTitle = new TextView(context);
            cTitle.setText(Translator.get(opt.titleKey));
            cTitle.setTextColor(palette.textPrimary);
            cTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            cTitle.setTypeface(mediumTf);
            cTitle.setSingleLine(true);
            cTitle.setEllipsize(TextUtils.TruncateAt.END);
            cTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            cTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

            TextView valueBadge = null;
            if (opt.valueLabelKey != null) {
                valueBadge = new TextView(context);
                valueBadge.setText(Translator.get(opt.valueLabelKey));
                valueBadge.setTextColor(palette.tokens.accentText);
                valueBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                valueBadge.setTypeface(mediumTf);
                valueBadge.setSingleLine(true);
                valueBadge.setPadding(dp(6), dp(1.5f), dp(6), dp(1.5f));
                GradientDrawable vbBg = new GradientDrawable();
                vbBg.setCornerRadius(dp(6));
                vbBg.setColor(palette.accentSoft);
                valueBadge.setBackground(vbBg);
            }
            LinearLayout.LayoutParams cTitleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                if (valueBadge != null) {
                    LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    vbLp.rightMargin = dp(6);
                    cTitleLine.addView(valueBadge, vbLp);
                }
                cTitleLine.addView(cTitle, cTitleLp);
            } else {
                cTitleLine.addView(cTitle, cTitleLp);
                if (valueBadge != null) {
                    LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    vbLp.leftMargin = dp(6);
                    cTitleLine.addView(valueBadge, vbLp);
                }
            }
            LinearLayout.LayoutParams cTitleLineLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cTitleLineLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
            cTextCol.addView(cTitleLine, cTitleLineLp);

            if (isNative) {
                TextView nativeTv = new TextView(context);
                nativeTv.setText(Translator.get(Keys.WelcomeSetupNativeActive));
                nativeTv.setTextColor(palette.nativeChipOnText);
                nativeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f);
                nativeTv.setTypeface(mediumTf);
                nativeTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                nativeTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                nLp.topMargin = dp(1);
                cTextCol.addView(nativeTv, nLp);
            } else if (opt.descKey != null) {
                TextView cDesc = new TextView(context);
                cDesc.setText(Translator.get(opt.descKey));
                cDesc.setTextColor(palette.textSecondary);
                cDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.6f);
                cDesc.setLineSpacing(dp(1.2f), 1.0f);
                cDesc.setMaxLines(2);
                cDesc.setEllipsize(TextUtils.TruncateAt.END);
                cDesc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                cDesc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dLp.topMargin = dp(1.5f);
                cTextCol.addView(cDesc, dLp);
            }

            CircleCheckboxView cCheck = new CircleCheckboxView(
                    context, palette, isNative || setupModel.isOptionChecked(opt.key));
            LinearLayout.LayoutParams cCheckLp = new LinearLayout.LayoutParams(dp(20), dp(20));
            LinearLayout.LayoutParams cTextLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                cCheckLp.rightMargin = dp(10);
                childRow.addView(cCheck, cCheckLp);
                childRow.addView(cTextCol, cTextLp);
            } else {
                cTextLp.rightMargin = dp(10);
                childRow.addView(cTextCol, cTextLp);
                childRow.addView(cCheck, cCheckLp);
            }

            if (isNative) {
                childRow.setClickable(false);
                childRow.setEnabled(false);
            } else {
                childRow.setOnClickListener(v -> {
                    if (destroyed || unlocked || joining) return;
                    if (!setupModel.toggleOption(opt.key)) return;
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    syncSetupUi(true);
                });
            }
            recommendedChildRows[idx] = childRow;
            recommendedChildCheckboxes[idx] = cCheck;
            this.recommendedChildrenContainer.addView(childRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private LinearLayout buildCommunityCard() {
        float optInRadius = dp(palette.usesFloatingChrome ? 16f : 14f);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(cardPalette, optInRadius));
        card.setClipToOutline(true);

        LinearLayout communityHeaderRow = new LinearLayout(context);
        communityHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        communityHeaderRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        communityHeaderRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout expandZone = new LinearLayout(context);
        expandZone.setOrientation(LinearLayout.HORIZONTAL);
        expandZone.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        expandZone.setGravity(Gravity.CENTER_VERTICAL);
        expandZone.setPadding(
                dp(rtl ? 10 : 14),
                dp(11),
                dp(rtl ? 14 : 10),
                dp(11));
        expandZone.setBackground(UiDesign.createRowRipple(palette.ripple));
        expandZone.setOnClickListener(v -> onCommunityHeaderToggled());

        ImageView tgBadge = new ImageView(context);
        tgBadge.setImageDrawable(UiDesign.badgeDrawable(
                palette, palette.accentBlue, dp(10), UiVectorIcons.ICON_TELEGRAM, palette.tokens.onAccentText));
        LinearLayout.LayoutParams tgBadgeLp = new LinearLayout.LayoutParams(dp(36), dp(36));

        LinearLayout optTextCol = new LinearLayout(context);
        optTextCol.setOrientation(LinearLayout.VERTICAL);
        optTextCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout optTitleRow = new LinearLayout(context);
        optTitleRow.setOrientation(LinearLayout.HORIZONTAL);
        optTitleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        optTitleRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        TextView optTitleTv = new TextView(context);
        optTitleTv.setText(Translator.get(Keys.WelcomeJoinCommunity));
        optTitleTv.setTextColor(palette.textPrimary);
        optTitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.3f);
        optTitleTv.setTypeface(mediumTf);
        optTitleTv.setSingleLine(true);
        optTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        optTitleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        optTitleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        this.communityCountPill = UiDesign.createCompactExpandableCountPill(
                context, palette, "0/" + selectionModel.size(), rtl);
        LinearLayout.LayoutParams titleTvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams countPillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            countPillLp.rightMargin = dp(6);
            optTitleRow.addView(this.communityCountPill.root, countPillLp);
            optTitleRow.addView(optTitleTv, titleTvLp);
        } else {
            countPillLp.leftMargin = dp(6);
            optTitleRow.addView(optTitleTv, titleTvLp);
            optTitleRow.addView(this.communityCountPill.root, countPillLp);
        }
        LinearLayout.LayoutParams titleRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleRowLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
        optTextCol.addView(optTitleRow, titleRowLp);

        this.joinDescTv = new TextView(context);
        this.joinDescTv.setTextColor(palette.textSecondary);
        this.joinDescTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        this.joinDescTv.setLineSpacing(dp(1.5f), 1.0f);
        this.joinDescTv.setMaxLines(2);
        this.joinDescTv.setEllipsize(TextUtils.TruncateAt.END);
        this.joinDescTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        this.joinDescTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(2);
        optTextCol.addView(this.joinDescTv, descLp);

        LinearLayout.LayoutParams optTextLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            tgBadgeLp.leftMargin = dp(12);
            expandZone.addView(optTextCol, optTextLp);
            expandZone.addView(tgBadge, tgBadgeLp);
        } else {
            tgBadgeLp.rightMargin = dp(12);
            expandZone.addView(tgBadge, tgBadgeLp);
            expandZone.addView(optTextCol, optTextLp);
        }

        View headerVDiv = new View(context);
        headerVDiv.setBackgroundColor(palette.divider);
        LinearLayout.LayoutParams vDivLp = new LinearLayout.LayoutParams(Math.max(1, dp(0.7f)), dp(26));

        this.joinCheckbox = new CircleCheckboxView(context, palette, selectionModel.isMasterChecked());
        this.masterCheckHitZone = new FrameLayout(context);
        this.masterCheckHitZone.setMinimumWidth(dp(48));
        this.masterCheckHitZone.setMinimumHeight(dp(48));
        this.masterCheckHitZone.setForeground(UiDesign.createPillRippleOverlay(palette.ripple, dp(12)));
        this.masterCheckHitZone.addView(this.joinCheckbox, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        this.masterCheckHitZone.setOnClickListener(v -> onMasterCheckToggled());

        LinearLayout.LayoutParams expandZoneLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams masterZoneLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        masterZoneLp.leftMargin = dp(4);
        masterZoneLp.rightMargin = dp(4);
        if (rtl) {
            communityHeaderRow.addView(this.masterCheckHitZone, masterZoneLp);
            communityHeaderRow.addView(headerVDiv, vDivLp);
            communityHeaderRow.addView(expandZone, expandZoneLp);
        } else {
            communityHeaderRow.addView(expandZone, expandZoneLp);
            communityHeaderRow.addView(headerVDiv, vDivLp);
            communityHeaderRow.addView(this.masterCheckHitZone, masterZoneLp);
        }
        card.addView(communityHeaderRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        this.communityChildrenContainer = new LinearLayout(context);
        this.communityChildrenContainer.setOrientation(LinearLayout.VERTICAL);
        this.communityChildrenContainer.setVisibility(View.GONE);
        this.communityCountPill.chevron.setRotation(0f);

        int count = selectionModel.size();
        this.childRows = new LinearLayout[count];
        this.childDescViews = new TextView[count];
        this.childCheckboxes = new CircleCheckboxView[count];
        for (int i = 0; i < count; i++) {
            final int idx = i;
            final CommunityTarget target = selectionModel.get(i);
            this.communityChildrenContainer.addView(createInsetDivider(palette));

            LinearLayout childRow = new LinearLayout(context);
            childRow.setOrientation(LinearLayout.HORIZONTAL);
            childRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            childRow.setGravity(Gravity.CENTER_VERTICAL);
            childRow.setMinimumHeight(dp(48));
            childRow.setPadding(
                    dp(rtl ? 14 : 22),
                    dp(9),
                    dp(rtl ? 22 : 14),
                    dp(9));
            childRow.setBackground(UiDesign.createRowRipple(palette.ripple));

            ImageView cBadge = new ImageView(context);
            cBadge.setImageDrawable(UiDesign.badgeDrawable(
                    palette, target.accentColor, dp(8), target.iconType, ContrastGuard.bestOnColor(target.accentColor)));
            LinearLayout.LayoutParams cBadgeLp = new LinearLayout.LayoutParams(dp(28), dp(28));

            LinearLayout cTextCol = new LinearLayout(context);
            cTextCol.setOrientation(LinearLayout.VERTICAL);
            cTextCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

            TextView cTitle = new TextView(context);
            cTitle.setText(Translator.get(target.nameKey));
            cTitle.setTextColor(palette.textPrimary);
            cTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.6f);
            cTitle.setTypeface(mediumTf);
            cTitle.setSingleLine(true);
            cTitle.setEllipsize(TextUtils.TruncateAt.END);
            cTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            cTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            cTextCol.addView(cTitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView cDesc = new TextView(context);
            cDesc.setTextColor(palette.textSecondary);
            cDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            cDesc.setLineSpacing(dp(1.2f), 1.0f);
            cDesc.setMaxLines(2);
            cDesc.setEllipsize(TextUtils.TruncateAt.END);
            cDesc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            cDesc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams cDescLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cDescLp.topMargin = dp(1);
            cTextCol.addView(cDesc, cDescLp);

            CircleCheckboxView cCheck = new CircleCheckboxView(context, palette, target.selected);
            LinearLayout.LayoutParams cCheckLp = new LinearLayout.LayoutParams(dp(20), dp(20));

            LinearLayout.LayoutParams cTextLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cTextLp.leftMargin = dp(10);
            cTextLp.rightMargin = dp(10);
            if (rtl) {
                childRow.addView(cCheck, cCheckLp);
                childRow.addView(cTextCol, cTextLp);
                childRow.addView(cBadge, cBadgeLp);
            } else {
                childRow.addView(cBadge, cBadgeLp);
                childRow.addView(cTextCol, cTextLp);
                childRow.addView(cCheck, cCheckLp);
            }

            childRow.setOnClickListener(v -> onCommunityEntryToggled(idx));
            childRows[idx] = childRow;
            childDescViews[idx] = cDesc;
            childCheckboxes[idx] = cCheck;
            this.communityChildrenContainer.addView(childRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        card.addView(this.communityChildrenContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private TextView buildSectionLabel(String text, int topMarginPx) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(palette.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        tv.setPadding(dp(6), 0, dp(6), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMarginPx;
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView buildPrimaryButton(String text, Runnable onClick) {
        float primaryRadius = dp(palette.usesFloatingChrome ? 16f : 12f);
        int onAccent = palette.tokens.onAccentText;
        TextView btn = new TextView(context);
        btn.setText(text);
        btn.setTextColor(onAccent);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setPadding(dp(16), 0, dp(16), 0);
        btn.setBackground(UiDesign.createPrimaryButtonDrawable(palette, primaryRadius));
        btn.setForeground(UiDesign.createPillRippleOverlay(ContrastGuard.withAlpha(onAccent, 46), primaryRadius));
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    private TextView buildSecondaryButton(String text, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(text);
        btn.setTextColor(palette.textSecondary);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setBackground(UiDesign.createPillRippleOverlay(palette.ripple, dp(12)));
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> onClick.run());
        return btn;
    }

    private Drawable createSelectableCardBackground(float radiusPx, boolean selected) {
        Drawable base = UiDesign.createCardDrawable(cardPalette, radiusPx);
        if (!selected) {
            return base;
        }
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(Color.TRANSPARENT);
        ring.setCornerRadius(radiusPx);
        ring.setStroke(Math.max(2, dp(1.6f)), palette.accentBlue);
        return new LayerDrawable(new Drawable[]{base, ring});
    }

    private void onTopBarBackClicked() {
        if (destroyed || unlocked) return;
        if (currentStep == STEP_SETUP) {
            showStep(STEP_NOTICES);
            return;
        }
        if (callbacks != null) {
            callbacks.onCloseRequested();
        }
    }

    private void showStep(int targetStep) {
        if (destroyed || unlocked || targetStep == currentStep) return;
        final boolean forward = targetStep > currentStep;
        final View outgoing = currentStep == STEP_NOTICES ? step1Page : step2Page;
        final View incoming = targetStep == STEP_NOTICES ? step1Page : step2Page;
        currentStep = targetStep;
        updateStepIndicator();

        float slide = dp(28);
        float outDx = (forward ? -slide : slide) * (rtl ? -1f : 1f);
        float inStartDx = (forward ? slide : -slide) * (rtl ? -1f : 1f);

        outgoing.animate().cancel();
        incoming.animate().cancel();

        incoming.setVisibility(View.VISIBLE);
        incoming.setAlpha(0f);
        incoming.setTranslationX(inStartDx);

        outgoing.animate()
                .alpha(0f)
                .translationX(outDx)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator(1.8f))
                .withEndAction(() -> {
                    if (!destroyed && outgoing != (currentStep == STEP_NOTICES ? step1Page : step2Page)) {
                        outgoing.setVisibility(View.GONE);
                        outgoing.setTranslationX(0f);
                        outgoing.setAlpha(1f);
                    }
                })
                .start();

        incoming.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();
    }

    private void updateStepIndicator() {
        boolean onFirst = currentStep == STEP_NOTICES;
        applyDotStyle(stepDot1, onFirst);
        applyDotStyle(stepDot2, !onFirst);
    }

    private void applyDotStyle(View dot, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        bg.setColor(active ? palette.accentBlue : ContrastGuard.withAlpha(palette.textMuted, 110));
        dot.setBackground(bg);
        ViewGroup.LayoutParams lp = dot.getLayoutParams();
        if (lp != null) {
            int targetW = dp(active ? 22 : 6);
            if (lp.width != targetW) {
                lp.width = targetW;
                dot.setLayoutParams(lp);
            }
        }
    }

    private void onSetupModeSelected(WelcomeSetupPreset.SetupMode targetMode) {
        if (!setupModel.selectMode(targetMode)) return;
        syncSetupUi(true);
    }

    private void onRecommendedHeaderToggled() {
        if (destroyed) return;
        recommendedExpanded = !recommendedExpanded;
        if (recommendedExpanded) {
            ensureRecommendedChildrenBuilt();
            syncSetupUi(false);
        }
        recommendedCard.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        recommendedChildrenContainer.setVisibility(recommendedExpanded ? View.VISIBLE : View.GONE);
        recommendedCountPill.chevron.animate()
                .rotation(recommendedExpanded ? 180f : 0f)
                .setDuration(180)
                .start();
    }

    private void syncSetupUi(boolean animateCheckbox) {
        float cardR = dp(palette.usesFloatingChrome ? 16f : 14f);
        WelcomeSetupPreset.SetupMode mode = setupModel.getMode();
        boolean keepOn = mode == WelcomeSetupPreset.SetupMode.KEEP_CURRENT;
        boolean freshOn = mode == WelcomeSetupPreset.SetupMode.FRESH;
        boolean recOn = mode == WelcomeSetupPreset.SetupMode.RECOMMENDED;

        if (keepCurrentCard != null && keepCurrentCheckbox != null) {
            keepCurrentCard.setBackground(createSelectableCardBackground(cardR, keepOn));
            keepCurrentCheckbox.setFillColor(palette.accentBlue);
            keepCurrentCheckbox.setChecked(keepOn, animateCheckbox);
        }
        freshCard.setBackground(createSelectableCardBackground(cardR, freshOn));
        freshCheckbox.setFillColor(palette.accentBlue);
        freshCheckbox.setChecked(freshOn, animateCheckbox);

        recommendedCard.setBackground(createSelectableCardBackground(cardR, recOn));
        recommendedMasterCheckbox.setFillColor(palette.accentBlue);
        recommendedMasterCheckbox.setChecked(recOn, animateCheckbox);

        int countSelected = recOn ? setupModel.selectedCount() : 0;
        int selectableTotal = setupModel.selectableCount();
        recommendedCountPill.label.setText(countSelected + "/" + selectableTotal);

        if (recommendedChildRows != null && recommendedChildCheckboxes != null) {
            List<WelcomeSetupPreset.PresetOption> options = setupModel.getOptions();
            for (int i = 0; i < options.size(); i++) {
                WelcomeSetupPreset.PresetOption opt = options.get(i);
                boolean isNative = setupModel.isNativeProvided(opt.key);
                CircleCheckboxView cb = recommendedChildCheckboxes[i];
                if (isNative) {
                    cb.setFillColor(palette.nativeChipOnText);
                    cb.setChecked(true, animateCheckbox);
                    recommendedChildRows[i].setAlpha(0.85f);
                } else {
                    cb.setFillColor(palette.accentBlue);
                    cb.setChecked(setupModel.isOptionChecked(opt.key), animateCheckbox);
                    recommendedChildRows[i].setAlpha(recOn ? 1f : 0.65f);
                }
            }
        }

        if (finishBtn != null) {
            if (joining) {
                finishBtn.setText(Translator.get(Keys.WelcomeJoining));
                finishBtn.setEnabled(false);
                finishBtn.setAlpha(0.72f);
            } else {
                finishBtn.setText(resolveFinishLabel());
                finishBtn.setEnabled(true);
                finishBtn.setAlpha(1f);
            }
        }
    }

    private String resolveFinishLabel() {
        if (!openedFromCredits) {
            return Translator.get(Keys.WelcomeSetupFinish);
        }
        if (setupModel.getMode() == WelcomeSetupPreset.SetupMode.KEEP_CURRENT) {
            return Translator.get(Keys.WelcomeSetupDone);
        }
        return Translator.get(Keys.WelcomeSetupApply);
    }

    public View getView() {
        return root;
    }

    public boolean isActive() {
        return !unlocked && !destroyed && root.getParent() != null;
    }

    public boolean isOnSecondStep() {
        return currentStep == STEP_SETUP;
    }

    public boolean handleBackPress(boolean invoked) {
        if (!isActive() || currentStep != STEP_SETUP) {
            return false;
        }
        if (invoked) {
            showStep(STEP_NOTICES);
        }
        return true;
    }

    public void updateStatusBarInset(int statusTop) {
        int clampedTop = Math.max(0, statusTop);
        if (topBar != null) {
            final int targetTopPad = clampedTop + topBarExtraPx;
            if (topBar.getPaddingTop() != targetTopPad) {
                Runnable applyTop = () -> {
                    if (!destroyed && topBar.getPaddingTop() != targetTopPad) {
                        topBar.setPadding(dp(14), targetTopPad, dp(14), dp(4));
                    }
                };
                if (topBar.isInLayout() || root.isInLayout()) {
                    topBar.post(applyTop);
                } else {
                    applyTop.run();
                }
            }
        }
        if (headerDecor != null && headerDecor.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            final int targetTopMargin = Math.max(0, clampedTop - dp(2));
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) headerDecor.getLayoutParams();
            if (lp.topMargin != targetTopMargin) {
                Runnable applyDecor = () -> {
                    if (destroyed || headerDecor == null
                            || !(headerDecor.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
                        return;
                    }
                    FrameLayout.LayoutParams cur = (FrameLayout.LayoutParams) headerDecor.getLayoutParams();
                    if (cur.topMargin != targetTopMargin) {
                        cur.topMargin = targetTopMargin;
                        headerDecor.setLayoutParams(cur);
                    }
                };
                if (headerDecor.isInLayout() || root.isInLayout()) {
                    headerDecor.post(applyDecor);
                } else {
                    applyDecor.run();
                }
            }
        }
    }

    public void updateNavBarInset(int navBottom) {
        int padBottom = navBottom + dp(14);
        if (step1BottomDock != null) {
            step1BottomDock.setPadding(dp(20), dp(14), dp(20), padBottom);
        }
        if (step2BottomDock != null) {
            step2BottomDock.setPadding(dp(20), dp(14), dp(20), padBottom);
        }
    }

    public void destroy() {
        destroyed = true;
        root.animate().cancel();
        step1Page.animate().cancel();
        step2Page.animate().cancel();
        if (keepCurrentCheckbox != null) keepCurrentCheckbox.cancelAnimation();
        if (freshCheckbox != null) freshCheckbox.cancelAnimation();
        if (recommendedMasterCheckbox != null) recommendedMasterCheckbox.cancelAnimation();
        if (recommendedChildCheckboxes != null) {
            for (CircleCheckboxView cb : recommendedChildCheckboxes) {
                if (cb != null) cb.cancelAnimation();
            }
        }
        if (joinCheckbox != null) joinCheckbox.cancelAnimation();
        if (childCheckboxes != null) {
            for (CircleCheckboxView cb : childCheckboxes) {
                if (cb != null) cb.cancelAnimation();
            }
        }
        cancelActiveHandles();
    }

    private LinearLayout buildAtmosphereGreetingPill(UiDesign.Palette p, AtmospherePack pack) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(11), dp(4.5f), dp(12), dp(4.5f));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(999));
        int rawTint = p.light ? pack.accentLight : pack.accentDark;
        int pillBg = ContrastGuard.withAlpha(rawTint, p.light ? 26 : 42);
        int effectiveBg = ContrastGuard.compositeOver(pillBg, p.baseBg);
        int tintText = ContrastGuard.ensureContrast(rawTint, effectiveBg, ContrastGuard.MIN_TEXT_CONTRAST);
        bg.setColor(pillBg);
        bg.setStroke(Math.max(1, dp(0.8f)), ContrastGuard.withAlpha(rawTint, p.light ? 64 : 92));
        pill.setBackground(bg);

        ImageView iconIv = new ImageView(context);
        iconIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(pack, tintText));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(14), dp(14));

        String greetText = !pack.greetingKey.isEmpty()
                ? Translator.get(pack.greetingKey)
                : Translator.get(pack.titleKey);
        TextView tv = new TextView(context);
        tv.setText(greetText);
        tv.setTextColor(tintText);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);

        if (rtl) {
            iconLp.leftMargin = dp(6);
            pill.addView(tv);
            pill.addView(iconIv, iconLp);
        } else {
            iconLp.rightMargin = dp(6);
            pill.addView(iconIv, iconLp);
            pill.addView(tv);
        }
        return pill;
    }

    private LinearLayout buildNoticeRow(Drawable badgeDrawable, String title, String description) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.TOP);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));

        ImageView badgeIv = new ImageView(context);
        badgeIv.setImageDrawable(badgeDrawable);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        badgeLp.topMargin = dp(2);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView rowTitleTv = new TextView(context);
        rowTitleTv.setText(title);
        rowTitleTv.setTextColor(palette.textPrimary);
        rowTitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        rowTitleTv.setTypeface(mediumTf);
        rowTitleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        rowTitleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(rowTitleTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView rowDescTv = new TextView(context);
        rowDescTv.setText(description);
        rowDescTv.setTextColor(palette.textSecondary);
        rowDescTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        rowDescTv.setLineSpacing(dp(2.5f), 1.0f);
        rowDescTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        rowDescTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(2);
        textCol.addView(rowDescTv, descLp);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            badgeLp.leftMargin = dp(12);
            row.addView(textCol, textLp);
            row.addView(badgeIv, badgeLp);
        } else {
            badgeLp.rightMargin = dp(12);
            row.addView(badgeIv, badgeLp);
            row.addView(textCol, textLp);
        }
        return row;
    }

    private View createHorizontalDivider(UiDesign.Palette p) {
        View div = new View(context);
        div.setBackgroundColor(p.divider);
        div.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.7f))));
        return div;
    }

    private View createInsetDivider(UiDesign.Palette p) {
        return createInsetDivider(p, 60);
    }

    private View createInsetDivider(UiDesign.Palette p, int startDp) {
        View div = new View(context);
        div.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.7f)));
        if (rtl) {
            lp.leftMargin = dp(14);
            lp.rightMargin = dp(startDp);
        } else {
            lp.leftMargin = dp(startDp);
            lp.rightMargin = dp(14);
        }
        div.setLayoutParams(lp);
        return div;
    }

    private void startSilentMembershipCheck() {
        boolean updated = false;
        for (int i = 0; i < selectionModel.size(); i++) {
            final CommunityTarget target = selectionModel.get(i);
            TelegramChannelClient.ChannelInfo local = TelegramChannelClient.getLocalChannel(target.username);
            if (local != null) {
                if (selectionModel.markPeerInfo(target.username, local)) {
                    updated = true;
                }
                continue;
            }
            if (unlocked || destroyed) continue;
            final TelegramChannelClient.Handle[] holder = new TelegramChannelClient.Handle[1];
            TelegramChannelClient.Handle handle = TelegramChannelClient.resolveChannel(target.username, true, info -> {
                if (holder[0] != null) {
                    activeHandles.remove(holder[0]);
                }
                if (unlocked || destroyed) return;
                if (selectionModel.markPeerInfo(target.username, info)) {
                    syncCommunityUi(true);
                }
            });
            if (handle != null) {
                holder[0] = handle;
                activeHandles.add(handle);
            }
        }
        if (updated) {
            syncCommunityUi(false);
        }
    }

    private void onCommunityHeaderToggled() {
        if (destroyed) return;
        communityExpanded = !communityExpanded;
        communityCard.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        communityChildrenContainer.setVisibility(communityExpanded ? View.VISIBLE : View.GONE);
        communityCountPill.chevron.animate()
                .rotation(communityExpanded ? 180f : 0f)
                .setDuration(180)
                .start();
    }

    private void onMasterCheckToggled() {
        if (destroyed) return;
        if (!selectionModel.toggleMaster(joining || unlocked)) return;
        masterCheckHitZone.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        syncCommunityUi(true);
    }

    private void onCommunityEntryToggled(int index) {
        if (destroyed) return;
        if (!selectionModel.toggleEntry(index, joining || unlocked)) return;
        childRows[index].performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        syncCommunityUi(true);
    }

    private void onFinishClicked() {
        if (unlocked || destroyed || joining) return;
        WelcomeSetupPreset.ApplyResult setupResult = WelcomeSetupPreset.apply(context, setupModel);
        List<CommunityTarget> pending = selectionModel.pendingJoinTargets();
        cancelActiveHandles();
        unlock(false, true);
        if (setupResult.changedCount > 0 && callbacks != null) {
            callbacks.onSetupApplied(setupResult);
        }
        if (!pending.isEmpty()) {
            joinPendingSequentially(pending, 0, false);
        }
    }

    private void joinPendingSequentially(List<CommunityTarget> pending, int index, boolean anyJoined) {
        if (destroyed) return;
        if (index >= pending.size()) {
            if (anyJoined && callbacks != null) {
                callbacks.onJoinedInBackground();
            }
            return;
        }
        CommunityTarget target = pending.get(index);
        final TelegramChannelClient.Handle[] holder = new TelegramChannelClient.Handle[1];
        TelegramChannelClient.Handle handle = TelegramChannelClient.joinChannel(
                target.username, target.knownPeer, outcome -> {
                    if (holder[0] != null) {
                        activeHandles.remove(holder[0]);
                    }
                    if (destroyed) return;
                    boolean joinedNow = anyJoined || shouldToastJoined(outcome);
                    joinPendingSequentially(pending, index + 1, joinedNow);
                });
        if (handle != null) {
            holder[0] = handle;
            activeHandles.add(handle);
        }
    }

    private void syncCommunityUi(boolean animateCheckbox) {
        int activeCount = selectionModel.activeCount();
        boolean allJoined = selectionModel.isAllAlreadyJoined();
        communityCountPill.label.setText(activeCount + "/" + selectionModel.size());

        if (allJoined) {
            joinDescTv.setText(Translator.get(Keys.WelcomeAlreadyJoinedAll));
            joinDescTv.setTextColor(palette.nativeChipOnText);
            joinDescTv.setTypeface(mediumTf);
            joinCheckbox.setFillColor(palette.nativeChipOnText);
            joinCheckbox.setChecked(true, animateCheckbox);
            masterCheckHitZone.setClickable(false);
            masterCheckHitZone.setEnabled(false);
            masterCheckHitZone.setForeground(null);
            masterCheckHitZone.setAlpha(1f);
        } else {
            String summary = selectionModel.pendingHandlesSummary();
            if (summary.isEmpty()) {
                joinDescTv.setText(Translator.get(Keys.WelcomeSelectCommunityHint));
            } else {
                joinDescTv.setText(Translator.get(Keys.WelcomeOptionalSelected, summary));
            }
            joinDescTv.setTextColor(palette.textSecondary);
            joinDescTv.setTypeface(Typeface.DEFAULT);
            joinCheckbox.setFillColor(palette.accentBlue);
            joinCheckbox.setChecked(selectionModel.isMasterChecked(), animateCheckbox);
            masterCheckHitZone.setClickable(!joining);
            masterCheckHitZone.setEnabled(!joining);
            masterCheckHitZone.setForeground(UiDesign.createPillRippleOverlay(palette.ripple, dp(12)));
            masterCheckHitZone.setAlpha(joining ? 0.72f : 1f);
        }

        for (int i = 0; i < selectionModel.size(); i++) {
            CommunityTarget target = selectionModel.get(i);
            if (target.alreadyMember) {
                childDescViews[i].setText("@" + target.username + " \u00b7 " + Translator.get(Keys.WelcomeChildJoined));
                childDescViews[i].setTextColor(palette.nativeChipOnText);
                childDescViews[i].setTypeface(mediumTf);
                childCheckboxes[i].setFillColor(palette.nativeChipOnText);
                childCheckboxes[i].setChecked(true, animateCheckbox);
                childRows[i].setClickable(false);
                childRows[i].setEnabled(false);
                childRows[i].setAlpha(1f);
            } else {
                childDescViews[i].setText("@" + target.username + " \u00b7 " + Translator.get(target.roleKey));
                childDescViews[i].setTextColor(palette.textSecondary);
                childDescViews[i].setTypeface(Typeface.DEFAULT);
                childCheckboxes[i].setFillColor(palette.accentBlue);
                childCheckboxes[i].setChecked(target.selected, animateCheckbox);
                childRows[i].setClickable(!joining);
                childRows[i].setEnabled(!joining);
                childRows[i].setAlpha(joining ? 0.72f : 1f);
            }
        }
    }

    private void unlock(boolean justJoined, boolean persistDismissed) {
        if (unlocked || destroyed) return;
        unlocked = true;
        if (persistDismissed) {
            ConfigPreferences.putBoolean(PREF_JOIN_DISMISSED, true);
            ConfigPreferences.putInt(PREF_WELCOME_VERSION, CURRENT_WELCOME_VERSION);
        }

        root.setClickable(false);
        root.setFocusable(false);
        root.animate().cancel();
        root.animate()
                .alpha(0f)
                .scaleX(1.03f)
                .scaleY(1.03f)
                .setDuration(220)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        ViewGroup parent = root.getParent() instanceof ViewGroup
                                ? (ViewGroup) root.getParent() : null;
                        if (parent != null) {
                            parent.removeView(root);
                        }
                    }
                })
                .start();

        if (callbacks != null) {
            callbacks.onUnlocked(justJoined);
        }
    }

    private void cancelActiveHandles() {
        List<TelegramChannelClient.Handle> snapshot = new ArrayList<>(activeHandles);
        activeHandles.clear();
        for (TelegramChannelClient.Handle h : snapshot) {
            try {
                h.cancel();
            } catch (Throwable ignored) {}
        }
    }

    private int dp(float v) {
        return AndroidHelpers.dp(context, v);
    }

    private static Drawable createCustomBadgeDrawable(
            UiDesign.Palette p, int bgColor, int cornerRadiusPx, Drawable iconDrawable) {
        final GradientDrawable bg;
        if (p != null && p.usesSolidBadges) {
            int r = Math.min(255, Math.round(Color.red(bgColor) + (255 - Color.red(bgColor)) * 0.22f));
            int g = Math.min(255, Math.round(Color.green(bgColor) + (255 - Color.green(bgColor)) * 0.22f));
            int b = Math.min(255, Math.round(Color.blue(bgColor) + (255 - Color.blue(bgColor)) * 0.22f));
            int topColor = Color.argb(Color.alpha(bgColor), r, g, b);
            bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{topColor, bgColor});
        } else {
            bg = new GradientDrawable();
            bg.setColor(Color.argb(28, Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor)));
        }
        bg.setCornerRadius(cornerRadiusPx);

        LayerDrawable layer = new LayerDrawable(new Drawable[]{bg, iconDrawable});
        int inset = Math.max(2, Math.round(cornerRadiusPx * 0.55f));
        layer.setLayerInset(1, inset, inset, inset, inset);
        return layer;
    }

    private static Drawable createShieldCheckIcon(int color) {
        return new Drawable() {
            private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                stroke.setStrokeJoin(Paint.Join.ROUND);
                stroke.setColor(color);
            }

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                if (b.width() <= 0 || b.height() <= 0) return;
                float sx = b.width() / 24f;
                float sy = b.height() / 24f;
                canvas.save();
                canvas.translate(b.left, b.top);
                canvas.scale(sx, sy);

                stroke.setStrokeWidth(2.0f);
                Path shield = new Path();
                shield.moveTo(12f, 3.2f);
                shield.lineTo(18.8f, 6.0f);
                shield.lineTo(18.8f, 11.4f);
                shield.cubicTo(18.8f, 15.8f, 15.8f, 19.2f, 12f, 20.8f);
                shield.cubicTo(8.2f, 19.2f, 5.2f, 15.8f, 5.2f, 11.4f);
                shield.lineTo(5.2f, 6.0f);
                shield.close();
                canvas.drawPath(shield, stroke);

                Path check = new Path();
                check.moveTo(8.9f, 12.1f);
                check.lineTo(11.1f, 14.3f);
                check.lineTo(15.3f, 9.9f);
                canvas.drawPath(check, stroke);

                canvas.restore();
            }

            @Override public void setAlpha(int alpha) { stroke.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private static final class CircleCheckboxView extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path checkPath = new Path();
        private boolean checked;
        private float progress;
        private int fillColor;
        private ValueAnimator anim;

        CircleCheckboxView(Context context, UiDesign.Palette p, boolean initialChecked) {
            super(context);
            this.checked = initialChecked;
            this.progress = initialChecked ? 1f : 0f;
            this.fillColor = p.accentBlue;

            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setColor(p.textMuted);

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(fillColor);

            checkPaint.setStyle(Paint.Style.STROKE);
            checkPaint.setStrokeCap(Paint.Cap.ROUND);
            checkPaint.setStrokeJoin(Paint.Join.ROUND);
            checkPaint.setColor(ContrastGuard.bestOnColor(fillColor));
        }

        void setFillColor(int color) {
            if (this.fillColor != color) {
                this.fillColor = color;
                fillPaint.setColor(color);
                checkPaint.setColor(ContrastGuard.bestOnColor(color));
                invalidate();
            }
        }

        void setChecked(boolean value, boolean animate) {
            if (this.checked == value) return;
            this.checked = value;
            float target = value ? 1f : 0f;
            cancelAnimation();
            if (!animate) {
                progress = target;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(progress, target);
            anim.setDuration(170);
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        void cancelAnimation() {
            if (anim != null) {
                ValueAnimator a = anim;
                anim = null;
                a.cancel();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            cancelAnimation();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float cx = w / 2f;
            float cy = h / 2f;
            float size = Math.min(w, h);
            float ringStroke = Math.max(1.6f, size * 0.085f);
            float radius = (size - ringStroke) / 2f;

            int ringAlpha = Math.max(0, Math.min(255, Math.round((1f - progress * 0.85f) * 200f)));
            ringPaint.setStrokeWidth(ringStroke);
            ringPaint.setAlpha(ringAlpha);
            canvas.drawCircle(cx, cy, radius, ringPaint);

            if (progress > 0f) {
                fillPaint.setColor(fillColor);
                fillPaint.setAlpha(Math.max(0, Math.min(255, Math.round(progress * 255f))));
                float fillR = (size / 2f) * (0.76f + 0.24f * progress);
                canvas.drawCircle(cx, cy, fillR, fillPaint);

                checkPaint.setStrokeWidth(Math.max(1.8f, size * 0.105f));
                checkPaint.setAlpha(Math.max(0, Math.min(255, Math.round(progress * 255f))));
                checkPath.reset();
                float s = size / 24f;
                float ox = cx - 12f * s;
                float oy = cy - 12f * s;
                checkPath.moveTo(ox + 7.0f * s, oy + 12.3f * s);
                checkPath.lineTo(ox + 10.4f * s, oy + 15.7f * s);
                checkPath.lineTo(ox + 17.2f * s, oy + 8.7f * s);
                canvas.drawPath(checkPath, checkPaint);
            }
        }
    }
}
