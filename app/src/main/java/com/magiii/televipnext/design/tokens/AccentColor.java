package com.magiii.televipnext.design.tokens;

import com.magiii.televipnext.core.i18n.Keys;

/**
 * Single Source of Truth for UI accent colors, completely decoupled from
 * {@link com.magiii.televipnext.design.material.SurfaceMaterial} and Atmosphere effects.
 * <ul>
 *     <li>{@link #MONET} — reads Android 12+ dynamic wallpaper Monet tokens</li>
 *     <li>{@link #ATMOSPHERE} — uses the active Atmosphere pack's pure holiday colors (falls back to {@link #BLUE} when Atmosphere is off)</li>
 *     <li>Curated fixed presets ({@link #BLUE}, {@link #AURORA}, {@link #EMERALD}, {@link #AMBER},
 *         {@link #ROSE}, {@link #CYAN})</li>
 * </ul>
 */
public enum AccentColor {
    MONET("monet", Keys.DesignColorMonet, true, 0xFF2563EB, 0xFF93C5FD, 0xFF4F46E5, 0xFFA5B4FC),
    ATMOSPHERE("atmosphere", Keys.DesignColorAtmosphere, true, 0xFF007AFF, 0xFF54A8FF, 0xFF3B82F6, 0xFF60A5FA),
    BLUE("blue", Keys.DesignColorBlue, false, 0xFF007AFF, 0xFF54A8FF, 0xFF3B82F6, 0xFF60A5FA),
    AURORA("aurora", Keys.DesignColorAurora, false, 0xFF6B4CE6, 0xFF9F7AEA, 0xFF00A8CC, 0xFF38BDF8),
    EMERALD("emerald", Keys.DesignColorEmerald, false, 0xFF059669, 0xFF34D399, 0xFF0D9488, 0xFF2DD4BF),
    AMBER("amber", Keys.DesignColorAmber, false, 0xFFD97706, 0xFFFBBF24, 0xFFEA580C, 0xFFFB923C),
    ROSE("rose", Keys.DesignColorRose, false, 0xFFE11D48, 0xFFFB7185, 0xFFDB2777, 0xFFF472B6),
    CYAN("cyan", Keys.DesignColorCyan, false, 0xFF0284C7, 0xFF38BDF8, 0xFF06B6D4, 0xFF22D3EE);

    public final String slug;
    public final String labelKey;
    public final boolean dynamic;
    public final int accentLight;
    public final int accentDark;
    public final int secondaryLight;
    public final int secondaryDark;

    AccentColor(
            String slug,
            String labelKey,
            boolean dynamic,
            int accentLight,
            int accentDark,
            int secondaryLight,
            int secondaryDark) {
        this.slug = slug;
        this.labelKey = labelKey;
        this.dynamic = dynamic;
        this.accentLight = accentLight;
        this.accentDark = accentDark;
        this.secondaryLight = secondaryLight;
        this.secondaryDark = secondaryDark;
    }

    public static AccentColor fromSlug(String slug) {
        if (slug != null) {
            String trimmed = slug.trim();
            for (AccentColor c : values()) {
                if (c.slug.equalsIgnoreCase(trimmed) || c.name().equalsIgnoreCase(trimmed)) {
                    return c;
                }
            }
        }
        return BLUE;
    }
}
