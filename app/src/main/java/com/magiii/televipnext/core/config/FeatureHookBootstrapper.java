package com.magiii.televipnext.core.config;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.clients.Telegraph;
import com.magiii.televipnext.features.ai.AiFeatureBootstrap;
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
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceHooks;
import com.magiii.televipnext.features.connections.CallPeerInfoHook;
import com.magiii.televipnext.features.connections.callrecord.CallRecordingHooks;
import com.magiii.televipnext.features.connections.proxy.ProxyScraper;
import com.magiii.televipnext.features.connections.proxy.ProxyVpnGuard;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.GhostMode;
import com.magiii.televipnext.features.privacy.hidephone.HidePhone;
import com.magiii.televipnext.features.ghost.OutgoingReadTimeHook;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsHooks;
import com.magiii.televipnext.features.login.LoginCompatHooks;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.PreventMedia;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.menus.ChatMenuHubHooks;
import com.magiii.televipnext.features.menus.MainMenuHubHooks;
import com.magiii.televipnext.features.menus.MessageMenuHubHooks;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitHooks;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.ui.profile.CopyNameHook;
import com.magiii.televipnext.features.ui.profile.EditOnlineTextView;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.chats.pinned.LocalPinnedChats;
import com.magiii.televipnext.features.ui.profile.ShowProfileIdDc;
import com.magiii.televipnext.features.system.SuppressLanguagePopup;
import com.magiii.televipnext.features.system.UnlockAccountLimit;
import com.magiii.televipnext.features.privacy.BypassRestrictionsHook;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.links.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxHooks;
import com.magiii.televipnext.features.ui.font.CustomFont;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.features.ui.chatlist.DisableNextChannel;
import com.magiii.televipnext.features.ui.chatlist.EnableNewsFeed;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.declutter.HideNewChatButton;
import com.magiii.televipnext.features.ui.declutter.HideSponsoredAds;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadges;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.theming.TelegramThemeEngine;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
import com.magiii.televipnext.features.ui.wallpaper.MainWallpaperEngine;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.Logger;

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
        ensureHooked("HiddenChatsHooks", HiddenChatsHooks::init);
        ensureHooked("EditOnlineTextView", EditOnlineTextView::init);
        if (!ClientManager.is(ClientManager.Client.Telegraph)
                && !ClientManager.is(ClientManager.Client.Nekogram)
                && !ClientManager.is(ClientManager.Client.Cherrygram)) {
            ensureHooked("CopyNameHook", CopyNameHook::init);
        }
        ensureHooked("LoginCompatHooks", LoginCompatHooks::init);
        ensureHooked("MainMenuHubHooks", MainMenuHubHooks::init);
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
        boolean liquidGlassInited = false;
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
                if (item == ConfigManager.liquidGlass) {
                    // Defer LiquidGlass#init until after DialogsActivity hooks register below.
                    continue;
                }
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
        if (ConfigManager.unlockAccountLimit != null) ensureHooked("UnlockAccountLimit", UnlockAccountLimit::init);
        // Register HidePhone hooks unconditionally (no-op in MODE_OFF) so live mode toggles work without restart.
        if (ConfigManager.hidePhone != null && !hidePhoneInited) ensureHooked("HidePhone", HidePhone::init);
        if (ConfigManager.showUserID != null || ConfigManager.showProfilePeerInfo != null) {
            ensureHooked("ShowProfileIdDc", ShowProfileIdDc::init);
        }
        if (EnableNewsFeed.isSupported()) ensureHooked("EnableNewsFeed", EnableNewsFeed::init);
        if (HideBottomBarTabs.isSupported()) {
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
        if (ConfirmSendingConfig.isEnabled()) ensureHooked("ConfirmSendingHooks", ConfirmSendingHooks::init);
        if (AutoSplitConfig.isEnabled()) ensureHooked("AutoSplitHooks", AutoSplitHooks::init);
        if (CleanLinksConfig.isEnabled()) ensureHooked("CleanLinksHooks", CleanLinksHooks::init);
        if (PrivacyShieldConfig.isEnabled()) ensureHooked("PrivacyShieldHooks", PrivacyShieldHooks::init);
        if (NotificationGuardConfig.isEnabled()) ensureHooked("NotificationGuardHooks", NotificationGuardHooks::init);
        if (AutoForwardConfig.isEnabled()) ensureHooked("AutoForwardHooks", AutoForwardHooks::init);
        if (ChatUxConfig.isEnabled()) {
            ensureHooked("ChatUxHooks", ChatUxHooks::init);
        }
        if (ChatAppearanceConfig.isEnabled()) {
            ensureHooked("ChatAppearanceHooks", ChatAppearanceHooks::init);
        }
        if (SpecialContactsStore.getTrackedCount() > 0) {
            ensureHooked("SpecialContactsHooks", SpecialContactsHooks::init);
        }
        if (ConfigManager.disablePullToNextTopic != null && ConfigManager.disablePullToNextTopic.isEnable()) {
            ensureHooked(Keys.DisableNextChannel, DisableNextChannel::init);
        }
        if (PlaybackConfig.isEnabled()) ensureHooked("PlaybackHooks", PlaybackHooks::init);
        ensureHooked("ChatListUxHooks", ChatListUxHooks::init);
        if (ProxyVpnGuard.isEnabled()) ensureHooked("ProxyVpnGuard", ProxyVpnGuard::init);
        if (CustomFontConfig.isEnabled()) ensureHooked("CustomFont", CustomFont::init);
        if (StoragePathConfig.isEnabled()) ensureHooked("StoragePathHooks", StoragePathHooks::init);
        ensureHooked("ForwardAsCopyHelper", ForwardAsCopyHelper::init);
        if (AutoReplyConfig.isEnabled()) ensureHooked("AutoReplyHooks", AutoReplyHooks::init);
        if (ChatMuteGuardHooks.isLockMuteEnabled()) {
            ensureHooked("ChatMuteGuardHooks", ChatMuteGuardHooks::init);
        }
        if (SuppressLanguagePopup.isEnabled()) ensureHooked("SuppressLanguagePopup", SuppressLanguagePopup::init);
        if (FixStuckMentions.isEnabled()) ensureHooked("FixStuckMentions", FixStuckMentions::init);
        if (BypassRestrictionsHook.isEnabled()) ensureHooked("BypassRestrictionsHook", BypassRestrictionsHook::init);
        if (CallPeerInfoHook.isEnabled()) ensureHooked("CallPeerInfoHook", CallPeerInfoHook::init);
        if (ConfigManager.callRecording != null) ensureHooked("CallRecordingHooks", CallRecordingHooks::init);
        if (PreventMedia.isReportViewedKeepLocalEnabled()) ensureHooked("PreventMedia", PreventMedia::init);
        ensureHooked("AiFeatureBootstrap", AiFeatureBootstrap::init);
        ensureHooked("TelegramThemeEngine", TelegramThemeEngine::init);
        ensureHooked("ChatWallpaperEngine", ChatWallpaperEngine::init);
        ensureHooked("MainWallpaperEngine", MainWallpaperEngine::init);
        ensureHooked("TelegramAtmosphereHook", TelegramAtmosphereHook::init);
        if (ConfigManager.liquidGlass != null && LiquidGlass.isSupported() && !liquidGlassInited) {
            liquidGlassInited = true;
            ensureHooked("LiquidGlass", LiquidGlass::init);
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
