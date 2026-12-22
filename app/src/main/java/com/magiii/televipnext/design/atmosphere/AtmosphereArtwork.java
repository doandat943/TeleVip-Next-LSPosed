package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;

import java.lang.ref.WeakReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Thin facade delegating pack icon drawing, perched title accessories, top-edge
 * {@link HeaderDecorView}, and {@link TitleHatOverlayView} to each pack's modular
 * {@link com.magiii.televipnext.design.atmosphere.core.AtmosphereRenderer}.
 */
public final class AtmosphereArtwork {

    private AtmosphereArtwork() {}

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
        private final float density;
        private final AtmosphereDrawContext drawCtx = new AtmosphereDrawContext();

        private AtmospherePack pack = AtmospherePacks.NONE;
        private AmbientScene backdropScene = AmbientScene.NONE;
        private boolean light = false;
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

        public void configure(AtmospherePack pack, boolean light) {
            AtmospherePack nextPack = pack != null ? pack : AtmospherePacks.NONE;
            boolean enabled = nextPack.hasBackdrop();
            boolean packChanged = !nextPack.id.equals(this.pack.id);
            boolean sameConfig = !packChanged && this.light == light;

            this.pack = nextPack;
            this.light = light;
            if (sameConfig && (initialized || !enabled)) {
                setVisibility(enabled ? VISIBLE : GONE);
                return;
            }
            if (packChanged || !enabled) {
                this.backdropScene = enabled ? nextPack.renderer.createBackdropScene(nextPack) : AmbientScene.NONE;
            }
            this.initialized = false;
            this.lastFrameMs = 0L;
            if (enabled && getWidth() > 0 && getHeight() > 0) {
                initScene(getWidth(), getHeight());
            }
            setVisibility(enabled ? VISIBLE : GONE);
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
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0 || !pack.hasBackdrop()) return;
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
            if (pack.hasBackdrop() && getVisibility() == VISIBLE) {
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
            lastFrameMs = 0L;
            if (attached && windowVisible && getVisibility() == VISIBLE && pack.hasBackdrop()) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            if (visibility == VISIBLE && attached && windowVisible && isShown() && pack.hasBackdrop()) {
                lastFrameMs = 0L;
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pack == null || !pack.hasBackdrop()) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (!initialized) {
                initScene(w, h);
            }
            if (backdropScene == AmbientScene.NONE) return;

            boolean animate = attached && windowVisible && !AtmosphereEngine.isReducedMotion(getContext());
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

            drawCtx.resetDefaults();
            backdropScene.draw(canvas, w, h, density, tSec, light, drawCtx);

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
            if (attached && windowVisible && getVisibility() == VISIBLE && pack.hasHeaderDecor()) {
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
            if (pack == null || !pack.hasHeaderDecor()) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            boolean animate = attached && windowVisible && !AtmosphereEngine.isReducedMotion(getContext());
            long now = SystemClock.uptimeMillis();
            if (startUptimeMs < 0L || now < startUptimeMs) {
                startUptimeMs = now;
            }
            float tSec = animate ? ((now - startUptimeMs) * 0.001f) : 0.5f;

            drawCtx.resetDefaults();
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
        private boolean preDrawRegistered = false;

        private final ViewTreeObserver.OnPreDrawListener preDrawTracker = () -> {
            if (getVisibility() != VISIBLE || pack == null || !pack.hasTitleAccessory()) return true;
            if (overlayActiveCheck != null && overlayActiveCheck.getAsBoolean()) {
                cachedAnchorRef = null;
                if (lastW != 0) {
                    lastW = 0;
                    invalidate();
                }
                return true;
            }
            View prevAnchor = cachedAnchorRef != null ? cachedAnchorRef.get() : null;
            View anchor = prevAnchor;
            if (anchor == null || !anchor.isAttachedToWindow()
                    || anchor.getVisibility() != VISIBLE
                    || anchor.getWidth() <= 0 || anchor.getHeight() <= 0
                    || computeEffectiveAlpha(anchor) <= 0.2f) {
                anchor = resolveLiveAnchor();
                if (anchor != prevAnchor) {
                    cachedAnchorRef = anchor != null ? new WeakReference<>(anchor) : null;
                }
            }
            if (anchor == null || anchor.getVisibility() != VISIBLE || anchor.getWidth() <= 0 || anchor.getHeight() <= 0) {
                if (lastW != 0) {
                    lastW = 0;
                    invalidate();
                }
                return true;
            }
            anchor.getLocationInWindow(anchorLoc);
            float effAlpha = computeEffectiveAlpha(anchor);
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
            this.pack = pack != null ? pack : AtmospherePacks.NONE;
            this.lightTheme = lightTheme;
            this.lastLeft = Integer.MIN_VALUE;
            this.cachedAnchorRef = null;
            setVisibility(this.pack.hasTitleAccessory() ? VISIBLE : GONE);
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
