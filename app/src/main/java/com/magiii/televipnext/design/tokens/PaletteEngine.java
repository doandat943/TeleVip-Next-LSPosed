package com.magiii.televipnext.design.tokens;

import android.content.Context;
import android.os.Build;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;

import java.util.Calendar;

/**
 * Resolves WCAG-safe {@link ColorTokens} directly from the active {@link SurfaceMaterial}
 * ({@code Clean}, {@code Material You}, {@code Frosted Glass}, {@code Neon Aurora}) and optional
 * explicit {@link AtmospherePack} accent tinting.
 */
public final class PaletteEngine {

    private PaletteEngine() {}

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
        DesignConfig.State liveState = DesignConfig.getState();
        DesignConfig.State state = cfg != null ? cfg : new DesignConfig.State();
        SurfaceMaterial material = overrideMaterial != null ? overrideMaterial : state.resolveMaterial();
        MaterialSpec spec = MaterialSpec.of(material);
        AtmospherePack pack;
        if (cfg == liveState) {
            pack = AtmosphereEngine.resolveActivePack();
        } else {
            Calendar cal = Calendar.getInstance();
            pack = AtmosphereEngine.resolveActivePack(
                    state,
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH));
        }

        int accent;
        int secondary;
        int surfaceTint;
        if (material == SurfaceMaterial.MATERIAL_YOU) {
            int[] monet = resolveSystemDynamicSeeds(ctx, light);
            accent = monet[0];
            secondary = monet[1];
            surfaceTint = monet[2];
        } else if (material == SurfaceMaterial.NEON_AURORA) {
            accent = light ? 0xFF6B4CE6 : 0xFF9F7AEA;
            secondary = light ? 0xFF00A8CC : 0xFF38BDF8;
            surfaceTint = light ? 0xFFF3F0FF : 0xFF090717;
        } else if (material == SurfaceMaterial.FROSTED_GLASS) {
            accent = light ? 0xFF007AFF : 0xFF54A8FF;
            secondary = light ? 0xFF5856D6 : 0xFF7B70FF;
            surfaceTint = light ? 0xFFEEF4FB : 0xFF090F1B;
        } else {
            accent = light ? 0xFF007AFF : 0xFF4CA6FF;
            secondary = light ? 0xFF3B82F6 : 0xFF60A5FA;
            surfaceTint = light ? 0xFFF2F3F7 : 0xFF101318;
        }

        boolean atmosphereTinted = state.atmosphereTintUi && pack != null && pack.isActive();
        if (atmosphereTinted) {
            int packAcc = light ? pack.accentLight : pack.accentDark;
            int packSec = light ? pack.secondaryLight : pack.secondaryDark;
            accent = ContrastGuard.blend(accent, packAcc, 0.70f);
            secondary = ContrastGuard.blend(secondary, packSec, 0.70f);
        }

        return synthesizeTokens(material, spec, atmosphereTinted, light, accent, secondary, surfaceTint);
    }

    /** Pure deterministic synthesizer usable directly in unit tests without Android Context. */
    public static ColorTokens synthesizeTokens(
            SurfaceMaterial material,
            MaterialSpec spec,
            boolean atmosphereTinted,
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
        int tabThumbTop;
        int tabThumbBorderTop;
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
                    tabThumbTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.14f);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 45);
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
                    tabThumbTop = ContrastGuard.blend(0xFF2B3344, rawAccent, 0.24f);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 72);
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 28 : 42);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 22 : 34);
                glowTertiary = 0x00000000;
                break;

            case FROSTED_GLASS:
                if (light) {
                    baseBg = 0xFFEEF4FB;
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
                    tabThumbTop = ContrastGuard.argb(248, 255, 255, 255);
                    tabThumbBorderTop = ContrastGuard.argb(255, 255, 255, 255);
                } else {
                    baseBg = 0xFF090F1B;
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
                    tabThumbTop = ContrastGuard.argb(218, 48, 70, 108);
                    tabThumbBorderTop = ContrastGuard.argb(104, 255, 255, 255);
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 60 : 88);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 46 : 70);
                glowTertiary = ContrastGuard.withAlpha(ContrastGuard.blend(rawAccent, rawSecondary, 0.5f), light ? 36 : 52);
                break;

            case NEON_AURORA:
                if (light) {
                    baseBg = 0xFFF3F0FF;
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
                    tabThumbTop = ContrastGuard.argb(252, 255, 255, 255);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 155);
                } else {
                    baseBg = 0xFF090717;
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
                    tabThumbTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF33266B, rawAccent, 0.25f), 232);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 185);
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 78 : 114);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 60 : 88);
                glowTertiary = ContrastGuard.withAlpha(ContrastGuard.blend(rawAccent, 0xFFEC4899, 0.5f), light ? 44 : 66);
                break;

            case CLEAN:
            default:
                if (light) {
                    baseBg = 0xFFF2F3F7;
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
                    tabThumbTop = 0xFFFFFFFF;
                    tabThumbBorderTop = 0x140F172A;
                } else {
                    baseBg = 0xFF101318;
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
                    tabThumbTop = 0xFF2B3240;
                    tabThumbBorderTop = 0x24FFFFFF;
                }
                glowPrimary = atmosphereTinted
                        ? ContrastGuard.withAlpha(rawAccent, light ? 22 : 30)
                        : 0x00000000;
                glowSecondary = atmosphereTinted
                        ? ContrastGuard.withAlpha(rawSecondary, light ? 10 : 14)
                        : 0x00000000;
                glowTertiary = 0x00000000;
                break;
        }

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

        int dangerRed = ContrastGuard.ensureContrast(light ? 0xFFD92D20 : 0xFFFF6B6B, effectiveCardBg, 4.5);
        int warningOrange = ContrastGuard.ensureContrast(light ? 0xFFB45309 : 0xFFFFB547, effectiveCardBg, 4.0);
        int successGreen = ContrastGuard.ensureContrast(light ? 0xFF15803D : 0xFF34D399, effectiveCardBg, 4.0);

        int nativeChipBg = ContrastGuard.withAlpha(accentBlue, light ? 26 : 44);
        int effectiveNativeChipBg = ContrastGuard.compositeOver(nativeChipBg, effectiveCardBg);
        int nativeChipText = ContrastGuard.ensureContrast(rawAccent, effectiveNativeChipBg, ContrastGuard.MIN_TEXT_CONTRAST);
        int nativeChipBorder = ContrastGuard.withAlpha(accentBlue, light ? 88 : 112);
        int restartBadgeBg = ContrastGuard.withAlpha(warningOrange, light ? 32 : 46);
        int effectiveRestartBg = ContrastGuard.compositeOver(restartBadgeBg, effectiveCardBg);
        int restartBadgeText = ContrastGuard.ensureContrast(warningOrange, effectiveRestartBg, ContrastGuard.MIN_TEXT_CONTRAST);

        int divider = light ? 0x160F172A : 0x1EFFFFFF;
        int ripple = ContrastGuard.withAlpha(accentBlue, light ? 28 : 42);
        int switchTrackOff = light ? 0x330F172A : 0x3AFFFFFF;
        int switchTrackOnStart = accentBlue;
        int switchTrackOnEnd = spec.gradientControls
                ? ContrastGuard.blend(accentBlue, accentSecondary, 0.55f)
                : accentBlue;
        int switchThumb = 0xFFFFFFFF;

        return new ColorTokens(
                material, spec, atmosphereTinted, light,
                baseBg, glowPrimary, glowSecondary, glowTertiary,
                cardFillTop, cardFillBottom, cardBorderTop, cardBorderBottom,
                dialogFillTop, dialogFillBottom, dialogBorderTop, dialogBorderBottom,
                pillFillTop, pillFillBottom, pillBorderTop, pillBorderBottom,
                tabThumbTop, tabThumbBorderTop,
                textPrimary, textSecondary, textTertiary,
                accentBlue, accentSecondary, accentText, onAccentText,
                dangerRed, warningOrange, successGreen,
                nativeChipBg, nativeChipText, nativeChipBorder, restartBadgeBg, restartBadgeText,
                divider, ripple, switchTrackOff,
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
