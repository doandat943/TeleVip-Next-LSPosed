package com.magiii.televipnext.design.atmosphere.core;

import android.graphics.Canvas;

/**
 * Self-contained ambient visual simulation for an Atmosphere Pack.
 * <p>
 * Implementations MUST keep constructors, {@link #init}, {@link #onResize}, and {@link #step}
 * 100% pure Java (no {@code android.graphics.*} calls or allocations) so host-JVM unit tests can
 * verify motion physics directly. Touch {@link Canvas} and {@link AtmosphereDrawContext} strictly
 * inside {@link #draw}.
 */
public interface AmbientScene {

    enum Presentation {
        /** Default full-canvas showcase (Design Studio preview, Welcome Gate, general overlays). */
        DEFAULT,
        /** Calm atmospheric background behind messages or UI cards (upper-sky bias, low visual noise). */
        BACKGROUND_CALM,
        /** Compact top header strip (never overlaps content rows below). */
        HEADER_STRIP
    }

    default void setPresentation(Presentation presentation) {}

    /**
     * Optional vertical band {@code [topPx, topPx + heightPx]} within the host canvas used by
     * {@link Presentation#HEADER_STRIP} scenes to confine focal effects (e.g. fireworks) to the
     * header while letting lightweight ambient particles (e.g. falling confetti) span the full view.
     * When {@code heightPx <= 0}, the full view height is treated as the header band.
     */
    default void setHeaderBand(int topPx, int heightPx) {}

    void init(int w, int h, float density, float effectiveDensity, boolean light, long seed);

    void onResize(int w, int h, int oldW, int oldH);

    void step(float dt, float tSec, int w, int h, float density);

    void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx);

    default boolean isAnimated() {
        return true;
    }

    default boolean supportsStaticCache() {
        return false;
    }

    default void drawStatic(Canvas canvas, int w, int h, float density, boolean light, AtmosphereDrawContext ctx) {}

    default void drawDynamic(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        draw(canvas, w, h, density, tSec, light, ctx);
    }

    /** Releases any cached GPU/bitmap sprites without wiping pure-Java simulation coordinates. */
    default void release() {}

    int getActiveElementCount();

    AmbientScene NONE = new AmbientScene() {
        @Override
        public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {}

        @Override
        public void onResize(int w, int h, int oldW, int oldH) {}

        @Override
        public void step(float dt, float tSec, int w, int h, float density) {}

        @Override
        public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {}

        @Override
        public boolean isAnimated() {
            return false;
        }

        @Override
        public int getActiveElementCount() {
            return 0;
        }
    };
}
