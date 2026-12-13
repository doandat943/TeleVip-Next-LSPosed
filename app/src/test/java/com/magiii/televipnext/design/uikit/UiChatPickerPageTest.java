package com.magiii.televipnext.design.uikit;

import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UiChatPickerPageTest {

    @Test
    public void localDialogCatalogParsesAndNormalizesDialogIds() {
        assertEquals(Long.valueOf(123456L), LocalDialogCatalog.parseManualDialogId("123456"));
        assertEquals(Long.valueOf(123456L), LocalDialogCatalog.parseManualDialogId(" #123456 "));
        assertEquals(Long.valueOf(-987654L), LocalDialogCatalog.parseManualDialogId("-987654"));
        assertEquals(Long.valueOf(-1234567890L), LocalDialogCatalog.parseManualDialogId("-1001234567890"));
        assertNull(LocalDialogCatalog.parseManualDialogId("0"));
        assertNull(LocalDialogCatalog.parseManualDialogId("@username"));
        assertNull(LocalDialogCatalog.parseManualDialogId(""));
        assertNull(LocalDialogCatalog.parseManualDialogId(null));

        assertEquals(0L, LocalDialogCatalog.normalizePeerId(0L));
        assertEquals(555L, LocalDialogCatalog.normalizePeerId(555L));
        assertEquals(555L, LocalDialogCatalog.normalizePeerId(-555L));
        assertEquals(1234567890L, LocalDialogCatalog.normalizePeerId(-1001234567890L));
    }

    @Test
    public void forMapAdapterTracksSelectionCountAndTrimsTitles() {
        Map<Long, String> map = new LinkedHashMap<>();
        UiChatPickerPage.SelectionAdapter adapter = UiChatPickerPage.forMap(map);

        assertEquals(0, adapter.getSelectedCount());
        assertFalse(adapter.isSelected(-555L));

        adapter.setSelected(-555L, "  Dev Channel  ", true);
        assertEquals(1, adapter.getSelectedCount());
        assertTrue(adapter.isSelected(-555L));
        assertEquals("Dev Channel", adapter.getSelectedSnapshot().get(-555L));

        adapter.setSelected(0L, "Ignored", true);
        assertEquals(1, adapter.getSelectedCount());

        adapter.setSelected(42L, "   ", true);
        assertEquals(2, adapter.getSelectedCount());
        assertEquals("Chat 42", adapter.getSelectedSnapshot().get(42L));

        adapter.setSelected(-555L, "Dev Channel", false);
        assertEquals(1, adapter.getSelectedCount());
        assertFalse(adapter.isSelected(-555L));
    }

    @Test
    public void singleSelectAdapterReplacesPriorSelectionCleanly() {
        final long[] pickedId = {0L};
        final String[] pickedTitle = {""};
        UiChatPickerPage.SelectionAdapter singleSelect = new UiChatPickerPage.SelectionAdapter() {
            @Override
            public boolean isSelected(long dialogId) {
                return dialogId != 0L && pickedId[0] == dialogId;
            }

            @Override
            public void setSelected(long dialogId, String title, boolean selected) {
                if (selected && dialogId != 0L) {
                    pickedId[0] = dialogId;
                    pickedTitle[0] = title != null ? title.trim() : "";
                } else if (!selected && pickedId[0] == dialogId) {
                    pickedId[0] = 0L;
                    pickedTitle[0] = "";
                }
            }

            @Override
            public int getSelectedCount() {
                return pickedId[0] != 0L ? 1 : 0;
            }

            @Override
            public Map<Long, String> getSelectedSnapshot() {
                Map<Long, String> out = new LinkedHashMap<>();
                if (pickedId[0] != 0L) {
                    out.put(pickedId[0], pickedTitle[0]);
                }
                return out;
            }
        };

        singleSelect.setSelected(101L, "Alice", true);
        assertTrue(singleSelect.isSelected(101L));
        assertEquals(1, singleSelect.getSelectedCount());

        singleSelect.setSelected(202L, "Bob", true);
        assertFalse(singleSelect.isSelected(101L));
        assertTrue(singleSelect.isSelected(202L));
        assertEquals(1, singleSelect.getSelectedCount());
        assertEquals("Bob", singleSelect.getSelectedSnapshot().get(202L));
    }
}
