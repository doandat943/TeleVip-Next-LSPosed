package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;

/**
 * Immutable semantic color &amp; geometry token snapshot resolved by {@link PaletteEngine}
 * from the active {@link SurfaceMaterial} and {@link AccentColor}.
 */
public final class ColorTokens {

    public final SurfaceMaterial material;
    public final AccentColor accentColor;
    public final MaterialSpec spec;
    public final boolean light;
    public final boolean backgroundTinted;
    public final boolean backdropActive;

    // Unified opaque surface tokens (shared by TeleVip Next UI and TelegramThemeEngine)
    public final int surfacePrimary;
    public final int surfaceSecondary;
    public final int surfaceElevated;
    public final int surfaceDivider;

    // Backdrop & ambient glows
    public final int baseBg;
    public final int glowPrimary;
    public final int glowSecondary;
    public final int glowTertiary;

    // Cards & dialogs
    public final int cardFillTop;
    public final int cardFillBottom;
    public final int cardBorderTop;
    public final int cardBorderBottom;

    public final int dialogFillTop;
    public final int dialogFillBottom;
    public final int dialogBorderTop;
    public final int dialogBorderBottom;

    // Pills, tabs, inset surfaces
    public final int pillFillTop;
    public final int pillFillBottom;
    public final int pillBorderTop;
    public final int pillBorderBottom;

    public final int tabThumbTop;
    public final int tabThumbBorderTop;

    // Typography & accents
    public final int textPrimary;
    public final int textSecondary;
    public final int textTertiary;
    public final int accentSeed;
    public final int accentSecondarySeed;
    public final int accentBlue;
    public final int accentSecondary;
    public final int accentText;
    public final int onAccentText;
    public final int dangerRed;
    public final int warningOrange;
    public final int successGreen;

    // Badges & chips
    public final int nativeChipBg;
    public final int nativeChipText;
    public final int nativeChipBorder;
    public final int restartBadgeBg;
    public final int restartBadgeText;

    // Dividers, ripples, switches
    public final int divider;
    public final int ripple;
    public final int switchTrackOff;
    public final int switchTrackOnStart;
    public final int switchTrackOnEnd;
    public final int switchThumb;

    public ColorTokens(
            SurfaceMaterial material,
            AccentColor accentColor,
            MaterialSpec spec,
            boolean light,
            boolean backgroundTinted,
            boolean backdropActive,
            int surfacePrimary,
            int surfaceSecondary,
            int surfaceElevated,
            int surfaceDivider,
            int baseBg,
            int glowPrimary,
            int glowSecondary,
            int glowTertiary,
            int cardFillTop,
            int cardFillBottom,
            int cardBorderTop,
            int cardBorderBottom,
            int dialogFillTop,
            int dialogFillBottom,
            int dialogBorderTop,
            int dialogBorderBottom,
            int pillFillTop,
            int pillFillBottom,
            int pillBorderTop,
            int pillBorderBottom,
            int tabThumbTop,
            int tabThumbBorderTop,
            int textPrimary,
            int textSecondary,
            int textTertiary,
            int accentSeed,
            int accentSecondarySeed,
            int accentBlue,
            int accentSecondary,
            int accentText,
            int onAccentText,
            int dangerRed,
            int warningOrange,
            int successGreen,
            int nativeChipBg,
            int nativeChipText,
            int nativeChipBorder,
            int restartBadgeBg,
            int restartBadgeText,
            int divider,
            int ripple,
            int switchTrackOff,
            int switchTrackOnStart,
            int switchTrackOnEnd,
            int switchThumb) {
        this.material = material;
        this.accentColor = accentColor;
        this.spec = spec;
        this.light = light;
        this.backgroundTinted = backgroundTinted;
        this.backdropActive = backdropActive;
        this.surfacePrimary = surfacePrimary;
        this.surfaceSecondary = surfaceSecondary;
        this.surfaceElevated = surfaceElevated;
        this.surfaceDivider = surfaceDivider;
        this.baseBg = baseBg;
        this.glowPrimary = glowPrimary;
        this.glowSecondary = glowSecondary;
        this.glowTertiary = glowTertiary;
        this.cardFillTop = cardFillTop;
        this.cardFillBottom = cardFillBottom;
        this.cardBorderTop = cardBorderTop;
        this.cardBorderBottom = cardBorderBottom;
        this.dialogFillTop = dialogFillTop;
        this.dialogFillBottom = dialogFillBottom;
        this.dialogBorderTop = dialogBorderTop;
        this.dialogBorderBottom = dialogBorderBottom;
        this.pillFillTop = pillFillTop;
        this.pillFillBottom = pillFillBottom;
        this.pillBorderTop = pillBorderTop;
        this.pillBorderBottom = pillBorderBottom;
        this.tabThumbTop = tabThumbTop;
        this.tabThumbBorderTop = tabThumbBorderTop;
        this.textPrimary = textPrimary;
        this.textSecondary = textSecondary;
        this.textTertiary = textTertiary;
        this.accentSeed = accentSeed;
        this.accentSecondarySeed = accentSecondarySeed;
        this.accentBlue = accentBlue;
        this.accentSecondary = accentSecondary;
        this.accentText = accentText;
        this.onAccentText = onAccentText;
        this.dangerRed = dangerRed;
        this.warningOrange = warningOrange;
        this.successGreen = successGreen;
        this.nativeChipBg = nativeChipBg;
        this.nativeChipText = nativeChipText;
        this.nativeChipBorder = nativeChipBorder;
        this.restartBadgeBg = restartBadgeBg;
        this.restartBadgeText = restartBadgeText;
        this.divider = divider;
        this.ripple = ripple;
        this.switchTrackOff = switchTrackOff;
        this.switchTrackOnStart = switchTrackOnStart;
        this.switchTrackOnEnd = switchTrackOnEnd;
        this.switchThumb = switchThumb;
    }
}
