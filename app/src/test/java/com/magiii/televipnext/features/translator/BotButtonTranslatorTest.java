package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.features.translator.BotButtonTranslator.BatchPlan;
import com.magiii.televipnext.features.translator.BotButtonTranslator.StateCache;
import com.magiii.televipnext.features.translator.TranslatorConfig.State;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class BotButtonTranslatorTest {

    @Test
    public void configState_defaultsCopyActivationAndSerialization() {
        State st = new State();
        assertFalse(st.translateBotButtons);
        assertFalse(st.isEngineActive());
        assertFalse(st.hasAnyActiveFeature());

        st.translateBotButtons = true;
        assertTrue(st.isEngineActive());
        assertTrue(st.hasAnyActiveFeature());

        State copied = st.copy();
        assertTrue(copied.translateBotButtons);

        String json = TranslatorConfig.serializeForStorage(st);
        assertTrue(json.contains("\"translateBotButtons\":true"));

        State parsed = TranslatorConfig.parseFromStorageJson(json);
        assertNotNull(parsed);
        assertTrue(parsed.translateBotButtons);
        assertTrue(parsed.isEngineActive());
        assertTrue(parsed.hasAnyActiveFeature());

        State parsedLegacy = TranslatorConfig.parseFromStorageJson(
                "{\"schemaVersion\":1,\"enabled\":false,\"provider\":\"google\"}");
        assertNotNull(parsedLegacy);
        assertFalse(parsedLegacy.translateBotButtons);
    }

    @Test
    public void prepareBatch_deduplicatesAndSkipsNonLetterLabels() {
        List<String> labels = Arrays.asList(
                null,
                "",
                "   ",
                "1",
                "1/5",
                "◀️",
                "▶️",
                "✅",
                "⚙️ Settings",
                "Buy Now",
                "⚙️ Settings",
                "日本語",
                "Buy Now"
        );
        BatchPlan plan = BotButtonTranslator.prepareBatch(labels);
        assertTrue(plan.hasTranslatable());
        assertEquals(Arrays.asList("⚙️ Settings", "Buy Now", "日本語"), plan.uniqueTexts);
        assertArrayEquals(new int[]{-1, -1, -1, -1, -1, -1, -1, -1, 0, 1, 0, 2, 1}, plan.buttonToUniqueIdx);
    }

    @Test
    public void prepareBatch_nonTranslatableOnlyProducesEmptyBatch() {
        BatchPlan plan = BotButtonTranslator.prepareBatch(Arrays.asList("1", "2", "◀️", "▶️", "✅", "   "));
        assertFalse(plan.hasTranslatable());
        assertTrue(plan.uniqueTexts.isEmpty());
        assertArrayEquals(new int[]{-1, -1, -1, -1, -1, -1}, plan.buttonToUniqueIdx);

        BatchPlan emptyPlan = BotButtonTranslator.prepareBatch(Collections.emptyList());
        assertFalse(emptyPlan.hasTranslatable());
        assertEquals(0, emptyPlan.buttonToUniqueIdx.length);
    }

    @Test
    public void applyBatchResults_alignsOneToOneAndFallsBackOnNullOrBlank() {
        List<String> originals = Arrays.asList("◀️", "Settings", "Buy", "Settings", "1", "Help");
        BatchPlan plan = BotButtonTranslator.prepareBatch(originals);
        assertEquals(Arrays.asList("Settings", "Buy", "Help"), plan.uniqueTexts);

        // Slot 1 is blank, slot 2 is null -> both must safely fall back to originals
        List<String> applied = BotButtonTranslator.applyBatchResults(
                originals, plan, Arrays.asList("Cài đặt", "   ", null));
        assertEquals(Arrays.asList("◀️", "Cài đặt", "Buy", "Cài đặt", "1", "Help"), applied);

        // Shorter translation list -> missing slots fall back to originals
        List<String> shortApplied = BotButtonTranslator.applyBatchResults(
                originals, plan, Collections.singletonList("Cài đặt"));
        assertEquals(Arrays.asList("◀️", "Cài đặt", "Buy", "Cài đặt", "1", "Help"), shortApplied);
    }

    @Test
    public void stateCache_preservesImmutableOriginalsMatchesLangAndConfigAndDeduplicatesInflight() {
        StateCache cache = new StateCache(8);
        String key = "0:12345:99";
        List<String> orig = Arrays.asList("Settings", "Cancel");

        // Snapshot originals once
        List<String> snap1 = cache.snapshotOriginalsIfAbsent(key, orig);
        assertEquals(orig, snap1);

        // Subsequent snapshot with translated labels MUST NOT overwrite originalLabels
        List<String> snap2 = cache.snapshotOriginalsIfAbsent(key, Arrays.asList("Cài đặt", "Hủy"));
        assertEquals(orig, snap2);
        assertFalse(cache.hasAnyApplied());
        assertNull(cache.getOriginalsIfApplied(key));

        // Inflight deduplication for same (key, targetLang, configVersion)
        assertTrue(cache.tryStartInflight(key, "vi", 10));
        assertTrue(cache.isInflight(key));
        assertFalse(cache.tryStartInflight(key, "vi", 10));
        assertFalse(cache.tryStartInflight(key, "VI", 10));

        // Failure clears inflight so retry can proceed
        cache.finishInflightFailure(key, "vi", 10);
        assertFalse(cache.isInflight(key));
        assertTrue(cache.tryStartInflight(key, "vi", 10));

        // Success stores translation and clears inflight
        List<String> viLabels = Arrays.asList("Cài đặt", "Hủy");
        cache.finishInflightSuccess(key, "vi", 10, viLabels);
        assertFalse(cache.isInflight(key));

        // Matching requires exact targetLang (case-insensitive), configVersion, and button count
        assertEquals(viLabels, cache.getMatchingTranslation(key, "vi", 10, 2));
        assertEquals(viLabels, cache.getMatchingTranslation(key, "VI", 10, 2));
        assertNull(cache.getMatchingTranslation(key, "ja", 10, 2));
        assertNull(cache.getMatchingTranslation(key, "vi", 11, 2));
        assertNull(cache.getMatchingTranslation(key, "vi", 10, 3));

        // Apply and restore cycle
        cache.markApplied(key, true);
        assertTrue(cache.hasAnyApplied());
        assertEquals(orig, cache.getOriginalsIfApplied(key));

        cache.markApplied(key, false);
        assertFalse(cache.hasAnyApplied());
        assertNull(cache.getOriginalsIfApplied(key));
        // Even after restore, cached translation remains ready for instant re-apply
        assertEquals(viLabels, cache.getMatchingTranslation(key, "vi", 10, 2));
    }

    @Test
    public void stateCache_resetIfServerEditedAndLruEviction() {
        StateCache cache = new StateCache(2);
        cache.snapshotOriginalsIfAbsent("k1", Arrays.asList("Page 1", "Next"));
        cache.finishInflightSuccess("k1", "vi", 1, Arrays.asList("Trang 1", "Tiếp"));
        cache.markApplied("k1", true);

        // Live labels matching translated or original do NOT reset entry
        assertFalse(cache.resetIfServerEdited("k1", Arrays.asList("Trang 1", "Tiếp")));
        assertFalse(cache.resetIfServerEdited("k1", Arrays.asList("Page 1", "Next")));

        // Server edited keyboard to different buttons -> evicts stale entry cleanly
        assertTrue(cache.resetIfServerEdited("k1", Arrays.asList("Page 2", "Back", "Close")));
        assertNull(cache.getOriginalsIfApplied("k1"));
        assertEquals(Arrays.asList("Page 2", "Back", "Close"),
                cache.snapshotOriginalsIfAbsent("k1", Arrays.asList("Page 2", "Back", "Close")));

        // Bounded LRU eviction: cap = 2
        cache.snapshotOriginalsIfAbsent("k2", Collections.singletonList("Two"));
        // Touch k1 so k2 becomes least-recently-used
        cache.snapshotOriginalsIfAbsent("k1", Collections.singletonList("Ignored"));
        cache.snapshotOriginalsIfAbsent("k3", Collections.singletonList("Three"));

        assertEquals(2, cache.size());
        cache.markApplied("k1", true);
        cache.markApplied("k2", true);
        cache.markApplied("k3", true);
        assertNotNull(cache.getOriginalsIfApplied("k1"));
        assertNull(cache.getOriginalsIfApplied("k2"));
        assertNotNull(cache.getOriginalsIfApplied("k3"));

        cache.clear();
        assertEquals(0, cache.size());
        assertFalse(cache.hasAnyApplied());
    }
}
