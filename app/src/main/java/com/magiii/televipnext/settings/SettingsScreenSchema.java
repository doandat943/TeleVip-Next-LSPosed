package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.config.CoreFeatureCatalog;
import com.magiii.televipnext.core.config.FeatureSpec;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.ui.chatlist.CustomAppTitle;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;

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
        HIDDEN_CHATS_VISIBLE
    }

    public enum SupportCondition {
        ALWAYS,
        BOTTOM_BAR_TABS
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
            TEXT_INPUT,
            SHEET
        }

        public final String key;
        public final Kind kind;
        public final Visibility visibility;
        public final SupportCondition supportCondition;
        public final String unsupportedReasonKey;
        public final ConfirmSpec confirmBeforeEnable;
        public final List<String> pickerOptionKeys;
        public final boolean customPickerDialog;
        public final String inputHintKey;
        public final String defaultBadgeKey;
        public final int maxInputLength;

        private RowSpec(
                String key,
                Kind kind,
                Visibility visibility,
                SupportCondition supportCondition,
                String unsupportedReasonKey,
                ConfirmSpec confirmBeforeEnable,
                List<String> pickerOptionKeys,
                boolean customPickerDialog,
                String inputHintKey,
                String defaultBadgeKey,
                int maxInputLength) {
            this.key = key;
            this.kind = kind;
            this.visibility = visibility != null ? visibility : Visibility.ALWAYS;
            this.supportCondition = supportCondition != null ? supportCondition : SupportCondition.ALWAYS;
            this.unsupportedReasonKey = unsupportedReasonKey;
            this.confirmBeforeEnable = confirmBeforeEnable;
            this.pickerOptionKeys = pickerOptionKeys != null
                    ? Collections.unmodifiableList(pickerOptionKeys)
                    : Collections.emptyList();
            this.customPickerDialog = customPickerDialog;
            this.inputHintKey = inputHintKey;
            this.defaultBadgeKey = defaultBadgeKey;
            this.maxInputLength = Math.max(0, maxInputLength);
        }

        public static RowSpec toggle(String key) {
            return new RowSpec(key, Kind.SWITCH, Visibility.ALWAYS, SupportCondition.ALWAYS, null, null, null, false, null, null, 0);
        }

        public static RowSpec group(String key) {
            return new RowSpec(key, Kind.EXPANDABLE_GROUP, Visibility.ALWAYS, SupportCondition.ALWAYS, null, null, null, false, null, null, 0);
        }

        public static RowSpec picker(String key, String... optionKeys) {
            return new RowSpec(key, Kind.INLINE_PICKER, Visibility.ALWAYS, SupportCondition.ALWAYS, null, null,
                    Arrays.asList(optionKeys), false, null, null, 0);
        }

        public static RowSpec textInput(String key, String inputHintKey, String defaultBadgeKey, int maxInputLength) {
            return new RowSpec(key, Kind.TEXT_INPUT, Visibility.ALWAYS, SupportCondition.ALWAYS, null, null,
                    null, false, inputHintKey, defaultBadgeKey, maxInputLength);
        }

        public static RowSpec sheet(String sheetId) {
            return new RowSpec(sheetId, Kind.SHEET, Visibility.ALWAYS, SupportCondition.ALWAYS, null, null, null, false, null, null, 0);
        }

        public RowSpec visibleWhen(Visibility v) {
            return new RowSpec(key, kind, v, supportCondition, unsupportedReasonKey, confirmBeforeEnable, pickerOptionKeys,
                    customPickerDialog, inputHintKey, defaultBadgeKey, maxInputLength);
        }

        public RowSpec supportedWhen(SupportCondition condition, String reasonKey) {
            return new RowSpec(key, kind, visibility, condition, reasonKey, confirmBeforeEnable, pickerOptionKeys,
                    customPickerDialog, inputHintKey, defaultBadgeKey, maxInputLength);
        }

        public RowSpec confirmBeforeEnable(
                String titleKey, String messageKey, String confirmBtnKey, boolean restartHostAfterConfirm) {
            return new RowSpec(key, kind, visibility, supportCondition, unsupportedReasonKey,
                    new ConfirmSpec(titleKey, messageKey, confirmBtnKey, restartHostAfterConfirm),
                    pickerOptionKeys, customPickerDialog, inputHintKey, defaultBadgeKey, maxInputLength);
        }

        public RowSpec withCustomPickerDialog() {
            return new RowSpec(key, kind, visibility, supportCondition, unsupportedReasonKey, confirmBeforeEnable, pickerOptionKeys,
                    true, inputHintKey, defaultBadgeKey, maxInputLength);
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
                                RowSpec.group(Keys.HideOnline),
                                RowSpec.sheet(Keys.GhostMode)
                        ),
                        Collections.singletonList(Keys.OfflineVisibilityInfo)),
                section(Keys.PrivacyProtectionSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.HiddenChats).visibleWhen(Visibility.HIDDEN_CHATS_VISIBLE),
                                RowSpec.toggle(Keys.HideModuleEntry).confirmBeforeEnable(
                                        Keys.HideModuleEntryConfirmTitle,
                                        Keys.HideModuleEntryConfirmMessage,
                                        Keys.HideModuleEntryConfirmEnable,
                                        false),
                                RowSpec.picker(Keys.HidePhone,
                                        Keys.HidePhoneOff, Keys.HidePhoneHide, Keys.HidePhoneSpoiler, Keys.HidePhoneCustom)
                                        .withCustomPickerDialog(),
                                RowSpec.sheet(Keys.ScreenPrivacy),
                                RowSpec.sheet(Keys.PrivacyShield),
                                RowSpec.sheet(Keys.CleanLinks),
                                RowSpec.group(Keys.BlockAds)
                        )),
                section(Keys.NotificationsMuteSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.NotificationGuard),
                                RowSpec.toggle(Keys.LockMuteToggle),
                                RowSpec.sheet(Keys.SpecialContacts)
                        ))
        ));

        TabSpec chatsTab = new TabSpec(FeatureSpec.Tab.CHATS.index, Arrays.asList(
                section(Keys.MessagesSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.DeletedMessages),
                                RowSpec.toggle(Keys.EditHistory),
                                RowSpec.toggle(Keys.LocalMessageEdit),
                                RowSpec.sheet(Keys.Translator),
                                RowSpec.toggle(Keys.RevealSpoilers),
                                RowSpec.group(Keys.MessageMetadata)
                        )),
                section(Keys.MediaSettings,
                        Arrays.asList(
                                RowSpec.group(Keys.MediaSaving),
                                RowSpec.toggle(Keys.KeepDisappearingMedia),
                                RowSpec.sheet(Keys.Playback),
                                RowSpec.sheet(Keys.MediaFileSize),
                                RowSpec.toggle(Keys.MediaManagement),
                                RowSpec.sheet(Keys.StoragePath)
                        )),
                section(Keys.SendingInteractionSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.ChatComposer),
                                RowSpec.sheet(Keys.ForwardAttribution),
                                RowSpec.sheet(Keys.ConfirmSending),
                                RowSpec.sheet(Keys.AutoSplit)
                        )),
                section(Keys.FiltersAutomationSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.MessageFilters),
                                RowSpec.sheet(Keys.AutoReply),
                                RowSpec.sheet(Keys.AutoForward)
                        ))
        ));

        TabSpec appearanceTab = new TabSpec(FeatureSpec.Tab.APPEARANCE.index, Arrays.asList(
                entryCard(Keys.DesignStudio, Keys.DesignStudioDesc, 0,
                        CoreFeatureCatalog.BadgeIcon.PALETTE, Visibility.ALWAYS),
                section(Keys.InterfaceLayoutSettings,
                        Arrays.asList(
                                RowSpec.textInput(Keys.CustomAppTitle, Keys.CustomAppTitleHint,
                                        Keys.BottomTabsDefault, CustomAppTitle.MAX_LENGTH),
                                RowSpec.sheet(Keys.ChatScreen),
                                RowSpec.sheet(Keys.ChatList),
                                RowSpec.sheet(Keys.BottomBarTabs)
                                        .supportedWhen(SupportCondition.BOTTOM_BAR_TABS, Keys.BottomBarTabsUnsupported),
                                RowSpec.group(Keys.HideFloatingButtons),
                                RowSpec.group(Keys.HideStories)
                        )),
                section(Keys.DisplayFormattingSettings,
                        Arrays.asList(
                                RowSpec.group(Keys.ProfileInfo),
                                RowSpec.sheet(Keys.PeerBadges),
                                RowSpec.sheet(Keys.ChatRemarks),
                                RowSpec.toggle(Keys.DisableNumberRounding),
                                RowSpec.toggle(Keys.FilterZalgoText),
                                RowSpec.sheet(Keys.MessageTimeFormat),
                                RowSpec.sheet(Keys.CustomFont)
                        )),
                section(Keys.NavigationShortcutsSettings,
                        Arrays.asList(
                                RowSpec.group(Keys.DisableGestures),
                                RowSpec.group(Keys.TopBarShortcuts)
                        ))
        ));

        TabSpec toolsTab = new TabSpec(FeatureSpec.Tab.TOOLS.index, Arrays.asList(
                entryCard(Keys.AiSettings, Keys.AiSettingsDesc, 0xFF7C4DFF,
                        CoreFeatureCatalog.BadgeIcon.SPARKLES, Visibility.ALWAYS),
                section(Keys.PremiumSettings,
                        Arrays.asList(
                                RowSpec.picker(Keys.LocalPremium,
                                        Keys.LocalPremiumOff, Keys.LocalPremiumSafe, Keys.LocalPremiumFull)
                        )),
                section(Keys.LimitsSettings,
                        Arrays.asList(
                                RowSpec.toggle(Keys.UnlimitedPinnedChats),
                                RowSpec.toggle(Keys.CustomDefaultFolder),
                                RowSpec.toggle(Keys.UnlimitedFolders),
                                RowSpec.toggle(Keys.UnlimitedFavedStickers),
                                RowSpec.toggle(Keys.BypassClientRestrictions)
                        )),
                section(Keys.ConnectionsSettings,
                        Arrays.asList(
                                RowSpec.picker(Keys.DownloadSpeed,
                                        Keys.SpeedOff, Keys.SpeedFast, Keys.SpeedUltra),
                                RowSpec.picker(Keys.UploadSpeed,
                                        Keys.SpeedOff, Keys.SpeedFast, Keys.SpeedUltra),
                                RowSpec.group(Keys.DownloadControls),
                                RowSpec.sheet(Keys.ProxyScraper),
                                RowSpec.toggle(Keys.ProxyPauseOnVpn)
                        )),
                section(Keys.CallsSettings,
                        Arrays.asList(
                                RowSpec.toggle(Keys.ShowCallPeerInfo),
                                RowSpec.sheet(Keys.CallRecording)
                        )),
                section(Keys.DataBackupSettings,
                        Arrays.asList(
                                RowSpec.sheet(Keys.Vault),
                                RowSpec.sheet(Keys.FullExport),
                                RowSpec.sheet(Keys.BackupRestore)
                        )),
                section(Keys.SystemFixesSettings,
                        Arrays.asList(
                                RowSpec.group(Keys.HidePrompts),
                                RowSpec.toggle(Keys.FixTLError)
                        ))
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
        if (visibility == Visibility.HIDDEN_CHATS_VISIBLE) {
            return !HiddenChatsConfig.isStealthHiddenInSettings();
        }
        return true;
    }

    /** Single runtime evaluator for conditional support (shown grayed-out instead of hidden). */
    public static boolean isSupported(SupportCondition condition) {
        if (condition == null || condition == SupportCondition.ALWAYS) return true;
        if (condition == SupportCondition.BOTTOM_BAR_TABS) {
            return HideBottomBarTabs.isSupported();
        }
        return true;
    }

    /** Evaluates whether a sheet ID is currently visible in Settings (shared with Search indexing). */
    public static boolean isSheetVisible(String sheetId) {
        if (Keys.HiddenChats.equals(sheetId)) return isVisible(Visibility.HIDDEN_CHATS_VISIBLE);
        return true;
    }
}
