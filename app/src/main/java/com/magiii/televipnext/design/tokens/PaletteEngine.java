package com.magiii.televipnext.design.tokens;

import android.content.Context;
import android.os.Build;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * Resolves WCAG-safe {@link ColorTokens} from the active 3-Axis Design Engine inputs:
 * Palette Source (Follow Telegram, Android 12+ Material You Dynamic Color, Curated Presets,
 * Custom Theme), Surface Material (4 modes), and Atmosphere Pack.
 */
public final class PaletteEngine {

    public static final String PRESET_DEFAULT_BLUE = "default_blue";
    public static final String PRESET_VIETNAM_LOTUS = "vietnam_lotus";
    public static final String PRESET_SAKURA_BLUSH = "sakura_blush";
    public static final String PRESET_EMERALD_PINE = "emerald_pine";
    public static final String PRESET_AMETHYST_DUSK = "amethyst_dusk";

    public static final class PalettePreset {
        public final String id;
        public final String labelKey;
        public final int accentLight;
        public final int accentDark;
        public final int secondaryLight;
        public final int secondaryDark;
        public final int tintLight;
        public final int tintDark;

        public PalettePreset(
                String id, String labelKey,
                int accentLight, int accentDark,
                int secondaryLight, int secondaryDark,
                int tintLight, int tintDark) {
            this.id = id;
            this.labelKey = labelKey;
            this.accentLight = accentLight;
            this.accentDark = accentDark;
            this.secondaryLight = secondaryLight;
            this.secondaryDark = secondaryDark;
            this.tintLight = tintLight;
            this.tintDark = tintDark;
        }
    }

    public static final List<PalettePreset> PRESETS = Collections.unmodifiableList(Arrays.asList(
            new PalettePreset(
                    PRESET_DEFAULT_BLUE, Keys.DesignPresetOcean,
                    0xFF007AFF, 0xFF58A6FF, 0xFF5856D6, 0xFF7C8CFF, 0xFFF2F6FC, 0xFF0A101C),
            new PalettePreset(
                    PRESET_VIETNAM_LOTUS, Keys.DesignPresetVietnamLotus,
                    0xFFC81E2B, 0xFFFF6B72, 0xFFD97706, 0xFFFBBF24, 0xFFFDF5F3, 0xFF170D10),
            new PalettePreset(
                    PRESET_SAKURA_BLUSH, Keys.DesignPresetSakura,
                    0xFFDB2777, 0xFFF472B6, 0xFF9333EA, 0xFFC084FC, 0xFFFDF4F8, 0xFF160E16),
            new PalettePreset(
                    PRESET_EMERALD_PINE, Keys.DesignPresetEmerald,
                    0xFF0F8A5F, 0xFF34D399, 0xFF0284C7, 0xFF38BDF8, 0xFFF2FAF7, 0xFF0B1613),
            new PalettePreset(
                    PRESET_AMETHYST_DUSK, Keys.DesignPresetAmethyst,
                    0xFF6D28D9, 0xFFA78BFA, 0xFF0891B2, 0xFF22D3EE, 0xFFF5F3FF, 0xFF0E0B1A)
    ));

    private PaletteEngine() {}

    public static String normalizePresetId(String id) {
        if (id != null) {
            for (PalettePreset p : PRESETS) {
                if (p.id.equalsIgnoreCase(id.trim())) return p.id;
            }
        }
        return PRESET_DEFAULT_BLUE;
    }

    public static PalettePreset findPreset(String id) {
        String norm = normalizePresetId(id);
        for (PalettePreset p : PRESETS) {
            if (p.id.equals(norm)) return p;
        }
        return PRESETS.get(0);
    }

    public static ColorTokens resolve(boolean light) {
        Context ctx = null;
        try {
            ctx = HostApplicationContext.peekApplicationContext();
        } catch (Throwable ignored) {}
        return resolve(ctx, light, DesignConfig.getState(), null);
    }

    public static ColorTokens resolve(boolean light, SurfaceMaterial overrideMaterial) {
        Context ctx = null;
        try {
            ctx = HostApplicationContext.peekApplicationContext();
        } catch (Throwable ignored) {}
        return resolve(ctx, light, DesignConfig.getState(), overrideMaterial);
    }

    public static ColorTokens resolve(
            Context ctx,
            boolean light,
            DesignConfig.State cfg,
            SurfaceMaterial overrideMaterial) {
        DesignConfig.State state = cfg != null ? cfg : new DesignConfig.State();
        SurfaceMaterial material = overrideMaterial != null ? overrideMaterial : state.resolveMaterial();
        PaletteSource source = state.resolvePaletteSource();
        MaterialSpec spec = MaterialSpec.of(material, state.resolveCornerScale());
        Calendar cal = Calendar.getInstance();
        AtmospherePack pack = AtmosphereEngine.resolveActivePack(
                state,
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH));

        // Determine core seed colors (accent, secondary, surface tint).
        // Axis 1 (PaletteSource: CUSTOM / PRESET / MATERIAL_YOU / TELEGRAM) ALWAYS takes precedence
        // over Axis 2 (SurfaceMaterial), so selecting Material You surface never clobbers a Preset.
        int accent;
        int secondary;
        int surfaceTint;
        boolean explicitCustomAccent = false;

        if (source == PaletteSource.CUSTOM && state.getActiveCustomTheme() != null) {
            CustomThemeSpec ct = state.getActiveCustomTheme();
            accent = ContrastGuard.parseHexColor(light ? ct.accentLight : ct.accentDark, light ? 0xFF007AFF : 0xFF58A6FF);
            secondary = ContrastGuard.parseHexColor(light ? ct.secondaryLight : ct.secondaryDark, light ? 0xFF5856D6 : 0xFFA78BFA);
            surfaceTint = ContrastGuard.parseHexColor(light ? ct.surfaceTintLight : ct.surfaceTintDark, light ? 0xFFF2F6FC : 0xFF0A101C);
            explicitCustomAccent = true;
        } else if (source == PaletteSource.PRESET) {
            PalettePreset preset = findPreset(state.palettePreset);
            accent = light ? preset.accentLight : preset.accentDark;
            secondary = light ? preset.secondaryLight : preset.secondaryDark;
            surfaceTint = light ? preset.tintLight : preset.tintDark;
            explicitCustomAccent = true;
        } else if (source == PaletteSource.MATERIAL_YOU) {
            int[] monet = resolveSystemDynamicSeeds(ctx, light);
            accent = monet[0];
            secondary = monet[1];
            surfaceTint = monet[2];
        } else {
            // Follow Telegram default neutral + crisp blue (or material-characteristic default)
            if (material == SurfaceMaterial.MATERIAL_YOU) {
                int[] monet = resolveSystemDynamicSeeds(ctx, light);
                accent = monet[0];
                secondary = monet[1];
                surfaceTint = monet[2];
            } else if (material == SurfaceMaterial.NEON_AURORA) {
                accent = light ? 0xFF6B4CE6 : 0xFF9F7AEA;
                secondary = light ? 0xFF00A8CC : 0xFF38BDF8;
                surfaceTint = light ? 0xFFF3F0FF : 0xFF090717;
            } else if (material == SurfaceMaterial.LIQUID_GLASS) {
                accent = light ? 0xFF007AFF : 0xFF54A8FF;
                secondary = light ? 0xFF5856D6 : 0xFF7B70FF;
                surfaceTint = light ? 0xFFEEF4FB : 0xFF090F1B;
            } else {
                accent = light ? 0xFF007AFF : 0xFF4CA6FF;
                secondary = light ? 0xFF3B82F6 : 0xFF60A5FA;
                surfaceTint = light ? 0xFFF2F3F7 : 0xFF101318;
            }
        }

        // Harmonize accent gently with active Atmosphere Pack unless user picked an explicit Preset/Custom accent
        if (pack != null && pack.isActive() && !explicitCustomAccent) {
            int packAcc = light ? pack.accentLight : pack.accentDark;
            int packSec = light ? pack.secondaryLight : pack.secondaryDark;
            accent = ContrastGuard.blend(accent, packAcc, 0.55f);
            secondary = ContrastGuard.blend(secondary, packSec, 0.55f);
        }

        return synthesizeTokens(material, source, spec, pack, light, accent, secondary, surfaceTint);
    }

    /** Pure deterministic synthesizer usable directly in unit tests without Android Context. */
    public static ColorTokens synthesizeTokens(
            SurfaceMaterial material,
            PaletteSource source,
            MaterialSpec spec,
            AtmospherePack pack,
            boolean light,
            int rawAccent,
            int rawSecondary,
            int surfaceTint) {
        int baseBg;
        int cardFillTop;
        int cardFillBottom;
        int cardBorderTop;
        int cardBorderBottom;
        int dialogFillTop;
        int dialogFillBottom;
        int dialogBorderTop;
        int dialogBorderBottom;
        int pillFillTop;
        int pillFillBottom;
        int pillBorderTop;
        int pillBorderBottom;
        int tabTrackFill;
        int tabTrackBorder;
        int tabThumbTop;
        int tabThumbBottom;
        int tabThumbBorderTop;
        int tabThumbBorderBottom;
        int glowPrimary;
        int glowSecondary;
        int glowTertiary;

        switch (material) {
            case MATERIAL_YOU:
                if (light) {
                    baseBg = ContrastGuard.blend(0xFFF6F7FB, surfaceTint, 0.55f);
                    cardFillTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.045f);
                    cardFillBottom = cardFillTop;
                    cardBorderTop = ContrastGuard.withAlpha(rawAccent, 26);
                    cardBorderBottom = cardBorderTop;
                    dialogFillTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.03f);
                    dialogFillBottom = dialogFillTop;
                    dialogBorderTop = ContrastGuard.withAlpha(rawAccent, 32);
                    dialogBorderBottom = dialogBorderTop;
                    pillFillTop = ContrastGuard.blend(0xFFECEFF6, rawAccent, 0.09f);
                    pillFillBottom = pillFillTop;
                    pillBorderTop = ContrastGuard.withAlpha(rawAccent, 30);
                    pillBorderBottom = pillBorderTop;
                    tabTrackFill = ContrastGuard.blend(0xFFE7ECF5, rawAccent, 0.10f);
                    tabTrackBorder = 0x00000000;
                    tabThumbTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.14f);
                    tabThumbBottom = tabThumbTop;
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 45);
                    tabThumbBorderBottom = tabThumbBorderTop;
                } else {
                    baseBg = ContrastGuard.blend(0xFF101318, surfaceTint, 0.55f);
                    cardFillTop = ContrastGuard.blend(0xFF1A1E26, rawAccent, 0.08f);
                    cardFillBottom = cardFillTop;
                    cardBorderTop = ContrastGuard.withAlpha(rawAccent, 38);
                    cardBorderBottom = cardBorderTop;
                    dialogFillTop = ContrastGuard.blend(0xFF1F242E, rawAccent, 0.09f);
                    dialogFillBottom = dialogFillTop;
                    dialogBorderTop = ContrastGuard.withAlpha(rawAccent, 46);
                    dialogBorderBottom = dialogBorderTop;
                    pillFillTop = ContrastGuard.blend(0xFF242A36, rawAccent, 0.12f);
                    pillFillBottom = pillFillTop;
                    pillBorderTop = ContrastGuard.withAlpha(rawAccent, 40);
                    pillBorderBottom = pillBorderTop;
                    tabTrackFill = ContrastGuard.blend(0xFF1E2430, rawAccent, 0.10f);
                    tabTrackBorder = 0x00000000;
                    tabThumbTop = ContrastGuard.blend(0xFF2B3344, rawAccent, 0.24f);
                    tabThumbBottom = tabThumbTop;
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 72);
                    tabThumbBorderBottom = tabThumbBorderTop;
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 28 : 42);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 22 : 34);
                glowTertiary = 0x00000000;
                break;

            case LIQUID_GLASS:
                if (light) {
                    baseBg = ContrastGuard.blend(0xFFEEF4FB, surfaceTint, 0.45f);
                    cardFillTop = ContrastGuard.argb(232, 255, 255, 255);
                    cardFillBottom = ContrastGuard.argb(198, 245, 250, 255);
                    cardBorderTop = ContrastGuard.argb(245, 255, 255, 255);
                    cardBorderBottom = ContrastGuard.argb(72, 165, 195, 232);
                    dialogFillTop = ContrastGuard.argb(248, 255, 255, 255);
                    dialogFillBottom = ContrastGuard.argb(236, 243, 248, 255);
                    dialogBorderTop = ContrastGuard.argb(255, 255, 255, 255);
                    dialogBorderBottom = ContrastGuard.argb(95, 165, 195, 232);
                    pillFillTop = ContrastGuard.argb(235, 255, 255, 255);
                    pillFillBottom = ContrastGuard.argb(196, 240, 247, 255);
                    pillBorderTop = ContrastGuard.argb(250, 255, 255, 255);
                    pillBorderBottom = ContrastGuard.argb(85, 165, 195, 232);
                    tabTrackFill = ContrastGuard.argb(150, 224, 236, 250);
                    tabTrackBorder = ContrastGuard.argb(200, 255, 255, 255);
                    tabThumbTop = ContrastGuard.argb(248, 255, 255, 255);
                    tabThumbBottom = ContrastGuard.argb(226, 242, 248, 255);
                    tabThumbBorderTop = ContrastGuard.argb(255, 255, 255, 255);
                    tabThumbBorderBottom = ContrastGuard.argb(80, 165, 195, 232);
                } else {
                    baseBg = ContrastGuard.blend(0xFF090F1B, surfaceTint, 0.45f);
                    cardFillTop = ContrastGuard.argb(158, 30, 44, 68);
                    cardFillBottom = ContrastGuard.argb(128, 17, 26, 43);
                    cardBorderTop = ContrastGuard.argb(78, 255, 255, 255);
                    cardBorderBottom = ContrastGuard.argb(18, 120, 175, 255);
                    dialogFillTop = ContrastGuard.argb(242, 26, 39, 61);
                    dialogFillBottom = ContrastGuard.argb(236, 16, 24, 40);
                    dialogBorderTop = ContrastGuard.argb(86, 255, 255, 255);
                    dialogBorderBottom = ContrastGuard.argb(24, 130, 185, 255);
                    pillFillTop = ContrastGuard.argb(175, 36, 52, 80);
                    pillFillBottom = ContrastGuard.argb(140, 21, 32, 52);
                    pillBorderTop = ContrastGuard.argb(82, 255, 255, 255);
                    pillBorderBottom = ContrastGuard.argb(22, 120, 180, 255);
                    tabTrackFill = ContrastGuard.argb(135, 16, 25, 42);
                    tabTrackBorder = ContrastGuard.argb(42, 255, 255, 255);
                    tabThumbTop = ContrastGuard.argb(218, 48, 70, 108);
                    tabThumbBottom = ContrastGuard.argb(182, 31, 47, 76);
                    tabThumbBorderTop = ContrastGuard.argb(104, 255, 255, 255);
                    tabThumbBorderBottom = ContrastGuard.argb(28, 130, 190, 255);
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 60 : 88);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 46 : 70);
                glowTertiary = ContrastGuard.withAlpha(ContrastGuard.blend(rawAccent, rawSecondary, 0.5f), light ? 36 : 52);
                break;

            case NEON_AURORA:
                if (light) {
                    baseBg = ContrastGuard.blend(0xFFF3F0FF, surfaceTint, 0.50f);
                    cardFillTop = ContrastGuard.argb(242, 255, 255, 255);
                    cardFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.06f), 226);
                    cardBorderTop = ContrastGuard.withAlpha(rawAccent, 118);
                    cardBorderBottom = ContrastGuard.withAlpha(rawSecondary, 74);
                    dialogFillTop = ContrastGuard.argb(252, 255, 255, 255);
                    dialogFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.08f), 244);
                    dialogBorderTop = ContrastGuard.withAlpha(rawAccent, 135);
                    dialogBorderBottom = ContrastGuard.withAlpha(rawSecondary, 88);
                    pillFillTop = ContrastGuard.argb(244, 255, 255, 255);
                    pillFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.08f), 224);
                    pillBorderTop = ContrastGuard.withAlpha(rawAccent, 125);
                    pillBorderBottom = ContrastGuard.withAlpha(rawSecondary, 82);
                    tabTrackFill = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFECE6FF, rawAccent, 0.14f), 195);
                    tabTrackBorder = ContrastGuard.withAlpha(rawAccent, 95);
                    tabThumbTop = ContrastGuard.argb(252, 255, 255, 255);
                    tabThumbBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.10f), 238);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 155);
                    tabThumbBorderBottom = ContrastGuard.withAlpha(rawSecondary, 100);
                } else {
                    baseBg = ContrastGuard.blend(0xFF090717, surfaceTint, 0.50f);
                    cardFillTop = ContrastGuard.argb(188, 28, 22, 56);
                    cardFillBottom = ContrastGuard.argb(166, 17, 14, 38);
                    cardBorderTop = ContrastGuard.withAlpha(rawAccent, 138);
                    cardBorderBottom = ContrastGuard.withAlpha(rawSecondary, 72);
                    dialogFillTop = ContrastGuard.argb(246, 26, 20, 52);
                    dialogFillBottom = ContrastGuard.argb(242, 16, 13, 36);
                    dialogBorderTop = ContrastGuard.withAlpha(rawAccent, 156);
                    dialogBorderBottom = ContrastGuard.withAlpha(rawSecondary, 88);
                    pillFillTop = ContrastGuard.argb(198, 34, 26, 66);
                    pillFillBottom = ContrastGuard.argb(176, 20, 17, 44);
                    pillBorderTop = ContrastGuard.withAlpha(rawAccent, 140);
                    pillBorderBottom = ContrastGuard.withAlpha(rawSecondary, 84);
                    tabTrackFill = ContrastGuard.argb(164, 18, 14, 40);
                    tabTrackBorder = ContrastGuard.withAlpha(rawAccent, 92);
                    tabThumbTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF33266B, rawAccent, 0.25f), 232);
                    tabThumbBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF211A4D, rawSecondary, 0.18f), 208);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 185);
                    tabThumbBorderBottom = ContrastGuard.withAlpha(rawSecondary, 120);
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 78 : 114);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 60 : 88);
                glowTertiary = ContrastGuard.withAlpha(ContrastGuard.blend(rawAccent, 0xFFEC4899, 0.5f), light ? 44 : 66);
                break;

            case CLEAN:
            default:
                if (light) {
                    baseBg = ContrastGuard.blend(0xFFF2F3F7, surfaceTint, 0.25f);
                    cardFillTop = 0xFFFFFFFF;
                    cardFillBottom = 0xFFFFFFFF;
                    cardBorderTop = 0x160F172A;
                    cardBorderBottom = 0x160F172A;
                    dialogFillTop = 0xFFFFFFFF;
                    dialogFillBottom = 0xFFFFFFFF;
                    dialogBorderTop = 0x1A0F172A;
                    dialogBorderBottom = 0x1A0F172A;
                    pillFillTop = 0xFFEAECEF;
                    pillFillBottom = 0xFFEAECEF;
                    pillBorderTop = 0x140F172A;
                    pillBorderBottom = 0x140F172A;
                    tabTrackFill = 0xFFE6E9F0;
                    tabTrackBorder = 0x00000000;
                    tabThumbTop = 0xFFFFFFFF;
                    tabThumbBottom = 0xFFFFFFFF;
                    tabThumbBorderTop = 0x140F172A;
                    tabThumbBorderBottom = 0x140F172A;
                } else {
                    baseBg = ContrastGuard.blend(0xFF101318, surfaceTint, 0.25f);
                    cardFillTop = 0xFF1B1F27;
                    cardFillBottom = 0xFF1B1F27;
                    cardBorderTop = 0x1EFFFFFF;
                    cardBorderBottom = 0x1EFFFFFF;
                    dialogFillTop = 0xFF20252F;
                    dialogFillBottom = 0xFF20252F;
                    dialogBorderTop = 0x24FFFFFF;
                    dialogBorderBottom = 0x24FFFFFF;
                    pillFillTop = 0xFF252B36;
                    pillFillBottom = 0xFF252B36;
                    pillBorderTop = 0x1FFFFFFF;
                    pillBorderBottom = 0x1FFFFFFF;
                    tabTrackFill = 0xFF1F242E;
                    tabTrackBorder = 0x00000000;
                    tabThumbTop = 0xFF2B3240;
                    tabThumbBottom = 0xFF2B3240;
                    tabThumbBorderTop = 0x24FFFFFF;
                    tabThumbBorderBottom = 0x24FFFFFF;
                }
                glowPrimary = 0x00000000;
                glowSecondary = 0x00000000;
                glowTertiary = 0x00000000;
                break;
        }

        // Compute effective opaque card background for WCAG contrast guard
        int effectiveCardBg = ContrastGuard.compositeOver(cardFillTop, baseBg);

        int accentBlue = ContrastGuard.ensureContrast(rawAccent, effectiveCardBg, ContrastGuard.MIN_LARGE_UI_CONTRAST);
        int accentSecondary = ContrastGuard.ensureContrast(rawSecondary, effectiveCardBg, ContrastGuard.MIN_LARGE_UI_CONTRAST);
        int accentText = ContrastGuard.ensureContrast(rawAccent, effectiveCardBg, ContrastGuard.MIN_TEXT_CONTRAST);
        int onAccentText = ContrastGuard.bestOnColor(accentBlue);

        int textPrimary = ContrastGuard.ensureContrast(
                light ? 0xFF0F172A : 0xFFF3F7FF, effectiveCardBg, ContrastGuard.MIN_TEXT_CONTRAST);
        int textSecondary = ContrastGuard.ensureContrast(
                light ? 0xFF475569 : 0xFFA2B3CA, effectiveCardBg, ContrastGuard.MIN_TEXT_CONTRAST);
        int textTertiary = ContrastGuard.ensureContrast(
                light ? 0xFF64748B : 0xFF7B8FA9, effectiveCardBg, ContrastGuard.MIN_LARGE_UI_CONTRAST);

        int headerScrimTop = ContrastGuard.withAlpha(baseBg, material == SurfaceMaterial.CLEAN ? 255 : 238);
        int headerScrimMid = ContrastGuard.withAlpha(baseBg, material == SurfaceMaterial.CLEAN ? 250 : 190);

        int pillSelectedFill = ContrastGuard.withAlpha(accentBlue, light ? 36 : 58);
        int pillSelectedBorder = ContrastGuard.withAlpha(accentBlue, light ? 120 : 148);

        int dangerRed = ContrastGuard.ensureContrast(light ? 0xFFD92D20 : 0xFFFF6B6B, effectiveCardBg, 4.5);
        int warningOrange = ContrastGuard.ensureContrast(light ? 0xFFB45309 : 0xFFFFB547, effectiveCardBg, 4.0);
        int successGreen = ContrastGuard.ensureContrast(light ? 0xFF15803D : 0xFF34D399, effectiveCardBg, 4.0);

        int nativeChipBg = ContrastGuard.withAlpha(accentBlue, light ? 26 : 44);
        int nativeChipText = accentText;
        int nativeChipBorder = ContrastGuard.withAlpha(accentBlue, light ? 88 : 112);
        int restartBadgeBg = ContrastGuard.withAlpha(warningOrange, light ? 32 : 46);
        int restartBadgeText = warningOrange;

        int divider = light ? 0x160F172A : 0x1EFFFFFF;
        int ripple = ContrastGuard.withAlpha(accentBlue, light ? 28 : 42);
        int switchTrackOff = light ? 0x330F172A : 0x3AFFFFFF;
        int switchTrackOffBorder = light ? 0x200F172A : 0x26FFFFFF;
        int switchTrackOnStart = accentBlue;
        int switchTrackOnEnd = spec.gradientControls
                ? ContrastGuard.blend(accentBlue, accentSecondary, 0.55f)
                : accentBlue;
        int switchThumb = 0xFFFFFFFF;

        return new ColorTokens(
                material, source, spec, pack, light,
                baseBg, glowPrimary, glowSecondary, glowTertiary, headerScrimTop, headerScrimMid,
                cardFillTop, cardFillBottom, cardBorderTop, cardBorderBottom,
                dialogFillTop, dialogFillBottom, dialogBorderTop, dialogBorderBottom,
                pillFillTop, pillFillBottom, pillBorderTop, pillBorderBottom,
                pillSelectedFill, pillSelectedBorder,
                tabTrackFill, tabTrackBorder, tabThumbTop, tabThumbBottom, tabThumbBorderTop, tabThumbBorderBottom,
                textPrimary, textSecondary, textTertiary,
                accentBlue, accentSecondary, accentText, onAccentText,
                dangerRed, warningOrange, successGreen,
                nativeChipBg, nativeChipText, nativeChipBorder, restartBadgeBg, restartBadgeText,
                divider, ripple, switchTrackOff, switchTrackOffBorder,
                switchTrackOnStart, switchTrackOnEnd, switchThumb);
    }

    /**
     * Reads Android 12+ system Material You Monet palette tokens ({@code system_accent1_*},
     * {@code system_accent2_*}, {@code system_neutral1_*}) natively with zero extra dependencies.
     */
    private static int[] resolveSystemDynamicSeeds(Context ctx, boolean light) {
        int fallbackAccent = light ? 0xFF2563EB : 0xFF93C5FD;
        int fallbackSecondary = light ? 0xFF4F46E5 : 0xFFA5B4FC;
        int fallbackTint = light ? 0xFFF3F6FC : 0xFF11151D;
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return new int[]{fallbackAccent, fallbackSecondary, fallbackTint};
        }
        try {
            int accent = ctx.getColor(light
                    ? android.R.color.system_accent1_600
                    : android.R.color.system_accent1_200);
            int secondary = ctx.getColor(light
                    ? android.R.color.system_accent2_600
                    : android.R.color.system_accent2_200);
            int tint = ctx.getColor(light
                    ? android.R.color.system_neutral1_50
                    : android.R.color.system_neutral1_900);
            return new int[]{accent, secondary, tint};
        } catch (Throwable ignored) {
            return new int[]{fallbackAccent, fallbackSecondary, fallbackTint};
        }
    }
}
