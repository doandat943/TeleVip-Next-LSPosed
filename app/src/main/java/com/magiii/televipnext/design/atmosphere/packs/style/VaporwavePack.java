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
import com.magiii.televipnext.design.atmosphere.core.backdrop.StyleBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.VaporwaveHorizonScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Synth Vaporwave pack: 80s sliced neon sunset disc over cyan perspective wireframe grid,
 * drifting scanlines, and ascending glowing wireframe polygons.
 */
public final class VaporwavePack {

    private VaporwavePack() {}

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return StyleBackdrops.vaporwave();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            ctx.fill.setColor(0xFF1E1B4B);
            canvas.drawCircle(12f, 12f, 10.6f, ctx.fill);
            ctx.fill.setColor(0xFFE879F9);
            canvas.drawCircle(12f, 10.2f, 6.2f, ctx.fill);
            ctx.stroke.setColor(0xFF1E1B4B);
            ctx.stroke.setStrokeWidth(1.1f);
            canvas.drawLine(5.8f, 11.4f, 18.2f, 11.4f, ctx.stroke);
            canvas.drawLine(6.8f, 13.4f, 17.2f, 13.4f, ctx.stroke);
            ctx.stroke.setColor(0xFF22D3EE);
            ctx.stroke.setStrokeWidth(0.95f);
            canvas.drawLine(2.8f, 15.2f, 21.2f, 15.2f, ctx.stroke);
            canvas.drawLine(4.6f, 18.0f, 19.4f, 18.0f, ctx.stroke);
            canvas.drawLine(12f, 15.2f, 6.4f, 21.0f, ctx.stroke);
            canvas.drawLine(12f, 15.2f, 17.6f, 21.0f, ctx.stroke);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.fill.setColor(0xFFE879F9);
            canvas.drawCircle(0f, -2.8f, 4.6f, ctx.fill);
            ctx.stroke.setColor(0xFF22D3EE);
            ctx.stroke.setStrokeWidth(0.95f);
            canvas.drawLine(-4.2f, -2.0f, 4.2f, -2.0f, ctx.stroke);
            ctx.stroke.setColor(0xFF1E1B4B);
            ctx.stroke.setStrokeWidth(0.85f);
            canvas.drawLine(-3.8f, -0.5f, 3.8f, -0.5f, ctx.stroke);
            canvas.drawLine(-2.6f, 0.9f, 2.6f, 0.9f, ctx.stroke);
            ctx.stroke.setColor(0xFF22D3EE);
            ctx.stroke.setStrokeWidth(0.85f);
            canvas.drawLine(-6.6f, 1.5f, 6.6f, 1.5f, ctx.stroke);
            ctx.rect1.set(-4.6f, -7.4f, 4.6f, 1.8f);
            ctx.stroke.setColor(0xFFFDE047);
            ctx.stroke.setStrokeWidth(0.5f);
            canvas.drawOval(ctx.rect1, ctx.stroke);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            // Sleek unclipped cyber neon laser trim + corner HUD brackets + pulsing equalizer dashes
            int cyan = light ? 0xFF0891B2 : 0xFF22D3EE;
            int magenta = light ? 0xFFC026D3 : 0xFFE879F9;
            float lineY = 5.5f * d;

            ctx.glow.setColor(ContrastGuard.withAlpha(cyan, light ? 36 : 58));
            canvas.drawRect(0f, lineY - 2.5f * d, w, lineY + 2.5f * d, ctx.glow);
            ctx.stroke.setColor(cyan);
            ctx.stroke.setStrokeWidth(Math.max(1.2f, 1.4f * d));
            canvas.drawLine(0f, lineY, w, lineY, ctx.stroke);

            ctx.stroke.setColor(ContrastGuard.withAlpha(magenta, 195));
            ctx.stroke.setStrokeWidth(Math.max(0.9f, 1.0f * d));
            canvas.drawLine(w * 0.14f, lineY + 3.8f * d, w * 0.86f, lineY + 3.8f * d, ctx.stroke);

            // Moving neon laser pulse travelling horizontally along the top bar
            float pulseX = ((tSec * 0.28f) % 1f) * w;
            ctx.glow.setColor(ContrastGuard.withAlpha(magenta, light ? 95 : 140));
            canvas.drawCircle(pulseX, lineY, 5.5f * d, ctx.glow);
            ctx.fill.setColor(0xFFFFFFFF);
            canvas.drawCircle(pulseX, lineY, 1.6f * d, ctx.fill);

            // Tiny corner cyber bracket ticks and diamond nodes
            for (int i = 0; i < 6; i++) {
                float x = (0.08f + i * 0.168f) * w;
                float r = 2.6f * d;
                float cy = lineY + 10.5f * d + (float) Math.sin(tSec * 2.2f + i * 1.1f) * 1.4f * d;
                ctx.path1.reset();
                ctx.path1.moveTo(x, cy - r);
                ctx.path1.lineTo(x + r, cy);
                ctx.path1.lineTo(x, cy + r);
                ctx.path1.lineTo(x - r, cy);
                ctx.path1.close();
                ctx.stroke.setColor(i % 2 == 0 ? cyan : magenta);
                ctx.stroke.setStrokeWidth(Math.max(0.9f, 1.1f * d));
                canvas.drawPath(ctx.path1, ctx.stroke);
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new VaporwaveHorizonScene();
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
                c.drawCircle(0f, 0f, 14f, fill);
                c.drawCircle(0f, 0f, 14f, stroke);
                c.drawLine(-14f, 4f, 14f, 4f, stroke);
                c.drawLine(-10f, 9f, 10f, 9f, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_CYBER_VAPORWAVE)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackVaporwave, Keys.DesignPackVaporwaveDesc, Keys.DesignGreetingVaporwave)
            .accents(0xFFC026D3, 0xFFE879F9, 0xFF0891B2, 0xFF22D3EE)
            .backdropWash(0x16C026D3, 0x22A21CAF)
            .motion(
                    AtmospherePack.MotionKind.VAPORWAVE_HORIZON,
                    0.9f,
                    new int[]{0xFFC026D3, 0xFF0891B2, 0xFF7C3AED, 0xFFDB2777},
                    new int[]{0xFFE879F9, 0xFF22D3EE, 0xFFA78BFA, 0xFFF472B6})
            .renderer(RENDERER)
            .build();
}
