package com.magiii.televipnext.design.atmosphere;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.design.atmosphere.core.AmbientScene;
import com.magiii.televipnext.design.atmosphere.core.AtmosphereDrawContext;

/**
 * Lightweight touch-passthrough host View driving each active {@link AtmospherePack}'s
 * bespoke {@link AmbientScene} simulation (fireworks, aurora curtains, swooping bats,
 * rising lanterns/embers, 3D fluttering petals, sacred geometry rosettes, desert wind, etc.).
 * <p>
 * Zero per-frame object allocations, automatic pause when detached or hidden, and full
 * adherence to {@link AtmosphereEngine#isReducedMotion(Context)}.
 */
public final class ParticleOverlayView extends View {

    private final float density;
    private final AtmosphereDrawContext drawCtx = new AtmosphereDrawContext();

    private AtmospherePack pack = AtmospherePacks.NONE;
    private AmbientScene activeScene = AmbientScene.NONE;
    private AmbientScene.Presentation presentation = AmbientScene.Presentation.DEFAULT;
    private int headerBandTopPx = 0;
    private int headerBandHeightPx = 0;
    private boolean light = false;
    private float densityScale = 1.0f;
    private float sceneAlpha = 1.0f;
    private boolean fillParentBounds = false;
    private boolean initialized = false;
    private boolean attached = false;
    private boolean windowVisible = true;
    private long lastFrameMs = 0L;
    private long startUptimeMs = -1L;

    public ParticleOverlayView(Context context) {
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

    public void setPresentation(AmbientScene.Presentation presentation) {
        AmbientScene.Presentation next = presentation != null
                ? presentation
                : AmbientScene.Presentation.DEFAULT;
        if (this.presentation == next) return;
        this.presentation = next;
        this.initialized = false;
        if (activeScene != AmbientScene.NONE) {
            activeScene.setPresentation(next);
        }
        if (pack.hasParticles() && densityScale > 0.02f && getWidth() > 0 && getHeight() > 0) {
            initScene(getWidth(), getHeight());
        }
        invalidate();
    }

    public void setHeaderBand(int topPx, int heightPx) {
        int nextTop = Math.max(0, topPx);
        int nextH = Math.max(0, heightPx);
        if (this.headerBandTopPx == nextTop && this.headerBandHeightPx == nextH) return;
        this.headerBandTopPx = nextTop;
        this.headerBandHeightPx = nextH;
        this.initialized = false;
        if (activeScene != AmbientScene.NONE) {
            activeScene.setHeaderBand(nextTop, nextH);
        }
        if (pack.hasParticles() && densityScale > 0.02f && getWidth() > 0 && getHeight() > 0) {
            initScene(getWidth(), getHeight());
        }
        invalidate();
    }

    public void configure(AtmospherePack pack, boolean light, float effectiveDensity) {
        AtmospherePack nextPack = pack != null ? pack : AtmospherePacks.NONE;
        float nextScale = Math.max(0f, Math.min(1.5f, effectiveDensity));
        boolean enabled = nextPack.hasParticles() && nextScale > 0.02f;

        boolean packChanged = !nextPack.id.equals(this.pack.id);
        boolean sameConfig = !packChanged
                && this.light == light
                && Math.abs(this.densityScale - nextScale) < 0.01f;

        this.pack = nextPack;
        this.light = light;
        this.densityScale = nextScale;

        if (sameConfig && (initialized || !enabled)) {
            setVisibility(enabled ? VISIBLE : GONE);
            return;
        }
        if (packChanged || !enabled) {
            this.activeScene.release();
            this.activeScene = enabled ? nextPack.renderer.createAmbientScene(nextPack) : AmbientScene.NONE;
            this.activeScene.setPresentation(this.presentation);
            this.activeScene.setHeaderBand(this.headerBandTopPx, this.headerBandHeightPx);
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
        if (!pack.hasParticles() || densityScale <= 0.02f || w <= 0 || h <= 0) {
            activeScene = AmbientScene.NONE;
            initialized = true;
            return;
        }
        if (activeScene == AmbientScene.NONE) {
            activeScene = pack.renderer.createAmbientScene(pack);
        }
        activeScene.setPresentation(this.presentation);
        activeScene.setHeaderBand(this.headerBandTopPx, this.headerBandHeightPx);
        activeScene.init(w, h, density, densityScale, light, 0x54565032L ^ pack.id.hashCode());
        initialized = true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0 || !pack.hasParticles() || densityScale <= 0.02f) return;
        if (!initialized || oldw <= 0 || oldh <= 0) {
            initScene(w, h);
        } else {
            activeScene.onResize(w, h, oldw, oldh);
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
        if (pack.hasParticles() && densityScale > 0.02f && getVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        if (visibility != VISIBLE) {
            activeScene.release();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        activeScene.release();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        windowVisible = (visibility == VISIBLE);
        lastFrameMs = 0L;
        if (attached && windowVisible && getVisibility() == VISIBLE && pack.hasParticles() && densityScale > 0.02f) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && attached && windowVisible && isShown() && pack.hasParticles() && densityScale > 0.02f) {
            lastFrameMs = 0L;
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (pack == null || !pack.hasParticles() || densityScale <= 0.02f || sceneAlpha <= 0.004f) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (!initialized) {
            initScene(w, h);
        }
        if (activeScene == AmbientScene.NONE) return;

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
            activeScene.step(dt, tSec, w, h, density);
        }

        drawCtx.resetDefaults(sceneAlpha);
        activeScene.draw(canvas, w, h, density, tSec, light, drawCtx);

        if (animate && isShown()) {
            postInvalidateOnAnimation();
        }
    }
}
