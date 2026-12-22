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
import com.magiii.televipnext.design.atmosphere.core.scene.FlutterDriftScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Japan Sakura pack: sculpted notched cherry blossom icon, triple sakura crown,
 * flowering branch header, and 3D tumbling sakura-bira petals.
 */
public final class JapanSakuraPack {

    private JapanSakuraPack() {}

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return CultureBackdrops.japanSakura();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            ctx.glow.setColor(0x36F472B6);
            canvas.drawCircle(12f, 12f, 10.4f, ctx.glow);
            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1,
                    12f, 12.2f, 9.2f, 0xFFF472B6, 0xFFFBCFE8, 0xFFBE185D, true);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1, -3.4f, -1.4f, 2.5f, 0xFFF9A8D4, 0xFFFCE7F3, 0xFFDB2777, true);
            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1, 0.4f, -3.0f, 2.9f, 0xFFF472B6, 0xFFFBCFE8, 0xFFBE185D, true);
            AtmosphereVectorPrimitives.drawSculptedBlossom(
                    canvas, ctx.fill, ctx.accent, ctx.path1, 3.8f, -1.2f, 2.2f, 0xFFF9A8D4, 0xFFFCE7F3, 0xFFDB2777, true);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float y = Math.min(h * 0.32f, 10.5f * d);
            ctx.stroke.setColor(light ? 0xAA7C3E4A : 0xBBC08497);
            ctx.stroke.setStrokeWidth(2.0f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, y - 2f * d);
            ctx.path3.cubicTo(w * 0.32f, y + 8.5f * d, w * 0.66f, y - 4.5f * d, w, y + 4.5f * d);
            canvas.drawPath(ctx.path3, ctx.stroke);

            for (int i = 0; i < 9; i++) {
                float u = (i + 0.4f) / 9f;
                float x = u * w;
                float by = y + (float) Math.sin(u * Math.PI * 2.0) * 4.5f * d;
                float sway = (float) Math.sin(tSec * 1.8f + i) * 1.1f * d;
                float r = (4.1f + (i % 3) * 0.9f) * d;
                ctx.glow.setColor(ContrastGuard.withAlpha(0xFFF472B6, light ? 36 : 55));
                canvas.drawCircle(x + sway, by + 3.2f * d, r * 1.55f, ctx.glow);
                AtmosphereVectorPrimitives.drawSculptedBlossom(
                        canvas, ctx.fill, ctx.accent, ctx.path1, x + sway, by + 3.2f * d, r,
                        (i % 2 == 0) ? 0xFFF472B6 : 0xFFF9A8D4, 0xFFFCE7F3, 0xFFDB2777, true);
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new FlutterDriftScene(
                    pack.particleColorsLight, pack.particleColorsDark,
                    16f, 0.86f, 5.2f, 4,
                    (c, variant, r, scaleX3d, baseColor, alpha, light, ctx) -> {
                        int col = ContrastGuard.withAlpha(baseColor, alpha);
                        if (variant == 0) {
                            AtmosphereVectorPrimitives.drawSculptedBlossom(
                                    c, ctx.fill, ctx.accent, ctx.path1, 0f, 0f, r * 1.02f,
                                    col, ContrastGuard.withAlpha(0xFFFCE7F3, alpha),
                                    ContrastGuard.withAlpha(0xFFDB2777, Math.min(245, alpha + 20)), true);
                        } else {
                            ctx.fill.setColor(col);
                            ctx.path1.reset();
                            ctx.path1.moveTo(0f, -r * 0.82f);
                            ctx.path1.lineTo(r * 0.34f, -r * 1.28f);
                            ctx.path1.cubicTo(r * 1.04f, -r * 0.48f, r * 0.88f, r * 0.72f, 0f, r * 1.12f);
                            ctx.path1.cubicTo(-r * 0.88f, r * 0.72f, -r * 1.04f, -r * 0.48f, -r * 0.34f, -r * 1.28f);
                            ctx.path1.close();
                            c.drawPath(ctx.path1, ctx.fill);
                            ctx.accent.setColor(ContrastGuard.withAlpha(0xFFFFFFFF, Math.round(alpha * 0.36f)));
                            c.drawCircle(0f, r * 0.14f, r * 0.26f, ctx.accent);
                        }
                    });
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                for (int i = 0; i < 5; i++) {
                    c.save();
                    c.rotate(i * 72f);
                    p.reset();
                    p.moveTo(0f, -3f);
                    p.cubicTo(8f, -10f, 9f, -20f, 0f, -22f);
                    p.cubicTo(-9f, -20f, -8f, -10f, 0f, -3f);
                    c.drawPath(p, fill);
                    c.drawPath(p, stroke);
                    c.restore();
                }
                c.drawCircle(0f, 0f, 3.2f, stroke);
            } else {
                AtmosphereVectorPrimitives.drawSparkle4(c, fill, p, 0f, 0f, 15f);
                c.drawPath(p, stroke);
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_JAPAN_SAKURA)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackSakura, Keys.DesignPackSakuraDesc, Keys.DesignGreetingSakura)
            .accents(0xFFDB2777, 0xFFF472B6, 0xFFEC4899, 0xFFFBCFE8)
            .backdropWash(0x16EC4899, 0x1EF472B6)
            .motion(
                    AtmospherePack.MotionKind.FLUTTER_DRIFT,
                    0.95f,
                    new int[]{0xFFF472B6, 0xFFFB7185, 0xFFEC4899, 0xFFE11D48},
                    new int[]{0xFFFBCFE8, 0xFFF9A8D4, 0xFFFDA4AF, 0xFFF472B6})
            .renderer(RENDERER)
            .season((y, m, d) -> (m == 3 && d >= 20) || (m == 4 && d <= 20))
            .build();
}
