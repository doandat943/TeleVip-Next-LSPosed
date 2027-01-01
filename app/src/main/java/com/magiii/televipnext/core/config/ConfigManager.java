package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.XposedCompat;

import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardHooks;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyHooks;
import com.magiii.televipnext.features.chats.automation.ChatMuteGuardHooks;
import com.magiii.televipnext.features.chats.ChatComposerConfig;
import com.magiii.televipnext.features.chats.ChatComposerHooks;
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
import com.magiii.televipnext.features.media.KeepDisappearingMedia;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.media.VoiceToMusicHook;
import com.magiii.televipnext.features.media.management.MediaManagementFeature;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitHooks;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.time.ForwardedMessageDate;
import com.magiii.televipnext.features.messages.time.DateTimeFormatHooks;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.messages.RevealSpoilers;
import com.magiii.televipnext.features.messages.edits.EditHistory;
import com.magiii.televipnext.features.messages.edits.LocalMessageEditHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionConfig;
import com.magiii.televipnext.features.system.FixTLError;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.system.HideUpdateApp;
import com.magiii.televipnext.features.chats.LocalFavedStickers;
import com.magiii.televipnext.features.chats.LocalFolderOrder;
import com.magiii.televipnext.features.chats.LocalUnlimitedFolders;
import com.magiii.televipnext.features.chats.pinned.LocalPinnedChats;
import com.magiii.televipnext.features.media.UnlockContentSaving;
import com.magiii.televipnext.features.ui.profile.EditOnlineTextView;
import com.magiii.televipnext.features.ui.profile.GroupContactsFirst;
import com.magiii.televipnext.features.ui.profile.ShowProfileIdDc;
import com.magiii.televipnext.features.ui.remarks.ChatRemarksConfig;
import com.magiii.televipnext.features.ui.remarks.ChatRemarksHooks;
import com.magiii.televipnext.features.system.QuietContactsNag;
import com.magiii.televipnext.features.system.SuppressLanguagePopup;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.features.privacy.BypassRestrictionsHook;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.links.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyConfig;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.stories.DisableStories;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenHooks;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
import com.magiii.televipnext.features.ui.chatlist.CustomAppTitle;
import com.magiii.televipnext.features.ui.font.CustomFont;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.features.ui.chatlist.DisableHapticFeedback;
import com.magiii.televipnext.features.ui.chatlist.DisableNextChannel;
import com.magiii.televipnext.features.messages.ZalgoFilterHooks;
import com.magiii.televipnext.features.ui.declutter.DisableNumberRounding;
import com.magiii.televipnext.features.ui.chatlist.DisablePredictiveBack;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.declutter.HideNewChatButton;
import com.magiii.televipnext.features.ui.declutter.HidePremiumClutter;
import com.magiii.televipnext.features.ui.declutter.HideProxySponsor;
import com.magiii.televipnext.features.ui.declutter.HideSponsoredAds;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadges;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.settings.SettingsHook;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Central catalog of TeleVip Next {@link ConfigItem} entries loaded from {@link ConfigPreferences}.
 * Native mutual-exclusion logic lives in {@link NativeMutualExclusionEngine}; hook bootstrapping
 * and unified live-UI refresh dispatch live in {@link FeatureHookBootstrapper}.
 */
public class ConfigManager {

    private static volatile List<ConfigItem> items = Collections.emptyList();
    private static volatile Map<String, ConfigItem> itemsByKey = Collections.emptyMap();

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
    public static volatile ConfigItem hideOnlineStatus;
    public static volatile ConfigItem hideOnlineAfterAction;
    public static volatile ConfigItem hideOnlineReadBadges;
    public static volatile ConfigItem hideOnlineSavedMessages;
    public static volatile ConfigItem hideOnline;
    public static volatile ConfigItem markReadAfterSend;
    public static volatile ConfigItem markReadOnReaction;
    public static volatile ConfigItem ghostQuickToggle;
    public static volatile ConfigItem ghostChatIndicator;

    // Tab 0 — Privacy: Privacy & Protection
    public static volatile ConfigItem hideModuleEntry;
    public static volatile ConfigItem hidePhone;
    public static volatile ConfigItem screenPrivacy;
    public static volatile ConfigItem hideSponsoredAds;
    public static volatile ConfigItem hideProxySponsor;
    public static volatile ConfigItem hidePromoBanners;
    public static volatile ConfigItem hideRecommendations;
    public static volatile ConfigItem hidePremiumClutter;
    public static volatile ConfigItem bypassClientRestrictions;

    // Tab 1 — Chats: Messages
    public static volatile ConfigItem showDeletedPrivate;
    public static volatile ConfigItem showDeletedGroups;
    public static volatile ConfigItem showDeletedChannels;
    public static volatile ConfigItem editHistory;
    public static volatile ConfigItem localMessageEdit;
    public static volatile ConfigItem showMessageId;
    public static volatile ConfigItem showForwardedDate;
    public static volatile ConfigItem showOutgoingReadTime;

    // Tab 1 — Chats: Sending & Interaction
    public static volatile ConfigItem lockMuteToggle;
    public static volatile ConfigItem revealSpoilers;

    // Tab 1 — Chats: Media & Saving
    public static volatile ConfigItem keepDisappearingMedia;
    public static volatile ConfigItem mediaManagement;
    public static volatile ConfigItem mediaSaving;
    public static volatile ConfigItem unlockContentSaving;
    public static volatile ConfigItem enableSavingStories;
    public static volatile ConfigItem enableVoiceMessageSaving;
    public static volatile ConfigItem keepOriginalVideoName;

    // Tab 2 — Appearance: Display & Profiles
    public static volatile ConfigItem profileInfo;
    public static volatile ConfigItem showUserID;
    public static volatile ConfigItem showProfilePeerInfo;
    public static volatile ConfigItem observedLastSeen;
    public static volatile ConfigItem groupContactsFirst;
    public static volatile ConfigItem disableNumberRounding;
    public static volatile ConfigItem filterZalgoText;

    // Tab 2 — Appearance: Interface & Navigation
    public static volatile ConfigItem customAppTitle;
    public static volatile ConfigItem hideStoriesChatList;
    public static volatile ConfigItem hideStoriesRings;
    public static volatile ConfigItem hideStoriesProfile;
    public static volatile ConfigItem disableStoriesPosting;
    public static volatile ConfigItem disableNextChannel;
    public static volatile ConfigItem disableNextTopic;
    public static volatile ConfigItem disablePredictiveBack;
    public static volatile ConfigItem disableHapticFeedback;
    public static volatile ConfigItem hideFloatingButtons;
    public static volatile ConfigItem hideNewChatButton;
    public static volatile ConfigItem hideStoryCameraFab;
    public static volatile ConfigItem topBarShortcuts;
    public static volatile ConfigItem alwaysShowProxy;
    public static volatile ConfigItem alwaysShowDownloads;

    // Tab 3 — Tools: Connections
    public static volatile ConfigItem downloadSpeed;
    public static volatile ConfigItem uploadSpeed;
    public static volatile ConfigItem downloadControls;
    public static volatile ConfigItem sequentialDownloads;
    public static volatile ConfigItem dataSaverHold;
    public static volatile ConfigItem proxyPauseOnVpn;
    public static volatile ConfigItem showCallPeerInfo;

    // Tab 3 — Tools: Local Premium & Limits
    public static volatile ConfigItem localPremium;
    public static volatile ConfigItem customDefaultFolder;
    public static volatile ConfigItem unlimitedFavedStickers;
    public static volatile ConfigItem unlimitedFolders;
    public static volatile ConfigItem unlimitedPinnedChats;

    // Tab 3 — Tools: System & Fixes
    public static volatile ConfigItem hidePrompts;
    public static volatile ConfigItem hideUpdateApp;
    public static volatile ConfigItem suppressLanguagePopup;
    public static volatile ConfigItem quietContactsNag;
    public static volatile ConfigItem fixTLError;

    public static void loadAndRead() {
        ConfigPreferences.init();
        load();
    }

    public static synchronized void load() {
        List<ConfigItem> built = new ArrayList<>();
        NativeMutualExclusionEngine.refreshAllowNativeFlagFromPrefs();

        // =====================================================================
        // PRIVACY: Ghost Mode
        // =====================================================================
        GhostConfig.ensureDefaultsIfNeeded();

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

        Runnable onHideOnlineActionChanged = () -> {
            GhostMode.init();
            if ((hideOnlineStatus != null && hideOnlineStatus.isEnable())
                    || (hideOnlineAfterAction != null && hideOnlineAfterAction.isEnable())) {
                EditOnlineTextView.init();
                if (!GhostConfig.isMasterPaused()) {
                    GhostActions.sendOfflineNow(UserConfig.getSelectedAccount());
                }
            }
            GhostConfig.notifyUiStateChanged();
        };

        List<ConfigItem> childrenHideOnline = new ArrayList<>();
        hideOnlineStatus = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideOnlineStatus, false, ConfigPreferences.getBoolean(Keys.HideOnlineStatus), onHideOnlineActionChanged));
        hideOnlineAfterAction = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideOnlineAfterAction, false, ConfigPreferences.getBoolean(Keys.HideOnlineAfterAction), onHideOnlineActionChanged));
        hideOnlineReadBadges = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideOnlineReadBadges, false, ConfigPreferences.getBoolean(Keys.HideOnlineReadBadges), onGhostToggleChanged));
        hideOnlineSavedMessages = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideOnlineSavedMessages, false, ConfigPreferences.getBoolean(Keys.HideOnlineSavedMessages), onGhostToggleChanged));
        childrenHideOnline.add(hideOnlineStatus);
        childrenHideOnline.add(hideOnlineAfterAction);
        childrenHideOnline.add(hideOnlineReadBadges);
        childrenHideOnline.add(hideOnlineSavedMessages);
        hideOnline = bindNative(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideOnline, childrenHideOnline));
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

        built.add(ConfigItem.module(Keys.GhostMode, ConfigManager::isGhostOptionsAnyEnabled, null));

        // =====================================================================
        // PRIVACY: Privacy & Protection
        // =====================================================================
        built.add(ConfigItem.module(Keys.HiddenChats, HiddenChatsConfig::isEnabled, HiddenChatsHooks::init));

        hideModuleEntry = new ConfigItem(ConfigItem.SWITCH, Keys.HideModuleEntry,
                ConfigPreferences.getBoolean(Keys.HideModuleEntry), SettingsHook::refreshActiveMenus);
        built.add(hideModuleEntry);

        hidePhone = bindNative(new ConfigItem(ConfigItem.PICKER, Keys.HidePhone, false, HidePhone::init));
        built.add(hidePhone);

        screenPrivacy = ConfigItem.module(Keys.ScreenPrivacy, ScreenPrivacyConfig::isActive, null);
        built.add(screenPrivacy);

        built.add(ConfigItem.module(Keys.PrivacyShield, PrivacyShieldConfig::isEnabled, PrivacyShieldHooks::init));

        built.add(ConfigItem.module(Keys.CleanLinks, CleanLinksConfig::isEnabled, CleanLinksHooks::init));

        built.add(ConfigItem.module(Keys.SpecialContacts,
                () -> SpecialContactsStore.getTrackedCount() > 0, SpecialContactsHooks::init));

        // =====================================================================
        // PRIVACY: Ads & Clutter
        // =====================================================================
        List<ConfigItem> childrenBlockAds = new ArrayList<>();
        hideSponsoredAds = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideSponsoredAds,
                ConfigPreferences.getBoolean(Keys.HideSponsoredAds), HideSponsoredAds::init));
        hideProxySponsor = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideProxySponsor, true,
                ConfigPreferences.getBoolean(Keys.HideProxySponsor), HideProxySponsor::init));
        hidePromoBanners = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HidePromoBanners,
                ConfigPreferences.getBoolean(Keys.HidePromoBanners), HideSponsoredAds::init));
        hideRecommendations = new ConfigItem(ConfigItem.SWITCH, Keys.HideRecommendations,
                ConfigPreferences.getBoolean(Keys.HideRecommendations), HideSponsoredAds::init);
        hidePremiumClutter = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HidePremiumClutter,
                ConfigPreferences.getBoolean(Keys.HidePremiumClutter), HidePremiumClutter::init));
        childrenBlockAds.add(hideSponsoredAds);
        childrenBlockAds.add(hideProxySponsor);
        childrenBlockAds.add(hidePromoBanners);
        childrenBlockAds.add(hideRecommendations);
        childrenBlockAds.add(hidePremiumClutter);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.BlockAds, childrenBlockAds));

        // =====================================================================
        // PRIVACY: Notifications & Mute
        // =====================================================================
        built.add(ConfigItem.module(Keys.NotificationGuard, NotificationGuardConfig::isEnabled, NotificationGuardHooks::init));

        lockMuteToggle = new ConfigItem(ConfigItem.SWITCH, Keys.LockMuteToggle, ConfigPreferences.getBoolean(Keys.LockMuteToggle), ChatMuteGuardHooks::init);
        built.add(lockMuteToggle);

        // =====================================================================
        // CHATS: Messages & History
        // =====================================================================
        showDeletedPrivate = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedPrivate, ConfigPreferences.getBoolean(Keys.ShowDeletedPrivate), ShowDeletedMessages::init));
        showDeletedGroups = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedGroups, ConfigPreferences.getBoolean(Keys.ShowDeletedGroups), ShowDeletedMessages::init));
        showDeletedChannels = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowDeletedChannels, ConfigPreferences.getBoolean(Keys.ShowDeletedChannels), ShowDeletedMessages::init));

        built.add(bindNative(ConfigItem.module(
                Keys.DeletedMessages, ConfigManager::isShowDeletedAnyEnabled, ShowDeletedMessages::init)
                .onDisable(ConfigManager::disableDeletedMessageScopes)));

        editHistory = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.EditHistory, ConfigPreferences.getBoolean(Keys.EditHistory), EditHistory::init));
        built.add(editHistory);

        localMessageEdit = new ConfigItem(ConfigItem.SWITCH, Keys.LocalMessageEdit,
                ConfigPreferences.getBoolean(Keys.LocalMessageEdit), () -> {
                    LocalMessageEditHooks.init();
                    MessageTimeModifier.init();
                });
        built.add(localMessageEdit);

        built.add(ConfigItem.module(Keys.Translator,
                () -> TranslatorConfig.getState().hasAnyActiveFeature(), TranslatorHooks::init));

        revealSpoilers = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.RevealSpoilers, ConfigPreferences.getBoolean(Keys.RevealSpoilers), RevealSpoilers::init));
        built.add(revealSpoilers);

        List<ConfigItem> childrenMetadata = new ArrayList<>();
        showMessageId = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowMessageID, ConfigPreferences.getBoolean(Keys.ShowMessageID), MessageTimeModifier::init));
        showForwardedDate = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowForwardedDate, ConfigPreferences.getBoolean(Keys.ShowForwardedDate), ForwardedMessageDate::init));
        showOutgoingReadTime = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowOutgoingReadTime,
                ConfigPreferences.getBoolean(Keys.ShowOutgoingReadTime), OutgoingReadTimeHook::init));
        childrenMetadata.add(showMessageId);
        childrenMetadata.add(showForwardedDate);
        childrenMetadata.add(showOutgoingReadTime);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.MessageMetadata, childrenMetadata));

        // =====================================================================
        // CHATS: Media & Saving
        // =====================================================================
        List<ConfigItem> childrenMediaSaving = new ArrayList<>();
        unlockContentSaving = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.UnlockContentSaving,
                ConfigPreferences.getBoolean(Keys.UnlockContentSaving), UnlockContentSaving::init));
        enableSavingStories = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.EnableSavingStories,
                ConfigPreferences.getBoolean(Keys.EnableSavingStories), EnableSavingStories::init));
        enableVoiceMessageSaving = new ConfigItem(ConfigItem.SWITCH, Keys.EnableVoiceMessageSaving,
                ConfigPreferences.getBoolean(Keys.EnableVoiceMessageSaving), VoiceToMusicHook::init);
        keepOriginalVideoName = new ConfigItem(ConfigItem.SWITCH, Keys.KeepOriginalVideoName,
                ConfigPreferences.getBoolean(Keys.KeepOriginalVideoName), StoragePathHooks::init);
        childrenMediaSaving.add(unlockContentSaving);
        childrenMediaSaving.add(enableSavingStories);
        childrenMediaSaving.add(enableVoiceMessageSaving);
        childrenMediaSaving.add(keepOriginalVideoName);
        mediaSaving = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.MediaSaving, childrenMediaSaving);
        built.add(mediaSaving);

        keepDisappearingMedia = bindNative(new ConfigItem(
                ConfigItem.SWITCH,
                Keys.KeepDisappearingMedia,
                ConfigPreferences.getBoolean(Keys.KeepDisappearingMedia),
                KeepDisappearingMedia::init));
        built.add(keepDisappearingMedia);

        built.add(ConfigItem.module(Keys.Playback, PlaybackConfig::isEnabled, PlaybackHooks::init));

        built.add(ConfigItem.module(Keys.MediaFileSize, MediaFileSizeConfig::isEnabled, ShowMediaFileSize::init));

        mediaManagement = new ConfigItem(
                ConfigItem.SWITCH,
                Keys.MediaManagement,
                true,
                ConfigPreferences.getBoolean(Keys.MediaManagement),
                MediaManagementFeature::init);
        built.add(mediaManagement);

        built.add(bindNative(ConfigItem.module(
                Keys.StoragePath, StoragePathConfig::isEnabled, StoragePathHooks::init)
                .onDisable(() -> {
                    StoragePathConfig.State st = StoragePathConfig.load().copy();
                    st.enabled = false;
                    StoragePathConfig.save(st);
                })));

        // =====================================================================
        // CHATS: Chat & Sending
        // =====================================================================
        built.add(ConfigItem.module(Keys.ForwardAttribution,
                () -> ForwardAttributionConfig.isEnabled() || ForwardAttributionConfig.getDefaultHideSender(),
                ForwardAsCopyHelper::init));

        built.add(ConfigItem.module(Keys.AutoSplit, AutoSplitConfig::isEnabled, AutoSplitHooks::init));

        built.add(ConfigItem.module(Keys.ConfirmSending, ConfirmSendingConfig::isEnabled, ConfirmSendingHooks::init));

        built.add(ConfigItem.module(Keys.ChatComposer, ChatComposerConfig::isEnabled, ChatComposerHooks::init));

        // =====================================================================
        // CHATS: Filters & Automation
        // =====================================================================
        built.add(bindNative(ConfigItem.module(
                Keys.MessageFilters, MessageFilterConfig::isEnabled, MessageFilterHooks::init)
                .onDisable(() -> MessageFilterConfig.setEnabled(false))));

        built.add(ConfigItem.module(Keys.AutoReply, AutoReplyConfig::isEnabled, AutoReplyHooks::init));

        built.add(ConfigItem.module(Keys.AutoForward, AutoForwardConfig::isEnabled, AutoForwardHooks::init));

        // =====================================================================
        // APPEARANCE: Liquid Glass & Layout
        // =====================================================================
        customAppTitle = bindNative(new ConfigItem(ConfigItem.PICKER, Keys.CustomAppTitle, false,
                ChatListHooks::init));
        built.add(customAppTitle);

        built.add(ConfigItem.module(Keys.ChatList, ChatListConfig::isEnabled, ChatListHooks::init));

        if (HideBottomBarTabs.isSupported()) {
            built.add(bindNative(ConfigItem.module(
                    Keys.BottomBarTabs, BottomBarTabsConfig::isCustomized, HideBottomBarTabs::init)
                    .onDisable(BottomBarTabsConfig::resetToDefaults)));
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
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideStories, childrenHideStories));

        List<ConfigItem> childrenFloatingButtons = new ArrayList<>();
        hideNewChatButton = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideNewChatButton,
                ConfigPreferences.getBoolean(Keys.HideNewChatButton), HideNewChatButton::init));
        hideStoryCameraFab = new ConfigItem(ConfigItem.SWITCH, Keys.HideStoryCameraFab,
                ConfigPreferences.getBoolean(Keys.HideStoryCameraFab), HideNewChatButton::init);
        childrenFloatingButtons.add(hideNewChatButton);
        childrenFloatingButtons.add(hideStoryCameraFab);
        hideFloatingButtons = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HideFloatingButtons, childrenFloatingButtons);
        built.add(hideFloatingButtons);

        built.add(ConfigItem.module(Keys.ChatScreen, ChatScreenConfig::isEnabled, ChatScreenHooks::init));

        // =====================================================================
        // APPEARANCE: Display & Profiles
        // =====================================================================
        List<ConfigItem> childrenProfileInfo = new ArrayList<>();
        showUserID = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ShowUserID,
                ConfigPreferences.getBoolean(Keys.ShowUserID), ShowProfileIdDc::init));
        showProfilePeerInfo = new ConfigItem(ConfigItem.SWITCH, Keys.ShowProfilePeerInfo,
                ConfigPreferences.getBoolean(Keys.ShowProfilePeerInfo), ShowProfileIdDc::init);
        if (!ConfigPreferences.contains(Keys.ObservedLastSeen)) {
            ConfigPreferences.putBoolean(Keys.ObservedLastSeen, true);
        }
        observedLastSeen = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ObservedLastSeen,
                ConfigPreferences.getBoolean(Keys.ObservedLastSeen), EditOnlineTextView::init));
        groupContactsFirst = new ConfigItem(ConfigItem.SWITCH, Keys.GroupContactsFirst,
                ConfigPreferences.getBoolean(Keys.GroupContactsFirst), GroupContactsFirst::init);
        childrenProfileInfo.add(showUserID);
        childrenProfileInfo.add(showProfilePeerInfo);
        childrenProfileInfo.add(observedLastSeen);
        childrenProfileInfo.add(groupContactsFirst);
        profileInfo = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.ProfileInfo, childrenProfileInfo);
        built.add(profileInfo);

        built.add(ConfigItem.module(Keys.PeerBadges, PeerBadgesConfig::isEnabled, PeerBadges::init));

        built.add(ConfigItem.module(Keys.ChatRemarks, ChatRemarksConfig::isEnabled, ChatRemarksHooks::init));

        disableNumberRounding = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNumberRounding, "5.3K -> 5300", ConfigPreferences.getBoolean(Keys.DisableNumberRounding), DisableNumberRounding::init));
        built.add(disableNumberRounding);

        filterZalgoText = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.FilterZalgoText,
                ConfigPreferences.getBoolean(Keys.FilterZalgoText), ZalgoFilterHooks::init));
        built.add(filterZalgoText);

        built.add(ConfigItem.module(Keys.MessageTimeFormat, MessageTimeConfig::isEnabled, () -> {
            DateTimeFormatHooks.init();
            MessageTimeModifier.init();
        }));

        built.add(ConfigItem.module(Keys.CustomFont, true, CustomFontConfig::isEnabled, CustomFont::init)
                .restartSnapshot(() -> CustomFontConfig.serialize(CustomFontConfig.load(null))));

        // =====================================================================
        // APPEARANCE: Navigation & Shortcuts
        // =====================================================================
        List<ConfigItem> childrenGestures = new ArrayList<>();
        disableNextChannel = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNextChannel, ConfigPreferences.getBoolean(Keys.DisableNextChannel), DisableNextChannel::init));
        disableNextTopic = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableNextTopic,
                ConfigPreferences.getBoolean(Keys.DisableNextTopic), DisableNextChannel::init));
        disablePredictiveBack = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisablePredictiveBack, true,
                ConfigPreferences.getBoolean(Keys.DisablePredictiveBack), DisablePredictiveBack::init)
                .supportedWhen(DisablePredictiveBack::isSupported, Keys.DisablePredictiveBackRequiresAndroid14));
        disableHapticFeedback = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.DisableHapticFeedback,
                ConfigPreferences.getBoolean(Keys.DisableHapticFeedback), DisableHapticFeedback::init));
        childrenGestures.add(disableNextChannel);
        childrenGestures.add(disableNextTopic);
        childrenGestures.add(disablePredictiveBack);
        childrenGestures.add(disableHapticFeedback);
        built.add(new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.DisableGestures, childrenGestures));

        List<ConfigItem> childrenTopBarShortcuts = new ArrayList<>();
        alwaysShowProxy = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.AlwaysShowProxy,
                ConfigPreferences.getBoolean(Keys.AlwaysShowProxy), AlwaysShowProxy::init));
        alwaysShowDownloads = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.AlwaysShowDownloads,
                ConfigPreferences.getBoolean(Keys.AlwaysShowDownloads), AlwaysShowDownloads::init));
        childrenTopBarShortcuts.add(alwaysShowProxy);
        childrenTopBarShortcuts.add(alwaysShowDownloads);
        topBarShortcuts = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.TopBarShortcuts, childrenTopBarShortcuts);
        built.add(topBarShortcuts);

        // =====================================================================
        // TOOLS: Local Premium
        // =====================================================================
        migrateLegacyLocalPremiumPrefIfNeeded();
        localPremium = bindNative(new ConfigItem(ConfigItem.PICKER, Keys.LocalPremium, false, TelePremium::init));
        built.add(localPremium);

        // =====================================================================
        // TOOLS: Local Limits & Overrides
        // =====================================================================
        unlimitedPinnedChats = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.UnlimitedPinnedChats,
                ConfigPreferences.getBoolean(Keys.UnlimitedPinnedChats), LocalPinnedChats::init));
        built.add(unlimitedPinnedChats);

        customDefaultFolder = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.CustomDefaultFolder,
                ConfigPreferences.getBoolean(Keys.CustomDefaultFolder), LocalFolderOrder::init));
        built.add(customDefaultFolder);

        unlimitedFolders = new ConfigItem(ConfigItem.SWITCH, Keys.UnlimitedFolders,
                ConfigPreferences.getBoolean(Keys.UnlimitedFolders), LocalUnlimitedFolders::init);
        built.add(unlimitedFolders);

        unlimitedFavedStickers = new ConfigItem(ConfigItem.SWITCH, Keys.UnlimitedFavedStickers,
                ConfigPreferences.getBoolean(Keys.UnlimitedFavedStickers), LocalFavedStickers::init);
        built.add(unlimitedFavedStickers);

        bypassClientRestrictions = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.BypassClientRestrictions,
                ConfigPreferences.getBoolean(Keys.BypassClientRestrictions), BypassRestrictionsHook::init));
        built.add(bypassClientRestrictions);

        // =====================================================================
        // TOOLS: Speed & Network
        // =====================================================================
        downloadSpeed = bindNative(new ConfigItem(ConfigItem.PICKER, Keys.DownloadSpeed, false, DownloadSpeed::init));
        built.add(downloadSpeed);

        uploadSpeed = bindNative(new ConfigItem(ConfigItem.PICKER, Keys.UploadSpeed, false, UploadSpeed::init));
        built.add(uploadSpeed);

        List<ConfigItem> childrenDownloadControls = new ArrayList<>();
        sequentialDownloads = new ConfigItem(ConfigItem.SWITCH, Keys.SequentialDownloads,
                ConfigPreferences.getBoolean(Keys.SequentialDownloads), PlaybackHooks::initDownloadControls);
        dataSaverHold = new ConfigItem(ConfigItem.SWITCH, Keys.DataSaverHold,
                ConfigPreferences.getBoolean(Keys.DataSaverHold), PlaybackHooks::initDownloadControls);
        childrenDownloadControls.add(sequentialDownloads);
        childrenDownloadControls.add(dataSaverHold);
        downloadControls = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.DownloadControls, childrenDownloadControls);
        built.add(downloadControls);

        if (!ConfigPreferences.contains(Keys.ProxyScraper)) {
            ConfigPreferences.putBoolean(Keys.ProxyScraper, true);
        }
        built.add(ConfigItem.module(Keys.ProxyScraper, ProxyScraperConfig::isEnabled, ProxyScraper::init));

        proxyPauseOnVpn = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.ProxyPauseOnVpn,
                ConfigPreferences.getBoolean(Keys.ProxyPauseOnVpn), ProxyVpnGuard::init));
        built.add(proxyPauseOnVpn);

        // =====================================================================
        // TOOLS: Calls
        // =====================================================================
        showCallPeerInfo = new ConfigItem(ConfigItem.SWITCH, Keys.ShowCallPeerInfo,
                ConfigPreferences.getBoolean(Keys.ShowCallPeerInfo), CallPeerInfoHook::init);
        built.add(showCallPeerInfo);

        built.add(ConfigItem.module(Keys.CallRecording, CallRecordConfig::isEnabled, CallRecordingHooks::init));

        // =====================================================================
        // TOOLS: System & Fixes
        // =====================================================================
        List<ConfigItem> childrenHidePrompts = new ArrayList<>();
        hideUpdateApp = bindNative(new ConfigItem(ConfigItem.SWITCH, Keys.HideUpdateApp, true,
                ConfigPreferences.getBoolean(Keys.HideUpdateApp), HideUpdateApp::init)
                .lockedEnabledWhen(XposedCompat::isEmbeddedMode, Keys.HideUpdateAppLockedEmbedded));
        suppressLanguagePopup = new ConfigItem(ConfigItem.SWITCH, Keys.SuppressLanguagePopup,
                ConfigPreferences.getBoolean(Keys.SuppressLanguagePopup), SuppressLanguagePopup::init);
        quietContactsNag = new ConfigItem(ConfigItem.SWITCH, Keys.QuietContactsNag,
                ConfigPreferences.getBoolean(Keys.QuietContactsNag), QuietContactsNag::init);
        childrenHidePrompts.add(hideUpdateApp);
        childrenHidePrompts.add(suppressLanguagePopup);
        childrenHidePrompts.add(quietContactsNag);
        hidePrompts = new ConfigItem(ConfigItem.EXPANDABLE_SWITCH, Keys.HidePrompts, childrenHidePrompts);
        built.add(hidePrompts);

        fixTLError = new ConfigItem(ConfigItem.SWITCH, Keys.FixTLError,
                ConfigPreferences.getBoolean(Keys.FixTLError), FixTLError::init);
        built.add(fixTLError);

        // Ensure auto-update check defaults to enabled (controlled in Credits sheet)
        if (!ConfigPreferences.contains(Keys.AutoUpdateCheck)) {
            ConfigPreferences.putBoolean(Keys.AutoUpdateCheck, true);
        }

        items = Collections.unmodifiableList(built);
        itemsByKey = buildItemKeyIndex(built,
                markReadAfterSend, markReadOnReaction, ghostQuickToggle, ghostChatIndicator,
                showDeletedPrivate, showDeletedGroups, showDeletedChannels);

        if (!NativeMutualExclusionEngine.isAllowNativeClientFeatures()) {
            try {
                Context ctx = HostApplicationContext.getApplicationContext();
                if (ctx == null) {
                    ctx = Utils.getCurrentActivity();
                }
                if (ctx != null) {
                    NativeMutualExclusionEngine.reconcileMutualExclusion(ctx, false);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }

        FeatureHookBootstrapper.readFeature();
    }

    static int migrateLegacyLocalPremiumPrefIfNeeded() {
        String intKey = Keys.LocalPremium + "Int";
        if (!ConfigPreferences.isInitialized()) {
            return TelePremium.MODE_OFF;
        }
        if (ConfigPreferences.contains(intKey)) {
            return TelePremium.sanitizeMode(ConfigPreferences.getInt(intKey));
        }
        if (ConfigPreferences.getBoolean(Keys.LocalPremium)) {
            ConfigPreferences.putInt(intKey, TelePremium.MODE_SAFE);
            return TelePremium.MODE_SAFE;
        }
        return TelePremium.MODE_OFF;
    }

    private static ConfigItem bindNative(ConfigItem item) {
        return NativeMutualExclusionEngine.bindNative(item);
    }

    private static boolean isGhostOptionsAnyEnabled() {
        return (markReadAfterSend != null && markReadAfterSend.isEnable())
                || (markReadOnReaction != null && markReadOnReaction.isEnable())
                || (ghostQuickToggle != null && ghostQuickToggle.isEnable())
                || (ghostChatIndicator != null && ghostChatIndicator.isEnable());
    }

    private static void disableDeletedMessageScopes() {
        for (ConfigItem scope : new ConfigItem[]{showDeletedPrivate, showDeletedGroups, showDeletedChannels}) {
            if (scope != null && scope.isEnable()) {
                scope.setEnable(false);
            }
        }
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

    public static ConfigItem getItem(String key) {
        return key != null ? itemsByKey.get(key) : null;
    }

    static void setItemsForTests(List<ConfigItem> testItems) {
        List<ConfigItem> safe = testItems != null ? testItems : Collections.emptyList();
        items = safe;
        itemsByKey = buildItemKeyIndex(safe);
    }

    private static Map<String, ConfigItem> buildItemKeyIndex(List<ConfigItem> rootItems, ConfigItem... extras) {
        Map<String, ConfigItem> map = new HashMap<>();
        if (rootItems != null) {
            for (ConfigItem item : rootItems) {
                indexConfigItem(map, item);
            }
        }
        if (extras != null) {
            for (ConfigItem extra : extras) {
                indexConfigItem(map, extra);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    private static void indexConfigItem(Map<String, ConfigItem> map, ConfigItem item) {
        if (item == null) return;
        String k = item.getKey();
        if (k != null && !k.isEmpty()) {
            map.putIfAbsent(k, item);
        }
        List<ConfigItem> children = item.getChildren();
        if (children != null) {
            for (ConfigItem child : children) {
                indexConfigItem(map, child);
            }
        }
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
