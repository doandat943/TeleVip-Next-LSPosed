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
import com.magiii.televipnext.design.atmosphere.core.scene.FireworkShowScene;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Happy New Year pack: launching rockets exploding into dual-ring chrysanthemum fireworks
 * with real gravity droop &amp; crackle trails, celebratory bunting header, and radiant burst badge icon.
 */
public final class NewYearFireworksPack {

    private NewYearFireworksPack() {}

    private static final int[] BUNTING_COLORS = {0xFF1D4ED8, 0xFFD97706, 0xFFDB2777, 0xFF0D9488};
    private static final int[] ICON_RAY_COLORS = {0xFFFDE047, 0xFF38BDF8, 0xFFF472B6};

    private static void drawCornerBurst(
            Canvas canvas, float cx, float cy, float r, int mainCol, int subCol, float alphaScale, float d, AtmosphereDrawContext ctx) {
        ctx.glow.setColor(ContrastGuard.withAlpha(mainCol, Math.round(40 * alphaScale)));
        canvas.drawCircle(cx, cy, r * 1.25f, ctx.glow);
        ctx.stroke.setStrokeWidth(Math.max(1.0f, 1.25f * d));
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(i * 30.0);
            boolean outer = (i % 2 == 0);
            float r1 = r * (outer ? 0.30f : 0.18f);
            float r2 = r * (outer ? 1.0f : 0.58f);
            float x2 = cx + (float) (Math.cos(a) * r2);
            float y2 = cy + (float) (Math.sin(a) * r2) + (outer ? r * 0.08f : 0f);
            ctx.stroke.setColor(ContrastGuard.withAlpha(outer ? mainCol : subCol, Math.round(215 * alphaScale)));
            canvas.drawLine(cx + (float) (Math.cos(a) * r1), cy + (float) (Math.sin(a) * r1), x2, y2, ctx.stroke);
            ctx.fill.setColor(ContrastGuard.withAlpha(outer ? subCol : mainCol, Math.round(230 * alphaScale)));
            canvas.drawCircle(x2, y2, (outer ? 1.05f : 0.8f) * d, ctx.fill);
        }
    }

    private static final AtmosphereRenderer RENDERER = new AtmosphereRenderer() {
        @Override
        public boolean hasBackdrop() {
            return true;
        }

        @Override
        public AmbientScene createBackdropScene(AtmospherePack pack) {
            return FestivalBackdrops.newYear();
        }

        @Override
        public void drawPackIcon(Canvas canvas, AtmosphereDrawContext ctx) {
            ctx.resetForEmblem();
            // Deep midnight sky circle with bursting gold + cyan + magenta firework chrysanthemum
            ctx.fill.setColor(0xFF0F172A);
            canvas.drawCircle(12f, 12f, 10.6f, ctx.fill);
            ctx.stroke.setColor(0xFF60A5FA);
            ctx.stroke.setStrokeWidth(0.75f);
            canvas.drawCircle(12f, 12f, 10.6f, ctx.stroke);

            ctx.glow.setColor(0x48FDE047);
            canvas.drawCircle(12f, 12f, 7.6f, ctx.glow);

            ctx.stroke.setStrokeWidth(1.15f);
            for (int i = 0; i < 12; i++) {
                double a = Math.toRadians(i * 30.0 - 90.0);
                boolean outer = (i % 2 == 0);
                float r1 = outer ? 2.4f : 1.4f;
                float r2 = outer ? 8.2f : 5.0f;
                float x1 = 12f + (float) (Math.cos(a) * r1);
                float y1 = 12f + (float) (Math.sin(a) * r1);
                float x2 = 12f + (float) (Math.cos(a) * r2);
                float y2 = 12f + (float) (Math.sin(a) * r2);
                ctx.stroke.setColor(ICON_RAY_COLORS[i % ICON_RAY_COLORS.length]);
                canvas.drawLine(x1, y1, x2, y2, ctx.stroke);
                ctx.fill.setColor(0xFFFFFFFF);
                canvas.drawCircle(x2, y2, outer ? 0.9f : 0.65f, ctx.fill);
            }
            ctx.fill.setColor(0xFFFEF08A);
            canvas.drawCircle(12f, 12f, 1.45f, ctx.fill);
        }

        @Override
        public void drawTitleAccessory(Canvas canvas, AtmosphereDrawContext ctx) {
            canvas.rotate(-10f);
            ctx.fill.setColor(0xFF1E3A8A);
            ctx.path1.reset();
            ctx.path1.moveTo(-4.6f, 0.9f);
            ctx.path1.lineTo(0f, -6.6f);
            ctx.path1.lineTo(4.6f, 0.9f);
            ctx.path1.close();
            canvas.drawPath(ctx.path1, ctx.fill);

            ctx.stroke.setColor(0xFFFACC15);
            ctx.stroke.setStrokeWidth(0.95f);
            canvas.drawLine(-2.9f, -1.6f, 1.8f, -3.5f, ctx.stroke);
            ctx.stroke.setColor(0xFF38BDF8);
            ctx.stroke.setStrokeWidth(0.75f);
            canvas.drawLine(-4.2f, 0.4f, 3.9f, -0.6f, ctx.stroke);
            ctx.stroke.setColor(0xFFFDE047);
            ctx.stroke.setStrokeWidth(0.5f);
            canvas.drawPath(ctx.path1, ctx.stroke);

            ctx.fill.setColor(0xFFFDE047);
            canvas.drawCircle(0f, -6.9f, 1.5f, ctx.fill);
            ctx.fill.setColor(0xFFF472B6);
            canvas.drawCircle(-1.2f, -3.2f, 0.72f, ctx.fill);
            ctx.fill.setColor(0xFFFEF08A);
            AtmosphereVectorPrimitives.drawStar(canvas, ctx.fill, ctx.path1, 4.4f, -5.0f, 1.45f, 0.62f, 5);
        }

        @Override
        public void drawHeaderDecor(Canvas canvas, int w, int h, float d, float tSec, boolean light, AtmosphereDrawContext ctx) {
            // Sleek celebratory bunting garland across top + 2 staggered organic corner bursts (no dandelion row!)
            float topY = 2.0f * d;
            float dip = Math.min(h * 0.25f, 6.2f * d);
            ctx.stroke.setColor(light ? 0xCC1E3A8A : 0xCCFDE047);
            ctx.stroke.setStrokeWidth(1.1f * d);
            ctx.path3.reset();
            ctx.path3.moveTo(0f, topY);
            ctx.path3.quadTo(w * 0.50f, topY + dip * 2.1f, w, topY);
            canvas.drawPath(ctx.path3, ctx.stroke);

            int flags = 11;
            for (int i = 0; i < flags; i++) {
                float u = (i + 0.5f) / (float) flags;
                float fx = u * w;
                float fy = topY + 4f * dip * 1.05f * u * (1f - u);
                int flagCol = light ? BUNTING_COLORS[i % BUNTING_COLORS.length]
                        : (i % 2 == 0 ? 0xFFFDE047 : (i % 4 == 1 ? 0xFF38BDF8 : 0xFFF472B6));
                ctx.fill.setColor(ContrastGuard.withAlpha(flagCol, light ? 205 : 220));
                ctx.path1.reset();
                ctx.path1.moveTo(fx - 4.2f * d, fy);
                ctx.path1.lineTo(fx + 4.2f * d, fy);
                ctx.path1.lineTo(fx, fy + 7.2f * d);
                ctx.path1.close();
                canvas.drawPath(ctx.path1, ctx.fill);
            }

            // Two staggered breathing corner bursts
            float b1 = 0.58f + 0.42f * (float) Math.sin(tSec * 1.9f);
            float b2 = 0.58f + 0.42f * (float) Math.sin(tSec * 1.9f + 2.3f);
            drawCornerBurst(canvas, w * 0.12f, Math.min(h * 0.52f, 15f * d), (7.5f + 4.5f * b1) * d,
                    light ? 0xFF1D4ED8 : 0xFFFDE047, light ? 0xFFD97706 : 0xFF38BDF8, b1, d, ctx);
            drawCornerBurst(canvas, w * 0.88f, Math.min(h * 0.50f, 14f * d), (7.5f + 4.5f * b2) * d,
                    light ? 0xFFDB2777 : 0xFFF472B6, light ? 0xFF0D9488 : 0xFFA78BFA, b2, d, ctx);
        }

        @Override
        public AmbientScene createAmbientScene(AtmospherePack pack) {
            return new FireworkShowScene();
        }

        @Override
        public void drawWallpaperMotif(Canvas c, boolean alt, Paint stroke, Paint fill, Path p) {
            for (int i = 0; i < 12; i++) {
                c.save();
                c.rotate(i * 30f);
                boolean outer = (i % 2 == 0);
                c.drawLine(0f, -5f, 0f, outer ? -20f : -12f, stroke);
                if (outer) c.drawCircle(0f, -22.5f, 2.0f, fill);
                c.restore();
            }
        }
    };

    public static final AtmospherePack PACK = AtmospherePack.builder(AtmospherePacks.ID_NEW_YEAR_FIREWORKS)
            .category(AtmospherePack.Category.FESTIVALS)
            .keys(Keys.DesignPackNewYear, Keys.DesignPackNewYearDesc, Keys.DesignGreetingNewYear)
            .accents(0xFF2563EB, 0xFF60A5FA, 0xFFD97706, 0xFFFDE047)
            .backdropWash(0x162563EB, 0x223B82F6)
            .motion(
                    AtmospherePack.MotionKind.FIREWORK_BURST,
                    1.0f,
                    new int[]{0xFF1D4ED8, 0xFFD97706, 0xFFDB2777, 0xFF0D9488},
                    new int[]{0xFFFDE047, 0xFF38BDF8, 0xFFF472B6, 0xFFA78BFA})
            .renderer(RENDERER)
            .season((y, m, d) -> (m == 12 && d == 31) || (m == 1 && d <= 3))
            .build();
}
