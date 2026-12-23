package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.DesignLayerPolicy;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;

import java.util.List;

/**
 * Tab 3 ("Atmosphere & Holidays") builder extracted from {@link DesignStudioSheet}.
 */
final class DesignAtmosphereTabBuilder {

    private DesignAtmosphereTabBuilder() {}

    private static final String[] CATEGORY_KEYS = new String[]{
            Keys.DesignAtmosphereCatAll,
            Keys.DesignAtmosphereCatVietnam,
            Keys.DesignAtmosphereCatFestivals,
            Keys.DesignAtmosphereCatCulture,
            Keys.DesignAtmosphereCatStyle
    };

    private static final AtmospherePack.Category[] CATEGORY_VALUES = new AtmospherePack.Category[]{
            null,
            AtmospherePack.Category.VIETNAM,
            AtmospherePack.Category.FESTIVALS,
            AtmospherePack.Category.CULTURE,
            AtmospherePack.Category.STYLE
    };

    static void populateAtmosphereTab(
            final Activity activity,
            final LinearLayout page,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int[] selectedCategoryHolder,
            final boolean[] telegramExpanded,
            final Runnable onAtmosphereTelegramChanged,
            final Runnable notifyAndRebind,
            final UiSheetScope ui) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final AtmospherePack activePack = AtmosphereEngine.resolveActivePack();
        final boolean tintUi = DesignLayerPolicy.shouldTintUiWithAtmosphere(cfg, activePack);

        // 1. Live Interactive Atmosphere Preview Banner
        final ParticleOverlayView[] previewParticlesHolder = new ParticleOverlayView[1];
        FrameLayout previewBanner = buildAtmospherePreviewBanner(
                activity, p, mediumTf, rtl, cfg, activePack, tintUi, previewParticlesHolder);
        page.addView(previewBanner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 136)));

        // 2. Mode & 2-Column Cultural Pack Grid Card
        LinearLayout packsCard = UiSheetComponents.createCard(activity, p);
        int packAccent = tintUi
                ? (p.light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;
        packsCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                packAccent, UiVectorIcons.ICON_SPARKLES,
                Translator.get(Keys.DesignAtmosphere),
                DesignStudioSheet.resolveAtmosphereLabel(cfg, activePack)));
        packsCard.addView(UiSheetComponents.createDivider(activity, p));

        boolean isOff = AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode);
        boolean isAuto = AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode);
        String[] modeLabels = new String[]{
                Translator.get(Keys.DesignAtmosphereOff),
                Translator.get(Keys.DesignAtmosphereAuto)
        };
        UiSheetComponents.addChipGridRow(
                activity, p, mediumTf, rtl, packsCard, null, modeLabels, new int[]{2},
                () -> isOff ? 0 : (isAuto ? 1 : -1),
                idx -> {
                    String target = idx == 0 ? AtmosphereEngine.MODE_OFF : AtmosphereEngine.MODE_AUTO;
                    if (!target.equals(DesignConfig.getState().atmosphereMode)) {
                        DesignConfig.setAtmosphereMode(target, AtmospherePacks.ID_NONE);
                        notifyAndRebind.run();
                    }
                },
                false);

        packsCard.addView(UiSheetComponents.createDivider(activity, p));

        final LinearLayout packGrid = new LinearLayout(activity);
        packGrid.setOrientation(LinearLayout.VERTICAL);
        packGrid.setPadding(
                AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 8),
                AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 10));

        final int initialCat = Math.max(0, Math.min(CATEGORY_VALUES.length - 1, selectedCategoryHolder[0]));
        selectedCategoryHolder[0] = initialCat;

        HorizontalScrollView catScroll = new HorizontalScrollView(activity);
        catScroll.setHorizontalScrollBarEnabled(false);
        catScroll.setClipToPadding(false);
        catScroll.setPadding(
                AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 10),
                AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 2));

        LinearLayout catRow = new LinearLayout(activity);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        final TextView[] catChips = new TextView[CATEGORY_KEYS.length];

        final Runnable refreshChips = () -> {
            for (int i = 0; i < catChips.length; i++) {
                TextView chip = catChips[i];
                if (chip == null) continue;
                boolean active = (i == selectedCategoryHolder[0]);
                GradientDrawable cbg = new GradientDrawable();
                cbg.setCornerRadius(AndroidHelpers.dp(activity, 14));
                cbg.setColor(active ? p.accentSoft : p.pillFillTop);
                cbg.setStroke(Math.max(1, AndroidHelpers.dp(activity, active ? 1.3f : 0.75f)),
                        active ? p.accentBlue : p.divider);
                chip.setBackground(cbg);
                chip.setTextColor(active ? p.tokens.accentText : p.textSecondary);
            }
        };

        for (int i = 0; i < CATEGORY_KEYS.length; i++) {
            final int catIdx = i;
            TextView chip = new TextView(activity);
            chip.setText(Translator.get(CATEGORY_KEYS[i]));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            chip.setTypeface(mediumTf);
            chip.setSingleLine(true);
            chip.setPadding(
                    AndroidHelpers.dp(activity, 12),
                    AndroidHelpers.dp(activity, 6),
                    AndroidHelpers.dp(activity, 12),
                    AndroidHelpers.dp(activity, 6));
            chip.setOnClickListener(v -> {
                if (selectedCategoryHolder[0] != catIdx) {
                    selectedCategoryHolder[0] = catIdx;
                    refreshChips.run();
                    populatePackGrid(activity, packGrid, p, mediumTf, rtl, cfg,
                            CATEGORY_VALUES[catIdx], notifyAndRebind);
                }
            });
            LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
            if (i < CATEGORY_KEYS.length - 1) cLp.setMarginEnd(AndroidHelpers.dp(activity, 6));
            catChips[i] = chip;
            catRow.addView(chip, cLp);
        }
        refreshChips.run();
        catScroll.addView(catRow);
        packsCard.addView(catScroll, UiSheetComponents.matchWrap());

        populatePackGrid(activity, packGrid, p, mediumTf, rtl, cfg,
                CATEGORY_VALUES[initialCat], notifyAndRebind);
        packsCard.addView(packGrid);

        if (activePack.isActive() && !activePack.subtitleKey.isEmpty()) {
            UiSheetComponents.addCardHint(activity, p, rtl, packsCard, Translator.get(activePack.subtitleKey));
        }
        ui.bind(packsCard, DesignStudioSheet.OPT_ATMOSPHERE);
        page.addView(packsCard, UiSheetComponents.topMarginLp(activity, 12));

        // 3. Scenic Backdrop Toggle & Particle Intensity Card
        LinearLayout effectsCard = ui.card();
        boolean hasPack = activePack.isActive();

        ui.toggle(
                effectsCard,
                DesignStudioSheet.OPT_ATMOSPHERE_BACKDROP,
                () -> DesignConfig.getState().atmosphereBackdrop,
                DesignConfig::setAtmosphereBackdrop,
                notifyAndRebind,
                false);

        ui.slider(
                effectsCard,
                DesignStudioSheet.OPT_ATMOSPHERE_INTENSITY,
                0, 100, 5, cfg.particleIntensity,
                v -> v + "%",
                (v, fromUser, finished) -> {
                    ParticleOverlayView pov = previewParticlesHolder[0];
                    if (pov != null && activePack.isActive()) {
                        float dens = activePack.particleDensity * (Math.max(0, Math.min(100, v)) / 100f);
                        pov.configure(activePack, p.light, dens);
                    }
                    DesignConfig.setParticleIntensity(v);
                },
                true);

        effectsCard.setAlpha(hasPack ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(effectsCard, hasPack);
        page.addView(effectsCard, UiSheetComponents.topMarginLp(activity, 12));

        // 4. Telegram Integration Card (Hide Seen-style collapsible switch group)
        LinearLayout tgCard = ui.card();
        ui.sectionHeader(tgCard, Keys.DesignSectionTelegram,
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM);

        UiSheetComponents.ExpandableChildSpec[] tgChildren = new UiSheetComponents.ExpandableChildSpec[]{
                UiSheetScope.childToggle(
                        DesignStudioSheet.OPT_ATMOSPHERE_TITLE_HAT,
                        () -> DesignConfig.getState().applyAtmosphereTitleHat,
                        DesignConfig::setApplyAtmosphereTitleHat),
                UiSheetScope.childToggle(
                        DesignStudioSheet.OPT_ATMOSPHERE_CHAT_BG,
                        () -> DesignConfig.getState().applyAtmosphereChatBg,
                        DesignConfig::setApplyAtmosphereChatBg),
                UiSheetScope.childToggle(
                        DesignStudioSheet.OPT_ATMOSPHERE_PROFILE,
                        () -> DesignConfig.getState().applyAtmosphereProfile,
                        DesignConfig::setApplyAtmosphereProfile)
        };
        ui.expandableSwitchGroup(
                tgCard,
                DesignStudioSheet.OPT_ATMOSPHERE_TELEGRAM_OVERLAY,
                () -> DesignConfig.getState().applyAtmosphereToTelegram,
                DesignConfig::setApplyAtmosphereToTelegram,
                tgChildren,
                telegramExpanded,
                onAtmosphereTelegramChanged,
                true,
                false);
        tgCard.setAlpha(isOff ? 0.45f : 1f);
        UiSheetComponents.setGroupInteractive(tgCard, !isOff);
        page.addView(tgCard, UiSheetComponents.topMarginLp(activity, 12));
    }

    private static void populatePackGrid(
            Activity activity,
            LinearLayout packGrid,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            DesignConfig.State cfg,
            AtmospherePack.Category category,
            Runnable notifyAndRebind) {
        packGrid.removeAllViews();
        List<AtmospherePack> visiblePacks = AtmospherePacks.byCategory(category);
        for (int rowIdx = 0; rowIdx < visiblePacks.size(); rowIdx += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = AndroidHelpers.dp(activity, 8);
            row.setLayoutParams(rLp);

            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= visiblePacks.size()) {
                    View spacer = new View(activity);
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, 0, 1f);
                    sLp.setMarginStart(AndroidHelpers.dp(activity, 4));
                    row.addView(spacer, sLp);
                    break;
                }
                final AtmospherePack pk = visiblePacks.get(idx);
                boolean selected = AtmosphereEngine.MODE_PACK.equals(cfg.atmosphereMode)
                        && pk.id.equals(cfg.atmospherePackId);
                LinearLayout tile = DesignStudioWidgets.buildPackGridTile(activity, p, mediumTf, rtl, pk, selected, () -> {
                    if (!selected) {
                        DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_PACK, pk.id);
                        notifyAndRebind.run();
                    }
                });
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) tLp.setMarginEnd(AndroidHelpers.dp(activity, 4));
                else tLp.setMarginStart(AndroidHelpers.dp(activity, 4));
                row.addView(tile, tLp);
            }
            packGrid.addView(row);
        }
    }

    private static FrameLayout buildAtmospherePreviewBanner(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            DesignConfig.State cfg,
            AtmospherePack activePack,
            boolean tintUi,
            ParticleOverlayView[] particlesHolder) {
        FrameLayout box = new FrameLayout(ctx);
        float radius = AndroidHelpers.dp(ctx, p.cardRadiusDp);
        int opaqueCardBase = ContrastGuard.compositeOver(p.cardFillTop, p.baseBg);
        int bannerEffectiveBg = opaqueCardBase;
        if (tintUi) {
            int wash = p.light ? activePack.backdropWashLight : activePack.backdropWashDark;
            int baseFill = ContrastGuard.compositeOver(wash, opaqueCardBase);
            int endFill = ContrastGuard.compositeOver(
                    ContrastGuard.withAlpha(
                            p.light ? activePack.secondaryLight : activePack.secondaryDark,
                            p.light ? 22 : 34),
                    p.baseBg);
            bannerEffectiveBg = ContrastGuard.blend(baseFill, endFill, 0.5f);
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, new int[]{baseFill, endFill});
            bg.setCornerRadius(radius);
            bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.85f)), p.cardBorderTop);
            box.setBackground(bg);
        } else {
            box.setBackground(UiDesign.createCardDrawable(p, radius));
        }
        box.setClipToOutline(true);
        box.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });

        final boolean showBackdrop = DesignLayerPolicy.shouldShowSettingsBackdrop(cfg, activePack);
        if (showBackdrop) {
            AtmosphereArtwork.AtmosphereBackdropView backdrop =
                    new AtmosphereArtwork.AtmosphereBackdropView(ctx);
            backdrop.configure(activePack, p.light);
            box.addView(backdrop, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        if (activePack.hasHeaderDecor()) {
            AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(ctx);
            headerDecor.configure(activePack, p.light);
            box.addView(headerDecor, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(ctx, 34), Gravity.TOP));
        }

        ParticleOverlayView particles = new ParticleOverlayView(ctx);
        float dens = activePack.isActive()
                ? AtmosphereEngine.resolveEffectiveParticleDensity(cfg, activePack)
                : 0f;
        particles.configure(activePack, p.light, dens);
        particlesHolder[0] = particles;
        box.addView(particles, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout infoRow = new LinearLayout(ctx);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setPadding(
                AndroidHelpers.dp(ctx, 14),
                AndroidHelpers.dp(ctx, 16),
                AndroidHelpers.dp(ctx, 14),
                AndroidHelpers.dp(ctx, 12));
        if (showBackdrop) {
            int scrimSolid = p.light ? 0xCCF8FAFC : 0xCC0F172A;
            infoRow.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{scrimSolid, p.light ? 0x88F8FAFC : 0x880F172A, 0x00000000}));
        }

        int rawAccent = tintUi
                ? (p.light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;
        int safeAccentText = ContrastGuard.ensureContrast(
                rawAccent, bannerEffectiveBg, ContrastGuard.MIN_TEXT_CONTRAST);

        FrameLayout emblemBadge = new FrameLayout(ctx);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(AndroidHelpers.dp(ctx, 11));
        badgeBg.setColor(ContrastGuard.withAlpha(rawAccent, p.light ? 30 : 48));
        badgeBg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.8f)), ContrastGuard.withAlpha(rawAccent, 90));
        emblemBadge.setBackground(badgeBg);

        ImageView emblemIv = new ImageView(ctx);
        emblemIv.setImageDrawable(activePack.isActive()
                ? AtmosphereArtwork.createPackIconDrawable(activePack, rawAccent)
                : UiVectorIcons.iconDrawable(UiVectorIcons.ICON_SPARKLES, rawAccent));
        emblemBadge.addView(emblemIv, new FrameLayout.LayoutParams(
                AndroidHelpers.dp(ctx, 20), AndroidHelpers.dp(ctx, 20), Gravity.CENTER));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        boolean autoWaiting = !activePack.isActive() && AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode);
        TextView titleTv = new TextView(ctx);
        titleTv.setText(activePack.isActive()
                ? Translator.get(activePack.titleKey)
                : Translator.get(autoWaiting ? Keys.DesignAtmosphereAuto : Keys.DesignAtmosphereOff));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        String subLine = (activePack.isActive() && !activePack.greetingKey.isEmpty())
                ? Translator.get(activePack.greetingKey)
                : Translator.get(Keys.DesignAtmosphere);
        TextView subTv = new TextView(ctx);
        subTv.setText(subLine);
        subTv.setTextColor(tintUi ? safeAccentText : p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setTypeface(mediumTf);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(subTv);

        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                AndroidHelpers.dp(ctx, 36), AndroidHelpers.dp(ctx, 36));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            badgeLp.leftMargin = AndroidHelpers.dp(ctx, 12);
            infoRow.addView(textCol, textLp);
            infoRow.addView(emblemBadge, badgeLp);
        } else {
            badgeLp.rightMargin = AndroidHelpers.dp(ctx, 12);
            infoRow.addView(emblemBadge, badgeLp);
            infoRow.addView(textCol, textLp);
        }

        box.addView(infoRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return box;
    }
}
