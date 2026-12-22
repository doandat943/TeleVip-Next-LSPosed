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

    void init(int w, int h, float density, float effectiveDensity, boolean light, long seed);

    void onResize(int w, int h, int oldW, int oldH);

    void step(float dt, float tSec, int w, int h, float density);

    void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx);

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
        public int getActiveElementCount() {
            return 0;
        }
    };
}
