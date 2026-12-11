package com.magiii.televipnext.design.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.CustomThemeCodec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.drawable.GhostDrawable;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.LocaleController;

import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;

/**
 * Hero entry banner card injected into Telegram's Settings screen for opening TeleVip Next.
 * <p>
 * Mirrors the flagship Atmosphere preview card aesthetic: soft tinted gradient backdrop, top
 * cultural/holiday garland ({@link AtmosphereArtwork.HeaderDecorView}), drifting ambient particles
 * ({@link ParticleOverlayView}), frosted tinted emblem tile with TeleVip's Ghost wearing the
 * active pack accessory (or custom theme badge), crisp title + accented seasonal greeting, and
 * automatic live updates via {@link DesignConfig#addListener(Runnable)}.
 */
public final class TeleVipSettingsBannerView extends FrameLayout {

    public static final int BANNER_HEIGHT_DP = 106;
    private static final float CARD_RADIUS_DP = 16f;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Runnable configListener = () -> mainHandler.post(this::refreshFromConfig);

    private boolean listenerRegistered = false;
    private String lastRenderSignature = "";

    public TeleVipSettingsBannerView(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        setClipChildren(true);
        setClipToPadding(true);

        final float radiusPx = dp(CARD_RADIUS_DP);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });

        refreshFromConfig();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!listenerRegistered) {
            DesignConfig.addListener(configListener);
            listenerRegistered = true;
        }
        refreshFromConfig();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (listenerRegistered) {
            DesignConfig.removeListener(configListener);
            listenerRegistered = false;
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) {
            refreshFromConfig();
        }
    }

    /** Rebuilds the banner content only when DesignConfig, active pack, theme, or RTL changed. */
    public void refreshFromConfig() {
        Context ctx = getContext();
        if (ctx == null) return;

        boolean light = Theme.isLight();
        boolean rtl = LocaleController.isRTL() || Translator.isRtl();
        DesignConfig.State cfg = DesignConfig.getState();
        AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        boolean reduced = AtmosphereEngine.isReducedMotion(ctx);

        String sig = DesignConfig.getVersion()
                + "|" + light
                + "|" + rtl
                + "|" + reduced
                + "|" + activePack.id
                + "|" + cfg.particleIntensity
                + "|" + cfg.amoledBlackTelegram;
        if (sig.equals(lastRenderSignature) && getChildCount() > 0) {
            return;
        }
        lastRenderSignature = sig;

        UiDesign.Palette p = UiDesign.Palette.of(light);
        SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        int accent = activePack.isActive()
                ? (light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;
        int secondary = activePack.isActive()
                ? (light ? activePack.secondaryLight : activePack.secondaryDark)
                : p.accentBlue;

        // 1. Soft frosted gradient card backdrop (matching DesignStudioSheet's Atmosphere preview card)
        int wash = activePack.isActive()
                ? (light ? activePack.backdropWashLight : activePack.backdropWashDark)
                : ContrastGuard.withAlpha(p.accentBlue, light ? 18 : 28);
        int cardBase = light
                ? Color.WHITE
                : (cfg.amoledBlackTelegram ? 0xFF0E1117 : p.cardFillTop);
        int bgBase = light
                ? p.baseBg
                : (cfg.amoledBlackTelegram ? 0xFF06080C : p.baseBg);
        int startFill = ContrastGuard.compositeOver(wash, cardBase);
        int endFill = ContrastGuard.compositeOver(
                ContrastGuard.withAlpha(secondary, light ? 22 : 34), bgBase);

        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{startFill, endFill});
        bg.setCornerRadius(dp(CARD_RADIUS_DP));
        int strokeColor = activePack.isActive()
                ? ContrastGuard.withAlpha(accent, light ? 52 : 76)
                : p.cardBorderTop;
        bg.setStroke(Math.max(1, dp(0.9f)), strokeColor);
        setBackground(bg);

        removeAllViews();

        // 2. Top cultural/holiday garland motif
        if (activePack.isActive() && activePack.headerMotif != AtmospherePack.HeaderMotif.NONE) {
            AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(ctx);
            headerDecor.configure(activePack, light);
            addView(headerDecor, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(32), Gravity.TOP));
        }

        // 3. Drifting ambient particles inside card
        if (activePack.isActive() && !reduced) {
            float dens = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, activePack);
            if (dens > 0.02f) {
                ParticleOverlayView particles = new ParticleOverlayView(ctx);
                particles.configure(activePack, light, dens);
                addView(particles, new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }

        // 4. Bottom content row: [Frosted Emblem Badge] [Title + Accented Greeting] [Subtle Chevron]
        LinearLayout infoRow = new LinearLayout(ctx);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setPadding(dp(14), dp(8), dp(14), dp(13));

        FrameLayout emblemBadge = buildEmblemBadge(ctx, light, accent, activePack);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(ctx);
        titleTv.setText("TeleVip Next");
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        String subtitle = resolveSubtitle(cfg, activeMaterial, activePack);
        TextView subTv = new TextView(ctx);
        subTv.setText(subtitle);
        subTv.setTextColor(accent);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subTv.setTypeface(mediumTf);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(1.5f);
        textCol.addView(subTv, subLp);

        ImageView chevIv = new ImageView(ctx);
        chevIv.setImageDrawable(UiDesign.UiIcons.chevronRight(accent, rtl));
        chevIv.setAlpha(0.62f);

        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(16), dp(16));

        if (rtl) {
            chevLp.rightMargin = dp(8);
            badgeLp.leftMargin = dp(12);
            infoRow.addView(chevIv, chevLp);
            infoRow.addView(textCol, textLp);
            infoRow.addView(emblemBadge, badgeLp);
        } else {
            badgeLp.rightMargin = dp(12);
            chevLp.leftMargin = dp(8);
            infoRow.addView(emblemBadge, badgeLp);
            infoRow.addView(textCol, textLp);
            infoRow.addView(chevIv, chevLp);
        }

        addView(infoRow, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    }

    private FrameLayout buildEmblemBadge(Context ctx, boolean light, int accent, AtmospherePack pack) {
        FrameLayout badge = new FrameLayout(ctx);
        final float badgeRadius = dp(11);

        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(badgeRadius);
        badgeBg.setColor(ContrastGuard.withAlpha(accent, light ? 30 : 48));
        badgeBg.setStroke(Math.max(1, dp(0.85f)), ContrastGuard.withAlpha(accent, light ? 88 : 112));
        badge.setBackground(badgeBg);
        badge.setClipToOutline(true);
        badge.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), badgeRadius);
            }
        });

        Bitmap customBadge = (pack.isActive() && !pack.customBadgeBase64.isEmpty())
                ? CustomThemeCodec.decodeBase64Bitmap(pack.customBadgeBase64)
                : null;
        if (customBadge != null) {
            ImageView customIv = new ImageView(ctx);
            customIv.setImageBitmap(customBadge);
            customIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            badge.addView(customIv, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            int eyeColor = light ? Color.WHITE : Color.rgb(18, 22, 32);
            ImageView ghostIv = new ImageView(ctx);
            ghostIv.setImageDrawable(new GhostDrawable(accent, eyeColor));
            badge.addView(ghostIv, new LayoutParams(dp(24), dp(24), Gravity.CENTER));
        }
        return badge;
    }

    static String resolveSubtitle(
            DesignConfig.State cfg, SurfaceMaterial activeMaterial, AtmospherePack activePack) {
        if (activePack != null && activePack.isActive()) {
            if (!TextUtils.isEmpty(activePack.greetingKey)) {
                String greeting = Translator.get(activePack.greetingKey);
                if (!TextUtils.isEmpty(greeting)) return greeting;
            }
            if (!TextUtils.isEmpty(activePack.customTitle)) {
                return activePack.customTitle;
            }
            if (!TextUtils.isEmpty(activePack.titleKey)) {
                return Translator.get(activePack.titleKey);
            }
        }
        String matLabel = activeMaterial != null
                ? Translator.get(activeMaterial.labelKey)
                : Translator.get(Keys.DesignMaterialClean);
        String palLabel = cfg != null ? DesignStudioSheet.resolvePaletteLabel(cfg) : "";
        return !TextUtils.isEmpty(palLabel) ? (matLabel + " · " + palLabel) : matLabel;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
