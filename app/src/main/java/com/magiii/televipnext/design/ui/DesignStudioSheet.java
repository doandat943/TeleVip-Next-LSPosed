package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.CustomThemeStudioSheet;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.design.tokens.PaletteSource;
import com.magiii.televipnext.features.ui.ChatWallpaperEngine;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.settings.ui.CreditsSheet;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiFilePicker;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.List;

/**
 * Dedicated 2-tab bottom sheet for TeleVip Next's 3-Axis Design &amp; Atmosphere Studio:
 * <ul>
 *     <li><b>Tab 1 — Style &amp; Colors:</b> 2x2 live Surface Material gallery, 2x2 Color Palette
 *         source selector with named Curated Preset / Custom Theme swatches, Telegram AMOLED Pure
 *         Black toggle, and Custom Theme Studio launcher.</li>
 *     <li><b>Tab 2 — Atmosphere:</b> live animated Atmosphere preview banner (garland + falling
 *         particles + greeting), Off / Auto Seasonal controls, 2-column grid of all 8 Cultural
 *         &amp; Holiday packs, real-time Particle Intensity slider + Reduce Motion toggle, and
 *         Telegram Integration switches (Header/Drawer, Title Hat, Chat Background).</li>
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
            final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            final UiDesign.Palette initialPalette = UiDesign.Palette.of(Theme.isLight());

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity,
                    initialPalette,
                    mediumTf,
                    Translator.get(Keys.DesignStudioTitle),
                    0.90f,
                    680).setFixedHeight(true);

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
                populateStyleTab(activity, tabs.pages[TAB_STYLE], fresh, mediumTf, rtl, onDesignChanged, notifyAndRebind);
                populateAtmosphereTab(activity, tabs.pages[TAB_ATMOSPHERE], fresh, mediumTf, rtl, onDesignChanged, notifyAndRebind);

                tabs.restoreScrollY(TAB_STYLE, scroll0);
                tabs.restoreScrollY(TAB_ATMOSPHERE, scroll1);
            };

            populateStyleTab(activity, tabs.pages[TAB_STYLE], initialPalette, mediumTf, rtl, onDesignChanged, notifyAndRebind);
            populateAtmosphereTab(activity, tabs.pages[TAB_ATMOSPHERE], initialPalette, mediumTf, rtl, onDesignChanged, notifyAndRebind);

            sheet.present(initialPalette.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /** Formats a live summary subtitle for the Appearance tab entry card. */
    public static String formatEntrySubtitle(DesignConfig.State cfg, AtmospherePack activePack) {
        if (cfg == null) return Translator.get(Keys.DesignStudioDesc);
        String paletteLabel = resolvePaletteLabel(cfg);
        String atmLabel = resolveAtmosphereLabel(cfg, activePack);
        StringBuilder sb = new StringBuilder();
        sb.append(paletteLabel);
        if (!atmLabel.isEmpty()) {
            sb.append(" · ").append(atmLabel);
        }
        if (cfg.applyThemeToTelegram) {
            sb.append(" · Telegram");
        }
        if (cfg.amoledBlackTelegram) {
            sb.append(" · AMOLED");
        }
        return sb.toString();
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
            return ct != null && !TextUtils.isEmpty(ct.name)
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
                return Translator.get(Keys.DesignAtmosphereAuto) + " · " + Translator.get(activePack.titleKey);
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
            final Runnable notifyAndRebind) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        final PaletteSource currentSource = cfg.resolvePaletteSource();

        // 1. Surface Material 2x2 Gallery Card
        LinearLayout matCard = UiSheetComponents.createCard(activity, p);
        matCard.addView(buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiDesign.ICON_PALETTE,
                Translator.get(Keys.DesignSurfaceMaterial),
                Translator.get(activeMaterial.labelKey)));
        matCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout matGrid = new LinearLayout(activity);
        matGrid.setOrientation(LinearLayout.VERTICAL);
        matGrid.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12));

        SurfaceMaterial[] materials = SurfaceMaterial.values();
        for (int rowIdx = 0; rowIdx < materials.length; rowIdx += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            if (rowIdx > 0) {
                LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
                rLp.topMargin = dp(activity, 8);
                row.setLayoutParams(rLp);
            } else {
                row.setLayoutParams(UiSheetComponents.matchWrap());
            }

            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= materials.length) break;
                final SurfaceMaterial m = materials[idx];
                boolean selected = (m == activeMaterial);
                LinearLayout tile = buildMaterialCard(activity, p, mediumTf, rtl, m, selected, () -> {
                    if (m != DesignConfig.getCurrentMaterial()) {
                        DesignConfig.setMaterial(m);
                        notifyAndRebind.run();
                    }
                });
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) tLp.setMarginEnd(dp(activity, 4));
                else tLp.setMarginStart(dp(activity, 4));
                row.addView(tile, tLp);
            }
            matGrid.addView(row);
        }
        matCard.addView(matGrid);
        page.addView(matCard, UiSheetComponents.matchWrap());

        // 2. Color Palette Card (2x2 Source Grid + Contextual Preset / Custom Swatch Tray)
        LinearLayout palCard = UiSheetComponents.createCard(activity, p);
        palCard.addView(buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                Color.rgb(124, 77, 255), UiDesign.ICON_SPARKLES,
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
        srcGrid.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));

        float chipRadius = dp(activity, p.usesFloatingChrome ? 11f : 9f);
        for (int rowIdx = 0; rowIdx < sources.length; rowIdx += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = dp(activity, 8);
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
                chip.setMinimumHeight(dp(activity, 40));
                chip.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(chipRadius);
                bg.setColor(active ? p.accentBlue : p.accentSoft);
                chip.setBackground(bg);
                chip.setTextColor(active ? Color.WHITE : p.textPrimary);
                chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipRadius));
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
                if (col == 0) cLp.setMarginEnd(dp(activity, 4));
                else cLp.setMarginStart(dp(activity, 4));
                row.addView(chip, cLp);
            }
            srcGrid.addView(row);
        }
        palCard.addView(srcGrid);

        // Named Preset Swatches when Preset is active
        if (currentSource == PaletteSource.PRESET) {
            palCard.addView(UiSheetComponents.createDivider(activity, p));
            WrapFlowLayout presetFlow = new WrapFlowLayout(activity, dp(activity, 8), dp(activity, 8), rtl);
            presetFlow.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));
            for (final PaletteEngine.PalettePreset preset : PaletteEngine.PRESETS) {
                boolean sel = preset.id.equals(cfg.palettePreset);
                int c0 = p.light ? preset.accentLight : preset.accentDark;
                int c1 = p.light ? preset.secondaryLight : preset.secondaryDark;
                presetFlow.addView(buildNamedSwatchChip(
                        activity, p, mediumTf, rtl,
                        Translator.get(preset.labelKey), c0, c1, sel, () -> {
                            DesignConfig.setPalettePreset(preset.id);
                            notifyAndRebind.run();
                        }));
            }
            palCard.addView(presetFlow, UiSheetComponents.matchWrap());
        } else if (currentSource == PaletteSource.CUSTOM && !cfg.customThemes.isEmpty()) {
            palCard.addView(UiSheetComponents.createDivider(activity, p));
            WrapFlowLayout customFlow = new WrapFlowLayout(activity, dp(activity, 8), dp(activity, 8), rtl);
            customFlow.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));
            for (final CustomThemeSpec ct : cfg.customThemes) {
                boolean sel = ct.id.equals(cfg.activeCustomThemeId);
                int c0 = ContrastGuard.parseHexColor(p.light ? ct.accentLight : ct.accentDark, p.accentBlue);
                int c1 = ContrastGuard.parseHexColor(p.light ? ct.secondaryLight : ct.secondaryDark, p.accentBlue);
                customFlow.addView(buildNamedSwatchChip(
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
        tgThemeCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf,
                Translator.get(Keys.DesignTelegramThemeSection),
                Color.rgb(14, 165, 233), UiDesign.ICON_TELEGRAM));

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
        tgThemeCard.addView(themeSubGroup, UiSheetComponents.matchWrap());

        // Chat Background Replacement Selector (Telegram / Gradient / Pattern / Custom Photo)
        tgThemeCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout wpWrap = new LinearLayout(activity);
        wpWrap.setOrientation(LinearLayout.VERTICAL);
        wpWrap.setPadding(dp(activity, 14), dp(activity, 13), dp(activity, 14), dp(activity, 12));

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
        wpTop.setPadding(dp(activity, 2), 0, dp(activity, 2), dp(activity, 10));

        TextView wpLabel = new TextView(activity);
        wpLabel.setText(Translator.get(Keys.DesignChatWallpaperMode));
        wpLabel.setTextColor(p.textPrimary);
        wpLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        wpLabel.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        wpLabel.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView wpPill = createCompactPill(activity, p, mediumTf, activeWpLabel);
        LinearLayout.LayoutParams wpLblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams wpValLp = UiSheetComponents.wrapWrap();
            wpValLp.rightMargin = dp(activity, 10);
            wpTop.addView(wpPill, wpValLp);
            wpTop.addView(wpLabel, wpLblLp);
        } else {
            wpLblLp.rightMargin = dp(activity, 10);
            wpTop.addView(wpLabel, wpLblLp);
            wpTop.addView(wpPill);
        }
        wpWrap.addView(wpTop);

        final Runnable pickCustomChatPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            MessageStorage.getStorage().post(() -> {
                boolean saved = ChatWallpaperEngine.saveCustomWallpaperFromUri(activity, uri);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
                    if (!saved) {
                        Toast.makeText(activity, Translator.get(Keys.DesignChatWallpaperFailedToast), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    DesignConfig.bumpTelegramChatWallpaperImageVersion();
                    DesignConfig.setTelegramChatWallpaperMode(DesignConfig.WALLPAPER_MODE_IMAGE);
                    Toast.makeText(activity, Translator.get(Keys.DesignChatWallpaperSavedToast), Toast.LENGTH_SHORT).show();
                    notifyAndRebind.run();
                });
            });
        });

        for (int rowIdx = 0; rowIdx < wpModes.length; rowIdx += 2) {
            LinearLayout wpRow = new LinearLayout(activity);
            wpRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = dp(activity, 8);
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
                chip.setMinimumHeight(dp(activity, 38));
                chip.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(chipRadius);
                bg.setColor(active ? p.accentBlue : p.accentSoft);
                chip.setBackground(bg);
                chip.setTextColor(active ? Color.WHITE : p.textPrimary);
                chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipRadius));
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
                if (col == 0) cLp.setMarginEnd(dp(activity, 4));
                else cLp.setMarginStart(dp(activity, 4));
                wpRow.addView(chip, cLp);
            }
            wpWrap.addView(wpRow);
        }

        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(currentWpMode)) {
            boolean hasPhoto = ChatWallpaperEngine.hasCustomWallpaper(activity);
            LinearLayout photoActions = new LinearLayout(activity);
            photoActions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams paLp = UiSheetComponents.matchWrap();
            paLp.topMargin = dp(activity, 10);

            TextView pickBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.DesignChatWallpaperPickImage),
                    UiSheetComponents.BUTTON_SECONDARY);
            pickBtn.setOnClickListener(v -> pickCustomChatPhoto.run());

            if (hasPhoto) {
                LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, dp(activity, 40), 1f);
                p1.setMarginEnd(dp(activity, 8));
                photoActions.addView(pickBtn, p1);

                TextView clearBtn = UiSheetComponents.createActionButton(
                        activity, p, mediumTf,
                        Translator.get(Keys.DesignChatWallpaperClearImage),
                        UiSheetComponents.BUTTON_SECONDARY);
                clearBtn.setTextColor(Color.rgb(229, 72, 77));
                clearBtn.setOnClickListener(v -> {
                    ChatWallpaperEngine.clearCustomWallpaper(activity);
                    DesignConfig.bumpTelegramChatWallpaperImageVersion();
                    DesignConfig.setTelegramChatWallpaperMode(DesignConfig.WALLPAPER_MODE_TELEGRAM);
                    notifyAndRebind.run();
                });
                photoActions.addView(clearBtn, new LinearLayout.LayoutParams(0, dp(activity, 40), 1f));
            } else {
                photoActions.addView(pickBtn, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 40)));
            }
            wpWrap.addView(photoActions, paLp);
        }
        tgThemeCard.addView(wpWrap);

        // Chat Wallpaper Dimming slider (always active, independent of theme colors)
        tgThemeCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout dimWrap = new LinearLayout(activity);
        dimWrap.setOrientation(LinearLayout.VERTICAL);
        dimWrap.setPadding(dp(activity, 16), dp(activity, 13), dp(activity, 16), dp(activity, 10));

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

        final TextView dimPill = createCompactPill(activity, p, mediumTf, cfg.telegramChatWallpaperDim + "%");
        LinearLayout.LayoutParams dimLblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams dimValLp = UiSheetComponents.wrapWrap();
            dimValLp.rightMargin = dp(activity, 12);
            dimTop.addView(dimPill, dimValLp);
            dimTop.addView(dimLabel, dimLblLp);
        } else {
            dimLblLp.rightMargin = dp(activity, 12);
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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 34));
        dimSlLp.topMargin = dp(activity, 4);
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
        studioCard.addView(buildStudioLauncherRow(
                activity, p, mediumTf, rtl,
                Translator.get(Keys.DesignCustomStudioOpen),
                Translator.get(Keys.DesignCustomStudioOpenDesc),
                studioBadgeText,
                () -> CustomThemeStudioSheet.show(activity, notifyAndRebind)));
        page.addView(studioCard, UiSheetComponents.topMarginLp(activity, 12));
    }

    // -------------------------------------------------------------------------
    // Tab 2: Atmosphere & Holidays
    // -------------------------------------------------------------------------

    private static void populateAtmosphereTab(
            final Activity activity,
            final LinearLayout page,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final Runnable onDesignChanged,
            final Runnable notifyAndRebind) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final AtmospherePack activePack = AtmosphereEngine.resolveActivePack();

        // 1. Live Interactive Atmosphere Preview Banner
        final ParticleOverlayView[] previewParticlesHolder = new ParticleOverlayView[1];
        FrameLayout previewBanner = buildAtmospherePreviewBanner(
                activity, p, mediumTf, rtl, cfg, activePack, previewParticlesHolder);
        page.addView(previewBanner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 108)));

        // 2. Mode & 2-Column Cultural Pack Grid Card
        LinearLayout packsCard = UiSheetComponents.createCard(activity, p);
        int packAccent = activePack.isActive()
                ? (p.light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;
        packsCard.addView(buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                packAccent, UiDesign.ICON_SPARKLES,
                Translator.get(Keys.DesignAtmosphere),
                resolveAtmosphereLabel(cfg, activePack)));
        packsCard.addView(UiSheetComponents.createDivider(activity, p));

        // Quick Mode Row: Off | Auto Seasonal
        LinearLayout modeRow = new LinearLayout(activity);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12));

        boolean isOff = AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode);
        boolean isAuto = AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode);
        float modeRadius = dp(activity, p.usesFloatingChrome ? 11f : 9f);

        TextView offBtn = buildModePill(activity, p, mediumTf,
                Translator.get(Keys.DesignAtmosphereOff), isOff, modeRadius, () -> {
                    if (!AtmosphereEngine.MODE_OFF.equals(DesignConfig.getState().atmosphereMode)) {
                        DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_OFF, AtmospherePacks.ID_NONE);
                        notifyAndRebind.run();
                    }
                });
        TextView autoBtn = buildModePill(activity, p, mediumTf,
                Translator.get(Keys.DesignAtmosphereAuto), isAuto, modeRadius, () -> {
                    if (!AtmosphereEngine.MODE_AUTO.equals(DesignConfig.getState().atmosphereMode)) {
                        DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_AUTO, AtmospherePacks.ID_NONE);
                        notifyAndRebind.run();
                    }
                });

        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        m1.setMarginEnd(dp(activity, 4));
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        m2.setMarginStart(dp(activity, 4));
        modeRow.addView(offBtn, m1);
        modeRow.addView(autoBtn, m2);
        packsCard.addView(modeRow);

        packsCard.addView(UiSheetComponents.createDivider(activity, p));

        // 2-Column Grid of all 8 Cultural & Holiday Packs
        List<AtmospherePack> allPacks = AtmospherePacks.allBuiltIn();
        LinearLayout packGrid = new LinearLayout(activity);
        packGrid.setOrientation(LinearLayout.VERTICAL);
        packGrid.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 10));

        for (int rowIdx = 0; rowIdx < allPacks.size(); rowIdx += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = dp(activity, 8);
            row.setLayoutParams(rLp);

            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= allPacks.size()) break;
                final AtmospherePack pk = allPacks.get(idx);
                boolean selected = AtmosphereEngine.MODE_PACK.equals(cfg.atmosphereMode)
                        && pk.id.equals(cfg.atmospherePackId);
                LinearLayout tile = buildPackGridTile(activity, p, mediumTf, rtl, pk, selected, () -> {
                    DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_PACK, pk.id);
                    notifyAndRebind.run();
                });
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) tLp.setMarginEnd(dp(activity, 4));
                else tLp.setMarginStart(dp(activity, 4));
                row.addView(tile, tLp);
            }
            packGrid.addView(row);
        }
        packsCard.addView(packGrid);

        if (activePack.isActive() && !activePack.subtitleKey.isEmpty()) {
            UiSheetComponents.addCardHint(activity, p, rtl, packsCard, Translator.get(activePack.subtitleKey));
        }
        page.addView(packsCard, UiSheetComponents.topMarginLp(activity, 12));

        // 3. Particle Intensity & Reduce Motion Card
        LinearLayout motionCard = UiSheetComponents.createCard(activity, p);
        boolean hasPack = activePack.isActive();
        motionCard.setAlpha(hasPack ? 1f : 0.48f);

        LinearLayout sliderWrap = new LinearLayout(activity);
        sliderWrap.setOrientation(LinearLayout.VERTICAL);
        sliderWrap.setPadding(dp(activity, 16), dp(activity, 13), dp(activity, 16), dp(activity, 10));

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView labelTv = new TextView(activity);
        labelTv.setText(Translator.get(Keys.DesignAtmosphereIntensity));
        labelTv.setTextColor(p.textPrimary);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        labelTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        final TextView valPill = createCompactPill(activity, p, mediumTf, cfg.particleIntensity + "%");
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams valLp = UiSheetComponents.wrapWrap();
            valLp.rightMargin = dp(activity, 12);
            topRow.addView(valPill, valLp);
            topRow.addView(labelTv, lblLp);
        } else {
            lblLp.rightMargin = dp(activity, 12);
            topRow.addView(labelTv, lblLp);
            topRow.addView(valPill);
        }
        sliderWrap.addView(topRow);

        UiDesign.UiSliderView intensitySlider = new UiDesign.UiSliderView(
                activity, p, 0, 100, 5, cfg.particleIntensity, rtl);
        intensitySlider.setEnabledState(hasPack && !cfg.reducedMotion);
        intensitySlider.setOnValueChangeListener((v, fromUser, finished) -> {
            valPill.setText(v + "%");
            ParticleOverlayView pov = previewParticlesHolder[0];
            if (pov != null && activePack.isActive()) {
                DesignConfig.State st = DesignConfig.getStateCopy();
                st.particleIntensity = v;
                float dens = st.reducedMotion ? 0f : AtmosphereEngine.resolveEffectiveParticleDensity(st, activePack);
                pov.configure(activePack, p.light, dens);
            }
            if (finished) {
                DesignConfig.setParticleIntensity(v);
                if (onDesignChanged != null) onDesignChanged.run();
            }
        });
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 34));
        slLp.topMargin = dp(activity, 4);
        sliderWrap.addView(intensitySlider, slLp);
        motionCard.addView(sliderWrap);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, motionCard,
                Translator.get(Keys.DesignReducedMotion),
                Translator.get(Keys.DesignReducedMotionDesc),
                () -> DesignConfig.getState().reducedMotion,
                checked -> {
                    DesignConfig.setReducedMotion(checked);
                    intensitySlider.setEnabledState(hasPack && !checked);
                    ParticleOverlayView pov = previewParticlesHolder[0];
                    if (pov != null && activePack.isActive()) {
                        DesignConfig.State st = DesignConfig.getState();
                        float dens = checked ? 0f : AtmosphereEngine.resolveEffectiveParticleDensity(st, activePack);
                        pov.configure(activePack, p.light, dens);
                    }
                },
                onDesignChanged,
                true);
        page.addView(motionCard, UiSheetComponents.topMarginLp(activity, 12));

        // 4. Telegram Integration Card
        LinearLayout tgCard = UiSheetComponents.createCard(activity, p);
        tgCard.addView(CreditsSheet.createSectionHeaderRow(
                activity, p, mediumTf,
                Translator.get(Keys.DesignSectionTelegram),
                Color.rgb(14, 165, 233), UiDesign.ICON_TELEGRAM));

        final LinearLayout tgSubGroup = new LinearLayout(activity);
        tgSubGroup.setOrientation(LinearLayout.VERTICAL);

        UiSheetComponents.addToggleRow(
                activity, p, mediumTf, rtl, tgCard,
                Translator.get(Keys.DesignAtmosphereTelegramOverlay),
                Translator.get(Keys.DesignAtmosphereTelegramOverlayDesc),
                () -> DesignConfig.getState().applyAtmosphereToTelegram,
                checked -> {
                    DesignConfig.setApplyAtmosphereToTelegram(checked);
                    tgSubGroup.animate().alpha(checked ? 1f : 0.45f).setDuration(160).start();
                },
                onDesignChanged,
                true);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, tgSubGroup,
                Translator.get(Keys.DesignAtmosphereTitleHat),
                Translator.get(Keys.DesignAtmosphereTitleHatDesc),
                () -> DesignConfig.getState().applyAtmosphereTitleHat,
                DesignConfig::setApplyAtmosphereTitleHat,
                onDesignChanged,
                true);

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, tgSubGroup,
                Translator.get(Keys.DesignAtmosphereChatBg),
                Translator.get(Keys.DesignAtmosphereChatBgDesc),
                () -> DesignConfig.getState().applyAtmosphereChatBg,
                DesignConfig::setApplyAtmosphereChatBg,
                onDesignChanged,
                true);

        tgSubGroup.setAlpha(cfg.applyAtmosphereToTelegram ? 1f : 0.45f);
        tgCard.addView(tgSubGroup, UiSheetComponents.matchWrap());
        page.addView(tgCard, UiSheetComponents.topMarginLp(activity, 12));
    }

    // -------------------------------------------------------------------------
    // Reusable Visual Building Blocks
    // -------------------------------------------------------------------------

    private static FrameLayout buildAtmospherePreviewBanner(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            DesignConfig.State cfg,
            AtmospherePack activePack,
            ParticleOverlayView[] particlesHolder) {
        FrameLayout box = new FrameLayout(ctx);
        float radius = dp(ctx, p.cardRadiusDp);
        int wash = activePack.isActive()
                ? (p.light ? activePack.backdropWashLight : activePack.backdropWashDark)
                : Color.TRANSPARENT;
        int baseFill = ContrastGuard.compositeOver(wash, p.cardFillTop);
        int endFill = ContrastGuard.compositeOver(
                ContrastGuard.withAlpha(activePack.isActive()
                        ? (p.light ? activePack.secondaryLight : activePack.secondaryDark)
                        : p.accentBlue, p.light ? 22 : 34),
                p.baseBg);

        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{baseFill, endFill});
        bg.setCornerRadius(radius);
        bg.setStroke(Math.max(1, dp(ctx, 0.85f)), p.cardBorderTop);
        box.setBackground(bg);
        box.setClipToOutline(true);
        box.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });

        // Header motif garland
        if (activePack.isActive() && activePack.headerMotif != AtmospherePack.HeaderMotif.NONE) {
            AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(ctx);
            headerDecor.configure(activePack, p.light);
            box.addView(headerDecor, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 32), Gravity.TOP));
        }

        // Live animated particles
        ParticleOverlayView particles = new ParticleOverlayView(ctx);
        float dens = (activePack.isActive() && !cfg.reducedMotion)
                ? AtmosphereEngine.resolveEffectiveParticleDensity(cfg, activePack)
                : 0f;
        particles.configure(activePack, p.light, dens);
        particlesHolder[0] = particles;
        box.addView(particles, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Bottom status strip inside preview
        LinearLayout infoRow = new LinearLayout(ctx);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 12));

        int accent = activePack.isActive()
                ? (p.light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;

        FrameLayout emblemBadge = new FrameLayout(ctx);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(ctx, 11));
        badgeBg.setColor(ContrastGuard.withAlpha(accent, p.light ? 30 : 48));
        badgeBg.setStroke(Math.max(1, dp(ctx, 0.8f)), ContrastGuard.withAlpha(accent, 90));
        emblemBadge.setBackground(badgeBg);

        ImageView emblemIv = new ImageView(ctx);
        emblemIv.setImageDrawable(activePack.isActive()
                ? AtmosphereArtwork.createPackIconDrawable(activePack, accent)
                : UiDesign.UiIcons.iconDrawable(UiDesign.ICON_SPARKLES, accent));
        emblemBadge.addView(emblemIv, new FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.CENTER));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(activePack.isActive()
                ? (!activePack.customTitle.isEmpty() ? activePack.customTitle : Translator.get(activePack.titleKey))
                : Translator.get(Keys.DesignAtmosphereOff));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        String subLine;
        if (activePack.isActive() && !activePack.greetingKey.isEmpty()) {
            subLine = Translator.get(activePack.greetingKey);
        } else if (AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode)) {
            subLine = Translator.get(Keys.DesignAtmosphereAuto);
        } else {
            subLine = Translator.get(Keys.DesignAtmosphere);
        }
        TextView subTv = new TextView(ctx);
        subTv.setText(subLine);
        subTv.setTextColor(activePack.isActive() ? accent : p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setTypeface(mediumTf);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(subTv);

        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 36));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            badgeLp.leftMargin = dp(ctx, 12);
            infoRow.addView(textCol, textLp);
            infoRow.addView(emblemBadge, badgeLp);
        } else {
            badgeLp.rightMargin = dp(ctx, 12);
            infoRow.addView(emblemBadge, badgeLp);
            infoRow.addView(textCol, textLp);
        }

        box.addView(infoRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return box;
    }

    private static LinearLayout buildCardHeaderWithPill(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int badgeColor,
            int iconType,
            String title,
            String pillText) {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(ctx, 16), dp(ctx, 13), dp(ctx, 16), dp(ctx, 11));

        ImageView badge = new ImageView(ctx);
        badge.setImageDrawable(UiDesign.UiIcons.badgeDrawable(p, badgeColor, dp(ctx, 8), iconType, Color.WHITE));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(ctx, 26), dp(ctx, 26));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextColor(p.accentBlue);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView pill = createCompactPill(ctx, p, mediumTf, pillText);
        LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();

        if (rtl) {
            pillLp.rightMargin = dp(ctx, 10);
            badgeLp.leftMargin = dp(ctx, 10);
            header.addView(pill, pillLp);
            header.addView(titleTv, titleLp);
            header.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = dp(ctx, 10);
            pillLp.leftMargin = dp(ctx, 10);
            header.addView(badge, badgeLp);
            header.addView(titleTv, titleLp);
            header.addView(pill, pillLp);
        }
        return header;
    }

    private static LinearLayout buildMaterialCard(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            SurfaceMaterial material,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 10));

        float r = dp(ctx, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, dp(ctx, selected ? 1.6f : 0.75f)), selected ? p.accentBlue : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        FrameLayout thumbBox = new FrameLayout(ctx);
        MaterialThumbView thumb = new MaterialThumbView(ctx, material, p.light);
        thumbBox.addView(thumb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 56)));

        if (selected) {
            FrameLayout checkCircle = new FrameLayout(ctx);
            GradientDrawable cBg = new GradientDrawable();
            cBg.setShape(GradientDrawable.OVAL);
            cBg.setColor(p.accentBlue);
            checkCircle.setBackground(cBg);
            ImageView checkIv = new ImageView(ctx);
            checkIv.setImageDrawable(UiDesign.UiIcons.checkIcon(Color.WHITE));
            checkCircle.addView(checkIv, new FrameLayout.LayoutParams(dp(ctx, 12), dp(ctx, 12), Gravity.CENTER));
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                    dp(ctx, 18), dp(ctx, 18), Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            cLp.setMargins(dp(ctx, 5), dp(ctx, 5), dp(ctx, 5), dp(ctx, 5));
            thumbBox.addView(checkCircle, cLp);
        }
        tile.addView(thumbBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 56)));

        TextView lbl = new TextView(ctx);
        lbl.setText(Translator.get(material.labelKey));
        lbl.setTextColor(selected ? p.accentBlue : p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        lbl.setTypeface(mediumTf);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams lLp = UiSheetComponents.matchWrap();
        lLp.topMargin = dp(ctx, 7);
        tile.addView(lbl, lLp);

        TextView desc = new TextView(ctx);
        desc.setText(Translator.get(material.descKey));
        desc.setTextColor(p.textSecondary);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        desc.setLineSpacing(dp(ctx, 1f), 1f);
        desc.setMaxLines(2);
        desc.setMinLines(2);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        desc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        desc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams dLp = UiSheetComponents.matchWrap();
        dLp.topMargin = dp(ctx, 2);
        tile.addView(desc, dLp);

        return tile;
    }

    private static LinearLayout buildNamedSwatchChip(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String label,
            int colorPrimary,
            int colorSecondary,
            boolean selected,
            Runnable onClick) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(dp(ctx, 36));
        chip.setPadding(dp(ctx, 10), dp(ctx, 7), dp(ctx, 12), dp(ctx, 7));

        float r = dp(ctx, 11);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? ContrastGuard.withAlpha(colorPrimary, p.light ? 28 : 48) : p.pillFillTop);
        bg.setStroke(Math.max(1, dp(ctx, selected ? 1.5f : 0.75f)), selected ? colorPrimary : p.divider);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        UiDesign.attachPressScale(chip);
        chip.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        View dot = new View(ctx);
        GradientDrawable dotBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{colorPrimary, colorSecondary});
        dotBg.setShape(GradientDrawable.OVAL);
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(ctx, 15), dp(ctx, 15));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(selected ? colorPrimary : p.textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        tv.setSingleLine(true);

        if (rtl) {
            dotLp.leftMargin = dp(ctx, 7);
            chip.addView(tv);
            chip.addView(dot, dotLp);
        } else {
            dotLp.rightMargin = dp(ctx, 7);
            chip.addView(dot, dotLp);
            chip.addView(tv);
        }
        return chip;
    }

    private static TextView buildModePill(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            String label,
            boolean active,
            float radius,
            Runnable onClick) {
        TextView btn = new TextView(ctx);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(dp(ctx, 38));
        btn.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(active ? p.accentBlue : p.accentSoft);
        btn.setBackground(bg);
        btn.setTextColor(active ? Color.WHITE : p.textPrimary);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        UiDesign.attachPressScale(btn);
        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        return btn;
    }

    private static LinearLayout buildPackGridTile(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AtmospherePack pack,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setMinimumHeight(dp(ctx, 52));
        tile.setPadding(dp(ctx, 10), dp(ctx, 9), dp(ctx, 10), dp(ctx, 9));

        int accent = p.light ? pack.accentLight : pack.accentDark;
        float r = dp(ctx, 13);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? ContrastGuard.withAlpha(accent, p.light ? 26 : 44) : p.pillFillTop);
        bg.setStroke(Math.max(1, dp(ctx, selected ? 1.5f : 0.75f)), selected ? accent : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        ImageView iconIv = new ImageView(ctx);
        iconIv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(pack, accent));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22));

        TextView lbl = new TextView(ctx);
        lbl.setText(Translator.get(pack.titleKey));
        lbl.setTextColor(selected ? accent : p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        lbl.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        lbl.setMaxLines(2);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        if (rtl) {
            iconLp.leftMargin = dp(ctx, 8);
            tile.addView(lbl, lblLp);
            tile.addView(iconIv, iconLp);
        } else {
            iconLp.rightMargin = dp(ctx, 8);
            tile.addView(iconIv, iconLp);
            tile.addView(lbl, lblLp);
        }
        return tile;
    }

    private static LinearLayout buildStudioLauncherRow(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            String subtitle,
            String badgeText,
            Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        row.setMinimumHeight(dp(ctx, 56));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onClick.run());

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tTv = new TextView(ctx);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tTv.setTypeface(mediumTf);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv);

        if (!TextUtils.isEmpty(subtitle)) {
            TextView sTv = new TextView(ctx);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            sTv.setLineSpacing(dp(ctx, 1.5f), 1f);
            sTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
            sLp.topMargin = dp(ctx, 2);
            textCol.addView(sTv, sLp);
        }

        TextView pill = createCompactPill(ctx, p, mediumTf, badgeText);
        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(UiDesign.UiIcons.chevronRight(p.textMuted, rtl));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(ctx, 15), dp(ctx, 15));
        LinearLayout.LayoutParams pillLp = UiSheetComponents.wrapWrap();
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        if (rtl) {
            chevLp.rightMargin = dp(ctx, 4);
            pillLp.rightMargin = dp(ctx, 10);
            row.addView(chev, chevLp);
            row.addView(pill, pillLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(ctx, 10);
            chevLp.leftMargin = dp(ctx, 4);
            row.addView(textCol, textLp);
            row.addView(pill, pillLp);
            row.addView(chev, chevLp);
        }
        return row;
    }

    private static TextView createCompactPill(Context ctx, UiDesign.Palette p, Typeface mediumTf, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.accentBlue);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMaxWidth(dp(ctx, 150));
        tv.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 10));
        bg.setColor(p.accentSoft);
        tv.setBackground(bg);
        return tv;
    }

    /** Crisp live-drawn miniature preview of each {@link SurfaceMaterial}. */
    private static final class MaterialThumbView extends View {
        private final SurfaceMaterial material;
        private final boolean light;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        MaterialThumbView(Context ctx, SurfaceMaterial material, boolean light) {
            super(ctx);
            this.material = material;
            this.light = light;
            this.d = ctx.getResources().getDisplayMetrics().density;
            this.stroke.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ColorTokens t = PaletteEngine.resolve(getContext(), light, DesignConfig.getState(), material);
            float r = 9f * d;

            rect.set(0f, 0f, w, h);
            if (material == SurfaceMaterial.NEON_AURORA || material == SurfaceMaterial.LIQUID_GLASS) {
                paint.setShader(new LinearGradient(
                        0f, 0f, w, h,
                        ContrastGuard.compositeOver(t.glowPrimary, t.baseBg),
                        ContrastGuard.compositeOver(t.glowSecondary, t.baseBg),
                        Shader.TileMode.CLAMP));
            } else {
                paint.setShader(null);
                paint.setColor(t.baseBg);
            }
            canvas.drawRoundRect(rect, r, r, paint);
            paint.setShader(null);

            float pad = 6f * d;
            paint.setColor(t.accentBlue);
            canvas.drawRoundRect(new RectF(pad, pad, w * 0.40f, pad + 4.5f * d), 2.2f * d, 2.2f * d, paint);

            float cardTop = pad + 9f * d;
            float cardR = Math.min(9f * d, t.spec.cardRadiusDp * 0.36f * d);
            RectF cardRect = new RectF(pad, cardTop, w - pad, h - pad);
            paint.setColor(t.cardFillTop);
            canvas.drawRoundRect(cardRect, cardR, cardR, paint);
            stroke.setColor(t.cardBorderTop);
            stroke.setStrokeWidth(Math.max(1f, d * 0.85f));
            canvas.drawRoundRect(cardRect, cardR, cardR, stroke);

            float cy = cardRect.centerY();
            paint.setColor(ContrastGuard.withAlpha(t.textPrimary, 150));
            canvas.drawRoundRect(new RectF(pad + 6f * d, cy - 2.2f * d, w * 0.56f, cy + 2.2f * d),
                    2.2f * d, 2.2f * d, paint);
            paint.setColor(t.switchTrackOnStart);
            canvas.drawRoundRect(new RectF(w - pad - 18f * d, cy - 4f * d, w - pad - 5f * d, cy + 4f * d),
                    4f * d, 4f * d, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(w - pad - 9f * d, cy, 2.6f * d, paint);
        }
    }

    /** Multi-row flow layout wrapping chips naturally across LTR and RTL with consistent spacing. */
    private static final class WrapFlowLayout extends ViewGroup {
        private final int hGapPx;
        private final int vGapPx;
        private final boolean rtl;

        WrapFlowLayout(Context ctx, int hGapPx, int vGapPx, boolean rtl) {
            super(ctx);
            this.hGapPx = hGapPx;
            this.vGapPx = vGapPx;
            this.rtl = rtl;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxW = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE
                    : MeasureSpec.getSize(widthMeasureSpec);
            int availW = Math.max(0, maxW - getPaddingLeft() - getPaddingRight());
            int childWSpec = MeasureSpec.makeMeasureSpec(availW, MeasureSpec.AT_MOST);
            int childHSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

            int curX = 0;
            int totalH = getPaddingTop() + getPaddingBottom();
            int rowH = 0;
            int maxRowW = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                c.measure(childWSpec, childHSpec);
                int cw = c.getMeasuredWidth();
                int ch = c.getMeasuredHeight();
                if (curX > 0 && curX + hGapPx + cw > availW) {
                    maxRowW = Math.max(maxRowW, curX);
                    totalH += rowH + vGapPx;
                    curX = cw;
                    rowH = ch;
                } else {
                    curX = curX == 0 ? cw : curX + hGapPx + cw;
                    rowH = Math.max(rowH, ch);
                }
            }
            if (rowH > 0) {
                maxRowW = Math.max(maxRowW, curX);
                totalH += rowH;
            }

            int measuredW = resolveSize(maxRowW + getPaddingLeft() + getPaddingRight(), widthMeasureSpec);
            int measuredH = resolveSize(totalH, heightMeasureSpec);
            setMeasuredDimension(measuredW, measuredH);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int padL = getPaddingLeft();
            int padR = getPaddingRight();
            int innerW = Math.max(0, (r - l) - padL - padR);
            int y = getPaddingTop();

            List<View> rowViews = new ArrayList<>();
            int rowW = 0;
            int rowH = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                int cw = c.getMeasuredWidth();
                int ch = c.getMeasuredHeight();
                if (!rowViews.isEmpty() && rowW + hGapPx + cw > innerW) {
                    layoutRow(rowViews, padL, (r - l) - padR, y, rowH);
                    y += rowH + vGapPx;
                    rowViews.clear();
                    rowW = 0;
                    rowH = 0;
                }
                rowViews.add(c);
                rowW = rowViews.size() == 1 ? cw : rowW + hGapPx + cw;
                rowH = Math.max(rowH, ch);
            }
            if (!rowViews.isEmpty()) {
                layoutRow(rowViews, padL, (r - l) - padR, y, rowH);
            }
        }

        private void layoutRow(List<View> views, int leftEdge, int rightEdge, int top, int rowH) {
            if (rtl) {
                int x = rightEdge;
                for (View c : views) {
                    int cw = c.getMeasuredWidth();
                    int ch = c.getMeasuredHeight();
                    int cy = top + (rowH - ch) / 2;
                    c.layout(x - cw, cy, x, cy + ch);
                    x -= cw + hGapPx;
                }
            } else {
                int x = leftEdge;
                for (View c : views) {
                    int cw = c.getMeasuredWidth();
                    int ch = c.getMeasuredHeight();
                    int cy = top + (rowH - ch) / 2;
                    c.layout(x, cy, x + cw, cy + ch);
                    x += cw + hGapPx;
                }
            }
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
