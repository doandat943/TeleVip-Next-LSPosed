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
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pure bitmap, mesh gradient, and procedural pattern rendering pipeline used by
 * {@link ChatWallpaperEngine}.
 */
public final class WallpaperRenderer {

    private static final int RENDER_WIDTH = 540;
    private static final int RENDER_HEIGHT = 960;
    private static final int PATTERN_WIDTH = 720;
    private static final int PATTERN_HEIGHT = 1280;

    private static final class PreviewScratch {
        final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        final Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path tmpPath = new Path();

        PreviewScratch() {
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(2.4f);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            fillPaint.setStyle(Paint.Style.FILL);
        }
    }

    private static final ThreadLocal<PreviewScratch> PREVIEW_SCRATCH = new ThreadLocal<PreviewScratch>() {
        @Override
        protected PreviewScratch initialValue() {
            return new PreviewScratch();
        }
    };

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
        int acc = tokens != null ? tokens.accentSeed : 0;
        int sec = tokens != null ? tokens.accentSecondarySeed : 0;
        String packKey = (DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode) && pack != null) ? pack.id : "";
        return mode + "|" + isDark + "|" + amoled
                + "|" + Integer.toHexString(acc)
                + "|" + Integer.toHexString(sec)
                + "|" + packKey
                + "|" + imageVer;
    }

    /**
     * Pure-Java, unit-testable 4-stop ambient mesh palette resolver driven strictly by
     * {@code AccentColor} tokens and Light/Dark/AMOLED mode (independent of SurfaceMaterial).
     */
    public static int[] resolveGradientColors(ColorTokens tokens, boolean isDark, boolean amoled) {
        int acc = (tokens != null ? tokens.accentSeed : (isDark ? 0xFF60A5FA : 0xFF2563EB)) | 0xFF000000;
        int sec = (tokens != null ? tokens.accentSecondarySeed : (isDark ? 0xFFA78BFA : 0xFF7C3AED)) | 0xFF000000;

        if (isDark) {
            if (amoled) {
                return new int[]{
                        ContrastGuard.blend(0xFF000000, acc, 0.09f),
                        0xFF000000,
                        ContrastGuard.blend(0xFF000000, sec, 0.10f),
                        0xFF010204
                };
            }
            return new int[]{
                    ContrastGuard.blend(0xFF101520, acc, 0.22f),
                    ContrastGuard.blend(0xFF161A26, sec, 0.18f),
                    ContrastGuard.blend(0xFF0D111A, acc, 0.16f),
                    ContrastGuard.blend(0xFF1A1E2B, sec, 0.20f)
            };
        }

        return new int[]{
                ContrastGuard.blend(0xFFFAF9FC, acc, 0.12f),
                ContrastGuard.blend(0xFFFDF9FA, sec, 0.10f),
                ContrastGuard.blend(0xFFF6F8FC, acc, 0.09f),
                ContrastGuard.blend(0xFFF9F6FB, sec, 0.12f)
        };
    }

    /**
     * Draws a live miniature or banner preview using the exact same mesh gradient, procedural
     * pattern, and center-crop photo pipeline as real Telegram wallpapers.
     */
    public static void drawWallpaperPreview(
            Canvas canvas,
            int w,
            int h,
            String mode,
            Bitmap photo,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled,
            Paint bitmapPaint,
            Matrix matrix) {
        if (canvas == null || w <= 0 || h <= 0) return;
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode) && photo != null && !photo.isRecycled()) {
            drawCenterCroppedBitmap(canvas, photo, w, h, bitmapPaint, matrix);
            return;
        }
        int[] colors = resolveGradientColors(tokens, isDark, amoled);
        drawMeshGradient(canvas, w, h, colors, amoled);
        if (DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode)) {
            float scale = Math.max(0.34f, Math.min(0.72f, Math.min(w, h) / 480f));
            float alphaBoost = scale < 0.48f ? 2.2f : 1.65f;
            canvas.save();
            canvas.scale(scale, scale);
            drawProceduralPattern(
                    canvas,
                    Math.round(w / scale) + 16,
                    Math.round(h / scale) + 16,
                    tokens, pack, isDark, amoled, alphaBoost);
            canvas.restore();
        }
    }

    /** Decodes a compact preview bitmap bounded to {@code maxEdgePx} for Design Studio tiles/banners. */
    public static Bitmap decodePreviewPhoto(File file, int maxEdgePx) {
        if (file == null || !file.isFile() || file.length() == 0) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            int target = Math.max(120, maxEdgePx);
            while (maxDim / (sample * 2) >= target) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        } catch (Throwable ignored) {
            return null;
        }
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
        drawMeshGradient(canvas, w, h, colors, amoled);

        if (drawPattern) {
            drawProceduralPattern(canvas, w, h, tokens, pack, isDark, amoled, 1.0f);
        }
        return bmp;
    }

    /**
     * Pure-Java helper returning {@code {widthPx, heightPx, scaledDensity}} for rendering an
     * Atmosphere static backdrop bitmap that aligns proportionally with the dynamic overlay.
     */
    public static float[] computeAtmosphereBackdropMetrics(
            int displayW, int displayH, float displayDensity) {
        int w = RENDER_WIDTH;
        float aspect = (displayW > 0 && displayH > 0) ? (displayH / (float) displayW) : (16f / 9f);
        int h = Math.max(720, Math.min(1440, Math.round(w * aspect)));
        float scaledDensity = (displayW > 0 && displayDensity > 0f)
                ? (displayDensity * (w / (float) displayW))
                : 1.5f;
        return new float[]{w, h, scaledDensity};
    }

    /**
     * Renders {@code pack}'s opaque static scenic backdrop into a bitmap so Telegram's native
     * {@code backgroundView} and Liquid Glass blur sample the exact Atmosphere sky and horizon.
     */
    public static Bitmap buildAtmosphereBackdropBitmap(
            AtmospherePack pack,
            boolean light,
            int displayW,
            int displayH,
            float displayDensity) {
        if (pack == null || !pack.hasBackdrop()) return null;
        float[] metrics = computeAtmosphereBackdropMetrics(displayW, displayH, displayDensity);
        int w = Math.round(metrics[0]);
        int h = Math.round(metrics[1]);
        float d = metrics[2];
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        AmbientScene scene = pack.renderer.createBackdropScene(pack);
        try {
            scene.init(w, h, d, 1.0f, light, 0x42445250L ^ pack.id.hashCode());
            AtmosphereDrawContext drawCtx = new AtmosphereDrawContext();
            drawCtx.resetDefaults(1.0f);
            scene.drawStatic(canvas, w, h, d, light, drawCtx);
        } finally {
            scene.release();
        }
        bmp.setHasAlpha(false);
        return bmp;
    }

    /**
     * Downscales and applies a separable multi-pass box blur without RenderScript so main-screen
     * wallpaper blur renders fast at native refresh rate.
     */
    public static Bitmap blurBitmap(Bitmap src, int radiusDp) {
        return blurPreScaledBitmap(src, radiusDp, 1);
    }

    static int resolveBlurScaleDiv(int radiusDp) {
        int radius = Math.max(1, Math.min(25, radiusDp));
        return radius >= 14 ? 4 : (radius >= 6 ? 3 : 2);
    }

    static Bitmap blurPreScaledBitmap(Bitmap src, int radiusDp, int preScaleDiv) {
        if (src == null || src.isRecycled() || radiusDp <= 0) return src;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 2 || h <= 2) return src;
        try {
            int radius = Math.max(1, Math.min(25, radiusDp));
            int fullDiv = resolveBlurScaleDiv(radius);
            int appliedPre = Math.max(1, preScaleDiv);
            int scaleDiv = Math.max(1, Math.round(fullDiv / (float) appliedPre));
            int bw = scaleDiv > 1 ? Math.max(8, w / scaleDiv) : w;
            int bh = scaleDiv > 1 ? Math.max(8, h / scaleDiv) : h;
            Bitmap work = scaleDiv > 1 ? Bitmap.createScaledBitmap(src, bw, bh, true) : src;
            if (work.getConfig() != Bitmap.Config.ARGB_8888 || !work.isMutable()) {
                Bitmap copy = work.copy(Bitmap.Config.ARGB_8888, true);
                if (work != src) work.recycle();
                work = copy;
            }
            if (work == null) return src;

            int effectiveDiv = Math.max(1, appliedPre * scaleDiv);
            int r = Math.max(1, Math.round(radius / (float) effectiveDiv) + 1);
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

    static int[] computeNativeCaptureSize(int viewW, int viewH, int displayW, int displayH) {
        int rawW = viewW > 0 ? viewW : (displayW > 0 ? displayW : 720);
        int rawH = viewH > 0 ? viewH : (displayH > 0 ? displayH : 1600);
        int rawShort = Math.min(rawW, rawH);
        int rawLong = Math.max(rawW, rawH);
        float scale = Math.min(1f, Math.min(720f / rawShort, 1600f / rawLong));
        int w = Math.max(256, Math.round(rawW * scale));
        int h = Math.max(256, Math.round(rawH * scale));
        return new int[]{w, h};
    }

    static int[] computeNativeBlurCaptureSize(int viewW, int viewH, int displayW, int displayH, int blurRadius) {
        int[] base = computeNativeCaptureSize(viewW, viewH, displayW, displayH);
        int preDiv = resolveBlurScaleDiv(blurRadius);
        return new int[]{
                Math.max(180, Math.round(base[0] / (float) preDiv)),
                Math.max(180, Math.round(base[1] / (float) preDiv))
        };
    }

    static Bitmap rasterizeBitmapForBlur(Bitmap src, int targetW, int targetH) {
        if (src == null || src.isRecycled() || targetW <= 0 || targetH <= 0) return null;
        Bitmap softwareCopy = null;
        try {
            Bitmap drawSrc = src;
            if (src.getConfig() == Bitmap.Config.HARDWARE) {
                softwareCopy = src.copy(Bitmap.Config.ARGB_8888, false);
                if (softwareCopy == null || softwareCopy.isRecycled()) {
                    return null;
                }
                drawSrc = softwareCopy;
            }
            int bw = drawSrc.getWidth();
            int bh = drawSrc.getHeight();
            if (bw <= 0 || bh <= 0) return null;
            Bitmap out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            Matrix matrix = new Matrix();
            drawCenterCroppedBitmap(canvas, drawSrc, targetW, targetH, bmpPaint, matrix);
            return out;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        } finally {
            if (softwareCopy != null && !softwareCopy.isRecycled()) {
                softwareCopy.recycle();
            }
        }
    }

    static Bitmap rasterizeNativeWallpaperDrawable(Drawable nativeWp, int targetW, int targetH) {
        if (nativeWp == null || targetW <= 0 || targetH <= 0) return null;
        try {
            if (nativeWp instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) nativeWp).getBitmap();
                Bitmap out = rasterizeBitmapForBlur(src, targetW, targetH);
                if (out != null) {
                    return out;
                }
            }

            if (!MainThread.isMainThread()) {
                return null;
            }
            Bitmap out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Rect prevBounds = new Rect(nativeWp.getBounds());
            try {
                nativeWp.setBounds(0, 0, targetW, targetH);
                nativeWp.draw(canvas);
            } finally {
                nativeWp.setBounds(prevBounds);
            }
            return out;
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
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

    private static void drawMeshGradient(Canvas canvas, int w, int h, int[] c, boolean amoled) {
        PreviewScratch sc = PREVIEW_SCRATCH.get();
        Paint basePaint = sc.basePaint;
        basePaint.setShader(new LinearGradient(
                0f, 0f, w, h,
                new int[]{c[0], c[1], c[2]},
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, basePaint);
        basePaint.setShader(null);

        if (amoled) return;

        Paint orbPaint = sc.orbPaint;
        orbPaint.setShader(new RadialGradient(
                w * 0.86f, h * 0.16f, Math.max(w, h) * 0.62f,
                ContrastGuard.withAlpha(c[3], 140),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, orbPaint);

        orbPaint.setShader(new RadialGradient(
                w * 0.14f, h * 0.78f, Math.max(w, h) * 0.64f,
                ContrastGuard.withAlpha(c[0], 112),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, orbPaint);
        orbPaint.setShader(null);
    }

    private static void drawProceduralPattern(
            Canvas canvas,
            int w,
            int h,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled,
            float alphaBoost) {
        int acc = (tokens != null ? tokens.accentSeed : (isDark ? 0xFF60A5FA : 0xFF2563EB)) | 0xFF000000;
        int sec = (tokens != null ? tokens.accentSecondarySeed : (isDark ? 0xFFA78BFA : 0xFF7C3AED)) | 0xFF000000;
        int motifColor = isDark
                ? ContrastGuard.blend(0xFFFFFFFF, acc, 0.35f)
                : ContrastGuard.blend(acc, 0xFFFFFFFF, 0.28f);
        int secondaryColor = isDark
                ? ContrastGuard.blend(0xFFFFFFFF, sec, 0.40f)
                : ContrastGuard.blend(sec, 0xFFFFFFFF, 0.28f);

        int baseStroke = amoled ? 26 : (isDark ? 32 : 22);
        int baseFill = amoled ? 16 : (isDark ? 20 : 14);
        int strokeAlpha = Math.min(110, Math.round(baseStroke * alphaBoost));
        int fillAlpha = Math.min(72, Math.round(baseFill * alphaBoost));

        PreviewScratch sc = PREVIEW_SCRATCH.get();
        Paint stroke = sc.strokePaint;
        Paint fill = sc.fillPaint;
        Path tmpPath = sc.tmpPath;
        boolean activePack = (pack != null && pack.isActive());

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

                if (activePack) {
                    pack.renderer.drawWallpaperMotif(canvas, alt, stroke, fill, tmpPath);
                } else if (alt) {
                    drawSparkleMotif(canvas, stroke, fill, tmpPath);
                } else {
                    drawBubbleRingMotif(canvas, stroke, fill);
                }
                canvas.restore();
            }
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
