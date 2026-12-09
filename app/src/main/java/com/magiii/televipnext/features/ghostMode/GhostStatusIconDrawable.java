package com.magiii.televipnext.features.ghostMode;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Compact 24dp Telegram-style line-art Ghost Mode icon used in both {@code DialogsActivity}'s
 * top-bar Quick Toggle and {@code ChatActivity}'s header indicator badge.
 * Uses a clean 1.75dp rounded outline stroke matching Telegram's native ActionBar icons
 * and automatically honors ActionBar {@link ColorFilter} tinting across every theme.
 */
public final class GhostStatusIconDrawable extends Drawable {

    public static final int STATE_ACTIVE = 0;   // Crisp outline ghost (full alpha)
    public static final int STATE_PAUSED = 1;   // Dimmed outline ghost + diagonal slash
    public static final int STATE_CUSTOM = 2;   // Crisp outline ghost + accent corner dot

    private static final float STROKE_WIDTH_DP = 1.75f;

    private final int intrinsicPx;
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint slashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ghostPath = new Path();
    private final RectF domeRect = new RectF();

    private int state = STATE_ACTIVE;
    private int baseColor = Color.WHITE;
    private int externalAlpha = 255;

    public GhostStatusIconDrawable(Context ctx) {
        this(ctx, 24);
    }

    public GhostStatusIconDrawable(Context ctx, int sizeDp) {
        float density = ctx != null ? ctx.getResources().getDisplayMetrics().density : 3f;
        this.intrinsicPx = Math.max(16, Math.round(sizeDp * density));

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setStrokeWidth(STROKE_WIDTH_DP);
        strokePaint.setColor(baseColor);

        eyePaint.setStyle(Paint.Style.FILL);
        eyePaint.setColor(baseColor);

        slashPaint.setStyle(Paint.Style.STROKE);
        slashPaint.setStrokeCap(Paint.Cap.ROUND);
        slashPaint.setStrokeWidth(STROKE_WIDTH_DP);
        slashPaint.setColor(baseColor);

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(0xFF8B6BFF);
    }

    public void setState(int nextState) {
        if (this.state != nextState) {
            this.state = nextState;
            invalidateSelf();
        }
    }

    public int getGhostState() {
        return state;
    }

    public void setBaseColor(int color) {
        if (this.baseColor != color) {
            this.baseColor = color;
            strokePaint.setColor(color);
            eyePaint.setColor(color);
            slashPaint.setColor(color);
            invalidateSelf();
        }
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float size = Math.min(b.width(), b.height());
        float ox = b.left + (b.width() - size) * 0.5f;
        float oy = b.top + (b.height() - size) * 0.5f;
        float s = size / 24f;

        int effAlpha = (state == STATE_PAUSED)
                ? Math.round(externalAlpha * 0.55f)
                : externalAlpha;

        strokePaint.setColor(baseColor);
        strokePaint.setAlpha(effAlpha);
        eyePaint.setColor(baseColor);
        eyePaint.setAlpha(effAlpha);
        slashPaint.setColor(baseColor);
        slashPaint.setAlpha(Math.round(externalAlpha * 0.90f));

        canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(s, s);

        ghostPath.reset();
        ghostPath.moveTo(5.5f, 19.0f);
        ghostPath.lineTo(5.5f, 10.3f);
        domeRect.set(5.5f, 3.8f, 18.5f, 16.8f);
        ghostPath.arcTo(domeRect, 180f, 180f, false);
        ghostPath.lineTo(18.5f, 19.0f);
        ghostPath.quadTo(17.2f, 20.6f, 15.6f, 18.7f);
        ghostPath.quadTo(14.7f, 17.6f, 13.8f, 18.7f);
        ghostPath.quadTo(12.0f, 20.7f, 10.2f, 18.7f);
        ghostPath.quadTo(9.3f, 17.6f, 8.4f, 18.7f);
        ghostPath.quadTo(6.8f, 20.6f, 5.5f, 19.0f);
        ghostPath.close();

        canvas.drawPath(ghostPath, strokePaint);

        // Two crisp circular eyes matching Telegram's stroke balance
        canvas.drawCircle(9.75f, 10.6f, 1.15f, eyePaint);
        canvas.drawCircle(14.25f, 10.6f, 1.15f, eyePaint);

        if (state == STATE_PAUSED) {
            canvas.drawLine(4.1f, 4.1f, 19.9f, 19.9f, slashPaint);
        } else if (state == STATE_CUSTOM) {
            dotPaint.setAlpha(externalAlpha);
            canvas.drawCircle(19.2f, 4.9f, 2.2f, dotPaint);
        }

        canvas.restore();
    }

    @Override
    public int getIntrinsicWidth() {
        return intrinsicPx;
    }

    @Override
    public int getIntrinsicHeight() {
        return intrinsicPx;
    }

    @Override
    public void setAlpha(int alpha) {
        externalAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        strokePaint.setColorFilter(colorFilter);
        eyePaint.setColorFilter(colorFilter);
        slashPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
