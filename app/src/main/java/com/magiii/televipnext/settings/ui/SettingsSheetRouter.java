package com.magiii.televipnext.settings.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.connections.callrecord.CallRecordingHooks;
import com.magiii.televipnext.features.connections.proxy.ProxyScraper;
import com.magiii.televipnext.features.connections.proxy.ProxyScraperConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitHooks;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardHooks;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyHooks;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.ChatUxHooks;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.messages.forward.CopyAttributionConfig;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.links.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceHooks;
import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxHooks;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadges;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.features.filters.ui.MessageFilterSheet;
import com.magiii.televipnext.settings.sheets.AutoForwardSheet;
import com.magiii.televipnext.settings.sheets.AutoReplySheet;
import com.magiii.televipnext.settings.sheets.AutoSplitSheet;
import com.magiii.televipnext.settings.sheets.BottomBarTabsSheet;
import com.magiii.televipnext.settings.sheets.CallRecordingSheet;
import com.magiii.televipnext.settings.sheets.ChatAppearanceSheet;
import com.magiii.televipnext.settings.sheets.ChatListUxSheet;
import com.magiii.televipnext.settings.sheets.ChatUxSheet;
import com.magiii.televipnext.settings.sheets.CleanLinksSheet;
import com.magiii.televipnext.settings.sheets.ConfirmSendingSheet;
import com.magiii.televipnext.settings.sheets.CopyAttributionSheet;
import com.magiii.televipnext.settings.sheets.CustomFontSheet;
import com.magiii.televipnext.settings.sheets.DeletedMessagesSheet;
import com.magiii.televipnext.settings.sheets.GhostModeSheet;
import com.magiii.televipnext.settings.sheets.HiddenChatsSheet;
import com.magiii.televipnext.settings.sheets.MediaFileSizeSheet;
import com.magiii.televipnext.settings.sheets.MessageMenuSheet;
import com.magiii.televipnext.settings.sheets.MessageTimeFormatSheet;
import com.magiii.televipnext.settings.sheets.NotificationGuardSheet;
import com.magiii.televipnext.settings.sheets.PeerBadgesSheet;
import com.magiii.televipnext.settings.sheets.PlaybackSheet;
import com.magiii.televipnext.settings.sheets.PrivacyShieldSheet;
import com.magiii.televipnext.settings.sheets.ProxyScraperSheet;
import com.magiii.televipnext.settings.sheets.SpecialContactsSheet;
import com.magiii.televipnext.settings.sheets.StoragePathSheet;
import com.magiii.televipnext.settings.sheets.TranslatorSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.components.UiVectorIcons;

/**
 * Single dispatch table for Settings sheet rows: summary pill labels, sheet launchers,
 * and section header badge icons extracted cleanly from {@link SettingsActivity}.
 */
final class SettingsSheetRouter {

    interface HostCallbacks {
        void onLabelChanged(String newLabel);
        void onRestartStateChanged();
        void onRebuildRequested();
        void onNativeItemEnabled(ConfigItem item);
        void onRefreshNativeChips();
    }

    private SettingsSheetRouter() {}

    static boolean isSheetKey(String key) {
        if (key == null) return false;
        return Keys.SayWhereCopyCameFrom.equals(key)
                || Keys.ShowMediaFileSize.equals(key)
                || Keys.PlaybackPack.equals(key)
                || Keys.ChatListUx.equals(key)
                || Keys.HideBottomBarTabs.equals(key)
                || Keys.ProxyScraper.equals(key)
                || Keys.CallRecording.equals(key)
                || Keys.MessageFilters.equals(key)
                || Keys.TranslatorProvider.equals(key)
                || Keys.ShowDeletedMessages.equals(key)
                || Keys.ConfirmBeforeSending.equals(key)
                || Keys.AutoSplitLongMessages.equals(key)
                || Keys.MessageContextMenu.equals(key)
                || Keys.AutoReply.equals(key)
                || Keys.AutoForward.equals(key)
                || Keys.NotificationGuard.equals(key)
                || Keys.ChatUxPack.equals(key)
                || Keys.ChatAppearancePack.equals(key)
                || Keys.SpecialContactsBtn.equals(key)
                || Keys.CustomMessageTimeFormat.equals(key)
                || Keys.PeerBadges.equals(key)
                || Keys.CleanTrackingLinks.equals(key)
                || Keys.PrivacyShield.equals(key)
                || Keys.CustomAppFont.equals(key)
                || Keys.CustomStoragePath.equals(key)
                || Keys.HiddenChatsVault.equals(key)
                || Keys.GhostOptionsAndExceptions.equals(key);
    }

    static String resolveSummaryLabel(Context context, String key) {
        if (key == null) return "";
        if (Keys.SayWhereCopyCameFrom.equals(key)) {
            return Translator.get(CopyAttributionConfig.isEnabled() ? Keys.CopyAttrOn : Keys.CopyAttrOff);
        }
        if (Keys.ShowMediaFileSize.equals(key)) {
            return MediaFileSizeConfig.formatSummaryLabel(
                    MediaFileSizeConfig.load(),
                    Translator.get(Keys.MediaFileSizeOn),
                    Translator.get(Keys.MediaFileSizeOff));
        }
        if (Keys.PlaybackPack.equals(key)) {
            return PlaybackConfig.formatSummaryLabel(
                    PlaybackConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.ChatListUx.equals(key)) {
            return ChatListUxConfig.formatSummaryLabel(
                    ChatListUxConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.ProxyScraper.equals(key)) {
            return ProxyScraperConfig.formatSummaryLabel(
                    ProxyScraperConfig.isEnabled(),
                    ProxyScraperConfig.getChannels(),
                    Translator.get(Keys.ProxyScraperOff));
        }
        if (Keys.CallRecording.equals(key)) {
            return CallRecordConfig.formatSummaryLabel(
                    CallRecordConfig.load(),
                    Translator.get(Keys.CopyAttrOff),
                    Translator.get(Keys.CallRecordSummaryAuto),
                    Translator.get(Keys.CallRecordSummaryManual));
        }
        if (Keys.MessageFilters.equals(key)) {
            return MessageFilterConfig.formatSummaryLabel(
                    MessageFilterConfig.getState(),
                    Translator.get(Keys.FilterStatusOff),
                    Translator.get(Keys.FilterStatusOn),
                    Translator.get(Keys.FilterStatusRules),
                    Translator.get(Keys.FilterStatusBans),
                    Translator.get(Keys.FilterStatusRulesBans));
        }
        if (Keys.TranslatorProvider.equals(key)) {
            return TranslatorConfig.formatSummaryLabel(
                    TranslatorConfig.getState(),
                    Translator.get(Keys.TranslatorStatusOff));
        }
        if (Keys.ShowDeletedMessages.equals(key)) {
            boolean priv = ConfigManager.showDeletedPrivate != null && ConfigManager.showDeletedPrivate.isEnable();
            boolean grp = ConfigManager.showDeletedGroups != null && ConfigManager.showDeletedGroups.isEnable();
            boolean ch = ConfigManager.showDeletedChannels != null && ConfigManager.showDeletedChannels.isEnable();
            int count = (priv ? 1 : 0) + (grp ? 1 : 0) + (ch ? 1 : 0);
            if (count == 0) return Translator.get(Keys.CopyAttrOff);
            if (count == 3) return Translator.get(Keys.CopyAttrOn);
            return count + "/3";
        }
        if (Keys.ConfirmBeforeSending.equals(key)) {
            return ConfirmSendingConfig.formatSummaryLabel(
                    ConfirmSendingConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.AutoSplitLongMessages.equals(key)) {
            return AutoSplitConfig.formatSummaryLabel(
                    AutoSplitConfig.load(),
                    Translator.get(Keys.CopyAttrOff),
                    Translator.get(Keys.AutoSplitDelayInstant));
        }
        if (Keys.MessageContextMenu.equals(key)) {
            return MenuHubConfig.formatSummaryLabel(
                    MenuHubConfig.load(),
                    MessageMenuConfig.load(),
                    Translator.get(Keys.MenuHubSummaryHub),
                    Translator.get(Keys.MenuHubSummaryFlat));
        }
        if (Keys.AutoReply.equals(key)) {
            return AutoReplyConfig.formatSummaryLabel(
                    AutoReplyConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.AutoForward.equals(key)) {
            return AutoForwardConfig.formatSummaryLabel(
                    AutoForwardConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.NotificationGuard.equals(key)) {
            return NotificationGuardConfig.formatSummaryLabel(
                    NotificationGuardConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff),
                    Translator.get(Keys.NotificationGuardDndBadge));
        }
        if (Keys.ChatUxPack.equals(key)) {
            return ChatUxConfig.formatSummaryLabel(
                    ChatUxConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.ChatAppearancePack.equals(key)) {
            return ChatAppearanceConfig.formatSummaryLabel(
                    ChatAppearanceConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.SpecialContactsBtn.equals(key)) {
            int count = SpecialContactsSheet.getVisibleSpecialContactsCount();
            return count <= 0
                    ? Translator.get(Keys.CopyAttrOff)
                    : Translator.get(Keys.SpecialContactsTrackedCount, count);
        }
        if (Keys.CustomMessageTimeFormat.equals(key)) {
            return MessageTimeConfig.formatSummaryLabel(
                    MessageTimeConfig.load(),
                    Translator.get(Keys.CopyAttrOff),
                    Translator.get(Keys.MessageTimeTimezoneSystem));
        }
        if (Keys.PeerBadges.equals(key)) {
            return PeerBadgesConfig.formatSummaryLabel(
                    PeerBadgesConfig.load(),
                    Translator.get(Keys.MediaFileSizeOn),
                    Translator.get(Keys.MediaFileSizeOff));
        }
        if (Keys.CleanTrackingLinks.equals(key)) {
            return CleanLinksConfig.formatSummaryLabel(
                    CleanLinksConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.PrivacyShield.equals(key)) {
            return PrivacyShieldConfig.formatSummaryLabel(
                    PrivacyShieldConfig.load(),
                    Translator.get(Keys.CopyAttrOn),
                    Translator.get(Keys.CopyAttrOff));
        }
        if (Keys.CustomAppFont.equals(key)) {
            return CustomFontConfig.formatSummaryLabel(
                    CustomFontConfig.load(context),
                    Translator.get(Keys.CopyAttrOff),
                    Translator.get(Keys.CustomFontActiveLabel));
        }
        if (Keys.CustomStoragePath.equals(key)) {
            return StoragePathConfig.formatSummaryLabel(
                    StoragePathConfig.load(),
                    Translator.get(Keys.CopyAttrOff),
                    Translator.get(Keys.StorageSummarySmart),
                    Translator.get(Keys.StorageSummaryCustom));
        }
        if (Keys.HiddenChatsVault.equals(key)) {
            return HiddenChatsConfig.formatSummaryLabel(
                    HiddenChatsConfig.load(context),
                    Translator.get(Keys.CopyAttrOff),
                    Translator.get(Keys.HiddenChatsStatusProtected));
        }
        if (Keys.GhostOptionsAndExceptions.equals(key)) {
            int active = 0;
            if (ConfigManager.markReadAfterSend != null && ConfigManager.markReadAfterSend.isEnable()) active++;
            if (ConfigManager.markReadOnReaction != null && ConfigManager.markReadOnReaction.isEnable()) active++;
            if (ConfigManager.ghostQuickToggle != null && ConfigManager.ghostQuickToggle.isEnable()) active++;
            if (ConfigManager.ghostChatIndicator != null && ConfigManager.ghostChatIndicator.isEnable()) active++;
            int account = UserConfig.getSelectedAccount();
            int exceptions = GhostConfig.getVisibleOverrideCount(HiddenChatsSession.getConcealedDialogs(account));
            return GhostConfig.formatOptionsAndExceptionsSummary(active, 4, exceptions);
        }
        if (Keys.HideBottomBarTabs.equals(key)) {
            return BottomBarTabsConfig.formatSummaryLabel(
                    BottomBarTabsConfig.load(),
                    Translator.get(Keys.BottomTabsDefault),
                    Translator.get(Keys.BottomTabsCustom),
                    Translator.get(Keys.BottomTabsHidden));
        }
        return "";
    }

    static void openSheet(
            Context context, ConfigItem item, UiDesign.Palette p, HostCallbacks cb) {
        String key = item != null ? item.getKey() : null;
        if (key == null) return;

        if (Keys.SayWhereCopyCameFrom.equals(key)) {
            CopyAttributionSheet.show(context, p, () -> {
                boolean enabled = CopyAttributionConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                ForwardAsCopyHelper.init();
            });
        } else if (Keys.ShowMediaFileSize.equals(key)) {
            MediaFileSizeSheet.show(context, p, () -> {
                boolean enabled = MediaFileSizeConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) ShowMediaFileSize.init();
            });
        } else if (Keys.PlaybackPack.equals(key)) {
            PlaybackSheet.show(context, p, () -> {
                boolean enabled = PlaybackConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) PlaybackHooks.init();
            });
        } else if (Keys.ChatListUx.equals(key)) {
            ChatListUxSheet.show(context, p, () -> {
                boolean enabled = ChatListUxConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) ChatListUxHooks.init();
            });
        } else if (Keys.ProxyScraper.equals(key)) {
            ProxyScraperSheet.show(context, p, () -> {
                boolean enabled = ProxyScraperConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) ProxyScraper.init();
            });
        } else if (Keys.CallRecording.equals(key)) {
            CallRecordingSheet.show(context, p, () -> {
                boolean enabled = CallRecordConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) CallRecordingHooks.init();
            });
        } else if (Keys.MessageFilters.equals(key)) {
            MessageFilterSheet.show(context, p, () -> {
                boolean enabled = MessageFilterConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) {
                    MessageFilterHooks.init();
                    cb.onNativeItemEnabled(item);
                } else {
                    cb.onRefreshNativeChips();
                }
                MessageFilterHooks.refreshVisibleViews();
            });
        } else if (Keys.TranslatorProvider.equals(key)) {
            TranslatorSheet.show(context, p, () -> {
                boolean enabled = TranslatorConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled || TranslatorConfig.isBubbleFeatureActive()) {
                    TranslatorHooks.init();
                }
                TranslatorHooks.refreshVisibleBubbleCells();
                if (enabled) {
                    cb.onNativeItemEnabled(item);
                } else {
                    cb.onRefreshNativeChips();
                }
            });
        } else if (Keys.ShowDeletedMessages.equals(key)) {
            DeletedMessagesSheet.show(context, p, () -> {
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (ConfigManager.isShowDeletedAnyEnabled()) {
                    cb.onNativeItemEnabled(item);
                } else {
                    cb.onRefreshNativeChips();
                }
            });
        } else if (Keys.ConfirmBeforeSending.equals(key)) {
            ConfirmSendingSheet.show(context, p, () -> {
                boolean enabled = ConfirmSendingConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) ConfirmSendingHooks.init();
            });
        } else if (Keys.AutoSplitLongMessages.equals(key)) {
            AutoSplitSheet.show(context, p, () -> {
                boolean enabled = AutoSplitConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) AutoSplitHooks.init();
            });
        } else if (Keys.MessageContextMenu.equals(key)) {
            MessageMenuSheet.show(context, p, () -> cb.onLabelChanged(resolveSummaryLabel(context, key)));
        } else if (Keys.AutoReply.equals(key)) {
            AutoReplySheet.show(context, p, () -> {
                boolean enabled = AutoReplyConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) AutoReplyHooks.init();
            });
        } else if (Keys.AutoForward.equals(key)) {
            AutoForwardSheet.show(context, p, () -> {
                boolean enabled = AutoForwardConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) AutoForwardHooks.init();
            });
        } else if (Keys.NotificationGuard.equals(key)) {
            NotificationGuardSheet.show(context, p, () -> {
                boolean enabled = NotificationGuardConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) NotificationGuardHooks.init();
            });
        } else if (Keys.ChatUxPack.equals(key)) {
            ChatUxSheet.show(context, p, () -> {
                boolean enabled = ChatUxConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) ChatUxHooks.init();
            });
        } else if (Keys.ChatAppearancePack.equals(key)) {
            ChatAppearanceSheet.show(context, p, () -> {
                boolean enabled = ChatAppearanceConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) ChatAppearanceHooks.init();
            });
        } else if (Keys.SpecialContactsBtn.equals(key)) {
            SpecialContactsSheet.show(context, p, () -> {
                item.setEnable(SpecialContactsStore.getTrackedCount() > 0);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
            });
        } else if (Keys.CustomMessageTimeFormat.equals(key)) {
            MessageTimeFormatSheet.show(context, p, () -> {
                boolean enabled = MessageTimeConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) MessageTimeModifier.init();
            });
        } else if (Keys.PeerBadges.equals(key)) {
            PeerBadgesSheet.show(context, p, () -> {
                boolean enabled = PeerBadgesConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) PeerBadges.init();
                PeerBadges.refreshLiveViews();
            });
        } else if (Keys.CleanTrackingLinks.equals(key)) {
            CleanLinksSheet.show(context, p, () -> {
                boolean enabled = CleanLinksConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) CleanLinksHooks.init();
            });
        } else if (Keys.PrivacyShield.equals(key)) {
            PrivacyShieldSheet.show(context, p, () -> {
                boolean enabled = PrivacyShieldConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) PrivacyShieldHooks.init();
            });
        } else if (Keys.CustomAppFont.equals(key)) {
            CustomFontSheet.show(context, p, () -> {
                boolean enabled = CustomFontConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                cb.onRestartStateChanged();
            });
        } else if (Keys.CustomStoragePath.equals(key)) {
            StoragePathSheet.show(context, p, () -> {
                boolean enabled = StoragePathConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) StoragePathHooks.init();
            });
        } else if (Keys.HiddenChatsVault.equals(key)) {
            final boolean[] lastStealth = { HiddenChatsConfig.isStealthHiddenInSettings() };
            HiddenChatsSheet.openFromSettings(context, p, () -> {
                boolean enabled = HiddenChatsConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                boolean curStealth = HiddenChatsConfig.isStealthHiddenInSettings();
                if (curStealth != lastStealth[0]) {
                    lastStealth[0] = curStealth;
                    cb.onRebuildRequested();
                }
            });
        } else if (Keys.GhostOptionsAndExceptions.equals(key)) {
            GhostModeSheet.show(context, p, () -> {
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (ConfigManager.markReadAfterSend != null && ConfigManager.markReadAfterSend.isEnable()) {
                    cb.onNativeItemEnabled(ConfigManager.markReadAfterSend);
                } else {
                    cb.onRefreshNativeChips();
                }
            });
        } else if (Keys.HideBottomBarTabs.equals(key)) {
            BottomBarTabsSheet.show(context, p, () -> {
                boolean customized = BottomBarTabsConfig.isCustomized();
                item.setEnable(customized);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                HideBottomBarTabs.init();
                if (customized) {
                    cb.onNativeItemEnabled(item);
                } else {
                    cb.onRefreshNativeChips();
                }
            });
        }
    }

    static Drawable createSectionBadge(Context context, String headerKey, UiDesign.Palette p) {
        int r = Math.round(8f * context.getResources().getDisplayMetrics().density);
        int bgColor;
        int iconType;
        if (Keys.GhostModeSettings.equals(headerKey)) {
            bgColor = Color.rgb(139, 107, 255);
            iconType = UiVectorIcons.ICON_GHOST;
        } else if (Keys.PrivacyProtectionSettings.equals(headerKey)) {
            bgColor = Color.rgb(88, 86, 214);
            iconType = UiVectorIcons.ICON_VAULT;
        } else if (Keys.AdsClutterSettings.equals(headerKey)) {
            bgColor = Color.rgb(244, 63, 94);
            iconType = UiVectorIcons.ICON_SPARKLES;
        } else if (Keys.MessagesSettings.equals(headerKey)) {
            bgColor = Color.rgb(52, 199, 89);
            iconType = UiVectorIcons.ICON_MESSAGES;
        } else if (Keys.MediaSettings.equals(headerKey)) {
            bgColor = Color.rgb(255, 77, 126);
            iconType = UiVectorIcons.ICON_MEDIA;
        } else if (Keys.SendingInteractionSettings.equals(headerKey)) {
            bgColor = Color.rgb(14, 165, 233);
            iconType = UiVectorIcons.ICON_TELEGRAM;
        } else if (Keys.FiltersAutomationSettings.equals(headerKey)) {
            bgColor = Color.rgb(168, 85, 247);
            iconType = UiVectorIcons.ICON_SPARKLES;
        } else if (Keys.NotificationsMuteSettings.equals(headerKey)) {
            bgColor = Color.rgb(245, 158, 11);
            iconType = UiVectorIcons.ICON_UI;
        } else if (Keys.InterfaceLayoutSettings.equals(headerKey)) {
            bgColor = Color.rgb(175, 82, 222);
            iconType = UiVectorIcons.ICON_UI;
        } else if (Keys.DisplayFormattingSettings.equals(headerKey)) {
            bgColor = Color.rgb(42, 196, 155);
            iconType = UiVectorIcons.ICON_PALETTE;
        } else if (Keys.NavigationShortcutsSettings.equals(headerKey)) {
            bgColor = Color.rgb(59, 130, 246);
            iconType = UiVectorIcons.ICON_STORIES;
        } else if (Keys.ConnectionsSettings.equals(headerKey)) {
            bgColor = Color.rgb(14, 165, 233);
            iconType = UiVectorIcons.ICON_CONNECTIONS;
        } else if (Keys.CallsSettings.equals(headerKey)) {
            bgColor = Color.rgb(16, 185, 129);
            iconType = UiVectorIcons.ICON_CONNECTIONS;
        } else if (Keys.PremiumSettings.equals(headerKey)) {
            bgColor = Color.rgb(120, 92, 246);
            iconType = UiVectorIcons.ICON_PREMIUM;
        } else {
            bgColor = Color.rgb(255, 138, 52);
            iconType = UiVectorIcons.ICON_BUG;
        }
        return UiDesign.badgeDrawable(p, bgColor, r, iconType, ContrastGuard.bestOnColor(bgColor));
    }

    static String resolveExtraSearchTerms(String key) {
        if (key == null) return null;
        if (Keys.SayWhereCopyCameFrom.equals(key)) {
            return Translator.get(Keys.CopyAttrSender) + " "
                    + Translator.get(Keys.CopyAttrChat) + " "
                    + Translator.get(Keys.CopyAttrMessageId) + " "
                    + Translator.get(Keys.CopyAttrDate) + " "
                    + Translator.get(Keys.CopyAttrTime) + " "
                    + Translator.get(Keys.CopyAttrLinks) + " "
                    + Translator.get(Keys.CopyAttrStyleLayout) + " "
                    + Translator.get(Keys.CopyAttrDefaultMode)
                    + " attribution forward source sender header footer quote italic bold";
        }
        if (Keys.ShowMediaFileSize.equals(key)) {
            return Translator.get(Keys.MediaFileSizeTypes) + " "
                    + Translator.get(Keys.MediaFileSizePhoto) + " "
                    + Translator.get(Keys.MediaFileSizeVideo) + " "
                    + Translator.get(Keys.MediaFileSizeRoundVideo) + " "
                    + Translator.get(Keys.MediaFileSizeGif) + " "
                    + Translator.get(Keys.MediaFileSizeDocument) + " "
                    + Translator.get(Keys.MediaFileSizeMusic) + " "
                    + Translator.get(Keys.MediaFileSizeVoice) + " "
                    + Translator.get(Keys.MediaFileSizeSticker)
                    + " media file size kb mb gb photo video document sticker badge";
        }
        if (Keys.HideBottomBarTabs.equals(key)) {
            return Translator.get(Keys.BottomTabsSlots) + " "
                    + Translator.get(Keys.BottomTabsChats) + " "
                    + Translator.get(Keys.BottomTabsCalls) + " "
                    + Translator.get(Keys.BottomTabsNews) + " "
                    + Translator.get(Keys.BottomTabsSettings) + " "
                    + Translator.get(Keys.BottomTabsHide) + " "
                    + Translator.get(Keys.HideBottomTabContacts) + " "
                    + Translator.get(Keys.HideBottomTabProfile) + " "
                    + Translator.get(Keys.BottomTabsChatsFirst) + " "
                    + Translator.get(Keys.BottomTabsCompact) + " "
                    + Translator.get(Keys.BottomTabsSideMenu)
                    + " bottom navigation bar tabs hide customize contacts calls settings profile compact swipe quick side menu";
        }
        if (Keys.AutoReply.equals(key)) {
            return Translator.get(Keys.AutoReplyPrivateOnly) + " "
                    + Translator.get(Keys.AutoReplyIgnoreBots) + " "
                    + Translator.get(Keys.AutoReplyMessageLabel) + " "
                    + Translator.get(Keys.AutoReplyCooldownLabel) + " "
                    + Translator.get(Keys.AutoReplyExcludedChats)
                    + " auto reply away afk automatic respond message cooldown";
        }
        if (Keys.CustomMessageTimeFormat.equals(key)) {
            return Translator.get(Keys.MessageTimePatternLabel) + " "
                    + Translator.get(Keys.MessageTimeTimezoneLabel) + " "
                    + Translator.get(Keys.MessageTimeTimezoneSystem)
                    + " time date timestamp seconds 24h 12h timezone utc format clock";
        }
        if (Keys.PeerBadges.equals(key)) {
            return Translator.get(Keys.PeerBadgesSurfacesTitle) + " "
                    + Translator.get(Keys.PeerBadgesSurfaceAvatar) + " "
                    + Translator.get(Keys.PeerBadgesSurfaceProfile) + " "
                    + Translator.get(Keys.PeerBadgesSectionRelationship) + " "
                    + Translator.get(Keys.PeerBadgesSectionIntrinsic)
                    + " account chat peer badges mutual contact admin owner bot forum channel avatar profile";
        }
        if (Keys.ProxyScraper.equals(key)) {
            return Translator.get(Keys.ProxyScraperRowTitle) + " "
                    + Translator.get(Keys.ProxyScraperRemoveDeadTitle) + " "
                    + Translator.get(Keys.ProxyScraperSourcesTitle) + " "
                    + Translator.get(Keys.ProxyScraperOptionsTitle) + " "
                    + Translator.get(Keys.ProxyScraperMaxCountTitle) + " "
                    + Translator.get(Keys.ProxyScraperFetchModeTitle) + " "
                    + Translator.get(Keys.ProxyScraperVerifyAll)
                    + " mtproto channel proxy scraper kenh";
        }
        if (Keys.CallRecording.equals(key)) {
            return Translator.get(Keys.CallRecordAutoSection) + " "
                    + Translator.get(Keys.CallRecordAutoModeTitle) + " "
                    + Translator.get(Keys.CallRecordAutoAll) + " "
                    + Translator.get(Keys.CallRecordAutoPrivate) + " "
                    + Translator.get(Keys.CallRecordAutoGroup) + " "
                    + Translator.get(Keys.CallRecordAudioSection) + " "
                    + Translator.get(Keys.CallRecordFormatM4a) + " "
                    + Translator.get(Keys.CallRecordFormatOpus) + " "
                    + Translator.get(Keys.CallRecordMixMono) + " "
                    + Translator.get(Keys.CallRecordMixStereo) + " "
                    + Translator.get(Keys.CallRecordControlsSection) + " "
                    + Translator.get(Keys.CallRecordInCallBtn) + " "
                    + Translator.get(Keys.CallRecordRespectMute) + " "
                    + Translator.get(Keys.CallRecordShowSavedToast)
                    + " call record recorder voice voip group m4a aac opus ogg stereo mono split audio mic";
        }
        if (Keys.MessageFilters.equals(key)) {
            return Translator.get(Keys.FilterTabRules) + " "
                    + Translator.get(Keys.FilterTabShadowBan) + " "
                    + Translator.get(Keys.FilterPresetsTitle) + " "
                    + Translator.get(Keys.FilterHideBlockedTitle) + " "
                    + Translator.get(Keys.FilterOptQuoteMask) + " "
                    + Translator.get(Keys.FilterOptBlockReactions) + " "
                    + Translator.get(Keys.FilterOptPublicSearch) + " "
                    + Translator.get(Keys.FilterSyncUrl) + " "
                    + Translator.get(Keys.FilterImportFile)
                    + " keyword filter anti-ad shadow ban block spam quote mask reactions";
        }
        if (Keys.TranslatorProvider.equals(key)) {
            return Translator.get(Keys.TranslatorSectionProvider) + " "
                    + Translator.get(Keys.TranslatorUnlockChatTitle) + " "
                    + Translator.get(Keys.TranslatorTargetLangTitle) + " "
                    + Translator.get(Keys.TranslatorBeforeSend) + " "
                    + Translator.get(Keys.ChatUxHideTranslateBar) + " "
                    + Translator.get(Keys.BubbleTranslateSectionTitle) + " "
                    + Translator.get(Keys.BubbleTranslateTitle) + " "
                    + Translator.get(Keys.BubbleTranslateSmartFilterTitle) + " "
                    + Translator.get(Keys.BubbleTranslateOutgoingTitle) + " "
                    + Translator.get(Keys.BubbleTranslateHoldMsTitle)
                    + " google bing yandex deepl deeplx openai chatgpt gemini deepseek translate compose outgoing banner hide bar bubble quick inline deep";
        }
        if (Keys.ShowDeletedMessages.equals(key)) {
            return Translator.get(Keys.ShowDeletedPrivate) + " "
                    + Translator.get(Keys.ShowDeletedGroups) + " "
                    + Translator.get(Keys.ShowDeletedChannels) + " "
                    + Translator.get(Keys.DeletedExcludedChats) + " "
                    + Translator.get(Keys.DeletedIgnoreBots) + " "
                    + Translator.get(Keys.DeletedIgnoreOwn) + " "
                    + Translator.get(Keys.DeletedHighlightBubble)
                    + " anti-delete deleted vault archive backup json restore media highlight bubble";
        }
        if (Keys.ConfirmBeforeSending.equals(key)) {
            return Translator.get(Keys.ConfirmSendSticker) + " "
                    + Translator.get(Keys.ConfirmSendGif) + " "
                    + Translator.get(Keys.ConfirmSendVoice) + " "
                    + Translator.get(Keys.ConfirmSendRoundVideo) + " "
                    + Translator.get(Keys.ConfirmSendCall) + " "
                    + Translator.get(Keys.ConfirmSendPaidReaction)
                    + " confirm ask send sticker gif voice round video call star stars paid reaction accidental";
        }
        if (Keys.AutoSplitLongMessages.equals(key)) {
            return Translator.get(Keys.AutoSplitChunkSize) + " "
                    + Translator.get(Keys.AutoSplitChunkDelay) + " "
                    + Translator.get(Keys.AutoSplitReplyFirstOnly) + " "
                    + Translator.get(Keys.AutoSplitSilentFollowUp)
                    + " split long message chunk 4096 markdown paragraph";
        }
        if (Keys.CleanTrackingLinks.equals(key)) {
            return Translator.get(Keys.CleanLinksIncoming) + " "
                    + Translator.get(Keys.CleanLinksOutgoing) + " "
                    + Translator.get(Keys.CleanLinksSafePreview) + " "
                    + Translator.get(Keys.CleanLinksClipboard) + " "
                    + Translator.get(Keys.CleanLinksUnwrapRedirects) + " "
                    + Translator.get(Keys.CleanLinksPaste) + " "
                    + Translator.get(Keys.CleanLinksOpenExternal) + " "
                    + Translator.get(Keys.CleanLinksNoAutoSignIn) + " "
                    + Translator.get(Keys.CleanLinksFixPreviews) + " "
                    + Translator.get(Keys.CleanLinksPreviewRulesBtn) + " "
                    + Translator.get(Keys.CleanLinksClearUrlsSection)
                    + " clean url link tracker utm fbclid si shortener preview bit.ly redirect privacy clearurls browser login fixupx fxtwitter kkinstagram vxtiktok rxddit";
        }
        if (Keys.PrivacyShield.equals(key)) {
            return Translator.get(Keys.PrivacyShieldDisableAnalytics) + " "
                    + Translator.get(Keys.PrivacyShieldDisableCallDebug) + " "
                    + Translator.get(Keys.PrivacyShieldSuppressScreenshot) + " "
                    + Translator.get(Keys.PrivacyShieldBlockMiniAppGeo) + " "
                    + Translator.get(Keys.PrivacyShieldDisableDraftPreviews) + " "
                    + Translator.get(Keys.PrivacyShieldKeepDraftsLocal) + " "
                    + Translator.get(Keys.PrivacyShieldLocalOnlySearch) + " "
                    + Translator.get(Keys.PrivacyShieldDisableSecretChats) + " "
                    + Translator.get(Keys.PrivacyShieldInstantLock) + " "
                    + Translator.get(Keys.PrivacyShieldReceiveOnly) + " "
                    + Translator.get(Keys.PrivacyShieldGalleryCameraOnTap) + " "
                    + Translator.get(Keys.PrivacyShieldHideCameraTile) + " "
                    + Translator.get(Keys.PrivacyShieldCameraRearLens) + " "
                    + Translator.get(Keys.PrivacyShieldDontShareNumber) + " "
                    + Translator.get(Keys.PrivacyShieldDontNotifyContacts) + " "
                    + Translator.get(Keys.PrivacyShieldBypassEmulator) + " "
                    + Translator.get(Keys.PrivacyShieldPowerOffAccounts) + " "
                    + Translator.get(Keys.PrivacyShieldDuressPinBtn)
                    + " privacy shield analytics log screenshot draft local search secret chat location lock passcode receive only camera gallery rear lens contacts sync import emulator duress pin power off account";
        }
        if (Keys.NotificationGuard.equals(key)) {
            return Translator.get(Keys.NotificationGuardSilenceNonContacts) + " "
                    + Translator.get(Keys.NotificationGuardIgnoreMutedMentions) + " "
                    + Translator.get(Keys.NotificationGuardDndNow)
                    + " notification silence non contacts muted mention reply dnd do not disturb quiet";
        }
        if (Keys.AutoForward.equals(key)) {
            return Translator.get(Keys.AutoForwardAddRule) + " "
                    + Translator.get(Keys.AutoForwardMediaOnly) + " "
                    + Translator.get(Keys.AutoForwardHideSender) + " "
                    + Translator.get(Keys.AutoForwardHideCaption)
                    + " auto forward redirect channel group mirror rule keyword media caption sender";
        }
        if (Keys.MessageContextMenu.equals(key)) {
            return Translator.get(Keys.MenuHubTabMain) + " "
                    + Translator.get(Keys.MenuHubChatTools) + " "
                    + Translator.get(Keys.MenuHubMessageActions) + " "
                    + Translator.get(Keys.MenuHubMainProxy) + " "
                    + Translator.get(Keys.ChatUxMyMessages) + " "
                    + Translator.get(Keys.ChatUxFakeTyping) + " "
                    + Translator.get(Keys.PlaybackViewLyrics) + " "
                    + Translator.get(Keys.NotificationGuardDndNow) + " "
                    + Translator.get(Keys.MsgMenuDetails) + " "
                    + Translator.get(Keys.MsgMenuForwardPlainText) + " "
                    + Translator.get(Keys.MsgMenuSaveCoverArt) + " "
                    + Translator.get(Keys.MsgMenuHideForMe) + " "
                    + Translator.get(Keys.MsgMenuSendReadHere) + " "
                    + Translator.get(Keys.BookmarksTitle)
                    + " menu hub pin tools overflow chat list main menu dnd proxy my messages fake typing lyrics message details inspector json plain text forward cover art thumbnail hide native local read receipt bookmark cache";
        }
        if (Keys.ChatUxPack.equals(key)) {
            return Translator.get(Keys.ChatUxMentionById) + " "
                    + Translator.get(Keys.ChatUxNormalPaste) + " "
                    + Translator.get(Keys.ChatUxTextDirectionMenu) + " "
                    + Translator.get(Keys.ChatUxDefaultHideSenderForward) + " "
                    + Translator.get(Keys.ChatUxCropCaptionGuard) + " "
                    + Translator.get(Keys.ChatUxHideKeyboardScroll)
                    + " chat composer mention id plain paste rtl ltr text direction forward strip sender crop caption keyboard scroll";
        }
        if (Keys.ChatAppearancePack.equals(key)) {
            return Translator.get(Keys.ChatUxHideGreetingStickers) + " "
                    + Translator.get(Keys.ChatUxHideChannelShare) + " "
                    + Translator.get(Keys.ChatUxHideChannelBarButtons) + " "
                    + Translator.get(Keys.ChatUxHideSendAs) + " "
                    + Translator.get(Keys.ChatUxDisableDoubleTapReaction) + " "
                    + Translator.get(Keys.ChatUxTurnOffReactionEffects) + " "
                    + Translator.get(Keys.ChatUxHideReactions) + " "
                    + Translator.get(Keys.ChatUxHideTimeOnStickers) + " "
                    + Translator.get(Keys.ChatUxKeepStickersCache) + " "
                    + Translator.get(Keys.ChatUxStickerScaleTitle)
                    + " chat appearance declutter greeting stickers channel share bar buttons send as reactions double tap effect sticker scale size cache time";
        }
        if (Keys.SpecialContactsBtn.equals(key)) {
            return Translator.get(Keys.SpecialContactsTrack) + " "
                    + Translator.get(Keys.SpecialContactsClearLog)
                    + " special contacts tracker monitor online status username profile changes";
        }
        if (Keys.PlaybackPack.equals(key)) {
            return Translator.get(Keys.PlaybackVoiceOneAtATime) + " "
                    + Translator.get(Keys.PlaybackVoiceQuietLocked) + " "
                    + Translator.get(Keys.PlaybackStartVideosMuted) + " "
                    + Translator.get(Keys.PlaybackDataSaverHold) + " "
                    + Translator.get(Keys.PlaybackDoubleTapSkipTitle) + " "
                    + Translator.get(Keys.PlaybackVolumeKeysKeepMuted) + " "
                    + Translator.get(Keys.PlaybackBackgroundVideo) + " "
                    + Translator.get(Keys.PlaybackVoiceFullPlayer) + " "
                    + Translator.get(Keys.PlaybackBestQualityMedia) + " "
                    + Translator.get(Keys.PlaybackSequentialDownloads)
                    + " playback voice audio lock screen muted video background screen off pause double tap skip seek data saver volume key hd quality music player sequential download";
        }
        if (Keys.ChatListUx.equals(key)) {
            return Translator.get(Keys.ChatListUxDisableSwipe) + " "
                    + Translator.get(Keys.ChatListUxDisableHaptics) + " "
                    + Translator.get(Keys.ChatListUxHideFolderCounters) + " "
                    + Translator.get(Keys.ChatListUxHideAllChatsTab) + " "
                    + Translator.get(Keys.ChatListUxCustomTitleBtn) + " "
                    + Translator.get(Keys.ChatListUxDisablePullArchive) + " "
                    + Translator.get(Keys.ChatListUxHideContactsRow) + " "
                    + Translator.get(Keys.ChatListUxQuietContactsNag) + " "
                    + Translator.get(Keys.ChatListUxStyledSearch) + " "
                    + Translator.get(Keys.ChatListUxPreviewButtons) + " "
                    + Translator.get(Keys.ChatListUxPinUnreadTop)
                    + " chat list swipe haptic vibration folder tab counter unread pin title emoji pull archive styled unicode search preview buttons";
        }
        if (Keys.CustomAppFont.equals(key)) {
            return Translator.get(Keys.CustomFontSlotRegular) + " "
                    + Translator.get(Keys.CustomFontSlotBold) + " "
                    + Translator.get(Keys.CustomFontSlotItalic) + " "
                    + Translator.get(Keys.CustomFontSlotMono)
                    + " font typeface ttf otf ttc custom typography appearance style";
        }
        if (Keys.CustomStoragePath.equals(key)) {
            return Translator.get(Keys.StorageModeASection) + " "
                    + Translator.get(Keys.StorageModeBSection) + " "
                    + Translator.get(Keys.StorageOrganizeByChat) + " "
                    + Translator.get(Keys.StorageSaveAllDownloads)
                    + " storage path download folder sdcard gallery nomedia media save organize";
        }
        if (Keys.HiddenChatsVault.equals(key)) {
            return Translator.get(Keys.HiddenChatsBiometric) + " "
                    + Translator.get(Keys.HiddenChatsNotifModeTitle) + " "
                    + Translator.get(Keys.HiddenChatsStealthSettings) + " "
                    + Translator.get(Keys.HiddenChatsFlagSecure) + " "
                    + Translator.get(Keys.HiddenChatsAutoLockTitle) + " "
                    + Translator.get(Keys.HiddenChatsTriggerSearch) + " "
                    + Translator.get(Keys.HiddenChatsTriggerTitle) + " "
                    + Translator.get(Keys.HiddenChatsSetDecoyPin)
                    + " hidden chats lock pin fingerprint biometric decoy secret hide privacy";
        }
        if (Keys.GhostOptionsAndExceptions.equals(key)) {
            return Translator.get(Keys.MarkReadAfterSend) + " "
                    + Translator.get(Keys.MarkReadOnReaction) + " "
                    + Translator.get(Keys.GhostQuickToggle) + " "
                    + Translator.get(Keys.GhostChatIndicator) + " "
                    + Translator.get(Keys.GhostChatExceptions) + " "
                    + Translator.get(Keys.GhostAlwaysHide) + " "
                    + Translator.get(Keys.GhostAlwaysVisible) + " "
                    + Translator.get(Keys.GhostMarkAsRead)
                    + " ghost exception override per chat mark read reaction quick toggle badge indicator";
        }
        return null;
    }
}
