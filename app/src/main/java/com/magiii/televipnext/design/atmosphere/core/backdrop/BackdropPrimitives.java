package com.magiii.televipnext.design.atmosphere.core.backdrop;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Shared pure-Java base class and zero-allocation Canvas drawing primitives for full-bleed
 * thematic Atmosphere world backdrops rendered behind UI cards and chat messages.
 */
public final class BackdropPrimitives {

    private BackdropPrimitives() {}

    /** Base class caching viewport dimensions and handling reduced-motion/resize cleanly. */
    public abstract static class BaseBackdropScene implements AmbientScene {
        protected int cachedW = -1;
        protected int cachedH = -1;
        protected boolean cachedLight = false;
        protected boolean hasShaders = false;
        protected int elementCount = 1;

        @Override
        public void init(int w, int h, float density, float effectiveDensity, boolean light, long seed) {
            cachedLight = light;
            hasShaders = false;
        }

        @Override
        public void onResize(int w, int h, int oldW, int oldH) {
            hasShaders = false;
        }

        @Override
        public void step(float dt, float tSec, int w, int h, float density) {}

        @Override
        public int getActiveElementCount() {
            return elementCount;
        }

        protected boolean needsShaderRebuild(int w, int h, boolean light) {
            return !hasShaders || cachedW != w || cachedH != h || cachedLight != light;
        }

        protected void markShadersBuilt(int w, int h, boolean light) {
            cachedW = w;
            cachedH = h;
            cachedLight = light;
            hasShaders = true;
        }
    }

    public static LinearGradient verticalSky(int h, int[] colors, float[] stops) {
        return new LinearGradient(0f, 0f, 0f, Math.max(1f, h), colors, stops, Shader.TileMode.CLAMP);
    }

    public static RadialGradient radialGlow(float cx, float cy, float r, int innerCol, int outerCol) {
        return new RadialGradient(cx, cy, Math.max(1f, r), innerCol, outerCol, Shader.TileMode.CLAMP);
    }

    /** Draws a continuous layered mountain / karst ridge anchored to the bottom of the screen. */
    public static void drawRidge(
            Canvas canvas, Paint fill, Path p, int w, int h,
            float[] normPoints, int color) {
        if (normPoints == null || normPoints.length < 4) return;
        p.reset();
        p.moveTo(0f, h);
        for (int i = 0; i < normPoints.length; i += 2) {
            p.lineTo(normPoints[i] * w, normPoints[i + 1] * h);
        }
        p.lineTo(w, h);
        p.close();
        fill.setShader(null);
        fill.setColor(color);
        canvas.drawPath(p, fill);
    }

    /** Draws a silhouetted city skyline along the bottom with subtle glowing window lights. */
    public static void drawSkyline(
            Canvas canvas, Paint fill, Path p, int w, int h, float d,
            float baseRatioY, float maxHeightRatio, int buildingCol, int windowCol, int windowAltCol,
            float twinklePhase) {
        float baseY = h * baseRatioY;
        float maxH = h * maxHeightRatio;
        // Deterministic asymmetric skyscraper profile
        float[] widths = {0.07f, 0.055f, 0.09f, 0.06f, 0.08f, 0.05f, 0.10f, 0.065f, 0.085f, 0.06f, 0.09f, 0.075f, 0.08f, 0.06f};
        float[] heights = {0.42f, 0.68f, 0.52f, 0.88f, 0.60f, 0.44f, 0.96f, 0.58f, 0.76f, 0.48f, 0.84f, 0.64f, 0.50f, 0.72f};

        fill.setShader(null);
        float x = 0f;
        for (int i = 0; i < widths.length; i++) {
            float bw = widths[i] * w + 1f;
            float bh = heights[i] * maxH;
            float top = baseY - bh;
            fill.setColor(buildingCol);
            canvas.drawRect(x, top, x + bw, h, fill);

            // Subtle antenna spire on tallest towers
            if (heights[i] > 0.80f) {
                canvas.drawRect(x + bw * 0.46f, top - 12f * d, x + bw * 0.54f, top, fill);
            }

            // Tiny crisp lit window grid
            int cols = Math.max(2, Math.round(bw / (6.5f * d)));
            int rows = Math.max(2, Math.min(8, Math.round(bh / (8.5f * d))));
            float stepX = bw / (cols + 1);
            float stepY = Math.min(bh / (rows + 1), 8.5f * d);
            float winW = Math.max(1.2f, 1.9f * d);
            float winH = Math.max(1.2f, 2.2f * d);
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int hash = (i * 31 + r * 17 + c * 13) & 0xF;
                    if (hash < 9) continue;
                    float tw = 0.65f + 0.35f * (float) Math.sin(twinklePhase * 1.4f + i + r * 0.7f + c);
                    int col = (hash % 3 == 0) ? windowAltCol : windowCol;
                    fill.setColor(ContrastGuard.withAlpha(col, Math.round(ContrastGuard.alpha(col) * tw)));
                    float wx = x + (c + 1) * stepX - winW * 0.5f;
                    float wy = top + (r + 1) * stepY - winH * 0.5f;
                    canvas.drawRect(wx, wy, wx + winW, wy + winH, fill);
                }
            }
            x += bw - 1f;
        }
    }

    /** Draws a classic curved palm-tree silhouette anchored at {@code (baseX, baseY)}. */
    public static void drawPalmTree(
            Canvas canvas, Paint fill, Paint stroke, Path p,
            float baseX, float baseY, float height, float lean, float d,
            int trunkCol, int rimCol) {
        float topX = baseX + lean;
        float topY = baseY - height;
        float ctrlX = baseX + lean * 0.25f;
        float ctrlY = baseY - height * 0.52f;

        stroke.setColor(trunkCol);
        stroke.setStrokeWidth(Math.max(3f, 5.8f * d));
        p.reset();
        p.moveTo(baseX, baseY);
        p.quadTo(ctrlX, ctrlY, topX, topY);
        canvas.drawPath(p, stroke);

        if (ContrastGuard.alpha(rimCol) > 0) {
            stroke.setColor(rimCol);
            stroke.setStrokeWidth(Math.max(0.8f, 1.1f * d));
            canvas.drawPath(p, stroke);
        }

        // 7 gracefully drooping fronds
        float[] degs = {-155f, -125f, -88f, -45f, -10f, 22f, 152f};
        float[] lens = {0.42f, 0.50f, 0.46f, 0.52f, 0.44f, 0.38f, 0.36f};
        fill.setShader(null);
        for (int i = 0; i < degs.length; i++) {
            canvas.save();
            canvas.translate(topX, topY);
            canvas.rotate(degs[i]);
            float len = height * lens[i];
            p.reset();
            p.moveTo(0f, 0f);
            p.quadTo(len * 0.52f, -len * 0.26f, len, len * 0.14f);
            p.quadTo(len * 0.46f, -len * 0.02f, 0f, len * 0.07f);
            p.close();
            fill.setColor(trunkCol);
            canvas.drawPath(p, fill);
            if (ContrastGuard.alpha(rimCol) > 0) {
                stroke.setColor(rimCol);
                stroke.setStrokeWidth(Math.max(0.7f, 0.85f * d));
                canvas.drawPath(p, stroke);
            }
            canvas.restore();
        }
    }

    /** Draws a subtle glowing 3D perspective synth grid from {@code horizonY} down to {@code h}. */
    public static void drawPerspectiveGrid(
            Canvas canvas, Paint stroke, int w, int h, float d,
            float horizonY, float scrollProgress, int lineCol, int accentCol) {
        float vanishX = w * 0.5f;
        float floorH = Math.max(1f, h - horizonY);

        // Glowing horizon line
        stroke.setColor(accentCol);
        stroke.setStrokeWidth(Math.max(1.5f, 2.2f * d));
        canvas.drawLine(0f, horizonY, w, horizonY, stroke);

        // Converging perspective radial lines
        stroke.setStrokeWidth(Math.max(0.9f, 1.15f * d));
        int vLines = 12;
        for (int i = -vLines; i <= vLines; i++) {
            float u = i / (float) vLines;
            float botX = vanishX + u * w * 1.45f;
            float fade = 1f - Math.min(0.62f, Math.abs(u) * 0.55f);
            stroke.setColor(ContrastGuard.withAlpha(lineCol, Math.round(ContrastGuard.alpha(lineCol) * fade)));
            canvas.drawLine(vanishX, horizonY, botX, h, stroke);
        }

        // Exponentially-spaced horizontal grid lines scrolling smoothly toward viewer
        int hLines = 11;
        for (int i = 0; i < hLines; i++) {
            float lin = (i + scrollProgress) / (float) hLines;
            float z = lin * lin * lin * 0.85f + lin * lin * 0.15f; // True perspective compression near horizon
            float y = horizonY + z * floorH;
            int a = Math.round(ContrastGuard.alpha(lineCol) * (0.28f + 0.72f * z));
            stroke.setColor(ContrastGuard.withAlpha(lineCol, a));
            stroke.setStrokeWidth(Math.max(0.8f, (0.85f + 0.9f * z) * d));
            canvas.drawLine(0f, y, w, y, stroke);
        }
    }

    /** Draws a diagonal volumetric beam shaft from {@code (topX, topY)} fanning out below. */
    public static void drawLightBeam(
            Canvas canvas, Paint fill, Path p,
            float topX, float topY, float topHalfW, float botX, float botY, float botHalfW, int color) {
        p.reset();
        p.moveTo(topX - topHalfW, topY);
        p.lineTo(topX + topHalfW, topY);
        p.lineTo(botX + botHalfW, botY);
        p.lineTo(botX - botHalfW, botY);
        p.close();
        fill.setShader(null);
        fill.setColor(color);
        canvas.drawPath(p, fill);
    }

    /** Draws subtle cyberpunk/editorial corner brackets framing the viewport. */
    public static void drawCornerBrackets(
            Canvas canvas, Paint stroke, int w, int h, float d, float inset, float armLen, int color) {
        stroke.setColor(color);
        stroke.setStrokeWidth(Math.max(1.2f, 1.5f * d));
        // Top-left
        canvas.drawLine(inset, inset + armLen, inset, inset, stroke);
        canvas.drawLine(inset, inset, inset + armLen, inset, stroke);
        // Top-right
        canvas.drawLine(w - inset - armLen, inset, w - inset, inset, stroke);
        canvas.drawLine(w - inset, inset, w - inset, inset + armLen, stroke);
        // Bottom-left
        canvas.drawLine(inset, h - inset - armLen, inset, h - inset, stroke);
        canvas.drawLine(inset, h - inset, inset + armLen, h - inset, stroke);
        // Bottom-right
        canvas.drawLine(w - inset - armLen, h - inset, w - inset, h - inset, stroke);
        canvas.drawLine(w - inset, h - inset, w - inset, h - inset - armLen, stroke);
    }

    public static void clearShader(AtmosphereDrawContext ctx) {
        ctx.fill.setShader(null);
        ctx.glow.setShader(null);
    }
}
