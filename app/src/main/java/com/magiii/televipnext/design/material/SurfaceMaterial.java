package com.magiii.televipnext.design.material;

import com.magiii.televipnext.core.i18n.Keys;

/**
 * Pure UI geometry &amp; material languages for TeleVip Next's Design Studio (decoupled from color).
 * <ul>
 *     <li>{@link #CLEAN} — crisp elevated cards, hairline borders, underline tabs</li>
 *     <li>{@link #CLEAN_2} — generously rounded tonal cards with segmented pill tabs</li>
 *     <li>{@link #FROSTED_GLASS} — floating pill chrome, translucent specular glass panels, radial backdrop</li>
 * </ul>
 */
public enum SurfaceMaterial {
    CLEAN(0, "clean", Keys.DesignMaterialClean, Keys.DesignMaterialCleanDesc),
    CLEAN_2(1, "clean_2", Keys.DesignMaterialClean2, Keys.DesignMaterialClean2Desc),
    FROSTED_GLASS(2, "frosted_glass", Keys.DesignMaterialFrostedGlass, Keys.DesignMaterialFrostedGlassDesc);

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
