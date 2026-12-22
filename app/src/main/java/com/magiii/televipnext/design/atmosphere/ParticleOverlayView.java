package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Shared, lightweight, touch-passthrough 2-layer parallax ambient particle overlay supporting all
 * 16 cultural, holiday, and aesthetic {@link ParticleShape} motifs (Lotus petals, Tết Hoa Mai/Đào,
 * Bánh Chưng &amp; Lì Xì, Crystal snowflakes, Star lanterns, Islamic Rub el Hizb stars, Diwali diya
 * flames, Egyptian pyramids, Aurora motes, Gothic rose petals, Retro diamonds, Baroque filigree,
 * and Botanical leaves).
 * <p>
 * Zero per-frame object allocations, automatic pause when detached or window-hidden, and full
 * adherence to {@link AtmosphereEngine#isReducedMotion(Context)}.
 */
public final class ParticleOverlayView extends View {

    private static final int MAX_PARTICLES = 56;

    private final float density;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path sharedPath = new Path();
    private final RectF sharedRect = new RectF();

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
    private final boolean[] variantBloom = new boolean[MAX_PARTICLES];

    private AtmospherePack pack = AtmospherePacks.NONE;
    private final int[] fallbackPalette = new int[1];
    private boolean light = false;
    private float densityScale = 1.0f;
    private int requestedCount = 0;
    private int activeCount = 0;
    private boolean initialized = false;
    private boolean attached = false;
    private boolean windowVisible = true;
    private long lastFrameMs = 0L;
    private long startUptimeMs = -1L;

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
        accentPaint.setStyle(Paint.Style.FILL);
    }

    public void configure(AtmospherePack pack, boolean light, float effectiveDensity) {
        AtmospherePack nextPack = pack != null ? pack : AtmospherePacks.NONE;
        float nextScale = Math.max(0f, Math.min(1.5f, effectiveDensity));
        int target = (!nextPack.hasParticles() || nextScale <= 0.02f)
                ? 0
                : Math.max(12, Math.min(MAX_PARTICLES, Math.round(14f + 36f * nextScale)));
        boolean sameConfig = nextPack.id.equals(this.pack.id)
                && this.light == light
                && this.requestedCount == target;
        this.pack = nextPack;
        this.light = light;
        this.densityScale = nextScale;
        if (sameConfig && (initialized || target == 0)) {
            setVisibility(target > 0 ? VISIBLE : GONE);
            return;
        }
        this.requestedCount = target;
        this.activeCount = target;
        this.initialized = false;
        this.lastFrameMs = 0L;
        if (getWidth() > 0 && getHeight() > 0 && requestedCount > 0) {
            seedParticles(getWidth(), getHeight());
        }
        setVisibility(requestedCount > 0 ? VISIBLE : GONE);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0 || requestedCount <= 0) return;
        if (!initialized || oldw <= 0 || oldh <= 0) {
            seedParticles(w, h);
            return;
        }
        float sx = w / (float) oldw;
        float sy = h / (float) oldh;
        for (int i = 0; i < activeCount; i++) {
            px[i] = Math.max(0f, Math.min(w, px[i] * sx));
            py[i] = Math.max(0f, Math.min(h, py[i] * sy));
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        lastFrameMs = 0L;
        if (startUptimeMs < 0L) {
            startUptimeMs = SystemClock.uptimeMillis();
        }
        if (requestedCount > 0 && getVisibility() == VISIBLE) {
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
        if (attached && windowVisible && getVisibility() == VISIBLE && requestedCount > 0) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && attached && windowVisible && isShown() && requestedCount > 0) {
            lastFrameMs = 0L;
            postInvalidateOnAnimation();
        }
    }

    private void seedParticles(int w, int h) {
        Random rnd = new Random(0x54565032L ^ pack.id.hashCode());
        boolean compact = h < density * 180f;
        int count = compact ? Math.min(requestedCount, 20) : requestedCount;
        activeCount = count;

        // ~52% crisp foreground detailed cultural glyphs + ~48% soft far bokeh for true depth
        for (int i = 0; i < count; i++) {
            boolean near = (i % 2 == 0)
                    || (pack.particleShape == ParticleShape.STAR_LANTERN)
                    || (pack.particleShape == ParticleShape.FIREWORK_SPARK)
                    || (pack.particleShape == ParticleShape.ISLAMIC_STAR)
                    || (pack.particleShape == ParticleShape.DIYA_FLAME)
                    || (pack.particleShape == ParticleShape.AURORA_MOTE)
                    || (pack.particleShape == ParticleShape.RETRO_DIAMOND)
                    || (pack.particleShape == ParticleShape.GOLD_FILIGREE);
            detailed[i] = near;
            variantBloom[i] = near && (i % 6 == 0);
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;

            if (near) {
                float baseR = (pack.particleShape == ParticleShape.SNOWFLAKE)
                        ? (4.0f + rnd.nextFloat() * 3.0f)
                        : (4.4f + rnd.nextFloat() * 3.2f);
                radius[i] = baseR * density;
                float baseSpeed = (pack.particleShape == ParticleShape.FIREWORK_SPARK)
                        ? (15f + rnd.nextFloat() * 14f)
                        : (18f + rnd.nextFloat() * 15f);
                speedY[i] = baseSpeed * density;
                swayAmp[i] = (9f + rnd.nextFloat() * 12f) * density;
                swayFreq[i] = 0.65f + rnd.nextFloat() * 0.75f;
                rotSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (14f + rnd.nextFloat() * 24f);
                if (pack.particleShape == ParticleShape.SNOWFLAKE) {
                    baseAlpha[i] = light ? (135 + rnd.nextInt(65)) : (120 + rnd.nextInt(80));
                } else {
                    baseAlpha[i] = light ? (145 + rnd.nextInt(65)) : (155 + rnd.nextInt(70));
                }
            } else {
                radius[i] = (1.6f + rnd.nextFloat() * 1.9f) * density;
                speedY[i] = (10f + rnd.nextFloat() * 11f) * density;
                swayAmp[i] = (4.5f + rnd.nextFloat() * 6.5f) * density;
                swayFreq[i] = 0.45f + rnd.nextFloat() * 0.55f;
                rotSpeed[i] = 0f;
                baseAlpha[i] = light ? (78 + rnd.nextInt(52)) : (65 + rnd.nextInt(58));
            }
            phase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            angle[i] = rnd.nextFloat() * 360f;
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
        if (startUptimeMs < 0L || now < startUptimeMs) {
            startUptimeMs = now;
        }
        float dt = 0f;
        if (animate) {
            if (lastFrameMs > 0L) {
                dt = Math.min(0.05f, Math.max(0f, (now - lastFrameMs) / 1000f));
            }
            lastFrameMs = now;
        }

        int[] palette = light ? pack.particleColorsLight : pack.particleColorsDark;
        if (palette == null || palette.length == 0) {
            fallbackPalette[0] = light ? pack.accentLight : pack.accentDark;
            palette = fallbackPalette;
        }

        float tSec = (now - startUptimeMs) * 0.001f;
        ParticleShape shape = pack.particleShape;
        float margin = 16f * density;

        // Pass 1: Far soft bokeh depth layer (drawn behind foreground glyphs)
        for (int i = 0; i < activeCount; i++) {
            if (detailed[i]) continue;
            if (animate && dt > 0f) {
                py[i] += speedY[i] * dt;
                if (py[i] > h + margin) {
                    py[i] = -margin;
                    px[i] = ((px[i] + w * 0.37f) % Math.max(1f, w));
                }
            }
            float drawX = px[i] + (float) Math.sin(tSec * swayFreq[i] + phase[i]) * swayAmp[i];
            if (drawX < -margin) drawX += w + margin * 2f;
            else if (drawX > w + margin) drawX -= w + margin * 2f;

            int c = palette[colorIdx[i] % palette.length];
            float r = radius[i];
            fillPaint.setColor(ContrastGuard.withAlpha(c, Math.round(baseAlpha[i] * 0.36f)));
            canvas.drawCircle(drawX, py[i], r * 1.65f, fillPaint);
            fillPaint.setColor(ContrastGuard.withAlpha(c, baseAlpha[i]));
            canvas.drawCircle(drawX, py[i], r * 0.85f, fillPaint);
        }

        // Pass 2: Near crisp detailed cultural glyphs
        for (int i = 0; i < activeCount; i++) {
            if (!detailed[i]) continue;
            if (animate && dt > 0f) {
                py[i] += speedY[i] * dt;
                angle[i] = (angle[i] + rotSpeed[i] * dt) % 360f;
                if (py[i] > h + margin) {
                    py[i] = -margin;
                    px[i] = ((px[i] + w * 0.29f) % Math.max(1f, w));
                }
            }
            float drawX = px[i] + (float) Math.sin(tSec * swayFreq[i] + phase[i]) * swayAmp[i];
            if (drawX < -margin) drawX += w + margin * 2f;
            else if (drawX > w + margin) drawX -= w + margin * 2f;

            int c = palette[colorIdx[i] % palette.length];
            int alpha = baseAlpha[i];
            if (shape == ParticleShape.FIREWORK_SPARK
                    || shape == ParticleShape.STAR_LANTERN
                    || shape == ParticleShape.DIYA_FLAME
                    || shape == ParticleShape.ISLAMIC_STAR
                    || shape == ParticleShape.AURORA_MOTE
                    || shape == ParticleShape.RETRO_DIAMOND
                    || shape == ParticleShape.GOLD_FILIGREE) {
                float twinkle = 0.62f + 0.38f * (float) Math.sin(tSec * 2.8f + phase[i]);
                alpha = Math.round(alpha * twinkle);
            }
            drawParticleGlyph(canvas, shape, drawX, py[i], radius[i], angle[i], c, alpha, variantBloom[i], colorIdx[i]);
        }

        if (animate && isShown()) {
            postInvalidateOnAnimation();
        }
    }

    private void drawParticleGlyph(
            Canvas canvas,
            ParticleShape shape,
            float cx,
            float cy,
            float r,
            float deg,
            int baseColor,
            int alpha,
            boolean isBloomVariant,
            int colorSlot) {
        int col = ContrastGuard.withAlpha(baseColor, alpha);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);

        switch (shape) {
            case LOTUS_PETAL:
                if (isBloomVariant) {
                    drawMiniBlossom(canvas, r * 0.92f, col, ContrastGuard.withAlpha(0xFFFDE047, Math.min(245, alpha + 30)));
                } else {
                    // Sculpted teardrop lotus petal with inner luminous sheen
                    fillPaint.setColor(col);
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 1.32f);
                    sharedPath.cubicTo(r * 0.96f, -r * 0.36f, r * 0.78f, r * 0.78f, 0f, r * 1.12f);
                    sharedPath.cubicTo(-r * 0.78f, r * 0.78f, -r * 0.96f, -r * 0.36f, 0f, -r * 1.32f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, fillPaint);

                    accentPaint.setColor(ContrastGuard.withAlpha(0xFFFFF1F2, Math.round(alpha * 0.42f)));
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 0.82f);
                    sharedPath.cubicTo(r * 0.36f, -r * 0.18f, r * 0.28f, r * 0.48f, 0f, r * 0.72f);
                    sharedPath.cubicTo(-r * 0.28f, r * 0.48f, -r * 0.36f, -r * 0.18f, 0f, -r * 0.82f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, accentPaint);
                }
                break;

            case TET_FESTIVE: {
                int kind = colorSlot & 3;
                if (kind == 0) {
                    drawMiniBlossom(canvas, r * 0.96f, ContrastGuard.withAlpha(0xFFFACC15, alpha), ContrastGuard.withAlpha(0xFFD62828, Math.min(245, alpha + 25)));
                } else if (kind == 1) {
                    drawMiniBlossom(canvas, r * 0.92f, ContrastGuard.withAlpha(0xFFF472B6, alpha), ContrastGuard.withAlpha(0xFFBE185D, Math.min(245, alpha + 25)));
                } else if (kind == 2) {
                    // Miniature square Bánh Chưng wrapped in lá dong/lá tẻ with bamboo lạt cross-ties
                    float sz = r * 0.88f;
                    sharedRect.set(-sz, -sz, sz, sz);
                    fillPaint.setColor(ContrastGuard.withAlpha(0xFF15803D, alpha));
                    canvas.drawRoundRect(sharedRect, r * 0.22f, r * 0.22f, fillPaint);
                    strokePaint.setColor(ContrastGuard.withAlpha(0xFFFEF08A, Math.min(245, alpha + 30)));
                    strokePaint.setStrokeWidth(Math.max(0.8f, r * 0.16f));
                    canvas.drawLine(-sz * 0.34f, -sz, -sz * 0.34f, sz, strokePaint);
                    canvas.drawLine(sz * 0.34f, -sz, sz * 0.34f, sz, strokePaint);
                    canvas.drawLine(-sz, -sz * 0.34f, sz, -sz * 0.34f, strokePaint);
                    canvas.drawLine(-sz, sz * 0.34f, sz, sz * 0.34f, strokePaint);
                } else {
                    // Crimson phong bao lì xì with gold seal
                    sharedRect.set(-r * 0.68f, -r * 0.92f, r * 0.68f, r * 0.92f);
                    fillPaint.setColor(ContrastGuard.withAlpha(0xFFD62828, alpha));
                    canvas.drawRoundRect(sharedRect, r * 0.18f, r * 0.18f, fillPaint);
                    strokePaint.setColor(ContrastGuard.withAlpha(0xFFFACC15, Math.min(245, alpha + 25)));
                    strokePaint.setStrokeWidth(Math.max(0.8f, r * 0.15f));
                    canvas.drawRoundRect(sharedRect, r * 0.18f, r * 0.18f, strokePaint);
                    accentPaint.setColor(ContrastGuard.withAlpha(0xFFFDE047, Math.min(245, alpha + 30)));
                    canvas.drawCircle(0f, -r * 0.12f, r * 0.24f, accentPaint);
                }
                break;
            }

            case ISLAMIC_STAR: {
                // Rub el Hizb 8-pointed sacred geometry star (double rotated squares)
                float sr = r * 0.78f;
                sharedRect.set(-sr, -sr, sr, sr);
                accentPaint.setColor(ContrastGuard.withAlpha(baseColor, Math.round(alpha * 0.24f)));
                canvas.drawCircle(0f, 0f, r * 1.45f, accentPaint);
                strokePaint.setColor(col);
                strokePaint.setStrokeWidth(Math.max(0.95f, r * 0.20f));
                canvas.drawRect(sharedRect, strokePaint);
                canvas.rotate(45f);
                canvas.drawRect(sharedRect, strokePaint);
                accentPaint.setColor(ContrastGuard.withAlpha(0xFFFEF08A, Math.min(245, alpha + 25)));
                canvas.drawCircle(0f, 0f, r * 0.26f, accentPaint);
                break;
            }

            case DIYA_FLAME:
                accentPaint.setColor(ContrastGuard.withAlpha(0xFFF59E0B, Math.round(alpha * 0.28f)));
                canvas.drawCircle(0f, 0f, r * 1.5f, accentPaint);
                fillPaint.setColor(col);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 1.32f);
                sharedPath.cubicTo(r * 0.85f, -r * 0.20f, r * 0.72f, r * 0.86f, 0f, r * 1.02f);
                sharedPath.cubicTo(-r * 0.72f, r * 0.86f, -r * 0.85f, -r * 0.20f, 0f, -r * 1.32f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                accentPaint.setColor(ContrastGuard.withAlpha(0xFFFEF08A, Math.min(245, alpha + 35)));
                canvas.drawCircle(0f, r * 0.22f, r * 0.34f, accentPaint);
                break;

            case SAND_SCARAB:
                if (isBloomVariant) {
                    fillPaint.setColor(col);
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 1.08f);
                    sharedPath.lineTo(r * 1.05f, r * 0.82f);
                    sharedPath.lineTo(-r * 1.05f, r * 0.82f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, fillPaint);
                    strokePaint.setColor(ContrastGuard.withAlpha(0xFF1D4ED8, Math.round(alpha * 0.65f)));
                    strokePaint.setStrokeWidth(Math.max(0.8f, r * 0.14f));
                    canvas.drawPath(sharedPath, strokePaint);
                } else {
                    fillPaint.setColor(col);
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 1.15f);
                    sharedPath.lineTo(r * 0.78f, 0f);
                    sharedPath.lineTo(0f, r * 1.15f);
                    sharedPath.lineTo(-r * 0.78f, 0f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, fillPaint);
                }
                break;

            case AURORA_MOTE:
                accentPaint.setColor(ContrastGuard.withAlpha(baseColor, Math.round(alpha * 0.26f)));
                canvas.drawCircle(0f, 0f, r * 1.65f, accentPaint);
                fillPaint.setColor(col);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 1.25f);
                sharedPath.quadTo(r * 0.18f, -r * 0.18f, r * 1.25f, 0f);
                sharedPath.quadTo(r * 0.18f, r * 0.18f, 0f, r * 1.25f);
                sharedPath.quadTo(-r * 0.18f, r * 0.18f, -r * 1.25f, 0f);
                sharedPath.quadTo(-r * 0.18f, -r * 0.18f, 0f, -r * 1.25f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                break;

            case GOTHIC_ROSE_PETAL:
                if (isBloomVariant) {
                    // Silver dust diamond glint alongside velvet rose petals
                    strokePaint.setColor(ContrastGuard.withAlpha(0xFFCBD5E1, alpha));
                    strokePaint.setStrokeWidth(Math.max(0.85f, r * 0.17f));
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 1.05f);
                    sharedPath.lineTo(r * 0.72f, 0f);
                    sharedPath.lineTo(0f, r * 1.05f);
                    sharedPath.lineTo(-r * 0.72f, 0f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, strokePaint);
                } else {
                    fillPaint.setColor(col);
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 1.22f);
                    sharedPath.cubicTo(r * 1.0f, -r * 0.45f, r * 0.85f, r * 0.72f, 0f, r * 1.12f);
                    sharedPath.cubicTo(-r * 0.85f, r * 0.72f, -r * 1.0f, -r * 0.45f, 0f, -r * 1.22f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, fillPaint);
                    accentPaint.setColor(ContrastGuard.withAlpha(0xFFFDA4AF, Math.round(alpha * 0.34f)));
                    canvas.drawCircle(-r * 0.18f, -r * 0.18f, r * 0.28f, accentPaint);
                }
                break;

            case RETRO_DIAMOND:
                accentPaint.setColor(ContrastGuard.withAlpha(baseColor, Math.round(alpha * 0.22f)));
                canvas.drawCircle(0f, 0f, r * 1.45f, accentPaint);
                strokePaint.setColor(col);
                strokePaint.setStrokeWidth(Math.max(1.0f, r * 0.22f));
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 1.12f);
                sharedPath.lineTo(r * 0.92f, 0f);
                sharedPath.lineTo(0f, r * 1.12f);
                sharedPath.lineTo(-r * 0.92f, 0f);
                sharedPath.close();
                canvas.drawPath(sharedPath, strokePaint);
                break;

            case GOLD_FILIGREE:
                accentPaint.setColor(ContrastGuard.withAlpha(baseColor, Math.round(alpha * 0.22f)));
                canvas.drawCircle(0f, 0f, r * 1.4f, accentPaint);
                fillPaint.setColor(col);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 1.22f);
                sharedPath.quadTo(r * 0.28f, -r * 0.28f, r * 1.10f, 0f);
                sharedPath.quadTo(r * 0.28f, r * 0.28f, 0f, r * 1.22f);
                sharedPath.quadTo(-r * 0.28f, r * 0.28f, -r * 1.10f, 0f);
                sharedPath.quadTo(-r * 0.28f, -r * 0.28f, 0f, -r * 1.22f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                accentPaint.setColor(ContrastGuard.withAlpha(0xFFFEF3C7, Math.min(245, alpha + 25)));
                canvas.drawCircle(0f, 0f, r * 0.26f, accentPaint);
                break;

            case BOTANICAL_LEAF:
                if (isBloomVariant) {
                    drawMiniBlossom(canvas, r * 0.85f, ContrastGuard.withAlpha(0xFFFFFBEB, alpha), ContrastGuard.withAlpha(0xFFD97706, Math.min(245, alpha + 20)));
                } else {
                    fillPaint.setColor(col);
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 1.32f);
                    sharedPath.quadTo(r * 0.86f, -r * 0.15f, 0f, r * 1.18f);
                    sharedPath.quadTo(-r * 0.86f, -r * 0.15f, 0f, -r * 1.32f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, fillPaint);
                    strokePaint.setColor(ContrastGuard.withAlpha(0xFF3F6212, Math.round(alpha * 0.55f)));
                    strokePaint.setStrokeWidth(Math.max(0.8f, r * 0.13f));
                    canvas.drawLine(0f, -r * 0.92f, 0f, r * 1.1f, strokePaint);
                }
                break;

            case SAKURA_PETAL:
                if (isBloomVariant) {
                    drawMiniBlossom(canvas, r * 0.95f, col, ContrastGuard.withAlpha(0xFFDB2777, Math.min(245, alpha + 20)));
                } else {
                    fillPaint.setColor(col);
                    sharedPath.reset();
                    sharedPath.moveTo(0f, -r * 0.82f);
                    sharedPath.lineTo(r * 0.32f, -r * 1.26f);
                    sharedPath.cubicTo(r * 1.02f, -r * 0.48f, r * 0.86f, r * 0.72f, 0f, r * 1.12f);
                    sharedPath.cubicTo(-r * 0.86f, r * 0.72f, -r * 1.02f, -r * 0.48f, -r * 0.32f, -r * 1.26f);
                    sharedPath.close();
                    canvas.drawPath(sharedPath, fillPaint);

                    accentPaint.setColor(ContrastGuard.withAlpha(Color.WHITE, Math.round(alpha * 0.36f)));
                    canvas.drawCircle(0f, r * 0.12f, r * 0.26f, accentPaint);
                }
                break;

            case SNOWFLAKE:
                // Authentic 6-pointed symmetrical crystal snowflake with 12 angled V-branches
                strokePaint.setColor(col);
                strokePaint.setStrokeWidth(Math.max(1f, Math.min(1.5f * density, r * 0.19f)));
                drawCrystalSnowflake(canvas, 0f, 0f, r, strokePaint);
                break;

            case STAR_LANTERN:
                // Warm radial halo + crisp 5-point Đèn Ông Sao star lantern
                accentPaint.setColor(ContrastGuard.withAlpha(baseColor, Math.round(alpha * 0.26f)));
                canvas.drawCircle(0f, 0f, r * 1.55f, accentPaint);

                fillPaint.setColor(col);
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

                accentPaint.setColor(ContrastGuard.withAlpha(0xFFFFFBEB, Math.round(alpha * 0.65f)));
                canvas.drawCircle(0f, 0f, r * 0.28f, accentPaint);
                break;

            case MAPLE_LEAF:
                fillPaint.setColor(col);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 1.32f);
                sharedPath.lineTo(r * 0.34f, -r * 0.48f);
                sharedPath.lineTo(r * 1.18f, -r * 0.36f);
                sharedPath.lineTo(r * 0.56f, r * 0.20f);
                sharedPath.lineTo(r * 0.84f, r * 0.86f);
                sharedPath.lineTo(0f, r * 0.46f);
                sharedPath.lineTo(-r * 0.84f, r * 0.86f);
                sharedPath.lineTo(-r * 0.56f, r * 0.20f);
                sharedPath.lineTo(-r * 1.18f, -r * 0.36f);
                sharedPath.lineTo(-r * 0.34f, -r * 0.48f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);

                // Delicate stem & center vein
                strokePaint.setColor(ContrastGuard.withAlpha(0xFF7C2D12, Math.round(alpha * 0.55f)));
                strokePaint.setStrokeWidth(Math.max(0.8f, r * 0.14f));
                canvas.drawLine(0f, -r * 0.55f, 0f, r * 1.05f, strokePaint);
                break;

            case BAT_SPARK:
                fillPaint.setColor(col);
                sharedPath.reset();
                sharedPath.moveTo(0f, -r * 0.35f);
                sharedPath.quadTo(r * 0.68f, -r * 1.08f, r * 1.38f, -r * 0.08f);
                sharedPath.quadTo(r * 0.65f, r * 0.36f, 0f, r * 0.56f);
                sharedPath.quadTo(-r * 0.65f, r * 0.36f, -r * 1.38f, -r * 0.08f);
                sharedPath.quadTo(-r * 0.68f, -r * 1.08f, 0f, -r * 0.35f);
                sharedPath.close();
                canvas.drawPath(sharedPath, fillPaint);
                break;

            case FIREWORK_SPARK:
                // Soft burst glow + 8 shimmering rays + bright core
                accentPaint.setColor(ContrastGuard.withAlpha(baseColor, Math.round(alpha * 0.24f)));
                canvas.drawCircle(0f, 0f, r * 1.45f, accentPaint);

                strokePaint.setColor(col);
                strokePaint.setStrokeWidth(Math.max(1f, r * 0.22f));
                canvas.drawLine(-r * 1.15f, 0f, r * 1.15f, 0f, strokePaint);
                canvas.drawLine(0f, -r * 1.15f, 0f, r * 1.15f, strokePaint);
                float d = r * 0.76f;
                canvas.drawLine(-d, -d, d, d, strokePaint);
                canvas.drawLine(-d, d, d, -d, strokePaint);

                accentPaint.setColor(ContrastGuard.withAlpha(Color.WHITE, Math.min(245, alpha + 30)));
                canvas.drawCircle(0f, 0f, r * 0.24f, accentPaint);
                break;

            default:
                fillPaint.setColor(col);
                canvas.drawCircle(0f, 0f, r, fillPaint);
                break;
        }
        canvas.restore();
    }

    private void drawMiniBlossom(Canvas canvas, float r, int petalColor, int centerColor) {
        fillPaint.setColor(petalColor);
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(i * 72.0 - 90.0);
            float bx = (float) (Math.cos(a) * r * 0.56f);
            float by = (float) (Math.sin(a) * r * 0.56f);
            canvas.drawCircle(bx, by, r * 0.44f, fillPaint);
        }
        accentPaint.setColor(centerColor);
        canvas.drawCircle(0f, 0f, r * 0.28f, accentPaint);
    }

    private static void drawCrystalSnowflake(Canvas c, float cx, float cy, float radius, Paint strokePaint) {
        float branchLen = radius * 0.38f;
        float branchPos = radius * 0.56f;
        for (int i = 0; i < 6; i++) {
            double rad = Math.toRadians(i * 60.0 - 90.0);
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            c.drawLine(cx, cy, cx + cos * radius, cy + sin * radius, strokePaint);

            float bx = cx + cos * branchPos;
            float by = cy + sin * branchPos;
            double radL = rad - Math.toRadians(42.0);
            double radR = rad + Math.toRadians(42.0);
            c.drawLine(bx, by,
                    bx + (float) Math.cos(radL) * branchLen,
                    by + (float) Math.sin(radL) * branchLen,
                    strokePaint);
            c.drawLine(bx, by,
                    bx + (float) Math.cos(radR) * branchLen,
                    by + (float) Math.sin(radR) * branchLen,
                    strokePaint);
        }
    }
}
