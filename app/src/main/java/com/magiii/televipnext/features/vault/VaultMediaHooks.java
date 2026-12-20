package com.magiii.televipnext.features.vault;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hooks {@code FileLoader#getPathToMessage} overloads as a read fallback so backed-up media
 * inside TeleVip's Vault remains viewable and playable in Telegram chats after cache clears
 * or backup restores.
 */
public final class VaultMediaHooks {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private VaultMediaHooks() {}

    public static void init() {
        if (INSTALLED.get()) return;
        try {
            Class<?> fileLoaderCls = ClassLoad.getClass(ClassNames.FILE_LOADER);
            Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE);
            if (fileLoaderCls == null || msgCls == null) return;

            if (!INSTALLED.compareAndSet(false, true)) return;

            Set<Method> targets = new LinkedHashSet<>();
            for (Method m : fileLoaderCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != File.class) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 1 && pt.length <= 3 && pt[0] == msgCls) {
                    boolean allTailBool = true;
                    for (int i = 1; i < pt.length; i++) {
                        if (pt[i] != boolean.class) {
                            allTailBool = false;
                            break;
                        }
                    }
                    if (allTailBool) {
                        targets.add(m);
                    }
                }
            }
            if (targets.isEmpty()) {
                INSTALLED.set(false);
                return;
            }

            BaseMethodHook fallbackHook = new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    try {
                        if (!VaultDatabase.hasAnyCachedMedia()) return;
                        if (VaultMediaStore.isResolvingMediaPath()) return;
                        if (param.args == null || param.args.length == 0 || param.args[0] == null) return;

                        Object rawMsg = param.args[0];
                        int msgId = MappedReflect.getInt(rawMsg, "TLRPC$Message", "id", 0);
                        if (msgId <= 0) return;

                        int account = MessagesStorage.resolveAccountFromController(param.thisObject);
                        if (account < 0) account = UserConfig.getSelectedAccount();

                        Object peerId = MappedReflect.getObject(rawMsg, "TLRPC$Message", "peer_id");
                        long dialogId = MappedReflect.getLong(rawMsg, "TLRPC$Message", "dialog_id", 0L);
                        if (dialogId == 0L && peerId != null) {
                            dialogId = TLRPC.Peer.toDialogId(peerId);
                        }
                        boolean isChannel = peerId != null
                                && MappedReflect.getLong(peerId, "TLRPC$Peer", "channel_id", 0L) != 0L;

                        String cachedPath = VaultDatabase.getCachedMediaPath(account, dialogId, msgId, isChannel);
                        if (cachedPath.isEmpty()) return;

                        Object result = param.getResult();
                        if (result instanceof File) {
                            File existing = (File) result;
                            if (existing.isFile() && existing.length() > 0L) return;
                        }

                        File vaultFile = new File(cachedPath);
                        if (vaultFile.isFile() && vaultFile.length() > 0L) {
                            param.setResult(vaultFile);
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            };

            for (Method target : targets) {
                HMethod.hookMethod(target, fallbackHook);
            }
        } catch (Throwable t) {
            INSTALLED.set(false);
            Logger.e(t);
        }
    }
}
