package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Undulating translucent Northern Lights (Aurora Borealis) gradient curtains spanning the upper sky,
 * paired with stationary twinkling polar stars.
 * Renders curtains via preallocated {@link Canvas#drawVertices} triangle strips (avoiding concave
 * {@code LinearGradient} paths and MSAA scratch RenderTargets) and stars via a cached sprite.
 */
public final class AuroraCurtainScene implements AmbientScene {

    private static final int MAX_STARS = 22;
    private static final int BAND_COUNT = 3;
    private static final int STEPS = 10;
    private static final int VERTS_PER_STRIP = (STEPS + 1) * 2;

    private static final int[] BAND_PEAK_LIGHT = {0x360D9488, 0x2C0284C7, 0x244F46E5};
    private static final int[] BAND_PEAK_DARK = {0x4C2DD4BF, 0x3E38BDF8, 0x36818CF8};

    private final float[] starX = new float[MAX_STARS];
    private final float[] starY = new float[MAX_STARS];
    private final float[] starR = new float[MAX_STARS];
    private final float[] starPhase = new float[MAX_STARS];

    private final float[] topVerts = new float[VERTS_PER_STRIP * 2];
    private final int[] topColors = new int[VERTS_PER_STRIP];
    private final float[] botVerts = new float[VERTS_PER_STRIP * 2];
    private final int[] botColors = new int[VERTS_PER_STRIP];

    private int starCount = 0;
    private AtmosphereSprite starSprite;
    private int starSpriteDensityKey = -1;
    private boolean starSpriteLight = false;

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
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        // Wave ridges and stationary polar stars are evaluated directly from tSec.
    }

    @Override
    public void release() {
        if (starSprite != null) {
            starSprite.recycle();
            starSprite = null;
        }
        starSpriteDensityKey = -1;
    }

    public float getWaveSampleY(float tSec) {
        return (float) (Math.sin(tSec * 0.65f) * 0.6 + Math.sin(tSec * 1.15f + 1.2f) * 0.4);
    }

    public int getStarCount() {
        return starCount;
    }

    private void ensureStarSprite(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (starSprite != null && starSprite.isValid()
                && starSpriteDensityKey == dKey && starSpriteLight == light) {
            return;
        }
        release();
        final float refR = Math.max(8f, 4.4f * density);
        final int glowCol = ContrastGuard.withAlpha(light ? 0xFF0D9488 : 0xFF5EEAD4, light ? 44 : 48);
        final int starCol = light ? 0xFF0F766E : 0xFFE0F2FE;
        starSprite = AtmosphereSprite.render(refR, 2.15f, (c, r, localCtx) -> {
            localCtx.glow.setColor(glowCol);
            c.drawCircle(0f, 0f, r * 2.0f, localCtx.glow);
            localCtx.fill.setColor(starCol);
            AtmosphereVectorPrimitives.drawSparkle4(c, localCtx.fill, localCtx.path1, 0f, 0f, r);
        });
        starSpriteDensityKey = dKey;
        starSpriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (starCount <= 0) return;
        float alphaScale = ctx.getAlphaScale();
        int[] peaks = light ? BAND_PEAK_LIGHT : BAND_PEAK_DARK;

        // 3 sweeping vertical translucent aurora ribbons rendered directly as triangle strips
        float curtainH = h * 0.48f;
        float midStopY = curtainH * 0.42f;
        float invMidStop = midStopY > 0.001f ? (1f / midStopY) : 0f;
        float botSpan = curtainH * 0.58f;
        float invBotSpan = botSpan > 0.001f ? (1f / botSpan) : 0f;

        for (int band = 0; band < BAND_COUNT; band++) {
            int peak = peaks[band];
            int peakRgb = peak & 0x00FFFFFF;
            float peakA = ((peak >>> 24) & 0xFF) * alphaScale;
            float baseRidgeY = curtainH * (0.34f + band * 0.14f);
            float amp = curtainH * (0.14f - band * 0.02f);
            float t1 = tSec * (0.55f + band * 0.16f) + band * 1.4f;
            float t2 = -tSec * 0.40f + band;

            for (int s = 0; s <= STEPS; s++) {
                float u = s / (float) STEPS;
                float x = u * w;
                float ridgeY = baseRidgeY
                        + (float) Math.sin(u * Math.PI * 2.2 + t1) * amp
                        + (float) Math.sin(u * Math.PI * 4.5 + t2) * amp * 0.28f;
                float clampedRidge = ridgeY < 0f ? 0f : ridgeY;
                float midY = clampedRidge < midStopY ? clampedRidge : midStopY;
                float midFrac = midY * invMidStop;
                int midCol = (Math.max(0, Math.min(255, Math.round(peakA * midFrac))) << 24) | peakRgb;
                float ridgeFrac = clampedRidge <= midStopY
                        ? midFrac
                        : Math.max(0f, 1f - (clampedRidge - midStopY) * invBotSpan);
                int ridgeCol = (Math.max(0, Math.min(255, Math.round(peakA * ridgeFrac))) << 24) | peakRgb;

                int vi = s * 4;
                int ci = s * 2;
                topVerts[vi] = x;
                topVerts[vi + 1] = 0f;
                topColors[ci] = peakRgb; // alpha = 0 at top edge
                topVerts[vi + 2] = x;
                topVerts[vi + 3] = midY;
                topColors[ci + 1] = midCol;

                botVerts[vi] = x;
                botVerts[vi + 1] = midY;
                botColors[ci] = midCol;
                botVerts[vi + 2] = x;
                botVerts[vi + 3] = clampedRidge;
                botColors[ci + 1] = ridgeCol;
            }
            canvas.drawVertices(Canvas.VertexMode.TRIANGLE_STRIP, VERTS_PER_STRIP * 2,
                    topVerts, 0, null, 0, topColors, 0, null, 0, 0, ctx.rawVertices);
            canvas.drawVertices(Canvas.VertexMode.TRIANGLE_STRIP, VERTS_PER_STRIP * 2,
                    botVerts, 0, null, 0, botColors, 0, null, 0, 0, ctx.rawVertices);
        }

        // Stationary twinkling polar stars via cached sprite
        ensureStarSprite(density, light);
        boolean useSprite = starSprite != null && starSprite.isValid();
        int starPeakAlpha = light ? 165 : 225;
        int starColor = light ? 0xFF0F766E : 0xFFE0F2FE;
        for (int i = 0; i < starCount; i++) {
            float tw = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(tSec * 2.4f + starPhase[i]));
            float r = starR[i] * (0.78f + 0.30f * tw);
            if (useSprite) {
                starSprite.draw(canvas, ctx.sprite, ctx.matrix, starX[i], starY[i], r, 1f, 0f,
                        Math.round(starPeakAlpha * tw));
            } else {
                ctx.glow.setColor(ContrastGuard.withAlpha(light ? 0xFF0D9488 : 0xFF5EEAD4, Math.round((light ? 28 : 42) * tw)));
                canvas.drawCircle(starX[i], starY[i], r * 2.0f, ctx.glow);
                ctx.fill.setColor(ContrastGuard.withAlpha(starColor, Math.round(starPeakAlpha * tw)));
                AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, starX[i], starY[i], r);
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return BAND_COUNT + starCount;
    }
}
