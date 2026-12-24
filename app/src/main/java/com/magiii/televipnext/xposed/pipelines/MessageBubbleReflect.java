package com.magiii.televipnext.xposed.pipelines;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Package-internal reflection cache, obfuscation-safe method/field lookup helpers,
 * and native {@code Theme.MessageDrawable} shell rendering/luminance sampling support
 * for {@link MessageBubblePipeline}.
 */
final class MessageBubbleReflect {

    // Cached reflection handles
    private static volatile Field cachedCurrentMsgObjField;
    private static volatile boolean currentMsgObjFieldScanned = false;
    private static volatile Method cachedGetMsgObjMethod;
    private static volatile boolean getMsgObjScanned = false;
    private static volatile Method cachedSetMeasuredDimension;
    private static volatile boolean setMeasuredScanned = false;
    private static volatile Set<String> cachedBgDrawNames;
    private static volatile String cachedDrawOverlaysName;
    private static volatile boolean drawOverlaysNameScanned = false;
    private static volatile Method cachedCellGetThemedDrawable;
    private static volatile boolean cellGetThemedDrawableScanned = false;
    private static volatile Method cachedCellGetThemedPaint;
    private static volatile boolean cellGetThemedPaintScanned = false;
    private static volatile Method cachedThemeGetDrawable;
    private static volatile boolean themeGetDrawableScanned = false;
    private static volatile Method cachedMdSetTop8;
    private static volatile boolean mdSetTopScanned = false;
    private static volatile Field cachedMdPaintField;
    private static volatile boolean mdPaintFieldScanned = false;
    private static volatile Field cachedMdDrawFullBubbleField;
    private static volatile Field cachedMdBotButtonsBottomField;
    private static volatile Field cachedMdOverrideRadiusField;
    private static volatile Field cachedMdOverrideColorField;
    private static volatile boolean mdTransientFieldsScanned = false;
    private static volatile Method cachedGetAvatarImageMethod;
    private static volatile boolean getAvatarImageScanned = false;

    // Epoch-safe caches for ChatMessageCell bubble/side-button accessors and MessageObject outgoing state
    private static final Object ACCESSOR_EPOCH_LOCK = new Object();
    private static volatile Object cachedAccessorMappingRef;
    private static final ConcurrentHashMap<Class<?>, CellBgSideAccessors> CELL_BG_SIDE_ACCESSORS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, MsgObjOutAccessors> MSG_OUT_ACCESSORS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, GroupAccessors> GROUP_ACCESSORS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, PosAccessors> POS_ACCESSORS =
            new ConcurrentHashMap<>();
    private static volatile Field cachedThemeGradientDarkenPaintField;
    private static volatile boolean themeGradientDarkenPaintScanned = false;

    static final class NativeSideButtonInfo {
        boolean hideByQuickShare;
        int drawSideType;
        int drawSideType2;
        boolean nativeVisible;
        float sideStartX;
        float sideStartY;
        boolean summarizeVisible;
        float summarizeX;
        float summarizeY;
        boolean inGroup;
        boolean groupIsDocuments;
        int positionFlags;
        boolean positionLast;
        Object group;

        void reset() {
            hideByQuickShare = false;
            drawSideType = 0;
            drawSideType2 = 0;
            nativeVisible = false;
            sideStartX = -1f;
            sideStartY = -1f;
            summarizeVisible = false;
            summarizeX = -1f;
            summarizeY = -1f;
            inGroup = false;
            groupIsDocuments = false;
            positionFlags = 0;
            positionLast = false;
            group = null;
        }
    }

    // Lazy UI-thread scratch objects for native bubble shell rendering & shader luminance sampling
    // (never allocated in <clinit> so pure-JVM unit tests can load this class cleanly)
    private static Rect savedShellBounds;
    private static Bitmap shaderSampleBitmap;
    private static Canvas shaderSampleCanvas;
    private static Paint shaderSamplePaint;

    private MessageBubbleReflect() {}

    static Object getCellMessageObject(View cell) {
        if (cell == null) return null;
        syncAccessorMappingEpoch();
        Field f = ensureCurrentMsgObjField(cell.getClass());
        if (f != null) {
            try {
                Object val = f.get(cell);
                if (val != null) {
                    return val;
                }
            } catch (Throwable ignored) {}
        }
        Method m = ensureGetMsgObjMethod(cell.getClass());
        if (m == null) return null;
        try {
            return m.invoke(cell);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field ensureCurrentMsgObjField(Class<?> cellCls) {
        if (currentMsgObjFieldScanned) return cachedCurrentMsgObjField;
        currentMsgObjFieldScanned = true;
        Field f = MappedReflect.resolveField(cellCls, "ChatMessageCell", "currentMessageObject");
        if (f != null && !Modifier.isStatic(f.getModifiers())) {
            f.setAccessible(true);
            cachedCurrentMsgObjField = f;
        }
        return cachedCurrentMsgObjField;
    }

    static boolean hasVisibleAvatar(View cell) {
        if (cell == null) return false;
        Method m = ensureGetAvatarImageMethod(cell.getClass());
        if (m == null) return false;
        try {
            return m.invoke(cell) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Populates {@code out} with {@code ChatMessageCell#getBackgroundDrawableLeft/Top/Right/Bottom}
     * and returns {@code true} when the resulting bounds are non-empty.
     */
    static boolean getCellBackgroundBounds(View cell, Rect out) {
        if (cell == null || out == null) return false;
        CellBgSideAccessors acc = resolveCellBgSideAccessors(cell.getClass());
        int left = acc.getBgLeft(cell);
        int top = acc.getBgTop(cell);
        int right = acc.getBgRight(cell);
        int bottom = acc.getBgBottom(cell);
        out.set(left, top, right, bottom);
        return right > left && bottom > top;
    }

    /**
     * Populates {@code out} with {@code ChatMessageCell}'s live native side-button state
     * ({@code drawSideButton}, {@code sideButtonVisible}, {@code hideSideButtonByQuickShare},
     * {@code sideStartX/Y}, {@code drawSummarizeButton}, and {@code GroupedMessages}/{@code currentPosition}).
     */
    static void readNativeSideButtonInfo(View cell, NativeSideButtonInfo out) {
        if (out == null) return;
        out.reset();
        if (cell == null) return;

        CellBgSideAccessors acc = resolveCellBgSideAccessors(cell.getClass());
        out.hideByQuickShare = acc.isHiddenByQuickShare(cell);
        out.drawSideType = acc.getDrawSideButtonType(cell);
        out.drawSideType2 = acc.getDrawSideButton2Type(cell);

        boolean rawSideVis = acc.isSideButtonVisible(cell);
        // Telegram never clears sideButtonVisible when recycling a cell to drawSideButton == 0;
        // mirror Telegram's own guard (`!hideSideButtonByQuickShare && drawSideButton != 0 && sideButtonVisible`).
        boolean effectiveNativeVis = !out.hideByQuickShare
                && rawSideVis
                && (!acc.hasDrawSideButtonField() || out.drawSideType != 0);
        out.nativeVisible = effectiveNativeVis;
        if (effectiveNativeVis) {
            out.sideStartX = acc.getSideStartX(cell);
            out.sideStartY = acc.getSideStartY(cell);
            if (acc.isDrawSummarizeButton(cell)) {
                out.summarizeVisible = true;
                out.summarizeX = acc.getSummarizeX(cell);
                out.summarizeY = acc.getSummarizeY(cell);
            }
        }

        Object group = acc.getCurrentMessagesGroup(cell);
        Object pos = acc.getCurrentPosition(cell);
        out.group = group;
        if (group != null && pos != null) {
            out.inGroup = true;
            GroupAccessors ga = resolveGroupAccessors(group.getClass());
            PosAccessors pa = resolvePosAccessors(pos.getClass());
            out.groupIsDocuments = ga.isDocuments(group);
            out.positionFlags = pa.getFlags(pos);
            out.positionLast = pa.isLast(pos);
        }
    }

    /** Calls {@code ChatMessageCell#applyServiceShaderMatrix()} so action-button shaders align with wallpaper/scroll. */
    static void applyServiceShaderMatrix(View cell) {
        if (cell == null) return;
        CellBgSideAccessors acc = resolveCellBgSideAccessors(cell.getClass());
        acc.invokeApplyServiceShaderMatrix(cell);
    }

    /** Returns {@code ChatMessageCell#getPaddingTopAnimated()} (top content offset used by {@code drawOutboundsContent} and {@code onTouchEvent}). */
    static float getPaddingTopAnimated(View cell) {
        if (cell == null) return 0f;
        CellBgSideAccessors acc = resolveCellBgSideAccessors(cell.getClass());
        return acc.getPaddingTopAnimated(cell);
    }

    static Method resolveDrawOutboundsMethod(Class<?> cellCls) {
        if (cellCls == null) return null;
        Method m = MappedReflect.probeInstanceMethod(
                cellCls, "ChatMessageCell", "drawOutboundsContent", Canvas.class);
        return (m != null && m.getReturnType() == void.class) ? m : null;
    }

    static Method resolveHasOutboundsMethod(Class<?> cellCls) {
        if (cellCls == null) return null;
        Method m = MappedReflect.probeInstanceMethod(
                cellCls, "ChatMessageCell", "hasOutboundsContent");
        return (m != null && m.getReturnType() == boolean.class) ? m : null;
    }

    /** Returns {@code ChatMessageCell#hasGradientService()} for matching Telegram's gradient darken overlay pass. */
    static boolean hasGradientService(View cell) {
        if (cell == null) return false;
        CellBgSideAccessors acc = resolveCellBgSideAccessors(cell.getClass());
        return acc.invokeHasGradientService(cell);
    }

    /** Returns Telegram's static {@code Theme.chat_actionBackgroundGradientDarkenPaint}, or {@code null}. */
    static Paint getChatActionGradientDarkenPaint() {
        syncAccessorMappingEpoch();
        if (!themeGradientDarkenPaintScanned) {
            themeGradientDarkenPaintScanned = true;
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls != null) {
                Field f = MappedReflect.resolveField(themeCls, "Theme", "chat_actionBackgroundGradientDarkenPaint");
                if (f != null && Modifier.isStatic(f.getModifiers()) && Paint.class.isAssignableFrom(f.getType())) {
                    cachedThemeGradientDarkenPaintField = f;
                }
            }
        }
        Field f = cachedThemeGradientDarkenPaintField;
        if (f == null) return null;
        try {
            Object v = f.get(null);
            return v instanceof Paint ? (Paint) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Returns {@code ChatMessageCell#currentMessagesGroup} (or {@code null} when not part of a grouped album). */
    static Object getCellMessagesGroup(View cell) {
        if (cell == null) return null;
        return resolveCellBgSideAccessors(cell.getClass()).getCurrentMessagesGroup(cell);
    }

    /**
     * Resolves the message holding the real caption/text for an album cell.
     * For standalone messages or document groups, returns {@code rawMsgObj} unchanged.
     */
    static Object resolveAlbumPrimaryTextMessage(View cell, Object rawMsgObj) {
        if (cell == null || rawMsgObj == null) return rawMsgObj;
        Object group = getCellMessagesGroup(cell);
        if (group == null) return rawMsgObj;

        GroupAccessors ga = resolveGroupAccessors(group.getClass());
        if (ga.isDocuments(group)) {
            return rawMsgObj;
        }
        Object captionMsg = ga.getCaptionMessage(group);
        if (captionMsg != null && !MessageObject.extractText(captionMsg).isEmpty()) {
            return captionMsg;
        }
        if (!MessageObject.extractText(rawMsgObj).isEmpty()) {
            return rawMsgObj;
        }
        List<?> siblings = ga.getMessages(group, rawMsgObj.getClass());
        if (siblings != null) {
            for (int i = 0, n = siblings.size(); i < n; i++) {
                Object m = siblings.get(i);
                if (m != null && m != rawMsgObj && !MessageObject.extractText(m).isEmpty()) {
                    return m;
                }
            }
        }
        return rawMsgObj;
    }

    /** Returns {@code true} when {@code rawMsgObj} represents an outgoing message. */
    static boolean isMessageOutgoing(Object rawMsgObj) {
        if (rawMsgObj == null) return false;
        MsgObjOutAccessors acc = resolveMsgOutAccessors(rawMsgObj.getClass());
        return acc.isOutgoing(rawMsgObj);
    }

    private static void syncAccessorMappingEpoch() {
        Object cur = ObfuscationManager.peekCurrent();
        if (cur != cachedAccessorMappingRef) {
            synchronized (ACCESSOR_EPOCH_LOCK) {
                if (cur != cachedAccessorMappingRef) {
                    CELL_BG_SIDE_ACCESSORS.clear();
                    MSG_OUT_ACCESSORS.clear();
                    GROUP_ACCESSORS.clear();
                    POS_ACCESSORS.clear();
                    cachedCurrentMsgObjField = null;
                    currentMsgObjFieldScanned = false;
                    cachedGetMsgObjMethod = null;
                    getMsgObjScanned = false;
                    cachedThemeGradientDarkenPaintField = null;
                    themeGradientDarkenPaintScanned = false;
                    cachedAccessorMappingRef = cur;
                }
            }
        }
    }

    private static CellBgSideAccessors resolveCellBgSideAccessors(Class<?> cellCls) {
        syncAccessorMappingEpoch();
        CellBgSideAccessors acc = CELL_BG_SIDE_ACCESSORS.get(cellCls);
        if (acc != null) return acc;
        CellBgSideAccessors created = new CellBgSideAccessors(cellCls);
        CellBgSideAccessors prev = CELL_BG_SIDE_ACCESSORS.putIfAbsent(cellCls, created);
        return prev != null ? prev : created;
    }

    private static MsgObjOutAccessors resolveMsgOutAccessors(Class<?> msgCls) {
        syncAccessorMappingEpoch();
        MsgObjOutAccessors acc = MSG_OUT_ACCESSORS.get(msgCls);
        if (acc != null) return acc;
        MsgObjOutAccessors created = new MsgObjOutAccessors(msgCls);
        MsgObjOutAccessors prev = MSG_OUT_ACCESSORS.putIfAbsent(msgCls, created);
        return prev != null ? prev : created;
    }

    private static GroupAccessors resolveGroupAccessors(Class<?> groupCls) {
        syncAccessorMappingEpoch();
        GroupAccessors acc = GROUP_ACCESSORS.get(groupCls);
        if (acc != null) return acc;
        GroupAccessors created = new GroupAccessors(groupCls);
        GroupAccessors prev = GROUP_ACCESSORS.putIfAbsent(groupCls, created);
        return prev != null ? prev : created;
    }

    private static PosAccessors resolvePosAccessors(Class<?> posCls) {
        syncAccessorMappingEpoch();
        PosAccessors acc = POS_ACCESSORS.get(posCls);
        if (acc != null) return acc;
        PosAccessors created = new PosAccessors(posCls);
        PosAccessors prev = POS_ACCESSORS.putIfAbsent(posCls, created);
        return prev != null ? prev : created;
    }

    static boolean drawNativeBubbleShell(
            View cell,
            Canvas canvas,
            Rect drawableBounds,
            boolean outgoing,
            boolean isTopNear,
            boolean isBottomNear,
            MessageBubblePipeline.NativeShellResult outResult) {
        if (outResult != null) {
            outResult.reset();
        }
        if (cell == null || canvas == null || drawableBounds == null || drawableBounds.isEmpty()) {
            return false;
        }
        Drawable md = resolveNativeBubbleDrawable(cell, outgoing);
        if (md == null) {
            return false;
        }

        MessageBubblePipeline.ensureMessageDrawableHook();

        int displayW = cell.getWidth();
        int displayH = cell.getResources() != null
                ? cell.getResources().getDisplayMetrics().heightPixels
                : Math.max(cell.getHeight(), 1920);
        if (cell.getParent() instanceof View) {
            View parent = (View) cell.getParent();
            if (parent.getWidth() > 0) displayW = parent.getWidth();
            if (parent.getHeight() > 0) displayH = parent.getHeight();
        }
        int topY = cell.getTop();

        if (savedShellBounds == null) {
            savedShellBounds = new Rect();
        }
        savedShellBounds.set(md.getBounds());

        MessageBubblePipeline.BgDrawContext ctx = MessageBubblePipeline.BG_CTX.get();
        boolean ownedCtx = !ctx.active;
        if (ownedCtx && !MessageBubblePipeline.BG_DECORATORS.isEmpty()) {
            Object msgObj = getCellMessageObject(cell);
            boolean needDecor = false;
            for (int i = 0, n = MessageBubblePipeline.BG_DECORATORS.size(); i < n; i++) {
                try {
                    if (MessageBubblePipeline.BG_DECORATORS.get(i).shouldDecorate(cell, msgObj)) {
                        needDecor = true;
                        break;
                    }
                } catch (Throwable ignored) {}
            }
            if (needDecor) {
                ctx.active = true;
                ctx.cell = cell;
                ctx.msgObj = msgObj;
                ctx.canvas = canvas;
                ctx.needDecorate = true;
                ctx.needShape = false;
                ctx.drewDecor = false;
            }
        }

        ensureMdTransientFields(md.getClass());
        Field fFullBubble = cachedMdDrawFullBubbleField;
        Field fBotButtons = cachedMdBotButtonsBottomField;
        Field fOvRadius = cachedMdOverrideRadiusField;
        Field fOvColor = cachedMdOverrideColorField;

        boolean savedFullBubble = false;
        boolean hasSavedFullBubble = false;
        boolean savedBotButtons = false;
        boolean hasSavedBotButtons = false;
        int savedOvRadius = 0;
        boolean hasSavedOvRadius = false;
        Object savedOvColor = null;
        boolean hasSavedOvColor = false;

        boolean drew = false;
        boolean darkSurface = !MessageBubblePipeline.isLightThemeSafe();
        try {
            // Seal singleton MessageDrawable against any transient state left by the previous cell
            if (fFullBubble != null) {
                savedFullBubble = fFullBubble.getBoolean(md);
                hasSavedFullBubble = true;
                if (savedFullBubble) fFullBubble.setBoolean(md, false);
            }
            if (fBotButtons != null) {
                savedBotButtons = fBotButtons.getBoolean(md);
                hasSavedBotButtons = true;
                if (savedBotButtons) fBotButtons.setBoolean(md, false);
            }
            if (fOvRadius != null) {
                savedOvRadius = fOvRadius.getInt(md);
                hasSavedOvRadius = true;
                if (savedOvRadius != 0) fOvRadius.setInt(md, 0);
            }
            if (fOvColor != null) {
                savedOvColor = fOvColor.get(md);
                hasSavedOvColor = true;
                if (savedOvColor != null) fOvColor.set(md, null);
            }

            invokeMessageDrawableSetTop(md, topY, displayW, displayH, isTopNear, isBottomNear);
            md.setBounds(drawableBounds);
            md.draw(canvas);
            drew = true;
            darkSurface = resolveDrawableDarkSurface(md, drawableBounds, darkSurface);
        } catch (Throwable ignored) {
            drew = false;
        } finally {
            try {
                if (hasSavedFullBubble && savedFullBubble) fFullBubble.setBoolean(md, true);
            } catch (Throwable ignored) {}
            try {
                if (hasSavedBotButtons && savedBotButtons) fBotButtons.setBoolean(md, true);
            } catch (Throwable ignored) {}
            try {
                if (hasSavedOvRadius && savedOvRadius != 0) fOvRadius.setInt(md, savedOvRadius);
            } catch (Throwable ignored) {}
            try {
                if (hasSavedOvColor && savedOvColor != null) fOvColor.set(md, savedOvColor);
            } catch (Throwable ignored) {}
            try {
                md.setBounds(savedShellBounds);
            } catch (Throwable ignored) {}
            if (ownedCtx && ctx.active) {
                ctx.reset();
            }
        }

        if (drew && outResult != null) {
            outResult.drawn = true;
            outResult.darkSurface = darkSurface;
            outResult.bounds.set(drawableBounds);
        }
        return drew;
    }

    static Method ensureGetMsgObjMethod(Class<?> cellCls) {
        if (getMsgObjScanned) return cachedGetMsgObjMethod;
        getMsgObjScanned = true;
        String mapped = Obfuscate.getMethodName("ChatMessageCell", "getMessageObject");
        Method m = ReflectHelper.findMethodInHierarchy(cellCls, mapped);
        if (m == null && !"getMessageObject".equals(mapped)) {
            m = ReflectHelper.findMethodInHierarchy(cellCls, "getMessageObject");
        }
        if (m != null) {
            m.setAccessible(true);
            cachedGetMsgObjMethod = m;
        }
        return cachedGetMsgObjMethod;
    }

    static boolean invokeSetMeasuredDimension(View cell, int w, int h) {
        if (!setMeasuredScanned) {
            setMeasuredScanned = true;
            Method m = ReflectHelper.findMethodInHierarchy(View.class, "setMeasuredDimension", int.class, int.class);
            if (m != null) {
                m.setAccessible(true);
                cachedSetMeasuredDimension = m;
            }
        }
        Method m = cachedSetMeasuredDimension;
        if (m == null) return false;
        try {
            m.invoke(cell, w, h);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static Set<String> getBgDrawMethodNames() {
        Set<String> names = cachedBgDrawNames;
        if (names != null) return names;
        Set<String> built = new HashSet<>();
        String mappedBg = Obfuscate.getMethodName("ChatMessageCell", "bgDrawMethods");
        if (mappedBg != null && !mappedBg.isEmpty() && !"bgDrawMethods".equals(mappedBg)) {
            for (String part : mappedBg.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) built.add(trimmed);
            }
        }
        built.add("drawBackgroundInternal");
        built.add("drawBackgroundInParent");
        built.add("drawBackground");
        cachedBgDrawNames = built;
        return built;
    }

    static String getDrawOverlaysName() {
        if (drawOverlaysNameScanned) return cachedDrawOverlaysName;
        drawOverlaysNameScanned = true;
        cachedDrawOverlaysName = Obfuscate.getMethodName("ChatMessageCell", "drawOverlays");
        return cachedDrawOverlaysName;
    }

    static int findCanvasArgIndex(Object[] args) {
        if (args == null) return -1;
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Canvas) return i;
        }
        return -1;
    }

    static int findCanvasArgIndex(Class<?>[] paramTypes) {
        if (paramTypes == null) return -1;
        for (int i = 0; i < paramTypes.length; i++) {
            if (paramTypes[i] == Canvas.class) return i;
        }
        return -1;
    }

    static Method ensureGetAvatarImageMethod(Class<?> cellCls) {
        if (getAvatarImageScanned) return cachedGetAvatarImageMethod;
        getAvatarImageScanned = true;
        String mapped = Obfuscate.getMethodName("ChatMessageCell", "getAvatarImage");
        Method m = ReflectHelper.findMethodInHierarchy(cellCls, mapped);
        if (m == null && !"getAvatarImage".equals(mapped)) {
            m = ReflectHelper.findMethodInHierarchy(cellCls, "getAvatarImage");
        }
        if (m != null && !Modifier.isStatic(m.getModifiers())) {
            m.setAccessible(true);
            cachedGetAvatarImageMethod = m;
        }
        return cachedGetAvatarImageMethod;
    }

    static Method findInstanceMethod(Class<?> cls, String resolvedName, String fallbackName, Class<?>... params) {
        if (cls == null) return null;
        Method m = ReflectHelper.findMethodExactIfExists(cls, resolvedName, (Object[]) params);
        if (m == null && !fallbackName.equals(resolvedName)) {
            m = ReflectHelper.findMethodExactIfExists(cls, fallbackName, (Object[]) params);
        }
        return (m != null && !Modifier.isStatic(m.getModifiers())) ? m : null;
    }

    private static Drawable resolveNativeBubbleDrawable(View cell, boolean outgoing) {
        String key = outgoing ? "drawableMsgOut" : "drawableMsgIn";
        // 1. Prefer ChatMessageCell#getThemedDrawable(String) so per-chat custom themes apply
        Method cellGetter = ensureCellGetThemedDrawable(cell.getClass());
        if (cellGetter != null) {
            try {
                Object d = cellGetter.invoke(cell, key);
                if (d instanceof Drawable) {
                    return (Drawable) d;
                }
            } catch (Throwable ignored) {}
        }
        // 2. Fallback to Theme.getThemeDrawable(String)
        Method themeGetter = ensureThemeGetDrawable();
        if (themeGetter != null) {
            try {
                Object d = themeGetter.invoke(null, key);
                if (d instanceof Drawable) {
                    return (Drawable) d;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    static Paint getCellThemedPaint(View cell, String key) {
        if (cell == null || key == null) return null;
        Method getter = ensureCellGetThemedPaint(cell.getClass());
        if (getter == null) return null;
        try {
            Object p = getter.invoke(cell, key);
            return p instanceof Paint ? (Paint) p : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method ensureCellGetThemedPaint(Class<?> cellCls) {
        if (cellGetThemedPaintScanned) return cachedCellGetThemedPaint;
        cellGetThemedPaintScanned = true;
        cachedCellGetThemedPaint = resolveSingleStringMethod(cellCls, "getThemedPaint", Paint.class);
        return cachedCellGetThemedPaint;
    }

    private static Method ensureCellGetThemedDrawable(Class<?> cellCls) {
        if (cellGetThemedDrawableScanned) return cachedCellGetThemedDrawable;
        cellGetThemedDrawableScanned = true;
        cachedCellGetThemedDrawable = resolveSingleStringMethod(cellCls, "getThemedDrawable", Drawable.class);
        return cachedCellGetThemedDrawable;
    }

    private static Method resolveSingleStringMethod(Class<?> cellCls, String rawName, Class<?> returnType) {
        Method named = ReflectHelper.findMethodInHierarchy(cellCls, rawName, String.class);
        if (named != null && !Modifier.isStatic(named.getModifiers())
                && returnType.isAssignableFrom(named.getReturnType())) {
            named.setAccessible(true);
            return named;
        }
        for (Class<?> c = cellCls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                int mod = m.getModifiers();
                if (Modifier.isStatic(mod) || Modifier.isAbstract(mod) || m.isSynthetic() || m.isBridge()) {
                    continue;
                }
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length == 1 && pts[0] == String.class && m.getReturnType() == returnType) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static Method ensureThemeGetDrawable() {
        if (themeGetDrawableScanned) return cachedThemeGetDrawable;
        themeGetDrawableScanned = true;
        Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
        if (themeCls == null) return null;
        Method named = ReflectHelper.findMethodExactIfExists(themeCls, "getThemeDrawable", String.class);
        if (named != null && Modifier.isStatic(named.getModifiers())
                && Drawable.class.isAssignableFrom(named.getReturnType())) {
            named.setAccessible(true);
            cachedThemeGetDrawable = named;
            return named;
        }
        for (Method m : themeCls.getDeclaredMethods()) {
            int mod = m.getModifiers();
            if (!Modifier.isStatic(mod) || Modifier.isAbstract(mod) || m.isSynthetic() || m.isBridge()) {
                continue;
            }
            Class<?>[] pts = m.getParameterTypes();
            if (pts.length == 1 && pts[0] == String.class && m.getReturnType() == Drawable.class) {
                m.setAccessible(true);
                cachedThemeGetDrawable = m;
                return m;
            }
        }
        return null;
    }

    private static void invokeMessageDrawableSetTop(
            Drawable md, int topY, int displayW, int displayH, boolean isTopNear, boolean isBottomNear) {
        if (!mdSetTopScanned) {
            mdSetTopScanned = true;
            Class<?> mdCls = md.getClass();
            for (Method m : mdCls.getDeclaredMethods()) {
                int mod = m.getModifiers();
                if (Modifier.isStatic(mod) || Modifier.isAbstract(mod) || m.getReturnType() != void.class) {
                    continue;
                }
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length == 8
                        && pts[0] == int.class && pts[1] == int.class && pts[2] == int.class
                        && pts[3] == int.class && pts[4] == int.class && pts[5] == int.class
                        && pts[6] == boolean.class && pts[7] == boolean.class) {
                    m.setAccessible(true);
                    cachedMdSetTop8 = m;
                    break;
                }
            }
        }
        try {
            if (cachedMdSetTop8 != null) {
                cachedMdSetTop8.invoke(md, topY, displayW, displayH, displayH, 0, 0, isTopNear, isBottomNear);
            }
        } catch (Throwable ignored) {}
    }

    private static final class CachedDrawableSurface {
        Shader shader;
        int centerX;
        int centerY;
        boolean dark;

        CachedDrawableSurface(Shader shader, int centerX, int centerY, boolean dark) {
            this.shader = shader;
            this.centerX = centerX;
            this.centerY = centerY;
            this.dark = dark;
        }
    }

    private static final WeakHashMap<Drawable, CachedDrawableSurface> DRAWABLE_DARK_CACHE =
            new WeakHashMap<>();

    private static boolean resolveDrawableDarkSurface(Drawable md, Rect bounds, boolean fallbackDark) {
        Paint p = getMessageDrawablePaint(md);
        if (p == null) return fallbackDark;
        try {
            Shader shader = p.getShader();
            if (shader == null) {
                int c = p.getColor();
                return Color.alpha(c) >= 32 ? MessageBubblePipeline.isColorDarkForForeground(c) : fallbackDark;
            }
            int cx = bounds.centerX();
            int cy = bounds.centerY();
            CachedDrawableSurface cached = DRAWABLE_DARK_CACHE.get(md);
            if (cached != null
                    && cached.shader == shader
                    && cached.centerX == cx
                    && cached.centerY == cy) {
                return cached.dark;
            }
            if (shaderSampleBitmap == null) {
                shaderSampleBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
                shaderSampleCanvas = new Canvas(shaderSampleBitmap);
                shaderSamplePaint = new Paint();
            }
            shaderSampleCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            shaderSamplePaint.setShader(shader);
            shaderSamplePaint.setColor(Color.WHITE);
            shaderSamplePaint.setAlpha(255);
            int save = shaderSampleCanvas.save();
            shaderSampleCanvas.translate(-cx, -cy);
            shaderSampleCanvas.drawRect(cx, cy, cx + 1, cy + 1, shaderSamplePaint);
            shaderSampleCanvas.restoreToCount(save);
            shaderSamplePaint.setShader(null);

            int sampled = shaderSampleBitmap.getPixel(0, 0);
            boolean dark = Color.alpha(sampled) >= 32
                    ? MessageBubblePipeline.isColorDarkForForeground(sampled)
                    : fallbackDark;
            if (cached != null) {
                cached.shader = shader;
                cached.centerX = cx;
                cached.centerY = cy;
                cached.dark = dark;
            } else {
                DRAWABLE_DARK_CACHE.put(md, new CachedDrawableSurface(shader, cx, cy, dark));
            }
            return dark;
        } catch (Throwable ignored) {
            return fallbackDark;
        }
    }

    private static Paint getMessageDrawablePaint(Drawable md) {
        if (!mdPaintFieldScanned) {
            mdPaintFieldScanned = true;
            Class<?> mdCls = md.getClass();
            Field named = ReflectHelper.findFieldIfExists(mdCls, "paint");
            if (named != null && !Modifier.isStatic(named.getModifiers()) && named.getType() == Paint.class) {
                named.setAccessible(true);
                cachedMdPaintField = named;
            } else {
                Field firstAny = null;
                for (Field f : mdCls.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType() != Paint.class) continue;
                    f.setAccessible(true);
                    if (firstAny == null) firstAny = f;
                    if (Modifier.isPublic(f.getModifiers())) {
                        cachedMdPaintField = f;
                        break;
                    }
                }
                if (cachedMdPaintField == null) {
                    cachedMdPaintField = firstAny;
                }
            }
        }
        Field f = cachedMdPaintField;
        if (f == null) return null;
        try {
            Object val = f.get(md);
            return val instanceof Paint ? (Paint) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensureMdTransientFields(Class<?> mdCls) {
        if (mdTransientFieldsScanned) return;
        mdTransientFieldsScanned = true;
        cachedMdDrawFullBubbleField = findMutableInstanceField(
                mdCls, "MessageDrawable", "drawFullBubble", boolean.class);
        cachedMdBotButtonsBottomField = findMutableInstanceField(
                mdCls, "MessageDrawable", "botButtonsBottom", boolean.class);
        cachedMdOverrideRadiusField = findMutableInstanceField(
                mdCls, "MessageDrawable", "overrideRoundRadius", int.class);
        cachedMdOverrideColorField = findMutableInstanceField(
                mdCls, "MessageDrawable", "overrideColor", Integer.class);
    }

    private static Field findMutableInstanceField(
            Class<?> cls, String ownerKey, String fieldKey, Class<?> expectedType) {
        String mapped = Obfuscate.getFieldName(ownerKey, fieldKey);
        Field f = ReflectHelper.findFieldIfExists(cls, mapped);
        if (f == null && !fieldKey.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(cls, fieldKey);
        }
        if (f != null) {
            int mod = f.getModifiers();
            if (!Modifier.isStatic(mod) && !Modifier.isFinal(mod) && f.getType() == expectedType) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static final class CellBgSideAccessors {
        final Method bgLeft;
        final Method bgTop;
        final Method bgRight;
        final Method bgBottom;
        final Field sideButtonVisibleField;
        final Field hideByQuickShareField;
        final Field drawSideButtonField;
        final Field drawSideButton2Field;
        final Field sideStartXField;
        final Field sideStartYField;
        final Method getSideStartXMethod;
        final Method getSideStartYMethod;
        final Field drawSummarizeField;
        final Field summarizeXField;
        final Field summarizeYField;
        final Method applyServiceShaderMatrixMethod;
        final Method hasGradientServiceMethod;
        final Method paddingTopAnimatedMethod;
        final Field currentMessagesGroupField;
        final Field currentPositionField;

        CellBgSideAccessors(Class<?> cellCls) {
            bgLeft = resolveZeroArg(cellCls, "getBackgroundDrawableLeft", int.class);
            bgTop = resolveZeroArg(cellCls, "getBackgroundDrawableTop", int.class);
            bgRight = resolveZeroArg(cellCls, "getBackgroundDrawableRight", int.class);
            bgBottom = resolveZeroArg(cellCls, "getBackgroundDrawableBottom", int.class);
            sideButtonVisibleField = resolveBoolField(cellCls, "sideButtonVisible");
            hideByQuickShareField = resolveBoolField(cellCls, "hideSideButtonByQuickShare");
            drawSideButtonField = resolveIntOrByteField(cellCls, "drawSideButton");
            drawSideButton2Field = resolveIntOrByteField(cellCls, "drawSideButton2");
            sideStartXField = resolveFloatField(cellCls, "sideStartX");
            sideStartYField = resolveFloatField(cellCls, "sideStartY");
            getSideStartXMethod = sideStartXField == null
                    ? resolveZeroArg(cellCls, "getSideButtonStartX", float.class) : null;
            getSideStartYMethod = sideStartYField == null
                    ? resolveZeroArg(cellCls, "getSideButtonStartY", float.class) : null;
            drawSummarizeField = resolveBoolField(cellCls, "drawSummarizeButton");
            summarizeXField = resolveFloatField(cellCls, "summarizeButtonX");
            summarizeYField = resolveFloatField(cellCls, "summarizeButtonY");
            applyServiceShaderMatrixMethod = resolveZeroArg(cellCls, "applyServiceShaderMatrix", void.class);
            hasGradientServiceMethod = resolveZeroArg(cellCls, "hasGradientService", boolean.class);
            paddingTopAnimatedMethod = resolveZeroArgNumber(cellCls, "getPaddingTopAnimated");
            currentMessagesGroupField = MappedReflect.resolveField(cellCls, "ChatMessageCell", "currentMessagesGroup");
            currentPositionField = MappedReflect.resolveField(cellCls, "ChatMessageCell", "currentPosition");
        }

        private static Method resolveZeroArg(Class<?> cls, String rawName, Class<?> returnType) {
            Method m = MappedReflect.resolveMethodInHierarchy(cls, "ChatMessageCell", rawName);
            return (m != null && m.getReturnType() == returnType) ? m : null;
        }

        private static Method resolveZeroArgNumber(Class<?> cls, String rawName) {
            Method m = MappedReflect.resolveMethodInHierarchy(cls, "ChatMessageCell", rawName);
            if (m == null) return null;
            Class<?> rt = m.getReturnType();
            return (rt == float.class || rt == int.class) ? m : null;
        }

        private static Field resolveBoolField(Class<?> cls, String rawName) {
            Field f = MappedReflect.resolveField(cls, "ChatMessageCell", rawName);
            return (f != null && (f.getType() == boolean.class || f.getType() == Boolean.class)) ? f : null;
        }

        private static Field resolveFloatField(Class<?> cls, String rawName) {
            Field f = MappedReflect.resolveField(cls, "ChatMessageCell", rawName);
            return (f != null && f.getType() == float.class) ? f : null;
        }

        private static Field resolveIntOrByteField(Class<?> cls, String rawName) {
            Field f = MappedReflect.resolveField(cls, "ChatMessageCell", rawName);
            return (f != null && (f.getType() == int.class || f.getType() == byte.class || f.getType() == short.class))
                    ? f : null;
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
            return readBool(sideButtonVisibleField, cell);
        }

        boolean isHiddenByQuickShare(View cell) {
            return readBool(hideByQuickShareField, cell);
        }

        boolean hasDrawSideButtonField() {
            return drawSideButtonField != null;
        }

        int getDrawSideButtonType(View cell) {
            return readIntOrByte(drawSideButtonField, cell);
        }

        int getDrawSideButton2Type(View cell) {
            return readIntOrByte(drawSideButton2Field, cell);
        }

        boolean isDrawSummarizeButton(View cell) {
            return readBool(drawSummarizeField, cell);
        }

        float getSummarizeX(View cell) {
            return readFloat(summarizeXField, cell, -1f);
        }

        float getSummarizeY(View cell) {
            return readFloat(summarizeYField, cell, -1f);
        }

        float getSideStartX(View cell) {
            if (sideStartXField != null) {
                return readFloat(sideStartXField, cell, -1f);
            }
            return invokeFloat(getSideStartXMethod, cell, -1f);
        }

        float getSideStartY(View cell) {
            if (sideStartYField != null) {
                return readFloat(sideStartYField, cell, -1f);
            }
            return invokeFloat(getSideStartYMethod, cell, -1f);
        }

        void invokeApplyServiceShaderMatrix(View cell) {
            if (applyServiceShaderMatrixMethod == null) return;
            try {
                applyServiceShaderMatrixMethod.invoke(cell);
            } catch (Throwable ignored) {}
        }

        boolean invokeHasGradientService(View cell) {
            if (hasGradientServiceMethod == null) return false;
            try {
                Object v = hasGradientServiceMethod.invoke(cell);
                return v instanceof Boolean && (Boolean) v;
            } catch (Throwable ignored) {
                return false;
            }
        }

        float getPaddingTopAnimated(View cell) {
            return invokeFloat(paddingTopAnimatedMethod, cell, 0f);
        }

        Object getCurrentMessagesGroup(View cell) {
            if (currentMessagesGroupField == null) return null;
            try {
                return currentMessagesGroupField.get(cell);
            } catch (Throwable ignored) {
                return null;
            }
        }

        Object getCurrentPosition(View cell) {
            if (currentPositionField == null) return null;
            try {
                return currentPositionField.get(cell);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static boolean readBool(Field f, Object target) {
            if (f == null || target == null) return false;
            try {
                if (f.getType() == boolean.class) {
                    return f.getBoolean(target);
                }
                Object val = f.get(target);
                return val instanceof Boolean && (Boolean) val;
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static int readIntOrByte(Field f, Object target) {
            if (f == null || target == null) return 0;
            try {
                Class<?> t = f.getType();
                if (t == int.class) return f.getInt(target);
                if (t == byte.class) return f.getByte(target);
                if (t == short.class) return f.getShort(target);
            } catch (Throwable ignored) {}
            return 0;
        }

        private static float readFloat(Field f, Object target, float def) {
            if (f == null || target == null) return def;
            try {
                return f.getFloat(target);
            } catch (Throwable ignored) {
                return def;
            }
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

    private static final class GroupAccessors {
        final Field isDocumentsField;
        final Field captionMessageField;
        final Field messagesField;

        GroupAccessors(Class<?> groupCls) {
            Field docs = MappedReflect.resolveField(groupCls, "GroupedMessages", "isDocuments");
            isDocumentsField = (docs != null && docs.getType() == boolean.class) ? docs : null;
            captionMessageField = MappedReflect.resolveField(groupCls, "GroupedMessages", "captionMessage");
            Field msgs = MappedReflect.resolveField(groupCls, "GroupedMessages", "messages");
            messagesField = (msgs != null && List.class.isAssignableFrom(msgs.getType())) ? msgs : null;
        }

        boolean isDocuments(Object group) {
            if (isDocumentsField == null || group == null) return false;
            try {
                return isDocumentsField.getBoolean(group);
            } catch (Throwable ignored) {
                return false;
            }
        }

        Object getCaptionMessage(Object group) {
            if (captionMessageField == null || group == null) return null;
            try {
                return captionMessageField.get(group);
            } catch (Throwable ignored) {
                return null;
            }
        }

        List<?> getMessages(Object group, Class<?> msgCls) {
            if (group == null) return null;
            if (messagesField != null) {
                try {
                    Object v = messagesField.get(group);
                    if (v instanceof List<?>) return (List<?>) v;
                } catch (Throwable ignored) {}
            }
            // Fallback scan if GroupedMessages#messages was not mapped on an unusual fork
            if (msgCls != null) {
                for (Field f : group.getClass().getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || !List.class.isAssignableFrom(f.getType())) continue;
                    try {
                        f.setAccessible(true);
                        Object v = f.get(group);
                        if (v instanceof List<?>) {
                            List<?> list = (List<?>) v;
                            if (!list.isEmpty() && msgCls.isInstance(list.get(0))) {
                                return list;
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
            return null;
        }
    }

    private static final class PosAccessors {
        final Field flagsField;
        final Field lastField;

        PosAccessors(Class<?> posCls) {
            Field fl = MappedReflect.resolveField(posCls, "GroupedMessagePosition", "flags");
            flagsField = (fl != null && (fl.getType() == int.class || fl.getType() == byte.class || fl.getType() == short.class))
                    ? fl : null;
            Field lf = MappedReflect.resolveField(posCls, "GroupedMessagePosition", "last");
            lastField = (lf != null && lf.getType() == boolean.class) ? lf : null;
        }

        int getFlags(Object pos) {
            if (flagsField == null || pos == null) return 0;
            try {
                Class<?> t = flagsField.getType();
                if (t == int.class) return flagsField.getInt(pos);
                if (t == byte.class) return flagsField.getByte(pos) & 0xFF;
                if (t == short.class) return flagsField.getShort(pos) & 0xFFFF;
            } catch (Throwable ignored) {}
            return 0;
        }

        boolean isLast(Object pos) {
            if (lastField == null || pos == null) return false;
            try {
                return lastField.getBoolean(pos);
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    private static final class MsgObjOutAccessors {
        final Method isOutOwnerMethod;
        final Field messageOwnerField;

        MsgObjOutAccessors(Class<?> msgCls) {
            Method m = MappedReflect.resolveMethodInHierarchy(msgCls, "MessageObject", "isOutOwner");
            isOutOwnerMethod = (m != null && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class))
                    ? m : null;
            messageOwnerField = MappedReflect.resolveField(msgCls, "MessageObject", "messageOwner");
        }

        boolean isOutgoing(Object rawMsgObj) {
            if (isOutOwnerMethod != null) {
                try {
                    Object res = isOutOwnerMethod.invoke(rawMsgObj);
                    if (res instanceof Boolean) {
                        return (Boolean) res;
                    }
                } catch (Throwable ignored) {}
            }
            if (messageOwnerField != null) {
                try {
                    Object tlMsg = messageOwnerField.get(rawMsgObj);
                    if (tlMsg != null) {
                        return MappedReflect.getBoolean(tlMsg, "TLRPC$Message", "out", false);
                    }
                } catch (Throwable ignored) {}
            }
            return false;
        }
    }
}
