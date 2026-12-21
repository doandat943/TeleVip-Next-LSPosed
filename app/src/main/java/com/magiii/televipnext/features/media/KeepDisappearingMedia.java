package com.magiii.televipnext.features.media;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.ghost.GhostRpcClassifier;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class KeepDisappearingMedia {

    public static volatile boolean isEnable = false;
    private static volatile boolean cleanupHooksInstalled = false;
    private static final Object INIT_LOCK = new Object();
    private static final Object CLEANUP_LOCK = new Object();

    public static void init() {
        try {
            boolean justInitialized = false;
            if (!isEnable) {
                synchronized (INIT_LOCK) {
                    if (!isEnable) {
                        Class<?> chatActivityClass = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY);
                        Class<?> secretViewerClass = ClassLoad.getClass(ClassNames.SECRET_MEDIA_VIEWER);
                        boolean hookedAny = false;
                        if (chatActivityClass != null) {
                            String readMethod = Obfuscate.getMethodName("ChatActivity", "sendSecretMessageRead");
                            if (readMethod != null && !readMethod.isEmpty()) {
                                XposedCompat.hookAllMethods(chatActivityClass, readMethod, new BaseMethodHook() {
                                    @Override
                                    protected void beforeMethod(MethodHookParam param) {
                                        if (isEnabled()
                                                && param.args.length == 2 && param.args[1] instanceof Boolean) {
                                            param.setResult(null);
                                        }
                                    }
                                });
                                hookedAny = true;
                            }
                            String deleteMethod = Obfuscate.getMethodName("ChatActivity", "sendSecretMediaDelete");
                            if (deleteMethod != null
                                    && (hasMethodWithArgCount(chatActivityClass, deleteMethod, 1)
                                            || hasMethodWithArgCount(chatActivityClass, deleteMethod, 2))) {
                                XposedCompat.hookAllMethods(chatActivityClass, deleteMethod, new BaseMethodHook() {
                                    @Override
                                    protected void beforeMethod(MethodHookParam param) {
                                        boolean matchArgs = param.args.length == 1
                                                || (param.args.length == 2 && chatActivityClass.isInstance(param.args[0]));
                                        if (isEnabled()
                                                && matchArgs) {
                                            param.setResult(null);
                                        }
                                    }
                                });
                                hookedAny = true;
                            }
                        }

                        if (secretViewerClass != null) {
                            String closeMethod = Obfuscate.getMethodName("SecretMediaViewer", "closePhoto");
                            if (closeMethod != null && !closeMethod.isEmpty()) {
                                XposedCompat.hookAllMethods(secretViewerClass, closeMethod, new BaseMethodHook() {
                                    @Override
                                    protected void beforeMethod(MethodHookParam param) {
                                        if (isEnabled()
                                                && param.args.length == 2
                                                && param.args[0] instanceof Boolean && param.args[1] instanceof Boolean) {
                                            Object thisObject = param.thisObject;
                                            String onCloseField = Obfuscate.getFieldName("SecretMediaViewer", "onClose");
                                            if (onCloseField != null && !onCloseField.isEmpty()) {
                                                try {
                                                    Field f = ReflectHelper.findFieldIfExists(thisObject.getClass(), onCloseField);
                                                    if (f != null) {
                                                        f.set(thisObject, null);
                                                    }
                                                } catch (Throwable ignored) {}
                                            }
                                        }
                                    }
                                });
                                hookedAny = true;
                            }
                        }

                        if (hookMessagesControllerContentRead()) {
                            hookedAny = true;
                        }

                        if (!hookedAny) {
                            return;
                        }
                        isEnable = true;
                        justInitialized = true;
                    }
                }
            }
            if (justInitialized) {
                // Cross-class init runs outside INIT_LOCK to prevent AB-BA deadlocks.
                SecretMediaViewerHooks.openMedia();
                ensureSecretCleanupHooksInstalled();
                SecretMediaSave.init();
                SecretMediaMarkViewed.init();
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void ensureSecretCleanupHooksInstalled() {
        if (cleanupHooksInstalled) return;
        synchronized (CLEANUP_LOCK) {
            if (cleanupHooksInstalled) return;
            if (hookMessagesStorageSecretCleanup()) {
                cleanupHooksInstalled = true;
            }
        }
    }

    public static boolean isEnabled() {
        return ConfigManager.keepDisappearingMedia != null && ConfigManager.keepDisappearingMedia.isEnable();
    }

    static boolean shouldBlockContentRead(
            boolean enabled,
            boolean isOutMessage,
            boolean hasSecretTtl,
            boolean trackedSecret,
            boolean alreadyMarkedViewed) {
        return enabled && !isOutMessage && !alreadyMarkedViewed && (hasSecretTtl || trackedSecret);
    }

    private static boolean hookMessagesControllerContentRead() {
        Class<?> mcClass = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER);
        Class<?> msgObjClass = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
        if (mcClass == null || msgObjClass == null) return false;

        String methodName = Obfuscate.getMethodName("MessagesController", "markMessageContentAsRead");
        Method target = methodName != null && !methodName.isEmpty()
                ? ReflectHelper.findMethodExactIfExists(mcClass, methodName, msgObjClass)
                : null;
        if (target == null && !"markMessageContentAsRead".equals(methodName)) {
            target = ReflectHelper.findMethodExactIfExists(mcClass, "markMessageContentAsRead", msgObjClass);
        }
        if (target == null || Modifier.isStatic(target.getModifiers()) || target.getReturnType() != void.class) {
            return false;
        }

        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isEnabled()
                        || GhostRpcClassifier.isContentReadAllowedOnCurrentThread()
                        || param.args == null || param.args.length != 1 || param.args[0] == null) {
                    return;
                }
                MessageObject messageObject = new MessageObject(param.args[0]);
                TLRPC.Message message = messageObject.getMessageOwner();
                if (message == null || message.get_Message() == null) return;

                Object rawMsg = message.get_Message();
                boolean out = SecretMediaSave.isOutMessage(rawMsg);
                int account = param.thisObject != null
                        ? MappedReflect.getInt(param.thisObject, "BaseController", "currentAccount",
                                UserConfig.getSelectedAccount())
                        : UserConfig.getSelectedAccount();
                int msgId = message.getId();
                long dialogId = messageObject.getDialogId();
                boolean hasTtl = SecretMediaSave.hasSecretTtl(rawMsg);
                boolean tracked = SecretMediaMarkViewed.isTrackedSecretMedia(account, dialogId, msgId);
                boolean alreadyMarked = SecretMediaMarkViewed.isMarkedViewed(account, dialogId, msgId);
                if (shouldBlockContentRead(isEnabled(), out, hasTtl, tracked, alreadyMarked)) {
                    SecretMediaSave.captureSecretMedia(account, dialogId, rawMsg);
                    param.setResult(null);
                }
            }
        });
        return true;
    }

    private static boolean hasMethodWithArgCount(Class<?> cls, String name, int argCount) {
        if (cls == null || name == null || name.isEmpty()) return false;
        for (Method m : cls.getDeclaredMethods()) {
            if (name.equals(m.getName()) && m.getParameterCount() == argCount) {
                return true;
            }
        }
        return false;
    }

    private static boolean hookMessagesStorageSecretCleanup() {
        boolean installedAny = false;
        try {
            Class<?> msClass = ClassLoad.getClass(ClassNames.MESSAGES_STORAGE);
            if (msClass != null) {
                String createTaskMethod = Obfuscate.getMethodName("MessagesStorage", "createTaskForSecretMedia");
                if (createTaskMethod != null && hasMethodWithArgCount(msClass, createTaskMethod, 2)) {
                    XposedCompat.hookAllMethods(msClass, createTaskMethod, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (isEnabled()
                                    || SecretMediaMarkViewed.filterProtectedSparseArray(param.thisObject, param.args)) {
                                param.setResult(null);
                            }
                        }
                    });
                    installedAny = true;
                }

                String emptyTarget = resolveEmptyMessagesMediaMethod(
                        msClass, Obfuscate.getMethodName("MessagesStorage", "emptyMessagesMediaLambda"));
                if (emptyTarget != null) {
                    XposedCompat.hookAllMethods(msClass, emptyTarget, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (isEnabled()
                                    || SecretMediaMarkViewed.filterProtectedMids(param.thisObject, param.args)) {
                                param.setResult(null);
                            }
                        }
                    });
                    return true;
                }
            }

            String runnableName = Obfuscate.getClassName(ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE);
            if (runnableName != null && !ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE.equals(runnableName)) {
                Class<?> runnableCls = ClassLoad.getClass(ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE);
                if (runnableCls != null) {
                    final String disc = Obfuscate.getTlDiscriminator(ClassNames.EMPTY_MESSAGES_MEDIA_RUNNABLE);
                    XposedCompat.hookAllMethods(runnableCls, "run", new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (!matchesDiscriminator(param.thisObject, disc)) return;
                            if (isEnabled()
                                    || SecretMediaMarkViewed.filterProtectedMids(param.thisObject, param.args)) {
                                param.setResult(null);
                            }
                        }
                    });
                    installedAny = true;
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
        return installedAny;
    }

    static String resolveEmptyMessagesMediaMethod(Class<?> msClass, String mappedLambda) {
        if (msClass == null) return null;
        if (mappedLambda != null && !mappedLambda.isEmpty()
                && !"emptyMessagesMediaLambda".equals(mappedLambda)
                && hasNonStaticMethodNamed(msClass, mappedLambda)) {
            return mappedLambda;
        }
        if (hasNonStaticMethodNamed(msClass, "emptyMessagesMedia")) {
            return "emptyMessagesMedia";
        }
        return null;
    }

    private static boolean hasNonStaticMethodNamed(Class<?> cls, String name) {
        if (cls == null || name == null || name.isEmpty()) return false;
        for (Method m : cls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesDiscriminator(Object obj, String disc) {
        if (disc == null || disc.isEmpty()) return true;
        if (obj == null) return false;
        return ClassLoad.matchesTlDiscriminator(obj, obj.getClass(), disc);
    }
}
