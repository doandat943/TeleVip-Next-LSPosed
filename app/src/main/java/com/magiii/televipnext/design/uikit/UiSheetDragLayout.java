package com.magiii.televipnext.design.uikit;

import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.magiii.televipnext.core.utils.AndroidHelpers;

/**
 * Interactive drag-to-dismiss, upward rubber-banding, and leading-edge swipe-back container
 * backing {@link UiBottomSheet}.
 */
final class UiSheetDragLayout extends LinearLayout {

    private final UiBottomSheet owner;
    private final float maxHeightRatio;
    private final int maxHeightDp;
    private final int touchSlop;
    private final int edgeZonePx;
    private final float density;
    private final int[] locBuf = new int[2];

    private boolean dragging;
    private boolean edgeSwiping;
    private boolean edgeSwipeEligible;
    private boolean lockedToChild;
    private boolean touchInScrollView;
    private boolean crossedDismissHaptic;
    private boolean crossedExpandHaptic;
    private boolean dragCanExpand;
    private int dragExpandSpanPx;
    private int lastFullHeightPx;
    private int lastPeekHeightPx;
    private int lastNaturalPeekHeightPx;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downRawX;
    private float downRawY;
    private float dragAnchorRawY;
    private float dragStartCoord;
    private float edgeAnchorRawX;
    private VelocityTracker velocityTracker;

    UiSheetDragLayout(Context context, UiBottomSheet owner, float maxHeightRatio, int maxHeightDp) {
        super(context);
        this.owner = owner;
        this.maxHeightRatio = maxHeightRatio;
        this.maxHeightDp = maxHeightDp;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.edgeZonePx = AndroidHelpers.dp(context, 28);
        this.density = context.getResources().getDisplayMetrics().density;
    }

    int computeMaxSheetHeight() {
        int avail = lastFullHeightPx > 0
                ? lastFullHeightPx
                : getResources().getDisplayMetrics().heightPixels;
        return UiBottomSheet.computePeekMaxHeight(
                avail, owner.getStatusBarInsetTop(), maxHeightRatio, maxHeightDp, density);
    }

    int getFullHeightPx() {
        return lastFullHeightPx;
    }

    int getPeekHeightPx() {
        return lastPeekHeightPx > 0 ? lastPeekHeightPx : computeMaxSheetHeight();
    }

    int getExpansionSpanPx() {
        return Math.max(0, lastFullHeightPx - getPeekHeightPx());
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int apronPx = owner.getApronPx();
        int mode = MeasureSpec.getMode(heightMeasureSpec);
        int size = MeasureSpec.getSize(heightMeasureSpec);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int fullAvail = (mode == MeasureSpec.UNSPECIFIED)
                ? screenH
                : Math.max(0, size - apronPx);
        lastFullHeightPx = fullAvail;
        int peekMax = UiBottomSheet.computePeekMaxHeight(
                fullAvail, owner.getStatusBarInsetTop(), maxHeightRatio, maxHeightDp, density);

        float exp = owner.getExpansionProgress();
        if (owner.isStartExpanded() || exp >= 0.999f) {
            lastPeekHeightPx = lastNaturalPeekHeightPx > 0
                    ? Math.min(lastNaturalPeekHeightPx, peekMax)
                    : peekMax;
            int totalWithApron = Math.max(0, fullAvail) + apronPx;
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(totalWithApron, MeasureSpec.EXACTLY));
            return;
        }

        if (exp <= 0.001f) {
            boolean fixed = owner.isFixedHeight();
            boolean hasPushed = owner.hasPushedPages();
            boolean lockHeight = fixed || hasPushed;
            int targetVisible = peekMax;
            int subH = owner.getSubPageHeightPx();
            if (!fixed && hasPushed && subH > 0) {
                targetVisible = Math.min(peekMax, subH);
            }
            int totalWithApron = Math.max(0, targetVisible) + apronPx;
            int childMode = lockHeight ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST;
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(totalWithApron, childMode));
            int measuredVisible = Math.max(0, getMeasuredHeight() - apronPx);
            if (!hasPushed) {
                lastNaturalPeekHeightPx = measuredVisible;
            }
            lastPeekHeightPx = measuredVisible;
            return;
        }

        int basePeek = lastNaturalPeekHeightPx > 0 ? Math.min(lastNaturalPeekHeightPx, peekMax) : peekMax;
        lastPeekHeightPx = basePeek;
        int interpVisible = Math.round(basePeek + (fullAvail - basePeek) * exp);
        int totalWithApron = Math.max(0, interpVisible) + apronPx;
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(totalWithApron, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onDetachedFromWindow() {
        recycleTracker();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (owner.isDismissing()) return false;
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            resetGestureState(ev);
            return false;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            handlePointerUp(ev);
            return dragging || edgeSwiping;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (dragging || edgeSwiping) return true;
            if (lockedToChild) return false;
            addRawMotionEvent(velocityTracker, ev);
            float rx = getPointerRawX(ev);
            float ry = getPointerRawY(ev);
            float dx = rx - downRawX;
            float dy = ry - downRawY;

            // 1. Leading-edge interactive swipe-back on pushed sub-pages
            if (edgeSwipeEligible) {
                float inwardDx = owner.isRtl() ? -dx : dx;
                if (inwardDx > touchSlop && inwardDx > Math.abs(dy) * 1.15f) {
                    startEdgeSwipe(rx);
                    return true;
                }
            }

            // 2. Vertical drag-to-dismiss / upward rubber-band
            if (touchInScrollView) {
                if (Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy)) {
                    lockedToChild = true;
                    return false;
                }
                if (dy < -touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                    lockedToChild = true;
                    return false;
                }
                if (dy > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                    ScrollView sv = owner.getActiveScrollView();
                    if (sv == null || !sv.canScrollVertically(-1)) {
                        startDragging(ry);
                        return true;
                    }
                    lockedToChild = true;
                    return false;
                }
            } else {
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                    lockedToChild = true;
                    return false;
                }
                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                    startDragging(ry);
                    return true;
                }
            }
            return false;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (!dragging && !edgeSwiping) {
                recycleTracker();
                if (Math.abs(getTranslationY()) > 0.5f) {
                    owner.animateSnapBack(0f);
                }
            }
            lockedToChild = false;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
        }
        return dragging || edgeSwiping;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (owner.isDismissing()) return true;
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            resetGestureState(ev);
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            handlePointerUp(ev);
            return true;
        }
        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain();
        }
        addRawMotionEvent(velocityTracker, ev);

        float rx = getPointerRawX(ev);
        float ry = getPointerRawY(ev);
        boolean rtl = owner.isRtl();

        if (action == MotionEvent.ACTION_MOVE) {
            float dx = rx - downRawX;
            float dy = ry - downRawY;
            if (!dragging && !edgeSwiping && !lockedToChild) {
                if (edgeSwipeEligible) {
                    float inwardDx = rtl ? -dx : dx;
                    if (inwardDx > touchSlop && inwardDx > Math.abs(dy) * 1.15f) {
                        startEdgeSwipe(rx);
                    }
                }
                if (!edgeSwiping) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        lockedToChild = true;
                    } else if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                        startDragging(ry);
                    }
                }
            }
            if (edgeSwiping) {
                float inward = Math.max(0f, rtl ? (edgeAnchorRawX - rx) : (rx - edgeAnchorRawX));
                owner.updateEdgeSwipe(inward);
            } else if (dragging) {
                float coord = dragStartCoord + (ry - dragAnchorRawY);
                if (owner.isStartExpanded()) {
                    float ty = coord < 0f
                            ? UiBottomSheet.applyRubberBand(coord, owner.getApronPx() * 0.65f)
                            : coord;
                    owner.setSheetOffset(ty);
                    updateDismissHaptic(ty);
                } else if (dragCanExpand && dragExpandSpanPx > 1) {
                    owner.applyUnifiedDragCoord(coord, dragExpandSpanPx);
                    boolean atFull = coord <= -dragExpandSpanPx;
                    if (atFull && !crossedExpandHaptic) {
                        crossedExpandHaptic = true;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else if (!atFull && coord > -dragExpandSpanPx * 0.85f) {
                        crossedExpandHaptic = false;
                    }
                    updateDismissHaptic(Math.max(0f, coord));
                } else {
                    float ty = coord < 0f
                            ? UiBottomSheet.applyRubberBand(coord, owner.getApronPx() * 0.78f)
                            : coord;
                    owner.setSheetOffset(ty);
                    updateDismissHaptic(ty);
                }
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (edgeSwiping) {
                float vx = 0f;
                if (action == MotionEvent.ACTION_UP && velocityTracker != null) {
                    velocityTracker.computeCurrentVelocity(1000);
                    vx = velocityTracker.getXVelocity();
                }
                float inward = Math.max(0f, rtl ? (edgeAnchorRawX - rx) : (rx - edgeAnchorRawX));
                float inwardVel = rtl ? -vx : vx;
                edgeSwiping = false;
                lockedToChild = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleTracker();
                owner.finishEdgeSwipe(inward, inwardVel, action == MotionEvent.ACTION_UP, density);
                return true;
            }
            if (dragging) {
                float vy = 0f;
                if (action == MotionEvent.ACTION_UP && velocityTracker != null) {
                    velocityTracker.computeCurrentVelocity(1000);
                    vy = velocityTracker.getYVelocity();
                }
                dragging = false;
                lockedToChild = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleTracker();
                owner.setGrabHandleEngaged(false);

                if (action == MotionEvent.ACTION_CANCEL) {
                    if (owner.isStartExpanded()) {
                        owner.animateSnapBack(0f);
                    } else if (dragCanExpand && dragExpandSpanPx > 1) {
                        owner.animateToExpansion(owner.getExpansionProgress() >= 0.5f ? 1f : 0f, 0f);
                    } else {
                        owner.animateSnapBack(0f);
                    }
                    return true;
                }

                float curCoord = currentUnifiedCoord();
                UiBottomSheet.ReleaseAction release = UiBottomSheet.resolveReleaseAction(
                        owner.isStartExpanded(),
                        dragCanExpand,
                        curCoord,
                        dragExpandSpanPx,
                        vy,
                        owner.getVisibleSheetHeight(),
                        density);
                if (release == UiBottomSheet.ReleaseAction.DISMISS) {
                    owner.animateDismiss(vy);
                } else if (release == UiBottomSheet.ReleaseAction.SNAP_EXPANDED) {
                    if (owner.isStartExpanded()) {
                        owner.animateSnapBack(vy);
                    } else {
                        owner.animateToExpansion(1f, vy);
                    }
                } else {
                    if (dragCanExpand && dragExpandSpanPx > 1) {
                        owner.animateToExpansion(0f, vy);
                    } else {
                        owner.animateSnapBack(vy);
                    }
                }
                return true;
            }
            lockedToChild = false;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            recycleTracker();
            if (Math.abs(getTranslationY()) > 0.5f) {
                owner.animateSnapBack(0f);
            }
        }
        return true;
    }

    private void startEdgeSwipe(float rawX) {
        if (!owner.beginEdgeSwipe()) return;
        edgeSwiping = true;
        edgeAnchorRawX = rawX;
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
    }

    private void resetGestureState(MotionEvent ev) {
        owner.interruptActiveAnimatorIfIdle();
        dragging = false;
        edgeSwiping = false;
        lockedToChild = false;
        crossedDismissHaptic = false;
        activePointerId = ev.getPointerId(0);
        downRawX = ev.getRawX();
        downRawY = ev.getRawY();
        dragAnchorRawY = downRawY;
        dragStartCoord = currentUnifiedCoord();
        crossedExpandHaptic = owner.isExpanded();
        touchInScrollView = isTouchInScrollView(ev);
        edgeSwipeEligible = owner.hasPushedPages() && !owner.isPageTransitioning() && isLeadingEdgeTouch(ev);
        recycleTracker();
        velocityTracker = VelocityTracker.obtain();
        addRawMotionEvent(velocityTracker, ev);
    }

    private boolean isLeadingEdgeTouch(MotionEvent ev) {
        float x = ev.getX();
        int w = getWidth();
        if (w <= 0) return false;
        return owner.isRtl() ? (x >= w - edgeZonePx) : (x <= edgeZonePx);
    }

    private float getPointerRawX(MotionEvent ev) {
        int idx = ev.findPointerIndex(activePointerId);
        if (idx <= 0) return ev.getRawX();
        return ev.getRawX() + (ev.getX(idx) - ev.getX(0));
    }

    private float getPointerRawY(MotionEvent ev) {
        int idx = ev.findPointerIndex(activePointerId);
        if (idx <= 0) return ev.getRawY();
        return ev.getRawY() + (ev.getY(idx) - ev.getY(0));
    }

    private void handlePointerUp(MotionEvent ev) {
        int pointerIndex = ev.getActionIndex();
        int pointerId = ev.getPointerId(pointerIndex);
        if (pointerId == activePointerId) {
            int newIndex = pointerIndex == 0 ? 1 : 0;
            if (newIndex < ev.getPointerCount()) {
                activePointerId = ev.getPointerId(newIndex);
                dragAnchorRawY = getPointerRawY(ev);
                dragStartCoord = currentUnifiedCoord();
                edgeAnchorRawX = getPointerRawX(ev);
            }
        }
    }

    private float currentUnifiedCoord() {
        return owner.isStartExpanded()
                ? getTranslationY()
                : (getTranslationY() - owner.getCurrentExpansionOffsetPx());
    }

    private void updateDismissHaptic(float downwardTy) {
        boolean overThreshold = UiBottomSheet.shouldDismissOnRelease(
                downwardTy, 0f, owner.getVisibleSheetHeight(), density);
        if (overThreshold && !crossedDismissHaptic) {
            crossedDismissHaptic = true;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } else if (!overThreshold) {
            crossedDismissHaptic = false;
        }
    }

    private void startDragging(float rawY) {
        owner.cancelActiveAnimator();
        dragging = true;
        dragCanExpand = owner.canExpandToFullScreen() && !owner.isStartExpanded();
        dragExpandSpanPx = dragCanExpand ? getExpansionSpanPx() : 0;
        dragAnchorRawY = rawY;
        dragStartCoord = currentUnifiedCoord();
        crossedExpandHaptic = owner.isExpanded();
        owner.setGrabHandleEngaged(true);
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
    }

    private boolean isTouchInScrollView(MotionEvent ev) {
        ScrollView sv = owner.getActiveScrollView();
        if (sv == null || sv.getVisibility() != View.VISIBLE || sv.getHeight() <= 0) {
            return false;
        }
        sv.getLocationOnScreen(locBuf);
        float rx = ev.getRawX();
        float ry = ev.getRawY();
        return rx >= locBuf[0] && rx <= locBuf[0] + sv.getWidth()
                && ry >= locBuf[1] && ry <= locBuf[1] + sv.getHeight();
    }

    private void recycleTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void addRawMotionEvent(VelocityTracker tracker, MotionEvent src) {
        if (tracker == null || src == null) return;
        MotionEvent copy = MotionEvent.obtain(src);
        copy.setLocation(getPointerRawX(src), getPointerRawY(src));
        tracker.addMovement(copy);
        copy.recycle();
    }
}
