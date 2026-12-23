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
 * Full-bleed scenic world backdrops for the 3 Vietnamese Atmosphere packs:
 * Nón Lá (Hạ Long / Tràng An karsts, bamboo framing &amp; lotus pond),
 * Tết Cổ Truyền (imperial gold/crimson silk sky, sweeping mai/đào boughs, câu đối đỏ &amp; mái đình),
 * and Trung Thu (giant luminous harvest moon, drifting ink clouds &amp; pagoda ridge).
 */
public final class VietnamBackdrops {

    private VietnamBackdrops() {}

    public static AmbientScene nonLa() {
        return new NonLaBackdrop();
    }

    public static AmbientScene tet() {
        return new TetBackdrop();
    }

    public static AmbientScene midAutumn() {
        return new MidAutumnBackdrop();
    }

    private static final class NonLaBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient sunShader;
        private static final float[] FAR_KARSTS = {
                0f, 0.80f, 0.08f, 0.72f, 0.16f, 0.75f, 0.25f, 0.68f, 0.34f, 0.77f,
                0.44f, 0.71f, 0.56f, 0.78f, 0.66f, 0.67f, 0.76f, 0.74f, 0.88f, 0.69f, 1f, 0.78f
        };
        private static final float[] NEAR_KARSTS = {
                0f, 0.85f, 0.14f, 0.79f, 0.24f, 0.83f, 0.38f, 0.76f, 0.52f, 0.84f,
                0.68f, 0.78f, 0.84f, 0.82f, 1f, 0.77f
        };

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFECFDF5, 0xFFFDF8EC, 0xFFFCE7F3}
                                : new int[]{0xFF071C19, 0xFF0D2D27, 0xFF281722},
                        new float[]{0f, 0.58f, 1f});
                sunShader = BackdropPrimitives.radialGlow(w * 0.52f, h * 0.68f, Math.min(w, h) * 0.42f,
                        light ? 0x66FDE68A : 0x44F59E0B, 0x00FDE68A);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(sunShader);
            canvas.drawCircle(w * 0.52f, h * 0.68f, Math.min(w, h) * 0.42f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Tràng An / Hạ Long limestone karsts + morning mist
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, FAR_KARSTS,
                    light ? 0x380F766E : 0x550F766E);
            ctx.fill.setColor(light ? 0x50FFFFFF : 0x1E99F6E4);
            canvas.drawRect(0f, h * 0.76f, w, h * 0.83f, ctx.fill);
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, NEAR_KARSTS,
                    light ? 0x48065F46 : 0x66064E3B);

            // Tall bamboo framing stalks on both outer edges
            drawBambooStalk(canvas, ctx, w * 0.04f, h, h * 0.66f, 1f, d, light);
            drawBambooStalk(canvas, ctx, w * 0.96f, h, h * 0.58f, -1f, d, light);

            float lotusScale = Math.min(w, h) * 0.055f;
            AtmosphereVectorPrimitives.drawLotusBlossom(canvas, ctx.fill, ctx.stroke, ctx.path1,
                    w * 0.20f, h * 0.93f, lotusScale,
                    light ? 0xCCB81D48 : 0xCCF43F5E, light ? 0xCCFB7185 : 0xCCFDA4AF, 0xFFFDE047);
            AtmosphereVectorPrimitives.drawLotusBlossom(canvas, ctx.fill, ctx.stroke, ctx.path1,
                    w * 0.82f, h * 0.91f, lotusScale * 0.85f,
                    light ? 0xCCE11D48 : 0xCCFB7185, light ? 0xCCFDA4AF : 0xFFFFE4E6, 0xFFFDE047);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float waterY = h * 0.88f;
            ctx.stroke.setColor(ContrastGuard.withAlpha(light ? 0xFF0F766E : 0xFF5EEAD4, light ? 42 : 52));
            ctx.stroke.setStrokeWidth(Math.max(0.8f, 1.0f * d));
            for (int i = 0; i < 4; i++) {
                float ry = waterY + i * 9f * d;
                float dx = (float) Math.sin(tSec * 0.9f + i * 1.4f) * 10f * d;
                canvas.drawLine(w * 0.16f + dx, ry, w * 0.44f + dx, ry, ctx.stroke);
                canvas.drawLine(w * 0.56f - dx, ry + 3f * d, w * 0.86f - dx, ry + 3f * d, ctx.stroke);
            }
        }

        private void drawBambooStalk(
                Canvas canvas, AtmosphereDrawContext ctx, float bx, float by, float stalkH,
                float dir, float d, boolean light) {
            int col = light ? 0x4815803D : 0x5810B981;
            ctx.stroke.setColor(col);
            ctx.stroke.setStrokeWidth(Math.max(2.2f, 3.8f * d));
            float topX = bx + dir * 22f * d;
            float topY = by - stalkH;
            ctx.path1.reset();
            ctx.path1.moveTo(bx, by);
            ctx.path1.quadTo(bx + dir * 6f * d, by - stalkH * 0.5f, topX, topY);
            canvas.drawPath(ctx.path1, ctx.stroke);

            ctx.fill.setColor(col);
            for (int i = 1; i <= 4; i++) {
                float u = i / 4.4f;
                float lx = bx + dir * (6f * u + 16f * u * u) * d;
                float ly = by - stalkH * u;
                canvas.save();
                canvas.translate(lx, ly);
                canvas.rotate(dir > 0 ? -18f + i * 7f : 198f - i * 7f);
                ctx.path2.reset();
                float len = (24f + (i % 2) * 8f) * d;
                ctx.path2.moveTo(0f, 0f);
                ctx.path2.quadTo(len * 0.5f, -len * 0.22f, len, 0f);
                ctx.path2.quadTo(len * 0.5f, len * 0.22f, 0f, 0f);
                ctx.path2.close();
                canvas.drawPath(ctx.path2, ctx.fill);
                canvas.restore();
            }
        }
    }

    private static final class TetBackdrop extends BaseBackdropScene {
        private static final float[] MAI_X = {0.06f, 0.14f, 0.23f, 0.31f, 0.19f};
        private static final float[] MAI_Y = {0.10f, 0.15f, 0.19f, 0.26f, 0.24f};
        private static final float[] DAO_X = {0.94f, 0.86f, 0.77f, 0.69f, 0.81f};
        private static final float[] DAO_Y = {0.10f, 0.15f, 0.19f, 0.26f, 0.24f};
        private LinearGradient skyShader;
        private RadialGradient glowShader;
        private AtmosphereSprite coupletSprite;
        private int coupletCacheW = -1;
        private int coupletCacheH = -1;
        private boolean coupletCacheLight;
        private float coupletCacheD = -1f;

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFFFE4E6, 0xFFFEF3C7, 0xFFFEE2E2}
                                : new int[]{0xFF3B0814, 0xFF6B101E, 0xFF2B0A0C},
                        new float[]{0f, 0.52f, 1f});
                glowShader = BackdropPrimitives.radialGlow(w * 0.5f, h * 0.26f, Math.min(w, h) * 0.55f,
                        light ? 0x66FDE047 : 0x48F59E0B, 0x00F59E0B);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(glowShader);
            canvas.drawCircle(w * 0.5f, h * 0.26f, Math.min(w, h) * 0.55f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Sweeping Cành Mai vàng (left) & Cành Đào hồng (right) curving deeply along top corners
            int woodCol = light ? 0x885C3317 : 0x99A36E48;
            ctx.stroke.setColor(woodCol);
            ctx.stroke.setStrokeWidth(Math.max(2.2f, 3.6f * d));
            ctx.path3.reset();
            ctx.path3.moveTo(-4f * d, h * 0.06f);
            ctx.path3.cubicTo(w * 0.16f, h * 0.14f, w * 0.26f, h * 0.18f, w * 0.36f, h * 0.28f);
            ctx.path3.moveTo(w + 4f * d, h * 0.06f);
            ctx.path3.cubicTo(w * 0.84f, h * 0.14f, w * 0.74f, h * 0.18f, w * 0.64f, h * 0.28f);
            canvas.drawPath(ctx.path3, ctx.stroke);

            float br = Math.min(w, h) * 0.042f;
            for (int i = 0; i < MAI_X.length; i++) {
                float s = br * (0.78f + (i % 3) * 0.16f);
                AtmosphereVectorPrimitives.drawSculptedBlossom(canvas, ctx.fill, ctx.accent, ctx.path1,
                        w * MAI_X[i], h * MAI_Y[i], s,
                        0xDDFACC15, 0xFFFEF08A, 0xFFD62828, false);
            }
            for (int i = 0; i < DAO_X.length; i++) {
                float s = br * (0.78f + (i % 3) * 0.16f);
                AtmosphereVectorPrimitives.drawSculptedBlossom(canvas, ctx.fill, ctx.accent, ctx.path1,
                        w * DAO_X[i], h * DAO_Y[i], s,
                        light ? 0xCCF472B6 : 0xDDF9A8D4, 0xFFFCE7F3, 0xFF9D174D, false);
            }

            // Upturned traditional Vietnamese mái đình roofline along bottom edge
            float roofY = h * 0.90f;
            ctx.fill.setColor(light ? 0x557F1D1D : 0x781A0508);
            ctx.path1.reset();
            ctx.path1.moveTo(0f, h);
            ctx.path1.lineTo(0f, roofY + 12f * d);
            ctx.path1.quadTo(w * 0.10f, roofY + 10f * d, w * 0.14f, roofY - 12f * d);
            ctx.path1.quadTo(w * 0.25f, roofY + 2f * d, w * 0.50f, roofY - 4f * d);
            ctx.path1.quadTo(w * 0.75f, roofY + 2f * d, w * 0.86f, roofY - 12f * d);
            ctx.path1.quadTo(w * 0.90f, roofY + 10f * d, w, roofY + 12f * d);
            ctx.path1.lineTo(w, h);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);

            // Plump Bánh Chưng xanh peeking at lower-right corner & glowing red lantern left
            AtmosphereVectorPrimitives.drawBanhChung(canvas, ctx.fill, ctx.stroke, ctx.path1, ctx.rect1,
                    w * 0.84f, h * 0.94f, Math.min(w, h) * 0.056f, true);
            ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF59E0B, light ? 44 : 66));
            canvas.drawCircle(w * 0.18f, roofY + 4f * d, 26f * d, ctx.glow);
            ctx.fill.setColor(0xFFD62828);
            ctx.rect1.set(w * 0.18f - 10f * d, roofY - 7f * d, w * 0.18f + 10f * d, roofY + 14f * d);
            canvas.drawOval(ctx.rect1, ctx.fill);
            ctx.stroke.setColor(0xFFFDE047);
            ctx.stroke.setStrokeWidth(Math.max(0.8f, 1.0f * d));
            canvas.drawLine(w * 0.18f, roofY - 6f * d, w * 0.18f, roofY + 13f * d, ctx.stroke);
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float scrollW = Math.min(w * 0.068f, 26f * d);
            float scrollH = Math.min(h * 0.28f, 180f * d);
            float scrollTop = h * 0.31f;
            float sway = (float) Math.sin(tSec * 1.1f) * 2.0f * d;
            int padX = (int) Math.ceil(3f * d);
            int padY = (int) Math.ceil(4f * d);
            ensureCoupletSprite(w, h, d, light, scrollW, scrollH, padX, padY);
            if (coupletSprite != null && coupletSprite.isValid()) {
                coupletSprite.drawAt(canvas, ctx.sprite, w * 0.012f + sway * 0.4f - padX, scrollTop - padY, 255);
                coupletSprite.drawAt(canvas, ctx.sprite, w * 0.988f - scrollW - sway * 0.4f - padX, scrollTop - padY, 255);
                return;
            }
            drawCoupletScroll(canvas, ctx, w * 0.012f + sway * 0.4f, scrollTop, scrollW, scrollH, d);
            drawCoupletScroll(canvas, ctx, w * 0.988f - scrollW - sway * 0.4f, scrollTop, scrollW, scrollH, d);
        }

        private void ensureCoupletSprite(
                int w, int h, float d, boolean light, float scrollW, float scrollH, int padX, int padY) {
            if (coupletCacheW == w && coupletCacheH == h && coupletCacheLight == light
                    && Math.abs(coupletCacheD - d) < 0.001f
                    && coupletSprite != null && coupletSprite.isValid()) {
                return;
            }
            release();
            coupletCacheW = w;
            coupletCacheH = h;
            coupletCacheLight = light;
            coupletCacheD = d;
            int bw = (int) Math.ceil(scrollW) + padX * 2;
            int bh = (int) Math.ceil(scrollH) + padY * 2;
            coupletSprite = AtmosphereSprite.renderRect(bw, bh,
                    (c, cw, ch, localCtx) -> drawCoupletScroll(c, localCtx, padX, padY, scrollW, scrollH, d));
        }

        @Override
        public void release() {
            if (coupletSprite != null) {
                coupletSprite.recycle();
                coupletSprite = null;
            }
            coupletCacheW = -1;
            coupletCacheH = -1;
            coupletCacheD = -1f;
        }

        private void drawCoupletScroll(
                Canvas canvas, AtmosphereDrawContext ctx, float x, float y, float w, float h, float d) {
            ctx.rect1.set(x, y, x + w, y + h);
            ctx.fill.setColor(0xCC991B1B);
            canvas.drawRoundRect(ctx.rect1, 2.5f * d, 2.5f * d, ctx.fill);
            ctx.stroke.setColor(0xCCFACC15);
            ctx.stroke.setStrokeWidth(Math.max(0.9f, 1.1f * d));
            canvas.drawRoundRect(ctx.rect1, 2.5f * d, 2.5f * d, ctx.stroke);
            // Gold dowel caps
            ctx.fill.setColor(0xFFF59E0B);
            canvas.drawRect(x - 2f * d, y - 2.5f * d, x + w + 2f * d, y + 1.5f * d, ctx.fill);
            canvas.drawRect(x - 2f * d, y + h - 1.5f * d, x + w + 2f * d, y + h + 2.5f * d, ctx.fill);
            // Decorative gold calligraphic diamond motifs down the scroll
            for (int i = 0; i < 4; i++) {
                float cy = y + h * (0.20f + i * 0.20f);
                AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, x + w * 0.5f, cy, w * 0.24f);
            }
        }
    }

    private static final class MidAutumnBackdrop extends BaseBackdropScene {
        private LinearGradient skyShader;
        private RadialGradient moonHaloShader;
        private static final float[] HILLS = {
                0f, 0.86f, 0.22f, 0.78f, 0.45f, 0.85f, 0.68f, 0.76f, 0.88f, 0.83f, 1f, 0.79f
        };

        @Override
        public void drawStatic(Canvas canvas, int w, int h, float d, boolean light, AtmosphereDrawContext ctx) {
            float moonX = w * 0.74f;
            float moonY = h * 0.24f;
            float moonR = Math.min(w, h) * 0.17f;

            if (needsShaderRebuild(w, h, light)) {
                skyShader = BackdropPrimitives.verticalSky(h,
                        light ? new int[]{0xFFDBEAFE, 0xFFE0E7FF, 0xFFFEF3C7}
                                : new int[]{0xFF0A0F2E, 0xFF1E2252, 0xFF3F2848},
                        new float[]{0f, 0.62f, 1f});
                moonHaloShader = BackdropPrimitives.radialGlow(moonX, moonY, moonR * 2.8f,
                        light ? 0x88FDE047 : 0x66FDE047, 0x00FDE047);
                markShadersBuilt(w, h, light);
            }
            ctx.fill.setShader(skyShader);
            canvas.drawRect(0f, 0f, w, h, ctx.fill);
            ctx.fill.setShader(moonHaloShader);
            canvas.drawCircle(moonX, moonY, moonR * 2.8f, ctx.fill);
            BackdropPrimitives.clearShader(ctx);

            // Colossal luminous harvest full moon
            ctx.fill.setColor(light ? 0xFFFDE047 : 0xFFFEF08A);
            canvas.drawCircle(moonX, moonY, moonR, ctx.fill);
            ctx.fill.setColor(light ? 0x1AF59E0B : 0x1CD97706);
            canvas.drawCircle(moonX - moonR * 0.25f, moonY - moonR * 0.18f, moonR * 0.26f, ctx.fill);
            canvas.drawCircle(moonX + moonR * 0.28f, moonY + moonR * 0.22f, moonR * 0.18f, ctx.fill);

            // Distant rolling hills + tiered pagoda silhouette
            BackdropPrimitives.drawRidge(canvas, ctx.fill, ctx.path1, w, h, HILLS,
                    light ? 0x55312E81 : 0xCC090D24);
            float px = w * 0.24f;
            float py = h * 0.80f;
            ctx.fill.setColor(light ? 0x78312E81 : 0xEE070A1C);
            for (int tier = 0; tier < 3; tier++) {
                float tw = (34f - tier * 7f) * d;
                float ty = py - tier * 12f * d;
                ctx.path1.reset();
                ctx.path1.moveTo(px - tw, ty);
                ctx.path1.quadTo(px - tw * 0.4f, ty - 7f * d, px, ty - 10f * d);
                ctx.path1.quadTo(px + tw * 0.4f, ty - 7f * d, px + tw, ty);
                ctx.path1.close();
                canvas.drawPath(ctx.path1, ctx.fill);
                canvas.drawRect(px - tw * 0.56f, ty, px + tw * 0.56f, ty + 10f * d, ctx.fill);
            }
        }

        @Override
        public void drawDynamic(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float moonX = w * 0.74f;
            float moonY = h * 0.24f;
            float moonR = Math.min(w, h) * 0.17f;
            float cShift = (float) Math.sin(tSec * 0.35f) * 14f * d;
            ctx.fill.setColor(light ? 0x80FFFFFF : 0x401E293B);
            ctx.rect1.set(moonX - moonR * 1.45f + cShift, moonY + moonR * 0.32f,
                    moonX + moonR * 0.5f + cShift, moonY + moonR * 0.70f);
            canvas.drawRoundRect(ctx.rect1, moonR * 0.2f, moonR * 0.2f, ctx.fill);
        }
    }
}
