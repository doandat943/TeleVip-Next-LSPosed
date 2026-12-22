package com.magiii.televipnext.features.chats.automation;

import android.app.Activity;
import android.os.Looper;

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
 * intercepts {@code NotificationsController#muteDialog}, {@code muteUntil}, and
 * {@code setDialogNotificationsSettings} toggles for groups/channels to ask for
 * confirmation before changing mute state.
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
            initialized = false;
            Logger.e(t);
        }
    }

    public static boolean isLockMuteEnabled() {
        return ConfigManager.lockMuteToggle != null && ConfigManager.lockMuteToggle.isEnable();
    }

    private static boolean hasMuteParams(Class<?>[] pt, int expectedLongs, Class<?> flagType) {
        if (pt == null || pt.length != expectedLongs + 1) return false;
        int longs = 0;
        int flags = 0;
        for (Class<?> p : pt) {
            if (p == long.class) longs++;
            else if (p == flagType) flags++;
            else return false;
        }
        return longs == expectedLongs && flags == 1;
    }

    static int findDialogIdArgIndex(Class<?>[] pt) {
        if (pt == null) return -1;
        for (int i = 0; i < pt.length; i++) {
            if (pt[i] == long.class) return i;
        }
        return -1;
    }

    static boolean matchesMuteGuardMethod(
            String name,
            Class<?>[] pt,
            String muteDialogMapped,
            String muteUntilMapped,
            String setDlgNotifMapped) {
        if (name == null || pt == null) return false;
        boolean isMuteDialogSig = hasMuteParams(pt, 2, boolean.class)
                || hasMuteParams(pt, 1, boolean.class);
        boolean isMuteIntSig = hasMuteParams(pt, 2, int.class)
                || hasMuteParams(pt, 1, int.class);
        if (isMuteDialogSig && ("muteDialog".equals(name)
                || (muteDialogMapped != null && muteDialogMapped.equals(name)))) {
            return true;
        }
        return isMuteIntSig && ("muteUntil".equals(name)
                || (muteUntilMapped != null && muteUntilMapped.equals(name))
                || "setDialogNotificationsSettings".equals(name)
                || (setDlgNotifMapped != null && setDlgNotifMapped.equals(name)));
    }

    private static void hookMuteLock() {
        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) {
            initialized = false;
            return;
        }
        String muteDialogMapped = Obfuscate.getMethodName("NotificationsController", "muteDialog");
        String muteUntilMapped = Obfuscate.getMethodName("NotificationsController", "muteUntil");
        String setDlgNotifMapped = Obfuscate.getMethodName(
                "NotificationsController", "setDialogNotificationsSettings");
        for (Method m : ncCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.isSynthetic() || m.isBridge() || m.getReturnType() != void.class) {
                continue;
            }
            Class<?>[] pt = m.getParameterTypes();
            if (!matchesMuteGuardMethod(
                    m.getName(), pt, muteDialogMapped, muteUntilMapped, setDlgNotifMapped)) {
                continue;
            }
            final int dialogIdArgIdx = findDialogIdArgIndex(pt);
            if (dialogIdArgIdx < 0) continue;

            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isLockMuteEnabled()) return;
                    if (Looper.myLooper() != Looper.getMainLooper()) return;
                    if (Boolean.TRUE.equals(BYPASS_MUTE_LOCK.get())) return;
                    if (param.args == null || param.args.length <= dialogIdArgIdx
                            || !(param.args[dialogIdArgIdx] instanceof Long)) return;
                    long dialogId = (Long) param.args[dialogIdArgIdx];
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
                            ? Translator.get(Keys.LockMuteConfirmMsg, title)
                            : Translator.get(Keys.LockMuteConfirmGeneric);

                    act.runOnUiThread(() -> {
                        try {
                            new UiDialog.Builder(act)
                                    .setTitle(Translator.get(Keys.LockMuteToggle))
                                    .setMessage(msg)
                                    .setPositiveButton(Translator.get(Keys.CommonConfirm), () -> {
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
