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
import android.view.ViewTreeObserver;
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
    java.util.function.IntConsumer onTabPrepare;

    private ValueAnimator tabAnim;
    private ViewTreeObserver.OnPreDrawListener pendingStartPreDraw;
    private int jumpFromTab = -1;
    private int jumpToTab = -1;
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
            sv.setVisibility(i == initialIndex ? View.VISIBLE : View.GONE);
            addView(sv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        tabBar.setExternalDragDriven(true);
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

    static boolean isTabVisibleDuringDrag(int index, float dragPos) {
        return Math.abs(index - dragPos) < 0.999f;
    }

    static boolean shouldUseDirectPairSlide(float startPos, int targetIndex) {
        return Math.abs(targetIndex - startPos) > 1.05f;
    }

    void selectTab(int index, boolean animate, boolean notify) {
        if (index < 0 || index >= scrollViews.length) return;
        int prevTab = currentTab;
        float startPos = (jumpFromTab >= 0) ? currentTab : dragPos;
        boolean changed = index != currentTab;
        currentTab = index;
        if (onTabPrepare != null) {
            onTabPrepare.accept(currentTab);
        }
        owner.onRootTabScrollViewChanged(scrollViews[currentTab]);
        if (changed && notify && onTabChanged != null) {
            onTabChanged.onTabChanged(currentTab);
        }
        animateToPosition(prevTab, startPos, index, animate ? 240L : 0L);
    }

    private void animateToPosition(final int fromTab, final float startPos, final int targetTab, long durationMs) {
        cancelTabAnim();
        final int w = getWidth();
        if (durationMs <= 0L || !UiBottomSheet.areAnimationsEnabled() || w <= 0 || Math.abs(startPos - targetTab) < 0.002f) {
            dragPos = targetTab;
            applyPagerPosition(dragPos, true);
            tabBar.setDragPosition(dragPos);
            return;
        }
        final float dir = owner.isRtl() ? -1f : 1f;
        final boolean directPair = shouldUseDirectPairSlide(startPos, targetTab)
                && fromTab >= 0 && fromTab < scrollViews.length && fromTab != targetTab;
        final ValueAnimator anim;
        if (directPair) {
            jumpFromTab = fromTab;
            jumpToTab = targetTab;
            final float sign = targetTab > fromTab ? 1f : -1f;
            for (int i = 0; i < scrollViews.length; i++) {
                if (i != fromTab && i != targetTab) {
                    scrollViews[i].setVisibility(View.GONE);
                    scrollViews[i].setTranslationX(0f);
                }
            }
            scrollViews[fromTab].setVisibility(View.VISIBLE);
            scrollViews[fromTab].setTranslationX(0f);
            scrollViews[targetTab].setVisibility(View.VISIBLE);
            scrollViews[targetTab].setTranslationX(sign * w * dir);

            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(durationMs);
            anim.setInterpolator(UiBottomSheet.drawerInterpolator());
            anim.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                float curW = getWidth() > 0 ? getWidth() : w;
                scrollViews[fromTab].setTranslationX(-sign * t * curW * dir);
                scrollViews[targetTab].setTranslationX(sign * (1f - t) * curW * dir);
                dragPos = fromTab + (targetTab - fromTab) * t;
                tabBar.setDragPosition(Math.max(0f, Math.min(scrollViews.length - 1, dragPos)));
                if (hairline != null) {
                    float aFrom = UiBottomSheet.computeScrollEdgeAlpha(scrollViews[fromTab].getScrollY(), fadeDistPx);
                    float aTo = UiBottomSheet.computeScrollEdgeAlpha(scrollViews[targetTab].getScrollY(), fadeDistPx);
                    updateHairlineAlpha(aFrom + (aTo - aFrom) * t);
                }
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (tabAnim == animation) {
                        tabAnim = null;
                        jumpFromTab = -1;
                        jumpToTab = -1;
                        dragPos = targetTab;
                        applyPagerPosition(dragPos, true);
                        tabBar.setDragPosition(dragPos);
                    }
                }
            });
        } else {
            ScrollView targetSv = scrollViews[targetTab];
            if (targetSv.getVisibility() != View.VISIBLE) {
                if (onTabPrepare != null) {
                    onTabPrepare.accept(targetTab);
                }
                targetSv.setVisibility(View.VISIBLE);
            }
            targetSv.setTranslationX((targetTab - startPos) * w * dir);

            anim = ValueAnimator.ofFloat(startPos, targetTab);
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
                        dragPos = targetTab;
                        applyPagerPosition(dragPos, true);
                        tabBar.setDragPosition(dragPos);
                    }
                }
            });
        }
        tabAnim = anim;
        ScrollView targetSv = scrollViews[targetTab];
        if (targetSv.isLayoutRequested() || targetSv.getWidth() <= 0) {
            final ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (pendingStartPreDraw == this) {
                        pendingStartPreDraw = null;
                    }
                    ViewTreeObserver vto = getViewTreeObserver();
                    if (vto != null && vto.isAlive()) {
                        vto.removeOnPreDrawListener(this);
                    }
                    if (tabAnim == anim && isAttachedToWindow()) {
                        anim.start();
                    }
                    return true;
                }
            };
            pendingStartPreDraw = listener;
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnPreDrawListener(listener);
            } else {
                pendingStartPreDraw = null;
                anim.start();
            }
        } else {
            anim.start();
        }
    }

    private void cancelTabAnim() {
        if (pendingStartPreDraw != null) {
            ViewTreeObserver.OnPreDrawListener l = pendingStartPreDraw;
            pendingStartPreDraw = null;
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.removeOnPreDrawListener(l);
            }
        }
        if (tabAnim != null) {
            ValueAnimator a = tabAnim;
            tabAnim = null;
            a.cancel();
        }
        if (jumpFromTab >= 0) {
            jumpFromTab = -1;
            jumpToTab = -1;
            dragPos = currentTab;
            applyPagerPosition(dragPos, true);
        }
    }

    private void updateHairlineAlpha(float nextAlpha) {
        if (hairline != null && Math.abs(hairline.getAlpha() - nextAlpha) > 0.004f) {
            hairline.setAlpha(nextAlpha);
        }
    }

    private void applyPagerPosition(float pos, boolean settled) {
        int w = getWidth();
        float dir = owner.isRtl() ? -1f : 1f;
        for (int i = 0; i < scrollViews.length; i++) {
            ScrollView sv = scrollViews[i];
            if (settled) {
                int wantVis = (i == currentTab) ? View.VISIBLE : View.GONE;
                if (sv.getVisibility() != wantVis) {
                    if (wantVis == View.VISIBLE && onTabPrepare != null) {
                        onTabPrepare.accept(i);
                    }
                    sv.setVisibility(wantVis);
                }
                sv.setTranslationX(0f);
            } else {
                boolean near = isTabVisibleDuringDrag(i, pos);
                int wantVis = near ? View.VISIBLE : View.GONE;
                if (sv.getVisibility() != wantVis) {
                    if (wantVis == View.VISIBLE && onTabPrepare != null) {
                        onTabPrepare.accept(i);
                    }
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
            updateHairlineAlpha(aLo + (aHi - aLo) * frac);
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (!swiping && tabAnim == null && jumpFromTab < 0) {
            applyPagerPosition(dragPos, true);
        }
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
