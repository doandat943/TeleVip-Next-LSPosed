package com.magiii.televipnext.core.config;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.clients.Telegraph;
import com.magiii.televipnext.features.ai.AiFeatureBootstrap;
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
import com.magiii.televipnext.features.connections.CallPeerInfoHook;
import com.magiii.televipnext.features.connections.ProxyScraper;
import com.magiii.televipnext.features.connections.ProxyVpnGuard;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.GhostMode;
import com.magiii.televipnext.features.ghost.HidePhone;
import com.magiii.televipnext.features.ghost.OutgoingReadTimeHook;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.login.LoginCompatHooks;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.PreventMedia;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.features.messages.AutoSplitHooks;
import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightHooks;
import com.magiii.televipnext.features.messages.MessageMenuHooks;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.features.messages.ShowDeletedMessages;
import com.magiii.televipnext.features.notes.ChatNotesHooks;
import com.magiii.televipnext.features.media.AlwaysSaveMedia;
import com.magiii.televipnext.features.chats.ChatHook;
import com.magiii.televipnext.features.ui.CopyNameHook;
import com.magiii.televipnext.features.ui.EditOnlineTextView;
import com.magiii.televipnext.features.messages.ForwardAsCopyHelper;
import com.magiii.televipnext.features.chats.LocalPinnedChats;
import com.magiii.televipnext.features.ui.OneWayContactChecker;
import com.magiii.televipnext.features.ui.ShowProfileIdDc;
import com.magiii.televipnext.features.system.SuppressLanguagePopup;
import com.magiii.televipnext.features.privacy.BypassRestrictionsHook;
import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.ChatListUxHooks;
import com.magiii.televipnext.features.ui.CustomFont;
import com.magiii.televipnext.features.ui.CustomFontConfig;
import com.magiii.televipnext.features.ui.EnableNewsFeed;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.HideNewChatButton;
import com.magiii.televipnext.features.ui.HideSponsoredAds;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.features.ui.LocalPeerAliasStore;
import com.magiii.televipnext.features.ui.PeerBadges;
import com.magiii.televipnext.features.ui.PeerBadgesConfig;
import com.magiii.televipnext.features.ui.TelegramAtmosphereHook;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.logging.Logger;

/**
 * Bootstraps TeleVip Next feature hooks cleanly (honoring Safe Mode / {@code PauseTeleVipHooks})
 * and dispatches unified live-UI refreshes through {@link CoreFeatureCatalog} / {@link FeatureRegistry}.
 */
public final class FeatureHookBootstrapper {

    private static volatile boolean baseHooksInstalled = false;

    private FeatureHookBootstrapper() {}

    public static boolean isTeleVipPaused() {
        ConfigItem pauseItem = ConfigManager.pauseTeleVipHooks;
        if (pauseItem != null) {
            return pauseItem.isEnable();
        }
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks);
    }

    public static void readFeature() {
        if (isTeleVipPaused()) {
            Logger.w("TeleVip Next: Safe Mode (PauseTeleVipHooks) is ON — skipping all feature hooks");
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
            LoginCompatHooks.init();
            if (ClientManager.is(ClientManager.Client.Telegraph)) {
                Telegraph.removeAd();
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    public static void syncToggleableFeatures() {
        if (isTeleVipPaused()) {
            return;
        }
        try {
            boolean hidePhoneInited = false;
            for (ConfigItem item : ConfigManager.getItems()) {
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
                    if (item == ConfigManager.hidePhone) {
                        hidePhoneInited = true;
                    }
                }
            }

            if (ConfigManager.alwaysShowProxy != null && !ConfigManager.alwaysShowProxy.isNativeBuiltIn()) {
                AlwaysShowProxy.init();
            }
            if (ConfigManager.proxyScraper != null && !ConfigManager.proxyScraper.isNativeBuiltIn()) {
                ProxyScraper.init();
            }
            if (ConfigManager.alwaysShowDownloads != null && !ConfigManager.alwaysShowDownloads.isNativeBuiltIn()) {
                AlwaysShowDownloads.init();
            }
            if (ConfigManager.unlimitedPinnedChats != null && !ConfigManager.unlimitedPinnedChats.isNativeBuiltIn()) {
                LocalPinnedChats.init();
            }
            // Register HidePhone hooks unconditionally (no-op in MODE_OFF) so live mode toggles work without restart.
            if (ConfigManager.hidePhone != null && !hidePhoneInited) {
                HidePhone.init();
            }
            if (ConfigManager.liquidGlass != null && !ConfigManager.liquidGlass.isNativeBuiltIn() && LiquidGlass.isSupported()) {
                LiquidGlass.init();
            }
            if (ConfigManager.showUserID != null && !ConfigManager.showUserID.isNativeBuiltIn()) {
                ShowProfileIdDc.init();
            }
            if (EnableNewsFeed.isSupported()) {
                EnableNewsFeed.init();
            }
            if (ConfigManager.hideBottomBarTabs != null && !ConfigManager.hideBottomBarTabs.isNativeBuiltIn()
                    && HideBottomBarTabs.isSupported()) {
                HideBottomBarTabs.init();
            } else if (ConfigManager.quickSettingsInMainMenu != null && ConfigManager.quickSettingsInMainMenu.isEnable()
                    && HideBottomBarTabs.isSupported()) {
                HideBottomBarTabs.init();
            }
            if ((ConfigManager.hideNewChatButton != null && !ConfigManager.hideNewChatButton.isNativeBuiltIn())
                    || (ConfigManager.hideStoryCameraFab != null && ConfigManager.hideStoryCameraFab.isEnable())) {
                HideNewChatButton.init();
            }
            if (MessageTimeConfig.isEnabled()) {
                MessageTimeModifier.init();
            }
            if (ConfigManager.hideSponsoredAds != null && !ConfigManager.hideSponsoredAds.isNativeBuiltIn()) {
                HideSponsoredAds.init();
            }
            if (ConfigManager.showDeletedMessages != null && !ConfigManager.showDeletedMessages.isNativeBuiltIn()) {
                if (ConfigManager.isShowDeletedAnyEnabled()) {
                    ShowDeletedMessages.init();
                } else {
                    ShowDeletedMessages.initMenuHooks();
                }
            }
            if (ConfigManager.messageFilters != null && !ConfigManager.messageFilters.isNativeBuiltIn()) {
                MessageFilterHooks.init();
            }
            if (ConfigManager.translatorProvider != null && !ConfigManager.translatorProvider.isNativeBuiltIn()) {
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
            if (ChatListUxConfig.isEnabled()
                    || BottomBarTabsConfig.isSwipeSideMenu()
                    || !LocalPeerAliasStore.getAllSnapshot().isEmpty()) {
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

    public static void refreshAllLiveUi() {
        try {
            CoreFeatureCatalog.ensureRegistered();
            FeatureRegistry.getDefault().refreshAllLiveUi();
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    static void refreshNativeLiveUiFeatures() {
        try {
            CoreFeatureCatalog.ensureRegistered();
            FeatureRegistry reg = FeatureRegistry.getDefault();
            for (ConfigItem item : ConfigManager.getItems()) {
                if (item == null || item.getKey() == null) continue;
                if (item.hasNativeEquivalent() || Keys.HideBottomBarTabs.equals(item.getKey())) {
                    reg.refreshLiveUi(item.getKey());
                }
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }
}
