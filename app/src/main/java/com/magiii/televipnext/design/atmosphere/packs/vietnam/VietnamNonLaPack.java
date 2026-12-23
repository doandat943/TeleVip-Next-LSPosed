package com.magiii.televipnext.design.atmosphere.packs.vietnam;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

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
 * Vietnamese Heritage pack: conical Nón Lá with woven bamboo ribs &amp; crimson silk strap,
 * layered emerald bamboo framing lotus blossoms, and 3D fluttering lotus petals.
 */
public final class VietnamNonLaPack {

    private VietnamNonLaPack() {}

    private static LinearGradient nonLaGrad;

    private static LinearGradient getNonLaGradient() {
        if (nonLaGrad == null) {
            nonLaGrad = new LinearGradient(-7f, -6f, 7f, 2f, 0xFFFEF08A, 0xFFD9942A, Shader.TileMode.CLAMP);
        }
        return nonLaGrad;
    }

    private static void drawNonLaHat(Canvas canvas, AtmosphereDrawContext ctx) {
        canvas.rotate(-6f);
        ctx.stroke.setColor(0xFFD62828);
        ctx.stroke.setStrokeWidth(0.75f);
        ctx.path1.reset();
        ctx.path1.moveTo(-4.8f, 0.3f);
        ctx.path1.quadTo(-3.4f, 2.2f, -2.0f, 1.3f);
        ctx.path1.moveTo(4.8f, 0.3f);
        ctx.path1.quadTo(3.4f, 2.2f, 2.0f, 1.3f);
        canvas.drawPath(ctx.path1, ctx.stroke);

        ctx.path2.reset();
        ctx.path2.moveTo(0f, -6.5f);
        ctx.path2.lineTo(7.6f, 0.75f);
        ctx.path2.quadTo(0f, 2.2f, -7.6f, 0.75f);
        ctx.path2.close();
        ctx.fill.setShader(getNonLaGradient());
        canvas.drawPath(ctx.path2, ctx.fill);
        ctx.fill.setShader(null);

        ctx.stroke.setColor(0x99925C16);
        ctx.stroke.setStrokeWidth(0.48f);
        ctx.path1.reset();
        ctx.path1.moveTo(-4.7f, -1.9f);
        ctx.path1.quadTo(0f, -1.0f, 4.7f, -1.9f);
        canvas.drawPath(ctx.path1, ctx.stroke);
        ctx.path1.reset();
        ctx.path1.moveTo(-2.6f, -3.9f);
        ctx.path1.quadTo(0f, -3.3f, 2.6f, -3.9f);
        canvas.drawPath(ctx.path1, ctx.stroke);

        ctx.stroke.setColor(0xFFB46914);
        ctx.stroke.setStrokeWidth(0.68f);
        canvas.drawPath(ctx.path2, ctx.stroke);

        ctx.fill.setColor(0xFFD62828);
        canvas.drawCircle(0f, -2.5f, 1.5f, ctx.fill);
        ctx.fill.setColor(0xFFFDE047);
        AtmosphereVectorPrimitives.drawStar(canvas, ctx.fill, ctx.path1, 0f, -2.5f, 1.15f, 0.50f, 5);
    }

    private static final float[] BAMBOO_LEN_DP = {17f, 14f, 14.5f, 11.5f};
    private static final float[] BAMBOO_OX_DP = {0f, 10f, 4f, 18f};
    private static final float[] BAMBOO_OY_DP = {0f, 2f, 1f, 4f};
    private static final float[] BAMBOO_DEGS = {22f, 44f, 10f, 30f};
    private static final float[] BAMBOO_DEGS_MIRROR = {158f, 136f, 170f, 150f};

    private static void drawBambooCluster(Canvas canvas, float ax, float ay, float d, boolean mirror, boolean light, AtmosphereDrawContext ctx) {
        float dir = mirror ? -1f : 1f;
        int darkLeaf = light ? 0xD415803D : 0xD810B981;
        int brightLeaf = light ? 0xE616A34A : 0xEB34D399;
        float[] degs = mirror ? BAMBOO_DEGS_MIRROR : BAMBOO_DEGS;
        for (int i = 0; i < 4; i++) {
            float len = BAMBOO_LEN_DP[i] * d;
            canvas.save();
            canvas.translate(ax + dir * BAMBOO_OX_DP[i] * d, ay + BAMBOO_OY_DP[i] * d);
            canvas.rotate(degs[i]);
            ctx.path1.reset();
            ctx.path1.moveTo(0f, 0f);
            ctx.path1.quadTo(len * 0.5f, -len * 0.23f, len, 0f);
            ctx.path1.quadTo(len * 0.5f, len * 0.23f, 0f, 0f);
            ctx.path1.close();
            ctx.fill.setColor(i < 2 ? darkLeaf : brightLeaf);
            canvas.drawPath(ctx.path1, ctx.fill);
            canvas.restore();
        }
    }

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return VietnamBackdrops.nonLa();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Full-bleed sunlit conical Nón Lá paired with a layered pink lotus blossom
            ctx.fill.setColor(0x28F43F5E);
            canvas.drawCircle(12f, 12f, 10.2f, ctx.fill);
            canvas.save();
            canvas.translate(12f, 12.6f);
            canvas.scale(1.22f, 1.22f);
            drawNonLaHat(canvas, ctx);
            canvas.restore();
            AtmosphereVectorPrimitives.drawLotusBlossom(
                    canvas, ctx.fill, ctx.stroke, ctx.path1,
                    12f, 19.2f, 5.2f, 0xFFE11D48, 0xFFFB7185, 0xFFFDE047);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            drawNonLaHat(canvas, ctx);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float topY = 1.5f * d;
            float dipMax = Math.min(h * 0.22f, 5.4f * d);
            ctx.stroke.setColor(light ? 0xB8B45309 : 0xCCFBBF24);
            ctx.stroke.setStrokeWidth(1.35f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, topY);
            ctx.path3.quadTo(w * 0.25f, topY + dipMax * 2f, w * 0.5f, topY + 1.2f * d);
            ctx.path3.quadTo(w * 0.75f, topY + dipMax * 2f, w, topY);
            canvas.drawPath(ctx.path3, ctx.stroke);

            drawBambooCluster(canvas, 6f * d, topY + 1.5f * d, d, false, light, ctx);
            drawBambooCluster(canvas, w - 6f * d, topY + 1.5f * d, d, true, light, ctx);

            int count = 7;
            for (int i = 0; i < count; i++) {
                float u = (i + 0.5f) / (float) count;
                float x = u * w;
                float seg = (u * 2f) % 1f;
                float wireY = topY + 4f * dipMax * seg * (1f - seg);
                float sway = (float) Math.sin(tSec * 1.9f + i * 1.15f) * 1.2f * d;
                float pulse = 0.72f + 0.28f * (0.5f + 0.5f * (float) Math.sin(tSec * 2.1f + i * 0.9f));

                ctx.stroke.setColor(light ? 0xCCD62828 : 0xEEF87171);
                ctx.stroke.setStrokeWidth(1.0f * d);
                canvas.drawLine(x, wireY, x + sway * 0.5f, wireY + 2.4f * d, ctx.stroke);
                ctx.fill.setColor(0xFFD62828);
                canvas.drawCircle(x, wireY + 0.4f * d, 1.3f * d, ctx.fill);

                if (i % 2 == 1) {
                    float cy = wireY + 8.8f * d;
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round((light ? 34 : 52) * pulse)));
                    canvas.drawCircle(x + sway, cy - 2.0f * d, 7.6f * d, ctx.glow);
                    canvas.save();
                    canvas.translate(x + sway, cy);
                    canvas.scale(0.98f * d, 0.98f * d);
                    drawNonLaHat(canvas, ctx);
                    canvas.restore();
                } else {
                    float ly = wireY + 7.2f * d;
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF43F5E, Math.round((light ? 32 : 54) * pulse)));
                    canvas.drawCircle(x + sway * 0.6f, ly, 7.2f * d, ctx.glow);
                    AtmosphereVectorPrimitives.drawLotusBlossom(
                            canvas, ctx.fill, ctx.stroke, ctx.path1,
                            x + sway * 0.6f, ly, 4.9f * d,
                            light ? 0xFFE11D48 : 0xFFFB7185,
                            light ? 0xFFFB7185 : 0xFFFFB3C6,
                            0xFFFDE047);
                }
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new FlutterDriftScene(
                    pack.particleColorsLight, pack.particleColorsDark,
                    12f, 0.92f, 5.0f, 3,
                    (c, variant, r, scaleX3d, baseColor, alpha, light, ctx) -> {
                        int col = ContrastGuard.withAlpha(baseColor, alpha);
                        if (variant == 0) {
                            AtmosphereVectorPrimitives.drawLotusBlossom(
                                    c, ctx.fill, null, ctx.path1, 0f, 0f, r * 1.02f,
                                    col, ContrastGuard.withAlpha(0xFFFFB3C6, alpha),
                                    ContrastGuard.withAlpha(0xFFFDE047, Math.min(245, alpha + 25)));
                        } else {
                            ctx.fill.setColor(col);
                            ctx.path1.reset();
                            ctx.path1.moveTo(0f, -r * 1.32f);
                            ctx.path1.cubicTo(r * 0.96f, -r * 0.36f, r * 0.78f, r * 0.78f, 0f, r * 1.12f);
                            ctx.path1.cubicTo(-r * 0.78f, r * 0.78f, -r * 0.96f, -r * 0.36f, 0f, -r * 1.32f);
                            ctx.path1.close();
                            c.drawPath(ctx.path1, ctx.fill);
                            ctx.accent.setColor(ContrastGuard.withAlpha(0xFFFFF1F2, Math.round(alpha * 0.42f)));
                            ctx.path1.reset();
                            ctx.path1.moveTo(0f, -r * 0.82f);
                            ctx.path1.cubicTo(r * 0.36f, -r * 0.18f, r * 0.28f, r * 0.48f, 0f, r * 0.72f);
                            ctx.path1.cubicTo(-r * 0.28f, r * 0.48f, -r * 0.36f, -r * 0.18f, 0f, -r * 0.82f);
                            ctx.path1.close();
                            c.drawPath(ctx.path1, ctx.accent);
                        }
                    });
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                for (int i = -1; i <= 1; i++) {
                    c.save();
                    c.rotate(i * 28f);
                    p.reset();
                    p.moveTo(0f, 12f);
                    p.quadTo(11f, -2f, 0f, -18f);
                    p.quadTo(-11f, -2f, 0f, 12f);
                    c.drawPath(p, fill);
                    c.drawPath(p, stroke);
                    c.restore();
                }
            } else {
                p.reset();
                p.moveTo(0f, -15f);
                p.lineTo(24f, 11f);
                p.quadTo(0f, 17f, -24f, 11f);
                p.close();
                c.drawPath(p, fill);
                c.drawPath(p, stroke);
                c.drawLine(-14f, 0f, 14f, 0f, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_VIETNAM_NON_LA)
            .category(AtmospherePack.Category.VIETNAM)
            .keys(Keys.DesignPackVietnamNonLa, Keys.DesignPackVietnamNonLaDesc, Keys.DesignGreetingVietnamNonLa)
            .accents(0xFFC81E2B, 0xFFFF6B72, 0xFFD97706, 0xFFFBBF24)
            .backdropWash(0x16C81E2B, 0x1EE63946)
            .motion(
                    AtmospherePack.MotionKind.FLUTTER_DRIFT,
                    0.85f,
                    new int[]{0xFFE85D75, 0xFFD97706, 0xFFF48FB1, 0xFFC81E2B},
                    new int[]{0xFFFF8FAB, 0xFFFBBF24, 0xFFFFB3C6, 0xFFFF6B72})
            .renderer(RENDERER)
            .build();
}
