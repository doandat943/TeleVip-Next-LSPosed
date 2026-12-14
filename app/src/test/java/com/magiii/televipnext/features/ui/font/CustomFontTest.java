package com.magiii.televipnext.features.ui.font;

import org.junit.Test;

import java.nio.ByteBuffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CustomFontTest {

    @Test
    public void inspectsTrueTypeOpenTypeTtcAndVariableFvarHeaders() {
        // TrueType header with 2 tables: "head" and "fvar" (variable font)
        ByteBuffer ttfVar = ByteBuffer.allocate(12 + 32);
        ttfVar.putInt(0x00010000);
        ttfVar.putShort((short) 2);
        ttfVar.putShort((short) 0).putShort((short) 0).putShort((short) 0);
        ttfVar.put(new byte[]{'h', 'e', 'a', 'd'});
        ttfVar.putInt(0).putInt(0).putInt(0);
        ttfVar.put(new byte[]{'f', 'v', 'a', 'r'});
        ttfVar.putInt(0).putInt(0).putInt(0);

        CustomFontValidator.SfntInfo info = CustomFontValidator.inspectSfntHeader(ttfVar.array());
        assertTrue(info.valid);
        assertTrue(info.isVariableFont);
        assertFalse(info.isCollection);
        assertEquals("ttf", info.format);

        // OpenType CFF (OTTO) static font without fvar
        ByteBuffer otfStatic = ByteBuffer.allocate(12 + 16);
        otfStatic.put(new byte[]{'O', 'T', 'T', 'O'});
        otfStatic.putShort((short) 1);
        otfStatic.putShort((short) 0).putShort((short) 0).putShort((short) 0);
        otfStatic.put(new byte[]{'C', 'F', 'F', ' '});
        otfStatic.putInt(0).putInt(0).putInt(0);

        CustomFontValidator.SfntInfo otfInfo = CustomFontValidator.inspectSfntHeader(otfStatic.array());
        assertTrue(otfInfo.valid);
        assertFalse(otfInfo.isVariableFont);
        assertEquals("otf", otfInfo.format);

        // TrueType Collection (ttcf)
        ByteBuffer ttc = ByteBuffer.allocate(16);
        ttc.put(new byte[]{'t', 't', 'c', 'f'});
        ttc.putShort((short) 1).putShort((short) 0);
        ttc.putInt(2);
        CustomFontValidator.SfntInfo ttcInfo = CustomFontValidator.inspectSfntHeader(ttc.array());
        assertTrue(ttcInfo.valid);
        assertTrue(ttcInfo.isCollection);

        // Reject garbage / PNG / truncated headers
        assertFalse(CustomFontValidator.inspectSfntHeader(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 0, 0, 0, 0, 0}).valid);
        assertFalse(CustomFontValidator.inspectSfntHeader(new byte[]{0, 1, 0, 0}).valid);
        assertFalse(CustomFontValidator.inspectSfntHeader(null).valid);
    }

    @Test
    public void bypassesTelegramSymbolFontsAndClassifiesTextSlotsCorrectly() {
        // Special Telegram symbol/numeric/emoji fonts MUST NEVER be overridden
        assertTrue(CustomFontValidator.isBypassedAssetPath("fonts/gram.ttf"));
        assertTrue(CustomFontValidator.isBypassedAssetPath("fonts/num.otf"));
        assertTrue(CustomFontValidator.isBypassedAssetPath("fonts/mw_bold.ttf"));
        assertTrue(CustomFontValidator.isBypassedAssetPath("fonts/NotoColorEmoji.ttf"));
        assertEquals(CustomFontValidator.SLOT_NONE, CustomFontValidator.classifyAssetSlot("fonts/gram.ttf"));
        assertEquals(CustomFontValidator.SLOT_NONE, CustomFontValidator.classifyAssetSlot("fonts/num.otf"));
        assertEquals(CustomFontValidator.SLOT_NONE, CustomFontValidator.classifyAssetSlot("fonts/mw_bold_italic.ttf"));

        // Standard UI & chat fonts
        assertEquals(CustomFontValidator.SLOT_BOLD, CustomFontValidator.classifyAssetSlot("fonts/rmedium.ttf"));
        assertEquals(CustomFontValidator.SLOT_REGULAR, CustomFontValidator.classifyAssetSlot("fonts/rregular.ttf"));
        assertEquals(CustomFontValidator.SLOT_ITALIC, CustomFontValidator.classifyAssetSlot("fonts/ritalic.ttf"));
        assertEquals(CustomFontValidator.SLOT_BOLD_ITALIC, CustomFontValidator.classifyAssetSlot("fonts/rmediumitalic.ttf"));
        assertEquals(CustomFontValidator.SLOT_MONO, CustomFontValidator.classifyAssetSlot("fonts/rmono.ttf"));
    }

    @Test
    public void configSerializationAndSummaryFormatting() {
        CustomFontConfig.State st = new CustomFontConfig.State();
        assertEquals("Off", CustomFontConfig.formatSummaryLabel(st, "Off", "Custom"));

        st.enabled = true;
        assertEquals("Off", CustomFontConfig.formatSummaryLabel(st, "Off", "Custom"));

        st.regular.fileName = "regular.ttf";
        st.regular.displayName = "Inter-Variable";
        st.regular.variableFont = true;
        assertEquals("Inter-Variable", CustomFontConfig.formatSummaryLabel(st, "Off", "Custom"));

        CustomFontConfig.State roundTrip = CustomFontConfig.parse(CustomFontConfig.serialize(st));
        assertTrue(roundTrip.enabled);
        assertTrue(roundTrip.regular.isSet());
        assertTrue(roundTrip.regular.variableFont);
        assertEquals("Inter-Variable", roundTrip.regular.displayName);
    }

    @Test
    public void nullContextLoadDoesNotPoisonConfigCache() {
        CustomFontConfig.resetForTests();
        CustomFontConfig.State first = CustomFontConfig.load(null);
        assertFalse(first.enabled);
        // Mutating caller-returned empty state when Context was unavailable must not poison later load(null)
        first.enabled = true;
        CustomFontConfig.State second = CustomFontConfig.load(null);
        assertFalse(second.enabled);
    }

    @Test
    public void targetSlotResolutionHandlesNullStockAndFallbackStyles() {
        assertEquals(CustomFontValidator.SLOT_REGULAR,
                CustomFont.resolveTargetSlotForTypeface(true, null, false, false));
        assertEquals(CustomFontValidator.SLOT_MONO,
                CustomFont.resolveTargetSlotForTypeface(false, CustomFontValidator.SLOT_MONO, false, false));
        assertEquals(CustomFontValidator.SLOT_BOLD,
                CustomFont.resolveTargetSlotForTypeface(false, null, true, false));
        assertEquals(CustomFontValidator.SLOT_ITALIC,
                CustomFont.resolveTargetSlotForTypeface(false, null, false, true));
        assertEquals(CustomFontValidator.SLOT_BOLD_ITALIC,
                CustomFont.resolveTargetSlotForTypeface(false, null, true, true));
        assertEquals(CustomFontValidator.SLOT_NONE,
                CustomFont.resolveTargetSlotForTypeface(false, null, false, false));
    }
}
