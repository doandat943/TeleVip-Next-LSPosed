package com.magiii.televipnext.design.atmosphere.core;

import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Reusable zero-allocation scratch paints, paths, rects, matrix, and vertex buffers for Atmosphere
 * drawing. Supports view-level alpha baking via {@link ScaledPaint} so translucent overlays never
 * force Android HWUI to allocate full-screen offscreen RenderTarget FBOs.
 * <p>
 * Only instantiated at Android draw time so host-JVM tests of {@link AmbientScene} and
 * {@code AtmospherePacks} never trigger Android graphics initialization.
 */
public final class AtmosphereDrawContext {

    public final Paint fill;
    public final Paint stroke;
    public final Paint glow;
    public final Paint accent;
    public final Paint spec;
    public final Paint sprite;
    /** Plain unscaled paint at alpha 255 for {@code Canvas.drawVertices} (alpha baked in vertex colors). */
    public final Paint rawVertices;
    public final Matrix matrix = new Matrix();
    public final float[] quadVerts = new float[8];
    public final int[] quadColors = new int[4];
    public final Path path1 = new Path();
    public final Path path2 = new Path();
    public final Path path3 = new Path();
    public final RectF rect1 = new RectF();
    public final RectF rect2 = new RectF();

    private float alphaScale = 1.0f;

    private static final ThreadLocal<AtmosphereDrawContext> THREAD_LOCAL =
            ThreadLocal.withInitial(AtmosphereDrawContext::new);

    public AtmosphereDrawContext() {
        fill = new ScaledPaint(Paint.ANTI_ALIAS_FLAG);
        stroke = new ScaledPaint(Paint.ANTI_ALIAS_FLAG);
        glow = new ScaledPaint(Paint.ANTI_ALIAS_FLAG);
        accent = new ScaledPaint(Paint.ANTI_ALIAS_FLAG);
        spec = new ScaledPaint(Paint.ANTI_ALIAS_FLAG);
        sprite = new ScaledPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        rawVertices = new Paint(Paint.ANTI_ALIAS_FLAG);
        initPaintDefaults();
        resetDefaults(1.0f);
    }

    private void initPaintDefaults() {
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        glow.setStyle(Paint.Style.FILL);
        accent.setStyle(Paint.Style.FILL);
        spec.setStyle(Paint.Style.FILL);
        sprite.setStyle(Paint.Style.FILL);
        rawVertices.setStyle(Paint.Style.FILL);
        rawVertices.setAlpha(255);
    }

    public static AtmosphereDrawContext threadLocal() {
        return THREAD_LOCAL.get();
    }

    /** Pure-Java alpha byte scaling suitable for host-JVM unit testing. */
    public static int scaleAlphaByte(int alpha, float scale) {
        int clampedAlpha = Math.max(0, Math.min(255, alpha));
        if (scale >= 0.999f) return clampedAlpha;
        if (scale <= 0f) return 0;
        return Math.max(0, Math.min(255, Math.round(clampedAlpha * scale)));
    }

    /** Pure-Java ARGB color alpha scaling preserving RGB channels. */
    public static int scaleColorAlpha(int argbColor, float scale) {
        if (scale >= 0.999f) return argbColor;
        int alpha = (argbColor >>> 24) & 0xFF;
        if (alpha == 0) return argbColor;
        return (scaleAlphaByte(alpha, scale) << 24) | (argbColor & 0x00FFFFFF);
    }

    public float getAlphaScale() {
        return alphaScale;
    }

    public void resetDefaults() {
        resetDefaults(1.0f);
    }

    public void resetDefaults(float alphaScale) {
        float s = alphaScale < 0f ? 0f : (alphaScale > 1f ? 1f : alphaScale);
        this.alphaScale = s;
        int baseAlpha = Math.round(255f * s);

        clearPaintExtras(fill, Paint.Style.FILL, baseAlpha);
        clearPaintExtras(stroke, Paint.Style.STROKE, baseAlpha);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        clearPaintExtras(glow, Paint.Style.FILL, baseAlpha);
        clearPaintExtras(accent, Paint.Style.FILL, baseAlpha);
        clearPaintExtras(sprite, Paint.Style.FILL, baseAlpha);
        clearPaintExtras(spec, Paint.Style.FILL, baseAlpha);
        spec.setColor(0xD7FFFFFF);

        if (rawVertices.getShader() != null) {
            rawVertices.setShader(null);
        }
        if (rawVertices.getColorFilter() != null) {
            rawVertices.setColorFilter(null);
        }
        rawVertices.setAlpha(255);

        path1.rewind();
        path2.rewind();
        path3.rewind();
    }

    public void resetForEmblem() {
        resetDefaults(1.0f);
    }

    private static void clearPaintExtras(Paint p, Paint.Style style, int rawAlpha) {
        if (p.getShader() != null) {
            p.setShader(null);
        }
        if (p.getColorFilter() != null) {
            p.setColorFilter(null);
        }
        if (p.getStyle() != style) {
            p.setStyle(style);
        }
        if (p instanceof ScaledPaint) {
            ((ScaledPaint) p).setRawAlpha(rawAlpha);
        } else {
            p.setAlpha(rawAlpha);
        }
    }

    private final class ScaledPaint extends Paint {
        ScaledPaint(int flags) {
            super(flags);
        }

        void setRawAlpha(int rawAlpha) {
            super.setAlpha(rawAlpha);
        }

        @Override
        public void setColor(int color) {
            super.setColor(scaleColorAlpha(color, alphaScale));
        }

        @Override
        public void setAlpha(int a) {
            super.setAlpha(scaleAlphaByte(a, alphaScale));
        }
    }
}
