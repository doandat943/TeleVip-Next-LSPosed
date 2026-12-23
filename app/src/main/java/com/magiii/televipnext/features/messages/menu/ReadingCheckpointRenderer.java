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

    private static final class ListChatEntry {
        final WeakReference<Object> chatRef;
        int account;
        long dialogId;
        long topicId;
        int cachedEpoch = Integer.MIN_VALUE;
        ReadingCheckpoint cachedCheckpoint;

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
        } catch (Throwable t) {
            Logger.e(t);
        }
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
                // Preserve Telegram's negative sibling-overlap offsets inside multi-row albums.
                if (outRect.bottom < 0) return;

                ViewGroup parent = (ViewGroup) param.args[2];
                ReadingCheckpoint cp = resolveCheckpointForList(parent);
                if (cp == null) return;

                View child = (View) param.args[1];
                if (isCheckpointDividerCell(child, cp)) {
                    outRect.bottom += AndroidHelpers.dp(child.getContext(), DIVIDER_HEIGHT_DP);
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

    private static void drawDividerIfVisible(ViewGroup listView, Canvas canvas, ReadingCheckpoint cp) {
        int count = listView.getChildCount();
        float maxBottom = Float.NEGATIVE_INFINITY;
        boolean found = false;
        for (int i = 0; i < count; i++) {
            View child = listView.getChildAt(i);
            if (isCheckpointDividerCell(child, cp)) {
                float bottom = child.getBottom() + child.getTranslationY();
                if (bottom > maxBottom) {
                    maxBottom = bottom;
                    found = true;
                }
            }
        }
        if (!found) return;

        Context ctx = listView.getContext();
        int gapPx = AndroidHelpers.dp(ctx, DIVIDER_HEIGHT_DP);
        float centerY = maxBottom + gapPx * 0.5f;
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
        if (cachedLabel == null || langCode == null ? cachedLangCode != null : !langCode.equals(cachedLangCode)) {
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
