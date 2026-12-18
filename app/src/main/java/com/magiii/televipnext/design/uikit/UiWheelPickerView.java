package com.magiii.televipnext.design.uikit;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Silky iOS-style cylindrical drum wheel picker rendered directly on Canvas using TeleVip Next's
 * {@link UiDesign.Palette}.
 * <p>
 * Features 1:1 vertical drag with parent touch-interception protection (never fights
 * {@link UiSheetDragLayout} or parent {@code ScrollView}), Apple exponential momentum projection,
 * soft rubber-banding at non-wrapping edges, optional circular wrap-around, 3D cylindrical
 * foreshortening/alpha fade, tap-to-step on adjacent rows, and crisp {@code CLOCK_TICK} haptics
 * on every item crossing.
 */
public final class UiWheelPickerView extends View {

    public interface OnItemSelectedListener {
        void onItemSelected(int index, boolean fromUser, boolean settled);
    }

    private static final int VISIBLE_ROWS = 5;
    private static final float ROW_HEIGHT_DP = 36f;
    private static final float DECELERATION_RATE = 0.992f;
    private static final float RUBBERBAND_C = 0.55f;

    private final UiDesign.Palette palette;
    private final Typeface mediumTf;
    private final Typeface regularTf;
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float rowHeightPx;
    private final float touchSlop;
    private final float maxFlingVelocity;

    private String[] items = new String[0];
    private boolean wrapAround = false;
    private int selectedIndex = 0;
    private int lastHapticIndex = -1;

    /** Continuous scroll position in pixels where item {@code i} sits centered at {@code i * rowHeightPx}. */
    private float scrollPx = 0f;
    private float rawDragScrollPx = 0f;
    private float downY = 0f;
    private float lastY = 0f;
    private boolean movedPastSlop = false;
    private boolean dragging = false;
    private VelocityTracker velocityTracker;
    private ValueAnimator settleAnim;
    private OnItemSelectedListener listener;

    public UiWheelPickerView(
            Context ctx,
            UiDesign.Palette palette,
            Typeface mediumTf,
            String[] items,
            int initialIndex,
            boolean wrapAround) {
        super(ctx);
        this.palette = palette;
        this.mediumTf = mediumTf != null ? mediumTf : Typeface.DEFAULT_BOLD;
        this.regularTf = Typeface.DEFAULT;
        float density = ctx.getResources().getDisplayMetrics().density;
        this.rowHeightPx = ROW_HEIGHT_DP * density;
        ViewConfiguration vc = ViewConfiguration.get(ctx);
        this.touchSlop = vc.getScaledTouchSlop();
        this.maxFlingVelocity = vc.getScaledMaximumFlingVelocity();

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 16.5f, ctx.getResources().getDisplayMetrics()));

        setItems(items, initialIndex, wrapAround);
    }

    public void setOnItemSelectedListener(OnItemSelectedListener listener) {
        this.listener = listener;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public int getItemCount() {
        return items.length;
    }

    public void setItems(String[] newItems, int newSelectedIndex, boolean wrapAround) {
        cancelAnimation();
        this.items = newItems != null ? newItems.clone() : new String[0];
        this.wrapAround = wrapAround && this.items.length > 1;
        int safeIdx = this.items.length == 0
                ? 0
                : Math.max(0, Math.min(this.items.length - 1, newSelectedIndex));
        this.selectedIndex = safeIdx;
        this.lastHapticIndex = safeIdx;
        this.scrollPx = safeIdx * rowHeightPx;
        invalidate();
    }

    public void setSelectedIndex(int index, boolean animate) {
        if (items.length == 0) return;
        int safe = Math.max(0, Math.min(items.length - 1, index));
        if (!animate) {
            cancelAnimation();
            selectedIndex = safe;
            lastHapticIndex = safe;
            scrollPx = safe * rowHeightPx;
            invalidate();
            return;
        }
        float current = scrollPx;
        float target = safe * rowHeightPx;
        if (wrapAround && items.length > 1) {
            float cycle = items.length * rowHeightPx;
            float base = normalizeOffset(current);
            scrollPx = base;
            float diff = target - base;
            if (diff > cycle * 0.5f) diff -= cycle;
            if (diff < -cycle * 0.5f) diff += cycle;
            target = base + diff;
        }
        animateToOffset(target, 220L, false);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float density = getResources().getDisplayMetrics().density;
        int desiredW = Math.round(48f * density) + getPaddingLeft() + getPaddingRight();
        int desiredH = Math.round(rowHeightPx * VISIBLE_ROWS) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(
                resolveSize(desiredW, widthMeasureSpec),
                resolveSize(desiredH, heightMeasureSpec));
    }

    @Override
    public boolean canScrollVertically(int direction) {
        return items.length > 1;
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimation();
        recycleTracker();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (items.length <= 1) return false;
        int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            // Interrupt any in-flight settle/fling smoothly from the live presentation offset
            cancelAnimation();
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            downY = event.getY();
            lastY = downY;
            rawDragScrollPx = scrollPx;
            movedPastSlop = false;
            dragging = true;
            recycleTracker();
            velocityTracker = VelocityTracker.obtain();
            velocityTracker.addMovement(event);
            return true;
        }

        if (velocityTracker != null) {
            velocityTracker.addMovement(event);
        }

        if (action == MotionEvent.ACTION_MOVE) {
            if (!dragging) return false;
            float y = event.getY();
            float dy = y - lastY;
            lastY = y;
            if (!movedPastSlop && Math.abs(y - downY) > touchSlop * 0.6f) {
                movedPastSlop = true;
            }

            rawDragScrollPx -= dy;
            float visualNext = rawDragScrollPx;
            if (!wrapAround) {
                float minPx = 0f;
                float maxPx = (items.length - 1) * rowHeightPx;
                if (visualNext < minPx) {
                    float over = minPx - visualNext;
                    visualNext = minPx - rubberband(over, rowHeightPx * 2.2f);
                } else if (visualNext > maxPx) {
                    float over = visualNext - maxPx;
                    visualNext = maxPx + rubberband(over, rowHeightPx * 2.2f);
                }
            }
            scrollPx = visualNext;
            syncSelectionFromScroll(true, false);
            invalidate();
            return true;
        }

        if (action == MotionEvent.ACTION_UP) {
            dragging = false;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            if (!movedPastSlop) {
                // Tap on row above/below center smoothly steps to that row
                float centerY = getHeight() * 0.5f;
                int deltaRows = Math.round((event.getY() - centerY) / rowHeightPx);
                deltaRows = Math.max(-2, Math.min(2, deltaRows));
                if (deltaRows != 0) {
                    int baseIdx = Math.round(scrollPx / rowHeightPx);
                    int targetIdx = baseIdx + deltaRows;
                    if (!wrapAround) {
                        targetIdx = Math.max(0, Math.min(items.length - 1, targetIdx));
                    }
                    animateToOffset(targetIdx * rowHeightPx, 200L, true);
                } else {
                    snapToNearest(0f);
                }
            } else {
                float vy = 0f;
                if (velocityTracker != null) {
                    velocityTracker.computeCurrentVelocity(1000, maxFlingVelocity);
                    vy = velocityTracker.getYVelocity();
                }
                snapToNearest(vy);
            }
            recycleTracker();
            return true;
        }

        if (action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            snapToNearest(0f);
            recycleTracker();
            return true;
        }

        return super.onTouchEvent(event);
    }

    private void snapToNearest(float releaseVelocityY) {
        if (items.length <= 1) return;
        // Apple momentum projection: scrollPx increases when finger drags upward (negative vy)
        float projectedDelta = (-releaseVelocityY / 1000f) * DECELERATION_RATE / (1f - DECELERATION_RATE);
        float maxThrow = rowHeightPx * Math.min(items.length * 1.5f, 18f);
        projectedDelta = Math.max(-maxThrow, Math.min(maxThrow, projectedDelta));

        float projected = scrollPx + projectedDelta;
        int targetStep = Math.round(projected / rowHeightPx);
        if (!wrapAround) {
            targetStep = Math.max(0, Math.min(items.length - 1, targetStep));
        }
        float targetPx = targetStep * rowHeightPx;
        float distance = Math.abs(targetPx - scrollPx);
        long durationMs = Math.round(Math.max(150f, Math.min(540f, 150f + distance * 0.42f)));
        animateToOffset(targetPx, durationMs, true);
    }

    private void animateToOffset(float targetPx, long durationMs, boolean fromUser) {
        cancelAnimation();
        final float startPx = scrollPx;
        if (Math.abs(targetPx - startPx) < 0.5f) {
            scrollPx = wrapAround ? normalizeOffset(targetPx) : targetPx;
            syncSelectionFromScroll(fromUser, true);
            invalidate();
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(startPx, targetPx);
        anim.setDuration(durationMs);
        anim.setInterpolator(new DecelerateInterpolator(2.2f));
        anim.addUpdateListener(va -> {
            scrollPx = (float) va.getAnimatedValue();
            syncSelectionFromScroll(fromUser, false);
            invalidate();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                settleAnim = null;
                if (!cancelled) {
                    if (wrapAround && items.length > 0) {
                        scrollPx = normalizeOffset(scrollPx);
                    }
                    syncSelectionFromScroll(fromUser, true);
                    invalidate();
                }
            }
        });
        settleAnim = anim;
        anim.start();
    }

    private void syncSelectionFromScroll(boolean fromUser, boolean settled) {
        if (items.length == 0) return;
        int rawIdx = Math.round(scrollPx / rowHeightPx);
        int idx = resolveItemIndex(rawIdx);
        boolean changed = idx != selectedIndex;
        selectedIndex = idx;
        if (fromUser && idx != lastHapticIndex) {
            lastHapticIndex = idx;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (listener != null && (changed || settled)) {
            listener.onItemSelected(selectedIndex, fromUser, settled);
        }
    }

    private int resolveItemIndex(int rawIdx) {
        int n = items.length;
        if (n <= 0) return 0;
        if (wrapAround) {
            int mod = rawIdx % n;
            return mod < 0 ? mod + n : mod;
        }
        return Math.max(0, Math.min(n - 1, rawIdx));
    }

    private float normalizeOffset(float offsetPx) {
        if (items.length <= 0) return 0f;
        float cycle = items.length * rowHeightPx;
        float mod = offsetPx % cycle;
        return mod < 0f ? mod + cycle : mod;
    }

    private static float rubberband(float overshoot, float dimension) {
        float abs = Math.abs(overshoot);
        return (overshoot * dimension * RUBBERBAND_C) / (dimension + RUBBERBAND_C * abs);
    }

    private void cancelAnimation() {
        if (settleAnim != null) {
            settleAnim.cancel();
            settleAnim = null;
        }
    }

    private void recycleTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (items.length == 0) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float centerX = w * 0.5f;
        float centerY = h * 0.5f;
        float halfH = h * 0.5f;

        float exactCenterIndex = scrollPx / rowHeightPx;
        int baseIndex = Math.round(exactCenterIndex);
        int halfVisible = (VISIBLE_ROWS / 2) + 1;

        for (int delta = -halfVisible; delta <= halfVisible; delta++) {
            int rawIdx = baseIndex + delta;
            if (!wrapAround && (rawIdx < 0 || rawIdx >= items.length)) continue;
            int itemIdx = resolveItemIndex(rawIdx);
            String label = items[itemIdx];
            if (label == null) continue;

            // Distance in rows from center
            float rowOffset = rawIdx - exactCenterIndex;
            float norm = rowOffset / (VISIBLE_ROWS * 0.5f); // -1..1 across drum
            if (Math.abs(norm) > 1.08f) continue;

            // Cylindrical 3D foreshortening & gentle scale/alpha falloff
            float clampedNorm = Math.max(-1f, Math.min(1f, norm));
            float angle = clampedNorm * (float) (Math.PI * 0.43);
            float drawY = centerY + (float) Math.sin(angle) * (halfH * 0.94f);
            float absNorm = Math.abs(clampedNorm);
            float scaleX = 1f - 0.14f * absNorm;
            float scaleY = Math.max(0.64f, (float) Math.cos(angle));
            float alphaFrac = Math.max(0.14f, 1f - 0.84f * absNorm * absNorm);
            boolean nearCenter = Math.abs(rowOffset) < 0.42f;

            textPaint.setTypeface(nearCenter ? mediumTf : regularTf);
            int baseColor = nearCenter ? palette.textPrimary : palette.textSecondary;
            int alpha = Math.max(24, Math.min(255, Math.round(255f * alphaFrac)));
            textPaint.setColor(ContrastGuard.withAlpha(baseColor, alpha));

            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baselineOffset = -(fm.ascent + fm.descent) * 0.5f;

            canvas.save();
            canvas.translate(centerX, drawY);
            canvas.scale(scaleX, scaleY);
            canvas.drawText(label, 0f, baselineOffset, textPaint);
            canvas.restore();
        }
    }
}
