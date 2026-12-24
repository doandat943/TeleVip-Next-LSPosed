package com.magiii.televipnext.features.media.management;

import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.xposed.BaseMethodHook;

import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;

public final class MediaManagementFeature {

    private MediaManagementFeature() {}

    public static boolean isEnabled() {
        if (ConfigManager.isTeleVipPaused()) return false;
        if (ConfigManager.mediaManagement != null) {
            return ConfigManager.mediaManagement.isEnable();
        }
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.MediaManagement);
    }

    public static boolean interceptForward(
            BaseMethodHook.MethodHookParam param,
            Function<Object, Integer> accountResolver,
            BiPredicate<Object, Integer> isRestricted,
            Consumer<String> notify) {
        return isEnabled() && SharedMediaForwardBridge.intercept(
                param, accountResolver, isRestricted, notify);
    }

    public static int forwardPickerCount(int defaultCount) {
        return isEnabled() ? SharedMediaForwardBridge.pickerCount(defaultCount) : defaultCount;
    }

    public static boolean forwardPickerAllowsNative(boolean allowNative) {
        return isEnabled()
                ? SharedMediaForwardBridge.pickerAllowsNative(allowNative)
                : allowNative;
    }

    public static void init() {
        if (!isEnabled()) return;
        // Ensure SendMessagesHelper.sendMessage is hooked even when UnlockContentSaving and
        // ForwardAttribution are both disabled.
        ForwardAsCopyHelper.init();
        SharedMediaHooks.install();
    }
}
