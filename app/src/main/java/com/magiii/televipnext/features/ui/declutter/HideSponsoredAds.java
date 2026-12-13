package com.magiii.televipnext.features.ui.declutter;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.OutgoingRpcPipeline;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import com.magiii.televipnext.core.utils.MainThread;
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
        OutgoingRpcPipeline.register("hide_sponsored_ads", OutgoingRpcPipeline.PRIORITY_SPONSORED_ADS, ctx -> {
            if (!isAnyEnabled()) return;
            Object req = ctx.request;

            BlockAction action = evaluateAction(
                    isEnabled(),
                    isHidePromoBannersEnabled(),
                    isHideRecommendationsEnabled(),
                    isSponsoredRequest(req),
                    isPromoDataRequest(req),
                    isRecommendationChatsRequest(req),
                    isPopularAppBotsRequest(req));
            if (action == BlockAction.ALLOW) return;

            Object delegate = ctx.getDelegate();
            if (action == BlockAction.DROP_SPONSORED) {
                boolean isPeers = ClassLoad.isTlInstance(
                        req, ClassNames.TL_CONTACTS_GET_SPONSORED_PEERS, "TL_contacts_getSponsoredPeers");
                String respName = isPeers
                        ? "org.telegram.tgnet.TLRPC$TL_contacts_sponsoredPeersEmpty"
                        : "org.telegram.tgnet.TLRPC$TL_messages_sponsoredMessagesEmpty";
                deliverSyntheticEmpty(delegate, respName, false);
            } else if (action == BlockAction.EMPTY_PROMO_DATA) {
                deliverSyntheticEmpty(delegate, ClassNames.TL_HELP_PROMO_DATA_EMPTY, true);
            } else if (action == BlockAction.EMPTY_CHATS) {
                deliverSyntheticEmpty(delegate, ClassNames.TL_MESSAGES_CHATS, false);
            } else if (action == BlockAction.EMPTY_POPULAR_BOTS) {
                deliverSyntheticEmpty(delegate, ClassNames.TL_BOTS_POPULAR_APP_BOTS, false);
            }
            ctx.cancelWithSyntheticId();
        });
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
        if (requestDelegate == null || responseClassKey == null) return;
        try {
            Object respObj = ClassLoad.newTlInstance(responseClassKey);
            Class<?> respCls = respObj != null
                    ? respObj.getClass()
                    : ClassLoad.getClass(responseClassKey, Utils.classLoader, false);
            if (respObj == null && respCls != null) {
                respObj = respCls.getDeclaredConstructor().newInstance();
            }
            if (respObj == null) return;
            final Object resp = respObj;
            if (setExpires && respCls != null) {
                int exp = (int) (System.currentTimeMillis() / 1000L) + 3600;
                for (Field f : respCls.getDeclaredFields()) {
                    if (f.getType() == int.class && !Modifier.isStatic(f.getModifiers())) {
                        try {
                            f.setAccessible(true);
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
                    MainThread.post(() -> {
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
