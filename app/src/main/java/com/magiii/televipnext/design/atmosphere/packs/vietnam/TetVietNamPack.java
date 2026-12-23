package com.magiii.televipnext.design.atmosphere.packs.vietnam;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereRenderer;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.atmosphere.core.backdrop.VietnamBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.FlutterDriftScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Authentic Vietnamese Tết Cổ Truyền pack:
 * Bánh Chưng xanh lá dong/lá tẻ buộc lạt, phong bao lì xì đỏ vàng, cành mai vàng (left) &amp;
 * cành đào hồng (right) in the header, and 3D fluttering sculpted hoa mai/đào petals + gold sparkles.
 */
public final class TetVietNamPack {

    private static final float[] HEADER_BX_RATIOS = {0.36f, 0.64f};
    private static final float[] HEADER_MAI_X = {0.10f, 0.18f, 0.25f};
    private static final float[] HEADER_MAI_Y = {9.5f, 12.5f, 8.2f};
    private static final float[] HEADER_DAO_X = {0.75f, 0.82f, 0.90f};
    private static final float[] HEADER_DAO_Y = {8.2f, 12.5f, 9.5f};

    private TetVietNamPack() {}

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return VietnamBackdrops.tet();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Full-bleed Bánh Chưng + peeking red lì xì + golden Hoa Mai corner bloom
            canvas.save();
            canvas.rotate(-12f, 17.6f, 8.2f);
            AtmosphereVectorPrimitives.drawLiXiEnvelope(
                    canvas, ctx.fill, ctx.stroke, ctx.path1, ctx.rect1, 17.6f, 9.2f, 4.2f, 5.6f);
            canvas.restore();

            canvas.save();
            canvas.rotate(-6f, 10.6f, 13.6f);
            AtmosphereVectorPrimitives.drawBanhChung(
                    canvas, ctx.fill, ctx.stroke, ctx.path1, ctx.rect1, 10.6f, 13.6f, 6.2f, true);
            canvas.restore();

            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1,
                    17.8f, 17.8f, 4.2f, 0xFFFACC15, 0xFFFEF08A, 0xFFD62828, false);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            canvas.rotate(-7f);
            AtmosphereVectorPrimitives.drawBanhChung(
                    canvas, ctx.fill, ctx.stroke, ctx.path1, ctx.rect1, -0.4f, -2.5f, 4.6f, true);
            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1,
                    4.4f, -5.8f, 2.3f, 0xFFFACC15, 0xFFFEF08A, 0xFFD62828, false);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float topY = 2.0f * d;
            float branchY = Math.min(h * 0.34f, 11.0f * d);
            int woodCol = light ? 0xCC57331D : 0xCC9A6B4A;

            // Glossy lá dong / lá tẻ framing corners
            AtmosphereVectorPrimitives.drawLaDongCluster(canvas, ctx.fill, ctx.stroke, ctx.path1, 2f * d, topY, d, false, light);
            AtmosphereVectorPrimitives.drawLaDongCluster(canvas, ctx.fill, ctx.stroke, ctx.path1, w - 2f * d, topY, d, true, light);

            // Curved Southern Cành Mai (left) & Northern Cành Đào (right) meeting a crimson-gold cord
            ctx.stroke.setColor(woodCol);
            ctx.stroke.setStrokeWidth(1.9f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, topY + 2f * d);
            ctx.path3.cubicTo(w * 0.14f, branchY + 4f * d, w * 0.28f, branchY - 3f * d, w * 0.42f, topY + 4.5f * d);
            ctx.path3.moveTo(w, topY + 2f * d);
            ctx.path3.cubicTo(w * 0.86f, branchY + 4f * d, w * 0.72f, branchY - 3f * d, w * 0.58f, topY + 4.5f * d);
            canvas.drawPath(ctx.path3, ctx.stroke);

            // Gold silk cord spanning center with hanging Bánh Chưng & Lì Xì
            ctx.stroke.setColor(light ? 0xCCD97706 : 0xEEFBBF24);
            ctx.stroke.setStrokeWidth(1.1f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(w * 0.30f, topY + 3.0f * d);
            ctx.path3.quadTo(w * 0.50f, topY + 9.2f * d, w * 0.70f, topY + 3.0f * d);
            canvas.drawPath(ctx.path3, ctx.stroke);

            float swayC = (float) Math.sin(tSec * 1.7f) * 1.1f * d;
            float pulse = 0.76f + 0.24f * (float) Math.sin(tSec * 2.1f);

            // Center crimson phong bao lì xì
            float lx = w * 0.50f + swayC;
            float ly = topY + 13.5f * d;
            ctx.stroke.setColor(0xFFD62828);
            ctx.stroke.setStrokeWidth(0.95f * d);
            canvas.drawLine(w * 0.50f, topY + 6.0f * d, lx, ly - 5.2f * d, ctx.stroke);
            ctx.glow.setColor(ContrastGuard.withAlpha(0xFFEF4444, Math.round((light ? 30 : 54) * pulse)));
            canvas.drawCircle(lx, ly, 8.2f * d, ctx.glow);
            AtmosphereVectorPrimitives.drawLiXiEnvelope(
                    canvas, ctx.fill, ctx.stroke, ctx.path1, ctx.rect1, lx, ly, 4.4f * d, 5.5f * d);
            ctx.stroke.setColor(0xFFFDE047);
            ctx.stroke.setStrokeWidth(0.95f * d);
            canvas.drawLine(lx, ly + 5.5f * d, lx + swayC * 0.4f, ly + 9.0f * d, ctx.stroke);

            // Hanging square Bánh Chưng left & right of center
            for (int i = 0; i < HEADER_BX_RATIOS.length; i++) {
                float sway = (float) Math.sin(tSec * 1.8f + i * 2.1f) * 1.0f * d;
                float bx = w * HEADER_BX_RATIOS[i] + sway;
                float by = topY + 12.2f * d;
                ctx.stroke.setColor(0xFFFEF08A);
                ctx.stroke.setStrokeWidth(0.85f * d);
                canvas.drawLine(w * HEADER_BX_RATIOS[i], topY + 4.8f * d, bx, by - 4.4f * d, ctx.stroke);
                ctx.glow.setColor(ContrastGuard.withAlpha(0xFF22C55E, Math.round((light ? 26 : 42) * pulse)));
                canvas.drawCircle(bx, by, 7.6f * d, ctx.glow);
                AtmosphereVectorPrimitives.drawBanhChung(
                        canvas, ctx.fill, ctx.stroke, ctx.path1, ctx.rect1, bx, by, 4.6f * d, false);
            }

            // Golden Hoa Mai blossoms clustered along left branch
            for (int i = 0; i < HEADER_MAI_X.length; i++) {
                float mx = w * HEADER_MAI_X[i];
                float my = HEADER_MAI_Y[i] * d + (float) Math.sin(tSec * 1.5f + i) * 0.7f * d;
                float mr = (3.8f + (i % 2) * 0.9f) * d;
                ctx.glow.setColor(ContrastGuard.withAlpha(0xFFFACC15, light ? 36 : 54));
                canvas.drawCircle(mx, my, mr * 1.55f, ctx.glow);
                AtmosphereVectorPrimitives.drawSculptedBlossom(
                        canvas, ctx.fill, ctx.accent, ctx.path1, mx, my, mr,
                        0xFFFACC15, 0xFFFEF08A, 0xFFD62828, false);
            }

            // Pink Hoa Đào blossoms clustered along right branch
            for (int i = 0; i < HEADER_DAO_X.length; i++) {
                float dx = w * HEADER_DAO_X[i];
                float dy = HEADER_DAO_Y[i] * d + (float) Math.sin(tSec * 1.6f + i + 1f) * 0.7f * d;
                float dr = (3.8f + (i % 2) * 0.9f) * d;
                ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF472B6, light ? 34 : 52));
                canvas.drawCircle(dx, dy, dr * 1.55f, ctx.glow);
                AtmosphereVectorPrimitives.drawSculptedBlossom(
                        canvas, ctx.fill, ctx.accent, ctx.path1, dx, dy, dr,
                        light ? 0xFFEC4899 : 0xFFF472B6, 0xFFFBCFE8, 0xFF9D174D, false);
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            // Refined 3D fluttering Hoa Mai, Hoa Đào petals & golden Tết sparkle motes (no falling green squares)
            return new FlutterDriftScene(
                    pack.particleColorsLight, pack.particleColorsDark,
                    14f, 0.90f, 5.2f, 5,
                    (c, variant, r, scaleX3d, baseColor, alpha, light, ctx) -> {
                        if (variant == 0) {
                            // Full sculpted golden Hoa Mai blossom
                            AtmosphereVectorPrimitives.drawSculptedBlossom(
                                    c, ctx.fill, ctx.accent, ctx.path1, 0f, 0f, r * 1.05f,
                                    ContrastGuard.withAlpha(light ? 0xFFEAB308 : 0xFFFACC15, alpha),
                                    ContrastGuard.withAlpha(0xFFFEF08A, alpha),
                                    ContrastGuard.withAlpha(0xFFD62828, Math.min(245, alpha + 20)),
                                    false);
                        } else if (variant == 1) {
                            // Full sculpted pink Hoa Đào blossom
                            AtmosphereVectorPrimitives.drawSculptedBlossom(
                                    c, ctx.fill, ctx.accent, ctx.path1, 0f, 0f, r * 1.0f,
                                    ContrastGuard.withAlpha(light ? 0xFFDB2777 : 0xFFF472B6, alpha),
                                    ContrastGuard.withAlpha(0xFFFBCFE8, alpha),
                                    ContrastGuard.withAlpha(0xFF9D174D, Math.min(245, alpha + 20)),
                                    false);
                        } else if (variant == 2 || variant == 3) {
                            // Deterministic golden (2) or pink (3) sculpted petal
                            int pCol = (variant == 2)
                                    ? (light ? 0xFFEAB308 : 0xFFFDE047)
                                    : (light ? 0xFFEC4899 : 0xFFF9A8D4);
                            ctx.fill.setColor(ContrastGuard.withAlpha(pCol, alpha));
                            ctx.path1.rewind();
                            ctx.path1.moveTo(0f, -r * 1.15f);
                            ctx.path1.cubicTo(r * 0.85f, -r * 0.35f, r * 0.72f, r * 0.65f, 0f, r * 1.0f);
                            ctx.path1.cubicTo(-r * 0.72f, r * 0.65f, -r * 0.85f, -r * 0.35f, 0f, -r * 1.15f);
                            ctx.path1.close();
                            c.drawPath(ctx.path1, ctx.fill);
                        } else {
                            // Golden prosperity sparkle dust
                            int gold = light ? 0xFFD97706 : 0xFFFDE047;
                            ctx.glow.setColor(ContrastGuard.withAlpha(gold, Math.round(alpha * 0.28f)));
                            c.drawCircle(0f, 0f, r * 1.3f, ctx.glow);
                            ctx.fill.setColor(ContrastGuard.withAlpha(gold, alpha));
                            AtmosphereVectorPrimitives.drawSparkle4(c, ctx.fill, ctx.path1, 0f, 0f, r * 0.92f);
                        }
                    });
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                c.drawRect(-14f, -14f, 14f, 14f, fill);
                c.drawRect(-14f, -14f, 14f, 14f, stroke);
                c.drawLine(-5f, -14f, -5f, 14f, stroke);
                c.drawLine(5f, -14f, 5f, 14f, stroke);
                c.drawLine(-14f, -5f, 14f, -5f, stroke);
                c.drawLine(-14f, 5f, 14f, 5f, stroke);
            } else {
                for (int i = 0; i < 5; i++) {
                    c.save();
                    c.rotate(i * 72f);
                    p.reset();
                    p.moveTo(0f, -3f);
                    p.cubicTo(8f, -10f, 9f, -20f, 0f, -22f);
                    p.cubicTo(-9f, -20f, -8f, -10f, 0f, -3f);
                    c.drawPath(p, fill);
                    c.drawPath(p, stroke);
                    c.restore();
                }
                c.drawCircle(0f, 0f, 3.2f, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_TET)
            .category(AtmospherePack.Category.VIETNAM)
            .keys(Keys.DesignPackTet, Keys.DesignPackTetDesc, Keys.DesignGreetingTet)
            .accents(0xFFD62828, 0xFFFF5C5C, 0xFF15803D, 0xFFFACC15)
            .backdropWash(0x18D62828, 0x22D62828)
            .motion(
                    AtmospherePack.MotionKind.FLUTTER_DRIFT,
                    0.95f,
                    new int[]{0xFFEAB308, 0xFFEC4899, 0xFFD97706, 0xFFD62828},
                    new int[]{0xFFFDE047, 0xFFF9A8D4, 0xFFFBBF24, 0xFFFF6B6B})
            .renderer(RENDERER)
            .season(com.magiii.televipnext.core.calendar.LunarCalendar::isTetSeason)
            .build();
}
