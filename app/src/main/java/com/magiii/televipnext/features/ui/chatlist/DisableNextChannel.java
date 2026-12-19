package com.magiii.televipnext.features.ui.chatlist;

import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Prevents pulling up at the bottom of a channel to jump to the next unread or recommended channel.
 *
 * <p>Hooks ChatActivity's GridLayoutManagerFixed subclass ({@code scrollVerticallyBy}) to reset
 * {@code pullingDownOffset} to 0 and restore standard {@link View#OVER_SCROLL_ALWAYS} before
 * RecyclerView completes the scroll step (preserving forum topic pull-up via {@code isTopic}),
 * plus a secondary guard on {@code ChatActivity#animateToNextChat()} when available.
 */
public class DisableNextChannel {

    public static volatile boolean isEnable = false;
    private static final Object INIT_LOCK = new Object();

    private static volatile Method cachedVisAnimSetMethod;
    private static final AtomicBoolean scrollHookInstalled = new AtomicBoolean(false);

    public static void init() {
        if (isEnable) return;
        synchronized (INIT_LOCK) {
            if (isEnable) return;
            try {

            Class<?> chatActClass = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY);
            if (chatActClass == null) {
                Logger.w("DisableNextChannel: ChatActivity class not found");
                return;
            }

            final Field pullingDownOffsetField = resolveInstanceField(chatActClass, "pullingDownOffset", float.class);
            final Field chatListViewField = resolveInstanceField(chatActClass, "chatListView", null);
            final Field isTopicField = resolveInstanceField(chatActClass, "isTopic", boolean.class);
            final Field visAnimField = resolveInstanceField(
                    chatActClass, "animatorPullingDownContainerVisibility", null);
            final String visAnimSetMethodName =
                    Obfuscate.getMethodName("ChatPullingDownVisAnimator", "setValue");

            boolean hookedPrimary = false;
            Class<?> lmClass = ClassLoad.getClass(ClassNames.CHAT_LAYOUT_MANAGER,
                    chatActClass.getClassLoader(), false);
            if (lmClass != null && pullingDownOffsetField != null) {
                hookedPrimary = installScrollHook(
                        lmClass, chatActClass, pullingDownOffsetField, chatListViewField,
                        isTopicField, visAnimField, visAnimSetMethodName);
            }

            // Secondary belt-and-suspenders guard on ChatActivity#animateToNextChat()V (or R8-staticized (ChatActivity)V)
            boolean hookedSecondary = false;
            String animateName = Obfuscate.getMethodName("ChatActivity", "animateToNextChat");
            Method animateMethod = findZeroArgVoidMethod(chatActClass, animateName);
            if (animateMethod == null && animateName != null && !animateName.isEmpty()) {
                Method staticAnim = ReflectHelper.findMethodExactIfExists(chatActClass, animateName, chatActClass);
                if (staticAnim != null && Modifier.isStatic(staticAnim.getModifiers())
                        && staticAnim.getReturnType() == void.class) {
                    animateMethod = staticAnim;
                }
            }
            if (animateMethod != null) {
                HMethod.hookMethod(animateMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        boolean channelOff = ConfigManager.disableNextChannel != null
                                && ConfigManager.disableNextChannel.isEnable();
                        boolean topicOff = isTopicPullDisabled();
                        if (!channelOff && !topicOff) {
                            return;
                        }
                        Object chatActivity = param.thisObject != null
                                ? param.thisObject
                                : (param.args != null && param.args.length > 0 ? param.args[0] : null);
                        if (chatActivity == null) return;
                        try {
                            boolean isTopic = isTopicField != null && isTopicField.getBoolean(chatActivity);
                            if (shouldBlockPullUp(channelOff, isTopic)) {
                                param.setResult(null);
                            }
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                });
                hookedSecondary = true;
            }

            if (hookedPrimary || hookedSecondary) {
                isEnable = true;
            } else {
                Logger.w("DisableNextChannel: failed to resolve scrollVerticallyBy or animateToNextChat");
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
        }
    }

    private static boolean installScrollHook(
            Class<?> lmClass,
            Class<?> chatActClass,
            Field pullingDownOffsetField,
            Field chatListViewField,
            Field isTopicField,
            Field visAnimField,
            String visAnimSetMethodName) {
        if (lmClass == null || pullingDownOffsetField == null) return false;
        String scrollName = Obfuscate.getMethodName(
                "ChatActivity$ChatLayoutManager", "scrollVerticallyBy");
        String outerFieldName = Obfuscate.getFieldName(
                "ChatActivity$ChatLayoutManager", "this$0");
        Method scrollMethod = findScrollVerticallyByMethod(lmClass, scrollName);
        if (scrollMethod == null && !"scrollVerticallyBy".equals(scrollName)) {
            scrollMethod = findScrollVerticallyByMethod(lmClass, "scrollVerticallyBy");
        }
        final Field outerField = findOuterChatActivityField(lmClass, chatActClass, outerFieldName);
        if (scrollMethod == null || outerField == null) return false;
        if (!scrollHookInstalled.compareAndSet(false, true)) return true;

        HMethod.hookMethod(scrollMethod, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                boolean channelOff = ConfigManager.disableNextChannel != null
                        && ConfigManager.disableNextChannel.isEnable();
                boolean topicOff = isTopicPullDisabled();
                if (!channelOff && !topicOff) {
                    return;
                }
                Object layoutManager = param.thisObject;
                if (layoutManager == null) return;
                try {
                    Object chatActivity = outerField.get(layoutManager);
                    if (chatActivity == null) return;
                    boolean isTopic = isTopicField != null && isTopicField.getBoolean(chatActivity);
                    if (!shouldBlockPullUp(channelOff, isTopic)) return;

                    float offset = pullingDownOffsetField.getFloat(chatActivity);
                    if (!shouldResetOffset(offset)) return;

                    pullingDownOffsetField.setFloat(chatActivity, 0f);

                    if (chatListViewField != null) {
                        Object lv = chatListViewField.get(chatActivity);
                        if (lv instanceof View) {
                            ((View) lv).setOverScrollMode(View.OVER_SCROLL_ALWAYS);
                        }
                    }

                    if (visAnimField != null && visAnimSetMethodName != null) {
                        Object anim = visAnimField.get(chatActivity);
                        if (anim != null) {
                            Method setM = cachedVisAnimSetMethod;
                            if (setM == null || !setM.getDeclaringClass().isInstance(anim)) {
                                setM = findBoolAnimatorSetValueMethod(anim.getClass(), visAnimSetMethodName);
                                if (setM != null) {
                                    cachedVisAnimSetMethod = setM;
                                }
                            }
                            if (setM != null) {
                                setM.invoke(anim, Boolean.FALSE, Boolean.FALSE);
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
        return true;
    }

    static boolean isTopicPullDisabled() {
        return ConfigManager.disableNextTopic != null
                && ConfigManager.disableNextTopic.isEnable();
    }

    static boolean shouldBlockPullUp(boolean enabled, boolean isTopic) {
        if (isTopic) {
            return isTopicPullDisabled();
        }
        return enabled;
    }

    static boolean shouldResetOffset(float pullingDownOffset) {
        return pullingDownOffset != 0f;
    }

    static Method findScrollVerticallyByMethod(Class<?> lmClass, String methodName) {
        if (lmClass == null || methodName == null || methodName.isEmpty()) return null;
        for (Class<?> cur = lmClass; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Method m : cur.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || !methodName.equals(m.getName())) continue;
                if (m.getReturnType() != int.class) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 3 && params[0] == int.class
                        && !params[1].isPrimitive() && !params[2].isPrimitive()) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    static Field findOuterChatActivityField(Class<?> lmClass, Class<?> chatActClass, String mappedFieldName) {
        if (lmClass == null || chatActClass == null) return null;
        if (mappedFieldName != null && !mappedFieldName.isEmpty()) {
            Field f = ReflectHelper.findFieldIfExists(lmClass, mappedFieldName);
            if (f != null && !Modifier.isStatic(f.getModifiers()) && chatActClass.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                return f;
            }
        }
        for (Class<?> cur = lmClass; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && chatActClass.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    static Method findBoolAnimatorSetValueMethod(Class<?> animClass, String methodName) {
        if (animClass == null || methodName == null || methodName.isEmpty()) return null;
        for (Class<?> cur = animClass; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                Method m = cur.getDeclaredMethod(methodName, boolean.class, boolean.class);
                if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    static Method findZeroArgVoidMethod(Class<?> cls, String methodName) {
        if (cls == null || methodName == null || methodName.isEmpty()) return null;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            try {
                Method m = cur.getDeclaredMethod(methodName);
                if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Field resolveInstanceField(Class<?> cls, String rawName, Class<?> expectedType) {
        Field f = MappedReflect.resolveField(cls, "ChatActivity", rawName);
        if (f == null || Modifier.isStatic(f.getModifiers())) return null;
        if (expectedType != null && f.getType() != expectedType) return null;
        return f;
    }
}
