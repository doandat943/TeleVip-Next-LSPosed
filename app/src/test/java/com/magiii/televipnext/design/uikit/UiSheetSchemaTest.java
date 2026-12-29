package com.magiii.televipnext.design.uikit;

import com.magiii.televipnext.core.i18n.Keys;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UiSheetSchemaTest {

    private static final class SampleState {
        boolean enabled;
        boolean flagA;
        int presetVal = 100;
        String label = "";
    }

    @Test
    public void toSpecExtractsAllOptionsInOrderAcrossCardsAndIgnoresHints() {
        UiSheetSchema<SampleState> schema = UiSheetSchema
                .<SampleState>row(Keys.ChatScreen, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
                .keywords("sample keywords")
                .stealth()
                .state(SampleState::new, s -> {})
                .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
                .card(Keys.ChatScreenElementsSection, 0xFFAF52DE, 0, c -> c
                        .toggle("FlagA", Keys.ChatScreenHideGreetingStickers, Keys.ChatScreenHideGreetingStickersDesc,
                                s -> s.flagA, (s, v) -> s.flagA = v)
                        .hint(Keys.AutoSplitHint))
                .card(Keys.ChatScreenStickersSection, 0xFF0EA5E9, 0, false, c -> c
                        .intPresets("Scale", Keys.ChatScreenStickerScale, null,
                                new int[]{50, 100, 150}, 1,
                                v -> v + "%",
                                s -> s.presetVal, (s, v) -> s.presetVal = v)
                        .value("CustomLabel", Keys.CustomAppTitle, Keys.CustomAppTitleHint,
                                s -> s.label,
                                (a, p, s, ensure, persist) -> {})
                        .independentToggle("Solo", Keys.NotificationGuardSilenceNonContacts, Keys.NotificationGuardSilenceNonContactsDesc,
                                () -> false, v -> {}))
                .build();

        UiSheetSpec spec = schema.toSpec();
        assertEquals(Keys.ChatScreen, spec.id);
        assertEquals(UiSheetSpec.Kind.SHEET_ROW, spec.kind);
        assertEquals(UiSheetSpec.TAB_APPEARANCE, spec.tabIndex);
        assertEquals(Keys.InterfaceLayoutSettings, spec.sectionKey);
        assertTrue(spec.stealth);
        assertEquals("sample keywords", spec.keywords);

        assertEquals(4, spec.options.size());
        assertEquals("FlagA", spec.options.get(0).id);
        assertEquals(Keys.ChatScreenHideGreetingStickers, spec.options.get(0).titleKey);
        assertEquals(Keys.ChatScreenHideGreetingStickersDesc, spec.options.get(0).descKey);

        assertEquals("Scale", spec.options.get(1).id);
        assertNull(spec.options.get(1).descKey);

        assertEquals("CustomLabel", spec.options.get(2).id);
        assertEquals(Keys.CustomAppTitle, spec.options.get(2).titleKey);

        assertEquals("Solo", spec.options.get(3).id);
        assertEquals(Keys.NotificationGuardSilenceNonContactsDesc, spec.options.get(3).descKey);
    }

    @Test
    public void indexOfIntMatchesAndClampsFallbackSafely() {
        int[] presets = {60, 75, 100, 115, 130};
        assertEquals(0, UiSheetSchema.indexOfInt(presets, 60, 2));
        assertEquals(2, UiSheetSchema.indexOfInt(presets, 100, 0));
        assertEquals(4, UiSheetSchema.indexOfInt(presets, 130, 0));
        assertEquals(2, UiSheetSchema.indexOfInt(presets, 999, 2));
        assertEquals(4, UiSheetSchema.indexOfInt(presets, 999, 99));
        assertEquals(0, UiSheetSchema.indexOfInt(presets, 999, -5));
        assertEquals(0, UiSheetSchema.indexOfInt(new int[0], 10, 2));
    }

    @Test
    public void cardSheetFactoryMarksEntryCardKindAndNonStealthByDefault() {
        UiSheetSchema<Void> schema = UiSheetSchema
                .<Void>cardSheet(Keys.DesignStudio, UiSheetSpec.TAB_APPEARANCE, Keys.DesignStudio)
                .build();
        UiSheetSpec spec = schema.toSpec();
        assertEquals(UiSheetSpec.Kind.ENTRY_CARD, spec.kind);
        assertFalse(spec.stealth);
        assertTrue(spec.options.isEmpty());
    }

    @Test
    public void chipsAutoEnableOnZeroFlagSkipsNoOpDefaultSelectionAndCustomViewDoesNotPolluteSpec() {
        assertFalse(UiSheetSchema.shouldAutoEnableMasterOnChip(false, 0));
        assertTrue(UiSheetSchema.shouldAutoEnableMasterOnChip(false, 1));
        assertTrue(UiSheetSchema.shouldAutoEnableMasterOnChip(false, 2));
        assertTrue(UiSheetSchema.shouldAutoEnableMasterOnChip(true, 0));

        UiSheetSchema<SampleState> schema = UiSheetSchema
                .<SampleState>row(Keys.Playback, UiSheetSpec.TAB_CHATS, Keys.MediaSettings)
                .card(Keys.PlaybackVideoSection, 0xFF0EA5E9, 0, c -> c
                        .chips("DefaultVideoQuality", Keys.PlaybackDefaultVideoQuality,
                                Keys.PlaybackDefaultVideoQualityHint,
                                () -> "hint",
                                () -> new String[]{"Auto", "Highest", "Original"},
                                s -> 0,
                                (s, idx) -> {},
                                null,
                                true,
                                false)
                        .customView((ui, card) -> {}))
                .build();
        UiSheetSpec spec = schema.toSpec();
        assertEquals(1, spec.options.size());
        assertEquals("DefaultVideoQuality", spec.options.get(0).id);
    }
}
