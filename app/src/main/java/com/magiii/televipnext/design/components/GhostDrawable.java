package com.magiii.televipnext.design.components;

import static android.view.View.LAYOUT_DIRECTION_RTL;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;

public class GhostDrawable extends Drawable {

    private final Paint paint;
    private final Path bodyPath;
    private final Path eyeLeft;
    private final Path eyeRight;
    private final Paint eyePaint;
    private final boolean outlineOnly;
    private final int intrinsicSizePx;

    public GhostDrawable() {
        this(Color.WHITE, 0xFF000000, false, -1);
    }

    public GhostDrawable(int bodyColor, int eyeColor) {
        this(bodyColor, eyeColor, false, -1);
    }

    /**
     * Creates a crisp monochrome outline ghost matching Telegram's 24dp navigation drawer icon
     * stroke weight so {@code BackupImageView}'s theme {@code PorterDuffColorFilter} tints both
     * outline and eyes natively across Day, Night, and custom themes.
     */
    public static GhostDrawable createMonochromeOutline(int sizePx) {
        return createMonochromeOutline(sizePx, Color.WHITE);
    }

    public static GhostDrawable createMonochromeOutline(int sizePx, int color) {
        return new GhostDrawable(color, color, true, sizePx);
    }

    private GhostDrawable(int bodyColor, int eyeColor, boolean outlineOnly, int intrinsicSizePx) {
        this.outlineOnly = outlineOnly;
        this.intrinsicSizePx = intrinsicSizePx;

        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (outlineOnly) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.85f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        } else {
            paint.setStyle(Paint.Style.FILL);
        }
        paint.setColor(bodyColor);

        // جسم الشبح
        bodyPath = new Path();
        bodyPath.moveTo(12f, 1.83f);
        bodyPath.cubicTo(6.94f, 1.83f, 2.84f, 5.96f, 2.84f, 11.06f);
        bodyPath.lineTo(2.84f, 20.82f);
        bodyPath.cubicTo(2.84f, 21.37f, 3.4f, 21.71f, 3.88f, 21.47f);
        bodyPath.lineTo(6.2f, 20.3f);
        bodyPath.cubicTo(7.77f, 19.51f, 9.67f, 19.97f, 10.73f, 21.38f);
        bodyPath.cubicTo(11.44f, 22.34f, 12.83f, 22.44f, 13.68f, 21.58f);
        bodyPath.lineTo(14.05f, 21.21f);
        bodyPath.cubicTo(15.37f, 19.88f, 17.43f, 19.63f, 19.05f, 20.6f);
        bodyPath.lineTo(20.35f, 21.39f);
        bodyPath.cubicTo(20.7f, 21.59f, 21.15f, 21.35f, 21.15f, 20.92f);
        bodyPath.lineTo(21.15f, 11.06f);
        bodyPath.cubicTo(21.15f, 5.96f, 17.05f, 1.83f, 12f, 1.83f);
        bodyPath.close();

        // العين اليمنى
        eyeRight = new Path();
        eyeRight.addCircle(15.5f, 11f, 1.5f, Path.Direction.CW);

        // العين اليسرى
        eyeLeft = new Path();
        eyeLeft.addCircle(8.5f, 11f, 1.5f, Path.Direction.CW);

        eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        eyePaint.setStyle(Paint.Style.FILL);
        eyePaint.setColor(eyeColor);
    }

    @Override
    public void draw(Canvas canvas) {
        android.graphics.Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        float scaleX = b.width() / 24f;
        float scaleY = b.height() / 24f;

        canvas.save();
        canvas.translate(b.left, b.top);
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            canvas.translate(b.width(), 0);
            canvas.scale(-scaleX, scaleY);
        } else {
            canvas.scale(scaleX, scaleY);
        }

        if (outlineOnly) {
            canvas.save();
            canvas.translate(12f, 12f);
            canvas.scale(0.88f, 0.88f);
            canvas.translate(-12f, -12f);
            canvas.drawPath(bodyPath, paint);
            canvas.drawPath(eyeLeft, eyePaint);
            canvas.drawPath(eyeRight, eyePaint);
            canvas.restore();
        } else {
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            if (pack.isActive() && pack.emblemHatStyle != AtmospherePack.EmblemHatStyle.NONE) {
                // Center combined ghost + cultural/holiday emblem hat (e.g. Vietnamese Nón Lá, Santa Hat)
                canvas.save();
                canvas.translate(12f, 21.6f);
                canvas.scale(0.78f, 0.78f);
                canvas.translate(-12f, -21.6f);
                canvas.drawPath(bodyPath, paint);
                canvas.drawPath(eyeLeft, eyePaint);
                canvas.drawPath(eyeRight, eyePaint);
                canvas.restore();

                AtmosphereArtwork.drawEmblemAccessory(canvas, pack.emblemHatStyle, 11.6f, 7.45f, 0.94f);
            } else {
                canvas.drawPath(bodyPath, paint);
                canvas.drawPath(eyeLeft, eyePaint);
                canvas.drawPath(eyeRight, eyePaint);
            }
        }

        canvas.restore();
    }

    @Override
    public int getIntrinsicWidth() {
        return intrinsicSizePx;
    }

    @Override
    public int getIntrinsicHeight() {
        return intrinsicSizePx;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        eyePaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setTint(int tintColor) {
        if (outlineOnly) {
            paint.setColor(tintColor);
            eyePaint.setColor(tintColor);
            invalidateSelf();
        } else {
            super.setTint(tintColor);
        }
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        eyePaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}