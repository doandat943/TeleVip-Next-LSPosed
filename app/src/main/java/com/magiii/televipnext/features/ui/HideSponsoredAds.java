package com.magiii.televipnext.features.ui;

import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Blocks Telegram Sponsored Ads (channels, bots, video player, and global search peers),
 * promotional chat-list banners ({@code help.getPromoData}), and recommended channels, bots,
 * and Popular Apps ({@code channels.getChannelRecommendations}, {@code bots.getBotRecommendations},
 * {@code bots.getPopularAppBots}).
 */
public class HideSponsoredAds {

    public enum BlockAction {
        ALLOW,
        DROP_SPONSORED,
        EMPTY_PROMO_DATA,
        EMPTY_CHATS,
        EMPTY_POPULAR_BOTS
    }

    private static volatile boolean loaded;

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    public static boolean isEnabled() {
        return ConfigManager.hideSponsoredAds != null && ConfigManager.hideSponsoredAds.isEnable();
    }

    public static boolean isHidePromoBannersEnabled() {
        return ConfigManager.hidePromoBanners != null && ConfigManager.hidePromoBanners.isEnable();
    }

    public static boolean isHideRecommendationsEnabled() {
        return ConfigManager.hideRecommendations != null && ConfigManager.hideRecommendations.isEnable();
    }

    public static boolean isAnyEnabled() {
        return isEnabled() || isHidePromoBannersEnabled() || isHideRecommendationsEnabled();
    }

    /**
     * Pure-Java policy evaluator for ad/clutter RPC interception.
     */
    public static BlockAction evaluateAction(
            boolean blockAds,
            boolean blockPromo,
            boolean blockRecs,
            boolean isSponsoredReq,
            boolean isPromoReq,
            boolean isRecChatsReq,
            boolean isPopularBotsReq) {
        if (blockAds && isSponsoredReq) return BlockAction.DROP_SPONSORED;
        if (blockPromo && isPromoReq) return BlockAction.EMPTY_PROMO_DATA;
        if (blockRecs && isRecChatsReq) return BlockAction.EMPTY_CHATS;
        if (blockRecs && isPopularBotsReq) return BlockAction.EMPTY_POPULAR_BOTS;
        return BlockAction.ALLOW;
    }

    /**
     * Installs both controller and network-request hooks once for instant runtime toggling.
     */
    public static void init() {
        if (loaded) return;
        loaded = true;
        try {
            hookMessagesController();
            hookConnectionsManager();
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    private static void hookMessagesController() {
        Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
        if (mcCls == null) return;

        String mapped = Obfuscate.getMethodName("MessagesController", "getSponsoredMessages");
        Method target = ReflectHelper.findMethodExactIfExists(mcCls, mapped, long.class);
        if (target == null && !"getSponsoredMessages".equals(mapped)) {
            target = ReflectHelper.findMethodExactIfExists(mcCls, "getSponsoredMessages", long.class);
        }
        if (target != null) {
            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (isEnabled()) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    private static void hookConnectionsManager() {
        Class<?> cmCls = ClassLoad.getClass(ClassNames.CONNECTIONS_MANAGER, Utils.classLoader, false);
        if (cmCls == null) return;

        Class<?>[] expectedTypes = new Class[]{
                ClassLoad.getClass(ClassNames.TL_OBJECT),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE),
                ClassLoad.getClass(ClassNames.REQUEST_DELEGATE_TIMESTAMP),
                ClassLoad.getClass(ClassNames.QUICK_ACK_DELEGATE),
                ClassLoad.getClass(ClassNames.WRITE_TO_SOCKET_DELEGATE),
                int.class, int.class, int.class, boolean.class, int.class
        };
        HMethod.hookMethod(
                cmCls,
                Obfuscate.getMethodName("ConnectionsManager", "sendRequestInternal"),
                ArgsResolver.merge("sendRequestInternal", expectedTypes, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!isAnyEnabled() || param.args == null || param.args.length == 0) return;
                        Object req = param.args[0];
                        if (req == null) return;

                        BlockAction action = evaluateAction(
                                isEnabled(),
                                isHidePromoBannersEnabled(),
                                isHideRecommendationsEnabled(),
                                isSponsoredRequest(req),
                                isPromoDataRequest(req),
                                isRecommendationChatsRequest(req),
                                isPopularAppBotsRequest(req));
                        if (action == BlockAction.ALLOW) return;

                        Object delegate = param.args.length > 1 ? param.args[1] : null;
                        if (action == BlockAction.EMPTY_PROMO_DATA) {
                            deliverSyntheticEmpty(delegate, ClassNames.TL_HELP_PROMO_DATA_EMPTY, true);
                        } else if (action == BlockAction.EMPTY_CHATS) {
                            deliverSyntheticEmpty(delegate, ClassNames.TL_MESSAGES_CHATS, false);
                        } else if (action == BlockAction.EMPTY_POPULAR_BOTS) {
                            deliverSyntheticEmpty(delegate, ClassNames.TL_BOTS_POPULAR_APP_BOTS, false);
                        }
                        param.setResult(null);
                    }
                })
        );
    }

    private static boolean isSponsoredRequest(Object req) {
        if (ClassLoad.isTlInstance(req, ClassNames.TL_MESSAGES_GET_SPONSORED_MESSAGES, "TL_messages_getSponsoredMessages")
                || ClassLoad.isTlInstance(req, ClassNames.TL_CONTACTS_GET_SPONSORED_PEERS, "TL_contacts_getSponsoredPeers")) {
            return true;
        }
        return !ClientManager.isTgnetObfuscated()
                && req.getClass().getName().contains("TL_channels_getSponsoredMessages");
    }

    private static boolean isPromoDataRequest(Object req) {
        if (ClassLoad.isTlInstance(req, ClassNames.TL_HELP_GET_PROMO_DATA, "TL_help_getPromoData")) {
            return true;
        }
        return !ClientManager.isTgnetObfuscated()
                && req.getClass().getName().contains("TL_help_getPromoData");
    }

    private static boolean isRecommendationChatsRequest(Object req) {
        if (ClassLoad.isTlInstance(req, ClassNames.TL_CHANNELS_GET_CHANNEL_RECOMMENDATIONS, "TL_channels_getChannelRecommendations")
                || ClassLoad.isTlInstance(req, ClassNames.TL_BOTS_GET_BOT_RECOMMENDATIONS, "getBotRecommendations")) {
            return true;
        }
        return !ClientManager.isTgnetObfuscated()
                && (req.getClass().getName().contains("getChannelRecommendations")
                || req.getClass().getName().contains("getBotRecommendations"));
    }

    private static boolean isPopularAppBotsRequest(Object req) {
        if (ClassLoad.isTlInstance(req, ClassNames.TL_BOTS_GET_POPULAR_APP_BOTS, "getPopularAppBots")) {
            return true;
        }
        return !ClientManager.isTgnetObfuscated()
                && req.getClass().getName().contains("getPopularAppBots");
    }

    private static void deliverSyntheticEmpty(Object requestDelegate, String responseClassKey, boolean setExpires) {
        if (requestDelegate == null) return;
        try {
            Class<?> respCls = ClassLoad.getClass(responseClassKey, Utils.classLoader, false);
            if (respCls == null) return;
            Object resp = respCls.getDeclaredConstructor().newInstance();
            if (setExpires) {
                int exp = (int) (System.currentTimeMillis() / 1000L) + 3600;
                for (Field f : respCls.getFields()) {
                    if (f.getType() == int.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                        try {
                            f.setInt(resp, exp);
                            break;
                        } catch (Throwable ignored) {}
                    }
                }
            }
            String runName = Obfuscate.getMethodName("RequestDelegate", "run");
            for (Method m : requestDelegate.getClass().getMethods()) {
                if ((m.getName().equals(runName) || "run".equals(m.getName()))
                        && m.getParameterCount() == 2) {
                    m.setAccessible(true);
                    final Method target = m;
                    MainHandlerHolder.INSTANCE.post(() -> {
                        try {
                            target.invoke(requestDelegate, resp, null);
                        } catch (Throwable ignored) {}
                    });
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }
}
