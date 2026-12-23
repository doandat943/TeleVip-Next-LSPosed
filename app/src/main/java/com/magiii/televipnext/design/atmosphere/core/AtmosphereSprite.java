package com.magiii.televipnext.design.atmosphere.core;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

/**
 * Immutable pre-rendered bitmap sprite cache helper for Atmosphere particles and rotating
 * backdrop elements. Must only be invoked lazily inside Android {@code draw(...)} so host-JVM
 * physics tests never touch {@code android.graphics.*}.
 */
public final class AtmosphereSprite {

    public interface Drawer {
        void draw(Canvas canvas, float refRadius, AtmosphereDrawContext ctx);
    }

    public interface RectDrawer {
        void draw(Canvas canvas, int widthPx, int heightPx, AtmosphereDrawContext ctx);
    }

    private Bitmap bitmap;
    private final float refRadius;
    private final float halfW;
    private final float halfH;

    private AtmosphereSprite(Bitmap bitmap, float refRadius) {
        this.bitmap = bitmap;
        this.refRadius = Math.max(1f, refRadius);
        this.halfW = bitmap.getWidth() * 0.5f;
        this.halfH = bitmap.getHeight() * 0.5f;
    }

    public static AtmosphereSprite render(float refRadius, float padFactor, Drawer drawer) {
        return render(refRadius, padFactor, 384, drawer);
    }

    public static AtmosphereSprite render(float refRadius, float padFactor, int maxSize, Drawer drawer) {
        if (drawer == null || refRadius <= 0f || padFactor <= 0f || maxSize < 16) return null;
        try {
            int raw = Math.round(refRadius * 2f * padFactor);
            if ((raw & 1) != 0) raw++;
            int size = Math.max(16, Math.min(maxSize, raw));
            float effectiveRefR = refRadius * (size / (float) Math.max(1, raw));
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            AtmosphereDrawContext localCtx = new AtmosphereDrawContext();
            localCtx.resetDefaults(1.0f);
            c.translate(size * 0.5f, size * 0.5f);
            drawer.draw(c, effectiveRefR, localCtx);
            return new AtmosphereSprite(bmp, effectiveRefR);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static AtmosphereSprite renderRect(int widthPx, int heightPx, RectDrawer drawer) {
        if (drawer == null || widthPx <= 0 || heightPx <= 0) return null;
        try {
            int w = Math.max(8, Math.min(1024, widthPx));
            int h = Math.max(8, Math.min(1024, heightPx));
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            AtmosphereDrawContext localCtx = new AtmosphereDrawContext();
            localCtx.resetDefaults(1.0f);
            drawer.draw(c, w, h, localCtx);
            return new AtmosphereSprite(bmp, Math.max(w, h) * 0.5f);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public boolean isValid() {
        return bitmap != null && !bitmap.isRecycled();
    }

    public void recycle() {
        Bitmap bmp = bitmap;
        bitmap = null;
        if (bmp != null && !bmp.isRecycled()) {
            bmp.recycle();
        }
    }

    public void draw(
            Canvas canvas,
            Paint spritePaint,
            Matrix m,
            float cx,
            float cy,
            float targetRadius,
            float scaleX,
            float angleDeg,
            int alpha) {
        if (!isValid() || alpha <= 0 || targetRadius <= 0f) return;
        float s = targetRadius / refRadius;
        m.reset();
        m.postTranslate(-halfW, -halfH);
        m.postScale(s * scaleX, s);
        if (angleDeg != 0f) {
            m.postRotate(angleDeg);
        }
        m.postTranslate(cx, cy);
        spritePaint.setAlpha(alpha);
        canvas.drawBitmap(bitmap, m, spritePaint);
    }

    public void drawAt(Canvas canvas, Paint spritePaint, float left, float top, int alpha) {
        if (!isValid() || alpha <= 0) return;
        spritePaint.setAlpha(alpha);
        canvas.drawBitmap(bitmap, left, top, spritePaint);
    }
}
