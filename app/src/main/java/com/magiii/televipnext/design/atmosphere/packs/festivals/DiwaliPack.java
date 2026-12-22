package com.magiii.televipnext.design.atmosphere.packs.festivals;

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
import com.magiii.televipnext.design.atmosphere.core.backdrop.FestivalBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.RisingLanternEmberScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * India Diwali pack: terracotta diya oil lamp with glowing saffron flame,
 * marigold toran header garland, and upward-rising warm candlelit embers.
 */
public final class DiwaliPack {

    private DiwaliPack() {}

    private static void drawDiya(Canvas canvas, AtmosphereDrawContext ctx, float cx, float cy, float s) {
        ctx.glow.setColor(0x45F59E0B);
        canvas.drawCircle(cx, cy - 3.0f * s, 5.2f * s, ctx.glow);

        ctx.path1.reset();
        ctx.path1.moveTo(cx, cy - 7.2f * s);
        ctx.path1.cubicTo(cx + 2.4f * s, cy - 4.4f * s, cx + 1.9f * s, cy - 1.7f * s, cx, cy - 1.4f * s);
        ctx.path1.cubicTo(cx - 1.9f * s, cy - 1.7f * s, cx - 2.4f * s, cy - 4.4f * s, cx, cy - 7.2f * s);
        ctx.path1.close();
        ctx.fill.setColor(0xFFF59E0B);
        canvas.drawPath(ctx.path1, ctx.fill);
        ctx.fill.setColor(0xFFFEF08A);
        canvas.drawCircle(cx, cy - 3.2f * s, 1.0f * s, ctx.fill);

        ctx.path1.reset();
        ctx.path1.moveTo(cx - 5.6f * s, cy - 1.4f * s);
        ctx.path1.lineTo(cx + 5.6f * s, cy - 1.4f * s);
        ctx.path1.quadTo(cx + 4.2f * s, cy + 2.0f * s, cx, cy + 2.0f * s);
        ctx.path1.quadTo(cx - 4.2f * s, cy + 2.0f * s, cx - 5.6f * s, cy - 1.4f * s);
        ctx.path1.close();
        ctx.fill.setColor(0xFFC2410C);
        canvas.drawPath(ctx.path1, ctx.fill);
        ctx.rect1.set(cx - 5.6f * s, cy - 1.9f * s, cx + 5.6f * s, cy - 0.7f * s);
        ctx.fill.setColor(0xFF9333EA);
        canvas.drawOval(ctx.rect1, ctx.fill);
        ctx.stroke.setColor(0xFFFACC15);
        ctx.stroke.setStrokeWidth(Math.max(0.5f, 0.65f * s));
        canvas.drawLine(cx - 5.0f * s, cy - 1.2f * s, cx + 5.0f * s, cy - 1.2f * s, ctx.stroke);
    }

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return FestivalBackdrops.diwali();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            drawDiya(canvas, ctx, 12f, 16.0f, 1.48f);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            drawDiya(canvas, ctx, 0f, 0f, 1.0f);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float topY = 2.0f * d;
            float dip = Math.min(h * 0.24f, 6.2f * d);
            ctx.stroke.setColor(light ? 0xCCD97706 : 0xCCFBBF24);
            ctx.stroke.setStrokeWidth(1.25f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, topY);
            ctx.path3.quadTo(w * 0.25f, topY + dip * 2f, w * 0.5f, topY + 1.5f * d);
            ctx.path3.quadTo(w * 0.75f, topY + dip * 2f, w, topY);
            canvas.drawPath(ctx.path3, ctx.stroke);

            int count = 9;
            for (int i = 0; i < count; i++) {
                float u = (i + 0.5f) / (float) count;
                float x = u * w;
                float seg = (u * 2f) % 1f;
                float wy = topY + 4f * dip * seg * (1f - seg);
                if (i % 2 == 0) {
                    ctx.fill.setColor((i % 4 == 0) ? 0xFFEA580C : 0xFFFACC15);
                    canvas.drawCircle(x, wy + 2.4f * d, 3.0f * d, ctx.fill);
                    ctx.fill.setColor(0xFFDB2777);
                    canvas.drawCircle(x, wy + 2.4f * d, 1.0f * d, ctx.fill);
                } else {
                    float flick = 0.76f + 0.24f * (float) Math.sin(tSec * 5.2f + i * 1.7f);
                    canvas.save();
                    canvas.translate(x, wy + 8.8f * d);
                    canvas.scale(0.86f * d, (0.84f + 0.08f * flick) * d);
                    drawDiya(canvas, ctx, 0f, 0f, 1.0f);
                    canvas.restore();
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF59E0B, Math.round((light ? 26 : 48) * flick)));
                    canvas.drawCircle(x, wy + 6.2f * d, 7.6f * d, ctx.glow);
                }
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new RisingLanternEmberScene(
                    RisingLanternEmberScene.Style.DIYA_EMBER,
                    pack.particleColorsLight, pack.particleColorsDark);
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                p.reset();
                p.moveTo(0f, -18f);
                p.cubicTo(8f, -6f, 6f, 0f, 0f, 0f);
                p.cubicTo(-6f, 0f, -8f, -6f, 0f, -18f);
                c.drawPath(p, fill);
                c.drawPath(p, stroke);
                p.reset();
                p.moveTo(-16f, 2f);
                p.lineTo(16f, 2f);
                p.quadTo(12f, 14f, 0f, 14f);
                p.quadTo(-12f, 14f, -16f, 2f);
                p.close();
                c.drawPath(p, stroke);
            } else {
                AtmosphereVectorPrimitives.drawLotusBlossom(c, fill, stroke, p, 0f, 0f, 16f,
                        fill.getColor(), fill.getColor(), fill.getColor());
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_INDIA_DIWALI)
            .category(AtmospherePack.Category.FESTIVALS)
            .keys(Keys.DesignPackDiwali, Keys.DesignPackDiwaliDesc, Keys.DesignGreetingDiwali)
            .accents(0xFFC2410C, 0xFFFB923C, 0xFF9333EA, 0xFFFACC15)
            .backdropWash(0x18EA580C, 0x24C026D3)
            .motion(
                    AtmospherePack.MotionKind.RISING_LANTERN,
                    0.9f,
                    new int[]{0xFFEA580C, 0xFFD97706, 0xFFDB2777, 0xFF9333EA},
                    new int[]{0xFFFDE047, 0xFFFB923C, 0xFFF472B6, 0xFFC084FC})
            .renderer(RENDERER)
            .build();
}
