package com.magiii.televipnext.core.config;

import android.content.Context;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.chats.ChatComposerConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.deleted.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.screenprivacy.ScreenPrivacyConfig;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.translator.ComposeTranslateHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListConfig;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.features.ui.remarks.ChatRemarksConfig;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.DownloadsFileWriter;
import com.magiii.televipnext.core.utils.Utils;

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
                ctx = HostApplicationContext.peekApplicationContext();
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
        safeRun(CleanLinksConfig::loadCustomClearUrlsIntoEngine);
        safeRun(PrivacyShieldConfig::invalidateCache);
        safeRun(CallRecordConfig::invalidateCache);
        safeRun(ScreenPrivacyConfig::invalidateCache);
        safeRun(StoragePathConfig::invalidateCache);
        safeRun(MediaFileSizeConfig::invalidateCache);
        safeRun(PlaybackConfig::invalidateCache);
        safeRun(ChatListConfig::invalidateCache);
        safeRun(MessageBookmarksStore::invalidateCache);
        safeRun(MenuHubConfig::invalidateCache);
        safeRun(AutoReplyConfig::invalidateCache);
        safeRun(AutoForwardConfig::invalidateCache);
        safeRun(NotificationGuardConfig::invalidateCache);
        safeRun(ChatComposerConfig::invalidateCache);
        safeRun(com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig::invalidateCache);
        safeRun(MessageTimeConfig::invalidateCache);
        safeRun(PeerBadgesConfig::invalidateCache);
        safeRun(ChatRemarksConfig::invalidateCache);
        safeRun(MessageFilterConfig::reloadFromPrefs);
        safeRun(SpecialContactsStore::invalidateCache);
        safeRun(GhostConfig::invalidateCache);
        safeRun(ComposeTranslateHooks::invalidateCache);
        safeRun(AiConfig::reloadFromPrefs);
        safeRun(AiActionRegistry::reloadFromPrefs);
        safeRun(TranslatorConfig::reloadFromPrefs);
        safeRun(Translator::reloadFromPrefs);

        // Rebuilds ConfigItems & invokes FeatureHookBootstrapper.readFeature()
        safeRun(ConfigManager::load);
        safeRun(FeatureHookBootstrapper::refreshAllLiveUi);
    }

    private static void safeRun(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
