package com.magiii.televipnext.xposed.pipelines;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import com.magiii.televipnext.xposed.HMethod;

/**
 * Unified core pipeline owning the single Xposed hook seam on {@code ChatMessageCell} and
 * {@code Theme.MessageDrawable}.
 *
 * <p>Features register lightweight adapters instead of installing overlapping hooks or repeating
 * reflection and offscreen 9-patch Canvas guards. Execution order is strictly deterministic:
 * <ol>
 *   <li>{@code ChatMessageCell#onMeasure}: {@link CellRenderInterceptor#onBeforeMeasure} can
 *       short-circuit Telegram's expensive measure pass for hidden/compact rows.</li>
 *   <li>{@code ChatMessageCell#drawBackground*}: {@link CellRenderInterceptor#onBeforeBackgroundDraw}
 *       runs FIRST (may skip or redirect Canvas to an unblurred RenderNode), then the pipeline
 *       arms {@link BubbleSurface} against that final Canvas.</li>
 *   <li>{@code Theme.MessageDrawable#draw(Canvas, Paint)}:
 *       <ul>
 *         <li>{@code before}: {@link BubblePaintModifier} scales bubble alpha (e.g. LiquidGlass).</li>
 *         <li>{@code after}: alpha restored immediately; exact {@code Path} extracted ONCE for the
 *             active non-cached Canvas; {@link BubbleBackgroundDecorator} draws onto that Canvas
 *             (e.g. Deleted highlight); {@link BubbleShapeListener} receives the same {@code Path}
 *             (e.g. Blur clip).</li>
 *       </ul>
 *   </li>
 *   <li>{@code ChatMessageCell#onDraw} &amp; {@code drawOverlays}:
 *       {@link CellRenderInterceptor} controls masking/blur; {@link CellOverlayDecorator} draws
 *       overlays (e.g. Media File Size) only when not suppressed.</li>
 *   <li>{@code ChatMessageCell#setMessageObject}: notifies {@link CellBindObserver}s on cell bind
 *       and recycle.</li>
 * </ol>
 */
public final class MessageBubblePipeline {

    public static final int MEASURE_PASSTHROUGH = -1;

    public static final int BG_PASSTHROUGH = 0;
    public static final int BG_SKIP = 1;
    public static final int BG_REDIRECTED = 2;

    public static final int BOUND_TOP = 0;
    public static final int BOUND_BOTTOM = 1;
    public static final int BOUND_HEIGHT = 2;
    public static final int BOUND_LAYOUT_HEIGHT = 3;
    public static final int BOUND_PASSTHROUGH = Integer.MIN_VALUE;

    /** Reusable per-draw bubble geometry &amp; target Canvas (valid only during callback). */
    public static final class BubbleSurface {
        public View cell;
        public Object messageObject;
        public Canvas canvas;
        public Path path;
        public final RectF bounds = new RectF();
        public boolean lightTheme;

        void reset() {
            cell = null;
            messageObject = null;
            canvas = null;
            path = null;
            bounds.setEmpty();
            lightTheme = true;
        }
    }

    /** Reusable result of drawing Telegram's native {@code MessageDrawable} shell into a rect. */
    public static final class NativeShellResult {
        public boolean drawn;
        public boolean darkSurface;
        public final RectF bounds = new RectF();

        public void reset() {
            drawn = false;
            darkSurface = false;
            bounds.setEmpty();
        }
    }

    /** Adjusts {@code MessageDrawable} opacity before draw (restored automatically afterwards). */
    public interface BubblePaintModifier {
        /** Returns desired opacity percentage in {@code 0..100}; {@code >= 100} is a no-op. */
        int resolveBubbleOpacityPercent();
    }

    /** Draws directly onto the active bubble background Canvas using the exact native {@code Path}. */
    public interface BubbleBackgroundDecorator {
        boolean shouldDecorate(View cell, Object messageObject);
        void onBubbleBackgroundDrawn(BubbleSurface surface);

        /**
         * Returns a lightweight state fingerprint for caching render nodes (e.g., {@code 0} when
         * inactive or active accent color ARGB when active).
         */
        default int getDecorationStateKey(View cell, Object messageObject) {
            return shouldDecorate(cell, messageObject) ? 1 : 0;
        }
    }

    /** Observes the validated native bubble {@code Path} &amp; bounds (must copy {@code Path} to retain). */
    public interface BubbleShapeListener {
        boolean wantsShapeCapture(View cell);
        void onBubbleShapeCaptured(BubbleSurface surface);
    }

    /** Draws foreground overlays after {@code drawOverlays} (auto-skipped when cell is masked). */
    public interface CellOverlayDecorator {
        void onDrawOverlays(View cell, Canvas canvas);
    }

    /** Passively observes {@code ChatMessageCell#setMessageObject} binds and view recycles. */
    public interface CellBindObserver {
        void onMessageBound(View cell, Object messageObject);
    }

    /** Controls cell measurement, draw replacement/redirection, bounds, and touch events. */
    public interface CellRenderInterceptor {
        default int onBeforeMeasure(View cell, int widthMeasureSpec, int heightMeasureSpec) {
            return MEASURE_PASSTHROUGH;
        }

        default boolean onBeforeDraw(View cell, Canvas[] canvasHolder) {
            return false;
        }

        default void onAfterDraw(View cell, Canvas canvas) {}

        default int onBeforeBackgroundDraw(
                View cell, Canvas[] canvasHolder, boolean insideOnDraw, boolean returnsBoolean) {
            return BG_PASSTHROUGH;
        }

        default void onAfterBackgroundDraw(View cell, boolean insideOnDraw, boolean returnedTrue) {}

        default boolean shouldSuppressExternalDraw(View cell) {
            return false;
        }

        default void onAfterExternalDraw(View cell) {}

        default boolean shouldSuppressOverlays(View cell) {
            return false;
        }

        default int overrideBackgroundBound(View cell, int boundKind) {
            return BOUND_PASSTHROUGH;
        }

        default boolean shouldSuppressAvatarImage(View cell) {
            return false;
        }

        default Boolean onTouchEvent(View cell, MotionEvent event) {
            return null;
        }
    }

    // Registered adapters (lock-free iteration on UI thread)
    private static final CopyOnWriteArrayList<BubblePaintModifier> PAINT_MODIFIERS = new CopyOnWriteArrayList<>();
    static final CopyOnWriteArrayList<BubbleBackgroundDecorator> BG_DECORATORS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<BubbleShapeListener> SHAPE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<CellRenderInterceptor> RENDER_INTERCEPTORS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<CellOverlayDecorator> OVERLAY_DECORATORS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<CellBindObserver> BIND_OBSERVERS = new CopyOnWriteArrayList<>();

    // Live weak registry of observed ChatMessageCell instances for instant refresh
    private static final int TAG_LIVE_CELL_REGISTERED = 0x54564D42;
    private static final Map<View, Boolean> LIVE_CELLS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Canvas[]> SCRATCH_CANVAS_HOLDER = ThreadLocal.withInitial(() -> new Canvas[1]);

    private static void registerLiveCellOnce(View cell) {
        if (cell.getTag(TAG_LIVE_CELL_REGISTERED) == null) {
            cell.setTag(TAG_LIVE_CELL_REGISTERED, Boolean.TRUE);
            LIVE_CELLS.put(cell, Boolean.TRUE);
        }
    }

    // Per-hook-group installation flags (each hook group installed at most once)
    private static volatile boolean mdHookAttempted = false;
    private static volatile String mdHookSummary = null;
    private static volatile boolean bgDrawHookInstalled = false;
    private static volatile boolean measureHookInstalled = false;
    private static volatile boolean onDrawHookInstalled = false;
    private static volatile boolean outboundsHookInstalled = false;
    private static volatile boolean clientHasOutboundsDraw = false;
    private static volatile boolean overlaysHookInstalled = false;
    private static volatile boolean clientHasDrawOverlays = false;
    private static volatile boolean externalDrawHookInstalled = false;
    private static volatile boolean boundsHookInstalled = false;
    private static volatile boolean touchHookInstalled = false;
    private static volatile boolean bindHookInstalled = false;

    // Cached theme brightness & accent (500ms TTL to avoid repeated reflection during scroll)
    private static volatile long lastThemeCheckMs;
    private static volatile boolean cachedLightTheme = true;
    private static volatile long lastAccentCheckMs;
    private static volatile int cachedAccentColor = 0;
    private static volatile int cachedActionBgKeyId = Integer.MIN_VALUE;

    // Thread-local draw pipeline state (pooled, zero-allocation on UI thread)
    private static final ThreadLocal<Boolean> IN_BUBBLE_PAINT_DRAW = new ThreadLocal<>();
    private static final ThreadLocal<View> LAST_ONDRAW_OUTBOUNDS_CELL = new ThreadLocal<>();
    private static final ThreadLocal<int[]> CELL_ON_DRAW_DEPTH = new ThreadLocal<int[]>() {
        @Override
        protected int[] initialValue() {
            return new int[]{0};
        }
    };

    static final class BgDrawContext {
        boolean active;
        View cell;
        Object msgObj;
        Canvas canvas;
        boolean needDecorate;
        boolean needShape;
        boolean drewDecor;
        final BubbleSurface surface = new BubbleSurface();
        final Path scratchPath = new Path();

        void reset() {
            active = false;
            cell = null;
            msgObj = null;
            canvas = null;
            needDecorate = false;
            needShape = false;
            drewDecor = false;
            surface.reset();
            scratchPath.reset();
        }
    }

    static final ThreadLocal<BgDrawContext> BG_CTX = new ThreadLocal<BgDrawContext>() {
        @Override
        protected BgDrawContext initialValue() {
            return new BgDrawContext();
        }
    };

    private MessageBubblePipeline() {}

    // -------------------------------------------------------------------------
    // Public registration API
    // -------------------------------------------------------------------------

    public static String registerBubblePaintModifier(BubblePaintModifier modifier) {
        if (modifier != null && !PAINT_MODIFIERS.contains(modifier)) {
            PAINT_MODIFIERS.add(modifier);
        }
        return ensureMessageDrawableHook();
    }

    public static boolean registerBackgroundDecorator(BubbleBackgroundDecorator decorator) {
        if (decorator != null && !BG_DECORATORS.contains(decorator)) {
            BG_DECORATORS.add(decorator);
        }
        boolean mdOk = ensureMessageDrawableHook() != null;
        boolean bgOk = ensureBackgroundDrawHooks();
        return mdOk && bgOk;
    }

    public static boolean registerShapeListener(BubbleShapeListener listener) {
        if (listener != null && !SHAPE_LISTENERS.contains(listener)) {
            SHAPE_LISTENERS.add(listener);
        }
        boolean mdOk = ensureMessageDrawableHook() != null;
        boolean bgOk = ensureBackgroundDrawHooks();
        return mdOk && bgOk;
    }

    public static void registerRenderInterceptor(CellRenderInterceptor interceptor) {
        if (interceptor != null && !RENDER_INTERCEPTORS.contains(interceptor)) {
            RENDER_INTERCEPTORS.add(interceptor);
        }
        ensureMeasureHook();
        ensureOnDrawHook();
        ensureOverlaysHook();
        ensureBackgroundDrawHooks();
        ensureBackgroundBoundsHooks();
        ensureTouchHook();
    }

    public static void registerOverlayDecorator(CellOverlayDecorator decorator) {
        if (decorator != null && !OVERLAY_DECORATORS.contains(decorator)) {
            OVERLAY_DECORATORS.add(decorator);
        }
        ensureOverlaysHook();
        if (!clientHasDrawOverlays) {
            ensureOnDrawHook();
        }
    }

    public static void registerCellBindObserver(CellBindObserver observer) {
        if (observer != null && !BIND_OBSERVERS.contains(observer)) {
            BIND_OBSERVERS.add(observer);
        }
        ensureSetMessageObjectHook();
    }

    /** Registers a floating {@code 32dp} side button beside eligible {@code ChatMessageCell} bubbles. */
    public static void registerSideButton(BubbleSideButton.Action action) {
        BubbleSideButtonHost.register(action);
    }

    /** Installs the minimal hook set needed by {@link BubbleSideButtonHost} (outbounds draw, touch, bind). */
    static void ensureSideButtonPipelineHooks() {
        ensureOutboundsHooks();
        ensureOnDrawHook();
        ensureTouchHook();
        ensureSetMessageObjectHook();
    }

    /** Invalidates {@code cell} and its parent list container so {@code drawOutboundsContent} repaints immediately. */
    public static void invalidateCellWithParent(View cell) {
        if (cell == null) return;
        cell.invalidate();
        if (cell.getParent() instanceof View) {
            ((View) cell.getParent()).invalidate();
        }
    }

    /** Schedules an animation-frame repaint on {@code cell} and its parent list container. */
    public static void postInvalidateCellWithParentOnAnimation(View cell) {
        if (cell == null) return;
        cell.postInvalidateOnAnimation();
        if (cell.getParent() instanceof View) {
            ((View) cell.getParent()).postInvalidateOnAnimation();
        }
    }

    // -------------------------------------------------------------------------
    // Shared helpers (eliminating duplicate reflection & math across features)
    // -------------------------------------------------------------------------

    public static Object getCellMessageObject(View cell) {
        return MessageBubbleReflect.getCellMessageObject(cell);
    }

    /** Returns {@code ChatMessageCell#currentMessagesGroup} (or {@code null} when standalone). */
    public static Object getCellMessagesGroup(View cell) {
        return MessageBubbleReflect.getCellMessagesGroup(cell);
    }

    /**
     * Resolves the message carrying the real caption/text for an album cell; returns {@code rawMsgObj}
     * unchanged for standalone messages and document groups.
     */
    public static Object resolveAlbumPrimaryTextMessage(View cell, Object rawMsgObj) {
        return MessageBubbleReflect.resolveAlbumPrimaryTextMessage(cell, rawMsgObj);
    }

    /** Populates {@code out} with {@code ChatMessageCell}'s background bounds; returns {@code true} if non-empty. */
    public static boolean getCellBackgroundBounds(View cell, Rect out) {
        return MessageBubbleReflect.getCellBackgroundBounds(cell, out);
    }

    /** Returns {@code true} when {@code rawMsgObj} represents an outgoing message. */
    public static boolean isMessageOutgoing(Object rawMsgObj) {
        return MessageBubbleReflect.isMessageOutgoing(rawMsgObj);
    }

    /** Returns {@code true} when {@code cell} displays a sender/channel avatar (R8-safe across all clients). */
    public static boolean hasVisibleAvatar(View cell) {
        return MessageBubbleReflect.hasVisibleAvatar(cell);
    }

    /** Returns Telegram's themed {@link Paint} for {@code cell} (e.g. {@code "paintChatActionBackground"}), or {@code null}. */
    public static Paint getCellThemedPaint(View cell, String key) {
        return MessageBubbleReflect.getCellThemedPaint(cell, key);
    }

    public static List<View> snapshotLiveCells() {
        synchronized (LIVE_CELLS) {
            return new ArrayList<>(LIVE_CELLS.keySet());
        }
    }

    /**
     * Computes a compact fingerprint representing active bubble paint modifiers and background
     * decorators for {@code (cell, messageObject)}, enabling cached RenderNodes to invalidate
     * automatically when opacity, deleted status, or highlight accent color changes.
     */
    public static int computeSurfaceStateKey(View cell, Object messageObject) {
        return computeSurfaceStateKey(PAINT_MODIFIERS, BG_DECORATORS, cell, messageObject);
    }

    public static int computeSurfaceStateKey(
            List<BubblePaintModifier> modifiers,
            List<BubbleBackgroundDecorator> decorators,
            View cell,
            Object messageObject) {
        int hash = resolveEffectiveBubbleOpacity(modifiers);
        if (decorators != null) {
            for (int i = 0, n = decorators.size(); i < n; i++) {
                BubbleBackgroundDecorator d = decorators.get(i);
                if (d == null) continue;
                try {
                    hash = 31 * hash + d.getDecorationStateKey(cell, messageObject);
                } catch (Throwable ignored) {}
            }
        }
        return hash;
    }

    public static boolean isLightThemeSafe() {
        long now = SystemClock.uptimeMillis();
        if (now - lastThemeCheckMs < 500L) {
            return cachedLightTheme;
        }
        lastThemeCheckMs = now;
        try {
            cachedLightTheme = Theme.isLight();
        } catch (Throwable ignored) {
            cachedLightTheme = true;
        }
        return cachedLightTheme;
    }

    /**
     * Resolves Telegram's active accent color ({@code key_chats_actionBackground}) cached with a
     * 500ms TTL so floating side buttons match the user's active Telegram theme without per-frame
     * reflection.
     */
    public static int getThemeAccentColorSafe(boolean light) {
        int fallback = light ? 0xFF2481CC : 0xFF3B9EFF;
        long now = SystemClock.uptimeMillis();
        if (now - lastAccentCheckMs < 500L && cachedAccentColor != 0) {
            return cachedAccentColor;
        }
        lastAccentCheckMs = now;
        int resolved = fallback;
        try {
            int keyId = cachedActionBgKeyId;
            if (keyId == Integer.MIN_VALUE) {
                Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
                if (themeCls != null) {
                    Field f = ReflectHelper.findFieldIfExists(themeCls, "key_chats_actionBackground");
                    if (f != null && f.getType() == int.class) {
                        f.setAccessible(true);
                        keyId = f.getInt(null);
                    } else {
                        keyId = -1;
                    }
                } else {
                    keyId = -1;
                }
                cachedActionBgKeyId = keyId;
            }
            if (keyId >= 0) {
                int c = Theme.getColor(keyId, 0);
                if (((c >>> 24) & 0xFF) >= 0xC0) {
                    resolved = c;
                }
            }
        } catch (Throwable ignored) {}
        cachedAccentColor = resolved;
        return resolved;
    }

    /** Pure-Java alpha scaler shared by bubble opacity modifiers and JVM tests. */
    public static int computeScaledAlpha(int originalAlpha, int opacityPercent) {
        int clampedOrig = Math.max(0, Math.min(255, originalAlpha));
        int clampedPct = Math.max(0, Math.min(100, opacityPercent));
        if (clampedPct >= 100) return clampedOrig;
        return Math.max(0, Math.min(255, Math.round(clampedOrig * (clampedPct / 100f))));
    }

    /** Pure-Java helper combining registered bubble opacity modifiers (minimum wins). */
    public static int resolveEffectiveBubbleOpacity(List<BubblePaintModifier> modifiers) {
        int result = 100;
        if (modifiers == null) return result;
        for (int i = 0, n = modifiers.size(); i < n; i++) {
            BubblePaintModifier m = modifiers.get(i);
            if (m == null) continue;
            try {
                int pct = m.resolveBubbleOpacityPercent();
                if (pct < result) {
                    result = Math.max(0, pct);
                }
            } catch (Throwable ignored) {}
        }
        return result;
    }

    /** Pure-Java perceptual luminance check deciding whether foreground text on a bubble should be light. */
    public static boolean isColorDarkForForeground(int argbColor) {
        int r = (argbColor >> 16) & 0xFF;
        int g = (argbColor >> 8) & 0xFF;
        int b = argbColor & 0xFF;
        double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        return lum < 0.68;
    }

    /**
     * Draws Telegram's real {@code Theme.MessageDrawable} shell (true theme fill/gradient,
     * dynamic {@code bubbleRadius}, drop shadow, curved tail, {@link BubblePaintModifier} opacity,
     * and {@link BubbleBackgroundDecorator} overlays such as Deleted highlights) into
     * {@code drawableBounds}, restoring the shared drawable's bounds afterwards.
     *
     * <p>Does not require {@code ChatMessageCell#onMeasure} or {@code drawBackground*} to run,
     * keeping compact/breaker rows lightweight while sharing the exact native bubble surface.</p>
     */
    public static boolean drawNativeBubbleShell(
            View cell,
            Canvas canvas,
            Rect drawableBounds,
            boolean outgoing,
            boolean isTopNear,
            boolean isBottomNear,
            NativeShellResult outResult) {
        return MessageBubbleReflect.drawNativeBubbleShell(
                cell, canvas, drawableBounds, outgoing, isTopNear, isBottomNear, outResult);
    }

    public static float dpf(Context ctx, float v) {
        float density = (ctx != null && ctx.getResources() != null)
                ? ctx.getResources().getDisplayMetrics().density
                : 2.5f;
        return v * density;
    }

    // -------------------------------------------------------------------------
    // Hook group 1: Theme.MessageDrawable#draw(Canvas, Paint)
    // -------------------------------------------------------------------------

    static synchronized String ensureMessageDrawableHook() {
        if (mdHookAttempted) return mdHookSummary;
        mdHookAttempted = true;

        Class<?> mdCls = ClassLoad.getClass(ClassNames.MESSAGE_DRAWABLE, Utils.classLoader, false);
        if (mdCls == null) return null;

        String drawName = Obfuscate.getMethodName("MessageDrawable", "drawWithPaint");
        Method drawMethod = MessageBubbleReflect.findInstanceMethod(mdCls, drawName, "draw", Canvas.class, Paint.class);
        if (drawMethod == null) {
            Logger.w("MessageBubblePipeline: MessageDrawable.draw(Canvas, Paint) not found on " + mdCls.getName());
            return null;
        }

        // Alpha field for LiquidGlass opacity scaling
        String alphaFieldName = Obfuscate.getFieldName("MessageDrawable", "alpha");
        Field alphaField = ReflectHelper.findFieldIfExists(mdCls, alphaFieldName);
        if (alphaField == null && !"alpha".equals(alphaFieldName)) {
            alphaField = ReflectHelper.findFieldIfExists(mdCls, "alpha");
        }
        if (alphaField != null && (Modifier.isStatic(alphaField.getModifiers()) || alphaField.getType() != int.class)) {
            alphaField = null;
        }
        if (alphaField != null) {
            alphaField.setAccessible(true);
        }

        // Path field + getPath() method for exact bubble Path extraction
        Field pathField = null;
        for (Field f : mdCls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Path.class) {
                f.setAccessible(true);
                pathField = f;
                break;
            }
        }
        Method getPathMethod = findUniquePathGetter(
                mdCls, Obfuscate.getMethodName("MessageDrawable", "getPath"));
        if (getPathMethod != null) {
            getPathMethod.setAccessible(true);
        }

        final Field fAlpha = alphaField;
        final Field fPath = pathField;
        final Method mGetPath = getPathMethod;
        final String EXTRA_ALPHA_GUARD = "mbp_alpha_guard";
        final String EXTRA_ORIG_BUBBLE_ALPHA = "mbp_orig_bubble_alpha";
        final String EXTRA_ORIG_PAINT_ALPHA = "mbp_orig_paint_alpha";

        drawMethod.setAccessible(true);
        try {
            HMethod.hookMethod(drawMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (PAINT_MODIFIERS.isEmpty() || Boolean.TRUE.equals(IN_BUBBLE_PAINT_DRAW.get())) {
                        return;
                    }
                    int opacity = resolveEffectiveBubbleOpacity(PAINT_MODIFIERS);
                    if (opacity >= 100) return;

                    boolean acquired = false;
                    Object target = param.thisObject;
                    if (target instanceof Drawable && fAlpha != null) {
                        try {
                            int origAlpha = fAlpha.getInt(target);
                            int scaled = computeScaledAlpha(origAlpha, opacity);
                            if (scaled != origAlpha) {
                                IN_BUBBLE_PAINT_DRAW.set(Boolean.TRUE);
                                acquired = true;
                                param.setObjectExtra(EXTRA_ALPHA_GUARD, Boolean.TRUE);
                                param.setObjectExtra(EXTRA_ORIG_BUBBLE_ALPHA, origAlpha);
                                ((Drawable) target).setAlpha(scaled);
                            }
                        } catch (Throwable ignored) {}
                    }
                    if (param.args != null && param.args.length > 1 && param.args[1] instanceof Paint) {
                        Paint paint = (Paint) param.args[1];
                        int origPaintAlpha = paint.getAlpha();
                        int scaledPaint = computeScaledAlpha(origPaintAlpha, opacity);
                        if (scaledPaint != origPaintAlpha) {
                            if (!acquired) {
                                IN_BUBBLE_PAINT_DRAW.set(Boolean.TRUE);
                                param.setObjectExtra(EXTRA_ALPHA_GUARD, Boolean.TRUE);
                            }
                            param.setObjectExtra(EXTRA_ORIG_PAINT_ALPHA, origPaintAlpha);
                            paint.setAlpha(scaledPaint);
                        }
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    // 1. Always restore alpha first
                    if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_ALPHA_GUARD))) {
                        try {
                            Object origBubble = param.getObjectExtra(EXTRA_ORIG_BUBBLE_ALPHA);
                            if (origBubble instanceof Integer && param.thisObject instanceof Drawable) {
                                ((Drawable) param.thisObject).setAlpha((Integer) origBubble);
                            }
                            Object origPaint = param.getObjectExtra(EXTRA_ORIG_PAINT_ALPHA);
                            if (origPaint instanceof Integer && param.args != null
                                    && param.args.length > 1 && param.args[1] instanceof Paint) {
                                ((Paint) param.args[1]).setAlpha((Integer) origPaint);
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            IN_BUBBLE_PAINT_DRAW.remove();
                        }
                    }

                    // 2. Dispatch exact bubble Path to decorators & shape listeners
                    BgDrawContext ctx = BG_CTX.get();
                    if (!ctx.active || ctx.cell == null || ctx.canvas == null) return;
                    if (param.args == null || param.args.length == 0 || param.args[0] != ctx.canvas) {
                        // Never paint into or capture Telegram's offscreen 9-patch Bitmap cache Canvas.
                        return;
                    }
                    boolean runDecor = ctx.needDecorate && !ctx.drewDecor;
                    boolean runShape = ctx.needShape;
                    if (!runDecor && !runShape) return;

                    try {
                        if (!(param.thisObject instanceof Drawable)) return;
                        View cell = ctx.cell;
                        Rect b = ((Drawable) param.thisObject).getBounds();
                        Context androidCtx = cell.getContext();
                        int cw = cell.getWidth();
                        int ch = cell.getHeight();
                        if (cw <= 0 || ch <= 0 || b.width() < dpf(androidCtx, 36f) || b.height() < dpf(androidCtx, 18f)) {
                            return;
                        }
                        int tol = Math.round(dpf(androidCtx, 8f));
                        if (b.left < -tol || b.top < -tol || b.right > cw + tol || b.bottom > ch + tol) {
                            return;
                        }

                        // Always invoke getPath() FIRST: solid-color bubbles use the 9-patch fast path
                        // without refreshing MessageDrawable's shared cached `path` field.
                        Path path = null;
                        if (mGetPath != null) {
                            path = (Path) mGetPath.invoke(param.thisObject);
                        }
                        if ((path == null || path.isEmpty()) && fPath != null) {
                            path = (Path) fPath.get(param.thisObject);
                        }

                        BubbleSurface surface = ctx.surface;
                        RectF pathBounds = surface.bounds;
                        int alignMode;
                        if (path != null && !path.isEmpty()) {
                            path.computeBounds(pathBounds, true);
                            alignMode = classifyBubblePathAlignment(
                                    pathBounds.left, pathBounds.top, pathBounds.right, pathBounds.bottom,
                                    b.left, b.top, b.right, b.bottom,
                                    dpf(androidCtx, 18f));
                        } else {
                            alignMode = PATH_MODE_FALLBACK_RECT;
                        }
                        if (alignMode == PATH_MODE_OFFSET) {
                            ctx.scratchPath.set(path);
                            ctx.scratchPath.offset(b.left - pathBounds.left, b.top - pathBounds.top);
                            ctx.scratchPath.computeBounds(pathBounds, true);
                            path = ctx.scratchPath;
                        } else if (alignMode == PATH_MODE_FALLBACK_RECT) {
                            float inset = Math.min(dpf(androidCtx, 2f), Math.min(b.width(), b.height()) * 0.1f);
                            pathBounds.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
                            float rw = pathBounds.width();
                            float rh = pathBounds.height();
                            float radius = Math.min(dpf(androidCtx, 16f), Math.min(rw, rh) * 0.45f);
                            ctx.scratchPath.reset();
                            ctx.scratchPath.addRoundRect(pathBounds, radius, radius, Path.Direction.CW);
                            path = ctx.scratchPath;
                        }
                        if (path == null || pathBounds.width() < dpf(androidCtx, 32f)
                                || pathBounds.height() < dpf(androidCtx, 16f)) {
                            return;
                        }
                        if (pathBounds.left < -tol || pathBounds.top < -tol
                                || pathBounds.right > cw + tol || pathBounds.bottom > ch + tol) {
                            return;
                        }

                        surface.cell = cell;
                        surface.messageObject = ctx.msgObj;
                        surface.canvas = ctx.canvas;
                        surface.path = path;
                        surface.lightTheme = isLightThemeSafe();

                        // Deterministic order: background decorators draw first, shape listeners second
                        if (runDecor) {
                            for (int i = 0, n = BG_DECORATORS.size(); i < n; i++) {
                                BubbleBackgroundDecorator d = BG_DECORATORS.get(i);
                                try {
                                    if (d.shouldDecorate(cell, ctx.msgObj)) {
                                        d.onBubbleBackgroundDrawn(surface);
                                    }
                                } catch (Throwable ignored) {}
                            }
                            ctx.drewDecor = true;
                        }
                        if (runShape) {
                            for (int i = 0, n = SHAPE_LISTENERS.size(); i < n; i++) {
                                try {
                                    SHAPE_LISTENERS.get(i).onBubbleShapeCaptured(surface);
                                } catch (Throwable ignored) {}
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            });
            mdHookSummary = mdCls.getName() + "#" + drawMethod.getName()
                    + "(" + (fAlpha != null ? fAlpha.getName() : "noAlpha") + ")";
        } catch (Throwable t) {
            Logger.e(t);
            mdHookSummary = null;
        }
        return mdHookSummary;
    }

    static final int PATH_MODE_DIRECT = 0;
    static final int PATH_MODE_OFFSET = 1;
    static final int PATH_MODE_FALLBACK_RECT = 2;

    static int classifyBubblePathAlignment(
            float pathLeft, float pathTop, float pathRight, float pathBottom,
            int drawLeft, int drawTop, int drawRight, int drawBottom,
            float tolPx) {
        if (Math.abs(pathLeft - drawLeft) <= tolPx
                && Math.abs(pathTop - drawTop) <= tolPx
                && Math.abs(pathRight - drawRight) <= tolPx
                && Math.abs(pathBottom - drawBottom) <= tolPx) {
            return PATH_MODE_DIRECT;
        }
        float pw = pathRight - pathLeft;
        float ph = pathBottom - pathTop;
        float dw = drawRight - drawLeft;
        float dh = drawBottom - drawTop;
        if (Math.abs(pw - dw) <= tolPx && Math.abs(ph - dh) <= tolPx) {
            return PATH_MODE_OFFSET;
        }
        return PATH_MODE_FALLBACK_RECT;
    }

    private static Method findUniquePathGetter(Class<?> mdCls, String mappedName) {
        if (mappedName != null && !mappedName.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(mdCls, mappedName);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == Path.class) {
                return m;
            }
        }
        if (!"getPath".equals(mappedName)) {
            Method m = ReflectHelper.findMethodExactIfExists(mdCls, "getPath");
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == Path.class) {
                return m;
            }
        }
        Method unique = null;
        int count = 0;
        for (Method m : mdCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 0
                    && m.getReturnType() == Path.class) {
                unique = m;
                count++;
            }
        }
        return count == 1 ? unique : null;
    }

    // -------------------------------------------------------------------------
    // Hook group 2: ChatMessageCell#drawBackground*
    // -------------------------------------------------------------------------

    private static synchronized boolean ensureBackgroundDrawHooks() {
        if (bgDrawHookInstalled) return true;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return false;
        MessageBubbleReflect.ensureGetMsgObjMethod(cellCls);

        Set<String> bgNames = MessageBubbleReflect.getBgDrawMethodNames();
        BaseMethodHook voidHook = createBackgroundDrawHook(false);
        BaseMethodHook boolHook = createBackgroundDrawHook(true);

        int hooked = 0;
        for (Class<?> c = cellCls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                int mod = m.getModifiers();
                if (Modifier.isStatic(mod) || Modifier.isAbstract(mod) || m.isSynthetic() || m.isBridge()) {
                    continue;
                }
                if (!bgNames.contains(m.getName())) continue;
                Class<?> ret = m.getReturnType();
                if (ret != void.class && ret != boolean.class) continue;
                if (MessageBubbleReflect.findCanvasArgIndex(m.getParameterTypes()) < 0) continue;
                try {
                    HMethod.hookMethod(m, ret == boolean.class ? boolHook : voidHook);
                    hooked++;
                } catch (Throwable ignored) {}
            }
        }
        bgDrawHookInstalled = hooked > 0;
        return bgDrawHookInstalled;
    }

    private static BaseMethodHook createBackgroundDrawHook(final boolean returnsBoolean) {
        final String EXTRA_BG_OWNED = "mbp_bg_owned";
        final String EXTRA_BG_INTERCEPTOR = "mbp_bg_interceptor";
        final String EXTRA_ORIG_CANVAS = "mbp_bg_orig_canvas";
        final String EXTRA_CANVAS_IDX = "mbp_bg_canvas_idx";
        final String EXTRA_INSIDE_ON_DRAW = "mbp_bg_inside_ondraw";

        return new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View)) return;
                int cIdx = MessageBubbleReflect.findCanvasArgIndex(param.args);
                if (cIdx < 0) return;

                View cell = (View) param.thisObject;
                boolean insideOnDraw = CELL_ON_DRAW_DEPTH.get()[0] > 0;

                // Step 1: Render interceptors run FIRST (may skip or redirect Canvas to bgNode)
                if (!RENDER_INTERCEPTORS.isEmpty()) {
                    Canvas[] holder = SCRATCH_CANVAS_HOLDER.get();
                    holder[0] = (Canvas) param.args[cIdx];
                    try {
                        for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                            CellRenderInterceptor ic = RENDER_INTERCEPTORS.get(i);
                            int action;
                            try {
                                action = ic.onBeforeBackgroundDraw(cell, holder, insideOnDraw, returnsBoolean);
                            } catch (Throwable ignored) {
                                continue;
                            }
                            if (action == BG_SKIP) {
                                if (!externalDrawHookInstalled) ensureExternalDrawHooks();
                                param.setResult(returnsBoolean ? Boolean.FALSE : null);
                                return;
                            }
                            if (action == BG_REDIRECTED) {
                                if (!externalDrawHookInstalled) ensureExternalDrawHooks();
                                param.setObjectExtra(EXTRA_BG_INTERCEPTOR, ic);
                                param.setObjectExtra(EXTRA_INSIDE_ON_DRAW, insideOnDraw);
                                if (holder[0] != null && holder[0] != param.args[cIdx]) {
                                    param.setObjectExtra(EXTRA_ORIG_CANVAS, param.args[cIdx]);
                                    param.setObjectExtra(EXTRA_CANVAS_IDX, cIdx);
                                    param.args[cIdx] = holder[0];
                                }
                                break;
                            }
                        }
                    } finally {
                        holder[0] = null;
                    }
                }

                // Step 2: Arm BubbleSurface against the FINAL Canvas (after any Blur redirect)
                BgDrawContext ctx = BG_CTX.get();
                if (ctx.active) return;
                if (BG_DECORATORS.isEmpty() && SHAPE_LISTENERS.isEmpty()) return;

                Object msgObj = null;
                boolean needDecor = false;
                if (!BG_DECORATORS.isEmpty()) {
                    msgObj = getCellMessageObject(cell);
                    for (int i = 0, n = BG_DECORATORS.size(); i < n; i++) {
                        try {
                            if (BG_DECORATORS.get(i).shouldDecorate(cell, msgObj)) {
                                needDecor = true;
                                break;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
                boolean needShape = false;
                if (!SHAPE_LISTENERS.isEmpty()) {
                    for (int i = 0, n = SHAPE_LISTENERS.size(); i < n; i++) {
                        try {
                            if (SHAPE_LISTENERS.get(i).wantsShapeCapture(cell)) {
                                needShape = true;
                                break;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
                if (!needDecor && !needShape) return;

                if (msgObj == null) {
                    msgObj = getCellMessageObject(cell);
                }
                ctx.active = true;
                ctx.cell = cell;
                ctx.msgObj = msgObj;
                ctx.canvas = (Canvas) param.args[cIdx];
                ctx.needDecorate = needDecor;
                ctx.needShape = needShape;
                ctx.drewDecor = false;
                param.setObjectExtra(EXTRA_BG_OWNED, Boolean.TRUE);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_BG_OWNED))) {
                    BG_CTX.get().reset();
                }
                CellRenderInterceptor ic = (CellRenderInterceptor) param.getObjectExtra(EXTRA_BG_INTERCEPTOR);
                if (ic != null) {
                    Object origCanvas = param.getObjectExtra(EXTRA_ORIG_CANVAS);
                    Object idxObj = param.getObjectExtra(EXTRA_CANVAS_IDX);
                    if (origCanvas != null && idxObj instanceof Integer) {
                        int idx = (Integer) idxObj;
                        if (param.args != null && idx >= 0 && idx < param.args.length) {
                            param.args[idx] = origCanvas;
                        }
                    }
                    boolean insideOnDraw = Boolean.TRUE.equals(param.getObjectExtra(EXTRA_INSIDE_ON_DRAW));
                    boolean returnedTrue = returnsBoolean && Boolean.TRUE.equals(param.getResult());
                    try {
                        ic.onAfterBackgroundDraw((View) param.thisObject, insideOnDraw, returnedTrue);
                    } catch (Throwable ignored) {}
                }
            }
        };
    }

    // -------------------------------------------------------------------------
    // Hook group 3: ChatMessageCell#onMeasure (with early beforeMethod short-circuit)
    // -------------------------------------------------------------------------

    private static synchronized void ensureMeasureHook() {
        if (measureHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;
        Method onMeasure = ReflectHelper.findMethodInHierarchy(cellCls, "onMeasure", int.class, int.class);
        if (onMeasure == null) return;

        final String EXTRA_FALLBACK_H = "mbp_measure_fallback_h";
        try {
            HMethod.hookMethod(onMeasure, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    View cell = (View) param.thisObject;
                    registerLiveCellOnce(cell);
                    if (RENDER_INTERCEPTORS.isEmpty() || param.args == null || param.args.length < 2) {
                        return;
                    }
                    int wSpec = (Integer) param.args[0];
                    int hSpec = (Integer) param.args[1];
                    for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                        int targetH;
                        try {
                            targetH = RENDER_INTERCEPTORS.get(i).onBeforeMeasure(cell, wSpec, hSpec);
                        } catch (Throwable ignored) {
                            continue;
                        }
                        if (targetH >= 0) {
                            if (!externalDrawHookInstalled) ensureExternalDrawHooks();
                            int w = View.MeasureSpec.getSize(wSpec);
                            if (w > 0 && MessageBubbleReflect.invokeSetMeasuredDimension(cell, w, targetH)) {
                                // Short-circuit Telegram's heavy ChatMessageCell#onMeasure completely
                                param.setResult(null);
                                return;
                            }
                            param.setObjectExtra(EXTRA_FALLBACK_H, targetH);
                            return;
                        }
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object fallback = param.getObjectExtra(EXTRA_FALLBACK_H);
                    if (fallback instanceof Integer && param.thisObject instanceof View) {
                        View cell = (View) param.thisObject;
                        MessageBubbleReflect.invokeSetMeasuredDimension(cell, cell.getMeasuredWidth(), (Integer) fallback);
                    }
                }
            });
            measureHookInstalled = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Hook group 4: ChatMessageCell#onDraw
    // -------------------------------------------------------------------------

    private static synchronized void ensureOnDrawHook() {
        if (onDrawHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;
        Method onDraw = ReflectHelper.findMethodInHierarchy(cellCls, "onDraw", Canvas.class);
        if (onDraw == null) return;

        final String EXTRA_ORIG_CANVAS = "mbp_ondraw_orig_canvas";

        try {
            HMethod.hookMethod(onDraw, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    View cell = (View) param.thisObject;
                    registerLiveCellOnce(cell);
                    Canvas origCanvas = (param.args != null && param.args.length > 0 && param.args[0] instanceof Canvas)
                            ? (Canvas) param.args[0] : null;

                    if (!RENDER_INTERCEPTORS.isEmpty()) {
                        Canvas[] holder = SCRATCH_CANVAS_HOLDER.get();
                        holder[0] = origCanvas;
                        try {
                            for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                                boolean skip;
                                try {
                                    skip = RENDER_INTERCEPTORS.get(i).onBeforeDraw(cell, holder);
                                } catch (Throwable ignored) {
                                    continue;
                                }
                                if (skip) {
                                    if (!externalDrawHookInstalled) ensureExternalDrawHooks();
                                    // Do NOT increment depth: ModernXposed skips afterMethod on early return
                                    param.setResult(null);
                                    return;
                                }
                                if (holder[0] != origCanvas && param.args != null && param.args.length > 0) {
                                    if (!externalDrawHookInstalled) ensureExternalDrawHooks();
                                    param.setObjectExtra(EXTRA_ORIG_CANVAS, origCanvas);
                                    param.args[0] = holder[0];
                                    break;
                                }
                            }
                        } finally {
                            holder[0] = null;
                        }
                    }

                    if (CELL_ON_DRAW_DEPTH.get()[0] == 0) {
                        LAST_ONDRAW_OUTBOUNDS_CELL.set(null);
                    }
                    CELL_ON_DRAW_DEPTH.get()[0]++;
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    int[] depth = CELL_ON_DRAW_DEPTH.get();
                    if (depth[0] > 0) depth[0]--;
                    View cell = (View) param.thisObject;

                    Canvas origCanvas = (Canvas) param.getObjectExtra(EXTRA_ORIG_CANVAS);
                    if (origCanvas != null && param.args != null && param.args.length > 0) {
                        param.args[0] = origCanvas;
                    }
                    Canvas activeCanvas = origCanvas != null
                            ? origCanvas
                            : ((param.args != null && param.args.length > 0 && param.args[0] instanceof Canvas)
                                ? (Canvas) param.args[0] : null);

                    for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                        try {
                            RENDER_INTERCEPTORS.get(i).onAfterDraw(cell, activeCanvas);
                        } catch (Throwable ignored) {}
                    }

                    // Fallback overlay dispatch when this client has no ChatMessageCell#drawOverlays
                    if (!clientHasDrawOverlays && activeCanvas != null && !OVERLAY_DECORATORS.isEmpty()) {
                        if (!isOverlaysSuppressed(cell)) {
                            for (int i = 0, n = OVERLAY_DECORATORS.size(); i < n; i++) {
                                try {
                                    OVERLAY_DECORATORS.get(i).onDrawOverlays(cell, activeCanvas);
                                } catch (Throwable ignored) {}
                            }
                        }
                    }

                    // Fallback side-button draw ONLY when this client has no ChatMessageCell#drawOutboundsContent
                    if (!clientHasOutboundsDraw && activeCanvas != null && BubbleSideButtonHost.hasRegisteredActions()) {
                        try {
                            BubbleSideButtonHost.onAfterCellDraw(cell, activeCanvas, false);
                        } catch (Throwable ignored) {}
                    }
                }
            });
            onDrawHookInstalled = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Hook group 4B: ChatMessageCell#hasOutboundsContent & drawOutboundsContent
    // -------------------------------------------------------------------------

    private static synchronized void ensureOutboundsHooks() {
        if (outboundsHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        Method drawOutbounds = MessageBubbleReflect.resolveDrawOutboundsMethod(cellCls);
        Method hasOutbounds = MessageBubbleReflect.resolveHasOutboundsMethod(cellCls);
        if (drawOutbounds == null || hasOutbounds == null) {
            outboundsHookInstalled = true;
            clientHasOutboundsDraw = false;
            return;
        }

        try {
            HMethod.hookMethod(hasOutbounds, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(param.getResult())) return;
                    if (!BubbleSideButtonHost.hasRegisteredActions()) return;
                    if (!(param.thisObject instanceof View)) return;
                    View cell = (View) param.thisObject;
                    if (cell == LAST_ONDRAW_OUTBOUNDS_CELL.get()) return;
                    if (cell.getAlpha() != 1f) return;
                    if (isOverlaysSuppressed(cell)) return;
                    if (getCellMessageObject(cell) == null) return;
                    param.setResult(Boolean.TRUE);
                }
            });

            HMethod.hookMethod(drawOutbounds, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!BubbleSideButtonHost.hasRegisteredActions()) return;
                    if (!(param.thisObject instanceof View)) return;
                    if (param.args == null || param.args.length != 1 || !(param.args[0] instanceof Canvas)) {
                        return;
                    }
                    View cell = (View) param.thisObject;
                    registerLiveCellOnce(cell);
                    if (CELL_ON_DRAW_DEPTH.get()[0] > 0) {
                        LAST_ONDRAW_OUTBOUNDS_CELL.set(cell);
                    }
                    try {
                        BubbleSideButtonHost.onAfterCellDraw(cell, (Canvas) param.args[0], true);
                    } catch (Throwable ignored) {}
                }
            });

            clientHasOutboundsDraw = true;
            outboundsHookInstalled = true;
        } catch (Throwable t) {
            Logger.e(t);
            clientHasOutboundsDraw = false;
            outboundsHookInstalled = true;
        }
    }

    // -------------------------------------------------------------------------
    // Hook group 5: ChatMessageCell#drawOverlays
    // -------------------------------------------------------------------------

    private static synchronized void ensureOverlaysHook() {
        if (overlaysHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        String drawOverlaysName = MessageBubbleReflect.getDrawOverlaysName();
        Method drawOverlaysMethod = drawOverlaysName != null
                ? ReflectHelper.findMethodExactIfExists(cellCls, drawOverlaysName, Canvas.class)
                : null;
        boolean hasExactVoid = drawOverlaysMethod != null && drawOverlaysMethod.getReturnType() == void.class;
        clientHasDrawOverlays = hasExactVoid;
        if (!hasExactVoid) {
            overlaysHookInstalled = true;
            return;
        }

        try {
            HMethod.hookMethod(drawOverlaysMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    if (isOverlaysSuppressed((View) param.thisObject)) {
                        param.setResult(null);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (OVERLAY_DECORATORS.isEmpty()) return;
                    if (!(param.thisObject instanceof View)) return;
                    if (param.args == null || param.args.length != 1 || !(param.args[0] instanceof Canvas)) {
                        return;
                    }
                    View cell = (View) param.thisObject;
                    if (isOverlaysSuppressed(cell)) return;
                    Canvas canvas = (Canvas) param.args[0];
                    for (int i = 0, n = OVERLAY_DECORATORS.size(); i < n; i++) {
                        try {
                            OVERLAY_DECORATORS.get(i).onDrawOverlays(cell, canvas);
                        } catch (Throwable ignored) {}
                    }
                }
            });
            overlaysHookInstalled = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static boolean isOverlaysSuppressed(View cell) {
        for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
            try {
                if (RENDER_INTERCEPTORS.get(i).shouldSuppressOverlays(cell)) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Hook group 6: External Canvas draws (non-bgDraw methods called by parent)
    // -------------------------------------------------------------------------

    private static synchronized void ensureExternalDrawHooks() {
        if (externalDrawHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        Set<String> bgNames = MessageBubbleReflect.getBgDrawMethodNames();
        String drawOverlaysName = MessageBubbleReflect.getDrawOverlaysName();

        BaseMethodHook voidHook = createExternalDrawHook(false);
        BaseMethodHook boolHook = createExternalDrawHook(true);

        for (Class<?> c = cellCls; c != null && c != View.class && c != android.view.ViewGroup.class && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                int mod = m.getModifiers();
                if (Modifier.isStatic(mod) || Modifier.isAbstract(mod) || !Modifier.isPublic(mod)
                        || m.isSynthetic() || m.isBridge() || m.getParameterCount() > 4) {
                    continue;
                }
                String name = m.getName();
                if ("onDraw".equals(name) || "draw".equals(name) || "dispatchDraw".equals(name)) {
                    continue;
                }
                if (bgNames.contains(name)) continue;
                if (drawOverlaysName != null && drawOverlaysName.equals(name)) continue;
                Class<?> ret = m.getReturnType();
                if (ret != void.class && ret != boolean.class) continue;
                if (MessageBubbleReflect.findCanvasArgIndex(m.getParameterTypes()) < 0) continue;
                try {
                    HMethod.hookMethod(m, ret == boolean.class ? boolHook : voidHook);
                } catch (Throwable ignored) {}
            }
        }
        externalDrawHookInstalled = true;
    }

    private static BaseMethodHook createExternalDrawHook(final boolean returnsBoolean) {
        return new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (CELL_ON_DRAW_DEPTH.get()[0] > 0 || RENDER_INTERCEPTORS.isEmpty()) return;
                if (!(param.thisObject instanceof View)) return;
                View cell = (View) param.thisObject;
                for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                    try {
                        if (RENDER_INTERCEPTORS.get(i).shouldSuppressExternalDraw(cell)) {
                            param.setResult(returnsBoolean ? Boolean.FALSE : null);
                            return;
                        }
                    } catch (Throwable ignored) {}
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (CELL_ON_DRAW_DEPTH.get()[0] > 0 || RENDER_INTERCEPTORS.isEmpty()) return;
                if (!(param.thisObject instanceof View)) return;
                View cell = (View) param.thisObject;
                for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                    try {
                        RENDER_INTERCEPTORS.get(i).onAfterExternalDraw(cell);
                    } catch (Throwable ignored) {}
                }
            }
        };
    }

    // -------------------------------------------------------------------------
    // Hook group 7: Background bounds & floating avatar suppression
    // -------------------------------------------------------------------------

    private static synchronized void ensureBackgroundBoundsHooks() {
        if (boundsHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        hookBoundMethod(cellCls, "getBackgroundDrawableTop", BOUND_TOP, true);
        hookBoundMethod(cellCls, "getBackgroundDrawableBottom", BOUND_BOTTOM, true);
        hookBoundMethod(cellCls, "getBackgroundHeight", BOUND_HEIGHT, true);
        hookBoundMethod(cellCls, "getLayoutHeight", BOUND_LAYOUT_HEIGHT, false);

        Method getAvatar = MessageBubbleReflect.ensureGetAvatarImageMethod(cellCls);
        if (getAvatar != null) {
            try {
                HMethod.hookMethod(getAvatar, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (CELL_ON_DRAW_DEPTH.get()[0] > 0 || RENDER_INTERCEPTORS.isEmpty()) return;
                        if (!(param.thisObject instanceof View)) return;
                        View cell = (View) param.thisObject;
                        for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                            try {
                                if (RENDER_INTERCEPTORS.get(i).shouldSuppressAvatarImage(cell)) {
                                    param.setResult(null);
                                    return;
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                });
            } catch (Throwable ignored) {}
        }
        boundsHookInstalled = true;
    }

    private static void hookBoundMethod(Class<?> cellCls, String name, final int kind, final boolean externalOnly) {
        Method m = ReflectHelper.findMethodExactIfExists(cellCls, name);
        if (m == null || m.getReturnType() != int.class) return;
        try {
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (externalOnly && CELL_ON_DRAW_DEPTH.get()[0] > 0) return;
                    if (RENDER_INTERCEPTORS.isEmpty() || !(param.thisObject instanceof View)) return;
                    View cell = (View) param.thisObject;
                    for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                        try {
                            int v = RENDER_INTERCEPTORS.get(i).overrideBackgroundBound(cell, kind);
                            if (v != BOUND_PASSTHROUGH) {
                                param.setResult(v);
                                return;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // Hook group 8: ChatMessageCell#onTouchEvent
    // -------------------------------------------------------------------------

    private static synchronized void ensureTouchHook() {
        if (touchHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;
        Method onTouch = ReflectHelper.findMethodInHierarchy(cellCls, "onTouchEvent", MotionEvent.class);
        if (onTouch == null) return;

        try {
            HMethod.hookMethod(onTouch, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    boolean hasSideBtns = BubbleSideButtonHost.hasRegisteredActions();
                    if ((RENDER_INTERCEPTORS.isEmpty() && !hasSideBtns) || !(param.thisObject instanceof View)) {
                        return;
                    }
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof MotionEvent)) {
                        return;
                    }
                    View cell = (View) param.thisObject;
                    MotionEvent ev = (MotionEvent) param.args[0];
                    for (int i = 0, n = RENDER_INTERCEPTORS.size(); i < n; i++) {
                        try {
                            Boolean handled = RENDER_INTERCEPTORS.get(i).onTouchEvent(cell, ev);
                            if (handled != null) {
                                param.setResult(handled);
                                return;
                            }
                        } catch (Throwable ignored) {}
                    }
                    if (hasSideBtns) {
                        try {
                            Boolean handled = BubbleSideButtonHost.onTouchEvent(cell, ev);
                            if (handled != null) {
                                param.setResult(handled);
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            });
            touchHookInstalled = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    // -------------------------------------------------------------------------
    // Hook group 9: ChatMessageCell#setMessageObject (bind & recycle observer)
    // -------------------------------------------------------------------------

    private static synchronized void ensureSetMessageObjectHook() {
        if (bindHookInstalled) return;
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (cellCls == null || msgObjCls == null) return;

        List<Method> publicMatches = new ArrayList<>();
        List<Method> anyMatches = new ArrayList<>();
        for (Method m : cellCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] pts = m.getParameterTypes();
            if ((pts.length == 5 || pts.length == 6)
                    && pts[0] == msgObjCls
                    && pts[2] == boolean.class
                    && pts[3] == boolean.class
                    && pts[4] == boolean.class
                    && (pts.length == 5 || pts[5] == boolean.class)) {
                m.setAccessible(true);
                anyMatches.add(m);
                if (Modifier.isPublic(m.getModifiers())) {
                    publicMatches.add(m);
                }
            }
        }
        List<Method> targets = !publicMatches.isEmpty() ? publicMatches : anyMatches;
        if (targets.isEmpty()) return;

        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View)) return;
                View cell = (View) param.thisObject;
                registerLiveCellOnce(cell);
                if (BIND_OBSERVERS.isEmpty() || param.args == null || param.args.length == 0) return;
                Object msgObj = param.args[0];
                for (int i = 0, n = BIND_OBSERVERS.size(); i < n; i++) {
                    try {
                        BIND_OBSERVERS.get(i).onMessageBound(cell, msgObj);
                    } catch (Throwable ignored) {}
                }
            }
        };
        for (Method m : targets) {
            try {
                HMethod.hookMethod(m, hook);
            } catch (Throwable ignored) {}
        }
        bindHookInstalled = true;
    }
}
