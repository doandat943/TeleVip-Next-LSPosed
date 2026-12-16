package com.magiii.televipnext.features.ui.theming;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperMoodOverlay;
import com.magiii.televipnext.features.ui.wallpaper.MainWallpaperEngine;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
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
    private static volatile String lastDesignSignature = "";

    private TelegramAtmosphereHook() {}

    public static void init() {
        if (hooksInstalled) return;
        synchronized (TelegramAtmosphereHook.class) {
            if (hooksInstalled) return;
            hooksInstalled = true;
        }
        try {
            lastDesignSignature = buildDesignSignature(DesignConfig.getState());
            DesignConfig.addListener(TelegramAtmosphereHook::onDesignConfigChanged);
            installFragmentHooks();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void onLaunchActivityResumed(Activity act) {
        if (!hooksInstalled || act == null) return;
        ACTIVE_LAUNCHERS.put(act, Boolean.TRUE);
        syncDrawerOverlay(act);
    }

    private static void onDesignConfigChanged() {
        String sig = buildDesignSignature(DesignConfig.getState());
        if (sig.equals(lastDesignSignature)) {
            return;
        }
        lastDesignSignature = sig;
        refreshAll();
    }

    private static String buildDesignSignature(DesignConfig.State cfg) {
        if (cfg == null) return "";
        return cfg.applyAtmosphereToTelegram + "|"
                + cfg.applyAtmosphereTitleHat + "|"
                + cfg.applyAtmosphereChatBg + "|"
                + cfg.applyAtmosphereProfile + "|"
                + cfg.particleIntensity + "|"
                + TelegramThemeEngine.buildPaletteAndMaterialSignature(cfg) + "|"
                + cfg.amoledBlackTelegram + "|"
                + cfg.telegramChatWallpaperTint + "|"
                + cfg.telegramChatWallpaperDim + "|"
                + cfg.telegramChatWallpaperMode + "|"
                + cfg.telegramChatWallpaperImageVer + "|"
                + cfg.telegramMainWallpaperMode + "|"
                + cfg.telegramMainWallpaperImageVer + "|"
                + cfg.telegramMainWallpaperBlur + "|"
                + cfg.telegramMainWallpaperDim + "|"
                + cfg.telegramMainWallpaperTint;
    }

    /**
     * Pure-Java top margin helper keeping the cultural garland cleanly below the Android status bar
     * and display cutout (never overlapping the status bar clock or notification icons).
     */
    public static int computeGarlandTopMarginPx(int safeTopInsetPx, float density) {
        return Math.max(0, safeTopInsetPx) + Math.round(2f * Math.max(1f, density));
    }

    public static void applyChatWallpaperLiveAll() {
        MainThread.post(() -> {
            List<Object> chats;
            synchronized (ACTIVE_CHATS) {
                chats = new ArrayList<>(ACTIVE_CHATS.keySet());
            }
            for (Object chat : chats) {
                if (chat != null) {
                    ChatWallpaperEngine.applyLiveToChatActivity(chat);
                }
            }
        });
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
            MainWallpaperEngine.syncMainTabsAndGlass();
        });
    }

    private static void installFragmentHooks() {
        final Class<?> dialogsCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
        final Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        final Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);

        hookFragmentCreateView(dialogsCls, "DialogsActivity", ACTIVE_DIALOGS, TelegramAtmosphereHook::syncDialogsOverlay);
        hookFragmentCreateView(chatCls, "ChatActivity", ACTIVE_CHATS, TelegramAtmosphereHook::syncChatBackgroundOverlay);
        hookFragmentCreateView(profileCls, "ProfileActivity", ACTIVE_PROFILES, TelegramAtmosphereHook::syncProfileOverlay);

        Class<?> baseFragCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        Method onResume = MappedReflect.resolveMethodInHierarchy(baseFragCls, "BaseFragment", "onResume");
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object frag = param.thisObject;
                    if (frag == null) return;
                    if (dialogsCls != null && dialogsCls.isInstance(frag)) {
                        syncOnResume(ACTIVE_DIALOGS, frag, TelegramAtmosphereHook::syncDialogsOverlay);
                    } else if (chatCls != null && chatCls.isInstance(frag)) {
                        syncOnResume(ACTIVE_CHATS, frag, TelegramAtmosphereHook::syncChatBackgroundOverlay);
                    } else if (profileCls != null && profileCls.isInstance(frag)) {
                        syncOnResume(ACTIVE_PROFILES, frag, TelegramAtmosphereHook::syncProfileOverlay);
                    }
                }
            });
        }
    }

    private static void hookFragmentCreateView(
            Class<?> cls,
            String classKey,
            Map<Object, WeakReference<ViewGroup>> registry,
            BiConsumer<Object, ViewGroup> syncFn) {
        if (cls == null) return;
        Method createView = MappedReflect.resolveMethod(cls, classKey, "createView", Context.class);
        if (createView == null) return;
        HMethod.hookMethod(createView, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject == null) return;
                ViewGroup returned = param.getResult() instanceof ViewGroup ? (ViewGroup) param.getResult() : null;
                registry.put(param.thisObject, returned != null ? new WeakReference<>(returned) : null);
                syncFn.accept(param.thisObject, returned);
            }
        });
    }

    private static void syncOnResume(
            Map<Object, WeakReference<ViewGroup>> registry,
            Object fragment,
            BiConsumer<Object, ViewGroup> syncFn) {
        WeakReference<ViewGroup> prev = registry.get(fragment);
        ViewGroup cached = prev != null ? prev.get() : null;
        if (!registry.containsKey(fragment)) {
            registry.put(fragment, prev);
        }
        syncFn.accept(fragment, cached);
    }

    public static boolean shouldShowProfileAtmosphere(DesignConfig.State cfg, boolean packActive) {
        return cfg != null && cfg.applyAtmosphereToTelegram && cfg.applyAtmosphereProfile && packActive;
    }

    private static void syncProfileOverlay(Object profileActivity, ViewGroup fallbackView) {
        try {
            ViewGroup contentView = TelegramUiViewHelper.resolveFragmentView(profileActivity, fallbackView);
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
                particles.setAlpha(0.85f);
                contentView.addView(particles, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            particles.configure(pack, Theme.isLight(), densityVal);
            particles.bringToFront();
        } catch (Throwable ignored) {}
    }

    private static void syncDialogsOverlay(Object dialogsActivity, ViewGroup fallbackFragmentView) {
        try {
            ViewGroup actionBar = resolveActionBar(dialogsActivity);
            ViewGroup fragView = TelegramUiViewHelper.resolveFragmentView(dialogsActivity, fallbackFragmentView);
            MainWallpaperEngine.syncDialogs(dialogsActivity, fragView);
            ViewGroup host = fragView != null ? fragView : actionBar;
            if (host == null) return;

            int dialogsType = MappedReflect.getInt(dialogsActivity, "DialogsActivity", "dialogsType", 0);
            int folderId = MappedReflect.getInt(dialogsActivity, "DialogsActivity", "folderId", 0);
            if (dialogsType != 0 || folderId != 0) {
                TelegramUiViewHelper.hideOverlay(host, actionBar, TAG_DIALOGS_PARTICLES);
                TelegramUiViewHelper.hideOverlay(host, actionBar, TAG_HEADER_OVERLAY);
                TelegramUiViewHelper.hideOverlay(host, actionBar, TAG_TITLE_HAT_OVERLAY);
                return;
            }

            DesignConfig.State cfg = DesignConfig.getState();
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null && cfg.applyAtmosphereToTelegram && pack.isActive();

            if (!show) {
                TelegramUiViewHelper.hideOverlay(host, actionBar, TAG_DIALOGS_PARTICLES);
                TelegramUiViewHelper.hideOverlay(host, actionBar, TAG_HEADER_OVERLAY);
                TelegramUiViewHelper.hideOverlay(host, actionBar, TAG_TITLE_HAT_OVERLAY);
                return;
            }

            View existingParticles = host.findViewWithTag(TAG_DIALOGS_PARTICLES);
            View existingHeader = host.findViewWithTag(TAG_HEADER_OVERLAY);
            View existingHat = host.findViewWithTag(TAG_TITLE_HAT_OVERLAY);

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
                hatView.configureWithResolver(
                        pack,
                        () -> resolveLiveDialogsTitleAnchor(dialogsRef.get(), abRef.get()),
                        () -> TelegramUiViewHelper.isActionBarInOverlayMode(abRef.get()),
                        light);
                hatView.bringToFront();
                host.post(hatView::invalidate);
            } else if (existingHat != null) {
                existingHat.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {}
    }

    private static void syncChatBackgroundOverlay(Object chatActivity, ViewGroup fallbackFragmentView) {
        try {
            ViewGroup contentView = TelegramUiViewHelper.resolveFragmentView(chatActivity, fallbackFragmentView);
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

            // 1. Chat Wallpaper Color Tint & Dimming layer (works independently of Atmosphere Pack;
            //    mounted right above Telegram's 6 wallpaper layers and behind particles + chatListView)
            String effectiveChatMode = ChatWallpaperEngine.resolveEffectiveModeForChat(chatActivity, cfg);
            ChatWallpaperMoodOverlay.sync(host, contentView, chatListView, targetIdx, cfg, effectiveChatMode, light);

            // Recompute targetIdx right before chatListView (or right after mood layer on fallback)
            if (chatListView != null && chatListView.getParent() == host) {
                targetIdx = host.indexOfChild(chatListView);
            } else {
                View moodView = host.findViewWithTag(ChatWallpaperMoodOverlay.TAG);
                if (moodView != null && moodView.getParent() == host) {
                    targetIdx = host.indexOfChild(moodView) + 1;
                }
            }

            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null
                    && cfg.applyAtmosphereToTelegram
                    && cfg.applyAtmosphereChatBg
                    && pack.isActive();

            if (!show) {
                TelegramUiViewHelper.hideOverlay(host, contentView, TAG_CHAT_BG_OVERLAY);
                return;
            }

            final ViewGroup finalHost = host;
            float densityVal = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, pack) * 0.90f;
            ParticleOverlayView particles = TelegramUiViewHelper.ensureOverlayBefore(
                    host, contentView, chatListView, targetIdx, TAG_CHAT_BG_OVERLAY,
                    ParticleOverlayView.class, true,
                    () -> {
                        ParticleOverlayView p = new ParticleOverlayView(finalHost.getContext());
                        p.setAlpha(0.92f);
                        return p;
                    });
            particles.configure(pack, light, densityVal);
        } catch (Throwable ignored) {}
    }

    private static View resolveChatListView(Object chatActivity, ViewGroup contentView) {
        // 1. Prefer AutoMapped ChatActivity#chatListView (verified on R8-obfuscated TG 13.4.6+)
        Object lvObj = MappedReflect.getObject(chatActivity, "ChatActivity", "chatListView");
        if (lvObj instanceof View) {
            return (View) lvObj;
        }
        // 2. Scan contentView hierarchy for androidx.recyclerview.widget.RecyclerView (never renamed by R8)
        if (contentView == null) return null;
        for (int i = 0; i < contentView.getChildCount(); i++) {
            View child = contentView.getChildAt(i);
            if (TelegramUiViewHelper.isRecyclerView(child)) {
                return child;
            }
        }
        return null;
    }

    private static int findChatParticlesInsertIndex(ViewGroup contentView) {
        int count = contentView.getChildCount();
        // Never bury behind child 0 (SizeNotifierFrameLayout.backgroundView); place above background layers
        return count > 1 ? Math.min(count - 1, Math.max(1, count - 2)) : count;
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
        if (TelegramUiViewHelper.isActionBarInOverlayMode(actionBar)) {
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
        Class<?> simpleTvCls = ClassLoad.getClass(ClassNames.SIMPLE_TEXT_VIEW, Utils.classLoader, false);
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
        Class<?> simpleTvCls = ClassLoad.getClass(ClassNames.SIMPLE_TEXT_VIEW, Utils.classLoader, false);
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
            if (ClassLoad.getClass(ClassNames.DRAWER_LAYOUT_ADAPTER, Utils.classLoader, false) == null) return;
            Object drawerContainerObj = MappedReflect.getObject(launchActivity, "LaunchActivity", "drawerLayoutContainer");
            if (!(drawerContainerObj instanceof ViewGroup)) return;
            ViewGroup container = (ViewGroup) drawerContainerObj;

            // Locate a dedicated non-RecyclerView FrameLayout drawer panel child (never root container or main ActionBarLayout).
            ViewGroup drawerHost = null;
            int containerW = container.getWidth();
            for (int i = container.getChildCount() - 1; i >= 1; i--) {
                View child = container.getChildAt(i);
                if (!(child instanceof FrameLayout)) continue;
                if (TelegramUiViewHelper.isRecyclerView(child)) continue;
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
            if (drawerHost.getRootWindowInsets() == null) {
                final ViewGroup hostRef = drawerHost;
                final AtmosphereArtwork.HeaderDecorView decorRef = decor;
                final int targetDecorH = decorH;
                drawerHost.post(() -> {
                    if (decorRef.getParent() == hostRef && hostRef.getRootWindowInsets() != null) {
                        int refreshedMargin = computeGarlandTopMarginPx(resolveSafeTopInset(hostRef), density);
                        applyGarlandTopMargin(decorRef, refreshedMargin, targetDecorH);
                    }
                });
            }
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

    private static int resolveSafeTopInset(View host) {
        WindowInsets insets = null;
        try {
            if (host != null) {
                insets = host.getRootWindowInsets();
            }
        } catch (Throwable ignored) {
        }
        return UiDesign.resolveSystemBarTopInset(
                insets, AndroidHelpers.getStatusBarHeightPx(host != null ? host.getContext() : null));
    }

    private static ViewGroup resolveActionBar(Object fragment) {
        Object ab = MappedReflect.getObject(fragment, "BaseFragment", "actionBar");
        return ab instanceof ViewGroup ? (ViewGroup) ab : null;
    }
}
