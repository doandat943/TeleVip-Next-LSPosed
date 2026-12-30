package com.magiii.televipnext.features.ui.profile;

import android.content.Context;
import android.view.View;

import com.magiii.televipnext.core.i18n.Keys;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ShowProfileIdDcTest {

    public static class DummySimpleTextView extends View {
        public DummySimpleTextView(Context context) {
            super(context);
        }

        public CharSequence getText() {
            return "";
        }

        public boolean k(CharSequence text) {
            return true;
        }
    }

    @Test
    public void formatTitleId_matchesNagramXfStyleWithoutMinus100() {
        assertEquals("6298774840", ShowProfileIdDc.formatTitleId(6298774840L, 0L));
        assertEquals("5716741926", ShowProfileIdDc.formatTitleId(0L, 5716741926L));
        assertEquals("123456789", ShowProfileIdDc.formatTitleId(0L, 123456789L));
        assertEquals("", ShowProfileIdDc.formatTitleId(0L, 0L));
    }

    @Test
    public void formatRawCopyId_returnsBotApiOrUserId() {
        assertEquals("6298774840", ShowProfileIdDc.formatRawCopyId(6298774840L, 0L, false));
        assertEquals("-1005716741926", ShowProfileIdDc.formatRawCopyId(0L, 5716741926L, false));
        assertEquals("-123456789", ShowProfileIdDc.formatRawCopyId(0L, 123456789L, true));
        assertEquals("", ShowProfileIdDc.formatRawCopyId(0L, 0L, false));
    }

    @Test
    public void formatDcLine_matchesNagramXfDataCenters() {
        assertEquals("DC1 Pluto, Miami", ShowProfileIdDc.formatDcLine(1));
        assertEquals("DC2 Venus, Amsterdam", ShowProfileIdDc.formatDcLine(2));
        assertEquals("DC3 Aurora, Miami", ShowProfileIdDc.formatDcLine(3));
        assertEquals("DC4 Vesta, Amsterdam", ShowProfileIdDc.formatDcLine(4));
        assertEquals("DC5 Flora, Singapore", ShowProfileIdDc.formatDcLine(5));
        assertEquals("DC203", ShowProfileIdDc.formatDcLine(203));
        assertEquals("ID", ShowProfileIdDc.formatDcLine(0));
        assertEquals("ID", ShowProfileIdDc.formatDcLine(-1));
    }

    @Test
    public void formatApproxDateShort_matchesFullYearUtcFormat() {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.set(2023, Calendar.AUGUST, 6, 17, 23, 0);
        assertEquals("~ 06.08.2023", ShowProfileIdDc.formatApproxDateShort(cal.getTimeInMillis()));

        cal.set(2001, Calendar.JANUARY, 1, 0, 0, 0);
        assertEquals("~ 01.01.2001", ShowProfileIdDc.formatApproxDateShort(cal.getTimeInMillis()));

        cal.set(2025, Calendar.SEPTEMBER, 25, 0, 0, 0);
        assertEquals("~ 25.09.2025", ShowProfileIdDc.formatApproxDateShort(cal.getTimeInMillis()));
    }

    @Test
    public void formatCreationDateValue_formatsExactApproxBeforeAndAfterPrefixes() {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.set(2023, Calendar.AUGUST, 6, 12, 0, 0);

        IdDateEstimator.CreationDateResult exact = new IdDateEstimator.CreationDateResult(
                IdDateEstimator.Precision.EXACT,
                ProfilePeerInfoHelper.parseRegistrationMonthEpochSec("04.2023") * 1000L,
                "04.2023");
        assertEquals("April 2023", ShowProfileIdDc.formatCreationDateValue(exact, Locale.ENGLISH));

        IdDateEstimator.CreationDateResult approx = new IdDateEstimator.CreationDateResult(
                IdDateEstimator.Precision.APPROXIMATE, cal.getTimeInMillis(), null);
        assertEquals("~ 06.08.2023", ShowProfileIdDc.formatCreationDateValue(approx, Locale.ENGLISH));

        cal.set(2013, Calendar.SEPTEMBER, 28, 0, 0, 0);
        IdDateEstimator.CreationDateResult before = new IdDateEstimator.CreationDateResult(
                IdDateEstimator.Precision.BEFORE, cal.getTimeInMillis(), null);
        assertEquals("< 28.09.2013", ShowProfileIdDc.formatCreationDateValue(before, Locale.ENGLISH));

        cal.set(2026, Calendar.OCTOBER, 15, 0, 0, 0);
        IdDateEstimator.CreationDateResult after = new IdDateEstimator.CreationDateResult(
                IdDateEstimator.Precision.AFTER, cal.getTimeInMillis(), null);
        assertEquals("> 15.10.2026", ShowProfileIdDc.formatCreationDateValue(after, Locale.ENGLISH));
    }

    @Test
    public void formatChatJoinDate_includesFullDateYearAndTime() {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        Calendar cal = Calendar.getInstance(utc);
        cal.set(2026, Calendar.NOVEMBER, 7, 12, 34, 0);
        long sec = cal.getTimeInMillis() / 1000L;
        assertEquals("07.11.2026 at 12:34", ShowProfileIdDc.formatChatJoinDate(sec, Locale.US, utc));
        assertEquals("07.11.2026, 12:34", ShowProfileIdDc.formatChatJoinDate(sec, Locale.forLanguageTag("vi"), utc));
    }

    @Test
    public void resolveChatHintKey_distinguishesCreatorLeftAndJoined() {
        assertEquals(Keys.ProfileCreatedChatSelfHint, ShowProfileIdDc.resolveChatHintKey(true, false));
        assertEquals(Keys.ProfileCreatedChatSelfHint, ShowProfileIdDc.resolveChatHintKey(true, true));
        assertEquals(Keys.ProfileCreatedChatHint, ShowProfileIdDc.resolveChatHintKey(false, true));
        assertEquals(Keys.ProfileJoinedChatHint, ShowProfileIdDc.resolveChatHintKey(false, false));
    }

    @Test
    public void stripNativeDcText_handlesStandaloneAndSuffixedStrings() {
        assertEquals("", ShowProfileIdDc.stripNativeDcText("DC: 5"));
        assertEquals("", ShowProfileIdDc.stripNativeDcText("  DC: 2  "));
        assertEquals("Uploaded May 28", ShowProfileIdDc.stripNativeDcText("Uploaded May 28 , DC: 5"));
        assertEquals("Uploaded May 28", ShowProfileIdDc.stripNativeDcText("Uploaded May 28, DC: 5"));
        assertEquals("Creator: Alice", ShowProfileIdDc.stripNativeDcText("Creator: Alice · DC: 4"));
        assertNull(ShowProfileIdDc.stripNativeDcText("online"));
        assertNull(ShowProfileIdDc.stripNativeDcText("Uploaded May 28"));
        assertNull(ShowProfileIdDc.stripNativeDcText(null));
    }

    @SuppressWarnings("unused")
    private static final class DummyTurritProfileRows {
        int phoneRow = 1;
        int usernameRow = 2;
        int tuIdRow = 3;
        int tuDCRow = 4;
        int notificationsRow = 5;
        int infoSectionRow = 6;
        int unusedRow = -1;
        int rowCount = 7;
    }

    @Test
    public void removeRowField_clearsTargetAndCompactsSubsequentRows() throws Exception {
        DummyTurritProfileRows dummy = new DummyTurritProfileRows();
        Field[] allRows = ShowProfileIdDc.resolveUnobfuscatedProfileRowFields(DummyTurritProfileRows.class);
        Field dcField = DummyTurritProfileRows.class.getDeclaredField("tuDCRow");
        Field rcField = DummyTurritProfileRows.class.getDeclaredField("rowCount");
        dcField.setAccessible(true);
        rcField.setAccessible(true);

        int removed = ShowProfileIdDc.removeRowField(dummy, dcField, allRows, rcField, dummy.rowCount);
        assertEquals(4, removed);
        assertEquals(1, dummy.phoneRow);
        assertEquals(2, dummy.usernameRow);
        assertEquals(3, dummy.tuIdRow);
        assertEquals(-1, dummy.tuDCRow);
        assertEquals(4, dummy.notificationsRow);
        assertEquals(5, dummy.infoSectionRow);
        assertEquals(-1, dummy.unusedRow);
        assertEquals(6, dummy.rowCount);

        // Calling again after removal is a safe no-op
        assertEquals(-1, ShowProfileIdDc.removeRowField(dummy, dcField, allRows, rcField, dummy.rowCount));
        assertEquals(6, dummy.rowCount);
    }

    @Test
    public void findCharSeqAccessors_ignoresInheritedViewContentDescription() {
        Method[] accessors = ShowProfileIdDc.findCharSeqAccessors(DummySimpleTextView.class);
        assertNotNull(accessors[0]);
        assertNotNull(accessors[1]);
        assertEquals("getText", accessors[0].getName());
        assertEquals("k", accessors[1].getName());
    }

    @SuppressWarnings("unused")
    private static final class DummyUnobfuscatedProfileActivity {
        private int rowCount;
        private int phoneRow;
        private int idDcRow;
        private int emptyRow2;
        private int infoHeaderRowEmpty;
        private int helpSectionCell;
        private int botPermissionsHeader;
        private int botPermissionBiometry;
        private int botPermissionsDivider;
        private int botPermissionEmojiStatusReqId;
        private int lastMeasuredContentWidth;
        private int savedScrollPosition;
        private static int staticRow;
        private String notAnIntRow;
    }

    @Test
    public void resolveUnobfuscatedProfileRowFields_matchesProfileRowsAndExcludesNonRows() {
        Field[] fields = ShowProfileIdDc.resolveUnobfuscatedProfileRowFields(DummyUnobfuscatedProfileActivity.class);
        Set<String> names = new HashSet<>();
        for (Field f : fields) {
            names.add(f.getName());
        }
        assertTrue(names.contains("phoneRow"));
        assertTrue(names.contains("idDcRow"));
        assertTrue(names.contains("emptyRow2"));
        assertTrue(names.contains("infoHeaderRowEmpty"));
        assertTrue(names.contains("helpSectionCell"));
        assertTrue(names.contains("botPermissionsHeader"));
        assertTrue(names.contains("botPermissionBiometry"));
        assertTrue(names.contains("botPermissionsDivider"));

        assertFalse(names.contains("rowCount"));
        assertFalse(names.contains("botPermissionEmojiStatusReqId"));
        assertFalse(names.contains("lastMeasuredContentWidth"));
        assertFalse(names.contains("savedScrollPosition"));
        assertFalse(names.contains("staticRow"));
        assertFalse(names.contains("notAnIntRow"));
        assertEquals(8, names.size());
    }

    @Test
    public void resolveSectionInsertPosition_placesAfterLeadingSpacersAndSkipsSettings() {
        // Modern Telegram 13.x user profile: emptyRow(11), bio(3), username(19), infoSection(26)
        assertEquals(1, ShowProfileIdDc.resolveSectionInsertPosition(new int[]{11, 3, 19, 26}));
        // Classic / Forkgram profile: emptyRow2(31), infoHeader(1), phone(2), infoSection(7)
        assertEquals(1, ShowProfileIdDc.resolveSectionInsertPosition(new int[]{31, 1, 2, 7}));
        // Multiple leading spacers
        assertEquals(2, ShowProfileIdDc.resolveSectionInsertPosition(new int[]{11, 28, 2, 26}));
        // Settings screen contains VIEW_TYPE_VERSION (14) -> never inject
        assertEquals(-1, ShowProfileIdDc.resolveSectionInsertPosition(new int[]{11, 1, 2, 14}));
        // Empty or padding-only list -> never inject
        assertEquals(-1, ShowProfileIdDc.resolveSectionInsertPosition(new int[]{11, 12}));
        assertEquals(-1, ShowProfileIdDc.resolveSectionInsertPosition(new int[0]));
    }

    @Test
    public void buildSection_collapsesUnavailableItemsAndExpandsOnDemand() {
        // ID & DC available, PeerInfo enabled on human user with 0 server fields -> collapsed toggle row
        ShowProfileIdDc.InjectedRows collapsed = ShowProfileIdDc.buildSection(
                1, true, true, true, null, null, false);
        assertNotNull(collapsed);
        assertEquals(4, collapsed.size());
        assertEquals(2, collapsed.unavailableCount);
        assertFalse(collapsed.unavailableExpanded);
        assertEquals(ShowProfileIdDc.EntryKind.HEADER, collapsed.findByPosition(1).kind);
        assertFalse(collapsed.findByPosition(1).isClickable());
        assertEquals(ShowProfileIdDc.EntryKind.ID_DC, collapsed.findByPosition(2).kind);
        assertTrue(collapsed.findByPosition(2).dividerAfter);
        assertEquals(ShowProfileIdDc.EntryKind.UNAVAILABLE_TOGGLE, collapsed.findByPosition(3).kind);
        assertTrue(collapsed.findByPosition(3).isClickable());
        assertEquals(ShowProfileIdDc.EntryKind.SHADOW, collapsed.findByPosition(4).kind);
        assertFalse(collapsed.findByPosition(4).isClickable());

        // Same inputs with expanded=true -> adds UNAVAILABLE_COUNTRY & UNAVAILABLE_REG_DATE before SHADOW
        ShowProfileIdDc.InjectedRows expanded = ShowProfileIdDc.buildSection(
                1, true, true, true, null, null, true);
        assertNotNull(expanded);
        assertEquals(6, expanded.size());
        assertEquals(2, expanded.unavailableCount);
        assertTrue(expanded.unavailableExpanded);
        assertEquals(ShowProfileIdDc.EntryKind.UNAVAILABLE_TOGGLE, expanded.findByPosition(3).kind);
        assertEquals(ShowProfileIdDc.EntryKind.UNAVAILABLE_COUNTRY, expanded.findByPosition(4).kind);
        assertEquals(ShowProfileIdDc.EntryKind.UNAVAILABLE_REG_DATE, expanded.findByPosition(5).kind);
        assertEquals(ShowProfileIdDc.EntryKind.SHADOW, expanded.findByPosition(6).kind);
    }

    @Test
    public void buildSection_handlesPartialDataPeerOnlyAndNonHumanEntities() {
        // Partial PeerInfo: country present, regDate missing -> country expanded, 1 unavailable collapsed
        ShowProfileIdDc.InjectedRows partial = ShowProfileIdDc.buildSection(
                1, false, true, true, "\uD83C\uDDFA\uD83C\uDDE6 Ukraine", null, false);
        assertNotNull(partial);
        assertEquals(4, partial.size());
        assertEquals(1, partial.unavailableCount);
        assertEquals(ShowProfileIdDc.EntryKind.HEADER, partial.findByPosition(1).kind);
        assertEquals(ShowProfileIdDc.EntryKind.PEER_COUNTRY, partial.findByPosition(2).kind);
        assertTrue(partial.findByPosition(2).dividerAfter);
        assertEquals(ShowProfileIdDc.EntryKind.UNAVAILABLE_TOGGLE, partial.findByPosition(3).kind);
        assertEquals(ShowProfileIdDc.EntryKind.SHADOW, partial.findByPosition(4).kind);

        // PeerInfo only (ShowUserID OFF), human user with 0 server fields -> compact 1-row collapsed card
        ShowProfileIdDc.InjectedRows peerOnlyUnavailable = ShowProfileIdDc.buildSection(
                1, false, true, true, null, null, false);
        assertNotNull(peerOnlyUnavailable);
        assertEquals(3, peerOnlyUnavailable.size());
        assertEquals(2, peerOnlyUnavailable.unavailableCount);
        assertEquals(ShowProfileIdDc.EntryKind.HEADER, peerOnlyUnavailable.findByPosition(1).kind);
        assertEquals(ShowProfileIdDc.EntryKind.UNAVAILABLE_TOGGLE, peerOnlyUnavailable.findByPosition(2).kind);
        assertEquals(ShowProfileIdDc.EntryKind.SHADOW, peerOnlyUnavailable.findByPosition(3).kind);

        // Group/channel/bot when ShowUserID is OFF and PeerInfo is ON -> no section injected
        assertNull(ShowProfileIdDc.buildSection(1, false, true, false, null, null, false));

        // Bot/group/channel when ShowUserID is ON and PeerInfo is ON -> only ID & DC, zero unavailable toggle
        ShowProfileIdDc.InjectedRows nonHuman = ShowProfileIdDc.buildSection(
                1, true, true, false, null, null, false);
        assertNotNull(nonHuman);
        assertEquals(3, nonHuman.size());
        assertEquals(0, nonHuman.unavailableCount);
        assertEquals(ShowProfileIdDc.EntryKind.HEADER, nonHuman.findByPosition(1).kind);
        assertEquals(ShowProfileIdDc.EntryKind.ID_DC, nonHuman.findByPosition(2).kind);
        assertFalse(nonHuman.findByPosition(2).dividerAfter);
        assertEquals(ShowProfileIdDc.EntryKind.SHADOW, nonHuman.findByPosition(3).kind);
    }

    static class FakeR8Chat {
        boolean broadcast;
        boolean megagroup;
        boolean gigagroup;
        boolean monoforum;
        long access_hash;
    }

    @Test
    public void isBasicLegacyChatDetectsObfuscatedBasicGroupsAndExcludesChannels() {
        FakeR8Chat basic = new FakeR8Chat();
        assertTrue(ShowProfileIdDc.isBasicLegacyChat(basic));

        FakeR8Chat supergroup = new FakeR8Chat();
        supergroup.megagroup = true;
        assertFalse(ShowProfileIdDc.isBasicLegacyChat(supergroup));

        FakeR8Chat channel = new FakeR8Chat();
        channel.broadcast = true;
        assertFalse(ShowProfileIdDc.isBasicLegacyChat(channel));

        FakeR8Chat withHash = new FakeR8Chat();
        withHash.access_hash = 987654L;
        assertFalse(ShowProfileIdDc.isBasicLegacyChat(withHash));
    }

    @Test
    public void registerInjectedDiffPositions_assignsPositiveStableIds() {
        Map<Integer, Integer> map = new HashMap<>();
        map.put(10, 12);
        ShowProfileIdDc.InjectedRows rows = ShowProfileIdDc.buildSection(
                1, true, true, true, "\uD83C\uDDFB\uD83C\uDDF3 Vietnam", null, true);
        assertNotNull(rows);

        ShowProfileIdDc.registerInjectedDiffPositions(map::put, rows);
        assertEquals(Integer.valueOf(12), map.get(10));
        assertEquals(Integer.valueOf(ShowProfileIdDc.DIFF_ID_HEADER), map.get(1));
        assertEquals(Integer.valueOf(ShowProfileIdDc.DIFF_ID_ID_DC), map.get(2));
        assertEquals(Integer.valueOf(ShowProfileIdDc.DIFF_ID_COUNTRY), map.get(3));
        assertEquals(Integer.valueOf(ShowProfileIdDc.DIFF_ID_UNAVAILABLE_TOGGLE_BASE + 1), map.get(4));
        assertEquals(Integer.valueOf(ShowProfileIdDc.DIFF_ID_UNAVAILABLE_REG_DATE), map.get(5));
        assertEquals(Integer.valueOf(ShowProfileIdDc.DIFF_ID_SHADOW), map.get(6));
    }
}
