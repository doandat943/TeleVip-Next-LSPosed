package com.magiii.televipnext.features.translator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ai.hooks.AiMessageMenuHooks;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * iMe-style Quick Bubble Translate ({@code 文A}) floating circular pill beside eligible
 * chat message bubbles:
 * <ul>
 *     <li>Tap: instant single-message inline translate / revert.</li>
 *     <li>Long-press ({@code bubbleTranslateHoldMs}): open Deep AI Translate sheet ({@code AiTaskSlot.DEEP_TRANSLATE}).</li>
 * </ul>
 */
public final class BubbleQuickTranslate {

    private static final float BUTTON_SIZE_DP = 32f;
    private static final float H_GAP_DP = 6f;
    private static final float V_GAP_DP = 6f;
    private static final float EDGE_PAD_DP = 4f;
    private static final float MIN_BUBBLE_WIDTH_DP = 36f;
    private static final float MIN_BUBBLE_HEIGHT_DP = 20f;
    private static final float HIT_EXTRA_SLOP_DP = 5f;
    private static final float WIDE_OUTER_GUTTER_RATIO = 0.65f;

    private static volatile boolean initialized = false;
    private static volatile Object cachedMappingRef;
    private static final ConcurrentHashMap<Class<?>, CellAccessors> ACCESSOR_CACHE = new ConcurrentHashMap<>();
    private static final WeakHashMap<View, CellState> CELL_STATES = new WeakHashMap<>();

    private static DrawResources drawResources;

    private BubbleQuickTranslate() {}

    /**
     * Pure-JVM immutable geometry outcome for positioning the quick {@code 文A} button.
     */
    public static final class ButtonLayout {
        public static final ButtonLayout HIDDEN = new ButtonLayout(false, 0f, 0f, 0f, false);

        public final boolean visible;
        public final float cx;
        public final float cy;
        public final float radius;
        public final boolean insideBubble;

        public ButtonLayout(boolean visible, float cx, float cy, float radius, boolean insideBubble) {
            this.visible = visible;
            this.cx = cx;
            this.cy = cy;
            this.radius = radius;
            this.insideBubble = insideBubble;
        }
    }

    /**
     * Pure-JVM position and native {@code drawSideButton} avoidance calculator.
     */
    public static ButtonLayout computeButtonPosition(
            int cellWidth,
            int cellHeight,
            int bgLeft,
            int bgTop,
            int bgRight,
            int bgBottom,
            boolean isOutgoing,
            boolean sideButtonVisible,
            float sideStartX,
            float sideStartY,
            float btnSizePx,
            float hGapPx,
            float vGapPx,
            float edgePadPx,
            float minBubbleWidthPx,
            float minBubbleHeightPx,
            boolean rtl) {
        if (cellWidth <= 0 || cellHeight <= 0 || btnSizePx <= 0f) {
            return ButtonLayout.HIDDEN;
        }
        if (bgRight <= bgLeft + minBubbleWidthPx || bgBottom <= bgTop + minBubbleHeightPx) {
            return ButtonLayout.HIDDEN;
        }
        float anchorTop = Math.max(0f, bgTop);
        float anchorBottom = Math.min(cellHeight, bgBottom);
        if (anchorBottom <= anchorTop) {
            return ButtonLayout.HIDDEN;
        }

        float radius = btnSizePx / 2f;
        float cx;
        float cy;
        boolean insideBubble = false;

        boolean hasNativeSideBtn = sideButtonVisible
                && sideStartX > 0f
                && sideStartX + btnSizePx <= cellWidth + edgePadPx
                && sideStartY >= 0f
                && sideStartY < cellHeight;

        if (hasNativeSideBtn) {
            cx = sideStartX + radius;
            float aboveCy = sideStartY - vGapPx - radius;
            float minTopCy = Math.max(edgePadPx, anchorTop) + radius;
            float sideButtonSpanPx = Math.max(btnSizePx, btnSizePx * 1.15f);
            if (aboveCy >= minTopCy - 2f) {
                cy = aboveCy;
            } else if (sideStartX + sideButtonSpanPx + btnSizePx + hGapPx <= cellWidth - edgePadPx) {
                cx = sideStartX + sideButtonSpanPx + hGapPx + radius;
                cy = sideStartY + radius;
            } else if (bgLeft > sideStartX && sideStartX - hGapPx - btnSizePx >= edgePadPx) {
                cx = sideStartX - hGapPx - radius;
                cy = sideStartY + radius;
            } else {
                cy = Math.max(radius + edgePadPx, aboveCy);
            }
        } else {
            cy = Math.max(anchorTop + radius + edgePadPx, anchorBottom - edgePadPx - radius);
            if (!isOutgoing) {
                if (bgRight + hGapPx + btnSizePx <= cellWidth - edgePadPx) {
                    cx = bgRight + hGapPx + radius;
                } else if (cellWidth - bgRight >= btnSizePx * WIDE_OUTER_GUTTER_RATIO) {
                    // Wide incoming bubble with ~21..41dp outer space: keep outside at bottom-right cleanly
                    cx = cellWidth - edgePadPx - radius;
                } else {
                    insideBubble = true;
                    cx = rtl ? (bgLeft + hGapPx + radius) : (bgRight - hGapPx - radius);
                    cy = Math.max(edgePadPx, anchorTop + edgePadPx * 2f) + radius;
                }
            } else {
                if (bgLeft - hGapPx - btnSizePx >= edgePadPx) {
                    cx = bgLeft - hGapPx - radius;
                } else if (bgLeft >= btnSizePx * WIDE_OUTER_GUTTER_RATIO) {
                    cx = edgePadPx + radius;
                } else {
                    insideBubble = true;
                    cx = rtl ? (bgRight - hGapPx - radius) : (bgLeft + hGapPx + radius);
                    cy = Math.max(edgePadPx, anchorTop + edgePadPx * 2f) + radius;
                }
            }
        }

        float minCx = radius + edgePadPx;
        float maxCx = Math.max(minCx, cellWidth - radius - edgePadPx);
        float minCy = radius + edgePadPx;
        float maxCy = Math.max(minCy, cellHeight - radius - edgePadPx);
        cx = Math.max(minCx, Math.min(maxCx, cx));
        cy = Math.max(minCy, Math.min(maxCy, cy));
        return new ButtonLayout(true, cx, cy, radius, insideBubble);
    }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;

        MessageBubblePipeline.registerCellBindObserver((cell, rawMsgObj) -> {
            if (cell == null) return;
            CellState st = CELL_STATES.get(cell);
            if (st == null) return;
            cancelPendingLongPress(cell, st);
            st.resetTouch();
            if (st.lastMsgObj != rawMsgObj) {
                st.lastLayout = null;
                st.lastMsgObj = rawMsgObj;
                st.needsPostBindSync = true;
                st.lastSyncHeight = -1;
            }
        });

        MessageBubblePipeline.registerOverlayDecorator(BubbleQuickTranslate::drawOverlayForCell);

        MessageBubblePipeline.registerRenderInterceptor(new MessageBubblePipeline.CellRenderInterceptor() {
            @Override
            public Boolean onTouchEvent(View cell, MotionEvent ev) {
                return handleCellTouch(cell, ev);
            }
        });
    }

    private static void drawOverlayForCell(View cell, Canvas canvas) {
        if (cell == null || canvas == null) return;
        TranslatorConfig.State state = TranslatorConfig.getState();
        if (!state.bubbleTranslateEnabled) {
            clearCellLayout(cell);
            return;
        }
        Object rawMsgObj = MessageBubblePipeline.getCellMessageObject(cell);
        if (rawMsgObj == null) {
            clearCellLayout(cell);
            return;
        }
        Object tlMsg = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        boolean isOut = isMessageOutgoing(rawMsgObj, tlMsg);
        if (isOut && !state.bubbleTranslateOutgoing) {
            clearCellLayout(cell);
            return;
        }

        CellAccessors acc = resolveAccessors(cell.getClass());
        int bgLeft = acc.getBgLeft(cell);
        int bgTop = acc.getBgTop(cell);
        int bgRight = acc.getBgRight(cell);
        int bgBottom = acc.getBgBottom(cell);

        Context ctx = cell.getContext();
        float minW = MessageBubblePipeline.dpf(ctx, MIN_BUBBLE_WIDTH_DP);
        float minH = MessageBubblePipeline.dpf(ctx, MIN_BUBBLE_HEIGHT_DP);
        if (bgRight <= bgLeft + minW || bgBottom <= bgTop + minH) {
            clearCellLayout(cell);
            return;
        }

        boolean inlineTranslated = TranslatorHooks.isMessageInlineTranslated(rawMsgObj);
        boolean inFlight = TranslatorHooks.isMessageInlineInFlight(rawMsgObj);
        if (!inlineTranslated && !inFlight) {
            String rawText = AiMessageMenuHooks.extractMessageText(new MessageObject(rawMsgObj));
            String origLang = tlMsg != null ? MappedReflect.getString(tlMsg, "TLRPC$Message", "originalLanguage") : null;
            int account = TranslatorHooks.extractMessageAccount(rawMsgObj);
            long dialogId = MessageObject.resolveDialogId(rawMsgObj, tlMsg);
            String targetLang = TranslatorHooks.resolveBubbleTargetLang(account, dialogId, state);
            if (!BubbleLangDetector.shouldOfferBubbleButton(state, rawText, origLang, targetLang)) {
                clearCellLayout(cell);
                return;
            }
        }

        int w = cell.getWidth();
        int h = cell.getHeight();
        boolean sideVisible = acc.isSideButtonVisible(cell);
        float sideX = sideVisible ? acc.getSideStartX(cell) : -1f;
        float sideY = sideVisible ? acc.getSideStartY(cell) : -1f;

        RectF rehideRect = res().tmpRehideRect;
        if (MessageFilterHooks.getActiveRehidePillRect(cell, rehideRect)) {
            if (!sideVisible || sideX <= 0f) {
                sideVisible = true;
                sideX = rehideRect.left;
                sideY = rehideRect.top;
            } else if (rehideRect.top < sideY) {
                sideX = rehideRect.left;
                sideY = rehideRect.top;
            }
        }

        ButtonLayout layout = computeButtonPosition(
                w, h, bgLeft, bgTop, bgRight, bgBottom,
                isOut, sideVisible, sideX, sideY,
                MessageBubblePipeline.dpf(ctx, BUTTON_SIZE_DP),
                MessageBubblePipeline.dpf(ctx, H_GAP_DP),
                MessageBubblePipeline.dpf(ctx, V_GAP_DP),
                MessageBubblePipeline.dpf(ctx, EDGE_PAD_DP),
                minW, minH,
                Translator.isRtl());

        if (!layout.visible) {
            clearCellLayout(cell);
            return;
        }

        CellState st = getOrCreateCellState(cell);
        st.lastLayout = layout;
        st.lastMsgObj = rawMsgObj;
        if (st.needsPostBindSync || st.lastSyncHeight != h) {
            st.needsPostBindSync = false;
            st.lastSyncHeight = h;
            cell.postOnAnimation(cell::invalidate);
        }

        drawButtonCanvas(ctx, cell, canvas, layout, inlineTranslated, inFlight);
    }

    private static void drawButtonCanvas(
            Context ctx,
            View cell,
            Canvas canvas,
            ButtonLayout layout,
            boolean inlineTranslated,
            boolean inFlight) {
        DrawResources r = res();
        boolean light = MessageBubblePipeline.isLightThemeSafe();

        // Background: match Telegram's native side button (chat_actionBackground) when idle,
        // and subtle translucent Telegram accent when inline-translated.
        if (inlineTranslated) {
            r.bgPaint.setColor(light ? Color.argb(214, 36, 129, 204) : Color.argb(214, 59, 158, 255));
            canvas.drawCircle(layout.cx, layout.cy, layout.radius, r.bgPaint);
        } else {
            Paint nativeActionPaint = !layout.insideBubble
                    ? MessageBubblePipeline.getCellThemedPaint(cell, "paintChatActionBackground")
                    : null;
            if (nativeActionPaint != null && nativeActionPaint.getAlpha() > 16) {
                canvas.drawCircle(layout.cx, layout.cy, layout.radius, nativeActionPaint);
            } else {
                int fallbackBg = layout.insideBubble
                        ? Color.argb(128, 0, 0, 0)
                        : (light ? Color.argb(66, 0, 0, 0) : Color.argb(104, 0, 0, 0));
                r.bgPaint.setColor(fallbackBg);
                canvas.drawCircle(layout.cx, layout.cy, layout.radius, r.bgPaint);
            }
        }

        if (inFlight) {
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
            cell.postInvalidateOnAnimation();
        }

        float iconSizePx = MessageBubblePipeline.dpf(ctx, 19f);
        drawTranslateIcon(ctx, canvas, layout.cx, layout.cy, iconSizePx, r);
    }

    private static void drawTranslateIcon(
            Context ctx, Canvas canvas, float cx, float cy, float sizePx, DrawResources r) {
        Drawable d = r.resolveTranslateDrawable(ctx);
        if (d != null) {
            int half = Math.round(sizePx * 0.5f);
            int l = Math.round(cx) - half;
            int t = Math.round(cy) - half;
            d.setBounds(l, t, l + half * 2, t + half * 2);
            d.draw(canvas);
            return;
        }
        drawFallbackTranslateVector(ctx, canvas, cx, cy, sizePx, r);
    }

    private static void drawFallbackTranslateVector(
            Context ctx, Canvas canvas, float cx, float cy, float sizePx, DrawResources r) {
        float s = sizePx / 24f;
        float ox = cx - sizePx * 0.5f;
        float oy = cy - sizePx * 0.5f;
        r.iconPaint.setStrokeWidth(Math.max(1.4f, MessageBubblePipeline.dpf(ctx, 1.65f)));
        r.iconPaint.setColor(Color.WHITE);

        Path p = r.iconPath;
        p.rewind();
        // Top stem + bar of 文
        p.moveTo(ox + 8.5f * s, oy + 4.2f * s);
        p.lineTo(ox + 8.5f * s, oy + 6.6f * s);
        p.moveTo(ox + 3.6f * s, oy + 6.6f * s);
        p.lineTo(ox + 13.4f * s, oy + 6.6f * s);
        // Right-to-left curved stroke + left-to-right cross of 文
        p.moveTo(ox + 11.4f * s, oy + 6.6f * s);
        p.quadTo(ox + 9.2f * s, oy + 11.4f * s, ox + 4.2f * s, oy + 14.0f * s);
        p.moveTo(ox + 5.8f * s, oy + 8.2f * s);
        p.quadTo(ox + 8.0f * s, oy + 11.2f * s, ox + 11.2f * s, oy + 13.4f * s);
        // Geometric A on bottom-right
        p.moveTo(ox + 12.6f * s, oy + 19.6f * s);
        p.lineTo(ox + 16.0f * s, oy + 10.4f * s);
        p.lineTo(ox + 19.4f * s, oy + 19.6f * s);
        p.moveTo(ox + 13.8f * s, oy + 16.8f * s);
        p.lineTo(ox + 18.2f * s, oy + 16.8f * s);
        canvas.drawPath(p, r.iconPaint);
    }

    private static Boolean handleCellTouch(View cell, MotionEvent ev) {
        if (cell == null || ev == null) return null;
        if (!TranslatorConfig.isBubbleFeatureActive() || MessageBubblePipeline.isOverlaysSuppressed(cell)) {
            CellState st = CELL_STATES.get(cell);
            if (st != null && st.trackingTouch) {
                cancelPendingLongPress(cell, st);
                st.resetTouch();
            }
            return null;
        }

        CellState st = CELL_STATES.get(cell);
        int action = ev.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            if (st == null || st.lastLayout == null || !st.lastLayout.visible) {
                return null;
            }
            float hitR = st.lastLayout.radius + MessageBubblePipeline.dpf(cell.getContext(), HIT_EXTRA_SLOP_DP);
            float dx = ev.getX() - st.lastLayout.cx;
            float dy = ev.getY() - st.lastLayout.cy;
            if (dx * dx + dy * dy > hitR * hitR) {
                return null;
            }

            cancelPendingLongPress(cell, st);
            st.trackingTouch = true;
            st.longPressFired = false;
            st.movedOutOfSlop = false;
            st.downX = ev.getX();
            st.downY = ev.getY();

            final Object boundMsg = MessageBubblePipeline.getCellMessageObject(cell);
            final int holdMs = TranslatorConfig.getState().bubbleTranslateHoldMs;
            Runnable lp = () -> {
                if (!st.trackingTouch || st.longPressFired || st.movedOutOfSlop) return;
                st.longPressFired = true;
                st.pendingLongPress = null;
                try {
                    cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                } catch (Throwable ignored) {}
                Object curMsg = MessageBubblePipeline.getCellMessageObject(cell);
                TranslatorHooks.openDeepTranslateSheet(cell, curMsg != null ? curMsg : boundMsg);
            };
            st.pendingLongPress = lp;
            cell.postDelayed(lp, holdMs);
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
                    st.movedOutOfSlop = true;
                    cancelPendingLongPress(cell, st);
                }
            }
            return Boolean.TRUE;
        }

        if (action == MotionEvent.ACTION_UP) {
            cancelPendingLongPress(cell, st);
            boolean shouldTap = !st.longPressFired && !st.movedOutOfSlop;
            Object fallbackMsg = st.lastMsgObj;
            st.resetTouch();
            if (shouldTap) {
                try {
                    cell.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                } catch (Throwable ignored) {}
                Object curMsg = MessageBubblePipeline.getCellMessageObject(cell);
                TranslatorHooks.toggleInlineMessageTranslation(cell, curMsg != null ? curMsg : fallbackMsg);
            }
            return Boolean.TRUE;
        }

        if (action == MotionEvent.ACTION_CANCEL) {
            cancelPendingLongPress(cell, st);
            st.resetTouch();
            return Boolean.TRUE;
        }

        return Boolean.TRUE;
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

    private static void clearCellLayout(View cell) {
        CellState st = CELL_STATES.get(cell);
        if (st != null) {
            st.lastLayout = null;
        }
    }

    private static boolean isMessageOutgoing(Object rawMsgObj, Object tlMsg) {
        Object res = MappedReflect.invoke(rawMsgObj, "MessageObject", "isOutOwner");
        if (res instanceof Boolean) {
            return (Boolean) res;
        }
        return tlMsg != null && MappedReflect.getBoolean(tlMsg, "TLRPC$Message", "out", false);
    }

    private static CellAccessors resolveAccessors(Class<?> cellCls) {
        Object curMap = ObfuscationManager.peekCurrent();
        if (curMap != cachedMappingRef) {
            ACCESSOR_CACHE.clear();
            cachedMappingRef = curMap;
        }
        CellAccessors acc = ACCESSOR_CACHE.get(cellCls);
        if (acc != null) {
            return acc;
        }
        CellAccessors created = new CellAccessors(cellCls);
        CellAccessors prev = ACCESSOR_CACHE.putIfAbsent(cellCls, created);
        return prev != null ? prev : created;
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
        final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path iconPath = new Path();
        final RectF arcRect = new RectF();
        final RectF tmpRehideRect = new RectF();
        private boolean drawableScanned;
        private Drawable cachedDrawable;

        DrawResources() {
            bgPaint.setStyle(Paint.Style.FILL);
            pulsePaint.setStyle(Paint.Style.STROKE);
            pulsePaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        Drawable resolveTranslateDrawable(Context ctx) {
            if (drawableScanned) return cachedDrawable;
            drawableScanned = true;
            try {
                int id = TelegramDrawableResolver.resolveDrawableId(ctx, "msg_translate", "msg_language");
                if (id != 0) {
                    Drawable raw = ctx.getDrawable(id);
                    if (raw != null) {
                        Drawable d = raw.mutate();
                        d.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                        cachedDrawable = d;
                    }
                }
            } catch (Throwable ignored) {}
            return cachedDrawable;
        }
    }

    private static final class CellState {
        ButtonLayout lastLayout;
        Object lastMsgObj;
        boolean trackingTouch;
        boolean longPressFired;
        boolean movedOutOfSlop;
        float downX;
        float downY;
        Runnable pendingLongPress;
        boolean needsPostBindSync = true;
        int lastSyncHeight = -1;

        void resetTouch() {
            trackingTouch = false;
            longPressFired = false;
            movedOutOfSlop = false;
            pendingLongPress = null;
        }
    }

    private static final class CellAccessors {
        final Method bgLeft;
        final Method bgTop;
        final Method bgRight;
        final Method bgBottom;
        final Field sideButtonVisibleField;
        final Field sideStartXField;
        final Field sideStartYField;
        final Method getSideStartXMethod;
        final Method getSideStartYMethod;

        CellAccessors(Class<?> cellCls) {
            bgLeft = resolveZeroArg(cellCls, "getBackgroundDrawableLeft");
            bgTop = resolveZeroArg(cellCls, "getBackgroundDrawableTop");
            bgRight = resolveZeroArg(cellCls, "getBackgroundDrawableRight");
            bgBottom = resolveZeroArg(cellCls, "getBackgroundDrawableBottom");
            sideButtonVisibleField = MappedReflect.resolveField(cellCls, "ChatMessageCell", "sideButtonVisible");
            sideStartXField = MappedReflect.resolveField(cellCls, "ChatMessageCell", "sideStartX");
            sideStartYField = MappedReflect.resolveField(cellCls, "ChatMessageCell", "sideStartY");
            getSideStartXMethod = resolveZeroArg(cellCls, "getSideButtonStartX");
            getSideStartYMethod = resolveZeroArg(cellCls, "getSideButtonStartY");
        }

        private static Method resolveZeroArg(Class<?> cls, String rawName) {
            Method m = MappedReflect.resolveInstanceMethod(cls, "ChatMessageCell", rawName);
            if (m == null) {
                m = MappedReflect.resolveMethodInHierarchy(cls, "ChatMessageCell", rawName);
            }
            return m;
        }

        int getBgLeft(View cell) {
            return invokeInt(bgLeft, cell, 0);
        }

        int getBgTop(View cell) {
            return invokeInt(bgTop, cell, 0);
        }

        int getBgRight(View cell) {
            return invokeInt(bgRight, cell, 0);
        }

        int getBgBottom(View cell) {
            return invokeInt(bgBottom, cell, 0);
        }

        boolean isSideButtonVisible(View cell) {
            if (sideButtonVisibleField == null) return false;
            try {
                return sideButtonVisibleField.getBoolean(cell);
            } catch (Throwable ignored) {
                return false;
            }
        }

        float getSideStartX(View cell) {
            if (sideStartXField != null) {
                try {
                    return sideStartXField.getFloat(cell);
                } catch (Throwable ignored) {}
            }
            return invokeFloat(getSideStartXMethod, cell, -1f);
        }

        float getSideStartY(View cell) {
            if (sideStartYField != null) {
                try {
                    return sideStartYField.getFloat(cell);
                } catch (Throwable ignored) {}
            }
            return invokeFloat(getSideStartYMethod, cell, -1f);
        }

        private static int invokeInt(Method m, Object target, int def) {
            if (m == null) return def;
            try {
                Object v = m.invoke(target);
                return v instanceof Number ? ((Number) v).intValue() : def;
            } catch (Throwable ignored) {
                return def;
            }
        }

        private static float invokeFloat(Method m, Object target, float def) {
            if (m == null) return def;
            try {
                Object v = m.invoke(target);
                return v instanceof Number ? ((Number) v).floatValue() : def;
            } catch (Throwable ignored) {
                return def;
            }
        }
    }
}
