package com.magiii.televipnext.features.ui.theming;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.magiii.televipnext.core.utils.MainThread;
/**
 * Unified opt-in projection of TeleVip Next's active {@link AtmospherePack} (all 8 cultural &amp;
 * holiday packs: Việt Nam Nón Lá, Tết, Christmas, Mid-Autumn, Sakura, Korea Autumn, Halloween,
 * New Year Fireworks) across Telegram's native surfaces:
 * <ul>
 *     <li>{@code DialogsActivity}: top-edge cultural garland positioned cleanly beneath the status
 *         bar, subtle full-screen falling particles across the chat list, and a live-tracked title
 *         hat/crown perched onto the actual {@code "Telegram"} title (supporting both Stories-enabled
 *         {@code DialogStoriesCell} and standard {@code ActionBar.titleTextView})</li>
 *     <li>{@code ChatActivity}: full-screen falling particles mounted directly above the chat
 *         wallpaper layers and right behind {@code chatListView} (behind message bubbles)</li>
 *     <li>Legacy {@code DrawerLayoutContainer} drawer panel motif (only on dedicated drawer panel, never root container)</li>
 *     <li>{@link TelegramThemeEngine} live theme &amp; pure AMOLED black override for Telegram</li>
 * </ul>
 * Updates live without restarting Telegram via {@link DesignConfig#addListener(Runnable)}.
 */
public final class TelegramAtmosphereHook {

    private static final String TAG_HEADER_OVERLAY = "televipnext_tg_atmosphere_header";
    private static final String TAG_DIALOGS_PARTICLES = "televipnext_tg_atmosphere_dialogs_particles";
    private static final String TAG_TITLE_HAT_OVERLAY = "televipnext_tg_atmosphere_title_hat";
    private static final String TAG_CHAT_WALLPAPER_MOOD = "televipnext_tg_wallpaper_mood";
    private static final String TAG_CHAT_BG_OVERLAY = "televipnext_tg_atmosphere_chat_bg";
    private static final String TAG_PROFILE_OVERLAY = "televipnext_tg_atmosphere_profile";
    private static final String TAG_DRAWER_OVERLAY = "televipnext_tg_atmosphere_drawer";
    private static final Map<Object, WeakReference<ViewGroup>> ACTIVE_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, WeakReference<ViewGroup>> ACTIVE_CHATS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, WeakReference<ViewGroup>> ACTIVE_PROFILES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Activity, Boolean> ACTIVE_LAUNCHERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean hooksInstalled = false;
    private static Class<?> cachedRecyclerViewClass;
    private static boolean recyclerViewClassResolved = false;
    private static Class<?> cachedSimpleTextViewClass;
    private static boolean simpleTextViewClassResolved = false;
    private static final Object MISSING_METHOD = new Object();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Object> ACTION_MODE_METHOD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Class<?> getSimpleTextViewClass() {
        if (!simpleTextViewClassResolved) {
            cachedSimpleTextViewClass = ClassLoad.getClass(ClassNames.SIMPLE_TEXT_VIEW, Utils.classLoader, false);
            simpleTextViewClassResolved = true;
        }
        return cachedSimpleTextViewClass;
    }

    private TelegramAtmosphereHook() {}

    public static void init() {
        if (hooksInstalled) return;
        synchronized (TelegramAtmosphereHook.class) {
            if (hooksInstalled) return;
            hooksInstalled = true;
        }
        try {
            DesignConfig.addListener(TelegramAtmosphereHook::refreshAll);
            installDialogsHooks();
            installChatActivityHooks();
            installProfileActivityHooks();
            installLaunchActivityDrawerHook();
            TelegramThemeEngine.init();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Called by {@link TelegramThemeEngine} whenever Telegram switches Day/Night natively so active
     * atmosphere garlands, particles, title hats, and chat mood layers immediately adapt their
     * light/dark palettes without waiting for a {@link DesignConfig} mutation.
     */
    public static void onNativeThemeChanged() {
        refreshAll();
    }

    /**
     * Pure-Java top margin helper keeping the cultural garland cleanly below the Android status bar
     * and display cutout (never overlapping the status bar clock or notification icons).
     */
    public static int computeGarlandTopMarginPx(int safeTopInsetPx, float density) {
        return Math.max(0, safeTopInsetPx) + Math.round(2f * Math.max(1f, density));
    }

    public static void refreshAll() {
        MainThread.post(() -> {
            List<Map.Entry<Object, WeakReference<ViewGroup>>> dialogs;
            synchronized (ACTIVE_DIALOGS) {
                dialogs = new ArrayList<>(ACTIVE_DIALOGS.entrySet());
            }
            for (Map.Entry<Object, WeakReference<ViewGroup>> e : dialogs) {
                if (e.getKey() != null) {
                    ViewGroup cached = e.getValue() != null ? e.getValue().get() : null;
                    syncDialogsOverlay(e.getKey(), cached);
                }
            }

            List<Map.Entry<Object, WeakReference<ViewGroup>>> chats;
            synchronized (ACTIVE_CHATS) {
                chats = new ArrayList<>(ACTIVE_CHATS.entrySet());
            }
            for (Map.Entry<Object, WeakReference<ViewGroup>> e : chats) {
                if (e.getKey() != null) {
                    ViewGroup cached = e.getValue() != null ? e.getValue().get() : null;
                    syncChatBackgroundOverlay(e.getKey(), cached);
                }
            }

            List<Map.Entry<Object, WeakReference<ViewGroup>>> profiles;
            synchronized (ACTIVE_PROFILES) {
                profiles = new ArrayList<>(ACTIVE_PROFILES.entrySet());
            }
            for (Map.Entry<Object, WeakReference<ViewGroup>> e : profiles) {
                if (e.getKey() != null) {
                    ViewGroup cached = e.getValue() != null ? e.getValue().get() : null;
                    syncProfileOverlay(e.getKey(), cached);
                }
            }

            List<Activity> acts;
            synchronized (ACTIVE_LAUNCHERS) {
                acts = new ArrayList<>(ACTIVE_LAUNCHERS.keySet());
            }
            for (Activity act : acts) {
                if (act != null && !act.isFinishing()) syncDrawerOverlay(act);
            }
        });
    }

    private static void installDialogsHooks() {
        Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        if (dialogsCls == null) return;

        Method createView = MappedReflect.resolveMethod(dialogsCls, "DialogsActivity", "createView", Context.class);
        if (createView != null) {
            HMethod.hookMethod(createView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    ViewGroup returned = param.getResult() instanceof ViewGroup ? (ViewGroup) param.getResult() : null;
                    ACTIVE_DIALOGS.put(param.thisObject, returned != null ? new WeakReference<>(returned) : null);
                    syncDialogsOverlay(param.thisObject, returned);
                }
            });
        }

        Method onResume = MappedReflect.resolveMethod(dialogsCls, "DialogsActivity", "onResume");
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    WeakReference<ViewGroup> prev = ACTIVE_DIALOGS.get(param.thisObject);
                    ViewGroup cached = prev != null ? prev.get() : null;
                    if (!ACTIVE_DIALOGS.containsKey(param.thisObject)) {
                        ACTIVE_DIALOGS.put(param.thisObject, prev);
                    }
                    syncDialogsOverlay(param.thisObject, cached);
                }
            });
        }
    }

    private static void installChatActivityHooks() {
        final Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        Method createView = MappedReflect.resolveMethod(chatCls, "ChatActivity", "createView", Context.class);
        if (createView != null) {
            HMethod.hookMethod(createView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    final Object chat = param.thisObject;
                    final ViewGroup returned = param.getResult() instanceof ViewGroup
                            ? (ViewGroup) param.getResult() : null;
                    ACTIVE_CHATS.put(chat, returned != null ? new WeakReference<>(returned) : null);
                    syncChatBackgroundOverlay(chat, returned);
                    if (returned != null) {
                        returned.post(() -> syncChatBackgroundOverlay(chat, returned));
                    }
                }
            });
        }

        Method onResume = MappedReflect.resolveMethod(chatCls, MappingKeys.OWNER_BASE_FRAGMENT, MappingKeys.METHOD_ON_RESUME);
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null || !chatCls.isInstance(param.thisObject)) return;
                    WeakReference<ViewGroup> prev = ACTIVE_CHATS.get(param.thisObject);
                    ViewGroup cached = prev != null ? prev.get() : null;
                    if (!ACTIVE_CHATS.containsKey(param.thisObject)) {
                        ACTIVE_CHATS.put(param.thisObject, prev);
                    }
                    syncChatBackgroundOverlay(param.thisObject, cached);
                }
            });
        }
    }

    public static boolean shouldShowProfileAtmosphere(DesignConfig.State cfg, boolean packActive) {
        return cfg != null && cfg.applyAtmosphereToTelegram && cfg.applyAtmosphereProfile && packActive;
    }

    private static void installProfileActivityHooks() {
        final Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        if (profileCls == null) return;

        Method createView = MappedReflect.resolveMethod(profileCls, "ProfileActivity", "createView", Context.class);
        if (createView != null) {
            HMethod.hookMethod(createView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    final Object profile = param.thisObject;
                    final ViewGroup returned = param.getResult() instanceof ViewGroup
                            ? (ViewGroup) param.getResult() : null;
                    ACTIVE_PROFILES.put(profile, returned != null ? new WeakReference<>(returned) : null);
                    syncProfileOverlay(profile, returned);
                    if (returned != null) {
                        returned.post(() -> syncProfileOverlay(profile, returned));
                    }
                }
            });
        }

        Method onResume = MappedReflect.resolveMethod(profileCls, MappingKeys.OWNER_BASE_FRAGMENT, MappingKeys.METHOD_ON_RESUME);
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null || !profileCls.isInstance(param.thisObject)) return;
                    WeakReference<ViewGroup> prev = ACTIVE_PROFILES.get(param.thisObject);
                    ViewGroup cached = prev != null ? prev.get() : null;
                    if (!ACTIVE_PROFILES.containsKey(param.thisObject)) {
                        ACTIVE_PROFILES.put(param.thisObject, prev);
                    }
                    syncProfileOverlay(param.thisObject, cached);
                }
            });
        }
    }

    private static void syncProfileOverlay(Object profileActivity, ViewGroup fallbackView) {
        try {
            ViewGroup contentView = resolveFragmentView(profileActivity, fallbackView);
            if (contentView == null) return;

            View existing = contentView.findViewWithTag(TAG_PROFILE_OVERLAY);
            DesignConfig.State cfg = DesignConfig.getState();
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = shouldShowProfileAtmosphere(cfg, pack.isActive());
            if (!show) {
                if (existing != null) existing.setVisibility(View.GONE);
                return;
            }

            float densityVal = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, pack) * 0.75f;
            ParticleOverlayView particles;
            if (existing instanceof ParticleOverlayView) {
                particles = (ParticleOverlayView) existing;
                particles.setVisibility(View.VISIBLE);
            } else {
                particles = new ParticleOverlayView(contentView.getContext());
                particles.setTag(TAG_PROFILE_OVERLAY);
                particles.setClickable(false);
                particles.setFocusable(false);
                particles.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                particles.setAlpha(0.85f);
                contentView.addView(particles, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            particles.configure(pack, Theme.isLight(), densityVal);
            particles.bringToFront();
        } catch (Throwable ignored) {}
    }

    private static void installLaunchActivityDrawerHook() {
        Class<?> launchCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY, Utils.classLoader, false);
        if (launchCls == null) return;
        Method onResume = MappedReflect.resolveMethod(Activity.class, null, "onResume");
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Activity && launchCls.isInstance(param.thisObject)) {
                        Activity act = (Activity) param.thisObject;
                        ACTIVE_LAUNCHERS.put(act, Boolean.TRUE);
                        syncDrawerOverlay(act);
                    }
                }
            });
        }
    }

    private static void syncDialogsOverlay(Object dialogsActivity, ViewGroup fallbackFragmentView) {
        try {
            ViewGroup actionBar = resolveActionBar(dialogsActivity);
            ViewGroup fragView = resolveFragmentView(dialogsActivity, fallbackFragmentView);
            ViewGroup host = fragView != null ? fragView : actionBar;
            if (host == null) return;

            int dialogsType = MappedReflect.getInt(dialogsActivity, "DialogsActivity", "dialogsType", 0);
            if (dialogsType != 0) {
                hideOverlay(host, TAG_DIALOGS_PARTICLES);
                hideOverlay(host, TAG_HEADER_OVERLAY);
                hideOverlay(host, TAG_TITLE_HAT_OVERLAY);
                return;
            }

            View existingParticles = host.findViewWithTag(TAG_DIALOGS_PARTICLES);
            View existingHeader = host.findViewWithTag(TAG_HEADER_OVERLAY);
            View existingHat = host.findViewWithTag(TAG_TITLE_HAT_OVERLAY);

            DesignConfig.State cfg = DesignConfig.getState();
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null && cfg.applyAtmosphereToTelegram && pack.isActive();

            if (!show) {
                if (existingParticles != null) existingParticles.setVisibility(View.GONE);
                if (existingHeader != null) existingHeader.setVisibility(View.GONE);
                if (existingHat != null) existingHat.setVisibility(View.GONE);
                return;
            }

            Context ctx = host.getContext();
            boolean light = Theme.isLight();
            float density = ctx.getResources().getDisplayMetrics().density;
            int safeTopInset = resolveSafeTopInset(host);

            // 1. Subtle full-screen falling particles across the entire DialogsActivity chat list
            float densityVal = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, pack) * 0.85f;
            ParticleOverlayView particles;
            if (existingParticles instanceof ParticleOverlayView) {
                particles = (ParticleOverlayView) existingParticles;
                particles.setVisibility(View.VISIBLE);
            } else {
                particles = new ParticleOverlayView(ctx);
                particles.setTag(TAG_DIALOGS_PARTICLES);
                particles.setAlpha(0.86f);
                host.addView(particles, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            particles.configure(pack, light, densityVal);
            particles.bringToFront();

            // 2. Top-edge cultural/holiday garland cleanly beneath the Android status bar & cutout
            if (pack.headerMotif != AtmospherePack.HeaderMotif.NONE) {
                AtmosphereArtwork.HeaderDecorView headerDecor;
                int decorH = Math.round(32f * density);
                int topMargin = computeGarlandTopMarginPx(safeTopInset, density);
                if (existingHeader instanceof AtmosphereArtwork.HeaderDecorView) {
                    headerDecor = (AtmosphereArtwork.HeaderDecorView) existingHeader;
                    headerDecor.setVisibility(View.VISIBLE);
                    applyGarlandTopMargin(headerDecor, topMargin, decorH);
                } else {
                    headerDecor = new AtmosphereArtwork.HeaderDecorView(ctx);
                    headerDecor.setTag(TAG_HEADER_OVERLAY);
                    FrameLayout.LayoutParams decorLp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, decorH, Gravity.TOP);
                    decorLp.topMargin = topMargin;
                    host.addView(headerDecor, decorLp);
                }
                headerDecor.configure(pack, light);
                headerDecor.bringToFront();
                if (host.getRootWindowInsets() == null) {
                    final AtmosphereArtwork.HeaderDecorView decorRef = headerDecor;
                    final int targetDecorH = decorH;
                    host.post(() -> {
                        if (decorRef.getParent() == host && host.getRootWindowInsets() != null) {
                            int refreshedMargin = computeGarlandTopMarginPx(resolveSafeTopInset(host), density);
                            applyGarlandTopMargin(decorRef, refreshedMargin, targetDecorH);
                        }
                    });
                }
            } else if (existingHeader != null) {
                existingHeader.setVisibility(View.GONE);
            }

            // 3. Live-tracked title hat perched onto the real "Telegram" title (Stories OR ActionBar)
            boolean showHat = cfg.applyAtmosphereTitleHat
                    && pack.emblemHatStyle != AtmospherePack.EmblemHatStyle.NONE;
            if (showHat) {
                AtmosphereArtwork.TitleHatOverlayView hatView;
                if (existingHat instanceof AtmosphereArtwork.TitleHatOverlayView) {
                    hatView = (AtmosphereArtwork.TitleHatOverlayView) existingHat;
                } else {
                    hatView = new AtmosphereArtwork.TitleHatOverlayView(ctx);
                    hatView.setTag(TAG_TITLE_HAT_OVERLAY);
                    host.addView(hatView, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
                final WeakReference<Object> dialogsRef = new WeakReference<>(dialogsActivity);
                final WeakReference<ViewGroup> abRef = new WeakReference<>(actionBar);
                hatView.configureWithResolver(pack, () -> resolveLiveDialogsTitleAnchor(dialogsRef.get(), abRef.get()), light);
                hatView.bringToFront();
                host.post(hatView::invalidate);
            } else if (existingHat != null) {
                existingHat.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {}
    }

    private static void hideOverlay(ViewGroup container, String tag) {
        View v = container.findViewWithTag(tag);
        if (v != null) {
            v.setVisibility(View.GONE);
        }
    }

    private static void syncChatBackgroundOverlay(Object chatActivity, ViewGroup fallbackFragmentView) {
        try {
            ViewGroup contentView = resolveFragmentView(chatActivity, fallbackFragmentView);
            View chatListView = resolveChatListView(chatActivity, contentView);

            // Prefer mounting directly inside chatListView's immediate parent right BEFORE chatListView
            // so particles render ABOVE all 6 wallpaper/blur background layers and BEHIND message bubbles!
            ViewGroup host = null;
            int targetIdx = -1;
            if (chatListView != null && chatListView.getParent() instanceof ViewGroup) {
                host = (ViewGroup) chatListView.getParent();
                targetIdx = host.indexOfChild(chatListView);
            } else if (contentView != null) {
                host = contentView;
                targetIdx = findChatParticlesInsertIndex(contentView);
            }
            if (host == null) return;

            DesignConfig.State cfg = DesignConfig.getState();
            boolean light = Theme.isLight();

            // 1. Chat Wallpaper Mood Tint & Dimming layer (works independently of Atmosphere Pack;
            //    mounted right above Telegram's 6 wallpaper layers and behind particles + chatListView)
            syncChatWallpaperMoodLayer(host, contentView, chatListView, targetIdx, cfg, light);

            // Recompute targetIdx right before chatListView after mood layer insertion
            if (chatListView != null && chatListView.getParent() == host) {
                targetIdx = host.indexOfChild(chatListView);
            }

            View existing = host.findViewWithTag(TAG_CHAT_BG_OVERLAY);
            if (existing == null && contentView != null && contentView != host) {
                existing = contentView.findViewWithTag(TAG_CHAT_BG_OVERLAY);
            }

            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null
                    && cfg.applyAtmosphereToTelegram
                    && cfg.applyAtmosphereChatBg
                    && pack.isActive();

            if (!show) {
                if (existing != null) existing.setVisibility(View.GONE);
                return;
            }

            float densityVal = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, pack) * 0.90f;
            ParticleOverlayView particles;
            if (existing instanceof ParticleOverlayView) {
                particles = (ParticleOverlayView) existing;
                particles.setVisibility(View.VISIBLE);
                // Repair z-order if previously inserted behind backgroundView or in wrong parent
                ViewParent curParent = particles.getParent();
                int curIdx = (curParent == host) ? host.indexOfChild(particles) : -1;
                if (targetIdx >= 0 && (curParent != host || curIdx < 0 || curIdx < targetIdx - 1 || curIdx > targetIdx)) {
                    if (curParent instanceof ViewGroup) {
                        ((ViewGroup) curParent).removeView(particles);
                    }
                    int insertAt = (chatListView != null && chatListView.getParent() == host)
                            ? host.indexOfChild(chatListView)
                            : Math.min(targetIdx, host.getChildCount());
                    if (insertAt < 0) insertAt = Math.min(1, host.getChildCount());
                    host.addView(particles, insertAt, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
            } else {
                particles = new ParticleOverlayView(host.getContext());
                particles.setTag(TAG_CHAT_BG_OVERLAY);
                particles.setClickable(false);
                particles.setFocusable(false);
                particles.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                particles.setAlpha(0.92f);

                int insertAt = Math.max(0, Math.min(targetIdx >= 0 ? targetIdx : host.getChildCount(), host.getChildCount()));
                host.addView(particles, insertAt, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            particles.configure(pack, light, densityVal);
        } catch (Throwable ignored) {}
    }

    private static void syncChatWallpaperMoodLayer(
            ViewGroup host,
            ViewGroup contentView,
            View chatListView,
            int targetIdx,
            DesignConfig.State cfg,
            boolean light) {
        View existingMood = host.findViewWithTag(TAG_CHAT_WALLPAPER_MOOD);
        if (existingMood == null && contentView != null && contentView != host) {
            existingMood = contentView.findViewWithTag(TAG_CHAT_WALLPAPER_MOOD);
        }

        boolean wantTint = cfg != null && cfg.applyThemeToTelegram && cfg.telegramChatWallpaperTint;
        int dimPercent = cfg != null ? Math.max(0, Math.min(75, cfg.telegramChatWallpaperDim)) : 0;
        boolean wantDim = dimPercent > 0;

        if (!wantTint && !wantDim) {
            if (existingMood != null) existingMood.setVisibility(View.GONE);
            return;
        }

        View moodView;
        if (existingMood != null) {
            moodView = existingMood;
            moodView.setVisibility(View.VISIBLE);
            ViewParent curParent = moodView.getParent();
            int curIdx = (curParent == host) ? host.indexOfChild(moodView) : -1;
            int listIdx = (chatListView != null && chatListView.getParent() == host)
                    ? host.indexOfChild(chatListView) : targetIdx;
            if (listIdx >= 0 && (curParent != host || curIdx < 0 || curIdx > listIdx)) {
                if (curParent instanceof ViewGroup) {
                    ((ViewGroup) curParent).removeView(moodView);
                }
                int insertAt = (chatListView != null && chatListView.getParent() == host)
                        ? host.indexOfChild(chatListView)
                        : Math.max(0, Math.min(targetIdx, host.getChildCount()));
                host.addView(moodView, Math.max(0, insertAt), new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } else {
            moodView = new View(host.getContext());
            moodView.setTag(TAG_CHAT_WALLPAPER_MOOD);
            moodView.setClickable(false);
            moodView.setFocusable(false);
            moodView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int insertAt = Math.max(0, Math.min(targetIdx >= 0 ? targetIdx : host.getChildCount(), host.getChildCount()));
            host.addView(moodView, insertAt, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        Drawable tintDrawable = null;
        if (wantTint) {
            ColorTokens tokens = PaletteEngine.resolve(light);
            int topAlpha;
            int midAlpha;
            int botAlpha;
            switch (tokens.material) {
                case NEON_AURORA:
                    topAlpha = light ? 44 : 62;
                    midAlpha = light ? 22 : 34;
                    botAlpha = light ? 36 : 52;
                    break;
                case LIQUID_GLASS:
                    topAlpha = light ? 34 : 46;
                    midAlpha = light ? 16 : 24;
                    botAlpha = light ? 28 : 40;
                    break;
                case MATERIAL_YOU:
                    topAlpha = light ? 30 : 42;
                    midAlpha = light ? 16 : 24;
                    botAlpha = light ? 24 : 36;
                    break;
                case CLEAN:
                default:
                    topAlpha = light ? 20 : 28;
                    midAlpha = light ? 10 : 14;
                    botAlpha = light ? 18 : 24;
                    break;
            }
            int cTop = ContrastGuard.withAlpha(tokens.glowPrimary != 0 ? tokens.glowPrimary : tokens.accentBlue, topAlpha);
            int cMid = ContrastGuard.withAlpha(tokens.accentBlue, midAlpha);
            int cBot = ContrastGuard.withAlpha(tokens.glowSecondary != 0 ? tokens.glowSecondary : tokens.accentSecondary, botAlpha);
            tintDrawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{cTop, cMid, cBot});
        }

        Drawable dimDrawable = wantDim
                ? new ColorDrawable(Color.argb(Math.round(dimPercent * 2.55f), 0, 0, 0))
                : null;

        if (tintDrawable != null && dimDrawable != null) {
            moodView.setBackground(new LayerDrawable(new Drawable[]{tintDrawable, dimDrawable}));
        } else if (tintDrawable != null) {
            moodView.setBackground(tintDrawable);
        } else {
            moodView.setBackground(dimDrawable);
        }
    }

    private static View resolveChatListView(Object chatActivity, ViewGroup contentView) {
        // 1. Prefer AutoMapped ChatActivity#chatListView (verified on R8-obfuscated TG 13.4.6+)
        Object lvObj = MappedReflect.getObject(chatActivity, "ChatActivity", "chatListView");
        if (lvObj instanceof View) {
            return (View) lvObj;
        }
        // 2. Scan contentView hierarchy for androidx.recyclerview.widget.RecyclerView (never renamed by R8)
        if (contentView == null) return null;
        Class<?> rvCls = getRecyclerViewClass();
        for (int i = 0; i < contentView.getChildCount(); i++) {
            View child = contentView.getChildAt(i);
            if (isRecyclerView(child, rvCls)) {
                return child;
            }
        }
        return null;
    }

    private static int findChatParticlesInsertIndex(ViewGroup contentView) {
        Class<?> rvCls = getRecyclerViewClass();
        int count = contentView.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = contentView.getChildAt(i);
            if (isRecyclerView(child, rvCls)) {
                return i;
            }
        }
        // Never bury behind child 0 (SizeNotifierFrameLayout.backgroundView); place above background layers
        return count > 1 ? Math.min(count - 1, Math.max(1, count - 2)) : count;
    }

    private static Class<?> getRecyclerViewClass() {
        if (!recyclerViewClassResolved) {
            recyclerViewClassResolved = true;
            cachedRecyclerViewClass = ClassLoad.getClass(
                    "androidx.recyclerview.widget.RecyclerView", Utils.classLoader, false);
        }
        return cachedRecyclerViewClass;
    }

    private static boolean isRecyclerView(View v, Class<?> rvCls) {
        if (v == null) return false;
        if (rvCls != null && rvCls.isInstance(v)) return true;
        String name = v.getClass().getName().toLowerCase();
        return name.contains("recycler") || name.contains("chatlistview");
    }

    /**
     * Resolves the real visible {@code "Telegram"} title View inside {@code DialogsActivity}:
     * <ol>
     *     <li>If Telegram's Stories header ({@code DialogStoriesCell}) is visible, locates the
     *         actual {@code "Telegram"} title view inside it (skipping the avatar RecyclerView and
     *         square icons so the hat perches on the letter 'T', NEVER on the circular avatar).</li>
     *     <li>Otherwise falls back to {@code ActionBar.titleTextView[0]} (when Stories are hidden).</li>
     *     <li>Returns {@code null} when Search or ActionMode is active so the hat hides cleanly.</li>
     * </ol>
     */
    private static View resolveLiveDialogsTitleAnchor(Object dialogsActivity, ViewGroup actionBar) {
        if (actionBar != null && isActionBarInOverlayMode(actionBar)) {
            return null;
        }
        // 1. Check DialogStoriesCell (used by Telegram 13.x whenever Stories bar is present)
        if (dialogsActivity != null) {
            Object storiesObj = MappedReflect.getObject(dialogsActivity, "DialogsActivity", "dialogStoriesCell");
            if (storiesObj instanceof ViewGroup) {
                ViewGroup storiesCell = (ViewGroup) storiesObj;
                if (storiesCell.getVisibility() == View.VISIBLE && storiesCell.getAlpha() > 0.2f) {
                    View storiesTitle = findStoriesTitleView(storiesCell);
                    if (storiesTitle != null) {
                        return storiesTitle;
                    }
                }
            }
        }
        // 2. Fallback to ActionBar's own titleTextView (when Stories bar is hidden or absent)
        if (actionBar != null) {
            return findActionBarTitleView(actionBar);
        }
        return null;
    }

    private static View findStoriesTitleView(ViewGroup storiesCell) {
        float d = storiesCell.getResources().getDisplayMetrics().density;
        Class<?> simpleTvCls = getSimpleTextViewClass();
        View bestByDesc = null;
        View bestFallback = null;

        for (int i = 0; i < storiesCell.getChildCount(); i++) {
            View child = storiesCell.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0.2f) {
                continue;
            }
            if (child instanceof ViewGroup) continue; // skip stories RecyclerView / containers
            int w = child.getWidth();
            int h = child.getHeight();
            if (w <= 0 || h <= 0) continue;

            CharSequence desc = child.getContentDescription();
            boolean hasTextDesc = desc != null && desc.length() >= 2;
            boolean isTitleAspect = w > h * 1.35f && h <= Math.round(58f * d) && w >= Math.round(44f * d);

            // In Telegram 13.4.6 DialogStoriesCell, "Telegram" is an ImageView/TitleView with
            // contentDescription="Telegram" and horizontal title aspect (e.g. 225x55 px)
            if (hasTextDesc && isTitleAspect) {
                return child;
            }
            if (hasTextDesc && bestByDesc == null && !(child instanceof ImageView && Math.abs(w - h) < 8 * d)) {
                bestByDesc = child;
            }
            if ((simpleTvCls != null && simpleTvCls.isInstance(child)) || child instanceof TextView) {
                if (bestFallback == null) bestFallback = child;
            } else if (isTitleAspect && child.getLeft() >= Math.round(28f * d) && bestFallback == null) {
                bestFallback = child;
            }
        }
        return bestByDesc != null ? bestByDesc : bestFallback;
    }

    private static boolean isActionBarInOverlayMode(ViewGroup actionBar) {
        try {
            Class<?> abCls = actionBar.getClass();
            Object cached = ACTION_MODE_METHOD_CACHE.get(abCls);
            Method m;
            if (cached != null) {
                m = cached == MISSING_METHOD ? null : (Method) cached;
            } else {
                String name = Obfuscate.getMethodName("ActionBar", "getActionMode");
                m = ReflectHelper.findMethodInHierarchy(abCls, name);
                if (m == null && !"getActionMode".equals(name)) {
                    m = ReflectHelper.findMethodInHierarchy(abCls, "getActionMode");
                }
                ACTION_MODE_METHOD_CACHE.putIfAbsent(abCls, m != null ? m : MISSING_METHOD);
            }
            Object actionMode = m != null ? m.invoke(actionBar) : null;
            if (actionMode instanceof View && ((View) actionMode).getVisibility() == View.VISIBLE
                    && ((View) actionMode).getAlpha() > 0.1f) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static View findActionBarTitleView(ViewGroup actionBar) {
        // 1. Prefer mapped titleTextView field on ActionBar
        Object tv = MappedReflect.getObject(actionBar, "ActionBar", "titleTextView");
        if (tv instanceof View[]) {
            View[] arr = (View[]) tv;
            if (arr.length > 0 && arr[0] != null && arr[0].getVisibility() == View.VISIBLE && arr[0].getAlpha() > 0.2f) {
                return arr[0];
            }
        } else if (tv instanceof View) {
            View v = (View) tv;
            if (v.getVisibility() == View.VISIBLE && v.getAlpha() > 0.2f) return v;
        }
        // 2. Scan direct children for SimpleTextView or TextView displaying the title
        Class<?> simpleTvCls = getSimpleTextViewClass();
        View fallback = null;
        for (int i = 0; i < actionBar.getChildCount(); i++) {
            View child = actionBar.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0.2f) continue;
            if (simpleTvCls != null && simpleTvCls.isInstance(child)) {
                return child;
            }
            if (child instanceof TextView && fallback == null) {
                fallback = child;
            }
        }
        return fallback;
    }

    private static void syncDrawerOverlay(Activity launchActivity) {
        try {
            Object drawerContainerObj = MappedReflect.getObject(launchActivity, "LaunchActivity", "drawerLayoutContainer");
            if (!(drawerContainerObj instanceof ViewGroup)) return;
            ViewGroup container = (ViewGroup) drawerContainerObj;

            // Never glue an overlay onto the root DrawerLayoutContainer itself (that leaks across all screens).
            for (int i = container.getChildCount() - 1; i >= 0; i--) {
                View directChild = container.getChildAt(i);
                if (TAG_DRAWER_OVERLAY.equals(directChild.getTag())) {
                    container.removeViewAt(i);
                }
            }

            // Locate a dedicated non-RecyclerView FrameLayout drawer panel child (never root container or main ActionBarLayout).
            Class<?> rvCls = getRecyclerViewClass();
            ViewGroup drawerHost = null;
            int containerW = container.getWidth();
            for (int i = container.getChildCount() - 1; i >= 1; i--) {
                View child = container.getChildAt(i);
                if (!(child instanceof FrameLayout)) continue;
                if (isRecyclerView(child, rvCls)) continue;
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                boolean boundedDrawerWidth = lp != null && lp.width > 0
                        && (containerW <= 0 || lp.width < containerW);
                if (boundedDrawerWidth) {
                    drawerHost = (ViewGroup) child;
                    break;
                }
            }
            if (drawerHost == null) return;

            View existing = drawerHost.findViewWithTag(TAG_DRAWER_OVERLAY);
            DesignConfig.State cfg = DesignConfig.getState();
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null && cfg.applyAtmosphereToTelegram
                    && pack.isActive() && pack.headerMotif != AtmospherePack.HeaderMotif.NONE;

            if (!show) {
                if (existing != null) existing.setVisibility(View.GONE);
                return;
            }

            Context ctx = drawerHost.getContext();
            boolean light = Theme.isLight();
            float density = ctx.getResources().getDisplayMetrics().density;
            int decorH = Math.round(32f * density);
            int topMargin = computeGarlandTopMarginPx(resolveSafeTopInset(drawerHost), density);

            AtmosphereArtwork.HeaderDecorView decor;
            if (existing instanceof AtmosphereArtwork.HeaderDecorView) {
                decor = (AtmosphereArtwork.HeaderDecorView) existing;
                decor.setVisibility(View.VISIBLE);
                applyGarlandTopMargin(decor, topMargin, decorH);
            } else {
                decor = new AtmosphereArtwork.HeaderDecorView(ctx);
                decor.setTag(TAG_DRAWER_OVERLAY);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, decorH, Gravity.TOP);
                lp.topMargin = topMargin;
                drawerHost.addView(decor, lp);
            }
            decor.configure(pack, light);
            decor.bringToFront();
        } catch (Throwable ignored) {}
    }

    private static void applyGarlandTopMargin(View headerDecor, int topMargin, int decorH) {
        ViewGroup.LayoutParams lp = headerDecor.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            if (mlp.topMargin != topMargin || mlp.height != decorH) {
                mlp.topMargin = topMargin;
                mlp.height = decorH;
                headerDecor.setLayoutParams(mlp);
            }
        }
    }

    private static ViewGroup resolveFragmentView(Object fragment, ViewGroup fallback) {
        Object fv = MappedReflect.getObject(fragment, "BaseFragment", "fragmentView");
        if (fv instanceof ViewGroup) return (ViewGroup) fv;
        try {
            Object viaMethod = MappedReflect.invoke(fragment, "BaseFragment", "getFragmentView");
            if (viaMethod instanceof ViewGroup) return (ViewGroup) viaMethod;
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static int resolveSafeTopInset(View host) {
        int dimenTop = resolveStatusBarHeight(host.getContext());
        int insetTop = 0;
        try {
            WindowInsets insets = host.getRootWindowInsets();
            if (insets != null) {
                if (Build.VERSION.SDK_INT >= 30) {
                    insetTop = Math.max(
                            insets.getInsets(WindowInsets.Type.statusBars()).top,
                            insets.getInsets(WindowInsets.Type.displayCutout()).top);
                } else {
                    //noinspection deprecation
                    insetTop = insets.getSystemWindowInsetTop();
                }
            }
        } catch (Throwable ignored) {}
        return Math.max(dimenTop, insetTop);
    }

    private static int resolveStatusBarHeight(Context ctx) {
        try {
            int resId = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) {
                int h = ctx.getResources().getDimensionPixelSize(resId);
                if (h > 0) return h;
            }
        } catch (Throwable ignored) {}
        return Math.round(28f * ctx.getResources().getDisplayMetrics().density);
    }

    private static ViewGroup resolveActionBar(Object fragment) {
        Object ab = MappedReflect.getObject(fragment, "BaseFragment", "actionBar");
        if (ab instanceof ViewGroup) return (ViewGroup) ab;

        Class<?> abCls = ClassLoad.getClass("org.telegram.ui.ActionBar.ActionBar", Utils.classLoader, false);
        for (Class<?> c = fragment.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                boolean match = abCls != null
                        ? abCls.isAssignableFrom(f.getType())
                        : (ViewGroup.class.isAssignableFrom(f.getType())
                        && f.getType().getSimpleName().toLowerCase().contains("actionbar"));
                if (match) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(fragment);
                        if (v instanceof ViewGroup) return (ViewGroup) v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }
}
