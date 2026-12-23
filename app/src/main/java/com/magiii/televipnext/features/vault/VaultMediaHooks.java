package com.magiii.televipnext.features.vault;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.io.File;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hooks {@code FileLoader#getPathToMessage} overloads as a read fallback so backed-up media
 * inside TeleVip's Vault remains viewable and playable in Telegram chats after cache clears
 * or backup restores.
 */
public final class VaultMediaHooks {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);
    private static final int FILE_CACHE_MAX = 256;
    private static final long FILE_CACHE_TTL_NS = 15_000_000_000L;

    private static final class FileCheckEntry {
        final boolean exists;
        final long expiresAtNs;

        FileCheckEntry(boolean exists, long expiresAtNs) {
            this.exists = exists;
            this.expiresAtNs = expiresAtNs;
        }
    }

    private static final java.util.Map<String, FileCheckEntry> VAULT_FILE_EXISTS_CACHE =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, FileCheckEntry>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, FileCheckEntry> eldest) {
                    return size() > FILE_CACHE_MAX;
                }
            });

    static void invalidatePathCache(String path) {
        if (path != null && !path.isEmpty()) {
            VAULT_FILE_EXISTS_CACHE.remove(path);
        }
    }

    private static boolean vaultFileExistsCached(String path) {
        long nowNs = System.nanoTime();
        FileCheckEntry entry = VAULT_FILE_EXISTS_CACHE.get(path);
        if (entry != null && (nowNs - entry.expiresAtNs) < 0L) {
            return entry.exists;
        }
        File f = new File(path);
        boolean exists = f.isFile() && f.length() > 0L;
        VAULT_FILE_EXISTS_CACHE.put(path, new FileCheckEntry(exists, nowNs + FILE_CACHE_TTL_NS));
        return exists;
    }

    private VaultMediaHooks() {}

    public static void init() {
        if (INSTALLED.get()) return;
        try {
            Class<?> fileLoaderCls = ClassLoad.getClass(ClassNames.FILE_LOADER);
            Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE);
            if (fileLoaderCls == null || msgCls == null) return;

            if (!INSTALLED.compareAndSet(false, true)) return;

            Set<Method> targets = FileLoader.findPathToMessageOverloads(fileLoaderCls, msgCls);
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
                        if (msgId == 0) return;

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

                        if (vaultFileExistsCached(cachedPath)) {
                            param.setResult(new File(cachedPath));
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
