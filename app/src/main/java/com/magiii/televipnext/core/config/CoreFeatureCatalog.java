package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.privacy.hidephone.HidePhone;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.declutter.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxHooks;
import com.magiii.televipnext.features.ui.font.CustomFont;
import com.magiii.televipnext.features.ui.chatlist.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.declutter.HideNewChatButton;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadges;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.theming.TelegramThemeEngine;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.utils.Utils;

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
        tabs.put(Keys.AdsRestrictionsSettings, FeatureSpec.Tab.PRIVACY);
        tabs.put(Keys.NotificationsMuteSettings, FeatureSpec.Tab.PRIVACY);
        tabs.put(Keys.MessagesSettings, FeatureSpec.Tab.CHATS);
        tabs.put(Keys.MediaSettings, FeatureSpec.Tab.CHATS);
        tabs.put(Keys.SendingInteractionSettings, FeatureSpec.Tab.CHATS);
        tabs.put(Keys.FiltersAutomationSettings, FeatureSpec.Tab.CHATS);
        tabs.put(Keys.DesignStudioTitle, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.LiquidGlassSettings, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.InterfaceLayoutSettings, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.DisplayFormattingSettings, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.NavigationShortcutsSettings, FeatureSpec.Tab.APPEARANCE);
        tabs.put(Keys.ConnectionsSettings, FeatureSpec.Tab.TOOLS);
        tabs.put(Keys.CallsSettings, FeatureSpec.Tab.TOOLS);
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

            reg.register(FeatureSpec.liveRefresh(
                    Keys.HidePhone, FeatureSpec.Tab.PRIVACY, Keys.PrivacyProtectionSettings,
                    HidePhone::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.MessageFilters, FeatureSpec.Tab.CHATS, Keys.FiltersAutomationSettings,
                    MessageFilterHooks::refreshVisibleViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.CustomMessageTimeFormat, FeatureSpec.Tab.CHATS, Keys.MessagesSettings,
                    MessageTimeModifier::refreshAllVisibleDeletedCells));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.DesignStudioTitle, FeatureSpec.Tab.APPEARANCE, Keys.DesignStudioTitle,
                    () -> {
                        TelegramAtmosphereHook.refreshAll();
                        TelegramThemeEngine.refreshLive();
                    }));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.LiquidGlass, FeatureSpec.Tab.APPEARANCE, Keys.LiquidGlassSettings,
                    () -> {
                        if (LiquidGlass.isSupported()) LiquidGlass.reloadFromPrefs();
                    }));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.CustomAppFont, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                    () -> {
                        Context ctx = Utils.getCurrentActivity();
                        if (ctx != null) CustomFont.reloadLiveAndSweep(ctx);
                    }));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.PeerBadges, FeatureSpec.Tab.APPEARANCE, Keys.DisplayFormattingSettings,
                    PeerBadges::refreshLiveViews));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.HideBottomBarTabs, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    () -> {
                        if (HideBottomBarTabs.isSupported()) HideBottomBarTabs.refreshAll();
                    }));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.HideNewChatButton, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    HideNewChatButton::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.AlwaysShowProxy, FeatureSpec.Tab.APPEARANCE, Keys.NavigationShortcutsSettings,
                    AlwaysShowProxy::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.AlwaysShowDownloads, FeatureSpec.Tab.APPEARANCE, Keys.NavigationShortcutsSettings,
                    AlwaysShowDownloads::refreshAll));

            reg.register(FeatureSpec.liveRefresh(
                    Keys.ChatListUx, FeatureSpec.Tab.APPEARANCE, Keys.InterfaceLayoutSettings,
                    ChatListUxHooks::refreshLiveDialogsHeaderTitle));

            registered = true;
        }
    }
}
