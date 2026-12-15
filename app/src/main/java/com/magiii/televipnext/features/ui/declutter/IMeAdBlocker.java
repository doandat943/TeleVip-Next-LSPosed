package com.magiii.televipnext.features.ui.declutter;

import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Blocks iMe's own custom ad placements ({@code com.iMe.manager.ads.*}) and promotional
 * chat-list banners ({@code DialogsActivityIntegrator#showBanner} / {@code DialogsBannerView})
 * across Play (13.4.4+) and Web (13.4.6+) builds while leaving user-initiated rewarded flows
 * untouched and honoring live runtime setting toggles.
 */
public final class IMeAdBlocker {

    private static final int TAG_BANNER_COLLAPSED = 0x5456_494D;
    private static final String PROFILE_BLOCKING_REASON = "fork subscriber sees no ads";

    private enum PlacementPolicy {
        PASSIVE,
        BANNER,
        REWARDED
    }

    private enum BannerPolicy {
        ADS,
        PROMO,
        KEEP
    }

    private static final Map<String, PlacementPolicy> PLACEMENT_POLICIES;
    private static final Map<String, BannerPolicy> BANNER_POLICIES;

    static {
        Map<String, PlacementPolicy> placements = new HashMap<>(24);
        String[] passivePlacements = {
                "STORIES",
                "CHANNEL",
                "CHANNEL_OPEN",
                "ARCHIVE",
                "SEARCH",
                "CHATS_LIST",
                "BOT",
                "INTEPROST",
                "MINI_APP",
                "APP_OPEN",
                "VIDEO_OVERLAY",
                "NEWS"
        };
        for (String name : passivePlacements) {
            placements.put(name, PlacementPolicy.PASSIVE);
        }
        placements.put("MAIN_BANNER", PlacementPolicy.BANNER);
        String[] rewardedPlacements = {
                "AI_CREDITS",
                "DAILY_CHECK_IN",
                "INTRO_DEMO_PREMIUM",
                "POOL"
        };
        for (String name : rewardedPlacements) {
            placements.put(name, PlacementPolicy.REWARDED);
        }
        PLACEMENT_POLICIES = Collections.unmodifiableMap(placements);

        Map<String, BannerPolicy> banners = new HashMap<>(16);
        banners.put("ADS", BannerPolicy.ADS);
        String[] promoBanners = {
                "PREMIUM_GIFT",
                "APP_SHARE",
                "STABLE_CONNECTION_SHARE",
                "APP_REVIEW",
                "REMOTE"
        };
        for (String name : promoBanners) {
            banners.put(name, BannerPolicy.PROMO);
        }
        String[] keepBanners = {
                "CONNECTION_HINT",
                "DAILY_CHECK_IN",
                "LINKS_VERIFICATION"
        };
        for (String name : keepBanners) {
            banners.put(name, BannerPolicy.KEEP);
        }
        BANNER_POLICIES = Collections.unmodifiableMap(banners);
    }

    private static final Object BANNER_ORDINAL_LOCK = new Object();
    private static volatile Object cachedOrdinalEpoch = BANNER_ORDINAL_LOCK;
    private static volatile Map<Integer, String> cachedBannerOrdinals = Collections.emptyMap();

    private static volatile boolean initialized = false;
    private static volatile boolean adsConfigHooked = false;
    private static volatile boolean adsManagerHooked = false;
    private static volatile boolean adsLoaderHooked = false;
    private static volatile boolean appOpenHooked = false;
    private static volatile boolean videoOverlayHooked = false;
    private static volatile boolean adProfileHooked = false;
    private static volatile boolean miniAppBannerHooked = false;
    private static volatile boolean dialogsIntegratorHooked = false;
    private static volatile boolean dialogsBannerViewHooked = false;

    private IMeAdBlocker() {}

    /**
     * Pure-Java policy deciding whether an {@code AdPlacement} enum constant should be blocked.
     * User-initiated rewarded placements and unknown future placements always return {@code false}.
     */
    public static boolean shouldBlockPlacement(
            boolean blockSponsoredAds, boolean blockPromoBanners, String placementName) {
        if (placementName == null || placementName.isEmpty()) return false;
        PlacementPolicy policy = PLACEMENT_POLICIES.get(placementName);
        if (policy == null) return false;
        switch (policy) {
            case BANNER:
                return blockSponsoredAds || blockPromoBanners;
            case PASSIVE:
                return blockSponsoredAds;
            case REWARDED:
            default:
                return false;
        }
    }

    /**
     * Pure-Java policy deciding whether a {@code DialogsBannerType} enum constant should be blocked.
     */
    public static boolean shouldBlockDialogsBannerType(
            boolean blockSponsoredAds, boolean blockPromoBanners, String bannerTypeName) {
        if (bannerTypeName == null || bannerTypeName.isEmpty()) return false;
        BannerPolicy policy = BANNER_POLICIES.get(bannerTypeName);
        if (policy == null) return false;
        switch (policy) {
            case ADS:
                return blockSponsoredAds || blockPromoBanners;
            case PROMO:
                return blockPromoBanners;
            case KEEP:
            default:
                return false;
        }
    }

    /**
     * Extracts the enum constant name from an obfuscated {@code AdPlacement} argument.
     */
    public static String extractPlacementName(Object placementArg) {
        return (placementArg instanceof Enum<?>) ? ((Enum<?>) placementArg).name() : null;
    }

    /**
     * Resolves a {@code DialogsBannerModel}'s {@code DialogsBannerType} name via its mapped
     * ordinal field and the precomputed {@code IMeDialogsBannerType} ordinal map.
     */
    public static String resolveBannerTypeName(Object bannerModel) {
        if (bannerModel == null) return null;
        int ordinal = MappedReflect.getInt(
                bannerModel,
                MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL,
                MappingKeys.FIELD_IME_TYPE_ORDINAL,
                -1);
        if (ordinal < 0) return null;
        return getBannerTypeOrdinalMap().get(ordinal);
    }

    private static Map<Integer, String> getBannerTypeOrdinalMap() {
        Object curEpoch = ObfuscationManager.current();
        if (curEpoch != cachedOrdinalEpoch) {
            synchronized (BANNER_ORDINAL_LOCK) {
                curEpoch = ObfuscationManager.current();
                if (curEpoch != cachedOrdinalEpoch) {
                    cachedBannerOrdinals = buildBannerTypeOrdinalMap();
                    cachedOrdinalEpoch = ObfuscationManager.peekCurrent();
                }
            }
        }
        return cachedBannerOrdinals;
    }

    private static Map<Integer, String> buildBannerTypeOrdinalMap() {
        Class<?> bannerTypeCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_TYPE, null);
        if (bannerTypeCls == null) return Collections.emptyMap();
        Object[] constants = bannerTypeCls.getEnumConstants();
        if (constants == null || constants.length == 0) return Collections.emptyMap();
        Map<Integer, String> map = new HashMap<>(constants.length * 2);
        for (Object c : constants) {
            if (c instanceof Enum<?>) {
                Enum<?> e = (Enum<?>) c;
                map.put(e.ordinal(), e.name());
            }
        }
        return Collections.unmodifiableMap(map);
    }

    private static boolean isIMeClientOrMapped() {
        return ClientManager.is(ClientManager.Client.iMe)
                || ClientManager.is(ClientManager.Client.iMeWeb)
                || ClassLoad.getMappedClass(MappingKeys.OWNER_IME_ADS_MANAGER, null) != null;
    }

    /**
     * Idempotently installs iMe ad-blocker hooks once when running on an iMe client.
     * Safe to invoke unconditionally; skips immediately on non-iMe clients and isolates per-target failures.
     */
    public static synchronized void init() {
        if (initialized) return;
        if (!isIMeClientOrMapped()) {
            initialized = true;
            return;
        }
        initialized = true;

        Class<?> adPlacementCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_AD_PLACEMENT, null);
        Class<?> bannerModelCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_MODEL, null);

        hookAdsConfig(adPlacementCls);
        hookAdsManager(adPlacementCls);
        hookAdsLoader(adPlacementCls);
        hookAppOpenAdManager();
        hookVideoOverlayAdManager();
        hookAdProfileManager();
        hookMiniAppBannerController();
        getBannerTypeOrdinalMap();
        hookDialogsActivityIntegrator(bannerModelCls);
        hookDialogsBannerView(bannerModelCls);
    }

    private static void hookAdsConfig(Class<?> adPlacementCls) {
        if (adsConfigHooked || adPlacementCls == null) return;
        try {
            Class<?> cfgCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_ADS_CONFIG, null);
            if (cfgCls == null) return;
            Method isEnabled = MappedReflect.resolveInstanceMethod(
                    cfgCls,
                    MappingKeys.OWNER_IME_ADS_CONFIG,
                    MappingKeys.METHOD_IME_IS_PLACEMENT_ENABLED,
                    adPlacementCls);
            if (hasReturnType(isEnabled, boolean.class)) {
                adsConfigHooked = true;
                hookPlacementMethod(isEnabled, Boolean.FALSE);
            }
        } catch (Throwable t) {
            adsConfigHooked = false;
            Logger.e(t);
        }
    }

    private static void hookAdsManager(Class<?> adPlacementCls) {
        if (adsManagerHooked) return;
        try {
            Class<?> mgrCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_ADS_MANAGER, null);
            if (mgrCls == null) return;
            adsManagerHooked = true;

            if (adPlacementCls != null) {
                Method canRequest = MappedReflect.resolveMethod(
                        mgrCls,
                        MappingKeys.OWNER_IME_ADS_MANAGER,
                        MappingKeys.METHOD_IME_CAN_REQUEST_OR_SHOW_AD,
                        adPlacementCls,
                        long.class);
                if (hasReturnType(canRequest, boolean.class)) {
                    hookPlacementMethod(canRequest, Boolean.FALSE);
                }

                Method loadAd = MappedReflect.resolveMethod(
                        mgrCls,
                        MappingKeys.OWNER_IME_ADS_MANAGER,
                        MappingKeys.METHOD_IME_LOAD_AD,
                        adPlacementCls,
                        long.class);
                if (hasReturnType(loadAd, void.class)) {
                    hookPlacementMethod(loadAd, null);
                }
            }

            Method shouldShowConsent = MappedReflect.resolveMethod(
                    mgrCls,
                    MappingKeys.OWNER_IME_ADS_MANAGER,
                    MappingKeys.METHOD_IME_SHOULD_SHOW_CONSENT_DIALOG);
            if (hasReturnType(shouldShowConsent, boolean.class)) {
                hookWhenSponsoredEnabled(shouldShowConsent, Boolean.FALSE);
            }
        } catch (Throwable t) {
            adsManagerHooked = false;
            Logger.e(t);
        }
    }

    private static void hookAdsLoader(Class<?> adPlacementCls) {
        if (adsLoaderHooked || adPlacementCls == null) return;
        try {
            Class<?> ldrCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_ADS_LOADER, null);
            if (ldrCls == null) return;
            adsLoaderHooked = true;

            Method loadAd = MappedReflect.resolveInstanceMethod(
                    ldrCls,
                    MappingKeys.OWNER_IME_ADS_LOADER,
                    MappingKeys.METHOD_IME_LOAD_AD,
                    adPlacementCls,
                    long.class);
            if (hasReturnType(loadAd, void.class)) {
                hookPlacementMethod(loadAd, null);
            }

            Method refillOwnPool = MappedReflect.resolveInstanceMethod(
                    ldrCls,
                    MappingKeys.OWNER_IME_ADS_LOADER,
                    MappingKeys.METHOD_IME_REFILL_OWN_POOL,
                    adPlacementCls);
            if (hasReturnType(refillOwnPool, void.class)) {
                hookPlacementMethod(refillOwnPool, null);
            }
        } catch (Throwable t) {
            adsLoaderHooked = false;
            Logger.e(t);
        }
    }

    private static void hookAppOpenAdManager() {
        if (appOpenHooked) return;
        try {
            Class<?> aoCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER, null);
            if (aoCls == null) return;
            appOpenHooked = true;

            Method canShowByGates = MappedReflect.resolveMethod(
                    aoCls,
                    MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER,
                    MappingKeys.METHOD_IME_CAN_SHOW_BY_GATES);
            if (hasReturnType(canShowByGates, boolean.class)) {
                hookWhenSponsoredEnabled(canShowByGates, Boolean.FALSE);
            }

            Method loadIfEligible = MappedReflect.resolveMethod(
                    aoCls,
                    MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER,
                    MappingKeys.METHOD_IME_LOAD_IF_ELIGIBLE,
                    String.class);
            if (hasReturnType(loadIfEligible, void.class)) {
                hookWhenSponsoredEnabled(loadIfEligible, null);
            }

            Class<?> launchActCls = ClassLoad.getClass(ClassNames.LAUNCH_ACTIVITY, Utils.classLoader, false);
            if (launchActCls != null) {
                Method tryConsume = MappedReflect.resolveMethod(
                        aoCls,
                        MappingKeys.OWNER_IME_APP_OPEN_AD_MANAGER,
                        MappingKeys.METHOD_IME_TRY_CONSUME_PENDING_SHOW,
                        launchActCls);
                if (hasReturnType(tryConsume, void.class)) {
                    hookWhenSponsoredEnabled(tryConsume, null);
                }
            }
        } catch (Throwable t) {
            appOpenHooked = false;
            Logger.e(t);
        }
    }

    private static void hookVideoOverlayAdManager() {
        if (videoOverlayHooked) return;
        try {
            Class<?> voCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER, null);
            if (voCls == null) return;
            videoOverlayHooked = true;

            Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            if (msgObjCls != null) {
                Method onMediaChanged = MappedReflect.resolveInstanceMethod(
                        voCls,
                        MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER,
                        MappingKeys.METHOD_IME_ON_MEDIA_CHANGED,
                        msgObjCls);
                if (hasReturnType(onMediaChanged, void.class)) {
                    hookWhenSponsoredEnabled(onMediaChanged, null);
                }
            }

            Method runSlot = MappedReflect.resolveInstanceMethod(
                    voCls,
                    MappingKeys.OWNER_IME_VIDEO_OVERLAY_AD_MANAGER,
                    MappingKeys.METHOD_IME_RUN_SLOT);
            if (hasReturnType(runSlot, void.class)) {
                hookWhenSponsoredEnabled(runSlot, null);
            }
        } catch (Throwable t) {
            videoOverlayHooked = false;
            Logger.e(t);
        }
    }

    private static void hookAdProfileManager() {
        if (adProfileHooked) return;
        try {
            Class<?> profCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_AD_PROFILE_MANAGER, null);
            if (profCls == null) return;
            Method getBlockingReason = MappedReflect.resolveMethod(
                    profCls,
                    MappingKeys.OWNER_IME_AD_PROFILE_MANAGER,
                    MappingKeys.METHOD_IME_GET_BLOCKING_REASON);
            if (hasReturnType(getBlockingReason, String.class)) {
                adProfileHooked = true;
                hookWhenSponsoredEnabled(getBlockingReason, PROFILE_BLOCKING_REASON);
            }
        } catch (Throwable t) {
            adProfileHooked = false;
            Logger.e(t);
        }
    }

    private static void hookMiniAppBannerController() {
        if (miniAppBannerHooked) return;
        try {
            Class<?> mbCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER, null);
            if (mbCls == null) return;
            Method load = MappedReflect.resolveInstanceMethod(
                    mbCls,
                    MappingKeys.OWNER_IME_MINI_APP_BANNER_CONTROLLER,
                    MappingKeys.METHOD_IME_LOAD);
            if (hasReturnType(load, void.class)) {
                miniAppBannerHooked = true;
                hookWhenSponsoredEnabled(load, null);
            }
        } catch (Throwable t) {
            miniAppBannerHooked = false;
            Logger.e(t);
        }
    }

    private static void hookDialogsActivityIntegrator(Class<?> bannerModelCls) {
        if (dialogsIntegratorHooked || bannerModelCls == null) return;
        try {
            boolean isIMeClient = ClientManager.is(ClientManager.Client.iMe)
                    || ClientManager.is(ClientManager.Client.iMeWeb);
            Class<?> integratorCls = ClassLoad.getMappedClass(
                    MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR,
                    isIMeClient ? "com.iMe.fork.integrator.DialogsActivityIntegrator" : null);
            if (integratorCls == null) return;

            Method showBanner = MappedReflect.resolveInstanceMethod(
                    integratorCls,
                    MappingKeys.OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR,
                    MappingKeys.METHOD_IME_SHOW_BANNER,
                    bannerModelCls);
            if (!hasReturnType(showBanner, void.class)) return;

            dialogsIntegratorHooked = true;
            HMethod.hookMethod(showBanner, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || param.args[0] == null) {
                        return;
                    }
                    String bannerType = resolveBannerTypeName(param.args[0]);
                    if (shouldBlockDialogsBannerType(
                            HideSponsoredAds.isEnabled(),
                            HideSponsoredAds.isHidePromoBannersEnabled(),
                            bannerType)) {
                        param.setResult(null);
                    }
                }
            });
        } catch (Throwable t) {
            dialogsIntegratorHooked = false;
            Logger.e(t);
        }
    }

    private static void hookDialogsBannerView(Class<?> bannerModelCls) {
        if (dialogsBannerViewHooked || bannerModelCls == null) return;
        try {
            Class<?> bannerViewCls = ClassLoad.getMappedClass(MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW, null);
            if (bannerViewCls == null) return;

            Method bind = resolveBindMethod(bannerViewCls, bannerModelCls);
            if (bind == null) return;

            dialogsBannerViewHooked = true;
            HMethod.hookMethod(bind, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    View view = (View) param.thisObject;
                    Object bannerModel = (param.args != null && param.args.length > 0)
                            ? param.args[0]
                            : null;
                    boolean blocked = bannerModel != null && shouldBlockDialogsBannerType(
                            HideSponsoredAds.isEnabled(),
                            HideSponsoredAds.isHidePromoBannersEnabled(),
                            resolveBannerTypeName(bannerModel));
                    if (blocked) {
                        view.setTag(TAG_BANNER_COLLAPSED, Boolean.TRUE);
                        view.setVisibility(View.GONE);
                    } else if (Boolean.TRUE.equals(view.getTag(TAG_BANNER_COLLAPSED))) {
                        view.setTag(TAG_BANNER_COLLAPSED, null);
                        view.setVisibility(View.VISIBLE);
                    }
                }
            });
        } catch (Throwable t) {
            dialogsBannerViewHooked = false;
            Logger.e(t);
        }
    }

    private static Method resolveBindMethod(Class<?> bannerViewCls, Class<?> bannerModelCls) {
        String mapped = Obfuscate.getMethodName(
                MappingKeys.OWNER_IME_DIALOGS_BANNER_VIEW,
                MappingKeys.METHOD_IME_BIND);
        Method match = findBindMethodByName(bannerViewCls, mapped, bannerModelCls);
        if (match == null && !MappingKeys.METHOD_IME_BIND.equals(mapped)) {
            match = findBindMethodByName(bannerViewCls, MappingKeys.METHOD_IME_BIND, bannerModelCls);
        }
        return match;
    }

    private static Method findBindMethodByName(
            Class<?> bannerViewCls, String name, Class<?> bannerModelCls) {
        if (name == null || name.isEmpty()) return null;
        for (Method m : bannerViewCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (!name.equals(m.getName())) continue;
            if (m.getReturnType() != void.class) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length >= 2 && pt[0] == bannerModelCls && pt[1] == boolean.class) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static void hookPlacementMethod(Method target, Object blockedResult) {
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0) return;
                String placement = extractPlacementName(param.args[0]);
                if (shouldBlockPlacement(
                        HideSponsoredAds.isEnabled(),
                        HideSponsoredAds.isHidePromoBannersEnabled(),
                        placement)) {
                    param.setResult(blockedResult);
                }
            }
        });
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

    private static boolean hasReturnType(Method method, Class<?> expectedReturnType) {
        return method != null && method.getReturnType() == expectedReturnType;
    }
}
