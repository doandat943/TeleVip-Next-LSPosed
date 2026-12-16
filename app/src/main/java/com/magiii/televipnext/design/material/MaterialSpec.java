package com.magiii.televipnext.design.material;

/**
 * Physical geometry &amp; chrome parameters for a {@link SurfaceMaterial}.
 */
public final class MaterialSpec {

    public final SurfaceMaterial material;
    public final float cardRadiusDp;
    public final float dialogRadiusDp;
    public final float borderStrokeDp;
    public final boolean specularRim;
    public final boolean gradientControls;
    public final boolean useSegmentedTabs;
    public final boolean usesFloatingChrome;

    private MaterialSpec(
            SurfaceMaterial material,
            float cardRadiusDp,
            float dialogRadiusDp,
            float borderStrokeDp,
            boolean specularRim,
            boolean gradientControls,
            boolean useSegmentedTabs,
            boolean usesFloatingChrome) {
        this.material = material;
        this.cardRadiusDp = cardRadiusDp;
        this.dialogRadiusDp = dialogRadiusDp;
        this.borderStrokeDp = borderStrokeDp;
        this.specularRim = specularRim;
        this.gradientControls = gradientControls;
        this.useSegmentedTabs = useSegmentedTabs;
        this.usesFloatingChrome = usesFloatingChrome;
    }

    public static MaterialSpec of(SurfaceMaterial material) {
        SurfaceMaterial m = material != null ? material : SurfaceMaterial.CLEAN;
        switch (m) {
            case MATERIAL_YOU:
                return new MaterialSpec(m, 22f, 28f, 0.75f, false, false, true, false);
            case FROSTED_GLASS:
                return new MaterialSpec(m, 20f, 26f, 1.0f, true, true, true, true);
            case NEON_AURORA:
                return new MaterialSpec(m, 18f, 24f, 1.15f, true, true, true, true);
            case CLEAN:
            default:
                return new MaterialSpec(SurfaceMaterial.CLEAN, 14f, 20f, 0.75f, false, false, false, false);
        }
    }
}
