package com.magiii.televipnext.features.chats.automation;

import android.app.Activity;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;

/**
 * Chat mute safety guard:
 * intercepts {@code NotificationsController#muteDialog} and {@code muteUntil} toggles for
 * groups/channels to ask for confirmation before changing mute state.
 */
public final class ChatMuteGuardHooks {

    private static final ThreadLocal<Boolean> BYPASS_MUTE_LOCK = new ThreadLocal<>();
    private static volatile boolean initialized = false;

    private ChatMuteGuardHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookMuteLock();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static boolean isLockMuteEnabled() {
        return ConfigManager.lockMuteToggle != null && ConfigManager.lockMuteToggle.isEnable();
    }

    private static void hookMuteLock() {
        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) return;
        String muteDialogMapped = Obfuscate.getMethodName("NotificationsController", "muteDialog");
        String muteUntilMapped = Obfuscate.getMethodName("NotificationsController", "muteUntil");
        for (Method m : ncCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            String n = m.getName();
            Class<?>[] pt = m.getParameterTypes();
            boolean isMuteMethod = "muteDialog".equals(n)
                    || "muteUntil".equals(n)
                    || (muteDialogMapped != null && muteDialogMapped.equals(n) && pt.length >= 2 && pt[0] == long.class)
                    || (muteUntilMapped != null && muteUntilMapped.equals(n) && pt.length >= 2 && pt[0] == long.class)
                    || (n.toLowerCase(Locale.ROOT).contains("mute")
                        && pt.length >= 2 && pt[0] == long.class);
            if (!isMuteMethod) continue;

            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isLockMuteEnabled()) return;
                    if (Boolean.TRUE.equals(BYPASS_MUTE_LOCK.get())) return;
                    if (param.args == null || param.args.length < 2 || !(param.args[0] instanceof Long)) return;
                    long dialogId = (Long) param.args[0];
                    // Guard groups & channels (negative dialogIds) where accidental unmute is painful
                    if (dialogId >= 0L) return;

                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;

                    param.setResult(null);
                    final Object target = param.thisObject;
                    final Object[] clonedArgs = param.args.clone();
                    final Method methodRef = m;
                    String title = LocalDialogCatalog.resolvePeerTitle(dialogId);
                    String msg = title != null && !title.isEmpty()
                            ? String.format(Locale.getDefault(), Translator.get(Keys.LockMuteConfirmMsg), title)
                            : Translator.get(Keys.LockMuteConfirmGeneric);

                    act.runOnUiThread(() -> {
                        try {
                            new UiDialog.Builder(act)
                                    .setTitle(Translator.get(Keys.LockMuteToggle))
                                    .setMessage(msg)
                                    .setPositiveButton(Translator.get(Keys.Done), () -> {
                                        BYPASS_MUTE_LOCK.set(Boolean.TRUE);
                                        try {
                                            methodRef.setAccessible(true);
                                            methodRef.invoke(target, clonedArgs);
                                        } catch (Throwable t) {
                                            Logger.e(t);
                                        } finally {
                                            BYPASS_MUTE_LOCK.remove();
                                        }
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show();
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    });
                }
            });
        }
    }
}
