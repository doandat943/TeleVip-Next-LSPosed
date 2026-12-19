package com.magiii.televipnext.settings.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;

import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.CoreFeatureCatalog;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.ui.DesignStudioSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.features.chats.ChatComposerConfig;
import com.magiii.televipnext.features.chats.ChatComposerHooks;
import com.magiii.televipnext.features.chats.export.FullAccountHistoryExporter;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardHooks;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyHooks;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardHooks;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.connections.callrecord.CallRecordingHooks;
import com.magiii.televipnext.features.connections.proxy.ProxyScraper;
import com.magiii.televipnext.features.connections.proxy.ProxyScraperConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.filters.ui.MessageFiltersSheet;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.media.PlaybackHooks;
import com.magiii.televipnext.features.media.ShowMediaFileSize;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.features.messages.ZalgoFilterHooks;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitHooks;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionConfig;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;
import com.magiii.televipnext.features.messages.time.HijriDate;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.links.CleanLinksHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.system.DisableAppLogging;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.translator.TranslatorHooks;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenHooks;
import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadges;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.settings.SettingsSheetNavigationHost;
import com.magiii.televipnext.settings.SettingsSheetRegistry;
import com.magiii.televipnext.settings.about.CreditsSheet;
import com.magiii.televipnext.settings.sheets.AutoForwardSheet;
import com.magiii.televipnext.settings.sheets.AutoReplySheet;
import com.magiii.televipnext.settings.sheets.AutoSplitSheet;
import com.magiii.televipnext.settings.sheets.BackupRestoreSheet;
import com.magiii.televipnext.settings.sheets.BottomBarTabsSheet;
import com.magiii.televipnext.settings.sheets.CallRecordingSheet;
import com.magiii.televipnext.settings.sheets.ChatScreenSheet;
import com.magiii.televipnext.settings.sheets.ChatListSheet;
import com.magiii.televipnext.settings.sheets.ChatComposerSheet;
import com.magiii.televipnext.settings.sheets.CleanLinksSheet;
import com.magiii.televipnext.settings.sheets.ConfirmSendingSheet;
import com.magiii.televipnext.settings.sheets.ForwardAttributionSheet;
import com.magiii.televipnext.settings.sheets.CustomFontSheet;
import com.magiii.televipnext.settings.sheets.DeletedMessagesSheet;
import com.magiii.televipnext.settings.sheets.GhostModeSheet;
import com.magiii.televipnext.settings.sheets.HiddenChatsSheet;
import com.magiii.televipnext.settings.sheets.MediaFileSizeSheet;
import com.magiii.televipnext.settings.sheets.ContextMenusSheet;
import com.magiii.televipnext.settings.sheets.MessageTimeFormatSheet;
import com.magiii.televipnext.settings.sheets.NotificationGuardSheet;
import com.magiii.televipnext.settings.sheets.PeerBadgesSheet;
import com.magiii.televipnext.settings.sheets.PlaybackSheet;
import com.magiii.televipnext.settings.sheets.PrivacyShieldSheet;
import com.magiii.televipnext.settings.sheets.ProxyScraperSheet;
import com.magiii.televipnext.settings.sheets.SpecialContactsSheet;
import com.magiii.televipnext.settings.sheets.StoragePathSheet;
import com.magiii.televipnext.settings.sheets.TranslatorSheet;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Single runtime dispatch map for all 33 sheets registered in {@link SettingsSheetRegistry}
 * (27 setting-row sheets, 5 entry cards, and Credits).
 *
 * <p>Every sheet key maps to one {@link SheetBinding} (summary pill label + modal launcher
 * automatically wrapped in {@link SettingsSheetNavigationHost#runInSheetScope}), while section
 * badges derive from {@link CoreFeatureCatalog} and search keywords from {@link SettingsSheetRegistry}.
 */
public final class SettingsSheetRouter {

    interface HostCallbacks {
        default void onLabelChanged(String newLabel) {}
        default void onRestartStateChanged() {}
        default void onRebuildRequested() {}
        default void onDesignChanged() {}
        default void onShowToast(String message, long durationMs) {}
        default void onNativeItemEnabled(ConfigItem item) {}
        default void onRefreshNativeChips() {}
    }

    @FunctionalInterface
    private interface SheetLauncher {
        void open(Context context, ConfigItem item, UiDesign.Palette p, HostCallbacks cb);
    }

    private static final class SheetBinding {
        final Function<Context, String> summary;
        final SheetLauncher launcher;

        SheetBinding(Function<Context, String> summary, SheetLauncher launcher) {
            this.summary = summary;
            this.launcher = launcher;
        }
    }

    private static final Map<String, SheetBinding> BINDINGS;

    static {
        Map<String, SheetBinding> m = new LinkedHashMap<>();

        reg(m, Keys.ForwardAttribution,
                ctx -> Translator.get(
                        (ForwardAttributionConfig.isEnabled() || ForwardAttributionConfig.getDefaultHideSender())
                                ? Keys.CopyAttrOn : Keys.CopyAttrOff),
                (ctx, item, p, cb) -> ForwardAttributionSheet.show(ctx, p, () -> {
                    item.setEnable(ForwardAttributionConfig.isEnabled() || ForwardAttributionConfig.getDefaultHideSender());
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    ForwardAsCopyHelper.init();
                }));

        reg(m, Keys.MediaFileSize,
                ctx -> MediaFileSizeConfig.formatSummaryLabel(
                        MediaFileSizeConfig.load(),
                        Translator.get(Keys.MediaFileSizeOn),
                        Translator.get(Keys.MediaFileSizeOff)),
                (ctx, item, p, cb) -> MediaFileSizeSheet.show(ctx, p, () -> {
                    boolean enabled = MediaFileSizeConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) ShowMediaFileSize.init();
                }));

        reg(m, Keys.Playback,
                ctx -> PlaybackConfig.formatSummaryLabel(
                        PlaybackConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> PlaybackSheet.show(ctx, p, () -> {
                    boolean enabled = PlaybackConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) PlaybackHooks.init();
                }));

        reg(m, Keys.ChatList,
                ctx -> ChatListConfig.formatSummaryLabel(
                        ChatListConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> ChatListSheet.show(ctx, p, () -> {
                    boolean enabled = ChatListConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) ChatListHooks.init();
                }));

        reg(m, Keys.ProxyScraper,
                ctx -> ProxyScraperConfig.formatSummaryLabel(
                        ProxyScraperConfig.isEnabled(),
                        ProxyScraperConfig.getChannels(),
                        Translator.get(Keys.ProxyScraperOff)),
                (ctx, item, p, cb) -> ProxyScraperSheet.show(ctx, p, () -> {
                    boolean enabled = ProxyScraperConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) ProxyScraper.init();
                }));

        reg(m, Keys.CallRecording,
                ctx -> CallRecordConfig.formatSummaryLabel(
                        CallRecordConfig.load(),
                        Translator.get(Keys.CopyAttrOff),
                        Translator.get(Keys.CallRecordSummaryAuto),
                        Translator.get(Keys.CallRecordSummaryManual)),
                (ctx, item, p, cb) -> CallRecordingSheet.show(ctx, p, () -> {
                    boolean enabled = CallRecordConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) CallRecordingHooks.init();
                }));

        reg(m, Keys.MessageFilters,
                ctx -> MessageFilterConfig.formatSummaryLabel(
                        MessageFilterConfig.getState(),
                        Translator.get(Keys.FilterStatusOff),
                        Translator.get(Keys.FilterStatusOn),
                        Translator.get(Keys.FilterStatusRules),
                        Translator.get(Keys.FilterStatusBans),
                        Translator.get(Keys.FilterStatusRulesBans)),
                (ctx, item, p, cb) -> MessageFiltersSheet.show(ctx, p, () -> {
                    boolean enabled = MessageFilterConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) {
                        MessageFilterHooks.init();
                        if (ZalgoFilterHooks.isEnabled()) {
                            ZalgoFilterHooks.init();
                        }
                        cb.onNativeItemEnabled(item);
                    } else {
                        cb.onRefreshNativeChips();
                    }
                    MessageFilterHooks.refreshVisibleViews();
                }));

        reg(m, Keys.Translator,
                ctx -> TranslatorConfig.formatSummaryLabel(
                        TranslatorConfig.getState(),
                        Translator.get(Keys.TranslatorStatusOff),
                        Translator.get(Keys.CopyAttrOn)),
                (ctx, item, p, cb) -> TranslatorSheet.show(ctx, p, () -> {
                    boolean enabled = TranslatorConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (TranslatorConfig.getState().hasAnyActiveFeature()) {
                        TranslatorHooks.init();
                    }
                    TranslatorHooks.refreshVisibleBubbleCells();
                    if (enabled) {
                        cb.onNativeItemEnabled(item);
                    } else {
                        cb.onRefreshNativeChips();
                    }
                }));

        reg(m, Keys.DeletedMessages,
                ctx -> {
                    boolean priv = ConfigManager.showDeletedPrivate != null && ConfigManager.showDeletedPrivate.isEnable();
                    boolean grp = ConfigManager.showDeletedGroups != null && ConfigManager.showDeletedGroups.isEnable();
                    boolean ch = ConfigManager.showDeletedChannels != null && ConfigManager.showDeletedChannels.isEnable();
                    int count = (priv ? 1 : 0) + (grp ? 1 : 0) + (ch ? 1 : 0);
                    if (count == 0) return Translator.get(Keys.CopyAttrOff);
                    if (count == 3) return Translator.get(Keys.CopyAttrOn);
                    return count + "/3";
                },
                (ctx, item, p, cb) -> DeletedMessagesSheet.show(ctx, p, () -> {
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (ConfigManager.isShowDeletedAnyEnabled()) {
                        cb.onNativeItemEnabled(item);
                    } else {
                        cb.onRefreshNativeChips();
                    }
                }));

        reg(m, Keys.ConfirmSending,
                ctx -> ConfirmSendingConfig.formatSummaryLabel(
                        ConfirmSendingConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> ConfirmSendingSheet.show(ctx, p, () -> {
                    boolean enabled = ConfirmSendingConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) ConfirmSendingHooks.init();
                }));

        reg(m, Keys.AutoSplit,
                ctx -> AutoSplitConfig.formatSummaryLabel(
                        AutoSplitConfig.load(),
                        Translator.get(Keys.CopyAttrOff),
                        Translator.get(Keys.AutoSplitDelayInstant)),
                (ctx, item, p, cb) -> AutoSplitSheet.show(ctx, p, () -> {
                    boolean enabled = AutoSplitConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) AutoSplitHooks.init();
                }));

        reg(m, Keys.ContextMenus,
                ctx -> MenuHubConfig.formatSummaryLabel(
                        MenuHubConfig.load(),
                        MessageMenuConfig.load(),
                        Translator.get(Keys.MenuHubSummaryHub),
                        Translator.get(Keys.MenuHubSummaryFlat)),
                (ctx, item, p, cb) -> ContextMenusSheet.show(
                        ctx, p, () -> cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()))));

        reg(m, Keys.AutoReply,
                ctx -> AutoReplyConfig.formatSummaryLabel(
                        AutoReplyConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> AutoReplySheet.show(ctx, p, () -> {
                    boolean enabled = AutoReplyConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) AutoReplyHooks.init();
                }));

        reg(m, Keys.AutoForward,
                ctx -> AutoForwardConfig.formatSummaryLabel(
                        AutoForwardConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> AutoForwardSheet.show(ctx, p, () -> {
                    boolean enabled = AutoForwardConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) AutoForwardHooks.init();
                }));

        reg(m, Keys.NotificationGuard,
                ctx -> NotificationGuardConfig.formatSummaryLabel(
                        NotificationGuardConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff),
                        Translator.get(Keys.NotificationGuardDndBadge)),
                (ctx, item, p, cb) -> NotificationGuardSheet.show(ctx, p, () -> {
                    boolean enabled = NotificationGuardConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) NotificationGuardHooks.init();
                }));

        reg(m, Keys.ChatComposer,
                ctx -> ChatComposerConfig.formatSummaryLabel(
                        ChatComposerConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> ChatComposerSheet.show(ctx, p, () -> {
                    boolean enabled = ChatComposerConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) ChatComposerHooks.init();
                }));

        reg(m, Keys.ChatScreen,
                ctx -> ChatScreenConfig.formatSummaryLabel(
                        ChatScreenConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> ChatScreenSheet.show(ctx, p, () -> {
                    boolean enabled = ChatScreenConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) ChatScreenHooks.init();
                }));

        reg(m, Keys.SpecialContacts,
                ctx -> {
                    int count = SpecialContactsSheet.getVisibleSpecialContactsCount();
                    return count <= 0
                            ? Translator.get(Keys.CopyAttrOff)
                            : Translator.get(Keys.SpecialContactsTrackedCount, count);
                },
                (ctx, item, p, cb) -> SpecialContactsSheet.show(ctx, p, () -> {
                    item.setEnable(SpecialContactsStore.getTrackedCount() > 0);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                }));

        reg(m, Keys.MessageTimeFormat,
                ctx -> {
                    MessageTimeConfig.State st = MessageTimeConfig.load();
                    String calLabel = null;
                    if (st != null && st.hasCustomCalendar()) {
                        int cal = MessageTimeConfig.sanitizeCalendarType(st.calendarType);
                        calLabel = Translator.get(cal == ConverterCalendar.CALENDAR_HIJRI ? Keys.Hijri
                                : cal == ConverterCalendar.CALENDAR_PERSIAN ? Keys.Persian
                                : Keys.Lunisolar);
                    }
                    return MessageTimeConfig.formatSummaryLabel(
                            st,
                            Translator.get(Keys.CopyAttrOff),
                            Translator.get(Keys.MessageTimeTimezoneSystem),
                            calLabel);
                },
                (ctx, item, p, cb) -> MessageTimeFormatSheet.show(ctx, p, () -> {
                    boolean enabled = MessageTimeConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) {
                        MessageTimeModifier.init();
                        if (MessageTimeConfig.getEffectiveCalendarType() != ConverterCalendar.CALENDAR_GREGORIAN) {
                            HijriDate.init();
                        }
                    }
                }));

        reg(m, Keys.PeerBadges,
                ctx -> PeerBadgesConfig.formatSummaryLabel(
                        PeerBadgesConfig.load(),
                        Translator.get(Keys.MediaFileSizeOn),
                        Translator.get(Keys.MediaFileSizeOff)),
                (ctx, item, p, cb) -> PeerBadgesSheet.show(ctx, p, () -> {
                    boolean enabled = PeerBadgesConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) PeerBadges.init();
                    PeerBadges.refreshLiveViews();
                }));

        reg(m, Keys.CleanLinks,
                ctx -> CleanLinksConfig.formatSummaryLabel(
                        CleanLinksConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> CleanLinksSheet.show(ctx, p, () -> {
                    boolean enabled = CleanLinksConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) CleanLinksHooks.init();
                }));

        reg(m, Keys.PrivacyShield,
                ctx -> PrivacyShieldConfig.formatSummaryLabel(
                        PrivacyShieldConfig.load(),
                        Translator.get(Keys.CopyAttrOn),
                        Translator.get(Keys.CopyAttrOff)),
                (ctx, item, p, cb) -> PrivacyShieldSheet.show(ctx, p, () -> {
                    PrivacyShieldConfig.State st = PrivacyShieldConfig.load();
                    boolean enabled = st != null && st.enabled;
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) {
                        PrivacyShieldHooks.init();
                        if (st.disableAppLogging) {
                            DisableAppLogging.init();
                        }
                    }
                }));

        reg(m, Keys.CustomFont,
                ctx -> CustomFontConfig.formatSummaryLabel(
                        CustomFontConfig.load(ctx),
                        Translator.get(Keys.CopyAttrOff),
                        Translator.get(Keys.CustomFontActiveLabel)),
                (ctx, item, p, cb) -> CustomFontSheet.show(ctx, p, () -> {
                    item.setEnable(CustomFontConfig.isEnabled());
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    cb.onRestartStateChanged();
                }));

        reg(m, Keys.StoragePath,
                ctx -> StoragePathConfig.formatSummaryLabel(
                        StoragePathConfig.load(),
                        Translator.get(Keys.CopyAttrOff),
                        Translator.get(Keys.StorageSummarySmart),
                        Translator.get(Keys.StorageSummaryCustom)),
                (ctx, item, p, cb) -> StoragePathSheet.show(ctx, p, () -> {
                    boolean enabled = StoragePathConfig.isEnabled();
                    item.setEnable(enabled);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (enabled) StoragePathHooks.init();
                }));

        reg(m, Keys.HiddenChats,
                ctx -> HiddenChatsConfig.formatSummaryLabel(
                        HiddenChatsConfig.load(ctx),
                        Translator.get(Keys.CopyAttrOff),
                        Translator.get(Keys.HiddenChatsStatusProtected)),
                (ctx, item, p, cb) -> {
                    final boolean[] lastStealth = { HiddenChatsConfig.isStealthHiddenInSettings() };
                    HiddenChatsSheet.openFromSettings(ctx, p, () -> {
                        item.setEnable(HiddenChatsConfig.isEnabled());
                        cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                        boolean curStealth = HiddenChatsConfig.isStealthHiddenInSettings();
                        if (curStealth != lastStealth[0]) {
                            lastStealth[0] = curStealth;
                            cb.onRebuildRequested();
                        }
                    });
                });

        reg(m, Keys.GhostMode,
                ctx -> {
                    int active = 0;
                    if (ConfigManager.markReadAfterSend != null && ConfigManager.markReadAfterSend.isEnable()) active++;
                    if (ConfigManager.markReadOnReaction != null && ConfigManager.markReadOnReaction.isEnable()) active++;
                    if (ConfigManager.ghostQuickToggle != null && ConfigManager.ghostQuickToggle.isEnable()) active++;
                    if (ConfigManager.ghostChatIndicator != null && ConfigManager.ghostChatIndicator.isEnable()) active++;
                    int account = UserConfig.getSelectedAccount();
                    int exceptions = GhostConfig.getVisibleOverrideCount(HiddenChatsSession.getConcealedDialogs(account));
                    return GhostConfig.formatOptionsAndExceptionsSummary(active, 4, exceptions);
                },
                (ctx, item, p, cb) -> GhostModeSheet.show(ctx, p, () -> {
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    if (ConfigManager.markReadAfterSend != null && ConfigManager.markReadAfterSend.isEnable()) {
                        cb.onNativeItemEnabled(ConfigManager.markReadAfterSend);
                    } else {
                        cb.onRefreshNativeChips();
                    }
                }));

        reg(m, Keys.BottomBarTabs,
                ctx -> BottomBarTabsConfig.formatSummaryLabel(
                        BottomBarTabsConfig.load(),
                        Translator.get(Keys.BottomTabsDefault),
                        Translator.get(Keys.BottomTabsCustom),
                        Translator.get(Keys.BottomTabsHidden)),
                (ctx, item, p, cb) -> BottomBarTabsSheet.show(ctx, p, () -> {
                    boolean customized = BottomBarTabsConfig.isCustomized();
                    item.setEnable(customized);
                    cb.onLabelChanged(resolveSummaryLabel(ctx, item.getKey()));
                    HideBottomBarTabs.init();
                    if (customized) {
                        cb.onNativeItemEnabled(item);
                    } else {
                        cb.onRefreshNativeChips();
                    }
                }));

        // Entry-card sheets (5) + Credits (1)
        reg(m, Keys.DesignStudio,
                ctx -> Translator.get(DesignConfig.getState().resolveMaterial().labelKey),
                (ctx, item, p, cb) -> DesignStudioSheet.show(ctx, cb::onDesignChanged, () -> {
                    ConfigItem lgItem = ConfigManager.liquidGlass;
                    if (lgItem != null) {
                        if (LiquidGlass.hasActiveOverride()) {
                            cb.onNativeItemEnabled(lgItem);
                        } else {
                            cb.onRefreshNativeChips();
                        }
                    }
                }));

        reg(m, Keys.AiSettings,
                ctx -> AiConfig.formatSummaryLabel(AiConfig.getState(), Translator.get(Keys.VaultOpenBtn)),
                (ctx, item, p, cb) -> AiSettingsSheet.show(ctx, p,
                        () -> cb.onLabelChanged(resolveSummaryLabel(ctx, Keys.AiSettings))));

        reg(m, Keys.Vault,
                ctx -> Translator.get(Keys.VaultOpenBtn),
                (ctx, item, p, cb) -> VaultSheet.show(ctx, p, () -> cb.onLabelChanged(null)));

        reg(m, Keys.FullExport,
                ctx -> Translator.get(Keys.VaultOpenBtn),
                (ctx, item, p, cb) -> FullAccountHistoryExporter.showFullExportSheet(ctx));

        reg(m, Keys.BackupRestore,
                ctx -> Translator.get(Keys.VaultOpenBtn),
                (ctx, item, p, cb) -> BackupRestoreSheet.show(ctx, p, cb::onDesignChanged, () -> {
                    cb.onDesignChanged();
                    cb.onShowToast(Translator.get(Keys.FactoryResetSuccess), 2400L);
                }));

        reg(m, Keys.Credits,
                ctx -> "",
                (ctx, item, p, cb) -> CreditsSheet.show(ctx, cb::onRebuildRequested));

        BINDINGS = Collections.unmodifiableMap(m);
    }

    private static void reg(
            Map<String, SheetBinding> map,
            String key,
            Function<Context, String> summary,
            SheetLauncher launcher) {
        map.put(key, new SheetBinding(summary, launcher));
    }

    private SettingsSheetRouter() {}

    public static Set<String> registeredSheetKeys() {
        return BINDINGS.keySet();
    }

    static boolean isSheetKey(String key) {
        return SettingsSheetRegistry.isSheetRowId(key) && BINDINGS.containsKey(key);
    }

    static String resolveSummaryLabel(Context context, String key) {
        SheetBinding b = key != null ? BINDINGS.get(key) : null;
        return b != null ? b.summary.apply(context) : "";
    }

    static void openSheet(
            Context context, ConfigItem item, UiDesign.Palette p, HostCallbacks cb) {
        String key = item != null ? item.getKey() : null;
        openSheet(context, key, item, p, cb);
    }

    static void openSheet(
            Context context, String sheetId, ConfigItem item, UiDesign.Palette p, HostCallbacks cb) {
        SheetBinding b = sheetId != null ? BINDINGS.get(sheetId) : null;
        if (b == null) return;
        HostCallbacks safeCb = cb != null ? cb : new HostCallbacks() {};
        SettingsSheetNavigationHost.runInSheetScope(sheetId, null, () -> b.launcher.open(context, item, p, safeCb));
    }

    static Drawable createSectionBadge(Context context, String headerKey, UiDesign.Palette p) {
        int r = Math.round(8f * context.getResources().getDisplayMetrics().density);
        CoreFeatureCatalog.SectionSpec sec = CoreFeatureCatalog.getSection(headerKey);
        int bgColor = sec != null ? sec.badgeColorRgb : 0xFFFF8A34;
        int iconType = sec != null ? toVectorIcon(sec.badgeIcon) : UiVectorIcons.ICON_BUG;
        return UiDesign.badgeDrawable(p, bgColor, r, iconType, ContrastGuard.bestOnColor(bgColor));
    }

    static String resolveExtraSearchTerms(String key) {
        return SettingsSearchOverlayController.buildCatalogSheetExtraTerms(key);
    }

    static int toVectorIcon(CoreFeatureCatalog.BadgeIcon icon) {
        if (icon == null) return UiVectorIcons.ICON_BUG;
        switch (icon) {
            case GHOST: return UiVectorIcons.ICON_GHOST;
            case VAULT: return UiVectorIcons.ICON_VAULT;
            case SPARKLES: return UiVectorIcons.ICON_SPARKLES;
            case MESSAGES: return UiVectorIcons.ICON_MESSAGES;
            case MEDIA: return UiVectorIcons.ICON_MEDIA;
            case TELEGRAM: return UiVectorIcons.ICON_TELEGRAM;
            case UI: return UiVectorIcons.ICON_UI;
            case PALETTE: return UiVectorIcons.ICON_PALETTE;
            case STORIES: return UiVectorIcons.ICON_STORIES;
            case CONNECTIONS: return UiVectorIcons.ICON_CONNECTIONS;
            case PREMIUM: return UiVectorIcons.ICON_PREMIUM;
            case GLASS: return UiVectorIcons.ICON_GLASS;
            case BACKUP: return UiVectorIcons.ICON_BACKUP;
            case BUG:
            default:
                return UiVectorIcons.ICON_BUG;
        }
    }
}
