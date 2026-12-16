package com.magiii.televipnext.design.material;

/**
 * Physical geometry &amp; chrome parameters for a {@link SurfaceMaterial}.
 */
public final class MaterialSpec {

    private static final MaterialSpec SPEC_CLEAN = new MaterialSpec(14f, 20f, false, false, false, false);
    private static final MaterialSpec SPEC_MATERIAL_YOU = new MaterialSpec(22f, 28f, false, false, true, false);
    private static final MaterialSpec SPEC_FROSTED_GLASS = new MaterialSpec(20f, 26f, true, true, true, true);
    private static final MaterialSpec SPEC_NEON_AURORA = new MaterialSpec(18f, 24f, true, true, true, true);

    public final float cardRadiusDp;
    public final float dialogRadiusDp;
    public final boolean specularRim;
    public final boolean gradientControls;
    public final boolean useSegmentedTabs;
    public final boolean usesFloatingChrome;

    private MaterialSpec(
            float cardRadiusDp,
            float dialogRadiusDp,
            boolean specularRim,
            boolean gradientControls,
            boolean useSegmentedTabs,
            boolean usesFloatingChrome) {
        this.cardRadiusDp = cardRadiusDp;
        this.dialogRadiusDp = dialogRadiusDp;
        this.specularRim = specularRim;
        this.gradientControls = gradientControls;
        this.useSegmentedTabs = useSegmentedTabs;
        this.usesFloatingChrome = usesFloatingChrome;
    }

    public static MaterialSpec of(SurfaceMaterial material) {
        SurfaceMaterial m = material != null ? material : SurfaceMaterial.CLEAN;
        switch (m) {
            case MATERIAL_YOU:
                return SPEC_MATERIAL_YOU;
            case FROSTED_GLASS:
                return SPEC_FROSTED_GLASS;
            case NEON_AURORA:
                return SPEC_NEON_AURORA;
            case CLEAN:
            default:
                return SPEC_CLEAN;
        }
    }
}
