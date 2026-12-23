package com.magiii.televipnext.design.atmosphere.core.backdrop;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereSprite;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.atmosphere.core.backdrop.BackdropPrimitives.BaseBackdropScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Full-bleed scenic world backdrops for the 4 Festival Atmosphere packs:
 * Happy New Year (city skyline + sweeping concert spotlights),
 * Christmas (layered snow-capped pines + glowing cozy cabin),
 * Halloween (giant full moon, mist, crooked manor &amp; gnarled branches),
 * and India Diwali (rotating Rangoli mandala + palace domes + warm diya glow).
 */
public final class FestivalBackdrops {

    private FestivalBackdrops() {}

    public static AmbientScene newYear() {
        return new NewYearBackdrop();
    }

    public static AmbientScene christmas() {
        return new ChristmasBackdrop();
    }

    public static AmbientScene halloween() {
        return new HalloweenBackdrop();
    }

    public static AmbientScene diwali() {
        return new DiwaliBackdrop();
    }

    private static final class NewYearBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient horizonGlow;

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFDBEAFE, 0xFFEDE9FE, 0xFFFEF3C7}
                                : new int[]{0xFF060B24, 0xFF172554, 0xFF312E81},
                        new float[]{0f, 0.60f, 1f});
                horizonGlow = BackdropPrimitives.radialGlow(w * 0.5f, h * 0.86f, Math.min(w, h) * 0.65f,
                        light ? 0x66FBBF24 : 0x48F59E0B, 0x00F59E0B);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(horizonGlow);
            canvas.drawCircle(w * 0.5f, h * 0.86f, Math.min(w, h) * 0.65f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);
            BackdropPrimitives.drawSkylineSilhouettes(canvas, ctx.fill, w, h, d,
                    0.96f, 0.20f, light ? 0x801E293B : 0xE6050818);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float sway1 = (float) Math.sin(tSec * 0.55f) * w * 0.22f;
            float sway2 = (float) Math.cos(tSec * 0.48f) * w * 0.22f;
            BackdropPrimitives.drawLightBeam(canvas, ctx,
                    w * 0.26f, h * 0.88f, 10f * d, w * 0.26f + sway1, 0f, 68f * d,
                    light ? 0x222563EB : 0x1CFDE047);
            BackdropPrimitives.drawLightBeam(canvas, ctx,
                    w * 0.74f, h * 0.88f, 10f * d, w * 0.74f - sway2, 0f, 68f * d,
                    light ? 0x20DB2777 : 0x1C38BDF8);

            BackdropPrimitives.drawSkylineWindows(canvas, ctx.fill, w, h, d,
                    0.96f, 0.20f, 0xFFFDE047, 0xFF38BDF8, tSec);
        }
    }

    private static final class ChristmasBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient starGlow;
        private AtmosphereSprite starSprite;
        private boolean starCacheLight;
        private float starCacheD = -1f;
        private static final float[] SNOW_HILL_BACK = {0f, 0.82f, 0.28f, 0.77f, 0.60f, 0.84f, 0.88f, 0.78f, 1f, 0.82f};
        private static final float[] SNOW_HILL_FRONT = {0f, 0.90f, 0.35f, 0.86f, 0.72f, 0.91f, 1f, 0.85f};
        private static final float[] TREE_X = {0.06f, 0.14f, 0.22f, 0.78f, 0.86f, 0.94f};
        private static final float[] TREE_H = {0.13f, 0.18f, 0.12f, 0.14f, 0.19f, 0.13f};

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFDBEAFE, 0xFFECFDF5, 0xFFFFFFFF}
                                : new int[]{0xFF061624, 0xFF0F2C3F, 0xFF17403B},
                        new float[]{0f, 0.62f, 1f});
                starGlow = BackdropPrimitives.radialGlow(w * 0.50f, h * 0.22f, Math.min(w, h) * 0.35f,
                        light ? 0x55FDE047 : 0x44FEF08A, 0x00FEF08A);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(starGlow);
            canvas.drawCircle(w * 0.50f, h * 0.22f, Math.min(w, h) * 0.35f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Snow hills + layered evergreen pine forest silhouette
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, SNOW_HILL_BACK,
                    light ? 0xCCCBD5E1 : 0x661E3A5F);
            int pineCol = light ? 0x6615803D : 0xDD08201B;
            for (int i = 0; i < TREE_X.length; i++) {
                drawPineTree(canvas, ctx, w * TREE_X[i], h * 0.90f, h * TREE_H[i], pineCol,
                        light ? 0xBBFFFFFF : 0x55E0F2FE);
            }
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, SNOW_HILL_FRONT,
                    light ? 0xE6F8FAFC : 0xCC0F2940);

            // Cozy snow-roofed cabin with warm golden glowing windows
            float cx = w * 0.42f;
            float cy = h * 0.89f;
            float cw = 36f * d;
            float ch = 22f * d;
            ctx.fill.setColor(light ? 0x997C2D12 : 0xDD2A1810);
            canvas.drawRect(cx - cw * 0.5f, cy - ch, cx + cw * 0.5f, cy, ctx.fill);
            ctx.path1.reset();
            ctx.path1.moveTo(cx - cw * 0.65f, cy - ch + 2f * d);
            ctx.path1.lineTo(cx, cy - ch - 18f * d);
            ctx.path1.lineTo(cx + cw * 0.65f, cy - ch + 2f * d);
            ctx.path1.close();
            ctx.fill.setColor(light ? 0xAA991B1B : 0xDD3F1515);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.glow.setColor(0x55FBBF24);
            canvas.drawCircle(cx, cy - ch * 0.46f, 18f * d, ctx.glow);
            ctx.fill.setColor(0xFFFDE047);
            canvas.drawRect(cx - 9f * d, cy - ch * 0.68f, cx - 2f * d, cy - ch * 0.25f, ctx.fill);
            canvas.drawRect(cx + 2f * d, cy - ch * 0.68f, cx + 9f * d, cy - ch * 0.25f, ctx.fill);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float tw = 0.75f + 0.25f * (float) Math.sin(tSec * 1.8f);
            float starR = 13f * d;
            if (starSprite == null || !starSprite.isValid() || starCacheLight != light || Math.abs(starCacheD - d) >= 0.001f) {
                release();
                starCacheLight = light;
                starCacheD = d;
                int starCol = light ? 0xFFD97706 : 0xFFFEF08A;
                starSprite = AtmosphereSprite.render(starR, 1.25f, (c, r, localCtx) -> {
                    localCtx.fill.setColor(starCol);
                    AtmosphereVectorPrimitives.drawSparkle4(c, localCtx.fill, localCtx.path1, 0f, 0f, r);
                });
            }
            if (starSprite != null && starSprite.isValid()) {
                starSprite.draw(canvas, ctx.sprite, ctx.matrix, w * 0.50f, h * 0.22f, starR, 1f, 0f, Math.round(165 * tw));
            } else {
                ctx.fill.setColor(ContrastGuard.withAlpha(light ? 0xFFD97706 : 0xFFFEF08A, Math.round(165 * tw)));
                AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, w * 0.50f, h * 0.22f, starR);
            }
        }

        @Override
        public void release() {
            if (starSprite != null) {
                starSprite.recycle();
                starSprite = null;
            }
            starCacheD = -1f;
        }

        private void drawPineTree(Canvas canvas, AtmosphereDrawContext ctx, float x, float baseY, float th, int treeCol, int snowCol) {
            for (int tier = 0; tier < 3; tier++) {
                float u = tier / 3f;
                float topY = baseY - th * (1f - u * 0.36f);
                float botY = baseY - th * (0.48f - u * 0.24f);
                float hw = th * (0.20f + tier * 0.08f);
                ctx.path1.reset();
                ctx.path1.moveTo(x, topY);
                ctx.path1.lineTo(x + hw, botY);
                ctx.path1.lineTo(x - hw, botY);
                ctx.path1.close();
                ctx.fill.setColor(treeCol);
                canvas.drawPath(ctx.path1, ctx.fill);
                ctx.path1.reset();
                ctx.path1.moveTo(x, topY);
                ctx.path1.lineTo(x + hw * 0.48f, topY + (botY - topY) * 0.42f);
                ctx.path1.lineTo(x - hw * 0.48f, topY + (botY - topY) * 0.42f);
                ctx.path1.close();
                ctx.fill.setColor(snowCol);
                canvas.drawPath(ctx.path1, ctx.fill);
            }
        }
    }

    private static final class HalloweenBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient moonGlow;
        private static final float[] HILL = {0f, 0.84f, 0.26f, 0.78f, 0.56f, 0.86f, 0.82f, 0.77f, 1f, 0.85f};

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            float mx = w * 0.28f;
            float my = h * 0.24f;
            float mr = Math.min(w, h) * 0.16f;
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFEDE9FE, 0xFFDDD6FE, 0xFFFED7AA}
                                : new int[]{0xFF100622, 0xFF2E1065, 0xFF7C2D12},
                        new float[]{0f, 0.60f, 1f});
                moonGlow = BackdropPrimitives.radialGlow(mx, my, mr * 2.8f,
                        light ? 0x66A78BFA : 0x66FDE68A, 0x00A78BFA);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(moonGlow);
            canvas.drawCircle(mx, my, mr * 2.8f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            ctx.fill.setColor(light ? 0xDDE9D5FF : 0xFFFDE68A);
            canvas.drawCircle(mx, my, mr, ctx.fill);

            // Hill + crooked spooky manor silhouette with amber lit windows
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, HILL,
                    light ? 0x702E1065 : 0xE60D061A);
            float hx = w * 0.76f;
            float hy = h * 0.80f;
            ctx.fill.setColor(light ? 0x8C2E1065 : 0xF00B0416);
            canvas.drawRect(hx - 24f * d, hy - 28f * d, hx + 24f * d, hy + 20f * d, ctx.fill);
            ctx.path1.reset();
            ctx.path1.moveTo(hx - 28f * d, hy - 28f * d);
            ctx.path1.lineTo(hx, hy - 62f * d);
            ctx.path1.lineTo(hx + 28f * d, hy - 28f * d);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.fill.setColor(0xFFFB923C);
            canvas.drawRect(hx - 8f * d, hy - 20f * d, hx - 2f * d, hy - 10f * d, ctx.fill);
            canvas.drawRect(hx + 4f * d, hy - 20f * d, hx + 10f * d, hy - 10f * d, ctx.fill);

            // Glowing jack-o'-lantern silhouette peeking from left hill
            float px = w * 0.22f;
            float py = h * 0.82f;
            ctx.glow.setColor(0x55FB923C);
            canvas.drawCircle(px, py, 22f * d, ctx.glow);
            ctx.fill.setColor(0xFFEA580C);
            ctx.rect1.set(px - 13f * d, py - 9f * d, px + 13f * d, py + 9f * d);
            canvas.drawOval(ctx.rect1, ctx.fill);
            ctx.fill.setColor(0xFFFEF08A);
            canvas.drawCircle(px - 4.5f * d, py - 1.5f * d, 2.0f * d, ctx.fill);
            canvas.drawCircle(px + 4.5f * d, py - 1.5f * d, 2.0f * d, ctx.fill);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float my = h * 0.24f;
            float mr = Math.min(w, h) * 0.16f;
            float fogDx = (float) Math.sin(tSec * 0.4f) * 16f * d;
            ctx.fill.setColor(light ? 0x3AFFFFFF : 0x26C4B5FD);
            ctx.rect1.set(-20f * d + fogDx, my + mr * 0.35f, w * 0.7f + fogDx, my + mr * 0.72f);
            canvas.drawRoundRect(ctx.rect1, 22f * d, 22f * d, ctx.fill);
        }
    }

    private static final class DiwaliBackdrop extends BaseBackdropScene {
        private static final int[] RING_COLS_LIGHT = {0x38EA580C, 0x38DB2777, 0x389333EA, 0x40D97706};
        private static final int[] RING_COLS_DARK = {0x48F59E0B, 0x44F472B6, 0x40C084FC, 0x4CFDE047};
        private LinearGradient skyShader;
        private AtmosphereSprite rangoliSprite;
        private int rangoliW = -1;
        private int rangoliH = -1;
        private boolean rangoliLight;
        private float rangoliAngle = 0f;

        @Override
        public void step(float dt, float tSec, int w, int h, float density) {
            rangoliAngle = (rangoliAngle + 3.2f * dt) % 360f;
        }

        private void ensureRangoliSprite(int w, int h, boolean light, float rr) {
            if (rangoliSprite != null && rangoliSprite.isValid()
                    && rangoliW == w && rangoliH == h && rangoliLight == light) {
                return;
            }
            release();
            rangoliW = w;
            rangoliH = h;
            rangoliLight = light;
            int[] cols = light ? RING_COLS_LIGHT : RING_COLS_DARK;
            rangoliSprite = AtmosphereSprite.render(rr, 1.05f, 896,
                    (c, r, localCtx) -> drawRangoliGeometry(c, r, cols, localCtx));
        }

        private static void drawRangoliGeometry(
                Canvas canvas, float rr, int[] cols, AtmosphereDrawContext ctx) {
            for (int ring = 0; ring < 3; ring++) {
                ctx.path1.rewind();
                float rad = rr * (1f - ring * 0.24f);
                float cwx = rad * 0.22f;
                float cwy = -rad * 0.65f;
                for (int i = 0; i < 12; i++) {
                    double a = Math.toRadians(i * 30f + ring * 15f);
                    float cos = (float) Math.cos(a);
                    float sin = (float) Math.sin(a);
                    ctx.path1.moveTo(0f, 0f);
                    ctx.path1.quadTo(cwx * cos - cwy * sin, cwx * sin + cwy * cos, rad * sin, -rad * cos);
                    ctx.path1.quadTo(-cwx * cos - cwy * sin, -cwx * sin + cwy * cos, 0f, 0f);
                    ctx.path1.close();
                }
                ctx.fill.setColor(cols[ring]);
                canvas.drawPath(ctx.path1, ctx.fill);
            }
        }

        @Override
        public void release() {
            if (rangoliSprite != null) {
                rangoliSprite.recycle();
                rangoliSprite = null;
            }
            rangoliW = -1;
            rangoliH = -1;
        }

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFFEF3C7, 0xFFFCE7F3, 0xFFFED7AA}
                                : new int[]{0xFF1F0A38, 0xFF6B1D3B, 0xFF9A3412},
                        new float[]{0f, 0.56f, 1f});
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            int domeCol = light ? 0x557C2D12 : 0xCC1E0A2E;
            drawPalaceDome(canvas, ctx, w * 0.14f, h * 0.94f, 36f * d, domeCol);
            drawPalaceDome(canvas, ctx, w * 0.86f, h * 0.94f, 36f * d, domeCol);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float rr = Math.min(w, h) * 0.34f;
            ensureRangoliSprite(w, h, light, rr);
            if (rangoliSprite != null && rangoliSprite.isValid()) {
                rangoliSprite.draw(canvas, ctx.sprite, ctx.matrix, w * 0.5f, h * 0.94f, rr, 1f, rangoliAngle, 255);
            } else {
                int[] cols = light ? RING_COLS_LIGHT : RING_COLS_DARK;
                canvas.save();
                canvas.translate(w * 0.5f, h * 0.94f);
                canvas.rotate(rangoliAngle);
                drawRangoliGeometry(canvas, rr, cols, ctx);
                canvas.restore();
            }

            for (int i = 0; i < 5; i++) {
                float dx = w * (0.14f + i * 0.18f);
                float dy = h * 0.93f;
                float fl = 0.72f + 0.28f * (float) Math.sin(tSec * 4.5f + i * 1.4f);
                ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF59E0B, Math.round((light ? 50 : 72) * fl)));
                canvas.drawCircle(dx, dy - 6f * d, 18f * d, ctx.glow);
                ctx.fill.setColor(0xFFFEF08A);
                canvas.drawCircle(dx, dy - 6f * d, 2.5f * d, ctx.fill);
            }
        }

        private void drawPalaceDome(Canvas canvas, AtmosphereDrawContext ctx, float cx, float baseY, float r, int col) {
            ctx.fill.setColor(col);
            ctx.path1.reset();
            ctx.path1.moveTo(cx - r, baseY);
            ctx.path1.lineTo(cx - r, baseY - r * 0.45f);
            ctx.path1.cubicTo(cx - r * 1.1f, baseY - r * 1.1f, cx - r * 0.2f, baseY - r * 1.35f, cx, baseY - r * 1.65f);
            ctx.path1.cubicTo(cx + r * 0.2f, baseY - r * 1.35f, cx + r * 1.1f, baseY - r * 1.1f, cx + r, baseY - r * 0.45f);
            ctx.path1.lineTo(cx + r, baseY);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);
        }
    }
}
