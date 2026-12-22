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
import com.magiii.televipnext.design.atmosphere.core.scene.SnowfallScene;

/**
 * Christmas pack: flagship crimson Santa hat, 3-swag glowing fairy lights garland,
 * and 3-layer parallax winter snowfall.
 */
public final class ChristmasPack {

    private ChristmasPack() {}

    private static final int[] FAIRY_BULB_COLORS = {
            0xFFFFD166, // Warm Gold
            0xFFFF5A6E, // Festive Ruby
            0xFF34D399, // Pine Emerald
            0xFF60A5FA, // Winter Sky
            0xFFFBBF24  // Soft Amber
    };

    private static void drawSantaHat(Canvas canvas, AtmosphereDrawContext ctx) {
        ctx.fill.setColor(0x2E001428);
        ctx.rect1.set(-6.0f, -0.3f, 5.4f, 1.55f);
        canvas.drawOval(ctx.rect1, ctx.fill);

        ctx.path1.reset();
        ctx.path1.moveTo(-5.4f, -0.2f);
        ctx.path1.cubicTo(-4.6f, -4.6f, -1.2f, -6.9f, 2.3f, -5.6f);
        ctx.path1.cubicTo(4.6f, -4.7f, 6.2f, -3.1f, 6.9f, -1.7f);
        ctx.path1.cubicTo(5.6f, -1.3f, 4.7f, -1.8f, 3.8f, -2.5f);
        ctx.path1.cubicTo(4.3f, -1.5f, 4.7f, -0.7f, 4.8f, -0.2f);
        ctx.path1.close();
        ctx.fill.setColor(0xFFE53935);
        canvas.drawPath(ctx.path1, ctx.fill);

        ctx.stroke.setStrokeWidth(1.05f);
        ctx.stroke.setColor(0x78FFA5A0);
        ctx.path2.reset();
        ctx.path2.moveTo(-3.4f, -1.6f);
        ctx.path2.quadTo(-1.4f, -4.7f, 1.7f, -4.4f);
        canvas.drawPath(ctx.path2, ctx.stroke);

        canvas.save();
        canvas.rotate(-3.5f);
        ctx.rect1.set(-6.0f, -1.35f, 5.3f, 1.05f);
        ctx.fill.setColor(0xFFFFFFFF);
        canvas.drawRoundRect(ctx.rect1, 1.25f, 1.25f, ctx.fill);
        ctx.stroke.setStrokeWidth(0.45f);
        ctx.stroke.setColor(0x5594B2D2);
        canvas.drawRoundRect(ctx.rect1, 1.25f, 1.25f, ctx.stroke);
        canvas.restore();

        ctx.fill.setColor(0x28001428);
        canvas.drawCircle(7.15f, -0.85f, 1.75f, ctx.fill);
        ctx.fill.setColor(0xFFFFFFFF);
        canvas.drawCircle(7.05f, -1.25f, 1.75f, ctx.fill);
        ctx.stroke.setStrokeWidth(0.4f);
        ctx.stroke.setColor(0x4B94B2D2);
        canvas.drawCircle(7.05f, -1.25f, 1.75f, ctx.stroke);
    }

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return FestivalBackdrops.christmas();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            ctx.stroke.setColor(0xFF38BDF8);
            ctx.stroke.setStrokeWidth(0.95f);
            AtmosphereVectorPrimitives.drawCrystalSnowflake(canvas, ctx.stroke, 18.2f, 18.0f, 3.6f);
            canvas.save();
            canvas.translate(11.0f, 14.0f);
            canvas.scale(1.22f, 1.22f);
            drawSantaHat(canvas, ctx);
            canvas.restore();
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            drawSantaHat(canvas, ctx);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            int segs = 3;
            float segW = w / (float) segs;
            float topY = 1.6f * d;
            float dipAmp = 6.8f * d;
            float ctrlY = topY + dipAmp * 2f;

            ctx.stroke.setStrokeWidth(Math.max(1f, 1.05f * d));
            ctx.stroke.setColor(light ? 0x69224838 : 0x8273A591);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, topY);
            for (int s = 0; s < segs; s++) {
                float sx = s * segW;
                ctx.path3.quadTo(sx + segW * 0.5f, ctrlY, sx + segW, topY);
            }
            canvas.drawPath(ctx.path3, ctx.stroke);

            int bulbCount = 11;
            float bulbRx = 2.05f * d;
            float bulbRy = 2.95f * d;
            int capCol = light ? 0xFF344A40 : 0xFF567066;

            for (int i = 0; i < bulbCount; i++) {
                float xNorm = (i + 0.5f) / (float) bulbCount;
                float bx = xNorm * w;
                float seg = (xNorm * 3f) % 1f;
                float dip = 4f * seg * (1f - seg);
                float wy = topY + dip * dipAmp;
                float cy = wy + 3.8f * d;
                float speed = 1.4f + (i % 3) * 0.35f;
                float pulse = 0.62f + 0.38f * (0.5f + 0.5f * (float) Math.sin(tSec * speed + i * 1.17f));
                int c = FAIRY_BULB_COLORS[i % FAIRY_BULB_COLORS.length];

                ctx.glow.setColor(c);
                ctx.glow.setAlpha(Math.round((light ? 40 : 52) * pulse));
                canvas.drawCircle(bx, cy, 7.8f * d * (0.9f + 0.14f * pulse), ctx.glow);
                ctx.glow.setAlpha(Math.round((light ? 70 : 88) * pulse));
                canvas.drawCircle(bx, cy, 4.7f * d, ctx.glow);

                ctx.fill.setColor(capCol);
                ctx.rect1.set(bx - 1.15f * d, wy - 0.3f * d, bx + 1.15f * d, wy + 1.6f * d);
                canvas.drawRoundRect(ctx.rect1, 0.6f * d, 0.6f * d, ctx.fill);

                ctx.fill.setColor(c);
                ctx.fill.setAlpha(Math.round(188 + 67 * pulse));
                ctx.rect1.set(bx - bulbRx, cy - bulbRy, bx + bulbRx, cy + bulbRy);
                canvas.drawOval(ctx.rect1, ctx.fill);
                ctx.fill.setAlpha(255);

                ctx.spec.setAlpha(Math.round(155 + 85 * pulse));
                canvas.drawCircle(bx - 0.65f * d, cy - 0.9f * d, 0.72f * d, ctx.spec);
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new SnowfallScene(pack.particleColorsLight, pack.particleColorsDark);
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                AtmosphereVectorPrimitives.drawCrystalSnowflake(c, stroke, 0f, 0f, 18f);
            } else {
                AtmosphereVectorPrimitives.drawSparkle4(c, fill, p, 0f, 0f, 15f);
                c.drawPath(p, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_CHRISTMAS)
            .category(AtmospherePack.Category.FESTIVALS)
            .keys(Keys.DesignPackChristmas, Keys.DesignPackChristmasDesc, Keys.DesignGreetingChristmas)
            .accents(0xFF1B8A5A, 0xFF4ADE80, 0xFFD63230, 0xFFF87171)
            .backdropWash(0x162E8B57, 0x1E22C55E)
            .motion(
                    AtmospherePack.MotionKind.SNOWFALL,
                    1.0f,
                    new int[]{0xFF60A5FA, 0xFF38BDF8, 0xFF93C5FD, 0xFF7DD3FC},
                    new int[]{0xFFFFFFFF, 0xFFE0F2FE, 0xFFBAE6FD, 0xFFDBEAFE})
            .renderer(RENDERER)
            .season((y, m, d) -> (m == 12) || (m == 1 && d <= 5))
            .build();
}
