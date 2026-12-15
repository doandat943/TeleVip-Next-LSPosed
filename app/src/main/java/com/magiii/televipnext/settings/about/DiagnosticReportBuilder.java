package com.magiii.televipnext.settings.about;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.util.DisplayMetrics;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.config.FeatureHookBootstrapper;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.DownloadsFileWriter;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiModelRef;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.chats.ChatUxConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.chats.automation.NotificationGuardConfig;
import com.magiii.televipnext.features.connections.DownloadSpeed;
import com.magiii.televipnext.features.connections.callrecord.CallRecordConfig;
import com.magiii.televipnext.features.connections.proxy.ProxyScraperConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.media.PlaybackConfig;
import com.magiii.televipnext.features.menus.MenuHubConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.messages.confirm.ConfirmSendingConfig;
import com.magiii.televipnext.features.messages.forward.CopyAttributionConfig;
import com.magiii.televipnext.features.messages.menu.MessageMenuConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.hidephone.HidePhone;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.storage.StoragePathConfig;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatAppearanceConfig;
import com.magiii.televipnext.features.ui.chatlist.BottomBarTabsConfig;
import com.magiii.televipnext.features.ui.chatlist.ChatListUxConfig;
import com.magiii.televipnext.features.ui.font.CustomFontConfig;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperConfig;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.features.vault.VaultPaths;
import com.magiii.televipnext.settings.sheets.SpecialContactsSheet;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.auto.AutoMappingResolver;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.updater.BuildIdentity;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds privacy-safe environment diagnostics, mapping/UI/storage health summaries, and recent
 * error/crash reports for direct bug reporting. Never includes API keys, chat names/IDs,
 * message contents, phone numbers, or custom filter keywords.
 */
public final class DiagnosticReportBuilder {

    public static final String DEFAULT_SUPPORT_BOT = "@televipnext_bot";
    private static final String REPORTS_DIR_NAME = "reports";
    private static final int MAX_CACHED_REPORTS = 5;
    private static final Pattern PROXY_SCRAPER_LINE_PATTERN =
            Pattern.compile("(?im)^([^\\n]*ProxyScraper[^\\n]*)$");
    private static final Pattern AT_HANDLE_PATTERN =
            Pattern.compile("@[A-Za-z0-9_]{4,}");
    private static final Pattern PROXY_ENDPOINT_PATTERN =
            Pattern.compile("(?:\\[[0-9a-fA-F:]+\\]|(?:[A-Za-z0-9-]+\\.)+[A-Za-z]{2,}|(?:\\d{1,3}\\.){3}\\d{1,3}):\\d{1,5}\\b");

    public static final class ExportedReport {
        public final Uri contentUri;
        public final String displayPath;

        public ExportedReport(Uri contentUri, String displayPath) {
            this.contentUri = contentUri;
            this.displayPath = displayPath;
        }
    }

    public static final class ReportMetadata {
        public final String reportId;
        public final String categoryLabel;
        public final String description;

        public ReportMetadata(String reportId, String categoryLabel, String description) {
            this.reportId = safe(reportId).trim();
            this.categoryLabel = safe(categoryLabel).trim();
            this.description = safe(description).trim();
        }

        public static String generateReportId() {
            return "TVN-" + UUID.randomUUID().toString()
                    .replace("-", "")
                    .substring(0, 8)
                    .toUpperCase(Locale.US);
        }
    }

    public static final class EnvironmentSnapshot {
        public final String moduleVersion;
        public final String xposedBackend;
        public final String uptimeSummary;
        public final String processName;
        public final boolean safeModeActive;
        public final String hooksSummary;
        public final List<String> failedHooks;
        public final String clientName;
        public final String clientPackage;
        public final String clientVersion;
        public final String clientCompatSummary;
        public final String mappingSummary;
        public final String mappingSource;
        public final String deviceSummary;
        public final String androidVersion;
        public final String abi;
        public final String memorySummary;
        public final String displaySummary;
        public final String uiSummary;
        public final String wallpaperSummary;
        public final String aiSummary;
        public final String uiLanguage;
        public final boolean allowNativeClientFeatures;
        public final boolean disableAppLogging;
        public final String crashHandlerStatus;
        public final String storageSummary;
        public final List<String> activeFeatures;
        public final List<String> nativeFeatures;
        public final List<String> breadcrumbs;
        public final List<String> recentLogs;
        public final List<String> mappingMisses;

        public EnvironmentSnapshot(
                String moduleVersion,
                String xposedBackend,
                String uptimeSummary,
                String clientName,
                String clientPackage,
                String clientVersion,
                String clientCompatSummary,
                String mappingSummary,
                String androidVersion,
                String abi,
                String memorySummary,
                String displaySummary,
                String uiSummary,
                String uiLanguage,
                boolean allowNativeClientFeatures,
                String storageSummary,
                List<String> activeFeatures,
                List<String> nativeFeatures,
                List<String> breadcrumbs,
                List<String> recentLogs) {
            this(moduleVersion, xposedBackend, uptimeSummary, clientName, clientPackage,
                    clientVersion, clientCompatSummary, mappingSummary, androidVersion, abi,
                    memorySummary, displaySummary, uiSummary, uiLanguage, allowNativeClientFeatures,
                    storageSummary, activeFeatures, nativeFeatures, breadcrumbs, recentLogs,
                    Collections.emptyList());
        }

        public EnvironmentSnapshot(
                String moduleVersion,
                String xposedBackend,
                String uptimeSummary,
                String clientName,
                String clientPackage,
                String clientVersion,
                String clientCompatSummary,
                String mappingSummary,
                String androidVersion,
                String abi,
                String memorySummary,
                String displaySummary,
                String uiSummary,
                String uiLanguage,
                boolean allowNativeClientFeatures,
                String storageSummary,
                List<String> activeFeatures,
                List<String> nativeFeatures,
                List<String> breadcrumbs,
                List<String> recentLogs,
                List<String> mappingMisses) {
            this(moduleVersion, xposedBackend, uptimeSummary, "", false, "",
                    Collections.emptyList(), clientName, clientPackage, clientVersion,
                    clientCompatSummary, mappingSummary, "", "", androidVersion, abi,
                    memorySummary, displaySummary, uiSummary, "", "", uiLanguage,
                    allowNativeClientFeatures, false, "", storageSummary,
                    activeFeatures, nativeFeatures, breadcrumbs, recentLogs, mappingMisses);
        }

        public EnvironmentSnapshot(
                String moduleVersion,
                String xposedBackend,
                String uptimeSummary,
                String processName,
                boolean safeModeActive,
                String hooksSummary,
                List<String> failedHooks,
                String clientName,
                String clientPackage,
                String clientVersion,
                String clientCompatSummary,
                String mappingSummary,
                String mappingSource,
                String deviceSummary,
                String androidVersion,
                String abi,
                String memorySummary,
                String displaySummary,
                String uiSummary,
                String wallpaperSummary,
                String aiSummary,
                String uiLanguage,
                boolean allowNativeClientFeatures,
                boolean disableAppLogging,
                String crashHandlerStatus,
                String storageSummary,
                List<String> activeFeatures,
                List<String> nativeFeatures,
                List<String> breadcrumbs,
                List<String> recentLogs,
                List<String> mappingMisses) {
            this.moduleVersion = safe(moduleVersion);
            this.xposedBackend = safe(xposedBackend);
            this.uptimeSummary = safe(uptimeSummary);
            this.processName = safe(processName);
            this.safeModeActive = safeModeActive;
            this.hooksSummary = safe(hooksSummary);
            this.failedHooks = unmodifiableCopy(failedHooks);
            this.clientName = safe(clientName);
            this.clientPackage = safe(clientPackage);
            this.clientVersion = safe(clientVersion);
            this.clientCompatSummary = safe(clientCompatSummary);
            this.mappingSummary = safe(mappingSummary);
            this.mappingSource = safe(mappingSource);
            this.deviceSummary = safe(deviceSummary);
            this.androidVersion = safe(androidVersion);
            this.abi = safe(abi);
            this.memorySummary = safe(memorySummary);
            this.displaySummary = safe(displaySummary);
            this.uiSummary = safe(uiSummary);
            this.wallpaperSummary = safe(wallpaperSummary);
            this.aiSummary = safe(aiSummary);
            this.uiLanguage = safe(uiLanguage);
            this.allowNativeClientFeatures = allowNativeClientFeatures;
            this.disableAppLogging = disableAppLogging;
            this.crashHandlerStatus = safe(crashHandlerStatus);
            this.storageSummary = safe(storageSummary);
            this.activeFeatures = unmodifiableCopy(activeFeatures);
            this.nativeFeatures = unmodifiableCopy(nativeFeatures);
            this.breadcrumbs = unmodifiableCopy(breadcrumbs);
            this.recentLogs = unmodifiableCopy(recentLogs);
            this.mappingMisses = unmodifiableCopy(mappingMisses);
        }

        public String formatSystemSummary() {
            StringBuilder sb = new StringBuilder();
            if (!androidVersion.isEmpty()) sb.append(androidVersion);
            if (!abi.isEmpty()) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(abi);
            }
            return sb.length() > 0 ? sb.toString() : "Unknown";
        }
    }

    private DiagnosticReportBuilder() {}

    /**
     * Collects live runtime diagnostics from the host Telegram process without reading any
     * user messages, chat lists, contacts, phone numbers, or API credentials.
     */
    public static EnvironmentSnapshot collect(Context ctx) {
        String modVer = resolveModuleVersion(ctx);
        String backend = resolveBackendLabel();
        String uptime = formatDuration(Math.max(0L, System.currentTimeMillis() - DiagnosticLogBuffer.getSessionStartMs()));

        String clientName = ClientManager.getCurrentDisplayName(ctx);
        String pkg = (Utils.pkgName != null && !Utils.pkgName.isEmpty())
                ? Utils.pkgName
                : (ctx != null ? ctx.getPackageName() : "");
        String processName = resolveProcessName(pkg);

        FeatureHookBootstrapper.HookHealthSnapshot hookHealth = FeatureHookBootstrapper.getHookHealthSnapshot();
        boolean safeModeActive = hookHealth.safeModePaused;
        String hooksSummary = hookHealth.formatSummary();
        List<String> failedHooks = hookHealth.failedTags;

        String[] clientVerPair = resolveClientVersionPair(ctx, pkg);
        String rawClientVer = clientVerPair[0];
        String clientVer = clientVerPair[1];
        String compatSummary = resolveClientCompatSummary(rawClientVer);
        String mappingSummary = resolveMappingSummary();
        String mappingSource = AutoMappingResolver.getLastMappingSource();

        String deviceSummary = resolveDeviceSummary();
        String androidVer = "Android " + safe(Build.VERSION.RELEASE) + " (API " + Build.VERSION.SDK_INT + ")";
        String abi = "";
        try {
            if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) {
                abi = safe(Build.SUPPORTED_ABIS[0]);
            }
        } catch (Throwable ignored) {}

        String memorySummary = resolveMemorySummary();
        String displaySummary = resolveDisplaySummary(ctx);

        String lang = "auto";
        try {
            lang = safe(Translator.getSelectedLanguage());
            if (lang.isEmpty()) lang = "auto";
        } catch (Throwable ignored) {}
        String uiSummary = resolveUiSummary(lang);
        String wallpaperSummary = resolveWallpaperSummary();
        String aiSummary = resolveAiSummary();

        boolean allowNative = false;
        boolean disableAppLog = false;
        try {
            allowNative = ConfigManager.isAllowNativeClientFeatures();
            disableAppLog = ConfigManager.disableAppLogging != null && ConfigManager.disableAppLogging.isEnable();
        } catch (Throwable ignored) {}
        String crashStatus = DiagnosticLogBuffer.getCrashHandlerStatus();

        String storageSummary = resolveStorageSummary();

        List<String> activeFeatures = new ArrayList<>();
        List<String> nativeFeatures = new ArrayList<>();
        collectSanitizedFeatures(activeFeatures, nativeFeatures);

        DiagnosticLogBuffer buf = DiagnosticLogBuffer.getDefault();
        List<String> breadcrumbs = buf.getBreadcrumbs();
        List<String> logs = buf.getEntries();

        List<String> mappingMisses = collectMappingMisses();

        return new EnvironmentSnapshot(
                modVer, backend, uptime, processName, safeModeActive, hooksSummary, failedHooks,
                clientName, pkg, clientVer, compatSummary,
                mappingSummary, mappingSource,
                deviceSummary, androidVer, abi, memorySummary, displaySummary,
                uiSummary, wallpaperSummary, aiSummary, lang, allowNative,
                disableAppLog, crashStatus, storageSummary,
                activeFeatures, nativeFeatures, breadcrumbs, logs, mappingMisses);
    }

    /**
     * Builds the complete human-readable diagnostic report for in-sheet preview, full clipboard
     * copy, and {@code .txt} attachment/export.
     */
    public static String buildFullReport(
            EnvironmentSnapshot snap,
            boolean includeFeatures,
            boolean includeLogs) {
        return buildFullReport(snap, null, includeFeatures, includeLogs);
    }

    public static String buildFullReport(
            EnvironmentSnapshot snap,
            ReportMetadata metadata,
            boolean includeFeatures,
            boolean includeLogs) {
        if (snap == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("==========================================\n");
        sb.append("  TeleVip Next — Diagnostic Report\n");
        sb.append("==========================================\n");
        if (metadata != null && !metadata.reportId.isEmpty()) {
            appendAlignedLine(sb, "Report ID", metadata.reportId);
        }
        appendAlignedLine(sb, "Generated",
                new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(new Date()));
        if (metadata != null) {
            if (!metadata.categoryLabel.isEmpty()) {
                appendAlignedLine(sb, "Category", redactSensitiveText(metadata.categoryLabel));
            }
            if (!metadata.description.isEmpty()) {
                appendAlignedLine(sb, "Notes", redactSensitiveText(metadata.description.replace('\n', ' ')));
            }
        }

        sb.append("\n[Environment]\n");
        appendAlignedLine(sb, "Module", snap.moduleVersion.isEmpty() ? "Unknown" : snap.moduleVersion);
        appendAlignedLine(sb, "Framework", snap.xposedBackend.isEmpty() ? "Unknown" : snap.xposedBackend);
        if (!snap.uptimeSummary.isEmpty()) {
            appendAlignedLine(sb, "Uptime", snap.uptimeSummary);
        }
        appendAlignedLine(sb, "SafeMode", snap.safeModeActive ? "ON (hooks paused)" : "OFF");
        if (!snap.hooksSummary.isEmpty()) {
            appendAlignedLine(sb, "Hooks", snap.hooksSummary);
        }
        if (!snap.processName.isEmpty()) {
            appendAlignedLine(sb, "Process", snap.processName);
        }

        StringBuilder clientLine = new StringBuilder();
        if (!snap.clientName.isEmpty()) clientLine.append(snap.clientName);
        if (!snap.clientVersion.isEmpty()) {
            if (clientLine.length() > 0) clientLine.append(' ');
            clientLine.append(snap.clientVersion);
        }
        if (!snap.clientPackage.isEmpty()) {
            if (clientLine.length() > 0) clientLine.append(' ');
            clientLine.append('(').append(snap.clientPackage).append(')');
        }
        appendAlignedLine(sb, "Client", clientLine.length() > 0 ? clientLine.toString() : "Unknown");
        if (!snap.clientCompatSummary.isEmpty()) {
            appendAlignedLine(sb, "Compat", snap.clientCompatSummary);
        }
        appendAlignedLine(sb, "Mapping", snap.mappingSummary.isEmpty() ? "Unknown" : snap.mappingSummary);
        if (!snap.deviceSummary.isEmpty()) {
            appendAlignedLine(sb, "Device", snap.deviceSummary);
        }
        appendAlignedLine(sb, "System", snap.formatSystemSummary());
        if (!snap.displaySummary.isEmpty()) {
            appendAlignedLine(sb, "Display", snap.displaySummary);
        }
        if (!snap.memorySummary.isEmpty()) {
            appendAlignedLine(sb, "Memory", snap.memorySummary);
        }
        appendAlignedLine(sb, "UI", !snap.uiSummary.isEmpty()
                ? snap.uiSummary
                : ("Lang: " + (snap.uiLanguage.isEmpty() ? "auto" : snap.uiLanguage)));
        if (!snap.wallpaperSummary.isEmpty()) {
            appendAlignedLine(sb, "Wallpaper", snap.wallpaperSummary);
        }
        if (!snap.aiSummary.isEmpty()) {
            appendAlignedLine(sb, "AI", snap.aiSummary);
        }
        String nativeLine = (snap.allowNativeClientFeatures ? "Coexist ON" : "Mutual-Excl")
                + (!snap.nativeFeatures.isEmpty() ? (" (" + snap.nativeFeatures.size() + " built-in)") : "");
        appendAlignedLine(sb, "Native", nativeLine);
        if (!snap.crashHandlerStatus.isEmpty() || snap.disableAppLogging) {
            String logPolicy = "DisableAppLog=" + (snap.disableAppLogging ? "ON" : "OFF");
            if (!snap.crashHandlerStatus.isEmpty()) {
                logPolicy += " · CrashHandler=" + snap.crashHandlerStatus;
            }
            appendAlignedLine(sb, "Logging", logPolicy);
        }
        if (!snap.storageSummary.isEmpty()) {
            appendAlignedLine(sb, "Storage", snap.storageSummary);
        }

        if (!snap.failedHooks.isEmpty()) {
            sb.append("\n[Failed Hooks (").append(snap.failedHooks.size()).append(")]\n");
            for (String hook : snap.failedHooks) {
                sb.append("  • ").append(hook).append('\n');
            }
        }

        if (!snap.breadcrumbs.isEmpty()) {
            sb.append("\n[Session Breadcrumbs (").append(snap.breadcrumbs.size()).append(")]\n");
            for (String crumb : snap.breadcrumbs) {
                sb.append("  • ").append(redactSensitiveText(crumb)).append('\n');
            }
        }

        if (!snap.mappingMisses.isEmpty()) {
            int totalMisses = snap.mappingMisses.size();
            int cap = 60;
            sb.append("\n[DEX Mapping Misses (").append(totalMisses).append(")]\n");
            int limit = Math.min(totalMisses, cap);
            for (int i = 0; i < limit; i++) {
                sb.append("  • ").append(snap.mappingMisses.get(i)).append('\n');
            }
            if (totalMisses > cap) {
                sb.append("  • ... (+").append(totalMisses - cap).append(" more)\n");
            }
        }

        if (includeFeatures) {
            sb.append("\n[Active Features (").append(snap.activeFeatures.size()).append(")]\n");
            if (snap.activeFeatures.isEmpty()) {
                sb.append("  (none)\n");
            } else {
                for (String feat : snap.activeFeatures) {
                    sb.append("  • ").append(feat).append('\n');
                }
            }
            if (!snap.nativeFeatures.isEmpty()) {
                sb.append("\n[Native Built-in Features (").append(snap.nativeFeatures.size()).append(")]\n");
                for (String nat : snap.nativeFeatures) {
                    sb.append("  • ").append(nat).append('\n');
                }
            }
        }

        if (includeLogs) {
            sb.append("\n[Recent Warnings, Errors & Crashes (").append(snap.recentLogs.size()).append(")]\n");
            if (snap.recentLogs.isEmpty()) {
                sb.append("  (no recent errors recorded)\n");
            } else {
                for (int i = 0; i < snap.recentLogs.size(); i++) {
                    if (i > 0) sb.append('\n');
                    sb.append("  #").append(i + 1).append(" ────────────────────────────────────\n");
                    String[] lines = redactSensitiveText(snap.recentLogs.get(i)).split("\n");
                    for (String line : lines) {
                        sb.append("  ").append(line).append('\n');
                    }
                }
            }
        }
        return sb.toString();
    }

    /**
     * Scrubs sensitive identifiers (dialog/chat/peer/user IDs, access hashes, phone numbers,
     * invite links, and API keys/hashes) from diagnostic log lines while preserving versions,
     * timestamps, stack traces, and counters.
     */
    public static String redactSensitiveText(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String s = DiagnosticLogBuffer.sanitize(raw);
        s = s.replaceAll(
                "(?i)(\"?(?:access_hash|accessHash|api_hash|api_id|apiKey|api_key|bot_token|botToken|token|password|passcode|secret|pin)\"?\\s*[=:]\\s*)([\"']?)[^\\s,;)}\"']+\\2",
                "$1[REDACTED]");
        s = s.replaceAll(
                "(?i)(dialogId|dialog_id|chat_id|chatId|channel_id|channelId|peer_id|peerId|user_id|userId|peer|uid)\\s*[=:]\\s*-?\\d{4,}",
                "$1=[ID]");
        s = s.replaceAll("\\bacc\\d+_-?\\d+_\\d+(?:\\.[A-Za-z0-9]+)?\\b", "[VAULT_FILE]");
        s = s.replaceAll("(?:/storage/emulated/\\d+|/sdcard|/data/(?:user/\\d+|data))/[^\\s,;)}\"']+", "[PATH]");
        s = redactProxyScraperLines(s);
        s = redactGeneralHandles(s);
        s = s.replaceAll("(?i)(phone)\\s*[=:]\\s*\\+?\\d[\\d\\s-]{5,}", "$1=[PHONE]");
        s = s.replaceAll("(?i)https?://(?:t|telegram)\\.me/(?:\\+|joinchat/)[A-Za-z0-9_-]+", "https://t.me/[INVITE]");
        s = s.replaceAll("(?<!\\d)\\+(?:\\d[\\s().-]*){7,14}\\d(?!\\d)", "[PHONE]");
        return s;
    }

    private static String redactGeneralHandles(String input) {
        Matcher m = AT_HANDLE_PATTERN.matcher(input);
        StringBuffer out = null;
        while (m.find()) {
            String handle = m.group();
            if ("@televipnext_bot".equalsIgnoreCase(handle)) {
                continue;
            }
            if (out == null) {
                out = new StringBuffer(input.length());
            }
            m.appendReplacement(out, Matcher.quoteReplacement("@[HANDLE]"));
        }
        if (out == null) return input;
        m.appendTail(out);
        return out.toString();
    }

    private static String redactProxyScraperLines(String input) {
        Matcher lineMatcher = PROXY_SCRAPER_LINE_PATTERN.matcher(input);
        StringBuffer out = null;
        while (lineMatcher.find()) {
            if (out == null) {
                out = new StringBuffer(input.length());
            }
            String line = lineMatcher.group(1);
            String scrubbed = AT_HANDLE_PATTERN.matcher(line).replaceAll("@[CHANNEL]");
            scrubbed = PROXY_ENDPOINT_PATTERN.matcher(scrubbed).replaceAll("[PROXY]");
            lineMatcher.appendReplacement(out, Matcher.quoteReplacement(scrubbed));
        }
        if (out == null) {
            return input;
        }
        lineMatcher.appendTail(out);
        return out.toString();
    }

    private static void appendAlignedLine(StringBuilder sb, String label, String value) {
        sb.append("  ").append(label);
        int pad = Math.max(1, 10 - label.length());
        for (int i = 0; i < pad; i++) sb.append(' ');
        sb.append(": ").append(value).append('\n');
    }

    /**
     * Builds a Telegram deep link ({@code https://t.me/<handle>}) to open the support bot chat.
     */
    public static String buildTelegramBotUrl(String botHandle) {
        return "https://t.me/" + normalizeBotHandle(botHandle);
    }

    public static String normalizeBotHandle(String botHandle) {
        String raw = botHandle != null ? botHandle.trim() : "";
        if (raw.startsWith("https://t.me/")) {
            raw = raw.substring("https://t.me/".length());
        } else if (raw.startsWith("http://t.me/")) {
            raw = raw.substring("http://t.me/".length());
        } else if (raw.startsWith("t.me/")) {
            raw = raw.substring("t.me/".length());
        }
        int slash = raw.indexOf('/');
        if (slash >= 0) raw = raw.substring(0, slash);
        int q = raw.indexOf('?');
        if (q >= 0) raw = raw.substring(0, q);
        while (raw.startsWith("@")) {
            raw = raw.substring(1);
        }
        raw = raw.trim();
        if (raw.isEmpty()) {
            return DEFAULT_SUPPORT_BOT.substring(1);
        }
        return raw;
    }

    public static String formatDisplayHandle(String botHandle) {
        return "@" + normalizeBotHandle(botHandle);
    }

    /**
     * Compares dotted/dashed numeric version strings (e.g. {@code "13.4.5"} vs {@code "13.4.4"}).
     * Returns positive when {@code a > b}, negative when {@code a < b}, or {@code 0} if equal.
     */
    public static int compareVersions(String a, String b) {
        int[] pa = parseVersionParts(a);
        int[] pb = parseVersionParts(b);
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? pa[i] : 0;
            int vb = i < pb.length ? pb[i] : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    public static String formatClientCompat(String installedVer, String maxTestedVer) {
        String max = ClientManager.normalizeVersion(maxTestedVer);
        String cur = ClientManager.normalizeVersion(installedVer);
        if (max.isEmpty()) return "";
        if (cur.isEmpty()) return "Tested <= v" + max;
        int cmp = compareVersions(cur, max);
        if (cmp > 0) {
            return "NEWER than tested v" + max;
        }
        if (cmp < 0) {
            return "Older than tested v" + max + " (v" + cur + ")";
        }
        return "Tested <= v" + max + " (OK)";
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0L) return "0 B";
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public static String formatDuration(long elapsedMs) {
        if (elapsedMs < 1000L) return "<1s";
        long sec = elapsedMs / 1000L;
        if (sec < 60L) return sec + "s";
        long min = sec / 60L;
        long remSec = sec % 60L;
        if (min < 60L) return min + "m " + remSec + "s";
        long hrs = min / 60L;
        long remMin = min % 60L;
        return hrs + "h " + remMin + "m";
    }

    /**
     * Builds a clean, scannable multi-line caption displayed directly under the attached
     * {@code .txt} report bubble inside Telegram while full details and stack traces live in the file.
     */
    public static String buildAttachmentCaption(
            EnvironmentSnapshot snap,
            boolean includeFeatures,
            boolean includeLogs) {
        return buildAttachmentCaption(snap, null, includeFeatures, includeLogs);
    }

    public static String buildAttachmentCaption(
            EnvironmentSnapshot snap,
            ReportMetadata metadata,
            boolean includeFeatures,
            boolean includeLogs) {
        if (snap == null) return "🐞 TeleVip Next — Bug Report";
        StringBuilder sb = new StringBuilder();
        sb.append("🐞 TeleVip Next — Bug Report");
        if (metadata != null && !metadata.reportId.isEmpty()) {
            sb.append(" [").append(metadata.reportId).append(']');
        }
        sb.append("\n\n");
        if (metadata != null && !metadata.categoryLabel.isEmpty()) {
            sb.append("• Category: ").append(redactSensitiveText(metadata.categoryLabel)).append('\n');
        }
        if (metadata != null && !metadata.description.isEmpty()) {
            String note = redactSensitiveText(metadata.description.replace('\n', ' ').trim());
            if (note.length() > 140) note = note.substring(0, 137) + "...";
            sb.append("• Note: ").append(note).append('\n');
        }
        sb.append("• Module: ").append(snap.moduleVersion).append('\n');
        if (!snap.xposedBackend.isEmpty()) {
            sb.append("• Framework: ").append(snap.xposedBackend).append('\n');
        }
        if (snap.safeModeActive) {
            sb.append("• Mode: SAFE MODE ON (hooks paused)\n");
        } else if (!snap.hooksSummary.isEmpty()) {
            sb.append("• Hooks: ").append(snap.hooksSummary).append('\n');
        }
        if (!snap.clientName.isEmpty()) {
            sb.append("• Client: ").append(snap.clientName);
            if (!snap.clientVersion.isEmpty()) sb.append(' ').append(snap.clientVersion);
            if (snap.clientCompatSummary.startsWith("NEWER") || snap.clientCompatSummary.startsWith("Older")) {
                sb.append(" ⚠ ").append(snap.clientCompatSummary);
            }
            sb.append('\n');
        }
        if (!snap.mappingSummary.isEmpty()) {
            sb.append("• Mapping: ").append(snap.mappingSummary).append('\n');
        }
        if (!snap.deviceSummary.isEmpty()) {
            sb.append("• Device: ").append(snap.deviceSummary).append('\n');
        }
        sb.append("• System: ").append(snap.formatSystemSummary());
        if (includeFeatures) {
            sb.append("\n• Features: ").append(snap.activeFeatures.size()).append(" active");
        }
        if (includeLogs) {
            sb.append("\n• Logs: ").append(snap.recentLogs.size()).append(" recorded");
        }
        return sb.toString();
    }

    /**
     * Writes the full diagnostic report to a timestamped {@code .txt} file inside the host app's
     * external cache ({@code Android/data/<pkg>/cache/televipnext_reports/}) so Telegram's
     * {@code SendMessagesHelper} allows attaching it without triggering internal-storage security
     * blocks. Keeps at most the 5 newest report files.
     */
    public static File writeTempReportFile(Context ctx, String reportText) {
        File baseDir = null;
        try {
            if (ctx != null) {
                File extCache = ctx.getExternalCacheDir();
                if (extCache != null) {
                    baseDir = new File(extCache, "televipnext_reports");
                }
            }
        } catch (Throwable ignored) {}
        if (baseDir == null) {
            baseDir = new File(ModuleStorage.getStorageFile(), REPORTS_DIR_NAME);
        }
        return writeTempReportFileToDir(baseDir, reportText);
    }

    /** Pure-Java helper for unit testing report file creation and rotation. */
    public static File writeTempReportFileToDir(File dir, String reportText) {
        if (dir == null || reportText == null || reportText.isEmpty()) return null;
        try {
            if (!dir.exists() && !dir.mkdirs()) return null;
            String fileName = "TeleVipNext_BugReport_"
                    + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt";
            File outFile = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(reportText.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            pruneOldReports(dir);
            return outFile;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void pruneOldReports(File dir) {
        try {
            File[] files = dir.listFiles((d, name) -> name != null && name.startsWith("TeleVipNext_BugReport_") && name.endsWith(".txt"));
            if (files == null || files.length <= MAX_CACHED_REPORTS) return;
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i = MAX_CACHED_REPORTS; i < files.length; i++) {
                //noinspection ResultOfMethodCallIgnored
                files[i].delete();
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Saves the full diagnostic report as a plain-text file in the user's Downloads folder
     * via MediaStore (returning a shareable {@code content://} URI), falling back to TeleVip's
     * internal storage if MediaStore insertion fails.
     */
    public static ExportedReport exportReportToDownloadsWithUri(Context ctx, String reportText) {
        if (ctx == null || reportText == null || reportText.isEmpty()) return null;
        String fileName = "TeleVipNext_BugReport_"
                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt";
        byte[] bytes = reportText.getBytes(StandardCharsets.UTF_8);
        DownloadsFileWriter.WriteResult<Void> res = DownloadsFileWriter.writeBytes(
                ctx,
                fileName,
                "text/plain",
                Environment.DIRECTORY_DOWNLOADS,
                ModuleStorage.getStorageFile(),
                "",
                bytes);
        if (res == null) return null;
        return new ExportedReport(res.uri, res.displayPath);
    }

    public static String exportReportToDownloads(Context ctx, String reportText) {
        ExportedReport res = exportReportToDownloadsWithUri(ctx, reportText);
        return res != null ? res.displayPath : null;
    }

    private static int[] parseVersionParts(String raw) {
        String clean = ClientManager.normalizeVersion(raw);
        if (clean.isEmpty()) return new int[0];
        String[] tokens = clean.split("[^0-9]+");
        List<Integer> nums = new ArrayList<>();
        for (String t : tokens) {
            if (t == null || t.isEmpty()) continue;
            try {
                nums.add(Integer.parseInt(t));
            } catch (NumberFormatException ignored) {}
        }
        int[] out = new int[nums.size()];
        for (int i = 0; i < nums.size(); i++) out[i] = nums.get(i);
        return out;
    }

    private static String resolveClientCompatSummary(String installedVersionName) {
        try {
            ClientManager.Client current = ClientManager.getCurrent();
            if (current == null) return "Custom/Unknown client";
            return formatClientCompat(installedVersionName, current.getMaxTestedVersion());
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static List<String> collectMappingMisses() {
        Set<String> all = new LinkedHashSet<>();
        try {
            ClientObfuscationData data = ObfuscationManager.current();
            if (data != null) {
                all.addAll(data.getMappingMisses());
            }
        } catch (Throwable ignored) {}
        try {
            all.addAll(ClassLoad.getRuntimeMissesSnapshot());
        } catch (Throwable ignored) {}
        try {
            all.addAll(MappedReflect.getRuntimeMissesSnapshot());
        } catch (Throwable ignored) {}
        return all.isEmpty() ? Collections.emptyList() : new ArrayList<>(all);
    }

    private static String resolveMappingSummary() {
        int runtimeMissCount = 0;
        try {
            runtimeMissCount = ClassLoad.getRuntimeMissesSnapshot().size()
                    + MappedReflect.getRuntimeMissesSnapshot().size();
        } catch (Throwable ignored) {}

        String src = safe(AutoMappingResolver.getLastMappingSource());
        try {
            ClientObfuscationData data = ObfuscationManager.current();
            if (data != null) {
                StringBuilder sb = new StringBuilder("AutoMapping (C:")
                        .append(data.getClassCount())
                        .append(", M:").append(data.getMethodCount())
                        .append(", F:").append(data.getFieldCount());
                int tl = data.getTlDiscriminatorCount();
                if (tl > 0) sb.append(", TL:").append(tl);
                int misses = data.getMappingMissCount() + runtimeMissCount;
                if (misses > 0) sb.append(", Miss:").append(misses);
                sb.append(')');
                if (!src.isEmpty() && !"uninitialized".equals(src)) {
                    sb.append(" [").append(src).append(']');
                }
                return sb.toString();
            }
        } catch (Throwable ignored) {}

        boolean tgnetObfuscated = false;
        try {
            tgnetObfuscated = ClientManager.isTgnetObfuscated();
        } catch (Throwable ignored) {}
        if (tgnetObfuscated) {
            return "AutoMapping FAILED/Pending (" + (src.isEmpty() ? "uninitialized" : src) + ")"
                    + (runtimeMissCount > 0 ? (" (Miss:" + runtimeMissCount + ")") : "");
        }
        return "Direct (unobfuscated)"
                + (runtimeMissCount > 0 ? (" (Miss:" + runtimeMissCount + ")") : "");
    }

    private static String resolveMemorySummary() {
        try {
            Runtime rt = Runtime.getRuntime();
            long usedMb = Math.max(0L, (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
            long maxMb = Math.max(1L, rt.maxMemory() / (1024L * 1024L));
            return "Heap " + usedMb + "/" + maxMb + " MB";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveDisplaySummary(Context ctx) {
        if (ctx == null) return "";
        try {
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            if (dm == null || dm.density <= 0f) return "";
            int wDp = Math.round(dm.widthPixels / dm.density);
            int hDp = Math.round(dm.heightPixels / dm.density);
            return String.format(Locale.US, "%dx%d dp @%.2fx", wDp, hDp, dm.density);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveUiSummary(String lang) {
        String styleName = "Clean";
        String atmosphereId = "";
        String extraUi = "";
        try {
            if (ConfigPreferences.isInitialized()) {
                DesignConfig.State ds = DesignConfig.getState();
                styleName = ds.resolveMaterial().name();
                AtmospherePack pack = AtmosphereEngine.resolveActivePack();
                if (pack.isActive()) {
                    atmosphereId = pack.id;
                }
                StringBuilder ex = new StringBuilder();
                ex.append("Palette: ").append(ds.paletteSource);
                if ("preset".equals(ds.paletteSource) && ds.palettePreset != null && !ds.palettePreset.isEmpty()) {
                    ex.append('(').append(ds.palettePreset).append(')');
                }
                if (ds.applyThemeToTelegram) {
                    ex.append(" · TeleTheme(")
                            .append(ds.telegramThemeAccents ? "A" : "-")
                            .append(ds.telegramThemeSurfaces ? "S" : "-")
                            .append(ds.telegramThemeBubbles ? "B" : "-")
                            .append(')');
                }
                if (ds.amoledBlackTelegram) ex.append(" · AMOLED");
                if (Math.abs(ds.cornerScale - 1.0f) > 0.01f) {
                    ex.append(String.format(Locale.US, " · Corner:%.2fx", ds.cornerScale));
                }
                extraUi = ex.toString();
            }
        } catch (Throwable ignored) {}

        String themeName = "Unknown";
        try {
            themeName = Theme.isLight() ? "Light" : "Dark";
        } catch (Throwable ignored) {}

        StringBuilder sb = new StringBuilder();
        sb.append(styleName).append(" · ").append(themeName);
        if (!atmosphereId.isEmpty()) sb.append(" · Pack: ").append(atmosphereId);
        if (!extraUi.isEmpty()) sb.append(" · ").append(extraUi);
        sb.append(" · Lang: ").append(lang.isEmpty() ? "auto" : lang);
        try {
            if (Translator.isRtl()) sb.append(" (RTL)");
        } catch (Throwable ignored) {}
        return sb.toString();
    }

    private static String resolveWallpaperSummary() {
        try {
            if (!ConfigPreferences.isInitialized()) return "";
            DesignConfig.State ds = DesignConfig.getState();
            ChatWallpaperConfig.State cws = ChatWallpaperConfig.getState();
            int perChat = cws != null && cws.overrides != null ? cws.overrides.size() : 0;
            boolean overrideGrp = cws != null && cws.overrideGroupThemeWallpapers;
            return String.format(Locale.US,
                    "Chat=%s(dim=%d%%,tint=%s) · Main=%s(dim=%d%%,blur=%d,tint=%s) · PerChat=%d(grp=%s) · AtmoTg=%s(hat=%s,bg=%s,prof=%s)",
                    ds.telegramChatWallpaperMode, ds.telegramChatWallpaperDim, ds.telegramChatWallpaperTint,
                    ds.telegramMainWallpaperMode, ds.telegramMainWallpaperDim, ds.telegramMainWallpaperBlur, ds.telegramMainWallpaperTint,
                    perChat, overrideGrp,
                    ds.applyAtmosphereToTelegram, ds.applyAtmosphereTitleHat, ds.applyAtmosphereChatBg, ds.applyAtmosphereProfile);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveAiSummary() {
        try {
            if (!ConfigPreferences.isInitialized()) return "";
            AiConfig.State st = AiConfig.getState();
            int totalProviders = st.providers != null ? st.providers.size() : 0;
            int enabledProviders = 0;
            if (st.providers != null) {
                for (AiProvider p : st.providers) {
                    if (p != null && p.enabled) enabledProviders++;
                }
            }
            int models = st.countTotalEnabledModels();
            int tools = st.getEnabledToolConnectors().size();
            boolean ready = st.hasAnyReadyModel();
            if (!ready && totalProviders == 0 && tools == 0 && !st.enableVoiceDictation) {
                return "Not configured";
            }
            StringBuilder routes = new StringBuilder();
            if (st.taskRoutes != null) {
                for (Map.Entry<String, AiModelRef> e : st.taskRoutes.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                        if (routes.length() > 0) routes.append(',');
                        routes.append(e.getKey());
                    }
                }
            }
            return String.format(Locale.US,
                    "Ready=%s · Providers=%d/%d · Models=%d · Tools=%d · Routes=[%s] · NativeAI=%s · Transcribe=%s · Dictate=%s · Guards(sec=%s,hid=%s)",
                    ready, enabledProviders, totalProviders, models, tools, routes,
                    st.replaceNativeTelegramAi, st.hijackNativeTranscribe, st.enableVoiceDictation,
                    st.blockSecretChats, st.blockHiddenChats);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveProcessName(String fallbackPkg) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                String p = Application.getProcessName();
                if (p != null && !p.isEmpty()) return p;
            }
        } catch (Throwable ignored) {}
        try (FileInputStream fis = new FileInputStream("/proc/self/cmdline")) {
            byte[] buf = new byte[256];
            int n = fis.read(buf);
            if (n > 0) {
                int end = 0;
                while (end < n && buf[end] != 0) end++;
                String p = new String(buf, 0, end, StandardCharsets.UTF_8).trim();
                if (!p.isEmpty()) return p;
            }
        } catch (Throwable ignored) {}
        return safe(fallbackPkg);
    }

    private static String resolveDeviceSummary() {
        try {
            String mfg = safe(Build.MANUFACTURER).trim();
            String model = safe(Build.MODEL).trim();
            if (mfg.isEmpty() && model.isEmpty()) return "";
            if (mfg.isEmpty()) return model;
            if (model.isEmpty()) return mfg;
            if (model.toLowerCase(Locale.ROOT).startsWith(mfg.toLowerCase(Locale.ROOT))) {
                return model;
            }
            return mfg + " " + model;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveStorageSummary() {
        List<String> parts = new ArrayList<>();
        try {
            long vaultDbBytes = VaultPaths.getDatabaseFootprintBytes();
            if (vaultDbBytes > 0L) {
                parts.add("VaultDB " + formatBytes(vaultDbBytes));
            }
        } catch (Throwable ignored) {}
        try {
            long mediaBytes = VaultMediaStore.getTotalMediaBytes();
            if (mediaBytes > 0L) {
                parts.add("VaultMedia " + formatBytes(mediaBytes));
            }
        } catch (Throwable ignored) {}
        try {
            File errLog = DiagnosticLogBuffer.getDefault().getResolvedLogFile();
            if (errLog != null && errLog.isFile() && errLog.length() > 0L) {
                parts.add("ErrorLog " + formatBytes(errLog.length()));
            }
        } catch (Throwable ignored) {}

        if (parts.isEmpty()) return "Empty";
        return String.join(" · ", parts);
    }

    private static void collectSanitizedFeatures(List<String> activeOut, List<String> nativeOut) {
        Set<String> active = new LinkedHashSet<>();
        Set<String> nativeSet = new LinkedHashSet<>();
        try {
            List<ConfigItem> items = ConfigManager.getItems();
            if (items != null) {
                for (ConfigItem item : items) {
                    if (item == null) continue;
                    String key = item.getKey();
                    if (key == null || key.isEmpty()) continue;

                    if (item.getType() == ConfigItem.EXPANDABLE_SWITCH && item.getChildren() != null) {
                        for (ConfigItem child : item.getChildren()) {
                            if (child == null || child.getKey() == null) continue;
                            if (child.hasNativeEquivalent()) {
                                nativeSet.add(child.getKey());
                            }
                            if (child.getType() == ConfigItem.SWITCH && child.isEnable()) {
                                active.add(child.getKey());
                            }
                        }
                        continue;
                    }

                    if (item.hasNativeEquivalent()) {
                        nativeSet.add(key);
                    }

                    if (item.getType() == ConfigItem.SWITCH && item.isEnable()) {
                        active.add(key);
                        continue;
                    }

                    if (item.getType() == ConfigItem.TEXT) {
                        addComplexFeatureSummary(active, item, key);
                    }
                }
            }
        } catch (Throwable ignored) {}
        activeOut.addAll(active);
        nativeOut.addAll(nativeSet);
    }

    public static void addComplexFeatureSummary(Set<String> active, ConfigItem item, String key) {
        try {
            if (Keys.ShowDeletedMessages.equals(key)) {
                if (ConfigManager.isShowDeletedAnyEnabled()) {
                    List<String> scopes = new ArrayList<>();
                    if (ConfigManager.showDeletedPrivate != null && ConfigManager.showDeletedPrivate.isEnable()) scopes.add("P");
                    if (ConfigManager.showDeletedGroups != null && ConfigManager.showDeletedGroups.isEnable()) scopes.add("G");
                    if (ConfigManager.showDeletedChannels != null && ConfigManager.showDeletedChannels.isEnable()) scopes.add("C");
                    String suffix = String.join("+", scopes) + ",Vault";
                    active.add(key + " (" + suffix + ")");
                }
            } else if (Keys.HidePhone.equals(key)) {
                int mode = item.getIntValue();
                if (mode == HidePhone.MODE_HIDE) active.add(key + " (Hide)");
                else if (mode == HidePhone.MODE_SPOILER) active.add(key + " (Spoiler)");
                else if (mode == HidePhone.MODE_CUSTOM) active.add(key + " (Custom)");
            } else if (Keys.DownloadSpeed.equals(key)) {
                int mode = item.getIntValue();
                if (mode == DownloadSpeed.MODE_FAST) active.add(key + " (Fast)");
                else if (mode == DownloadSpeed.MODE_ULTRA) active.add(key + " (Ultra)");
            } else if (Keys.Calendar.equals(key)) {
                int mode = item.getIntValue();
                if (mode == 1) active.add(key + " (Hijri)");
                else if (mode == 2) active.add(key + " (Persian)");
                else if (mode == 3) active.add(key + " (Lunisolar)");
                else if (mode > 0) active.add(key + " (" + mode + ")");
            } else if (Keys.MessageFilters.equals(key)) {
                if (MessageFilterConfig.isEnabled()) {
                    MessageFilterConfig.State st = MessageFilterConfig.getState();
                    int ruleCount = st != null && st.rules != null ? st.rules.size() : 0;
                    active.add(key + " (" + ruleCount + " rules)");
                }
            } else if (Keys.TranslatorProvider.equals(key)) {
                TranslatorConfig.State st = TranslatorConfig.getState();
                boolean provOn = TranslatorConfig.isEnabled();
                boolean bubbleOn = st != null && st.bubbleTranslateEnabled;
                boolean hideBarOn = st != null && st.hideTranslateBar;
                if (provOn || bubbleOn || hideBarOn) {
                    List<String> parts = new ArrayList<>();
                    if (provOn) {
                        String prov = (st != null && st.provider != null && !st.provider.isEmpty())
                                ? st.provider : "google";
                        parts.add(prov);
                    }
                    if (bubbleOn) parts.add("bubble");
                    if (hideBarOn) parts.add("hideBar");
                    active.add(key + " (" + String.join(",", parts) + ")");
                }
            } else if (Keys.ProxyScraper.equals(key)) {
                if (ProxyScraperConfig.isEnabled()) active.add(key);
            } else if (Keys.ShowMediaFileSize.equals(key)) {
                if (MediaFileSizeConfig.isEnabled()) active.add(key);
            } else if (Keys.HideBottomBarTabs.equals(key)) {
                if (BottomBarTabsConfig.isCustomized()) active.add(key);
            } else if (Keys.LiquidGlass.equals(key)) {
                int mode = LiquidGlass.getMode();
                boolean customTuning = !LiquidGlass.isDefaultTuning();
                if (mode == LiquidGlass.MODE_ON) active.add(key + (customTuning ? " (On,custom)" : " (On)"));
                else if (mode == LiquidGlass.MODE_OFF) active.add(key + " (Off)");
                else if (mode == LiquidGlass.MODE_NO_BLUR) active.add(key + (customTuning ? " (NoBlur,custom)" : " (NoBlur)"));
                else if (customTuning) active.add(key + " (Default,custom)");
            } else if (Keys.SayWhereCopyCameFrom.equals(key)) {
                if (CopyAttributionConfig.isEnabled()) active.add(key);
            } else if (Keys.ConfirmBeforeSending.equals(key)) {
                ConfirmSendingConfig.Config cfg = ConfirmSendingConfig.load();
                if (cfg.enabled && cfg.enabledTypeCount() > 0) {
                    active.add(key + " (" + cfg.enabledTypeCount() + "/" + ConfirmSendingConfig.TOTAL_TYPES + ")");
                }
            } else if (Keys.AutoSplitLongMessages.equals(key)) {
                AutoSplitConfig.State st = AutoSplitConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.maxChunkLength + "/" + st.chunkDelayMs + "ms)");
                }
            } else if (Keys.CleanTrackingLinks.equals(key)) {
                CleanLinksConfig.State st = CleanLinksConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeFeatureCount() + "/" + CleanLinksConfig.TOTAL_FEATURES + ")");
                }
            } else if (Keys.CustomStoragePath.equals(key)) {
                StoragePathConfig.State st = StoragePathConfig.load();
                if (st.enabled) {
                    String modeName = st.mediaMode == StoragePathConfig.MEDIA_MODE_ACCESSIBLE ? "accessible"
                            : st.mediaMode == StoragePathConfig.MEDIA_MODE_SDCARD ? "sdcard"
                            : st.mediaMode == StoragePathConfig.MEDIA_MODE_CUSTOM ? "custom"
                            : "default";
                    active.add(key + " (mode=" + modeName + ",smart=" + st.smartSaveEnabled + ")");
                }
            } else if (Keys.GhostOptionsAndExceptions.equals(key)) {
                GhostConfig.Snapshot gs = GhostConfig.loadSnapshot();
                int ov = GhostConfig.getTotalOverrideCount();
                boolean quickOff = ConfigManager.ghostQuickToggle != null && !ConfigManager.ghostQuickToggle.isEnable();
                boolean indicatorOff = ConfigManager.ghostChatIndicator != null && !ConfigManager.ghostChatIndicator.isEnable();
                if (gs.masterPaused || gs.markReadAfterSend || gs.markReadOnReaction
                        || quickOff || indicatorOff || ov > 0) {
                    active.add(key + " (paused=" + gs.masterPaused + ",overrides=" + ov + ")");
                }
            } else if (Keys.PrivacyShield.equals(key)) {
                PrivacyShieldConfig.State st = PrivacyShieldConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeGuardCount() + " guards)");
                }
            } else if (Keys.CustomMessageTimeFormat.equals(key)) {
                MessageTimeConfig.State st = MessageTimeConfig.load();
                if (st.isEffective()) {
                    active.add(key + " (pattern=" + st.hasCustomPattern() + ",tz=" + st.hasCustomTimezone() + ")");
                }
            } else if (Keys.PlaybackPack.equals(key)) {
                PlaybackConfig.State st = PlaybackConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeFeatureCount() + " opts)");
                }
            } else if (Keys.ChatUxPack.equals(key)) {
                ChatUxConfig.State st = ChatUxConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeCount() + " opts)");
                }
            } else if (Keys.ChatAppearancePack.equals(key)) {
                ChatAppearanceConfig.State st = ChatAppearanceConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeCount() + " opts)");
                }
            } else if (Keys.SpecialContactsBtn.equals(key)) {
                int count = SpecialContactsSheet.getVisibleSpecialContactsCount();
                if (count > 0) {
                    active.add(key + " (" + count + ")");
                }
            } else if (Keys.MessageContextMenu.equals(key)) {
                MenuHubConfig.State hub = MenuHubConfig.load();
                MessageMenuConfig.State msgMenu = MessageMenuConfig.load();
                int customCount = MenuHubConfig.countAllCustomizations(hub, msgMenu);
                boolean customMode = hub != null
                        && (hub.mainMenuMode != MenuHubConfig.MODE_HUB
                        || hub.chatMenuMode != MenuHubConfig.MODE_HUB
                        || hub.messageMenuMode != MenuHubConfig.MODE_HUB);
                if (customCount > 0 || customMode) {
                    active.add(key + " (custom=" + customCount + ")");
                }
            } else if (Keys.AutoReply.equals(key)) {
                AutoReplyConfig.State st = AutoReplyConfig.load();
                if (st.enabled) {
                    active.add(key + " (privOnly=" + st.privateChatsOnly + ")");
                }
            } else if (Keys.AutoForward.equals(key)) {
                AutoForwardConfig.State st = AutoForwardConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeRuleCount() + " rules)");
                }
            } else if (Keys.NotificationGuard.equals(key)) {
                NotificationGuardConfig.State st = NotificationGuardConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeCount() + " opts)");
                }
            } else if (Keys.ChatListUx.equals(key)) {
                ChatListUxConfig.State st = ChatListUxConfig.load();
                if (st.enabled) {
                    active.add(key + " (" + st.activeCount() + " opts)");
                }
            } else if (Keys.PeerBadges.equals(key)) {
                if (PeerBadgesConfig.isEnabled()) {
                    active.add(key + " (" + PeerBadgesConfig.getEnabledBadgeCount()
                            + "/" + PeerBadgesConfig.getTotalBadgeCount() + ")");
                }
            } else if (Keys.CustomAppFont.equals(key)) {
                if (CustomFontConfig.isEnabled()) {
                    CustomFontConfig.State st = CustomFontConfig.load(null);
                    active.add(key + " (" + st.configuredSlotCount() + " slots)");
                }
            } else if (Keys.CallRecording.equals(key)) {
                CallRecordConfig.State st = CallRecordConfig.load();
                if (st.enabled) {
                    String autoName = st.autoRecordMode == CallRecordConfig.AUTO_ALL ? "all"
                            : st.autoRecordMode == CallRecordConfig.AUTO_PRIVATE ? "private"
                            : st.autoRecordMode == CallRecordConfig.AUTO_GROUP ? "group"
                            : "manual";
                    String fmtName = st.format == CallRecordConfig.FORMAT_OPUS ? "opus" : "m4a";
                    String mixName = st.mixMode == CallRecordConfig.MIX_STEREO_SPLIT ? "stereo" : "mono";
                    active.add(key + " (auto=" + autoName + ",fmt=" + fmtName + ",mix=" + mixName + ")");
                }
            } else if (Keys.HiddenChatsVault.equals(key)) {
                if (!HiddenChatsConfig.isStealthHiddenInSettings() && HiddenChatsConfig.isEnabled()) {
                    active.add(key + " (enabled)");
                }
            }
        } catch (Throwable ignored) {}
    }

    private static String resolveBackendLabel() {
        return XposedCompat.getFrameworkSummary();
    }

    private static String resolveModuleVersion(Context ctx) {
        return BuildIdentity.getDiagnosticVersion();
    }

    private static String[] resolveClientVersionPair(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return new String[]{"", ""};
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(pkg, 0);
            if (pi == null || pi.versionName == null) return new String[]{"", ""};
            String vn = ClientManager.normalizeVersion(pi.versionName);
            if (vn.isEmpty()) return new String[]{"", ""};
            long code = pi.getLongVersionCode();
            String display = code > 0 ? ("v" + vn + " (" + code + ")") : ("v" + vn);
            return new String[]{vn, display};
        } catch (Throwable ignored) {
            return new String[]{"", ""};
        }
    }

    private static List<String> unmodifiableCopy(List<String> src) {
        return src != null
                ? Collections.unmodifiableList(new ArrayList<>(src))
                : Collections.emptyList();
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }
}
