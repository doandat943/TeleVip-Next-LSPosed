package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperConfig;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
import com.magiii.televipnext.features.ui.wallpaper.MainWallpaperEngine;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperRenderer;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperStorage;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Tab 2 ("Wallpapers") builder extracted from {@link DesignStudioSheet}.
 * Unifies Chat Background and Main Screen Wallpaper under a single scoped switcher with a live
 * interactive preview card, miniature visual mode tiles, and consistent adjustments.
 */
final class DesignWallpapersTabBuilder {

    private static final int SCOPE_CHAT = 0;
    private static final int SCOPE_MAIN = 1;

    private static final Object PHOTO_CACHE_LOCK = new Object();
    private static String sChatPhotoKey;
    private static Bitmap sChatPhotoBmp;
    private static String sMainPhotoKey;
    private static Bitmap sMainPhotoBmp;

    private DesignWallpapersTabBuilder() {}

    static void populateWallpapersTab(
            final Activity activity,
            final LinearLayout page,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int[] wallpaperScope,
            final Runnable notifyAndRebind,
            final java.util.function.Consumer<String> showSheetToast,
            final java.util.function.BooleanSupplier isSheetShowing,
            final UiSheetScope ui) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final boolean isDark = !p.light;
        final boolean amoled = isDark && cfg.amoledBlackTelegram;
        final AtmospherePack activePack = cfg.applyAtmosphereToTelegram
                ? AtmosphereEngine.resolveActivePack()
                : AtmospherePacks.NONE;

        final String chatMode = DesignConfig.normalizeWallpaperMode(cfg.telegramChatWallpaperMode);
        final String mainMode = DesignConfig.normalizeMainWallpaperMode(cfg.telegramMainWallpaperMode);
        final String rawMainEffectiveMode = MainWallpaperEngine.resolveEffectiveMode(cfg);
        final boolean mainEnabled = !DesignConfig.MAIN_WALLPAPER_OFF.equals(rawMainEffectiveMode);
        final String mainEffectiveMode = mainEnabled ? rawMainEffectiveMode : null;
        final boolean chatTintApplicable = WallpaperRenderer.isTintApplicable(chatMode);
        final boolean mainTintApplicable = mainEnabled && WallpaperRenderer.isTintApplicable(mainEffectiveMode);
        final int initialScope = (wallpaperScope != null && wallpaperScope[0] == SCOPE_MAIN) ? SCOPE_MAIN : SCOPE_CHAT;

        final boolean hasChatPhoto = WallpaperStorage.hasChatWallpaper(activity);
        final boolean hasMainPhoto = WallpaperStorage.hasMainWallpaper(activity);
        final Bitmap[] chatPhotoHolder = {peekCachedPhoto(WallpaperStorage.getChatWallpaperFile(activity), true)};
        final Bitmap[] mainPhotoHolder = {peekCachedPhoto(WallpaperStorage.getMainWallpaperFile(activity), false)};
        final List<View> photoConsumers = new ArrayList<>();

        // 1. Top Segmented Scope Switcher: Chat | Main Screen
        final UiDesign.SegmentedTabBar scopeBar = new UiDesign.SegmentedTabBar(
                activity,
                new String[]{
                        Translator.get(Keys.DesignWallpaperScopeChat),
                        Translator.get(Keys.DesignWallpaperScopeMain)
                },
                p,
                initialScope);
        page.addView(scopeBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 40)));

        // 2. Live Interactive Wallpaper Preview Card
        final WallpaperPreviewBanner previewBanner = new WallpaperPreviewBanner(
                activity, p, mediumTf, rtl, isDark, amoled, activePack,
                chatMode, mainMode, mainEffectiveMode,
                cfg.telegramChatWallpaperTint, cfg.telegramChatWallpaperDim,
                cfg.telegramMainWallpaperTint, cfg.telegramMainWallpaperDim, cfg.telegramMainWallpaperBlur,
                initialScope, chatPhotoHolder, mainPhotoHolder);
        photoConsumers.add(previewBanner.backdropView);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 152));
        previewLp.topMargin = AndroidHelpers.dp(activity, 10);
        page.addView(previewBanner, previewLp);

        // 3. Chat Background Card
        final LinearLayout chatCard = UiSheetComponents.createCard(activity, p);
        String[] chatModes = {
                DesignConfig.WALLPAPER_MODE_TELEGRAM,
                DesignConfig.WALLPAPER_MODE_GRADIENT,
                DesignConfig.WALLPAPER_MODE_PATTERN,
                DesignConfig.WALLPAPER_MODE_IMAGE
        };
        String[] chatLabels = {
                Translator.get(Keys.DesignChatWallpaperTelegram),
                Translator.get(Keys.DesignChatWallpaperGradient),
                Translator.get(Keys.DesignChatWallpaperPattern),
                Translator.get(Keys.DesignChatWallpaperImage)
        };
        int chatSelectedIdx = indexOfString(chatModes, chatMode);
        chatCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiVectorIcons.ICON_MEDIA,
                Translator.get(DesignStudioSheet.OPT_CHAT_WALLPAPER_MODE.titleKey),
                chatLabels[chatSelectedIdx]));
        chatCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout chatModeWrap = new LinearLayout(activity);
        chatModeWrap.setOrientation(LinearLayout.VERTICAL);
        chatModeWrap.setPadding(
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12));

        final Runnable pickCustomChatPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = WallpaperStorage.saveChatWallpaperFromUri(activity, uri);
                if (saved) invalidateCachedPhoto(true);
                activity.runOnUiThread(() -> {
                    if (!isSheetShowing.getAsBoolean()) return;
                    if (!saved) {
                        showSheetToast.accept(Translator.get(Keys.DesignChatWallpaperFailedToast));
                        return;
                    }
                    DesignConfig.update(s -> {
                        s.telegramChatWallpaperImageVer = System.currentTimeMillis();
                        s.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_IMAGE;
                    });
                    showSheetToast.accept(Translator.get(Keys.DesignChatWallpaperSavedToast));
                    notifyAndRebind.run();
                });
            });
        });

        LinearLayout chatTileRow = new LinearLayout(activity);
        chatTileRow.setOrientation(LinearLayout.HORIZONTAL);
        chatTileRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        int tileGap = AndroidHelpers.dp(activity, 8);
        for (int i = 0; i < chatModes.length; i++) {
            final String modeVal = chatModes[i];
            boolean selected = modeVal.equals(chatMode);
            WallpaperThumbView thumb = new WallpaperThumbView(
                    activity, modeVal, p.tokens, activePack, isDark, amoled, chatPhotoHolder);
            if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(modeVal)) {
                photoConsumers.add(thumb);
            }
            LinearLayout tile = buildVisualModeTile(activity, p, mediumTf, rtl, thumb, chatLabels[i], selected, () -> {
                if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(modeVal)
                        && !WallpaperStorage.hasChatWallpaper(activity)) {
                    pickCustomChatPhoto.run();
                    return;
                }
                if (!modeVal.equals(DesignConfig.getState().telegramChatWallpaperMode)) {
                    DesignConfig.setTelegramChatWallpaperMode(modeVal);
                    notifyAndRebind.run();
                }
            });
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) tLp.setMarginStart(tileGap);
            chatTileRow.addView(tile, tLp);
        }
        chatModeWrap.addView(chatTileRow, UiSheetComponents.matchWrap());

        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(chatMode)) {
            addPhotoActionRow(activity, p, mediumTf, chatModeWrap,
                    Translator.get(Keys.DesignChatWallpaperPickImage),
                    Translator.get(Keys.DesignChatWallpaperClearImage),
                    hasChatPhoto,
                    pickCustomChatPhoto,
                    () -> {
                        WallpaperStorage.clearChatWallpaper(activity);
                        invalidateCachedPhoto(true);
                        DesignConfig.update(s -> {
                            s.telegramChatWallpaperImageVer = System.currentTimeMillis();
                            s.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
                        });
                        notifyAndRebind.run();
                    });
        }
        chatCard.addView(chatModeWrap);
        ui.bind(chatModeWrap, DesignStudioSheet.OPT_CHAT_WALLPAPER_MODE);

        LinearLayout chatTintWrap = new LinearLayout(activity);
        chatTintWrap.setOrientation(LinearLayout.VERTICAL);
        ui.toggle(
                chatTintWrap,
                DesignStudioSheet.OPT_CHAT_WALLPAPER_TINT,
                () -> DesignConfig.getState().telegramChatWallpaperTint,
                DesignConfig::setTelegramChatWallpaperTint,
                () -> previewBanner.setChatTint(DesignConfig.getState().telegramChatWallpaperTint),
                true);
        chatTintWrap.setAlpha(chatTintApplicable ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(chatTintWrap, chatTintApplicable);
        chatCard.addView(chatTintWrap, UiSheetComponents.matchWrap());

        ui.slider(
                chatCard, DesignStudioSheet.OPT_CHAT_WALLPAPER_DIM,
                0, 75, 5, cfg.telegramChatWallpaperDim,
                v -> v + "%",
                (v, fromUser, finished) -> {
                    previewBanner.setChatDim(v);
                    if (finished) {
                        DesignConfig.setTelegramChatWallpaperDim(v);
                    }
                },
                true);

        boolean customChatWp = !DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(chatMode);
        LinearLayout overrideWrap = new LinearLayout(activity);
        overrideWrap.setOrientation(LinearLayout.VERTICAL);
        ui.toggle(
                overrideWrap,
                DesignStudioSheet.OPT_WALLPAPER_OVERRIDE_GROUP_THEMES,
                ChatWallpaperConfig::isOverrideGroupThemeWallpapers,
                v -> {
                    ChatWallpaperConfig.setOverrideGroupThemeWallpapers(v);
                    ChatWallpaperEngine.invalidateCache();
                    TelegramAtmosphereHook.applyChatWallpaperLiveAll();
                    Theme.reloadWallpaper();
                },
                null,
                true);
        overrideWrap.setAlpha(customChatWp ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(overrideWrap, customChatWp);
        chatCard.addView(overrideWrap, UiSheetComponents.matchWrap());

        int perChatCount = ChatWallpaperConfig.countOverrides();
        if (perChatCount > 0) {
            UiSheetComponents.addActionRow(
                    activity, p, mediumTf, rtl, chatCard,
                    Translator.get(Keys.DesignPerChatWallpapersClearAll, perChatCount),
                    p.tokens.dangerRed, true, () -> {
                        ChatWallpaperConfig.clearAllOverrides();
                        WallpaperStorage.clearAllPerChatWallpapers(activity);
                        ChatWallpaperEngine.invalidateCache();
                        TelegramAtmosphereHook.applyChatWallpaperLiveAll();
                        Theme.reloadWallpaper();
                        showSheetToast.accept(Translator.get(Keys.DesignPerChatWallpapersClearedToast));
                        notifyAndRebind.run();
                    });
        }
        page.addView(chatCard, UiSheetComponents.topMarginLp(activity, 10));

        // 4. Main Screen Wallpaper Card
        final LinearLayout mainCard = UiSheetComponents.createCard(activity, p);
        String[] mainModes = {
                DesignConfig.MAIN_WALLPAPER_OFF,
                DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT,
                DesignConfig.MAIN_WALLPAPER_GRADIENT,
                DesignConfig.MAIN_WALLPAPER_PATTERN,
                DesignConfig.MAIN_WALLPAPER_IMAGE
        };
        String[] mainLabels = {
                Translator.get(Keys.DesignMainWallpaperOff),
                Translator.get(Keys.DesignMainWallpaperSameAsChat),
                Translator.get(Keys.DesignMainWallpaperGradient),
                Translator.get(Keys.DesignMainWallpaperPattern),
                Translator.get(Keys.DesignMainWallpaperImage)
        };
        int mainSelectedIdx = indexOfString(mainModes, mainMode);
        mainCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiVectorIcons.ICON_UI,
                Translator.get(DesignStudioSheet.OPT_MAIN_WALLPAPER_MODE.titleKey),
                mainLabels[mainSelectedIdx]));
        mainCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout mainModeWrap = new LinearLayout(activity);
        mainModeWrap.setOrientation(LinearLayout.VERTICAL);
        mainModeWrap.setPadding(
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12));

        final Runnable pickCustomMainPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = WallpaperStorage.saveMainWallpaperFromUri(activity, uri);
                if (saved) invalidateCachedPhoto(false);
                activity.runOnUiThread(() -> {
                    if (!isSheetShowing.getAsBoolean()) return;
                    if (!saved) {
                        showSheetToast.accept(Translator.get(Keys.DesignMainWallpaperFailedToast));
                        return;
                    }
                    DesignConfig.update(s -> {
                        s.telegramMainWallpaperImageVer = System.currentTimeMillis();
                        s.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_IMAGE;
                    });
                    showSheetToast.accept(Translator.get(Keys.DesignMainWallpaperSavedToast));
                    notifyAndRebind.run();
                });
            });
        });

        // Row 1: Off | Match Chat (compact horizontal tiles with mini preview)
        LinearLayout mainTopRow = new LinearLayout(activity);
        mainTopRow.setOrientation(LinearLayout.HORIZONTAL);
        mainTopRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        WallpaperThumbView offThumb = new WallpaperThumbView(
                activity, DesignConfig.MAIN_WALLPAPER_OFF, p.tokens, activePack, isDark, amoled, null);
        LinearLayout offTile = buildCompactHorizontalTile(
                activity, p, mediumTf, rtl, offThumb, mainLabels[0],
                DesignConfig.MAIN_WALLPAPER_OFF.equals(mainMode),
                () -> {
                    if (!DesignConfig.MAIN_WALLPAPER_OFF.equals(DesignConfig.getState().telegramMainWallpaperMode)) {
                        DesignConfig.setTelegramMainWallpaperMode(DesignConfig.MAIN_WALLPAPER_OFF);
                        notifyAndRebind.run();
                    }
                });
        mainTopRow.addView(offTile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        WallpaperThumbView matchChatThumb = new WallpaperThumbView(
                activity, chatMode, p.tokens, activePack, isDark, amoled, chatPhotoHolder);
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(chatMode)) {
            photoConsumers.add(matchChatThumb);
        }
        LinearLayout matchTile = buildCompactHorizontalTile(
                activity, p, mediumTf, rtl, matchChatThumb, mainLabels[1],
                DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(mainMode),
                () -> {
                    if (!DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(DesignConfig.getState().telegramMainWallpaperMode)) {
                        DesignConfig.setTelegramMainWallpaperMode(DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT);
                        notifyAndRebind.run();
                    }
                });
        LinearLayout.LayoutParams matchLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        matchLp.setMarginStart(tileGap);
        mainTopRow.addView(matchTile, matchLp);
        mainModeWrap.addView(mainTopRow, UiSheetComponents.matchWrap());

        // Row 2: Gradient | Pattern | Photo (visual thumbnail tiles matching Chat)
        LinearLayout mainVisualRow = new LinearLayout(activity);
        mainVisualRow.setOrientation(LinearLayout.HORIZONTAL);
        mainVisualRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams mvrLp = UiSheetComponents.matchWrap();
        mvrLp.topMargin = tileGap;

        String[] mainVisualModes = {
                DesignConfig.MAIN_WALLPAPER_GRADIENT,
                DesignConfig.MAIN_WALLPAPER_PATTERN,
                DesignConfig.MAIN_WALLPAPER_IMAGE
        };
        String[] mainVisualLabels = {mainLabels[2], mainLabels[3], mainLabels[4]};
        for (int i = 0; i < mainVisualModes.length; i++) {
            final String modeVal = mainVisualModes[i];
            boolean selected = modeVal.equals(mainMode);
            WallpaperThumbView thumb = new WallpaperThumbView(
                    activity, modeVal, p.tokens, activePack, isDark, amoled, mainPhotoHolder);
            if (DesignConfig.MAIN_WALLPAPER_IMAGE.equals(modeVal)) {
                photoConsumers.add(thumb);
            }
            LinearLayout tile = buildVisualModeTile(activity, p, mediumTf, rtl, thumb, mainVisualLabels[i], selected, () -> {
                if (DesignConfig.MAIN_WALLPAPER_IMAGE.equals(modeVal)
                        && !WallpaperStorage.hasMainWallpaper(activity)) {
                    pickCustomMainPhoto.run();
                    return;
                }
                if (!modeVal.equals(DesignConfig.getState().telegramMainWallpaperMode)) {
                    DesignConfig.setTelegramMainWallpaperMode(modeVal);
                    notifyAndRebind.run();
                }
            });
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) tLp.setMarginStart(tileGap);
            mainVisualRow.addView(tile, tLp);
        }
        mainModeWrap.addView(mainVisualRow, mvrLp);

        if (DesignConfig.MAIN_WALLPAPER_IMAGE.equals(mainMode)) {
            addPhotoActionRow(activity, p, mediumTf, mainModeWrap,
                    Translator.get(Keys.DesignMainWallpaperPickImage),
                    Translator.get(Keys.DesignMainWallpaperClearImage),
                    hasMainPhoto,
                    pickCustomMainPhoto,
                    () -> {
                        WallpaperStorage.clearMainWallpaper(activity);
                        invalidateCachedPhoto(false);
                        DesignConfig.update(s -> {
                            s.telegramMainWallpaperImageVer = System.currentTimeMillis();
                            s.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_OFF;
                        });
                        notifyAndRebind.run();
                    });
        }
        mainCard.addView(mainModeWrap);
        ui.bind(mainModeWrap, DesignStudioSheet.OPT_MAIN_WALLPAPER_MODE);

        LinearLayout mainTintWrap = new LinearLayout(activity);
        mainTintWrap.setOrientation(LinearLayout.VERTICAL);
        ui.toggle(
                mainTintWrap,
                DesignStudioSheet.OPT_MAIN_WALLPAPER_TINT,
                () -> DesignConfig.getState().telegramMainWallpaperTint,
                DesignConfig::setTelegramMainWallpaperTint,
                () -> previewBanner.setMainTint(DesignConfig.getState().telegramMainWallpaperTint),
                true);
        mainTintWrap.setAlpha(mainTintApplicable ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(mainTintWrap, mainTintApplicable);
        mainCard.addView(mainTintWrap, UiSheetComponents.matchWrap());

        LinearLayout mainSlidersWrap = new LinearLayout(activity);
        mainSlidersWrap.setOrientation(LinearLayout.VERTICAL);
        ui.slider(
                mainSlidersWrap, DesignStudioSheet.OPT_MAIN_WALLPAPER_DIM,
                0, 75, 5, cfg.telegramMainWallpaperDim,
                v -> v + "%",
                (v, fromUser, finished) -> {
                    previewBanner.setMainDim(v);
                    if (finished) {
                        DesignConfig.setTelegramMainWallpaperDim(v);
                    }
                },
                true);

        ui.slider(
                mainSlidersWrap, DesignStudioSheet.OPT_MAIN_WALLPAPER_BLUR,
                0, 25, 1, cfg.telegramMainWallpaperBlur,
                String::valueOf,
                (v, fromUser, finished) -> {
                    previewBanner.setMainBlur(v);
                    if (finished) {
                        DesignConfig.setTelegramMainWallpaperBlur(v);
                    }
                },
                true);
        mainSlidersWrap.setAlpha(mainEnabled ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(mainSlidersWrap, mainEnabled);
        mainCard.addView(mainSlidersWrap, UiSheetComponents.matchWrap());
        page.addView(mainCard, UiSheetComponents.topMarginLp(activity, 10));

        // 5. Scope Switching & Deep-Link Auto-Reveal Wiring
        final IntConsumer applyScope = targetScope -> {
            int clamped = targetScope == SCOPE_MAIN ? SCOPE_MAIN : SCOPE_CHAT;
            if (wallpaperScope != null) wallpaperScope[0] = clamped;
            chatCard.setVisibility(clamped == SCOPE_CHAT ? View.VISIBLE : View.GONE);
            mainCard.setVisibility(clamped == SCOPE_MAIN ? View.VISIBLE : View.GONE);
            previewBanner.setScope(clamped);
        };
        applyScope.accept(initialScope);

        scopeBar.setOnTabSelectedListener(applyScope::accept);
        UiSheetComponents.setRevealRunner(chatCard, () -> {
            scopeBar.setSelectedTab(SCOPE_CHAT, false);
            applyScope.accept(SCOPE_CHAT);
        });
        UiSheetComponents.setRevealRunner(mainCard, () -> {
            scopeBar.setSelectedTab(SCOPE_MAIN, false);
            applyScope.accept(SCOPE_MAIN);
        });

        // 6. Async Thumbnail Decoding for Custom Photos (never blocks UI thread)
        if (hasChatPhoto && chatPhotoHolder[0] == null) {
            decodePreviewPhotoAsync(activity, WallpaperStorage.getChatWallpaperFile(activity), true,
                    chatPhotoHolder, photoConsumers, isSheetShowing);
        }
        if (hasMainPhoto && mainPhotoHolder[0] == null) {
            decodePreviewPhotoAsync(activity, WallpaperStorage.getMainWallpaperFile(activity), false,
                    mainPhotoHolder, photoConsumers, isSheetShowing);
        }
    }

    private static Bitmap peekCachedPhoto(File file, boolean isChat) {
        if (file == null || !file.isFile() || file.length() == 0) return null;
        String key = buildPhotoKey(file);
        synchronized (PHOTO_CACHE_LOCK) {
            String curKey = isChat ? sChatPhotoKey : sMainPhotoKey;
            Bitmap curBmp = isChat ? sChatPhotoBmp : sMainPhotoBmp;
            if (key.equals(curKey) && curBmp != null && !curBmp.isRecycled()) {
                return curBmp;
            }
        }
        return null;
    }

    private static void invalidateCachedPhoto(boolean isChat) {
        synchronized (PHOTO_CACHE_LOCK) {
            if (isChat) {
                sChatPhotoKey = null;
                sChatPhotoBmp = null;
            } else {
                sMainPhotoKey = null;
                sMainPhotoBmp = null;
            }
        }
    }

    private static String buildPhotoKey(File file) {
        return file.getAbsolutePath() + "|" + file.length() + "|" + file.lastModified();
    }

    private static void decodePreviewPhotoAsync(
            Activity activity,
            File file,
            boolean isChat,
            Bitmap[] holder,
            List<View> consumers,
            java.util.function.BooleanSupplier isSheetShowing) {
        if (file == null || !file.isFile() || file.length() == 0) return;
        final String key = buildPhotoKey(file);
        WallpaperRenderer.executor().execute(() -> {
            Bitmap decoded = WallpaperRenderer.decodePreviewPhoto(file, 420);
            if (decoded == null) return;
            synchronized (PHOTO_CACHE_LOCK) {
                if (isChat) {
                    sChatPhotoKey = key;
                    sChatPhotoBmp = decoded;
                } else {
                    sMainPhotoKey = key;
                    sMainPhotoBmp = decoded;
                }
            }
            activity.runOnUiThread(() -> {
                if (!isSheetShowing.getAsBoolean()) return;
                holder[0] = decoded;
                for (View v : consumers) {
                    if (v != null) v.invalidate();
                }
            });
        });
    }

    private static LinearLayout buildVisualModeTile(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            WallpaperThumbView thumb,
            String label,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(
                AndroidHelpers.dp(ctx, 5),
                AndroidHelpers.dp(ctx, 5),
                AndroidHelpers.dp(ctx, 5),
                AndroidHelpers.dp(ctx, 7));

        float r = AndroidHelpers.dp(ctx, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, selected ? 1.6f : 0.75f)),
                selected ? p.accentBlue : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        FrameLayout thumbBox = new FrameLayout(ctx);
        int thumbH = AndroidHelpers.dp(ctx, 44);
        thumbBox.addView(thumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));
        if (selected) {
            FrameLayout checkCircle = createSelectedCheckBadge(ctx, p, 16, 10);
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                    AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 16),
                    Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            int m = AndroidHelpers.dp(ctx, 4);
            cLp.setMargins(m, m, m, m);
            thumbBox.addView(checkCircle, cLp);
        }
        tile.addView(thumbBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));

        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(selected ? p.tokens.accentText : p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        lbl.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lblLp = UiSheetComponents.matchWrap();
        lblLp.topMargin = AndroidHelpers.dp(ctx, 6);
        tile.addView(lbl, lblLp);

        return tile;
    }

    private static LinearLayout buildCompactHorizontalTile(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            WallpaperThumbView thumb,
            String label,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setMinimumHeight(AndroidHelpers.dp(ctx, 44));
        tile.setPadding(
                AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 7),
                AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 7));

        float r = AndroidHelpers.dp(ctx, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, selected ? 1.6f : 0.75f)),
                selected ? p.accentBlue : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        int thumbSize = AndroidHelpers.dp(ctx, 28);
        LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(thumbSize, thumbSize);

        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        lbl.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        View checkBadge = selected ? createSelectedCheckBadge(ctx, p, 16, 10) : null;
        LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(
                AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 16));

        if (rtl) {
            if (checkBadge != null) {
                checkLp.rightMargin = AndroidHelpers.dp(ctx, 6);
                tile.addView(checkBadge, checkLp);
            }
            thumbLp.leftMargin = AndroidHelpers.dp(ctx, 8);
            tile.addView(lbl, lblLp);
            tile.addView(thumb, thumbLp);
        } else {
            thumbLp.rightMargin = AndroidHelpers.dp(ctx, 8);
            tile.addView(thumb, thumbLp);
            tile.addView(lbl, lblLp);
            if (checkBadge != null) {
                checkLp.leftMargin = AndroidHelpers.dp(ctx, 6);
                tile.addView(checkBadge, checkLp);
            }
        }
        return tile;
    }

    private static FrameLayout createSelectedCheckBadge(Context ctx, UiDesign.Palette p, int sizeDp, int iconDp) {
        FrameLayout checkCircle = new FrameLayout(ctx);
        GradientDrawable cBg = new GradientDrawable();
        cBg.setShape(GradientDrawable.OVAL);
        cBg.setColor(p.accentBlue);
        checkCircle.setBackground(cBg);
        checkCircle.setElevation(AndroidHelpers.dp(ctx, 1.5f));
        ImageView checkIv = new ImageView(ctx);
        checkIv.setImageDrawable(UiVectorIcons.checkIcon(p.tokens.onAccentText));
        int icPx = AndroidHelpers.dp(ctx, iconDp);
        checkCircle.addView(checkIv, new FrameLayout.LayoutParams(icPx, icPx, Gravity.CENTER));
        return checkCircle;
    }

    private static int indexOfString(String[] arr, String target) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(target)) return i;
        }
        return 0;
    }

    private static void addPhotoActionRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            LinearLayout container,
            String pickLabel,
            String clearLabel,
            boolean hasPhoto,
            Runnable onPick,
            Runnable onClear) {
        LinearLayout photoActions = new LinearLayout(activity);
        photoActions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams paLp = UiSheetComponents.matchWrap();
        paLp.topMargin = AndroidHelpers.dp(activity, 10);

        TextView pickBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, pickLabel, UiSheetComponents.BUTTON_SECONDARY);
        pickBtn.setOnClickListener(v -> onPick.run());

        if (hasPhoto) {
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 40), 1f);
            p1.setMarginEnd(AndroidHelpers.dp(activity, 8));
            photoActions.addView(pickBtn, p1);

            TextView clearBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, clearLabel, UiSheetComponents.BUTTON_DANGER);
            clearBtn.setOnClickListener(v -> onClear.run());
            photoActions.addView(clearBtn, new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 40), 1f));
        } else {
            photoActions.addView(pickBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 40)));
        }
        container.addView(photoActions, paLp);
    }

    /**
     * Draws a stylized Telegram default chat wallpaper preview without touching Telegram's shared
     * {@code MotionBackgroundDrawable} instance.
     */
    private static void drawTelegramDefaultMock(
            Canvas canvas, int w, int h, boolean isDark, boolean amoled, float density) {
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int[] stops = isDark
                ? (amoled ? new int[]{0xFF040608, 0xFF080D14, 0xFF030507}
                          : new int[]{0xFF16212E, 0xFF1E2D3D, 0xFF131C27})
                : new int[]{0xFFD4E6C5, 0xFFBCE0CC, 0xFFE3ECBA};
        bgPaint.setShader(new LinearGradient(
                0f, 0f, w, h, stops, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, bgPaint);

        Paint doodle = new Paint(Paint.ANTI_ALIAS_FLAG);
        doodle.setStyle(Paint.Style.STROKE);
        doodle.setStrokeWidth(Math.max(1f, 1.1f * density));
        doodle.setColor(isDark
                ? (amoled ? 0x16FFFFFF : 0x1C94A3B8)
                : 0x24557A5C);
        float step = Math.max(14f * density, Math.min(w, h) * 0.28f);
        int cols = (int) (w / step) + 2;
        int rows = (int) (h / step) + 2;
        for (int r = 0; r < rows; r++) {
            float ox = (r & 1) == 1 ? step * 0.5f : 0f;
            for (int c = 0; c < cols; c++) {
                float cx = c * step + ox;
                float cy = r * step + step * 0.35f;
                float rad = step * 0.22f;
                if (((r + c) & 1) == 0) {
                    canvas.drawCircle(cx, cy, rad, doodle);
                } else {
                    canvas.drawRoundRect(
                            cx - rad, cy - rad * 0.72f, cx + rad, cy + rad * 0.72f,
                            rad * 0.45f, rad * 0.45f, doodle);
                }
            }
        }
    }

    /** Draws a crisp vector landscape illustration for the Photo tile before a photo is picked. */
    private static void drawPhotoPlaceholder(Canvas canvas, int w, int h, ColorTokens tokens, boolean isDark, float d) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int bgTop = ContrastGuard.blend(isDark ? 0xFF1A2232 : 0xFFEAF0FA, tokens.accentBlue, isDark ? 0.16f : 0.12f);
        int bgBot = ContrastGuard.blend(isDark ? 0xFF131926 : 0xFFF4F7FC, tokens.accentSecondary, isDark ? 0.14f : 0.10f);
        p.setShader(new LinearGradient(0f, 0f, 0f, h, bgTop, bgBot, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, p);

        p.setShader(null);
        int hillBack = ContrastGuard.withAlpha(tokens.accentSecondary, isDark ? 72 : 52);
        int hillFront = ContrastGuard.withAlpha(tokens.accentBlue, isDark ? 96 : 68);
        Path mountain = new Path();
        mountain.moveTo(0f, h);
        mountain.lineTo(w * 0.34f, h * 0.48f);
        mountain.lineTo(w * 0.68f, h);
        mountain.close();
        p.setColor(hillFront);
        canvas.drawPath(mountain, p);

        mountain.reset();
        mountain.moveTo(w * 0.38f, h);
        mountain.lineTo(w * 0.72f, h * 0.56f);
        mountain.lineTo(w, h);
        mountain.close();
        p.setColor(hillBack);
        canvas.drawPath(mountain, p);

        p.setColor(ContrastGuard.withAlpha(tokens.accentBlue, isDark ? 165 : 135));
        canvas.drawCircle(w * 0.74f, h * 0.28f, Math.max(3f * d, Math.min(w, h) * 0.11f), p);
    }

    /**
     * Miniature visual tile preview for each wallpaper mode ({@code Off}, {@code Telegram},
     * {@code Gradient}, {@code Pattern}, {@code Photo}).
     */
    private static final class WallpaperThumbView extends View {
        private final String mode;
        private final ColorTokens tokens;
        private final AtmospherePack pack;
        private final boolean isDark;
        private final boolean amoled;
        private final Bitmap[] photoHolder;
        private final float d;
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();
        private final Path clipPath = new Path();
        private final RectF rect = new RectF();
        private int lastW = -1;
        private int lastH = -1;

        WallpaperThumbView(
                Context ctx,
                String mode,
                ColorTokens tokens,
                AtmospherePack pack,
                boolean isDark,
                boolean amoled,
                Bitmap[] photoHolder) {
            super(ctx);
            this.mode = mode;
            this.tokens = tokens;
            this.pack = pack;
            this.isDark = isDark;
            this.amoled = amoled;
            this.photoHolder = photoHolder;
            this.d = ctx.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float radius = Math.min(9f * d, Math.min(w, h) * 0.28f);
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                rect.set(0f, 0f, w, h);
                clipPath.reset();
                clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
            }

            int sc = canvas.save();
            canvas.clipPath(clipPath);
            if (DesignConfig.MAIN_WALLPAPER_OFF.equals(mode)) {
                shapePaint.setStyle(Paint.Style.FILL);
                shapePaint.setColor(isDark ? (amoled ? 0xFF0A0C10 : 0xFF1B212E) : 0xFFEAEEF5);
                canvas.drawRect(0f, 0f, w, h, shapePaint);
                shapePaint.setStyle(Paint.Style.STROKE);
                shapePaint.setStrokeWidth(Math.max(1.2f, 1.5f * d));
                shapePaint.setStrokeCap(Paint.Cap.ROUND);
                shapePaint.setColor(ContrastGuard.withAlpha(tokens.textTertiary, 160));
                float pad = Math.min(w, h) * 0.28f;
                canvas.drawLine(pad, h - pad, w - pad, pad, shapePaint);
            } else if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode)) {
                drawTelegramDefaultMock(canvas, w, h, isDark, amoled, d);
            } else if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) {
                Bitmap bmp = (photoHolder != null) ? photoHolder[0] : null;
                if (bmp != null && !bmp.isRecycled()) {
                    WallpaperRenderer.drawCenterCroppedBitmap(canvas, bmp, w, h, bitmapPaint, matrix);
                } else {
                    drawPhotoPlaceholder(canvas, w, h, tokens, isDark, d);
                }
            } else {
                WallpaperRenderer.drawWallpaperPreview(
                        canvas, w, h, mode, null, tokens, pack, isDark, amoled, bitmapPaint, matrix);
            }
            canvas.restoreToCount(sc);

            // Subtle inner hairline frame so light thumbnails stay distinct against light tiles
            shapePaint.setStyle(Paint.Style.STROKE);
            shapePaint.setStrokeWidth(Math.max(1f, 0.75f * d));
            shapePaint.setColor(isDark ? 0x24FFFFFF : 0x180F172A);
            canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, radius, radius, shapePaint);
        }
    }

    /**
     * Live interactive wallpaper preview banner. Keeps the wallpaper layer separated from the
     * miniature Telegram UI chrome so Android 12+ {@link RenderEffect} blur only blurs the
     * wallpaper while bubbles/chat rows and live tint/dim overlays stay razor-sharp at 60fps.
     */
    private static final class WallpaperPreviewBanner extends FrameLayout {
        private final UiDesign.Palette palette;
        private final boolean isDark;
        private final boolean amoled;
        private final AtmospherePack pack;
        private final String chatMode;
        private final String mainMode;
        private final String mainEffectiveMode;
        private final Bitmap[] chatPhotoHolder;
        private final Bitmap[] mainPhotoHolder;
        private final float d;

        final View backdropView;
        private final View foregroundView;
        private final TextView statusPill;

        private int scope;
        private boolean chatTint;
        private int chatDim;
        private boolean mainTint;
        private int mainDim;
        private int mainBlur;

        WallpaperPreviewBanner(
                Context ctx,
                UiDesign.Palette palette,
                Typeface mediumTf,
                boolean rtl,
                boolean isDark,
                boolean amoled,
                AtmospherePack pack,
                String chatMode,
                String mainMode,
                String mainEffectiveMode,
                boolean chatTint,
                int chatDim,
                boolean mainTint,
                int mainDim,
                int mainBlur,
                int initialScope,
                Bitmap[] chatPhotoHolder,
                Bitmap[] mainPhotoHolder) {
            super(ctx);
            this.palette = palette;
            this.isDark = isDark;
            this.amoled = amoled;
            this.pack = pack;
            this.chatMode = chatMode;
            this.mainMode = mainMode;
            this.mainEffectiveMode = mainEffectiveMode;
            this.chatTint = chatTint;
            this.chatDim = chatDim;
            this.mainTint = mainTint;
            this.mainDim = mainDim;
            this.mainBlur = mainBlur;
            this.scope = initialScope;
            this.chatPhotoHolder = chatPhotoHolder;
            this.mainPhotoHolder = mainPhotoHolder;
            this.d = ctx.getResources().getDisplayMetrics().density;

            final float radius = AndroidHelpers.dp(ctx, palette.cardRadiusDp);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });

            this.backdropView = new BackdropView(ctx);
            addView(backdropView, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            this.foregroundView = new ForegroundChromeView(ctx);
            addView(foregroundView, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            this.statusPill = new TextView(ctx);
            statusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            statusPill.setTypeface(mediumTf);
            statusPill.setSingleLine(true);
            statusPill.setEllipsize(TextUtils.TruncateAt.END);
            statusPill.setTextColor(palette.textPrimary);
            statusPill.setPadding(
                    AndroidHelpers.dp(ctx, 9), AndroidHelpers.dp(ctx, 3.5f),
                    AndroidHelpers.dp(ctx, 9), AndroidHelpers.dp(ctx, 3.5f));
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(AndroidHelpers.dp(ctx, 10));
            pillBg.setColor(ContrastGuard.withAlpha(
                    palette.light ? 0xFFFFFFFF : 0xFF0F141E, palette.light ? 216 : 196));
            pillBg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.75f)), palette.cardBorderTop);
            statusPill.setBackground(pillBg);

            LayoutParams pillLp = new LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            int pm = AndroidHelpers.dp(ctx, 10);
            pillLp.setMargins(pm, pm, pm, pm);
            addView(statusPill, pillLp);

            // Crisp outer border overlay matching Design Studio cards
            View borderOverlay = new View(ctx);
            GradientDrawable borderBg = new GradientDrawable();
            borderBg.setColor(Color.TRANSPARENT);
            borderBg.setCornerRadius(radius);
            borderBg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.9f)), palette.cardBorderTop);
            borderOverlay.setBackground(borderBg);
            addView(borderOverlay, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            syncPreviewVisuals();
        }

        void setScope(int newScope) {
            this.scope = newScope == SCOPE_MAIN ? SCOPE_MAIN : SCOPE_CHAT;
            syncPreviewVisuals();
        }

        void setChatTint(boolean tint) {
            this.chatTint = tint;
            syncPreviewVisuals();
        }

        void setChatDim(int dim) {
            this.chatDim = dim;
            syncPreviewVisuals();
        }

        void setMainTint(boolean tint) {
            this.mainTint = tint;
            syncPreviewVisuals();
        }

        void setMainDim(int dim) {
            this.mainDim = dim;
            syncPreviewVisuals();
        }

        void setMainBlur(int blur) {
            this.mainBlur = blur;
            syncPreviewVisuals();
        }

        private String activeEffectiveMode() {
            return scope == SCOPE_MAIN ? mainEffectiveMode : chatMode;
        }

        private Bitmap activePhoto() {
            if (scope == SCOPE_CHAT) {
                return chatPhotoHolder != null ? chatPhotoHolder[0] : null;
            }
            if (DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(mainMode)) {
                return chatPhotoHolder != null ? chatPhotoHolder[0] : null;
            }
            return mainPhotoHolder != null ? mainPhotoHolder[0] : null;
        }

        private void syncPreviewVisuals() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                boolean shouldBlur = scope == SCOPE_MAIN && mainEffectiveMode != null && mainBlur > 0;
                if (shouldBlur) {
                    float blurPx = Math.max(1f, mainBlur * 0.65f * d);
                    backdropView.setRenderEffect(
                            RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP));
                } else {
                    backdropView.setRenderEffect(null);
                }
            }
            statusPill.setText(formatStatusPill());
            backdropView.invalidate();
            foregroundView.invalidate();
        }

        private String formatStatusPill() {
            String baseLabel;
            int dimVal;
            int blurVal;
            if (scope == SCOPE_CHAT) {
                baseLabel = labelForChatMode(chatMode);
                dimVal = chatDim;
                blurVal = 0;
            } else {
                baseLabel = labelForMainMode(mainMode);
                dimVal = mainEffectiveMode != null ? mainDim : 0;
                blurVal = mainEffectiveMode != null ? mainBlur : 0;
            }
            StringBuilder sb = new StringBuilder(baseLabel);
            if (dimVal > 0) {
                sb.append(" \u00B7 ").append(dimVal).append('%');
            }
            if (blurVal > 0) {
                sb.append(" \u00B7 ").append(blurVal).append("px");
            }
            return sb.toString();
        }

        private static String labelForChatMode(String mode) {
            if (DesignConfig.WALLPAPER_MODE_GRADIENT.equals(mode)) {
                return Translator.get(Keys.DesignChatWallpaperGradient);
            }
            if (DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode)) {
                return Translator.get(Keys.DesignChatWallpaperPattern);
            }
            if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) {
                return Translator.get(Keys.DesignChatWallpaperImage);
            }
            return Translator.get(Keys.DesignChatWallpaperTelegram);
        }

        private static String labelForMainMode(String mode) {
            if (DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(mode)) {
                return Translator.get(Keys.DesignMainWallpaperSameAsChat);
            }
            if (DesignConfig.MAIN_WALLPAPER_GRADIENT.equals(mode)) {
                return Translator.get(Keys.DesignMainWallpaperGradient);
            }
            if (DesignConfig.MAIN_WALLPAPER_PATTERN.equals(mode)) {
                return Translator.get(Keys.DesignMainWallpaperPattern);
            }
            if (DesignConfig.MAIN_WALLPAPER_IMAGE.equals(mode)) {
                return Translator.get(Keys.DesignMainWallpaperImage);
            }
            return Translator.get(Keys.DesignMainWallpaperOff);
        }

        private final class BackdropView extends View {
            private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Matrix matrix = new Matrix();

            BackdropView(Context ctx) {
                super(ctx);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;

                String eff = activeEffectiveMode();
                if (eff == null) {
                    fillPaint.setColor(isDark ? (amoled ? 0xFF000000 : 0xFF141820) : 0xFFF2F4F8);
                    canvas.drawRect(0f, 0f, w, h, fillPaint);
                    return;
                }
                if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(eff)) {
                    drawTelegramDefaultMock(canvas, w, h, isDark, amoled, d);
                    return;
                }
                if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(eff)) {
                    Bitmap photo = activePhoto();
                    if (photo != null && !photo.isRecycled()) {
                        WallpaperRenderer.drawCenterCroppedBitmap(canvas, photo, w, h, bitmapPaint, matrix);
                    } else {
                        drawPhotoPlaceholder(canvas, w, h, palette.tokens, isDark, d);
                    }
                    return;
                }
                WallpaperRenderer.drawWallpaperPreview(
                        canvas, w, h, eff, null, palette.tokens, pack, isDark, amoled, bitmapPaint, matrix);
            }
        }

        private final class ForegroundChromeView extends View {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint washPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF rect = new RectF();

            ForegroundChromeView(Context ctx) {
                super(ctx);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;

                String eff = activeEffectiveMode();
                boolean wantTint = eff != null
                        && WallpaperRenderer.isTintApplicable(eff)
                        && (scope == SCOPE_MAIN ? mainTint : chatTint);
                int dimVal = eff != null ? (scope == SCOPE_MAIN ? mainDim : chatDim) : 0;

                // 1. Live Color Tint Wash (matching ChatWallpaperMoodOverlay / MainWallpaperEngine)
                if (wantTint) {
                    int baseRgb = WallpaperRenderer.resolveTintWashColor(palette.tokens.accentSeed, isDark);
                    int topA = amoled ? 14 : (isDark ? 42 : 28);
                    int midA = amoled ? 8 : (isDark ? 22 : 14);
                    int botA = amoled ? 12 : (isDark ? 34 : 24);
                    washPaint.setShader(new LinearGradient(
                            0f, 0f, w, h,
                            new int[]{
                                    ContrastGuard.withAlpha(baseRgb, topA),
                                    ContrastGuard.withAlpha(baseRgb, midA),
                                    ContrastGuard.withAlpha(baseRgb, botA)
                            },
                            new float[]{0f, 0.5f, 1f},
                            Shader.TileMode.CLAMP));
                    canvas.drawRect(0f, 0f, w, h, washPaint);
                }

                // 2. Live Dimming Scrim
                if (dimVal > 0) {
                    int scrimRgb = WallpaperRenderer.resolveDimScrimColor(isDark, amoled);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(ContrastGuard.withAlpha(scrimRgb, Math.round(dimVal * 2.55f)));
                    canvas.drawRect(0f, 0f, w, h, paint);
                }

                // 3. Miniature Telegram UI Foreground (Chat Bubbles vs Main Screen Dialog Rows)
                if (scope == SCOPE_CHAT) {
                    drawMiniChatChrome(canvas, w, h);
                } else {
                    drawMiniMainListChrome(canvas, w, h);
                }
            }

            private void drawMiniChatChrome(Canvas canvas, int w, int h) {
                float padH = 14f * d;
                int inBubbleBg = isDark
                        ? (amoled ? 0xEE141820 : 0xEB202938)
                        : 0xF5FFFFFF;
                int outBubbleBg = isDark
                        ? ContrastGuard.blend(0xFF1A2232, palette.accentBlue, 0.42f)
                        : ContrastGuard.blend(0xFFFFFFFF, palette.accentBlue, 0.24f);
                int inLinePrimary = ContrastGuard.withAlpha(isDark ? 0xFFF1F5F9 : 0xFF0F172A, 120);
                int inLineMuted = ContrastGuard.withAlpha(isDark ? 0xFF94A3B8 : 0xFF64748B, 96);
                int outLinePrimary = ContrastGuard.withAlpha(isDark ? 0xFFFFFFFF : 0xFF0F172A, isDark ? 185 : 132);
                int outLineMuted = ContrastGuard.withAlpha(isDark ? 0xFFE2E8F0 : 0xFF334155, isDark ? 120 : 96);

                // Incoming message bubble (top-left)
                float inTop = 22f * d;
                float inW = Math.min(w * 0.56f, 184f * d);
                float inH = 38f * d;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(inBubbleBg);
                rect.set(padH, inTop, padH + inW, inTop + inH);
                canvas.drawRoundRect(rect, 12f * d, 12f * d, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, 0.7f * d));
                paint.setColor(isDark ? 0x1EFFFFFF : 0x140F172A);
                canvas.drawRoundRect(rect, 12f * d, 12f * d, paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(inLinePrimary);
                rect.set(padH + 10f * d, inTop + 10f * d, padH + inW - 22f * d, inTop + 16f * d);
                canvas.drawRoundRect(rect, 3f * d, 3f * d, paint);
                paint.setColor(inLineMuted);
                rect.set(padH + 10f * d, inTop + 21f * d, padH + inW * 0.56f, inTop + 26.5f * d);
                canvas.drawRoundRect(rect, 2.75f * d, 2.75f * d, paint);

                // Outgoing message bubble (middle-right)
                float outTop = inTop + inH + 10f * d;
                float outW = Math.min(w * 0.54f, 178f * d);
                float outH = 38f * d;
                float outLeft = w - padH - outW;
                paint.setColor(outBubbleBg);
                rect.set(outLeft, outTop, w - padH, outTop + outH);
                canvas.drawRoundRect(rect, 12f * d, 12f * d, paint);

                paint.setColor(outLinePrimary);
                rect.set(outLeft + 10f * d, outTop + 10f * d, w - padH - 18f * d, outTop + 16f * d);
                canvas.drawRoundRect(rect, 3f * d, 3f * d, paint);
                paint.setColor(outLineMuted);
                rect.set(outLeft + 10f * d, outTop + 21f * d, outLeft + outW * 0.52f, outTop + 26.5f * d);
                canvas.drawRoundRect(rect, 2.75f * d, 2.75f * d, paint);
                // Small accent read dot
                paint.setColor(isDark ? 0xCCFFFFFF : palette.accentBlue);
                canvas.drawCircle(w - padH - 11f * d, outTop + 26f * d, 2.6f * d, paint);

                // Bottom composer capsule
                float barH = 24f * d;
                float barTop = h - padH * 0.85f - barH;
                float sendSize = barH;
                paint.setColor(isDark ? (amoled ? 0xD812161E : 0xD81B2331) : 0xE8FFFFFF);
                rect.set(padH, barTop, w - padH - sendSize - 7f * d, barTop + barH);
                canvas.drawRoundRect(rect, barH * 0.5f, barH * 0.5f, paint);
                paint.setColor(inLineMuted);
                rect.set(padH + 12f * d, barTop + 9.5f * d, padH + 86f * d, barTop + 14.5f * d);
                canvas.drawRoundRect(rect, 2.5f * d, 2.5f * d, paint);

                paint.setColor(palette.accentBlue);
                canvas.drawCircle(w - padH - sendSize * 0.5f, barTop + sendSize * 0.5f, sendSize * 0.48f, paint);
            }

            private void drawMiniMainListChrome(Canvas canvas, int w, int h) {
                float padH = 12f * d;
                float top = 34f * d;
                float bottom = h - 10f * d;
                float rowH = (bottom - top) / 3f;

                int plateBg = isDark
                        ? (amoled ? 0xA80B0E14 : 0xB4161D2A)
                        : 0xC8FFFFFF;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(plateBg);
                rect.set(padH, top, w - padH, bottom);
                canvas.drawRoundRect(rect, 12f * d, 12f * d, paint);

                int[] avatarColors = {
                        palette.accentBlue,
                        palette.tokens.accentSecondary,
                        0xFF10B981
                };
                float[] nameRatios = {0.42f, 0.34f, 0.48f};
                float[] subRatios = {0.62f, 0.54f, 0.44f};
                int nameColor = ContrastGuard.withAlpha(isDark ? 0xFFF8FAFC : 0xFF0F172A, 150);
                int subColor = ContrastGuard.withAlpha(isDark ? 0xFFCBD5E1 : 0xFF475569, 98);
                int dividerColor = isDark ? 0x1EFFFFFF : 0x160F172A;

                for (int i = 0; i < 3; i++) {
                    float ry = top + i * rowH;
                    float cy = ry + rowH * 0.5f;
                    float avR = Math.min(11f * d, rowH * 0.34f);
                    float avCx = padH + 12f * d + avR;
                    paint.setColor(ContrastGuard.withAlpha(avatarColors[i], isDark ? 215 : 205));
                    canvas.drawCircle(avCx, cy, avR, paint);

                    float textLeft = avCx + avR + 9f * d;
                    float availW = (w - padH - 14f * d) - textLeft;
                    paint.setColor(nameColor);
                    rect.set(textLeft, cy - 6.5f * d, textLeft + availW * nameRatios[i], cy - 1.2f * d);
                    canvas.drawRoundRect(rect, 2.6f * d, 2.6f * d, paint);

                    paint.setColor(subColor);
                    rect.set(textLeft, cy + 2f * d, textLeft + availW * subRatios[i], cy + 6.5f * d);
                    canvas.drawRoundRect(rect, 2.2f * d, 2.2f * d, paint);

                    // Time chip on right
                    rect.set(w - padH - 28f * d, cy - 5.5f * d, w - padH - 10f * d, cy - 1.5f * d);
                    canvas.drawRoundRect(rect, 2f * d, 2f * d, paint);

                    if (i < 2) {
                        paint.setColor(dividerColor);
                        canvas.drawRect(textLeft, ry + rowH - 0.7f * d, w - padH - 8f * d, ry + rowH, paint);
                    }
                }

                // Floating mini compose FAB in bottom-right
                float fabR = 12.5f * d;
                paint.setColor(palette.accentBlue);
                canvas.drawCircle(w - padH - 16f * d, bottom - 15f * d, fabR, paint);
                paint.setColor(palette.tokens.onAccentText);
                paint.setStrokeWidth(Math.max(1.5f, 1.8f * d));
                paint.setStrokeCap(Paint.Cap.ROUND);
                float fx = w - padH - 16f * d;
                float fy = bottom - 15f * d;
                float half = 4.2f * d;
                canvas.drawLine(fx - half, fy, fx + half, fy, paint);
                canvas.drawLine(fx, fy - half, fx, fy + half, paint);
            }
        }
    }
}
