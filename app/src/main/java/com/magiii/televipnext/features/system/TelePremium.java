package com.magiii.televipnext.features.system;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.features.ai.hooks.AiVoiceSttHooks;
import com.magiii.televipnext.features.chats.LocalFolderOrder;
import com.magiii.televipnext.features.stories.StoryPostingPremiumGuard;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.stories.EnableSavingStories;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public class TelePremium {

    private static final String EXTRA_FILE_TRANSFER_REAL_PREMIUM = "televip.fileTransfer.realPremiumEntered";

    private static final ThreadLocal<int[]> REAL_PREMIUM_SCOPE_DEPTH =
            ThreadLocal.withInitial(() -> new int[1]);

    private static volatile boolean userConfigHookInstalled = false;
    private static volatile boolean forkPremiumHookInstalled = false;
    private static volatile boolean fileTransferScopeHooksInstalled = false;

    public static void enterRealPremiumScope() {
        int[] depth = REAL_PREMIUM_SCOPE_DEPTH.get();
        if (depth != null) {
            depth[0]++;
        }
    }

    public static void exitRealPremiumScope() {
        int[] depth = REAL_PREMIUM_SCOPE_DEPTH.get();
        if (depth != null && depth[0] > 0) {
            depth[0]--;
        }
    }

    public static boolean isInRealPremiumScope() {
        int[] depth = REAL_PREMIUM_SCOPE_DEPTH.get();
        return depth != null && depth[0] > 0;
    }

    /**
     * Queries Telegram's real server-backed {@code UserConfig#isPremium()} while temporarily
     * pausing TeleVip's Local Premium override on the current thread.
     */
    public static boolean isRealServerPremium(int account) {
        enterRealPremiumScope();
        try {
            Class<?> ucCls = ClassLoad.getClass(ClassNames.USER_CONFIG, Utils.classLoader, false);
            if (ucCls == null) return false;
            Object uc = ReflectHelper.callStaticMethod(
                    ucCls, Obfuscate.getMethodName("UserConfig", "getInstance"), account);
            if (uc == null) return false;
            Object res = ReflectHelper.callMethod(
                    uc, Obfuscate.getMethodName("UserConfig", "isPremium"));
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        } finally {
            exitRealPremiumScope();
        }
    }

    public static void ensureUserConfigHookInstalled() {
        if (userConfigHookInstalled) return;
        try {
            Class<?> userConfigCls = ClassLoad.getClass(ClassNames.USER_CONFIG);
            if (userConfigCls == null) return;

            String isPremMethod = Obfuscate.getMethodName("UserConfig", "isPremium");
            if (ReflectHelper.findMethodExactIfExists(userConfigCls, isPremMethod) == null) return;

            userConfigHookInstalled = true;
            HMethod.hookMethod(userConfigCls, isPremMethod, new BaseMethodHook() {
                @Override
                public void beforeMethod(MethodHookParam param) {
                    if (isInRealPremiumScope()) {
                        return;
                    }
                    if (isLocalPremiumEnabled()
                            || (LocalFolderOrder.isEnabled() && LocalFolderOrder.isFolderReorderContextActive())
                            || EnableSavingStories.isStorySaveMenuContextActive()
                            || AiVoiceSttHooks.isTranscribeAiPremiumScopeActive()) {
                        param.setResult(true);
                    }
                }
            });
        } catch (Throwable t) {
            userConfigHookInstalled = false;
            Logger.e(t);
        }
    }

    public static boolean isLocalPremiumEnabled() {
        return ConfigManager.localPremium != null
                && ConfigManager.localPremium.isEnable();
    }

    public static void init() {
        ensureUserConfigHookInstalled();
        StoryPostingPremiumGuard.init();
        LocalPremiumServerGuard.init();
        UnlockAccountLimit.init();
        hookFileTransferRealPremiumScopes();
        if (forkPremiumHookInstalled) return;
        try {
            boolean isIMeClient = ClientManager.is(ClientManager.Client.iMe)
                    || ClientManager.is(ClientManager.Client.iMeWeb);
            Class<?> forkPremiumPrefCls = ClassLoad.getMappedClass(
                    MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE,
                    isIMeClient ? "com.iMe.storage.data.locale.prefs.impl.ForkPremiumPreference" : null);
            if (forkPremiumPrefCls == null) return;

            Method isPremMethod = UnlockAccountLimit.resolveBooleanMethod(
                    forkPremiumPrefCls,
                    MappingKeys.OWNER_IME_FORK_PREMIUM_PREFERENCE,
                    MappingKeys.METHOD_IS_PREMIUM,
                    Boolean.FALSE);
            if (isPremMethod != null) {
                forkPremiumHookInstalled = true;
                HMethod.hookMethod(isPremMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (isLocalPremiumEnabled()) {
                            param.setResult(true);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            forkPremiumHookInstalled = false;
            Logger.e(t);
        }
    }

    /**
     * Isolates Telegram's server-enforced file transfer checks from Local Premium spoofing:
     * <ul>
     *     <li>{@code FileLoader#checkUploadFileSize(int, long)}: prevents non-Premium accounts from
     *     starting 2-4 GB uploads that Telegram servers reject.</li>
     *     <li>{@code FileUploadOperation#startUploadRequest()}: keeps server-enforced upload part
     *     limits and default upload connections aligned with real account status (explicit
     *     {@code UploadSpeed} boosts still apply cleanly in {@code calcTotalPartsCount()}).</li>
     *     <li>{@code FileLoadOperation#updateDownloadByteBudget()}: keeps default download budget
     *     aligned with tgnet's native {@code DownloadRequestBudget} when Download Boost is Off,
     *     while explicit {@code DownloadSpeed} overrides still apply in its after-hook.</li>
     * </ul>
     */
    private static void hookFileTransferRealPremiumScopes() {
        if (fileTransferScopeHooksInstalled) return;
        fileTransferScopeHooksInstalled = true;
        try {
            Class<?> fileLoaderCls = ClassLoad.getClass(ClassNames.FILE_LOADER, Utils.classLoader, false);
            hookRealPremiumScopeMethod(resolveFileTransferMethod(
                    fileLoaderCls, "FileLoader", "checkUploadFileSize", "checkUploadFileSize",
                    true, boolean.class, int.class, long.class));

            Class<?> uploadOpCls = ClassLoad.getClass(ClassNames.FILE_UPLOAD_OPERATION, Utils.classLoader, false);
            hookRealPremiumScopeMethod(resolveFileTransferMethod(
                    uploadOpCls, "FileUploadOperation", "startUploadRequest", "startUploadRequest",
                    false, void.class));

            Class<?> loadOpCls = ClassLoad.getClass(ClassNames.FILE_LOAD_OPERATION, Utils.classLoader, false);
            hookRealPremiumScopeMethod(resolveFileTransferMethod(
                    loadOpCls, "FileLoadOperation", "updateDownloadByteBudget", "updateDownloadByteBudget",
                    false, void.class));
        } catch (Throwable t) {
            fileTransferScopeHooksInstalled = false;
            Logger.e(t);
        }
    }

    static Method resolveFileTransferMethod(
            Class<?> cls,
            String owner,
            String mappedKey,
            String fallbackName,
            boolean expectStatic,
            Class<?> returnType,
            Class<?>... paramTypes) {
        if (cls == null) return null;
        String mapped = Obfuscate.getMethodName(owner, mappedKey);
        Method target = (mapped != null && !mapped.isEmpty())
                ? ReflectHelper.findMethodExactIfExists(cls, mapped, (Object[]) paramTypes)
                : null;
        if (target == null && fallbackName != null && !fallbackName.equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(cls, fallbackName, (Object[]) paramTypes);
        }
        if (target == null) return null;
        if (Modifier.isStatic(target.getModifiers()) != expectStatic) return null;
        if (returnType != null && target.getReturnType() != returnType) return null;
        return target;
    }

    private static void hookRealPremiumScopeMethod(Method target) {
        if (target == null) return;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (!isLocalPremiumEnabled()) return;
                enterRealPremiumScope();
                param.setObjectExtra(EXTRA_FILE_TRANSFER_REAL_PREMIUM, Boolean.TRUE);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                if (Boolean.TRUE.equals(param.getObjectExtra(EXTRA_FILE_TRANSFER_REAL_PREMIUM))) {
                    exitRealPremiumScope();
                }
            }
        });
    }

}
