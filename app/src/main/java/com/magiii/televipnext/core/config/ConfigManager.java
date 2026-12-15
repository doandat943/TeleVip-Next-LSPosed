package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardHooks;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyHooks;
import com.magiii.televipnext.features.chats.automation.ChatMuteGuardHooks;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.ChatUxHooks;
import com.magiii.televipnext.features.chats.FixStuckMentions;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.chats.automation.SpecialContactsHooks;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.connections.CallPeerInfoHook;
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.connections.callrecord.CallRecordingHooks;
import com.magiii.televipnext.features.connections.DownloadSpeed;
import com.magiii.televipnext.features.connections.proxy.ProxyScraper;
import com.magiii.televipnext.features.connections.proxy.ProxyScraperConfig;
import com.magiii.televipnext.features.connections.proxy.ProxyVpnGuard;
import com.magiii.televipnext.features.connections.UploadSpeed;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.GhostActions;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.ghost.GhostMode;
import com.magiii.televipnext.features.privacy.hidephone.HidePhone;
import com.magiii.televipnext.features.ghost.OutgoingReadTimeHook;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.stories.EnableSavingStories;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.PreventMedia;
import com.magiii.televipnext.features.media.SecretMediaSave;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.media.VoiceToMusicHook;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitHooks;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.time.ForwardedMessageDate;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.messages.RevealSpoilers;
import com.magiii.televipnext.features.messages.edits.SaveEditsHistory;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.forward.CopyAttributionConfig;
import com.magiii.televipnext.features.messages.ZalgoFilterHooks;
import com.magiii.televipnext.features.system.DisableAppLogging;
import com.magiii.televipnext.features.system.FixTLError;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.system.HideUpdateApp;
import com.magiii.televipnext.features.system.LocalPremiumServerGuard;
import com.magiii.televipnext.features.chats.LocalFolderOrder;
import com.magiii.televipnext.features.chats.pinned.LocalPinnedChats;
import com.magiii.televipnext.features.media.RemoveContentSaving;
import com.magiii.televipnext.features.ui.profile.ShowProfileIdDc;
import com.magiii.televipnext.features.system.SuppressLanguagePopup;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.features.system.UnlockAccountLimit;
import com.magiii.televipnext.features.privacy.BypassRestrictionsHook;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.links.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.stories.DisableStories;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceHooks;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxHooks;
import com.magiii.televipnext.features.ui.font.CustomFont;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.features.ui.chatlist.DisableNextChannel;
import com.magiii.televipnext.features.ui.declutter.DisableNumberRounding;
import com.magiii.televipnext.features.ui.chatlist.DisablePredictiveBack;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.declutter.HideNewChatButton;
import com.magiii.televipnext.features.ui.declutter.HidePinnedMessages;
import com.magiii.televipnext.features.ui.declutter.HidePremiumClutter;
import com.magiii.televipnext.features.ui.declutter.HideProxySponsor;
import com.magiii.televipnext.features.ui.declutter.HideSponsoredAds;
import com.magiii.televipnext.features.messages.time.HijriDate;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadges;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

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
    public static volatile ConfigItem hideSeenPrivateChat;
    public static volatile ConfigItem hideSeenGroups;
    public static volatile ConfigItem hideSeenChannel;
    public static volatile ConfigItem hideSeen;
    public static volatile ConfigItem hideTypingText;
    public static volatile ConfigItem hideTypingRecording;
    public static volatile ConfigItem hideTypingMedia;
    public static volatile ConfigItem hideTyping;
    public static volatile ConfigItem hideStoryView;
    public static volatile ConfigItem hideOnline;
    public static volatile ConfigItem markReadAfterSend;
    public static volatile ConfigItem markReadOnReaction;
    public static volatile ConfigItem ghostQuickToggle;
    public static volatile ConfigItem ghostChatIndicator;

    // Tab 0 — Privacy: Privacy & Protection
    public static volatile ConfigItem privacyShield;
    public static volatile ConfigItem hiddenChatsVault;
    public static volatile ConfigItem hidePhone;
    public static volatile ConfigItem cleanTrackingLinks;
    public static volatile ConfigItem hideSponsoredAds;
    public static volatile ConfigItem hideProxySponsor;
    public static volatile ConfigItem hidePromoBanners;
    public static volatile ConfigItem hideRecommendations;
    public static volatile ConfigItem hidePremiumClutter;
    public static volatile ConfigItem bypassPlayStoreRestrictions;
    public static volatile ConfigItem disableAppLogging;
    public static volatile ConfigItem specialContacts;

    // Tab 1 — Chats: Messages
    public static volatile ConfigItem showDeletedPrivate;
    public static volatile ConfigItem showDeletedGroups;
    public static volatile ConfigItem showDeletedChannels;
    public static volatile ConfigItem showDeletedMessages;
    public static volatile ConfigItem saveEditsHistory;
    public static volatile ConfigItem messageFilters;
    public static volatile ConfigItem filterZalgoText;
    public static volatile ConfigItem translatorProvider;
    public static volatile ConfigItem showMessageId;
    public static volatile ConfigItem showTimeSeconds;
    public static volatile ConfigItem showForwardedDate;
    public static volatile ConfigItem showOutgoingReadTime;

    // Tab 1 — Chats: Sending & Interaction
    public static volatile ConfigItem autoSplitLongMessages;
    public static volatile ConfigItem autoForward;
    public static volatile ConfigItem notificationGuard;
    public static volatile ConfigItem chatUxPack;
    public static volatile ConfigItem lockMuteToggle;
    public static volatile ConfigItem revealSpoilers;

    // Tab 1 — Chats: Media & Saving
    public static volatile ConfigItem preventMedia;
    public static volatile ConfigItem secretMediaSave;
    public static volatile ConfigItem secretMediaReportViewedKeepLocal;
    public static volatile ConfigItem removesContentSaving;
    public static volatile ConfigItem enableSavingStories;
    public static volatile ConfigItem enableVoiceMessageSaving;
    public static volatile ConfigItem playbackPack;
    public static volatile ConfigItem customStoragePath;

    // Tab 2 — Appearance: Liquid Glass
    public static volatile ConfigItem liquidGlass;

    // Tab 2 — Appearance: Display & Profiles
    public static volatile ConfigItem customAppFont;
    public static volatile ConfigItem showUserID;
    public static volatile ConfigItem profileIdAtTop;
    public static volatile ConfigItem showProfilePeerInfo;
    public static volatile ConfigItem disableNumberRounding;
    public static volatile ConfigItem customCalendar;

    // Tab 2 — Appearance: Interface & Navigation
    public static volatile ConfigItem chatListUx;
    public static volatile ConfigItem hideBottomBarTabs;
    public static volatile ConfigItem hideStoriesChatList;
    public static volatile ConfigItem hideStoriesRings;
    public static volatile ConfigItem hideStoriesProfile;
    public static volatile ConfigItem disableStoriesPosting;
    public static volatile ConfigItem disableNextChannel;
    public static volatile ConfigItem disablePullToNextTopic;
    public static volatile ConfigItem disablePredictiveBack;
    public static volatile ConfigItem hideNewChatButton;
    public static volatile ConfigItem hideStoryCameraFab;
    public static volatile ConfigItem hidePinnedMessages;
    public static volatile ConfigItem chatAppearancePack;
    public static volatile ConfigItem alwaysShowProxy;
    public static volatile ConfigItem alwaysShowDownloads;

    // Tab 3 — Tools: Connections
    public static volatile ConfigItem downloadSpeed;
    public static volatile ConfigItem uploadSpeed;
    public static volatile ConfigItem proxyScraper;
    public static volatile ConfigItem proxyPauseOnVpn;
    public static volatile ConfigItem showCallPeerInfo;
    public static volatile ConfigItem callRecording;

    // Tab 3 — Tools: Telegram Premium
    public static volatile ConfigItem localPremiumStatus;
    public static volatile ConfigItem localPremiumServerGuard;
    public static volatile ConfigItem customDefaultFolder;
    public static volatile ConfigItem unlimitedPinnedChats;
    public static volatile ConfigItem unlockAccountLimit;

    // Tab 3 — Tools: System & Fixes
    public static volatile ConfigItem pauseTeleVipHooks;

    public static void setPauseTeleVipHooksEnabled(boolean enabled) {
        ConfigItem item = pauseTeleVipHooks;
        if (item != null) {
            item.setEnable(enabled);
        } else if (ConfigPreferences.isInitialized()) {
            ConfigPreferences.putBoolean(Keys.PauseTeleVipHooks, enabled);
        }
    }
    public static volatile ConfigItem hideUpdateApp;
    public static volatile ConfigItem suppressLanguagePopup;
    public static volatile ConfigItem fixStuckMentions;
    public static volatile ConfigItem fixTLError;

    public static void loadAndRead() {
        ConfigPreferences.init();
        load();
    }

    public static synchronized void load() {
        List<ConfigItem> built = new ArrayList<>();
        NativeMutualExclusionEngine.refreshAllowNativeFlagFromPrefs();
        ChatUxConfig.migrateLegacyIfNeeded();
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
        hideTypingRecording = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideTypingRecording, ConfigPreferences.getBoolean(Keys.HideTypingRecording), onGhostToggleChanged));
        hideTypingMedia = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideTypingMedia, ConfigPreferences.getBoolean(Keys.HideTypingMedia), onGhostToggleChanged));
        childrenHideTyping.add(hideTypingText);
        childrenHideTyping.add(hideTypingRecording);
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

        specialContacts = new ConfigItem(ConfigItem.TEXT, Keys.SpecialContactsBtn,
                SpecialContactsStore.getTrackedCount() > 0, SpecialContactsHooks::init);
        built.add(specialContacts);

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
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.BlockAdsGroup, childrenBlockAds));
        built.add(divider);

        // =====================================================================
        // TAB 0 — PRIVACY: Notifications & Mute
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.NotificationsMuteSettings));

        notificationGuard = new ConfigItem(ConfigItem.TEXT, Keys.NotificationGuard, NotificationGuardConfig.isEnabled(), NotificationGuardHooks::init);
        built.add(notificationGuard);

        lockMuteToggle = new ConfigItem(ConfigItem.SWITCH, Keys.LockMuteToggle, ConfigPreferences.getBoolean(Keys.LockMuteToggle), ChatMuteGuardHooks::init);
        built.add(lockMuteToggle);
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

        translatorProvider = new ConfigItem(ConfigItem.TEXT, Keys.TranslatorProvider, TranslatorConfig.isEnabled(), TranslatorHooks::init);
        built.add(translatorProvider);

        revealSpoilers = new ConfigItem(ConfigItem.SWITCH, Keys.RevealSpoilers, ConfigPreferences.getBoolean(Keys.RevealSpoilers), RevealSpoilers::init);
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

        removesContentSaving = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.RemovesContentSaving, ConfigPreferences.getBoolean(Keys.RemovesContentSaving), RemoveContentSaving::init));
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
        enableVoiceMessageSaving = new ConfigItem(ConfigItem.SWITCH, Keys.EnableVoiceMessageSaving, ConfigPreferences.getBoolean(Keys.EnableVoiceMessageSaving), VoiceToMusicHook::init);
        childrenExtraSaving.add(enableSavingStories);
        childrenExtraSaving.add(enableVoiceMessageSaving);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.ExtraMediaSavingGroup, childrenExtraSaving));

        playbackPack = new ConfigItem(ConfigItem.TEXT, Keys.PlaybackPack, PlaybackConfig.isEnabled(), PlaybackHooks::init);
        built.add(playbackPack);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.ShowMediaFileSize, MediaFileSizeConfig.isEnabled(), ShowMediaFileSize::init));

        customStoragePath = new ConfigItem(ConfigItem.TEXT, Keys.CustomStoragePath, StoragePathConfig.isEnabled(), StoragePathHooks::init);
        built.add(customStoragePath);
        built.add(divider);

        // =====================================================================
        // TAB 1 — CHATS: Chat & Sending
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.SendingInteractionSettings));

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.SayWhereCopyCameFrom, CopyAttributionConfig.isEnabled(), ForwardAsCopyHelper::init));

        autoSplitLongMessages = new ConfigItem(ConfigItem.TEXT, Keys.AutoSplitLongMessages, AutoSplitConfig.isEnabled(), AutoSplitHooks::init);
        built.add(autoSplitLongMessages);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.ConfirmBeforeSending, ConfirmSendingConfig.isEnabled(), ConfirmSendingHooks::init));

        chatUxPack = new ConfigItem(ConfigItem.TEXT, Keys.ChatUxPack, ChatUxConfig.isEnabled(), ChatUxHooks::init);
        built.add(chatUxPack);
        built.add(divider);

        // =====================================================================
        // TAB 1 — CHATS: Filters & Automation
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.FiltersAutomationSettings));

        messageFilters = bindNative(new ConfigItem(ConfigItem.TEXT, Keys.MessageFilters, MessageFilterConfig.isEnabled(), MessageFilterHooks::init));
        built.add(messageFilters);

        filterZalgoText = new ConfigItem(ConfigItem.SWITCH, Keys.FilterZalgoText,
                ConfigPreferences.getBoolean(Keys.FilterZalgoText), ZalgoFilterHooks::init);
        built.add(filterZalgoText);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.AutoReply, AutoReplyConfig.isEnabled(), AutoReplyHooks::init));

        autoForward = new ConfigItem(ConfigItem.TEXT, Keys.AutoForward, AutoForwardConfig.isEnabled(), AutoForwardHooks::init);
        built.add(autoForward);
        built.add(divider);

        // =====================================================================
        // TAB 2 — APPEARANCE: Liquid Glass (immediately beneath Design Studio)
        // =====================================================================
        liquidGlass = null;
        if (LiquidGlass.isSupported()) {
            built.add(new ConfigItem(ConfigItem.HEADER, Keys.LiquidGlassSettings));
            liquidGlass = new ConfigItem(ConfigItem.TEXT, Keys.LiquidGlass, false, LiquidGlass::init);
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

        chatAppearancePack = new ConfigItem(ConfigItem.TEXT, Keys.ChatAppearancePack,
                ChatAppearanceConfig.isEnabled(), ChatAppearanceHooks::init);
        built.add(chatAppearancePack);
        built.add(divider);

        // =====================================================================
        // TAB 2 — APPEARANCE: Display & Profiles
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.DisplayFormattingSettings));

        showUserID = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowUserID, ConfigPreferences.getBoolean(Keys.ShowUserID), ShowProfileIdDc::init));
        built.add(showUserID);

        profileIdAtTop = new ConfigItem(ConfigItem.SWITCH, Keys.ProfileIdAtTop,
                !ConfigPreferences.contains(Keys.ProfileIdAtTop) || ConfigPreferences.getBoolean(Keys.ProfileIdAtTop),
                ShowProfileIdDc::init);
        built.add(profileIdAtTop);

        showProfilePeerInfo = new ConfigItem(ConfigItem.SWITCH, Keys.ShowProfilePeerInfo,
                ConfigPreferences.getBoolean(Keys.ShowProfilePeerInfo), ShowProfileIdDc::init);
        built.add(showProfilePeerInfo);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.PeerBadges, PeerBadgesConfig.isEnabled(), PeerBadges::init));

        disableNumberRounding = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNumberRounding, "5.3K -> 5300", ConfigPreferences.getBoolean(Keys.DisableNumberRounding), DisableNumberRounding::init));
        built.add(disableNumberRounding);

        customCalendar = new ConfigItem(ConfigItem.TEXT, Keys.Calendar, true, true, HijriDate::init);
        built.add(customCalendar);

        customAppFont = new ConfigItem(ConfigItem.TEXT, Keys.CustomAppFont, true, CustomFontConfig.isEnabled(), CustomFont::init);
        built.add(customAppFont);
        built.add(divider);

        // =====================================================================
        // TAB 2 — APPEARANCE: Navigation & Shortcuts
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.NavigationShortcutsSettings));

        List<ConfigItem> childrenGestures = new ArrayList<>();
        disableNextChannel = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNextChannel, ConfigPreferences.getBoolean(Keys.DisableNextChannel), DisableNextChannel::init));
        disablePullToNextTopic = new ConfigItem(ConfigItem.SWITCH, Keys.ChatUxDisableNextTopic,
                ConfigPreferences.getBoolean(Keys.ChatUxDisableNextTopic), DisableNextChannel::init);
        disablePredictiveBack = new ConfigItem(ConfigItem.SWITCH, Keys.DisablePredictiveBack, true,
                ConfigPreferences.getBoolean(Keys.DisablePredictiveBack), DisablePredictiveBack::init);
        childrenGestures.add(disableNextChannel);
        childrenGestures.add(disablePullToNextTopic);
        childrenGestures.add(disablePredictiveBack);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.DisableGesturesGroup, childrenGestures));

        alwaysShowProxy = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.AlwaysShowProxy,
                ConfigPreferences.getBoolean(Keys.AlwaysShowProxy), AlwaysShowProxy::init));
        built.add(alwaysShowProxy);

        alwaysShowDownloads = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.AlwaysShowDownloads,
                ConfigPreferences.getBoolean(Keys.AlwaysShowDownloads), AlwaysShowDownloads::init));
        built.add(alwaysShowDownloads);

        built.add(new ConfigItem(ConfigItem.TEXT, Keys.MessageContextMenu, true, null));
        built.add(divider);

        // =====================================================================
        // TAB 3 — TOOLS: Limits & Local Premium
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

        unlimitedPinnedChats = new ConfigItem(ConfigItem.SWITCH, Keys.UnlimitedPinnedChats,
                ConfigPreferences.getBoolean(Keys.UnlimitedPinnedChats), LocalPinnedChats::init);
        built.add(unlimitedPinnedChats);

        customDefaultFolder = new ConfigItem(ConfigItem.SWITCH, Keys.CustomDefaultFolder,
                ConfigPreferences.getBoolean(Keys.CustomDefaultFolder), LocalFolderOrder::init);
        built.add(customDefaultFolder);

        unlockAccountLimit = new ConfigItem(ConfigItem.SWITCH, Keys.UnlockAccountLimit,
                ConfigPreferences.getBoolean(Keys.UnlockAccountLimit), UnlockAccountLimit::init);
        built.add(unlockAccountLimit);

        bypassPlayStoreRestrictions = new ConfigItem(ConfigItem.SWITCH, Keys.BypassPlayStoreRestrictions,
                ConfigPreferences.getBoolean(Keys.BypassPlayStoreRestrictions), BypassRestrictionsHook::init);
        built.add(bypassPlayStoreRestrictions);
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
        built.add(divider);

        // =====================================================================
        // TAB 3 — TOOLS: Calls
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.CallsSettings));

        showCallPeerInfo = new ConfigItem(ConfigItem.SWITCH, Keys.ShowCallPeerInfo,
                ConfigPreferences.getBoolean(Keys.ShowCallPeerInfo), CallPeerInfoHook::init);
        built.add(showCallPeerInfo);

        callRecording = new ConfigItem(ConfigItem.TEXT, Keys.CallRecording,
                CallRecordConfig.isEnabled(), CallRecordingHooks::init);
        built.add(callRecording);
        built.add(divider);

        // =====================================================================
        // TAB 3 — TOOLS: System & Fixes
        // =====================================================================
        built.add(new ConfigItem(ConfigItem.HEADER, Keys.SystemFixesSettings));

        hideUpdateApp = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideUpdateApp, true, ConfigPreferences.getBoolean(Keys.HideUpdateApp), HideUpdateApp::init));
        fixStuckMentions = new ConfigItem(ConfigItem.SWITCH, Keys.FixStuckMentions,
                ConfigPreferences.getBoolean(Keys.FixStuckMentions), FixStuckMentions::init);
        fixTLError = new ConfigItem(ConfigItem.SWITCH, Keys.FixTLError, ConfigPreferences.getBoolean(Keys.FixTLError), FixTLError::init);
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

    static void setItemsForTests(List<ConfigItem> testItems) {
        items = testItems != null ? testItems : Collections.emptyList();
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
