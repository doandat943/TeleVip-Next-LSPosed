package com.magiii.televipnext.features.ui.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.theming.TelegramThemeEngine;
import com.magiii.televipnext.features.ui.theming.TelegramUiViewHelper;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Custom Wallpaper Engine for Telegram's main chat list ({@code DialogsActivity}).
 * <ul>
 *     <li>Paints directly in {@code DialogsActivity$ContentView#dispatchDraw} before Telegram draws
 *         its top blurred header ({@code drawBlurRect}) and children.</li>
 *     <li>Participates in Telegram 13.4+ {@code iBlur3Capture.capture(Canvas, RectF)} so
 *         {@link LiquidGlass} ActionBar header, FilterTabsView, search bar, and
 *         {@code MainTabsActivity}'s floating bottom tab bar blur the wallpaper natively.</li>
 *     <li>Suppresses {@code topBubblesFadeView}, Chats-tab bottom {@code fadeView}, and
 *         {@code DialogCell} text-edge {@code LinearGradient} fade smudges when active.</li>
 * </ul>
 */
public final class MainWallpaperEngine {

    private static final String EXTRA_SAVED_FADE_ALPHA = "tv_mwe_fade_alpha";
    private static volatile boolean initialized = false;
    private static volatile boolean active = false;
    private static volatile boolean lastGlassSyncActive = false;
    private static volatile String lastGlassWallpaperSig = "";

    private static final ExecutorService NATIVE_PRELOAD_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TeleVipNext-NativeWallpaperPreload");
        t.setDaemon(true);
        return t;
    });

    private static final WallpaperBitmapSlot<Bitmap> BITMAP_SLOT = new WallpaperBitmapSlot<>(
            b -> b != null && !b.isRecycled(),
            b -> {
                if (b != null && !b.isRecycled()) b.recycle();
            });

    private static final Map<Object, DialogsState> DIALOGS_STATES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, WeakReference<Object>> CAPTURE_TO_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> ACTIVE_MAIN_TABS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final Object MISSING = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> CAPTURE_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Set<Class<?>> HOOKED_CAPTURE_CLASSES = Collections.synchronizedSet(new HashSet<>());
    private static final Map<View, Snapshot> CONTENT_SNAPSHOTS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, WeakReference<Object>> CONTENT_TO_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> HOOKED_CONTENT_CLASSES = Collections.synchronizedSet(new HashSet<>());
    private static final AtomicLong NATIVE_WALLPAPER_EPOCH = new AtomicLong(0L);
    private static final AtomicLong BITMAP_READY_EPOCH = new AtomicLong(0L);
    private static final Map<View, Boolean> SUPPRESSED_FADE_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> HOOKED_FADE_CLASSES = Collections.synchronizedSet(new HashSet<>());
    private static final ConcurrentHashMap<Class<?>, Boolean> LINEAR_GRADIENT_CLASS_CACHE =
            new ConcurrentHashMap<>();
    private static volatile Method cachedCheckUiFadeMethod;
    private static volatile Method cachedIndexToPosMethod;
    private static volatile Method cachedVpGetCurrentPosMethod;

    private static final class DialogsState {
        WeakReference<ViewGroup> contentRef;
        final List<WeakReference<View>> fadeViews = new ArrayList<>();
        final Map<View, Drawable> clearedBackgrounds = new WeakHashMap<>();
        Boolean clearedInDark;
    }

    private static DialogsState getOrCreateDialogsState(Object dialogsActivity, ViewGroup fallbackContentView) {
        synchronized (DIALOGS_STATES) {
            DialogsState state = DIALOGS_STATES.get(dialogsActivity);
            if (state == null) {
                state = new DialogsState();
                DIALOGS_STATES.put(dialogsActivity, state);
            }
            if (fallbackContentView != null) {
                state.contentRef = new WeakReference<>(fallbackContentView);
            }
            return state;
        }
    }

    private static final class Snapshot {
        final Bitmap bitmap;
        final boolean isDark;
        final boolean amoled;

        Snapshot(Bitmap bitmap, boolean isDark, boolean amoled) {
            this.bitmap = bitmap;
            this.isDark = isDark;
            this.amoled = amoled;
        }
    }

    private MainWallpaperEngine() {}

    public static void init() {
        active = DesignConfig.isMainWallpaperEnabled();
        if (initialized) return;
        synchronized (MainWallpaperEngine.class) {
            if (initialized) return;
            initialized = true;
        }
        try {
            hookMainTabsFade();
            hookDialogCellFadePaints();
            hookNativeWallpaperReload();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void refreshAll() {
        active = DesignConfig.isMainWallpaperEnabled();
        if (!active) {
            invalidateCache();
        }
        MainThread.post(() -> {
            List<Map.Entry<Object, DialogsState>> entries;
            synchronized (DIALOGS_STATES) {
                entries = new ArrayList<>(DIALOGS_STATES.entrySet());
            }
            for (Map.Entry<Object, DialogsState> e : entries) {
                if (e.getKey() != null) {
                    ViewGroup cachedContent = (e.getValue() != null && e.getValue().contentRef != null)
                            ? e.getValue().contentRef.get() : null;
                    syncDialogs(e.getKey(), cachedContent);
                }
            }
            syncMainTabsAndGlassNow();
        });
    }

    public static void syncMainTabsAndGlass() {
        active = DesignConfig.isMainWallpaperEnabled();
        if (!active) {
            invalidateCache();
        }
        MainThread.post(MainWallpaperEngine::syncMainTabsAndGlassNow);
    }

    static String buildMainWallpaperSignature(DesignConfig.State st) {
        if (st == null) return DesignConfig.MAIN_WALLPAPER_OFF;
        String mode = DesignConfig.normalizeMainWallpaperMode(st.telegramMainWallpaperMode);
        if (DesignConfig.MAIN_WALLPAPER_OFF.equals(mode)) {
            return DesignConfig.MAIN_WALLPAPER_OFF;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(mode)
                .append('|').append(st.telegramMainWallpaperImageVer)
                .append('|').append(resolveEffectiveBlur(st))
                .append('|').append(st.amoledBlackTelegram)
                .append('|').append(TelegramThemeEngine.buildAccentSignature(st));
        if (DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(mode)) {
            sb.append('|').append(DesignConfig.normalizeWallpaperMode(st.telegramChatWallpaperMode))
                    .append('|').append(st.telegramChatWallpaperImageVer);
        }
        if (DesignConfig.WALLPAPER_MODE_PATTERN.equals(resolveEffectiveMode(st))) {
            sb.append('|').append(st.applyAtmosphereToTelegram)
                    .append('|').append(st.atmosphereMode)
                    .append('|').append(st.atmospherePackId);
        }
        return sb.toString();
    }

    private static void syncMainTabsAndGlassNow() {
        List<Object> mainTabs;
        synchronized (ACTIVE_MAIN_TABS) {
            mainTabs = new ArrayList<>(ACTIVE_MAIN_TABS.keySet());
        }
        for (Object mt : mainTabs) {
            if (mt != null) {
                syncMainTabsFade(mt);
            }
        }
        String sig = buildMainWallpaperSignature(DesignConfig.getState())
                + "|" + (!Theme.isLight())
                + "|" + NATIVE_WALLPAPER_EPOCH.get()
                + "|" + BITMAP_READY_EPOCH.get();
        boolean changed = !sig.equals(lastGlassWallpaperSig);
        boolean glassRelevant = active || lastGlassSyncActive;
        lastGlassWallpaperSig = sig;
        lastGlassSyncActive = active;
        if (changed && glassRelevant && LiquidGlass.isSupported()) {
            LiquidGlass.refreshAll();
        }
    }

    public static void invalidateCache() {
        BITMAP_SLOT.invalidate();
    }

    /** Called by {@code TelegramAtmosphereHook} during {@code DialogsActivity#createView} and {@code onResume}. */
    public static void syncDialogs(Object dialogsActivity, ViewGroup fallbackContentView) {
        if (dialogsActivity == null) return;
        init();
        DialogsState state = getOrCreateDialogsState(dialogsActivity, fallbackContentView);
        try {
            ViewGroup contentView = fallbackContentView != null
                    ? fallbackContentView
                    : TelegramUiViewHelper.resolveFragmentView(dialogsActivity, null);
            if (contentView == null) return;

            int dialogsType = MappedReflect.getInt(dialogsActivity, "DialogsActivity", "dialogsType", 0);
            int folderId = MappedReflect.getInt(dialogsActivity, "DialogsActivity", "folderId", 0);
            boolean eligibleScreen = dialogsType == 0 && folderId == 0;
            DesignConfig.State cfg = DesignConfig.getState();
            boolean enabled = eligibleScreen && cfg != null && !DesignConfig.MAIN_WALLPAPER_OFF.equals(cfg.telegramMainWallpaperMode);
            active = DesignConfig.isMainWallpaperEnabled();

            if (!enabled) {
                CONTENT_SNAPSHOTS.remove(contentView);
                CONTENT_TO_DIALOGS.remove(contentView);
                restoreOpaqueListBackgrounds(state);
                restoreFadeViews(state);
                contentView.invalidate();
                return;
            }

            ensureBlurCaptureHooked(dialogsActivity);
            if (!ensureContentViewDispatchDrawHooked(contentView)) {
                CONTENT_SNAPSHOTS.remove(contentView);
                CONTENT_TO_DIALOGS.remove(contentView);
                return;
            }

            Context ctx = contentView.getContext();
            boolean isDark = !Theme.isLight();
            Snapshot snap = resolveSnapshot(ctx, cfg, isDark);
            CONTENT_SNAPSHOTS.put(contentView, snap);
            CONTENT_TO_DIALOGS.put(contentView, new WeakReference<>(dialogsActivity));

            clearOpaqueListBackgrounds(contentView, state);
            suppressFadeViews(state, contentView);
            contentView.invalidate();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Snapshot resolveSnapshot(Context ctx, DesignConfig.State cfg, boolean isDark) {
        String effectiveMode = resolveEffectiveMode(cfg);
        ColorTokens tokens = PaletteEngine.resolve(!isDark);
        boolean amoled = cfg.amoledBlackTelegram && isDark;
        int blur = resolveEffectiveBlur(cfg);
        if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(effectiveMode)) {
            return resolveNativeTelegramSnapshot(ctx, isDark, amoled, blur);
        }

        boolean fromChat = DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(cfg.telegramMainWallpaperMode);
        long ver = fromChat ? cfg.telegramChatWallpaperImageVer : cfg.telegramMainWallpaperImageVer;
        File customFile = DesignConfig.WALLPAPER_MODE_IMAGE.equals(effectiveMode)
                ? (fromChat ? WallpaperStorage.getChatWallpaperFile(ctx) : WallpaperStorage.getMainWallpaperFile(ctx))
                : null;
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(effectiveMode)
                && (customFile == null || !customFile.isFile() || customFile.length() == 0)) {
            effectiveMode = DesignConfig.WALLPAPER_MODE_GRADIENT;
        }

        AtmospherePack pack = cfg.applyAtmosphereToTelegram
                ? AtmosphereEngine.resolveActivePack()
                : AtmospherePacks.NONE;
        String key = WallpaperRenderer.buildCacheKey(effectiveMode, isDark, amoled, tokens, pack, ver)
                + "|" + fromChat + "|" + blur;

        WallpaperBitmapSlot.LookupResult<Bitmap> lookup = BITMAP_SLOT.lookupOrClaim(key, isDark, true);
        if (lookup.shouldDispatch) {
            final String fMode = effectiveMode;
            final File fFile = customFile;
            WallpaperRenderer.executor().execute(() ->
                    buildAndCacheAsync(fMode, fFile, tokens, pack, isDark, amoled, blur, key));
        }
        return new Snapshot(lookup.value, isDark, amoled);
    }

    private static void buildAndCacheAsync(
            String mode,
            File customFile,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled,
            int blurRadius,
            String key) {
        try {
            Bitmap base = WallpaperRenderer.buildWallpaperBitmap(mode, customFile, tokens, pack, isDark, amoled);
            if (base == null) {
                BITMAP_SLOT.failInFlight(key);
                return;
            }
            Bitmap finalBmp = blurRadius > 0 ? WallpaperRenderer.blurBitmap(base, blurRadius) : base;
            if (finalBmp != base && !base.isRecycled()) {
                base.recycle();
            }
            if (BITMAP_SLOT.completeInFlight(key, isDark, finalBmp)) {
                BITMAP_READY_EPOCH.incrementAndGet();
                refreshAll();
            }
        } catch (Throwable t) {
            BITMAP_SLOT.failInFlight(key);
            Logger.e(t);
        }
    }

    private static Snapshot resolveNativeTelegramSnapshot(
            Context ctx,
            boolean isDark,
            boolean amoled,
            int blur) {
        Drawable nativeWp = Theme.getCachedWallpaperNonBlocking();
        int effectiveBlur = blur;
        if (nativeWp instanceof ChatWallpaperEngine.TeleVipWallpaperDrawable) {
            int bakedBlur = ((ChatWallpaperEngine.TeleVipWallpaperDrawable) nativeWp).blurRadius;
            if (bakedBlur == blur) {
                effectiveBlur = 0;
            } else {
                Drawable unblurred = ChatWallpaperEngine.getLastNativeWallpaper();
                if (unblurred != null) {
                    nativeWp = unblurred;
                }
            }
        }
        if (nativeWp == null) {
            String preloadKey = "tg_preload|" + isDark + "|" + NATIVE_WALLPAPER_EPOCH.get();
            WallpaperBitmapSlot.LookupResult<Bitmap> lookup = BITMAP_SLOT.lookupOrClaim(preloadKey, isDark, true);
            if (lookup.shouldDispatch) {
                NATIVE_PRELOAD_EXECUTOR.execute(() -> {
                    try {
                        Drawable loaded = Theme.getCachedWallpaper();
                        BITMAP_SLOT.failInFlight(preloadKey);
                        if (loaded != null) {
                            refreshAll();
                        }
                    } catch (Throwable t) {
                        BITMAP_SLOT.failInFlight(preloadKey);
                    }
                });
            }
            return new Snapshot(lookup.value, isDark, amoled);
        }

        DisplayMetrics dm = (ctx != null && ctx.getResources() != null) ? ctx.getResources().getDisplayMetrics() : null;
        int dmW = dm != null ? dm.widthPixels : 0;
        int dmH = dm != null ? dm.heightPixels : 0;
        int[] size = computeNativeCaptureSize(0, 0, dmW, dmH);
        String key = "telegram|" + System.identityHashCode(nativeWp)
                + "|" + nativeWp.getClass().getName()
                + "|" + NATIVE_WALLPAPER_EPOCH.get()
                + "|" + size[0] + "x" + size[1]
                + "|" + effectiveBlur + "|" + isDark + "|" + amoled;

        WallpaperBitmapSlot.LookupResult<Bitmap> lookup = BITMAP_SLOT.lookupOrClaim(key, isDark, effectiveBlur > 0);
        if (lookup.exactHit) {
            return new Snapshot(lookup.value, isDark, amoled);
        }
        Bitmap bmp = lookup.value;
        if (effectiveBlur <= 0 || lookup.shouldDispatch) {
            // Rasterize on the main thread because MotionBackgroundDrawable mutates shared bounds/matrices in draw().
            Bitmap raw = rasterizeNativeWallpaperDrawable(nativeWp, size[0], size[1]);
            if (raw != null) {
                if (effectiveBlur <= 0) {
                    BITMAP_SLOT.putImmediate(key, isDark, raw);
                    BITMAP_READY_EPOCH.incrementAndGet();
                    bmp = raw;
                } else {
                    final int targetBlur = effectiveBlur;
                    WallpaperRenderer.executor().execute(() -> {
                        try {
                            Bitmap blurred = WallpaperRenderer.blurBitmap(raw, targetBlur);
                            if (blurred != null && blurred != raw && !raw.isRecycled()) {
                                raw.recycle();
                            }
                            Bitmap finalBmp = blurred != null ? blurred : raw;
                            if (BITMAP_SLOT.completeInFlight(key, isDark, finalBmp)) {
                                BITMAP_READY_EPOCH.incrementAndGet();
                                refreshAll();
                            }
                        } catch (Throwable t) {
                            BITMAP_SLOT.failInFlight(key);
                            if (!raw.isRecycled()) {
                                raw.recycle();
                            }
                            Logger.e(t);
                        }
                    });
                }
            } else if (effectiveBlur > 0) {
                BITMAP_SLOT.failInFlight(key);
            }
        }
        return new Snapshot(bmp, isDark, amoled);
    }

    static Bitmap rasterizeNativeWallpaperDrawable(Drawable nativeWp, int targetW, int targetH) {
        if (nativeWp == null || targetW <= 0 || targetH <= 0) return null;
        try {
            if (nativeWp instanceof BitmapDrawable) {
                Bitmap src = ((BitmapDrawable) nativeWp).getBitmap();
                if (src != null && !src.isRecycled() && src.getWidth() > 0 && src.getHeight() > 0) {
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
                        WallpaperRenderer.drawCenterCroppedBitmap(canvas, drawSrc, targetW, targetH, bmpPaint, matrix);
                        return out;
                    } finally {
                        if (softwareCopy != null && !softwareCopy.isRecycled()) {
                            softwareCopy.recycle();
                        }
                    }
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

    private static boolean isMirroringNativeTelegramWallpaper(DesignConfig.State cfg) {
        return cfg != null && DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(resolveEffectiveMode(cfg));
    }

    private static void hookNativeWallpaperReload() {
        Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
        if (themeCls == null) return;
        Method reloadM = MappedReflect.resolveStaticMethod(themeCls, "Theme", "reloadWallpaper", boolean.class);
        if (reloadM == null) return;
        HMethod.hookMethod(reloadM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                NATIVE_WALLPAPER_EPOCH.incrementAndGet();
                if (active && isMirroringNativeTelegramWallpaper(DesignConfig.getState())) {
                    invalidateCache();
                    NATIVE_PRELOAD_EXECUTOR.execute(() -> {
                        Theme.getCachedWallpaper();
                        refreshAll();
                    });
                }
            }
        });
    }

    public static String resolveEffectiveMode(DesignConfig.State cfg) {
        if (cfg == null) return DesignConfig.MAIN_WALLPAPER_OFF;
        String m = DesignConfig.normalizeMainWallpaperMode(cfg.telegramMainWallpaperMode);
        if (DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(m)) {
            return DesignConfig.normalizeWallpaperMode(cfg.telegramChatWallpaperMode);
        }
        return m;
    }

    public static int resolveEffectiveBlur(DesignConfig.State cfg) {
        if (cfg == null) return 0;
        String m = DesignConfig.normalizeMainWallpaperMode(cfg.telegramMainWallpaperMode);
        if (DesignConfig.MAIN_WALLPAPER_OFF.equals(m)) return 0;
        if (DesignConfig.MAIN_WALLPAPER_SAME_AS_CHAT.equals(m)) {
            return Math.max(0, Math.min(25, cfg.telegramChatWallpaperBlur));
        }
        return Math.max(0, Math.min(25, cfg.telegramMainWallpaperBlur));
    }

    /**
     * Returns the {@code [0, 255]} alpha of the {@code windowBackgroundWhite} backdrop painted
     * over the main wallpaper during {@code DialogsActivity} search transitions. Telegram clears
     * {@code SearchViewPager}'s background once the open animation ends, relying on
     * {@code ContentView} painting {@code windowBackgroundWhite}.
     */
    public static int computeSearchOverlayAlpha(float searchProgress) {
        if (Float.isNaN(searchProgress) || searchProgress <= 0f) return 0;
        if (searchProgress >= 1f) return 255;
        return Math.round(searchProgress * 255f);
    }

    private static int resolveSearchBackdropColor(Snapshot snap) {
        int fallback = snap.isDark ? (snap.amoled ? 0xFF000000 : 0xFF1C242F) : 0xFFFFFFFF;
        return TelegramThemeEngine.getLiveWindowBackgroundWhiteColor(fallback);
    }

    private static void paintContentBackground(
            Canvas canvas,
            int width,
            int height,
            Snapshot snap,
            float searchProgress,
            Paint bitmapPaint,
            Paint overlayPaint,
            Matrix matrix) {
        if (canvas == null || width <= 0 || height <= 0 || snap == null) return;
        int searchAlpha = computeSearchOverlayAlpha(searchProgress);
        if (searchAlpha < 255) {
            paintSnapshotToCanvas(canvas, width, height, snap, bitmapPaint, overlayPaint, matrix);
        }
        if (searchAlpha > 0) {
            int bg = resolveSearchBackdropColor(snap);
            overlayPaint.setColor((searchAlpha << 24) | (bg & 0x00FFFFFF));
            canvas.drawRect(0f, 0f, width, height, overlayPaint);
        }
    }

    private static void paintSnapshotToCanvas(Canvas canvas, int width, int height, Snapshot snap, Paint bitmapPaint, Paint overlayPaint, Matrix matrix) {
        if (canvas == null || width <= 0 || height <= 0 || snap == null) return;
        if (snap.bitmap != null && !snap.bitmap.isRecycled()) {
            WallpaperRenderer.drawCenterCroppedBitmap(canvas, snap.bitmap, width, height, bitmapPaint, matrix);
        } else {
            int baseColor = snap.isDark ? (snap.amoled ? 0xFF000000 : 0xFF0F141B) : 0xFFF3F6FA;
            overlayPaint.setColor(baseColor);
            canvas.drawRect(0f, 0f, width, height, overlayPaint);
        }
    }

    static boolean isCustomDispatchDrawClass(Class<?> declaringCls) {
        return declaringCls != null && !declaringCls.getName().startsWith("android.");
    }

    static Snapshot resolveActiveSnapshotForContent(ViewGroup contentView) {
        return contentView != null ? CONTENT_SNAPSHOTS.get(contentView) : null;
    }

    private static boolean ensureContentViewDispatchDrawHooked(ViewGroup contentView) {
        if (contentView == null) return false;
        try {
            Method dd = ReflectHelper.findMethodInHierarchy(contentView.getClass(), "dispatchDraw", false, Canvas.class);
            if (dd == null || !isCustomDispatchDrawClass(dd.getDeclaringClass())) {
                return false;
            }
            Class<?> declaringCls = dd.getDeclaringClass();
            if (HOOKED_CONTENT_CLASSES.add(declaringCls)) {
                HMethod.hookMethod(dd, new BaseMethodHook() {
                    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    private final Matrix matrix = new Matrix();

                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!active || param.thisObject == null || param.args == null || param.args.length < 1) return;
                        if (!(param.args[0] instanceof Canvas) || !(param.thisObject instanceof View)) return;
                        View view = (View) param.thisObject;
                        Snapshot snap = CONTENT_SNAPSHOTS.get(view);
                        if (snap == null) return;
                        int w = view.getWidth();
                        int h = view.getHeight();
                        if (w <= 0 || h <= 0) return;
                        WeakReference<Object> dialogsRef = CONTENT_TO_DIALOGS.get(view);
                        Object dialogs = dialogsRef != null ? dialogsRef.get() : null;
                        float searchProgress = LiquidGlass.getDialogsSearchProgress(dialogs);
                        paintContentBackground((Canvas) param.args[0], w, h, snap, searchProgress, bmpPaint, overlayPaint, matrix);
                    }
                });
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void ensureBlurCaptureHooked(Object dialogsActivity) {
        if (dialogsActivity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        Field captureField = resolveCaptureField(dialogsActivity.getClass());
        if (captureField == null) return;
        try {
            Object captureObj = captureField.get(dialogsActivity);
            if (captureObj == null) return;
            CAPTURE_TO_DIALOGS.put(captureObj, new WeakReference<>(dialogsActivity));
            Class<?> capCls = captureObj.getClass();
            if (HOOKED_CAPTURE_CLASSES.add(capCls)) {
                Method captureMethod = findCaptureMethod(capCls);
                if (captureMethod != null) {
                    HMethod.hookMethod(captureMethod, new BaseMethodHook() {
                        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                        private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        private final Matrix matrix = new Matrix();

                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (!active || param.thisObject == null || param.args == null || param.args.length < 2) return;
                            if (!(param.args[0] instanceof Canvas) || !(param.args[1] instanceof RectF)) return;
                            WeakReference<Object> ref = CAPTURE_TO_DIALOGS.get(param.thisObject);
                            Object dialogs = ref != null ? ref.get() : null;
                            if (dialogs == null) return;

                            ViewGroup contentView = TelegramUiViewHelper.resolveFragmentView(dialogs, null);
                            if (contentView == null) return;
                            Snapshot snap = resolveActiveSnapshotForContent(contentView);
                            if (snap == null) return;
                            int w = contentView.getWidth();
                            int h = contentView.getHeight();
                            if (w <= 0 || h <= 0) return;

                            float searchProgress = LiquidGlass.getDialogsSearchProgress(dialogs);
                            Canvas canvas = (Canvas) param.args[0];
                            RectF rect = (RectF) param.args[1];
                            int sc = canvas.save();
                            try {
                                canvas.clipRect(rect);
                                paintContentBackground(canvas, w, h, snap, searchProgress, bmpPaint, overlayPaint, matrix);
                            } finally {
                                canvas.restoreToCount(sc);
                            }
                        }
                    });
                }
            }
        } catch (Throwable ignored) {
        }
    }

    static Field resolveCaptureField(Class<?> dialogsCls) {
        if (dialogsCls == null) return null;
        Object cached = CAPTURE_FIELD_CACHE.get(dialogsCls);
        if (cached == MISSING) return null;
        if (cached instanceof Field) return (Field) cached;

        for (Class<?> c = dialogsCls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> ft = f.getType();
                if (ft.isPrimitive() || ft.isArray() || View.class.isAssignableFrom(ft)) continue;
                boolean match = (ft.isInterface() && findCaptureMethodOnInterface(ft) != null)
                        || (!ft.isInterface() && findCaptureMethodOnClassInterfaces(ft) != null);
                if (match) {
                    f.setAccessible(true);
                    CAPTURE_FIELD_CACHE.put(dialogsCls, f);
                    return f;
                }
            }
        }
        CAPTURE_FIELD_CACHE.put(dialogsCls, MISSING);
        return null;
    }

    static Method findCaptureMethodOnInterface(Class<?> iface) {
        if (iface == null || !iface.isInterface()) return null;
        Method[] methods = iface.getDeclaredMethods();
        if (methods.length == 0 || methods.length > 4) return null;
        Method match = null;
        int count = 0;
        for (Method m : methods) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            Class<?>[] p = m.getParameterTypes();
            if (m.getReturnType() == void.class && p.length == 2 && p[0] == Canvas.class && p[1] == RectF.class) {
                match = m;
                count++;
            }
        }
        return count == 1 ? match : null;
    }

    private static Method findCaptureMethodOnClassInterfaces(Class<?> capCls) {
        for (Class<?> cur = capCls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Class<?> iface : cur.getInterfaces()) {
                Method ifaceMethod = findCaptureMethodOnInterface(iface);
                if (ifaceMethod != null) {
                    Method impl = ReflectHelper.findMethodExactIfExists(capCls, ifaceMethod.getName(), Canvas.class, RectF.class);
                    if (impl == null) {
                        impl = ReflectHelper.findMethodInHierarchy(capCls, ifaceMethod.getName(), false, Canvas.class, RectF.class);
                    }
                    if (impl != null) return impl;
                }
            }
        }
        return null;
    }

    static Method findCaptureMethod(Class<?> capCls) {
        if (capCls == null) return null;
        Method byIface = findCaptureMethodOnClassInterfaces(capCls);
        if (byIface != null) return byIface;
        Method match = null;
        int count = 0;
        for (Method m : capCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            Class<?>[] p = m.getParameterTypes();
            if (m.getReturnType() == void.class && p.length == 2 && p[0] == Canvas.class && p[1] == RectF.class) {
                match = m;
                count++;
            }
        }
        return count == 1 ? match : null;
    }

    private static void clearOpaqueListBackgrounds(ViewGroup contentView, DialogsState state) {
        for (int i = 0; i < contentView.getChildCount(); i++) {
            View child = contentView.getChildAt(i);
            if (!(child instanceof ViewGroup)) continue;
            ViewGroup vp = (ViewGroup) child;
            boolean hasRecycler = false;
            for (int j = 0; j < vp.getChildCount(); j++) {
                if (TelegramUiViewHelper.isRecyclerView(vp.getChildAt(j))) {
                    hasRecycler = true;
                    break;
                }
            }
            String name = child.getClass().getName();
            boolean isKnownPage = name.contains("ViewPage") || name.contains("DialogsActivity$");
            boolean isPageContainer = (hasRecycler && child.getClass().getSuperclass() == FrameLayout.class)
                    || isKnownPage;
            if (isPageContainer) {
                clearBackgroundWithSave(child, state);
                for (int j = 0; j < vp.getChildCount(); j++) {
                    View inner = vp.getChildAt(j);
                    if (TelegramUiViewHelper.isRecyclerView(inner)) {
                        clearBackgroundWithSave(inner, state);
                    }
                }
            }
        }
    }

    private static void clearBackgroundWithSave(View v, DialogsState state) {
        Drawable bg = v.getBackground();
        if (bg == null) return;
        synchronized (state) {
            if (state.clearedBackgrounds.isEmpty()) {
                state.clearedInDark = !Theme.isLight();
            }
            state.clearedBackgrounds.putIfAbsent(v, bg);
        }
        v.setBackground(null);
    }

    private static void restoreOpaqueListBackgrounds(DialogsState state) {
        if (state == null) return;
        boolean polarityChanged;
        synchronized (state) {
            boolean curDark = !Theme.isLight();
            polarityChanged = !state.clearedBackgrounds.isEmpty()
                    && state.clearedInDark != null
                    && state.clearedInDark.booleanValue() != curDark;
            if (!polarityChanged) {
                for (Map.Entry<View, Drawable> entry : state.clearedBackgrounds.entrySet()) {
                    View v = entry.getKey();
                    Drawable saved = entry.getValue();
                    if (v != null && saved != null && v.getBackground() == null) {
                        v.setBackground(saved);
                        v.invalidate();
                    }
                }
            }
            state.clearedBackgrounds.clear();
            state.clearedInDark = null;
        }
        if (polarityChanged) {
            Theme.refreshCurrentThemeColors();
        }
    }

    private static void suppressFadeViews(DialogsState state, ViewGroup contentView) {
        List<WeakReference<View>> matched = new ArrayList<>();
        for (int i = 0; i < contentView.getChildCount(); i++) {
            View child = contentView.getChildAt(i);
            if (child instanceof ViewGroup) continue;
            String clsName = child.getClass().getName();
            if (clsName.contains("TopBubblesFade")
                    || clsName.contains("FadeView")
                    || hasLinearGradientField(child)) {
                SUPPRESSED_FADE_VIEWS.put(child, Boolean.TRUE);
                if (!ensureFadeViewOnDrawHooked(child)) {
                    child.setAlpha(0f);
                }
                child.invalidate();
                matched.add(new WeakReference<>(child));
            }
        }
        synchronized (state) {
            state.fadeViews.clear();
            state.fadeViews.addAll(matched);
        }
    }

    private static boolean ensureFadeViewOnDrawHooked(View fadeView) {
        if (fadeView == null) return false;
        try {
            Method onDraw = ReflectHelper.findMethodInHierarchy(fadeView.getClass(), "onDraw", false, Canvas.class);
            if (onDraw == null || !isCustomDispatchDrawClass(onDraw.getDeclaringClass())) {
                return false;
            }
            Class<?> declaringCls = onDraw.getDeclaringClass();
            if (HOOKED_FADE_CLASSES.add(declaringCls)) {
                HMethod.hookMethod(onDraw, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (active && param.thisObject instanceof View
                                && SUPPRESSED_FADE_VIEWS.containsKey(param.thisObject)) {
                            param.setResult(null);
                        }
                    }
                });
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void restoreFadeViews(DialogsState state) {
        if (state == null) return;
        List<WeakReference<View>> refs;
        synchronized (state) {
            if (state.fadeViews.isEmpty()) return;
            refs = new ArrayList<>(state.fadeViews);
            state.fadeViews.clear();
        }
        for (WeakReference<View> ref : refs) {
            View fade = ref != null ? ref.get() : null;
            if (fade != null) {
                SUPPRESSED_FADE_VIEWS.remove(fade);
                if (!isFadeClassHooked(fade.getClass()) && fade.getAlpha() != 1f) {
                    fade.setAlpha(1f);
                }
                fade.invalidate();
            }
        }
    }

    private static boolean isFadeClassHooked(Class<?> viewCls) {
        for (Class<?> c = viewCls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
            if (HOOKED_FADE_CLASSES.contains(c)) return true;
        }
        return false;
    }

    private static boolean hasLinearGradientField(View v) {
        Class<?> cls = v.getClass();
        Boolean cached = LINEAR_GRADIENT_CLASS_CACHE.get(cls);
        if (cached != null) return cached;
        boolean found = false;
        for (Class<?> c = cls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == LinearGradient.class) {
                    found = true;
                    break;
                }
            }
            if (found) break;
        }
        LINEAR_GRADIENT_CLASS_CACHE.putIfAbsent(cls, found);
        return found;
    }

    private static void hookMainTabsFade() {
        Class<?> mainTabsCls = ClassLoad.getClass(ClassNames.MAIN_TABS_ACTIVITY, Utils.classLoader, false);
        if (mainTabsCls == null) return;

        cachedCheckUiFadeMethod = MappedReflect.probeInstanceMethod(
                mainTabsCls, "MainTabsActivity", "checkUi_fadeView");
        cachedIndexToPosMethod = MappedReflect.probeInstanceMethod(
                mainTabsCls, "MainTabsActivity", "indexToPosition", int.class);

        Method createM = MappedReflect.resolveMethod(mainTabsCls, "MainTabsActivity", "createView", Context.class);
        if (createM != null) {
            HMethod.hookMethod(createM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    ACTIVE_MAIN_TABS.put(param.thisObject, Boolean.TRUE);
                    syncMainTabsFade(param.thisObject);
                }
            });
        }

        Method fadeM = cachedCheckUiFadeMethod;
        if (fadeM != null) {
            HMethod.hookMethod(fadeM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    ACTIVE_MAIN_TABS.put(param.thisObject, Boolean.TRUE);
                    if (active) {
                        applyChatsTabFadeSuppression(param.thisObject);
                    }
                }
            });
        }
    }

    private static void syncMainTabsFade(Object mainTabs) {
        if (mainTabs == null) return;
        if (active) {
            applyChatsTabFadeSuppression(mainTabs);
        } else {
            Method m = cachedCheckUiFadeMethod;
            if (m != null) {
                try {
                    m.invoke(mainTabs);
                } catch (Throwable ignored) {}
            } else {
                Object fv = MappedReflect.getObject(mainTabs, "MainTabsActivity", "fadeView");
                if (fv instanceof View) ((View) fv).setAlpha(1f);
            }
        }
    }

    private static void applyChatsTabFadeSuppression(Object mainTabs) {
        Object fvObj = MappedReflect.getObject(mainTabs, "MainTabsActivity", "fadeView");
        if (!(fvObj instanceof View)) return;
        View fadeView = (View) fvObj;
        if (isOnChatsTab(mainTabs)) {
            fadeView.setAlpha(0f);
        }
    }

    private static boolean isOnChatsTab(Object mainTabs) {
        try {
            Object vp = MappedReflect.getObject(mainTabs, "ViewPagerActivity", "viewPager");
            if (vp == null) return true;
            Method idxToPos = cachedIndexToPosMethod;
            int chatsPos = 0;
            if (idxToPos != null) {
                Object res = idxToPos.invoke(mainTabs, 0);
                if (res instanceof Integer) chatsPos = (Integer) res;
            }
            Method curPosM = cachedVpGetCurrentPosMethod;
            if (curPosM == null) {
                curPosM = MappedReflect.resolveMethodInHierarchy(
                        vp.getClass(), "ViewPagerFixed", "getCurrentPosition");
                cachedVpGetCurrentPosMethod = curPosM;
            }
            if (curPosM != null && curPosM.getReturnType() == int.class) {
                Object res = curPosM.invoke(vp);
                if (res instanceof Integer) {
                    return ((Integer) res) == chatsPos;
                }
            }
        } catch (Throwable ignored) {}
        return true;
    }

    private static boolean isInsideActiveMainDialogs(View v) {
        ViewParent p = v.getParent();
        for (int depth = 0; depth < 6 && p != null; depth++) {
            if (p instanceof View && CONTENT_SNAPSHOTS.containsKey(p)) {
                return true;
            }
            p = p.getParent();
        }
        return false;
    }

    private static void hookDialogCellFadePaints() {
        Class<?> dcCls = ClassLoad.getClass(ClassNames.DIALOG_CELL, Utils.classLoader, false);
        if (dcCls == null) return;
        Field fadeF = MappedReflect.resolveField(dcCls, "DialogCell", "fadePaint");
        if (fadeF == null || Modifier.isStatic(fadeF.getModifiers()) || fadeF.getType() != Paint.class) {
            return;
        }
        Method onDraw = ReflectHelper.findMethodExactIfExists(dcCls, "onDraw", Canvas.class);
        if (onDraw == null) return;
        final Field fadePaintField = fadeF;
        HMethod.hookMethod(onDraw, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!active || CONTENT_SNAPSHOTS.isEmpty() || !(param.thisObject instanceof View)) return;
                if (!isInsideActiveMainDialogs((View) param.thisObject)) return;
                try {
                    Paint p = (Paint) fadePaintField.get(param.thisObject);
                    if (p != null && p.getShader() instanceof LinearGradient) {
                        param.setObjectExtra(EXTRA_SAVED_FADE_ALPHA, p.getAlpha());
                        p.setAlpha(0);
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Object saved = param.getObjectExtra(EXTRA_SAVED_FADE_ALPHA);
                if (!(saved instanceof Integer) || param.thisObject == null) return;
                try {
                    Paint p = (Paint) fadePaintField.get(param.thisObject);
                    if (p != null) {
                        p.setAlpha((Integer) saved);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }
}
