package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.config.CoreFeatureCatalog;
import com.magiii.televipnext.core.config.FeatureSpec;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java Single Source of Truth defining the complete 4-tab TeleVip Next Settings screen tree:
 * entry cards, section cards, typed rows (switches with declarative dependencies/confirmations,
 * expandable switch groups, inline pickers, and sheet rows), footnotes, and conditional visibility.
 *
 * <p>Consumed directly by {@code SettingsActivity}, {@code SettingsRowBuilder},
 * {@code SettingsEntryCardBuilder}, and {@code SettingsSearchOverlayController} so layout order,
 * row kind, conditional visibility, Search indexing, and Deep Links can never drift out of sync.
 */
public final class SettingsScreenSchema {

    public enum Visibility {
        ALWAYS,
        HIDDEN_CHATS_VISIBLE,
        LIQUID_GLASS_SUPPORTED,
        BOTTOM_BAR_TABS_SUPPORTED
    }

    public static final class ConfirmSpec {
        public final String titleKey;
        public final String messageKey;
        public final String confirmBtnKey;
        public final boolean restartHostAfterConfirm;

        public ConfirmSpec(
                String titleKey,
                String messageKey,
                String confirmBtnKey,
                boolean restartHostAfterConfirm) {
            this.titleKey = titleKey;
            this.messageKey = messageKey;
            this.confirmBtnKey = confirmBtnKey;
            this.restartHostAfterConfirm = restartHostAfterConfirm;
        }
    }

    public static final class RowSpec {
        public enum Kind {
            SWITCH,
            EXPANDABLE_GROUP,
            INLINE_PICKER,
            SHEET
        }

        public final String key;
        public final Kind kind;
        public final Visibility visibility;
        public final String dependsOnKey;
        public final ConfirmSpec confirmBeforeEnable;
        public final List<String> pickerOptionKeys;
        public final boolean customPickerDialog;

        private RowSpec(
                String key,
                Kind kind,
                Visibility visibility,
                String dependsOnKey,
                ConfirmSpec confirmBeforeEnable,
                List<String> pickerOptionKeys,
                boolean customPickerDialog) {
            this.key = key;
            this.kind = kind;
            this.visibility = visibility != null ? visibility : Visibility.ALWAYS;
            this.dependsOnKey = dependsOnKey;
            this.confirmBeforeEnable = confirmBeforeEnable;
            this.pickerOptionKeys = pickerOptionKeys != null
                    ? Collections.unmodifiableList(pickerOptionKeys)
                    : Collections.emptyList();
            this.customPickerDialog = customPickerDialog;
        }

        public static RowSpec toggle(String key) {
            return new RowSpec(key, Kind.SWITCH, Visibility.ALWAYS, null, null, null, false);
        }

        public static RowSpec group(String key) {
            return new RowSpec(key, Kind.EXPANDABLE_GROUP, Visibility.ALWAYS, null, null, null, false);
        }

        public static RowSpec picker(String key, String... optionKeys) {
            return new RowSpec(key, Kind.INLINE_PICKER, Visibility.ALWAYS, null, null,
                    Arrays.asList(optionKeys), false);
        }

        public static RowSpec sheet(String sheetId) {
            return new RowSpec(sheetId, Kind.SHEET, Visibility.ALWAYS, null, null, null, false);
        }

        public RowSpec visibleWhen(Visibility v) {
            return new RowSpec(key, kind, v, dependsOnKey, confirmBeforeEnable, pickerOptionKeys, customPickerDialog);
        }

        public RowSpec dependsOn(String parentKey) {
            return new RowSpec(key, kind, visibility, parentKey, confirmBeforeEnable, pickerOptionKeys, customPickerDialog);
        }

        public RowSpec confirmBeforeEnable(
                String titleKey, String messageKey, String confirmBtnKey, boolean restartHostAfterConfirm) {
            return new RowSpec(key, kind, visibility, dependsOnKey,
                    new ConfirmSpec(titleKey, messageKey, confirmBtnKey, restartHostAfterConfirm),
                    pickerOptionKeys, customPickerDialog);
        }

        public RowSpec withCustomPickerDialog() {
            return new RowSpec(key, kind, visibility, dependsOnKey, confirmBeforeEnable, pickerOptionKeys, true);
        }
    }

    public abstract static class BlockSpec {
        public final Visibility visibility;

        BlockSpec(Visibility visibility) {
            this.visibility = visibility != null ? visibility : Visibility.ALWAYS;
        }
    }

    public static final class EntryCardBlock extends BlockSpec {
        public final String sheetId;
        public final String subtitleKey;
        /** 0 means use palette {@code accentBlue}; otherwise explicit ARGB badge color. */
        public final int badgeColorRgb;
        public final CoreFeatureCatalog.BadgeIcon icon;

        EntryCardBlock(
                String sheetId,
                String subtitleKey,
                int badgeColorRgb,
                CoreFeatureCatalog.BadgeIcon icon,
                Visibility visibility) {
            super(visibility);
            this.sheetId = sheetId;
            this.subtitleKey = subtitleKey;
            this.badgeColorRgb = badgeColorRgb;
            this.icon = icon;
        }
    }

    public static final class SectionBlock extends BlockSpec {
        public final String sectionKey;
        public final List<RowSpec> rows;
        public final List<String> footnoteKeys;

        SectionBlock(String sectionKey, List<RowSpec> rows, List<String> footnoteKeys) {
            super(Visibility.ALWAYS);
            this.sectionKey = sectionKey;
            this.rows = Collections.unmodifiableList(rows);
            this.footnoteKeys = footnoteKeys != null
                    ? Collections.unmodifiableList(footnoteKeys)
                    : Collections.emptyList();
        }
    }

    public static final class TabSpec {
        public final int tabIndex;
        public final List<BlockSpec> blocks;

        TabSpec(int tabIndex, List<BlockSpec> blocks) {
            this.tabIndex = tabIndex;
            this.blocks = Collections.unmodifiableList(blocks);
        }
    }

    private static final List<TabSpec> TABS;
    private static final List<EntryCardBlock> ALL_ENTRY_CARDS;
    private static final List<SectionBlock> ALL_SECTIONS;
    private static final List<RowSpec> ALL_ROWS;

    static {
        TabSpec privacyTab = new TabSpec(FeatureSpec.Tab.PRIVACY.index, Arrays.asList(
                section(Keys.GhostModeSettings,
                        Arrays.asList(
                                RowSpec.group(Keys.HideSeen),
                                RowSpec.group(Keys.HideTyping),
                                RowSpec.toggle(Keys.HideStoryView),
                                RowSpec.toggle(Keys.HideOnline),
                                RowSpec.sheet(Keys.GhostMode)
                        ),
                        Collections.singletonList(Keys.OfflineVisibilityInfo)),
                section(Keys.PrivacyProtectionSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.HiddenChats).visibleWhen(Visibility.HIDDEN_CHATS_VISIBLE),
                                RowSpec.picker(Keys.HidePhone,
                                        Keys.HidePhoneOff, Keys.HidePhoneHide, Keys.HidePhoneSpoiler, Keys.HidePhoneCustom)
                                        .withCustomPickerDialog(),
                                RowSpec.sheet(Keys.PrivacyShield),
                                RowSpec.sheet(Keys.CleanLinks),
                                RowSpec.sheet(Keys.SpecialContacts),
                                RowSpec.toggle(Keys.DisableAppLogging)
                        )),
                section(Keys.AdsClutterSettings,
                        Collections.singletonList(
                                RowSpec.group(Keys.BlockAds)
                        )),
                section(Keys.NotificationsMuteSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.NotificationGuard),
                                RowSpec.toggle(Keys.LockMuteToggle)
                        ))
        ));

        TabSpec chatsTab = new TabSpec(FeatureSpec.Tab.CHATS.index, Arrays.asList(
                section(Keys.MessagesSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.DeletedMessages),
                                RowSpec.toggle(Keys.EditHistory),
                                RowSpec.sheet(Keys.Translator),
                                RowSpec.toggle(Keys.RevealSpoilers),
                                RowSpec.group(Keys.MessageMetadata),
                                RowSpec.sheet(Keys.MessageTimeFormat)
                        )),
                section(Keys.MediaSettings,
                        Arrays.asList(
                                RowSpec.toggle(Keys.UnlockContentSaving),
                                RowSpec.group(Keys.SecretMedia),
                                RowSpec.group(Keys.ExtraMediaSaving),
                                RowSpec.sheet(Keys.Playback),
                                RowSpec.sheet(Keys.MediaFileSize),
                                RowSpec.sheet(Keys.StoragePath)
                        )),
                section(Keys.SendingInteractionSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.ForwardAttribution),
                                RowSpec.sheet(Keys.AutoSplit),
                                RowSpec.sheet(Keys.ConfirmSending),
                                RowSpec.sheet(Keys.ChatComposer)
                        )),
                section(Keys.FiltersAutomationSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.MessageFilters),
                                RowSpec.toggle(Keys.FilterZalgoText),
                                RowSpec.sheet(Keys.AutoReply),
                                RowSpec.sheet(Keys.AutoForward)
                        ))
        ));

        TabSpec appearanceTab = new TabSpec(FeatureSpec.Tab.APPEARANCE.index, Arrays.asList(
                entryCard(Keys.DesignStudio, Keys.DesignStudioDesc, 0,
                        CoreFeatureCatalog.BadgeIcon.PALETTE, Visibility.ALWAYS),
                entryCard(Keys.LiquidGlass, Keys.LiquidGlass + "Desc", 0xFF0EA5E9,
                        CoreFeatureCatalog.BadgeIcon.GLASS, Visibility.LIQUID_GLASS_SUPPORTED),
                section(Keys.InterfaceLayoutSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.ChatList),
                                RowSpec.sheet(Keys.BottomBarTabs).visibleWhen(Visibility.BOTTOM_BAR_TABS_SUPPORTED),
                                RowSpec.group(Keys.HideStories),
                                RowSpec.toggle(Keys.HideNewChatButton),
                                RowSpec.toggle(Keys.HideStoryCameraFab),
                                RowSpec.toggle(Keys.HidePinnedMessages),
                                RowSpec.sheet(Keys.ChatScreen)
                        )),
                section(Keys.DisplayFormattingSettings,
                        Arrays.asList(
                                RowSpec.toggle(Keys.ShowUserID),
                                RowSpec.toggle(Keys.ProfileIdAtTop).dependsOn(Keys.ShowUserID),
                                RowSpec.toggle(Keys.ShowProfilePeerInfo),
                                RowSpec.sheet(Keys.PeerBadges),
                                RowSpec.toggle(Keys.DisableNumberRounding),
                                RowSpec.picker(Keys.Calendar,
                                        Keys.Gregorian, Keys.Hijri, Keys.Persian, Keys.Lunisolar),
                                RowSpec.sheet(Keys.CustomFont)
                        )),
                section(Keys.NavigationShortcutsSettings,
                        Arrays.asList(
                                RowSpec.group(Keys.DisableGestures),
                                RowSpec.toggle(Keys.AlwaysShowProxy),
                                RowSpec.toggle(Keys.AlwaysShowDownloads),
                                RowSpec.sheet(Keys.ContextMenus)
                        ))
        ));

        TabSpec toolsTab = new TabSpec(FeatureSpec.Tab.TOOLS.index, Arrays.asList(
                entryCard(Keys.AiSettings, Keys.AiSettingsDesc, 0xFF7C4DFF,
                        CoreFeatureCatalog.BadgeIcon.SPARKLES, Visibility.ALWAYS),
                entryCard(Keys.Vault, Keys.VaultSubtitle, 0xFF7C4DFF,
                        CoreFeatureCatalog.BadgeIcon.VAULT, Visibility.ALWAYS),
                entryCard(Keys.FullExport, Keys.FullExportSubtitle, 0xFF10B981,
                        CoreFeatureCatalog.BadgeIcon.MESSAGES, Visibility.ALWAYS),
                section(Keys.PremiumSettings,
                        Arrays.asList(
                                RowSpec.toggle(Keys.LocalPremium),
                                RowSpec.toggle(Keys.LocalPremiumServerGuard).dependsOn(Keys.LocalPremium),
                                RowSpec.toggle(Keys.UnlimitedPinnedChats),
                                RowSpec.toggle(Keys.CustomDefaultFolder),
                                RowSpec.toggle(Keys.UnlockAccountLimit),
                                RowSpec.toggle(Keys.BypassPlayStoreRestrictions)
                        )),
                section(Keys.ConnectionsSettings,
                        Arrays.asList(
                                RowSpec.picker(Keys.DownloadSpeed,
                                        Keys.SpeedOff, Keys.SpeedFast, Keys.SpeedUltra),
                                RowSpec.toggle(Keys.UploadSpeed),
                                RowSpec.sheet(Keys.ProxyScraper),
                                RowSpec.toggle(Keys.ProxyPauseOnVpn)
                        )),
                section(Keys.CallsSettings,
                        Arrays.asList(
                                RowSpec.toggle(Keys.ShowCallPeerInfo),
                                RowSpec.sheet(Keys.CallRecording)
                        )),
                section(Keys.SystemFixesSettings,
                        Arrays.asList(
                                RowSpec.toggle(Keys.HideUpdateApp),
                                RowSpec.toggle(Keys.FixStuckMentions),
                                RowSpec.toggle(Keys.FixTLError),
                                RowSpec.toggle(Keys.SuppressLanguagePopup),
                                RowSpec.toggle(Keys.PauseTeleVipHooks).confirmBeforeEnable(
                                        Keys.SafeModeConfirmTitle,
                                        Keys.SafeModeConfirmMessage,
                                        Keys.SafeModeConfirmEnable,
                                        true)
                        )),
                entryCard(Keys.BackupRestore, Keys.SettingsBackupSubtitle, 0xFF0EA5E9,
                        CoreFeatureCatalog.BadgeIcon.BACKUP, Visibility.ALWAYS)
        ));

        TABS = Collections.unmodifiableList(Arrays.asList(privacyTab, chatsTab, appearanceTab, toolsTab));

        List<EntryCardBlock> cards = new ArrayList<>();
        List<SectionBlock> sections = new ArrayList<>();
        List<RowSpec> rows = new ArrayList<>();
        for (TabSpec tab : TABS) {
            for (BlockSpec b : tab.blocks) {
                if (b instanceof EntryCardBlock) {
                    cards.add((EntryCardBlock) b);
                } else if (b instanceof SectionBlock) {
                    SectionBlock sb = (SectionBlock) b;
                    sections.add(sb);
                    rows.addAll(sb.rows);
                }
            }
        }
        ALL_ENTRY_CARDS = Collections.unmodifiableList(cards);
        ALL_SECTIONS = Collections.unmodifiableList(sections);
        ALL_ROWS = Collections.unmodifiableList(rows);
    }

    private static EntryCardBlock entryCard(
            String sheetId,
            String subtitleKey,
            int badgeColorRgb,
            CoreFeatureCatalog.BadgeIcon icon,
            Visibility visibility) {
        return new EntryCardBlock(sheetId, subtitleKey, badgeColorRgb, icon, visibility);
    }

    private static SectionBlock section(String sectionKey, List<RowSpec> rows) {
        return new SectionBlock(sectionKey, rows, Collections.emptyList());
    }

    private static SectionBlock section(String sectionKey, List<RowSpec> rows, List<String> footnotes) {
        return new SectionBlock(sectionKey, rows, footnotes);
    }

    private SettingsScreenSchema() {}

    public static List<TabSpec> allTabs() {
        return TABS;
    }

    public static List<EntryCardBlock> allEntryCards() {
        return ALL_ENTRY_CARDS;
    }

    public static List<SectionBlock> allSections() {
        return ALL_SECTIONS;
    }

    public static List<RowSpec> allRows() {
        return ALL_ROWS;
    }

    /** Single runtime evaluator for conditional visibility shared by UI rendering and Search. */
    public static boolean isVisible(Visibility visibility) {
        if (visibility == null || visibility == Visibility.ALWAYS) return true;
        switch (visibility) {
            case HIDDEN_CHATS_VISIBLE:
                return !HiddenChatsConfig.isStealthHiddenInSettings();
            case LIQUID_GLASS_SUPPORTED:
                return LiquidGlass.isSupported();
            case BOTTOM_BAR_TABS_SUPPORTED:
                return HideBottomBarTabs.isSupported();
            default:
                return true;
        }
    }

    /** Evaluates whether a sheet ID is currently visible in Settings (shared with Search indexing). */
    public static boolean isSheetVisible(String sheetId) {
        if (Keys.HiddenChats.equals(sheetId)) return isVisible(Visibility.HIDDEN_CHATS_VISIBLE);
        if (Keys.LiquidGlass.equals(sheetId)) return isVisible(Visibility.LIQUID_GLASS_SUPPORTED);
        if (Keys.BottomBarTabs.equals(sheetId)) return isVisible(Visibility.BOTTOM_BAR_TABS_SUPPORTED);
        return true;
    }
}
