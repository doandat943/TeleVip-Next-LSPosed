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
import android.view.SoundEffectConstants;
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
 * <p>Renders directly after {@code ChatMessageCell#drawOutboundsContent} (once Telegram's own
 * {@code drawSideButton} and {@code drawSummarizeButton} have already computed and drawn for the
 * current frame on the translated, unclipped parent canvas), uses Telegram's native
 * {@code applyServiceShaderMatrix()} + {@code paintChatActionBackground}
 * + {@code chat_actionBackgroundGradientDarkenPaint} pipeline, and restricts album side buttons
 * to the exact same bottom-outer corner anchor cell as Telegram's native Forward button.</p>
 */
final class BubbleSideButtonHost {

    private static final float BUTTON_SIZE_DP = 32f;
    private static final float ICON_SIZE_DP = 19f;
    private static final float H_GAP_DP = 8f;
    private static final float V_GAP_DP = 6f;
    private static final float EDGE_PAD_DP = 4f;
    private static final float MIN_BUBBLE_WIDTH_DP = 36f;
    private static final float MIN_BUBBLE_HEIGHT_DP = 20f;
    private static final float HIT_EXTRA_SLOP_DP = 5f;
    private static final float COMMENT_SIDE_HEIGHT_DP = 50f;
    private static final float SPONSORED_DUAL_HEIGHT_DP = 64f;

    private static final int DRAW_SIDE_COMMENT = 3;
    private static final int DRAW_SIDE_SPONSORED_CLOSE = 4;
    private static final int DRAW_SIDE2_SPONSORED_MORE = 5;

    private static final Object LOCK = new Object();
    private static volatile List<BubbleSideButton.Action> ACTIONS = Collections.emptyList();
    private static volatile boolean pipelineRegistered = false;

    // UI-thread-only per-cell state and reusable scratch resources
    private static final WeakHashMap<View, CellState> CELL_STATES = new WeakHashMap<>();
    private static DrawResources drawResources;

    private BubbleSideButtonHost() {}

    static boolean hasRegisteredActions() {
        return !ACTIONS.isEmpty();
    }

    static boolean hasAnyGloballyEnabledAction() {
        List<BubbleSideButton.Action> snapshot = ACTIONS;
        for (int i = 0, n = snapshot.size(); i < n; i++) {
            try {
                if (snapshot.get(i).isGloballyEnabled()) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    static boolean hasVisibleActionForCell(View cell) {
        List<BubbleSideButton.Action> snapshot = ACTIONS;
        if (snapshot.isEmpty() || cell == null || !hasAnyGloballyEnabledAction()) return false;
        if (cell.getAlpha() != 1f || MessageBubblePipeline.isOverlaysSuppressed(cell)) return false;
        Object rawMsgObj = MessageBubblePipeline.getCellMessageObject(cell);
        if (rawMsgObj == null) return false;
        for (int i = 0, n = snapshot.size(); i < n; i++) {
            BubbleSideButton.Action action = snapshot.get(i);
            try {
                if (action.isGloballyEnabled() && action.evaluate(cell, rawMsgObj) != null) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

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
            MessageBubblePipeline.ensureSideButtonPipelineHooks();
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
        }
    }

    static void onAfterCellDraw(View cell, Canvas canvas) {
        List<BubbleSideButton.Action> snapshot = ACTIONS;
        if (snapshot.isEmpty() || cell == null || canvas == null) return;
        if (!hasAnyGloballyEnabledAction()) {
            clearCellSlots(cell);
            return;
        }
        if (MessageBubblePipeline.isOverlaysSuppressed(cell)) {
            clearCellSlots(cell);
            return;
        }

        Object rawMsgObj = MessageBubblePipeline.getCellMessageObject(cell);
        if (rawMsgObj == null) {
            clearCellSlots(cell);
            return;
        }

        DrawResources r = res();
        r.visibleActions.clear();
        r.visibleStates.clear();
        for (int i = 0, n = snapshot.size(); i < n; i++) {
            BubbleSideButton.Action action = snapshot.get(i);
            try {
                if (!action.isGloballyEnabled()) continue;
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

        MessageBubbleReflect.readNativeSideButtonInfo(cell, r.sideInfo);
        if (r.sideInfo.hideByQuickShare) {
            clearCellSlots(cell);
            return;
        }

        boolean isOutgoing = MessageBubbleReflect.isMessageOutgoing(rawMsgObj);
        if (!BubbleSideButton.isGroupSideButtonAnchor(
                r.sideInfo.inGroup,
                r.sideInfo.groupIsDocuments,
                r.sideInfo.positionFlags,
                r.sideInfo.positionLast,
                isOutgoing)) {
            clearCellSlots(cell);
            return;
        }

        MessageBubbleReflect.getCellBackgroundBounds(cell, r.bgRect);
        Context ctx = cell.getContext();
        int w = cell.getWidth();
        float padTop = MessageBubbleReflect.getPaddingTopAnimated(cell);
        int h = Math.max(0, cell.getHeight() - Math.round(padTop));
        float minW = MessageBubblePipeline.dpf(ctx, MIN_BUBBLE_WIDTH_DP);
        float minH = MessageBubblePipeline.dpf(ctx, MIN_BUBBLE_HEIGHT_DP);
        if (w <= 0 || h <= 0
                || r.bgRect.right <= r.bgRect.left + minW
                || r.bgRect.bottom <= r.bgRect.top + minH) {
            clearCellSlots(cell);
            return;
        }

        float btnSizePx = MessageBubblePipeline.dpf(ctx, BUTTON_SIZE_DP);
        float nativeHeightPx = resolveNativeHeightPx(ctx, r.sideInfo, btnSizePx);
        boolean isRtl = cell.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        CellState st = getOrCreateCellState(cell);
        st.lastMsgObj = rawMsgObj;
        BubbleSideButton.SlotLayout[] layouts;
        if (st.matchesGeometry(
                count, w, h,
                r.bgRect.left, r.bgRect.top, r.bgRect.right, r.bgRect.bottom,
                isOutgoing,
                r.sideInfo.nativeVisible,
                r.sideInfo.sideStartX,
                r.sideInfo.sideStartY,
                nativeHeightPx,
                r.sideInfo.summarizeVisible,
                r.sideInfo.summarizeX,
                r.sideInfo.summarizeY,
                btnSizePx,
                isRtl)) {
            layouts = st.cachedLayouts;
        } else {
            layouts = BubbleSideButton.computeStackedLayouts(
                    count,
                    w, h,
                    r.bgRect.left, r.bgRect.top, r.bgRect.right, r.bgRect.bottom,
                    isOutgoing,
                    r.sideInfo.nativeVisible,
                    r.sideInfo.sideStartX,
                    r.sideInfo.sideStartY,
                    nativeHeightPx,
                    r.sideInfo.summarizeVisible,
                    r.sideInfo.summarizeX,
                    r.sideInfo.summarizeY,
                    btnSizePx,
                    MessageBubblePipeline.dpf(ctx, H_GAP_DP),
                    MessageBubblePipeline.dpf(ctx, V_GAP_DP),
                    MessageBubblePipeline.dpf(ctx, EDGE_PAD_DP),
                    minW, minH,
                    isRtl);
            st.storeGeometry(
                    count, w, h,
                    r.bgRect.left, r.bgRect.top, r.bgRect.right, r.bgRect.bottom,
                    isOutgoing,
                    r.sideInfo.nativeVisible,
                    r.sideInfo.sideStartX,
                    r.sideInfo.sideStartY,
                    nativeHeightPx,
                    r.sideInfo.summarizeVisible,
                    r.sideInfo.summarizeX,
                    r.sideInfo.summarizeY,
                    btnSizePx,
                    isRtl,
                    layouts);
        }

        boolean light = MessageBubblePipeline.isLightThemeSafe();
        Paint nativeActionPaint = null;
        Paint nativePressedPaint = null;
        Paint gradientDarkenPaint = null;
        boolean nativePaintScanned = false;
        boolean nativePressedScanned = false;
        boolean serviceShaderApplied = false;
        boolean gradientChecked = false;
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
                    canvas.scale(0.94f, 0.94f, layout.cx, layout.cy);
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
                        if (!serviceShaderApplied) {
                            serviceShaderApplied = true;
                            MessageBubbleReflect.applyServiceShaderMatrix(cell);
                        }
                        canvas.drawCircle(layout.cx, layout.cy, layout.radius, chosenPaint);
                        if (!gradientChecked) {
                            gradientChecked = true;
                            if (MessageBubbleReflect.hasGradientService(cell)) {
                                gradientDarkenPaint = MessageBubbleReflect.getChatActionGradientDarkenPaint();
                            }
                        }
                        if (gradientDarkenPaint != null) {
                            canvas.drawCircle(layout.cx, layout.cy, layout.radius, gradientDarkenPaint);
                        }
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

                float slotIconSizePx = (btnSizePx > 0f)
                        ? iconSizePx * ((layout.radius * 2f) / btnSizePx)
                        : iconSizePx;
                try {
                    action.drawIcon(ctx, canvas, layout.cx, layout.cy, slotIconSizePx, state);
                } catch (Throwable ignored) {}

                if (pressed) {
                    canvas.restore();
                }

            st.addRenderedSlot(layout, action);
        }

        if (anyLoading) {
            MessageBubblePipeline.postInvalidateCellWithParentOnAnimation(cell);
        }
    }

    private static float resolveNativeHeightPx(
            Context ctx, MessageBubbleReflect.NativeSideButtonInfo info, float btnSizePx) {
        if (info.drawSideType == DRAW_SIDE_SPONSORED_CLOSE
                && info.drawSideType2 == DRAW_SIDE2_SPONSORED_MORE) {
            return MessageBubblePipeline.dpf(ctx, SPONSORED_DUAL_HEIGHT_DP);
        }
        if (info.drawSideType == DRAW_SIDE_COMMENT) {
            return MessageBubblePipeline.dpf(ctx, COMMENT_SIDE_HEIGHT_DP);
        }
        return btnSizePx;
    }

    static Boolean onTouchEvent(View cell, MotionEvent ev) {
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
            Object boundMsg = MessageBubblePipeline.getCellMessageObject(cell);
            if (boundMsg == null || st.lastMsgObj != boundMsg) {
                return null;
            }
            float slopPad = MessageBubblePipeline.dpf(cell.getContext(), HIT_EXTRA_SLOP_DP);
            float padTop = MessageBubbleReflect.getPaddingTopAnimated(cell);
            float x = ev.getX();
            float y = ev.getY() - padTop;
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
            BubbleSideButton.SlotLayout hitSlot = st.slotLayouts[hitIdx];
            if (hitAction == null || hitSlot == null) {
                return null;
            }

            cancelPendingLongPress(cell, st);
            st.trackingTouch = true;
            st.longPressFired = false;
            st.movedOutOfSlop = false;
            st.downX = x;
            st.downY = y;
            st.touchedAction = hitAction;
            st.touchedSlot = hitSlot;
            MessageBubblePipeline.invalidateCellWithParent(cell);

            Object fallbackMsg = st.lastMsgObj;
            int holdMs = 0;
            try {
                holdMs = hitAction.getLongPressTimeoutMs(cell, boundMsg);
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
                        hitAction.onLongPress(cell, curMsg != null ? curMsg : fallbackMsg);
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
                Context ctx = cell.getContext();
                int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
                float curY = ev.getY() - MessageBubbleReflect.getPaddingTopAnimated(cell);
                float dx = ev.getX() - st.downX;
                float dy = curY - st.downY;
                boolean outsideSlop = dx * dx + dy * dy > slop * slop;
                boolean outsideButton = false;
                if (!outsideSlop && st.touchedSlot != null) {
                    float exitR = st.touchedSlot.radius + MessageBubblePipeline.dpf(ctx, HIT_EXTRA_SLOP_DP * 2f);
                    float bdx = ev.getX() - st.touchedSlot.cx;
                    float bdy = curY - st.touchedSlot.cy;
                    outsideButton = bdx * bdx + bdy * bdy > exitR * exitR;
                }
                if (outsideSlop || outsideButton) {
                    cancelPendingLongPress(cell, st);
                    st.movedOutOfSlop = true;
                    MessageBubblePipeline.invalidateCellWithParent(cell);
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
            MessageBubblePipeline.invalidateCellWithParent(cell);
            if (shouldTap && tappedAction != null) {
                try {
                    cell.playSoundEffect(SoundEffectConstants.CLICK);
                } catch (Throwable ignored) {}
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
            MessageBubblePipeline.invalidateCellWithParent(cell);
            return Boolean.TRUE;
        }

        return Boolean.TRUE;
    }

    private static void cancelTouchIfTracking(View cell) {
        CellState st = CELL_STATES.get(cell);
        if (st != null && st.trackingTouch) {
            cancelPendingLongPress(cell, st);
            st.resetTouch();
            MessageBubblePipeline.invalidateCellWithParent(cell);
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
        final MessageBubbleReflect.NativeSideButtonInfo sideInfo = new MessageBubbleReflect.NativeSideButtonInfo();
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

        BubbleSideButton.SlotLayout[] cachedLayouts;
        int lastCount;
        int lastW;
        int lastH;
        int lastBgL;
        int lastBgT;
        int lastBgR;
        int lastBgB;
        boolean lastOut;
        boolean lastNativeVis;
        float lastSideX;
        float lastSideY;
        float lastNativeH;
        boolean lastSumVis;
        float lastSumX;
        float lastSumY;
        float lastBtnSize;
        boolean lastRtl;

        boolean matchesGeometry(
                int count, int w, int h, int bgL, int bgT, int bgR, int bgB,
                boolean out, boolean nativeVis, float sideX, float sideY, float nativeH,
                boolean sumVis, float sumX, float sumY, float btnSize, boolean rtl) {
            return cachedLayouts != null
                    && lastCount == count && lastW == w && lastH == h
                    && lastBgL == bgL && lastBgT == bgT && lastBgR == bgR && lastBgB == bgB
                    && lastOut == out && lastNativeVis == nativeVis
                    && Float.compare(lastSideX, sideX) == 0
                    && Float.compare(lastSideY, sideY) == 0
                    && Float.compare(lastNativeH, nativeH) == 0
                    && lastSumVis == sumVis
                    && Float.compare(lastSumX, sumX) == 0
                    && Float.compare(lastSumY, sumY) == 0
                    && Float.compare(lastBtnSize, btnSize) == 0
                    && lastRtl == rtl;
        }

        void storeGeometry(
                int count, int w, int h, int bgL, int bgT, int bgR, int bgB,
                boolean out, boolean nativeVis, float sideX, float sideY, float nativeH,
                boolean sumVis, float sumX, float sumY, float btnSize, boolean rtl,
                BubbleSideButton.SlotLayout[] layouts) {
            this.lastCount = count;
            this.lastW = w;
            this.lastH = h;
            this.lastBgL = bgL;
            this.lastBgT = bgT;
            this.lastBgR = bgR;
            this.lastBgB = bgB;
            this.lastOut = out;
            this.lastNativeVis = nativeVis;
            this.lastSideX = sideX;
            this.lastSideY = sideY;
            this.lastNativeH = nativeH;
            this.lastSumVis = sumVis;
            this.lastSumX = sumX;
            this.lastSumY = sumY;
            this.lastBtnSize = btnSize;
            this.lastRtl = rtl;
            this.cachedLayouts = layouts;
        }

        boolean trackingTouch;
        boolean longPressFired;
        boolean movedOutOfSlop;
        float downX;
        float downY;
        BubbleSideButton.Action touchedAction;
        BubbleSideButton.SlotLayout touchedSlot;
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
            touchedSlot = null;
            pendingLongPress = null;
        }
    }
}
