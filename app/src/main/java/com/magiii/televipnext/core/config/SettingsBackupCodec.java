package com.magiii.televipnext.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiKeyStore;
import com.magiii.televipnext.features.ai.core.AiProvider;
import com.magiii.televipnext.features.ai.core.AiToolConnector;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.login.LoginCompatStore;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.system.QuietContactsNag;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.core.i18n.Keys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java portable export/import codec for TeleVip Next app-wide Settings configurations.
 * <p>
 * Strict architectural boundary:
 * <ul>
 *     <li><b>Included (strict allowlist)</b>: App-wide portable preferences (Privacy, Stories, Messages/Anti-Delete style,
 *         Media, Connections/Proxy Scraper, UI/Appearance/Liquid Glass/Bottom Bar/Theme/Language, Premium/Other/Updates,
 *         generic Message Filter rules, and Translator provider settings).</li>
 *     <li><b>Excluded unconditionally</b>: Account-scoped personal state (belongs in Vault:
 *         {@code LocalPinnedDialogIds_*}, {@code LocalAllChatsIndex_*}, {@code showDeletedExcludedChats},
 *         Message Filter {@code shadowBans}, {@code whitelistedChats}, and per-rule chat bindings),
 *         as well as runtime/HTTP caches ({@code ProxyScraperPeerCache}, ETag caches, {@code WelcomeGate}).</li>
 *     <li><b>Sensitive secrets</b>: Translator ({@code deeplApiKey}) and AI Settings API keys are stripped
 *         by default unless explicitly opted in via {@code includeApiKeys = true}.</li>
 * </ul>
 */
public final class SettingsBackupCodec {

    public static final String FORMAT_ID = "televipnext_settings";
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_JSON_BYTES = 2 * 1024 * 1024;

    public static final String CAT_PRIVACY = "privacy";
    public static final String CAT_CHATS = "chats";
    public static final String CAT_APPEARANCE = "appearance";
    public static final String CAT_TOOLS = "tools";
    public static final String CAT_CREDITS = "credits";
    public static final String CAT_FILTERS = "filters";
    public static final String CAT_TRANSLATOR = "translator";
    public static final String CAT_AI = "ai";

    private enum ValueType {
        BOOLEAN, INT, STRING
    }

    private static final class PrefSpec {
        final String key;
        final ValueType type;
        final String category;

        PrefSpec(String key, ValueType type, String category) {
            this.key = key;
            this.type = type;
            this.category = category;
        }
    }

    private static final Map<String, PrefSpec> ALLOWLIST = new LinkedHashMap<>();

    private static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    static {
        // Tab 0 — Privacy (Ghost Mode, Privacy & Protection, Ads & Clutter, Notifications & Mute)
        // (ghostPerChatOverrides, ghostMasterPauseUntilMs, and ghost_outbox_read_v1_* are strictly excluded)
        allow(Keys.HideSeenPrivateChat, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideSeenGroups, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideSeenChannel, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.MarkReadAfterSend, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.MarkReadOnReaction, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideTypingText, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideTypingRecording, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideTypingMedia, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideStoryView, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.GhostQuickToggle, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.GhostChatIndicator, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideOnline, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideOnlineStatus, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideOnlineAfterAction, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideOnlineReadBadges, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideOnlineSavedMessages, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HidePhone + "Int", ValueType.INT, CAT_PRIVACY);
        allow(Keys.HidePhoneCustomNumber, ValueType.STRING, CAT_PRIVACY);
        allow(Keys.ScreenPrivacy + "Int", ValueType.INT, CAT_PRIVACY);
        allow(Keys.ScreenPrivacy + "Data", ValueType.STRING, CAT_PRIVACY);
        allow(Keys.CleanLinks, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.CleanLinksData, ValueType.STRING, CAT_PRIVACY);
        allow(Keys.ClearUrlsCustomRules, ValueType.STRING, CAT_PRIVACY);
        allow(Keys.PrivacyShield, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.PrivacyShieldData, ValueType.STRING, CAT_PRIVACY);
        allow(Keys.HideProxySponsor, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideSponsoredAds, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HidePromoBanners, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HideRecommendations, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.HidePremiumClutter, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.NotificationGuard, ValueType.BOOLEAN, CAT_PRIVACY);
        allow(Keys.NotificationGuardData, ValueType.STRING, CAT_PRIVACY);
        allow(Keys.LockMuteToggle, ValueType.BOOLEAN, CAT_PRIVACY);

        // Tab 1 — Chats (Messages & History, Media & Saving, Chat & Sending, Filters & Automation)
        // (showDeletedExcludedChats is strictly excluded -> Vault)
        allow(Keys.ShowDeletedPrivate, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ShowDeletedGroups, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ShowDeletedChannels, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ShowMessageID, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ShowForwardedDate, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ShowOutgoingReadTime, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.EditHistory, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.LocalMessageEdit, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.RevealSpoilers, ValueType.BOOLEAN, CAT_CHATS);
        allow("showDeletedIgnoreBots", ValueType.BOOLEAN, CAT_CHATS);
        allow("showDeletedIgnoreOwn", ValueType.BOOLEAN, CAT_CHATS);
        allow("showDeletedHighlightBubble", ValueType.BOOLEAN, CAT_CHATS);
        allow("showDeletedBadgePartsMask", ValueType.INT, CAT_CHATS);
        allow("showDeletedColorPresetInt", ValueType.INT, CAT_CHATS);
        allow("showDeletedTtlDaysInt", ValueType.INT, CAT_CHATS);
        allow(Keys.UnlockContentSaving, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.KeepDisappearingMedia, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaManagement, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.EnableSavingStories, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.EnableVoiceMessageSaving, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.KeepOriginalVideoName, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSize, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizePhoto, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizeVideo, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizeRoundVideo, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizeGif, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizeDocument, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizeMusic, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizeVoice, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.MediaFileSizeSticker, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.StoragePath, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.StoragePathData, ValueType.STRING, CAT_CHATS);
        allow(Keys.Playback, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.PlaybackData, ValueType.STRING, CAT_CHATS);
        allow(Keys.ForwardAttribution, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrSender, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrChat, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrMessageId, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrDate, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrTime, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrLinks, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrPrefix, ValueType.INT, CAT_CHATS);
        allow(Keys.CopyAttrStyle, ValueType.INT, CAT_CHATS);
        allow(Keys.CopyAttrPosition, ValueType.INT, CAT_CHATS);
        allow(Keys.CopyAttrSpacing, ValueType.INT, CAT_CHATS);
        allow(Keys.CopyAttrDefaultMode, ValueType.INT, CAT_CHATS);
        allow(Keys.CopyAttrServerFastForward, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.CopyAttrHideSender, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSending, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSendSticker, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSendGif, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSendVoice, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSendRoundVideo, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSendCall, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSendReaction, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ConfirmSendBotCommand, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.AutoSplit, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.AutoSplitData, ValueType.STRING, CAT_CHATS);
        allow(Keys.AutoReply, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.AutoReplyData, ValueType.STRING, CAT_CHATS);
        allow(Keys.AutoForward, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.AutoForwardData, ValueType.STRING, CAT_CHATS);
        allow(Keys.ChatComposer, ValueType.BOOLEAN, CAT_CHATS);
        allow(Keys.ChatComposerData, ValueType.STRING, CAT_CHATS);

        // Tab 2 — Appearance (Design, Liquid Glass, Chat List & Layout, Display & Profiles, Navigation & Shortcuts)
        allow(Keys.DesignEngineData, ValueType.STRING, CAT_APPEARANCE);
        allow(Keys.CustomAppTitle, ValueType.STRING, CAT_APPEARANCE);
        allow(Keys.ChatList, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.ChatListData, ValueType.STRING, CAT_APPEARANCE);
        allow(Keys.CustomFont, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.BottomTabSlot2Mode, ValueType.INT, CAT_APPEARANCE);
        allow(Keys.BottomTabSlot3Mode, ValueType.INT, CAT_APPEARANCE);
        allow(Keys.HideBottomTabProfile, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.BottomTabsChatsFirst, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.BottomTabsCompact, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.BottomTabsSideMenu, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.HideStoriesChatList, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.HideStoriesRings, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.HideStoriesProfile, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.DisableStoriesPosting, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.HideNewChatButton, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.HideStoryCameraFab, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.ChatScreen, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.ChatScreenData, ValueType.STRING, CAT_APPEARANCE);
        allow(Keys.DisableNextChannel, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.DisableNextTopic, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.DisablePredictiveBack, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.DisableHapticFeedback, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.ShowUserID, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.ShowProfilePeerInfo, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.ObservedLastSeen, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.GroupContactsFirst, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.PeerBadges, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.PeerBadgesMask, ValueType.INT, CAT_APPEARANCE);
        allow(Keys.PeerBadgesKnownMask, ValueType.INT, CAT_APPEARANCE);
        allow(Keys.PeerBadgesSurfaces, ValueType.INT, CAT_APPEARANCE);
        // (ChatRemarksData is strictly excluded -> personal per-chat aliases)
        allow(Keys.ChatRemarks, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.ChatRemarksShowOriginal, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.DisableNumberRounding, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.FilterZalgoText, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.MessageTimeFormat, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.MessageTimeFormatData, ValueType.STRING, CAT_APPEARANCE);
        allow(Keys.AlwaysShowProxy, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.AlwaysShowDownloads, ValueType.BOOLEAN, CAT_APPEARANCE);
        allow(Keys.MenuHubData, ValueType.STRING, CAT_APPEARANCE);
        allow(Keys.LiquidGlass + "Int", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassOpacityInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassBlurInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassBubbleOpacityInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassIntensityInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassThicknessInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassRefractIndexInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassChromaticInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassRimInt", ValueType.INT, CAT_APPEARANCE);
        allow("LiquidGlassExpandAll", ValueType.BOOLEAN, CAT_APPEARANCE);
        allow("LiquidGlassHeaderStyleInt", ValueType.INT, CAT_APPEARANCE);

        // Tab 3 — Tools (Local Premium, Local Limits & Overrides, Speed & Network, Calls, System & Fixes)
        // (ProxyScraperPeerCache, LocalPinnedDialogIds_*, LocalAllChatsIndex_* are strictly excluded)
        allow(Keys.LocalPremium + "Int", ValueType.INT, CAT_TOOLS);
        allow(Keys.CustomDefaultFolder, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.UnlimitedFavedStickers, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.UnlimitedFolders, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.UnlimitedPinnedChats, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.BypassClientRestrictions, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.DownloadSpeed + "Int", ValueType.INT, CAT_TOOLS);
        allow(Keys.UploadSpeed + "Int", ValueType.INT, CAT_TOOLS);
        allow(Keys.SequentialDownloads, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.DataSaverHold, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.ProxyScraper, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.ProxyScraperMaxCount, ValueType.INT, CAT_TOOLS);
        allow(Keys.ProxyScraperFetchMode, ValueType.INT, CAT_TOOLS);
        allow(Keys.ProxyScraperChannels, ValueType.STRING, CAT_TOOLS);
        allow(Keys.ProxyPauseOnVpn, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.ShowCallPeerInfo, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.CallRecording, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.CallRecordingData, ValueType.STRING, CAT_TOOLS);
        allow(Keys.HideUpdateApp, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.SuppressLanguagePopup, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.QuietContactsNag, ValueType.BOOLEAN, CAT_TOOLS);
        allow(Keys.FixTLError, ValueType.BOOLEAN, CAT_TOOLS);

        // About & Credits (Language, Updates, Native Coexistence) + AI Custom Actions
        allow(Keys.Language, ValueType.STRING, CAT_CREDITS);
        allow(Keys.AutoUpdateCheck, ValueType.BOOLEAN, CAT_CREDITS);
        allow(Keys.AllowNativeClientFeatures, ValueType.BOOLEAN, CAT_CREDITS);
        allow(Keys.AiActionsData, ValueType.STRING, CAT_AI);
    }

    private static void allow(String key, ValueType type, String category) {
        ALLOWLIST.put(key, new PrefSpec(key, type, category));
    }

    /**
     * Returns all portable configuration keys that should be cleared during a Factory Reset (FR-058),
     * while preserving personal account-scoped data (Vault database, Bookmarks, Hidden Chats vault,
     * Local Pinned Dialogs, Local Folder Order, Duress PIN, and Shadow-Ban/Whitelist filter lists).
     */
    public static Set<String> getAllSettingsResetKeys() {
        Set<String> keys = new LinkedHashSet<>(ALLOWLIST.keySet());
        keys.add(Keys.MediaSaving);
        keys.add(Keys.HideFloatingButtons);
        keys.add(Keys.ProfileInfo);
        keys.add(Keys.TopBarShortcuts);
        keys.add(Keys.DownloadControls);
        keys.add(Keys.HidePrompts);
        keys.add(Keys.LocalPremium);
        keys.add(Keys.HideModuleEntry);
        keys.add(QuietContactsNag.PREF_CONTACTS_PROMPT_SEEN);
        keys.add(Keys.TranslatorOutgoingData);
        keys.add(Keys.MessageFilters);
        keys.add(Keys.MessageFiltersData);
        keys.add(Keys.Translator);
        keys.add(Keys.TranslatorData);
        keys.add(Keys.AiSettings);
        keys.add(Keys.AiSettingsData);
        keys.add(LoginCompatStore.PREF_V12_LOGIN_MODE);
        keys.add(LoginCompatStore.PREF_V12_PENDING_REOPEN_LOGIN);
        keys.add(GhostConfig.PREF_MASTER_PAUSED);
        keys.add(GhostConfig.PREF_MASTER_PAUSE_UNTIL_MS);
        return Collections.unmodifiableSet(keys);
    }

    private SettingsBackupCodec() {}

    public static final class ExportOutcome {
        public final String json;
        public final int settingCount;
        public final int filterRuleCount;
        public final boolean includesApiKeys;

        public ExportOutcome(String json, int settingCount, int filterRuleCount, boolean includesApiKeys) {
            this.json = json;
            this.settingCount = settingCount;
            this.filterRuleCount = filterRuleCount;
            this.includesApiKeys = includesApiKeys;
        }
    }

    public static final class PortableFilterConfig {
        public final boolean enabled;
        public final int displayMode;
        public final boolean hideBlockedUsers;
        public final boolean maskChatListPreview;
        public final boolean blockMediaAutoDownload;
        public final boolean suppressNotifications;
        public final boolean filterForwardSource;
        public final boolean neverFilterOwnMessages;
        public final List<MessageFilterConfig.FilterRule> rules;

        public PortableFilterConfig(
                boolean enabled,
                int displayMode,
                boolean hideBlockedUsers,
                boolean maskChatListPreview,
                boolean blockMediaAutoDownload,
                boolean suppressNotifications,
                boolean filterForwardSource,
                boolean neverFilterOwnMessages,
                List<MessageFilterConfig.FilterRule> rules) {
            this.enabled = enabled;
            this.displayMode = MessageFilterConfig.normalizeDisplayMode(displayMode);
            this.hideBlockedUsers = hideBlockedUsers;
            this.maskChatListPreview = maskChatListPreview;
            this.blockMediaAutoDownload = blockMediaAutoDownload;
            this.suppressNotifications = suppressNotifications;
            this.filterForwardSource = filterForwardSource;
            this.neverFilterOwnMessages = neverFilterOwnMessages;
            this.rules = rules != null ? Collections.unmodifiableList(new ArrayList<>(rules)) : Collections.emptyList();
        }
    }

    public static final class ParseResult {
        public final boolean validFormat;
        public final boolean isVaultBackup;
        public final boolean unsupportedVersion;
        public final int schemaVersion;
        public final long exportedAtMs;
        public final String appVersion;
        public final boolean hasApiKeys;
        public final Map<String, Object> flatSettings;
        public final Map<String, Integer> categoryCounts;
        public final PortableFilterConfig messageFilters;
        public final TranslatorConfig.State translator;
        public final AiConfig.State aiPlatform;

        public ParseResult(
                boolean validFormat,
                boolean isVaultBackup,
                boolean unsupportedVersion,
                int schemaVersion,
                long exportedAtMs,
                String appVersion,
                boolean hasApiKeys,
                Map<String, Object> flatSettings,
                Map<String, Integer> categoryCounts,
                PortableFilterConfig messageFilters,
                TranslatorConfig.State translator,
                AiConfig.State aiPlatform) {
            this.validFormat = validFormat;
            this.isVaultBackup = isVaultBackup;
            this.unsupportedVersion = unsupportedVersion;
            this.schemaVersion = schemaVersion;
            this.exportedAtMs = Math.max(0L, exportedAtMs);
            this.appVersion = appVersion != null ? appVersion : "";
            this.hasApiKeys = hasApiKeys;
            this.flatSettings = flatSettings != null
                    ? Collections.unmodifiableMap(new LinkedHashMap<>(flatSettings))
                    : Collections.emptyMap();
            this.categoryCounts = categoryCounts != null
                    ? Collections.unmodifiableMap(new LinkedHashMap<>(categoryCounts))
                    : Collections.emptyMap();
            this.messageFilters = messageFilters;
            this.translator = translator;
            this.aiPlatform = aiPlatform;
        }

        public static ParseResult invalid(boolean isVaultBackup, boolean unsupportedVersion) {
            return new ParseResult(
                    false, isVaultBackup, unsupportedVersion, 0, 0L, "", false,
                    Collections.emptyMap(), Collections.emptyMap(), null, null, null);
        }

        public int totalSettingItems() {
            int total = flatSettings.size();
            if (messageFilters != null) total++;
            if (translator != null) total++;
            if (aiPlatform != null) total++;
            return total;
        }

        public int filterRuleCount() {
            return messageFilters != null ? messageFilters.rules.size() : 0;
        }
    }

    public static final class ApplyPlan {
        public final Map<String, Object> valuesToWrite;
        public final Set<String> keysToRemove;
        public final int appliedSettingCount;

        public ApplyPlan(Map<String, Object> valuesToWrite, Set<String> keysToRemove, int appliedSettingCount) {
            this.valuesToWrite = Collections.unmodifiableMap(new LinkedHashMap<>(valuesToWrite));
            this.keysToRemove = Collections.unmodifiableSet(new LinkedHashSet<>(keysToRemove));
            this.appliedSettingCount = appliedSettingCount;
        }
    }

    // =========================================================================
    // EXPORT
    // =========================================================================

    /**
     * Exports all allowlisted portable app-wide settings from {@code prefsSnapshot} to canonical JSON.
     * Account-scoped state and runtime caches are strictly excluded; Translator API keys are stripped
     * unless {@code includeApiKeys} is {@code true}.
     */
    public static ExportOutcome exportToJson(
            Map<String, Object> prefsSnapshot,
            String appVersion,
            boolean includeApiKeys) {
        Map<String, Object> snap = prefsSnapshot != null ? prefsSnapshot : Collections.emptyMap();

        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT_ID);
        root.addProperty("version", SCHEMA_VERSION);
        root.addProperty("exported_at", System.currentTimeMillis());
        if (appVersion != null && !appVersion.trim().isEmpty()) {
            root.addProperty("app_version", appVersion.trim());
        }

        JsonObject settingsObj = new JsonObject();
        int flatCount = 0;
        for (PrefSpec spec : ALLOWLIST.values()) {
            Object raw = snap.get(spec.key);
            if (raw == null) continue;
            if (spec.type == ValueType.BOOLEAN && raw instanceof Boolean) {
                settingsObj.addProperty(spec.key, (Boolean) raw);
                flatCount++;
            } else if (spec.type == ValueType.INT && raw instanceof Number) {
                settingsObj.addProperty(spec.key, ((Number) raw).intValue());
                flatCount++;
            } else if (spec.type == ValueType.STRING && raw instanceof String) {
                String value = (String) raw;
                if (Keys.PrivacyShieldData.equals(spec.key)) {
                    PrivacyShieldConfig.State ps = PrivacyShieldConfig.deserialize(value);
                    ps.duressPinHash = "";
                    ps.pausedAccountMask = 0;
                    value = PrivacyShieldConfig.serialize(ps);
                } else if (Keys.AutoReplyData.equals(spec.key)) {
                    AutoReplyConfig.State ar = AutoReplyConfig.deserialize(value);
                    ar.excludedChats.clear();
                    value = AutoReplyConfig.serialize(ar);
                } else if (Keys.AutoForwardData.equals(spec.key)) {
                    AutoForwardConfig.State af = AutoForwardConfig.deserialize(value);
                    af.rules.clear();
                    value = AutoForwardConfig.serialize(af);
                }
                settingsObj.addProperty(spec.key, value);
                flatCount++;
            }
        }

        // Message Filters (sanitized: no shadowBans, no whitelistedChats, no per-rule chat bindings)
        JsonObject filtersObj = null;
        int exportedFilterRules = 0;
        if (snap.containsKey(Keys.MessageFilters) || snap.containsKey(Keys.MessageFiltersData)) {
            MessageFilterConfig.State filterState = parseFilterStateFromSnapshot(snap);
            filtersObj = serializePortableFilters(filterState);
            exportedFilterRules = filtersObj.getAsJsonArray("rules").size();
        }

        // Translator Provider (API keys stripped unless includeApiKeys == true)
        JsonObject translatorObj = null;
        boolean actuallyIncludedApiKeys = false;
        if (snap.containsKey(Keys.Translator) || snap.containsKey(Keys.TranslatorData)) {
            TranslatorConfig.State trState = parseTranslatorStateFromSnapshot(snap);
            boolean hasKeys = !trState.deeplApiKey.isEmpty();
            actuallyIncludedApiKeys = includeApiKeys && hasKeys;
            translatorObj = serializePortableTranslator(trState, includeApiKeys);
        }

        // AI Platform (all profile API keys & extra headers stripped unless includeApiKeys == true)
        JsonObject aiObj = null;
        if (snap.containsKey(Keys.AiSettingsData)) {
            AiConfig.State aiState = parseAiStateFromSnapshot(snap);
            if (aiState != null) {
                if (includeApiKeys && hasAnyAiSecrets(aiState)) {
                    actuallyIncludedApiKeys = true;
                }
                aiObj = serializePortableAiPlatform(aiState, includeApiKeys);
            }
        }

        root.addProperty("includes_api_keys", actuallyIncludedApiKeys);
        root.add("settings", settingsObj);
        if (filtersObj != null) {
            root.add("message_filters", filtersObj);
        }
        if (translatorObj != null) {
            root.add("translator", translatorObj);
        }
        if (aiObj != null) {
            root.add("ai_platform", aiObj);
        }

        int totalCount = flatCount
                + (filtersObj != null ? 1 : 0)
                + (translatorObj != null ? 1 : 0)
                + (aiObj != null ? 1 : 0);
        return new ExportOutcome(PRETTY_GSON.toJson(root) + "\n", totalCount, exportedFilterRules, actuallyIncludedApiKeys);
    }

    /**
     * Checks whether {@code prefsSnapshot} currently contains any non-empty Translator or AI Platform secrets.
     */
    public static boolean hasStoredApiKeys(Map<String, Object> prefsSnapshot) {
        if (prefsSnapshot == null) return false;
        if (prefsSnapshot.containsKey(Keys.TranslatorData)) {
            TranslatorConfig.State st = parseTranslatorStateFromSnapshot(prefsSnapshot);
            if (!st.deeplApiKey.isEmpty()) return true;
        }
        if (prefsSnapshot.containsKey(Keys.AiSettingsData)) {
            AiConfig.State ai = parseAiStateFromSnapshot(prefsSnapshot);
            if (hasAnyAiSecrets(ai)) return true;
        }
        return false;
    }

    // =========================================================================
    // PARSE & INSPECT
    // =========================================================================

    public static ParseResult parseFromJson(String rawJson) {
        if (rawJson == null || rawJson.length() > MAX_JSON_BYTES || rawJson.trim().isEmpty()) {
            return ParseResult.invalid(false, false);
        }
        String trimmed = stripUtf8Bom(rawJson).trim();
        if (!trimmed.startsWith("{")) {
            return ParseResult.invalid(false, false);
        }

        final JsonObject root;
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (!el.isJsonObject()) return ParseResult.invalid(false, false);
            root = el.getAsJsonObject();
        } catch (Throwable ignored) {
            return ParseResult.invalid(false, false);
        }

        String format = getString(root, "format", "");
        if ("televipnext_vault".equals(format)) {
            return ParseResult.invalid(true, false);
        }
        if (!FORMAT_ID.equals(format)) {
            return ParseResult.invalid(false, false);
        }

        int version = getInt(root, "version", 0);
        if (version <= 0 || version > SCHEMA_VERSION) {
            return ParseResult.invalid(false, version > SCHEMA_VERSION);
        }

        long exportedAt = getLong(root, "exported_at", 0L);
        String appVersion = getString(root, "app_version", "");

        Map<String, Object> flat = new LinkedHashMap<>();
        Map<String, Integer> catCounts = new LinkedHashMap<>();

        JsonElement settingsEl = root.get("settings");
        if (settingsEl != null && settingsEl.isJsonObject()) {
            JsonObject settingsObj = settingsEl.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : settingsObj.entrySet()) {
                PrefSpec spec = ALLOWLIST.get(entry.getKey());
                if (spec == null) {
                    continue;
                }
                JsonElement valEl = entry.getValue();
                if (valEl == null || !valEl.isJsonPrimitive()) continue;
                JsonPrimitive prim = valEl.getAsJsonPrimitive();
                Object typed = null;
                if (spec.type == ValueType.BOOLEAN && prim.isBoolean()) {
                    typed = prim.getAsBoolean();
                } else if (spec.type == ValueType.INT && prim.isNumber()) {
                    try {
                        typed = prim.getAsInt();
                    } catch (Throwable ignored) {}
                } else if (spec.type == ValueType.STRING && prim.isString()) {
                    typed = prim.getAsString();
                }
                if (typed != null) {
                    flat.put(spec.key, typed);
                    incrementCount(catCounts, spec.category);
                }
            }
            String localPremiumIntKey = Keys.LocalPremium + "Int";
            if (!flat.containsKey(localPremiumIntKey) && settingsObj.has(Keys.LocalPremium)) {
                JsonElement legacyPremEl = settingsObj.get(Keys.LocalPremium);
                if (legacyPremEl != null && legacyPremEl.isJsonPrimitive()
                        && legacyPremEl.getAsJsonPrimitive().isBoolean()) {
                    flat.put(localPremiumIntKey,
                            legacyPremEl.getAsBoolean() ? TelePremium.MODE_SAFE : TelePremium.MODE_OFF);
                    incrementCount(catCounts, CAT_TOOLS);
                }
            }
        }

        PortableFilterConfig filterCfg = null;
        JsonElement filtersEl = root.get("message_filters");
        if (filtersEl != null && filtersEl.isJsonObject()) {
            filterCfg = parsePortableFilters(filtersEl.getAsJsonObject());
            incrementCount(catCounts, CAT_FILTERS);
        }

        TranslatorConfig.State trState = null;
        boolean hasApiKeys = false;
        JsonElement trEl = root.get("translator");
        if (trEl != null && trEl.isJsonObject()) {
            trState = parsePortableTranslator(trEl.getAsJsonObject());
            hasApiKeys = !trState.deeplApiKey.isEmpty();
            incrementCount(catCounts, CAT_TRANSLATOR);
        }

        AiConfig.State aiState = null;
        JsonElement aiEl = root.get("ai_platform");
        if (aiEl != null && aiEl.isJsonObject()) {
            aiState = parsePortableAiPlatform(aiEl.getAsJsonObject());
            if (aiState != null) {
                if (hasAnyAiSecrets(aiState)) hasApiKeys = true;
                incrementCount(catCounts, CAT_AI);
            }
        }

        return new ParseResult(
                true,
                false,
                false,
                version,
                exportedAt,
                appVersion,
                hasApiKeys,
                flat,
                catCounts,
                filterCfg,
                trState,
                aiState);
    }

    // =========================================================================
    // APPLY PLAN (MERGE vs RESET & APPLY — NEVER TOUCHES ACCOUNT STATE)
    // =========================================================================

    /**
     * Computes an atomic preference write/remove plan from {@code parsed} against {@code currentPrefs}.
     * <ul>
     *     <li><b>{@code resetFirst == false} (Merge)</b>: writes imported allowlisted keys, merges generic
     *         Message Filter rules while preserving existing rules/shadow-bans/whitelisted chats, and
     *         preserves existing Translator API keys when the imported backup omits them.</li>
     *     <li><b>{@code resetFirst == true} (Reset &amp; Apply)</b>: clears all allowlisted app-wide keys
     *         before applying imported values, while strictly preserving all
     *         account-scoped state ({@code LocalPinnedDialogIds_*}, {@code LocalAllChatsIndex_*},
     *         {@code showDeletedExcludedChats}, {@code shadowBans}, {@code whitelistedChats}) and
     *         runtime caches.</li>
     * </ul>
     */
    public static ApplyPlan buildApplyPlan(
            ParseResult parsed,
            Map<String, Object> currentPrefs,
            boolean resetFirst) {
        Map<String, Object> cur = currentPrefs != null ? currentPrefs : Collections.emptyMap();
        Map<String, Object> writes = new LinkedHashMap<>();
        Set<String> removals = new LinkedHashSet<>();

        if (parsed == null || !parsed.validFormat) {
            return new ApplyPlan(writes, removals, 0);
        }

        if (resetFirst) {
            // Reset & Apply must clear the same portable key set as Factory Reset.
            // Using only ALLOWLIST here left UI-time keys such as HideModuleEntry
            // behind, which could hide the module entry after a supposed reset.
            // Imported/preserved values below remove their keys from this set.
            removals.addAll(getAllSettingsResetKeys());
        }

        int applied = 0;
        for (Map.Entry<String, Object> e : parsed.flatSettings.entrySet()) {
            String key = e.getKey();
            Object value = e.getValue();
            if (Keys.LocalPremium.equals(key) && value instanceof Boolean) {
                continue;
            }
            if (value instanceof String) {
                if (Keys.PrivacyShieldData.equals(key)) {
                    value = mergePrivacyShieldDeviceState((String) value, cur);
                } else if (Keys.AutoReplyData.equals(key)) {
                    value = mergeAutoReplyDeviceState((String) value, cur);
                } else if (Keys.AutoForwardData.equals(key)) {
                    value = mergeAutoForwardDeviceState((String) value, cur);
                }
            }
            writes.put(key, value);
            removals.remove(key);
            applied++;
        }

        if (parsed.flatSettings.containsKey(Keys.HideOnline)
                && !parsed.flatSettings.containsKey(Keys.HideOnlineStatus)
                && !parsed.flatSettings.containsKey(Keys.HideOnlineAfterAction)
                && !parsed.flatSettings.containsKey(Keys.HideOnlineReadBadges)
                && !parsed.flatSettings.containsKey(Keys.HideOnlineSavedMessages)) {
            Object legacyOnline = parsed.flatSettings.get(Keys.HideOnline);
            if (legacyOnline instanceof Boolean) {
                for (String childKey : new String[]{
                        Keys.HideOnlineStatus,
                        Keys.HideOnlineAfterAction,
                        Keys.HideOnlineReadBadges,
                        Keys.HideOnlineSavedMessages
                }) {
                    writes.put(childKey, legacyOnline);
                    removals.remove(childKey);
                }
            }
        }

        String localPremiumIntKey = Keys.LocalPremium + "Int";
        if (!parsed.flatSettings.containsKey(localPremiumIntKey)
                && parsed.flatSettings.containsKey(Keys.LocalPremium)) {
            Object legacyPrem = parsed.flatSettings.get(Keys.LocalPremium);
            if (legacyPrem instanceof Boolean) {
                writes.put(localPremiumIntKey,
                        Boolean.TRUE.equals(legacyPrem) ? TelePremium.MODE_SAFE : TelePremium.MODE_OFF);
                removals.remove(localPremiumIntKey);
                applied++;
            }
        }

        if (resetFirst) {
            if (!parsed.flatSettings.containsKey(Keys.PrivacyShieldData)) {
                preserveResetPrivacyShield(cur, writes, removals, !parsed.flatSettings.containsKey(Keys.PrivacyShield));
            }
            if (!parsed.flatSettings.containsKey(Keys.AutoReplyData)) {
                preserveResetAutoReply(cur, writes, removals, !parsed.flatSettings.containsKey(Keys.AutoReply));
            }
            if (!parsed.flatSettings.containsKey(Keys.AutoForwardData)) {
                preserveResetAutoForward(cur, writes, removals, !parsed.flatSettings.containsKey(Keys.AutoForward));
            }
        }

        // Message Filters: ALWAYS preserve account-scoped shadowBans & whitelistedChats!
        MessageFilterConfig.State existingFilters = parseFilterStateFromSnapshot(cur);
        if (parsed.messageFilters != null) {
            MessageFilterConfig.State nextFilters = buildMergedFilterState(
                    existingFilters, parsed.messageFilters, resetFirst);
            writes.put(Keys.MessageFilters, nextFilters.enabled);
            writes.put(Keys.MessageFiltersData, COMPACT_GSON.toJson(nextFilters));
            removals.remove(Keys.MessageFilters);
            removals.remove(Keys.MessageFiltersData);
            applied++;
        } else if (resetFirst) {
            // Reset app-wide filter options & global rules, while keeping account-scoped
            // shadowBans, whitelistedChats, and chat-only rules intact!
            MessageFilterConfig.State resetFilters = new MessageFilterConfig.State();
            resetFilters.shadowBans = copyShadowBans(existingFilters.shadowBans);
            resetFilters.whitelistedChats = copyChatRefs(existingFilters.whitelistedChats);
            if (existingFilters.rules != null) {
                for (MessageFilterConfig.FilterRule r : existingFilters.rules) {
                    if (r != null && isChatOnlyRule(r)) {
                        resetFilters.rules.add(r.copy());
                    }
                }
            }
            resetFilters.normalize();
            writes.put(Keys.MessageFilters, false);
            removals.remove(Keys.MessageFilters);
            if (!resetFilters.shadowBans.isEmpty()
                    || !resetFilters.whitelistedChats.isEmpty()
                    || !resetFilters.rules.isEmpty()) {
                writes.put(Keys.MessageFiltersData, COMPACT_GSON.toJson(resetFilters));
                removals.remove(Keys.MessageFiltersData);
            } else {
                removals.add(Keys.MessageFiltersData);
            }
        }

        // Translator Provider: in Merge mode, preserve existing device API keys when imported backup has none
        if (parsed.translator != null) {
            TranslatorConfig.State nextTr = parsed.translator.copy();
            if (!resetFirst) {
                TranslatorConfig.State curTr = parseTranslatorStateFromSnapshot(cur);
                if (nextTr.deeplApiKey.isEmpty() && !curTr.deeplApiKey.isEmpty()) {
                    nextTr.deeplApiKey = curTr.deeplApiKey;
                }
            }
            nextTr.normalize();
            writes.put(Keys.Translator, nextTr.enabled);
            writes.put(Keys.TranslatorData, TranslatorConfig.serializeForStorage(nextTr));
            removals.remove(Keys.Translator);
            removals.remove(Keys.TranslatorData);
            applied++;
        }

        // AI Platform: in Merge mode, preserve existing provider & tool secrets when imported backup redacted them
        if (parsed.aiPlatform != null) {
            AiConfig.State nextAi = parsed.aiPlatform.copy();
            if (!resetFirst) {
                AiConfig.State curAi = parseAiStateFromSnapshot(cur);
                if (curAi != null) {
                    if (curAi.providers != null) {
                        for (AiProvider incomingP : nextAi.providers) {
                            if (incomingP == null) continue;
                            AiProvider match = curAi.findProviderById(incomingP.id);
                            if (match != null) {
                                if (!incomingP.hasApiKey() && match.apiKeys != null && !match.apiKeys.isEmpty()) {
                                    incomingP.apiKeys = match.apiKeys;
                                }
                                if ((incomingP.extraHeadersJson == null || incomingP.extraHeadersJson.isEmpty())
                                        && match.extraHeadersJson != null && !match.extraHeadersJson.isEmpty()) {
                                    incomingP.extraHeadersJson = match.extraHeadersJson;
                                }
                            }
                        }
                    }
                    if (curAi.toolConnectors != null) {
                        for (AiToolConnector incomingT : nextAi.toolConnectors) {
                            if (incomingT == null) continue;
                            AiToolConnector match = curAi.findToolConnectorById(incomingT.id);
                            if (match != null) {
                                if (!incomingT.hasApiKey() && match.apiKey != null && !match.apiKey.isEmpty()) {
                                    incomingT.apiKey = match.apiKey;
                                }
                                if ((incomingT.extraHeadersJson == null || incomingT.extraHeadersJson.isEmpty())
                                        && match.extraHeadersJson != null && !match.extraHeadersJson.isEmpty()) {
                                    incomingT.extraHeadersJson = match.extraHeadersJson;
                                }
                            }
                        }
                    }
                }
            }
            nextAi.normalize();
            writes.put(Keys.AiSettings, nextAi.hasAnyReadyModel());
            writes.put(Keys.AiSettingsData, AiConfig.serializeForStorage(nextAi));
            removals.remove(Keys.AiSettings);
            removals.remove(Keys.AiSettingsData);
            applied++;
        }

        return new ApplyPlan(writes, removals, applied);
    }

    /**
     * Computes an atomic Factory Reset write/remove plan that removes all portable settings while
     * strictly preserving personal account/security state ({@code shadowBans}, {@code whitelistedChats},
     * chat-only filter rules, {@code duressPinHash}, and {@code pausedAccountMask}).
     */
    public static ApplyPlan buildFactoryResetPlan(Map<String, Object> currentPrefs) {
        Map<String, Object> cur = currentPrefs != null ? currentPrefs : Collections.emptyMap();
        Map<String, Object> writes = new LinkedHashMap<>();
        Set<String> removals = new LinkedHashSet<>(getAllSettingsResetKeys());

        MessageFilterConfig.State existingFilters = parseFilterStateFromSnapshot(cur);
        MessageFilterConfig.State resetFilters = new MessageFilterConfig.State();
        resetFilters.shadowBans = copyShadowBans(existingFilters.shadowBans);
        resetFilters.whitelistedChats = copyChatRefs(existingFilters.whitelistedChats);
        if (existingFilters.rules != null) {
            for (MessageFilterConfig.FilterRule r : existingFilters.rules) {
                if (r != null && isChatOnlyRule(r)) {
                    resetFilters.rules.add(r.copy());
                }
            }
        }
        resetFilters.normalize();
        if (!resetFilters.shadowBans.isEmpty()
                || !resetFilters.whitelistedChats.isEmpty()
                || !resetFilters.rules.isEmpty()) {
            writes.put(Keys.MessageFilters, false);
            writes.put(Keys.MessageFiltersData, COMPACT_GSON.toJson(resetFilters));
            removals.remove(Keys.MessageFilters);
            removals.remove(Keys.MessageFiltersData);
        }

        preserveResetPrivacyShield(cur, writes, removals, true);
        preserveResetAutoReply(cur, writes, removals, true);
        preserveResetAutoForward(cur, writes, removals, true);
        return new ApplyPlan(writes, removals, writes.size());
    }

    private static String mergePrivacyShieldDeviceState(String incomingJson, Map<String, Object> cur) {
        Object existingRaw = cur.get(Keys.PrivacyShieldData);
        if (!(existingRaw instanceof String) || ((String) existingRaw).trim().isEmpty()) {
            return incomingJson;
        }
        PrivacyShieldConfig.State curPs = PrivacyShieldConfig.deserialize((String) existingRaw);
        PrivacyShieldConfig.State incPs = PrivacyShieldConfig.deserialize(incomingJson);
        boolean changed = false;
        if ((incPs.duressPinHash == null || incPs.duressPinHash.isEmpty())
                && curPs.duressPinHash != null && !curPs.duressPinHash.isEmpty()) {
            incPs.duressPinHash = curPs.duressPinHash;
            changed = true;
        }
        if ((incPs.pausedAccountMask & 0x0F) == 0 && (curPs.pausedAccountMask & 0x0F) != 0) {
            incPs.pausedAccountMask = curPs.pausedAccountMask;
            changed = true;
        }
        return changed ? PrivacyShieldConfig.serialize(incPs) : incomingJson;
    }

    private static String mergeAutoReplyDeviceState(String incomingJson, Map<String, Object> cur) {
        Object existingRaw = cur.get(Keys.AutoReplyData);
        if (!(existingRaw instanceof String) || ((String) existingRaw).trim().isEmpty()) {
            return incomingJson;
        }
        AutoReplyConfig.State curAr = AutoReplyConfig.deserialize((String) existingRaw);
        AutoReplyConfig.State incAr = AutoReplyConfig.deserialize(incomingJson);
        if (incAr.excludedChats.isEmpty() && !curAr.excludedChats.isEmpty()) {
            incAr.excludedChats.putAll(curAr.excludedChats);
            return AutoReplyConfig.serialize(incAr);
        }
        return incomingJson;
    }

    private static String mergeAutoForwardDeviceState(String incomingJson, Map<String, Object> cur) {
        Object existingRaw = cur.get(Keys.AutoForwardData);
        if (!(existingRaw instanceof String) || ((String) existingRaw).trim().isEmpty()) {
            return incomingJson;
        }
        AutoForwardConfig.State curAf = AutoForwardConfig.deserialize((String) existingRaw);
        AutoForwardConfig.State incAf = AutoForwardConfig.deserialize(incomingJson);
        if (incAf.rules.isEmpty() && !curAf.rules.isEmpty()) {
            for (AutoForwardConfig.Rule r : curAf.rules) {
                if (r != null) incAf.rules.add(r.copy());
            }
            return AutoForwardConfig.serialize(incAf);
        }
        return incomingJson;
    }

    private static void preserveResetPrivacyShield(
            Map<String, Object> cur,
            Map<String, Object> writes,
            Set<String> removals,
            boolean writeMasterFalse) {
        Object rawPs = cur.get(Keys.PrivacyShieldData);
        if (!(rawPs instanceof String) || ((String) rawPs).trim().isEmpty()) return;
        PrivacyShieldConfig.State curPs = PrivacyShieldConfig.deserialize((String) rawPs);
        boolean hasPin = curPs.duressPinHash != null && !curPs.duressPinHash.isEmpty();
        int pausedMask = curPs.pausedAccountMask & 0x0F;
        if (!hasPin && pausedMask == 0) return;

        PrivacyShieldConfig.State kept = new PrivacyShieldConfig.State();
        kept.enabled = false;
        kept.duressPinHash = hasPin ? curPs.duressPinHash : "";
        kept.pausedAccountMask = pausedMask;
        if (writeMasterFalse) {
            writes.put(Keys.PrivacyShield, false);
        }
        writes.put(Keys.PrivacyShieldData, PrivacyShieldConfig.serialize(kept));
        removals.remove(Keys.PrivacyShield);
        removals.remove(Keys.PrivacyShieldData);
    }

    private static void preserveResetAutoReply(
            Map<String, Object> cur,
            Map<String, Object> writes,
            Set<String> removals,
            boolean writeMasterFalse) {
        Object rawAr = cur.get(Keys.AutoReplyData);
        if (!(rawAr instanceof String) || ((String) rawAr).trim().isEmpty()) return;
        AutoReplyConfig.State curAr = AutoReplyConfig.deserialize((String) rawAr);
        if (curAr.excludedChats.isEmpty()) return;

        AutoReplyConfig.State kept = new AutoReplyConfig.State();
        kept.enabled = false;
        kept.excludedChats.putAll(curAr.excludedChats);
        if (writeMasterFalse) {
            writes.put(Keys.AutoReply, false);
        }
        writes.put(Keys.AutoReplyData, AutoReplyConfig.serialize(kept));
        removals.remove(Keys.AutoReply);
        removals.remove(Keys.AutoReplyData);
    }

    private static void preserveResetAutoForward(
            Map<String, Object> cur,
            Map<String, Object> writes,
            Set<String> removals,
            boolean writeMasterFalse) {
        Object rawAf = cur.get(Keys.AutoForwardData);
        if (!(rawAf instanceof String) || ((String) rawAf).trim().isEmpty()) return;
        AutoForwardConfig.State curAf = AutoForwardConfig.deserialize((String) rawAf);
        if (curAf.rules.isEmpty()) return;

        AutoForwardConfig.State kept = new AutoForwardConfig.State();
        kept.enabled = false;
        for (AutoForwardConfig.Rule r : curAf.rules) {
            if (r != null) kept.rules.add(r.copy());
        }
        if (writeMasterFalse) {
            writes.put(Keys.AutoForward, false);
        }
        writes.put(Keys.AutoForwardData, AutoForwardConfig.serialize(kept));
        removals.remove(Keys.AutoForward);
        removals.remove(Keys.AutoForwardData);
    }

    // =========================================================================
    // INTERNAL HELPERS
    // =========================================================================

    private static MessageFilterConfig.State parseFilterStateFromSnapshot(Map<String, Object> snap) {
        MessageFilterConfig.State state = null;
        Object rawData = snap.get(Keys.MessageFiltersData);
        if (rawData instanceof String && !((String) rawData).trim().isEmpty()) {
            try {
                state = COMPACT_GSON.fromJson((String) rawData, MessageFilterConfig.State.class);
            } catch (Throwable ignored) {}
        }
        if (state == null) {
            state = new MessageFilterConfig.State();
        }
        Object rawEnabled = snap.get(Keys.MessageFilters);
        if (rawEnabled instanceof Boolean) {
            state.enabled = (Boolean) rawEnabled;
        }
        state.normalize();
        return state;
    }

    private static TranslatorConfig.State parseTranslatorStateFromSnapshot(Map<String, Object> snap) {
        TranslatorConfig.State state = null;
        Object rawData = snap.get(Keys.TranslatorData);
        if (rawData instanceof String && !((String) rawData).trim().isEmpty()) {
            state = TranslatorConfig.parseFromStorageJson((String) rawData);
        }
        if (state == null) {
            state = new TranslatorConfig.State();
        }
        Object rawEnabled = snap.get(Keys.Translator);
        if (rawEnabled instanceof Boolean) {
            state.enabled = (Boolean) rawEnabled;
        }
        if (state.deeplApiKey != null && AiKeyStore.isProtected(state.deeplApiKey)) {
            state.deeplApiKey = "";
        }
        state.normalize();
        return state;
    }

    private static JsonObject serializePortableFilters(MessageFilterConfig.State state) {
        JsonObject obj = new JsonObject();
        obj.addProperty("enabled", state.enabled);
        obj.addProperty("display_mode", state.displayMode);
        obj.addProperty("hide_blocked_users", state.hideBlockedUsers);
        obj.addProperty("mask_chat_list_preview", state.maskChatListPreview);
        obj.addProperty("block_media_auto_download", state.blockMediaAutoDownload);
        obj.addProperty("suppress_notifications", state.suppressNotifications);
        obj.addProperty("filter_forward_source", state.filterForwardSource);
        obj.addProperty("never_filter_own_messages", state.neverFilterOwnMessages);

        JsonArray rulesArr = new JsonArray();
        if (state.rules != null) {
            for (MessageFilterConfig.FilterRule r : state.rules) {
                if (r == null || !r.isStructurallyValid()) continue;
                int catMask = r.chatScopeMask & MessageFilterConfig.SCOPE_ALL;
                // Skip chat-only rules tied strictly to personal dialog_ids so we neither leak nor broaden them
                if (catMask == MessageFilterConfig.SCOPE_NONE && r.hasIncludedChats()) {
                    continue;
                }
                JsonObject ro = new JsonObject();
                ro.addProperty("pattern", r.getEffectiveBlockPattern());
                ro.addProperty("whitelist_pattern", r.getEffectiveWhitelistPattern());
                if (r.label != null && !r.label.trim().isEmpty()) {
                    ro.addProperty("label", r.label.trim());
                }
                ro.addProperty("enabled", r.enabled);
                ro.addProperty("case_sensitive", r.caseSensitive);
                ro.addProperty("chat_scope_mask", catMask != 0 ? catMask : MessageFilterConfig.SCOPE_DEFAULT);
                ro.addProperty("type_mask", r.getEffectiveTypeMask());
                rulesArr.add(ro);
            }
        }
        obj.add("rules", rulesArr);
        return obj;
    }

    private static PortableFilterConfig parsePortableFilters(JsonObject obj) {
        boolean enabled = getBoolean(obj, "enabled", false);
        int displayMode = getInt(obj, "display_mode", MessageFilterConfig.MODE_COMPACT);
        boolean hideBlocked = getBoolean(obj, "hide_blocked_users", true);
        boolean maskChatList = getBoolean(obj, "mask_chat_list_preview", true);
        boolean blockMedia = getBoolean(obj, "block_media_auto_download", true);
        boolean suppressNotif = getBoolean(obj, "suppress_notifications", true);
        boolean filterFwd = getBoolean(obj, "filter_forward_source", true);
        boolean neverOwn = getBoolean(obj, "never_filter_own_messages", true);

        List<MessageFilterConfig.FilterRule> rules = new ArrayList<>();
        JsonElement rulesEl = obj.get("rules");
        if (rulesEl != null && rulesEl.isJsonArray()) {
            Set<String> seenKeys = new LinkedHashSet<>();
            for (JsonElement item : rulesEl.getAsJsonArray()) {
                if (item == null || !item.isJsonObject()) continue;
                JsonObject ro = item.getAsJsonObject();
                MessageFilterConfig.FilterRule r = new MessageFilterConfig.FilterRule(getString(ro, "pattern", ""));
                r.whitelistPattern = getString(ro, "whitelist_pattern", "");
                String lbl = getString(ro, "label", "");
                r.label = lbl.isEmpty() ? null : lbl;
                r.enabled = getBoolean(ro, "enabled", true);
                r.caseSensitive = getBoolean(ro, "case_sensitive", false);
                int catMask = getInt(ro, "chat_scope_mask", MessageFilterConfig.SCOPE_DEFAULT) & MessageFilterConfig.SCOPE_ALL;
                r.chatScopeMask = catMask != 0 ? catMask : MessageFilterConfig.SCOPE_DEFAULT;
                r.typeMask = getInt(ro, "type_mask", MessageFilterConfig.TYPE_MASK_ANY);
                r.includedChats = new ArrayList<>();
                r.excludedChats = new ArrayList<>();
                r.ensureDefaults();
                if (!r.isStructurallyValid()) continue;
                if (!seenKeys.add(r.dedupKey())) continue;
                rules.add(r);
                if (rules.size() >= MessageFilterConfig.MAX_RULES) break;
            }
        }
        return new PortableFilterConfig(
                enabled, displayMode, hideBlocked, maskChatList,
                blockMedia, suppressNotif, filterFwd, neverOwn, rules);
    }

    private static MessageFilterConfig.State buildMergedFilterState(
            MessageFilterConfig.State existing,
            PortableFilterConfig incoming,
            boolean resetFirst) {
        MessageFilterConfig.State next = new MessageFilterConfig.State();
        next.enabled = incoming.enabled;
        next.displayMode = incoming.displayMode;
        next.hideBlockedUsers = incoming.hideBlockedUsers;
        next.maskChatListPreview = incoming.maskChatListPreview;
        next.blockMediaAutoDownload = incoming.blockMediaAutoDownload;
        next.suppressNotifications = incoming.suppressNotifications;
        next.filterForwardSource = incoming.filterForwardSource;
        next.neverFilterOwnMessages = incoming.neverFilterOwnMessages;

        // Strictly preserve account-scoped personal lists in BOTH Merge and Reset & Apply
        next.shadowBans = copyShadowBans(existing.shadowBans);
        next.whitelistedChats = copyChatRefs(existing.whitelistedChats);

        Set<String> seenRuleKeys = new LinkedHashSet<>();
        if (existing.rules != null) {
            for (MessageFilterConfig.FilterRule r : existing.rules) {
                if (r == null) continue;
                // In Reset & Apply mode, preserve account-scoped chat-only rules untouched
                if (resetFirst && !isChatOnlyRule(r)) continue;
                MessageFilterConfig.FilterRule c = r.copy();
                c.ensureDefaults();
                if (!c.isStructurallyValid()) continue;
                if (seenRuleKeys.add(c.dedupKey())) {
                    next.rules.add(c);
                }
            }
        }
        for (MessageFilterConfig.FilterRule r : incoming.rules) {
            if (r == null) continue;
            MessageFilterConfig.FilterRule c = r.copy();
            c.ensureDefaults();
            if (!c.isStructurallyValid()) continue;
            if (seenRuleKeys.add(c.dedupKey()) && next.rules.size() < MessageFilterConfig.MAX_RULES) {
                next.rules.add(c);
            }
        }
        next.normalize();
        return next;
    }

    private static JsonObject serializePortableTranslator(TranslatorConfig.State state, boolean includeApiKeys) {
        JsonObject obj = new JsonObject();
        obj.addProperty("schema_version", TranslatorConfig.SCHEMA_VERSION);
        obj.addProperty("enabled", state.enabled);
        obj.addProperty("provider", state.provider);
        obj.addProperty("auto_fallback", state.autoFallback);
        obj.addProperty("target_lang_override", state.targetLangOverride);
        obj.addProperty("outgoing_target_lang", state.outgoingTargetLang);
        obj.addProperty("deepl_custom_url", state.deeplCustomUrl);
        obj.addProperty("ai_prompt", state.aiPrompt);
        obj.addProperty("bilingual_mode", state.bilingualMode);
        obj.addProperty("bilingual_style", state.bilingualStyle);
        obj.addProperty("always_show_translate", state.alwaysShowTranslate);
        obj.addProperty("context_window", state.contextWindow);
        obj.addProperty("force_global_translate", state.forceGlobalTranslate);
        obj.addProperty("show_compose_translate_button", state.showComposeTranslateButton);
        obj.addProperty("bubble_translate_enabled", state.bubbleTranslateEnabled);
        obj.addProperty("bubble_translate_outgoing", state.bubbleTranslateOutgoing);
        obj.addProperty("bubble_translate_hold_ms", state.bubbleTranslateHoldMs);
        if (includeApiKeys) {
            if (!state.deeplApiKey.isEmpty()) {
                obj.addProperty("deepl_api_key", state.deeplApiKey);
            }
        }
        return obj;
    }

    private static TranslatorConfig.State parsePortableTranslator(JsonObject obj) {
        TranslatorConfig.State s = new TranslatorConfig.State();
        s.enabled = getBoolean(obj, "enabled", false);
        s.provider = getString(obj, "provider", TranslatorConfig.PROVIDER_GOOGLE);
        s.autoFallback = getBoolean(obj, "auto_fallback", true);
        s.targetLangOverride = getString(obj, "target_lang_override", "");
        s.outgoingTargetLang = getString(obj, "outgoing_target_lang", "");
        s.deeplCustomUrl = getString(obj, "deepl_custom_url", "");
        s.aiPrompt = getString(obj, "ai_prompt", "");
        s.bilingualMode = getBoolean(obj, "bilingual_mode", false);
        s.bilingualStyle = getString(obj, "bilingual_style", TranslatorConfig.BILINGUAL_STYLE_PLAIN);
        s.alwaysShowTranslate = getBoolean(obj, "always_show_translate", false);
        s.contextWindow = getInt(obj, "context_window", 5);
        s.forceGlobalTranslate = getBoolean(obj, "force_global_translate", false);
        s.showComposeTranslateButton = getBoolean(obj, "show_compose_translate_button", false);
        s.bubbleTranslateEnabled = getBoolean(obj, "bubble_translate_enabled", false);
        s.bubbleTranslateOutgoing = getBoolean(obj, "bubble_translate_outgoing", false);
        s.bubbleTranslateHoldMs = getInt(obj, "bubble_translate_hold_ms", 450);
        s.deeplApiKey = getString(obj, "deepl_api_key", "");
        s.normalize();
        return s;
    }

    private static AiConfig.State parseAiStateFromSnapshot(Map<String, Object> snap) {
        Object rawData = snap.get(Keys.AiSettingsData);
        if (rawData instanceof String && !((String) rawData).trim().isEmpty()) {
            return AiConfig.parseFromStorageJson((String) rawData);
        }
        return null;
    }

    private static boolean hasAnyAiSecrets(AiConfig.State state) {
        if (state == null) return false;
        if (state.hasAnyApiKey()) return true;
        if (state.providers != null) {
            for (AiProvider p : state.providers) {
                if (p != null && p.extraHeadersJson != null && !p.extraHeadersJson.trim().isEmpty()) {
                    return true;
                }
            }
        }
        if (state.toolConnectors != null) {
            for (AiToolConnector tc : state.toolConnectors) {
                if (tc != null && tc.extraHeadersJson != null && !tc.extraHeadersJson.trim().isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static JsonObject serializePortableAiPlatform(AiConfig.State state, boolean includeApiKeys) {
        AiConfig.State clean = state.copy();
        clean.normalize();
        if (!includeApiKeys) {
            for (AiProvider p : clean.providers) {
                p.apiKeys = "";
                p.extraHeadersJson = "";
            }
            for (AiToolConnector tc : clean.toolConnectors) {
                tc.apiKey = "";
                tc.extraHeadersJson = "";
            }
        }
        JsonElement el = COMPACT_GSON.toJsonTree(clean);
        return el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
    }

    private static AiConfig.State parsePortableAiPlatform(JsonObject obj) {
        try {
            AiConfig.State s = obj != null ? COMPACT_GSON.fromJson(obj, AiConfig.State.class) : null;
            if (s != null) {
                s.normalize();
            }
            return s;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isChatOnlyRule(MessageFilterConfig.FilterRule r) {
        return r != null
                && (r.chatScopeMask & MessageFilterConfig.SCOPE_ALL) == MessageFilterConfig.SCOPE_NONE
                && r.hasIncludedChats();
    }

    private static List<MessageFilterConfig.ShadowBanEntry> copyShadowBans(
            List<MessageFilterConfig.ShadowBanEntry> src) {
        List<MessageFilterConfig.ShadowBanEntry> out = new ArrayList<>();
        if (src != null) {
            for (MessageFilterConfig.ShadowBanEntry b : src) {
                if (b != null) out.add(b.copy());
            }
        }
        return out;
    }

    private static List<MessageFilterConfig.ChatRef> copyChatRefs(
            List<MessageFilterConfig.ChatRef> src) {
        List<MessageFilterConfig.ChatRef> out = new ArrayList<>();
        if (src != null) {
            for (MessageFilterConfig.ChatRef c : src) {
                if (c != null) out.add(c.copy());
            }
        }
        return out;
    }

    private static void incrementCount(Map<String, Integer> map, String key) {
        Integer prev = map.get(key);
        map.put(key, prev == null ? 1 : prev + 1);
    }

    private static String stripUtf8Bom(String s) {
        return (!s.isEmpty() && s.charAt(0) == '\uFEFF') ? s.substring(1) : s;
    }

    private static String getString(JsonObject obj, String key, String def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return def;
        try {
            return el.getAsString();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int getInt(JsonObject obj, String key, int def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) return def;
        try {
            return el.getAsInt();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static long getLong(JsonObject obj, String key, long def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) return def;
        try {
            return el.getAsLong();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean def) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isBoolean()) return def;
        try {
            return el.getAsBoolean();
        } catch (Throwable ignored) {
            return def;
        }
    }
}
