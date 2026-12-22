package com.magiii.televipnext.design.atmosphere.core.backdrop;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.atmosphere.core.backdrop.BackdropPrimitives.BaseBackdropScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Full-bleed scenic world backdrops for the 5 World Culture Atmosphere packs:
 * Islamic Quran (Mushaf illuminated ogee arch frame + giant rotating Rub el Hizb geometric mandala),
 * Japan Sakura (Mt. Fuji + vermilion Torii gate + sweeping sakura boughs),
 * Korea Autumn (hanok roofline + sweeping maple &amp; ginkgo boughs),
 * Egypt Pharaoh (monumental Giza pyramids + winged solar disc + diagonal sunbeams),
 * and Nordic Aurora (deep arctic sky, fjord reflection lake &amp; glowing horizon).
 */
public final class CultureBackdrops {

    private CultureBackdrops() {}

    public static AmbientScene islamicQuran() {
        return new IslamicQuranBackdrop();
    }

    public static AmbientScene japanSakura() {
        return new JapanSakuraBackdrop();
    }

    public static AmbientScene koreaAutumn() {
        return new KoreaAutumnBackdrop();
    }

    public static AmbientScene egyptPharaoh() {
        return new EgyptPharaohBackdrop();
    }

    public static AmbientScene nordicAurora() {
        return new NordicAuroraBackdrop();
    }

    private static final class IslamicQuranBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient haloShader;
        private float angleDeg = 0f;

        @Override
        public void step(float dt, float tSec, int w, int h, float density) {
            angleDeg = (angleDeg + 2.8f * dt) % 360f;
        }

        @Override
        public void draw(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFFDF8EE, 0xFFECFDF5, 0xFFF7F1E1}
                                : new int[]{0xFF031A16, 0xFF06372E, 0xFF0A241E},
                        new float[]{0f, 0.55f, 1f});
                haloShader = BackdropPrimitives.radialGlow(w * 0.5f, h * 0.52f, Math.min(w, h) * 0.56f,
                        light ? 0x44D97706 : 0x38FBBF24, 0x00FBBF24);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(haloShader);
            canvas.drawCircle(w * 0.5f, h * 0.52f, Math.min(w, h) * 0.56f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            int gold = light ? 0x6EB45309 : 0x80FBBF24;
            int emerald = light ? 0x55047857 : 0x6634D399;

            // Ornate illuminated Mushaf double border + pointed ogee arch framing viewport
            float pad = 10f * d;
            ctx.stroke.setColor(gold);
            ctx.stroke.setStrokeWidth(Math.max(1.2f, 1.5f * d));
            ctx.rect1.set(pad, pad, w - pad, h - pad);
            canvas.drawRoundRect(ctx.rect1, 14f * d, 14f * d, ctx.stroke);
            ctx.stroke.setColor(emerald);
            ctx.stroke.setStrokeWidth(Math.max(0.8f, 0.9f * d));
            ctx.rect1.set(pad + 5f * d, pad + 5f * d, w - pad - 5f * d, h - pad - 5f * d);
            canvas.drawRoundRect(ctx.rect1, 10f * d, 10f * d, ctx.stroke);

            // Grand central interlaced 8/12-point Rub el Hizb geometric mandala (non-figurative)
            float mr = Math.min(w, h) * 0.36f;
            canvas.save();
            canvas.translate(w * 0.5f, h * 0.52f);
            canvas.rotate(angleDeg);
            AtmosphereVectorPrimitives.drawRubElHizb(canvas, ctx.fill, ctx.stroke, ctx.rect1,
                    0f, 0f, mr, 0x00000000, ContrastGuard.withAlpha(gold, light ? 60 : 72), 1.4f * d);
            canvas.rotate(22.5f);
            AtmosphereVectorPrimitives.drawRubElHizb(canvas, ctx.fill, ctx.stroke, ctx.rect1,
                    0f, 0f, mr * 0.78f, 0x00000000, ContrastGuard.withAlpha(emerald, light ? 52 : 68), 1.1f * d);
            canvas.restore();
            ctx.stroke.setColor(ContrastGuard.withAlpha(gold, light ? 44 : 58));
            ctx.stroke.setStrokeWidth(1.0f * d);
            canvas.drawCircle(w * 0.5f, h * 0.52f, mr * 1.02f, ctx.stroke);

            // Warm pierced Fanous glow pools hanging in upper corners
            float pulse = 0.78f + 0.22f * (float) Math.sin(tSec * 1.6f);
            ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF59E0B, Math.round((light ? 34 : 52) * pulse)));
            canvas.drawCircle(w * 0.14f, h * 0.17f, 44f * d, ctx.glow);
            canvas.drawCircle(w * 0.86f, h * 0.17f, 44f * d, ctx.glow);
        }
    }

    private static final class JapanSakuraBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;

        @Override
        public void draw(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFFCE7F3, 0xFFFFF1F2, 0xFFE0F2FE}
                                : new int[]{0xFF1F122A, 0xFF3E1C3D, 0xFF1E293B},
                        new float[]{0f, 0.58f, 1f});
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Snow-capped Mt. Fuji silhouette centered on lower horizon
            float baseY = h * 0.92f;
            float peakX = w * 0.52f;
            float peakY = h * 0.66f;
            ctx.fill.setColor(light ? 0x58475569 : 0xAA1E293B);
            ctx.path1.reset();
            ctx.path1.moveTo(0f, h);
            ctx.path1.lineTo(0f, baseY);
            ctx.path1.quadTo(w * 0.28f, h * 0.82f, peakX - 24f * d, peakY);
            ctx.path1.lineTo(peakX + 24f * d, peakY);
            ctx.path1.quadTo(w * 0.76f, h * 0.82f, w, baseY);
            ctx.path1.lineTo(w, h);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);

            // Snow cap
            ctx.fill.setColor(light ? 0xDDFFFFFF : 0x99F1F5F9);
            ctx.path1.reset();
            ctx.path1.moveTo(peakX - 24f * d, peakY);
            ctx.path1.lineTo(peakX + 24f * d, peakY);
            ctx.path1.lineTo(peakX + 52f * d, peakY + 34f * d);
            ctx.path1.lineTo(peakX + 22f * d, peakY + 26f * d);
            ctx.path1.lineTo(peakX, peakY + 38f * d);
            ctx.path1.lineTo(peakX - 22f * d, peakY + 26f * d);
            ctx.path1.lineTo(peakX - 52f * d, peakY + 34f * d);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);

            // Vermilion Torii gate silhouette in foreground
            float tx = w * 0.22f;
            float ty = h * 0.90f;
            ctx.fill.setColor(light ? 0x99DC2626 : 0xCCBE123C);
            canvas.drawRect(tx - 18f * d, ty - 34f * d, tx - 13f * d, ty + 14f * d, ctx.fill);
            canvas.drawRect(tx + 13f * d, ty - 34f * d, tx + 18f * d, ty + 14f * d, ctx.fill);
            canvas.drawRect(tx - 24f * d, ty - 28f * d, tx + 24f * d, ty - 24f * d, ctx.fill);
            ctx.path1.reset();
            ctx.path1.moveTo(tx - 30f * d, ty - 38f * d);
            ctx.path1.quadTo(tx, ty - 33f * d, tx + 30f * d, ty - 38f * d);
            ctx.path1.lineTo(tx + 28f * d, ty - 32f * d);
            ctx.path1.quadTo(tx, ty - 29f * d, tx - 28f * d, ty - 32f * d);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);

            // Sweeping sakura boughs across upper corners
            ctx.stroke.setColor(light ? 0x886B3A4A : 0x999C6B7C);
            ctx.stroke.setStrokeWidth(Math.max(2.2f, 3.4f * d));
            ctx.path3.reset();
            ctx.path3.moveTo(-4f * d, h * 0.10f);
            ctx.path3.cubicTo(w * 0.18f, h * 0.15f, w * 0.30f, h * 0.12f, w * 0.42f, h * 0.22f);
            ctx.path3.moveTo(w + 4f * d, h * 0.09f);
            ctx.path3.cubicTo(w * 0.80f, h * 0.14f, w * 0.68f, h * 0.22f, w * 0.58f, h * 0.26f);
            canvas.drawPath(ctx.path3, ctx.stroke);

            float br = Math.min(w, h) * 0.044f;
            float[] bx = {0.07f, 0.16f, 0.26f, 0.36f, 0.90f, 0.80f, 0.70f};
            float[] by = {0.11f, 0.14f, 0.13f, 0.20f, 0.12f, 0.16f, 0.22f};
            for (int i = 0; i < bx.length; i++) {
                AtmosphereVectorPrimitives.drawSculptedBlossom(canvas, ctx.fill, ctx.accent, ctx.path1,
                        w * bx[i], h * by[i], br * (0.85f + (i % 3) * 0.14f),
                        i % 2 == 0 ? 0xCCF472B6 : 0xCCF9A8D4, 0xFFFCE7F3, 0xFFDB2777, true);
            }
        }
    }

    private static final class KoreaAutumnBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private static final float[] HILLS = {0f, 0.86f, 0.24f, 0.79f, 0.52f, 0.85f, 0.78f, 0.78f, 1f, 0.84f};

        @Override
        public void draw(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFFFF7ED, 0xFFFEE2E2, 0xFFFEF3C7}
                                : new int[]{0xFF1F0E0A, 0xFF451A03, 0xFF2B0F1A},
                        new float[]{0f, 0.56f, 1f});
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, HILLS,
                    light ? 0x559A3412 : 0xBB1C0A05);

            // Traditional curved Hanok roofline silhouette
            float hx = w * 0.72f;
            float hy = h * 0.82f;
            ctx.fill.setColor(light ? 0x807C2D12 : 0xEE180804);
            ctx.path1.reset();
            ctx.path1.moveTo(hx - 48f * d, hy);
            ctx.path1.quadTo(hx - 24f * d, hy - 22f * d, hx, hy - 22f * d);
            ctx.path1.quadTo(hx + 24f * d, hy - 22f * d, hx + 48f * d, hy);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);
            canvas.drawRect(hx - 32f * d, hy, hx + 32f * d, hy + 24f * d, ctx.fill);

            // Sweeping crimson maple & golden ginkgo boughs in upper corners
            float lr = Math.min(w, h) * 0.048f;
            float[] lx = {0.06f, 0.16f, 0.28f, 0.94f, 0.84f, 0.72f};
            float[] ly = {0.12f, 0.17f, 0.13f, 0.13f, 0.18f, 0.14f};
            for (int i = 0; i < lx.length; i++) {
                canvas.save();
                canvas.translate(w * lx[i], h * ly[i]);
                canvas.rotate(i * 22f - 28f);
                if (i % 2 == 0) {
                    AtmosphereVectorPrimitives.drawMapleLeaf(canvas, ctx.fill, ctx.stroke, ctx.path1,
                            lr, 0xCCDC2626, 0x887C2D12);
                } else {
                    AtmosphereVectorPrimitives.drawGinkgoLeaf(canvas, ctx.fill, ctx.stroke, ctx.path1,
                            lr * 0.95f, 0xCCF59E0B, 0x8892400E);
                }
                canvas.restore();
            }
        }
    }

    private static final class EgyptPharaohBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient sunGlow;
        private static final float[] DUNES = {0f, 0.85f, 0.30f, 0.80f, 0.65f, 0.86f, 1f, 0.81f};

        @Override
        public void draw(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float sunX = w * 0.50f;
            float sunY = h * 0.58f;
            float sunR = Math.min(w, h) * 0.20f;
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFDBEAFE, 0xFFFEF3C7, 0xFFFDE68A}
                                : new int[]{0xFF0B173D, 0xFF1E3A8A, 0xFF92400E},
                        new float[]{0f, 0.55f, 1f});
                sunGlow = BackdropPrimitives.radialGlow(sunX, sunY, sunR * 2.5f,
                        light ? 0x88F59E0B : 0x77FBBF24, 0x00FBBF24);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(sunGlow);
            canvas.drawCircle(sunX, sunY, sunR * 2.5f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Radiant sunbeams fanning diagonally from the solar disc
            for (int i = -2; i <= 2; i++) {
                float dx = i * w * 0.19f;
                BackdropPrimitives.drawLightBeam(canvas, ctx.fill, ctx.path1,
                        sunX, sunY, 8f * d, sunX + dx, 0f, 26f * d,
                        light ? 0x1CD97706 : 0x16FDE68A);
            }

            // Solar disc behind pyramids
            ctx.fill.setColor(light ? 0xCCF59E0B : 0xDDFBBF24);
            canvas.drawCircle(sunX, sunY, sunR, ctx.fill);

            // Monumental twin Giza pyramids
            float pyBase = h * 0.85f;
            drawPyramid(canvas, ctx, w * 0.34f, pyBase, Math.min(w, h) * 0.44f, Math.min(w, h) * 0.30f,
                    light ? 0xCCD97706 : 0xDDB45309, light ? 0xCC92400E : 0xDD78350F);
            drawPyramid(canvas, ctx, w * 0.68f, pyBase, Math.min(w, h) * 0.36f, Math.min(w, h) * 0.24f,
                    light ? 0xCCF59E0B : 0xDDD97706, light ? 0xCCB45309 : 0xDD92400E);

            // Sweeping desert dunes + lapis frieze line
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, DUNES,
                    light ? 0xB8D97706 : 0xDD451A03);
            ctx.stroke.setColor(light ? 0xAA1D4ED8 : 0xAA60A5FA);
            ctx.stroke.setStrokeWidth(Math.max(1.5f, 2.0f * d));
            canvas.drawLine(0f, h * 0.94f, w, h * 0.94f, ctx.stroke);
            ctx.stroke.setColor(0xAAFBBF24);
            canvas.drawLine(0f, h * 0.955f, w, h * 0.955f, ctx.stroke);
        }

        private void drawPyramid(Canvas canvas, AtmosphereDrawContext ctx, float cx, float baseY, float baseW, float ph, int litCol, int shadeCol) {
            ctx.path1.reset();
            ctx.path1.moveTo(cx, baseY - ph);
            ctx.path1.lineTo(cx - baseW * 0.5f, baseY);
            ctx.path1.lineTo(cx + baseW * 0.08f, baseY);
            ctx.path1.close();
            ctx.fill.setColor(litCol);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.path1.reset();
            ctx.path1.moveTo(cx, baseY - ph);
            ctx.path1.lineTo(cx + baseW * 0.08f, baseY);
            ctx.path1.lineTo(cx + baseW * 0.5f, baseY);
            ctx.path1.close();
            ctx.fill.setColor(shadeCol);
            canvas.drawPath(ctx.path1, ctx.fill);
        }
    }

    private static final class NordicAuroraBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private LinearGradient lakeShader;
        private static final float[] FJORD_FAR = {0f, 0.78f, 0.14f, 0.62f, 0.28f, 0.73f, 0.44f, 0.66f, 0.56f, 0.79f, 0.72f, 0.60f, 0.88f, 0.70f, 1f, 0.65f};
        private static final float[] FJORD_NEAR = {0f, 0.83f, 0.20f, 0.71f, 0.38f, 0.84f, 0.64f, 0.74f, 0.82f, 0.82f, 1f, 0.73f};

        @Override
        public void draw(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFCCFBF1, 0xFFE0F2FE, 0xFFE0E7FF}
                                : new int[]{0xFF030B18, 0xFF062133, 0xFF102A43},
                        new float[]{0f, 0.58f, 1f});
                lakeShader = new LinearGradient(0f, h * 0.80f, 0f, h,
                        light ? new int[]{0x660D9488, 0x554F46E5} : new int[]{0x8814B8A6, 0x99312E81},
                        null, android.graphics.Shader.TileMode.CLAMP);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Jagged snow-dusted Nordic fjord peaks
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, FJORD_FAR,
                    light ? 0x500F766E : 0xCC0A1D2D);
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, FJORD_NEAR,
                    light ? 0x70115E59 : 0xEE06121E);

            // Shimmering arctic fjord mirror lake reflecting aurora hues
            float lakeY = h * 0.83f;
            ctx.fill.setShader(lakeShader);
            canvas.drawRect(0f, lakeY, w, h, ctx.fill);
            BackdropPrimitives.clearShader(ctx);
            ctx.stroke.setStrokeWidth(Math.max(0.8f, 1.1f * d));
            for (int i = 0; i < 6; i++) {
                float ry = lakeY + (i + 1) * ((h - lakeY) / 7f);
                float dx = (float) Math.sin(tSec * 1.1f + i * 1.3f) * 14f * d;
                ctx.stroke.setColor(ContrastGuard.withAlpha(light ? 0xFF0D9488 : 0xFF5EEAD4, light ? 52 : 76));
                canvas.drawLine(w * 0.14f + dx, ry, w * 0.86f - dx, ry, ctx.stroke);
            }
        }
    }
}
