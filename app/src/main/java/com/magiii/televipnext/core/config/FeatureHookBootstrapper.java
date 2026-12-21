package com.magiii.televipnext.core.config;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.hooks.AiChatCatchupHooks;
import com.magiii.televipnext.features.ai.hooks.AiPhotoViewerHooks;
import com.magiii.televipnext.features.ai.hooks.NativeTelegramAiHooks;
import com.magiii.televipnext.features.ai.tools.AiMcpClient;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.GhostMode;
import com.magiii.televipnext.features.login.LoginCompatHooks;
import com.magiii.televipnext.features.menus.ChatMenuHubHooks;
import com.magiii.televipnext.features.menus.MainMenuHubHooks;
import com.magiii.televipnext.features.menus.MessageMenuHubHooks;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.features.messages.menu.ReadingCheckpointRenderer;
import com.magiii.televipnext.features.ui.chatlist.ChatListHooks;
import com.magiii.televipnext.features.ui.profile.CopyNameHook;
import com.magiii.televipnext.features.ui.profile.EditOnlineTextView;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.theming.TelegramThemeEngine;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.clients.Telegraph;
import com.magiii.televipnext.xposed.pipelines.ActiveDialogsTracker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bootstraps TeleVip Next feature hooks cleanly (honoring Safe Mode / {@code PauseTeleVipHooks})
 * and dispatches unified live-UI refreshes through {@link CoreFeatureCatalog} / {@link FeatureRegistry}.
 */
public final class FeatureHookBootstrapper {

    public static final class HookHealthSnapshot {
        public final boolean safeModePaused;
        public final int totalAttempted;
        public final int succeededCount;
        public final List<String> failedTags;

        public HookHealthSnapshot(boolean safeModePaused, int totalAttempted, int succeededCount, List<String> failedTags) {
            this.safeModePaused = safeModePaused;
            this.totalAttempted = totalAttempted;
            this.succeededCount = succeededCount;
            this.failedTags = failedTags != null
                    ? Collections.unmodifiableList(new ArrayList<>(failedTags))
                    : Collections.emptyList();
        }

        public String formatSummary() {
            if (safeModePaused) {
                return "Safe Mode ON (hooks paused)";
            }
            if (totalAttempted <= 0) {
                return "Not initialized";
            }
            if (failedTags.isEmpty()) {
                return succeededCount + "/" + totalAttempted + " OK";
            }
            return succeededCount + "/" + totalAttempted + " OK (" + failedTags.size() + " failed)";
        }
    }

    private static volatile boolean baseHooksInstalled = false;
    private static volatile boolean initialReadCompleted = false;
    private static volatile boolean aiListenerRegistered = false;
    private static volatile boolean aiHooksInstalled = false;
    private static final ConcurrentHashMap<String, Boolean> HOOK_OUTCOMES = new ConcurrentHashMap<>();

    private FeatureHookBootstrapper() {}

    public static HookHealthSnapshot getHookHealthSnapshot() {
        boolean paused = isTeleVipPaused();
        int total = HOOK_OUTCOMES.size();
        int ok = 0;
        List<String> failed = new ArrayList<>();
        for (Map.Entry<String, Boolean> entry : HOOK_OUTCOMES.entrySet()) {
            if (Boolean.TRUE.equals(entry.getValue())) {
                ok++;
            } else {
                failed.add(entry.getKey());
            }
        }
        Collections.sort(failed);
        return new HookHealthSnapshot(paused, total, ok, failed);
    }

    public static boolean isTeleVipPaused() {
        ConfigItem pauseItem = ConfigManager.pauseTeleVipHooks;
        if (pauseItem != null) {
            return pauseItem.isEnable();
        }
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.PauseTeleVipHooks);
    }

    private static void ensureHooked(String tag, Runnable action) {
        String key = tag != null && !tag.isEmpty() ? tag : "unknown";
        try {
            action.run();
            HOOK_OUTCOMES.put(key, Boolean.TRUE);
        } catch (Throwable t) {
            HOOK_OUTCOMES.put(key, Boolean.FALSE);
            DiagnosticLogBuffer.recordBreadcrumbDefault("HookFail", key + " -> " + t.getClass().getSimpleName());
            Logger.w("TeleVip Next: hook failed [" + key + "]");
            Logger.e(t);
        }
    }

    public static void readFeature() {
        if (isTeleVipPaused()) {
            Logger.w("TeleVip Next: Safe Mode (PauseTeleVipHooks) is ON — skipping all feature hooks");
            DiagnosticLogBuffer.recordBreadcrumbDefault("Hooks", "Safe Mode ON — skipped hooks");
            return;
        }
        if (!baseHooksInstalled) {
            baseHooksInstalled = true;
            ensureHooked("ActiveDialogsTracker", ActiveDialogsTracker::ensureInitialized);
            ensureHooked("GhostMode", GhostMode::init);
            if (!ClientManager.is(ClientManager.Client.Telegraph)
                    && !ClientManager.is(ClientManager.Client.Nekogram)
                    && !ClientManager.is(ClientManager.Client.Cherrygram)) {
                ensureHooked("CopyNameHook", CopyNameHook::init);
            }
            ensureHooked("LoginCompatHooks", LoginCompatHooks::init);
            ensureHooked("MainMenuHubHooks", MainMenuHubHooks::init);
            ensureHooked("ChatMenuHubHooks", ChatMenuHubHooks::init);
            ensureHooked("MessageMenuHubHooks", MessageMenuHubHooks::init);
            ensureHooked("ReadingCheckpointRenderer", ReadingCheckpointRenderer::init);
            ensureHooked("SettingsDeepLinkHooks", SettingsDeepLinkHooks::init);
            if (ClientManager.is(ClientManager.Client.Telegraph)) {
                ensureHooked("Telegraph.removeAd", Telegraph::removeAd);
            }
            ensureAiHooksRegistered();
        }
        syncToggleableFeatures();
        if (!initialReadCompleted) {
            initialReadCompleted = true;
            DiagnosticLogBuffer.recordBreadcrumbDefault("Hooks", getHookHealthSnapshot().formatSummary());
        }
    }

    private static void ensureAiHooksRegistered() {
        if (!aiListenerRegistered) {
            aiListenerRegistered = true;
            AiConfig.addListener(FeatureHookBootstrapper::syncAiHooks);
        }
        syncAiHooks();
    }

    private static void syncAiHooks() {
        if (aiHooksInstalled || isTeleVipPaused() || !AiConfig.isConfigured()) {
            return;
        }
        aiHooksInstalled = true;
        ensureHooked("AiMcpClient", AiMcpClient::init);
        ensureHooked("AiChatCatchupHooks", AiChatCatchupHooks::init);
        ensureHooked("NativeTelegramAiHooks", NativeTelegramAiHooks::init);
        ensureHooked("AiPhotoViewerHooks", AiPhotoViewerHooks::init);
    }

    public static void syncToggleableFeatures() {
        if (isTeleVipPaused()) {
            return;
        }
        boolean deferredLiquidGlass = false;
        for (ConfigItem item : ConfigManager.getItems()) {
            if (item == null) continue;
            if (item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                if (item.getChildren() != null) {
                    for (ConfigItem child : item.getChildren()) {
                        if (child != null && child.getType() == ConfigItem.SWITCH
                                && child.isEnable() && child.hasRunnable()) {
                            ensureHooked(child.getKey(), child::run);
                        }
                    }
                }
                continue;
            }
            if (!item.hasRunnable()) continue;
            if (item.getType() == ConfigItem.PICKER) {
                if (item == ConfigManager.liquidGlass) {
                    deferredLiquidGlass = true;
                    continue;
                }
                if (item.getIntValue() > 0) {
                    ensureHooked(item.getKey(), item::run);
                }
                continue;
            }
            if (item.isEnable()) {
                ensureHooked(item.getKey(), item::run);
            }
        }

        if (ChatListHooks.isAnyFeatureEnabled()) {
            ensureHooked("ChatListHooks", ChatListHooks::init);
        }
        if (ConfigManager.getItem(Keys.DeletedMessages) != null
                && !ConfigManager.isShowDeletedAnyEnabled()
                && VaultDatabase.hasExistingDatabase()) {
            ensureHooked("ShowDeletedMessages.menu", ShowDeletedMessages::initMenuHooks);
        }
        if (LocalHiddenMessagesStore.count() > 0) {
            ensureHooked("MessageFilterHooks.localHidden", MessageFilterHooks::init);
        }
        if (ConfigManager.hideOnline != null && ConfigManager.hideOnline.isEnable()) {
            ensureHooked("EditOnlineTextView", EditOnlineTextView::init);
        }
        ensureHooked("TelegramThemeEngine", TelegramThemeEngine::init);
        ensureHooked("ChatWallpaperEngine", ChatWallpaperEngine::init);
        ensureHooked("TelegramAtmosphereHook", TelegramAtmosphereHook::init);
        if ((deferredLiquidGlass || ConfigManager.liquidGlass != null) && LiquidGlass.isSupported()) {
            ensureHooked("LiquidGlass", LiquidGlass::init);
        }
    }

    public static void refreshLiveUiForKey(String key) {
        if (key == null) return;
        try {
            CoreFeatureCatalog.ensureRegistered();
            FeatureRegistry.getDefault().refreshLiveUi(key);
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    public static void refreshAllLiveUi() {
        try {
            CoreFeatureCatalog.ensureRegistered();
            FeatureRegistry.getDefault().refreshAllLiveUi();
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    static void refreshNativeLiveUiFeatures() {
        try {
            CoreFeatureCatalog.ensureRegistered();
            FeatureRegistry reg = FeatureRegistry.getDefault();
            for (ConfigItem item : ConfigManager.getItems()) {
                if (item == null || item.getKey() == null) continue;
                if (item.hasNativeEquivalent() || Keys.BottomBarTabs.equals(item.getKey())) {
                    reg.refreshLiveUi(item.getKey());
                }
                List<ConfigItem> children = item.getChildren();
                if (children != null) {
                    for (ConfigItem child : children) {
                        if (child != null && child.getKey() != null && child.hasNativeEquivalent()) {
                            reg.refreshLiveUi(child.getKey());
                        }
                    }
                }
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }
}
