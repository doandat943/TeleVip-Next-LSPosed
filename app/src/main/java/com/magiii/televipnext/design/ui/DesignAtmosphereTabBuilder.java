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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiSheetComponents;

import java.util.List;

/**
 * Tab 2 ("Atmosphere & Holidays") builder extracted from {@link DesignStudioSheet}.
 */
final class DesignAtmosphereTabBuilder {

    private DesignAtmosphereTabBuilder() {}

    static void populateAtmosphereTab(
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
                ViewGroup.LayoutParams.MATCH_PARENT, DesignStudioWidgets.dp(activity, 108)));

        // 2. Mode & 2-Column Cultural Pack Grid Card
        LinearLayout packsCard = UiSheetComponents.createCard(activity, p);
        int packAccent = activePack.isActive()
                ? (p.light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;
        packsCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                packAccent, UiDesign.ICON_SPARKLES,
                Translator.get(Keys.DesignAtmosphere),
                DesignStudioSheet.resolveAtmosphereLabel(cfg, activePack)));
        packsCard.addView(UiSheetComponents.createDivider(activity, p));

        // Quick Mode Row: Off | Auto Seasonal
        LinearLayout modeRow = new LinearLayout(activity);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(
                DesignStudioWidgets.dp(activity, 14),
                DesignStudioWidgets.dp(activity, 12),
                DesignStudioWidgets.dp(activity, 14),
                DesignStudioWidgets.dp(activity, 12));

        boolean isOff = AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode);
        boolean isAuto = AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode);
        float modeRadius = DesignStudioWidgets.dp(activity, p.usesFloatingChrome ? 11f : 9f);

        TextView offBtn = DesignStudioWidgets.buildModePill(activity, p, mediumTf,
                Translator.get(Keys.DesignAtmosphereOff), isOff, modeRadius, () -> {
                    if (!AtmosphereEngine.MODE_OFF.equals(DesignConfig.getState().atmosphereMode)) {
                        DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_OFF, AtmospherePacks.ID_NONE);
                        notifyAndRebind.run();
                    }
                });
        TextView autoBtn = DesignStudioWidgets.buildModePill(activity, p, mediumTf,
                Translator.get(Keys.DesignAtmosphereAuto), isAuto, modeRadius, () -> {
                    if (!AtmosphereEngine.MODE_AUTO.equals(DesignConfig.getState().atmosphereMode)) {
                        DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_AUTO, AtmospherePacks.ID_NONE);
                        notifyAndRebind.run();
                    }
                });

        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        m1.setMarginEnd(DesignStudioWidgets.dp(activity, 4));
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        m2.setMarginStart(DesignStudioWidgets.dp(activity, 4));
        modeRow.addView(offBtn, m1);
        modeRow.addView(autoBtn, m2);
        packsCard.addView(modeRow);

        packsCard.addView(UiSheetComponents.createDivider(activity, p));

        // 2-Column Grid of all 8 Cultural & Holiday Packs
        List<AtmospherePack> allPacks = AtmospherePacks.allBuiltIn();
        LinearLayout packGrid = new LinearLayout(activity);
        packGrid.setOrientation(LinearLayout.VERTICAL);
        packGrid.setPadding(
                DesignStudioWidgets.dp(activity, 12),
                DesignStudioWidgets.dp(activity, 12),
                DesignStudioWidgets.dp(activity, 12),
                DesignStudioWidgets.dp(activity, 10));

        for (int rowIdx = 0; rowIdx < allPacks.size(); rowIdx += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = DesignStudioWidgets.dp(activity, 8);
            row.setLayoutParams(rLp);

            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= allPacks.size()) break;
                final AtmospherePack pk = allPacks.get(idx);
                boolean selected = AtmosphereEngine.MODE_PACK.equals(cfg.atmosphereMode)
                        && pk.id.equals(cfg.atmospherePackId);
                LinearLayout tile = DesignStudioWidgets.buildPackGridTile(activity, p, mediumTf, rtl, pk, selected, () -> {
                    DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_PACK, pk.id);
                    notifyAndRebind.run();
                });
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) tLp.setMarginEnd(DesignStudioWidgets.dp(activity, 4));
                else tLp.setMarginStart(DesignStudioWidgets.dp(activity, 4));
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

        LinearLayout sliderWrap = new LinearLayout(activity);
        sliderWrap.setOrientation(LinearLayout.VERTICAL);
        sliderWrap.setPadding(
                DesignStudioWidgets.dp(activity, 16),
                DesignStudioWidgets.dp(activity, 13),
                DesignStudioWidgets.dp(activity, 16),
                DesignStudioWidgets.dp(activity, 10));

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

        final TextView valPill = DesignStudioWidgets.createCompactPill(
                activity, p, mediumTf, cfg.particleIntensity + "%");
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            LinearLayout.LayoutParams valLp = UiSheetComponents.wrapWrap();
            valLp.rightMargin = DesignStudioWidgets.dp(activity, 12);
            topRow.addView(valPill, valLp);
            topRow.addView(labelTv, lblLp);
        } else {
            lblLp.rightMargin = DesignStudioWidgets.dp(activity, 12);
            topRow.addView(labelTv, lblLp);
            topRow.addView(valPill);
        }
        sliderWrap.addView(topRow);

        UiDesign.UiSliderView intensitySlider = new UiDesign.UiSliderView(
                activity, p, 0, 100, 5, cfg.particleIntensity, rtl);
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
                ViewGroup.LayoutParams.MATCH_PARENT, DesignStudioWidgets.dp(activity, 42));
        slLp.topMargin = DesignStudioWidgets.dp(activity, 4);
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

        motionCard.setAlpha(hasPack ? 1f : 0.45f);
        DesignStudioWidgets.setGroupInteractive(motionCard, hasPack);
        if (hasPack) {
            intensitySlider.setEnabledState(!cfg.reducedMotion);
        }
        page.addView(motionCard, UiSheetComponents.topMarginLp(activity, 12));

        // 4. Telegram Integration Card
        LinearLayout tgCard = UiSheetComponents.createCard(activity, p);
        tgCard.addView(UiSheetComponents.createSectionHeaderRow(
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
                    DesignStudioWidgets.setGroupInteractive(tgSubGroup, checked);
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

        UiSheetComponents.addToggleRow(
                activity, p, null, rtl, tgSubGroup,
                Translator.get(Keys.DesignAtmosphereProfile),
                Translator.get(Keys.DesignAtmosphereProfileDesc),
                () -> DesignConfig.getState().applyAtmosphereProfile,
                DesignConfig::setApplyAtmosphereProfile,
                onDesignChanged,
                true);

        tgSubGroup.setAlpha(cfg.applyAtmosphereToTelegram ? 1f : 0.45f);
        DesignStudioWidgets.setGroupInteractive(tgSubGroup, cfg.applyAtmosphereToTelegram);
        tgCard.addView(tgSubGroup, UiSheetComponents.matchWrap());
        page.addView(tgCard, UiSheetComponents.topMarginLp(activity, 12));
    }

    static FrameLayout buildAtmospherePreviewBanner(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            DesignConfig.State cfg,
            AtmospherePack activePack,
            ParticleOverlayView[] particlesHolder) {
        FrameLayout box = new FrameLayout(ctx);
        float radius = DesignStudioWidgets.dp(ctx, p.cardRadiusDp);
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
        bg.setStroke(Math.max(1, DesignStudioWidgets.dp(ctx, 0.85f)), p.cardBorderTop);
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
                    ViewGroup.LayoutParams.MATCH_PARENT, DesignStudioWidgets.dp(ctx, 32), Gravity.TOP));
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
        infoRow.setPadding(
                DesignStudioWidgets.dp(ctx, 14),
                DesignStudioWidgets.dp(ctx, 10),
                DesignStudioWidgets.dp(ctx, 14),
                DesignStudioWidgets.dp(ctx, 12));

        int rawAccent = activePack.isActive()
                ? (p.light ? activePack.accentLight : activePack.accentDark)
                : p.accentBlue;
        int bannerEffectiveBg = ContrastGuard.blend(baseFill, endFill, 0.5f);
        int safeAccentText = ContrastGuard.ensureContrast(
                rawAccent, bannerEffectiveBg, ContrastGuard.MIN_TEXT_CONTRAST);

        FrameLayout emblemBadge = new FrameLayout(ctx);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(DesignStudioWidgets.dp(ctx, 11));
        badgeBg.setColor(ContrastGuard.withAlpha(rawAccent, p.light ? 30 : 48));
        badgeBg.setStroke(Math.max(1, DesignStudioWidgets.dp(ctx, 0.8f)), ContrastGuard.withAlpha(rawAccent, 90));
        emblemBadge.setBackground(badgeBg);

        ImageView emblemIv = new ImageView(ctx);
        emblemIv.setImageDrawable(activePack.isActive()
                ? AtmosphereArtwork.createPackIconDrawable(activePack, rawAccent)
                : UiDesign.UiIcons.iconDrawable(UiDesign.ICON_SPARKLES, rawAccent));
        emblemBadge.addView(emblemIv, new FrameLayout.LayoutParams(
                DesignStudioWidgets.dp(ctx, 20), DesignStudioWidgets.dp(ctx, 20), Gravity.CENTER));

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
        subTv.setTextColor(activePack.isActive() ? safeAccentText : p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setTypeface(mediumTf);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(subTv);

        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                DesignStudioWidgets.dp(ctx, 36), DesignStudioWidgets.dp(ctx, 36));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            badgeLp.leftMargin = DesignStudioWidgets.dp(ctx, 12);
            infoRow.addView(textCol, textLp);
            infoRow.addView(emblemBadge, badgeLp);
        } else {
            badgeLp.rightMargin = DesignStudioWidgets.dp(ctx, 12);
            infoRow.addView(emblemBadge, badgeLp);
            infoRow.addView(textCol, textLp);
        }

        box.addView(infoRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return box;
    }
}
