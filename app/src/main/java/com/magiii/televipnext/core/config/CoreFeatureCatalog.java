package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.messages.ZalgoFilterHooks;
import com.magiii.televipnext.features.messages.edits.LocalMessageEditHooks;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.privacy.hidephone.HidePhone;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyHooks;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.declutter.HideNewChatButton;
import com.magiii.televipnext.features.ui.font.CustomFont;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadges;
import com.magiii.televipnext.features.ui.remarks.ChatRemarksHooks;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.theming.TelegramThemeEngine;
import com.magiii.televipnext.settings.SettingsHook;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single Source of Truth catalog in {@code core/config} for all 17 Settings sections (tab
 * placement and badge visual metadata) and live-refreshable {@link FeatureSpec} hooks.
 */
public final class CoreFeatureCatalog {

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
        BUG,
        GLASS,
        BACKUP
    }

    public static final class SectionSpec {
        public final String key;
        public final FeatureSpec.Tab tab;
        public final int badgeColorRgb;
        public final BadgeIcon badgeIcon;

        SectionSpec(String key, FeatureSpec.Tab tab, int badgeColorRgb, BadgeIcon badgeIcon) {
            this.key = key;
            this.tab = tab;
            this.badgeColorRgb = badgeColorRgb;
            this.badgeIcon = badgeIcon;
        }
    }

    private static final Map<String, SectionSpec> SECTIONS_BY_KEY;
    private static volatile boolean registered = false;

    static {
        Map<String, SectionSpec> secs = new LinkedHashMap<>();
        regSec(secs, Keys.GhostModeSettings, FeatureSpec.Tab.PRIVACY, 0xFF8B6BFF, BadgeIcon.GHOST);
        regSec(secs, Keys.PrivacyProtectionSettings, FeatureSpec.Tab.PRIVACY, 0xFF5856D6, BadgeIcon.VAULT);
        regSec(secs, Keys.NotificationsMuteSettings, FeatureSpec.Tab.PRIVACY, 0xFFF59E0B, BadgeIcon.UI);
        regSec(secs, Keys.MessagesSettings, FeatureSpec.Tab.CHATS, 0xFF34C759, BadgeIcon.MESSAGES);
        regSec(secs, Keys.MediaSettings, FeatureSpec.Tab.CHATS, 0xFFFF4D7E, BadgeIcon.MEDIA);
        regSec(secs, Keys.SendingInteractionSettings, FeatureSpec.Tab.CHATS, 0xFF0EA5E9, BadgeIcon.TELEGRAM);
        regSec(secs, Keys.FiltersAutomationSettings, FeatureSpec.Tab.CHATS, 0xFFA855F7, BadgeIcon.SPARKLES);
        regSec(secs, Keys.DesignStudio, FeatureSpec.Tab.APPEARANCE, 0xFF2A85FF, BadgeIcon.PALETTE);
        regSec(secs, Keys.InterfaceLayoutSettings, FeatureSpec.Tab.APPEARANCE, 0xFFAF52DE, BadgeIcon.UI);
        regSec(secs, Keys.DisplayFormattingSettings, FeatureSpec.Tab.APPEARANCE, 0xFF2AC49B, BadgeIcon.PALETTE);
        regSec(secs, Keys.NavigationShortcutsSettings, FeatureSpec.Tab.APPEARANCE, 0xFF3B82F6, BadgeIcon.STORIES);
        regSec(secs, Keys.PremiumSettings, FeatureSpec.Tab.TOOLS, 0xFF785CF6, BadgeIcon.PREMIUM);
        regSec(secs, Keys.LimitsSettings, FeatureSpec.Tab.TOOLS, 0xFF14B8A6, BadgeIcon.UI);
        regSec(secs, Keys.ConnectionsSettings, FeatureSpec.Tab.TOOLS, 0xFF0EA5E9, BadgeIcon.CONNECTIONS);
        regSec(secs, Keys.CallsSettings, FeatureSpec.Tab.TOOLS, 0xFF10B981, BadgeIcon.CONNECTIONS);
        regSec(secs, Keys.DataBackupSettings, FeatureSpec.Tab.TOOLS, 0xFF0EA5E9, BadgeIcon.BACKUP);
        regSec(secs, Keys.SystemFixesSettings, FeatureSpec.Tab.TOOLS, 0xFFFF8A34, BadgeIcon.BUG);
        SECTIONS_BY_KEY = Collections.unmodifiableMap(secs);
    }

    private static void regSec(
            Map<String, SectionSpec> map,
            String key,
            FeatureSpec.Tab tab,
            int rgb,
            BadgeIcon icon) {
        map.put(key, new SectionSpec(key, tab, rgb, icon));
    }

    private CoreFeatureCatalog() {}

    public static Map<String, SectionSpec> allSections() {
        return SECTIONS_BY_KEY;
    }

    public static SectionSpec getSection(String sectionHeaderKey) {
        return sectionHeaderKey != null ? SECTIONS_BY_KEY.get(sectionHeaderKey) : null;
    }

    /** Resolves which Settings tab hosts {@code sectionHeaderKey} from the single catalog map. */
    public static int resolveTabIndexForSection(String sectionHeaderKey) {
        SectionSpec sec = getSection(sectionHeaderKey);
        return sec != null ? sec.tab.index : FeatureSpec.Tab.TOOLS.index;
    }

    /** Idempotently registers live-refreshable features in {@link FeatureRegistry#getDefault()}. */
    public static void ensureRegistered() {
        if (registered) return;
        synchronized (CoreFeatureCatalog.class) {
            if (registered) return;
            FeatureRegistry reg = FeatureRegistry.getDefault();

            reg.register(FeatureSpec.liveRefresh(
                    Keys.HideModuleEntry, FeatureSpec.Tab.PRIVACY, Keys.PrivacyProtectionSettings,
                    SettingsHook::refreshActiveMenus));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.HidePhone, FeatureSpec.Tab.PRIVACY, Keys.PrivacyProtectionSettings,
                    HidePhone::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.ScreenPrivacy, FeatureSpec.Tab.PRIVACY, Keys.PrivacyProtectionSettings,
                    ScreenPrivacyHooks::refreshLiveViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.LocalMessageEdit, FeatureSpec.Tab.CHATS, Keys.MessagesSettings,
                    LocalMessageEditHooks::refreshLiveViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.MessageFilters, FeatureSpec.Tab.CHATS, Keys.FiltersAutomationSettings,
                    MessageFilterHooks::refreshVisibleViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.MessageTimeFormat, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                    MessageTimeModifier::refreshAllVisibleCells));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.DesignStudio, FeatureSpec.Tab.APPEARANCE, Keys.DesignStudio,
                    () -> {
                        TelegramAtmosphereHook.refreshAll();
                        TelegramThemeEngine.refreshLive();
                        if (LiquidGlass.isSupported()) LiquidGlass.reloadFromPrefs();
                    }));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.CustomFont, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                    () -> {
                        Context ctx = Utils.getCurrentActivity();
                        if (ctx != null) CustomFont.reloadLiveAndSweep(ctx);
                    }));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.PeerBadges, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                    PeerBadges::refreshLiveViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.ChatRemarks, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                    ChatRemarksHooks::refreshLiveViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.FilterZalgoText, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                    ZalgoFilterHooks::refreshLiveViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.BottomBarTabs, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    () -> {
                        if (HideBottomBarTabs.isSupported()) HideBottomBarTabs.refreshAll();
                    }));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.HideNewChatButton, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    HideNewChatButton::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.HideStoryCameraFab, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    HideNewChatButton::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.AlwaysShowProxy, FeatureSpec.Tab.APPEARANCE, Keys.NavigationShortcutsSettings,
                    AlwaysShowProxy::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.AlwaysShowDownloads, FeatureSpec.Tab.APPEARANCE, Keys.NavigationShortcutsSettings,
                    AlwaysShowDownloads::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.CustomAppTitle, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    ChatListHooks::refreshLiveDialogsHeaderTitle));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.ChatList, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    ChatListHooks::refreshFolderTabsOnActiveDialogs));

            registered = true;
        }
    }
}
