package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.features.chats.AutoForwardConfig;
import com.magiii.televipnext.features.chats.AutoForwardHooks;
import com.magiii.televipnext.features.chats.AutoReplyConfig;
import com.magiii.televipnext.features.chats.AutoReplyHooks;
import com.magiii.televipnext.features.chats.ChatMuteGuardHooks;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.ChatUxHooks;
import com.magiii.televipnext.features.chats.FixStuckMentions;
import com.magiii.televipnext.features.chats.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.NotificationGuardHooks;
import com.magiii.televipnext.features.connections.CallPeerInfoHook;
import com.magiii.televipnext.features.connections.DownloadSpeed;
import com.magiii.televipnext.features.connections.ProxyScraper;
import com.magiii.televipnext.features.connections.ProxyScraperConfig;
import com.magiii.televipnext.features.connections.ProxyVpnGuard;
import com.magiii.televipnext.features.connections.UploadSpeed;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.GhostActions;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.ghost.GhostMode;
import com.magiii.televipnext.features.ghost.HidePhone;
import com.magiii.televipnext.features.ghost.OutgoingReadTimeHook;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.media.EnableSavingStories;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.PreventMedia;
import com.magiii.televipnext.features.media.SecretMediaSave;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.media.VoiceToMusicHook;
import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.features.messages.AutoSplitHooks;
import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.ForwardedMessageDate;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightHooks;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.features.messages.RevealSpoilers;
import com.magiii.televipnext.features.messages.SaveEditsHistory;
import com.magiii.televipnext.features.messages.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.CopyAttributionConfig;
import com.magiii.televipnext.features.messages.ZalgoFilterHooks;
import com.magiii.televipnext.features.system.DisableAppLogging;
import com.magiii.televipnext.features.system.FixTLError;
import com.magiii.televipnext.features.messages.ForwardAsCopyHelper;
import com.magiii.televipnext.features.system.HideUpdateApp;
import com.magiii.televipnext.features.system.LocalPremiumServerGuard;
import com.magiii.televipnext.features.chats.LocalFolderOrder;
import com.magiii.televipnext.features.chats.LocalPinnedChats;
import com.magiii.televipnext.features.media.RemovesContentSaving;
import com.magiii.televipnext.features.ui.ShowProfileIdDc;
import com.magiii.televipnext.features.system.SuppressLanguagePopup;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.features.privacy.BypassRestrictionsHook;
import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.stories.DisableStories;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.ChatListUxHooks;
import com.magiii.televipnext.features.ui.CustomFont;
import com.magiii.televipnext.features.ui.CustomFontConfig;
import com.magiii.televipnext.features.ui.DisableChannelSwipeBack;
import com.magiii.televipnext.features.ui.DisableNextChannel;
import com.magiii.televipnext.features.ui.DisableNumberRounding;
import com.magiii.televipnext.features.ui.DisablePredictiveBack;
import com.magiii.televipnext.features.ui.DisableProfileSwipeBack;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.HideNewChatButton;
import com.magiii.televipnext.features.ui.HidePinnedMessages;
import com.magiii.televipnext.features.ui.HidePremiumClutter;
import com.magiii.televipnext.features.ui.HideProxySponsor;
import com.magiii.televipnext.features.ui.HideSponsoredAds;
import com.magiii.televipnext.features.ui.HijriDate;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.features.ui.PeerBadges;
import com.magiii.televipnext.features.ui.PeerBadgesConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Central catalog of TeleVip Next {@link ConfigItem} entries loaded from {@link ConfigPreferences}.
 * Native mutual-exclusion logic lives in {@link NativeMutualExclusionEngine}; hook bootstrapping
 * and unified live-UI refresh dispatch live in {@link FeatureHookBootstrapper}.
 */
public class ConfigManager {

    private static volatile List<ConfigItem> items = Collections.emptyList();

    // Tab 0 — Privacy: Ghost Mode
    public static ConfigItem hideSeenPrivateChat;
    public static ConfigItem hideSeenGroups;
    public static ConfigItem hideSeenChannel;
    public static ConfigItem hideSeen;
    public static ConfigItem hideTypingText;
    public static ConfigItem hideTypingMedia;
    public static ConfigItem hideTyping;
    public static ConfigItem hideStoryView;
    public static ConfigItem hideOnline;
    public static ConfigItem markReadAfterSend;
    public static ConfigItem markReadOnReaction;
    public static ConfigItem ghostQuickToggle;
    public static ConfigItem ghostChatIndicator;

    // Tab 0 — Privacy: Privacy & Protection
    public static ConfigItem privacyShield;
    public static ConfigItem hiddenChatsVault;
    public static ConfigItem hidePhone;
    public static ConfigItem cleanTrackingLinks;
    public static ConfigItem hideSponsoredAds;
    public static ConfigItem hideProxySponsor;
    public static ConfigItem hidePromoBanners;
    public static ConfigItem hideRecommendations;
    public static ConfigItem hidePremiumClutter;
    public static ConfigItem bypassPlayStoreRestrictions;
    public static ConfigItem disableAppLogging;

    // Tab 1 — Chats: Messages
    public static ConfigItem showDeletedPrivate;
    public static ConfigItem showDeletedGroups;
    public static ConfigItem showDeletedChannels;
    public static ConfigItem showDeletedMessages;
    public static ConfigItem saveEditsHistory;
    public static ConfigItem messageFilters;
    public static ConfigItem filterZalgoText;
    public static ConfigItem translatorProvider;
    public static ConfigItem showMessageId;
    public static ConfigItem showTimeSeconds;
    public static ConfigItem showForwardedDate;
    public static ConfigItem showOutgoingReadTime;

    // Tab 1 — Chats: Sending & Interaction
    public static ConfigItem autoSplitLongMessages;
    public static ConfigItem autoForward;
    public static ConfigItem notificationGuard;
    public static ConfigItem chatUxPack;
    public static ConfigItem lockMuteToggle;
    public static ConfigItem hideBottomMuteBar;
    public static ConfigItem revealSpoilers;

    // Tab 1 — Chats: Media & Saving
    public static ConfigItem preventMedia;
    public static ConfigItem secretMediaSave;
    public static ConfigItem secretMediaReportViewedKeepLocal;
    public static ConfigItem removesContentSaving;
    public static ConfigItem enableSavingStories;
    public static ConfigItem enableVoiceMessageSaving;
    public static ConfigItem playbackPack;
    public static ConfigItem customStoragePath;

    // Tab 2 — Appearance: Liquid Glass
    public static ConfigItem liquidGlass;

    // Tab 2 — Appearance: Display & Profiles
    public static ConfigItem customAppFont;
    public static ConfigItem showUserID;
    public static ConfigItem profileIdAtTop;
    public static ConfigItem disableNumberRounding;
    public static ConfigItem customCalendar;

    // Tab 2 — Appearance: Interface & Navigation
    public static ConfigItem chatListUx;
    public static ConfigItem hideBottomBarTabs;
    public static ConfigItem hideStoriesChatList;
    public static ConfigItem hideStoriesRings;
    public static ConfigItem hideStoriesProfile;
    public static ConfigItem disableStoriesPosting;
    public static ConfigItem disableChannelSwipeBack;
    public static ConfigItem disableProfileSwipeBack;
    public static ConfigItem disableNextChannel;
    public static ConfigItem disablePredictiveBack;
    public static ConfigItem hideNewChatButton;
    public static ConfigItem hideStoryCameraFab;
    public static ConfigItem quickSettingsInMainMenu;
    public static ConfigItem hidePinnedMessages;
    public static ConfigItem alwaysShowProxy;
    public static ConfigItem alwaysShowDownloads;

    // Tab 3 — Tools: Connections
    public static ConfigItem downloadSpeed;
    public static ConfigItem uploadSpeed;
    public static ConfigItem proxyScraper;
    public static ConfigItem proxyPauseOnVpn;
    public static ConfigItem showCallPeerInfo;

    // Tab 3 — Tools: Telegram Premium
    public static ConfigItem localPremiumStatus;
    public static ConfigItem localPremiumServerGuard;
    public static ConfigItem customDefaultFolder;
    public static ConfigItem unlimitedPinnedChats;

    // Tab 3 — Tools: System & Fixes
    public static ConfigItem pauseTeleVipHooks;

    public static void setPauseTeleVipHooksEnabled(boolean enabled) {
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.PauseTeleVipHooks, enabled);
        }
        if (pauseTeleVipHooks != null) {
            pauseTeleVipHooks.setEnable(enabled);
        }
    }
    public static ConfigItem hideUpdateApp;
    public static ConfigItem suppressLanguagePopup;
    public static ConfigItem fixStuckMentions;
    public static ConfigItem fixTLError;

    public static void loadAndRead() {
        ConfigPreferences.init();
        load();
    }

    public static synchronized void load() {
        List<ConfigItem> built = new ArrayList<>();
        NativeMutualExclusionEngine.refreshAllowNativeFlagFromPrefs();
        ConfigItem divider = new ConfigItem(ConfigItem.DIVIDER);

        // =====================================================================
        // TAB 0 — PRIVACY: Ghost Mode
        // =====================================================================
        GhostConfig.ensureDefaultsIfNeeded();
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.GhostModeSettings));

        Runnable onGhostToggleChanged = () -> {
            GhostMode.init();
            GhostConfig.notifyUiStateChanged();
        };

        List<ConfigItem> childrenHideSeen = new ArrayList<>();
        hideSeenPrivateChat = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideSeenPrivateChat, ConfigPreferences.getBoolean(Keys.HideSeenPrivateChat), onGhostToggleChanged));
        hideSeenGroups = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideSeenGroups, ConfigPreferences.getBoolean(Keys.HideSeenGroups), onGhostToggleChanged));
        hideSeenChannel = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideSeenChannel, ConfigPreferences.getBoolean(Keys.HideSeenChannel), onGhostToggleChanged));
        childrenHideSeen.add(hideSeenPrivateChat);
        childrenHideSeen.add(hideSeenGroups);
        childrenHideSeen.add(hideSeenChannel);
        hideSeen = bindNative(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideSeen, childrenHideSeen));
        built.add(hideSeen);

        List<ConfigItem> childrenHideTyping = new ArrayList<>();
        hideTypingText = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideTypingText, ConfigPreferences.getBoolean(Keys.HideTypingText), onGhostToggleChanged));
        hideTypingMedia = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideTypingMedia, ConfigPreferences.getBoolean(Keys.HideTypingMedia), onGhostToggleChanged));
        childrenHideTyping.add(hideTypingText);
        childrenHideTyping.add(hideTypingMedia);
        hideTyping = bindNative(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideTyping, childrenHideTyping));
        built.add(hideTyping);

        hideStoryView = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideStoryView, ConfigPreferences.getBoolean(Keys.HideStoryView), onGhostToggleChanged));
        built.add(hideStoryView);

        hideOnline = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideOnline, false, ConfigPreferences.getBoolean(Keys.HideOnline), () -> {
            GhostMode.init();
            if (hideOnline != null && hideOnline.isEnable() && !GhostConfig.isMasterPaused()) {
                GhostActions.sendOfflineNow(UserConfig.getSelectedAccount());
            }
            GhostConfig.notifyUiStateChanged();
        }));
        built.add(hideOnline);

        // Sub-options hosted inside GhostModeSheet (Options & Exceptions)
        markReadAfterSend = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.MarkReadAfterSend, ConfigPreferences.getBoolean(Keys.MarkReadAfterSend), onGhostToggleChanged));
        markReadOnReaction = new ConfigItem(ConfigItem.SWITCH, Keys.MarkReadOnReaction, ConfigPreferences.getBoolean(Keys.MarkReadOnReaction), onGhostToggleChanged);
        ghostQuickToggle = new ConfigItem(ConfigItem.SWITCH, Keys.GhostQuickToggle,
                !ConfigPreferences.contains(Keys.GhostQuickToggle) || ConfigPreferences.getBoolean(Keys.GhostQuickToggle),
                onGhostToggleChanged);
        ghostChatIndicator = new ConfigItem(ConfigItem.SWITCH, Keys.GhostChatIndicator,
                !ConfigPreferences.contains(Keys.GhostChatIndicator) || ConfigPreferences.getBoolean(Keys.GhostChatIndicator),
                onGhostToggleChanged);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.GhostOptionsAndExceptions, false, onGhostToggleChanged));
        built.add(new ConfigItem(ConfigItem.INFO, Keys.OfflineVisibilityInfo));
        built.add(divider);

        // =====================================================================
        // TAB 0 — PRIVACY: Privacy & Protection
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.PrivacyProtectionSettings));

        hiddenChatsVault = new ConfigItem(ConfigItem.TEXT, Keys.HiddenChatsVault, HiddenChatsConfig.isEnabled(), HiddenChatsHooks::init);
        if (!HiddenChatsConfig.isStealthHiddenInSettings()) {
            built.add(hiddenChatsVault);
        }

        hidePhone = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.HidePhone, false, HidePhone::init));
        built.add(hidePhone);

        privacyShield = new ConfigItem(ConfigItem.TEXT, Keys.PrivacyShield, PrivacyShieldConfig.isEnabled(), PrivacyShieldHooks::init);
        built.add(privacyShield);

        cleanTrackingLinks = new ConfigItem(ConfigItem.TEXT, Keys.CleanTrackingLinks, CleanLinksConfig.isEnabled(), CleanLinksHooks::init);
        built.add(cleanTrackingLinks);

        disableAppLogging = new ConfigItem(ConfigItem.SWITCH, Keys.DisableAppLogging, true,
                ConfigPreferences.getBoolean(Keys.DisableAppLogging), DisableAppLogging::init);
        built.add(disableAppLogging);
        built.add(divider);

        // =====================================================================
        // TAB 0 — PRIVACY: Ads & Restrictions
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.AdsRestrictionsSettings));

        List<ConfigItem> childrenBlockAds = new ArrayList<>();
        hideSponsoredAds = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideSponsoredAds,
                ConfigPreferences.getBoolean(Keys.HideSponsoredAds), HideSponsoredAds::init));
        hideProxySponsor = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideProxySponsor, true,
                ConfigPreferences.getBoolean(Keys.HideProxySponsor), HideProxySponsor::init));
        hidePromoBanners = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HidePromoBanners,
                ConfigPreferences.getBoolean(Keys.HidePromoBanners), HideSponsoredAds::init));
        hideRecommendations = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideRecommendations,
                ConfigPreferences.getBoolean(Keys.HideRecommendations), HideSponsoredAds::init));
        hidePremiumClutter = new ConfigItem(ConfigItem.SWITCH, Keys.HidePremiumClutter,
                ConfigPreferences.getBoolean(Keys.HidePremiumClutter), HidePremiumClutter::init);
        childrenBlockAds.add(hideSponsoredAds);
        childrenBlockAds.add(hideProxySponsor);
        childrenBlockAds.add(hidePromoBanners);
        childrenBlockAds.add(hideRecommendations);
        childrenBlockAds.add(hidePremiumClutter);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.BlockAdsGroup, childrenBlockAds));

        bypassPlayStoreRestrictions = new ConfigItem(ConfigItem.SWITCH, Keys.BypassPlayStoreRestrictions,
                ConfigPreferences.getBoolean(Keys.BypassPlayStoreRestrictions), BypassRestrictionsHook::init);
        built.add(bypassPlayStoreRestrictions);
        built.add(divider);

        // =====================================================================
        // TAB 1 — CHATS: Messages & History
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.MessagesSettings));

        showDeletedPrivate = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedPrivate, ConfigPreferences.getBoolean(Keys.ShowDeletedPrivate), ShowDeletedMessages::init));
        showDeletedGroups = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedGroups, ConfigPreferences.getBoolean(Keys.ShowDeletedGroups), ShowDeletedMessages::init));
        showDeletedChannels = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedChannels, ConfigPreferences.getBoolean(Keys.ShowDeletedChannels), ShowDeletedMessages::init));

        showDeletedMessages = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.ShowDeletedMessages, isShowDeletedAnyEnabled(), ShowDeletedMessages::init));
        built.add(showDeletedMessages);

        saveEditsHistory = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.SaveEditsHistory, ConfigPreferences.getBoolean(Keys.SaveEditsHistory), SaveEditsHistory::init));
        built.add(saveEditsHistory);

        translatorProvider = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.TranslatorProvider, TranslatorConfig.isEnabled(), TranslatorHooks::init));
        built.add(translatorProvider);

        revealSpoilers = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.RevealSpoilers, ConfigPreferences.getBoolean(Keys.RevealSpoilers), RevealSpoilers::init));
        built.add(revealSpoilers);

        List<ConfigItem> childrenMetadata = new ArrayList<>();
        showMessageId = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowMessageID, ConfigPreferences.getBoolean(Keys.ShowMessageID), MessageTimeModifier::init));
        showTimeSeconds = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowTimeSeconds, ConfigPreferences.getBoolean(Keys.ShowTimeSeconds), MessageTimeModifier::init));
        showForwardedDate = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowForwardedDate, ConfigPreferences.getBoolean(Keys.ShowForwardedDate), ForwardedMessageDate::init));
        showOutgoingReadTime = new ConfigItem(ConfigItem.SWITCH, Keys.ShowOutgoingReadTime,
                ConfigPreferences.getBoolean(Keys.ShowOutgoingReadTime), OutgoingReadTimeHook::init);
        childrenMetadata.add(showMessageId);
        childrenMetadata.add(showTimeSeconds);
        childrenMetadata.add(showForwardedDate);
        childrenMetadata.add(showOutgoingReadTime);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.MessageMetadataGroup, childrenMetadata));

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.CustomMessageTimeFormat,
                MessageTimeConfig.isEnabled(), MessageTimeModifier::init));
        built.add(divider);

        // =====================================================================
        // TAB 1 — CHATS: Media & Saving
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.MediaSettings));

        removesContentSaving = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.RemovesContentSaving, ConfigPreferences.getBoolean(Keys.RemovesContentSaving), RemovesContentSaving::init));
        built.add(removesContentSaving);

        List<ConfigItem> childrenSecretMedia = new ArrayList<>();
        preventMedia = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.PreventMedia, ConfigPreferences.getBoolean(Keys.PreventMedia), PreventMedia::init));
        secretMediaSave = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.SecretMediaSave, ConfigPreferences.getBoolean(Keys.SecretMediaSave), SecretMediaSave::init));
        secretMediaReportViewedKeepLocal = new ConfigItem(ConfigItem.SWITCH, Keys.SecretMediaReportViewedKeepLocal,
                ConfigPreferences.getBoolean(Keys.SecretMediaReportViewedKeepLocal), PreventMedia::init);
        childrenSecretMedia.add(preventMedia);
        childrenSecretMedia.add(secretMediaSave);
        childrenSecretMedia.add(secretMediaReportViewedKeepLocal);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.SecretMediaGroup, childrenSecretMedia));

        List<ConfigItem> childrenExtraSaving = new ArrayList<>();
        enableSavingStories = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.EnableSavingStories, ConfigPreferences.getBoolean(Keys.EnableSavingStories), EnableSavingStories::init));
        enableVoiceMessageSaving = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.EnableVoiceMessageSaving, ConfigPreferences.getBoolean(Keys.EnableVoiceMessageSaving), VoiceToMusicHook::init));
        childrenExtraSaving.add(enableSavingStories);
        childrenExtraSaving.add(enableVoiceMessageSaving);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.ExtraMediaSavingGroup, childrenExtraSaving));

        playbackPack = new ConfigItem(ConfigItem.TEXT, Keys.PlaybackPack, PlaybackConfig.isEnabled(), PlaybackHooks::init);
        built.add(playbackPack);

        built.add(bindNative(new ConfigItem(ConfigItem.TEXT, Keys.ShowMediaFileSize, MediaFileSizeConfig.isEnabled(), ShowMediaFileSize::init)));

        customStoragePath = new ConfigItem(ConfigItem.TEXT, Keys.CustomStoragePath, StoragePathConfig.isEnabled(), StoragePathHooks::init);
        built.add(customStoragePath);
        built.add(divider);

        // =====================================================================
        // TAB 1 — CHATS: Chat & Sending
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.SendingInteractionSettings));

        built.add(bindNative(new ConfigItem(ConfigItem.TEXT, Keys.ConfirmBeforeSending, ConfirmSendingConfig.isEnabled(), ConfirmSendingHooks::init)));

        chatUxPack = new ConfigItem(ConfigItem.TEXT, Keys.ChatUxPack, ChatUxConfig.isEnabled(), ChatUxHooks::init);
        built.add(chatUxPack);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.MessageContextMenu, MessageMenuConfig.isEnabled(), null));
        built.add(bindNative(new ConfigItem(ConfigItem.TEXT, Keys.SayWhereCopyCameFrom, CopyAttributionConfig.isEnabled(), ForwardAsCopyHelper::init)));

        autoSplitLongMessages = new ConfigItem(ConfigItem.TEXT, Keys.AutoSplitLongMessages, AutoSplitConfig.isEnabled(), AutoSplitHooks::init);
        built.add(autoSplitLongMessages);
        built.add(divider);

        // =====================================================================
        // TAB 1 — CHATS: Filters & Automation
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.FiltersAutomationSettings));

        messageFilters = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.MessageFilters, MessageFilterConfig.isEnabled(), MessageFilterHooks::init));
        built.add(messageFilters);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.KeywordHighlight, KeywordHighlightConfig.isEnabled(), KeywordHighlightHooks::init));

        filterZalgoText = new ConfigItem(ConfigItem.SWITCH, Keys.FilterZalgoText,
                ConfigPreferences.getBoolean(Keys.FilterZalgoText), ZalgoFilterHooks::init);
        built.add(filterZalgoText);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.AutoReply, AutoReplyConfig.isEnabled(), AutoReplyHooks::init));

        autoForward = new ConfigItem(ConfigItem.TEXT, Keys.AutoForward, AutoForwardConfig.isEnabled(), AutoForwardHooks::init);
        built.add(autoForward);
        built.add(divider);

        // =====================================================================
        // TAB 1 — CHATS: Notifications & Mute
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.NotificationsMuteSettings));

        notificationGuard = new ConfigItem(ConfigItem.TEXT, Keys.NotificationGuard, NotificationGuardConfig.isEnabled(), NotificationGuardHooks::init);
        built.add(notificationGuard);

        hideBottomMuteBar = new ConfigItem(ConfigItem.SWITCH, Keys.HideBottomMuteBar, ConfigPreferences.getBoolean(Keys.HideBottomMuteBar), ChatMuteGuardHooks::init);
        built.add(hideBottomMuteBar);

        lockMuteToggle = new ConfigItem(ConfigItem.SWITCH, Keys.LockMuteToggle, ConfigPreferences.getBoolean(Keys.LockMuteToggle), ChatMuteGuardHooks::init);
        built.add(lockMuteToggle);
        built.add(divider);

        // =====================================================================
        // TAB 2 — APPEARANCE: Liquid Glass (immediately beneath Design Studio)
        // =====================================================================
        liquidGlass = null;
        if (LiquidGlass.isSupported()) {
            built.add(new ConfigItem(ConfigItem.HEADER, Keys.LiquidGlassSettings));
            liquidGlass = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.LiquidGlass, false, LiquidGlass::init));
            built.add(liquidGlass);
            built.add(divider);
        }

        // =====================================================================
        // TAB 2 — APPEARANCE: Chat List & Layout
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.InterfaceLayoutSettings));

        chatListUx = new ConfigItem(ConfigItem.TEXT, Keys.ChatListUx, ChatListUxConfig.isEnabled(), ChatListUxHooks::init);
        built.add(chatListUx);

        hideBottomBarTabs = null;
        if (HideBottomBarTabs.isSupported()) {
            hideBottomBarTabs = bindNative(new ConfigItem(
                    ConfigItem.TEXT,
                    Keys.HideBottomBarTabs,
                    BottomBarTabsConfig.isCustomized(),
                    HideBottomBarTabs::init));
            built.add(hideBottomBarTabs);
        }

        List<ConfigItem> childrenHideStories = new ArrayList<>();
        hideStoriesChatList = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesChatList, ConfigPreferences.getBoolean(Keys.HideStoriesChatList), DisableStories::init));
        hideStoriesRings = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesRings, ConfigPreferences.getBoolean(Keys.HideStoriesRings), DisableStories::init));
        hideStoriesProfile = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideStoriesProfile, ConfigPreferences.getBoolean(Keys.HideStoriesProfile), DisableStories::init));
        disableStoriesPosting = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableStoriesPosting, ConfigPreferences.getBoolean(Keys.DisableStoriesPosting), DisableStories::init));
        childrenHideStories.add(hideStoriesChatList);
        childrenHideStories.add(hideStoriesRings);
        childrenHideStories.add(hideStoriesProfile);
        childrenHideStories.add(disableStoriesPosting);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideStoriesGroup, childrenHideStories));

        hideNewChatButton = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideNewChatButton,
                ConfigPreferences.getBoolean(Keys.HideNewChatButton), HideNewChatButton::init));
        built.add(hideNewChatButton);

        hideStoryCameraFab = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoryCameraFab,
                ConfigPreferences.getBoolean(Keys.HideStoryCameraFab), HideNewChatButton::init);
        built.add(hideStoryCameraFab);

        hidePinnedMessages = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HidePinnedMessages, ConfigPreferences.getBoolean(Keys.HidePinnedMessages), HidePinnedMessages::init));
        built.add(hidePinnedMessages);
        built.add(divider);

        // =====================================================================
        // TAB 2 — APPEARANCE: Display & Profiles
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.DisplayFormattingSettings));

        customAppFont = new ConfigItem(ConfigItem.TEXT, Keys.CustomAppFont, true, CustomFontConfig.isEnabled(), CustomFont::init);
        built.add(customAppFont);

        showUserID = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowUserID, ConfigPreferences.getBoolean(Keys.ShowUserID), ShowProfileIdDc::init));
        built.add(showUserID);

        profileIdAtTop = new ConfigItem(ConfigItem.SWITCH, Keys.ProfileIdAtTop,
                !ConfigPreferences.contains(Keys.ProfileIdAtTop) || ConfigPreferences.getBoolean(Keys.ProfileIdAtTop),
                ShowProfileIdDc::init);
        built.add(profileIdAtTop);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.PeerBadges, PeerBadgesConfig.isEnabled(), PeerBadges::init));

        disableNumberRounding = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNumberRounding, "5.3K -> 5300", ConfigPreferences.getBoolean(Keys.DisableNumberRounding), DisableNumberRounding::init));
        built.add(disableNumberRounding);

        customCalendar = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.Calendar, true, true, HijriDate::init));
        built.add(customCalendar);
        built.add(divider);

        // =====================================================================
        // TAB 2 — APPEARANCE: Navigation & Shortcuts
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.NavigationShortcutsSettings));

        List<ConfigItem> childrenGestures = new ArrayList<>();
        disableChannelSwipeBack = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableChannelSwipeBack, ConfigPreferences.getBoolean(Keys.DisableChannelSwipeBack), DisableChannelSwipeBack::init));
        disableProfileSwipeBack = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableProfileSwipeBack, ConfigPreferences.getBoolean(Keys.DisableProfileSwipeBack), DisableProfileSwipeBack::init));
        disableNextChannel = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNextChannel, ConfigPreferences.getBoolean(Keys.DisableNextChannel), DisableNextChannel::init));
        disablePredictiveBack = new ConfigItem(ConfigItem.SWITCH, Keys.DisablePredictiveBack, true,
                ConfigPreferences.getBoolean(Keys.DisablePredictiveBack), DisablePredictiveBack::init);
        childrenGestures.add(disableChannelSwipeBack);
        childrenGestures.add(disableProfileSwipeBack);
        childrenGestures.add(disableNextChannel);
        childrenGestures.add(disablePredictiveBack);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.DisableGesturesGroup, childrenGestures));

        quickSettingsInMainMenu = new ConfigItem(ConfigItem.SWITCH, Keys.QuickSettingsInMainMenu,
                !ConfigPreferences.contains(Keys.QuickSettingsInMainMenu) || ConfigPreferences.getBoolean(Keys.QuickSettingsInMainMenu),
                HideBottomBarTabs::init);
        built.add(quickSettingsInMainMenu);

        alwaysShowProxy = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.AlwaysShowProxy, false, AlwaysShowProxy::init));
        built.add(alwaysShowProxy);

        alwaysShowDownloads = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.AlwaysShowDownloads,
                ConfigPreferences.getBoolean(Keys.AlwaysShowDownloads), AlwaysShowDownloads::init));
        built.add(alwaysShowDownloads);
        built.add(divider);

        // =====================================================================
        // TAB 3 — TOOLS: Speed & Network
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.ConnectionsSettings));

        downloadSpeed = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.DownloadSpeed, false, DownloadSpeed::init));
        built.add(downloadSpeed);

        uploadSpeed = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.UploadSpeed, ConfigPreferences.getBoolean(Keys.UploadSpeed), UploadSpeed::init));
        built.add(uploadSpeed);

        if (!ConfigPreferences.contains(Keys.ProxyScraper)) {
            ConfigPreferences.putBoolean(Keys.ProxyScraper, true);
        }
        proxyScraper = new ConfigItem(
                ConfigItem.TEXT,
                Keys.ProxyScraper,
                ProxyScraperConfig.isEnabled(),
                ProxyScraper::init);
        built.add(proxyScraper);

        proxyPauseOnVpn = new ConfigItem(ConfigItem.SWITCH, Keys.ProxyPauseOnVpn,
                ConfigPreferences.getBoolean(Keys.ProxyPauseOnVpn), ProxyVpnGuard::init);
        built.add(proxyPauseOnVpn);

        showCallPeerInfo = new ConfigItem(ConfigItem.SWITCH, Keys.ShowCallPeerInfo,
                ConfigPreferences.getBoolean(Keys.ShowCallPeerInfo), CallPeerInfoHook::init);
        built.add(showCallPeerInfo);
        built.add(divider);

        // =====================================================================
        // TAB 3 — TOOLS: Local Premium
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.PremiumSettings));

        localPremiumStatus = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.LocalPremiumStatus,
                ConfigPreferences.getBoolean(Keys.LocalPremiumStatus), TelePremium::init));
        built.add(localPremiumStatus);

        if (!ConfigPreferences.contains(Keys.LocalPremiumServerGuard)) {
            ConfigPreferences.putBoolean(Keys.LocalPremiumServerGuard, true);
        }
        localPremiumServerGuard = new ConfigItem(ConfigItem.SWITCH, Keys.LocalPremiumServerGuard,
                ConfigPreferences.getBoolean(Keys.LocalPremiumServerGuard), LocalPremiumServerGuard::init);
        built.add(localPremiumServerGuard);

        unlimitedPinnedChats = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.UnlimitedPinnedChats,
                ConfigPreferences.getBoolean(Keys.UnlimitedPinnedChats), LocalPinnedChats::init));
        built.add(unlimitedPinnedChats);

        customDefaultFolder = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.CustomDefaultFolder,
                ConfigPreferences.getBoolean(Keys.CustomDefaultFolder), LocalFolderOrder::init));
        built.add(customDefaultFolder);
        built.add(divider);

        // =====================================================================
        // TAB 3 — TOOLS: System & Fixes
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.SystemFixesSettings));

        hideUpdateApp = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideUpdateApp, true, ConfigPreferences.getBoolean(Keys.HideUpdateApp), HideUpdateApp::init));
        fixStuckMentions = new ConfigItem(ConfigItem.SWITCH, Keys.FixStuckMentions,
                ConfigPreferences.getBoolean(Keys.FixStuckMentions), FixStuckMentions::init);
        fixTLError = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.FixTLError, ConfigPreferences.getBoolean(Keys.FixTLError), FixTLError::init));
        suppressLanguagePopup = new ConfigItem(ConfigItem.SWITCH, Keys.SuppressLanguagePopup,
                ConfigPreferences.getBoolean(Keys.SuppressLanguagePopup), SuppressLanguagePopup::init);
        pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, true,
                ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks), null);
        built.add(hideUpdateApp);
        built.add(fixStuckMentions);
        built.add(fixTLError);
        built.add(suppressLanguagePopup);
        built.add(pauseTeleVipHooks);
        built.add(divider);

        // Ensure auto-update check defaults to enabled (controlled in Credits sheet)
        if (!ConfigPreferences.contains(Keys.AutoUpdateCheck)) {
            ConfigPreferences.putBoolean(Keys.AutoUpdateCheck, true);
        }

        items = Collections.unmodifiableList(built);

        if (!NativeMutualExclusionEngine.isAllowNativeClientFeatures()) {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx != null) {
                    NativeMutualExclusionEngine.reconcileMutualExclusion(ctx);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        FeatureHookBootstrapper.readFeature();
    }

    private static ConfigItem bindNative(ConfigItem item) {
        return NativeMutualExclusionEngine.bindNative(item);
    }

    public static boolean isAllowNativeClientFeatures() {
        return NativeMutualExclusionEngine.isAllowNativeClientFeatures();
    }

    public static void setAllowNativeClientFeatures(boolean allow) {
        NativeMutualExclusionEngine.setAllowNativeClientFeatures(Utils.getCurrentActivity(), allow);
    }

    public static void setAllowNativeClientFeatures(Context context, boolean allow) {
        NativeMutualExclusionEngine.setAllowNativeClientFeatures(context, allow);
    }

    public static boolean isItemActive(ConfigItem item) {
        return NativeMutualExclusionEngine.isItemActive(item);
    }

    public static List<NativeFeatureTarget> collectNativeTargets(ConfigItem item) {
        return NativeMutualExclusionEngine.collectNativeTargets(item);
    }

    public static Set<String> disableTeleVipItemsForTarget(NativeFeatureTarget target) {
        return NativeMutualExclusionEngine.disableTeleVipItemsForTarget(items, target);
    }

    static Set<String> disableTeleVipItemsForTarget(List<ConfigItem> rootItems, NativeFeatureTarget target) {
        return NativeMutualExclusionEngine.disableTeleVipItemsForTarget(rootItems, target);
    }

    public static Set<String> reconcileMutualExclusion(Context context) {
        return NativeMutualExclusionEngine.reconcileMutualExclusion(context);
    }

    static Set<String> reconcileMutualExclusion(
            List<ConfigItem> rootItems, Function<NativeFeatureTarget, Boolean> nativeReader) {
        return NativeMutualExclusionEngine.reconcileMutualExclusion(rootItems, nativeReader);
    }

    public static List<ConfigItem> getItems() {
        return items;
    }

    public static boolean isTeleVipPaused() {
        return FeatureHookBootstrapper.isTeleVipPaused();
    }

    public static void readFeature() {
        FeatureHookBootstrapper.readFeature();
    }

    public static void refreshLiveUiForKey(String key) {
        FeatureHookBootstrapper.refreshLiveUiForKey(key);
    }

    public static boolean isShowDeletedAnyEnabled() {
        return (showDeletedPrivate != null && showDeletedPrivate.isEnable()) ||
                (showDeletedGroups != null && showDeletedGroups.isEnable()) ||
                (showDeletedChannels != null && showDeletedChannels.isEnable());
    }
}
