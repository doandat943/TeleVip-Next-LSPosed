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
import com.magiii.televipnext.design.atmosphere.core.scene.SacredGeometryScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Islamic Sacred Geometry (Quran / Mushaf illumination) pack.
 * Strictly non-figurative geometric craftsmanship: emerald &amp; antique gold Rub el Hizb
 * 8-pointed stars, ogee arch tracery, pierced Fanous lanterns, and calm rotating corner rosettes.
 */
public final class IslamicQuranPack {

    private IslamicQuranPack() {}

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return CultureBackdrops.islamicQuran();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Full-bleed emerald & antique gold Mushaf Rub el Hizb seal
            AtmosphereVectorPrimitives.drawRubElHizb(
                    canvas, ctx.fill, ctx.stroke, ctx.rect1,
                    12f, 12f, 10.6f, 0xFF047857, 0xFFFBBF24, 1.0f);
            ctx.fill.setColor(0xFF064E3B);
            canvas.drawCircle(12f, 12f, 4.6f, ctx.fill);
            ctx.stroke.setColor(0xFFFDE047);
            ctx.stroke.setStrokeWidth(0.75f);
            canvas.drawCircle(12f, 12f, 4.6f, ctx.stroke);
            ctx.fill.setColor(0xFFFEF08A);
            canvas.drawCircle(12f, 12f, 1.9f, ctx.fill);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            AtmosphereVectorPrimitives.drawRubElHizb(
                    canvas, ctx.fill, ctx.stroke, ctx.rect1,
                    0f, -3.0f, 5.2f, 0xFF047857, 0xFFFBBF24, 0.7f);
            ctx.fill.setColor(0xFF064E3B);
            canvas.drawCircle(0f, -3.0f, 2.15f, ctx.fill);
            ctx.stroke.setColor(0xFFFDE047);
            ctx.stroke.setStrokeWidth(0.55f);
            canvas.drawCircle(0f, -3.0f, 2.15f, ctx.stroke);
            ctx.fill.setColor(0xFFFEF08A);
            canvas.drawCircle(0f, -3.0f, 0.9f, ctx.fill);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            int arches = 5;
            float aw = w / (float) arches;
            float topY = 2.0f * d;
            float archH = Math.min(h * 0.36f, 10.5f * d);
            int gold = light ? 0xFFB45309 : 0xFFFDE047;
            int emerald = light ? 0xFF047857 : 0xFF10B981;

            ctx.stroke.setColor(ContrastGuard.withAlpha(gold, 200));
            ctx.stroke.setStrokeWidth(1.25f * d);
            ctx.path3.reset();
            for (int i = 0; i < arches; i++) {
                float sx = i * aw;
                float mx = sx + aw * 0.5f;
                if (i == 0) ctx.path3.moveTo(sx, topY);
                ctx.path3.quadTo(sx + aw * 0.25f, topY + archH * 0.12f, mx, topY + archH);
                ctx.path3.quadTo(sx + aw * 0.75f, topY + archH * 0.12f, sx + aw, topY);
            }
            canvas.drawPath(ctx.path3, ctx.stroke);

            for (int i = 0; i < arches; i++) {
                float mx = (i + 0.5f) * aw;
                float sway = (float) Math.sin(tSec * 1.5f + i * 1.1f) * 0.9f * d;
                float pulse = 0.72f + 0.28f * (float) Math.sin(tSec * 2.0f + i * 1.2f);
                float cy = topY + archH + 5.2f * d;

                ctx.stroke.setColor(gold);
                ctx.stroke.setStrokeWidth(0.85f * d);
                canvas.drawLine(mx, topY + archH - 0.5f * d, mx + sway, cy - 4.0f * d, ctx.stroke);

                if (i % 2 == 0) {
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round((light ? 34 : 52) * pulse)));
                    canvas.drawCircle(mx + sway, cy, 7.2f * d, ctx.glow);
                    AtmosphereVectorPrimitives.drawRubElHizb(
                            canvas, ctx.fill, ctx.stroke, ctx.rect1,
                            mx + sway, cy, 4.9f * d, emerald, gold, 0.75f * d);
                    ctx.fill.setColor(0xFFFEF08A);
                    canvas.drawCircle(mx + sway, cy, 1.0f * d, ctx.fill);
                } else {
                    ctx.glow.setColor(ContrastGuard.withAlpha(0xFF10B981, Math.round((light ? 32 : 52) * pulse)));
                    canvas.drawCircle(mx + sway, cy + 0.5f * d, 7.8f * d, ctx.glow);
                    ctx.path1.reset();
                    ctx.path1.moveTo(mx + sway, cy - 4.4f * d);
                    ctx.path1.lineTo(mx + sway + 3.4f * d, cy - 1.4f * d);
                    ctx.path1.lineTo(mx + sway + 2.4f * d, cy + 3.6f * d);
                    ctx.path1.lineTo(mx + sway - 2.4f * d, cy + 3.6f * d);
                    ctx.path1.lineTo(mx + sway - 3.4f * d, cy - 1.4f * d);
                    ctx.path1.close();
                    ctx.fill.setColor(emerald);
                    canvas.drawPath(ctx.path1, ctx.fill);
                    ctx.stroke.setColor(gold);
                    ctx.stroke.setStrokeWidth(0.8f * d);
                    canvas.drawPath(ctx.path1, ctx.stroke);
                    ctx.fill.setColor(0xFFFEF08A);
                    canvas.drawCircle(mx + sway, cy + 0.4f * d, 1.25f * d, ctx.fill);
                }
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new SacredGeometryScene();
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                c.drawRect(-12f, -12f, 12f, 12f, fill);
                c.drawRect(-12f, -12f, 12f, 12f, stroke);
                c.save();
                c.rotate(45f);
                c.drawRect(-12f, -12f, 12f, 12f, stroke);
                c.restore();
                c.drawCircle(0f, 0f, 5f, stroke);
            } else {
                AtmosphereVectorPrimitives.drawCrescent(c, fill, p, 0f, 0f, 16f);
                c.drawPath(p, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_ISLAMIC_QURAN)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackIslamicQuran, Keys.DesignPackIslamicQuranDesc, Keys.DesignGreetingIslamicQuran)
            .accents(0xFF047857, 0xFF34D399, 0xFFB45309, 0xFFFBBF24)
            .backdropWash(0x16047857, 0x22065F46)
            .motion(
                    AtmospherePack.MotionKind.SACRED_GEOMETRY,
                    0.85f,
                    new int[]{0xFF047857, 0xFFB45309, 0xFF0D9488, 0xFFD97706},
                    new int[]{0xFFFDE047, 0xFF34D399, 0xFFFBBF24, 0xFF5EEAD4})
            .renderer(RENDERER)
            .build();
}
