package com.magiii.televipnext.design.atmosphere.packs.vietnam;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import com.magiii.televipnext.core.calendar.LunarCalendar;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereRenderer;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereVectorPrimitives;
import com.magiii.televipnext.design.atmosphere.core.backdrop.VietnamBackdrops;
import com.magiii.televipnext.design.atmosphere.core.scene.RisingLanternEmberScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Vietnamese Mid-Autumn (Tết Trung Thu) pack: glowing harvest full moon, Đèn Ông Sao star
 * lanterns, cloud wisps, and gently rising floating sky lanterns.
 */
public final class MidAutumnPack {

    private MidAutumnPack() {}

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return VietnamBackdrops.midAutumn();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Full indigo-amber moon badge with crimson-gold Đèn Ông Sao
            ctx.glow.setColor(0x40FBBF24);
            canvas.drawCircle(11.0f, 11.2f, 9.2f, ctx.glow);
            ctx.fill.setColor(0xFFFACC15);
            canvas.drawCircle(10.6f, 10.8f, 6.2f, ctx.fill);
            ctx.stroke.setColor(0xFFB45309);
            ctx.stroke.setStrokeWidth(0.75f);
            canvas.drawCircle(10.6f, 10.8f, 6.2f, ctx.stroke);

            ctx.fill.setColor(0xFFDC2626);
            AtmosphereVectorPrimitives.drawStar(canvas, ctx.fill, ctx.path1, 16.4f, 15.6f, 5.2f, 2.2f, 5);
            ctx.stroke.setColor(0xFFFDE047);
            ctx.stroke.setStrokeWidth(0.7f);
            canvas.drawPath(ctx.path1, ctx.stroke);
            ctx.fill.setColor(0xFFFFFBEB);
            canvas.drawCircle(16.4f, 15.6f, 1.3f, ctx.fill);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.fill.setColor(0xFFFDE047);
            canvas.drawCircle(0f, -3.2f, 3.1f, ctx.fill);
            ctx.fill.setColor(0xFFF59E0B);
            AtmosphereVectorPrimitives.drawStar(canvas, ctx.fill, ctx.path1, -4.6f, -1.6f, 1.7f, 0.72f, 5);
            AtmosphereVectorPrimitives.drawStar(canvas, ctx.fill, ctx.path1, 4.8f, -2.4f, 1.4f, 0.62f, 5);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float topY = 2.0f * d;
            float moonX = w - 34f * d;
            float moonY = Math.min(h * 0.44f, 13.5f * d);
            float glow = 0.76f + 0.24f * (float) Math.sin(tSec * 1.5f);

            ctx.glow.setColor(ContrastGuard.withAlpha(light ? 0xFFF59E0B : 0xFFFDE047, Math.round((light ? 42 : 34) * glow)));
            canvas.drawCircle(moonX, moonY, 17f * d, ctx.glow);
            ctx.glow.setColor(ContrastGuard.withAlpha(light ? 0xFFD97706 : 0xFFFBBF24, Math.round((light ? 72 : 62) * glow)));
            canvas.drawCircle(moonX, moonY, 11.5f * d, ctx.glow);
            ctx.fill.setColor(light ? 0xFFFACC15 : 0xFFFEF08A);
            canvas.drawCircle(moonX, moonY, 8.0f * d, ctx.fill);
            if (light) {
                ctx.stroke.setColor(0x99B45309);
                ctx.stroke.setStrokeWidth(0.8f * d);
                canvas.drawCircle(moonX, moonY, 8.0f * d, ctx.stroke);
            }

            // Drifting cloud wisp brushing lower moon rim
            float cloudDx = (float) Math.sin(tSec * 0.65f) * 4f * d;
            ctx.fill.setColor(ContrastGuard.withAlpha(light ? 0xFFCBD5E1 : 0xFF94A3B8, light ? 95 : 70));
            ctx.rect1.set(moonX - 18f * d + cloudDx, moonY + 3.2f * d, moonX + 6f * d + cloudDx, moonY + 8.0f * d);
            canvas.drawRoundRect(ctx.rect1, 3f * d, 3f * d, ctx.fill);

            for (int i = 0; i < 6; i++) {
                float x = (0.07f + i * 0.135f) * w;
                float drop = ((i % 2 == 0) ? 10.5f : 15.5f) * d;
                float sway = (float) Math.sin(tSec * 1.7f + i * 1.1f) * 1.2f * d;
                float tw = 0.62f + 0.38f * (float) Math.sin(tSec * 2.5f + i * 1.3f);

                ctx.stroke.setColor(ContrastGuard.withAlpha(0xFFF59E0B, light ? 130 : 165));
                ctx.stroke.setStrokeWidth(0.85f * d);
                canvas.drawLine(x, topY, x + sway, drop - 2.5f * d, ctx.stroke);

                int starCol = (i % 2 == 0) ? 0xFFF59E0B : 0xFFEF4444;
                ctx.glow.setColor(ContrastGuard.withAlpha(starCol, Math.round(52 * tw)));
                canvas.drawCircle(x + sway, drop, 7.2f * d, ctx.glow);
                ctx.fill.setColor(ContrastGuard.withAlpha(starCol, Math.round(235 * tw)));
                AtmosphereVectorPrimitives.drawStar(canvas, ctx.fill, ctx.path1,
                        x + sway, drop, (i % 2 == 0 ? 4.9f : 3.9f) * d, 2.0f * d, 5);
                ctx.fill.setColor(ContrastGuard.withAlpha(0xFFFFFBEB, Math.round(215 * tw)));
                canvas.drawCircle(x + sway, drop, 1.3f * d, ctx.fill);
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new RisingLanternEmberScene(
                    RisingLanternEmberScene.Style.SKY_LANTERN,
                    pack.particleColorsLight, pack.particleColorsDark);
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                AtmosphereVectorPrimitives.drawCrescent(c, fill, p, 0f, 0f, 17f);
                c.drawPath(p, stroke);
            } else {
                AtmosphereVectorPrimitives.drawStar(c, fill, p, 0f, 0f, 15f, 6.5f, 5);
                c.drawPath(p, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_MID_AUTUMN)
            .category(AtmospherePack.Category.VIETNAM)
            .keys(Keys.DesignPackMidAutumn, Keys.DesignPackMidAutumnDesc, Keys.DesignGreetingMidAutumn)
            .accents(0xFFD97706, 0xFFFBBF24, 0xFF4F46E5, 0xFF818CF8)
            .backdropWash(0x16D97706, 0x226366F1)
            .motion(
                    AtmospherePack.MotionKind.RISING_LANTERN,
                    0.85f,
                    new int[]{0xFFD97706, 0xFFEA580C, 0xFFB45309, 0xFF4F46E5},
                    new int[]{0xFFFDE047, 0xFFFBBF24, 0xFFFB7185, 0xFFA5B4FC})
            .renderer(RENDERER)
            .season(LunarCalendar::isMidAutumnSeason)
            .build();
}
