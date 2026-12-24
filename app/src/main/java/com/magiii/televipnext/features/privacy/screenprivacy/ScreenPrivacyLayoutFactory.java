package com.magiii.televipnext.features.privacy.screenprivacy;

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
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.widget.TextView;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Cached layout builder, 17-variant TeleVip Ghost avatar renderer, and Canvas painters for
 * Screen Privacy Mode (supports Placeholder / Redact text, Initials / Ghosts / Silhouette avatars,
 * and Frame / Frosted media).
 */
public final class ScreenPrivacyLayoutFactory {

    enum TextRole {
        ENTITY_NAME,
        MESSAGE_BODY,
        PREVIEW_LINE,
        TAG_BADGE
    }

    private static final int[] AVATAR_PALETTE = {
            0xFF5B9BD5,
            0xFF65B87B,
            0xFFE88B5A,
            0xFF9B7CE8,
            0xFFE06D94,
            0xFF4FB3B8
    };

    private static final int MAX_GHOST_CACHE_ENTRIES = 64;
    private static final Map<String, Bitmap> GHOST_BITMAP_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, Bitmap>(MAX_GHOST_CACHE_ENTRIES, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_GHOST_CACHE_ENTRIES;
                }
            });

    private static final class CachedMask {
        final int style;
        final int gen;
        final int width;
        final int peerFlags;
        final StaticLayout layout;

        CachedMask(int style, int gen, int width, int peerFlags, StaticLayout layout) {
            this.style = style;
            this.gen = gen;
            this.width = width;
            this.peerFlags = peerFlags;
            this.layout = layout;
        }
    }

    static final class RedactBarSpan extends ReplacementSpan {
        private final int widthPx;
        private static Paint barPaint;
        private static RectF barRect;

        RedactBarSpan(int widthPx) {
            this.widthPx = widthPx;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return widthPx;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, Paint paint) {
            if (barPaint == null) {
                barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                barPaint.setStyle(Paint.Style.FILL);
                barRect = new RectF();
            }
            float h = Math.max(4f, bottom - top);
            float inset = h * 0.16f;
            float rTop = top + inset;
            float rBottom = bottom - inset;
            float barH = Math.max(2f, rBottom - rTop);
            float radius = barH * 0.38f;
            boolean light = Theme.isLight();
            int baseRgb = paint.getColor() & 0x00FFFFFF;
            barPaint.setColor(baseRgb | (light ? 0x3D000000 : 0x4D000000));
            barRect.set(x, rTop, x + widthPx, rBottom);
            canvas.drawRoundRect(barRect, radius, radius, barPaint);
        }
    }

    private static final Map<Layout, CachedMask> MASK_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    // Reusable UI-thread drawing primitives (allocated lazily)
    private static Paint fillPaint;
    private static Paint strokePaint;
    private static Paint textPaint;
    private static Paint bmpPaint;
    private static RectF tmpRect;
    private static Path tmpPath;
    private static Typeface mediumTf;

    // Exact TeleVip Ghost vector geometry from GhostDrawable (24x24 virtual space)
    private static Path ghostBodyPath;
    private static Path ghostEyeLeft;
    private static Path ghostEyeRight;

    private ScreenPrivacyLayoutFactory() {}

    /** Total number of built-in TeleVip Ghost avatar variants (1 Classic + 16 Atmosphere Hat Ghosts). */
    public static int getGhostVariantCount() {
        return 1 + AtmospherePacks.allBuiltIn().size();
    }

    /** Creates a crisp circular preview {@link Drawable} for use inside {@code ScreenPrivacySheet}. */
    public static Drawable createAvatarPreviewDrawable(int avatarStyle, int variantIndex, boolean light) {
        final int safeStyle = ScreenPrivacyConfig.sanitizeAvatarStyle(avatarStyle);
        final int totalGhosts = getGhostVariantCount();
        final int safeVariant = Math.floorMod(variantIndex, Math.max(1, totalGhosts));
        final long previewSeed = 1001L + safeVariant * 7919L;
        final boolean isGroup = (safeVariant % 3 == 1);
        final boolean isChannel = (safeVariant % 3 == 2);
        return new Drawable() {
            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                if (b == null || b.width() <= 0 || b.height() <= 0) return;
                float size = Math.min(b.width(), b.height());
                float left = b.left + (b.width() - size) * 0.5f;
                float top = b.top + (b.height() - size) * 0.5f;
                if (safeStyle == ScreenPrivacyConfig.AVATAR_STYLE_GHOSTS) {
                    drawGhostAvatarVariant(canvas, left, top, size, size, safeVariant);
                } else {
                    drawMaskedAvatar(
                            canvas, left, top, size, size,
                            safeStyle, previewSeed, isGroup, isChannel, false, light);
                }
            }

            @Override
            public void setAlpha(int alpha) {}

            @Override
            public void setColorFilter(ColorFilter colorFilter) {}

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    static StaticLayout getOrBuildMaskedLayout(
            Layout orig,
            int style,
            TextRole role,
            long seed,
            boolean isGroup,
            boolean isChannel,
            boolean isBot) {
        return getOrBuildMaskedLayout(orig, style, role, seed, isGroup, isChannel, isBot, 0);
    }

    static StaticLayout getOrBuildMaskedLayout(
            Layout orig,
            int style,
            TextRole role,
            long seed,
            boolean isGroup,
            boolean isChannel,
            boolean isBot,
            int maxWidthPx) {
        if (orig == null) return null;
        int baseW = Math.max(1, orig.getWidth());
        int targetW = (role == TextRole.ENTITY_NAME && style == ScreenPrivacyConfig.STYLE_PLACEHOLDER && maxWidthPx > baseW)
                ? maxWidthPx
                : baseW;
        int gen = ScreenPrivacyConfig.getStyleGeneration();
        int peerFlags = (role.ordinal() << 3) | (isGroup ? 1 : 0) | (isChannel ? 2 : 0) | (isBot ? 4 : 0);
        CachedMask cached = MASK_CACHE.get(orig);
        if (cached != null && cached.style == style && cached.gen == gen
                && cached.width == targetW && cached.peerFlags == peerFlags && cached.layout != null) {
            return cached.layout;
        }

        TextPaint tp = orig.getPaint();
        if (tp == null) return null;
        Layout.Alignment align = orig.getAlignment() != null ? orig.getAlignment() : Layout.Alignment.ALIGN_NORMAL;
        float mult = orig.getSpacingMultiplier();
        float add = orig.getSpacingAdd();
        int lineCount = Math.max(1, orig.getLineCount());

        StaticLayout built;
        if (style == ScreenPrivacyConfig.STYLE_REDACT) {
            float minBar = Math.max(12f, 20f * tp.density);
            SpannableStringBuilder sb = new SpannableStringBuilder();
            for (int i = 0; i < lineCount; i++) {
                if (i > 0) sb.append('\n');
                int start = sb.length();
                sb.append(' ');
                float rawW = orig.getLineWidth(i);
                int lineW = Math.max(Math.round(minBar), Math.min(baseW, Math.round(rawW)));
                sb.setSpan(new RedactBarSpan(lineW), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            built = StaticLayout.Builder.obtain(sb, 0, sb.length(), tp, baseW)
                    .setAlignment(align)
                    .setLineSpacing(add, mult)
                    .setIncludePad(false)
                    .setMaxLines(lineCount)
                    .build();
        } else {
            String replacement;
            if (role == TextRole.ENTITY_NAME) {
                replacement = ScreenPrivacyConfig.generateEntityName(seed, isGroup, isChannel, isBot);
            } else if (role == TextRole.TAG_BADGE) {
                replacement = "Tag";
            } else {
                CharSequence origText = orig.getText();
                int charLen = origText != null ? origText.length() : 20;
                replacement = ScreenPrivacyConfig.generatePlaceholderMessage(charLen, seed);
            }
            built = StaticLayout.Builder.obtain(replacement, 0, replacement.length(), tp, targetW)
                    .setAlignment(align)
                    .setLineSpacing(add, mult)
                    .setIncludePad(false)
                    .setMaxLines(lineCount)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
        }

        MASK_CACHE.put(orig, new CachedMask(style, gen, targetW, peerFlags, built));
        return built;
    }

    static void drawMaskedAvatar(
            Canvas canvas,
            float x,
            float y,
            float w,
            float h,
            int avatarStyle,
            long entityId,
            boolean isGroup,
            boolean isChannel,
            boolean isBot,
            boolean light) {
        if (canvas == null || w <= 0f || h <= 0f) return;
        ensurePaints();

        if (avatarStyle == ScreenPrivacyConfig.AVATAR_STYLE_GHOSTS) {
            int variant = ScreenPrivacyConfig.pickGhostVariantIndex(entityId, getGhostVariantCount());
            drawGhostAvatarVariant(canvas, x, y, w, h, variant);
            return;
        }

        float cx = x + w * 0.5f;
        float cy = y + h * 0.5f;
        float r = Math.min(w, h) * 0.5f;

        if (avatarStyle == ScreenPrivacyConfig.AVATAR_STYLE_INITIALS) {
            int color = AVATAR_PALETTE[ScreenPrivacyConfig.pickAvatarColorIndex(entityId)];
            fillPaint.setColor(color);
            canvas.drawCircle(cx, cy, r, fillPaint);

            String initials = ScreenPrivacyConfig.generateAvatarInitials(entityId, isGroup, isChannel, isBot);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(r * 0.85f);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(initials, cx, baseline, textPaint);
        } else {
            fillPaint.setColor(light ? 0xFFDCE3ED : 0xFF2B3442);
            canvas.drawCircle(cx, cy, r, fillPaint);

            strokePaint.setColor(light ? 0x26FFFFFF : 0x1AFFFFFF);
            strokePaint.setStrokeWidth(Math.max(1f, r * 0.08f));
            canvas.drawCircle(cx, cy, r - strokePaint.getStrokeWidth() * 0.5f, strokePaint);

            // Minimalist centered silhouette glyph
            fillPaint.setColor(light ? 0x38526075 : 0x40A0B0C8);
            float headR = r * 0.27f;
            canvas.drawCircle(cx, cy - r * 0.16f, headR, fillPaint);
            tmpRect.set(cx - r * 0.44f, cy + r * 0.16f, cx + r * 0.44f, cy + r * 0.72f);
            canvas.drawArc(tmpRect, 180f, 180f, true, fillPaint);
        }
    }

    private static void drawGhostAvatarVariant(Canvas canvas, float x, float y, float w, float h, int variant) {
        ensurePaints();
        float size = Math.min(w, h);
        float left = x + (w - size) * 0.5f;
        float top = y + (h - size) * 0.5f;
        int bucketPx = pickGhostBitmapBucket(Math.round(size));
        Bitmap bmp = getOrRenderGhostBitmap(variant, bucketPx);
        if (bmp != null && !bmp.isRecycled()) {
            tmpRect.set(left, top, left + size, top + size);
            canvas.drawBitmap(bmp, null, tmpRect, bmpPaint);
            return;
        }
        // Allocation fallback: render directly on Canvas
        int save = canvas.save();
        try {
            canvas.translate(left, top);
            renderGhostAvatarToCanvas(canvas, size, variant);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private static int pickGhostBitmapBucket(int targetPx) {
        if (targetPx <= 64) return 64;
        if (targetPx <= 96) return 96;
        if (targetPx <= 144) return 144;
        return 224;
    }

    private static Bitmap getOrRenderGhostBitmap(int variant, int bucketPx) {
        String key = variant + "|" + bucketPx;
        Bitmap cached = GHOST_BITMAP_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        Bitmap bmp = null;
        try {
            bmp = Bitmap.createBitmap(bucketPx, bucketPx, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            renderGhostAvatarToCanvas(c, bucketPx, variant);
            GHOST_BITMAP_CACHE.put(key, bmp);
            return bmp;
        } catch (Throwable ignored) {
            if (bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
            return null;
        }
    }

    private static void renderGhostAvatarToCanvas(Canvas canvas, float size, int variant) {
        ensureGhostPaths();
        List<AtmospherePack> packs = AtmospherePacks.allBuiltIn();
        AtmospherePack pack = (variant >= 1 && variant <= packs.size()) ? packs.get(variant - 1) : null;

        int topColor;
        int bottomColor;
        if (pack == null) {
            topColor = 0xFF3B82F6;
            bottomColor = 0xFF2563EB;
        } else {
            topColor = pack.accentLight | 0xFF000000;
            bottomColor = darkenColor(topColor, 0.22f);
        }

        float r = size * 0.5f;
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setShader(new LinearGradient(0f, 0f, 0f, size, topColor, bottomColor, Shader.TileMode.CLAMP));

        int save = canvas.save();
        try {
            Path clip = new Path();
            clip.addCircle(r, r, r, Path.Direction.CW);
            canvas.clipPath(clip);
            canvas.drawCircle(r, r, r, bgPaint);

            Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            bodyPaint.setStyle(Paint.Style.FILL);
            bodyPaint.setColor(0xFFFFFFFF);

            Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            eyePaint.setStyle(Paint.Style.FILL);
            eyePaint.setColor(0xFF1A2233);

            float unitScale = size / 24f;
            canvas.scale(unitScale, unitScale);
            if (pack != null && pack.hasTitleAccessory()) {
                // Keep wide hats (Nón Lá, Pharaoh crown, witch hat) fully inside the circular frame
                canvas.translate(12f, 12.9f);
                canvas.scale(0.74f, 0.74f);
                canvas.translate(-12f, -12f);

                canvas.save();
                canvas.translate(12f, 21.6f);
                canvas.scale(0.78f, 0.78f);
                canvas.translate(-12f, -21.6f);
                canvas.drawPath(ghostBodyPath, bodyPaint);
                canvas.drawPath(ghostEyeLeft, eyePaint);
                canvas.drawPath(ghostEyeRight, eyePaint);
                canvas.restore();

                AtmosphereArtwork.drawEmblemAccessory(canvas, pack, 11.6f, 7.45f, 0.94f);
            } else {
                canvas.translate(12f, 12f);
                canvas.scale(0.68f, 0.68f);
                canvas.translate(-12f, -12f);
                canvas.drawPath(ghostBodyPath, bodyPaint);
                canvas.drawPath(ghostEyeLeft, eyePaint);
                canvas.drawPath(ghostEyeRight, eyePaint);
            }
        } finally {
            canvas.restoreToCount(save);
        }

        // Crisp inner edge ring matching Telegram avatar polish
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        float ringW = Math.max(1f, size * 0.022f);
        ring.setStrokeWidth(ringW);
        ring.setColor(0x28FFFFFF);
        canvas.drawCircle(r, r, r - ringW * 0.5f, ring);
    }

    private static int darkenColor(int color, float amount) {
        float factor = Math.max(0f, Math.min(1f, 1f - amount));
        int a = Color.alpha(color);
        int r = Math.round(Color.red(color) * factor);
        int g = Math.round(Color.green(color) * factor);
        int b = Math.round(Color.blue(color) * factor);
        return Color.argb(a, r, g, b);
    }

    static void drawMaskedMedia(
            Canvas canvas,
            float x,
            float y,
            float w,
            float h,
            float cornerRadius,
            int mediaStyle,
            boolean light) {
        if (canvas == null || w <= 0f || h <= 0f) return;
        ensurePaints();

        tmpRect.set(x, y, x + w, y + h);
        float radius = Math.max(0f, Math.min(cornerRadius, Math.min(w, h) * 0.25f));
        float strokeW = Math.max(1f, Math.min(w, h) * 0.012f);

        if (mediaStyle == ScreenPrivacyConfig.MEDIA_STYLE_FRAME) {
            fillPaint.setColor(light ? 0xFFE6EBF2 : 0xFF252D3A);
            canvas.drawRoundRect(tmpRect, radius, radius, fillPaint);

            strokePaint.setColor(light ? 0x22000000 : 0x28FFFFFF);
            strokePaint.setStrokeWidth(Math.min(2f, strokeW));
            canvas.drawRoundRect(tmpRect, radius, radius, strokePaint);

            // Centered minimalist photo frame glyph when media is large enough
            float iconSize = Math.min(w, h) * 0.26f;
            if (iconSize >= 14f) {
                float ix = x + (w - iconSize) * 0.5f;
                float iy = y + (h - iconSize * 0.78f) * 0.5f;
                float ih = iconSize * 0.78f;
                int glyphColor = light ? 0xFF8A96A8 : 0xFF6B7788;

                strokePaint.setColor(glyphColor);
                strokePaint.setStrokeWidth(Math.max(1.5f, iconSize * 0.07f));
                tmpRect.set(ix, iy, ix + iconSize, iy + ih);
                canvas.drawRoundRect(tmpRect, iconSize * 0.14f, iconSize * 0.14f, strokePaint);

                fillPaint.setColor(glyphColor);
                canvas.drawCircle(ix + iconSize * 0.30f, iy + ih * 0.32f, iconSize * 0.085f, fillPaint);

                tmpPath.rewind();
                tmpPath.moveTo(ix + iconSize * 0.14f, iy + ih * 0.82f);
                tmpPath.lineTo(ix + iconSize * 0.44f, iy + ih * 0.46f);
                tmpPath.lineTo(ix + iconSize * 0.62f, iy + ih * 0.66f);
                tmpPath.lineTo(ix + iconSize * 0.74f, iy + ih * 0.54f);
                tmpPath.lineTo(ix + iconSize * 0.88f, iy + ih * 0.82f);
                tmpPath.close();
                canvas.drawPath(tmpPath, fillPaint);
            }
        } else {
            int save = canvas.save();
            try {
                tmpPath.rewind();
                tmpPath.addRoundRect(tmpRect, radius, radius, Path.Direction.CW);
                canvas.clipPath(tmpPath);

                fillPaint.setColor(light ? 0xFFD9E1EC : 0xFF212936);
                canvas.drawRect(tmpRect, fillPaint);

                // Subtle diagonal frosted sheen bands
                fillPaint.setColor(light ? 0x24FFFFFF : 0x16FFFFFF);
                float band = Math.max(18f, Math.min(w, h) * 0.28f);
                for (float offset = -h; offset < w + h; offset += band * 2.2f) {
                    tmpPath.rewind();
                    tmpPath.moveTo(x + offset, y + h);
                    tmpPath.lineTo(x + offset + band * 0.65f, y + h);
                    tmpPath.lineTo(x + offset + h * 0.55f + band * 0.65f, y);
                    tmpPath.lineTo(x + offset + h * 0.55f, y);
                    tmpPath.close();
                    canvas.drawPath(tmpPath, fillPaint);
                }
            } finally {
                canvas.restoreToCount(save);
            }

            strokePaint.setColor(light ? 0x28FFFFFF : 0x20FFFFFF);
            strokePaint.setStrokeWidth(Math.min(2f, strokeW));
            canvas.drawRoundRect(tmpRect, radius, radius, strokePaint);
        }
    }

    /**
     * Renders masked placeholder text or redact bars directly in {@code tv}'s local {@code onDraw}
     * coordinate space (without adding {@code tv.getLeft()} / {@code tv.getTop()}).
     */
    static void drawMaskedTextViewLocal(Canvas canvas, TextView tv, int textStyle, boolean light) {
        drawMaskedTextViewWithText(canvas, tv, textStyle, null, light);
    }

    /**
     * Renders masked placeholder text (or {@code placeholderOverride} when provided) or redact
     * bars directly in {@code tv}'s local {@code onDraw} coordinate space.
     */
    static void drawMaskedTextViewWithText(
            Canvas canvas, TextView tv, int textStyle, String placeholderOverride, boolean light) {
        if (canvas == null || tv == null) return;
        CharSequence origText = tv.getText();
        if (origText == null || origText.length() == 0) return;

        ensurePaints();
        Layout layout = tv.getLayout();
        // View.draw already translates by (-scrollX, -scrollY), so the visible local viewport
        // starts at +scrollX/+scrollY (fixes VERY_WIDE centered single-line TextViews).
        float visLeft = tv.getScrollX() + tv.getCompoundPaddingLeft();
        float visTop = tv.getScrollY() + tv.getCompoundPaddingTop();
        int availW = Math.max(1, tv.getWidth() - tv.getCompoundPaddingLeft() - tv.getCompoundPaddingRight());
        int availH = Math.max(1, tv.getHeight() - tv.getCompoundPaddingTop() - tv.getCompoundPaddingBottom());

        int absGrav = Gravity.getAbsoluteGravity(tv.getGravity(), tv.getLayoutDirection());
        int hGrav = absGrav & Gravity.HORIZONTAL_GRAVITY_MASK;
        int vGrav = tv.getGravity() & Gravity.VERTICAL_GRAVITY_MASK;
        Layout.Alignment align;
        if (hGrav == Gravity.CENTER_HORIZONTAL) {
            align = Layout.Alignment.ALIGN_CENTER;
        } else if (hGrav == Gravity.RIGHT) {
            align = Layout.Alignment.ALIGN_OPPOSITE;
        } else {
            align = Layout.Alignment.ALIGN_NORMAL;
        }
        int lineCount = layout != null ? Math.max(1, layout.getLineCount()) : 1;

        if (textStyle == ScreenPrivacyConfig.STYLE_REDACT) {
            int contentH = layout != null
                    ? layout.getHeight()
                    : Math.max(1, Math.round(tv.getPaint().getFontMetrics(null)));
            float baseY;
            if (vGrav == Gravity.CENTER_VERTICAL) {
                baseY = visTop + Math.max(0f, (availH - contentH) * 0.5f);
            } else if (vGrav == Gravity.BOTTOM) {
                baseY = visTop + Math.max(0f, availH - contentH);
            } else {
                baseY = visTop;
            }
            fillPaint.setColor((tv.getCurrentTextColor() & 0x00FFFFFF) | (light ? 0x3D000000 : 0x4D000000));
            for (int i = 0; i < lineCount; i++) {
                float rawW = layout != null
                        ? layout.getLineWidth(i)
                        : tv.getPaint().measureText(origText, 0, origText.length());
                if (placeholderOverride != null && lineCount == 1) {
                    rawW = Math.max(rawW, tv.getPaint().measureText(placeholderOverride));
                }
                float lw = Math.min(availW, Math.max(24f, rawW));
                float barLeft;
                if (align == Layout.Alignment.ALIGN_CENTER) {
                    barLeft = visLeft + (availW - lw) * 0.5f;
                } else if (align == Layout.Alignment.ALIGN_OPPOSITE) {
                    barLeft = visLeft + availW - lw;
                } else {
                    barLeft = visLeft;
                }
                float lTop = baseY + (layout != null ? layout.getLineTop(i) : 0f);
                float lBot = baseY + (layout != null ? layout.getLineBottom(i) : contentH);
                float h = Math.max(4f, lBot - lTop);
                float inset = h * 0.16f;
                float barH = Math.max(2f, h - inset * 2f);
                tmpRect.set(barLeft, lTop + inset, barLeft + lw, lBot - inset);
                canvas.drawRoundRect(tmpRect, barH * 0.38f, barH * 0.38f, fillPaint);
            }
        } else {
            String replacement = placeholderOverride != null
                    ? placeholderOverride
                    : ScreenPrivacyConfig.generatePlaceholderDetailValue(origText);
            TextPaint tp = new TextPaint(tv.getPaint());
            tp.setColor(tv.getCurrentTextColor());
            StaticLayout masked = StaticLayout.Builder.obtain(replacement, 0, replacement.length(), tp, availW)
                    .setAlignment(align)
                    .setIncludePad(false)
                    .setMaxLines(lineCount)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
            float drawY;
            if (vGrav == Gravity.CENTER_VERTICAL) {
                drawY = visTop + Math.max(0f, (availH - masked.getHeight()) * 0.5f);
            } else if (vGrav == Gravity.BOTTOM) {
                drawY = visTop + Math.max(0f, availH - masked.getHeight());
            } else {
                drawY = visTop;
            }
            int save = canvas.save();
            try {
                canvas.translate(visLeft, drawY);
                masked.draw(canvas);
            } finally {
                canvas.restoreToCount(save);
            }
        }
    }

    private static void ensurePaints() {
        if (fillPaint != null) return;
        fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        strokePaint.setStyle(Paint.Style.STROKE);
        mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTypeface(mediumTf);
        bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        tmpRect = new RectF();
        tmpPath = new Path();
    }

    private static void ensureGhostPaths() {
        if (ghostBodyPath != null) return;
        Path body = new Path();
        body.moveTo(12f, 1.83f);
        body.cubicTo(6.94f, 1.83f, 2.84f, 5.96f, 2.84f, 11.06f);
        body.lineTo(2.84f, 20.82f);
        body.cubicTo(2.84f, 21.37f, 3.4f, 21.71f, 3.88f, 21.47f);
        body.lineTo(6.2f, 20.3f);
        body.cubicTo(7.77f, 19.51f, 9.67f, 19.97f, 10.73f, 21.38f);
        body.cubicTo(11.44f, 22.34f, 12.83f, 22.44f, 13.68f, 21.58f);
        body.lineTo(14.05f, 21.21f);
        body.cubicTo(15.37f, 19.88f, 17.43f, 19.63f, 19.05f, 20.6f);
        body.lineTo(20.35f, 21.39f);
        body.cubicTo(20.7f, 21.59f, 21.15f, 21.35f, 21.15f, 20.92f);
        body.lineTo(21.15f, 11.06f);
        body.cubicTo(21.15f, 5.96f, 17.05f, 1.83f, 12f, 1.83f);
        body.close();

        Path right = new Path();
        right.addCircle(15.5f, 11f, 1.5f, Path.Direction.CW);
        Path left = new Path();
        left.addCircle(8.5f, 11f, 1.5f, Path.Direction.CW);

        ghostBodyPath = body;
        ghostEyeRight = right;
        ghostEyeLeft = left;
    }
}
