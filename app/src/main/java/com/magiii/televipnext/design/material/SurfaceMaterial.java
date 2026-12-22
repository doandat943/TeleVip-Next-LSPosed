package com.magiii.televipnext.design.material;

import com.magiii.televipnext.core.i18n.Keys;

/**
 * Six distinct UI geometry &amp; physical material languages for TeleVip Next's Design Studio
 * (orthogonal to {@link com.magiii.televipnext.design.tokens.AccentColor}).
 * <ul>
 *     <li>{@link #CLEAN} — crisp elevated cards, hairline borders, underline tabs</li>
 *     <li>{@link #SOFT_CLAY} — pillowy pastel-tinted cushions with expressive controls</li>
 *     <li>{@link #FROSTED_GLASS} — floating pill chrome, specular glass panels, aurora backdrop</li>
 *     <li>{@link #NEO_BRUTAL} — bold ink outlines, hard poster shadows, dot-matrix canvas</li>
 *     <li>{@link #EDITORIAL_PAPER} — warm archival paper, accent top rule, ruled ledger lines</li>
 *     <li>{@link #CYBER_HUD} — precision micro-grid panels, glowing corner ticks, tech switches</li>
 * </ul>
 */
public enum SurfaceMaterial {
    CLEAN(0, "clean", Keys.DesignMaterialClean, Keys.DesignMaterialCleanDesc),
    SOFT_CLAY(1, "soft_clay", Keys.DesignMaterialSoftClay, Keys.DesignMaterialSoftClayDesc),
    FROSTED_GLASS(2, "frosted_glass", Keys.DesignMaterialFrostedGlass, Keys.DesignMaterialFrostedGlassDesc),
    NEO_BRUTAL(3, "neo_brutal", Keys.DesignMaterialNeoBrutal, Keys.DesignMaterialNeoBrutalDesc),
    EDITORIAL_PAPER(4, "editorial_paper", Keys.DesignMaterialEditorialPaper, Keys.DesignMaterialEditorialPaperDesc),
    CYBER_HUD(5, "cyber_hud", Keys.DesignMaterialCyberHud, Keys.DesignMaterialCyberHudDesc);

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
