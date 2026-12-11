package com.magiii.televipnext.core.config;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.chats.AutoForwardConfig;
import com.magiii.televipnext.features.chats.AutoReplyConfig;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.NotificationGuardConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.ghost.HidePhone;
import com.magiii.televipnext.features.messages.AutoSplitConfig;
import com.magiii.televipnext.features.messages.AutoSplitHooks;
import com.magiii.televipnext.features.messages.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.ConfirmSendingHooks;
import com.magiii.televipnext.features.messages.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.KeywordHighlightConfig;
import com.magiii.televipnext.features.messages.MessageMenuConfig;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.MessageTimeModifier;
import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.CleanLinksHooks;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldHooks;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.storage.StoragePathHooks;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.ui.AlwaysShowDownloads;
import com.magiii.televipnext.features.ui.ChatListUxConfig;
import com.magiii.televipnext.features.ui.LocalPeerAliasStore;
import com.magiii.televipnext.features.ui.AlwaysShowProxy;
import com.magiii.televipnext.features.ui.HideBottomBarTabs;
import com.magiii.televipnext.features.ui.HideNewChatButton;
import com.magiii.televipnext.features.ui.LiquidGlass;
import com.magiii.televipnext.features.ui.PeerBadges;
import com.magiii.televipnext.features.ui.PeerBadgesConfig;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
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
     * touching personal Vault or Hidden Chats data.
     */
    public static int applyQuickPreset(QuickSetupPresets.Preset preset) {
        if (preset == null || !ConfigPreferences.isInitialized()) return 0;
        Map<String, Object> values = QuickSetupPresets.buildPresetValues(preset);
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
        boolean written = ConfigPreferences.applyBatch(null, SettingsBackupCodec.getAllSettingsResetKeys());
        if (!written) return false;
        reloadAllInMemoryConfigs();
        return true;
    }

    /**
     * Writes UTF-8 JSON to the user's {@code Downloads/} folder via {@link MediaStore.Downloads},
     * falling back to app-private external downloads storage if MediaStore insertion fails.
     *
     * @return user-facing saved target label (e.g. {@code "Downloads/TeleVipNext_Settings_....json"}), or {@code null} on failure.
     */
    public static String writeJsonToDownloads(Context ctx, String fileName, String json) {
        return writeTextToDownloads(ctx, fileName, json, "application/json");
    }

    public static String writeTextToDownloads(Context ctx, String fileName, String content, String mimeType) {
        if (ctx == null || fileName == null || content == null) return null;
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        String resolvedMime = (mimeType != null && !mimeType.isEmpty()) ? mimeType : "application/octet-stream";

        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Downloads.MIME_TYPE, resolvedMime);
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            cv.put(MediaStore.Downloads.IS_PENDING, 1);
            ContentResolver cr = ctx.getContentResolver();
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri != null) {
                boolean wrote = false;
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os != null) {
                        os.write(bytes);
                        os.flush();
                        wrote = true;
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.Downloads.IS_PENDING, 0);
                        try { cr.update(uri, done, null, null); } catch (Throwable ignored) {}
                        return "Downloads/" + fileName;
                    }
                } finally {
                    if (!wrote) {
                        try { cr.delete(uri, null, null); } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            File baseDir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (baseDir == null) baseDir = ctx.getExternalFilesDir(null);
            if (baseDir == null) return null;
            if (!baseDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                baseDir.mkdirs();
            }
            File outFile = new File(baseDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(bytes);
                fos.flush();
            }
            return "Downloads/" + outFile.getName();
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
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
        safeRun(MessageMenuConfig::invalidateCache);
        safeRun(KeywordHighlightConfig::invalidateCache);
        safeRun(AutoReplyConfig::invalidateCache);
        safeRun(AutoForwardConfig::invalidateCache);
        safeRun(NotificationGuardConfig::invalidateCache);
        safeRun(ChatUxConfig::invalidateCache);
        safeRun(MessageTimeConfig::invalidateCache);
        safeRun(MessageTimeModifier::refreshAllVisibleDeletedCells);
        safeRun(MessageFilterConfig::reloadFromPrefs);
        safeRun(AiConfig::reloadFromPrefs);
        safeRun(AiActionRegistry::reloadFromPrefs);
        safeRun(TranslatorConfig::reloadFromPrefs);
        safeRun(Translator::reloadFromPrefs);
        safeRun(ConfigManager::load);
        safeRun(LiquidGlass::reloadFromPrefs);
        safeRun(HidePhone::refreshAll);
        safeRun(AlwaysShowProxy::refreshAll);
        safeRun(AlwaysShowDownloads::refreshAll);
        safeRun(HideNewChatButton::refreshAll);
        safeRun(() -> {
            if (HideBottomBarTabs.isSupported()) {
                HideBottomBarTabs.refreshAll();
            }
        });
        safeRun(MessageFilterHooks::refreshVisibleViews);
        safeRun(() -> {
            PeerBadgesConfig.invalidateCache();
            if (PeerBadgesConfig.isEnabled()) {
                PeerBadges.init();
            }
            PeerBadges.refreshLiveViews();
        });
        safeRun(() -> {
            if (ConfirmSendingConfig.isEnabled()) {
                ConfirmSendingHooks.init();
            }
        });
        safeRun(() -> {
            if (AutoSplitConfig.isEnabled()) {
                AutoSplitHooks.init();
            }
        });
        safeRun(() -> {
            if (CleanLinksConfig.isEnabled()) {
                CleanLinksHooks.init();
            }
        });
        safeRun(() -> {
            if (PrivacyShieldConfig.isEnabled()) {
                PrivacyShieldHooks.init();
            }
        });
        safeRun(() -> {
            if (StoragePathConfig.isEnabled()) {
                StoragePathHooks.init();
            }
        });
    }

    private static void safeRun(Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
