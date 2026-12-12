package com.magiii.televipnext.features.media.management;

import com.magiii.televipnext.Clients.ClientManager;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.media.management.neko.NekogramMediaForwardBridge;
import com.magiii.televipnext.Configs.ConfigPreferences;
import com.magiii.televipnext.features.media.management.neko.NekogramMediaHooks;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.utils.Utils;

import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;

public final class MediaManagementFeature {

    private MediaManagementFeature() {}

    public static boolean supportsPackage(String pkg) {
        return ClientManager.is(ClientManager.Client.Nekogram, pkg);
    }

    public static boolean isEnabled() {
        return supportsPackage(Utils.pkgName) && ConfigPreferences.getBoolean(Keys.MediaManagement);
    }

    public static boolean interceptForward(
            BaseMethodHook.MethodHookParam param,
            Function<Object, Integer> accountResolver,
            BiPredicate<Object, Integer> isRestricted,
            Consumer<String> notify) {
        return isEnabled() && NekogramMediaForwardBridge.intercept(
                param, accountResolver, isRestricted, notify);
    }

    public static int forwardPickerCount(int defaultCount) {
        return supportsPackage(Utils.pkgName)
                ? NekogramMediaForwardBridge.pickerCount(defaultCount) : defaultCount;
    }

    public static boolean forwardPickerAllowsNative(boolean allowNative) {
        return supportsPackage(Utils.pkgName)
                ? NekogramMediaForwardBridge.pickerAllowsNative(allowNative) : allowNative;
    }

    public static void init() {
        if (supportsPackage(Utils.pkgName)) NekogramMediaHooks.install();
    }
}
