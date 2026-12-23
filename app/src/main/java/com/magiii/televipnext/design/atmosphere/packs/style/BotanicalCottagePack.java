package com.magiii.televipnext.design.atmosphere.packs.style;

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
import com.magiii.televipnext.design.atmosphere.core.backdrop.StyleBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.FlutterDriftScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Botanical Cottage pack: eucalyptus &amp; sage sprigs, tiny cream chamomile blossoms,
 * trailing vine header, and gentle 3D drifting botanical leaves.
 */
public final class BotanicalCottagePack {

    private BotanicalCottagePack() {}

    private static final float[] ICON_LX = {8.2f, 11.4f, 14.6f, 10.6f, 14.8f};
    private static final float[] ICON_LY = {15.2f, 11.8f, 8.6f, 16.0f, 13.0f};
    private static final float[] ICON_DEG = {-52f, -46f, -40f, 42f, 38f};
    private static final int[] ICON_COLS = {0xFF4D7C0F, 0xFF65A30D, 0xFF4D7C0F, 0xFF0F766E, 0xFF65A30D};
    private static final float[] TITLE_LX = {-4.2f, -1.8f, 1.8f, 4.2f};
    private static final float[] TITLE_DEG = {-38f, -18f, 18f, 38f};
    private static final int[] TITLE_COLS = {0xFF4D7C0F, 0xFF65A30D, 0xFF4D7C0F, 0xFF65A30D};

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return StyleBackdrops.botanicalCottage();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Graceful arched eucalyptus sprig + cream chamomile bloom
            ctx.stroke.setColor(0xFF3F6212);
            ctx.stroke.setStrokeWidth(1.25f);
            ctx.path1.reset();
            ctx.path1.moveTo(4.0f, 19.6f);
            ctx.path1.quadTo(11.0f, 12.0f, 19.6f, 4.6f);
            canvas.drawPath(ctx.path1, ctx.stroke);

            for (int i = 0; i < ICON_LX.length; i++) {
                canvas.save();
                canvas.translate(ICON_LX[i], ICON_LY[i]);
                canvas.rotate(ICON_DEG[i]);
                ctx.path2.reset();
                ctx.path2.moveTo(0f, 0f);
                ctx.path2.quadTo(2.4f, -2.8f, 0f, -5.8f);
                ctx.path2.quadTo(-2.4f, -2.8f, 0f, 0f);
                ctx.path2.close();
                ctx.fill.setColor(ICON_COLS[i]);
                canvas.drawPath(ctx.path2, ctx.fill);
                canvas.restore();
            }
            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1,
                    16.8f, 16.6f, 4.0f, 0xFFFFFBEB, 0xFFFEF3C7, 0xFFD97706, false);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.stroke.setColor(0xFF3F6212);
            ctx.stroke.setStrokeWidth(0.8f);
            ctx.path1.reset();
            ctx.path1.moveTo(-5.8f, 0.8f);
            ctx.path1.quadTo(0f, -3.0f, 5.8f, 0.8f);
            canvas.drawPath(ctx.path1, ctx.stroke);

            for (int i = 0; i < TITLE_LX.length; i++) {
                canvas.save();
                canvas.translate(TITLE_LX[i], -0.8f - (i == 1 || i == 2 ? 0.6f : 0f));
                canvas.rotate(TITLE_DEG[i]);
                ctx.path2.reset();
                ctx.path2.moveTo(0f, 0f);
                ctx.path2.quadTo(2.0f, -2.5f, 0f, -4.4f);
                ctx.path2.quadTo(-2.0f, -2.5f, 0f, 0f);
                ctx.path2.close();
                ctx.fill.setColor(TITLE_COLS[i]);
                canvas.drawPath(ctx.path2, ctx.fill);
                canvas.restore();
            }
            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1,
                    0f, -3.0f, 2.2f, 0xFFFFFBEB, 0xFFFEF3C7, 0xFFD97706, false);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float y = Math.min(h * 0.30f, 9.2f * d);
            ctx.stroke.setColor(light ? 0xAA3F6212 : 0xBBA3E635);
            ctx.stroke.setStrokeWidth(1.5f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, y);
            ctx.path3.cubicTo(w * 0.30f, y + 7.5f * d, w * 0.68f, y - 4.0f * d, w, y + 3.0f * d);
            canvas.drawPath(ctx.path3, ctx.stroke);

            for (int i = 0; i < 10; i++) {
                float u = (i + 0.45f) / 10f;
                float x = u * w;
                float by = y + (float) Math.sin(u * Math.PI * 2.0) * 3.8f * d;
                float sway = (float) Math.sin(tSec * 1.3f + i * 0.85f) * 0.9f * d;
                if (i % 3 == 1) {
                    AtmosphereVectorPrimitives.drawSculptedBlossom(
                            canvas, ctx.fill, ctx.accent, ctx.path1,
                            x + sway, by + 2.8f * d, 3.6f * d,
                            light ? 0xFFFFFBEB : 0xFFFEF3C7, 0xFFFFFFFF, 0xFFD97706, false);
                } else {
                    canvas.save();
                    canvas.translate(x + sway, by + 1.8f * d);
                    canvas.rotate((i % 2 == 0 ? -36f : 36f) + sway * 2f);
                    ctx.path1.reset();
                    ctx.path1.moveTo(0f, 0f);
                    ctx.path1.quadTo(3.2f * d, -2.8f * d, 0f, -6.2f * d);
                    ctx.path1.quadTo(-3.2f * d, -2.8f * d, 0f, 0f);
                    ctx.path1.close();
                    ctx.fill.setColor(light ? 0xD84D7C0F : 0xD8A3E635);
                    canvas.drawPath(ctx.path1, ctx.fill);
                    canvas.restore();
                }
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new FlutterDriftScene(
                    pack.particleColorsLight, pack.particleColorsDark,
                    9f, 0.72f, 4.9f, 4,
                    (c, variant, r, scaleX3d, baseColor, alpha, light, ctx) -> {
                        if (variant == 0) {
                            AtmosphereVectorPrimitives.drawSculptedBlossom(
                                    c, ctx.fill, ctx.accent, ctx.path1, 0f, 0f, r * 0.88f,
                                    ContrastGuard.withAlpha(0xFFFFFBEB, alpha),
                                    ContrastGuard.withAlpha(0xFFFFFFFF, alpha),
                                    ContrastGuard.withAlpha(0xFFD97706, Math.min(245, alpha + 20)), false);
                        } else {
                            ctx.fill.setColor(ContrastGuard.withAlpha(baseColor, alpha));
                            ctx.path1.reset();
                            ctx.path1.moveTo(0f, -r * 1.32f);
                            ctx.path1.quadTo(r * 0.86f, -r * 0.15f, 0f, r * 1.18f);
                            ctx.path1.quadTo(-r * 0.86f, -r * 0.15f, 0f, -r * 1.32f);
                            ctx.path1.close();
                            c.drawPath(ctx.path1, ctx.fill);
                            ctx.stroke.setColor(ContrastGuard.withAlpha(0xFF3F6212, Math.round(alpha * 0.55f)));
                            ctx.stroke.setStrokeWidth(Math.max(0.8f, r * 0.13f));
                            c.drawLine(0f, -r * 0.92f, 0f, r * 1.1f, ctx.stroke);
                        }
                    });
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                p.reset();
                p.moveTo(0f, -20f);
                p.quadTo(16f, -4f, 0f, 16f);
                p.quadTo(-16f, -4f, 0f, -20f);
                c.drawPath(p, fill);
                c.drawPath(p, stroke);
                c.drawLine(0f, -14f, 0f, 20f, stroke);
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

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_COTTAGE_BOTANICAL)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackBotanical, Keys.DesignPackBotanicalDesc, Keys.DesignGreetingBotanical)
            .accents(0xFF4D7C0F, 0xFFA3E635, 0xFF0F766E, 0xFFD9F99D)
            .backdropWash(0x144D7C0F, 0x1E365314)
            .motion(
                    AtmospherePack.MotionKind.FLUTTER_DRIFT,
                    0.85f,
                    new int[]{0xFF4D7C0F, 0xFF65A30D, 0xFF0F766E, 0xFFC2410C},
                    new int[]{0xFFBEF264, 0xFF86EFAC, 0xFF99F6E4, 0xFFFED7AA})
            .renderer(RENDERER)
            .build();
}
