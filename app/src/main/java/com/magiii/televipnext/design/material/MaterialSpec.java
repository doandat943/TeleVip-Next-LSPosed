package com.magiii.televipnext.design.material;

/**
 * Physical geometry, backdrop, surface, switch, and chrome parameters for a {@link SurfaceMaterial}.
 */
public final class MaterialSpec {

    public enum SurfaceStyle {
        HAIRLINE,
        TONAL_ROUNDED,
        SPECULAR_GLASS,
        NEO_BRUTAL,
        EDITORIAL_RULED,
        CYBER_HUD
    }

    public enum BackdropStyle {
        SOLID,
        AURORA_ORBS,
        DOT_MATRIX,
        PAPER_RULED,
        MICRO_GRID
    }

    public enum SwitchStyle {
        IOS_PILL,
        BRUTAL_BOX,
        EDITORIAL_SLIM,
        HUD_TECH
    }

    private static final MaterialSpec SPEC_CLEAN = new MaterialSpec(
            14f, 20f, 10f,
            SurfaceStyle.HAIRLINE, BackdropStyle.SOLID, SwitchStyle.IOS_PILL,
            false, false, false, false, false,
            216, 194, 206, 184);

    private static final MaterialSpec SPEC_CLEAN_2 = new MaterialSpec(
            22f, 28f, 14f,
            SurfaceStyle.TONAL_ROUNDED, BackdropStyle.SOLID, SwitchStyle.IOS_PILL,
            false, true, false, true, false,
            212, 190, 202, 180);

    private static final MaterialSpec SPEC_FROSTED_GLASS = new MaterialSpec(
            20f, 26f, 14f,
            SurfaceStyle.SPECULAR_GLASS, BackdropStyle.AURORA_ORBS, SwitchStyle.IOS_PILL,
            true, true, true, true, true,
            196, 148, 188, 142);

    private static final MaterialSpec SPEC_NEO_BRUTAL = new MaterialSpec(
            8f, 10f, 6f,
            SurfaceStyle.NEO_BRUTAL, BackdropStyle.DOT_MATRIX, SwitchStyle.BRUTAL_BOX,
            false, true, false, true, true,
            240, 232, 230, 220);

    private static final MaterialSpec SPEC_EDITORIAL_PAPER = new MaterialSpec(
            4f, 6f, 4f,
            SurfaceStyle.EDITORIAL_RULED, BackdropStyle.PAPER_RULED, SwitchStyle.EDITORIAL_SLIM,
            false, false, false, true, false,
            238, 228, 228, 218);

    private static final MaterialSpec SPEC_CYBER_HUD = new MaterialSpec(
            10f, 14f, 6f,
            SurfaceStyle.CYBER_HUD, BackdropStyle.MICRO_GRID, SwitchStyle.HUD_TECH,
            true, true, true, true, true,
            204, 178, 194, 168);

    public final float cardRadiusDp;
    public final float dialogRadiusDp;
    public final float controlRadiusDp;
    public final SurfaceStyle surfaceStyle;
    public final BackdropStyle backdropStyle;
    public final SwitchStyle switchStyle;
    public final boolean specularRim;
    public final boolean gradientControls;
    public final boolean useSegmentedTabs;
    public final boolean usesFloatingChrome;
    public final boolean usesInsideSectionHeaders;
    public final boolean usesSolidBadges;
    public final int backdropCardAlphaLight;
    public final int backdropCardAlphaDark;
    public final int backdropPillAlphaLight;
    public final int backdropPillAlphaDark;

    private MaterialSpec(
            float cardRadiusDp,
            float dialogRadiusDp,
            float controlRadiusDp,
            SurfaceStyle surfaceStyle,
            BackdropStyle backdropStyle,
            SwitchStyle switchStyle,
            boolean gradientControls,
            boolean useSegmentedTabs,
            boolean usesFloatingChrome,
            boolean usesInsideSectionHeaders,
            boolean usesSolidBadges,
            int backdropCardAlphaLight,
            int backdropCardAlphaDark,
            int backdropPillAlphaLight,
            int backdropPillAlphaDark) {
        this.cardRadiusDp = cardRadiusDp;
        this.dialogRadiusDp = dialogRadiusDp;
        this.controlRadiusDp = controlRadiusDp;
        this.surfaceStyle = surfaceStyle;
        this.backdropStyle = backdropStyle;
        this.switchStyle = switchStyle;
        this.specularRim = (surfaceStyle == SurfaceStyle.SPECULAR_GLASS);
        this.gradientControls = gradientControls;
        this.useSegmentedTabs = useSegmentedTabs;
        this.usesFloatingChrome = usesFloatingChrome;
        this.usesInsideSectionHeaders = usesInsideSectionHeaders;
        this.usesSolidBadges = usesSolidBadges;
        this.backdropCardAlphaLight = backdropCardAlphaLight;
        this.backdropCardAlphaDark = backdropCardAlphaDark;
        this.backdropPillAlphaLight = backdropPillAlphaLight;
        this.backdropPillAlphaDark = backdropPillAlphaDark;
    }

    public static MaterialSpec of(SurfaceMaterial material) {
        SurfaceMaterial m = material != null ? material : SurfaceMaterial.CLEAN;
        switch (m) {
            case CLEAN_2:
                return SPEC_CLEAN_2;
            case FROSTED_GLASS:
                return SPEC_FROSTED_GLASS;
            case NEO_BRUTAL:
                return SPEC_NEO_BRUTAL;
            case EDITORIAL_PAPER:
                return SPEC_EDITORIAL_PAPER;
            case CYBER_HUD:
                return SPEC_CYBER_HUD;
            case CLEAN:
            default:
                return SPEC_CLEAN;
        }
    }
}
