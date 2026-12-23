package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * 3-layer parallax winter snowfall: far frosted bokeh dots, mid 6-point hex stars,
 * and near detailed branched ice crystal snowflakes.
 */
public final class SnowfallScene implements AmbientScene {

    private static final int MAX_FLAKES = 54;

    private final int[] lightPalette;
    private final int[] darkPalette;

    private final float[] px = new float[MAX_FLAKES];
    private final float[] py = new float[MAX_FLAKES];
    private final float[] radius = new float[MAX_FLAKES];
    private final float[] speedY = new float[MAX_FLAKES];
    private final float[] swayAmp = new float[MAX_FLAKES];
    private final float[] swayFreq = new float[MAX_FLAKES];
    private final float[] phase = new float[MAX_FLAKES];
    private final float[] angle = new float[MAX_FLAKES];
    private final float[] rotSpeed = new float[MAX_FLAKES];
    private final int[] layer = new int[MAX_FLAKES]; // 0=far, 1=mid, 2=near
    private final int[] baseAlpha = new int[MAX_FLAKES];

    private int activeCount = 0;
    private AtmosphereSprite[] midSprites;
    private AtmosphereSprite[] nearSprites;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    public SnowfallScene(int[] lightPalette, int[] darkPalette) {
        this.lightPalette = lightPalette != null && lightPalette.length > 0
                ? lightPalette.clone() : new int[]{0xFF60A5FA, 0xFF38BDF8};
        this.darkPalette = darkPalette != null && darkPalette.length > 0
                ? darkPalette.clone() : new int[]{0xFFFFFFFF, 0xFFBAE6FD};
    }

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            activeCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        int raw = Math.round(16f + 34f * Math.min(1.2f, effectiveDensity));
        activeCount = Math.max(12, Math.min(compact ? 22 : MAX_FLAKES, raw));

        Random rnd = new Random(seed ^ 0x534E4F57L);
        for (int i = 0; i < activeCount; i++) {
            int l = (i % 5 == 0) ? 2 : (i % 2 == 0 ? 1 : 0);
            layer[i] = l;
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            phase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            angle[i] = rnd.nextFloat() * 360f;
            if (l == 2) {
                radius[i] = (4.6f + rnd.nextFloat() * 2.8f) * density;
                speedY[i] = (24f + rnd.nextFloat() * 14f) * density;
                swayAmp[i] = (10f + rnd.nextFloat() * 11f) * density;
                swayFreq[i] = 0.70f + rnd.nextFloat() * 0.55f;
                rotSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (16f + rnd.nextFloat() * 22f);
                baseAlpha[i] = light ? (150 + rnd.nextInt(60)) : (155 + rnd.nextInt(70));
            } else if (l == 1) {
                radius[i] = (2.8f + rnd.nextFloat() * 1.5f) * density;
                speedY[i] = (16f + rnd.nextFloat() * 10f) * density;
                swayAmp[i] = (6f + rnd.nextFloat() * 8f) * density;
                swayFreq[i] = 0.55f + rnd.nextFloat() * 0.45f;
                rotSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (10f + rnd.nextFloat() * 15f);
                baseAlpha[i] = light ? (115 + rnd.nextInt(55)) : (115 + rnd.nextInt(60));
            } else {
                radius[i] = (1.5f + rnd.nextFloat() * 1.4f) * density;
                speedY[i] = (9f + rnd.nextFloat() * 8f) * density;
                swayAmp[i] = (3.5f + rnd.nextFloat() * 5f) * density;
                swayFreq[i] = 0.4f + rnd.nextFloat() * 0.35f;
                rotSpeed[i] = 0f;
                baseAlpha[i] = light ? (75 + rnd.nextInt(45)) : (68 + rnd.nextInt(52));
            }
        }
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        for (int i = 0; i < activeCount; i++) {
            px[i] = Math.max(0f, Math.min(w, px[i] * sx));
            py[i] = Math.max(0f, Math.min(h, py[i] * sy));
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (activeCount <= 0 || dt <= 0f) return;
        float margin = 16f * density;
        float breeze = (float) Math.sin(tSec * 0.35f) * 8f * density;
        for (int i = 0; i < activeCount; i++) {
            float mult = layer[i] == 2 ? 1f : (layer[i] == 1 ? 0.65f : 0.35f);
            py[i] += speedY[i] * dt;
            px[i] += breeze * mult * dt;
            angle[i] = (angle[i] + rotSpeed[i] * dt) % 360f;
            if (py[i] > h + margin) {
                py[i] = -margin;
                px[i] = (px[i] + w * 0.27f) % Math.max(1f, w);
            }
            if (px[i] < -margin) px[i] += w + margin * 2f;
            else if (px[i] > w + margin) px[i] -= w + margin * 2f;
        }
    }

    @Override
    public void release() {
        if (midSprites != null) {
            for (AtmosphereSprite sp : midSprites) {
                if (sp != null) sp.recycle();
            }
            midSprites = null;
        }
        if (nearSprites != null) {
            for (AtmosphereSprite sp : nearSprites) {
                if (sp != null) sp.recycle();
            }
            nearSprites = null;
        }
        spriteDensityKey = -1;
    }

    private void ensureSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (midSprites != null && nearSprites != null && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        int[] palette = light ? lightPalette : darkPalette;
        AtmosphereSprite[] builtMid = new AtmosphereSprite[palette.length];
        AtmosphereSprite[] builtNear = new AtmosphereSprite[palette.length];
        final float midRefR = Math.max(8f, 4.3f * density);
        final float nearRefR = Math.max(10f, 7.4f * density);
        for (int i = 0; i < palette.length; i++) {
            final int col = palette[i] | 0xFF000000;
            builtMid[i] = AtmosphereSprite.render(midRefR, 1.3f, (c, r, localCtx) -> {
                localCtx.stroke.setColor(col);
                localCtx.stroke.setStrokeWidth(Math.max(0.85f, r * 0.22f));
                for (int k = 0; k < 3; k++) {
                    double a = Math.toRadians(k * 60.0);
                    float dx = (float) Math.cos(a) * r;
                    float dy = (float) Math.sin(a) * r;
                    c.drawLine(-dx, -dy, dx, dy, localCtx.stroke);
                }
            });
            builtNear[i] = AtmosphereSprite.render(nearRefR, 1.3f, (c, r, localCtx) -> {
                localCtx.stroke.setColor(col);
                localCtx.stroke.setStrokeWidth(Math.max(1.0f, Math.min(1.5f * (r / 7.4f), r * 0.19f)));
                AtmosphereVectorPrimitives.drawCrystalSnowflake(c, localCtx.stroke, 0f, 0f, r);
            });
        }
        midSprites = builtMid;
        nearSprites = builtNear;
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (activeCount <= 0) return;
        int[] palette = light ? lightPalette : darkPalette;
        float margin = 16f * density;
        ensureSprites(density, light);
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < activeCount; i++) {
                if (layer[i] != pass) continue;
                float drawX = px[i] + (float) Math.sin(tSec * swayFreq[i] + phase[i]) * swayAmp[i];
                if (drawX < -margin) drawX += w + margin * 2f;
                else if (drawX > w + margin) drawX -= w + margin * 2f;
                int pIdx = i % palette.length;
                float r = radius[i];
                if (pass == 0) {
                    ctx.fill.setColor(ContrastGuard.withAlpha(palette[pIdx], Math.round(baseAlpha[i] * 0.36f)));
                    canvas.drawCircle(drawX, py[i], r * 1.6f, ctx.fill);
                    ctx.fill.setColor(ContrastGuard.withAlpha(palette[pIdx], baseAlpha[i]));
                    canvas.drawCircle(drawX, py[i], r * 0.85f, ctx.fill);
                } else if (pass == 1) {
                    AtmosphereSprite sp = midSprites != null ? midSprites[pIdx] : null;
                    if (sp != null && sp.isValid()) {
                        sp.draw(canvas, ctx.sprite, ctx.matrix, drawX, py[i], r, 1f, angle[i], baseAlpha[i]);
                    } else {
                        int c = ContrastGuard.withAlpha(palette[pIdx], baseAlpha[i]);
                        canvas.save();
                        canvas.translate(drawX, py[i]);
                        canvas.rotate(angle[i]);
                        ctx.stroke.setColor(c);
                        ctx.stroke.setStrokeWidth(Math.max(0.85f, r * 0.22f));
                        for (int k = 0; k < 3; k++) {
                            double a = Math.toRadians(k * 60.0);
                            float dx = (float) Math.cos(a) * r;
                            float dy = (float) Math.sin(a) * r;
                            canvas.drawLine(-dx, -dy, dx, dy, ctx.stroke);
                        }
                        canvas.restore();
                    }
                } else {
                    AtmosphereSprite sp = nearSprites != null ? nearSprites[pIdx] : null;
                    if (sp != null && sp.isValid()) {
                        sp.draw(canvas, ctx.sprite, ctx.matrix, drawX, py[i], r, 1f, angle[i], baseAlpha[i]);
                    } else {
                        int c = ContrastGuard.withAlpha(palette[pIdx], baseAlpha[i]);
                        canvas.save();
                        canvas.translate(drawX, py[i]);
                        canvas.rotate(angle[i]);
                        ctx.stroke.setColor(c);
                        ctx.stroke.setStrokeWidth(Math.max(1.0f, Math.min(1.5f * density, r * 0.19f)));
                        AtmosphereVectorPrimitives.drawCrystalSnowflake(canvas, ctx.stroke, 0f, 0f, r);
                        canvas.restore();
                    }
                }
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return activeCount;
    }

    public float getAverageY() {
        if (activeCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < activeCount; i++) sum += py[i];
        return sum / activeCount;
    }
}
