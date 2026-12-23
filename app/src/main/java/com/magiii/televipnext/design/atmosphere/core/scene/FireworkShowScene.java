package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Real launching-rocket and radial chrysanthemum firework physics simulation.
 * Phase 0.00..0.26: ascending comet streaking upward toward apex.
 * Phase 0.26..0.92: radial burst with drag, gravity droop, trailing streaks, inner ring, and crackle twinkle.
 * Phase 0.92..1.00: quiet recycle before re-launching at a new coordinate.
 */
public final class FireworkShowScene implements AmbientScene {

    private static final int MAX_SHELLS = 6;
    private static final int MAX_CONFETTI = 42;
    private static final int CONFETTI_VARIANTS = 4;

    private static final int[] LIGHT_COLORS = {
            0xFF1D4ED8, // Deep Sapphire
            0xFFD97706, // Rich Amber Gold
            0xFFDB2777, // Vivid Magenta
            0xFF0D9488, // Deep Teal
            0xFF7C3AED, // Royal Violet
            0xFFDC2626  // Crimson
    };
    private static final int[] DARK_COLORS = {
            0xFFFDE047, // Warm Gold
            0xFF38BDF8, // Electric Sky
            0xFFF472B6, // Neon Rose
            0xFF34D399, // Mint Spark
            0xFFA78BFA, // Lavender
            0xFFFB923C  // Tangerine
    };

    private final float[] phase = new float[MAX_SHELLS];
    private final float[] cycleSpeed = new float[MAX_SHELLS];
    private final float[] launchX = new float[MAX_SHELLS];
    private final float[] launchY = new float[MAX_SHELLS];
    private final float[] apexX = new float[MAX_SHELLS];
    private final float[] apexY = new float[MAX_SHELLS];
    private final float[] maxRadius = new float[MAX_SHELLS];
    private final int[] rayCount = new int[MAX_SHELLS];
    private final int[] colorIdx = new int[MAX_SHELLS];
    private final int[] innerColorIdx = new int[MAX_SHELLS];
    private final float[] angleOffset = new float[MAX_SHELLS];

    private int shellCount = 0;
    private int confettiCount = 0;
    private boolean light = false;
    private Presentation presentation = Presentation.DEFAULT;
    private int headerBandTopPx = 0;
    private int headerBandHeightPx = 0;
    private final Random rnd = new Random(0x4E594657L);

    private final float[] cpx = new float[MAX_CONFETTI];
    private final float[] cpy = new float[MAX_CONFETTI];
    private final float[] cRadius = new float[MAX_CONFETTI];
    private final float[] cSpeedY = new float[MAX_CONFETTI];
    private final float[] cSwayAmp = new float[MAX_CONFETTI];
    private final float[] cSwayFreq = new float[MAX_CONFETTI];
    private final float[] cPhase = new float[MAX_CONFETTI];
    private final float[] cAngle = new float[MAX_CONFETTI];
    private final float[] cRotSpeed = new float[MAX_CONFETTI];
    private final float[] cPitch = new float[MAX_CONFETTI];
    private final float[] cPitchSpeed = new float[MAX_CONFETTI];
    private final int[] cAlpha = new int[MAX_CONFETTI];
    private final int[] cColorIdx = new int[MAX_CONFETTI];
    private final int[] cVariant = new int[MAX_CONFETTI];
    private final boolean[] cDetailed = new boolean[MAX_CONFETTI];

    private AtmosphereSprite[] confettiSprites;
    private int confettiSpriteDensityKey = -1;
    private boolean confettiSpriteLight = false;

    @Override
    public void setPresentation(Presentation presentation) {
        this.presentation = presentation != null ? presentation : Presentation.DEFAULT;
    }

    @Override
    public void setHeaderBand(int topPx, int heightPx) {
        this.headerBandTopPx = Math.max(0, topPx);
        this.headerBandHeightPx = Math.max(0, heightPx);
    }

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        this.light = light;
        this.rnd.setSeed(seed ^ 0x4E594657L);
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            shellCount = 0;
            confettiCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        if (presentation == Presentation.HEADER_STRIP) {
            int raw = Math.round(1.5f + 1.6f * Math.min(1.0f, effectiveDensity));
            shellCount = Math.max(2, Math.min(3, raw));
        } else if (presentation == Presentation.BACKGROUND_CALM) {
            int raw = Math.round(1.8f + 2.0f * Math.min(1.0f, effectiveDensity));
            shellCount = Math.max(2, Math.min(4, raw));
        } else {
            int raw = Math.round(2f + 3.6f * Math.min(1.1f, effectiveDensity));
            shellCount = Math.max(2, Math.min(compact ? 4 : MAX_SHELLS, raw));
        }
        for (int i = 0; i < shellCount; i++) {
            spawnShell(i, w, h, density, compact);
            // Stagger shells smoothly across the full launch-to-fade lifecycle
            phase[i] = (i / (float) shellCount) * 0.88f;
        }

        int cRaw = Math.round(14f + 22f * Math.min(1.1f, effectiveDensity));
        if (compact) {
            confettiCount = Math.max(10, Math.min(presentation == Presentation.HEADER_STRIP ? 14 : 18, cRaw));
        } else if (presentation == Presentation.HEADER_STRIP || presentation == Presentation.BACKGROUND_CALM) {
            confettiCount = Math.max(12, Math.min(36, cRaw));
        } else {
            confettiCount = Math.max(14, Math.min(MAX_CONFETTI, cRaw));
        }
        boolean overContent = (presentation == Presentation.HEADER_STRIP);
        for (int i = 0; i < confettiCount; i++) {
            boolean near = (i % 3 != 2);
            cDetailed[i] = near;
            cpx[i] = rnd.nextFloat() * w;
            cpy[i] = rnd.nextFloat() * h;
            cPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            cAngle[i] = rnd.nextFloat() * 360f;
            cPitch[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            cColorIdx[i] = i % LIGHT_COLORS.length;
            cVariant[i] = i % CONFETTI_VARIANTS;
            if (near) {
                cRadius[i] = (3.6f + rnd.nextFloat() * 2.1f) * density;
                cSpeedY[i] = (20f + rnd.nextFloat() * 16f) * density;
                cSwayAmp[i] = (10f + rnd.nextFloat() * 13f) * density;
                cSwayFreq[i] = 0.78f + rnd.nextFloat() * 0.85f;
                cRotSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (22f + rnd.nextFloat() * 36f);
                cPitchSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (1.6f + rnd.nextFloat() * 1.6f);
                cAlpha[i] = overContent
                        ? (light ? (130 + rnd.nextInt(55)) : (145 + rnd.nextInt(60)))
                        : (light ? (145 + rnd.nextInt(60)) : (155 + rnd.nextInt(68)));
            } else {
                cRadius[i] = (1.5f + rnd.nextFloat() * 1.4f) * density;
                cSpeedY[i] = (10f + rnd.nextFloat() * 8f) * density;
                cSwayAmp[i] = (4f + rnd.nextFloat() * 5f) * density;
                cSwayFreq[i] = 0.45f + rnd.nextFloat() * 0.40f;
                cRotSpeed[i] = 0f;
                cPitchSpeed[i] = 0f;
                cAlpha[i] = light ? (60 + rnd.nextInt(40)) : (55 + rnd.nextInt(45));
            }
        }
    }

    private float resolveHeaderBandTop(int h) {
        return (headerBandHeightPx > 0) ? Math.min(headerBandTopPx, Math.max(0, h - 1)) : 0f;
    }

    private float resolveHeaderBandHeight(int h, float bandTop) {
        return (headerBandHeightPx > 0) ? Math.min(headerBandHeightPx, Math.max(1f, h - bandTop)) : h;
    }

    private void spawnShell(int i, int w, int h, float density, boolean compact) {
        if (presentation == Presentation.HEADER_STRIP) {
            float bandTop = resolveHeaderBandTop(h);
            float bandH = resolveHeaderBandHeight(h, bandTop);
            float maxR = Math.min(bandH * 0.28f, w * 0.075f);
            float minR = Math.min(bandH * 0.22f, 11f * density);
            float r = Math.max(4f, Math.max(minR, maxR * (0.76f + rnd.nextFloat() * 0.24f)));
            r = Math.min(r, Math.max(4f, bandH * 0.28f));
            maxRadius[i] = r;

            float padX = Math.max(r * 1.4f, w * 0.10f);
            float ax = padX + rnd.nextFloat() * Math.max(1f, w - padX * 2f);
            float minApexY = bandTop + Math.max(bandH * 0.26f, r * 1.15f);
            float maxApexY = Math.max(minApexY + 1f, bandTop + Math.min(bandH * 0.56f, bandH - r * 1.40f));
            float ay = minApexY + rnd.nextFloat() * Math.max(1f, maxApexY - minApexY);

            apexX[i] = ax;
            apexY[i] = ay;
            launchX[i] = ax + (rnd.nextFloat() - 0.5f) * Math.min(w * 0.06f, bandH * 0.35f);
            launchY[i] = Math.min(bandTop + bandH * 0.96f, Math.max(ay + r * 1.1f, ay + bandH * 0.30f));
            if (launchY[i] <= ay) {
                launchY[i] = Math.min(bandTop + bandH, ay + Math.max(4f, r * 0.8f));
            }
            cycleSpeed[i] = 0.24f + rnd.nextFloat() * 0.12f;
            rayCount[i] = 10 + rnd.nextInt(3);
        } else if (presentation == Presentation.BACKGROUND_CALM) {
            float padX = w * 0.12f;
            float ax = padX + rnd.nextFloat() * Math.max(1f, w - padX * 2f);
            float minApexY = h * 0.10f;
            float maxApexY = h * 0.52f;
            float ay = minApexY + rnd.nextFloat() * Math.max(1f, maxApexY - minApexY);

            apexX[i] = ax;
            apexY[i] = ay;
            launchX[i] = ax + (rnd.nextFloat() - 0.5f) * w * 0.08f;
            launchY[i] = Math.min(h * 0.72f, ay + h * (0.14f + rnd.nextFloat() * 0.12f));
            cycleSpeed[i] = 0.20f + rnd.nextFloat() * 0.10f;

            float baseR = Math.min(w, h) * (0.11f + rnd.nextFloat() * 0.06f);
            maxRadius[i] = Math.max(20f * density, baseR);
            rayCount[i] = 12 + rnd.nextInt(4);
        } else {
            float padX = w * 0.14f;
            float ax = padX + rnd.nextFloat() * Math.max(1f, w - padX * 2f);
            float minApexY = h * (compact ? 0.22f : 0.16f);
            float maxApexY = h * (compact ? 0.56f : 0.64f);
            float ay = minApexY + rnd.nextFloat() * Math.max(1f, maxApexY - minApexY);

            apexX[i] = ax;
            apexY[i] = ay;
            launchX[i] = ax + (rnd.nextFloat() - 0.5f) * w * 0.10f;
            launchY[i] = h * (compact ? 0.96f : (0.86f + rnd.nextFloat() * 0.14f));
            cycleSpeed[i] = 0.28f + rnd.nextFloat() * 0.14f;

            float baseR = compact
                    ? Math.min(w, h) * (0.20f + rnd.nextFloat() * 0.11f)
                    : Math.min(w, h) * (0.14f + rnd.nextFloat() * 0.08f);
            maxRadius[i] = Math.max(26f * density, baseR);
            if (compact) {
                maxRadius[i] = Math.min(maxRadius[i], Math.max(12f * density, h * 0.32f));
            }
            rayCount[i] = 12 + rnd.nextInt(5); // 12..16 rays
        }
        colorIdx[i] = rnd.nextInt(LIGHT_COLORS.length);
        innerColorIdx[i] = (colorIdx[i] + 1 + rnd.nextInt(LIGHT_COLORS.length - 1)) % LIGHT_COLORS.length;
        angleOffset[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        phase[i] = 0f;
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        float sr = Math.min(sx, sy);
        if (presentation == Presentation.HEADER_STRIP && headerBandHeightPx > 0) {
            float bandTop = resolveHeaderBandTop(h);
            float bandH = resolveHeaderBandHeight(h, bandTop);
            float maxR = Math.max(4f, Math.min(bandH * 0.28f, w * 0.075f));
            float bandBottom = bandTop + bandH;
            for (int i = 0; i < shellCount; i++) {
                float r = Math.min(maxRadius[i], maxR);
                maxRadius[i] = r;
                launchX[i] = Math.max(0f, Math.min(w, launchX[i] * sx));
                apexX[i] = Math.max(0f, Math.min(w, apexX[i] * sx));
                float minAy = bandTop + r;
                float maxAy = Math.max(minAy, bandBottom - r * 1.35f);
                apexY[i] = Math.max(minAy, Math.min(maxAy, apexY[i]));
                launchY[i] = Math.max(apexY[i] + Math.min(r * 0.8f, Math.max(1f, bandBottom - apexY[i])),
                        Math.min(bandBottom, launchY[i]));
            }
        } else {
            for (int i = 0; i < shellCount; i++) {
                launchX[i] *= sx;
                launchY[i] *= sy;
                apexX[i] *= sx;
                apexY[i] *= sy;
                maxRadius[i] *= sr;
            }
        }
        for (int i = 0; i < confettiCount; i++) {
            cpx[i] = Math.max(0f, Math.min(w, cpx[i] * sx));
            cpy[i] = Math.max(0f, Math.min(h, cpy[i] * sy));
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (dt <= 0f) return;
        boolean compact = h < density * 180f;
        for (int i = 0; i < shellCount; i++) {
            phase[i] += cycleSpeed[i] * dt;
            if (phase[i] >= 1f) {
                spawnShell(i, w, h, density, compact);
            }
        }
        if (confettiCount > 0) {
            float margin = 16f * density;
            float gust = (float) Math.sin(tSec * 0.52f) * 11f * density;
            float wrapW = Math.max(1f, w);
            for (int i = 0; i < confettiCount; i++) {
                float depthFactor = cDetailed[i] ? 1.0f : 0.45f;
                cpy[i] += cSpeedY[i] * dt;
                cpx[i] += gust * depthFactor * dt;
                if (cDetailed[i]) {
                    cAngle[i] = (cAngle[i] + cRotSpeed[i] * dt) % 360f;
                    cPitch[i] += cPitchSpeed[i] * dt;
                }
                if (cpy[i] > h + margin) {
                    cpy[i] = -margin;
                    cpx[i] = (cpx[i] + w * 0.31f) % wrapW;
                }
                if (cpx[i] < -margin) cpx[i] += w + margin * 2f;
                else if (cpx[i] > w + margin) cpx[i] -= w + margin * 2f;
            }
        }
    }

    @Override
    public void release() {
        if (confettiSprites != null) {
            for (AtmosphereSprite sp : confettiSprites) {
                if (sp != null) sp.recycle();
            }
            confettiSprites = null;
        }
        confettiSpriteDensityKey = -1;
    }

    private void ensureConfettiSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        int[] palette = light ? LIGHT_COLORS : DARK_COLORS;
        if (confettiSprites != null && confettiSpriteDensityKey == dKey && confettiSpriteLight == light) {
            return;
        }
        release();
        AtmosphereSprite[] built = new AtmosphereSprite[CONFETTI_VARIANTS * palette.length];
        final float refR = Math.max(8f, 6.0f * density);
        for (int v = 0; v < CONFETTI_VARIANTS; v++) {
            for (int cIdx = 0; cIdx < palette.length; cIdx++) {
                final int fv = v;
                final int color = palette[cIdx];
                built[v * palette.length + cIdx] = AtmosphereSprite.render(refR, 1.65f,
                        (c, r, localCtx) -> drawConfettiGlyph(c, fv, r, color, light, localCtx));
            }
        }
        confettiSprites = built;
        confettiSpriteDensityKey = dKey;
        confettiSpriteLight = light;
    }

    private static void drawConfettiGlyph(
            Canvas c, int variant, float r, int color, boolean light, AtmosphereDrawContext localCtx) {
        int sheen = light ? 0x66FFFFFF : 0x80FFFFFF;
        if (variant == 0) {
            // Foil rectangle slip with glossy sheen band
            localCtx.fill.setColor(color);
            localCtx.rect1.set(-r * 1.12f, -r * 0.48f, r * 1.12f, r * 0.48f);
            c.drawRoundRect(localCtx.rect1, r * 0.16f, r * 0.16f, localCtx.fill);
            localCtx.fill.setColor(sheen);
            localCtx.rect1.set(-r * 0.96f, -r * 0.38f, r * 0.96f, -r * 0.04f);
            c.drawRect(localCtx.rect1, localCtx.fill);
        } else if (variant == 1) {
            // Curled S-ribbon streamer
            localCtx.path1.reset();
            localCtx.path1.moveTo(-r * 1.15f, -r * 0.42f);
            localCtx.path1.cubicTo(-r * 0.28f, -r * 0.95f, r * 0.28f, r * 0.95f, r * 1.15f, r * 0.42f);
            localCtx.stroke.setColor(color);
            localCtx.stroke.setStrokeWidth(Math.max(1.2f, r * 0.40f));
            c.drawPath(localCtx.path1, localCtx.stroke);
            localCtx.stroke.setColor(0x66FFFFFF);
            localCtx.stroke.setStrokeWidth(Math.max(0.5f, r * 0.13f));
            c.drawPath(localCtx.path1, localCtx.stroke);
        } else if (variant == 2) {
            // Metallic diamond
            localCtx.path1.reset();
            localCtx.path1.moveTo(0f, -r * 0.90f);
            localCtx.path1.lineTo(r * 0.58f, 0f);
            localCtx.path1.lineTo(0f, r * 0.90f);
            localCtx.path1.lineTo(-r * 0.58f, 0f);
            localCtx.path1.close();
            localCtx.fill.setColor(color);
            c.drawPath(localCtx.path1, localCtx.fill);

            localCtx.path1.reset();
            localCtx.path1.moveTo(0f, -r * 0.72f);
            localCtx.path1.lineTo(r * 0.36f, -r * 0.05f);
            localCtx.path1.lineTo(0f, -r * 0.10f);
            localCtx.path1.lineTo(-r * 0.36f, -r * 0.05f);
            localCtx.path1.close();
            localCtx.fill.setColor(0x6EFFFFFF);
            c.drawPath(localCtx.path1, localCtx.fill);
        } else {
            // Punch-out confetti disc with specular dot
            localCtx.fill.setColor(color);
            c.drawCircle(0f, 0f, r * 0.56f, localCtx.fill);
            localCtx.fill.setColor(0x66FFFFFF);
            c.drawCircle(-r * 0.16f, -r * 0.16f, r * 0.20f, localCtx.fill);
        }
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (shellCount <= 0 && confettiCount <= 0) return;
        boolean calm = presentation == Presentation.BACKGROUND_CALM;
        boolean header = presentation == Presentation.HEADER_STRIP;
        float strokeScale = header ? 0.80f : (calm ? 0.94f : 1.0f);
        float flashScale = calm ? 0.65f : (header ? 0.72f : 1.0f);
        float glowScale = calm ? 0.75f : 1.0f;
        int[] palette = light ? LIGHT_COLORS : DARK_COLORS;
        float margin = 16f * density;

        // Pass 1: soft far confetti bokeh depth layer
        for (int i = 0; i < confettiCount; i++) {
            if (cDetailed[i]) continue;
            float drawX = cpx[i] + (float) Math.sin(tSec * cSwayFreq[i] + cPhase[i]) * cSwayAmp[i];
            if (drawX < -margin) drawX += w + margin * 2f;
            else if (drawX > w + margin) drawX -= w + margin * 2f;
            int c = palette[cColorIdx[i] % palette.length];
            float r = cRadius[i];
            ctx.fill.setColor(ContrastGuard.withAlpha(c, Math.round(cAlpha[i] * 0.35f)));
            canvas.drawCircle(drawX, cpy[i], r * 1.6f, ctx.fill);
            ctx.fill.setColor(ContrastGuard.withAlpha(c, cAlpha[i]));
            canvas.drawCircle(drawX, cpy[i], r * 0.85f, ctx.fill);
        }

        // Pass 2: launching rockets & radial chrysanthemum fireworks
        for (int i = 0; i < shellCount; i++) {
            float p = phase[i];
            int mainCol = palette[colorIdx[i]];
            int subCol = palette[innerColorIdx[i]];

            if (p < 0.26f) {
                // Rising comet streaking upward with soft fading tail
                float u = p / 0.26f;
                float ease = 1f - (1f - u) * (1f - u);
                float cx = launchX[i] + (apexX[i] - launchX[i]) * ease;
                float cy = launchY[i] + (apexY[i] - launchY[i]) * ease;
                float uTail = Math.max(0f, u - 0.16f);
                float easeTail = 1f - (1f - uTail) * (1f - uTail);
                float tx = launchX[i] + (apexX[i] - launchX[i]) * easeTail;
                float ty = launchY[i] + (apexY[i] - launchY[i]) * easeTail;

                int alpha = Math.round((light ? 175 : 210) * (0.4f + 0.6f * u));
                ctx.stroke.setColor(ContrastGuard.withAlpha(mainCol, Math.round(alpha * 0.65f)));
                ctx.stroke.setStrokeWidth(Math.max(1.0f, 1.8f * density * strokeScale));
                canvas.drawLine(tx, ty, cx, cy, ctx.stroke);

                ctx.glow.setColor(ContrastGuard.withAlpha(mainCol, Math.round(alpha * 0.28f * glowScale)));
                canvas.drawCircle(cx, cy, 6.2f * density * strokeScale, ctx.glow);
                ctx.fill.setColor(ContrastGuard.withAlpha(light ? mainCol : 0xFFFFFBEB, alpha));
                canvas.drawCircle(cx, cy, 2.2f * density * strokeScale, ctx.fill);
            } else if (p < 0.92f) {
                float u = (p - 0.26f) / 0.66f;
                float expand = 1f - (float) Math.pow(1f - u, 2.6);
                float fade = u < 0.55f ? 1f : Math.max(0f, 1f - (u - 0.55f) / 0.45f);
                float droop = u * u * maxRadius[i] * 0.34f;
                float tailLag = Math.max(0f, expand - 0.26f * (1f - u * 0.55f));
                float tailDroop = u * u * maxRadius[i] * 0.15f;

                int peakAlpha = light ? 185 : 225;
                int baseAlpha = Math.round(peakAlpha * fade);
                if (baseAlpha <= 3) continue;

                float ax = apexX[i];
                float ay = apexY[i];
                float curR = maxRadius[i] * expand;
                float tailR = maxRadius[i] * tailLag;

                // Soft central burst flash
                if (u < 0.28f) {
                    float flash = 1f - (u / 0.28f);
                    ctx.glow.setColor(ContrastGuard.withAlpha(
                            mainCol, Math.round((light ? 55 : 85) * flash * flashScale)));
                    canvas.drawCircle(ax, ay, maxRadius[i] * (0.48f + 0.25f * u), ctx.glow);
                }

                // Subtle outer burst ring glow
                ctx.glow.setColor(ContrastGuard.withAlpha(
                        mainCol, Math.round((light ? 22 : 34) * fade * glowScale)));
                canvas.drawCircle(ax, ay + droop * 0.3f, curR * 1.08f, ctx.glow);

                // Outer chrysanthemum rays + curved drag droop + spark tips
                int rays = rayCount[i];
                float off = angleOffset[i];
                ctx.stroke.setStrokeWidth(Math.max(0.9f, 1.45f * density * strokeScale * (0.65f + 0.35f * fade)));
                for (int r = 0; r < rays; r++) {
                    double a = off + (r * Math.PI * 2.0) / rays;
                    float cos = (float) Math.cos(a);
                    float sin = (float) Math.sin(a);
                    float x1 = ax + cos * tailR;
                    float y1 = ay + sin * tailR + tailDroop;
                    float x2 = ax + cos * curR;
                    float y2 = ay + sin * curR + droop;

                    float crackle = 1f;
                    if (u > 0.62f) {
                        if (calm || header) {
                            crackle = 0.72f + 0.28f * (float) Math.sin(tSec * 13f + i * 3.1f + r * 2.3f);
                        } else {
                            crackle = 0.50f + 0.50f * (float) Math.sin(tSec * 22f + i * 3.1f + r * 2.3f);
                        }
                    }
                    int rayAlpha = Math.round(baseAlpha * crackle);

                    ctx.stroke.setColor(ContrastGuard.withAlpha(mainCol, Math.round(rayAlpha * 0.72f)));
                    canvas.drawLine(x1, y1, x2, y2, ctx.stroke);

                    ctx.fill.setColor(ContrastGuard.withAlpha(light ? mainCol : 0xFFFFFFFF, rayAlpha));
                    canvas.drawCircle(x2, y2, (1.55f + 0.55f * fade) * density * strokeScale, ctx.fill);
                }

                // Inner contrasting secondary ring
                int innerRays = Math.max(8, rays - 4);
                float innerR = curR * 0.56f;
                float innerTailR = tailR * 0.48f;
                ctx.stroke.setStrokeWidth(Math.max(0.8f, 1.15f * density * strokeScale));
                for (int r = 0; r < innerRays; r++) {
                    double a = off + Math.PI / innerRays + (r * Math.PI * 2.0) / innerRays;
                    float cos = (float) Math.cos(a);
                    float sin = (float) Math.sin(a);
                    float x1 = ax + cos * innerTailR;
                    float y1 = ay + sin * innerTailR + tailDroop * 0.65f;
                    float x2 = ax + cos * innerR;
                    float y2 = ay + sin * innerR + droop * 0.65f;
                    ctx.stroke.setColor(ContrastGuard.withAlpha(subCol, Math.round(baseAlpha * 0.78f)));
                    canvas.drawLine(x1, y1, x2, y2, ctx.stroke);
                    ctx.fill.setColor(ContrastGuard.withAlpha(subCol, baseAlpha));
                    canvas.drawCircle(x2, y2, 1.25f * density * strokeScale, ctx.fill);
                }
            }
        }

        // Pass 3: crisp 3D tumbling paper confetti, foil slips, streamers & discs
        if (confettiCount > 0) {
            ensureConfettiSprites(density, light);
            for (int i = 0; i < confettiCount; i++) {
                if (!cDetailed[i]) continue;
                float drawX = cpx[i] + (float) Math.sin(tSec * cSwayFreq[i] + cPhase[i]) * cSwayAmp[i];
                if (drawX < -margin) drawX += w + margin * 2f;
                else if (drawX > w + margin) drawX -= w + margin * 2f;
                int pIdx = cColorIdx[i] % palette.length;
                float scaleX3d = 0.22f + 0.78f * Math.abs((float) Math.cos(cPitch[i]));
                AtmosphereSprite sp = confettiSprites != null
                        ? confettiSprites[cVariant[i] * palette.length + pIdx]
                        : null;
                if (sp != null && sp.isValid()) {
                    sp.draw(canvas, ctx.sprite, ctx.matrix, drawX, cpy[i], cRadius[i], scaleX3d, cAngle[i], cAlpha[i]);
                } else {
                    int c = ContrastGuard.withAlpha(palette[pIdx], cAlpha[i]);
                    canvas.save();
                    canvas.translate(drawX, cpy[i]);
                    canvas.rotate(cAngle[i]);
                    canvas.scale(scaleX3d, 1f);
                    drawConfettiGlyph(canvas, cVariant[i], cRadius[i], c, light, ctx);
                    canvas.restore();
                }
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return shellCount + confettiCount;
    }

    public int getConfettiCount() {
        return confettiCount;
    }

    public float getAverageConfettiY() {
        if (confettiCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < confettiCount; i++) sum += cpy[i];
        return sum / confettiCount;
    }

    public float getMaxConfettiY() {
        float max = 0f;
        for (int i = 0; i < confettiCount; i++) {
            if (cpy[i] > max) max = cpy[i];
        }
        return max;
    }

    public float getAverageConfettiPitch() {
        int n = 0;
        float sum = 0f;
        for (int i = 0; i < confettiCount; i++) {
            if (cDetailed[i]) {
                sum += cPitch[i];
                n++;
            }
        }
        return n > 0 ? sum / n : 0f;
    }

    public int getShellCount() {
        return shellCount;
    }

    public float getShellPhase(int i) {
        return phase[i];
    }

    public float getShellApexY(int i) {
        return apexY[i];
    }

    public float getShellMaxRadius(int i) {
        return maxRadius[i];
    }

    public float getShellLaunchY(int i) {
        return launchY[i];
    }

    public float getShellCurrentY(int i) {
        float p = phase[i];
        if (p < 0.26f) {
            float u = p / 0.26f;
            float ease = 1f - (1f - u) * (1f - u);
            return launchY[i] + (apexY[i] - launchY[i]) * ease;
        }
        return apexY[i];
    }
}
