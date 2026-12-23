package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Diagonal desert breeze simulation for the Ancient Egypt pack.
 * Sweeping translucent gold wind ribbons drift diagonally alongside golden sand dust and
 * lapis-blue geometric glints.
 */
public final class DesertWindScene implements AmbientScene {

    private static final int MAX_STREAKS = 8;
    private static final int MAX_GRAINS = 32;

    private final float[] sx = new float[MAX_STREAKS];
    private final float[] sy = new float[MAX_STREAKS];
    private final float[] sLen = new float[MAX_STREAKS];
    private final float[] sSpd = new float[MAX_STREAKS];

    private final float[] gx = new float[MAX_GRAINS];
    private final float[] gy = new float[MAX_GRAINS];
    private final float[] gr = new float[MAX_GRAINS];
    private final float[] gVx = new float[MAX_GRAINS];
    private final float[] gVy = new float[MAX_GRAINS];
    private final float[] gPhase = new float[MAX_GRAINS];
    private final boolean[] isLapis = new boolean[MAX_GRAINS];

    private int streakCount = 0;
    private int grainCount = 0;
    private AtmosphereSprite lapisDiamondSprite;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            streakCount = 0;
            grainCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        streakCount = Math.max(3, Math.min(compact ? 4 : MAX_STREAKS, Math.round(4f + 4f * Math.min(1.1f, effectiveDensity))));
        grainCount = Math.max(10, Math.min(compact ? 14 : MAX_GRAINS, Math.round(12f + 18f * Math.min(1.1f, effectiveDensity))));
        Random rnd = new Random(seed ^ 0x45475950L);
        for (int i = 0; i < streakCount; i++) {
            sx[i] = rnd.nextFloat() * w;
            sy[i] = rnd.nextFloat() * h;
            sLen[i] = (54f + rnd.nextFloat() * 58f) * density;
            sSpd[i] = (46f + rnd.nextFloat() * 34f) * density;
        }
        for (int i = 0; i < grainCount; i++) {
            gx[i] = rnd.nextFloat() * w;
            gy[i] = rnd.nextFloat() * h;
            isLapis[i] = (i % 4 == 0);
            gr[i] = (isLapis[i] ? (3.2f + rnd.nextFloat() * 1.8f) : (1.5f + rnd.nextFloat() * 1.6f)) * density;
            gVx[i] = (28f + rnd.nextFloat() * 32f) * density;
            gVy[i] = (6f + rnd.nextFloat() * 9f) * density;
            gPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        }
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float rx = w / (float) oldW;
        float ry = h / (float) oldH;
        for (int i = 0; i < streakCount; i++) {
            sx[i] *= rx;
            sy[i] *= ry;
        }
        for (int i = 0; i < grainCount; i++) {
            gx[i] *= rx;
            gy[i] *= ry;
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (dt <= 0f) return;
        float margin = 20f * density;
        for (int i = 0; i < streakCount; i++) {
            sx[i] += sSpd[i] * dt;
            sy[i] += sSpd[i] * 0.16f * dt;
            if (sx[i] - sLen[i] > w + margin) {
                sx[i] = -margin;
                sy[i] = (sy[i] + h * 0.37f) % Math.max(1f, h);
            }
            if (sy[i] > h + margin) sy[i] -= h + margin * 2f;
        }
        for (int i = 0; i < grainCount; i++) {
            gx[i] += gVx[i] * dt;
            gy[i] += gVy[i] * dt;
            if (gx[i] > w + margin) {
                gx[i] = -margin;
                gy[i] = (gy[i] + h * 0.23f) % Math.max(1f, h);
            }
            if (gy[i] > h + margin) gy[i] = -margin;
        }
    }

    @Override
    public void release() {
        if (lapisDiamondSprite != null) {
            lapisDiamondSprite.recycle();
            lapisDiamondSprite = null;
        }
        spriteDensityKey = -1;
    }

    private void ensureSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (lapisDiamondSprite != null && lapisDiamondSprite.isValid()
                && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        final int lapis = light ? 0xFF1D4ED8 : 0xFF60A5FA;
        final float refR = Math.max(8f, 5.0f * density);
        lapisDiamondSprite = AtmosphereSprite.render(refR, 1.25f, (c, r, localCtx) -> {
            localCtx.fill.setColor(lapis);
            localCtx.path1.rewind();
            localCtx.path1.moveTo(0f, -r);
            localCtx.path1.lineTo(r * 0.72f, 0f);
            localCtx.path1.lineTo(0f, r);
            localCtx.path1.lineTo(-r * 0.72f, 0f);
            localCtx.path1.close();
            c.drawPath(localCtx.path1, localCtx.fill);
        });
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        int gold = light ? 0xFFB45309 : 0xFFFBBF24;
        int sand = light ? 0xFFD97706 : 0xFFFDE68A;
        int lapis = light ? 0xFF1D4ED8 : 0xFF60A5FA;
        ensureSprites(density, light);

        // Soft undulating diagonal breeze ribbons
        ctx.stroke.setStrokeWidth(Math.max(1.0f, 1.4f * density));
        for (int i = 0; i < streakCount; i++) {
            float x0 = sx[i] - sLen[i];
            float y0 = sy[i] - sLen[i] * 0.16f;
            float xm = (x0 + sx[i]) * 0.5f;
            float ym = (y0 + sy[i]) * 0.5f + (float) Math.sin(tSec * 1.4f + i) * 7f * density;
            ctx.path1.rewind();
            ctx.path1.moveTo(x0, y0);
            ctx.path1.quadTo(xm, ym, sx[i], sy[i]);
            ctx.stroke.setColor(ContrastGuard.withAlpha(sand, light ? 44 : 52));
            canvas.drawPath(ctx.path1, ctx.stroke);
        }

        // Drifting sand dust & lapis diamond glints
        boolean useDia = lapisDiamondSprite != null && lapisDiamondSprite.isValid();
        for (int i = 0; i < grainCount; i++) {
            float tw = 0.55f + 0.45f * (float) Math.sin(tSec * 2.5f + gPhase[i]);
            float r = gr[i];
            if (isLapis[i]) {
                int lAlpha = Math.round((light ? 135 : 170) * tw);
                if (useDia) {
                    lapisDiamondSprite.draw(canvas, ctx.sprite, ctx.matrix, gx[i], gy[i], r, 1f, 0f, lAlpha);
                } else {
                    ctx.fill.setColor(ContrastGuard.withAlpha(lapis, lAlpha));
                    ctx.path1.rewind();
                    ctx.path1.moveTo(gx[i], gy[i] - r);
                    ctx.path1.lineTo(gx[i] + r * 0.72f, gy[i]);
                    ctx.path1.lineTo(gx[i], gy[i] + r);
                    ctx.path1.lineTo(gx[i] - r * 0.72f, gy[i]);
                    ctx.path1.close();
                    canvas.drawPath(ctx.path1, ctx.fill);
                }
            } else {
                ctx.fill.setColor(ContrastGuard.withAlpha(gold, Math.round((light ? 125 : 165) * tw)));
                canvas.drawCircle(gx[i], gy[i], r, ctx.fill);
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return streakCount + grainCount;
    }

    public float getAverageX() {
        if (grainCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < grainCount; i++) sum += gx[i];
        return sum / grainCount;
    }
}
