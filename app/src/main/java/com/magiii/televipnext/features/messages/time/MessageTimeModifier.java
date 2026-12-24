package com.magiii.televipnext.features.messages.time;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.cells.ChatMessageCell;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import com.magiii.televipnext.xposed.ReflectHelper;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.features.messages.deleted.DeletedBadgeRenderer;
import com.magiii.televipnext.features.messages.deleted.DeletedBubbleHighlighter;
import com.magiii.televipnext.features.messages.deleted.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.edits.LocalMessageEditHooks;
import com.magiii.televipnext.features.messages.edits.LocalMessageEditsStore;
public class MessageTimeModifier {

    public static boolean loaded;
    private static boolean pendingRefreshHooked;
    private static volatile boolean pendingOnDrawHooked;
    private static volatile boolean hasPendingIdCells;
    private static volatile boolean hasActiveCells;
    private static volatile Class<?> cachedCellCls;
    private static final ThreadLocal<Boolean> IN_PENDING_REBIND = new ThreadLocal<>();
    private static final Map<Object, PendingBind> PENDING_ID_CELLS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, PendingBind> ACTIVE_CELLS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static Method cachedGetMessageObjectMethod;
    private static Field cachedCurrentMsgObjField;
    private static Field cachedForceUpdateField;
    private static volatile boolean forceUpdateFieldSearched;

    private static final class PendingBind {
        Method setMsgMethod;
        Object msgObj;
        Object[] args;

        PendingBind(Method setMsgMethod, Object msgObj, Object[] srcArgs) {
            this.setMsgMethod = setMsgMethod;
            this.msgObj = msgObj;
            this.args = srcArgs.clone();
            if (this.args.length >= 6 && this.args[5] instanceof Boolean) {
                this.args[5] = Boolean.FALSE;
            }
        }

        void update(Method setMsgMethod, Object msgObj, Object[] srcArgs) {
            this.setMsgMethod = setMsgMethod;
            this.msgObj = msgObj;
            if (this.args == null || this.args.length != srcArgs.length) {
                this.args = srcArgs.clone();
            } else {
                System.arraycopy(srcArgs, 0, this.args, 0, srcArgs.length);
            }
            if (this.args.length >= 6 && this.args[5] instanceof Boolean) {
                this.args[5] = Boolean.FALSE;
            }
        }
    }

    public static void init() {
        if (!loaded) {
            loaded = true;
            try {
                Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL);
                Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
                if (cellCls != null && msgObjCls != null) {
                    HMethod.hookMethod(
                            cellCls,
                            Obfuscate.getMethodName("ChatMessageCell", "measureTime"),
                            msgObjCls,
                            new BaseMethodHook() {
                                @Override
                                protected void afterMethod(MethodHookParam param) {
                                    try {
                                        apply(param.thisObject, param.args[0]);
                                    } catch (Throwable e) {
                                        Logger.e(e);
                                    }
                                }
                            });
                    initPendingIdRefreshHooks(cellCls, msgObjCls);
                    DeletedBubbleHighlighter.init();
                }
            } catch (Throwable e) {
                Logger.e(e);
            }
        }
    }

    /**
     * Tracks ChatMessageCells bound with temporary negative/zero local IDs while sending,
     * and triggers a clean cell rebind as soon as the server assigns a positive message ID
     * (covering cases where Telegram only invalidates the check icon without re-calling measureTime).
     */
    private static void initPendingIdRefreshHooks(Class<?> cellCls, Class<?> msgObjCls) {
        if (pendingRefreshHooked) return;
        pendingRefreshHooked = true;
        try {
            String getMsgName = Obfuscate.getMethodName("ChatMessageCell", "getMessageObject");
            Method getMsg = ReflectHelper.findMethodInHierarchy(cellCls, getMsgName);
            if (getMsg == null && !"getMessageObject".equals(getMsgName)) {
                getMsg = ReflectHelper.findMethodInHierarchy(cellCls, "getMessageObject");
            }
            if (getMsg != null) {
                getMsg.setAccessible(true);
                cachedGetMessageObjectMethod = getMsg;
            }

            List<Method> publicSetMsg = new ArrayList<>();
            List<Method> anySetMsg = new ArrayList<>();
            for (Method m : cellCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                Class<?>[] pts = m.getParameterTypes();
                if ((pts.length == 5 || pts.length == 6)
                        && pts[0] == msgObjCls
                        && pts[2] == boolean.class
                        && pts[3] == boolean.class
                        && pts[4] == boolean.class
                        && (pts.length == 5 || pts[5] == boolean.class)) {
                    m.setAccessible(true);
                    anySetMsg.add(m);
                    if (Modifier.isPublic(m.getModifiers())) {
                        publicSetMsg.add(m);
                    }
                }
            }

            List<Method> targets = !publicSetMsg.isEmpty() ? publicSetMsg : anySetMsg;
            if (targets.isEmpty()) return;

            cachedCellCls = cellCls;
            for (final Method target : targets) {
                HMethod.hookMethod(target, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(IN_PENDING_REBIND.get())) return;
                        Object cell = param.thisObject;
                        if (cell == null || param.args == null || param.args.length < 5) return;
                        Object msgObj = param.args[0];
                        boolean showId = ConfigManager.showMessageId != null
                                && ConfigManager.showMessageId.isEnable();
                        boolean trackActive = ConfigManager.isShowDeletedAnyEnabled()
                                || LocalMessageEditHooks.isEnabled()
                                || MessageTimeConfig.isEnabled();
                        if (msgObj == null) {
                            if (hasPendingIdCells) {
                                PENDING_ID_CELLS.remove(cell);
                                hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                            }
                            if (hasActiveCells) {
                                ACTIVE_CELLS.remove(cell);
                                hasActiveCells = !ACTIVE_CELLS.isEmpty();
                            }
                            return;
                        }
                        if (!showId && !trackActive && !hasPendingIdCells && !hasActiveCells) {
                            return;
                        }
                        try {
                            TLRPC.Message owner = new MessageObject(msgObj).getMessageOwner();
                            if (owner.get_Message() == null) {
                                if (hasPendingIdCells) {
                                    PENDING_ID_CELLS.remove(cell);
                                    hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                                }
                                if (hasActiveCells) {
                                    ACTIVE_CELLS.remove(cell);
                                    hasActiveCells = !ACTIVE_CELLS.isEmpty();
                                }
                                return;
                            }
                            boolean hasDeleted = (owner.getFlags() & ShowDeletedMessages.FLAG_DELETED) != 0;
                            int msgId = owner.getId();
                            if (trackActive || hasDeleted) {
                                PendingBind existing = ACTIVE_CELLS.get(cell);
                                if (existing != null) {
                                    existing.update(target, msgObj, param.args);
                                } else {
                                    ACTIVE_CELLS.put(cell, new PendingBind(target, msgObj, param.args));
                                }
                                hasActiveCells = true;
                            } else if (hasActiveCells) {
                                ACTIVE_CELLS.remove(cell);
                                hasActiveCells = !ACTIVE_CELLS.isEmpty();
                            }
                            if (showId && isPendingMessageId(true, msgId, hasDeleted)) {
                                ensurePendingIdOnDrawHook(cachedCellCls);
                                PendingBind existingPending = PENDING_ID_CELLS.get(cell);
                                if (existingPending != null) {
                                    existingPending.update(target, msgObj, param.args);
                                } else {
                                    PENDING_ID_CELLS.put(cell, new PendingBind(target, msgObj, param.args));
                                }
                                hasPendingIdCells = true;
                            } else if (hasPendingIdCells) {
                                PENDING_ID_CELLS.remove(cell);
                                hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void ensurePendingIdOnDrawHook(Class<?> cellCls) {
        if (pendingOnDrawHooked || cellCls == null) return;
        synchronized (MessageTimeModifier.class) {
            if (pendingOnDrawHooked) return;
            pendingOnDrawHooked = true;
            try {
                Method onDrawMethod = ReflectHelper.findMethodExactIfExists(cellCls, "onDraw", Canvas.class);
                if (onDrawMethod != null) {
                    HMethod.hookMethod(onDrawMethod, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (!hasPendingIdCells) return;
                            Object cell = param.thisObject;
                            if (!(cell instanceof View)) return;
                            PendingBind pb = PENDING_ID_CELLS.get(cell);
                            if (pb == null) return;
                            checkPendingCellIdConfirmed((View) cell, pb);
                        }
                    });
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    private static void checkPendingCellIdConfirmed(View cellView, PendingBind pb) {
        try {
            Object curMsg = readCurrentMessageObject(cellView);
            if (curMsg != null && curMsg != pb.msgObj) {
                PENDING_ID_CELLS.remove(cellView);
                hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                return;
            }
            Object targetMsg = curMsg != null ? curMsg : pb.msgObj;
            TLRPC.Message owner = new MessageObject(targetMsg).getMessageOwner();
            if (owner.get_Message() == null) {
                PENDING_ID_CELLS.remove(cellView);
                hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                return;
            }
            int curId = owner.getId();
            if (curId > 0) {
                PENDING_ID_CELLS.remove(cellView);
                hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                cellView.post(() -> rebindCellForConfirmedId(cellView, pb));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void rebindCellForConfirmedId(View cellView, PendingBind pb) {
        if (!cellView.isAttachedToWindow()) return;
        try {
            Object curMsg = readCurrentMessageObject(cellView);
            if (curMsg != null && curMsg != pb.msgObj) {
                return;
            }
            TLRPC.Message owner = new MessageObject(pb.msgObj).getMessageOwner();
            if (owner.get_Message() == null || owner.getId() <= 0) {
                return;
            }
            rebindCellInternal(cellView, pb);
        } catch (Throwable ignored) {
        }
    }

    private static void rebindCellInternal(View cellView, PendingBind pb) {
        if (cellView == null || pb == null || !cellView.isAttachedToWindow()) return;
        IN_PENDING_REBIND.set(Boolean.TRUE);
        Field clearedField = null;
        Field forceUpdateField = resolveForceUpdateField(pb.msgObj.getClass());
        boolean setForceUpdate = false;
        try {
            if (forceUpdateField != null) {
                forceUpdateField.setBoolean(pb.msgObj, true);
                setForceUpdate = true;
            } else {
                Field curField = resolveCurrentMessageObjectField(cellView, pb.msgObj);
                if (curField != null && curField.get(cellView) == pb.msgObj) {
                    curField.set(cellView, null);
                    clearedField = curField;
                }
            }
            pb.setMsgMethod.invoke(cellView, pb.args);
            cellView.requestLayout();
            cellView.invalidate();
            if (cellView.getParent() instanceof View) {
                ((View) cellView.getParent()).invalidate();
            }
        } catch (Throwable t) {
            if (clearedField != null) {
                try {
                    if (clearedField.get(cellView) == null) {
                        clearedField.set(cellView, pb.msgObj);
                    }
                } catch (Throwable ignored) {
                }
            }
            if (setForceUpdate) {
                try {
                    forceUpdateField.setBoolean(pb.msgObj, false);
                } catch (Throwable ignored) {
                }
            }
        } finally {
            IN_PENDING_REBIND.remove();
        }
    }

    private static void postOnMain(Runnable r) {
        MainThread.runOrPost(r);
    }

    /**
     * Immediately updates any visible attached {@code ChatMessageCell}s whose message IDs were just
     * deleted on {@code account} so the deleted badge appears live without scrolling or re-entering.
     */
    public static void refreshVisibleDeletedMessages(final int account, final long dialogId, Collection<Integer> msgIds) {
        if (msgIds == null || msgIds.isEmpty() || ACTIVE_CELLS.isEmpty()) return;
        final Set<Integer> targetIds = new HashSet<>(msgIds);
        postOnMain(() -> {
            if (account >= 0) {
                try {
                    if (account != UserConfig.getSelectedAccount()) return;
                } catch (Throwable ignored) {}
            }
            List<Map.Entry<Object, PendingBind>> snapshot;
            synchronized (ACTIVE_CELLS) {
                if (ACTIVE_CELLS.isEmpty()) return;
                snapshot = new ArrayList<>(ACTIVE_CELLS.entrySet());
            }
            for (Map.Entry<Object, PendingBind> entry : snapshot) {
                Object cellObj = entry.getKey();
                PendingBind pb = entry.getValue();
                if (!(cellObj instanceof View) || pb == null) continue;
                View cellView = (View) cellObj;
                if (!cellView.isAttachedToWindow()) continue;
                try {
                    Object curMsg = readCurrentMessageObject(cellView);
                    if (curMsg != null && curMsg != pb.msgObj) continue;
                    MessageObject mo = new MessageObject(pb.msgObj);
                    TLRPC.Message owner = mo.getMessageOwner();
                    if (owner == null || owner.get_Message() == null) continue;
                    int mid = owner.getId();
                    if (!targetIds.contains(mid)) continue;
                    long cellChannelId = ShowDeletedMessages.resolveChannelId(owner.get_Message());
                    if (dialogId == 0L) {
                        // Non-channel delete (private / basic group): never mutate channel/supergroup cells
                        if (cellChannelId > 0L) continue;
                    } else {
                        long cellDid = 0L;
                        try { cellDid = mo.getDialogId(); } catch (Throwable ignored) {}
                        if (cellDid != 0L) {
                            if (cellDid != dialogId) continue;
                        } else if (dialogId < 0L && cellChannelId != -dialogId) {
                            continue;
                        }
                    }
                    owner.setFlags(owner.getFlags() | ShowDeletedMessages.FLAG_DELETED);
                    rebindCellInternal(cellView, pb);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /**
     * Rebinds any currently visible attached {@code ChatMessageCell} matching
     * {@code (account, dialogId, msgId)} after a local message edit or restore.
     */
    public static void refreshVisibleLocalEditCell(final int account, final long dialogId, final int msgId) {
        if (dialogId == 0L || msgId <= 0 || ACTIVE_CELLS.isEmpty()) return;
        postOnMain(() -> {
            if (account >= 0) {
                try {
                    if (account != UserConfig.getSelectedAccount()) return;
                } catch (Throwable ignored) {}
            }
            List<Map.Entry<Object, PendingBind>> snapshot;
            synchronized (ACTIVE_CELLS) {
                if (ACTIVE_CELLS.isEmpty()) return;
                snapshot = new ArrayList<>(ACTIVE_CELLS.entrySet());
            }
            for (Map.Entry<Object, PendingBind> entry : snapshot) {
                Object cellObj = entry.getKey();
                PendingBind pb = entry.getValue();
                if (!(cellObj instanceof View) || pb == null) continue;
                View cellView = (View) cellObj;
                if (!cellView.isAttachedToWindow()) continue;
                try {
                    Object curMsg = readCurrentMessageObject(cellView);
                    if (curMsg != null && curMsg != pb.msgObj) continue;
                    MessageObject mo = new MessageObject(pb.msgObj);
                    TLRPC.Message owner = mo.getMessageOwner();
                    if (owner == null || owner.get_Message() == null) continue;
                    if (owner.getId() != msgId) continue;
                    long cellDid = mo.getDialogId();
                    if (cellDid != 0L && cellDid != dialogId) continue;
                    rebindCellInternal(cellView, pb);
                } catch (Throwable ignored) {}
            }
        });
    }

    /**
     * Applies or restores local edits on all currently attached visible cells after toggling
     * {@code LocalMessageEdit} live in Settings.
     */
    public static void syncAllVisibleLocalEditCells(final boolean enabled) {
        if (ACTIVE_CELLS.isEmpty()) return;
        postOnMain(() -> {
            int account = 0;
            try {
                account = UserConfig.getSelectedAccount();
            } catch (Throwable ignored) {}
            List<Map.Entry<Object, PendingBind>> snapshot;
            synchronized (ACTIVE_CELLS) {
                if (ACTIVE_CELLS.isEmpty()) return;
                snapshot = new ArrayList<>(ACTIVE_CELLS.entrySet());
            }
            for (Map.Entry<Object, PendingBind> entry : snapshot) {
                Object cellObj = entry.getKey();
                PendingBind pb = entry.getValue();
                if (!(cellObj instanceof View) || pb == null) continue;
                View cellView = (View) cellObj;
                if (!cellView.isAttachedToWindow()) continue;
                try {
                    Object curMsg = readCurrentMessageObject(cellView);
                    if (curMsg != null && curMsg != pb.msgObj) continue;
                    if (LocalMessageEditHooks.syncLiveMessageObjectForToggle(pb.msgObj, account, enabled)) {
                        rebindCellInternal(cellView, pb);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    /**
     * Re-measures all currently visible attached cells (e.g. after changing Date &amp; Time format).
     */
    public static void refreshAllVisibleCells() {
        if (ACTIVE_CELLS.isEmpty()) return;
        postOnMain(() -> {
            List<Map.Entry<Object, PendingBind>> snapshot;
            synchronized (ACTIVE_CELLS) {
                if (ACTIVE_CELLS.isEmpty()) return;
                snapshot = new ArrayList<>(ACTIVE_CELLS.entrySet());
            }
            for (Map.Entry<Object, PendingBind> entry : snapshot) {
                Object cellObj = entry.getKey();
                PendingBind pb = entry.getValue();
                if (!(cellObj instanceof View) || pb == null) continue;
                View cellView = (View) cellObj;
                if (!cellView.isAttachedToWindow()) continue;
                try {
                    Object curMsg = readCurrentMessageObject(cellView);
                    if (curMsg != null && curMsg != pb.msgObj) continue;
                    rebindCellInternal(cellView, pb);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /**
     * Re-measures all currently visible deleted message bubbles (e.g. after changing badge style or color).
     */
    public static void refreshAllVisibleDeletedCells() {
        if (ACTIVE_CELLS.isEmpty()) return;
        postOnMain(() -> {
            List<Map.Entry<Object, PendingBind>> snapshot;
            synchronized (ACTIVE_CELLS) {
                if (ACTIVE_CELLS.isEmpty()) return;
                snapshot = new ArrayList<>(ACTIVE_CELLS.entrySet());
            }
            for (Map.Entry<Object, PendingBind> entry : snapshot) {
                Object cellObj = entry.getKey();
                PendingBind pb = entry.getValue();
                if (!(cellObj instanceof View) || pb == null) continue;
                View cellView = (View) cellObj;
                if (!cellView.isAttachedToWindow()) continue;
                try {
                    Object curMsg = readCurrentMessageObject(cellView);
                    if (curMsg != null && curMsg != pb.msgObj) continue;
                    TLRPC.Message owner = new MessageObject(pb.msgObj).getMessageOwner();
                    if (owner == null || owner.get_Message() == null) continue;
                    if ((owner.getFlags() & ShowDeletedMessages.FLAG_DELETED) != 0) {
                        rebindCellInternal(cellView, pb);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static Field resolveForceUpdateField(Class<?> msgObjCls) {
        if (!forceUpdateFieldSearched && msgObjCls != null) {
            forceUpdateFieldSearched = true;
            Field f = ReflectHelper.findFieldIfExists(msgObjCls, "forceUpdate");
            if (f != null && f.getType() == boolean.class && !Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                cachedForceUpdateField = f;
            }
        }
        return cachedForceUpdateField;
    }

    private static Field resolveCurrentMessageObjectField(Object cellView, Object expectedMsgObj) {
        Field cached = cachedCurrentMsgObjField;
        if (cached != null) return cached;
        if (cellView == null || expectedMsgObj == null) return null;
        Class<?> cellCls = cellView.getClass();
        Class<?> msgObjCls = expectedMsgObj.getClass();

        String mapped = Obfuscate.getFieldName("ChatMessageCell", "currentMessageObject");
        Field direct = ReflectHelper.findFieldIfExists(cellCls, mapped);
        if (direct == null && !"currentMessageObject".equals(mapped)) {
            direct = ReflectHelper.findFieldIfExists(cellCls, "currentMessageObject");
        }
        if (direct != null && !Modifier.isStatic(direct.getModifiers())
                && direct.getType().isAssignableFrom(msgObjCls)) {
            direct.setAccessible(true);
            cachedCurrentMsgObjField = direct;
            return direct;
        }

        Field match = null;
        int matchCount = 0;
        for (Class<?> c = cellCls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !f.getType().isAssignableFrom(msgObjCls)) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    if (f.get(cellView) == expectedMsgObj) {
                        match = f;
                        matchCount++;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (matchCount == 1 && match != null) {
            cachedCurrentMsgObjField = match;
            return match;
        }
        return null;
    }

    private static Object readCurrentMessageObject(Object cell) {
        Method m = cachedGetMessageObjectMethod;
        if (m == null || cell == null) return null;
        try {
            return m.invoke(cell);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static boolean shouldDisplayMessageId(boolean showIdEnabled, int messageId, boolean hasDeletedFlag) {
        return showIdEnabled && !hasDeletedFlag && messageId > 0;
    }

    static boolean isPendingMessageId(boolean showIdEnabled, int messageId, boolean hasDeletedFlag) {
        return showIdEnabled && !hasDeletedFlag && messageId <= 0;
    }

    private static void apply(Object cellObject, Object messageObject)
    {
        boolean id =
                ConfigManager.showMessageId != null &&
                        ConfigManager.showMessageId.isEnable();
        MessageTimeConfig.State customTimeState = MessageTimeConfig.load();
        boolean customTimeActive = customTimeState != null
                && (customTimeState.hasCustomPattern()
                        || customTimeState.hasCustomTimezone()
                        || customTimeState.hasRelativeTime());

        try {
            MessageObject msg = new MessageObject(messageObject);

            TLRPC.Message message = msg.getMessageOwner();

            if (message.get_Message() == null)
                return;

            boolean hasDeletedFlag = (message.getFlags() & ShowDeletedMessages.FLAG_DELETED) != 0;
            int msgId = message.getId();
            boolean hasLocalEdit = false;
            if (!hasDeletedFlag && msgId > 0 && LocalMessageEditHooks.isEnabled() && LocalMessageEditsStore.hasAny()) {
                long editDid = 0L;
                try {
                    editDid = msg.getDialogId();
                } catch (Throwable ignored) {}
                int editAcc = 0;
                try {
                    editAcc = UserConfig.getSelectedAccount();
                } catch (Throwable ignored) {}
                hasLocalEdit = editDid != 0L && LocalMessageEditsStore.hasEdit(editAcc, editDid, msgId);
            }
            if (!id && !hasDeletedFlag && !customTimeActive && !hasLocalEdit)
                return;

            if (customTimeActive) {
                int date = message.getDate();
                if (date > 0 && date < 0x7ffffff0) {
                    boolean is24Hour = DateTimeFormatHooks.isDevice24HourCached();
                    String formatted = MessageTimeConfig.formatMessageBubbleEpochSeconds(
                            customTimeState,
                            date,
                            System.currentTimeMillis(),
                            is24Hour,
                            DateTimeFormatHooks.resolveFormattingLocale(),
                            DateTimeFormatHooks.translatedRelativeLabels());
                    if (formatted != null && !formatted.isEmpty()) {
                        replaceBaseTimeToken(cellObject, formatted);
                    }
                }
            }

            if (hasLocalEdit) {
                SpannableStringBuilder localBadge = buildLocalEditBadgeSpannable();
                prependTimeSpannable(cellObject, localBadge, new LocalEditBadgeMarker());
            }

            if (shouldDisplayMessageId(id, msgId, hasDeletedFlag)) {
                if (hasPendingIdCells) {
                    PENDING_ID_CELLS.remove(cellObject);
                    hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                }
                prependTimeSpannable(cellObject, new SpannableStringBuilder("ID " + msgId), new IdPrefixMarker());
            } else if (hasDeletedFlag) {
                DeletedMessagesConfig.Snapshot cfg = DeletedMessagesConfig.load();
                long dialogId = 0L;
                try {
                    dialogId = msg.getDialogId();
                } catch (Throwable ignored) {}
                boolean isChannel = ShowDeletedMessages.resolveChannelId(message.get_Message()) > 0L;
                int account = UserConfig.getSelectedAccount();
                long deletedAtMs = VaultDatabase.getCachedDeletedAtMs(account, dialogId, msgId, isChannel);
                int badgeColor = DeletedMessagesConfig.resolveBadgeColor(cfg.colorPreset);
                SpannableStringBuilder badge = DeletedBadgeRenderer.buildBadgeSpannable(
                        Translator.get(Keys.Deleted), cfg.badgeParts, deletedAtMs, badgeColor);
                if (hasPendingIdCells) {
                    PENDING_ID_CELLS.remove(cellObject);
                    hasPendingIdCells = !PENDING_ID_CELLS.isEmpty();
                }
                prependTimeSpannable(cellObject, badge, new DeletedBadgeMarker());
            }

        } catch (Throwable e) {
            Logger.e(e);
        }

    }

    /**
     * Replaces the trailing HH:mm(:ss)( AM/PM) timestamp inside {@code currentTimeString}
     * with a custom formatted time string while preserving any prefix (such as "edited")
     * and recalculating cell time widths.
     */
    private static void replaceBaseTimeToken(Object object, String replacement) {
        if (replacement == null || replacement.isEmpty()) return;
        ChatMessageCell cell = new ChatMessageCell(object);
        SpannableStringBuilder time = convertToStringBuilder(cell.getCurrentTimeString());
        if (time == null || time.length() == 0) return;
        if (time.toString().endsWith(replacement)) return;

        int replaceStart = findTrailingTimeStart(time);
        if (replaceStart < 0) replaceStart = 0;

        CharSequence oldSegment = time.subSequence(replaceStart, time.length());
        if (replacement.contentEquals(oldSegment)) return;

        TextPaint paint = Theme.getTextPaint();
        if (paint == null) {
            paint = getFallbackTimePaint(object);
        }
        float oldWidth = paint != null ? paint.measureText(oldSegment, 0, oldSegment.length()) : 0f;
        float newWidth = paint != null ? paint.measureText(replacement) : 0f;

        time.replace(replaceStart, time.length(), replacement);
        cell.setCurrentTimeString(time);

        if (paint != null) {
            int delta = (int) Math.ceil(newWidth - oldWidth);
            if (delta != 0) {
                cell.setTimeTextWidth(Math.max(0, cell.getTimeTextWidth() + delta));
                cell.setTimeWidth(Math.max(0, cell.getTimeWidth() + delta));
            }
        }
    }

    static int findTrailingTimeStart(CharSequence time) {
        if (time == null || time.length() < 4) return -1;
        for (int colonIdx = time.length() - 3; colonIdx >= 1; colonIdx--) {
            if (time.charAt(colonIdx) != ':') continue;
            char base = digitZeroBase(time.charAt(colonIdx - 1));
            if (base == 0) continue;
            if (digitZeroBase(time.charAt(colonIdx + 1)) != base
                    || digitZeroBase(time.charAt(colonIdx + 2)) != base) {
                continue;
            }
            int hourStart = colonIdx - 1;
            if (hourStart > 0 && digitZeroBase(time.charAt(hourStart - 1)) == base) {
                hourStart--;
            }
            if (hourStart > 0 && time.charAt(hourStart - 1) == ':') {
                continue;
            }
            return hourStart;
        }
        return -1;
    }

    private static char digitZeroBase(char c) {
        if (c >= '0' && c <= '9') return '0';
        if (c >= '\u0660' && c <= '\u0669') return '\u0660';
        if (c >= '\u06F0' && c <= '\u06F9') return '\u06F0';
        return 0;
    }

    public static SpannableStringBuilder convertToStringBuilder(CharSequence charSequence) {
        if (charSequence != null)
            return charSequence instanceof SpannableStringBuilder ? (SpannableStringBuilder) charSequence : new SpannableStringBuilder(charSequence);
        else
            return null;
    }

    static final class IdPrefixMarker {}
    static final class DeletedBadgeMarker {}
    static final class LocalEditBadgeMarker {}

    private static SpannableStringBuilder buildLocalEditBadgeSpannable() {
        String label = Translator.get(Keys.LocalEditBadge);
        if (label == null || label.trim().isEmpty()) {
            label = "Fake";
        }
        SpannableStringBuilder ssb = new SpannableStringBuilder(label.trim());
        int color = Theme.isLight() ? 0xFFD97706 : 0xFFF59E0B;
        ssb.setSpan(new ForegroundColorSpan(color), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.setSpan(new StyleSpan(Typeface.BOLD), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ssb;
    }

    private static void prependTimeSpannable(Object object, SpannableStringBuilder prefix, Object marker) {
        if (prefix == null || prefix.length() == 0) return;
        ChatMessageCell cell = new ChatMessageCell(object);
        SpannableStringBuilder time = convertToStringBuilder(cell.getCurrentTimeString());

        if (time == null)
            return;

        TextPaint paint = Theme.getTextPaint();
        if (paint == null) {
            paint = getFallbackTimePaint(object);
        }

        int widthDelta = applyIdempotentPrefix(time, prefix, marker, paint);
        cell.setCurrentTimeString(time);

        if (widthDelta != 0) {
            cell.setTimeTextWidth(Math.max(0, widthDelta + cell.getTimeTextWidth()));
            cell.setTimeWidth(Math.max(0, widthDelta + cell.getTimeWidth()));
        }
    }

    static boolean hasMatchingPrefixSegment(CharSequence segment, String prefixWithSpace) {
        return segment != null && prefixWithSpace != null && prefixWithSpace.contentEquals(segment);
    }

    static boolean startsWithPrefixText(CharSequence timeText, String prefixWithSpace) {
        if (timeText == null || prefixWithSpace == null || prefixWithSpace.isEmpty()) return false;
        int prefixLen = prefixWithSpace.length();
        if (timeText.length() < prefixLen) return false;
        for (int i = 0; i < prefixLen; i++) {
            if (timeText.charAt(i) != prefixWithSpace.charAt(i)) return false;
        }
        return true;
    }

    /**
     * Inserts {@code prefix + " "} at the beginning of {@code time} idempotently using a private marker
     * span so repeated {@code measureTime} / refresh passes never duplicate message IDs or badges.
     *
     * @return width delta in pixels to add to cell time widths, or {@code 0} if already present identically.
     */
    static int applyIdempotentPrefix(
            SpannableStringBuilder time, SpannableStringBuilder prefix, Object marker, TextPaint paint) {
        if (time == null || prefix == null || prefix.length() == 0) return 0;
        String withSpaceText = prefix.toString() + " ";
        int oldWidth = 0;

        if (marker != null) {
            Object[] existing = time.getSpans(0, time.length(), marker.getClass());
            if (existing != null && existing.length > 0) {
                for (int i = existing.length - 1; i >= 0; i--) {
                    Object span = existing[i];
                    int s = time.getSpanStart(span);
                    int e = time.getSpanEnd(span);
                    if (s >= 0 && e > s && e <= time.length()) {
                        CharSequence existingSeg = time.subSequence(s, e);
                        if (existing.length == 1 && hasMatchingPrefixSegment(existingSeg, withSpaceText)) {
                            return 0;
                        }
                        if (paint != null) {
                            oldWidth += (int) Math.ceil(DeletedBadgeRenderer.measureWidth(existingSeg, paint));
                        }
                        time.removeSpan(span);
                        time.delete(s, e);
                    } else {
                        time.removeSpan(span);
                    }
                }
            } else if (startsWithPrefixText(time, withSpaceText)) {
                time.setSpan(marker, 0, withSpaceText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                return 0;
            }
        } else if (startsWithPrefixText(time, withSpaceText)) {
            return 0;
        }

        SpannableStringBuilder toInsert = new SpannableStringBuilder(prefix);
        toInsert.append(" ");
        if (marker != null) {
            toInsert.setSpan(marker, 0, toInsert.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int newWidth = paint != null ? (int) Math.ceil(DeletedBadgeRenderer.measureWidth(toInsert, paint)) : 0;
        time.insert(0, toInsert);
        return newWidth - oldWidth;
    }

    private static TextPaint fallbackTimePaint;

    private static TextPaint getFallbackTimePaint(Object cellObject) {
        if (fallbackTimePaint == null) {
            float density = (cellObject instanceof View)
                    ? ((View) cellObject).getResources().getDisplayMetrics().density
                    : Resources.getSystem().getDisplayMetrics().density;
            TextPaint tp = new TextPaint();
            tp.setTextSize(12f * density);
            fallbackTimePaint = tp;
        }
        return fallbackTimePaint;
    }

}