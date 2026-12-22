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
 * Resolves WCAG-safe {@link ColorTokens} from two strictly orthogonal axes:
 * {@link SurfaceMaterial} (pure UI shape &amp; material) and {@link AccentColor}
 * (Android 12+ Monet, active Atmosphere pack colors, or curated preset).
 */
public final class PaletteEngine {

    private PaletteEngine() {}

    public static ColorTokens resolve(boolean light) {
        Context ctx = null;
        try {
            ctx = HostApplicationContext.peekApplicationContext();
        } catch (Throwable ignored) {}
        return resolve(ctx, light, DesignConfig.getState(), null, null);
    }

    public static ColorTokens resolve(boolean light, SurfaceMaterial overrideMaterial) {
        Context ctx = null;
        try {
            ctx = HostApplicationContext.peekApplicationContext();
        } catch (Throwable ignored) {}
        return resolve(ctx, light, DesignConfig.getState(), overrideMaterial, null);
    }

    public static ColorTokens resolve(
            Context ctx,
            boolean light,
            DesignConfig.State cfg,
            SurfaceMaterial overrideMaterial) {
        return resolve(ctx, light, cfg, overrideMaterial, null);
    }

    public static ColorTokens resolve(
            Context ctx,
            boolean light,
            DesignConfig.State cfg,
            SurfaceMaterial overrideMaterial,
            AccentColor overrideColor) {
        DesignConfig.State liveState = DesignConfig.getState();
        DesignConfig.State state = cfg != null ? cfg : new DesignConfig.State();
        SurfaceMaterial material = overrideMaterial != null ? overrideMaterial : state.resolveMaterial();
        AccentColor accentColor = overrideColor != null ? overrideColor : state.resolveAccentColor();
        MaterialSpec spec = MaterialSpec.of(material);

        AtmospherePack pack = null;
        if (accentColor == AccentColor.ATMOSPHERE) {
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
        }

        int[] seeds = resolveSeedColors(ctx, light, accentColor, pack);
        return synthesizeTokens(material, accentColor, spec, light, seeds[0], seeds[1], seeds[2]);
    }

    /**
     * Resolves {@code [accent, secondary, surfaceTint]} purely from {@link AccentColor}.
     */
    public static int[] resolveSeedColors(
            Context ctx, boolean light, AccentColor color, AtmospherePack activePack) {
        AccentColor c = color != null ? color : AccentColor.BLUE;
        if (c == AccentColor.MONET) {
            return resolveSystemDynamicSeeds(ctx, light);
        }
        int accent;
        int secondary;
        if (c == AccentColor.ATMOSPHERE && activePack != null && activePack.isActive()) {
            accent = light ? activePack.accentLight : activePack.accentDark;
            secondary = light ? activePack.secondaryLight : activePack.secondaryDark;
        } else {
            accent = light ? c.accentLight : c.accentDark;
            secondary = light ? c.secondaryLight : c.secondaryDark;
        }
        int surfaceTint = ContrastGuard.blend(
                light ? 0xFFF4F4F6 : 0xFF101216,
                accent,
                light ? 0.09f : 0.14f);
        return new int[]{accent, secondary, surfaceTint};
    }

    /** Pure deterministic synthesizer usable directly in unit tests without Android Context. */
    public static ColorTokens synthesizeTokens(
            SurfaceMaterial material,
            AccentColor accentColor,
            MaterialSpec spec,
            boolean light,
            int rawAccent,
            int rawSecondary,
            int surfaceTint) {
        SurfaceMaterial mat = material != null ? material : SurfaceMaterial.CLEAN;
        AccentColor color = accentColor != null ? accentColor : AccentColor.BLUE;
        MaterialSpec resolvedSpec = spec != null ? spec : MaterialSpec.of(mat);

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

        int divider;
        switch (mat) {
            case SOFT_CLAY:
                if (light) {
                    baseBg = ContrastGuard.blend(ContrastGuard.blend(0xFFF2F3F8, surfaceTint, 0.78f), rawAccent, 0.06f);
                    cardFillTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.045f);
                    cardFillBottom = ContrastGuard.blend(0xFFF6F7FC, rawAccent, 0.095f);
                    cardBorderTop = ContrastGuard.argb(235, 255, 255, 255);
                    cardBorderBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF0F172A, rawAccent, 0.35f), 26);
                    dialogFillTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.035f);
                    dialogFillBottom = ContrastGuard.blend(0xFFF4F6FB, rawAccent, 0.08f);
                    dialogBorderTop = ContrastGuard.argb(245, 255, 255, 255);
                    dialogBorderBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF0F172A, rawAccent, 0.35f), 32);
                    pillFillTop = ContrastGuard.blend(0xFFEAEBF3, rawAccent, 0.13f);
                    pillFillBottom = pillFillTop;
                    pillBorderTop = ContrastGuard.argb(200, 255, 255, 255);
                    pillBorderBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF0F172A, rawAccent, 0.35f), 24);
                    tabThumbTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.14f);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 48);
                } else {
                    baseBg = ContrastGuard.blend(ContrastGuard.blend(0xFF0E1017, surfaceTint, 0.75f), rawAccent, 0.08f);
                    cardFillTop = ContrastGuard.blend(0xFF1F2330, rawAccent, 0.15f);
                    cardFillBottom = ContrastGuard.blend(0xFF161A24, rawAccent, 0.10f);
                    cardBorderTop = ContrastGuard.argb(42, 255, 255, 255);
                    cardBorderBottom = ContrastGuard.argb(92, 0, 0, 0);
                    dialogFillTop = ContrastGuard.blend(0xFF232837, rawAccent, 0.16f);
                    dialogFillBottom = ContrastGuard.blend(0xFF181C28, rawAccent, 0.11f);
                    dialogBorderTop = ContrastGuard.argb(48, 255, 255, 255);
                    dialogBorderBottom = ContrastGuard.argb(104, 0, 0, 0);
                    pillFillTop = ContrastGuard.blend(0xFF282E3E, rawAccent, 0.16f);
                    pillFillBottom = pillFillTop;
                    pillBorderTop = ContrastGuard.argb(38, 255, 255, 255);
                    pillBorderBottom = ContrastGuard.argb(78, 0, 0, 0);
                    tabThumbTop = ContrastGuard.blend(0xFF2D3346, rawAccent, 0.26f);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 82);
                }
                glowPrimary = 0x00000000;
                glowSecondary = 0x00000000;
                glowTertiary = 0x00000000;
                divider = light ? 0x160F172A : 0x1EFFFFFF;
                break;

            case NEO_BRUTAL:
                if (light) {
                    baseBg = 0xFFFBF8F0;
                    cardFillTop = 0xFFFFFFFF;
                    cardFillBottom = 0xFFFFFFFF;
                    cardBorderTop = 0xFF14181F;
                    cardBorderBottom = ContrastGuard.blend(0xFF14181F, rawAccent, 0.22f);
                    dialogFillTop = 0xFFFFFFFF;
                    dialogFillBottom = 0xFFFFFFFF;
                    dialogBorderTop = 0xFF14181F;
                    dialogBorderBottom = ContrastGuard.blend(0xFF14181F, rawAccent, 0.22f);
                    pillFillTop = 0xFFF2EDE0;
                    pillFillBottom = 0xFFF2EDE0;
                    pillBorderTop = 0xFF14181F;
                    pillBorderBottom = 0xFF14181F;
                    tabThumbTop = ContrastGuard.ensureContrast(rawAccent, 0xFFFFFFFF, 3.0);
                    tabThumbBorderTop = 0xFF14181F;
                    divider = 0x3414181F;
                } else {
                    baseBg = 0xFF111216;
                    cardFillTop = 0xFF1C1F27;
                    cardFillBottom = 0xFF1C1F27;
                    cardBorderTop = ContrastGuard.blend(0xFFE2E8F0, rawAccent, 0.18f);
                    cardBorderBottom = ContrastGuard.blend(0xFF030406, rawAccent, 0.28f);
                    dialogFillTop = 0xFF20242E;
                    dialogFillBottom = 0xFF20242E;
                    dialogBorderTop = ContrastGuard.blend(0xFFE2E8F0, rawAccent, 0.18f);
                    dialogBorderBottom = ContrastGuard.blend(0xFF030406, rawAccent, 0.28f);
                    pillFillTop = 0xFF252934;
                    pillFillBottom = 0xFF252934;
                    pillBorderTop = ContrastGuard.withAlpha(0xFFE2E8F0, 175);
                    pillBorderBottom = pillBorderTop;
                    tabThumbTop = ContrastGuard.ensureContrast(rawAccent, 0xFF1C1F27, 3.0);
                    tabThumbBorderTop = 0xFFE2E8F0;
                    divider = 0x34E2E8F0;
                }
                glowPrimary = 0x00000000;
                glowSecondary = 0x00000000;
                glowTertiary = 0x00000000;
                break;

            case EDITORIAL_PAPER:
                if (light) {
                    baseBg = 0xFFF4EFE6;
                    cardFillTop = 0xFFFCF9F2;
                    cardFillBottom = 0xFFFCF9F2;
                    cardBorderTop = 0x2E3B2F23;
                    cardBorderBottom = cardBorderTop;
                    dialogFillTop = 0xFFFCF9F2;
                    dialogFillBottom = 0xFFFCF9F2;
                    dialogBorderTop = 0x343B2F23;
                    dialogBorderBottom = dialogBorderTop;
                    pillFillTop = 0xFFEDE6D9;
                    pillFillBottom = 0xFFEDE6D9;
                    pillBorderTop = 0x2A3B2F23;
                    pillBorderBottom = pillBorderTop;
                    tabThumbTop = 0xFFFCF9F2;
                    tabThumbBorderTop = 0x343B2F23;
                    divider = 0x243B2F23;
                } else {
                    baseBg = 0xFF161412;
                    cardFillTop = 0xFF201D1A;
                    cardFillBottom = 0xFF201D1A;
                    cardBorderTop = 0x2CE8DCC8;
                    cardBorderBottom = cardBorderTop;
                    dialogFillTop = 0xFF25211D;
                    dialogFillBottom = 0xFF25211D;
                    dialogBorderTop = 0x32E8DCC8;
                    dialogBorderBottom = dialogBorderTop;
                    pillFillTop = 0xFF2A2520;
                    pillFillBottom = 0xFF2A2520;
                    pillBorderTop = 0x2AE8DCC8;
                    pillBorderBottom = pillBorderTop;
                    tabThumbTop = 0xFF332D27;
                    tabThumbBorderTop = 0x38E8DCC8;
                    divider = 0x26E8DCC8;
                }
                glowPrimary = 0x00000000;
                glowSecondary = 0x00000000;
                glowTertiary = 0x00000000;
                break;

            case CYBER_HUD:
                if (light) {
                    baseBg = ContrastGuard.blend(0xFFEAEFF7, rawAccent, 0.05f);
                    cardFillTop = 0xFFFAFCFF;
                    cardFillBottom = ContrastGuard.blend(0xFFECF2FA, rawAccent, 0.05f);
                    cardBorderTop = ContrastGuard.withAlpha(rawAccent, 95);
                    cardBorderBottom = ContrastGuard.withAlpha(rawSecondary, 75);
                    dialogFillTop = 0xFFFCFDFF;
                    dialogFillBottom = ContrastGuard.blend(0xFFEDF3FB, rawAccent, 0.06f);
                    dialogBorderTop = ContrastGuard.withAlpha(rawAccent, 112);
                    dialogBorderBottom = ContrastGuard.withAlpha(rawSecondary, 88);
                    pillFillTop = ContrastGuard.blend(0xFFF3F7FD, rawAccent, 0.07f);
                    pillFillBottom = ContrastGuard.blend(0xFFE5EEF9, rawAccent, 0.09f);
                    pillBorderTop = ContrastGuard.withAlpha(rawAccent, 110);
                    pillBorderBottom = ContrastGuard.withAlpha(rawSecondary, 82);
                    tabThumbTop = ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.14f);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 150);
                    divider = ContrastGuard.withAlpha(rawAccent, 36);
                } else {
                    baseBg = ContrastGuard.blend(0xFF070A10, rawAccent, 0.04f);
                    cardFillTop = ContrastGuard.blend(0xFF111826, rawAccent, 0.09f);
                    cardFillBottom = ContrastGuard.blend(0xFF0B101A, rawAccent, 0.05f);
                    cardBorderTop = ContrastGuard.withAlpha(rawAccent, 128);
                    cardBorderBottom = ContrastGuard.withAlpha(rawSecondary, 88);
                    dialogFillTop = ContrastGuard.blend(0xFF141D2E, rawAccent, 0.10f);
                    dialogFillBottom = ContrastGuard.blend(0xFF0C121E, rawAccent, 0.06f);
                    dialogBorderTop = ContrastGuard.withAlpha(rawAccent, 144);
                    dialogBorderBottom = ContrastGuard.withAlpha(rawSecondary, 96);
                    pillFillTop = ContrastGuard.blend(0xFF151F31, rawAccent, 0.12f);
                    pillFillBottom = ContrastGuard.blend(0xFF0E1522, rawAccent, 0.08f);
                    pillBorderTop = ContrastGuard.withAlpha(rawAccent, 136);
                    pillBorderBottom = ContrastGuard.withAlpha(rawSecondary, 92);
                    tabThumbTop = ContrastGuard.blend(0xFF1D2A42, rawAccent, 0.28f);
                    tabThumbBorderTop = ContrastGuard.withAlpha(rawAccent, 185);
                    divider = ContrastGuard.withAlpha(rawAccent, 46);
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 28 : 48);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 20 : 36);
                glowTertiary = 0x00000000;
                break;

            case FROSTED_GLASS:
                if (light) {
                    baseBg = ContrastGuard.blend(0xFFF2F5FA, rawAccent, 0.06f);
                    cardFillTop = ContrastGuard.argb(232, 255, 255, 255);
                    cardFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.04f), 200);
                    cardBorderTop = ContrastGuard.argb(245, 255, 255, 255);
                    cardBorderBottom = ContrastGuard.withAlpha(rawAccent, 68);
                    dialogFillTop = ContrastGuard.argb(248, 255, 255, 255);
                    dialogFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.045f), 236);
                    dialogBorderTop = ContrastGuard.argb(255, 255, 255, 255);
                    dialogBorderBottom = ContrastGuard.withAlpha(rawAccent, 88);
                    pillFillTop = ContrastGuard.argb(235, 255, 255, 255);
                    pillFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFFFFFFFF, rawAccent, 0.055f), 198);
                    pillBorderTop = ContrastGuard.argb(250, 255, 255, 255);
                    pillBorderBottom = ContrastGuard.withAlpha(rawAccent, 78);
                    tabThumbTop = ContrastGuard.argb(248, 255, 255, 255);
                    tabThumbBorderTop = ContrastGuard.argb(255, 255, 255, 255);
                } else {
                    baseBg = ContrastGuard.blend(0xFF0A0D15, rawAccent, 0.08f);
                    cardFillTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF1D2534, rawAccent, 0.14f), 166);
                    cardFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF111622, rawAccent, 0.10f), 136);
                    cardBorderTop = ContrastGuard.argb(82, 255, 255, 255);
                    cardBorderBottom = ContrastGuard.withAlpha(rawSecondary, 36);
                    dialogFillTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF1A2232, rawAccent, 0.13f), 242);
                    dialogFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF101522, rawAccent, 0.10f), 236);
                    dialogBorderTop = ContrastGuard.argb(88, 255, 255, 255);
                    dialogBorderBottom = ContrastGuard.withAlpha(rawSecondary, 44);
                    pillFillTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF232C3F, rawAccent, 0.15f), 178);
                    pillFillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF151C2B, rawAccent, 0.11f), 144);
                    pillBorderTop = ContrastGuard.argb(84, 255, 255, 255);
                    pillBorderBottom = ContrastGuard.withAlpha(rawSecondary, 40);
                    tabThumbTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF2F3D57, rawAccent, 0.22f), 220);
                    tabThumbBorderTop = ContrastGuard.argb(104, 255, 255, 255);
                }
                glowPrimary = ContrastGuard.withAlpha(rawAccent, light ? 58 : 92);
                glowSecondary = ContrastGuard.withAlpha(rawSecondary, light ? 44 : 74);
                glowTertiary = ContrastGuard.withAlpha(ContrastGuard.blend(rawAccent, rawSecondary, 0.5f), light ? 34 : 54);
                divider = light ? 0x160F172A : 0x1EFFFFFF;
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
                glowPrimary = 0x00000000;
                glowSecondary = 0x00000000;
                glowTertiary = 0x00000000;
                divider = light ? 0x160F172A : 0x1EFFFFFF;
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

        int ripple = ContrastGuard.withAlpha(accentBlue, light ? 28 : 42);
        int switchTrackOff = light ? 0x330F172A : 0x3AFFFFFF;
        int switchTrackOnStart = accentBlue;
        int switchTrackOnEnd = resolvedSpec.gradientControls
                ? ContrastGuard.blend(accentBlue, accentSecondary, 0.55f)
                : accentBlue;
        int switchThumb = 0xFFFFFFFF;

        return new ColorTokens(
                mat, color, resolvedSpec, light,
                baseBg, glowPrimary, glowSecondary, glowTertiary,
                cardFillTop, cardFillBottom, cardBorderTop, cardBorderBottom,
                dialogFillTop, dialogFillBottom, dialogBorderTop, dialogBorderBottom,
                pillFillTop, pillFillBottom, pillBorderTop, pillBorderBottom,
                tabThumbTop, tabThumbBorderTop,
                textPrimary, textSecondary, textTertiary,
                rawAccent, rawSecondary,
                accentBlue, accentSecondary, accentText, onAccentText,
                dangerRed, warningOrange, successGreen,
                nativeChipBg, nativeChipText, nativeChipBorder, restartBadgeBg, restartBadgeText,
                divider, ripple, switchTrackOff,
                switchTrackOnStart, switchTrackOnEnd, switchThumb);
    }

    /**
     * Reads Android 12+ system Monet dynamic wallpaper palette tokens ({@code system_accent1_*},
     * {@code system_accent2_*}, {@code system_neutral1_*}) natively with zero extra dependencies.
     */
    private static int[] resolveSystemDynamicSeeds(Context ctx, boolean light) {
        int fallbackAccent = light ? AccentColor.MONET.accentLight : AccentColor.MONET.accentDark;
        int fallbackSecondary = light ? AccentColor.MONET.secondaryLight : AccentColor.MONET.secondaryDark;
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
