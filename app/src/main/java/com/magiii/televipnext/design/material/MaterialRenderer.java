package com.magiii.televipnext.design.material;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Pure drawable &amp; Android 12+ surface renderer for all 4 {@link SurfaceMaterial} modes.
 */
public final class MaterialRenderer {

    private MaterialRenderer() {}

    /** Creates the full-screen backdrop for the active {@link ColorTokens} and {@link AtmospherePack}. */
    public static Drawable createBackdropDrawable(ColorTokens t) {
        AtmospherePack pack = t.atmosphere;
        boolean hasPack = pack != null && pack.isActive();

        if (t.material == SurfaceMaterial.CLEAN) {
            if (!hasPack) {
                return new ColorDrawable(t.baseBg);
            }
            return new CleanAtmosphereBackdropDrawable(t, pack);
        }

        if (t.material == SurfaceMaterial.MATERIAL_YOU) {
            return new TonalAtmosphereBackdropDrawable(t, hasPack ? pack : null);
        }

        return new AuroraBackdropDrawable(t, hasPack ? pack : null);
    }

    public static Drawable createTopScrimDrawable(ColorTokens t) {
        return new TopScrimDrawable(t);
    }

    /**
     * Multi-stop top header scrim keeping the status bar and top chrome 100% legible (preventing
     * scrolled card text from bleeding behind the clock or floating brand pill), then feathering
     * smoothly beneath the tab bar.
     */
    private static final class TopScrimDrawable extends Drawable {
        private final int topSolid;
        private final int midFrosted;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastH = -1;

        TopScrimDrawable(ColorTokens t) {
            int tintedBase = t.baseBg;
            if (t.material == SurfaceMaterial.NEON_AURORA || t.material == SurfaceMaterial.LIQUID_GLASS) {
                int tint = (t.atmosphere != null && t.atmosphere.isActive())
                        ? (t.light ? t.atmosphere.accentLight : t.atmosphere.accentDark)
                        : t.accentBlue;
                tintedBase = ContrastGuard.blend(t.baseBg, tint, t.light ? 0.08f : 0.12f);
            }
            this.topSolid = ContrastGuard.withAlpha(tintedBase, 255);
            this.midFrosted = ContrastGuard.withAlpha(tintedBase, t.material == SurfaceMaterial.CLEAN ? 250 : 235);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int h = b.height();
            if (b.width() <= 0 || h <= 0) return;
            if (h != lastH) {
                lastH = h;
                paint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.bottom,
                        new int[]{topSolid, topSolid, midFrosted, Color.TRANSPARENT},
                        new float[]{0f, 0.56f, 0.84f, 1.0f},
                        Shader.TileMode.CLAMP));
            }
            canvas.drawRect(b, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    public static Drawable createCardDrawable(ColorTokens t, float density) {
        return createSurfaceDrawable(
                t, t.cardFillTop, t.cardFillBottom, t.cardBorderTop, t.cardBorderBottom,
                t.spec.cardRadiusDp * density, t.spec.borderStrokeDp * density);
    }

    public static Drawable createDialogDrawable(ColorTokens t, float density) {
        return createSurfaceDrawable(
                t, t.dialogFillTop, t.dialogFillBottom, t.dialogBorderTop, t.dialogBorderBottom,
                t.spec.dialogRadiusDp * density, t.spec.borderStrokeDp * density);
    }

    public static Drawable createPillDrawable(ColorTokens t, float radiusPx, float density) {
        return createSurfaceDrawable(
                t, t.pillFillTop, t.pillFillBottom, t.pillBorderTop, t.pillBorderBottom,
                radiusPx, t.spec.borderStrokeDp * density);
    }

    public static Drawable createPrimaryButtonDrawable(ColorTokens t, float radiusPx, float density) {
        if (t.spec.gradientControls) {
            return new SpecularGlassDrawable(
                    t.switchTrackOnStart, t.switchTrackOnEnd,
                    Color.argb(140, 255, 255, 255), Color.argb(30, 255, 255, 255),
                    radiusPx, density);
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(radiusPx);
        bg.setColor(t.accentBlue);
        return bg;
    }

    /**
     * Creates a high-contrast dark floating toast pill across all 4 {@link SurfaceMaterial} modes
     * (solid slate for Clean / Material You; smoked dark specular glass for Liquid Glass &amp; Neon
     * Aurora in BOTH Light and Dark modes) so floating toasts pop crisply over light &amp; dark cards
     * and guarantee WCAG AAA (&gt;12:1) contrast with {@link #resolveFloatingToastTextColor(ColorTokens)}.
     */
    public static Drawable createFloatingToastDrawable(ColorTokens t, float radiusPx, float density) {
        float strokePx = Math.max(1f, density * 0.85f);
        if (t.material == SurfaceMaterial.CLEAN || t.material == SurfaceMaterial.MATERIAL_YOU) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(radiusPx);
            bg.setColor(t.light ? 0xFF1E293B : 0xFF283244);
            bg.setStroke(Math.max(1, Math.round(density * 0.75f)),
                    t.light ? 0x20FFFFFF : 0x2EFFFFFF);
            return bg;
        }
        if (t.material == SurfaceMaterial.NEON_AURORA) {
            int fillTop = ContrastGuard.argb(236, 26, 20, 52);
            int fillBottom = ContrastGuard.argb(228, 15, 12, 36);
            int borderTop = ContrastGuard.withAlpha(t.accentBlue, 156);
            int borderBottom = ContrastGuard.withAlpha(t.accentSecondary, 92);
            return new SpecularGlassDrawable(fillTop, fillBottom, borderTop, borderBottom, radiusPx, strokePx);
        }
        // LIQUID_GLASS smoked dark glass pill (crisp in both Light & Dark modes)
        int fillTop = ContrastGuard.argb(232, 22, 33, 52);
        int fillBottom = ContrastGuard.argb(224, 13, 21, 36);
        int borderTop = ContrastGuard.argb(96, 255, 255, 255);
        int borderBottom = ContrastGuard.argb(34, 130, 185, 255);
        return new SpecularGlassDrawable(fillTop, fillBottom, borderTop, borderBottom, radiusPx, strokePx);
    }

    /**
     * Returns the WCAG AAA legible text color paired with {@link #createFloatingToastDrawable}.
     */
    public static int resolveFloatingToastTextColor(ColorTokens t) {
        return 0xFFF8FAFC;
    }

    public static Drawable createInsetSurfaceDrawable(ColorTokens t, float radiusPx, float density) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(radiusPx);
        bg.setColor(t.tabTrackFill);
        if (t.tabTrackBorder != 0) {
            bg.setStroke(Math.max(1, Math.round(density * 0.75f)), t.tabTrackBorder);
        }
        return bg;
    }

    public static Drawable createPillRippleOverlay(ColorTokens t, float radiusPx) {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setCornerRadius(radiusPx);
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(t.ripple), null, mask);
    }

    public static Drawable createRowRipple(ColorTokens t) {
        return new RippleDrawable(
                ColorStateList.valueOf(t.ripple), null, new ColorDrawable(Color.WHITE));
    }

    private static Drawable createSurfaceDrawable(
            ColorTokens t,
            int fillTop, int fillBottom,
            int borderTop, int borderBottom,
            float radiusPx, float strokePx) {
        if (t.spec.specularRim) {
            return new SpecularGlassDrawable(
                    fillTop, fillBottom, borderTop, borderBottom, radiusPx, Math.max(1f, strokePx));
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(radiusPx);
        bg.setColor(fillTop);
        if (Color.alpha(borderTop) > 0) {
            bg.setStroke(Math.max(1, Math.round(strokePx)), borderTop);
        }
        return bg;
    }

    /** Clean top-down subtle atmospheric shimmer over {@code baseBg}. */
    private static final class CleanAtmosphereBackdropDrawable extends Drawable {
        private final ColorTokens t;
        private final AtmospherePack pack;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastH = -1;

        CleanAtmosphereBackdropDrawable(ColorTokens t, AtmospherePack pack) {
            this.t = t;
            this.pack = pack;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            paint.setShader(null);
            paint.setColor(t.baseBg);
            canvas.drawRect(b, paint);
            if (h != lastH) {
                lastH = h;
                int wash = t.light ? pack.backdropWashLight : pack.backdropWashDark;
                int mid = ContrastGuard.withAlpha(t.light ? pack.secondaryLight : pack.secondaryDark, t.light ? 10 : 14);
                paint.setShader(new LinearGradient(
                        0f, b.top, 0f, b.top + h * 0.42f,
                        new int[]{wash, mid, Color.TRANSPARENT},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
            }
            canvas.drawRect(b, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Material You soft tonal gradient wash. */
    private static final class TonalAtmosphereBackdropDrawable extends Drawable {
        private final ColorTokens t;
        private final AtmospherePack pack;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TonalAtmosphereBackdropDrawable(ColorTokens t, AtmospherePack pack) {
            this.t = t;
            this.pack = pack;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            paint.setShader(null);
            paint.setColor(t.baseBg);
            canvas.drawRect(b, paint);

            int topTint = pack != null
                    ? (t.light ? pack.backdropWashLight : pack.backdropWashDark)
                    : t.glowPrimary;
            if (Color.alpha(topTint) > 0) {
                paint.setShader(new LinearGradient(
                        0f, b.top, w * 0.35f, b.top + h * 0.55f,
                        new int[]{topTint, Color.TRANSPARENT},
                        null, Shader.TileMode.CLAMP));
                canvas.drawRect(b, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Multi-orb ambient radial aurora backdrop for Liquid Glass &amp; Neon Aurora. */
    private static final class AuroraBackdropDrawable extends Drawable {
        private final ColorTokens t;
        private final AtmospherePack pack;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int lastW = -1;
        private int lastH = -1;
        private RadialGradient g1;
        private RadialGradient g2;
        private RadialGradient g3;

        AuroraBackdropDrawable(ColorTokens t, AtmospherePack pack) {
            this.t = t;
            this.pack = pack;
        }

        private void ensureShaders(int w, int h) {
            if (w == lastW && h == lastH && g1 != null) return;
            lastW = w;
            lastH = h;
            float r1 = Math.max(w, h) * 0.65f;
            float r2 = Math.max(w, h) * 0.55f;
            float r3 = Math.max(w, h) * 0.50f;

            int c1 = t.glowPrimary;
            int c2 = t.glowSecondary;
            int c3 = t.glowTertiary;
            if (pack != null) {
                int p1 = t.light ? pack.accentLight : pack.accentDark;
                int p2 = t.light ? pack.secondaryLight : pack.secondaryDark;
                c1 = ContrastGuard.withAlpha(p1, Math.max(Color.alpha(c1), t.light ? 42 : 76));
                c2 = ContrastGuard.withAlpha(p2, Math.max(Color.alpha(c2), t.light ? 34 : 58));
                c3 = ContrastGuard.withAlpha(ContrastGuard.blend(p1, p2, 0.5f), t.light ? 26 : 44);
            }

            g1 = new RadialGradient(w * 0.14f, h * 0.08f, Math.max(1f, r1), c1, Color.TRANSPARENT, Shader.TileMode.CLAMP);
            g2 = new RadialGradient(w * 0.90f, h * 0.30f, Math.max(1f, r2), c2, Color.TRANSPARENT, Shader.TileMode.CLAMP);
            g3 = new RadialGradient(w * 0.30f, h * 0.88f, Math.max(1f, r3), c3, Color.TRANSPARENT, Shader.TileMode.CLAMP);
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
