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
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Package-internal reflection cache, obfuscation-safe method/field lookup helpers,
 * and native {@code Theme.MessageDrawable} shell rendering/luminance sampling support
 * for {@link MessageBubblePipeline}.
 */
final class MessageBubbleReflect {

    // Cached reflection handles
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
    private static volatile Method cachedMdSetTop5;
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

    // Lazy UI-thread scratch objects for native bubble shell rendering & shader luminance sampling
    // (never allocated in <clinit> so pure-JVM unit tests can load this class cleanly)
    private static Rect savedShellBounds;
    private static Bitmap shaderSampleBitmap;
    private static Canvas shaderSampleCanvas;
    private static Paint shaderSamplePaint;

    private MessageBubbleReflect() {}

    static Object getCellMessageObject(View cell) {
        if (cell == null) return null;
        Method m = ensureGetMsgObjMethod(cell.getClass());
        if (m == null) return null;
        try {
            return m.invoke(cell);
        } catch (Throwable ignored) {
            return null;
        }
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
     * Reads {@code ChatMessageCell}'s native {@code sideButtonVisible} flag and, when visible,
     * copies {@code (sideStartX, sideStartY)} into {@code outXY}.
     */
    static boolean readNativeSideButton(View cell, float[] outXY) {
        if (cell == null) {
            if (outXY != null && outXY.length >= 2) {
                outXY[0] = -1f;
                outXY[1] = -1f;
            }
            return false;
        }
        CellBgSideAccessors acc = resolveCellBgSideAccessors(cell.getClass());
        boolean visible = acc.isSideButtonVisible(cell);
        if (outXY != null && outXY.length >= 2) {
            if (visible) {
                outXY[0] = acc.getSideStartX(cell);
                outXY[1] = acc.getSideStartY(cell);
            } else {
                outXY[0] = -1f;
                outXY[1] = -1f;
            }
        }
        return visible;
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
                } else if (pts.length == 5
                        && pts[0] == int.class && pts[1] == int.class && pts[2] == int.class
                        && pts[3] == boolean.class && pts[4] == boolean.class) {
                    m.setAccessible(true);
                    cachedMdSetTop5 = m;
                }
            }
        }
        try {
            if (cachedMdSetTop8 != null) {
                cachedMdSetTop8.invoke(md, topY, displayW, displayH, displayH, 0, 0, isTopNear, isBottomNear);
            } else if (cachedMdSetTop5 != null) {
                cachedMdSetTop5.invoke(md, topY, displayW, displayH, isTopNear, isBottomNear);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean resolveDrawableDarkSurface(Drawable md, Rect bounds, boolean fallbackDark) {
        Paint p = getMessageDrawablePaint(md);
        if (p == null) return fallbackDark;
        try {
            Shader shader = p.getShader();
            if (shader == null) {
                int c = p.getColor();
                return Color.alpha(c) >= 32 ? MessageBubblePipeline.isColorDarkForForeground(c) : fallbackDark;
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
            int cx = bounds.centerX();
            int cy = bounds.centerY();
            int save = shaderSampleCanvas.save();
            shaderSampleCanvas.translate(-cx, -cy);
            shaderSampleCanvas.drawRect(cx, cy, cx + 1, cy + 1, shaderSamplePaint);
            shaderSampleCanvas.restoreToCount(save);
            shaderSamplePaint.setShader(null);

            int sampled = shaderSampleBitmap.getPixel(0, 0);
            return Color.alpha(sampled) >= 32
                    ? MessageBubblePipeline.isColorDarkForForeground(sampled)
                    : fallbackDark;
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
        if (cachedMdOverrideColorField == null) {
            // Fallback: single non-static Integer field on MessageDrawable
            Field single = null;
            int count = 0;
            for (Field f : mdCls.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (!Modifier.isStatic(mod) && !Modifier.isFinal(mod) && f.getType() == Integer.class) {
                    single = f;
                    count++;
                }
            }
            if (count == 1 && single != null) {
                single.setAccessible(true);
                cachedMdOverrideColorField = single;
            }
        }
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
        final Field sideStartXField;
        final Field sideStartYField;
        final Method getSideStartXMethod;
        final Method getSideStartYMethod;

        CellBgSideAccessors(Class<?> cellCls) {
            bgLeft = resolveZeroArg(cellCls, "getBackgroundDrawableLeft", int.class);
            bgTop = resolveZeroArg(cellCls, "getBackgroundDrawableTop", int.class);
            bgRight = resolveZeroArg(cellCls, "getBackgroundDrawableRight", int.class);
            bgBottom = resolveZeroArg(cellCls, "getBackgroundDrawableBottom", int.class);
            Field vis = MappedReflect.resolveField(cellCls, "ChatMessageCell", "sideButtonVisible");
            sideButtonVisibleField = (vis != null && (vis.getType() == boolean.class || vis.getType() == Boolean.class))
                    ? vis : null;
            Field sx = MappedReflect.resolveField(cellCls, "ChatMessageCell", "sideStartX");
            sideStartXField = (sx != null && sx.getType() == float.class) ? sx : null;
            Field sy = MappedReflect.resolveField(cellCls, "ChatMessageCell", "sideStartY");
            sideStartYField = (sy != null && sy.getType() == float.class) ? sy : null;
            getSideStartXMethod = resolveZeroArg(cellCls, "getSideButtonStartX", float.class);
            getSideStartYMethod = resolveZeroArg(cellCls, "getSideButtonStartY", float.class);
        }

        private static Method resolveZeroArg(Class<?> cls, String rawName, Class<?> returnType) {
            Method m = MappedReflect.resolveMethodInHierarchy(cls, "ChatMessageCell", rawName);
            return (m != null && m.getReturnType() == returnType) ? m : null;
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
                if (sideButtonVisibleField.getType() == boolean.class) {
                    return sideButtonVisibleField.getBoolean(cell);
                }
                Object val = sideButtonVisibleField.get(cell);
                return val instanceof Boolean && (Boolean) val;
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
