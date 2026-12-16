package com.magiii.televipnext.features.ui.wallpaper;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pure bitmap/gradient/pattern rendering pipeline shared by {@link ChatWallpaperEngine},
 * {@link MainWallpaperEngine}, and {@code .attheme} export.
 */
public final class WallpaperRenderer {

    private static final int RENDER_WIDTH = 540;
    private static final int RENDER_HEIGHT = 960;
    private static final int PATTERN_WIDTH = 720;
    private static final int PATTERN_HEIGHT = 1280;

    private static final ExecutorService RENDER_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-WallpaperRender");
        t.setDaemon(true);
        return t;
    });

    private WallpaperRenderer() {}

    public static ExecutorService executor() {
        return RENDER_EXECUTOR;
    }

    public static String buildCacheKey(
            String mode, boolean isDark, boolean amoled, ColorTokens tokens, AtmospherePack pack, long imageVer) {
        return mode + "|" + isDark + "|" + amoled
                + "|" + tokens.material.slug
                + "|" + Integer.toHexString(tokens.accentBlue)
                + "|" + Integer.toHexString(tokens.accentSecondary)
                + "|" + (pack != null ? pack.id : "")
                + "|" + imageVer;
    }

    /**
     * Pure-Java, unit-testable 4-stop ambient mesh palette resolver for both runtime rendering
     * and native Telegram {@code .attheme} export ({@code chat_wallpaper*} keys).
     */
    public static int[] resolveGradientColors(ColorTokens tokens, boolean isDark, boolean amoled) {
        int acc = (tokens != null ? tokens.accentBlue : (isDark ? 0xFF60A5FA : 0xFF2563EB)) | 0xFF000000;
        int sec = (tokens != null ? tokens.accentSecondary : (isDark ? 0xFFA78BFA : 0xFF7C3AED)) | 0xFF000000;
        int glow1 = (tokens != null && tokens.glowPrimary != 0) ? (tokens.glowPrimary | 0xFF000000) : acc;
        int glow2 = (tokens != null && tokens.glowSecondary != 0) ? (tokens.glowSecondary | 0xFF000000) : sec;
        SurfaceMaterial mat = tokens != null ? tokens.material : SurfaceMaterial.CLEAN;

        if (isDark) {
            if (amoled) {
                int c0 = ContrastGuard.blend(0xFF000000, acc, 0.09f);
                int c1 = 0xFF000000;
                int c2 = ContrastGuard.blend(0xFF000000, sec, 0.10f);
                int c3 = 0xFF010204;
                return new int[]{c0, c1, c2, c3};
            }
            switch (mat) {
                case NEON_AURORA:
                    return new int[]{
                            ContrastGuard.blend(0xFF0B0820, glow1, 0.28f),
                            ContrastGuard.blend(0xFF140B2E, sec, 0.26f),
                            ContrastGuard.blend(0xFF0A1026, acc, 0.24f),
                            ContrastGuard.blend(0xFF190C2C, glow2, 0.30f)
                    };
                case FROSTED_GLASS:
                    return new int[]{
                            ContrastGuard.blend(0xFF0B1424, glow1, 0.22f),
                            ContrastGuard.blend(0xFF0E1B30, acc, 0.20f),
                            ContrastGuard.blend(0xFF0A1220, sec, 0.18f),
                            ContrastGuard.blend(0xFF122138, glow2, 0.22f)
                    };
                case MATERIAL_YOU:
                    return new int[]{
                            ContrastGuard.blend(0xFF101520, acc, 0.22f),
                            ContrastGuard.blend(0xFF161A26, sec, 0.18f),
                            ContrastGuard.blend(0xFF0D111A, acc, 0.15f),
                            ContrastGuard.blend(0xFF1A1E2B, glow2, 0.20f)
                    };
                case CLEAN:
                default:
                    return new int[]{
                            ContrastGuard.blend(0xFF121822, acc, 0.14f),
                            ContrastGuard.blend(0xFF151C28, sec, 0.12f),
                            ContrastGuard.blend(0xFF0E131B, acc, 0.10f),
                            ContrastGuard.blend(0xFF171E2A, sec, 0.14f)
                    };
            }
        }

        switch (mat) {
            case NEON_AURORA:
                return new int[]{
                        ContrastGuard.blend(0xFFF9F4FF, glow1, 0.18f),
                        ContrastGuard.blend(0xFFFFF4FB, sec, 0.16f),
                        ContrastGuard.blend(0xFFF2F8FF, acc, 0.16f),
                        ContrastGuard.blend(0xFFFAF1FF, glow2, 0.18f)
                };
            case FROSTED_GLASS:
                return new int[]{
                        ContrastGuard.blend(0xFFF5FAFF, glow1, 0.15f),
                        ContrastGuard.blend(0xFFF1F7FE, acc, 0.13f),
                        ContrastGuard.blend(0xFFF8F4FF, sec, 0.12f),
                        ContrastGuard.blend(0xFFEFF6FD, glow2, 0.15f)
                };
            case MATERIAL_YOU:
                return new int[]{
                        ContrastGuard.blend(0xFFFAF9FC, acc, 0.12f),
                        ContrastGuard.blend(0xFFFDF9FA, sec, 0.10f),
                        ContrastGuard.blend(0xFFF6F8FC, acc, 0.09f),
                        ContrastGuard.blend(0xFFF9F6FB, glow2, 0.12f)
                };
            case CLEAN:
            default:
                return new int[]{
                        ContrastGuard.blend(0xFFF7F9FC, acc, 0.09f),
                        ContrastGuard.blend(0xFFF9F8FC, sec, 0.08f),
                        ContrastGuard.blend(0xFFF3F6FB, acc, 0.08f),
                        ContrastGuard.blend(0xFFF7F5FB, sec, 0.09f)
                };
        }
    }

    /**
     * Pure-Java, unit-testable ARGB resolver for the 3 overlapping radial mesh orbs painted in
     * {@link #drawMeshGradient}. Light mode lifts WCAG-dark accents into airy pastels so light
     * wallpapers stay luminous instead of picking up a dark tint veil.
     */
    public static int[] resolveMeshOrbColors(int[] baseStops, ColorTokens tokens, boolean isDark, boolean amoled) {
        int fallback0 = (baseStops != null && baseStops.length > 0) ? (baseStops[0] | 0xFF000000) : 0xFFF7F9FC;
        int fallback3 = (baseStops != null && baseStops.length > 3) ? (baseStops[3] | 0xFF000000) : fallback0;
        int rawGlow1 = (tokens != null && tokens.glowPrimary != 0) ? (tokens.glowPrimary | 0xFF000000) : fallback0;
        int rawGlow2 = (tokens != null && tokens.glowSecondary != 0) ? (tokens.glowSecondary | 0xFF000000) : fallback3;

        if (isDark) {
            int a1 = amoled ? 26 : 76;
            int a2 = amoled ? 22 : 64;
            int a3 = amoled ? 16 : 52;
            return new int[]{
                    ContrastGuard.withAlpha(rawGlow1, a1),
                    ContrastGuard.withAlpha(rawGlow2, a2),
                    ContrastGuard.withAlpha(fallback3, a3)
            };
        }

        SurfaceMaterial mat = tokens != null ? tokens.material : SurfaceMaterial.CLEAN;
        float mix1;
        float mix2;
        switch (mat) {
            case NEON_AURORA:
                mix1 = 0.34f;
                mix2 = 0.30f;
                break;
            case FROSTED_GLASS:
                mix1 = 0.28f;
                mix2 = 0.24f;
                break;
            case MATERIAL_YOU:
                mix1 = 0.24f;
                mix2 = 0.20f;
                break;
            case CLEAN:
            default:
                mix1 = 0.18f;
                mix2 = 0.16f;
                break;
        }
        int lightOrb1 = ContrastGuard.blend(0xFFFFFFFF, rawGlow1, mix1);
        int lightOrb2 = ContrastGuard.blend(0xFFFFFFFF, rawGlow2, mix2);
        int lightOrb3 = ContrastGuard.blend(0xFFFFFFFF, fallback3, 0.45f);
        return new int[]{
                ContrastGuard.withAlpha(lightOrb1, 76),
                ContrastGuard.withAlpha(lightOrb2, 64),
                ContrastGuard.withAlpha(lightOrb3, 48)
        };
    }

    public static Bitmap buildWallpaperBitmap(
            String mode,
            File customFile,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled) {
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) {
            if (customFile != null && customFile.isFile() && customFile.length() > 0) {
                Bitmap photo = BitmapFactory.decodeFile(customFile.getAbsolutePath());
                if (photo != null) {
                    return photo;
                }
            }
        }

        boolean drawPattern = DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode);
        int w = drawPattern ? PATTERN_WIDTH : RENDER_WIDTH;
        int h = drawPattern ? PATTERN_HEIGHT : RENDER_HEIGHT;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        int[] colors = resolveGradientColors(tokens, isDark, amoled);
        drawMeshGradient(canvas, w, h, colors, tokens, isDark, amoled);

        if (drawPattern) {
            drawProceduralPattern(canvas, w, h, tokens, pack, isDark, amoled);
        }
        return bmp;
    }

    /**
     * Downscales and applies a separable multi-pass box blur without RenderScript so main-screen
     * wallpaper blur renders fast at 60fps.
     */
    public static Bitmap blurBitmap(Bitmap src, int radiusDp) {
        if (src == null || src.isRecycled() || radiusDp <= 0) return src;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 2 || h <= 2) return src;
        try {
            int radius = Math.max(1, Math.min(25, radiusDp));
            int scaleDiv = radius >= 14 ? 4 : (radius >= 6 ? 3 : 2);
            int bw = Math.max(8, w / scaleDiv);
            int bh = Math.max(8, h / scaleDiv);
            Bitmap work = Bitmap.createScaledBitmap(src, bw, bh, true);
            if (work.getConfig() != Bitmap.Config.ARGB_8888 || !work.isMutable()) {
                Bitmap copy = work.copy(Bitmap.Config.ARGB_8888, true);
                if (work != src) work.recycle();
                work = copy;
            }
            if (work == null) return src;

            int r = Math.max(1, Math.round(radius / (float) scaleDiv) + 1);
            int[] pixels = new int[bw * bh];
            int[] tmp = new int[bw * bh];
            work.getPixels(pixels, 0, bw, 0, 0, bw, bh);
            boxBlurPass(pixels, tmp, bw, bh, r);
            boxBlurPass(pixels, tmp, bw, bh, Math.max(1, r - 1));
            boxBlurPass(pixels, tmp, bw, bh, Math.max(1, r - 1));
            work.setPixels(pixels, 0, bw, 0, 0, bw, bh);
            return work;
        } catch (Throwable ignored) {
            return src;
        }
    }

    public static void drawCenterCroppedBitmap(
            Canvas canvas, Bitmap bitmap, int targetW, int targetH, Paint bitmapPaint, Matrix matrix) {
        if (canvas == null || bitmap == null || bitmap.isRecycled() || targetW <= 0 || targetH <= 0) return;
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        if (bw <= 0 || bh <= 0) return;
        float scale = Math.max(targetW / (float) bw, targetH / (float) bh);
        float dx = (targetW - bw * scale) * 0.5f;
        float dy = (targetH - bh * scale) * 0.5f;
        matrix.reset();
        matrix.setScale(scale, scale);
        matrix.postTranslate(dx, dy);
        canvas.drawBitmap(bitmap, matrix, bitmapPaint);
    }

    private static void boxBlurPass(int[] pixels, int[] tmp, int w, int h, int radius) {
        int window = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int rSum = 0, gSum = 0, bSum = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                int p = pixels[row + Math.max(0, Math.min(w - 1, dx))];
                rSum += (p >> 16) & 0xFF;
                gSum += (p >> 8) & 0xFF;
                bSum += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                tmp[row + x] = 0xFF000000 | ((rSum / window) << 16) | ((gSum / window) << 8) | (bSum / window);
                int outX = Math.max(0, x - radius);
                int inX = Math.min(w - 1, x + radius + 1);
                int pOut = pixels[row + outX];
                int pIn = pixels[row + inX];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int dy = -radius; dy <= radius; dy++) {
                int p = tmp[Math.max(0, Math.min(h - 1, dy)) * w + x];
                rSum += (p >> 16) & 0xFF;
                gSum += (p >> 8) & 0xFF;
                bSum += p & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                pixels[y * w + x] = 0xFF000000 | ((rSum / window) << 16) | ((gSum / window) << 8) | (bSum / window);
                int outY = Math.max(0, y - radius);
                int inY = Math.min(h - 1, y + radius + 1);
                int pOut = tmp[outY * w + x];
                int pIn = tmp[inY * w + x];
                rSum += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                gSum += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                bSum += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    private static void drawMeshGradient(
            Canvas canvas,
            int w,
            int h,
            int[] c,
            ColorTokens tokens,
            boolean isDark,
            boolean amoled) {
        Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        basePaint.setShader(new LinearGradient(
                0f, 0f, w, h,
                new int[]{c[0], c[1], c[2]},
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, basePaint);

        Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int[] orbs = resolveMeshOrbColors(c, tokens, isDark, amoled);

        orbPaint.setShader(new RadialGradient(
                w * 0.86f, h * 0.16f, Math.max(w, h) * 0.62f,
                orbs[0],
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, orbPaint);

        orbPaint.setShader(new RadialGradient(
                w * 0.14f, h * 0.78f, Math.max(w, h) * 0.64f,
                orbs[1],
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, orbPaint);

        orbPaint.setShader(new RadialGradient(
                w * 0.52f, h * 0.46f, Math.max(w, h) * 0.50f,
                orbs[2],
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, orbPaint);
    }

    private static void drawProceduralPattern(
            Canvas canvas,
            int w,
            int h,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled) {
        int motifColor = isDark
                ? ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.35f)
                : ContrastGuard.blend(tokens.accentBlue, tokens.accentSecondary, 0.35f);
        int secondaryColor = isDark
                ? ContrastGuard.blend(0xFFFFFFFF, tokens.accentSecondary, 0.40f)
                : tokens.accentSecondary;

        int strokeAlpha = amoled ? 26 : (isDark ? 32 : 28);
        int fillAlpha = amoled ? 16 : (isDark ? 20 : 18);

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2.4f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);

        String packId = (pack != null && pack.isActive()) ? pack.id : AtmospherePacks.ID_NONE;
        Path tmpPath = new Path();

        int cell = 128;
        int cols = (w / cell) + 2;
        int rows = (h / cell) + 2;

        for (int r = 0; r < rows; r++) {
            float offsetX = (r % 2 == 0) ? 0f : cell * 0.5f;
            for (int c = 0; c < cols; c++) {
                float cx = c * cell + offsetX;
                float cy = r * cell + 36f;
                int seed = (r * 31 + c * 17) & 0xFF;
                float angle = ((seed % 7) - 3) * 11f;
                float scale = 0.82f + (seed % 4) * 0.11f;
                boolean alt = ((r + c) & 1) == 1;

                stroke.setColor(ContrastGuard.withAlpha(alt ? secondaryColor : motifColor, strokeAlpha));
                fill.setColor(ContrastGuard.withAlpha(alt ? motifColor : secondaryColor, fillAlpha));

                canvas.save();
                canvas.translate(cx, cy);
                canvas.rotate(angle);
                canvas.scale(scale, scale);

                switch (packId) {
                    case AtmospherePacks.ID_VIETNAM_NON_LA:
                        if (alt) drawLotusMotif(canvas, stroke, fill, tmpPath);
                        else drawNonLaMotif(canvas, stroke, fill, tmpPath);
                        break;
                    case AtmospherePacks.ID_JAPAN_SAKURA:
                    case AtmospherePacks.ID_TET:
                        if (alt) drawBlossomMotif(canvas, stroke, fill, tmpPath);
                        else drawSparkleMotif(canvas, stroke, fill, tmpPath);
                        break;
                    case AtmospherePacks.ID_CHRISTMAS:
                        if (alt) drawSnowflakeMotif(canvas, stroke);
                        else drawSparkleMotif(canvas, stroke, fill, tmpPath);
                        break;
                    case AtmospherePacks.ID_MID_AUTUMN:
                    case AtmospherePacks.ID_HALLOWEEN:
                        if (alt) drawCrescentMotif(canvas, stroke, fill, tmpPath);
                        else drawSparkleMotif(canvas, stroke, fill, tmpPath);
                        break;
                    case AtmospherePacks.ID_KOREA_AUTUMN:
                        if (alt) drawLeafMotif(canvas, stroke, fill, tmpPath);
                        else drawSparkleMotif(canvas, stroke, fill, tmpPath);
                        break;
                    case AtmospherePacks.ID_NEW_YEAR_FIREWORKS:
                        drawFireworkMotif(canvas, stroke, fill);
                        break;
                    default:
                        if (alt) drawSparkleMotif(canvas, stroke, fill, tmpPath);
                        else drawBubbleRingMotif(canvas, stroke, fill);
                        break;
                }
                canvas.restore();
            }
        }
    }

    private static void drawNonLaMotif(Canvas c, Paint stroke, Paint fill, Path hat) {
        hat.reset();
        hat.moveTo(0f, -15f);
        hat.lineTo(24f, 11f);
        hat.quadTo(0f, 17f, -24f, 11f);
        hat.close();
        c.drawPath(hat, fill);
        c.drawPath(hat, stroke);
        c.drawLine(-14f, 0f, 14f, 0f, stroke);
    }

    private static void drawLotusMotif(Canvas c, Paint stroke, Paint fill, Path p) {
        for (int i = -1; i <= 1; i++) {
            c.save();
            c.rotate(i * 28f);
            p.reset();
            p.moveTo(0f, 12f);
            p.quadTo(11f, -2f, 0f, -18f);
            p.quadTo(-11f, -2f, 0f, 12f);
            c.drawPath(p, fill);
            c.drawPath(p, stroke);
            c.restore();
        }
    }

    private static void drawBlossomMotif(Canvas c, Paint stroke, Paint fill, Path p) {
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
    }

    private static void drawSnowflakeMotif(Canvas c, Paint stroke) {
        for (int i = 0; i < 6; i++) {
            c.save();
            c.rotate(i * 60f);
            c.drawLine(0f, 0f, 0f, -20f, stroke);
            c.drawLine(0f, -12f, -5f, -16f, stroke);
            c.drawLine(0f, -12f, 5f, -16f, stroke);
            c.restore();
        }
    }

    private static void drawCrescentMotif(Canvas c, Paint stroke, Paint fill, Path p) {
        p.reset();
        p.moveTo(6f, -17f);
        p.cubicTo(-12f, -16f, -14f, 14f, 8f, 16f);
        p.cubicTo(-3f, 10f, -3f, -10f, 6f, -17f);
        p.close();
        c.drawPath(p, fill);
        c.drawPath(p, stroke);
    }

    private static void drawLeafMotif(Canvas c, Paint stroke, Paint fill, Path p) {
        p.reset();
        p.moveTo(0f, -20f);
        p.quadTo(16f, -4f, 0f, 16f);
        p.quadTo(-16f, -4f, 0f, -20f);
        c.drawPath(p, fill);
        c.drawPath(p, stroke);
        c.drawLine(0f, -14f, 0f, 20f, stroke);
    }

    private static void drawFireworkMotif(Canvas c, Paint stroke, Paint fill) {
        for (int i = 0; i < 8; i++) {
            c.save();
            c.rotate(i * 45f);
            c.drawLine(0f, -6f, 0f, -19f, stroke);
            c.drawCircle(0f, -22f, 2.2f, fill);
            c.restore();
        }
    }

    private static void drawSparkleMotif(Canvas c, Paint stroke, Paint fill, Path p) {
        p.reset();
        p.moveTo(0f, -17f);
        p.quadTo(2f, -2f, 17f, 0f);
        p.quadTo(2f, 2f, 0f, 17f);
        p.quadTo(-2f, 2f, -17f, 0f);
        p.quadTo(-2f, -2f, 0f, -17f);
        p.close();
        c.drawPath(p, fill);
        c.drawPath(p, stroke);
    }

    private static void drawBubbleRingMotif(Canvas c, Paint stroke, Paint fill) {
        c.drawCircle(0f, 0f, 14f, fill);
        c.drawCircle(0f, 0f, 14f, stroke);
        c.drawCircle(16f, -12f, 5.5f, stroke);
    }
}
