package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.core.config.NativeConfigBinding;
import com.magiii.televipnext.core.config.NativeFeatureRegistry;
import com.magiii.televipnext.core.config.NativeFeatureTarget;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ChatRef;
import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ImportResult;
import com.magiii.televipnext.features.filters.MessageFilterConfig.PresetPack;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ShadowBanEntry;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchKind;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchResult;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;
import com.magiii.televipnext.features.messages.menu.LocalHiddenMessagesStore;
import com.magiii.televipnext.core.i18n.Keys;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class MessageFilterTest {

    @After
    public void tearDown() {
        MessageFilterConfig.resetForTests(null);
        MessageFilterEngine.clearRuntimeCache();
    }

    private static State enabledState() {
        State s = new State();
        s.enabled = true;
        s.hideBlockedUsers = false;
        return s;
    }

    private static MessageSnapshot groupMessage(long dialogId, long senderId, String text) {
        MessageSnapshot snap = new MessageSnapshot();
        snap.dialogId = dialogId;
        snap.messageId = 42;
        snap.senderId = senderId;
        snap.privateChat = dialogId > 0L;
        snap.text = text;
        return snap;
    }

    @Test
    public void keywordPipeOrNewlineAndCaseSensitivityWork() {
        State st = enabledState();
        FilterRule r = new FilterRule("promo|casino|nhà cái\nfree usdt");
        r.label = "Ads";
        st.rules.add(r);

        MatchResult hit = MessageFilterEngine.evaluate(st, groupMessage(-100123L, 55L, "Link NHÀ CÁI uy tín"));
        assertTrue(hit.isMatched());
        assertEquals(MatchKind.GLOBAL_RULE, hit.kind);
        assertEquals("Ads", hit.reason);

        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-100123L, 55L, "Claim FREE USDT now")).isMatched());

        FilterRule caseRule = new FilterRule("VIP");
        caseRule.caseSensitive = true;
        st.rules.clear();
        st.rules.add(caseRule);

        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-100123L, 55L, "vip room")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-100123L, 55L, "Join VIP now")).isMatched());
    }

    @Test
    public void whitelistOverridesBlockRulesAndOwnMessageProtectionWorks() {
        State st = enabledState();
        st.neverFilterOwnMessages = true;

        FilterRule block = new FilterRule("sale|discount");
        FilterRule allow = new FilterRule("");
        allow.whitelistPattern = "official update";
        st.rules.add(block);
        st.rules.add(allow);

        MessageSnapshot allowed = groupMessage(-1005L, 99L, "Official Update: no sale today");
        assertFalse(MessageFilterEngine.evaluate(st, allowed).isMatched());

        MessageSnapshot blocked = groupMessage(-1005L, 99L, "Big sale 90% off!");
        assertTrue(MessageFilterEngine.evaluate(st, blocked).isMatched());

        MessageSnapshot own = groupMessage(-1005L, 1L, "Big sale 90% off!");
        own.outgoing = true;
        assertFalse("Own outgoing messages must never be filtered when neverFilterOwnMessages=true",
                MessageFilterEngine.evaluate(st, own).isMatched());

        st.neverFilterOwnMessages = false;
        assertTrue(MessageFilterEngine.evaluate(st, own).isMatched());
    }

    @Test
    public void perRuleChatScopeAndWholeChatExclusionAndPerRuleExclusionWork() {
        State st = enabledState();
        FilterRule global = new FilterRule("spam");
        global.id = "global-1";
        st.rules.add(global);

        MessageSnapshot dm = groupMessage(777L, 777L, "spam offer");
        MessageSnapshot grp = groupMessage(-100888L, 50L, "spam offer");
        MessageSnapshot ch = groupMessage(-100777L, -100777L, "spam offer");
        ch.broadcastChannel = true;

        // Default global scope (Channels + Groups) skips Private Chats, matches Channels & Groups
        assertFalse(MessageFilterEngine.evaluate(st, dm).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, grp).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, ch).isMatched());

        // Channel-only rule matches ONLY broadcast channels
        global.chatScopeMask = MessageFilterConfig.SCOPE_CHANNELS;
        assertTrue(MessageFilterEngine.evaluate(st, ch).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, grp).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, dm).isMatched());

        // Including Private scope enables filtering in DMs for that rule
        global.chatScopeMask = MessageFilterConfig.SCOPE_ALL;
        assertTrue(MessageFilterEngine.evaluate(st, dm).isMatched());

        // Per-rule exclusion in a specific group (stored directly inside the rule's excludedChats)
        global.addExcludedChat(-100999L, "Group 999");
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-100999L, 50L, "spam offer")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, grp).isMatched());

        // Specific-chat rule still runs in -100999 unless whole chat is whitelisted
        FilterRule chatOnly = new FilterRule("noise");
        chatOnly.chatScopeMask = MessageFilterConfig.SCOPE_NONE;
        chatOnly.addIncludedChat(-100999L, "Group 999");
        st.rules.add(chatOnly);
        MatchResult chatHit = MessageFilterEngine.evaluate(st, groupMessage(-100999L, 50L, "chat noise"));
        assertTrue(chatHit.isMatched());
        assertEquals(MatchKind.CHAT_RULE, chatHit.kind);
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-100888L, 50L, "chat noise")).isMatched());

        // Whole chat whitelist bypasses everything
        st.whitelistedChats.add(new ChatRef(-100999L, "Group 999"));
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-100999L, 50L, "chat noise")).isMatched());
    }

    @Test
    public void unifiedMultiChatAndHybridScopeAndEditDedupWork() {
        // 1. Multi-chat specific rule (chatScopeMask = SCOPE_NONE, multiple specific includedChats)
        State st = enabledState();
        FilterRule multiChat = new FilterRule("deal");
        multiChat.chatScopeMask = MessageFilterConfig.SCOPE_NONE;
        multiChat.addIncludedChat(-100111L, "Channel A");
        multiChat.addIncludedChat(-100222L, "Group B");
        st.rules.add(multiChat);
        st.normalize();

        assertEquals(MessageFilterConfig.SCOPE_NONE, multiChat.getEffectiveChatScopeMask());
        assertFalse(multiChat.hasCategoryScope());
        assertTrue(multiChat.includesChat(-100111L));
        assertTrue(multiChat.includesChat(-100222L));

        assertEquals(MatchKind.CHAT_RULE, MessageFilterEngine.evaluate(st, groupMessage(-100111L, 1L, "big deal")).kind);
        assertEquals(MatchKind.CHAT_RULE, MessageFilterEngine.evaluate(st, groupMessage(-100222L, 1L, "big deal")).kind);
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-100333L, 1L, "big deal")).isMatched());

        // 2. Hybrid rule: all Channels + one specific Private Chat (777L)
        State hybridState = enabledState();
        FilterRule hybrid = new FilterRule("alert");
        hybrid.chatScopeMask = MessageFilterConfig.SCOPE_CHANNELS;
        hybrid.addIncludedChat(777L, "VIP Contact");
        hybridState.rules.add(hybrid);
        hybridState.normalize();

        MessageSnapshot chMsg = groupMessage(-100500L, -100500L, "alert now");
        chMsg.broadcastChannel = true;
        MessageSnapshot grpMsg = groupMessage(-100501L, 2L, "alert now");
        MessageSnapshot targetDm = groupMessage(777L, 777L, "alert now");
        MessageSnapshot otherDm = groupMessage(888L, 888L, "alert now");

        assertEquals(MatchKind.GLOBAL_RULE, MessageFilterEngine.evaluate(hybridState, chMsg).kind);
        assertFalse(MessageFilterEngine.evaluate(hybridState, grpMsg).isMatched());
        assertEquals(MatchKind.CHAT_RULE, MessageFilterEngine.evaluate(hybridState, targetDm).kind);
        assertFalse(MessageFilterEngine.evaluate(hybridState, otherDm).isMatched());

        // 3. JSON export/import roundtrip preserves includedChats and chatScopeMask
        String json = MessageFilterConfig.exportJson(hybridState);
        State imported = new State();
        ImportResult ir = MessageFilterConfig.importIntoState(imported, json);
        assertEquals(1, ir.rulesAdded);
        FilterRule restored = imported.rules.get(0);
        assertEquals(MessageFilterConfig.SCOPE_CHANNELS, restored.getEffectiveChatScopeMask());
        assertTrue(restored.includesChat(777L));
        assertEquals("VIP Contact", restored.getIncludedChatTitle(777L));

        // 4. Editing a rule to duplicate another existing rule is rejected cleanly
        State editState = enabledState();
        FilterRule rA = new FilterRule("alpha");
        rA.id = "r-a";
        FilterRule rB = new FilterRule("beta");
        rB.id = "r-b";
        editState.rules.add(rA);
        editState.rules.add(rB);
        MessageFilterConfig.resetForTests(editState);

        FilterRule duplicateEdit = rB.copy();
        duplicateEdit.pattern = "alpha";
        assertFalse(MessageFilterConfig.addOrUpdateRule(duplicateEdit));

        FilterRule validEdit = rB.copy();
        validEdit.pattern = "gamma";
        assertTrue(MessageFilterConfig.addOrUpdateRule(validEdit));
        assertEquals("gamma", MessageFilterConfig.getState().rules.get(1).getEffectiveBlockPattern());

        // 5. dedupKey differentiates different target chat sets
        FilterRule otherChat = new FilterRule("deal");
        otherChat.chatScopeMask = MessageFilterConfig.SCOPE_NONE;
        otherChat.addIncludedChat(-100999L, "Other");
        assertFalse(multiChat.dedupKey().equals(otherChat.dedupKey()));
    }

    @Test
    public void blockedUserAndShadowBanAndPeerIdNormalizationWork() {
        assertEquals(1234567890L, MessageFilterConfig.normalizePeerId(-1001234567890L));
        assertEquals(1234567890L, MessageFilterConfig.normalizePeerId(-1234567890L));
        assertEquals(1234567890L, MessageFilterConfig.normalizePeerId(1234567890L));

        State st = enabledState();
        st.hideBlockedUsers = true;
        st.filterForwardSource = true;
        st.shadowBans.add(new ShadowBanEntry(-1001987654321L, "spamchannel", "Spam Channel"));

        // Telegram blocked user
        MessageSnapshot blocked = groupMessage(-1001L, 123L, "hello");
        blocked.blockedSender = true;
        MatchResult blockedRes = MessageFilterEngine.evaluate(st, blocked);
        assertTrue(blockedRes.isMatched());
        assertEquals(MatchKind.BLOCKED_USER, blockedRes.kind);

        // Shadow-banned forward source (channel ID normalized from -100...)
        MessageSnapshot fwd = groupMessage(-1001L, 555L, "look at this");
        fwd.forwarded = true;
        fwd.forwardPeerId = 1987654321L;
        MatchResult fwdRes = MessageFilterEngine.evaluate(st, fwd);
        assertTrue(fwdRes.isMatched());
        assertEquals(MatchKind.SHADOW_BAN, fwdRes.kind);

        // Disabling filterForwardSource stops matching forwardPeerId
        st.filterForwardSource = false;
        assertFalse(MessageFilterEngine.evaluate(st, fwd).isMatched());
    }

    @Test
    public void typeFiltersAndFullMessageScanningWork() {
        State st = enabledState();
        FilterRule btnRule = new FilterRule("");
        btnRule.typeMask = MessageFilterConfig.TYPE_BIT_BUTTON;
        st.rules.add(btnRule);

        MessageSnapshot plain = groupMessage(-1001L, 1L, "plain text");
        assertFalse(MessageFilterEngine.evaluate(st, plain).isMatched());

        MessageSnapshot withBtn = groupMessage(-1001L, 1L, "Check out our deal");
        withBtn.hasInlineButtons = true;
        withBtn.buttonTexts = "Buy Now https://ad.example";
        assertTrue(MessageFilterEngine.evaluate(st, withBtn).isMatched());

        // Type gate + keyword: TYPE_BIT_LINK + keyword skips plain text without URLs, matches hidden URL
        State linkRuleState = enabledState();
        FilterRule linkRule = new FilterRule("promo");
        linkRule.typeMask = MessageFilterConfig.TYPE_BIT_LINK;
        linkRuleState.rules.add(linkRule);

        MessageSnapshot textNoLink = groupMessage(-1001L, 1L, "talking about promo without any link");
        assertFalse(MessageFilterEngine.evaluate(linkRuleState, textNoLink).isMatched());

        MessageSnapshot hiddenUrl = groupMessage(-1001L, 1L, "Click here");
        hiddenUrl.urls = "https://promo.example/drop";
        assertTrue(MessageFilterEngine.evaluate(linkRuleState, hiddenUrl).isMatched());

        // Type-only rule (empty pattern + TYPE_BIT_BOT)
        State botState = enabledState();
        FilterRule botRule = new FilterRule("");
        botRule.typeMask = MessageFilterConfig.TYPE_BIT_BOT;
        botState.rules.add(botRule);
        assertFalse(MessageFilterEngine.evaluate(botState, plain).isMatched());
        plain.fromBot = true;
        assertTrue(MessageFilterEngine.evaluate(botState, plain).isMatched());
    }

    @Test
    public void televipJsonImportExportAndTemplatesAndTokenSuggestionsWork() {
        State st = enabledState();

        // 1. Plain text, HTML, truncated JSON, bare arrays, and non-TeleVip client JSON are cleanly rejected
        ImportResult rPlain = MessageFilterConfig.importIntoState(st, "promo|sponsor\n!allow ok\n");
        assertEquals(0, rPlain.totalAdded());
        assertEquals(1, rPlain.invalidSkipped);

        ImportResult rHtml = MessageFilterConfig.importIntoState(st, "<!DOCTYPE html><html><body>hello</body></html>");
        assertEquals(0, rHtml.totalAdded());
        assertEquals(1, rHtml.invalidSkipped);

        ImportResult rBrokenJson = MessageFilterConfig.importIntoState(st, "{\"rules\":[{\"pattern\":\"broken\"");
        assertEquals(0, rBrokenJson.totalAdded());
        assertEquals(1, rBrokenJson.invalidSkipped);

        ImportResult rThirdParty = MessageFilterConfig.importIntoState(st, "{\"filters\":[{\"text\":\"(?i)spam\",\"reversed\":true}]}");
        assertEquals(0, rThirdParty.totalAdded());
        assertEquals(1, rThirdParty.invalidSkipped);

        ImportResult rArray = MessageFilterConfig.importIntoState(st, "[\"promo|sponsor\"]");
        assertEquals(0, rArray.totalAdded());
        assertEquals(1, rArray.invalidSkipped);
        assertTrue(st.rules.isEmpty());

        // 2. TeleVip JSON with malformed field types handled safely without failing the import
        String partialTeleVip = "{\"rules\":[{\"pattern\":\"promo|sponsor\",\"typeMask\":\"bad_num\"},{\"pattern\":\"\"}],\"shadowBans\":[{\"peerId\":\"not_a_number\"}]}";
        ImportResult rPartial = MessageFilterConfig.importIntoState(st, partialTeleVip);
        assertEquals(1, rPartial.rulesAdded);
        assertEquals(2, rPartial.invalidSkipped);
        assertEquals(1, st.rules.size());

        // 3. Full TeleVip JSON roundtrip (rules + includedChats/excludedChats + shadowBans + whitelistedChats)
        st.rules.get(0).addExcludedChat(-100888L, "Deals Channel");
        FilterRule r2 = new FilterRule("airdrop");
        r2.whitelistPattern = "official";
        st.rules.add(r2);
        st.shadowBans.add(new ShadowBanEntry(424242L, "spammer", "Spammer"));
        st.whitelistedChats.add(new ChatRef(-100555L, "Work Group"));
        String exportedJson = MessageFilterConfig.exportJson(st);
        // Export must be clean portable payload (no local settings or internal rule IDs)
        assertFalse(exportedJson.contains("\"displayMode\""));
        assertTrue(exportedJson.contains("\"whitelistedChats\""));
        assertTrue(exportedJson.contains("\"excludedChats\""));

        State fresh = new State();
        ImportResult rRoundtrip = MessageFilterConfig.importIntoState(fresh, exportedJson);
        assertEquals(2, rRoundtrip.rulesAdded);
        assertEquals(1, rRoundtrip.shadowBansAdded);
        assertEquals(1, rRoundtrip.exclusionsAdded);
        assertTrue(fresh.rules.get(0).excludesChat(-100888L));
        assertTrue(fresh.isChatWhitelisted(-100555L));

        // 4. Re-importing the exact same TeleVip JSON skips all duplicates cleanly
        ImportResult rDup = MessageFilterConfig.importIntoState(fresh, exportedJson);
        assertEquals(0, rDup.totalAdded());
        assertEquals(4, rDup.duplicatesSkipped);

        // 5. Built-in templates are all valid plain keyword/type rules
        List<PresetPack> presets = MessageFilterConfig.getBuiltinPresets();
        assertTrue(presets.size() >= 4);
        for (PresetPack p : presets) {
            assertFalse(p.rules.isEmpty());
            for (FilterRule pr : p.rules) {
                assertTrue(pr.isStructurallyValid());
            }
        }

        // 6. Smart token suggestions for Message Context composer (clean text/tags/domains, no raw <button>/<forward> hacks)
        MessageSnapshot snap = groupMessage(-1001L, 1L, "Join #airdrop @spamchannel https://promo.example.com/offer");
        snap.urls = "https://promo.example.com/offer";
        snap.hasInlineButtons = true;
        snap.buttonTexts = "Claim Bonus";
        snap.forwarded = true;
        List<String> tokens = MessageFilterEngine.extractSuggestedTokens(snap);
        assertTrue(tokens.contains("#airdrop"));
        assertTrue(tokens.contains("@spamchannel"));
        assertTrue(tokens.contains("promo.example.com"));
        assertTrue(tokens.contains("Claim Bonus"));
        assertFalse(tokens.contains("<button>"));
        assertFalse(tokens.contains("<forward>"));
    }

    @Test
    public void keywordTagParsingJoiningAndDisplayLabelWork() {
        List<String> parsed = MessageFilterConfig.parseKeywordTokens("  #ad, quảng cáo; tài xỉu | #AD \n free usdt ");
        assertEquals(4, parsed.size());
        assertEquals("#ad", parsed.get(0));
        assertEquals("quảng cáo", parsed.get(1));
        assertEquals("tài xỉu", parsed.get(2));
        assertEquals("free usdt", parsed.get(3));

        assertEquals("#ad|quảng cáo|tài xỉu|free usdt", MessageFilterConfig.joinKeywordTokens(parsed));

        FilterRule r = new FilterRule("#ad|quảng cáo|tài xỉu|free usdt");
        assertEquals("#ad, quảng cáo (+2)", r.getDisplayLabel());
        r.label = "Custom Ads";
        assertEquals("Custom Ads", r.getDisplayLabel());
    }

    @Test
    public void perRuleWhitelistAndMultiTypeMaskAndPlainRoundtripWork() {
        State st = enabledState();

        // 1. Single rule containing BOTH blocked keywords and whitelist keywords
        FilterRule dual = new FilterRule("http|t.me");
        dual.whitelistPattern = "github.com|docs.google.com";
        st.rules.add(dual);

        // Matches block keyword only -> blocked
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Visit http://spam.example")).isMatched());
        // Matches BOTH block keyword AND whitelist keyword -> allowed!
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Check http://github.com/repo")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Open https://docs.google.com/doc")).isMatched());

        // Shadow Ban still wins even if message contains a whitelisted keyword
        st.shadowBans.add(new ShadowBanEntry(999L, "badactor", "Bad Actor"));
        MatchResult sbHit = MessageFilterEngine.evaluate(st, groupMessage(-1001L, 999L, "Check http://github.com/repo"));
        assertTrue(sbHit.isMatched());
        assertEquals(MatchKind.SHADOW_BAN, sbHit.kind);

        // 2. Multi-select typeMask (OR across selected message types) + per-rule whitelist
        State typeState = enabledState();
        FilterRule multiType = new FilterRule("");
        multiType.typeMask = MessageFilterConfig.TYPE_BIT_BUTTON | MessageFilterConfig.TYPE_BIT_STICKER;
        multiType.whitelistPattern = "official";
        typeState.rules.add(multiType);

        MessageSnapshot plain = groupMessage(-1001L, 1L, "hello");
        assertFalse(MessageFilterEngine.evaluate(typeState, plain).isMatched());

        MessageSnapshot sticker = groupMessage(-1001L, 1L, "");
        sticker.stickerOrGif = true;
        assertTrue(MessageFilterEngine.evaluate(typeState, sticker).isMatched());

        MessageSnapshot btnAd = groupMessage(-1001L, 1L, "Buy now");
        btnAd.hasInlineButtons = true;
        assertTrue(MessageFilterEngine.evaluate(typeState, btnAd).isMatched());

        MessageSnapshot btnOfficial = groupMessage(-1001L, 1L, "Official bot menu");
        btnOfficial.hasInlineButtons = true;
        assertFalse(MessageFilterEngine.evaluate(typeState, btnOfficial).isMatched());

        // 3. JSON export/import roundtrip preserves both block + whitelist + typeMask
        String dualJson = MessageFilterConfig.exportJson(st);
        State fromDualJson = new State();
        ImportResult dualRes = MessageFilterConfig.importIntoState(fromDualJson, dualJson);
        assertEquals(1, dualRes.rulesAdded);
        assertEquals("http|t.me", fromDualJson.rules.get(0).getEffectiveBlockPattern());
        assertEquals("github.com|docs.google.com", fromDualJson.rules.get(0).getEffectiveWhitelistPattern());

        String json = MessageFilterConfig.exportJson(typeState);
        State fromJson = new State();
        ImportResult jsonRes = MessageFilterConfig.importIntoState(fromJson, json);
        assertEquals(1, jsonRes.rulesAdded);
        assertEquals(MessageFilterConfig.TYPE_BIT_BUTTON | MessageFilterConfig.TYPE_BIT_STICKER,
                fromJson.rules.get(0).getEffectiveTypeMask());
        assertEquals("official", fromJson.rules.get(0).getEffectiveWhitelistPattern());

        // 4. Sandbox URL extraction must NOT treat plain text as a URL, and contentHash tracks flags
        assertEquals("", MessageFilterEngine.extractUrlsFromText("hello plain text without links"));
        assertEquals("https://spam.example/promo",
                MessageFilterEngine.extractUrlsFromText("Check https://spam.example/promo now"));
        MessageSnapshot h1 = groupMessage(-1001L, 1L, "same text");
        MessageSnapshot h2 = groupMessage(-1001L, 1L, "same text");
        assertEquals(h1.contentHash(), h2.contentHash());
        h2.hasInlineButtons = true;
        assertFalse(h1.contentHash() == h2.contentHash());
    }

    @Test
    public void summaryLabelAndNativeClientRegistryAreAccurate() {
        State st = new State();
        st.enabled = false;
        assertEquals("Off", MessageFilterConfig.formatSummaryLabel(st, "Off", "On", "%d rules", "%d banned", "%d rules · %d banned"));

        st.enabled = true;
        assertEquals("On", MessageFilterConfig.formatSummaryLabel(st, "Off", "On", "%d rules", "%d banned", "%d rules · %d banned"));

        st.rules.add(new FilterRule("spam"));
        assertEquals("1 rules", MessageFilterConfig.formatSummaryLabel(st, "Off", "On", "%d rules", "%d banned", "%d rules · %d banned"));

        st.shadowBans.add(new ShadowBanEntry(100L, null, null));
        assertEquals("1 rules · 1 banned", MessageFilterConfig.formatSummaryLabel(st, "Off", "On", "%d rules", "%d banned", "%d rules · %d banned"));

        // Nagram XF natively includes RegexFiltersSettingActivity; Official Telegram does not
        NativeFeatureTarget nxf = NativeFeatureRegistry.resolve(ClientManager.Client.NagramXF, Keys.MessageFilters);
        assertNotNull(nxf);
        assertEquals("tw.nekomimi.nekogram.filters.RegexFiltersSettingActivity", nxf.targetClassName);
        assertNotNull(nxf.nativeConfigBinding);
        assertEquals(NativeConfigBinding.Kind.NEKO_CONFIG_ITEM, nxf.nativeConfigBinding.kind);
        assertEquals("RegexFilters", nxf.nativeConfigBinding.prefKey);

        assertNull(NativeFeatureRegistry.resolve(ClientManager.Client.Telegram, Keys.MessageFilters));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Nagram, Keys.MessageFilters));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Momogram, Keys.MessageFilters));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.EntinyGram, Keys.MessageFilters));
        assertNotNull(NativeFeatureRegistry.resolve(ClientManager.Client.Turrit, Keys.MessageFilters));
        assertNull(NativeFeatureRegistry.resolve(ClientManager.Client.ExteraGram, Keys.MessageFilters));
    }

    @Test
    public void decomposedBubbleRendererAndRevealStateHelpersWork() {
        MessageFilterHooks.resetRevealedForTests();
        try {
            assertFalse(MessageFilterHooks.hasRevealedMessages());
            int epoch0 = MessageFilterHooks.getRevealEpoch();
            String key = MessageFilterHooks.revealKey(-100123L, 42);
            assertEquals("-100123:42", key);

            MessageFilterHooks.revealKeys(Collections.singletonList(key));
            assertTrue(MessageFilterHooks.hasRevealedMessages());
            assertTrue(MessageFilterHooks.isKeyRevealed(key));
            assertTrue(MessageFilterHooks.getRevealEpoch() > epoch0);

            MessageFilterHooks.unrevealKeys(Collections.singletonList(key));
            assertFalse(MessageFilterHooks.hasRevealedMessages());
            assertFalse(MessageFilterHooks.isKeyRevealed(key));

            MatchResult ruleRes = new MatchResult(MatchKind.GLOBAL_RULE, "r1", "Promo Ads", 5L);
            MessageFilterBubbleRenderer.CellFilterDecision dec = new MessageFilterBubbleRenderer.CellFilterDecision(
                    true, false, false, MessageFilterConfig.MODE_COMPACT, ruleRes, Collections.singletonList(key));
            assertTrue(dec.shouldMask);
            assertFalse(dec.showRehidePill);
            assertEquals(MessageFilterConfig.MODE_COMPACT, dec.displayMode);
            assertEquals("Promo Ads", MessageFilterBubbleRenderer.formatShortReason(dec.result));
            assertNull(MessageFilterBubbleRenderer.formatShortReason(null));
            assertNull(MessageFilterBubbleRenderer.formatShortReason(MatchResult.NOT_MATCHED));

            // Hit-box math with 8px slop around [100, 50, 140, 90]
            assertTrue(MessageFilterBubbleRenderer.isInsideHitBox(100f, 50f, 140f, 90f, 8f, 120f, 70f));
            assertTrue(MessageFilterBubbleRenderer.isInsideHitBox(100f, 50f, 140f, 90f, 8f, 92f, 98f));
            assertFalse(MessageFilterBubbleRenderer.isInsideHitBox(100f, 50f, 140f, 90f, 8f, 91f, 70f));
            assertFalse(MessageFilterBubbleRenderer.isInsideHitBox(100f, 50f, 140f, 90f, 8f, 120f, 99f));
        } finally {
            MessageFilterHooks.resetRevealedForTests();
        }
    }

    @Test
    public void decomposedFeedControllerMutationHeuristicsAndRebindFlagsWork() {
        assertFalse(MessageFilterFeedController.couldMutateMessages(null));
        assertFalse(MessageFilterFeedController.couldMutateMessages(new Object[0]));
        assertFalse(MessageFilterFeedController.couldMutateMessages(new Object[]{"ui_only"}));
        assertTrue(MessageFilterFeedController.couldMutateMessages(new Object[]{new ArrayList<>()}));
        assertTrue(MessageFilterFeedController.couldMutateMessages(new Object[]{-100123L, Boolean.TRUE}));
        assertTrue(MessageFilterFeedController.couldMutateMessages(new Object[]{-100123L, 42}));
        assertTrue(MessageFilterFeedController.couldMutateMessages(new Object[]{10, 20}));
        assertTrue(MessageFilterFeedController.couldMutateMessages(new Object[]{10, -100123L}));

        State st = new State();
        st.enabled = false;
        st.quoteMaskEnabled = true;
        st.blockShadowBannedReactions = true;
        assertEquals(0, MessageFilterFeedController.computeExtensionRebindFlags(st));

        st.enabled = true;
        assertEquals(3, MessageFilterFeedController.computeExtensionRebindFlags(st));
        st.blockShadowBannedReactions = false;
        assertEquals(1, MessageFilterFeedController.computeExtensionRebindFlags(st));
        st.quoteMaskEnabled = false;
        assertEquals(0, MessageFilterFeedController.computeExtensionRebindFlags(st));

        Object chatA = new Object();
        Object chatB = new Object();
        ChatFeedPruner.FeedViewState<Object> stateA1 = MessageFilterFeedController.getOrCreateFeedState(chatA);
        ChatFeedPruner.FeedViewState<Object> stateA2 = MessageFilterFeedController.getOrCreateFeedState(chatA);
        ChatFeedPruner.FeedViewState<Object> stateB = MessageFilterFeedController.getOrCreateFeedState(chatB);
        assertSame(stateA1, stateA2);
        assertNotSame(stateA1, stateB);

        // Verify Arrays import is exercised via multi-key revealKeys batch
        MessageFilterHooks.resetRevealedForTests();
        try {
            MessageFilterHooks.revealKeys(Arrays.asList("1:1", "1:2"));
            assertTrue(MessageFilterHooks.isKeyRevealed("1:1"));
            assertTrue(MessageFilterHooks.isKeyRevealed("1:2"));
        } finally {
            MessageFilterHooks.resetRevealedForTests();
        }
    }

    @Test
    public void keywordMatchingSupportsGlobWildcardsMetacharsAndLiteralFastPath() {
        State st = new State();
        st.enabled = true;

        FilterRule globRule = new FilterRule("promo*vip?|free**gift|price=$100.00|[ad]|exact-word");
        globRule.whitelistPattern = "official*?verified";
        st.rules.add(globRule);

        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Get promo code vips today")).isMatched());
        assertFalse("? must require a character before end",
                MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Get promo code vip")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Claim FREE super gift now")).isMatched());
        assertTrue("Regex metacharacters must be escaped literally",
                MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Only price=$100.00 today")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Tagged [ad] post")).isMatched());
        assertTrue("Plain literal fast path still matches",
                MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Includes exact-word token")).isMatched());
        assertFalse("Whitelist wildcard must exempt matching message",
                MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Official_verified free gift")).isMatched());

        // Case-sensitive rule check
        State sensitiveState = new State();
        sensitiveState.enabled = true;
        FilterRule sensitive = new FilterRule("VIP*Drop");
        sensitive.caseSensitive = true;
        sensitiveState.rules.add(sensitive);

        assertTrue(MessageFilterEngine.evaluate(sensitiveState, groupMessage(-1002L, 11L, "VIP flash Drop")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(sensitiveState, groupMessage(-1002L, 11L, "vip flash drop")).isMatched());
    }

    @Test
    public void importerJoinsPlainTextWithPipeDoesNotFallThroughDuplicateJsonAndGlobsScaleLinearly() {
        MessageFilterConfig.resetForTests(new State());
        ImportResult plainRes = FilterListImporter.importFromTextOrJson(
                "casino\nhitclub\nfree_bonus\n", "Plain");
        assertEquals(1, plainRes.rulesAdded);

        State st = MessageFilterConfig.getMutableCopy();
        st.enabled = true;
        st.rules.get(0).enabled = true;
        assertEquals("casino|hitclub|free_bonus", st.rules.get(0).pattern);
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 10L, "Play HITCLUB now")).isMatched());

        // Duplicate TeleVip JSON must NOT fall through into plain-text keyword parsing
        String jsonExport = MessageFilterConfig.exportJson(st);
        int ruleCountBefore = MessageFilterConfig.getState().rules.size();
        ImportResult dupJson = FilterListImporter.importFromTextOrJson(jsonExport, "Dup");
        assertEquals(0, dupJson.totalAdded());
        assertEquals(1, dupJson.duplicatesSkipped);
        assertEquals(ruleCountBefore, MessageFilterConfig.getState().rules.size());

        // Single-pass glob edge cases + linear-time scaling
        assertTrue(MessageFilterEngine.matchesGlobSubstring("abc", ""));
        assertTrue(MessageFilterEngine.matchesGlobSubstring("abc", "*"));
        assertTrue(MessageFilterEngine.matchesGlobSubstring("axxb", "a*b"));
        assertTrue(MessageFilterEngine.matchesGlobSubstring("axc", "a?c"));
        assertTrue(MessageFilterEngine.matchesGlobSubstring("xxayybyycz", "a*b*c"));
        assertTrue(MessageFilterEngine.matchesGlobSubstring("aab", "ab"));
        assertTrue(MessageFilterEngine.matchesGlobSubstring("abac", "ac"));
        assertFalse(MessageFilterEngine.matchesGlobSubstring("ab", "a?b"));

        String longA = "a".repeat(20_000);
        long t0 = System.nanoTime();
        assertFalse(MessageFilterEngine.matchesGlobSubstring(longA, "a*b"));
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue("Expected linear glob scan under 250ms, took " + elapsedMs + "ms", elapsedMs < 250L);
    }

    @Test
    public void localHiddenMessagesScopesByAccountAndDialogAndCompiledEvaluatorSharesConfig() {
        LocalHiddenMessagesStore.setTestStorage(new JsonConfigStore.InMemoryStorage());
        try {
            LocalHiddenMessagesStore.hide(0, -100123L, 55);
            assertTrue(LocalHiddenMessagesStore.hasHiddenInDialog(0, -100123L));
            assertFalse(LocalHiddenMessagesStore.hasHiddenInDialog(1, -100123L));
            assertFalse(LocalHiddenMessagesStore.hasHiddenInDialog(0, -100999L));
            LocalHiddenMessagesStore.clearAll();
            assertFalse(LocalHiddenMessagesStore.hasHiddenInDialog(0, -100123L));
        } finally {
            LocalHiddenMessagesStore.resetForTests();
        }

        State st = new State();
        st.enabled = true;
        FilterRule r = new FilterRule("promo");
        r.ensureDefaults();
        st.rules.add(r);
        MessageFilterEngine.CompiledEvaluator eval = MessageFilterEngine.compile(st);
        assertTrue(eval.evaluate(groupMessage(-1001L, 1L, "Special PROMO offer")).isMatched());
        assertFalse(eval.evaluate(groupMessage(-1001L, 2L, "Normal message")).isMatched());
    }

    @Test
    public void extractSuggestedTokensSupportsCjkPunctuationAndBoundedChunks() {
        MessageSnapshot cjkSnap = groupMessage(-1001L, 1L, "免费广告，点击诈骗链接！优惠券");
        List<String> cjkTokens = MessageFilterEngine.extractSuggestedTokens(cjkSnap);
        assertTrue(cjkTokens.contains("免费广告"));
        assertTrue(cjkTokens.contains("点击诈骗链接"));
        assertTrue(cjkTokens.contains("优惠券"));

        String continuousCjk = "这是一段没有任何标点符号的超长连续中文垃圾广告宣传内容测试字符串";
        MessageSnapshot longCjkSnap = groupMessage(-1001L, 2L, continuousCjk);
        List<String> longTokens = MessageFilterEngine.extractSuggestedTokens(longCjkSnap);
        assertFalse(longTokens.isEmpty());
        for (String tok : longTokens) {
            assertTrue("Token exceeded max length: " + tok, tok.length() >= 2 && tok.length() <= 24);
        }
    }

    @Test
    public void needsFeedHooksIncludesLocalHiddenMessagesWithoutEnablingRuntimeFilters() {
        State disabled = new State();
        disabled.enabled = false;
        assertFalse(MessageFilterHooks.isRuntimeActive(disabled));
        assertFalse(MessageFilterHooks.needsFeedHooks(disabled, 0));
        assertTrue(MessageFilterHooks.needsFeedHooks(disabled, 1));
        assertFalse(MessageFilterHooks.isRuntimeActive(disabled));

        State enabledNoWork = new State();
        enabledNoWork.enabled = true;
        enabledNoWork.hideBlockedUsers = false;
        assertFalse(MessageFilterHooks.isRuntimeActive(enabledNoWork));
        assertFalse(MessageFilterHooks.needsFeedHooks(enabledNoWork, 0));
        assertTrue(MessageFilterHooks.needsFeedHooks(enabledNoWork, 1));

        State enabledWithWork = new State();
        enabledWithWork.enabled = true;
        enabledWithWork.hideBlockedUsers = true;
        assertTrue(MessageFilterHooks.isRuntimeActive(enabledWithWork));
        assertTrue(MessageFilterHooks.needsFeedHooks(enabledWithWork, 0));
    }
}
