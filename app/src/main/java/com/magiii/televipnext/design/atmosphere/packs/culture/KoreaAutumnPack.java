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
 * Korea Autumn pack: crimson 5-lobed maple leaf paired with golden fan-shaped ginkgo leaf,
 * swaying canopy header, and 3D tumbling autumn foliage.
 */
public final class KoreaAutumnPack {

    private KoreaAutumnPack() {}

    private static final int[] CANOPY_COLORS = {0xFFDC2626, 0xFFEA580C, 0xFFF59E0B, 0xFFD97706};

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return CultureBackdrops.koreaAutumn();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            canvas.save();
            canvas.translate(15.8f, 13.8f);
            canvas.rotate(18f);
            AtmosphereVectorPrimitives.drawGinkgoLeaf(canvas, ctx.fill, ctx.stroke, ctx.path1, 6.2f, 0xFFFBBF24, 0xFF92400E);
            canvas.restore();
            canvas.save();
            canvas.translate(9.6f, 11.4f);
            canvas.rotate(-14f);
            AtmosphereVectorPrimitives.drawMapleLeaf(canvas, ctx.fill, ctx.stroke, ctx.path1, 7.6f, 0xFFDC2626, 0xFF7C2D12);
            canvas.restore();
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            canvas.rotate(-8f);
            canvas.translate(0f, -1.6f);
            AtmosphereVectorPrimitives.drawMapleLeaf(canvas, ctx.fill, ctx.stroke, ctx.path1, 4.4f, 0xFFEA580C, 0xFF7C2D12);
            ctx.fill.setColor(0xFFFBBF24);
            canvas.drawCircle(4.0f, 1.4f, 1.25f, ctx.fill);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            float y = Math.min(h * 0.30f, 9.5f * d);
            ctx.stroke.setColor(light ? 0x889A3412 : 0x99F59E0B);
            ctx.stroke.setStrokeWidth(1.25f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, y);
            ctx.path3.quadTo(w * 0.5f, y + 7f * d, w, y);
            canvas.drawPath(ctx.path3, ctx.stroke);

            for (int i = 0; i < 9; i++) {
                float u = (i + 0.5f) / 9f;
                float x = u * w;
                float wy = y + 4f * 3.5f * d * u * (1f - u);
                float sway = (float) Math.sin(tSec * 1.6f + i * 0.8f) * 1.8f * d;
                int c = CANOPY_COLORS[i % CANOPY_COLORS.length];
                canvas.save();
                canvas.translate(x + sway, wy + 5.6f * d);
                canvas.rotate((i % 2 == 0 ? -16f : 16f) + sway * 1.6f);
                ctx.glow.setColor(ContrastGuard.withAlpha(c, light ? 30 : 48));
                canvas.drawCircle(0f, 0f, 7.2f * d, ctx.glow);
                if (i % 3 == 1) {
                    AtmosphereVectorPrimitives.drawGinkgoLeaf(canvas, ctx.fill, ctx.stroke, ctx.path1,
                            5.2f * d, ContrastGuard.withAlpha(0xFFFBBF24, light ? 225 : 240), 0xFF92400E);
                } else {
                    AtmosphereVectorPrimitives.drawMapleLeaf(canvas, ctx.fill, ctx.stroke, ctx.path1,
                            5.4f * d, ContrastGuard.withAlpha(c, light ? 220 : 240), 0xFF7C2D12);
                }
                canvas.restore();
            }
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new FlutterDriftScene(
                    pack.particleColorsLight, pack.particleColorsDark,
                    18f, 0.96f, 5.4f, 3,
                    (c, variant, r, scaleX3d, baseColor, alpha, light, ctx) -> {
                        if (variant == 1) {
                            AtmosphereVectorPrimitives.drawGinkgoLeaf(
                                    c, ctx.fill, ctx.stroke, ctx.path1, r,
                                    ContrastGuard.withAlpha(light ? 0xFFD97706 : 0xFFFBBF24, alpha),
                                    ContrastGuard.withAlpha(0xFF78350F, Math.round(alpha * 0.6f)));
                        } else {
                            AtmosphereVectorPrimitives.drawMapleLeaf(
                                    c, ctx.fill, ctx.stroke, ctx.path1, r * 1.02f,
                                    ContrastGuard.withAlpha(baseColor, alpha),
                                    ContrastGuard.withAlpha(0xFF7C2D12, Math.round(alpha * 0.55f)));
                        }
                    });
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            if (alt) {
                AtmosphereVectorPrimitives.drawMapleLeaf(c, fill, stroke, p, 16f, fill.getColor(), stroke.getColor());
            } else {
                AtmosphereVectorPrimitives.drawGinkgoLeaf(c, fill, stroke, p, 15f, fill.getColor(), stroke.getColor());
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_KOREA_AUTUMN)
            .category(AtmospherePack.Category.CULTURE)
            .keys(Keys.DesignPackKoreaAutumn, Keys.DesignPackKoreaAutumnDesc, Keys.DesignGreetingKoreaAutumn)
            .accents(0xFFC2410C, 0xFFFB923C, 0xFFB45309, 0xFFFBBF24)
            .backdropWash(0x16EA580C, 0x1EEA580C)
            .motion(
                    AtmospherePack.MotionKind.FLUTTER_DRIFT,
                    0.9f,
                    new int[]{0xFFDC2626, 0xFFEA580C, 0xFFD97706, 0xFFB45309},
                    new int[]{0xFFF87171, 0xFFFB923C, 0xFFFBBF24, 0xFFFDE047})
            .renderer(RENDERER)
            .season((y, m, d) -> (m == 10 && d >= 15) || (m == 11 && d <= 20))
            .build();
}
