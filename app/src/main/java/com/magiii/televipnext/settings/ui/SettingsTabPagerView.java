package com.magiii.televipnext.settings.ui;

import android.content.Context;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiDesign;

/**
 * Spring-driven 4-tab horizontal pager extracted from {@link SettingsActivity}, with full
 * RTL page alignment, RTL leading-edge back-gesture pass-through, nested horizontal scroll
 * awareness, and zero layout-pass mutations.
 */
final class SettingsTabPagerView extends FrameLayout implements Choreographer.FrameCallback {

    interface Host {
        int getTabCount();
        int getCurrentTab();
        void setCurrentTab(int tab);
        UiDesign.TabBar getTabBar();
        boolean isRtl();
        void ensureTabBuilt(int tab);
    }

    private static final float SPRING_OMEGA = 14.5f;

    private final Host host;
    private final float edgeBackWidth;
    private final int touchSlop;
    private float pagerPos;
    private float downX;
    private float downY;
    private float dragAnchorX;
    private float dragStartPos;
    private int dragStartTab;
    private boolean isHorizontalDrag;
    private boolean lockedVertical;
    private VelocityTracker velocityTracker;

    private boolean springRunning;
    private long springStartNanos;
    private float springStartOffset;
    private float springStartVel;
    private int springTarget;
    private boolean directJumpActive;
    private int directJumpFrom;
    private int directJumpTo;

    SettingsTabPagerView(Context ctx, Host host) {
        super(ctx);
        this.host = host;
        this.pagerPos = host.getCurrentTab();
        this.edgeBackWidth = AndroidHelpers.dp(ctx, 32);
        this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
    }

    void jumpToTab(int tab) {
        int maxIdx = Math.max(0, host.getTabCount() - 1);
        int clamped = Math.max(0, Math.min(maxIdx, tab));
        cancelSpring();
        host.ensureTabBuilt(clamped);
        host.setCurrentTab(clamped);
        applyOffset(clamped, true);
        UiDesign.TabBar tabBar = host.getTabBar();
        if (tabBar != null) {
            tabBar.setSelectedTab(clamped, false);
        }
    }

    void springToTab(int target, float initialVelPagesPerSec) {
        int maxIdx = Math.max(0, host.getTabCount() - 1);
        int clamped = Math.max(0, Math.min(maxIdx, target));
        cancelSpring();
        host.ensureTabBuilt(clamped);
        host.setCurrentTab(clamped);
        springTarget = clamped;
        int roundedFrom = Math.max(0, Math.min(maxIdx, Math.round(pagerPos)));
        if (Math.abs(pagerPos - clamped) > 1.05f && Math.abs(initialVelPagesPerSec) < 0.01f) {
            host.ensureTabBuilt(roundedFrom);
            directJumpActive = true;
            directJumpFrom = roundedFrom;
            directJumpTo = clamped;
            springStartOffset = (roundedFrom < clamped) ? -1f : 1f;
        } else {
            directJumpActive = false;
            springStartOffset = pagerPos - clamped;
        }
        springStartVel = Math.max(-6.5f, Math.min(6.5f, initialVelPagesPerSec));
        if (Math.abs(springStartOffset) < 0.001f && Math.abs(springStartVel) < 0.01f) {
            directJumpActive = false;
            applyOffset(clamped, true);
            UiDesign.TabBar tabBar = host.getTabBar();
            if (tabBar != null) {
                tabBar.setSelectedTab(clamped, false);
            }
            return;
        }
        if (directJumpActive) {
            positionPages(pagerPos, true);
        } else if (clamped >= 0 && clamped < getChildCount()) {
            View targetPage = getChildAt(clamped);
            if (targetPage != null && targetPage.getVisibility() != View.VISIBLE) {
                targetPage.setVisibility(View.VISIBLE);
            }
        }
        springStartNanos = System.nanoTime();
        springRunning = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    void cancelSpring() {
        directJumpActive = false;
        if (springRunning) {
            springRunning = false;
            Choreographer.getInstance().removeFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!springRunning) return;
        float t = Math.max(0f, (frameTimeNanos - springStartNanos) * 1e-9f);
        float exp = (float) Math.exp(-SPRING_OMEGA * t);
        float a = springStartVel + SPRING_OMEGA * springStartOffset;
        float x = (springStartOffset + a * t) * exp;
        float v = (springStartVel - SPRING_OMEGA * a * t) * exp;

        if ((Math.abs(x) < 0.0008f && Math.abs(v) < 0.01f) || t >= 0.8f) {
            springRunning = false;
            directJumpActive = false;
            applyOffset(springTarget, true);
            UiDesign.TabBar tabBar = host.getTabBar();
            if (tabBar != null) {
                tabBar.setSelectedTab(springTarget, false);
            }
            return;
        }

        applyOffset(springTarget + x, true);
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void applyOffset(float pos, boolean syncTabBar) {
        pagerPos = pos;
        positionPages(pos);
        if (syncTabBar) {
            UiDesign.TabBar tabBar = host.getTabBar();
            if (tabBar != null) {
                if (directJumpActive) {
                    float progress = 1f - Math.min(1f, Math.abs(pos - directJumpTo));
                    tabBar.setDragPosition(directJumpFrom + (directJumpTo - directJumpFrom) * progress);
                } else {
                    tabBar.setDragPosition(pos);
                }
            }
        }
    }

    private void positionPages(float pos) {
        positionPages(pos, true);
    }

    private void positionPages(float pos, boolean updateVisibility) {
        int count = getChildCount();
        int w = getWidth();
        if (w <= 0) {
            if (updateVisibility && count > 0) {
                int active = Math.max(0, Math.min(count - 1, Math.round(pos)));
                for (int i = 0; i < count; i++) {
                    View page = getChildAt(i);
                    int vis = (i == active) ? View.VISIBLE : View.GONE;
                    if (page.getVisibility() != vis) {
                        page.setVisibility(vis);
                    }
                }
            }
            return;
        }
        float dir = host.isRtl() ? -1f : 1f;
        if (directJumpActive) {
            float x = pos - directJumpTo;
            float fromShift = directJumpFrom < directJumpTo ? -1f : 1f;
            for (int i = 0; i < count; i++) {
                View page = getChildAt(i);
                if (i == directJumpTo) {
                    page.setTranslationX((-x) * w * dir);
                    if (updateVisibility && page.getVisibility() != View.VISIBLE) page.setVisibility(View.VISIBLE);
                } else if (i == directJumpFrom) {
                    page.setTranslationX((-x + fromShift) * w * dir);
                    if (updateVisibility && page.getVisibility() != View.VISIBLE) page.setVisibility(View.VISIBLE);
                } else {
                    page.setTranslationX((i - directJumpTo) * w * dir);
                    if (updateVisibility && page.getVisibility() != View.GONE) page.setVisibility(View.GONE);
                }
            }
            return;
        }
        for (int i = 0; i < count; i++) {
            View page = getChildAt(i);
            float diff = i - pos;
            page.setTranslationX(diff * w * dir);
            if (updateVisibility) {
                int vis = Math.abs(diff) < 0.999f ? View.VISIBLE : View.GONE;
                if (page.getVisibility() != vis) {
                    page.setVisibility(vis);
                }
            }
        }
    }

    private boolean isBackEdgeGesture(float dx) {
        int w = getWidth();
        if (host.isRtl() && w > 0) {
            return downX >= (w - edgeBackWidth) && dx < 0;
        }
        return downX <= edgeBackWidth && dx > 0;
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
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // Position pages only — never mutate visibility or tabBar layout during onLayout().
        positionPages(pagerPos, false);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelSpring();
        recycleTracker();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ev.getX();
            downY = ev.getY();
            isHorizontalDrag = false;
            lockedVertical = false;
            recycleTracker();
            velocityTracker = VelocityTracker.obtain();
            velocityTracker.addMovement(ev);
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (velocityTracker != null) velocityTracker.addMovement(ev);
            if (!lockedVertical && !isHorizontalDrag) {
                float x = ev.getX();
                float y = ev.getY();
                float dx = x - downX;
                float dy = y - downY;
                if (isBackEdgeGesture(dx)) {
                    lockedVertical = true;
                    return false;
                }
                if (Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                    lockedVertical = true;
                } else if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                    int activeIdx = Math.max(0, Math.min(getChildCount() - 1, Math.round(pagerPos)));
                    View activePage = activeIdx < getChildCount() ? getChildAt(activeIdx) : null;
                    if (activePage != null && canDescendantScrollHorizontally(activePage, (int) -dx, x, y)) {
                        lockedVertical = true;
                        return false;
                    }
                    cancelSpring();
                    isHorizontalDrag = true;
                    dragAnchorX = x;
                    dragStartPos = pagerPos;
                    dragStartTab = Math.max(0, Math.min(host.getTabCount() - 1, Math.round(pagerPos)));
                    if (dragStartTab > 0) host.ensureTabBuilt(dragStartTab - 1);
                    if (dragStartTab + 1 < host.getTabCount()) host.ensureTabBuilt(dragStartTab + 1);
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    return true;
                }
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            isHorizontalDrag = false;
            lockedVertical = false;
            recycleTracker();
        }
        return isHorizontalDrag;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain();
        }
        velocityTracker.addMovement(ev);

        int action = ev.getActionMasked();
        int tabCount = host.getTabCount();
        float dir = host.isRtl() ? -1f : 1f;
        if (action == MotionEvent.ACTION_DOWN) {
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = ev.getX() - downX;
            float dy = ev.getY() - downY;
            if (!isHorizontalDrag && !lockedVertical) {
                if (isBackEdgeGesture(dx)) {
                    lockedVertical = true;
                } else if (Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                    lockedVertical = true;
                } else if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                    cancelSpring();
                    isHorizontalDrag = true;
                    dragAnchorX = ev.getX();
                    dragStartPos = pagerPos;
                    dragStartTab = Math.max(0, Math.min(tabCount - 1, Math.round(pagerPos)));
                    if (dragStartTab > 0) host.ensureTabBuilt(dragStartTab - 1);
                    if (dragStartTab + 1 < tabCount) host.ensureTabBuilt(dragStartTab + 1);
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
            }
            if (isHorizontalDrag) {
                float w = Math.max(1f, getWidth());
                float rawPos = dragStartPos - ((ev.getX() - dragAnchorX) / w) * dir;
                float max = Math.max(0, tabCount - 1);
                if (rawPos < 0f) {
                    float over = -rawPos;
                    rawPos = -(over / (1f + over * 3.5f)) * 0.45f;
                } else if (rawPos > max) {
                    float over = rawPos - max;
                    rawPos = max + (over / (1f + over * 3.5f)) * 0.45f;
                }
                applyOffset(rawPos, true);
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (isHorizontalDrag) {
                velocityTracker.computeCurrentVelocity(1000);
                float vx = velocityTracker.getXVelocity();
                recycleTracker();
                isHorizontalDrag = false;
                lockedVertical = false;

                float w = Math.max(1f, getWidth());
                float velPagesPerSec = (-vx / w) * dir;
                float projected = pagerPos + velPagesPerSec * 0.14f;
                int minTab = Math.max(0, dragStartTab - 1);
                int maxTab = Math.min(Math.max(0, tabCount - 1), dragStartTab + 1);
                int target = action == MotionEvent.ACTION_UP
                        ? Math.max(minTab, Math.min(maxTab, Math.round(projected)))
                        : dragStartTab;
                springToTab(target, velPagesPerSec);
                return true;
            }
            isHorizontalDrag = false;
            lockedVertical = false;
            recycleTracker();
        }
        return true;
    }
}
