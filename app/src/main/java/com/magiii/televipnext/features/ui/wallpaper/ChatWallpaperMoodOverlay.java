package com.magiii.televipnext.features.ui.wallpaper;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;

import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.features.ui.theming.TelegramUiViewHelper;

/**
 * Renders the ChatActivity wallpaper tint-wash and dimming overlay above Telegram's background
 * layers and right behind {@code chatListView} and Atmosphere particles.
 */
public final class ChatWallpaperMoodOverlay {

    public static final String TAG = "televipnext_tg_wallpaper_mood";

    private ChatWallpaperMoodOverlay() {}

    public static void sync(
            ViewGroup host,
            ViewGroup contentView,
            View chatListView,
            int targetIdx,
            DesignConfig.State cfg,
            String effectiveMode,
            boolean light) {
        boolean wantTint = cfg != null
                && cfg.telegramChatWallpaperTint
                && WallpaperRenderer.isTintApplicable(effectiveMode);
        int dimPercent = cfg != null ? Math.max(0, Math.min(75, cfg.telegramChatWallpaperDim)) : 0;
        boolean wantDim = dimPercent > 0;

        if (!wantTint && !wantDim) {
            TelegramUiViewHelper.hideOverlay(host, contentView, TAG);
            return;
        }

        View moodView = TelegramUiViewHelper.ensureOverlayBefore(
                host, contentView, chatListView, targetIdx, TAG, View.class, false,
                () -> {
                    View v = new View(host.getContext());
                    v.setClickable(false);
                    v.setFocusable(false);
                    v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    return v;
                });

        Drawable tintDrawable = null;
        boolean isDark = !light;
        boolean amoled = isDark && cfg != null && cfg.amoledBlackTelegram;
        if (wantTint) {
            ColorTokens tokens = PaletteEngine.resolve(light);
            int topAlpha = amoled ? 10 : (light ? 24 : 36);
            int midAlpha = amoled ? 6 : (light ? 12 : 18);
            int botAlpha = amoled ? 8 : (light ? 20 : 30);
            int primaryWash = WallpaperRenderer.resolveTintWashColor(tokens.accentSeed, isDark);
            int secondaryWash = WallpaperRenderer.resolveTintWashColor(tokens.accentSecondarySeed, isDark);
            int cTop = ContrastGuard.withAlpha(primaryWash, topAlpha);
            int cMid = ContrastGuard.withAlpha(primaryWash, midAlpha);
            int cBot = ContrastGuard.withAlpha(secondaryWash, botAlpha);
            tintDrawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{cTop, cMid, cBot});
        }

        Drawable dimDrawable = null;
        if (wantDim) {
            int scrimBase = WallpaperRenderer.resolveDimScrimColor(isDark, amoled);
            int alpha = Math.max(0, Math.min(255, Math.round(dimPercent * 2.55f)));
            dimDrawable = new ColorDrawable(Color.argb(alpha, Color.red(scrimBase), Color.green(scrimBase), Color.blue(scrimBase)));
        }

        if (tintDrawable != null && dimDrawable != null) {
            moodView.setBackground(new LayerDrawable(new Drawable[]{tintDrawable, dimDrawable}));
        } else if (tintDrawable != null) {
            moodView.setBackground(tintDrawable);
        } else {
            moodView.setBackground(dimDrawable);
        }
    }
}
