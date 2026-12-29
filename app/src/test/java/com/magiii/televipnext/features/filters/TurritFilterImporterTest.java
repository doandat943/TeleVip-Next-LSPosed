package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ImportResult;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ShadowBanEntry;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchKind;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MatchResult;
import com.magiii.televipnext.features.filters.MessageFilterEngine.MessageSnapshot;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TurritFilterImporterTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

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
        snap.messageId = 101;
        snap.senderId = senderId;
        snap.privateChat = dialogId > 0L;
        snap.text = text;
        return snap;
    }

    private static MessageSnapshot channelMessage(long dialogId, String text) {
        MessageSnapshot snap = groupMessage(dialogId, dialogId, text);
        snap.broadcastChannel = true;
        return snap;
    }

    private static File writeUtf8(File file, String content) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            assertTrue(parent.mkdirs());
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    @Test
    public void rulesResultParsingMapsStatusLabelsScopesEntityIdsAndIgnoresAdFilterCache() {
        String shieldJson = "{"
                + "\"upgradeList\":["
                + "  {"
                + "    \"ruleId\":101,\"idx\":1,\"status\":1,\"removed\":false,\"recommend\":0,"
                + "    \"maskwords\":[\"casino\",\"betting\"],"
                + "    \"entityInfo\":{\"dialogFlag\":4,\"entityIds\":[]}"
                + "  },"
                + "  {"
                + "    \"ruleId\":102,\"idx\":2,\"status\":0,\"removed\":false,\"recommend\":1,"
                + "    \"maskwords\":[\"sponsored\"],"
                + "    \"entityInfo\":{\"dialogFlag\":8,\"entityIds\":[]}"
                + "  },"
                + "  {"
                + "    \"ruleId\":103,\"idx\":3,\"status\":1,\"removed\":true,\"recommend\":0,"
                + "    \"maskwords\":[\"deleted_word\"],"
                + "    \"entityInfo\":{\"dialogFlag\":12,\"entityIds\":[]}"
                + "  },"
                + "  {"
                + "    \"ruleId\":104,\"idx\":4,\"status\":1,\"removed\":false,"
                + "    \"maskwords\":[],"
                + "    \"entityInfo\":{\"dialogFlag\":12,\"entityIds\":[]}"
                + "  },"
                + "  {"
                + "    \"ruleId\":105,\"removed\":false,"
                + "    \"maskwords\":[\"vip_promo\"],"
                + "    \"entityInfo\":{\"dialogFlag\":12,\"entityIds\":[-100555111222]}"
                + "  },"
                + "  {"
                + "    \"removed\":false,"
                + "    \"maskwords\":[\"private_offer\"],"
                + "    \"entityInfo\":{\"dialogFlag\":0,\"entityIds\":[-100777888999, 424242, 0]}"
                + "  },"
                + "  {"
                + "    \"ruleId\":107,\"idx\":7,\"status\":1,"
                + "    \"maskwords\":[\"dm_spam\"],"
                + "    \"entityInfo\":{\"dialogFlag\":3,\"entityIds\":[]}"
                + "  },"
                + "  {"
                + "    \"ruleId\":108,"
                + "    \"maskwords\":[\"default_scope_word\"]"
                + "  }"
                + "],"
                + "\"adFilterCache\":{\"excludedPeers\":[-100999000111, -100999000222]}"
                + "}";

        Map<Long, String> titles = new HashMap<>();
        titles.put(-100555111222L, "Deals Channel");
        titles.put(-100777888999L, "Tech Group");
        titles.put(424242L, "Alice");

        State state = new State();
        assertTrue(TurritFilterImporter.isTurritJson(shieldJson));
        ImportResult res = TurritFilterImporter.importFromJson(shieldJson, state, titles::get);

        assertEquals(6, res.rulesAdded);
        assertEquals(0, res.shadowBansAdded);
        assertEquals(0, res.exclusionsAdded);
        assertFalse("Importer must not auto-enable master state", state.enabled);
        assertTrue("adFilterCache.excludedPeers must NOT touch global whitelistedChats",
                state.whitelistedChats.isEmpty());
        assertEquals(6, state.rules.size());

        // Rule 0: dialogFlag=4 -> GROUPS, status=1 -> enabled, idx=1 -> "Turrit #1"
        FilterRule r0 = state.rules.get(0);
        assertEquals("Turrit #1", r0.label);
        assertTrue(r0.enabled);
        assertFalse(r0.caseSensitive);
        assertEquals(MessageFilterConfig.SCOPE_GROUPS, r0.chatScopeMask);
        assertTrue(r0.includedChats.isEmpty());
        assertEquals("casino|betting", r0.pattern);

        // Rule 1: dialogFlag=8 -> CHANNELS, status=0 -> disabled, recommend=1 -> "Turrit Preset"
        FilterRule r1 = state.rules.get(1);
        assertEquals("Turrit Preset", r1.label);
        assertFalse(r1.enabled);
        assertEquals(MessageFilterConfig.SCOPE_CHANNELS, r1.chatScopeMask);

        // Rule 2 (ruleId 105, no idx, status null -> enabled): dialogFlag=12 -> GROUPS|CHANNELS + includedChat
        FilterRule r2 = state.rules.get(2);
        assertEquals("Turrit #105", r2.label);
        assertTrue(r2.enabled);
        assertEquals(MessageFilterConfig.SCOPE_GROUPS | MessageFilterConfig.SCOPE_CHANNELS, r2.chatScopeMask);
        assertTrue(r2.includesChat(-100555111222L));
        assertEquals("Deals Channel", r2.getIncludedChatTitle(-100555111222L));

        // Rule 3 (no idx, no ruleId -> "Turrit"): dialogFlag=0 + entityIds -> SCOPE_NONE (explicit chats only)
        FilterRule r3 = state.rules.get(3);
        assertEquals("Turrit", r3.label);
        assertTrue(r3.enabled);
        assertEquals(MessageFilterConfig.SCOPE_NONE, r3.getEffectiveChatScopeMask());
        assertEquals(2, r3.getIncludedChats().size());
        assertTrue(r3.includesChat(-100777888999L));
        assertEquals("Tech Group", r3.getIncludedChatTitle(-100777888999L));
        assertTrue(r3.includesChat(424242L));
        assertEquals("Alice", r3.getIncludedChatTitle(424242L));

        // Rule 4: dialogFlag=3 (bits 1|2) -> SCOPE_PRIVATE
        FilterRule r4 = state.rules.get(4);
        assertEquals("Turrit #7", r4.label);
        assertEquals(MessageFilterConfig.SCOPE_PRIVATE, r4.chatScopeMask);

        // Rule 5: no entityInfo -> SCOPE_DEFAULT
        FilterRule r5 = state.rules.get(5);
        assertEquals("Turrit #108", r5.label);
        assertEquals(MessageFilterConfig.SCOPE_DEFAULT, r5.chatScopeMask);

        // Verify engine scope enforcement on imported rules
        state.enabled = true;
        // r3 (dialogFlag=0, explicit includedChats): matches -100777888999, ignores other group
        assertEquals(MatchKind.CHAT_RULE,
                MessageFilterEngine.evaluate(state, groupMessage(-100777888999L, 1L, "private_offer here")).kind);
        assertFalse(MessageFilterEngine.evaluate(state, groupMessage(-100888L, 1L, "private_offer here")).isMatched());
        // r0 (GROUPS only): matches group, ignores channel
        assertTrue(MessageFilterEngine.evaluate(state, groupMessage(-100888L, 1L, "play casino")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(state, channelMessage(-100888L, "play casino")).isMatched());
        // r1 (status=0 disabled): does NOT match channel
        assertFalse(MessageFilterEngine.evaluate(state, channelMessage(-100888L, "sponsored ad")).isMatched());
        // r4 (PRIVATE only): matches DM, ignores group
        assertTrue(MessageFilterEngine.evaluate(state, groupMessage(999L, 999L, "dm_spam alert")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(state, groupMessage(-100888L, 1L, "dm_spam alert")).isMatched());
        // Re-importing the exact same JSON is idempotent (0 added, 6 duplicates)
        ImportResult dup = TurritFilterImporter.importFromJson(shieldJson, state, titles::get);
        assertEquals(0, dup.totalAdded());
        assertEquals(6, dup.duplicatesSkipped);
    }

    @Test
    public void literalKeywordEncodingPreservesExactMatchingWithoutFalseSplits() {
        // Normal keywords stay untouched
        assertEquals("spam", TurritFilterImporter.encodeLiteralKeywordForTeleVip("spam"));
        assertEquals("/already-slashed/", TurritFilterImporter.encodeLiteralKeywordForTeleVip("/already-slashed/"));
        assertEquals("a+b(c)[d]", TurritFilterImporter.encodeLiteralKeywordForTeleVip("a+b(c)[d]"));

        // Keywords with tokenizer delimiters, wildcards, or backslashes contain ZERO delimiter chars
        String[] specialInputs = {
                "foo|bar",
                "a,b;c",
                "你好，世界；测试",
                "/already-slashed/",
                "a+b(c)[d]",
                "promo*vip?",
                "line1\r\nline2",
                "path\\name"
        };
        for (String kw : specialInputs) {
            String encoded = TurritFilterImporter.encodeLiteralKeywordForTeleVip(kw);
            assertFalse("Encoded token must not contain delimiter: " + encoded,
                    encoded.matches(".*[|,，;；\\r\\n].*"));
            List<String> tokens = MessageFilterConfig.parseKeywordTokens(encoded);
            assertEquals("Must stay single token for: " + kw, 1, tokens.size());
            assertEquals(encoded, MessageFilterConfig.joinKeywordTokens(tokens));
        }

        String shieldJson = "{"
                + "\"upgradeList\":[{"
                + "  \"ruleId\":200,\"status\":1,\"removed\":false,"
                + "  \"maskwords\":["
                + "    \"foo|bar\","
                + "    \"a,b;c\","
                + "    \"你好，世界；测试\","
                + "    \"/already-slashed/\","
                + "    \"a+b(c)[d]\","
                + "    \"promo*vip?\","
                + "    \"line1\\r\\nline2\","
                + "    \"path\\\\name\""
                + "  ]"
                + "}]"
                + "}";

        State st = enabledState();
        ImportResult res = TurritFilterImporter.importFromJson(shieldJson, st, null);
        assertEquals(1, res.rulesAdded);
        FilterRule rule = st.rules.get(0);

        // Tokenizer preserves exact 8 tokens (zero false splits) and round-trips cleanly
        List<String> parsedTokens = MessageFilterConfig.parseKeywordTokens(rule.pattern);
        assertEquals(8, parsedTokens.size());
        assertEquals(rule.pattern, MessageFilterConfig.joinKeywordTokens(parsedTokens));

        // Exact literal substring matches (case-insensitive)
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "prefix FOO|BAR suffix")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "values a,b;c end")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "消息：你好，世界；测试！")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "see /already-slashed/ path")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "expr a+b(c)[d] ok")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "exact promo*vip? code")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "head line1\r\nline2 tail")).isMatched());
        assertTrue(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "open path\\name now")).isMatched());

        // Partial fragments or wildcard expansions must NOT falsely match
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "only foo here")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "only bar here")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "only a and b here")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "只有你好没有后面")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "already-slashed without slashes")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "aaab(c)d")).isMatched());
        assertFalse("Escaped glob wildcards must not act as wildcards",
                MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "promo123vipX")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "only line1 here")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(st, groupMessage(-1001L, 1L, "pathname without slash")).isMatched());

        // TeleVip JSON export/import roundtrip preserves exact matching
        String exported = MessageFilterConfig.exportJson(st);
        State roundtripped = enabledState();
        ImportResult rt = MessageFilterConfig.importIntoState(roundtripped, exported);
        assertEquals(1, rt.rulesAdded);
        assertTrue(MessageFilterEngine.evaluate(roundtripped, groupMessage(-1001L, 1L, "foo|bar")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(roundtripped, groupMessage(-1001L, 1L, "foo")).isMatched());

        // Mixed escaped literal wildcard + real unescaped wildcard works in engine
        State mixedState = enabledState();
        mixedState.rules.add(new FilterRule("2\\*3*end"));
        assertTrue(MessageFilterEngine.evaluate(mixedState, groupMessage(-1001L, 1L, "calc 2*3 equals end")).isMatched());
        assertFalse(MessageFilterEngine.evaluate(mixedState, groupMessage(-1001L, 1L, "calc 2993 equals end")).isMatched());
    }

    @Test
    public void userConfigBannedInfoImportsNormalizesAndDeduplicatesShadowBans() {
        String userConfigJson = "{"
                + "\"bannedInfo\":{"
                + "  \"bannedList\":["
                + "    {\"bannedUnitList\":["
                + "      {\"id\":123456789,\"name\":\"Spammer One\"},"
                + "      {\"id\":-1001987654321,\"name\":\"Ad Channel\"},"
                + "      {\"id\":0,\"name\":\"Invalid Zero\"}"
                + "    ]},"
                + "    {\"bannedUnitList\":["
                + "      {\"id\":123456789,\"name\":\"Duplicate Spammer\"},"
                + "      {\"id\":555666777,\"name\":\"\"}"
                + "    ]}"
                + "  ]"
                + "}"
                + "}";

        State st = enabledState();
        st.shadowBans.add(new ShadowBanEntry(999111L, "existing", "Existing User"));

        assertTrue(TurritFilterImporter.isTurritJson(userConfigJson));
        ImportResult res = TurritFilterImporter.importFromJson(userConfigJson, st,
                id -> id == 555666777L ? "Resolved Peer" : null);

        assertEquals(0, res.rulesAdded);
        assertEquals(3, res.shadowBansAdded);
        assertEquals(1, res.duplicatesSkipped);
        assertEquals(1, res.invalidSkipped);
        assertEquals(4, st.shadowBans.size());

        assertTrue(st.isShadowBanned(123456789L));
        assertTrue(st.isShadowBanned(1987654321L));
        assertTrue(st.isShadowBanned(-1001987654321L));
        assertTrue(st.isShadowBanned(555666777L));

        assertEquals("Spammer One", findShadowBan(st, 123456789L).displayName);
        assertEquals("Ad Channel", findShadowBan(st, 1987654321L).displayName);
        assertEquals("Resolved Peer", findShadowBan(st, 555666777L).displayName);

        // Engine blocks messages from imported shadow-banned users and channels
        MatchResult hit = MessageFilterEngine.evaluate(st, groupMessage(-1001L, 123456789L, "innocent message"));
        assertEquals(MatchKind.SHADOW_BAN, hit.kind);

        // Re-import skips all 4 valid entries (including the in-payload duplicate) as duplicates
        ImportResult second = TurritFilterImporter.importFromJson(userConfigJson, st, null);
        assertEquals(0, second.totalAdded());
        assertEquals(4, second.duplicatesSkipped);
        assertEquals(1, second.invalidSkipped);
    }

    @Test
    public void filterListImporterAutoDetectsTurritJsonWithoutBreakingTeleVipOrPlainText() {
        MessageFilterConfig.resetForTests(new State());

        // 1. Turrit RulesResult JSON (with UTF-8 BOM)
        String turritShield = "\uFEFF{\"upgradeList\":[{\"ruleId\":1,\"status\":1,\"maskwords\":[\"turrit_ad\"]}]}";
        ImportResult r1 = FilterListImporter.importFromTextOrJson(turritShield, "File");
        assertEquals(1, r1.rulesAdded);
        assertEquals(1, MessageFilterConfig.getState().rules.size());

        // Re-importing same Turrit JSON must NOT fall through into plain-text wordlist import
        ImportResult r1Dup = FilterListImporter.importFromTextOrJson(turritShield, "File");
        assertEquals(0, r1Dup.totalAdded());
        assertEquals(1, r1Dup.duplicatesSkipped);
        assertEquals(1, MessageFilterConfig.getState().rules.size());

        // 2. Turrit UserConfig JSON
        String turritUsers = "{\"bannedInfo\":{\"bannedList\":[{\"bannedUnitList\":[{\"id\":777888,\"name\":\"BadUser\"}]}]}}";
        ImportResult r2 = FilterListImporter.importFromTextOrJson(turritUsers, "File");
        assertEquals(1, r2.shadowBansAdded);
        assertTrue(MessageFilterConfig.getState().isShadowBanned(777888L));

        // 3. Existing TeleVip JSON import still works
        String teleVipJson = "{\"rules\":[{\"pattern\":\"televip_word\"}],\"shadowBans\":[{\"peerId\":333444,\"displayName\":\"TV Ban\"}]}";
        ImportResult r3 = FilterListImporter.importFromTextOrJson(teleVipJson, "File");
        assertEquals(1, r3.rulesAdded);
        assertEquals(1, r3.shadowBansAdded);
        assertTrue(MessageFilterConfig.getState().isShadowBanned(333444L));

        // 4. Existing plain-text wordlist import still works
        ImportResult r4 = FilterListImporter.importFromTextOrJson("# comment\nplain_one\nplain_two\n", "Plain");
        assertEquals(1, r4.rulesAdded);
        assertEquals(3, MessageFilterConfig.getState().rules.size());

        // Verify non-Turrit JSON is not misidentified
        assertFalse(TurritFilterImporter.isTurritJson(teleVipJson));
        assertFalse(TurritFilterImporter.isTurritJson("plain text"));
        assertFalse(TurritFilterImporter.isTurritJson("[1,2,3]"));
        assertFalse(TurritFilterImporter.isTurritJson("{\"other\":true}"));
    }

    @Test
    public void discoverAndImportLocalTurritFilesOrdersAccountsAndIgnoresNonNumericDirs() throws Exception {
        File filesDir = tmp.newFolder("files");
        assertFalse(TurritFilterImporter.hasLocalTurritFiles(filesDir));
        assertTrue(TurritFilterImporter.discoverLocalTurritFiles(filesDir).isEmpty());
        assertFalse(TurritFilterImporter.hasLocalTurritFiles(null));

        // Root (account 0)
        File rootShield = writeUtf8(new File(filesDir, "turrit/shield"),
                "{\"upgradeList\":[{\"ruleId\":1,\"idx\":0,\"status\":1,\"maskwords\":[\"acc0_word\"]}]}");
        File rootUserCfg = writeUtf8(new File(filesDir, "user_config"),
                "{\"bannedInfo\":{\"bannedList\":[{\"bannedUnitList\":[{\"id\":10001,\"name\":\"RootBan\"}]}]}}");

        // Account 1, Account 2, Account 10 (verify numeric sort: 0 -> 1 -> 2 -> 10)
        File acc2Shield = writeUtf8(new File(filesDir, "account2/turrit/shield"),
                "{\"upgradeList\":[{\"ruleId\":2,\"idx\":2,\"status\":1,\"maskwords\":[\"acc2_word\"]}]}");
        File acc1UserCfg = writeUtf8(new File(filesDir, "account1/user_config"),
                "{\"bannedInfo\":{\"bannedList\":[{\"bannedUnitList\":[{\"id\":10002,\"name\":\"Acc1Ban\"},{\"id\":10001,\"name\":\"DupRootBan\"}]}]}}");
        File acc10Shield = writeUtf8(new File(filesDir, "account10/turrit/shield"),
                "{\"upgradeList\":[{\"ruleId\":10,\"idx\":10,\"status\":1,\"maskwords\":[\"acc10_word\"]}]}");
        // Valid JSON user_config without bannedInfo (should be skipped cleanly)
        File acc2UserCfg = writeUtf8(new File(filesDir, "account2/user_config"),
                "{\"someSetting\":true}");

        // Non-numeric & invalid account dirs that MUST be ignored
        writeUtf8(new File(filesDir, "account_tmp/turrit/shield"),
                "{\"upgradeList\":[{\"ruleId\":99,\"status\":1,\"maskwords\":[\"ignored_tmp\"]}]}");
        writeUtf8(new File(filesDir, "account0/turrit/shield"),
                "{\"upgradeList\":[{\"ruleId\":98,\"status\":1,\"maskwords\":[\"ignored_acc0\"]}]}");
        writeUtf8(new File(filesDir, "account-1/user_config"),
                "{\"bannedInfo\":{\"bannedList\":[{\"bannedUnitList\":[{\"id\":99999,\"name\":\"Ignored\"}]}]}}");

        assertTrue(TurritFilterImporter.hasLocalTurritFiles(filesDir));
        List<File> discovered = TurritFilterImporter.discoverLocalTurritFiles(filesDir);
        assertEquals(6, discovered.size());
        assertEquals(rootShield, discovered.get(0));
        assertEquals(rootUserCfg, discovered.get(1));
        assertEquals(acc1UserCfg, discovered.get(2));
        assertEquals(acc2Shield, discovered.get(3));
        assertEquals(acc2UserCfg, discovered.get(4));
        assertEquals(acc10Shield, discovered.get(5));

        State target = new State();
        ImportResult res = TurritFilterImporter.importFromLocalFiles(filesDir, target, null);
        assertEquals(3, res.rulesAdded);
        assertEquals(2, res.shadowBansAdded);
        assertEquals(1, res.duplicatesSkipped);
        assertEquals(0, res.invalidSkipped);

        assertEquals("acc0_word", target.rules.get(0).pattern);
        assertEquals("Turrit #0", target.rules.get(0).label);
        assertEquals("acc2_word", target.rules.get(1).pattern);
        assertEquals("acc10_word", target.rules.get(2).pattern);
        assertTrue(target.isShadowBanned(10001L));
        assertTrue(target.isShadowBanned(10002L));
        assertFalse(target.isShadowBanned(99999L));
        assertNull(findRuleByPattern(target, "ignored_tmp"));
        assertNull(findRuleByPattern(target, "ignored_acc0"));

        // Re-running importFromLocalFiles is idempotent
        ImportResult res2 = TurritFilterImporter.importFromLocalFiles(filesDir, target, null);
        assertEquals(0, res2.totalAdded());
        assertEquals(6, res2.duplicatesSkipped);

        // Oversized (> 4MB) shield file is safely skipped without OOM
        File bigDir = tmp.newFolder("big_files");
        File bigShield = new File(bigDir, "turrit/shield");
        assertTrue(bigShield.getParentFile().mkdirs());
        try (FileOutputStream fos = new FileOutputStream(bigShield)) {
            byte[] block = new byte[64 * 1024];
            java.util.Arrays.fill(block, (byte) ' ');
            for (int written = 0; written <= TurritFilterImporter.MAX_LOCAL_FILE_BYTES; written += block.length) {
                fos.write(block);
            }
        }
        assertTrue(TurritFilterImporter.hasLocalTurritFiles(bigDir));
        ImportResult bigRes = TurritFilterImporter.importFromLocalFiles(bigDir, new State(), null);
        assertEquals(0, bigRes.totalAdded());

        // importIntoConfigFromLocalFiles persists into MessageFilterConfig without auto-enabling
        MessageFilterConfig.resetForTests(new State());
        ImportResult persisted = TurritFilterImporter.importIntoConfigFromLocalFiles(filesDir, null);
        assertEquals(3, persisted.rulesAdded);
        assertEquals(2, persisted.shadowBansAdded);
        assertFalse(MessageFilterConfig.getState().enabled);
        assertEquals(3, MessageFilterConfig.getState().rules.size());
        assertTrue(MessageFilterConfig.getState().isShadowBanned(10001L));
    }

    private static ShadowBanEntry findShadowBan(State state, long peerId) {
        long norm = MessageFilterConfig.normalizePeerId(peerId);
        for (ShadowBanEntry b : state.shadowBans) {
            if (b != null && b.peerId == norm) return b;
        }
        return null;
    }

    private static FilterRule findRuleByPattern(State state, String pattern) {
        for (FilterRule r : state.rules) {
            if (r != null && pattern.equals(r.pattern)) return r;
        }
        return null;
    }
}
