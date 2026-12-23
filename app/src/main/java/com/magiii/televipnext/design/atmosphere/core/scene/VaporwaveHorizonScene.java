package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Retro synthwave / vaporwave ambient scene:
 * translucent horizontal neon scanline wisps drifting downward paired with
 * glowing hollow cyan &amp; magenta wireframe diamonds/triangles floating upward.
 */
public final class VaporwaveHorizonScene implements AmbientScene {

    private static final int MAX_POLYS = 24;
    private static final int SCANLINE_COUNT = 5;

    private final float[] px = new float[MAX_POLYS];
    private final float[] py = new float[MAX_POLYS];
    private final float[] pr = new float[MAX_POLYS];
    private final float[] pSpd = new float[MAX_POLYS];
    private final float[] pAngle = new float[MAX_POLYS];
    private final float[] pRot = new float[MAX_POLYS];
    private final float[] pPhase = new float[MAX_POLYS];
    private final boolean[] isTriangle = new boolean[MAX_POLYS];

    private int polyCount = 0;
    private AtmosphereSprite cyanTri;
    private AtmosphereSprite cyanDia;
    private AtmosphereSprite magentaTri;
    private AtmosphereSprite magentaDia;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            polyCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        polyCount = Math.max(8, Math.min(compact ? 12 : MAX_POLYS, Math.round(10f + 12f * Math.min(1.1f, effectiveDensity))));
        Random rnd = new Random(seed ^ 0x5641504FL);
        for (int i = 0; i < polyCount; i++) {
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            isTriangle[i] = (i % 3 == 0);
            pr[i] = (4.2f + rnd.nextFloat() * 3.0f) * density;
            pSpd[i] = (14f + rnd.nextFloat() * 14f) * density;
            pAngle[i] = rnd.nextFloat() * 360f;
            pRot[i] = (rnd.nextBoolean() ? 1f : -1f) * (14f + rnd.nextFloat() * 22f);
            pPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        }
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        for (int i = 0; i < polyCount; i++) {
            px[i] *= sx;
            py[i] *= sy;
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (polyCount <= 0 || dt <= 0f) return;
        float margin = 20f * density;
        for (int i = 0; i < polyCount; i++) {
            py[i] -= pSpd[i] * dt; // Ascending synth wireframe polygons
            pAngle[i] = (pAngle[i] + pRot[i] * dt) % 360f;
            if (py[i] < -margin) {
                py[i] = h + margin;
                px[i] = (px[i] + w * 0.33f) % Math.max(1f, w);
            }
        }
    }

    @Override
    public void release() {
        if (cyanTri != null) { cyanTri.recycle(); cyanTri = null; }
        if (cyanDia != null) { cyanDia.recycle(); cyanDia = null; }
        if (magentaTri != null) { magentaTri.recycle(); magentaTri = null; }
        if (magentaDia != null) { magentaDia.recycle(); magentaDia = null; }
        spriteDensityKey = -1;
    }

    private void ensureSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (cyanTri != null && cyanDia != null && magentaTri != null && magentaDia != null
                && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        final float refR = Math.max(8f, 7.2f * density);
        final int magenta = light ? 0xFFA21CAF : 0xFFE879F9;
        final int cyan = light ? 0xFF0E7490 : 0xFF22D3EE;
        final float strokeW = Math.max(1.0f, 1.35f * density);
        cyanTri = buildWireSprite(refR, cyan, true, strokeW);
        cyanDia = buildWireSprite(refR, cyan, false, strokeW);
        magentaTri = buildWireSprite(refR, magenta, true, strokeW);
        magentaDia = buildWireSprite(refR, magenta, false, strokeW);
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    private static AtmosphereSprite buildWireSprite(float refR, int col, boolean tri, float strokeW) {
        return AtmosphereSprite.render(refR, 1.60f, (c, r, localCtx) -> {
            localCtx.glow.setColor(ContrastGuard.withAlpha(col, 41));
            c.drawCircle(0f, 0f, r * 1.45f, localCtx.glow);
            localCtx.stroke.setColor(col);
            localCtx.stroke.setStrokeWidth(strokeW);
            localCtx.path1.rewind();
            if (tri) {
                localCtx.path1.moveTo(0f, -r * 1.08f);
                localCtx.path1.lineTo(r * 0.96f, r * 0.72f);
                localCtx.path1.lineTo(-r * 0.96f, r * 0.72f);
            } else {
                localCtx.path1.moveTo(0f, -r * 1.12f);
                localCtx.path1.lineTo(r * 0.88f, 0f);
                localCtx.path1.lineTo(0f, r * 1.12f);
                localCtx.path1.lineTo(-r * 0.88f, 0f);
            }
            localCtx.path1.close();
            c.drawPath(localCtx.path1, localCtx.stroke);
        });
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (polyCount <= 0) return;
        int magenta = light ? 0xFFA21CAF : 0xFFE879F9;
        int cyan = light ? 0xFF0E7490 : 0xFF22D3EE;
        ensureSprites(density, light);

        // Subtle sweeping horizontal neon scanline wisps
        ctx.stroke.setStrokeWidth(Math.max(1.0f, 1.0f * density));
        for (int s = 0; s < SCANLINE_COUNT; s++) {
            float u = ((tSec * 0.06f + s / (float) SCANLINE_COUNT) % 1f);
            float y = u * h;
            int col = (s % 2 == 0) ? cyan : magenta;
            ctx.stroke.setColor(ContrastGuard.withAlpha(col, light ? 20 : 28));
            canvas.drawLine(0f, y, w, y, ctx.stroke);
        }

        // Floating hollow neon wireframes via cached sprites
        for (int i = 0; i < polyCount; i++) {
            float tw = 0.58f + 0.42f * (float) Math.sin(tSec * 2.4f + pPhase[i]);
            boolean isCyan = (i % 2 == 0);
            int alpha = Math.round((light ? 145 : 195) * tw);
            float r = pr[i];
            AtmosphereSprite sp = isCyan
                    ? (isTriangle[i] ? cyanTri : cyanDia)
                    : (isTriangle[i] ? magentaTri : magentaDia);
            if (sp != null && sp.isValid()) {
                sp.draw(canvas, ctx.sprite, ctx.matrix, px[i], py[i], r, 1f, pAngle[i], alpha);
            } else {
                int col = isCyan ? cyan : magenta;
                canvas.save();
                canvas.translate(px[i], py[i]);
                canvas.rotate(pAngle[i]);
                ctx.glow.setColor(ContrastGuard.withAlpha(col, Math.round(alpha * 0.16f)));
                canvas.drawCircle(0f, 0f, r * 1.45f, ctx.glow);
                ctx.stroke.setColor(ContrastGuard.withAlpha(col, alpha));
                ctx.stroke.setStrokeWidth(Math.max(1.0f, 1.35f * density));
                ctx.path1.rewind();
                if (isTriangle[i]) {
                    ctx.path1.moveTo(0f, -r * 1.08f);
                    ctx.path1.lineTo(r * 0.96f, r * 0.72f);
                    ctx.path1.lineTo(-r * 0.96f, r * 0.72f);
                } else {
                    ctx.path1.moveTo(0f, -r * 1.12f);
                    ctx.path1.lineTo(r * 0.88f, 0f);
                    ctx.path1.lineTo(0f, r * 1.12f);
                    ctx.path1.lineTo(-r * 0.88f, 0f);
                }
                ctx.path1.close();
                canvas.drawPath(ctx.path1, ctx.stroke);
                canvas.restore();
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return SCANLINE_COUNT + polyCount;
    }

    public float getAverageY() {
        if (polyCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < polyCount; i++) sum += py[i];
        return sum / polyCount;
    }
}
