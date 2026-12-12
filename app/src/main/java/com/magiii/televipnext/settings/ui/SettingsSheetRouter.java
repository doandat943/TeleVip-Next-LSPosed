package com.magiii.televipnext.settings.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.connections.ProxyScraper;
import com.magiii.televipnext.features.connections.ProxyScraperConfig;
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
import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.features.messages.AutoSplitHooks;
import com.magiii.televipnext.features.chats.AutoForwardConfig;
import com.magiii.televipnext.features.chats.AutoForwardHooks;
import com.magiii.televipnext.features.chats.AutoReplyConfig;
import com.magiii.televipnext.features.chats.AutoReplyHooks;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.ChatUxHooks;
import com.magiii.televipnext.features.chats.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.NotificationGuardHooks;
import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightHooks;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.features.messages.CopyAttributionConfig;
import com.magiii.televipnext.features.messages.ForwardAsCopyHelper;
import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.ChatListUxHooks;
import com.magiii.televipnext.features.ui.CustomFontConfig;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.PeerBadges;
import com.magiii.televipnext.features.ui.PeerBadgesConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Single dispatch table for Settings sheet rows: summary pill labels, sheet launchers,
 * and section header badge icons extracted cleanly from {@link SettingsActivity}.
 */
final class SettingsSheetRouter {

    interface HostCallbacks {
        void onLabelChanged(String newLabel);
        void onRestartStateChanged();
        void onNativeItemEnabled(ConfigItem item);
        void onRefreshNativeChips();
    }

    private static volatile Handler mainHandler;
    private static volatile int cachedNotesAccount = Integer.MIN_VALUE;
    private static volatile int cachedNotesCount = -1;

    private SettingsSheetRouter() {}

    private static void postToMain(Runnable r) {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        h.post(r);
    }

    static boolean isAsyncSummaryKey(String key) {
        return Keys.PrivateChatNotes.equals(key);
    }

    static void loadSummaryLabelAsync(Context context, String key, Consumer<String> onReady) {
        if (onReady == null || key == null) return;
        if (!Keys.PrivateChatNotes.equals(key)) {
            onReady.accept(resolveSummaryLabel(context, key));
            return;
        }
        final int account = UserConfig.getSelectedAccount();
        MessageStorage.getStorage().post(() -> {
            VaultDatabase db = VaultDatabase.getInstance();
            int count = db != null ? db.countNotes(account, HiddenChatsSession.getConcealedDialogs(account)) : 0;
            cachedNotesAccount = account;
            cachedNotesCount = Math.max(0, count);
            final String label = formatNotesCount(cachedNotesCount);
            postToMain(() -> onReady.accept(label));
        });
    }

    private static String formatNotesCount(int count) {
        return count <= 0
                ? "0"
                : String.format(Locale.getDefault(), Translator.get(Keys.ChatNotesCountFormat), count);
    }

    static boolean isSheetKey(String key) {
        if (key == null) return false;
        return Keys.SayWhereCopyCameFrom.equals(key)
                || Keys.ShowMediaFileSize.equals(key)
                || Keys.PlaybackPack.equals(key)
                || Keys.ChatListUx.equals(key)
                || Keys.HideBottomBarTabs.equals(key)
                || Keys.ProxyScraper.equals(key)
                || Keys.MessageFilters.equals(key)
                || Keys.TranslatorProvider.equals(key)
                || Keys.ShowDeletedMessages.equals(key)
                || Keys.ConfirmBeforeSending.equals(key)
                || Keys.AutoSplitLongMessages.equals(key)
                || Keys.MessageContextMenu.equals(key)
                || Keys.KeywordHighlight.equals(key)
                || Keys.AutoReply.equals(key)
                || Keys.AutoForward.equals(key)
                || Keys.NotificationGuard.equals(key)
                || Keys.ChatUxPack.equals(key)
                || Keys.CustomMessageTimeFormat.equals(key)
                || Keys.PeerBadges.equals(key)
                || Keys.PrivateChatNotes.equals(key)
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
        if (Keys.KeywordHighlight.equals(key)) {
            return KeywordHighlightConfig.formatSummaryLabel(
                    KeywordHighlightConfig.load(),
                    Translator.get(Keys.CopyAttrOff));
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
        if (Keys.PrivateChatNotes.equals(key)) {
            int account = UserConfig.getSelectedAccount();
            int count = (cachedNotesAccount == account && cachedNotesCount >= 0) ? cachedNotesCount : 0;
            return formatNotesCount(count);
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
        return BottomBarTabsConfig.formatSummaryLabel(
                BottomBarTabsConfig.load(),
                Translator.get(Keys.BottomTabsDefault),
                Translator.get(Keys.BottomTabsCustom),
                Translator.get(Keys.BottomTabsHidden));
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
                cb.onRestartStateChanged();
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
                if (enabled) {
                    TranslatorHooks.init();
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
        } else if (Keys.PrivateChatNotes.equals(key)) {
            ChatNotesSheet.show(context, p, () -> loadSummaryLabelAsync(context, key, cb::onLabelChanged));
        } else if (Keys.MessageContextMenu.equals(key)) {
            MessageMenuSheet.show(context, p, () -> {
                MessageMenuConfig.State st = MessageMenuConfig.load();
                item.setEnable(st.enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
            });
        } else if (Keys.KeywordHighlight.equals(key)) {
            KeywordHighlightSheet.show(context, p, () -> {
                boolean enabled = KeywordHighlightConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
                if (enabled) KeywordHighlightHooks.init();
            });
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
            HiddenChatsSheet.openFromSettings(context, p, () -> {
                boolean enabled = HiddenChatsConfig.isEnabled();
                item.setEnable(enabled);
                cb.onLabelChanged(resolveSummaryLabel(context, key));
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
        } else {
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
            iconType = UiDesign.ICON_GHOST;
        } else if (Keys.PrivacyProtectionSettings.equals(headerKey)) {
            bgColor = Color.rgb(88, 86, 214);
            iconType = UiDesign.ICON_VAULT;
        } else if (Keys.MessagesSettings.equals(headerKey)) {
            bgColor = Color.rgb(52, 199, 89);
            iconType = UiDesign.ICON_MESSAGES;
        } else if (Keys.SendingInteractionSettings.equals(headerKey)) {
            bgColor = Color.rgb(14, 165, 233);
            iconType = UiDesign.ICON_TELEGRAM;
        } else if (Keys.MediaSettings.equals(headerKey)) {
            bgColor = Color.rgb(255, 77, 126);
            iconType = UiDesign.ICON_MEDIA;
        } else if (Keys.DisplayFormattingSettings.equals(headerKey)) {
            bgColor = Color.rgb(42, 196, 155);
            iconType = UiDesign.ICON_UI;
        } else if (Keys.InterfaceLayoutSettings.equals(headerKey)) {
            bgColor = Color.rgb(175, 82, 222);
            iconType = UiDesign.ICON_STORIES;
        } else if (Keys.ConnectionsSettings.equals(headerKey)) {
            bgColor = Color.rgb(14, 165, 233);
            iconType = UiDesign.ICON_CONNECTIONS;
        } else if (Keys.PremiumSettings.equals(headerKey)) {
            bgColor = Color.rgb(120, 92, 246);
            iconType = UiDesign.ICON_PREMIUM;
        } else {
            bgColor = Color.rgb(255, 138, 52);
            iconType = UiDesign.ICON_SPARKLES;
        }
        return UiDesign.UiIcons.badgeDrawable(p, bgColor, r, iconType, ContrastGuard.bestOnColor(bgColor));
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
                    + Translator.get(Keys.CopyAttrStyleLayout)
                    + " copy attribution forward source sender header footer quote italic bold";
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
                    + Translator.get(Keys.BottomTabsHide)
                    + " bottom navigation bar tabs hide customize contacts calls settings";
        }
        if (Keys.KeywordHighlight.equals(key)) {
            return Translator.get(Keys.KeywordHighlightTintBubble) + " "
                    + Translator.get(Keys.KeywordHighlightCaseSensitive) + " "
                    + Translator.get(Keys.KeywordHighlightInputHint)
                    + " keyword highlight watch alert color word bubble tint mention";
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
                    + " peer badges mutual contact admin bot scam fake verified premium dc avatar profile";
        }
        if (Keys.ProxyScraper.equals(key)) {
            return Translator.get(Keys.ProxyScraperRowTitle) + " "
                    + Translator.get(Keys.ProxyScraperRemoveDeadTitle) + " "
                    + Translator.get(Keys.ProxyScraperSourcesTitle) + " mtproto channel";
        }
        if (Keys.MessageFilters.equals(key)) {
            return Translator.get(Keys.FilterTabRules) + " "
                    + Translator.get(Keys.FilterTabShadowBan) + " "
                    + Translator.get(Keys.FilterPresetsTitle) + " "
                    + Translator.get(Keys.FilterHideBlockedTitle)
                    + " keyword filter anti-ad shadow ban block spam";
        }
        if (Keys.TranslatorProvider.equals(key)) {
            return Translator.get(Keys.TranslatorSectionProvider) + " "
                    + Translator.get(Keys.TranslatorUnlockChatTitle) + " "
                    + Translator.get(Keys.TranslatorTargetLangTitle)
                    + " google bing yandex deepl deeplx openai chatgpt gemini deepseek translate";
        }
        if (Keys.ShowDeletedMessages.equals(key)) {
            return Translator.get(Keys.ShowDeletedPrivate) + " "
                    + Translator.get(Keys.ShowDeletedGroups) + " "
                    + Translator.get(Keys.ShowDeletedChannels) + " "
                    + Translator.get(Keys.DeletedTabArchive) + " "
                    + Translator.get(Keys.ClearDeletedMessages) + " "
                    + Translator.get(Keys.DeletedExcludedChats) + " "
                    + Translator.get(Keys.DeletedIgnoreBots) + " "
                    + Translator.get(Keys.DeletedIgnoreOwn) + " "
                    + Translator.get(Keys.DeletedSaveMedia) + " "
                    + Translator.get(Keys.DeletedHighlightBubble)
                    + " anti-delete deleted vault archive backup json restore media highlight bubble clear history";
        }
        if (Keys.ConfirmBeforeSending.equals(key)) {
            return Translator.get(Keys.ConfirmSendSticker) + " "
                    + Translator.get(Keys.ConfirmSendGif) + " "
                    + Translator.get(Keys.ConfirmSendVoice) + " "
                    + Translator.get(Keys.ConfirmSendRoundVideo) + " "
                    + Translator.get(Keys.ConfirmSendCall)
                    + " confirm ask send sticker gif voice round video call accidental";
        }
        if (Keys.AutoSplitLongMessages.equals(key)) {
            return Translator.get(Keys.AutoSplitChunkSize) + " "
                    + Translator.get(Keys.AutoSplitChunkDelay) + " "
                    + Translator.get(Keys.AutoSplitReplyFirstOnly) + " "
                    + Translator.get(Keys.AutoSplitSilentFollowUp)
                    + " split long message chunk 4096 markdown paragraph";
        }
        if (Keys.PrivateChatNotes.equals(key)) {
            return Translator.get(Keys.PrivateChatNote) + " "
                    + Translator.get(Keys.ChatNotePinBanner) + " "
                    + Translator.get(Keys.ChatNotesShowBanner)
                    + " private note memo reminder chat profile pin banner";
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
                    + Translator.get(Keys.CleanLinksFixPreviews)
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
                    + Translator.get(Keys.PrivacyShieldBypassEmulator) + " "
                    + Translator.get(Keys.PrivacyShieldPowerOffAccounts) + " "
                    + Translator.get(Keys.PrivacyShieldDuressPinBtn)
                    + " privacy shield telemetry analytics log screenshot draft local search secret chat geolocation lock passcode receive only camera gallery rear lens emulator duress pin power off account";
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
            return Translator.get(Keys.MenuHubChatTools) + " "
                    + Translator.get(Keys.MenuHubMessageActions) + " "
                    + Translator.get(Keys.MsgMenuDetails) + " "
                    + Translator.get(Keys.MsgMenuForwardPlainText) + " "
                    + Translator.get(Keys.MsgMenuSaveCoverArt) + " "
                    + Translator.get(Keys.MsgMenuHideForMe) + " "
                    + Translator.get(Keys.MsgMenuSendReadHere) + " "
                    + Translator.get(Keys.BookmarksTitle)
                    + " menu hub pin tools overflow chat message details inspector json plain text forward cover art thumbnail hide native local read receipt bookmark cache";
        }
        if (Keys.ChatUxPack.equals(key)) {
            return Translator.get(Keys.ChatUxMentionById) + " "
                    + Translator.get(Keys.ChatUxNormalPaste) + " "
                    + Translator.get(Keys.ChatUxHideKeyboardScroll) + " "
                    + Translator.get(Keys.ChatUxDisableNextTopic) + " "
                    + Translator.get(Keys.ChatUxHideChannelShare) + " "
                    + Translator.get(Keys.ChatUxHideReactions) + " "
                    + Translator.get(Keys.ChatUxMyMessages) + " "
                    + Translator.get(Keys.ChatUxFakeTyping) + " "
                    + Translator.get(Keys.ChatUxDisableDoubleTapReaction) + " "
                    + Translator.get(Keys.ChatUxTurnOffReactionEffects) + " "
                    + Translator.get(Keys.ChatUxHideGreetingStickers) + " "
                    + Translator.get(Keys.ChatUxHideTranslateBar) + " "
                    + Translator.get(Keys.ChatUxHideChannelBarButtons) + " "
                    + Translator.get(Keys.ChatUxHideSendAs) + " "
                    + Translator.get(Keys.ChatUxHideTimeOnStickers) + " "
                    + Translator.get(Keys.ChatUxStickerScaleTitle) + " "
                    + Translator.get(Keys.ChatUxDefaultHideSenderForward) + " "
                    + Translator.get(Keys.ChatUxTextDirectionMenu) + " "
                    + Translator.get(Keys.SpecialContactsBtn)
                    + " chat composer mention id paste keyboard scroll forum topic share button reactions my messages fake typing double tap effect sticker size time greeting translate bar send as rtl ltr forward crop special contacts";
        }
        if (Keys.PlaybackPack.equals(key)) {
            return Translator.get(Keys.PlaybackVoiceOneAtATime) + " "
                    + Translator.get(Keys.PlaybackVoiceQuietLocked) + " "
                    + Translator.get(Keys.PlaybackStartVideosMuted) + " "
                    + Translator.get(Keys.PlaybackDataSaverHold) + " "
                    + Translator.get(Keys.PlaybackLyricsLookup) + " "
                    + Translator.get(Keys.PlaybackDoubleTapSkipTitle) + " "
                    + Translator.get(Keys.PlaybackVolumeKeysKeepMuted) + " "
                    + Translator.get(Keys.PlaybackVoiceFullPlayer) + " "
                    + Translator.get(Keys.PlaybackBestQualityMedia) + " "
                    + Translator.get(Keys.PlaybackSequentialDownloads)
                    + " playback voice audio lock screen muted video double tap skip seek data saver lyrics lrclib volume key hd quality music player sequential download";
        }
        if (Keys.ChatListUx.equals(key)) {
            return Translator.get(Keys.ChatListUxDisableSwipe) + " "
                    + Translator.get(Keys.ChatListUxDisableHaptics) + " "
                    + Translator.get(Keys.ChatListUxHideFolderCounters) + " "
                    + Translator.get(Keys.ChatListUxLongPressTitle) + " "
                    + Translator.get(Keys.ChatListUxOpenByIdBtn) + " "
                    + Translator.get(Keys.ChatListUxRenameLocalBtn) + " "
                    + Translator.get(Keys.ChatListUxDisablePullArchive) + " "
                    + Translator.get(Keys.ChatListUxHideContactsRow) + " "
                    + Translator.get(Keys.ChatListUxQuietContactsNag) + " "
                    + Translator.get(Keys.ChatListUxStyledSearch) + " "
                    + Translator.get(Keys.ChatListUxLaunchFolderBtn) + " "
                    + Translator.get(Keys.ChatListUxTypeFoldersBtn)
                    + " chat list swipe haptic vibration folder tab counter unread title emoji open by id nickname alias rename pull archive styled unicode search launch folder compact bottom bar side menu";
        }
        if (Keys.CustomAppFont.equals(key)) {
            return Translator.get(Keys.CustomFontSlotRegular) + " "
                    + Translator.get(Keys.CustomFontSlotBold) + " "
                    + Translator.get(Keys.CustomFontSlotItalic) + " "
                    + Translator.get(Keys.CustomFontSlotMono)
                    + " font typeface ttf otf custom typography appearance style";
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
                    + Translator.get(Keys.HiddenChatsStealthSettings)
                    + " hidden chats vault lock pin fingerprint biometric decoy secret hide privacy";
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
                    + " ghost exception override whitelist per chat mark read reaction quick toggle badge indicator";
        }
        return null;
    }
}
