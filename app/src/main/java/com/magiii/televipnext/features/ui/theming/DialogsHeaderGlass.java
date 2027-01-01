package com.magiii.televipnext.features.ui.theming;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.RequiresApi;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages {@code DialogsActivity}'s native AGSL Liquid Glass header in both
 * {@link LiquidGlass#HEADER_STYLE_PILLS} (floating capsules via {@code ActionBar#setupGlass}) and
 * {@link LiquidGlass#HEADER_STYLE_BAR} (full-width native {@code BlurredBackgroundDrawable} bar),
 * including live switching, Day/Night color sync, and Search fade-out.
 */
final class DialogsHeaderGlass {

    private static final String EXTRA_HIDDEN_HEADER_GLASS = "tv_lg_hidden_header_glass";

    private static final Map<Object, HeaderState> LIVE_HEADERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, WeakReference<Object>> ACTION_BAR_TO_DIALOGS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, HeaderState> COMPACT_PILL_MENUS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<HeaderState> ACTIVE_TITLE_DRAW_STATE = new ThreadLocal<>();
    private static final Set<Class<?>> HOOKED_TITLE_DRAWABLE_CLASSES =
            Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final ConcurrentHashMap<Class<?>, SimpleTextMetrics> SIMPLE_TEXT_METRICS_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, AnimatedTextMetrics> ANIMATED_TEXT_METRICS_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field[]> STORIES_DRAWABLE_FIELDS_CACHE =
            new ConcurrentHashMap<>();
    private static final Field[] NO_FIELDS = new Field[0];
    private static final Method MISSING_METHOD = resolveMissingMethodSentinel();
    private static final Field MISSING_FIELD = resolveMissingFieldSentinel();

    private static Method resolveMissingMethodSentinel() {
        try {
            return DialogsHeaderGlass.class.getDeclaredMethod("resolveMissingMethodSentinel");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field resolveMissingFieldSentinel() {
        try {
            return DialogsHeaderGlass.class.getDeclaredField("MISSING_FIELD");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final class SimpleTextMetrics {
        final Method exactWidthIncludeDrawables;
        final Method textWidth;
        final Method getText;
        final Method rightDrawableWidth;

        SimpleTextMetrics(Class<?> cls) {
            this.exactWidthIncludeDrawables = findZeroArgNumberMethod(
                    cls, "SimpleTextView", "getExactWidthIncludeDrawables", float.class);
            this.textWidth = findZeroArgNumberMethod(
                    cls, "SimpleTextView", "getTextWidth", int.class);
            this.getText = findZeroArgMethod(cls, "SimpleTextView", "getText", CharSequence.class);
            this.rightDrawableWidth = findZeroArgNumberMethod(
                    cls, "SimpleTextView", "getRightDrawableWidth", int.class);
        }

        private static Method findZeroArgNumberMethod(
                Class<?> cls, String owner, String rawName, Class<?> retType) {
            Method m = MappedReflect.probeInstanceMethod(cls, owner, rawName);
            if (m != null && m.getReturnType() == retType) {
                m.setAccessible(true);
                return m;
            }
            return MISSING_METHOD;
        }

        private static Method findZeroArgMethod(
                Class<?> cls, String owner, String rawName, Class<?> retType) {
            Method m = MappedReflect.probeInstanceMethod(cls, owner, rawName);
            if (m != null && retType.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m;
            }
            return MISSING_METHOD;
        }
    }

    private static final class AnimatedTextMetrics {
        final Field drawableField;
        final Method getText;
        final Method widthMethod;
        final Method drawableWidthMethod;
        final Field drawableTextPaintField;

        AnimatedTextMetrics(Class<?> cls) {
            Method gt = MappedReflect.probeInstanceMethod(cls, "AnimatedTextView", "getText");
            if (gt == null) gt = ReflectHelper.findMethodInHierarchy(cls, "getText", false);
            this.getText = (gt != null && CharSequence.class.isAssignableFrom(gt.getReturnType()))
                    ? makeAccessible(gt) : MISSING_METHOD;

            Method wm = findWidthMethod(cls);
            this.widthMethod = wm != null ? wm : MISSING_METHOD;

            Field df = findAnimatedDrawableField(cls);
            this.drawableField = df != null ? df : MISSING_FIELD;

            Method dwm = MISSING_METHOD;
            Field paintFld = MISSING_FIELD;
            if (df != null) {
                Class<?> drCls = df.getType();
                Method cand = findWidthMethod(drCls);
                if (cand != null) dwm = cand;
                for (Class<?> c = drCls; c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers())
                                && TextPaint.class.isAssignableFrom(f.getType())) {
                            f.setAccessible(true);
                            paintFld = f;
                            break;
                        }
                    }
                    if (paintFld != MISSING_FIELD) break;
                }
            }
            this.drawableWidthMethod = dwm;
            this.drawableTextPaintField = paintFld;
        }

        private static Method makeAccessible(Method m) {
            m.setAccessible(true);
            return m;
        }

        private static Method findWidthMethod(Class<?> cls) {
            for (String candidate : new String[]{"width", "getCurrentWidth", "finalWidth"}) {
                Method m = ReflectHelper.findMethodExactIfExists(cls, candidate);
                if (m != null && !Modifier.isStatic(m.getModifiers())
                        && (m.getReturnType() == float.class || m.getReturnType() == int.class)) {
                    m.setAccessible(true);
                    return m;
                }
            }
            return null;
        }

        private static Field findAnimatedDrawableField(Class<?> cls) {
            Field fallback = null;
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || !Drawable.class.isAssignableFrom(f.getType())) {
                        continue;
                    }
                    if ("drawable".equals(f.getName())) {
                        f.setAccessible(true);
                        return f;
                    }
                    if (f.getType() != Drawable.class && fallback == null) {
                        fallback = f;
                    }
                }
            }
            if (fallback != null) {
                fallback.setAccessible(true);
            }
            return fallback;
        }
    }

    private static volatile Symbols cachedSymbols;
    private static volatile boolean symbolsResolved;
    private static volatile boolean hooksInstalled;
    private static volatile boolean searchProgressChecked;
    private static volatile Field cachedSearchProgressField;
    private static volatile boolean hasAnyLiveHeader;
    private static volatile boolean hasAnyCompactPillMenu;
    private static volatile WeakReference<View> lastFastActionBar;
    private static volatile HeaderState lastFastState;
    private static volatile WeakReference<Object> lastFastDialogs;
    private static volatile HeaderState lastFastDialogsState;

    private DialogsHeaderGlass() {}

    private static final class HeaderState {
        final WeakReference<Object> dialogsRef;
        final WeakReference<ViewGroup> actionBarRef;
        boolean origStateSaved;
        boolean pillsConfigured;
        int activeStyle = LiquidGlass.HEADER_STYLE_OFF;
        int syncedGen = Integer.MIN_VALUE;
        int lastBarW = -1;
        int lastBarH = -1;
        int lastBarAlpha = -1;
        Object glassTitleDrawable;
        Object glassBackDrawable;
        Object glassMenuDrawable;
        Object[] glassExtraDrawables;
        Drawable glassBarDrawable;
        Object glassFactory;
        Object glassColorProvider;
        boolean origClipChildren;
        Drawable origActionBarBg;
        boolean savedActionBarBg;
        float origMenuTx;
        boolean hasOrigMenuTx;
        float origBackTx;
        boolean hasOrigBackTx;
        Drawable origActionModeBg;
        boolean savedActionModeBg;
        int origActionModeFirstLeftMargin;
        boolean savedActionModeFirstLeftMargin;
        final WeakHashMap<View, int[]> origMenuChildMargins = new WeakHashMap<>();
        boolean compactMenuGeometry;
        boolean compactActionModeGeometry;
        float lastHeaderGlassAlpha = 1f;
        boolean headerGlassAlphaMutated;
        final float[] titleContentSpan = new float[2];

        HeaderState(Object dialogsActivity, ViewGroup actionBar) {
            this.dialogsRef = new WeakReference<>(dialogsActivity);
            this.actionBarRef = new WeakReference<>(actionBar);
        }
    }

    private static HeaderState lookupFastHeaderState(View ab) {
        if (!hasAnyLiveHeader || ab == null) return null;
        WeakReference<View> fastAbRef = lastFastActionBar;
        if (fastAbRef != null && fastAbRef.get() == ab) {
            HeaderState fast = lastFastState;
            if (fast != null) return fast;
        }
        WeakReference<Object> daRef = ACTION_BAR_TO_DIALOGS.get(ab);
        Object da = daRef != null ? daRef.get() : null;
        if (da == null) return null;
        HeaderState state = LIVE_HEADERS.get(da);
        if (state != null) {
            lastFastActionBar = new WeakReference<>(ab);
            lastFastState = state;
        }
        return state;
    }

    private static HeaderState lookupFastDialogsState(Object da) {
        if (da == null) return null;
        WeakReference<Object> fastDaRef = lastFastDialogs;
        if (fastDaRef != null && fastDaRef.get() == da) {
            HeaderState fast = lastFastDialogsState;
            if (fast != null) return fast;
        }
        HeaderState state = LIVE_HEADERS.get(da);
        if (state != null) {
            lastFastDialogs = new WeakReference<>(da);
            lastFastDialogsState = state;
        }
        return state;
    }

    private static void clearFastHeaderCacheFor(View ab) {
        WeakReference<View> fastAbRef = lastFastActionBar;
        if (fastAbRef != null && fastAbRef.get() == ab) {
            lastFastActionBar = null;
            lastFastState = null;
        }
    }

    private static final class Symbols {
        Class<?> dialogsActivityCls;
        Class<?> actionBarCls;
        Method drawBlurMethod;
        Field contentViewDialogsField;
        Field daActionBarField;
        Field daResourceProviderField;
        Field daFactoryGlassField;
        Method providerActionBarGlass;
        Method abSetupGlass;
        Field abGlassEnabled;
        Field abGlassTitle;
        Field abGlassBack;
        Field abGlassMenu;
        Field[] abGlassExtras;
        Field abMenu;
        Field abActionMode;
        Field abBackButton;
        Field abSearchFieldVisible;
        Field abActionModeVisible;
        Field abTitleTextView;
        Field abSubtitleTextView;
        Field abAdditionalSubtitleTextView;
        Field abCenterTitleAndGlass;
        Method abUpdateColors;
        Method abMenuSetGlassMode;
        Field abMenuGlassModeField;
        Method abMenuGetItemsWidth;
        Class<?> abMenuItemCls;
        Method factoryCreate;
        Method bbdSetColorProvider;
        Method bbdSetPadding;
        Method bbdSetRadius;
        Method bbdUpdateColors;

        boolean canBuildBarDrawable() {
            return factoryCreate != null && bbdSetColorProvider != null
                    && bbdSetPadding != null && bbdSetRadius != null;
        }

        static Symbols resolve() {
            Class<?> cvCls = ClassLoad.getClass(ClassNames.DIALOGS_CONTENT_VIEW, Utils.classLoader, false);
            Class<?> daCls = ClassLoad.getClass(ClassNames.DIALOGS_ACTIVITY, Utils.classLoader, false);
            Class<?> bfCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
            Class<?> abCls = ClassLoad.getClass(ClassNames.ACTION_BAR, Utils.classLoader, false);
            Class<?> factoryCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_FACTORY, Utils.classLoader, false);
            Class<?> colorProviderCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_COLOR_PROVIDER, Utils.classLoader, false);
            Class<?> providerImplCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_PROVIDER_IMPL, Utils.classLoader, false);
            if (cvCls == null || daCls == null || bfCls == null || abCls == null
                    || factoryCls == null || colorProviderCls == null || providerImplCls == null) {
                return null;
            }

            Method drawBlur = MappedReflect.probeInstanceMethod(
                    cvCls, "DialogsActivity$ContentView", "drawBlurRect",
                    Canvas.class, float.class, Rect.class, Paint.class, boolean.class);
            if (drawBlur == null) {
                drawBlur = MappedReflect.probeInstanceMethod(
                        cvCls, "DialogsActivity$ContentView", "drawBlurRect",
                        Canvas.class, float.class, Rect.class, Paint.class);
            }
            Field daField = MappedReflect.resolveField(cvCls, "DialogsActivity$ContentView", "this$0");
            if (drawBlur == null || daField == null || Modifier.isStatic(daField.getModifiers())
                    || !daCls.isAssignableFrom(daField.getType())) {
                return null;
            }

            Field daActionBar = MappedReflect.resolveField(bfCls, "BaseFragment", "actionBar");
            Field daFactoryGlass = MappedReflect.resolveField(daCls, "DialogsActivity", "iBlur3FactoryGlass");
            Method abSetup = MappedReflect.probeInstanceMethod(
                    abCls, "ActionBar", "setupGlass", factoryCls, colorProviderCls, boolean.class);
            if (abSetup == null) {
                abSetup = MappedReflect.probeInstanceMethod(
                        abCls, "ActionBar", "setupGlass", factoryCls, colorProviderCls, boolean.class, boolean.class);
            }
            Field abGlassOn = MappedReflect.resolveField(abCls, "ActionBar", "glassEnabled");
            Field abTitle = MappedReflect.resolveField(abCls, "ActionBar", "glassTitleDrawable");
            Field abBack = MappedReflect.resolveField(abCls, "ActionBar", "glassBackDrawable");
            Field abMenuDr = MappedReflect.resolveField(abCls, "ActionBar", "glassMenuDrawable");
            if (daActionBar == null || daFactoryGlass == null || abSetup == null
                    || abGlassOn == null || abGlassOn.getType() != boolean.class
                    || abTitle == null || abBack == null || abMenuDr == null
                    || !factoryCls.isAssignableFrom(daFactoryGlass.getType())) {
                return null;
            }

            Method providerGlass = findStaticSingleArgMethod(
                    providerImplCls, Obfuscate.getMethodName("BlurredBackgroundProviderImpl", "actionBarGlass"),
                    colorProviderCls);
            if (providerGlass == null) return null;

            Symbols s = new Symbols();
            s.dialogsActivityCls = daCls;
            s.actionBarCls = abCls;
            s.drawBlurMethod = drawBlur;
            s.contentViewDialogsField = daField;
            s.daActionBarField = daActionBar;
            s.daResourceProviderField = MappedReflect.resolveField(bfCls, "BaseFragment", "resourceProvider");
            s.daFactoryGlassField = daFactoryGlass;
            s.providerActionBarGlass = providerGlass;
            s.abSetupGlass = abSetup;
            s.abGlassEnabled = abGlassOn;
            s.abGlassTitle = abTitle;
            s.abGlassBack = abBack;
            s.abGlassMenu = abMenuDr;
            s.abGlassExtras = resolveExtraGlassFields(abCls);
            s.abMenu = MappedReflect.resolveField(abCls, "ActionBar", "menu");
            s.abActionMode = MappedReflect.resolveField(abCls, "ActionBar", "actionMode");
            s.abBackButton = MappedReflect.resolveField(abCls, "ActionBar", "backButtonImageView");
            Field searchVis = MappedReflect.resolveField(abCls, "ActionBar", "isSearchFieldVisible");
            s.abSearchFieldVisible = (searchVis != null && searchVis.getType() == boolean.class) ? searchVis : null;
            Field amVis = MappedReflect.probeField(abCls, "ActionBar", "actionModeVisible");
            s.abActionModeVisible = (amVis != null && amVis.getType() == boolean.class) ? amVis : null;
            s.abTitleTextView = MappedReflect.probeField(abCls, "ActionBar", "titleTextView");
            s.abSubtitleTextView = MappedReflect.probeField(abCls, "ActionBar", "subtitleTextView");
            s.abAdditionalSubtitleTextView = MappedReflect.probeField(abCls, "ActionBar", "additionalSubtitleTextView");
            Field centerTitle = MappedReflect.probeField(abCls, "ActionBar", "centerTitleAndGlass");
            s.abCenterTitleAndGlass = (centerTitle != null && centerTitle.getType() == boolean.class) ? centerTitle : null;
            s.abUpdateColors = MappedReflect.probeInstanceMethod(abCls, "ActionBar", "updateColors");

            Class<?> abmCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU, Utils.classLoader, false);
            s.abMenuSetGlassMode = abmCls != null
                    ? MappedReflect.probeInstanceMethod(abmCls, "ActionBarMenu", "setGlassMode", boolean.class)
                    : null;
            Field abmGlassFld = abmCls != null
                    ? MappedReflect.probeField(abmCls, "ActionBarMenu", "glassMode")
                    : null;
            s.abMenuGlassModeField = (abmGlassFld != null && !Modifier.isStatic(abmGlassFld.getModifiers())
                    && abmGlassFld.getType() == boolean.class) ? abmGlassFld : null;
            s.abMenuGetItemsWidth = abmCls != null
                    ? MappedReflect.probeInstanceMethod(abmCls, "ActionBarMenu", "getItemsWidth")
                    : null;
            s.abMenuItemCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ITEM, Utils.classLoader, false);

            Class<?> bbdCls = ClassLoad.getClass(ClassNames.BLURRED_BACKGROUND_DRAWABLE, Utils.classLoader, false);
            s.factoryCreate = findFactoryCreateMethod(
                    factoryCls, Obfuscate.getMethodName("BlurredBackgroundDrawableViewFactory", "create"),
                    colorProviderCls, bbdCls);
            s.bbdSetColorProvider = findSingleArgSetter(
                    bbdCls, Obfuscate.getMethodName("BlurredBackgroundDrawable", "setColorProvider"),
                    colorProviderCls);
            s.bbdSetPadding = bbdCls != null
                    ? MappedReflect.probeInstanceMethod(bbdCls, "BlurredBackgroundDrawable", "setPadding", int.class)
                    : null;
            s.bbdSetRadius = bbdCls != null
                    ? MappedReflect.probeInstanceMethod(bbdCls, "BlurredBackgroundDrawable", "setRadius", float.class)
                    : null;
            s.bbdUpdateColors = bbdCls != null
                    ? MappedReflect.probeInstanceMethod(bbdCls, "BlurredBackgroundDrawable", "updateColors")
                    : null;
            return s;
        }
    }

    private static Symbols getOrResolveSymbols() {
        Symbols syms = cachedSymbols;
        if (syms != null) return syms;
        if (symbolsResolved) return null;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null;
        syms = Symbols.resolve();
        if (syms != null) {
            cachedSymbols = syms;
            symbolsResolved = true;
        } else if (ObfuscationManager.peekCurrent() != null) {
            symbolsResolved = true;
        }
        return syms;
    }

    static boolean isSupported() {
        return getOrResolveSymbols() != null;
    }

    static boolean isBarStyleSupported() {
        Symbols syms = getOrResolveSymbols();
        return syms != null && syms.canBuildBarDrawable();
    }

    @RequiresApi(Build.VERSION_CODES.S)
    static synchronized String installHooks() {
        final Symbols syms = getOrResolveSymbols();
        if (syms == null) return null;
        if (hooksInstalled) {
            return syms.actionBarCls.getName() + "#" + syms.abSetupGlass.getName()
                    + "(already)";
        }
        hooksInstalled = true;

        Method daCreateView = MappedReflect.probeInstanceMethod(
                syms.dialogsActivityCls, "DialogsActivity", "createView", Context.class);
        if (daCreateView != null) {
            HMethod.hookMethod(daCreateView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject != null) {
                        syncDialogsHeader(param.thisObject, LiquidGlass.getSnapshot());
                    }
                }
            });
        }

        Method daCreateActionMode = MappedReflect.probeInstanceMethod(
                syms.dialogsActivityCls, "DialogsActivity", "createActionMode", String.class);
        if (daCreateActionMode != null) {
            HMethod.hookMethod(daCreateActionMode, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object da = param.thisObject;
                    if (da == null) return;
                    HeaderState state = LIVE_HEADERS.get(da);
                    if (state != null && state.activeStyle != LiquidGlass.HEADER_STYLE_OFF) {
                        ViewGroup ab = getDialogsActionBar(syms, da);
                        if (ab != null) {
                            try {
                                syncActionModeBgAndInset(getFieldView(syms.abActionMode, ab), state, state.activeStyle);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            });
        }

        Method daDestroy = MappedReflect.probeInstanceMethod(
                syms.dialogsActivityCls, "BaseFragment", "onFragmentDestroy");
        if (daDestroy != null) {
            HMethod.hookMethod(daDestroy, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Object da = param.thisObject;
                    if (da == null) return;
                    HeaderState removed = LIVE_HEADERS.remove(da);
                    if (removed != null) {
                        ViewGroup ab = removed.actionBarRef.get();
                        if (ab != null) {
                            ACTION_BAR_TO_DIALOGS.remove(ab);
                        }
                        synchronized (COMPACT_PILL_MENUS) {
                            COMPACT_PILL_MENUS.values().removeIf(st -> st == removed);
                            hasAnyCompactPillMenu = !COMPACT_PILL_MENUS.isEmpty();
                        }
                        if (lastFastState == removed || (ab != null && lastFastActionBar != null && lastFastActionBar.get() == ab)) {
                            lastFastActionBar = null;
                            lastFastState = null;
                        }
                        if (lastFastDialogsState == removed || (lastFastDialogs != null && lastFastDialogs.get() == da)) {
                            lastFastDialogs = null;
                            lastFastDialogsState = null;
                        }
                        hasAnyLiveHeader = !ACTION_BAR_TO_DIALOGS.isEmpty();
                    }
                }
            });
        }

        if (syms.abMenuGetItemsWidth != null) {
            HMethod.hookMethod(syms.abMenuGetItemsWidth, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!hasAnyCompactPillMenu || !(param.thisObject instanceof ViewGroup)) return;
                    View menuView = (View) param.thisObject;
                    HeaderState state = COMPACT_PILL_MENUS.get(menuView);
                    if (state == null || state.activeStyle != LiquidGlass.HEADER_STYLE_PILLS) return;
                    Object res = param.getResult();
                    if (!(res instanceof Integer)) return;
                    int raw = (Integer) res;
                    if (raw <= 0) return;
                    float[] bounds = new float[4];
                    if (!measureVisibleMenuItems(menuView, syms.abMenuItemCls, bounds)) return;
                    float density = menuView.getResources() != null
                            ? menuView.getResources().getDisplayMetrics().density : 1f;
                    int span = Math.round(bounds[1] - bounds[0]);
                    int adjusted = computeCompactMenuAdjustedItemsWidthPx(
                            raw, span, Math.round(bounds[2]), Math.round(bounds[3]), density);
                    if (adjusted != raw) {
                        param.setResult(adjusted);
                    }
                }
            });
        }

        if (syms.abUpdateColors != null && syms.bbdUpdateColors != null) {
            HMethod.hookMethod(syms.abUpdateColors, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!hasAnyLiveHeader || !(param.thisObject instanceof View)) return;
                    HeaderState state = lookupFastHeaderState((View) param.thisObject);
                    if (state != null && state.activeStyle == LiquidGlass.HEADER_STYLE_BAR
                            && state.glassBarDrawable != null) {
                        try {
                            syms.bbdUpdateColors.invoke(state.glassBarDrawable);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            });
        }

        Method abDispatchDraw = ReflectHelper.findMethodInHierarchy(
                syms.actionBarCls, "dispatchDraw", false, Canvas.class);
        if (abDispatchDraw != null) {
            HMethod.hookMethod(abDispatchDraw, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!hasAnyLiveHeader || !(param.thisObject instanceof View)) return;
                    View ab = (View) param.thisObject;
                    HeaderState state = lookupFastHeaderState(ab);
                    if (state == null || state.activeStyle == LiquidGlass.HEADER_STYLE_OFF) return;
                    Object da = state.dialogsRef.get();
                    if (da == null) return;
                    try {
                        float sp = getDialogsSearchProgress(da);
                        boolean sfv = isSearchFieldVisible(syms, ab);
                        float factor = LiquidGlass.computeDialogsHeaderGlassAlpha(sp, sfv);
                        state.lastHeaderGlassAlpha = factor;
                        if (state.activeStyle == LiquidGlass.HEADER_STYLE_BAR) {
                            Drawable barDr = state.glassBarDrawable;
                            if (barDr != null && factor > 0.001f
                                    && param.args != null && param.args.length > 0
                                    && param.args[0] instanceof Canvas) {
                                int w = ab.getWidth();
                                int h = ab.getHeight();
                                if (w > 0 && h > 0) {
                                    if (w != state.lastBarW || h != state.lastBarH) {
                                        barDr.setBounds(0, 0, w, h);
                                        state.lastBarW = w;
                                        state.lastBarH = h;
                                    }
                                    int barAlpha = LiquidGlass.clamp(Math.round(255f * factor), 0, 255);
                                    if (barAlpha != state.lastBarAlpha) {
                                        barDr.setAlpha(barAlpha);
                                        state.lastBarAlpha = barAlpha;
                                    }
                                    barDr.draw((Canvas) param.args[0]);
                                }
                            }
                            return;
                        }
                        if (state.compactMenuGeometry) {
                            alignCompactMenuToGlassPill(syms, ab, getFieldView(syms.abMenu, ab), state.origMenuTx, sfv);
                        }
                        if (state.compactActionModeGeometry) {
                            alignCompactMenuToGlassPill(syms, ab, getFieldView(syms.abActionMode, ab), 0f, false);
                        }
                        if (factor <= 0.001f) {
                            Object titleDr = syms.abGlassTitle.get(ab);
                            Object backDr = syms.abGlassBack.get(ab);
                            Object menuDr = syms.abGlassMenu.get(ab);
                            int extraCount = syms.abGlassExtras.length;
                            boolean anyHidden = titleDr != null || backDr != null || menuDr != null;
                            Object[] saved = new Object[3 + extraCount];
                            saved[0] = titleDr;
                            saved[1] = backDr;
                            saved[2] = menuDr;
                            for (int i = 0; i < extraCount; i++) {
                                Object extraDr = syms.abGlassExtras[i].get(ab);
                                saved[3 + i] = extraDr;
                                if (extraDr != null) anyHidden = true;
                            }
                            if (anyHidden) {
                                param.setObjectExtra(EXTRA_HIDDEN_HEADER_GLASS, saved);
                                if (titleDr != null) syms.abGlassTitle.set(ab, null);
                                if (backDr != null) syms.abGlassBack.set(ab, null);
                                if (menuDr != null) syms.abGlassMenu.set(ab, null);
                                for (int i = 0; i < extraCount; i++) {
                                    if (saved[3 + i] != null) syms.abGlassExtras[i].set(ab, null);
                                }
                            }
                        } else if (factor < 0.999f || state.headerGlassAlphaMutated) {
                            int alpha = LiquidGlass.clamp(Math.round(255f * factor), 0, 255);
                            Object titleDr = syms.abGlassTitle.get(ab);
                            if (titleDr instanceof Drawable) ((Drawable) titleDr).setAlpha(alpha);
                            Object backDr = syms.abGlassBack.get(ab);
                            if (backDr instanceof Drawable) ((Drawable) backDr).setAlpha(alpha);
                            for (Field extraFld : syms.abGlassExtras) {
                                Object extraDr = extraFld.get(ab);
                                if (extraDr instanceof Drawable) ((Drawable) extraDr).setAlpha(alpha);
                            }
                            state.headerGlassAlphaMutated = factor < 0.999f;
                        }
                        if (factor > 0.001f && sp <= 0.001f && !sfv && !isActionModeActive(syms, ab)) {
                            Object titleDr = syms.abGlassTitle.get(ab);
                            if (titleDr instanceof Drawable && titleDr == state.glassTitleDrawable) {
                                ensureTitleDrawableDrawHook(titleDr);
                                ACTIVE_TITLE_DRAW_STATE.set(state);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    ACTIVE_TITLE_DRAW_STATE.remove();
                    Object extra = param.getObjectExtra(EXTRA_HIDDEN_HEADER_GLASS);
                    if (!(extra instanceof Object[]) || !(param.thisObject instanceof View)) return;
                    Object[] saved = (Object[]) extra;
                    if (saved.length < 3) return;
                    View ab = (View) param.thisObject;
                    try {
                        if (saved[0] != null) syms.abGlassTitle.set(ab, saved[0]);
                        if (saved[1] != null) syms.abGlassBack.set(ab, saved[1]);
                        if (saved[2] != null) syms.abGlassMenu.set(ab, saved[2]);
                        for (int i = 0; i < syms.abGlassExtras.length && (3 + i) < saved.length; i++) {
                            if (saved[3 + i] != null) syms.abGlassExtras[i].set(ab, saved[3 + i]);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        final boolean isFiveArg = syms.drawBlurMethod.getParameterTypes().length == 5;
        syms.drawBlurMethod.setAccessible(true);
        HMethod.hookMethod(syms.drawBlurMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.thisObject == null || param.args == null || param.args.length < 4) {
                    return;
                }
                if (isFiveArg && !Boolean.TRUE.equals(param.args[4])) {
                    return;
                }
                try {
                    Object da = syms.contentViewDialogsField.get(param.thisObject);
                    if (da == null) return;
                    HeaderState cached = lookupFastDialogsState(da);
                    int activeStyle;
                    if (cached != null && cached.syncedGen == LiquidGlass.getConfigGeneration()
                            && cached.activeStyle != LiquidGlass.HEADER_STYLE_OFF) {
                        activeStyle = cached.activeStyle;
                    } else {
                        activeStyle = syncDialogsHeader(da, LiquidGlass.getSnapshot());
                        cached = lookupFastDialogsState(da);
                    }
                    if (activeStyle != LiquidGlass.HEADER_STYLE_OFF) {
                        ViewGroup ab = cached != null ? cached.actionBarRef.get() : getDialogsActionBar(syms, da);
                        float sp = getDialogsSearchProgress(da);
                        boolean sfv = isSearchFieldVisible(syms, ab);
                        if (ab != null && cached != null
                                && Math.abs(cached.lastHeaderGlassAlpha
                                        - LiquidGlass.computeDialogsHeaderGlassAlpha(sp, sfv)) > 0.001f) {
                            ab.invalidate();
                        }
                        if (LiquidGlass.shouldSuppressDialogsDrawBlurRect(sp, sfv)) {
                            param.setResult(null);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        });

        return syms.actionBarCls.getName() + "#" + syms.abSetupGlass.getName()
                + "(" + syms.daFactoryGlassField.getName() + "," + syms.providerActionBarGlass.getName()
                + ",bar=" + syms.canBuildBarDrawable() + ")";
    }

    static float getDialogsSearchProgress(Object dialogsActivity) {
        if (dialogsActivity == null) return 0f;
        Field f = cachedSearchProgressField;
        if (f == null && !searchProgressChecked) {
            f = MappedReflect.resolveField(dialogsActivity.getClass(), "DialogsActivity", "searchProgress");
            if (f != null && f.getType() == float.class) {
                cachedSearchProgressField = f;
            }
            if (f != null || ObfuscationManager.peekCurrent() != null) {
                searchProgressChecked = true;
            }
        }
        if (f == null) return 0f;
        try {
            float v = f.getFloat(dialogsActivity);
            if (Float.isNaN(v) || v <= 0f) return 0f;
            return Math.min(1f, v);
        } catch (Throwable ignored) {
            return 0f;
        }
    }

    static void onFragmentResumed(Object fragment, LiquidGlass.TuningSnapshot snap) {
        Symbols syms = cachedSymbols;
        if (syms != null && syms.dialogsActivityCls.isInstance(fragment)) {
            syncDialogsHeader(fragment, snap);
        }
    }

    static void syncAll(LiquidGlass.TuningSnapshot snap) {
        List<Object> targets;
        synchronized (LIVE_HEADERS) {
            if (LIVE_HEADERS.isEmpty()) return;
            targets = new ArrayList<>(LIVE_HEADERS.keySet());
        }
        for (Object da : targets) {
            if (da != null) {
                syncDialogsHeader(da, snap);
            }
        }
    }

    private static int syncDialogsHeader(Object da, LiquidGlass.TuningSnapshot snap) {
        Symbols syms = cachedSymbols;
        if (syms == null || da == null) return LiquidGlass.HEADER_STYLE_OFF;
        ViewGroup ab = getDialogsActionBar(syms, da);
        if (ab == null) return LiquidGlass.HEADER_STYLE_OFF;

        int desired = LiquidGlass.resolveEffectiveHeaderStyle(
                snap.mode, snap.headerStyle,
                snap.mode != LiquidGlass.MODE_DEFAULT || LiquidGlass.resolveNativeCanBlurChat());
        if (desired == LiquidGlass.HEADER_STYLE_BAR && !syms.canBuildBarDrawable()) {
            desired = LiquidGlass.HEADER_STYLE_OFF;
        }

        HeaderState state;
        synchronized (LIVE_HEADERS) {
            state = LIVE_HEADERS.get(da);
            if (state == null || state.actionBarRef.get() != ab) {
                state = new HeaderState(da, ab);
                LIVE_HEADERS.put(da, state);
            }
        }
        lastFastDialogs = new WeakReference<>(da);
        lastFastDialogsState = state;

        int curGen = LiquidGlass.getConfigGeneration();
        try {
            if (state.activeStyle == desired) {
                state.syncedGen = curGen;
                if (desired == LiquidGlass.HEADER_STYLE_OFF) return LiquidGlass.HEADER_STYLE_OFF;
                if (desired == LiquidGlass.HEADER_STYLE_PILLS
                        && syms.abGlassEnabled.getBoolean(ab) && syms.abGlassTitle.get(ab) != null) {
                    return LiquidGlass.HEADER_STYLE_PILLS;
                }
                if (desired == LiquidGlass.HEADER_STYLE_BAR && state.glassBarDrawable != null) {
                    return LiquidGlass.HEADER_STYLE_BAR;
                }
            }

            if (desired == LiquidGlass.HEADER_STYLE_PILLS) {
                captureOriginalActionBarState(ab, syms, state);
                snapshotMenuChildMargins(getFieldView(syms.abMenu, ab), state);
                snapshotMenuChildMargins(getFieldView(syms.abActionMode, ab), state);
                if (!ensureGlassFactoryAndProvider(da, syms, state)) return state.activeStyle;
                if (!state.pillsConfigured) {
                    if (syms.abSetupGlass.getParameterTypes().length == 4) {
                        syms.abSetupGlass.invoke(ab, state.glassFactory, state.glassColorProvider,
                                Boolean.FALSE, Boolean.FALSE);
                    } else {
                        syms.abSetupGlass.invoke(ab, state.glassFactory, state.glassColorProvider, Boolean.FALSE);
                    }
                    View menuAfterSetup = getFieldView(syms.abMenu, ab);
                    state.compactMenuGeometry = configurePillMenuGeometry(syms, menuAfterSetup, state, false, false);
                    View amAfterSetup = getFieldView(syms.abActionMode, ab);
                    state.compactActionModeGeometry = configurePillMenuGeometry(syms, amAfterSetup, state, true, false);
                    syncActionModeBgAndInset(amAfterSetup, state, LiquidGlass.HEADER_STYLE_PILLS);
                    state.glassTitleDrawable = syms.abGlassTitle.get(ab);
                    state.glassBackDrawable = syms.abGlassBack.get(ab);
                    state.glassMenuDrawable = syms.abGlassMenu.get(ab);
                    if (syms.abGlassExtras.length > 0) {
                        state.glassExtraDrawables = new Object[syms.abGlassExtras.length];
                        for (int i = 0; i < syms.abGlassExtras.length; i++) {
                            state.glassExtraDrawables[i] = syms.abGlassExtras[i].get(ab);
                        }
                    }
                    state.pillsConfigured = true;
                } else {
                    ab.setBackground(null);
                    ab.setClipChildren(false);
                    syms.abGlassEnabled.setBoolean(ab, true);
                    syms.abGlassTitle.set(ab, state.glassTitleDrawable);
                    syms.abGlassBack.set(ab, state.glassBackDrawable);
                    syms.abGlassMenu.set(ab, state.glassMenuDrawable);
                    if (state.glassExtraDrawables != null) {
                        for (int i = 0; i < syms.abGlassExtras.length && i < state.glassExtraDrawables.length; i++) {
                            syms.abGlassExtras[i].set(ab, state.glassExtraDrawables[i]);
                        }
                    }

                    float density = ab.getResources().getDisplayMetrics().density;
                    float menuTx = -Math.round(10f * density);
                    View menu = getFieldView(syms.abMenu, ab);
                    if (menu != null) {
                        state.compactMenuGeometry = configurePillMenuGeometry(syms, menu, state, false, true);
                        if (!state.compactMenuGeometry) {
                            menu.setTranslationX(menuTx);
                        }
                    } else {
                        state.compactMenuGeometry = false;
                    }
                    View am = getFieldView(syms.abActionMode, ab);
                    if (am != null) {
                        state.compactActionModeGeometry = configurePillMenuGeometry(syms, am, state, true, true);
                        if (!state.compactActionModeGeometry) {
                            am.setTranslationX(menuTx);
                        }
                        syncActionModeBgAndInset(am, state, LiquidGlass.HEADER_STYLE_PILLS);
                    } else {
                        state.compactActionModeGeometry = false;
                    }
                    View back = getFieldView(syms.abBackButton, ab);
                    if (back != null) {
                        back.setTranslationX(Math.round(2f * density));
                    }
                }
                if (syms.abUpdateColors != null) {
                    syms.abUpdateColors.invoke(ab);
                }
                ACTION_BAR_TO_DIALOGS.put(ab, new WeakReference<>(da));
                hasAnyLiveHeader = true;
                lastFastActionBar = new WeakReference<>(ab);
                lastFastState = state;
                state.activeStyle = LiquidGlass.HEADER_STYLE_PILLS;
                state.syncedGen = curGen;
            } else if (desired == LiquidGlass.HEADER_STYLE_BAR) {
                captureOriginalActionBarState(ab, syms, state);
                if (!ensureGlassFactoryAndProvider(da, syms, state)) return state.activeStyle;
                restoreFloatingPillsLayout(ab, syms, state, LiquidGlass.HEADER_STYLE_BAR);
                ab.setBackground(null);
                if (state.glassBarDrawable == null) {
                    Object dr = syms.factoryCreate.getParameterTypes().length == 1
                            ? syms.factoryCreate.invoke(state.glassFactory, ab)
                            : syms.factoryCreate.invoke(state.glassFactory, ab, null, Boolean.FALSE);
                    if (dr instanceof Drawable) {
                        syms.bbdSetColorProvider.invoke(dr, state.glassColorProvider);
                        syms.bbdSetPadding.invoke(dr, 0);
                        syms.bbdSetRadius.invoke(dr, 0f);
                        state.glassBarDrawable = (Drawable) dr;
                        state.lastBarW = -1;
                        state.lastBarH = -1;
                        state.lastBarAlpha = -1;
                    }
                }
                if (state.glassBarDrawable == null) return state.activeStyle;
                if (syms.bbdUpdateColors != null) {
                    syms.bbdUpdateColors.invoke(state.glassBarDrawable);
                }
                ACTION_BAR_TO_DIALOGS.put(ab, new WeakReference<>(da));
                hasAnyLiveHeader = true;
                lastFastActionBar = new WeakReference<>(ab);
                lastFastState = state;
                state.activeStyle = LiquidGlass.HEADER_STYLE_BAR;
                state.syncedGen = curGen;
            } else {
                ACTION_BAR_TO_DIALOGS.remove(ab);
                clearFastHeaderCacheFor(ab);
                hasAnyLiveHeader = !ACTION_BAR_TO_DIALOGS.isEmpty();
                restoreFloatingPillsLayout(ab, syms, state, LiquidGlass.HEADER_STYLE_OFF);
                state.lastHeaderGlassAlpha = 1f;
                state.activeStyle = LiquidGlass.HEADER_STYLE_OFF;
                state.syncedGen = curGen;
            }

            ab.requestLayout();
            ab.invalidate();
            ViewParent parent = ab.getParent();
            if (parent instanceof View) {
                ((View) parent).invalidate();
            }
            return state.activeStyle;
        } catch (Throwable t) {
            Logger.e(t);
            return state.activeStyle;
        }
    }

    private static void captureOriginalActionBarState(
            ViewGroup ab, Symbols syms, HeaderState state) throws IllegalAccessException {
        if (state.origStateSaved) return;
        state.origClipChildren = ab.getClipChildren();
        state.origActionBarBg = ab.getBackground();
        state.savedActionBarBg = true;
        View menu = getFieldView(syms.abMenu, ab);
        if (menu != null) {
            state.origMenuTx = menu.getTranslationX();
            state.hasOrigMenuTx = true;
            snapshotMenuChildMargins(menu, state);
        }
        View back = getFieldView(syms.abBackButton, ab);
        if (back != null) {
            state.origBackTx = back.getTranslationX();
            state.hasOrigBackTx = true;
        }
        View am = getFieldView(syms.abActionMode, ab);
        if (am != null) {
            snapshotMenuChildMargins(am, state);
            if (!state.savedActionModeBg) {
                state.origActionModeBg = am.getBackground();
                state.savedActionModeBg = true;
            }
        }
        state.origStateSaved = true;
    }

    static int[] computeShrinkWrappedTitlePillBoundsPx(
            int origLeft,
            int origRight,
            float contentMinX,
            float contentMaxX,
            boolean hasContent,
            boolean isRtl,
            float density) {
        if (!hasContent || origRight <= origLeft || contentMaxX <= contentMinX) {
            return new int[]{origLeft, origRight};
        }
        int edgeInset = Math.round(6f * density);
        int pillMinVisible = Math.round(46f * density);
        int endPad = Math.round(16f * density);
        if (!isRtl) {
            int visibleLeft = origLeft + edgeInset;
            int desiredVisibleRight = Math.max(visibleLeft + pillMinVisible, Math.round(contentMaxX) + endPad);
            int newRight = Math.min(origRight, desiredVisibleRight + edgeInset);
            newRight = Math.max(newRight, Math.min(origRight, origLeft + pillMinVisible + edgeInset * 2));
            return new int[]{origLeft, newRight};
        }
        int visibleRight = origRight - edgeInset;
        int desiredVisibleLeft = Math.min(visibleRight - pillMinVisible, Math.round(contentMinX) - endPad);
        int newLeft = Math.max(origLeft, desiredVisibleLeft - edgeInset);
        newLeft = Math.min(newLeft, Math.max(origLeft, origRight - pillMinVisible - edgeInset * 2));
        return new int[]{newLeft, origRight};
    }

    private static void ensureTitleDrawableDrawHook(Object drawable) {
        if (drawable == null) return;
        Class<?> cls = drawable.getClass();
        if (!HOOKED_TITLE_DRAWABLE_CLASSES.add(cls)) return;
        Method drawM = ReflectHelper.findMethodInHierarchy(cls, "draw", false, Canvas.class);
        if (drawM == null) return;
        HMethod.hookMethod(drawM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                HeaderState state = ACTIVE_TITLE_DRAW_STATE.get();
                if (state == null || param.thisObject != state.glassTitleDrawable
                        || !(param.thisObject instanceof Drawable)) {
                    return;
                }
                tightenTitleGlassDrawableBounds(state, (Drawable) param.thisObject);
            }
        });
    }

    private static void tightenTitleGlassDrawableBounds(HeaderState state, Drawable titleDrawable) {
        Symbols syms = cachedSymbols;
        if (syms == null || state == null || titleDrawable == null) return;
        Rect orig = titleDrawable.getBounds();
        if (orig == null || orig.width() <= 0 || orig.height() <= 0) return;
        ViewGroup ab = state.actionBarRef.get();
        Object da = state.dialogsRef.get();
        if (ab == null || da == null || ab.getWidth() <= 0) return;
        try {
            if (syms.abCenterTitleAndGlass != null && syms.abCenterTitleAndGlass.getBoolean(ab)) {
                return;
            }
        } catch (Throwable ignored) {}

        float density = ab.getResources() != null
                ? ab.getResources().getDisplayMetrics().density : 1f;
        boolean isRtl = ab.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        float[] span = state.titleContentSpan;
        span[0] = Float.MAX_VALUE;
        span[1] = -Float.MAX_VALUE;
        boolean hasContent = false;

        try {
            View back = getFieldView(syms.abBackButton, ab);
            if (back != null && back.getVisibility() == View.VISIBLE
                    && back.getAlpha() > 0.05f && back.getWidth() > 0) {
                float bx = back.getX();
                includeSpan(span, bx, bx + back.getWidth());
                hasContent = true;
            }

            Object storiesObj = MappedReflect.getObject(da, "DialogsActivity", "dialogStoriesCell");
            if (storiesObj instanceof ViewGroup) {
                ViewGroup storiesCell = (ViewGroup) storiesObj;
                if (storiesCell.getVisibility() == View.VISIBLE && storiesCell.getAlpha() > 0.05f) {
                    float dx = storiesCell.getLeft() - ab.getLeft() + storiesCell.getTranslationX();
                    Object titleViewObj = MappedReflect.getObject(storiesCell, "DialogStoriesCell", "titleView");
                    if (titleViewObj instanceof View) {
                        View tv = (View) titleViewObj;
                        if (tv.getVisibility() == View.VISIBLE && tv.getAlpha() > 0.05f && tv.getWidth() > 0) {
                            float tw = measureTitleViewTextWidthPx(tv);
                            if (tw > 0f) {
                                float tvX = dx + relativeXInAncestor(tv, storiesCell);
                                if (!isRtl) {
                                    includeSpan(span, tvX, tvX + tw);
                                } else {
                                    float tvRight = tvX + tv.getWidth();
                                    includeSpan(span, tvRight - tw, tvRight);
                                }
                                hasContent = true;
                            }
                        }
                    }

                    int headerMaxH = Math.round(64f * density);
                    int itemMaxW = Math.round(72f * density);
                    int abH = ab.getHeight();
                    for (int i = 0; i < storiesCell.getChildCount(); i++) {
                        View child = storiesCell.getChildAt(i);
                        if (!(child instanceof ViewGroup)) continue;
                        if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0.05f) continue;
                        int ch = child.getHeight();
                        if (ch <= 0 || ch > headerMaxH || child.getTop() >= abH) continue;
                        ViewGroup miniGroup = (ViewGroup) child;
                        float groupX = dx + miniGroup.getX();
                        for (int j = 0; j < miniGroup.getChildCount(); j++) {
                            View item = miniGroup.getChildAt(j);
                            if (item == null || item.getVisibility() != View.VISIBLE
                                    || item.getAlpha() <= 0.05f) {
                                continue;
                            }
                            int iw = item.getWidth();
                            if (iw <= 0 || iw > itemMaxW) continue;
                            float ix = groupX + item.getX();
                            includeSpan(span, ix, ix + iw);
                            hasContent = true;
                        }
                    }

                    int iconMaxPx = Math.round(48f * density);
                    for (Field df : getStoriesDrawableFields(storiesCell.getClass())) {
                        try {
                            Object dObj = df.get(storiesCell);
                            if (!(dObj instanceof Drawable)) continue;
                            Rect b = ((Drawable) dObj).getBounds();
                            if (b == null || b.width() <= 0 || b.height() <= 0
                                    || b.width() > iconMaxPx || b.height() > iconMaxPx) {
                                continue;
                            }
                            if (b.centerY() < 0 || b.centerY() > abH) continue;
                            float dl = dx + b.left;
                            float dr = dx + b.right;
                            if (dl >= orig.left - iconMaxPx && dr <= orig.right + iconMaxPx) {
                                includeSpan(span, dl, dr);
                                hasContent = true;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }

            if (syms.abTitleTextView != null) {
                Object titleObj = syms.abTitleTextView.get(ab);
                if (titleObj instanceof Object[]) {
                    Object[] arr = (Object[]) titleObj;
                    for (Object item : arr) {
                        if (includeSimpleTextViewSpan(item, ab, isRtl, span)) {
                            hasContent = true;
                        }
                    }
                } else if (includeSimpleTextViewSpan(titleObj, ab, isRtl, span)) {
                    hasContent = true;
                }
            }
            if (syms.abSubtitleTextView != null
                    && includeSimpleTextViewSpan(syms.abSubtitleTextView.get(ab), ab, isRtl, span)) {
                hasContent = true;
            }
            if (syms.abAdditionalSubtitleTextView != null
                    && includeSimpleTextViewSpan(syms.abAdditionalSubtitleTextView.get(ab), ab, isRtl, span)) {
                hasContent = true;
            }
        } catch (Throwable ignored) {
            return;
        }

        if (!hasContent) return;
        int[] adjusted = computeShrinkWrappedTitlePillBoundsPx(
                orig.left, orig.right, span[0], span[1], true, isRtl, density);
        if (adjusted[0] != orig.left || adjusted[1] != orig.right) {
            titleDrawable.setBounds(adjusted[0], orig.top, adjusted[1], orig.bottom);
        }
    }

    private static void includeSpan(float[] span, float left, float right) {
        if (right <= left) return;
        if (left < span[0]) span[0] = left;
        if (right > span[1]) span[1] = right;
    }

    private static float relativeXInAncestor(View view, View ancestor) {
        float x = 0f;
        View cur = view;
        while (cur != null && cur != ancestor) {
            x += cur.getX();
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return cur == ancestor ? x : view.getX();
    }

    private static boolean isAncestryVisibleInActionBar(View view, ViewGroup ab) {
        View cur = view;
        while (cur != null && cur != ab) {
            if (cur.getVisibility() != View.VISIBLE || cur.getAlpha() <= 0.05f) {
                return false;
            }
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return cur == ab;
    }

    private static boolean includeSimpleTextViewSpan(
            Object tvObj, ViewGroup ab, boolean isRtl, float[] span) {
        if (!(tvObj instanceof View)) return false;
        View tv = (View) tvObj;
        if (tv.getVisibility() != View.VISIBLE || tv.getAlpha() <= 0.05f || tv.getWidth() <= 0) {
            return false;
        }
        if (!isAncestryVisibleInActionBar(tv, ab)) return false;
        float w = measureSimpleTextViewWidthPx(tv);
        if (w <= 0f) return false;
        float x = relativeXInAncestor(tv, ab);
        if (!isRtl) {
            includeSpan(span, x, x + Math.min(w, tv.getWidth()));
        } else {
            float right = x + tv.getWidth();
            includeSpan(span, right - Math.min(w, tv.getWidth()), right);
        }
        return true;
    }

    private static float measureSimpleTextViewWidthPx(View tv) {
        Class<?> cls = tv.getClass();
        SimpleTextMetrics m = SIMPLE_TEXT_METRICS_CACHE.get(cls);
        if (m == null) {
            m = new SimpleTextMetrics(cls);
            SIMPLE_TEXT_METRICS_CACHE.putIfAbsent(cls, m);
        }
        if (m.getText != MISSING_METHOD) {
            try {
                Object txt = m.getText.invoke(tv);
                if (!(txt instanceof CharSequence) || ((CharSequence) txt).length() == 0) {
                    return 0f;
                }
            } catch (Throwable ignored) {}
        }
        if (m.exactWidthIncludeDrawables != MISSING_METHOD) {
            try {
                Object val = m.exactWidthIncludeDrawables.invoke(tv);
                if (val instanceof Number) {
                    float f = ((Number) val).floatValue();
                    if (f > 0f) return f;
                }
            } catch (Throwable ignored) {}
        }
        float base = 0f;
        if (m.textWidth != MISSING_METHOD) {
            try {
                Object val = m.textWidth.invoke(tv);
                if (val instanceof Number) base = ((Number) val).floatValue();
            } catch (Throwable ignored) {}
        }
        if (base > 0f && m.rightDrawableWidth != MISSING_METHOD) {
            try {
                Object val = m.rightDrawableWidth.invoke(tv);
                if (val instanceof Number) {
                    base += Math.max(0f, ((Number) val).floatValue());
                }
            } catch (Throwable ignored) {}
        }
        return base;
    }

    private static float measureTitleViewTextWidthPx(View tv) {
        Class<?> cls = tv.getClass();
        AnimatedTextMetrics m = ANIMATED_TEXT_METRICS_CACHE.get(cls);
        if (m == null) {
            m = new AnimatedTextMetrics(cls);
            ANIMATED_TEXT_METRICS_CACHE.putIfAbsent(cls, m);
        }
        if (m.widthMethod != MISSING_METHOD) {
            try {
                Object val = m.widthMethod.invoke(tv);
                if (val instanceof Number) {
                    float f = ((Number) val).floatValue();
                    if (f > 0f) return f;
                }
            } catch (Throwable ignored) {}
        }
        if (m.drawableField != MISSING_FIELD) {
            try {
                Object dr = m.drawableField.get(tv);
                if (dr != null) {
                    if (m.drawableWidthMethod != MISSING_METHOD) {
                        Object val = m.drawableWidthMethod.invoke(dr);
                        if (val instanceof Number) {
                            float f = ((Number) val).floatValue();
                            if (f > 0f) return f;
                        }
                    }
                    if (m.getText != MISSING_METHOD && m.drawableTextPaintField != MISSING_FIELD) {
                        Object txtObj = m.getText.invoke(tv);
                        Object tpObj = m.drawableTextPaintField.get(dr);
                        if (txtObj instanceof CharSequence && tpObj instanceof TextPaint) {
                            CharSequence cs = (CharSequence) txtObj;
                            if (cs.length() > 0) {
                                return ((TextPaint) tpObj).measureText(cs, 0, cs.length());
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return tv.getWidth();
    }

    private static Field[] getStoriesDrawableFields(Class<?> cls) {
        Field[] cached = STORIES_DRAWABLE_FIELDS_CACHE.get(cls);
        if (cached != null) return cached;
        List<Field> list = null;
        for (Class<?> c = cls; c != null && c != Object.class && !c.getName().startsWith("android."); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (Drawable.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    if (list == null) list = new ArrayList<>(4);
                    list.add(f);
                }
            }
        }
        Field[] res = list == null ? NO_FIELDS : list.toArray(new Field[0]);
        Field[] prev = STORIES_DRAWABLE_FIELDS_CACHE.putIfAbsent(cls, res);
        return prev != null ? prev : res;
    }

    private static boolean isActionModeActive(Symbols syms, View ab) {
        if (syms == null || ab == null) return false;
        try {
            if (syms.abActionModeVisible != null) {
                return syms.abActionModeVisible.getBoolean(ab);
            }
            View am = getFieldView(syms.abActionMode, ab);
            return am != null && am.getVisibility() == View.VISIBLE && am.getAlpha() > 0.05f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean shouldDisableGlassMenuCompression(
            int childWidthPx, int leftMarginPx, int rightMarginPx, float density) {
        int compactThresholdPx = Math.round(40f * density);
        if (childWidthPx > 0 && childWidthPx < compactThresholdPx) {
            return true;
        }
        return leftMarginPx > 0 || rightMarginPx > 0;
    }

    static int computeCompactMenuGlassPillWidthPx(
            int itemsSpanPx, int firstItemWidthPx, int lastItemWidthPx, float density) {
        if (itemsSpanPx <= 0) return 0;
        int pillMinPx = Math.round(46f * density);
        int leftPad = firstItemWidthPx > 0 ? Math.max(0, (pillMinPx - firstItemWidthPx) / 2) : 0;
        int rightPad = lastItemWidthPx > 0 ? Math.max(0, (pillMinPx - lastItemWidthPx) / 2) : 0;
        return Math.max(pillMinPx, itemsSpanPx + leftPad + rightPad);
    }

    static int computeCompactMenuAdjustedItemsWidthPx(
            int rawItemsWidthPx, int itemsSpanPx, int firstItemWidthPx, int lastItemWidthPx, float density) {
        if (rawItemsWidthPx <= 0 || itemsSpanPx <= 0) return rawItemsWidthPx;
        int targetVisiblePillPx = computeCompactMenuGlassPillWidthPx(
                itemsSpanPx, firstItemWidthPx, lastItemWidthPx, density);
        int checkInsetPx = Math.round(1f * density) * 2;
        return Math.max(rawItemsWidthPx, targetVisiblePillPx + checkInsetPx);
    }

    static float computeCompactMenuCenteredTranslationX(
            int actionBarWidthPx,
            int menuLeftPx,
            float minItemXPx,
            float maxItemRightPx,
            int targetVisiblePillPx,
            float density) {
        if (actionBarWidthPx <= 0 || targetVisiblePillPx <= 0 || maxItemRightPx <= minItemXPx) {
            return 0f;
        }
        float iconsCenterInAb = menuLeftPx + (minItemXPx + maxItemRightPx) * 0.5f;
        float pillCenterInAb = actionBarWidthPx - Math.round(6f * density) - targetVisiblePillPx * 0.5f;
        return (float) Math.round(pillCenterInAb - iconsCenterInAb);
    }

    private static boolean measureVisibleMenuItems(
            View menuView, Class<?> abMenuItemCls, float[] outBounds) {
        if (!(menuView instanceof ViewGroup) || outBounds == null || outBounds.length < 4) {
            return false;
        }
        ViewGroup vg = (ViewGroup) menuView;
        float minX = Float.MAX_VALUE;
        float maxRight = -Float.MAX_VALUE;
        float firstW = 0f;
        float lastW = 0f;
        boolean found = false;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;
            int w = child.getWidth();
            if (w <= 0) continue;
            if (abMenuItemCls != null && !abMenuItemCls.isInstance(child)) continue;
            float x = child.getX();
            float right = x + w;
            if (x < minX) {
                minX = x;
                firstW = w;
            }
            if (right > maxRight) {
                maxRight = right;
                lastW = w;
            }
            found = true;
        }
        if (!found) return false;
        outBounds[0] = minX;
        outBounds[1] = maxRight;
        outBounds[2] = firstW;
        outBounds[3] = lastW;
        return true;
    }

    private static boolean configurePillMenuGeometry(
            Symbols syms, View menuView, HeaderState state, boolean isActionMode, boolean enableGlassWhenStandard) {
        if (menuView == null) return false;
        boolean compact = hasCustomCompactMenuGeometry(menuView, state);
        if (compact) {
            setActionBarMenuGlassMode(syms, menuView, false);
            restoreMenuChildMargins(menuView, state);
            menuView.setTranslationX(isActionMode ? 0f : state.origMenuTx);
            COMPACT_PILL_MENUS.put(menuView, state);
            hasAnyCompactPillMenu = true;
            menuView.forceLayout();
        } else {
            COMPACT_PILL_MENUS.remove(menuView);
            hasAnyCompactPillMenu = !COMPACT_PILL_MENUS.isEmpty();
            if (enableGlassWhenStandard) {
                setActionBarMenuGlassMode(syms, menuView, true);
            }
        }
        return compact;
    }

    private static void alignCompactMenuToGlassPill(
            Symbols syms, View ab, View menuView, float fallbackTx, boolean searchVisible) {
        if (menuView == null) return;
        if (searchVisible) {
            if (Math.abs(menuView.getTranslationX() - fallbackTx) >= 0.5f) {
                menuView.setTranslationX(fallbackTx);
            }
            return;
        }
        if (menuView.getVisibility() != View.VISIBLE || ab.getWidth() <= 0) return;
        float density = ab.getResources() != null
                ? ab.getResources().getDisplayMetrics().density : 1f;
        if (menuView.getRight() < ab.getWidth() - Math.round(4f * density)) return;
        float[] bounds = new float[4];
        if (!measureVisibleMenuItems(menuView, syms.abMenuItemCls, bounds)) return;
        int span = Math.round(bounds[1] - bounds[0]);
        int targetPill = computeCompactMenuGlassPillWidthPx(
                span, Math.round(bounds[2]), Math.round(bounds[3]), density);
        float desiredTx = computeCompactMenuCenteredTranslationX(
                ab.getWidth(), menuView.getLeft(), bounds[0], bounds[1], targetPill, density);
        if (Math.abs(menuView.getTranslationX() - desiredTx) >= 0.5f) {
            menuView.setTranslationX(desiredTx);
        }
    }

    private static void snapshotMenuChildMargins(View menuView, HeaderState state) {
        if (!(menuView instanceof ViewGroup) || state == null) return;
        ViewGroup vg = (ViewGroup) menuView;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child == null || state.origMenuChildMargins.containsKey(child)) continue;
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                state.origMenuChildMargins.put(child, new int[]{mlp.leftMargin, mlp.rightMargin});
            }
        }
    }

    private static boolean hasCustomCompactMenuGeometry(View menuView, HeaderState state) {
        if (!(menuView instanceof ViewGroup)) return false;
        ViewGroup vg = (ViewGroup) menuView;
        float density = vg.getResources() != null
                ? vg.getResources().getDisplayMetrics().density : 1f;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child == null) continue;
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (!(lp instanceof ViewGroup.MarginLayoutParams)) continue;
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            int[] orig = state != null ? state.origMenuChildMargins.get(child) : null;
            int left = orig != null ? orig[0] : mlp.leftMargin;
            int right = orig != null ? orig[1] : mlp.rightMargin;
            if (shouldDisableGlassMenuCompression(lp.width, left, right, density)) {
                return true;
            }
        }
        return false;
    }

    private static void restoreMenuChildMargins(View menuView, HeaderState state) {
        if (!(menuView instanceof ViewGroup) || state == null || state.origMenuChildMargins.isEmpty()) return;
        ViewGroup vg = (ViewGroup) menuView;
        boolean changed = false;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child == null) continue;
            int[] orig = state.origMenuChildMargins.get(child);
            if (orig == null) continue;
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
                if (mlp.leftMargin != orig[0] || mlp.rightMargin != orig[1]) {
                    mlp.leftMargin = orig[0];
                    mlp.rightMargin = orig[1];
                    child.setLayoutParams(mlp);
                    changed = true;
                }
            }
        }
        if (changed) {
            vg.requestLayout();
        }
    }

    private static boolean ensureGlassFactoryAndProvider(
            Object da, Symbols syms, HeaderState state) throws Exception {
        if (state.glassFactory != null && state.glassColorProvider != null) {
            return true;
        }
        Object factory = syms.daFactoryGlassField.get(da);
        if (factory == null) return false;
        Object rp = syms.daResourceProviderField != null ? syms.daResourceProviderField.get(da) : null;
        Object colorProvider = syms.providerActionBarGlass.invoke(null, rp);
        if (colorProvider == null) return false;
        state.glassFactory = factory;
        state.glassColorProvider = colorProvider;
        return true;
    }

    private static void restoreFloatingPillsLayout(
            ViewGroup ab, Symbols syms, HeaderState state, int targetStyle) throws IllegalAccessException {
        if (state.headerGlassAlphaMutated) {
            if (state.glassTitleDrawable instanceof Drawable) {
                ((Drawable) state.glassTitleDrawable).setAlpha(255);
            }
            if (state.glassBackDrawable instanceof Drawable) {
                ((Drawable) state.glassBackDrawable).setAlpha(255);
            }
            if (state.glassExtraDrawables != null) {
                for (Object extraDr : state.glassExtraDrawables) {
                    if (extraDr instanceof Drawable) {
                        ((Drawable) extraDr).setAlpha(255);
                    }
                }
            }
            state.headerGlassAlphaMutated = false;
        }
        syms.abGlassEnabled.setBoolean(ab, false);
        syms.abGlassTitle.set(ab, null);
        syms.abGlassBack.set(ab, null);
        syms.abGlassMenu.set(ab, null);
        for (Field extraFld : syms.abGlassExtras) {
            extraFld.set(ab, null);
        }
        if (state.origStateSaved) {
            ab.setClipChildren(state.origClipChildren);
        }
        if (targetStyle == LiquidGlass.HEADER_STYLE_OFF && state.savedActionBarBg) {
            ab.setBackground(state.origActionBarBg);
        }

        View menu = getFieldView(syms.abMenu, ab);
        if (menu != null) {
            COMPACT_PILL_MENUS.remove(menu);
            if (state.hasOrigMenuTx) menu.setTranslationX(state.origMenuTx);
            setActionBarMenuGlassMode(syms, menu, false);
            restoreMenuChildMargins(menu, state);
            menu.forceLayout();
        }
        View am = getFieldView(syms.abActionMode, ab);
        if (am != null) {
            COMPACT_PILL_MENUS.remove(am);
            am.setTranslationX(0f);
            setActionBarMenuGlassMode(syms, am, false);
            restoreMenuChildMargins(am, state);
            syncActionModeBgAndInset(am, state, targetStyle);
            am.forceLayout();
        }
        state.compactMenuGeometry = false;
        state.compactActionModeGeometry = false;
        hasAnyCompactPillMenu = !COMPACT_PILL_MENUS.isEmpty();
        View back = getFieldView(syms.abBackButton, ab);
        if (back != null && state.hasOrigBackTx) {
            back.setTranslationX(state.origBackTx);
        }
    }

    private static void syncActionModeBgAndInset(View am, HeaderState state, int style) {
        if (am == null || state == null) return;
        if (style != LiquidGlass.HEADER_STYLE_OFF) {
            if (!state.savedActionModeBg) {
                state.origActionModeBg = am.getBackground();
                state.savedActionModeBg = true;
            }
            am.setBackground(null);
        } else if (state.savedActionModeBg) {
            am.setBackground(state.origActionModeBg);
        }
        if (!(am instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) am;
        if (group.getChildCount() == 0) return;
        View first = group.getChildAt(0);
        if (first == null || !(first.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            return;
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) first.getLayoutParams();
        if (!state.savedActionModeFirstLeftMargin) {
            state.origActionModeFirstLeftMargin = lp.leftMargin;
            state.savedActionModeFirstLeftMargin = true;
        }
        float density = first.getResources().getDisplayMetrics().density;
        int targetLeft = (style == LiquidGlass.HEADER_STYLE_PILLS)
                ? state.origActionModeFirstLeftMargin + Math.round(14f * density)
                : state.origActionModeFirstLeftMargin;
        if (lp.leftMargin != targetLeft) {
            lp.leftMargin = targetLeft;
            first.setLayoutParams(lp);
        }
    }

    private static boolean isSearchFieldVisible(Symbols syms, View ab) {
        if (syms == null || syms.abSearchFieldVisible == null || ab == null) return false;
        try {
            return syms.abSearchFieldVisible.getBoolean(ab);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static ViewGroup getDialogsActionBar(Symbols syms, Object da) {
        if (syms == null || da == null) return null;
        try {
            Object ab = syms.daActionBarField.get(da);
            return ab instanceof ViewGroup ? (ViewGroup) ab : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static View getFieldView(Field f, Object target) throws IllegalAccessException {
        if (f == null || target == null) return null;
        Object val = f.get(target);
        return val instanceof View ? (View) val : null;
    }

    private static void setActionBarMenuGlassMode(Symbols syms, View menuView, boolean glass) {
        if (menuView == null) return;
        if (syms.abMenuSetGlassMode != null
                && syms.abMenuSetGlassMode.getDeclaringClass().isInstance(menuView)) {
            try {
                syms.abMenuSetGlassMode.invoke(menuView, glass);
            } catch (Throwable ignored) {
            }
            return;
        }
        if (syms.abMenuGlassModeField != null
                && syms.abMenuGlassModeField.getDeclaringClass().isInstance(menuView)) {
            try {
                syms.abMenuGlassModeField.setBoolean(menuView, glass);
                menuView.invalidate();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Field[] resolveExtraGlassFields(Class<?> abCls) {
        String raw = Obfuscate.getFieldName("ActionBar", "glassExtraDrawables");
        if (raw == null || raw.isEmpty() || "glassExtraDrawables".equals(raw)) {
            return new Field[0];
        }
        List<Field> out = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            Field f = ReflectHelper.findFieldIfExists(abCls, trimmed);
            if (f != null && !Modifier.isStatic(f.getModifiers())) {
                out.add(f);
            }
        }
        return out.toArray(new Field[0]);
    }

    static Method findStaticSingleArgMethod(Class<?> cls, String name, Class<?> returnBase) {
        if (cls == null || name == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
            if (m.getParameterTypes().length == 1 && !m.getParameterTypes()[0].isPrimitive()
                    && (returnBase == null || returnBase.isAssignableFrom(m.getReturnType()))) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    static Method findFactoryCreateMethod(
            Class<?> factoryCls, String name, Class<?> colorProviderCls, Class<?> bbdCls) {
        if (factoryCls == null || name == null || bbdCls == null) return null;
        Method singleArg = null;
        for (Method m : factoryCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
            if (!bbdCls.isAssignableFrom(m.getReturnType())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 3 && pt[0] == View.class && pt[2] == boolean.class
                    && (colorProviderCls == null || pt[1].isAssignableFrom(colorProviderCls))) {
                m.setAccessible(true);
                return m;
            }
            if (singleArg == null && pt.length == 1 && pt[0] == View.class) {
                singleArg = m;
            }
        }
        if (singleArg != null) {
            singleArg.setAccessible(true);
        }
        return singleArg;
    }

    static Method findSingleArgSetter(Class<?> cls, String name, Class<?> valueCls) {
        if (cls == null || name == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || !name.equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 1
                    && (m.getReturnType() == void.class || cls.isAssignableFrom(m.getReturnType()))
                    && (valueCls == null || pt[0].isAssignableFrom(valueCls))) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }
}
