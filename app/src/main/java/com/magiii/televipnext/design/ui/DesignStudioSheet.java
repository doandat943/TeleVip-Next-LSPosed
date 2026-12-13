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
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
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
                    Translator.get(Keys.DesignStudioTitle),
                    0.90f,
                    680).setFixedHeight(true);

            final java.util.function.Consumer<String> showSheetToast = sheet::showToast;

            final UiBottomSheet.TabController tabs = sheet.setupTabs(
                    new String[]{
                            Translator.get(Keys.DesignTabStyle),
                            Translator.get(Keys.DesignTabAtmosphere)
                    },
                    initialTab == TAB_ATMOSPHERE ? TAB_ATMOSPHERE : TAB_STYLE);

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
                populateStyleTab(activity, tabs.pages[TAB_STYLE], fresh, mediumTf, rtl,
                        onDesignChanged, notifyAndRebind, showSheetToast);
                DesignAtmosphereTabBuilder.populateAtmosphereTab(activity, tabs.pages[TAB_ATMOSPHERE],
                        fresh, mediumTf, rtl, onDesignChanged, notifyAndRebind);

                tabs.restoreScrollY(TAB_STYLE, scroll0);
                tabs.restoreScrollY(TAB_ATMOSPHERE, scroll1);
            };

            populateStyleTab(activity, tabs.pages[TAB_STYLE], initialPalette, mediumTf, rtl,
                    onDesignChanged, notifyAndRebind, showSheetToast);
            DesignAtmosphereTabBuilder.populateAtmosphereTab(activity, tabs.pages[TAB_ATMOSPHERE],
                    initialPalette, mediumTf, rtl, onDesignChanged, notifyAndRebind);

            sheet.dialog.setOnDismissListener(d -> UiFilePicker.clearPendingCallback());
            sheet.present(initialPalette.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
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
            final java.util.function.Consumer<String> showSheetToast) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        final PaletteSource currentSource = cfg.resolvePaletteSource();

        // 1. Surface Material 2x2 Gallery Card
        LinearLayout matCard = UiSheetComponents.createCard(activity, p);
        matCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiVectorIcons.ICON_PALETTE,
                Translator.get(Keys.DesignSurfaceMaterial),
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
        page.addView(matCard, UiSheetComponents.matchWrap());

        // 2. Color Palette Card (2x2 Source Grid + Contextual Preset / Custom Swatch Tray)
        LinearLayout palCard = UiSheetComponents.createCard(activity, p);
        palCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                Color.rgb(124, 77, 255), UiVectorIcons.ICON_SPARKLES,
                Translator.get(Keys.DesignPaletteSource),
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
        page.addView(palCard, UiSheetComponents.topMarginLp(activity, 12));

        // 3. Telegram Theme & Surfaces Card (Live Material, Palette, Bubbles, Wallpaper & AMOLED)
        LinearLayout tgThemeCard = UiSheetComponents.createCard(activity, p);
        tgThemeCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf,
                Translator.get(Keys.DesignTelegramThemeSection),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM));

        final LinearLayout themeSubGroup = new LinearLayout(activity);
        themeSubGroup.setOrientation(LinearLayout.VERTICAL);

        UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, tgThemeCard,
                Translator.get(Keys.DesignApplyThemeToTelegram),
                Translator.get(Keys.DesignApplyThemeToTelegramDesc),
                () -> DesignConfig.getState().applyThemeToTelegram,
                checked -> {
                    DesignConfig.setApplyThemeToTelegram(checked);
                    themeSubGroup.animate().alpha(checked ? 1f : 0.45f).setDuration(160).start();
                    UiSheetComponents.setGroupInteractive(themeSubGroup, checked);
                },
                onDesignChanged,
                true);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, themeSubGroup,
                Translator.get(Keys.DesignTelegramAccents),
                Translator.get(Keys.DesignTelegramAccentsDesc),
                () -> DesignConfig.getState().telegramThemeAccents,
                DesignConfig::setTelegramThemeAccents,
                onDesignChanged,
                true);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, themeSubGroup,
                Translator.get(Keys.DesignTelegramSurfaces),
                Translator.get(Keys.DesignTelegramSurfacesDesc),
                () -> DesignConfig.getState().telegramThemeSurfaces,
                DesignConfig::setTelegramThemeSurfaces,
                onDesignChanged,
                true);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, themeSubGroup,
                Translator.get(Keys.DesignTelegramBubbles),
                Translator.get(Keys.DesignTelegramBubblesDesc),
                () -> DesignConfig.getState().telegramThemeBubbles,
                DesignConfig::setTelegramThemeBubbles,
                onDesignChanged,
                true);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, themeSubGroup,
                Translator.get(Keys.DesignChatWallpaperTint),
                Translator.get(Keys.DesignChatWallpaperTintDesc),
                () -> DesignConfig.getState().telegramChatWallpaperTint,
                DesignConfig::setTelegramChatWallpaperTint,
                onDesignChanged,
                true);

        themeSubGroup.setAlpha(cfg.applyThemeToTelegram ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(themeSubGroup, cfg.applyThemeToTelegram);
        tgThemeCard.addView(themeSubGroup, UiSheetComponents.matchWrap());

        // Chat Background Replacement Selector (Telegram / Gradient / Pattern / Custom Photo)
        tgThemeCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout wpWrap = new LinearLayout(activity);
        wpWrap.setOrientation(LinearLayout.VERTICAL);
        wpWrap.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));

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
        String activeWpLabel = wpLabels[0];
        for (int i = 0; i < wpModes.length; i++) {
            if (wpModes[i].equals(currentWpMode)) {
                activeWpLabel = wpLabels[i];
                break;
            }
        }

        LinearLayout wpTop = new LinearLayout(activity);
        wpTop.setOrientation(LinearLayout.HORIZONTAL);
        wpTop.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        wpTop.setGravity(Gravity.CENTER_VERTICAL);
        wpTop.setPadding(AndroidHelpers.dp(activity, 2), 0, AndroidHelpers.dp(activity, 2), AndroidHelpers.dp(activity, 10));

        TextView wpLabel = new TextView(activity);
        wpLabel.setText(Translator.get(Keys.DesignChatWallpaperMode));
        wpLabel.setTextColor(p.textPrimary);
        wpLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        wpLabel.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        wpLabel.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView wpPill = DesignStudioWidgets.createCompactPill(activity, p, mediumTf, activeWpLabel);
        LinearLayout.LayoutParams wpLblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams wpValLp = UiSheetComponents.wrapWrap();
            wpValLp.rightMargin = AndroidHelpers.dp(activity, 10);
            wpTop.addView(wpPill, wpValLp);
            wpTop.addView(wpLabel, wpLblLp);
        } else {
            wpLblLp.rightMargin = AndroidHelpers.dp(activity, 10);
            wpTop.addView(wpLabel, wpLblLp);
            wpTop.addView(wpPill);
        }
        wpWrap.addView(wpTop);

        final Runnable pickCustomChatPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = ChatWallpaperEngine.saveCustomWallpaperFromUri(activity, uri);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
                    if (!saved) {
                        showSheetToast.accept(Translator.get(Keys.DesignChatWallpaperFailedToast));
                        return;
                    }
                    DesignConfig.bumpTelegramChatWallpaperImageVersion();
                    DesignConfig.setTelegramChatWallpaperMode(DesignConfig.WALLPAPER_MODE_IMAGE);
                    showSheetToast.accept(Translator.get(Keys.DesignChatWallpaperSavedToast));
                    notifyAndRebind.run();
                });
            });
        });

        for (int rowIdx = 0; rowIdx < wpModes.length; rowIdx += 2) {
            LinearLayout wpRow = new LinearLayout(activity);
            wpRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = AndroidHelpers.dp(activity, 8);
            wpRow.setLayoutParams(rLp);

            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= wpModes.length) break;
                final String modeVal = wpModes[idx];
                boolean active = modeVal.equals(currentWpMode);
                TextView chip = new TextView(activity);
                chip.setText(wpLabels[idx]);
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
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(modeVal)
                            && !ChatWallpaperEngine.hasCustomWallpaper(activity)) {
                        pickCustomChatPhoto.run();
                        return;
                    }
                    if (!modeVal.equals(DesignConfig.getState().telegramChatWallpaperMode)) {
                        DesignConfig.setTelegramChatWallpaperMode(modeVal);
                        notifyAndRebind.run();
                    }
                });
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) cLp.setMarginEnd(AndroidHelpers.dp(activity, 4));
                else cLp.setMarginStart(AndroidHelpers.dp(activity, 4));
                wpRow.addView(chip, cLp);
            }
            wpWrap.addView(wpRow);
        }

        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(currentWpMode)) {
            boolean hasPhoto = ChatWallpaperEngine.hasCustomWallpaper(activity);
            LinearLayout photoActions = new LinearLayout(activity);
            photoActions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams paLp = UiSheetComponents.matchWrap();
            paLp.topMargin = AndroidHelpers.dp(activity, 10);

            TextView pickBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.DesignChatWallpaperPickImage),
                    UiSheetComponents.BUTTON_SECONDARY);
            pickBtn.setOnClickListener(v -> pickCustomChatPhoto.run());

            if (hasPhoto) {
                LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f);
                p1.setMarginEnd(AndroidHelpers.dp(activity, 8));
                photoActions.addView(pickBtn, p1);

                TextView clearBtn = UiSheetComponents.createActionButton(
                        activity, p, mediumTf,
                        Translator.get(Keys.DesignChatWallpaperClearImage),
                        UiSheetComponents.BUTTON_DANGER);
                clearBtn.setOnClickListener(v -> {
                    ChatWallpaperEngine.clearCustomWallpaper(activity);
                    DesignConfig.bumpTelegramChatWallpaperImageVersion();
                    DesignConfig.setTelegramChatWallpaperMode(DesignConfig.WALLPAPER_MODE_TELEGRAM);
                    notifyAndRebind.run();
                });
                photoActions.addView(clearBtn, new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f));
            } else {
                photoActions.addView(pickBtn, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42)));
            }
            wpWrap.addView(photoActions, paLp);
        }
        tgThemeCard.addView(wpWrap);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, tgThemeCard,
                Translator.get(Keys.DesignWallpaperOverrideGroupThemes),
                Translator.get(Keys.DesignWallpaperOverrideGroupThemesDesc),
                ChatWallpaperConfig::isOverrideGroupThemeWallpapers,
                v -> {
                    ChatWallpaperConfig.setOverrideGroupThemeWallpapers(v);
                    ChatWallpaperEngine.invalidateCache();
                },
                notifyAndRebind,
                true);

        int perChatCount = ChatWallpaperConfig.countOverrides();
        if (perChatCount > 0) {
            UiSheetComponents.addActionRow(
                    activity, p, mediumTf, rtl, tgThemeCard,
                    Translator.get(Keys.DesignPerChatWallpapersClearAll, perChatCount),
                    0xFFEF4444,
                    true,
                    () -> {
                        ChatWallpaperConfig.clearAllOverrides();
                        ChatWallpaperEngine.clearAllPerChatWallpapers(activity);
                        showSheetToast.accept(Translator.get(Keys.DesignPerChatWallpapersClearedToast));
                        notifyAndRebind.run();
                    });
        }

        // Chat Wallpaper Dimming slider (always active, independent of theme colors)
        tgThemeCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout dimWrap = new LinearLayout(activity);
        dimWrap.setOrientation(LinearLayout.VERTICAL);
        dimWrap.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 13), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10));

        LinearLayout dimTop = new LinearLayout(activity);
        dimTop.setOrientation(LinearLayout.HORIZONTAL);
        dimTop.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        dimTop.setGravity(Gravity.CENTER_VERTICAL);

        TextView dimLabel = new TextView(activity);
        dimLabel.setText(Translator.get(Keys.DesignChatWallpaperDim));
        dimLabel.setTextColor(p.textPrimary);
        dimLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        dimLabel.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        dimLabel.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        final TextView dimPill = DesignStudioWidgets.createCompactPill(
                activity, p, mediumTf, cfg.telegramChatWallpaperDim + "%");
        LinearLayout.LayoutParams dimLblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams dimValLp = UiSheetComponents.wrapWrap();
            dimValLp.rightMargin = AndroidHelpers.dp(activity, 12);
            dimTop.addView(dimPill, dimValLp);
            dimTop.addView(dimLabel, dimLblLp);
        } else {
            dimLblLp.rightMargin = AndroidHelpers.dp(activity, 12);
            dimTop.addView(dimLabel, dimLblLp);
            dimTop.addView(dimPill);
        }
        dimWrap.addView(dimTop);

        UiDesign.UiSliderView dimSlider = new UiDesign.UiSliderView(
                activity, p, 0, 75, 5, cfg.telegramChatWallpaperDim, rtl);
        dimSlider.setOnValueChangeListener((v, fromUser, finished) -> {
            dimPill.setText(v + "%");
            if (finished) {
                DesignConfig.setTelegramChatWallpaperDim(v);
                if (onDesignChanged != null) onDesignChanged.run();
            }
        });
        LinearLayout.LayoutParams dimSlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42));
        dimSlLp.topMargin = AndroidHelpers.dp(activity, 4);
        dimWrap.addView(dimSlider, dimSlLp);
        tgThemeCard.addView(dimWrap);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, tgThemeCard,
                Translator.get(Keys.DesignAmoledBlack),
                Translator.get(Keys.DesignAmoledBlackDesc),
                () -> DesignConfig.getState().amoledBlackTelegram,
                DesignConfig::setAmoledBlackTelegram,
                onDesignChanged,
                true);
        page.addView(tgThemeCard, UiSheetComponents.topMarginLp(activity, 12));

        // 4. Custom Theme Studio Card
        LinearLayout studioCard = UiSheetComponents.createCard(activity, p);
        String studioBadgeText = cfg.customThemes.isEmpty()
                ? Translator.get(Keys.DesignCustomNewFromPreset)
                : String.valueOf(cfg.customThemes.size());
        studioCard.addView(DesignStudioWidgets.buildStudioLauncherRow(
                activity, p, mediumTf, rtl,
                Translator.get(Keys.DesignCustomStudioOpen),
                Translator.get(Keys.DesignCustomStudioOpenDesc),
                studioBadgeText,
                () -> CustomThemeStudioSheet.show(activity, notifyAndRebind)));
        page.addView(studioCard, UiSheetComponents.topMarginLp(activity, 12));
    }

}
