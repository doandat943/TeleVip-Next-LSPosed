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

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.CustomThemeCodec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.components.GhostDrawable;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ui.theming.TelegramThemeEngine;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Refined, normal-proportioned entry row injected into Telegram's Settings screen for opening
 * TeleVip Next.
 * <p>
 * Aligns cleanly with Telegram's native Settings rows (height {@value #BANNER_HEIGHT_DP}dp,
 * {@code 16dp} icon inset &amp; gap, crisp native surface) while adding a whisper-soft tinted wash,
 * delicate translucent top motif, sparse ambient particles, and live updates via
 * {@link DesignConfig#addListener(Runnable)}.
 */
public final class TeleVipNextSettingsBannerView extends FrameLayout {

    public static final int BANNER_HEIGHT_DP = 58;
    private static final float CARD_RADIUS_DP = 16f;
    private static final int MAX_CACHED_BADGES = 4;

    private static final Map<String, Bitmap> BADGE_BITMAP_CACHE = new LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > MAX_CACHED_BADGES;
        }
    };
    private static final ExecutorService BADGE_DECODE_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-BannerBadge");
        t.setDaemon(true);
        return t;
    });

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Typeface mediumTf = AndroidHelpers.mediumTypeface();
    private final Runnable configListener = () -> mainHandler.post(this::refreshFromConfig);

    private boolean listenerRegistered = false;
    private String lastRenderSignature = "";
    private int badgeDecodeGeneration = 0;

    public TeleVipNextSettingsBannerView(Context context) {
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
        badgeDecodeGeneration++;
        mainHandler.removeCallbacksAndMessages(null);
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

    /** Rebuilds the row visual state only when DesignConfig, active pack, theme, or RTL changed. */
    public void refreshFromConfig() {
        Context ctx = getContext();
        if (ctx == null) return;

        boolean light = Theme.isLight();
        boolean rtl = LocaleController.isRTL() || Translator.isRtl();
        DesignConfig.State cfg = DesignConfig.getState();
        AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        boolean reduced = AtmosphereEngine.isReducedMotion(ctx);
        boolean safeMode = ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks);

        UiDesign.Palette p = UiDesign.Palette.of(light);
        int cardBase = TelegramThemeEngine.resolveSettingsBannerSurfaceColor(cfg, p.tokens, light);

        String sig = DesignConfig.getVersion()
                + "|" + light
                + "|" + rtl
                + "|" + reduced
                + "|" + safeMode
                + "|" + activePack.id
                + "|" + (activePack.customBadgeBase64 != null ? activePack.customBadgeBase64.hashCode() : 0)
                + "|" + cfg.particleIntensity
                + "|" + cfg.amoledBlackTelegram
                + "|" + cfg.applyThemeToTelegram
                + "|" + cfg.telegramThemeSurfaces
                + "|" + Integer.toHexString(cardBase);
        if (sig.equals(lastRenderSignature) && getChildCount() > 0) {
            return;
        }
        lastRenderSignature = sig;

        int accent = activePack.isActive()
                ? (light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;
        int secondary = activePack.isActive()
                ? (light ? activePack.secondaryLight : activePack.secondaryDark)
                : p.accentBlue;

        // 1. Native card surface with a whisper-soft pastel/luminous wash (true #000000 in AMOLED dark)
        boolean amoledDark = !light && cfg.amoledBlackTelegram;
        int subtleTopWash = ContrastGuard.withAlpha(accent, light ? 11 : (amoledDark ? 8 : 18));
        int subtleEndWash = ContrastGuard.withAlpha(secondary, light ? 14 : (amoledDark ? 14 : 22));
        int startFill = amoledDark ? cardBase : ContrastGuard.compositeOver(subtleTopWash, cardBase);
        int endFill = ContrastGuard.compositeOver(subtleEndWash, cardBase);

        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{cardBase, startFill, endFill});
        bg.setCornerRadius(dp(CARD_RADIUS_DP));
        setBackground(bg);

        int borderAlpha = light ? (activePack.isActive() ? 44 : 34) : (amoledDark ? 52 : 56);
        GradientDrawable borderOverlay = new GradientDrawable();
        borderOverlay.setColor(Color.TRANSPARENT);
        borderOverlay.setCornerRadius(dp(CARD_RADIUS_DP));
        borderOverlay.setStroke(Math.max(1, dp(0.85f)), ContrastGuard.withAlpha(accent, borderAlpha));
        setForeground(borderOverlay);

        badgeDecodeGeneration++;
        removeAllViews();

        boolean hasGarland = activePack.isActive()
                && activePack.headerMotif != AtmospherePack.HeaderMotif.NONE;

        // 2. Delicate, muted top motif along the upper edge (scaled cleanly without clipping)
        if (hasGarland) {
            AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(ctx);
            headerDecor.configure(activePack, light);
            headerDecor.setPivotY(0f);
            headerDecor.setScaleY(0.72f);
            headerDecor.setAlpha(light ? 0.34f : 0.42f);
            addView(headerDecor, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(28), Gravity.TOP));
        }

        // 3. Whisper-soft sparse ambient particles drifting gently in the background
        if (activePack.isActive() && !reduced) {
            float rawDens = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, activePack);
            float subtleDens = Math.min(0.30f, rawDens * 0.38f);
            if (subtleDens > 0.02f) {
                ParticleOverlayView particles = new ParticleOverlayView(ctx);
                particles.configure(activePack, light, subtleDens);
                particles.setAlpha(light ? 0.32f : 0.40f);
                addView(particles, new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }

        // 4. Single-line row aligned pixel-for-pixel with Telegram's native Settings rows
        LinearLayout infoRow = new LinearLayout(ctx);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setPadding(dp(16), hasGarland ? dp(2) : 0, dp(16), 0);

        FrameLayout emblemBadge = buildEmblemBadge(ctx, activePack);

        TextView titleTv = new TextView(ctx);
        titleTv.setText("TeleVip Next");
        titleTv.setTextColor(ContrastGuard.ensureContrast(p.textPrimary, cardBase, ContrastGuard.MIN_TEXT_CONTRAST));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        ImageView chevIv = new ImageView(ctx);
        chevIv.setImageDrawable(UiVectorIcons.chevronRight(p.textSecondary, rtl));
        chevIv.setAlpha(0.38f);

        TextView safePill = null;
        if (safeMode) {
            safePill = new TextView(ctx);
            safePill.setText(Translator.get(Keys.SafeModeBadge));
            safePill.setTextColor(p.restartBadgeText);
            safePill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            safePill.setTypeface(mediumTf);
            safePill.setSingleLine(true);
            safePill.setPadding(dp(8), dp(3), dp(8), dp(3));
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setColor(p.restartBadgeBg);
            pillBg.setStroke(Math.max(1, dp(0.75f)), p.restartBadgeBorder);
            pillBg.setCornerRadius(dp(99));
            safePill.setBackground(pillBg);
        }

        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(15), dp(15));

        if (rtl) {
            chevLp.rightMargin = dp(8);
            badgeLp.leftMargin = dp(16);
            infoRow.addView(chevIv, chevLp);
            if (safePill != null) {
                LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                spLp.rightMargin = dp(6);
                infoRow.addView(safePill, spLp);
            }
            infoRow.addView(titleTv, textLp);
            infoRow.addView(emblemBadge, badgeLp);
        } else {
            badgeLp.rightMargin = dp(16);
            chevLp.leftMargin = dp(8);
            infoRow.addView(emblemBadge, badgeLp);
            infoRow.addView(titleTv, textLp);
            if (safePill != null) {
                LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                spLp.leftMargin = dp(8);
                infoRow.addView(safePill, spLp);
            }
            infoRow.addView(chevIv, chevLp);
        }

        addView(infoRow, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private FrameLayout buildEmblemBadge(Context ctx, AtmospherePack pack) {
        FrameLayout badge = new FrameLayout(ctx);
        final float badgeRadius = dp(9.5f);

        int color1 = (pack != null && pack.isActive()) ? pack.accentLight : 0xFFF46F6F;
        int color2 = (pack != null && pack.isActive()) ? pack.secondaryLight : 0xFFDF5555;
        GradientDrawable badgeBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{color1, color2});
        badgeBg.setCornerRadius(badgeRadius);
        badge.setBackground(badgeBg);
        badge.setClipToOutline(true);
        badge.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), badgeRadius);
            }
        });

        final String customBase64 = (pack != null && pack.isActive() && pack.customBadgeBase64 != null)
                ? pack.customBadgeBase64 : "";
        Bitmap cachedBadge = !customBase64.isEmpty() ? getCachedBadgeBitmap(customBase64) : null;
        if (cachedBadge != null) {
            ImageView customIv = new ImageView(ctx);
            customIv.setImageBitmap(cachedBadge);
            customIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            badge.addView(customIv, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            ImageView ghostIv = new ImageView(ctx);
            ghostIv.setImageDrawable(new GhostDrawable());
            badge.addView(ghostIv, new LayoutParams(dp(22), dp(22), Gravity.CENTER));
            if (!customBase64.isEmpty()) {
                final int gen = badgeDecodeGeneration;
                BADGE_DECODE_EXECUTOR.execute(() -> {
                    Bitmap decoded = CustomThemeCodec.decodeBase64Bitmap(customBase64);
                    if (decoded == null || decoded.isRecycled()) return;
                    putCachedBadgeBitmap(customBase64, decoded);
                    mainHandler.post(() -> {
                        if (gen != badgeDecodeGeneration || badge.getParent() == null) return;
                        if (decoded.isRecycled()) return;
                        badge.removeAllViews();
                        ImageView customIv = new ImageView(ctx);
                        customIv.setImageBitmap(decoded);
                        customIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        badge.addView(customIv, new LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    });
                });
            }
        }
        return badge;
    }

    private static Bitmap getCachedBadgeBitmap(String base64) {
        synchronized (BADGE_BITMAP_CACHE) {
            Bitmap bmp = BADGE_BITMAP_CACHE.get(base64);
            if (bmp != null && !bmp.isRecycled()) {
                return bmp;
            }
            if (bmp != null) {
                BADGE_BITMAP_CACHE.remove(base64);
            }
            return null;
        }
    }

    private static void putCachedBadgeBitmap(String base64, Bitmap bmp) {
        synchronized (BADGE_BITMAP_CACHE) {
            BADGE_BITMAP_CACHE.put(base64, bmp);
        }
    }

    private int dp(float v) {
        return AndroidHelpers.dp(getContext(), v);
    }
}
