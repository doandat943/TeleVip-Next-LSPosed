package com.magiii.televipnext.features.media;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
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
                        if (chatActivityClass == null && secretViewerClass == null) {
                            return;
                        }
                        if (chatActivityClass != null) {
                            String readMethod = Obfuscate.getMethodName("ChatActivity", "sendSecretMessageRead");
                            if (readMethod != null && !readMethod.isEmpty()) {
                                XposedCompat.hookAllMethods(chatActivityClass, readMethod, new BaseMethodHook() {
                                    @Override
                                    protected void beforeMethod(MethodHookParam param) {
                                        if (shouldBlockReadReceipt(isPreventMediaEnabled(), isReportViewedKeepLocalEnabled())
                                                && param.args.length == 2 && param.args[1] instanceof Boolean) {
                                            param.setResult(null);
                                        }
                                    }
                                });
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
                                        if (shouldBlockLocalDestruction(isPreventMediaEnabled(), isReportViewedKeepLocalEnabled())
                                                && matchArgs) {
                                            param.setResult(null);
                                        }
                                    }
                                });
                            }
                        }

                        if (secretViewerClass != null) {
                            String closeMethod = Obfuscate.getMethodName("SecretMediaViewer", "closePhoto");
                            if (closeMethod != null && !closeMethod.isEmpty()) {
                                XposedCompat.hookAllMethods(secretViewerClass, closeMethod, new BaseMethodHook() {
                                    @Override
                                    protected void beforeMethod(MethodHookParam param) {
                                        if (shouldBlockLocalDestruction(isPreventMediaEnabled(), isReportViewedKeepLocalEnabled())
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
                            }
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

    public static boolean isPreventMediaEnabled() {
        return ConfigManager.keepDisappearingMedia != null && ConfigManager.keepDisappearingMedia.isEnable();
    }

    public static boolean isReportViewedKeepLocalEnabled() {
        return ConfigManager.secretMediaReportViewedKeepLocal != null
                && ConfigManager.secretMediaReportViewedKeepLocal.isEnable();
    }

    /**
     * Pure-Java policy for burn-after-reading split mode (FR-092):
     * blocks the "viewed" read receipt only when KeepDisappearingMedia is ON and ReportViewedKeepLocal is OFF.
     */
    public static boolean shouldBlockReadReceipt(boolean preventMedia, boolean reportViewedKeepLocal) {
        return preventMedia && !reportViewedKeepLocal;
    }

    /**
     * Pure-Java policy: blocks local media deletion whenever either KeepDisappearingMedia or
     * ReportViewedKeepLocal is active.
     */
    public static boolean shouldBlockLocalDestruction(boolean preventMedia, boolean reportViewedKeepLocal) {
        return preventMedia || reportViewedKeepLocal;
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
                            if (shouldBlockLocalDestruction(isPreventMediaEnabled(), isReportViewedKeepLocalEnabled())
                                    || SecretMediaMarkViewed.filterProtectedSparseArray(param.args)) {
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
                            if (shouldBlockLocalDestruction(isPreventMediaEnabled(), isReportViewedKeepLocalEnabled())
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
                            if (shouldBlockLocalDestruction(isPreventMediaEnabled(), isReportViewedKeepLocalEnabled())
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
