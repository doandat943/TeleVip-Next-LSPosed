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

public class TelePremium {

    private static final ThreadLocal<int[]> REAL_PREMIUM_SCOPE_DEPTH =
            ThreadLocal.withInitial(() -> new int[1]);

    private static volatile boolean userConfigHookInstalled = false;
    private static volatile boolean forkPremiumHookInstalled = false;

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

}
