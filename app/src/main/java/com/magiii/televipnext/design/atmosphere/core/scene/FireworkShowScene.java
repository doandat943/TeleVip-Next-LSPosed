package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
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
    private boolean light = false;
    private final Random rnd = new Random(0x4E594657L);

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        this.light = light;
        this.rnd.setSeed(seed ^ 0x4E594657L);
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            shellCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        int raw = Math.round(2f + 3.6f * Math.min(1.1f, effectiveDensity));
        shellCount = Math.max(2, Math.min(compact ? 4 : MAX_SHELLS, raw));
        for (int i = 0; i < shellCount; i++) {
            spawnShell(i, w, h, density, compact);
            // Stagger shells smoothly across the full launch-to-fade lifecycle
            phase[i] = (i / (float) shellCount) * 0.88f;
        }
    }

    private void spawnShell(int i, int w, int h, float density, boolean compact) {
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
        rayCount[i] = 12 + rnd.nextInt(5); // 12..16 rays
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
        for (int i = 0; i < shellCount; i++) {
            launchX[i] *= sx;
            launchY[i] *= sy;
            apexX[i] *= sx;
            apexY[i] *= sy;
            maxRadius[i] *= sr;
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (shellCount <= 0 || dt <= 0f) return;
        boolean compact = h < density * 180f;
        for (int i = 0; i < shellCount; i++) {
            phase[i] += cycleSpeed[i] * dt;
            if (phase[i] >= 1f) {
                spawnShell(i, w, h, density, compact);
            }
        }
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (shellCount <= 0) return;
        int[] palette = light ? LIGHT_COLORS : DARK_COLORS;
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
                ctx.stroke.setStrokeWidth(Math.max(1.2f, 1.8f * density));
                canvas.drawLine(tx, ty, cx, cy, ctx.stroke);

                ctx.glow.setColor(ContrastGuard.withAlpha(mainCol, Math.round(alpha * 0.28f)));
                canvas.drawCircle(cx, cy, 6.2f * density, ctx.glow);
                ctx.fill.setColor(ContrastGuard.withAlpha(light ? mainCol : 0xFFFFFBEB, alpha));
                canvas.drawCircle(cx, cy, 2.2f * density, ctx.fill);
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
                    ctx.glow.setColor(ContrastGuard.withAlpha(mainCol, Math.round((light ? 55 : 85) * flash)));
                    canvas.drawCircle(ax, ay, maxRadius[i] * (0.48f + 0.25f * u), ctx.glow);
                }

                // Subtle outer burst ring glow
                ctx.glow.setColor(ContrastGuard.withAlpha(mainCol, Math.round((light ? 22 : 34) * fade)));
                canvas.drawCircle(ax, ay + droop * 0.3f, curR * 1.08f, ctx.glow);

                // Outer chrysanthemum rays + curved drag droop + spark tips
                int rays = rayCount[i];
                float off = angleOffset[i];
                ctx.stroke.setStrokeWidth(Math.max(1.0f, 1.45f * density * (0.65f + 0.35f * fade)));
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
                        crackle = 0.50f + 0.50f * (float) Math.sin(tSec * 22f + i * 3.1f + r * 2.3f);
                    }
                    int rayAlpha = Math.round(baseAlpha * crackle);

                    ctx.stroke.setColor(ContrastGuard.withAlpha(mainCol, Math.round(rayAlpha * 0.72f)));
                    canvas.drawLine(x1, y1, x2, y2, ctx.stroke);

                    ctx.fill.setColor(ContrastGuard.withAlpha(light ? mainCol : 0xFFFFFFFF, rayAlpha));
                    canvas.drawCircle(x2, y2, (1.55f + 0.55f * fade) * density, ctx.fill);
                }

                // Inner contrasting secondary ring
                int innerRays = Math.max(8, rays - 4);
                float innerR = curR * 0.56f;
                float innerTailR = tailR * 0.48f;
                ctx.stroke.setStrokeWidth(Math.max(0.9f, 1.15f * density));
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
                    canvas.drawCircle(x2, y2, 1.25f * density, ctx.fill);
                }
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return shellCount;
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
