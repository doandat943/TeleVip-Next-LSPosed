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
import com.magiii.televipnext.design.atmosphere.core.scene.GildedBaroqueScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Royal Baroque pack: gilded crown with burgundy velvet &amp; jewels, ornate scroll filigree
 * header with chandelier pearls, and champagne-gold bokeh &amp; rotating filigree stars.
 */
public final class RoyalBaroquePack {

    private RoyalBaroquePack() {}

    private static void drawCrown(Canvas canvas, AtmosphereDrawContext ctx, float s) {
        ctx.path1.reset();
        ctx.path1.moveTo(-4.8f * s, 0.8f * s);
        ctx.path1.lineTo(-5.8f * s, -4.4f * s);
        ctx.path1.lineTo(-2.4f * s, -1.6f * s);
        ctx.path1.lineTo(0f, -6.2f * s);
        ctx.path1.lineTo(2.4f * s, -1.6f * s);
        ctx.path1.lineTo(5.8f * s, -4.4f * s);
        ctx.path1.lineTo(4.8f * s, 0.8f * s);
        ctx.path1.close();
        ctx.fill.setColor(0xFFF59E0B);
        canvas.drawPath(ctx.path1, ctx.fill);
        ctx.stroke.setColor(0xFF78350F);
        ctx.stroke.setStrokeWidth(Math.max(0.55f, 0.6f * s));
        canvas.drawPath(ctx.path1, ctx.stroke);

        ctx.fill.setColor(0xFF991B1B);
        canvas.drawRect(-4.6f * s, -0.2f * s, 4.6f * s, 1.4f * s, ctx.fill);
        ctx.fill.setColor(0xFFFEF3C7);
        canvas.drawCircle(-5.8f * s, -4.7f * s, 0.95f * s, ctx.fill);
        canvas.drawCircle(0f, -6.6f * s, 1.15f * s, ctx.fill);
        canvas.drawCircle(5.8f * s, -4.7f * s, 0.95f * s, ctx.fill);
        // Ruby center jewel
        ctx.fill.setColor(0xFFDC2626);
        canvas.drawCircle(0f, 0.6f * s, 0.72f * s, ctx.fill);
        ctx.fill.setColor(0xFF38BDF8);
        canvas.drawCircle(-2.6f * s, 0.6f * s, 0.55f * s, ctx.fill);
        canvas.drawCircle(2.6f * s, 0.6f * s, 0.55f * s, ctx.fill);
    }

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return StyleBackdrops.royalBaroque();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            ctx.glow.setColor(0x36F59E0B);
            canvas.drawCircle(12f, 12f, 10.2f, ctx.glow);
            canvas.save();
            canvas.translate(12f, 15.8f);
            drawCrown(canvas, ctx, 1.45f);
            canvas.restore();
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            drawCrown(canvas, ctx, 1.0f);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float topY = 2.0f * d;
            float dip = Math.min(h * 0.24f, 6.2f * d);
            int gold = light ? 0xFFB45309 : 0xFFFBBF24;
            int pearl = light ? 0xFF991B1B : 0xFFFEF3C7;
            ctx.stroke.setColor(ContrastGuard.withAlpha(gold, 215));
            ctx.stroke.setStrokeWidth(1.35f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, topY);
            ctx.path3.quadTo(w * 0.17f, topY + dip * 2f, w * 0.34f, topY + 1.0f * d);
            ctx.path3.quadTo(w * 0.50f, topY + dip * 2.3f, w * 0.66f, topY + 1.0f * d);
            ctx.path3.quadTo(w * 0.83f, topY + dip * 2f, w, topY);
            canvas.drawPath(ctx.path3, ctx.stroke);

            for (int i = 0; i < 7; i++) {
                float u = (i + 0.5f) / 7f;
                float x = u * w;
                float wy = topY + dip * (0.5f + 0.5f * (float) Math.sin(u * Math.PI * 3.0));
                float sway = (float) Math.sin(tSec * 1.4f + i * 0.9f) * 0.9f * d;
                float pulse = 0.72f + 0.28f * (float) Math.sin(tSec * 2.0f + i);
                float cy = wy + 6.8f * d;
                ctx.stroke.setColor(gold);
                ctx.stroke.setStrokeWidth(0.85f * d);
                canvas.drawLine(x, wy, x + sway, cy - 2.4f * d, ctx.stroke);
                ctx.glow.setColor(ContrastGuard.withAlpha(gold, Math.round(38 * pulse)));
                canvas.drawCircle(x + sway, cy, 5.8f * d, ctx.glow);
                ctx.path1.reset();
                ctx.path1.moveTo(x + sway, cy - 3.2f * d);
                ctx.path1.lineTo(x + sway + 2.4f * d, cy);
                ctx.path1.lineTo(x + sway, cy + 3.8f * d);
                ctx.path1.lineTo(x + sway - 2.4f * d, cy);
                ctx.path1.close();
                ctx.fill.setColor(i % 2 == 0 ? pearl : gold);
                canvas.drawPath(ctx.path1, ctx.fill);
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new GildedBaroqueScene();
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                p.reset();
                p.moveTo(0f, -18f);
                p.lineTo(14f, 0f);
                p.lineTo(0f, 18f);
                p.lineTo(-14f, 0f);
                p.close();
                c.drawPath(p, stroke);
            } else {
                AtmosphereVectorPrimitives.drawSparkle4(c, fill, p, 0f, 0f, 16f);
                c.drawPath(p, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_ROYAL_BAROQUE)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackBaroque, Keys.DesignPackBaroqueDesc, Keys.DesignGreetingBaroque)
            .accents(0xFFB45309, 0xFFFBBF24, 0xFF7F1D1D, 0xFFFDE68A)
            .backdropWash(0x16B45309, 0x2278350F)
            .motion(
                    AtmospherePack.MotionKind.GILDED_BAROQUE,
                    0.8f,
                    new int[]{0xFFB45309, 0xFFD97706, 0xFF991B1B, 0xFFA16207},
                    new int[]{0xFFFDE68A, 0xFFFBBF24, 0xFFFEF08A, 0xFFFCA5A5})
            .renderer(RENDERER)
            .build();
}
