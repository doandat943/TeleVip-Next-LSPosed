package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Opulent Royal Baroque ambient scene: warm champagne-gold bokeh shimmer,
 * slowly rotating ornate 4-point gilded filigree stars, and softly drifting pearl motes.
 */
public final class GildedBaroqueScene implements AmbientScene {

    private static final int MAX_ITEMS = 28;

    private final float[] px = new float[MAX_ITEMS];
    private final float[] py = new float[MAX_ITEMS];
    private final float[] pr = new float[MAX_ITEMS];
    private final float[] pAngle = new float[MAX_ITEMS];
    private final float[] pRot = new float[MAX_ITEMS];
    private final float[] pPhase = new float[MAX_ITEMS];
    private final float[] pSpeedY = new float[MAX_ITEMS];
    private final int[] kind = new int[MAX_ITEMS]; // 0=filigree star, 1=gold bokeh, 2=pearl

    private int activeCount = 0;
    private AtmosphereSprite filigreeStarSprite;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            activeCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        activeCount = Math.max(10, Math.min(compact ? 14 : MAX_ITEMS, Math.round(12f + 16f * Math.min(1.1f, effectiveDensity))));
        Random rnd = new Random(seed ^ 0x42415251L);
        for (int i = 0; i < activeCount; i++) {
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            kind[i] = i % 3;
            pr[i] = (kind[i] == 0 ? (4.4f + rnd.nextFloat() * 2.4f)
                    : (kind[i] == 1 ? (5.5f + rnd.nextFloat() * 5.0f) : (2.0f + rnd.nextFloat() * 1.4f))) * density;
            pAngle[i] = rnd.nextFloat() * 360f;
            pRot[i] = (rnd.nextBoolean() ? 1f : -1f) * (10f + rnd.nextFloat() * 16f);
            pPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            pSpeedY[i] = (4f + rnd.nextFloat() * 6f) * density;
        }
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        for (int i = 0; i < activeCount; i++) {
            px[i] *= sx;
            py[i] *= sy;
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (activeCount <= 0 || dt <= 0f) return;
        float margin = 18f * density;
        for (int i = 0; i < activeCount; i++) {
            pAngle[i] = (pAngle[i] + pRot[i] * dt) % 360f;
            py[i] += pSpeedY[i] * dt;
            if (py[i] > h + margin) {
                py[i] = -margin;
                px[i] = (px[i] + w * 0.29f) % Math.max(1f, w);
            }
        }
    }

    @Override
    public void release() {
        if (filigreeStarSprite != null) {
            filigreeStarSprite.recycle();
            filigreeStarSprite = null;
        }
        spriteDensityKey = -1;
    }

    private void ensureSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (filigreeStarSprite != null && filigreeStarSprite.isValid()
                && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        final float refR = Math.max(8f, 6.8f * density);
        final int gold = light ? 0xFFB45309 : 0xFFFBBF24;
        final int glowA = light ? 46 : 49;
        filigreeStarSprite = AtmosphereSprite.render(refR, 1.65f, (c, r, localCtx) -> {
            localCtx.glow.setColor(ContrastGuard.withAlpha(gold, glowA));
            c.drawCircle(0f, 0f, r * 1.5f, localCtx.glow);
            localCtx.fill.setColor(gold);
            AtmosphereVectorPrimitives.drawSparkle4(c, localCtx.fill, localCtx.path1, 0f, 0f, r);
            localCtx.accent.setColor(0xFFFEF3C7);
            c.drawCircle(0f, 0f, r * 0.22f, localCtx.accent);
        });
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (activeCount <= 0) return;
        int gold = light ? 0xFFB45309 : 0xFFFBBF24;
        int cream = light ? 0xFFD97706 : 0xFFFEF3C7;
        int ruby = light ? 0xFF991B1B : 0xFFFCA5A5;
        ensureSprites(density, light);
        boolean useSprite = filigreeStarSprite != null && filigreeStarSprite.isValid();

        for (int i = 0; i < activeCount; i++) {
            float pulse = 0.48f + 0.52f * (float) Math.sin(tSec * 1.9f + pPhase[i]);
            float sway = (float) Math.sin(tSec * 0.7f + pPhase[i]) * 5f * density;
            float x = px[i] + sway;
            float y = py[i];
            float r = pr[i];

            if (kind[i] == 0) {
                int sAlpha = Math.round((light ? 145 : 195) * pulse);
                if (useSprite) {
                    filigreeStarSprite.draw(canvas, ctx.sprite, ctx.matrix, x, y, r, 1f, pAngle[i], sAlpha);
                } else {
                    canvas.save();
                    canvas.translate(x, y);
                    canvas.rotate(pAngle[i]);
                    ctx.glow.setColor(ContrastGuard.withAlpha(gold, Math.round((light ? 26 : 38) * pulse)));
                    canvas.drawCircle(0f, 0f, r * 1.5f, ctx.glow);
                    ctx.fill.setColor(ContrastGuard.withAlpha(gold, sAlpha));
                    AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, 0f, 0f, r);
                    ctx.accent.setColor(ContrastGuard.withAlpha(0xFFFEF3C7, Math.round(190 * pulse)));
                    canvas.drawCircle(0f, 0f, r * 0.22f, ctx.accent);
                    canvas.restore();
                }
            } else if (kind[i] == 1) {
                ctx.glow.setColor(ContrastGuard.withAlpha(i % 2 == 0 ? cream : ruby, Math.round((light ? 16 : 24) * pulse)));
                canvas.drawCircle(x, y, r, ctx.glow);
            } else {
                ctx.fill.setColor(ContrastGuard.withAlpha(light ? 0xFF92400E : 0xFFFEF3C7, Math.round((light ? 115 : 165) * pulse)));
                canvas.drawCircle(x, y, r, ctx.fill);
                ctx.stroke.setColor(ContrastGuard.withAlpha(gold, Math.round((light ? 85 : 115) * pulse)));
                ctx.stroke.setStrokeWidth(Math.max(0.7f, 0.8f * density));
                canvas.drawCircle(x, y, r * 1.3f, ctx.stroke);
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return activeCount;
    }

    public float getAverageAngle() {
        if (activeCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < activeCount; i++) sum += pAngle[i];
        return sum / activeCount;
    }
}
