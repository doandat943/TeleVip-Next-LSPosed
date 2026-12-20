package com.magiii.televipnext.features.ui.chatappearance;

import android.graphics.Canvas;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime hooks for Chat Screen &amp; Declutter:
 * greeting stickers, channel share/bar buttons, Send-As button,
 * reactions visibility &amp; effects, double-tap reaction disable,
 * and sticker timestamp/scale/cache protection.
 */
public final class ChatScreenHooks {

    private static final int TAG_STICKER_SCALE_STATE = 0x54565353;

    private static volatile boolean listenerRegistered = false;
    private static volatile boolean shareButtonHooked = false;
    private static volatile boolean reactionsHideHooked = false;
    private static volatile boolean doubleTapHooked = false;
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
                if (cfg.disableDoubleTapReaction && !doubleTapHooked) {
                    doubleTapHooked = true;
                    hookDoubleTapReactionGuard();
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

    private static void hookDoubleTapReactionGuard() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createViewM = ReflectHelper.findMethodInHierarchy(
                chatCls, createViewName, android.content.Context.class);
        if (createViewM == null && !"createView".equals(createViewName)) {
            createViewM = ReflectHelper.findMethodInHierarchy(
                    chatCls, "createView", android.content.Context.class);
        }
        if (createViewM == null) return;

        HMethod.hookMethod(createViewM, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.thisObject == null) return;
                attachConcreteDoubleTapGuard(param.thisObject);
            }
        });
    }

    private static void attachConcreteDoubleTapGuard(Object chatActivity) {
        try {
            Object lvObj = MappedReflect.getObject(chatActivity, "ChatActivity", "chatListView");
            if (lvObj == null) return;
            for (Class<?> c = lvObj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    Object candidate = f.get(lvObj);
                    if (candidate == null || candidate instanceof View) continue;
                    hookConcreteDoubleTapListenerClass(candidate.getClass());
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void hookConcreteDoubleTapListenerClass(Class<?> listenerCls) {
        if (listenerCls == null || listenerCls.isInterface() || Modifier.isAbstract(listenerCls.getModifiers())) {
            return;
        }
        Method hasDoubleTap = null;
        Method onDoubleTap = null;
        boolean hasFourArgClickSignature = false;
        for (Method m : listenerCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || Modifier.isAbstract(m.getModifiers())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (m.getReturnType() == boolean.class && pt.length == 2
                    && pt[0] == View.class && pt[1] == int.class) {
                hasDoubleTap = m;
            } else if (m.getReturnType() == void.class && pt.length == 4
                    && pt[0] == View.class && pt[1] == int.class
                    && pt[2] == float.class && pt[3] == float.class) {
                hasFourArgClickSignature = true;
                if ("onDoubleTap".equals(m.getName())) {
                    onDoubleTap = m;
                }
            }
        }
        if (hasDoubleTap == null || !hasFourArgClickSignature) return;
        if (!HOOKED_DOUBLE_TAP_CLASSES.add(listenerCls)) return;

        HMethod.hookMethod(hasDoubleTap, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                ChatScreenConfig.State cfg = ChatScreenConfig.load();
                if (cfg.enabled && cfg.disableDoubleTapReaction) {
                    param.setResult(Boolean.FALSE);
                }
            }
        });
        if (onDoubleTap != null) {
            HMethod.hookMethod(onDoubleTap, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    ChatScreenConfig.State cfg = ChatScreenConfig.load();
                    if (cfg.enabled && cfg.disableDoubleTapReaction) {
                        param.setResult(null);
                    }
                }
            });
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
        if (drawTimeM == null && !"drawTime".equals(drawTimeName)) {
            drawTimeM = ReflectHelper.findMethodExactIfExists(
                    cellCls, "drawTime", Canvas.class, float.class, boolean.class);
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
        String lowerPath = path.toLowerCase(Locale.US);
        if (lowerPath.endsWith(".tmp") || lowerPath.contains("televipnext")) return false;
        boolean isStickerFile = lowerPath.endsWith(".tgs")
                || lowerPath.contains("/stickers/")
                || (lowerPath.endsWith(".webp") && lowerPath.contains("sticker"));
        if (!isStickerFile) return false;
        String lowerThread = threadName.toLowerCase(Locale.US);
        return lowerThread.contains("globalqueue")
                || lowerThread.contains("stagequeue")
                || lowerThread.contains("cache")
                || lowerThread.contains("clean");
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
