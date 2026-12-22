package com.magiii.televipnext.design.atmosphere.core;

import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Reusable zero-allocation scratch paints, paths, and rects for Atmosphere drawing.
 * <p>
 * Only instantiated at Android draw time so host-JVM tests of {@link AmbientScene} and
 * {@code AtmospherePacks} never trigger Android graphics initialization.
 */
public final class AtmosphereDrawContext {

    public final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    public final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    public final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    public final Paint accent = new Paint(Paint.ANTI_ALIAS_FLAG);
    public final Paint spec = new Paint(Paint.ANTI_ALIAS_FLAG);
    public final Path path1 = new Path();
    public final Path path2 = new Path();
    public final Path path3 = new Path();
    public final RectF rect1 = new RectF();
    public final RectF rect2 = new RectF();

    private static final ThreadLocal<AtmosphereDrawContext> THREAD_LOCAL =
            ThreadLocal.withInitial(AtmosphereDrawContext::new);

    public AtmosphereDrawContext() {
        resetDefaults();
    }

    public static AtmosphereDrawContext threadLocal() {
        return THREAD_LOCAL.get();
    }

    public void resetDefaults() {
        fill.reset();
        fill.setFlags(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);

        stroke.reset();
        stroke.setFlags(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        glow.reset();
        glow.setFlags(Paint.ANTI_ALIAS_FLAG);
        glow.setStyle(Paint.Style.FILL);

        accent.reset();
        accent.setFlags(Paint.ANTI_ALIAS_FLAG);
        accent.setStyle(Paint.Style.FILL);

        spec.reset();
        spec.setFlags(Paint.ANTI_ALIAS_FLAG);
        spec.setStyle(Paint.Style.FILL);
        spec.setColor(0xD7FFFFFF);

        path1.reset();
        path2.reset();
        path3.reset();
    }

    public void resetForEmblem() {
        resetDefaults();
    }
}
