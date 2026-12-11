package com.magiii.televipnext.features.ui;

import android.content.Context;
import android.content.res.Resources;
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
import android.graphics.drawable.BitmapDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Native Telegram Chat Wallpaper Replacement Engine.
 * <p>
 * Hooks {@code Theme.getCachedWallpaper()} and {@code Theme.getCachedWallpaperNonBlocking()}
 * (19/19 APKs verified) to return a cached {@link BitmapDrawable} synthesized directly from
 * TeleVip Next's active 3-Axis Design System (ambient 4-corner mesh gradient, procedural cultural /
 * geometric pattern, or user-chosen gallery photo). Because the drawable feeds Telegram's own
 * {@code SizeNotifierFrameLayout.backgroundView}, Telegram 13.4+ Liquid Glass chat headers, pinned
 * message bars, composer pills, and service-message pill colors all adapt &amp; blur against the
 * replaced wallpaper natively at full frame rate.
 */
public final class ChatWallpaperEngine {

    private static final String CUSTOM_WALLPAPER_FILE = "televipnext_chat_wallpaper.webp";
    private static final int MAX_CUSTOM_PHOTO_EDGE = 1440;
    private static final int RENDER_WIDTH = 540;
    private static final int RENDER_HEIGHT = 960;
    private static final int PATTERN_WIDTH = 720;
    private static final int PATTERN_HEIGHT = 1280;

    private static final Object CACHE_LOCK = new Object();
    private static final ExecutorService RENDER_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-WallpaperRender");
        t.setDaemon(true);
        return t;
    });
    private static volatile Handler mainHandler;
    private static volatile boolean initialized = false;
    private static String cachedKey = "";
    private static boolean cachedIsDark = false;
    private static Bitmap cachedBitmap = null;
    private static BitmapDrawable cachedDrawable = null;
    private static String inFlightKey = "";

    private ChatWallpaperEngine() {}

    public static void init() {
        if (initialized) return;
        synchronized (ChatWallpaperEngine.class) {
            if (initialized) return;
            initialized = true;
        }
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return;

            hookWallpaperGetter(themeCls, "getCachedWallpaper");
            hookWallpaperGetter(themeCls, "getCachedWallpaperNonBlocking");
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookWallpaperGetter(Class<?> themeCls, String logicalName) {
        String mapped = Obfuscate.getMethodName("Theme", logicalName);
        Method m = ReflectHelper.findMethodExactIfExists(themeCls, mapped);
        if (m == null && !logicalName.equals(mapped)) {
            m = ReflectHelper.findMethodExactIfExists(themeCls, logicalName);
        }
        if (m == null || !Modifier.isStatic(m.getModifiers())) return;

        final boolean isNonBlocking = "getCachedWallpaperNonBlocking".equals(logicalName);
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                DesignConfig.State st = DesignConfig.getState();
                if (!isCustomWallpaperModeActive(st)) return;
                try {
                    BitmapDrawable hit = peekWarmDrawable(st, !Theme.isLight());
                    if (hit != null) {
                        param.setResult(hit);
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                DesignConfig.State st = DesignConfig.getState();
                if (!isCustomWallpaperModeActive(st)) return;
                try {
                    boolean isDark = !Theme.isLight();
                    boolean allowBlocking = !isNonBlocking && Looper.myLooper() != Looper.getMainLooper();
                    BitmapDrawable replacement = resolveWallpaperDrawable(st, isDark, allowBlocking);
                    if (replacement != null && param.getResult() != replacement) {
                        param.setResult(replacement);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    public static boolean isCustomWallpaperModeActive(DesignConfig.State st) {
        if (st == null) return false;
        String mode = DesignConfig.normalizeWallpaperMode(st.telegramChatWallpaperMode);
        return !DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode);
    }

    /**
     * Pure-Java, unit-testable 4-stop ambient mesh palette resolver for both runtime rendering
     * and native Telegram {@code .attheme} export ({@code chat_wallpaper*} keys).
     */
    public static int[] resolveGradientColors(ColorTokens tokens, boolean isDark, boolean amoled) {
        int acc = tokens != null ? tokens.accentBlue : (isDark ? 0xFF60A5FA : 0xFF2563EB);
        int sec = tokens != null ? tokens.accentSecondary : (isDark ? 0xFFA78BFA : 0xFF7C3AED);
        int glow1 = (tokens != null && tokens.glowPrimary != 0) ? tokens.glowPrimary : acc;
        int glow2 = (tokens != null && tokens.glowSecondary != 0) ? tokens.glowSecondary : sec;
        SurfaceMaterial mat = tokens != null ? tokens.material : SurfaceMaterial.CLEAN;

        if (isDark) {
            if (amoled) {
                int c0 = ContrastGuard.blend(0xFF000000, acc, 0.14f);
                int c1 = 0xFF020306;
                int c2 = ContrastGuard.blend(0xFF000000, sec, 0.16f);
                int c3 = 0xFF04050A;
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
                case LIQUID_GLASS:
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

        // Light mode — airy, luminous, low-glare editorial mesh so bubbles pop with clean contrast
        switch (mat) {
            case NEON_AURORA:
                return new int[]{
                        ContrastGuard.blend(0xFFF7F2FF, glow1, 0.24f),
                        ContrastGuard.blend(0xFFFEF1FA, sec, 0.22f),
                        ContrastGuard.blend(0xFFF0F6FF, acc, 0.22f),
                        ContrastGuard.blend(0xFFF8EEFF, glow2, 0.25f)
                };
            case LIQUID_GLASS:
                return new int[]{
                        ContrastGuard.blend(0xFFF2F8FF, glow1, 0.20f),
                        ContrastGuard.blend(0xFFEDF4FD, acc, 0.18f),
                        ContrastGuard.blend(0xFFF6F2FF, sec, 0.16f),
                        ContrastGuard.blend(0xFFEAF3FC, glow2, 0.20f)
                };
            case MATERIAL_YOU:
                return new int[]{
                        ContrastGuard.blend(0xFFF6F4F9, acc, 0.18f),
                        ContrastGuard.blend(0xFFF9F4F7, sec, 0.16f),
                        ContrastGuard.blend(0xFFF1F5FA, acc, 0.14f),
                        ContrastGuard.blend(0xFFF5F1F8, glow2, 0.18f)
                };
            case CLEAN:
            default:
                return new int[]{
                        ContrastGuard.blend(0xFFF4F6FA, acc, 0.12f),
                        ContrastGuard.blend(0xFFF7F5FA, sec, 0.10f),
                        ContrastGuard.blend(0xFFEFF3F8, acc, 0.10f),
                        ContrastGuard.blend(0xFFF4F2F8, sec, 0.12f)
                };
        }
    }

    public static void invalidateCache() {
        synchronized (CACHE_LOCK) {
            cachedKey = "";
            cachedBitmap = null;
            cachedDrawable = null;
            inFlightKey = "";
        }
    }

    public static File getCustomWallpaperFile(Context ctx) {
        Context app = resolveContext(ctx);
        if (app == null) return null;
        return new File(app.getFilesDir(), CUSTOM_WALLPAPER_FILE);
    }

    public static boolean hasCustomWallpaper(Context ctx) {
        File f = getCustomWallpaperFile(ctx);
        return f != null && f.isFile() && f.length() > 0;
    }

    /**
     * Decodes a gallery photo safely with {@code inSampleSize}, applies EXIF orientation rotation,
     * scales to &lt;= 1440px edge, and saves atomically as compressed WebP into app-private storage
     * (cleaning up any temporary file on failure without deleting an existing wallpaper first).
     */
    public static boolean saveCustomWallpaperFromUri(Context ctx, Uri uri) {
        Context app = resolveContext(ctx);
        if (app == null || uri == null) return false;
        Bitmap decoded = null;
        Bitmap oriented = null;
        Bitmap scaled = null;
        File tmp = null;
        try {
            int exifOrientation = readExifOrientation(app, uri);

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = app.getContentResolver().openInputStream(uri)) {
                if (is == null) return false;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false;

            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > MAX_CUSTOM_PHOTO_EDGE * 2) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream is = app.getContentResolver().openInputStream(uri)) {
                if (is == null) return false;
                decoded = BitmapFactory.decodeStream(is, null, opts);
            }
            if (decoded == null) return false;

            oriented = applyExifOrientation(decoded, exifOrientation);

            int w = oriented.getWidth();
            int h = oriented.getHeight();
            if (w > MAX_CUSTOM_PHOTO_EDGE || h > MAX_CUSTOM_PHOTO_EDGE) {
                float ratio = Math.min((float) MAX_CUSTOM_PHOTO_EDGE / w, (float) MAX_CUSTOM_PHOTO_EDGE / h);
                int nw = Math.max(1, Math.round(w * ratio));
                int nh = Math.max(1, Math.round(h * ratio));
                scaled = Bitmap.createScaledBitmap(oriented, nw, nh, true);
            } else {
                scaled = oriented;
            }

            File outFile = getCustomWallpaperFile(app);
            if (outFile == null) return false;
            tmp = new File(outFile.getParentFile(), CUSTOM_WALLPAPER_FILE + ".tmp");
            Bitmap.CompressFormat fmt = Build.VERSION.SDK_INT >= 30
                    ? Bitmap.CompressFormat.WEBP_LOSSY
                    : Bitmap.CompressFormat.WEBP;
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                if (!scaled.compress(fmt, 86, fos)) {
                    return false;
                }
                fos.flush();
            }
            // Atomic POSIX rename replaces outFile without destroying it on compress failure.
            if (!tmp.renameTo(outFile)) {
                if (!outFile.exists() || !outFile.delete() || !tmp.renameTo(outFile)) {
                    return false;
                }
            }
            invalidateCache();
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        } finally {
            if (tmp != null && tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
            if (scaled != null && scaled != oriented && scaled != decoded && !scaled.isRecycled()) {
                scaled.recycle();
            }
            if (oriented != null && oriented != decoded && !oriented.isRecycled()) {
                oriented.recycle();
            }
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
        }
    }

    private static int readExifOrientation(Context app, Uri uri) {
        if (Build.VERSION.SDK_INT < 24) return ExifInterface.ORIENTATION_NORMAL;
        try (InputStream is = app.getContentResolver().openInputStream(uri)) {
            if (is == null) return ExifInterface.ORIENTATION_NORMAL;
            ExifInterface exif = new ExifInterface(is);
            return exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Throwable ignored) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    private static Bitmap applyExifOrientation(Bitmap src, int orientation) {
        if (src == null || orientation == ExifInterface.ORIENTATION_NORMAL
                || orientation == ExifInterface.ORIENTATION_UNDEFINED) {
            return src;
        }
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.setScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                m.setRotate(180f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.setRotate(180f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.setRotate(90f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                m.setRotate(90f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.setRotate(-90f);
                m.postScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                m.setRotate(-90f);
                break;
            default:
                return src;
        }
        try {
            Bitmap transformed = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            return transformed != null ? transformed : src;
        } catch (Throwable ignored) {
            return src;
        }
    }

    public static void clearCustomWallpaper(Context ctx) {
        try {
            File f = getCustomWallpaperFile(ctx);
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
            invalidateCache();
        } catch (Throwable ignored) {}
    }

    private static BitmapDrawable peekWarmDrawable(DesignConfig.State st, boolean isDark) {
        String mode = DesignConfig.normalizeWallpaperMode(st.telegramChatWallpaperMode);
        if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode)) {
            return null;
        }
        ColorTokens tokens = PaletteEngine.resolve(!isDark);
        AtmospherePack pack = AtmosphereEngine.resolveActivePack();
        boolean amoled = st.amoledBlackTelegram && isDark;
        String key = buildCacheKey(mode, isDark, amoled, tokens, pack, st.telegramChatWallpaperImageVer);
        synchronized (CACHE_LOCK) {
            if (key.equals(cachedKey) && cachedDrawable != null
                    && cachedBitmap != null && !cachedBitmap.isRecycled()) {
                return cachedDrawable;
            }
        }
        return null;
    }

    private static BitmapDrawable resolveWallpaperDrawable(
            DesignConfig.State st, boolean isDark, boolean allowBlockingBuild) {
        final Context ctx = resolveContext(null);
        final Resources res = ctx != null ? ctx.getResources() : Resources.getSystem();
        final String mode = DesignConfig.normalizeWallpaperMode(st.telegramChatWallpaperMode);
        if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode)) {
            return null;
        }

        final ColorTokens tokens = PaletteEngine.resolve(!isDark);
        final AtmospherePack pack = AtmosphereEngine.resolveActivePack();
        final boolean amoled = st.amoledBlackTelegram && isDark;
        final String key = buildCacheKey(mode, isDark, amoled, tokens, pack, st.telegramChatWallpaperImageVer);

        synchronized (CACHE_LOCK) {
            if (key.equals(cachedKey) && cachedDrawable != null
                    && cachedBitmap != null && !cachedBitmap.isRecycled()) {
                return cachedDrawable;
            }
            if (!allowBlockingBuild) {
                if (!key.equals(inFlightKey)) {
                    inFlightKey = key;
                    RENDER_EXECUTOR.execute(() -> buildAndCacheAsync(ctx, res, mode, tokens, pack, isDark, amoled, key));
                }
                // Keep showing same-polarity previous wallpaper while async rebuild completes (~15ms)
                if (cachedIsDark == isDark && cachedDrawable != null
                        && cachedBitmap != null && !cachedBitmap.isRecycled()) {
                    return cachedDrawable;
                }
                return null;
            }
        }

        // Background-thread blocking render (outside CACHE_LOCK so UI thread never stalls)
        Bitmap bmp = buildWallpaperBitmap(ctx, mode, tokens, pack, isDark, amoled);
        if (bmp == null) return null;
        BitmapDrawable drawable = new BitmapDrawable(res, bmp);
        synchronized (CACHE_LOCK) {
            cachedKey = key;
            cachedIsDark = isDark;
            cachedBitmap = bmp;
            cachedDrawable = drawable;
            if (key.equals(inFlightKey)) {
                inFlightKey = "";
            }
        }
        return drawable;
    }

    private static void buildAndCacheAsync(
            Context ctx,
            Resources res,
            String mode,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled,
            String key) {
        try {
            Bitmap bmp = buildWallpaperBitmap(ctx, mode, tokens, pack, isDark, amoled);
            if (bmp == null) {
                synchronized (CACHE_LOCK) {
                    if (key.equals(inFlightKey)) inFlightKey = "";
                }
                return;
            }
            BitmapDrawable drawable = new BitmapDrawable(res, bmp);
            boolean updated;
            synchronized (CACHE_LOCK) {
                updated = key.equals(inFlightKey);
                if (updated) {
                    cachedKey = key;
                    cachedIsDark = isDark;
                    cachedBitmap = bmp;
                    cachedDrawable = drawable;
                    inFlightKey = "";
                }
            }
            if (updated) {
                getMainHandler().post(Theme::reloadWallpaper);
            }
        } catch (Throwable t) {
            synchronized (CACHE_LOCK) {
                if (key.equals(inFlightKey)) inFlightKey = "";
            }
            Logger.e(t);
        }
    }

    private static String buildCacheKey(
            String mode, boolean isDark, boolean amoled, ColorTokens tokens, AtmospherePack pack, long imageVer) {
        return mode + "|" + isDark + "|" + amoled
                + "|" + tokens.material.slug
                + "|" + Integer.toHexString(tokens.accentBlue)
                + "|" + Integer.toHexString(tokens.accentSecondary)
                + "|" + (pack != null ? pack.id : "")
                + "|" + imageVer;
    }

    private static Handler getMainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            synchronized (ChatWallpaperEngine.class) {
                h = mainHandler;
                if (h == null) {
                    h = new Handler(Looper.getMainLooper());
                    mainHandler = h;
                }
            }
        }
        return h;
    }

    private static Bitmap buildWallpaperBitmap(
            Context ctx,
            String mode,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled) {
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) {
            File f = getCustomWallpaperFile(ctx);
            if (f != null && f.isFile() && f.length() > 0) {
                Bitmap photo = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (photo != null) {
                    return photo;
                }
            }
            // Fall through smoothly to gradient if no photo picked yet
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

        // Ambient radial light orbs for authentic 4-corner mesh depth
        Paint orbPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int orbAlpha1 = amoled ? 42 : (isDark ? 76 : 92);
        int orbAlpha2 = amoled ? 34 : (isDark ? 64 : 80);
        int orbAlpha3 = amoled ? 26 : (isDark ? 52 : 66);

        int glow1 = (tokens != null && tokens.glowPrimary != 0) ? tokens.glowPrimary : c[0];
        int glow2 = (tokens != null && tokens.glowSecondary != 0) ? tokens.glowSecondary : c[3];

        orbPaint.setShader(new RadialGradient(
                w * 0.86f, h * 0.16f, Math.max(w, h) * 0.62f,
                ContrastGuard.withAlpha(glow1, orbAlpha1),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, orbPaint);

        orbPaint.setShader(new RadialGradient(
                w * 0.14f, h * 0.78f, Math.max(w, h) * 0.64f,
                ContrastGuard.withAlpha(glow2, orbAlpha2),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, orbPaint);

        orbPaint.setShader(new RadialGradient(
                w * 0.52f, h * 0.46f, Math.max(w, h) * 0.50f,
                ContrastGuard.withAlpha(c[3], orbAlpha3),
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

    private static Context resolveContext(Context provided) {
        if (provided != null) {
            Context app = provided.getApplicationContext();
            return app != null ? app : provided;
        }
        Context app = ApplicationLoaderHook.getApplicationContext();
        if (app != null) return app;
        return Utils.getCurrentActivity();
    }
}
