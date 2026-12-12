package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.chats.AutoForwardConfig;
import com.magiii.televipnext.features.chats.AutoReplyConfig;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.SpecialContactsStore;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.features.messages.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.CustomFontConfig;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.features.ui.LocalPeerAliasStore;
import com.magiii.televipnext.features.ui.PeerBadgesConfig;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.DownloadsFileWriter;
import com.magiii.televipnext.utils.Utils;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Runtime coordinator for exporting, saving, and atomically restoring portable TeleVip Next
 * app-wide Settings configurations via {@link SettingsBackupCodec} and {@link ConfigPreferences}.
 */
public final class SettingsBackupManager {

    public static final class RestoreResult {
        public final boolean success;
        public final int appliedSettingCount;

        public RestoreResult(boolean success, int appliedSettingCount) {
            this.success = success;
            this.appliedSettingCount = appliedSettingCount;
        }
    }

    private SettingsBackupManager() {}

    public static SettingsBackupCodec.ExportOutcome exportCurrentSettings(boolean includeApiKeys) {
        Map<String, Object> snapshot = ConfigPreferences.getAllSnapshot();
        return SettingsBackupCodec.exportToJson(snapshot, BuildConfig.VERSION_NAME, includeApiKeys);
    }

    /**
     * Atomically applies a validated {@link SettingsBackupCodec.ParseResult} to {@link ConfigPreferences},
     * preserves all account-scoped Vault state, and reloads every in-memory config cache.
     */
    public static RestoreResult applyParsedSettings(
            SettingsBackupCodec.ParseResult parsed,
            boolean resetFirst) {
        if (parsed == null || !parsed.validFormat || !ConfigPreferences.isInitialized()) {
            return new RestoreResult(false, 0);
        }
        Map<String, Object> current = ConfigPreferences.getAllSnapshot();
        SettingsBackupCodec.ApplyPlan plan = SettingsBackupCodec.buildApplyPlan(parsed, current, resetFirst);
        boolean written = ConfigPreferences.applyBatch(plan.valuesToWrite, plan.keysToRemove);
        if (!written) {
            return new RestoreResult(false, 0);
        }

        reloadAllInMemoryConfigs();
        return new RestoreResult(true, plan.appliedSettingCount);
    }

    /**
     * Applies one of the built-in one-tap {@link QuickSetupPresets.Preset} bundles cleanly without
     * touching personal Vault, Hidden Chats, or existing Duress PIN state.
     */
    public static int applyQuickPreset(QuickSetupPresets.Preset preset) {
        if (preset == null || !ConfigPreferences.isInitialized()) return 0;
        Map<String, Object> current = ConfigPreferences.getAllSnapshot();
        Map<String, Object> values = QuickSetupPresets.buildPresetValues(preset, current);
        if (values.isEmpty()) return 0;
        boolean written = ConfigPreferences.applyBatch(values, null);
        if (!written) return 0;
        reloadAllInMemoryConfigs();
        return values.size();
    }

    /**
     * Resets all TeleVip Next settings back to clean defaults (FR-058) while keeping personal
     * account data (Vault SQLite database, Bookmarks, Hidden Chats Vault, Pinned Chats) untouched.
     */
    public static boolean factoryResetAllSettings() {
        if (!ConfigPreferences.isInitialized()) return false;
        SettingsBackupCodec.ApplyPlan resetPlan =
                SettingsBackupCodec.buildFactoryResetPlan(ConfigPreferences.getAllSnapshot());
        boolean written = ConfigPreferences.applyBatch(resetPlan.valuesToWrite, resetPlan.keysToRemove);
        if (!written) return false;
        safeRun(() -> {
            Context ctx = Utils.getCurrentActivity();
            if (ctx == null) {
                ctx = ApplicationLoaderHook.peekApplicationContext();
            }
            if (ctx != null) {
                CustomFontConfig.clearAll(ctx);
            }
        });
        reloadAllInMemoryConfigs();
        return true;
    }

    /**
     * Writes UTF-8 JSON to the user's {@code Downloads/} folder via {@link DownloadsFileWriter}.
     *
     * @return user-facing saved target label (e.g. {@code "Downloads/TeleVipNext_Settings_....json"}), or {@code null} on failure.
     */
    public static String writeJsonToDownloads(Context ctx, String fileName, String json) {
        return writeTextToDownloads(ctx, fileName, json, "application/json");
    }

    public static String writeTextToDownloads(Context ctx, String fileName, String content, String mimeType) {
        if (ctx == null || fileName == null || content == null) return null;
        DownloadsFileWriter.WriteResult<Void> res = DownloadsFileWriter.writeBytes(
                ctx, fileName, mimeType, content.getBytes(StandardCharsets.UTF_8));
        return res != null ? res.displayPath : null;
    }

    private static void reloadAllInMemoryConfigs() {
        safeRun(DeletedMessagesConfig::invalidateCache);
        safeRun(DesignConfig::invalidateCache);
        safeRun(AutoSplitConfig::invalidateCache);
        safeRun(CleanLinksConfig::invalidateCache);
        safeRun(PrivacyShieldConfig::invalidateCache);
        safeRun(StoragePathConfig::invalidateCache);
        safeRun(PlaybackConfig::invalidateCache);
        safeRun(ChatListUxConfig::invalidateCache);
        safeRun(LocalPeerAliasStore::invalidateCache);
        safeRun(MessageBookmarksStore::invalidateCache);
        safeRun(MessageMenuConfig::invalidateCache);
        safeRun(MenuHubConfig::invalidateCache);
        safeRun(KeywordHighlightConfig::invalidateCache);
        safeRun(AutoReplyConfig::invalidateCache);
        safeRun(AutoForwardConfig::invalidateCache);
        safeRun(NotificationGuardConfig::invalidateCache);
        safeRun(ChatUxConfig::invalidateCache);
        safeRun(MessageTimeConfig::invalidateCache);
        safeRun(PeerBadgesConfig::invalidateCache);
        safeRun(MessageFilterConfig::reloadFromPrefs);
        safeRun(SpecialContactsStore::invalidateCache);
        safeRun(GhostConfig::invalidateCache);
        safeRun(ComposeTranslateHooks::invalidateCache);
        safeRun(AiConfig::reloadFromPrefs);
        safeRun(AiActionRegistry::reloadFromPrefs);
        safeRun(TranslatorConfig::reloadFromPrefs);
        safeRun(Translator::reloadFromPrefs);

        // Rebuilds ConfigItems & invokes FeatureHookBootstrapper.readFeature() (which honors Safe Mode)
        safeRun(ConfigManager::load);

        if (!ConfigManager.isTeleVipPaused()) {
            safeRun(LiquidGlass::reloadFromPrefs);
            safeRun(FeatureHookBootstrapper::refreshAllLiveUi);
        }
    }

    private static void safeRun(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
