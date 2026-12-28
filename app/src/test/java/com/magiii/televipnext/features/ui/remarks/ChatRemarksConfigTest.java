package com.magiii.televipnext.features.ui.remarks;

import com.magiii.televipnext.core.config.JsonConfigStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatRemarksConfigTest {

    @Before
    public void setUp() {
        ChatRemarksConfig.setTestStorage(new JsonConfigStore.InMemoryStorage());
    }

    @After
    public void tearDown() {
        ChatRemarksConfig.resetForTests();
    }

    @Test
    public void crudSanitizesRemarksIsolatesAccountsAndClearsOnBlank() {
        assertFalse(ChatRemarksConfig.isActive());
        assertNull(ChatRemarksConfig.getRemark(0, -100123456L));

        AtomicInteger listenerCalls = new AtomicInteger(0);
        ChatRemarksConfig.addListener(listenerCalls::incrementAndGet);

        ChatRemarksConfig.setRemark(0, -100123456L, "  学习群\n\t2026  ");
        assertTrue(ChatRemarksConfig.isActive());
        assertEquals("学习群 2026", ChatRemarksConfig.getRemark(0, -100123456L));
        assertNull("Account 1 must stay isolated from account 0", ChatRemarksConfig.getRemark(1, -100123456L));
        assertEquals(1, listenerCalls.get());

        // Setting the exact same value is a no-op
        ChatRemarksConfig.setRemark(0, -100123456L, "学习群 2026");
        assertEquals(1, listenerCalls.get());

        // Account 1 independent remark
        ChatRemarksConfig.setRemark(1, -100123456L, "Work Channel");
        assertEquals("Work Channel", ChatRemarksConfig.getRemark(1, -100123456L));
        assertEquals(2, ChatRemarksConfig.countAll());

        // Blank clears only that account's entry
        ChatRemarksConfig.setRemark(0, -100123456L, "   \n  ");
        assertNull(ChatRemarksConfig.getRemark(0, -100123456L));
        assertEquals("Work Channel", ChatRemarksConfig.getRemark(1, -100123456L));

        // Clear all for account 1
        ChatRemarksConfig.clearAllRemarks(1);
        assertEquals(0, ChatRemarksConfig.countAll());
        assertFalse(ChatRemarksConfig.isActive());
    }

    @Test
    public void sanitizeCapsLengthWithoutSplittingSurrogatePair() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 79; i++) sb.append('a');
        sb.append("\uD83D\uDE00"); // 2-char emoji straddling 80-char boundary
        String clean = ChatRemarksConfig.sanitizeRemark(sb.toString());
        assertEquals(79, clean.length());
        assertFalse(Character.isHighSurrogate(clean.charAt(clean.length() - 1)));
    }

    @Test
    public void formatDisplayNameRespectsMasterAndShowOriginalToggles() {
        ChatRemarksConfig.setRemark(0, -100555L, "学习群");
        assertEquals("学习群", ChatRemarksConfig.formatDisplayName(0, -100555L, "高二干货资料群"));

        ChatRemarksConfig.setShowOriginalEnabled(true);
        assertEquals("学习群 (高二干货资料群)", ChatRemarksConfig.formatDisplayName(0, -100555L, "高二干货资料群"));
        assertEquals("学习群", ChatRemarksConfig.formatDisplayName(0, -100555L, "学习群"));
        assertEquals("学习群", ChatRemarksConfig.formatDisplayName(0, -100555L, ""));

        ChatRemarksConfig.setEnabled(false);
        assertNull(ChatRemarksConfig.formatDisplayName(0, -100555L, "高二干货资料群"));
        assertEquals("学习群", ChatRemarksConfig.getStoredRemark(0, -100555L));
    }

    @Test
    public void searchMatchesCaseAndDiacriticInsensitivelyPerAccount() {
        ChatRemarksConfig.setRemark(0, -1001L, "Nhóm Học Tập Toán");
        ChatRemarksConfig.setRemark(0, -1002L, "Đồ án cuối kỳ");
        ChatRemarksConfig.setRemark(0, -1003L, "学习群");
        ChatRemarksConfig.setRemark(1, -1004L, "Học Tập Acc 1");

        List<Long> r1 = ChatRemarksConfig.findMatchingDialogIds(0, "hoc tap");
        assertEquals(Collections.singletonList(-1001L), r1);

        List<Long> r2 = ChatRemarksConfig.findMatchingDialogIds(0, "do an");
        assertEquals(Collections.singletonList(-1002L), r2);

        List<Long> r3 = ChatRemarksConfig.findMatchingDialogIds(0, "学习");
        assertEquals(Collections.singletonList(-1003L), r3);

        Map<Long, String> acc0 = ChatRemarksConfig.getRemarksForAccount(0);
        assertEquals(Arrays.asList(-1001L, -1002L, -1003L), new java.util.ArrayList<>(acc0.keySet()));
    }

    @Test
    public void badgeAndSummaryLabelsAndJsonNormalizationWork() {
        ChatRemarksConfig.setRemark(0, 42L, "Very Long Custom Chat Alias Name");
        String badge = ChatRemarksConfig.badgeLabelForChat(0, 42L);
        assertTrue(badge.endsWith("\u2026"));
        assertTrue(badge.length() <= 16);

        assertEquals("Off", ChatRemarksConfig.formatSummaryLabel(false, 3, "Off", "None", "%d set"));
        assertEquals("None", ChatRemarksConfig.formatSummaryLabel(true, 0, "Off", "None", "%d set"));
        assertEquals("3 set", ChatRemarksConfig.formatSummaryLabel(true, 3, "Off", "None", "%d set"));

        String raw = "{\"schemaVersion\":1,\"remarks\":{\"0:-10099\":\"  Keep Me  \",\"badkey\":\"x\",\"0:0\":\"zero\",\"0:55\":\"   \"}}";
        ChatRemarksConfig.State parsed = ChatRemarksConfig.parseFromJson(raw);
        assertEquals(1, parsed.remarks.size());
        assertEquals("Keep Me", parsed.remarks.get("0:-10099"));
    }

    @Test
    public void isActiveRemainsFalseWhenEnabledWithZeroRemarks() {
        ChatRemarksConfig.setEnabled(true);
        assertEquals(0, ChatRemarksConfig.countAll());
        assertFalse(ChatRemarksConfig.isActive());

        ChatRemarksConfig.setRemark(0, -100777L, "Dev Group");
        assertEquals(1, ChatRemarksConfig.countAll());
        assertTrue(ChatRemarksConfig.isActive());

        ChatRemarksConfig.clearRemark(0, -100777L);
        assertEquals(0, ChatRemarksConfig.countAll());
        assertFalse(ChatRemarksConfig.isActive());
    }

    @Test
    public void searchListMutationInjectsRemarkedGroupsRenamesMatchesAndPrunesOnClearOrChange() {
        ChatRemarksConfig.setRemark(0, -1001L, "学习交流群");
        ChatRemarksConfig.setRemark(0, -1002L, "Nhóm Dự Án");
        ChatRemarksConfig.setRemark(0, 500L, "Boss Ali");

        java.util.Map<Long, String> fakeDb = new java.util.HashMap<>();
        fakeDb.put(-1001L, "Original Tech Group");
        fakeDb.put(-1002L, "Project Chat");
        fakeDb.put(500L, "Ali Khan");
        fakeDb.put(-1003L, "Unremarked Group");

        java.util.ArrayList<Object> srList = new java.util.ArrayList<>();
        java.util.ArrayList<Object> srnList = new java.util.ArrayList<>();
        ChatRemarksHooks.SearchState st = new ChatRemarksHooks.SearchState();

        // 1. Native search returned 0 hits for Chinese remark -> remarked group MUST be injected
        boolean mutated = ChatRemarksHooks.applyRemarksToSearchLists(
                0, "学习", 1, ChatRemarksConfig.getVersion(),
                srList, srnList, st,
                obj -> (Long) obj,
                obj -> fakeDb.getOrDefault((Long) obj, ""),
                did -> fakeDb.containsKey(did) ? did : null,
                did -> false,
                (display, q) -> display);
        assertTrue(mutated);
        assertEquals(Collections.singletonList(-1001L), srList);
        assertEquals(Collections.singletonList("学习交流群"), srnList);

        // 2. Repeated call with identical state is a no-op
        assertFalse(ChatRemarksHooks.applyRemarksToSearchLists(
                0, "学习", 1, ChatRemarksConfig.getVersion(),
                srList, srnList, st,
                obj -> (Long) obj,
                obj -> fakeDb.getOrDefault((Long) obj, ""),
                did -> fakeDb.containsKey(did) ? did : null,
                did -> false,
                (display, q) -> display));

        // 3. In-place clear() on the same ArrayList reference invalidates cache via modCount
        srList.clear();
        srnList.clear();
        boolean reInjected = ChatRemarksHooks.applyRemarksToSearchLists(
                0, "学习", 1, ChatRemarksConfig.getVersion(),
                srList, srnList, st,
                obj -> (Long) obj,
                obj -> fakeDb.getOrDefault((Long) obj, ""),
                did -> fakeDb.containsKey(did) ? did : null,
                did -> false,
                (display, q) -> display);
        assertTrue(reInjected);
        assertEquals(Collections.singletonList(-1001L), srList);

        // 4. Changing query prunes old injected group and injects new diacritic-insensitive match
        boolean switched = ChatRemarksHooks.applyRemarksToSearchLists(
                0, "du an", 1, ChatRemarksConfig.getVersion(),
                srList, srnList, st,
                obj -> (Long) obj,
                obj -> fakeDb.getOrDefault((Long) obj, ""),
                did -> fakeDb.containsKey(did) ? did : null,
                did -> false,
                (display, q) -> display);
        assertTrue(switched);
        assertEquals(Collections.singletonList(-1002L), srList);
        assertEquals(Collections.singletonList("Nhóm Dự Án"), srnList);

        // 5. Existing native match gets renamed without duplicating, even if srnList was initially shorter
        srList.clear();
        srnList.clear();
        srList.add(-1001L);
        srList.add(-1003L);
        boolean renamed = ChatRemarksHooks.applyRemarksToSearchLists(
                0, "学习", 2, ChatRemarksConfig.getVersion(),
                srList, srnList, st,
                obj -> (Long) obj,
                obj -> fakeDb.getOrDefault((Long) obj, ""),
                did -> fakeDb.containsKey(did) ? did : null,
                did -> false,
                (display, q) -> display);
        assertTrue(renamed);
        assertEquals(Arrays.asList(-1001L, -1003L), srList);
        assertEquals("学习交流群", srnList.get(0));
        assertNull(srnList.get(1));

        // 6. Hidden chats are never injected
        srList.clear();
        srnList.clear();
        ChatRemarksHooks.applyRemarksToSearchLists(
                0, "boss", 3, ChatRemarksConfig.getVersion(),
                srList, srnList, st,
                obj -> (Long) obj,
                obj -> fakeDb.getOrDefault((Long) obj, ""),
                did -> fakeDb.containsKey(did) ? did : null,
                did -> did == 500L,
                (display, q) -> display);
        assertTrue(srList.isEmpty());

        // 7. Clearing query prunes all previously injected entries
        srList.add(-1001L);
        srnList.add("学习交流群");
        st.injectedIds.add(-1001L);
        ChatRemarksHooks.applyRemarksToSearchLists(
                0, "", 4, ChatRemarksConfig.getVersion(),
                srList, srnList, st,
                obj -> (Long) obj,
                obj -> fakeDb.getOrDefault((Long) obj, ""),
                did -> fakeDb.containsKey(did) ? did : null,
                did -> false,
                (display, q) -> display);
        assertTrue(srList.isEmpty());
        assertTrue(srnList.isEmpty());
    }
}
