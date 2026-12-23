package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.AccentColor;
import com.magiii.televipnext.design.tokens.DesignLayerPolicy;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.List;

/**
 * Unified 4-tab Design Studio bottom sheet (3 tabs on API &lt; 33 where Liquid Glass is unavailable):
 * <ul>
 *     <li><b>Tab 1 — Style:</b> Horizontal Surface Material carousel, Hide Seen-style collapsible
 *         Telegram Theme switch group, and AMOLED Pure Black toggle.</li>
 *     <li><b>Tab 2 — Wallpapers:</b> Unified Chat &amp; Main Screen switcher with live interactive
 *         preview, miniature wallpaper tiles, and synchronized blur delegated to
 *         {@link DesignWallpapersTabBuilder}.</li>
 *     <li><b>Tab 3 — Atmosphere:</b> Live preview banner, Off / Auto Seasonal / 16 Cultural,
 *         Holiday &amp; Style packs, scenic backdrop toggle, motion controls, and collapsible Telegram
 *         overlay switches delegated to {@link DesignAtmosphereTabBuilder}.</li>
 *     <li><b>Tab 4 — Glass (Android 13+):</b> Telegram native Liquid Glass optical preview, mode,
 *         presets, translucency, optics, and coverage delegated to {@link DesignLiquidGlassTabBuilder}.</li>
 * </ul>
 */
public final class DesignStudioSheet {

    private static final int TAB_STYLE = 0;
    private static final int TAB_WALLPAPERS = 1;
    private static final int TAB_ATMOSPHERE = 2;
    private static final int TAB_LIQUID_GLASS = 3;

    private static final UiOptionSpec OPT_SURFACE_MATERIAL =
            UiOptionSpec.of("SurfaceMaterial", Keys.DesignSurfaceMaterial);
    private static final UiOptionSpec OPT_ACCENT_COLOR =
            UiOptionSpec.of("AccentColor", Keys.DesignAccentColor);
    private static final UiOptionSpec OPT_BACKGROUND_TINT =
            UiOptionSpec.of("BackgroundTint", Keys.DesignBackgroundTint, Keys.DesignBackgroundTintDesc);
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

    static final UiOptionSpec OPT_CHAT_WALLPAPER_MODE =
            UiOptionSpec.of("ChatWallpaperMode", Keys.DesignChatWallpaperMode);
    static final UiOptionSpec OPT_CHAT_WALLPAPER_BLUR =
            UiOptionSpec.of("ChatWallpaperBlur", Keys.DesignChatWallpaperBlur);
    static final UiOptionSpec OPT_WALLPAPER_OVERRIDE_GROUP_THEMES =
            UiOptionSpec.of("WallpaperOverrideGroupThemes", Keys.DesignWallpaperOverrideGroupThemes, Keys.DesignWallpaperOverrideGroupThemesDesc);

    static final UiOptionSpec OPT_ATMOSPHERE =
            UiOptionSpec.of("Atmosphere", Keys.DesignAtmosphere);
    static final UiOptionSpec OPT_ATMOSPHERE_BACKDROP =
            UiOptionSpec.of("AtmosphereBackdrop", Keys.DesignAtmosphereBackdrop, Keys.DesignAtmosphereBackdropDesc);
    static final UiOptionSpec OPT_ATMOSPHERE_INTENSITY =
            UiOptionSpec.of("AtmosphereIntensity", Keys.DesignAtmosphereIntensity);
    static final UiOptionSpec OPT_ATMOSPHERE_TELEGRAM_OVERLAY =
            UiOptionSpec.of("AtmosphereTelegramOverlay", Keys.DesignAtmosphereTelegramOverlay, Keys.DesignAtmosphereTelegramOverlayDesc);
    static final UiOptionSpec OPT_ATMOSPHERE_TITLE_HAT =
            UiOptionSpec.of("AtmosphereTitleHat", Keys.DesignAtmosphereTitleHat, Keys.DesignAtmosphereTitleHatDesc);
    static final UiOptionSpec OPT_ATMOSPHERE_CHAT_BG =
            UiOptionSpec.of("AtmosphereChatBg", Keys.DesignAtmosphereChatBg, Keys.DesignAtmosphereChatBgDesc);
    static final UiOptionSpec OPT_ATMOSPHERE_PROFILE =
            UiOptionSpec.of("AtmosphereProfile", Keys.DesignAtmosphereProfile, Keys.DesignAtmosphereProfileDesc);

    static final UiOptionSpec OPT_GLASS_MODE =
            UiOptionSpec.of("GlassMode", Keys.LiquidGlassMode);
    static final UiOptionSpec OPT_GLASS_PRESET =
            UiOptionSpec.of("GlassPreset", Keys.LiquidGlassPreset);
    static final UiOptionSpec OPT_GLASS_OPACITY =
            UiOptionSpec.of("GlassOpacity", Keys.LiquidGlassOpacity);
    static final UiOptionSpec OPT_GLASS_BLUR =
            UiOptionSpec.of("GlassBlur", Keys.LiquidGlassBlur);
    static final UiOptionSpec OPT_GLASS_BUBBLE_OPACITY =
            UiOptionSpec.of("GlassBubbleOpacity", Keys.LiquidGlassBubbleOpacity);
    static final UiOptionSpec OPT_GLASS_INTENSITY =
            UiOptionSpec.of("GlassIntensity", Keys.LiquidGlassIntensity);
    static final UiOptionSpec OPT_GLASS_THICKNESS =
            UiOptionSpec.of("GlassThickness", Keys.LiquidGlassThickness);
    static final UiOptionSpec OPT_GLASS_REFRACT_INDEX =
            UiOptionSpec.of("GlassRefractIndex", Keys.LiquidGlassRefractIndex);
    static final UiOptionSpec OPT_GLASS_CHROMATIC =
            UiOptionSpec.of("GlassChromatic", Keys.LiquidGlassChromatic);
    static final UiOptionSpec OPT_GLASS_RIM =
            UiOptionSpec.of("GlassRim", Keys.LiquidGlassRim);
    static final UiOptionSpec OPT_GLASS_EXPAND_ALL =
            UiOptionSpec.of("GlassExpandAll", Keys.LiquidGlassExpandAll, Keys.LiquidGlassExpandAllDesc);
    static final UiOptionSpec OPT_GLASS_HEADER =
            UiOptionSpec.of("GlassHeader", Keys.LiquidGlassHeader, Keys.LiquidGlassHeaderDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec
            .card(Keys.DesignStudio, UiSheetSpec.TAB_APPEARANCE, Keys.DesignStudio)
            .keywords("amoled black snow santa hat non la holiday wallpaper vietnam tet trung thu sakura korea halloween fireworks banh chung la dong la te li xi hoa mai hoa dao happy new year diwali diya quran islamic arabesque fanous egypt pharaoh pyramid nordic aurora gothic rose cathedral vaporwave synthwave baroque crown botanical eucalyptus theme clean 2 neo brutal editorial paper cyber hud grid dot brutalist stationery frosted glass aurora monet atmosphere color palette emerald amber rose cyan bubble blur chat list accent surface background tint neutral tinted gradient pattern photo scenic backdrop liquid glass refraction chromatic aberration rim opacity ios translucent")
            .options(
                    OPT_SURFACE_MATERIAL,
                    OPT_ACCENT_COLOR,
                    OPT_BACKGROUND_TINT,
                    OPT_APPLY_THEME_TO_TELEGRAM,
                    OPT_TELEGRAM_ACCENTS,
                    OPT_TELEGRAM_SURFACES,
                    OPT_TELEGRAM_BUBBLES,
                    OPT_AMOLED_BLACK,
                    OPT_CHAT_WALLPAPER_MODE,
                    OPT_CHAT_WALLPAPER_BLUR,
                    OPT_WALLPAPER_OVERRIDE_GROUP_THEMES,
                    OPT_ATMOSPHERE,
                    OPT_ATMOSPHERE_BACKDROP,
                    OPT_ATMOSPHERE_INTENSITY,
                    OPT_ATMOSPHERE_TELEGRAM_OVERLAY,
                    OPT_ATMOSPHERE_TITLE_HAT,
                    OPT_ATMOSPHERE_CHAT_BG,
                    OPT_ATMOSPHERE_PROFILE,
                    OPT_GLASS_MODE,
                    OPT_GLASS_PRESET,
                    OPT_GLASS_OPACITY,
                    OPT_GLASS_BLUR,
                    OPT_GLASS_BUBBLE_OPACITY,
                    OPT_GLASS_INTENSITY,
                    OPT_GLASS_THICKNESS,
                    OPT_GLASS_REFRACT_INDEX,
                    OPT_GLASS_CHROMATIC,
                    OPT_GLASS_RIM,
                    OPT_GLASS_EXPAND_ALL,
                    OPT_GLASS_HEADER)
            .build();

    private DesignStudioSheet() {}

    static int resolveTabForOption(String optionId) {
        if (optionId == null || optionId.isEmpty()) return TAB_STYLE;
        if (optionId.equalsIgnoreCase(Keys.DesignTabStyle)
                || optionId.equalsIgnoreCase(OPT_SURFACE_MATERIAL.id)
                || optionId.equalsIgnoreCase(OPT_ACCENT_COLOR.id)
                || optionId.equalsIgnoreCase(OPT_BACKGROUND_TINT.id)
                || optionId.equalsIgnoreCase(OPT_APPLY_THEME_TO_TELEGRAM.id)
                || optionId.equalsIgnoreCase(OPT_TELEGRAM_ACCENTS.id)
                || optionId.equalsIgnoreCase(OPT_TELEGRAM_SURFACES.id)
                || optionId.equalsIgnoreCase(OPT_TELEGRAM_BUBBLES.id)
                || optionId.equalsIgnoreCase(OPT_AMOLED_BLACK.id)) {
            return TAB_STYLE;
        }
        if (optionId.equalsIgnoreCase(Keys.DesignTabWallpapers)
                || optionId.equalsIgnoreCase(OPT_CHAT_WALLPAPER_MODE.id)
                || optionId.equalsIgnoreCase(OPT_CHAT_WALLPAPER_BLUR.id)
                || optionId.equalsIgnoreCase(OPT_WALLPAPER_OVERRIDE_GROUP_THEMES.id)) {
            return TAB_WALLPAPERS;
        }
        if (optionId.equalsIgnoreCase(Keys.DesignTabAtmosphere)
                || optionId.equalsIgnoreCase(OPT_ATMOSPHERE.id)
                || optionId.equalsIgnoreCase(OPT_ATMOSPHERE_BACKDROP.id)
                || optionId.equalsIgnoreCase(OPT_ATMOSPHERE_INTENSITY.id)
                || optionId.equalsIgnoreCase(OPT_ATMOSPHERE_TELEGRAM_OVERLAY.id)
                || optionId.equalsIgnoreCase(OPT_ATMOSPHERE_TITLE_HAT.id)
                || optionId.equalsIgnoreCase(OPT_ATMOSPHERE_CHAT_BG.id)
                || optionId.equalsIgnoreCase(OPT_ATMOSPHERE_PROFILE.id)) {
            return TAB_ATMOSPHERE;
        }
        if (optionId.equalsIgnoreCase(Keys.DesignTabGlass)
                || optionId.equalsIgnoreCase(Keys.LiquidGlass)
                || optionId.equalsIgnoreCase(OPT_GLASS_MODE.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_PRESET.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_OPACITY.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_BLUR.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_BUBBLE_OPACITY.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_INTENSITY.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_THICKNESS.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_REFRACT_INDEX.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_CHROMATIC.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_RIM.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_EXPAND_ALL.id)
                || optionId.equalsIgnoreCase(OPT_GLASS_HEADER.id)) {
            return TAB_LIQUID_GLASS;
        }
        return -1;
    }

    public static void show(
            Context ctx,
            final Runnable onDesignChanged,
            final Runnable onGlassChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            final boolean rtl = Translator.isRtl();
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final UiDesign.Palette initialPalette = UiDesign.Palette.of(Theme.isLight());
            final boolean glassSupported = LiquidGlass.isSupported();
            final String[] tabKeys = new String[]{
                    Keys.DesignTabStyle, Keys.DesignTabWallpapers, Keys.DesignTabAtmosphere, Keys.DesignTabGlass
            };

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity,
                    initialPalette,
                    mediumTf,
                    Translator.get(Keys.DesignStudio),
                    0.90f,
                    680).setFixedHeight(true);
            final UiSheetScope initialUi = UiSheetScope.of(sheet, mediumTf);
            final java.util.function.Consumer<String> showSheetToast = sheet::showToast;
            final java.util.function.BooleanSupplier isSheetShowing = () ->
                    !activity.isFinishing() && !activity.isDestroyed() && sheet.dialog.isShowing();

            final String pendingTarget = sheet.getPendingNavigationTarget();
            final int resolvedInitialTab = resolveTabForOption(pendingTarget);
            final int initialTab = resolvedInitialTab >= 0 ? resolvedInitialTab : TAB_STYLE;
            final UiBottomSheet.TabController tabs = initialUi.tabs(initialTab, tabKeys);
            initialUi.bindTab(TAB_LIQUID_GLASS, Keys.LiquidGlass);

            final int[] savedMaterialScrollX = {-1};
            final int[] savedAtmosphereCategory = {0};
            final boolean[] tgThemeExpanded = {false};
            final boolean[] tgAtmosphereExpanded = {false};
            final boolean[] tabDirty = new boolean[]{true, true, true, true};
            final boolean[] dismissed = {false};
            final Runnable[] pendingPrewarm = new Runnable[1];
            final UiDesign.Palette[] activePalette = {initialPalette};
            final UiSheetScope[] activeScope = {initialUi};
            final Runnable[] rebindAll = new Runnable[1];
            final Runnable cancelPrewarm = () -> {
                if (pendingPrewarm[0] != null) {
                    MainThread.removeCallbacks(pendingPrewarm[0]);
                    pendingPrewarm[0] = null;
                }
            };
            final Runnable onAmoledToggled = () -> {
                tabDirty[TAB_WALLPAPERS] = true;
                if (onDesignChanged != null) onDesignChanged.run();
            };
            final Runnable onAtmosphereTelegramChanged = () -> {
                tabDirty[TAB_WALLPAPERS] = true;
                if (onDesignChanged != null) onDesignChanged.run();
            };
            final Runnable notifyAndRebind = () -> {
                if (onDesignChanged != null) onDesignChanged.run();
                if (rebindAll[0] != null) rebindAll[0].run();
            };
            final Runnable notifyGlass = () -> {
                if (onGlassChanged != null) onGlassChanged.run();
            };

            final java.util.function.IntConsumer populateTab = idx -> {
                UiDesign.Palette pal = activePalette[0];
                UiSheetScope scope = activeScope[0];
                if (idx == TAB_STYLE) {
                    populateStyleTab(activity, tabs.pages[TAB_STYLE], pal, mediumTf, rtl,
                            savedMaterialScrollX, tgThemeExpanded, onDesignChanged,
                            onAmoledToggled, notifyAndRebind, scope);
                } else if (idx == TAB_WALLPAPERS) {
                    DesignWallpapersTabBuilder.populateWallpapersTab(activity, tabs.pages[TAB_WALLPAPERS],
                            pal, mediumTf, rtl, notifyAndRebind, showSheetToast, isSheetShowing, scope);
                } else if (idx == TAB_ATMOSPHERE) {
                    DesignAtmosphereTabBuilder.populateAtmosphereTab(activity, tabs.pages[TAB_ATMOSPHERE],
                            pal, mediumTf, rtl, savedAtmosphereCategory, tgAtmosphereExpanded,
                            onAtmosphereTelegramChanged, notifyAndRebind, scope);
                } else if (idx == TAB_LIQUID_GLASS) {
                    DesignLiquidGlassTabBuilder.populateLiquidGlassTab(activity, tabs.pages[TAB_LIQUID_GLASS],
                            pal, mediumTf, rtl, glassSupported, notifyGlass, scope);
                }
            };
            final java.util.function.IntConsumer ensureTabFresh = idx -> {
                if (idx < 0 || idx >= tabDirty.length || !tabDirty[idx]) return;
                tabDirty[idx] = false;
                int sy = tabs.getScrollY(idx);
                populateTab.accept(idx);
                tabs.restoreScrollY(idx, sy);
            };
            tabs.setOnTabPrepareListener(ensureTabFresh);
            tabs.setOnTabChangedListener(ensureTabFresh::accept);

            final java.util.function.LongConsumer[] schedulePrewarm = new java.util.function.LongConsumer[1];
            schedulePrewarm[0] = delayMs -> {
                cancelPrewarm.run();
                if (dismissed[0] || !isSheetShowing.getAsBoolean()) return;
                Runnable tick = () -> {
                    pendingPrewarm[0] = null;
                    if (dismissed[0] || !isSheetShowing.getAsBoolean()) return;
                    int cur = tabs.getCurrentTab();
                    int next = -1;
                    boolean moreAfter = false;
                    for (int i = 0; i < tabDirty.length; i++) {
                        if (i == cur || !tabDirty[i]) continue;
                        if (next < 0) next = i;
                        else moreAfter = true;
                    }
                    if (next >= 0) {
                        ensureTabFresh.accept(next);
                        if (moreAfter) {
                            schedulePrewarm[0].accept(48L);
                        }
                    }
                };
                pendingPrewarm[0] = tick;
                MainThread.postDelayed(tick, delayMs);
            };

            rebindAll[0] = () -> {
                cancelPrewarm.run();
                UiDesign.Palette fresh = UiDesign.Palette.of(Theme.isLight());
                int curTab = Math.max(0, Math.min(tabKeys.length - 1, tabs.getCurrentTab()));
                int curScrollY = tabs.getScrollY(curTab);

                sheet.retheme(fresh);
                UiSheetScope freshUi = UiSheetScope.of(sheet, mediumTf);
                freshUi.clearBindings();
                for (int i = 0; i < tabKeys.length; i++) {
                    freshUi.bindTab(i, tabKeys[i]);
                }
                freshUi.bindTab(TAB_LIQUID_GLASS, Keys.LiquidGlass);
                activePalette[0] = fresh;
                activeScope[0] = freshUi;

                for (int i = 0; i < tabDirty.length; i++) {
                    tabDirty[i] = (i != curTab);
                }
                populateTab.accept(curTab);
                tabs.restoreScrollY(curTab, curScrollY);
                schedulePrewarm[0].accept(120L);
            };

            if (resolvedInitialTab >= 0) {
                tabDirty[initialTab] = false;
                populateTab.accept(initialTab);
                sheet.addOnEnterSettledListener(() -> schedulePrewarm[0].accept(32L));
            } else {
                for (int i = 0; i < tabKeys.length; i++) {
                    tabDirty[i] = false;
                    populateTab.accept(i);
                }
            }

            sheet.dialog.setOnDismissListener(d -> {
                dismissed[0] = true;
                cancelPrewarm.run();
                UiFilePicker.clearPendingCallback();
            });
            sheet.present(initialPalette.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Formats a concise summary subtitle for the single Appearance tab Design Studio entry card.
     */
    public static String formatEntrySubtitle(DesignConfig.State cfg, AtmospherePack activePack) {
        if (cfg == null) return Translator.get(Keys.DesignStudioDesc);
        List<String> tags = new ArrayList<>();
        if (cfg.applyThemeToTelegram) {
            tags.add("Telegram");
        }
        if (cfg.amoledBlackTelegram) {
            tags.add("AMOLED");
        }
        boolean hasAtmosphere = !AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode);
        String atmLabel = hasAtmosphere ? resolveAtmosphereLabel(cfg, activePack) : "";
        if (!atmLabel.isEmpty()) {
            tags.add(atmLabel);
        }
        if (LiquidGlass.isSupported() && LiquidGlass.hasActiveOverride()) {
            tags.add(Translator.get(Keys.LiquidGlass) + ": " + DesignLiquidGlassTabBuilder.resolveSummaryLabel());
        }
        if (tags.isEmpty()) {
            return Translator.get(Keys.DesignStudioDesc);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) sb.append(" \u00B7 ");
            sb.append(tags.get(i));
        }
        return sb.toString();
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
            return Translator.get(activePack.titleKey);
        }
        return Translator.get(Keys.DesignAtmosphereOff);
    }

    // -------------------------------------------------------------------------
    // Tab 1: Style
    // -------------------------------------------------------------------------

    private static void populateStyleTab(
            final Activity activity,
            final LinearLayout page,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int[] savedMaterialScrollX,
            final boolean[] telegramExpanded,
            final Runnable onThemeToggled,
            final Runnable onAmoledToggled,
            final Runnable notifyAndRebind,
            final UiSheetScope ui) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        final AccentColor activeColor = cfg.resolveAccentColor();

        // 1. Surface Material Horizontal Carousel Card (pure UI geometry & material)
        LinearLayout matCard = UiSheetComponents.createCard(activity, p);
        matCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiVectorIcons.ICON_UI,
                Translator.get(OPT_SURFACE_MATERIAL.titleKey),
                Translator.get(activeMaterial.labelKey)));
        matCard.addView(UiSheetComponents.createDivider(activity, p));
        matCard.addView(DesignStudioWidgets.buildMaterialCarousel(
                activity, p, mediumTf, rtl, cfg, activeMaterial, savedMaterialScrollX,
                m -> {
                    if (m != DesignConfig.getCurrentMaterial()) {
                        DesignConfig.setMaterial(m);
                        notifyAndRebind.run();
                    }
                }), UiSheetComponents.matchWrap());
        ui.bind(matCard, OPT_SURFACE_MATERIAL);
        page.addView(matCard, UiSheetComponents.matchWrap());

        // 2. Accent Color Card (Android 12+ Monet, Atmosphere pack color, and 6 curated presets)
        LinearLayout colorCard = UiSheetComponents.createCard(activity, p);
        colorCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiVectorIcons.ICON_PALETTE,
                Translator.get(OPT_ACCENT_COLOR.titleKey),
                Translator.get(activeColor.labelKey)));
        colorCard.addView(UiSheetComponents.createDivider(activity, p));
        colorCard.addView(DesignStudioWidgets.buildAccentColorPicker(
                activity, p, mediumTf, rtl, activeColor,
                DesignLayerPolicy.resolveEffectiveFallbackAccent(cfg),
                AtmosphereEngine.resolveActivePack(),
                c -> {
                    if (c != DesignConfig.getCurrentAccentColor()) {
                        DesignConfig.setAccentColor(c);
                        notifyAndRebind.run();
                    }
                }), UiSheetComponents.matchWrap());
        ui.bind(colorCard, OPT_ACCENT_COLOR);

        final String[] tintModes = new String[]{
                DesignConfig.BG_TINT_AUTO,
                DesignConfig.BG_TINT_NEUTRAL,
                DesignConfig.BG_TINT_TINTED
        };
        final String[] tintLabels = new String[]{
                Translator.get(Keys.DesignBackgroundTintAuto),
                Translator.get(Keys.DesignBackgroundTintNeutral),
                Translator.get(Keys.DesignBackgroundTintTinted)
        };
        ui.chips(
                colorCard,
                OPT_BACKGROUND_TINT,
                Translator.get(OPT_BACKGROUND_TINT.descKey),
                tintLabels,
                () -> {
                    String cur = DesignConfig.getBackgroundTint();
                    for (int i = 0; i < tintModes.length; i++) {
                        if (tintModes[i].equals(cur)) return i;
                    }
                    return 0;
                },
                idx -> {
                    String next = tintModes[Math.max(0, Math.min(idx, tintModes.length - 1))];
                    if (!next.equals(DesignConfig.getBackgroundTint())) {
                        DesignConfig.setBackgroundTint(next);
                        notifyAndRebind.run();
                    }
                },
                null,
                true);
        page.addView(colorCard, UiSheetComponents.topMarginLp(activity, 12));

        // 3. Telegram Theme Card (Hide Seen-style collapsible switch group + AMOLED Black)
        LinearLayout tgThemeCard = UiSheetComponents.createCard(activity, p);
        tgThemeCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf,
                Translator.get(Keys.DesignTelegramThemeSection),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM));

        UiSheetComponents.ExpandableChildSpec[] themeChildren = new UiSheetComponents.ExpandableChildSpec[]{
                UiSheetScope.childToggle(
                        OPT_TELEGRAM_ACCENTS,
                        () -> DesignConfig.getState().telegramThemeAccents,
                        DesignConfig::setTelegramThemeAccents),
                UiSheetScope.childToggle(
                        OPT_TELEGRAM_SURFACES,
                        () -> DesignConfig.getState().telegramThemeSurfaces,
                        DesignConfig::setTelegramThemeSurfaces),
                UiSheetScope.childToggle(
                        OPT_TELEGRAM_BUBBLES,
                        () -> DesignConfig.getState().telegramThemeBubbles,
                        DesignConfig::setTelegramThemeBubbles)
        };
        ui.expandableSwitchGroup(
                tgThemeCard,
                OPT_APPLY_THEME_TO_TELEGRAM,
                () -> DesignConfig.getState().applyThemeToTelegram,
                DesignConfig::setApplyThemeToTelegram,
                themeChildren,
                telegramExpanded,
                onThemeToggled,
                true,
                true);

        ui.toggle(
                tgThemeCard,
                OPT_AMOLED_BLACK,
                () -> DesignConfig.getState().amoledBlackTelegram,
                DesignConfig::setAmoledBlackTelegram,
                onAmoledToggled,
                true);
        page.addView(tgThemeCard, UiSheetComponents.topMarginLp(activity, 12));
    }
}
