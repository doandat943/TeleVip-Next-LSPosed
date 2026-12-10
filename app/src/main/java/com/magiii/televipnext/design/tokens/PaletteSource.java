package com.magiii.televipnext.design.tokens;

/**
 * Axis 1 — Color Palette Source for TeleVip Next's 3-Axis Design Engine.
 */
public enum PaletteSource {
    /** Follow Telegram's active Light/Dark theme with TeleVip's refined neutral palette. */
    TELEGRAM("telegram"),
    /** Android 12+ Material You Dynamic Color extracted from system wallpaper Monet tokens. */
    MATERIAL_YOU("material_you"),
    /** Curated TeleVip color presets (Vietnam Lotus, Sakura Blush, Emerald Pine, Amethyst Dusk, etc.). */
    PRESET("preset"),
    /** User-created or imported {@code .tvtheme.json} custom theme. */
    CUSTOM("custom");

    public final String id;

    PaletteSource(String id) {
        this.id = id;
    }

    public static PaletteSource fromId(String id) {
        if (id != null) {
            for (PaletteSource src : values()) {
                if (src.id.equalsIgnoreCase(id.trim())) {
                    return src;
                }
            }
        }
        return TELEGRAM;
    }
}
