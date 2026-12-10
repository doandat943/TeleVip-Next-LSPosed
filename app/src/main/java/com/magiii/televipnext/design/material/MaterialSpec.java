package com.magiii.televipnext.design.material;

/**
 * Physical geometry &amp; chrome parameters for a {@link SurfaceMaterial}, scaled cleanly by the
 * user's corner scale factor ({@code 0.7f..1.35f}).
 */
public final class MaterialSpec {

    public static final float MIN_CORNER_SCALE = 0.70f;
    public static final float MAX_CORNER_SCALE = 1.35f;

    public final SurfaceMaterial material;
    public final float cardRadiusDp;
    public final float dialogRadiusDp;
    public final float pillRadiusDp;
    public final float borderStrokeDp;
    public final float cardElevationDp;
    public final boolean specularRim;
    public final boolean gradientControls;
    public final boolean useSegmentedTabs;
    public final boolean useBackdropBlur;
    public final boolean tonalElevation;

    private MaterialSpec(
            SurfaceMaterial material,
            float cardRadiusDp,
            float dialogRadiusDp,
            float pillRadiusDp,
            float borderStrokeDp,
            float cardElevationDp,
            boolean specularRim,
            boolean gradientControls,
            boolean useSegmentedTabs,
            boolean useBackdropBlur,
            boolean tonalElevation) {
        this.material = material;
        this.cardRadiusDp = cardRadiusDp;
        this.dialogRadiusDp = dialogRadiusDp;
        this.pillRadiusDp = pillRadiusDp;
        this.borderStrokeDp = borderStrokeDp;
        this.cardElevationDp = cardElevationDp;
        this.specularRim = specularRim;
        this.gradientControls = gradientControls;
        this.useSegmentedTabs = useSegmentedTabs;
        this.useBackdropBlur = useBackdropBlur;
        this.tonalElevation = tonalElevation;
    }

    public static float clampCornerScale(float scale) {
        if (Float.isNaN(scale) || Float.isInfinite(scale)) return 1.0f;
        return Math.max(MIN_CORNER_SCALE, Math.min(MAX_CORNER_SCALE, scale));
    }

    public static MaterialSpec of(SurfaceMaterial material, float cornerScale) {
        SurfaceMaterial m = material != null ? material : SurfaceMaterial.CLEAN;
        float s = clampCornerScale(cornerScale);
        switch (m) {
            case MATERIAL_YOU:
                return new MaterialSpec(
                        m,
                        22f * s,
                        28f * s,
                        16f * s,
                        0.75f,
                        1.0f,
                        false,
                        false,
                        true,
                        false,
                        true);
            case LIQUID_GLASS:
                return new MaterialSpec(
                        m,
                        20f * s,
                        26f * s,
                        14f * s,
                        1.0f,
                        0f,
                        true,
                        true,
                        true,
                        true,
                        false);
            case NEON_AURORA:
                return new MaterialSpec(
                        m,
                        18f * s,
                        24f * s,
                        12f * s,
                        1.15f,
                        0f,
                        true,
                        true,
                        true,
                        false,
                        false);
            case CLEAN:
            default:
                return new MaterialSpec(
                        SurfaceMaterial.CLEAN,
                        14f * s,
                        20f * s,
                        10f * s,
                        0.75f,
                        2.0f,
                        false,
                        false,
                        false,
                        false,
                        false);
        }
    }
}
