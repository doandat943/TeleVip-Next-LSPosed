package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.design.custom.CustomThemeCodec;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Pure programmatic Canvas artwork for TeleVip Next's cultural &amp; holiday Atmosphere Packs.
 * <p>
 * Renders:
 * <ul>
 *     <li>Emblem accessories perched on Ghost icons ({@link #drawEmblemAccessory}) — including
 *         the iconic Vietnamese Nón Lá with woven ribs &amp; crimson strap, Santa Hat, Sakura Crown,
 *         Star Lantern / Moon Halo, Autumn Maple, Witch Hat, and New Year Party Hat</li>
 *     <li>Pack icon drawables ({@link #createPackIconDrawable})</li>
 *     <li>Top-edge {@link HeaderDecorView} for Settings, Welcome, and opt-in Telegram headers</li>
 *     <li>Compact {@link SettingsTrailBadgeView} for Telegram's Settings entry row</li>
 * </ul>
 */
public final class AtmosphereArtwork {

    private AtmosphereArtwork() {}

    /**
     * Draws the active pack's emblem hat/accessory in 24x24 virtual coordinates centered at
     * {@code (cx, brimY)} with uniform {@code scale}.
     */
    public static void drawEmblemAccessory(
            Canvas canvas,
            AtmospherePack.EmblemHatStyle style,
            float cx,
            float brimY,
            float scale) {
        if (canvas == null || style == null || style == AtmospherePack.EmblemHatStyle.NONE) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        canvas.save();
        canvas.translate(cx, brimY);
        canvas.scale(scale, scale);

        switch (style) {
            case NON_LA:
                drawNonLa(canvas, p, stroke);
                break;
            case SANTA_HAT:
                drawSantaHat(canvas, p, stroke);
                break;
            case LANTERN_CROWN:
                drawLanternCrown(canvas, p, stroke);
                break;
            case MOON_HALO:
                drawMoonHalo(canvas, p);
                break;
            case SAKURA_CROWN:
                drawSakuraCrown(canvas, p);
                break;
            case MAPLE_CROWN:
                drawMapleCrown(canvas, p);
                break;
            case WITCH_HAT:
                drawWitchHat(canvas, p);
                break;
            case PARTY_HAT:
                drawPartyHat(canvas, p);
                break;
            default:
                break;
        }
        canvas.restore();
    }

    /** Iconic Vietnamese conical straw hat (Nón Lá) with woven ribs, crimson chin ribbon &amp; gold star glint. */
    private static void drawNonLa(Canvas canvas, Paint fill, Paint stroke) {
        canvas.rotate(-6f);
        // Subtle crimson chin-ribbon loops tucked under the rim
        stroke.setColor(0xFFD62828);
        stroke.setStrokeWidth(0.7f);
        Path strap = new Path();
        strap.moveTo(-4.8f, 0.3f);
        strap.quadTo(-3.4f, 2.2f, -2.0f, 1.3f);
        strap.moveTo(4.8f, 0.3f);
        strap.quadTo(3.4f, 2.2f, 2.0f, 1.3f);
        canvas.drawPath(strap, stroke);

        // Conical straw body with warm sunlit gradient
        Path cone = new Path();
        cone.moveTo(0f, -6.4f);
        cone.lineTo(7.4f, 0.7f);
        cone.quadTo(0f, 2.1f, -7.4f, 0.7f);
        cone.close();
        fill.setShader(new LinearGradient(-7f, -6f, 7f, 2f, 0xFFFDE68A, 0xFFD99B38, Shader.TileMode.CLAMP));
        canvas.drawPath(cone, fill);
        fill.setShader(null);

        // Woven bamboo horizontal rings & subtle highlight
        stroke.setColor(0x88925C16);
        stroke.setStrokeWidth(0.45f);
        Path rib1 = new Path();
        rib1.moveTo(-4.6f, -1.9f);
        rib1.quadTo(0f, -1.0f, 4.6f, -1.9f);
        canvas.drawPath(rib1, stroke);

        Path rib2 = new Path();
        rib2.moveTo(-2.5f, -3.9f);
        rib2.quadTo(0f, -3.3f, 2.5f, -3.9f);
        canvas.drawPath(rib2, stroke);

        // Outer rim accent
        stroke.setColor(0xFFB46914);
        stroke.setStrokeWidth(0.65f);
        canvas.drawPath(cone, stroke);

        // Tiny crimson-gold Vietnamese star emblem on the front slope
        fill.setColor(0xFFD62828);
        canvas.drawCircle(0f, -2.5f, 1.45f, fill);
        fill.setColor(0xFFFDE047);
        drawMiniStar(canvas, fill, 0f, -2.5f, 1.05f);
    }

    private static void drawSantaHat(Canvas canvas, Paint fill, Paint stroke) {
        canvas.rotate(-12f);
        Path cap = new Path();
        cap.moveTo(-5.0f, 0.4f);
        cap.cubicTo(-4.2f, -4.6f, 0.2f, -6.5f, 3.6f, -5.2f);
        cap.cubicTo(5.6f, -4.4f, 6.4f, -2.1f, 6.6f, -0.5f);
        cap.cubicTo(5.2f, -1.4f, 3.6f, -1.3f, 2.6f, 0.2f);
        cap.lineTo(-5.0f, 0.4f);
        cap.close();
        fill.setColor(0xFFE53935);
        canvas.drawPath(cap, fill);

        // White fluffy brim
        fill.setColor(0xFFFFFFFF);
        canvas.drawRoundRect(new RectF(-5.8f, -0.7f, 4.2f, 1.6f), 1.2f, 1.2f, fill);
        stroke.setColor(0x28000000);
        stroke.setStrokeWidth(0.4f);
        canvas.drawRoundRect(new RectF(-5.8f, -0.7f, 4.2f, 1.6f), 1.2f, 1.2f, stroke);

        // Pom-pom
        fill.setColor(0xFFFFFFFF);
        canvas.drawCircle(6.7f, -0.5f, 1.75f, fill);
    }

    private static void drawLanternCrown(Canvas canvas, Paint fill, Paint stroke) {
        // Golden apricot blossom + mini crimson lantern crest
        fill.setColor(0xFFD62828);
        canvas.drawOval(new RectF(-3.4f, -5.5f, 3.4f, 0.3f), fill);
        fill.setColor(0xFFFBBF24);
        canvas.drawRect(-1.4f, -6.1f, 1.4f, -5.1f, fill);
        canvas.drawRect(-1.4f, 0.0f, 1.4f, 0.9f, fill);
        stroke.setColor(0xFFFDE047);
        stroke.setStrokeWidth(0.55f);
        canvas.drawLine(0f, -5.3f, 0f, 0.1f, stroke);
        // Side golden flowers
        fill.setColor(0xFFFDE047);
        canvas.drawCircle(-4.6f, -0.8f, 1.35f, fill);
        canvas.drawCircle(4.6f, -0.8f, 1.35f, fill);
    }

    private static void drawMoonHalo(Canvas canvas, Paint fill) {
        fill.setColor(0xFFFDE047);
        canvas.drawCircle(0f, -3.2f, 3.1f, fill);
        fill.setColor(0xFFF59E0B);
        drawMiniStar(canvas, fill, -4.6f, -1.6f, 1.6f);
        drawMiniStar(canvas, fill, 4.8f, -2.4f, 1.35f);
    }

    private static void drawSakuraCrown(Canvas canvas, Paint fill) {
        drawFivePetalFlower(canvas, fill, -3.4f, -1.4f, 2.2f, 0xFFF9A8D4, 0xFFDB2777);
        drawFivePetalFlower(canvas, fill, 0.4f, -3.0f, 2.6f, 0xFFFBCFE8, 0xFFEC4899);
        drawFivePetalFlower(canvas, fill, 3.8f, -1.2f, 2.0f, 0xFFF472B6, 0xFFBE185D);
    }

    private static void drawMapleCrown(Canvas canvas, Paint fill) {
        canvas.rotate(-8f);
        fill.setColor(0xFFEA580C);
        Path leaf = new Path();
        leaf.moveTo(0f, -6.2f);
        leaf.lineTo(1.5f, -2.6f);
        leaf.lineTo(4.8f, -2.2f);
        leaf.lineTo(2.4f, 0.2f);
        leaf.lineTo(3.4f, 1.6f);
        leaf.lineTo(0f, 0.4f);
        leaf.lineTo(-3.4f, 1.6f);
        leaf.lineTo(-2.4f, 0.2f);
        leaf.lineTo(-4.8f, -2.2f);
        leaf.lineTo(-1.5f, -2.6f);
        leaf.close();
        canvas.drawPath(leaf, fill);
        fill.setColor(0xFFFBBF24);
        canvas.drawCircle(4.2f, -0.2f, 1.3f, fill);
    }

    private static void drawWitchHat(Canvas canvas, Paint fill) {
        canvas.rotate(-10f);
        fill.setColor(0xFF4C1D95);
        Path cone = new Path();
        cone.moveTo(-4.4f, 0.2f);
        cone.lineTo(0.8f, -6.8f);
        cone.lineTo(4.4f, 0.2f);
        cone.close();
        canvas.drawPath(cone, fill);
        fill.setColor(0xFFFB923C);
        canvas.drawRect(-3.6f, -1.3f, 3.6f, -0.2f, fill);
        fill.setColor(0xFF3B0764);
        canvas.drawOval(new RectF(-6.4f, -0.5f, 6.4f, 1.7f), fill);
    }

    private static void drawPartyHat(Canvas canvas, Paint fill) {
        canvas.rotate(-10f);
        fill.setColor(0xFF2563EB);
        Path cone = new Path();
        cone.moveTo(-4.2f, 0.8f);
        cone.lineTo(0f, -6.4f);
        cone.lineTo(4.2f, 0.8f);
        cone.close();
        canvas.drawPath(cone, fill);
        fill.setColor(0xFFFDE047);
        canvas.drawCircle(0f, -6.6f, 1.45f, fill);
        fill.setColor(0xFFF472B6);
        canvas.drawCircle(-1.1f, -2.2f, 0.85f, fill);
        canvas.drawCircle(1.3f, -0.8f, 0.85f, fill);
    }

    private static void drawMiniStar(Canvas canvas, Paint p, float cx, float cy, float r) {
        Path star = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(i * 36.0 - 90.0);
            float rad = (i % 2 == 0) ? r : r * 0.44f;
            float x = cx + (float) (Math.cos(a) * rad);
            float y = cy + (float) (Math.sin(a) * rad);
            if (i == 0) star.moveTo(x, y);
            else star.lineTo(x, y);
        }
        star.close();
        canvas.drawPath(star, p);
    }

    private static void drawFivePetalFlower(
            Canvas canvas, Paint p, float cx, float cy, float r, int petalColor, int centerColor) {
        p.setColor(petalColor);
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(i * 72.0 - 90.0);
            float px = cx + (float) (Math.cos(a) * r * 0.55f);
            float py = cy + (float) (Math.sin(a) * r * 0.55f);
            canvas.drawCircle(px, py, r * 0.48f, p);
        }
        p.setColor(centerColor);
        canvas.drawCircle(cx, cy, r * 0.28f, p);
    }

    /** Creates a crisp 24x24 vector icon representing any {@link AtmospherePack}. */
    public static Drawable createPackIconDrawable(final AtmospherePack pack, final int fallbackTint) {
        return new Drawable() {
            private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                fill.setStyle(Paint.Style.FILL);
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                stroke.setStrokeJoin(Paint.Join.ROUND);
            }

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                if (b.isEmpty()) return;
                float s = Math.min(b.width(), b.height()) / 24f;
                canvas.save();
                canvas.translate(b.left + (b.width() - 24f * s) * 0.5f, b.top + (b.height() - 24f * s) * 0.5f);
                canvas.scale(s, s);
                if (pack == null || pack.isNone()) {
                    stroke.setColor(fallbackTint);
                    stroke.setStrokeWidth(1.8f);
                    canvas.drawCircle(12f, 12f, 7.5f, stroke);
                    canvas.drawLine(6.8f, 17.2f, 17.2f, 6.8f, stroke);
                } else {
                    drawEmblemAccessory(canvas, pack.emblemHatStyle, 12f, 15.5f, 1.35f);
                }
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); stroke.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); stroke.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /**
     * Top-edge touch-passthrough header decoration View drawing the active {@link AtmospherePack}'s
     * cultural/holiday motif (Vietnamese bamboo &amp; mini Nón Lá garland, Tết red lanterns, Christmas
     * fairy lights, Mid-Autumn moon &amp; stars, Sakura branch, Korean autumn canopy, Halloween
     * moon &amp; bats, New Year fireworks, or user's custom compressed WebP header banner).
     */
    public static final class HeaderDecorView extends View {
        private final float density;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wirePath = new Path();
        private final RectF dstRect = new RectF();

        private AtmospherePack pack = AtmospherePacks.NONE;
        private boolean light = false;
        private boolean attached = false;
        private boolean windowVisible = true;
        private String decodedBannerKey = "";
        private Bitmap decodedBanner;

        public HeaderDecorView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
        }

        public void configure(AtmospherePack pack, boolean light) {
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            this.light = light;
            if (this.pack.headerMotif == AtmospherePack.HeaderMotif.CUSTOM_BANNER
                    && !this.pack.customBannerBase64.isEmpty()) {
                if (!this.pack.customBannerBase64.equals(decodedBannerKey)) {
                    decodedBannerKey = this.pack.customBannerBase64;
                    decodedBanner = CustomThemeCodec.decodeBase64Bitmap(decodedBannerKey);
                }
            } else {
                decodedBannerKey = "";
                decodedBanner = null;
            }
            setVisibility(this.pack.headerMotif != AtmospherePack.HeaderMotif.NONE ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            attached = true;
            if (pack.headerMotif != AtmospherePack.HeaderMotif.NONE) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            attached = false;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            windowVisible = (visibility == VISIBLE);
            if (attached && windowVisible && pack.headerMotif != AtmospherePack.HeaderMotif.NONE) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || pack.headerMotif == AtmospherePack.HeaderMotif.NONE) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            boolean animate = attached && windowVisible && !AtmosphereEngine.isReducedMotion(getContext());
            float phase = animate ? (SystemClock.uptimeMillis() * 0.002f) : 0f;

            switch (pack.headerMotif) {
                case CUSTOM_BANNER:
                    if (decodedBanner != null && !decodedBanner.isRecycled()) {
                        fillPaint.setAlpha(light ? 190 : 170);
                        dstRect.set(0f, 0f, w, h);
                        canvas.drawBitmap(decodedBanner, null, dstRect, fillPaint);
                        fillPaint.setAlpha(255);
                    }
                    return; // static banner, no animation loop needed

                case VIETNAM_NON_LA_BAMBOO:
                    drawVietnamBambooHeader(canvas, w, h, phase);
                    break;

                case TET_LANTERNS:
                    drawTetLanternsHeader(canvas, w, h, phase);
                    break;

                case CHRISTMAS_FAIRY_LIGHTS:
                    drawFairyLightsHeader(canvas, w, h, phase);
                    break;

                case MID_AUTUMN_MOON_STARS:
                    drawMidAutumnHeader(canvas, w, h, phase);
                    break;

                case SAKURA_BRANCH:
                    drawSakuraBranchHeader(canvas, w, h, phase);
                    break;

                case KOREA_AUTUMN_CANOPY:
                    drawKoreaAutumnHeader(canvas, w, h, phase);
                    break;

                case HALLOWEEN_MOON_BATS:
                    drawHalloweenHeader(canvas, w, h, phase);
                    break;

                case NEW_YEAR_FIREWORKS:
                    drawFireworksHeader(canvas, w, h, phase);
                    break;

                default:
                    return;
            }

            if (animate) {
                postInvalidateOnAnimation();
            }
        }

        private void drawVietnamBambooHeader(Canvas canvas, int w, int h, float phase) {
            // Subtle sweeping silk-gold ribbon + hanging mini Nón Lá & lotus buds
            float yBase = Math.min(h * 0.34f, 12f * density);
            float sag = Math.min(h * 0.36f, 12f * density);
            strokePaint.setColor(light ? 0x66B45309 : 0x88FBBF24);
            strokePaint.setStrokeWidth(1.3f * density);
            wirePath.reset();
            wirePath.moveTo(0f, yBase);
            wirePath.quadTo(w * 0.25f, yBase + sag, w * 0.5f, yBase + 2f * density);
            wirePath.quadTo(w * 0.75f, yBase + sag, w, yBase);
            canvas.drawPath(wirePath, strokePaint);

            // Delicate bamboo leaves at left & right corners
            fillPaint.setColor(light ? 0xAA15803D : 0xAA34D399);
            drawBambooLeaf(canvas, 14f * density, yBase + 2f * density, 16f * density, 22f);
            drawBambooLeaf(canvas, 28f * density, yBase + 6f * density, 12f * density, 38f);
            drawBambooLeaf(canvas, w - 14f * density, yBase + 2f * density, 16f * density, 158f);
            drawBambooLeaf(canvas, w - 28f * density, yBase + 6f * density, 12f * density, 142f);

            // Hanging mini Nón Lá & lotus blossoms along the arc
            int items = 5;
            for (int i = 0; i < items; i++) {
                float u = (i + 0.5f) / items;
                float x = u * w;
                float localU = (u < 0.5f) ? (u * 2f) : ((u - 0.5f) * 2f);
                float y = yBase + 4f * sag * localU * (1f - localU);
                float sway = (float) Math.sin(phase + i * 1.1f) * 1.4f * density;
                if (i % 2 == 1) {
                    drawEmblemAccessory(canvas, AtmospherePack.EmblemHatStyle.NON_LA, x + sway, y + 7f * density, 0.85f * density);
                } else {
                    float pulse = 0.78f + 0.22f * (float) Math.sin(phase * 1.3f + i);
                    fillPaint.setColor(ContrastGuard.withAlpha(0xFFE85D75, Math.round(180 * pulse)));
                    canvas.drawCircle(x, y + 4f * density, 3.6f * density, fillPaint);
                    fillPaint.setColor(ContrastGuard.withAlpha(0xFFFDE047, Math.round(210 * pulse)));
                    drawMiniStar(canvas, fillPaint, x, y + 4f * density, 2.2f * density);
                }
            }
        }

        private void drawBambooLeaf(Canvas canvas, float x, float y, float len, float deg) {
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(deg);
            Path leaf = new Path();
            leaf.moveTo(0f, 0f);
            leaf.quadTo(len * 0.5f, -len * 0.22f, len, 0f);
            leaf.quadTo(len * 0.5f, len * 0.22f, 0f, 0f);
            leaf.close();
            canvas.drawPath(leaf, fillPaint);
            canvas.restore();
        }

        private void drawTetLanternsHeader(Canvas canvas, int w, int h, float phase) {
            float yBase = Math.min(h * 0.30f, 10f * density);
            float sag = Math.min(h * 0.30f, 10f * density);
            strokePaint.setColor(light ? 0x88D97706 : 0xAAFFD166);
            strokePaint.setStrokeWidth(1.2f * density);
            wirePath.reset();
            wirePath.moveTo(0f, yBase);
            wirePath.quadTo(w * 0.5f, yBase + sag, w, yBase);
            canvas.drawPath(wirePath, strokePaint);

            int count = 6;
            for (int i = 0; i < count; i++) {
                float u = (i + 0.5f) / count;
                float x = u * w;
                float y = yBase + 4f * sag * u * (1f - u);
                float sway = (float) Math.sin(phase * 1.1f + i * 0.9f) * 1.8f * density;
                float glow = 0.7f + 0.3f * (float) Math.sin(phase * 1.8f + i);

                fillPaint.setColor(ContrastGuard.withAlpha(0xFFFFD166, Math.round(52 * glow)));
                canvas.drawCircle(x + sway, y + 8f * density, 9f * density, fillPaint);

                fillPaint.setColor(0xFFD62828);
                canvas.drawOval(new RectF(x + sway - 4.5f * density, y + 3f * density,
                        x + sway + 4.5f * density, y + 12.5f * density), fillPaint);
                fillPaint.setColor(0xFFFBBF24);
                canvas.drawRect(x + sway - 2f * density, y + 2f * density, x + sway + 2f * density, y + 3.5f * density, fillPaint);
                canvas.drawRect(x + sway - 2f * density, y + 12f * density, x + sway + 2f * density, y + 13.5f * density, fillPaint);
                strokePaint.setColor(0xFFFDE047);
                strokePaint.setStrokeWidth(1f * density);
                canvas.drawLine(x + sway, y + 13.5f * density, x + sway, y + 17.5f * density, strokePaint);
            }
        }

        private void drawFairyLightsHeader(Canvas canvas, int w, int h, float phase) {
            int swags = 3;
            float yTop = Math.min(h * 0.22f, 8f * density);
            float sag = Math.min(h * 0.44f, 14f * density);
            strokePaint.setColor(light ? 0x55334155 : 0x66CBD5E1);
            strokePaint.setStrokeWidth(1.1f * density);
            wirePath.reset();
            float segW = w / (float) swags;
            wirePath.moveTo(0f, yTop);
            for (int s = 0; s < swags; s++) {
                float sx = s * segW;
                wirePath.quadTo(sx + segW * 0.5f, yTop + sag, sx + segW, yTop);
            }
            canvas.drawPath(wirePath, strokePaint);

            int[] colors = {0xFFFFC107, 0xFFEF4444, 0xFF10B981, 0xFF38BDF8, 0xFFF97316};
            int bulbs = 11;
            for (int i = 0; i < bulbs; i++) {
                float u = (i + 0.5f) / bulbs;
                float x = u * w;
                float local = (u * swags) % 1f;
                float y = yTop + 4f * sag * local * (1f - local);
                float pulse = 0.62f + 0.38f * (float) Math.sin(phase * 1.9f + i * 0.85f);
                int c = colors[i % colors.length];
                fillPaint.setColor(ContrastGuard.withAlpha(c, Math.round((light ? 55 : 85) * pulse)));
                canvas.drawCircle(x, y + 3.5f * density, 7.5f * density, fillPaint);
                fillPaint.setColor(ContrastGuard.withAlpha(c, Math.round(235 * pulse)));
                canvas.drawCircle(x, y + 3.5f * density, 2.9f * density, fillPaint);
            }
        }

        private void drawMidAutumnHeader(Canvas canvas, int w, int h, float phase) {
            float cy = Math.min(h * 0.48f, 16f * density);
            // Warm glowing full moon on upper-right
            float moonX = w - 34f * density;
            float glow = 0.78f + 0.22f * (float) Math.sin(phase);
            fillPaint.setColor(ContrastGuard.withAlpha(0xFFFDE047, Math.round(48 * glow)));
            canvas.drawCircle(moonX, cy, 16f * density, fillPaint);
            fillPaint.setColor(0xFFFDE68A);
            canvas.drawCircle(moonX, cy, 8.5f * density, fillPaint);

            // Twinkling star lanterns across the header
            for (int i = 0; i < 7; i++) {
                float x = (0.08f + i * 0.12f) * w;
                float y = cy + ((i % 2 == 0) ? -4f : 4f) * density;
                float tw = 0.6f + 0.4f * (float) Math.sin(phase * 2.2f + i * 1.3f);
                fillPaint.setColor(ContrastGuard.withAlpha(i % 2 == 0 ? 0xFFFBBF24 : 0xFFFB7185, Math.round(220 * tw)));
                drawMiniStar(canvas, fillPaint, x, y, (i % 2 == 0 ? 4.2f : 3.0f) * density);
            }
        }

        private void drawSakuraBranchHeader(Canvas canvas, int w, int h, float phase) {
            float y = Math.min(h * 0.35f, 12f * density);
            strokePaint.setColor(light ? 0x887C3E4A : 0x99C08497);
            strokePaint.setStrokeWidth(1.8f * density);
            wirePath.reset();
            wirePath.moveTo(0f, y - 3f * density);
            wirePath.cubicTo(w * 0.3f, y + 9f * density, w * 0.65f, y - 4f * density, w, y + 5f * density);
            canvas.drawPath(wirePath, strokePaint);

            for (int i = 0; i < 8; i++) {
                float u = (i + 0.4f) / 8f;
                float x = u * w;
                float by = y + (float) Math.sin(u * Math.PI * 2.0) * 5f * density;
                float sway = (float) Math.sin(phase + i) * 1.0f * density;
                drawFivePetalFlower(canvas, fillPaint, x + sway, by + 3f * density,
                        (3.4f + (i % 3) * 0.8f) * density,
                        (i % 2 == 0) ? 0xFFFBCFE8 : 0xFFF9A8D4, 0xFFDB2777);
            }
        }

        private void drawKoreaAutumnHeader(Canvas canvas, int w, int h, float phase) {
            float y = Math.min(h * 0.38f, 13f * density);
            int[] cols = {0xFFDC2626, 0xFFEA580C, 0xFFD97706, 0xFFF59E0B};
            for (int i = 0; i < 9; i++) {
                float x = ((i + 0.5f) / 9f) * w;
                float sway = (float) Math.sin(phase * 1.1f + i * 0.8f) * 2f * density;
                canvas.save();
                canvas.translate(x + sway, y + ((i % 2 == 0) ? -2f : 4f) * density);
                canvas.rotate((i % 2 == 0 ? -18f : 18f) + sway * 2f);
                fillPaint.setColor(ContrastGuard.withAlpha(cols[i % cols.length], light ? 205 : 225));
                drawBambooLeaf(canvas, -4f * density, 0f, 10f * density, 0f);
                drawBambooLeaf(canvas, -2f * density, 0f, 8f * density, -35f);
                drawBambooLeaf(canvas, -2f * density, 0f, 8f * density, 35f);
                canvas.restore();
            }
        }

        private void drawHalloweenHeader(Canvas canvas, int w, int h, float phase) {
            float cy = Math.min(h * 0.46f, 15f * density);
            // Violet glowing crescent moon
            float mx = w - 30f * density;
            fillPaint.setColor(0x44A78BFA);
            canvas.drawCircle(mx, cy, 14f * density, fillPaint);
            fillPaint.setColor(0xFFC4B5FD);
            canvas.drawCircle(mx, cy, 7.5f * density, fillPaint);
            // Tiny fluttering bats + amber glow dots
            for (int i = 0; i < 6; i++) {
                float x = (0.10f + i * 0.14f) * w;
                float dy = (float) Math.sin(phase * 2.1f + i * 1.2f) * 2.5f * density;
                fillPaint.setColor(i % 2 == 0 ? (light ? 0xCC4C1D95 : 0xDDA78BFA) : 0xDDFA8B2B);
                if (i % 2 == 0) {
                    Path bat = new Path();
                    float r = 4.5f * density;
                    bat.moveTo(x, cy + dy - r * 0.3f);
                    bat.quadTo(x + r * 0.6f, cy + dy - r, x + r * 1.3f, cy + dy);
                    bat.quadTo(x + r * 0.6f, cy + dy + r * 0.4f, x, cy + dy + r * 0.4f);
                    bat.quadTo(x - r * 0.6f, cy + dy + r * 0.4f, x - r * 1.3f, cy + dy);
                    bat.quadTo(x - r * 0.6f, cy + dy - r, x, cy + dy - r * 0.3f);
                    bat.close();
                    canvas.drawPath(bat, fillPaint);
                } else {
                    canvas.drawCircle(x, cy + dy, 2.5f * density, fillPaint);
                }
            }
        }

        private void drawFireworksHeader(Canvas canvas, int w, int h, float phase) {
            float cy = Math.min(h * 0.48f, 16f * density);
            int[] cols = {0xFFFDE047, 0xFF38BDF8, 0xFFF472B6, 0xFFA78BFA, 0xFF34D399};
            for (int i = 0; i < 5; i++) {
                float cx = ((i + 0.5f) / 5f) * w;
                float burst = 0.55f + 0.45f * (float) Math.sin(phase * 2.0f + i * 1.4f);
                float r = (6f + 6f * burst) * density;
                strokePaint.setColor(ContrastGuard.withAlpha(cols[i], Math.round(215 * burst)));
                strokePaint.setStrokeWidth(1.3f * density);
                for (int ray = 0; ray < 8; ray++) {
                    double a = Math.toRadians(ray * 45.0 + i * 15.0);
                    float x1 = cx + (float) (Math.cos(a) * r * 0.3f);
                    float y1 = cy + (float) (Math.sin(a) * r * 0.3f);
                    float x2 = cx + (float) (Math.cos(a) * r);
                    float y2 = cy + (float) (Math.sin(a) * r);
                    canvas.drawLine(x1, y1, x2, y2, strokePaint);
                }
            }
        }
    }

    /**
     * Compact atmospheric trailing pill injected into Telegram's Settings entry row
     * Renders the settings header trail artwork for ALL active Atmosphere Packs.
     */
    public static final class SettingsTrailBadgeView extends View {
        private final float density;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pillRect = new RectF();
        private AtmospherePack pack = AtmospherePacks.NONE;

        public SettingsTrailBadgeView(Context context, AtmospherePack pack) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
        }

        public void setPack(AtmospherePack pack) {
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            setVisibility(this.pack.isActive() ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(Math.round(58f * density), Math.round(28f * density));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.isActive()) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            pillRect.set(density, density, w - density, h - density);
            float r = pillRect.height() * 0.5f;
            fillPaint.setColor(ContrastGuard.withAlpha(pack.accentLight, 34));
            canvas.drawRoundRect(pillRect, r, r, fillPaint);
            strokePaint.setColor(ContrastGuard.withAlpha(pack.accentLight, 92));
            strokePaint.setStrokeWidth(density);
            canvas.drawRoundRect(pillRect, r, r, strokePaint);

            drawEmblemAccessory(canvas, pack.emblemHatStyle, w * 0.36f, h * 0.62f, 1.15f * density);
            fillPaint.setColor(pack.secondaryLight);
            drawMiniStar(canvas, fillPaint, w * 0.74f, h * 0.50f, 4.2f * density);
        }
    }

    /**
     * Lightweight non-interactive overlay that perches the active {@link AtmospherePack}'s
     * cultural/holiday hat or crown (Vietnamese Nón Lá, Santa Hat, Tết Lantern, Mid-Autumn Moon,
     * Sakura Crown, Maple Crown, Witch Hat, Party Hat) directly onto Telegram's chat-list
     * ActionBar title view, adapting cleanly to light/dark themes and RTL layouts.
     */
    public static final class TitleHatOverlayView extends View {
        private final float density;
        private AtmospherePack pack = AtmospherePacks.NONE;
        private java.lang.ref.WeakReference<View> titleAnchorRef;
        private boolean lightTheme = true;

        public TitleHatOverlayView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public void configure(AtmospherePack pack, View titleAnchor, boolean lightTheme) {
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            this.titleAnchorRef = titleAnchor != null ? new java.lang.ref.WeakReference<>(titleAnchor) : null;
            this.lightTheme = lightTheme;
            boolean visible = this.pack.isActive()
                    && this.pack.emblemHatStyle != AtmospherePack.EmblemHatStyle.NONE;
            setVisibility(visible ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.isActive()
                    || pack.emblemHatStyle == AtmospherePack.EmblemHatStyle.NONE) {
                return;
            }
            View anchor = titleAnchorRef != null ? titleAnchorRef.get() : null;
            if (anchor == null || anchor.getVisibility() != VISIBLE || anchor.getWidth() <= 0 || anchor.getHeight() <= 0) {
                return;
            }
            if (!(getParent() instanceof View)) return;

            int[] myLoc = new int[2];
            int[] anchorLoc = new int[2];
            getLocationInWindow(myLoc);
            anchor.getLocationInWindow(anchorLoc);

            float relLeft = anchorLoc[0] - myLoc[0];
            float relTop = anchorLoc[1] - myLoc[1];
            if (relLeft < -32f * density || relLeft > getWidth()) return;

            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float titleMidY = relTop + anchor.getHeight() * 0.5f;
            // Position the hat neatly over the leading glyph's cap height
            float hatCx = rtl
                    ? (relLeft + anchor.getWidth() - 8.5f * density)
                    : (relLeft + 8.5f * density);
            float brimY = titleMidY - 7.5f * density;
            float scale = 1.25f * density;

            // Subtle halo under light/dark hats so it remains crisp against any ActionBar tint
            Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            shadow.setColor(lightTheme ? 0x16000000 : 0x22FFFFFF);
            canvas.drawCircle(hatCx, brimY - 1.5f * density, 7.5f * density, shadow);

            drawEmblemAccessory(canvas, pack.emblemHatStyle, hatCx, brimY, scale);
        }
    }
}
