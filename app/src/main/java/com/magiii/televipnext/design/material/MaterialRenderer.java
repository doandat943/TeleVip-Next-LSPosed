package com.magiii.televipnext.design.material;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Pure drawable &amp; surface renderer for all 6 {@link SurfaceMaterial} languages.
 */
public final class MaterialRenderer {

    private static final float DEFAULT_DENSITY = 2.75f;

    private MaterialRenderer() {}

    /** Creates the full-screen backdrop strictly from resolved {@link ColorTokens}. */
    public static Drawable createBackdropDrawable(ColorTokens t) {
        return createBackdropDrawable(t, DEFAULT_DENSITY);
    }

    public static Drawable createBackdropDrawable(ColorTokens t, float density) {
        float d = Math.max(1f, density);
        switch (t.spec.backdropStyle) {
            case AURORA_ORBS:
                return new AuroraBackdropDrawable(t);
            case DOT_MATRIX:
                return new DotMatrixBackdropDrawable(t, d);
            case PAPER_RULED:
                return new PaperRuledBackdropDrawable(t, d);
            case MICRO_GRID:
                return new MicroGridBackdropDrawable(t, d);
            case SOLID:
            default:
                return new ColorDrawable(t.baseBg);
        }
    }

    public static Drawable createTopScrimDrawable(ColorTokens t) {
        return new TopScrimDrawable(t);
    }

    /**
     * Unified surface factory dispatching on {@link MaterialSpec.SurfaceStyle} so cards, dialogs,
     * and pills share crisp, unmistakably distinct physical treatments.
     */
    public static Drawable createSurfaceDrawable(
            ColorTokens t,
            boolean isCardOrDialog,
            int fillTop,
            int fillBottom,
            int borderTop,
            int borderBottom,
            float radiusPx,
            float density) {
        float d = Math.max(1f, density);
        switch (t.spec.surfaceStyle) {
            case SPECULAR_GLASS:
                return new SpecularGlassDrawable(
                        fillTop, fillBottom, borderTop, borderBottom,
                        radiusPx, Math.max(1.5f, radiusPx * (isCardOrDialog ? 0.048f : 0.055f)));
            case NEO_BRUTAL:
                return new NeoBrutalDrawable(
                        fillTop, borderTop, borderBottom, radiusPx,
                        isCardOrDialog ? Math.max(2f, d * 1.6f) : Math.max(1.5f, d * 1.4f),
                        isCardOrDialog ? Math.max(3, Math.round(d * 2.6f)) : 0);
            case EDITORIAL_RULED:
                if (isCardOrDialog) {
                    return new EditorialCardDrawable(
                            fillTop, borderTop, t.accentBlue, radiusPx,
                            Math.max(1f, d * 0.9f), Math.max(2f, d * 2.5f));
                }
                return flatStrokeDrawable(fillTop, borderTop, radiusPx, Math.max(1, Math.round(d * 0.9f)));
            case CYBER_HUD:
                return new CyberHudDrawable(
                        fillTop, fillBottom, borderTop, borderBottom, t.accentBlue, radiusPx,
                        Math.max(1f, d * 1.0f),
                        isCardOrDialog ? Math.max(2f, d * 1.8f) : 0f,
                        isCardOrDialog ? d * 9f : 0f);
            case TONAL_ROUNDED:
                return flatStrokeDrawable(fillTop, borderTop, radiusPx, Math.max(1, Math.round(d * 0.85f)));
            case HAIRLINE:
            default:
                return flatStrokeDrawable(
                        fillTop, borderTop, radiusPx,
                        Math.max(1, Math.min(2, Math.round(radiusPx * (isCardOrDialog ? 0.04f : 0.05f)))));
        }
    }

    private static GradientDrawable flatStrokeDrawable(int fill, int border, float radiusPx, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        d.setStroke(strokePx, border);
        return d;
    }

    /**
     * Top header scrim keeping the status bar and top chrome legible over scrolled content.
     */
    private static final class TopScrimDrawable extends Drawable {
        private final boolean gradientScrim;
        private final boolean backdropActive;
        private final int topColor;
        private final int midColor;
        private final int clearColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastH = -1;

        TopScrimDrawable(ColorTokens t) {
            this.backdropActive = t.backdropActive;
            this.gradientScrim = backdropActive || t.spec.usesFloatingChrome;
            if (backdropActive) {
                this.topColor = t.light ? 0x58FFFFFF : 0x6A000000;
                this.midColor = t.light ? 0x22FFFFFF : 0x28000000;
                this.clearColor = 0x00000000;
            } else {
                this.topColor = ContrastGuard.withAlpha(t.baseBg, gradientScrim ? 228 : 255);
                this.midColor = ContrastGuard.withAlpha(t.baseBg, gradientScrim ? 204 : 255);
                this.clearColor = ContrastGuard.withAlpha(t.baseBg, 0);
            }
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int h = b.height();
            if (b.width() <= 0 || h <= 0) return;
            if (!gradientScrim) {
                paint.setShader(null);
                paint.setColor(topColor);
                canvas.drawRect(b, paint);
                return;
            }
            if (h != lastH) {
                lastH = h;
                int[] colors = backdropActive
                        ? new int[]{topColor, midColor, clearColor}
                        : new int[]{topColor, topColor, midColor, clearColor};
                float[] stops = backdropActive
                        ? new float[]{0f, 0.58f, 1.0f}
                        : new float[]{0f, 0.56f, 0.82f, 1.0f};
                paint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.bottom, colors, stops, Shader.TileMode.CLAMP));
            }
            canvas.drawRect(b, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Creates a high-contrast dark floating toast pill across all {@link SurfaceMaterial} modes.
     */
    public static Drawable createFloatingToastDrawable(ColorTokens t, float radiusPx, float density) {
        float d = Math.max(1f, density);
        if (t.material == SurfaceMaterial.NEO_BRUTAL) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(Math.min(radiusPx, d * 8f));
            bg.setColor(0xFF14181F);
            bg.setStroke(Math.max(2, Math.round(d * 1.8f)),
                    t.light ? t.accentBlue : ContrastGuard.blend(0xFFE2E8F0, t.accentBlue, 0.35f));
            return bg;
        }
        if (t.material == SurfaceMaterial.CYBER_HUD) {
            int fillTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF0A101B, t.accentBlue, 0.16f), 240);
            int fillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF05080F, t.accentSecondary, 0.12f), 236);
            return new CyberHudDrawable(
                    fillTop, fillBottom,
                    ContrastGuard.withAlpha(t.accentBlue, 180),
                    ContrastGuard.withAlpha(t.accentSecondary, 140),
                    t.accentBlue, Math.min(radiusPx, d * 8f),
                    Math.max(1f, d * 1.1f), Math.max(2f, d * 1.6f), d * 6f);
        }
        if (t.material != SurfaceMaterial.FROSTED_GLASS) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(radiusPx);
            bg.setColor(t.light ? 0xFF1E293B : 0xFF283244);
            bg.setStroke(Math.max(1, Math.round(d * 0.75f)),
                    t.light ? 0x20FFFFFF : 0x2EFFFFFF);
            return bg;
        }
        float strokePx = Math.max(1f, d * 0.85f);
        int fillTop = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF162134, t.accentBlue, 0.14f), 232);
        int fillBottom = ContrastGuard.withAlpha(ContrastGuard.blend(0xFF0D1524, t.accentSecondary, 0.12f), 224);
        int borderTop = ContrastGuard.argb(96, 255, 255, 255);
        int borderBottom = ContrastGuard.withAlpha(t.accentSecondary, 60);
        return new SpecularGlassDrawable(fillTop, fillBottom, borderTop, borderBottom, radiusPx, strokePx);
    }

    /** Returns the WCAG AAA legible text color paired with {@link #createFloatingToastDrawable}. */
    public static int resolveFloatingToastTextColor(ColorTokens t) {
        return 0xFFF8FAFC;
    }

    /** Multi-orb ambient radial aurora backdrop for Frosted Glass. */
    private static final class AuroraBackdropDrawable extends Drawable {
        private final ColorTokens t;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastW = -1;
        private int lastH = -1;
        private RadialGradient g1;
        private RadialGradient g2;
        private RadialGradient g3;

        AuroraBackdropDrawable(ColorTokens t) {
            this.t = t;
        }

        private void ensureShaders(int w, int h) {
            if (w == lastW && h == lastH && g1 != null) return;
            lastW = w;
            lastH = h;
            float r1 = Math.max(w, h) * 0.65f;
            float r2 = Math.max(w, h) * 0.55f;
            float r3 = Math.max(w, h) * 0.50f;
            g1 = new RadialGradient(w * 0.14f, h * 0.08f, Math.max(1f, r1),
                    t.glowPrimary, ContrastGuard.withAlpha(t.glowPrimary, 0), Shader.TileMode.CLAMP);
            g2 = new RadialGradient(w * 0.90f, h * 0.30f, Math.max(1f, r2),
                    t.glowSecondary, ContrastGuard.withAlpha(t.glowSecondary, 0), Shader.TileMode.CLAMP);
            g3 = new RadialGradient(w * 0.30f, h * 0.88f, Math.max(1f, r3),
                    t.glowTertiary, ContrastGuard.withAlpha(t.glowTertiary, 0), Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            ensureShaders(w, h);
            paint.setShader(null);
            paint.setColor(t.baseBg);
            canvas.drawRect(b, paint);
            paint.setShader(g1);
            canvas.drawRect(b, paint);
            paint.setShader(g2);
            canvas.drawRect(b, paint);
            paint.setShader(g3);
            canvas.drawRect(b, paint);
            paint.setShader(null);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private static final int MAX_TILE_SHADERS = 16;
    private static final java.util.Map<String, BitmapShader> TILE_SHADER_CACHE =
            new java.util.LinkedHashMap<String, BitmapShader>(MAX_TILE_SHADERS, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, BitmapShader> eldest) {
                    return size() > MAX_TILE_SHADERS;
                }
            };

    private static BitmapShader getOrCreateTileShader(String key, java.util.function.Supplier<Bitmap> tileFactory) {
        synchronized (TILE_SHADER_CACHE) {
            BitmapShader cached = TILE_SHADER_CACHE.get(key);
            if (cached != null) return cached;
        }
        Bitmap tile = tileFactory.get();
        BitmapShader shader = new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        synchronized (TILE_SHADER_CACHE) {
            BitmapShader existing = TILE_SHADER_CACHE.get(key);
            if (existing != null) return existing;
            TILE_SHADER_CACHE.put(key, shader);
        }
        return shader;
    }

    /** Geometric dot-matrix poster backdrop cached as a tiny GPU REPEAT BitmapShader tile. */
    private static final class DotMatrixBackdropDrawable extends Drawable {
        private final int baseBg;
        private final Paint tilePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        DotMatrixBackdropDrawable(ColorTokens t, float density) {
            this.baseBg = t.baseBg;
            int step = Math.max(12, Math.round(14f * density));
            int dotColor = ContrastGuard.withAlpha(t.light ? 0xFF14181F : 0xFFE2E8F0, t.light ? 26 : 30);
            String key = "dot|" + step + "|" + dotColor + "|" + Math.round(density * 100f);
            tilePaint.setShader(getOrCreateTileShader(key, () -> {
                Bitmap tile = Bitmap.createBitmap(step, step, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(tile);
                Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
                dot.setColor(dotColor);
                c.drawCircle(step * 0.5f, step * 0.5f, Math.max(1f, 1.15f * density), dot);
                return tile;
            }));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            canvas.drawColor(baseBg);
            canvas.drawRect(b, tilePaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Warm archival ruled-ledger backdrop cached as a tiny 1 x lineSpacing REPEAT BitmapShader tile. */
    private static final class PaperRuledBackdropDrawable extends Drawable {
        private final int baseBg;
        private final Paint tilePaint = new Paint();

        PaperRuledBackdropDrawable(ColorTokens t, float density) {
            this.baseBg = t.baseBg;
            int spacing = Math.max(18, Math.round(24f * density));
            int lineColor = ContrastGuard.withAlpha(t.light ? 0xFF3B2F23 : 0xFFE8DCC8, t.light ? 18 : 16);
            String key = "rule|" + spacing + "|" + lineColor + "|" + Math.round(density * 100f);
            tilePaint.setShader(getOrCreateTileShader(key, () -> {
                Bitmap tile = Bitmap.createBitmap(4, spacing, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(tile);
                Paint line = new Paint();
                line.setColor(lineColor);
                line.setStrokeWidth(Math.max(1f, density * 0.65f));
                c.drawLine(0f, spacing - 1f, 4f, spacing - 1f, line);
                return tile;
            }));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            canvas.drawColor(baseBg);
            canvas.drawRect(b, tilePaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Blueprint micro-grid + subtle corner telemetry glow backdrop for Cyber HUD. */
    private static final class MicroGridBackdropDrawable extends Drawable {
        private final ColorTokens t;
        private final Paint gridPaint = new Paint();
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastW = -1;
        private int lastH = -1;
        private RadialGradient g1;
        private RadialGradient g2;

        MicroGridBackdropDrawable(ColorTokens t, float density) {
            this.t = t;
            int cell = Math.max(16, Math.round(20f * density));
            int lineBase = t.light ? 0xFF334155 : 0xFF64748B;
            int baseLine = ContrastGuard.withAlpha(
                    t.backgroundTinted ? ContrastGuard.blend(lineBase, t.accentBlue, 0.45f) : lineBase,
                    t.light ? 22 : 28);
            String key = "grid|" + cell + "|" + baseLine + "|" + Math.round(density * 100f);
            gridPaint.setShader(getOrCreateTileShader(key, () -> {
                Bitmap tile = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(tile);
                Paint line = new Paint();
                line.setColor(baseLine);
                line.setStrokeWidth(Math.max(1f, density * 0.6f));
                c.drawLine(0f, cell - 1f, cell, cell - 1f, line);
                c.drawLine(cell - 1f, 0f, cell - 1f, cell, line);
                return tile;
            }));
        }

        private void ensureGlows(int w, int h) {
            if (w == lastW && h == lastH && g1 != null) return;
            lastW = w;
            lastH = h;
            float r = Math.max(w, h) * 0.58f;
            g1 = new RadialGradient(0f, 0f, Math.max(1f, r),
                    t.glowPrimary, ContrastGuard.withAlpha(t.glowPrimary, 0), Shader.TileMode.CLAMP);
            g2 = new RadialGradient(w, h, Math.max(1f, r * 0.85f),
                    t.glowSecondary, ContrastGuard.withAlpha(t.glowSecondary, 0), Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            ensureGlows(w, h);
            canvas.drawColor(t.baseBg);
            canvas.drawRect(b, gridPaint);
            glowPaint.setShader(g1);
            canvas.drawRect(b, glowPaint);
            glowPaint.setShader(g2);
            canvas.drawRect(b, glowPaint);
            glowPaint.setShader(null);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /**
     * Computes Neo-Brutalist body and offset-shadow rectangles strictly inside bounds.
     * {@code out8[0..3]} = body (l, t, r, b), {@code out8[4..7]} = shadow (l, t, r, b).
     */
    static void computeNeoBrutalRects(
            int left, int top, int right, int bottom,
            float strokePx, int shadowPx, float[] out8) {
        int w = Math.max(0, right - left);
        int h = Math.max(0, bottom - top);
        float effShadow = shadowPx > 0 ? Math.min(shadowPx, Math.min(w, h) * 0.25f) : 0f;
        float inset = Math.max(1.5f, strokePx) * 0.5f;
        float bodyRight = right - effShadow;
        float bodyBottom = bottom - effShadow;
        out8[0] = left + inset;
        out8[1] = top + inset;
        out8[2] = Math.max(out8[0], bodyRight - inset);
        out8[3] = Math.max(out8[1], bodyBottom - inset);
        out8[4] = left + effShadow;
        out8[5] = top + effShadow;
        out8[6] = right;
        out8[7] = bottom;
    }

    /** Bold Neo-Brutalist poster card with crisp ink border and hard poster ledge inside bounds. */
    private static final class NeoBrutalDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final int shadowPx;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF shadowRect = new RectF();
        private final RectF bodyRect = new RectF();
        private final Path shadowPath = new Path();
        private final Path faceCutoutPath = new Path();
        private final float[] rectBuf = new float[8];
        private int lastL = Integer.MIN_VALUE;
        private int lastT = Integer.MIN_VALUE;
        private int lastR = Integer.MIN_VALUE;
        private int lastB = Integer.MIN_VALUE;
        private float cachedFaceR = 0f;
        private boolean hasShadowPath = false;

        NeoBrutalDrawable(
                int fillColor, int borderColor, int shadowColor,
                float radiusPx, float strokePx, int shadowPx) {
            this.radiusPx = radiusPx;
            this.strokePx = Math.max(1.5f, strokePx);
            this.shadowPx = Math.max(0, shadowPx);
            this.fillPaint.setColor(fillColor);
            this.fillPaint.setStyle(Paint.Style.FILL);
            this.shadowPaint.setColor(shadowColor);
            this.shadowPaint.setStyle(Paint.Style.FILL);
            this.borderPaint.setColor(borderColor);
            this.borderPaint.setStyle(Paint.Style.STROKE);
            this.borderPaint.setStrokeWidth(this.strokePx);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (b.left != lastL || b.top != lastT || b.right != lastR || b.bottom != lastB) {
                lastL = b.left;
                lastT = b.top;
                lastR = b.right;
                lastB = b.bottom;
                computeNeoBrutalRects(b.left, b.top, b.right, b.bottom, strokePx, shadowPx, rectBuf);
                bodyRect.set(rectBuf[0], rectBuf[1], rectBuf[2], rectBuf[3]);
                cachedFaceR = Math.min(radiusPx, Math.max(0f, Math.min(bodyRect.width(), bodyRect.height()) * 0.5f));
                if (shadowPx > 0 && bodyRect.width() > 0f && bodyRect.height() > 0f) {
                    shadowRect.set(rectBuf[4], rectBuf[5], rectBuf[6], rectBuf[7]);
                    float shadowR = Math.min(radiusPx, Math.max(0f, Math.min(shadowRect.width(), shadowRect.height()) * 0.5f));
                    shadowPath.reset();
                    shadowPath.addRoundRect(shadowRect, shadowR, shadowR, Path.Direction.CW);
                    faceCutoutPath.reset();
                    faceCutoutPath.addRoundRect(bodyRect, cachedFaceR, cachedFaceR, Path.Direction.CW);
                    hasShadowPath = shadowPath.op(faceCutoutPath, Path.Op.DIFFERENCE);
                } else {
                    hasShadowPath = false;
                    shadowPath.reset();
                }
            }
            if (hasShadowPath) {
                canvas.drawPath(shadowPath, shadowPaint);
            }
            canvas.drawRoundRect(bodyRect, cachedFaceR, cachedFaceR, fillPaint);
            canvas.drawRoundRect(bodyRect, cachedFaceR, cachedFaceR, borderPaint);
        }

        @Override
        public void getOutline(Outline outline) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                outline.setEmpty();
                return;
            }
            float r = Math.min(radiusPx, Math.min(b.width(), b.height()) * 0.5f);
            outline.setRoundRect(b, r);
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            shadowPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            fillPaint.setColorFilter(cf);
            borderPaint.setColorFilter(cf);
            shadowPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Archival Editorial Paper card with subtle warm border and solid accent top-edge rule. */
    private static final class EditorialCardDrawable extends Drawable {
        private final float radiusPx;
        private final float strokePx;
        private final float topBarPx;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        EditorialCardDrawable(
                int fillColor, int borderColor, int accentColor,
                float radiusPx, float strokePx, float topBarPx) {
            this.radiusPx = radiusPx;
            this.strokePx = Math.max(1f, strokePx);
            this.topBarPx = Math.max(2f, topBarPx);
            this.fillPaint.setColor(fillColor);
            this.fillPaint.setStyle(Paint.Style.FILL);
            this.borderPaint.setColor(borderColor);
            this.borderPaint.setStyle(Paint.Style.STROKE);
            this.borderPaint.setStrokeWidth(this.strokePx);
            this.barPaint.setColor(accentColor);
            this.barPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            rect.set(b);
            float r = Math.min(radiusPx, Math.min(w, h) * 0.5f);
            canvas.drawRoundRect(rect, r, r, fillPaint);
            int sc = canvas.save();
            canvas.clipRect(b.left, b.top, b.right, b.top + topBarPx);
            canvas.drawRoundRect(rect, r, r, barPaint);
            canvas.restoreToCount(sc);

            float inset = strokePx * 0.5f;
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            canvas.drawRoundRect(rect, r, r, borderPaint);
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            barPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            fillPaint.setColorFilter(cf);
            borderPaint.setColorFilter(cf);
            barPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Precision Cyber HUD surface with metallic vertical gradient, accent rim, and L-corner ticks. */
    private static final class CyberHudDrawable extends Drawable {
        private final int fillTop;
        private final int fillBottom;
        private final int borderTop;
        private final int borderBottom;
        private final float radiusPx;
        private final float strokePx;
        private final float bracketStrokePx;
        private final float bracketLenPx;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bracketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path bracketPath = new Path();
        private float cachedRadius;
        private int lastL = Integer.MIN_VALUE;
        private int lastT = Integer.MIN_VALUE;
        private int lastW = -1;
        private int lastH = -1;

        CyberHudDrawable(
                int fillTop, int fillBottom, int borderTop, int borderBottom, int accentColor,
                float radiusPx, float strokePx, float bracketStrokePx, float bracketLenPx) {
            this.fillTop = fillTop;
            this.fillBottom = fillBottom;
            this.borderTop = borderTop;
            this.borderBottom = borderBottom;
            this.radiusPx = radiusPx;
            this.strokePx = Math.max(1f, strokePx);
            this.bracketStrokePx = bracketStrokePx;
            this.bracketLenPx = bracketLenPx;
            this.fillPaint.setStyle(Paint.Style.FILL);
            this.borderPaint.setStyle(Paint.Style.STROKE);
            this.borderPaint.setStrokeWidth(this.strokePx);
            this.bracketPaint.setColor(accentColor);
            this.bracketPaint.setStyle(Paint.Style.STROKE);
            this.bracketPaint.setStrokeWidth(Math.max(1f, bracketStrokePx));
            this.bracketPaint.setStrokeCap(Paint.Cap.SQUARE);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            if (b.left != lastL || b.top != lastT || w != lastW || h != lastH) {
                lastL = b.left;
                lastT = b.top;
                lastW = w;
                lastH = h;
                fillPaint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.bottom, fillTop, fillBottom, Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.bottom, borderTop, borderBottom, Shader.TileMode.CLAMP));
                float inset = strokePx * 0.5f;
                rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
                cachedRadius = Math.min(radiusPx, Math.min(rect.width(), rect.height()) * 0.5f);

                bracketPath.reset();
                if (bracketStrokePx > 0f && bracketLenPx > 0f) {
                    float bi = bracketStrokePx * 0.5f;
                    float l = b.left + bi;
                    float t = b.top + bi;
                    float ri = b.right - bi;
                    float bo = b.bottom - bi;
                    float leg = Math.min(bracketLenPx, Math.min(w, h) * 0.24f);
                    // Top-left
                    bracketPath.moveTo(l, t + leg);
                    bracketPath.lineTo(l, t);
                    bracketPath.lineTo(l + leg, t);
                    // Top-right
                    bracketPath.moveTo(ri - leg, t);
                    bracketPath.lineTo(ri, t);
                    bracketPath.lineTo(ri, t + leg);
                    // Bottom-left
                    bracketPath.moveTo(l, bo - leg);
                    bracketPath.lineTo(l, bo);
                    bracketPath.lineTo(l + leg, bo);
                    // Bottom-right
                    bracketPath.moveTo(ri - leg, bo);
                    bracketPath.lineTo(ri, bo);
                    bracketPath.lineTo(ri, bo - leg);
                }
            }
            canvas.drawRoundRect(rect, cachedRadius, cachedRadius, fillPaint);
            canvas.drawRoundRect(rect, cachedRadius, cachedRadius, borderPaint);

            if (bracketStrokePx > 0f && bracketLenPx > 0f) {
                canvas.drawPath(bracketPath, bracketPaint);
            }
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            bracketPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            fillPaint.setColorFilter(cf);
            borderPaint.setColorFilter(cf);
            bracketPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Specular glass surface drawable with vertical fill &amp; top-lit rim stroke. */
    public static final class SpecularGlassDrawable extends Drawable {
        private final int fillTop;
        private final int fillBottom;
        private final int borderTop;
        private final int borderBottom;
        private final float radiusPx;
        private final float strokePx;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private int lastW = -1;
        private int lastH = -1;

        public SpecularGlassDrawable(
                int fillTop, int fillBottom, int borderTop, int borderBottom,
                float radiusPx, float strokePx) {
            this.fillTop = fillTop;
            this.fillBottom = fillBottom;
            this.borderTop = borderTop;
            this.borderBottom = borderBottom;
            this.radiusPx = radiusPx;
            this.strokePx = Math.max(1f, strokePx);
            this.fillPaint.setStyle(Paint.Style.FILL);
            this.borderPaint.setStyle(Paint.Style.STROKE);
            this.borderPaint.setStrokeWidth(this.strokePx);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                fillPaint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.bottom, fillTop, fillBottom, Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.bottom, borderTop, borderBottom, Shader.TileMode.CLAMP));
            }
            float inset = strokePx * 0.5f;
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            float r = Math.min(radiusPx, Math.min(rect.width(), rect.height()) * 0.5f);
            canvas.drawRoundRect(rect, r, r, fillPaint);
            canvas.drawRoundRect(rect, r, r, borderPaint);
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            fillPaint.setColorFilter(cf);
            borderPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
