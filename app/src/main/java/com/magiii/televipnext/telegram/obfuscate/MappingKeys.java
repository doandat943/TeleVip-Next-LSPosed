package com.magiii.televipnext.telegram.obfuscate;

/**
 * Canonical owner and member keys shared by auto-mapping resolvers and runtime hooks
 * to prevent R8 owner-key mismatches.
 */
public final class MappingKeys {

    public static final String OWNER_BASE_FRAGMENT = "BaseFragment";
    public static final String OWNER_BASE_CONTROLLER = "BaseController";
    public static final String OWNER_CONNECTIONS_MANAGER = "ConnectionsManager";
    public static final String OWNER_NOTIFICATIONS_CONTROLLER = "NotificationsController";
    public static final String OWNER_MESSAGE_OBJECT = "MessageObject";
    public static final String OWNER_USER_CONFIG = "UserConfig";
    public static final String OWNER_TLRPC_MESSAGE = "TLRPC$Message";
    public static final String OWNER_TLRPC_DIALOG = "TLRPC$Dialog";
    public static final String OWNER_TLRPC_DOCUMENT_ATTRIBUTE = "TLRPC$DocumentAttribute";
    public static final String OWNER_NAGRAM_EXTENDED_ACCOUNTS = "NagramExtendedAccounts";

    // iMe Ads & ForkPremium canonical owner keys (must not contain '#' for MappingKeys.memberKey splitting)
    public static final String OWNER_IME_AD_PLACEMENT = "IMeAdPlacement";
    public static final String OWNER_IME_ADS_CONFIG = "IMeAdsConfig";
    public static final String OWNER_IME_ADS_MANAGER = "IMeAdsManager";
    public static final String OWNER_IME_ADS_LOADER = "IMeAdsLoader";
    public static final String OWNER_IME_APP_OPEN_AD_MANAGER = "IMeAppOpenAdManager";
    public static final String OWNER_IME_VIDEO_OVERLAY_AD_MANAGER = "IMeVideoOverlayAdManager";
    public static final String OWNER_IME_AD_PROFILE_MANAGER = "IMeAdProfileManager";
    public static final String OWNER_IME_MINI_APP_BANNER_CONTROLLER = "IMeMiniAppBannerController";
    public static final String OWNER_IME_DIALOGS_BANNER_TYPE = "IMeDialogsBannerType";
    public static final String OWNER_IME_DIALOGS_BANNER_MODEL = "IMeDialogsBannerModel";
    public static final String OWNER_IME_DIALOGS_BANNER_VIEW = "IMeDialogsBannerView";
    public static final String OWNER_IME_DIALOGS_ACTIVITY_INTEGRATOR = "IMeDialogsActivityIntegrator";
    public static final String OWNER_IME_FORK_PREMIUM_PREFERENCE = "IMeForkPremiumPreference";
    public static final String OWNER_IME_FORK_PREMIUM_HELPER = "IMeForkPremiumHelper";

    public static final String OWNER_PLUS_ADS_MANAGER = "PlusAdsManager";
    public static final String OWNER_PLUS_AD_LOADER = "PlusAdLoader";

    public static final String METHOD_ON_RESUME = "onResume";
    public static final String METHOD_CREATE_VIEW = "createView";
    public static final String METHOD_GET_INSTANCE = "getInstance";
    public static final String METHOD_IS_PREMIUM = "isPremium";
    public static final String METHOD_CHECK = "check";

    public static final String METHOD_IME_IS_PLACEMENT_ENABLED = "isPlacementEnabled";
    public static final String METHOD_IME_CAN_REQUEST_OR_SHOW_AD = "canRequestOrShowAd";
    public static final String METHOD_IME_LOAD_AD = "loadAd";
    public static final String METHOD_IME_SHOULD_SHOW_CONSENT_DIALOG = "shouldShowConsentDialog";
    public static final String METHOD_IME_REFILL_OWN_POOL = "refillOwnPool";
    public static final String METHOD_IME_CAN_SHOW_BY_GATES = "canShowByGates";
    public static final String METHOD_IME_LOAD_IF_ELIGIBLE = "loadIfEligible";
    public static final String METHOD_IME_TRY_CONSUME_PENDING_SHOW = "tryConsumePendingShow";
    public static final String METHOD_IME_ON_MEDIA_CHANGED = "onMediaChanged";
    public static final String METHOD_IME_RUN_SLOT = "runSlot";
    public static final String METHOD_IME_GET_BLOCKING_REASON = "getBlockingReason";
    public static final String METHOD_IME_LOAD = "load";
    public static final String METHOD_IME_BIND = "bind";
    public static final String METHOD_IME_SHOW_BANNER = "showBanner";
    public static final String METHOD_IME_ANY_ACCOUNT_HAS_PREMIUM = "anyAccountHasPremium";

    public static final String METHOD_PLUS_IS_ADS_DISABLED = "isAdsDisabled";
    public static final String METHOD_PLUS_IS_NEWS_FEED_ADS_DISABLED = "isNewsFeedAdsDisabled";
    public static final String METHOD_PLUS_SHOULD_REPLACE_SPONSORED = "shouldReplaceSponsored";
    public static final String METHOD_PLUS_PRELOAD_NATIVE_AD = "preloadNativeAd";
    public static final String METHOD_PLUS_LOAD_NATIVE_AD = "loadNativeAd";
    public static final String METHOD_PLUS_LOAD_BANNER_AD = "loadBannerAd";

    public static final String FIELD_DIALOG_ID = "dialog_id";
    public static final String FIELD_CURRENT_ACCOUNT = "currentAccount";
    public static final String FIELD_INSTANCE = "Instance";
    public static final String FIELD_ID = "id";
    public static final String FIELD_PEER = "peer";
    public static final String FIELD_VOICE = "voice";
    public static final String FIELD_ROUND_MESSAGE = "round_message";
    public static final String FIELD_FILE_NAME = "file_name";
    public static final String FIELD_IME_ADS = "ADS";
    public static final String FIELD_IME_TYPE_ORDINAL = "typeOrdinal";
    public static final String FIELD_IME_CURRENT_BANNER = "currentBanner";

    private MappingKeys() {}

    public static String memberKey(String owner, String member) {
        return owner + "#" + member;
    }
}
