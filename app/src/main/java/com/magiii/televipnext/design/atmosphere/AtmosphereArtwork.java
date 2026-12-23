package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import androidx.annotation.RequiresApi;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Thin facade delegating pack icon drawing, perched title accessories, top-edge
 * {@link HeaderDecorView}, and {@link TitleHatOverlayView} to each pack's modular
 * {@link com.magiii.televipnext.design.atmosphere.core.AtmosphereRenderer}.
 */
public final class AtmosphereArtwork {

    private static final int MAX_PACK_ICON_CACHE = 48;
    private static final Map<String, Bitmap> PACK_ICON_CACHE =
            new LinkedHashMap<String, Bitmap>(MAX_PACK_ICON_CACHE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_PACK_ICON_CACHE;
                }
            };

    private AtmosphereArtwork() {}

    private static Bitmap getOrRenderPackIconBitmap(AtmospherePack pack, int sizePx) {
        String key = pack.id + "|" + sizePx;
        synchronized (PACK_ICON_CACHE) {
            Bitmap cached = PACK_ICON_CACHE.get(key);
            if (cached != null && !cached.isRecycled()) {
                return cached;
            }
        }
        Bitmap bmp = null;
        try {
            bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            float s = sizePx / 24f;
            c.scale(s, s);
            AtmosphereDrawContext localCtx = new AtmosphereDrawContext();
            localCtx.resetForEmblem();
            pack.renderer.drawPackIcon(c, localCtx);
            synchronized (PACK_ICON_CACHE) {
                Bitmap existing = PACK_ICON_CACHE.get(key);
                if (existing != null && !existing.isRecycled()) {
                    bmp.recycle();
                    return existing;
                }
                PACK_ICON_CACHE.put(key, bmp);
            }
            return bmp;
        } catch (Throwable ignored) {
            if (bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
            return null;
        }
    }

    /**
     * Draws the active pack's perched hat/accessory in 24x24 virtual coordinates centered at
     * {@code (cx, brimY)} with uniform {@code scale}.
     */
    public static void drawEmblemAccessory(
            Canvas canvas,
            AtmospherePack pack,
            float cx,
            float brimY,
            float scale) {
        if (canvas == null || pack == null || !pack.hasTitleAccessory()) return;
        AtmosphereDrawContext ctx = AtmosphereDrawContext.threadLocal();
        ctx.resetForEmblem();
        canvas.save();
        canvas.translate(cx, brimY);
        canvas.scale(scale, scale);
        pack.renderer.drawTitleAccessory(canvas, ctx);
        canvas.restore();
    }

    /** Creates a crisp full-bleed 24x24 vector icon representing any {@link AtmospherePack}. */
    public static Drawable createPackIconDrawable(final AtmospherePack pack, final int fallbackTint) {
        return new Drawable() {
            private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            private final Rect dstRect = new Rect();
            private int alpha = 255;

            {
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                stroke.setStrokeJoin(Paint.Join.ROUND);
            }

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                if (b.isEmpty() || alpha <= 0) return;
                if (pack != null && !pack.isNone()) {
                    int sizePx = Math.max(16, Math.min(192, Math.min(b.width(), b.height())));
                    Bitmap cached = getOrRenderPackIconBitmap(pack, sizePx);
                    if (cached != null && !cached.isRecycled()) {
                        int side = Math.min(b.width(), b.height());
                        int left = b.left + (b.width() - side) / 2;
                        int top = b.top + (b.height() - side) / 2;
                        dstRect.set(left, top, left + side, top + side);
                        bmpPaint.setAlpha(alpha);
                        canvas.drawBitmap(cached, null, dstRect, bmpPaint);
                        return;
                    }
                }
                float s = Math.min(b.width(), b.height()) / 24f;
                int layer = (alpha < 255)
                        ? canvas.saveLayerAlpha(b.left, b.top, b.right, b.bottom, alpha)
                        : -1;
                canvas.save();
                canvas.translate(b.left + (b.width() - 24f * s) * 0.5f, b.top + (b.height() - 24f * s) * 0.5f);
                canvas.scale(s, s);
                if (pack == null || pack.isNone()) {
                    stroke.setColor(fallbackTint | 0xFF000000);
                    stroke.setStrokeWidth(1.8f);
                    canvas.drawCircle(12f, 12f, 7.5f, stroke);
                    canvas.drawLine(6.8f, 17.2f, 17.2f, 6.8f, stroke);
                } else {
                    pack.renderer.drawPackIcon(canvas, AtmosphereDrawContext.threadLocal());
                }
                canvas.restore();
                if (layer >= 0) {
                    canvas.restoreToCount(layer);
                }
            }

            @Override
            public void setAlpha(int alpha) {
                this.alpha = Math.max(0, Math.min(255, alpha));
                invalidateSelf();
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
                stroke.setColorFilter(cf);
                bmpPaint.setColorFilter(cf);
                invalidateSelf();
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    /**
     * Full-bleed touch-passthrough world backdrop host rendered behind UI cards and chat messages.
     * Drives each pack's scenic {@link AmbientScene} (sky gradient, horizon sun/moon, scrolling
     * synthwave grid, skylines, sweeping corner branches, stained-glass rose windows, etc.).
     */
    public static final class AtmosphereBackdropView extends View {
        private static Object sharedStaticRenderNode;
        private static int sharedCacheW = -1;
        private static int sharedCacheH = -1;
        private static boolean sharedCacheLight = false;
        private static String sharedCachePackId = "";

        private final float density;
        private final AtmosphereDrawContext drawCtx = new AtmosphereDrawContext();

        private AtmospherePack pack = AtmospherePacks.NONE;
        private AmbientScene backdropScene = AmbientScene.NONE;
        private Bitmap staticCache;
        private Object staticRenderNode;
        private final Paint staticCachePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private float sceneAlpha = 1.0f;
        private int cacheW = -1;
        private int cacheH = -1;
        private boolean cacheLight = false;
        private String cachePackId = "";
        private boolean light = false;
        private boolean dynamicOnly = false;
        private boolean fillParentBounds = false;
        private boolean initialized = false;
        private boolean attached = false;
        private boolean windowVisible = true;
        private long lastFrameMs = 0L;
        private long startUptimeMs = -1L;

        public AtmosphereBackdropView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public void setFillParentBounds(boolean fill) {
            if (this.fillParentBounds == fill) return;
            this.fillParentBounds = fill;
            if (fill && getParent() instanceof View) {
                View p = (View) getParent();
                if (getLeft() != 0 || getTop() != 0 || getRight() != p.getWidth() || getBottom() != p.getHeight()) {
                    requestLayout();
                }
            }
        }

        public void setDynamicOnly(boolean dynamicOnly) {
            if (this.dynamicOnly == dynamicOnly) return;
            this.dynamicOnly = dynamicOnly;
            if (dynamicOnly) {
                recycleStaticCache();
            }
            boolean enabled = pack != null && pack.hasBackdrop();
            boolean visible = enabled && (!dynamicOnly || (backdropScene != AmbientScene.NONE && backdropScene.isAnimated()));
            setVisibility(visible ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        public void layout(int l, int t, int r, int b) {
            if (fillParentBounds && getParent() instanceof View) {
                View p = (View) getParent();
                int pw = p.getWidth();
                int ph = p.getHeight();
                if (pw > 0 && ph > 0) {
                    super.layout(0, 0, pw, ph);
                    return;
                }
            }
            super.layout(l, t, r, b);
        }

        public void setSceneAlpha(float alpha) {
            float clamped = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
            if (Math.abs(this.sceneAlpha - clamped) < 0.004f) return;
            this.sceneAlpha = clamped;
            this.staticCachePaint.setAlpha(Math.round(255f * clamped));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && staticRenderNode != null) {
                if (staticRenderNode == sharedStaticRenderNode && clamped < 0.996f) {
                    staticRenderNode = null;
                    cacheW = -1;
                    cacheH = -1;
                    cachePackId = "";
                } else {
                    updateRenderNodeAlpha(staticRenderNode, clamped);
                }
            }
            invalidate();
        }

        @RequiresApi(api = Build.VERSION_CODES.Q)
        private static void updateRenderNodeAlpha(Object rn, float alpha) {
            ((RenderNode) rn).setAlpha(alpha);
        }

        @RequiresApi(api = Build.VERSION_CODES.Q)
        private static void discardRenderNode(Object rn) {
            ((RenderNode) rn).discardDisplayList();
        }

        @RequiresApi(api = Build.VERSION_CODES.Q)
        private boolean ensureStaticRenderNode(int w, int h) {
            if (w <= 0 || h <= 0) return false;
            if (staticRenderNode != null
                    && cacheW == w && cacheH == h && cacheLight == light && pack.id.equals(cachePackId)
                    && ((RenderNode) staticRenderNode).hasDisplayList()) {
                return true;
            }
            boolean useShared = sceneAlpha >= 0.996f;
            if (useShared
                    && sharedStaticRenderNode != null
                    && sharedCacheW == w && sharedCacheH == h && sharedCacheLight == light
                    && pack.id.equals(sharedCachePackId)
                    && ((RenderNode) sharedStaticRenderNode).hasDisplayList()) {
                staticRenderNode = sharedStaticRenderNode;
                cacheW = w;
                cacheH = h;
                cacheLight = light;
                cachePackId = pack.id;
                return true;
            }
            recycleStaticCache();
            RenderNode rn = null;
            try {
                rn = new RenderNode("AtmosphereBackdropStatic");
                rn.setPosition(0, 0, w, h);
                rn.setUseCompositingLayer(true, null);
                rn.setAlpha(sceneAlpha);
                RecordingCanvas rc = rn.beginRecording(w, h);
                try {
                    drawCtx.resetDefaults(1.0f);
                    backdropScene.drawStatic(rc, w, h, density, light, drawCtx);
                } finally {
                    rn.endRecording();
                }
                if (useShared) {
                    clearSharedStaticRenderNode();
                    sharedStaticRenderNode = rn;
                    sharedCacheW = w;
                    sharedCacheH = h;
                    sharedCacheLight = light;
                    sharedCachePackId = pack.id;
                }
                staticRenderNode = rn;
                cacheW = w;
                cacheH = h;
                cacheLight = light;
                cachePackId = pack.id;
                return true;
            } catch (Throwable ignored) {
                if (rn != null) {
                    try {
                        rn.discardDisplayList();
                    } catch (Throwable ignoredDiscard) {
                    }
                }
                staticRenderNode = null;
                cacheW = -1;
                cacheH = -1;
                cachePackId = "";
                return false;
            }
        }

        @RequiresApi(api = Build.VERSION_CODES.Q)
        private static void drawStaticRenderNode(Canvas canvas, Object rn) {
            canvas.drawRenderNode((RenderNode) rn);
        }

        private static void clearSharedStaticRenderNode() {
            Object old = sharedStaticRenderNode;
            sharedStaticRenderNode = null;
            sharedCacheW = -1;
            sharedCacheH = -1;
            sharedCachePackId = "";
            if (old != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                discardRenderNode(old);
            }
        }

        private void recycleStaticCache() {
            Object rn = staticRenderNode;
            staticRenderNode = null;
            if (rn != null && rn != sharedStaticRenderNode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                discardRenderNode(rn);
            }
            Bitmap bmp = staticCache;
            staticCache = null;
            cacheW = -1;
            cacheH = -1;
            cachePackId = "";
            if (bmp != null && !bmp.isRecycled()) {
                bmp.recycle();
            }
            if (backdropScene != null) {
                backdropScene.release();
            }
        }

        private void ensureStaticCache(int w, int h) {
            if (w <= 0 || h <= 0) return;
            if (staticCache != null && !staticCache.isRecycled()
                    && cacheW == w && cacheH == h && cacheLight == light && pack.id.equals(cachePackId)) {
                return;
            }
            recycleStaticCache();
            try {
                Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                drawCtx.resetDefaults(1.0f);
                backdropScene.drawStatic(c, w, h, density, light, drawCtx);
                bmp.setHasAlpha(false);
                staticCache = bmp;
                cacheW = w;
                cacheH = h;
                cacheLight = light;
                cachePackId = pack.id;
            } catch (Throwable ignored) {
                staticCache = null;
                cacheW = -1;
                cacheH = -1;
                cachePackId = "";
            }
        }

        public void configure(AtmospherePack pack, boolean light) {
            AtmospherePack nextPack = pack != null ? pack : AtmospherePacks.NONE;
            boolean enabled = nextPack.hasBackdrop();
            boolean packChanged = !nextPack.id.equals(this.pack.id);
            boolean sameConfig = !packChanged && this.light == light;

            this.pack = nextPack;
            this.light = light;
            if (sameConfig && (initialized || !enabled)) {
                boolean visible = enabled && (!dynamicOnly || this.backdropScene.isAnimated());
                setVisibility(visible ? VISIBLE : GONE);
                return;
            }
            recycleStaticCache();
            if (!enabled) {
                clearSharedStaticRenderNode();
            }
            if (packChanged || !enabled) {
                this.backdropScene.release();
                this.backdropScene = enabled ? nextPack.renderer.createBackdropScene(nextPack) : AmbientScene.NONE;
            }
            this.initialized = false;
            this.lastFrameMs = 0L;
            if (enabled && getWidth() > 0 && getHeight() > 0) {
                initScene(getWidth(), getHeight());
            }
            boolean visible = enabled && (!dynamicOnly || this.backdropScene.isAnimated());
            setVisibility(visible ? VISIBLE : GONE);
            invalidate();
        }

        private void initScene(int w, int h) {
            if (!pack.hasBackdrop() || w <= 0 || h <= 0) {
                backdropScene = AmbientScene.NONE;
                initialized = true;
                return;
            }
            if (backdropScene == AmbientScene.NONE) {
                backdropScene = pack.renderer.createBackdropScene(pack);
            }
            backdropScene.init(w, h, density, 1.0f, light, 0x42445250L ^ pack.id.hashCode());
            initialized = true;
        }

        @Override
        public void setVisibility(int visibility) {
            super.setVisibility(visibility);
            if (visibility != VISIBLE && (pack == null || !pack.hasBackdrop())) {
                recycleStaticCache();
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0 || !pack.hasBackdrop()) return;
            if (w != oldw || h != oldh) {
                recycleStaticCache();
            }
            if (!initialized || oldw <= 0 || oldh <= 0) {
                initScene(w, h);
            } else {
                backdropScene.onResize(w, h, oldw, oldh);
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            attached = true;
            lastFrameMs = 0L;
            if (startUptimeMs < 0L) {
                startUptimeMs = SystemClock.uptimeMillis();
            }
            if (pack.hasBackdrop() && getVisibility() == VISIBLE && backdropScene.isAnimated()) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            attached = false;
            recycleStaticCache();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            windowVisible = (visibility == VISIBLE);
            lastFrameMs = 0L;
            if (windowVisible && attached && getVisibility() == VISIBLE
                    && pack.hasBackdrop() && backdropScene.isAnimated()) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility == VISIBLE && attached && windowVisible && isShown()
                    && pack.hasBackdrop() && backdropScene.isAnimated()) {
                lastFrameMs = 0L;
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.hasBackdrop() || sceneAlpha <= 0.004f) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (!initialized) {
                initScene(w, h);
            }
            if (backdropScene == AmbientScene.NONE) return;

            boolean sceneAnimated = backdropScene.isAnimated();
            if (dynamicOnly && !sceneAnimated) return;
            boolean animate = sceneAnimated && attached && windowVisible
                    && !AtmosphereEngine.isReducedMotion(getContext());
            long now = SystemClock.uptimeMillis();
            if (startUptimeMs < 0L || now < startUptimeMs) {
                startUptimeMs = now;
            }
            float dt = 0f;
            if (animate) {
                if (lastFrameMs > 0L) {
                    dt = Math.min(0.05f, Math.max(0f, (now - lastFrameMs) / 1000f));
                }
                lastFrameMs = now;
            }
            float tSec = animate ? ((now - startUptimeMs) * 0.001f) : 0.8f;
            if (animate && dt > 0f) {
                backdropScene.step(dt, tSec, w, h, density);
            }

            if (dynamicOnly) {
                drawCtx.resetDefaults(sceneAlpha);
                backdropScene.drawDynamic(canvas, w, h, density, tSec, light, drawCtx);
            } else if (backdropScene.supportsStaticCache()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        && canvas.isHardwareAccelerated()
                        && ensureStaticRenderNode(w, h)) {
                    drawStaticRenderNode(canvas, staticRenderNode);
                    if (sceneAnimated) {
                        drawCtx.resetDefaults(sceneAlpha);
                        backdropScene.drawDynamic(canvas, w, h, density, tSec, light, drawCtx);
                    }
                } else {
                    ensureStaticCache(w, h);
                    if (staticCache != null && !staticCache.isRecycled()) {
                        staticCachePaint.setAlpha(Math.round(255f * sceneAlpha));
                        canvas.drawBitmap(staticCache, 0f, 0f, staticCachePaint);
                        if (sceneAnimated) {
                            drawCtx.resetDefaults(sceneAlpha);
                            backdropScene.drawDynamic(canvas, w, h, density, tSec, light, drawCtx);
                        }
                    } else {
                        drawCtx.resetDefaults(sceneAlpha);
                        backdropScene.draw(canvas, w, h, density, tSec, light, drawCtx);
                    }
                }
            } else {
                drawCtx.resetDefaults(sceneAlpha);
                backdropScene.draw(canvas, w, h, density, tSec, light, drawCtx);
            }

            if (animate && isShown()) {
                postInvalidateOnAnimation();
            }
        }
    }

    /** Touch-passthrough top-edge header decoration host delegating to the active pack renderer. */
    public static final class HeaderDecorView extends View {
        private final float density;
        private final AtmosphereDrawContext drawCtx = new AtmosphereDrawContext();

        private AtmospherePack pack = AtmospherePacks.NONE;
        private boolean light = false;
        private float sceneAlpha = 1.0f;
        private boolean attached = false;
        private boolean windowVisible = true;
        private long startUptimeMs = -1L;

        public HeaderDecorView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public void setSceneAlpha(float alpha) {
            float clamped = alpha < 0f ? 0f : (alpha > 1f ? 1f : alpha);
            if (Math.abs(this.sceneAlpha - clamped) < 0.004f) return;
            this.sceneAlpha = clamped;
            invalidate();
        }

        public void configure(AtmospherePack pack, boolean light) {
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            this.light = light;
            setVisibility(this.pack.hasHeaderDecor() ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            attached = true;
            if (startUptimeMs < 0L) {
                startUptimeMs = SystemClock.uptimeMillis();
            }
            if (pack.hasHeaderDecor() && getVisibility() == VISIBLE) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            attached = false;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            windowVisible = (visibility == VISIBLE);
            if (windowVisible && attached && getVisibility() == VISIBLE && pack.hasHeaderDecor()) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility == VISIBLE && attached && windowVisible && isShown() && pack.hasHeaderDecor()) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.hasHeaderDecor() || sceneAlpha <= 0.004f) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            boolean animate = attached && windowVisible && !AtmosphereEngine.isReducedMotion(getContext());
            long now = SystemClock.uptimeMillis();
            if (startUptimeMs < 0L || now < startUptimeMs) {
                startUptimeMs = now;
            }
            float tSec = animate ? ((now - startUptimeMs) * 0.001f) : 0.5f;

            drawCtx.resetDefaults(sceneAlpha);
            pack.renderer.drawHeaderDecor(canvas, w, h, density, tSec, light, drawCtx);

            if (animate && isShown()) {
                postInvalidateOnAnimation();
            }
        }
    }

    /** Non-interactive overlay perching the active pack's title accessory onto Telegram's chat-list title. */
    public static final class TitleHatOverlayView extends View {
        private final float density;
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] myLoc = new int[2];
        private final int[] anchorLoc = new int[2];

        private AtmospherePack pack = AtmospherePacks.NONE;
        private Supplier<View> anchorResolver;
        private BooleanSupplier overlayActiveCheck;
        private WeakReference<View> cachedAnchorRef;
        private boolean lightTheme = true;

        private int lastLeft = Integer.MIN_VALUE;
        private int lastTop = Integer.MIN_VALUE;
        private int lastW = -1;
        private int lastH = -1;
        private float lastAlpha = -1f;
        private boolean lastOverlayActive = false;
        private boolean preDrawRegistered = false;

        private final ViewTreeObserver.OnPreDrawListener preDrawTracker = () -> {
            if (getVisibility() != VISIBLE || pack == null || !pack.hasTitleAccessory()) return true;
            boolean overlayActive = overlayActiveCheck != null && overlayActiveCheck.getAsBoolean();
            if (overlayActive) {
                if (!lastOverlayActive) {
                    lastOverlayActive = true;
                    cachedAnchorRef = null;
                    if (lastW != 0) {
                        lastW = 0;
                        invalidate();
                    }
                }
                return true;
            }
            lastOverlayActive = false;
            View prevAnchor = cachedAnchorRef != null ? cachedAnchorRef.get() : null;
            View anchor = prevAnchor;
            float effAlpha = 0f;
            boolean anchorValid = anchor != null && anchor.isAttachedToWindow()
                    && anchor.getVisibility() == VISIBLE
                    && anchor.getWidth() > 0 && anchor.getHeight() > 0;
            if (anchorValid) {
                effAlpha = computeEffectiveAlpha(anchor);
                anchorValid = effAlpha > 0.2f;
            }
            if (!anchorValid) {
                anchor = resolveLiveAnchor();
                if (anchor != prevAnchor) {
                    cachedAnchorRef = anchor != null ? new WeakReference<>(anchor) : null;
                }
                effAlpha = (anchor != null && anchor.getVisibility() == VISIBLE
                        && anchor.getWidth() > 0 && anchor.getHeight() > 0)
                        ? computeEffectiveAlpha(anchor) : 0f;
            }
            if (anchor == null || anchor.getVisibility() != VISIBLE || anchor.getWidth() <= 0 || anchor.getHeight() <= 0) {
                if (lastW != 0) {
                    lastW = 0;
                    invalidate();
                }
                return true;
            }
            anchor.getLocationInWindow(anchorLoc);
            if (anchorLoc[0] != lastLeft || anchorLoc[1] != lastTop
                    || anchor.getWidth() != lastW || anchor.getHeight() != lastH
                    || Math.abs(effAlpha - lastAlpha) > 0.04f) {
                lastLeft = anchorLoc[0];
                lastTop = anchorLoc[1];
                lastW = anchor.getWidth();
                lastH = anchor.getHeight();
                lastAlpha = effAlpha;
                invalidate();
            }
            return true;
        };

        public TitleHatOverlayView(Context context) {
            super(context);
            this.density = context.getResources().getDisplayMetrics().density;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            shadowPaint.setStyle(Paint.Style.FILL);
        }

        public void configureWithResolver(
                AtmospherePack pack, Supplier<View> resolver, BooleanSupplier overlayActiveCheck, boolean lightTheme) {
            this.anchorResolver = resolver;
            this.overlayActiveCheck = overlayActiveCheck;
            this.cachedAnchorRef = null;
            applyCommonConfig(pack, lightTheme);
        }

        private void applyCommonConfig(AtmospherePack pack, boolean lightTheme) {
            AtmospherePack nextPack = pack != null ? pack : AtmospherePacks.NONE;
            int desiredVis = nextPack.hasTitleAccessory() ? VISIBLE : GONE;
            if (nextPack.id.equals(this.pack.id) && this.lightTheme == lightTheme && getVisibility() == desiredVis) {
                return;
            }
            this.pack = nextPack;
            this.lightTheme = lightTheme;
            this.lastLeft = Integer.MIN_VALUE;
            this.lastOverlayActive = false;
            this.cachedAnchorRef = null;
            if (getVisibility() != desiredVis) {
                setVisibility(desiredVis);
            }
            invalidate();
        }

        @Override
        public void setVisibility(int visibility) {
            super.setVisibility(visibility);
            if (visibility != VISIBLE) {
                cachedAnchorRef = null;
            }
            syncPreDrawRegistration();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            syncPreDrawRegistration();
        }

        @Override
        protected void onDetachedFromWindow() {
            unregisterPreDraw();
            cachedAnchorRef = null;
            super.onDetachedFromWindow();
        }

        private void syncPreDrawRegistration() {
            boolean want = isAttachedToWindow()
                    && getVisibility() == VISIBLE
                    && pack != null
                    && pack.hasTitleAccessory();
            if (want && !preDrawRegistered) {
                ViewTreeObserver vto = getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.addOnPreDrawListener(preDrawTracker);
                    preDrawRegistered = true;
                }
            } else if (!want && preDrawRegistered) {
                unregisterPreDraw();
            }
        }

        private void unregisterPreDraw() {
            if (preDrawRegistered) {
                ViewTreeObserver vto = getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(preDrawTracker);
                }
                preDrawRegistered = false;
            }
        }

        private View resolveLiveAnchor() {
            if (anchorResolver != null) {
                try {
                    return anchorResolver.get();
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private float computeEffectiveAlpha(View anchor) {
            float a = anchor.getAlpha();
            ViewParent p = anchor.getParent();
            int steps = 0;
            while (p instanceof View && p != getParent() && steps < 6) {
                View pv = (View) p;
                if (pv.getVisibility() != VISIBLE) return 0f;
                a *= pv.getAlpha();
                p = pv.getParent();
                steps++;
            }
            return a;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.hasTitleAccessory()) return;
            if (overlayActiveCheck != null && overlayActiveCheck.getAsBoolean()) return;
            View anchor = cachedAnchorRef != null ? cachedAnchorRef.get() : null;
            if (anchor == null || !anchor.isAttachedToWindow()) {
                anchor = resolveLiveAnchor();
                cachedAnchorRef = anchor != null ? new WeakReference<>(anchor) : null;
            }
            if (anchor == null || anchor.getVisibility() != VISIBLE
                    || anchor.getWidth() <= 0 || anchor.getHeight() <= 0) {
                return;
            }
            float effAlpha = computeEffectiveAlpha(anchor);
            if (effAlpha < 0.15f) return;

            getLocationInWindow(myLoc);
            anchor.getLocationInWindow(anchorLoc);

            float relLeft = anchorLoc[0] - myLoc[0];
            float relTop = anchorLoc[1] - myLoc[1];
            if (relLeft < -32f * density || relLeft > getWidth()) return;

            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float padStart = rtl ? anchor.getPaddingRight() : anchor.getPaddingLeft();
            float titleMidY = relTop + anchor.getHeight() * 0.5f;

            float hatCx = rtl
                    ? (relLeft + anchor.getWidth() - padStart - 7.5f * density)
                    : (relLeft + padStart + 7.5f * density);
            float brimY = titleMidY - 10.6f * density;
            float scale = 1.10f * density;

            int savedLayer = -1;
            if (effAlpha < 0.98f) {
                savedLayer = canvas.saveLayerAlpha(
                        hatCx - 16f * density, brimY - 16f * density,
                        hatCx + 16f * density, brimY + 12f * density,
                        Math.round(effAlpha * 255f));
            }

            shadowPaint.setColor(lightTheme ? 0x16000000 : 0x24FFFFFF);
            canvas.drawCircle(hatCx, brimY - 1.5f * density, 7.2f * density, shadowPaint);
            drawEmblemAccessory(canvas, pack, hatCx, brimY, scale);

            if (savedLayer >= 0) {
                canvas.restoreToCount(savedLayer);
            }
        }
    }
}
