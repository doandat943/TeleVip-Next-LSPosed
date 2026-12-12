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
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import com.magiii.televipnext.design.custom.CustomThemeCodec;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.util.function.Supplier;

/**
 * Pure programmatic Canvas artwork for TeleVip Next's cultural &amp; holiday Atmosphere Packs.
 * <p>
 * Renders:
 * <ul>
 *     <li>Emblem accessories perched on Ghost icons &amp; Telegram's chat-list title
 *         ({@link #drawEmblemAccessory}) — including the Vietnamese Nón Lá with woven ribs &amp;
 *         crimson strap, glossy Santa Hat, Lantern Crown, Moon Halo, Sakura Crown, Maple Crown,
 *         Witch Hat, and New Year Party Hat</li>
 *     <li>Pack icon drawables ({@link #createPackIconDrawable})</li>
 *     <li>Top-edge {@link HeaderDecorView} for Settings, Welcome, and Telegram headers</li>
 *     <li>Animated 4-charm {@link SettingsTrailBadgeView} for Telegram's Settings entry row</li>
 *     <li>Live-tracked {@link TitleHatOverlayView} perched onto Telegram's chat-list title</li>
 * </ul>
 */
public final class AtmosphereArtwork {

    private AtmosphereArtwork() {}

    private static final class EmblemScratch {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path1 = new Path();
        final Path path2 = new Path();
        final Path starPath = new Path();
        final RectF rect1 = new RectF();
        final LinearGradient nonLaGradient = new LinearGradient(
                -7f, -6f, 7f, 2f, 0xFFFEF08A, 0xFFD9942A, Shader.TileMode.CLAMP);
    }

    private static final ThreadLocal<EmblemScratch> EMBLEM_SCRATCH =
            ThreadLocal.withInitial(EmblemScratch::new);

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
        EmblemScratch s = EMBLEM_SCRATCH.get();
        Paint p = s.fill;
        p.reset();
        p.setFlags(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        Paint stroke = s.stroke;
        stroke.reset();
        stroke.setFlags(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        canvas.save();
        canvas.translate(cx, brimY);
        canvas.scale(scale, scale);

        switch (style) {
            case NON_LA:
                drawNonLa(canvas, p, stroke, s);
                break;
            case SANTA_HAT:
                drawSantaHat(canvas, p, stroke, s);
                break;
            case LANTERN_CROWN:
                drawLanternCrown(canvas, p, stroke, s);
                break;
            case MOON_HALO:
                drawMoonHalo(canvas, p);
                break;
            case SAKURA_CROWN:
                drawSakuraCrown(canvas, p);
                break;
            case MAPLE_CROWN:
                drawMapleCrown(canvas, p, s);
                break;
            case WITCH_HAT:
                drawWitchHat(canvas, p, s);
                break;
            case PARTY_HAT:
                drawPartyHat(canvas, p, s);
                break;
            default:
                break;
        }
        canvas.restore();
    }

    /** Iconic Vietnamese conical straw hat (Nón Lá) with woven ribs, crimson chin ribbon &amp; gold star glint. */
    private static void drawNonLa(Canvas canvas, Paint fill, Paint stroke, EmblemScratch s) {
        canvas.rotate(-6f);
        // Subtle crimson chin-ribbon loops tucked under the rim
        stroke.setColor(0xFFD62828);
        stroke.setStrokeWidth(0.75f);
        Path strap = s.path1;
        strap.reset();
        strap.moveTo(-4.8f, 0.3f);
        strap.quadTo(-3.4f, 2.2f, -2.0f, 1.3f);
        strap.moveTo(4.8f, 0.3f);
        strap.quadTo(3.4f, 2.2f, 2.0f, 1.3f);
        canvas.drawPath(strap, stroke);

        // Conical straw body with warm sunlit gradient
        Path cone = s.path2;
        cone.reset();
        cone.moveTo(0f, -6.5f);
        cone.lineTo(7.6f, 0.75f);
        cone.quadTo(0f, 2.2f, -7.6f, 0.75f);
        cone.close();
        fill.setShader(s.nonLaGradient);
        canvas.drawPath(cone, fill);
        fill.setShader(null);

        // Woven bamboo horizontal rings & subtle highlight
        stroke.setColor(0x99925C16);
        stroke.setStrokeWidth(0.48f);
        Path rib = s.path1;
        rib.reset();
        rib.moveTo(-4.7f, -1.9f);
        rib.quadTo(0f, -1.0f, 4.7f, -1.9f);
        canvas.drawPath(rib, stroke);

        rib.reset();
        rib.moveTo(-2.6f, -3.9f);
        rib.quadTo(0f, -3.3f, 2.6f, -3.9f);
        canvas.drawPath(rib, stroke);

        // Outer rim accent
        stroke.setColor(0xFFB46914);
        stroke.setStrokeWidth(0.68f);
        canvas.drawPath(cone, stroke);

        // Crimson-gold Vietnamese star emblem on the front slope
        fill.setColor(0xFFD62828);
        canvas.drawCircle(0f, -2.5f, 1.5f, fill);
        fill.setColor(0xFFFDE047);
        drawMiniStar(canvas, fill, 0f, -2.5f, 1.1f);
    }

    /** Flagship crimson Santa hat with glossy fold highlight, tilted fluffy cuff &amp; rim-stroked pom-pom. */
    private static void drawSantaHat(Canvas canvas, Paint fill, Paint stroke, EmblemScratch s) {
        // Subtle shadow directly under brim so white cuff separates cleanly on light themes
        fill.setColor(Color.argb(46, 0, 20, 40));
        s.rect1.set(-6.0f, -0.3f, 5.4f, 1.55f);
        canvas.drawOval(s.rect1, fill);

        // Main crimson cap curving jauntily to the right
        Path cap = s.path1;
        cap.reset();
        cap.moveTo(-5.4f, -0.2f);
        cap.cubicTo(-4.6f, -4.6f, -1.2f, -6.9f, 2.3f, -5.6f);
        cap.cubicTo(4.6f, -4.7f, 6.2f, -3.1f, 6.9f, -1.7f);
        cap.cubicTo(5.6f, -1.3f, 4.7f, -1.8f, 3.8f, -2.5f);
        cap.cubicTo(4.3f, -1.5f, 4.7f, -0.7f, 4.8f, -0.2f);
        cap.close();
        fill.setColor(Color.rgb(229, 57, 53));
        canvas.drawPath(cap, fill);

        // Inner glossy highlight stroke along top-left fold
        stroke.setStrokeWidth(1.05f);
        stroke.setColor(Color.argb(120, 255, 165, 160));
        Path shine = s.path2;
        shine.reset();
        shine.moveTo(-3.4f, -1.6f);
        shine.quadTo(-1.4f, -4.7f, 1.7f, -4.4f);
        canvas.drawPath(shine, stroke);

        // Fluffy white brim (tilted slightly for charm)
        canvas.save();
        canvas.rotate(-3.5f);
        s.rect1.set(-6.0f, -1.35f, 5.3f, 1.05f);
        fill.setColor(Color.WHITE);
        canvas.drawRoundRect(s.rect1, 1.25f, 1.25f, fill);
        stroke.setStrokeWidth(0.45f);
        stroke.setColor(Color.argb(85, 148, 178, 210));
        canvas.drawRoundRect(s.rect1, 1.25f, 1.25f, stroke);
        canvas.restore();

        // Plump white pom-pom at drooping tail tip
        fill.setColor(Color.argb(40, 0, 20, 40));
        canvas.drawCircle(7.15f, -0.85f, 1.75f, fill);
        fill.setColor(Color.WHITE);
        canvas.drawCircle(7.05f, -1.25f, 1.75f, fill);
        stroke.setStrokeWidth(0.4f);
        stroke.setColor(Color.argb(75, 148, 178, 210));
        canvas.drawCircle(7.05f, -1.25f, 1.75f, stroke);
    }

    private static void drawLanternCrown(Canvas canvas, Paint fill, Paint stroke, EmblemScratch s) {
        fill.setColor(0xFFD62828);
        s.rect1.set(-3.4f, -5.5f, 3.4f, 0.3f);
        canvas.drawOval(s.rect1, fill);
        fill.setColor(0xFFFBBF24);
        canvas.drawRect(-1.4f, -6.1f, 1.4f, -5.1f, fill);
        canvas.drawRect(-1.4f, 0.0f, 1.4f, 0.9f, fill);
        stroke.setColor(0xFFFDE047);
        stroke.setStrokeWidth(0.55f);
        canvas.drawLine(0f, -5.3f, 0f, 0.1f, stroke);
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

    private static void drawMapleCrown(Canvas canvas, Paint fill, EmblemScratch s) {
        canvas.rotate(-8f);
        fill.setColor(0xFFEA580C);
        Path leaf = s.path1;
        leaf.reset();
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

    private static void drawWitchHat(Canvas canvas, Paint fill, EmblemScratch s) {
        canvas.rotate(-10f);
        fill.setColor(0xFF4C1D95);
        Path cone = s.path1;
        cone.reset();
        cone.moveTo(-4.4f, 0.2f);
        cone.lineTo(0.8f, -6.8f);
        cone.lineTo(4.4f, 0.2f);
        cone.close();
        canvas.drawPath(cone, fill);
        fill.setColor(0xFFFB923C);
        canvas.drawRect(-3.6f, -1.3f, 3.6f, -0.2f, fill);
        fill.setColor(0xFF3B0764);
        s.rect1.set(-6.4f, -0.5f, 6.4f, 1.7f);
        canvas.drawOval(s.rect1, fill);
    }

    private static void drawPartyHat(Canvas canvas, Paint fill, EmblemScratch s) {
        canvas.rotate(-10f);
        fill.setColor(0xFF2563EB);
        Path cone = s.path1;
        cone.reset();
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

    static void drawMiniStar(Canvas canvas, Paint p, float cx, float cy, float r) {
        Path star = EMBLEM_SCRATCH.get().starPath;
        star.reset();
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

    static void drawFivePetalFlower(
            Canvas canvas, Paint p, float cx, float cy, float r, int petalColor, int centerColor) {
        p.setColor(petalColor);
        for (int i = 0; i < 5; i++) {
            double a = Math.toRadians(i * 72.0 - 90.0);
            float px = cx + (float) (Math.cos(a) * r * 0.56f);
            float py = cy + (float) (Math.sin(a) * r * 0.56f);
            canvas.drawCircle(px, py, r * 0.48f, p);
        }
        p.setColor(centerColor);
        canvas.drawCircle(cx, cy, r * 0.30f, p);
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
     * flagship cultural/holiday garland cleanly beneath the status bar (Vietnamese bamboo, Nón Lá
     * &amp; lotus garland, Tết Hội An lanterns, Christmas glowing fairy lights with socket caps &amp;
     * 2-ring halos, Mid-Autumn moon &amp; star lanterns, Sakura branch, Korean autumn canopy,
     * Halloween crescent moon &amp; bats, New Year fireworks, or custom WebP header banner).
     */
    public static final class HeaderDecorView extends View {
        private static final int[] FAIRY_BULB_COLORS = new int[]{
                Color.rgb(255, 209, 102), // Warm Gold
                Color.rgb(255, 90, 110),  // Festive Ruby
                Color.rgb(52, 211, 153),  // Pine Emerald
                Color.rgb(96, 165, 250),  // Winter Sky
                Color.rgb(251, 191, 36),  // Soft Amber
        };

        private final float density;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint specPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wirePath = new Path();
        private final Path shapePath = new Path();
        private final RectF dstRect = new RectF();
        private final RectF bulbRect = new RectF();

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
            glowPaint.setStyle(Paint.Style.FILL);
            specPaint.setStyle(Paint.Style.FILL);
            specPaint.setColor(Color.argb(215, 255, 255, 255));
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        public void configure(AtmospherePack pack, boolean light) {
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            this.light = light;
            if (this.pack.headerMotif == AtmospherePack.HeaderMotif.CUSTOM_BANNER
                    && !this.pack.customBannerBase64.isEmpty()) {
                if (!this.pack.customBannerBase64.equals(decodedBannerKey)) {
                    decodedBannerKey = this.pack.customBannerBase64;
                    setDecodedBanner(CustomThemeCodec.decodeBase64Bitmap(decodedBannerKey));
                }
            } else {
                decodedBannerKey = "";
                setDecodedBanner(null);
            }
            setVisibility(this.pack.headerMotif != AtmospherePack.HeaderMotif.NONE ? VISIBLE : GONE);
            invalidate();
        }

        private void setDecodedBanner(Bitmap next) {
            Bitmap prev = decodedBanner;
            decodedBanner = next;
            if (prev != null && prev != next && !prev.isRecycled()) {
                prev.recycle();
            }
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
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility == VISIBLE && attached && windowVisible && isShown()
                    && pack.headerMotif != AtmospherePack.HeaderMotif.NONE) {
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
            float tSec = animate ? (SystemClock.uptimeMillis() * 0.001f) : 0.5f;

            switch (pack.headerMotif) {
                case CUSTOM_BANNER:
                    if (decodedBanner != null && !decodedBanner.isRecycled()) {
                        fillPaint.setAlpha(light ? 195 : 175);
                        dstRect.set(0f, 0f, w, h);
                        canvas.drawBitmap(decodedBanner, null, dstRect, fillPaint);
                        fillPaint.setAlpha(255);
                    }
                    return;

                case VIETNAM_NON_LA_BAMBOO:
                    drawVietnamBambooHeader(canvas, w, h, tSec);
                    break;

                case TET_LANTERNS:
                    drawTetLanternsHeader(canvas, w, h, tSec);
                    break;

                case CHRISTMAS_FAIRY_LIGHTS:
                    drawFairyLightsHeader(canvas, w, h, tSec);
                    break;

                case MID_AUTUMN_MOON_STARS:
                    drawMidAutumnHeader(canvas, w, h, tSec);
                    break;

                case SAKURA_BRANCH:
                    drawSakuraBranchHeader(canvas, w, h, tSec);
                    break;

                case KOREA_AUTUMN_CANOPY:
                    drawKoreaAutumnHeader(canvas, w, h, tSec);
                    break;

                case HALLOWEEN_MOON_BATS:
                    drawHalloweenHeader(canvas, w, h, tSec);
                    break;

                case NEW_YEAR_FIREWORKS:
                    drawFireworksHeader(canvas, w, h, tSec);
                    break;

                default:
                    return;
            }

            if (animate && isShown()) {
                postInvalidateOnAnimation();
            }
        }

        /**
         * Flagship Vietnamese festive garland: warm crimson-gold 2-swag silk cord framed by lush
         * layered emerald bamboo leaves, 3 swaying miniature Nón Lá ornaments suspended by red silk
         * knots, and 4 glowing layered 5-petal lotus blossoms.
         */
        private void drawVietnamBambooHeader(Canvas canvas, int w, int h, float tSec) {
            float topY = 1.5f * density;
            float dipMax = Math.min(h * 0.22f, 5.4f * density);

            // Rich lacquered gold-crimson dual-swag cord (crisp on both white and dark headers)
            strokePaint.setColor(light ? 0xB8B45309 : 0xCCFBBF24);
            strokePaint.setStrokeWidth(1.35f * density);
            wirePath.reset();
            wirePath.moveTo(0f, topY);
            wirePath.quadTo(w * 0.25f, topY + dipMax * 2f, w * 0.5f, topY + 1.2f * density);
            wirePath.quadTo(w * 0.75f, topY + dipMax * 2f, w, topY);
            canvas.drawPath(wirePath, strokePaint);

            // Lush layered emerald & jade bamboo clusters at both upper corners
            drawBambooCluster(canvas, 6f * density, topY + 1.5f * density, false);
            drawBambooCluster(canvas, w - 6f * density, topY + 1.5f * density, true);

            // 7 alternating ornaments along the arc: glowing lotus blossoms & swaying Nón Lá
            int count = 7;
            for (int i = 0; i < count; i++) {
                float u = (i + 0.5f) / (float) count;
                float x = u * w;
                float seg = (u * 2f) % 1f;
                float wireY = topY + 4f * dipMax * seg * (1f - seg);
                float sway = (float) Math.sin(tSec * 1.9f + i * 1.15f) * 1.2f * density;
                float pulse = 0.72f + 0.28f * (0.5f + 0.5f * (float) Math.sin(tSec * 2.1f + i * 0.9f));

                // Tiny crimson silk knot + short hanger cord
                strokePaint.setColor(light ? 0xCCD62828 : 0xEEF87171);
                strokePaint.setStrokeWidth(1.0f * density);
                canvas.drawLine(x, wireY, x + sway * 0.5f, wireY + 2.4f * density, strokePaint);
                fillPaint.setColor(0xFFD62828);
                canvas.drawCircle(x, wireY + 0.4f * density, 1.3f * density, fillPaint);

                if (i % 2 == 1) {
                    // Warm golden ambient aura + crisp swaying Nón Lá ornament
                    float cy = wireY + 8.6f * density;
                    glowPaint.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round((light ? 34 : 52) * pulse)));
                    canvas.drawCircle(x + sway, cy - 2.0f * density, 7.6f * density, glowPaint);
                    drawEmblemAccessory(canvas, AtmospherePack.EmblemHatStyle.NON_LA, x + sway, cy, 0.98f * density);
                } else {
                    // Glowing 5-petal layered pink lotus blossom with golden stamen center
                    float ly = wireY + 6.4f * density;
                    glowPaint.setColor(ContrastGuard.withAlpha(0xFFF43F5E, Math.round((light ? 32 : 54) * pulse)));
                    canvas.drawCircle(x + sway * 0.6f, ly, 7.2f * density, glowPaint);
                    glowPaint.setColor(ContrastGuard.withAlpha(0xFFFB7185, Math.round((light ? 55 : 80) * pulse)));
                    canvas.drawCircle(x + sway * 0.6f, ly, 4.5f * density, glowPaint);
                    drawFivePetalFlower(
                            canvas, fillPaint,
                            x + sway * 0.6f, ly, 4.2f * density,
                            light ? 0xFFE11D48 : 0xFFFB7185,
                            0xFFFDE047);
                    // Crisp inner highlight petals
                    fillPaint.setColor(ContrastGuard.withAlpha(0xFFFFE4E6, Math.round(165 * pulse)));
                    canvas.drawCircle(x + sway * 0.6f - 0.8f * density, ly - 0.9f * density, 0.9f * density, fillPaint);
                }
            }
        }

        private void drawBambooCluster(Canvas canvas, float anchorX, float anchorY, boolean mirrorRight) {
            float dir = mirrorRight ? -1f : 1f;
            int darkLeaf = light ? 0xD415803D : 0xD810B981;
            int brightLeaf = light ? 0xE616A34A : 0xEB34D399;
            fillPaint.setColor(darkLeaf);
            drawBambooLeaf(canvas, anchorX, anchorY, 17f * density, mirrorRight ? 158f : 22f);
            drawBambooLeaf(canvas, anchorX + dir * 10f * density, anchorY + 2f * density, 14f * density, mirrorRight ? 136f : 44f);
            fillPaint.setColor(brightLeaf);
            drawBambooLeaf(canvas, anchorX + dir * 4f * density, anchorY + 1f * density, 14.5f * density, mirrorRight ? 170f : 10f);
            drawBambooLeaf(canvas, anchorX + dir * 18f * density, anchorY + 4f * density, 11.5f * density, mirrorRight ? 150f : 30f);
        }

        private void drawBambooLeaf(Canvas canvas, float x, float y, float len, float deg) {
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(deg);
            shapePath.reset();
            shapePath.moveTo(0f, 0f);
            shapePath.quadTo(len * 0.5f, -len * 0.23f, len, 0f);
            shapePath.quadTo(len * 0.5f, len * 0.23f, 0f, 0f);
            shapePath.close();
            canvas.drawPath(shapePath, fillPaint);
            canvas.restore();
        }

        /** Upgraded Tết Hội An crimson ribbed lanterns with warm 2-ring halos, silk tassels &amp; golden Hoa Mai. */
        private void drawTetLanternsHeader(Canvas canvas, int w, int h, float tSec) {
            float topY = 2.0f * density;
            float dipMax = Math.min(h * 0.25f, 6.4f * density);
            strokePaint.setColor(light ? 0xB8D97706 : 0xCCFFD166);
            strokePaint.setStrokeWidth(1.3f * density);
            wirePath.reset();
            wirePath.moveTo(0f, topY);
            wirePath.quadTo(w * 0.25f, topY + dipMax * 2f, w * 0.5f, topY + 1.4f * density);
            wirePath.quadTo(w * 0.75f, topY + dipMax * 2f, w, topY);
            canvas.drawPath(wirePath, strokePaint);

            int count = 7;
            for (int i = 0; i < count; i++) {
                float u = (i + 0.5f) / (float) count;
                float x = u * w;
                float seg = (u * 2f) % 1f;
                float wy = topY + 4f * dipMax * seg * (1f - seg);
                float sway = (float) Math.sin(tSec * 1.8f + i * 0.95f) * 1.4f * density;
                float glow = 0.68f + 0.32f * (0.5f + 0.5f * (float) Math.sin(tSec * 2.2f + i));

                if (i % 2 == 0) {
                    // Ribbed Hội An lantern with 2-ring warm amber halo
                    float lx = x + sway;
                    float ly = wy + 8.5f * density;
                    glowPaint.setColor(ContrastGuard.withAlpha(0xFFFFD166, Math.round((light ? 36 : 56) * glow)));
                    canvas.drawCircle(lx, ly, 9.2f * density, glowPaint);
                    glowPaint.setColor(ContrastGuard.withAlpha(0xFFFB923C, Math.round((light ? 50 : 72) * glow)));
                    canvas.drawCircle(lx, ly, 5.8f * density, glowPaint);

                    // Top hanger + gold cap
                    strokePaint.setColor(0xFFF59E0B);
                    strokePaint.setStrokeWidth(1.0f * density);
                    canvas.drawLine(x, wy, lx, ly - 5.2f * density, strokePaint);

                    fillPaint.setColor(0xFFD62828);
                    bulbRect.set(lx - 4.8f * density, ly - 4.4f * density, lx + 4.8f * density, ly + 4.8f * density);
                    canvas.drawOval(bulbRect, fillPaint);

                    // Golden vertical ribs inside lantern
                    strokePaint.setColor(0xAAFDE047);
                    strokePaint.setStrokeWidth(0.75f * density);
                    canvas.drawLine(lx, ly - 4.2f * density, lx, ly + 4.6f * density, strokePaint);
                    bulbRect.set(lx - 2.3f * density, ly - 4.2f * density, lx + 2.3f * density, ly + 4.6f * density);
                    canvas.drawOval(bulbRect, strokePaint);

                    // Gold caps & swaying silk tassel
                    fillPaint.setColor(0xFFFBBF24);
                    canvas.drawRect(lx - 2.2f * density, ly - 5.3f * density, lx + 2.2f * density, ly - 3.9f * density, fillPaint);
                    canvas.drawRect(lx - 2.2f * density, ly + 4.4f * density, lx + 2.2f * density, ly + 5.7f * density, fillPaint);
                    strokePaint.setColor(0xFFFDE047);
                    strokePaint.setStrokeWidth(1.1f * density);
                    canvas.drawLine(lx, ly + 5.7f * density, lx + sway * 0.4f, ly + 9.8f * density, strokePaint);
                } else {
                    // Golden Hoa Mai 5-petal blossom tucked along cord
                    float fy = wy + 6.0f * density;
                    glowPaint.setColor(ContrastGuard.withAlpha(0xFFFDE047, Math.round(45 * glow)));
                    canvas.drawCircle(x, fy, 6.2f * density, glowPaint);
                    drawFivePetalFlower(canvas, fillPaint, x, fy, 4.1f * density, 0xFFFACC15, 0xFFD62828);
                }
            }
        }

        /**
         * Flagship Christmas Fairy Lights — faithfully restored to v1.5.2.1 craft:
         * 3-swag pine-green catenary wire, dark rounded socket caps, teardrop oval glowing bulbs,
         * hardware-accelerated 2-ring concentric halos, and crisp white specular glints.
         */
        private void drawFairyLightsHeader(Canvas canvas, int w, int h, float tSec) {
            int segs = 3;
            float segW = w / (float) segs;
            float topY = 1.6f * density;
            float dipAmp = 6.8f * density;
            float ctrlY = topY + dipAmp * 2f;

            strokePaint.setStrokeWidth(Math.max(1f, 1.05f * density));
            strokePaint.setColor(light ? Color.argb(105, 34, 72, 56) : Color.argb(130, 115, 165, 145));
            wirePath.reset();
            wirePath.moveTo(0f, topY);
            for (int s = 0; s < segs; s++) {
                float sx = s * segW;
                wirePath.quadTo(sx + segW * 0.5f, ctrlY, sx + segW, topY);
            }
            canvas.drawPath(wirePath, strokePaint);

            int bulbCount = 11;
            float bulbRx = 2.05f * density;
            float bulbRy = 2.95f * density;
            int capCol = light ? Color.rgb(52, 74, 64) : Color.rgb(86, 112, 102);

            for (int i = 0; i < bulbCount; i++) {
                float xNorm = (i + 0.5f) / (float) bulbCount;
                float bx = xNorm * w;
                float seg = (xNorm * 3f) % 1f;
                float dip = 4f * seg * (1f - seg);
                float wy = topY + dip * dipAmp;
                float cy = wy + 3.8f * density;

                float speed = 1.4f + (i % 3) * 0.35f;
                float phase = i * 1.17f;
                float pulse = 0.62f + 0.38f * (0.5f + 0.5f * (float) Math.sin(tSec * speed + phase));
                int c = FAIRY_BULB_COLORS[i % FAIRY_BULB_COLORS.length];

                // Soft hardware-accelerated 2-ring halo
                glowPaint.setColor(c);
                glowPaint.setAlpha(Math.round((light ? 40 : 52) * pulse));
                canvas.drawCircle(bx, cy, 7.8f * density * (0.9f + 0.14f * pulse), glowPaint);
                glowPaint.setAlpha(Math.round((light ? 70 : 88) * pulse));
                canvas.drawCircle(bx, cy, 4.7f * density, glowPaint);

                // Socket cap
                fillPaint.setColor(capCol);
                bulbRect.set(bx - 1.15f * density, wy - 0.3f * density, bx + 1.15f * density, wy + 1.6f * density);
                canvas.drawRoundRect(bulbRect, 0.6f * density, 0.6f * density, fillPaint);

                // Teardrop glowing bulb body
                fillPaint.setColor(c);
                fillPaint.setAlpha(Math.round(188 + 67 * pulse));
                bulbRect.set(bx - bulbRx, cy - bulbRy, bx + bulbRx, cy + bulbRy);
                canvas.drawOval(bulbRect, fillPaint);
                fillPaint.setAlpha(255);

                // Crisp specular glint
                specPaint.setAlpha(Math.round(155 + 85 * pulse));
                canvas.drawCircle(bx - 0.65f * density, cy - 0.9f * density, 0.72f * density, specPaint);
            }
        }

        private void drawMidAutumnHeader(Canvas canvas, int w, int h, float tSec) {
            float topY = 2.0f * density;
            float moonX = w - 34f * density;
            float moonY = Math.min(h * 0.44f, 13.5f * density);
            float glow = 0.76f + 0.24f * (float) Math.sin(tSec * 1.5f);

            // Soft 2-ring warm moonlight aura
            glowPaint.setColor(ContrastGuard.withAlpha(0xFFFDE047, Math.round(34 * glow)));
            canvas.drawCircle(moonX, moonY, 17f * density, glowPaint);
            glowPaint.setColor(ContrastGuard.withAlpha(0xFFFBBF24, Math.round(62 * glow)));
            canvas.drawCircle(moonX, moonY, 11.5f * density, glowPaint);
            fillPaint.setColor(0xFFFEF08A);
            canvas.drawCircle(moonX, moonY, 8.0f * density, fillPaint);

            // Hanging Đèn Ông Sao star lanterns along top gold thread
            for (int i = 0; i < 7; i++) {
                float x = (0.07f + i * 0.125f) * w;
                float drop = ((i % 2 == 0) ? 10.5f : 15.5f) * density;
                float sway = (float) Math.sin(tSec * 1.7f + i * 1.1f) * 1.2f * density;
                float tw = 0.62f + 0.38f * (float) Math.sin(tSec * 2.5f + i * 1.3f);

                strokePaint.setColor(ContrastGuard.withAlpha(0xFFF59E0B, light ? 130 : 165));
                strokePaint.setStrokeWidth(0.85f * density);
                canvas.drawLine(x, topY, x + sway, drop - 2.5f * density, strokePaint);

                int starCol = (i % 2 == 0) ? 0xFFF59E0B : 0xFFFB7185;
                glowPaint.setColor(ContrastGuard.withAlpha(starCol, Math.round(52 * tw)));
                canvas.drawCircle(x + sway, drop, 7.2f * density, glowPaint);
                fillPaint.setColor(ContrastGuard.withAlpha(starCol, Math.round(235 * tw)));
                drawMiniStar(canvas, fillPaint, x + sway, drop, (i % 2 == 0 ? 4.8f : 3.8f) * density);
                fillPaint.setColor(ContrastGuard.withAlpha(0xFFFFFBEB, Math.round(210 * tw)));
                canvas.drawCircle(x + sway, drop, 1.3f * density, fillPaint);
            }
        }

        private void drawSakuraBranchHeader(Canvas canvas, int w, int h, float tSec) {
            float y = Math.min(h * 0.32f, 10.5f * density);
            strokePaint.setColor(light ? 0xAA7C3E4A : 0xBBC08497);
            strokePaint.setStrokeWidth(2.0f * density);
            wirePath.reset();
            wirePath.moveTo(0f, y - 2f * density);
            wirePath.cubicTo(w * 0.32f, y + 8.5f * density, w * 0.66f, y - 4.5f * density, w, y + 4.5f * density);
            canvas.drawPath(wirePath, strokePaint);

            for (int i = 0; i < 9; i++) {
                float u = (i + 0.4f) / 9f;
                float x = u * w;
                float by = y + (float) Math.sin(u * Math.PI * 2.0) * 4.5f * density;
                float sway = (float) Math.sin(tSec * 1.8f + i) * 1.1f * density;
                float r = (3.8f + (i % 3) * 0.85f) * density;
                glowPaint.setColor(ContrastGuard.withAlpha(0xFFF472B6, light ? 36 : 55));
                canvas.drawCircle(x + sway, by + 3.2f * density, r * 1.55f, glowPaint);
                drawFivePetalFlower(canvas, fillPaint, x + sway, by + 3.2f * density, r,
                        (i % 2 == 0) ? 0xFFFBCFE8 : 0xFFF9A8D4, 0xFFDB2777);
            }
        }

        private void drawKoreaAutumnHeader(Canvas canvas, int w, int h, float tSec) {
            float y = Math.min(h * 0.30f, 9.5f * density);
            strokePaint.setColor(light ? 0x889A3412 : 0x99F59E0B);
            strokePaint.setStrokeWidth(1.25f * density);
            wirePath.reset();
            wirePath.moveTo(0f, y);
            wirePath.quadTo(w * 0.5f, y + 7f * density, w, y);
            canvas.drawPath(wirePath, strokePaint);

            int[] cols = {0xFFDC2626, 0xFFEA580C, 0xFFF59E0B, 0xFFD97706};
            for (int i = 0; i < 9; i++) {
                float u = (i + 0.5f) / 9f;
                float x = u * w;
                float wy = y + 4f * 3.5f * density * u * (1f - u);
                float sway = (float) Math.sin(tSec * 1.6f + i * 0.8f) * 1.8f * density;
                int c = cols[i % cols.length];
                canvas.save();
                canvas.translate(x + sway, wy + 5.2f * density);
                canvas.rotate((i % 2 == 0 ? -16f : 16f) + sway * 1.6f);
                glowPaint.setColor(ContrastGuard.withAlpha(c, light ? 30 : 48));
                canvas.drawCircle(0f, 0f, 7.2f * density, glowPaint);
                fillPaint.setColor(ContrastGuard.withAlpha(c, light ? 220 : 240));
                drawMiniMapleLeaf(canvas, 5.4f * density);
                canvas.restore();
            }
        }

        private void drawMiniMapleLeaf(Canvas canvas, float r) {
            shapePath.reset();
            shapePath.moveTo(0f, -r * 1.25f);
            shapePath.lineTo(r * 0.34f, -r * 0.45f);
            shapePath.lineTo(r * 1.12f, -r * 0.35f);
            shapePath.lineTo(r * 0.54f, r * 0.20f);
            shapePath.lineTo(r * 0.80f, r * 0.84f);
            shapePath.lineTo(0f, r * 0.46f);
            shapePath.lineTo(-r * 0.80f, r * 0.84f);
            shapePath.lineTo(-r * 0.54f, r * 0.20f);
            shapePath.lineTo(-r * 1.12f, -r * 0.35f);
            shapePath.lineTo(-r * 0.34f, -r * 0.45f);
            shapePath.close();
            canvas.drawPath(shapePath, fillPaint);
        }

        private void drawHalloweenHeader(Canvas canvas, int w, int h, float tSec) {
            float cy = Math.min(h * 0.44f, 13.5f * density);
            float mx = w - 30f * density;
            glowPaint.setColor(0x44A78BFA);
            canvas.drawCircle(mx, cy, 14f * density, glowPaint);
            fillPaint.setColor(0xFFC4B5FD);
            canvas.drawCircle(mx, cy, 7.5f * density, fillPaint);
            // Carve subtle crescent shadow
            fillPaint.setColor(light ? 0xDDEDE9FE : 0xDD1E1B4B);
            canvas.drawCircle(mx + 2.8f * density, cy - 1.5f * density, 6.2f * density, fillPaint);

            for (int i = 0; i < 7; i++) {
                float x = (0.08f + i * 0.13f) * w;
                float dy = (float) Math.sin(tSec * 2.5f + i * 1.2f) * 2.4f * density;
                if (i % 2 == 0) {
                    fillPaint.setColor(light ? 0xD84C1D95 : 0xE6A78BFA);
                    shapePath.reset();
                    float r = 5.0f * density;
                    shapePath.moveTo(x, cy + dy - r * 0.3f);
                    shapePath.quadTo(x + r * 0.65f, cy + dy - r, x + r * 1.35f, cy + dy);
                    shapePath.quadTo(x + r * 0.62f, cy + dy + r * 0.42f, x, cy + dy + r * 0.42f);
                    shapePath.quadTo(x - r * 0.62f, cy + dy + r * 0.42f, x - r * 1.35f, cy + dy);
                    shapePath.quadTo(x - r * 0.65f, cy + dy - r, x, cy + dy - r * 0.3f);
                    shapePath.close();
                    canvas.drawPath(shapePath, fillPaint);
                } else {
                    float pulse = 0.65f + 0.35f * (float) Math.sin(tSec * 2.2f + i);
                    glowPaint.setColor(ContrastGuard.withAlpha(0xFFFB923C, Math.round(62 * pulse)));
                    canvas.drawCircle(x, cy + dy, 6.8f * density, glowPaint);
                    fillPaint.setColor(0xFFEA580C);
                    canvas.drawCircle(x, cy + dy, 3.2f * density, fillPaint);
                    fillPaint.setColor(0xFFFEF08A);
                    canvas.drawCircle(x - 0.8f * density, cy + dy - 0.8f * density, 0.9f * density, fillPaint);
                }
            }
        }

        private void drawFireworksHeader(Canvas canvas, int w, int h, float tSec) {
            float cy = Math.min(h * 0.46f, 14.5f * density);
            int[] cols = {0xFFFDE047, 0xFF38BDF8, 0xFFF472B6, 0xFFA78BFA, 0xFF34D399, 0xFFFB923C};
            for (int i = 0; i < 6; i++) {
                float cx = ((i + 0.5f) / 6f) * w;
                float burst = 0.55f + 0.45f * (float) Math.sin(tSec * 2.4f + i * 1.35f);
                float r = (5.8f + 5.6f * burst) * density;
                int c = cols[i % cols.length];
                glowPaint.setColor(ContrastGuard.withAlpha(c, Math.round(45 * burst)));
                canvas.drawCircle(cx, cy, r * 1.15f, glowPaint);
                strokePaint.setColor(ContrastGuard.withAlpha(c, Math.round(230 * burst)));
                strokePaint.setStrokeWidth(1.35f * density);
                for (int ray = 0; ray < 8; ray++) {
                    double a = Math.toRadians(ray * 45.0 + i * 15.0);
                    float x1 = cx + (float) (Math.cos(a) * r * 0.28f);
                    float y1 = cy + (float) (Math.sin(a) * r * 0.28f);
                    float x2 = cx + (float) (Math.cos(a) * r);
                    float y2 = cy + (float) (Math.sin(a) * r);
                    canvas.drawLine(x1, y1, x2, y2, strokePaint);
                }
                fillPaint.setColor(ContrastGuard.withAlpha(Color.WHITE, Math.round(220 * burst)));
                canvas.drawCircle(cx, cy, 1.5f * density, fillPaint);
            }
        }
    }

    /**
     * Bespoke 96x32dp animated frosted trailing charm vignette injected into Telegram's native
     * Settings entry row for ALL active Atmosphere Packs (including the iconic v1.5.2.1 Christmas
     * 4-charm pill: candy cane, decorated pine tree, ribboned gift box, twinkling crystal snowflake;
     * plus custom 4-charm vignettes for Vietnam Nón Lá, Tết, Mid-Autumn, Sakura, Korea Autumn,
     * Halloween, and New Year Fireworks).
     */
    public static final class SettingsTrailBadgeView extends View {
        private final float density;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pillRect = new RectF();
        private final RectF tmpRect = new RectF();
        private final Path tmpPath = new Path();
        private AtmospherePack pack = AtmospherePacks.NONE;
        private boolean lightTheme = false;
        private boolean attached = false;
        private boolean visibleInWindow = true;

        public SettingsTrailBadgeView(Context context, AtmospherePack pack) {
            this(context, pack, false);
        }

        public SettingsTrailBadgeView(Context context, AtmospherePack pack, boolean lightTheme) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            this.lightTheme = lightTheme;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            attached = true;
            if (pack.isActive() && !AtmosphereEngine.isReducedMotion(getContext())) {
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
            visibleInWindow = (visibility == VISIBLE);
            if (attached && visibleInWindow && pack.isActive() && !AtmosphereEngine.isReducedMotion(getContext())) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility == VISIBLE && attached && visibleInWindow && isShown()
                    && pack.isActive() && !AtmosphereEngine.isReducedMotion(getContext())) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(Math.round(96f * density), Math.round(32f * density));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.isActive()) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float d = density;
            float cy = h * 0.5f;
            boolean animate = attached && visibleInWindow && !AtmosphereEngine.isReducedMotion(getContext());
            float tSec = animate ? (SystemClock.uptimeMillis() * 0.001f) : 0.5f;
            float twinkle = animate ? (0.60f + 0.40f * (0.5f + 0.5f * (float) Math.sin(tSec * 2.5f))) : 0.9f;

            // Frosted pill backdrop matching the active pack's accent
            pillRect.set(0.5f * d, 1f * d, w - 0.5f * d, h - 1f * d);
            float r = (h - 2f * d) * 0.5f;
            int accent = lightTheme ? pack.accentLight : pack.accentDark;
            fillPaint.setColor(ContrastGuard.withAlpha(accent, lightTheme ? 26 : 40));
            canvas.drawRoundRect(pillRect, r, r, fillPaint);
            strokePaint.setStrokeWidth(Math.max(1f, 0.85f * d));
            strokePaint.setColor(ContrastGuard.withAlpha(accent, lightTheme ? 56 : 78));
            canvas.drawRoundRect(pillRect, r, r, strokePaint);

            // 4 symmetrical charm slots across 96dp pill: 16.5, 37.5, 58.5, 79.5 dp
            float x1 = w * 0.172f;
            float x2 = w * 0.391f;
            float x3 = w * 0.609f;
            float x4 = w * 0.828f;

            switch (pack.emblemHatStyle) {
                case SANTA_HAT:
                    // Exact restored flagship Christmas 4-charm vignette (candy cane, tree, gift, crystal flake)
                    drawCandyCane(canvas, x1, cy - 0.3f * d, d);
                    drawMiniTree(canvas, x2, cy + 0.4f * d, d);
                    drawMiniGift(canvas, x3, cy + 0.4f * d, d);
                    drawTwinklingCrystalFlake(canvas, x4, cy, d, tSec, twinkle, animate);
                    break;

                case NON_LA:
                    // Bamboo sprig | Nón Lá | Layered Lotus | Twinkling Vietnam Gold Star
                    drawMiniBambooSprig(canvas, x1, cy, d);
                    drawEmblemAccessory(canvas, AtmospherePack.EmblemHatStyle.NON_LA, x2, cy + 3.2f * d, 1.18f * d);
                    drawFivePetalFlower(canvas, fillPaint, x3, cy, 5.2f * d, 0xFFFB7185, 0xFFFDE047);
                    drawTwinklingStarCharm(canvas, x4, cy, d, 0xFFF59E0B, twinkle);
                    break;

                case LANTERN_CROWN:
                    // Hội An Lantern | Golden Hoa Mai | Red Lì Xì Envelope | Twinkling Gold Star
                    drawMiniLanternCharm(canvas, x1, cy, d);
                    drawFivePetalFlower(canvas, fillPaint, x2, cy, 5.4f * d, 0xFFFACC15, 0xFFD62828);
                    drawMiniRedEnvelope(canvas, x3, cy, d);
                    drawTwinklingStarCharm(canvas, x4, cy, d, 0xFFFBBF24, twinkle);
                    break;

                case MOON_HALO:
                    // Full Moon | Star Lantern | Mini Lantern | Twinkling Spark
                    fillPaint.setColor(0xFFFDE047);
                    canvas.drawCircle(x1, cy, 5.6f * d, fillPaint);
                    fillPaint.setColor(0xFFF59E0B);
                    drawMiniStar(canvas, fillPaint, x2, cy, 5.6f * d);
                    drawMiniLanternCharm(canvas, x3, cy, d);
                    drawTwinklingStarCharm(canvas, x4, cy, d, 0xFFFB7185, twinkle);
                    break;

                case SAKURA_CROWN:
                    // Large Sakura | Sakura Crown | Spring Leaf | Twinkling Pink Blossom
                    drawFivePetalFlower(canvas, fillPaint, x1, cy, 5.4f * d, 0xFFF9A8D4, 0xFFDB2777);
                    drawEmblemAccessory(canvas, AtmospherePack.EmblemHatStyle.SAKURA_CROWN, x2, cy + 2.5f * d, 1.15f * d);
                    fillPaint.setColor(0xFF34D399);
                    drawMiniLeafCharm(canvas, x3, cy, d);
                    drawTwinklingStarCharm(canvas, x4, cy, d, 0xFFF472B6, twinkle);
                    break;

                case MAPLE_CROWN:
                    drawEmblemAccessory(canvas, AtmospherePack.EmblemHatStyle.MAPLE_CROWN, x1, cy + 3.0f * d, 1.18f * d);
                    fillPaint.setColor(0xFFF59E0B);
                    drawMiniLeafCharm(canvas, x2, cy, d);
                    drawEmblemAccessory(canvas, AtmospherePack.EmblemHatStyle.MAPLE_CROWN, x3, cy + 3.0f * d, 1.05f * d);
                    drawTwinklingStarCharm(canvas, x4, cy, d, 0xFFEA580C, twinkle);
                    break;

                case WITCH_HAT:
                    drawEmblemAccessory(canvas, AtmospherePack.EmblemHatStyle.WITCH_HAT, x1, cy + 3.2f * d, 1.15f * d);
                    fillPaint.setColor(0xFFEA580C);
                    canvas.drawCircle(x2, cy + 0.6f * d, 5.0f * d, fillPaint);
                    fillPaint.setColor(0xFF15803D);
                    canvas.drawRect(x2 - 1.0f * d, cy - 5.6f * d, x2 + 1.0f * d, cy - 3.6f * d, fillPaint);
                    fillPaint.setColor(0xFFC4B5FD);
                    canvas.drawCircle(x3, cy, 4.6f * d, fillPaint);
                    drawTwinklingStarCharm(canvas, x4, cy, d, 0xFFA78BFA, twinkle);
                    break;

                case PARTY_HAT:
                default:
                    drawEmblemAccessory(canvas, pack.emblemHatStyle, x1, cy + 3.2f * d, 1.15f * d);
                    drawTwinklingStarCharm(canvas, x2, cy, d, 0xFF38BDF8, twinkle);
                    drawTwinklingStarCharm(canvas, x3, cy, d, 0xFFF472B6, 1.3f - twinkle * 0.4f);
                    drawTwinklingStarCharm(canvas, x4, cy, d, 0xFFFDE047, twinkle);
                    break;
            }

            if (animate && isShown()) {
                postInvalidateOnAnimation();
            }
        }

        private void drawTwinklingCrystalFlake(Canvas canvas, float cx, float cy, float d, float tSec, float twinkle, boolean animate) {
            strokePaint.setStrokeWidth(Math.max(1f, 1.15f * d));
            strokePaint.setColor(lightTheme ? Color.rgb(37, 132, 232) : Color.rgb(147, 215, 255));
            strokePaint.setAlpha(Math.round(255 * twinkle));
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(animate ? ((tSec * 14f) % 60f) : 0f);
            ParticleOverlayView.drawCrystalSnowflake(canvas, 0f, 0f, 5.6f * d, strokePaint);
            canvas.restore();
            strokePaint.setAlpha(255);
        }

        private void drawTwinklingStarCharm(Canvas canvas, float cx, float cy, float d, int color, float twinkle) {
            fillPaint.setColor(ContrastGuard.withAlpha(color, Math.round(255 * Math.min(1f, Math.max(0.45f, twinkle)))));
            drawMiniStar(canvas, fillPaint, cx, cy, 5.0f * d);
        }

        private void drawMiniBambooSprig(Canvas c, float cx, float cy, float d) {
            strokePaint.setStrokeWidth(1.5f * d);
            strokePaint.setColor(0xFF16A34A);
            c.drawLine(cx - 2.0f * d, cy + 6.0f * d, cx + 1.5f * d, cy - 6.0f * d, strokePaint);
            fillPaint.setColor(0xFF22C55E);
            c.save();
            c.translate(cx, cy - 1.5f * d);
            c.rotate(-28f);
            tmpRect.set(0f, -1.6f * d, 6.2f * d, 1.6f * d);
            c.drawOval(tmpRect, fillPaint);
            c.restore();
            c.save();
            c.translate(cx - 0.5f * d, cy + 1.5f * d);
            c.rotate(152f);
            tmpRect.set(0f, -1.5f * d, 5.6f * d, 1.5f * d);
            c.drawOval(tmpRect, fillPaint);
            c.restore();
        }

        private void drawMiniLanternCharm(Canvas c, float cx, float cy, float d) {
            fillPaint.setColor(0xFFD62828);
            tmpRect.set(cx - 4.4f * d, cy - 4.6f * d, cx + 4.4f * d, cy + 4.2f * d);
            c.drawOval(tmpRect, fillPaint);
            fillPaint.setColor(0xFFFBBF24);
            c.drawRect(cx - 2.0f * d, cy - 5.6f * d, cx + 2.0f * d, cy - 4.2f * d, fillPaint);
            c.drawRect(cx - 2.0f * d, cy + 3.8f * d, cx + 2.0f * d, cy + 5.1f * d, fillPaint);
            strokePaint.setStrokeWidth(0.95f * d);
            strokePaint.setColor(0xFFFDE047);
            c.drawLine(cx, cy + 5.1f * d, cx, cy + 7.2f * d, strokePaint);
        }

        private void drawMiniRedEnvelope(Canvas c, float cx, float cy, float d) {
            fillPaint.setColor(0xFFDC2626);
            tmpRect.set(cx - 4.4f * d, cy - 5.6f * d, cx + 4.4f * d, cy + 5.6f * d);
            c.drawRoundRect(tmpRect, 1.3f * d, 1.3f * d, fillPaint);
            strokePaint.setStrokeWidth(0.95f * d);
            strokePaint.setColor(0xFFFBBF24);
            c.drawLine(cx - 4.0f * d, cy - 2.0f * d, cx, cy + 0.6f * d, strokePaint);
            c.drawLine(cx + 4.0f * d, cy - 2.0f * d, cx, cy + 0.6f * d, strokePaint);
            fillPaint.setColor(0xFFFDE047);
            c.drawCircle(cx, cy + 0.4f * d, 1.5f * d, fillPaint);
        }

        private void drawMiniLeafCharm(Canvas c, float cx, float cy, float d) {
            c.save();
            c.translate(cx, cy);
            c.rotate(-32f);
            tmpRect.set(-4.6f * d, -2.4f * d, 4.6f * d, 2.4f * d);
            c.drawOval(tmpRect, fillPaint);
            c.restore();
        }

        private void drawCandyCane(Canvas c, float cx, float cy, float d) {
            c.save();
            c.translate(cx, cy);
            c.rotate(-14f);
            tmpPath.reset();
            tmpPath.moveTo(-1.2f * d, 6.8f * d);
            tmpPath.lineTo(-1.2f * d, -2.6f * d);
            tmpPath.cubicTo(-1.2f * d, -6.4f * d, 4.2f * d, -6.4f * d, 4.2f * d, -2.6f * d);

            strokePaint.setStrokeWidth(4.0f * d);
            strokePaint.setColor(lightTheme ? Color.argb(40, 15, 23, 42) : Color.argb(65, 0, 0, 0));
            c.drawPath(tmpPath, strokePaint);

            strokePaint.setStrokeWidth(3.0f * d);
            strokePaint.setColor(Color.WHITE);
            c.drawPath(tmpPath, strokePaint);

            strokePaint.setStrokeWidth(1.55f * d);
            strokePaint.setColor(Color.rgb(230, 52, 58));
            c.drawLine(-2.2f * d, 5.2f * d, -0.2f * d, 3.8f * d, strokePaint);
            c.drawLine(-2.2f * d, 2.0f * d, -0.2f * d, 0.6f * d, strokePaint);
            c.drawLine(-2.2f * d, -1.2f * d, -0.2f * d, -2.6f * d, strokePaint);
            c.drawLine(0.3f * d, -5.5f * d, 2.2f * d, -4.4f * d, strokePaint);
            c.drawLine(3.3f * d, -3.4f * d, 4.9f * d, -2.2f * d, strokePaint);
            c.restore();
        }

        private void drawMiniTree(Canvas c, float cx, float cy, float d) {
            c.save();
            c.translate(cx, cy);
            fillPaint.setColor(Color.rgb(148, 92, 50));
            tmpRect.set(-1.3f * d, 4.4f * d, 1.3f * d, 7.2f * d);
            c.drawRoundRect(tmpRect, 0.5f * d, 0.5f * d, fillPaint);

            tmpPath.reset();
            tmpPath.moveTo(0f, -1.5f * d);
            tmpPath.lineTo(-6.2f * d, 5.1f * d);
            tmpPath.lineTo(6.2f * d, 5.1f * d);
            tmpPath.close();
            fillPaint.setColor(Color.rgb(22, 134, 78));
            c.drawPath(tmpPath, fillPaint);

            tmpPath.reset();
            tmpPath.moveTo(0f, -4.6f * d);
            tmpPath.lineTo(-4.8f * d, 1.4f * d);
            tmpPath.lineTo(4.8f * d, 1.4f * d);
            tmpPath.close();
            fillPaint.setColor(Color.rgb(30, 166, 98));
            c.drawPath(tmpPath, fillPaint);

            tmpPath.reset();
            tmpPath.moveTo(0f, -7.2f * d);
            tmpPath.lineTo(-3.3f * d, -2.0f * d);
            tmpPath.lineTo(3.3f * d, -2.0f * d);
            tmpPath.close();
            fillPaint.setColor(Color.rgb(46, 196, 118));
            c.drawPath(tmpPath, fillPaint);

            fillPaint.setColor(Color.rgb(255, 212, 71));
            c.drawCircle(0f, -7.3f * d, 1.5f * d, fillPaint);
            fillPaint.setColor(Color.rgb(255, 77, 109));
            c.drawCircle(-2.2f * d, 3.0f * d, 1.05f * d, fillPaint);
            fillPaint.setColor(Color.rgb(255, 214, 79));
            c.drawCircle(2.0f * d, 2.3f * d, 1.0f * d, fillPaint);
            fillPaint.setColor(Color.rgb(96, 184, 255));
            c.drawCircle(-0.7f * d, -0.5f * d, 0.95f * d, fillPaint);
            c.restore();
        }

        private void drawMiniGift(Canvas c, float cx, float cy, float d) {
            c.save();
            c.translate(cx, cy);
            fillPaint.setColor(Color.rgb(228, 56, 68));
            tmpRect.set(-4.8f * d, -2.5f * d, 4.8f * d, 5.6f * d);
            c.drawRoundRect(tmpRect, 1.4f * d, 1.4f * d, fillPaint);

            fillPaint.setColor(Color.rgb(245, 78, 92));
            tmpRect.set(-5.4f * d, -4.4f * d, 5.4f * d, -1.6f * d);
            c.drawRoundRect(tmpRect, 1.1f * d, 1.1f * d, fillPaint);

            fillPaint.setColor(Color.rgb(255, 210, 72));
            c.drawRect(-1.05f * d, -4.4f * d, 1.05f * d, 5.6f * d, fillPaint);
            c.drawRect(-4.8f * d, 0.7f * d, 4.8f * d, 2.5f * d, fillPaint);

            strokePaint.setStrokeWidth(1.25f * d);
            strokePaint.setColor(Color.rgb(255, 210, 72));
            tmpRect.set(-3.4f * d, -7.2f * d, 0f, -4.2f * d);
            c.drawOval(tmpRect, strokePaint);
            tmpRect.set(0f, -7.2f * d, 3.4f * d, -4.2f * d);
            c.drawOval(tmpRect, strokePaint);
            c.restore();
        }
    }

    /**
     * Lightweight non-interactive overlay that perches the active {@link AtmospherePack}'s
     * cultural/holiday hat or crown (Vietnamese Nón Lá, Santa Hat, Tết Lantern, Mid-Autumn Moon,
     * Sakura Crown, Maple Crown, Witch Hat, Party Hat) directly onto Telegram's live chat-list
     * title view (supporting BOTH Telegram's Stories-enabled {@code DialogStoriesCell} title and
     * standard {@code ActionBar.titleTextView}), adapting cleanly to light/dark themes, search/action
     * transitions, and RTL layouts.
     */
    public static final class TitleHatOverlayView extends View {
        private final float density;
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] myLoc = new int[2];
        private final int[] anchorLoc = new int[2];

        private AtmospherePack pack = AtmospherePacks.NONE;
        private java.lang.ref.WeakReference<View> titleAnchorRef;
        private Supplier<View> anchorResolver;
        private boolean lightTheme = true;

        private int lastLeft = Integer.MIN_VALUE;
        private int lastTop = Integer.MIN_VALUE;
        private int lastW = -1;
        private int lastH = -1;
        private float lastAlpha = -1f;
        private boolean preDrawRegistered = false;

        private final ViewTreeObserver.OnPreDrawListener preDrawTracker = () -> {
            if (getVisibility() != VISIBLE || pack == null || !pack.isActive()) return true;
            View anchor = resolveLiveAnchor();
            if (anchor == null || anchor.getVisibility() != VISIBLE || anchor.getWidth() <= 0 || anchor.getHeight() <= 0) {
                if (lastW != 0) {
                    lastW = 0;
                    invalidate();
                }
                return true;
            }
            anchor.getLocationInWindow(anchorLoc);
            float effAlpha = computeEffectiveAlpha(anchor);
            if (anchorLoc[0] != lastLeft || anchorLoc[1] != lastTop
                    || anchor.getWidth() != lastW || anchor.getHeight() != lastH
                    || Math.abs(effAlpha - lastAlpha) > 0.04f) {
                lastLeft = anchorLoc[0];
                lastTop = anchorLoc[1];
                lastW = anchor.getWidth();
                lastH = anchor.getHeight();
                lastAlpha = effAlpha;
                invalidate();
            }
            return true;
        };

        public TitleHatOverlayView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            shadowPaint.setStyle(Paint.Style.FILL);
        }

        public void configure(AtmospherePack pack, View titleAnchor, boolean lightTheme) {
            this.anchorResolver = null;
            this.titleAnchorRef = titleAnchor != null ? new java.lang.ref.WeakReference<>(titleAnchor) : null;
            applyCommonConfig(pack, lightTheme);
        }

        public void configureWithResolver(AtmospherePack pack, Supplier<View> resolver, boolean lightTheme) {
            this.anchorResolver = resolver;
            this.titleAnchorRef = null;
            applyCommonConfig(pack, lightTheme);
        }

        private void applyCommonConfig(AtmospherePack pack, boolean lightTheme) {
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            this.lightTheme = lightTheme;
            this.lastLeft = Integer.MIN_VALUE;
            boolean visible = this.pack.isActive()
                    && this.pack.emblemHatStyle != AtmospherePack.EmblemHatStyle.NONE;
            setVisibility(visible ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!preDrawRegistered) {
                ViewTreeObserver vto = getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.addOnPreDrawListener(preDrawTracker);
                    preDrawRegistered = true;
                }
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (preDrawRegistered) {
                ViewTreeObserver vto = getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(preDrawTracker);
                }
                preDrawRegistered = false;
            }
            super.onDetachedFromWindow();
        }

        private View resolveLiveAnchor() {
            if (anchorResolver != null) {
                try {
                    View v = anchorResolver.get();
                    if (v != null) return v;
                } catch (Throwable ignored) {}
            }
            return titleAnchorRef != null ? titleAnchorRef.get() : null;
        }

        private float computeEffectiveAlpha(View anchor) {
            float a = anchor.getAlpha();
            ViewParent p = anchor.getParent();
            int steps = 0;
            while (p instanceof View && p != getParent() && steps < 6) {
                View pv = (View) p;
                if (pv.getVisibility() != VISIBLE) return 0f;
                a *= pv.getAlpha();
                p = pv.getParent();
                steps++;
            }
            return a;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.isActive()
                    || pack.emblemHatStyle == AtmospherePack.EmblemHatStyle.NONE) {
                return;
            }
            View anchor = resolveLiveAnchor();
            if (anchor == null || anchor.getVisibility() != VISIBLE
                    || anchor.getWidth() <= 0 || anchor.getHeight() <= 0) {
                return;
            }
            float effAlpha = computeEffectiveAlpha(anchor);
            if (effAlpha < 0.15f) return;

            getLocationInWindow(myLoc);
            anchor.getLocationInWindow(anchorLoc);

            float relLeft = anchorLoc[0] - myLoc[0];
            float relTop = anchorLoc[1] - myLoc[1];
            if (relLeft < -32f * density || relLeft > getWidth()) return;

            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float padStart = rtl ? anchor.getPaddingRight() : anchor.getPaddingLeft();
            float titleMidY = relTop + anchor.getHeight() * 0.5f;

            // Perch neatly atop the leading capital letter ("T" of "Telegram") without covering its crossbar
            float hatCx = rtl
                    ? (relLeft + anchor.getWidth() - padStart - 7.5f * density)
                    : (relLeft + padStart + 7.5f * density);
            float brimY = titleMidY - 10.6f * density;
            float scale = 1.10f * density;

            int savedLayer = -1;
            if (effAlpha < 0.98f) {
                savedLayer = canvas.saveLayerAlpha(
                        hatCx - 16f * density, brimY - 16f * density,
                        hatCx + 16f * density, brimY + 12f * density,
                        Math.round(effAlpha * 255f));
            }

            shadowPaint.setColor(lightTheme ? 0x16000000 : 0x24FFFFFF);
            canvas.drawCircle(hatCx, brimY - 1.5f * density, 7.2f * density, shadowPaint);
            drawEmblemAccessory(canvas, pack.emblemHatStyle, hatCx, brimY, scale);

            if (savedLayer >= 0) {
                canvas.restoreToCount(savedLayer);
            }
        }
    }
}
