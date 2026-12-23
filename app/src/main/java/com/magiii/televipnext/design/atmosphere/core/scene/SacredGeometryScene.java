package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Calm sacred-geometry ambient scene for the Islamic Quran pack.
 * Renders two ultra-subtle, slowly rotating corner Rub el Hizb geometric rosettes paired with
 * gently ascending golden illumination dust motes (strictly non-figurative).
 */
public final class SacredGeometryScene implements AmbientScene {

    private static final int MAX_MOTES = 28;

    private final float[] mx = new float[MAX_MOTES];
    private final float[] my = new float[MAX_MOTES];
    private final float[] mr = new float[MAX_MOTES];
    private final float[] mSpeed = new float[MAX_MOTES];
    private final float[] mPhase = new float[MAX_MOTES];
    private final boolean[] isStar = new boolean[MAX_MOTES];

    private int moteCount = 0;
    private float rosetteAngleDeg = 0f;
    private AtmosphereSprite topRightRosette;
    private AtmosphereSprite bottomLeftRosette;
    private AtmosphereSprite goldStarSprite;
    private AtmosphereSprite emeraldStarSprite;
    private float cachedRosR = -1f;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            moteCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        moteCount = Math.max(8, Math.min(compact ? 12 : MAX_MOTES, Math.round(10f + 16f * Math.min(1.1f, effectiveDensity))));
        Random rnd = new Random(seed ^ 0x51555241L);
        for (int i = 0; i < moteCount; i++) {
            mx[i] = rnd.nextFloat() * w;
            my[i] = rnd.nextFloat() * h;
            isStar[i] = (i % 4 == 0);
            mr[i] = (isStar[i] ? (3.4f + rnd.nextFloat() * 1.8f) : (1.5f + rnd.nextFloat() * 1.7f)) * density;
            mSpeed[i] = (8f + rnd.nextFloat() * 9f) * density;
            mPhase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
        }
        rosetteAngleDeg = 0f;
    }

    @Override
    public void onResize(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0 || oldW <= 0 || oldH <= 0) return;
        float sx = w / (float) oldW;
        float sy = h / (float) oldH;
        for (int i = 0; i < moteCount; i++) {
            mx[i] *= sx;
            my[i] *= sy;
        }
    }

    @Override
    public void step(float dt, float tSec, int w, int h, float density) {
        if (moteCount <= 0 || dt <= 0f) return;
        rosetteAngleDeg = (rosetteAngleDeg + 4.5f * dt) % 360f;
        float margin = 16f * density;
        for (int i = 0; i < moteCount; i++) {
            my[i] -= mSpeed[i] * dt; // Calm ascending illumination dust
            if (my[i] < -margin) {
                my[i] = h + margin;
                mx[i] = (mx[i] + w * 0.29f) % Math.max(1f, w);
            }
        }
    }

    @Override
    public void release() {
        if (topRightRosette != null) { topRightRosette.recycle(); topRightRosette = null; }
        if (bottomLeftRosette != null) { bottomLeftRosette.recycle(); bottomLeftRosette = null; }
        if (goldStarSprite != null) { goldStarSprite.recycle(); goldStarSprite = null; }
        if (emeraldStarSprite != null) { emeraldStarSprite.recycle(); emeraldStarSprite = null; }
        cachedRosR = -1f;
        spriteDensityKey = -1;
    }

    private void ensureSprites(float rosR, float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (topRightRosette != null && bottomLeftRosette != null
                && goldStarSprite != null && emeraldStarSprite != null
                && Math.abs(cachedRosR - rosR) <= 1f && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        final int gold = light ? 0xFFB45309 : 0xFFFDE047;
        final int emerald = light ? 0xFF047857 : 0xFF34D399;
        final float swTop = Math.max(1f, 1.15f * density);
        final float swInner = Math.max(0.85f, 0.95f * density);
        final float swBot = Math.max(0.95f, 1.05f * density);
        topRightRosette = AtmosphereSprite.render(Math.max(12f, rosR), 1.15f, (c, r, localCtx) -> {
            AtmosphereVectorPrimitives.drawRubElHizb(
                    c, localCtx.fill, localCtx.stroke, localCtx.rect1, 0f, 0f, r,
                    0x00000000, gold, swTop);
            c.rotate(22.5f);
            AtmosphereVectorPrimitives.drawRubElHizb(
                    c, localCtx.fill, localCtx.stroke, localCtx.rect1, 0f, 0f, r * 0.68f,
                    0x00000000, ContrastGuard.withAlpha(emerald, 217), swInner);
        });
        bottomLeftRosette = AtmosphereSprite.render(Math.max(12f, rosR * 0.78f), 1.15f, (c, r, localCtx) -> {
            AtmosphereVectorPrimitives.drawRubElHizb(
                    c, localCtx.fill, localCtx.stroke, localCtx.rect1, 0f, 0f, r,
                    0x00000000, ContrastGuard.withAlpha(emerald, 230), swBot);
        });
        final float starRefR = Math.max(8f, 5.2f * density);
        final float swStar = Math.max(0.8f, 0.85f * density);
        goldStarSprite = AtmosphereSprite.render(starRefR, 1.2f, (c, r, localCtx) ->
                AtmosphereVectorPrimitives.drawRubElHizb(
                        c, localCtx.fill, localCtx.stroke, localCtx.rect1, 0f, 0f, r,
                        0x00000000, gold, swStar));
        emeraldStarSprite = AtmosphereSprite.render(starRefR, 1.2f, (c, r, localCtx) ->
                AtmosphereVectorPrimitives.drawRubElHizb(
                        c, localCtx.fill, localCtx.stroke, localCtx.rect1, 0f, 0f, r,
                        0x00000000, emerald, swStar));
        cachedRosR = rosR;
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (moteCount <= 0) return;
        int gold = light ? 0xFFB45309 : 0xFFFDE047;
        int emerald = light ? 0xFF047857 : 0xFF34D399;
        float breathe = 0.72f + 0.28f * (float) Math.sin(tSec * 0.75f);

        // Two slowly rotating corner geometric Rub el Hizb rosettes (never obscure center text)
        float rosR = Math.min(w, h) * (h < density * 180f ? 0.34f : 0.22f);
        int rosAlpha = Math.round((light ? 26 : 36) * breathe);
        ensureSprites(rosR, density, light);

        if (topRightRosette != null && topRightRosette.isValid()) {
            topRightRosette.draw(canvas, ctx.sprite, ctx.matrix,
                    w - rosR * 0.32f, rosR * 0.28f, rosR, 1f, rosetteAngleDeg, rosAlpha);
        } else {
            canvas.save();
            canvas.translate(w - rosR * 0.32f, rosR * 0.28f);
            canvas.rotate(rosetteAngleDeg);
            AtmosphereVectorPrimitives.drawRubElHizb(
                    canvas, ctx.fill, ctx.stroke, ctx.rect1, 0f, 0f, rosR,
                    0x00000000, ContrastGuard.withAlpha(gold, rosAlpha), Math.max(1f, 1.15f * density));
            canvas.rotate(22.5f);
            AtmosphereVectorPrimitives.drawRubElHizb(
                    canvas, ctx.fill, ctx.stroke, ctx.rect1, 0f, 0f, rosR * 0.68f,
                    0x00000000, ContrastGuard.withAlpha(emerald, Math.round(rosAlpha * 0.85f)), Math.max(0.85f, 0.95f * density));
            canvas.restore();
        }

        if (bottomLeftRosette != null && bottomLeftRosette.isValid()) {
            bottomLeftRosette.draw(canvas, ctx.sprite, ctx.matrix,
                    rosR * 0.24f, h - rosR * 0.22f, rosR * 0.78f, 1f, -rosetteAngleDeg * 0.8f, rosAlpha);
        } else {
            canvas.save();
            canvas.translate(rosR * 0.24f, h - rosR * 0.22f);
            canvas.rotate(-rosetteAngleDeg * 0.8f);
            AtmosphereVectorPrimitives.drawRubElHizb(
                    canvas, ctx.fill, ctx.stroke, ctx.rect1, 0f, 0f, rosR * 0.78f,
                    0x00000000, ContrastGuard.withAlpha(emerald, Math.round(rosAlpha * 0.9f)), Math.max(0.95f, 1.05f * density));
            canvas.restore();
        }

        // Calm ascending golden light motes & delicate Rub el Hizb glints
        for (int i = 0; i < moteCount; i++) {
            float sway = (float) Math.sin(tSec * 0.6f + mPhase[i]) * 5f * density;
            float tw = 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.sin(tSec * 1.9f + mPhase[i]));
            int c = (i % 2 == 0) ? gold : emerald;
            int alpha = Math.round((light ? 130 : 170) * tw);
            if (isStar[i]) {
                AtmosphereSprite starSp = (i % 2 == 0) ? goldStarSprite : emeraldStarSprite;
                if (starSp != null && starSp.isValid()) {
                    starSp.draw(canvas, ctx.sprite, ctx.matrix, mx[i] + sway, my[i], mr[i], 1f,
                            rosetteAngleDeg * 2f + i * 18f, alpha);
                } else {
                    canvas.save();
                    canvas.translate(mx[i] + sway, my[i]);
                    canvas.rotate(rosetteAngleDeg * 2f + i * 18f);
                    AtmosphereVectorPrimitives.drawRubElHizb(
                            canvas, ctx.fill, ctx.stroke, ctx.rect1, 0f, 0f, mr[i],
                            0x00000000, ContrastGuard.withAlpha(c, alpha), Math.max(0.8f, 0.85f * density));
                    canvas.restore();
                }
            } else {
                ctx.glow.setColor(ContrastGuard.withAlpha(c, Math.round(alpha * 0.30f)));
                canvas.drawCircle(mx[i] + sway, my[i], mr[i] * 2.1f, ctx.glow);
                ctx.fill.setColor(ContrastGuard.withAlpha(c, alpha));
                canvas.drawCircle(mx[i] + sway, my[i], mr[i] * 0.7f, ctx.fill);
            }
        }
    }

    @Override
    public int getActiveElementCount() {
        return 2 + moteCount;
    }

    public float getRosetteAngleDeg() {
        return rosetteAngleDeg;
    }

    public float getAverageMoteY() {
        if (moteCount == 0) return 0f;
        float sum = 0f;
        for (int i = 0; i < moteCount; i++) sum += my[i];
        return sum / moteCount;
    }
}
