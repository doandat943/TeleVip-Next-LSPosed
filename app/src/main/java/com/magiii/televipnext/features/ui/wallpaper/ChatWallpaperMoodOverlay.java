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
            boolean light) {
        boolean wantTint = cfg != null && cfg.telegramChatWallpaperTint;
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
        if (wantTint) {
            ColorTokens tokens = PaletteEngine.resolve(light);
            int topAlpha;
            int midAlpha;
            int botAlpha;
            switch (tokens.material) {
                case NEON_AURORA:
                    topAlpha = light ? 44 : 62;
                    midAlpha = light ? 22 : 34;
                    botAlpha = light ? 36 : 52;
                    break;
                case FROSTED_GLASS:
                    topAlpha = light ? 34 : 46;
                    midAlpha = light ? 16 : 24;
                    botAlpha = light ? 28 : 40;
                    break;
                case MATERIAL_YOU:
                    topAlpha = light ? 30 : 42;
                    midAlpha = light ? 16 : 24;
                    botAlpha = light ? 24 : 36;
                    break;
                case CLEAN:
                default:
                    topAlpha = light ? 20 : 28;
                    midAlpha = light ? 10 : 14;
                    botAlpha = light ? 18 : 24;
                    break;
            }
            int cTop = ContrastGuard.withAlpha(tokens.glowPrimary != 0 ? tokens.glowPrimary : tokens.accentBlue, topAlpha);
            int cMid = ContrastGuard.withAlpha(tokens.accentBlue, midAlpha);
            int cBot = ContrastGuard.withAlpha(tokens.glowSecondary != 0 ? tokens.glowSecondary : tokens.accentSecondary, botAlpha);
            tintDrawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{cTop, cMid, cBot});
        }

        Drawable dimDrawable = wantDim
                ? new ColorDrawable(Color.argb(Math.round(dimPercent * 2.55f), 0, 0, 0))
                : null;

        if (tintDrawable != null && dimDrawable != null) {
            moodView.setBackground(new LayerDrawable(new Drawable[]{tintDrawable, dimDrawable}));
        } else if (tintDrawable != null) {
            moodView.setBackground(tintDrawable);
        } else {
            moodView.setBackground(dimDrawable);
        }
    }
}
