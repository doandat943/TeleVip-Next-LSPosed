package com.magiii.televipnext.design.atmosphere;

import com.magiii.televipnext.core.i18n.Keys;

/**
 * Vector particle shapes supported by {@link ParticleOverlayView} across built-in cultural/holiday
 * packs and user Custom Themes.
 */
public enum ParticleShape {
    NONE("none", Keys.DesignParticleNone),
    LOTUS_PETAL("lotus_petal", Keys.DesignParticleLotus),
    BLOSSOM_PETAL("blossom_petal", Keys.DesignParticleBlossom),
    SNOWFLAKE("snowflake", Keys.DesignParticleSnowflake),
    STAR_LANTERN("star_lantern", Keys.DesignParticleStar),
    SAKURA_PETAL("sakura_petal", Keys.DesignParticleSakura),
    MAPLE_LEAF("maple_leaf", Keys.DesignParticleMaple),
    BAT_SPARK("bat_spark", Keys.DesignParticleBat),
    FIREWORK_SPARK("firework_spark", Keys.DesignParticleFirework),
    DOT_BOKEH("dot_bokeh", Keys.DesignParticleBokeh);

    public final String id;
    public final String labelKey;

    ParticleShape(String id, String labelKey) {
        this.id = id;
        this.labelKey = labelKey;
    }

    public static ParticleShape fromId(String id) {
        if (id != null) {
            String trimmed = id.trim();
            for (ParticleShape shape : values()) {
                if (shape.id.equalsIgnoreCase(trimmed) || shape.name().equalsIgnoreCase(trimmed)) {
                    return shape;
                }
            }
        }
        return NONE;
    }
}
