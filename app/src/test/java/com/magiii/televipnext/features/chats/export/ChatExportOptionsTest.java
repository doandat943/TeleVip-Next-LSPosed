package com.magiii.televipnext.features.chats.export;

import com.magiii.televipnext.design.uikit.UiTimeRangeSelection;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection.DurationUnit;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.ChatCategory;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.ExportFormat;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.FilterMode;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.TimeRange;
import com.magiii.televipnext.features.chats.export.FullAccountHistoryExporter.CatalogDialog;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatExportOptionsTest {

    @Test
    public void timeRangeComputesInclusiveMinDateSecAndHandlesAllOrInvalidNow() {
        long now = 1_750_000_000L;
        assertEquals(0, TimeRange.ALL.resolveMinDateSec(now));
        assertEquals(0, TimeRange.DAYS_7.resolveMinDateSec(0L));
        assertEquals((int) (now - 7L * 86_400L), TimeRange.DAYS_7.resolveMinDateSec(now));
        assertEquals((int) (now - 30L * 86_400L), TimeRange.DAYS_30.resolveMinDateSec(now));
        assertEquals((int) (now - 90L * 86_400L), TimeRange.DAYS_90.resolveMinDateSec(now));
        assertEquals((int) (now - 365L * 86_400L), TimeRange.YEAR_1.resolveMinDateSec(now));

        // Custom relative duration & exact From -> To range bounds + SQL generation
        ChatExportOptions relOpts = ChatExportOptions.builder()
                .timeWindow(UiTimeRangeSelection.relative(12, DurationUnit.HOURS))
                .build();
        assertEquals((int) (now - 12L * 3_600L), relOpts.resolveMinDateSec(now));
        assertEquals(0, relOpts.resolveMaxDateSec());

        ChatExportOptions exactOpts = ChatExportOptions.builder()
                .timeWindow(UiTimeRangeSelection.exactRange(1_740_000_000, 1_745_000_000))
                .build();
        assertEquals(1_740_000_000, exactOpts.resolveMinDateSec(now));
        assertEquals(1_745_000_000, exactOpts.resolveMaxDateSec());

        String sql = ChatHistoryExporter.buildSelectMessagesChunkSql(
                "messages_v2", -100123L, 0, 0, 1_740_000_000, 1_745_000_000, 500, false);
        assertTrue(sql.contains("AND date >= 1740000000"));
        assertTrue(sql.contains("AND date <= 1745000000"));
    }

    @Test
    public void exportFormatFlagsMatchSelectedOutputs() {
        assertTrue(ExportFormat.HTML_AND_JSON.includesHtml());
        assertTrue(ExportFormat.HTML_AND_JSON.includesJson());

        assertTrue(ExportFormat.HTML_ONLY.includesHtml());
        assertFalse(ExportFormat.HTML_ONLY.includesJson());

        assertFalse(ExportFormat.JSON_ONLY.includesHtml());
        assertTrue(ExportFormat.JSON_ONLY.includesJson());
    }

    @Test
    public void classifiesDialogsAcrossPrivateBotsGroupsAndChannels() {
        assertEquals(ChatCategory.PRIVATE, ChatExportOptions.classifyDialog(101L, false, false));
        assertEquals(ChatCategory.BOTS, ChatExportOptions.classifyDialog(202L, false, true));
        assertEquals(ChatCategory.GROUPS, ChatExportOptions.classifyDialog(-100500L, false, false));
        assertEquals(ChatCategory.CHANNELS, ChatExportOptions.classifyDialog(-100777L, true, false));
    }

    @Test
    public void filtersCatalogDialogsByAccountCategorySpecificSelectionHiddenAndEncrypted() {
        List<CatalogDialog> catalog = Arrays.asList(
                new CatalogDialog(0, 111L, ChatCategory.PRIVATE, false, false),
                new CatalogDialog(0, 222L, ChatCategory.BOTS, false, false),
                new CatalogDialog(0, -1001L, ChatCategory.GROUPS, true, false),
                new CatalogDialog(0, -1002L, ChatCategory.CHANNELS, false, false),
                new CatalogDialog(0, (1L << 32) + 9L, ChatCategory.PRIVATE, false, true),
                new CatalogDialog(1, 333L, ChatCategory.PRIVATE, false, false)
        );

        // People + Groups without hidden chats on account 0 only
        ChatExportOptions byCat = ChatExportOptions.builder()
                .chatCategoryMask(ChatCategory.PRIVATE.bit | ChatCategory.GROUPS.bit)
                .includeHidden(false)
                .build();
        Set<Integer> acc0Only = new HashSet<>(Collections.singletonList(0));
        List<CatalogDialog> catResult = FullAccountHistoryExporter.filterDialogs(catalog, acc0Only, byCat);
        assertEquals(1, catResult.size());
        assertEquals(111L, catResult.get(0).dialogId);

        // Include hidden reveals hidden group (-1001L) while still keeping encrypted dialog out
        ChatExportOptions withHidden = ChatExportOptions.builder()
                .chatCategoryMask(ChatCategory.PRIVATE.bit | ChatCategory.GROUPS.bit)
                .includeHidden(true)
                .build();
        List<CatalogDialog> hiddenResult = FullAccountHistoryExporter.filterDialogs(catalog, acc0Only, withHidden);
        assertEquals(2, hiddenResult.size());
        assertEquals(-1001L, hiddenResult.get(1).dialogId);

        // Specific chats mode ignores category mask and selects per-account chosen dialogs
        ChatExportOptions specific = ChatExportOptions.builder()
                .filterMode(FilterMode.SPECIFIC_CHATS)
                .chatCategoryMask(0)
                .specificDialogsForAccount(0, Collections.singleton(222L))
                .specificDialogsForAccount(1, Collections.singleton(333L))
                .build();
        assertTrue(specific.hasValidDialogScope());
        List<CatalogDialog> specificResult = FullAccountHistoryExporter.filterDialogs(catalog, null, specific);
        assertEquals(2, specificResult.size());
        assertEquals(222L, specificResult.get(0).dialogId);
        assertEquals(333L, specificResult.get(1).dialogId);

        // Empty category mask in BY_CATEGORY mode yields invalid scope & empty match
        ChatExportOptions emptyScope = ChatExportOptions.builder().chatCategoryMask(0).build();
        assertFalse(emptyScope.hasValidDialogScope());
        assertTrue(FullAccountHistoryExporter.filterDialogs(catalog, null, emptyScope).isEmpty());
    }
}
