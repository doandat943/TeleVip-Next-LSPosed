package com.magiii.televipnext.design.uikit;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.magiii.televipnext.core.utils.AndroidHelpers;

/**
 * Horizontal swipeable tab pager for {@link UiBottomSheet}, phase-locked 1:1 with
 * {@link UiDesign.SegmentedTabBar}.
 */
final class UiSheetTabPager extends FrameLayout {

    private final UiBottomSheet owner;
    final ScrollView[] scrollViews;
    final LinearLayout[] tabContents;
    private final UiDesign.SegmentedTabBar tabBar;
    private final View hairline;
    private final int fadeDistPx;
    private final int touchSlop;

    int currentTab;
    float dragPos;
    UiBottomSheet.OnTabChangedListener onTabChanged;

    private ValueAnimator tabAnim;
    private boolean swiping;
    private boolean verticalLocked;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX;
    private float downY;
    private float dragStartPos;
    private VelocityTracker tracker;

    UiSheetTabPager(
            Context ctx,
            UiBottomSheet owner,
            int tabCount,
            int initialIndex,
            UiDesign.SegmentedTabBar tabBar,
            int contentBottomPadPx,
            View hairline) {
        super(ctx);
        this.owner = owner;
        this.tabBar = tabBar;
        this.hairline = hairline;
        this.fadeDistPx = AndroidHelpers.dp(ctx, 14);
        this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        this.currentTab = initialIndex;
        this.dragPos = initialIndex;
        this.scrollViews = new ScrollView[tabCount];
        this.tabContents = new LinearLayout[tabCount];

        setClipChildren(true);
        for (int i = 0; i < tabCount; i++) {
            ScrollView sv = owner.createStyledScrollView(ctx, contentBottomPadPx, hairline, fadeDistPx);
            scrollViews[i] = sv;
            tabContents[i] = (LinearLayout) sv.getChildAt(0);
            sv.setVisibility(i == initialIndex ? View.VISIBLE : View.INVISIBLE);
            addView(sv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        tabBar.setOnTabSelectedListener(idx -> {
            if (idx == currentTab && !swiping) {
                scrollTabToTop(idx);
                return;
            }
            selectTab(idx, true, true);
        });
    }

    ScrollView getActiveScrollView() {
        return scrollViews[currentTab];
    }

    void scrollTabToTop(int idx) {
        if (idx < 0 || idx >= scrollViews.length) return;
        ScrollView sv = scrollViews[idx];
        if (sv.getScrollY() > 0) {
            sv.smoothScrollTo(0, 0);
        }
    }

    void selectTab(int index, boolean animate, boolean notify) {
        if (index < 0 || index >= scrollViews.length) return;
        boolean changed = index != currentTab;
        currentTab = index;
        owner.onRootTabScrollViewChanged(scrollViews[currentTab]);
        if (changed && notify && onTabChanged != null) {
            onTabChanged.onTabChanged(currentTab);
        }
        animateToPosition(index, animate ? 240L : 0L);
    }

    private void animateToPosition(final float targetPos, long durationMs) {
        cancelTabAnim();
        if (durationMs <= 0L || !UiBottomSheet.areAnimationsEnabled() || getWidth() <= 0 || Math.abs(dragPos - targetPos) < 0.002f) {
            dragPos = targetPos;
            applyPagerPosition(dragPos, true);
            tabBar.setDragPosition(dragPos);
            return;
        }
        final float startPos = dragPos;
        ValueAnimator anim = ValueAnimator.ofFloat(startPos, targetPos);
        anim.setDuration(durationMs);
        anim.setInterpolator(UiBottomSheet.drawerInterpolator());
        anim.addUpdateListener(a -> {
            dragPos = (float) a.getAnimatedValue();
            applyPagerPosition(dragPos, false);
            tabBar.setDragPosition(Math.max(0f, Math.min(scrollViews.length - 1, dragPos)));
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (tabAnim == animation) {
                    tabAnim = null;
                    dragPos = targetPos;
                    applyPagerPosition(dragPos, true);
                    tabBar.setDragPosition(dragPos);
                }
            }
        });
        tabAnim = anim;
        anim.start();
    }

    private void cancelTabAnim() {
        if (tabAnim != null) {
            ValueAnimator a = tabAnim;
            tabAnim = null;
            a.cancel();
        }
    }

    private void applyPagerPosition(float pos, boolean settled) {
        int w = getWidth();
        float dir = owner.isRtl() ? -1f : 1f;
        for (int i = 0; i < scrollViews.length; i++) {
            ScrollView sv = scrollViews[i];
            if (settled) {
                int wantVis = (i == currentTab) ? View.VISIBLE : View.INVISIBLE;
                if (sv.getVisibility() != wantVis) {
                    sv.setVisibility(wantVis);
                }
                sv.setTranslationX(0f);
            } else {
                boolean near = Math.abs(i - pos) < 1.05f;
                int wantVis = near ? View.VISIBLE : View.INVISIBLE;
                if (sv.getVisibility() != wantVis) {
                    sv.setVisibility(wantVis);
                }
                if (near && w > 0) {
                    sv.setTranslationX((i - pos) * w * dir);
                }
            }
        }
        if (hairline != null) {
            int lo = Math.max(0, Math.min(scrollViews.length - 1, (int) Math.floor(pos)));
            int hi = Math.max(0, Math.min(scrollViews.length - 1, (int) Math.ceil(pos)));
            float frac = Math.max(0f, Math.min(1f, pos - lo));
            float aLo = UiBottomSheet.computeScrollEdgeAlpha(scrollViews[lo].getScrollY(), fadeDistPx);
            float aHi = UiBottomSheet.computeScrollEdgeAlpha(scrollViews[hi].getScrollY(), fadeDistPx);
            hairline.setAlpha(aLo + (aHi - aLo) * frac);
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        applyPagerPosition(dragPos, !swiping && tabAnim == null);
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelTabAnim();
        recycleTracker();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (scrollViews.length <= 1 || owner.isDismissing() || owner.hasPushedPages()) return false;
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            swiping = false;
            verticalLocked = false;
            activePointerId = ev.getPointerId(0);
            downX = ev.getX();
            downY = ev.getY();
            dragStartPos = dragPos;
            recycleTracker();
            tracker = VelocityTracker.obtain();
            tracker.addMovement(ev);
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (swiping) return true;
            if (verticalLocked) return false;
            int ptr = ev.findPointerIndex(activePointerId);
            if (ptr < 0) return false;
            float x = ev.getX(ptr);
            float y = ev.getY(ptr);
            float dx = x - downX;
            float dy = y - downY;
            if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.1f) {
                verticalLocked = true;
                return false;
            }
            if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                if (canDescendantScrollHorizontally(scrollViews[currentTab], (int) -dx, x, y)) {
                    verticalLocked = true;
                    return false;
                }
                cancelTabAnim();
                swiping = true;
                downX = x;
                dragStartPos = dragPos;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
            return false;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            swiping = false;
            verticalLocked = false;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            recycleTracker();
        }
        return swiping;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (scrollViews.length <= 1 || owner.isDismissing() || owner.hasPushedPages()) return false;
        int action = ev.getActionMasked();
        if (tracker == null) {
            tracker = VelocityTracker.obtain();
        }
        tracker.addMovement(ev);

        if (action == MotionEvent.ACTION_MOVE) {
            int ptr = ev.findPointerIndex(activePointerId);
            if (ptr < 0) return true;
            float x = ev.getX(ptr);
            float w = Math.max(1f, getWidth());
            float dir = owner.isRtl() ? -1f : 1f;
            float rawPos = dragStartPos - ((x - downX) / w) * dir;
            float maxIdx = scrollViews.length - 1;
            if (rawPos < 0f) {
                dragPos = UiBottomSheet.applyRubberBand(rawPos, 0.32f);
            } else if (rawPos > maxIdx) {
                dragPos = maxIdx + UiBottomSheet.applyRubberBand(rawPos - maxIdx, 0.32f);
            } else {
                dragPos = rawPos;
            }
            applyPagerPosition(dragPos, false);
            tabBar.setDragPosition(Math.max(0f, Math.min(maxIdx, dragPos)));
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float pageVel = 0f;
            if (action == MotionEvent.ACTION_UP && tracker != null) {
                tracker.computeCurrentVelocity(1000);
                float vx = tracker.getXVelocity(activePointerId);
                float w = Math.max(1f, getWidth());
                float dir = owner.isRtl() ? -1f : 1f;
                pageVel = (-vx / w) * dir;
            }
            swiping = false;
            verticalLocked = false;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            recycleTracker();

            int target = action == MotionEvent.ACTION_UP
                    ? UiBottomSheet.resolveTargetTab(currentTab, scrollViews.length, dragPos, pageVel)
                    : currentTab;
            if (target != currentTab) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            selectTab(target, true, true);
            return true;
        }
        return true;
    }

    private boolean canDescendantScrollHorizontally(View v, int direction, float x, float y) {
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            int sx = v.getScrollX();
            int sy = v.getScrollY();
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE) continue;
                float cx = x + sx - child.getLeft();
                float cy = y + sy - child.getTop();
                if (cx >= 0 && cx < child.getWidth() && cy >= 0 && cy < child.getHeight()) {
                    if (canDescendantScrollHorizontally(child, direction, cx, cy)) {
                        return true;
                    }
                }
            }
        }
        return v != this && !(v instanceof ScrollView) && v.canScrollHorizontally(direction);
    }

    private void recycleTracker() {
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
    }
}
