package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Shared, lightweight, touch-passthrough ambient particle overlay supporting all cultural and
 * seasonal {@link ParticleShape} motifs (Lotus petals, Tết blossoms, Crystal snowflakes, Star
 * lanterns, Sakura petals, Maple leaves, Halloween bats/sparks, Firework sparks, Bokeh dots).
 * <p>
 * Zero per-frame object allocations, automatic pause when detached or window-hidden, and full
 * adherence to {@link AtmosphereEngine#isReducedMotion(Context)}.
 */
public final class ParticleOverlayView extends View {

    private static final int MAX_PARTICLES = 40;

    private final float density;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path sharedPath = new Path();

    private final float[] px = new float[MAX_PARTICLES];
    private final float[] py = new float[MAX_PARTICLES];
    private final float[] radius = new float[MAX_PARTICLES];
    private final float[] speedY = new float[MAX_PARTICLES];
    private final float[] swayAmp = new float[MAX_PARTICLES];
    private final float[] swayFreq = new float[MAX_PARTICLES];
    private final float[] phase = new float[MAX_PARTICLES];
    private final float[] angle = new float[MAX_PARTICLES];
    private final float[] rotSpeed = new float[MAX_PARTICLES];
    private final int[] baseAlpha = new int[MAX_PARTICLES];
    private final int[] colorIdx = new int[MAX_PARTICLES];
    private final boolean[] detailed = new boolean[MAX_PARTICLES];

    private AtmospherePack pack = AtmospherePacks.NONE;
    private boolean light = false;
    private float densityScale = 1.0f;
    private int activeCount = 0;
    private boolean initialized = false;
    private boolean attached = false;
    private boolean windowVisible = true;
    private long lastFrameMs = 0L;

    public ParticleOverlayView(Context context) {
        super(context);
        this.density = context.getResources().getDisplayMetrics().density;
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void configure(AtmospherePack pack, boolean light, float effectiveDensity) {
        this.pack = pack != null ? pack : AtmospherePacks.NONE;
        this.light = light;
        this.densityScale = Math.max(0f, Math.min(1.5f, effectiveDensity));
        int target = (!this.pack.hasParticles() || this.densityScale <= 0.02f)
                ? 0
                : Math.max(6, Math.min(MAX_PARTICLES, Math.round(28f * this.densityScale)));
        this.activeCount = target;
        this.initialized = false;
        this.lastFrameMs = 0L;
        if (getWidth() > 0 && getHeight() > 0 && activeCount > 0) {
            seedParticles(getWidth(), getHeight());
        }
        setVisibility(activeCount > 0 ? VISIBLE : GONE);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0 && activeCount > 0) {
            seedParticles(w, h);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        lastFrameMs = 0L;
        if (activeCount > 0) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        windowVisible = (visibility == VISIBLE);
        lastFrameMs = 0L;
        if (attached && windowVisible && activeCount > 0) {
            postInvalidateOnAnimation();
        }
    }

    private void seedParticles(int w, int h) {
        Random rnd = new Random(0x54565032L ^ pack.id.hashCode());
        boolean compact = h < density * 180f;
        int count = compact ? Math.min(activeCount, 14) : activeCount;
        activeCount = count;

        for (int i = 0; i < count; i++) {
            boolean near = (i % 3 == 0);
            detailed[i] = near;
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            radius[i] = (near ? (3.8f + rnd.nextFloat() * 3.4f) : (1.8f + rnd.nextFloat() * 2.2f)) * density;
            float baseSpeed = (pack.particleShape == ParticleShape.FIREWORK_SPARK)
                    ? (14f + rnd.nextFloat() * 16f)
                    : (near ? (16f + rnd.nextFloat() * 14f) : (9f + rnd.nextFloat() * 9f));
            speedY[i] = baseSpeed * density;
            swayAmp[i] = (near ? (8f + rnd.nextFloat() * 12f) : (4f + rnd.nextFloat() * 7f)) * density;
            swayFreq[i] = 0.65f + rnd.nextFloat() * 0.9f;
            phase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            angle[i] = rnd.nextFloat() * 360f;
            rotSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (16f + rnd.nextFloat() * 28f);
            baseAlpha[i] = near
                    ? (light ? (125 + rnd.nextInt(60)) : (150 + rnd.nextInt(70)))
                    : (light ? (75 + rnd.nextInt(50)) : (85 + rnd.nextInt(60)));
            colorIdx[i] = i;
        }
        initialized = true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (activeCount <= 0 || pack == null || !pack.hasParticles()) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (!initialized) {
            seedParticles(w, h);
        }

        boolean animate = attached && windowVisible && !AtmosphereEngine.isReducedMotion(getContext());
        long now = SystemClock.uptimeMillis();
        float dt = 0f;
        if (animate) {
            if (lastFrameMs > 0L) {
                dt = Math.min(0.05f, Math.max(0f, (now - lastFrameMs) / 1000f));
            }
            lastFrameMs = now;
        }

        int[] palette = light ? pack.particleColorsLight : pack.particleColorsDark;
        if (palette == null || palette.length == 0) {
            palette = new int[]{light ? pack.accentLight : pack.accentDark};
        }

        float tSec = now * 0.001f;
        ParticleShape shape = pack.particleShape;
        float margin = 14f * density;

        for (int i = 0; i < activeCount; i++) {
            if (animate && dt > 0f) {
                py[i] += speedY[i] * dt;
                angle[i] = (angle[i] + rotSpeed[i] * dt) % 360f;
                if (py[i] > h + margin) {
                    py[i] = -margin;
                    px[i] = ((px[i] + w * 0.37f) % Math.max(1f, w));
                }
            }
            float drawX = px[i] + (float) Math.sin(tSec * swayFreq[i] + phase[i]) * swayAmp[i];
            float drawY = py[i];
            int c = palette[colorIdx[i] % palette.length];
            int alpha = baseAlpha[i];
            if (shape == ParticleShape.FIREWORK_SPARK || shape == ParticleShape.STAR_LANTERN) {
                float twinkle = 0.65f + 0.35f * (float) Math.sin(tSec * 2.8f + phase[i]);
                alpha = Math.round(alpha * twinkle);
            }
            int col = ContrastGuard.withAlpha(c, alpha);
            float r = radius[i];

            if (!detailed[i] && shape != ParticleShape.STAR_LANTERN && shape != ParticleShape.FIREWORK_SPARK) {
                fillPaint.setColor(col);
                canvas.drawCircle(drawX, drawY, r * 0.72f, fillPaint);
                continue;
            }

            drawParticleGlyph(canvas, shape, drawX, drawY, r, angle[i], col);
        }

        if (animate) {
            postInvalidateOnAnimation();
        }
    }

    private void drawParticleGlyph(
            Canvas canvas, ParticleShape shape, float cx, float cy, float r, float deg, int color) {
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);

        switch (shape) {
            case LOTUS_PETAL:
            case BLOSSOM_PETAL:
                fillPaint.setColor(color);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 1.25f);
                sharedPath.cubicTo(r * 0.95f, -r * 0.35f, r * 0.80f, r * 0.75f, 0f, r * 1.15f);
                sharedPath.cubicTo(-r * 0.80f, r * 0.75f, -r * 0.95f, -r * 0.35f, 0f, -r * 1.25f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                break;

            case SAKURA_PETAL:
                fillPaint.setColor(color);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 0.9f);
                sharedPath.lineTo(r * 0.28f, -r * 1.25f);
                sharedPath.cubicTo(r * 1.0f, -r * 0.5f, r * 0.85f, r * 0.7f, 0f, r * 1.1f);
                sharedPath.cubicTo(-r * 0.85f, r * 0.7f, -r * 1.0f, -r * 0.5f, -r * 0.28f, -r * 1.25f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                break;

            case SNOWFLAKE:
                strokePaint.setColor(color);
                strokePaint.setStrokeWidth(Math.max(1f, r * 0.20f));
                for (int k = 0; k < 3; k++) {
                    float a = (float) Math.toRadians(k * 60.0);
                    float dx = (float) Math.cos(a) * r;
                    float dy = (float) Math.sin(a) * r;
                    canvas.drawLine(-dx, -dy, dx, dy, strokePaint);
                }
                break;

            case STAR_LANTERN:
                fillPaint.setColor(color);
                sharedPath.reset();
                for (int k = 0; k < 10; k++) {
                    double a = Math.toRadians(k * 36.0 - 90.0);
                    float rad = (k % 2 == 0) ? r * 1.15f : r * 0.46f;
                    float sx = (float) (Math.cos(a) * rad);
                    float sy = (float) (Math.sin(a) * rad);
                    if (k == 0) sharedPath.moveTo(sx, sy);
                    else sharedPath.lineTo(sx, sy);
                }
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                break;

            case MAPLE_LEAF:
                fillPaint.setColor(color);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 1.3f);
                sharedPath.lineTo(r * 0.35f, -r * 0.45f);
                sharedPath.lineTo(r * 1.15f, -r * 0.35f);
                sharedPath.lineTo(r * 0.55f, r * 0.22f);
                sharedPath.lineTo(r * 0.82f, r * 0.85f);
                sharedPath.lineTo(0f, r * 0.48f);
                sharedPath.lineTo(-r * 0.82f, r * 0.85f);
                sharedPath.lineTo(-r * 0.55f, r * 0.22f);
                sharedPath.lineTo(-r * 1.15f, -r * 0.35f);
                sharedPath.lineTo(-r * 0.35f, -r * 0.45f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                break;

            case BAT_SPARK:
                fillPaint.setColor(color);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 0.35f);
                sharedPath.quadTo(r * 0.65f, -r * 1.05f, r * 1.35f, -r * 0.1f);
                sharedPath.quadTo(r * 0.65f, r * 0.35f, 0f, r * 0.55f);
                sharedPath.quadTo(-r * 0.65f, r * 0.35f, -r * 1.35f, -r * 0.1f);
                sharedPath.quadTo(-r * 0.65f, -r * 1.05f, 0f, -r * 0.35f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                break;

            case FIREWORK_SPARK:
                strokePaint.setColor(color);
                strokePaint.setStrokeWidth(Math.max(1f, r * 0.24f));
                canvas.drawLine(-r * 1.1f, 0f, r * 1.1f, 0f, strokePaint);
                canvas.drawLine(0f, -r * 1.1f, 0f, r * 1.1f, strokePaint);
                float d = r * 0.68f;
                canvas.drawLine(-d, -d, d, d, strokePaint);
                canvas.drawLine(-d, d, d, -d, strokePaint);
                break;

            case DOT_BOKEH:
            default:
                fillPaint.setColor(color);
                canvas.drawCircle(0f, 0f, r, fillPaint);
                break;
        }
        canvas.restore();
    }
}
