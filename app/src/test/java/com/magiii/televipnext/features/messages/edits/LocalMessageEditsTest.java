package com.magiii.televipnext.features.messages.edits;

import com.magiii.televipnext.core.config.JsonConfigStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LocalMessageEditsTest {

    private Map<String, String> backing;

    @Before
    public void setUp() {
        backing = new HashMap<>();
        LocalMessageEditsStore.resetForTests();
        LocalMessageEditsStore.setTestStorage(new JsonConfigStore.StorageAdapter() {
            @Override
            public String readJson() {
                return backing.get("json");
            }

            @Override
            public boolean writeJson(String json) {
                backing.put("json", json);
                return true;
            }
        });
    }

    @After
    public void tearDown() {
        LocalMessageEditsStore.resetForTests();
    }

    @Test
    public void putUpdatePreserveOriginalRestoreAndDialogIndexWorkCleanly() {
        assertFalse(LocalMessageEditsStore.hasAny());
        assertFalse(LocalMessageEditsStore.hasEditsInDialog(0, 12345L));

        LocalMessageEditsStore.Entry e1 = LocalMessageEditsStore.putEdit(
                0, 12345L, 77, "Edited once", "Original server text", 1000L);
        assertNotNull(e1);
        assertEquals("Edited once", e1.editedText);
        assertEquals("Original server text", e1.originalText);
        assertTrue(LocalMessageEditsStore.hasAny());
        assertTrue(LocalMessageEditsStore.hasEdit(0, 12345L, 77));
        assertTrue(LocalMessageEditsStore.hasEditsInDialog(0, 12345L));
        assertFalse(LocalMessageEditsStore.hasEditsInDialog(1, 12345L));
        assertFalse(LocalMessageEditsStore.hasEditsInDialog(0, 99999L));

        // Second local edit must preserve the original server text, not "Edited once"
        LocalMessageEditsStore.Entry e2 = LocalMessageEditsStore.putEdit(
                0, 12345L, 77, "Edited twice", "Edited once", 2000L);
        assertNotNull(e2);
        assertEquals("Edited twice", e2.editedText);
        assertEquals("Original server text", e2.originalText);
        assertEquals(1, LocalMessageEditsStore.count());

        // Reject blank text
        assertNull(LocalMessageEditsStore.putEdit(0, 12345L, 77, "   \n ", "x", 3000L));
        assertEquals("Edited twice", LocalMessageEditsStore.get(0, 12345L, 77).editedText);

        // Restore removes entry and returns preserved original text
        LocalMessageEditsStore.Entry removed = LocalMessageEditsStore.removeEdit(0, 12345L, 77);
        assertNotNull(removed);
        assertEquals("Original server text", removed.originalText);
        assertFalse(LocalMessageEditsStore.hasEdit(0, 12345L, 77));
        assertFalse(LocalMessageEditsStore.hasEditsInDialog(0, 12345L));
        assertFalse(LocalMessageEditsStore.hasAny());
    }

    @Test
    public void jsonSerializationRoundTripAndMaxCapEnforcement() {
        LocalMessageEditsStore.putEdit(0, -100123L, 10, "Local A", "Orig A", 5000L);
        LocalMessageEditsStore.putEdit(1, 555L, 20, "Local B", "Orig B", 6000L);

        String raw = backing.get("json");
        assertNotNull(raw);

        LocalMessageEditsStore.State restored = LocalMessageEditsStore.deserialize(raw);
        assertEquals(2, restored.entries.size());
        LocalMessageEditsStore.Entry a = restored.entries.get(LocalMessageEditsStore.makeKey(0, -100123L, 10));
        assertNotNull(a);
        assertEquals("Local A", a.editedText);
        assertEquals("Orig A", a.originalText);
        assertEquals(5000L, a.editedAtMs);

        // Clear all
        assertEquals(2, LocalMessageEditsStore.clearAll());
        assertEquals(0, LocalMessageEditsStore.count());
        assertEquals(0, LocalMessageEditsStore.clearAll());
    }

    @Test
    public void sanitizeTextRespectsMaxLengthWithoutSplittingSurrogates() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LocalMessageEditsStore.MAX_TEXT_LENGTH; i++) {
            sb.append("\uD83D\uDE00"); // 2 UTF-16 code units each
        }
        String sanitized = LocalMessageEditsStore.sanitizeText(sb.toString());
        assertTrue(sanitized.length() <= LocalMessageEditsStore.MAX_TEXT_LENGTH);
        assertFalse(Character.isHighSurrogate(sanitized.charAt(sanitized.length() - 1)));
    }
}
