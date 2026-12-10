package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.clients.Telegraph;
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
import com.magiii.televipnext.features.ui.DisableProfileSwipeBack;
import com.magiii.televipnext.features.ui.EnableNewsFeed;
import com.magiii.televipnext.features.stories.DisableStories;
import com.magiii.televipnext.features.connections.CallPeerInfoHook;
import com.magiii.televipnext.features.connections.DownloadSpeed;
import com.magiii.televipnext.features.connections.ProxyScraper;
import com.magiii.televipnext.features.connections.ProxyScraperConfig;
import com.magiii.televipnext.features.connections.ProxyVpnGuard;
import com.magiii.televipnext.features.connections.UploadSpeed;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.media.EnableSavingStories;
import com.magiii.televipnext.features.other.CopyAttributionConfig;
import com.magiii.televipnext.features.other.FixTLError;
import com.magiii.televipnext.features.other.ForwardAsCopyHelper;
import com.magiii.televipnext.features.ghost.GhostActions;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.ghost.GhostMode;
import com.magiii.televipnext.features.ghost.GhostPolicy;
import com.magiii.televipnext.features.ghost.HidePhone;
import com.magiii.televipnext.features.ghost.OutgoingReadTimeHook;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.privacy.BypassRestrictionsHook;
import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.ui.HidePinnedMessages;
import com.magiii.televipnext.features.ui.HidePremiumClutter;
import com.magiii.televipnext.features.ui.HideProxySponsor;
import com.magiii.televipnext.features.ui.HideSponsoredAds;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.other.DisableAppLogging;
import com.magiii.televipnext.features.ui.HideNewChatButton;
import com.magiii.televipnext.features.other.HideUpdateApp;
import com.magiii.televipnext.features.other.LocalFolderOrder;
import com.magiii.televipnext.features.other.LocalPinnedChats;
import com.magiii.televipnext.features.ui.HijriDate;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.features.ui.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.PeerBadges;
import com.magiii.televipnext.features.ui.PeerBadgesConfig;
import com.magiii.televipnext.features.other.OneWayContactChecker;
import com.magiii.televipnext.features.media.PreventMedia;
import com.magiii.televipnext.features.other.RemovesContentSaving;
import com.magiii.televipnext.features.messages.RevealSpoilers;
import com.magiii.televipnext.features.messages.SaveEditsHistory;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.SecretMediaSave;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.other.TelePremium;
import com.magiii.televipnext.features.media.VoiceToMusicHook;
import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.features.messages.AutoSplitHooks;
import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.ForwardedMessageDate;
import com.magiii.televipnext.features.chats.AutoForwardConfig;
import com.magiii.televipnext.features.chats.AutoForwardHooks;
import com.magiii.televipnext.features.chats.AutoReplyConfig;
import com.magiii.televipnext.features.chats.AutoReplyHooks;
import com.magiii.televipnext.features.chats.ChatHistoryExporter;
import com.magiii.televipnext.features.chats.ChatMuteGuardHooks;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.ChatUxHooks;
import com.magiii.televipnext.features.chats.FixStuckMentions;
import com.magiii.televipnext.features.chats.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.NotificationGuardHooks;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightHooks;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.features.messages.MessageMenuHooks;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.features.messages.ShowDeletedMessages;
import com.magiii.televipnext.features.notes.ChatNotesHooks;
import com.magiii.televipnext.features.other.AlwaysSaveMedia;
import com.magiii.televipnext.features.other.CopyNameHook;
import com.magiii.televipnext.features.other.EditOnlineTextView;
import com.magiii.televipnext.features.other.ChatHook;
import com.magiii.televipnext.features.ai.AiFeatureBootstrap;
import com.magiii.televipnext.features.other.ShowProfileIdDc;
import com.magiii.televipnext.features.other.SuppressLanguagePopup;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;


public class ConfigManager {
    

    private static final List<ConfigItem> items = new ArrayList<>();
    private static volatile boolean allowNativeClientFeatures = false;
    private static boolean baseHooksInstalled = false;


    // Tab 0 — Privacy: Ghost Mode
    public static ConfigItem ghostModeSettings;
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
    public static ConfigItem ghostOptionsAndExceptions;
    public static ConfigItem onlineInfo;

    // Tab 0 — Privacy: Privacy & Protection
    public static ConfigItem privacyProtectionSettings;
    public static ConfigItem privacyShield;
    public static ConfigItem hiddenChatsVault;
    public static ConfigItem hidePhone;
    public static ConfigItem cleanTrackingLinks;
    public static ConfigItem hideSponsoredAds;
    public static ConfigItem hideProxySponsor;
    public static ConfigItem hidePromoBanners;
    public static ConfigItem hideRecommendations;
    public static ConfigItem hidePremiumClutter;
    public static ConfigItem blockAdsGroup;
    public static ConfigItem bypassPlayStoreRestrictions;
    public static ConfigItem disableAppLogging;

    public static ConfigItem shadows;

    // Tab 1 — Chats: Messages
    public static ConfigItem messages;
    public static ConfigItem showDeletedPrivate;
    public static ConfigItem showDeletedGroups;
    public static ConfigItem showDeletedChannels;
    public static ConfigItem showDeletedMessages;
    public static ConfigItem saveEditsHistory;
    public static ConfigItem messageFilters;
    public static ConfigItem translatorProvider;
    public static ConfigItem privateChatNotes;
    public static ConfigItem showMessageId;
    public static ConfigItem showTimeSeconds;
    public static ConfigItem showForwardedDate;
    public static ConfigItem showOutgoingReadTime;
    public static ConfigItem messageMetadataGroup;
    public static ConfigItem customMessageTimeFormat;

    // Tab 1 — Chats: Sending & Interaction
    public static ConfigItem sendingInteractionSettings;
    public static ConfigItem confirmBeforeSending;
    public static ConfigItem autoSplitLongMessages;
    public static ConfigItem messageContextMenu;
    public static ConfigItem keywordHighlight;
    public static ConfigItem autoReply;
    public static ConfigItem autoForward;
    public static ConfigItem notificationGuard;
    public static ConfigItem chatUxPack;
    public static ConfigItem lockMuteToggle;
    public static ConfigItem hideBottomMuteBar;
    public static ConfigItem sayWhereCopyCameFrom;
    public static ConfigItem revealSpoilers;

    // Tab 1 — Chats: Media & Saving
    public static ConfigItem media;
    public static ConfigItem preventMedia;
    public static ConfigItem secretMediaSave;
    public static ConfigItem secretMediaReportViewedKeepLocal;
    public static ConfigItem secretMediaGroup;
    public static ConfigItem removesContentSaving;
    public static ConfigItem enableSavingStories;
    public static ConfigItem enableVoiceMessageSaving;
    public static ConfigItem extraMediaSavingGroup;
    public static ConfigItem showMediaFileSize;
    public static ConfigItem playbackPack;
    public static ConfigItem customStoragePath;

    // Tab 2 — Appearance: Liquid Glass
    public static ConfigItem liquidGlassSettings;
    public static ConfigItem liquidGlass;

    // Tab 2 — Appearance: Display & Profiles
    public static ConfigItem displayFormattingSettings;
    public static ConfigItem customAppFont;
    public static ConfigItem showUserID;
    public static ConfigItem profileIdAtTop;
    public static ConfigItem peerBadges;
    public static ConfigItem disableNumberRounding;
    public static ConfigItem customCalendar;

    // Tab 2 — Appearance: Interface & Navigation
    public static ConfigItem interfaceLayoutSettings;
    public static ConfigItem chatListUx;
    public static ConfigItem hideBottomBarTabs;
    public static ConfigItem hideStoriesChatList;
    public static ConfigItem hideStoriesRings;
    public static ConfigItem hideStoriesProfile;
    public static ConfigItem disableStoriesPosting;
    public static ConfigItem hideStoriesGroup;
    public static ConfigItem disableChannelSwipeBack;
    public static ConfigItem disableProfileSwipeBack;
    public static ConfigItem disableNextChannel;
    public static ConfigItem disableGesturesGroup;
    public static ConfigItem hideNewChatButton;
    public static ConfigItem hideStoryCameraFab;
    public static ConfigItem quickSettingsInMainMenu;
    public static ConfigItem hidePinnedMessages;
    public static ConfigItem alwaysShowProxy;
    public static ConfigItem alwaysShowDownloads;

    // Tab 3 — Tools: Connections
    public static ConfigItem connections;
    public static ConfigItem downloadSpeed;
    public static ConfigItem uploadSpeed;
    public static ConfigItem proxyScraper;
    public static ConfigItem proxyPauseOnVpn;
    public static ConfigItem showCallPeerInfo;

    // Tab 3 — Tools: Telegram Premium
    public static ConfigItem premiumSettings;
    public static ConfigItem localPremiumStatus;
    public static ConfigItem customDefaultFolder;
    public static ConfigItem unlimitedPinnedChats;

    // Tab 3 — Tools: System & Fixes
    public static ConfigItem systemFixesSettings;
    public static ConfigItem pauseTeleVipHooks;
    public static ConfigItem hideUpdateApp;
    public static ConfigItem suppressLanguagePopup;
    public static ConfigItem fixStuckMentions;
    public static ConfigItem fixTLError;

    // Tab 3 — Tools: Actions
    public static ConfigItem btnChannel;
    public static ConfigItem btnRestartApp;
    public static ConfigItem btnFactoryReset;

    public static void loadAndRead(){
        ConfigPreferences.init();
        load();
    }

    public static void load() {
        items.clear();
        allowNativeClientFeatures = ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.AllowNativeClientFeatures);
        shadows = new ConfigItem(ConfigItem.DIVIDER);

        // =====================================================================
        // TAB 0 — PRIVACY: Ghost Mode
        // =====================================================================
        GhostConfig.ensureDefaultsIfNeeded();
        ghostModeSettings = new ConfigItem(ConfigItem.HEADER, Keys.GhostModeSettings);
        items.add(ghostModeSettings);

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
        items.add(hideSeen);

        List<ConfigItem> childrenHideTyping = new ArrayList<>();
        hideTypingText = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideTypingText, ConfigPreferences.getBoolean(Keys.HideTypingText), onGhostToggleChanged));
        hideTypingMedia = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideTypingMedia, ConfigPreferences.getBoolean(Keys.HideTypingMedia), onGhostToggleChanged));
        childrenHideTyping.add(hideTypingText);
        childrenHideTyping.add(hideTypingMedia);
        hideTyping = bindNative(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideTyping, childrenHideTyping));
        items.add(hideTyping);

        hideStoryView = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideStoryView, ConfigPreferences.getBoolean(Keys.HideStoryView), onGhostToggleChanged));
        items.add(hideStoryView);

        hideOnline = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideOnline, false, ConfigPreferences.getBoolean(Keys.HideOnline), () -> {
            GhostMode.init();
            if (hideOnline != null && hideOnline.isEnable() && !GhostConfig.isMasterPaused()) {
                GhostActions.sendOfflineNow(com.magiii.televipnext.virtuals.messenger.UserConfig.getSelectedAccount());
            }
            GhostConfig.notifyUiStateChanged();
        }));
        items.add(hideOnline);

        // Sub-options hosted inside GhostModeSheet (Options & Exceptions)
        markReadAfterSend = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.MarkReadAfterSend, ConfigPreferences.getBoolean(Keys.MarkReadAfterSend), onGhostToggleChanged));
        markReadOnReaction = new ConfigItem(ConfigItem.SWITCH, Keys.MarkReadOnReaction, ConfigPreferences.getBoolean(Keys.MarkReadOnReaction), onGhostToggleChanged);
        ghostQuickToggle = new ConfigItem(ConfigItem.SWITCH, Keys.GhostQuickToggle,
                !ConfigPreferences.contains(Keys.GhostQuickToggle) || ConfigPreferences.getBoolean(Keys.GhostQuickToggle),
                onGhostToggleChanged);
        ghostChatIndicator = new ConfigItem(ConfigItem.SWITCH, Keys.GhostChatIndicator,
                !ConfigPreferences.contains(Keys.GhostChatIndicator) || ConfigPreferences.getBoolean(Keys.GhostChatIndicator),
                onGhostToggleChanged);

        ghostOptionsAndExceptions = new ConfigItem(ConfigItem.TEXT, Keys.GhostOptionsAndExceptions, false, onGhostToggleChanged);
        items.add(ghostOptionsAndExceptions);

        onlineInfo = new ConfigItem(ConfigItem.INFO, Keys.OfflineVisibilityInfo);
        items.add(onlineInfo);
        items.add(shadows);

        // =====================================================================
        // TAB 0 — PRIVACY: Privacy & Protection
        // =====================================================================
        privacyProtectionSettings = new ConfigItem(ConfigItem.HEADER, Keys.PrivacyProtectionSettings);
        items.add(privacyProtectionSettings);

        privacyShield = new ConfigItem(ConfigItem.TEXT, Keys.PrivacyShield, PrivacyShieldConfig.isEnabled(), PrivacyShieldHooks::init);
        items.add(privacyShield);

        hiddenChatsVault = new ConfigItem(ConfigItem.TEXT, Keys.HiddenChatsVault, HiddenChatsConfig.isEnabled(), HiddenChatsHooks::init);
        if (!HiddenChatsConfig.isStealthHiddenInSettings()) {
            items.add(hiddenChatsVault);
        }

        hidePhone = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.HidePhone, false, HidePhone::init));
        items.add(hidePhone);

        cleanTrackingLinks = new ConfigItem(ConfigItem.TEXT, Keys.CleanTrackingLinks, CleanLinksConfig.isEnabled(), CleanLinksHooks::init);
        items.add(cleanTrackingLinks);

        List<ConfigItem> childrenBlockAds = new ArrayList<>();
        hideSponsoredAds = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideSponsoredAds,
                ConfigPreferences.getBoolean(Keys.HideSponsoredAds), HideSponsoredAds::init));
        hideProxySponsor = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideProxySponsor, true,
                ConfigPreferences.getBoolean(Keys.HideProxySponsor), HideProxySponsor::init));
        hidePromoBanners = new ConfigItem(ConfigItem.SWITCH, Keys.HidePromoBanners,
                ConfigPreferences.getBoolean(Keys.HidePromoBanners), HideSponsoredAds::init);
        hideRecommendations = new ConfigItem(ConfigItem.SWITCH, Keys.HideRecommendations,
                ConfigPreferences.getBoolean(Keys.HideRecommendations), HideSponsoredAds::init);
        hidePremiumClutter = new ConfigItem(ConfigItem.SWITCH, Keys.HidePremiumClutter,
                ConfigPreferences.getBoolean(Keys.HidePremiumClutter), HidePremiumClutter::init);
        childrenBlockAds.add(hideSponsoredAds);
        childrenBlockAds.add(hideProxySponsor);
        childrenBlockAds.add(hidePromoBanners);
        childrenBlockAds.add(hideRecommendations);
        childrenBlockAds.add(hidePremiumClutter);
        blockAdsGroup = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.BlockAdsGroup, childrenBlockAds);
        items.add(blockAdsGroup);

        bypassPlayStoreRestrictions = new ConfigItem(ConfigItem.SWITCH, Keys.BypassPlayStoreRestrictions,
                ConfigPreferences.getBoolean(Keys.BypassPlayStoreRestrictions), BypassRestrictionsHook::init);
        items.add(bypassPlayStoreRestrictions);

        disableAppLogging = new ConfigItem(ConfigItem.SWITCH, Keys.DisableAppLogging, true,
                ConfigPreferences.getBoolean(Keys.DisableAppLogging), DisableAppLogging::init);
        items.add(disableAppLogging);
        items.add(shadows);

        // =====================================================================
        // TAB 1 — CHATS: Messages
        // =====================================================================
        messages = new ConfigItem(ConfigItem.HEADER, Keys.MessagesSettings);
        items.add(messages);

        showDeletedPrivate = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedPrivate, ConfigPreferences.getBoolean(Keys.ShowDeletedPrivate), ShowDeletedMessages::init));
        showDeletedGroups = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedGroups, ConfigPreferences.getBoolean(Keys.ShowDeletedGroups), ShowDeletedMessages::init));
        showDeletedChannels = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedChannels, ConfigPreferences.getBoolean(Keys.ShowDeletedChannels), ShowDeletedMessages::init));

        showDeletedMessages = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.ShowDeletedMessages, isShowDeletedAnyEnabled(), ShowDeletedMessages::init));
        items.add(showDeletedMessages);

        saveEditsHistory = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.SaveEditsHistory, ConfigPreferences.getBoolean(Keys.SaveEditsHistory), SaveEditsHistory::init));
        items.add(saveEditsHistory);

        messageFilters = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.MessageFilters, MessageFilterConfig.isEnabled(), MessageFilterHooks::init));
        items.add(messageFilters);

        translatorProvider = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.TranslatorProvider, TranslatorConfig.isEnabled(), TranslatorHooks::init));
        items.add(translatorProvider);

        privateChatNotes = new ConfigItem(ConfigItem.TEXT, Keys.PrivateChatNotes, false, ChatNotesHooks::init);
        items.add(privateChatNotes);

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
        messageMetadataGroup = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.MessageMetadataGroup, childrenMetadata);
        items.add(messageMetadataGroup);

        customMessageTimeFormat = new ConfigItem(ConfigItem.TEXT, Keys.CustomMessageTimeFormat,
                MessageTimeConfig.isEnabled(), MessageTimeModifier::init);
        items.add(customMessageTimeFormat);
        items.add(shadows);

        // =====================================================================
        // TAB 1 — CHATS: Sending & Interaction
        // =====================================================================
        sendingInteractionSettings = new ConfigItem(ConfigItem.HEADER, Keys.SendingInteractionSettings);
        items.add(sendingInteractionSettings);

        confirmBeforeSending = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.ConfirmBeforeSending, ConfirmSendingConfig.isEnabled(), ConfirmSendingHooks::init));
        items.add(confirmBeforeSending);

        autoSplitLongMessages = new ConfigItem(ConfigItem.TEXT, Keys.AutoSplitLongMessages, AutoSplitConfig.isEnabled(), AutoSplitHooks::init);
        items.add(autoSplitLongMessages);

        messageContextMenu = new ConfigItem(ConfigItem.TEXT, Keys.MessageContextMenu, MessageMenuConfig.isEnabled(), MessageMenuHooks::init);
        items.add(messageContextMenu);

        keywordHighlight = new ConfigItem(ConfigItem.TEXT, Keys.KeywordHighlight, KeywordHighlightConfig.isEnabled(), KeywordHighlightHooks::init);
        items.add(keywordHighlight);

        autoReply = new ConfigItem(ConfigItem.TEXT, Keys.AutoReply, AutoReplyConfig.isEnabled(), AutoReplyHooks::init);
        items.add(autoReply);

        autoForward = new ConfigItem(ConfigItem.TEXT, Keys.AutoForward, AutoForwardConfig.isEnabled(), AutoForwardHooks::init);
        items.add(autoForward);

        notificationGuard = new ConfigItem(ConfigItem.TEXT, Keys.NotificationGuard, NotificationGuardConfig.isEnabled(), NotificationGuardHooks::init);
        items.add(notificationGuard);

        chatUxPack = new ConfigItem(ConfigItem.TEXT, Keys.ChatUxPack, ChatUxConfig.isEnabled(), ChatUxHooks::init);
        items.add(chatUxPack);

        lockMuteToggle = new ConfigItem(ConfigItem.SWITCH, Keys.LockMuteToggle, ConfigPreferences.getBoolean(Keys.LockMuteToggle), ChatMuteGuardHooks::init);
        items.add(lockMuteToggle);

        hideBottomMuteBar = new ConfigItem(ConfigItem.SWITCH, Keys.HideBottomMuteBar, ConfigPreferences.getBoolean(Keys.HideBottomMuteBar), ChatMuteGuardHooks::init);
        items.add(hideBottomMuteBar);

        sayWhereCopyCameFrom = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.SayWhereCopyCameFrom, CopyAttributionConfig.isEnabled(), ForwardAsCopyHelper::init));
        items.add(sayWhereCopyCameFrom);

        revealSpoilers = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.RevealSpoilers, ConfigPreferences.getBoolean(Keys.RevealSpoilers), RevealSpoilers::init));
        items.add(revealSpoilers);
        items.add(shadows);

        // =====================================================================
        // TAB 1 — CHATS: Media & Saving
        // =====================================================================
        media = new ConfigItem(ConfigItem.HEADER, Keys.MediaSettings);
        items.add(media);

        List<ConfigItem> childrenSecretMedia = new ArrayList<>();
        preventMedia = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.PreventMedia, ConfigPreferences.getBoolean(Keys.PreventMedia), PreventMedia::init));
        secretMediaSave = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.SecretMediaSave, ConfigPreferences.getBoolean(Keys.SecretMediaSave), SecretMediaSave::init));
        secretMediaReportViewedKeepLocal = new ConfigItem(ConfigItem.SWITCH, Keys.SecretMediaReportViewedKeepLocal,
                ConfigPreferences.getBoolean(Keys.SecretMediaReportViewedKeepLocal), PreventMedia::init);
        childrenSecretMedia.add(preventMedia);
        childrenSecretMedia.add(secretMediaSave);
        childrenSecretMedia.add(secretMediaReportViewedKeepLocal);
        secretMediaGroup = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.SecretMediaGroup, childrenSecretMedia);
        items.add(secretMediaGroup);

        removesContentSaving = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.RemovesContentSaving, ConfigPreferences.getBoolean(Keys.RemovesContentSaving), RemovesContentSaving::init));
        items.add(removesContentSaving);

        List<ConfigItem> childrenExtraSaving = new ArrayList<>();
        enableSavingStories = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.EnableSavingStories, ConfigPreferences.getBoolean(Keys.EnableSavingStories), EnableSavingStories::init));
        enableVoiceMessageSaving = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.EnableVoiceMessageSaving, ConfigPreferences.getBoolean(Keys.EnableVoiceMessageSaving), VoiceToMusicHook::init));
        childrenExtraSaving.add(enableSavingStories);
        childrenExtraSaving.add(enableVoiceMessageSaving);
        extraMediaSavingGroup = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.ExtraMediaSavingGroup, childrenExtraSaving);
        items.add(extraMediaSavingGroup);

        showMediaFileSize = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.ShowMediaFileSize, MediaFileSizeConfig.isEnabled(), ShowMediaFileSize::init));
        items.add(showMediaFileSize);

        playbackPack = new ConfigItem(ConfigItem.TEXT, Keys.PlaybackPack, PlaybackConfig.isEnabled(), PlaybackHooks::init);
        items.add(playbackPack);

        customStoragePath = new ConfigItem(ConfigItem.TEXT, Keys.CustomStoragePath, StoragePathConfig.isEnabled(), StoragePathHooks::init);
        items.add(customStoragePath);
        items.add(shadows);

        // =====================================================================
        // TAB 2 — APPEARANCE: Liquid Glass (immediately beneath App Style)
        // =====================================================================
        liquidGlassSettings = null;
        liquidGlass = null;
        if (LiquidGlass.isSupported()) {
            liquidGlassSettings = new ConfigItem(ConfigItem.HEADER, Keys.LiquidGlassSettings);
            items.add(liquidGlassSettings);

            liquidGlass = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.LiquidGlass, false, LiquidGlass::init));
            items.add(liquidGlass);
            items.add(shadows);
        }

        // =====================================================================
        // TAB 2 — APPEARANCE: Display & Profiles
        // =====================================================================
        displayFormattingSettings = new ConfigItem(ConfigItem.HEADER, Keys.DisplayFormattingSettings);
        items.add(displayFormattingSettings);

        customAppFont = new ConfigItem(ConfigItem.TEXT, Keys.CustomAppFont, CustomFontConfig.isEnabled(), CustomFont::init);
        items.add(customAppFont);

        showUserID = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowUserID, true, ConfigPreferences.getBoolean(Keys.ShowUserID), ShowProfileIdDc::init));
        items.add(showUserID);

        profileIdAtTop = new ConfigItem(ConfigItem.SWITCH, Keys.ProfileIdAtTop,
                !ConfigPreferences.contains(Keys.ProfileIdAtTop) || ConfigPreferences.getBoolean(Keys.ProfileIdAtTop),
                ShowProfileIdDc::init);
        items.add(profileIdAtTop);

        peerBadges = new ConfigItem(ConfigItem.TEXT, Keys.PeerBadges, PeerBadgesConfig.isEnabled(), PeerBadges::init);
        items.add(peerBadges);

        disableNumberRounding = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNumberRounding, "5.3K -> 5300", ConfigPreferences.getBoolean(Keys.DisableNumberRounding), DisableNumberRounding::init));
        items.add(disableNumberRounding);

        customCalendar = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.Calendar, true, HijriDate::init));
        items.add(customCalendar);
        items.add(shadows);

        // =====================================================================
        // TAB 2 — APPEARANCE: Interface & Navigation
        // =====================================================================
        interfaceLayoutSettings = new ConfigItem(ConfigItem.HEADER, Keys.InterfaceLayoutSettings);
        items.add(interfaceLayoutSettings);

        chatListUx = new ConfigItem(ConfigItem.TEXT, Keys.ChatListUx, ChatListUxConfig.isEnabled(), ChatListUxHooks::init);
        items.add(chatListUx);

        hideBottomBarTabs = null;
        if (HideBottomBarTabs.isSupported()) {
            hideBottomBarTabs = bindNative(new ConfigItem(
                    ConfigItem.TEXT,
                    Keys.HideBottomBarTabs,
                    BottomBarTabsConfig.isCustomized(),
                    HideBottomBarTabs::init));
            items.add(hideBottomBarTabs);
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
        hideStoriesGroup = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideStoriesGroup, childrenHideStories);
        items.add(hideStoriesGroup);

        List<ConfigItem> childrenGestures = new ArrayList<>();
        disableChannelSwipeBack = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableChannelSwipeBack, ConfigPreferences.getBoolean(Keys.DisableChannelSwipeBack), DisableChannelSwipeBack::init));
        disableProfileSwipeBack = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableProfileSwipeBack, ConfigPreferences.getBoolean(Keys.DisableProfileSwipeBack), DisableProfileSwipeBack::init));
        disableNextChannel = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNextChannel, ConfigPreferences.getBoolean(Keys.DisableNextChannel), DisableNextChannel::init));
        childrenGestures.add(disableChannelSwipeBack);
        childrenGestures.add(disableProfileSwipeBack);
        childrenGestures.add(disableNextChannel);
        disableGesturesGroup = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.DisableGesturesGroup, childrenGestures);
        items.add(disableGesturesGroup);

        hideNewChatButton = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideNewChatButton,
                ConfigPreferences.getBoolean(Keys.HideNewChatButton), HideNewChatButton::init));
        items.add(hideNewChatButton);

        hideStoryCameraFab = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoryCameraFab,
                ConfigPreferences.getBoolean(Keys.HideStoryCameraFab), HideNewChatButton::init);
        items.add(hideStoryCameraFab);

        quickSettingsInMainMenu = new ConfigItem(ConfigItem.SWITCH, Keys.QuickSettingsInMainMenu,
                !ConfigPreferences.contains(Keys.QuickSettingsInMainMenu) || ConfigPreferences.getBoolean(Keys.QuickSettingsInMainMenu),
                HideBottomBarTabs::init);
        items.add(quickSettingsInMainMenu);

        hidePinnedMessages = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HidePinnedMessages, ConfigPreferences.getBoolean(Keys.HidePinnedMessages), HidePinnedMessages::init));
        items.add(hidePinnedMessages);

        alwaysShowProxy = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.AlwaysShowProxy, false, AlwaysShowProxy::init));
        items.add(alwaysShowProxy);

        alwaysShowDownloads = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.AlwaysShowDownloads,
                ConfigPreferences.getBoolean(Keys.AlwaysShowDownloads), AlwaysShowDownloads::init));
        items.add(alwaysShowDownloads);
        items.add(shadows);

        // =====================================================================
        // TAB 3 — TOOLS: Connections
        // =====================================================================
        connections = new ConfigItem(ConfigItem.HEADER, Keys.ConnectionsSettings);
        items.add(connections);

        downloadSpeed = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.DownloadSpeed, false, DownloadSpeed::init));
        items.add(downloadSpeed);

        uploadSpeed = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.UploadSpeed, ConfigPreferences.getBoolean(Keys.UploadSpeed), UploadSpeed::init));
        items.add(uploadSpeed);

        if (!ConfigPreferences.contains(Keys.ProxyScraper)) {
            ConfigPreferences.putBoolean(Keys.ProxyScraper, true);
        }
        proxyScraper = new ConfigItem(
                ConfigItem.TEXT,
                Keys.ProxyScraper,
                ProxyScraperConfig.isEnabled(),
                ProxyScraper::init);
        items.add(proxyScraper);

        proxyPauseOnVpn = new ConfigItem(ConfigItem.SWITCH, Keys.ProxyPauseOnVpn,
                ConfigPreferences.getBoolean(Keys.ProxyPauseOnVpn), ProxyVpnGuard::init);
        items.add(proxyPauseOnVpn);

        showCallPeerInfo = new ConfigItem(ConfigItem.SWITCH, Keys.ShowCallPeerInfo,
                ConfigPreferences.getBoolean(Keys.ShowCallPeerInfo), CallPeerInfoHook::init);
        items.add(showCallPeerInfo);
        items.add(shadows);

        // =====================================================================
        // TAB 3 — TOOLS: Telegram Premium
        // =====================================================================
        premiumSettings = new ConfigItem(ConfigItem.HEADER, Keys.PremiumSettings);
        items.add(premiumSettings);

        localPremiumStatus = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.LocalPremiumStatus,
                ConfigPreferences.getBoolean(Keys.LocalPremiumStatus), TelePremium::init));
        items.add(localPremiumStatus);

        customDefaultFolder = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.CustomDefaultFolder,
                ConfigPreferences.getBoolean(Keys.CustomDefaultFolder), LocalFolderOrder::init));
        items.add(customDefaultFolder);

        unlimitedPinnedChats = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.UnlimitedPinnedChats,
                ConfigPreferences.getBoolean(Keys.UnlimitedPinnedChats), LocalPinnedChats::init));
        items.add(unlimitedPinnedChats);
        items.add(shadows);

        // =====================================================================
        // TAB 3 — TOOLS: System & Fixes
        // =====================================================================
        systemFixesSettings = new ConfigItem(ConfigItem.HEADER, Keys.SystemFixesSettings);
        items.add(systemFixesSettings);

        pauseTeleVipHooks = new ConfigItem(ConfigItem.SWITCH, Keys.PauseTeleVipHooks, true,
                ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks), null);
        items.add(pauseTeleVipHooks);

        hideUpdateApp = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideUpdateApp, true, ConfigPreferences.getBoolean(Keys.HideUpdateApp), HideUpdateApp::init));
        suppressLanguagePopup = new ConfigItem(ConfigItem.SWITCH, Keys.SuppressLanguagePopup,
                ConfigPreferences.getBoolean(Keys.SuppressLanguagePopup), SuppressLanguagePopup::init);
        fixStuckMentions = new ConfigItem(ConfigItem.SWITCH, Keys.FixStuckMentions,
                ConfigPreferences.getBoolean(Keys.FixStuckMentions), FixStuckMentions::init);
        fixTLError = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.FixTLError, ConfigPreferences.getBoolean(Keys.FixTLError), FixTLError::init));
        items.add(hideUpdateApp);
        items.add(suppressLanguagePopup);
        items.add(fixStuckMentions);
        items.add(fixTLError);
        items.add(shadows);

        // Ensure auto-update check defaults to enabled (controlled in Credits sheet)
        if (!ConfigPreferences.contains(Keys.AutoUpdateCheck)) {
            ConfigPreferences.putBoolean(Keys.AutoUpdateCheck, true);
        }

        btnChannel = new ConfigItem(ConfigItem.TEXT, Keys.DeveloperChannel);
        items.add(btnChannel);
        items.add(shadows);

        btnRestartApp = new ConfigItem(ConfigItem.TEXT, Keys.RestartApp);
        items.add(btnRestartApp);
        items.add(shadows);

        btnFactoryReset = new ConfigItem(ConfigItem.TEXT, Keys.FactoryResetSettings);
        items.add(btnFactoryReset);
        items.add(shadows);

        if (!allowNativeClientFeatures) {
            try {
                Context ctx = Utils.getCurrentActivity();
                if (ctx != null) {
                    reconcileMutualExclusion(ctx);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        readFeature();

    }

    private static ConfigItem bindNative(ConfigItem item) {
        if (item == null || item.getKey() == null) return item;
        NativeFeatureTarget target = NativeFeatureRegistry.resolve(ClientManager.getCurrent(), item.getKey());
        if (target != null) {
            item.setNativeTarget(target);
        }
        return item;
    }

    public static boolean isAllowNativeClientFeatures() {
        return allowNativeClientFeatures;
    }

    public static void setAllowNativeClientFeatures(boolean allow) {
        setAllowNativeClientFeatures(Utils.getCurrentActivity(), allow);
    }

    public static void setAllowNativeClientFeatures(Context context, boolean allow) {
        allowNativeClientFeatures = allow;
        if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.AllowNativeClientFeatures, allow);
        }
        if (!allow && context != null) {
            reconcileMutualExclusion(context);
        }
        syncExpandableParents();
        if (!items.isEmpty()) {
            if (allow) {
                syncToggleableFeatures();
            } else {
                refreshLiveUiFeatures();
            }
        }
    }

    public static boolean isItemActive(ConfigItem item) {
        if (item == null) return false;
        int type = item.getType();
        if (type == ConfigItem.SWITCH) {
            return item.isEnable();
        }
        if (type == ConfigItem.EXPANDABLE_SWITCH) {
            return item.getEnabledActiveSwitchChildCount() > 0;
        }
        if (type == ConfigItem.TEXT) {
            String key = item.getKey();
            if (Keys.ShowDeletedMessages.equals(key)) {
                return isShowDeletedAnyEnabled();
            }
            if (Keys.GhostOptionsAndExceptions.equals(key)) {
                return (markReadAfterSend != null && markReadAfterSend.isEnable())
                        || (markReadOnReaction != null && markReadOnReaction.isEnable())
                        || (ghostQuickToggle != null && ghostQuickToggle.isEnable())
                        || (ghostChatIndicator != null && ghostChatIndicator.isEnable());
            }
            if (Keys.HideBottomBarTabs.equals(key)) {
                return BottomBarTabsConfig.isCustomized();
            }
            if (Keys.MessageFilters.equals(key)) {
                return MessageFilterConfig.isEnabled();
            }
            if (Keys.TranslatorProvider.equals(key)) {
                return TranslatorConfig.isEnabled();
            }
            if (Keys.HidePhone.equals(key)
                    || Keys.DownloadSpeed.equals(key)
                    || Keys.AlwaysShowProxy.equals(key)
                    || Keys.Calendar.equals(key)) {
                return item.getIntValue() > 0;
            }
            return item.isEnable() || item.getIntValue() > 0;
        }
        return false;
    }

    public static boolean sameNativeTarget(NativeFeatureTarget a, NativeFeatureTarget b) {
        if (a == null || b == null) return false;
        if (a == b) return true;
        return a.hasSameDestination(b)
                && Objects.equals(a.nativeConfigBinding, b.nativeConfigBinding);
    }

    public static List<NativeFeatureTarget> collectNativeTargets(ConfigItem item) {
        List<NativeFeatureTarget> out = new ArrayList<>();
        if (item == null) return out;
        addUniqueTarget(out, item.getNativeTarget());
        List<ConfigItem> children = item.getChildren();
        if (children != null) {
            for (ConfigItem c : children) {
                if (c != null && c.getType() == ConfigItem.SWITCH) {
                    addUniqueTarget(out, c.getNativeTarget());
                }
            }
        }
        if (Keys.ShowDeletedMessages.equals(item.getKey())) {
            if (showDeletedPrivate != null && showDeletedPrivate.isEnable()) {
                addUniqueTarget(out, showDeletedPrivate.getNativeTarget());
            }
            if (showDeletedGroups != null && showDeletedGroups.isEnable()) {
                addUniqueTarget(out, showDeletedGroups.getNativeTarget());
            }
            if (showDeletedChannels != null && showDeletedChannels.isEnable()) {
                addUniqueTarget(out, showDeletedChannels.getNativeTarget());
            }
        }
        if (Keys.GhostOptionsAndExceptions.equals(item.getKey())
                && markReadAfterSend != null && markReadAfterSend.isEnable()) {
            addUniqueTarget(out, markReadAfterSend.getNativeTarget());
        }
        return out;
    }

    private static void addUniqueTarget(List<NativeFeatureTarget> out, NativeFeatureTarget target) {
        if (target == null) return;
        for (NativeFeatureTarget existing : out) {
            if (sameNativeTarget(existing, target)) {
                return;
            }
        }
        out.add(target);
    }

    public static boolean disableTeleVipItem(ConfigItem item) {
        if (item == null) return false;
        int type = item.getType();
        if (type == ConfigItem.SWITCH) {
            if (!item.isEnable()) return false;
            item.setEnable(false);
            item.run();
            syncExpandableParents();
            syncShowDeletedMaster();
            refreshLiveUiForKey(item.getKey());
            return true;
        }
        if (type == ConfigItem.EXPANDABLE_SWITCH) {
            boolean changed = false;
            List<ConfigItem> children = item.getChildren();
            if (children != null) {
                for (ConfigItem c : children) {
                    if (c != null && c.getType() == ConfigItem.SWITCH && c.isEnable()) {
                        c.setEnable(false);
                        c.run();
                        refreshLiveUiForKey(c.getKey());
                        changed = true;
                    }
                }
            }
            if (item.isEnable()) {
                item.setEnable(false);
                changed = true;
            }
            item.syncEnableFromChildren();
            return changed;
        }
        if (type == ConfigItem.TEXT) {
            String key = item.getKey();
            if (Keys.ShowDeletedMessages.equals(key)) {
                boolean changed = false;
                for (ConfigItem scope : new ConfigItem[]{showDeletedPrivate, showDeletedGroups, showDeletedChannels}) {
                    if (scope != null && scope.isEnable()) {
                        scope.setEnable(false);
                        changed = true;
                    }
                }
                if (item.isEnable()) {
                    item.setEnable(false);
                    changed = true;
                }
                return changed;
            }
            if (Keys.HideBottomBarTabs.equals(key)) {
                if (!BottomBarTabsConfig.isCustomized() && !item.isEnable()) return false;
                BottomBarTabsConfig.resetToDefaults();
                item.setEnable(false);
                refreshLiveUiForKey(key);
                return true;
            }
            if (Keys.MessageFilters.equals(key)) {
                if (!MessageFilterConfig.isEnabled() && !item.isEnable()) return false;
                MessageFilterConfig.setEnabled(false);
                item.setEnable(false);
                refreshLiveUiForKey(key);
                return true;
            }
            if (Keys.TranslatorProvider.equals(key)) {
                if (!TranslatorConfig.isEnabled() && !item.isEnable()) return false;
                TranslatorConfig.State st = TranslatorConfig.getMutableCopy();
                st.enabled = false;
                TranslatorConfig.saveState(st);
                item.setEnable(false);
                return true;
            }
            if (Keys.ConfirmBeforeSending.equals(key)) {
                if (!ConfirmSendingConfig.isEnabled() && !item.isEnable()) return false;
                ConfirmSendingConfig.setEnabled(false);
                item.setEnable(false);
                return true;
            }
            if (Keys.AutoSplitLongMessages.equals(key)) {
                if (!AutoSplitConfig.isEnabled() && !item.isEnable()) return false;
                AutoSplitConfig.State st = AutoSplitConfig.load().copy();
                st.enabled = false;
                AutoSplitConfig.save(st);
                item.setEnable(false);
                return true;
            }
            if (Keys.CleanTrackingLinks.equals(key)) {
                if (!CleanLinksConfig.isEnabled() && !item.isEnable()) return false;
                CleanLinksConfig.State st = CleanLinksConfig.load().copy();
                st.enabled = false;
                CleanLinksConfig.save(st);
                item.setEnable(false);
                return true;
            }
            if (Keys.HidePhone.equals(key)
                    || Keys.DownloadSpeed.equals(key)
                    || Keys.AlwaysShowProxy.equals(key)
                    || Keys.Calendar.equals(key)) {
                if (item.getIntValue() <= 0) return false;
                item.setIntValue(0);
                item.run();
                refreshLiveUiForKey(key);
                return true;
            }
            if (item.isEnable()) {
                item.setEnable(false);
                item.run();
                refreshLiveUiForKey(key);
                return true;
            }
        }
        return false;
    }

    /**
     * Disables all active TeleVip items that share the given native target (e.g. multiple
     * story switches backed by one client toggle) and returns the affected item keys for UI sync.
     */
    public static Set<String> disableTeleVipItemsForTarget(NativeFeatureTarget target) {
        return disableTeleVipItemsForTarget(items, target);
    }

    static Set<String> disableTeleVipItemsForTarget(List<ConfigItem> rootItems, NativeFeatureTarget target) {
        Set<String> affectedKeys = new LinkedHashSet<>();
        if (target == null || rootItems == null) return affectedKeys;

        for (ConfigItem item : rootItems) {
            if (item == null) continue;
            if (item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                boolean childChanged = false;
                List<ConfigItem> children = item.getChildren();
                if (children != null) {
                    for (ConfigItem child : children) {
                        if (child != null && sameNativeTarget(child.getNativeTarget(), target)
                                && disableTeleVipItem(child)) {
                            if (child.getKey() != null) affectedKeys.add(child.getKey());
                            childChanged = true;
                        }
                    }
                }
                if (sameNativeTarget(item.getNativeTarget(), target) && disableTeleVipItem(item)) {
                    childChanged = true;
                    if (children != null) {
                        for (ConfigItem child : children) {
                            if (child != null && child.getKey() != null) {
                                affectedKeys.add(child.getKey());
                            }
                        }
                    }
                }
                if (childChanged) {
                    item.syncEnableFromChildren();
                    if (item.getKey() != null) affectedKeys.add(item.getKey());
                }
            } else if (sameNativeTarget(item.getNativeTarget(), target)) {
                if (disableTeleVipItem(item) && item.getKey() != null) {
                    affectedKeys.add(item.getKey());
                }
            }
        }

        // Also handle ShowDeletedMessages scopes (not direct children in items list)
        boolean deletedScopeChanged = false;
        for (ConfigItem scope : new ConfigItem[]{showDeletedPrivate, showDeletedGroups, showDeletedChannels}) {
            if (scope != null && sameNativeTarget(scope.getNativeTarget(), target)
                    && disableTeleVipItem(scope)) {
                deletedScopeChanged = true;
            }
        }
        if (deletedScopeChanged) {
            syncShowDeletedMaster();
            affectedKeys.add(Keys.ShowDeletedMessages);
        }
        if (markReadAfterSend != null && sameNativeTarget(markReadAfterSend.getNativeTarget(), target)
                && disableTeleVipItem(markReadAfterSend)) {
            affectedKeys.add(Keys.GhostOptionsAndExceptions);
        }
        return affectedKeys;
    }

    /**
     * Enforces 1-of-2 mutual exclusion when Experimental coexistence mode is OFF:
     * if both TeleVip and the client's native option are currently ON, turns OFF TeleVip's duplicate
     * and returns the affected item keys for UI sync.
     */
    public static Set<String> reconcileMutualExclusion(Context context) {
        if (allowNativeClientFeatures || context == null) return new LinkedHashSet<>();
        Set<String> affectedKeys = reconcileMutualExclusion(
                items, target -> NativeConfigController.getNativeEnabled(context, target));
        if (!affectedKeys.isEmpty()) {
            refreshLiveUiFeatures();
        }
        return affectedKeys;
    }

    static Set<String> reconcileMutualExclusion(
            List<ConfigItem> rootItems, Function<NativeFeatureTarget, Boolean> nativeReader) {
        Set<String> affectedKeys = new LinkedHashSet<>();
        if (allowNativeClientFeatures || rootItems == null || nativeReader == null) {
            return affectedKeys;
        }
        for (ConfigItem item : rootItems) {
            if (item == null) continue;
            if (item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                List<ConfigItem> children = item.getChildren();
                boolean childDisabled = false;
                if (children != null) {
                    for (ConfigItem child : children) {
                        if (child != null && child.hasNativeEquivalent() && isItemActive(child)
                                && Boolean.TRUE.equals(nativeReader.apply(child.getNativeTarget()))) {
                            if (disableTeleVipItem(child)) {
                                if (child.getKey() != null) affectedKeys.add(child.getKey());
                                childDisabled = true;
                            }
                        }
                    }
                }
                if (childDisabled) {
                    item.syncEnableFromChildren();
                    if (item.getKey() != null) affectedKeys.add(item.getKey());
                }
            } else if (item.hasNativeEquivalent() && isItemActive(item)
                    && Boolean.TRUE.equals(nativeReader.apply(item.getNativeTarget()))) {
                if (disableTeleVipItem(item) && item.getKey() != null) {
                    affectedKeys.add(item.getKey());
                }
            }
        }
        boolean deletedChanged = false;
        for (ConfigItem scope : new ConfigItem[]{showDeletedPrivate, showDeletedGroups, showDeletedChannels}) {
            if (scope != null && scope.hasNativeEquivalent() && isItemActive(scope)
                    && Boolean.TRUE.equals(nativeReader.apply(scope.getNativeTarget()))) {
                if (disableTeleVipItem(scope)) {
                    deletedChanged = true;
                }
            }
        }
        if (deletedChanged) {
            syncShowDeletedMaster();
            affectedKeys.add(Keys.ShowDeletedMessages);
        }
        if (markReadAfterSend != null && markReadAfterSend.hasNativeEquivalent()
                && isItemActive(markReadAfterSend)
                && Boolean.TRUE.equals(nativeReader.apply(markReadAfterSend.getNativeTarget()))) {
            if (disableTeleVipItem(markReadAfterSend)) {
                affectedKeys.add(Keys.GhostOptionsAndExceptions);
            }
        }
        return affectedKeys;
    }

    private static void syncShowDeletedMaster() {
        if (showDeletedMessages != null) {
            showDeletedMessages.setEnable(isShowDeletedAnyEnabled());
        }
    }

    private static void syncExpandableParents() {
        for (ConfigItem item : items) {
            if (item != null && item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                item.syncEnableFromChildren();
            }
        }
    }

    public static List<ConfigItem> getItems() {
        return items;
    }

    public static boolean isTeleVipPaused() {
        return pauseTeleVipHooks != null && pauseTeleVipHooks.isEnable();
    }

    public static void readFeature() {
        if (isTeleVipPaused()) {
            Logger.w("TeleVip Next: Safe Mode (Pause TeleVip) is ON — skipping all feature hooks");
            return;
        }
        syncToggleableFeatures();
        if (baseHooksInstalled) return;
        baseHooksInstalled = true;
        try {
            GhostMode.init();
            OutgoingReadTimeHook.init();
            ChatNotesHooks.init();
            HiddenChatsHooks.init();
            EditOnlineTextView.init();
            if (!ClientManager.is(ClientManager.Client.Telegraph)
                    && !ClientManager.is(ClientManager.Client.Nekogram)
                    && !ClientManager.is(ClientManager.Client.Cherrygram)) {
                ChatHook.init();
                CopyNameHook.init();
            }
            AlwaysSaveMedia.init();
            if (ClientManager.is(ClientManager.Client.Telegraph)) {
                Telegraph.removeAd();
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    private static void syncToggleableFeatures() {
        try {
            boolean hidePhoneInited = false;
            for (ConfigItem item : items) {
                if (item == null || item.isNativeBuiltIn()) continue;
                if (item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                    if (item.getChildren() != null) {
                        for (ConfigItem child : item.getChildren()) {
                            if (child != null && !child.isNativeBuiltIn()
                                    && child.getType() == ConfigItem.SWITCH && child.isEnable()) {
                                child.run();
                            }
                        }
                    }
                    continue;
                }
                if (item.getType() != ConfigItem.SWITCH && item.getIntValue() == 0) continue;
                if (item.isEnable() || (item.getType() == ConfigItem.TEXT && item.getIntValue() > 0)) {
                    item.run();
                    if (item == hidePhone) {
                        hidePhoneInited = true;
                    }
                }
            }

            if (alwaysShowProxy != null && !alwaysShowProxy.isNativeBuiltIn()) {
                AlwaysShowProxy.init();
            }
            if (proxyScraper != null && !proxyScraper.isNativeBuiltIn()) {
                ProxyScraper.init();
            }
            if (alwaysShowDownloads != null && !alwaysShowDownloads.isNativeBuiltIn()) {
                AlwaysShowDownloads.init();
            }
            if (unlimitedPinnedChats != null && !unlimitedPinnedChats.isNativeBuiltIn()) {
                LocalPinnedChats.init();
            }
            // Register HidePhone hooks unconditionally (no-op in MODE_OFF) so Experimental mode toggles work without restart.
            if (hidePhone != null && !hidePhoneInited) {
                HidePhone.init();
            }
            if (liquidGlass != null && !liquidGlass.isNativeBuiltIn() && LiquidGlass.isSupported()) {
                LiquidGlass.init();
            }
            if (showUserID != null && !showUserID.isNativeBuiltIn()) {
                ShowProfileIdDc.init();
            }
            if (EnableNewsFeed.isSupported()) {
                EnableNewsFeed.init();
            }
            if (hideBottomBarTabs != null && !hideBottomBarTabs.isNativeBuiltIn()
                    && HideBottomBarTabs.isSupported()) {
                HideBottomBarTabs.init();
            } else if (quickSettingsInMainMenu != null && quickSettingsInMainMenu.isEnable()
                    && HideBottomBarTabs.isSupported()) {
                HideBottomBarTabs.init();
            }
            if ((hideNewChatButton != null && !hideNewChatButton.isNativeBuiltIn())
                    || (hideStoryCameraFab != null && hideStoryCameraFab.isEnable())) {
                HideNewChatButton.init();
            }
            if (MessageTimeConfig.isEnabled()) {
                MessageTimeModifier.init();
            }
            if (hideSponsoredAds != null && !hideSponsoredAds.isNativeBuiltIn()) {
                HideSponsoredAds.init();
            }
            if (showDeletedMessages != null && !showDeletedMessages.isNativeBuiltIn()) {
                if (isShowDeletedAnyEnabled()) {
                    ShowDeletedMessages.init();
                } else {
                    ShowDeletedMessages.initMenuHooks();
                }
            }
            if (messageFilters != null && !messageFilters.isNativeBuiltIn()) {
                MessageFilterHooks.init();
            }
            if (translatorProvider != null && !translatorProvider.isNativeBuiltIn()) {
                TranslatorHooks.init();
            }
            if (MediaFileSizeConfig.isEnabled()) {
                ShowMediaFileSize.init();
            }
            if (PeerBadgesConfig.isEnabled()) {
                PeerBadges.init();
            }
            OneWayContactChecker.init();
            ChatHistoryExporter.init();
            if (ConfirmSendingConfig.isEnabled()) {
                ConfirmSendingHooks.init();
            }
            if (AutoSplitConfig.isEnabled()) {
                AutoSplitHooks.init();
            }
            if (CleanLinksConfig.isEnabled()) {
                CleanLinksHooks.init();
            }
            if (PrivacyShieldConfig.isEnabled()) {
                PrivacyShieldHooks.init();
            }
            if (NotificationGuardConfig.isEnabled()) {
                NotificationGuardHooks.init();
            }
            if (AutoForwardConfig.isEnabled()) {
                AutoForwardHooks.init();
            }
            if (ChatUxConfig.isEnabled()) {
                ChatUxHooks.init();
            }
            if (PlaybackConfig.isEnabled()) {
                PlaybackHooks.init();
            }
            if (ChatListUxConfig.isEnabled() || !com.magiii.televipnext.features.ui.LocalPeerAliasStore.getAllSnapshot().isEmpty()) {
                ChatListUxHooks.init();
            }
            if (ProxyVpnGuard.isEnabled()) {
                ProxyVpnGuard.init();
            }
            if (CustomFontConfig.isEnabled()) {
                CustomFont.init();
            }
            if (StoragePathConfig.isEnabled()) {
                StoragePathHooks.init();
            }
            ForwardAsCopyHelper.init();
            MessageMenuHooks.init();
            if (KeywordHighlightConfig.isEnabled()) {
                KeywordHighlightHooks.init();
            }
            if (AutoReplyConfig.isEnabled()) {
                AutoReplyHooks.init();
            }
            if (ChatMuteGuardHooks.isLockMuteEnabled() || ChatMuteGuardHooks.isHideBottomMuteBarEnabled()) {
                ChatMuteGuardHooks.init();
            }
            if (SuppressLanguagePopup.isEnabled()) {
                SuppressLanguagePopup.init();
            }
            if (FixStuckMentions.isEnabled()) {
                FixStuckMentions.init();
            }
            if (BypassRestrictionsHook.isEnabled()) {
                BypassRestrictionsHook.init();
            }
            if (CallPeerInfoHook.isEnabled()) {
                CallPeerInfoHook.init();
            }
            if (PreventMedia.isReportViewedKeepLocalEnabled()) {
                PreventMedia.init();
            }
            AiFeatureBootstrap.init();
            TelegramAtmosphereHook.init();
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    public static void refreshLiveUiForKey(String key) {
        if (key == null) return;
        try {
            CoreFeatureCatalog.ensureRegistered();
            FeatureRegistry.getDefault().refreshLiveUi(key);
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    private static void refreshLiveUiFeatures() {
        try {
            if (alwaysShowProxy != null && alwaysShowProxy.hasNativeEquivalent()) {
                AlwaysShowProxy.refreshAll();
            }
            if (alwaysShowDownloads != null && alwaysShowDownloads.hasNativeEquivalent()) {
                AlwaysShowDownloads.refreshAll();
            }
            if (hideBottomBarTabs != null && HideBottomBarTabs.isSupported()) {
                HideBottomBarTabs.refreshAll();
            }
            if (hideNewChatButton != null && hideNewChatButton.hasNativeEquivalent()) {
                HideNewChatButton.refreshAll();
            }
            if (liquidGlass != null && liquidGlass.hasNativeEquivalent() && LiquidGlass.isSupported()) {
                LiquidGlass.refreshAll();
            }
            if (hidePhone != null && hidePhone.hasNativeEquivalent()) {
                HidePhone.refreshAll();
            }
            if (messageFilters != null && messageFilters.hasNativeEquivalent()) {
                MessageFilterHooks.refreshVisibleViews();
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    public static boolean isShowDeletedAnyEnabled() {
        return (showDeletedPrivate != null && showDeletedPrivate.isEnable()) ||
                (showDeletedGroups != null && showDeletedGroups.isEnable()) ||
                (showDeletedChannels != null && showDeletedChannels.isEnable());
    }

    public static boolean isGhostMode() {
        return GhostPolicy.isAnyGhostActive()
                || (markReadAfterSend != null && markReadAfterSend.isEnable())
                || (markReadOnReaction != null && markReadOnReaction.isEnable());
    }

}
