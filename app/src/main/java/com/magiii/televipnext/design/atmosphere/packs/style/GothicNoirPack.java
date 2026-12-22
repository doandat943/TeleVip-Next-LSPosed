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
import com.magiii.televipnext.design.atmosphere.core.scene.GothicVignetteScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Gothic Noir fashion &amp; cathedral aesthetic pack: pointed lancet arches with silver tracery,
 * layered crimson velvet roses, and counter-flowing tumbling petals + rising ash/candle embers.
 */
public final class GothicNoirPack {

    private GothicNoirPack() {}

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return StyleBackdrops.gothicNoir();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Full-bleed pointed cathedral lancet arch framing a layered velvet oxblood rose
            ctx.path1.reset();
            ctx.path1.moveTo(4.6f, 21.0f);
            ctx.path1.lineTo(4.6f, 11.2f);
            ctx.path1.quadTo(5.2f, 5.2f, 12.0f, 2.6f);
            ctx.path1.quadTo(18.8f, 5.2f, 19.4f, 11.2f);
            ctx.path1.lineTo(19.4f, 21.0f);
            ctx.path1.close();
            ctx.fill.setColor(0xFF1F1722);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.stroke.setColor(0xFFCBD5E1);
            ctx.stroke.setStrokeWidth(1.05f);
            canvas.drawPath(ctx.path1, ctx.stroke);
            ctx.stroke.setColor(0x8894A3B8);
            ctx.stroke.setStrokeWidth(0.7f);
            canvas.drawLine(12f, 3.0f, 12f, 7.2f, ctx.stroke);

            AtmosphereVectorPrimitives.drawLayeredRose(
                    canvas, ctx.fill, ctx.stroke, ctx.path1,
                    12f, 13.4f, 5.2f, 0xFF881337, 0xFFBE123C, 0xFFFDA4AF);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.path1.reset();
            ctx.path1.moveTo(-5.4f, 1.4f);
            ctx.path1.lineTo(-5.4f, -1.6f);
            ctx.path1.quadTo(-4.8f, -5.6f, 0f, -7.2f);
            ctx.path1.quadTo(4.8f, -5.6f, 5.4f, -1.6f);
            ctx.path1.lineTo(5.4f, 1.4f);
            ctx.path1.close();
            ctx.fill.setColor(0xFF1F1722);
            canvas.drawPath(ctx.path1, ctx.fill);
            ctx.stroke.setColor(0xFFCBD5E1);
            ctx.stroke.setStrokeWidth(0.8f);
            canvas.drawPath(ctx.path1, ctx.stroke);
            AtmosphereVectorPrimitives.drawLayeredRose(
                    canvas, ctx.fill, ctx.stroke, ctx.path1,
                    0f, -2.0f, 3.1f, 0xFF881337, 0xFFBE123C, 0xFFFDA4AF);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            int arches = 5;
            float aw = w / (float) arches;
            float topY = 2.0f * d;
            float archH = Math.min(h * 0.42f, 12.0f * d);
            int iron = light ? 0xBB334155 : 0xCC94A3B8;
            ctx.stroke.setColor(iron);
            ctx.stroke.setStrokeWidth(1.3f * d);
            ctx.path3.reset();
            for (int i = 0; i < arches; i++) {
                float sx = i * aw;
                float mx = sx + aw * 0.5f;
                if (i == 0) ctx.path3.moveTo(sx, topY);
                ctx.path3.quadTo(sx + aw * 0.12f, topY + archH * 0.85f, mx, topY + archH);
                ctx.path3.quadTo(sx + aw * 0.88f, topY + archH * 0.85f, sx + aw, topY);
            }
            canvas.drawPath(ctx.path3, ctx.stroke);

            for (int i = 0; i < arches; i++) {
                float mx = (i + 0.5f) * aw;
                float sway = (float) Math.sin(tSec * 1.4f + i * 1.2f) * 0.8f * d;
                float pulse = 0.72f + 0.28f * (float) Math.sin(tSec * 1.8f + i);
                float cy = topY + archH + 3.2f * d;
                if (i % 2 == 0) {
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFF9F1239, Math.round((light ? 30 : 52) * pulse)));
                    canvas.drawCircle(mx, cy, 7.0f * d, ctx.glow);
                    AtmosphereVectorPrimitives.drawLayeredRose(
                            canvas, ctx.fill, ctx.stroke, ctx.path1,
                            mx, cy, 4.6f * d,
                            light ? 0xFF881337 : 0xFFBE123C,
                            light ? 0xFFBE123C : 0xFFE11D48,
                            0xFFFDA4AF);
                } else {
                    ctx.stroke.setColor(iron);
                    ctx.stroke.setStrokeWidth(0.85f * d);
                    canvas.drawLine(mx, topY + archH - 0.5f * d, mx + sway, cy + 1.0f * d, ctx.stroke);
                    ctx.path1.reset();
                    ctx.path1.moveTo(mx + sway, cy - 1.0f * d);
                    ctx.path1.lineTo(mx + sway + 2.4f * d, cy + 2.5f * d);
                    ctx.path1.lineTo(mx + sway, cy + 6.0f * d);
                    ctx.path1.lineTo(mx + sway - 2.4f * d, cy + 2.5f * d);
                    ctx.path1.close();
                    ctx.fill.setColor(light ? 0xFF475569 : 0xFFCBD5E1);
                    canvas.drawPath(ctx.path1, ctx.fill);
                }
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new GothicVignetteScene();
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                p.reset();
                p.moveTo(-14f, 16f);
                p.lineTo(-14f, -2f);
                p.quadTo(-12f, -16f, 0f, -22f);
                p.quadTo(12f, -16f, 14f, -2f);
                p.lineTo(14f, 16f);
                p.close();
                c.drawPath(p, fill);
                c.drawPath(p, stroke);
            } else {
                AtmosphereVectorPrimitives.drawLayeredRose(c, fill, stroke, p, 0f, 0f, 14f,
                        fill.getColor(), fill.getColor(), stroke.getColor());
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_GOTHIC_NOIR)
            .category(AtmospherePack.Category.STYLE)
            .keys(Keys.DesignPackGothic, Keys.DesignPackGothicDesc, Keys.DesignGreetingGothic)
            .accents(0xFF881337, 0xFFFB7185, 0xFF475569, 0xFFCBD5E1)
            .backdropWash(0x18881337, 0x264C0519)
            .motion(
                    AtmospherePack.MotionKind.GOTHIC_VEIL,
                    0.85f,
                    new int[]{0xFF881337, 0xFF334155, 0xFFBE123C, 0xFF475569},
                    new int[]{0xFFE11D48, 0xFFCBD5E1, 0xFF9F1239, 0xFFFDA4AF})
            .renderer(RENDERER)
            .build();
}
