package com.magiii.televipnext.features.ui;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Unified opt-in projection of TeleVip Next's active {@link AtmospherePack} (all 8 cultural &amp;
 * holiday packs: Việt Nam Nón Lá, Tết, Christmas, Mid-Autumn, Sakura, Korea Autumn, Halloween,
 * New Year Fireworks) across Telegram's native surfaces:
 * <ul>
 *     <li>{@code DialogsActivity} ActionBar header motif + subtle falling particles</li>
 *     <li>{@code DialogsActivity} ActionBar title hat/crown accessory ({@link AtmosphereArtwork.TitleHatOverlayView})</li>
 *     <li>{@code ChatActivity} chat wallpaper background falling particles (behind message bubbles)</li>
 *     <li>Legacy {@code DrawerLayoutContainer} header motif (when present)</li>
 *     <li>{@link AmoledThemeHook} pure black override for Telegram Night/Dark themes</li>
 * </ul>
 * Updates live without restarting Telegram via {@link DesignConfig#addListener(Runnable)}.
 */
public final class TelegramAtmosphereHook {

    private static final String TAG_HEADER_OVERLAY = "televip_tg_atmosphere_header";
    private static final String TAG_TITLE_HAT_OVERLAY = "televip_tg_atmosphere_title_hat";
    private static final String TAG_CHAT_BG_OVERLAY = "televip_tg_atmosphere_chat_bg";
    private static final String TAG_DRAWER_OVERLAY = "televip_tg_atmosphere_drawer";

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final Map<Object, Boolean> ACTIVE_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> ACTIVE_CHATS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Activity, Boolean> ACTIVE_LAUNCHERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile boolean hooksInstalled = false;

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
            installLaunchActivityDrawerHook();
            AmoledThemeHook.init();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static boolean isOverlayEnabled() {
        DesignConfig.State st = DesignConfig.getState();
        return st != null && st.applyAtmosphereToTelegram && AtmosphereEngine.resolveActivePack().isActive();
    }

    public static void refreshAll() {
        MAIN_HANDLER.post(() -> {
            List<Object> dialogs;
            synchronized (ACTIVE_DIALOGS) {
                dialogs = new ArrayList<>(ACTIVE_DIALOGS.keySet());
            }
            for (Object d : dialogs) {
                if (d != null) syncDialogsOverlay(d);
            }

            List<Object> chats;
            synchronized (ACTIVE_CHATS) {
                chats = new ArrayList<>(ACTIVE_CHATS.keySet());
            }
            for (Object c : chats) {
                if (c != null) syncChatBackgroundOverlay(c);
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
                    ACTIVE_DIALOGS.put(param.thisObject, Boolean.TRUE);
                    syncDialogsOverlay(param.thisObject);
                }
            });
        }

        Method onResume = MappedReflect.resolveMethod(dialogsCls, "DialogsActivity", "onResume");
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    ACTIVE_DIALOGS.put(param.thisObject, Boolean.TRUE);
                    syncDialogsOverlay(param.thisObject);
                }
            });
        }
    }

    private static void installChatActivityHooks() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        Method createView = MappedReflect.resolveMethod(chatCls, "ChatActivity", "createView", Context.class);
        if (createView != null) {
            HMethod.hookMethod(createView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    ACTIVE_CHATS.put(param.thisObject, Boolean.TRUE);
                    syncChatBackgroundOverlay(param.thisObject);
                }
            });
        }

        Method onResume = MappedReflect.resolveMethod(chatCls, "ChatActivity", "onResume");
        if (onResume != null) {
            HMethod.hookMethod(onResume, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    ACTIVE_CHATS.put(param.thisObject, Boolean.TRUE);
                    syncChatBackgroundOverlay(param.thisObject);
                }
            });
        }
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

    private static void syncDialogsOverlay(Object dialogsActivity) {
        try {
            int dialogsType = MappedReflect.getInt(dialogsActivity, "DialogsActivity", "dialogsType", 0);
            if (dialogsType != 0) return;

            ViewGroup actionBar = resolveActionBar(dialogsActivity);
            if (actionBar == null) return;

            View existing = actionBar.findViewWithTag(TAG_HEADER_OVERLAY);
            View existingHat = actionBar.findViewWithTag(TAG_TITLE_HAT_OVERLAY);
            DesignConfig.State cfg = DesignConfig.getState();
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null && cfg.applyAtmosphereToTelegram && pack.isActive();

            if (!show) {
                if (existing != null) existing.setVisibility(View.GONE);
                if (existingHat != null) existingHat.setVisibility(View.GONE);
                return;
            }

            boolean light = Theme.isLight();
            float densityVal = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, pack) * 0.45f;
            FrameLayout overlay;
            if (existing instanceof FrameLayout) {
                overlay = (FrameLayout) existing;
                overlay.setVisibility(View.VISIBLE);
            } else {
                overlay = createOverlayContainer(actionBar.getContext(), TAG_HEADER_OVERLAY, 24);
                actionBar.addView(overlay, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            bindOverlay(overlay, pack, light, densityVal);
            overlay.bringToFront();

            // Perch active Atmosphere Pack hat/crown directly onto Telegram's chat list title
            boolean showHat = cfg.applyAtmosphereTitleHat
                    && pack.emblemHatStyle != AtmospherePack.EmblemHatStyle.NONE;
            if (showHat) {
                View titleAnchor = findActionBarTitleView(actionBar);
                AtmosphereArtwork.TitleHatOverlayView hatView;
                if (existingHat instanceof AtmosphereArtwork.TitleHatOverlayView) {
                    hatView = (AtmosphereArtwork.TitleHatOverlayView) existingHat;
                } else {
                    hatView = new AtmosphereArtwork.TitleHatOverlayView(actionBar.getContext());
                    hatView.setTag(TAG_TITLE_HAT_OVERLAY);
                    actionBar.addView(hatView, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
                hatView.configure(pack, titleAnchor, light);
                hatView.bringToFront();
                // Reposition once layout settles (handles title width/visibility animations cleanly)
                actionBar.post(hatView::invalidate);
            } else if (existingHat != null) {
                existingHat.setVisibility(View.GONE);
            }
        } catch (Throwable ignored) {}
    }

    private static void syncChatBackgroundOverlay(Object chatActivity) {
        try {
            Object fragViewObj = MappedReflect.getObject(chatActivity, "BaseFragment", "fragmentView");
            if (!(fragViewObj instanceof ViewGroup)) return;
            ViewGroup contentView = (ViewGroup) fragViewObj;

            View existing = contentView.findViewWithTag(TAG_CHAT_BG_OVERLAY);
            DesignConfig.State cfg = DesignConfig.getState();
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null
                    && cfg.applyAtmosphereToTelegram
                    && cfg.applyAtmosphereChatBg
                    && pack.isActive();

            if (!show) {
                if (existing != null) existing.setVisibility(View.GONE);
                return;
            }

            boolean light = Theme.isLight();
            float densityVal = AtmosphereEngine.resolveEffectiveParticleDensity(cfg, pack) * 0.58f;
            ParticleOverlayView particles;
            if (existing instanceof ParticleOverlayView) {
                particles = (ParticleOverlayView) existing;
                particles.setVisibility(View.VISIBLE);
            } else {
                particles = new ParticleOverlayView(contentView.getContext());
                particles.setTag(TAG_CHAT_BG_OVERLAY);
                particles.setClickable(false);
                particles.setFocusable(false);
                particles.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                particles.setAlpha(0.82f);

                // Place right behind the messages RecyclerListView (above the wallpaper drawable)
                int insertIdx = findChatParticlesInsertIndex(contentView);
                contentView.addView(particles, insertIdx, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            particles.configure(pack, light, densityVal);
        } catch (Throwable ignored) {}
    }

    private static int findChatParticlesInsertIndex(ViewGroup contentView) {
        int count = contentView.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = contentView.getChildAt(i);
            String clsName = child.getClass().getName().toLowerCase();
            if (clsName.contains("recycler") || clsName.contains("chatlistview")) {
                return i;
            }
        }
        return 0;
    }

    private static View findActionBarTitleView(ViewGroup actionBar) {
        // 1. Prefer mapped titleTextView field on ActionBar
        Object tv = MappedReflect.getObject(actionBar, "ActionBar", "titleTextView");
        if (tv instanceof View[]) {
            View[] arr = (View[]) tv;
            if (arr.length > 0 && arr[0] != null) return arr[0];
        } else if (tv instanceof View) {
            return (View) tv;
        }
        // 2. Scan direct children for SimpleTextView or TextView displaying the title
        Class<?> simpleTvCls = ClassLoad.getClass(ClassNames.SIMPLE_TEXT_VIEW, Utils.classLoader, false);
        View fallback = null;
        for (int i = 0; i < actionBar.getChildCount(); i++) {
            View child = actionBar.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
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

            ViewGroup drawerHost = null;
            for (int i = container.getChildCount() - 1; i >= 0; i--) {
                View child = container.getChildAt(i);
                if (child instanceof ViewGroup && child.getClass().getSimpleName().toLowerCase().contains("list")) {
                    drawerHost = container;
                    break;
                }
            }
            if (drawerHost == null) return;

            View existing = drawerHost.findViewWithTag(TAG_DRAWER_OVERLAY);
            DesignConfig.State cfg = DesignConfig.getState();
            AtmospherePack pack = AtmosphereEngine.resolveActivePack();
            boolean show = cfg != null && cfg.applyAtmosphereToTelegram && pack.isActive();

            if (!show) {
                if (existing != null) existing.setVisibility(View.GONE);
                return;
            }

            boolean light = Theme.isLight();
            FrameLayout overlay;
            if (existing instanceof FrameLayout) {
                overlay = (FrameLayout) existing;
                overlay.setVisibility(View.VISIBLE);
            } else {
                overlay = createOverlayContainer(drawerHost.getContext(), TAG_DRAWER_OVERLAY, 26);
                int hPx = Math.round(28f * drawerHost.getResources().getDisplayMetrics().density);
                drawerHost.addView(overlay, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, hPx, Gravity.TOP));
            }
            bindOverlay(overlay, pack, light, 0f);
            overlay.bringToFront();
        } catch (Throwable ignored) {}
    }

    private static FrameLayout createOverlayContainer(Context ctx, String tag, int decorHeightDp) {
        FrameLayout box = new FrameLayout(ctx);
        box.setTag(tag);
        box.setClickable(false);
        box.setFocusable(false);
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        box.setAlpha(0.88f);

        ParticleOverlayView particles = new ParticleOverlayView(ctx);
        box.addView(particles, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        AtmosphereArtwork.HeaderDecorView decor = new AtmosphereArtwork.HeaderDecorView(ctx);
        int decorH = Math.round(decorHeightDp * ctx.getResources().getDisplayMetrics().density);
        box.addView(decor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, decorH, Gravity.TOP));
        return box;
    }

    private static void bindOverlay(FrameLayout overlay, AtmospherePack pack, boolean light, float particleDensity) {
        for (int i = 0; i < overlay.getChildCount(); i++) {
            View child = overlay.getChildAt(i);
            if (child instanceof ParticleOverlayView) {
                ((ParticleOverlayView) child).configure(pack, light, particleDensity);
            } else if (child instanceof AtmosphereArtwork.HeaderDecorView) {
                ((AtmosphereArtwork.HeaderDecorView) child).configure(pack, light);
            }
        }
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
