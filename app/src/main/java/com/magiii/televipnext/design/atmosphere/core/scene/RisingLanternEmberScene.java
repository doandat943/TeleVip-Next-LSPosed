package com.magiii.televipnext.design.atmosphere.core.scene;

import android.graphics.Canvas;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.Random;

/**
 * Buoyant upward-rising warm lantern &amp; ember simulation.
 * Used by Mid-Autumn ({@link Style#SKY_LANTERN}) and Diwali ({@link Style#DIYA_EMBER}).
 */
public final class RisingLanternEmberScene implements AmbientScene {

    public enum Style {
        SKY_LANTERN,
        DIYA_EMBER
    }

    private static final int MAX_ITEMS = 34;

    private final Style style;
    private final int[] lightPalette;
    private final int[] darkPalette;

    private final float[] px = new float[MAX_ITEMS];
    private final float[] py = new float[MAX_ITEMS];
    private final float[] radius = new float[MAX_ITEMS];
    private final float[] speedY = new float[MAX_ITEMS];
    private final float[] swayAmp = new float[MAX_ITEMS];
    private final float[] swayFreq = new float[MAX_ITEMS];
    private final float[] phase = new float[MAX_ITEMS];
    private final int[] baseAlpha = new int[MAX_ITEMS];
    private final boolean[] primary = new boolean[MAX_ITEMS];

    private int activeCount = 0;
    private AtmosphereSprite[] primarySprites;
    private AtmosphereSprite[] secondarySprites;
    private int spriteDensityKey = -1;
    private boolean spriteLight = false;

    public RisingLanternEmberScene(Style style, int[] lightPalette, int[] darkPalette) {
        this.style = style != null ? style : Style.SKY_LANTERN;
        this.lightPalette = lightPalette != null && lightPalette.length > 0
                ? lightPalette.clone() : new int[]{0xFFD97706, 0xFFEA580C};
        this.darkPalette = darkPalette != null && darkPalette.length > 0
                ? darkPalette.clone() : new int[]{0xFFFDE047, 0xFFFB923C};
    }

    @Override
    public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
        if (effectiveDensity <= 0.02f || w <= 0 || h <= 0) {
            activeCount = 0;
            return;
        }
        boolean compact = h < density * 180f;
        int raw = style == Style.SKY_LANTERN
                ? Math.round(10f + 16f * Math.min(1.2f, effectiveDensity))
                : Math.round(14f + 20f * Math.min(1.2f, effectiveDensity));
        activeCount = Math.max(8, Math.min(compact ? 14 : MAX_ITEMS, raw));

        Random rnd = new Random(seed ^ (style == Style.SKY_LANTERN ? 0x4C414E54L : 0x44495941L));
        for (int i = 0; i < activeCount; i++) {
            boolean hero = style == Style.SKY_LANTERN ? (i % 2 == 0) : (i % 3 != 2);
            primary[i] = hero;
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            phase[i] = rnd.nextFloat() * (float) (Math.PI * 2.0);
            if (style == Style.SKY_LANTERN) {
                radius[i] = hero ? (5.4f + rnd.nextFloat() * 3.0f) * density : (2.6f + rnd.nextFloat() * 1.8f) * density;
                speedY[i] = (hero ? (12f + rnd.nextFloat() * 10f) : (8f + rnd.nextFloat() * 7f)) * density;
                swayAmp[i] = (8f + rnd.nextFloat() * 9f) * density;
                swayFreq[i] = 0.55f + rnd.nextFloat() * 0.45f;
                baseAlpha[i] = light ? (hero ? 165 + rnd.nextInt(45) : 130 + rnd.nextInt(45))
                        : (hero ? 175 + rnd.nextInt(55) : 140 + rnd.nextInt(55));
            } else {
                radius[i] = hero ? (3.8f + rnd.nextFloat() * 2.4f) * density : (1.7f + rnd.nextFloat() * 1.6f) * density;
                speedY[i] = (hero ? (20f + rnd.nextFloat() * 18f) : (14f + rnd.nextFloat() * 14f)) * density;
                swayAmp[i] = (9f + rnd.nextFloat() * 12f) * density;
                swayFreq[i] = 1.0f + rnd.nextFloat() * 0.9f;
                baseAlpha[i] = light ? (hero ? 160 + rnd.nextInt(55) : 95 + rnd.nextInt(50))
                        : (hero ? 175 + rnd.nextInt(60) : 110 + rnd.nextInt(55));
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
        float margin = 20f * density;
        for (int i = 0; i < activeCount; i++) {
            // Upward thermal buoyancy
            py[i] -= speedY[i] * dt;
            if (py[i] < -margin) {
                py[i] = h + margin;
                px[i] = (px[i] + w * 0.37f) % Math.max(1f, w);
            }
        }
    }

    @Override
    public void release() {
        if (primarySprites != null) {
            for (AtmosphereSprite sp : primarySprites) {
                if (sp != null) sp.recycle();
            }
            primarySprites = null;
        }
        if (secondarySprites != null) {
            for (AtmosphereSprite sp : secondarySprites) {
                if (sp != null) sp.recycle();
            }
            secondarySprites = null;
        }
        spriteDensityKey = -1;
    }

    private void ensureSprites(float density, boolean light) {
        int dKey = Math.round(density * 100f);
        if (primarySprites != null && secondarySprites != null && spriteDensityKey == dKey && spriteLight == light) {
            return;
        }
        release();
        int[] palette = light ? lightPalette : darkPalette;
        AtmosphereSprite[] builtPri = new AtmosphereSprite[palette.length];
        AtmosphereSprite[] builtSec = new AtmosphereSprite[palette.length];
        final float priRefR = Math.max(8f, (style == Style.SKY_LANTERN ? 8.4f : 6.2f) * density);
        final float secRefR = Math.max(8f, (style == Style.SKY_LANTERN ? 4.4f : 3.3f) * density);
        for (int i = 0; i < palette.length; i++) {
            final int col = palette[i] | 0xFF000000;
            if (style == Style.SKY_LANTERN) {
                builtPri[i] = AtmosphereSprite.render(priRefR, 2.2f, (c, r, localCtx) -> {
                    localCtx.glow.setColor(ContrastGuard.withAlpha(col, 51));
                    c.drawCircle(0f, 0f, r * 2.0f, localCtx.glow);
                    localCtx.glow.setColor(ContrastGuard.withAlpha(0xFFFDE047, 66));
                    c.drawCircle(0f, 0f, r * 1.25f, localCtx.glow);
                    localCtx.path1.rewind();
                    localCtx.path1.moveTo(-r * 0.62f, -r * 0.90f);
                    localCtx.path1.lineTo(r * 0.62f, -r * 0.90f);
                    localCtx.path1.lineTo(r * 0.80f, r * 0.68f);
                    localCtx.path1.lineTo(-r * 0.80f, r * 0.68f);
                    localCtx.path1.close();
                    localCtx.fill.setColor(col);
                    c.drawPath(localCtx.path1, localCtx.fill);
                    localCtx.stroke.setColor(ContrastGuard.withAlpha(0xFF9A3412, 115));
                    localCtx.stroke.setStrokeWidth(Math.max(0.7f, r * 0.12f));
                    c.drawPath(localCtx.path1, localCtx.stroke);
                    localCtx.accent.setColor(0xFFFFFBEB);
                    c.drawCircle(0f, r * 0.30f, r * 0.34f, localCtx.accent);
                });
                builtSec[i] = AtmosphereSprite.render(secRefR, 2.0f, (c, r, localCtx) -> {
                    localCtx.glow.setColor(ContrastGuard.withAlpha(col, 61));
                    c.drawCircle(0f, 0f, r * 1.8f, localCtx.glow);
                    localCtx.fill.setColor(col);
                    AtmosphereVectorPrimitives.drawStar(c, localCtx.fill, localCtx.path1, 0f, 0f, r * 1.1f, r * 0.45f, 5);
                });
            } else {
                builtPri[i] = AtmosphereSprite.render(priRefR, 2.15f, (c, r, localCtx) -> {
                    localCtx.glow.setColor(ContrastGuard.withAlpha(0xFFF59E0B, 71));
                    c.drawCircle(0f, 0f, r * 1.95f, localCtx.glow);
                    localCtx.path1.rewind();
                    localCtx.path1.moveTo(0f, -r * 1.38f);
                    localCtx.path1.cubicTo(r * 0.85f, -r * 0.22f, r * 0.72f, r * 0.85f, 0f, r * 1.02f);
                    localCtx.path1.cubicTo(-r * 0.72f, r * 0.85f, -r * 0.85f, -r * 0.22f, 0f, -r * 1.38f);
                    localCtx.path1.close();
                    localCtx.fill.setColor(col);
                    c.drawPath(localCtx.path1, localCtx.fill);
                    localCtx.accent.setColor(0xFFFEF08A);
                    c.drawCircle(0f, r * 0.25f, r * 0.34f, localCtx.accent);
                });
                builtSec[i] = AtmosphereSprite.render(secRefR, 2.15f, (c, r, localCtx) -> {
                    localCtx.glow.setColor(ContrastGuard.withAlpha(col, 89));
                    c.drawCircle(0f, 0f, r * 2.0f, localCtx.glow);
                    localCtx.fill.setColor(0xFFFEF08A);
                    c.drawCircle(0f, 0f, r * 0.65f, localCtx.fill);
                });
            }
        }
        primarySprites = builtPri;
        secondarySprites = builtSec;
        spriteDensityKey = dKey;
        spriteLight = light;
    }

    @Override
    public void draw(Canvas canvas, int w, int h, float density, float tSec, boolean light, AtmosphereDrawContext ctx) {
        if (activeCount <= 0) return;
        int[] palette = light ? lightPalette : darkPalette;
        float margin = 20f * density;
        ensureSprites(density, light);
        for (int i = 0; i < activeCount; i++) {
            float drawX = px[i] + (float) Math.sin(tSec * swayFreq[i] + phase[i]) * swayAmp[i];
            if (drawX < -margin) drawX += w + margin * 2f;
            else if (drawX > w + margin) drawX -= w + margin * 2f;

            float pulse = 0.72f + 0.28f * (float) Math.sin(tSec * (style == Style.DIYA_EMBER ? 4.2f : 2.1f) + phase[i]);
            int alpha = Math.round(baseAlpha[i] * pulse);
            int pIdx = i % palette.length;
            float r = radius[i];

            if (primary[i]) {
                float tilt = (float) Math.cos(tSec * swayFreq[i] + phase[i]) * (style == Style.SKY_LANTERN ? 7f : 10f);
                AtmosphereSprite sp = primarySprites != null ? primarySprites[pIdx] : null;
                if (sp != null && sp.isValid()) {
                    sp.draw(canvas, ctx.sprite, ctx.matrix, drawX, py[i], r, 1f, tilt, alpha);
                    continue;
                }
            } else {
                AtmosphereSprite sp = secondarySprites != null ? secondarySprites[pIdx] : null;
                if (sp != null && sp.isValid()) {
                    sp.draw(canvas, ctx.sprite, ctx.matrix, drawX, py[i], r, 1f, 0f, alpha);
                    continue;
                }
            }

            int c = palette[pIdx];
            if (style == Style.SKY_LANTERN) {
                if (primary[i]) {
                    float tilt = (float) Math.cos(tSec * swayFreq[i] + phase[i]) * 7f;
                    canvas.save();
                    canvas.translate(drawX, py[i]);
                    canvas.rotate(tilt);
                    ctx.glow.setColor(ContrastGuard.withAlpha(c, Math.round(alpha * 0.20f)));
                    canvas.drawCircle(0f, 0f, r * 2.0f, ctx.glow);
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFFDE047, Math.round(alpha * 0.26f)));
                    canvas.drawCircle(0f, 0f, r * 1.25f, ctx.glow);
                    ctx.path1.rewind();
                    ctx.path1.moveTo(-r * 0.62f, -r * 0.90f);
                    ctx.path1.lineTo(r * 0.62f, -r * 0.90f);
                    ctx.path1.lineTo(r * 0.80f, r * 0.68f);
                    ctx.path1.lineTo(-r * 0.80f, r * 0.68f);
                    ctx.path1.close();
                    ctx.fill.setColor(ContrastGuard.withAlpha(c, alpha));
                    canvas.drawPath(ctx.path1, ctx.fill);
                    ctx.stroke.setColor(ContrastGuard.withAlpha(0xFF9A3412, Math.round(alpha * 0.45f)));
                    ctx.stroke.setStrokeWidth(Math.max(0.7f, r * 0.12f));
                    canvas.drawPath(ctx.path1, ctx.stroke);
                    ctx.accent.setColor(ContrastGuard.withAlpha(0xFFFFFBEB, Math.min(245, alpha + 30)));
                    canvas.drawCircle(0f, r * 0.30f, r * 0.34f, ctx.accent);
                    canvas.restore();
                } else {
                    ctx.glow.setColor(ContrastGuard.withAlpha(c, Math.round(alpha * 0.24f)));
                    canvas.drawCircle(drawX, py[i], r * 1.8f, ctx.glow);
                    ctx.fill.setColor(ContrastGuard.withAlpha(c, alpha));
                    AtmosphereVectorPrimitives.drawStar(canvas, ctx.fill, ctx.path1, drawX, py[i], r * 1.1f, r * 0.45f, 5);
                }
            } else {
                if (primary[i]) {
                    float tilt = (float) Math.cos(tSec * swayFreq[i] + phase[i]) * 10f;
                    canvas.save();
                    canvas.translate(drawX, py[i]);
                    canvas.rotate(tilt);
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF59E0B, Math.round(alpha * 0.28f)));
                    canvas.drawCircle(0f, 0f, r * 1.95f, ctx.glow);
                    ctx.path1.rewind();
                    ctx.path1.moveTo(0f, -r * 1.38f);
                    ctx.path1.cubicTo(r * 0.85f, -r * 0.22f, r * 0.72f, r * 0.85f, 0f, r * 1.02f);
                    ctx.path1.cubicTo(-r * 0.72f, r * 0.85f, -r * 0.85f, -r * 0.22f, 0f, -r * 1.38f);
                    ctx.path1.close();
                    ctx.fill.setColor(ContrastGuard.withAlpha(c, alpha));
                    canvas.drawPath(ctx.path1, ctx.fill);
                    ctx.accent.setColor(ContrastGuard.withAlpha(0xFFFEF08A, Math.min(245, alpha + 35)));
                    canvas.drawCircle(0f, r * 0.25f, r * 0.34f, ctx.accent);
                    canvas.restore();
                } else {
                    ctx.glow.setColor(ContrastGuard.withAlpha(c, Math.round(alpha * 0.35f)));
                    canvas.drawCircle(drawX, py[i], r * 2.0f, ctx.glow);
                    ctx.fill.setColor(ContrastGuard.withAlpha(0xFFFEF08A, alpha));
                    canvas.drawCircle(drawX, py[i], r * 0.65f, ctx.fill);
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
