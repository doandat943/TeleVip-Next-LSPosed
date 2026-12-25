package com.magiii.televipnext.features.ui.declutter;

import android.app.Activity;
import android.content.Context;
import android.widget.FrameLayout;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Blocks Plus Messenger's built-in Google AdMob native and banner ad placements while honoring
 * live runtime toggles of {@link HideSponsoredAds} and leaving user-initiated rewarded ads untouched.
 */
public final class PlusAdBlocker {

    private static volatile boolean initialized = false;
    private static volatile boolean managerHooked = false;
    private static volatile boolean loaderHooked = false;

    private PlusAdBlocker() {}

    private static boolean isPlusClientOrMapped() {
        return ClientManager.is(ClientManager.Client.TelegramPlus)
                || ClientManager.is(ClientManager.Client.XPlus)
                || ClassLoad.getMappedClass(MappingKeys.OWNER_PLUS_ADS_MANAGER, null) != null
                || ClassLoad.getMappedClass(MappingKeys.OWNER_PLUS_AD_LOADER, null) != null;
    }

    public static synchronized void init() {
        if (initialized) return;
        if (!isPlusClientOrMapped()) {
            initialized = true;
            return;
        }
        initialized = true;
        hookAdsManager();
        hookAdLoader();
    }

    private static void hookAdsManager() {
        if (managerHooked) return;
        try {
            Class<?> mgrCls = ClassLoad.getMappedClass(MappingKeys.OWNER_PLUS_ADS_MANAGER, null);
            if (mgrCls == null) return;
            managerHooked = true;

            hookMappedZeroArgStaticBool(mgrCls, MappingKeys.METHOD_PLUS_IS_ADS_DISABLED, Boolean.TRUE);
            hookMappedZeroArgStaticBool(mgrCls, MappingKeys.METHOD_PLUS_IS_NEWS_FEED_ADS_DISABLED, Boolean.TRUE);
            hookMappedZeroArgStaticBool(mgrCls, MappingKeys.METHOD_PLUS_SHOULD_REPLACE_SPONSORED, Boolean.FALSE);

            Method preload = MappedReflect.resolveInstanceMethod(
                    mgrCls,
                    MappingKeys.OWNER_PLUS_ADS_MANAGER,
                    MappingKeys.METHOD_PLUS_PRELOAD_NATIVE_AD,
                    Context.class);
            if (preload != null && preload.getReturnType() == void.class) {
                hookWhenSponsoredEnabled(preload, null);
            }
        } catch (Throwable t) {
            managerHooked = false;
            Logger.e(t);
        }
    }

    private static void hookAdLoader() {
        if (loaderHooked) return;
        try {
            Class<?> loaderCls = ClassLoad.getMappedClass(MappingKeys.OWNER_PLUS_AD_LOADER, null);
            if (loaderCls == null) return;
            loaderHooked = true;

            String loadNativeName = Obfuscate.getMethodName(
                    MappingKeys.OWNER_PLUS_AD_LOADER, MappingKeys.METHOD_PLUS_LOAD_NATIVE_AD);
            String loadBannerName = Obfuscate.getMethodName(
                    MappingKeys.OWNER_PLUS_AD_LOADER, MappingKeys.METHOD_PLUS_LOAD_BANNER_AD);

            for (Method m : loaderCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (loadNativeName != null
                        && loadNativeName.equals(m.getName())
                        && m.getReturnType() == boolean.class
                        && pt.length == 3
                        && pt[0] == Context.class
                        && pt[1] == boolean.class) {
                    m.setAccessible(true);
                    hookWhenSponsoredEnabled(m, Boolean.FALSE);
                } else if (loadBannerName != null
                        && loadBannerName.equals(m.getName())
                        && m.getReturnType() == void.class
                        && pt.length == 5
                        && pt[0] == Activity.class
                        && pt[1] == FrameLayout.class
                        && pt[2] == String.class
                        && pt[3] == boolean.class) {
                    m.setAccessible(true);
                    hookWhenSponsoredEnabled(m, null);
                }
            }
        } catch (Throwable t) {
            loaderHooked = false;
            Logger.e(t);
        }
    }

    private static void hookMappedZeroArgStaticBool(Class<?> cls, String key, Boolean blockedResult) {
        Method m = MappedReflect.resolveMethod(cls, MappingKeys.OWNER_PLUS_ADS_MANAGER, key);
        if (m != null && Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
            hookWhenSponsoredEnabled(m, blockedResult);
        }
    }

    private static void hookWhenSponsoredEnabled(Method target, Object blockedResult) {
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (HideSponsoredAds.isEnabled()) {
                    param.setResult(blockedResult);
                }
            }
        });
    }
}
