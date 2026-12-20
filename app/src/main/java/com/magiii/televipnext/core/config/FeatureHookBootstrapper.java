package com.magiii.televipnext.core.config;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.clients.Telegraph;
import com.magiii.televipnext.features.ai.hooks.AiChatCatchupHooks;
import com.magiii.televipnext.features.ai.hooks.AiPhotoViewerHooks;
import com.magiii.televipnext.features.ai.hooks.NativeTelegramAiHooks;
import com.magiii.televipnext.features.ai.tools.AiMcpClient;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardHooks;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyHooks;
import com.magiii.televipnext.features.chats.automation.ChatMuteGuardHooks;
import com.magiii.televipnext.features.chats.ChatComposerConfig;
import com.magiii.televipnext.features.chats.ChatComposerHooks;
import com.magiii.televipnext.features.chats.FixStuckMentions;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.chats.automation.SpecialContactsHooks;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenHooks;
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
import com.magiii.televipnext.features.media.KeepDisappearingMedia;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.menus.ChatMenuHubHooks;
import com.magiii.televipnext.features.menus.MainMenuHubHooks;
import com.magiii.televipnext.features.menus.MessageMenuHubHooks;
import com.magiii.televipnext.features.messages.menu.ReadingCheckpointRenderer;
import com.magiii.televipnext.features.messages.ZalgoFilterHooks;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitHooks;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.time.DateTimeFormatHooks;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.ui.profile.CopyNameHook;
import com.magiii.televipnext.features.ui.profile.EditOnlineTextView;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.chats.LocalFavedStickers;
import com.magiii.televipnext.features.chats.LocalUnlimitedFolders;
import com.magiii.televipnext.features.chats.pinned.LocalPinnedChats;
import com.magiii.televipnext.features.ui.profile.ShowProfileIdDc;
import com.magiii.televipnext.features.system.DisableAppLogging;
import com.magiii.televipnext.features.system.SuppressLanguagePopup;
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
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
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
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bootstraps TeleVip Next feature hooks cleanly (honoring Safe Mode / {@code PauseTeleVipHooks})
 * and dispatches unified live-UI refreshes through {@link CoreFeatureCatalog} / {@link FeatureRegistry}.
 */
public final class FeatureHookBootstrapper {

    public static final class HookHealthSnapshot {
        public final boolean safeModePaused;
        public final int totalAttempted;
        public final int succeededCount;
        public final List<String> failedTags;

        public HookHealthSnapshot(boolean safeModePaused, int totalAttempted, int succeededCount, List<String> failedTags) {
            this.safeModePaused = safeModePaused;
            this.totalAttempted = totalAttempted;
            this.succeededCount = succeededCount;
            this.failedTags = failedTags != null
                    ? Collections.unmodifiableList(new ArrayList<>(failedTags))
                    : Collections.emptyList();
        }

        public String formatSummary() {
            if (safeModePaused) {
                return "Safe Mode ON (hooks paused)";
            }
            if (totalAttempted <= 0) {
                return "Not initialized";
            }
            if (failedTags.isEmpty()) {
                return succeededCount + "/" + totalAttempted + " OK";
            }
            return succeededCount + "/" + totalAttempted + " OK (" + failedTags.size() + " failed)";
        }
    }

    private static volatile boolean baseHooksInstalled = false;
    private static volatile boolean initialReadCompleted = false;
    private static final ConcurrentHashMap<String, Boolean> HOOK_OUTCOMES = new ConcurrentHashMap<>();

    private FeatureHookBootstrapper() {}

    public static HookHealthSnapshot getHookHealthSnapshot() {
        boolean paused = isTeleVipPaused();
        int total = HOOK_OUTCOMES.size();
        int ok = 0;
        List<String> failed = new ArrayList<>();
        for (Map.Entry<String, Boolean> entry : HOOK_OUTCOMES.entrySet()) {
            if (Boolean.TRUE.equals(entry.getValue())) {
                ok++;
            } else {
                failed.add(entry.getKey());
            }
        }
        Collections.sort(failed);
        return new HookHealthSnapshot(paused, total, ok, failed);
    }

    public static boolean isTeleVipPaused() {
        ConfigItem pauseItem = ConfigManager.pauseTeleVipHooks;
        if (pauseItem != null) {
            return pauseItem.isEnable();
        }
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks);
    }

    private static void ensureHooked(String tag, Runnable action) {
        String key = tag != null && !tag.isEmpty() ? tag : "unknown";
        try {
            action.run();
            HOOK_OUTCOMES.put(key, Boolean.TRUE);
        } catch (Throwable t) {
            HOOK_OUTCOMES.put(key, Boolean.FALSE);
            DiagnosticLogBuffer.recordBreadcrumbDefault("HookFail", key + " -> " + t.getClass().getSimpleName());
            Logger.w("TeleVip Next: hook failed [" + key + "]");
            Logger.e(t);
        }
    }

    public static void readFeature() {
        if (isTeleVipPaused()) {
            Logger.w("TeleVip Next: Safe Mode (PauseTeleVipHooks) is ON — skipping all feature hooks");
            DiagnosticLogBuffer.recordBreadcrumbDefault("Hooks", "Safe Mode ON — skipped hooks");
            return;
        }
        syncToggleableFeatures();
        if (!baseHooksInstalled) {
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
            ensureHooked("ReadingCheckpointRenderer", ReadingCheckpointRenderer::init);
            ensureHooked("SettingsDeepLinkHooks", SettingsDeepLinkHooks::init);
            if (ClientManager.is(ClientManager.Client.Telegraph)) {
                ensureHooked("Telegraph.removeAd", Telegraph::removeAd);
            }
        }
        if (!initialReadCompleted) {
            initialReadCompleted = true;
            DiagnosticLogBuffer.recordBreadcrumbDefault("Hooks", getHookHealthSnapshot().formatSummary());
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
            if (item.getType() == ConfigItem.SHEET) continue;
            if (item.getType() == ConfigItem.PICKER && item.getIntValue() == 0) continue;
            if (item.isEnable() || (item.getType() == ConfigItem.PICKER && item.getIntValue() > 0)) {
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
        if (ConfigManager.unlimitedFolders != null) ensureHooked("LocalUnlimitedFolders", LocalUnlimitedFolders::init);
        if (ConfigManager.unlimitedFavedStickers != null) ensureHooked("LocalFavedStickers", LocalFavedStickers::init);
        // Register HidePhone hooks unconditionally (no-op in MODE_OFF) so live mode toggles work without restart.
        if (ConfigManager.hidePhone != null && !hidePhoneInited) ensureHooked("HidePhone", HidePhone::init);
        if (ConfigManager.showUserID != null || ConfigManager.showProfilePeerInfo != null) {
            ensureHooked("ShowProfileIdDc", ShowProfileIdDc::init);
        }
        if (EnableNewsFeed.isSupported()) ensureHooked("EnableNewsFeed", EnableNewsFeed::init);
        if (HideBottomBarTabs.isSupported()) {
            ensureHooked("BottomBarTabs", HideBottomBarTabs::init);
        }
        if (ConfigManager.hideNewChatButton != null
                || (ConfigManager.hideStoryCameraFab != null && ConfigManager.hideStoryCameraFab.isEnable())) {
            ensureHooked("HideNewChatButton", HideNewChatButton::init);
        }
        if (MessageTimeConfig.isEnabled()) {
            ensureHooked("DateTimeFormatHooks", DateTimeFormatHooks::init);
            ensureHooked("MessageTimeModifier", MessageTimeModifier::init);
        }
        if (ConfigManager.hideSponsoredAds != null) ensureHooked("HideSponsoredAds", HideSponsoredAds::init);
        if (ConfigManager.deletedMessages != null) {
            if (ConfigManager.isShowDeletedAnyEnabled()) {
                ensureHooked("DeletedMessages", ShowDeletedMessages::init);
            } else {
                ensureHooked("ShowDeletedMessages.menu", ShowDeletedMessages::initMenuHooks);
            }
        }
        if (ConfigManager.messageFilters != null) ensureHooked("MessageFilterHooks", MessageFilterHooks::init);
        if (ZalgoFilterHooks.isEnabled()) ensureHooked("ZalgoFilterHooks", ZalgoFilterHooks::init);
        if (ConfigManager.translator != null) ensureHooked("TranslatorHooks", TranslatorHooks::init);
        if (MediaFileSizeConfig.isEnabled()) ensureHooked("MediaFileSize", ShowMediaFileSize::init);
        if (PeerBadgesConfig.isEnabled()) ensureHooked("PeerBadges", PeerBadges::init);
        if (ConfirmSendingConfig.isEnabled()) ensureHooked("ConfirmSendingHooks", ConfirmSendingHooks::init);
        if (AutoSplitConfig.isEnabled()) ensureHooked("AutoSplitHooks", AutoSplitHooks::init);
        if (CleanLinksConfig.isEnabled()) ensureHooked("CleanLinksHooks", CleanLinksHooks::init);
        if (PrivacyShieldConfig.isEnabled()) {
            ensureHooked("PrivacyShieldHooks", PrivacyShieldHooks::init);
            if (PrivacyShieldConfig.load().disableAppLogging) {
                ensureHooked("DisableAppLogging", DisableAppLogging::init);
            }
        }
        if (NotificationGuardConfig.isEnabled()) ensureHooked("NotificationGuardHooks", NotificationGuardHooks::init);
        if (AutoForwardConfig.isEnabled()) ensureHooked("AutoForwardHooks", AutoForwardHooks::init);
        if (ChatComposerConfig.isEnabled()) {
            ensureHooked("ChatComposerHooks", ChatComposerHooks::init);
        }
        if (ChatScreenConfig.isEnabled()) {
            ensureHooked("ChatScreenHooks", ChatScreenHooks::init);
        }
        if (SpecialContactsStore.getTrackedCount() > 0) {
            ensureHooked("SpecialContactsHooks", SpecialContactsHooks::init);
        }
        if (ConfigManager.disableNextTopic != null && ConfigManager.disableNextTopic.isEnable()) {
            ensureHooked(Keys.DisableNextChannel, DisableNextChannel::init);
        }
        if (PlaybackConfig.isEnabled()) ensureHooked("PlaybackHooks", PlaybackHooks::init);
        ensureHooked("ChatListHooks", ChatListHooks::init);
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
        if (KeepDisappearingMedia.isReportViewedKeepLocalEnabled()) ensureHooked("KeepDisappearingMedia", KeepDisappearingMedia::init);
        ensureHooked("AiMcpClient", AiMcpClient::init);
        ensureHooked("AiChatCatchupHooks", AiChatCatchupHooks::init);
        ensureHooked("NativeTelegramAiHooks", NativeTelegramAiHooks::init);
        ensureHooked("AiPhotoViewerHooks", AiPhotoViewerHooks::init);
        ensureHooked("TelegramThemeEngine", TelegramThemeEngine::init);
        ensureHooked("ChatWallpaperEngine", ChatWallpaperEngine::init);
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
                if (item.hasNativeEquivalent() || Keys.BottomBarTabs.equals(item.getKey())) {
                    reg.refreshLiveUi(item.getKey());
                }
                List<ConfigItem> children = item.getChildren();
                if (children != null) {
                    for (ConfigItem child : children) {
                        if (child != null && child.getKey() != null && child.hasNativeEquivalent()) {
                            reg.refreshLiveUi(child.getKey());
                        }
                    }
                }
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }
}
