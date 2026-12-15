package com.magiii.televipnext.features.chats.automation;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runtime observer that records profile name, username, and online-status changes
 * for contacts selected in {@link SpecialContactsStore}.
 */
public final class SpecialContactsHooks {

    private static final AtomicBoolean initialized = new AtomicBoolean(false);

    private SpecialContactsHooks() {}

    public static void init() {
        if (!initialized.compareAndSet(false, true)) return;
        try {
            Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
            Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            if (mcCls == null || userCls == null) return;

            String putUserName = Obfuscate.getMethodName("MessagesController", "putUser");
            Method putUserM = ReflectHelper.findMethodExactIfExists(mcCls, putUserName, userCls, boolean.class);
            if (putUserM == null && !"putUser".equals(putUserName)) {
                putUserM = ReflectHelper.findMethodExactIfExists(mcCls, "putUser", userCls, boolean.class);
            }
            if (putUserM == null) return;

            HMethod.hookMethod(putUserM, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
                    if (SpecialContactsStore.getTrackedCount() == 0) return;
                    Object user = param.args[0];
                    long uid = MappedReflect.getLong(user, "TLRPC$User", "id", 0L);
                    if (uid <= 0L || !SpecialContactsStore.isTracked(uid)) return;
                    int acc = MessagesStorage.resolveAccountFromController(param.thisObject);
                    if (acc < 0) acc = UserConfig.getSelectedAccount();
                    if (PrivacyContext.isHiddenDialog(acc, uid)) {
                        return;
                    }
                    String first = MappedReflect.getString(user, "TLRPC$User", "first_name");
                    if (first == null) first = "";
                    String last = MappedReflect.getString(user, "TLRPC$User", "last_name");
                    if (last == null) last = "";
                    String name = (first + (last.isEmpty() ? "" : (" " + last))).trim();
                    String username = MappedReflect.getString(user, "TLRPC$User", "username");
                    if (username == null) username = "";
                    Object statusObj = MappedReflect.getObject(user, "TLRPC$User", "status");
                    String statusLabel = resolveUserStatusLabel(statusObj);
                    SpecialContactsStore.recordSnapshotIfChanged(
                            uid, name, username, statusLabel, System.currentTimeMillis());
                }
            });
        } catch (Throwable t) {
            initialized.set(false);
            Logger.e(t);
        }
    }

    private static String resolveUserStatusLabel(Object statusObj) {
        if (statusObj == null) return "";
        if (ClassLoad.isTlInstance(statusObj, ClassNames.TL_USER_STATUS_ONLINE, "TL_userStatusOnline")) {
            return "Online";
        }
        if (ClassLoad.isTlInstance(statusObj, ClassNames.TL_USER_STATUS_OFFLINE, "TL_userStatusOffline")) {
            return "Offline";
        }
        if (ClientManager.isTgnetObfuscated()) {
            return "";
        }
        String simple = statusObj.getClass().getSimpleName();
        if (simple.contains("Recently")) return "Recently";
        if (simple.contains("LastWeek")) return "LastWeek";
        if (simple.contains("LastMonth")) return "LastMonth";
        if (simple.contains("Empty")) return "Empty";
        return "";
    }
}
