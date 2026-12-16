package com.magiii.televipnext.settings;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.design.ui.DesignStudioSheet;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ai.ui.AiSettingsSheet;
import com.magiii.televipnext.features.chats.export.FullAccountHistoryExporter;
import com.magiii.televipnext.features.filters.ui.MessageFiltersSheet;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.settings.about.CreditsSheet;
import com.magiii.televipnext.settings.sheets.AutoForwardSheet;
import com.magiii.televipnext.settings.sheets.AutoReplySheet;
import com.magiii.televipnext.settings.sheets.AutoSplitSheet;
import com.magiii.televipnext.settings.sheets.BackupRestoreSheet;
import com.magiii.televipnext.settings.sheets.BottomBarTabsSheet;
import com.magiii.televipnext.settings.sheets.CallRecordingSheet;
import com.magiii.televipnext.settings.sheets.ChatComposerSheet;
import com.magiii.televipnext.settings.sheets.ChatListSheet;
import com.magiii.televipnext.settings.sheets.ChatScreenSheet;
import com.magiii.televipnext.settings.sheets.CleanLinksSheet;
import com.magiii.televipnext.settings.sheets.ConfirmSendingSheet;
import com.magiii.televipnext.settings.sheets.ContextMenusSheet;
import com.magiii.televipnext.settings.sheets.CustomFontSheet;
import com.magiii.televipnext.settings.sheets.DeletedMessagesSheet;
import com.magiii.televipnext.settings.sheets.ForwardAttributionSheet;
import com.magiii.televipnext.settings.sheets.GhostModeSheet;
import com.magiii.televipnext.settings.sheets.HiddenChatsSheet;
import com.magiii.televipnext.settings.sheets.LiquidGlassSheet;
import com.magiii.televipnext.settings.sheets.MediaFileSizeSheet;
import com.magiii.televipnext.settings.sheets.MessageTimeFormatSheet;
import com.magiii.televipnext.settings.sheets.NotificationGuardSheet;
import com.magiii.televipnext.settings.sheets.PeerBadgesSheet;
import com.magiii.televipnext.settings.sheets.PlaybackSheet;
import com.magiii.televipnext.settings.sheets.PrivacyShieldSheet;
import com.magiii.televipnext.settings.sheets.ProxyScraperSheet;
import com.magiii.televipnext.settings.sheets.SpecialContactsSheet;
import com.magiii.televipnext.settings.sheets.StoragePathSheet;
import com.magiii.televipnext.settings.sheets.TranslatorSheet;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lean Single-Source-of-Truth registry aggregating each sheet's own {@link UiSheetSpec}
 * ({@code XxxSheet.SPEC}) and the 17 Settings section header badges.
 *
 * <p>Every sheet declares its own canonical ID, tab placement, keywords, and {@code UiOptionSpec}
 * entries directly inside its own class so UI rendering, deep links, and Settings Search share
 * one definition without duplication or alias tables.
 */
public final class SettingsSheetRegistry {

    public enum BadgeIcon {
        GHOST,
        VAULT,
        SPARKLES,
        MESSAGES,
        MEDIA,
        TELEGRAM,
        UI,
        PALETTE,
        STORIES,
        CONNECTIONS,
        PREMIUM,
        BUG
    }

    public static final class SectionMeta {
        public final String key;
        public final int tabIndex;
        public final int badgeColorRgb;
        public final BadgeIcon badgeIcon;

        SectionMeta(String key, int tabIndex, int badgeColorRgb, BadgeIcon badgeIcon) {
            this.key = key;
            this.tabIndex = tabIndex;
            this.badgeColorRgb = badgeColorRgb;
            this.badgeIcon = badgeIcon;
        }
    }

    private static final List<UiSheetSpec> ALL_SHEETS;
    private static final Map<String, UiSheetSpec> SHEETS_BY_ID;
    private static final Map<String, UiSheetSpec> SHEETS_BY_LOWER_ID;
    private static final Map<String, SectionMeta> SECTIONS_BY_KEY;

    static {
        List<UiSheetSpec> sheets = Arrays.asList(
                // Tab 0: Privacy
                GhostModeSheet.SPEC,
                HiddenChatsSheet.SPEC,
                PrivacyShieldSheet.SPEC,
                CleanLinksSheet.SPEC,
                SpecialContactsSheet.SPEC,
                NotificationGuardSheet.SPEC,
                // Tab 1: Chats
                DeletedMessagesSheet.SPEC,
                TranslatorSheet.SPEC,
                MessageTimeFormatSheet.SPEC,
                PlaybackSheet.SPEC,
                MediaFileSizeSheet.SPEC,
                StoragePathSheet.SPEC,
                ForwardAttributionSheet.SPEC,
                AutoSplitSheet.SPEC,
                ConfirmSendingSheet.SPEC,
                ChatComposerSheet.SPEC,
                MessageFiltersSheet.SPEC,
                AutoReplySheet.SPEC,
                AutoForwardSheet.SPEC,
                // Tab 2: Appearance
                DesignStudioSheet.SPEC,
                LiquidGlassSheet.SPEC,
                ChatListSheet.SPEC,
                BottomBarTabsSheet.SPEC,
                ChatScreenSheet.SPEC,
                PeerBadgesSheet.SPEC,
                CustomFontSheet.SPEC,
                ContextMenusSheet.SPEC,
                // Tab 3: Tools & Credits
                AiSettingsSheet.SPEC,
                VaultSheet.SPEC,
                FullAccountHistoryExporter.SPEC,
                ProxyScraperSheet.SPEC,
                CallRecordingSheet.SPEC,
                BackupRestoreSheet.SPEC,
                CreditsSheet.SPEC
        );
        ALL_SHEETS = Collections.unmodifiableList(sheets);

        Map<String, UiSheetSpec> byId = new LinkedHashMap<>();
        Map<String, UiSheetSpec> byLower = new LinkedHashMap<>();
        for (UiSheetSpec spec : sheets) {
            byId.put(spec.id, spec);
            byLower.put(spec.id.toLowerCase(Locale.ROOT), spec);
        }
        SHEETS_BY_ID = Collections.unmodifiableMap(byId);
        SHEETS_BY_LOWER_ID = Collections.unmodifiableMap(byLower);

        Map<String, SectionMeta> secs = new LinkedHashMap<>();
        regSec(secs, Keys.GhostModeSettings, UiSheetSpec.TAB_PRIVACY, 0xFF8B6BFF, BadgeIcon.GHOST);
        regSec(secs, Keys.PrivacyProtectionSettings, UiSheetSpec.TAB_PRIVACY, 0xFF5856D6, BadgeIcon.VAULT);
        regSec(secs, Keys.AdsClutterSettings, UiSheetSpec.TAB_PRIVACY, 0xFFF43F5E, BadgeIcon.SPARKLES);
        regSec(secs, Keys.NotificationsMuteSettings, UiSheetSpec.TAB_PRIVACY, 0xFFF59E0B, BadgeIcon.UI);
        regSec(secs, Keys.MessagesSettings, UiSheetSpec.TAB_CHATS, 0xFF34C759, BadgeIcon.MESSAGES);
        regSec(secs, Keys.MediaSettings, UiSheetSpec.TAB_CHATS, 0xFFFF4D7E, BadgeIcon.MEDIA);
        regSec(secs, Keys.SendingInteractionSettings, UiSheetSpec.TAB_CHATS, 0xFF0EA5E9, BadgeIcon.TELEGRAM);
        regSec(secs, Keys.FiltersAutomationSettings, UiSheetSpec.TAB_CHATS, 0xFFA855F7, BadgeIcon.SPARKLES);
        regSec(secs, Keys.DesignStudio, UiSheetSpec.TAB_APPEARANCE, 0xFF2A85FF, BadgeIcon.PALETTE);
        regSec(secs, Keys.LiquidGlass, UiSheetSpec.TAB_APPEARANCE, 0xFF0EA5E9, BadgeIcon.UI);
        regSec(secs, Keys.InterfaceLayoutSettings, UiSheetSpec.TAB_APPEARANCE, 0xFFAF52DE, BadgeIcon.UI);
        regSec(secs, Keys.DisplayFormattingSettings, UiSheetSpec.TAB_APPEARANCE, 0xFF2AC49B, BadgeIcon.PALETTE);
        regSec(secs, Keys.NavigationShortcutsSettings, UiSheetSpec.TAB_APPEARANCE, 0xFF3B82F6, BadgeIcon.STORIES);
        regSec(secs, Keys.ConnectionsSettings, UiSheetSpec.TAB_TOOLS, 0xFF0EA5E9, BadgeIcon.CONNECTIONS);
        regSec(secs, Keys.CallsSettings, UiSheetSpec.TAB_TOOLS, 0xFF10B981, BadgeIcon.CONNECTIONS);
        regSec(secs, Keys.PremiumSettings, UiSheetSpec.TAB_TOOLS, 0xFF785CF6, BadgeIcon.PREMIUM);
        regSec(secs, Keys.SystemFixesSettings, UiSheetSpec.TAB_TOOLS, 0xFFFF8A34, BadgeIcon.BUG);
        SECTIONS_BY_KEY = Collections.unmodifiableMap(secs);
    }

    private static void regSec(
            Map<String, SectionMeta> map,
            String key,
            int tabIndex,
            int rgb,
            BadgeIcon icon) {
        map.put(key, new SectionMeta(key, tabIndex, rgb, icon));
    }

    private SettingsSheetRegistry() {}

    public static List<UiSheetSpec> allSheets() {
        return ALL_SHEETS;
    }

    public static UiSheetSpec getSheet(String id) {
        if (id == null || id.isEmpty()) return null;
        UiSheetSpec exact = SHEETS_BY_ID.get(id);
        return exact != null ? exact : SHEETS_BY_LOWER_ID.get(id.toLowerCase(Locale.ROOT));
    }

    public static boolean isSheetRowId(String id) {
        UiSheetSpec spec = getSheet(id);
        return spec != null && spec.kind == UiSheetSpec.Kind.SHEET_ROW;
    }

    public static Map<String, SectionMeta> allSections() {
        return SECTIONS_BY_KEY;
    }

    public static SectionMeta getSection(String headerKey) {
        return headerKey != null ? SECTIONS_BY_KEY.get(headerKey) : null;
    }
}
