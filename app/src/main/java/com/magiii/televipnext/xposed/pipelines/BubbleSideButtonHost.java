package com.magiii.televipnext.xposed.pipelines;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Single Source of Truth runtime orchestrator for all floating {@code 32dp} side buttons
 * rendered beside Telegram {@code ChatMessageCell} bubbles.
 *
 * <p>Features register a lightweight {@link BubbleSideButton.Action} via
 * {@link MessageBubblePipeline#registerSideButton(BubbleSideButton.Action)} instead of
 * managing separate overlays, cell accessors, geometry math, or touch state machines.</p>
 */
final class BubbleSideButtonHost {

    private static final float BUTTON_SIZE_DP = 32f;
    private static final float ICON_SIZE_DP = 19f;
    private static final float H_GAP_DP = 6f;
    private static final float V_GAP_DP = 6f;
    private static final float EDGE_PAD_DP = 4f;
    private static final float MIN_BUBBLE_WIDTH_DP = 36f;
    private static final float MIN_BUBBLE_HEIGHT_DP = 20f;
    private static final float HIT_EXTRA_SLOP_DP = 5f;

    private static final Object LOCK = new Object();
    private static volatile List<BubbleSideButton.Action> ACTIONS = Collections.emptyList();
    private static volatile boolean pipelineRegistered = false;

    // UI-thread-only per-cell state and reusable scratch resources
    private static final WeakHashMap<View, CellState> CELL_STATES = new WeakHashMap<>();
    private static DrawResources drawResources;

    private static final MessageBubblePipeline.CellRenderInterceptor RENDER_INTERCEPTOR =
            new MessageBubblePipeline.CellRenderInterceptor() {
                @Override
                public void onAfterExternalDraw(View cell) {
                    BubbleSideButtonHost.onAfterExternalDraw(cell);
                }

                @Override
                public Boolean onTouchEvent(View cell, MotionEvent ev) {
                    return BubbleSideButtonHost.onTouchEvent(cell, ev);
                }
            };

    private BubbleSideButtonHost() {}

    static void register(BubbleSideButton.Action action) {
        if (action == null || action.getId() == null || action.getId().trim().isEmpty()) {
            return;
        }
        synchronized (LOCK) {
            ACTIONS = BubbleSideButton.upsertSortedActions(ACTIONS, action);
        }
        ensurePipelineRegistered();
    }

    private static void ensurePipelineRegistered() {
        if (pipelineRegistered) return;
        synchronized (LOCK) {
            if (pipelineRegistered) return;
            pipelineRegistered = true;
            MessageBubblePipeline.registerCellBindObserver(BubbleSideButtonHost::onMessageBound);
            MessageBubblePipeline.registerOverlayDecorator(BubbleSideButtonHost::onDrawOverlays);
            MessageBubblePipeline.registerRenderInterceptor(RENDER_INTERCEPTOR);
            MessageBubblePipeline.ensureSideButtonDrawHook();
        }
    }

    private static void onMessageBound(View cell, Object rawMsgObj) {
        if (cell == null) return;
        CellState st = CELL_STATES.get(cell);
        if (st == null) return;
        cancelPendingLongPress(cell, st);
        st.resetTouch();
        if (st.lastMsgObj != rawMsgObj) {
            st.clearRenderedSlots();
            st.lastMsgObj = rawMsgObj;
            st.lastSyncHeight = -1;
            st.hasObservedSide = false;
            st.lastObservedSideVisible = false;
        }
    }

    private static void onAfterExternalDraw(View cell) {
        if (cell == null || ACTIONS.isEmpty()) return;
        CellState st = CELL_STATES.get(cell);
        if (st == null || !st.hasObservedSide || st.slotCount == 0) return;

        float[] xy = res().sideXY;
        boolean visible = MessageBubbleReflect.readNativeSideButton(cell, xy);
        if (visible != st.lastObservedSideVisible
                || (visible && (Math.abs(xy[0] - st.lastObservedSideX) > 1f
                        || Math.abs(xy[1] - st.lastObservedSideY) > 1f))) {
            st.lastObservedSideVisible = visible;
            st.lastObservedSideX = xy[0];
            st.lastObservedSideY = xy[1];
            cell.postOnAnimation(cell::invalidate);
        }
    }

    private static void onDrawOverlays(View cell, Canvas canvas) {
        List<BubbleSideButton.Action> snapshot = ACTIONS;
        if (snapshot.isEmpty() || cell == null || canvas == null) return;
        if (MessageBubblePipeline.isOverlaysSuppressed(cell)) {
            clearCellSlots(cell);
            return;
        }

        DrawResources r = res();
        MessageBubbleReflect.getCellBackgroundBounds(cell, r.bgRect);
        Context ctx = cell.getContext();
        int w = cell.getWidth();
        int h = cell.getHeight();
        float minW = MessageBubblePipeline.dpf(ctx, MIN_BUBBLE_WIDTH_DP);
        float minH = MessageBubblePipeline.dpf(ctx, MIN_BUBBLE_HEIGHT_DP);
        if (w <= 0 || h <= 0
                || r.bgRect.right <= r.bgRect.left + minW
                || r.bgRect.bottom <= r.bgRect.top + minH) {
            clearCellSlots(cell);
            return;
        }

        Object rawMsgObj = MessageBubblePipeline.getCellMessageObject(cell);
        if (rawMsgObj == null) {
            clearCellSlots(cell);
            return;
        }

        r.visibleActions.clear();
        r.visibleStates.clear();
        for (int i = 0, n = snapshot.size(); i < n; i++) {
            BubbleSideButton.Action action = snapshot.get(i);
            try {
                BubbleSideButton.ButtonState state = action.evaluate(cell, rawMsgObj);
                if (state != null) {
                    r.visibleActions.add(action);
                    r.visibleStates.add(state);
                }
            } catch (Throwable ignored) {}
        }
        int count = r.visibleActions.size();
        if (count == 0) {
            clearCellSlots(cell);
            return;
        }

        boolean sideVisible = MessageBubbleReflect.readNativeSideButton(cell, r.sideXY);
        float sideX = r.sideXY[0];
        float sideY = r.sideXY[1];
        boolean isOutgoing = MessageBubbleReflect.isMessageOutgoing(rawMsgObj);

        boolean isRtl = cell.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        BubbleSideButton.SlotLayout[] layouts = BubbleSideButton.computeStackedLayouts(
                count,
                w, h,
                r.bgRect.left, r.bgRect.top, r.bgRect.right, r.bgRect.bottom,
                isOutgoing,
                sideVisible, sideX, sideY,
                MessageBubblePipeline.dpf(ctx, BUTTON_SIZE_DP),
                MessageBubblePipeline.dpf(ctx, H_GAP_DP),
                MessageBubblePipeline.dpf(ctx, V_GAP_DP),
                MessageBubblePipeline.dpf(ctx, EDGE_PAD_DP),
                minW, minH,
                isRtl);

        CellState st = getOrCreateCellState(cell);
        st.lastMsgObj = rawMsgObj;
        st.hasObservedSide = true;
        st.lastObservedSideVisible = sideVisible;
        st.lastObservedSideX = sideX;
        st.lastObservedSideY = sideY;
        if (st.lastSyncHeight != h) {
            boolean hadPreviousHeight = st.lastSyncHeight > 0;
            st.lastSyncHeight = h;
            if (hadPreviousHeight && sideVisible) {
                cell.postOnAnimation(cell::invalidate);
            }
        }

        boolean light = MessageBubblePipeline.isLightThemeSafe();
        Paint nativeActionPaint = null;
        Paint nativePressedPaint = null;
        boolean nativePaintScanned = false;
        boolean nativePressedScanned = false;
        float iconSizePx = MessageBubblePipeline.dpf(ctx, ICON_SIZE_DP);
        boolean anyLoading = false;

        st.clearRenderedSlots();
        for (int i = 0; i < count; i++) {
            BubbleSideButton.SlotLayout layout = layouts[i];
            if (layout == null || !layout.visible) continue;

            BubbleSideButton.Action action = r.visibleActions.get(i);
            BubbleSideButton.ButtonState state = r.visibleStates.get(i);
            boolean pressed = st.trackingTouch && !st.movedOutOfSlop && st.touchedAction == action;

            if (pressed) {
                canvas.save();
                canvas.scale(0.90f, 0.90f, layout.cx, layout.cy);
            }

            if (state.active) {
                int accent = MessageBubblePipeline.getThemeAccentColorSafe(light);
                int activeBg = (accent & 0x00FFFFFF) | ((pressed ? 242 : 218) << 24);
                r.bgPaint.setColor(activeBg);
                canvas.drawCircle(layout.cx, layout.cy, layout.radius, r.bgPaint);
            } else {
                Paint chosenPaint = null;
                if (!layout.insideBubble) {
                    if (pressed) {
                        if (!nativePressedScanned) {
                            nativePressedScanned = true;
                            nativePressedPaint = MessageBubblePipeline.getCellThemedPaint(
                                    cell, "paintChatActionBackgroundSelected");
                        }
                        if (nativePressedPaint != null && nativePressedPaint.getAlpha() > 16) {
                            chosenPaint = nativePressedPaint;
                        }
                    }
                    if (chosenPaint == null) {
                        if (!nativePaintScanned) {
                            nativePaintScanned = true;
                            nativeActionPaint = MessageBubblePipeline.getCellThemedPaint(
                                    cell, "paintChatActionBackground");
                        }
                        if (nativeActionPaint != null && nativeActionPaint.getAlpha() > 16) {
                            chosenPaint = nativeActionPaint;
                        }
                    }
                }
                if (chosenPaint != null) {
                    canvas.drawCircle(layout.cx, layout.cy, layout.radius, chosenPaint);
                    if (pressed && chosenPaint == nativeActionPaint) {
                        r.bgPaint.setColor(Color.argb(46, 0, 0, 0));
                        canvas.drawCircle(layout.cx, layout.cy, layout.radius, r.bgPaint);
                    }
                } else {
                    int alpha = layout.insideBubble
                            ? (pressed ? 168 : 128)
                            : (light ? (pressed ? 104 : 66) : (pressed ? 144 : 104));
                    r.bgPaint.setColor(Color.argb(alpha, 0, 0, 0));
                    canvas.drawCircle(layout.cx, layout.cy, layout.radius, r.bgPaint);
                }
            }

            if (state.loading) {
                float strokeW = Math.max(1.8f, MessageBubblePipeline.dpf(ctx, 1.85f));
                r.pulsePaint.setColor(Color.WHITE);
                r.pulsePaint.setStrokeWidth(strokeW);
                float inset = strokeW * 0.5f + MessageBubblePipeline.dpf(ctx, 1.4f);
                r.arcRect.set(
                        layout.cx - layout.radius + inset,
                        layout.cy - layout.radius + inset,
                        layout.cx + layout.radius - inset,
                        layout.cy + layout.radius - inset);
                float startAngle = ((SystemClock.uptimeMillis() % 850L) / 850f) * 360f;
                canvas.drawArc(r.arcRect, startAngle, 150f, false, r.pulsePaint);
                anyLoading = true;
            }

            try {
                action.drawIcon(ctx, canvas, layout.cx, layout.cy, iconSizePx, state);
            } catch (Throwable ignored) {}

            if (pressed) {
                canvas.restore();
            }

            st.addRenderedSlot(layout, action);
        }

        if (anyLoading) {
            cell.postInvalidateOnAnimation();
        }
    }

    private static Boolean onTouchEvent(View cell, MotionEvent ev) {
        if (cell == null || ev == null || ACTIONS.isEmpty()) return null;
        if (MessageBubblePipeline.isOverlaysSuppressed(cell)) {
            cancelTouchIfTracking(cell);
            return null;
        }

        CellState st = CELL_STATES.get(cell);
        int action = ev.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            if (st == null || st.slotCount == 0) {
                return null;
            }
            float slopPad = MessageBubblePipeline.dpf(cell.getContext(), HIT_EXTRA_SLOP_DP);
            float x = ev.getX();
            float y = ev.getY();
            int hitIdx = -1;
            float bestDistSq = Float.MAX_VALUE;
            for (int i = 0; i < st.slotCount; i++) {
                BubbleSideButton.SlotLayout slot = st.slotLayouts[i];
                if (slot == null || !slot.visible) continue;
                float hitR = slot.radius + slopPad;
                float dx = x - slot.cx;
                float dy = y - slot.cy;
                float distSq = dx * dx + dy * dy;
                if (distSq <= hitR * hitR && distSq < bestDistSq) {
                    bestDistSq = distSq;
                    hitIdx = i;
                }
            }
            if (hitIdx < 0) {
                return null;
            }

            BubbleSideButton.Action hitAction = st.slotActions[hitIdx];
            if (hitAction == null) {
                return null;
            }

            cancelPendingLongPress(cell, st);
            st.trackingTouch = true;
            st.longPressFired = false;
            st.movedOutOfSlop = false;
            st.downX = x;
            st.downY = y;
            st.touchedAction = hitAction;
            cell.invalidate();

            Object boundMsg = MessageBubblePipeline.getCellMessageObject(cell);
            Object fallbackMsg = st.lastMsgObj;
            int holdMs = 0;
            try {
                holdMs = hitAction.getLongPressTimeoutMs(cell, boundMsg != null ? boundMsg : fallbackMsg);
            } catch (Throwable ignored) {}

            if (holdMs > 0) {
                Runnable lp = () -> {
                    if (!st.trackingTouch || st.longPressFired || st.movedOutOfSlop
                            || st.touchedAction != hitAction) {
                        return;
                    }
                    st.longPressFired = true;
                    st.pendingLongPress = null;
                    try {
                        cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    } catch (Throwable ignored) {}
                    Object curMsg = MessageBubblePipeline.getCellMessageObject(cell);
                    try {
                        hitAction.onLongPress(cell, curMsg != null ? curMsg : (boundMsg != null ? boundMsg : fallbackMsg));
                    } catch (Throwable ignored) {}
                };
                st.pendingLongPress = lp;
                cell.postDelayed(lp, holdMs);
            }
            return Boolean.TRUE;
        }

        if (st == null || !st.trackingTouch) {
            return null;
        }

        if (action == MotionEvent.ACTION_MOVE) {
            if (!st.movedOutOfSlop) {
                int slop = ViewConfiguration.get(cell.getContext()).getScaledTouchSlop();
                float dx = ev.getX() - st.downX;
                float dy = ev.getY() - st.downY;
                if (dx * dx + dy * dy > slop * slop) {
                    cancelPendingLongPress(cell, st);
                    if (!st.longPressFired) {
                        st.resetTouch();
                        cell.invalidate();
                        return null;
                    }
                    st.movedOutOfSlop = true;
                    cell.invalidate();
                }
            }
            return Boolean.TRUE;
        }

        if (action == MotionEvent.ACTION_UP) {
            cancelPendingLongPress(cell, st);
            boolean shouldTap = !st.longPressFired && !st.movedOutOfSlop;
            BubbleSideButton.Action tappedAction = st.touchedAction;
            Object fallbackMsg = st.lastMsgObj;
            st.resetTouch();
            cell.invalidate();
            if (shouldTap && tappedAction != null) {
                try {
                    cell.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                } catch (Throwable ignored) {}
                Object curMsg = MessageBubblePipeline.getCellMessageObject(cell);
                try {
                    tappedAction.onTap(cell, curMsg != null ? curMsg : fallbackMsg);
                } catch (Throwable ignored) {}
            }
            return Boolean.TRUE;
        }

        if (action == MotionEvent.ACTION_CANCEL) {
            cancelPendingLongPress(cell, st);
            st.resetTouch();
            cell.invalidate();
            return Boolean.TRUE;
        }

        return Boolean.TRUE;
    }

    private static void cancelTouchIfTracking(View cell) {
        CellState st = CELL_STATES.get(cell);
        if (st != null && st.trackingTouch) {
            cancelPendingLongPress(cell, st);
            st.resetTouch();
            cell.invalidate();
        }
    }

    private static void cancelPendingLongPress(View cell, CellState st) {
        if (st != null && st.pendingLongPress != null) {
            cell.removeCallbacks(st.pendingLongPress);
            st.pendingLongPress = null;
        }
    }

    private static CellState getOrCreateCellState(View cell) {
        CellState st = CELL_STATES.get(cell);
        if (st == null) {
            st = new CellState();
            CELL_STATES.put(cell, st);
        }
        return st;
    }

    private static void clearCellSlots(View cell) {
        CellState st = CELL_STATES.get(cell);
        if (st != null) {
            st.clearRenderedSlots();
        }
    }

    private static DrawResources res() {
        DrawResources r = drawResources;
        if (r == null) {
            r = new DrawResources();
            drawResources = r;
        }
        return r;
    }

    private static final class DrawResources {
        final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint pulsePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF arcRect = new RectF();
        final Rect bgRect = new Rect();
        final float[] sideXY = new float[2];
        final List<BubbleSideButton.Action> visibleActions = new ArrayList<>(4);
        final List<BubbleSideButton.ButtonState> visibleStates = new ArrayList<>(4);

        DrawResources() {
            bgPaint.setStyle(Paint.Style.FILL);
            pulsePaint.setStyle(Paint.Style.STROKE);
            pulsePaint.setStrokeCap(Paint.Cap.ROUND);
        }
    }

    private static final class CellState {
        int slotCount;
        BubbleSideButton.SlotLayout[] slotLayouts = new BubbleSideButton.SlotLayout[4];
        BubbleSideButton.Action[] slotActions = new BubbleSideButton.Action[4];

        Object lastMsgObj;
        int lastSyncHeight = -1;
        boolean hasObservedSide;
        boolean lastObservedSideVisible;
        float lastObservedSideX;
        float lastObservedSideY;

        boolean trackingTouch;
        boolean longPressFired;
        boolean movedOutOfSlop;
        float downX;
        float downY;
        BubbleSideButton.Action touchedAction;
        Runnable pendingLongPress;

        void clearRenderedSlots() {
            if (slotCount > 0) {
                Arrays.fill(slotLayouts, 0, slotCount, null);
                Arrays.fill(slotActions, 0, slotCount, null);
                slotCount = 0;
            }
        }

        void addRenderedSlot(BubbleSideButton.SlotLayout layout, BubbleSideButton.Action action) {
            if (slotCount >= slotLayouts.length) {
                int nextCap = slotLayouts.length * 2;
                slotLayouts = Arrays.copyOf(slotLayouts, nextCap);
                slotActions = Arrays.copyOf(slotActions, nextCap);
            }
            slotLayouts[slotCount] = layout;
            slotActions[slotCount] = action;
            slotCount++;
        }

        void resetTouch() {
            trackingTouch = false;
            longPressFired = false;
            movedOutOfSlop = false;
            touchedAction = null;
            pendingLongPress = null;
        }
    }
}
