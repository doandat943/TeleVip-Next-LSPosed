package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * 3D fluttering wind-gust particle engine for petals, blossoms, and leaves.
 * Applies shared horizontal wind gusts and per-particle pitch foreshortening ({@code scaleX3d})
 * so petals genuinely tumble through air instead of falling rigidly.
 */
public final class FlutterDriftScene implements AmbientScene {

    public interface GlyphDrawer {
        void draw(
                Canvas canvas,
                int variant,
                float radius,
                float scaleX3d,
                int baseColor,
                int alpha,
                boolean light,
                AtmosphereDrawContext ctx);
    }

    private static final int MAX_ITEMS = 48;

    private final int[] lightPalette;
    private final int[] darkPalette;
    private final float windStrength;
    private final float speedMultiplier;
    private final float baseRadiusDp;
    private final int variantCount;
    private final GlyphDrawer drawer;

    private final float[] px = new float[MAX_ITEMS];
    private final float[] py = new float[MAX_ITEMS];
    private final float[] radius = new float[MAX_ITEMS];
    private final float[] speedY = new float[MAX_ITEMS];
    private final float[] swayAmp = new float[MAX_ITEMS];
    private final float[] swayFreq = new float[MAX_ITEMS];
    private final float[] phase = new float[MAX_ITEMS];
    private final float[] angle = new float[MAX_ITEMS];
    private final float[] rotSpeed = new float[MAX_ITEMS];
    private final float[] pitch = new float[MAX_ITEMS];
    private final float[] pitchSpeed = new float[MAX_ITEMS];
    private final int[] baseAlpha = new int[MAX_ITEMS];
    private final int[] colorIdx = new int[MAX_ITEMS];
    private final int[] variant = new int[MAX_ITEMS];
    private final boolean[] detailed = new boolean[MAX_ITEMS];

    private int activeCount = 0;
    private boolean light = false;
    private AtmosphereSprite[] sprites;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    public FlutterDriftScene(
            int[] lightPalette,
            int[] darkPalette,
            float windStrength,
            float speedMultiplier,
            float baseRadiusDp,
            int variantCount,
            GlyphDrawer drawer) {
        this.lightPalette = lightPalette != null && lightPalette.length > 0 ? lightPalette.clone() : new int[]{0xFFE85D75};
        this.darkPalette = darkPalette != null && darkPalette.length > 0 ? darkPalette.clone() : new int[]{0xFFFF8FAB};
        this.windStrength = windStrength;
        this.speedMultiplier = speedMultiplier;
        this.baseRadiusDp = baseRadiusDp;
        this.variantCount = Math.max(1, variantCount);
        this.drawer = drawer;
    }

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        this.light = light;
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            activeCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        int raw = Math.round(12f + 30f * Math.min(1.2f, effectiveDensity));
        activeCount = Math.max(10, Math.min(compact ? 18 : MAX_ITEMS, raw));

        Random rnd = new Random(seed ^ 0x464C5452L);
        for (int i = 0; i < activeCount; i++) {
            boolean near = (i % 3 != 2); // ~66% crisp 3D fluttering glyphs, ~33% soft far bokeh
            detailed[i] = near;
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            phase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            angle[i] = rnd.nextFloat() * 360f;
            pitch[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            colorIdx[i] = i;
            variant[i] = i % variantCount;

            if (near) {
                radius[i] = (baseRadiusDp * (0.82f + rnd.nextFloat() * 0.56f)) * density;
                speedY[i] = (17f + rnd.nextFloat() * 14f) * speedMultiplier * density;
                swayAmp[i] = (11f + rnd.nextFloat() * 14f) * density;
                swayFreq[i] = 0.72f + rnd.nextFloat() * 0.78f;
                rotSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (18f + rnd.nextFloat() * 32f);
                pitchSpeed[i] = (rnd.nextBoolean() ? 1f : -1f) * (1.25f + rnd.nextFloat() * 1.95f);
                baseAlpha[i] = light ? (150 + rnd.nextInt(60)) : (155 + rnd.nextInt(68));
            } else {
                radius[i] = (1.8f + rnd.nextFloat() * 2.0f) * density;
                speedY[i] = (9f + rnd.nextFloat() * 10f) * speedMultiplier * density;
                swayAmp[i] = (4f + rnd.nextFloat() * 6f) * density;
                swayFreq[i] = 0.45f + rnd.nextFloat() * 0.45f;
                rotSpeed[i] = 0f;
                pitchSpeed[i] = 0f;
                baseAlpha[i] = light ? (68 + rnd.nextInt(44)) : (56 + rnd.nextInt(48));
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
        float gust = (float) Math.sin(tSec * 0.55f) * windStrength * density;
        for (int i = 0; i < activeCount; i++) {
            float depthFactor = detailed[i] ? 1.0f : 0.45f;
            py[i] += speedY[i] * dt;
            px[i] += gust * depthFactor * dt;
            if (detailed[i]) {
                angle[i] = (angle[i] + rotSpeed[i] * dt) % 360f;
                pitch[i] += pitchSpeed[i] * dt;
            }
            if (py[i] > h + margin) {
                py[i] = -margin;
                px[i] = (px[i] + w * 0.31f) % Math.max(1f, w);
            }
            if (px[i] < -margin) px[i] += w + margin * 2f;
            else if (px[i] > w + margin) px[i] -= w + margin * 2f;
        }
    }

    @Override
    public void release() {
        if (sprites != null) {
            for (AtmosphereSprite sp : sprites) {
                if (sp != null) sp.recycle();
            }
            sprites = null;
        }
        spriteDensityKey = -1;
    }

    private void ensureSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        int[] palette = light ? lightPalette : darkPalette;
        if (sprites != null && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        int total = variantCount * palette.length;
        AtmosphereSprite[] built = new AtmosphereSprite[total];
        final float refR = Math.max(8f, baseRadiusDp * 1.4f * density);
        for (int v = 0; v < variantCount; v++) {
            for (int cIdx = 0; cIdx < palette.length; cIdx++) {
                final int fv = v;
                final int color = palette[cIdx];
                built[v * palette.length + cIdx] = AtmosphereSprite.render(refR, 1.65f,
                        (c, r, localCtx) -> drawer.draw(c, fv, r, 1f, color, 255, light, localCtx));
            }
        }
        sprites = built;
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (activeCount <= 0 || drawer == null) return;
        int[] palette = light ? lightPalette : darkPalette;
        float margin = 16f * density;

        // Pass 1: soft far bokeh depth layer
        for (int i = 0; i < activeCount; i++) {
            if (detailed[i]) continue;
            float drawX = px[i] + (float) Math.sin(tSec * swayFreq[i] + phase[i]) * swayAmp[i];
            if (drawX < -margin) drawX += w + margin * 2f;
            else if (drawX > w + margin) drawX -= w + margin * 2f;
            int c = palette[colorIdx[i] % palette.length];
            float r = radius[i];
            ctx.fill.setColor(ContrastGuard.withAlpha(c, Math.round(baseAlpha[i] * 0.35f)));
            canvas.drawCircle(drawX, py[i], r * 1.65f, ctx.fill);
            ctx.fill.setColor(ContrastGuard.withAlpha(c, baseAlpha[i]));
            canvas.drawCircle(drawX, py[i], r * 0.85f, ctx.fill);
        }

        // Pass 2: crisp 3D tumbling petals / leaves via cached sprites
        ensureSprites(density, light);
        for (int i = 0; i < activeCount; i++) {
            if (!detailed[i]) continue;
            float drawX = px[i] + (float) Math.sin(tSec * swayFreq[i] + phase[i]) * swayAmp[i];
            if (drawX < -margin) drawX += w + margin * 2f;
            else if (drawX > w + margin) drawX -= w + margin * 2f;
            int pIdx = colorIdx[i] % palette.length;
            float scaleX3d = 0.28f + 0.72f * Math.abs((float) Math.cos(pitch[i]));
            AtmosphereSprite sp = sprites != null ? sprites[variant[i] * palette.length + pIdx] : null;
            if (sp != null && sp.isValid()) {
                sp.draw(canvas, ctx.sprite, ctx.matrix, drawX, py[i], radius[i], scaleX3d, angle[i], baseAlpha[i]);
            } else {
                int c = palette[pIdx];
                canvas.save();
                canvas.translate(drawX, py[i]);
                canvas.rotate(angle[i]);
                canvas.scale(scaleX3d, 1f);
                drawer.draw(canvas, variant[i], radius[i], scaleX3d, c, baseAlpha[i], light, ctx);
                canvas.restore();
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

    public float getAveragePitch() {
        int n = 0;
        float sum = 0f;
        for (int i = 0; i < activeCount; i++) {
            if (detailed[i]) {
                sum += pitch[i];
                n++;
            }
        }
        return n > 0 ? sum / n : 0f;
    }
}
