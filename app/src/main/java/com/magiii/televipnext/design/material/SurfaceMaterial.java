package com.magiii.televipnext.design.material;

import com.magiii.televipnext.language.Keys;

/**
 * Axis 2 — Surface Material for TeleVip Next's 3-Axis Design Engine.
 * <p>
 * Replaces legacy {@code UiStyle} with 4 distinct surface languages:
 * <ul>
 *     <li>{@link #CLEAN} — crisp elevated cards, hairline borders, underline tabs</li>
 *     <li>{@link #MATERIAL_YOU} — Android 12+ Material 3 tonal surfaces &amp; plush rounded geometry</li>
 *     <li>{@link #LIQUID_GLASS} — frosted translucent specular glass with floating segmented tabs</li>
 *     <li>{@link #NEON_AURORA} — ambient radial aurora glow, luminous borders, gradient controls</li>
 * </ul>
 */
public enum SurfaceMaterial {
    CLEAN(0, "clean", Keys.DesignMaterialClean, Keys.DesignMaterialCleanDesc),
    MATERIAL_YOU(1, "material_you", Keys.DesignMaterialYou, Keys.DesignMaterialYouDesc),
    LIQUID_GLASS(2, "liquid_glass", Keys.DesignMaterialLiquidGlass, Keys.DesignMaterialLiquidGlassDesc),
    NEON_AURORA(3, "neon_aurora", Keys.DesignMaterialNeonAurora, Keys.DesignMaterialNeonAuroraDesc);

    public final int id;
    public final String slug;
    public final String labelKey;
    public final String descKey;

    SurfaceMaterial(int id, String slug, String labelKey, String descKey) {
        this.id = id;
        this.slug = slug;
        this.labelKey = labelKey;
        this.descKey = descKey;
    }

    public static SurfaceMaterial fromId(int id) {
        for (SurfaceMaterial m : values()) {
            if (m.id == id) return m;
        }
        return CLEAN;
    }

    public static SurfaceMaterial fromSlug(String slug) {
        if (slug != null) {
            String trimmed = slug.trim();
            for (SurfaceMaterial m : values()) {
                if (m.slug.equalsIgnoreCase(trimmed) || m.name().equalsIgnoreCase(trimmed)) {
                    return m;
                }
            }
        }
        return CLEAN;
    }
}
