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
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.CustomThemeStudioSheet;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.design.tokens.PaletteSource;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.settings.ui.CreditsSheet;
import com.magiii.televipnext.settings.ui.UiDesign;

import java.util.ArrayList;
import java.util.List;

/**
 * Interactive 3-Axis Design Studio card rendered at the top of Settings -> Appearance.
 * <p>
 * Design Studio section builder for the Appearance tab:
 * <ul>
 *     <li>4 live-rendered Surface Material tiles (Clean, Material You, Liquid Glass, Neon Aurora)</li>
 *     <li>Color Palette Source selector (Follow Telegram, Material You, Curated Presets, Custom Theme)</li>
 *     <li>Cultural &amp; Holiday Atmosphere Pack selector (Off, Auto Seasonal, Việt Nam — Nón Lá + 7 packs)
 *         with Particle Intensity slider</li>
 *     <li>Opt-in "Apply Atmosphere to Telegram" live toggle</li>
 *     <li>Custom Theme Studio launcher</li>
 * </ul>
 */
public final class DesignStudioSectionBuilder {

    private DesignStudioSectionBuilder() {}

    public static LinearLayout buildCard(
            final Context ctx,
            final UiDesign.Palette p,
            final boolean isRtl,
            final Runnable onDesignChanged) {
        final DesignConfig.State cfg = DesignConfig.getState();
        final SurfaceMaterial activeMaterial = cfg.resolveMaterial();
        final AtmospherePack activePack = AtmosphereEngine.resolveActivePack();

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, dp(ctx, p.cardRadiusDp)));
        card.setClipToOutline(true);
        card.setClipToPadding(false);
        if (!p.usesFloatingChrome) {
            card.setElevation(dp(ctx, 1.5f));
        }

        // 1. Section Header
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 6));

        ImageView badgeIv = new ImageView(ctx);
        badgeIv.setImageDrawable(UiDesign.UiIcons.badgeDrawable(
                p, p.accentBlue, dp(ctx, 8), UiDesign.ICON_PALETTE, Color.WHITE));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(ctx, 26), dp(ctx, 26));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(Translator.get(Keys.DesignStudioTitle));
        titleTv.setTextColor(p.accentBlue);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        if (isRtl) {
            badgeLp.leftMargin = dp(ctx, 10);
            header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            header.addView(badgeIv, badgeLp);
        } else {
            badgeLp.rightMargin = dp(ctx, 10);
            header.addView(badgeIv, badgeLp);
            header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        card.addView(header);

        // Subtitle
        TextView subTv = new TextView(ctx);
        subTv.setText(Translator.get(Keys.DesignStudioDesc));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        subTv.setPadding(dp(ctx, 16), 0, dp(ctx, 16), dp(ctx, 10));
        card.addView(subTv);

        // 2. 4-Tile Live Surface Material Strip
        LinearLayout materialRow = new LinearLayout(ctx);
        materialRow.setOrientation(LinearLayout.HORIZONTAL);
        materialRow.setPadding(dp(ctx, 12), dp(ctx, 2), dp(ctx, 12), dp(ctx, 12));

        SurfaceMaterial[] materials = SurfaceMaterial.values();
        for (int i = 0; i < materials.length; i++) {
            final SurfaceMaterial m = materials[i];
            boolean selected = (m == activeMaterial);
            LinearLayout tile = buildMaterialTile(ctx, p, m, selected, () -> {
                if (m != DesignConfig.getCurrentMaterial()) {
                    DesignConfig.setMaterial(m);
                    if (onDesignChanged != null) onDesignChanged.run();
                }
            });
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            int gap = dp(ctx, 4);
            tLp.setMargins(i == 0 ? 0 : gap, 0, i == materials.length - 1 ? 0 : gap, 0);
            materialRow.addView(tile, tLp);
        }
        card.addView(materialRow);

        // 3. Palette Source Row + Expandable Tray
        card.addView(CreditsSheet.createDivider(ctx, p));
        PaletteSource currentSource = cfg.resolvePaletteSource();
        String[] paletteLabels = new String[]{
                Translator.get(Keys.DesignPaletteTelegram),
                Translator.get(Keys.DesignPaletteMaterialYou),
                Translator.get(Keys.DesignPalettePreset),
                Translator.get(Keys.DesignPaletteCustom)
        };
        final PaletteSource[] paletteValues = PaletteSource.values();
        int selPaletteIdx = 0;
        for (int i = 0; i < paletteValues.length; i++) {
            if (paletteValues[i] == currentSource) {
                selPaletteIdx = i;
                break;
            }
        }
        String palettePillText = paletteLabels[selPaletteIdx];
        if (currentSource == PaletteSource.PRESET) {
            palettePillText = Translator.get(PaletteEngine.findPreset(cfg.palettePreset).labelKey);
        } else if (currentSource == PaletteSource.CUSTOM && cfg.getActiveCustomTheme() != null) {
            palettePillText = cfg.getActiveCustomTheme().name;
        }
        UiDesign.ValuePillBadge palettePill = UiDesign.createExpandableValuePill(ctx, p, palettePillText, isRtl);
        UiDesign.ExpandableOptionTray paletteTray = new UiDesign.ExpandableOptionTray(
                ctx, paletteLabels, selPaletteIdx, p, isRtl, palettePill.chevron);
        paletteTray.setOnOptionSelectListener((idx, commitAndCollapse) -> {
            commitAndCollapse.run();
            PaletteSource chosen = paletteValues[idx];
            DesignConfig.setPaletteSource(chosen);
            if (onDesignChanged != null) onDesignChanged.run();
        });
        LinearLayout paletteRow = buildLabeledPillRow(
                ctx, p, isRtl, null,
                Translator.get(Keys.DesignPaletteSource), null,
                palettePill.root, paletteTray::toggle);
        card.addView(paletteRow);
        card.addView(paletteTray);

        // Preset Color Swatch Strip when Preset palette is active
        if (currentSource == PaletteSource.PRESET) {
            card.addView(buildPresetSwatchRow(ctx, p, cfg.palettePreset, presetId -> {
                DesignConfig.setPalettePreset(presetId);
                if (onDesignChanged != null) onDesignChanged.run();
            }));
        }

        // 4. Atmosphere & Cultural Holidays Row + Scrollable Cultural Pack Strip
        card.addView(CreditsSheet.createDivider(ctx, p));
        String activeAtmLabel;
        if (AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode)) {
            activeAtmLabel = Translator.get(Keys.DesignAtmosphereOff);
        } else if (AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode)) {
            activeAtmLabel = Translator.get(Keys.DesignAtmosphereAuto)
                    + (activePack.isActive() && !activePack.titleKey.isEmpty()
                    ? " · " + Translator.get(activePack.titleKey) : "");
        } else {
            activeAtmLabel = !activePack.customTitle.isEmpty()
                    ? activePack.customTitle
                    : Translator.get(activePack.titleKey);
        }

        ImageView atmIcon = new ImageView(ctx);
        atmIcon.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(activePack, p.accentBlue));
        TextView atmBadge = createCompactPill(ctx, p, activeAtmLabel);
        LinearLayout atmRow = buildLabeledPillRow(
                ctx, p, isRtl, atmIcon,
                Translator.get(Keys.DesignAtmosphere),
                activePack.isActive() && !activePack.subtitleKey.isEmpty() ? Translator.get(activePack.subtitleKey) : null,
                atmBadge, null);
        card.addView(atmRow);
        card.addView(buildAtmospherePackStrip(ctx, p, cfg, onDesignChanged));

        // Particle Intensity Slider when Atmosphere is active
        if (activePack.isActive()) {
            card.addView(buildIntensitySliderRow(ctx, p, isRtl, cfg.particleIntensity, val -> {
                DesignConfig.setParticleIntensity(val);
                if (onDesignChanged != null) onDesignChanged.run();
            }));
        }

        // 5. Opt-in Telegram Atmosphere Overlay Switch (+ Title Hat & Chat Wallpaper Particles)
        card.addView(CreditsSheet.createDivider(ctx, p));
        card.addView(buildSwitchRow(
                ctx, p, isRtl,
                Translator.get(Keys.DesignAtmosphereTelegramOverlay),
                Translator.get(Keys.DesignAtmosphereTelegramOverlayDesc),
                cfg.applyAtmosphereToTelegram,
                checked -> {
                    DesignConfig.setApplyAtmosphereToTelegram(checked);
                    if (onDesignChanged != null) onDesignChanged.run();
                }));

        if (cfg.applyAtmosphereToTelegram) {
            card.addView(buildSwitchRow(
                    ctx, p, isRtl,
                    Translator.get(Keys.DesignAtmosphereTitleHat),
                    Translator.get(Keys.DesignAtmosphereTitleHatDesc),
                    cfg.applyAtmosphereTitleHat,
                    checked -> {
                        DesignConfig.setApplyAtmosphereTitleHat(checked);
                        if (onDesignChanged != null) onDesignChanged.run();
                    }));
            card.addView(buildSwitchRow(
                    ctx, p, isRtl,
                    Translator.get(Keys.DesignAtmosphereChatBg),
                    Translator.get(Keys.DesignAtmosphereChatBgDesc),
                    cfg.applyAtmosphereChatBg,
                    checked -> {
                        DesignConfig.setApplyAtmosphereChatBg(checked);
                        if (onDesignChanged != null) onDesignChanged.run();
                    }));
        }

        // 5b. Pure AMOLED Black Mode for Telegram Night/Dark Themes
        card.addView(CreditsSheet.createDivider(ctx, p));
        card.addView(buildSwitchRow(
                ctx, p, isRtl,
                Translator.get(Keys.DesignAmoledBlack),
                Translator.get(Keys.DesignAmoledBlackDesc),
                cfg.amoledBlackTelegram,
                checked -> {
                    DesignConfig.setAmoledBlackTelegram(checked);
                    if (onDesignChanged != null) onDesignChanged.run();
                }));

        // 6. Custom Theme Studio Entry Row
        card.addView(CreditsSheet.createDivider(ctx, p));
        String studioBadgeText = cfg.customThemes.isEmpty()
                ? Translator.get(Keys.DesignCustomNewFromPreset)
                : String.valueOf(cfg.customThemes.size());
        TextView studioCountPill = createCompactPill(ctx, p, studioBadgeText);
        LinearLayout studioRow = buildLabeledPillRow(
                ctx, p, isRtl, null,
                Translator.get(Keys.DesignCustomStudioOpen),
                Translator.get(Keys.DesignCustomStudioOpenDesc),
                studioCountPill, () -> {
                    if (ctx instanceof Activity) {
                        CustomThemeStudioSheet.show((Activity) ctx, onDesignChanged);
                    }
                });
        card.addView(studioRow);

        return card;
    }

    private static LinearLayout buildMaterialTile(
            Context ctx,
            UiDesign.Palette p,
            SurfaceMaterial material,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(ctx, 5), dp(ctx, 6), dp(ctx, 5), dp(ctx, 7));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 13));
        bg.setColor(selected ? p.accentSoft : Color.TRANSPARENT);
        bg.setStroke(
                Math.max(1, dp(ctx, selected ? 1.5f : 0.75f)),
                selected ? p.accentBlue : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, dp(ctx, 13)));
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> onClick.run());

        MaterialThumbView thumb = new MaterialThumbView(ctx, material, p.light);
        tile.addView(thumb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 48)));

        TextView lbl = new TextView(ctx);
        lbl.setText(Translator.get(material.labelKey));
        lbl.setTextColor(selected ? p.accentBlue : p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        lbl.setTypeface(Typeface.create(selected ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        lbl.setGravity(Gravity.CENTER);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.topMargin = dp(ctx, 5);
        tile.addView(lbl, lLp);
        return tile;
    }

    private static LinearLayout buildPresetSwatchRow(
            Context ctx, UiDesign.Palette p, String selectedPresetId, java.util.function.Consumer<String> onSelect) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 14), dp(ctx, 4), dp(ctx, 14), dp(ctx, 10));

        for (PaletteEngine.PalettePreset preset : PaletteEngine.PRESETS) {
            boolean sel = preset.id.equals(selectedPresetId);
            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(ctx, 6), dp(ctx, 6), dp(ctx, 6), dp(ctx, 6));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(ctx, 10));
            bg.setColor(sel ? p.accentSoft : Color.TRANSPARENT);
            bg.setStroke(Math.max(1, dp(ctx, sel ? 1.5f : 0.75f)), sel ? p.accentBlue : p.divider);
            chip.setBackground(bg);

            View dot = new View(ctx);
            GradientDrawable dotBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{p.light ? preset.accentLight : preset.accentDark,
                            p.light ? preset.secondaryLight : preset.secondaryDark});
            dotBg.setShape(GradientDrawable.OVAL);
            dot.setBackground(dotBg);
            chip.addView(dot, new LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18)));

            chip.setOnClickListener(v -> onSelect.accept(preset.id));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cLp.setMargins(dp(ctx, 3), 0, dp(ctx, 3), 0);
            row.addView(chip, cLp);
        }
        return row;
    }

    private static LinearLayout buildIntensitySliderRow(
            Context ctx, UiDesign.Palette p, boolean isRtl, int currentVal, java.util.function.IntConsumer onCommit) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 16), dp(ctx, 2), dp(ctx, 16), dp(ctx, 10));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView labelTv = new TextView(ctx);
        labelTv.setText(Translator.get(Keys.DesignAtmosphereIntensity));
        labelTv.setTextColor(p.textSecondary);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        labelTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        labelTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        final TextView valTv = new TextView(ctx);
        valTv.setText(currentVal + "%");
        valTv.setTextColor(p.accentBlue);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        valTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        if (isRtl) {
            top.addView(valTv);
            top.addView(labelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            top.addView(labelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(valTv);
        }
        box.addView(top);

        UiDesign.UiSliderView slider = new UiDesign.UiSliderView(ctx, p, 0, 100, 5, currentVal, isRtl);
        slider.setOnValueChangeListener((v, fromUser, finished) -> {
            valTv.setText(v + "%");
            if (finished) {
                onCommit.accept(v);
            }
        });
        box.addView(slider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 32)));
        return box;
    }

    private static HorizontalScrollView buildAtmospherePackStrip(
            Context ctx, UiDesign.Palette p, DesignConfig.State cfg, Runnable onDesignChanged) {
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(ctx, 14), dp(ctx, 2), dp(ctx, 14), dp(ctx, 10));

        // 1. Off chip
        strip.addView(buildAtmChip(ctx, p, null, Translator.get(Keys.DesignAtmosphereOff),
                AtmosphereEngine.MODE_OFF.equals(cfg.atmosphereMode), () -> {
                    DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_OFF, AtmospherePacks.ID_NONE);
                    if (onDesignChanged != null) onDesignChanged.run();
                }));

        // 2. Auto Seasonal chip
        strip.addView(buildAtmChip(ctx, p, null, Translator.get(Keys.DesignAtmosphereAuto),
                AtmosphereEngine.MODE_AUTO.equals(cfg.atmosphereMode), () -> {
                    DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_AUTO, AtmospherePacks.ID_NONE);
                    if (onDesignChanged != null) onDesignChanged.run();
                }));

        // 3. All 8 built-in cultural & holiday packs (Vietnam Nón Lá first!)
        for (final AtmospherePack pk : AtmospherePacks.allBuiltIn()) {
            boolean selected = AtmosphereEngine.MODE_PACK.equals(cfg.atmosphereMode)
                    && pk.id.equals(cfg.atmospherePackId);
            strip.addView(buildAtmChip(ctx, p, pk, Translator.get(pk.titleKey), selected, () -> {
                DesignConfig.setAtmosphereMode(AtmosphereEngine.MODE_PACK, pk.id);
                if (onDesignChanged != null) onDesignChanged.run();
            }));
        }

        hsv.addView(strip);
        return hsv;
    }

    private static LinearLayout buildAtmChip(
            Context ctx, UiDesign.Palette p, AtmospherePack pack, String label, boolean selected, Runnable onClick) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 11), dp(ctx, 6));

        int accent = pack != null ? (p.light ? pack.accentLight : pack.accentDark) : p.accentBlue;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 11));
        bg.setColor(selected ? ContrastGuard.withAlpha(accent, p.light ? 30 : 48) : p.pillFillTop);
        bg.setStroke(Math.max(1, dp(ctx, selected ? 1.4f : 0.75f)), selected ? accent : p.divider);
        chip.setBackground(bg);
        UiDesign.attachPressScale(chip);
        chip.setOnClickListener(v -> onClick.run());

        if (pack != null) {
            ImageView iv = new ImageView(ctx);
            iv.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(pack, accent));
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(ctx, 16), dp(ctx, 16));
            ivLp.setMarginEnd(dp(ctx, 6));
            chip.addView(iv, ivLp);
        }

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(selected ? accent : p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(selected ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
        tv.setSingleLine(true);
        chip.addView(tv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(ctx, 7));
        chip.setLayoutParams(lp);
        return chip;
    }

    private static LinearLayout buildSwitchRow(
            Context ctx, UiDesign.Palette p, boolean isRtl,
            String title, String subtitle, boolean checked,
            java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tTv = new TextView(ctx);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sTv = new TextView(ctx);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(sTv);
        }

        final UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(ctx, checked, p);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 28));
        if (isRtl) {
            swLp.rightMargin = dp(ctx, 12);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(ctx, 12);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        View.OnClickListener click = v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            onToggle.accept(next);
        };
        row.setOnClickListener(click);
        sw.setOnClickListener(click);
        return row;
    }

    private static LinearLayout buildLabeledPillRow(
            Context ctx, UiDesign.Palette p, boolean isRtl,
            ImageView leadingIcon,
            String title, String subtitle,
            View trailingPill, Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tTv = new TextView(ctx);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sTv = new TextView(ctx);
            sTv.setText(subtitle);
            sTv.setTextColor(p.textSecondary);
            sTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            sTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(sTv);
        }

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18));

        if (isRtl) {
            pillLp.rightMargin = dp(ctx, 10);
            row.addView(trailingPill, pillLp);
            row.addView(textCol, textLp);
            if (leadingIcon != null) {
                iconLp.leftMargin = dp(ctx, 8);
                row.addView(leadingIcon, iconLp);
            }
        } else {
            if (leadingIcon != null) {
                iconLp.rightMargin = dp(ctx, 8);
                row.addView(leadingIcon, iconLp);
            }
            textLp.rightMargin = dp(ctx, 10);
            row.addView(textCol, textLp);
            row.addView(trailingPill, pillLp);
        }
        return row;
    }

    private static TextView createCompactPill(Context ctx, UiDesign.Palette p, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.accentBlue);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMaxWidth(dp(ctx, 165));
        tv.setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5));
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
            float r = 8f * d;

            // Backdrop fill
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

            // Mini top header bar
            float pad = 5f * d;
            paint.setColor(t.accentBlue);
            canvas.drawRoundRect(new RectF(pad, pad, w * 0.42f, pad + 4f * d), 2f * d, 2f * d, paint);

            // Mini card
            float cardTop = pad + 8f * d;
            float cardR = Math.min(8f * d, t.spec.cardRadiusDp * 0.35f * d);
            RectF cardRect = new RectF(pad, cardTop, w - pad, h - pad);
            paint.setColor(t.cardFillTop);
            canvas.drawRoundRect(cardRect, cardR, cardR, paint);
            stroke.setColor(t.cardBorderTop);
            stroke.setStrokeWidth(Math.max(1f, d * 0.8f));
            canvas.drawRoundRect(cardRect, cardR, cardR, stroke);

            // Mini text line & toggle pill inside card
            float cy = cardRect.centerY();
            paint.setColor(ContrastGuard.withAlpha(t.textPrimary, 140));
            canvas.drawRoundRect(new RectF(pad + 5f * d, cy - 2f * d, w * 0.56f, cy + 2f * d), 2f * d, 2f * d, paint);
            paint.setColor(t.switchTrackOnStart);
            canvas.drawRoundRect(new RectF(w - pad - 15f * d, cy - 3.5f * d, w - pad - 4f * d, cy + 3.5f * d),
                    3.5f * d, 3.5f * d, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(w - pad - 7.5f * d, cy, 2.3f * d, paint);
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
