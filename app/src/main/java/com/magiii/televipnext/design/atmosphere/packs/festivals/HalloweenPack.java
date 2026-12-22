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
import com.magiii.televipnext.design.atmosphere.core.scene.SwoopingFlightScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Halloween pack: violet crescent moon, corner cobweb filigree, tilted witch hat,
 * and horizontally swooping wing-flapping bats with pulsing will-o'-the-wisps.
 */
public final class HalloweenPack {

    private HalloweenPack() {}

    private static void drawWitchHat(Canvas canvas, AtmosphereDrawContext ctx) {
        canvas.rotate(-10f);
        ctx.fill.setColor(0xFF4C1D95);
        ctx.path1.reset();
        ctx.path1.moveTo(-4.4f, 0.2f);
        ctx.path1.lineTo(0.8f, -6.8f);
        ctx.path1.lineTo(4.4f, 0.2f);
        ctx.path1.close();
        canvas.drawPath(ctx.path1, ctx.fill);
        ctx.fill.setColor(0xFFFB923C);
        canvas.drawRect(-3.6f, -1.3f, 3.6f, -0.2f, ctx.fill);
        ctx.fill.setColor(0xFF3B0764);
        ctx.rect1.set(-6.4f, -0.5f, 6.4f, 1.7f);
        canvas.drawOval(ctx.rect1, ctx.fill);
    }

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return FestivalBackdrops.halloween();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            ctx.fill.setColor(0xFFF59E0B);
            AtmosphereVectorPrimitives.drawCrescent(canvas, ctx.fill, ctx.path1, 16.5f, 9.2f, 5.4f);
            canvas.save();
            canvas.translate(10.5f, 15.6f);
            canvas.scale(1.18f, 1.18f);
            drawWitchHat(canvas, ctx);
            canvas.restore();
            ctx.fill.setColor(0xFF3B0764);
            ctx.path1.reset();
            ctx.path1.moveTo(17.5f, 16.0f);
            ctx.path1.quadTo(19.5f, 14.0f, 21.8f, 15.8f);
            ctx.path1.lineTo(19.6f, 16.8f);
            ctx.path1.lineTo(17.5f, 17.6f);
            ctx.path1.lineTo(15.4f, 16.8f);
            ctx.path1.lineTo(13.2f, 15.8f);
            ctx.path1.quadTo(15.5f, 14.0f, 17.5f, 16.0f);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            drawWitchHat(canvas, ctx);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            // Subtle upper-left cobweb corner arc
            ctx.stroke.setColor(ContrastGuard.withAlpha(light ? 0xFF4C1D95 : 0xFFC4B5FD, 85));
            ctx.stroke.setStrokeWidth(0.75f * d);
            for (int r = 1; r <= 3; r++) {
                float rad = r * 8.5f * d;
                ctx.path1.reset();
                ctx.path1.moveTo(0f, rad);
                ctx.path1.quadTo(rad * 0.45f, rad * 0.45f, rad, 0f);
                canvas.drawPath(ctx.path1, ctx.stroke);
            }
            canvas.drawLine(0f, 0f, 24f * d, 14f * d, ctx.stroke);
            canvas.drawLine(0f, 0f, 14f * d, 24f * d, ctx.stroke);

            float cy = Math.min(h * 0.44f, 13.5f * d);
            float mx = w - 30f * d;
            ctx.glow.setColor(light ? 0x387C3AED : 0x44A78BFA);
            canvas.drawCircle(mx, cy, 14f * d, ctx.glow);
            ctx.fill.setColor(light ? 0xFF7C3AED : 0xFFC4B5FD);
            AtmosphereVectorPrimitives.drawCrescent(canvas, ctx.fill, ctx.path1, mx, cy, 7.6f * d);

            for (int i = 0; i < 6; i++) {
                float x = (0.14f + i * 0.13f) * w;
                float dy = (float) Math.sin(tSec * 2.5f + i * 1.2f) * 2.4f * d;
                if (i % 2 == 0) {
                    float flap = (float) Math.sin(tSec * 7.5f + i) * 2.4f * d;
                    ctx.fill.setColor(light ? 0xD84C1D95 : 0xE6A78BFA);
                    float r = 5.0f * d;
                    ctx.path1.reset();
                    ctx.path1.moveTo(x, cy + dy - r * 0.3f);
                    ctx.path1.quadTo(x + r * 0.65f, cy + dy - r + flap * 0.5f, x + r * 1.38f, cy + dy + flap);
                    ctx.path1.quadTo(x + r * 0.62f, cy + dy + r * 0.42f, x, cy + dy + r * 0.42f);
                    ctx.path1.quadTo(x - r * 0.62f, cy + dy + r * 0.42f, x - r * 1.38f, cy + dy + flap);
                    ctx.path1.quadTo(x - r * 0.65f, cy + dy - r + flap * 0.5f, x, cy + dy - r * 0.3f);
                    ctx.path1.close();
                    canvas.drawPath(ctx.path1, ctx.fill);
                } else {
                    float pulse = 0.65f + 0.35f * (float) Math.sin(tSec * 2.2f + i);
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFFB923C, Math.round(62 * pulse)));
                    canvas.drawCircle(x, cy + dy, 6.8f * d, ctx.glow);
                    ctx.fill.setColor(0xFFEA580C);
                    canvas.drawCircle(x, cy + dy, 3.2f * d, ctx.fill);
                    ctx.fill.setColor(0xFFFEF08A);
                    canvas.drawCircle(x - 0.8f * d, cy + dy - 0.8f * d, 0.9f * d, ctx.fill);
                }
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new SwoopingFlightScene(pack.particleColorsLight, pack.particleColorsDark);
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                AtmosphereVectorPrimitives.drawCrescent(c, fill, p, 0f, 0f, 17f);
                c.drawPath(p, stroke);
            } else {
                AtmosphereVectorPrimitives.drawSparkle4(c, fill, p, 0f, 0f, 14f);
                c.drawPath(p, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_HALLOWEEN)
            .category(AtmospherePack.Category.FESTIVALS)
            .keys(Keys.DesignPackHalloween, Keys.DesignPackHalloweenDesc, Keys.DesignGreetingHalloween)
            .accents(0xFF7C3AED, 0xFFA78BFA, 0xFFEA580C, 0xFFFB923C)
            .backdropWash(0x187C3AED, 0x247C3AED)
            .motion(
                    AtmospherePack.MotionKind.SWOOPING_FLIGHT,
                    0.8f,
                    new int[]{0xFF5B21B6, 0xFFEA580C, 0xFF6D28D9, 0xFFF59E0B},
                    new int[]{0xFFA78BFA, 0xFFFB923C, 0xFFC084FC, 0xFFFBBF24})
            .renderer(RENDERER)
            .season((y, m, d) -> (m == 10 && d >= 24) || (m == 11 && d <= 2))
            .build();
}
