package com.magiii.televipnext.core.config;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.clients.Telegraph;
import com.magiii.televipnext.features.ai.AiFeatureBootstrap;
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
import com.magiii.televipnext.features.menus.ChatMenuHubHooks;
import com.magiii.televipnext.features.menus.MessageMenuHubHooks;
import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.features.messages.AutoSplitHooks;
import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightHooks;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.features.messages.ShowDeletedMessages;
import com.magiii.televipnext.features.notes.ChatNotesHooks;
import com.magiii.televipnext.features.media.AlwaysSaveMedia;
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

    private static void ensureHooked(String tag, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            Logger.w("TeleVip Next: hook failed [" + tag + "]");
            Logger.e(t);
        }
    }

    public static void readFeature() {
        if (isTeleVipPaused()) {
            Logger.w("TeleVip Next: Safe Mode (PauseTeleVipHooks) is ON — skipping all feature hooks");
            return;
        }
        syncToggleableFeatures();
        if (baseHooksInstalled) return;
        baseHooksInstalled = true;
        ensureHooked("GhostMode", GhostMode::init);
        ensureHooked("OutgoingReadTimeHook", OutgoingReadTimeHook::init);
        ensureHooked("ChatNotesHooks", ChatNotesHooks::init);
        ensureHooked("HiddenChatsHooks", HiddenChatsHooks::init);
        ensureHooked("EditOnlineTextView", EditOnlineTextView::init);
        if (!ClientManager.is(ClientManager.Client.Telegraph)
                && !ClientManager.is(ClientManager.Client.Nekogram)
                && !ClientManager.is(ClientManager.Client.Cherrygram)) {
            ensureHooked("CopyNameHook", CopyNameHook::init);
        }
        ensureHooked("AlwaysSaveMedia", AlwaysSaveMedia::init);
        ensureHooked("LoginCompatHooks", LoginCompatHooks::init);
        ensureHooked("ChatMenuHubHooks", ChatMenuHubHooks::init);
        ensureHooked("MessageMenuHubHooks", MessageMenuHubHooks::init);
        if (ClientManager.is(ClientManager.Client.Telegraph)) {
            ensureHooked("Telegraph.removeAd", Telegraph::removeAd);
        }
    }

    public static void syncToggleableFeatures() {
        if (isTeleVipPaused()) {
            return;
        }
        boolean hidePhoneInited = false;
        for (ConfigItem item : ConfigManager.getItems()) {
            if (item == null) continue;
            if (item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                if (item.getChildren() != null) {
                    for (ConfigItem child : item.getChildren()) {
                        if (child != null && child.getType() == ConfigItem.SWITCH && child.isEnable()) {
                            ensureHooked(child.getKey(), child::run);
                        }
                    }
                }
                continue;
            }
            if (item.getType() != ConfigItem.SWITCH && item.getIntValue() == 0) continue;
            if (item.isEnable() || (item.getType() == ConfigItem.TEXT && item.getIntValue() > 0)) {
                ensureHooked(item.getKey(), item::run);
                if (item == ConfigManager.hidePhone) {
                    hidePhoneInited = true;
                }
            }
        }

        if (ConfigManager.alwaysShowProxy != null) ensureHooked("AlwaysShowProxy", AlwaysShowProxy::init);
        if (ConfigManager.proxyScraper != null) ensureHooked("ProxyScraper", ProxyScraper::init);
        if (ConfigManager.alwaysShowDownloads != null) ensureHooked("AlwaysShowDownloads", AlwaysShowDownloads::init);
        if (ConfigManager.unlimitedPinnedChats != null) ensureHooked("LocalPinnedChats", LocalPinnedChats::init);
        // Register HidePhone hooks unconditionally (no-op in MODE_OFF) so live mode toggles work without restart.
        if (ConfigManager.hidePhone != null && !hidePhoneInited) ensureHooked("HidePhone", HidePhone::init);
        if (ConfigManager.liquidGlass != null && LiquidGlass.isSupported()) ensureHooked("LiquidGlass", LiquidGlass::init);
        if (ConfigManager.showUserID != null) ensureHooked("ShowProfileIdDc", ShowProfileIdDc::init);
        if (EnableNewsFeed.isSupported()) ensureHooked("EnableNewsFeed", EnableNewsFeed::init);
        if ((ConfigManager.hideBottomBarTabs != null
                || (ConfigManager.quickSettingsInMainMenu != null && ConfigManager.quickSettingsInMainMenu.isEnable()))
                && HideBottomBarTabs.isSupported()) {
            ensureHooked("HideBottomBarTabs", HideBottomBarTabs::init);
        }
        if (ConfigManager.hideNewChatButton != null
                || (ConfigManager.hideStoryCameraFab != null && ConfigManager.hideStoryCameraFab.isEnable())) {
            ensureHooked("HideNewChatButton", HideNewChatButton::init);
        }
        if (MessageTimeConfig.isEnabled()) ensureHooked("MessageTimeModifier", MessageTimeModifier::init);
        if (ConfigManager.hideSponsoredAds != null) ensureHooked("HideSponsoredAds", HideSponsoredAds::init);
        if (ConfigManager.showDeletedMessages != null) {
            if (ConfigManager.isShowDeletedAnyEnabled()) {
                ensureHooked("ShowDeletedMessages", ShowDeletedMessages::init);
            } else {
                ensureHooked("ShowDeletedMessages.menu", ShowDeletedMessages::initMenuHooks);
            }
        }
        if (ConfigManager.messageFilters != null) ensureHooked("MessageFilterHooks", MessageFilterHooks::init);
        if (ConfigManager.translatorProvider != null) ensureHooked("TranslatorHooks", TranslatorHooks::init);
        if (MediaFileSizeConfig.isEnabled()) ensureHooked("ShowMediaFileSize", ShowMediaFileSize::init);
        if (PeerBadgesConfig.isEnabled()) ensureHooked("PeerBadges", PeerBadges::init);
        ensureHooked("OneWayContactChecker", OneWayContactChecker::init);
        if (ConfirmSendingConfig.isEnabled()) ensureHooked("ConfirmSendingHooks", ConfirmSendingHooks::init);
        if (AutoSplitConfig.isEnabled()) ensureHooked("AutoSplitHooks", AutoSplitHooks::init);
        if (CleanLinksConfig.isEnabled()) ensureHooked("CleanLinksHooks", CleanLinksHooks::init);
        if (PrivacyShieldConfig.isEnabled()) ensureHooked("PrivacyShieldHooks", PrivacyShieldHooks::init);
        if (NotificationGuardConfig.isEnabled()) ensureHooked("NotificationGuardHooks", NotificationGuardHooks::init);
        if (AutoForwardConfig.isEnabled()) ensureHooked("AutoForwardHooks", AutoForwardHooks::init);
        if (ChatUxConfig.isEnabled()) ensureHooked("ChatUxHooks", ChatUxHooks::init);
        if (PlaybackConfig.isEnabled()) ensureHooked("PlaybackHooks", PlaybackHooks::init);
        if (ChatListUxConfig.isEnabled()
                || BottomBarTabsConfig.isSwipeSideMenu()
                || !LocalPeerAliasStore.getAllSnapshot().isEmpty()) {
            ensureHooked("ChatListUxHooks", ChatListUxHooks::init);
        }
        if (ProxyVpnGuard.isEnabled()) ensureHooked("ProxyVpnGuard", ProxyVpnGuard::init);
        if (CustomFontConfig.isEnabled()) ensureHooked("CustomFont", CustomFont::init);
        if (StoragePathConfig.isEnabled()) ensureHooked("StoragePathHooks", StoragePathHooks::init);
        ensureHooked("ForwardAsCopyHelper", ForwardAsCopyHelper::init);
        if (KeywordHighlightConfig.isEnabled()) ensureHooked("KeywordHighlightHooks", KeywordHighlightHooks::init);
        if (AutoReplyConfig.isEnabled()) ensureHooked("AutoReplyHooks", AutoReplyHooks::init);
        if (ChatMuteGuardHooks.isLockMuteEnabled() || ChatMuteGuardHooks.isHideBottomMuteBarEnabled()) {
            ensureHooked("ChatMuteGuardHooks", ChatMuteGuardHooks::init);
        }
        if (SuppressLanguagePopup.isEnabled()) ensureHooked("SuppressLanguagePopup", SuppressLanguagePopup::init);
        if (FixStuckMentions.isEnabled()) ensureHooked("FixStuckMentions", FixStuckMentions::init);
        if (BypassRestrictionsHook.isEnabled()) ensureHooked("BypassRestrictionsHook", BypassRestrictionsHook::init);
        if (CallPeerInfoHook.isEnabled()) ensureHooked("CallPeerInfoHook", CallPeerInfoHook::init);
        if (PreventMedia.isReportViewedKeepLocalEnabled()) ensureHooked("PreventMedia", PreventMedia::init);
        ensureHooked("AiFeatureBootstrap", AiFeatureBootstrap::init);
        ensureHooked("TelegramAtmosphereHook", TelegramAtmosphereHook::init);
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
