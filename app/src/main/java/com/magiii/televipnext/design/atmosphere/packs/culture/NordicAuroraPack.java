package com.magiii.televipnext.design.atmosphere.packs.culture;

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
import com.magiii.televipnext.design.atmosphere.core.backdrop.CultureBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.AuroraCurtainScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Nordic Aurora Borealis pack: sweeping teal &amp; indigo vertical gradient light curtains,
 * stationary twinkling polar stars, and fjord peak emblem.
 */
public final class NordicAuroraPack {

    private NordicAuroraPack() {}

    private static final int[] HEADER_COLS_LIGHT = {0x550F766E, 0x480284C7, 0x3D4F46E5};
    private static final int[] HEADER_COLS_DARK = {0x662DD4BF, 0x5838BDF8, 0x48818CF8};

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return CultureBackdrops.nordicAurora();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Polar night sky medallion with sweeping aurora waves & snow-tipped fjords
            ctx.fill.setColor(0xFF0F172A);
            canvas.drawCircle(12f, 12f, 10.6f, ctx.fill);
            ctx.stroke.setColor(0xFF2DD4BF);
            ctx.stroke.setStrokeWidth(2.4f);
            ctx.path1.reset();
            ctx.path1.moveTo(3.5f, 11.2f);
            ctx.path1.cubicTo(8.5f, 4.8f, 14.5f, 14.2f, 20.5f, 6.8f);
            canvas.drawPath(ctx.path1, ctx.stroke);
            ctx.stroke.setColor(0xFF818CF8);
            ctx.stroke.setStrokeWidth(1.5f);
            ctx.path1.reset();
            ctx.path1.moveTo(4.5f, 13.0f);
            ctx.path1.cubicTo(9.5f, 7.2f, 15.0f, 15.6f, 20.2f, 9.2f);
            canvas.drawPath(ctx.path1, ctx.stroke);

            // Twin fjord peaks
            ctx.path1.reset();
            ctx.path1.moveTo(3.5f, 19.2f);
            ctx.path1.lineTo(9.2f, 12.2f);
            ctx.path1.lineTo(14.0f, 19.2f);
            ctx.path1.close();
            ctx.fill.setColor(0xFF0F766E);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.path1.reset();
            ctx.path1.moveTo(11.0f, 19.2f);
            ctx.path1.lineTo(16.0f, 13.2f);
            ctx.path1.lineTo(20.6f, 19.2f);
            ctx.path1.close();
            ctx.fill.setColor(0xFF115E59);
            canvas.drawPath(ctx.path1, ctx.fill);

            ctx.fill.setColor(0xFFE0F2FE);
            AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, 7.6f, 6.4f, 2.0f);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.stroke.setStrokeWidth(2.1f);
            ctx.stroke.setColor(0xFF2DD4BF);
            ctx.path1.reset();
            ctx.path1.moveTo(-6.0f, -2.0f);
            ctx.path1.cubicTo(-2.5f, -6.5f, 1.8f, -1.0f, 6.0f, -5.2f);
            canvas.drawPath(ctx.path1, ctx.stroke);
            ctx.stroke.setStrokeWidth(1.2f);
            ctx.stroke.setColor(0xFF818CF8);
            ctx.path1.reset();
            ctx.path1.moveTo(-5.4f, -0.8f);
            ctx.path1.cubicTo(-1.8f, -5.0f, 2.2f, 0.2f, 5.8f, -3.6f);
            canvas.drawPath(ctx.path1, ctx.stroke);

            ctx.path1.reset();
            ctx.path1.moveTo(-5.6f, 1.6f);
            ctx.path1.lineTo(-1.8f, -3.0f);
            ctx.path1.lineTo(1.2f, 1.6f);
            ctx.path1.close();
            ctx.fill.setColor(0xFF0F766E);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.path1.reset();
            ctx.path1.moveTo(-0.4f, 1.6f);
            ctx.path1.lineTo(3.2f, -2.4f);
            ctx.path1.lineTo(6.0f, 1.6f);
            ctx.path1.close();
            ctx.fill.setColor(0xFF115E59);
            canvas.drawPath(ctx.path1, ctx.fill);

            ctx.fill.setColor(0xFFE0F2FE);
            AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, -4.4f, -5.6f, 1.6f);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            int[] cols = light ? HEADER_COLS_LIGHT : HEADER_COLS_DARK;
            for (int band = 0; band < 3; band++) {
                float baseY = (7f + band * 4.5f) * d;
                ctx.path3.reset();
                ctx.path3.moveTo(0f, baseY + (float) Math.sin(tSec * 0.9f + band) * 3f * d);
                for (int step = 1; step <= 6; step++) {
                    float u = step / 6f;
                    float x = u * w;
                    float y = baseY + (float) Math.sin(u * Math.PI * 2.5 + tSec * (0.9f + band * 0.2f) + band * 1.3f) * 4.2f * d;
                    ctx.path3.lineTo(x, y);
                }
                ctx.stroke.setColor(cols[band]);
                ctx.stroke.setStrokeWidth((5.2f - band * 0.9f) * d);
                canvas.drawPath(ctx.path3, ctx.stroke);
            }
            for (int i = 0; i < 6; i++) {
                float x = (0.10f + i * 0.16f) * w;
                float y = (5f + (i % 3) * 4.5f) * d;
                float tw = 0.55f + 0.45f * (float) Math.sin(tSec * 2.3f + i * 1.7f);
                ctx.fill.setColor(ContrastGuard.withAlpha(light ? 0xFF0F766E : 0xFFE0F2FE, Math.round(215 * tw)));
                AtmosphereVectorPrimitives.drawSparkle4(canvas, ctx.fill, ctx.path1, x, y, 2.4f * d);
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new AuroraCurtainScene();
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                AtmosphereVectorPrimitives.drawCrystalSnowflake(c, stroke, 0f, 0f, 17f);
            } else {
                AtmosphereVectorPrimitives.drawSparkle4(c, fill, p, 0f, 0f, 16f);
                c.drawPath(p, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_NORDIC_AURORA)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackNordicAurora, Keys.DesignPackNordicAuroraDesc, Keys.DesignGreetingNordicAurora)
            .accents(0xFF0F766E, 0xFF2DD4BF, 0xFF4F46E5, 0xFF818CF8)
            .backdropWash(0x160D9488, 0x240F766E)
            .motion(
                    AtmospherePack.MotionKind.AURORA_CURTAIN,
                    0.9f,
                    new int[]{0xFF0D9488, 0xFF0284C7, 0xFF6366F1, 0xFF10B981},
                    new int[]{0xFF5EEAD4, 0xFF38BDF8, 0xFF818CF8, 0xFF6EE7B7})
            .renderer(RENDERER)
            .build();
}
