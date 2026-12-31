package com.magiii.televipnext.features.ui.chatappearance;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig.ChatGestureAction;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;
import com.magiii.televipnext.xposed.pipelines.ActiveChatTracker;
import com.magiii.televipnext.xposed.pipelines.BubbleSideButton;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime hooks for Chat Screen &amp; Declutter:
 * greeting stickers, channel share/bar buttons, Send-As button,
 * chat gestures (double-tap, swipe, floating side button),
 * reactions visibility &amp; effects, and sticker timestamp/scale/cache protection.
 */
public final class ChatScreenHooks {

    private static final int TAG_STICKER_SCALE_STATE = 0x54565353;

    private static volatile boolean listenerRegistered = false;
    private static volatile boolean shareButtonHooked = false;
    private static volatile boolean reactionsHideHooked = false;
    private static volatile boolean chatListGesturesHooked = false;
    private static volatile boolean showFieldPanelHooked = false;
    private static volatile boolean sideButtonRegistered = false;
    private static volatile boolean reactionEffectsHooked = false;
    private static volatile boolean sendAsHooked = false;
    private static volatile boolean greetingHooked = false;
    private static volatile boolean channelBarHooked = false;
    private static volatile boolean pinnedBarHooked = false;
    private static volatile boolean stickerTimeHooked = false;
    private static volatile boolean stickerScaleHooked = false;
    private static volatile boolean stickerDeleteHooked = false;
    private static final Set<Class<?>> HOOKED_DOUBLE_TAP_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Set<Class<?>> HOOKED_GESTURE_DETECTOR_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Set<Class<?>> HOOKED_SWIPE_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, WeakReference<Object>> LISTENER_TO_CHAT =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, WeakReference<Object>> CHAT_LIST_TO_CHAT =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<int[]> SWIPE_TOUCH_DEPTH =
            ThreadLocal.withInitial(() -> new int[]{0});
    private static final ThreadLocal<int[]> DOUBLE_TAP_GESTURE_DEPTH =
            ThreadLocal.withInitial(() -> new int[]{0});
    private static final ConcurrentHashMap<Class<?>, ImageReceiverAccess> IR_ACCESS_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> CELL_GET_MSG_OBJ_CACHE =
            new ConcurrentHashMap<>();
    private static final Set<Class<?>> CELL_GET_MSG_OBJ_SCANNED = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<Class<?>, Method[]> MSG_STICKER_METHODS_CACHE =
            new ConcurrentHashMap<>();

    private static final class ImageReceiverAccess {
        final Method getX;
        final Method getY;
        final Method getW;
        final Method getH;
        final Method setCoords;
        final Field fx;
        final Field fy;
        final Field fw;
        final Field fh;

        ImageReceiverAccess(Class<?> cls) {
            this.getX = ReflectHelper.findMethodExactIfExists(cls, "getImageX");
            this.getY = ReflectHelper.findMethodExactIfExists(cls, "getImageY");
            this.getW = ReflectHelper.findMethodExactIfExists(cls, "getImageWidth");
            this.getH = ReflectHelper.findMethodExactIfExists(cls, "getImageHeight");
            String mappedSetCoords = Obfuscate.getMethodName("ImageReceiver", "setImageCoords");
            Method sc = mappedSetCoords != null
                    ? ReflectHelper.findMethodExactIfExists(
                            cls, mappedSetCoords, float.class, float.class, float.class, float.class)
                    : null;
            if (sc == null && !"setImageCoords".equals(mappedSetCoords)) {
                sc = ReflectHelper.findMethodExactIfExists(
                        cls, "setImageCoords", float.class, float.class, float.class, float.class);
            }
            this.setCoords = sc;
            Field x = MappedReflect.resolveField(cls, "ImageReceiver", "imageX");
            Field y = MappedReflect.resolveField(cls, "ImageReceiver", "imageY");
            Field w = MappedReflect.resolveField(cls, "ImageReceiver", "imageW");
            Field h = MappedReflect.resolveField(cls, "ImageReceiver", "imageH");
            if (x != null && y != null && w != null && h != null
                    && x.getType() == float.class && w.getType() == float.class) {
                this.fx = x;
                this.fy = y;
                this.fw = w;
                this.fh = h;
            } else {
                this.fx = null;
                this.fy = null;
                this.fw = null;
                this.fh = null;
            }
        }
    }

    public static final class StickerScaleState {
        WeakReference<Object> lastMsgRef;
        float baseW;
        float baseH;
        float lastAppliedW;
        float lastAppliedH;
    }

    private ChatScreenHooks() {}

    public static void init() {
        if (!listenerRegistered) {
            synchronized (ChatScreenHooks.class) {
                if (!listenerRegistered) {
                    listenerRegistered = true;
                    ChatScreenConfig.addListener(ChatScreenHooks::syncHooksForCurrentConfig);
                }
            }
        }
        syncHooksForCurrentConfig();
    }

    private static void syncHooksForCurrentConfig() {
        ChatScreenConfig.State cfg = ChatScreenConfig.load();
        if (sideButtonRegistered) {
            invalidateLiveCellsForSideButton();
        }
        if (cfg == null || !cfg.enabled) return;
        synchronized (ChatScreenHooks.class) {
            try {
                if (cfg.hideChannelShareButton && !shareButtonHooked) {
                    shareButtonHooked = true;
                    hookShareButtonDeclutter();
                }
                if (cfg.hideReactionsUnderMessages && !reactionsHideHooked) {
                    reactionsHideHooked = true;
                    hookReactionsVisibilityDeclutter();
                }
                boolean anyGestureActive = shouldHookDoubleTap(cfg)
                        || shouldHookSwipe(cfg)
                        || shouldRegisterSideButton(cfg);
                if (anyGestureActive) {
                    if (!chatListGesturesHooked) {
                        chatListGesturesHooked = true;
                        hookChatListGestures();
                    }
                    Object liveChat = ActiveChatTracker.getActiveChatFragment();
                    if (liveChat != null) {
                        attachConcreteChatListGestures(liveChat, cfg);
                    }
                }
                if (shouldHookSwipe(cfg) && !showFieldPanelHooked) {
                    showFieldPanelHooked = true;
                    hookSwipeShowFieldPanel();
                }
                if (shouldRegisterSideButton(cfg) && !sideButtonRegistered) {
                    sideButtonRegistered = true;
                    registerCustomSideButton();
                    invalidateLiveCellsForSideButton();
                }
                if (cfg.turnOffReactionEffects && !reactionEffectsHooked) {
                    reactionEffectsHooked = true;
                    hookReactionGuards();
                }
                if (cfg.hideSendAsButton && !sendAsHooked) {
                    sendAsHooked = true;
                    hookSendAsDeclutter();
                }
                if (cfg.hideGreetingStickers && !greetingHooked) {
                    greetingHooked = true;
                    hookGreetingDeclutter();
                }
                if (cfg.hideChannelBarButtons && !channelBarHooked) {
                    channelBarHooked = true;
                    hookChannelBarDeclutter();
                }
                if (cfg.hidePinnedBar && !pinnedBarHooked) {
                    pinnedBarHooked = true;
                    hookPinnedBarDeclutter();
                }
                if (cfg.hideTimeOnStickers && !stickerTimeHooked) {
                    stickerTimeHooked = true;
                    hookStickerTimeDeclutter();
                }
                if (ChatScreenConfig.normalizeStickerScale(cfg.stickerScalePercent) != 100 && !stickerScaleHooked) {
                    stickerScaleHooked = true;
                    hookStickerScaleMeasure();
                }
                if (cfg.keepDownloadedStickers && !stickerDeleteHooked) {
                    stickerDeleteHooked = true;
                    hookStickerFileDeleteGuard();
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    private static void hookShareButtonDeclutter() {
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        String shareM = Obfuscate.getMethodName("ChatMessageCell", "checkNeedDrawShareButton");
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (msgObjCls != null && shareM != null) {
            Method target = ReflectHelper.findMethodExactIfExists(cellCls, shareM, msgObjCls);
            if (target == null && !"checkNeedDrawShareButton".equals(shareM)) {
                target = ReflectHelper.findMethodExactIfExists(cellCls, "checkNeedDrawShareButton", msgObjCls);
            }
            if (target != null && target.getReturnType() == boolean.class) {
                HMethod.hookMethod(target, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (cfg.enabled && cfg.hideChannelShareButton) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }
    }

    private static void hookReactionsVisibilityDeclutter() {
        Class<?> rlibCls = ClassLoad.getClass(ClassNames.REACTIONS_LAYOUT_IN_BUBBLE, Utils.classLoader, false);
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (rlibCls != null && msgObjCls != null) {
            String setMsgName = Obfuscate.getMethodName("ReactionsLayoutInBubble", "setMessage");
            for (Method m : rlibCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                String mn = m.getName();
                if (!"setMessage".equals(mn) && (setMsgName == null || !setMsgName.equals(mn))) {
                    continue;
                }
                Class<?>[] pt = m.getParameterTypes();
                boolean sig3 = pt.length == 3 && pt[0] == msgObjCls && pt[1] == boolean.class;
                boolean sig4 = pt.length == 4 && pt[0] == msgObjCls && pt[1] == boolean.class && pt[2] == boolean.class;
                if (!sig3 && !sig4) continue;
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (cfg.enabled && cfg.hideReactionsUnderMessages
                                && param.args != null && param.args.length > 0) {
                            param.args[0] = null;
                        }
                    }
                });
            }
        }

        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;

        String reactM = Obfuscate.getMethodName("ChatMessageCell", "hasReactionsToDraw");
        if (reactM != null) {
            Method target = ReflectHelper.findMethodExactIfExists(cellCls, reactM);
            if (target == null && !"hasReactionsToDraw".equals(reactM)) {
                target = ReflectHelper.findMethodExactIfExists(cellCls, "hasReactionsToDraw");
            }
            if (target != null && target.getReturnType() == boolean.class) {
                HMethod.hookMethod(target, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (cfg.enabled && cfg.hideReactionsUnderMessages) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        }

        String drawReactM = Obfuscate.getMethodName("ChatMessageCell", "drawReactionsLayout");
        if (drawReactM != null) {
            Method drawTarget = ReflectHelper.findMethodExactIfExists(
                    cellCls, drawReactM, Canvas.class, float.class, Integer.class);
            if (drawTarget == null && !"drawReactionsLayout".equals(drawReactM)) {
                drawTarget = ReflectHelper.findMethodExactIfExists(
                        cellCls, "drawReactionsLayout", Canvas.class, float.class, Integer.class);
            }
            if (drawTarget != null) {
                HMethod.hookMethod(drawTarget, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (cfg.enabled && cfg.hideReactionsUnderMessages) {
                            param.setResult(null);
                        }
                    }
                });
            }
        }
    }

    static boolean shouldHookDoubleTap(ChatScreenConfig.State cfg) {
        return cfg != null && cfg.enabled
                && cfg.effectiveDoubleTapAction() != ChatGestureAction.DEFAULT;
    }

    static boolean shouldHookSwipe(ChatScreenConfig.State cfg) {
        return cfg != null && cfg.enabled
                && cfg.effectiveSwipeAction() != ChatGestureAction.DEFAULT;
    }

    static boolean shouldRegisterSideButton(ChatScreenConfig.State cfg) {
        return cfg != null && cfg.enabled
                && cfg.effectiveSideButtonAction() != ChatGestureAction.DEFAULT;
    }

    static void enterSwipeTouchScope() {
        SWIPE_TOUCH_DEPTH.get()[0]++;
    }

    static void exitSwipeTouchScope() {
        int[] depth = SWIPE_TOUCH_DEPTH.get();
        if (depth[0] > 1) {
            depth[0]--;
        } else {
            SWIPE_TOUCH_DEPTH.remove();
        }
    }

    static boolean isSwipeTouchScopeActive() {
        return SWIPE_TOUCH_DEPTH.get()[0] > 0;
    }

    static void runInSwipeTouchScope(Runnable action) {
        if (action == null) return;
        enterSwipeTouchScope();
        try {
            action.run();
        } finally {
            exitSwipeTouchScope();
        }
    }

    static boolean shouldInterceptSwipeShowFieldPanel(boolean swipeTouchActive, Object[] args) {
        return swipeTouchActive
                && args != null
                && args.length >= 8
                && Boolean.TRUE.equals(args[0])
                && args[1] != null;
    }

    static Method findProcessTouchEventMethod(Class<?> chatListViewCls) {
        if (chatListViewCls == null || chatListViewCls.isInterface()
                || Modifier.isAbstract(chatListViewCls.getModifiers())) {
            return null;
        }
        Method named = null;
        Method single = null;
        int count = 0;
        for (Method m : chatListViewCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())) continue;
            if (m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length != 1 || pt[0] != MotionEvent.class) continue;
            if ("processTouchEvent".equals(m.getName())) {
                named = m;
            }
            single = m;
            count++;
        }
        if (named != null) return named;
        return count == 1 ? single : null;
    }

    static void enterDoubleTapGestureScope() {
        DOUBLE_TAP_GESTURE_DEPTH.get()[0]++;
    }

    static void exitDoubleTapGestureScope() {
        int[] depth = DOUBLE_TAP_GESTURE_DEPTH.get();
        if (depth[0] > 1) {
            depth[0]--;
        } else {
            DOUBLE_TAP_GESTURE_DEPTH.remove();
        }
    }

    static boolean isDoubleTapGestureScopeActive() {
        return DOUBLE_TAP_GESTURE_DEPTH.get()[0] > 0;
    }

    static void runInDoubleTapGestureScope(Runnable action) {
        if (action == null) return;
        enterDoubleTapGestureScope();
        try {
            action.run();
        } finally {
            exitDoubleTapGestureScope();
        }
    }

    static View findViewArg(Object[] args) {
        if (args == null) return null;
        for (Object arg : args) {
            if (arg instanceof View) return (View) arg;
        }
        return null;
    }

    private static void hookChatListGestures() {
        ActiveChatTracker.registerCreateViewAnyListener((chatFrag, account, dialogId) -> {
            ChatScreenConfig.State cfg = ChatScreenConfig.load();
            if (chatFrag == null) return;
            if (!shouldHookDoubleTap(cfg) && !shouldHookSwipe(cfg) && !shouldRegisterSideButton(cfg)) {
                return;
            }
            attachConcreteChatListGestures(chatFrag, cfg);
        });
    }

    private static void attachConcreteChatListGestures(Object chatActivity, ChatScreenConfig.State cfg) {
        try {
            Object lvObj = MappedReflect.getObject(chatActivity, "ChatActivity", "chatListView");
            if (lvObj == null) return;
            if (lvObj instanceof View) {
                CHAT_LIST_TO_CHAT.put((View) lvObj, new WeakReference<>(chatActivity));
            }
            if (shouldHookSwipe(cfg)) {
                hookConcreteSwipeMethod(lvObj.getClass());
            }
            if (shouldHookDoubleTap(cfg)) {
                boolean needsGestureScope = false;
                for (Class<?> c = lvObj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                        f.setAccessible(true);
                        Object candidate = f.get(lvObj);
                        if (candidate == null || candidate instanceof View) continue;
                        DoubleTapMethods methods = findDoubleTapMethods(candidate.getClass());
                        if (methods != null) {
                            LISTENER_TO_CHAT.put(candidate, new WeakReference<>(chatActivity));
                            hookConcreteDoubleTapListenerClass(candidate.getClass(), methods);
                            if (methods.requiresGestureScope()) {
                                needsGestureScope = true;
                            }
                        }
                    }
                }
                if (needsGestureScope) {
                    attachGestureDetectorDoubleTapScopeHooks(lvObj);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isTraversableAppClass(Class<?> cls) {
        if (cls == null || cls.isPrimitive() || cls.isArray() || cls.isEnum() || cls.isAnnotation()) {
            return false;
        }
        String name = cls.getName();
        return !(name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("kotlin.")
                || name.startsWith("kotlinx.")
                || name.startsWith("android.")
                || name.startsWith("androidx.")
                || name.startsWith("dalvik.")
                || name.startsWith("sun.")
                || name.startsWith("libcore."));
    }

    static Set<Class<?>> findDoubleTapGestureListenerClasses(Object root) {
        if (root == null) return Collections.emptySet();
        final int maxDepth = 3;
        final int maxVisited = 256;
        Set<Class<?>> found = new LinkedHashSet<>();
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Object[]> queue = new ArrayDeque<>();
        queue.add(new Object[]{root, 0});
        while (!queue.isEmpty() && visited.size() < maxVisited) {
            Object[] node = queue.poll();
            Object current = node[0];
            int depth = (Integer) node[1];
            if (current == null || !visited.add(current)) continue;

            if (current instanceof GestureDetector.OnDoubleTapListener
                    && current.getClass() != GestureDetector.SimpleOnGestureListener.class) {
                found.add(current.getClass());
                continue;
            }
            if (current instanceof GestureDetector) {
                if (depth < maxDepth) {
                    for (String fn : new String[]{"mListener", "mDoubleTapListener"}) {
                        try {
                            Field gf = ReflectHelper.findFieldIfExists(GestureDetector.class, fn);
                            if (gf != null) {
                                gf.setAccessible(true);
                                Object gl = gf.get(current);
                                if (gl != null) {
                                    queue.add(new Object[]{gl, depth + 1});
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                }
                continue;
            }
            if (depth >= maxDepth) continue;
            if (current instanceof List<?>) {
                for (Object item : (List<?>) current) {
                    if (item != null && !(item instanceof View)) {
                        queue.add(new Object[]{item, depth + 1});
                    }
                }
                continue;
            }
            for (Class<?> c = current.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                if (depth == 0 && "android.view.ViewGroup".equals(c.getName())) {
                    break;
                }
                if (depth > 0 && !isTraversableAppClass(c)) {
                    break;
                }
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic() || f.getType().isPrimitive()) {
                        continue;
                    }
                    try {
                        f.setAccessible(true);
                        Object val = f.get(current);
                        if (val == null || val instanceof View || val instanceof Context
                                || val instanceof Resources || val instanceof String
                                || val instanceof Class<?> || val.getClass().isArray()) {
                            continue;
                        }
                        if (val instanceof GestureDetector.OnDoubleTapListener
                                || val instanceof GestureDetector
                                || (depth == 0 && val instanceof List<?>)
                                || isTraversableAppClass(val.getClass())) {
                            queue.add(new Object[]{val, depth + 1});
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }
        return found;
    }

    private static void attachGestureDetectorDoubleTapScopeHooks(Object lvObj) {
        for (Class<?> listenerCls : findDoubleTapGestureListenerClasses(lvObj)) {
            hookGestureOnDoubleTapMethod(listenerCls);
        }
    }

    private static void hookGestureOnDoubleTapMethod(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_GESTURE_DETECTOR_CLASSES.add(listenerCls)) return;
        Method m = ReflectHelper.findMethodInHierarchy(listenerCls, "onDoubleTap", MotionEvent.class);
        if (m == null || Modifier.isAbstract(m.getModifiers())
                || m.getDeclaringClass() == GestureDetector.SimpleOnGestureListener.class) {
            return;
        }
        HMethod.hookMethod(m, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                enterDoubleTapGestureScope();
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                exitDoubleTapGestureScope();
            }
        });
    }

    private static void hookConcreteSwipeMethod(Class<?> chatListViewCls) {
        Method swipeM = findProcessTouchEventMethod(chatListViewCls);
        if (swipeM == null) return;
        if (!HOOKED_SWIPE_CLASSES.add(chatListViewCls)) return;
        HMethod.hookMethod(swipeM, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                enterSwipeTouchScope();
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                exitSwipeTouchScope();
            }
        });
    }

    private static void hookSwipeShowFieldPanel() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;
        String showPanelName = Obfuscate.getMethodName("ChatActivity", "showFieldPanel");
        if (showPanelName == null || showPanelName.isEmpty()) return;
        XposedCompat.hookAllMethods(chatCls, showPanelName, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isSwipeTouchScopeActive() || param.thisObject == null) return;
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                if (!cfg.enabled) return;
                ChatGestureAction swipe = cfg.effectiveSwipeAction();
                if (swipe == ChatGestureAction.DEFAULT) return;
                if (!shouldInterceptSwipeShowFieldPanel(true, param.args)) return;
                Object rawMsgObj = param.args[1];
                if (ChatGestureActionDispatcher.isServiceMessage(rawMsgObj)) return;
                param.setResult(null);
                if (swipe == ChatGestureAction.NONE) return;
                final WeakReference<Object> chatRef = new WeakReference<>(param.thisObject);
                final WeakReference<Object> msgRef = new WeakReference<>(rawMsgObj);
                MainThread.post(() -> {
                    Object cf = chatRef.get();
                    Object mo = msgRef.get();
                    if (cf != null && mo != null) {
                        ChatGestureActionDispatcher.dispatch(swipe, cf, null, mo);
                    }
                });
            }
        });
    }

    private static void registerCustomSideButton() {
        MessageBubblePipeline.registerSideButton(new BubbleSideButton.Action() {
            @Override
            public String getId() {
                return ChatGestureActionDispatcher.SIDE_BUTTON_ID;
            }

            @Override
            public int getPriority() {
                return BubbleSideButton.PRIORITY_CUSTOM_ACTION;
            }

            @Override
            public boolean isGloballyEnabled() {
                return shouldRegisterSideButton(ChatScreenConfig.load());
            }

            @Override
            public BubbleSideButton.ButtonState evaluate(View cell, Object rawMsgObj) {
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                if (!shouldRegisterSideButton(cfg)) return null;
                return ChatGestureActionDispatcher.evaluateSideButton(
                        cfg.effectiveSideButtonAction(), cell, rawMsgObj, resolveChatForCell(cell, rawMsgObj));
            }

            @Override
            public void drawIcon(
                    Context ctx,
                    Canvas canvas,
                    float cx,
                    float cy,
                    float iconSizePx,
                    BubbleSideButton.ButtonState state) {
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                ChatGestureActionDispatcher.drawSideButtonIcon(
                        ctx, cfg.effectiveSideButtonAction(), canvas, cx, cy, iconSizePx, state);
            }

            @Override
            public void onTap(View cell, Object rawMsgObj) {
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                if (!shouldRegisterSideButton(cfg)) return;
                ChatGestureActionDispatcher.dispatch(
                        cfg.effectiveSideButtonAction(), resolveChatForCell(cell, rawMsgObj), cell, rawMsgObj);
            }
        });
    }

    private static void invalidateLiveCellsForSideButton() {
        MainThread.post(() -> {
            try {
                for (View cell : MessageBubblePipeline.snapshotLiveCells()) {
                    MessageBubblePipeline.invalidateCellWithParent(cell);
                }
            } catch (Throwable ignored) {}
        });
    }

    static Object resolveChatWithFallback(Object primaryChat, Object trackerChatByDialog, Object trackerActiveChat) {
        if (primaryChat != null) return primaryChat;
        if (trackerChatByDialog != null) return trackerChatByDialog;
        return trackerActiveChat;
    }

    private static Object resolveFallbackChatFromTracker(Object rawMsgObj) {
        long dialogId = 0L;
        int account = 0;
        if (rawMsgObj != null) {
            try {
                Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
                dialogId = MessageObject.resolveDialogId(rawMsgObj, owner);
                account = readMessageAccountSafe(rawMsgObj);
            } catch (Throwable ignored) {}
        }
        Object byAccount = dialogId != 0L ? ActiveChatTracker.getChatFragment(account, dialogId) : null;
        if (byAccount != null) return byAccount;
        Object byDialog = dialogId != 0L ? ActiveChatTracker.getChatFragmentForDialog(dialogId) : null;
        return resolveChatWithFallback(null, byDialog, ActiveChatTracker.getActiveChatFragment());
    }

    private static int readMessageAccountSafe(Object rawMsgObj) {
        try {
            return Math.max(0, com.magiii.televipnext.features.translator.TranslatorHooks.extractMessageAccount(rawMsgObj));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Object resolveChatForListener(Object listener, Object rawMsgObj) {
        Object primary = null;
        if (listener != null) {
            WeakReference<Object> ref = LISTENER_TO_CHAT.get(listener);
            primary = ref != null ? ref.get() : null;
        }
        return primary != null ? primary : resolveFallbackChatFromTracker(rawMsgObj);
    }

    private static Object resolveChatForCell(View cell, Object rawMsgObj) {
        if (cell != null) {
            ViewParent p = cell.getParent();
            for (int depth = 0; p != null && depth < 4; depth++, p = p.getParent()) {
                if (p instanceof View) {
                    WeakReference<Object> ref = CHAT_LIST_TO_CHAT.get(p);
                    if (ref != null) {
                        Object chat = ref.get();
                        if (chat != null) return chat;
                    }
                }
            }
        }
        return resolveFallbackChatFromTracker(rawMsgObj);
    }

    static final class DoubleTapMethods {
        final Method hasDoubleTap;
        final Method onDoubleTap;
        final Method[] ambiguousOnDoubleTapCandidates;

        DoubleTapMethods(Method hasDoubleTap, Method onDoubleTap) {
            this(hasDoubleTap, onDoubleTap, null);
        }

        DoubleTapMethods(Method hasDoubleTap, Method onDoubleTap, Method[] ambiguousOnDoubleTapCandidates) {
            this.hasDoubleTap = hasDoubleTap;
            this.onDoubleTap = onDoubleTap;
            this.ambiguousOnDoubleTapCandidates = ambiguousOnDoubleTapCandidates;
        }

        boolean requiresGestureScope() {
            return onDoubleTap == null
                    && ambiguousOnDoubleTapCandidates != null
                    && ambiguousOnDoubleTapCandidates.length > 0;
        }
    }

    private static boolean isInterfaceDefaultMatch(Class<?> listenerCls, Method impl) {
        ArrayDeque<Class<?>> queue = new ArrayDeque<>(Arrays.asList(listenerCls.getInterfaces()));
        Set<Class<?>> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            Class<?> iface = queue.poll();
            if (iface == null || !seen.add(iface)) continue;
            try {
                Method im = iface.getDeclaredMethod(impl.getName(), impl.getParameterTypes());
                if (im.getReturnType() == impl.getReturnType()
                        && !Modifier.isStatic(im.getModifiers())
                        && !Modifier.isAbstract(im.getModifiers())) {
                    return true;
                }
            } catch (NoSuchMethodException ignored) {}
            queue.addAll(Arrays.asList(iface.getInterfaces()));
        }
        return false;
    }

    static DoubleTapMethods findDoubleTapMethods(Class<?> listenerCls) {
        if (listenerCls == null || listenerCls.isInterface() || Modifier.isAbstract(listenerCls.getModifiers())) {
            return null;
        }
        Method hasDoubleTap2 = null;
        Method hasDoubleTap1 = null;
        int hasDoubleTap1Count = 0;
        Method onDoubleTap4 = null;
        Method onDoubleTap3 = null;
        int onDoubleTap3Count = 0;
        List<Method> fourArgMethods = new ArrayList<>(2);
        for (Method m : listenerCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (m.getReturnType() == boolean.class) {
                if (pt.length == 2 && pt[0] == View.class && pt[1] == int.class) {
                    hasDoubleTap2 = m;
                } else if (pt.length == 1 && pt[0] == View.class) {
                    hasDoubleTap1 = m;
                    hasDoubleTap1Count++;
                }
            } else if (m.getReturnType() == void.class) {
                if (pt.length == 4) {
                    int views = 0, ints = 0, floats = 0;
                    for (Class<?> p : pt) {
                        if (p == View.class) views++;
                        else if (p == int.class) ints++;
                        else if (p == float.class) floats++;
                    }
                    if (views == 1 && ints == 1 && floats == 2) {
                        fourArgMethods.add(m);
                        if (pt[0] == View.class && pt[1] == int.class
                                && pt[2] == float.class && pt[3] == float.class
                                && "onDoubleTap".equals(m.getName())) {
                            onDoubleTap4 = m;
                        }
                    }
                } else if (pt.length == 3 && pt[0] == View.class
                        && pt[1] == float.class && pt[2] == float.class) {
                    onDoubleTap3 = m;
                    onDoubleTap3Count++;
                }
            }
        }
        if (fourArgMethods.isEmpty()) return null;
        Method hasDoubleTap = hasDoubleTap2 != null
                ? hasDoubleTap2
                : (hasDoubleTap1Count == 1 ? hasDoubleTap1 : null);
        if (hasDoubleTap == null) return null;

        if (onDoubleTap4 != null) {
            return new DoubleTapMethods(hasDoubleTap, onDoubleTap4);
        }
        if (fourArgMethods.size() == 2) {
            Method defaultMatch = null;
            int defaultCount = 0;
            for (Method cand : fourArgMethods) {
                if (isInterfaceDefaultMatch(listenerCls, cand)) {
                    defaultMatch = cand;
                    defaultCount++;
                }
            }
            if (defaultCount == 1) {
                return new DoubleTapMethods(hasDoubleTap, defaultMatch);
            }
        }
        if (onDoubleTap3Count == 1) {
            return new DoubleTapMethods(hasDoubleTap, onDoubleTap3);
        }
        if (fourArgMethods.size() == 2) {
            return new DoubleTapMethods(hasDoubleTap, null, fourArgMethods.toArray(new Method[0]));
        }
        return new DoubleTapMethods(hasDoubleTap, null);
    }

    private static Object resolveDoubleTapTargetMessage(ChatGestureAction dt, View cell, Object rawMsgObj) {
        if (rawMsgObj == null) return null;
        return dt == ChatGestureAction.TRANSLATE
                ? MessageBubblePipeline.resolveAlbumPrimaryTextMessage(cell, rawMsgObj)
                : rawMsgObj;
    }

    private static void handleOnDoubleTapIntercept(BaseMethodHook.MethodHookParam param, boolean requireGestureScope) {
        if (requireGestureScope && !isDoubleTapGestureScopeActive()) return;
        ChatScreenConfig.State cfg = ChatScreenConfig.load();
        if (!cfg.enabled) return;
        ChatGestureAction dt = cfg.effectiveDoubleTapAction();
        if (dt == ChatGestureAction.DEFAULT) return;
        param.setResult(null);
        if (dt == ChatGestureAction.NONE) return;
        View cell = findViewArg(param.args);
        Object rawMsgObj = readCellMessageObject(cell);
        Object targetMsgObj = resolveDoubleTapTargetMessage(dt, cell, rawMsgObj);
        if (targetMsgObj == null) return;
        Object chatFrag = resolveChatForListener(param.thisObject, targetMsgObj);
        final WeakReference<Object> chatRef = new WeakReference<>(chatFrag);
        final WeakReference<View> cellRef = new WeakReference<>(cell);
        final WeakReference<Object> msgRef = new WeakReference<>(targetMsgObj);
        MainThread.post(() -> {
            Object mo = msgRef.get();
            if (mo != null) {
                ChatGestureActionDispatcher.dispatch(dt, chatRef.get(), cellRef.get(), mo);
            }
        });
    }

    private static void hookConcreteDoubleTapListenerClass(Class<?> listenerCls, DoubleTapMethods methods) {
        if (methods == null) return;
        if (!HOOKED_DOUBLE_TAP_CLASSES.add(listenerCls)) return;

        HMethod.hookMethod(methods.hasDoubleTap, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                if (!cfg.enabled) return;
                ChatGestureAction dt = cfg.effectiveDoubleTapAction();
                if (dt == ChatGestureAction.DEFAULT) return;
                if (dt == ChatGestureAction.NONE) {
                    param.setResult(Boolean.FALSE);
                    return;
                }
                View cell = findViewArg(param.args);
                Object rawMsgObj = readCellMessageObject(cell);
                Object targetMsgObj = resolveDoubleTapTargetMessage(dt, cell, rawMsgObj);
                Object chatFrag = resolveChatForListener(param.thisObject, targetMsgObj);
                boolean eligible = targetMsgObj != null
                        && ChatGestureActionDispatcher.isEligible(dt, targetMsgObj, chatFrag);
                param.setResult(eligible);
            }
        });
        if (methods.onDoubleTap != null) {
            HMethod.hookMethod(methods.onDoubleTap, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    handleOnDoubleTapIntercept(param, false);
                }
            });
        } else if (methods.ambiguousOnDoubleTapCandidates != null) {
            BaseMethodHook scopedHook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    handleOnDoubleTapIntercept(param, true);
                }
            };
            for (Method cand : methods.ambiguousOnDoubleTapCandidates) {
                HMethod.hookMethod(cand, scopedHook);
            }
        }
    }

    private static void hookReactionGuards() {
        Class<?> reoCls = ClassLoad.getClass(ClassNames.REACTIONS_EFFECT_OVERLAY, Utils.classLoader, false);
        if (reoCls != null) {
            String showName = Obfuscate.getMethodName("ReactionsEffectOverlay", "show");
            for (Method m : reoCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                if (("show".equals(m.getName()) || (showName != null && showName.equals(m.getName())))
                        && m.getParameterCount() >= 8) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            ChatScreenConfig.State cfg = ChatScreenConfig.load();
                            if (cfg.enabled && cfg.turnOffReactionEffects) {
                                param.setResult(null);
                            }
                        }
                    });
                }
            }
        }
    }

    private static void hookSendAsDeclutter() {
        Class<?> enterCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY_ENTER_VIEW, Utils.classLoader, false);
        if (enterCls == null) return;
        String sendAsName = Obfuscate.getMethodName("ChatActivityEnterView", "updateSendAsButton");
        Method m = ReflectHelper.findMethodExactIfExists(enterCls, sendAsName, boolean.class, boolean.class);
        if (m == null && !"updateSendAsButton".equals(sendAsName)) {
            m = ReflectHelper.findMethodExactIfExists(enterCls, "updateSendAsButton", boolean.class, boolean.class);
        }
        if (m != null) {
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ChatScreenConfig.State cfg = ChatScreenConfig.load();
                    if (!cfg.enabled || !cfg.hideSendAsButton || param.thisObject == null) return;
                    try {
                        Object btn = MappedReflect.getObject(param.thisObject, "ChatActivityEnterView", "senderSelectView");
                        if (btn instanceof View) {
                            ((View) btn).setVisibility(View.GONE);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    private static void hookGreetingDeclutter() {
        Class<?> greetCls = ClassLoad.getClass(ClassNames.CHAT_GREETINGS_VIEW, Utils.classLoader, false);
        if (greetCls != null) {
            for (Constructor<?> ctor : greetCls.getDeclaredConstructors()) {
                XposedCompat.hookConstructor(ctor, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!(param.thisObject instanceof View)) return;
                        final View gv = (View) param.thisObject;
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (cfg.enabled && cfg.hideGreetingStickers) {
                            gv.setVisibility(View.GONE);
                        }
                        gv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                            @Override
                            public void onViewAttachedToWindow(View v) {
                                ChatScreenConfig.State c = ChatScreenConfig.load();
                                if (c.enabled && c.hideGreetingStickers) {
                                    v.setVisibility(View.GONE);
                                }
                            }

                            @Override
                            public void onViewDetachedFromWindow(View v) {}
                        });
                    }
                });
            }
            Method setVisM = ReflectHelper.findMethodExactIfExists(greetCls, "setVisibility", int.class);
            if (setVisM != null && setVisM.getDeclaringClass() == greetCls) {
                HMethod.hookMethod(setVisM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (cfg.enabled && cfg.hideGreetingStickers
                                && param.args != null && param.args.length > 0) {
                            param.args[0] = View.GONE;
                        }
                    }
                });
            }
            Method onMeasureM = ReflectHelper.findMethodExactIfExists(greetCls, "onMeasure", int.class, int.class);
            if (onMeasureM != null && onMeasureM.getDeclaringClass() == greetCls) {
                final Method setMeasuredDim = ReflectHelper.findMethodInHierarchy(
                        greetCls, "setMeasuredDimension", int.class, int.class);
                if (setMeasuredDim != null) {
                    setMeasuredDim.setAccessible(true);
                    HMethod.hookMethod(onMeasureM, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            ChatScreenConfig.State cfg = ChatScreenConfig.load();
                            if (cfg.enabled && cfg.hideGreetingStickers && param.thisObject instanceof View) {
                                try {
                                    ((View) param.thisObject).setVisibility(View.GONE);
                                    setMeasuredDim.invoke(param.thisObject, 0, 0);
                                    param.setResult(null);
                                } catch (Throwable ignored) {}
                            }
                        }
                    });
                }
            }
        }

        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;
        Method greetM = ReflectHelper.findMethodExactIfExists(chatCls, "updateGreetingLock");
        if (greetM != null) {
            HMethod.hookMethod(greetM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ChatScreenConfig.State cfg = ChatScreenConfig.load();
                    if (!cfg.enabled || !cfg.hideGreetingStickers || param.thisObject == null) return;
                    try {
                        Object greet = MappedReflect.getObject(param.thisObject, "ChatActivity", "greetingsViewContainer");
                        if (greet instanceof View) {
                            ((View) greet).setVisibility(View.GONE);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    private static void hookChannelBarDeclutter() {
        Class<?> layoutCls = ClassLoad.getClass(
                ClassNames.CHAT_ACTIVITY_CHANNEL_BUTTONS_LAYOUT, Utils.classLoader, false);
        if (layoutCls != null) {
            String showBtnName = Obfuscate.getMethodName("ChatActivityChannelButtonsLayout", "showButton");
            Method showBtnM = showBtnName != null
                    ? ReflectHelper.findMethodExactIfExists(layoutCls, showBtnName, int.class, boolean.class, boolean.class)
                    : null;
            if (showBtnM == null && !"showButton".equals(showBtnName)) {
                showBtnM = ReflectHelper.findMethodExactIfExists(
                        layoutCls, "showButton", int.class, boolean.class, boolean.class);
            }
            if (showBtnM != null) {
                HMethod.hookMethod(showBtnM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (cfg.enabled && cfg.hideChannelBarButtons
                                && param.args != null && param.args.length >= 2) {
                            param.args[1] = Boolean.FALSE;
                        }
                    }
                });
            }
        }

        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;
        Method bottomOverlayM = ReflectHelper.findMethodExactIfExists(chatCls, "updateBottomOverlay", boolean.class);
        if (bottomOverlayM != null) {
            HMethod.hookMethod(bottomOverlayM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    ChatScreenConfig.State cfg = ChatScreenConfig.load();
                    if (!cfg.enabled || !cfg.hideChannelBarButtons || param.thisObject == null) return;
                    String[] clutterFields = new String[]{
                            "channelSearchButton", "channelDirectMessagesButton",
                            "channelInfoButton", "bottomOverlayGiftButton"
                    };
                    for (String fn : clutterFields) {
                        try {
                            Object btn = ReflectHelper.getObjectField(param.thisObject, fn);
                            if (btn instanceof View) {
                                ((View) btn).setVisibility(View.GONE);
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            });
        }
    }

    private static void hookPinnedBarDeclutter() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;
        BaseMethodHook hidePinnedHook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                if (!cfg.enabled || !cfg.hidePinnedBar || param.thisObject == null) return;
                View pinnedView = new ChatActivity(param.thisObject).getPinnedMessageView();
                if (pinnedView != null && pinnedView.getVisibility() != View.GONE) {
                    pinnedView.setVisibility(View.GONE);
                }
            }
        };
        Method createPinnedM = MappedReflect.resolveMethod(
                chatCls, "ChatActivity", "createPinnedMessageView");
        if (createPinnedM != null) {
            HMethod.hookMethod(createPinnedM, hidePinnedHook);
        }
        Method updatePinnedM = MappedReflect.probeInstanceMethod(
                chatCls, "ChatActivity", "updatePinnedMessageView", boolean.class, int.class);
        if (updatePinnedM == null) {
            updatePinnedM = MappedReflect.probeInstanceMethod(
                    chatCls, "ChatActivity", "updatePinnedMessageView", int.class, boolean.class);
        }
        if (updatePinnedM != null) {
            HMethod.hookMethod(updatePinnedM, hidePinnedHook);
        }
    }

    private static void hookStickerTimeDeclutter() {
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;
        BaseMethodHook hideStickerTimeHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                if (!cfg.enabled || !cfg.hideTimeOnStickers || param.thisObject == null) return;
                if (isStickerOrAnimatedEmojiCell(param.thisObject)) {
                    param.setResult(null);
                }
            }
        };
        String drawTimeName = Obfuscate.getMethodName("ChatMessageCell", "drawTime");
        Method drawTimeM = ReflectHelper.findMethodExactIfExists(
                cellCls, drawTimeName, Canvas.class, float.class, boolean.class);
        if (drawTimeM == null) {
            drawTimeM = ReflectHelper.findMethodExactIfExists(
                    cellCls, drawTimeName, float.class, Canvas.class, boolean.class);
        }
        if (drawTimeM == null && !"drawTime".equals(drawTimeName)) {
            drawTimeM = ReflectHelper.findMethodExactIfExists(
                    cellCls, "drawTime", Canvas.class, float.class, boolean.class);
            if (drawTimeM == null) {
                drawTimeM = ReflectHelper.findMethodExactIfExists(
                        cellCls, "drawTime", float.class, Canvas.class, boolean.class);
            }
        }
        if (drawTimeM != null) {
            HMethod.hookMethod(drawTimeM, hideStickerTimeHook);
        }
        String drawTimeIntName = Obfuscate.getMethodName("ChatMessageCell", "drawTimeInternal");
        Method drawTimeIntM = ReflectHelper.findMethodExactIfExists(
                cellCls, drawTimeIntName,
                Canvas.class, float.class, boolean.class, float.class,
                android.text.StaticLayout.class, float.class, boolean.class);
        if (drawTimeIntM == null && !"drawTimeInternal".equals(drawTimeIntName)) {
            drawTimeIntM = ReflectHelper.findMethodExactIfExists(
                    cellCls, "drawTimeInternal",
                    Canvas.class, float.class, boolean.class, float.class,
                    android.text.StaticLayout.class, float.class, boolean.class);
        }
        if (drawTimeIntM != null) {
            HMethod.hookMethod(drawTimeIntM, hideStickerTimeHook);
        }
    }

    private static void hookStickerScaleMeasure() {
        Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
        if (cellCls == null) return;
        Method onMeasureM = ReflectHelper.findMethodExactIfExists(cellCls, "onMeasure", int.class, int.class);
        if (onMeasureM != null) {
            HMethod.hookMethod(onMeasureM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    View cell = (View) param.thisObject;
                    ChatScreenConfig.State cfg = ChatScreenConfig.load();
                    float scale = (cfg.enabled && cfg.stickerScalePercent != 100)
                            ? ChatScreenConfig.normalizeStickerScale(cfg.stickerScalePercent) / 100f
                            : 1.0f;
                    StickerScaleState existing = cell.getTag(TAG_STICKER_SCALE_STATE) instanceof StickerScaleState
                            ? (StickerScaleState) cell.getTag(TAG_STICKER_SCALE_STATE) : null;
                    if (scale == 1.0f && existing == null) return;
                    Object msgObj = readCellMessageObject(cell);
                    if (msgObj == null || !isPureStickerMessage(msgObj)) return;
                    try {
                        Object img = MappedReflect.getObject(cell, "ChatMessageCell", "photoImage");
                        if (img == null) return;
                        float[] xywh = readImageReceiverBounds(img);
                        if (xywh == null || xywh[2] <= 40f || xywh[3] <= 40f) return;
                        if (existing == null) {
                            existing = new StickerScaleState();
                            cell.setTag(TAG_STICKER_SCALE_STATE, existing);
                        }
                        float[] targetWh = computeScaledStickerSize(existing, msgObj, xywh[2], xywh[3], scale);
                        if (targetWh != null) {
                            writeImageReceiverBounds(img, xywh[0], xywh[1], targetWh[0], targetWh[1]);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    private static void hookStickerFileDeleteGuard() {
        try {
            Method deleteM = ReflectHelper.findMethodExactIfExists(File.class, "delete");
            if (deleteM != null) {
                HMethod.hookMethod(deleteM, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!(param.thisObject instanceof File)) return;
                        ChatScreenConfig.State cfg = ChatScreenConfig.load();
                        if (!cfg.enabled || !cfg.keepDownloadedStickers) return;
                        String path = ((File) param.thisObject).getPath();
                        String tName = Thread.currentThread().getName();
                        if (shouldProtectStickerFileDelete(path, tName)) {
                            param.setResult(Boolean.FALSE);
                        }
                    }
                });
            }
        } catch (Throwable ignored) {}
    }

    public static float[] computeScaledStickerSize(
            StickerScaleState state, Object msgObj, float currentW, float currentH, float scale) {
        if (state == null || currentW <= 0f || currentH <= 0f || scale <= 0f) return null;
        Object prevMsg = state.lastMsgRef != null ? state.lastMsgRef.get() : null;
        boolean freshMeasure = prevMsg != msgObj
                || state.baseW <= 0f
                || state.baseH <= 0f
                || Math.abs(currentW - state.lastAppliedW) > 1.5f
                || Math.abs(currentH - state.lastAppliedH) > 1.5f;
        if (freshMeasure) {
            state.lastMsgRef = new WeakReference<>(msgObj);
            state.baseW = currentW;
            state.baseH = currentH;
        }
        float targetW = state.baseW * scale;
        float targetH = state.baseH * scale;
        state.lastAppliedW = targetW;
        state.lastAppliedH = targetH;
        if (Math.abs(currentW - targetW) <= 0.5f && Math.abs(currentH - targetH) <= 0.5f) {
            return null;
        }
        return new float[]{targetW, targetH};
    }

    public static boolean shouldProtectStickerFileDelete(String path, String threadName) {
        if (path == null || path.isEmpty() || threadName == null || threadName.isEmpty()) return false;
        boolean isStickerFile = endsWithIgnoreCaseAscii(path, ".tgs")
                || containsIgnoreCaseAscii(path, "/stickers/")
                || (endsWithIgnoreCaseAscii(path, ".webp") && containsIgnoreCaseAscii(path, "sticker"));
        if (!isStickerFile) return false;
        if (endsWithIgnoreCaseAscii(path, ".tmp") || containsIgnoreCaseAscii(path, "televipnext")) return false;
        return containsIgnoreCaseAscii(threadName, "globalqueue")
                || containsIgnoreCaseAscii(threadName, "stagequeue")
                || containsIgnoreCaseAscii(threadName, "cache")
                || containsIgnoreCaseAscii(threadName, "clean");
    }

    private static boolean endsWithIgnoreCaseAscii(String haystack, String suffixLower) {
        int hLen = haystack.length();
        int sLen = suffixLower.length();
        if (sLen > hLen) return false;
        return haystack.regionMatches(true, hLen - sLen, suffixLower, 0, sLen);
    }

    private static boolean containsIgnoreCaseAscii(String haystack, String needleLower) {
        int hLen = haystack.length();
        int nLen = needleLower.length();
        if (nLen == 0) return true;
        if (nLen > hLen) return false;
        char first = needleLower.charAt(0);
        int max = hLen - nLen;
        for (int i = 0; i <= max; i++) {
            char c = haystack.charAt(i);
            if (c >= 'A' && c <= 'Z') c = (char) (c + 32);
            if (c == first && haystack.regionMatches(true, i, needleLower, 0, nLen)) {
                return true;
            }
        }
        return false;
    }

    private static ImageReceiverAccess getImageReceiverAccess(Class<?> cls) {
        return IR_ACCESS_CACHE.computeIfAbsent(cls, ImageReceiverAccess::new);
    }

    private static float[] readImageReceiverBounds(Object img) {
        try {
            ImageReceiverAccess acc = getImageReceiverAccess(img.getClass());
            if (acc.getX != null && acc.getY != null && acc.getW != null && acc.getH != null) {
                return new float[]{
                        (float) acc.getX.invoke(img),
                        (float) acc.getY.invoke(img),
                        (float) acc.getW.invoke(img),
                        (float) acc.getH.invoke(img)
                };
            }
            if (acc.fx != null) {
                return new float[]{
                        acc.fx.getFloat(img), acc.fy.getFloat(img),
                        acc.fw.getFloat(img), acc.fh.getFloat(img)
                };
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void writeImageReceiverBounds(Object img, float x, float y, float w, float h) {
        try {
            ImageReceiverAccess acc = getImageReceiverAccess(img.getClass());
            if (acc.setCoords != null) {
                acc.setCoords.invoke(img, x, y, w, h);
                return;
            }
            if (acc.fx != null) {
                acc.fx.setFloat(img, x);
                acc.fy.setFloat(img, y);
                acc.fw.setFloat(img, w);
                acc.fh.setFloat(img, h);
            }
        } catch (Throwable ignored) {}
    }

    private static Object readCellMessageObject(Object cell) {
        if (cell == null) return null;
        Object msgObj = MappedReflect.getObject(cell, "ChatMessageCell", "currentMessageObject");
        if (msgObj != null) return msgObj;
        try {
            Class<?> cls = cell.getClass();
            Method m = CELL_GET_MSG_OBJ_CACHE.get(cls);
            if (m == null && CELL_GET_MSG_OBJ_SCANNED.add(cls)) {
                String mapped = Obfuscate.getMethodName("ChatMessageCell", "getMessageObject");
                for (String n : new String[]{mapped, "getMessageObject"}) {
                    if (n == null || n.isEmpty()) continue;
                    Method found = ReflectHelper.findMethodExactIfExists(cls, n);
                    if (found != null && !Modifier.isStatic(found.getModifiers())) {
                        CELL_GET_MSG_OBJ_CACHE.put(cls, found);
                        m = found;
                        break;
                    }
                }
            }
            if (m != null) {
                return m.invoke(cell);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Method[] getStickerMethods(Class<?> msgCls) {
        return MSG_STICKER_METHODS_CACHE.computeIfAbsent(msgCls, cls -> {
            String[] names = {"isSticker", "isAnimatedSticker", "isAnimatedEmoji", "isDice"};
            Method[] methods = new Method[names.length];
            for (int i = 0; i < names.length; i++) {
                String n = names[i];
                String mapped = Obfuscate.getMethodName("MessageObject", n);
                Method m = ReflectHelper.findMethodExactIfExists(cls, mapped);
                if (m == null && !n.equals(mapped)) {
                    m = ReflectHelper.findMethodExactIfExists(cls, n);
                }
                if (m != null && m.getReturnType() == boolean.class) {
                    methods[i] = m;
                }
            }
            return methods;
        });
    }

    private static boolean isStickerOrAnimatedEmojiCell(Object cell) {
        Object msgObj = readCellMessageObject(cell);
        if (msgObj == null) return false;
        try {
            Method[] methods = getStickerMethods(msgObj.getClass());
            for (int i = 0; i < 3; i++) {
                Method m = methods[i];
                if (m != null && Boolean.TRUE.equals(m.invoke(msgObj))) {
                    return true;
                }
            }
            return isDocumentStickerFallback(msgObj);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPureStickerMessage(Object msgObj) {
        if (msgObj == null) return false;
        try {
            Method[] methods = getStickerMethods(msgObj.getClass());
            if ((methods[2] != null && Boolean.TRUE.equals(methods[2].invoke(msgObj)))
                    || (methods[3] != null && Boolean.TRUE.equals(methods[3].invoke(msgObj)))) {
                return false;
            }
            for (int i = 0; i < 2; i++) {
                Method m = methods[i];
                if (m != null && Boolean.TRUE.equals(m.invoke(msgObj))) {
                    return true;
                }
            }
            return isDocumentStickerFallback(msgObj);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isDocumentStickerFallback(Object msgObj) {
        Object owner = MappedReflect.getObject(msgObj, "MessageObject", "messageOwner");
        if (owner == null) return false;
        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media == null) return false;
        Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
        if (doc == null) return false;
        String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
        if ("image/webp".equals(mime) || "application/x-tgsticker".equals(mime) || "video/webm".equals(mime)) {
            Object attrs = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
            if (attrs instanceof List<?>) {
                for (Object a : (List<?>) attrs) {
                    if (ClassLoad.isTlInstance(a, ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_STICKER, "TL_documentAttributeSticker")) {
                        return true;
                    }
                }
            }
            return "image/webp".equals(mime) || "application/x-tgsticker".equals(mime);
        }
        return false;
    }
}
