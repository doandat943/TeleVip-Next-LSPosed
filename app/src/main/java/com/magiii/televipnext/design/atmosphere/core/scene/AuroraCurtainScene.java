package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Undulating translucent Northern Lights (Aurora Borealis) gradient curtains spanning the upper sky,
 * paired with stationary twinkling polar stars and ultra-sparse slow frost motes.
 * Caches vertical {@link LinearGradient} shaders and rebuilds only when {@code (h, light)} changes.
 */
public final class AuroraCurtainScene implements AmbientScene {

    private static final int MAX_STARS = 22;
    private static final int BAND_COUNT = 3;

    private final float[] starX = new float[MAX_STARS];
    private final float[] starY = new float[MAX_STARS];
    private final float[] starR = new float[MAX_STARS];
    private final float[] starPhase = new float[MAX_STARS];

    private int starCount = 0;
    private LinearGradient[] cachedShaders = null;
    private int cachedH = -1;
    private boolean cachedLight = false;

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            starCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        starCount = Math.max(8, Math.min(compact ? 10 : MAX_STARS, Math.round(10f + 12f * Math.min(1.1f, effectiveDensity))));
        Random rnd = new Random(seed ^ 0x4155524FL);
        for (int i = 0; i < starCount; i++) {
            starX[i] = rnd.nextFloat() * w;
            starY[i] = h * (0.04f + rnd.nextFloat() * 0.44f);
            starR[i] = (2.0f + rnd.nextFloat() * 2.2f) * density;
            starPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        }
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        for (int i = 0; i < starCount; i++) {
            starX[i] *= sx;
            starY[i] *= sy;
        }
        cachedH = -1;
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        // Wave ridges and stationary polar stars are evaluated directly from tSec.
    }

    public float getWaveSampleY(float tSec) {
        return (float) (Math.sin(tSec * 0.65f) * 0.6 + Math.sin(tSec * 1.15f + 1.2f) * 0.4);
    }

    public int getStarCount() {
        return starCount;
    }

    private void ensureShaders(int h, boolean light) {
        if (cachedShaders != null && cachedH == h && cachedLight == light) return;
        float curtainH = h * 0.48f;
        int[][] bandColors = light
                ? new int[][]{
                        {0x000D9488, 0x360D9488, 0x000D9488},
                        {0x000284C7, 0x2C0284C7, 0x000284C7},
                        {0x004F46E5, 0x244F46E5, 0x004F46E5}
                }
                : new int[][]{
                        {0x002DD4BF, 0x4C2DD4BF, 0x002DD4BF},
                        {0x0038BDF8, 0x3E38BDF8, 0x0038BDF8},
                        {0x00818CF8, 0x36818CF8, 0x00818CF8}
                };
        LinearGradient[] shaders = new LinearGradient[BAND_COUNT];
        for (int i = 0; i < BAND_COUNT; i++) {
            shaders[i] = new LinearGradient(
                    0f, 0f, 0f, Math.max(1f, curtainH),
                    bandColors[i],
                    new float[]{0f, 0.42f, 1f},
                    Shader.TileMode.CLAMP);
        }
        cachedShaders = shaders;
        cachedH = h;
        cachedLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (starCount <= 0) return;
        ensureShaders(h, light);

        // 3 sweeping vertical translucent aurora ribbons
        float curtainH = h * 0.48f;
        int steps = 10;
        for (int band = 0; band < BAND_COUNT; band++) {
            float baseRidgeY = curtainH * (0.34f + band * 0.14f);
            float amp = curtainH * (0.14f - band * 0.02f);
            ctx.path1.reset();
            ctx.path1.moveTo(0f, 0f);
            for (int s = 0; s <= steps; s++) {
                float u = s / (float) steps;
                float x = u * w;
                float y = baseRidgeY
                        + (float) Math.sin(u * Math.PI * 2.2 + tSec * (0.55f + band * 0.16f) + band * 1.4f) * amp
                        + (float) Math.sin(u * Math.PI * 4.5 - tSec * 0.40f + band) * amp * 0.28f;
                ctx.path1.lineTo(x, y);
            }
            ctx.path1.lineTo(w, 0f);
            ctx.path1.close();
            ctx.fill.setShader(cachedShaders[band]);
            canvas.drawPath(ctx.path1, ctx.fill);
        }
        ctx.fill.setShader(null);

        // Stationary twinkling polar stars
        int starColor = light ? 0xFF0F766E : 0xFFE0F2FE;
        for (int i = 0; i < starCount; i++) {
            float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(tSec * 2.4f + starPhase[i]));
            float r = starR[i] * (0.78f + 0.30f * tw);
            ctx.glow.setColor(ContrastGuard.withAlpha(light ? 0xFF0D9488 : 0xFF5EEAD4, Math.round((light ? 28 : 42) * tw)));
            canvas.drawCircle(starX[i], starY[i], r * 2.0f, ctx.glow);
            ctx.fill.setColor(ContrastGuard.withAlpha(starColor, Math.round((light ? 165 : 225) * tw)));
            AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, starX[i], starY[i], r);
        }
    }

    @Override
    public int getActiveElementCount() {
        return BAND_COUNT + starCount;
    }
}
