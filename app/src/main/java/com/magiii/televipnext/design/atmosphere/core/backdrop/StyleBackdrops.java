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
 * Full-bleed scenic world backdrops for the 4 Fashion &amp; Aesthetic Atmosphere packs:
 * Synth Vaporwave / Cyberpunk (sliced neon sunset, synth skyline, scrolling 3D cyan grid, palm silhouettes &amp; HUD brackets),
 * Gothic Noir (stained-glass rose window, pointed cathedral spires &amp; corner velvet roses),
 * Royal Baroque (gilded corner damask scrollwork, crown crest &amp; chandelier light beams),
 * and Botanical Cottage (sunlit morning meadow, fern/monstera framing &amp; dappled sunbeams).
 */
public final class StyleBackdrops {

    private StyleBackdrops() {}

    public static AmbientScene vaporwave() {
        return new VaporwaveBackdrop();
    }

    public static AmbientScene gothicNoir() {
        return new GothicNoirBackdrop();
    }

    public static AmbientScene royalBaroque() {
        return new RoyalBaroqueBackdrop();
    }

    public static AmbientScene botanicalCottage() {
        return new BotanicalCottageBackdrop();
    }

    /** Flagship unmistakable Cyberpunk / Synthwave / Vaporwave world backdrop. */
    public static final class VaporwaveBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private LinearGradient floorShader;
        private LinearGradient sunShader;
        private RadialGradient sunHaloShader;
        private float gridScroll = 0f;

        private static final float[] SYNTH_MOUNTAINS = {
                0f, 0.56f, 0.08f, 0.49f, 0.16f, 0.54f, 0.25f, 0.47f, 0.36f, 0.55f,
                0.48f, 0.53f, 0.62f, 0.55f, 0.74f, 0.46f, 0.85f, 0.53f, 0.94f, 0.48f, 1f, 0.56f
        };
        private static final float[] SLICE_Y = {0.06f, 0.24f, 0.40f, 0.54f, 0.66f};
        private static final float[] SLICE_H = {0.022f, 0.032f, 0.044f, 0.056f, 0.072f};

        @Override
        public void step(float dt, float tSec, int w, int h, float density) {
            gridScroll = (gridScroll + 0.48f * dt) % 1f;
        }

        public float getGridScroll() {
            return gridScroll;
        }

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            float horizonY = h * 0.60f;
            float sunX = w * 0.50f;
            float sunR = Math.min(w, h) * 0.28f;
            float sunY = horizonY - sunR * 0.18f;

            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(Math.max(1, Math.round(horizonY)),
                        light ? new int[]{0xFFDDD6FE, 0xFFFBCFE8, 0xFFCFFAFE}
                                : new int[]{0xFF07021A, 0xFF2E0854, 0xFF831843},
                        new float[]{0f, 0.58f, 1f});
                floorShader = new LinearGradient(0f, horizonY, 0f, h,
                        light ? new int[]{0xFFECFEFF, 0xFFF5D0FE, 0xFFE0E7FF}
                                : new int[]{0xFF190633, 0xFF0E0426, 0xFF050114},
                        new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                sunShader = new LinearGradient(sunX, sunY - sunR, sunX, sunY + sunR,
                        light ? new int[]{0xFFFDE047, 0xFFFB7185, 0xFFC026D3}
                                : new int[]{0xFFFFEA00, 0xFFFF5E99, 0xFFB517FF},
                        new float[]{0f, 0.54f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                sunHaloShader = BackdropPrimitives.radialGlow(sunX, sunY, sunR * 1.95f,
                        light ? 0x66E879F9 : 0x70FF2EC4, 0x00E879F9);
                markShadersBuilt(w, h, light);
            }

            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, horizonY, ctx.fill);
            ctx.fill.setShader(sunHaloShader);
            canvas.drawCircle(sunX, sunY, sunR * 1.95f, ctx.fill);
            ctx.fill.setShader(sunShader);
            canvas.drawCircle(sunX, sunY, sunR, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            ctx.fill.setColor(light ? 0xFFF5D0FE : 0xFF3E0A4F);
            for (int i = 0; i < SLICE_Y.length; i++) {
                float sy = sunY + sunR * SLICE_Y[i];
                float sh = sunR * SLICE_H[i];
                canvas.drawRect(sunX - sunR * 1.05f, sy, sunX + sunR * 1.05f, sy + sh, ctx.fill);
            }

            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, SYNTH_MOUNTAINS,
                    light ? 0x70581C87 : 0xE614052E);
            BackdropPrimitives.drawSkylineSilhouettes(canvas, ctx.fill, w, h, d,
                    0.60f, 0.14f, light ? 0x804C1D95 : 0xF00B031E);

            ctx.fill.setShader(floorShader);
            canvas.drawRect(0f, horizonY, w, h, ctx.fill);
            BackdropPrimitives.clearShader(ctx);
            BackdropPrimitives.drawPerspectiveGridStatic(canvas, ctx.stroke, w, h, d,
                    horizonY,
                    light ? 0xAA0891B2 : 0xCC22D3EE,
                    light ? 0xFFE11D48 : 0xFFFF2EC4);

            BackdropPrimitives.drawCornerBrackets(canvas, ctx.stroke, w, h, d,
                    10f * d, 20f * d, light ? 0x880891B2 : 0xAA22D3EE);

            float palmH = Math.min(w, h) * 0.42f;
            int trunkCol = light ? 0xB83B0764 : 0xEE080218;
            int rimCol = light ? 0x9906B6D4 : 0xBB22D3EE;
            BackdropPrimitives.drawPalmTree(canvas, ctx.fill, ctx.stroke, ctx.path1,
                    w * 0.04f, h * 0.99f, palmH, 46f * d, d, trunkCol, rimCol);
            BackdropPrimitives.drawPalmTree(canvas, ctx.fill, ctx.stroke, ctx.path1,
                    w * 0.96f, h * 0.99f, palmH * 0.92f, -44f * d, d, trunkCol, rimCol);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float horizonY = h * 0.60f;
            BackdropPrimitives.drawSkylineWindows(canvas, ctx.fill, w, h, d,
                    0.60f, 0.14f,
                    light ? 0xFF06B6D4 : 0xFF22D3EE,
                    light ? 0xFFD946EF : 0xFFF472B6,
                    tSec);
            BackdropPrimitives.drawPerspectiveGridDynamic(canvas, ctx.stroke, w, h, d,
                    horizonY, gridScroll, light ? 0xAA0891B2 : 0xCC22D3EE);

            float scanY = ((tSec * 0.08f) % 1f) * h;
            ctx.stroke.setColor(light ? 0x26C026D3 : 0x2E22D3EE);
            ctx.stroke.setStrokeWidth(Math.max(1.2f, 2.0f * d));
            canvas.drawLine(0f, scanY, w, scanY, ctx.stroke);
        }
    }

    private static final class GothicNoirBackdrop extends BaseBackdropScene {
        private static final float[] SPIRE_X = {0.10f, 0.22f, 0.78f, 0.90f};
        private static final float[] SPIRE_H = {0.20f, 0.14f, 0.16f, 0.22f};
        private LinearGradient skyShader;
        private RadialGradient roseGlow;
        private float angleDeg = 0f;
        private AtmosphereSprite roseSprite;
        private int roseCacheW = -1;
        private int roseCacheH = -1;
        private boolean roseCacheLight;
        private float roseCacheD = -1f;

        @Override
        public void step(float dt, float tSec, int w, int h, float density) {
            angleDeg = (angleDeg + 2.0f * dt) % 360f;
        }

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            float rx = w * 0.50f;
            float ry = h * 0.36f;
            float rr = Math.min(w, h) * 0.34f;
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFE2E8F0, 0xFFF1F5F9, 0xFFFCE7F3}
                                : new int[]{0xFF0A060D, 0xFF230A18, 0xFF140D1A},
                        new float[]{0f, 0.56f, 1f});
                roseGlow = BackdropPrimitives.radialGlow(rx, ry, rr * 1.45f,
                        light ? 0x3A9F1239 : 0x55BE123C, 0x00BE123C);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(roseGlow);
            canvas.drawCircle(rx, ry, rr * 1.45f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            int spireCol = light ? 0x601E293B : 0xEE08050A;
            ctx.fill.setColor(spireCol);
            for (int i = 0; i < SPIRE_X.length; i++) {
                float cx = w * SPIRE_X[i];
                float topY = h - h * SPIRE_H[i];
                ctx.path1.reset();
                ctx.path1.moveTo(cx, topY);
                ctx.path1.lineTo(cx + 22f * d, h);
                ctx.path1.lineTo(cx - 22f * d, h);
                ctx.path1.close();
                canvas.drawPath(ctx.path1, ctx.fill);
            }

            AtmosphereVectorPrimitives.drawLayeredRose(canvas, ctx.fill, ctx.stroke, ctx.path1,
                    w * 0.08f, h * 0.92f, 22f * d, 0xCC881337, 0xCCBE123C, 0xFFFDA4AF);
            AtmosphereVectorPrimitives.drawLayeredRose(canvas, ctx.fill, ctx.stroke, ctx.path1,
                    w * 0.92f, h * 0.92f, 22f * d, 0xCC881337, 0xCCBE123C, 0xFFFDA4AF);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float rx = w * 0.50f;
            float ry = h * 0.36f;
            float rr = Math.min(w, h) * 0.34f;
            ensureRoseSprite(w, h, d, light, rr);
            if (roseSprite != null && roseSprite.isValid()) {
                roseSprite.draw(canvas, ctx.sprite, ctx.matrix, rx, ry, rr, 1f, angleDeg, 255);
                return;
            }
            canvas.save();
            canvas.translate(rx, ry);
            canvas.rotate(angleDeg);
            drawRoseGeometry(canvas, rr, d, light, ctx);
            canvas.restore();
        }

        private void ensureRoseSprite(int w, int h, float d, boolean light, float rr) {
            if (roseCacheW == w && roseCacheH == h && roseCacheLight == light
                    && Math.abs(roseCacheD - d) < 0.001f
                    && roseSprite != null && roseSprite.isValid()) {
                return;
            }
            release();
            roseCacheW = w;
            roseCacheH = h;
            roseCacheLight = light;
            roseCacheD = d;
            roseSprite = AtmosphereSprite.render(rr, 1.05f, 896,
                    (c, r, localCtx) -> drawRoseGeometry(c, r, d * (r / Math.max(1f, rr)), light, localCtx));
        }

        private static void drawRoseGeometry(
                Canvas canvas, float rr, float d, boolean light, AtmosphereDrawContext ctx) {
            int iron = light ? 0x55334155 : 0x8894A3B8;
            int ruby = light ? 0x36881337 : 0x559F1239;
            ctx.stroke.setColor(iron);
            ctx.stroke.setStrokeWidth(Math.max(1.2f, 1.8f * d));
            canvas.drawCircle(0f, 0f, rr, ctx.stroke);
            canvas.drawCircle(0f, 0f, rr * 0.72f, ctx.stroke);
            canvas.drawCircle(0f, 0f, rr * 0.28f, ctx.stroke);
            for (int i = 0; i < 12; i++) {
                double a = Math.toRadians(i * 30.0);
                float cos = (float) Math.cos(a);
                float sin = (float) Math.sin(a);
                canvas.drawLine(cos * rr * 0.28f, sin * rr * 0.28f, cos * rr, sin * rr, ctx.stroke);
                ctx.fill.setColor(i % 2 == 0 ? ruby : (light ? 0x26475569 : 0x36334155));
                canvas.drawCircle(cos * rr * 0.85f, sin * rr * 0.85f, rr * 0.095f, ctx.fill);
            }
        }

        @Override
        public void release() {
            if (roseSprite != null) {
                roseSprite.recycle();
                roseSprite = null;
            }
            roseCacheW = -1;
            roseCacheH = -1;
            roseCacheD = -1f;
        }
    }

    private static final class RoyalBaroqueBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient chandelierGlow;

        @Override
        public boolean isAnimated() {
            return false;
        }

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFFAF5EA, 0xFFFEF3C7, 0xFFF5EBE0}
                                : new int[]{0xFF210A0E, 0xFF3E1216, 0xFF291205},
                        new float[]{0f, 0.50f, 1f});
                chandelierGlow = BackdropPrimitives.radialGlow(w * 0.5f, h * 0.14f, Math.min(w, h) * 0.65f,
                        light ? 0x55FBBF24 : 0x55F59E0B, 0x00F59E0B);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(chandelierGlow);
            canvas.drawCircle(w * 0.5f, h * 0.14f, Math.min(w, h) * 0.65f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Faint diagonal chandelier shafts + subtle diamond damask lattice
            BackdropPrimitives.drawLightBeam(canvas, ctx.fill, ctx.path1,
                    w * 0.5f, 0f, 28f * d, w * 0.5f, h * 0.72f, w * 0.45f,
                    light ? 0x16D97706 : 0x18FDE68A);

            int gold = light ? 0x6EB45309 : 0x80FBBF24;
            ctx.stroke.setColor(ContrastGuard.withAlpha(gold, light ? 26 : 32));
            ctx.stroke.setStrokeWidth(Math.max(0.8f, 0.9f * d));
            float step = 54f * d;
            for (float x = -h; x < w + h; x += step) {
                canvas.drawLine(x, 0f, x + h * 0.5f, h, ctx.stroke);
                canvas.drawLine(x + h * 0.5f, 0f, x, h, ctx.stroke);
            }

            // Ornate gilded Baroque double-frame border + corner filigree brackets
            float pad = 10f * d;
            ctx.stroke.setColor(gold);
            ctx.stroke.setStrokeWidth(Math.max(1.3f, 1.8f * d));
            ctx.rect1.set(pad, pad, w - pad, h - pad);
            canvas.drawRoundRect(ctx.rect1, 10f * d, 10f * d, ctx.stroke);
            BackdropPrimitives.drawCornerBrackets(canvas, ctx.stroke, w, h, d,
                    pad + 5f * d, 28f * d, ContrastGuard.withAlpha(light ? 0xFF991B1B : 0xFFFDE68A, 150));
        }
    }

    private static final class BotanicalCottageBackdrop extends BaseBackdropScene {
        private static final float[] ANGLES_POS = {-28f, -52f, -72f};
        private static final float[] ANGLES_NEG = {-152f, -128f, -108f};
        private LinearGradient skyShader;
        private RadialGradient sunBeam;

        @Override
        public boolean isAnimated() {
            return false;
        }

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFF7FEE7, 0xFFECFCCB, 0xFFFEFCE8}
                                : new int[]{0xFF0A1A14, 0xFF143326, 0xFF1A2E1A},
                        new float[]{0f, 0.56f, 1f});
                sunBeam = BackdropPrimitives.radialGlow(w * 0.18f, h * 0.12f, Math.min(w, h) * 0.7f,
                        light ? 0x55FEF08A : 0x26A3E635, 0x00FEF08A);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(sunBeam);
            canvas.drawCircle(w * 0.18f, h * 0.12f, Math.min(w, h) * 0.7f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Soft morning dappled light rays
            BackdropPrimitives.drawLightBeam(canvas, ctx.fill, ctx.path1,
                    w * 0.12f, 0f, 18f * d, w * 0.45f, h * 0.80f, 70f * d,
                    light ? 0x22FEF08A : 0x10BEF264);
            BackdropPrimitives.drawLightBeam(canvas, ctx.fill, ctx.path1,
                    w * 0.36f, 0f, 14f * d, w * 0.78f, h * 0.72f, 52f * d,
                    light ? 0x1CFEF9C3 : 0x0E86EFAC);

            // Lush layered fern & eucalyptus silhouettes framing lower corners
            int darkSage = light ? 0x523F6212 : 0x80166534;
            int softSage = light ? 0x4265A30D : 0x664D7C0F;
            drawFernCluster(canvas, ctx, w * 0.02f, h * 0.99f, Math.min(w, h) * 0.42f, 1f, d, darkSage, softSage);
            drawFernCluster(canvas, ctx, w * 0.98f, h * 0.99f, Math.min(w, h) * 0.38f, -1f, d, darkSage, softSage);
        }

        private void drawFernCluster(
                Canvas canvas, AtmosphereDrawContext ctx, float bx, float by, float len,
                float dir, float d, int colA, int colB) {
            float[] angles = dir > 0 ? ANGLES_POS : ANGLES_NEG;
            for (int f = 0; f < 3; f++) {
                float fl = len * (f == 1 ? 1.0f : 0.78f);
                canvas.save();
                canvas.translate(bx, by);
                canvas.rotate(angles[f]);
                ctx.stroke.setColor(f == 1 ? colA : colB);
                ctx.stroke.setStrokeWidth(Math.max(1.4f, 2.0f * d));
                canvas.drawLine(0f, 0f, fl, 0f, ctx.stroke);
                ctx.fill.setColor(f == 1 ? colA : colB);
                for (int i = 1; i <= 6; i++) {
                    float px = fl * (i / 7f);
                    float lw = fl * (0.14f - i * 0.012f);
                    ctx.path1.reset();
                    ctx.path1.moveTo(px, 0f);
                    ctx.path1.quadTo(px + lw * 0.5f, -lw * 0.65f, px + lw, -lw * 0.1f);
                    ctx.path1.quadTo(px + lw * 0.45f, -lw * 0.1f, px, 0f);
                    ctx.path1.close();
                    canvas.drawPath(ctx.path1, ctx.fill);
                    ctx.path1.reset();
                    ctx.path1.moveTo(px, 0f);
                    ctx.path1.quadTo(px + lw * 0.5f, lw * 0.65f, px + lw, lw * 0.1f);
                    ctx.path1.quadTo(px + lw * 0.45f, lw * 0.1f, px, 0f);
                    ctx.path1.close();
                    canvas.drawPath(ctx.path1, ctx.fill);
                }
                canvas.restore();
            }
        }
    }
}
