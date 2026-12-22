package com.magiii.televipnext.design.atmosphere.core;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import com.magiii.televipnext.design.atmosphere.AtmospherePack;

/**
 * Plugin contract for a self-contained cultural, holiday, or aesthetic Atmosphere Pack renderer.
 * <p>
 * Separates rich full-bleed 24x24 picker badge icons ({@link #drawPackIcon}) from perched
 * title/ghost accessories ({@link #drawTitleAccessory}), top-edge header decor
 * ({@link #drawHeaderDecor}), bespoke live simulations ({@link #createAmbientScene}), and
 * tiled chat wallpaper motifs ({@link #drawWallpaperMotif}).
 */
public interface AtmosphereRenderer {

    default boolean hasTitleAccessory() {
        return true;
    }

    default boolean hasHeaderDecor() {
        return true;
    }

    default boolean hasBackdrop() {
        return false;
    }

    /**
     * Creates a pure-Java full-bleed scenic world backdrop rendered behind UI cards and messages.
     * Shaders must be built lazily inside {@link AmbientScene#draw} only.
     */
    default AmbientScene createBackdropScene(AtmospherePack pack) {
        return AmbientScene.NONE;
    }

    /** Draws a rich full-bleed icon inside the 0..24 x 0..24 virtual canvas. */
    void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx);

    /** Draws the perched hat/crest accessory centered around brim coordinate (0, 0). */
    void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx);

    /** Draws the top-edge garland/scene decoration inside {@code (0, 0, w, h)}. */
    void drawHeaderDecor(
            Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx);

    /** Creates a fresh pure-Java ambient scene instance bound to this pack. */
    AmbientScene createAmbientScene(AtmospherePack pack);

    /** Draws a single wallpaper pattern motif centered at {@code (0, 0)} (radius ~18px). */
    void drawWallpaperMotif(Canvas canvas, boolean alt, Paint stroke, Paint fill, Path p);

    AtmosphereRenderer NONE = new AtmosphereRenderer() {
        @Override
        public boolean hasTitleAccessory() {
            return false;
        }

        @Override
        public boolean hasHeaderDecor() {
            return false;
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {}

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {}

        @Override
        public void drawHeaderDecor(
                Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {}

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return AmbientScene.NONE;
        }

        @Override
        public void drawWallpaperMotif(Canvas canvas, boolean alt, Paint stroke, Paint fill, Path p) {}
    };
}
