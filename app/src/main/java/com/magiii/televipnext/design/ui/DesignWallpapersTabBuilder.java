package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperConfig;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperStorage;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

/**
 * Tab 2 ("Wallpapers") builder extracted from {@link DesignStudioSheet}.
 * Separates Chat Background and Main Screen Wallpaper into two focused cards.
 */
final class DesignWallpapersTabBuilder {

    private DesignWallpapersTabBuilder() {}

    static void populateWallpapersTab(
            final Activity activity,
            final LinearLayout page,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final Runnable notifyAndRebind,
            final java.util.function.Consumer<String> showSheetToast,
            final java.util.function.BooleanSupplier isSheetShowing,
            final UiSheetScope ui) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();

        // 1. Chat Background Card
        LinearLayout chatCard = UiSheetComponents.createCard(activity, p);
        String currentWpMode = DesignConfig.normalizeWallpaperMode(cfg.telegramChatWallpaperMode);
        String[] wpModes = {
                DesignConfig.WALLPAPER_MODE_TELEGRAM,
                DesignConfig.WALLPAPER_MODE_GRADIENT,
                DesignConfig.WALLPAPER_MODE_PATTERN,
                DesignConfig.WALLPAPER_MODE_IMAGE
        };
        String[] wpLabels = {
                Translator.get(Keys.DesignChatWallpaperTelegram),
                Translator.get(Keys.DesignChatWallpaperGradient),
                Translator.get(Keys.DesignChatWallpaperPattern),
                Translator.get(Keys.DesignChatWallpaperImage)
        };
        int wpSelectedIdx = indexOfString(wpModes, currentWpMode);
        chatCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                Color.rgb(99, 102, 241), UiVectorIcons.ICON_MEDIA,
                Translator.get(DesignStudioSheet.OPT_CHAT_WALLPAPER_MODE.titleKey),
                wpLabels[wpSelectedIdx]));
        chatCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout wpWrap = new LinearLayout(activity);
        wpWrap.setOrientation(LinearLayout.VERTICAL);
        wpWrap.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));

        final Runnable pickCustomChatPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = WallpaperStorage.saveChatWallpaperFromUri(activity, uri);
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

        UiSheetComponents.ChipGridRow wpGrid = UiSheetComponents.addChipGridRow(
                activity, p, mediumTf, rtl, wpWrap, null, wpLabels, new int[]{2, 2},
                () -> wpSelectedIdx,
                idx -> {
                    String modeVal = wpModes[idx];
                    if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(modeVal)
                            && !WallpaperStorage.hasChatWallpaper(activity)) {
                        pickCustomChatPhoto.run();
                        return;
                    }
                    if (!modeVal.equals(DesignConfig.getState().telegramChatWallpaperMode)) {
                        DesignConfig.setTelegramChatWallpaperMode(modeVal);
                        notifyAndRebind.run();
                    }
                },
                false);
        wpGrid.container.setPadding(0, 0, 0, 0);

        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(currentWpMode)) {
            addPhotoActionRow(activity, p, mediumTf, wpWrap,
                    Translator.get(Keys.DesignChatWallpaperPickImage),
                    Translator.get(Keys.DesignChatWallpaperClearImage),
                    WallpaperStorage.hasChatWallpaper(activity),
                    pickCustomChatPhoto,
                    () -> {
                        WallpaperStorage.clearChatWallpaper(activity);
                        DesignConfig.update(s -> {
                            s.telegramChatWallpaperImageVer = System.currentTimeMillis();
                            s.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
                        });
                        notifyAndRebind.run();
                    });
        }
        chatCard.addView(wpWrap);
        ui.bind(wpWrap, DesignStudioSheet.OPT_CHAT_WALLPAPER_MODE);

        ui.toggle(
                chatCard,
                DesignStudioSheet.OPT_CHAT_WALLPAPER_TINT,
                () -> DesignConfig.getState().telegramChatWallpaperTint,
                DesignConfig::setTelegramChatWallpaperTint,
                null,
                true);

        ui.slider(
                chatCard, DesignStudioSheet.OPT_CHAT_WALLPAPER_DIM,
                0, 75, 5, cfg.telegramChatWallpaperDim,
                v -> v + "%",
                (v, fromUser, finished) -> {
                    if (finished) {
                        DesignConfig.setTelegramChatWallpaperDim(v);
                    }
                },
                true);

        boolean customChatWp = !DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(currentWpMode);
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
        page.addView(chatCard, UiSheetComponents.matchWrap());

        // 2. Main Screen Wallpaper Card
        LinearLayout mainCard = UiSheetComponents.createCard(activity, p);
        String currentMainMode = DesignConfig.normalizeMainWallpaperMode(cfg.telegramMainWallpaperMode);
        String[] mwModes = {
                DesignConfig.MAIN_WALLPAPER_OFF,
                DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT,
                DesignConfig.MAIN_WALLPAPER_GRADIENT,
                DesignConfig.MAIN_WALLPAPER_PATTERN,
                DesignConfig.MAIN_WALLPAPER_IMAGE
        };
        String[] mwLabels = {
                Translator.get(Keys.DesignMainWallpaperOff),
                Translator.get(Keys.DesignMainWallpaperSameAsChat),
                Translator.get(Keys.DesignMainWallpaperGradient),
                Translator.get(Keys.DesignMainWallpaperPattern),
                Translator.get(Keys.DesignMainWallpaperImage)
        };
        int mwSelectedIdx = indexOfString(mwModes, currentMainMode);
        mainCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_UI,
                Translator.get(DesignStudioSheet.OPT_MAIN_WALLPAPER_MODE.titleKey),
                mwLabels[mwSelectedIdx]));
        mainCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout mwWrap = new LinearLayout(activity);
        mwWrap.setOrientation(LinearLayout.VERTICAL);
        mwWrap.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));

        final Runnable pickCustomMainPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = WallpaperStorage.saveMainWallpaperFromUri(activity, uri);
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

        UiSheetComponents.ChipGridRow mwGrid = UiSheetComponents.addChipGridRow(
                activity, p, mediumTf, rtl, mwWrap, null, mwLabels, new int[]{2, 3},
                () -> mwSelectedIdx,
                idx -> {
                    String modeVal = mwModes[idx];
                    if (DesignConfig.MAIN_WALLPAPER_IMAGE.equals(modeVal)
                            && !WallpaperStorage.hasMainWallpaper(activity)) {
                        pickCustomMainPhoto.run();
                        return;
                    }
                    if (!modeVal.equals(DesignConfig.getState().telegramMainWallpaperMode)) {
                        DesignConfig.setTelegramMainWallpaperMode(modeVal);
                        notifyAndRebind.run();
                    }
                },
                false);
        mwGrid.container.setPadding(0, 0, 0, 0);

        if (DesignConfig.MAIN_WALLPAPER_IMAGE.equals(currentMainMode)) {
            addPhotoActionRow(activity, p, mediumTf, mwWrap,
                    Translator.get(Keys.DesignMainWallpaperPickImage),
                    Translator.get(Keys.DesignMainWallpaperClearImage),
                    WallpaperStorage.hasMainWallpaper(activity),
                    pickCustomMainPhoto,
                    () -> {
                        WallpaperStorage.clearMainWallpaper(activity);
                        DesignConfig.update(s -> {
                            s.telegramMainWallpaperImageVer = System.currentTimeMillis();
                            s.telegramMainWallpaperMode = DesignConfig.MAIN_WALLPAPER_OFF;
                        });
                        notifyAndRebind.run();
                    });
        }
        mainCard.addView(mwWrap);
        ui.bind(mwWrap, DesignStudioSheet.OPT_MAIN_WALLPAPER_MODE);

        boolean mainEnabled = !DesignConfig.MAIN_WALLPAPER_OFF.equals(currentMainMode);
        LinearLayout mainControlsWrap = new LinearLayout(activity);
        mainControlsWrap.setOrientation(LinearLayout.VERTICAL);
        ui.toggle(
                mainControlsWrap,
                DesignStudioSheet.OPT_MAIN_WALLPAPER_TINT,
                () -> DesignConfig.getState().telegramMainWallpaperTint,
                DesignConfig::setTelegramMainWallpaperTint,
                null,
                true);

        ui.slider(
                mainControlsWrap, DesignStudioSheet.OPT_MAIN_WALLPAPER_DIM,
                0, 85, 5, cfg.telegramMainWallpaperDim,
                v -> v + "%",
                (v, fromUser, finished) -> {
                    if (finished) {
                        DesignConfig.setTelegramMainWallpaperDim(v);
                    }
                },
                true);

        ui.slider(
                mainControlsWrap, DesignStudioSheet.OPT_MAIN_WALLPAPER_BLUR,
                0, 25, 1, cfg.telegramMainWallpaperBlur,
                String::valueOf,
                (v, fromUser, finished) -> {
                    if (finished) {
                        DesignConfig.setTelegramMainWallpaperBlur(v);
                    }
                },
                true);
        mainControlsWrap.setAlpha(mainEnabled ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(mainControlsWrap, mainEnabled);
        mainCard.addView(mainControlsWrap, UiSheetComponents.matchWrap());
        page.addView(mainCard, UiSheetComponents.topMarginLp(activity, 12));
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
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f);
            p1.setMarginEnd(AndroidHelpers.dp(activity, 8));
            photoActions.addView(pickBtn, p1);

            TextView clearBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, clearLabel, UiSheetComponents.BUTTON_DANGER);
            clearBtn.setOnClickListener(v -> onClear.run());
            photoActions.addView(clearBtn, new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f));
        } else {
            photoActions.addView(pickBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42)));
        }
        container.addView(photoActions, paLp);
    }
}
