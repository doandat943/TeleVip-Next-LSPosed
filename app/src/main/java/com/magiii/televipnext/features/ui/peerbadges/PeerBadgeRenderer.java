package com.magiii.televipnext.features.ui.peerbadges;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.TextView;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Glyph;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.ResolvedBadge;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiDesign;
/**
 * Vector badge rendering, profile pill strip view, wrapped row layout, and pure-Java geometry/alpha
 * helpers for {@link PeerBadges}.
 */
public final class PeerBadgeRenderer {

    private static final int RING_LIGHT = 0xFFFFFFFF;
    private static final int RING_DARK = 0xFF1D2733;
    private static final int PILL_BORDER_COLOR = 0x44FFFFFF;

    private static final float PROFILE_STRIP_PILL_HEIGHT_DP = 20f;
    private static final float PROFILE_STRIP_ROW_GAP_DP = 5f;
    private static final float PROFILE_STRIP_VERT_PAD_DP = 2f;
    private static final float PROFILE_STRIP_TOP_GAP_DP = 5f;
    private static final float PROFILE_STRIP_SIDE_INSET_DP = 16f;
    private static final float PROFILE_STRIP_PILL_GAP_DP = 6f;
    private static final float PROFILE_STRIP_PAD_LEFT_DP = 7f;
    private static final float PROFILE_STRIP_PAD_RIGHT_DP = 8f;
    private static final float PROFILE_STRIP_ICON_DP = 10.5f;
    private static final float PROFILE_STRIP_ICON_GAP_DP = 4f;
    private static final float PROFILE_STRIP_TEXT_DP = 11.5f;
    private static final float PROFILE_STRIP_COLLAPSE_END_DP = 48f;
    private static final float PROFILE_STRIP_COLLAPSE_SPAN_DP = 36f;
    private static final float PROFILE_STRIP_EXPAND_START_DP = 180f;
    private static final float PROFILE_STRIP_EXPAND_SPAN_DP = 45f;

    private static final float AVATAR_MIN_DP = 34f;
    private static final float AVATAR_MAX_DP = 72f;
    private static final float AVATAR_MAX_ASPECT_DIFF_DP = 4f;
    private static final float BADGE_DIAMETER_DP = 16.5f;
    private static final float BADGE_COMPACT_DIAMETER_DP = 15f;
    private static final float BADGE_COMPACT_THRESHOLD_DP = 44f;
    private static final float BADGE_RING_STROKE_DP = 1.5f;
    private static final float MIN_VISIBLE_ALPHA = 0.02f;
    private static final long THEME_CACHE_TTL_MS = 250L;
    private static final int MAX_CORNER_BADGE_BITMAPS = 64;

    private static volatile long lastThemeCheckMs = 0L;
    private static volatile boolean cachedIsLightTheme = true;

    static final class CornerBadgeKey {
        final int glyphOrd;
        final int fillColor;
        final int ringColor;
        final int diameterPx;
        final int strokeQ4;

        CornerBadgeKey(int glyphOrd, int fillColor, int ringColor, int diameterPx, int strokeQ4) {
            this.glyphOrd = glyphOrd;
            this.fillColor = fillColor;
            this.ringColor = ringColor;
            this.diameterPx = diameterPx;
            this.strokeQ4 = strokeQ4;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CornerBadgeKey)) return false;
            CornerBadgeKey other = (CornerBadgeKey) o;
            return glyphOrd == other.glyphOrd
                    && fillColor == other.fillColor
                    && ringColor == other.ringColor
                    && diameterPx == other.diameterPx
                    && strokeQ4 == other.strokeQ4;
        }

        @Override
        public int hashCode() {
            int h = glyphOrd;
            h = 31 * h + fillColor;
            h = 31 * h + ringColor;
            h = 31 * h + diameterPx;
            h = 31 * h + strokeQ4;
            return h;
        }
    }

    private static final Map<CornerBadgeKey, Bitmap> CORNER_BADGE_BITMAP_CACHE =
            Collections.synchronizedMap(new LinkedHashMap<CornerBadgeKey, Bitmap>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<CornerBadgeKey, Bitmap> eldest) {
                    return size() > MAX_CORNER_BADGE_BITMAPS;
                }
            });

    static CornerBadgeKey buildCornerBadgeKey(
            Glyph glyph, int fillColor, boolean lightTheme, float diameterPx, float ringStrokePx) {
        int glyphOrd = glyph != null ? glyph.ordinal() : -1;
        int ringColor = lightTheme ? RING_LIGHT : RING_DARK;
        int diamInt = Math.max(1, Math.round(diameterPx));
        int strokeQ4 = Math.max(1, Math.round(ringStrokePx * 16f));
        return new CornerBadgeKey(glyphOrd, fillColor, ringColor, diamInt, strokeQ4);
    }

    private static final class BadgePaints {
        static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint RING = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint ICON_STROKE = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint ICON_FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint PILL_MEASURE = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint BITMAP_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        static final Path PATH = new Path();
        static final RectF TMP_RECT = new RectF();

        static {
            FILL.setStyle(Paint.Style.FILL);
            RING.setStyle(Paint.Style.STROKE);
            ICON_STROKE.setStyle(Paint.Style.STROKE);
            ICON_STROKE.setStrokeCap(Paint.Cap.ROUND);
            ICON_STROKE.setStrokeJoin(Paint.Join.ROUND);
            ICON_FILL.setStyle(Paint.Style.FILL);
            PILL_MEASURE.setTypeface(AndroidHelpers.mediumTypeface());
        }
    }

    private PeerBadgeRenderer() {}

    // -------------------------------------------------------------------------
    // Vector Badge & Pill Rendering (shared with PeerBadgesSheet previews)
    // -------------------------------------------------------------------------

    static void drawCornerBadge(
            Canvas canvas, ResolvedBadge badge,
            float avatarX, float avatarY, float avatarW,
            float boundsW, float boundsH, float density,
            boolean avatarOnRight, float alpha) {
        if (!isAlphaVisible(alpha) || badge == null) return;
        float avatarWidthDp = density > 0f ? (avatarW / density) : 50f;
        float diameter = computeBadgeDiameterDp(avatarWidthDp) * density;
        float radius = diameter * 0.5f;
        float cx = computeBadgeCenterX(avatarX, avatarW, radius, boundsW, avatarOnRight);
        float cy = computeBadgeCenterY(avatarY, radius, boundsH);

        int alphaInt = toPaintAlpha(alpha);
        float ringStroke = BADGE_RING_STROKE_DP * density;
        boolean lightTheme = resolveIsLightTheme();
        int ringColor = lightTheme ? RING_LIGHT : RING_DARK;
        CornerBadgeKey key = buildCornerBadgeKey(badge.glyph, badge.color, lightTheme, diameter, ringStroke);
        Bitmap bmp = getOrCreateCornerBadgeBitmap(key, badge, diameter, ringStroke, density, ringColor);
        if (bmp != null && !bmp.isRecycled()) {
            BadgePaints.BITMAP_PAINT.setAlpha(alphaInt);
            canvas.drawBitmap(bmp, cx - bmp.getWidth() * 0.5f, cy - bmp.getHeight() * 0.5f, BadgePaints.BITMAP_PAINT);
            return;
        }
        BadgePaints.FILL.setColor(badge.color);
        BadgePaints.FILL.setAlpha(alphaInt);
        BadgePaints.RING.setStrokeWidth(ringStroke);
        BadgePaints.RING.setColor(ringColor);
        BadgePaints.RING.setAlpha(alphaInt);

        canvas.drawCircle(cx, cy, radius, BadgePaints.FILL);
        canvas.drawCircle(cx, cy, radius - ringStroke * 0.5f, BadgePaints.RING);
        drawBadgeGlyph(canvas, badge.glyph, cx, cy, radius * 0.52f, 1.35f * density, Color.WHITE, alphaInt);
    }

    private static Bitmap getOrCreateCornerBadgeBitmap(
            CornerBadgeKey key,
            ResolvedBadge badge,
            float diameter,
            float ringStroke,
            float density,
            int ringColor) {
        if (key.diameterPx <= 0 || key.diameterPx > 192) return null;
        Bitmap cached = CORNER_BADGE_BITMAP_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        try {
            int size = key.diameterPx + 2;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            float center = size * 0.5f;
            float r = diameter * 0.5f;
            BadgePaints.FILL.setColor(badge.color);
            BadgePaints.FILL.setAlpha(255);
            BadgePaints.RING.setStrokeWidth(ringStroke);
            BadgePaints.RING.setColor(ringColor);
            BadgePaints.RING.setAlpha(255);
            c.drawCircle(center, center, r, BadgePaints.FILL);
            c.drawCircle(center, center, r - ringStroke * 0.5f, BadgePaints.RING);
            drawBadgeGlyph(c, badge.glyph, center, center, r * 0.52f, 1.35f * density, Color.WHITE, 255);
            CORNER_BADGE_BITMAP_CACHE.put(key, bmp);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Draws a crisp anti-aliased vector glyph centered at {@code (cx, cy)} with half-extent {@code r}.
     * Shared by avatar corner badges, profile pills, and {@code PeerBadgesSheet} previews.
     */
    public static void drawBadgeGlyph(
            Canvas canvas, Glyph glyph, float cx, float cy,
            float r, float strokeWidth, int color, int alphaInt) {
        if (canvas == null || glyph == null) return;
        Paint stroke = BadgePaints.ICON_STROKE;
        Paint fill = BadgePaints.ICON_FILL;
        Path path = BadgePaints.PATH;
        RectF rect = BadgePaints.TMP_RECT;

        stroke.setColor(color);
        stroke.setAlpha(alphaInt);
        stroke.setStrokeWidth(strokeWidth);
        fill.setColor(color);
        fill.setAlpha(alphaInt);
        path.reset();

        switch (glyph) {
            case MUTUAL_ARROWS: {
                float rowOff = r * 0.48f;
                float tip = r * 0.52f;
                float left = cx - r;
                float right = cx + r;
                float topY = cy - rowOff;
                float botY = cy + rowOff;
                path.moveTo(left, topY);
                path.lineTo(right, topY);
                path.moveTo(right - tip, topY - tip);
                path.lineTo(right, topY);
                path.lineTo(right - tip, topY + tip);
                path.moveTo(right, botY);
                path.lineTo(left, botY);
                path.moveTo(left + tip, botY - tip);
                path.lineTo(left, botY);
                path.lineTo(left + tip, botY + tip);
                canvas.drawPath(path, stroke);
                break;
            }
            case HEART: {
                path.moveTo(cx, cy - r * 0.36f);
                path.cubicTo(cx - r * 0.12f, cy - r * 0.98f, cx - r * 1.02f, cy - r * 0.94f, cx - r * 1.02f, cy - r * 0.24f);
                path.cubicTo(cx - r * 1.02f, cy + r * 0.34f, cx - r * 0.42f, cy + r * 0.64f, cx, cy + r * 0.94f);
                path.cubicTo(cx + r * 0.42f, cy + r * 0.64f, cx + r * 1.02f, cy + r * 0.34f, cx + r * 1.02f, cy - r * 0.24f);
                path.cubicTo(cx + r * 1.02f, cy - r * 0.94f, cx + r * 0.12f, cy - r * 0.98f, cx, cy - r * 0.36f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case STAR: {
                float outer = r * 1.05f;
                float inner = r * 0.46f;
                for (int i = 0; i < 10; i++) {
                    double angle = Math.toRadians(-90.0 + i * 36.0);
                    float rad = (i % 2 == 0) ? outer : inner;
                    float px = cx + (float) (Math.cos(angle) * rad);
                    float py = cy + (float) (Math.sin(angle) * rad);
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case LOCK: {
                float bodyW = r * 1.48f;
                float bodyH = r * 1.06f;
                float bodyTop = cy - r * 0.08f;
                rect.set(cx - bodyW * 0.5f, bodyTop, cx + bodyW * 0.5f, bodyTop + bodyH);
                canvas.drawRoundRect(rect, r * 0.28f, r * 0.28f, fill);

                float shackleR = r * 0.44f;
                rect.set(cx - shackleR, bodyTop - shackleR * 1.55f, cx + shackleR, bodyTop + shackleR * 0.45f);
                stroke.setStrokeWidth(Math.max(strokeWidth * 0.95f, r * 0.28f));
                path.addArc(rect, 180f, 180f);
                canvas.drawPath(path, stroke);
                break;
            }
            case BLOCK: {
                float cr = r * 0.86f;
                canvas.drawCircle(cx, cy, cr, stroke);
                float d = cr * 0.68f;
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, stroke);
                break;
            }
            case EYE: {
                path.moveTo(cx - r, cy);
                path.quadTo(cx, cy - r * 1.05f, cx + r, cy);
                path.quadTo(cx, cy + r * 1.05f, cx - r, cy);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(cx, cy, r * 0.34f, fill);
                break;
            }
            case EYE_OFF: {
                path.moveTo(cx - r * 0.95f, cy);
                path.quadTo(cx, cy - r * 0.95f, cx + r * 0.95f, cy);
                path.quadTo(cx, cy + r * 0.95f, cx - r * 0.95f, cy);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(cx, cy, r * 0.26f, fill);
                canvas.drawLine(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f, stroke);
                break;
            }
            case CROWN: {
                float baseY = cy + r * 0.68f;
                float topY = cy - r * 0.68f;
                float midY = cy + r * 0.05f;
                path.moveTo(cx - r * 0.92f, baseY);
                path.lineTo(cx - r * 0.98f, topY + r * 0.25f);
                path.lineTo(cx - r * 0.42f, midY);
                path.lineTo(cx, topY);
                path.lineTo(cx + r * 0.42f, midY);
                path.lineTo(cx + r * 0.98f, topY + r * 0.25f);
                path.lineTo(cx + r * 0.92f, baseY);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case SHIELD: {
                path.moveTo(cx, cy - r * 0.95f);
                path.lineTo(cx + r * 0.82f, cy - r * 0.56f);
                path.lineTo(cx + r * 0.72f, cy + r * 0.16f);
                path.quadTo(cx + r * 0.55f, cy + r * 0.72f, cx, cy + r * 0.98f);
                path.quadTo(cx - r * 0.55f, cy + r * 0.72f, cx - r * 0.72f, cy + r * 0.16f);
                path.lineTo(cx - r * 0.82f, cy - r * 0.56f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case CHECK_SHIELD: {
                stroke.setStrokeWidth(strokeWidth * 1.15f);
                path.moveTo(cx - r * 0.76f, cy + r * 0.04f);
                path.lineTo(cx - r * 0.18f, cy + r * 0.62f);
                path.lineTo(cx + r * 0.82f, cy - r * 0.56f);
                canvas.drawPath(path, stroke);
                break;
            }
            case CLOCK: {
                float cr = r * 0.88f;
                canvas.drawCircle(cx, cy, cr, stroke);
                path.moveTo(cx, cy - cr * 0.55f);
                path.lineTo(cx, cy);
                path.lineTo(cx + cr * 0.48f, cy + cr * 0.22f);
                canvas.drawPath(path, stroke);
                break;
            }
            case ALERT: {
                stroke.setStrokeWidth(Math.max(strokeWidth * 1.2f, r * 0.36f));
                canvas.drawLine(cx, cy - r * 0.76f, cx, cy + r * 0.16f, stroke);
                canvas.drawCircle(cx, cy + r * 0.68f, Math.max(strokeWidth * 0.65f, r * 0.22f), fill);
                break;
            }
            case DOOR: {
                float x0 = cx - r * 0.20f;
                float x1 = cx + r * 0.82f;
                float y0 = cy - r * 0.82f;
                float y1 = cy + r * 0.82f;
                path.moveTo(x0, y0);
                path.lineTo(x1, y0);
                path.lineTo(x1, y1);
                path.lineTo(x0, y1);
                path.moveTo(cx - r * 0.90f, cy);
                path.lineTo(cx + r * 0.36f, cy);
                path.moveTo(cx - r * 0.05f, cy - r * 0.42f);
                path.lineTo(cx + r * 0.38f, cy);
                path.lineTo(cx - r * 0.05f, cy + r * 0.42f);
                canvas.drawPath(path, stroke);
                break;
            }
            case MIC_OFF: {
                float mw = r * 0.56f;
                float mh = r * 1.05f;
                rect.set(cx - mw * 0.5f, cy - mh * 0.65f, cx + mw * 0.5f, cy + mh * 0.35f);
                canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, fill);
                canvas.drawLine(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f, stroke);
                break;
            }
            case BOT: {
                stroke.setStrokeWidth(strokeWidth * 0.88f);
                canvas.drawLine(cx, cy - r * 0.90f, cx, cy - r * 0.48f, stroke);
                float dotR = Math.max(strokeWidth * 0.46f, r * 0.16f);
                canvas.drawCircle(cx, cy - r * 0.92f, dotR, fill);
                rect.set(cx - r * 0.84f, cy - r * 0.48f, cx + r * 0.84f, cy + r * 0.78f);
                canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, stroke);
                float eyeY = cy + r * 0.14f;
                canvas.drawCircle(cx - r * 0.33f, eyeY, dotR, fill);
                canvas.drawCircle(cx + r * 0.33f, eyeY, dotR, fill);
                break;
            }
            case BRIEFCASE: {
                rect.set(cx - r * 0.88f, cy - r * 0.34f, cx + r * 0.88f, cy + r * 0.76f);
                canvas.drawRoundRect(rect, r * 0.24f, r * 0.24f, fill);
                stroke.setStrokeWidth(Math.max(strokeWidth * 0.88f, r * 0.22f));
                rect.set(cx - r * 0.38f, cy - r * 0.76f, cx + r * 0.38f, cy - r * 0.10f);
                path.addArc(rect, 180f, 180f);
                canvas.drawPath(path, stroke);
                break;
            }
            case LOCATION_PIN: {
                float pinCy = cy - r * 0.22f;
                float pinR = r * 0.62f;
                stroke.setStrokeWidth(strokeWidth * 0.90f);
                rect.set(cx - pinR, pinCy - pinR, cx + pinR, pinCy + pinR);
                path.addArc(rect, 150f, 240f);
                path.lineTo(cx, cy + r * 0.94f);
                path.close();
                canvas.drawPath(path, stroke);
                canvas.drawCircle(cx, pinCy, r * 0.22f, fill);
                break;
            }
            case BOLT: {
                path.moveTo(cx + r * 0.14f, cy - r * 0.94f);
                path.lineTo(cx - r * 0.72f, cy + r * 0.10f);
                path.lineTo(cx - r * 0.06f, cy + r * 0.10f);
                path.lineTo(cx - r * 0.18f, cy + r * 0.94f);
                path.lineTo(cx + r * 0.72f, cy - r * 0.10f);
                path.lineTo(cx + r * 0.06f, cy - r * 0.10f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case USER_OFF: {
                stroke.setStrokeWidth(strokeWidth * 0.88f);
                canvas.drawCircle(cx, cy - r * 0.36f, r * 0.30f, stroke);
                rect.set(cx - r * 0.66f, cy + r * 0.14f, cx + r * 0.66f, cy + r * 1.08f);
                path.addArc(rect, 180f, 180f);
                canvas.drawPath(path, stroke);
                stroke.setStrokeWidth(strokeWidth * 0.96f);
                canvas.drawLine(cx - r * 0.84f, cy - r * 0.84f, cx + r * 0.84f, cy + r * 0.84f, stroke);
                break;
            }
            case SUPPORT: {
                stroke.setStrokeWidth(strokeWidth * 0.86f);
                path.moveTo(cx, cy - r * 0.92f);
                path.lineTo(cx + r * 0.78f, cy - r * 0.56f);
                path.lineTo(cx + r * 0.68f, cy + r * 0.14f);
                path.quadTo(cx + r * 0.52f, cy + r * 0.68f, cx, cy + r * 0.92f);
                path.quadTo(cx - r * 0.52f, cy + r * 0.68f, cx - r * 0.68f, cy + r * 0.14f);
                path.lineTo(cx - r * 0.78f, cy - r * 0.56f);
                path.close();
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - r * 0.34f, cy + r * 0.04f);
                path.lineTo(cx - r * 0.06f, cy + r * 0.32f);
                path.lineTo(cx + r * 0.38f, cy - r * 0.24f);
                canvas.drawPath(path, stroke);
                break;
            }
            case CHANNEL: {
                path.moveTo(cx - r * 0.80f, cy - r * 0.24f);
                path.lineTo(cx + r * 0.68f, cy - r * 0.74f);
                path.lineTo(cx + r * 0.68f, cy + r * 0.54f);
                path.lineTo(cx - r * 0.80f, cy + r * 0.18f);
                path.close();
                canvas.drawPath(path, fill);
                stroke.setStrokeWidth(Math.max(strokeWidth * 1.05f, r * 0.26f));
                canvas.drawLine(cx - r * 0.44f, cy + r * 0.22f, cx - r * 0.26f, cy + r * 0.78f, stroke);
                break;
            }
            case GROUP: {
                canvas.drawCircle(cx + r * 0.40f, cy - r * 0.30f, r * 0.26f, fill);
                rect.set(cx - r * 0.02f, cy + r * 0.10f, cx + r * 0.86f, cy + r * 0.96f);
                path.addArc(rect, 180f, 180f);
                path.close();
                canvas.drawCircle(cx - r * 0.24f, cy - r * 0.38f, r * 0.32f, fill);
                rect.set(cx - r * 0.84f, cy + r * 0.08f, cx + r * 0.36f, cy + r * 1.08f);
                path.addArc(rect, 180f, 180f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case FORUM: {
                stroke.setStrokeWidth(strokeWidth * 0.92f);
                path.moveTo(cx - r * 0.24f, cy - r * 0.78f);
                path.lineTo(cx - r * 0.40f, cy + r * 0.78f);
                path.moveTo(cx + r * 0.40f, cy - r * 0.78f);
                path.lineTo(cx + r * 0.24f, cy + r * 0.78f);
                path.moveTo(cx - r * 0.76f, cy - r * 0.28f);
                path.lineTo(cx + r * 0.78f, cy - r * 0.28f);
                path.moveTo(cx - r * 0.78f, cy + r * 0.28f);
                path.lineTo(cx + r * 0.76f, cy + r * 0.28f);
                canvas.drawPath(path, stroke);
                break;
            }
            case DIRECT_CHAT: {
                rect.set(cx - r * 0.82f, cy - r * 0.70f, cx + r * 0.82f, cy + r * 0.38f);
                canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, fill);
                path.moveTo(cx - r * 0.56f, cy + r * 0.28f);
                path.lineTo(cx - r * 0.74f, cy + r * 0.82f);
                path.lineTo(cx - r * 0.06f, cy + r * 0.32f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Profile Strip Measurement & View
    // -------------------------------------------------------------------------

    static int measureProfileStripRowCount(List<ResolvedBadge> pills, float containerWidthPx, float density) {
        if (pills == null || pills.isEmpty()) return 0;
        Paint p = BadgePaints.PILL_MEASURE;
        p.setTextSize(PROFILE_STRIP_TEXT_DP * density);
        float[] widths = new float[pills.size()];
        for (int i = 0, n = pills.size(); i < n; i++) {
            String lbl = PeerBadgeResolver.resolveDisplayLabel(pills.get(i), Translator::get);
            widths[i] = measurePillWidthPx(p, lbl, density);
        }
        float maxRowW = Math.max(1f, containerWidthPx - 2f * PROFILE_STRIP_SIDE_INSET_DP * density);
        return computeWrappedRowLayout(widths, maxRowW, PROFILE_STRIP_PILL_GAP_DP * density).rowCount;
    }

    static float measurePillWidthPx(Paint textPaint, String label, float density) {
        if (label == null || label.isEmpty()) {
            return 22f * density;
        }
        float tw = textPaint.measureText(label);
        return (PROFILE_STRIP_PAD_LEFT_DP + PROFILE_STRIP_ICON_DP + PROFILE_STRIP_ICON_GAP_DP
                + PROFILE_STRIP_PAD_RIGHT_DP) * density + tw;
    }

    static int computeStripInsertIndex(ViewGroup parent, View nameView, View onlineView) {
        int nameIdx = nameView != null ? parent.indexOfChild(nameView) : -1;
        int onlineIdx = onlineView != null ? parent.indexOfChild(onlineView) : -1;
        int topAnchor = Math.max(nameIdx, onlineIdx);
        if (topAnchor >= 0) {
            return Math.min(parent.getChildCount(), topAnchor + 1);
        }
        return parent.getChildCount();
    }

    /**
     * Lightweight, touch-transparent centered multi-row flow-wrap pill bar placed directly beneath
     * the profile header Name &amp; Online status block. Displays an unlimited number of pills with
     * full labels wrapped cleanly onto centered rows, tracking scroll collapse and photo expand via
     * {@link ViewTreeObserver.OnPreDrawListener} with zero per-frame allocations.
     */
    static final class PeerBadgeStripView extends View implements ViewTreeObserver.OnPreDrawListener {
        private final float density;
        private final Runnable onHeightMismatch;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float labelBaselineOffset;
        private final int[] locTmp = new int[2];
        private final float[] topBoundsTmp = new float[4];
        private final float[] anchorBoundsTmp = new float[4];

        private WeakReference<ViewGroup> parentRef;
        private WeakReference<View> nameRef;
        private WeakReference<View> onlineRef;
        private Class<?> onlineGetTextClass;
        private Method onlineGetTextMethod;
        private boolean preDrawRegistered = false;

        private List<ResolvedBadge> pills = Collections.emptyList();
        private String[] labels = new String[0];
        private float[] pillWidths = new float[0];
        private WrappedRowLayout cachedLayout;
        private int cachedLayoutWidth = -1;
        private int pillCount = 0;

        PeerBadgeStripView(Context ctx, float density, Runnable onHeightMismatch) {
            super(ctx);
            this.density = density > 0f ? density : 1f;
            this.onHeightMismatch = onHeightMismatch;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

            bgPaint.setStyle(Paint.Style.FILL);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setColor(PILL_BORDER_COLOR);
            borderPaint.setStrokeWidth(Math.max(1f, 0.75f * this.density));
            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(PROFILE_STRIP_TEXT_DP * this.density);
            textPaint.setTypeface(AndroidHelpers.mediumTypeface());
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            this.labelBaselineOffset = -(fm.ascent + fm.descent) * 0.5f;
        }

        void setAnchorViews(ViewGroup parent, View nameView, View onlineView) {
            ViewGroup prevParent = parentRef != null ? parentRef.get() : null;
            if (prevParent != parent && preDrawRegistered) {
                unregisterPreDraw(prevParent);
            }
            parentRef = parent != null ? new WeakReference<>(parent) : null;
            nameRef = nameView != null ? new WeakReference<>(nameView) : null;
            onlineRef = onlineView != null ? new WeakReference<>(onlineView) : null;
            if (isAttachedToWindow() && pillCount > 0) {
                registerPreDraw();
            }
        }

        void setPills(List<ResolvedBadge> newPills) {
            if (newPills == null || newPills.isEmpty()) {
                this.pills = Collections.emptyList();
                this.pillCount = 0;
                this.cachedLayout = null;
                this.cachedLayoutWidth = -1;
                unregisterPreDraw(parentRef != null ? parentRef.get() : null);
                invalidate();
                return;
            }
            this.pills = newPills;
            int n = newPills.size();
            this.pillCount = n;
            if (labels.length < n) {
                labels = new String[n];
                pillWidths = new float[n];
            }
            for (int i = 0; i < n; i++) {
                String lbl = PeerBadgeResolver.resolveDisplayLabel(newPills.get(i), Translator::get);
                labels[i] = lbl != null ? lbl : "";
                pillWidths[i] = measurePillWidthPx(textPaint, labels[i], density);
            }
            this.cachedLayout = null;
            this.cachedLayoutWidth = -1;
            if (isAttachedToWindow()) {
                registerPreDraw();
            }
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != oldw && w > 0 && pillCount > 0) {
                cachedLayout = null;
                cachedLayoutWidth = -1;
                int expectedRows = ensureLayout(w).rowCount;
                int expectedH = Math.round(computeProfileStripHeightDp(expectedRows) * density);
                if (expectedH != h && onHeightMismatch != null) {
                    onHeightMismatch.run();
                }
            }
        }

        private WrappedRowLayout ensureLayout(int widthPx) {
            if (cachedLayout != null && cachedLayoutWidth == widthPx) {
                return cachedLayout;
            }
            float maxRowW = Math.max(1f, widthPx - 2f * PROFILE_STRIP_SIDE_INSET_DP * density);
            cachedLayout = computeWrappedRowLayout(pillWidths, pillCount, maxRowW, PROFILE_STRIP_PILL_GAP_DP * density);
            cachedLayoutWidth = widthPx;
            return cachedLayout;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (pillCount > 0) {
                registerPreDraw();
            }
            syncPosition();
        }

        @Override
        protected void onDetachedFromWindow() {
            ViewGroup p = parentRef != null ? parentRef.get() : null;
            unregisterPreDraw(p);
            super.onDetachedFromWindow();
        }

        private void registerPreDraw() {
            if (preDrawRegistered) return;
            ViewGroup p = parentRef != null ? parentRef.get() : null;
            if (p == null) return;
            ViewTreeObserver vto = p.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnPreDrawListener(this);
                preDrawRegistered = true;
            }
        }

        private void unregisterPreDraw(ViewGroup p) {
            if (!preDrawRegistered) return;
            preDrawRegistered = false;
            if (p == null) return;
            try {
                ViewTreeObserver vto = p.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
            } catch (Throwable ignored) {}
        }

        @Override
        public boolean onPreDraw() {
            syncPosition();
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        void syncPosition() {
            if (pillCount == 0) {
                if (getVisibility() != GONE) setVisibility(GONE);
                return;
            }
            ViewGroup parent = parentRef != null ? parentRef.get() : null;
            View nameView = nameRef != null ? nameRef.get() : null;
            View onlineView = onlineRef != null ? onlineRef.get() : null;
            if (parent == null || (nameView == null && onlineView == null)) {
                if (getVisibility() != GONE) setVisibility(GONE);
                return;
            }

            View anchor = isUsableOnlineAnchor(onlineView) ? onlineView : nameView;
            if (anchor == null || anchor.getHeight() <= 0) {
                if (getVisibility() != INVISIBLE) setVisibility(INVISIBLE);
                return;
            }

            View topRef = (nameView != null && nameView.getHeight() > 0) ? nameView : anchor;
            computeChildVisualBounds(topRef, topBoundsTmp);
            computeChildVisualBounds(anchor, anchorBoundsTmp);

            float effectiveStatusBar = resolveEffectiveStatusBarPx(parent);
            float alpha = computeProfileStripAlpha(
                    topBoundsTmp[1], effectiveStatusBar, density, anchor.getAlpha());

            if (!isAlphaVisible(alpha)) {
                if (getVisibility() != INVISIBLE) setVisibility(INVISIBLE);
                return;
            }
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);

            float targetY = anchorBoundsTmp[1] + anchorBoundsTmp[3] + PROFILE_STRIP_TOP_GAP_DP * density;
            if (getTranslationY() != targetY) setTranslationY(targetY);
            if (getAlpha() != alpha) setAlpha(alpha);

            float scale = 0.90f + 0.10f * alpha;
            float px = getWidth() * 0.5f;
            float py = getHeight() * 0.5f;
            if (getPivotX() != px) setPivotX(px);
            if (getPivotY() != py) setPivotY(py);
            if (getScaleX() != scale) setScaleX(scale);
            if (getScaleY() != scale) setScaleY(scale);
        }

        private boolean isUsableOnlineAnchor(View onlineView) {
            if (onlineView == null || onlineView.getVisibility() != VISIBLE || onlineView.getHeight() <= 0) {
                return false;
            }
            if (onlineView instanceof TextView) {
                return !TextUtils.isEmpty(((TextView) onlineView).getText());
            }
            try {
                Class<?> cls = onlineView.getClass();
                if (onlineGetTextClass != cls) {
                    onlineGetTextClass = cls;
                    onlineGetTextMethod = MappedReflect.resolveMethodInHierarchy(
                            cls, "SimpleTextView", "getText");
                }
                if (onlineGetTextMethod == null) return true;
                Object txt = onlineGetTextMethod.invoke(onlineView);
                return txt instanceof CharSequence && !TextUtils.isEmpty((CharSequence) txt);
            } catch (Throwable ignored) {
                return true;
            }
        }

        private float resolveEffectiveStatusBarPx(ViewGroup parent) {
            try {
                WindowInsets wi = parent.getRootWindowInsets();
                int sb = UiDesign.resolveSystemBarTopInset(
                        wi, AndroidHelpers.getStatusBarHeightPx(parent.getContext()));
                parent.getLocationOnScreen(locTmp);
                return Math.max(0f, sb - locTmp[1]);
            } catch (Throwable ignored) {
                return 0f;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pillCount <= 0) return;
            int wInt = getWidth();
            float w = wInt;
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;

            WrappedRowLayout layout = ensureLayout(wInt);
            if (layout.rowCount <= 0) return;

            float padLeft = PROFILE_STRIP_PAD_LEFT_DP * density;
            float iconSize = PROFILE_STRIP_ICON_DP * density;
            float iconTextGap = PROFILE_STRIP_ICON_GAP_DP * density;
            float pillGap = PROFILE_STRIP_PILL_GAP_DP * density;
            float pillH = PROFILE_STRIP_PILL_HEIGHT_DP * density;
            float rowGap = PROFILE_STRIP_ROW_GAP_DP * density;
            float radius = pillH * 0.5f;
            float totalRowsH = layout.rowCount * pillH + (layout.rowCount - 1) * rowGap;
            float startY = Math.max(PROFILE_STRIP_VERT_PAD_DP * density, (h - totalRowsH) * 0.5f);

            int activeRow = -1;
            float curX = 0f;
            float top = 0f;
            float bottom = 0f;
            float centerY = 0f;
            float labelBaseline = 0f;

            for (int i = 0; i < pillCount; i++) {
                int r = layout.rowOfPill[i];
                if (r != activeRow) {
                    activeRow = r;
                    curX = Math.max(PROFILE_STRIP_SIDE_INSET_DP * density, (w - layout.rowWidths[r]) * 0.5f);
                    top = startY + r * (pillH + rowGap);
                    bottom = top + pillH;
                    centerY = top + pillH * 0.5f;
                    labelBaseline = centerY + labelBaselineOffset;
                }

                ResolvedBadge badge = pills.get(i);
                float pw = pillWidths[i];
                String lbl = labels[i];

                bgPaint.setColor(badge.color);
                canvas.drawRoundRect(curX, top, curX + pw, bottom, radius, radius, bgPaint);
                canvas.drawRoundRect(curX, top, curX + pw, bottom, radius, radius, borderPaint);

                if (lbl != null && !lbl.isEmpty()) {
                    float iconCx = curX + padLeft + iconSize * 0.5f;
                    drawBadgeGlyph(canvas, badge.glyph, iconCx, centerY,
                            iconSize * 0.44f, 1.3f * density, Color.WHITE, 255);
                    canvas.drawText(lbl, curX + padLeft + iconSize + iconTextGap, labelBaseline, textPaint);
                } else {
                    float iconCx = curX + pw * 0.5f;
                    drawBadgeGlyph(canvas, badge.glyph, iconCx, centerY,
                            iconSize * 0.46f, 1.3f * density, Color.WHITE, 255);
                }

                curX += pw + pillGap;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Geometry & math helpers (pure-Java, covered by unit tests)
    // -------------------------------------------------------------------------

    static class WrappedRowLayout {
        final int rowCount;
        final int[] rowOfPill;
        final float[] rowWidths;

        WrappedRowLayout(int rowCount, int[] rowOfPill, float[] rowWidths) {
            this.rowCount = rowCount;
            this.rowOfPill = rowOfPill;
            this.rowWidths = rowWidths;
        }
    }

    static WrappedRowLayout computeWrappedRowLayout(float[] pillWidths, float maxRowWidth, float pillGap) {
        return computeWrappedRowLayout(pillWidths, pillWidths != null ? pillWidths.length : 0, maxRowWidth, pillGap);
    }

    static WrappedRowLayout computeWrappedRowLayout(float[] pillWidths, int count, float maxRowWidth, float pillGap) {
        if (pillWidths == null || count <= 0) {
            return new WrappedRowLayout(0, new int[0], new float[0]);
        }
        int n = Math.min(count, pillWidths.length);
        int[] rowOfPill = new int[n];
        float[] rowWidthsTmp = new float[n];
        float safeMax = maxRowWidth > 0f ? maxRowWidth : Float.MAX_VALUE;
        float safeGap = Math.max(0f, pillGap);

        int row = 0;
        float curW = 0f;
        int itemsInRow = 0;
        for (int i = 0; i < n; i++) {
            float pw = Math.max(0f, pillWidths[i]);
            if (itemsInRow > 0 && curW + safeGap + pw > safeMax) {
                rowWidthsTmp[row] = curW;
                row++;
                curW = pw;
                itemsInRow = 1;
            } else {
                curW = itemsInRow == 0 ? pw : (curW + safeGap + pw);
                itemsInRow++;
            }
            rowOfPill[i] = row;
        }
        rowWidthsTmp[row] = curW;
        int rowCount = row + 1;
        float[] rowWidths = new float[rowCount];
        System.arraycopy(rowWidthsTmp, 0, rowWidths, 0, rowCount);
        return new WrappedRowLayout(rowCount, rowOfPill, rowWidths);
    }

    static float computeProfileStripHeightDp(int rowCount) {
        if (rowCount <= 0) return 0f;
        return rowCount * PROFILE_STRIP_PILL_HEIGHT_DP
                + (rowCount - 1) * PROFILE_STRIP_ROW_GAP_DP
                + 2f * PROFILE_STRIP_VERT_PAD_DP;
    }

    static float computeProfileStripExtraHeightDp(int rowCount) {
        if (rowCount <= 0) return 0f;
        return PROFILE_STRIP_TOP_GAP_DP + computeProfileStripHeightDp(rowCount);
    }

    static float computeProfileStripAlpha(
            float nameVisualTopPx, float statusBarPx, float density, float anchorAlpha) {
        if (density <= 0f || !Float.isFinite(nameVisualTopPx) || !Float.isFinite(statusBarPx)) {
            return 0f;
        }
        float relTopDp = (nameVisualTopPx - statusBarPx) / density;
        float collapseFade = clamp01((relTopDp - PROFILE_STRIP_COLLAPSE_END_DP) / PROFILE_STRIP_COLLAPSE_SPAN_DP);
        float expandFade = clamp01((PROFILE_STRIP_EXPAND_START_DP + PROFILE_STRIP_EXPAND_SPAN_DP - relTopDp)
                / PROFILE_STRIP_EXPAND_SPAN_DP);
        return clamp01(collapseFade * expandFade * clamp01(anchorAlpha));
    }

    static float computeBadgeDiameterDp(float avatarWidthDp) {
        return avatarWidthDp <= BADGE_COMPACT_THRESHOLD_DP ? BADGE_COMPACT_DIAMETER_DP : BADGE_DIAMETER_DP;
    }

    static boolean isEligibleAvatarSize(float width, float height, float density) {
        if (density <= 0f) return false;
        float wDp = width / density;
        float hDp = height / density;
        return wDp >= AVATAR_MIN_DP && wDp <= AVATAR_MAX_DP
                && Math.abs(wDp - hDp) <= AVATAR_MAX_ASPECT_DIFF_DP;
    }

    static float computeBadgeCenterX(float avatarX, float avatarW, float badgeRadius,
                                     float canvasW, boolean avatarOnRight) {
        float cx = avatarOnRight
                ? (avatarX + badgeRadius * 0.85f)
                : (avatarX + avatarW - badgeRadius * 0.85f);
        float minX = badgeRadius + 1f;
        float maxX = Math.max(minX, canvasW - badgeRadius - 1f);
        return Math.max(minX, Math.min(cx, maxX));
    }

    static float computeBadgeCenterY(float avatarY, float badgeRadius, float canvasH) {
        float cy = avatarY + badgeRadius * 0.85f;
        float minY = badgeRadius + 1f;
        float maxY = Math.max(minY, canvasH - badgeRadius - 1f);
        return Math.max(minY, Math.min(cy, maxY));
    }

    static float[] computeVisualViewBounds(float left, float top, float width, float height,
                                           float translationX, float translationY,
                                           float scaleX, float scaleY,
                                           float pivotX, float pivotY) {
        float[] out = new float[4];
        computeVisualViewBounds(left, top, width, height, translationX, translationY,
                scaleX, scaleY, pivotX, pivotY, out);
        return out;
    }

    static void computeVisualViewBounds(float left, float top, float width, float height,
                                        float translationX, float translationY,
                                        float scaleX, float scaleY,
                                        float pivotX, float pivotY,
                                        float[] out) {
        float tx = Float.isFinite(translationX) ? translationX : 0f;
        float ty = Float.isFinite(translationY) ? translationY : 0f;
        float sx = Float.isFinite(scaleX) ? scaleX : 1f;
        float sy = Float.isFinite(scaleY) ? scaleY : 1f;
        float px = Float.isFinite(pivotX) ? pivotX : width * 0.5f;
        float py = Float.isFinite(pivotY) ? pivotY : height * 0.5f;

        float x0 = left + tx + px - px * sx;
        float x1 = left + tx + px + (width - px) * sx;
        float y0 = top + ty + py - py * sy;
        float y1 = top + ty + py + (height - py) * sy;

        out[0] = Math.min(x0, x1);
        out[1] = Math.min(y0, y1);
        out[2] = Math.abs(x1 - x0);
        out[3] = Math.abs(y1 - y0);
    }

    static boolean resolveAvatarOnRight(float avatarX, float avatarW, float boundsW, boolean isParentRtl) {
        if (boundsW <= 0f || boundsW <= avatarW * 1.5f) {
            return isParentRtl;
        }
        return (avatarX + avatarW * 0.5f) > (boundsW * 0.5f);
    }

    static float combineAlpha(float a, float b) {
        return clamp01(a) * clamp01(b);
    }

    static boolean isAlphaVisible(float alpha) {
        return Float.isFinite(alpha) && alpha > MIN_VISIBLE_ALPHA;
    }

    static int toPaintAlpha(float alpha) {
        return Math.round(clamp01(alpha) * 255f);
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v) || v <= 0f) return 0f;
        return Math.min(1f, v);
    }

    private static boolean resolveIsLightTheme() {
        long now = System.currentTimeMillis();
        if (now - lastThemeCheckMs > THEME_CACHE_TTL_MS) {
            cachedIsLightTheme = Theme.isLight();
            lastThemeCheckMs = now;
        }
        return cachedIsLightTheme;
    }

    private static void computeChildVisualBounds(View child, float[] out) {
        computeVisualViewBounds(
                child.getLeft(), child.getTop(), child.getWidth(), child.getHeight(),
                child.getTranslationX(), child.getTranslationY(),
                child.getScaleX(), child.getScaleY(),
                child.getPivotX(), child.getPivotY(),
                out);
    }

    static float resolveDensity(View v) {
        if (v != null && v.getResources() != null) {
            float d = v.getResources().getDisplayMetrics().density;
            if (d > 0f) return d;
        }
        Context ctx = HostApplicationContext.getApplicationContext();
        if (ctx != null && ctx.getResources() != null) {
            float d = ctx.getResources().getDisplayMetrics().density;
            if (d > 0f) return d;
        }
        float d = Resources.getSystem().getDisplayMetrics().density;
        return d > 0f ? d : 3f;
    }
}
