package com.magiii.televipnext.features.filters;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.RequiresApi;

import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchKind;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchResult;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
/**
 * Handles {@code ChatMessageCell} filter evaluation, compact tap-to-reveal pill rendering,
 * GPU {@link RenderNode} blur overlays, native bubble path capture, revealed side re-hide
 * buttons, and touch hit-testing for Message Filters.
 */
final class MessageFilterBubbleRenderer {

    static final float COMPACT_ROW_HEIGHT_DP = 46f;

    // UI-thread-only per-cell & per-album state (zero lock contention on draw/measure/touch)
    private static final WeakHashMap<View, CellState> CELL_STATES = new WeakHashMap<>();
    private static final WeakHashMap<Object, GroupEvalCache> GROUP_EVAL_CACHE = new WeakHashMap<>();
    private static final ThreadLocal<ActiveBlurSession> ACTIVE_BLUR_SESSION =
            ThreadLocal.withInitial(ActiveBlurSession::new);

    // Cached ChatMessageCell reflection handles
    private static volatile Field cachedGroupField;
    private static volatile Method cachedBgLeftMethod;
    private static volatile Method cachedBgTopMethod;
    private static volatile Method cachedBgRightMethod;
    private static volatile Method cachedBgBottomMethod;
    private static volatile Method cachedSideStartXMethod;
    private static volatile Method cachedSideStartYMethod;
    private static volatile boolean chatCellFieldsScanned = false;

    // Lazy UI-thread paints, path, typefaces, and scratch rects
    // (allocated lazily so pure-JVM unit tests can load this class cleanly)
    private static final class DrawResources {
        final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint pillBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint scrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint eyeIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path eyePath = new Path();
        final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint actionPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final Typeface bannerTitleTf = AndroidHelpers.mediumTypeface();
        final Typeface bannerActionTf = AndroidHelpers.mediumBoldTypeface();
        final RectF tmpRect = new RectF();
        final RectF tmpChipRect = new RectF();
        final RectF tmpBlurContentRect = new RectF();
        final RectF tmpBlurBounds = new RectF();
        final RectF tmpBadgeBounds = new RectF();
        final Rect tmpShellRect = new Rect();
        final MessageBubblePipeline.NativeShellResult tmpShellResult =
                new MessageBubblePipeline.NativeShellResult();
    }

    private static DrawResources drawResources;

    private static DrawResources res() {
        DrawResources r = drawResources;
        if (r == null) {
            r = new DrawResources();
            drawResources = r;
        }
        return r;
    }

    private static final class CellState {
        Object evalRawMsg;
        Object evalGroup;
        int evalConfigVersion = -1;
        int evalRevealEpoch = -1;
        CellFilterDecision evalDecision;

        boolean hasTouchDown;
        float touchDownX;
        float touchDownY;
        final RectF compactBubbleRect = new RectF();
        boolean hasCompactBubbleRect;

        boolean hasRehideTouchDown;
        float rehideTouchDownX;
        float rehideTouchDownY;
        final RectF rehidePillRect = new RectF();
        boolean hasRehidePillRect;
        int rehideSyncHeight = -1;
        boolean hasRehideDrawnSide;
        float rehideDrawnSideX;
        float rehideDrawnSideY;

        CapturedBubbleShape bubbleShape;
        Object blurEntry;

        void clearRehideTracking() {
            hasRehidePillRect = false;
            rehideSyncHeight = -1;
            hasRehideDrawnSide = false;
            hasRehideTouchDown = false;
        }
    }

    private static final class GroupEvalCache {
        final int configVersion;
        final int revealEpoch;
        final int siblingCount;
        final Object anchorMsgObj;
        final boolean outgoing;
        final int displayMode;
        final MatchResult result;
        final List<String> keys;
        final boolean revealed;

        GroupEvalCache(
                int configVersion,
                int revealEpoch,
                int siblingCount,
                Object anchorMsgObj,
                boolean outgoing,
                int displayMode,
                MatchResult result,
                List<String> keys,
                boolean revealed) {
            this.configVersion = configVersion;
            this.revealEpoch = revealEpoch;
            this.siblingCount = siblingCount;
            this.anchorMsgObj = anchorMsgObj;
            this.outgoing = outgoing;
            this.displayMode = displayMode;
            this.result = result;
            this.keys = keys;
            this.revealed = revealed;
        }
    }

    private static final class ActiveBlurSession {
        boolean active;
        View cell;
        Object blurEntry;
        boolean hadShapeBefore;
        int bgDepth;
        Canvas bgRecCanvas;
        boolean bgRecorded;
        boolean bgDrewShape;
        boolean bgReturnedTrue;

        void reset(View cell, Object blurEntry, boolean hadShapeBefore) {
            this.active = true;
            this.cell = cell;
            this.blurEntry = blurEntry;
            this.hadShapeBefore = hadShapeBefore;
            this.bgDepth = 0;
            this.bgRecCanvas = null;
            this.bgRecorded = false;
            this.bgDrewShape = false;
            this.bgReturnedTrue = false;
        }

        void clear() {
            this.active = false;
            this.cell = null;
            this.blurEntry = null;
            this.bgDepth = 0;
            this.bgRecCanvas = null;
        }
    }

    static final class CellFilterDecision {
        final boolean shouldMask;
        final boolean showRehidePill;
        final boolean outgoing;
        final int displayMode;
        final MatchResult result;
        final List<String> revealKeys;
        final boolean collapseAlbumSibling;
        final boolean isGroupedAlbumAnchor;

        CellFilterDecision(
                boolean shouldMask,
                boolean showRehidePill,
                boolean outgoing,
                int displayMode,
                MatchResult result,
                List<String> revealKeys) {
            this(shouldMask, showRehidePill, outgoing, displayMode, result, revealKeys, false, false);
        }

        CellFilterDecision(
                boolean shouldMask,
                boolean showRehidePill,
                boolean outgoing,
                int displayMode,
                MatchResult result,
                List<String> revealKeys,
                boolean collapseAlbumSibling,
                boolean isGroupedAlbumAnchor) {
            this.shouldMask = shouldMask;
            this.showRehidePill = showRehidePill;
            this.outgoing = outgoing;
            this.displayMode = displayMode;
            this.result = result;
            this.revealKeys = revealKeys;
            this.collapseAlbumSibling = collapseAlbumSibling;
            this.isGroupedAlbumAnchor = isGroupedAlbumAnchor;
        }
    }

    static final class CapturedBubbleShape {
        Object rawMsgObj;
        final Path path = new Path();
        final RectF bounds = new RectF();

        void set(Object rawMsgObj, Path srcPath, RectF srcBounds) {
            this.rawMsgObj = rawMsgObj;
            this.path.set(srcPath);
            this.bounds.set(srcBounds);
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    static final class BlurRenderNodeHelper {
        private static final long ASYNC_MEDIA_REFRESH_DELAY_MS = 280L;
        private static final int MAX_ASYNC_MEDIA_RECORDS = 3;

        private static final class BlurNodeEntry {
            final RenderNode contentNode = new RenderNode("tvf_blur_content");
            final RenderNode bgNode = new RenderNode("tvf_blur_bg");
            boolean hasInternalBg;
            Object rawMsgObj;
            int cellWidth;
            int cellHeight;
            int contentWidth;
            int contentHeight;
            boolean light;
            int configVersion;
            boolean hasBubbleShape;
            int surfaceStateKey;
            int recordCount;
            long lastRecordedMs;
        }

        static Object tryGetCachedEntry(
                CellState st,
                Object rawMsgObj,
                int cellW,
                int cellH,
                RectF contentRect,
                boolean light,
                int configVersion,
                boolean hasBubbleShape,
                int surfaceStateKey) {
            BlurNodeEntry e = st != null && st.blurEntry instanceof BlurNodeEntry
                    ? (BlurNodeEntry) st.blurEntry : null;
            if (e == null || !e.contentNode.hasDisplayList()) return null;
            if (e.hasInternalBg && !e.bgNode.hasDisplayList()) return null;
            int left = Math.round(contentRect.left);
            int top = Math.round(contentRect.top);
            int right = Math.round(contentRect.right);
            int bottom = Math.round(contentRect.bottom);
            int bw = right - left;
            int bh = bottom - top;
            if (bw <= 0 || bh <= 0) return null;
            if (e.rawMsgObj != rawMsgObj
                    || e.cellWidth != cellW
                    || e.cellHeight != cellH
                    || e.contentWidth != bw
                    || e.contentHeight != bh
                    || e.light != light
                    || e.configVersion != configVersion
                    || e.hasBubbleShape != hasBubbleShape
                    || e.surfaceStateKey != surfaceStateKey) {
                return null;
            }
            if (e.recordCount < MAX_ASYNC_MEDIA_RECORDS
                    && (SystemClock.uptimeMillis() - e.lastRecordedMs) >= ASYNC_MEDIA_REFRESH_DELAY_MS) {
                return null;
            }
            e.contentNode.setPosition(left, top, right, bottom);
            if (e.hasInternalBg) {
                e.bgNode.setPosition(0, 0, cellW, cellH);
            }
            return e;
        }

        static Object acquireEntry(
                CellState st,
                Object rawMsgObj,
                int cellW,
                int cellH,
                RectF contentRect,
                boolean light,
                int configVersion,
                boolean hasBubbleShape,
                int surfaceStateKey) {
            if (st == null) return null;
            BlurNodeEntry e = st.blurEntry instanceof BlurNodeEntry
                    ? (BlurNodeEntry) st.blurEntry : null;
            if (e == null) {
                e = new BlurNodeEntry();
                st.blurEntry = e;
            }
            int bw = Math.round(contentRect.right) - Math.round(contentRect.left);
            int bh = Math.round(contentRect.bottom) - Math.round(contentRect.top);
            boolean keyChanged = e.rawMsgObj != rawMsgObj
                    || e.cellWidth != cellW
                    || e.cellHeight != cellH
                    || e.contentWidth != bw
                    || e.contentHeight != bh
                    || e.light != light
                    || e.configVersion != configVersion
                    || e.hasBubbleShape != hasBubbleShape
                    || e.surfaceStateKey != surfaceStateKey;
            if (keyChanged) {
                e.rawMsgObj = rawMsgObj;
                e.cellWidth = cellW;
                e.cellHeight = cellH;
                e.contentWidth = bw;
                e.contentHeight = bh;
                e.light = light;
                e.configVersion = configVersion;
                e.hasBubbleShape = hasBubbleShape;
                e.surfaceStateKey = surfaceStateKey;
                e.hasInternalBg = false;
                e.recordCount = 0;
            }
            e.recordCount++;
            e.lastRecordedMs = SystemClock.uptimeMillis();
            return e;
        }

        static Canvas beginContentRecording(Object entryObj, RectF contentRect, float blurRadiusPx) {
            BlurNodeEntry e = (BlurNodeEntry) entryObj;
            int left = Math.round(contentRect.left);
            int top = Math.round(contentRect.top);
            int right = Math.round(contentRect.right);
            int bottom = Math.round(contentRect.bottom);
            int bw = right - left;
            int bh = bottom - top;
            if (bw <= 0 || bh <= 0) return null;

            e.contentNode.setPosition(left, top, right, bottom);
            e.contentNode.setRenderEffect(RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP));
            RecordingCanvas rc = e.contentNode.beginRecording(bw, bh);
            rc.translate(-left, -top);
            return rc;
        }

        static void endContentRecordingSafe(Object entryObj) {
            try {
                ((BlurNodeEntry) entryObj).contentNode.endRecording();
            } catch (Throwable ignored) {}
        }

        static Canvas beginBgRecording(Object entryObj, int cellW, int cellH) {
            if (cellW <= 0 || cellH <= 0) return null;
            BlurNodeEntry e = (BlurNodeEntry) entryObj;
            e.bgNode.setPosition(0, 0, cellW, cellH);
            e.bgNode.setRenderEffect(null);
            return e.bgNode.beginRecording(cellW, cellH);
        }

        static void endBgRecordingSafe(Object entryObj) {
            try {
                ((BlurNodeEntry) entryObj).bgNode.endRecording();
            } catch (Throwable ignored) {}
        }

        static void setHasInternalBg(Object entryObj, boolean hasInternalBg) {
            ((BlurNodeEntry) entryObj).hasInternalBg = hasInternalBg;
        }

        static void drawBgNodeIfPresent(Canvas target, Object entryObj) {
            BlurNodeEntry e = (BlurNodeEntry) entryObj;
            if (e.hasInternalBg && e.bgNode.hasDisplayList()) {
                target.drawRenderNode(e.bgNode);
            }
        }

        static void drawContentNode(Canvas target, Object entryObj) {
            BlurNodeEntry e = (BlurNodeEntry) entryObj;
            if (e.contentNode.hasDisplayList()) {
                target.drawRenderNode(e.contentNode);
            }
        }
    }

    private MessageFilterBubbleRenderer() {}

    static void clearCaches() {
        MainThread.runOrPost(() -> {
            CELL_STATES.clear();
            GROUP_EVAL_CACHE.clear();
        });
    }

    private static CellState getCellState(View cell) {
        if (cell == null || !MainThread.isMainThread()) return null;
        return CELL_STATES.get(cell);
    }

    private static CellState getOrCreateCellState(View cell) {
        if (cell == null || !MainThread.isMainThread()) return null;
        CellState st = CELL_STATES.get(cell);
        if (st == null) {
            st = new CellState();
            CELL_STATES.put(cell, st);
        }
        return st;
    }

    static void resolveChatCellAccessors(Class<?> cellCls) {
        if (chatCellFieldsScanned || cellCls == null) return;
        chatCellFieldsScanned = true;
        String grpFieldName = Obfuscate.getFieldName("ChatMessageCell", "currentMessagesGroup");
        Field gf = ReflectHelper.findFieldIfExists(cellCls, grpFieldName);
        if (gf == null && !"currentMessagesGroup".equals(grpFieldName)) {
            gf = ReflectHelper.findFieldIfExists(cellCls, "currentMessagesGroup");
        }
        if (gf != null) {
            gf.setAccessible(true);
            cachedGroupField = gf;
        }
        cachedBgLeftMethod = findZeroArgMethod(cellCls, "getBackgroundDrawableLeft", int.class);
        cachedBgTopMethod = findZeroArgMethod(cellCls, "getBackgroundDrawableTop", int.class);
        cachedBgRightMethod = findZeroArgMethod(cellCls, "getBackgroundDrawableRight", int.class);
        cachedBgBottomMethod = findZeroArgMethod(cellCls, "getBackgroundDrawableBottom", int.class);
        cachedSideStartXMethod = findZeroArgMethod(cellCls, "getSideButtonStartX", float.class);
        cachedSideStartYMethod = findZeroArgMethod(cellCls, "getSideButtonStartY", float.class);
    }

    static MessageBubblePipeline.CellRenderInterceptor createRenderInterceptor() {
        return new MessageBubblePipeline.CellRenderInterceptor() {
            @Override
            public int onBeforeMeasure(View cell, int widthMeasureSpec, int heightMeasureSpec) {
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return MessageBubblePipeline.MEASURE_PASSTHROUGH;

                CellFilterDecision dec = evaluateCell(cell);
                if (dec == null || !dec.shouldMask) return MessageBubblePipeline.MEASURE_PASSTHROUGH;

                if (dec.displayMode == MessageFilterConfig.MODE_HIDE || dec.collapseAlbumSibling) {
                    return 0;
                }
                if (dec.displayMode == MessageFilterConfig.MODE_COMPACT) {
                    return dp(cell.getContext(), COMPACT_ROW_HEIGHT_DP);
                }
                return MessageBubblePipeline.MEASURE_PASSTHROUGH;
            }

            @Override
            public boolean onBeforeDraw(View cell, Canvas[] canvasHolder) {
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return false;

                CellFilterDecision dec = evaluateCell(cell);
                if (dec == null || !dec.shouldMask) return false;

                if (dec.displayMode == MessageFilterConfig.MODE_HIDE || dec.collapseAlbumSibling) {
                    clearRehideTracking(cell);
                    return true;
                }
                if (dec.displayMode == MessageFilterConfig.MODE_COMPACT) {
                    clearRehideTracking(cell);
                    Canvas canvas = canvasHolder[0];
                    if (canvas != null) {
                        drawCompactFilteredPill(cell, canvas, dec);
                    }
                    return true;
                }
                if (dec.displayMode == MessageFilterConfig.MODE_BLUR) {
                    Canvas origCanvas = canvasHolder[0];
                    int cw = cell.getWidth();
                    int ch = cell.getHeight();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            && origCanvas != null
                            && origCanvas.isHardwareAccelerated()
                            && cw > 0
                            && ch > 0) {
                        CellState cellState = getOrCreateCellState(cell);
                        if (cellState != null) {
                            Object rawMsg = getCellMessageObject(cell);
                            CapturedBubbleShape shape = getValidBubbleShape(cellState, cell, rawMsg);
                            RectF contentRect = res().tmpBlurContentRect;
                            if (shape != null) {
                                contentRect.set(shape.bounds);
                            } else {
                                contentRect.set(0f, 0f, cw, ch);
                            }
                            boolean light = isLightThemeSafe();
                            int cfgVer = MessageFilterConfig.getVersion();
                            int surfaceKey = MessageBubblePipeline.computeSurfaceStateKey(cell, rawMsg);
                            Object cachedEntry = BlurRenderNodeHelper.tryGetCachedEntry(
                                    cellState, rawMsg, cw, ch, contentRect, light, cfgVer, shape != null, surfaceKey);
                            if (cachedEntry != null) {
                                clearRehideTracking(cell);
                                drawBlurFilteredOverlay(cell, origCanvas, cachedEntry, shape, dec.result);
                                return true;
                            }
                            Object blurEntry = BlurRenderNodeHelper.acquireEntry(
                                    cellState, rawMsg, cw, ch, contentRect, light, cfgVer, shape != null, surfaceKey);
                            Canvas recCanvas = BlurRenderNodeHelper.beginContentRecording(
                                    blurEntry, contentRect, dpf(cell.getContext(), 15f));
                            if (recCanvas != null) {
                                ACTIVE_BLUR_SESSION.get().reset(cell, blurEntry, shape != null);
                                canvasHolder[0] = recCanvas;
                            }
                        }
                    }
                }
                return false;
            }

            @Override
            public void onAfterDraw(View cell, Canvas canvas) {
                ActiveBlurSession session = ACTIVE_BLUR_SESSION.get();
                boolean activeSession = session != null && session.active && session.cell == cell;
                Object blurEntry = activeSession ? session.blurEntry : null;
                boolean hadShapeBefore = activeSession && session.hadShapeBefore;
                if (activeSession && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (session.bgDepth > 0) {
                        session.bgDepth = 0;
                        if (session.bgRecCanvas != null) {
                            BlurRenderNodeHelper.endBgRecordingSafe(blurEntry);
                        }
                    }
                    boolean hasInternalBg = session.bgRecorded && (session.bgDrewShape || session.bgReturnedTrue);
                    session.clear();
                    BlurRenderNodeHelper.endContentRecordingSafe(blurEntry);
                    BlurRenderNodeHelper.setHasInternalBg(blurEntry, hasInternalBg);
                } else if (activeSession) {
                    session.clear();
                }

                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return;
                CellFilterDecision dec = evaluateCell(cell);
                if (dec == null) {
                    clearRehideTracking(cell);
                    return;
                }
                if (canvas == null) return;
                if (dec.shouldMask) {
                    clearRehideTracking(cell);
                    if (dec.displayMode == MessageFilterConfig.MODE_BLUR) {
                        CapturedBubbleShape shape = getValidBubbleShape(
                                getCellState(cell), cell, getCellMessageObject(cell));
                        drawBlurFilteredOverlay(cell, canvas, blurEntry, shape, dec.result);
                        if (activeSession && !hadShapeBefore && shape != null) {
                            // First frame just discovered exact MessageDrawable Path; tighten contentNode TileMode on next vsync
                            cell.postOnAnimation(cell::invalidate);
                        }
                    }
                } else if (dec.showRehidePill) {
                    drawRevealedRehidePill(cell, canvas);
                } else {
                    clearRehideTracking(cell);
                }
            }

            @Override
            public int onBeforeBackgroundDraw(
                    View cell, Canvas[] canvasHolder, boolean insideOnDraw, boolean returnsBoolean) {
                if (insideOnDraw) {
                    // Inside ChatMessageCell#onDraw: redirect bubble background drawing away from
                    // the blurred content RenderNode into our crisp unblurred bg RenderNode.
                    ActiveBlurSession session = ACTIVE_BLUR_SESSION.get();
                    if (session != null && session.active && session.cell == cell
                            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        if (session.bgDepth == 0 && !session.bgRecorded) {
                            session.bgRecCanvas = BlurRenderNodeHelper.beginBgRecording(
                                    session.blurEntry, cell.getWidth(), cell.getHeight());
                            session.bgRecorded = (session.bgRecCanvas != null);
                        }
                        session.bgDepth++;
                        if (session.bgRecCanvas != null) {
                            canvasHolder[0] = session.bgRecCanvas;
                        }
                        return MessageBubblePipeline.BG_REDIRECTED;
                    }
                    return MessageBubblePipeline.BG_PASSTHROUGH;
                }

                // External call from ChatActivityFragmentView#dispatchDraw / ChatListView
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return MessageBubblePipeline.BG_PASSTHROUGH;
                CellFilterDecision dec = evaluateCell(cell);
                if (dec == null || !dec.shouldMask) return MessageBubblePipeline.BG_PASSTHROUGH;
                return dec.displayMode == MessageFilterConfig.MODE_BLUR
                        ? MessageBubblePipeline.BG_PASSTHROUGH
                        : MessageBubblePipeline.BG_SKIP;
            }

            @Override
            public void onAfterBackgroundDraw(View cell, boolean insideOnDraw, boolean returnedTrue) {
                if (!insideOnDraw || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
                ActiveBlurSession session = ACTIVE_BLUR_SESSION.get();
                if (session == null || !session.active || session.cell != cell) return;
                if (returnedTrue) {
                    session.bgReturnedTrue = true;
                }
                if (session.bgDepth > 0) {
                    session.bgDepth--;
                    if (session.bgDepth == 0 && session.bgRecCanvas != null) {
                        BlurRenderNodeHelper.endBgRecordingSafe(session.blurEntry);
                        session.bgRecCanvas = null;
                    }
                }
            }

            @Override
            public boolean shouldSuppressExternalDraw(View cell) {
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return false;
                CellFilterDecision dec = evaluateCell(cell);
                return dec != null && dec.shouldMask;
            }

            @Override
            public void onAfterExternalDraw(View cell) {
                syncRevealedSideButtonIfMoved(cell);
            }

            @Override
            public boolean shouldSuppressOverlays(View cell) {
                if (!MessageFilterHooks.isRuntimeActive(MessageFilterConfig.getState())) return false;
                CellFilterDecision dec = evaluateCell(cell);
                return dec != null && dec.shouldMask;
            }

            @Override
            public int overrideBackgroundBound(View cell, int boundKind) {
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return MessageBubblePipeline.BOUND_PASSTHROUGH;
                CellFilterDecision dec = evaluateCell(cell);
                if (dec == null || !dec.shouldMask) return MessageBubblePipeline.BOUND_PASSTHROUGH;
                if (dec.displayMode != MessageFilterConfig.MODE_HIDE
                        && dec.displayMode != MessageFilterConfig.MODE_COMPACT) {
                    return MessageBubblePipeline.BOUND_PASSTHROUGH;
                }
                if (dec.displayMode == MessageFilterConfig.MODE_HIDE || dec.collapseAlbumSibling) {
                    return 0;
                }
                if (boundKind == MessageBubblePipeline.BOUND_LAYOUT_HEIGHT) {
                    return dp(cell.getContext(), COMPACT_ROW_HEIGHT_DP);
                }
                return 0;
            }

            @Override
            public boolean shouldSuppressAvatarImage(View cell) {
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return false;
                CellFilterDecision dec = evaluateCell(cell);
                return dec != null && dec.shouldMask
                        && (dec.displayMode == MessageFilterConfig.MODE_HIDE || dec.collapseAlbumSibling);
            }

            @Override
            public Boolean onTouchEvent(View cell, MotionEvent ev) {
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st)) return null;
                CellFilterDecision dec = evaluateCell(cell);
                if (dec == null) return null;

                int action = ev.getActionMasked();
                CellState cellState = getCellState(cell);
                // Revealed message: handle taps ONLY inside the floating Re-hide pill
                if (!dec.shouldMask) {
                    if (!dec.showRehidePill) return null;
                    RectF pillRect = (cellState != null && cellState.hasRehidePillRect)
                            ? cellState.rehidePillRect : null;
                    if (action == MotionEvent.ACTION_DOWN) {
                        if (pillRect != null && isInsideRehideHitBox(cell.getContext(), pillRect, ev.getX(), ev.getY())) {
                            CellState touchState = cellState != null ? cellState : getOrCreateCellState(cell);
                            if (touchState != null) {
                                touchState.hasRehideTouchDown = true;
                                touchState.rehideTouchDownX = ev.getX();
                                touchState.rehideTouchDownY = ev.getY();
                                return Boolean.TRUE;
                            }
                        }
                    } else if (cellState != null && cellState.hasRehideTouchDown) {
                        if (action == MotionEvent.ACTION_UP) {
                            cellState.hasRehideTouchDown = false;
                            int slop = ViewConfiguration.get(cell.getContext()).getScaledTouchSlop();
                            float dx = ev.getX() - cellState.rehideTouchDownX;
                            float dy = ev.getY() - cellState.rehideTouchDownY;
                            if (dx * dx + dy * dy <= slop * slop
                                    && pillRect != null
                                    && isInsideRehideHitBox(cell.getContext(), pillRect, ev.getX(), ev.getY())) {
                                MessageFilterHooks.unrevealKeys(dec.revealKeys);
                                MessageFilterHooks.refreshVisibleViews();
                            }
                            return Boolean.TRUE;
                        } else if (action == MotionEvent.ACTION_CANCEL) {
                            cellState.hasRehideTouchDown = false;
                            return Boolean.TRUE;
                        } else {
                            return Boolean.TRUE;
                        }
                    }
                    return null;
                }

                if (dec.displayMode == MessageFilterConfig.MODE_HIDE || dec.collapseAlbumSibling) {
                    return Boolean.FALSE;
                }

                if (action == MotionEvent.ACTION_DOWN) {
                    if (dec.displayMode == MessageFilterConfig.MODE_COMPACT) {
                        RectF compactRect = (cellState != null && cellState.hasCompactBubbleRect)
                                ? cellState.compactBubbleRect : null;
                        if (compactRect != null
                                && !isInsideRehideHitBox(cell.getContext(), compactRect, ev.getX(), ev.getY())) {
                            return Boolean.FALSE;
                        }
                    }
                    CellState touchState = cellState != null ? cellState : getOrCreateCellState(cell);
                    if (touchState != null) {
                        touchState.hasTouchDown = true;
                        touchState.touchDownX = ev.getX();
                        touchState.touchDownY = ev.getY();
                    }
                    return Boolean.TRUE;
                } else if (action == MotionEvent.ACTION_UP) {
                    if (cellState != null && cellState.hasTouchDown) {
                        cellState.hasTouchDown = false;
                        int slop = ViewConfiguration.get(cell.getContext()).getScaledTouchSlop();
                        float dx = ev.getX() - cellState.touchDownX;
                        float dy = ev.getY() - cellState.touchDownY;
                        if (dx * dx + dy * dy <= slop * slop) {
                            MessageFilterHooks.revealKeys(dec.revealKeys);
                            MessageFilterHooks.refreshVisibleViews();
                        }
                    }
                    return Boolean.TRUE;
                } else if (action == MotionEvent.ACTION_CANCEL) {
                    if (cellState != null) {
                        cellState.hasTouchDown = false;
                    }
                    return Boolean.TRUE;
                } else {
                    return Boolean.TRUE;
                }
            }
        };
    }

    static MessageBubblePipeline.BubbleShapeListener createShapeListener() {
        return new MessageBubblePipeline.BubbleShapeListener() {
            @Override
            public boolean wantsShapeCapture(View cell) {
                State st = MessageFilterConfig.getState();
                if (!MessageFilterHooks.isRuntimeActive(st) || st.displayMode != MessageFilterConfig.MODE_BLUR) {
                    return false;
                }
                CellFilterDecision dec = evaluateCell(cell);
                return dec != null && dec.shouldMask && dec.displayMode == MessageFilterConfig.MODE_BLUR;
            }

            @Override
            public void onBubbleShapeCaptured(MessageBubblePipeline.BubbleSurface surface) {
                if (surface == null || surface.cell == null || surface.path == null) return;
                Context ctx = surface.cell.getContext();
                if (surface.bounds.width() < dp(ctx, 36f) || surface.bounds.height() < dp(ctx, 18f)) {
                    return;
                }
                CellState cellState = getOrCreateCellState(surface.cell);
                if (cellState != null) {
                    if (cellState.bubbleShape == null) {
                        cellState.bubbleShape = new CapturedBubbleShape();
                    }
                    cellState.bubbleShape.set(surface.messageObject, surface.path, surface.bounds);
                }
                ActiveBlurSession session = ACTIVE_BLUR_SESSION.get();
                if (session != null && session.active && session.cell == surface.cell) {
                    session.bgDrewShape = true;
                }
            }
        };
    }

    static MessageBubblePipeline.CellBindObserver createCellBindObserver() {
        return (cell, rawMsgObj) -> {
            CellState cellState = getCellState(cell);
            if (cellState == null) return;
            Object prevMsg = cellState.evalRawMsg;
            cellState.evalRawMsg = null;
            cellState.evalGroup = null;
            cellState.evalDecision = null;
            if (prevMsg != rawMsgObj) {
                if (cellState.bubbleShape != null) {
                    cellState.bubbleShape.rawMsgObj = null;
                }
                cellState.hasCompactBubbleRect = false;
                cellState.hasTouchDown = false;
                cellState.clearRehideTracking();
            }
        };
    }

    static CellFilterDecision evaluateCell(View cell) {
        if (cell == null) return null;
        Object rawMsgObj = getCellMessageObject(cell);
        if (rawMsgObj == null) return null;
        Object group = getCellGroup(cell);
        int cfgVer = MessageFilterConfig.getVersion();
        int revEpoch = MessageFilterHooks.getRevealEpoch();

        CellState cellState = getCellState(cell);
        if (cellState != null
                && cellState.evalRawMsg == rawMsgObj
                && cellState.evalGroup == group
                && cellState.evalConfigVersion == cfgVer
                && cellState.evalRevealEpoch == revEpoch) {
            return cellState.evalDecision;
        }
        return evaluateAndCache(cell, rawMsgObj, group, cfgVer, revEpoch);
    }

    private static CellFilterDecision evaluateAndCache(
            View cell, Object rawMsgObj, Object group, int cfgVer, int revEpoch) {
        CellFilterDecision dec = computeCellDecision(rawMsgObj, group, cfgVer, revEpoch);
        CellState cellState = getOrCreateCellState(cell);
        if (cellState != null) {
            cellState.evalRawMsg = rawMsgObj;
            cellState.evalGroup = group;
            cellState.evalConfigVersion = cfgVer;
            cellState.evalRevealEpoch = revEpoch;
            cellState.evalDecision = dec;
        }
        return dec;
    }

    static CellFilterDecision computeCellDecision(Object rawMsgObj, Object group) {
        return computeCellDecision(
                rawMsgObj, group, MessageFilterConfig.getVersion(), MessageFilterHooks.getRevealEpoch());
    }

    private static CellFilterDecision computeCellDecision(
            Object rawMsgObj, Object group, int cfgVer, int revEpoch) {
        boolean onMain = MainThread.isMainThread();
        List<?> siblings = group != null ? MessageSnapshotExtractor.extractGroupedMessageList(group) : null;
        if (group != null && onMain) {
            GroupEvalCache gc = GROUP_EVAL_CACHE.get(group);
            if (gc != null
                    && gc.configVersion == cfgVer
                    && gc.revealEpoch == revEpoch
                    && siblings != null
                    && gc.siblingCount == siblings.size()) {
                if (gc.result == null) {
                    return null;
                }
                boolean isAnchor = gc.anchorMsgObj == rawMsgObj;
                boolean groupedAlbum = gc.siblingCount > 1;
                if (gc.revealed) {
                    return new CellFilterDecision(false, isAnchor, gc.outgoing, gc.displayMode, gc.result, gc.keys, false, false);
                }
                boolean collapseSibling = groupedAlbum && !isAnchor && gc.displayMode == MessageFilterConfig.MODE_COMPACT;
                boolean compactAnchor = groupedAlbum && isAnchor && gc.displayMode == MessageFilterConfig.MODE_COMPACT;
                return new CellFilterDecision(true, false, gc.outgoing, gc.displayMode, gc.result, gc.keys, collapseSibling, compactAnchor);
            }
        }

        MessageSnapshot snap = MessageSnapshotExtractor.fromMessageObjectWithSiblings(-1, rawMsgObj, siblings);
        if (snap == null) return null;

        MatchResult res = MessageFilterEngine.evaluateCachedForChatView(snap);
        if (!res.isMatched()) {
            if (group != null && onMain && siblings != null) {
                GROUP_EVAL_CACHE.put(group, new GroupEvalCache(
                        cfgVer, revEpoch, siblings.size(),
                        siblings.isEmpty() ? rawMsgObj : siblings.get(0),
                        snap.outgoing, 0, null, null, false));
            }
            return null;
        }

        State st = MessageFilterConfig.getState();
        int mode = st != null ? st.displayMode : MessageFilterConfig.MODE_COMPACT;

        String key = MessageFilterHooks.revealKey(snap.dialogId, snap.messageId);
        boolean revealed = MessageFilterHooks.isKeyRevealed(key);
        boolean showRehidePill = true;

        List<String> keys = new ArrayList<>();
        keys.add(key);
        boolean isAnchor = true;
        boolean groupedAlbum = false;
        Object anchorObj = rawMsgObj;
        if (siblings != null && !siblings.isEmpty()) {
            groupedAlbum = siblings.size() > 1;
            anchorObj = siblings.get(0);
            isAnchor = anchorObj == rawMsgObj;
            showRehidePill = isAnchor;
            for (int i = 0, n = siblings.size(); i < n; i++) {
                Object sib = siblings.get(i);
                MessageSnapshotExtractor.FeedItemMeta sm = MessageSnapshotExtractor.extractFeedItemMeta(sib);
                if (sm.messageId > 0) {
                    String sk = MessageFilterHooks.revealKey(snap.dialogId, sm.messageId);
                    if (MessageFilterHooks.isKeyRevealed(sk)) {
                        revealed = true;
                    }
                    if (!keys.contains(sk)) {
                        keys.add(sk);
                    }
                }
            }
        }
        if (group != null && onMain && siblings != null) {
            GROUP_EVAL_CACHE.put(group, new GroupEvalCache(
                    cfgVer, revEpoch, siblings.size(), anchorObj, snap.outgoing, mode, res, keys, revealed));
        }
        boolean collapseSibling = !revealed && groupedAlbum && !isAnchor && mode == MessageFilterConfig.MODE_COMPACT;
        boolean compactAnchor = !revealed && groupedAlbum && isAnchor && mode == MessageFilterConfig.MODE_COMPACT;
        if (revealed) {
            return new CellFilterDecision(false, showRehidePill, snap.outgoing, mode, res, keys, false, false);
        }
        return new CellFilterDecision(true, false, snap.outgoing, mode, res, keys, collapseSibling, compactAnchor);
    }

    static void drawCompactFilteredPill(View cell, Canvas canvas, CellFilterDecision dec) {
        Context ctx = cell.getContext();
        int w = cell.getWidth();
        int h = cell.getHeight();
        if (w <= 0 || h <= 0) return;

        DrawResources r = res();
        boolean light = isLightThemeSafe();
        boolean rtl = Translator.isRtl();
        boolean hasAvatar = !dec.outgoing && hasVisibleAvatar(cell);

        r.titlePaint.setTextSize(sp(ctx, 13f));
        r.titlePaint.setTypeface(r.bannerTitleTf);

        r.actionPaint.setTextSize(sp(ctx, 11.5f));
        r.actionPaint.setTypeface(r.bannerActionTf);

        String reasonTag = formatShortReason(dec.result);
        String labelRaw = Translator.get(Keys.FilterBannerLabel)
                + (reasonTag != null ? " \u00B7 " + reasonTag : "");
        String actionRaw = Translator.get(Keys.FilterTapToReveal);

        float padV = dpf(ctx, 3f);
        float innerPadStart = dpf(ctx, 12f);
        float innerPadEnd = dpf(ctx, 7f);
        float iconSize = dpf(ctx, 15f);
        float iconGap = dpf(ctx, 8f);
        float midGap = dpf(ctx, 10f);
        float actionPadH = dpf(ctx, 10f);
        float actionTextW = r.actionPaint.measureText(actionRaw);
        float actionChipW = actionTextW + actionPadH * 2f;
        float labelFullW = r.titlePaint.measureText(labelRaw);
        float desiredW = innerPadStart + iconSize + iconGap + labelFullW + midGap + actionChipW + innerPadEnd;

        int bgLeft = invokeIntMethod(cachedBgLeftMethod, cell, 0);
        int bgRight = invokeIntMethod(cachedBgRightMethod, cell, 0);
        float tailInset = dpf(ctx, 6f);
        float bubbleLeft;
        float bubbleRight;
        if (dec.outgoing) {
            bubbleRight = (!dec.isGroupedAlbumAnchor
                    && bgRight >= w - dpf(ctx, 20f) && bgRight <= w - dpf(ctx, 4f))
                    ? (bgRight - tailInset)
                    : (w - dpf(ctx, 14f));
            float maxW = Math.max(dpf(ctx, 140f), bubbleRight - dpf(ctx, 14f));
            float bubbleW = Math.min(maxW, Math.max(dpf(ctx, 160f), desiredW));
            bubbleLeft = bubbleRight - bubbleW;
        } else {
            if (bgLeft >= dpf(ctx, 44f) && bgLeft <= dpf(ctx, 72f)) {
                bubbleLeft = bgLeft + tailInset;
            } else if (hasAvatar) {
                bubbleLeft = dpf(ctx, 58f);
            } else if (bgLeft >= dpf(ctx, 4f) && bgLeft <= dpf(ctx, 20f)) {
                bubbleLeft = bgLeft + tailInset;
            } else {
                bubbleLeft = dpf(ctx, 14f);
            }
            float maxW = Math.max(dpf(ctx, 140f), w - bubbleLeft - dpf(ctx, 14f));
            float bubbleW = Math.min(maxW, Math.max(dpf(ctx, 160f), desiredW));
            bubbleRight = bubbleLeft + bubbleW;
        }

        r.tmpRect.set(bubbleLeft, padV, bubbleRight, h - padV);
        CellState cellState = getOrCreateCellState(cell);
        if (cellState != null) {
            cellState.compactBubbleRect.set(r.tmpRect);
            cellState.hasCompactBubbleRect = true;
        }

        // Draw Telegram's real MessageDrawable shell at compact 46dp height (preserving theme colors,
        // outgoing gradients, native bubbleRadius, curved tail, LiquidGlass opacity, and Deleted highlight)
        int shellTop = Math.max(0, Math.round(padV - dpf(ctx, 1.5f)));
        int shellBottom = Math.min(h, Math.round(h - padV + dpf(ctx, 2f)));
        int shellLeft;
        int shellRight;
        if (dec.outgoing) {
            shellLeft = Math.max(0, Math.round(bubbleLeft - dpf(ctx, 1.5f)));
            shellRight = Math.min(w, Math.round(bubbleRight + tailInset + dpf(ctx, 1f)));
        } else {
            shellLeft = Math.max(0, Math.round(bubbleLeft - tailInset - dpf(ctx, 1f)));
            shellRight = Math.min(w, Math.round(bubbleRight + dpf(ctx, 1.5f)));
        }
        r.tmpShellRect.set(shellLeft, shellTop, shellRight, shellBottom);

        if (!MessageBubblePipeline.drawNativeBubbleShell(
                cell, canvas, r.tmpShellRect, dec.outgoing, false, false, r.tmpShellResult)) {
            return;
        }
        boolean darkSurface = r.tmpShellResult.darkSurface;

        int titleColor;
        int iconColor;
        int actionTextColor;
        int actionChipBg;
        if (!darkSurface) {
            titleColor = 0xFF334155;
            iconColor = 0xFF64748B;
            actionTextColor = 0xFF2563EB;
            actionChipBg = Color.argb(24, 37, 99, 235);
        } else if (light) {
            // Light theme with saturated outgoing gradient bubble (e.g. Telegram Day Blue)
            titleColor = 0xF2FFFFFF;
            iconColor = 0xCCFFFFFF;
            actionTextColor = 0xFFFFFFFF;
            actionChipBg = Color.argb(48, 255, 255, 255);
        } else {
            titleColor = 0xFFE2E8F0;
            iconColor = 0xFF94A3B8;
            actionTextColor = 0xFF93C5FD;
            actionChipBg = Color.argb(40, 96, 165, 250);
        }
        r.titlePaint.setColor(titleColor);
        r.actionPaint.setColor(actionTextColor);
        r.pillBgPaint.setStyle(Paint.Style.FILL);

        float chipH = Math.min(r.tmpRect.height() - dpf(ctx, 12f), dpf(ctx, 26f));
        float chipTop = r.tmpRect.centerY() - chipH / 2f;
        float chipR = chipH / 2f;
        float maxLabelW = Math.max(
                dpf(ctx, 48f),
                r.tmpRect.width() - innerPadStart - iconSize - iconGap - midGap - actionChipW - innerPadEnd);
        CharSequence ellipsizedLabel = TextUtils.ellipsize(labelRaw, r.titlePaint, maxLabelW, TextUtils.TruncateAt.END);

        Paint.FontMetrics titleFm = r.titlePaint.getFontMetrics();
        float titleBaseline = r.tmpRect.centerY() - (titleFm.ascent + titleFm.descent) / 2f;
        Paint.FontMetrics actFm = r.actionPaint.getFontMetrics();
        float actBaseline = r.tmpRect.centerY() - (actFm.ascent + actFm.descent) / 2f;

        if (rtl) {
            float iconCx = r.tmpRect.right - innerPadStart - iconSize / 2f;
            drawEyeOffIcon(ctx, canvas, iconCx, r.tmpRect.centerY(), 0.88f, iconColor);

            r.titlePaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(
                    ellipsizedLabel, 0, ellipsizedLabel.length(),
                    r.tmpRect.right - innerPadStart - iconSize - iconGap, titleBaseline, r.titlePaint);

            float chipLeft = r.tmpRect.left + innerPadEnd;
            r.tmpChipRect.set(chipLeft, chipTop, chipLeft + actionChipW, chipTop + chipH);
            r.pillBgPaint.setColor(actionChipBg);
            canvas.drawRoundRect(r.tmpChipRect, chipR, chipR, r.pillBgPaint);

            r.actionPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(actionRaw, r.tmpChipRect.centerX(), actBaseline, r.actionPaint);
        } else {
            float iconCx = r.tmpRect.left + innerPadStart + iconSize / 2f;
            drawEyeOffIcon(ctx, canvas, iconCx, r.tmpRect.centerY(), 0.88f, iconColor);

            r.titlePaint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(
                    ellipsizedLabel, 0, ellipsizedLabel.length(),
                    r.tmpRect.left + innerPadStart + iconSize + iconGap, titleBaseline, r.titlePaint);

            float chipRight = r.tmpRect.right - innerPadEnd;
            r.tmpChipRect.set(chipRight - actionChipW, chipTop, chipRight, chipTop + chipH);
            r.pillBgPaint.setColor(actionChipBg);
            canvas.drawRoundRect(r.tmpChipRect, chipR, chipR, r.pillBgPaint);

            r.actionPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(actionRaw, r.tmpChipRect.centerX(), actBaseline, r.actionPaint);
        }
    }

    private static boolean hasVisibleAvatar(View cell) {
        return MessageBubblePipeline.hasVisibleAvatar(cell);
    }

    static CapturedBubbleShape getValidBubbleShape(View cell, Object rawMsgObj) {
        return getValidBubbleShape(getCellState(cell), cell, rawMsgObj);
    }

    private static CapturedBubbleShape getValidBubbleShape(CellState cellState, View cell, Object rawMsgObj) {
        if (cellState == null || cell == null || rawMsgObj == null) return null;
        CapturedBubbleShape shape = cellState.bubbleShape;
        if (shape == null || shape.rawMsgObj != rawMsgObj) return null;
        int tol = dp(cell.getContext(), 8f);
        if (shape.bounds.right > cell.getWidth() + tol || shape.bounds.bottom > cell.getHeight() + tol) {
            return null;
        }
        return shape;
    }

    private static void resolveBlurFallbackRect(View cell, RectF out) {
        Context ctx = cell.getContext();
        int w = cell.getWidth();
        int h = cell.getHeight();
        int bgL = invokeIntMethod(cachedBgLeftMethod, cell, 0);
        int bgT = invokeIntMethod(cachedBgTopMethod, cell, 0);
        int bgR = invokeIntMethod(cachedBgRightMethod, cell, 0);
        int bgB = invokeIntMethod(cachedBgBottomMethod, cell, 0);
        if (bgR - bgL >= dp(ctx, 48f) && bgB - bgT >= dp(ctx, 28f)
                && bgL >= -dp(ctx, 2f) && bgR <= w + dp(ctx, 4f)
                && bgT >= -dp(ctx, 2f) && bgB <= h + dp(ctx, 4f)) {
            out.set(Math.max(0f, bgL), Math.max(0f, bgT), Math.min(w, bgR), Math.min(h, bgB));
        } else {
            out.set(0f, 0f, Math.max(1f, w), Math.max(1f, h));
        }
    }

    static void drawBlurFilteredOverlay(
            View cell,
            Canvas canvas,
            Object blurEntry,
            CapturedBubbleShape shape,
            MatchResult result) {
        Context ctx = cell.getContext();
        int w = cell.getWidth();
        int h = cell.getHeight();
        if (w <= 0 || h <= 0) return;

        DrawResources r = res();
        boolean light = isLightThemeSafe();
        RectF bounds = r.tmpBlurBounds;
        if (shape != null) {
            bounds.set(shape.bounds);
        } else {
            resolveBlurFallbackRect(cell, bounds);
        }

        if (blurEntry != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Layer 1: crisp unblurred native Telegram bubble + curved tail + drop shadow (when drawn inside onDraw)
            BlurRenderNodeHelper.drawBgNodeIfPresent(canvas, blurEntry);
            // Layer 2: GPU-blurred message content strictly clipped to Telegram's exact MessageDrawable Path
            if (shape != null) {
                int save = canvas.save();
                canvas.clipPath(shape.path);
                BlurRenderNodeHelper.drawContentNode(canvas, blurEntry);
                r.scrimPaint.setStyle(Paint.Style.FILL);
                r.scrimPaint.setColor(light ? Color.argb(28, 255, 255, 255) : Color.argb(34, 14, 20, 28));
                canvas.drawPath(shape.path, r.scrimPaint);
                canvas.restoreToCount(save);
            } else {
                // Bubbleless message (sticker / round video note / big emoji) or album tile
                BlurRenderNodeHelper.drawContentNode(canvas, blurEntry);
            }
        } else {
            // Software canvas fallback: still matches exact native bubble Path when available
            r.scrimPaint.setStyle(Paint.Style.FILL);
            r.scrimPaint.setColor(light ? Color.argb(236, 238, 243, 250) : Color.argb(236, 24, 33, 45));
            if (shape != null) {
                canvas.drawPath(shape.path, r.scrimPaint);
            } else {
                float radius = Math.min(dpf(ctx, 16f), Math.min(bounds.width(), bounds.height()) * 0.42f);
                canvas.drawRoundRect(bounds, radius, radius, r.scrimPaint);
            }
        }

        // Compute visual body bounds for badge centering (nudge past ~6dp bubble tail protrusion)
        RectF badgeBounds = r.tmpBadgeBounds;
        badgeBounds.set(bounds);
        if (shape != null && badgeBounds.width() > dpf(ctx, 72f)) {
            float tailNudge = dpf(ctx, 6f);
            if (badgeBounds.left < w - badgeBounds.right) {
                badgeBounds.left += tailNudge;
            } else if (w - badgeBounds.right < badgeBounds.left) {
                badgeBounds.right -= tailNudge;
            }
        }
        drawBlurCenteredBadge(ctx, canvas, badgeBounds, light, result);
    }

    /**
     * Draws a Telegram-spoiler-style centered dark frosted capsule badge over a blurred message bubble.
     * Adapts automatically between a compact 2-line pill (tall/media bubbles) and a 1-line pill (short text).
     */
    private static void drawBlurCenteredBadge(
            Context ctx, Canvas canvas, RectF bubble, boolean light, MatchResult result) {
        DrawResources r = res();
        boolean rtl = Translator.isRtl();
        String reasonTag = formatShortReason(result);
        String primaryRaw = Translator.get(Keys.FilterBannerLabel)
                + (reasonTag != null ? " \u00B7 " + reasonTag : "");
        String actionRaw = Translator.get(Keys.FilterTapToReveal);

        float maxPillW = Math.max(dpf(ctx, 88f), bubble.width() - dpf(ctx, 24f));
        boolean twoLine = bubble.height() >= dpf(ctx, 76f);

        float iconSize = dpf(ctx, 16f);
        float iconGap = dpf(ctx, 9f);
        float padH = dpf(ctx, twoLine ? 15f : 12f);

        if (twoLine) {
            r.titlePaint.setTextSize(sp(ctx, 13f));
            r.titlePaint.setTypeface(r.bannerTitleTf);
            r.titlePaint.setColor(Color.WHITE);
            r.titlePaint.setTextAlign(Paint.Align.LEFT);

            r.actionPaint.setTextSize(sp(ctx, 11.5f));
            r.actionPaint.setTypeface(r.bannerActionTf);
            r.actionPaint.setColor(0xFF93C5FD);
            r.actionPaint.setTextAlign(Paint.Align.LEFT);

            float maxTextW = Math.max(dpf(ctx, 48f), maxPillW - padH * 2f - iconSize - iconGap);
            CharSequence line1 = TextUtils.ellipsize(primaryRaw, r.titlePaint, maxTextW, TextUtils.TruncateAt.END);
            CharSequence line2 = TextUtils.ellipsize(actionRaw, r.actionPaint, maxTextW, TextUtils.TruncateAt.END);
            float textW = Math.max(
                    r.titlePaint.measureText(line1, 0, line1.length()),
                    r.actionPaint.measureText(line2, 0, line2.length()));

            Paint.FontMetrics fm1 = r.titlePaint.getFontMetrics();
            Paint.FontMetrics fm2 = r.actionPaint.getFontMetrics();
            float h1 = fm1.descent - fm1.ascent;
            float h2 = fm2.descent - fm2.ascent;
            float lineGap = dpf(ctx, 2.5f);
            float padV = dpf(ctx, 10f);

            float pillW = Math.min(maxPillW, padH * 2f + iconSize + iconGap + textW);
            float pillH = Math.min(bubble.height() - dpf(ctx, 12f), padV * 2f + h1 + lineGap + h2);
            float left = bubble.centerX() - pillW / 2f;
            float top = bubble.centerY() - pillH / 2f;
            float pillR = dpf(ctx, 18f);

            r.tmpRect.set(left, top, left + pillW, top + pillH);
            r.pillBgPaint.setStyle(Paint.Style.FILL);
            r.pillBgPaint.setColor(light ? Color.argb(176, 18, 25, 36) : Color.argb(200, 10, 15, 24));
            canvas.drawRoundRect(r.tmpRect, pillR, pillR, r.pillBgPaint);

            r.pillBorderPaint.setStyle(Paint.Style.STROKE);
            r.pillBorderPaint.setStrokeWidth(Math.max(1f, dpf(ctx, 0.8f)));
            r.pillBorderPaint.setColor(Color.argb(52, 255, 255, 255));
            canvas.drawRoundRect(r.tmpRect, pillR, pillR, r.pillBorderPaint);

            float iconCx = rtl ? (r.tmpRect.right - padH - iconSize / 2f) : (r.tmpRect.left + padH + iconSize / 2f);
            drawEyeOffIcon(ctx, canvas, iconCx, r.tmpRect.centerY());

            float textBlockTop = r.tmpRect.centerY() - (h1 + lineGap + h2) / 2f;
            float y1 = textBlockTop - fm1.ascent;
            float y2 = textBlockTop + h1 + lineGap - fm2.ascent;
            if (rtl) {
                float textRight = r.tmpRect.right - padH - iconSize - iconGap;
                r.titlePaint.setTextAlign(Paint.Align.RIGHT);
                r.actionPaint.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(line1, 0, line1.length(), textRight, y1, r.titlePaint);
                canvas.drawText(line2, 0, line2.length(), textRight, y2, r.actionPaint);
            } else {
                float textLeft = r.tmpRect.left + padH + iconSize + iconGap;
                canvas.drawText(line1, 0, line1.length(), textLeft, y1, r.titlePaint);
                canvas.drawText(line2, 0, line2.length(), textLeft, y2, r.actionPaint);
            }
        } else {
            r.titlePaint.setTextSize(sp(ctx, 12f));
            r.titlePaint.setTypeface(r.bannerTitleTf);
            r.titlePaint.setColor(Color.WHITE);
            r.titlePaint.setTextAlign(Paint.Align.LEFT);

            float maxTextW = Math.max(dpf(ctx, 40f), maxPillW - padH * 2f - iconSize - iconGap);
            CharSequence line = TextUtils.ellipsize(primaryRaw, r.titlePaint, maxTextW, TextUtils.TruncateAt.END);
            float textW = r.titlePaint.measureText(line, 0, line.length());
            Paint.FontMetrics fm = r.titlePaint.getFontMetrics();

            float pillW = Math.min(maxPillW, padH * 2f + iconSize + iconGap + textW);
            float pillH = Math.min(bubble.height() - dpf(ctx, 6f), dpf(ctx, 30f));
            float left = bubble.centerX() - pillW / 2f;
            float top = bubble.centerY() - pillH / 2f;
            float pillR = pillH / 2f;

            r.tmpRect.set(left, top, left + pillW, top + pillH);
            r.pillBgPaint.setStyle(Paint.Style.FILL);
            r.pillBgPaint.setColor(light ? Color.argb(176, 18, 25, 36) : Color.argb(200, 10, 15, 24));
            canvas.drawRoundRect(r.tmpRect, pillR, pillR, r.pillBgPaint);

            r.pillBorderPaint.setStyle(Paint.Style.STROKE);
            r.pillBorderPaint.setStrokeWidth(Math.max(1f, dpf(ctx, 0.75f)));
            r.pillBorderPaint.setColor(Color.argb(50, 255, 255, 255));
            canvas.drawRoundRect(r.tmpRect, pillR, pillR, r.pillBorderPaint);

            float iconCx = rtl ? (r.tmpRect.right - padH - iconSize / 2f) : (r.tmpRect.left + padH + iconSize / 2f);
            drawEyeOffIcon(ctx, canvas, iconCx, r.tmpRect.centerY());

            float baseline = r.tmpRect.centerY() - (fm.ascent + fm.descent) / 2f;
            if (rtl) {
                r.titlePaint.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(line, 0, line.length(), r.tmpRect.right - padH - iconSize - iconGap, baseline, r.titlePaint);
            } else {
                canvas.drawText(line, 0, line.length(), r.tmpRect.left + padH + iconSize + iconGap, baseline, r.titlePaint);
            }
        }
    }

    public static boolean getActiveRehidePillRect(View cell, RectF out) {
        CellState st = getCellState(cell);
        if (st == null || !st.hasRehidePillRect || st.rehidePillRect.isEmpty()) {
            return false;
        }
        if (out != null) {
            out.set(st.rehidePillRect);
        }
        return true;
    }

    private static void clearRehideTracking(View cell) {
        CellState cellState = getCellState(cell);
        if (cellState != null) {
            cellState.clearRehideTracking();
        }
    }

    private static void syncRevealedSideButtonIfMoved(View cell) {
        CellState cellState = getCellState(cell);
        if (cellState == null || !cellState.hasRehideDrawnSide) return;
        float curX = invokeFloatMethod(cachedSideStartXMethod, cell, -1f);
        float curY = invokeFloatMethod(cachedSideStartYMethod, cell, -1f);
        if (Math.abs(curX - cellState.rehideDrawnSideX) > 1f
                || Math.abs(curY - cellState.rehideDrawnSideY) > 1f) {
            cellState.rehideDrawnSideX = curX;
            cellState.rehideDrawnSideY = curY;
            cell.postOnAnimation(cell::invalidate);
        }
    }

    static void drawRevealedRehidePill(View cell, Canvas canvas) {
        Context ctx = cell.getContext();
        int w = cell.getWidth();
        int h = cell.getHeight();
        if (w <= 0 || h <= 0) return;

        DrawResources r = res();
        boolean light = isLightThemeSafe();
        boolean rtl = Translator.isRtl();
        float size = dp(ctx, 32f);
        float radius = size / 2f;
        float hGap = dp(ctx, 10f);
        float vGap = dp(ctx, 8f);
        float edgePad = dp(ctx, 4f);

        int bgLeft = invokeIntMethod(cachedBgLeftMethod, cell, 0);
        int bgTop = invokeIntMethod(cachedBgTopMethod, cell, 0);
        int bgRight = invokeIntMethod(cachedBgRightMethod, cell, 0);
        int bgBottom = invokeIntMethod(cachedBgBottomMethod, cell, 0);
        float sideX = invokeFloatMethod(cachedSideStartXMethod, cell, -1f);
        float sideY = invokeFloatMethod(cachedSideStartYMethod, cell, -1f);

        // drawSideButton runs in parent dispatchDraw AFTER onDraw. Whenever a revealed cell
        // renders at a new height (e.g. just expanded from Compact), schedule one post-frame
        // resync so Frame 2 locks onto the fresh sideButtonStartX/Y even if sideX/Y held stale values.
        CellState cellState = getOrCreateCellState(cell);
        boolean awaitingSideSync = cellState == null || cellState.rehideSyncHeight != h;
        if (cellState != null) {
            if (awaitingSideSync) {
                cellState.rehideSyncHeight = h;
                cell.postOnAnimation(cell::invalidate);
            }
            cellState.hasRehideDrawnSide = true;
            cellState.rehideDrawnSideX = sideX;
            cellState.rehideDrawnSideY = sideY;
        }

        float anchorBottom = (bgBottom > bgTop && bgBottom <= h) ? bgBottom : h;
        float anchorTop = (bgTop >= 0 && bgTop < anchorBottom) ? bgTop : 0f;

        float cx;
        float cy;
        boolean insideBubble = false;

        boolean hasNativeSideBtn = sideX > 0f && sideX + size <= w + dp(ctx, 2f) && sideY >= 0f && sideY < h;
        if (hasNativeSideBtn) {
            // Stack cleanly in the exact same column as Telegram's native Forward side button
            cx = sideX + radius;
            boolean staleTopSideY = awaitingSideSync
                    && (anchorBottom - anchorTop) > size * 2.5f
                    && sideY < anchorTop + size;
            if (staleTopSideY) {
                cy = Math.max(anchorTop + radius + edgePad, anchorBottom - edgePad - size - vGap - radius);
            } else {
                float aboveCy = sideY - vGap - radius;
                float minTopCy = Math.max(edgePad, bgTop) + radius;
                if (aboveCy >= minTopCy - dp(ctx, 2f)) {
                    cy = aboveCy;
                } else if (sideX + size * 2f + dp(ctx, 6f) <= w - edgePad) {
                    cx = sideX + size + dp(ctx, 6f) + radius;
                    cy = sideY + radius;
                } else if (sideX - size - dp(ctx, 6f) >= edgePad && bgLeft > sideX) {
                    cx = sideX - dp(ctx, 6f) - radius;
                    cy = sideY + radius;
                } else {
                    cy = Math.max(radius + edgePad, aboveCy);
                }
            }
        } else {
            cy = Math.max(anchorTop + radius + edgePad, anchorBottom - edgePad - radius);
            if (bgRight > 0 && w - bgRight >= size + hGap + edgePad) {
                // Incoming / channel message: native right side gutter
                cx = bgRight + hGap + radius;
            } else if (bgLeft >= size + hGap + edgePad) {
                // Outgoing message: mirrored left side gutter
                cx = bgLeft - hGap - radius;
            } else {
                // Edge-to-edge fallback: tuck unobtrusively inside top-end corner
                insideBubble = true;
                cx = rtl ? (dp(ctx, 14f) + radius) : (w - dp(ctx, 14f) - radius);
                cy = Math.max(dp(ctx, 8f), anchorTop + dp(ctx, 8f)) + radius;
            }
        }

        // Clamp safely inside cell bounds
        cx = Math.max(radius + edgePad, Math.min(w - radius - edgePad, cx));
        cy = Math.max(radius + edgePad, Math.min(h - radius - edgePad, cy));

        // Translucent circle matching Telegram's native Forward side button (chat_actionBackground)
        r.pillBgPaint.setStyle(Paint.Style.FILL);
        if (insideBubble) {
            r.pillBgPaint.setColor(Color.argb(128, 0, 0, 0));
        } else {
            r.pillBgPaint.setColor(light ? Color.argb(66, 0, 0, 0) : Color.argb(104, 0, 0, 0));
        }

        if (cellState != null) {
            cellState.rehidePillRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
            cellState.hasRehidePillRect = true;
        }
        canvas.drawCircle(cx, cy, radius, r.pillBgPaint);

        drawEyeOffIcon(ctx, canvas, cx, cy);
    }

    /**
     * Draws a crisp native-style white eye-off (hide) vector icon centered at {@code (cx, cy)}.
     */
    private static void drawEyeOffIcon(Context ctx, Canvas canvas, float cx, float cy) {
        drawEyeOffIcon(ctx, canvas, cx, cy, 1f, Color.WHITE);
    }

    private static void drawEyeOffIcon(Context ctx, Canvas canvas, float cx, float cy, float scale, int color) {
        DrawResources r = res();
        float halfW = dpf(ctx, 7.8f * scale);
        float ctrlY = dpf(ctx, 6.2f * scale);
        float pupilR = dpf(ctx, 2.2f * scale);
        float slashR = dpf(ctx, 6.2f * scale);

        r.eyeIconPaint.setStyle(Paint.Style.STROKE);
        r.eyeIconPaint.setColor(color);
        r.eyeIconPaint.setStrokeWidth(Math.max(1.35f, dpf(ctx, 1.75f * scale)));
        r.eyeIconPaint.setStrokeCap(Paint.Cap.ROUND);
        r.eyeIconPaint.setStrokeJoin(Paint.Join.ROUND);

        // Eye contour (almond shape)
        r.eyePath.reset();
        r.eyePath.moveTo(cx - halfW, cy);
        r.eyePath.quadTo(cx, cy - ctrlY, cx + halfW, cy);
        r.eyePath.quadTo(cx, cy + ctrlY, cx - halfW, cy);
        canvas.drawPath(r.eyePath, r.eyeIconPaint);

        // Center pupil
        canvas.drawCircle(cx, cy, pupilR, r.eyeIconPaint);

        // Diagonal hide slash
        canvas.drawLine(cx - slashR, cy - slashR, cx + slashR, cy + slashR, r.eyeIconPaint);
    }

    static boolean isInsideHitBox(float left, float top, float right, float bottom, float slop, float x, float y) {
        return x >= left - slop && x <= right + slop
                && y >= top - slop && y <= bottom + slop;
    }

    private static boolean isInsideRehideHitBox(Context ctx, RectF pillRect, float x, float y) {
        return isInsideHitBox(pillRect.left, pillRect.top, pillRect.right, pillRect.bottom, dp(ctx, 8f), x, y);
    }

    static String formatShortReason(MatchResult result) {
        if (result == null) return null;
        if (result.kind == MatchKind.BLOCKED_USER) {
            return Translator.get(Keys.FilterReasonBlocked);
        }
        if (result.kind == MatchKind.SHADOW_BAN) {
            return Translator.get(Keys.FilterReasonShadowBan)
                    + (result.reason != null && !result.reason.isEmpty() ? ": " + result.reason : "");
        }
        if (result.reason != null && !result.reason.isEmpty()) {
            return result.reason;
        }
        return null;
    }

    private static Method findZeroArgMethod(Class<?> cls, String name, Class<?> retType) {
        Method m = ReflectHelper.findMethodInHierarchy(cls, name);
        if (m != null && m.getReturnType() == retType) {
            m.setAccessible(true);
            return m;
        }
        return null;
    }

    private static int invokeIntMethod(Method m, Object target, int def) {
        if (m == null || target == null) return def;
        try {
            Object v = m.invoke(target);
            return v instanceof Integer ? (Integer) v : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static float invokeFloatMethod(Method m, Object target, float def) {
        if (m == null || target == null) return def;
        try {
            Object v = m.invoke(target);
            return v instanceof Float ? (Float) v : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static Object getCellMessageObject(View cell) {
        return MessageBubblePipeline.getCellMessageObject(cell);
    }

    private static Object getCellGroup(View cell) {
        Field f = cachedGroupField;
        if (f == null) return null;
        try {
            return f.get(cell);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isLightThemeSafe() {
        return MessageBubblePipeline.isLightThemeSafe();
    }

    private static int dp(Context ctx, float v) {
        return AndroidHelpers.dp(ctx, v);
    }

    private static float dpf(Context ctx, float v) {
        return MessageBubblePipeline.dpf(ctx, v);
    }

    private static float sp(Context ctx, float v) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, v, ctx.getResources().getDisplayMetrics());
    }
}
