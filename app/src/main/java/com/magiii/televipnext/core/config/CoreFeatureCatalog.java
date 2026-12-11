package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.HidePhone;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.features.ui.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.CustomFont;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.HideNewChatButton;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.features.ui.PeerBadges;
import com.magiii.televipnext.features.ui.TelegramAtmosphereHook;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.utils.Utils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single Source of Truth catalog registering TeleVip Next's settings sections, tabs, and live UI
 * refreshers into {@link FeatureRegistry}.
 */
public final class CoreFeatureCatalog {

    private static final Map<String, FeatureSpec.Tab> SECTION_TABS;
    private static volatile boolean registered = false;

    static {
        Map<String, FeatureSpec.Tab> tabs = new LinkedHashMap<>();
        tabs.put(Keys.GhostModeSettings, FeatureSpec.Tab.PRIVACY);
        tabs.put(Keys.PrivacyProtectionSettings, FeatureSpec.Tab.PRIVACY);
        tabs.put(Keys.MessagesSettings, FeatureSpec.Tab.CHATS);
        tabs.put(Keys.SendingInteractionSettings, FeatureSpec.Tab.CHATS);
        tabs.put(Keys.MediaSettings, FeatureSpec.Tab.CHATS);
        tabs.put(Keys.DesignStudioTitle, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.LiquidGlassSettings, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.DisplayFormattingSettings, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.InterfaceLayoutSettings, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.ConnectionsSettings, FeatureSpec.Tab.TOOLS);
        tabs.put(Keys.PremiumSettings, FeatureSpec.Tab.TOOLS);
        tabs.put(Keys.SystemFixesSettings, FeatureSpec.Tab.TOOLS);
        SECTION_TABS = Collections.unmodifiableMap(tabs);
    }

    private CoreFeatureCatalog() {}

    /** Resolves which Settings tab hosts {@code sectionHeaderKey} from the single catalog map. */
    public static int resolveTabIndexForSection(String sectionHeaderKey) {
        FeatureSpec.Tab tab = sectionHeaderKey != null ? SECTION_TABS.get(sectionHeaderKey) : null;
        return tab != null ? tab.index : FeatureSpec.Tab.TOOLS.index;
    }

    /** Idempotently registers live-refreshable features in {@link FeatureRegistry#getDefault()}. */
    public static void ensureRegistered() {
        if (registered) return;
        synchronized (CoreFeatureCatalog.class) {
            if (registered) return;
            FeatureRegistry reg = FeatureRegistry.getDefault();

            reg.register(FeatureSpec.builder(
                            Keys.HidePhone, FeatureSpec.Tab.PRIVACY, Keys.PrivacyProtectionSettings,
                            FeatureSpec.ControlKind.INLINE_PICKER)
                    .backup(Keys.HidePhone + "Int", FeatureSpec.BackupType.INT, SettingsBackupCodec.CAT_PRIVACY)
                    .liveUiRefresher(HidePhone::refreshAll)
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.MessageFilters, FeatureSpec.Tab.CHATS, Keys.MessagesSettings,
                            FeatureSpec.ControlKind.SHEET)
                    .backup(Keys.MessageFiltersData, FeatureSpec.BackupType.STRUCTURED_JSON, SettingsBackupCodec.CAT_FILTERS)
                    .liveUiRefresher(MessageFilterHooks::refreshVisibleViews)
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.CustomMessageTimeFormat, FeatureSpec.Tab.CHATS, Keys.MessagesSettings,
                            FeatureSpec.ControlKind.SHEET)
                    .backup(Keys.MessageTimeFormatData, FeatureSpec.BackupType.STRING, SettingsBackupCodec.CAT_MESSAGES)
                    .liveUiRefresher(MessageTimeModifier::refreshAllVisibleDeletedCells)
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.DesignStudioTitle, FeatureSpec.Tab.APPEARANCE, Keys.DesignStudioTitle,
                            FeatureSpec.ControlKind.SHEET)
                    .backup(Keys.DesignEngineData, FeatureSpec.BackupType.STRING, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(TelegramAtmosphereHook::refreshAll)
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.LiquidGlass, FeatureSpec.Tab.APPEARANCE, Keys.LiquidGlassSettings,
                            FeatureSpec.ControlKind.SHEET)
                    .backup(Keys.LiquidGlass + "Int", FeatureSpec.BackupType.INT, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(() -> {
                        if (LiquidGlass.isSupported()) LiquidGlass.refreshAll();
                    })
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.CustomAppFont, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                            FeatureSpec.ControlKind.SHEET)
                    .backup(FeatureSpec.BackupType.BOOLEAN, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(() -> {
                        Context ctx = Utils.getCurrentActivity();
                        if (ctx != null) CustomFont.reloadLiveAndSweep(ctx);
                    })
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.PeerBadges, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                            FeatureSpec.ControlKind.SHEET)
                    .backup(FeatureSpec.BackupType.BOOLEAN, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(PeerBadges::refreshLiveViews)
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.HideBottomBarTabs, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                            FeatureSpec.ControlKind.SHEET)
                    .backup(Keys.BottomTabSlot2Mode, FeatureSpec.BackupType.INT, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(() -> {
                        if (HideBottomBarTabs.isSupported()) HideBottomBarTabs.refreshAll();
                    })
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.HideNewChatButton, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                            FeatureSpec.ControlKind.SWITCH)
                    .backup(FeatureSpec.BackupType.BOOLEAN, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(HideNewChatButton::refreshAll)
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.AlwaysShowProxy, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                            FeatureSpec.ControlKind.INLINE_PICKER)
                    .backup(Keys.AlwaysShowProxy + "Int", FeatureSpec.BackupType.INT, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(AlwaysShowProxy::refreshAll)
                    .build());

            reg.register(FeatureSpec.builder(
                            Keys.AlwaysShowDownloads, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                            FeatureSpec.ControlKind.SWITCH)
                    .backup(FeatureSpec.BackupType.BOOLEAN, SettingsBackupCodec.CAT_APPEARANCE)
                    .liveUiRefresher(AlwaysShowDownloads::refreshAll)
                    .build());

            registered = true;
        }
    }
}
