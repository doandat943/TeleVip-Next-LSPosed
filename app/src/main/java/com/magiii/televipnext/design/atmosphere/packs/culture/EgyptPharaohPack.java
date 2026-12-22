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
import com.magiii.televipnext.design.atmosphere.core.backdrop.CultureBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.DesertWindScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Ancient Egypt Pharaoh &amp; Lapis pack: twin golden pyramids beneath a lapis-framed sun disc,
 * royal lotus collar frieze header, and diagonal desert sand-wind streaks &amp; lapis glints.
 */
public final class EgyptPharaohPack {

    private EgyptPharaohPack() {}

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return CultureBackdrops.egyptPharaoh();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Lapis solar disc backdrop
            ctx.fill.setColor(0xFF1E3A8A);
            canvas.drawCircle(12f, 12f, 10.4f, ctx.fill);
            ctx.fill.setColor(0xFFFBBF24);
            canvas.drawCircle(12f, 8.0f, 3.8f, ctx.fill);
            // Twin shaded pyramids
            ctx.path1.reset();
            ctx.path1.moveTo(10.0f, 9.2f);
            ctx.path1.lineTo(3.2f, 18.8f);
            ctx.path1.lineTo(11.4f, 18.8f);
            ctx.path1.close();
            ctx.fill.setColor(0xFFF59E0B);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.path1.reset();
            ctx.path1.moveTo(10.0f, 9.2f);
            ctx.path1.lineTo(11.4f, 18.8f);
            ctx.path1.lineTo(16.8f, 18.8f);
            ctx.path1.close();
            ctx.fill.setColor(0xFFB45309);
            canvas.drawPath(ctx.path1, ctx.fill);
            // Foreground secondary pyramid
            ctx.path1.reset();
            ctx.path1.moveTo(16.2f, 12.6f);
            ctx.path1.lineTo(11.4f, 18.8f);
            ctx.path1.lineTo(20.6f, 18.8f);
            ctx.path1.close();
            ctx.fill.setColor(0xFFD97706);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.stroke.setColor(0xFFFDE68A);
            ctx.stroke.setStrokeWidth(0.8f);
            canvas.drawLine(3.2f, 18.8f, 20.8f, 18.8f, ctx.stroke);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.fill.setColor(0xFFFBBF24);
            canvas.drawCircle(0f, -5.3f, 1.9f, ctx.fill);
            ctx.stroke.setColor(0xFF1D4ED8);
            ctx.stroke.setStrokeWidth(0.6f);
            canvas.drawCircle(0f, -5.3f, 1.9f, ctx.stroke);

            ctx.path1.reset();
            ctx.path1.moveTo(0f, -4.6f);
            ctx.path1.lineTo(-6.2f, 1.4f);
            ctx.path1.lineTo(0.8f, 1.4f);
            ctx.path1.close();
            ctx.fill.setColor(0xFFF59E0B);
            canvas.drawPath(ctx.path1, ctx.fill);

            ctx.path1.reset();
            ctx.path1.moveTo(0f, -4.6f);
            ctx.path1.lineTo(0.8f, 1.4f);
            ctx.path1.lineTo(6.2f, 1.4f);
            ctx.path1.close();
            ctx.fill.setColor(0xFFB45309);
            canvas.drawPath(ctx.path1, ctx.fill);

            ctx.stroke.setColor(0xFF1D4ED8);
            ctx.stroke.setStrokeWidth(0.65f);
            canvas.drawLine(-6.2f, 1.4f, 6.2f, 1.4f, ctx.stroke);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float y = 2.6f * d;
            int gold = light ? 0xFFB45309 : 0xFFFBBF24;
            int lapis = light ? 0xFF1D4ED8 : 0xFF60A5FA;
            ctx.stroke.setColor(gold);
            ctx.stroke.setStrokeWidth(1.4f * d);
            canvas.drawLine(0f, y, w, y, ctx.stroke);
            ctx.stroke.setColor(lapis);
            ctx.stroke.setStrokeWidth(1.0f * d);
            canvas.drawLine(0f, y + 2.4f * d, w, y + 2.4f * d, ctx.stroke);

            int count = 7;
            for (int i = 0; i < count; i++) {
                float x = ((i + 0.5f) / (float) count) * w;
                float pulse = 0.78f + 0.22f * (float) Math.sin(tSec * 1.9f + i);
                float cy = y + 9.2f * d;
                if (i == 3) {
                    // Winged solar disc centerpiece
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round(48 * pulse)));
                    canvas.drawCircle(x, cy, 8.8f * d, ctx.glow);
                    ctx.fill.setColor(gold);
                    ctx.path1.reset();
                    ctx.path1.moveTo(x - 16f * d, cy - 2f * d);
                    ctx.path1.quadTo(x - 8f * d, cy - 5.2f * d, x, cy - 1.5f * d);
                    ctx.path1.quadTo(x + 8f * d, cy - 5.2f * d, x + 16f * d, cy - 2f * d);
                    ctx.path1.quadTo(x + 8f * d, cy + 2.6f * d, x, cy + 0.8f * d);
                    ctx.path1.quadTo(x - 8f * d, cy + 2.6f * d, x - 16f * d, cy - 2f * d);
                    ctx.path1.close();
                    canvas.drawPath(ctx.path1, ctx.fill);
                    ctx.fill.setColor(lapis);
                    canvas.drawCircle(x, cy - 0.8f * d, 4.2f * d, ctx.fill);
                    ctx.fill.setColor(0xFFFEF08A);
                    canvas.drawCircle(x, cy - 0.8f * d, 2.7f * d, ctx.fill);
                } else if (i % 2 == 0) {
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round(36 * pulse)));
                    canvas.drawCircle(x, cy, 6.8f * d, ctx.glow);
                    ctx.path1.reset();
                    ctx.path1.moveTo(x, cy - 4.4f * d);
                    ctx.path1.lineTo(x + 4.4f * d, cy + 3.2f * d);
                    ctx.path1.lineTo(x - 4.4f * d, cy + 3.2f * d);
                    ctx.path1.close();
                    ctx.fill.setColor(light ? 0xFFD97706 : 0xFFFBBF24);
                    canvas.drawPath(ctx.path1, ctx.fill);
                    ctx.stroke.setColor(light ? 0xFF1E3A8A : 0xFF60A5FA);
                    ctx.stroke.setStrokeWidth(0.75f * d);
                    canvas.drawPath(ctx.path1, ctx.stroke);
                } else {
                    ctx.rect1.set(x - 2.6f * d, y + 4.2f * d, x + 2.6f * d, y + 11.4f * d);
                    ctx.fill.setColor(light ? 0xFF1D4ED8 : 0xFF38BDF8);
                    canvas.drawOval(ctx.rect1, ctx.fill);
                    ctx.fill.setColor(0xFFFBBF24);
                    canvas.drawCircle(x, y + 11.2f * d, 1.4f * d, ctx.fill);
                }
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new DesertWindScene();
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                p.reset();
                p.moveTo(0f, -18f);
                p.lineTo(20f, 14f);
                p.lineTo(-20f, 14f);
                p.close();
                c.drawPath(p, fill);
                c.drawPath(p, stroke);
                c.drawLine(0f, -18f, 2f, 14f, stroke);
            } else {
                c.drawCircle(0f, 0f, 12f, fill);
                c.drawCircle(0f, 0f, 12f, stroke);
                c.drawLine(-20f, 0f, -14f, 0f, stroke);
                c.drawLine(14f, 0f, 20f, 0f, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_EGYPT_PHARAOH)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackEgyptPharaoh, Keys.DesignPackEgyptPharaohDesc, Keys.DesignGreetingEgyptPharaoh)
            .accents(0xFF1D4ED8, 0xFF60A5FA, 0xFFB45309, 0xFFFBBF24)
            .backdropWash(0x16B45309, 0x221E3A8A)
            .motion(
                    AtmospherePack.MotionKind.DESERT_WIND,
                    0.8f,
                    new int[]{0xFFD97706, 0xFF1D4ED8, 0xFF0284C7, 0xFFB45309},
                    new int[]{0xFFFDE047, 0xFF38BDF8, 0xFFFBBF24, 0xFF60A5FA})
            .renderer(RENDERER)
            .build();
}
