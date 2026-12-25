package com.magiii.televipnext.features.messages.menu;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.telegram.clients.ClientManager;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import android.os.SystemClock;

/**
 * Multi-client in-chat renderer for {@link ReadingCheckpoint} ("Read up to here" horizontal divider).
 * <p>
 * Hooks {@code ChatActivity}'s existing {@code ItemDecoration.getItemOffsets} to reserve vertical
 * space cleanly through AndroidX's own decoration pipeline (zero private {@code LayoutParams} hacks),
 * and draws a theme-aware capsule divider during {@code chatListView.dispatchDraw(Canvas)}.
 * Supports grouped-media albums using Telegram's authoritative {@code POSITION_FLAG_BOTTOM} bit.
 */
public final class ReadingCheckpointRenderer {

    static final int POSITION_FLAG_BOTTOM = 8;
    private static final int DIVIDER_HEIGHT_DP = 36;
    private static final int TAG_LIST_ENTRY = 0x54565243;

    private static volatile boolean initialized = false;
    private static volatile Class<?> cachedMsgCellClass;
    private static PendingCenteredJump pendingCenteredJump;

    private static final class PendingCenteredJump {
        final ReadingCheckpoint target;
        final long deadline = SystemClock.uptimeMillis() + 18000L;
        WeakReference<ViewGroup> list;
        boolean nativeRequested;
        int adjustments;
        long nativeAt;
        final CheckpointJumpSettle settle = new CheckpointJumpSettle();
        Method scrollStateMethod;
        ViewTreeObserver frameObserver;
        ViewTreeObserver.OnPreDrawListener frameGate;
        long frameGateUntil;
        int nativeTargetId;
        boolean historyRetried;

        PendingCenteredJump(ReadingCheckpoint target) { this.target = target; }
    }


    private static final class ListChatEntry {
        final WeakReference<Object> chatRef;
        int account;
        long dialogId;
        long topicId;
        int cachedEpoch = Integer.MIN_VALUE;
        ReadingCheckpoint cachedCheckpoint;
        ReadingCheckpoint boundaryCheckpoint;
        CheckpointBoundary boundary;
        CheckpointBoundary verifiedBoundary;
        long boundaryCheckedAt;
        boolean historyRequested;
        boolean refreshQueued;
        int lastLoadedCount = -1;
        Object firstLoaded, lastLoaded;
        boolean lastAnchorPresent;

        ListChatEntry(Object chat) {
            this.chatRef = new WeakReference<>(chat);
        }
    }

    private static final Map<ViewGroup, ListChatEntry> LIST_TO_CHAT =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Method> HOOKED_OFFSET_METHODS =
            Collections.synchronizedSet(new HashSet<>());
    private static final Set<Method> HOOKED_DRAW_METHODS =
            Collections.synchronizedSet(new HashSet<>());

    private static Paint linePaint;
    private static Paint pillBgPaint;
    private static Paint pillStrokePaint;
    private static Paint textPaint;
    private static Paint iconPaint;
    private static RectF pillRect;
    private static Path iconPath;
    private static Typeface cachedMediumTf;
    private static boolean cachedStyleInit;
    private static boolean cachedLight;
    private static UiDesign.Palette cachedPalette;
    private static String cachedLangCode;
    private static String cachedLabel;
    private static float cachedDensity = -1f;
    private static float cachedLabelWidth = -1f;
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method> GET_MSG_OBJ_METHOD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Method> INVALIDATE_DECOR_METHOD_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Method MISSING_METHOD_SENTINEL;

    static {
        Method mm = null;
        try {
            mm = ReadingCheckpointRenderer.class.getDeclaredMethod("ensurePaints");
        } catch (Throwable ignored) {}
        MISSING_METHOD_SENTINEL = mm;
    }

    private static void ensurePaints() {
        if (linePaint != null) return;
        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pillStrokePaint.setStyle(Paint.Style.STROKE);
        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        iconPaint.setStyle(Paint.Style.FILL);
        pillRect = new RectF();
        iconPath = new Path();
        cachedMediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        textPaint.setTypeface(cachedMediumTf);
    }

    private ReadingCheckpointRenderer() {}

    public static synchronized void init() {
        if (initialized) return;
        try {
            ActiveChatTracker.registerCreateViewAnyListener((chatFrag, account, dialogId) -> {
                if (chatFrag != null) {
                    attachToChatActivity(chatFrag);
                }
            });
            initialized = true;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Refreshes item decoration offsets and redraws any open chat matching {@code (account, dialogId)}.
     */
    public static void notifyCheckpointChanged(int account, long dialogId, long topicId) {
        MainThread.post(() -> {
            boolean hasAny = MessageBookmarksStore.hasAnyCheckpoints();
            List<ViewGroup> targets = new ArrayList<>();
            synchronized (LIST_TO_CHAT) {
                for (Map.Entry<ViewGroup, ListChatEntry> e : LIST_TO_CHAT.entrySet()) {
                    ViewGroup lv = e.getKey();
                    ListChatEntry entry = e.getValue();
                    Object chat = entry != null ? entry.chatRef.get() : null;
                    if (lv == null || chat == null) continue;
                    if (hasAny) {
                        ensureListHooks(lv);
                    }
                    try {
                        ChatActivity ca = new ChatActivity(chat);
                        if (ca.getCurrentAccount() == account
                                && (dialogId == 0L || ca.getDialogId() == dialogId)) {
                            targets.add(lv);
                        }
                    } catch (Throwable ignored) {}
                }
            }
            for (ViewGroup lv : targets) {
                lv.post(() -> {
                    if (!lv.isAttachedToWindow()) return;
                    if (!invokeInvalidateItemDecorations(lv)) {
                        lv.requestLayout();
                    }
                    lv.invalidate();
                });
            }
        });
    }

    private static void attachToChatActivity(Object chatActivity) {
        try {
            Object lvObj = MappedReflect.getObject(chatActivity, "ChatActivity", "chatListView");
            if (!(lvObj instanceof ViewGroup)) return;
            ViewGroup listView = (ViewGroup) lvObj;
            ListChatEntry entry = new ListChatEntry(chatActivity);
            listView.setTag(TAG_LIST_ENTRY, entry);
            LIST_TO_CHAT.put(listView, entry);
            if (MessageBookmarksStore.hasAnyCheckpoints()) {
                ensureListHooks(listView);
            }
            PendingCenteredJump jump = pendingCenteredJump;
            if (jump != null) bindCenteredJump(jump, chatActivity, listView);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /** Native message loading first, then align the actual rendered reading boundary. */
    public static void requestCenteredJump(ReadingCheckpoint target, Object currentChat) {
        if (!ClientManager.is(ClientManager.Client.Nekogram)) return;
        PendingCenteredJump previous = pendingCenteredJump;
        if (previous != null) releaseFrameGate(previous);
        PendingCenteredJump jump = new PendingCenteredJump(target);
        pendingCenteredJump = jump;
        if (currentChat != null) {
            Object list = MappedReflect.getObject(currentChat, "ChatActivity", "chatListView");
            if (list instanceof ViewGroup) bindCenteredJump(jump, currentChat, (ViewGroup) list);
        }
    }

    private static boolean sameCheckpoint(ReadingCheckpoint left, ReadingCheckpoint right) {
        return left != null && right != null && left.account == right.account
                && left.dialogId == right.dialogId && left.topicId == right.topicId
                && left.messageId == right.messageId && left.groupedId == right.groupedId;
    }

    private static void bindCenteredJump(PendingCenteredJump jump, Object chat, ViewGroup list) {
        if (pendingCenteredJump != jump || android.os.SystemClock.uptimeMillis() > jump.deadline) return;
        ChatActivity ca = new ChatActivity(chat);
        if (ca.getCurrentAccount() != jump.target.account || ca.getDialogId() != jump.target.dialogId) return;
        ViewGroup bound = jump.list == null ? null : jump.list.get();
        if (bound == list) return;
        if (bound != null && bound.isShown()) return;
        releaseFrameGate(jump);
        jump.list = new WeakReference<>(list);
        jump.nativeRequested = false;
        jump.nativeAt = 0L;
        jump.nativeTargetId = 0;
        jump.historyRetried = false;
        jump.adjustments = 0;
        jump.settle.reset();
        jump.scrollStateMethod = ReflectHelper.findMethodInHierarchy(list.getClass(), "getScrollState");
        list.postDelayed(() -> advanceCenteredJump(jump, list, new WeakReference<>(chat)), 150L);
    }

    private static void finishCenteredJump(PendingCenteredJump jump, String result) {
        if (pendingCenteredJump != jump) return;
        pendingCenteredJump = null;
        releaseFrameGate(jump);
        Logger.l("CheckpointJump: " + result + ", adjustments=" + jump.adjustments);
    }

    /** Suppress intermediate jump frames until alignment settles, with a bounded timeout. */
    private static void installFrameGate(PendingCenteredJump jump, ViewGroup list) {
        if (jump.frameGate != null) return;
        ViewTreeObserver observer = list.getViewTreeObserver();
        if (!observer.isAlive()) return;
        jump.frameGateUntil = SystemClock.uptimeMillis() + 2500L;
        jump.frameObserver = observer;
        jump.frameGate = () -> {
            if (pendingCenteredJump != jump || !list.isAttachedToWindow()
                    || !list.isShown() || SystemClock.uptimeMillis() >= jump.frameGateUntil) {
                releaseFrameGate(jump);
                return true;
            }
            return false;
        };
        observer.addOnPreDrawListener(jump.frameGate);
        list.postDelayed(() -> {
            if (jump.frameGate != null && SystemClock.uptimeMillis() >= jump.frameGateUntil) {
                Logger.l("CheckpointJump: frame gate timeout");
                releaseFrameGate(jump);
            }
        }, 2550L);
    }

    private static void releaseFrameGate(PendingCenteredJump jump) {
        ViewTreeObserver observer = jump.frameObserver;
        ViewTreeObserver.OnPreDrawListener gate = jump.frameGate;
        jump.frameObserver = null;
        jump.frameGate = null;
        if (observer != null && observer.isAlive() && gate != null) {
            observer.removeOnPreDrawListener(gate);
        }
        ViewGroup list = jump.list == null ? null : jump.list.get();
        if (list != null) list.postInvalidateOnAnimation();
    }

    private static boolean nativeScrollInProgress(PendingCenteredJump jump, ViewGroup list) {
        // Geometry settling also handles hosts with an obfuscated scroll-state getter.
        if (jump.scrollStateMethod == null) return false;
        try {
            Object state = jump.scrollStateMethod.invoke(list);
            return state instanceof Integer && ((Integer) state) != 0;
        } catch (Throwable ignored) {
            jump.scrollStateMethod = null;
            return false;
        }
    }

    private static void advanceCenteredJump(PendingCenteredJump jump, ViewGroup list, WeakReference<Object> chatRef) {
        if (pendingCenteredJump != jump || jump.list == null || jump.list.get() != list) return;
        long now = SystemClock.uptimeMillis();
        if (now > jump.deadline || jump.adjustments >= 24) {
            finishCenteredJump(jump, "timeout");
            return;
        }
        Object chat = chatRef.get();
        if (chat == null) { finishCenteredJump(jump, "chat gone"); return; }
        try {
            ChatActivity ca = new ChatActivity(chat);
            if (ca.getCurrentAccount() != jump.target.account || ca.getDialogId() != jump.target.dialogId) {
                finishCenteredJump(jump, "chat changed");
                return;
            }
            if (ca.getTopicId() == jump.target.topicId && list.isAttachedToWindow()
                    && list.isShown() && list.getHeight() > 0 && list.getChildCount() > 0) {
                ReadingCheckpoint current = MessageBookmarksStore.getCheckpoint(jump.target.account,
                        jump.target.dialogId, jump.target.topicId);
                if (!sameCheckpoint(current, jump.target)) { finishCenteredJump(jump, "checkpoint changed"); return; }
                CheckpointBoundary boundary = resolveBoundary(list, jump.target);
                float line = dividerCenterY(list, jump.target, boundary);
                Rect visible = new Rect();
                boolean hasViewport = list.getLocalVisibleRect(visible);
                int top = Math.max(visible.top, list.getPaddingTop());
                int bottom = Math.min(visible.bottom, list.getHeight() - list.getPaddingBottom());
                if (hasViewport && bottom > top) {
                    if (!jump.nativeRequested) {
                        jump.nativeRequested = true;
                        installFrameGate(jump, list);
                        if (!Float.isFinite(line)) {
                            jump.nativeAt = now;
                            Logger.l("CheckpointJump: native load");
                            jump.nativeTargetId = boundary.id;
                            ca.scrollToMessageId(boundary.id, 0, false, 0, true, 0);
                        } else {
                            Logger.l("CheckpointJump: boundary already attached");
                        }
                        jump.settle.reset();
                    } else {
                        boolean hasLine = Float.isFinite(line);
                        float anchor = hasLine ? line : visibleCheckpointMemberY(list, boundary);
                        if (!hasLine && !Float.isFinite(anchor) && jump.nativeAt != 0L
                                && now - jump.nativeAt >= 650L && !jump.historyRetried) {
                            ListChatEntry entry = listEntry(list);
                            if (entry != null) {
                                requestHistoryBoundary(list, entry, jump.target);
                                if (boundary.id != jump.nativeTargetId) {
                                    jump.historyRetried = true;
                                    jump.nativeTargetId = boundary.id;
                                    jump.nativeAt = now;
                                    Logger.l("CheckpointJump: resolved replacement boundary");
                                    jump.settle.reset();
                                    ca.scrollToMessageId(boundary.id, 0, false, 0, true, 0);
                                }
                            }
                        }
                        boolean busy = nativeScrollInProgress(jump, list)
                                || list.isLayoutRequested()
                                || (jump.nativeAt != 0L && now - jump.nativeAt < 80L);
                        int delta = hasLine ? CheckpointJumpGeometry.scrollDelta(line, top, bottom) : 0;
                        int tolerance = Math.max(2, AndroidHelpers.dp(list.getContext(), 3));
                        boolean centered = hasLine && Math.abs(delta) <= tolerance;
                        boolean clamped = hasLine && line >= top && line <= bottom
                                && !centered && !list.canScrollVertically(Integer.signum(delta));
                        long stableFor = jump.settle.observe(now, anchor, top, bottom, hasLine,
                                centered || clamped, busy);
                        if (stableFor >= CheckpointJumpSettle.VERIFY_MS && (centered || clamped)) {
                            finishCenteredJump(jump, centered ? "centered" : "edge clamped");
                            return;
                        }
                        if (stableFor >= CheckpointJumpSettle.ADJUST_MS && !centered && !clamped) {
                            int step = hasLine ? delta : Math.max(1, (bottom - top) / 2);
                            if (step != 0 && list.canScrollVertically(Integer.signum(step))) {
                                Logger.l("CheckpointJump: " + (hasLine ? "align" : "seek album end") + " delta=" + step);
                                list.scrollBy(0, step);
                                jump.adjustments++;
                                jump.settle.reset();
                            }
                        }
                    }
                } else {
                    jump.settle.reset();
                }
            } else {
                jump.settle.reset();
            }
        } catch (Throwable error) {
            Logger.e(error);
            finishCenteredJump(jump, "error");
            return;
        }
        list.postDelayed(() -> advanceCenteredJump(jump, list, chatRef), 32L);
    }

    private static float visibleCheckpointMemberY(ViewGroup list, CheckpointBoundary boundary) {
        float bottom = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < list.getChildCount(); i++) {
            View v = list.getChildAt(i);
            if (v == null || v.getBottom() <= 0 || v.getTop() >= list.getHeight()) continue;
            Class<?> cellClass = getChatMessageCellClass();
            if (cellClass == null || !cellClass.isInstance(v)) continue;
            Object obj = readCellMessageObject(v);
            if (obj == null) continue;
            Object owner = MappedReflect.getObject(obj, "MessageObject", "messageOwner");
            if (owner == null) continue;
            int id = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
            long group = MappedReflect.getLong(owner, "TLRPC$Message", "grouped_id", 0L);
            if (id == boundary.id || (boundary.group != 0 && group == boundary.group)) bottom = Math.max(bottom, v.getBottom() + v.getTranslationY());
        }
        return bottom == Float.NEGATIVE_INFINITY ? Float.NaN : bottom;
    }

    private static void ensureListHooks(ViewGroup listView) {
        if (listView == null) return;
        hookListItemDecorationOffsets(listView);
        hookListDispatchDraw(listView);
    }

    private static void hookListItemDecorationOffsets(ViewGroup listView) {
        Method offsetsMethod = findInstalledItemOffsetsMethod(listView);
        if (offsetsMethod == null) return;
        synchronized (HOOKED_OFFSET_METHODS) {
            if (!HOOKED_OFFSET_METHODS.add(offsetsMethod)) return;
        }
        HMethod.hookMethod(offsetsMethod, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!MessageBookmarksStore.hasAnyCheckpoints()) return;
                if (param.args == null || param.args.length < 3) return;
                if (!(param.args[0] instanceof Rect) || !(param.args[1] instanceof View)
                        || !(param.args[2] instanceof ViewGroup)) {
                    return;
                }
                Rect outRect = (Rect) param.args[0];
                ViewGroup parent = (ViewGroup) param.args[2];
                ReadingCheckpoint cp = resolveCheckpointForList(parent);
                if (cp == null) return;

                View child = (View) param.args[1];
                CheckpointBoundary boundary = resolveBoundary(parent, cp);
                // Do not alter the negative overlap between album rows.
                if (boundary.before ? outRect.top < 0 : outRect.bottom < 0) return;
                if (isBoundaryCell(child, cp, boundary)) {
                    int gap = AndroidHelpers.dp(child.getContext(), DIVIDER_HEIGHT_DP);
                    if (boundary.before) outRect.top += gap;
                    else outRect.bottom += gap;
                }
            }
        });
    }

    private static void hookListDispatchDraw(ViewGroup listView) {
        Method dispatchDraw = ReflectHelper.findMethodInHierarchy(
                listView.getClass(), "dispatchDraw", false, Canvas.class);
        if (dispatchDraw == null) return;
        synchronized (HOOKED_DRAW_METHODS) {
            if (!HOOKED_DRAW_METHODS.add(dispatchDraw)) return;
        }
        HMethod.hookMethod(dispatchDraw, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!MessageBookmarksStore.hasAnyCheckpoints()) return;
                if (!(param.thisObject instanceof ViewGroup)
                        || param.args == null || param.args.length < 1
                        || !(param.args[0] instanceof Canvas)) {
                    return;
                }
                ViewGroup lv = (ViewGroup) param.thisObject;
                ReadingCheckpoint cp = resolveCheckpointForList(lv);
                if (cp == null) return;
                drawDividerIfVisible(lv, (Canvas) param.args[0], cp);
            }
        });
    }

    private static ReadingCheckpoint resolveCheckpointForList(ViewGroup listView) {
        if (listView == null) return null;
        Object tag = listView.getTag(TAG_LIST_ENTRY);
        ListChatEntry entry = tag instanceof ListChatEntry ? (ListChatEntry) tag : LIST_TO_CHAT.get(listView);
        if (entry == null) return null;
        int epoch = MessageBookmarksStore.getCheckpointEpoch();
        if (entry.cachedEpoch == epoch && entry.dialogId != 0L) {
            return entry.cachedCheckpoint;
        }
        Object chat = entry.chatRef.get();
        if (chat == null) return null;
        try {
            if (entry.dialogId == 0L) {
                ChatActivity ca = new ChatActivity(chat);
                long dialogId = ca.getDialogId();
                if (dialogId == 0L) return null;
                entry.account = ca.getCurrentAccount();
                entry.dialogId = dialogId;
                entry.topicId = ca.getTopicId();
            }
            ReadingCheckpoint cp = MessageBookmarksStore.getCheckpoint(entry.account, entry.dialogId, entry.topicId);
            entry.cachedCheckpoint = cp;
            entry.cachedEpoch = epoch;
            return cp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static ListChatEntry listEntry(ViewGroup list) {
        Object tag = list.getTag(TAG_LIST_ENTRY);
        return tag instanceof ListChatEntry ? (ListChatEntry) tag : LIST_TO_CHAT.get(list);
    }

    private static CheckpointBoundary resolveBoundary(ViewGroup list, ReadingCheckpoint cp) {
        if (!ClientManager.is(ClientManager.Client.Nekogram)) return CheckpointBoundary.original(cp);
        ListChatEntry entry = listEntry(list);
        if (entry == null) return CheckpointBoundary.original(cp);
        if (!sameCheckpoint(cp, entry.boundaryCheckpoint)) {
            entry.boundaryCheckpoint = cp;
            entry.boundary = CheckpointBoundary.original(cp);
            entry.verifiedBoundary = null;
            entry.historyRequested = false;
            entry.boundaryCheckedAt = 0;
            entry.lastLoadedCount = -1;
            entry.lastAnchorPresent = false;
        }
        long now = SystemClock.uptimeMillis();
        Object chat = entry.chatRef.get();
        Object raw = MappedReflect.getObjectOptional(chat, "ChatActivity", "messages");
        if (!(raw instanceof List)) return entry.boundary;
        List<?> items = (List<?>) raw;
        int count = items.size();
        Object first = count == 0 ? null : items.get(0);
        Object last = count == 0 ? null : items.get(count - 1);
        if (entry.boundaryCheckedAt != 0 && count == entry.lastLoadedCount
                && first == entry.firstLoaded && last == entry.lastLoaded
                && now - entry.boundaryCheckedAt < 1000L) return entry.boundary;
        entry.boundaryCheckedAt = now;
        entry.lastLoadedCount = count;
        entry.firstLoaded = first;
        entry.lastLoaded = last;
        List<CheckpointBoundary> loaded = new ArrayList<>();
        int newest = 0;
        boolean anchorPresent = false;
        for (Object item : items) {
            Object owner = MappedReflect.getObjectOptional(item, "MessageObject", "messageOwner");
            if (owner == null) continue;
            int id = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
            if (id <= 0 || new com.magiii.televipnext.telegram.virtuals.messenger.MessageObject(item).getDialogId() != cp.dialogId) continue;
            long group = MappedReflect.getLong(owner, "TLRPC$Message", "grouped_id", 0L);
            loaded.add(new CheckpointBoundary(id, group, false));
            if (cp.matchesMessage(id, group) || id == entry.boundary.id
                    || (entry.boundary.group != 0 && group == entry.boundary.group)) anchorPresent = true;
            newest = Math.max(newest, id);
        }
        if (entry.lastAnchorPresent && !anchorPresent && !loaded.isEmpty()) {
            entry.verifiedBoundary = null;
            entry.historyRequested = false;
        }
        entry.lastAnchorPresent = anchorPresent;
        Object ended = MappedReflect.getObjectOptional(chat, "ChatActivity", "endReached");
        boolean oldestComplete = ended instanceof boolean[] && ((boolean[]) ended).length > 0
                && ((boolean[]) ended)[0];
        CheckpointBoundary next = CheckpointBoundary.locate(cp, loaded, entry.verifiedBoundary, oldestComplete);
        if (!next.same(entry.boundary)) {
            entry.boundary = next;
            queueBoundaryRefresh(list, entry);
        }
        if (newest > 0 && cp.messageId > newest && next.id == cp.messageId) {
            requestHistoryBoundary(list, entry, cp);
        }
        return entry.boundary;
    }

    private static void requestHistoryBoundary(ViewGroup list, ListChatEntry entry, ReadingCheckpoint cp) {
        if (entry.historyRequested) return;
        entry.historyRequested = true;
        CheckpointHistoryLookup.find(cp, result -> {
            if (!sameCheckpoint(cp, entry.boundaryCheckpoint) || listEntry(list) != entry) return;
            if (result != null) {
                entry.verifiedBoundary = result;
                entry.boundaryCheckedAt = 0;
                Logger.l("CheckpointJump: history boundary resolved");
                queueBoundaryRefresh(list, entry);
            }
        });
    }

    private static void queueBoundaryRefresh(ViewGroup list, ListChatEntry entry) {
        if (entry.refreshQueued) return;
        entry.refreshQueued = true;
        list.post(() -> {
            entry.refreshQueued = false;
            if (listEntry(list) != entry || !list.isAttachedToWindow()) return;
            if (!invokeInvalidateItemDecorations(list)) list.requestLayout();
            list.invalidate();
        });
    }

    private static boolean isBoundaryCell(View view, ReadingCheckpoint cp, CheckpointBoundary boundary) {
        if (boundary.id == cp.messageId && boundary.group == cp.groupedId && !boundary.before) {
            return isCheckpointDividerCell(view, cp);
        }
        ReadingCheckpoint anchor = new ReadingCheckpoint(cp.account, cp.dialogId, cp.topicId,
                boundary.id, boundary.group, "", "", cp.savedAtMs);
        if (!boundary.before) return isCheckpointDividerCell(view, anchor);
        if (view == null || getChatMessageCellClass() == null || !getChatMessageCellClass().isInstance(view)) return false;
        Object message = readCellMessageObject(view);
        Object owner = MappedReflect.getObjectOptional(message, "MessageObject", "messageOwner");
        if (owner == null) return false;
        int id = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
        long group = MappedReflect.getLong(owner, "TLRPC$Message", "grouped_id", 0L);
        if (boundary.group != 0 && boundary.group == group) {
            Object pos = MappedReflect.getObjectOptional(view, "ChatMessageCell", "currentPosition");
            if (pos != null && MappedReflect.probeField(pos.getClass(), "GroupedMessagePosition", "flags") != null) {
                return (MappedReflect.getInt(pos, "GroupedMessagePosition", "flags", 0) & 4) != 0;
            }
        }
        return id == boundary.id;
    }

    private static boolean isCheckpointDividerCell(View view, ReadingCheckpoint cp) {
        if (view == null || cp == null) return false;
        Class<?> msgCellCls = getChatMessageCellClass();
        if (msgCellCls == null || !msgCellCls.isInstance(view)) return false;

        Object msgObj = readCellMessageObject(view);
        if (msgObj == null) return false;
        Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (owner == null) return false;
        int msgId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
        long groupedId = MappedReflect.getLong(owner, "TLRPC$Message", "grouped_id", 0L);

        boolean hasGroupPos = false;
        int posFlags = 0;
        if (cp.groupedId != 0L && groupedId == cp.groupedId) {
            Object pos = MappedReflect.getObjectOptional(view, "ChatMessageCell", "currentPosition");
            if (pos != null && MappedReflect.probeField(pos.getClass(), "GroupedMessagePosition", "flags") != null) {
                hasGroupPos = true;
                posFlags = MappedReflect.getInt(pos, "GroupedMessagePosition", "flags", 0);
            }
        }
        return shouldAttachDividerToCell(cp, msgId, groupedId, hasGroupPos, posFlags);
    }

    /**
     * Pure decision rule for whether a chat cell sits at the bottom boundary of {@code checkpoint}.
     * For grouped-media albums, attaches only to bottom-row cells ({@code POSITION_FLAG_BOTTOM}),
     * falling back to exact message ID match if position metadata is unavailable.
     */
    static boolean shouldAttachDividerToCell(
            ReadingCheckpoint checkpoint,
            int cellMessageId,
            long cellGroupedId,
            boolean hasGroupPosition,
            int groupPositionFlags) {
        if (checkpoint == null || cellMessageId <= 0) return false;
        if (checkpoint.groupedId != 0L && cellGroupedId != 0L) {
            if (cellGroupedId != checkpoint.groupedId) return false;
            return hasGroupPosition
                    ? (groupPositionFlags & POSITION_FLAG_BOTTOM) != 0
                    : cellMessageId == checkpoint.messageId;
        }
        return cellMessageId == checkpoint.messageId;
    }

    private static float dividerCenterY(ViewGroup listView, ReadingCheckpoint cp, CheckpointBoundary boundary) {
        float edge = boundary.before ? Float.POSITIVE_INFINITY : Float.NEGATIVE_INFINITY;
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (isBoundaryCell(child, cp, boundary)) {
                float y = (boundary.before ? child.getTop() : child.getBottom()) + child.getTranslationY();
                if (boundary.before ? y < edge : y > edge) edge = y;
            }
        }
        if (!Float.isFinite(edge)) return Float.NaN;
        return edge + AndroidHelpers.dp(listView.getContext(), DIVIDER_HEIGHT_DP) * (boundary.before ? -0.5f : 0.5f);
    }

    static boolean shouldRefreshLabel(boolean nekogram, String label, String langCode, String cachedLangCode) {
        if (nekogram) return label == null || !java.util.Objects.equals(langCode, cachedLangCode);
        return (label == null || langCode == null) ? cachedLangCode != null : !langCode.equals(cachedLangCode);
    }

    private static void drawDividerIfVisible(ViewGroup listView, Canvas canvas, ReadingCheckpoint cp) {
        float centerY = dividerCenterY(listView, cp, resolveBoundary(listView, cp));
        if (Float.isNaN(centerY)) return;
        Context ctx = listView.getContext();
        int gapPx = AndroidHelpers.dp(ctx, DIVIDER_HEIGHT_DP);
        int listW = listView.getWidth();
        int listH = listView.getHeight();
        if (listW <= 0 || centerY + gapPx < 0f || centerY - gapPx > listH) return;

        ensurePaints();
        boolean light = Theme.isLight();
        String langCode = Translator.getCurrentLangCode();
        float density = ctx.getResources().getDisplayMetrics().density;
        if (!cachedStyleInit || light != cachedLight || cachedPalette == null) {
            cachedStyleInit = true;
            cachedLight = light;
            cachedPalette = UiDesign.Palette.of(light);
        }
        if (shouldRefreshLabel(ClientManager.is(ClientManager.Client.Nekogram),
                cachedLabel, langCode, cachedLangCode)) {
            cachedLangCode = langCode;
            cachedLabel = Translator.get(Keys.ReadingCheckpointDivider);
            cachedLabelWidth = -1f;
        }
        if (density != cachedDensity || cachedLabelWidth < 0f) {
            cachedDensity = density;
            textPaint.setTextSize(12f * density);
            cachedLabelWidth = textPaint.measureText(cachedLabel);
        }
        UiDesign.Palette palette = cachedPalette;
        int accent = palette.accentBlue;
        String label = cachedLabel;
        textPaint.setColor(light ? 0xE61F2937 : 0xF2F3F4F6);

        float textW = cachedLabelWidth;
        float iconW = 8.5f * density;
        float iconH = 11f * density;
        float iconGap = 5.5f * density;
        float padH = 11f * density;
        float pillH = 24f * density;
        float pillW = padH * 2f + iconW + iconGap + textW;
        float pillLeft = (listW - pillW) * 0.5f;
        float pillRight = pillLeft + pillW;
        float pillTop = centerY - pillH * 0.5f;
        float pillBottom = centerY + pillH * 0.5f;

        float marginH = 16f * density;
        float lineGap = 10f * density;
        linePaint.setColor((accent & 0x00FFFFFF) | (light ? 0x55000000 : 0x66000000));
        linePaint.setStrokeWidth(Math.max(1f, 1f * density));
        if (pillLeft - lineGap > marginH) {
            canvas.drawLine(marginH, centerY, pillLeft - lineGap, centerY, linePaint);
        }
        if (listW - marginH > pillRight + lineGap) {
            canvas.drawLine(pillRight + lineGap, centerY, listW - marginH, centerY, linePaint);
        }

        pillBgPaint.setColor(light ? 0xEBFFFFFF : 0xD91E242E);
        pillStrokePaint.setColor((accent & 0x00FFFFFF) | (light ? 0x44000000 : 0x55000000));
        pillStrokePaint.setStrokeWidth(Math.max(1f, 0.8f * density));
        pillRect.set(pillLeft, pillTop, pillRight, pillBottom);
        float radius = pillH * 0.5f;
        canvas.drawRoundRect(pillRect, radius, radius, pillBgPaint);
        canvas.drawRoundRect(pillRect, radius, radius, pillStrokePaint);

        float iconX = pillLeft + padH;
        float iconY = centerY - iconH * 0.5f;
        iconPath.rewind();
        iconPath.moveTo(iconX, iconY);
        iconPath.lineTo(iconX + iconW, iconY);
        iconPath.lineTo(iconX + iconW, iconY + iconH);
        iconPath.lineTo(iconX + iconW * 0.5f, iconY + iconH * 0.72f);
        iconPath.lineTo(iconX, iconY + iconH);
        iconPath.close();
        iconPaint.setColor(accent);
        canvas.drawPath(iconPath, iconPaint);

        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textBaseline = centerY - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(label, iconX + iconW + iconGap, textBaseline, textPaint);
    }

    private static boolean invokeInvalidateItemDecorations(ViewGroup listView) {
        try {
            Class<?> cls = listView.getClass();
            Method m = INVALIDATE_DECOR_METHOD_CACHE.get(cls);
            if (m == null) {
                String mapped = Obfuscate.getMethodName("RecyclerView", "invalidateItemDecorations");
                Method found = null;
                for (String name : new String[]{mapped, "invalidateItemDecorations"}) {
                    if (name == null || name.isEmpty()) continue;
                    Method cand = ReflectHelper.findMethodInHierarchy(cls, name, false);
                    if (cand != null && cand.getReturnType() == void.class) {
                        cand.setAccessible(true);
                        found = cand;
                        break;
                    }
                }
                m = found != null ? found : MISSING_METHOD_SENTINEL;
                if (m != null) INVALIDATE_DECOR_METHOD_CACHE.put(cls, m);
            }
            if (m != null && m != MISSING_METHOD_SENTINEL) {
                m.invoke(listView);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Locates {@code getItemOffsets(Rect, View, RecyclerView, State)} on an {@code ItemDecoration}
     * already registered on {@code listView} (e.g. {@code ChatActivity}'s grouped-media decoration).
     */
    static Method findInstalledItemOffsetsMethod(ViewGroup listView) {
        if (listView == null) return null;
        for (Class<?> c = listView.getClass(); c != null && c != ViewGroup.class && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !ArrayList.class.isAssignableFrom(f.getType())) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object val = f.get(listView);
                    if (!(val instanceof List<?>)) continue;
                    List<?> items = (List<?>) val;
                    for (Object item : items) {
                        if (item == null) continue;
                        Method m = findGetItemOffsetsMethod(item.getClass(), listView.getClass());
                        if (m != null) return m;
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    static Method findGetItemOffsetsMethod(Class<?> decorClass, Class<?> listViewClass) {
        if (decorClass == null || listViewClass == null) return null;
        for (Class<?> c = decorClass; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 4 && pt[0] == Rect.class && pt[1] == View.class
                        && pt[2].isAssignableFrom(listViewClass)) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static Object readCellMessageObject(View cell) {
        Object msgObj = MappedReflect.getObject(cell, "ChatMessageCell", "currentMessageObject");
        if (msgObj != null) return msgObj;
        Class<?> cls = cell.getClass();
        Method m = GET_MSG_OBJ_METHOD_CACHE.get(cls);
        if (m == null) {
            String mapped = Obfuscate.getMethodName("ChatMessageCell", "getMessageObject");
            Method found = null;
            for (String name : new String[]{mapped, "getMessageObject"}) {
                if (name == null || name.isEmpty()) continue;
                Method cand = ReflectHelper.findMethodInHierarchy(cls, name, false);
                if (cand != null) {
                    cand.setAccessible(true);
                    found = cand;
                    break;
                }
            }
            m = found != null ? found : MISSING_METHOD_SENTINEL;
            if (m != null) GET_MSG_OBJ_METHOD_CACHE.put(cls, m);
        }
        if (m != null && m != MISSING_METHOD_SENTINEL) {
            try {
                return m.invoke(cell);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Class<?> getChatMessageCellClass() {
        Class<?> cls = cachedMsgCellClass;
        if (cls == null) {
            cls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
            cachedMsgCellClass = cls;
        }
        return cls;
    }
}
