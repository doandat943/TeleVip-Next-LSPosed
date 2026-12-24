package com.magiii.televipnext.features.ui.profile;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;
import com.magiii.televipnext.telegram.obfuscate.auto.features.ProfileResolver;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GroupContactsFirstTest {

    private static final class StubParticipant {
        final long userId;
        final boolean contact;
        final String name;

        StubParticipant(long userId, boolean contact, String name) {
            this.userId = userId;
            this.contact = contact;
            this.name = name;
        }
    }

    @Test
    public void reorderParticipantsStablyMovesContactsToTopPreservingOrder() {
        List<StubParticipant> list = new ArrayList<>(Arrays.asList(
                new StubParticipant(1, false, "Self"),
                new StubParticipant(2, false, "StrangerOnline"),
                new StubParticipant(3, true, "FriendOnline"),
                new StubParticipant(4, false, "StrangerRecent"),
                new StubParticipant(5, true, "FriendRecent")
        ));

        assertTrue(GroupContactsFirst.reorderParticipantsContactsFirst(list, p -> p.contact));
        assertEquals(Arrays.asList(3L, 5L, 1L, 2L, 4L), extractIds(list));

        // Second pass is strictly idempotent (no-op)
        assertFalse(GroupContactsFirst.reorderParticipantsContactsFirst(list, p -> p.contact));
    }

    @Test
    public void reorderSortedIndicesMovesContactIndicesFirstAndHandlesBounds() {
        List<StubParticipant> participants = Arrays.asList(
                new StubParticipant(10, false, "A"),
                new StubParticipant(20, true, "ContactB"),
                new StubParticipant(30, false, "C"),
                new StubParticipant(40, true, "ContactD")
        );
        // Telegram's online-sorted order: [2(C), 3(ContactD), 0(A), 1(ContactB)]
        List<Integer> sortedIndices = new ArrayList<>(Arrays.asList(2, 3, 0, 1));

        assertTrue(GroupContactsFirst.reorderSortedIndicesContactsFirst(
                sortedIndices, participants, p -> ((StubParticipant) p).contact));
        // Contacts preserve online order [3, 1], non-contacts preserve online order [2, 0]
        assertEquals(Arrays.asList(3, 1, 2, 0), sortedIndices);
        assertFalse(GroupContactsFirst.reorderSortedIndicesContactsFirst(
                sortedIndices, participants, p -> ((StubParticipant) p).contact));
    }

    @Test
    public void mergeNewContactsFirstDeduplicatesAndPrependsUnseenContacts() {
        List<StubParticipant> existing = new ArrayList<>(Arrays.asList(
                new StubParticipant(100, false, "RecentStranger"),
                new StubParticipant(200, true, "RecentFriend")
        ));
        List<StubParticipant> fetched = Arrays.asList(
                new StubParticipant(200, true, "RecentFriendDup"),
                new StubParticipant(300, true, "OlderFriend1"),
                new StubParticipant(300, true, "OlderFriend1Dup"),
                new StubParticipant(400, true, "OlderFriend2")
        );

        int added = GroupContactsFirst.mergeNewContactsFirst(existing, fetched, p -> p.userId);
        assertEquals(2, added);
        assertEquals(Arrays.asList(300L, 400L, 100L, 200L), extractIds(existing));

        assertTrue(GroupContactsFirst.reorderParticipantsContactsFirst(existing, p -> p.contact));
        assertEquals(Arrays.asList(300L, 400L, 200L, 100L), extractIds(existing));
    }

    @Test
    public void shouldPromoteUserExcludesSelfBotsAndDeletedAccounts() {
        assertTrue(GroupContactsFirst.shouldPromoteUser(true, false, false, false, false));
        assertTrue(GroupContactsFirst.shouldPromoteUser(false, true, false, false, false));
        assertFalse(GroupContactsFirst.shouldPromoteUser(false, false, false, false, false));
        assertFalse(GroupContactsFirst.shouldPromoteUser(true, true, true, false, false));
        assertFalse(GroupContactsFirst.shouldPromoteUser(true, true, false, true, false));
        assertFalse(GroupContactsFirst.shouldPromoteUser(true, true, false, false, true));
    }

    @Test
    public void profileResolverMapsMemberTargetsAcrossClientCorpusWhenPresent() throws Exception {
        File corpusDir = new File(
                "/home/doandat943/.gemini/antigravity/brain/7399f42c-10ed-43b7-a693-9479115c4843/scratch/client_audit/apks");
        if (!corpusDir.isDirectory()) return;
        File[] apks = corpusDir.listFiles((d, n) -> n.endsWith(".apk"));
        if (apks == null || apks.length == 0) return;
        Arrays.sort(apks);

        int checked = 0;
        int withSml = 0;
        int withMembersAdapterFull = 0;
        int withClickListeners = 0;
        int withPartMap = 0;
        List<String> failures = new ArrayList<>();
        for (File apk : apks) {
            DexScanner scanner = new DexScanner(apk.getAbsolutePath());
            checked++;
            MappingContext ctx = new MappingContext(
                    new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
            String profileDesc = DexScanner.javaToDesc(ClassNames.PROFILE_ACTIVITY);
            List<DexScanner.MethodInfo> methods = scanner.getMethods(profileDesc);
            ProfileResolver.resolveProfileMembersTargets(ctx, scanner, profileDesc, methods);

            String updOnline = ctx.methodMap.get("ProfileActivity#updateOnlineCount");
            String sortedUsers = ctx.fieldMap.get("ProfileActivity#sortedUsers");
            String sml = ctx.fieldMap.get("ProfileActivity#sharedMediaLayout");
            String setChatInfo = ctx.methodMap.get("SharedMediaLayout#setChatInfo");
            String chatUsersAdapter = ctx.fieldMap.get("SharedMediaLayout#chatUsersAdapter");
            String membersAdapter = ctx.classMap.get("org.telegram.ui.Components.SharedMediaLayout$MembersAdapter");
            String membersChatInfo = ctx.fieldMap.get("SharedMediaLayout$MembersAdapter#chatInfo");
            String membersCount = ctx.methodMap.get("SharedMediaLayout$MembersAdapter#getItemCount");
            String membersType = ctx.methodMap.get("SharedMediaLayout$MembersAdapter#getItemViewType");
            String membersCreate = ctx.methodMap.get("SharedMediaLayout$MembersAdapter#onCreateViewHolder");
            String membersBind = ctx.methodMap.get("SharedMediaLayout$MembersAdapter#onBindViewHolder");
            String membersEnabled = ctx.methodMap.get("SharedMediaLayout$MembersAdapter#isEnabled");
            String clickCls = ctx.classMap.get("org.telegram.ui.Components.SharedMediaLayout$MembersClickListener");
            String clickM = ctx.methodMap.get("SharedMediaLayout$MembersClickListener#onItemClick");
            String longCls = ctx.classMap.get("org.telegram.ui.Components.SharedMediaLayout$MembersLongClickListener");
            String longM = ctx.methodMap.get("SharedMediaLayout$MembersLongClickListener#onItemLongClick");
            String partMap = ctx.fieldMap.get("ProfileActivity#participantsMap");

            if (sml != null && setChatInfo != null) withSml++;
            if (membersAdapter != null && membersChatInfo != null && chatUsersAdapter != null
                    && membersCount != null && membersType != null && membersCreate != null
                    && membersBind != null && membersEnabled != null) {
                withMembersAdapterFull++;
            }
            if (clickCls != null && clickM != null && longCls != null && longM != null) {
                withClickListeners++;
            }
            if (partMap != null) withPartMap++;
            if (updOnline == null || sortedUsers == null) {
                failures.add(apk.getName() + " -> updOnline=" + updOnline + ", sortedUsers=" + sortedUsers
                        + ", sml=" + sml + ", setChatInfo=" + setChatInfo
                        + ", membersAdapter=" + membersAdapter + ", click=" + clickM + ", long=" + longM
                        + ", partMap=" + partMap);
            }
        }
        assertTrue("Expected at least 1 APK scanned", checked > 0);
        assertTrue("ProfileResolver member mapping failures (" + checked + " checked, sml="
                + withSml + ", membersAdapterFull=" + withMembersAdapterFull
                + ", clickListeners=" + withClickListeners
                + ", partMap=" + withPartMap + "): " + failures, failures.isEmpty());
        assertTrue("Expected most APKs to map sharedMediaLayout+setChatInfo: " + withSml + "/" + checked,
                withSml >= checked - 2);
        assertTrue("Expected most APKs to map full MembersAdapter + chatUsersAdapter: "
                + withMembersAdapterFull + "/" + checked, withMembersAdapterFull >= checked - 2);
        assertTrue("Expected most APKs to map Members click & long-click listeners: "
                + withClickListeners + "/" + checked, withClickListeners >= checked - 2);
        assertTrue("Expected most APKs to map participantsMap: " + withPartMap + "/" + checked,
                withPartMap >= checked - 2);
    }

    @Test
    public void contactsCacheHonorsTtlEmptyValuesAndLruEviction() {
        long ttl = GroupContactsFirst.CONTACTS_CACHE_TTL_MS;
        GroupContactsFirst.ContactsCache<List<Long>> cache =
                new GroupContactsFirst.ContactsCache<>(ttl, 64);

        List<Long> contacts = Arrays.asList(10L, 20L);
        cache.put("0:12345", contacts, 1_000L);
        assertEquals(contacts, cache.get("0:12345", 1_000L + ttl - 1L));
        assertNull(cache.get("0:12345", 1_000L + ttl));

        // Empty list is cached explicitly (distinct from cache miss)
        List<Long> empty = new ArrayList<>();
        cache.put("0:99999", empty, 2_000L);
        List<Long> cachedEmpty = cache.get("0:99999", 2_500L);
        assertEquals(empty, cachedEmpty);
        assertTrue(cachedEmpty.isEmpty());

        // Bounded LRU eviction keeps the 64 most recently accessed entries
        for (int i = 0; i < 64; i++) {
            cache.put("1:" + i, Arrays.asList((long) i), 10_000L);
        }
        assertEquals(64, cache.size());
        // Touch entry 0 so entry 1 becomes least recently used
        assertEquals(Arrays.asList(0L), cache.get("1:0", 10_100L));
        cache.put("1:64", Arrays.asList(64L), 10_200L);
        assertEquals(64, cache.size());
        assertEquals(Arrays.asList(0L), cache.get("1:0", 10_300L));
        assertNull(cache.get("1:1", 10_300L));
    }

    @Test
    public void sectionLayoutMapsMixedAllContactsAndDisabledCases() {
        assertNull(GroupContactsSectionRenderer.SectionLayout.of(false, 3, 8));
        assertNull(GroupContactsSectionRenderer.SectionLayout.of(true, 0, 8));
        assertNull(GroupContactsSectionRenderer.SectionLayout.of(true, 3, 0));

        // All contacts: single card with 1 header + 4 member rows
        GroupContactsSectionRenderer.SectionLayout allContacts =
                GroupContactsSectionRenderer.SectionLayout.of(true, 4, 4);
        assertEquals(5, allContacts.adapterItemCount);
        assertFalse(allContacts.hasOthers);
        assertEquals(GroupContactsSectionRenderer.RowKind.CONTACTS_HEADER, allContacts.classify(0).kind);
        assertEquals(-1, allContacts.adapterPosToMemberIndex(0));
        for (int pos = 1; pos <= 4; pos++) {
            GroupContactsSectionRenderer.RowSlot slot = allContacts.classify(pos);
            assertEquals(GroupContactsSectionRenderer.RowKind.MEMBER, slot.kind);
            assertEquals(pos - 1, slot.memberIndex);
            assertFalse(slot.hideDividerAfter);
        }
        assertNull(allContacts.classify(5));
        assertEquals(-1, allContacts.adapterPosToMemberIndex(5));

        // Mixed: [Header0, M0, M1, M2(hideDiv), Gap, HeaderOther, M3..M7]
        GroupContactsSectionRenderer.SectionLayout mixed =
                GroupContactsSectionRenderer.SectionLayout.of(true, 3, 8);
        assertEquals(11, mixed.adapterItemCount);
        assertTrue(mixed.hasOthers);
        assertEquals(GroupContactsSectionRenderer.RowKind.CONTACTS_HEADER, mixed.classify(0).kind);
        assertEquals(-1, mixed.adapterPosToMemberIndex(0));

        assertEquals(0, mixed.classify(1).memberIndex);
        assertFalse(mixed.classify(1).hideDividerAfter);
        assertEquals(1, mixed.classify(2).memberIndex);
        assertFalse(mixed.classify(2).hideDividerAfter);
        assertEquals(2, mixed.classify(3).memberIndex);
        assertTrue(mixed.classify(3).hideDividerAfter);

        assertEquals(GroupContactsSectionRenderer.RowKind.SECTION_GAP, mixed.classify(4).kind);
        assertEquals(-1, mixed.adapterPosToMemberIndex(4));
        assertEquals(GroupContactsSectionRenderer.RowKind.OTHER_MEMBERS_HEADER, mixed.classify(5).kind);
        assertEquals(-1, mixed.adapterPosToMemberIndex(5));

        for (int pos = 6; pos <= 10; pos++) {
            GroupContactsSectionRenderer.RowSlot slot = mixed.classify(pos);
            assertEquals(GroupContactsSectionRenderer.RowKind.MEMBER, slot.kind);
            assertEquals(pos - 3, slot.memberIndex);
            assertEquals(pos - 3, mixed.adapterPosToMemberIndex(pos));
            assertFalse(slot.hideDividerAfter);
        }
        assertNull(mixed.classify(-1));
        assertNull(mixed.classify(11));
        assertEquals(-1, mixed.adapterPosToMemberIndex(-1));
        assertEquals(-1, mixed.adapterPosToMemberIndex(11));
    }

    private static List<Long> extractIds(List<StubParticipant> list) {
        List<Long> ids = new ArrayList<>(list.size());
        for (StubParticipant p : list) ids.add(p.userId);
        return ids;
    }
}
