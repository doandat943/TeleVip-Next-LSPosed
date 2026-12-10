package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;

/**
 * Immutable semantic color &amp; geometry token snapshot resolved by {@link PaletteEngine}
 * across all 3 axes (Palette Source, Surface Material, and Atmosphere Pack).
 */
public final class ColorTokens {

    public final SurfaceMaterial material;
    public final PaletteSource paletteSource;
    public final MaterialSpec spec;
    public final AtmospherePack atmosphere;
    public final boolean light;

    // Backdrop & ambient glows
    public final int baseBg;
    public final int glowPrimary;
    public final int glowSecondary;
    public final int glowTertiary;
    public final int headerScrimTop;
    public final int headerScrimMid;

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
    public final int pillSelectedFill;
    public final int pillSelectedBorder;

    public final int tabTrackFill;
    public final int tabTrackBorder;
    public final int tabThumbTop;
    public final int tabThumbBottom;
    public final int tabThumbBorderTop;
    public final int tabThumbBorderBottom;

    // Typography & accents
    public final int textPrimary;
    public final int textSecondary;
    public final int textTertiary;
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
    public final int switchTrackOffBorder;
    public final int switchTrackOnStart;
    public final int switchTrackOnEnd;
    public final int switchThumb;

    public ColorTokens(
            SurfaceMaterial material,
            PaletteSource paletteSource,
            MaterialSpec spec,
            AtmospherePack atmosphere,
            boolean light,
            int baseBg,
            int glowPrimary,
            int glowSecondary,
            int glowTertiary,
            int headerScrimTop,
            int headerScrimMid,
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
            int pillSelectedFill,
            int pillSelectedBorder,
            int tabTrackFill,
            int tabTrackBorder,
            int tabThumbTop,
            int tabThumbBottom,
            int tabThumbBorderTop,
            int tabThumbBorderBottom,
            int textPrimary,
            int textSecondary,
            int textTertiary,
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
            int switchTrackOffBorder,
            int switchTrackOnStart,
            int switchTrackOnEnd,
            int switchThumb) {
        this.material = material;
        this.paletteSource = paletteSource;
        this.spec = spec;
        this.atmosphere = atmosphere;
        this.light = light;
        this.baseBg = baseBg;
        this.glowPrimary = glowPrimary;
        this.glowSecondary = glowSecondary;
        this.glowTertiary = glowTertiary;
        this.headerScrimTop = headerScrimTop;
        this.headerScrimMid = headerScrimMid;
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
        this.pillSelectedFill = pillSelectedFill;
        this.pillSelectedBorder = pillSelectedBorder;
        this.tabTrackFill = tabTrackFill;
        this.tabTrackBorder = tabTrackBorder;
        this.tabThumbTop = tabThumbTop;
        this.tabThumbBottom = tabThumbBottom;
        this.tabThumbBorderTop = tabThumbBorderTop;
        this.tabThumbBorderBottom = tabThumbBorderBottom;
        this.textPrimary = textPrimary;
        this.textSecondary = textSecondary;
        this.textTertiary = textTertiary;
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
        this.switchTrackOffBorder = switchTrackOffBorder;
        this.switchTrackOnStart = switchTrackOnStart;
        this.switchTrackOnEnd = switchTrackOnEnd;
        this.switchThumb = switchThumb;
    }
}
