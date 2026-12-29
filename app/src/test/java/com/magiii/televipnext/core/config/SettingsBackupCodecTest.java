package com.magiii.televipnext.core.config;

import com.google.gson.Gson;
import com.magiii.televipnext.features.chats.ChatComposerConfig;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.system.QuietContactsNag;
import com.magiii.televipnext.features.system.TelePremium;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SettingsBackupCodecTest {

    private static final Gson GSON = new Gson();

    @Test
    public void exportRoundTripPreservesAllPortableTypesAndExcludesAccountStateAndCaches() {
        Map<String, Object> prefs = new LinkedHashMap<>();

        // Portable app-wide settings across all types (boolean, int, String)
        prefs.put(Keys.HideSeenPrivateChat, true);
        prefs.put(Keys.HideSeenGroups, true);
        prefs.put(Keys.HideTypingText, true);
        prefs.put(Keys.HideTypingRecording, true);
        prefs.put(Keys.HideTypingMedia, false);
        prefs.put(Keys.GhostQuickToggle, true);
        prefs.put(Keys.GhostChatIndicator, false);
        prefs.put(Keys.HidePhone + "Int", 2);
        prefs.put(Keys.CleanLinks, true);
        prefs.put(Keys.CleanLinksData, "{\"enabled\":true,\"cleanIncomingOpen\":true,\"cleanOutgoingSend\":true,\"cleanClipboardCopy\":false,\"safeLinkPreview\":true}");
        prefs.put(Keys.ShowDeletedPrivate, true);
        prefs.put("showDeletedBadgePartsMask", 7);
        prefs.put("showDeletedColorPresetInt", 2);
        prefs.put(Keys.ProxyScraper, true);
        prefs.put(Keys.ProxyScraperMaxCount, 50);
        prefs.put(Keys.ProxyScraperChannels, "ProxyMTProto,FastProxies");
        prefs.put(Keys.DesignEngineData, "{\"material\":\"frosted_glass\",\"atmospherePackId\":\"vietnam_non_la\"}");
        prefs.put(Keys.Language, "vi");
        prefs.put("LiquidGlassOpacityInt", 55);
        prefs.put("LiquidGlassBlurInt", 70);
        prefs.put("LiquidGlassRimInt", 55);
        prefs.put("LiquidGlassExpandAll", true);
        prefs.put("LiquidGlassHeaderStyleInt", 2);
        prefs.put(Keys.UnlimitedPinnedChats, true);
        prefs.put(Keys.CustomDefaultFolder, true);
        prefs.put(Keys.CopyAttrPrefix, 1);
        prefs.put(Keys.CopyAttrServerFastForward, true);
        prefs.put(Keys.ConfirmSending, true);
        prefs.put(Keys.ConfirmSendSticker, true);
        prefs.put(Keys.ConfirmSendGif, false);
        prefs.put(Keys.ConfirmSendVoice, true);
        prefs.put(Keys.ConfirmSendRoundVideo, true);
        prefs.put(Keys.ConfirmSendCall, false);
        prefs.put(Keys.ConfirmSendBotCommand, true);
        prefs.put(Keys.AutoSplit, true);
        prefs.put(Keys.AutoSplitData, "{\"enabled\":true,\"maxChunkLength\":3000,\"replyFirstChunkOnly\":true,\"silentFollowUpChunks\":true,\"chunkDelayMs\":500}");
        prefs.put(Keys.StoragePath, true);
        prefs.put(Keys.StoragePathData, "{\"enabled\":true,\"mediaMode\":1,\"customMediaPath\":\"\",\"createNoMediaFile\":true,\"smartSaveEnabled\":true,\"saveBaseFolder\":\"TeleVip\",\"organizeByChat\":true,\"saveAllToDownloads\":false}");

        // Account-scoped state (MUST BE EXCLUDED -> belongs in Vault)
        prefs.put("LocalPinnedDialogIds_0", "-100111,-100222");
        prefs.put("LocalPinnedDialogIds_1", "999888");
        prefs.put("LocalAllChatsIndex_0", 2);
        prefs.put("showDeletedExcludedChats", "-100333\tPrivate Group");
        prefs.put("ghostPerChatOverrides", "[{\"id\":123,\"m\":1,\"t\":\"Secret Ghost Friend\"}]");
        prefs.put(Keys.HiddenChats, true);
        prefs.put("vault_state_json", "{\"pinHash\":\"SECRET_PIN_HASH\",\"hiddenDialogs\":{\"0\":[777666555]}}");

        // Runtime / HTTP caches & one-time gates (MUST BE EXCLUDED)
        prefs.put(Keys.ProxyScraperPeerCache, "123:proxymtproto=999:888");
        prefs.put("ContributorsEtag", "\"abc\"");
        prefs.put("UpdateCacheJson", "{}");
        prefs.put("WelcomeJoinDismissed", true);
        prefs.put("UnknownRandomPref", "should_not_export");

        // Message Filters with BOTH generic rule AND personal data (shadowBans, whitelistedChats, chat-only rule)
        MessageFilterConfig.State fState = new MessageFilterConfig.State();
        fState.enabled = true;
        fState.displayMode = MessageFilterConfig.MODE_BLUR;

        MessageFilterConfig.FilterRule globalRule = new MessageFilterConfig.FilterRule("#ad|#promo");
        globalRule.label = "Ads";
        globalRule.chatScopeMask = MessageFilterConfig.SCOPE_CHANNELS | MessageFilterConfig.SCOPE_GROUPS;
        globalRule.addExcludedChat(-100999L, "My Secret Group");
        fState.rules.add(globalRule);

        MessageFilterConfig.FilterRule chatOnlyRule = new MessageFilterConfig.FilterRule("secret_keyword");
        chatOnlyRule.chatScopeMask = MessageFilterConfig.SCOPE_NONE;
        chatOnlyRule.addIncludedChat(-100888L, "Personal Chat");
        fState.rules.add(chatOnlyRule);

        fState.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(555111L, "troll_user", "Troll"));
        fState.whitelistedChats.add(new MessageFilterConfig.ChatRef(-100777L, "Family Chat"));

        prefs.put(Keys.MessageFilters, true);
        prefs.put(Keys.MessageFiltersData, GSON.toJson(fState));

        // Translator with sensitive API key
        TranslatorConfig.State tr = new TranslatorConfig.State();
        tr.enabled = true;
        tr.provider = TranslatorConfig.PROVIDER_AI;
        tr.targetLangOverride = "vi";
        tr.outgoingTargetLang = "ja";
        tr.deeplApiKey = "deepl-super-secret-key:fx";
        prefs.put(Keys.Translator, true);
        prefs.put(Keys.TranslatorData, GSON.toJson(tr));

        assertTrue(SettingsBackupCodec.hasStoredApiKeys(prefs));

        // Export with default includeApiKeys = false
        SettingsBackupCodec.ExportOutcome safeExport =
                SettingsBackupCodec.exportToJson(prefs, "1.2.3", false);

        assertFalse(safeExport.includesApiKeys);
        assertEquals(1, safeExport.filterRuleCount);

        // Verify zero leakage of account state, caches, private chat names, or API keys in raw JSON
        assertFalse(safeExport.json.contains("LocalPinnedDialogIds"));
        assertFalse(safeExport.json.contains("LocalAllChatsIndex"));
        assertFalse(safeExport.json.contains("showDeletedExcludedChats"));
        assertFalse(safeExport.json.contains("ghostPerChatOverrides"));
        assertFalse(safeExport.json.contains("Secret Ghost Friend"));
        assertFalse(safeExport.json.contains("SECRET_PIN_HASH"));
        assertFalse(safeExport.json.contains("777666555"));
        assertFalse(safeExport.json.contains(Keys.HiddenChats));
        assertFalse(safeExport.json.contains("Private Group"));
        assertFalse(safeExport.json.contains("ProxyScraperPeerCache"));
        assertFalse(safeExport.json.contains("WelcomeJoinDismissed"));
        assertFalse(safeExport.json.contains("UnknownRandomPref"));
        assertFalse(safeExport.json.contains("troll_user"));
        assertFalse(safeExport.json.contains("Family Chat"));
        assertFalse(safeExport.json.contains("My Secret Group"));
        assertFalse(safeExport.json.contains("Personal Chat"));
        assertFalse(safeExport.json.contains("secret_keyword"));
        assertFalse(safeExport.json.contains("deepl-super-secret-key:fx"));

        // Parse back and verify all portable values intact
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(safeExport.json);
        assertTrue(parsed.validFormat);
        assertFalse(parsed.isVaultBackup);
        assertFalse(parsed.unsupportedVersion);
        assertFalse(parsed.hasApiKeys);
        assertEquals("1.2.3", parsed.appVersion);
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.HideSeenPrivateChat));
        assertEquals(2, parsed.flatSettings.get(Keys.HidePhone + "Int"));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.CleanLinks));
        assertTrue(String.valueOf(parsed.flatSettings.get(Keys.CleanLinksData)).contains("\"safeLinkPreview\":true"));
        assertEquals("ProxyMTProto,FastProxies", parsed.flatSettings.get(Keys.ProxyScraperChannels));
        assertEquals("vi", parsed.flatSettings.get(Keys.Language));
        assertEquals(55, parsed.flatSettings.get("LiquidGlassOpacityInt"));
        assertEquals(70, parsed.flatSettings.get("LiquidGlassBlurInt"));
        assertEquals(55, parsed.flatSettings.get("LiquidGlassRimInt"));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get("LiquidGlassExpandAll"));
        assertEquals(2, parsed.flatSettings.get("LiquidGlassHeaderStyleInt"));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.CopyAttrServerFastForward));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ConfirmSending));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ConfirmSendSticker));
        assertEquals(Boolean.FALSE, parsed.flatSettings.get(Keys.ConfirmSendGif));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ConfirmSendVoice));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ConfirmSendRoundVideo));
        assertEquals(Boolean.FALSE, parsed.flatSettings.get(Keys.ConfirmSendCall));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ConfirmSendBotCommand));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.AutoSplit));
        assertTrue(String.valueOf(parsed.flatSettings.get(Keys.AutoSplitData)).contains("\"maxChunkLength\":3000"));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.StoragePath));
        assertTrue(String.valueOf(parsed.flatSettings.get(Keys.StoragePathData)).contains("\"saveBaseFolder\":\"TeleVip\""));

        assertNotNull(parsed.messageFilters);
        assertTrue(parsed.messageFilters.enabled);
        assertEquals(MessageFilterConfig.MODE_BLUR, parsed.messageFilters.displayMode);
        assertEquals(1, parsed.messageFilters.rules.size());
        assertEquals("#ad|#promo", parsed.messageFilters.rules.get(0).pattern);
        assertTrue(parsed.messageFilters.rules.get(0).excludedChats.isEmpty());

        assertNotNull(parsed.translator);
        assertTrue(parsed.translator.enabled);
        assertEquals(TranslatorConfig.PROVIDER_AI, parsed.translator.provider);
        assertEquals("vi", parsed.translator.targetLangOverride);
        assertEquals("ja", parsed.translator.outgoingTargetLang);
        assertEquals("", parsed.translator.deeplApiKey);

        // Export with includeApiKeys = true preserves keys & marks hasApiKeys
        SettingsBackupCodec.ExportOutcome withKeys =
                SettingsBackupCodec.exportToJson(prefs, "1.2.3", true);
        assertTrue(withKeys.includesApiKeys);
        SettingsBackupCodec.ParseResult parsedWithKeys = SettingsBackupCodec.parseFromJson(withKeys.json);
        assertTrue(parsedWithKeys.validFormat);
        assertTrue(parsedWithKeys.hasApiKeys);
        assertEquals("deepl-super-secret-key:fx", parsedWithKeys.translator.deeplApiKey);
    }

    @Test
    public void mergeModePreservesExistingApiKeysAndAccountScopedFilterLists() {
        // Existing device state has personal API key + shadowBan + whitelistedChat + existing rule
        Map<String, Object> existingPrefs = new LinkedHashMap<>();
        existingPrefs.put(Keys.HideTyping, true);
        existingPrefs.put("LocalPinnedDialogIds_0", "-100111");

        MessageFilterConfig.State curFilter = new MessageFilterConfig.State();
        curFilter.enabled = true;
        curFilter.rules.add(new MessageFilterConfig.FilterRule("existing_spam"));
        curFilter.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(777L, "badguy", "Bad Guy"));
        curFilter.whitelistedChats.add(new MessageFilterConfig.ChatRef(-100500L, "Home"));
        existingPrefs.put(Keys.MessageFilters, true);
        existingPrefs.put(Keys.MessageFiltersData, GSON.toJson(curFilter));

        TranslatorConfig.State curTr = new TranslatorConfig.State();
        curTr.enabled = true;
        curTr.provider = TranslatorConfig.PROVIDER_DEEPL;
        curTr.deeplApiKey = "deepl-my-existing-key:fx";
        existingPrefs.put(Keys.Translator, true);
        existingPrefs.put(Keys.TranslatorData, GSON.toJson(curTr));

        // Incoming sanitized shareable config (no API keys, adds new filter rule, changes language)
        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.Language, "en");
        MessageFilterConfig.State incFilter = new MessageFilterConfig.State();
        incFilter.enabled = true;
        incFilter.rules.add(new MessageFilterConfig.FilterRule("new_promo"));
        src.put(Keys.MessageFilters, true);
        src.put(Keys.MessageFiltersData, GSON.toJson(incFilter));

        TranslatorConfig.State incTr = new TranslatorConfig.State();
        incTr.enabled = true;
        incTr.provider = TranslatorConfig.PROVIDER_GOOGLE;
        incTr.targetLangOverride = "en";
        src.put(Keys.Translator, true);
        src.put(Keys.TranslatorData, GSON.toJson(incTr));

        String json = SettingsBackupCodec.exportToJson(src, "1.0", false).json;
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(json);

        SettingsBackupCodec.ApplyPlan mergePlan =
                SettingsBackupCodec.buildApplyPlan(parsed, existingPrefs, false);

        // Merge does not remove unspecified keys or account state
        assertTrue(mergePlan.keysToRemove.isEmpty());
        assertEquals("en", mergePlan.valuesToWrite.get(Keys.Language));

        // Existing API key preserved because imported JSON had empty API key
        TranslatorConfig.State mergedTr = GSON.fromJson(
                (String) mergePlan.valuesToWrite.get(Keys.TranslatorData),
                TranslatorConfig.State.class);
        assertEquals(TranslatorConfig.PROVIDER_GOOGLE, mergedTr.provider);
        assertEquals("deepl-my-existing-key:fx", mergedTr.deeplApiKey);

        // Existing rule + incoming rule merged, AND shadowBans + whitelistedChats preserved
        MessageFilterConfig.State mergedFilter = GSON.fromJson(
                (String) mergePlan.valuesToWrite.get(Keys.MessageFiltersData),
                MessageFilterConfig.State.class);
        assertEquals(2, mergedFilter.rules.size());
        assertEquals(1, mergedFilter.shadowBans.size());
        assertEquals(777L, mergedFilter.shadowBans.get(0).peerId);
        assertEquals(1, mergedFilter.whitelistedChats.size());
        assertEquals(-100500L, mergedFilter.whitelistedChats.get(0).id);
    }

    @Test
    public void resetAndApplyClearsAppSettingsWithoutTouchingVaultAccountState() {
        Map<String, Object> existingPrefs = new LinkedHashMap<>();
        existingPrefs.put(Keys.HideTypingText, true);
        existingPrefs.put(Keys.HidePhone + "Int", 2);
        existingPrefs.put("LocalPinnedDialogIds_0", "-100111");
        existingPrefs.put("LocalAllChatsIndex_0", 2);
        existingPrefs.put("showDeletedExcludedChats", "-100222\tVIP");
        existingPrefs.put("WelcomeJoinDismissed", true);

        MessageFilterConfig.State curFilter = new MessageFilterConfig.State();
        curFilter.enabled = true;
        curFilter.rules.add(new MessageFilterConfig.FilterRule("old_rule"));
        curFilter.shadowBans.add(new MessageFilterConfig.ShadowBanEntry(321L, "spammer", "Spam"));
        curFilter.whitelistedChats.add(new MessageFilterConfig.ChatRef(-100999L, "Keep Me"));
        existingPrefs.put(Keys.MessageFilters, true);
        existingPrefs.put(Keys.MessageFiltersData, GSON.toJson(curFilter));

        // Minimal incoming backup (only sets DesignEngineData, no filters section, no translator section)
        String minimalJson = SettingsBackupCodec.exportToJson(
                Collections.singletonMap(Keys.DesignEngineData, "{\"material\":\"clean_2\",\"accentColor\":\"aurora\"}"), "1.0", false).json;
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(minimalJson);

        SettingsBackupCodec.ApplyPlan resetPlan =
                SettingsBackupCodec.buildApplyPlan(parsed, existingPrefs, true);

        // Clears allowlisted keys not present in backup
        assertTrue(resetPlan.keysToRemove.contains(Keys.HideTypingText));
        assertTrue(resetPlan.keysToRemove.contains(Keys.HidePhone + "Int"));
        assertTrue(resetPlan.keysToRemove.contains(Keys.HideStoriesChatList));
        assertTrue(resetPlan.keysToRemove.contains(Keys.TranslatorData));
        // Reset & Apply clears the same UI-time keys as Factory Reset, so a
        // previously hidden module entry cannot survive the reset.
        assertTrue(resetPlan.keysToRemove.contains(Keys.HideModuleEntry));
        assertTrue(resetPlan.keysToRemove.contains(Keys.HideFloatingButtons));
        assertTrue(resetPlan.keysToRemove.contains(Keys.MediaSaving));
        assertFalse(resetPlan.keysToRemove.contains(Keys.MessageFilters));
        assertFalse(resetPlan.keysToRemove.contains(Keys.MessageFiltersData));
        // Imported key is written, NOT removed
        assertFalse(resetPlan.keysToRemove.contains(Keys.DesignEngineData));
        assertEquals("{\"material\":\"clean_2\",\"accentColor\":\"aurora\"}", resetPlan.valuesToWrite.get(Keys.DesignEngineData));

        // NEVER touches account-scoped keys or runtime gates
        assertFalse(resetPlan.keysToRemove.contains("LocalPinnedDialogIds_0"));
        assertFalse(resetPlan.keysToRemove.contains("LocalAllChatsIndex_0"));
        assertFalse(resetPlan.keysToRemove.contains("showDeletedExcludedChats"));
        assertFalse(resetPlan.keysToRemove.contains("WelcomeJoinDismissed"));

        // Resets filter enabled/rules to defaults while STILL preserving shadowBans & whitelistedChats!
        assertEquals(Boolean.FALSE, resetPlan.valuesToWrite.get(Keys.MessageFilters));
        MessageFilterConfig.State afterResetFilter = GSON.fromJson(
                (String) resetPlan.valuesToWrite.get(Keys.MessageFiltersData),
                MessageFilterConfig.State.class);
        assertTrue(afterResetFilter.rules.isEmpty());
        assertEquals(1, afterResetFilter.shadowBans.size());
        assertEquals(321L, afterResetFilter.shadowBans.get(0).peerId);
        assertEquals(1, afterResetFilter.whitelistedChats.size());
        assertEquals(-100999L, afterResetFilter.whitelistedChats.get(0).id);
    }

    @Test
    public void rejectsVaultBackupsUnsupportedVersionsAndMalformedInput() {
        String vaultJson = "{\"format\":\"televipnext_vault\",\"version\":1,\"modules\":{}}";
        SettingsBackupCodec.ParseResult vaultRes = SettingsBackupCodec.parseFromJson(vaultJson);
        assertFalse(vaultRes.validFormat);
        assertTrue(vaultRes.isVaultBackup);
        assertFalse(vaultRes.unsupportedVersion);

        String futureJson = "{\"format\":\"televipnext_settings\",\"version\":99,\"settings\":{}}";
        SettingsBackupCodec.ParseResult futureRes = SettingsBackupCodec.parseFromJson(futureJson);
        assertFalse(futureRes.validFormat);
        assertFalse(futureRes.isVaultBackup);
        assertTrue(futureRes.unsupportedVersion);

        assertFalse(SettingsBackupCodec.parseFromJson(null).validFormat);
        assertFalse(SettingsBackupCodec.parseFromJson("").validFormat);
        assertFalse(SettingsBackupCodec.parseFromJson("not json").validFormat);
        assertFalse(SettingsBackupCodec.parseFromJson("[]").validFormat);
        assertFalse(SettingsBackupCodec.parseFromJson("{\"format\":\"other\",\"version\":1}").validFormat);

        // UTF-8 BOM handled cleanly + wrong value types skipped gracefully without failing parse
        String withBom = "\uFEFF{\"format\":\"televipnext_settings\",\"version\":1,"
                + "\"settings\":{\"HideTypingText\":true,\"ProxyScraperMaxCount\":\"not_an_int\",\"UnknownKey\":123}}";
        SettingsBackupCodec.ParseResult bomRes = SettingsBackupCodec.parseFromJson(withBom);
        assertTrue(bomRes.validFormat);
        assertEquals(1, bomRes.flatSettings.size());
        assertEquals(Boolean.TRUE, bomRes.flatSettings.get(Keys.HideTypingText));
        assertNull(bomRes.flatSettings.get(Keys.ProxyScraperMaxCount));
    }

    @Test
    public void resetAndApplyPreservesAccountScopedChatOnlyFilterRules() {
        MessageFilterConfig.State curFilters = new MessageFilterConfig.State();
        curFilters.enabled = true;

        MessageFilterConfig.FilterRule globalRule = new MessageFilterConfig.FilterRule("global_spam");
        globalRule.chatScopeMask = MessageFilterConfig.SCOPE_GROUPS;
        curFilters.rules.add(globalRule);

        MessageFilterConfig.FilterRule chatOnlyRule = new MessageFilterConfig.FilterRule("personal_rule");
        chatOnlyRule.chatScopeMask = MessageFilterConfig.SCOPE_NONE;
        chatOnlyRule.includedChats.add(new MessageFilterConfig.ChatRef(-100555L, "My Chat"));
        curFilters.rules.add(chatOnlyRule);

        Map<String, Object> curPrefs = new LinkedHashMap<>();
        curPrefs.put(Keys.MessageFilters, true);
        curPrefs.put(Keys.MessageFiltersData, GSON.toJson(curFilters));

        SettingsBackupCodec.ParseResult incoming = SettingsBackupCodec.parseFromJson(
                "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{\"HideTyping\":true}}");
        assertTrue(incoming.validFormat);

        SettingsBackupCodec.ApplyPlan plan = SettingsBackupCodec.buildApplyPlan(incoming, curPrefs, true);
        MessageFilterConfig.State after = GSON.fromJson(
                (String) plan.valuesToWrite.get(Keys.MessageFiltersData),
                MessageFilterConfig.State.class);
        assertEquals(1, after.rules.size());
        assertEquals("personal_rule", after.rules.get(0).pattern);
        assertEquals(1, after.rules.get(0).includedChats.size());
        assertEquals(-100555L, after.rules.get(0).includedChats.get(0).id);
    }

    @Test
    public void ghostNewPrivacyTogglesExportWhileReadTimeHistoryAndPauseTimerStayExcluded() {
        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.MarkReadOnReaction, true);
        src.put(Keys.ShowOutgoingReadTime, true);
        src.put("ghostMasterPauseUntilMs", 1_800_000_000_000L);
        src.put("ghost_outbox_read_v1_0", "12345:500:499,500,1700000100,1");

        String exportedJson = SettingsBackupCodec.exportToJson(src, "1.5.2", false).json;
        assertFalse(exportedJson.contains("ghostMasterPauseUntilMs"));
        assertFalse(exportedJson.contains("ghost_outbox_read_v1_0"));

        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(exportedJson);
        assertTrue(parsed.validFormat);
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.MarkReadOnReaction));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ShowOutgoingReadTime));
    }

    @Test
    public void exportsNewlyAllowlistedKeysStripsDuressPinAndPersonalChatsEvenWithKeys() {
        PrivacyShieldConfig.State ps = new PrivacyShieldConfig.State();
        ps.enabled = true;
        ps.disableAnalytics = true;
        ps.duressPinHash = "deadbeef_secret_hash_1234";
        ps.pausedAccountMask = 0x05;

        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.PrivacyShield, true);
        src.put(Keys.PrivacyShieldData, PrivacyShieldConfig.serialize(ps));
        src.put(Keys.AutoForward, true);
        src.put(Keys.AutoForwardData, "{\"enabled\":true,\"rules\":[{\"id\":\"r1\",\"sourceDialogId\":-100111,\"sourceTitle\":\"Private Src\",\"targetDialogId\":-100222,\"targetTitle\":\"Private Dst\"}]}");
        src.put(Keys.ClearUrlsCustomRules, "{\"rules\":[\"utm_test\"]}");
        src.put(Keys.TranslatorOutgoingData, "{\"12345\":{\"auto\":true,\"lang\":\"es\"}}");
        src.put(Keys.AutoReply, true);
        src.put(Keys.AutoReplyData, "{\"enabled\":true,\"replyText\":\"AFK\",\"excludedChats\":[{\"id\":999,\"title\":\"Boss\"}]}");

        // 1. Default sanitized export excludes runtime/per-chat personal state AND strips duressPinHash/pausedAccountMask/personal chat rules
        SettingsBackupCodec.ExportOutcome safe = SettingsBackupCodec.exportToJson(src, "2.0.0", false);
        assertFalse(safe.json.contains("deadbeef_secret_hash_1234"));
        assertFalse(safe.json.contains(Keys.TranslatorOutgoingData));
        assertFalse(safe.json.contains("Private Src"));
        assertFalse(safe.json.contains("Boss"));
        SettingsBackupCodec.ParseResult parsedSafe = SettingsBackupCodec.parseFromJson(safe.json);
        assertTrue(parsedSafe.validFormat);
        assertEquals(Boolean.TRUE, parsedSafe.flatSettings.get(Keys.AutoForward));
        assertEquals("{\"enabled\":true,\"rules\":[]}", parsedSafe.flatSettings.get(Keys.AutoForwardData));
        assertEquals("{\"rules\":[\"utm_test\"]}", parsedSafe.flatSettings.get(Keys.ClearUrlsCustomRules));
        assertNull(parsedSafe.flatSettings.get(Keys.TranslatorOutgoingData));
        assertEquals(Boolean.TRUE, parsedSafe.flatSettings.get(Keys.AutoReply));

        PrivacyShieldConfig.State exportedSafePs = GSON.fromJson(
                (String) parsedSafe.flatSettings.get(Keys.PrivacyShieldData),
                PrivacyShieldConfig.State.class);
        assertEquals("", exportedSafePs.duressPinHash);
        assertEquals(0, exportedSafePs.pausedAccountMask);

        // 2. Merge apply plan preserves device's existing duressPinHash & pausedAccountMask
        SettingsBackupCodec.ApplyPlan mergePlan = SettingsBackupCodec.buildApplyPlan(parsedSafe, src, false);
        PrivacyShieldConfig.State mergedPs = GSON.fromJson(
                (String) mergePlan.valuesToWrite.get(Keys.PrivacyShieldData),
                PrivacyShieldConfig.State.class);
        assertEquals("deadbeef_secret_hash_1234", mergedPs.duressPinHash);
        assertEquals(0x05, mergedPs.pausedAccountMask);

        // 3. Export with includeApiKeys = true STILL strips duressPinHash & pausedAccountMask
        SettingsBackupCodec.ExportOutcome withSecrets = SettingsBackupCodec.exportToJson(src, "2.0.0", true);
        assertFalse(withSecrets.json.contains("deadbeef_secret_hash_1234"));
        assertFalse(withSecrets.json.contains("Private Src"));
        assertFalse(withSecrets.json.contains("Boss"));

        // 4. Factory reset plan preserves duressPinHash & pausedAccountMask while resetting portable toggles
        SettingsBackupCodec.ApplyPlan resetPlan = SettingsBackupCodec.buildFactoryResetPlan(src);
        PrivacyShieldConfig.State resetPs = PrivacyShieldConfig.deserialize(
                (String) resetPlan.valuesToWrite.get(Keys.PrivacyShieldData));
        assertFalse(resetPs.enabled);
        assertEquals("deadbeef_secret_hash_1234", resetPs.duressPinHash);
        assertEquals(0x05, resetPs.pausedAccountMask);

        // 5. All reset keys including runtime/login/ghost pause keys are covered by factory reset
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.AutoForward));
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.AutoForwardData));
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.ClearUrlsCustomRules));
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.TranslatorOutgoingData));
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.AutoReply));
    }

    @Test
    public void factoryResetKeySetIncludesUiTimeKeysAndExcludesPersonalVaultKeys() {
        Set<String> resetKeys = SettingsBackupCodec.getAllSettingsResetKeys();
        assertTrue(resetKeys.contains(Keys.MessageTimeFormat));
        assertTrue(resetKeys.contains(Keys.MessageTimeFormatData));
        assertTrue(resetKeys.contains(Keys.ShowProfilePeerInfo));
        assertTrue(resetKeys.contains(Keys.HideFloatingButtons));
        assertTrue(resetKeys.contains(Keys.HideStoryCameraFab));
        assertTrue(resetKeys.contains(Keys.DisableHapticFeedback));
        assertTrue(resetKeys.contains(Keys.QuietContactsNag));
        assertTrue(resetKeys.contains(QuietContactsNag.PREF_CONTACTS_PROMPT_SEEN));
        assertTrue(resetKeys.contains(Keys.BottomTabsChatsFirst));
        assertFalse(resetKeys.contains(Keys.MessageBookmarksData));
    }

    @Test
    public void resetAndApplyAndFactoryResetAlwaysPreserveDuressPinAndAutoChatRules() {
        PrivacyShieldConfig.State curPs = new PrivacyShieldConfig.State();
        curPs.enabled = true;
        curPs.duressPinHash = "kept_duress_hash";
        curPs.pausedAccountMask = 0x06;

        AutoReplyConfig.State curAr = new AutoReplyConfig.State();
        curAr.enabled = true;
        curAr.replyText = "Away custom";
        curAr.excludedChats.put(-100777L, "VIP Group");

        AutoForwardConfig.State curAf = new AutoForwardConfig.State();
        curAf.enabled = true;
        AutoForwardConfig.Rule rule = new AutoForwardConfig.Rule();
        rule.sourceDialogId = -100111L;
        rule.targetDialogId = -100222L;
        rule.sourceTitle = "Src";
        rule.targetTitle = "Dst";
        curAf.rules.add(rule);

        Map<String, Object> existingPrefs = new LinkedHashMap<>();
        existingPrefs.put(Keys.PrivacyShield, true);
        existingPrefs.put(Keys.PrivacyShieldData, PrivacyShieldConfig.serialize(curPs));
        existingPrefs.put(Keys.AutoReply, true);
        existingPrefs.put(Keys.AutoReplyData, AutoReplyConfig.serialize(curAr));
        existingPrefs.put(Keys.AutoForward, true);
        existingPrefs.put(Keys.AutoForwardData, AutoForwardConfig.serialize(curAf));

        // Case 1: Reset & Apply with backup containing sanitized empty device-scoped fields
        String sanitizedFullJson = SettingsBackupCodec.exportToJson(existingPrefs, "2.0.0", false).json;
        SettingsBackupCodec.ParseResult parsedFull = SettingsBackupCodec.parseFromJson(sanitizedFullJson);
        SettingsBackupCodec.ApplyPlan resetWithPresent =
                SettingsBackupCodec.buildApplyPlan(parsedFull, existingPrefs, true);

        PrivacyShieldConfig.State psAfterFull = PrivacyShieldConfig.deserialize(
                (String) resetWithPresent.valuesToWrite.get(Keys.PrivacyShieldData));
        assertEquals("kept_duress_hash", psAfterFull.duressPinHash);
        assertEquals(0x06, psAfterFull.pausedAccountMask);

        AutoReplyConfig.State arAfterFull = AutoReplyConfig.deserialize(
                (String) resetWithPresent.valuesToWrite.get(Keys.AutoReplyData));
        assertEquals("VIP Group", arAfterFull.excludedChats.get(-100777L));

        AutoForwardConfig.State afAfterFull = AutoForwardConfig.deserialize(
                (String) resetWithPresent.valuesToWrite.get(Keys.AutoForwardData));
        assertEquals(1, afAfterFull.rules.size());
        assertEquals(-100222L, afAfterFull.rules.get(0).targetDialogId);

        // Case 2: Reset & Apply with minimal backup omitting those keys completely
        SettingsBackupCodec.ParseResult minimal = SettingsBackupCodec.parseFromJson(
                "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{\"HideTyping\":true}}");
        SettingsBackupCodec.ApplyPlan resetWithOmitted =
                SettingsBackupCodec.buildApplyPlan(minimal, existingPrefs, true);

        assertFalse(resetWithOmitted.keysToRemove.contains(Keys.PrivacyShieldData));
        assertFalse(resetWithOmitted.keysToRemove.contains(Keys.AutoReplyData));
        assertFalse(resetWithOmitted.keysToRemove.contains(Keys.AutoForwardData));
        assertEquals(Boolean.FALSE, resetWithOmitted.valuesToWrite.get(Keys.PrivacyShield));
        assertEquals("kept_duress_hash", PrivacyShieldConfig.deserialize(
                (String) resetWithOmitted.valuesToWrite.get(Keys.PrivacyShieldData)).duressPinHash);
        assertEquals("VIP Group", AutoReplyConfig.deserialize(
                (String) resetWithOmitted.valuesToWrite.get(Keys.AutoReplyData)).excludedChats.get(-100777L));
        assertEquals(1, AutoForwardConfig.deserialize(
                (String) resetWithOmitted.valuesToWrite.get(Keys.AutoForwardData)).rules.size());

        // Case 3: Factory reset keeps AutoReply.excludedChats and AutoForward.rules while disabling toggles
        SettingsBackupCodec.ApplyPlan factoryReset = SettingsBackupCodec.buildFactoryResetPlan(existingPrefs);
        AutoReplyConfig.State arFactory = AutoReplyConfig.deserialize(
                (String) factoryReset.valuesToWrite.get(Keys.AutoReplyData));
        assertFalse(arFactory.enabled);
        assertEquals("VIP Group", arFactory.excludedChats.get(-100777L));

        AutoForwardConfig.State afFactory = AutoForwardConfig.deserialize(
                (String) factoryReset.valuesToWrite.get(Keys.AutoForwardData));
        assertFalse(afFactory.enabled);
        assertEquals(1, afFactory.rules.size());
        assertEquals(-100111L, afFactory.rules.get(0).sourceDialogId);
    }

    @Test
    public void backupRoundTripPreservesBubbleTranslateSettings() {
        TranslatorConfig.State tr = new TranslatorConfig.State();
        tr.enabled = false;
        tr.bubbleTranslateEnabled = true;
        tr.alwaysShowTranslate = true;
        tr.bubbleTranslateOutgoing = true;
        tr.bubbleTranslateHoldMs = 700;

        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put(Keys.Translator, false);
        prefs.put(Keys.TranslatorData, GSON.toJson(tr));

        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(prefs, "2.0.0", false);
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertNotNull(parsed.translator);
        assertFalse(parsed.translator.enabled);
        assertTrue(parsed.translator.bubbleTranslateEnabled);
        assertTrue(parsed.translator.alwaysShowTranslate);
        assertTrue(parsed.translator.bubbleTranslateOutgoing);
        assertEquals(700, parsed.translator.bubbleTranslateHoldMs);

        SettingsBackupCodec.ApplyPlan plan = SettingsBackupCodec.buildApplyPlan(parsed, Collections.emptyMap(), false);
        TranslatorConfig.State applied = TranslatorConfig.parseFromStorageJson(
                (String) plan.valuesToWrite.get(Keys.TranslatorData));
        assertNotNull(applied);
        assertTrue(applied.bubbleTranslateEnabled);
        assertTrue(applied.alwaysShowTranslate);
        assertTrue(applied.bubbleTranslateOutgoing);
        assertEquals(700, applied.bubbleTranslateHoldMs);
    }

    @Test
    public void resetCoversSplitChatDomainKeys() {
        Set<String> resetKeys = SettingsBackupCodec.getAllSettingsResetKeys();
        assertTrue(resetKeys.contains(Keys.ChatComposer));
        assertTrue(resetKeys.contains(Keys.ChatComposerData));
        assertTrue(resetKeys.contains(Keys.ChatScreen));
        assertTrue(resetKeys.contains(Keys.ChatScreenData));
        assertTrue(resetKeys.contains(Keys.DisableNextTopic));
    }

    @Test
    public void parseRejectsLegacySettingsFormatIdAndOnlyAcceptsV2FormatId() {
        String legacyJson = "{\"format\":\"televip_settings\",\"version\":1,\"settings\":{\""
                + Keys.HideTypingText + "\":true}}";
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(legacyJson);
        assertFalse("Legacy televip_settings format must be rejected", parsed.validFormat);

        SettingsBackupCodec.ExportOutcome exported = SettingsBackupCodec.exportToJson(
                Collections.singletonMap(Keys.HideTypingText, Boolean.TRUE), "2.0.0", false);
        assertEquals(SettingsBackupCodec.FORMAT_ID,
                com.google.gson.JsonParser.parseString(exported.json).getAsJsonObject().get("format").getAsString());
        SettingsBackupCodec.ParseResult roundTripped = SettingsBackupCodec.parseFromJson(exported.json);
        assertTrue(roundTripped.validFormat);
        assertEquals(Boolean.TRUE, roundTripped.flatSettings.get(Keys.HideTypingText));
    }

    @Test
    public void uploadSpeedIntAndReorganizedSettingsRoundTripWithoutLegacyShims() {
        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put(Keys.UploadSpeed + "Int", 2);
        prefs.put(Keys.CopyAttrHideSender, Boolean.TRUE);
        prefs.put(Keys.SequentialDownloads, Boolean.TRUE);
        prefs.put(Keys.DataSaverHold, Boolean.TRUE);
        prefs.put(Keys.FilterZalgoText, Boolean.TRUE);

        MessageFilterConfig.State filters = new MessageFilterConfig.State();
        filters.enabled = true;
        prefs.put(Keys.MessageFiltersData, new com.google.gson.Gson().toJson(filters));

        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(prefs, "2.0.0", false);
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertEquals(2, parsed.flatSettings.get(Keys.UploadSpeed + "Int"));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.CopyAttrHideSender));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.SequentialDownloads));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.DataSaverHold));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.FilterZalgoText));
        assertNotNull(parsed.messageFilters);

        // Removed legacy keys are dropped cleanly without compatibility shims
        String legacyJson = "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{"
                + "\"UploadSpeed\":true,"
                + "\"DisableAppLogging\":true,"
                + "\"CalendarInt\":2}}";
        SettingsBackupCodec.ParseResult parsedLegacy = SettingsBackupCodec.parseFromJson(legacyJson);
        assertTrue(parsedLegacy.validFormat);
        assertFalse(parsedLegacy.flatSettings.containsKey(Keys.UploadSpeed + "Int"));
        assertFalse(parsedLegacy.flatSettings.containsKey("DisableAppLogging"));
        assertFalse(parsedLegacy.flatSettings.containsKey("CalendarInt"));

        Set<String> resetKeys = SettingsBackupCodec.getAllSettingsResetKeys();
        assertTrue(resetKeys.contains(Keys.MediaSaving));
        assertTrue(resetKeys.contains(Keys.ProfileInfo));
        assertTrue(resetKeys.contains(Keys.TopBarShortcuts));
        assertTrue(resetKeys.contains(Keys.DownloadControls));
        assertTrue(resetKeys.contains(Keys.HidePrompts));
        assertTrue(resetKeys.contains(Keys.FixTLError));
        assertFalse(resetKeys.contains("FixStuckMentions"));
        assertFalse(resetKeys.contains("BugFixes"));
    }

    @Test
    public void hideOnlineSubOptionsRoundTripAndLegacyHideOnlineExpandsWhenChildrenMissing() {
        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put(Keys.HideOnlineStatus, Boolean.TRUE);
        prefs.put(Keys.HideOnlineAfterAction, Boolean.FALSE);
        prefs.put(Keys.HideOnlineReadBadges, Boolean.TRUE);
        prefs.put(Keys.HideOnlineSavedMessages, Boolean.FALSE);

        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(prefs, "2.0.0", false);
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.HideOnlineStatus));
        assertEquals(Boolean.FALSE, parsed.flatSettings.get(Keys.HideOnlineAfterAction));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.HideOnlineReadBadges));
        assertEquals(Boolean.FALSE, parsed.flatSettings.get(Keys.HideOnlineSavedMessages));

        SettingsBackupCodec.ApplyPlan directPlan = SettingsBackupCodec.buildApplyPlan(parsed, Collections.emptyMap(), false);
        assertEquals(Boolean.TRUE, directPlan.valuesToWrite.get(Keys.HideOnlineStatus));
        assertEquals(Boolean.FALSE, directPlan.valuesToWrite.get(Keys.HideOnlineAfterAction));

        // Legacy backup containing only HideOnline=true expands to all 4 child keys
        SettingsBackupCodec.ParseResult legacy = SettingsBackupCodec.parseFromJson(
                "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{\"HideOnline\":true}}");
        assertTrue(legacy.validFormat);
        SettingsBackupCodec.ApplyPlan legacyPlan = SettingsBackupCodec.buildApplyPlan(legacy, Collections.emptyMap(), true);
        for (String childKey : new String[]{
                Keys.HideOnlineStatus,
                Keys.HideOnlineAfterAction,
                Keys.HideOnlineReadBadges,
                Keys.HideOnlineSavedMessages
        }) {
            assertEquals(Boolean.TRUE, legacyPlan.valuesToWrite.get(childKey));
            assertFalse(legacyPlan.keysToRemove.contains(childKey));
        }
    }

    @Test
    public void translatorBilingualStyleRoundTripsInBackup() {
        TranslatorConfig.State tr = new TranslatorConfig.State();
        tr.enabled = true;
        tr.bilingualMode = true;
        tr.bilingualStyle = TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC;
        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.Translator, true);
        src.put(Keys.TranslatorData, GSON.toJson(tr));

        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(src, "2.0.0", false);
        assertTrue(out.json.contains("\"bilingual_style\""));
        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertNotNull(parsed.translator);
        assertEquals(TranslatorConfig.BILINGUAL_STYLE_QUOTE_ITALIC, parsed.translator.bilingualStyle);
    }

    @Test
    public void chatRemarksPortableTogglesBackupWhilePersonalAliasesStayExcluded() {
        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.ChatRemarks, true);
        src.put(Keys.ChatRemarksShowOriginal, true);
        src.put(Keys.ChatRemarksData, "{\"schemaVersion\":1,\"remarks\":{\"0:-100123456\":\"Secret Group Alias\"}}");

        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(src, "2.0.0", false);
        assertFalse("Personal remarks data must never export in portable settings backup",
                out.json.contains("Secret Group Alias") || out.json.contains(Keys.ChatRemarksData));

        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ChatRemarks));
        assertEquals(Boolean.TRUE, parsed.flatSettings.get(Keys.ChatRemarksShowOriginal));
        assertFalse(parsed.flatSettings.containsKey(Keys.ChatRemarksData));

        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.ChatRemarks));
        assertTrue(SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.ChatRemarksShowOriginal));
        assertFalse("Personal remarks must survive Factory Reset",
                SettingsBackupCodec.getAllSettingsResetKeys().contains(Keys.ChatRemarksData));
    }

    @Test
    public void localPremiumIntRoundTripsAndMigratesLegacyBooleanWithoutOverwritingExplicitMode() {
        // 1. Export & import round-trip for LocalPremiumInt (MODE_FULL)
        Map<String, Object> src = new LinkedHashMap<>();
        src.put(Keys.LocalPremium + "Int", TelePremium.MODE_FULL);
        src.put(Keys.LocalPremium, Boolean.TRUE);

        SettingsBackupCodec.ExportOutcome out = SettingsBackupCodec.exportToJson(src, "2.0.0", false);
        assertTrue(out.json.contains("\"LocalPremiumInt\": 2"));
        assertFalse("Legacy boolean LocalPremium must not be exported",
                out.json.contains("\"LocalPremium\":"));

        SettingsBackupCodec.ParseResult parsed = SettingsBackupCodec.parseFromJson(out.json);
        assertTrue(parsed.validFormat);
        assertEquals(Integer.valueOf(TelePremium.MODE_FULL), parsed.flatSettings.get(Keys.LocalPremium + "Int"));
        assertFalse(parsed.flatSettings.containsKey(Keys.LocalPremium));

        SettingsBackupCodec.ApplyPlan directPlan = SettingsBackupCodec.buildApplyPlan(
                parsed, Collections.emptyMap(), false);
        assertEquals(Integer.valueOf(TelePremium.MODE_FULL), directPlan.valuesToWrite.get(Keys.LocalPremium + "Int"));

        // 2. Legacy backup with only "LocalPremium": true migrates to LocalPremiumInt = MODE_SAFE (1)
        SettingsBackupCodec.ParseResult legacyTrue = SettingsBackupCodec.parseFromJson(
                "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{\"LocalPremium\":true}}");
        assertTrue(legacyTrue.validFormat);
        assertEquals(Integer.valueOf(TelePremium.MODE_SAFE), legacyTrue.flatSettings.get(Keys.LocalPremium + "Int"));
        assertEquals(Integer.valueOf(1), legacyTrue.categoryCounts.get(SettingsBackupCodec.CAT_TOOLS));
        SettingsBackupCodec.ApplyPlan legacyTruePlan = SettingsBackupCodec.buildApplyPlan(
                legacyTrue, Collections.emptyMap(), true);
        assertEquals(Integer.valueOf(TelePremium.MODE_SAFE),
                legacyTruePlan.valuesToWrite.get(Keys.LocalPremium + "Int"));
        assertFalse(legacyTruePlan.keysToRemove.contains(Keys.LocalPremium + "Int"));
        assertTrue(legacyTruePlan.keysToRemove.contains(Keys.LocalPremium));

        // 3. Legacy backup with only "LocalPremium": false migrates to LocalPremiumInt = MODE_OFF (0)
        SettingsBackupCodec.ParseResult legacyFalse = SettingsBackupCodec.parseFromJson(
                "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{\"LocalPremium\":false}}");
        assertTrue(legacyFalse.validFormat);
        assertEquals(Integer.valueOf(TelePremium.MODE_OFF), legacyFalse.flatSettings.get(Keys.LocalPremium + "Int"));
        SettingsBackupCodec.ApplyPlan legacyFalsePlan = SettingsBackupCodec.buildApplyPlan(
                legacyFalse, Collections.emptyMap(), false);
        assertEquals(Integer.valueOf(TelePremium.MODE_OFF),
                legacyFalsePlan.valuesToWrite.get(Keys.LocalPremium + "Int"));

        // 4. Backup containing BOTH LocalPremium: true and explicit LocalPremiumInt: 2 preserves 2
        SettingsBackupCodec.ParseResult bothPresent = SettingsBackupCodec.parseFromJson(
                "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{\"LocalPremium\":true,\"LocalPremiumInt\":2}}");
        assertTrue(bothPresent.validFormat);
        assertEquals(Integer.valueOf(TelePremium.MODE_FULL),
                bothPresent.flatSettings.get(Keys.LocalPremium + "Int"));
        assertEquals(Integer.valueOf(1), bothPresent.categoryCounts.get(SettingsBackupCodec.CAT_TOOLS));
        SettingsBackupCodec.ApplyPlan bothPlan = SettingsBackupCodec.buildApplyPlan(
                bothPresent, Collections.emptyMap(), false);
        assertEquals(Integer.valueOf(TelePremium.MODE_FULL),
                bothPlan.valuesToWrite.get(Keys.LocalPremium + "Int"));

        // 5. Explicit LocalPremiumInt: 0 is preserved even when legacy LocalPremium: true is also present
        SettingsBackupCodec.ParseResult bothOff = SettingsBackupCodec.parseFromJson(
                "{\"format\":\"televipnext_settings\",\"version\":1,\"settings\":{\"LocalPremium\":true,\"LocalPremiumInt\":0}}");
        assertTrue(bothOff.validFormat);
        assertEquals(Integer.valueOf(TelePremium.MODE_OFF),
                bothOff.flatSettings.get(Keys.LocalPremium + "Int"));

        // 6. Reset keys clean up both legacy boolean LocalPremium and LocalPremiumInt, never LocalPremiumGroup
        Set<String> resetKeys = SettingsBackupCodec.getAllSettingsResetKeys();
        assertTrue(resetKeys.contains(Keys.LocalPremium));
        assertTrue(resetKeys.contains(Keys.LocalPremium + "Int"));
        assertFalse(resetKeys.contains("LocalPremiumGroup"));
    }
}
