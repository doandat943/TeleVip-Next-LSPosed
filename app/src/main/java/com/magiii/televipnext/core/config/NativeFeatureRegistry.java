package com.magiii.televipnext.core.config;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.NativeFeatureTarget.NativeScrollMode;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Centralized client matrix mapping (Client, TeleVip featureKey) -> NativeFeatureTarget.
 * Only strictly free, user-facing, full native equivalents are registered here.
 */
public final class NativeFeatureRegistry {

    private static final String EXTERA_CONFIG = "com.exteragram.messenger.ExteraConfig";
    private static final String AYU_CONFIG = "com.radolyn.ayugram.AyuConfig";
    private static final String NEKO_CONFIG = "tw.nekomimi.nekogram.NekoConfig";
    private static final String NA_CONFIG = "xyz.nextalone.nagram.NaConfig";
    private static final String AYU_GHOST_CONFIG = "com.radolyn.ayugram.AyuGhostConfig";
    private static final String MOMO_CONFIG = "moe.hx030.momogram.MomoConfig";
    private static final String INU_CONFIG = "desu.inugram.InuConfig";
    private static final String ENTINY_SETTINGS_ROOT = "desu.inugram.ui.settings.InuSettingsActivity";
    private static final String ACCOUNT_INSTANCE = "org.telegram.messenger.AccountInstance";

    private static final Map<ClientManager.Client, Map<String, NativeFeatureTarget>> REGISTRY =
            new EnumMap<>(ClientManager.Client.class);

    static {
        registerCherrygram();
        registerExteraGram();
        registerNagram();
        registerNagramXF();
        registerNekogram();
        registerMomogram();
        registerForkgramFamily();
        registerTelegraph();
        registerIMeFamily();
        registerMercurygram();
        registerEntinyGram();
        registerPlusMessenger();
        registerAyuGram();
        registerNagramXTurbo();
        registerHihigram();
        registerNullgram();
        registerNicegram();
        registerTurrit();
        // Official Telegram, XPlus (closed-source, no verified free native UI toggles),
        // and unlisted forks have 0 native entries.
        for (Map.Entry<ClientManager.Client, Map<String, NativeFeatureTarget>> entry : REGISTRY.entrySet()) {
            entry.setValue(Collections.unmodifiableMap(entry.getValue()));
        }
    }

    private NativeFeatureRegistry() {}

    /**
     * Returns the NativeFeatureTarget if the given TeleVip feature key is natively built into the client,
     * or null if TeleVip Next should keep the option enabled and hook-active.
     */
    public static NativeFeatureTarget resolve(ClientManager.Client client, String featureKey) {
        if (client == null || featureKey == null) return null;
        Map<String, NativeFeatureTarget> map = REGISTRY.get(client);
        return map != null ? map.get(featureKey) : null;
    }

    public static boolean hasAnyForClient(ClientManager.Client client) {
        if (client == null) return false;
        Map<String, NativeFeatureTarget> map = REGISTRY.get(client);
        return map != null && !map.isEmpty();
    }

    static Map<ClientManager.Client, Map<String, NativeFeatureTarget>> allEntries() {
        return Collections.unmodifiableMap(REGISTRY);
    }

    private static void put(ClientManager.Client client, String key, NativeFeatureTarget target) {
        Map<String, NativeFeatureTarget> map = REGISTRY.get(client);
        if (map == null) {
            map = new HashMap<>();
            REGISTRY.put(client, map);
        }
        map.put(key, target);
    }

    private static void putAll(ClientManager.Client client, NativeFeatureTarget target, String... keys) {
        for (String key : keys) {
            put(client, key, target);
        }
    }

    private static void registerShared(Map<String, NativeFeatureTarget> map, ClientManager.Client... clients) {
        Map<String, NativeFeatureTarget> readOnly = Collections.unmodifiableMap(map);
        for (ClientManager.Client client : clients) {
            REGISTRY.put(client, readOnly);
        }
    }

    // =========================================================================
    // 1. Cherrygram (uz.unnarsx.cherrygram)
    // =========================================================================
    private static void registerCherrygram() {
        final ClientManager.Client c = ClientManager.Client.Cherrygram;
        final String general = "uz.unnarsx.cherrygram.preferences.GeneralPreferencesEntry";
        final String chats = "uz.unnarsx.cherrygram.preferences.ChatsPreferencesEntry";
        final String profiles = "uz.unnarsx.cherrygram.preferences.ProfilesPreferencesEntry";
        final String msgBubbles = "uz.unnarsx.cherrygram.preferences.MessageBubblesPreferencesEntry";
        final String legacyMsgProf = "uz.unnarsx.cherrygram.preferences.MessagesAndProfilesPreferencesEntry";
        final String mainTabs = "uz.unnarsx.cherrygram.preferences.tabs.MainTabsPreferencesEntry";

        put(c, Keys.HidePhone, NativeFeatureTarget.fragment(profiles)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "hidePhoneNumber")
                .texts("Hide phone numbers")
                .hint("Cherrygram > Profiles")
                .nativeConfig(NativeConfigBinding.cherrygramDelegate(NativeMappingKeys.CG_HIDE_PHONE))
                .fallback(NativeFeatureTarget.fragment(legacyMsgProf)
                        .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "hidePhoneNumber")
                        .texts("Hide phone numbers")
                        .hint("Cherrygram > Messages & Profiles")
                        .build())
                .build());

        NativeFeatureTarget cgStories = NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "hideStories")
                .texts("Hide Stories (locally)", "Hide Stories")
                .hint("Cherrygram > General")
                .nativeConfig(NativeConfigBinding.cherrygramDelegate(NativeMappingKeys.CG_HIDE_STORIES))
                .build();
        putAll(c, cgStories,
                Keys.HideStoriesChatList,
                Keys.HideStoriesRings,
                Keys.HideStoriesProfile,
                Keys.DisableStoriesPosting);

        put(c, Keys.DownloadSpeed, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "downloadSpeedBoost")
                .texts("Download speed boost")
                .hint("Cherrygram > General")
                .nativeConfig(NativeConfigBinding.sharedPrefsIntDisable("mainconfig", "EP_DownloadSpeedBoost", 0, 0))
                .build());

        NativeFeatureTarget cgTabs = NativeFeatureTarget.fragment(mainTabs)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "enableTabs")
                .texts("Show tabs", "Bottom tabs organizer")
                .hint("Cherrygram > Bottom tabs organizer")
                .build();
        put(c, Keys.BottomBarTabs, cgTabs);

        put(c, Keys.ShowUserID, NativeFeatureTarget.fragment(profiles)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "showIdDc")
                .texts("Show ID and DC in profile")
                .hint("Cherrygram > Profiles")
                .nativeConfig(NativeConfigBinding.cherrygramDelegate(NativeMappingKeys.CG_SHOW_ID_DC))
                .fallback(NativeFeatureTarget.fragment(legacyMsgProf)
                        .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "showIdDc")
                        .texts("Show ID and DC in profile")
                        .hint("Cherrygram > Messages & Profiles")
                        .build())
                .build());

        put(c, Keys.ShowForwardedDate, NativeFeatureTarget.fragment(msgBubbles)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "showForwardDate")
                .resKeys("CP_ForwardMsgDate")
                .texts("Show forwarded message date")
                .hint("Cherrygram > Message bubbles")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "CP_ForwardMsgDate", true))
                .fallback(NativeFeatureTarget.fragment(legacyMsgProf)
                        .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "showForwardDate")
                        .resKeys("CP_ForwardMsgDate")
                        .texts("Show forwarded message date")
                        .hint("Cherrygram > Messages & Profiles")
                        .build())
                .build());

        NativeFeatureTarget cgSwipeNext = NativeFeatureTarget.fragment(chats)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "swipeToNext")
                .texts("Disable transition to the next channel", "Disable swipe to next")
                .hint("Cherrygram > Chats")
                .nativeConfig(NativeConfigBinding.cherrygramDelegate(NativeMappingKeys.CG_DISABLE_SWIPE_TO_NEXT))
                .build();
        putAll(c, cgSwipeNext, Keys.DisableNextChannel, Keys.DisableNextTopic);

        put(c, Keys.DisableHapticFeedback, NativeFeatureTarget.fragment(chats)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "vibration")
                .resKeys("CP_DisableVibration")
                .texts("Disable vibration")
                .hint("Cherrygram > Chats")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "CP_DisableVibration", false))
                .build());

        put(c, Keys.DisablePredictiveBack, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.CHERRYGRAM_SLUG, "predictiveBack")
                .resKeys("CG_PredictiveBackAnimation")
                .texts("Predictive-Back navigation")
                .hint("Cherrygram > General")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "CG_PredictiveBack", true).inverted())
                .build());
    }

    // =========================================================================
    // 2. ExteraGram (com.exteragram.messenger) & shared base for AyuGram
    // =========================================================================
    private static void registerExteraGram() {
        registerExteraBase(ClientManager.Client.ExteraGram, "exteraGram");
    }

    private static void registerExteraBase(ClientManager.Client c, String label) {
        final String general = "com.exteragram.messenger.preferences.GeneralPreferencesActivity";
        final String chats = "com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity";
        final String appearance = "com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity";
        final String nav = "com.exteragram.messenger.preferences.appearance.AppNavigationPreferencesActivity";

        put(c, Keys.HidePhone, extera("hidePhoneNumber", general,
                "HidePhoneNumber", "Hide Phone Number", label + " > General",
                exteraBool("getHidePhoneNumber", "setHidePhoneNumber")));

        NativeFeatureTarget exteraStories = extera("hideStories", appearance,
                "HideStories", "Hide Stories", label + " > Appearance",
                exteraBool("getHideStories", "setHideStories"));
        putAll(c, exteraStories,
                Keys.HideStoriesChatList,
                Keys.HideStoriesRings,
                Keys.HideStoriesProfile,
                Keys.DisableStoriesPosting);

        put(c, Keys.DownloadSpeed, extera("downloadSpeedBoost", general,
                "DownloadSpeedBoost", "Download Speed Boost", label + " > General",
                NativeConfigBinding.staticIntDisable(EXTERA_CONFIG, "getDownloadSpeedBoost", "setDownloadSpeedBoost", 0)));

        put(c, Keys.UploadSpeed, extera("uploadSpeedBoost", general,
                "UploadSpeedBoost", "Upload Speed Boost", label + " > General",
                exteraBool("getUploadSpeedBoost", "setUploadSpeedBoost")));

        put(c, Keys.HideNewChatButton, extera("hideFloatingButton", appearance,
                "HideFloatingButton", "Hide Floating Button", label + " > Appearance",
                exteraBool("getHideFloatingButton", "setHideFloatingButton")));

        put(c, Keys.ShowUserID, extera("showIdAndDc", general,
                "ShowIdAndDc", "Show ID and DC", label + " > General",
                NativeConfigBinding.staticIntDisable(EXTERA_CONFIG, "getShowIdAndDc", "setShowIdAndDc", 0)));

        put(c, Keys.DisableNumberRounding, extera("disableNumberRounding", general,
                "DisableNumberRounding", "Disable Number Rounding", label + " > General",
                exteraBool("getDisableNumberRounding", "setDisableNumberRounding")));

        put(c, Keys.FilterZalgoText, extera("filterZalgo", general,
                "FilterZalgo", "Filter \"Zalgo\"", label + " > General",
                exteraBool("getFilterZalgo", "setFilterZalgo")));

        put(c, Keys.DisableNextChannel, extera("quickTransitions", chats,
                "QuickTransitions", "Quick Swipe Transition", label + " > Chats",
                exteraBool("getQuickTransitionForChannels", "setQuickTransitionForChannels").inverted()));

        put(c, Keys.DisableNextTopic, extera("quickTransitions", chats,
                "QuickTransitions", "Quick Swipe Transition", label + " > Chats",
                exteraBool("getQuickTransitionForTopics", "setQuickTransitionForTopics").inverted()));

        put(c, Keys.DisableHapticFeedback, extera("inAppVibration", general,
                "InAppVibration", "In-App Vibration", label + " > General",
                exteraBool("getInAppVibration", "setInAppVibration").inverted()));

        put(c, Keys.DisablePredictiveBack, extera("predictiveBackAnimation", nav,
                "PredictiveBackIntensity", "Predictive Back Intensity", label + " > Appearance > Navigation"));

        put(c, Keys.StoragePath, extera("customSavePath", general,
                "CustomSavePath", "Custom Save Folder", label + " > General"));

        put(c, Keys.PlaybackDefaultVideoQuality, extera("preferOriginalQuality", chats,
                "PreferOriginalQuality", "Prefer Original Quality", label + " > Chats",
                exteraBool("getPreferOriginalQuality", "setPreferOriginalQuality")));
    }

    private static NativeConfigBinding exteraBool(String getter, String setter) {
        return NativeConfigBinding.staticAccessor(EXTERA_CONFIG, getter, setter);
    }

    private static NativeFeatureTarget extera(
            String alias, String fallbackFragment, String resKey, String fallbackText, String hint) {
        return extera(alias, fallbackFragment, resKey, fallbackText, hint, null);
    }

    private static NativeFeatureTarget extera(
            String alias, String fallbackFragment, String resKey, String fallbackText,
            String hint, NativeConfigBinding binding) {
        NativeFeatureTarget directFallback = NativeFeatureTarget.fragment(fallbackFragment)
                .resKeys(resKey)
                .texts(fallbackText)
                .hint(hint)
                .nativeConfig(binding)
                .build();
        return NativeFeatureTarget.exteraRegistry(alias)
                .resKeys(resKey)
                .texts(fallbackText)
                .hint(hint)
                .fallback(directFallback)
                .nativeConfig(binding)
                .build();
    }

    // =========================================================================
    // 3. Nagram (xyz.nextalone.nagram)
    // =========================================================================
    private static NativeFeatureTarget nagramGhost(
            String prefKey, String cacheKey, boolean inverted, String[] resKeys, String... texts) {
        NativeConfigBinding binding = NativeConfigBinding.sharedPrefsBool("nkmrcfg", prefKey, true)
                .withStaticCache(cacheKey);
        if (inverted) {
            binding = binding.inverted();
        }
        return NativeFeatureTarget.fragment("tw.nekomimi.nekogram.settings.GhostModeActivity")
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, prefKey)
                .resKeys(resKeys)
                .texts(texts)
                .hint("Nagram > Experimental > Ghost Mode")
                .nativeConfig(binding)
                .build();
    }

    private static NativeFeatureTarget nagramNeko(
            String fragment, String key, String text, String hint) {
        return nekoRow(fragment, key, text, hint, NEKO_CONFIG);
    }

    private static NativeFeatureTarget nagramNa(
            String fragment, String key, String text, String hint) {
        return nekoRow(fragment, key, text, hint, NA_CONFIG);
    }

    private static NativeFeatureTarget nekoRow(
            String fragment, String key, String text, String hint, String configClass) {
        return NativeFeatureTarget.fragment(fragment)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, key)
                .resKeys(key)
                .texts(text)
                .hint(hint)
                .nativeConfig(NativeConfigBinding.nekoConfigItem(configClass, key))
                .build();
    }

    private static void registerNagram() {
        final ClientManager.Client c = ClientManager.Client.Nagram;
        final String general = "tw.nekomimi.nekogram.settings.NekoGeneralSettingsActivity";
        final String chat = "tw.nekomimi.nekogram.settings.NekoChatSettingsActivity";
        final String experimental = "tw.nekomimi.nekogram.settings.NekoExperimentalSettingsActivity";
        final String homeLayout = "tw.nekomimi.nekogram.settings.HomeLayoutSettingsActivity";

        putAll(c, nagramGhost(
                "sendReadMessagePackets",
                NativeMappingKeys.NAGRAM_SEND_READ_MESSAGE_PACKETS,
                true,
                new String[]{"DontReadMessages"},
                "Do Not Mark Messages as Read"),
                Keys.HideSeenPrivateChat, Keys.HideSeenGroups, Keys.HideSeenChannel);

        put(c, Keys.MarkReadAfterSend, nagramGhost(
                "markReadAfterSend",
                NativeMappingKeys.NAGRAM_MARK_READ_AFTER_SEND,
                false,
                new String[]{"MarkReadAfterAction"},
                "Mark as read after action"));

        putAll(c, nagramGhost(
                "sendUploadProgress",
                NativeMappingKeys.NAGRAM_SEND_UPLOAD_PROGRESS,
                true,
                new String[]{"DontSendUploadProgress"},
                "Disable Typing Indicator"),
                Keys.HideTyping, Keys.HideTypingText, Keys.HideTypingRecording, Keys.HideTypingMedia);

        put(c, Keys.HideStoryView, nagramGhost(
                "sendReadStoryPackets",
                NativeMappingKeys.NAGRAM_SEND_READ_STORY_PACKETS,
                true,
                new String[]{"DontReadStories"},
                "Do Not Mark Stories as Read"));

        putAll(c, nagramGhost(
                "sendOnlinePackets",
                NativeMappingKeys.NAGRAM_SEND_ONLINE_PACKETS,
                true,
                new String[]{"DontSendOnlinePackets"},
                "Disable Online Status"),
                Keys.HideOnline, Keys.HideOnlineStatus, Keys.HideOnlineAfterAction,
                Keys.HideOnlineReadBadges, Keys.HideOnlineSavedMessages);

        put(c, Keys.HidePhone, nagramNeko(general, "HidePhone", "Hide my phone number", "Nagram > General"));

        putAll(c, nagramNa(experimental, "DisableStories", "Disable Stories", "Nagram > Experimental"),
                Keys.HideStoriesChatList,
                Keys.HideStoriesRings,
                Keys.HideStoriesProfile,
                Keys.DisableStoriesPosting);

        put(c, Keys.ShowMessageID, nagramNa(chat, "ShowMessageID", "Show message ID", "Nagram > Chats"));

        putAll(c, nagramNeko(experimental, "enhancedFileLoader",
                "Enhance Upload and Download speed", "Nagram > Experimental"),
                Keys.DownloadSpeed, Keys.UploadSpeed);

        put(c, Keys.HideNewChatButton, NativeFeatureTarget.fragment(homeLayout)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "DisableDialogsFloatingButton")
                .resKeys("DisableDialogsFloatingButton")
                .texts("Disable Dialogs Floating Button")
                .hint("Nagram > Home Layout")
                .nativeConfig(NativeConfigBinding.nekoConfigItem(NA_CONFIG, "DisableDialogsFloatingButton"))
                .build());

        put(c, Keys.HideProxySponsor, nagramNeko(experimental, "HideProxySponsorChannel",
                "Hide proxy sponsor channel", "Nagram > Experimental"));

        put(c, Keys.HideSponsoredAds, nagramNeko(experimental, "hideSponsoredMessage",
                "Hide Sponsored Messages", "Nagram > Experimental"));

        put(c, Keys.LocalPremium, nagramNeko(experimental, "localPremium",
                "Local Premium", "Nagram > Experimental"));

        put(c, Keys.MessageFilters, NativeFeatureTarget.fragment(experimental)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "RegexFilters")
                .resKeys("RegexFilters")
                .texts("Message Filters")
                .hint("Nagram > Experimental")
                .nativeConfig(NativeConfigBinding.nekoConfigItem(NA_CONFIG, "RegexFilters"))
                .build());

        put(c, Keys.ShowUserID, nagramNeko(general, "ShowIdAndDc",
                "Show ID / DC in Profile", "Nagram > General"));

        put(c, Keys.DisableNumberRounding, nagramNeko(general, "DisableNumberRounding",
                "Disable number rounding", "Nagram > General"));

        put(c, Keys.FilterZalgoText, nagramNa(chat, "ZalgoFilter",
                "Zalgo Filter", "Nagram > Chats"));

        put(c, Keys.AlwaysShowDownloads, NativeFeatureTarget.fragment(homeLayout)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "HomeLayoutDownloadButton")
                .resKeys("HomeLayoutDownloadButton")
                .texts("Downloads Button")
                .hint("Nagram > Home Layout")
                .build());

        put(c, Keys.AlwaysShowProxy, NativeFeatureTarget.fragment(homeLayout)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "HomeLayoutTopProxyButton")
                .resKeys("HomeLayoutTopProxyButton")
                .texts("Proxy Button")
                .hint("Nagram > Home Layout")
                .build());

        put(c, Keys.BottomBarTabs, NativeFeatureTarget.fragment(homeLayout)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "HomeLayoutBottomVisibility")
                .resKeys("HomeLayoutBottomVisibility")
                .texts("Bottom Buttons")
                .hint("Nagram > Home Layout")
                .build());

        putAll(c, nagramNeko(chat, "disableSwipeToNextChannel",
                "Disable swipe to next channel", "Nagram > Chats"),
                Keys.DisableNextChannel, Keys.DisableNextTopic);

        put(c, Keys.RevealSpoilers, nagramNeko(chat, "showSpoilersDirectly",
                "Display Spoiler Messages Directly", "Nagram > Chats"));

        put(c, Keys.DisableHapticFeedback, nagramNeko(chat, "DisableVibration",
                "Disable vibration", "Nagram > Chats"));

        put(c, Keys.DisablePredictiveBack, nagramNa(general, "DisablePredictiveBackAnimation",
                "Disable Predictive Back Animation", "Nagram > General"));

        put(c, Keys.BypassClientRestrictions, nagramNeko(experimental, "ignoreContentRestrictions",
                "Ignore content restrictions", "Nagram > Experimental"));

        put(c, Keys.UnlimitedPinnedChats, nagramNeko(experimental, "UnlimitedPinnedDialogs",
                "Unlimited Pinned Dialogs", "Nagram > Experimental"));

        put(c, Keys.StoragePath, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "customSavePath")
                .resKeys("customSavePath")
                .texts("Custom Save Path")
                .hint("Nagram > General")
                .build());

        put(c, Keys.ProxyPauseOnVpn, nagramNa(general, "DisableProxyWhenVpnEnabled",
                "Disable Proxy When VPN Enabled", "Nagram > General"));

        put(c, Keys.PlaybackDefaultVideoQuality, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "DefaultHlsVideoQuality")
                .resKeys("DefaultHlsVideoQuality")
                .texts("Default HLS Video Quality")
                .hint("Nagram > General")
                .build());
    }

    // =========================================================================
    // 4. NagramXF (fork.risin42.nagramx) & Hihigram (app.hihigram.messenger)
    // =========================================================================
    private static NativeFeatureTarget nxfGhost(
            String clientLabel, String scrollKey, String getter, String setter, boolean inverted,
            String[] resKeys, String... texts) {
        NativeConfigBinding binding = NativeConfigBinding.accountStaticAccessor(
                AYU_GHOST_CONFIG, getter, setter);
        if (inverted) {
            binding = binding.inverted();
        }
        return NativeFeatureTarget.fragment("tw.nekomimi.nekogram.settings.GhostModeActivity")
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, scrollKey)
                .resKeys(resKeys)
                .texts(texts)
                .hint(clientLabel + " > Ghost Mode")
                .nativeConfig(binding)
                .build();
    }

    private static void registerNagramXF() {
        registerNagramXFBase(ClientManager.Client.NagramXF, "Nagram XF");
    }

    private static void registerHihigram() {
        final ClientManager.Client c = ClientManager.Client.Hihigram;
        final String experimental = "tw.nekomimi.nekogram.settings.NekoExperimentalSettingsActivity";
        registerNagramXFBase(c, "Hihigram");

        // Hihigram replaced legacy enhancedFileLoader/uploadBoost booleans with int speed boost levels.
        put(c, Keys.DownloadSpeed, NativeFeatureTarget.fragment(experimental)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "downloadSpeedBoost")
                .resKeys("downloadSpeedBoost")
                .texts("Download Speed Boost")
                .hint("Hihigram > Experimental")
                .nativeConfig(NativeConfigBinding.nekoConfigIntDisable(NEKO_CONFIG, "downloadSpeedBoost", 0))
                .build());

        put(c, Keys.UploadSpeed, NativeFeatureTarget.fragment(experimental)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "uploadSpeedBoost")
                .resKeys("uploadSpeedBoost")
                .texts("Upload Speed Boost")
                .hint("Hihigram > Experimental")
                .nativeConfig(NativeConfigBinding.nekoConfigIntDisable(NEKO_CONFIG, "uploadSpeedBoost", 0))
                .build());
    }

    private static void registerNagramXFBase(ClientManager.Client c, String label) {
        final String general = "tw.nekomimi.nekogram.settings.NekoGeneralSettingsActivity";
        final String chat = "tw.nekomimi.nekogram.settings.NekoChatSettingsActivity";
        final String experimental = "tw.nekomimi.nekogram.settings.NekoExperimentalSettingsActivity";
        final String appearance = "tw.nekomimi.nekogram.settings.NekoAppearanceSettingsActivity";
        final String ayuSpy = "tw.nekomimi.nekogram.settings.NekoAyuSpySettingsActivity";
        final String ayuMoments = "tw.nekomimi.nekogram.settings.NekoAyuMomentsSettingsActivity";
        final String mainTabs = "tw.nekomimi.nekogram.settings.MainTabsCustomizeActivity";
        final String about = "tw.nekomimi.nekogram.settings.NekoAboutActivity";

        putAll(c, nxfGhost(label, "inv_sendReadMessagePackets",
                "isSendReadMessagePackets", "setSendReadMessagePackets", true,
                new String[]{"DontSendReadMessagePackets"}, "Don't Read Messages"),
                Keys.HideSeenPrivateChat, Keys.HideSeenGroups, Keys.HideSeenChannel);

        put(c, Keys.MarkReadAfterSend, nxfGhost(label, "MarkReadAfterSend",
                "isMarkReadAfterSend", "setMarkReadAfterSend", false,
                new String[]{"MarkReadAfterSend"}, "Read on Interact"));

        putAll(c, nxfGhost(label, "inv_sendUploadProgress",
                "isSendUploadProgress", "setSendUploadProgress", true,
                new String[]{"DontSendUploadProgress"}, "Don't Send Typing"),
                Keys.HideTyping, Keys.HideTypingText, Keys.HideTypingRecording, Keys.HideTypingMedia);

        put(c, Keys.HideStoryView, nxfGhost(label, "inv_sendReadStoriesPackets",
                "isSendReadStoriesPackets", "setSendReadStoriesPackets", true,
                new String[]{"DontReadStoriesPackets"}, "Don't Read Stories"));

        putAll(c, nxfGhost(label, "inv_sendOnlinePackets",
                "isSendOnlinePackets", "setSendOnlinePackets", true,
                new String[]{"DontSendOnlinePackets", "SendOfflinePacketAfterOnline"},
                "Don't Send Online", "Go Offline Automatically"),
                Keys.HideOnline, Keys.HideOnlineStatus, Keys.HideOnlineAfterAction,
                Keys.HideOnlineReadBadges, Keys.HideOnlineSavedMessages);

        put(c, Keys.HidePhone, nagramNeko(general, "HidePhone",
                "Hide Phone Number", label + " > General"));

        putAll(c, nagramNa(experimental, "DisableStories",
                "Disable Stories", label + " > Experimental"),
                Keys.HideStoriesChatList,
                Keys.HideStoriesRings,
                Keys.HideStoriesProfile,
                Keys.DisableStoriesPosting);

        putAll(c, nagramNa(ayuSpy, "EnableSaveDeletedMessages",
                "Save Deleted Messages", label + " > AyuSpy"),
                Keys.DeletedMessages,
                Keys.ShowDeletedPrivate,
                Keys.ShowDeletedGroups,
                Keys.ShowDeletedChannels);

        put(c, Keys.EditHistory, nagramNa(ayuSpy, "EnableSaveEditsHistory",
                "Save Edits History", label + " > AyuSpy"));

        put(c, Keys.MessageFilters, NativeFeatureTarget.fragment("tw.nekomimi.nekogram.filters.RegexFiltersSettingActivity")
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "RegexFilters")
                .resKeys("RegexFilters", "RegexFiltersEnabled")
                .texts("Regex Filters", "Message Filters")
                .hint(label + " > AyuMoments > Regex Filters")
                .nativeConfig(NativeConfigBinding.nekoConfigItem(NA_CONFIG, "RegexFilters"))
                .build());

        put(c, Keys.ShowMessageID, nagramNa(chat, "ShowMessageID",
                "Show Message ID", label + " > Chats"));

        put(c, Keys.DownloadSpeed, nagramNeko(experimental, "enhancedFileLoader",
                "Download Speed Boost", label + " > Experimental"));

        put(c, Keys.UploadSpeed, nagramNeko(experimental, "uploadBoost",
                "Upload Speed Boost", label + " > Experimental"));

        NativeFeatureTarget nxfTabs = NativeFeatureTarget.fragment(mainTabs)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "MainTabsDisplayMode")
                .resKeys("MainTabsDisplayMode", "MainTabsCustomize")
                .texts("Bottom Bar Display Mode", "Customize Bottom Tabs")
                .hint(label + " > Customize Bottom Tabs")
                .build();
        put(c, Keys.BottomBarTabs, nxfTabs);

        put(c, Keys.HideNewChatButton, nagramNa(appearance, "DisableDialogsFloatingButton",
                "Hide Floating Button", label + " > Appearance"));

        put(c, Keys.HideSponsoredAds, nagramNeko(ayuMoments, "DisableAds",
                "Disable ads", label + " > AyuMoments"));

        put(c, Keys.ShowUserID, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "ShowIdAndDc")
                .resKeys("ShowIdAndDc")
                .texts("Show ID / DC in Profile")
                .hint(label + " > General")
                .nativeConfig(NativeConfigBinding.nekoConfigIntDisable(NA_CONFIG, "IdDcType", 0))
                .build());

        put(c, Keys.DisableNumberRounding, nagramNeko(general, "DisableNumberRounding",
                "Disable Number Rounding", label + " > General"));

        put(c, Keys.FilterZalgoText, nagramNa(chat, "ZalgoFilter",
                "Zalgo Filter", label + " > Chats"));

        put(c, Keys.AlwaysShowDownloads, nagramNa(appearance, "AlwaysShowDownloadIcon",
                "Always Show Download Icon", label + " > Appearance"));

        put(c, Keys.LocalPremium, nagramNeko(ayuMoments, "localPremium",
                "Local Premium", label + " > AyuMoments"));

        putAll(c, nagramNeko(chat, "disableSwipeToNextChannel",
                "Disable Swipe to Next Channel", label + " > Chats"),
                Keys.DisableNextChannel, Keys.DisableNextTopic);

        put(c, Keys.HideUpdateApp, NativeFeatureTarget.fragment(about)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "AutoUpdateChannel")
                .resKeys("AutoUpdateChannel")
                .texts("Auto Update Channel")
                .hint(label + " > About")
                .build());

        put(c, Keys.RevealSpoilers, nagramNeko(chat, "showSpoilersDirectly",
                "Display Spoiler Messages Directly", label + " > Chats"));

        put(c, Keys.DisableHapticFeedback, nagramNeko(chat, "DisableVibration",
                "Disable Vibration", label + " > Chats"));

        put(c, Keys.UnlimitedPinnedChats, nagramNeko(experimental, "UnlimitedPinnedDialogs",
                "Unlimited Pinned Dialogs", label + " > Experimental"));

        put(c, Keys.StoragePath, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "customSavePath")
                .resKeys("customSavePath")
                .texts("Custom Save Path")
                .hint(label + " > General")
                .build());

        put(c, Keys.ObservedLastSeen, nagramNa(ayuSpy, "SaveLocalLastSeen",
                "Save Last Seen Date", label + " > AyuSpy"));

        put(c, Keys.ShowOutgoingReadTime, nagramNa(ayuSpy, "SaveReadDate",
                "Save read receipts", label + " > AyuSpy"));

        put(c, Keys.ProxyPauseOnVpn, nagramNa(general, "DisableProxyWhenVpnEnabled",
                "Disable Proxy When VPN Enabled", label + " > General"));

        put(c, Keys.PlaybackDefaultVideoQuality, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "DefaultHlsVideoQuality")
                .resKeys("DefaultHlsVideoQuality")
                .texts("Default HLS Video Quality")
                .hint(label + " > General")
                .build());
    }

    // =========================================================================
    // 5. Nekogram (tw.nekomimi.nekogram)
    // =========================================================================
    private static void registerNekogram() {
        final ClientManager.Client c = ClientManager.Client.Nekogram;
        final String general = "tw.nekomimi.nekogram.settings.NekoGeneralSettingsActivity";
        final String appearance = "tw.nekomimi.nekogram.settings.NekoAppearanceSettingsActivity";
        final String chat = "tw.nekomimi.nekogram.settings.NekoChatSettingsActivity";
        final String experimental = "tw.nekomimi.nekogram.settings.NekoExperimentalSettingsActivity";

        put(c, Keys.ShowUserID, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "idType")
                .resKeys("IdType")
                .texts("Chat ID in profile", "ID Type", "Show ID and DC")
                .hint("Nekogram > General")
                .nativeConfig(NativeConfigBinding.sharedPrefsIntDisable("nekoconfig", "idType", 1, 0)
                        .withStaticCache(NativeMappingKeys.NEKO_ID_TYPE))
                .build());

        put(c, Keys.DisableNumberRounding, NativeFeatureTarget.fragment(appearance)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "disableNumberRounding")
                .resKeys("DisableNumberRounding")
                .texts("Disable number rounding")
                .hint("Nekogram > Appearance")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("nekoconfig", "disableNumberRounding", false)
                        .withStaticCache(NativeMappingKeys.NEKO_DISABLE_NUMBER_ROUNDING))
                .build());

        put(c, Keys.HideStoriesChatList, NativeFeatureTarget.fragment(appearance)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "hideStories")
                .resKeys("HideStories")
                .texts("Hide Stories")
                .hint("Nekogram > Appearance")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("nekoconfig", "hideStories", false)
                        .withStaticCache(NativeMappingKeys.NEKO_HIDE_STORIES))
                .build());

        put(c, Keys.BottomBarTabs, NativeFeatureTarget.fragment(appearance)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "hideBottomNavigationBar")
                .resKeys("HideBottomNavigationBar")
                .texts("Hide bottom navigation bar")
                .hint("Nekogram > Appearance")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("nekoconfig", "hideBottomNavigationBar", false)
                        .withStaticCache(NativeMappingKeys.NEKO_HIDE_BOTTOM_NAV))
                .build());

        put(c, Keys.DisablePredictiveBack, NativeFeatureTarget.fragment(appearance)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "predictiveBackAnimation")
                .resKeys("PredictiveBackAnimation")
                .texts("Predictive back animation")
                .hint("Nekogram > Appearance")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("nekoconfig", "predictiveBackAnimation", true)
                        .inverted()
                        .withStaticCache(NativeMappingKeys.NEKO_PREDICTIVE_BACK))
                .build());

        put(c, Keys.DownloadSpeed, NativeFeatureTarget.fragment(experimental)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "downloadSpeedBoost")
                .resKeys("DownloadSpeedBoost")
                .texts("Download speed boost")
                .hint("Nekogram > Experimental")
                .nativeConfig(NativeConfigBinding.sharedPrefsIntDisable("nekoconfig", "downloadSpeedBoost2", 0, 0)
                        .withStaticCache(NativeMappingKeys.NEKO_DOWNLOAD_SPEED_BOOST))
                .build());

        put(c, Keys.BypassClientRestrictions, NativeFeatureTarget.fragment(experimental)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "contentRestriction")
                .resKeys("IgnoreContentRestriction")
                .texts("Ignore content restriction")
                .hint("Nekogram > Experimental")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("nekoconfig", "ignoreContentRestriction", false)
                        .withStaticCache(NativeMappingKeys.NEKO_IGNORE_CONTENT_RESTRICTION))
                .build());

        NativeFeatureTarget nekoJumpNext = NativeFeatureTarget.fragment(chat)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "disableJumpToNext")
                .resKeys("DisableJumpToNextChannel")
                .texts("Disable \"Jump to Next Channel\"", "Disable Jump to Next Channel")
                .hint("Nekogram > Chats")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("nekoconfig", "disableJumpToNextChannel", false)
                        .withStaticCache(NativeMappingKeys.NEKO_DISABLE_JUMP_TO_NEXT_CHANNEL))
                .build();
        putAll(c, nekoJumpNext, Keys.DisableNextChannel, Keys.DisableNextTopic);

        put(c, Keys.PlaybackDefaultVideoQuality, NativeFeatureTarget.fragment(chat)
                .nativeScroll(NativeScrollMode.NEKOGRAM_SCROLL_TO_ROW, "preferOriginalQuality")
                .resKeys("PreferOriginalQuality")
                .texts("Prefer original quality")
                .hint("Nekogram > Chats")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("nekoconfig", "preferOriginalQuality", false))
                .build());
    }

    // =========================================================================
    // 6. Momogram (momo.gram)
    // =========================================================================
    private static NativeFeatureTarget momoItem(
            String fragment, String configKey, String text, String hint) {
        return momoItem(fragment, configKey, configKey, text, hint, false);
    }

    private static NativeFeatureTarget momoItem(
            String fragment, String configKey, String resKey, String text, String hint, boolean inverted) {
        NativeConfigBinding binding = NativeConfigBinding.nekoConfigItem(MOMO_CONFIG, configKey);
        if (inverted) {
            binding = binding.inverted();
        }
        return NativeFeatureTarget.fragment(fragment)
                .nativeScroll(NativeScrollMode.MOMO_SET_SCROLL_TO, configKey)
                .resKeys(resKey)
                .texts(text)
                .hint(hint)
                .nativeConfig(binding)
                .build();
    }

    private static void registerMomogram() {
        final ClientManager.Client c = ClientManager.Client.Momogram;
        final String chat = "moe.hx030.momogram.settings.MomoChatSettingsActivity";
        final String appearance = "moe.hx030.momogram.settings.MomoAppearanceSettingsActivity";
        final String general = "moe.hx030.momogram.settings.MomoGeneralSettingsActivity";
        final String experimental = "moe.hx030.momogram.settings.MomoExperimentalSettingsActivity";

        NativeFeatureTarget momoSwipeNext = momoItem(chat, "disableSwipeToNextChannel",
                "Disable swipe to next channel", "Momogram > Chats");
        putAll(c, momoSwipeNext, Keys.DisableNextChannel, Keys.DisableNextTopic);

        put(c, Keys.HideStoryView, momoItem(chat, "DisableSendReadStories",
                "Disable Send Read Stories", "Momogram > Chats"));

        putAll(c, momoItem(chat, "DisableStories",
                "Disable Stories", "Momogram > Chats"),
                Keys.HideStoriesChatList, Keys.HideStoriesRings, Keys.DisableStoriesPosting);

        put(c, Keys.MessageFilters, NativeFeatureTarget.fragment(chat)
                .nativeScroll(NativeScrollMode.MOMO_SET_SCROLL_TO, "HideMessageRegex")
                .resKeys("HideMessageRegex")
                .texts("Hide messages with regex")
                .hint("Momogram > Chats")
                .build());

        put(c, Keys.RevealSpoilers, momoItem(chat, "showSpoilersDirectly",
                "DisplaySpoilerMsgDirectly", "Display Spoiler messages directly", "Momogram > Chats", false));

        put(c, Keys.DisableHapticFeedback, momoItem(chat, "DisableVibration",
                "Disable Vibration", "Momogram > Chats"));

        put(c, Keys.PlaybackDefaultVideoQuality, momoItem(chat, "ChooseBestVideoQualityByDefault",
                "Choose best video quality by default", "Momogram > Chats"));

        put(c, Keys.HidePhone, momoItem(appearance, "HidePhone",
                "Hide my phone number", "Momogram > Appearance"));

        put(c, Keys.HideNewChatButton, momoItem(appearance, "hideFAB",
                "Hide floating buttons in chat list", "Momogram > Appearance"));

        put(c, Keys.ShowUserID, momoItem(appearance, "ShowIdAndDc",
                "Show ID / DC in profile", "Momogram > Appearance"));

        put(c, Keys.ShowForwardedDate, momoItem(appearance, "AppendOriginalTimestamp",
                "Append original timestamp for forwarded messages", "Momogram > Appearance"));

        put(c, Keys.BottomBarTabs, momoItem(appearance, "HideBottomNavTabs",
                "Hide bottom navigation tabs", "Momogram > Appearance"));

        put(c, Keys.DisableNumberRounding, NativeFeatureTarget.fragment(appearance)
                .nativeScroll(NativeScrollMode.MOMO_SET_SCROLL_TO, "NumberRounding")
                .resKeys("NumRounding")
                .texts("Number rounding")
                .hint("Momogram > Appearance")
                .nativeConfig(NativeConfigBinding.nekoConfigIntDisable(MOMO_CONFIG, "NumberRounding", 0))
                .build());

        put(c, Keys.HideProxySponsor, momoItem(general, "HideProxySponsorChannel",
                "Hide proxy sponsor channel", "Momogram > General"));

        put(c, Keys.HideSponsoredAds, momoItem(general, "hideSponsoredMessage",
                "Hide sponsored messages", "Momogram > General"));

        put(c, Keys.AlwaysShowDownloads, momoItem(general, "AlwaysShowDownloads",
                "Always show downloads button", "Momogram > General"));

        put(c, Keys.AlwaysShowProxy, momoItem(general, "HideProxyByDefault",
                "HideProxyByDefault", "Hide proxy settings by default", "Momogram > General", true));

        put(c, Keys.HideUpdateApp, momoItem(general, "AutoCheckUpdate",
                "AutoCheckUpdate", "Check for updates automatically", "Momogram > General", true));

        put(c, Keys.StoragePath, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.MOMO_SET_SCROLL_TO, "customSavePath")
                .resKeys("customSavePath")
                .texts("Custom Storage Path")
                .hint("Momogram > General")
                .build());

        put(c, Keys.DownloadSpeed, momoItem(experimental, "enhancedFileLoader",
                "Enhance Download speed", "Momogram > Experimental"));

        put(c, Keys.UnlimitedPinnedChats, momoItem(experimental, "UnlimitedPinnedDialogs",
                "Unlimited Pinned Dialogs", "Momogram > Experimental"));
    }

    // =========================================================================
    // 7. Forkgram (org.forkgram.messenger, org.forkclient.messenger.beta, org.forkgram.classic)
    // =========================================================================
    private static void registerForkgramFamily() {
        final String forkSettings = "org.forkgram.messenger.ForkSettingsActivity";
        Map<String, NativeFeatureTarget> shared = new HashMap<>();

        shared.put(Keys.HidePhone, NativeFeatureTarget.fragment(forkSettings)
                .resKeys("HideSensitivePhone", "HideSensitiveData")
                .texts("Hide Phone Number", "Hide Sensitive Data")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "hideSensitivePhone", true)
                        .withGate("hideSensitiveData", false))
                .build());

        NativeFeatureTarget forkSlideNext = NativeFeatureTarget.fragment(forkSettings)
                .resKeys("DisableSlideToNextChannel")
                .texts("Disable slide to next channel")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "disableSlideToNextChannel", false))
                .build();
        shared.put(Keys.DisableNextChannel, forkSlideNext);
        shared.put(Keys.DisableNextTopic, forkSlideNext);

        shared.put(Keys.HideNewChatButton, NativeFeatureTarget.fragment(forkSettings)
                .resKeys("ShowNewMessageButton")
                .texts("Show New Message button")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "showNewMessageButton", false).inverted())
                .build());

        shared.put(Keys.HidePremiumClutter, NativeFeatureTarget.fragment(forkSettings)
                .resKeys("LockPremium")
                .texts("Lock premium features")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "lockPremium", false))
                .build());

        shared.put(Keys.UnlimitedPinnedChats, NativeFeatureTarget.fragment(forkSettings)
                .resKeys("SyncPins")
                .texts("Sync Pinned Dialogs")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "syncPins", true).inverted())
                .build());

        shared.put(Keys.HidePromoBanners, NativeFeatureTarget.fragment(forkSettings)
                .resKeys("HideInAppHints")
                .texts("Hide in-app hint banners")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("mainconfig", "hideInAppHints", false))
                .build());

        shared.put(Keys.CustomDefaultFolder, NativeFeatureTarget.fragment(forkSettings)
                .resKeys("DefaultFolder")
                .texts("Default folder")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsIntDisable("mainconfig", "defaultFolderId", -1, -1))
                .build());

        shared.put(Keys.CustomAppTitle, NativeFeatureTarget.fragment(forkSettings)
                .texts("Custom title")
                .hint("Forkgram > Fork Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsStringClear("mainconfig", "forkCustomTitle"))
                .build());

        NativeFeatureTarget forkUpdateCheck = NativeFeatureTarget.fragment(forkSettings)
                .resKeys("UpdateCheckInterval")
                .texts("Update Check Interval")
                .hint("Forkgram > Fork Settings")
                .build();

        NativeFeatureTarget modernForkTabs = NativeFeatureTarget.fragment(forkSettings)
                .resKeys("HideContactsTab", "HideNewsTab")
                .texts("Hide Contacts tab", "Hide News tab")
                .hint("Forkgram > Fork Settings")
                .build();

        NativeFeatureTarget classicForkTabs = NativeFeatureTarget.fragment(forkSettings)
                .resKeys("ShowBottomTabs", "HideContactsTab", "HideNewsTab")
                .texts("Show bottom tabs", "Hide Contacts tab", "Hide News tab")
                .hint("Forkgram > Fork Settings")
                .build();

        Map<String, NativeFeatureTarget> modernFork = new HashMap<>(shared);
        modernFork.put(Keys.HideUpdateApp, forkUpdateCheck);
        modernFork.put(Keys.BottomBarTabs, modernForkTabs);

        Map<String, NativeFeatureTarget> classicFork = new HashMap<>(shared);
        classicFork.put(Keys.BottomBarTabs, classicForkTabs);

        registerShared(modernFork, ClientManager.Client.forkgram, ClientManager.Client.forkgramBeta);
        registerShared(classicFork, ClientManager.Client.ForkgramClassic);
    }

    // =========================================================================
    // 8. Telegraph (ir.ilmili.telegraph)
    // =========================================================================
    private static NativeFeatureTarget telegraphBool(
            String fragment, String[] rowFields, String[] texts, String hint,
            String prefKey, boolean defaultValue, String cacheKey, boolean inverted) {
        NativeConfigBinding binding = NativeConfigBinding.sharedPrefsBool("telegraph", prefKey, defaultValue)
                .withStaticCache(cacheKey);
        if (inverted) {
            binding = binding.inverted();
        }
        return NativeFeatureTarget.fragment(fragment)
                .rowFields(rowFields)
                .texts(texts)
                .hint(hint)
                .nativeConfig(binding)
                .build();
    }

    private static void registerTelegraph() {
        final ClientManager.Client c = ClientManager.Client.Telegraph;
        final String general = "org.telegram.ui.TelegraphSettingsGeneralActivity";
        final String dialogs = "org.telegram.ui.TelegraphSettingsDialogsActivity";
        final String chat = "org.telegram.ui.TelegraphSettingsChatActivity";

        put(c, Keys.DownloadSpeed, NativeFeatureTarget.fragment(general)
                .rowFields("boostDownloadSpeedSelectorRow", "boostDownloadSpeedHeaderRow")
                .texts("Boost Download Speed")
                .hint("Telegraph > General")
                .build());

        put(c, Keys.UploadSpeed, telegraphBool(general,
                new String[]{"boostUploadSpeedRow"}, new String[]{"Boost Upload Speed"},
                "Telegraph > General", "boost_upload_speed", false,
                NativeMappingKeys.TG_BOOST_UPLOAD_SPEED, false));

        put(c, Keys.HidePhone, telegraphBool(general,
                new String[]{"scratchNumberRow"}, new String[]{"Scratch phone number"},
                "Telegraph > General", "scratch_number", false,
                NativeMappingKeys.TG_SCRATCH_NUMBER, false));

        put(c, Keys.AlwaysShowProxy, NativeFeatureTarget.fragment(dialogs)
                .rowFields("mainPageIconsRow")
                .texts("Main page icons")
                .hint("Telegraph > Dialogs")
                .build());

        put(c, Keys.AlwaysShowDownloads, telegraphBool(dialogs,
                new String[]{"activeDownloadsButtonRow", "mainPageIconsRow"},
                new String[]{"Show active downloads button"},
                "Telegraph > Dialogs", "main_page_show_downloads", false,
                NativeMappingKeys.TG_MAIN_PAGE_SHOW_DOWNLOADS, false));

        put(c, Keys.HideStoriesChatList, telegraphBool(dialogs,
                new String[]{"showStoriesRow"},
                new String[]{"Show Stories", "Show stories in the title bar"},
                "Telegraph > Dialogs", "main_page_show_stories", true,
                NativeMappingKeys.TG_MAIN_PAGE_SHOW_STORIES, true));

        put(c, Keys.DisableNumberRounding, telegraphBool(chat,
                new String[]{"showShortMemberRow"}, new String[]{"Rounding members count"},
                "Telegraph > Chats", "show_short_member", false,
                NativeMappingKeys.TG_SHOW_SHORT_MEMBER, true));

        put(c, Keys.DisableNextChannel, telegraphBool(chat,
                new String[]{"jumpToNextChannelRow"}, new String[]{"Jump to next channel"},
                "Telegraph > Chats", "chat_jump_next_channel", true,
                NativeMappingKeys.TG_JUMP_NEXT_CHANNEL, true));
    }

    // =========================================================================
    // 9. iMe (iMe, iMeWeb)
    // =========================================================================
    private static void registerIMeFamily() {
        final String dataSettings = "org.telegram.ui.DataSettingsActivity";
        final String themeSettings = "org.telegram.ui.ThemeActivity";
        final String profile = "com.iMe.fork.ui.fragment.ProfileSettingsFragment";
        final String mainTabs = "com.iMe.fork.ui.fragment.MainTabsButtonsSettingsFragment";
        final String threeDots = "com.iMe.fork.ui.fragment.ThreeDotsMenuSettingsFragment";
        final String unreadNav = "com.iMe.fork.ui.fragment.UnreadDialogsNavigationSettingsFragment";
        Map<String, NativeFeatureTarget> map = new HashMap<>();

        map.put(Keys.ShowUserID, NativeFeatureTarget.fragment(profile)
                .resKeys("settings_tools_chat_profile_id_telegram")
                .texts("ID type")
                .hint("iMe > Tools > Profile")
                .nativeConfig(NativeConfigBinding.imeAccountEnumDisable(
                        ACCOUNT_INSTANCE, "getProfileSettings", "getProfileManager", "DISABLED"))
                .build());

        map.put(Keys.HidePhone, NativeFeatureTarget.fragment(profile)
                .resKeys("settings_tools_profile_show_data")
                .texts("Show data", "Phone number")
                .hint("iMe > Tools > Profile > Show data")
                .build());

        map.put(Keys.DownloadSpeed, NativeFeatureTarget.fragment(dataSettings)
                .rowFields("downloadBoostRow")
                .resKeys("data_settings_download_boost")
                .texts("Faster Downloads")
                .hint("iMe > Data and Storage")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("ime_app_prefs", "download_boost_enabled", true))
                .build());

        map.put(Keys.DisableNextChannel, NativeFeatureTarget.fragment(unreadNav)
                .resKeys("settings_interface_swipe_to_next_unread_dialog")
                .texts("Jump to the next chat")
                .hint("iMe > Tools > Chats > Jump to the next chat")
                .build());

        map.put(Keys.BottomBarTabs, NativeFeatureTarget.fragment(mainTabs)
                .resKeys("settings_main_tabs_show", "settings_main_tabs_buttons_header")
                .texts("Show tab bar", "Tab bar buttons")
                .hint("iMe > Tools > Tab bar buttons")
                .build());

        map.put(Keys.AlwaysShowProxy, NativeFeatureTarget.fragment(threeDots)
                .resKeys("settings_proxy_button_in_toolbar")
                .texts("Proxy button in 3 dots")
                .hint("iMe > Tools > Three dots menu")
                .build());

        map.put(Keys.DisableHapticFeedback, NativeFeatureTarget.fragment(themeSettings)
                .rowFields("vibrationRow")
                .resKeys("chat_settings_vibration")
                .texts("Vibration")
                .hint("iMe > Chat Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("ime_app_prefs", "vibration", true).inverted())
                .build());

        registerShared(map, ClientManager.Client.iMe, ClientManager.Client.iMeWeb);
    }

    // =========================================================================
    // 10. Mercurygram (it.belloworld.mercurygram)
    // =========================================================================
    private static void registerMercurygram() {
        final ClientManager.Client c = ClientManager.Client.Mercurygram;
        final String mgSettings = "it.belloworld.mercurygram.ui.MercurygramSettingsActivity";
        final String debugSettings = "it.belloworld.mercurygram.DebugSettingsActivity";

        put(c, Keys.HideStoriesChatList, NativeFeatureTarget.fragment(mgSettings)
                .rowFields("ID_HIDE_STORIES")
                .resKeys("MercurygramHideStories")
                .texts("Hide stories")
                .hint("Mercurygram > Mercurygram Settings")
                .nativeConfig(NativeConfigBinding.accountSharedPrefsBool(
                        "userconfing", "userconfig", "hideStories", false)
                        .withUserConfigField("mg", "hideStories"))
                .build());

        NativeFeatureTarget mgSavedHistory = NativeFeatureTarget.fragment(mgSettings)
                .rowFields("ID_SAVED_MESSAGES_HISTORY")
                .resKeys("MercurygramSavedMessagesHistory")
                .texts("Save deleted & edited messages")
                .hint("Mercurygram > Mercurygram Settings")
                .nativeConfig(NativeConfigBinding.accountSharedPrefsBool(
                        "userconfing", "userconfig", "savedMessagesHistory", false)
                        .withUserConfigField("mg", "savedMessagesHistory"))
                .build();
        putAll(c, mgSavedHistory,
                Keys.DeletedMessages,
                Keys.ShowDeletedPrivate,
                Keys.ShowDeletedGroups,
                Keys.ShowDeletedChannels,
                Keys.EditHistory);

        put(c, Keys.HideUpdateApp, NativeFeatureTarget.fragment(mgSettings)
                .rowFields("ID_DISABLE_AUTO_UPDATE")
                .resKeys("MercurygramDisableAutoUpdate")
                .texts("Disable in-app updater")
                .hint("Mercurygram > Mercurygram Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("userconfing", "mg_disableAutoUpdate", false)
                        .withStaticCache(NativeMappingKeys.MG_DISABLE_AUTO_UPDATE))
                .build());

        put(c, Keys.HidePremiumClutter, NativeFeatureTarget.fragment(mgSettings)
                .rowFields("ID_HIDE_PREMIUM_PROMO")
                .resKeys("MercurygramHidePremiumPromo")
                .texts("Hide Premium promo")
                .hint("Mercurygram > Mercurygram Settings")
                .nativeConfig(NativeConfigBinding.accountSharedPrefsBool(
                        "userconfing", "userconfig", "hidePremiumPromo", false)
                        .withUserConfigField("mg", "hidePremiumPromo"))
                .build());

        NativeFeatureTarget mgRemoveAds = NativeFeatureTarget.fragment(debugSettings)
                .texts("Remove Ads & Proxy Sponsor")
                .hint("Mercurygram > Debug Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("userconfing", "mg_removeAdsAndProxySponsor", false)
                        .withStaticCache(NativeMappingKeys.MG_REMOVE_ADS_AND_PROXY_SPONSOR))
                .build();
        putAll(c, mgRemoveAds, Keys.HideSponsoredAds, Keys.HideProxySponsor);
    }

    // =========================================================================
    // 11. entinyGram (ua.entaytion.entinygram)
    // =========================================================================
    private static NativeConfigBinding inuBool(String prefKey) {
        return NativeConfigBinding.inuConfigItem(INU_CONFIG, prefKey);
    }

    private static NativeFeatureTarget entiny(
            String slug, String hint, NativeConfigBinding binding) {
        return entiny(slug, ENTINY_SETTINGS_ROOT, hint, binding);
    }

    private static NativeFeatureTarget entiny(
            String slug, String fallbackFragment, String hint, NativeConfigBinding binding) {
        NativeFeatureTarget directFallback = NativeFeatureTarget.fragment(fallbackFragment)
                .hint(hint)
                .nativeConfig(binding)
                .build();
        return NativeFeatureTarget.entinyRegistry(slug)
                .hint(hint)
                .fallback(directFallback)
                .nativeConfig(binding)
                .build();
    }

    private static void registerEntinyGram() {
        final ClientManager.Client c = ClientManager.Client.EntinyGram;
        final String ghost = "desu.inugram.ui.settings.GhostModeSettingsActivity";
        final String antiDel = "desu.inugram.ui.settings.AntiDeletionSettingsActivity";
        final String msgDesign = "desu.inugram.ui.settings.MessageDesignSettingsActivity";
        final String regexFilters = "desu.inugram.ui.settings.RegexFilterSettingsActivity";
        final String about = "desu.inugram.ui.settings.AdditionalSettingsActivity";

        // Ghost Mode
        putAll(c, entiny("ghost-hide-read", ghost,
                "entinyGram > Privacy & Freedom > Ghost Mode",
                inuBool("ghost_hide_read").withGate("ghost_mode_enabled", false)),
                Keys.HideSeenPrivateChat, Keys.HideSeenGroups);
        put(c, Keys.HideSeenChannel, entiny("ghost-hide-post-views", ghost,
                "entinyGram > Privacy & Freedom > Ghost Mode",
                inuBool("ghost_hide_post_views").withGate("ghost_mode_enabled", false)));
        put(c, Keys.MarkReadAfterSend, entiny("ghost-read-on-send", ghost,
                "entinyGram > Privacy & Freedom > Ghost Mode",
                inuBool("ghost_read_on_send").withGate("ghost_mode_enabled", false)));
        putAll(c, entiny("ghost-hide-typing", ghost,
                "entinyGram > Privacy & Freedom > Ghost Mode",
                inuBool("ghost_hide_typing").withGate("ghost_mode_enabled", false)),
                Keys.HideTyping, Keys.HideTypingText, Keys.HideTypingRecording, Keys.HideTypingMedia);
        put(c, Keys.HideStoryView, entiny("ghost-hide-story-read", ghost,
                "entinyGram > Privacy & Freedom > Ghost Mode",
                inuBool("ghost_hide_story_read").withGate("ghost_mode_enabled", false)));
        putAll(c, entiny("ghost-presence-mode", ghost,
                "entinyGram > Privacy & Freedom > Ghost Mode",
                NativeConfigBinding.inuIntDisable(INU_CONFIG, "ghost_presence_mode", 0)
                        .withGate("ghost_mode_enabled", false)),
                Keys.HideOnline, Keys.HideOnlineStatus, Keys.HideOnlineAfterAction,
                Keys.HideOnlineReadBadges, Keys.HideOnlineSavedMessages);

        // Privacy
        put(c, Keys.HidePhone, entiny("streamer-mode",
                "entinyGram > Privacy & Freedom > Anonymity",
                inuBool("hide_my_phone_number")));

        // Stories (hide_profile_story_button only hides a single profile action button, not story posting)
        put(c, Keys.HideStoriesChatList, entiny("hide-stories",
                "entinyGram > Interface > Hide the Clutter",
                inuBool("hide_stories")));
        put(c, Keys.HideStoriesRings, entiny("hide-stories",
                "entinyGram > Interface > Hide the Clutter",
                inuBool("hide_story_avatars")));
        put(c, Keys.HideStoriesProfile, entiny("hide-stories",
                "entinyGram > Interface > Hide the Clutter",
                inuBool("hide_profile_stories_tab")));

        // Messages & Anti-Deletion
        putAll(c, entiny("save-deleted-messages", antiDel,
                "entinyGram > Privacy & Freedom > Anti-Deletion",
                inuBool("save_deleted_messages")),
                Keys.DeletedMessages,
                Keys.ShowDeletedPrivate,
                Keys.ShowDeletedGroups,
                Keys.ShowDeletedChannels);
        put(c, Keys.ShowForwardedDate, entiny("show-forward-time", msgDesign,
                "entinyGram > Chats & Messages > Message Design",
                inuBool("show_forward_time")));
        put(c, Keys.EditHistory, entiny("save-edited-messages", antiDel,
                "entinyGram > Privacy & Freedom > Anti-Deletion",
                inuBool("save_edited_messages")));
        put(c, Keys.MessageFilters, entiny("regex-filter-enabled", regexFilters,
                "entinyGram > Chats & Messages > Filters > Regex Filters",
                inuBool("regex_filter_enabled")));
        putAll(c, entiny("disable-pull-to-next",
                "entinyGram > Chats & Messages > Gestures & Navigation",
                inuBool("disable_pull_to_next")),
                Keys.DisableNextChannel, Keys.DisableNextTopic);
        put(c, Keys.RevealSpoilers, entiny("show-spoilers-directly", msgDesign,
                "entinyGram > Chats & Messages > Message Design",
                inuBool("show_spoilers_directly")));
        put(c, Keys.ShowOutgoingReadTime, entiny("save-read-time", antiDel,
                "entinyGram > Privacy & Freedom > Anti-Deletion",
                inuBool("save_read_time")));
        put(c, Keys.ObservedLastSeen, entiny("save-confirmed-last-seen", antiDel,
                "entinyGram > Privacy & Freedom > Anti-Deletion",
                inuBool("save_confirmed_last_seen")));

        // Connections & System
        put(c, Keys.DownloadSpeed, entiny("faster-downloads",
                "entinyGram > System > Downloads",
                inuBool("faster_downloads")));
        put(c, Keys.UploadSpeed, entiny("faster-uploads",
                "entinyGram > System > Downloads",
                inuBool("faster_uploads")));
        put(c, Keys.DisableHapticFeedback, entiny("force-no-vibration",
                "entinyGram > System",
                inuBool("force_no_vibration")));

        // Media
        put(c, Keys.KeepDisappearingMedia, entiny("save-view-once-media", antiDel,
                "entinyGram > Privacy & Freedom > Anti-Deletion",
                inuBool("save_view_once_media")));
        put(c, Keys.EnableSavingStories, entiny("save-any-story",
                "entinyGram > Restricted Features",
                inuBool("save_any_story")));
        put(c, Keys.PlaybackDefaultVideoQuality, entiny("play-original-video",
                "entinyGram > Media & Calls > Photos & Video",
                inuBool("play_original_video")));

        // UI
        put(c, Keys.BottomBarTabs, entiny("bottom-tabs",
                "entinyGram > Interface > Bottom Tabs", null));
        put(c, Keys.HideNewChatButton, entiny("dialogs-fab-hide",
                "entinyGram > Interface > Chat List",
                inuBool("dialogs_fab_hide")));
        put(c, Keys.HideProxySponsor, entiny("hide-proxy-sponsor-chat",
                "entinyGram > Restricted Features",
                inuBool("hide_proxy_sponsor_chat")));
        put(c, Keys.HideSponsoredAds, entiny("hide-sponsored-messages",
                "entinyGram > Restricted Features",
                inuBool("hide_sponsored_messages")));
        put(c, Keys.ShowUserID, entiny("profile-id-mode",
                "entinyGram > Interface > Profile",
                NativeConfigBinding.inuIntDisable(INU_CONFIG, "profile_id_mode", 0)));
        put(c, Keys.DisableNumberRounding, entiny("disable-rounding", msgDesign,
                "entinyGram > Chats & Messages > Message Design",
                inuBool("disable_rounding")));
        put(c, Keys.FilterZalgoText, entiny("zalgo-filter",
                "entinyGram > Chats & Messages > Filters",
                inuBool("zalgo_filter")));
        put(c, Keys.AlwaysShowDownloads, entiny("always-show-downloads",
                "entinyGram > Interface > Chat List",
                inuBool("always_show_downloads")));
        put(c, Keys.DisablePredictiveBack, entiny("predictive-back-mode",
                "entinyGram > Interface", null));

        // Premium & Other
        put(c, Keys.LocalPremium, entiny("local-premium",
                "entinyGram > Restricted Features",
                inuBool("local_premium")));
        put(c, Keys.UnlockContentSaving, entiny("allow-forward-restricted",
                "entinyGram > Restricted Features",
                inuBool("allow_forward_restricted")));
        put(c, Keys.HideUpdateApp, entiny("auto-update-check", about,
                "entinyGram > About",
                inuBool("updates_enabled").inverted()));
    }

    // =========================================================================
    // 12. Plus Messenger (org.telegram.plus)
    // =========================================================================
    private static void registerPlusMessenger() {
        final ClientManager.Client c = ClientManager.Client.TelegramPlus;
        final String plusSettings = "org.telegram.plus.PlusSettingsActivity";

        put(c, Keys.ShowUserID, NativeFeatureTarget.fragment(plusSettings)
                .rowFields("profileShowIdRow")
                .resKeys("ShowIdInProfile")
                .texts("Show id in profile")
                .hint("Plus Messenger > Plus Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("plusconfig", "showIdInProfile", true)
                        .withStaticCache(NativeMappingKeys.PLUS_SHOW_ID_IN_PROFILE))
                .build());

        put(c, Keys.PlaybackDefaultVideoQuality, NativeFeatureTarget.fragment(plusSettings)
                .texts("Original video quality", "Video quality")
                .hint("Plus Messenger > Plus Settings")
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("plusconfig", "originalVideoQualityByDef", false))
                .build());
    }

    // =========================================================================
    // 13. AyuGram (com.radolyn.ayugram)
    // =========================================================================
    private static NativeConfigBinding ayuBool(String getter, String setter) {
        return NativeConfigBinding.staticAccessor(AYU_CONFIG, getter, setter);
    }

    private static void registerAyuGram() {
        final ClientManager.Client c = ClientManager.Client.AyuGram;
        registerExteraBase(c, "AyuGram");

        final String ayuGhost = "com.radolyn.ayugram.preferences.GhostModePreferencesActivity";
        final String ayuSpy = "com.radolyn.ayugram.preferences.SpyPreferencesActivity";
        final String ayuFilters = "com.radolyn.ayugram.preferences.FiltersPreferencesActivity";
        final String ayuCustomization = "com.radolyn.ayugram.preferences.CustomizationPreferencesActivity";

        NativeFeatureTarget ayuGhostTarget = NativeFeatureTarget.exteraRegistry("ghostModeToggle")
                .resKeys("GhostModeToggle", "DontReadMessages")
                .texts("Ghost Mode", "Don't Read Messages")
                .hint("AyuGram > Ghost Mode")
                .fallback(NativeFeatureTarget.fragment(ayuGhost)
                        .resKeys("GhostModeToggle", "DontReadMessages")
                        .texts("Ghost Mode", "Don't Read Messages")
                        .hint("AyuGram > Ghost Mode")
                        .build())
                .build();
        putAll(c, ayuGhostTarget,
                Keys.HideSeen, Keys.HideSeenPrivateChat, Keys.HideSeenGroups, Keys.HideSeenChannel,
                Keys.HideTyping, Keys.HideTypingText, Keys.HideTypingRecording, Keys.HideTypingMedia,
                Keys.HideStoryView, Keys.HideOnline, Keys.HideOnlineStatus,
                Keys.HideOnlineAfterAction, Keys.HideOnlineReadBadges, Keys.HideOnlineSavedMessages);

        put(c, Keys.MarkReadAfterSend, extera("markReadAfterAction", ayuGhost,
                "MarkReadAfterAction", "Read on Interact", "AyuGram > Ghost Mode"));

        putAll(c, extera("saveDeletedMessages", ayuSpy,
                "SaveDeletedMessages", "Save Deleted Messages", "AyuGram > Spy & History",
                ayuBool("getSaveDeletedMessages", "setSaveDeletedMessages")),
                Keys.DeletedMessages, Keys.ShowDeletedPrivate, Keys.ShowDeletedGroups,
                Keys.ShowDeletedChannels);

        put(c, Keys.EditHistory, extera("saveMessagesHistory", ayuSpy,
                "SaveMessagesHistory", "Save Edits History", "AyuGram > Spy & History",
                ayuBool("getSaveMessagesHistory", "setSaveMessagesHistory")));

        put(c, Keys.ShowOutgoingReadTime, extera("saveReadDate", ayuSpy,
                "SpySaveReadMarks", "Save Read Date", "AyuGram > Spy & History",
                ayuBool("getSaveReadDate", "setSaveReadDate")));

        put(c, Keys.ObservedLastSeen, extera("saveLocalOnline", ayuSpy,
                "SpySaveLocalOnline", "Save Last Seen Date", "AyuGram > Spy & History",
                ayuBool("getSaveLocalOnline", "setSaveLocalOnline")));

        put(c, Keys.MessageFilters, extera("filtersEnabled", ayuFilters,
                "RegexFiltersEnable", "Enable Filters", "AyuGram > Filters",
                ayuBool("getFiltersEnabled", "setFiltersEnabled")));

        put(c, Keys.LocalPremium, extera("localPremium", ayuCustomization,
                "LocalPremium", "Local Telegram Premium", "AyuGram > Customization",
                ayuBool("getLocalPremium", "setLocalPremium")));

        put(c, Keys.HideSponsoredAds, extera("disableAds", ayuCustomization,
                "DisableAds", "Disable Ads", "AyuGram > Customization",
                ayuBool("getDisableAds", "setDisableAds")));
    }

    // =========================================================================
    // 14. Nagram X Turbo (nu.gpu.nagramxturbo)
    // =========================================================================
    private static NativeFeatureTarget nxtGhost(
            String prefKey, boolean inverted, String[] resKeys, String... texts) {
        NativeConfigBinding binding = NativeConfigBinding.nekoConfigItem(NEKO_CONFIG, prefKey);
        if (inverted) {
            binding = binding.inverted();
        }
        return NativeFeatureTarget.fragment("tw.nekomimi.nekogram.settings.GhostModeActivity")
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, prefKey)
                .resKeys(resKeys)
                .texts(texts)
                .hint("Nagram X Turbo > Ghost Mode")
                .nativeConfig(binding)
                .build();
    }

    private static void registerNagramXTurbo() {
        final ClientManager.Client c = ClientManager.Client.NagramXTurbo;
        final String general = "tw.nekomimi.nekogram.settings.NekoGeneralSettingsActivity";
        final String chat = "tw.nekomimi.nekogram.settings.NekoChatSettingsActivity";
        final String experimental = "tw.nekomimi.nekogram.settings.NekoExperimentalSettingsActivity";
        final String turbo = "tw.nekomimi.nekogram.settings.TurboSettingsActivity";

        putAll(c, nxtGhost("sendReadMessagePackets", true,
                new String[]{"DontSendReadMessagePackets"}, "Don't Read Messages"),
                Keys.HideSeenPrivateChat, Keys.HideSeenGroups, Keys.HideSeenChannel);

        put(c, Keys.MarkReadAfterSend, nxtGhost("markReadAfterSend", false,
                new String[]{"MarkReadAfterSend"}, "Read on Interact", "Mark Read After Send"));

        putAll(c, nxtGhost("sendUploadProgress", true,
                new String[]{"DontSendUploadProgress"}, "Don't Send Typing"),
                Keys.HideTyping, Keys.HideTypingText, Keys.HideTypingRecording, Keys.HideTypingMedia);

        put(c, Keys.HideStoryView, nxtGhost("sendReadStoriesPackets", true,
                new String[]{"DontReadStoriesPackets"}, "Don't Read Stories"));

        putAll(c, nxtGhost("sendOnlinePackets", true,
                new String[]{"DontSendOnlinePackets"}, "Don't Send Online"),
                Keys.HideOnline, Keys.HideOnlineStatus, Keys.HideOnlineAfterAction,
                Keys.HideOnlineReadBadges, Keys.HideOnlineSavedMessages);

        put(c, Keys.HidePhone, nagramNeko(general, "HidePhone",
                "Hide Phone Number", "Nagram X Turbo > General"));

        put(c, Keys.ShowUserID, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "IdDcType")
                .resKeys("ShowIdAndDc")
                .texts("Show ID / DC in Profile")
                .hint("Nagram X Turbo > General")
                .nativeConfig(NativeConfigBinding.nekoConfigIntDisable(NA_CONFIG, "IdDcType", 0))
                .build());

        put(c, Keys.DisableNumberRounding, nagramNeko(general, "DisableNumberRounding",
                "Disable Number Rounding", "Nagram X Turbo > General"));

        put(c, Keys.FilterZalgoText, nagramNa(chat, "ZalgoFilter",
                "Zalgo Filter", "Nagram X Turbo > Chats"));

        put(c, Keys.HideNewChatButton, nagramNa(general, "DisableDialogsFloatingButton",
                "Hide Floating Button", "Nagram X Turbo > General"));

        put(c, Keys.AlwaysShowDownloads, nagramNa(general, "AlwaysShowDownloadIcon",
                "Always Show Download Icon", "Nagram X Turbo > General"));

        put(c, Keys.BottomBarTabs, nagramNa(general, "HideBottomNavigationBar",
                "Hide Bottom Navigation Bar", "Nagram X Turbo > General"));

        put(c, Keys.StoragePath, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "customSavePath")
                .resKeys("customSavePath")
                .texts("Custom Save Path")
                .hint("Nagram X Turbo > General")
                .build());

        put(c, Keys.ProxyPauseOnVpn, nagramNa(general, "DisableProxyWhenVpnEnabled",
                "Disable Proxy When VPN Enabled", "Nagram X Turbo > General"));

        put(c, Keys.PlaybackDefaultVideoQuality, NativeFeatureTarget.fragment(general)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "DefaultHlsVideoQuality")
                .resKeys("DefaultHlsVideoQuality")
                .texts("Default HLS Video Quality")
                .hint("Nagram X Turbo > General")
                .build());

        put(c, Keys.ShowMessageID, nagramNa(chat, "ShowMessageID",
                "Show Message ID", "Nagram X Turbo > Chats"));

        put(c, Keys.DisableNextChannel, nagramNeko(chat, "disableSwipeToNextChannel",
                "Disable Swipe to Next Channel", "Nagram X Turbo > Chats"));

        put(c, Keys.DisableNextTopic, NativeFeatureTarget.fragment(chat)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "disableSwipeToNextTopic")
                .resKeys("Topics")
                .texts("Topics", "Disable Swipe to Next Topic")
                .hint("Nagram X Turbo > Chats")
                .nativeConfig(NativeConfigBinding.nekoConfigItem(NEKO_CONFIG, "disableSwipeToNextTopic"))
                .build());

        put(c, Keys.RevealSpoilers, nagramNeko(chat, "showSpoilersDirectly",
                "Display Spoiler Messages Directly", "Nagram X Turbo > Chats"));

        put(c, Keys.DisableHapticFeedback, nagramNeko(chat, "DisableVibration",
                "Disable Vibration", "Nagram X Turbo > Chats"));

        putAll(c, nagramNa(experimental, "DisableStories",
                "Disable Stories", "Nagram X Turbo > Experimental"),
                Keys.HideStoriesChatList,
                Keys.HideStoriesRings,
                Keys.HideStoriesProfile,
                Keys.DisableStoriesPosting);

        put(c, Keys.LocalPremium, nagramNeko(experimental, "localPremium",
                "Local Premium", "Nagram X Turbo > Experimental"));

        put(c, Keys.UnlimitedPinnedChats, nagramNeko(experimental, "UnlimitedPinnedDialogs",
                "Unlimited Pinned Dialogs", "Nagram X Turbo > Experimental"));

        put(c, Keys.ObservedLastSeen, nagramNa(experimental, "SaveLocalLastSeen",
                "Save Last Seen Date", "Nagram X Turbo > Experimental"));

        put(c, Keys.DownloadSpeed, nagramNa(turbo, "DownloadSpeedBoost",
                "Download Speed Boost", "Nagram X Turbo > Turbo"));

        put(c, Keys.UploadSpeed, nagramNeko(turbo, "uploadBoost",
                "Upload Speed Boost", "Nagram X Turbo > Turbo"));

        putAll(c, nagramNa(turbo, "EnableSaveDeletedMessages",
                "Save Deleted Messages", "Nagram X Turbo > Turbo"),
                Keys.DeletedMessages,
                Keys.ShowDeletedPrivate,
                Keys.ShowDeletedGroups,
                Keys.ShowDeletedChannels);

        put(c, Keys.EditHistory, nagramNa(turbo, "EnableSaveEditsHistory",
                "Save Edits History", "Nagram X Turbo > Turbo"));

        put(c, Keys.MessageFilters, NativeFeatureTarget.fragment(experimental)
                .nativeScroll(NativeScrollMode.NEKO_SCROLL_TO_ROW, "RegexFilters")
                .resKeys("RegexFilters")
                .texts("Message Filters")
                .hint("Nagram X Turbo > Experimental")
                .nativeConfig(NativeConfigBinding.nekoConfigItem(NA_CONFIG, "RegexFilters"))
                .build());
    }

    // =========================================================================
    // 15. Nullgram (top.qwq2333.nullgram)
    // =========================================================================
    private static NativeFeatureTarget nullgramBool(
            String fragment, String resKey, String text, String hint,
            String prefKey, String cacheKey) {
        return NativeFeatureTarget.fragment(fragment)
                .resKeys(resKey)
                .texts(text)
                .hint(hint)
                .nativeConfig(NativeConfigBinding.sharedPrefsBool("globalConfig", prefKey, false)
                        .withStaticCache(cacheKey))
                .build();
    }

    private static void registerNullgram() {
        final ClientManager.Client c = ClientManager.Client.Nullgram;
        final String general = "top.qwq2333.nullgram.activity.GeneralSettingActivity";
        final String chat = "top.qwq2333.nullgram.activity.ChatSettingActivity";
        final String experimental = "top.qwq2333.nullgram.activity.ExperimentSettingActivity";

        // Config.hideStories only affects StoriesController.hasStories() (chat list) and storiesEnabled() (posting).
        putAll(c, nullgramBool(general, "HideStories",
                "Hide Stories", "Nullgram > General",
                "hideStories", NativeMappingKeys.NULLGRAM_HIDE_STORIES),
                Keys.HideStoriesChatList,
                Keys.DisableStoriesPosting);

        put(c, Keys.DisableNumberRounding, nullgramBool(general, "showExactNumber",
                "Show Exact Number", "Nullgram > General",
                "showExactNumber", NativeMappingKeys.NULLGRAM_SHOW_EXACT_NUMBER));

        put(c, Keys.AlwaysShowDownloads, nullgramBool(general, "AlwaysShowDownloadIcon",
                "Always Show Download Icon", "Nullgram > General",
                "alwaysShowDownloadIcon", NativeMappingKeys.NULLGRAM_ALWAYS_SHOW_DOWNLOAD_ICON));

        put(c, Keys.DisableHapticFeedback, nullgramBool(general, "disableVibration",
                "Disable Vibration", "Nullgram > General",
                "disableVibration", NativeMappingKeys.NULLGRAM_DISABLE_VIBRATION));

        put(c, Keys.ShowMessageID, nullgramBool(chat, "showMessageID",
                "Show Message ID", "Nullgram > Chat",
                "showMessageID", NativeMappingKeys.NULLGRAM_SHOW_MESSAGE_ID));

        put(c, Keys.ShowForwardedDate, nullgramBool(chat, "showForwardDate",
                "Show date of forwarded message", "Nullgram > Chat",
                "dateOfForwardedMsg", NativeMappingKeys.NULLGRAM_DATE_OF_FORWARDED_MSG));

        put(c, Keys.RevealSpoilers, nullgramBool(chat, "displaySpoilerDirectly",
                "Display Spoiler Messages Directly", "Nullgram > Chat",
                "displaySpoilerMsgDirectly", NativeMappingKeys.NULLGRAM_DISPLAY_SPOILER_DIRECTLY));

        putAll(c, nullgramBool(chat, "disableJumpToNextChannel",
                "Disable Jump to Next Channel", "Nullgram > Chat",
                "disableJumpToNextChannel", NativeMappingKeys.NULLGRAM_DISABLE_JUMP_TO_NEXT),
                Keys.DisableNextChannel, Keys.DisableNextTopic);

        put(c, Keys.MessageFilters, NativeFeatureTarget.fragment(chat)
                .resKeys("MessageFilter")
                .texts("Message Filter")
                .hint("Nullgram > Chat")
                .nativeConfig(NativeConfigBinding.sharedPrefsStringClear("globalConfig", "messageFilter1"))
                .build());

        putAll(c, nullgramBool(experimental, "disableSendTyping",
                "Disable Sending Type Status", "Nullgram > Experimental",
                "disableSendTyping", NativeMappingKeys.NULLGRAM_DISABLE_SEND_TYPING),
                Keys.HideTyping, Keys.HideTypingText, Keys.HideTypingRecording, Keys.HideTypingMedia);

        put(c, Keys.HideStoryView, nullgramBool(experimental, "storyStealthMode",
                "Story Stealth mode", "Nullgram > Experimental",
                "storyStealthMode", NativeMappingKeys.NULLGRAM_STORY_STEALTH_MODE));

        // keepOnlineStatusAs: 0=Default, 1=Always Online, 2=Offline (Hide Online).
        putAll(c, NativeFeatureTarget.fragment(experimental)
                .resKeys("keepOnlineStatusAs")
                .texts("Keep online status as")
                .hint("Nullgram > Experimental")
                .nativeConfig(NativeConfigBinding.sharedPrefsIntMatchDisable(
                        "globalConfig", "keepOnlineStatusAs", 0, 2, 0))
                .build(),
                Keys.HideOnline, Keys.HideOnlineStatus, Keys.HideOnlineAfterAction,
                Keys.HideOnlineReadBadges, Keys.HideOnlineSavedMessages);

        put(c, Keys.HideSponsoredAds, nullgramBool(experimental, "blockSponsorAds",
                "Block Sponsor Ads", "Nullgram > Experimental",
                "blockSponsorMessages", NativeMappingKeys.NULLGRAM_BLOCK_SPONSOR_ADS));

        put(c, Keys.HideProxySponsor, nullgramBool(experimental, "hideProxySponsorChannel",
                "Hide Proxy Sponsor Channel", "Nullgram > Experimental",
                "hideProxySponsorChannel", NativeMappingKeys.NULLGRAM_HIDE_PROXY_SPONSOR));

        put(c, Keys.DownloadSpeed, NativeFeatureTarget.fragment(experimental)
                .resKeys("modifyDownloadSpeed")
                .texts("Modify Download Speed")
                .hint("Nullgram > Experimental")
                .nativeConfig(NativeConfigBinding.sharedPrefsIntDisable("globalConfig", "modifyDownloadSpeed", 512, 512))
                .build());
    }

    // =========================================================================
    // 16. Nicegram (app.nicegram)
    // =========================================================================
    private static void registerNicegram() {
        final ClientManager.Client c = ClientManager.Client.Nicegram;
        final String ngSettings = "app.nicegram.NicegramSettingsActivity";

        put(c, Keys.HidePhone, NativeFeatureTarget.fragment(ngSettings)
                .resKeys("NicegramHidePhoneNumber")
                .texts("Hide phone in settings")
                .hint("Nicegram > Nicegram Settings")
                .nativeConfig(NativeConfigBinding.accountSharedPrefsBool(
                        "nicegram", "nicegram", "HidePhoneNumber", false))
                .build());

        put(c, Keys.ShowUserID, NativeFeatureTarget.fragment(ngSettings)
                .resKeys("NicegramShowProfileId")
                .texts("Show Profile ID")
                .hint("Nicegram > Nicegram Settings")
                .nativeConfig(NativeConfigBinding.accountSharedPrefsBool(
                        "nicegram", "nicegram", "ShowProfileId", true))
                .build());
    }

    // =========================================================================
    // 17. Turrit (org.telegram.group)
    // =========================================================================
    private static void registerTurrit() {
        final ClientManager.Client c = ClientManager.Client.Turrit;
        final String bandwidth = "com.turrit.premium.BandwidthSettingFragment";
        final String general = "com.turrit.general.GeneralFragment";
        final String blockMsg = "com.turrit.chatmanage.BlockMessageFragment";

        putAll(c, NativeFeatureTarget.fragment(bandwidth)
                .resKeys("bandwidth_setting", "speed_rate")
                .texts("Upload/Download Acceleration", "Rate")
                .hint("Turrit > Upload/Download Acceleration")
                .build(),
                Keys.DownloadSpeed, Keys.UploadSpeed);

        put(c, Keys.DisableNextChannel, NativeFeatureTarget.fragment(general)
                .resKeys("GeneralDisableNextChat")
                .texts("Disable switch to next unread channel")
                .hint("Turrit > General")
                .build());

        put(c, Keys.HideStoriesChatList, NativeFeatureTarget.fragment(general)
                .resKeys("ShowStoryEntry")
                .texts("Show Story Entry")
                .hint("Turrit > General")
                .build());

        put(c, Keys.BottomBarTabs, NativeFeatureTarget.fragment(general)
                .resKeys("NavigationContactTab", "NavigationDiscoverTab")
                .texts("Hide Contacts tab in bottom navigation", "Hide Discover page in bottom navigation")
                .hint("Turrit > General")
                .build());

        put(c, Keys.MessageFilters, NativeFeatureTarget.fragment(blockMsg)
                .resKeys("BlockMessages")
                .texts("Block Messages")
                .hint("Turrit > Block Messages")
                .build());

        put(c, Keys.PlaybackDefaultVideoQuality, NativeFeatureTarget.fragment("org.telegram.ui.QualitySettingsActivity")
                .rowFields("qualityTitleRow", "highQualityRow")
                .resKeys("DefaultVideoQuality", "VideoQualitySetting")
                .texts("Default Video Quality", "Video Quality Settings")
                .hint("Turrit > Video Quality")
                .build());
    }
}
