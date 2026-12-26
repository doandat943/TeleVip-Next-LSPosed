package com.magiii.televipnext.settings;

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
import com.magiii.televipnext.settings.sheets.ChatRemarksSheet;
import com.magiii.televipnext.settings.sheets.ChatScreenSheet;
import com.magiii.televipnext.settings.sheets.CleanLinksSheet;
import com.magiii.televipnext.settings.sheets.ConfirmSendingSheet;
import com.magiii.televipnext.settings.sheets.CustomFontSheet;
import com.magiii.televipnext.settings.sheets.DeletedMessagesSheet;
import com.magiii.televipnext.settings.sheets.ForwardAttributionSheet;
import com.magiii.televipnext.settings.sheets.GhostModeSheet;
import com.magiii.televipnext.settings.sheets.HiddenChatsSheet;
import com.magiii.televipnext.settings.sheets.MediaFileSizeSheet;
import com.magiii.televipnext.settings.sheets.MessageTimeFormatSheet;
import com.magiii.televipnext.settings.sheets.NotificationGuardSheet;
import com.magiii.televipnext.settings.sheets.PeerBadgesSheet;
import com.magiii.televipnext.settings.sheets.PlaybackSheet;
import com.magiii.televipnext.settings.sheets.PrivacyShieldSheet;
import com.magiii.televipnext.settings.sheets.ProxyScraperSheet;
import com.magiii.televipnext.settings.sheets.ScreenPrivacySheet;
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
 * Pure-Java Single-Source-of-Truth registry aggregating all 33 sheets' own {@link UiSheetSpec}
 * declarations ({@code XxxSheet.SPEC}). Section metadata lives exclusively in
 * {@code CoreFeatureCatalog}; screen layout lives exclusively in {@link SettingsScreenSchema}.
 */
public final class SettingsSheetRegistry {

    private static final List<UiSheetSpec> ALL_SHEETS;
    private static final Map<String, UiSheetSpec> SHEETS_BY_ID;
    private static final Map<String, UiSheetSpec> SHEETS_BY_LOWER_ID;

    static {
        List<UiSheetSpec> sheets = Arrays.asList(
                // Tab 0: Privacy
                GhostModeSheet.SPEC,
                HiddenChatsSheet.SPEC,
                ScreenPrivacySheet.SPEC,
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
                ChatListSheet.SPEC,
                BottomBarTabsSheet.SPEC,
                ChatScreenSheet.SPEC,
                PeerBadgesSheet.SPEC,
                ChatRemarksSheet.SPEC,
                CustomFontSheet.SPEC,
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
}
