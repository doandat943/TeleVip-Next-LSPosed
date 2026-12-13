package com.magiii.televipnext.features.ui.wallpaper;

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

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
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
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.magiii.televipnext.core.utils.MainThread;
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
    private static final int MAX_PER_CHAT_CACHE = 6;
    private static final String EXTRA_BEFORE_HIT = "tv_cwe_before_hit";
    private static volatile boolean initialized = false;
    private static String cachedKey = "";
    private static boolean cachedIsDark = false;
    private static Bitmap cachedBitmap = null;
    private static BitmapDrawable cachedDrawable = null;
    private static String inFlightKey = "";
    private static final Map<String, BitmapDrawable> perChatDrawableCache =
            new LinkedHashMap<>(8, 0.75f, true);
    private static final Set<String> inFlightPerChatKeys = new HashSet<>();

    private ChatWallpaperEngine() {}

    public static void init() {
        if (initialized) return;
        synchronized (ChatWallpaperEngine.class) {
            if (initialized) return;
            initialized = true;
        }
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls != null) {
                hookWallpaperGetter(themeCls, "getCachedWallpaper");
                hookWallpaperGetter(themeCls, "getCachedWallpaperNonBlocking");
            }
            hookChatActivityThemeDelegate();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void hookChatActivityThemeDelegate() {
        try {
            Class<?> tdCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_THEME_DELEGATE, Utils.classLoader, false);
            if (tdCls == null) return;

            String getMName = Obfuscate.getMethodName("ChatActivity$ThemeDelegate", "getWallpaperDrawable");
            Method getM = ReflectHelper.findMethodExactIfExists(tdCls, getMName);
            if (getM != null && !Modifier.isStatic(getM.getModifiers())) {
                HMethod.hookMethod(getM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        BitmapDrawable hit = resolveEffectiveChatDrawable(param.thisObject, false);
                        if (hit != null) {
                            param.setObjectExtra(EXTRA_BEFORE_HIT, Boolean.TRUE);
                            param.setResult(hit);
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_BEFORE_HIT))) return;
                        BitmapDrawable hit = resolveEffectiveChatDrawable(param.thisObject, false);
                        if (hit != null && param.getResult() != hit) {
                            param.setResult(hit);
                        }
                    }
                });
            }

            String setBgName = Obfuscate.getMethodName("ChatActivity$ThemeDelegate", "setBackgroundDrawable");
            Method setBgM = ReflectHelper.findMethodExactIfExists(tdCls, setBgName, android.graphics.drawable.Drawable.class);
            if (setBgM != null && !Modifier.isStatic(setBgM.getModifiers())) {
                HMethod.hookMethod(setBgM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length == 0) return;
                        BitmapDrawable hit = resolveEffectiveChatDrawable(param.thisObject, false);
                        if (hit != null && param.args[0] != hit) {
                            param.args[0] = hit;
                            writeCurrentWallpaperField(param.thisObject, hit);
                        }
                    }
                });
            }

            String loadWpName = Obfuscate.getMethodName("ChatActivity$ThemeDelegate", "loadWallpaper");
            Method loadWpM = findInstanceMethodByName(tdCls, loadWpName, 3);
            if (loadWpM != null) {
                HMethod.hookMethod(loadWpM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        BitmapDrawable hit = resolveEffectiveChatDrawable(param.thisObject, false);
                        if (hit != null) {
                            writeCurrentWallpaperField(param.thisObject, hit);
                            invokeSetBackgroundDrawable(param.thisObject, hit);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method findInstanceMethodByName(Class<?> cls, String name, int paramCount) {
        if (cls == null || name == null || name.isEmpty()) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName()) && m.getParameterCount() == paramCount) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Object resolveChatActivityFromDelegate(Object themeDelegate) {
        if (themeDelegate == null) return null;
        String thisFld = Obfuscate.getFieldName("ChatActivity$ThemeDelegate", "this$0");
        try {
            if (ReflectHelper.findFieldIfExists(themeDelegate.getClass(), thisFld) != null) {
                return ReflectHelper.getObjectField(themeDelegate, thisFld);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void writeCurrentWallpaperField(Object themeDelegate, Object drawable) {
        if (themeDelegate == null) return;
        String fld = Obfuscate.getFieldName("ChatActivity$ThemeDelegate", "currentWallpaper");
        try {
            if (ReflectHelper.findFieldIfExists(themeDelegate.getClass(), fld) != null) {
                ReflectHelper.setObjectField(themeDelegate, fld, drawable);
            }
        } catch (Throwable ignored) {}
    }

    private static void invokeSetBackgroundDrawable(Object themeDelegate, Object drawable) {
        if (themeDelegate == null) return;
        String setBgName = Obfuscate.getMethodName("ChatActivity$ThemeDelegate", "setBackgroundDrawable");
        try {
            Method m = ReflectHelper.findMethodExactIfExists(
                    themeDelegate.getClass(), setBgName, android.graphics.drawable.Drawable.class);
            if (m != null) {
                m.setAccessible(true);
                m.invoke(themeDelegate, drawable);
            }
        } catch (Throwable ignored) {}
    }

    private static BitmapDrawable resolveEffectiveChatDrawable(Object themeDelegate, boolean allowBlockingBuild) {
        Object caObj = resolveChatActivityFromDelegate(themeDelegate);
        if (caObj == null) return null;
        ChatActivity ca = new ChatActivity(caObj);
        long dialogId = ca.getDialogId();
        if (dialogId == 0L) return null;
        int account = ca.getCurrentAccount();

        ChatWallpaperConfig.ChatOverride ov = ChatWallpaperConfig.getOverride(account, dialogId);
        if (ov != null) {
            return resolvePerChatDrawable(themeDelegate, account, dialogId, ov, allowBlockingBuild);
        }
        DesignConfig.State st = DesignConfig.getState();
        if (ChatWallpaperConfig.isOverrideGroupThemeWallpapers() && isCustomWallpaperModeActive(st)) {
            boolean isDark = !Theme.isLight();
            return resolveWallpaperDrawable(st, isDark, allowBlockingBuild);
        }
        return null;
    }

    private static BitmapDrawable resolvePerChatDrawable(
            Object themeDelegate,
            int account,
            long dialogId,
            ChatWallpaperConfig.ChatOverride ov,
            boolean allowBlockingBuild) {
        final Context ctx = resolveContext(null);
        final Resources res = ctx != null ? ctx.getResources() : Resources.getSystem();
        final boolean isDark = !Theme.isLight();
        final DesignConfig.State st = DesignConfig.getState();
        final ColorTokens tokens = PaletteEngine.resolve(!isDark);
        final AtmospherePack pack = AtmosphereEngine.resolveActivePack();
        final boolean amoled = st.amoledBlackTelegram && isDark;
        final String mode = ov.mode;
        final String cacheKey = account + ":" + dialogId + "|"
                + buildCacheKey(mode, isDark, amoled, tokens, pack, ov.imageVersion);

        synchronized (CACHE_LOCK) {
            BitmapDrawable hit = perChatDrawableCache.get(cacheKey);
            if (hit != null && hit.getBitmap() != null && !hit.getBitmap().isRecycled()) {
                return hit;
            }
            if (!allowBlockingBuild) {
                if (!inFlightPerChatKeys.contains(cacheKey)) {
                    inFlightPerChatKeys.add(cacheKey);
                    final WeakReference<Object> tdRef = new WeakReference<>(themeDelegate);
                    final File customFile = ChatWallpaperConfig.getPerChatWallpaperFile(ctx, account, dialogId);
                    RENDER_EXECUTOR.execute(() -> buildPerChatAsync(
                            res, mode, customFile, tokens, pack, isDark, amoled, cacheKey, tdRef));
                }
                return null;
            }
        }

        File customFile = ChatWallpaperConfig.getPerChatWallpaperFile(ctx, account, dialogId);
        Bitmap bmp = buildWallpaperBitmapForSource(mode, customFile, tokens, pack, isDark, amoled);
        if (bmp == null) return null;
        BitmapDrawable drawable = new BitmapDrawable(res, bmp);
        putPerChatCache(cacheKey, drawable);
        return drawable;
    }

    private static void buildPerChatAsync(
            Resources res,
            String mode,
            File customFile,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled,
            String cacheKey,
            WeakReference<Object> tdRef) {
        try {
            Bitmap bmp = buildWallpaperBitmapForSource(mode, customFile, tokens, pack, isDark, amoled);
            if (bmp == null) {
                synchronized (CACHE_LOCK) {
                    inFlightPerChatKeys.remove(cacheKey);
                }
                return;
            }
            BitmapDrawable drawable = new BitmapDrawable(res, bmp);
            putPerChatCache(cacheKey, drawable);
            MainThread.post(() -> {
                Object td = tdRef != null ? tdRef.get() : null;
                if (td != null) {
                    writeCurrentWallpaperField(td, drawable);
                    invokeSetBackgroundDrawable(td, drawable);
                }
                Theme.reloadWallpaper();
            });
        } catch (Throwable t) {
            synchronized (CACHE_LOCK) {
                inFlightPerChatKeys.remove(cacheKey);
            }
            Logger.e(t);
        }
    }

    private static void putPerChatCache(String cacheKey, BitmapDrawable drawable) {
        synchronized (CACHE_LOCK) {
            perChatDrawableCache.put(cacheKey, drawable);
            while (perChatDrawableCache.size() > MAX_PER_CHAT_CACHE) {
                Iterator<Map.Entry<String, BitmapDrawable>> it = perChatDrawableCache.entrySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            inFlightPerChatKeys.remove(cacheKey);
        }
    }

    /**
     * Re-applies or clears the effective wallpaper directly onto an open {@code ChatActivity}'s
     * {@code ThemeDelegate} so changes from {@link PerChatWallpaperSheet} appear immediately.
     */
    public static void applyLiveToChatActivity(Object chatActivityObj) {
        if (chatActivityObj == null) return;
        invalidateCache();
        try {
            String tdFld = Obfuscate.getFieldName("ChatActivity", "themeDelegate");
            if (ReflectHelper.findFieldIfExists(chatActivityObj.getClass(), tdFld) == null) {
                Theme.reloadWallpaper();
                return;
            }
            Object td = ReflectHelper.getObjectField(chatActivityObj, tdFld);
            if (td == null) {
                Theme.reloadWallpaper();
                return;
            }

            BitmapDrawable effective = resolveEffectiveChatDrawable(td, false);
            if (effective != null) {
                writeCurrentWallpaperField(td, effective);
                invokeSetBackgroundDrawable(td, effective);
                Theme.reloadWallpaper();
                return;
            }

            // Override removed or reverting to chat theme / global Telegram wallpaper
            ChatActivity ca = new ChatActivity(chatActivityObj);
            long dialogId = ca.getDialogId();
            int account = ca.getCurrentAccount();
            if (dialogId != 0L && ChatWallpaperConfig.getOverride(account, dialogId) != null) {
                // Async render in progress; buildPerChatAsync will trigger reloadWallpaper once ready
                return;
            }

            writeCurrentWallpaperField(td, null);
            String curThemeFld = Obfuscate.getFieldName("ChatActivity$ThemeDelegate", "currentTheme");
            String wpFld = Obfuscate.getFieldName("ChatActivity$ThemeDelegate", "wallpaper");
            String loadWpName = Obfuscate.getMethodName("ChatActivity$ThemeDelegate", "loadWallpaper");
            Object curTheme = ReflectHelper.findFieldIfExists(td.getClass(), curThemeFld) != null
                    ? ReflectHelper.getObjectField(td, curThemeFld)
                    : null;
            Object nativeWp = ReflectHelper.findFieldIfExists(td.getClass(), wpFld) != null
                    ? ReflectHelper.getObjectField(td, wpFld)
                    : null;
            Method loadM = findInstanceMethodByName(td.getClass(), loadWpName, 3);
            if (loadM != null && (curTheme != null || nativeWp != null)) {
                loadM.invoke(td, curTheme, nativeWp, false);
            } else {
                String reloadName = Obfuscate.getMethodName("ChatActivity$ThemeDelegate", "reloadWallpaper");
                Method reloadM = ReflectHelper.findMethodExactIfExists(td.getClass(), reloadName);
                if (reloadM != null) {
                    reloadM.setAccessible(true);
                    reloadM.invoke(td);
                }
            }
            Theme.reloadWallpaper();
        } catch (Throwable t) {
            Logger.e(t);
            Theme.reloadWallpaper();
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
                        param.setObjectExtra(EXTRA_BEFORE_HIT, Boolean.TRUE);
                        param.setResult(hit);
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_BEFORE_HIT))) return;
                DesignConfig.State st = DesignConfig.getState();
                if (!isCustomWallpaperModeActive(st)) return;
                try {
                    boolean isDark = !Theme.isLight();
                    boolean allowBlocking = !isNonBlocking && !MainThread.isMainThread();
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
            perChatDrawableCache.clear();
            inFlightPerChatKeys.clear();
        }
    }

    public static void invalidatePerChatCache(int account, long dialogId) {
        String prefix = Math.max(0, account) + ":" + dialogId + "|";
        synchronized (CACHE_LOCK) {
            Iterator<String> it = perChatDrawableCache.keySet().iterator();
            while (it.hasNext()) {
                if (it.next().startsWith(prefix)) {
                    it.remove();
                }
            }
            Iterator<String> flightIt = inFlightPerChatKeys.iterator();
            while (flightIt.hasNext()) {
                if (flightIt.next().startsWith(prefix)) {
                    flightIt.remove();
                }
            }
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

    public static boolean hasPerChatWallpaper(Context ctx, int account, long dialogId) {
        Context app = resolveContext(ctx);
        File f = ChatWallpaperConfig.getPerChatWallpaperFile(app, account, dialogId);
        return f != null && f.isFile() && f.length() > 0;
    }

    public static void clearPerChatWallpaper(Context ctx, int account, long dialogId) {
        try {
            Context app = resolveContext(ctx);
            File f = ChatWallpaperConfig.getPerChatWallpaperFile(app, account, dialogId);
            if (f != null && f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
            invalidatePerChatCache(account, dialogId);
        } catch (Throwable ignored) {}
    }

    public static void clearAllPerChatWallpapers(Context ctx) {
        try {
            Context app = resolveContext(ctx);
            File dir = ChatWallpaperConfig.getWallpaperDir(app);
            if (dir != null && dir.isDirectory()) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        //noinspection ResultOfMethodCallIgnored
                        if (f != null && f.isFile()) f.delete();
                    }
                }
            }
            invalidateCache();
        } catch (Throwable ignored) {}
    }

    public static boolean savePerChatWallpaperFromUri(Context ctx, int account, long dialogId, Uri uri) {
        Context app = resolveContext(ctx);
        File outFile = ChatWallpaperConfig.getPerChatWallpaperFile(app, account, dialogId);
        if (!saveImageUriToFile(app, uri, outFile)) return false;
        invalidatePerChatCache(account, dialogId);
        return true;
    }

    /**
     * Decodes a gallery photo safely with {@code inSampleSize}, applies EXIF orientation rotation,
     * scales to &lt;= 1440px edge, and saves atomically as compressed WebP into app-private storage
     * (cleaning up any temporary file on failure without deleting an existing wallpaper first).
     */
    public static boolean saveCustomWallpaperFromUri(Context ctx, Uri uri) {
        Context app = resolveContext(ctx);
        File outFile = getCustomWallpaperFile(app);
        if (!saveImageUriToFile(app, uri, outFile)) return false;
        invalidateCache();
        return true;
    }

    private static boolean saveImageUriToFile(Context ctx, Uri uri, File outFile) {
        Context app = resolveContext(ctx);
        if (app == null || uri == null || outFile == null) return false;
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

            File parent = outFile.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            tmp = new File(parent, outFile.getName() + ".tmp");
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
            boolean updated;
            synchronized (CACHE_LOCK) {
                updated = key.equals(inFlightKey);
                if (updated) {
                    BitmapDrawable drawable = new BitmapDrawable(res, bmp);
                    cachedKey = key;
                    cachedIsDark = isDark;
                    cachedBitmap = bmp;
                    cachedDrawable = drawable;
                    inFlightKey = "";
                }
            }
            if (updated) {
                MainThread.post(Theme::reloadWallpaper);
            } else {
                bmp.recycle();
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

    private static Bitmap buildWallpaperBitmap(
            Context ctx,
            String mode,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled) {
        return buildWallpaperBitmapForSource(mode, getCustomWallpaperFile(ctx), tokens, pack, isDark, amoled);
    }

    private static Bitmap buildWallpaperBitmapForSource(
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
        Context app = HostApplicationContext.getApplicationContext();
        if (app != null) return app;
        return Utils.getCurrentActivity();
    }
}
