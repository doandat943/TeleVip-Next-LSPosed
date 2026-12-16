package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.design.tokens.PaletteSource;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperConfig;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperStorage;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Dedicated 2-tab bottom sheet for TeleVip Next's 3-Axis Design &amp; Atmosphere Studio:
 * <ul>
 *     <li><b>Tab 1 — Style &amp; Colors:</b> 2x2 live Surface Material gallery, 2x2 Color Palette
 *         source selector with named Curated Preset / Custom Theme swatches, Telegram Live Theme
 *         &amp; Wallpaper controls, AMOLED Pure Black toggle, and Custom Theme Studio launcher.</li>
 *     <li><b>Tab 2 — Atmosphere:</b> delegated to {@link DesignAtmosphereTabBuilder} with live
 *         preview banner, Off / Auto Seasonal controls, 2-column grid of all 8 Cultural &amp;
 *         Holiday packs, Particle Intensity slider, Reduce Motion toggle, and Telegram overlays.</li>
 * </ul>
 * Re-themes itself in place via {@link UiBottomSheet#retheme(UiDesign.Palette)} with zero flicker
 * or scroll jump whenever Material, Palette, or Atmosphere changes.
 */
public final class DesignStudioSheet {

    public static final int TAB_STYLE = 0;
    public static final int TAB_ATMOSPHERE = 1;

    private static final UiOptionSpec OPT_SURFACE_MATERIAL =
            UiOptionSpec.of("SurfaceMaterial", Keys.DesignSurfaceMaterial);
    private static final UiOptionSpec OPT_PALETTE_SOURCE =
            UiOptionSpec.of("PaletteSource", Keys.DesignPaletteSource);
    private static final UiOptionSpec OPT_APPLY_THEME_TO_TELEGRAM =
            UiOptionSpec.of("ApplyThemeToTelegram", Keys.DesignApplyThemeToTelegram, Keys.DesignApplyThemeToTelegramDesc);
    private static final UiOptionSpec OPT_TELEGRAM_ACCENTS =
            UiOptionSpec.of("TelegramAccents", Keys.DesignTelegramAccents, Keys.DesignTelegramAccentsDesc);
    private static final UiOptionSpec OPT_TELEGRAM_SURFACES =
            UiOptionSpec.of("TelegramSurfaces", Keys.DesignTelegramSurfaces, Keys.DesignTelegramSurfacesDesc);
    private static final UiOptionSpec OPT_TELEGRAM_BUBBLES =
            UiOptionSpec.of("TelegramBubbles", Keys.DesignTelegramBubbles, Keys.DesignTelegramBubblesDesc);
    private static final UiOptionSpec OPT_AMOLED_BLACK =
            UiOptionSpec.of("AmoledBlack", Keys.DesignAmoledBlack, Keys.DesignAmoledBlackDesc);
    private static final UiOptionSpec OPT_CHAT_WALLPAPER_MODE =
            UiOptionSpec.of("ChatWallpaperMode", Keys.DesignChatWallpaperMode);
    private static final UiOptionSpec OPT_CHAT_WALLPAPER_TINT =
            UiOptionSpec.of("ChatWallpaperTint", Keys.DesignChatWallpaperTint, Keys.DesignChatWallpaperTintDesc);
    private static final UiOptionSpec OPT_CHAT_WALLPAPER_DIM =
            UiOptionSpec.of("ChatWallpaperDim", Keys.DesignChatWallpaperDim);
    private static final UiOptionSpec OPT_WALLPAPER_OVERRIDE_GROUP_THEMES =
            UiOptionSpec.of("WallpaperOverrideGroupThemes", Keys.DesignWallpaperOverrideGroupThemes, Keys.DesignWallpaperOverrideGroupThemesDesc);
    private static final UiOptionSpec OPT_MAIN_WALLPAPER_MODE =
            UiOptionSpec.of("MainWallpaperMode", Keys.DesignMainWallpaperMode);
    private static final UiOptionSpec OPT_MAIN_WALLPAPER_TINT =
            UiOptionSpec.of("MainWallpaperTint", Keys.DesignMainWallpaperTint, Keys.DesignMainWallpaperTintDesc);
    private static final UiOptionSpec OPT_MAIN_WALLPAPER_DIM =
            UiOptionSpec.of("MainWallpaperDim", Keys.DesignMainWallpaperDim);
    private static final UiOptionSpec OPT_MAIN_WALLPAPER_BLUR =
            UiOptionSpec.of("MainWallpaperBlur", Keys.DesignMainWallpaperBlur);
    private static final UiOptionSpec OPT_CUSTOM_STUDIO_OPEN =
            UiOptionSpec.of("CustomStudioOpen", Keys.DesignCustomStudioOpen, Keys.DesignCustomStudioOpenDesc);
    private static final UiOptionSpec OPT_ATMOSPHERE =
            UiOptionSpec.of("Atmosphere", Keys.DesignAtmosphere);
    private static final UiOptionSpec OPT_ATMOSPHERE_INTENSITY =
            UiOptionSpec.of("AtmosphereIntensity", Keys.DesignAtmosphereIntensity);
    private static final UiOptionSpec OPT_REDUCED_MOTION =
            UiOptionSpec.of("ReducedMotion", Keys.DesignReducedMotion, Keys.DesignReducedMotionDesc);
    private static final UiOptionSpec OPT_ATMOSPHERE_TELEGRAM_OVERLAY =
            UiOptionSpec.of("AtmosphereTelegramOverlay", Keys.DesignAtmosphereTelegramOverlay, Keys.DesignAtmosphereTelegramOverlayDesc);
    private static final UiOptionSpec OPT_ATMOSPHERE_TITLE_HAT =
            UiOptionSpec.of("AtmosphereTitleHat", Keys.DesignAtmosphereTitleHat, Keys.DesignAtmosphereTitleHatDesc);
    private static final UiOptionSpec OPT_ATMOSPHERE_CHAT_BG =
            UiOptionSpec.of("AtmosphereChatBg", Keys.DesignAtmosphereChatBg, Keys.DesignAtmosphereChatBgDesc);
    private static final UiOptionSpec OPT_ATMOSPHERE_PROFILE =
            UiOptionSpec.of("AtmosphereProfile", Keys.DesignAtmosphereProfile, Keys.DesignAtmosphereProfileDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec
            .card(Keys.DesignStudio, UiSheetSpec.TAB_APPEARANCE, Keys.DesignStudio)
            .keywords("amoled black snow santa hat non la holiday wallpaper vietnam tet trung thu sakura korea halloween fireworks theme custom material you reduced motion monet bubble dim blur main screen chat list attheme accent surface background gradient pattern photo")
            .options(
                    OPT_SURFACE_MATERIAL,
                    OPT_PALETTE_SOURCE,
                    OPT_APPLY_THEME_TO_TELEGRAM,
                    OPT_TELEGRAM_ACCENTS,
                    OPT_TELEGRAM_SURFACES,
                    OPT_TELEGRAM_BUBBLES,
                    OPT_AMOLED_BLACK,
                    OPT_CHAT_WALLPAPER_MODE,
                    OPT_CHAT_WALLPAPER_TINT,
                    OPT_CHAT_WALLPAPER_DIM,
                    OPT_WALLPAPER_OVERRIDE_GROUP_THEMES,
                    OPT_MAIN_WALLPAPER_MODE,
                    OPT_MAIN_WALLPAPER_TINT,
                    OPT_MAIN_WALLPAPER_DIM,
                    OPT_MAIN_WALLPAPER_BLUR,
                    OPT_CUSTOM_STUDIO_OPEN,
                    OPT_ATMOSPHERE,
                    OPT_ATMOSPHERE_INTENSITY,
                    OPT_REDUCED_MOTION,
                    OPT_ATMOSPHERE_TELEGRAM_OVERLAY,
                    OPT_ATMOSPHERE_TITLE_HAT,
                    OPT_ATMOSPHERE_CHAT_BG,
                    OPT_ATMOSPHERE_PROFILE)
            .build();

    private DesignStudioSheet() {}

    public static void show(Context ctx, Runnable onDesignChanged) {
        show(ctx, TAB_STYLE, onDesignChanged);
    }

    public static void show(Context ctx, int initialTab, final Runnable onDesignChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            final boolean rtl = Translator.isRtl();
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final UiDesign.Palette initialPalette = UiDesign.Palette.of(Theme.isLight());

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity,
                    initialPalette,
                    mediumTf,
                    Translator.get(Keys.DesignStudio),
                    0.90f,
                    680).setFixedHeight(true);
            final UiSheetScope initialUi = UiSheetScope.of(sheet, mediumTf);

            final java.util.function.Consumer<String> showSheetToast = sheet::showToast;

            final UiBottomSheet.TabController tabs = initialUi.tabs(
                    initialTab == TAB_ATMOSPHERE ? TAB_ATMOSPHERE : TAB_STYLE,
                    Keys.DesignTabStyle,
                    Keys.DesignTabAtmosphere);

            final Runnable[] rebindAll = new Runnable[1];
            final Runnable notifyAndRebind = () -> {
                if (onDesignChanged != null) onDesignChanged.run();
                if (rebindAll[0] != null) rebindAll[0].run();
            };

            rebindAll[0] = () -> {
                UiDesign.Palette fresh = UiDesign.Palette.of(Theme.isLight());
                int scroll0 = tabs.getScrollY(TAB_STYLE);
                int scroll1 = tabs.getScrollY(TAB_ATMOSPHERE);

                sheet.retheme(fresh);
                UiSheetScope freshUi = UiSheetScope.of(sheet, mediumTf);
                freshUi.clearBindings();
                freshUi.bindTab(TAB_STYLE, Keys.DesignTabStyle);
                freshUi.bindTab(TAB_ATMOSPHERE, Keys.DesignTabAtmosphere);
                populateStyleTab(activity, tabs.pages[TAB_STYLE], fresh, mediumTf, rtl,
                        onDesignChanged, notifyAndRebind, showSheetToast, freshUi);
                DesignAtmosphereTabBuilder.populateAtmosphereTab(activity, tabs.pages[TAB_ATMOSPHERE],
                        fresh, mediumTf, rtl, onDesignChanged, notifyAndRebind);
                bindAtmosphereTabOptions(tabs.pages[TAB_ATMOSPHERE], freshUi);

                tabs.restoreScrollY(TAB_STYLE, scroll0);
                tabs.restoreScrollY(TAB_ATMOSPHERE, scroll1);
            };

            populateStyleTab(activity, tabs.pages[TAB_STYLE], initialPalette, mediumTf, rtl,
                    onDesignChanged, notifyAndRebind, showSheetToast, initialUi);
            DesignAtmosphereTabBuilder.populateAtmosphereTab(activity, tabs.pages[TAB_ATMOSPHERE],
                    initialPalette, mediumTf, rtl, onDesignChanged, notifyAndRebind);
            bindAtmosphereTabOptions(tabs.pages[TAB_ATMOSPHERE], initialUi);

            sheet.dialog.setOnDismissListener(d -> UiFilePicker.clearPendingCallback());
            sheet.present(initialPalette.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void addWallpaperSliderRow(
            UiSheetScope ui,
            LinearLayout parent,
            UiOptionSpec opt,
            String unitSuffix,
            int min,
            int max,
            int step,
            int initialVal,
            java.util.function.IntConsumer onCommit) {
        Activity activity = ui.activity;
        UiDesign.Palette p = ui.palette;
        Typeface mediumTf = ui.mediumTf;
        boolean rtl = ui.rtl;
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(activity);
        label.setText(Translator.get(opt.titleKey));
        label.setTextColor(p.textPrimary);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        label.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        label.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        final TextView pill = DesignStudioWidgets.createCompactPill(
                activity, p, mediumTf, initialVal + unitSuffix);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams valLp = UiSheetComponents.wrapWrap();
            valLp.rightMargin = AndroidHelpers.dp(activity, 12);
            top.addView(pill, valLp);
            top.addView(label, lblLp);
        } else {
            lblLp.rightMargin = AndroidHelpers.dp(activity, 12);
            top.addView(label, lblLp);
            top.addView(pill);
        }
        wrap.addView(top);

        UiDesign.UiSliderView slider = new UiDesign.UiSliderView(
                activity, p, min, max, step, initialVal, rtl);
        slider.setOnValueChangeListener((v, fromUser, finished) -> {
            pill.setText(v + unitSuffix);
            if (finished && onCommit != null) {
                onCommit.accept(v);
            }
        });
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42));
        slLp.topMargin = AndroidHelpers.dp(activity, 4);
        wrap.addView(slider, slLp);
        parent.addView(wrap);
        ui.bind(wrap, opt);
    }

    private static void appendMainWallpaperControls(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            float chipRadius,
            DesignConfig.State cfg,
            LinearLayout wallpaperCard,
            Runnable onDesignChanged,
            Runnable notifyAndRebind,
            java.util.function.Consumer<String> showSheetToast,
            UiSheetScope ui) {
        wallpaperCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout mwWrap = new LinearLayout(activity);
        mwWrap.setOrientation(LinearLayout.VERTICAL);
        mwWrap.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));

        String currentMode = DesignConfig.normalizeMainWallpaperMode(cfg.telegramMainWallpaperMode);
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
        addModeHeaderRow(activity, p, mediumTf, rtl, mwWrap,
                Translator.get(OPT_MAIN_WALLPAPER_MODE.titleKey),
                resolveActiveModeLabel(mwModes, mwLabels, currentMode));

        final Runnable pickCustomMainPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = WallpaperStorage.saveMainWallpaperFromUri(activity, uri);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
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

        addModeChipGrid(activity, p, mediumTf, chipRadius, mwWrap,
                mwModes, mwLabels, new int[]{2, 3}, currentMode, modeVal -> {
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

        if (DesignConfig.MAIN_WALLPAPER_IMAGE.equals(currentMode)) {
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
        wallpaperCard.addView(mwWrap);
        ui.bind(mwWrap, OPT_MAIN_WALLPAPER_MODE);

        if (!DesignConfig.MAIN_WALLPAPER_OFF.equals(currentMode)) {
            ui.toggle(
                    wallpaperCard,
                    OPT_MAIN_WALLPAPER_TINT,
                    () -> DesignConfig.getState().telegramMainWallpaperTint,
                    DesignConfig::setTelegramMainWallpaperTint,
                    onDesignChanged,
                    true);

            wallpaperCard.addView(UiSheetComponents.createDivider(activity, p));
            addWallpaperSliderRow(
                    ui, wallpaperCard,
                    OPT_MAIN_WALLPAPER_DIM, "%",
                    0, 85, 5, cfg.telegramMainWallpaperDim,
                    v -> {
                        DesignConfig.setTelegramMainWallpaperDim(v);
                        if (onDesignChanged != null) onDesignChanged.run();
                    });

            wallpaperCard.addView(UiSheetComponents.createDivider(activity, p));
            addWallpaperSliderRow(
                    ui, wallpaperCard,
                    OPT_MAIN_WALLPAPER_BLUR, "",
                    0, 25, 1, cfg.telegramMainWallpaperBlur,
                    v -> {
                        DesignConfig.setTelegramMainWallpaperBlur(v);
                        if (onDesignChanged != null) onDesignChanged.run();
                    });
        }
    }

    private static String resolveActiveModeLabel(String[] modes, String[] labels, String currentMode) {
        for (int i = 0; i < modes.length && i < labels.length; i++) {
            if (modes[i].equals(currentMode)) {
                return labels[i];
            }
        }
        return labels.length > 0 ? labels[0] : "";
    }

    private static void addModeHeaderRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout container,
            String title,
            String activeLabel) {
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(AndroidHelpers.dp(activity, 2), 0, AndroidHelpers.dp(activity, 2), AndroidHelpers.dp(activity, 10));

        TextView labelTv = new TextView(activity);
        labelTv.setText(title);
        labelTv.setTextColor(p.textPrimary);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView pillTv = DesignStudioWidgets.createCompactPill(activity, p, mediumTf, activeLabel);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams valLp = UiSheetComponents.wrapWrap();
            valLp.rightMargin = AndroidHelpers.dp(activity, 10);
            top.addView(pillTv, valLp);
            top.addView(labelTv, lblLp);
        } else {
            lblLp.rightMargin = AndroidHelpers.dp(activity, 10);
            top.addView(labelTv, lblLp);
            top.addView(pillTv);
        }
        container.addView(top);
    }

    private static void addModeChipGrid(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            float chipRadius,
            LinearLayout container,
            String[] modes,
            String[] labels,
            int[] rowCounts,
            String currentMode,
            java.util.function.Consumer<String> onSelectMode) {
        int offset = 0;
        for (int r = 0; r < rowCounts.length && offset < modes.length; r++) {
            int count = Math.min(rowCounts[r], modes.length - offset);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (r > 0) rLp.topMargin = AndroidHelpers.dp(activity, 8);
            row.setLayoutParams(rLp);

            for (int col = 0; col < count; col++) {
                int idx = offset + col;
                final String modeVal = modes[idx];
                boolean active = modeVal.equals(currentMode);
                TextView chip = new TextView(activity);
                chip.setText(labels[idx]);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                chip.setTypeface(mediumTf);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setMinimumHeight(AndroidHelpers.dp(activity, 40));
                chip.setPadding(AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 8));
                DesignStudioWidgets.styleSelectableChip(activity, p, chip, active, chipRadius);
                UiDesign.attachPressScale(chip);
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    onSelectMode.accept(modeVal);
                });
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col > 0) cLp.setMarginStart(AndroidHelpers.dp(activity, 4));
                if (col + 1 < count) cLp.setMarginEnd(AndroidHelpers.dp(activity, 4));
                row.addView(chip, cLp);
            }
            offset += count;
            container.addView(row);
        }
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

    /**
     * Formats a balanced summary subtitle for the Appearance tab entry card, keeping Telegram/AMOLED
     * badges grouped with the palette on line 1 when an atmosphere pack is active so narrow widths
     * never leave an orphaned {@code "· Telegram"} fragment on line 2.
     */
    public static String formatEntrySubtitle(DesignConfig.State cfg, AtmospherePack activePack) {
        if (cfg == null) return Translator.get(Keys.DesignStudioDesc);
        String paletteLabel = resolvePaletteLabel(cfg);
        boolean hasAtmosphere = !AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode);
        String atmLabel = hasAtmosphere ? resolveAtmosphereLabel(cfg, activePack) : "";

        StringBuilder line1 = new StringBuilder(paletteLabel);
        if (cfg.applyThemeToTelegram) {
            line1.append(" \u00B7\u00A0Telegram");
        }
        if (cfg.amoledBlackTelegram) {
            line1.append(" \u00B7\u00A0AMOLED");
        }
        if (!atmLabel.isEmpty()) {
            if (cfg.applyThemeToTelegram || cfg.amoledBlackTelegram) {
                return line1.append('\n').append(atmLabel).toString();
            }
            return line1.append(" \u00B7 ").append(atmLabel).toString();
        }
        return line1.toString();
    }

    public static String resolvePaletteLabel(DesignConfig.State cfg) {
        PaletteSource src = cfg.resolvePaletteSource();
        if (src == PaletteSource.MATERIAL_YOU) {
            return Translator.get(Keys.DesignPaletteMaterialYou);
        }
        if (src == PaletteSource.PRESET) {
            return Translator.get(PaletteEngine.findPreset(cfg.palettePreset).labelKey);
        }
        if (src == PaletteSource.CUSTOM) {
            CustomThemeSpec ct = cfg.getActiveCustomTheme();
            return ct != null && ct.name != null && !ct.name.isEmpty()
                    ? ct.name
                    : Translator.get(Keys.DesignPaletteCustom);
        }
        return Translator.get(Keys.DesignPaletteTelegram);
    }

    public static String resolveAtmosphereLabel(DesignConfig.State cfg, AtmospherePack activePack) {
        if (AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode)) {
            return Translator.get(Keys.DesignAtmosphereOff);
        }
        if (AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode)) {
            if (activePack != null && activePack.isActive() && !activePack.titleKey.isEmpty()) {
                return Translator.get(Keys.DesignAtmosphereAuto) + " \u00B7 " + Translator.get(activePack.titleKey);
            }
            return Translator.get(Keys.DesignAtmosphereAuto);
        }
        if (activePack != null && activePack.isActive()) {
            return !activePack.customTitle.isEmpty()
                    ? activePack.customTitle
                    : Translator.get(activePack.titleKey);
        }
        return Translator.get(Keys.DesignAtmosphereOff);
    }

    // -------------------------------------------------------------------------
    // Tab 1: Style & Colors
    // -------------------------------------------------------------------------

    private static void populateStyleTab(
            final Activity activity,
            final LinearLayout page,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final Runnable onDesignChanged,
            final Runnable notifyAndRebind,
            final java.util.function.Consumer<String> showSheetToast,
            final UiSheetScope ui) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        final PaletteSource currentSource = cfg.resolvePaletteSource();

        // 1. Surface Material 2x2 Gallery Card
        LinearLayout matCard = UiSheetComponents.createCard(activity, p);
        matCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiVectorIcons.ICON_PALETTE,
                Translator.get(OPT_SURFACE_MATERIAL.titleKey),
                Translator.get(activeMaterial.labelKey)));
        matCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout matGrid = new LinearLayout(activity);
        matGrid.setOrientation(LinearLayout.VERTICAL);
        matGrid.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12));

        SurfaceMaterial[] materials = SurfaceMaterial.values();
        for (int rowIdx = 0; rowIdx < materials.length; rowIdx += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            if (rowIdx > 0) {
                LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
                rLp.topMargin = AndroidHelpers.dp(activity, 8);
                row.setLayoutParams(rLp);
            } else {
                row.setLayoutParams(UiSheetComponents.matchWrap());
            }

            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= materials.length) break;
                final SurfaceMaterial m = materials[idx];
                boolean selected = (m == activeMaterial);
                LinearLayout tile = DesignStudioWidgets.buildMaterialCard(
                        activity, p, mediumTf, rtl, cfg, m, selected, () -> {
                            if (m != DesignConfig.getCurrentMaterial()) {
                                DesignConfig.setMaterial(m);
                                notifyAndRebind.run();
                            }
                        });
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) tLp.setMarginEnd(AndroidHelpers.dp(activity, 4));
                else tLp.setMarginStart(AndroidHelpers.dp(activity, 4));
                row.addView(tile, tLp);
            }
            matGrid.addView(row);
        }
        matCard.addView(matGrid);
        ui.bind(matCard, OPT_SURFACE_MATERIAL);
        page.addView(matCard, UiSheetComponents.matchWrap());

        // 2. Color Palette Card (2x2 Source Grid + Contextual Preset / Custom Swatch Tray)
        LinearLayout palCard = UiSheetComponents.createCard(activity, p);
        palCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES,
                Translator.get(OPT_PALETTE_SOURCE.titleKey),
                resolvePaletteLabel(cfg)));
        palCard.addView(UiSheetComponents.createDivider(activity, p));

        final PaletteSource[] sources = PaletteSource.values();
        final String[] sourceLabels = new String[]{
                Translator.get(Keys.DesignPaletteTelegram),
                Translator.get(Keys.DesignPaletteMaterialYou),
                Translator.get(Keys.DesignPalettePreset),
                Translator.get(Keys.DesignPaletteCustom)
        };

        LinearLayout srcGrid = new LinearLayout(activity);
        srcGrid.setOrientation(LinearLayout.VERTICAL);
        srcGrid.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));

        float chipRadius = AndroidHelpers.dp(activity, p.usesFloatingChrome ? 11f : 9f);
        for (int rowIdx = 0; rowIdx < sources.length; rowIdx += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = AndroidHelpers.dp(activity, 8);
            row.setLayoutParams(rLp);

            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= sources.length) break;
                final PaletteSource src = sources[idx];
                boolean active = (src == currentSource);
                TextView chip = new TextView(activity);
                chip.setText(sourceLabels[idx]);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                chip.setTypeface(mediumTf);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setMinimumHeight(AndroidHelpers.dp(activity, 40));
                chip.setPadding(AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 8));
                DesignStudioWidgets.styleSelectableChip(activity, p, chip, active, chipRadius);
                UiDesign.attachPressScale(chip);
                chip.setOnClickListener(v -> {
                    if (src != DesignConfig.getState().resolvePaletteSource()) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        DesignConfig.setPaletteSource(src);
                        notifyAndRebind.run();
                    }
                });

                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) cLp.setMarginEnd(AndroidHelpers.dp(activity, 4));
                else cLp.setMarginStart(AndroidHelpers.dp(activity, 4));
                row.addView(chip, cLp);
            }
            srcGrid.addView(row);
        }
        palCard.addView(srcGrid);

        // Named Preset Swatches when Preset is active
        if (currentSource == PaletteSource.PRESET) {
            palCard.addView(UiSheetComponents.createDivider(activity, p));
            UiWrapFlowLayout presetFlow = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
            presetFlow.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));
            for (final PaletteEngine.PalettePreset preset : PaletteEngine.PRESETS) {
                boolean sel = preset.id.equals(cfg.palettePreset);
                int c0 = p.light ? preset.accentLight : preset.accentDark;
                int c1 = p.light ? preset.secondaryLight : preset.secondaryDark;
                presetFlow.addView(DesignStudioWidgets.buildNamedSwatchChip(
                        activity, p, mediumTf, rtl,
                        Translator.get(preset.labelKey), c0, c1, sel, () -> {
                            DesignConfig.setPalettePreset(preset.id);
                            notifyAndRebind.run();
                        }));
            }
            palCard.addView(presetFlow, UiSheetComponents.matchWrap());
        } else if (currentSource == PaletteSource.CUSTOM && !cfg.customThemes.isEmpty()) {
            palCard.addView(UiSheetComponents.createDivider(activity, p));
            UiWrapFlowLayout customFlow = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
            customFlow.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));
            for (final CustomThemeSpec ct : cfg.customThemes) {
                boolean sel = ct.id.equals(cfg.activeCustomThemeId);
                int c0 = ContrastGuard.parseHexColor(p.light ? ct.accentLight : ct.accentDark, p.accentBlue);
                int c1 = ContrastGuard.parseHexColor(p.light ? ct.secondaryLight : ct.secondaryDark, p.accentBlue);
                customFlow.addView(DesignStudioWidgets.buildNamedSwatchChip(
                        activity, p, mediumTf, rtl,
                        ct.name, c0, c1, sel, () -> {
                            DesignConfig.activateCustomTheme(ct.id);
                            notifyAndRebind.run();
                        }));
            }
            palCard.addView(customFlow, UiSheetComponents.matchWrap());
        }
        ui.bind(palCard, OPT_PALETTE_SOURCE);
        page.addView(palCard, UiSheetComponents.topMarginLp(activity, 12));

        // 3. Telegram Theme & Surfaces Card (Live Material, Palette, Bubbles, Wallpaper & AMOLED)
        LinearLayout tgThemeCard = UiSheetComponents.createCard(activity, p);
        tgThemeCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf,
                Translator.get(Keys.DesignTelegramThemeSection),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM));

        final LinearLayout themeSubGroup = new LinearLayout(activity);
        themeSubGroup.setOrientation(LinearLayout.VERTICAL);

        ui.toggle(
                tgThemeCard,
                OPT_APPLY_THEME_TO_TELEGRAM,
                () -> DesignConfig.getState().applyThemeToTelegram,
                checked -> {
                    DesignConfig.setApplyThemeToTelegram(checked);
                    themeSubGroup.animate().alpha(checked ? 1f : 0.45f).setDuration(160).start();
                    UiSheetComponents.setGroupInteractive(themeSubGroup, checked);
                },
                onDesignChanged,
                true);

        ui.toggle(
                themeSubGroup,
                OPT_TELEGRAM_ACCENTS,
                () -> DesignConfig.getState().telegramThemeAccents,
                DesignConfig::setTelegramThemeAccents,
                onDesignChanged,
                true);

        ui.toggle(
                themeSubGroup,
                OPT_TELEGRAM_SURFACES,
                () -> DesignConfig.getState().telegramThemeSurfaces,
                DesignConfig::setTelegramThemeSurfaces,
                onDesignChanged,
                true);

        ui.toggle(
                themeSubGroup,
                OPT_TELEGRAM_BUBBLES,
                () -> DesignConfig.getState().telegramThemeBubbles,
                DesignConfig::setTelegramThemeBubbles,
                onDesignChanged,
                true);

        themeSubGroup.setAlpha(cfg.applyThemeToTelegram ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(themeSubGroup, cfg.applyThemeToTelegram);
        tgThemeCard.addView(themeSubGroup, UiSheetComponents.matchWrap());

        ui.toggle(
                tgThemeCard,
                OPT_AMOLED_BLACK,
                () -> DesignConfig.getState().amoledBlackTelegram,
                DesignConfig::setAmoledBlackTelegram,
                onDesignChanged,
                true);
        page.addView(tgThemeCard, UiSheetComponents.topMarginLp(activity, 12));

        // 4. Dedicated Wallpapers Card (Chat Background, Per-Chat Override & Main Screen Wallpaper)
        LinearLayout wallpaperCard = UiSheetComponents.createCard(activity, p);
        wallpaperCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf,
                Translator.get(Keys.DesignWallpaperSection),
                Color.rgb(99, 102, 241), UiVectorIcons.ICON_MEDIA));

        LinearLayout wpWrap = new LinearLayout(activity);
        wpWrap.setOrientation(LinearLayout.VERTICAL);
        wpWrap.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));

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
        addModeHeaderRow(activity, p, mediumTf, rtl, wpWrap,
                Translator.get(OPT_CHAT_WALLPAPER_MODE.titleKey),
                resolveActiveModeLabel(wpModes, wpLabels, currentWpMode));

        final Runnable pickCustomChatPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = WallpaperStorage.saveChatWallpaperFromUri(activity, uri);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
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

        addModeChipGrid(activity, p, mediumTf, chipRadius, wpWrap,
                wpModes, wpLabels, new int[]{2, 2}, currentWpMode, modeVal -> {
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
        wallpaperCard.addView(wpWrap);
        ui.bind(wpWrap, OPT_CHAT_WALLPAPER_MODE);

        ui.toggle(
                wallpaperCard,
                OPT_CHAT_WALLPAPER_TINT,
                () -> DesignConfig.getState().telegramChatWallpaperTint,
                DesignConfig::setTelegramChatWallpaperTint,
                onDesignChanged,
                true);

        wallpaperCard.addView(UiSheetComponents.createDivider(activity, p));
        addWallpaperSliderRow(
                ui, wallpaperCard,
                OPT_CHAT_WALLPAPER_DIM, "%",
                0, 75, 5, cfg.telegramChatWallpaperDim,
                v -> {
                    DesignConfig.setTelegramChatWallpaperDim(v);
                    if (onDesignChanged != null) onDesignChanged.run();
                });

        ui.toggle(
                wallpaperCard,
                OPT_WALLPAPER_OVERRIDE_GROUP_THEMES,
                ChatWallpaperConfig::isOverrideGroupThemeWallpapers,
                v -> {
                    ChatWallpaperConfig.setOverrideGroupThemeWallpapers(v);
                    ChatWallpaperEngine.invalidateCache();
                    Theme.reloadWallpaper();
                },
                notifyAndRebind,
                true);

        int perChatCount = ChatWallpaperConfig.countOverrides();
        if (perChatCount > 0) {
            String clearAllLabel = Translator.get(Keys.DesignPerChatWallpapersClearAll, perChatCount);
            ui.actionText(
                    wallpaperCard,
                    Keys.DesignPerChatWallpapersClearAll,
                    clearAllLabel,
                    0xFFEF4444,
                    true,
                    () -> {
                        ChatWallpaperConfig.clearAllOverrides();
                        WallpaperStorage.clearAllPerChatWallpapers(activity);
                        Theme.reloadWallpaper();
                        showSheetToast.accept(Translator.get(Keys.DesignPerChatWallpapersClearedToast));
                        notifyAndRebind.run();
                    });
        }

        appendMainWallpaperControls(
                activity, p, mediumTf, rtl, chipRadius, cfg, wallpaperCard,
                onDesignChanged, notifyAndRebind, showSheetToast, ui);
        page.addView(wallpaperCard, UiSheetComponents.topMarginLp(activity, 12));

        // 5. Custom Theme Studio Card
        LinearLayout studioCard = UiSheetComponents.createCard(activity, p);
        String studioBadgeText = cfg.customThemes.isEmpty()
                ? Translator.get(Keys.DesignCustomNewFromPreset)
                : String.valueOf(cfg.customThemes.size());
        studioCard.addView(DesignStudioWidgets.buildStudioLauncherRow(
                activity, p, mediumTf, rtl,
                Translator.get(OPT_CUSTOM_STUDIO_OPEN.titleKey),
                Translator.get(OPT_CUSTOM_STUDIO_OPEN.descKey),
                studioBadgeText,
                () -> CustomThemeStudioSheet.show(activity, notifyAndRebind)));
        ui.bind(studioCard, OPT_CUSTOM_STUDIO_OPEN);
        page.addView(studioCard, UiSheetComponents.topMarginLp(activity, 12));
    }

    private static void bindAtmosphereTabOptions(LinearLayout page, UiSheetScope ui) {
        if (page == null || ui == null) return;
        LinearLayout packsCard = findDirectLinearCard(page, Translator.get(OPT_ATMOSPHERE.titleKey));
        if (packsCard != null) {
            ui.bind(packsCard, OPT_ATMOSPHERE);
        }

        LinearLayout motionCard = findDirectLinearCard(page, Translator.get(OPT_ATMOSPHERE_INTENSITY.titleKey));
        if (motionCard != null) {
            ui.bind(findChildContainingText(motionCard, Translator.get(OPT_ATMOSPHERE_INTENSITY.titleKey)),
                    OPT_ATMOSPHERE_INTENSITY);
            ui.bind(findChildContainingText(motionCard, Translator.get(OPT_REDUCED_MOTION.titleKey)),
                    OPT_REDUCED_MOTION);
        }

        LinearLayout tgCard = findDirectLinearCard(page, Translator.get(OPT_ATMOSPHERE_TELEGRAM_OVERLAY.titleKey));
        if (tgCard != null) {
            ui.bind(findChildContainingText(tgCard, Translator.get(OPT_ATMOSPHERE_TELEGRAM_OVERLAY.titleKey)),
                    OPT_ATMOSPHERE_TELEGRAM_OVERLAY);
            View subWrap = findChildContainingText(tgCard, Translator.get(OPT_ATMOSPHERE_TITLE_HAT.titleKey));
            if (subWrap instanceof ViewGroup) {
                ViewGroup tgSubGroup = (ViewGroup) subWrap;
                ui.bind(findChildContainingText(tgSubGroup, Translator.get(OPT_ATMOSPHERE_TITLE_HAT.titleKey)),
                        OPT_ATMOSPHERE_TITLE_HAT);
                ui.bind(findChildContainingText(tgSubGroup, Translator.get(OPT_ATMOSPHERE_CHAT_BG.titleKey)),
                        OPT_ATMOSPHERE_CHAT_BG);
                ui.bind(findChildContainingText(tgSubGroup, Translator.get(OPT_ATMOSPHERE_PROFILE.titleKey)),
                        OPT_ATMOSPHERE_PROFILE);
            }
        }
    }

    private static LinearLayout findDirectLinearCard(LinearLayout container, String targetText) {
        if (container == null || TextUtils.isEmpty(targetText)) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child instanceof LinearLayout && containsExactText(child, targetText)) {
                return (LinearLayout) child;
            }
        }
        return null;
    }

    private static View findChildContainingText(ViewGroup container, String targetText) {
        if (container == null || TextUtils.isEmpty(targetText)) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (containsExactText(child, targetText)) {
                return child;
            }
        }
        return null;
    }

    private static boolean containsExactText(View view, String targetText) {
        if (view instanceof TextView) {
            CharSequence cs = ((TextView) view).getText();
            return cs != null && targetText.equals(cs.toString());
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (containsExactText(vg.getChildAt(i), targetText)) {
                    return true;
                }
            }
        }
        return false;
    }

}
