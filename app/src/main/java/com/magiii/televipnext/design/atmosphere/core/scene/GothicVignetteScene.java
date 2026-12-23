package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Counter-flowing atmospheric Gothic Noir scene:
 * subtle top-edge burgundy/charcoal mist, slow 3D tumbling crimson velvet rose petals descending,
 * and antique-silver ash motes + warm faint candle embers rising upward.
 */
public final class GothicVignetteScene implements AmbientScene {

    private static final int MAX_PETALS = 16;
    private static final int MAX_EMBERS = 20;

    private final float[] px = new float[MAX_PETALS];
    private final float[] py = new float[MAX_PETALS];
    private final float[] pr = new float[MAX_PETALS];
    private final float[] pSpd = new float[MAX_PETALS];
    private final float[] pAngle = new float[MAX_PETALS];
    private final float[] pRot = new float[MAX_PETALS];
    private final float[] pPitch = new float[MAX_PETALS];
    private final float[] pPhase = new float[MAX_PETALS];

    private final float[] ex = new float[MAX_EMBERS];
    private final float[] ey = new float[MAX_EMBERS];
    private final float[] er = new float[MAX_EMBERS];
    private final float[] eSpd = new float[MAX_EMBERS];
    private final float[] ePhase = new float[MAX_EMBERS];
    private final boolean[] isSilver = new boolean[MAX_EMBERS];

    private int petalCount = 0;
    private int emberCount = 0;
    private LinearGradient topVeilShader = null;
    private int cachedH = -1;
    private boolean cachedLight = false;
    private AtmosphereSprite rosePetalSprite;
    private AtmosphereSprite silverDiamondSprite;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            petalCount = 0;
            emberCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        petalCount = Math.max(6, Math.min(compact ? 8 : MAX_PETALS, Math.round(6f + 9f * Math.min(1.1f, effectiveDensity))));
        emberCount = Math.max(8, Math.min(compact ? 10 : MAX_EMBERS, Math.round(8f + 11f * Math.min(1.1f, effectiveDensity))));
        Random rnd = new Random(seed ^ 0x474F5448L);
        for (int i = 0; i < petalCount; i++) {
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            pr[i] = (4.8f + rnd.nextFloat() * 2.8f) * density;
            pSpd[i] = (14f + rnd.nextFloat() * 11f) * density;
            pAngle[i] = rnd.nextFloat() * 360f;
            pRot[i] = (rnd.nextBoolean() ? 1f : -1f) * (16f + rnd.nextFloat() * 24f);
            pPitch[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            pPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        }
        for (int i = 0; i < emberCount; i++) {
            ex[i] = rnd.nextFloat() * w;
            ey[i] = rnd.nextFloat() * h;
            isSilver[i] = (i % 2 == 0);
            er[i] = (isSilver[i] ? (2.6f + rnd.nextFloat() * 1.4f) : (1.7f + rnd.nextFloat() * 1.5f)) * density;
            eSpd[i] = (12f + rnd.nextFloat() * 14f) * density;
            ePhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        }
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        for (int i = 0; i < petalCount; i++) {
            px[i] *= sx;
            py[i] *= sy;
        }
        for (int i = 0; i < emberCount; i++) {
            ex[i] *= sx;
            ey[i] *= sy;
        }
        cachedH = -1;
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (dt <= 0f) return;
        float margin = 18f * density;
        for (int i = 0; i < petalCount; i++) {
            py[i] += pSpd[i] * dt; // Descending velvet rose petals
            pAngle[i] = (pAngle[i] + pRot[i] * dt) % 360f;
            pPitch[i] += 1.6f * dt;
            if (py[i] > h + margin) {
                py[i] = -margin;
                px[i] = (px[i] + w * 0.31f) % Math.max(1f, w);
            }
        }
        for (int i = 0; i < emberCount; i++) {
            ey[i] -= eSpd[i] * dt; // Ascending silver dust & candle embers
            if (ey[i] < -margin) {
                ey[i] = h + margin;
                ex[i] = (ex[i] + w * 0.27f) % Math.max(1f, w);
            }
        }
    }

    private void ensureVeil(int h, boolean light) {
        if (topVeilShader != null && cachedH == h && cachedLight == light) return;
        topVeilShader = new LinearGradient(
                0f, 0f, 0f, Math.max(1f, h * 0.28f),
                light ? 0x204C0519 : 0x364C0519,
                0x004C0519,
                Shader.TileMode.CLAMP);
        cachedH = h;
        cachedLight = light;
    }

    @Override
    public void release() {
        if (rosePetalSprite != null) {
            rosePetalSprite.recycle();
            rosePetalSprite = null;
        }
        if (silverDiamondSprite != null) {
            silverDiamondSprite.recycle();
            silverDiamondSprite = null;
        }
        spriteDensityKey = -1;
    }

    private void ensureSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (rosePetalSprite != null && silverDiamondSprite != null
                && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        final float petalRefR = Math.max(8f, 7.6f * density);
        final int petalBase = light ? 0xFF881337 : 0xFFBE123C;
        final int petalAlpha = light ? 175 : 205;
        rosePetalSprite = AtmosphereSprite.render(petalRefR, 1.45f, (c, r, localCtx) -> {
            localCtx.fill.setColor(ContrastGuard.withAlpha(petalBase, petalAlpha));
            localCtx.path1.rewind();
            localCtx.path1.moveTo(0f, -r * 1.24f);
            localCtx.path1.cubicTo(r * 1.0f, -r * 0.45f, r * 0.85f, r * 0.72f, 0f, r * 1.12f);
            localCtx.path1.cubicTo(-r * 0.85f, r * 0.72f, -r * 1.0f, -r * 0.45f, 0f, -r * 1.24f);
            localCtx.path1.close();
            c.drawPath(localCtx.path1, localCtx.fill);
            localCtx.accent.setColor(ContrastGuard.withAlpha(0xFFFDA4AF, light ? 60 : 88));
            c.drawCircle(-r * 0.20f, -r * 0.18f, r * 0.26f, localCtx.accent);
        });
        final float diaRefR = Math.max(8f, 4.0f * density);
        final int silverCol = light ? 0xFF475569 : 0xFFCBD5E1;
        silverDiamondSprite = AtmosphereSprite.render(diaRefR, 1.35f, (c, r, localCtx) -> {
            localCtx.stroke.setColor(silverCol);
            localCtx.stroke.setStrokeWidth(Math.max(0.8f, r * 0.24f));
            localCtx.path1.rewind();
            localCtx.path1.moveTo(0f, -r);
            localCtx.path1.lineTo(r * 0.68f, 0f);
            localCtx.path1.lineTo(0f, r);
            localCtx.path1.lineTo(-r * 0.68f, 0f);
            localCtx.path1.close();
            c.drawPath(localCtx.path1, localCtx.stroke);
        });
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (petalCount <= 0 && emberCount <= 0) return;
        ensureVeil(h, light);
        ensureSprites(density, light);

        // Soft upper burgundy-noir atmospheric mist (ctx.fill retains base alpha = sceneAlpha)
        ctx.fill.setShader(topVeilShader);
        canvas.drawRect(0f, 0f, w, h * 0.28f, ctx.fill);
        ctx.fill.setShader(null);

        // Ascending silver diamonds & faint rose/candle embers
        boolean useDiaSprite = silverDiamondSprite != null && silverDiamondSprite.isValid();
        for (int i = 0; i < emberCount; i++) {
            float sway = (float) Math.sin(tSec * 1.1f + ePhase[i]) * 7f * density;
            float tw = 0.45f + 0.55f * (float) Math.sin(tSec * 2.6f + ePhase[i]);
            float r = er[i];
            if (isSilver[i]) {
                int sAlpha = Math.round((light ? 125 : 175) * tw);
                if (useDiaSprite) {
                    silverDiamondSprite.draw(canvas, ctx.sprite, ctx.matrix, ex[i] + sway, ey[i], r, 1f, 0f, sAlpha);
                } else {
                    ctx.stroke.setColor(ContrastGuard.withAlpha(light ? 0xFF475569 : 0xFFCBD5E1, sAlpha));
                    ctx.stroke.setStrokeWidth(Math.max(0.8f, 0.9f * density));
                    ctx.path1.rewind();
                    ctx.path1.moveTo(ex[i] + sway, ey[i] - r);
                    ctx.path1.lineTo(ex[i] + sway + r * 0.68f, ey[i]);
                    ctx.path1.lineTo(ex[i] + sway, ey[i] + r);
                    ctx.path1.lineTo(ex[i] + sway - r * 0.68f, ey[i]);
                    ctx.path1.close();
                    canvas.drawPath(ctx.path1, ctx.stroke);
                }
            } else {
                int emberCol = light ? 0xFFBE123C : 0xFFFB7185;
                ctx.glow.setColor(ContrastGuard.withAlpha(emberCol, Math.round(45 * tw)));
                canvas.drawCircle(ex[i] + sway, ey[i], r * 2.1f, ctx.glow);
                ctx.fill.setColor(ContrastGuard.withAlpha(0xFFFDE68A, Math.round(165 * tw)));
                canvas.drawCircle(ex[i] + sway, ey[i], r * 0.65f, ctx.fill);
            }
        }

        // Descending 3D tumbling crimson velvet rose petals
        boolean usePetalSprite = rosePetalSprite != null && rosePetalSprite.isValid();
        int petalBase = light ? 0xFF881337 : 0xFFBE123C;
        for (int i = 0; i < petalCount; i++) {
            float sway = (float) Math.sin(tSec * 0.85f + pPhase[i]) * 12f * density;
            float scaleX3d = 0.30f + 0.70f * Math.abs((float) Math.cos(pPitch[i]));
            float r = pr[i];
            if (usePetalSprite) {
                rosePetalSprite.draw(canvas, ctx.sprite, ctx.matrix, px[i] + sway, py[i], r, scaleX3d, pAngle[i], 255);
            } else {
                canvas.save();
                canvas.translate(px[i] + sway, py[i]);
                canvas.rotate(pAngle[i]);
                canvas.scale(scaleX3d, 1f);
                ctx.fill.setColor(ContrastGuard.withAlpha(petalBase, light ? 175 : 205));
                ctx.path1.rewind();
                ctx.path1.moveTo(0f, -r * 1.24f);
                ctx.path1.cubicTo(r * 1.0f, -r * 0.45f, r * 0.85f, r * 0.72f, 0f, r * 1.12f);
                ctx.path1.cubicTo(-r * 0.85f, r * 0.72f, -r * 1.0f, -r * 0.45f, 0f, -r * 1.24f);
                ctx.path1.close();
                canvas.drawPath(ctx.path1, ctx.fill);
                ctx.accent.setColor(ContrastGuard.withAlpha(0xFFFDA4AF, light ? 60 : 88));
                canvas.drawCircle(-r * 0.20f, -r * 0.18f, r * 0.26f, ctx.accent);
                canvas.restore();
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return petalCount + emberCount;
    }

    public float getAverageDescendingY() {
        if (petalCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < petalCount; i++) sum += py[i];
        return sum / petalCount;
    }

    public float getAverageAscendingY() {
        if (emberCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < emberCount; i++) sum += ey[i];
        return sum / emberCount;
    }
}
