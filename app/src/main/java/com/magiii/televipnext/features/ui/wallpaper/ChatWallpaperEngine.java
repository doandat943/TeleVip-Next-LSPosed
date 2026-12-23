package com.magiii.televipnext.features.ui.wallpaper;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.DesignLayerPolicy;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.theming.TelegramUiViewHelper;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
/**
 * Native Telegram Chat Wallpaper Replacement Engine.
 * <p>
 * Hooks {@code Theme.getCachedWallpaper()} and {@code Theme.getCachedWallpaperNonBlocking()}
 * to return a cached {@link BitmapDrawable} synthesized directly from
 * TeleVip Next's active 3-Axis Design System (ambient 4-corner mesh gradient, procedural cultural /
 * geometric pattern, or user-chosen gallery photo). Because the drawable feeds Telegram's own
 * {@code SizeNotifierFrameLayout.backgroundView}, Telegram 13.4+ Liquid Glass chat headers, pinned
 * message bars, composer pills, and service-message pill colors all adapt &amp; blur against the
 * replaced wallpaper natively at full frame rate.
 */
public final class ChatWallpaperEngine {

    private static final Object CACHE_LOCK = new Object();
    private static final int MAX_PER_CHAT_CACHE = 6;
    private static final String MODE_ATMOSPHERE_BACKDROP = "atmosphere_backdrop";
    private static final String EXTRA_BEFORE_HIT = "tv_cwe_before_hit";
    private static final ThreadLocal<Boolean> IN_INTERNAL_SET_BG = new ThreadLocal<>();
    private static volatile boolean initialized = false;
    private static volatile boolean hooksInstalled = false;
    private static volatile boolean tdMethodsResolved = false;
    private static volatile Method cachedSetBgMethod;
    private static volatile Method cachedLoadWpMethod;
    private static volatile Method cachedReloadWpMethod;
    private static final WallpaperBitmapSlot<BitmapDrawable> GLOBAL_SLOT = new WallpaperBitmapSlot<>(
            ChatWallpaperEngine::isValidDrawable,
            d -> {
                if (d != null && d.getBitmap() != null && !d.getBitmap().isRecycled()) {
                    d.getBitmap().recycle();
                }
            });
    private static final Map<String, BitmapDrawable> perChatDrawableCache =
            new LinkedHashMap<>(8, 0.75f, true);
    private static final Set<String> inFlightPerChatKeys = new HashSet<>();

    /** Tagged drawable returned by TeleVip so native-wallpaper blur never double-blurs it. */
    private static final class TeleVipWallpaperDrawable extends BitmapDrawable {
        TeleVipWallpaperDrawable(Resources res, Bitmap bitmap) {
            super(res, bitmap);
        }
    }

    private static final class GlobalWallpaperSpec {
        final String mode;
        final ColorTokens tokens;
        final AtmospherePack pack;
        final boolean amoled;
        final int blur;
        final String key;

        GlobalWallpaperSpec(String mode, ColorTokens tokens, AtmospherePack pack, boolean amoled, int blur, String key) {
            this.mode = mode;
            this.tokens = tokens;
            this.pack = pack;
            this.amoled = amoled;
            this.blur = blur;
            this.key = key;
        }
    }

    private ChatWallpaperEngine() {}

    public static void init() {
        if (initialized) return;
        synchronized (ChatWallpaperEngine.class) {
            if (initialized) return;
            initialized = true;
        }
        DesignConfig.addListener(ChatWallpaperEngine::ensureHooksIfNeeded);
        ChatWallpaperConfig.addListener(ChatWallpaperEngine::ensureHooksIfNeeded);
        ensureHooksIfNeeded();
    }

    public static boolean isAnyWallpaperOverrideConfigured(DesignConfig.State st) {
        return isWallpaperOverrideActive(st) || ChatWallpaperConfig.countOverrides() > 0;
    }

    /** Returns {@code true} when {@code chatActivityObj} has an active per-chat wallpaper override. */
    public static boolean hasPerChatOverride(Object chatActivityObj) {
        if (chatActivityObj == null || ChatWallpaperConfig.countOverrides() == 0) {
            return false;
        }
        try {
            ChatActivity ca = new ChatActivity(chatActivityObj);
            long dialogId = ca.getDialogId();
            if (dialogId == 0L) return false;
            return ChatWallpaperConfig.getOverride(ca.getCurrentAccount(), dialogId) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void ensureHooksIfNeeded() {
        if (hooksInstalled) return;
        if (!isAnyWallpaperOverrideConfigured(DesignConfig.getState())) {
            return;
        }
        synchronized (ChatWallpaperEngine.class) {
            if (hooksInstalled) return;
            hooksInstalled = true;
        }
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls != null) {
                hookWallpaperGetter(
                        MappedReflect.resolveStaticMethod(themeCls, "Theme", "getCachedWallpaper"), false);
                hookWallpaperGetter(
                        MappedReflect.resolveStaticMethod(themeCls, "Theme", "getCachedWallpaperNonBlocking"), true);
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

            ensureThemeDelegateMethods(tdCls);
            Method getM = MappedReflect.resolveInstanceMethod(tdCls, "ChatActivity$ThemeDelegate", "getWallpaperDrawable");
            if (getM != null) {
                HMethod.hookMethod(getM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        BitmapDrawable hit = resolveEffectiveChatDrawable(param.thisObject);
                        if (hit != null) {
                            param.setResult(hit);
                        }
                    }
                });
            }

            Method setBgM = cachedSetBgMethod;
            if (setBgM != null) {
                HMethod.hookMethod(setBgM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(IN_INTERNAL_SET_BG.get())) return;
                        if (param.args == null || param.args.length == 0) return;
                        BitmapDrawable hit = resolveEffectiveChatDrawable(param.thisObject);
                        if (hit != null && param.args[0] != hit) {
                            param.args[0] = hit;
                            writeCurrentWallpaperField(param.thisObject, hit);
                        }
                    }
                });
            }

            Method loadWpM = cachedLoadWpMethod;
            if (loadWpM != null) {
                HMethod.hookMethod(loadWpM, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        BitmapDrawable hit = resolveEffectiveChatDrawable(param.thisObject);
                        if (hit != null) {
                            writeCurrentWallpaperField(param.thisObject, hit);
                            invokeSetBackgroundDrawable(param.thisObject, hit);
                            invalidateChatBackground(resolveChatActivityFromDelegate(param.thisObject));
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void ensureThemeDelegateMethods(Class<?> tdCls) {
        if (tdMethodsResolved || tdCls == null) return;
        cachedSetBgMethod = MappedReflect.resolveInstanceMethod(
                tdCls, "ChatActivity$ThemeDelegate", "setBackgroundDrawable", android.graphics.drawable.Drawable.class);
        cachedReloadWpMethod = MappedReflect.resolveInstanceMethod(
                tdCls, "ChatActivity$ThemeDelegate", "reloadWallpaper");
        String loadWpName = Obfuscate.getMethodName("ChatActivity$ThemeDelegate", "loadWallpaper");
        if (loadWpName != null && !loadWpName.isEmpty()) {
            for (Method m : tdCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) && loadWpName.equals(m.getName())
                        && (m.getParameterCount() == 3 || m.getParameterCount() == 4)) {
                    m.setAccessible(true);
                    cachedLoadWpMethod = m;
                    if (m.getParameterCount() == 3) break;
                }
            }
        }
        tdMethodsResolved = true;
    }

    private static Object resolveChatActivityFromDelegate(Object themeDelegate) {
        Object ref = MappedReflect.getObject(themeDelegate, "ChatActivity$ThemeDelegate", "this$0");
        if (ref instanceof java.lang.ref.WeakReference) {
            return ((java.lang.ref.WeakReference<?>) ref).get();
        }
        return ref;
    }

    private static void writeCurrentWallpaperField(Object themeDelegate, Object drawable) {
        MappedReflect.setObject(themeDelegate, "ChatActivity$ThemeDelegate", "currentWallpaper", drawable);
    }

    private static void invokeSetBackgroundDrawable(Object themeDelegate, Object drawable) {
        if (themeDelegate == null) return;
        try {
            ensureThemeDelegateMethods(themeDelegate.getClass());
            Method m = cachedSetBgMethod;
            if (m != null) {
                IN_INTERNAL_SET_BG.set(Boolean.TRUE);
                try {
                    m.invoke(themeDelegate, drawable);
                } finally {
                    IN_INTERNAL_SET_BG.remove();
                }
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isValidDrawable(BitmapDrawable drawable) {
        if (drawable == null) return false;
        Bitmap bmp = drawable.getBitmap();
        return bmp != null && !bmp.isRecycled();
    }

    /**
     * Resolves the effective wallpaper mode currently displayed by {@code chatActivityObj}
     * (per-chat override takes precedence over global {@link DesignConfig.State#telegramChatWallpaperMode}).
     */
    private static BitmapDrawable resolveEffectiveChatDrawable(Object themeDelegate) {
        boolean hasPerChat = ChatWallpaperConfig.countOverrides() > 0;
        if (!hasPerChat) {
            DesignConfig.State st = DesignConfig.getState();
            boolean isDark = !Theme.isLight();
            if (!ChatWallpaperConfig.isOverrideGroupThemeWallpapers() || !shouldReplaceGlobalWallpaper(st, isDark)) {
                return null;
            }
            Object caObj = resolveChatActivityFromDelegate(themeDelegate);
            if (caObj == null || new ChatActivity(caObj).getDialogId() == 0L) return null;
            return resolveWallpaperDrawable(st, isDark, false);
        }
        Object caObj = resolveChatActivityFromDelegate(themeDelegate);
        if (caObj == null) return null;
        ChatActivity ca = new ChatActivity(caObj);
        long dialogId = ca.getDialogId();
        if (dialogId == 0L) return null;
        int account = ca.getCurrentAccount();

        ChatWallpaperConfig.ChatOverride ov = ChatWallpaperConfig.getOverride(account, dialogId);
        if (ov != null) {
            return resolvePerChatDrawable(themeDelegate, account, dialogId, ov);
        }
        DesignConfig.State st = DesignConfig.getState();
        boolean isDark = !Theme.isLight();
        if (ChatWallpaperConfig.isOverrideGroupThemeWallpapers() && shouldReplaceGlobalWallpaper(st, isDark)) {
            return resolveWallpaperDrawable(st, isDark, false);
        }
        return null;
    }

    private static BitmapDrawable resolvePerChatDrawable(
            Object themeDelegate,
            int account,
            long dialogId,
            ChatWallpaperConfig.ChatOverride ov) {
        final Context ctx = AndroidHelpers.resolveContext(null);
        final Resources res = ctx != null ? ctx.getResources() : Resources.getSystem();
        final boolean isDark = !Theme.isLight();
        final DesignConfig.State st = DesignConfig.getState();
        final ColorTokens tokens = PaletteEngine.resolve(!isDark);
        final AtmospherePack pack = (st != null && st.applyAtmosphereToTelegram)
                ? AtmosphereEngine.resolveActivePack()
                : AtmospherePacks.NONE;
        final boolean amoled = st != null && st.amoledBlackTelegram && isDark;
        final int blur = st != null ? Math.max(0, Math.min(25, st.telegramChatWallpaperBlur)) : 0;
        final String mode = ov.mode;
        final String cacheKey = ChatWallpaperConfig.dialogKey(account, dialogId) + "|"
                + WallpaperRenderer.buildCacheKey(mode, isDark, amoled, tokens, pack, ov.imageVersion)
                + "|b" + blur;

        synchronized (CACHE_LOCK) {
            BitmapDrawable hit = perChatDrawableCache.get(cacheKey);
            if (isValidDrawable(hit)) {
                return hit;
            }
            if (!inFlightPerChatKeys.contains(cacheKey)) {
                inFlightPerChatKeys.add(cacheKey);
                final WeakReference<Object> tdRef = new WeakReference<>(themeDelegate);
                final File customFile = ChatWallpaperConfig.getPerChatWallpaperFile(ctx, account, dialogId);
                WallpaperRenderer.executor().execute(() -> buildPerChatAsync(
                        res, mode, customFile, tokens, pack, isDark, amoled, blur, cacheKey, tdRef));
            }
        }
        return null;
    }

    private static void buildPerChatAsync(
            Resources res,
            String mode,
            File customFile,
            ColorTokens tokens,
            AtmospherePack pack,
            boolean isDark,
            boolean amoled,
            int blur,
            String cacheKey,
            WeakReference<Object> tdRef) {
        try {
            Bitmap bmp = WallpaperRenderer.buildWallpaperBitmap(mode, customFile, tokens, pack, isDark, amoled);
            if (bmp == null) {
                synchronized (CACHE_LOCK) {
                    inFlightPerChatKeys.remove(cacheKey);
                }
                return;
            }
            Bitmap finalBmp = blur > 0 ? WallpaperRenderer.blurBitmap(bmp, blur) : bmp;
            if (finalBmp != bmp && !bmp.isRecycled()) {
                bmp.recycle();
            }
            BitmapDrawable drawable = new TeleVipWallpaperDrawable(res, finalBmp);
            if (!putPerChatCache(cacheKey, drawable)) {
                return;
            }
            MainThread.post(() -> {
                Object td = tdRef != null ? tdRef.get() : null;
                if (td != null) {
                    writeCurrentWallpaperField(td, drawable);
                    invokeSetBackgroundDrawable(td, drawable);
                    invalidateChatBackground(resolveChatActivityFromDelegate(td));
                }
            });
        } catch (Throwable t) {
            synchronized (CACHE_LOCK) {
                inFlightPerChatKeys.remove(cacheKey);
            }
            Logger.e(t);
        }
    }

    private static boolean putPerChatCache(String cacheKey, BitmapDrawable drawable) {
        boolean accepted;
        synchronized (CACHE_LOCK) {
            accepted = inFlightPerChatKeys.remove(cacheKey);
            if (accepted) {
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
            }
        }
        if (!accepted && drawable != null && drawable.getBitmap() != null && !drawable.getBitmap().isRecycled()) {
            drawable.getBitmap().recycle();
        }
        return accepted;
    }

    /**
     * Re-applies or clears the effective wallpaper directly onto an open {@code ChatActivity}'s
     * {@code ThemeDelegate} so changes from {@link PerChatWallpaperSheet} appear immediately.
     */
    public static void applyLiveToChatActivity(Object chatActivityObj) {
        applyLiveToChatActivity(chatActivityObj, true);
    }

    /**
     * Re-applies the active global or per-chat wallpaper onto an open {@code ChatActivity}'s
     * {@code ThemeDelegate} without discarding per-chat bitmap cache entries.
     */
    public static void applyGlobalLiveToChatActivity(Object chatActivityObj) {
        applyLiveToChatActivity(chatActivityObj, false);
    }

    private static void applyLiveToChatActivity(Object chatActivityObj, boolean invalidatePerChat) {
        if (chatActivityObj == null) return;
        ensureHooksIfNeeded();
        ChatActivity ca = new ChatActivity(chatActivityObj);
        long dialogId = ca.getDialogId();
        int account = ca.getCurrentAccount();
        if (invalidatePerChat) {
            invalidatePerChatCache(account, dialogId);
        }
        try {
            Object td = MappedReflect.getObject(chatActivityObj, "ChatActivity", "themeDelegate");
            if (td == null) {
                invalidateChatBackground(chatActivityObj);
                if (invalidatePerChat) {
                    Theme.reloadWallpaper();
                }
                return;
            }

            BitmapDrawable effective = resolveEffectiveChatDrawable(td);
            if (effective != null) {
                writeCurrentWallpaperField(td, effective);
                invokeSetBackgroundDrawable(td, effective);
                invalidateChatBackground(chatActivityObj);
                return;
            }

            // Override removed or reverting to chat theme / global Telegram wallpaper
            if (dialogId != 0L && ChatWallpaperConfig.getOverride(account, dialogId) != null) {
                // Async render in progress; buildPerChatAsync will invalidate once ready
                return;
            }

            writeCurrentWallpaperField(td, null);
            ensureThemeDelegateMethods(td.getClass());
            Object curTheme = MappedReflect.getObject(td, "ChatActivity$ThemeDelegate", "currentTheme");
            Object nativeWp = MappedReflect.getObject(td, "ChatActivity$ThemeDelegate", "wallpaper");
            Method loadM = cachedLoadWpMethod;
            if (loadM != null && (curTheme != null || nativeWp != null)) {
                loadM.invoke(td, curTheme, nativeWp, false);
            } else {
                DesignConfig.State st = DesignConfig.getState();
                boolean isDark = !Theme.isLight();
                BitmapDrawable globalWarm = shouldReplaceGlobalWallpaper(st, isDark)
                        ? peekWarmDrawable(st, isDark)
                        : null;
                if (globalWarm != null) {
                    invokeSetBackgroundDrawable(td, globalWarm);
                } else {
                    Method reloadM = cachedReloadWpMethod;
                    if (reloadM != null) {
                        reloadM.invoke(td);
                    }
                }
            }
            invalidateChatBackground(chatActivityObj);
            if (invalidatePerChat && !isWallpaperOverrideActive(DesignConfig.getState())) {
                Theme.reloadWallpaper();
            }
        } catch (Throwable t) {
            Logger.e(t);
            invalidateChatBackground(chatActivityObj);
            if (invalidatePerChat) {
                Theme.reloadWallpaper();
            }
        }
    }

    private static void invalidateChatBackground(Object chatActivityObj) {
        if (chatActivityObj == null) return;
        try {
            ViewGroup vg = TelegramUiViewHelper.resolveFragmentView(chatActivityObj, null);
            if (vg != null) {
                vg.invalidate();
                for (int i = 0, n = vg.getChildCount(); i < n; i++) {
                    View child = vg.getChildAt(i);
                    if (child != null) child.invalidate();
                }
            }
            Object listObj = MappedReflect.getObject(chatActivityObj, "ChatActivity", "chatListView");
            if (listObj instanceof View) {
                ((View) listObj).invalidate();
            }
            Object abObj = MappedReflect.getObject(chatActivityObj, "BaseFragment", "actionBar");
            if (abObj instanceof View) {
                ((View) abObj).invalidate();
            }
        } catch (Throwable ignored) {}
    }

    private static void hookWallpaperGetter(Method m, final boolean isNonBlocking) {
        if (m == null) return;

        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                DesignConfig.State st = DesignConfig.getState();
                boolean isDark = !Theme.isLight();
                if (!shouldReplaceGlobalWallpaper(st, isDark)) return;
                try {
                    BitmapDrawable hit = peekWarmDrawable(st, isDark);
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
                Object rawRes = param.getResult();
                boolean isDark = !Theme.isLight();
                if (shouldReplaceGlobalWallpaper(st, isDark)) {
                    try {
                        boolean allowBlocking = !isNonBlocking && !MainThread.isMainThread();
                        BitmapDrawable replacement = resolveWallpaperDrawable(st, isDark, allowBlocking);
                        if (replacement != null && rawRes != replacement) {
                            param.setResult(replacement);
                        }
                    } catch (Throwable ignored) {}
                    return;
                }
                int blur = st != null ? Math.max(0, Math.min(25, st.telegramChatWallpaperBlur)) : 0;
                if (blur > 0 && rawRes instanceof Drawable && !(rawRes instanceof TeleVipWallpaperDrawable)) {
                    try {
                        BitmapDrawable blurred = resolveBlurredNativeWallpaper((Drawable) rawRes, st, isDark, blur);
                        if (blurred != null) {
                            param.setResult(blurred);
                        }
                    } catch (Throwable ignored) {}
                }
            }
        });
    }

    public static boolean isCustomWallpaperModeActive(DesignConfig.State st) {
        if (st == null) return false;
        String mode = DesignConfig.normalizeWallpaperMode(st.telegramChatWallpaperMode);
        return !DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode);
    }

    public static boolean isAtmosphereBackdropWallpaperActive(DesignConfig.State st, boolean isDark) {
        if (st == null || !st.applyAtmosphereToTelegram || !st.applyAtmosphereChatBg || !st.atmosphereBackdrop) {
            return false;
        }
        AtmospherePack pack = AtmosphereEngine.resolveActivePack();
        return DesignLayerPolicy.shouldShowTelegramChatBackdrop(st, pack, isDark, false);
    }

    private static boolean shouldReplaceGlobalWallpaper(DesignConfig.State st, boolean isDark) {
        return isCustomWallpaperModeActive(st) || isAtmosphereBackdropWallpaperActive(st, isDark);
    }

    /** Non-blocking warm-up so Telegram's Liquid Glass backgroundView receives the Atmosphere backdrop promptly. */
    public static void prewarmGlobalIfNeeded(DesignConfig.State st, boolean isDark) {
        ensureHooksIfNeeded();
        if (shouldReplaceGlobalWallpaper(st, isDark)) {
            resolveWallpaperDrawable(st, isDark, false);
        }
    }

    public static boolean isWallpaperOverrideActive(DesignConfig.State st) {
        if (st == null) return false;
        return isCustomWallpaperModeActive(st)
                || st.telegramChatWallpaperBlur > 0
                || (st.applyAtmosphereToTelegram
                        && st.applyAtmosphereChatBg
                        && st.atmosphereBackdrop
                        && !AtmosphereEngine.MODE_OFF.equals(AtmosphereEngine.normalizeMode(st.atmosphereMode)));
    }

    public static void invalidateCache() {
        GLOBAL_SLOT.invalidate();
        synchronized (CACHE_LOCK) {
            perChatDrawableCache.clear();
            inFlightPerChatKeys.clear();
        }
    }

    public static void invalidatePerChatCache(int account, long dialogId) {
        String prefix = ChatWallpaperConfig.dialogKey(account, dialogId) + "|";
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

    private static GlobalWallpaperSpec buildGlobalSpec(DesignConfig.State st, boolean isDark) {
        String mode = DesignConfig.normalizeWallpaperMode(st.telegramChatWallpaperMode);
        if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode)) {
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            if (DesignLayerPolicy.shouldShowTelegramChatBackdrop(st, pack, isDark, false)) {
                int blur = Math.max(0, Math.min(25, st.telegramChatWallpaperBlur));
                String key = "atm_backdrop|" + pack.id + "|" + isDark + "|b" + blur;
                return new GlobalWallpaperSpec(MODE_ATMOSPHERE_BACKDROP, null, pack, false, blur, key);
            }
            return null;
        }
        ColorTokens tokens = PaletteEngine.resolve(!isDark);
        AtmospherePack pack = st.applyAtmosphereToTelegram
                ? AtmosphereEngine.resolveActivePack()
                : AtmospherePacks.NONE;
        boolean amoled = st.amoledBlackTelegram && isDark;
        int blur = Math.max(0, Math.min(25, st.telegramChatWallpaperBlur));
        String key = WallpaperRenderer.buildCacheKey(
                mode, isDark, amoled, tokens, pack, st.telegramChatWallpaperImageVer) + "|b" + blur;
        return new GlobalWallpaperSpec(mode, tokens, pack, amoled, blur, key);
    }

    private static int[] resolveFullDisplayDimensions(Context ctx, Resources res) {
        if (ctx != null) {
            try {
                WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Rect bounds = wm.getCurrentWindowMetrics().getBounds();
                        if (bounds.width() > 0 && bounds.height() > 0) {
                            return new int[]{bounds.width(), bounds.height()};
                        }
                    } else {
                        Display display = wm.getDefaultDisplay();
                        if (display != null) {
                            DisplayMetrics real = new DisplayMetrics();
                            display.getRealMetrics(real);
                            if (real.widthPixels > 0 && real.heightPixels > 0) {
                                return new int[]{real.widthPixels, real.heightPixels};
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        DisplayMetrics dm = res != null ? res.getDisplayMetrics() : null;
        return new int[]{
                dm != null ? dm.widthPixels : 0,
                dm != null ? dm.heightPixels : 0
        };
    }

    private static Bitmap renderSpecBitmap(Context ctx, Resources res, GlobalWallpaperSpec spec, boolean isDark) {
        if (MODE_ATMOSPHERE_BACKDROP.equals(spec.mode)) {
            DisplayMetrics dm = res != null ? res.getDisplayMetrics() : null;
            int[] fullDims = resolveFullDisplayDimensions(ctx, res);
            return WallpaperRenderer.buildAtmosphereBackdropBitmap(
                    spec.pack,
                    !isDark,
                    fullDims[0],
                    fullDims[1],
                    dm != null ? dm.density : 0f);
        }
        return WallpaperRenderer.buildWallpaperBitmap(
                spec.mode, WallpaperStorage.getChatWallpaperFile(ctx), spec.tokens, spec.pack, isDark, spec.amoled);
    }

    private static BitmapDrawable resolveBlurredNativeWallpaper(
            Drawable nativeWp, DesignConfig.State st, boolean isDark, int blur) {
        Context ctx = AndroidHelpers.resolveContext(null);
        Resources res = ctx != null ? ctx.getResources() : Resources.getSystem();
        boolean amoled = st != null && st.amoledBlackTelegram && isDark;
        android.util.DisplayMetrics dm = res != null ? res.getDisplayMetrics() : null;
        int preDiv = WallpaperRenderer.resolveBlurScaleDiv(blur);
        int[] size = WallpaperRenderer.computeNativeBlurCaptureSize(
                0, 0, dm != null ? dm.widthPixels : 0, dm != null ? dm.heightPixels : 0, blur);
        Object stableIdentity = nativeWp;
        if (nativeWp instanceof BitmapDrawable) {
            Bitmap inner = ((BitmapDrawable) nativeWp).getBitmap();
            if (inner != null && !inner.isRecycled()) {
                stableIdentity = inner;
            }
        }
        String key = "tg_chat_blur|" + System.identityHashCode(stableIdentity)
                + "|" + nativeWp.getClass().getName()
                + "|" + size[0] + "x" + size[1]
                + "|b" + blur + "|" + isDark + "|" + amoled;

        WallpaperBitmapSlot.LookupResult<BitmapDrawable> lookup = GLOBAL_SLOT.lookupOrClaim(key, isDark, true);
        if (lookup.exactHit) {
            return lookup.value;
        }
        if (lookup.shouldDispatch) {
            final Bitmap asyncBitmapSrc = (nativeWp instanceof BitmapDrawable)
                    ? ((BitmapDrawable) nativeWp).getBitmap()
                    : null;
            final boolean useAsyncBitmap = asyncBitmapSrc != null && !asyncBitmapSrc.isRecycled();
            final Bitmap preRasterized = useAsyncBitmap
                    ? null
                    : WallpaperRenderer.rasterizeNativeWallpaperDrawable(nativeWp, size[0], size[1]);
            if (useAsyncBitmap || preRasterized != null) {
                WallpaperRenderer.executor().execute(() -> {
                    Bitmap raw = preRasterized;
                    try {
                        if (useAsyncBitmap) {
                            raw = WallpaperRenderer.rasterizeBitmapForBlur(asyncBitmapSrc, size[0], size[1]);
                            if (raw == null) {
                                GLOBAL_SLOT.failInFlight(key);
                                return;
                            }
                        }
                        Bitmap blurred = WallpaperRenderer.blurPreScaledBitmap(raw, blur, preDiv);
                        if (blurred != null && blurred != raw && !raw.isRecycled()) {
                            raw.recycle();
                        }
                        Bitmap finalBmp = blurred != null ? blurred : raw;
                        BitmapDrawable drawable = new TeleVipWallpaperDrawable(res, finalBmp);
                        if (GLOBAL_SLOT.completeInFlight(key, isDark, drawable)) {
                            MainThread.post(() -> {
                                Theme.reloadWallpaper();
                                TelegramAtmosphereHook.applyGlobalWallpaperLiveAll();
                            });
                        }
                    } catch (Throwable t) {
                        GLOBAL_SLOT.failInFlight(key);
                        if (raw != null && !raw.isRecycled()) {
                            raw.recycle();
                        }
                        Logger.e(t);
                    }
                });
            } else {
                GLOBAL_SLOT.failInFlight(key);
            }
        }
        return lookup.value;
    }

    private static BitmapDrawable peekWarmDrawable(DesignConfig.State st, boolean isDark) {
        GlobalWallpaperSpec spec = buildGlobalSpec(st, isDark);
        return spec != null ? GLOBAL_SLOT.peekExact(spec.key) : null;
    }

    private static BitmapDrawable resolveWallpaperDrawable(
            DesignConfig.State st, boolean isDark, boolean allowBlockingBuild) {
        final GlobalWallpaperSpec spec = buildGlobalSpec(st, isDark);
        if (spec == null) {
            return null;
        }
        final Context ctx = AndroidHelpers.resolveContext(null);
        final Resources res = ctx != null ? ctx.getResources() : Resources.getSystem();

        WallpaperBitmapSlot.LookupResult<BitmapDrawable> lookup =
                GLOBAL_SLOT.lookupOrClaim(spec.key, isDark, !allowBlockingBuild);
        if (lookup.exactHit) {
            return lookup.value;
        }
        if (!allowBlockingBuild) {
            if (lookup.shouldDispatch) {
                WallpaperRenderer.executor().execute(() -> buildAndCacheAsync(ctx, res, spec, isDark));
            }
            return lookup.value;
        }

        // Background-thread blocking render (outside cache lock so UI thread never stalls)
        Bitmap bmp = renderSpecBitmap(ctx, res, spec, isDark);
        if (bmp == null) return null;
        Bitmap finalBmp = spec.blur > 0 ? WallpaperRenderer.blurBitmap(bmp, spec.blur) : bmp;
        if (finalBmp != bmp && !bmp.isRecycled()) {
            bmp.recycle();
        }
        BitmapDrawable drawable = new TeleVipWallpaperDrawable(res, finalBmp);
        GLOBAL_SLOT.putImmediate(spec.key, isDark, drawable);
        return drawable;
    }

    private static void buildAndCacheAsync(
            Context ctx, Resources res, GlobalWallpaperSpec spec, boolean isDark) {
        try {
            Bitmap bmp = renderSpecBitmap(ctx, res, spec, isDark);
            if (bmp == null) {
                GLOBAL_SLOT.failInFlight(spec.key);
                return;
            }
            Bitmap finalBmp = spec.blur > 0 ? WallpaperRenderer.blurBitmap(bmp, spec.blur) : bmp;
            if (finalBmp != bmp && !bmp.isRecycled()) {
                bmp.recycle();
            }
            BitmapDrawable drawable = new TeleVipWallpaperDrawable(res, finalBmp);
            if (GLOBAL_SLOT.completeInFlight(spec.key, isDark, drawable)) {
                MainThread.post(() -> {
                    Theme.reloadWallpaper();
                    TelegramAtmosphereHook.applyGlobalWallpaperLiveAll();
                });
            }
        } catch (Throwable t) {
            GLOBAL_SLOT.failInFlight(spec.key);
            Logger.e(t);
        }
    }
}
